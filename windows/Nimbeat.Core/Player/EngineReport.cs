using System.Text.Json;
using Nimbeat.Texts;

namespace Nimbeat.Player;

// Lo que dice el motor, leído de sus JSON (engine/src/main/cpp/capi/nimbeat.h).

/// <summary>El formato de una canción según el motor.</summary>
public sealed record SongFormat(string Codec, bool IsDsd, int Rate, int Bits, int Channels, bool Lossless, int Bitrate)
{
    public double Seconds { get; init; }
    /// <summary>Un MP3, AAC, Opus o Vorbis: el decodificador entrega float y los bits no son del archivo.</summary>
    public bool FloatSource { get; init; }
    /// <summary>ReplayGain de las etiquetas, en dB, y los picos, lineales; null si no los trae.</summary>
    public double? TrackGain { get; init; }
    public double? AlbumGain { get; init; }
    public double? TrackPeak { get; init; }
    public double? AlbumPeak { get; init; }

    public static SongFormat From(JsonElement e) => new(e.Text("codec"), e.Text("kind") == "DSD", (int)e.Number("sampleRate"),
        (int)e.Number("bits"), (int)e.Number("channels"), e.Flag("lossless"), (int)e.Number("bitrate"))
    {
        Seconds = e.Number("seconds"), FloatSource = e.Flag("floatSource"),
        TrackGain = e.NumberOrNull("rgTrack"), AlbumGain = e.NumberOrNull("rgAlbum"), TrackPeak = e.NumberOrNull("rgTrackPeak"), AlbumPeak = e.NumberOrNull("rgAlbumPeak"),
    };

    public int DsdMultiple => IsDsd ? Rate / 44100 : 0;

    /// <summary>«FLAC · 24 bit / 96 kHz», «DSF · DSD64» o «MP3 · 44,1 kHz».</summary>
    public string Label => IsDsd ? $"{Codec} · DSD{DsdMultiple}"
        : Lossless ? $"{Codec} · {Bits} bit / {Fmt.KHz(Rate)}" : $"{Codec} · {Fmt.KHz(Rate)}";

    /// <summary>Kilobits por segundo: los del archivo o, sin compresión, los de la señal.</summary>
    public int Kbps => IsDsd ? Rate * Channels / 1000 : Lossless ? (int)((long)Rate * Bits * Channels / 1000) : Bitrate / 1000;
}

public enum Conversion { None, Resample, DsdToPcm }

/// <summary>Por qué las muestras salen distintas de como están en el archivo. <see cref="None"/>: salen tal cual.</summary>
[Flags]
public enum Touch { None = 0, Conversion = 1, Bits = 2, ReplayGain = 4, Equalizer = 8, Crossfeed = 16, Balance = 32, Volume = 64, Mute = 128 }

/// <summary>Lo que el motor le hace a una canción (D-291), con datos y no con textos: la ruta de señal sale de aquí.</summary>
/// <param name="Carrier">Cómo viaja: «pcm» o «dop».</param>
/// <param name="GainDb">Lo que le cambia ReplayGain.</param>
public sealed record Signal(Conversion Conversion, int SourceRate, int SourceBits, int SentRate, int SentBits, string Carrier, double GainDb, Touch Touches)
{
    public bool Dop => Carrier == "dop";

    public static Signal? From(JsonElement e)
    {
        if (e.ValueKind != JsonValueKind.Object) return null;
        var touches = Touch.None;
        if (e.TryGetProperty("processing", out var list) && list.ValueKind == JsonValueKind.Array)
            foreach (var x in list.EnumerateArray()) if (Enum.TryParse<Touch>(x.GetString(), ignoreCase: true, out var t)) touches |= t;
        return new(e.Text("conversion") switch { "resample" => Conversion.Resample, "dsd" => Conversion.DsdToPcm, _ => Conversion.None },
            (int)e.Number("sourceRate"), (int)e.Number("sourceBits"), (int)e.Number("sentRate"), (int)e.Number("sentBits"), e.Text("carrier"), e.Number("gainDb"), touches);
    }
}

/// <summary>Una canción que se cortó (D-289).</summary>
/// <param name="At">Su lugar en la cola del motor: sirve para no avisar dos veces.</param>
/// <param name="Short">El archivo está incompleto; si no, falló la lectura.</param>
public sealed record Cut(int Track, long At, double Position, bool Short, string Error);

/// <summary>El análisis de la canción mientras suena (D-140): si es MQA.</summary>
/// <param name="Level">0 no, 1 tal vez, 2 o más sí.</param>
public sealed record Analysis(int Level, int OriginalRate, bool Studio, bool Upsampled, bool Lossy, bool Padded, int RealBits, int CutoffHz);

/// <summary>Lo que el motor informa mientras suena (nb_stats).</summary>
public sealed record EngineStats(int Track, double Position, double Duration)
{
    public bool Paused { get; init; }
    public bool HasNext { get; init; }
    public int NextTrack { get; init; } = -1;
    /// <summary>La que lee el decodificador: puede ir una por delante de la que se oye.</summary>
    public int DecoderTrack { get; init; }
    public long Underruns { get; init; }
    public double Volume { get; init; } = 1;
    public int WireRate { get; init; }
    public long Buffered { get; init; }
    /// <summary>De la canción que se oye, y cuántas muestras suyas saturaron.</summary>
    public Signal? Heard { get; init; }
    public long Clips { get; init; }
    public Cut? Interrupted { get; init; }
    public Analysis? Analysis { get; init; }
    public OutputStats? Output { get; init; }

    public bool Dop => Heard?.Dop == true;

    /// <summary>Cuánto de la cola del motor está lleno, de 0 a 1. Su tamaño es el de Engine::prepare: un segundo de estéreo o 131.072 muestras, a la potencia de 2 que sigue.</summary>
    public double BufferLevel => Math.Min(1, Buffered * 2.0 / System.Numerics.BitOperations.RoundUpToPowerOf2((uint)Math.Max(1 << 17, WireRate * 2)));

    public static EngineStats From(JsonElement e)
    {
        if (!e.TryGetProperty("engine", out var g)) return new(-1, 0, 0);
        var heard = g.TryGetProperty("heard", out var h) ? h : default;
        return new EngineStats((int)g.Number("trackId"), g.Number("position"), g.Number("duration"))
        {
            Paused = g.Flag("paused"), HasNext = g.Flag("hasNext"), NextTrack = (int)g.Number("nextId"), DecoderTrack = (int)g.Number("decoderTrack"),
            Underruns = (long)g.Number("underruns"), Volume = g.Number("volume"), WireRate = (int)g.Number("wireRate"), Buffered = (long)g.Number("buffered"),
            Heard = Signal.From(heard), Clips = heard.ValueKind == JsonValueKind.Object ? (long)heard.Number("clips") : 0,
            Interrupted = g.TryGetProperty("interrupted", out var c) ? new((int)c.Number("trackId"), (long)c.Number("at"), c.Number("position"), c.Text("reason") == "short", c.Text("error")) : null,
            Analysis = g.TryGetProperty("analysis", out var a) && a.Text("verdict") is not ("short" or "skipped")
                ? new((int)a.Number("mqa"), (int)a.Number("mqaRate"), a.Flag("mqaStudio"), a.Flag("upsampled"), a.Flag("lossy"), a.Flag("padded"), (int)a.Number("realBits"), (int)a.Number("cutoffHz")) : null,
            Output = e.TryGetProperty("output", out var o) ? OutputStats.From(o) : null,
        };
    }
}

/// <summary>La salida abierta.</summary>
/// <param name="Kind">«exclusive», «shared» o «silent».</param>
/// <param name="Finished">Sonó todo. Si se cerró sola por una falla es <see cref="Died"/>, con su motivo.</param>
public sealed record OutputStats(string Kind, string Device, bool Running, bool Finished, bool Disconnected, int Rate, int Bits, string Format, double BufferMs,
    double MeasuredRate, int Late)
{
    public string DeviceId { get; init; } = "";
    public bool Died { get; init; }
    /// <summary>Qué estaba haciendo («open», «play»…), el código de Windows y el motivo («gone», «timeout»…), para el registro y para decidir.</summary>
    public string Stage { get; init; } = "";
    public string Code { get; init; } = "";
    public string Reason { get; init; } = "";
    public string Error { get; init; } = "";

    public bool Exclusive => Kind == "exclusive";

    public static OutputStats From(JsonElement o) => new(o.Text("kind"), o.Text("device"), o.Flag("running"), o.Flag("finished"),
        o.Flag("disconnected"), (int)o.Number("sampleRate"), (int)o.Number("bits"), o.Text("format"), o.Number("bufferMs"), o.Number("measuredRate"), (int)o.Number("late"))
    {
        DeviceId = o.Text("deviceId"), Died = o.Flag("died"), Stage = o.Text("stage"), Code = o.Text("code"), Reason = o.Text("reason"), Error = o.Text("error"),
    };

    /// <summary>Para el registro: «exclusive · FiiO Q11 · PCM 24 · 96000 Hz · 30 ms».</summary>
    public override string ToString() => $"{Kind} · {Device} · {Format} · {Rate} Hz · {BufferMs:0.#} ms" + (Died ? $" · murió en «{Stage}», {Code}: {Error}" : "");
}

/// <summary>Bits y frecuencia que un DAC acepta juntos.</summary>
public readonly record struct PcmFormat(int Rate, int Bits);

/// <summary>Lo que acepta un dispositivo. En compartido, una sola frecuencia: la del mezclador de Windows.</summary>
public sealed record DeviceCaps(IReadOnlyList<int> Rates, IReadOnlyList<PcmFormat> Formats)
{
    public static readonly DeviceCaps None = new([], []);
    public static DeviceCaps From(JsonElement e) => e.Text("error").Length > 0 ? None : new(
        e.TryGetProperty("rates", out var rates) ? [.. rates.EnumerateArray().Select(r => r.GetInt32())] : [],
        e.TryGetProperty("formats", out var all) ? [.. all.EnumerateArray().Select(f => new PcmFormat((int)f.Number("rate"), (int)f.Number("bits")))] : []);

    /// <summary>Los DSD que le caben por DoP: 24 bits a una dieciseisava parte de su frecuencia (D-30).</summary>
    public IReadOnlyList<int> Dop => [.. new[] { 64, 128, 256, 512 }.Where(n => Formats.Any(f => f.Bits >= 24 && f.Rate == 44100 * n / 16))];
}

/// <summary>Cómo respondió el motor al pedirle una canción.</summary>
/// <param name="Format">Null si no se abrió.</param>
/// <param name="Gapless">Se encadena, o cambió, sin cerrar la salida.</param>
/// <param name="Taken">El decodificador ya había empezado la que tenía: no se cambió nada.</param>
/// <param name="ReadFailed">No se abrió porque no se pudo leer: fue la red o el disco, no el archivo (D-342).</param>
public sealed record OpenAnswer(SongFormat? Format, bool Gapless = false, bool Taken = false, string Error = "", bool ReadFailed = false, Signal? Signal = null)
{
    public static OpenAnswer From(JsonElement e) => e.Text("error") is { Length: > 0 } error
        ? new(null, Taken: error == "taken", Error: error, ReadFailed: e.Text("reason") == "read")
        : new(SongFormat.From(e), e.Flag("gapless"), Signal: e.TryGetProperty("signal", out var s) ? Signal.From(s) : null);
}

/// <summary>Lo que se le pide a la salida.</summary>
/// <param name="Processed">Nimbeat va a calcular sobre la señal: conviene un formato de 24 bits o más (D-341).</param>
public sealed record StartRequest(string DeviceId, OutputMode Mode, bool DsdToPcm = false, bool ReduceBits = false, bool Processed = false);

public enum OutputMode { Exclusive = 0, Shared = 1, Silent = 2 }

/// <summary>Cómo quedó abierta la salida o, con <see cref="Error"/>, por qué no se abrió.</summary>
/// <param name="Reason">«busy», «forbidden», «format», «gone», «timeout», «cancelled», «bits», «noPcm», «noRate» o «error».</param>
/// <param name="Need">Con «bits»: los de la canción, los más que ofrece el DAC a esa frecuencia y todo lo que ofrece.</param>
public sealed record StartAnswer(OutputStats? Output, Signal? Signal, bool DsdToPcm, IReadOnlyList<PcmFormat> Formats, string Error = "", string Reason = "", int Rate = 0, int Need = 0, int Here = 0)
{
    public static StartAnswer From(JsonElement e)
    {
        var formats = new List<PcmFormat>();
        void Read(string list, string rate) { if (e.TryGetProperty(list, out var all)) foreach (var f in all.EnumerateArray()) formats.Add(new((int)f.Number(rate), (int)f.Number("bits"))); }
        if (e.Text("error") is { Length: > 0 } error)
        {
            Read("offers", "maxRate");
            return new(null, null, false, formats, error, e.Text("reason"), (int)e.Number("rate"), (int)e.Number("needBits"), (int)e.Number("hereBits"));
        }
        Read("formats", "rate");
        return new(OutputStats.From(e.GetProperty("output")), e.TryGetProperty("signal", out var s) ? Signal.From(s) : null, e.TryGetProperty("wire", out var w) && w.Flag("dsdToPcm"), formats);
    }
}

/// <summary>El volumen del dispositivo.</summary>
/// <param name="Hardware">Lo aplica el aparato. Si no, lo aplica el mezclador de Windows y en exclusivo no hace nada.</param>
public sealed record DeviceVolume(bool Hardware, double MinDb, double MaxDb, double StepDb, double Db, bool Muted)
{
    public static DeviceVolume? From(JsonElement e) => e.Text("error").Length > 0 ? null
        : new(e.Flag("hardware"), e.Number("minDb"), e.Number("maxDb"), e.Number("stepDb"), e.Number("db"), e.Flag("muted"));
}

/// <summary>Leer el JSON del motor sin fallar por un dato que falte.</summary>
public static class JsonReading
{
    public static string Text(this JsonElement e, string key) =>
        e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()! : "";
    public static double Number(this JsonElement e, string key) =>
        e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : 0;
    public static double? NumberOrNull(this JsonElement e, string key) =>
        e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : null;
    public static bool Flag(this JsonElement e, string key) => e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.True;
}
