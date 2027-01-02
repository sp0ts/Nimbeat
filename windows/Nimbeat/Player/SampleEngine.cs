using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>Con <c>--muestra</c>, las canciones no existen en el disco: se entregan igual, y <see cref="SampleEngine"/> hace como si sonaran.</summary>
internal sealed class SampleSongs(ISongLoader real) : ISongLoader
{
    public Task<SongMedia> OpenAsync(Song song, CancellationToken stop) => Task.FromResult(new SongMedia(song.Path));
    public Task<SongCopy?> AlternativeAsync(Song song, CopyPolicy policy, IReadOnlySet<long> tried) => real.AlternativeAsync(song, policy, tried);
    public Task<IReadOnlyList<SongCopy?>> ChooseAsync(IReadOnlyList<(Song Song, CopyPolicy Policy)> songs) => real.ChooseAsync(songs);
}

/// <summary>
/// El motor de la muestra: los equipos de la maqueta (un FiiO Q11, unos audífonos Bluetooth, unos con cable y los altavoces del PC), sin sonido. El reproductor es el de verdad, así que la
/// cola, los botones y la ruta se comportan igual.
/// </summary>
/// <param name="find">La canción de la cola con ese número.</param>
/// <param name="still">El tiempo no avanza: para que las capturas salgan siempre iguales.</param>
internal sealed class SampleEngine(Func<int, Song?> find, bool still) : IPlayerEngine
{
    public const string Dac = "usb:2972:0047";
    /// <summary>Uno que se conoció antes y no está conectado.</summary>
    public const string OldDac = "usb:0661:0883";
    private static readonly int[] Rates = [44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000], Plain = [44100, 48000, 96000, 192000];
    private static OutputDevice[] All =>
    [
        new("q11", Dac, "FiiO Q11", OutputKind.Usb, true), new("xm5", "xm5", "WH-1000XM5", OutputKind.Bluetooth, false), new("jack", "jack", Tx.English ? "Headphones" : "Audífonos", OutputKind.Wired, false),
        new("spk", "spk", Tx.English ? "PC speakers" : "Altavoces del PC", OutputKind.Speakers, false),
    ];
    /// <summary>El Q11 de la muestra pasa a tener volumen propio: para ver lo que cambia en su página.</summary>
    public bool OwnVolume { get; set; }
    /// <summary>Cuántas muestras dice que saturaron.</summary>
    public long Clips { get; set; }
    private double[] dsp = [0, 0, 0, 0, 0];
    private int replayGain;
    private readonly Lock gate = new();
    private readonly Dictionary<int, SongFormat> formats = [];
    private int track, next;
    private double at, gain = 1;
    private long since = Environment.TickCount64;
    private bool paused = true, muted;
    private StartRequest? open;

    private SongFormat FormatOf(int key)
    {
        if (find(key) is not { Copy: { } c } s) return new("FLAC", false, 44100, 16, 2, true, 0) { Seconds = 200 };
        var (i, dsd) = (c.File, c.File.Format is "DSF" or "DFF");
        var lossless = Quality.IsLossless(i.Format);
        return new(i.Format, dsd, i.SampleRate, dsd ? 1 : lossless ? i.BitDepth : 32, 2, lossless, i.BitrateKbps * 1000) { Seconds = s.Seconds, FloatSource = !lossless };
    }

    // El tiempo que pasó desde la última vez que se miró.
    private void Advance(bool end = true)
    {
        var now = Environment.TickCount64;
        if (open != null && !paused && !still) at += (now - since) / 1000.0;
        since = now;
        if (end && at >= Length && next != 0 && Fits(formats[next])) (track, next, at) = (next, 0, 0);
    }
    // Como el motor de verdad: sin cerrar la salida solo si va en el mismo formato.
    private bool Fits(SongFormat f) => open != null && formats.TryGetValue(track, out var now) && RateOf(now) == RateOf(f) && Dop(now) == Dop(f);
    private double Length => formats.GetValueOrDefault(track)?.Seconds ?? 0;

    private OpenAnswer Take(int key, bool gapless) { var f = formats[key] = FormatOf(key); return new(f, gapless, Signal: SignalOf(f)); }
    public OpenAnswer Open(SongMedia song, int key) { lock (gate) { (open, track, next, at) = (null, key, 0, 0); return Take(key, false); } }
    public OpenAnswer Next(SongMedia song, int key, int ifDecoding) { lock (gate) { next = key; return Take(key, Fits(FormatOf(key))); } }
    public OpenAnswer Jump(SongMedia song, int key) 
    {
        lock (gate)
        {
            if (!Fits(FormatOf(key))) return Take(key, false);
            (track, next, at) = (key, 0, 0);
            return Take(key, true);
        }
    }
    public bool ClearNext(int ifDecoding) { lock (gate) next = 0; return true; }
    OpenAnswer IPlayerEngine.Advance() { lock (gate) return Take(track = next, true); }
    public StartAnswer Start(StartRequest r) { lock (gate) { Advance(end: false); open = r; return new(Output(), SignalOf(formats[track]), r.DsdToPcm, [new(384000, 16), new(384000, 24), new(384000, 32)]); } }
    public void Stop() { lock (gate) open = null; }
    public bool Seek(int key, double seconds) { lock (gate) { if (key != track) return false; Advance(); at = seconds; return true; } }

    private bool Exclusive => open?.Mode == OutputMode.Exclusive;
    private bool Dop(SongFormat f) => f.IsDsd && Exclusive && !open!.DsdToPcm;
    private int RateOf(SongFormat f) => !Exclusive ? 48000 : Dop(f) ? f.Rate / 16 : f.IsDsd ? 88200 : f.Rate;
    private Signal SignalOf(SongFormat f)
    {
        var (dop, rate) = (Dop(f), RateOf(f));
        var how = f.IsDsd && !dop ? Conversion.DsdToPcm : rate != f.Rate && !dop ? Conversion.Resample : Conversion.None;
        var touches = (how != Conversion.None ? Touch.Conversion : 0) | (gain != 1 && !dop ? Touch.Volume : 0) | (muted ? Touch.Mute : 0);
        if (!dop) touches |= (dsp[0] > 0 ? Touch.Equalizer : 0) | (dsp[2] != 0 ? Touch.Balance : 0) | (dsp[3] > 0 ? Touch.Crossfeed : 0) | (replayGain > 0 ? Touch.ReplayGain : 0);
        return new(how, f.Rate, f.Bits, rate, f.FloatSource && Exclusive ? 32 : 24, dop ? "dop" : "pcm", replayGain > 0 && !dop ? -6.2 : 0, touches);
    }
    private OutputStats Output()
    {
        var f = formats[track];
        return new(Exclusive ? "exclusive" : "shared", Array.Find(All, d => d.Id == open!.DeviceId)?.Name ?? "", at < Length, at >= Length, false, RateOf(f), 24, Exclusive ? "PCM 24" : "float", 30, 0, 0) { DeviceId = open!.DeviceId };
    }

    public EngineStats Stats()
    {
        lock (gate)
        {
            Advance();
            if (open == null) return new(track, at, Length);
            var f = formats[track];
            return new(track, Math.Min(at, Length), Length) { Paused = paused, HasNext = next != 0, NextTrack = next, DecoderTrack = track, WireRate = RateOf(f), Buffered = (long)(RateOf(f) * 0.98), Volume = gain, Heard = SignalOf(f), Clips = dsp[0] > 0 ? Clips : 0, Output = Output() };
        }
    }

    public void Pause(bool on) { lock (gate) { Advance(); paused = on; } }
    public void Volume(double to) { lock (gate) gain = to; }
    public void Mute(bool on) { lock (gate) muted = on; }
    public void Dsp(double[] config) { lock (gate) dsp = config; }
    public void ReplayGain(int mode, double untaggedDb, bool preventClipping) { lock (gate) replayGain = mode; }
    public IReadOnlyList<OutputDevice> Devices() => All;
    public DeviceCaps Caps(string id, OutputMode mode) => mode == OutputMode.Shared ? new([48000], []) : id == "xm5" ? DeviceCaps.None
        : (id == "q11" ? Rates : Plain) is var rates ? new(rates, [.. rates.SelectMany(r => (id == "q11" ? new[] { 16, 24, 32 } : [16, 24]).Select(b => new PcmFormat(r, b)))]) : DeviceCaps.None;
    public DeviceVolume? DeviceVolume(string id) => id == "q11" && OwnVolume ? new(true, -60, 0, 0.5, db, false) : null;
    public bool SetDeviceVolume(string id, double to) { db = to; return OwnVolume; }
    private double db;
    public event Action? DevicesChanged { add { } remove { } }
}

/// <summary>AutoEQ de la muestra, sin red: los audífonos de la maqueta, todos con la misma corrección.</summary>
internal sealed class SampleAutoEq : HttpMessageHandler
{
    private static readonly (string Name, string By)[] All = [("Sennheiser HD 600", "oratory1990"), ("Sennheiser HD 650", "oratory1990"), ("Sennheiser HD 560S", "Rtings"), ("Sony WH-1000XM5", "oratory1990"), ("FiiO FH3", "crinacle"), ("Beyerdynamic DT 770 Pro", "oratory1990")];
    private const string Filters = "Preamp: -3.9 dB\nFilter 1: ON LSC Fc 60 Hz Gain 3.2 dB Q 0.70\nFilter 2: ON PK Fc 250 Hz Gain -1.6 dB Q 1.10\nFilter 3: ON PK Fc 3200 Hz Gain 3.4 dB Q 1.80\nFilter 4: ON PK Fc 6800 Hz Gain -2.8 dB Q 3.20\nFilter 5: ON HSC Fc 11000 Hz Gain 1.4 dB Q 0.70\n";

    protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken stop) => Task.FromResult(new HttpResponseMessage
    {
        Content = new StringContent(request.RequestUri!.AbsolutePath.EndsWith("INDEX.md", StringComparison.Ordinal) ? string.Concat(All.Select(h => $"- [{h.Name}](./{h.By}/{Uri.EscapeDataString(h.Name)}) by {h.By}\n")) : Filters),
    });
}
