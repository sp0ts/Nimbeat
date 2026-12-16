// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

import java.util.Base64

/**
 * Reads tags, stream info and (on request) the front cover from the few parts of a file that hold them.
 * The format comes from the file's magic bytes, so a misnamed file still reads. Returns null for formats
 * it does not know; the caller then falls back to the path.
 */
object AudioTagReader {

    suspend fun read(source: RangeReader, wantPicture: Boolean): TagResult? {
        if (source.size < 12) return null
        val head = source.get(0, minOf(source.size, RangeReader.BLOCK).toInt())
        val b = TagBuilder()
        val picture = PictureRef()
        val known = when {
            head.startsWithAscii("ID3") -> {
                val end = Id3.read(source, 0, b, picture.takeIf { wantPicture })
                if (end + 4 <= source.size && source.get(end, 4).startsWithAscii("fLaC")) {
                    // flac with a stray id3 tag in front: its own comments win
                    val flac = TagBuilder()
                    Flac.read(source, end, flac, picture.takeIf { wantPicture })
                    flac.fillFrom(b)
                    return finish(source, flac, picture, wantPicture)
                }
                Mpeg.read(source, end, b)
                true
            }
            head.startsWithAscii("fLaC") -> { Flac.read(source, 0, b, picture.takeIf { wantPicture }); true }
            head.startsWithAscii("OggS") -> { Ogg.read(source, b); true }
            head.startsWithAscii("RIFF") && head.startsWithAscii("WAVE", 8) -> { Riff.wav(source, b, picture.takeIf { wantPicture }); true }
            head.startsWithAscii("FORM") && (head.startsWithAscii("AIFF", 8) || head.startsWithAscii("AIFC", 8)) -> {
                Riff.aiff(source, b, picture.takeIf { wantPicture }); true
            }
            head.startsWithAscii("DSD ") -> { Riff.dsf(source, b, picture.takeIf { wantPicture }); true }
            head.startsWithAscii("FRM8") && head.startsWithAscii("DSD ", 12) -> { Dff.read(source, b, picture.takeIf { wantPicture }); true }
            head.startsWithAscii("ftyp", 4) -> { Mp4.read(source, b, picture.takeIf { wantPicture }); true }
            head.startsWithAscii("MAC ") || head.startsWithAscii("wvpk") || head.startsWithAscii("MPCK") || head.startsWithAscii("MP+") -> {
                Ape.readFooter(source, b); true
            }
            Mpeg.isFrameSync(head, 0) -> { Mpeg.read(source, 0, b); true }
            else -> false
        }
        if (!known) return null
        return finish(source, b, picture, wantPicture)
    }

    private suspend fun finish(source: RangeReader, b: TagBuilder, picture: PictureRef, wantPicture: Boolean): TagResult {
        var bytes: ByteArray? = null
        if (wantPicture) {
            bytes = picture.load(source)
            if (bytes == null) bytes = b.pictureBlocks.firstNotNullOfOrNull { block ->
                runCatching { Flac.pictureData(Base64.getMimeDecoder().decode(block)) }.getOrNull()
            }
        }
        if (b.bitrateKbps == 0 && b.durationMs > 0) b.bitrateKbps = (source.size * 8 / b.durationMs).toInt()
        return TagResult(b.build(), bytes?.takeIf { it.size > 64 })
    }
}

/** Where the best picture seen so far sits in the file; front covers (type 3) beat any other. */
internal class PictureRef {
    var pos = -1L
    var len = 0
    var front = false
    /** How to get the image out of the stored span. */
    var extract: ((ByteArray) -> ByteArray?)? = null
    /** A picture already read (from an unsynchronised ID3 tag), used when no span was offered. */
    var inline: ByteArray? = null

    fun offer(pos: Long, len: Int, front: Boolean, extract: ((ByteArray) -> ByteArray?)? = null) {
        if (len <= 0 || (this.pos >= 0 && (this.front || !front))) return
        this.pos = pos; this.len = len; this.front = front; this.extract = extract
    }

    suspend fun load(source: RangeReader): ByteArray? {
        if (pos < 0) return inline
        val data =runCatching { source.direct(pos, len) }.getOrNull() ?: return null
        return extract?.invoke(data) ?: data
    }
}

internal object Vorbis {
    /** A Vorbis comment block: vendor, then KEY=value strings, all lengths little-endian. */
    fun comments(p: ByteArray, start: Int, b: TagBuilder) {
        var at = start
        if (at + 4 > p.size) return
        at += 4 + p.le32(at).toInt()
        if (at + 4 > p.size || at < 0) return
        val count = p.le32(at)
        at += 4
        var i = 0L
        while (i < count && at + 4 <= p.size) {
            val len = p.le32(at)
            at += 4
            if (len < 0 || at + len > p.size) return
            val text = String(p, at, len.toInt(), Charsets.UTF_8)
            at += len.toInt()
            val eq = text.indexOf('=')
            if (eq > 0) b.field(text.substring(0, eq), text.substring(eq + 1))
            i++
        }
    }
}

internal object Flac {
    private const val MAX_COMMENT = 512 * 1024

    suspend fun read(src: RangeReader, start: Long, b: TagBuilder, picture: PictureRef?) {
        var pos = start + 4
        var last = false
        var totalSamples = 0L
        var comments = false
        // Nimbeat: se para apenas tiene STREAMINFO, los comentarios y (si se pide) la portada frontal. Los bloques de
        // después (normalmente el relleno) no aportan nada y, tras una portada grande, costaban otra lectura en la nube.
        while (!last && pos + 4 <= src.size && !(totalSamples > 0 && comments && (picture == null || picture.front))) {
            val h = src.get(pos, 4)
            last = h.u8(0) and 0x80 != 0
            val type = h.u8(0) and 0x7F
            val len = h.be24(1)
            val body = pos + 4
            if (body + len > src.size) break
            when (type) {
                0 -> if (len >= 18) {
                    val si = src.get(body, 18)
                    b.sampleRate = (si.u8(10) shl 12) or (si.u8(11) shl 4) or (si.u8(12) shr 4)
                    b.channels = ((si.u8(12) shr 1) and 7) + 1
                    b.bitDepth = (((si.u8(12) and 1) shl 4) or (si.u8(13) shr 4)) + 1
                    totalSamples = ((si.u8(13) and 0x0F).toLong() shl 32) or si.be32(14)
                }
                4 -> if (len <= MAX_COMMENT) { Vorbis.comments(src.get(body, len), 0, b); comments = true }
                6 -> if (picture != null && len > 32) {
                    val head = src.get(body, minOf(len, 2048))
                    pictureHeader(head)?.let { (type6, dataOffset, dataLen) ->
                        if (dataOffset + dataLen <= len) picture.offer(body + dataOffset, dataLen, type6 == 3)
                    }
                }
            }
            pos = body + len
        }
        if (b.sampleRate > 0 && totalSamples > 0) {
            b.durationMs = totalSamples * 1000 / b.sampleRate
            // sin llegar al audio (corte temprano) se calcula con el archivo entero: la diferencia es mínima
            if (b.durationMs > 0) b.bitrateKbps = ((src.size - pos) * 8 / b.durationMs).toInt()
        }
    }

    /** (picture type, offset of the image inside the block, image length) of a FLAC PICTURE block. */
    fun pictureHeader(p: ByteArray): Triple<Int, Int, Int>? {
        if (p.size < 32) return null
        val type = p.be32(0).toInt()
        var at = 4
        val mimeLen = p.be32(at).toInt(); at += 4 + mimeLen
        if (mimeLen < 0 || at + 4 > p.size) return null
        val descLen = p.be32(at).toInt(); at += 4 + descLen
        if (descLen < 0 || at + 20 > p.size) return null
        at += 16 // width, height, depth, colours
        val dataLen = p.be32(at).toInt()
        return Triple(type, at + 4, dataLen)
    }

    fun pictureData(block: ByteArray): ByteArray? {
        val (_, offset, len) = pictureHeader(block) ?: return null
        return if (len > 0 && offset + len <= block.size) block.copyOfRange(offset, offset + len) else null
    }
}
