// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Buffers.Binary;
using System.Text;

namespace Nimbeat.Tags;

/// <summary>Acceso a unos bytes de un archivo: <see cref="RangeReader"/> si se leen por partes, <see cref="MemoryBytes"/> si ya están en memoria.</summary>
public interface IByteSource
{
    long Size { get; }
    /// <summary>Lanza <see cref="EndOfStreamException"/> si se sale del archivo.</summary>
    ValueTask<byte[]> Get(long at, int length);
}

/// <summary>Leer las etiquetas costaría más de lo permitido: el archivo está dañado o es muy raro.</summary>
public sealed class TagLimitException(string message) : IOException(message);

/// <summary>
/// Lee un archivo por bloques de 32 KB, solo los que hacen falta, y los guarda mientras dure: el lector de etiquetas recorre los encabezados y se salta el audio y las portadas
/// sin traerlos. Vale igual para un archivo del disco y para uno de la nube.
/// </summary>
/// <param name="fetch">Trae un trozo: desde dónde y cuánto. Devuelve menos solo si el archivo se acabó.</param>
/// <param name="most">Lo máximo que se trae en bloques.</param>
public sealed class RangeReader(long size, Func<long, int, ValueTask<byte[]>> fetch, long most = 4L << 20) : IByteSource
{
    // Chicos: una primera lectura de miles de archivos cuesta unos 32 KB cada uno.
    public const int Block = 32 * 1024;
    private const int MostPicture = 12 << 20;
    private readonly Dictionary<long, byte[]> blocks = [];

    public long Size { get; } = size;
    public long Fetched { get; private set; }

    public async ValueTask<byte[]> Get(long at, int length)
    {
        if (length < 0 || at < 0 || at > Size - length) throw new EndOfStreamException($"{at}+{length} fuera de {Size}");
        if (length == 0) return [];
        var (first, last) = (at / Block, (at + length - 1) / Block);
        for (var b = first; b <= last; b++)
        {
            if (blocks.ContainsKey(b)) continue;
            var e = b;
            while (e + 1 <= last && !blocks.ContainsKey(e + 1)) e++;
            var (start, n) = (b * Block, (int)(Math.Min(Size, (e + 1) * Block) - b * Block));
            if (Fetched + n > most) throw new TagLimitException($"Más de {most >> 10} KB de etiquetas");
            var data = await fetch(start, n).ConfigureAwait(false);
            if (data.Length < n) throw new EndOfStreamException($"Lectura corta en {start}");
            Fetched += n;
            if (b == e) { blocks[b] = data; continue; }
            for (var off = 0; off < n; off += Block) blocks[b + off / Block] = data[off..Math.Min(n, off + Block)];
            b = e;
        }
        if (first == last && at % Block == 0 && blocks[first].Length == length) return blocks[first];
        var made = GC.AllocateUninitializedArray<byte>(length);
        for (var done = 0; done < length;)
        {
            var (block, inside) = (blocks[(at + done) / Block], (int)((at + done) % Block));
            var take = Math.Min(block.Length - inside, length - done);
            block.AsSpan(inside, take).CopyTo(made.AsSpan(done));
            done += take;
        }
        return made;
    }

    /// <summary>Un trozo grande que se lee una vez y no se guarda: una portada.</summary>
    public async ValueTask<byte[]> Direct(long at, int length)
    {
        if (length is <= 0 or > MostPicture || at < 0 || at > Size - length) throw new TagLimitException($"Portada de {length} bytes");
        var data = await fetch(at, length).ConfigureAwait(false);
        return data.Length == length ? data : throw new EndOfStreamException("Portada cortada");
    }
}

public sealed class MemoryBytes(byte[] data) : IByteSource
{
    public long Size => data.Length;
    public ValueTask<byte[]> Get(long at, int length) => length >= 0 && at >= 0 && at <= data.Length - length
        ? new(data.AsSpan((int)at, length).ToArray()) : throw new EndOfStreamException($"{at}+{length} fuera de {data.Length}");
}

internal static class Bytes
{
    public static int Be16(this byte[] p, int i) => BinaryPrimitives.ReadUInt16BigEndian(p.AsSpan(i));
    public static int Be24(this byte[] p, int i) => p[i] << 16 | p[i + 1] << 8 | p[i + 2];
    public static long Be32(this byte[] p, int i) => BinaryPrimitives.ReadUInt32BigEndian(p.AsSpan(i));
    public static long Be64(this byte[] p, int i) => BinaryPrimitives.ReadInt64BigEndian(p.AsSpan(i));
    public static int Le16(this byte[] p, int i) => BinaryPrimitives.ReadUInt16LittleEndian(p.AsSpan(i));
    public static long Le32(this byte[] p, int i) => BinaryPrimitives.ReadUInt32LittleEndian(p.AsSpan(i));
    public static long Le64(this byte[] p, int i) => BinaryPrimitives.ReadInt64LittleEndian(p.AsSpan(i));
    /// <summary>Un tamaño de 32 bits donde solo cabe un trozo de memoria; el que no cabe es de un archivo dañado.</summary>
    public static int Size(long n) => n is >= 0 and <= int.MaxValue ? (int)n : throw new EndOfStreamException($"Tamaño imposible: {n}");
    public static int SynchSafe(this byte[] p, int i) => (p[i] & 0x7F) << 21 | (p[i + 1] & 0x7F) << 14 | (p[i + 2] & 0x7F) << 7 | p[i + 3] & 0x7F;
    public static string Ascii(this byte[] p, int i, int n) => Encoding.Latin1.GetString(p, i, n);
    public static bool Has(this byte[] p, string text, int at = 0)
    {
        if (at < 0 || p.Length < at + text.Length) return false;
        for (var i = 0; i < text.Length; i++) if (p[at + i] != text[i]) return false;
        return true;
    }

    private static readonly UTF8Encoding Strict = new(false, throwOnInvalidBytes: true);
    private const string Ansi = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ";

    /// <summary>
    /// Un texto que dice ser latin-1. Muchos programas guardan ahí UTF-8, y los de Windows, su propia página de códigos: se toma como UTF-8 solo si lo es sin errores.
    /// </summary>
    public static string Loose(ReadOnlySpan<byte> p)
    {
        if (p.IndexOfAnyExceptInRange((byte)0, (byte)0x7F) < 0) return Encoding.Latin1.GetString(p);
        try { return Strict.GetString(p); }
        catch (DecoderFallbackException) { return string.Concat(Encoding.Latin1.GetString(p).Select(c => c is >= '\u0080' and <= '\u009F' ? Ansi[c - 0x80] : c)); }
    }
}
