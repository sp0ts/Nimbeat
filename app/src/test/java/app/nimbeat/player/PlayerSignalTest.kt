package app.nimbeat.player

import android.content.Context
import android.hardware.usb.UsbDevice
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import app.nimbeat.R
import app.nimbeat.player.PlayerStartTest.Bench
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo que el reproductor cuenta a partir de lo que informa el motor, con el motor y el DAC de mentira de [PlayerStartTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es", instrumentedPackages = ["app.nimbeat.engine"],
    shadows = [PlayerStartTest.FakeEngine::class, PlayerStartTest.FakeUsb::class, PlayerStartTest.FakeAudio::class])
class PlayerSignalTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var player: Player

    private val tracks = (1..3).map { n ->
        val f = File.createTempFile("pista$n", ".flac").apply { deleteOnExit() }
        Player.Track(Uri.fromFile(f), "Canción $n", "")
    }

    @Before fun setUp() {
        Bench.reset()
        shadowOf(context.getSystemService(AudioManager::class.java)).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        Bench.dac = Shadow.newInstanceOf(UsbDevice::class.java).also {
            ReflectionHelpers.setField(it, "mName", "/dev/bus/usb/001/002")
            ReflectionHelpers.setField(it, "mVendorId", 0x2972)
            ReflectionHelpers.setField(it, "mProductId", 1)
            ReflectionHelpers.setField(it, "mProductName", "DAC")
        }
        val profile = JSONObject().put("output", "EXCLUSIVE").put("volumeMode", "DAC").put("dsdPref", "AUTO").put("volume", 1.0)
        context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().putString("profile:usb:2972:0001", profile.toString()).commit()
    }

    private fun play() {
        player = Player(context)
        player.setQueue(tracks)
        until("música") { Bench.sounding && player.live?.line?.isNotEmpty() == true }
    }

    @After fun tearDown() { player.cancelBackgroundWorkForTest() }

    private fun until(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            if (System.currentTimeMillis() > end) throw AssertionError("No llegó: $what\n${player.message}\n${player.path}\n${player.log.joinToString("\n")}")
            Thread.sleep(2)
        }
    }

    /** Unas cuantas consultas más al motor. */
    private fun polls() = repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS); Thread.sleep(2) }

    private fun cut(track: Int, at: Int, reason: String) =
        ",\"interrupted\":{\"trackId\":$track,\"at\":$at,\"position\":92.4,\"reason\":\"$reason\",\"error\":\"motivo\"}"

    /** D-289: una canción que terminó no avisa nada; una que se cortó, sí, una vez, y la música sigue con la próxima. */
    @Test fun anInterruptedReadIsNotTheEndOfTheSong() {
        play()
        until("la siguiente") { Bench.next == 1 }
        Bench.track = 1; Bench.next = 2
        until("la pista 2") { player.index == 1 }
        assertEquals(null, player.message)
        // La 2 se corta y la 3 entra encadenada.
        Bench.track = 2; Bench.next = -1; Bench.engine = cut(1, 5000, "short")
        until("el aviso") { player.message != null }
        assertEquals(context.getString(R.string.pl_cut_short, "Canción 2", "1:32"), player.message)
        assertEquals(2, player.index)
        assertTrue(player.playing && Bench.sounding)
        assertTrue(player.log.any { it.contains("Lectura interrumpida") && it.contains("motivo") })
        // El motor sigue informando el mismo corte: no se repite.
        player.clearMessage()
        polls()
        assertEquals(null, player.message)
        // Otro corte, al final de la cola: se avisa aunque la salida se cierre.
        Bench.engine = cut(2, 9000, "read"); Bench.usbEnded = true
        until("el final") { player.ended }
        assertEquals(context.getString(R.string.pl_cut_read, "Canción 3", "1:32"), player.message)
    }

    /** D-290: el aviso de saturación es de la canción que se oye; el total de la sesión queda en el informe. */
    @Test fun clippingBelongsToTheSongBeingHeard() {
        play()
        player.changeReplayGain(Player.RgMode.TRACK, 0.0, false)
        until("la siguiente") { Bench.next == 1 }
        val clipped = { n: Int -> context.getString(R.string.pl_proc_clipped, n) }
        Bench.engine = ""","clips":120,"heard":{"trackId":0,"clips":120,"gainDb":6}"""
        until("los recortes") { player.clips == 120L }
        assertTrue(player.path!!.note!!, player.path!!.note!!.endsWith(clipped(120)))
        Bench.track = 1; Bench.next = 2
        Bench.engine = ""","clips":120,"heard":{"trackId":1,"clips":0,"gainDb":2}"""
        until("la pista 2") { player.index == 1 && player.clips == 0L }
        assertTrue(player.path!!.note!!, !player.path!!.note!!.contains("120"))
        assertTrue(player.live!!.line, player.live!!.line.contains("recortes 0 en esta pista, 120 desde que se abrió la salida"))
    }

    private val resampled = """"sourceRate":44100,"sourceBits":16,"sentRate":96000,"sentBits":24,"conversion":"resample","conversionText":"convertidor de prueba","gainDb":0,"processing":["conversion"]"""
    private val intact = """"sourceRate":96000,"sourceBits":24,"sentRate":96000,"sentBits":24,"conversion":"none","conversionText":"","gainDb":0,"processing":[]"""

    /**
     * D-291: la etiqueta es de la canción que se oye. El motor ya decodifica la siguiente (que no se convierte), pero
     * mientras se oiga la remuestreada no dice bit-perfect. Y se arma con los datos: el texto de la conversión da igual.
     */
    @Test fun theLabelFollowsTheSongBeingHeard() {
        Bench.wire = ""","signal":{$resampled}"""
        Bench.usb = """{"confirmedRate":96000,"bits":24,"mode":"PCM"}"""
        play()
        assertEquals(Player.Level.RESAMPLED_NIMBEAT, player.path!!.level)
        assertEquals(Player.Evidence.CONFIRMED, player.path!!.evidence)
        Bench.next = 1
        Bench.engine = ""","conversion":"","heard":{"trackId":0,$resampled}"""   // "conversion": lo que hace el decodificador
        polls()
        assertEquals(Player.Level.RESAMPLED_NIMBEAT, player.path!!.level)
        assertTrue(player.path!!.stages.any { it.title == "Motor" && it.detail.contains("convertidor de prueba") })
        Bench.track = 1; Bench.next = 2
        Bench.engine = ""","heard":{"trackId":1,$intact}"""
        until("la pista 2, bit-perfect") { player.index == 1 && player.path!!.level == Player.Level.PATH_BIT_PERFECT }
        Bench.track = 2; Bench.next = -1
        Bench.engine = ""","heard":{"trackId":2,$resampled}"""
        until("la pista 3, remuestreada") { player.index == 2 && player.path!!.level == Player.Level.RESAMPLED_NIMBEAT }
    }

    /** Un DAC que no dice su frecuencia no es un fallo; uno que dice otra, sí. */
    @Test fun anUnconfirmedRateIsNotAFault() {
        Bench.wire = ""","signal":{$intact}"""
        play()
        assertEquals(Player.Level.PATH_BIT_PERFECT, player.path!!.level)
        assertEquals(Player.Evidence.COMPATIBLE, player.path!!.evidence)
        assertTrue(player.path!!.stages.last().detail.endsWith(context.getString(R.string.pl_dac_silent)))
        assertTrue(player.report().contains("el DAC no informa la suya"))
        Bench.usb = """{"confirmedRate":48000,"bits":24,"mode":"PCM"}"""
        player.playIndex(0, 1.0)
        until("la salida otra vez") { player.path?.level == Player.Level.RATE_MISMATCH }
        assertEquals(null, player.path!!.evidence)
    }

    /** ReplayGain encendido, en una canción a la que no le cambia nada: la ruta sigue bit-perfect y la etapa lo cuenta. */
    @Test fun replayGainThatChangesNothing() {
        Bench.wire = ""","signal":{$intact}"""
        play()
        player.changeReplayGain(Player.RgMode.TRACK, 0.0, true)
        assertEquals(Player.Level.PATH_BIT_PERFECT, player.path!!.level)
        assertEquals(false, player.path!!.stages.single { it.title == "ReplayGain" }.applied)
        player.changeReplayGain(Player.RgMode.TRACK, -6.0, true)
        assertEquals(Player.Level.PROCESSED, player.path!!.level)
        Bench.engine = ""","heard":{"trackId":0,${intact.replace("\"gainDb\":0", "\"gainDb\":-6")}}"""
        polls()
        assertEquals(Player.Level.PROCESSED, player.path!!.level)
        assertTrue(player.path!!.stages.single { it.title == "ReplayGain" }.applied)
        // Apagarlo se nota en el acto, sin esperar al motor.
        player.changeReplayGain(Player.RgMode.OFF)
        assertEquals(Player.Level.PATH_BIT_PERFECT, player.path!!.level)
    }
}
