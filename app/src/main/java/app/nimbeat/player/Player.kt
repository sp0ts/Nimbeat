package app.nimbeat.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.nimbeat.engine.AndroidMixer
import app.nimbeat.engine.NativeEngine
import app.nimbeat.engine.UsbDac
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reproductor provisional de la fase 1a: un archivo, tres salidas (D-27 y D-22) y la ruta de señal (D-73).
 * La cola, el gapless y el seek llegan en la 1b; el modo Automático y el volumen en la 1c.
 */
class Player(private val context: Context) {
    enum class Output(val label: String, val hint: String) {
        EXCLUSIVE("Exclusivo", "USB directo al DAC. Bit-perfect, DSD nativo y DoP. Mientras Nimbeat lo tenga, las otras apps suenan por el teléfono."),
        SHARED("Compartido", "Por Android, pidiendo al DAC la frecuencia y resolución del archivo para evitar el remuestreo. El DAC sigue disponible para otras apps."),
        SYSTEM("Sistema", "La salida que elija Android: altavoz, audífonos o Bluetooth. Android mezcla y puede remuestrear."),
    }

    enum class DsdPref(val label: String) { AUTO("Automático"), DOP("DoP"), NATIVE("Nativo") }

    enum class Level(val label: String, val tone: Tone) {
        PATH_BIT_PERFECT("Ruta bit-perfect", Tone.GOOD),
        BIT_PERFECT_REQUESTED("Bit-perfect solicitado", Tone.GOOD),
        NO_RESAMPLING("Sin remuestreo", Tone.GOOD),
        RESAMPLED("Android remuestrea", Tone.WARN),
        RATE_MISMATCH("El DAC no confirmó la frecuencia", Tone.WARN),
        MIXED("Mezclado por Android", Tone.NEUTRAL),
    }

    enum class Tone { GOOD, WARN, NEUTRAL }

    data class Source(
        val name: String, val codec: String, val dsd: Boolean, val sampleRate: Int, val channels: Int, val bits: Int,
        val seconds: Double, val lossless: Boolean, val floatSource: Boolean, val bitrate: Int, val dsdMultiple: Int,
    )

    data class Stage(val title: String, val detail: String)

    data class Path(val level: Level?, val note: String?, val stages: List<Stage>)

    data class Live(val played: Double, val underruns: Long, val xruns: Int, val line: String)

    // Estado observable por la pantalla.
    var source by mutableStateOf<Source?>(null); private set
    var output by mutableStateOf(Output.EXCLUSIVE); private set
    var dsdPref by mutableStateOf(DsdPref.AUTO)
    var playing by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var dacName by mutableStateOf<String?>(null); private set
    var path by mutableStateOf<Path?>(null); private set
    var live by mutableStateOf<Live?>(null); private set
    var warning by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    val log = mutableStateListOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine = NativeEngine()
    private val usb = UsbDac(context)
    private val am = context.getSystemService(AudioManager::class.java)
    private val mixer = AndroidMixer(am)
    private var uri: Uri? = null
    private var usbReport: JSONObject? = null
    private var playingOutput: Output? = null
    private var wire: JSONObject? = null
    private var poll: Job? = null
    private var startedAt = 0L
    private var stallWarned = false
    private var releasedDac = false   // el DAC se usó en exclusivo y no se reconectó: Android no lo usará (D-27)

    init { registerListeners() }

    // ---------------------------------------------------------------- archivo

    fun open(newUri: Uri) {
        stop()
        scope.launch {
            busy = true
            try {
                val name = displayName(newUri)
                val info = withContext(Dispatchers.IO) { openEngine(newUri) }
                if (info.has("error")) {
                    message = "No se pudo abrir \"$name\": ${info.getString("error")}"
                    add("Archivo: $name", info.getString("error"))
                    return@launch
                }
                uri = newUri
                source = Source(
                    name = name, codec = info.getString("codec"), dsd = info.getString("kind") == "DSD",
                    sampleRate = info.getInt("sampleRate"), channels = info.getInt("channels"), bits = info.getInt("bits"),
                    seconds = info.getDouble("seconds"), lossless = info.optBoolean("lossless", true),
                    floatSource = info.optBoolean("floatSource"), bitrate = info.optInt("bitrate"),
                    dsdMultiple = info.optInt("dsdMultiple"),
                )
                path = null; live = null; message = null
                add("Archivo: $name", info.toString(2))
            } finally { busy = false }
        }
    }

    private fun openEngine(u: Uri): JSONObject =
        context.contentResolver.openFileDescriptor(u, "r")?.use { JSONObject(engine.openFile(it.fd)) }   // el motor duplica el fd
            ?: JSONObject().put("error", "Android no entregó el archivo")

    private fun displayName(u: Uri): String =
        runCatching {
            context.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "archivo"

    // ---------------------------------------------------------------- salida

    fun selectOutput(o: Output) {
        if (o == output) return
        stop()
        if (output == Output.EXCLUSIVE && o != Output.EXCLUSIVE) releaseDac("cambio a ${o.label}")
        if (o == Output.SYSTEM) mixer.clear()
        output = o
        warning = if (o == Output.SHARED && releasedDac)
            "Nimbeat usó el DAC en exclusivo: para que Android vuelva a usarlo, desconecta y vuelve a conectar el cable." else null
    }

    private fun releaseDac(why: String) {
        if (dacName == null) return
        engine.stop()
        engine.usbDetach()
        val r = usb.releaseToSystem(engine::usbReconnectKernel)
        add("DAC liberado ($why)", r)
        dacName = null
        usbReport = null
        releasedDac = true
    }

    /** Toma el DAC en modo exclusivo (pide permiso si hace falta). */
    private suspend fun attachDac(): String? {
        if (dacName != null && usb.device != null) return null
        val dev = usb.findAudioDevices().firstOrNull() ?: return "No hay un DAC USB conectado."
        if (!usb.requestPermission(dev)) return "Sin permiso para usar el DAC USB."
        engine.usbDetach()
        val opened = usb.open(dev) ?: return "Android no dejó abrir el DAC USB."
        val report = JSONObject(engine.usbAttach(opened.first, opened.second))
        usbReport = report
        dacName = listOfNotNull(dev.manufacturerName, dev.productName).joinToString(" ").ifBlank { usb.describe(dev) }
        add("DAC USB: ${usb.describe(dev)}", report.toString(2))
        return null
    }

    private fun usbDacDevice(): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull(AndroidMixer::isUsb)

    // ---------------------------------------------------------------- reproducción

    fun play() {
        val u = uri ?: return
        val src = source ?: return
        if (playing || busy) return
        scope.launch {
            busy = true
            message = null
            try {
                // Cada reproducción abre el archivo de nuevo: empieza desde el principio (el seek llega en la 1b).
                val info = withContext(Dispatchers.IO) { openEngine(u) }
                if (info.has("error")) { fail("No se pudo abrir el archivo: ${info.getString("error")}"); return@launch }
                when (output) {
                    Output.EXCLUSIVE -> startExclusive(src)
                    Output.SHARED -> startAndroid(src, shared = true)
                    Output.SYSTEM -> startAndroid(src, shared = false)
                }
            } finally { busy = false }
        }
    }

    private suspend fun startExclusive(src: Source) {
        attachDac()?.let { fail(it); return }
        val nativeDsd = when (dsdPref) {
            DsdPref.NATIVE -> true
            DsdPref.DOP -> false
            DsdPref.AUTO -> dacHasRawDsd()   // nativo si el DAC lo anuncia; si no, DoP
        }
        val mode = if (nativeDsd) NativeEngine.DsdMode.NATIVE_MSB_FIRST else NativeEngine.DsdMode.DOP
        val w = prepare(mode) ?: return
        val r = withContext(Dispatchers.IO) { JSONObject(engine.usbStart()) }
        if (r.has("error")) {
            engine.stop()
            fail(usbError(r.getString("error")))
            return
        }
        add("Reproducir · Exclusivo", "Cable: ${w.toString(2)}\nUSB: ${r.toString(2)}")
        began(Output.EXCLUSIVE)
        path = buildPath(src, w, r, null, null)
    }

    private suspend fun startAndroid(src: Source, shared: Boolean) {
        if (src.dsd) { fail("El DSD por la salida de Android llega en la parte 1c (se convertirá a PCM). Por ahora usa Exclusivo."); return }
        val w = prepare(NativeEngine.DsdMode.DOP) ?: return
        val rate = w.getInt("sampleRate")
        var outcome: AndroidMixer.Outcome? = null
        var deviceId = 0
        val container: NativeEngine.Container
        if (shared) {
            val dev = usbDacDevice()
            if (dev == null) {
                engine.stop()
                fail(if (releasedDac) "Android todavía no ve el DAC: desconecta y vuelve a conectar el cable."
                     else "Android no ve ningún DAC USB. Conéctalo o usa la salida Sistema.")
                return
            }
            deviceId = dev.id
            // Las fuentes en float (MP3, AAC, Opus, Vorbis) tienen 24 bits de precisión: con 24 bits basta.
            container = AndroidMixer.containerFor(if (src.floatSource) 24 else w.getInt("validBits"))
            outcome = withContext(Dispatchers.IO) { mixer.request(dev, rate, 2, container, preferBitPerfect = true) }
            add("Mezclador de Android", "${outcome.result}: ${outcome.detail}\nOfrecidos: ${outcome.offered}")
        } else {
            mixer.clear()
            container = NativeEngine.Container.FLOAT   // D-22: Android mezcla en float de todos modos
        }
        val r = withContext(Dispatchers.IO) { JSONObject(engine.androidStart(deviceId, container)) }
        if (r.has("error")) {
            engine.stop()
            fail("Android no abrió la salida: ${r.getString("error")}")
            return
        }
        add("Reproducir · ${if (shared) "Compartido" else "Sistema"}", "Cable: ${w.toString(2)}\nAAudio: ${r.toString(2)}")
        began(if (shared) Output.SHARED else Output.SYSTEM)
        path = buildPath(src, w, null, r, outcome)
        volumeNote()
    }

    private suspend fun prepare(mode: NativeEngine.DsdMode): JSONObject? {
        val w = withContext(Dispatchers.IO) { JSONObject(engine.prepare(mode)) }
        if (w.has("error")) { fail(w.getString("error")); return null }
        wire = w
        return w
    }

    private fun began(o: Output) {
        playingOutput = o
        playing = true
        startedAt = System.currentTimeMillis()
        stallWarned = false
        live = null
        poll?.cancel()
        poll = scope.launch { pollStats() }
    }

    fun stop() {
        poll?.cancel()
        poll = null
        engine.stop()
        if (playing) add("Detenido", live?.line ?: "")
        playing = false
        playingOutput = null
    }

    private fun finish(why: String) {
        poll?.cancel()
        poll = null
        engine.stop()
        add(why, live?.line ?: "")
        playing = false
        playingOutput = null
    }

    private fun fail(text: String) {
        message = text
        add("Error", text)
    }

    private fun usbError(e: String) = when {
        e.contains("No such device", true) -> "El DAC se desconectó. Vuelve a conectarlo y reproduce de nuevo."
        else -> e
    }

    private fun dacHasRawDsd(): Boolean {
        val alts = usbReport?.optJSONArray("alts") ?: return false
        return (0 until alts.length()).any { alts.getJSONObject(it).optBoolean("rawDsd") }
    }

    // ---------------------------------------------------------------- estadísticas en vivo

    private suspend fun pollStats() {
        while (scope.isActive && playing) {
            val s = JSONObject(withContext(Dispatchers.IO) { engine.stats() })
            val e = s.getJSONObject("engine")
            val rate = e.optInt("wireRate").coerceAtLeast(1)
            val out = playingOutput
            val sb = StringBuilder()
            var played = e.getLong("framesReal").toDouble() / rate
            var xruns = 0
            if (out == Output.EXCLUSIVE) {
                val u = s.optJSONObject("usb")
                if (u != null && u.has("alt")) {
                    sb.append("USB ${u.optString("mode")} · alt ${u.optInt("alt")} · ${u.optInt("bits")} bit en ${u.optInt("subslot")} bytes\n")
                    sb.append("Frecuencia: pedida ${u.optInt("wireRate")} · confirmada ${u.optInt("confirmedRate")} · medida %.1f Hz\n".format(u.optDouble("measuredRate", 0.0)))
                    sb.append("Feedback ${if (u.optBoolean("asyncFeedback")) "asíncrono" else "no"} · URB con error ${u.optLong("urbErrors")}")
                }
                if (u != null && u.has("error")) { fail(usbError(u.getString("error"))); finish("Fin por error USB"); return }
                if (u != null && !u.optBoolean("running", true)) { finish("Fin de reproducción"); return }
            } else {
                val a = s.optJSONObject("android")
                if (a != null) {
                    // AAudio cuenta lo que realmente salió hacia Android: es la posición más fiel.
                    if (a.has("framesPlayed")) played = a.getLong("framesPlayed").toDouble() / a.optInt("sampleRate", rate).coerceAtLeast(1)
                    xruns = a.optInt("xruns")
                    sb.append("AAudio ${a.optInt("sampleRate")} Hz ${a.optString("format")} · dispositivo ${a.optInt("deviceId")} · ráfaga ${a.optInt("framesPerBurst")} · búfer ${a.optInt("bufferFrames")} · xruns $xruns")
                    if (a.optBoolean("disconnected")) {
                        fail("La salida de Android se desconectó. Reproducción detenida.")
                        finish("Salida desconectada"); return
                    }
                    if (a.optBoolean("finished") || (!a.optBoolean("running") && e.optBoolean("finished"))) {
                        delay(300)   // deja sonar lo que queda en el búfer de Android antes de cerrar la salida
                        finish("Fin de reproducción"); return
                    }
                }
                // Audio atascado: Android avanza mucho más lento que el tiempo real (DAC sin sonido, D-27).
                val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
                if (out == Output.SHARED && !stallWarned && elapsed >= 4.0 && played < elapsed * 0.6) {
                    stallWarned = true
                    warning = "El audio está atascado: Android no le está entregando sonido al DAC. Desconecta y vuelve a conectar el cable."
                    add("⚠ Audio atascado", "Avanzó %.1f s en %.1f s".format(played, elapsed))
                }
            }
            val underruns = e.getLong("underruns")
            sb.append("\nMotor: silencios $underruns · cola ${e.getLong("buffered")} frames")
            live = Live(played, underruns, xruns, sb.toString())
            delay(250)
        }
    }

    private fun volumeNote() {
        val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (v < max) warning = "El volumen de Android está al ${v * 100 / max.coerceAtLeast(1)} %. Para la mejor calidad, súbelo al 100 % y controla el volumen con el DAC."
        else if (!stallWarned) warning = null
    }

    // ---------------------------------------------------------------- ruta de señal (D-73)

    private fun buildPath(src: Source, w: JSONObject, usbStats: JSONObject?, aaudio: JSONObject?, mix: AndroidMixer.Outcome?): Path {
        val stages = mutableListOf<Stage>()
        stages += Stage("Origen", "${src.codec} · " + if (src.dsd) "DSD${src.dsdMultiple} (${khz(src.sampleRate)})" else
            "${src.bits} bit / ${khz(src.sampleRate)}" + (if (src.lossless) " · sin pérdida" else " · con pérdida, ${src.bitrate / 1000} kbps"))
        stages += Stage("Decodificador", when {
            src.dsd -> "Lector DSD de Nimbeat"
            else -> "FFmpeg" + (if (src.floatSource) " (decodifica en float; se entrega en 32 bit sin recortar)" else "") +
                (if (src.channels == 1) " · mono duplicado a estéreo" else "")
        })
        val wRate = w.getInt("sampleRate")
        stages += Stage("Motor", when {
            w.optBoolean("dop") -> "DoP: DSD empaquetado en PCM 24 bit / ${khz(wRate)}"
            w.optBoolean("nativeDsd") -> "DSD nativo, palabras de 32 bit a ${khz(wRate)}"
            else -> "PCM ${w.getInt("validBits")} bit / ${khz(wRate)} · sin DSP"
        })
        var level: Level?
        var note: String? = null
        if (usbStats != null) {
            val confirmed = usbStats.optInt("confirmedRate")
            stages += Stage("Salida", "USB directo a $dacName · ${usbStats.optString("mode")} · ${usbStats.optInt("bits")} bit" +
                (if (confirmed > 0) " · el DAC confirmó ${khz(confirmed)}" else ""))
            level = if (confirmed == 0 || confirmed == wRate) Level.PATH_BIT_PERFECT else Level.RATE_MISMATCH
            if (level == Level.PATH_BIT_PERFECT && w.optBoolean("dop")) note = "Si el DAC muestra DSD, el DoP llegó intacto."
        } else {
            val actual = aaudio?.optInt("sampleRate") ?: 0
            val fmt = aaudio?.optString("format") ?: ""
            if (mix != null) {
                stages += Stage("Android", "Mezclador ${mix.detail}")
                stages += Stage("Salida", "DAC USB por Android · AAudio ${khz(actual)} $fmt")
                level = when (mix.result) {
                    AndroidMixer.Result.BIT_PERFECT -> Level.BIT_PERFECT_REQUESTED
                    AndroidMixer.Result.NO_RESAMPLING -> Level.NO_RESAMPLING
                    else -> Level.RESAMPLED
                }
                if (level == Level.NO_RESAMPLING) note = "Android no remuestrea, pero pasa por su mezclador: no es bit-perfect."
                if (level == Level.RESAMPLED) note = mix.detail
            } else {
                stages += Stage("Salida", "Android elige el dispositivo · AAudio ${khz(actual)} $fmt")
                level = Level.MIXED
                note = "Android mezcla con las otras apps y puede remuestrear."
            }
        }
        return Path(level, note, stages)
    }

    // ---------------------------------------------------------------- avisos del sistema

    private val usbDetached = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION")
            val dev = i.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
            if (usb.device?.deviceName == dev.deviceName) {
                if (playing) { fail("Se desconectó el DAC."); finish("DAC desconectado") }
                engine.usbDetach()
                usb.close()
                dacName = null
                usbReport = null
            }
            releasedDac = false   // al reconectar el cable, Android vuelve a ver el DAC
            if (output == Output.SHARED) warning = null
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // La salida de Android se desconectó (DAC o audífonos): se detiene para no seguir por el altavoz.
            if (playing && playingOutput != Output.EXCLUSIVE) { fail("La salida de audio se desconectó."); finish("Salida desconectada") }
        }
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (added.any(AndroidMixer::isUsb)) add("Android ve un DAC USB", added.filter(AndroidMixer::isUsb).joinToString { "${it.productName} (id ${it.id})" })
        }
    }

    private fun registerListeners() {
        ContextCompat.registerReceiver(context, usbDetached, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED), ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_EXPORTED)
        am.registerAudioDeviceCallback(devices, null)
    }

    fun release() {
        stop()
        runCatching { context.unregisterReceiver(usbDetached) }
        runCatching { context.unregisterReceiver(noisy) }
        am.unregisterAudioDeviceCallback(devices)
        mixer.clear()
        engine.usbDetach()
        if (dacName != null) usb.releaseToSystem(engine::usbReconnectKernel) else usb.close()
        engine.close()
        scope.cancel()
    }

    // ---------------------------------------------------------------- informe

    fun report(): String = buildString {
        appendLine("Nimbeat ${versionName()} · informe")
        appendLine("Equipo: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        appendLine("Salida elegida: ${output.label}" + (dacName?.let { " · DAC en exclusivo: $it" } ?: ""))
        path?.let { p ->
            appendLine("Ruta de señal: ${p.level?.label ?: "-"}" + (p.note?.let { " ($it)" } ?: ""))
            p.stages.forEach { appendLine("  ${it.title}: ${it.detail}") }
        }
        live?.let { appendLine("En vivo:\n${it.line}") }
        appendLine()
        append(log.joinToString("\n\n"))
    }

    private fun versionName(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    private fun add(title: String, body: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.add("[$t] $title" + if (body.isBlank()) "" else "\n$body")
        if (log.size > 200) log.removeAt(0)
    }

    companion object {
        fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(Locale("es"), hz / 1000.0)
    }
}
