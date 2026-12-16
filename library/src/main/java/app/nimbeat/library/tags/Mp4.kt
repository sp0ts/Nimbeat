// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

/**
 * MP4/M4A (AAC, ALAC): walks the atom tree for mvhd (duration), stsd (format, rate, depth) and the
 * iTunes ilst tags. The moov atom may sit after mdat; mdat is skipped by its size, never read.
 */
internal object Mp4 {
    private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "udta", "ilst")
    private const val MAX_ITEM = 256 * 1024

    private class State(val b: TagBuilder, val picture: PictureRef?) {
        var timescale = 0L
        var duration = 0L
        var sawAudioEntry = false
    }

    suspend fun read(src: RangeReader, b: TagBuilder, picture: PictureRef?) {
        val st = State(b, picture)
        walk(src, 0, src.size, st, depth = 0)
        if (st.timescale > 0 && st.duration > 0) b.durationMs = st.duration * 1000 / st.timescale
    }

    private suspend fun walk(src: RangeReader, start: Long, end: Long, st: State, depth: Int, parent: String = "") {
        if (depth > 12) return
        var pos = start
        while (pos + 8 <= end) {
            val h = src.get(pos, 8)
            var size = h.be32(0)
            val type = h.ascii(4, 4)
            var header = 8L
            if (size == 1L) {
                if (pos + 16 > end) return
                size = src.get(pos + 8, 8).be64(0)
                header = 16
            } else if (size == 0L) size = end - pos
            if (size < header || pos + size > end) return
            val body = pos + header
            val bodyLen = size - header
            when {
                type == "mdat" || type == "free" || type == "skip" -> Unit
                type in CONTAINERS -> if (parent == "ilst") item(src, type, body, bodyLen, st) else walk(src, body, body + bodyLen, st, depth + 1, type)
                parent == "ilst" -> item(src, type, body, bodyLen, st)
                type == "meta" -> {
                    // iso meta is a full box (4 bytes of version/flags); quicktime meta is not
                    val peek = src.get(body, minOf(bodyLen, 12L).toInt())
                    val skip = if (peek.size >= 12 && peek.startsWithAscii("hdlr", 8)) 4 else 0
                    walk(src, body + skip, body + bodyLen, st, depth + 1, "meta")
                }
                type == "mvhd" -> {
                    val m = src.get(body, minOf(bodyLen, 32L).toInt())
                    if (m.isNotEmpty() && m.u8(0) == 1 && m.size >= 32) { st.timescale = m.be32(20); st.duration = m.be64(24) }
                    else if (m.size >= 20) { st.timescale = m.be32(12); st.duration = m.be32(16) }
                }
                type == "stsd" && !st.sawAudioEntry -> sampleEntry(src.get(body, minOf(bodyLen, 160L).toInt()), st)
            }
            pos += size
        }
    }

    private fun sampleEntry(s: ByteArray, st: State) {
        // version/flags 4, entry count 4, then the first sample entry
        if (s.size < 8 + 36) return
        val e = 8
        val format = s.ascii(e + 4, 4)
        if (format !in setOf("mp4a", "alac", "fLaC", "Opus", "ac-3", "ec-3", ".mp3")) return
        st.sawAudioEntry = true
        st.b.channels = s.be16(e + 24)
        val sampleSize = s.be16(e + 26)
        st.b.sampleRate = s.be16(e + 32)
        if (format == "alac") {
            // the inner alac atom carries the real depth and rate: find it after the entry header
            var i = e + 36
            while (i + 4 <= s.size && !s.startsWithAscii("alac", i)) i++
            val cfg = i + 4 + 4 // atom type, version/flags
            if (cfg + 24 <= s.size) {
                st.b.bitDepth = s.u8(cfg + 5)
                st.b.sampleRate = s.be32(cfg + 20).toInt().takeIf { it > 0 } ?: st.b.sampleRate
            } else st.b.bitDepth = sampleSize
        } else if (format == "fLaC") st.b.bitDepth = sampleSize
    }

    private suspend fun item(src: RangeReader, type: String, body: Long, len: Long, st: State) {
        if (type == "covr") {
            if (st.picture == null) return
            // the image is the payload of the first data atom: offer its span, read only if this album needs it
            val d = src.get(body, minOf(len, 16L).toInt())
            if (d.size >= 16 && d.startsWithAscii("data", 4)) {
                val dataSize = d.be32(0)
                st.picture.offer(body + 16, (dataSize - 16).toInt(), front = true)
            }
            return
        }
        if (len > MAX_ITEM) return
        val p = src.get(body, len.toInt())
        var name = ""
        var at = 0
        while (at + 8 <= p.size) {
            val size = p.be32(at).toInt()
            if (size < 8 || at + size > p.size) break
            val atom = p.ascii(at + 4, 4)
            if (atom == "name" && size > 12) name = String(p, at + 12, size - 12, Charsets.UTF_8)
            if (atom == "data" && size >= 16) value(type, name, p, at + 16, size - 16, p.be32(at + 8).toInt() and 0xFFFFFF, st.b)
            at += size
        }
    }

    private fun value(type: String, freeformName: String, p: ByteArray, at: Int, len: Int, kind: Int, b: TagBuilder) {
        fun text() = String(p, at, len, Charsets.UTF_8)
        when (type) {
            "©nam" -> b.field("TITLE", text())
            "©ART" -> b.field("ARTIST", text())
            "©alb" -> b.field("ALBUM", text())
            "aART" -> b.field("ALBUMARTIST", text())
            "©gen" -> b.field("GENRE", text())
            "gnre" -> if (len >= 2) TagBuilder.ID3V1_GENRES.getOrNull(p.be16(at) - 1)?.let { b.field("GENRE", it) }
            "©day" -> b.field("DATE", text())
            "©lyr" -> b.field("LYRICS", text())   // Nimbeat (D-133)
            "trkn" -> if (len >= 4) p.be16(at + 2).takeIf { it > 0 }?.let { b.field("TRACKNUMBER", it.toString()) }
            "disk" -> if (len >= 4) p.be16(at + 2).takeIf { it > 0 }?.let { b.field("DISCNUMBER", it.toString()) }
            "----" -> if (kind == 1 && freeformName.isNotBlank()) b.field(freeformName, text())
        }
    }
}

/** Ogg Vorbis and Opus: the first two packets hold the stream setup and the comments; the last page's granule gives the length. */
internal object Ogg {
    private const val MAX_PACKET = 3 shl 20

    suspend fun read(src: RangeReader, b: TagBuilder) {
        val packets = ArrayList<ByteArray>(2)
        val current = java.io.ByteArrayOutputStream()
        var pos = 0L
        var serial = -1L
        pages@ while (packets.size < 2 && pos + 27 <= src.size) {
            val h = src.get(pos, 27)
            if (!h.startsWithAscii("OggS")) break
            val pageSerial = h.le32(14)
            if (serial < 0) serial = pageSerial
            val segments = h.u8(26)
            val table = src.get(pos + 27, segments)
            val payloadLen = table.sumOf { it.toInt() and 0xFF }
            val payloadStart = pos + 27 + segments
            if (payloadStart + payloadLen > src.size) break
            if (pageSerial == serial) {
                val payload = src.get(payloadStart, payloadLen)
                var at = 0
                for (lace in table) {
                    val n = lace.toInt() and 0xFF
                    current.write(payload, at, n)
                    at += n
                    if (current.size() > MAX_PACKET) break@pages
                    if (n < 255) {
                        packets += current.toByteArray()
                        current.reset()
                        if (packets.size == 2) break
                    }
                }
            }
            pos = payloadStart + payloadLen
        }
        val ident = packets.getOrNull(0) ?: return
        var preSkip = 0L
        val rate: Int
        when {
            ident.size >= 30 && ident.u8(0) == 1 && ident.startsWithAscii("vorbis", 1) -> {
                b.channels = ident.u8(11)
                rate = ident.le32(12).toInt()
                b.sampleRate = rate
                packets.getOrNull(1)?.takeIf { it.size > 7 && it.u8(0) == 3 && it.startsWithAscii("vorbis", 1) }?.let { Vorbis.comments(it, 7, b) }
            }
            ident.size >= 19 && ident.startsWithAscii("OpusHead") -> {
                b.channels = ident.u8(9)
                preSkip = ident.le16(10).toLong()
                rate = 48000
                b.sampleRate = ident.le32(12).toInt().takeIf { it > 0 } ?: 48000
                packets.getOrNull(1)?.takeIf { it.startsWithAscii("OpusTags") }?.let { Vorbis.comments(it, 8, b) }
            }
            else -> return
        }
        // the last page of this stream carries the total sample count in its granule position
        val tailLen = minOf(src.size, 64L * 1024).toInt()
        val tail = src.get(src.size - tailLen, tailLen)
        var i = tail.size - 27
        while (i >= 0) {
            if (tail.startsWithAscii("OggS", i) && tail.le32(i + 14) == serial) {
                val granule = tail.le64(i + 6)
                if (granule > preSkip && rate > 0) b.durationMs = (granule - preSkip) * 1000 / rate
                break
            }
            i--
        }
    }
}
