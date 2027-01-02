using Nimbeat.Diagnostics;

namespace Nimbeat.Scan;

/// <summary>
/// Vigila las carpetas de este PC: dice cuándo cambió algo que sea música, y cuándo una se fue (se desconectó su disco) o volvió. Windows avisa archivo por archivo y a veces se salta
/// avisos: aquí se juntan hasta que hay calma, y un aviso perdido cuenta como un cambio. Nunca se mira qué cambió: eso lo sabe el escaneo.
/// </summary>
/// <param name="changed">Hay que volver a escanear esa fuente. Desde cualquier hilo.</param>
/// <param name="present">La carpeta de esa fuente se fue (false) o volvió (true).</param>
public sealed class FolderWatch : IDisposable
{
    /// <summary>Un disco que se puede desconectar no se vigila: Windows no dejaría expulsarlo. Se mira si sigue ahí.</summary>
    public sealed record Folder(long Id, string Root, bool Portable);

    private sealed class Watched(Folder folder) : IDisposable
    {
        public readonly Folder Folder = folder;
        public FileSystemWatcher? Watcher;
        public bool Present = true, Checking;
        /// <summary>Milisegundos del primer y del último aviso sin atender; 0: nada.</summary>
        public long First, Last, Checked;
        public void Dispose() => Watcher?.Dispose();
    }

    private readonly Action<long> changed;
    private readonly Action<long, bool> present;
    private readonly TimeSpan calm, most, check;
    private readonly Lock gate = new();
    private readonly Dictionary<long, Watched> all = [];
    private readonly Timer timer;
    private bool done;

    /// <param name="calm">Sin avisos durante este rato, se da por terminado el cambio (copiar un álbum son cientos).</param>
    /// <param name="most">Aunque no haya calma, no se espera más que esto.</param>
    /// <param name="check">Cada cuánto se mira si la carpeta sigue ahí.</param>
    public FolderWatch(Action<long> changed, Action<long, bool> present, TimeSpan? calm = null, TimeSpan? most = null, TimeSpan? check = null)
    {
        (this.changed, this.present) = (changed, present);
        (this.calm, this.most, this.check) = (calm ?? TimeSpan.FromSeconds(3), most ?? TimeSpan.FromSeconds(45), check ?? TimeSpan.FromSeconds(15));
        var every = TimeSpan.FromMilliseconds(Math.Clamp(Math.Min(this.calm.TotalMilliseconds, this.check.TotalMilliseconds) / 3, 20, 1000));
        timer = new Timer(_ => Tick(), null, every, every);
    }

    /// <summary>Las carpetas que hay que vigilar ahora.</summary>
    public void Set(IReadOnlyCollection<Folder> folders)
    {
        lock (gate)
        {
            if (done) return;
            foreach (var w in all.Values.Where(w => !folders.Contains(w.Folder)).ToList()) { w.Dispose(); all.Remove(w.Folder.Id); }
            foreach (var f in folders) all.TryAdd(f.Id, new(f));   // el vigilante lo pone Check: puede tardar en un disco dormido
        }
    }

    private void Tick()
    {
        var (now, due) = (Environment.TickCount64, new List<long>());
        lock (gate)
        {
            if (done) return;
            foreach (var w in all.Values)
            {
                if (w.First != 0 && (now - w.Last >= calm.TotalMilliseconds || now - w.First >= most.TotalMilliseconds)) { w.First = 0; due.Add(w.Folder.Id); }
                if (w.Checking || w.Checked != 0 && now - w.Checked < check.TotalMilliseconds) continue;
                (w.Checking, w.Checked) = (true, now);
                _ = Task.Run(() => Check(w));   // cada una por su lado: una unidad de red caída puede tardar en responder
            }
        }
        foreach (var id in due) changed(id);
    }

    private void Check(Watched w)
    {
        var (there, was, fresh) = (Directory.Exists(w.Folder.Root), true, false);
        FileSystemWatcher? made = null;
        try { if (there && !w.Folder.Portable && w.Watcher == null) made = Watch(w); }
        catch (Exception e) when (e is IOException or ArgumentException or UnauthorizedAccessException or PlatformNotSupportedException) { Log.Warn(Area.Scan, "Windows no deja vigilar una carpeta: se pone al día al abrir la app", e); }
        lock (gate)
        {
            w.Checking = false;
            if (done || all.GetValueOrDefault(w.Folder.Id) != w) { made?.Dispose(); return; }
            (was, w.Present) = (w.Present, there);
            if (!there) { w.Watcher?.Dispose(); w.Watcher = null; }
            else if (made != null) { w.Watcher = made; fresh = true; }
        }
        if (fresh) Log.Info(Area.Scan, $"Se vigila la carpeta de la fuente {w.Folder.Id}");
        if (was != there) present(w.Folder.Id, there);
    }

    private FileSystemWatcher Watch(Watched w)
    {
        var f = new FileSystemWatcher(w.Folder.Root)
        {
            IncludeSubdirectories = true, InternalBufferSize = 64 * 1024, NotifyFilter = NotifyFilters.FileName | NotifyFilters.DirectoryName | NotifyFilters.LastWrite | NotifyFilters.Size,
        };
        f.Changed += (_, e) => { if (Matters(e.Name)) Mark(w); };
        f.Created += (_, e) => { if (Matters(e.Name) || Directory.Exists(e.FullPath)) Mark(w); };
        f.Deleted += (_, _) => Mark(w);   // lo borrado ya no dice si era una carpeta
        f.Renamed += (_, e) => { if (Matters(e.Name) || Matters(e.OldName) || Directory.Exists(e.FullPath)) Mark(w); };
        f.Error += (_, e) =>
        {
            Log.Warn(Area.Scan, "Se perdieron avisos de cambios en una carpeta: se escanea entera", e.GetException());
            // Si fueron demasiados a la vez, el vigilante sigue; si no, ya no sirve y se pone otro.
            if (e.GetException() is not InternalBufferOverflowException)
                lock (gate) { if (w.Watcher == f) { w.Watcher = null; w.Checked = 0; } f.Dispose(); }
            Mark(w);
        };
        f.EnableRaisingEvents = true;
        return f;
    }

    private static bool Matters(string? name) => name != null && (AudioFiles.IsSong(name) || AudioFiles.IsPicture(name));

    private void Mark(Watched w)
    {
        lock (gate)
        {
            w.Last = Environment.TickCount64;
            if (w.First == 0) w.First = w.Last;
        }
    }

    public void Dispose()
    {
        lock (gate)
        {
            done = true;
            foreach (var w in all.Values) w.Dispose();
            all.Clear();
        }
        timer.Dispose();
    }
}
