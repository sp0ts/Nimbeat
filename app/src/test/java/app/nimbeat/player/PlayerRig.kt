package app.nimbeat.player

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import app.nimbeat.player.PlayerStartTest.Bench
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo común a las pruebas del reproductor completo con el motor y el DAC de mentira de [PlayerStartTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es", instrumentedPackages = ["app.nimbeat.engine"],
    shadows = [PlayerStartTest.FakeEngine::class, PlayerStartTest.FakeUsb::class, PlayerStartTest.FakeAudio::class])
abstract class PlayerRig {
    protected val context: Context = RuntimeEnvironment.getApplication()
    protected val am: AudioManager = context.getSystemService(AudioManager::class.java)
    protected lateinit var player: Player

    protected val tracks = songs(3)

    protected fun songs(count: Int) = (1..count).map { n ->
        val f = File.createTempFile("pista$n", ".flac").apply { deleteOnExit() }
        Player.Track(Uri.fromFile(f), "Canción $n", "")
    }

    @Before fun setUpBench() {
        Bench.reset()
        focusAnswer(true)
    }

    @After fun closePlayer() { if (::player.isInitialized) player.cancelBackgroundWorkForTest() }

    protected fun text(id: Int, vararg args: Any): String = context.getString(id, *args)

    protected fun focusAnswer(granted: Boolean) {
        shadowOf(am).setNextFocusRequestResponse(if (granted) AudioManager.AUDIOFOCUS_REQUEST_GRANTED else AudioManager.AUDIOFOCUS_REQUEST_FAILED)
    }

    protected fun focusChange(change: Int) {
        Bench.focus = change == AudioManager.AUDIOFOCUS_GAIN
        val r: AudioFocusRequest = ReflectionHelpers.getField(player, "focusRequest")
        ReflectionHelpers.callInstanceMethod<AudioManager.OnAudioFocusChangeListener>(r, "getOnAudioFocusChangeListener").onAudioFocusChange(change)
    }

    protected fun usbDevice(name: String, product: Int): UsbDevice = Shadow.newInstanceOf(UsbDevice::class.java).also {
        ReflectionHelpers.setField(it, "mName", name)
        ReflectionHelpers.setField(it, "mVendorId", 0x2972)
        ReflectionHelpers.setField(it, "mProductId", product)
        ReflectionHelpers.setField(it, "mProductName", "DAC $product")
    }

    protected fun profile(mode: Player.VolumeMode, volume: Float, output: Player.Output = Player.Output.EXCLUSIVE, product: Int = 1) {
        val o = JSONObject().put("output", output.name).put("volumeMode", mode.name).put("dsdPref", "AUTO").put("volume", volume.toDouble())
        context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().putString("profile:usb:2972:%04x".format(product), o.toString()).commit()
    }

    /** La posición de la barra para esos dB. */
    protected fun bar(db: Double) = (1 + db / Player.RANGE_DB).toFloat()
    protected fun gain(db: Double) = Math.pow(10.0, db / 20)

    protected fun plugDac(name: String = "/dev/bus/usb/001/002", product: Int = 1) = usbDevice(name, product).also { Bench.dac = it }
    /** Se desconecta el cable: el sistema deja de listar el DAC y avisa. */
    protected fun unplugDac(tell: Boolean = true) {
        val old = Bench.dac!!
        Bench.dac = null
        if (tell) tellDetached(old)
    }
    protected fun tellDetached(old: UsbDevice) = context.sendBroadcast(Intent(UsbManager.ACTION_USB_DEVICE_DETACHED).putExtra(UsbManager.EXTRA_DEVICE, old))
    protected fun becomingNoisy() = context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))

    protected fun idle() = shadowOf(Looper.getMainLooper()).idle()
    protected fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    protected fun until(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!cond()) {
            idle()
            pass(50)
            if (System.currentTimeMillis() > end) throw AssertionError("No llegó: $what\n${Bench.calls}\n${player.message}\n${player.log.joinToString("\n")}")
            Thread.sleep(2)
        }
        idle()
    }
    /** Deja pasar lo pendiente sin adelantar el reloj, para afirmar que algo NO ocurre. */
    protected fun settle() = repeat(30) { idle(); Thread.sleep(2) }
    /** Deja pasar [ms] de reloj con el trabajo de otros hilos entre medio. */
    protected fun live(ms: Long) { var left = ms; while (left > 0) { pass(50); Thread.sleep(2); left -= 50 }; idle() }

    protected fun open(queue: List<Player.Track> = tracks, start: Int = 0) {
        player = Player(context)
        player.setQueue(queue, start)
    }
    protected fun playing(queue: List<Player.Track> = tracks, start: Int = 0) {
        open(queue, start)
        until("música") { Bench.sounding && player.playing && !player.busy }
    }
    protected fun drained() {
        settle()
        until("todo atendido") { !ReflectionHelpers.getField<kotlinx.coroutines.sync.Mutex>(player, "ops").isLocked }
        settle()
    }

    /** En ningún momento sonó más fuerte que [db]. */
    protected fun assertNeverLouder(db: Double, since: Int = 0) {
        val worst = Bench.loudness.toList().drop(since).maxByOrNull { it.second } ?: return
        assertTrue("sonó a %.1f dB tras «${worst.first}», pedido $db: ${Bench.loudness.toList().drop(since)}".format(20 * Math.log10(worst.second)),
            worst.second <= gain(db) * 1.001 + 1e-9)
    }
}
