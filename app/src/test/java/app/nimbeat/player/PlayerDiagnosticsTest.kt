package app.nimbeat.player

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.ExitReasons
import app.nimbeat.library.CopyInfo
import app.nimbeat.library.Playable
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.IOException

/** D-344: el Wi-Fi mientras haga falta, y por qué se detuvo la música. */
class PlayerDiagnosticsTest : PlayerRig() {
    private val cm get() = shadowOf(context.getSystemService(ConnectivityManager::class.java))
    private val wifi: Network = ShadowNetwork.newInstance(77)
    private fun wifi(there: Boolean) = cm.networkCallbacks.toList().forEach { if (there) it.onAvailable(wifi) else it.onLost(wifi) }
    private val held get() = ReflectionHelpers.getField<WifiHold>(player, "wifi").held
    private val files = songs(4)

    private fun cloudSong(n: Int) = Player.Track(Uri.parse("nube://1/$n"), "Nube $n", "")
    private fun start(queue: List<Player.Track>) {
        player = Player(context)
        player.openRemote = { u -> ParcelFileDescriptor.open(File(files[u.lastPathSegment!!.toInt()].uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY) }
        player.setQueue(queue)
        until("música") { Bench.sounding && !player.busy }
        applyState()
        wifi(true)
        idle()
    }
    /** Sin pantalla nadie publica los cambios de estado: en la app lo hace NimbeatApp. */
    private fun applyState() { repeat(3) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); idle() } }

    @Test fun wifiStaysAwakeWhileCloudMusicPlays() {
        start(listOf(cloudSong(1), cloudSong(2)))
        assertTrue(held)
        wifi(false); idle()
        assertFalse("sin red Wi-Fi no hay nada que retener", held)
        wifi(true); idle()
        assertTrue(held)
        player.setLongPause(0)   // la salida queda abierta en pausa: el Wi-Fi, no
        player.pause()
        applyState()
        assertTrue("una pausa corta no la suelta", held)
        live(Player.REST_MS + 1000)
        applyState()
        assertFalse("una larga sí", held)
        player.play()
        until("sigue") { Bench.sounding }
        applyState(); wifi(true); idle()
        assertTrue(held)
        player.stop()
        until("detenida") { !player.playing }
        applyState()
        assertFalse(held)
    }

    @Test fun wifiIsNotForLocalMusic() {
        start(files.take(2))
        assertFalse(held)
        closePlayer()
        // Descargada en el teléfono: tampoco, aunque su dirección sea la de la nube.
        Bench.reset(); focusAnswer(true)
        val offline = CopyInfo(1, "1", "Nube", "DROPBOX", "a.flac", "FLAC", 44100, 16, 2, 0, 0, 0, offline = true)
        start(listOf(cloudSong(1).copy(info = Playable(1, "nube://1/1", "Nube 1", "", "", null, 0, "", offline))))
        assertFalse(held)
        closePlayer()
        Bench.reset(); focusAnswer(true)
        start(files.take(1) + cloudSong(1))   // la que sigue viene de la nube: hay que poder traerla
        assertTrue(held)
    }

    private val halts get() = player.report().substringAfter("== Por qué se detuvo la música ==").substringBefore("\n\n")

    @Test fun everyStopSaysWhy() {
        plugDac()
        profile(VolumeMode.AUTO, bar(-30.0))
        playing()
        fun again() { player.play(); until("sigue") { Bench.sounding && !player.busy } }
        player.pause(); again()
        player.togglePause { "el widget" }; again()
        focusChange(AudioManager.AUDIOFOCUS_LOSS); again()
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); again()
        player.stop(); until("detenida") { !player.playing }; again()
        Bench.usbExtra = ",\"error\":\"Connection timed out\",\"stage\":\"espera\",\"code\":110"
        until("perdida") { !player.playing }
        Bench.usbExtra = ""
        until("vuelve") { Bench.sounding }
        unplugDac()
        until("en pausa") { player.suspended }
        drained()
        val text = halts
        listOf("Pausa: la app", "Pausa: el widget", "Pausa: otra app empezó a reproducir", "Pausa pasajera", "Detener: la app",
            "Salida perdida: DAC USB: Connection timed out (paso espera, código 110); se intenta reabrir", "Salida perdida: Se desconectó el cable del DAC")
            .fold(-1) { from, it -> text.indexOf(it, from + 1).also { at -> assertTrue("falta «$it» en orden: $text", at > from) } }
        // Sobrevive a que se cierre la app.
        closePlayer()
        player = Player(context)
        assertTrue(halts.contains("Pausa: el widget"))
    }

    @Test fun aSongThatFailsLeavesItsReasonWithoutSecrets() {
        player = Player(context)
        player.openRemote = { throw IOException("GET https://ana:secreto@nas.casa/rest/stream?u=ana&p=secreto") }
        player.setQueue(listOf(cloudSong(1)))
        until("en pausa") { player.suspended && !player.busy }
        assertTrue(halts, halts.contains("la canción no se abrió") && halts.contains("https://nas.casa/…"))
        assertFalse(player.report().contains("secreto"))
    }

    @Test fun theLastExitsAreRead() {
        val am = context.getSystemService(ActivityManager::class.java)
        ExitReasons.remember(context, "sonando")
        shadowOf(am).addApplicationExitInfo("app.nimbeat", 1, ApplicationExitInfo.REASON_LOW_MEMORY, 0)
        val lines = ExitReasons.last(context)
        assertEquals(1, lines.size)
        assertTrue(lines[0], lines[0].contains("faltaba memoria"))
    }
}
