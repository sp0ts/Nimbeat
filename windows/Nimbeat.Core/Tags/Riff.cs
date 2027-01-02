// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Text;

namespace Nimbeat.Tags;

/// <summary>Los formatos por trozos: WAV (también RF64), W64, AIFF, CAF y DSF.</summary>
internal static class Riff
{
    private const int MostInfo = 256 * 1024;

    public static async Task WavAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        var (info, perSecond, data) = (new TagBuilder(), 0L, 0L);
        for (var at = 12L; at + 8 <= src.Size;)
        {
            var h = await src.Get(at, 8).ConfigureAwait(false);
            var (id, body) = (h.Ascii(0, 4), at + 8);
            var length = Math.Min(h.Le32(4), src.Size - body);
            if (id == "fmt " && length >= 16) perSecond = Format(await src.Get(body, 16).ConfigureAwait(false), b);
            else if (id == "data") data = length;
            else if (id == "LIST" && length is >= 4 and <= MostInfo) Info(await src.Get(body, (int)length).ConfigureAwait(false), info);
            else if (id is "id3 " or "ID3 ") await Id3.ReadAsync(src, body, b, picture).ConfigureAwait(false);
            at = body + length + (length & 1);
        }
        b.FillFrom(info);
        Length(data, perSecond, b);
    }

    /// <summary>El de Sony: cada trozo se nombra con 16 bytes, los primeros como en un WAV, y su tamaño cuenta el encabezado.</summary>
    public static async Task W64Async(RangeReader src, TagBuilder b)
    {
        var (perSecond, data) = (0L, 0L);
        for (var at = 40L; at + 24 <= src.Size;)
        {
            var h = await src.Get(at, 24).ConfigureAwait(false);
            var (size, body) = (h.Le64(16), at + 24);
            if (size < 24) break;
            var length = Math.Min(size - 24, src.Size - body);
            if (h.Has("fmt ") && length >= 16) perSecond = Format(await src.Get(body, 16).ConfigureAwait(false), b);
            else if (h.Has("data")) data = length;
            if (size > src.Size - at) break;
            at += size + 7 & ~7L;
        }
        Length(data, perSecond, b);
    }

    private static long Format(byte[] f, TagBuilder b)
    {
        (b.Channels, b.SampleRate, b.BitDepth) = (f.Le16(2), (int)f.Le32(4), f.Le16(14) is 0 && f.Le16(0) == 3 ? 32 : f.Le16(14));
        return f.Le32(8);
    }

    private static void Length(long data, long perSecond, TagBuilder b)
    {
        if (perSecond <= 0 || data <= 0) return;
        (b.DurationMs, b.BitrateKbps) = (data * 1000 / perSecond, (int)(perSecond * 8 / 1000));
    }

    private static void Info(byte[] l, TagBuilder b)
    {
        if (!l.Has("INFO")) return;
        for (long at = 4; at + 8 <= l.Length;)
        {
            var (i, length) = ((int)at, l.Le32((int)at + 4));
            if (at + 8 + length > l.Length) break;
            var key = l.Ascii(i, 4) switch { "INAM" => "TITLE", "IART" => "ARTIST", "IPRD" => "ALBUM", "IGNR" => "GENRE", "ICRD" => "DATE", "ITRK" or "IPRT" or "TRCK" => "TRACKNUMBER", _ => "" };
            if (key.Length > 0) b.Field(key, Bytes.Loose(l.AsSpan(i + 8, (int)length).TrimEnd((byte)0)));
            at += 8 + length + (length & 1);
        }
    }

    public static async Task AiffAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        var own = new TagBuilder();
        for (var at = 12L; at + 8 <= src.Size;)
        {
            var h = await src.Get(at, 8).ConfigureAwait(false);
            var (id, body) = (h.Ascii(0, 4), at + 8);
            var length = Math.Min(h.Be32(4), src.Size - body);
            if (id == "COMM" && length >= 18)
            {
                var c = await src.Get(body, 18).ConfigureAwait(false);
                var (frames, rate) = (c.Be32(2), Extended(c, 8));
                (b.Channels, b.BitDepth, b.SampleRate) = (c.Be16(0), c.Be16(6), rate is > 0 and < int.MaxValue ? (int)rate : 0);
                if (b.SampleRate > 0) b.DurationMs = (long)(frames * 1000 / rate);
                if (b.DurationMs > 0) b.BitrateKbps = (int)((double)frames * b.Channels * b.BitDepth / b.DurationMs);
            }
            else if (id is "ID3 " or "id3 ") await Id3.ReadAsync(src, body, b, picture).ConfigureAwait(false);
            else if (id is "NAME" or "AUTH" && length < 4096) own.Field(id == "NAME" ? "TITLE" : "ARTIST", Bytes.Loose(await src.Get(body, (int)length).ConfigureAwait(false)));
            at = body + length + (length & 1);
        }
        b.FillFrom(own);
    }

    /// <summary>El número de 80 bits en que AIFF guarda su frecuencia.</summary>
    private static double Extended(byte[] p, int at) => p.Be64(at + 2) is 0 ? 0 : (ulong)p.Be64(at + 2) * Math.Pow(2, ((p[at] & 0x7F) << 8 | p[at + 1]) - 16383 - 63);

    public static async Task CafAsync(RangeReader src, TagBuilder b)
    {
        var (perPacket, framesPerPacket, data, frames) = (0L, 0L, 0L, 0L);
        for (var at = 8L; at + 12 <= src.Size;)
        {
            var h = await src.Get(at, 12).ConfigureAwait(false);
            var (id, length, body) = (h.Ascii(0, 4), h.Be64(4), at + 12);
            if (length < 0 || length > src.Size - body) length = src.Size - body;   // −1: hasta el final
            if (id == "desc" && length >= 32)
            {
                var d = await src.Get(body, 32).ConfigureAwait(false);
                var rate = BitConverter.Int64BitsToDouble(d.Be64(0));
                (b.SampleRate, b.Channels, b.BitDepth, perPacket, framesPerPacket) = (rate is > 0 and < int.MaxValue ? (int)rate : 0, (int)Math.Min(d.Be32(24), 64), (int)Math.Min(d.Be32(28), 64), d.Be32(16), d.Be32(20));
                b.Codec = d.Ascii(8, 4) switch { "alac" => "ALAC", "aac " => "AAC", "opus" => "OPUS", "flac" => "FLAC", _ => "" };
            }
            else if (id == "data") data = length - 4;
            else if (id == "pakt" && length >= 16) frames = (await src.Get(body, 16).ConfigureAwait(false)).Be64(8);
            else if (id == "info" && length is > 4 and <= MostInfo)
            {
                var texts = Encoding.UTF8.GetString((await src.Get(body, (int)length).ConfigureAwait(false)).AsSpan(4)).Split('\0');
                for (var i = 0; i + 1 < texts.Length; i += 2) b.Field(texts[i].Replace("track number", "TRACK", StringComparison.OrdinalIgnoreCase), texts[i + 1]);
            }
            at = body + length;
        }
        if (frames <= 0 && perPacket > 0) frames = data / perPacket * framesPerPacket;
        if (frames > 0 && b.SampleRate > 0) b.DurationMs = frames * 1000 / b.SampleRate;
    }

    public static async Task DsfAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        if (src.Size < 92) return;
        var h = await src.Get(0, 92).ConfigureAwait(false);
        if (!h.Has("fmt ", 28)) return;
        var (metadata, rate, samples) = (h.Le64(20), h.Le32(56), h.Le64(64));
        (b.Channels, b.SampleRate, b.BitDepth) = ((int)h.Le32(52), (int)rate, (int)h.Le32(60));
        if (rate > 0 && samples is > 0 and < long.MaxValue / 1000) b.DurationMs = samples * 1000 / rate;
        if (b.DurationMs > 0) b.BitrateKbps = (int)(rate * b.Channels / 1000);
        if (metadata >= 92 && metadata < src.Size) await Id3.ReadAsync(src, metadata, b, picture).ConfigureAwait(false);
    }
}

/// <summary>DFF (DSDIFF): frecuencia y canales en PROP, título y artista en DIIN, y una etiqueta ID3 que la norma no nombra pero casi todos los programas escriben.</summary>
internal static class Dff
{
    public static async Task ReadAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        var (own, audio) = (new TagBuilder(), 0L);
        b.BitDepth = 1;
        for (var at = 16L; at + 12 <= src.Size;)
        {
            var h = await src.Get(at, 12).ConfigureAwait(false);
            var (id, length, body) = (h.Ascii(0, 4), h.Be64(4), at + 12);
            if (length < 0 || length > src.Size - body) length = src.Size - body;
            if (id == "PROP" && length is >= 4 and <= 65536)
                Each(await src.Get(body, (int)length).ConfigureAwait(false), 4, (p, key, i, n) =>
                {
                    if (key == "FS  " && n >= 4) b.SampleRate = (int)p.Be32(i);
                    else if (key == "CHNL" && n >= 2) b.Channels = p.Be16(i);
                });
            else if (id == "DIIN" && length is >= 12 and <= 65536)
                Each(await src.Get(body, (int)length).ConfigureAwait(false), 0, (p, key, i, n) =>
                {
                    if (key is "DITI" or "DIAR" && n >= 4) own.Field(key == "DITI" ? "TITLE" : "ARTIST", Bytes.Loose(p.AsSpan(i + 4, (int)Math.Clamp(p.Be32(i), 0, n - 4))));
                });
            else if (id == "DSD ") audio = length;
            else if (id is "ID3 " or "id3 ") await Id3.ReadAsync(src, body, b, picture).ConfigureAwait(false);
            at = body + length + (length & 1);
        }
        b.FillFrom(own);
        if (b.SampleRate <= 0 || b.Channels <= 0 || audio <= 0) return;
        (b.DurationMs, b.BitrateKbps) = ((long)((double)audio * 8 * 1000 / b.Channels / b.SampleRate), (int)((long)b.SampleRate * b.Channels / 1000));
    }

    private static void Each(byte[] p, int from, Action<byte[], string, int, int> take)
    {
        for (long at = from; at + 12 <= p.Length;)
        {
            var (i, length) = ((int)at, p.Be64((int)at + 4));
            if (length < 0 || length > p.Length - at - 12) return;
            take(p, p.Ascii(i, 4), i + 12, (int)length);
            at += 12 + length + (length & 1);
        }
    }
}

/// <summary>La etiqueta APEv2 del final (Monkey's Audio, WavPack, Musepack, TTA y algunos MP3), y los datos del sonido de los tres primeros, que Android no lee.</summary>
internal static class Ape
{
    public static async Task ReadAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        // Los últimos 32 bytes, o justo antes de una ID3v1.
        foreach (var end in new[] { src.Size, src.Size - 128 })
        {
            if (end < 32) continue;
            var f = await src.Get(end - 32, 32).ConfigureAwait(false);
            if (!f.Has("APETAGEX")) continue;
            var (size, count, start) = (f.Le32(12), f.Le32(16), end - f.Le32(12));
            if (size < 32 || start < 0) return;
            for (long i = 0, at = start; i < count && at + 10 <= end - 32; i++)
            {
                // El valor puede ser una portada de varios megas: se lee primero solo el nombre.
                var h = await src.Get(at, (int)Math.Min(end - 32 - at, 8 + 256)).ConfigureAwait(false);
                var (length, flags, z) = (h.Le32(0), h.Le32(4), Array.IndexOf(h, (byte)0, 8));
                if (z < 0 || at + z + 1 + length > end - 32) return;
                var (key, value) = (h.Ascii(8, z - 8), at + z + 1);
                if ((flags >> 1 & 3) == 0) { if (length <= 1 << 20) foreach (var v in Encoding.UTF8.GetString(await src.Get(value, (int)length).ConfigureAwait(false)).Split('\0')) b.Field(key, v); }
                else if (picture != null && key.StartsWith("Cover Art", StringComparison.OrdinalIgnoreCase) && length is > 64 and < int.MaxValue)
                    picture.Offer(value, (int)length, key.Contains("Front", StringComparison.OrdinalIgnoreCase), p => Array.IndexOf(p, (byte)0) is >= 0 and var name ? p[(name + 1)..] : null);   // delante va el nombre del archivo
                at = value + length;
            }
            return;
        }
    }

    private static readonly int[] WavPackRates = [6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000, 64000, 88200, 96000, 192000];

    public static async Task StreamAsync(RangeReader src, long start, TagBuilder b)
    {
        var h = await src.Get(start, (int)Math.Min(src.Size - start, 128)).ConfigureAwait(false);
        var samples = 0L;
        if (h.Has("TTA1")) (b.Channels, b.BitDepth, b.SampleRate, samples) = (h.Le16(6), h.Le16(8), (int)h.Le32(10), h.Le32(14));
        else if (h.Has("wvpk"))
        {
            var (flags, total) = (h.Le32(24), h.Le32(12));
            if (total != uint.MaxValue) samples = total | (long)h[11] << 32;
            (b.Channels, b.BitDepth) = ((flags & 4) != 0 ? 1 : 2, (int)((flags & 3) + 1) * 8 - (int)(flags >> 13 & 31));
            b.SampleRate = (int)(flags >> 23 & 15) is var i && i < WavPackRates.Length ? WavPackRates[i] : 0;
            if (flags >> 31 != 0) (b.BitDepth, b.SampleRate, samples) = (1, b.SampleRate * 8, samples * 8);   // DSD por dentro
        }
        else if (h.Has("MAC ") && h.Le16(4) >= 3980)
        {
            var i = (int)Math.Min(h.Le32(8), 100);
            (b.BitDepth, b.Channels, b.SampleRate) = (h.Le16(i + 16), h.Le16(i + 18), (int)h.Le32(i + 20));
            if (h.Le32(i + 12) is > 0 and var frames) samples = (frames - 1) * h.Le32(i + 4) + h.Le32(i + 8);
        }
        else if (h.Has("MAC "))   // anterior a 2003
        {
            var (version, flags) = (h.Le16(4), h.Le16(8));
            (b.BitDepth, b.Channels, b.SampleRate) = ((flags & 1) != 0 ? 8 : (flags & 8) != 0 ? 24 : 16, h.Le16(10), (int)h.Le32(12));
            var perFrame = version >= 3950 ? 73728 * 4 : version >= 3900 || version >= 3800 && h.Le16(6) == 4000 ? 73728 : 9216;
            if (h.Le32(24) is > 0 and var frames) samples = (frames - 1) * perFrame + h.Le32(28);
        }
        if (b.SampleRate > 0 && samples > 0) b.DurationMs = samples * 1000 / b.SampleRate;
    }
}
