// Pruebas portadas de Mod Aurora (sp0ts/ModAurora), Apache 2.0.
package app.nimbeat.library.tags

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class AudioTagReaderTest {

    // ---- byte builders --------------------------------------------------------------------------------------

    private fun bytes(build: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).build() }.toByteArray()

    private fun DataOutputStream.le32(v: Long) { write((v and 0xFF).toInt()); write((v shr 8 and 0xFF).toInt()); write((v shr 16 and 0xFF).toInt()); write((v shr 24 and 0xFF).toInt()) }
    private fun DataOutputStream.le16(v: Int) { write(v and 0xFF); write(v shr 8 and 0xFF) }
    private fun DataOutputStream.le64(v: Long) { le32(v and 0xFFFFFFFFL); le32(v ushr 32) }
    private fun DataOutputStream.ascii(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))
    private fun DataOutputStream.be24(v: Int) { write(v shr 16 and 0xFF); write(v shr 8 and 0xFF); write(v and 0xFF) }
    private fun DataOutputStream.synchsafe(v: Int) { write(v shr 21 and 0x7F); write(v shr 14 and 0x7F); write(v shr 7 and 0x7F); write(v and 0x7F) }

    private val image = ByteArray(300) { (it * 7).toByte() }.also { it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte() }

    private fun vorbisComment(vararg fields: String) = bytes {
        val vendor = "test".toByteArray(); le32(vendor.size.toLong()); write(vendor)
        le32(fields.size.toLong())
        fields.forEach { val f = it.toByteArray(Charsets.UTF_8); le32(f.size.toLong()); write(f) }
    }

    private fun flacPicture(type: Int, data: ByteArray) = bytes {
        writeInt(type); val mime = "image/jpeg".toByteArray(); writeInt(mime.size); write(mime)
        writeInt(0); writeInt(500); writeInt(500); writeInt(24); writeInt(0); writeInt(data.size); write(data)
    }

    private fun flac(vararg fields: String, picture: Boolean = true, audio: Int = 4000) = bytes {
        ascii("fLaC")
        // STREAMINFO: 44.1 kHz, stereo, 24 bit, 441000 samples (10 s)
        write(0); be24(34)
        writeShort(4096); writeShort(4096); be24(0); be24(0)
        writeLong((44100L shl 44) or (1L shl 41) or (23L shl 36) or 441000L)
        write(ByteArray(16))
        val comment = vorbisComment(*fields)
        write(if (picture) 4 else 0x84); be24(comment.size); write(comment)
        if (picture) {
            val back = flacPicture(4, ByteArray(100) { 1 })
            write(6); be24(back.size); write(back)
            val front = flacPicture(3, image)
            write(0x86); be24(front.size); write(front)
        }
        write(ByteArray(audio))
    }

    private fun reader(data: ByteArray) = RangeReader(data.size.toLong()) { off, len ->
        data.copyOfRange(off.toInt(), minOf(data.size, (off + len).toInt()))
    }

    private fun read(data: ByteArray, picture: Boolean = false): TagResult = runBlocking { AudioTagReader.read(reader(data), picture)!! }

    // ---- formats ------------------------------------------------------------------------------------------

    @Test fun flacStreamInfoCommentsAndFrontCover() {
        val r = read(flac("TITLE=Canción", "ARTIST=Uno", "ARTIST=Dos", "ALBUM=Disco", "ALBUMARTIST=Uno", "DATE=1999-05-01",
            "TRACKNUMBER=3/12", "DISCNUMBER=2", "GENRE=Rock", "REPLAYGAIN_TRACK_GAIN=-6.50 dB"), picture = true)
        val t = r.tags
        assertEquals("Canción", t.title)
        assertEquals("Uno; Dos", t.artist)
        assertEquals("Disco", t.album)
        assertEquals("Uno", t.albumArtist)
        assertEquals(1999, t.year)
        assertEquals(3, t.track)
        assertEquals(2, t.disc)
        assertEquals(10_000L, t.durationMs)
        assertEquals(44100, t.sampleRate)
        assertEquals(24, t.bitDepth)
        assertEquals(2, t.channels)
        assertEquals(-6.5f, t.replayGainTrack)
        assertArrayEquals(image, r.picture)
    }

    @Test fun pictureIsOnlyReadWhenAsked() {
        assertNull(read(flac("TITLE=x")).picture)
    }

    private fun id3Frame(id: String, payload: ByteArray) = bytes { ascii(id); writeInt(payload.size); writeShort(0); write(payload) }
    private fun id3Text(id: String, text: String, utf16: Boolean = false) =
        id3Frame(id, if (utf16) byteArrayOf(1) + text.toByteArray(Charsets.UTF_16) else byteArrayOf(3) + text.toByteArray(Charsets.UTF_8))

    private fun mp3(withXing: Boolean = true) = bytes {
        val frames = id3Text("TIT2", "Título", utf16 = true) + id3Text("TPE1", "Artista") + id3Text("TALB", "Álbum") +
            id3Text("TRCK", "3/10") + id3Text("TCON", "(17)") + id3Text("TYER", "2004") +
            id3Frame("TXXX", byteArrayOf(3) + "REPLAYGAIN_TRACK_GAIN".toByteArray() + byteArrayOf(0) + "+1.25 dB".toByteArray()) +
            id3Frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3) + "c".toByteArray() + byteArrayOf(0) + image)
        val padding = 200
        ascii("ID3"); write(3); write(0); write(0); synchsafe(frames.size + padding); write(frames); write(ByteArray(padding))
        // MPEG-1 layer III, 128 kbps, 44.1 kHz, joint stereo
        val frame = ByteArray(417)
        frame[0] = 0xFF.toByte(); frame[1] = 0xFB.toByte(); frame[2] = 0x90.toByte(); frame[3] = 0x64
        if (withXing) {
            "Xing".toByteArray().copyInto(frame, 36)
            frame[43] = 3 // frames and bytes present
            byteArrayOf(0, 0, 1, 127).copyInto(frame, 44) // 383 frames
            byteArrayOf(0, 2, 0x71, 0).copyInto(frame, 48) // 160000 bytes
        }
        write(frame); write(ByteArray(20_000))
    }

    @Test fun mp3Id3v23WithXingHeader() {
        val r = read(mp3(), picture = true)
        val t = r.tags
        assertEquals("Título", t.title)
        assertEquals("Artista", t.artist)
        assertEquals("Álbum", t.album)
        assertEquals(3, t.track)
        assertEquals("Rock", t.genre)
        assertEquals(2004, t.year)
        assertEquals(1.25f, t.replayGainTrack)
        assertEquals(44100, t.sampleRate)
        assertEquals(10004L, t.durationMs) // 383 frames x 1152 samples at 44.1 kHz
        assertEquals(127, t.bitrateKbps)
        assertArrayEquals(image, r.picture)
    }

    @Test fun mp3ConstantBitrateEstimate() {
        val data = mp3(withXing = false)
        val t = read(data).tags
        assertEquals(128, t.bitrateKbps)
        assertTrue(t.durationMs in 1000..1500)
    }

    private fun atom(type: String, body: ByteArray) = bytes { writeInt(body.size + 8); ascii(type); write(body) }
    private fun dataAtom(kind: Int, value: ByteArray) = atom("data", bytes { writeInt(kind); writeInt(0); write(value) })

    private fun m4a() = bytes {
        write(atom("ftyp", "M4A \u0000\u0000\u0000\u0000M4A ".toByteArray(Charsets.ISO_8859_1)))
        write(atom("mdat", ByteArray(30_000)))
        val mvhd = atom("mvhd", bytes { writeInt(0); writeInt(0); writeInt(0); writeInt(44100); writeInt(441000 * 3); write(ByteArray(80)) })
        val alacConfig = atom("alac", bytes {
            writeInt(0); writeInt(4096); write(0); write(24); write(40); write(10); write(14); write(2)
            writeShort(255); writeInt(0); writeInt(0); writeInt(96000)
        })
        val entry = bytes {
            val body = bytes { write(ByteArray(6)); writeShort(1); writeShort(0); writeShort(0); writeInt(0)
                writeShort(2); writeShort(16); writeShort(0); writeShort(0); writeInt(96000 shl 16); write(alacConfig) }
            writeInt(body.size + 8); ascii("alac"); write(body)
        }
        val stsd = atom("stsd", bytes { writeInt(0); writeInt(1); write(entry) })
        val trak = atom("trak", atom("mdia", atom("minf", atom("stbl", stsd))))
        val ilst = atom("ilst",
            atom("©nam", dataAtom(1, "Nombre".toByteArray())) +
            atom("©ART", dataAtom(1, "Grupo".toByteArray())) +
            atom("aART", dataAtom(1, "Grupo".toByteArray())) +
            atom("©alb", dataAtom(1, "LP".toByteArray())) +
            atom("trkn", dataAtom(0, byteArrayOf(0, 0, 0, 7, 0, 12, 0, 0))) +
            atom("disk", dataAtom(0, byteArrayOf(0, 0, 0, 1, 0, 2))) +
            atom("----", atom("mean", bytes { writeInt(0); ascii("com.apple.iTunes") }) + atom("name", bytes { writeInt(0); ascii("replaygain_album_gain") }) +
                dataAtom(1, "-3.00 dB".toByteArray())) +
            atom("covr", dataAtom(13, image)))
        val meta = atom("meta", bytes { writeInt(0); write(atom("hdlr", ByteArray(25))); write(ilst) })
        // moov after mdat, the way many encoders write it
        write(atom("moov", mvhd + trak + atom("udta", meta)))
    }

    @Test fun m4aAlacWithMoovAtTheEnd() {
        val r = read(m4a(), picture = true)
        val t = r.tags
        assertEquals("Nombre", t.title)
        assertEquals("Grupo", t.artist)
        assertEquals("LP", t.album)
        assertEquals(7, t.track)
        assertEquals(1, t.disc)
        assertEquals(30_000L, t.durationMs)
        assertEquals(96000, t.sampleRate)
        assertEquals(24, t.bitDepth)
        assertEquals(-3f, t.replayGainAlbum)
        assertArrayEquals(image, r.picture)
    }

    private fun oggPage(granule: Long, seq: Int, packet: ByteArray, first: Boolean = false) = bytes {
        ascii("OggS"); write(0); write(if (first) 2 else 0); le64(granule); le32(0x1234); le32(seq.toLong()); le32(0)
        val laces = ArrayList<Int>()
        var left = packet.size
        while (left >= 255) { laces += 255; left -= 255 }
        laces += left
        write(laces.size); laces.forEach { write(it) }; write(packet)
    }

    @Test fun opusHeadTagsAndLength() {
        val head = bytes { ascii("OpusHead"); write(1); write(2); le16(312); le32(44100); le16(0); write(0) }
        val tags = bytes { ascii("OpusTags"); write(vorbisComment("TITLE=Ópera", "ARTIST=Voz", "ALBUM=Ogg", "TRACKNUMBER=5")) }
        val data = oggPage(0, 0, head, first = true) + oggPage(0, 1, tags) + oggPage(960, 2, ByteArray(500)) +
            oggPage(48000L * 5 + 312, 3, ByteArray(300))
        val t = read(data).tags
        assertEquals("Ópera", t.title)
        assertEquals("Voz", t.artist)
        assertEquals(5, t.track)
        assertEquals(2, t.channels)
        assertEquals(5000L, t.durationMs)
    }

    @Test fun wavFormatInfoListAndLength() {
        val info = bytes { ascii("INFO"); ascii("INAM"); le32(6); ascii("Pista\u0000"); ascii("IART"); le32(4); ascii("Yo\u0000\u0000") }
        val data = bytes {
            ascii("RIFF"); le32(0); ascii("WAVE")
            ascii("fmt "); le32(16); le16(1); le16(2); le32(44100); le32(176400); le16(4); le16(16)
            ascii("LIST"); le32(info.size.toLong()); write(info)
            ascii("data"); le32(176400L / 2); write(ByteArray(176400 / 2))
        }
        val t = read(data).tags
        assertEquals("Pista", t.title)
        assertEquals("Yo", t.artist)
        assertEquals(500L, t.durationMs)
        assertEquals(16, t.bitDepth)
        assertEquals(1411, t.bitrateKbps)
    }

    @Test fun unknownFormatGivesNothing() {
        assertNull(runBlocking { AudioTagReader.read(reader(ByteArray(5000) { 7 }), false) })
    }

    @Test fun readsOnlyHeadersOfALargeFile() {
        // a 40 MB flac: tags come from the first blocks, the audio is never fetched
        val small = flac("TITLE=x", picture = false, audio = 10)
        val size = 40L shl 20
        var fetched = 0L
        val r = RangeReader(size) { off, len ->
            fetched += len
            ByteArray(len) { i -> small.getOrElse((off + i).toInt()) { 0 } }
        }
        runBlocking { AudioTagReader.read(r, false) }
        assertTrue("fetched $fetched", fetched <= RangeReader.BLOCK)
    }

    // ---- background scan ----------------------------------------------------------------------------------

    // ---- DSD (Nimbeat) -------------------------------------------------------------------------------------

    private fun DataOutputStream.be64(v: Long) = writeLong(v)
    private fun id3Tag(vararg frames: ByteArray) = bytes {
        val all = frames.fold(ByteArray(0)) { a, f -> a + f }
        ascii("ID3"); write(3); write(0); write(0); synchsafe(all.size); write(all)
    }

    @Test fun dffPropDiinAndId3() {
        val data = bytes {
            val prop = bytes {
                ascii("SND ")
                ascii("FS  "); be64(4); writeInt(2822400)
                ascii("CHNL"); be64(10); writeShort(2); ascii("SLFTSRGT")
                ascii("CMPR"); be64(20); ascii("DSD "); write(14); ascii("not compressed"); write(0)
            }
            val diin = bytes {
                val t = "Título DFF".toByteArray(Charsets.UTF_8)
                ascii("DITI"); be64(4L + t.size + (t.size and 1)); writeInt(t.size); write(t); if (t.size and 1 == 1) write(0)
                ascii("DIAR"); be64(10); writeInt(5); ascii("Banda"); write(0)
            }
            val id3 = id3Tag(id3Text("TALB", "Álbum DSD"), id3Text("TRCK", "4"))
            val audio = 2822400L / 8 * 2 * 3   // 3 s de DSD64 estéreo
            val body = 4 + 12 + 4 + 12 + prop.size + 12 + diin.size + 12 + audio + 12 + id3.size
            ascii("FRM8"); be64(body); ascii("DSD ")
            ascii("FVER"); be64(4); writeInt(0x01050000)
            ascii("PROP"); be64(prop.size.toLong()); write(prop)
            ascii("DIIN"); be64(diin.size.toLong()); write(diin)
            ascii("DSD "); be64(audio); write(ByteArray(audio.toInt()))
            ascii("ID3 "); be64(id3.size.toLong()); write(id3)
        }
        val t = read(data).tags
        assertEquals("Título DFF", t.title)
        assertEquals("Banda", t.artist)
        assertEquals("Álbum DSD", t.album)
        assertEquals(4, t.track)
        assertEquals(2822400, t.sampleRate)
        assertEquals(2, t.channels)
        assertEquals(1, t.bitDepth)
        assertEquals(3000L, t.durationMs)
    }

    @Test fun dsfWithId3AtTheEnd() {
        val samples = 2822400L * 2   // 2 s
        val audio = (samples / 8 * 2).toInt()
        val id3 = id3Tag(id3Text("TIT2", "Uno"), id3Text("TPE1", "Dos"),
            id3Frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + image))
        val meta = 28L + 52 + 12 + audio
        val data = bytes {
            ascii("DSD "); le64(28); le64(meta + id3.size); le64(meta)
            ascii("fmt "); le64(52); le32(1); le32(0); le32(2); le32(2); le32(2822400); le32(1); le64(samples); le32(4096); le32(0)
            ascii("data"); le64(12L + audio); write(ByteArray(audio))
            write(id3)
        }
        val r = read(data, picture = true)
        assertEquals("Uno", r.tags.title)
        assertEquals("Dos", r.tags.artist)
        assertEquals(2000L, r.tags.durationMs)
        assertEquals(2822400, r.tags.sampleRate)
        assertArrayEquals(image, r.picture)
    }
}
