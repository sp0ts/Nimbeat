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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reproductor provisional de la fase 1: una cola de archivos del teléfono, tres salidas (D-27 y D-22),
 * gapless (D-13), seek, pausa y la ruta de señal (D-73). El modo Automático y el volumen llegan en la 1c;
 * la sesión multimedia (reproducción en segundo plano) en la 1d.
 *
 * El id de pista que se le da al motor es la posición en la cola.
 */
class Player(private val context: Context) {
    enum class Output(val label: String, val hint: String) {
        EXCLUSIVE("Exclusivo", "USB directo al DAC. Bit-perfect, DSD nativo y DoP. Mientras Nimbeat lo tenga, las otras apps suenan por el teléfono."),
        SHARED("Compartido", "Por Android, pidiendo al DAC la frecuencia y resolución del archivo para evitar el remuestreo. El DAC sigue disponible para otras apps."),
        SYSTEM("Sistema", "La salida que elija Android: altavoz, audífonos o Bluetooth. Android mezcla y puede remuestrear."),
    }

    enum class DsdPref(val label: String) { AUTO("Automático"), DOP("DoP"), NATIVE("Nativo") }
    /** Prueba de diagnóstico: bits que se piden a Android en Compartido (mezclador y AAudio). */
    enum class SharedBits(val label: String) { AUTO("Auto"), B16("16"), B24("24"), B32("32") }

    enum class Level(val label: String, val tone: Tone) {
        PATH_BIT_PERFECT("Ruta bit-perfect", Tone.GOOD),
        BIT_PERFECT_REQUESTED("Bit-perfect solicitado", Tone.GOOD),
        NO_RESAMPLING("Sin remuestreo", Tone.GOOD),
        RESAMPLED("Android remuestrea", Tone.WARN),
        RATE_MISMATCH("El DAC no confirmó la frecuencia", Tone.WARN),
        MIXED("Mezclado por Android", Tone.NEUTRAL),
    }

    enum class Tone { GOOD, WARN, NEUTRAL }

    data class Track(val uri: Uri, val name: String, val folder: String)

    data class Source(
        val codec: String, val dsd: Boolean, val sampleRate: Int, val channels: Int, val bits: Int,
        val seconds: Double, val lossless: Boolean, val floatSource: Boolean, val bitrate: Int, val dsdMultiple: Int,
    )

    data class Stage(val title: String, val detail: String)

    data class Path(val level: Level?, val note: String?, val stages: List<Stage>)

    data class Live(val position: Double, val duration: Double, val underruns: Long, val xruns: Int, val line: String)

    // Estado observable por la pantalla.
    val queue = mutableStateListOf<Track>()
    var index by mutableStateOf(-1); private set
    var source by mutableStateOf<Source?>(null); private set
    var output by mutableStateOf(Output.EXCLUSIVE); private set
    var dsdPref by mutableStateOf(DsdPref.AUTO)
    var sharedBits by mutableStateOf(SharedBits.AUTO); private set
    var playing by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var dacName by mutableStateOf<String?>(null); private set
    var path by mutableStateOf<Path?>(null); private set
    var live by mutableStateOf<Live?>(null); private set
    var gaplessNext by mutableStateOf<Boolean?>(null); private set
    var warning by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    val log = mutableStateListOf<String>()

    val current: Track? get() = queue.getOrNull(index)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ops = Mutex()   // una operación del motor a la vez (abrir, saltar, avanzar)
    private val engine = NativeEngine()
    private val usb = UsbDac(context)
    private val am = context.getSystemService(AudioManager::class.java)
    private val mixer = AndroidMixer(am)
    private val formats = HashMap<Int, Source>()
    private var usbReport: JSONObject? = null
    private var playingOutput: Output? = null
    private var poll: Job? = null
    private var outputStartedAt = 0L
    private var stallWarned = false
    private var releasedDac = false   // el DAC se usó en exclusivo y no se reconectó: Android no lo usará (D-27)
    private var nextQueuedFor = -1    // pista del decodificador para la que ya se entregó la siguiente
    private var queueing = false
    private var jumpTarget = -1       // tras un salto, se ignora la pista anterior hasta que la salida llegue a esta
    // Datos de la salida abierta, para rehacer la ruta de señal cuando cambia la pista sin reabrirla.
    private var lastWire: JSONObject? = null
    private var lastUsb: JSONObject? = null
    private var lastAaudio: JSONObject? = null
    private var lastMix: AndroidMixer.Outcome? = null

    init { registerListeners() }

    // ---------------------------------------------------------------- cola

    fun setQueue(tracks: List<Track>, start: Int = 0) {
        if (tracks.isEmpty()) { message = "No encontré archivos de audio ahí."; return }
        scope.launch {
            ops.withLock { stopLocked() }
            queue.clear()
            queue.addAll(tracks)
            formats.clear()
            add("Cola", "${tracks.size} pistas" + (tracks.firstOrNull()?.folder?.let { " · $it" } ?: ""))
            playIndex(start)
        }
    }

    fun loadFiles(uris: List<Uri>) = setQueue(uris.map { Track(it, displayName(it), "") })

    fun loadFolder(tree: Uri) {
        scope.launch {
            busy = true
            val tracks = try { withContext(Dispatchers.IO) { FolderScanner.scan(context, tree) } } finally { busy = false }
            setQueue(tracks)
        }
    }

    private fun displayName(u: Uri): String =
        runCatching {
            context.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "archivo"

    // ---------------------------------------------------------------- controles

    fun playIndex(i: Int) {
        if (i !in queue.indices) return
        scope.launch {
            ops.withLock {
                message = null
                setPausedState(false)
                // Si ya suena y el formato cabe, se cambia de pista sin cerrar la salida.
                if (playing) {
                    val r = withContext(Dispatchers.IO) { withFd(queue[i].uri) { JSONObject(engine.jump(it, i)) } }
                    if (r != null && r.optBoolean("gapless")) {
                        val src = parseSource(r)
                        formats[i] = src
                        jumpTarget = i
                        index = i
                        source = src
                        path = buildPath(src)
                        nextQueuedFor = -1
                        gaplessNext = null
                        add("Salto a la pista ${i + 1}", "${queue[i].name} · sin cerrar la salida")
                        return@withLock
                    }
                }
                fullStart(i, 0.0)
            }
        }
    }

    fun next() { if (index + 1 < queue.size) playIndex(index + 1) }

    fun previous() {
        if ((live?.position ?: 0.0) > 3.0 || index == 0) seek(0.0) else playIndex(index - 1)
    }

    fun togglePause() {
        if (!playing) { if (index >= 0) playIndex(index); return }
        setPausedState(!paused)
    }

    private fun setPausedState(p: Boolean) {
        paused = p
        engine.setPaused(p)
    }

    fun seek(seconds: Double) {
        val i = index
        if (i < 0) return
        scope.launch {
            ops.withLock {
                if (playing && engine.seek(i, seconds)) {
                    // Si la siguiente ya estaba encadenada, el motor volvió a esta pista: hay que volver a entregarla.
                    nextQueuedFor = -1
                    return@withLock
                }
                fullStart(i, seconds)
            }
        }
    }

    fun stop() {
        scope.launch { ops.withLock { stopLocked() } }
    }

    private fun stopLocked() {
        poll?.cancel()
        poll = null
        engine.stop()
        if (playing) add("Detenido", liveSummary())
        playing = false
        playingOutput = null
        setPausedState(false)
    }

    // ---------------------------------------------------------------- salida

    fun selectOutput(o: Output) {
        if (o == output) return
        val wasPlaying = playing
        val at = live?.position ?: 0.0
        scope.launch {
            ops.withLock {
                stopLocked()
                if (output == Output.EXCLUSIVE && o != Output.EXCLUSIVE) releaseDac("cambio a ${o.label}")
                if (o == Output.SYSTEM) mixer.clear()
                output = o
                warning = if (o == Output.SHARED && releasedDac)
                    "Nimbeat usó el DAC en exclusivo: para que Android vuelva a usarlo, desconecta y vuelve a conectar el cable." else null
                warning?.let { add("Aviso", it) }
                if (wasPlaying && index >= 0) fullStart(index, at)
            }
        }
    }

    /** Cambia los bits de Compartido y, si está sonando ahí, reabre la salida en el mismo punto. */
    fun selectSharedBits(b: SharedBits) {
        if (b == sharedBits) return
        sharedBits = b
        add("Bits en Compartido", b.label)
        if (!playing || playingOutput != Output.SHARED || index < 0) return
        val at = live?.position ?: 0.0
        scope.launch { ops.withLock { stopLocked(); fullStart(index, at) } }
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

    // ---------------------------------------------------------------- arranque

    /** Abre la pista [i] desde cero, la lleva a [at] segundos y abre la salida. Con [ops] tomado. */
    private suspend fun fullStart(i: Int, at: Double) {
        busy = true
        try {
            poll?.cancel()
            poll = null
            playing = false
            jumpTarget = -1
            val t = queue[i]
            val info = withContext(Dispatchers.IO) { withFd(t.uri) { JSONObject(engine.openFile(it, i)) } }
                ?: JSONObject().put("error", "Android no entregó el archivo")
            if (info.has("error")) {
                fail("No se pudo abrir \"${t.name}\": ${info.getString("error")}")
                return
            }
            val src = parseSource(info)
            formats[i] = src
            index = i
            source = src
            add("Pista ${i + 1}: ${t.name}", info.toString(2))
            if (at > 0) engine.seek(i, at)
            startOutput(src)
        } finally { busy = false }
    }

    /** Prepara el motor para la pista actual y abre la salida elegida. Con [ops] tomado. */
    private suspend fun startOutput(src: Source): Boolean {
        nextQueuedFor = -1
        gaplessNext = null
        val ok = when (output) {
            Output.EXCLUSIVE -> startExclusive(src)
            Output.SHARED -> startAndroid(src, shared = true)
            Output.SYSTEM -> startAndroid(src, shared = false)
        }
        if (ok) queueNext(index)
        return ok
    }

    private suspend fun startExclusive(src: Source): Boolean {
        attachDac()?.let { fail(it); return false }
        val nativeDsd = when (dsdPref) {
            DsdPref.NATIVE -> true
            DsdPref.DOP -> false
            DsdPref.AUTO -> dacHasRawDsd()   // D-28: nativo si el DAC lo anuncia; si no, DoP
        }
        val mode = if (nativeDsd) NativeEngine.DsdMode.NATIVE_MSB_FIRST else NativeEngine.DsdMode.DOP
        val w = prepare(mode) ?: return false
        val r = withContext(Dispatchers.IO) { JSONObject(engine.usbStart()) }
        if (r.has("error")) {
            engine.stop()
            fail(usbError(r.getString("error")))
            return false
        }
        add("Salida · Exclusivo", "Cable: ${w.toString(2)}\nUSB: ${r.toString(2)}")
        lastWire = w; lastUsb = r; lastAaudio = null; lastMix = null
        began(Output.EXCLUSIVE)
        path = buildPath(src)
        return true
    }

    private suspend fun startAndroid(src: Source, shared: Boolean): Boolean {
        if (src.dsd) { fail("El DSD por la salida de Android llega en la parte 1c (se convertirá a PCM). Por ahora usa Exclusivo."); return false }
        val w = prepare(NativeEngine.DsdMode.DOP) ?: return false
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
                return false
            }
            deviceId = dev.id
            // Las fuentes en float (MP3, AAC, Opus, Vorbis) tienen 24 bits de precisión: con 24 bits basta.
            container = when (sharedBits) {
                SharedBits.AUTO -> AndroidMixer.containerFor(if (src.floatSource) 24 else w.getInt("validBits"))
                SharedBits.B16 -> NativeEngine.Container.S16
                SharedBits.B24 -> AndroidMixer.containerFor(24)
                SharedBits.B32 -> AndroidMixer.containerFor(32)
            }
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
            return false
        }
        add("Salida · ${if (shared) "Compartido" else "Sistema"}", "Cable: ${w.toString(2)}\nAAudio: ${r.toString(2)}")
        lastWire = w; lastUsb = null; lastAaudio = r; lastMix = outcome
        began(if (shared) Output.SHARED else Output.SYSTEM)
        path = buildPath(src)
        volumeNote()
        return true
    }

    private suspend fun prepare(mode: NativeEngine.DsdMode): JSONObject? {
        val w = withContext(Dispatchers.IO) { JSONObject(engine.prepare(mode)) }
        if (w.has("error")) { fail(w.getString("error")); return null }
        return w
    }

    private fun began(o: Output) {
        playingOutput = o
        playing = true
        engine.setPaused(paused)
        outputStartedAt = System.currentTimeMillis()
        stallWarned = false
        poll?.cancel()
        poll = scope.launch { pollStats() }
    }

    /** Entrega al motor la pista que sigue a [after] para encadenarla sin pausa (D-13). */
    private suspend fun queueNext(after: Int) {
        val n = after + 1
        nextQueuedFor = after
        if (n !in queue.indices) { gaplessNext = null; return }
        val r = withContext(Dispatchers.IO) { withFd(queue[n].uri) { JSONObject(engine.setNext(it, n)) } }
        if (r == null || r.has("error")) {
            add("Siguiente pista", "No se pudo abrir \"${queue[n].name}\": ${r?.optString("error") ?: "sin acceso"}")
            gaplessNext = null
            return
        }
        formats[n] = parseSource(r)
        gaplessNext = r.optBoolean("gapless")
    }

    // Termina la pista en un cambio de formato (o la cola): pasa a la siguiente reabriendo la salida.
    private suspend fun onOutputEnded(hasNext: Boolean) {
        ops.withLock {
            poll?.cancel()
            poll = null
            playing = false
            val n = index + 1
            if (!hasNext || n !in queue.indices) {
                add("Fin de la cola", liveSummary())
                engine.stop()
                playingOutput = null
                return@withLock
            }
            add("Cambio de formato", "La pista ${n + 1} tiene otro formato de cable: se reabre la salida.")
            val info = withContext(Dispatchers.IO) { JSONObject(engine.advance()) }
            if (info.has("error")) { fullStart(n, 0.0); return@withLock }
            val src = parseSource(info)
            formats[n] = src
            index = n
            source = src
            busy = true
            try { startOutput(src) } finally { busy = false }
        }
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

    private fun <T> withFd(u: Uri, block: (Int) -> T): T? =
        runCatching { context.contentResolver.openFileDescriptor(u, "r")?.use { block(it.fd) } }.getOrNull()   // el motor duplica el fd

    private fun parseSource(info: JSONObject) = Source(
        codec = info.getString("codec"), dsd = info.getString("kind") == "DSD",
        sampleRate = info.getInt("sampleRate"), channels = info.getInt("channels"), bits = info.getInt("bits"),
        seconds = info.getDouble("seconds"), lossless = info.optBoolean("lossless", true),
        floatSource = info.optBoolean("floatSource"), bitrate = info.optInt("bitrate"),
        dsdMultiple = info.optInt("dsdMultiple"),
    )

    // ---------------------------------------------------------------- estadísticas en vivo

    private suspend fun pollStats() {
        while (scope.isActive && playing) {
            val s = JSONObject(withContext(Dispatchers.IO) { engine.stats() })
            val e = s.getJSONObject("engine")
            val out = playingOutput
            val sb = StringBuilder()
            var xruns = 0
            var ended = false
            if (out == Output.EXCLUSIVE) {
                val u = s.optJSONObject("usb")
                if (u != null && u.has("alt")) {
                    sb.append("USB ${u.optString("mode")} · alt ${u.optInt("alt")} · ${u.optInt("bits")} bit en ${u.optInt("subslot")} bytes\n")
                    sb.append("Frecuencia: pedida ${u.optInt("wireRate")} · confirmada ${u.optInt("confirmedRate")} · medida %.1f Hz\n".format(u.optDouble("measuredRate", 0.0)))
                    sb.append("Feedback ${if (u.optBoolean("asyncFeedback")) "asíncrono" else "no"} · ok ${u.optLong("feedbackPackets")} · URB con error ${u.optLong("urbErrors")}")
                }
                if (u != null && u.has("error")) {
                    fail(usbError(u.getString("error")))
                    ops.withLock { stopLocked() }
                    return
                }
                ended = u != null && !u.optBoolean("running", true)
            } else {
                val a = s.optJSONObject("android")
                if (a != null) {
                    xruns = a.optInt("xruns")
                    sb.append("AAudio ${a.optInt("sampleRate")} Hz ${a.optString("format")} · dispositivo ${a.optInt("deviceId")} · ráfaga ${a.optInt("framesPerBurst")} · búfer ${a.optInt("bufferFrames")} · xruns $xruns")
                    if (a.optBoolean("disconnected")) {
                        fail("La salida de Android se desconectó. Reproducción detenida.")
                        ops.withLock { stopLocked() }
                        return
                    }
                    if (a.optBoolean("finished") || (!a.optBoolean("running") && e.optBoolean("finished"))) {
                        delay(300)   // deja sonar lo que queda en el búfer de Android antes de cerrar la salida
                        ended = true
                    }
                    // Audio atascado: Android consume mucho más lento que el tiempo real (DAC sin sonido, D-27).
                    val elapsed = (System.currentTimeMillis() - outputStartedAt) / 1000.0
                    val consumed = a.optLong("framesPlayed").toDouble() / a.optInt("sampleRate", 1).coerceAtLeast(1)
                    if (out == Output.SHARED && !stallWarned && elapsed >= 4.0 && consumed < elapsed * 0.6) {
                        stallWarned = true
                        warning = "El audio está atascado: Android no le está entregando sonido al DAC. Desconecta y vuelve a conectar el cable."
                        add("⚠ Audio atascado", "Android avanzó %.1f s en %.1f s".format(consumed, elapsed))
                    }
                }
            }
            val underruns = e.getLong("underruns")
            sb.append("\nMotor: silencios $underruns · cola ${e.getLong("buffered")} frames" + if (e.optBoolean("paused")) " · en pausa" else "")
            // Pista que suena según la salida (D-11): puede cambiar sin reabrir nada (gapless).
            val playingTrack = e.optInt("trackId", index)
            if (jumpTarget >= 0 && playingTrack == jumpTarget) jumpTarget = -1
            if (jumpTarget < 0 && playingTrack != index && playingTrack in queue.indices) {
                add("Gapless → pista ${playingTrack + 1}", queue[playingTrack].name)
                index = playingTrack
                formats[playingTrack]?.let { source = it; path = buildPath(it) }
            }
            live = Live(e.optDouble("position"), e.optDouble("duration"), underruns, xruns, sb.toString())
            // En cuanto el decodificador pasa a la pista siguiente, se le entrega la que viene después.
            val decoderTrack = e.optInt("decoderTrack", index)
            if (!e.optBoolean("hasNext") && nextQueuedFor != decoderTrack && !queueing && !ended) {
                queueing = true
                scope.launch { try { ops.withLock { if (playing) queueNext(decoderTrack) } } finally { queueing = false } }
            }
            if (ended) {
                val hasNext = e.optBoolean("hasNext")
                scope.launch { onOutputEnded(hasNext) }
                return
            }
            delay(250)
        }
    }

    private fun liveSummary(): String = live?.let { "%s de %s\n%s".format(time(it.position), time(it.duration), it.line) } ?: ""

    private fun volumeNote() {
        val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (v < max) {
            warning = "El volumen de Android está al ${v * 100 / max.coerceAtLeast(1)} %. Para la mejor calidad, súbelo al 100 % y controla el volumen con el DAC."
            add("Aviso", warning!!)
        } else if (!stallWarned) warning = null
    }

    // ---------------------------------------------------------------- ruta de señal (D-73)

    private fun buildPath(src: Source): Path? {
        val w = lastWire ?: return null
        val stages = mutableListOf<Stage>()
        stages += Stage("Origen", "${src.codec} · " + if (src.dsd) "DSD${src.dsdMultiple} (${khz(src.sampleRate)})" else
            "${src.bits} bit / ${khz(src.sampleRate)}" + (if (src.lossless) " · sin pérdida" else " · con pérdida, ${src.bitrate / 1000} kbps"))
        stages += Stage("Decodificador", when {
            src.dsd -> "Lector DSD de Nimbeat"
            else -> "FFmpeg" + (if (src.floatSource) " (decodifica en float; se entrega en 32 bit sin recortar)" else "") +
                (if (src.channels == 1) " · mono duplicado a estéreo" else "")
        })
        val wRate = w.getInt("sampleRate")
        val wBits = w.getInt("validBits")
        stages += Stage("Motor", when {
            w.optBoolean("dop") -> "DoP: DSD empaquetado en PCM 24 bit / ${khz(wRate)}"
            w.optBoolean("nativeDsd") -> "DSD nativo, palabras de 32 bit a ${khz(wRate)}"
            else -> "PCM $wBits bit / ${khz(wRate)} · sin DSP" +
                (if (!src.floatSource && src.bits < wBits) " · la pista de ${src.bits} bit va dentro del cable de $wBits (relleno con ceros, sin alterar)" else "")
        })
        val level: Level
        var note: String? = null
        val usbStats = lastUsb
        if (usbStats != null) {
            val confirmed = usbStats.optInt("confirmedRate")
            stages += Stage("Salida", "USB directo a $dacName · ${usbStats.optString("mode")} · ${usbStats.optInt("bits")} bit" +
                (if (confirmed > 0) " · el DAC confirmó ${khz(confirmed)}" else ""))
            level = if (confirmed == 0 || confirmed == wRate) Level.PATH_BIT_PERFECT else Level.RATE_MISMATCH
            if (level == Level.PATH_BIT_PERFECT && w.optBoolean("dop")) note = "Si el DAC muestra DSD, el DoP llegó intacto."
        } else {
            val a = lastAaudio
            val actual = a?.optInt("sampleRate") ?: 0
            val fmt = a?.optString("format") ?: ""
            val mix = lastMix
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
                if (playing && playingOutput == Output.EXCLUSIVE) fail("Se desconectó el DAC.")
                scope.launch {
                    ops.withLock {
                        if (playingOutput == Output.EXCLUSIVE) stopLocked()
                        engine.usbDetach()
                        usb.close()
                        dacName = null
                        usbReport = null
                    }
                }
            }
            releasedDac = false   // al reconectar el cable, Android vuelve a ver el DAC
            if (output == Output.SHARED) warning = null
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // La salida de Android se desconectó (DAC o audífonos): se detiene para no seguir por el altavoz.
            if (playing && playingOutput != Output.EXCLUSIVE) {
                fail("La salida de audio se desconectó.")
                stop()
            }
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
        poll?.cancel()
        engine.stop()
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
        appendLine("Salida elegida: ${output.label}" + (dacName?.let { " · DAC en exclusivo: $it" } ?: "") + (if (output == Output.SHARED) " · bits: ${sharedBits.label}" else ""))
        current?.let { appendLine("Pista ${index + 1} de ${queue.size}: ${it.name}") }
        path?.let { p ->
            appendLine("Ruta de señal: ${p.level?.label ?: "-"}" + (p.note?.let { " ($it)" } ?: ""))
            p.stages.forEach { appendLine("  ${it.title}: ${it.detail}") }
        }
        live?.let { appendLine("En vivo: ${liveSummary()}") }
        appendLine()
        append(log.joinToString("\n\n"))
    }

    private fun versionName(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    private fun add(title: String, body: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.add("[$t] $title" + if (body.isBlank()) "" else "\n$body")
        if (log.size > 300) log.removeAt(0)
    }

    companion object {
        fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(Locale("es"), hz / 1000.0)
        fun time(s: Double): String {
            val t = s.toLong().coerceAtLeast(0)
            return "%d:%02d".format(t / 60, t % 60)
        }
    }
}
