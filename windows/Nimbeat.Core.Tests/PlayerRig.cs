using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;

namespace Nimbeat.Tests;

/// <summary>Un solo hilo con su propio reloj: lo que el reproductor deja para después corre aquí, y el tiempo avanza cuando la prueba lo dice.</summary>
internal sealed class Stage : TimeProvider
{
    private sealed class Loop(Stage stage) : SynchronizationContext
    {
        public override void Post(SendOrPostCallback d, object? state) => stage.ready.Enqueue(() => d(state));
        public override void Send(SendOrPostCallback d, object? state) => d(state);
    }

    private sealed class Alarm(Stage stage, TimerCallback act, object? state) : ITimer
    {
        public long At = long.MaxValue;
        public void Ring() { At = long.MaxValue; act(state); }
        public bool Change(TimeSpan due, TimeSpan period) { At = due == Timeout.InfiniteTimeSpan ? long.MaxValue : stage.Ms + (long)Math.Ceiling(due.TotalMilliseconds); return true; }
        public void Dispose() => stage.alarms.Remove(this);
        public ValueTask DisposeAsync() { Dispose(); return default; }
    }

    private readonly Queue<Action> ready = new();
    private readonly List<Alarm> alarms = [];
    public long Ms { get; private set; }

    public Stage() => SynchronizationContext.SetSynchronizationContext(new Loop(this));

    public override long TimestampFrequency => 1000;
    public override long GetTimestamp() => Ms;
    public override DateTimeOffset GetUtcNow() => DateTimeOffset.UnixEpoch.AddYears(57).AddMilliseconds(Ms);
    public override ITimer CreateTimer(TimerCallback act, object? state, TimeSpan due, TimeSpan period) { var a = new Alarm(this, act, state); a.Change(due, period); alarms.Add(a); return a; }

    public void Settle() { while (ready.TryDequeue(out var act)) act(); }

    /// <summary>Avanza el reloj. <paramref name="each"/>: lo que pasa en el mundo con cada tramo.</summary>
    public void Advance(long ms, Action<long>? each = null)
    {
        Settle();
        for (var end = Ms + ms; ;)
        {
            var next = alarms.Count == 0 ? long.MaxValue : alarms.Min(a => a.At);
            var to = Math.Min(next, end);
            if (to > Ms) { each?.Invoke(to - Ms); Ms = to; }
            foreach (var a in alarms.Where(a => a.At <= Ms).ToList()) a.Ring();
            Settle();
            if (Ms >= end && !alarms.Exists(a => a.At <= Ms)) return;
        }
    }
}

/// <summary>Un momento en que la música empezó a salir: por dónde, con qué ganancia y con qué volumen del DAC (null: no lo lleva).</summary>
internal sealed record Sound(string Device, double Gain, double? Db, int Track);

/// <summary>El motor y los DAC de mentira. Todo vale en el acto; lo que tarda se retiene con <see cref="Hold"/>.</summary>
internal sealed class FakeEngine : IPlayerEngine
{
    public static readonly OutputDevice Dac = new("{q11}", "usb:2972:0047", "FiiO Q11", OutputKind.Usb, false), Speakers = new("{spk}", "{spk}", "Altavoces", OutputKind.Speakers, true),
        Headphones = new("{jack}", "{jack}", "Audífonos", OutputKind.Wired, false);

    public List<OutputDevice> Connected { get; } = [Dac, Speakers];
    public Dictionary<string, DeviceVolume> Volumes { get; } = [];
    public Func<SongMedia, SongFormat> FormatOf { get; set; } = _ => Flac;
    /// <summary>Por qué no abre cada archivo.</summary>
    public Func<string, string?> Broken { get; set; } = _ => null;
    public Func<StartRequest, string?> Refuses { get; set; } = _ => null;
    public bool AcceptsVolume { get; set; } = true;

    public static readonly SongFormat Flac = new("FLAC", false, 96000, 24, 2, true, 0) { Seconds = 200 }, Cd = new("FLAC", false, 44100, 16, 2, true, 0) { Seconds = 200 },
        Dsd = new("DSF", true, 2822400, 1, 2, true, 0) { Seconds = 200 };

    private readonly Dictionary<int, SongFormat> formats = [];
    public string? Open_ { get; private set; }          // el dispositivo abierto
    public StartRequest? Request { get; private set; }
    public bool Paused { get; private set; }
    public bool Muted { get; private set; }
    public double Gain { get; private set; } = 1;
    public int Track { get; private set; }
    public int Decoding { get; private set; }
    public int Following { get; private set; }          // la que tiene para después; 0: ninguna
    public double At { get; set; }
    public bool Over { get; private set; }
    public string? Died { get; private set; }
    public Cut? Cut { get; set; }
    public List<Sound> Sounds { get; } = [];
    public List<string> Calls { get; } = [];
    public List<string> Asked { get; } = [];            // lo que se intentó abrir para después
    /// <summary>Se llama después de cada cambio: para revisar en todo momento lo que se oye.</summary>
    public Action? Watch { get; set; }

    public bool Sounding => Open_ != null && !Paused && Died == null;
    private double? Db => Open_ is { } id && Request!.Mode == OutputMode.Exclusive && Volumes.TryGetValue(id, out var v) ? v.Db : null;
    /// <summary>Lo que se oye, de 0 a 1.</summary>
    public double Level => !Sounding || Muted ? 0 : Gain * Math.Pow(10, (Db ?? 0) / 20);

    private T Change<T>(string what, Func<T> work)
    {
        var before = Sounding;
        var r = work();
        Calls.Add(what);
        if (Sounding && !before) Sounds.Add(new(Open_!, Muted ? 0 : Gain, Db, Track));
        Watch?.Invoke();
        return r;
    }
    private void Change(string what, Action work) => Change(what, () => { work(); return 0; });

    private bool Fails(SongMedia m, out OpenAnswer answer)
    {
        answer = Broken(m.Path!) is { } why ? new(null, Error: why, ReadFailed: why == "read") : new(FormatOf(m));
        return answer.Format == null;
    }
    private bool Fits(SongFormat f) => Open_ != null && formats.TryGetValue(Track, out var now) && now.Rate == f.Rate && now.IsDsd == f.IsDsd;

    public OpenAnswer Open(SongMedia song, int track) => Change("open", () =>
    {
        (Open_, Following, Over, Died) = (null, 0, false, null);
        if (Fails(song, out var a)) return a;
        (formats[track], Track, Decoding, At) = (a.Format!, track, track, 0);
        return a;
    });
    public OpenAnswer Next(SongMedia song, int track, int ifDecoding = -1)
    {
        Asked.Add(song.Path!);
        if (Fails(song, out var a)) return a;
        if (ifDecoding >= 0 && Decoding != ifDecoding) return new(null, Taken: true, Error: "taken");
        (formats[track], Following) = (a.Format!, track);
        return a with { Gapless = Fits(a.Format!) };
    }
    public bool ClearNext(int ifDecoding = -1) { if (ifDecoding >= 0 && Decoding != ifDecoding) return false; Following = 0; return true; }
    public OpenAnswer Jump(SongMedia song, int track) => Change("jump", () =>
    {
        if (Fails(song, out var a) || !Fits(a.Format!) || Over) return a;
        (formats[track], Track, Decoding, Following, At) = (a.Format!, track, track, 0, 0);
        return a with { Gapless = true, Signal = SignalOf(a.Format!) };
    });
    public OpenAnswer Advance() => Change("advance", () =>
    {
        (Open_, Over) = (null, false);
        (Track, Decoding, Following, At) = (Following, Following, 0, 0);
        return new OpenAnswer(formats[Track]);
    });
    public StartAnswer Start(StartRequest r) => Change("start", () =>
    {
        var d = Connected.Find(x => x.Id == r.DeviceId);
        if (d == null) return Refused("gone");
        if (Refuses(r) is { } why) return Refused(why);
        (Open_, Request, Over, Died) = (d.Id, r, false, null);
        return new StartAnswer(Output(), SignalOf(formats[Track]), r.DsdToPcm, [new(96000, 24)]);
    });
    private static StartAnswer Refused(string why) => new(null, null, false, [new(48000, 16)], why, why, 96000, 24, 16);
    public void Stop() => Change("stop", () => { (Open_, Following) = (null, 0); });
    public bool Seek(int track, double seconds) { if (track != Track) return false; At = seconds; return true; }

    private Signal SignalOf(SongFormat f)
    {
        var dop = f.IsDsd && !Request!.DsdToPcm && Request.Mode == OutputMode.Exclusive;
        var touches = (f.IsDsd && !dop ? Touch.Conversion : 0) | (Gain != 1 && !dop ? Touch.Volume : 0) | (Muted ? Touch.Mute : 0);
        return new(f.IsDsd && !dop ? Conversion.DsdToPcm : Conversion.None, f.Rate, f.Bits, dop ? 176400 : f.Rate, 24, dop ? "dop" : "pcm", 0, touches);
    }
    private OutputStats Output() => new(Request!.Mode == OutputMode.Exclusive ? "exclusive" : "shared", Connected.Find(x => x.Id == Open_)?.Name ?? "", !Over && Died == null, Over, Died == "gone", 96000, 24, "PCM 24", 30, 0, 0)
        { DeviceId = Open_!, Died = Died != null, Reason = Died ?? "", Error = Died ?? "", Stage = "play", Code = "0x0" };

    public EngineStats Stats() => new(Track, At, formats.GetValueOrDefault(Track)?.Seconds ?? 0)
    {
        Paused = Paused, HasNext = Following != 0, NextTrack = Following, DecoderTrack = Decoding, Heard = Open_ != null ? SignalOf(formats[Track]) : null, Interrupted = Cut, Output = Open_ == null ? null : Output(),
    };

    public void Pause(bool on) => Change(on ? "pause" : "sound", () => { Paused = on; });
    public void Volume(double gain) => Change("gain", () => { Gain = gain; });
    public void Mute(bool on) => Change("mute", () => { Muted = on; });
    public void Dsp(double[] config) { }
    public void ReplayGain(int mode, double untaggedDb, bool preventClipping) { }
    public IReadOnlyList<OutputDevice> Devices() => [.. Connected];
    public DeviceCaps Caps(string id, OutputMode mode) => mode == OutputMode.Shared ? new([48000], []) : new([96000], [new(96000, 24), new(176400, 24)]);
    public DeviceVolume? DeviceVolume(string id) => Volumes.GetValueOrDefault(id);
    public bool SetDeviceVolume(string id, double db)
    {
        if (!AcceptsVolume || !Volumes.TryGetValue(id, out var v)) return false;
        Change("dac", () => { Volumes[id] = v with { Db = Math.Clamp(db, v.MinDb, 0) }; });
        return true;
    }
    public event Action? DevicesChanged;

    // ------------------------------------------------------------- lo que pasa afuera

    /// <summary>La canción llegó al final: el motor sigue con la que tiene, si cabe; si no, la salida termina.</summary>
    public void FinishSong() => Change("fin", () =>
    {
        if (Following != 0 && Fits(formats[Following])) (Track, Decoding, Following, At) = (Following, Following, 0, 0); else Over = true;
    });
    public void Play(long ms) { if (!Sounding || Over) return; At += ms / 1000.0; if (At >= formats[Track].Seconds) FinishSong(); }
    /// <summary>La salida se muere; con <paramref name="away"/>, además ya no está.</summary>
    public void Die(bool away)
    {
        if (away) Connected.RemoveAll(d => d.Id == Open_);
        Change("muere", () => { Died = away ? "gone" : "timeout"; });
        if (away) DevicesChanged?.Invoke();
    }
    public void Unplug(OutputDevice d) { Connected.Remove(d); if (Open_ == d.Id) Change("muere", () => { Died = "gone"; }); DevicesChanged?.Invoke(); }
    public void Plug(OutputDevice d) { if (!Connected.Contains(d)) Connected.Add(d); DevicesChanged?.Invoke(); }
}

/// <summary>Las canciones: la ruta de cada una es su nombre. Las que están en <see cref="Slow"/> no llegan hasta que se las suelta.</summary>
internal sealed class FakeSongs : ISongLoader
{
    public Dictionary<string, TaskCompletionSource> Slow { get; } = [];
    public Func<string, Exception?> Fails { get; set; } = _ => null;
    public async Task<SongMedia> OpenAsync(Song song, CancellationToken stop)
    {
        if (Slow.TryGetValue(song.Title, out var wait)) await wait.Task.WaitAsync(stop);
        return Fails(song.Title) is { } e ? throw e : new(song.Title);
    }
    public Task<SongCopy?> AlternativeAsync(Song song, CopyPolicy policy, IReadOnlySet<long> tried) => Task.FromResult<SongCopy?>(null);
    public Task<IReadOnlyList<SongCopy?>> ChooseAsync(IReadOnlyList<(Song Song, CopyPolicy Policy)> songs) => Task.FromResult<IReadOnlyList<SongCopy?>>([.. songs.Select(s => s.Song.Copy)]);
}

/// <summary>Lo que corre aparte: en el acto o, con <paramref name="dice"/>, tardando un rato antes de hacerlo y otro antes de avisar.</summary>
internal sealed class Aside(Stage stage, Random? dice) : IBackground
{
    public async Task<T> Run<T>(Func<T> work)
    {
        if (dice == null) return work();
        await Task.Delay(TimeSpan.FromMilliseconds(dice.Next(40)), stage);
        var r = work();
        await Task.Delay(TimeSpan.FromMilliseconds(dice.Next(40)), stage);
        return r;
    }
}

internal sealed class Rig : IDisposable
{
    public Stage Stage { get; } = new();
    public FakeEngine Engine { get; } = new();
    public FakeSongs Songs { get; } = new();
    public AppSettings Settings { get; } = new(null);
    public MusicPlayer Player { get; }
    public List<string> Said { get; } = [];
    public bool Online { get; set; } = true;

    public Rig(Action<Rig>? before = null, Random? slow = null)
    {
        before?.Invoke(this);
        Player = new(new(Engine, Songs, Settings, Stage, new Aside(Stage, slow), () => Online));
        Player.Said += (text, _) => Said.Add(text);
        _ = Player.ReadDevices();
        Stage.Advance(100);
    }

    public static List<Song> List(int n, string prefix = "c") => [.. Enumerable.Range(1, n).Select(i => new Song(prefix + i, "Ana", "Uno") { File = prefix + i })];
    public static Song Cloud(string name)
    {
        var i = new InstanceEntity(1, name, "", name, "", "r", 1, 1, "FLAC", name, "Ana", "Uno", "Ana", "", 0, 1, 1, 200_000, 96000, 24, 2, 0, "", "", false, 0, 1);
        return new(name, "Ana", "Uno") { Copy = new(i, new(SourceKind.Dropbox, "Dropbox", "/"), null, 1, true, "", true, CopyMode.Settings) };
    }

    public void Play(IReadOnlyList<Song> list, int start = 0) { Player.PlayAll(list, start, new("x")); Run(600); }
    /// <summary>Pasa el tiempo, también para lo que suena.</summary>
    public void Run(long ms = 600) => Stage.Advance(ms, Engine.Play);
    /// <summary>Termina la canción de ahora.</summary>
    public void Finish() { Engine.At = 199.9; Run(1500); }

    public string Now => Player.Current?.Title ?? "";
    public string[] Coming => [.. Player.Upcoming.Select(s => s.Title)];
    public void Dispose() { Settings.Dispose(); SynchronizationContext.SetSynchronizationContext(null); }
}
