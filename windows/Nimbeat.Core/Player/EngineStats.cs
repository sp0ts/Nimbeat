using System.Text.Json;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>El formato de una canción según el motor.</summary>
public sealed record SongFormat(string Codec, bool IsDsd, int Rate, int Bits, int Channels, bool Lossless, int Bitrate)
{
    public static SongFormat From(JsonElement e) => new(e.Text("codec"), e.Text("kind") == "DSD", (int)e.Number("sampleRate"),
        (int)e.Number("bits"), (int)e.Number("channels"), e.Flag("lossless"), (int)e.Number("bitrate"));

    /// <summary>«FLAC · 24 bit / 96 kHz», «DSF · DSD64» o «MP3 · 44,1 kHz».</summary>
    public string Label => IsDsd ? $"{Codec} · DSD{Rate / 44100}"
        : Lossless ? $"{Codec} · {Bits} bit / {Fmt.KHz(Rate)}" : $"{Codec} · {Fmt.KHz(Rate)}";

    /// <summary>Kilobits por segundo: los del archivo o, sin compresión, los de la señal.</summary>
    public int Kbps => IsDsd ? Rate * Channels / 1000 : Lossless ? (int)((long)Rate * Bits * Channels / 1000) : Bitrate / 1000;
}

/// <summary>Lo que el motor informa mientras suena (nb_stats).</summary>
public sealed record EngineStats(
    int Track, double Position, double Duration, bool Paused, bool HasNext, int NextTrack, long Underruns, long SilentFrames, double Volume,
    int WireRate, bool Dop, bool Resampled, bool DsdToPcm, string Conversion, OutputStats? Output, long Buffered)
{
    /// <summary>Cuánto de la cola del motor está lleno, de 0 a 1. Su tamaño es el de Engine::prepare: un segundo de estéreo o 131.072 muestras, a la potencia de 2 que sigue.</summary>
    public double BufferLevel => Math.Min(1, Buffered * 2.0 / System.Numerics.BitOperations.RoundUpToPowerOf2((uint)Math.Max(1 << 17, WireRate * 2)));

    public static EngineStats From(JsonElement e)
    {
        var g = e.GetProperty("engine");
        var w = e.TryGetProperty("wire", out var wire) ? wire : default;
        var hasWire = w.ValueKind == JsonValueKind.Object;
        return new EngineStats((int)g.Number("trackId"), g.Number("position"), g.Number("duration"), g.Flag("paused"), g.Flag("hasNext"), (int)g.Number("nextId"),
            (long)g.Number("underruns"), (long)g.Number("framesSilence"), g.Number("volume"), (int)g.Number("wireRate"),
            hasWire && w.Flag("dop"), hasWire && w.Flag("resampled"), hasWire && w.Flag("dsdToPcm"), g.Text("conversion"),
            e.TryGetProperty("output", out var o) ? OutputStats.From(o) : null, (long)g.Number("buffered"));
    }
}

public sealed record OutputStats(
    string Kind, string Device, bool Running, bool Finished, bool Disconnected, int Rate, int Bits, string Format, double BufferMs,
    double MeasuredRate, int Late, string Error)
{
    public static OutputStats From(JsonElement o) => new(o.Text("kind"), o.Text("device"), o.Flag("running"), o.Flag("finished"),
        o.Flag("disconnected"), (int)o.Number("sampleRate"), (int)o.Number("bits"), o.Text("format"), o.Number("bufferMs"),
        o.Number("measuredRate"), (int)o.Number("late"), o.Text("error"));
}

/// <summary>Leer el JSON del motor sin fallar por un dato que falte.</summary>
public static class JsonReading
{
    public static string Text(this JsonElement e, string key) =>
        e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()! : "";
    public static double Number(this JsonElement e, string key) =>
        e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : 0;
    public static bool Flag(this JsonElement e, string key) => e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.True;
}
