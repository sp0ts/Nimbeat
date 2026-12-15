// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

import java.nio.charset.Charset

/** ID3v2.2/2.3/2.4 tags, read frame by frame so pictures are skipped unless the album needs one. */
internal object Id3 {
    private const val MAX_TEXT_FRAME = 64 * 1024

    /** Reads the tag at [at] and returns where it ends (the audio, or a FLAC stream, starts there). */
    suspend fun read(src: ByteSource, at: Long, b: TagBuilder, picture: PictureRef?): Long {
        if (at + 10 > src.size) return at
        val h = src.get(at, 10)
        if (!h.startsWithAscii("ID3")) return at
        val major = h.u8(3)
        val flags = h.u8(5)
        val size = h.synchsafe(6).toLong()
        val end = at + 10 + size + if (major == 4 && flags and 0x10 != 0) 10 else 0
        if (major !in 2..4) return end
        val tagUnsync = flags and 0x80 != 0
        var pos = at + 10
        val framesEnd = minOf(at + 10 + size, src.size)
        if (flags and 0x40 != 0 && major >= 3 && pos + 4 <= framesEnd) {
            val ext = src.get(pos, 4)
            pos += if (major == 3) 4 + ext.be32(0) else ext.synchsafe(0).toLong()
        }
        if (tagUnsync && major <= 3) {
            // v2.2/2.3 unsynchronise the whole tag: undo it once, then read frames from memory
            val raw = src.get(pos, (framesEnd - pos).coerceIn(0, 8L shl 20).toInt())
            val clean = MemoryBytes(deUnsync(raw))
            frames(clean, 0, clean.size, major, false, b, picture, pictureBase = null)
        } else {
            frames(src, pos, framesEnd, major, tagUnsync, b, picture, pictureBase = src as? RangeReader)
        }
        return end
    }

    private suspend fun frames(src: ByteSource, start: Long, end: Long, major: Int, tagUnsync: Boolean,
                               b: TagBuilder, picture: PictureRef?, pictureBase: RangeReader?) {
        val idLen = if (major == 2) 3 else 4
        val headerLen = if (major == 2) 6 else 10
        var pos = start
        var pictureInMemory: ByteArray? = null
        while (pos + headerLen <= end) {
            val fh = src.get(pos, headerLen)
            if (fh.u8(0) == 0) break // padding
            val id = fh.ascii(0, idLen)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = when (major) {
                2 -> fh.be24(3).toLong()
                3 -> fh.be32(4)
                else -> fh.synchsafe(4).toLong()
            }
            val next = pos + headerLen + size
            if (size <= 0 || next > end) break
            var dataPos = pos + headerLen
            var dataLen = size
            var skip = false
            var unsync = false
            when (major) {
                3 -> { val f = fh.u8(9); if (f and 0xC0 != 0) skip = true; if (f and 0x20 != 0) { dataPos++; dataLen-- } }
                4 -> {
                    val f = fh.u8(9)
                    if (f and 0x0C != 0) skip = true // compressed or encrypted
                    if (f and 0x40 != 0) { dataPos++; dataLen-- }
                    if (f and 0x01 != 0) { dataPos += 4; dataLen -= 4 }
                    unsync = tagUnsync || f and 0x02 != 0
                }
            }
            if (!skip && dataLen > 0) {
                when {
                    id == "APIC" || id == "PIC" -> if (picture != null) {
                        val head = src.get(dataPos, minOf(dataLen, 1024L).toInt()).let { if (unsync) deUnsync(it) else it }
                        val type = pictureType(head, id == "PIC")
                        if (type != null) {
                            val isPic = id == "PIC"
                            if (pictureBase != null && !unsync) {
                                picture.offer(dataPos, dataLen.toInt(), type == 3) { pictureImage(it, isPic) }
                            } else if (pictureInMemory == null || type == 3) {
                                // in-memory (unsynchronised) tags: keep the bytes now
                                val all = src.get(dataPos, dataLen.toInt()).let { if (unsync) deUnsync(it) else it }
                                pictureInMemory = pictureImage(all, isPic)
                            }
                        }
                    }
                    dataLen > MAX_TEXT_FRAME -> Unit
                    id == "UFID" -> {   // Nimbeat: MusicBrainz guarda aquí el id de la grabación
                        val u = src.get(dataPos, dataLen.toInt())
                        val z = u.indexOf(0.toByte())
                        if (z > 0 && u.ascii(0, z) == "http://musicbrainz.org" && z + 1 < u.size)
                            b.field("MUSICBRAINZ_TRACKID", u.ascii(z + 1, u.size - z - 1))
                    }
                    // Nimbeat (D-133): letras. USLT/ULT sin tiempos; SYLT/SLT sincronizadas (se pasan a LRC).
                    id == "USLT" || id == "ULT" -> {
                        val u = src.get(dataPos, dataLen.toInt()).let { if (unsync) deUnsync(it) else it }
                        if (u.size > 4) text(byteArrayOf(u[0]) + u.copyOfRange(4, u.size)).lastOrNull()?.let { b.field("UNSYNCEDLYRICS", it) }
                    }
                    id == "SYLT" || id == "SLT" -> {
                        val u = src.get(dataPos, dataLen.toInt()).let { if (unsync) deUnsync(it) else it }
                        sylt(u)?.let { b.field("SYNCEDLYRICS", it) }
                    }
                    id == "TXXX" || id == "TXX" -> {
                        val values = text(src.get(dataPos, dataLen.toInt()).let { if (unsync) deUnsync(it) else it })
                        if (values.size >= 2) b.field(values[0], values[1])
                    }
                    id[0] == 'T' -> {
                        val values = text(src.get(dataPos, dataLen.toInt()).let { if (unsync) deUnsync(it) else it })
                        textFrame(id, values, b)
                    }
                }
            }
            pos = next
        }
        if (picture != null && pictureInMemory != null && picture.pos < 0 && picture.inline == null) picture.inline = pictureInMemory
    }

    private fun textFrame(id: String, values: List<String>, b: TagBuilder) {
        val key = when (id) {
            "TIT2", "TT2" -> "TITLE"
            "TPE1", "TP1" -> "ARTIST"
            "TALB", "TAL" -> "ALBUM"
            "TPE2", "TP2" -> "ALBUMARTIST"
            "TCON", "TCO" -> "GENRE"
            "TYER", "TYE", "TDRC" -> "DATE"
            "TDOR", "TORY", "TOR" -> "ORIGINALDATE"
            "TRCK", "TRK" -> "TRACKNUMBER"
            "TPOS", "TPA" -> "DISCNUMBER"
            "TSRC", "TRC" -> "ISRC"
            "TLEN", "TLE" -> { values.firstOrNull()?.trim()?.toLongOrNull()?.let { if (b.durationMs == 0L) b.durationMs = it }; return }
            else -> return
        }
        values.forEach { b.field(key, it) }
    }

    /** Text frame payload: an encoding byte, then one or more strings separated by that encoding's null. */
    fun text(p: ByteArray): List<String> {
        if (p.isEmpty()) return emptyList()
        val enc = p.u8(0)
        val (charset, wide) = charsetOf(enc)
        val out = ArrayList<String>()
        var start = 1
        var i = 1
        while (i <= p.size) {
            val atEnd = i >= p.size || (if (wide) i + 1 < p.size && (i - 1) % 2 == 0 && p[i].toInt() == 0 && p[i + 1].toInt() == 0 else p[i].toInt() == 0)
            if (atEnd) {
                if (i > start) out += String(p, start, i - start, charset).trim('﻿', ' ')
                if (i >= p.size) break
                i += if (wide) 2 else 1
                start = i
            } else i += if (wide) 2 else 1
        }
        return out.filter { it.isNotBlank() }
    }

    /**
     * Nimbeat (D-133): un SYLT (codificación, idioma, formato de tiempo, tipo, descripción y pares texto + tiempo) como LRC.
     * Solo con tiempos en milisegundos (formato 2); en cuadros MPEG (1) no se puede convertir sin el audio.
     */
    fun sylt(p: ByteArray): String? {
        if (p.size < 7 || p.u8(4) != 2) return null
        val (charset, wide) = charsetOf(p.u8(0))
        val step = if (wide) 2 else 1
        fun end(from: Int): Int {
            var i = from
            while (i + step - 1 < p.size) {
                if (p[i].toInt() == 0 && (!wide || p[i + 1].toInt() == 0)) return i
                i += step
            }
            return p.size
        }
        var at = end(6) + step   // salta la descripción
        val out = StringBuilder()
        while (at < p.size) {
            val stop = end(at)
            if (stop + step + 4 > p.size) break
            val line = String(p, at, stop - at, charset).trim('\uFEFF', '\n', '\r', ' ')
            val ms = p.be32(stop + step)
            out.append('[').append(String.format(java.util.Locale.ROOT, "%02d:%02d.%02d", ms / 60000, ms / 1000 % 60, ms % 1000 / 10)).append(']').append(line).append('\n')
            at = stop + step + 4
        }
        return out.toString().trimEnd().ifEmpty { null }
    }

    private fun charsetOf(enc: Int): Pair<Charset, Boolean> = when (enc) {
        1 -> Charsets.UTF_16 to true
        2 -> Charsets.UTF_16BE to true
        3 -> Charsets.UTF_8 to false
        else -> Charsets.ISO_8859_1 to false
    }

    /** The picture type byte of an APIC/PIC frame, or null when the header is unreadable. */
    private fun pictureType(p: ByteArray, v22: Boolean): Int? {
        if (p.size < 4) return null
        if (v22) return p.u8(4).takeIf { p.size > 4 }
        var at = 1
        while (at < p.size && p[at].toInt() != 0) at++
        return if (at + 1 < p.size) p.u8(at + 1) else null
    }

    /** The image bytes of a whole APIC/PIC frame payload. */
    fun pictureImage(p: ByteArray, v22: Boolean): ByteArray? {
        if (p.size < 6) return null
        val (_, wide) = charsetOf(p.u8(0))
        var at = if (v22) 5 else {
            var m = 1
            while (m < p.size && p[m].toInt() != 0) m++
            m + 2 // mime terminator, picture type
        }
        // description, terminated by the encoding's null
        if (wide) {
            while (at + 1 < p.size && !(p[at].toInt() == 0 && p[at + 1].toInt() == 0)) at += 2
            at += 2
        } else {
            while (at < p.size && p[at].toInt() != 0) at++
            at += 1
        }
        return if (at < p.size) p.copyOfRange(at, p.size) else null
    }

    /** Undo ID3 unsynchronisation: every 0xFF 0x00 becomes 0xFF. */
    fun deUnsync(p: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(p.size)
        var i = 0
        while (i < p.size) {
            out.write(p[i].toInt())
            if (p.u8(i) == 0xFF && i + 1 < p.size && p[i + 1].toInt() == 0) i += 2 else i++
        }
        return out.toByteArray()
    }

    /** The 128-byte ID3v1 tag at the end of older MP3s. */
    suspend fun readV1(src: ByteSource, b: TagBuilder) {
        if (src.size < 128) return
        val t = src.get(src.size - 128, 128)
        if (!t.startsWithAscii("TAG")) return
        fun str(at: Int, n: Int) = String(t, at, n, Charsets.ISO_8859_1).substringBefore('\u0000').trim()
        b.field("TITLE", str(3, 30))
        b.field("ARTIST", str(33, 30))
        b.field("ALBUM", str(63, 30))
        b.field("DATE", str(93, 4))
        if (t[125].toInt() == 0 && t.u8(126) != 0) b.field("TRACKNUMBER", t.u8(126).toString())
        TagBuilder.ID3V1_GENRES.getOrNull(t.u8(127))?.let { b.field("GENRE", it) }
    }
}

/** MPEG audio (MP3) stream info: Xing/Info or VBRI headers for VBR, the frame bitrate otherwise. */
internal object Mpeg {
    private val BITRATES = arrayOf(
        intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448), // v1 L1
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384),    // v1 L2
        intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320),     // v1 L3
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256),    // v2 L1
        intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160),         // v2 L2/L3
    )
    private val RATES = arrayOf(intArrayOf(44100, 48000, 32000), intArrayOf(22050, 24000, 16000), intArrayOf(11025, 12000, 8000))

    fun isFrameSync(p: ByteArray, i: Int): Boolean {
        if (i + 4 > p.size || p.u8(i) != 0xFF || p.u8(i + 1) and 0xE0 != 0xE0) return false
        val version = (p.u8(i + 1) shr 3) and 3
        val layer = (p.u8(i + 1) shr 1) and 3
        val bitrate = p.u8(i + 2) shr 4
        val rate = (p.u8(i + 2) shr 2) and 3
        return version != 1 && layer != 0 && bitrate != 0 && bitrate != 15 && rate != 3
    }

    suspend fun read(src: RangeReader, audioStart: Long, b: TagBuilder) {
        if (!b.hasText) Id3.readV1(src, b)
        if (audioStart >= src.size) return
        val window = src.get(audioStart, minOf(src.size - audioStart, 16L * 1024).toInt())
        var i = 0
        while (i < window.size - 4 && !isFrameSync(window, i)) i++
        if (!isFrameSync(window, i)) return
        val frameStart = audioStart + i
        val versionBits = (window.u8(i + 1) shr 3) and 3 // 0 = 2.5, 2 = 2, 3 = 1
        val layerBits = (window.u8(i + 1) shr 1) and 3   // 1 = III, 2 = II, 3 = I
        val v1 = versionBits == 3
        val layer = 4 - layerBits
        val kbps = BITRATES[if (v1) layer - 1 else if (layer == 1) 3 else 4][window.u8(i + 2) shr 4]
        val rate = RATES[when (versionBits) { 3 -> 0; 2 -> 1; else -> 2 }][(window.u8(i + 2) shr 2) and 3]
        val mono = (window.u8(i + 3) shr 6) == 3
        val samplesPerFrame = when (layer) { 1 -> 384; 2 -> 1152; else -> if (v1) 1152 else 576 }
        b.sampleRate = rate
        b.channels = if (mono) 1 else 2
        val sideInfo = if (v1) (if (mono) 17 else 32) else (if (mono) 9 else 17)
        val frame = src.get(frameStart, minOf(src.size - frameStart, 200L).toInt())
        val xing = 4 + sideInfo
        var frames = 0L
        var bytes = 0L
        if (frame.size >= xing + 16 && (frame.startsWithAscii("Xing", xing) || frame.startsWithAscii("Info", xing))) {
            val flags = frame.be32(xing + 4)
            var at = xing + 8
            if (flags and 1L != 0L) { frames = frame.be32(at); at += 4 }
            if (flags and 2L != 0L) bytes = frame.be32(at)
        } else if (frame.size >= 36 + 18 && frame.startsWithAscii("VBRI", 36)) {
            bytes = frame.be32(36 + 10)
            frames = frame.be32(36 + 14)
        }
        val audioBytes = if (bytes > 0) bytes else src.size - frameStart
        if (frames > 0 && rate > 0) {
            b.durationMs = frames * samplesPerFrame * 1000 / rate
            if (b.durationMs > 0) b.bitrateKbps = (audioBytes * 8 / b.durationMs).toInt()
        } else if (kbps > 0) {
            // constant bitrate: a TLEN frame is trusted over the estimate
            if (b.durationMs == 0L) b.durationMs = audioBytes * 8 / kbps
            b.bitrateKbps = kbps
        }
    }
}
