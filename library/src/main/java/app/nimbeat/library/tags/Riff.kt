// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

import kotlin.math.pow

/** Chunked containers: WAV (RIFF, little-endian), AIFF (big-endian) and DSF. */
internal object Riff {
    private const val MAX_INFO = 256 * 1024

    suspend fun wav(src: RangeReader, b: TagBuilder, picture: PictureRef?) {
        val info = TagBuilder()
        var byteRate = 0L
        var dataLen = 0L
        var pos = 12L
        while (pos + 8 <= src.size) {
            val h = src.get(pos, 8)
            val id = h.ascii(0, 4)
            var len = h.le32(4)
            val body = pos + 8
            if (body + len > src.size) len = src.size - body
            when (id) {
                "fmt " -> if (len >= 16) {
                    val f = src.get(body, 16)
                    val format = f.le16(0)
                    b.channels = f.le16(2)
                    b.sampleRate = f.le32(4).toInt()
                    byteRate = f.le32(8)
                    b.bitDepth = f.le16(14).let { if (format == 3 && it == 0) 32 else it }
                }
                "data" -> dataLen = len
                "LIST" -> if (len in 4..MAX_INFO) {
                    val l = src.get(body, len.toInt())
                    if (l.startsWithAscii("INFO")) infoList(l, 4, info, littleEndian = true)
                }
                "id3 ", "ID3 " -> Id3.read(src, body, b, picture)
            }
            pos = body + len + (len and 1)
        }
        b.fillFrom(info)
        if (byteRate > 0 && dataLen > 0) {
            b.durationMs = dataLen * 1000 / byteRate
            b.bitrateKbps = (byteRate * 8 / 1000).toInt()
        }
    }

    private fun infoList(l: ByteArray, start: Int, b: TagBuilder, littleEndian: Boolean) {
        var at = start
        while (at + 8 <= l.size) {
            val id = l.ascii(at, 4)
            val len = (if (littleEndian) l.le32(at + 4) else l.be32(at + 4)).toInt()
            if (len < 0 || at + 8 + len > l.size) break
            val raw = l.copyOfRange(at + 8, at + 8 + len)
            // INFO strings are often latin-1 in practice; utf-8 when they decode cleanly
            val text = String(raw, Charsets.UTF_8).takeIf { '�' !in it } ?: String(raw, Charsets.ISO_8859_1)
            when (id) {
                "INAM" -> b.field("TITLE", text)
                "IART" -> b.field("ARTIST", text)
                "IPRD" -> b.field("ALBUM", text)
                "IGNR" -> b.field("GENRE", text)
                "ICRD" -> b.field("DATE", text)
                "ITRK", "IPRT", "TRCK" -> b.field("TRACKNUMBER", text)
            }
            at += 8 + len + (len and 1)
        }
    }

    suspend fun aiff(src: RangeReader, b: TagBuilder, picture: PictureRef?) {
        val own = TagBuilder()
        var pos = 12L
        while (pos + 8 <= src.size) {
            val h = src.get(pos, 8)
            val id = h.ascii(0, 4)
            var len = h.be32(4)
            val body = pos + 8
            if (body + len > src.size) len = src.size - body
            when (id) {
                "COMM" -> if (len >= 18) {
                    val c = src.get(body, 18)
                    b.channels = c.be16(0)
                    val frames = c.be32(2)
                    b.bitDepth = c.be16(6)
                    val rate = extended80(c, 8)
                    b.sampleRate = rate.toInt()
                    if (rate > 0) b.durationMs = (frames * 1000 / rate).toLong()
                    if (b.durationMs > 0) b.bitrateKbps = (frames.toDouble() * b.channels * b.bitDepth / (b.durationMs)).toInt()
                }
                "ID3 ", "id3 " -> Id3.read(src, body, b, picture)
                "NAME" -> if (len < 4096) own.field("TITLE", String(src.get(body, len.toInt()), Charsets.ISO_8859_1))
                "AUTH" -> if (len < 4096) own.field("ARTIST", String(src.get(body, len.toInt()), Charsets.ISO_8859_1))
            }
            pos = body + len + (len and 1)
        }
        b.fillFrom(own)
    }

    /** The 80-bit IEEE extended float AIFF uses for its sample rate. */
    fun extended80(p: ByteArray, at: Int): Double {
        val exponent = ((p.u8(at) and 0x7F) shl 8) or p.u8(at + 1)
        val mantissa = p.be64(at + 2).toULong().toDouble()
        if (exponent == 0 && mantissa == 0.0) return 0.0
        return mantissa * 2.0.pow(exponent - 16383 - 63)
    }

    suspend fun dsf(src: RangeReader, b: TagBuilder, picture: PictureRef?) {
        if (src.size < 92) return
        val h = src.get(0, 92)
        if (!h.startsWithAscii("fmt ", 28)) return
        val metadata = h.le64(20)
        b.channels = h.le32(52).toInt()
        val rate = h.le32(56)
        b.sampleRate = rate.toInt()
        b.bitDepth = h.le32(60).toInt()
        val samples = h.le64(64)
        if (rate > 0) b.durationMs = samples * 1000 / rate
        if (b.durationMs > 0) b.bitrateKbps = (rate * b.channels / 1000).toInt()
        if (metadata in 92 until src.size) Id3.read(src, metadata, b, picture)
    }
}

/**
 * DSDIFF (DFF, añadido en Nimbeat): fragmentos big-endian con tamaño de 8 bytes. Frecuencia y canales en PROP,
 * título y artista en DIIN, y la etiqueta ID3 (no estándar, pero la escriben casi todos los programas) en "ID3 ".
 */
internal object Dff {
    suspend fun read(src: RangeReader, b: TagBuilder, picture: PictureRef?) {
        val own = TagBuilder()
        var dataBytes = 0L
        var pos = 16L
        while (pos + 12 <= src.size) {
            val h = src.get(pos, 12)
            val id = h.ascii(0, 4)
            var len = h.be64(4)
            val body = pos + 12
            if (len < 0 || body + len > src.size) len = src.size - body
            when (id) {
                "PROP" -> if (len in 4..65536) prop(src.get(body, len.toInt()), b)
                "DSD " -> dataBytes = len
                "DIIN" -> if (len in 12..65536) diin(src.get(body, len.toInt()), own)
                "ID3 ", "id3 " -> Id3.read(src, body, b, picture)
            }
            pos = body + len + (len and 1)
        }
        b.fillFrom(own)
        b.bitDepth = 1
        if (b.sampleRate > 0 && b.channels > 0 && dataBytes > 0) {
            b.durationMs = dataBytes * 8 * 1000 / b.channels / b.sampleRate
            b.bitrateKbps = (b.sampleRate.toLong() * b.channels / 1000).toInt()
        }
    }

    private fun prop(p: ByteArray, b: TagBuilder) {
        if (!p.startsWithAscii("SND ")) return
        var at = 4
        while (at + 12 <= p.size) {
            val id = p.ascii(at, 4)
            val len = p.be64(at + 4).toInt()
            val body = at + 12
            if (len < 0 || body + len > p.size) return
            when (id) {
                "FS  " -> if (len >= 4) b.sampleRate = p.be32(body).toInt()
                "CHNL" -> if (len >= 2) b.channels = p.be16(body)
            }
            at = body + len + (len and 1)
        }
    }

    private fun diin(p: ByteArray, b: TagBuilder) {
        var at = 0
        while (at + 12 <= p.size) {
            val id = p.ascii(at, 4)
            val len = p.be64(at + 4).toInt()
            val body = at + 12
            if (len < 0 || body + len > p.size) return
            if ((id == "DITI" || id == "DIAR") && len >= 4) {
                val n = p.be32(body).toInt().coerceIn(0, len - 4)
                val raw = p.copyOfRange(body + 4, body + 4 + n)
                val text = String(raw, Charsets.UTF_8).takeIf { '\uFFFD' !in it } ?: String(raw, Charsets.ISO_8859_1)
                b.field(if (id == "DITI") "TITLE" else "ARTIST", text)
            }
            at = body + len + (len and 1)
        }
    }
}

/** APEv2 tags at the end of Monkey's Audio, WavPack and Musepack files (and some MP3s). */
internal object Ape {
    suspend fun readFooter(src: RangeReader, b: TagBuilder) {
        // the footer is the last 32 bytes, or sits just before a 128-byte ID3v1 tag
        for (footerAt in listOf(src.size - 32, src.size - 160)) {
            if (footerAt < 0) continue
            val f = src.get(footerAt, 32)
            if (!f.startsWithAscii("APETAGEX")) continue
            val tagSize = f.le32(12)
            val count = f.le32(16)
            val itemsAt = footerAt + 32 - tagSize
            if (tagSize < 32 || tagSize > (1 shl 20) || itemsAt < 0) return
            val p = src.get(itemsAt, (tagSize - 32).toInt())
            var at = 0
            var i = 0L
            while (i < count && at + 8 < p.size) {
                val len = p.le32(at).toInt()
                val flags = p.le32(at + 4)
                var k = at + 8
                while (k < p.size && p[k].toInt() != 0) k++
                if (k >= p.size || len < 0 || k + 1 + len > p.size) return
                val key = p.ascii(at + 8, k - at - 8)
                if ((flags shr 1) and 3L == 0L) b.field(key, String(p, k + 1, len, Charsets.UTF_8).replace('\u0000', ';'))
                at = k + 1 + len
                i++
            }
            return
        }
    }
}
