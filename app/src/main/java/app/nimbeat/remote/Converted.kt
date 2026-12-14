package app.nimbeat.remote

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

/** PCM entrelazado que entrega el motor (little-endian, 16 o 24 bit empaquetado). */
interface PcmStream : Closeable {
    /** Bytes leídos, 0 si todavía no hay, -1 al terminar. */
    fun read(buf: ByteArray, off: Int, len: Int): Int
}

/**
 * Una canción convertida por el motor (D-124), servida como WAV o L16 con un largo fijo: el que corresponde a la
 * duración. Si el motor entrega menos, se completa con silencio; si entrega más, se corta. Para adelantar, el equipo pide
 * un byte: se calcula la muestra y el motor abre la canción desde ahí.
 */
class ConvertedBody(
    val container: Formats.Container,
    val sampleRate: Int,
    val channels: Int,
    val frames: Long,
    private val openPcm: (startFrame: Long) -> PcmStream,
) : MediaServer.Body {
    val bytesPerFrame: Int = channels * container.bits / 8
    private val header: ByteArray = if (container == Formats.Container.L16) ByteArray(0) else wavHeader(sampleRate, channels, container.bits, frames * bytesPerFrame)
    override val length: Long = header.size + frames * bytesPerFrame

    override fun open(from: Long): InputStream {
        val dataFrom = (from - header.size).coerceAtLeast(0)
        val startFrame = dataFrom / bytesPerFrame
        val skip = (dataFrom % bytesPerFrame).toInt()
        return Stream(from, startFrame, skip)
    }

    private inner class Stream(private var pos: Long, private val startFrame: Long, private var skip: Int) : InputStream() {
        private var pcm: PcmStream? = null
        private var ended = false
        private val one = ByteArray(1)
        // Lo leído del motor y todavía no entregado: así un pedido de pocos bytes no parte una muestra.
        private val buf = ByteArray(BUFFER - BUFFER % bytesPerFrame)
        private var bufPos = 0
        private var bufLen = 0

        override fun read(): Int = if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= length) return -1
            if (pos < header.size) {
                val n = minOf(len.toLong(), header.size - pos).toInt()
                System.arraycopy(header, pos.toInt(), b, off, n)
                pos += n
                return n
            }
            val want = minOf(len.toLong(), length - pos).toInt()
            if (bufPos >= bufLen && !ended) fill()
            if (bufPos < bufLen) {
                val n = minOf(want, bufLen - bufPos)
                System.arraycopy(buf, bufPos, b, off, n)
                bufPos += n
                pos += n
                return n
            }
            // El motor terminó antes de lo anunciado: silencio hasta completar el largo.
            java.util.Arrays.fill(b, off, off + want, 0)
            pos += want
            return want
        }

        private fun fill() {
            val src = pcm ?: openPcm(startFrame).also { pcm = it }
            while (true) {
                val n = src.read(buf, 0, buf.size)
                if (n == 0) { Thread.sleep(2); continue }
                if (n < 0) { ended = true; bufPos = 0; bufLen = 0; return }
                if (container == Formats.Container.L16) swap16(buf, 0, n)
                val drop = minOf(skip, n)   // el pedido empezó a mitad de una muestra
                skip -= drop
                if (drop == n) continue
                bufPos = drop
                bufLen = n
                return
            }
        }

        override fun close() {
            try { pcm?.close() } catch (_: IOException) {}
        }
    }

    companion object {
        private const val BUFFER = 64 * 1024

        fun wavHeader(rate: Int, channels: Int, bits: Int, dataBytes: Long): ByteArray {
            val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val data = dataBytes.coerceAtMost(0xFFFFFFFFL - 36)
            h.put("RIFF".toByteArray()).putInt((36 + data).toInt()).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
                .putInt(rate * channels * bits / 8).putShort((channels * bits / 8).toShort()).putShort(bits.toShort())
            h.put("data".toByteArray()).putInt(data.toInt())
            return h.array()
        }

        /** L16 va en big-endian (RFC 2586); el motor entrega little-endian. */
        fun swap16(b: ByteArray, off: Int, n: Int) {
            var i = off
            while (i + 1 < off + n) {
                val t = b[i]; b[i] = b[i + 1]; b[i + 1] = t
                i += 2
            }
        }
    }
}
