using System.Buffers.Binary;
using System.Text;
using Nimbeat.Tags;

namespace Nimbeat.Tests;

/// <summary>Arma archivos de audio a mano, byte por byte, como en AudioTagReaderTest.kt: así se prueba cada rareza de los formatos.</summary>
internal sealed class Bits
{
    private readonly MemoryStream to = new();
    public byte[] All => to.ToArray();
    public long Length => to.Length;
    public Bits Add(params ReadOnlySpan<byte> b) { to.Write(b); return this; }
    public Bits Text(string s) => Add(Encoding.Latin1.GetBytes(s));
    public Bits Be16(int v) { Span<byte> b = stackalloc byte[2]; BinaryPrimitives.WriteUInt16BigEndian(b, (ushort)v); return Add(b); }
    public Bits Be24(int v) => Add((byte)(v >> 16), (byte)(v >> 8), (byte)v);
    public Bits Be32(long v) { Span<byte> b = stackalloc byte[4]; BinaryPrimitives.WriteUInt32BigEndian(b, (uint)v); return Add(b); }
    public Bits Be64(long v) { Span<byte> b = stackalloc byte[8]; BinaryPrimitives.WriteInt64BigEndian(b, v); return Add(b); }
    public Bits Le16(int v) => Add((byte)v, (byte)(v >> 8));
    public Bits Le32(long v) { Span<byte> b = stackalloc byte[4]; BinaryPrimitives.WriteUInt32LittleEndian(b, (uint)v); return Add(b); }
    public Bits Le64(long v) { Span<byte> b = stackalloc byte[8]; BinaryPrimitives.WriteInt64LittleEndian(b, v); return Add(b); }
    public Bits Synch(int v) => Add((byte)(v >> 21 & 127), (byte)(v >> 14 & 127), (byte)(v >> 7 & 127), (byte)(v & 127));
    public static byte[] Zeros(int n) => new byte[n];

    /// <summary>Algo que se reconoce como imagen y pasa de los 64 bytes.</summary>
    public static readonly byte[] Image = [0xFF, 0xD8, .. Enumerable.Range(2, 298).Select(i => (byte)(i * 7))];

    public static byte[] Comments(params string[] fields)
    {
        var b = new Bits().Le32(4).Text("test").Le32(fields.Length);
        foreach (var f in fields) { var u = Encoding.UTF8.GetBytes(f); b.Le32(u.Length).Add(u); }
        return b.All;
    }

    public static byte[] Picture(int type, byte[] data) => new Bits().Be32(type).Be32(10).Text("image/jpeg").Be32(0).Be32(500).Be32(500).Be32(24).Be32(0).Be32(data.Length).Add(data).All;

    /// <summary>Un FLAC de 44,1 kHz, estéreo y 24 bits.</summary>
    public static byte[] Flac(string[] fields, byte[]? picture = null, int audio = 4000, double seconds = 10)
    {
        var comments = Comments(fields);
        var b = new Bits().Text("fLaC").Add(0).Be24(34).Be16(4096).Be16(4096).Be24(0).Be24(0).Be64(44100L << 44 | 1L << 41 | 23L << 36 | (long)(44100 * seconds)).Add(Zeros(16))
            .Add((byte)(picture != null ? 4 : 0x84)).Be24(comments.Length).Add(comments);
        if (picture != null)
        {
            var (back, front) = (Picture(4, [.. Enumerable.Repeat((byte)1, 100)]), Picture(3, picture));
            b.Add(6).Be24(back.Length).Add(back).Add(0x86).Be24(front.Length).Add(front);
        }
        return b.Add(Zeros(audio)).All;
    }

    public static byte[] Frame(string id, params byte[] payload) => new Bits().Text(id).Be32(payload.Length).Be16(0).Add(payload).All;
    public static byte[] TextFrame(string id, string text, bool wide = false) => Frame(id, wide ? [1, 0xFE, 0xFF, .. Encoding.BigEndianUnicode.GetBytes(text)] : [3, .. Encoding.UTF8.GetBytes(text)]);
    public static byte[] Cover => Frame("APIC", [0, .. "image/jpeg"u8, 0, 3, .. "c"u8, 0, .. Image]);

    public static byte[] Tag(int version, int flags, params byte[][] frames) { byte[] all = [.. frames.SelectMany(f => f)]; return new Bits().Text("ID3").Add((byte)version, 0, (byte)flags).Synch(all.Length).Add(all).All; }

    public static RangeReader Reader(byte[] data) => new(data.Length, (at, n) => new(data[(int)at..(int)Math.Min(data.Length, at + n)]));
    public static TagResult? TryRead(RangeReader src, Func<TrackTags, bool>? picture = null) => AudioTagReader.ReadAsync(src, picture).GetAwaiter().GetResult();
    public static TagResult Read(byte[] data, bool picture = false) => TryRead(Reader(data), picture ? _ => true : null)!;
}
