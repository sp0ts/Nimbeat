// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Text;

namespace Nimbeat.Tags;

/// <summary>
/// Lee las etiquetas, los datos del sonido y, si se pide, la portada, trayendo solo los trozos del archivo donde están. El formato sale de sus primeros bytes: uno con la
/// extensión cambiada se lee igual.
/// </summary>
public static class AudioTagReader
{
    /// <summary>Null si no es un formato conocido: quedan los datos de la ruta. Uno cortado o dañado da lo que se alcanzó a leer.</summary>
    /// <param name="wantPicture">Ya con las etiquetas, dice si además se trae la portada. Null: nunca, y ni siquiera se busca.</param>
    public static async Task<TagResult?> ReadAsync(RangeReader src, Func<TrackTags, bool>? wantPicture = null)
    {
        if (src.Size < 12) return null;
        var (b, picture, damaged) = (new TagBuilder(), wantPicture == null ? null : new PictureRef(), false);
        try { if (!await ReadAsync(src, b, picture).ConfigureAwait(false)) return null; }
        catch (Exception e) when (IsDamage(e)) { damaged = true; }
        if (b.BitrateKbps == 0 && b.DurationMs > 0) b.BitrateKbps = (int)Math.Min(src.Size * 8 / b.DurationMs, int.MaxValue);
        var tags = b.Build();
        byte[]? image = null;
        if (picture != null && wantPicture!(tags))
            try { image = await picture.LoadAsync(src).ConfigureAwait(false) ?? b.PictureBlocks.Select(Flac.PictureIn).FirstOrDefault(p => p != null); }
            catch (Exception e) when (IsDamage(e)) { damaged = true; }
        return new(tags, image is { Length: > 64 } ? image : null, damaged);
    }

    /// <summary>El archivo es el que está mal. Lo demás (se fue la red, se desconectó el disco) lo resuelve quien lo abrió.</summary>
    private static bool IsDamage(Exception e) => e is EndOfStreamException or TagLimitException or IndexOutOfRangeException or ArgumentException or OverflowException;

    private static async Task<bool> ReadAsync(RangeReader src, TagBuilder b, PictureRef? picture)
    {
        var head = await src.Get(0, (int)Math.Min(src.Size, RangeReader.Block)).ConfigureAwait(false);
        long at = 0;
        if (head.Has("ID3"))
        {
            at = await Id3.ReadAsync(src, 0, b, picture).ConfigureAwait(false);
            if (at >= src.Size) return true;
            head = await src.Get(at, (int)Math.Min(src.Size - at, 16)).ConfigureAwait(false);
            if (head.Has("fLaC"))
            {
                // Un FLAC con una etiqueta ID3 delante: mandan sus propios comentarios.
                var own = new TagBuilder();
                await Flac.ReadAsync(src, at, own, picture).ConfigureAwait(false);
                own.FillFrom(b);
                b.Take(own);
                return true;
            }
        }
        if (head.Has("fLaC")) await Flac.ReadAsync(src, at, b, picture).ConfigureAwait(false);
        else if (head.Has("OggS")) await Ogg.ReadAsync(src, b).ConfigureAwait(false);
        else if ((head.Has("RIFF") || head.Has("RF64") || head.Has("BW64")) && head.Has("WAVE", 8)) await Riff.WavAsync(src, b, picture).ConfigureAwait(false);
        else if (head.Has("riff\u002E\u0091\u00CF\u0011")) await Riff.W64Async(src, b).ConfigureAwait(false);
        else if (head.Has("FORM") && (head.Has("AIFF", 8) || head.Has("AIFC", 8))) await Riff.AiffAsync(src, b, picture).ConfigureAwait(false);
        else if (head.Has("caff")) await Riff.CafAsync(src, b).ConfigureAwait(false);
        else if (head.Has("DSD ")) await Riff.DsfAsync(src, b, picture).ConfigureAwait(false);
        else if (head.Has("FRM8") && head.Has("DSD ", 12)) await Dff.ReadAsync(src, b, picture).ConfigureAwait(false);
        else if (head.Has("ftyp", 4)) await Mp4.ReadAsync(src, b, picture).ConfigureAwait(false);
        else if (head.Has("MAC ") || head.Has("wvpk") || head.Has("TTA1") || head.Has("MPCK") || head.Has("MP+"))
        {
            await Ape.StreamAsync(src, at, b).ConfigureAwait(false);
            await Ape.ReadAsync(src, b, picture).ConfigureAwait(false);
            if (!b.HasText) await Id3.ReadV1Async(src, b).ConfigureAwait(false);
        }
        else if (at > 0 || Mpeg.IsSync(head, 0) || Mpeg.IsAdts(head, 0)) await Mpeg.ReadAsync(src, at, b, picture).ConfigureAwait(false);
        else return false;
        return true;
    }
}

/// <summary>Dónde está la mejor portada vista hasta ahora; la frontal (tipo 3) gana a cualquiera.</summary>
internal sealed class PictureRef
{
    private long at = -1;
    private int length;
    private Func<byte[], byte[]?>? extract;
    /// <summary>Ya se encontró la frontal: no hace falta seguir buscando.</summary>
    public bool Front { get; private set; }
    /// <summary>Una que ya está en memoria (de una etiqueta ID3 desincronizada); se usa si no hay otra.</summary>
    public byte[]? Inline { get; set; }

    /// <param name="take">Cómo se saca la imagen de ese trozo; null: es entero.</param>
    public void Offer(long where, int size, bool front, Func<byte[], byte[]?>? take = null)
    {
        if (size <= 0 || at >= 0 && (Front || !front)) return;
        (at, length, Front, extract) = (where, size, front, take);
    }

    public async ValueTask<byte[]?> LoadAsync(RangeReader src)
    {
        if (at < 0) return Inline;
        var data = await src.Direct(at, length).ConfigureAwait(false);
        return extract != null ? extract(data) : data;
    }
}

internal static class Vorbis
{
    /// <summary>Un bloque de comentarios: el programa que lo escribió y después textos CLAVE=valor.</summary>
    public static void Comments(byte[] p, int start, TagBuilder b)
    {
        if (start + 4 > p.Length) return;
        var at = start + 4 + p.Le32(start);
        if (at + 4 > p.Length) return;
        var count = p.Le32((int)at);
        at += 4;
        for (long i = 0; i < count && at + 4 <= p.Length; i++)
        {
            var length = p.Le32((int)at);
            at += 4;
            if (at + length > p.Length) return;
            var text = Encoding.UTF8.GetString(p, (int)at, (int)length);
            at += length;
            if (text.IndexOf('=') is > 0 and var eq) b.Field(text[..eq], text[(eq + 1)..]);
        }
    }
}

internal static class Flac
{
    private const int MostComments = 8 << 20;

    public static async Task ReadAsync(RangeReader src, long start, TagBuilder b, PictureRef? picture)
    {
        var (at, last, samples, comments) = (start + 4, false, 0L, false);
        // Se para apenas tiene los datos, los comentarios y, si se pide, la portada frontal: lo que sigue suele ser relleno y en la nube costaría otra lectura.
        while (!last && at + 4 <= src.Size && !(samples > 0 && comments && (picture == null || picture.Front)))
        {
            var h = await src.Get(at, 4).ConfigureAwait(false);
            last = (h[0] & 0x80) != 0;
            var (type, length, body) = (h[0] & 0x7F, h.Be24(1), at + 4);
            if (body + length > src.Size) break;
            if (type == 0 && length >= 18) samples = StreamInfo(await src.Get(body, 18).ConfigureAwait(false), 0, b);
            else if (type == 4 && length <= MostComments) { Vorbis.Comments(await src.Get(body, length).ConfigureAwait(false), 0, b); comments = true; }
            else if (type == 6 && picture != null && length > 32 && PictureHeader(await src.Get(body, Math.Min(length, 2048)).ConfigureAwait(false)) is { } pic && pic.Offset + (long)pic.Length <= length)
                picture.Offer(body + pic.Offset, pic.Length, pic.Type == 3);
            at = body + length;
        }
        if (b.SampleRate <= 0 || samples <= 0) return;
        b.DurationMs = samples * 1000 / b.SampleRate;
        if (b.DurationMs > 0) b.BitrateKbps = (int)((src.Size - at) * 8 / b.DurationMs);
    }

    /// <summary>Frecuencia, canales y bits. Devuelve cuántas muestras tiene.</summary>
    public static long StreamInfo(byte[] p, int i, TagBuilder b)
    {
        b.SampleRate = p[i + 10] << 12 | p[i + 11] << 4 | p[i + 12] >> 4;
        b.Channels = (p[i + 12] >> 1 & 7) + 1;
        b.BitDepth = ((p[i + 12] & 1) << 4 | p[i + 13] >> 4) + 1;
        return (long)(p[i + 13] & 0x0F) << 32 | p.Be32(i + 14);
    }

    /// <summary>De un bloque PICTURE: qué portada es, dónde empieza la imagen y cuánto mide. Null si no se entiende.</summary>
    public static (int Type, int Offset, int Length)? PictureHeader(byte[] p)
    {
        if (p.Length < 32) return null;
        var type = (int)p.Be32(0);
        var at = 8 + p.Be32(4);
        if (at + 4 > p.Length) return null;
        at += 4 + p.Be32((int)at);
        if (at + 20 > p.Length) return null;
        var length = p.Be32((int)at + 16);
        return length <= int.MaxValue ? (type, (int)at + 20, (int)length) : null;
    }

    /// <summary>La imagen de un bloque PICTURE en base64, como lo guarda Ogg.</summary>
    public static byte[]? PictureIn(string base64)
    {
        try
        {
            var p = Convert.FromBase64String(base64);
            return PictureHeader(p) is { Length: > 0 } h && h.Offset + (long)h.Length <= p.Length ? p[h.Offset..(h.Offset + h.Length)] : null;
        }
        catch (FormatException) { return null; }   // otra cosa guardada con ese nombre
    }
}
