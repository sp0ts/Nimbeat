// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Globalization;
using System.Text;

namespace Nimbeat.Tags;

/// <summary>Etiquetas ID3v2.2, 2.3 y 2.4, cuadro por cuadro: las portadas se saltan si no hacen falta. También la ID3v1 del final.</summary>
internal static class Id3
{
    private const int MostText = 64 * 1024, MostLyrics = 1 << 20;

    /// <summary>Lee la etiqueta que empieza en <paramref name="at"/> y devuelve dónde termina: ahí empieza el sonido.</summary>
    public static async Task<long> ReadAsync(IByteSource src, long at, TagBuilder b, PictureRef? picture)
    {
        if (at + 10 > src.Size) return at;
        var h = await src.Get(at, 10).ConfigureAwait(false);
        if (!h.Has("ID3")) return at;
        var (major, flags, size) = (h[3], h[5], h.SynchSafe(6));
        var end = at + 10 + size + (major == 4 && (flags & 0x10) != 0 ? 10 : 0);
        if (major is < 2 or > 4) return end;
        var (unsync, pos, framesEnd) = ((flags & 0x80) != 0, at + 10, Math.Min(at + 10 + size, src.Size));
        if ((flags & 0x40) != 0 && major >= 3 && pos + 4 <= framesEnd)
        {
            var ext = await src.Get(pos, 4).ConfigureAwait(false);
            pos += major == 3 ? 4 + ext.Be32(0) : ext.SynchSafe(0);
        }
        if (unsync && major <= 3)
        {
            // La 2.2 y la 2.3 se desincronizan enteras: se deshace una vez y se lee de memoria.
            var clean = new MemoryBytes(Resync(await src.Get(pos, (int)Math.Clamp(framesEnd - pos, 0, 8 << 20)).ConfigureAwait(false)));
            await FramesAsync(clean, 0, clean.Size, major, false, b, picture, inMemory: true).ConfigureAwait(false);
        }
        else await FramesAsync(src, pos, framesEnd, major, unsync, b, picture, inMemory: src is not RangeReader).ConfigureAwait(false);
        return end;
    }

    private static async Task FramesAsync(IByteSource src, long pos, long end, int major, bool tagUnsync, TagBuilder b, PictureRef? picture, bool inMemory)
    {
        var (idLength, headLength) = major == 2 ? (3, 6) : (4, 10);
        byte[]? kept = null;
        while (pos + headLength <= end)
        {
            var h = await src.Get(pos, headLength).ConfigureAwait(false);
            if (!IsId(h, 0, idLength)) break;   // relleno
            var id = h.Ascii(0, idLength);
            long size = major switch { 2 => h.Be24(3), 3 => h.Be32(4), _ => h.SynchSafe(4) };
            // Algunos programas escriben el tamaño de la 2.4 como si fuera 2.3: se reconoce porque solo así lo que sigue es otro cuadro.
            if (major == 4 && h.Be32(4) is > 127 and var plain && plain != size && !await FollowsAsync(src, pos + headLength + size, end, idLength).ConfigureAwait(false)
                && await FollowsAsync(src, pos + headLength + plain, end, idLength).ConfigureAwait(false)) size = plain;
            var next = pos + headLength + size;
            if (size <= 0 || next > end) break;
            var (at, length, skip, unsync) = (pos + headLength, size, false, false);
            if (major == 3)
            {
                skip = (h[9] & 0xC0) != 0;   // comprimido o cifrado
                if ((h[9] & 0x20) != 0) { at++; length--; }
            }
            else if (major == 4)
            {
                skip = (h[9] & 0x0C) != 0;
                if ((h[9] & 0x40) != 0) { at++; length--; }
                if ((h[9] & 0x01) != 0) { at += 4; length -= 4; }
                unsync = tagUnsync || (h[9] & 0x02) != 0;
            }
            pos = next;
            if (skip || length <= 0) continue;

            async ValueTask<byte[]> Get(long most = long.MaxValue)
            {
                var data = await src.Get(at, (int)Math.Min(length, most)).ConfigureAwait(false);
                return unsync ? Resync(data) : data;
            }
            if (id is "APIC" or "PIC")
            {
                if (picture == null) continue;
                var old = id == "PIC";
                if (PictureType(await Get(1024).ConfigureAwait(false), old) is not { } type) continue;
                if (!inMemory && !unsync) picture.Offer(at, (int)length, type == 3, p => PictureIn(p, old));
                else if (kept == null || type == 3) kept = PictureIn(await Get().ConfigureAwait(false), old) ?? kept;
            }
            else if (id is "USLT" or "ULT" or "SYLT" or "SLT")   // letras (D-133): sin tiempos, y sincronizadas
            {
                if (length > MostLyrics) continue;
                var p = await Get().ConfigureAwait(false);
                if (id[0] == 'S') { if (Synced(p) is { } lrc) b.Field("SYNCEDLYRICS", lrc); }
                else if (p.Length > 4 && Texts([p[0], .. p.AsSpan(4)]) is { Count: > 0 } words) b.Field("UNSYNCEDLYRICS", words[^1]);
            }
            else if (length > MostText) { }
            else if (id == "UFID")   // MusicBrainz guarda aquí el id de la grabación
            {
                var p = await Get().ConfigureAwait(false);
                if (Array.IndexOf(p, (byte)0) is > 0 and var z && p.Ascii(0, z) == "http://musicbrainz.org") b.Field("MUSICBRAINZ_TRACKID", p.Ascii(z + 1, p.Length - z - 1));
            }
            else if (id[0] == 'T')
            {
                var values = Texts(await Get().ConfigureAwait(false));
                if (id is not ("TXXX" or "TXX")) TextFrame(id, values, b);
                else if (values.Count >= 2) b.Field(values[0], values[1]);
            }
        }
        if (picture != null && kept != null) picture.Inline ??= kept;
    }

    private static bool IsId(byte[] p, int at, int length)
    {
        for (var i = 0; i < length; i++) if (p[at + i] is not (>= (byte)'A' and <= (byte)'Z' or >= (byte)'0' and <= (byte)'9')) return false;
        return true;
    }

    /// <summary>En ese lugar hay otro cuadro, relleno, o se acaba la etiqueta.</summary>
    private static async ValueTask<bool> FollowsAsync(IByteSource src, long at, long end, int idLength)
    {
        if (at >= end) return at == end;
        if (at + 10 > end) return false;
        var h = await src.Get(at, 10).ConfigureAwait(false);
        return h[0] == 0 || IsId(h, 0, idLength);
    }

    private static void TextFrame(string id, List<string> values, TagBuilder b)
    {
        if (id is "TLEN" or "TLE") { if (b.DurationMs == 0 && values.Count > 0 && long.TryParse(values[0].Trim(), CultureInfo.InvariantCulture, out var ms) && ms > 0) b.DurationMs = ms; return; }
        var key = id switch
        {
            "TIT2" or "TT2" => "TITLE", "TPE1" or "TP1" => "ARTIST", "TALB" or "TAL" => "ALBUM", "TPE2" or "TP2" => "ALBUMARTIST", "TCON" or "TCO" => "GENRE",
            "TYER" or "TYE" or "TDRC" => "DATE", "TDOR" or "TORY" or "TOR" => "ORIGINALDATE", "TRCK" or "TRK" => "TRACKNUMBER", "TPOS" or "TPA" => "DISCNUMBER", "TSRC" or "TRC" => "ISRC", _ => "",
        };
        if (key.Length > 0) foreach (var v in values) b.Field(key, v);
    }

    /// <summary>Un cuadro de texto: un byte con la codificación y uno o más textos separados por su cero.</summary>
    public static List<string> Texts(byte[] p)
    {
        var made = new List<string>();
        if (p.Length == 0) return made;
        var step = p[0] is 1 or 2 ? 2 : 1;
        for (var at = 1; at < p.Length;)
        {
            var end = EndOf(p, at, step);
            if (Decode(p, at, end - at).Trim('\uFEFF', ' ') is { } text && !string.IsNullOrWhiteSpace(text)) made.Add(text);
            at = end + step;
        }
        return made;
    }

    private static int EndOf(byte[] p, int from, int step)
    {
        for (var i = from; i + step - 1 < p.Length; i += step) if (p[i] == 0 && (step == 1 || p[i + 1] == 0)) return i;
        return p.Length;
    }

    /// <summary>La codificación la dice el primer byte del cuadro.</summary>
    private static string Decode(byte[] p, int at, int length)
    {
        var s = p.AsSpan(at, length);
        switch (p[0])
        {
            case 1:
                if (s.StartsWith((ReadOnlySpan<byte>)[0xFF, 0xFE])) return Encoding.Unicode.GetString(s[2..]);
                if (s.StartsWith((ReadOnlySpan<byte>)[0xFE, 0xFF])) return Encoding.BigEndianUnicode.GetString(s[2..]);
                // Sin la marca del orden: en casi cualquier texto la mitad alta es la que más se repite.
                return s.Length >= 2 && s[0] != 0 && s[1] == 0 ? Encoding.Unicode.GetString(s) : Encoding.BigEndianUnicode.GetString(s);
            case 2: return Encoding.BigEndianUnicode.GetString(s);
            case 3: return Encoding.UTF8.GetString(s);
            default: return Bytes.Loose(s);
        }
    }

    /// <summary>Una letra sincronizada (SYLT), en LRC. Solo con tiempos en milisegundos: en cuadros MPEG no se puede sin el sonido.</summary>
    public static string? Synced(byte[] p)
    {
        if (p.Length < 7 || p[4] != 2) return null;
        var (step, made) = (p[0] is 1 or 2 ? 2 : 1, new StringBuilder());
        for (var at = EndOf(p, 6, step) + step; at < p.Length;)
        {
            var stop = EndOf(p, at, step);
            if (stop + step + 4 > p.Length) break;
            var ms = p.Be32(stop + step);
            made.Append(CultureInfo.InvariantCulture, $"[{ms / 60000:00}:{ms / 1000 % 60:00}.{ms % 1000 / 10:00}]").Append(Decode(p, at, stop - at).Trim('\uFEFF', '\n', '\r', ' ')).Append('\n');
            at = stop + step + 4;
        }
        return made.ToString().TrimEnd() is { Length: > 0 } lrc ? lrc : null;
    }

    private static int? PictureType(byte[] p, bool old)
    {
        if (old) return p.Length > 4 ? p[4] : null;
        var at = Array.IndexOf(p, (byte)0, Math.Min(1, p.Length));
        return at >= 0 && at + 1 < p.Length ? p[at + 1] : null;
    }

    /// <summary>La imagen de un cuadro APIC (o PIC, en la 2.2).</summary>
    private static byte[]? PictureIn(byte[] p, bool old)
    {
        if (p.Length < 6) return null;
        var at = old ? 5 : Array.IndexOf(p, (byte)0, 1) is >= 0 and var mime ? mime + 2 : p.Length;
        var step = p[0] is 1 or 2 ? 2 : 1;
        at = at < p.Length ? EndOf(p, at, step) + step : p.Length;   // la descripción
        return at < p.Length ? p[at..] : null;
    }

    /// <summary>Deshace la desincronización de ID3: cada FF 00 vuelve a ser FF.</summary>
    private static byte[] Resync(byte[] p)
    {
        var (made, n) = (new byte[p.Length], 0);
        for (var i = 0; i < p.Length; i++)
        {
            made[n++] = p[i];
            if (p[i] == 0xFF && i + 1 < p.Length && p[i + 1] == 0) i++;
        }
        return made[..n];
    }

    /// <summary>Los 128 bytes del final de los MP3 viejos.</summary>
    public static async ValueTask ReadV1Async(IByteSource src, TagBuilder b)
    {
        if (src.Size < 128) return;
        var t = await src.Get(src.Size - 128, 128).ConfigureAwait(false);
        if (!t.Has("TAG")) return;
        string Text(int at, int length) { var s = t.AsSpan(at, length); return Bytes.Loose(s.IndexOf((byte)0) is >= 0 and var z ? s[..z] : s); }
        b.Field("TITLE", Text(3, 30));
        b.Field("ARTIST", Text(33, 30));
        b.Field("ALBUM", Text(63, 30));
        b.Field("DATE", Text(93, 4));
        if (t[125] == 0 && t[126] != 0) b.Field("TRACKNUMBER", t[126].ToString(CultureInfo.InvariantCulture));
        if (TagBuilder.Genre(t[127]) is { } genre) b.Field("GENRE", genre);
    }
}

/// <summary>Los datos de un MP3: los encabezados Xing, Info o VBRI si es de tasa variable; si no, la tasa de un cuadro. También AAC suelto (ADTS).</summary>
internal static class Mpeg
{
    private static readonly int[][] Bitrates =
    [
        [0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448], [0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384],
        [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320], [0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256],
        [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160],   // v1 capas I, II y III; v2 capa I, y II y III
    ];
    private static readonly int[][] Rates = [[44100, 48000, 32000], [22050, 24000, 16000], [11025, 12000, 8000]];
    private static readonly int[] AacRates = [96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350];

    public static bool IsSync(byte[] p, int i) => i + 4 <= p.Length && p[i] == 0xFF && (p[i + 1] & 0xE0) == 0xE0 && (p[i + 1] >> 3 & 3) != 1 && (p[i + 1] >> 1 & 3) != 0
        && p[i + 2] >> 4 is not (0 or 15) && (p[i + 2] >> 2 & 3) != 3;
    public static bool IsAdts(byte[] p, int i) => i + 7 <= p.Length && p[i] == 0xFF && (p[i + 1] & 0xF6) == 0xF0 && (p[i + 2] >> 2 & 15) < AacRates.Length && AdtsLength(p, i) > 7;
    private static int AdtsLength(byte[] p, int i) => (p[i + 3] & 3) << 11 | p[i + 4] << 3 | p[i + 5] >> 5;

    public static async Task ReadAsync(RangeReader src, long start, TagBuilder b, PictureRef? picture)
    {
        if (!b.HasText) await Ape.ReadAsync(src, b, picture).ConfigureAwait(false);
        if (!b.HasText) await Id3.ReadV1Async(src, b).ConfigureAwait(false);
        if (start >= src.Size) return;
        var window = await src.Get(start, (int)Math.Min(src.Size - start, 16 * 1024)).ConfigureAwait(false);
        if (IsAdts(window, 0)) { Adts(window, src.Size - start, b); return; }
        var i = 0;
        while (i < window.Length - 4 && !IsSync(window, i)) i++;
        if (!IsSync(window, i)) return;
        var (at, versionBits, v1, layer) = (start + i, window[i + 1] >> 3 & 3, (window[i + 1] >> 3 & 3) == 3, 4 - (window[i + 1] >> 1 & 3));
        var kbps = Bitrates[v1 ? layer - 1 : layer == 1 ? 3 : 4][window[i + 2] >> 4];
        var rate = Rates[versionBits switch { 3 => 0, 2 => 1, _ => 2 }][window[i + 2] >> 2 & 3];
        var mono = window[i + 3] >> 6 == 3;
        var samples = layer switch { 1 => 384, 2 => 1152, _ => v1 ? 1152 : 576 };
        (b.SampleRate, b.Channels) = (rate, mono ? 1 : 2);
        var frame = await src.Get(at, (int)Math.Min(src.Size - at, 200)).ConfigureAwait(false);
        var xing = 4 + (v1 ? mono ? 17 : 32 : mono ? 9 : 17);
        var (frames, bytes) = (0L, 0L);
        if (frame.Length >= xing + 16 && (frame.Has("Xing", xing) || frame.Has("Info", xing)))
        {
            var (flags, f) = (frame.Be32(xing + 4), xing + 8);
            if ((flags & 1) != 0) { frames = frame.Be32(f); f += 4; }
            if ((flags & 2) != 0) bytes = frame.Be32(f);
        }
        else if (frame.Length >= 54 && frame.Has("VBRI", 36)) (bytes, frames) = (frame.Be32(46), frame.Be32(50));
        var audio = bytes > 0 ? bytes : src.Size - at;
        if (frames > 0)
        {
            b.DurationMs = frames * samples * 1000 / rate;
            if (b.DurationMs > 0) b.BitrateKbps = (int)(audio * 8 / b.DurationMs);
        }
        else
        {
            if (b.DurationMs == 0) b.DurationMs = audio * 8 / kbps;   // se cree más en lo que diga la etiqueta (TLEN)
            b.BitrateKbps = kbps;
        }
    }

    // No dice cuánto dura: se estima con lo que miden sus primeros cuadros.
    private static void Adts(byte[] p, long audio, TagBuilder b)
    {
        (b.SampleRate, b.Channels) = (AacRates[p[2] >> 2 & 15], (p[2] & 1) << 2 | p[3] >> 6);
        var (at, frames) = (0, 0);
        while (IsAdts(p, at)) { at += AdtsLength(p, at); frames++; }
        if (b.DurationMs == 0 && at > 0) b.DurationMs = (long)((double)audio / at * frames * 1024 * 1000 / b.SampleRate);
    }
}
