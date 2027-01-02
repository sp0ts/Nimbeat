using Nimbeat.Library;

namespace Nimbeat.Player;

/// <summary>Con <c>--muestra</c>, las canciones no existen en el disco: se entregan igual, y <see cref="SampleEngine"/> hace como si sonaran.</summary>
internal sealed class SampleSongs(ISongLoader real) : ISongLoader
{
    public Task<SongMedia> OpenAsync(Song song, CancellationToken stop) => Task.FromResult(new SongMedia(song.Path));
    public Task<SongCopy?> AlternativeAsync(Song song, CopyPolicy policy, IReadOnlySet<long> tried) => real.AlternativeAsync(song, policy, tried);
    public Task<IReadOnlyList<SongCopy?>> ChooseAsync(IReadOnlyList<(Song Song, CopyPolicy Policy)> songs) => real.ChooseAsync(songs);
}

/// <summary>
/// El motor de la muestra: un FiiO Q11 en exclusivo y los altavoces del PC, sin sonido. El reproductor es el de verdad, así que la cola, los botones y la ruta se comportan igual.
/// </summary>
/// <param name="find">La canción de la cola con ese número.</param>
/// <param name="still">El tiempo no avanza: para que las capturas salgan siempre iguales.</param>
internal sealed class SampleEngine(Func<int, Song?> find, bool still) : IPlayerEngine
{
    private static readonly OutputDevice[] All = [new("q11", "usb:2972:0047", "FiiO Q11", OutputKind.Usb, true), new("spk", "spk", "Altavoces del PC", OutputKind.Speakers, false)];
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
        return new(how, f.Rate, f.Bits, rate, f.FloatSource && Exclusive ? 32 : 24, dop ? "dop" : "pcm", 0, touches);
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
            return new(track, Math.Min(at, Length), Length) { Paused = paused, HasNext = next != 0, NextTrack = next, DecoderTrack = track, WireRate = RateOf(f), Buffered = (long)(RateOf(f) * 0.98), Volume = gain, Heard = SignalOf(f), Output = Output() };
        }
    }

    public void Pause(bool on) { lock (gate) { Advance(); paused = on; } }
    public void Volume(double to) { lock (gate) gain = to; }
    public void Mute(bool on) { lock (gate) muted = on; }
    public void Dsp(double[] config) { }
    public void ReplayGain(int mode, double untaggedDb, bool preventClipping) { }
    public IReadOnlyList<OutputDevice> Devices() => All;
    public DeviceVolume? DeviceVolume(string id) => null;
    public bool SetDeviceVolume(string id, double db) => false;
    public event Action? DevicesChanged { add { } remove { } }
}
