using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Navigation;
using Nimbeat.Texts;
using Nimbeat.Ui;

namespace Nimbeat.Player;

/// <summary>De dónde salió lo que suena: su nombre y la pantalla a la que se puede volver.</summary>
internal sealed record Origin(string Name, Place? Where = null)
{
    public static Origin Library => new(Tx.your_library, new("canciones"));
}

/// <summary>
/// El reproductor tal como lo ven las pantallas y las acciones: piden canciones de la biblioteca y leen qué suena, sin saber cómo se abre cada una. Hoy lleva todo a
/// <see cref="FilePlayer"/>, que solo toca archivos de este PC; el paso P3 cambia lo de adentro. Con <c>--muestra</c>, cuyos archivos no existen, hace como si sonara.
/// </summary>
internal sealed class Playback
{
    private readonly Hub hub;
    private readonly FilePlayer files;
    private readonly bool sample;
    private double loud = 1;   // el volumen antes de silenciar

    public Playback(Hub hub, FilePlayer files)
    {
        (this.hub, this.files, sample) = (hub, files, hub.App.Options.Sample);
        files.Changed += () => Changed?.Invoke();
        files.SongChanged += () => SongChanged?.Invoke();
    }

    /// <summary>Varias veces por segundo mientras suena: el avance, la pausa, el volumen, la salida.</summary>
    public event Action? Changed;
    /// <summary>Otra canción u otra cola.</summary>
    public event Action? SongChanged;

    public IReadOnlyList<Song> Queue => sample ? songs : files.Queue;
    public int Index => sample ? index : files.Index;
    public Song? Current => Index >= 0 && Index < Queue.Count ? Queue[Index] : null;
    public bool Playing => sample ? playing : files.Playing;
    public double Position => Stats?.Position ?? 0;
    public double Duration => Stats is { Duration: > 0 } s && s.Track == Index ? s.Duration : Current?.Seconds ?? 0;
    public Origin From { get; private set; } = Origin.Library;
    public string? Error => files.Error;
    public EngineStats? Stats => sample ? SampleStats() : files.Stats;
    public SongFormat? Format => sample ? SampleFormat() : files.FormatOf(files.Index);
    public SignalPath? Path => SignalPath.Of(Current?.Path ?? "", Format, Stats);
    public OutputMode Mode => files.Mode;
    /// <summary>La salida que suena o, si no suena nada, la elegida.</summary>
    public string DeviceName => Stats?.Output?.Device is { Length: > 0 } name ? name : files.Device?.Name ?? Tx.automatic;
    public FilePlayer Files => files;

    // ------------------------------------------------------------- órdenes

    /// <summary>Reemplaza la cola con esas canciones y empieza en una. Las que no tienen una copia que pueda sonar se saltan.</summary>
    public async Task PlayAsync(IReadOnlyList<SongRow> list, int start, Origin from, bool shuffle = false)
    {
        if (list.Count == 0) return;
        if (shuffle)
        {
            var mixed = list.ToArray();
            Random.Shared.Shuffle(mixed);
            (list, start) = (mixed, 0);
        }
        var found = new List<Song>();
        if (sample) found.AddRange(list.Select(s => SongOf(s, $@"C:\Música\{s.Artist}\{s.Album}\{s.Number:00} - {s.Title}.flac")));
        else
        {
            var copies = await (await hub.App.Library).ReadAsync(s => s.Instances.LocalCopies(list.Select(x => x.Id)));
            var paths = new Dictionary<long, string>();
            foreach (var c in copies) paths[c.TrackId] = System.IO.Path.Combine(c.Root, c.Path.Replace('/', System.IO.Path.DirectorySeparatorChar));   // la última es la de mejor calidad
            if (!paths.ContainsKey(list[start].Id)) { hub.Snack.Say(Tx.no_copy_now); return; }
            var chosen = list[start];
            (list, start) = ([.. list.Where(s => paths.ContainsKey(s.Id))], list.Take(start).Count(s => paths.ContainsKey(s.Id)));
            found.AddRange(list.Select(s => SongOf(s, paths[s.Id])));
        }
        From = from;
        if (sample) { (songs, index, playing, at) = (found, start, true, 0); Tell(); return; }
        await files.PlaySongsAsync(found, start);
    }

    /// <summary>Archivos y carpetas que no están en la biblioteca: los que se abren o se sueltan en la ventana.</summary>
    public Task OpenAsync(IReadOnlyList<string> paths)
    {
        From = new(Tx.from_file);
        return files.OpenAsync(paths);
    }

    /// <summary>Salta a una de la cola.</summary>
    public void Jump(int to)
    {
        if (sample) { (index, playing, at) = (to, true, 0); Tell(); } else hub.Run(() => files.PlayAsync(to));
    }

    public void Toggle()
    {
        if (!sample) { files.TogglePlay(); return; }
        playing = !playing;
        Changed?.Invoke();
    }

    public void Next() { if (Index + 1 < Queue.Count) Jump(Index + 1); }
    /// <summary>Al comienzo de la canción o, si recién empieza, a la anterior.</summary>
    public void Previous() { if (sample) Jump(at > 3 || index == 0 ? index : index - 1); else hub.Run(files.PreviousAsync); }

    public void Seek(double seconds)
    {
        if (!sample) { files.Seek(seconds); return; }
        at = seconds;
        Changed?.Invoke();
    }

    /// <summary>De 0 a 1.</summary>
    public double Volume
    {
        get => files.Volume;
        set { Muted = false; files.Volume = value; }
    }
    public bool Muted { get; private set; }
    public void Mute()
    {
        if (!Muted) loud = files.Volume;
        var on = !Muted;
        files.Volume = on ? 0 : loud > 0 ? loud : 0.5;
        Muted = on;
        Changed?.Invoke();
    }

    public Task SetOutputAsync(Device? device, OutputMode mode) => files.SetOutputAsync(device, mode, files.DsdToPcm);

    /// <summary>Una canción de la biblioteca con el archivo que va a sonar.</summary>
    private static Song SongOf(SongRow s, string path) => new(path, s.Title, s.Artist, s.Album, s.Id, s.AlbumId, s.ArtPath, s.DurationMs / 1000.0) { Row = s };

    private void Tell() { SongChanged?.Invoke(); Changed?.Invoke(); }

    // ------------------------------------------------------------- muestra

    private IReadOnlyList<Song> songs = [];
    private int index = -1;
    private bool playing;
    private double at;

    /// <summary>La muestra abre como la maqueta: «Un millón de años luz», por la mitad, en un Q11.</summary>
    public async Task StartSampleAsync()
    {
        var album = (await hub.Library.Albums(SourceKind.OwnSources)).Find(a => a.Title == "Canción Animal");
        if (!sample || album == null) return;
        await PlayAsync(await hub.Library.AlbumSongs(album.Id), 1, new(album.Title, new("album", Place.Key(album.Id))));
        at = 161;
        Tell();
    }

    public void ClearSample() { if (sample) { (songs, index, playing) = ([], -1, false); Tell(); } }

    private SongFormat? SampleFormat() => Current?.Row is { } r ? new(r.Formats?.Split(',')[0] ?? "FLAC", r.Dsd, r.Rate, r.Bits, 2, r.Kbps == 0 || r.Bits > 0 && r.Formats != "MP3", r.Kbps * 1000) : null;

    private EngineStats? SampleStats()
    {
        if (SampleFormat() is not { } f) return null;
        var rate = f.IsDsd ? 176_400 : f.Rate;
        return new(index, at, Current!.Seconds, !playing, false, 0, 0, 0, files.Volume, rate, f.IsDsd, false, false, "",
            new("exclusive", "FiiO Q11", true, false, false, rate, 24, f.IsDsd ? "DoP" : "PCM 24", 30, 0, 0, ""), 0);
    }
}
