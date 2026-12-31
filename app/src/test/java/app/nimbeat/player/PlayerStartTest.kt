package app.nimbeat.player

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import app.nimbeat.engine.NativeEngine
import app.nimbeat.engine.UsbDac
import app.nimbeat.remote.RemoteDevice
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
import org.robolectric.shadows.ShadowAudioManager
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
    shadows = [PlayerStartTest.FakeEngine::class, PlayerStartTest.FakeUsb::class, PlayerStartTest.FakeAudio::class])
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
        /** Mientras esté cerrado, el DAC no responde a las órdenes de volumen. */
        @Volatile var wait: CountDownLatch? = null
        /** Mientras esté cerrado, la salida no termina de prepararse. */
        @Volatile var preparing: CountDownLatch? = null
        /** Mientras esté cerrado, el motor no termina de recibir otra canción siguiente. */
        @Volatile var relinking: CountDownLatch? = null
        /** Mientras esté cerrado, el motor no termina de pasar a una canción que obliga a reabrir la salida. */
        @Volatile var advancing: CountDownLatch? = null
        /** Las canciones son DSD: cambiar el modo de volumen puede reabrir la salida. */
        @Volatile var dsd = false
        @Volatile var connection = 0
        @Volatile var dac: UsbDevice? = null
        @Volatile var opened: UsbDevice? = null
        @Volatile var gapless = true
        @Volatile var usbEnded = false
        @Volatile var next = -1
        @Volatile var track = 0
        /** Lo que informa la salida USB al abrirse, y campos que se agregan al formato de cable. */
        @Volatile var usb = "{}"
        @Volatile var wire = ""
        /** Con qué se preparó la salida USB: si Nimbeat va a procesar (D-341) y si el DSD va convertido. */
        @Volatile var processed = false
        @Volatile var toPcm = false
        /** Callado del todo con setMuted (D-295). */
        @Volatile var muted = false
        /** Lo que se oye después de cada cambio, en ganancia (1 = tope del DAC): para comprobar que nunca sube de más. */
        val loudness = java.util.Collections.synchronizedList(mutableListOf<Pair<String, Double>>())
        /** El volumen que tiene el DAC cuando nadie se lo pidió. */
        @Volatile var ownDb = 0.0
        val level get() = if (!sounding || muted) 0.0 else gain * Math.pow(10.0, (if (out == "usb") db ?: ownDb else 0.0) / 20)
        /** Dónde va la canción, según el motor. */
        @Volatile var position = 1.0
        @Volatile var duration = 200.0
        /** Por qué no abre cada canción (su lugar en la cola → JSON del motor), en cada intento. */
        @Volatile var broken: (Int) -> String? = { null }
        /** Los intentos de abrir la siguiente: su lugar en la cola. */
        val asked = java.util.Collections.synchronizedList(mutableListOf<Int>())
        /** Campos que se agregan a lo que informa la salida USB. */
        @Volatile var usbExtra = ""
        /** El permiso USB: null, dado; si no, lo que se conteste. */
        @Volatile var permission: kotlinx.coroutines.CompletableDeferred<Boolean>? = null
        /** Mientras esté cerrado, el motor no termina de detenerse (lee sin red). */
        @Volatile var stopping: CountDownLatch? = null
        /** Lo que dice la salida de Android al abrirse, y por qué no abre la USB. */
        @Volatile var androidOpened = "{}"
        @Volatile var usbFails: String? = null
        /** Lo que responde un DAC que no puede recibir la canción entera; con permiso para quitarle bits, suena (D-292). */
        @Volatile var refusal: String? = null
        /** Una canción que no es el FLAC de siempre: lo que informa el motor al abrirla. */
        @Volatile var source: String? = null
        /** Lo demás que informa el motor (campos JSON que se agregan a "engine"). */
        @Volatile var engine = ""
        /** Lo que informa la salida de Android (JSON), si suena por ahí. */
        @Volatile var android = ""
        /** Se llama en el momento justo en que empieza a salir música. */
        @Volatile var onSound: (Sound) -> Unit = {}
        val sounding get() = out != null && !paused

        fun reset() {
            sounds.clear(); calls.clear(); out = null; paused = false; gain = 1.0; db = null; hardware = true; accepts = true
            wait = null; connection = 0; dac = null; opened = null; gapless = true; usbEnded = false; next = -1; track = 0
            preparing = null; relinking = null; advancing = null; dsd = false; engine = ""; usb = "{}"; wire = ""; refusal = null; source = null; android = ""; onSound = {}; focus = false
            processed = false; toPcm = false; muted = false; loudness.clear(); ownDb = 0.0; position = 1.0; duration = 200.0; broken = { null }; asked.clear()
            focusRule = { true }; laps = 0; usbExtra = ""; permission = null; stopping = null; androidOpened = "{}"; usbFails = null
        }

        /** La canción terminó: el motor sigue con la siguiente si cabe en la salida; si no, la salida acaba ahí. */
        fun finishTrack() = synchronized(this) {
            if (next >= 0 && gapless) { track = next; next = -1; laps++ } else usbEnded = true
        }
        /** Cuántas veces el motor encadenó. */
        @Volatile var laps = 0

        /** Se llama después de cada cambio: anota si con él empezó a salir música. */
        fun change(what: String, block: () -> Unit) = synchronized(this) {
            val before = sounding
            block()
            calls += what
            loudness += what to level
            if (sounding && !before) Sound(out!!, gain, db, focus).let { sounds += it; onSound(it) }
        }
        /** Si Android deja pedir el foco ahora (desde Android 17, solo con pantalla o un servicio en primer plano). */
        @Volatile var focusRule: () -> Boolean = { true }
        /** Nimbeat tiene el foco: lo pidió, Android se lo dio y no se lo quitó. */
        @Volatile var focus = false
        /** Órdenes de volumen que llegaron al DAC. */
        val orders get() = synchronized(calls) { calls.count { it.startsWith("usbSetVolume") } }
    }

    @Implements(AudioManager::class)
    class FakeAudio : ShadowAudioManager() {
        @Implementation override fun requestAudioFocus(audioFocusRequest: android.media.AudioFocusRequest): Int =
            (if (Bench.focusRule()) super.requestAudioFocus(audioFocusRequest) else AudioManager.AUDIOFOCUS_REQUEST_FAILED).also { if (it == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) Bench.focus = true }
        @Implementation override fun abandonAudioFocusRequest(audioFocusRequest: android.media.AudioFocusRequest): Int =
            super.abandonAudioFocusRequest(audioFocusRequest).also { Bench.focus = false }
    }

    @Implements(NativeEngine::class)
    class FakeEngine {
        @Implementation fun __constructor__() {}
        private val wire get() = """{"sampleRate":96000,"channels":2,"validBits":24,"dop":${Bench.dsd && !Bench.toPcm},"nativeDsd":false,"resampled":false,"dsdToPcm":false,"sourceRate":0,"conversion":""}"""
        private val source get() = Bench.source ?: """{"codec":"FLAC","kind":"${if (Bench.dsd) "DSD" else "PCM"}","sampleRate":96000,"channels":2,"bits":24,"seconds":200.0,"lossless":true,"floatSource":false,"bitrate":0"""
        @Implementation fun openFile(fd: Int, trackId: Int): String { Bench.broken(trackId)?.let { Bench.calls += "openFile no"; return it }; Bench.change("openFile") { Bench.out = null; Bench.usbEnded = false; Bench.track = trackId; Bench.next = -1 }; return "$source}" }
        @Implementation fun setNext(fd: Int, trackId: Int): String { Bench.asked += trackId; Bench.broken(trackId)?.let { return it }; Bench.next = trackId; return "$source,\"gapless\":${Bench.gapless}}" }
        @Implementation fun clearNext() { Bench.next = -1 }
        @Implementation fun replaceNext(fd: Int, trackId: Int, ifDecoding: Int): String { Bench.relinking?.await(10, TimeUnit.SECONDS); if (fd >= 0) { Bench.asked += trackId; Bench.broken(trackId)?.let { return it } }; Bench.next = if (fd < 0) -1 else trackId; return "$source,\"gapless\":true}" }
        @Implementation fun advance(): String { Bench.advancing?.await(10, TimeUnit.SECONDS); Bench.change("advance") { Bench.out = null; Bench.usbEnded = false; Bench.track = Bench.next; Bench.next = -1 }; return "$source}" }
        @Implementation fun jump(fd: Int, trackId: Int): String {
            Bench.broken(trackId)?.let { return it }
            if (Bench.gapless) { Bench.calls += "jump"; Bench.usbEnded = false; Bench.track = trackId; Bench.next = -1 }
            return "$source," + (if (Bench.gapless) "\"gapless\":true}" else "\"restart\":true}")
        }
        @Implementation fun seek(trackId: Int, seconds: Double): Boolean { Bench.calls += "seek $seconds"; return true }
        @Implementation fun setPaused(paused: Boolean) = Bench.change("setPaused $paused") { Bench.paused = paused }
        @Implementation fun prepare(dsdMode: NativeEngine.DsdMode, rates: IntArray, dsdToPcm: Boolean): String { Bench.toPcm = dsdToPcm; Bench.preparing?.await(10, TimeUnit.SECONDS); Bench.change("prepare") { Bench.out = null }; return wire.dropLast(1) + Bench.wire + "}" }
        @Implementation fun prepareUsb(dsdMode: NativeEngine.DsdMode, dsdToPcm: Boolean, reduceBits: Boolean, altOverride: Int, processed: Boolean): String {
            Bench.calls += "prepareUsb reduceBits=$reduceBits"
            Bench.processed = processed
            Bench.toPcm = dsdToPcm
            return Bench.refusal?.takeUnless { reduceBits } ?: prepare(dsdMode, IntArray(0), dsdToPcm)
        }
        @Implementation fun setVolume(gain: Double) = Bench.change("setVolume") { Bench.gain = gain }
        @Implementation fun setMuted(muted: Boolean) = Bench.change("setMuted $muted") { Bench.muted = muted }
        @Implementation fun setDsp(config: DoubleArray) {}
        @Implementation fun setReplayGain(mode: Int, untaggedDb: Double, preventClip: Boolean) {}
        @Implementation fun usbVolume() = if (Bench.hardware) """{"available":true,"minDb":-100,"maxDb":0}""" else """{"available":false}"""
        @Implementation fun usbSetVolume(db: Double, connection: Int): Boolean {
            Bench.calls += "usbSetVolume $db"
            Bench.wait?.await(10, TimeUnit.SECONDS)
            if (!Bench.accepts || connection != Bench.connection) return false
            Bench.change("dac $db") { Bench.db = db }
            return true
        }
        @Implementation fun usbAttach(fd: Int, rawDescriptors: ByteArray): String = """{"id":"dac","connection":${++Bench.connection}}"""
        @Implementation fun usbSetClock(id: Int): String = """{"id":"dac"}"""
        @Implementation fun usbDetach() = Bench.change("usbDetach") { if (Bench.out == "usb") Bench.out = null }
        // El DAC vuelve a su propio volumen al abrir el flujo: el peor caso.
        @Implementation fun usbStart(altOverride: Int): String { Bench.usbFails?.let { return it }; Bench.change("usbStart") { Bench.db = null; Bench.out = "usb" }; return Bench.usb }
        @Implementation fun androidStart(deviceId: Int, container: NativeEngine.Container): String { Bench.change("androidStart") { Bench.out = "android" }; return Bench.androidOpened }
        @Implementation fun directStart(): String { Bench.change("directStart") { Bench.out = "direct" }; return "{}" }
        @Implementation fun stop() { Bench.stopping?.await(10, TimeUnit.SECONDS); Bench.change("stop") { Bench.out = null } }
        @Implementation fun stats(): String = """{"engine":{"underruns":0,"buffered":0,"trackId":${Bench.track},"decoderTrack":${Bench.track},"hasNext":${Bench.next >= 0},"position":${Bench.position},"duration":${Bench.duration}${Bench.engine}},"usb":{"running":${!Bench.usbEnded}${Bench.usbExtra}}${if (Bench.android.isEmpty()) "" else ",\"android\":" + Bench.android}}"""
        @Implementation fun usbReconnectKernel(fd: Int, interfaces: IntArray) = ""
    }

    @Implements(UsbDac::class)
    class FakeUsb {
        @Implementation fun __constructor__(context: Context) {}
        @Implementation fun findAudioDevices(): List<UsbDevice> = listOfNotNull(Bench.dac)
        @Implementation fun describe(dev: UsbDevice) = "DAC"
        @Implementation suspend fun requestPermission(dev: UsbDevice) = Bench.permission?.await() ?: true
        @Implementation fun allowed(dev: UsbDevice) = Bench.permission == null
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
        focusAnswer(true)
    }

    @After fun tearDown() { player.cancelBackgroundWorkForTest() }

    private fun focusAnswer(granted: Boolean) {
        shadowOf(am).setNextFocusRequestResponse(if (granted) AudioManager.AUDIOFOCUS_REQUEST_GRANTED else AudioManager.AUDIOFOCUS_REQUEST_FAILED)
    }

    private fun focusChange(change: Int) {
        Bench.focus = change == AudioManager.AUDIOFOCUS_GAIN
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

    /** Un DAC con el volumen en el DAC a [db] que no responde: la salida queda abierta y callada, esperándolo. */
    private fun playWithSlowDac(db: Double): CountDownLatch {
        Bench.dac = usbDevice("/dev/bus/usb/001/002", 1)
        profile(1, Player.VolumeMode.AUTO, db)
        val slow = slowDac()
        player = Player(context)
        player.setQueue(tracks)
        until("la orden") { Bench.orders == 1 }
        return slow
    }

    /** Espera a que se atienda todo lo pedido, también lo que espera su turno. */
    private fun drained() {
        settle()
        until("todo atendido") { !ReflectionHelpers.getField<kotlinx.coroutines.sync.Mutex>(player, "ops").isLocked }
        settle()
    }

    private fun slowDac() = CountDownLatch(1).also { Bench.wait = it }
    private fun silent(why: String, since: Int = 0) = assertEquals(why, emptyList<Sound>(), Bench.sounds.drop(since))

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

    /** Android corta la salida del teléfono con un error que no es una desconexión: no se queda esperando (D-293). Si no se puede reabrir (D-343), queda en pausa y dice por qué. */
    @Test fun aDeadAndroidOutputStopsAndSaysWhy() {
        player = Player(context)
        player.setQueue(tracks)
        until("música") { Bench.sounding }
        assertEquals("android", Bench.out)
        Bench.android = """{"running":false,"finished":false,"disconnected":false,"died":true,"stage":"callback","code":-896,"error":"AAUDIO_ERROR_INTERNAL"}"""
        until("que se detenga y lo diga") { !player.playing && !player.busy && player.message != null }
        assertEquals(context.getString(app.nimbeat.R.string.pl_android_out_died, "AAUDIO_ERROR_INTERNAL"), player.message)
        assertTrue(player.log.any { it.toString().contains("callback") && it.toString().contains("-896") })
        assertEquals(0, player.index)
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

    // ---------------------------------------------- órdenes de la persona mientras el DAC no contesta

    @Test fun playAfterLoweringInPauseWaitsForTheNewVolume() {
        play(Player.VolumeMode.AUTO, -5.0)
        until("música") { Bench.sounding }
        player.pause()
        val slow = slowDac()
        player.setVolume(0.25f)   // −45 dB
        until("la orden") { Bench.orders == 2 }
        player.play()
        settle()
        silent("sonó con el volumen anterior", since = 1)
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.last().db!!, 1e-3)
        assertEquals(2, Bench.orders)   // no hace falta pedirlo dos veces
    }

    @Test fun anotherSongAfterLoweringInPauseWaitsForTheNewVolume() {
        play(Player.VolumeMode.AUTO, -5.0)
        until("música") { Bench.sounding }
        player.pause()
        val slow = slowDac()
        player.setVolume(0.25f)
        player.playIndex(1)
        until("el salto") { Bench.calls.contains("jump") }
        settle()
        silent("sonó con el volumen anterior", since = 1)
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.last().db!!, 1e-3)
    }

    @Test fun focusReturnAfterLoweringWaitsForTheNewVolume() {
        play(Player.VolumeMode.AUTO, -5.0)
        until("música") { Bench.sounding }
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        val slow = slowDac()
        player.setVolume(0.25f)
        until("la orden") { Bench.orders == 2 }
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        settle()
        silent("sonó con el volumen anterior", since = 1)
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.last().db!!, 1e-3)
    }

    @Test fun barMovedWhilePreparingIsNotAnAcceptedVolume() {
        val preparing = CountDownLatch(1)
        Bench.preparing = preparing
        val slow = slowDac()
        Bench.dac = usbDevice("/dev/bus/usb/001/002", 1)
        profile(1, Player.VolumeMode.AUTO, -30.0)
        player = Player(context)
        player.setQueue(tracks)
        until("el DAC") { Bench.connection == 1 }
        player.setVolume(0.25f)   // todavía no se sabe quién lleva el volumen
        preparing.countDown()
        until("la orden") { Bench.orders == 1 }
        player.pause(); player.play()
        settle()
        silent("sonó sin que el DAC aceptara")
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.single().db!!, 1e-3)
    }

    @Test fun loweringWhileSoundingDoesNotSilence() {
        play(Player.VolumeMode.AUTO, -5.0)
        until("música") { Bench.sounding }
        val slow = slowDac()
        player.setVolume(0.25f)
        until("la orden") { Bench.orders == 2 }
        settle()
        assertTrue(Bench.sounding && !player.paused)
        slow.countDown()
        until("el DAC") { Bench.db!! < -44.9 }
        assertEquals(1, Bench.sounds.size)   // sin cortes
    }

    @Test fun pauseWhileRetryingARefusedVolumeStays() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        Bench.accepts = true
        val slow = slowDac()
        player.play()
        until("el reintento") { Bench.orders == 2 }
        player.pause()
        slow.countDown()
        settle()
        assertTrue(player.playing && player.paused)
        silent("sonó después de la pausa")
        player.play()
        until("música") { Bench.sounding }
    }

    @Test fun lastButtonWinsWhileWaitingForTheFirstVolume() {
        val slow = playWithSlowDac(-30.0)
        player.pause(); player.play(); player.pause()
        slow.countDown()
        settle()
        assertTrue(player.playing && player.paused)
        silent("sonó después de la pausa")
        player.play()
        until("música") { Bench.sounding }
        assertEquals(-30.0, Bench.sounds.single().db!!, 1e-3)
    }

    @Test fun stopWhileRetryingARefusedVolumeNeverSounds() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        Bench.accepts = true
        val slow = slowDac()
        player.play()
        until("el reintento") { Bench.orders == 2 }
        player.stop()
        slow.countDown()
        until("detenido") { !player.playing }
        settle()
        silent("un instante de música tras Detener")
        assertFalse(player.paused)
    }

    @Test fun stopWhileWaitingForTheFirstVolumeNeverSounds() {
        val slow = playWithSlowDac(-30.0)
        player.stop()
        slow.countDown()
        until("detenido") { !player.playing }
        settle()
        silent("un instante de música tras Detener")
    }

    @Test fun stopDuringAJumpInPauseNeverSounds() {
        play(Player.VolumeMode.AUTO, -5.0)
        until("música") { Bench.sounding }
        player.pause()
        val slow = slowDac()
        player.setVolume(0.25f)
        player.playIndex(1)
        until("el salto") { Bench.calls.contains("jump") }
        player.stop()
        slow.countDown()
        until("detenido") { !player.playing }
        settle()
        silent("un instante de música tras Detener", since = 1)
    }

    @Test fun pauseAndStopAlsoReachASongInTheQueue() {
        // La canción elegida espera su turno detrás del arranque, que espera al DAC.
        var slow = playWithSlowDac(-30.0)
        player.playIndex(1)
        player.pause()
        slow.countDown()
        until("el salto") { player.index == 1 }
        settle()
        assertTrue(player.playing && player.paused)
        silent("sonó después de la pausa")
        // Y Reproducir justo después de Detener vuelve a empezar.
        slow = slowDac()
        player.play()   // el volumen ya estaba: suena
        player.pause()
        player.setVolume(0.5f)
        player.playIndex(2)
        until("el otro salto") { player.index == 2 }
        player.stop()
        player.play()
        settle()
        silent("sonó sin el volumen nuevo", since = 1)
        slow.countDown()
        until("música") { Bench.sounding }
        assertEquals(2, player.index)
        assertEquals(-30.0, Bench.sounds.last().db!!, 1e-3)
    }

    @Test fun reconnectingWhileTheOldDacDidNotAnswerStillPlays() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        Bench.accepts = true
        val slow = slowDac()
        player.play()
        until("el reintento") { Bench.orders == 2 }
        val old = Bench.dac!!
        Bench.dac = null
        context.sendBroadcast(Intent(UsbManager.ACTION_USB_DEVICE_DETACHED).putExtra(UsbManager.EXTRA_DEVICE, old))
        until("detenido") { !player.playing }
        assertEquals(context.getString(app.nimbeat.R.string.pl_dac_disconnected), player.message)
        Bench.dac = usbDevice("/dev/bus/usb/001/003", 1)
        player.play()
        until("abierta") { player.playing }
        settle()
        silent("sonó sin que el DAC nuevo aceptara")
        slow.countDown()
        until("música") { Bench.sounding }
        assertFalse(player.paused)
        assertEquals(-30.0, Bench.sounds.single().db!!, 1e-3)
    }

    // ---------------------------------------------- Pausa y Detener detrás de otra orden que espera su turno

    /** Lo que cambia la salida y la reabre en el mismo punto. */
    private val reopenings = listOf<Pair<String, () -> Unit>>(
        "la salida" to { player.selectOutput(Player.Output.AUTO) },
        "el reloj" to { player.selectClock(3) },
        "el modo de volumen" to { player.selectVolumeMode(Player.VolumeMode.SOFTWARE) },
        "una reapertura" to { ReflectionHelpers.callInstanceMethod<Any?>(player, "reopenHere", ReflectionHelpers.ClassParameter.from(String::class.java, "prueba")) },
    )

    /** Con el arranque esperando al DAC, llega [first] y después [last]; el DAC contesta. */
    private fun whileWaiting(first: () -> Unit, last: () -> Unit) {
        Bench.reset()
        focusAnswer(true)
        Bench.dsd = true
        val slow = playWithSlowDac(-30.0)
        first()
        settle()
        last()
        settle()
        slow.countDown()
        settle()
    }

    private fun close() = player.cancelBackgroundWorkForTest()

    private fun assertPaused(what: String) {
        silent("sonó después de la pausa: $what")
        assertTrue("queda en pausa: $what", player.playing && player.paused)
        player.play()
        until("Reproducir la sigue: $what") { Bench.sounding }
        assertFalse(player.paused)
    }

    private fun assertStopped(what: String) {
        until("detenido: $what") { !player.playing }
        settle()
        silent("sonó después de Detener: $what")
        assertFalse("queda detenido: $what", player.playing || player.paused || Bench.out != null)
    }

    @Test fun pauseReachesASongFromTheLibrary() {
        whileWaiting({ player.setQueue(tracks.reversed(), 1) }) { player.pause() }
        assertEquals(tracks.reversed().map { it.key }, player.queue.map { it.key })
        assertEquals(1, player.index)
        assertPaused("tocar una canción")
    }

    @Test fun stopReachesASongFromTheLibrary() {
        whileWaiting({ player.setQueue(tracks.reversed(), 1) }) { player.stop() }
        assertStopped("tocar una canción")
        player.play()   // y Reproducir empieza la que se había tocado
        until("música") { Bench.sounding }
        assertEquals(1, player.index)
    }

    @Test fun pauseReachesAReopening() = reopenings.forEach { (what, change) ->
        whileWaiting(change) { player.pause() }
        assertPaused(what)
        close()
    }

    @Test fun stopReachesAReopening() = reopenings.forEach { (what, change) ->
        whileWaiting(change) { player.stop() }
        assertStopped(what)
        close()
    }

    @Test fun aReopeningAfterStopDoesNotStartAgain() = reopenings.forEach { (what, change) ->
        whileWaiting({ player.stop() }, change)
        assertStopped(what)
        close()
    }

    @Test fun aReopeningByItselfStillSounds() = reopenings.forEach { (what, change) ->
        whileWaiting(change) {}
        until("música: $what") { Bench.sounding && player.playing && !player.paused }
        close()
    }

    /** La pista termina (y la que sigue tiene otro formato) con un Detener en la fila: no pasa a la siguiente. */
    @Test fun stopWinsOverTheEndOfTheTrack() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding && Bench.next == 1 }
        val relinking = CountDownLatch(1)
        Bench.relinking = relinking
        player.cycleRepeat()   // ocupa el turno
        settle()
        player.stop()
        Bench.usbEnded = true
        repeat(3) { shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS); settle() }   // Nimbeat ve que la pista terminó
        relinking.countDown()
        drained()
        assertFalse(player.playing || player.paused || Bench.sounding || Bench.calls.contains("advance"))
        assertEquals(1, Bench.sounds.size)
        assertEquals(0, player.index)
    }

    @Test fun pauseWhileTheSongIsStillOpening() {
        val preparing = CountDownLatch(1)
        Bench.preparing = preparing
        Bench.dac = usbDevice("/dev/bus/usb/001/002", 1)
        profile(1, Player.VolumeMode.AUTO, -30.0)
        player = Player(context)
        player.setQueue(tracks)
        until("el DAC") { Bench.connection == 1 }
        player.pause()
        preparing.countDown()
        until("abierta") { player.playing }
        settle()
        assertPaused("abriendo la canción")
    }

    /** Lo contrario: lo que la persona pide después de Pausa o Detener suena, también con el DAC sin contestar. */
    @Test fun whatIsAskedAfterPauseOrStopSounds() {
        val halts = listOf<Pair<String, () -> Unit>>("Pausa" to { player.pause() }, "Detener" to { player.stop() })
        val starts = listOf<Pair<String, () -> Unit>>(
            "una canción de la biblioteca" to { player.setQueue(tracks.reversed(), 1) },
            "una canción de la cola" to { player.playIndex(2) },
            "Siguiente" to { player.next() },
            "Reproducir" to { player.play() },
        )
        for ((halt, stop) in halts) for ((what, start) in starts) {
            whileWaiting(stop, start)
            until("$halt y después $what") { Bench.sounding && player.playing && !player.paused }
            close()
            // Y con otra orden todavía en la fila, antes de Pausa o Detener.
            whileWaiting({ player.setQueue(tracks) }) { stop(); start() }
            until("en la fila, $halt y después $what") { Bench.sounding && player.playing && !player.paused }
            close()
        }
        // Detenida, Anterior en la primera canción (vuelve a su comienzo) también la empieza.
        whileWaiting({}) { player.stop() }
        assertStopped("antes de Anterior")
        player.previous()
        until("Anterior") { Bench.sounding }
    }

    @Test fun playWhileAPausedSongIsStillOpening() {
        Bench.gapless = false
        val slow = playWithSlowDac(-30.0)
        player.playIndex(1)
        player.pause()
        val preparing = CountDownLatch(1)
        Bench.preparing = preparing
        slow.countDown()
        until("abriendo la otra") { player.busy && player.index == 1 }
        player.play()
        preparing.countDown()
        until("música") { Bench.sounding }
        assertEquals(1, player.index)
        assertFalse(player.paused)
    }

    /** Un equipo de la red tiene su propia pausa: al volver, la del teléfono de antes ya no cuenta. */
    @Test fun aPauseFromBeforeANetworkDeviceDoesNotCount() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        player.pause()
        player.showOutputForTest(remote = RemoteDevice("dlna:x", "Sala", RemoteDevice.Kind.DLNA))
        ReflectionHelpers.callInstanceMethod<Any?>(player, "setPaused", ReflectionHelpers.ClassParameter.from(Boolean::class.java, false))   // suena en el equipo
        player.selectTarget(null)
        until("vuelve sonando") { player.target == null && Bench.sounding && !player.paused }
    }

    // ---------------------------------------------- un rechazo que llega tarde

    private val refused get() = context.getString(app.nimbeat.R.string.pl_volume_refused)

    @Test fun refusalAfterStopSaysNothing() {
        // Sonando: la barra se movió y el DAC contesta que no cuando ya se detuvo.
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        var slow = slowDac()
        player.setVolume(0.25f)
        until("la orden") { Bench.orders == 2 }
        player.stop()
        until("detenido") { !player.playing }
        Bench.accepts = false
        slow.countDown()
        settle()
        assertFalse(player.paused)
        assertEquals(null, player.message)
        Bench.accepts = true
        player.play()
        until("música") { Bench.sounding }
        assertEquals(-45.0, Bench.sounds.last().db!!, 1e-3)
        close()
        // Arrancando: Detener espera su turno detrás del DAC.
        Bench.reset()
        slow = playWithSlowDac(-30.0)
        player.stop()
        Bench.accepts = false
        slow.countDown()
        assertStopped("rechazo en el arranque")
        assertEquals(null, player.message)
    }

    @Test fun refusalAfterTheEndOfTheQueueSaysNothing() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        player.clearUpcoming()
        until("sin siguiente") { Bench.next == -1 }
        val slow = slowDac()
        player.setVolume(0.25f)
        until("la orden") { Bench.orders == 2 }
        Bench.usbEnded = true
        until("fin de la cola") { player.ended }
        Bench.accepts = false
        slow.countDown()
        settle()
        assertFalse(player.paused)
        assertEquals(null, player.message)
    }

    @Test fun refusalAfterMovingToANetworkDeviceSaysNothing() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        val slow = slowDac()
        player.setVolume(0.25f)
        until("la orden") { Bench.orders == 2 }
        player.selectTarget(RemoteDevice("dlna:x", "Sala", RemoteDevice.Kind.DLNA))   // ya no está: queda en pausa en el teléfono
        until("la salida cerrada") { !player.playing && player.message != null }
        val message = player.message
        Bench.accepts = false
        slow.countDown()
        settle()
        assertFalse(player.paused)
        assertEquals(message, player.message)
    }

    // ---------------------------------------------- la posición

    @Test fun aSongWaitingForTheDacIsAtItsOwnPosition() {
        Bench.gapless = false
        play(Player.VolumeMode.AUTO, -30.0)
        until("la posición de la primera") { player.positionSeconds() == 1.0 }
        val slow = slowDac()
        player.playIndex(1)
        until("la orden") { Bench.orders == 2 }
        assertEquals(1, player.index)
        assertEquals(0.0, player.positionSeconds(), 0.0)   // lo que guarda la sesión si se pausa ahora
        player.pause()
        slow.countDown()
    }

    // ---------------------------------------------- interrupciones y avisos

    @Test fun playDeniedDuringACallResumesWhenItEnds() {
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusAnswer(false)
        player.play()
        settle()
        assertTrue(player.paused)
        assertEquals(context.getString(app.nimbeat.R.string.pl_focus_denied), player.message)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        until("sigue sola") { Bench.sounding }
        assertFalse(player.paused)
        assertEquals(null, player.message)
        // Una pausa a mano durante la llamada manda.
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        player.play()
        player.pause()
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        settle()
        assertTrue(player.paused && !Bench.sounding)
        // Y el ajuste también.
        focusAnswer(true)
        player.play()
        player.changeResumeAfterInterruption(false)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusAnswer(false)
        player.play()
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        settle()
        assertTrue(player.paused && !Bench.sounding)
    }

    @Test fun interruptionWhileWaitingForTheFirstVolumeResumes() {
        val slow = playWithSlowDac(-30.0)
        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        slow.countDown()
        settle()
        assertTrue(player.paused)
        silent("sonó durante la interrupción")
        focusChange(AudioManager.AUDIOFOCUS_GAIN)
        until("sigue sola") { Bench.sounding }
        assertEquals(Sound("usb", 1.0, Bench.db, true), Bench.sounds.single())
    }

    @Test fun refusalNoticeGoesAwayWhenItSounds() {
        Bench.accepts = false
        play(Player.VolumeMode.AUTO, -30.0)
        settle()
        player.selectVolumeMode(Player.VolumeMode.SOFTWARE)
        assertEquals(context.getString(app.nimbeat.R.string.pl_volume_refused), player.message)
        player.play()
        until("música") { Bench.sounding }
        assertEquals(null, player.message)
        // Un aviso de otra cosa se queda.
        player.pause()
        player.notify("otro aviso")
        player.play()
        assertEquals("otro aviso", player.message)
    }

    // ---------------------------------------------- al azar

    /**
     * Acciones al azar con semillas fijas y un DAC que a veces tarda. En cada momento en que empieza a salir música: no va
     * más fuerte que lo pedido, hay foco y la última orden no fue Pausa ni Detener. Al final, si lo último fue Reproducir,
     * suena. En las semillas pares el DAC además rechaza y Android niega el foco: ahí basta con que Reproducir la recupere.
     */
    @Test fun randomOrdersNeverBreakTheRule() = (1..FUZZ_SEEDS).forEach(::randomOrders)

    private fun randomOrders(seed: Int) {
        Bench.reset()
        focusAnswer(true)
        val rough = seed % 2 == 0
        Bench.dsd = seed % 4 >= 2   // en DSD, cambiar el modo de volumen reabre la salida
        val r = java.util.Random(seed.toLong())
        val done = mutableListOf<String>()
        val bad = mutableListOf<String>()
        var play = true           // la última orden de la persona fue Reproducir o elegir canción
        var taken = false         // después de esa orden, otra app se quedó con el sonido
        play(Player.VolumeMode.AUTO, -30.0)
        until("música") { Bench.sounding }
        player.cycleRepeat()   // la cola no termina
        Bench.onSound = { s ->
            val total = s.gain * (s.db?.let { Math.pow(10.0, it / 20) } ?: 1.0)
            val asked = Player.gainOf(player.exclusiveVolume)
            if (total > asked * 1.001 + 1e-9 || !s.focus || !play) bad += "$s, pedido $asked, play=$play"
        }
        fun ordered(p: Boolean) { play = p; taken = false }
        repeat(40) {
            when (r.nextInt(if (rough) 22 else 20)) {
                0, 1 -> { done += "pausa"; ordered(false); player.pause() }
                2, 3 -> { done += "reproducir"; ordered(true); player.play() }
                4, 5 -> { val v = r.nextInt(31) / 30f; done += "barra $v"; player.setVolume(v) }
                6 -> { done += "salto"; ordered(true); player.playIndex(r.nextInt(3)) }
                7 -> { done += "detener"; ordered(false); player.stop() }
                8 -> { done += "interrupción"; focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) }
                9 -> { done += "vuelve el foco"; if (!Bench.focus && !taken) focusChange(AudioManager.AUDIOFOCUS_GAIN) }
                10 -> { done += "DAC"; Bench.wait = Bench.wait?.let { it.countDown(); null } ?: CountDownLatch(1) }
                11 -> { done += "formato"; Bench.gapless = !Bench.gapless }
                12 -> if (r.nextInt(3) == 0) { done += "otra app"; taken = true; focusChange(AudioManager.AUDIOFOCUS_LOSS) }
                    else { val m = Player.VolumeMode.entries[r.nextInt(3)]; done += m.name; player.selectVolumeMode(m) }
                13, 14 -> { done += "canción"; ordered(true); player.setQueue(if (r.nextBoolean()) tracks else tracks.reversed(), r.nextInt(3)) }
                15 -> { done += "salida"; player.selectOutput(if (player.output == Player.Output.AUTO) Player.Output.EXCLUSIVE else Player.Output.AUTO) }
                16 -> { val c = r.nextInt(4) - 1; done += "reloj $c"; player.selectClock(c) }
                17 -> { done += "reapertura"; reopenings.last().second() }
                18 -> if (Bench.sounding) { done += "fin de pista"; Bench.usbEnded = true }
                19 -> if (play) { done += "mover"; player.seek(5.0) }
                20 -> { Bench.accepts = !Bench.accepts; done += "acepta ${Bench.accepts}" }
                21 -> { val g = r.nextBoolean(); done += "foco $g"; focusAnswer(g) }
            }
            repeat(r.nextInt(4)) { idle(); Thread.sleep(1) }
        }
        Bench.wait?.countDown(); Bench.wait = null; Bench.accepts = true; focusAnswer(true)
        val what = "semilla $seed: $done"
        if (!Bench.focus && !taken) focusChange(AudioManager.AUDIOFOCUS_GAIN)
        if (rough || taken || !play) {
            drained()
            if (!play) assertFalse("suena tras una pausa · $what", Bench.sounding || player.playing && !player.paused)
            done += "reproducir al final"
            ordered(true)
            player.play()
        }
        until("música · $what") { Bench.sounding && !player.paused && player.playing }
        drained()
        assertTrue("$bad · $what", bad.isEmpty() && Bench.sounding)
        player.cancelBackgroundWorkForTest()
    }

    private companion object { const val FUZZ_SEEDS = 24 }
}
