using System.Text;
using Nimbeat.Tags;
using static Nimbeat.Tests.Bits;

namespace Nimbeat.Tests;

/// <summary>El lector de etiquetas: las pruebas de Android (AudioTagReaderTest.kt), archivos de verdad de cada formato y archivos dañados.</summary>
public sealed class TagTests
{
    public static string Audio(string name) => Path.Combine(AppContext.BaseDirectory, "Audio", name);

    /// <summary>Hechos con ffmpeg: dos segundos, las mismas etiquetas.</summary>
    [Theory]
    [InlineData("flac.flac", 16000, 16, true), InlineData("mp3.mp3", 44100, 0, true), InlineData("aac.m4a", 44100, 0, true), InlineData("alac.m4a", 16000, 16, true), InlineData("aiff.aiff", 8000, 16, true)]
    [InlineData("vorbis.ogg", 44100, 0, false), InlineData("opus.opus", 48000, 0, false), InlineData("flac.ogg", 16000, 16, false), InlineData("wav.wav", 8000, 16, false)]
    [InlineData("wavpack.wv", 8000, 16, false), InlineData("tta.tta", 8000, 16, false), InlineData("caf.caf", 8000, 16, false), InlineData("w64.w64", 8000, 16, false), InlineData("adts.aac", 44100, 0, false)]
    public void RealFilesOfEachFormat(string name, int rate, int bits, bool cover)
    {
        var (t, picture) = Read(File.ReadAllBytes(Audio(name)), picture: true) is var r ? (r.Tags, r.Picture) : default;
        Assert.False(r.Damaged);
        Assert.Equal((rate, bits, 2), (t.SampleRate, t.BitDepth, t.Channels));
        Assert.InRange(t.DurationMs, 1950, 2150);
        Assert.True(t.BitrateKbps > 0);
        if (name is "w64.w64" or "adts.aac") return;   // ffmpeg no les escribe etiquetas
        Assert.Equal("Canción del mar", t.Title);
        Assert.Equal("Ñandú; 東京", t.Artist);
        Assert.Equal("Álbum de prueba", t.Album);
        if (name is not ("wav.wav" or "caf.caf")) Assert.Equal(("Ñandú", 2), (t.AlbumArtist, t.Disc));
        Assert.Equal((2004, 3, "Rock"), (t.Year, t.Track, t.Genre));
        Assert.Equal(cover, picture is [0xFF, 0xD8, ..]);
        if (cover) Assert.Equal(File.ReadAllBytes(Audio("cover.jpg")), picture);
    }

    [Fact]
    public void FlacCommentsAndFrontCover()
    {
        var r = Read(Flac(["TITLE=Canción", "ARTIST=Uno", "ARTIST=Dos", "ALBUM=Disco", "ALBUMARTIST=Uno", "DATE=1999-05-01", "TRACKNUMBER=3/12", "DISCNUMBER=2", "GENRE=Rock", "REPLAYGAIN_TRACK_GAIN=-6.50 dB", "ISRC=ab-c12"], Image), picture: true);
        Assert.Equal(new TrackTags("Canción", "Uno; Dos", "Disco", "Uno", "Rock", 1999, 3, 2, 10_000, 44100, 24, 2, r.Tags.BitrateKbps, -6.5f, Isrc: "ABC12"), r.Tags);
        Assert.Equal(Image, r.Picture);   // y no la contraportada, que viene antes
        Assert.Null(Read(Flac(["TITLE=x"], Image)).Picture);   // solo si se pide
    }

    [Fact]
    public void ThePictureIsDecidedWithTheTags()
    {
        TrackTags? asked = null;
        var r = TryRead(Reader(Flac(["TITLE=x", "ALBUM=Y"], Image)), t => { asked = t; return false; })!;
        Assert.Equal(("Y", null), (asked!.Album, r.Picture));
    }

    private static byte[] Mp3(bool xing = true)
    {
        var tag = Tag(3, 0, TextFrame("TIT2", "Título", wide: true), TextFrame("TPE1", "Artista"), TextFrame("TALB", "Álbum"), TextFrame("TRCK", "3/10"), TextFrame("TCON", "(17)"), TextFrame("TYER", "2004"),
            Frame("TXXX", [3, .. "REPLAYGAIN_TRACK_GAIN"u8, 0, .. "+1.25 dB"u8]), Cover, Zeros(200));
        var frame = new byte[417];   // MPEG-1 capa III, 128 kbps, 44,1 kHz
        new byte[] { 0xFF, 0xFB, 0x90, 0x64 }.CopyTo(frame, 0);
        if (xing) new Bits().Text("Xing").Be32(3).Be32(383).Be32(160_000).All.CopyTo(frame, 36);
        return [.. tag, .. frame, .. Zeros(20_000)];
    }

    [Fact]
    public void Mp3WithXing()
    {
        var (t, picture) = Read(Mp3(), picture: true) is var r ? (r.Tags, r.Picture) : default;
        Assert.Equal(new TrackTags("Título", "Artista", "Álbum", "", "Rock", 2004, 3, 0, 10004, 44100, 0, 2, 127, 1.25f), t);
        Assert.Equal(Image, picture);
        var constant = Read(Mp3(xing: false)).Tags;
        Assert.Equal(128, constant.BitrateKbps);
        Assert.InRange(constant.DurationMs, 1000, 1500);
    }

    /// <summary>Cada versión y cada codificación de ID3, la desincronización y el tamaño mal escrito de algunos programas.</summary>
    [Fact]
    public void AllTheId3s()
    {
        static byte[] Old(string id, params byte[] p) => new Bits().Text(id).Be24(p.Length).Add(p).All;
        var t = Read([.. Tag(2, 0, Old("TT2", [0, .. "Vieja"u8]), Old("TP1", [1, 0xFF, 0xFE, .. Encoding.Unicode.GetBytes("Ñandú")]), Old("PIC", [0, .. "JPG"u8, 3, 0, .. Image])), .. Zeros(100)], picture: true);
        Assert.Equal(("Vieja", "Ñandú"), (t.Tags.Title, t.Tags.Artist));
        Assert.Equal(Image, t.Picture);

        string Title(byte[] payload, int version = 3) => Read([.. Tag(version, 0, Frame("TIT2", payload)), .. Zeros(100)]).Tags.Title;
        Assert.Equal("Señal", Title([0, .. Encoding.Latin1.GetBytes("Señal")]));
        Assert.Equal("Señal", Title([0, .. "Señal"u8]));   // UTF-8 donde decía latin-1
        Assert.Equal("Don’t", Title([0, .. "Don"u8, 0x92, .. "t"u8]));   // la página de códigos de Windows
        Assert.Equal("東京", Title([1, 0xFF, 0xFE, .. Encoding.Unicode.GetBytes("東京")]));
        Assert.Equal("Si", Title([1, .. Encoding.Unicode.GetBytes("Si")]));   // sin la marca del orden
        Assert.Equal("東京", Title([2, .. Encoding.BigEndianUnicode.GetBytes("東京")]));

        // 2.4: varios artistas en un cuadro, y con más de 127 bytes el tamaño escrito como en la 2.3
        var many = Tag(4, 0, Frame("TPE1", [3, .. "Uno"u8, 0, .. "Dos"u8]), Frame("TIT2", [3, .. Encoding.UTF8.GetBytes(new string('a', 200))]), TextFrame("TALB", "Último"));
        var m = Read([.. many, .. Zeros(100)]).Tags;
        Assert.Equal(("Uno; Dos", 200, "Último"), (m.Artist, m.Title.Length, m.Album));

        // Desincronizada entera (2.3): cada FF lleva un 00 detrás, también dentro de la portada
        byte[] plain = [.. TextFrame("TIT2", "ÿ", wide: true), .. Cover];
        byte[] changed = [.. plain.SelectMany(x => x == 0xFF ? [x, 0] : new[] { x })];
        var u = Read([.. Tag(3, 0x80, changed), .. Zeros(100)], picture: true);
        Assert.Equal(Image, u.Picture);

        // ID3v1, sola al final
        var v1 = new Bits().Text("TAG").Text("Antigua".PadRight(30, '\0')).Text("Quien".PadRight(30, '\0')).Text("LP".PadRight(30, '\0')).Text("1987").Add(Zeros(28)).Add(0, 9, 17).All;
        var one = Read([0xFF, 0xFB, 0x90, 0x64, .. Zeros(3000), .. v1]).Tags;
        Assert.Equal(("Antigua", "Quien", "LP", 1987, 9, "Rock"), (one.Title, one.Artist, one.Album, one.Year, one.Track, one.Genre));
    }

    [Fact]
    public void LyricsAndMusicBrainz()
    {
        var t = Read([.. Tag(3, 0, TextFrame("TIT2", "x"), Frame("USLT", [3, .. "spa"u8, 0, .. "sin tiempos"u8]), Frame("SYLT", [3, .. "spa"u8, 2, 1, 0, .. "Hola"u8, 0, 0, 0, 0x30, 0x39]), Frame("UFID", [.. "http://musicbrainz.org"u8, 0, .. "ABC-1"u8])), .. Zeros(100)]).Tags;
        Assert.Equal(("[00:12.34]Hola", "abc-1"), (t.Lyrics, t.MbRecording));
    }

    private static byte[] Atom(string type, params byte[][] body) { byte[] all = [.. body.SelectMany(b => b)]; return new Bits().Be32(all.Length + 8).Text(type).Add(all).All; }
    private static byte[] Data(int kind, params byte[] value) => Atom("data", new Bits().Be32(kind).Be32(0).Add(value).All);

    private static byte[] M4a()
    {
        var config = Atom("alac", new Bits().Be32(0).Be32(4096).Add(0, 24, 40, 10, 14, 2).Be16(255).Be32(0).Be32(0).Be32(96000).All);
        var entry = Atom("alac", new Bits().Add(Zeros(6)).Be16(1).Be16(0).Be16(0).Be32(0).Be16(2).Be16(16).Be16(0).Be16(0).Be32(unchecked(96000L << 16)).Add(config).All);
        var trak = Atom("trak", Atom("mdia", Atom("minf", Atom("stbl", Atom("stsd", new Bits().Be32(0).Be32(1).Add(entry).All)))));
        var ilst = Atom("ilst", Atom("©nam", Data(1, [.. "Nombre"u8])), Atom("©ART", Data(1, [.. "Grupo"u8])), Atom("aART", Data(1, [.. "Grupo"u8])), Atom("©alb", Data(1, [.. "LP"u8])), Atom("trkn", Data(0, 0, 0, 0, 7, 0, 12, 0, 0)),
            Atom("disk", Data(0, 0, 0, 0, 1, 0, 2)), Atom("----", Atom("mean", [0, 0, 0, 0, .. "com.apple.iTunes"u8]), Atom("name", [0, 0, 0, 0, .. "replaygain_album_gain"u8]), Data(1, [.. "-3.00 dB"u8])), Atom("covr", Data(13, Image)));
        var mvhd = Atom("mvhd", new Bits().Be32(0).Be32(0).Be32(0).Be32(44100).Be32(441000 * 3).Add(Zeros(80)).All);
        // moov después del sonido, como lo escriben muchos programas
        return [.. Atom("ftyp", [.. "M4A \0\0\0\0M4A "u8]), .. Atom("mdat", Zeros(30_000)), .. Atom("moov", mvhd, trak, Atom("udta", Atom("meta", Zeros(4), Atom("hdlr", Zeros(25)), ilst)))];
    }

    [Fact]
    public void AlacWithItsDataAtTheEnd()
    {
        var r = Read(M4a(), picture: true);
        Assert.Equal(new TrackTags("Nombre", "Grupo", "LP", "Grupo", "", 0, 7, 1, 30_000, 96000, 24, 2, r.Tags.BitrateKbps, 0, -3, Codec: "ALAC"), r.Tags);
        Assert.Equal(Image, r.Picture);
    }

    [Fact]
    public void DsdFiles()
    {
        var prop = new Bits().Text("SND FS  ").Be64(4).Be32(2822400).Text("CHNL").Be64(10).Be16(2).Text("SLFTSRGT").Text("CMPR").Be64(20).Text("DSD ").Add(14).Text("not compressed").Add(0).All;
        var title = Encoding.UTF8.GetBytes("Título DFF");
        var diin = new Bits().Text("DITI").Be64(4 + title.Length + (title.Length & 1)).Be32(title.Length).Add(title).Add(Zeros(title.Length & 1)).Text("DIAR").Be64(10).Be32(5).Text("Banda").Add(0).All;
        var (id3, audio) = (Tag(3, 0, TextFrame("TALB", "Álbum DSD"), TextFrame("TRCK", "4")), 2822400 / 8 * 2 * 3);
        var dff = new Bits().Text("FRM8").Be64(4 + 16 + 12 + prop.Length + 12 + diin.Length + 12 + audio + 12 + id3.Length).Text("DSD FVER").Be64(4).Be32(0x01050000).Text("PROP").Be64(prop.Length).Add(prop)
            .Text("DIIN").Be64(diin.Length).Add(diin).Text("DSD ").Be64(audio).Add(Zeros(audio)).Text("ID3 ").Be64(id3.Length).Add(id3).All;
        Assert.Equal(new TrackTags("Título DFF", "Banda", "Álbum DSD", Track: 4, DurationMs: 3000, SampleRate: 2822400, BitDepth: 1, Channels: 2, BitrateKbps: 5644), Read(dff).Tags);

        (id3, audio) = (Tag(3, 0, TextFrame("TIT2", "Uno"), TextFrame("TPE1", "Dos"), Cover), 2822400 * 2 / 8 * 2);
        var meta = 28L + 52 + 12 + audio;
        var dsf = new Bits().Text("DSD ").Le64(28).Le64(meta + id3.Length).Le64(meta).Text("fmt ").Le64(52).Le32(1).Le32(0).Le32(2).Le32(2).Le32(2822400).Le32(1).Le64(2822400L * 2).Le32(4096).Le32(0)
            .Text("data").Le64(12 + audio).Add(Zeros(audio)).Add(id3).All;
        var r = Read(dsf, picture: true);
        Assert.Equal(("Uno", "Dos", 2000L, 2822400), (r.Tags.Title, r.Tags.Artist, r.Tags.DurationMs, r.Tags.SampleRate));
        Assert.Equal(Image, r.Picture);
    }

    /// <summary>Monkey's Audio, que ffmpeg no sabe escribir: su encabezado y una etiqueta APEv2 con portada.</summary>
    [Fact]
    public void MonkeysAudioWithItsTag()
    {
        static byte[] Item(string key, int flags, byte[] value) => new Bits().Le32(value.Length).Le32(flags).Text(key).Add(0).Add(value).All;
        byte[] items = [.. Item("Title", 0, [.. "Mono"u8]), .. Item("Artist", 0, [.. "A"u8, 0, .. "B"u8]), .. Item("Cover Art (Front)", 2, [.. "cover.jpg"u8, 0, .. Image])];
        var header = new Bits().Text("MAC ").Le16(3990).Le16(0).Le32(52).Le32(24).Add(Zeros(36)).Le16(2000).Le16(0).Le32(73728).Le32(1000).Le32(3).Le16(16).Le16(2).Le32(44100).All;
        var footer = new Bits().Text("APETAGEX").Le32(2000).Le32(items.Length + 32).Le32(3).Le32(0).Add(Zeros(8)).All;
        var r = Read([.. header, .. Zeros(5000), .. items, .. footer], picture: true);
        Assert.Equal(("Mono", "A; B", 44100, 16, 2, (73728 * 2 + 1000) * 1000L / 44100), (r.Tags.Title, r.Tags.Artist, r.Tags.SampleRate, r.Tags.BitDepth, r.Tags.Channels, r.Tags.DurationMs));
        Assert.Equal(Image, r.Picture);
    }

    [Fact]
    public void OnlyTheHeaderOfALargeFileIsRead()
    {
        var (small, fetched) = (Flac(["TITLE=x"], audio: 10), 0L);
        var r = new RangeReader(40L << 20, (at, n) =>
        {
            fetched += n;
            var b = new byte[n];
            if (at < small.Length) small.AsSpan((int)at, (int)Math.Min(n, small.Length - at)).CopyTo(b);
            return new(b);
        });
        Assert.Equal("x", TryRead(r)!.Tags.Title);
        Assert.True(fetched <= RangeReader.Block, $"{fetched}");
    }

    [Fact]
    public void AnUnknownFormatGivesNothing()
    {
        Assert.Null(TryRead(Reader([.. Enumerable.Repeat((byte)7, 5000)])));
        Assert.Null(TryRead(Reader([1, 2, 3])));
    }

    /// <summary>Un archivo cortado en cualquier parte, o con bytes cambiados al azar, nunca falla ni cuelga: da lo que se alcanzó a leer.</summary>
    [Fact]
    public void DamagedFilesNeverBreakIt()
    {
        var random = new Random(5);
        List<byte[]> all = [.. Directory.GetFiles(Audio(""), "*.*").Where(f => !f.EndsWith(".jpg")).Select(File.ReadAllBytes), Flac(["TITLE=x"], Image), Mp3(), M4a()];
        foreach (var good in all)
        {
            for (var i = 0; i < 60; i++) _ = TryRead(Reader(good[..random.Next(good.Length)]), _ => true);
            for (var i = 0; i < 300; i++)
            {
                var bad = (byte[])good.Clone();
                for (var n = random.Next(1, 30); n > 0; n--) bad[random.Next(random.Next(2) == 0 ? Math.Min(bad.Length, 600) : bad.Length)] = (byte)random.Next(256);
                _ = TryRead(Reader(bad), _ => true);
            }
        }
        // Cortado justo después de los comentarios: el título queda
        var cut = Flac(["TITLE=Entera", "ALBUM=Y"], Image)[..200];
        Assert.Equal("Entera", TryRead(Reader(cut), _ => true)!.Tags.Title);
    }

    /// <summary>Lo que falla al traer los datos no es culpa del archivo: llega a quien lo pidió.</summary>
    [Fact]
    public async Task ABrokenConnectionIsNotADamagedFile() =>
        await Assert.ThrowsAsync<IOException>(() => AudioTagReader.ReadAsync(new RangeReader(100_000, (_, _) => throw new IOException("se fue la red"))));
}
