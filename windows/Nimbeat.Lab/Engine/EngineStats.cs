using System.Text.Json;

namespace Nimbeat.Lab.Engine;

/// <summary>El formato de una canción según el motor.</summary>
internal sealed record SongFormat(string Codec, bool IsDsd, int Rate, int Bits, int Channels, bool Lossless, int Bitrate)
{
    public static SongFormat From(JsonElement e) => new(e.Text("codec"), e.Text("kind") == "DSD", (int)e.Number("sampleRate"),
        (int)e.Number("bits"), (int)e.Number("channels"), e.Flag("lossless"), (int)e.Number("bitrate"));

    /// <summary>«FLAC · 24 bit / 96 kHz», «DSF · DSD64» o «MP3 · 44,1 kHz».</summary>
    public string Label => IsDsd ? $"{Codec} · DSD{Rate / 44100}"
        : Lossless ? $"{Codec} · {Bits} bit / {Format.KHz(Rate)}" : $"{Codec} · {Format.KHz(Rate)}";

    /// <summary>Kilobits por segundo: los del archivo o, sin compresión, los de la señal.</summary>
    public int Kbps => IsDsd ? Rate * Channels / 1000 : Lossless ? (int)((long)Rate * Bits * Channels / 1000) : Bitrate / 1000;
}

/// <summary>Lo que el motor informa mientras suena (nb_stats).</summary>
internal sealed record EngineStats(
    int Track, double Position, double Duration, bool Paused, bool HasNext, int NextTrack, long Underruns, long SilentFrames, double Volume,
    int WireRate, bool Dop, bool Resampled, bool DsdToPcm, string Conversion, OutputStats? Output)
{
    public static EngineStats From(JsonElement e)
    {
        var g = e.GetProperty("engine");
        var w = e.TryGetProperty("wire", out var wire) ? wire : default;
        var hasWire = w.ValueKind == JsonValueKind.Object;
        return new EngineStats((int)g.Number("trackId"), g.Number("position"), g.Number("duration"), g.Flag("paused"), g.Flag("hasNext"), (int)g.Number("nextId"),
            (long)g.Number("underruns"), (long)g.Number("framesSilence"), g.Number("volume"), (int)g.Number("wireRate"),
            hasWire && w.Flag("dop"), hasWire && w.Flag("resampled"), hasWire && w.Flag("dsdToPcm"), g.Text("conversion"),
            e.TryGetProperty("output", out var o) ? OutputStats.From(o) : null);
    }
}

internal sealed record OutputStats(
    string Kind, string Device, bool Running, bool Finished, bool Disconnected, int Rate, int Bits, string Format, double BufferMs,
    double MeasuredRate, int Late, string Error)
{
    public static OutputStats From(JsonElement o) => new(o.Text("kind"), o.Text("device"), o.Flag("running"), o.Flag("finished"),
        o.Flag("disconnected"), (int)o.Number("sampleRate"), (int)o.Number("bits"), o.Text("format"), o.Number("bufferMs"),
        o.Number("measuredRate"), (int)o.Number("late"), o.Text("error"));
}

internal static class Format
{
    /// <summary>Hz en kHz con coma decimal: 44,1 kHz.</summary>
    public static string KHz(double hz) => (hz / 1000).ToString("0.###").Replace('.', ',') + " kHz";
    public static string Time(double seconds)
    {
        var s = (int)Math.Max(0, Math.Round(seconds));
        return s >= 3600 ? $"{s / 3600}:{s / 60 % 60:00}:{s % 60:00}" : $"{s / 60}:{s % 60:00}";
    }
    public static string Thousands(long n)
    {
        var s = n.ToString();
        for (var i = s.Length - 3; i > 0; i -= 3) s = s.Insert(i, ".");
        return s;
    }
}
