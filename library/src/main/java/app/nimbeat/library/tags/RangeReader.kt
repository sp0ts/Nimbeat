// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0. Ver D-91 y el README.
package app.nimbeat.library.tags

import java.io.EOFException
import java.io.IOException

/** Random access to some bytes of a file; [RangeReader] for a remote file, [MemoryBytes] for a buffer already read. */
interface ByteSource {
    val size: Long
    suspend fun get(pos: Long, len: Int): ByteArray
}

class TagReadLimitException(message: String) : IOException(message)

/**
 * Reads a remote file in 32 KB blocks fetched on demand and kept for the file's lifetime, so parsers can
 * walk headers and skip large chunks (audio, pictures) without downloading them.
 */
class RangeReader(
    override val size: Long,
    private val maxBytes: Long = 4L shl 20,
    private val fetch: suspend (offset: Long, length: Int) -> ByteArray,
) : ByteSource {
    private val blocks = HashMap<Long, ByteArray>()
    var fetched = 0L
        private set

    override suspend fun get(pos: Long, len: Int): ByteArray {
        if (len < 0 || pos < 0 || pos + len > size) throw EOFException("range $pos+$len outside $size")
        if (len == 0) return ByteArray(0)
        val first = pos / BLOCK
        val last = (pos + len - 1) / BLOCK
        var b = first
        while (b <= last) {
            if (blocks.containsKey(b)) { b++; continue }
            var e = b
            while (e + 1 <= last && !blocks.containsKey(e + 1)) e++
            val start = b * BLOCK
            val end = minOf(size, (e + 1) * BLOCK)
            val n = (end - start).toInt()
            if (fetched + n > maxBytes) throw TagReadLimitException("tag read over ${maxBytes / 1024} KB")
            val data = fetch(start, n)
            if (data.size < n) throw EOFException("short read at $start")
            fetched += n
            var block = b
            var off = 0
            while (off < n) {
                val take = minOf(BLOCK.toInt(), n - off)
                blocks[block++] = data.copyOfRange(off, off + take)
                off += take
            }
            b = e + 1
        }
        val out = ByteArray(len)
        var written = 0
        var at = pos
        while (written < len) {
            val block = blocks.getValue(at / BLOCK)
            val inBlock = (at % BLOCK).toInt()
            val take = minOf(block.size - inBlock, len - written)
            System.arraycopy(block, inBlock, out, written, take)
            written += take
            at += take
        }
        return out
    }

    /** A large span read once and not cached (a picture), with its own cap. */
    suspend fun direct(pos: Long, len: Int, cap: Int = 12 shl 20): ByteArray {
        if (len <= 0 || len > cap || pos < 0 || pos + len > size) throw TagReadLimitException("picture of $len bytes")
        val data = fetch(pos, len)
        if (data.size < len) throw EOFException("short picture read")
        return data
    }

    // small blocks keep a first scan of a few thousand files to about 32 KB each; headers past it cost one more request
    companion object { const val BLOCK = 32L * 1024 }
}

class MemoryBytes(private val data: ByteArray) : ByteSource {
    override val size: Long get() = data.size.toLong()
    override suspend fun get(pos: Long, len: Int): ByteArray {
        if (len < 0 || pos < 0 || pos + len > data.size) throw EOFException("range $pos+$len outside ${data.size}")
        return data.copyOfRange(pos.toInt(), pos.toInt() + len)
    }
}

internal fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF
internal fun ByteArray.be16(i: Int): Int = (u8(i) shl 8) or u8(i + 1)
internal fun ByteArray.be24(i: Int): Int = (u8(i) shl 16) or (u8(i + 1) shl 8) or u8(i + 2)
internal fun ByteArray.be32(i: Int): Long = (u8(i).toLong() shl 24) or (u8(i + 1).toLong() shl 16) or (u8(i + 2).toLong() shl 8) or u8(i + 3).toLong()
internal fun ByteArray.be64(i: Int): Long = (be32(i) shl 32) or be32(i + 4)
internal fun ByteArray.le16(i: Int): Int = u8(i) or (u8(i + 1) shl 8)
internal fun ByteArray.le32(i: Int): Long = u8(i).toLong() or (u8(i + 1).toLong() shl 8) or (u8(i + 2).toLong() shl 16) or (u8(i + 3).toLong() shl 24)
internal fun ByteArray.le64(i: Int): Long = le32(i) or (le32(i + 4) shl 32)
internal fun ByteArray.synchsafe(i: Int): Int = (u8(i) and 0x7F shl 21) or (u8(i + 1) and 0x7F shl 14) or (u8(i + 2) and 0x7F shl 7) or (u8(i + 3) and 0x7F)
internal fun ByteArray.ascii(i: Int, n: Int): String = String(this, i, n, Charsets.ISO_8859_1)
internal fun ByteArray.startsWithAscii(text: String, at: Int = 0): Boolean =
    size >= at + text.length && text.indices.all { this[at + it].toInt() and 0xFF == text[it].code }
