using Nimbeat.Texts;

namespace Nimbeat.Library;

public enum Tier { HiRes, Dsd, Cd, Lossy }

/// <summary>
/// La calidad de un álbum o una canción para los sellos y las listas (D-128), con las reglas de <c>QualityBadges.kt</c>: Hi-Res es todo lo que
/// supera a un CD (más de 16 bits o más de 48 kHz); si hay varias copias, cuenta la mejor.
/// </summary>
/// <param name="Format">FLAC, DSF, MP3…</param>
/// <param name="Detail">«24/96», «DSD64» o «320».</param>
public sealed record Quality(Tier Tier, string Format, string Detail)
{
    private static readonly string[] Order = ["DSF", "DFF", "FLAC", "ALAC", "WAV", "W64", "AIFF", "APE", "WV", "TTA", "OPUS", "AAC", "OGG", "MP3"];
    private static readonly HashSet<string> LosslessFormats = ["FLAC", "ALAC", "WAV", "W64", "AIFF", "APE", "WV", "TTA", "DSF", "DFF", "CAF"];

    /// <summary>Lo que dice el sello de una portada; con pérdida, el formato.</summary>
    public string Badge => Tier switch { Tier.HiRes => "HI-RES", Tier.Dsd => "DSD", Tier.Cd => "CD", _ => Format.ToUpperInvariant() };
    /// <summary>«FLAC 24/96».</summary>
    public string Label => $"{Format} {Detail}".Trim();

    public static bool IsLossless(string format) => LosslessFormats.Contains(format.ToUpperInvariant());

    /// <summary>Null si no se sabe nada de sus archivos.</summary>
    public static Quality? Of(int rate, int bits, bool dsd, string? formats, int kbps)
    {
        var list = (formats ?? "").Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).Select(f => f.ToUpperInvariant()).ToList();
        var lossless = dsd || list.Any(LosslessFormats.Contains);
        var format = (lossless ? list.Where(LosslessFormats.Contains) : list).OrderBy(f => Array.IndexOf(Order, f) is var i && i < 0 ? 99 : i).FirstOrDefault() ?? (dsd ? "DSD" : "");
        if (format == "OPUS") format = "Opus";
        if (dsd) return new(Tier.Dsd, format, rate > 0 ? $"DSD{rate / 44_100}" : "DSD");
        if (list.Count == 0 && rate <= 0) return null;
        if (!lossless) return new(Tier.Lossy, format, kbps > 0 ? Fmt.Number(kbps) : "");
        return new(bits > 16 || rate > 48_000 ? Tier.HiRes : Tier.Cd, format, rate <= 0 ? "" : (bits > 0 ? $"{bits}/" : "") + Fmt.Decimal(rate / 1000.0));
    }
}
