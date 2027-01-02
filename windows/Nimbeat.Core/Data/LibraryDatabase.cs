using System.Collections.Concurrent;
using System.Diagnostics;
using System.Globalization;
using Microsoft.Data.Sqlite;
using Nimbeat.Diagnostics;

namespace Nimbeat.Data;

/// <summary>
/// La base de la biblioteca. Una sola conexión escribe; las lecturas usan otras y no la esperan (WAL). Todo corre fuera del hilo de la
/// interfaz.
/// <code>
/// var albums = await db.ReadAsync(s => s.Albums.Rows(0));
/// await db.WriteAsync(s => { s.Likes.Like(id, now); });          // entero o nada
/// live = db.Watch(s => s.Tracks.Count(0), n => total.Text = …);  // otra vez cada vez que cambian sus tablas
/// </code>
/// </summary>
public sealed class LibraryDatabase : IAsyncDisposable
{
    private const int Readers = 4, KeptCopies = 2;
    private readonly string path;
    private readonly SqlSession writer;
    private readonly SemaphoreSlim writing = new(1, 1), reading = new(Readers, Readers);
    private readonly ConcurrentBag<SqlSession> idle = [];
    private volatile bool closed;

    private LibraryDatabase(string path, SqlSession writer, bool wasDamaged) => (this.path, this.writer, WasDamaged) = (path, writer, wasDamaged);

    /// <summary>La que había estaba dañada: se guardó aparte y se empezó otra. La app lo dice una vez.</summary>
    public bool WasDamaged { get; }

    /// <summary>Cambiaron datos de esas tablas. Llega por el hilo que escribió.</summary>
    public event Action<Tables>? Changed;

    // ------------------------------------------------------------------ abrir

    /// <summary>
    /// Abre la base y la deja en la última versión. Una que no se puede leer, o de una versión más nueva de la app, se aparta con su fecha
    /// (no se borra) y se empieza otra: la biblioteca se vuelve a armar leyendo las fuentes.
    /// </summary>
    public static Task<LibraryDatabase> OpenAsync(string path, IReadOnlyList<Migration>? migrations = null) => Task.Run(() =>
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        var steps = migrations ?? Migrations.All;
        try { return new LibraryDatabase(path, Prepare(path, steps), wasDamaged: false); }
        catch (Exception e) when (Broken(e))
        {
            var aside = SetAside(path);
            Log.Error(Area.Data, $"La base de la biblioteca no se pudo leer. Se guardó como {Path.GetFileName(aside)} y se empieza otra", e);
            return new LibraryDatabase(path, Prepare(path, steps), wasDamaged: true);
        }
    });

    private sealed class UnreadableException(string message) : Exception(message);

    // 11: dañada. 26: no es una base. Un disco lleno, sin permiso u ocupado no es un daño: se informa y no se toca nada.
    private static bool Broken(Exception e) => e is UnreadableException or SqliteException { SqliteErrorCode: 11 or 26 };

    private static SqlSession Prepare(string path, IReadOnlyList<Migration> steps)
    {
        var clock = Stopwatch.StartNew();
        var s = Connect(path, write: true);
        try
        {
            if (s.Text("PRAGMA quick_check(1)") is var state && state != "ok") throw new UnreadableException("quick_check: " + state);
            var (version, last) = ((int)s.Number("PRAGMA user_version"), steps[^1].Version);
            if (version > last) throw new UnreadableException($"Es de una versión más nueva de Nimbeat ({version}; esta llega a {last})");
            if (version > 0 && version < last) Backup(s, path, version);
            foreach (var m in steps.Where(m => m.Version > version))
            {
                s.Raw("BEGIN IMMEDIATE");
                try
                {
                    m.Run(s);
                    s.Raw($"PRAGMA user_version = {m.Version}");
                    s.Raw("COMMIT");
                }
                catch { s.Raw("ROLLBACK"); throw; }
                Log.Info(Area.Data, $"Base en la versión {m.Version}: {m.What}");
            }
            s.Forget();
            Log.Info(Area.Data, $"Base abierta en {clock.ElapsedMilliseconds} ms, {new FileInfo(path).Length >> 10} KB, versión {last}");
            return s;
        }
        catch { s.Dispose(); throw; }
    }

    private static SqlSession Connect(string path, bool write)
    {
        var connection = new SqliteConnection(new SqliteConnectionStringBuilder { DataSource = path, Mode = SqliteOpenMode.ReadWriteCreate, Pooling = false, ForeignKeys = true, DefaultTimeout = 20 }.ToString());
        try
        {
            connection.Open();
            var s = new SqlSession(connection);
            // Con WAL y NORMAL, una caída de la app no pierde nada; un corte de luz puede perder lo último, sin dañar la base.
            s.Raw(write ? "PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL; PRAGMA temp_store = MEMORY" : "PRAGMA query_only = 1; PRAGMA temp_store = MEMORY");
            return s;
        }
        catch { connection.Dispose(); throw; }
    }

    /// <summary>Una copia entera antes de cambiar la base, por si la versión nueva trae un error. Quedan las dos últimas.</summary>
    private static void Backup(SqlSession s, string path, int version)
    {
        var copy = $"{path}.v{version}.copia";
        File.Delete(copy);
        s.Execute("VACUUM INTO @to", ("to", copy));
        Log.Info(Area.Data, $"Copia de la base antes de actualizarla: {Path.GetFileName(copy)}");
        foreach (var old in new DirectoryInfo(Path.GetDirectoryName(path)!).GetFiles(Path.GetFileName(path) + ".v*.copia").OrderByDescending(f => f.LastWriteTimeUtc).Skip(KeptCopies)) old.Delete();
    }

    private static string SetAside(string path)
    {
        var aside = Path.Combine(Path.GetDirectoryName(path)!, $"{Path.GetFileNameWithoutExtension(path)}-apartada-{DateTime.Now.ToString("yyyyMMdd-HHmmss", CultureInfo.InvariantCulture)}{Path.GetExtension(path)}");
        foreach (var end in new[] { "", "-wal", "-shm" })
            if (File.Exists(path + end)) File.Move(path + end, aside + end, overwrite: true);
        return aside;
    }

    // ------------------------------------------------------------------ leer y escribir

    /// <summary>Lee sin esperar a quien escribe. Lo que se lee en una misma llamada es de un mismo momento.</summary>
    public async Task<T> ReadAsync<T>(Func<SqlSession, T> work, CancellationToken cancel = default) => (await ReadWithTablesAsync(work, cancel).ConfigureAwait(false)).Value;

    internal async Task<(T Value, Tables Tables)> ReadWithTablesAsync<T>(Func<SqlSession, T> work, CancellationToken cancel = default)
    {
        await reading.WaitAsync(cancel).ConfigureAwait(false);
        try
        {
            return await Task.Run(() =>
            {
                ObjectDisposedException.ThrowIf(closed, this);
                var s = idle.TryTake(out var free) ? free : Connect(path, write: false);
                try
                {
                    s.Forget();
                    s.Raw("BEGIN");
                    try { return (work(s), s.Reads); }
                    finally { s.Raw("COMMIT"); }
                }
                finally { idle.Add(s); }
            }, cancel).ConfigureAwait(false);
        }
        finally { reading.Release(); }
    }

    /// <summary>
    /// Cambia datos, entero o nada: si <paramref name="work"/> lanza, no queda nada escrito. De a uno por vez y en orden. Al terminar avisa
    /// por <see cref="Changed"/>. No se puede pedir otra escritura desde adentro: usa la misma <see cref="SqlSession"/>.
    /// </summary>
    public async Task<T> WriteAsync<T>(Func<SqlSession, T> work, CancellationToken cancel = default)
    {
        await writing.WaitAsync(cancel).ConfigureAwait(false);
        (T Value, Tables Tables) done;
        try
        {
            done = await Task.Run(() =>
            {
                ObjectDisposedException.ThrowIf(closed, this);
                writer.Forget();
                writer.Raw("BEGIN IMMEDIATE");
                try
                {
                    var value = work(writer);
                    writer.Raw("COMMIT");
                    return (value, writer.Changes);
                }
                catch { writer.Raw("ROLLBACK"); throw; }
            }, cancel).ConfigureAwait(false);
        }
        finally { writing.Release(); }
        if (done.Tables != Tables.None) Changed?.Invoke(done.Tables);
        return done.Value;
    }

    public Task WriteAsync(Action<SqlSession> work, CancellationToken cancel = default) => WriteAsync(s => { work(s); return 0; }, cancel);

    /// <summary>
    /// Lo que muestra una pantalla: lee ahora, llama a <paramref name="show"/> y vuelve a hacerlo cada vez que cambia una de las tablas que
    /// leyó (como los Flow de Room). <paramref name="show"/> corre en el hilo desde el que se pidió, si es el de la interfaz. Con
    /// <c>Dispose</c> se deja de mirar.
    /// </summary>
    public IDisposable Watch<T>(Func<SqlSession, T> read, Action<T> show) => new Live<T>(this, read, show);

    private sealed class Live<T> : IDisposable
    {
        /// <summary>Un escaneo escribe muchas veces por segundo: la pantalla se pone al día unas pocas.</summary>
        private static readonly TimeSpan Calm = TimeSpan.FromMilliseconds(150);
        private readonly LibraryDatabase db;
        private readonly Func<SqlSession, T> read;
        private readonly Action<T> show;
        private readonly SynchronizationContext? home = SynchronizationContext.Current;
        private readonly Lock gate = new();
        private Tables tables = (Tables)~0L;
        private bool busy, again;
        private volatile bool done;

        public Live(LibraryDatabase db, Func<SqlSession, T> read, Action<T> show)
        {
            (this.db, this.read, this.show) = (db, read, show);
            db.Changed += OnChanged;
            OnChanged(tables);
        }

        private void OnChanged(Tables changed)
        {
            lock (gate)
            {
                if (done || (changed & tables) == 0) return;
                if (busy) { again = true; return; }
                busy = true;
            }
            _ = Task.Run(RunAsync);
        }

        private async Task RunAsync()
        {
            while (true)
            {
                try
                {
                    var (value, used) = await db.ReadWithTablesAsync(read).ConfigureAwait(false);
                    lock (gate) tables = used;
                    if (home != null) home.Post(_ => { if (!done) show(value); }, null);
                    else if (!done) show(value);
                }
                catch (ObjectDisposedException) { return; }   // se cerró la app
                catch (Exception e) { Log.Error(Area.Data, "No se pudo leer lo que muestra una pantalla", e); }
                await Task.Delay(Calm).ConfigureAwait(false);
                lock (gate)
                {
                    if (!again || done) { busy = false; return; }
                    again = false;
                }
            }
        }

        public void Dispose()
        {
            lock (gate) done = true;
            db.Changed -= OnChanged;
        }
    }

    public async ValueTask DisposeAsync()
    {
        if (closed) return;
        await writing.WaitAsync().ConfigureAwait(false);
        for (var i = 0; i < Readers; i++) await reading.WaitAsync().ConfigureAwait(false);
        closed = true;
        while (idle.TryTake(out var s)) s.Dispose();
        try { writer.Raw("PRAGMA optimize"); }
        catch (SqliteException e) { Log.Warn(Area.Data, "No se pudo ordenar la base al cerrar", e); }
        writer.Dispose();
        writing.Release();
        reading.Release(Readers);
    }
}
