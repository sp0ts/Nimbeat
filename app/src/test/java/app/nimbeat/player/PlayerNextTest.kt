package app.nimbeat.player

import android.net.ConnectivityManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.R
import app.nimbeat.library.dropbox.DropboxApiException
import app.nimbeat.library.server.ServerException
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** D-342 y D-344: la canción que sigue cuando no abre, cuando se elige otra y cuando es la misma. */
class PlayerNextTest : PlayerRig() {
    private val files = songs(8).map { it.uri }
    /** Canciones de la nube: su fallo, o null si llega. */
    private val cloud = (1..8).map { Player.Track(Uri.parse("nube://1/$it"), "Nube $it", "") }
    @Volatile private var fault: (Int) -> Exception? = { null }
    private val fetched = java.util.Collections.synchronizedList(mutableListOf<Int>())

    @Before fun dac() {
        plugDac()
        profile(VolumeMode.AUTO, bar(-30.0))
    }

    private fun stream(count: Int = 3, start: Int = 0) {
        player = Player(context)
        player.openRemote = { u ->
            val i = u.lastPathSegment!!.toInt() - 1
            fetched += i
            fault(i)?.let { throw it }
            ParcelFileDescriptor.open(java.io.File(files[i].path!!), ParcelFileDescriptor.MODE_READ_ONLY)
        }
        player.setQueue(cloud.take(count), start)
        until("música") { Bench.sounding && player.playing && !player.busy }
    }
    private fun offline(on: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (on) shadowOf(cm).setDefaultNetworkActive(false).also { shadowOf(cm).setActiveNetworkInfo(null) }
        else shadowOf(cm).setActiveNetworkInfo(shadowOf(cm).run { org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_WIFI, 0, true, true) })
    }
    private val nextAsks get() = fetched.count { it == 1 }

    // ------------------------------------------------------------ reintentar

    @Test fun aPassingFailureDoesNotEndTheQueue() {
        fault = { if (it == 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        live(60_000)
        val asks = nextAsks
        assertTrue("pocas veces en un minuto: $asks", asks in 3..5)
        fault = { null }
        until("entregada") { Bench.next == 1 }
        val opened = Bench.calls.count { it == "usbStart" }
        Bench.finishTrack()
        until("la segunda") { player.index == 1 }
        assertEquals("sin pausa entre las dos", opened, Bench.calls.count { it == "usbStart" })
        assertNull(player.message)
        assertTrue(player.log.any { "Siguiente pista" in it && "sin red" in it })
    }

    /** Sin red, llegar al archivo tarda mucho: mientras tanto los botones responden. */
    @Test fun retryingDoesNotHoldTheButtons() {
        fault = { if (it == 1) IOException("sin red") else null }
        stream(4)
        until("el primer fallo") { nextAsks == 1 }
        val hang = CountDownLatch(1)
        fault = { if (it == 1) { hang.await(60, TimeUnit.SECONDS); IOException("sin red") } else null }
        until("reintentando") { nextAsks == 2 }
        player.playIndex(2)
        until("la elegida") { player.index == 2 && Bench.track == 2 }
        until("y su siguiente") { Bench.next == 3 }
        hang.countDown()
    }

    /** La espera larga de una que falló muchas veces no la paga la que la reemplaza. */
    @Test fun aNewNextStartsItsOwnWait() {
        fault = { if (it >= 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        live(200_000)
        player.removeFromQueue(cloud[1])
        until("la nueva") { fetched.count { it == 2 } == 1 }
        live(NextTry.FIRST_MS + 2_000)
        assertEquals(2, fetched.count { it == 2 })
    }

    @Test fun inPauseNothingIsRetried() {
        fault = { if (it == 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        player.pause()
        settle()
        val asks = nextAsks
        live(120_000)
        assertEquals(asks, nextAsks)
    }

    @Test fun aServerThatAsksToWaitIsNotAskedAgain() {
        fault = { if (it == 1) ServerException("HTTP 429", 429, 600_000) else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        live(90_000)
        assertEquals(1, nextAsks)
        Bench.finishTrack()
        until("en pausa ahí") { player.suspended && !player.busy }
        assertEquals("ni al final", 1, nextAsks)
        assertEquals(1, player.index)
        assertEquals(text(R.string.pl_next_busy, "Nube 2"), player.message)
    }

    // ------------------------------------------------------------ el final de la canción

    @Test fun atTheEndThereIsALastTry() {
        fault = { if (it == 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        fault = { null }
        Bench.finishTrack()   // termina antes del reintento
        until("la segunda") { player.index == 1 && Bench.sounding && !player.busy }
        assertFalse(player.ended)
        assertNull(player.message)
    }

    @Test fun offlineItWaitsInThatSong() {
        offline(true)
        fault = { if (it == 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        Bench.finishTrack()
        until("en pausa ahí") { player.suspended && !player.busy }
        drained()
        assertEquals(1, player.index)
        assertFalse(player.ended || player.isActive() || Bench.focus)
        assertEquals(text(R.string.pl_next_offline, "Nube 2"), player.message)
        assertFalse("no probó la tercera", 2 in fetched)
        // Al volver la red, Reproducir sigue con esa.
        offline(false)
        fault = { null }
        player.play()
        until("la segunda") { Bench.sounding && player.index == 1 }
    }

    /** Con red, una sola que no responde se salta; dos seguidas ya es la red. */
    @Test fun withNetworkOneSongIsSkippedAndTwoAreNot() {
        offline(false)
        fault = { if (it == 1) IOException("sin respuesta") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        Bench.finishTrack()
        until("la tercera") { player.index == 2 && Bench.sounding }
        assertEquals(text(R.string.pl_skipped_one, "Nube 2"), player.message)
        closePlayer()
        Bench.reset(); focusAnswer(true); plugDac(); fetched.clear()
        fault = { if (it >= 1) IOException("sin respuesta") else null }
        stream(8)
        until("el primer fallo") { nextAsks == 1 }
        Bench.finishTrack()
        until("en pausa ahí") { player.suspended && !player.busy }
        assertEquals("en la primera que falló", 1, player.index)
        assertFalse("no recorre la cola", 3 in fetched)
    }

    @Test fun aBrokenSongIsSkippedAndSaid() {
        for (why in listOf<Pair<(Int) -> Exception?, (Int) -> String?>>(
            { i: Int -> if (i == 1) DropboxApiException(409, "path/not_found/") else null } to { null },
            { _: Int -> null } to { i -> if (i == 1) """{"error":"Formato no reconocido"}""" else null },
        )) {
            Bench.reset(); focusAnswer(true); plugDac(); fetched.clear()
            fault = why.first
            Bench.broken = why.second
            stream()
            until("el primer fallo") { player.log.any { "Siguiente pista" in it } }
            Bench.finishTrack()
            until("la tercera") { player.index == 2 && Bench.sounding && !player.busy }
            assertEquals(text(R.string.pl_skipped_one, "Nube 2"), player.message)
            closePlayer()
        }
    }

    @Test fun manyBrokenSongsStopTheSearch() {
        Bench.broken = { i -> if (i >= 1) """{"error":"Formato no reconocido"}""" else null }
        stream(8)
        until("el primer fallo") { nextAsks == 1 }
        Bench.finishTrack()
        until("en pausa") { player.suspended && !player.busy }
        assertEquals(text(R.string.pl_skips_stop, NextTry.MOST_SKIPS), player.message)
        assertFalse("no recorre la cola entera", 6 in fetched || 7 in fetched)
        assertFalse(player.isActive())
    }

    /** Si no queda ninguna que abra es el final de la cola, y dice por qué no sonó la última. */
    @Test fun theLastSongBroken() {
        Bench.broken = { i -> if (i == 1) """{"error":"Formato no reconocido"}""" else null }
        stream(2)
        until("el primer fallo") { nextAsks == 1 }
        Bench.finishTrack()
        until("fin") { player.ended }
        assertTrue(player.message!!, "Formato no reconocido" in player.message!!)
    }

    @Test fun theRealEndIsStillTheEnd() {
        stream(1)
        Bench.finishTrack()
        until("fin") { player.ended }
        assertNull(player.message)
        assertFalse(player.isActive() || player.suspended)
    }

    /** Al cambiar de formato, lo mismo: la que no deja abrir el motor tiene su último intento, y si no, se salta. */
    @Test fun aFormatChangeThatFails() {
        Bench.gapless = false
        stream()
        until("entregada") { Bench.next == 1 }
        Bench.next = -1   // el motor la perdió
        fault = { if (it == 1) DropboxApiException(409, "path/not_found/") else null }
        Bench.finishTrack()
        until("la tercera") { player.index == 2 && Bench.sounding }
        assertEquals(text(R.string.pl_skipped_one, "Nube 2"), player.message)
    }

    /** D-292: que el DAC no pueda con ella detiene la cola, no la salta. */
    @Test fun aSongTheDacRefusesStillStops() {
        Bench.gapless = false
        stream()
        until("entregada") { Bench.next == 1 }
        Bench.refusal = """{"error":"no","reason":"bits","rate":96000,"needBits":24,"hereBits":16,"offers":[{"bits":16,"maxRate":96000}]}"""
        Bench.finishTrack()
        until("en pausa ahí") { player.suspended && !player.busy }
        assertEquals(1, player.index)
        assertNull(player.path)
        assertTrue(player.message!!.isNotEmpty())
        assertFalse(2 in fetched)
    }

    /** También si a esa canción se llegó recién en el último intento. */
    @Test fun aSongRefusedInTheLastTryStopsToo() {
        fault = { if (it == 1) IOException("sin red") else null }
        stream()
        until("el primer fallo") { nextAsks == 1 }
        fault = { null }
        Bench.refusal = """{"error":"no","reason":"noPcm"}"""
        Bench.finishTrack()
        until("en pausa ahí") { player.suspended && !player.busy }
        assertEquals(1, player.index)
        assertEquals(text(R.string.pl_dac_no_pcm), player.message)
        assertFalse(2 in fetched)
    }

    /** Se cambia la que sigue por una que no abre: no puede sonar la que ya no está en la cola. */
    @Test fun aNewNextThatFailsDoesNotLeaveTheOldOne() {
        stream()
        until("entregada") { Bench.next == 1 }
        fault = { if (it == 2) IOException("sin red") else null }
        player.removeFromQueue(cloud[1])
        until("intentada") { fetched.count { it == 2 } >= 1 }
        drained()
        assertEquals("el motor no tiene la anterior", -1, Bench.next)
        fault = { null }
        until("reintentada") { Bench.next == 1 }   // la tercera, ahora segunda en la cola
        assertEquals("Nube 3", player.queue[1].name)
    }

    /** La siguiente llega justo cuando la actual ya terminó: se usa, no es el fin de la cola. */
    @Test fun aNextThatArrivesLateStillPlays() {
        val slow = CountDownLatch(1)
        fault = { if (it == 1) { slow.await(10, TimeUnit.SECONDS); null } else null }
        stream()
        until("pidiéndola") { nextAsks == 1 }
        Bench.usbEnded = true
        live(1000)
        slow.countDown()
        until("la segunda") { player.index == 1 && Bench.sounding && !player.busy }
        assertFalse(player.ended)
        assertTrue(Bench.calls.contains("advance"))
    }

    // ------------------------------------------------------------ elegir otra justo al final (D-344)

    @Test fun choosingASongAsTheCurrentOneEndsPlaysTheChosen() = listOf(true, false).forEach { fits ->
        Bench.reset(); focusAnswer(true); plugDac(); fetched.clear()
        Bench.gapless = fits
        playing(songs(5))
        until("la siguiente") { Bench.next == 1 }
        val hold = CountDownLatch(1)
        Bench.relinking = hold
        player.cycleRepeat()   // ocupa el turno: el final y la elección esperan los dos
        settle()
        Bench.next = -1
        Bench.usbEnded = true
        live(1000)              // el reproductor ve que terminó y espera su turno
        player.playIndex(3)
        hold.countDown()
        until("la elegida") { player.index == 3 && Bench.sounding && !player.busy }
        live(3000)
        drained()
        assertEquals(3, player.index)
        assertTrue(Bench.sounding && player.playing)
        assertFalse("la que seguía no llegó a empezar", Bench.calls.contains("advance"))
        // Y sigue viva: al terminar esta, pasa a la próxima.
        until("la siguiente") { Bench.next == 4 }
        closePlayer()
    }

    // ------------------------------------------------------------ repetir

    @Test fun oneSongRepeatsManyTimes() {
        for (oneInQueue in listOf(true, false)) for (fits in listOf(true, false)) {
            Bench.reset(); focusAnswer(true); plugDac()
            Bench.gapless = fits
            playing(songs(if (oneInQueue) 1 else 3))
            player.cycleRepeat()                         // toda la cola
            if (!oneInQueue) player.cycleRepeat()        // una canción
            drained()
            val opened = Bench.calls.count { it == "advance" }
            for (lap in 1..5) {
                until("la vuelta $lap entregada ($oneInQueue, $fits)") { Bench.next == 0 }
                Bench.finishTrack()
                until("la vuelta $lap") { Bench.sounding && (if (fits) Bench.laps == lap else Bench.calls.count { it == "advance" } == opened + lap) }
                live(500)
                assertTrue("sigue en la vuelta $lap", player.playing && !player.ended && player.index == 0)
            }
            closePlayer()
        }
    }
}
