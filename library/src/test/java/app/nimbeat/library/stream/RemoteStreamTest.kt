package app.nimbeat.library.stream

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.random.Random

/** Lectura por partes (2c): lo que se lee es lo que hay en la nube, el seek salta el descargador y todo termina en la caché. */
class RemoteStreamTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val data = Random(7).nextBytes(3 * 1024 * 1024 + 12345)   // 3 MB y pico: 13 bloques, el último corto
    private val starts = Collections.synchronizedList(ArrayList<Long>())
    private val file = File.createTempFile("stream", ".part").apply { deleteOnExit() }

    /** "Nube" que entrega 64 KB cada [delayMs] ms desde donde se le pida. */
    private fun fetcher(delayMs: Long = 2, failAt: Long = -1) = RangeFetcher { offset, consume ->
        starts += offset
        if (failAt in 0..offset) throw IOException("sin red")
        consume(object : java.io.InputStream() {
            var pos = offset
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= data.size) return -1
                Thread.sleep(delayMs)
                val n = minOf(len, 64 * 1024, data.size - pos.toInt())
                System.arraycopy(data, pos.toInt(), b, off, n)
                pos += n
                return n
            }
        })
    }

    @After fun tearDown() { scope.cancel(); file.delete() }

    private fun readAll(s: RemoteStream, from: Long, len: Int): ByteArray {
        val out = ByteArray(len)
        var got = 0
        while (got < len) {
            val n = s.read(from + got, len - got, out, got)
            if (n <= 0) break
            got += n
        }
        return out.copyOf(got)
    }

    @Test fun readsMatchTheRemoteFileAndItEndsComplete() {
        val done = CountDownLatch(1)
        val s = RemoteStream(data.size.toLong(), file, fetcher(), scope, onComplete = { done.countDown() })
        s.start()
        assertArrayEquals(data.copyOfRange(0, 1000), readAll(s, 0, 1000))
        assertArrayEquals(data.copyOfRange(500_000, 900_000), readAll(s, 500_000, 400_000))
        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertTrue(s.complete)
        assertArrayEquals(data, file.readBytes())
        assertEquals(1, starts.size)   // un solo pedido: de principio a fin
        s.close()
    }

    @Test fun seekFarAheadRestartsTheDownloadThereThenFillsTheRest() {
        val done = CountDownLatch(1)
        val s = RemoteStream(data.size.toLong(), file, fetcher(delayMs = 20), scope, onComplete = { done.countDown() })
        s.start()
        readAll(s, 0, 10)
        val far = data.size - 300_000L          // como un seek al final o un MP4 con el índice al final
        val t0 = System.nanoTime()
        assertArrayEquals(data.copyOfRange(far.toInt(), far.toInt() + 1000), readAll(s, far, 1000))
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("el seek esperó $ms ms", ms < 1500)   // no esperó a bajar todo lo de en medio
        assertTrue(starts.any { it >= (far / RemoteStream.CHUNK) * RemoteStream.CHUNK - 1 && it > 0 })
        assertTrue(done.await(20, TimeUnit.SECONDS))     // después vuelve y completa lo que faltaba
        assertArrayEquals(data, file.readBytes())
        s.close()
    }

    @Test fun networkFailureFailsTheReadInsteadOfHanging() {
        val s = RemoteStream(data.size.toLong(), file, fetcher(failAt = 0), scope, readTimeoutMs = 10_000)
        s.start()
        val t0 = System.nanoTime()
        try { readAll(s, 0, 100); fail() } catch (_: IOException) {}
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 9_000)   // falla tras los reintentos, antes del tope
        s.close()
    }

    /** Si la nube pidió esperar más de lo que aguanta la lectura, eso es lo que falló, no que tarde en responder (D-342). */
    @Test fun aLongWaitAskedByTheCloudIsWhatTheReadFailsWith() {
        val asked = IOException("pidió esperar")
        for (why in listOf(asked, null)) {
            val s = RemoteStream(data.size.toLong(), file, object : RangeFetcher {
                override suspend fun fetch(offset: Long, consume: (java.io.InputStream) -> Unit) = awaitCancellation()
                override fun waiting() = why
            }, scope, readTimeoutMs = 300)
            s.start()
            try { readAll(s, 0, 100); fail() } catch (e: IOException) { if (why != null) assertEquals(asked, e) else assertTrue(e.message != asked.message) }
            s.close()
        }
    }

    /**
     * Un corte de red de 4 a 6 segundos a mitad de canción (D-289). La lectura que lo encuentra se rinde a los 3 s, y la misma
     * lectura, repetida, ya trae los datos: por eso el motor la repite (kInsist en Decoder.h) y la canción sigue. El tiempo corre
     * [speed] veces más rápido, también para las esperas de [RemoteStream].
     */
    @Test fun aShortOutageFailsOneReadAndRepeatingItWorks() {
        val speed = 20
        val quick = CoroutineScope(SupervisorJob() + Hurried(speed))
        for (seconds in listOf(4.5, 5.5)) {
            val part = File.createTempFile("outage", ".part").apply { deleteOnExit() }
            val from = RemoteStream.CHUNK.toLong()   // el primer bloque llega; desde el segundo no hay red
            var backAt = 0L
            fun down(pos: Long) = pos >= from && synchronized(part) {
                if (backAt == 0L) backAt = System.nanoTime() + (seconds * 1e9 / speed).toLong()
                System.nanoTime() < backAt
            }
            val s = RemoteStream(data.size.toLong(), part, { offset, consume ->
                if (down(offset)) throw IOException("sin red")
                consume(object : java.io.InputStream() {
                    var pos = offset
                    override fun read(): Int = throw UnsupportedOperationException()
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (pos >= data.size) return -1
                        if (down(pos)) throw IOException("se fue la red")
                        val n = minOf(len, 64 * 1024, data.size - pos.toInt())
                        System.arraycopy(data, pos.toInt(), b, off, n)
                        pos += n
                        return n
                    }
                })
            }, quick)
            s.start()
            var failed = 0
            val t0 = System.nanoTime()
            val out = ByteArray(65536)
            fun insist(offset: Long): Int { while (true) try { return s.read(offset, out.size, out) } catch (e: IOException) { if (++failed > 3) throw e } }
            assertEquals(out.size, insist(0))
            assertEquals(0, failed)
            assertEquals(out.size, insist(from))
            assertArrayEquals(data.copyOfRange(from.toInt(), from.toInt() + out.size), out)
            assertTrue("con un corte de $seconds s fallaron $failed lecturas", failed in 1..2)   // el motor repite hasta 3 veces
            // Aquí 4,5 s son 0,2. Lo que se busca es que ninguna repetición espere el plazo entero (20 s) a una descarga que ya se rindió.
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue("con un corte de $seconds s la lectura tardó $ms ms", ms < 10_000)
            s.close()
            part.delete()
        }
        quick.cancel()
    }

    /**
     * La lectura que falla se repite al instante, cuando la descarga que se rindió todavía figura activa: aquí se queda así a
     * propósito, con una tarea hija que no termina. Tiene que pedir el archivo de nuevo, no esperar a quien ya no va a avisar.
     */
    @Test fun repeatingAtOnceStartsANewDownload() {
        val quick = CoroutineScope(SupervisorJob() + Hurried(1000))
        val asked = AtomicInteger()
        val s = RemoteStream(data.size.toLong(), file, { offset, consume ->
            if (asked.incrementAndGet() <= 2 * TRIES) {   // las dos primeras descargas se rinden
                CoroutineScope(currentCoroutineContext()).launch { awaitCancellation() }
                throw IOException("sin red ${asked.get()}")
            }
            fetcher(delayMs = 0).fetch(offset, consume)
        }, quick)
        val t0 = System.nanoTime()
        val out = ByteArray(1000)
        for (k in 1..2) try { s.read(0, out.size, out); fail() } catch (e: IOException) { assertEquals("sin red ${k * TRIES}", e.message) }
        assertEquals(2 * TRIES, asked.get())   // una descarga por lectura, ni una más
        assertEquals(out.size, s.read(0, out.size, out))
        assertArrayEquals(data.copyOfRange(0, out.size), out)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("tardó $ms ms", ms < 10_000)
        s.close()
        quick.cancel()
    }

    /** Dispatchers.IO, con las esperas divididas por [speed]. */
    @OptIn(InternalCoroutinesApi::class)
    private class Hurried(private val speed: Int) : CoroutineDispatcher(), Delay {
        private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }
        override fun dispatch(context: CoroutineContext, block: Runnable) = Dispatchers.IO.dispatch(context, block)
        override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
            timer.schedule({ continuation.resume(Unit) }, timeMillis / speed, TimeUnit.MILLISECONDS)
        }
    }

    private companion object { const val TRIES = 3 }   // las que hace una descarga antes de rendirse

    @Test fun closeWakesAWaitingReader() {
        val s = RemoteStream(data.size.toLong(), file, fetcher(delayMs = 500), scope)
        s.start()
        val err = arrayOfNulls<Throwable>(1)
        val t = Thread { try { readAll(s, 2_000_000, 10) } catch (e: Throwable) { err[0] = e } }
        t.start()
        Thread.sleep(200)
        s.close()
        t.join(3000)
        assertTrue(err[0] is IOException)
    }
}
