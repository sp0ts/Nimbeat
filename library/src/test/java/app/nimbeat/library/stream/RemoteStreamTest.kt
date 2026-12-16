package app.nimbeat.library.stream

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.util.concurrent.TimeUnit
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
