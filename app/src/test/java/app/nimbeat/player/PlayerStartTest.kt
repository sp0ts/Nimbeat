package app.nimbeat.player

import android.content.Context
import android.hardware.usb.UsbDevice
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import app.nimbeat.engine.NativeEngine
import app.nimbeat.engine.UsbDac
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * D-288 en el reproductor completo, con un motor y un DAC de mentira: cada vez que la salida empieza a entregar música se
 * anota con qué volumen y si había foco. Así se revisan todos los caminos de arranque, sin sonido.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es", instrumentedPackages = ["app.nimbeat.engine"],
    shadows = [PlayerStartTest.FakeEngine::class, PlayerStartTest.FakeUsb::class])
class PlayerStartTest {
    /** Un momento en que la música empezó a salir: [out] "usb", "android" o "direct"; [db], el volumen del DAC (null: sin orden). */
    data class Sound(val out: String, val gain: Double, val db: Double?, val focus: Boolean)

    /** El motor y el DAC. Todo es de una prueba: se limpia en [reset]. */
    object Bench {
        val sounds = java.util.Collections.synchronizedList(mutableListOf<Sound>())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile var out: String? = null
        @Volatile var paused = false
        @Volatile var gain = 1.0
        @Volatile var db: Double? = null
        @Volatile var hardware = true
        @Volatile var accepts = true
        @Volatile var wait: CountDownLatch? = null
        @Volatile var connection = 0
        @Volatile var dac: UsbDevice? = null
        @Volatile var opened: UsbDevice? = null
        @Volatile var gapless = true
        @Volatile var usbEnded = false
        @Volatile var next = -1
        @Volatile var track = 0
        lateinit var am: AudioManager
        val sounding get() = out != null && !paused

        fun reset() {
            sounds.clear(); calls.clear(); out = null; paused = false; gain = 1.0; db = null; hardware = true; accepts = true
            wait = null; connection = 0; dac = null; opened = null; gapless = true; usbEnded = false; next = -1; track = 0
        }

        /** Se llama después de cada cambio: anota si con él empezó a salir música. */
        fun change(what: String, block: () -> Unit) = synchronized(this) {
            val before = sounding
            block()
            calls += what
            if (sounding && !before) sounds += Sound(out!!, gain, db, focus)
        }
        /** Lo que Android contesta a un pedido de foco; [focus]: además, Nimbeat ya lo pidió. */
        @Volatile var grants = false
        private val focus get() = grants && shadowOf(am).lastAudioFocusRequest != null
    }

    @Implements(NativeEngine::class)
    class FakeEngine {
        @Implementation fun __constructor__() {}
        private val wire = """{"sampleRate":96000,"channels":2,"validBits":24,"dop":false,"nativeDsd":false,"resampled":false,"dsdToPcm":false,"sourceRate":0,"conversion":""}"""
        private val source = """{"codec":"FLAC","kind":"PCM","sampleRate":96000,"channels":2,"bits":24,"seconds":200.0,"lossless":true,"floatSource":false,"bitrate":0"""
        @Implementation fun openFile(fd: Int, trackId: Int): String { Bench.change("openFile") { Bench.out = null; Bench.track = trackId; Bench.next = -1 }; return "$source}" }
        @Implementation fun setNext(fd: Int, trackId: Int): String { Bench.next = trackId; return "$source,\"gapless\":${Bench.gapless}}" }
        @Implementation fun clearNext() { Bench.next = -1 }
        @Implementation fun replaceNext(fd: Int, trackId: Int, ifDecoding: Int): String { Bench.next = if (fd < 0) -1 else trackId; return "$source,\"gapless\":true}" }
        @Implementation fun advance(): String { Bench.change("advance") { Bench.out = null; Bench.usbEnded = false; Bench.track = Bench.next; Bench.next = -1 }; return "$source}" }
        @Implementation fun jump(fd: Int, trackId: Int): String {
            if (Bench.gapless) { Bench.calls += "jump"; Bench.track = trackId }
            return "$source," + (if (Bench.gapless) "\"gapless\":true}" else "\"restart\":true}")
        }
        @Implementation fun seek(trackId: Int, seconds: Double) = true
        @Implementation fun setPaused(paused: Boolean) = Bench.change("setPaused $paused") { Bench.paused = paused }
        @Implementation fun prepare(dsdMode: NativeEngine.DsdMode, rates: IntArray, dsdToPcm: Boolean): String { Bench.change("prepare") { Bench.out = null }; return wire }
        @Implementation fun setVolume(gain: Double) = Bench.change("setVolume") { Bench.gain = gain }
        @Implementation fun setDsp(config: DoubleArray) {}
        @Implementation fun setReplayGain(mode: Int, untaggedDb: Double, preventClip: Boolean) {}
        @Implementation fun usbVolume() = if (Bench.hardware) """{"available":true,"minDb":-100,"maxDb":0}""" else """{"available":false}"""
        @Implementation fun usbSetVolume(db: Double, connection: Int): Boolean {
            Bench.calls += "usbSetVolume $db"
            Bench.wait?.await(10, TimeUnit.SECONDS)
            if (!Bench.accepts || connection != Bench.connection) return false
            Bench.db = db
            return true
        }
        @Implementation fun usbAttach(fd: Int, rawDescriptors: ByteArray): String = """{"id":"dac","connection":${++Bench.connection}}"""
        @Implementation fun usbDetach() = Bench.change("usbDetach") { if (Bench.out == "usb") Bench.out = null }
        // El DAC vuelve a su propio volumen al abrir el flujo: el peor caso.
        @Implementation fun usbStart(altOverride: Int): String { Bench.change("usbStart") { Bench.db = null; Bench.out = "usb" }; return "{}" }
        @Implementation fun androidStart(deviceId: Int, container: NativeEngine.Container): String { Bench.change("androidStart") { Bench.out = "android" }; return "{}" }
        @Implementation fun directStart(): String { Bench.change("directStart") { Bench.out = "direct" }; return "{}" }
        @Implementation fun stop() = Bench.change("stop") { Bench.out = null }
        @Implementation fun stats(): String = """{"engine":{"underruns":0,"buffered":0,"trackId":${Bench.track},"decoderTrack":${Bench.track},"hasNext":${Bench.next >= 0},"position":1.0,"duration":200.0},"usb":{"running":${!Bench.usbEnded}}}"""
        @Implementation fun usbReconnectKernel(fd: Int, interfaces: IntArray) = ""
    }

    @Implements(UsbDac::class)
    class FakeUsb {
        @Implementation fun __constructor__(context: Context) {}
        @Implementation fun findAudioDevices(): List<UsbDevice> = listOfNotNull(Bench.dac)
        @Implementation fun describe(dev: UsbDevice) = "DAC"
        @Implementation suspend fun requestPermission(dev: UsbDevice) = true
        @Implementation fun getDevice(): UsbDevice? = Bench.opened
        @Implementation fun open(dev: UsbDevice): Pair<Int, ByteArray>? { Bench.opened = dev; return 1 to ByteArray(0) }
        @Implementation fun releaseToSystem(reconnect: (Int, IntArray) -> String): String { Bench.opened = null; return "" }
        @Implementation fun close() { Bench.opened = null }
    }

    private val context = RuntimeEnvironment.getApplication()
    private val am = context.getSystemService(AudioManager::class.java)
    private lateinit var player: Player

    private fun usbDevice(name: String, product: Int): UsbDevice = Shadow.newInstanceOf(UsbDevice::class.java).also {
        ReflectionHelpers.setField(it, "mName", name)
        ReflectionHelpers.setField(it, "mVendorId", 0x2972)
        ReflectionHelpers.setField(it, "mProductId", product)
        ReflectionHelpers.setField(it, "mProductName", "DAC $product")
    }

    private fun profile(product: Int, mode: Player.VolumeMode, db: Double, output: Player.Output = Player.Output.EXCLUSIVE) {
        val o = JSONObject().put("output", output.name).put("volumeMode", mode.name).put("dsdPref", "AUTO").put("volume", 1 + db / Player.RANGE_DB)
        context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().putString("profile:usb:2972:%04x".format(product), o.toString()).commit()
    }

    private val tracks = (1..3).map { n ->
        val f = File.createTempFile("pista$n", ".flac").apply { deleteOnExit() }
        Player.Track(Uri.fromFile(f), f.name, "")
    }

    @Before fun setUp() {
        Bench.reset()
        Bench.am = am
        focusAnswer(true)
    }

    @After fun tearDown() { player.cancelBackgroundWorkForTest() }

    private fun focusAnswer(granted: Boolean) {
        Bench.grants = granted
        shadowOf(am).setNextFocusRequestResponse(if (granted) AudioManager.AUDIOFOCUS_REQUEST_GRANTED else AudioManager.AUDIOFOCUS_REQUEST_FAILED)
    }

    private fun focusChange(change: Int) {
        val r: AudioFocusRequest = ReflectionHelpers.getField(player, "focusRequest")
        val l: AudioManager.OnAudioFocusChangeListener = ReflectionHelpers.callInstanceMethod(r, "getOnAudioFocusChangeListener")
        l.onAudioFocusChange(change)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun until(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            idle()
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            if (System.currentTimeMillis() > end) throw AssertionError("No llegó: $what\n${Bench.calls}\n${player.message}\n${player.log.joinToString("\n")}")
            Thread.sleep(2)
        }
        idle()
    }
    /** Deja pasar lo pendiente, para afirmar que algo NO ocurre. */
    private fun settle() = repeat(30) { idle(); Thread.sleep(2) }

    /** Un DAC conectado con su perfil, y la cola sonando (o abierta en pausa). */
    private fun play(mode: Player.VolumeMode, db: Double) {
        Bench.dac = usbDevice("/dev/bus/usb/001/002", 1)
        profile(1, mode, db)
        player = Player(context)
        player.setQueue(tracks)
        until("salida abierta") { player.playing && !player.busy }
    }

    private fun gain(db: Double) = Math.pow(10.0, db / 20)

    @Test fun softwareVolumeAndFocusBeforeTheFirstFrame() {
        play(Player.VolumeMode.SOFTWARE, -30.0)
        until("música") { Bench.sounding }
        assertEquals(1, Bench.sounds.size)
        assertEquals(gain(-30.0), Bench.sounds[0].gain, 1e-4)
        assertTrue(Bench.sounds[0].focus)
        assertFalse(player.paused)
    }

    @Test fun hardwareVolumeWaitsForTheDac() {
        val slow = CountDownLatch(1)
        Bench.wait = slow
        Bench.dac = usbDevice("/dev/bus/usb/001/002", 1)
        profile(1, Player.VolumeMode.AUTO, -30.0)
        player = Player(context)
        player.setQueue(tracks)
        until("la orden") { Bench.calls.any { it.startsWith("usbSetVolume") } }
        settle()
        assertEquals("usb", Bench.out)      // la salida está abierta, con silencio
        assertEquals(emptyList<Sound>(), Bench.sounds.toList())
        player.pause(); player.play()       // los botones no la adelantan
        settle()
        assertEquals(emptyList<Sound>(), Bench.sounds.toList())
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(-30.0, Bench.sounds.single().db!!, 1e-3)
    }

    @Test fun refusedVolumePausesAndPlayRetries() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        assertTrue(player.playing && player.paused)
        assertEquals(context.getString(app.nimbeat.R.string.pl_volume_refused), player.message)
        player.play()
        until("segundo intento") { Bench.calls.count { it.startsWith("usbSetVolume") } == 2 && player.message != null }
        settle()
        assertTrue(player.paused)
        assertEquals(emptyList<Sound>(), Bench.sounds.toList())
        Bench.accepts = true
        player.play()
        until("música") { Bench.sounding }
        assertEquals(-30.0, Bench.sounds.single().db!!, 1e-3)
        assertFalse(player.paused)
        assertEquals(null, player.message)
    }

    @Test fun afterARefusalSoftwarePlaysAtTheSameLevel() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        player.selectVolumeMode(Player.VolumeMode.SOFTWARE)
        settle()
        assertEquals(emptyList<Sound>(), Bench.sounds.toList())
        player.play()
        until("música") { Bench.sounding }
        assertEquals(gain(-30.0), Bench.sounds.single().gain, 1e-4)
    }

    @Test fun softwareToHardwareWhileSoundingKeepsTheEngineLow() {
        play(Player.VolumeMode.SOFTWARE, -30.0)
        until("música") { Bench.sounding }
        val slow = CountDownLatch(1)
        Bench.wait = slow
        player.selectVolumeMode(Player.VolumeMode.DAC)
        settle()
        assertTrue(Bench.sounding)
        assertEquals(gain(-30.0), Bench.gain, 1e-4)   // el DAC todavía está en su volumen: el motor no sube
        slow.countDown()
        until("el DAC") { Bench.gain == 1.0 }
        assertEquals(-30.0, Bench.db!!, 1e-3)
    }

    @Test fun deniedFocusOpensPaused() {
        focusAnswer(false)
        play(Player.VolumeMode.SOFTWARE, -30.0)
        settle()
        assertTrue(player.paused)
        assertEquals(emptyList<Sound>(), Bench.sounds.toList())
        player.play()
        assertTrue(player.paused)
        focusAnswer(true)
        player.play()
        assertTrue(Bench.sounds.single().focus)
    }

    @Test fun focusLossAndReturn() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(player.paused && !Bench.sounding)
        // Durante la llamada, reproducir a mano vuelve a pedir el foco.
        focusAnswer(false)
        player.play()
        settle()
        assertTrue(player.paused && !Bench.sounding)
        focusAnswer(true)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        player.play()
        until("música") { Bench.sounding }
        assertEquals(2, Bench.sounds.size)
        assertTrue(Bench.sounds.all { it.focus && it.db!! < -29.9 })
    }

    @Test fun focusReturnResumesByItself() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        player.setVolume(0.25f)   // −45 dB durante la llamada
        until("la orden") { Bench.db!! < -44.9 }
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.last().db!!, 1e-3)
    }

    @Test fun anotherSongWhilePausedAsksForFocusFirst() {
        play(Player.VolumeMode.SOFTWARE, -30.0)
        until("música") { Bench.sounding }
        focusChange(AudioManager.AUDIOFOCUS_LOSS)   // otra app se queda con el sonido
        assertTrue(player.paused)
        focusAnswer(false)
        player.playIndex(1)
        until("el salto") { Bench.calls.contains("jump") && player.index == 1 }
        settle()
        assertTrue(player.paused)
        assertEquals(1, Bench.sounds.size)
        focusAnswer(true)
        player.playIndex(2)
        until("música") { Bench.sounding }
        assertEquals(gain(-30.0), Bench.sounds.last().gain, 1e-4)
        assertFalse(player.paused)
    }

    @Test fun formatChangeBetweenTracksOrdersTheVolumeAgain() {
        Bench.gapless = false
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding && Bench.next == 1 }
        Bench.usbEnded = true
        until("la segunda") { Bench.calls.contains("advance") && Bench.sounding }
        assertEquals(1, player.index)
        assertEquals(2, Bench.sounds.size)
        assertTrue(Bench.sounds.all { it.db != null && it.db < -29.9 && it.focus })
    }

    @Test fun anotherDacStartsAtItsOwnVolume() {
        play(Player.VolumeMode.AUTO, -10.0)
        until("música") { Bench.sounding }
        player.stop()
        until("detenido") { !player.playing }
        Bench.dac = usbDevice("/dev/bus/usb/001/003", 2)   // se cambió el cable: la conexión anterior ya no sirve
        profile(2, Player.VolumeMode.AUTO, -50.0)
        player.playIndex(0)
        until("música") { Bench.sounding }
        assertEquals(listOf(-10.0, -50.0), Bench.sounds.map { Math.round(it.db!! * 10) / 10.0 })
    }

    @Test fun phoneOutputsAlsoStartWithFocusAndFullGain() {
        Bench.gain = 0.03   // lo que quedó de un DAC en Software
        player = Player(context)
        player.setQueue(tracks)
        until("música") { Bench.sounding }
        assertEquals(Sound("android", 1.0, null, true), Bench.sounds.single())
        // Y sin foco, abierta en pausa.
        focusAnswer(false)
        player.stop()
        until("detenido") { !player.playing }
        player.playIndex(0)
        until("abierta") { player.playing && !player.busy }
        settle()
        assertTrue(player.paused)
        assertEquals(1, Bench.sounds.size)
    }

    @Test fun quadDacStartsWithFocus() {
        player = Player(context)
        player.quadDacPhone = true
        ReflectionHelpers.callInstanceMethod<Any?>(player, "setLocalKey", ReflectionHelpers.ClassParameter.from(String::class.java, Player.WIRED))
        ReflectionHelpers.setField(player, "localChoice", null)
        shadowOf(am).setOutputDevices(listOf(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder().setType(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build()))
        player.setQueue(tracks)
        until("música") { Bench.sounding }
        assertEquals(Sound("direct", 1.0, null, true), Bench.sounds.single())
    }
}
