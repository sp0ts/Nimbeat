using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Scan;
using Nimbeat.Settings;

namespace Nimbeat.Library;

/// <summary>Qué pasó al agregar una carpeta. <paramref name="Id"/>: la fuente donde está ahora.</summary>
/// <param name="Already">Ya estaba, sola o dentro de otra.</param>
public sealed record AddedFolder(long Id, string Name, bool Already);

/// <summary>Cómo es el disco de una carpeta, para saber cuánto pedirle y si se puede vigilar.</summary>
/// <param name="Fast">Sin partes que se muevan: admite muchas lecturas a la vez.</param>
/// <param name="Portable">Se puede desconectar en cualquier momento.</param>
public sealed record DiskKind(bool Fast, bool Portable);

/// <summary>
/// La biblioteca: sus fuentes, en qué va cada una y todo lo que se les puede pedir (<c>Library.kt</c>). Una para toda la app. Las pantallas leen la música de la base
/// (<see cref="LibraryDatabase.Watch"/>) y el avance de aquí (<see cref="StateOf"/>, <see cref="Changed"/>). Se puede usar desde cualquier hilo.
/// <para>Para agregar un tipo de fuente: una clase que cumpla <see cref="ISource"/> o <see cref="IFileSource"/>, registrada en <see cref="Kinds"/>, y <see cref="AddAsync"/> para
/// conectar una. Escanear, avisar, guardar el error, quitarla y agrupar ya están hechos.</para>
/// </summary>
public sealed class MusicLibrary : IAsyncDisposable
{
    /// <summary>Después de un escaneo automático, el siguiente espera al menos esto, o varias veces lo que tardó.</summary>
    private static readonly TimeSpan Rest = TimeSpan.FromSeconds(5), SoonAgain = TimeSpan.FromMinutes(2);
    private static readonly TimeSpan[] Retries = [TimeSpan.FromMinutes(1), TimeSpan.FromMinutes(5), TimeSpan.FromMinutes(15)];

    private sealed class Job(CancellationTokenSource stop)
    {
        public readonly CancellationTokenSource Stop = stop;
        /// <summary>Termina cuando alguien no quiere esperar el descanso entre escaneos.</summary>
        public readonly TaskCompletionSource Hurry = new();
        public Task Work = Task.CompletedTask;
        /// <summary>Lo pedido mientras tanto: mirar otra vez al terminar, y si fue la persona.</summary>
        public bool Again, ByHand;
    }

    private readonly Task<LibraryDatabase> database;
    private readonly AppSettings settings;
    private readonly ArtStore art;
    private readonly Func<string, DiskKind> disk;
    private readonly Action<string> doing;
    private readonly Lock gate = new();
    private readonly Dictionary<long, Job> jobs = [];
    private readonly Dictionary<long, ScanState> states = [];
    private readonly Dictionary<long, (DateTime Ended, TimeSpan Took, int Failures)> past = [];
    private readonly CancellationTokenSource closing = new();
    /// <summary>De a una carpeta del PC por vez: suelen estar en el mismo disco.</summary>
    private readonly SemaphoreSlim localTurn = new(1, 1);
    private FolderWatch? watch;
    private HashSet<long> watched = [];

    /// <param name="disk">Cómo es el disco de una carpeta.</param>
    /// <param name="doing">Recibe qué hace la biblioteca ahora, para el informe si la app se cierra sola; vacío: nada.</param>
    public MusicLibrary(Task<LibraryDatabase> database, AppSettings settings, ArtStore art, Func<string, DiskKind>? disk = null, Action<string>? doing = null)
    {
        (this.database, this.settings, this.art, this.disk, this.doing) = (database, settings, art, disk ?? (_ => new(false, false)), doing ?? (_ => { }));
        Kinds = new() { [SourceKind.Local] = s => new LocalFolder(s.Root, this.disk(s.Root).Fast ? Math.Clamp(Environment.ProcessorCount, 2, 8) : 2) };
        settings.Duplicates.Changed += OnDuplicates;
    }

    /// <summary>Cómo se abre cada tipo de fuente (<see cref="SourceKind"/>). El que no está todavía no se puede actualizar.</summary>
    public Dictionary<string, Func<SourceEntity, ISource>> Kinds { get; }

    /// <summary>En qué va esa fuente; null si no se ha leído desde que se abrió la app.</summary>
    public ScanState? StateOf(long id) { lock (gate) return states.GetValueOrDefault(id); }
    /// <summary>Alguna se está leyendo.</summary>
    public bool Busy { get { lock (gate) return jobs.Count > 0; } }
    /// <summary>Se está reagrupando tras cambiar una opción: segundos, sin leer archivos.</summary>
    public bool Regrouping { get; private set; }
    /// <summary>Cambió el avance de alguna. Llega desde cualquier hilo, varias veces por segundo.</summary>
    public event Action? Changed;
    /// <summary>Terminó de leerse todo lo que estaba pendiente: es el momento de volver a emparejar playlists o de buscar imágenes de artistas.</summary>
    public event Action? Settled;

    // ------------------------------------------------------------- al abrir y al cerrar

    /// <summary>Al abrir la app: busca lo que cambió desde la última vez y empieza a vigilar. No se llama en el arranque seguro ni con la muestra.</summary>
    public async Task StartAsync()
    {
        var db = await database.ConfigureAwait(false);
        await db.WriteAsync(SourceColors.Ensure).ConfigureAwait(false);
        lock (gate) if (!closing.IsCancellationRequested) watch = new FolderWatch(id => _ = ScanAsync(id, byHand: false), OnPresent);
        await WatchAsync(db).ConfigureAwait(false);
        var now = DateTimeOffset.UtcNow;
        foreach (var s in await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false))
            if (s.LastError != null || now - DateTimeOffset.FromUnixTimeMilliseconds(s.LastScanAt) > SoonAgain) _ = ScanAsync(s.Id, byHand: false);
    }

    private async Task WatchAsync(LibraryDatabase db)
    {
        var local = (await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)).Where(s => s.Kind == SourceKind.Local).Select(s => new FolderWatch.Folder(s.Id, s.Root, disk(s.Root).Portable)).ToList();
        lock (gate)
        {
            watched = [.. local.Where(f => !f.Portable).Select(f => f.Id)];
            watch?.Set(local);
        }
    }

    private void OnPresent(long id, bool there)
    {
        if (!there && StateOf(id)?.Problem?.Trouble == SourceTrouble.Away) return;   // ya se sabe
        Log.Info(Area.Source, there ? $"Volvió la carpeta de la fuente {id}" : $"La carpeta de la fuente {id} ya no está");
        _ = ScanAsync(id, byHand: false, now: true);   // si no está, el escaneo lo deja dicho
    }

    /// <summary>Detiene lo que esté leyendo, que queda guardado, y deja de vigilar. Antes de cerrar la base.</summary>
    public async ValueTask DisposeAsync()
    {
        List<Task> running;
        closing.Cancel();
        lock (gate)
        {
            watch?.Dispose();
            watch = null;
            running = [.. jobs.Values.Select(j => j.Work)];
        }
        settings.Duplicates.Changed -= OnDuplicates;
        await Task.WhenAll(running).ConfigureAwait(false);
    }

    // ------------------------------------------------------------- agregar y quitar

    /// <summary>
    /// Agrega una carpeta de este PC y empieza a leerla. Una que está dentro de otra fuente ya está; una que contiene a otras las reemplaza, y lo leído y su historial pasan a ella.
    /// </summary>
    public async Task<AddedFolder> AddFolderAsync(string path)
    {
        path = Path.TrimEndingDirectorySeparator(Path.GetFullPath(path));
        if (!await Task.Run(() => Directory.Exists(path)).ConfigureAwait(false)) throw new SourceTroubleException(SourceTrouble.Away, "No hay una carpeta en ese lugar");
        var db = await database.ConfigureAwait(false);
        var local = (await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)).Where(s => s.Kind == SourceKind.Local).ToList();
        if (local.Find(s => LocalFolder.Contains(s.Root, path)) is { } outer) { _ = ScanAsync(outer.Id); return new(outer.Id, outer.Label ?? outer.Name, Already: true); }
        var inner = local.Where(s => LocalFolder.Contains(path, s.Root)).ToList();
        foreach (var s in inner) await StopAsync(s.Id).ConfigureAwait(false);
        var name = Path.GetFileName(path) is { Length: > 0 } last ? last : path;
        var id = await InsertAsync(new SourceEntity(SourceKind.Local, name, path), (s, made) =>
        {
            foreach (var old in inner)
            {
                s.Instances.Absorb(old.Id, made, Path.GetRelativePath(path, old.Root).Replace(Path.DirectorySeparatorChar, '/') + "/");
                s.Sources.Delete(old.Id);
            }
        }).ConfigureAwait(false);
        lock (gate) foreach (var old in inner) states.Remove(old.Id);
        return new(id, name, Already: false);
    }

    /// <summary>Agrega una fuente ya probada (o encuentra la misma, para reconectarla) y la lee. Sus claves van en <see cref="ICredentials"/>, con su id, antes o después de llamar a esto.</summary>
    /// <param name="ready">Corre con el id, antes de leerla: para guardar sus claves.</param>
    public async Task<long> AddAsync(SourceEntity source, Action<long>? ready = null)
    {
        var db = await database.ConfigureAwait(false);
        var same = (await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)).Find(s => s.Kind == source.Kind && s.Account == source.Account && string.Equals(s.Root, source.Root, StringComparison.OrdinalIgnoreCase));
        if (same == null) return await InsertAsync(source, (_, id) => ready?.Invoke(id)).ConfigureAwait(false);
        ready?.Invoke(same.Id);
        await db.WriteAsync(s => s.Sources.SetError(same.Id, null)).ConfigureAwait(false);
        _ = ScanAsync(same.Id);
        return same.Id;
    }

    private async Task<long> InsertAsync(SourceEntity source, Action<SqlSession, long> also)
    {
        var db = await database.ConfigureAwait(false);
        var id = await db.WriteAsync(s =>
        {
            var made = s.Sources.Insert(source);
            also(s, made);
            SourceColors.Ensure(s);
            return made;
        }).ConfigureAwait(false);
        Log.Info(Area.Source, $"Fuente nueva: {id}, {source.Kind}");
        await WatchAsync(db).ConfigureAwait(false);
        _ = ScanAsync(id);
        return id;
    }

    /// <summary>Quita la fuente y todo lo que venía de ella. No toca sus archivos. Lo que devuelve la deja como estaba, sin volver a leerla.</summary>
    public async Task<Func<Task>> RemoveAsync(long id)
    {
        await StopAsync(id).ConfigureAwait(false);
        var db = await database.ConfigureAwait(false);
        var (source, copies, plays, covers) = await db.WriteAsync(s =>
        {
            var was = (s.Sources.Get(id), s.Instances.OfSource(id), s.History.OfSource(id), s.Instances.ArtOf([id]));
            s.Sources.Delete(id);
            s.Tracks.DeleteOrphans();
            s.Analysis.Prune();
            return was;
        }).ConfigureAwait(false);
        lock (gate) { states.Remove(id); past.Remove(id); }
        Changed?.Invoke();
        if (source == null) return () => Task.CompletedTask;
        Log.Info(Area.Source, $"Fuente {id} quitada, con {copies.Count} copias");
        await WatchAsync(db).ConfigureAwait(false);
        if (source.Kind != SourceKind.Local && Kinds.TryGetValue(source.Kind, out var open)) await open(source).ForgetAsync().ConfigureAwait(false);
        return async () =>
        {
            await db.WriteAsync(s =>
            {
                s.Sources.Insert(source);
                foreach (var c in copies) s.Instances.Insert(c with { TrackId = null });
                foreach (var p in plays) s.History.Add(p);
                Librarian.Regroup(s, [id], Merge);
                foreach (var c in covers) foreach (var a in s.Instances.AlbumsOfFolder(id, c.Folder)) if (s.Albums.Art(a) == null) s.Albums.SetArt(a, c.ArtPath);
            }).ConfigureAwait(false);
            await WatchAsync(db).ConfigureAwait(false);
            _ = ScanAsync(id, byHand: false);
        };
    }

    /// <summary>La misma fuente, en otra carpeta: lo que tenga el mismo lugar adentro se conserva. Devuelve false si esa carpeta es de otra fuente.</summary>
    public async Task<bool> MoveAsync(long id, string path)
    {
        path = Path.TrimEndingDirectorySeparator(Path.GetFullPath(path));
        var db = await database.ConfigureAwait(false);
        if ((await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)).Exists(s => s.Id != id && s.Kind == SourceKind.Local && (LocalFolder.Contains(s.Root, path) || LocalFolder.Contains(path, s.Root)))) return false;
        await StopAsync(id).ConfigureAwait(false);
        await db.WriteAsync(s =>
        {
            if (s.Sources.Get(id) is not { } was) return;
            s.Sources.Update(was with { Root = path, Name = Path.GetFileName(path) is { Length: > 0 } last ? last : path });
            s.Instances.SetUris(id, path + (Path.EndsInDirectorySeparator(path) ? "" : Path.DirectorySeparatorChar));
        }).ConfigureAwait(false);
        await WatchAsync(db).ConfigureAwait(false);
        _ = ScanAsync(id, byHand: false, now: true);   // no es «a mano»: si la nueva está vacía, no se borra nada
        return true;
    }

    /// <summary>Se entera sola de los cambios en esa carpeta. Las de un disco que se desconecta se miran al abrir la app y cuando vuelve.</summary>
    public bool Watches(long id) { lock (gate) return watched.Contains(id); }

    // ------------------------------------------------------------- escanear

    /// <summary>
    /// Pone al día una fuente. Si ya se está leyendo, se vuelve a mirar al terminar. Lo que falle queda en <see cref="ScanState.Problem"/> y en la base: esto nunca lanza.
    /// </summary>
    /// <param name="byHand">Lo pidió la persona: ahora. Si no, espera a que pase un rato desde la última vez.</param>
    /// <param name="now">Sin esperar, aunque sea automático.</param>
    public Task ScanAsync(long id, bool byHand = true, bool now = false) => Start(id, byHand, byHand || now, (source, u) => source.UpdateAsync(u));

    public async Task ScanAllAsync()
    {
        var db = await database.ConfigureAwait(false);
        foreach (var s in await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)) _ = ScanAsync(s.Id);
    }

    /// <summary>Deja de leerla. Lo leído queda, y la próxima vez sigue desde ahí.</summary>
    public void Cancel(long id) { lock (gate) if (jobs.TryGetValue(id, out var j)) j.Stop.Cancel(); }

    private async Task StopAsync(long id)
    {
        Task? work;
        lock (gate) { work = jobs.GetValueOrDefault(id)?.Work; if (work != null) jobs[id].Stop.Cancel(); }
        if (work != null) await work.ConfigureAwait(false);
    }

    private Task Start(long id, bool byHand, bool now, Func<ISource, SourceUpdate, Task> work)
    {
        lock (gate)
        {
            if (closing.IsCancellationRequested) return Task.CompletedTask;
            if (jobs.TryGetValue(id, out var running))
            {
                running.Again = true;
                running.ByHand |= byHand;
                if (now) running.Hurry.TrySetResult();
                return running.Work;
            }
            var job = jobs[id] = new Job(CancellationTokenSource.CreateLinkedTokenSource(closing.Token)) { ByHand = byHand };
            return job.Work = Task.Run(() => RunAsync(id, job, now, work));
        }
    }

    private async Task RunAsync(long id, Job job, bool now, Func<ISource, SourceUpdate, Task> work)
    {
        var (stop, failures, retry) = (job.Stop.Token, 0, (TimeSpan?)null);
        try
        {
            var db = await database.ConfigureAwait(false);
            if (!now)
            {
                (DateTime Ended, TimeSpan Took, int Failures) last;
                lock (gate) last = past.GetValueOrDefault(id);
                var wait = last.Ended + (last.Took * 3 > Rest ? last.Took * 3 : Rest) - DateTime.UtcNow;
                if (wait > TimeSpan.Zero) await Task.WhenAny(Task.Delay(wait < SoonAgain ? wait : SoonAgain, stop), job.Hurry.Task).ConfigureAwait(false);
                stop.ThrowIfCancellationRequested();
            }
            var source = await db.ReadAsync(s => s.Sources.Get(id), stop).ConfigureAwait(false);
            if (source == null || !Kinds.TryGetValue(source.Kind, out var open)) return;
            var local = source.Kind == SourceKind.Local;
            if (local) await localTurn.WaitAsync(stop).ConfigureAwait(false);
            var clock = System.Diagnostics.Stopwatch.StartNew();
            try
            {
                bool byHand;
                lock (gate)
                {
                    (byHand, failures) = (job.ByHand, past.GetValueOrDefault(id).Failures);
                    job.Again = job.ByHand = false;   // lo que pidan desde aquí es nuevo
                }
                Report(id, new(ScanPhase.Listing));
                doing($"leyendo la fuente {id}");
                await work(open(source), new(source, db, new Scanner(db, art, () => Merge), art, byHand, s => Report(id, s), stop)).ConfigureAwait(false);
                failures = 0;
            }
            catch (OperationCanceledException) when (stop.IsCancellationRequested) { Report(id, new(ScanPhase.Cancelled)); Log.Info(Area.Scan, $"Se dejó de leer la fuente {id}"); }
            catch (Exception e)
            {
                var trouble = (e as SourceTroubleException)?.Trouble ?? SourceTrouble.Other;
                var problem = new SourceProblem(trouble, Log.Error(Area.Source, $"No se pudo poner al día la fuente {id} ({source.Kind})", e));
                await db.WriteAsync(s => s.Sources.SetError(id, problem.ToString()), CancellationToken.None).ConfigureAwait(false);
                Report(id, new(ScanPhase.Failed) { Problem = problem });
                // Una carpeta que no está avisa al volver; lo que pide a la persona no se insiste.
                if (trouble == SourceTrouble.Other || trouble == SourceTrouble.Away && !local) retry = Retries[Math.Min(failures, Retries.Length - 1)];
                failures++;
            }
            finally
            {
                lock (gate) past[id] = (DateTime.UtcNow, clock.Elapsed, failures);
                if (local) localTurn.Release();
            }
        }
        catch (OperationCanceledException) { }   // se canceló mientras esperaba su turno
        catch (Exception e) { Log.Error(Area.Scan, $"Falló el trabajo de la fuente {id}", e); }
        finally { await EndAsync(id, job, retry).ConfigureAwait(false); }
    }

    private async Task EndAsync(long id, Job job, TimeSpan? retry)
    {
        bool again, settled;
        lock (gate)
        {
            jobs.Remove(id);
            again = job.Again && !job.Stop.IsCancellationRequested;
            settled = jobs.Count == 0 && !again && !closing.IsCancellationRequested;
        }
        job.Stop.Dispose();
        Changed?.Invoke();
        if (again) _ = ScanAsync(id, job.ByHand);
        else if (retry is { } after) _ = Task.Delay(after, closing.Token).ContinueWith(t => { if (t.IsCompletedSuccessfully) _ = ScanAsync(id, byHand: false); }, TaskScheduler.Default);
        if (!settled) return;
        doing("");
        try
        {
            var db = await database.ConfigureAwait(false);
            art.Prune(await db.ReadAsync(s => s.Albums.ArtPaths()).ConfigureAwait(false));
            Settled?.Invoke();
        }
        catch (Exception e) { Log.Error(Area.Scan, "Falló lo que sigue a una lectura", e); }
    }

    private void Report(long id, ScanState s) { lock (gate) states[id] = s; Changed?.Invoke(); }

    // ------------------------------------------------------------- opciones de una fuente

    private bool Merge => settings.Duplicates.Value == Settings.Duplicates.Merge;
    private void OnDuplicates() => _ = RegroupAsync();

    /// <summary>El nombre que le pone la persona; vacío: el suyo.</summary>
    public async Task RenameAsync(long id, string name) => await (await database.ConfigureAwait(false)).WriteAsync(s => s.Sources.SetLabel(id, name.Trim() is { Length: > 0 } own ? own : null)).ConfigureAwait(false);

    /// <summary>Por etiquetas o por carpetas (<see cref="Organize"/>): solo se reagrupa lo guardado.</summary>
    public async Task SetOrganizeAsync(long id, string organize)
    {
        await (await database.ConfigureAwait(false)).WriteAsync(s => s.Sources.SetOrganizeBy(id, organize)).ConfigureAwait(false);
        await RegroupAsync(id).ConfigureAwait(false);
    }

    /// <summary>Qué portada va primero (<see cref="CoverFrom"/>): se lee una por carpeta, sin volver a leer etiquetas.</summary>
    public async Task SetCoversAsync(long id, string from)
    {
        await StopAsync(id).ConfigureAwait(false);
        await (await database.ConfigureAwait(false)).WriteAsync(s => s.Sources.SetCoverFrom(id, from)).ConfigureAwait(false);
        await Start(id, byHand: true, now: true, (source, u) => source is IFileSource files ? u.Scanner.RefreshCoversAsync(id, files, u.Report, u.Cancel) : Task.CompletedTask).ConfigureAwait(false);
    }

    /// <summary>Vuelve a armar canciones, álbumes y artistas con lo guardado. Sin una fuente, todas.</summary>
    public async Task RegroupAsync(long id = 0)
    {
        Regrouping = true;
        Changed?.Invoke();
        try
        {
            var db = await database.ConfigureAwait(false);
            await db.WriteAsync(s => Librarian.Regroup(s, id != 0 ? [id] : [.. s.Sources.All().Select(x => x.Id)], Merge)).ConfigureAwait(false);
        }
        catch (Exception e) { Log.Error(Area.Scan, "No se pudo reorganizar la biblioteca", e); throw; }
        finally { Regrouping = false; Changed?.Invoke(); }
        Settled?.Invoke();
    }
}
