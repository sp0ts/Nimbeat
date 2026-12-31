package app.nimbeat.library.stream

import app.nimbeat.library.tr

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.BitSet
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Trae un archivo remoto desde [offset] hasta el final; [consume] lee el cuerpo y puede cortar cuando quiera. */
fun interface RangeFetcher {
    suspend fun fetch(offset: Long, consume: (InputStream) -> Unit)

    /** Por qué no llega nada ahora, si se sabe: la nube pidió esperar. Es lo que se dice cuando una lectura no aguanta más. */
    fun waiting(): IOException? = null
}

/**
 * Un archivo de la nube que se lee por partes (D-47, fase 2c). Se guarda en un archivo de caché del mismo tamaño,
 * en bloques de 256 KB. Un descargador lo baja en orden desde donde se esté leyendo y sigue hasta el final (así la
 * canción queda entera en la caché y un seek hacia atrás no vuelve a la red). Si se lee lejos de donde va el
 * descargador (un seek), este vuelve a empezar desde ahí. Las lecturas esperan a que su bloque llegue.
 */
class RemoteStream(
    val size: Long,
    private val file: File,
    private val fetcher: RangeFetcher,
    private val scope: CoroutineScope,
    private val onComplete: (RemoteStream) -> Unit = {},
    private val readTimeoutMs: Long = 20_000,
) {
    private val chunks = ((size + CHUNK - 1) / CHUNK).toInt()
    private val have = BitSet(chunks)
    private val raf = RandomAccessFile(file, "rw").apply { setLength(size) }
    private val channel = raf.channel
    private val lock = ReentrantLock()
    private val arrived = lock.newCondition()
    private var job: Job? = null
    private var generation = 0
    private var cursor = 0                  // bloque que el descargador está bajando
    private var failure: IOException? = null
    private var closed = false

    /** Bytes ya en la caché (para mostrar o medir). */
    val downloaded: Long get() = lock.withLock { minOf(size, have.cardinality().toLong() * CHUNK) }
    val complete: Boolean get() = lock.withLock { have.cardinality() == chunks }

    fun start() = lock.withLock { if (chunks > 0) restart(0) else Unit }

    /** Lee hasta [len] bytes desde [offset] en [out]; espera lo que falte. Devuelve los bytes leídos (0 al final). */
    fun read(offset: Long, len: Int, out: ByteArray, outOffset: Int = 0): Int {
        if (offset >= size || len <= 0) return 0
        val end = minOf(size, offset + len)
        for (c in (offset / CHUNK).toInt()..((end - 1) / CHUNK).toInt()) ensure(c)
        val buf = ByteBuffer.wrap(out, outOffset, (end - offset).toInt())
        var at = offset
        while (buf.hasRemaining()) {
            val n = channel.read(buf, at)
            if (n < 0) break
            at += n
        }
        return (at - offset).toInt()
    }

    /** Espera el bloque [c]; si el descargador está lejos (un seek), lo manda ahí. */
    private fun ensure(c: Int) = lock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(readTimeoutMs)
        while (!have[c]) {
            if (closed) throw IOException("stream cerrado")
            // Con [failure] puesta la descarga actual ya se rindió, aunque todavía figure activa un instante: nadie
            // volvería a avisar, y quien repite la lectura enseguida esperaría el plazo entero.
            val running = job?.isActive == true && failure == null
            if (!running || c < cursor || c > cursor + AHEAD) {
                failure = null
                restart(c)
            }
            if (left <= 0) throw failure ?: fetcher.waiting() ?: IOException(tr("la nube no respondió a tiempo", "the cloud didn't answer in time"))
            left = arrived.awaitNanos(left)
            // La descarga deja [failure] solo cuando se rinde en la generación actual, y avisa
            // antes de terminar: si aquí aún se ve activa, esperar de nuevo nos dejaba colgados
            // hasta [readTimeoutMs], porque ya nadie vuelve a avisar.
            failure?.let { throw it }
        }
    }

    // con el candado tomado
    private fun restart(from: Int) {
        val my = ++generation
        cursor = from
        job?.cancel()
        job = scope.launch { download(my, from) }
    }

    private suspend fun download(my: Int, from: Int) {
        var next = from
        var errors = 0
        while (true) {
            val start = lock.withLock {
                if (my != generation || closed) return
                nextMissing(next).also { if (it != null) cursor = it }
            } ?: break
            try {
                fetcher.fetch(start.toLong() * CHUNK) { input -> next = pump(my, start, input) }
                errors = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (++errors >= 3) {
                    lock.withLock { if (my == generation) { failure = e; arrived.signalAll() } }
                    return
                }
                delay(500L shl errors)
                next = start
            }
        }
        val done = lock.withLock { !closed && my == generation && have.cardinality() == chunks }
        if (done) onComplete(this)
    }

    /** Escribe en orden desde el bloque [start]; para al llegar a un bloque que ya está. Devuelve dónde seguir. */
    private fun pump(my: Int, start: Int, input: InputStream): Int {
        val buf = ByteArray(64 * 1024)
        var chunk = start
        var pos = start.toLong() * CHUNK
        var chunkEnd = minOf(size, pos + CHUNK)
        while (pos < size) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), chunkEnd - pos).toInt())
            if (n < 0) throw IOException(tr("la nube cortó el archivo en $pos de $size", "the cloud cut the file at $pos of $size"))
            if (lock.withLock { my != generation || closed }) return chunk
            val bb = ByteBuffer.wrap(buf, 0, n)
            var at = pos
            while (bb.hasRemaining()) at += channel.write(bb, at)
            pos += n
            if (pos == chunkEnd) {
                val stop = lock.withLock {
                    have.set(chunk)
                    arrived.signalAll()
                    chunk++
                    cursor = chunk
                    my != generation || closed || (chunk < chunks && have[chunk])
                }
                if (stop) return chunk
                chunkEnd = minOf(size, pos + CHUNK)
            }
        }
        return chunk
    }

    private fun nextMissing(from: Int): Int? {
        val a = have.nextClearBit(from.coerceIn(0, chunks))
        if (a < chunks) return a
        val b = have.nextClearBit(0)
        return if (b < chunks) b else null
    }

    /** Corta la descarga y suelta el archivo (no lo borra: eso lo decide la caché). */
    fun close() {
        lock.withLock {
            closed = true
            generation++
            job?.cancel()
            arrived.signalAll()
        }
        runCatching { channel.close() }
        runCatching { raf.close() }
    }

    companion object {
        const val CHUNK = 256 * 1024
        /** Un bloque hasta 1 MB por delante del descargador se espera; más lejos, se salta hasta él. */
        private const val AHEAD = 4
    }
}
