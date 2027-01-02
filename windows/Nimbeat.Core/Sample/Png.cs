using System.Buffers.Binary;
using System.IO.Compression;

namespace Nimbeat.Sample;

/// <summary>Escribe un PNG sin bibliotecas: lo usan las portadas de muestra y las capturas del recorrido.</summary>
public static class Png
{
    private static readonly uint[] Table = Enumerable.Range(0, 256).Select(n => { var c = (uint)n; for (var k = 0; k < 8; k++) c = (c & 1) != 0 ? 0xEDB88320 ^ c >> 1 : c >> 1; return c; }).ToArray();

    /// <param name="bgra">Cuatro bytes por punto, de arriba abajo, como los entrega Windows. La transparencia se ignora.</param>
    public static byte[] Encode(ReadOnlySpan<byte> bgra, int width, int height)
    {
        var rows = new byte[(width * 3 + 1) * height];   // cada fila empieza con su filtro: 0, ninguno
        for (int y = 0, i = 0, o = 0; y < height; y++)
        {
            o++;
            for (var x = 0; x < width; x++, i += 4) { rows[o++] = bgra[i + 2]; rows[o++] = bgra[i + 1]; rows[o++] = bgra[i]; }
        }
        using var packed = new MemoryStream();
        using (var z = new ZLibStream(packed, CompressionLevel.Fastest, leaveOpen: true)) z.Write(rows);
        var head = new byte[13];
        BinaryPrimitives.WriteInt32BigEndian(head, width);
        BinaryPrimitives.WriteInt32BigEndian(head.AsSpan(4), height);
        (head[8], head[9]) = (8, 2);   // 8 bits, RGB
        using var file = new MemoryStream();
        file.Write([0x89, (byte)'P', (byte)'N', (byte)'G', 0x0D, 0x0A, 0x1A, 0x0A]);
        Chunk(file, "IHDR"u8, head);
        Chunk(file, "IDAT"u8, packed.ToArray());
        Chunk(file, "IEND"u8, []);
        return file.ToArray();
    }

    private static void Chunk(Stream file, ReadOnlySpan<byte> name, ReadOnlySpan<byte> data)
    {
        Span<byte> four = stackalloc byte[4];
        BinaryPrimitives.WriteInt32BigEndian(four, data.Length);
        file.Write(four);
        file.Write(name);
        file.Write(data);
        var crc = 0xFFFFFFFF;
        foreach (var b in name) crc = Table[(crc ^ b) & 0xFF] ^ crc >> 8;
        foreach (var b in data) crc = Table[(crc ^ b) & 0xFF] ^ crc >> 8;
        BinaryPrimitives.WriteUInt32BigEndian(four, ~crc);
        file.Write(four);
    }
}
