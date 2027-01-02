// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Globalization;
using System.Text;

namespace Nimbeat.Tags;

/// <summary>
/// MP4 y M4A (AAC, ALAC): recorre el árbol de átomos hasta la duración (mvhd), el formato (stsd) y las etiquetas de iTunes (ilst). <c>moov</c> puede venir después del sonido, que se
/// salta por su tamaño, sin leerlo.
/// </summary>
internal static class Mp4
{
    private const int MostItem = 1 << 20;

    private sealed class State(TagBuilder b, PictureRef? picture)
    {
        public readonly TagBuilder B = b;
        public readonly PictureRef? Picture = picture;
        public long Scale, Duration;
        public bool Heard;
    }

    public static async Task ReadAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        var st = new State(b, picture);
        try { await WalkAsync(src, 0, src.Size, st, 0, "").ConfigureAwait(false); }
        finally { if (st is { Scale: > 0, Duration: > 0 }) b.DurationMs = (long)((double)st.Duration * 1000 / st.Scale); }
    }

    private static async Task WalkAsync(RangeReader src, long start, long end, State st, int depth, string parent)
    {
        if (depth > 12) return;
        for (var at = start; at + 8 <= end;)
        {
            var h = await src.Get(at, 8).ConfigureAwait(false);
            var (size, type, head) = (h.Be32(0), h.Ascii(4, 4), 8);
            if (size == 1)
            {
                if (at + 16 > end) return;
                (size, head) = ((await src.Get(at + 8, 8).ConfigureAwait(false)).Be64(0), 16);
            }
            else if (size == 0) size = end - at;
            if (size < head || size > end - at) return;
            var (body, length) = (at + head, size - head);
            at += size;
            if (type is "mdat" or "free" or "skip") continue;
            if (parent == "ilst") await ItemAsync(src, type, body, length, st).ConfigureAwait(false);
            else if (type is "moov" or "trak" or "mdia" or "minf" or "stbl" or "udta" or "ilst") await WalkAsync(src, body, body + length, st, depth + 1, type).ConfigureAwait(false);
            else if (type == "meta")
            {
                // El de la norma lleva 4 bytes de versión; el de QuickTime, no.
                var peek = await src.Get(body, (int)Math.Min(length, 12)).ConfigureAwait(false);
                await WalkAsync(src, body + (peek.Has("hdlr", 8) ? 4 : 0), body + length, st, depth + 1, "meta").ConfigureAwait(false);
            }
            else if (type == "mvhd")
            {
                var m = await src.Get(body, (int)Math.Min(length, 32)).ConfigureAwait(false);
                if (m.Length >= 32 && m[0] == 1) (st.Scale, st.Duration) = (m.Be32(20), m.Be64(24));
                else if (m.Length >= 20) (st.Scale, st.Duration) = (m.Be32(12), m.Be32(16));
            }
            else if (type == "stsd" && !st.Heard) Format(await src.Get(body, (int)Math.Min(length, 160)).ConfigureAwait(false), st);
        }
    }

    private static void Format(byte[] s, State st)
    {
        // Versión y cuántas entradas hay (8 bytes) y la primera.
        const int e = 8;
        if (s.Length < e + 36) return;
        var (b, format) = (st.B, s.Ascii(e + 4, 4));
        if (format is not ("mp4a" or "alac" or "fLaC" or "Opus" or "ac-3" or "ec-3" or ".mp3")) return;
        st.Heard = true;
        (b.Channels, b.SampleRate) = (s.Be16(e + 24), s.Be16(e + 32));
        b.Codec = format switch { "alac" => "ALAC", "fLaC" => "FLAC", "Opus" => "OPUS", ".mp3" => "MP3", _ => "AAC" };
        // La profundidad y la frecuencia de verdad están en la configuración del códec, después de la entrada.
        int Find(string atom) { for (var i = e + 36; i + 4 <= s.Length; i++) if (s.Has(atom, i)) return i + 8; return s.Length; }
        if (format == "alac")
        {
            b.BitDepth = s.Be16(e + 26);
            if (Find("alac") is var c && c + 24 <= s.Length) (b.BitDepth, b.SampleRate) = (s[c + 5], s.Be32(c + 20) is > 0 and var rate ? (int)rate : b.SampleRate);
        }
        else if (format == "fLaC")
        {
            b.BitDepth = s.Be16(e + 26);
            if (Find("dfLa") + 4 is var c && c + 18 <= s.Length) _ = Flac.StreamInfo(s, c, b);
        }
    }

    private static async Task ItemAsync(RangeReader src, string type, long body, long length, State st)
    {
        if (type == "covr")
        {
            if (st.Picture == null) return;
            var d = await src.Get(body, (int)Math.Min(length, 16)).ConfigureAwait(false);
            if (d.Has("data", 4) && d.Length >= 16 && d.Be32(0) <= length) st.Picture.Offer(body + 16, (int)Math.Min(d.Be32(0) - 16, int.MaxValue), front: true);
            return;
        }
        if (length > MostItem) return;
        var (p, name) = (await src.Get(body, (int)length).ConfigureAwait(false), "");
        for (long at = 0; at + 8 <= p.Length;)
        {
            var (i, size) = ((int)at, p.Be32((int)at));
            if (size < 8 || at + size > p.Length) break;
            at += size;
            if (p.Has("name", i + 4) && size > 12) name = Encoding.UTF8.GetString(p, i + 12, (int)size - 12);
            else if (p.Has("data", i + 4) && size >= 16) Value(type, name, p, i + 16, (int)size - 16, (int)(p.Be32(i + 8) & 0xFFFFFF), st.B);
        }
    }

    private static void Value(string type, string name, byte[] p, int at, int length, int kind, TagBuilder b)
    {
        string Text() => Encoding.UTF8.GetString(p, at, length);
        void Number(string key) { if (length >= 4 && p.Be16(at + 2) is > 0 and var n) b.Field(key, n.ToString(CultureInfo.InvariantCulture)); }
        switch (type)
        {
            case "©nam": b.Field("TITLE", Text()); break;
            case "©ART": b.Field("ARTIST", Text()); break;
            case "©alb": b.Field("ALBUM", Text()); break;
            case "aART": b.Field("ALBUMARTIST", Text()); break;
            case "©gen": b.Field("GENRE", Text()); break;
            case "gnre": if (length >= 2 && TagBuilder.Genre(p.Be16(at) - 1) is { } genre) b.Field("GENRE", genre); break;
            case "©day": b.Field("DATE", Text()); break;
            case "©lyr": b.Field("LYRICS", Text()); break;
            case "trkn": Number("TRACKNUMBER"); break;
            case "disk": Number("DISCNUMBER"); break;
            case "----": if (kind == 1 && name.Length > 0) b.Field(name, Text()); break;
        }
    }
}

/// <summary>Ogg Vorbis, Opus y FLAC: los dos primeros paquetes traen el formato y los comentarios; la última página dice cuánto dura.</summary>
internal static class Ogg
{
    private const int MostPacket = 16 << 20;

    public static async Task ReadAsync(RangeReader src, TagBuilder b)
    {
        var (packets, current, serial, at) = (new List<byte[]>(2), new MemoryStream(), -1L, 0L);
        while (packets.Count < 2 && at + 27 <= src.Size)
        {
            var h = await src.Get(at, 27).ConfigureAwait(false);
            if (!h.Has("OggS")) break;
            if (serial < 0) serial = h.Le32(14);
            var table = await src.Get(at + 27, h[26]).ConfigureAwait(false);
            var (length, start) = (table.Sum(x => x), at + 27 + h[26]);
            if (start + length > src.Size) break;
            at = start + length;
            if (h.Le32(14) != serial) continue;
            var payload = await src.Get(start, length).ConfigureAwait(false);
            var from = 0;
            foreach (var n in table)
            {
                current.Write(payload, from, n);
                from += n;
                if (n == 255) continue;
                packets.Add(current.ToArray());
                current.SetLength(0);
                if (packets.Count == 2) break;
            }
            if (current.Length > MostPacket) break;
        }
        if (packets.Count == 0) return;
        var (ident, second, skip, rate) = (packets[0], packets.Count > 1 ? packets[1] : [], 0L, 0);
        if (ident.Length >= 30 && ident[0] == 1 && ident.Has("vorbis", 1))
        {
            (b.Channels, b.SampleRate) = (ident[11], rate = (int)ident.Le32(12));
            if (second.Has("vorbis", 1)) Vorbis.Comments(second, 7, b);
        }
        else if (ident.Length >= 19 && ident.Has("OpusHead"))
        {
            (b.Channels, b.SampleRate, b.Codec, skip, rate) = (ident[9], ident.Le32(12) is > 0 and < 1_000_000 and var given ? (int)given : 48000, "OPUS", ident.Le16(10), 48000);
            if (second.Has("OpusTags")) Vorbis.Comments(second, 8, b);
        }
        else if (ident.Length >= 51 && ident.Has("FLAC", 1) && ident.Has("fLaC", 9))
        {
            _ = Flac.StreamInfo(ident, 17, b);
            (b.Codec, rate) = ("FLAC", b.SampleRate);
            if (second.Length > 4 && (second[0] & 0x7F) == 4) Vorbis.Comments(second, 4, b);
        }
        else return;
        // La última página de esta pista lleva la cuenta total de muestras.
        var tail = await src.Get(src.Size - Math.Min(src.Size, 64 * 1024), (int)Math.Min(src.Size, 64 * 1024)).ConfigureAwait(false);
        for (var i = tail.Length - 27; i >= 0; i--)
        {
            if (tail[i] != 'O' || !tail.Has("OggS", i) || tail.Le32(i + 14) != serial) continue;
            if (tail.Le64(i + 6) is var total && total > skip && rate > 0) b.DurationMs = (total - skip) * 1000 / rate;
            break;
        }
    }
}
