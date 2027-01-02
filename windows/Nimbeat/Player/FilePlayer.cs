using Microsoft.UI.Dispatching;
using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>Una canción de la cola. Las que no son de la biblioteca no llevan ids.</summary>
internal sealed record Song(string Path, string Title, string Artist, string Album, long TrackId = 0, long AlbumId = 0, string? ArtPath = null, double Seconds = 0)
{
    public Nimbeat.Data.SongRow? Row { get; init; }
}

/// <summary>
/// El reproductor de archivos sueltos, mientras llega el definitivo (paso P3): una cola de archivos, encadenados sin pausa cuando el formato coincide. Todo lo público se
/// usa desde el hilo de la interfaz; lo que puede esperar corre aparte, de a una orden por vez. El id de pista que se le
/// da al motor es la posición en la cola.
/// </summary>
internal sealed partial class FilePlayer : IDisposable
{
    public static IEnumerable<string> FileTypes => Extensions;
    private static readonly HashSet<string> Extensions = new(StringComparer.OrdinalIgnoreCase)
    {
        ".flac", ".wav", ".w64", ".aif", ".aiff", ".caf", ".m4a", ".mp3", ".aac", ".ogg", ".opus", ".ape", ".wv", ".tta", ".dsf", ".dff",
    };

    private readonly Lazy<AudioEngine> lazy = new(() => new AudioEngine());   // en el arranque seguro no se llega a cargar
    private readonly bool silent;
    private readonly SemaphoreSlim commands = new(1, 1);
    private readonly DispatcherQueueTimer timer;
    private readonly Dictionary<int, SongFormat> formats = [];
    private readonly Dictionary<int, SlowSource> arriving = [];
    private readonly Lock shared = new();   // formats y arriving
    private int order;                       // cada orden nueva deja sin efecto a las que esperan
    private double volume = 1;
    private double resumeAt;                 // dónde quedó la canción cuando se desconectó el dispositivo

    public FilePlayer(DispatcherQueue ui, Measures measures, bool silent)
    {
        (Measures, this.silent) = (measures, silent);
        timer = ui.CreateTimer();
        timer.Interval = TimeSpan.FromMilliseconds(200);
        timer.Tick += (_, _) => Poll();
    }

    private AudioEngine audio => lazy.Value;
    public Measures Measures { get; }
    public IReadOnlyList<Song> Queue { get; private set; } = [];
    public int Index { get; private set; } = -1;
    public Song? Current => Index >= 0 && Index < Queue.Count ? Queue[Index] : null;
    public EngineStats? Stats { get; private set; }
    public bool Playing { get; private set; }
    public string? Error { get; private set; }

    public Device? Device { get; private set; }          // null: el predeterminado de Windows
    public OutputMode Mode { get; private set; } = OutputMode.Exclusive;
    public bool DsdToPcm { get; private set; }
    public int SlowKilobytes { get; private set; }       // 0: sin simular la red

    /// <summary>Cambió la posición o el estado: varias veces por segundo mientras suena.</summary>
    public event Action? Changed;
    /// <summary>Cambió la canción o la cola.</summary>
    public event Action? SongChanged;

    public SongFormat? FormatOf(int index) { lock (shared) return formats.GetValueOrDefault(index); }
    public double? ArrivedOf(int index) { lock (shared) return arriving.TryGetValue(index, out var s) ? s.Progress : null; }

    // ------------------------------------------------------------- cola

    /// <summary>Reemplaza la cola con estos archivos y carpetas, y empieza a sonar.</summary>
    public async Task OpenAsync(IReadOnlyList<string> paths)
    {
        if (silent) { Fail(Tx.safe_body); return; }
        var songs = await Task.Run(() => Find(paths));
        if (songs.Count == 0) { Fail(Tx.nothing_to_play); return; }
        lock (shared) formats.Clear();
        Queue = songs;
        await PlayAsync(0);
    }

    /// <summary>Lo mismo con canciones cuyo archivo ya se sabe.</summary>
    public async Task PlaySongsAsync(IReadOnlyList<Song> songs, int start)
    {
        if (silent) { Fail(Tx.safe_body); return; }
        lock (shared) formats.Clear();
        Queue = songs;
        await PlayAsync(start);
    }

    private static List<Song> Find(IReadOnlyList<string> paths)
    {
        var files = new List<string>();
        foreach (var p in paths)
        {
            if (Directory.Exists(p))
                files.AddRange(Directory.EnumerateFiles(p, "*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true })
                    .Where(IsSong).Order(StringComparer.OrdinalIgnoreCase).Take(500));
            else if (IsSong(p) && File.Exists(p)) files.Add(p);
        }
        Log.Info(Area.App, $"Abrir {files.Count} archivos");
        return files.ConvertAll(f =>
        {
            var (title, artist, album) = AudioEngine.Tags(f);
            return new Song(f, title.Length > 0 ? title : Path.GetFileNameWithoutExtension(f), artist, album);
        });
    }

    private static bool IsSong(string path) => Extensions.Contains(Path.GetExtension(path));

    // ------------------------------------------------------------- órdenes

    public Task PlayAsync(int index, double from = 0, bool paused = false)
    {
        if (index < 0 || index >= Queue.Count) return Task.CompletedTask;
        Index = index;
        resumeAt = 0;
        Playing = !paused;
        Error = null;
        SongChanged?.Invoke();
        var song = Queue[index];
        return RunAsync(() =>
        {
            CancelArriving();
            audio.Pause(paused);
            Remember(index, Open(song.Path, index, next: false));
            if (from > 0) audio.Seek(index, from);
            StartOutput();
            QueueNext(index);
        });
    }

    public void TogglePlay()
    {
        if (Current == null) return;
        if (Stats?.Output is not { Running: true }) { _ = PlayAsync(Index, resumeAt); return; }
        Playing = !Playing;
        audio.Pause(!Playing);
        Changed?.Invoke();
    }

    public Task NextAsync() => Index + 1 < Queue.Count ? PlayAsync(Index + 1) : Task.CompletedTask;
    /// <summary>Al comienzo de la canción o, si recién empieza, a la anterior.</summary>
    public Task PreviousAsync() => PlayAsync(Stats?.Position > 3 || Index == 0 ? Index : Index - 1);

    public void Seek(double seconds)
    {
        var index = Index;
        if (Stats?.Output is not { Running: true }) { _ = PlayAsync(index, seconds, !Playing); return; }
        _ = RunAsync(() => audio.Seek(index, seconds), latest: false);
    }

    public double Volume
    {
        get => volume;
        set { volume = Math.Clamp(value, 0, 1); if (!silent) audio.Volume(volume); Changed?.Invoke(); }
    }

    /// <summary>Cambia la salida y sigue desde el mismo punto.</summary>
    public Task SetOutputAsync(Device? device, OutputMode mode, bool dsdToPcm)
    {
        if (silent) return Task.CompletedTask;
        if (device == Device && mode == Mode && dsdToPcm == DsdToPcm) return Task.CompletedTask;
        (Device, Mode, DsdToPcm) = (device, mode, dsdToPcm);
        Measures.Add($"Salida: {device?.Name ?? "predeterminada"}, {Name(mode)}{(dsdToPcm ? ", DSD a PCM" : "")}");
        return Current == null ? Task.CompletedTask : PlayAsync(Index, Stats?.Position ?? 0, !Playing);
    }

    public Task SetSlowAsync(int kilobytesPerSecond)
    {
        if (kilobytesPerSecond == SlowKilobytes) return Task.CompletedTask;
        SlowKilobytes = kilobytesPerSecond;
        Measures.Add(kilobytesPerSecond > 0 ? $"Red lenta: {kilobytesPerSecond} KB/s" : "Red lenta: apagada");
        return Current == null ? Task.CompletedTask : PlayAsync(Index, 0, !Playing);
    }

    public static string Name(OutputMode m) => m switch { OutputMode.Exclusive => "exclusivo", OutputMode.Shared => "compartido", _ => "sin sonido" };

    // ------------------------------------------------------------- por dentro

    private async Task RunAsync(Action work, bool latest = true)
    {
        var mine = latest ? ++order : order;
        if (latest) lock (shared) foreach (var s in arriving.Values) s.Cancel();   // que no quede nadie esperando a la red
        timer.Start();
        await commands.WaitAsync();
        try
        {
            if (mine == order) await Task.Run(work);
        }
        catch (EngineException e)
        {
            var code = Log.Error(Area.Engine, $"{e.Message} (motivo: {e.Reason})");
            if (mine == order) Fail($"{e.Message} {Tx.error_code(code)}");
        }
        catch (Exception e)   // falta la DLL del motor, o un error de la app
        {
            var code = Log.Error(Area.Engine, "No se pudo cumplir una orden del reproductor", e);
            if (mine == order) Fail($"{Tx.pl_couldnt_open} {Tx.error_code(code)}");
        }
        finally { commands.Release(); }
        Poll();
    }

    private void Fail(string message)
    {
        Error = message;
        Playing = false;
        Measures.Add("Error: " + message);
        Changed?.Invoke();
    }

    private void StartOutput()
    {
        var (output, accepted) = audio.Start(Device?.Id ?? "", Mode, DsdToPcm);
        Log.Info(Area.Output, $"Abierta: {output.Kind} · {output.Device} · {output.Format} · {output.Rate} Hz · {output.BufferMs:0.#} ms");
        var rates = string.Join(", ", accepted.Select(r => Fmt.KHz(r)));
        if (rates.Length > 0) Measures.Rates = $"{Name(Mode)}: {rates}";
    }

    private SongFormat Open(string path, int index, bool next)
    {
        if (SlowKilobytes == 0) return next ? audio.Next(path, index) : audio.Open(path, index);
        var source = new SlowSource(path, SlowKilobytes);
        lock (shared) arriving[index] = source;
        return next ? audio.Next(source, index) : audio.Open(source, index);
    }

    private void Remember(int index, SongFormat f) { lock (shared) formats[index] = f; }

    private void CancelArriving()
    {
        lock (shared)
        {
            foreach (var s in arriving.Values) s.Cancel();
            arriving.Clear();
        }
    }

    // La siguiente que se pueda abrir.
    private void QueueNext(int after)
    {
        for (var i = after + 1; i < Queue.Count; i++)
        {
            try { Remember(i, Open(Queue[i].Path, i, next: true)); return; }
            catch (EngineException e) { Log.Warn(Area.Engine, $"Se salta una canción de la cola: {e.Message}"); Measures.Add($"Se salta «{Queue[i].Title}»: {e.Message}"); }
        }
    }

    private void Poll()
    {
        if (commands.CurrentCount == 0 || Index < 0 || !lazy.IsValueCreated) { Changed?.Invoke(); return; }
        EngineStats s;
        try { s = audio.Stats(); }
        catch (EngineException e) { Log.Error(Area.Engine, "El motor no informó cómo va", e); return; }
        Stats = s;
        if (s.Output == null) { timer.Stop(); Changed?.Invoke(); return; }

        if (s.Track != Index && s.Output.Running)   // el motor encadenó la siguiente sin pausa
        {
            Measures.Song(Queue[Index], FormatOf(Index), s, "sin pausa");
            Index = s.Track;
            SongChanged?.Invoke();
            _ = RunAsync(() => QueueNext(s.Track), latest: false);
        }
        else if (s.Output.Disconnected)
        {
            resumeAt = s.Position;
            Log.Warn(Area.Output, $"Se desconectó {s.Output.Device}");
            Fail(Tx.output_gone(s.Output.Device));
            _ = RunAsync(audio.Stop);
        }
        else if (!s.Output.Running && s.Output.Error.Length > 0)
        {
            Log.Error(Area.Output, $"Se cortó la salida: {s.Output.Error}");
            Fail(s.Output.Error);
            _ = RunAsync(audio.Stop);
        }
        else if (s.Output.Finished)
        {
            Measures.Song(Queue[Index], FormatOf(Index), s, s.HasNext ? "cambio de formato" : "fin de la cola");
            if (s.HasNext)   // otro formato: hay que abrir la salida de nuevo
            {
                var next = Index = s.NextTrack;
                SongChanged?.Invoke();
                _ = RunAsync(() =>
                {
                    audio.Advance();
                    StartOutput();
                    QueueNext(next);
                }, latest: false);
            }
            else
            {
                Playing = false;
                _ = RunAsync(audio.Stop);
            }
        }
        Changed?.Invoke();
    }

    public void Dispose()
    {
        timer.Stop();
        CancelArriving();
        if (lazy.IsValueCreated) audio.Dispose();
    }
}
