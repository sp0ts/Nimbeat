package app.nimbeat.player

import app.nimbeat.ui.str
import app.nimbeat.R
import androidx.annotation.StringRes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.MediaMetadataRetriever
import android.os.Build
import app.nimbeat.library.CopyMode
import app.nimbeat.library.CopyPolicy
import app.nimbeat.library.db.AnalysisEntity
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.io.ByteArrayOutputStream
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import app.nimbeat.engine.AndroidMixer
import app.nimbeat.engine.DIRECT_RATES
import app.nimbeat.engine.DirectProbe
import app.nimbeat.engine.NativeEngine
import app.nimbeat.engine.UsbDac
import app.nimbeat.remote.MediaServer
import app.nimbeat.remote.Publisher
import app.nimbeat.remote.RemoteDevice
import app.nimbeat.remote.RemoteDevices
import app.nimbeat.remote.RemoteItem
import app.nimbeat.remote.RemoteState
import app.nimbeat.remote.RemoteStatus
import app.nimbeat.remote.Renderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reproductor provisional de la fase 1: una cola de archivos del teléfono, las salidas de D-27 y D-22
 * (Automático, Exclusivo, Compartido, Sistema), gapless (D-13), seek, pausa, volumen (D-26), conversión
 * DSD → PCM y remuestreo en el motor cuando la salida lo necesita (D-30, D-15), y la ruta de señal (D-73).
 * Vive mientras viva el proceso (lo crea [app.nimbeat.NimbeatApp]): la pantalla y la sesión multimedia
 * ([app.nimbeat.playback.PlaybackService], D-16) son dos vistas del mismo reproductor.
 *
 * El id de pista que se le da al motor es la posición en la cola.
 */
class Player(private val context: Context) {
    // Antes que cualquier propiedad: los textos que arma el reproductor salen de los recursos, también sin pantalla.
    init { app.nimbeat.ui.UiText.init(context) }

    enum class Output(@StringRes private val labelId: Int, @StringRes private val shortId: Int, @StringRes private val hintId: Int) {
        AUTO(R.string.output_auto, R.string.output_auto_short, R.string.output_auto_hint),
        EXCLUSIVE(R.string.output_exclusive, R.string.output_exclusive, R.string.output_exclusive_hint),
        SHARED(R.string.output_shared, R.string.output_shared, R.string.output_shared_hint),
        SYSTEM(R.string.output_system, R.string.output_system, R.string.output_system_hint);

        val label: String get() = str(labelId)
        val short: String get() = str(shortId)
        val hint: String get() = str(hintId)
    }

    enum class DsdPref(@StringRes private val labelId: Int) {
        AUTO(R.string.output_auto), DOP(R.string.dsd_dop), NATIVE(R.string.dsd_native);

        val label: String get() = str(labelId)
    }

    /** Volumen en modo exclusivo (D-26). */
    enum class VolumeMode(@StringRes private val labelId: Int, @StringRes private val hintId: Int) {
        AUTO(R.string.output_auto, R.string.volmode_auto_hint),
        DAC(R.string.volmode_dac, R.string.volmode_dac_hint),
        SOFTWARE(R.string.volmode_software, R.string.volmode_software_hint);

        val label: String get() = str(labelId)
        val hint: String get() = str(hintId)
    }

    /** Quién dio una orden, para Diagnóstico (D-344). */
    fun interface By { fun name(): String }

    /** Qué mueve la barra de volumen con la salida actual. */
    enum class VolumeControl { NONE, HARDWARE, SOFTWARE, FIXED, ANDROID, REMOTE }

    enum class Level(@StringRes private val labelId: Int, val tone: Tone) {
        PATH_BIT_PERFECT(R.string.level_path_bp, Tone.GOOD),
        BIT_PERFECT_REQUESTED(R.string.level_bp_requested, Tone.GOOD),
        NO_RESAMPLING(R.string.level_no_resampling, Tone.GOOD),
        RESAMPLED(R.string.level_resampled, Tone.WARN),
        DIGITAL_VOLUME(R.string.level_digital_volume, Tone.GOOD),
        RESAMPLED_NIMBEAT(R.string.level_resampled_nimbeat, Tone.NEUTRAL),
        REDUCED_BITS(R.string.level_reduced_bits, Tone.NEUTRAL),
        DSD_TO_PCM(R.string.level_dsd_to_pcm, Tone.NEUTRAL),
        RATE_MISMATCH(R.string.level_rate_mismatch, Tone.WARN),
        CLOCK_INVALID(R.string.level_clock_invalid, Tone.WARN),
        MIXED(R.string.level_mixed, Tone.NEUTRAL),
        DIRECT(R.string.level_direct, Tone.GOOD),
        REMOTE_ORIGINAL(R.string.level_remote_original, Tone.GOOD),
        REMOTE_PCM(R.string.level_remote_pcm, Tone.GOOD),
        REMOTE_CONVERTED(R.string.level_remote_converted, Tone.NEUTRAL),
        PROCESSED(R.string.level_processed, Tone.GOOD);

        val label: String get() = str(labelId)
    }

    /** ReplayGain (D-126). Automático: el del álbum si suena un álbum en orden; el de cada canción si no. */
    enum class RgMode(@StringRes private val labelId: Int) {
        OFF(R.string.rg_off), TRACK(R.string.rg_track), ALBUM(R.string.rg_album), AUTO(R.string.rg_auto);

        val label: String get() = str(labelId)
    }

    /** Tipos de salida de este teléfono (D-125). */
    enum class LocalKind(@StringRes private val labelId: Int) {
        USB(R.string.kind_usb), BLUETOOTH(R.string.kind_bluetooth), WIRED(R.string.kind_wired), SPEAKER(R.string.kind_speaker);

        val label: String get() = str(labelId)
    }

    /** Una salida de este teléfono. [deviceId] es el de Android (0 si no está conectada). */
    data class LocalOutput(val key: String, val kind: LocalKind, val defaultName: String, val deviceId: Int, val connected: Boolean,
        /** Bluetooth por LE Audio: no usa los códecs que se pueden elegir (D-345). */
        val leAudio: Boolean = false)

    /**
     * Ajustes de salida de un DAC (D-121, fase 4a): cada uno recuerda los suyos y se aplican al conectarlo. [reduceBits]: en
     * exclusivo, una canción sin pérdida con más bits de los que ofrece el DAC se reduce con dither en vez de no sonar (D-292).
     */
    data class Profile(val output: Output, val volumeMode: VolumeMode, val dsdPref: DsdPref, val volume: Float, val reduceBits: Boolean)

    enum class Tone { GOOD, WARN, NEUTRAL }

    enum class Repeat(@StringRes private val labelId: Int) {
        OFF(R.string.repeat_off), ALL(R.string.repeat_all), ONE(R.string.repeat_one);

        val label: String get() = str(labelId)
    }

    /** Una pista de la cola. Desde la biblioteca llega con sus etiquetas ([tags]) y su portada ([artPath]). */
    data class Track(
        val uri: Uri, val name: String, val folder: String, val tags: TrackMeta? = null, val artPath: String? = null,
        /** Desde la biblioteca: la canción y la copia elegida (origen y datos técnicos para Reproduciendo, D-121). */
        val info: app.nimbeat.library.Playable? = null,
        /** Agregada a mano ("Agregar a la cola"): la cola la muestra aparte (D-121). */
        val addedByUser: Boolean = false,
        /** La regla de copia de donde vino (la de su playlist) y la copia fijada (D-147); null = según Ajustes. */
        val rule: CopyPolicy? = null,
    ) {
        /** Identidad en la cola: la misma canción puede estar dos veces. */
        val key: Long = nextKey.incrementAndGet()

        /** Sin copia que pueda sonar ahora (sin conexión o "Solo en el teléfono"): se salta (D-147). */
        val blocked: Boolean get() = info?.available == false

        /** La misma pista con otra copia. */
        fun withCopy(p: app.nimbeat.library.Playable, pin: Long? = rule?.pin) =
            copy(uri = Uri.parse(p.uri), info = p, artPath = p.artPath ?: artPath, rule = (rule ?: CopyPolicy()).copy(pin = pin))
    }

    data class Source(
        val codec: String, val dsd: Boolean, val sampleRate: Int, val channels: Int, val bits: Int,
        val seconds: Double, val lossless: Boolean, val floatSource: Boolean, val bitrate: Int, val dsdMultiple: Int,
        /** ReplayGain de las etiquetas (dB; picos lineales), si las hay. */
        val rgTrack: Double? = null, val rgAlbum: Double? = null, val rgTrackPeak: Double? = null, val rgAlbumPeak: Double? = null,
    )

    /** [applied]: false si la etapa está encendida pero a esta canción no le cambia nada (ReplayGain a 0 dB). */
    data class Stage(val title: String, val detail: String, val applied: Boolean = true)

    /**
     * Qué se sabe de la frecuencia que llega al DAC (D-291). [COMPATIBLE]: Nimbeat la envía tal cual, pero el DAC no dice a
     * cuál trabaja; no es señal de un fallo. [REQUESTED]: se le pidió a Android. [CONFIRMED]: el DAC la confirmó.
     */
    enum class Evidence { COMPATIBLE, REQUESTED, CONFIRMED }

    data class Path(val level: Level?, val note: String?, val stages: List<Stage>, val evidence: Evidence? = null)

    /** Lo que el motor le hace a la canción que se oye (D-291), con datos: [Path] se arma con esto y no con sus textos. */
    data class Signal(
        val conversion: Conversion, val conversionText: String, val sourceRate: Int, val sourceBits: Int,
        val sentRate: Int, val sentBits: Int, val gainDb: Double, val processing: Set<String>,
    ) {
        enum class Conversion { NONE, RESAMPLE, DSD_TO_PCM }

        /** El formato del DAC tiene menos bits que las muestras de la canción: se redondean ahí, con dither (D-292). */
        val reduced: Boolean get() = "bits" in processing

        companion object {
            fun of(j: JSONObject): Signal = Signal(
                when (j.optString("conversion")) { "resample" -> Conversion.RESAMPLE; "dsd" -> Conversion.DSD_TO_PCM; else -> Conversion.NONE },
                j.optString("conversionText"), j.optInt("sourceRate"), j.optInt("sourceBits"), j.optInt("sentRate"), j.optInt("sentBits"),
                j.optDouble("gainDb", 0.0), j.optJSONArray("processing")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
            )
        }
    }

    data class Live(val position: Double, val duration: Double, val underruns: Long, val xruns: Int, val line: String)

    /** Etiquetas mínimas para la notificación y la pantalla (las lee Android; la biblioteca real llega en la fase 2). */
    class TrackMeta(val title: String, val artist: String?, val album: String?, val art: ByteArray?)

    // Estado observable por la pantalla.
    val queue = mutableStateListOf<Track>()
    /** Modo de calidad de esta cola (D-147): "Según ajustes" deja la regla de cada playlist; dura lo que dure la cola. */
    var queueMode by mutableStateOf(CopyMode.SETTINGS); private set
    /** Para "Orden propio": las fuentes en orden. */
    var queueOrder by mutableStateOf<List<Long>>(emptyList()); private set
    var index by mutableStateOf(-1); private set
    var source by mutableStateOf<Source?>(null); private set
    var output by mutableStateOf(Output.AUTO); private set
    var dsdPref by mutableStateOf(DsdPref.AUTO)
    var volumeMode by mutableStateOf(VolumeMode.AUTO); private set
    var reduceBits by mutableStateOf(false); private set
    var volumeControl by mutableStateOf(VolumeControl.NONE); private set
    /** Posición de la barra en exclusivo, 0..1 (1 = 0 dB). */
    var exclusiveVolume by mutableStateOf(1f); private set
    var androidVolume by mutableStateOf(1f); private set
    var autoExclusive by mutableStateOf(false); private set   // Automático ya pasó a exclusivo (hasta reconectar)

    /**
     * Salida directa al DAC del teléfono (D-138): en un LG con Quad DAC (Android 9 a 11), con audífonos con cable, el audio
     * va al DAC sin el mezclador de Android. [quadDacPhone]: este teléfono lo declara. [quadDirect]: el usuario la quiere
     * (encendida por defecto). [directNow]: suena así ahora. [directNote]: por qué no se usó la última vez (o null).
     */
    var quadDacPhone: Boolean = Build.MANUFACTURER.equals("LGE", ignoreCase = true) && Build.VERSION.SDK_INT in 28..30 &&
        runCatching { DirectProbe.property("persist.product.lge.hifiquaddac") == "true" }.getOrDefault(false)
        internal set   // las pruebas lo encienden
    var quadDirect by mutableStateOf(true); private set
    var directNow by mutableStateOf(false); private set
    var directNote by mutableStateOf<String?>(null); private set

    /**
     * Códec Bluetooth por audífono (D-139). [btStatus]/[btError]: lo último leído de cada audífono (clave de salida
     * "bt:DIRECCIÓN"). [btPlaying]: el códec con que suena ahora (o null). [btNote]: qué pasó al pedir el códec.
     */
    /**
     * D-140: el análisis de la pista que suena (MQA, falso Hi-Res). Sale del motor a los ~30 s de sonar y se guarda en
     * la biblioteca; si ya estaba guardado, se muestra desde el principio.
     */
    var analysis by mutableStateOf<AnalysisEntity?>(null); private set
    private var analysisFor = -1
    private val analysisSaved = HashSet<String>()
    /** Cómo leer y guardar el análisis en la biblioteca (lo conecta NimbeatApp). */
    var loadAnalysisFn: (suspend (instanceId: Long, rev: String) -> AnalysisEntity?)? = null
    var saveAnalysisFn: ((AnalysisEntity) -> Unit)? = null

    val bt = BtCodecs(context)
    val btStatus = mutableStateMapOf<String, BtCodecs.Status>()
    val btError = mutableStateMapOf<String, String>()
    private val btProfiles = mutableStateMapOf<String, BtProfile>()
    var btPlaying by mutableStateOf<BtCodecs.Config?>(null); private set
    var btNote by mutableStateOf<String?>(null); private set
    /** Qué pasó la última vez que se aplicó el perfil de cada audífono (D-346). */
    val btSaid = mutableStateMapOf<String, String>()
    private var btAllowed by mutableStateOf(bt.hasPermission())
    private val btAliases = mutableStateMapOf<String, String>()   // clave sin la dirección → con ella
    private val btAsked = HashMap<String, Long>()                 // calidad LDAC pedida en esta conexión
    private val btAsks = BtAsks(android.os.SystemClock::elapsedRealtime)   // cuándo se puede pedir sin que nadie lo toque
    private var btTurn = 0
    private val btWork = Mutex()
    var playing by mutableStateOf(false); private set
    var paused: Boolean
        get() = gate.paused
        private set(v) { gate.paused = v }
    var busy by mutableStateOf(false); private set
    var dacName by mutableStateOf<String?>(null); private set
    var path by mutableStateOf<Path?>(null); private set
    var live by mutableStateOf<Live?>(null); private set
    var gaplessNext by mutableStateOf<Boolean?>(null); private set
    var warning by mutableStateOf<String?>(null); private set
    /** La salida se cerró por una pausa larga (D-29): sigue "en pausa" en [resumeAt] y se reabre al reanudar. */
    var suspended by mutableStateOf(false); private set
    /** [suspended] por un cambio de salida (otro equipo, salida perdida, una canción que no abrió) y no por pausa larga. */
    var parked by mutableStateOf(false); private set
    /** Terminó la cola. */
    var ended by mutableStateOf(false); private set
    val meta = mutableStateMapOf<Uri, TrackMeta>()
    var message by mutableStateOf<String?>(null); private set

    // Ajustes › Reproducción (D-116, D-121). Se guardan al cambiarlos.
    /** Minutos en pausa antes de cerrar la salida; 0 = nunca (D-29). */
    var longPauseMinutes by mutableStateOf(5); private set
    /** Pausar cuando otra app empieza a reproducir (pérdida definitiva del foco). */
    var pauseOnOtherApp by mutableStateOf(true); private set
    /** Retomar solo tras una interrupción corta (llamada, asistente, navegador). */
    var resumeAfterInterruption by mutableStateOf(true); private set
    /** Pausar al desconectar audífonos, Bluetooth o el DAC en Compartido/Sistema. */
    var pauseOnDisconnect by mutableStateOf(true); private set
    val log = mutableStateListOf<String>()
    /** Repetir (D-121): nada, toda la cola o la canción que suena. */
    var repeat by mutableStateOf(Repeat.OFF); private set
    /** Aleatorio: mezcla lo que viene; al apagarlo vuelve el orden original. */
    var shuffle by mutableStateOf(false); private set
    private var unshuffled: List<Long> = emptyList()   // orden original (claves) de lo que venía al mezclar

    val current: Track? get() = queue.getOrNull(index)

    // Fase 5 (D-126): ecualizador, crossfeed y balance de la salida donde suena, y ReplayGain.
    /** Ajustes de la salida [dspKey] (cada salida tiene los suyos, D-63). */
    var dsp by mutableStateOf(Eq.Settings()); private set
    var dspKey by mutableStateOf(""); private set
    /** Presets guardados por el usuario (los incluidos están en [Eq.BUILT_IN]). */
    val userPresets = mutableStateListOf<Eq.Preset>()
    var rgMode by mutableStateOf(RgMode.OFF); private set
    /** Ganancia para canciones sin etiquetas de ReplayGain. */
    var rgUntaggedDb by mutableStateOf(0.0); private set
    /** No subir más de lo que permite el pico (evita saturar). */
    var rgPreventClip by mutableStateOf(true); private set
    /** Muestras que saturaron en la canción que se oye (para avisar que baje la preamplificación). */
    var clips by mutableStateOf(0L); private set
    private var engineUsed = false   // el motor nativo ya se cargó (las pruebas de pantallas en el PC no lo cargan)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ops = Mutex()   // una operación del motor a la vez (abrir, saltar, avanzar)
    private val engine by lazy { NativeEngine() }   // perezoso: las pruebas de la interfaz en el PC no cargan el motor nativo
    private val usb = UsbDac(context)
    private val am = context.getSystemService(AudioManager::class.java)
    private val mixer = AndroidMixer(am)
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val halts = HaltLog(prefs)
    private var usbVolume: JSONObject? = null
    /** El DAC abierto deja mover su volumen por USB. */
    private val dacVolume get() = usbVolume?.optBoolean("available") == true
    private val gate = SoundGate(object : SoundGate.Out {
        override fun silence(on: Boolean) { if (engineUsed) engine.setPaused(on) }
        override fun gain(gain: Double) = engine.setVolume(gain)
        override fun mute(on: Boolean) { if (engineUsed) engine.setMuted(on) }
        // Una rampa de 10 ms y unos 16 en camino por USB; el resto es margen.
        override suspend fun heard() = delay(100)
        override suspend fun order(connection: Int, db: Double): Boolean {
            if (db < 0) dacLowered = true
            val ok = withContext(Dispatchers.IO) { engine.usbSetVolume(db, connection) }
            if (ok && db >= 0) dacLowered = false
            return ok
        }
        override fun focus() = requestFocus()
        override fun refused() {
            if (stopping?.isActive == true) return   // ya se pidió Detener: no hay nada que avisar
            silenceNotice = str(R.string.pl_volume_refused).also { fail(it) }
            halts.note("Pausa: el DAC no aceptó el volumen")
            resumeOnFocus = false
            setPausedState(true)
        }
    })
    /**
     * Nimbeat le bajó el volumen a este DAC, que lo recuerda aunque la app se cierre (D-340): al pasar a Software hay que devolverlo
     * a 0 dB o las dos bajadas se suman. Si nunca se lo bajó, su volumen no se toca.
     */
    private var dacLowered: Boolean
        get() = prefs.getBoolean("dacLowered:$heldDac", false)
        set(v) { if (v != dacLowered) prefs.edit().apply { if (v) putBoolean("dacLowered:$heldDac", true) else remove("dacLowered:$heldDac") }.apply() }
    private var heldDac = ""            // la clave del DAC tomado en exclusivo
    /**
     * La barra con la que la persona confirmó que este DAC suene a tope, mientras siga conectado (null: no lo confirmó). Más abajo ya
     * no vale, y volver a subir no la revive.
     */
    private var loudFrom: Float? = null
    /**
     * La canción está en pausa porque sonaría al máximo (D-340): el volumen del DAC no se puede mover y la barra está más abajo. Es
     * el otro modo de volumen que se ofrece; [playLoud] es la confirmación.
     */
    var loudAsk by mutableStateOf<VolumeMode?>(null); private set
    private var dsdPcmReason: String? = null   // por qué el DSD va convertido a PCM en Exclusivo
    private var signal: Signal? = null   // de la canción que se oye: cambia con ella, aunque vaya encadenada (D-291)
    private val formats = HashMap<Int, Source>()
    private var usbReport: JSONObject? = null
        set(v) {
            field = v
            dacClocks = v?.optJSONArray("clocks")?.let { c ->
                (0 until c.length()).map { c.getJSONObject(it) }.filter { it.optString("type") == "fuente" }.map { it.getInt("id") }
            } ?: emptyList()
            clockChoice = if (v?.optString("clockMode") == "manual") v.optInt("clockSource", -1) else -1
        }
    /** Fuentes de reloj del DAC abierto (avanzado, D-115) y la elegida a mano (-1 = automático). */
    var dacClocks by mutableStateOf<List<Int>>(emptyList()); private set
    var clockChoice by mutableStateOf(-1); private set
    private var playingOutput: Output? = null
    private var poll: Job? = null
    private var outputStartedAt = 0L
    private var stallWarned = false
    private var releasedDac = false   // el DAC se usó en exclusivo y no se reconectó: Android no lo usará (D-27)
    private var nextQueuedFor = -1    // pista del decodificador para la que ya se buscó la siguiente
    private var nextGiven = false     // el motor la recibió: si ya no la tiene, es que la empezó, aunque sea la misma canción
    private var queueing = -1         // la salida (outputId) para la que se está buscando la siguiente
    private var notOpened: OpenTrouble? = null   // por qué no abrió la última que se intentó hacer sonar
    private val nextTry = NextTry(android.os.SystemClock::elapsedRealtime)
    private var lastCut = -1L         // el último corte avisado (su lugar en la cola del motor), para no repetirlo
    /** Pista que lee el decodificador (puede ir una por delante de lo que suena, en gapless). */
    private var decoderAt = -1
    private var jumpTarget = -1       // tras un salto, se ignora la pista anterior hasta que la salida llegue a esta
    // Datos de la salida abierta, para rehacer la ruta de señal cuando cambia la pista sin reabrirla.
    private var lastWire: JSONObject? = null
    private var lastUsb: JSONObject? = null
    private var lastAaudio: JSONObject? = null
    private var lastMix: AndroidMixer.Outcome? = null
    private var starting by mutableStateOf(0)   // playIndex pedidos que todavía no empezaron
    private var inLine = 0              // y los que ni siquiera tienen el turno
    private var resumeAt = 0.0          // posición para reanudar con la salida cerrada (pausa larga)
    private var openingAt = 0.0         // mientras se abre una canción: el punto desde el que va a sonar
    private var opening = -1            // y su lugar en la cola: [index] es todavía la anterior
    private var outputId = 0            // sube con cada salida que se abre: un aviso de una anterior ya no vale
    private var soundKey = ""           // la salida del teléfono donde suena la abierta
    private val comeback = Comeback(android.os.SystemClock::elapsedRealtime)
    /**
     * La salida del teléfono para la que se pidió la música que se está abriendo (null: el altavoz, o no importa). Si se va antes de
     * abrirse, la canción queda en pausa: no se sigue en otra (D-343).
     */
    private var bound: String? = null
    private var boundNext = ""          // y la de la última que se eligió, aunque todavía espere su turno
    /** Reabriendo sola una salida que se murió: tiene que ser la misma, o no suena (D-343). */
    private var expected: String? = null
    private var lostKey: String? = null // se perdió durante una llamada: al terminar sigue sola, si esa salida está
    private var asking: Job? = null     // esperando que la persona conteste el permiso USB
    private var longPause: Job? = null
    private var rest: Job? = null
    private var resumeOnFocus = false   // falta el foco por algo pasajero (llamada, navegador): al volver, sigue sola
    private var silenceNotice: String? = null   // el aviso de por qué no suena (volumen rechazado o foco negado)
    private var halted by mutableStateOf(false)       // la última orden de la persona fue Pausa o Detener
    /** Una llamada u otra interrupción pasajera llegó mientras la canción elegida se abría: al llegar no suena. */
    private var interrupted by mutableStateOf(false)
    private var pauses = 0                            // sube con cada pausa: ver [letSound]
    private var stopping: Job? = null
    private var askedSinceStop = false                // después del último Detener se pidió otra canción
    private var hasFocus = false
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nimbeat:salida").apply { setReferenceCounted(false) }

    // ---------------------------------------------------------------- fase 4: perfiles y equipos de la red

    /** El dispositivo local que manda (D-121, 4a): "usb:vvvv:pppp" con un DAC USB conectado, o [PHONE]. */
    var deviceKey by mutableStateOf(PHONE); private set
    var deviceLabel by mutableStateOf(str(R.string.dp_this_phone)); private set
    /** Los DAC que Nimbeat ya conoce (clave → nombre), conectados o no. */
    val knownDacs = mutableStateMapOf<String, String>()
    /** Las salidas de este teléfono (D-125): altavoz, con cable, Bluetooth y los DAC USB conocidos. */
    val localOutputs = mutableStateListOf<LocalOutput>()
    /** La salida local donde suena (o sonaría): la elegida, o la que usaría Android. */
    var localKey by mutableStateOf(SPEAKER); private set
    /** La salida elegida a mano (null = la que use Android; al conectar algo, suena ahí). */
    private var localChoice: String? = null
    /** Dispositivo de Android elegido a mano para la salida (0 = Android decide). */
    private var localDeviceId = 0
    /** Nombres puestos por el usuario (clave de la salida → nombre). */
    val names = mutableStateMapOf<String, String>()
    /** Tipos de salida plegados en Ajustes › Salidas. */
    val foldedKinds = mutableStateListOf<String>()

    /** Equipos de la red (Chromecast y DLNA). */
    val remotes by lazy { RemoteDevices(context) }
    /** Dónde suena: un equipo de la red, o null = este teléfono. */
    var target by mutableStateOf<RemoteDevice?>(null); private set
    var connecting by mutableStateOf<RemoteDevice?>(null); private set
    /** Volumen del equipo de la red, 0..1. */
    var remoteVolume by mutableStateOf(0.5f); private set
    /** Lo que acepta el equipo conectado y si recibe la siguiente por adelantado (para Ajustes › Salidas). */
    var remoteInfo by mutableStateOf<String?>(null); private set
    /** Enlace directo de la nube para Chromecast (D-124). */
    var directLink: (suspend (Uri) -> String?)? = null
    private var renderer: Renderer? = null
    private var remoteNow: Publisher.Prepared? = null
    private var remoteNext: Publisher.Prepared? = null
    private var remoteNextIndex = -1
    private var remotePoll: Job? = null
    private var remoteCommandAt = 0L      // tras una orden, el estado del equipo tarda en reflejarla
    private var remoteVolumeJob: Job? = null
    private val server = MediaServer()
    private val publisher by lazy { Publisher(context, server, ::openForRemote) { u -> directLink?.invoke(u) } }
    private val wifi = WifiHold(context)
    private var remoteActive by mutableStateOf(false)   // un equipo de la red está sonando
    private var resting by mutableStateOf(false)        // en pausa hace rato: ya no hace falta la red

    init {
        output = runCatching { Output.valueOf(prefs.getString("output", Output.AUTO.name)!!) }.getOrDefault(Output.AUTO)
        volumeMode = runCatching { VolumeMode.valueOf(prefs.getString("volumeMode", VolumeMode.AUTO.name)!!) }.getOrDefault(VolumeMode.AUTO)
        dsdPref = runCatching { DsdPref.valueOf(prefs.getString("dsdPref", DsdPref.AUTO.name)!!) }.getOrDefault(DsdPref.AUTO)
        exclusiveVolume = prefs.getFloat("exclusiveVolume", 1f).coerceIn(0f, 1f)
        longPauseMinutes = prefs.getInt("longPauseMinutes", 5).takeIf { it in LONG_PAUSE_OPTIONS } ?: 5
        pauseOnOtherApp = prefs.getBoolean("pauseOnOtherApp", true)
        resumeAfterInterruption = prefs.getBoolean("resumeAfterInterruption", true)
        pauseOnDisconnect = prefs.getBoolean("pauseOnDisconnect", true)
        quadDirect = prefs.getBoolean("quadDirect", true)
        runCatching { JSONObject(prefs.getString("dacs", "{}")!!) }.getOrNull()?.let { o -> o.keys().forEach { k -> knownDacs[k] = o.getString(k) } }
        runCatching { JSONObject(prefs.getString("names", "{}")!!) }.getOrNull()?.let { o -> o.keys().forEach { k -> names[k] = o.getString(k) } }
        prefs.getString("foldedKinds", "")!!.split(',').filter { it.isNotBlank() }.forEach { foldedKinds += it }
        runCatching { org.json.JSONArray(prefs.getString("eqPresets", "[]")!!) }.getOrNull()?.let { a ->
            for (k in 0 until a.length()) a.optJSONObject(k)?.let(Eq::presetOf)?.let { userPresets += it }
        }
        rgMode = runCatching { RgMode.valueOf(prefs.getString("rgMode", RgMode.OFF.name)!!) }.getOrDefault(RgMode.OFF)
        rgUntaggedDb = prefs.getFloat("rgUntagged", 0f).toDouble()
        rgPreventClip = prefs.getBoolean("rgPreventClip", true)
        syncDevice(first = true)
        syncDsp()
        // Cada salida tiene su ecualizador: al cambiar dónde suena, se cargan los ajustes de esa salida.
        scope.launch { snapshotFlow { target?.id ?: localKey }.collect { syncDsp() } }
        scope.launch { snapshotFlow { needsWifi() }.collect { wifi.want(it) } }
    }

    // ---------------------------------------------------------------- perfiles por dispositivo (4a)

    private fun usbKey(d: UsbDevice) = "usb:%04x:%04x".format(d.vendorId, d.productId)
    private fun usbName(d: UsbDevice) = listOfNotNull(d.manufacturerName, d.productName).joinToString(" ").ifBlank { usb.describe(d) }

    /**
     * Mira qué dispositivo local manda (el DAC USB conectado o el teléfono) y, si cambió, guarda los ajustes del anterior y
     * aplica los del nuevo. Un DAC nuevo empieza con los últimos ajustes usados en un DAC.
     */
    private fun syncDevice(excluding: String? = null, first: Boolean = false) {
        val d = runCatching { usb.findAudioDevices() }.getOrDefault(emptyList()).firstOrNull { it.deviceName != excluding }
        if (d != null && knownDacs[usbKey(d)] == null) { knownDacs[usbKey(d)] = usbName(d); saveDacs() }
        refreshLocal(d)
        val chosen = localChoice?.let { k -> localOutputs.firstOrNull { it.key == k && it.connected } }
        if (chosen == null) localChoice = null
        // Elegida a mano: esa. Si no, el DAC conectado; si no, la que use Android.
        val local = chosen ?: localOutputs.firstOrNull { it.connected && it.kind == LocalKind.USB } ?: defaultLocal()
        localKey = local?.key ?: SPEAKER
        localDeviceId = if (chosen != null && chosen.kind != LocalKind.USB) chosen.deviceId else 0
        val key = if (local?.kind == LocalKind.USB) local.key else PHONE
        val label = local?.let { nameOf(it) } ?: str(R.string.dp_this_phone)
        if (first) {
            deviceKey = key
            deviceLabel = label
            applyProfile(stored(key))
            return
        }
        deviceLabel = label
        if (key == deviceKey) return
        saveProfile()
        deviceKey = key
        applyProfile(stored(key))
        add("Dispositivo", "$deviceLabel · ${output.label}" + if (key != PHONE) " (sus ajustes)" else "")
    }

    /** Vuelve a mirar las salidas del teléfono ([dac] = el DAC USB conectado, si hay). */
    private fun refreshLocal(dac: UsbDevice? = runCatching { usb.findAudioDevices() }.getOrDefault(emptyList()).firstOrNull()) {
        val list = mutableListOf<LocalOutput>()
        val outs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        knownDacs.entries.sortedBy { it.value }.forEach { (k, name) ->
            val on = dac != null && usbKey(dac) == k
            list += LocalOutput(k, LocalKind.USB, name, if (on) outs.firstOrNull(AndroidMixer::isUsb)?.id ?: 0 else 0, on)
        }
        outs.filter { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
            .firstOrNull()?.let { list += LocalOutput(WIRED, LocalKind.WIRED, str(R.string.pl_wired_headphones), it.id, true) }
        outs.filter { it.type in BT_TYPES }.forEach { o ->
            val name = o.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth"
            val key = bt.key(o.address, name)
            if (list.any { it.key == key }) return@forEach
            adoptBt(key, name)
            list += LocalOutput(key, LocalKind.BLUETOOTH, name, o.id, true, leAudio = o.type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        }
        watchBt(list)
        outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { list += LocalOutput(SPEAKER, LocalKind.SPEAKER, str(R.string.pl_phone_speaker), it.id, true) }
        if (list != localOutputs.toList()) { localOutputs.clear(); localOutputs.addAll(list) }
    }

    /** La que usaría Android sin elegir nada: con cable, después Bluetooth, después el altavoz. */
    private fun defaultLocal(): LocalOutput? =
        localOutputs.firstOrNull { it.connected && it.kind == LocalKind.WIRED }
            ?: localOutputs.firstOrNull { it.connected && it.kind == LocalKind.BLUETOOTH }
            ?: localOutputs.firstOrNull { it.kind == LocalKind.SPEAKER }

    fun nameOf(o: LocalOutput): String = names[o.key] ?: o.defaultName

    /** Volumen de Android (altavoz, con cable y Bluetooth), 0..1. */
    fun changeAndroidVolume(v: Float) {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v.coerceIn(0f, 1f) * max), 0)
        readAndroidVolume()
    }

    fun readAndroidVolume() {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        androidVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.coerceAtLeast(1)
    }
    fun nameOf(d: RemoteDevice): String = names[d.id] ?: d.name

    /** Cambia el nombre de una salida (vacío = el original). */
    fun rename(key: String, name: String) {
        val n = name.trim().take(40)
        if (n.isEmpty()) names.remove(key) else names[key] = n
        prefs.edit().putString("names", JSONObject(names.toMap()).toString()).apply()
        localOutputs.firstOrNull { it.key == key }?.let { if (it.key == localKey) deviceLabel = nameOf(it) }
    }

    fun toggleKind(kind: String) {
        if (kind in foldedKinds) foldedKinds.remove(kind) else foldedKinds.add(kind)
        prefs.edit().putString("foldedKinds", foldedKinds.joinToString(",")).apply()
    }

    /**
     * Suena en una salida de este teléfono ([key]: el altavoz, con cable, un Bluetooth o el DAC), aunque Android prefiera
     * otra. Si estaba en un equipo de la red, vuelve. Lo que sonaba sigue en el mismo punto.
     */
    fun selectLocal(key: String) {
        if (connecting != null) return
        if (target == null && key == localKey) {   // ya suena (o sonaría) ahí: solo queda elegida
            localChoice = key
            return
        }
        scope.launch {
            swapping {
                val o = localOutputs.firstOrNull { it.key == key && it.connected } ?: return@swapping
                val i = index
                val at = positionSeconds()
                val had = i in queue.indices && (playing || suspended)
                val wasPlaying = playing && !paused
                busy = wasPlaying
                if (target != null) remoteDisconnect() else if (playing) stopLocked()
                // El DAC tomado en exclusivo vuelve a Android al irse a otra salida.
                if (o.kind != LocalKind.USB && dacName != null) releaseDac("cambio a ${nameOf(o)}")
                localChoice = key
                syncDevice()
                bind(key)
                warning = null
                add("Salida", nameOf(o))
                if (had) { if (wasPlaying) fullStart(i, at) else parkAt(i, at) }
            }
        }
    }

    private fun template() = Profile(
        runCatching { Output.valueOf(prefs.getString("output", Output.AUTO.name)!!) }.getOrDefault(Output.AUTO),
        runCatching { VolumeMode.valueOf(prefs.getString("volumeMode", VolumeMode.AUTO.name)!!) }.getOrDefault(VolumeMode.AUTO),
        runCatching { DsdPref.valueOf(prefs.getString("dsdPref", DsdPref.AUTO.name)!!) }.getOrDefault(DsdPref.AUTO),
        prefs.getFloat("exclusiveVolume", 1f).coerceIn(0f, 1f),
        reduceBits = false,   // es un permiso para ese DAC: uno nuevo no lo hereda (D-292)
    )

    /** Los ajustes guardados de [key] (o, si es nuevo, los del último DAC). El teléfono siempre va en Automático. */
    fun profileOf(key: String): Profile =
        if (key == deviceKey) Profile(output, volumeMode, dsdPref, exclusiveVolume, reduceBits) else stored(key)

    private fun stored(key: String): Profile {
        val p = prefs.getString("profile:$key", null)?.let { runCatching { JSONObject(it) }.getOrNull() }?.let { o ->
            Profile(
                runCatching { Output.valueOf(o.getString("output")) }.getOrDefault(Output.AUTO),
                runCatching { VolumeMode.valueOf(o.getString("volumeMode")) }.getOrDefault(VolumeMode.AUTO),
                runCatching { DsdPref.valueOf(o.getString("dsdPref")) }.getOrDefault(DsdPref.AUTO),
                o.optDouble("volume", 1.0).toFloat().coerceIn(0f, 1f),
                o.optBoolean("reduceBits"),
            )
        } ?: template()
        return if (key == PHONE) p.copy(output = Output.AUTO) else p
    }

    private fun applyProfile(p: Profile) {
        output = p.output
        volumeMode = p.volumeMode
        dsdPref = p.dsdPref
        exclusiveVolume = p.volume
        reduceBits = p.reduceBits
    }

    private fun writeProfile(key: String, p: Profile) {
        val o = JSONObject().put("output", p.output.name).put("volumeMode", p.volumeMode.name).put("dsdPref", p.dsdPref.name).put("volume", p.volume.toDouble())
            .put("reduceBits", p.reduceBits)
        prefs.edit().putString("profile:$key", o.toString()).apply()
    }

    /** Guarda los ajustes del dispositivo actual (y, si es un DAC, los deja como punto de partida para un DAC nuevo). */
    private fun saveProfile() {
        val p = Profile(output, volumeMode, dsdPref, exclusiveVolume, reduceBits)
        writeProfile(deviceKey, p)
        if (deviceKey != PHONE) prefs.edit().putString("output", p.output.name).putString("volumeMode", p.volumeMode.name)
            .putString("dsdPref", p.dsdPref.name).putFloat("exclusiveVolume", p.volume).apply()
    }

    /** Cambia los ajustes de un DAC que no está conectado (se aplican al conectarlo). */
    fun editProfile(key: String, p: Profile) {
        if (key == deviceKey) {
            selectOutput(p.output); selectVolumeMode(p.volumeMode); setDsdPreference(p.dsdPref); changeReduceBits(p.reduceBits)
            return
        }
        writeProfile(key, p)
    }

    /** Olvida un DAC que no está conectado. */
    fun forgetDac(key: String) {
        if (key == deviceKey) return
        knownDacs.remove(key)
        saveDacs()
        prefs.edit().remove("profile:$key").remove("names").apply()
        names.remove(key)
        prefs.edit().putString("names", JSONObject(names.toMap()).toString()).apply()
        refreshLocal()
    }

    private fun saveDacs() {
        val o = JSONObject()
        knownDacs.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("dacs", o.toString()).apply()
    }

    /** Equipos de la red: "siempre PCM" para los que fallan con algún formato (D-124). */
    fun remoteAlwaysPcm(id: String) = prefs.getBoolean("remotePcm:$id", false)
    fun setRemoteAlwaysPcm(id: String, v: Boolean) { prefs.edit().putBoolean("remotePcm:$id", v).apply() }

    // ---------------------------------------------------------------- cola

    fun setQueue(tracks: List<Track>, start: Int = 0, mode: CopyMode = CopyMode.SETTINGS, order: List<Long> = emptyList()) {
        if (tracks.isEmpty()) { message = str(R.string.pl_no_audio); return }
        startInTurn {
            stopLocked()
            queue.clear()
            queue.addAll(tracks)
            queueMode = mode
            queueOrder = order
            formats.clear()
            meta.clear()
            suspended = false
            add("Cola", "${tracks.size} pistas" + (tracks.firstOrNull()?.folder?.let { " · $it" } ?: ""))
            pushRg()
            var i = start
            if (i in queue.indices && queue[i].blocked) {   // como en playIndex
                message = str(R.string.pl_no_copy_skip, queue[i].name)
                i = stepFrom(i)
            }
            if (i in queue.indices) startAt(i, 0.0)
        }
    }

    // ---------------------------------------------------------------- retomar al abrir (D-127)

    /** Guarda la cola (solo si toda es de la biblioteca) y el punto, para retomarla en pausa al volver a abrir. */
    fun saveSession() {
        val ids = queue.mapNotNull { it.info?.trackId }
        val e = prefs.edit()
        val i = if (opening in queue.indices) opening else index
        if (ids.isEmpty() || ids.size != queue.size || i !in queue.indices) e.remove("session")
        else e.putString("session", JSONObject().put("ids", org.json.JSONArray(ids)).put("i", i).put("at", positionSeconds()).toString())
        e.apply()
    }

    fun savedSession(): Triple<List<Long>, Int, Double>? = runCatching {
        val o = JSONObject(prefs.getString("session", null) ?: return null)
        val a = o.getJSONArray("ids")
        Triple(List(a.length()) { a.getLong(it) }, o.getInt("i"), o.optDouble("at", 0.0))
    }.getOrNull()

    /** La cola guardada, en pausa: al tocar Reproducir abre la salida y sigue en [at]. */
    fun restoreSession(tracks: List<Track>, i: Int, at: Double) {
        if (queue.isNotEmpty() || i !in tracks.indices) return
        queue.addAll(tracks)
        index = i
        resumeAt = at
        suspended = true
        parked = true
        pushRg()
        add("Sesión retomada", "${tracks.size} pistas · pista ${i + 1} en ${time(at)}")
    }

    /** Un aviso para la pantalla (por ejemplo, un archivo que no se pudo importar). */
    fun notify(text: String) { message = text }

    /** La interfaz ya mostró el aviso de otra forma (abajo, con «Deshacer»): no se repite en Reproduciendo. */
    fun clearMessage() { message = null }

    fun loadFiles(uris: List<Uri>) = setQueue(uris.map { Track(it, displayName(it), "") })

    fun loadFolder(tree: Uri) {
        scope.launch {
            busy = true
            val tracks = try { withContext(Dispatchers.IO) { FolderScanner.scan(context, tree) } } finally { busy = false }
            setQueue(tracks)
        }
    }

    /** Solo para pruebas en el PC (sin motor nativo): una cola con [i] como actual, sin reproducir. */
    @androidx.annotation.VisibleForTesting
    internal fun showQueueForTest(tracks: List<Track>, i: Int, at: Double? = null) {
        queue.clear()
        queue.addAll(tracks)
        index = i
        if (at != null) { suspended = true; resumeAt = at }   // como en pausa larga: la posición queda en [at]
    }

    /**
     * Estado de UI para las capturas de fidelidad (F0): reproduce la pista [i] en [position] con una salida USB
     * exclusiva, sin cargar el motor nativo ni tocar audio. Solo escribe el estado observable que leen las pantallas.
     */
    @androidx.annotation.VisibleForTesting
    internal fun showPlayingForTest(
        tracks: List<Track>, i: Int, position: Double, source: Source, path: Path, dacName: String, shortName: String = "Q11",
    ) {
        showQueueForTest(tracks, i)
        this.source = source
        this.path = path
        live = Live(position, source.seconds, 0, 0, "")
        playing = true
        paused = false
        busy = false
        ended = false
        suspended = false
        parked = false
        warning = null
        message = null
        this.dacName = dacName
        deviceLabel = shortName
        val key = "usb:fidelity:q11"
        if (localOutputs.none { it.key == key }) localOutputs.add(0, LocalOutput(key, LocalKind.USB, dacName, -1, true))
        names[key] = dacName
        localKey = key
        deviceKey = key
        dspKey = key
        output = Output.EXCLUSIVE
        volumeMode = VolumeMode.DAC
        volumeControl = VolumeControl.HARDWARE
        autoExclusive = true
        exclusiveVolume = 0.62f
    }

    /**
     * Para las capturas de la hoja de Sonido y la ruta: dónde suena (una salida de este teléfono, o un equipo de la red) y
     * cómo se controla su volumen. Solo escribe estado observable; no abre salidas.
     */
    @androidx.annotation.VisibleForTesting
    internal fun showOutputForTest(
        key: String = localKey, control: VolumeControl = volumeControl, mode: Output = output,
        remote: RemoteDevice? = null, connectingTo: RemoteDevice? = null, label: String = deviceLabel,
    ) {
        deviceLabel = label
        localKey = key
        deviceKey = if (key.startsWith("usb:")) key else PHONE
        dspKey = remote?.id ?: key
        volumeControl = control
        output = mode
        androidVolume = 0.6f
        remoteVolume = 0.4f
        target = remote
        connecting = connectingTo
    }

    /** Para las capturas: el estado «abriendo la canción», que en un teléfono dura lo que tarde la copia. */
    @androidx.annotation.VisibleForTesting
    internal fun showBusyForTest(value: Boolean) { busy = value }

    /** En pruebas JVM evita cargar el motor nativo cuando la UI llama a [seek]. */
    @androidx.annotation.VisibleForTesting
    internal var onSeekForTest: ((Double) -> Unit)? = null

    // ---------------------------------------------------------------- cola editable (D-121)

    /**
     * Primera posición de la cola que se puede cambiar: la que sigue a lo que suena, o una más si el motor ya la está
     * leyendo (gapless: esa ya está en camino al DAC).
     */
    val firstEditable: Int get() = index + 1 + (if (playing && decoderAt > index) 1 else 0)

    /** "Reproducir a continuación": justo después de lo que suena. Sin cola, empieza a sonar. */
    fun playNext(tracks: List<Track>) {
        if (queue.isEmpty() || index < 0) return setQueue(tracks)
        editQueue { items, first -> items.addAll(first.coerceAtMost(items.size), tracks.map { it.copy(addedByUser = true) }.map { it to null }) }
        message = if (tracks.size == 1) str(R.string.pl_plays_next) else str(R.string.pl_n_play_next, tracks.size)
    }

    /** "Agregar a la cola": después de las que ya agregaste a mano, antes del resto. */
    fun addToQueue(tracks: List<Track>) {
        if (queue.isEmpty() || index < 0) return setQueue(tracks)
        editQueue { items, first ->
            var at = first.coerceAtMost(items.size)
            while (at < items.size && items[at].first.addedByUser) at++
            items.addAll(at, tracks.map { it.copy(addedByUser = true) to null })
        }
        message = if (tracks.size == 1) str(R.string.pl_added_queue) else str(R.string.pl_n_added_queue, tracks.size)
    }

    fun removeFromQueue(t: Track) = editQueue { items, first ->
        val i = items.indexOfFirst { it.first.key == t.key }
        if (i >= first) items.removeAt(i)
    }

    /** Mueve [t] a la posición [to] (entre las que se pueden cambiar). */
    fun moveInQueue(t: Track, to: Int) = editQueue { items, first ->
        val i = items.indexOfFirst { it.first.key == t.key }
        if (i < first) return@editQueue
        val item = items.removeAt(i)
        items.add(to.coerceIn(first, items.size), item)
    }

    /** Quita varias a la vez (solo entre las que se pueden cambiar). */
    fun removeFromQueue(tracks: List<Track>) = editQueue { items, first ->
        val keys = tracks.mapTo(HashSet()) { it.key }
        for (i in items.lastIndex downTo first) if (items[i].first.key in keys) items.removeAt(i)
    }

    /** «Deshacer» de quitar o vaciar: vuelve a poner [tracks] desde la posición [at], sin tocar lo que ya suena. */
    fun restoreToQueue(tracks: List<Track>, at: Int) = editQueue { items, first ->
        val there = items.mapTo(HashSet()) { it.first.key }
        items.addAll(at.coerceIn(first.coerceAtMost(items.size), items.size), tracks.filter { it.key !in there }.map { it to null })
    }

    /** Quita todo lo que viene después (lo que suena sigue). */
    fun clearUpcoming() = editQueue { items, first -> while (items.size > first) items.removeAt(items.lastIndex) }

    /**
     * Cambia la cola con el motor quieto ([ops]): los números de pista del motor son posiciones de la cola, así que
     * solo se toca lo que viene después de [firstEditable]; si cambió la siguiente, se le entrega la nueva al motor.
     */
    private fun editQueue(edit: (MutableList<Pair<Track, Source?>>, Int) -> Unit) {
        scope.launch {
            ops.withLock {
                val first = firstEditable
                val oldNext = queue.getOrNull(nextOf(index))
                val items = queue.mapIndexed { i, t -> t to formats[i] }.toMutableList()
                edit(items, first)
                if (items.map { it.first.key } == queue.map { it.key }) return@withLock
                queue.clear()
                queue.addAll(items.map { it.first })
                formats.clear()
                items.forEachIndexed { i, (_, f) -> if (f != null) formats[i] = f }
                pushRg()
                if (queue.getOrNull(nextOf(index))?.key != oldNext?.key) {
                    if (target != null) { if (playing) remoteQueueNext() }
                    else if (playing && decoderAt <= index) relinkNext()
                }
            }
        }
    }

    /** Le da al motor la nueva pista siguiente (o ninguna), si todavía no empezó a leerla. Con [ops] tomado. */
    private suspend fun relinkNext() {
        if (!engineUsed) return   // si nunca sonó, el motor no tiene siguiente que cambiar y no se carga por esto
        // Primero sale la anterior: si la nueva no abre, no puede sonar una que ya no está en la cola.
        val out = JSONObject(withContext(Dispatchers.IO) { engine.replaceNext(-1, index + 1, index) })
        if (out.optString("error") == "taken") return add("Cola", "El motor ya estaba leyendo la siguiente")
        nextTry.clear()
        queueNext(index) { fd, n -> engine.replaceNext(fd, n, index) }
        add("Cola", queue.getOrNull(nextOf(index))?.let { "Nueva siguiente: ${it.name}" } ?: "Ya no hay siguiente")
    }

    private fun displayName(u: Uri): String =
        runCatching {
            context.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "archivo"

    // ---------------------------------------------------------------- controles

    fun playIndex(i: Int, at: Double = 0.0) {
        if (i !in queue.indices) return
        if (queue[i].blocked) {   // D-147: sin copia que pueda sonar ahora; suena la siguiente que sí
            message = str(R.string.pl_no_copy_skip, queue[i].name)
            return stepFrom(i).takeIf { it >= 0 && it != i }?.let { playIndex(it, 0.0) } ?: Unit
        }
        ended = false
        startInTurn { startAt(i, at) }
    }

    /**
     * Un inicio que pide la persona. Desde ahora manda sobre una Pausa o un Detener anteriores, pero no sobre los que
     * lleguen mientras [start] espera su turno: por eso [halted] se borra aquí y no después (D-288).
     */
    private fun startInTurn(start: suspend () -> Unit) {
        halted = false
        interrupted = false
        if (!playing && !busy && starting == 0) syncDevice()   // para la salida que hay ahora
        val key = localKey
        boundNext = key
        askedSinceStop = true
        starting++
        inLine++
        scope.launch { try { ops.withLock { inLine--; bind(key); start() } } finally { starting-- } }
    }

    private fun bind(key: String) { bound = key.takeIf { it != SPEAKER } }

    /** La salida para la que se pidió la música ya no está: avisa, y no se abre otra. */
    private fun boundGone(): Boolean {
        val key = bound ?: return false
        refreshLocal()
        if (localOutputs.any { it.key == key && it.connected }) return false
        notOpened = null
        fail(str(if (key.startsWith("usb:")) R.string.pl_dac_disconnected else R.string.pl_android_out_gone))
        return true
    }

    /** Pone a sonar la pista [i] desde [at] segundos. Con [ops] tomado. */
    private suspend fun startAt(i: Int, at: Double) {
        if (wanted || message != silenceNotice) message = null   // si no va a sonar, queda el aviso de por qué
        loudAsk = null
        setPausedState(!wanted)   // esperó su turno: una Pausa, un Detener o una llamada de mientras tanto mandan
        // Si ya suena y el formato cabe, se cambia de pista sin cerrar la salida.
        if (target != null) return remoteStart(i, at)
        if (playing && at <= 0.0) {
            val r = withFd(queue[i].uri) { engine.jump(it, i) }.json
            if (r.optBoolean("gapless")) {
                val src = parseSource(r)
                formats[i] = src
                jumpTarget = i
                index = i
                decoderAt = i
                source = src
                signal = signalOf(r)
                path = buildPath(src)
                nextQueuedFor = -1
                nextTry.clear()
                gaplessNext = null
                live = live?.copy(position = 0.0, duration = src.seconds)
                outputId++   // el final de la que se dejó ya no cuenta (D-344)
                follow()
                loadMeta(i)
                add("Salto a la pista ${i + 1}", "${queue[i].name} · sin cerrar la salida")
                letSound()   // si estaba en pausa
                if (paused) saveSession()
                return
            }
        }
        fullStart(i, at)
    }

    /** La pista que suena después de [i] según Repetir, o -1. */
    private fun nextOf(i: Int): Int = if (repeat == Repeat.ONE && i in queue.indices && !queue[i].blocked) i else stepFrom(i)

    /** La siguiente pista que puede sonar después de [i] (salta las bloqueadas, D-147), o -1. */
    private fun stepFrom(i: Int): Int {
        var n = i
        for (k in queue.indices) {
            n = when {
                n + 1 < queue.size -> n + 1
                repeat == Repeat.ALL && queue.isNotEmpty() -> 0
                else -> return -1
            }
            if (!queue[n].blocked) return n
        }
        return -1
    }

    /** Hay algo para el botón Siguiente (con Repetir la cola, después de la última vuelve a la primera). */
    val hasNext: Boolean get() = stepFrom(index) >= 0

    fun next() {
        stepFrom(index).takeIf { it >= 0 }?.let { playIndex(it) }
    }

    fun cycleRepeat() {
        repeat = Repeat.entries[(repeat.ordinal + 1) % Repeat.entries.size]
        // La siguiente que tiene el motor puede cambiar (la misma canción, la primera de la cola o ninguna).
        scope.launch { ops.withLock { if (target != null) { if (playing) remoteQueueNext() } else if (playing && decoderAt <= index) relinkNext() } }
    }

    fun toggleShuffle() {
        val on = !shuffle
        shuffle = on
        pushRg()
        editQueue { items, first ->
            if (items.size <= first) return@editQueue
            val upcoming = items.subList(first, items.size)
            if (on) {
                unshuffled = upcoming.map { it.first.key }
                upcoming.shuffle()
            } else {
                val order = unshuffled.withIndex().associate { it.value to it.index }
                upcoming.sortWith(compareBy { order[it.first.key] ?: Int.MAX_VALUE })   // las agregadas después quedan al final
            }
        }
    }

    fun previous() {
        val prev = (index - 1 downTo 0).firstOrNull { !queue[it].blocked }
        if (positionSeconds() > 3.0 || prev == null) seek(0.0) else playIndex(prev)
    }

    fun togglePause(by: By = APP) { if (isActive()) pause(by) else play() }

    /** Reproducir: reanuda la pausa, reabre la salida tras una pausa larga o vuelve a empezar al final de la cola. */
    fun play() {
        halted = false
        interrupted = false
        if (target != null) return remotePlay()
        if (stopping?.isActive == true) return if (askedSinceStop && starting > 0) setPausedState(false) else playAfterStop()
        when {
            // Ya hay una pista en camino (la sesión puede pedir "ir a" y "reproducir" juntos): si se había pausado, ya no. Lo que quede
            // de la anterior sigue callado, también si el motor cambia de canción sin cerrar la salida ([playing] en verdadero).
            onItsWay -> setPausedState(false)
            playing -> if (paused) resume()
            ended -> playIndex(0)
            index >= 0 -> playIndex(index, if (suspended) resumeAt else 0.0)
        }
    }

    /**
     * Reproducir con un Detener que todavía espera al motor: empieza la canción cuando le llegue el turno, como si se la hubiera elegido.
     * Es para la salida de ahora: si se va mientras tanto, queda en pausa (D-343).
     */
    private fun playAfterStop() = startInTurn {
        if (halted && stopping?.isActive == true) return@startInTurn   // otro Detener, después de este Reproducir
        var i = if (ended) 0 else index
        if (i !in queue.indices) return@startInTurn
        if (queue[i].blocked) {   // como en playIndex
            message = str(R.string.pl_no_copy_skip, queue[i].name)
            i = stepFrom(i).takeIf { it >= 0 } ?: return@startInTurn
        }
        ended = false
        startAt(i, 0.0)
    }

    /** Sigue desde la pausa. Mientras espera el volumen ya se ve reproduciendo, y Pausa vuelve a pausar (D-288). */
    private fun resume() {
        interrupted = false
        clearSilenceNotice()
        setPausedState(false)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { letSound() }
    }

    /**
     * Espera el volumen si falta y suelta la música si hay foco, salvo que mientras tanto se haya pausado o detenido. Una pausa anula lo
     * que esperaba antes de ella, aunque después se pida Reproducir: lo que hay que soltar puede ser ya otra canción.
     */
    private suspend fun letSound() {
        if (paused || !gate.held) return
        if (tooLoud()) return askLoud()
        val turn = pauses
        gate.agree()
        if (paused || turn != pauses || !gate.held || !playing || target != null) return
        awaitForeground()
        if (paused || turn != pauses || !gate.held || !playing || target != null) return
        if (gate.release()) {
            resumeOnFocus = false
            clearSilenceNotice()
        }
        setPausedState(paused)
    }

    /**
     * El servicio de la sesión, si existe: dice si está en primer plano. Lo pone [app.nimbeat.playback.PlaybackService].
     */
    var foreground: (() -> Boolean)? = null

    /**
     * Desde Android 17, sin pantalla a la vista ni un servicio en primer plano, el foco se niega y la salida va callada
     * (https://developer.android.com/about/versions/17/changes/bg-audio). Tras un rato en pausa Media3 suelta el primer plano: ya se ve
     * reproduciendo, así que lo está pidiendo de nuevo, y se espera antes del foco (D-344).
     */
    private suspend fun awaitForeground() {
        val active = foreground ?: return
        if (active()) return
        withTimeoutOrNull(FOREGROUND_WAIT_MS) { while (!active() && !paused && playing) delay(20) }
            ?: add("Segundo plano", "Android no puso el servicio en primer plano en ${FOREGROUND_WAIT_MS / 1000} s; se intenta igual")
    }

    /** No puede seguir sonando sin un servicio en primer plano (D-344): Android la callaría o la congelaría a mitad de canción. */
    fun leftWithoutForeground(why: String) {
        add("Segundo plano", why)
        if (target != null || !isActive()) return halts.note("$why (no sonaba)")
        pause { why }
        silenceNotice = str(R.string.pl_no_background).also { message = it }
    }

    /** Anota algo que pasó con el servicio, para Diagnóstico. */
    fun noteService(what: String) { add("Segundo plano", what); halts.note(what) }

    private fun clearSilenceNotice() {
        if (message != null && message == silenceNotice) message = null
        silenceNotice = null
        loudAsk = null
    }

    /** Calla en el acto lo que suene, también la canción anterior mientras llega la elegida, que queda en pausa al abrirse. */
    fun pause(by: By = APP) {
        if (target != null) return remotePause(by)
        if (playing && !paused || busy || starting > 0) halts.note("Pausa: ${by.name()}")
        val coming = isActive()
        halted = true
        resumeOnFocus = false
        if (coming || connecting != null) setPausedState(true)
        saveSession()
    }

    fun setLongPause(minutes: Int) {
        require(minutes in LONG_PAUSE_OPTIONS)
        longPauseMinutes = minutes
        prefs.edit().putInt("longPauseMinutes", minutes).apply()
        if (playing && paused && target == null) setPausedState(true)   // vuelve a contar con el nuevo tiempo
    }

    fun changePauseOnOtherApp(v: Boolean) { pauseOnOtherApp = v; prefs.edit().putBoolean("pauseOnOtherApp", v).apply() }
    fun changeResumeAfterInterruption(v: Boolean) { resumeAfterInterruption = v; prefs.edit().putBoolean("resumeAfterInterruption", v).apply() }
    fun changePauseOnDisconnect(v: Boolean) { pauseOnDisconnect = v; prefs.edit().putBoolean("pauseOnDisconnect", v).apply() }

    /** Pausar calla la salida; quitar la pausa no la suelta: eso solo lo hace [letSound] (D-288). */
    private fun setPausedState(p: Boolean) {
        if (p) pauses++
        gate.pause(p)
        // D-29: la pausa deja la salida abierta (reanudar es instantáneo); si se alarga, se cierra para ahorrar batería.
        longPause?.cancel()
        rest?.cancel()
        resting = false
        if (p && playing) rest = scope.launch { delay(REST_MS); resting = true }
        val wait = longPauseMinutes * 60_000L
        longPause = if (p && playing && wait > 0) scope.launch {
            delay(wait)
            scope.launch { ops.withLock { if (playing && paused) suspendOutput() } }   // aparte: cerrar la salida cancela esta cuenta
        } else null
    }

    /** Pausa larga: cierra la salida y recuerda el punto. Con [ops] tomado. */
    private suspend fun suspendOutput() {
        val at = live?.position ?: 0.0
        stopLocked()
        parkAt(index, at)
        parked = false
        halts.note("Salida cerrada: $longPauseMinutes min en pausa")
        add("Pausa larga", "La salida se cerró tras $longPauseMinutes min en pausa (D-29). Al reanudar se reabre en ${time(at)}.")
    }

    /** Lo que se está abriendo va a sonar: nadie pidió Pausa ni Detener, ni entró una llamada, desde que se pidió. */
    private val wanted get() = !halted && !interrupted

    /** Suena o está por sonar (no cuenta la pausa, tampoco la de una canción que se está abriendo). Es lo que muestran los botones. */
    fun isActive(): Boolean = playing && !paused || (busy || starting > 0) && wanted

    /** Posición para la pantalla y la sesión: la que suena, o la guardada si la salida está cerrada en pausa. */
    fun positionSeconds(): Double = when {
        playing -> live?.position ?: 0.0
        busy && !suspended -> openingAt
        suspended -> resumeAt
        else -> 0.0
    }

    fun durationOf(i: Int): Double? =
        if (i == index && playing) live?.duration?.takeIf { it > 0 } ?: formats[i]?.seconds else formats[i]?.seconds

    /** Desde la sesión multimedia: ir a la pista [i] en [seconds]. */
    fun seekTo(i: Int, seconds: Double) {
        if (i == index && (playing || suspended)) seek(seconds) else playIndex(i, seconds)
    }

    fun seek(seconds: Double) {
        val i = index
        if (i < 0) return
        if (target != null) return remoteSeek(seconds)
        if (!playing && suspended) {   // en pausa larga: solo se mueve el punto de reanudación
            resumeAt = seconds.coerceAtLeast(0.0)
            return
        }
        live = live?.copy(position = seconds)   // la barra y la notificación no vuelven atrás mientras llega el dato real
        onSeekForTest?.let { it(seconds); return }
        if (stopping?.isActive == true || !playing && !busy && starting == 0) { halted = false; interrupted = false }   // detenida: moverla la vuelve a empezar
        val key = localKey
        scope.launch {
            ops.withLock {
                if (!playing && suspended) { resumeAt = seconds.coerceAtLeast(0.0); return@withLock }   // no se pudo abrir mientras tanto
                if (playing && withContext(Dispatchers.IO) { engine.seek(i, seconds) }) {
                    // Si la siguiente ya estaba encadenada, el motor volvió a esta pista: hay que volver a entregarla.
                    nextQueuedFor = -1
                    return@withLock
                }
                bind(key)
                fullStart(i, seconds)
            }
        }
    }

    fun stop(by: By = APP) {
        if (isActive() || playing || suspended) halts.note("Detener: ${by.name()}")
        halted = true
        askedSinceStop = false
        if (target == null) {   // calla en el acto: la operación en curso puede estar esperando al DAC
            resumeOnFocus = false
            setPausedState(true)
            asking?.cancel()   // nadie va a esperar el permiso
        }
        stopping = scope.launch {
            ops.withLock {
                if (target != null) { remoteHalt(stop = true); suspended = false; settleHalt(); return@withLock }
                stopLocked()
                suspended = false
                if (!askedSinceStop) abandonFocus()   // si ya se pidió otra, una llamada de mientras tanto todavía tiene que avisar que terminó
            }
        }
    }

    /** Cierra la salida: la música calla en el acto y lo demás no hace esperar a la pantalla ([quiet]). Con [ops] tomado. */
    private suspend fun stopLocked() {
        if (playing) add("Detenido", liveSummary())
        closed()
        quiet()
    }

    /** Ya no hay una salida abierta para lo que se ve ni para los avisos que lleguen. */
    private fun closed() {
        poll?.cancel()
        poll = null
        playing = false
        playingOutput = null
        directNow = false
        volumeControl = VolumeControl.NONE
        loudAsk = null
        gate.close()
        setPausedState(false)
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** Detiene el motor en otro hilo: puede estar leyendo una canción sin red, y eso son muchos segundos (D-344). */
    private suspend fun quiet() {
        if (engineUsed) withContext(Dispatchers.IO) { engine.stop() }   // si nunca sonó no se carga el motor por esto
    }

    /** Con [ops]: un cambio que cierra la salida y puede abrir otra. Mientras tanto la sesión no ve un detenido (D-299). */
    private suspend fun swapping(change: suspend () -> Unit) = ops.withLock { try { change() } finally { busy = false } }

    /**
     * La canción [i] queda en pausa en [at] con la salida cerrada, y se guarda: Reproducir sigue desde ahí (D-343). Con
     * [ops] tomado. [keepFocus]: todavía puede volver sola.
     */
    private fun parkAt(i: Int, at: Double, keepFocus: Boolean = false) {
        if (i in queue.indices) index = i
        decoderAt = index
        resumeAt = at
        suspended = true
        parked = true
        ended = false
        if (!keepFocus) abandonFocus()
        saveSession()
    }

    // ---------------------------------------------------------------- una salida que se pierde (D-343)

    /** Lo que se oía, según el motor: la canción (puede haber encadenado otra recién) y el punto. Antes de detenerlo. */
    private suspend fun heardNow(): Pair<Int, Double> {
        val e = withContext(Dispatchers.IO) { runCatching { JSONObject(engine.stats()).getJSONObject("engine") }.getOrNull() }
        val t = e?.optInt("trackId", index) ?: index
        val known = live?.position ?: 0.0
        return if (e == null || jumpTarget >= 0 || t !in queue.indices) index to known else t to e.optDouble("position", known)
    }

    /**
     * La salida [id] dejó de servir. Los avisos (Android, el motor, el cable) llegan en cualquier orden: vale el primero, y los
     * demás ya no encuentran nada sonando.
     */
    private fun outputLost(id: Int, what: String, notice: String) {
        scope.launch { swapping { if (playing && id == outputId && target == null) lose(what, notice, maybeBack = true) } }
    }

    /**
     * Guarda la canción y el punto, y la deja en pausa ahí. No salta a otra salida. Si la que se perdió sigue conectada (Android
     * cambió el códec o reinició el audio, un error USB pasajero), se reabre una vez en el mismo punto. Con [ops] tomado.
     */
    private suspend fun lose(what: String, notice: String, maybeBack: Boolean) {
        val key = soundKey
        val exclusive = playingOutput == Output.EXCLUSIVE
        val call = resumeOnFocus   // se perdió durante una llamada: al terminar puede seguir sola
        val again = maybeBack && !paused && comeback.mayTry()
        if (!again) message = notice
        val (i, at) = heardNow()
        add("Salida perdida", "$what · en ${time(at)}")
        halts.note("Salida perdida: $what" + (if (again) "; se intenta reabrir" else if (paused) "; ya estaba en pausa" else ""))
        busy = again
        openingAt = at
        stopLocked()
        parkAt(i, at, keepFocus = again || call)
        lostKey = key.takeIf { call }
        if (again) {
            delay(Comeback.SETTLE_MS)
            if (!halted && starting == 0 && comeback.mayTry() && sameOutput(key, exclusive)) {
                comeback.tried()
                bind(key)
                expected = key
                val back = try { openSong(i, resumeAt) } finally { expected = null }   // el punto pudo moverse mientras tanto
                if (back == Opening.STARTED) { add("Salida reabierta", "En el mismo punto, ${time(openingAt)}"); return }
                parkAt(i, openingAt)
            } else abandonFocus()
            setPausedState(false)   // con la salida cerrada, la pausa es [suspended]
        }
        fail(notice)
    }

    /** La canción elegida todavía se abre o espera su turno: lo que suene es de la anterior. */
    private val onItsWay get() = starting > 0 || busy && !playing

    /** Las salidas para las que se pidió: la de la que se abre y la de la última que espera. Sin contar el altavoz, que no se va. */
    private val boundComing get() = listOfNotNull(bound, boundNext.takeIf { starting > 0 && it != SPEAKER })

    /** Está en camino y va a sonar al llegar. */
    private val coming get() = isActive() && target == null && onItsWay

    /**
     * Se desconectó la salida mientras llegaba la canción elegida. Lo mismo que si sonara: la anterior calla en el acto y la elegida
     * queda en pausa en su punto, sin pasar a otra salida ni sonar sola si la de antes vuelve (D-343).
     */
    private fun loseComing(what: String, notice: String) {
        pause { what }
        silenceNotice = notice.also { message = it }
        add("Salida perdida", "$what, mientras se abría otra canción")
    }

    /** Sin aviso de Android puede ser un corte pasajero (cambió el códec): calla lo que quedaba, y al llegar la elegida se ve si volvió. */
    private fun quietIfGone() {
        if (coming && !playing && playingOutput != null && localOutputs.none { it.key == soundKey && it.connected }) gate.arm()
    }

    /** La salida [key] sigue conectada y es donde sonaría ahora; en [exclusive], además, sin tener que pedir permiso. */
    private fun sameOutput(key: String, exclusive: Boolean = false): Boolean {
        syncDevice()
        if (localKey != key || localOutputs.none { it.key == key && it.connected }) return false
        return !exclusive || usb.findAudioDevices().firstOrNull()?.let(usb::allowed) == true
    }

    /** Lo que Android abrió es la salida [key]. Sin saber cuál es (0), se le cree. */
    private fun openedOn(key: String, deviceId: Int): Boolean {
        val type = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == deviceId }?.type ?: return deviceId == 0
        return when (localOutputs.firstOrNull { it.key == key }?.kind) {
            LocalKind.BLUETOOTH -> type in BT_TYPES
            LocalKind.WIRED -> type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            LocalKind.SPEAKER -> type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE
            LocalKind.USB -> type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            null -> false
        }
    }

    // ---------------------------------------------------------------- foco de audio (D-116)

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setWillPauseWhenDucked(false)   // los avisos cortos los atenúa Android en Compartido/Sistema; en Exclusivo no pasan por el DAC
        .setOnAudioFocusChangeListener({ change -> onFocusChange(change) }, Handler(Looper.getMainLooper()))
        .build()

    private fun requestFocus(): Boolean {
        if (hasFocus) return true
        hasFocus = am.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!hasFocus) {
            silenceNotice = str(R.string.pl_focus_denied).also { message = it }
            resumeOnFocus = resumeAfterInterruption   // si es una llamada, al colgar vuelve el foco
            add("Foco de audio", "Denegado")
            halts.note("Pausa: Android negó el foco de audio")
        }
        return hasFocus
    }

    private fun abandonFocus() {
        am.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
        resumeOnFocus = false
        lostKey = null
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> if (target == null) {
                hasFocus = false
                if (isActive() && pauseOnOtherApp) { pause { "otra app empezó a reproducir (foco de audio)" }; add("Foco de audio", "Otra app empezó a reproducir: pausa.") }
                else if (isActive()) add("Foco de audio", "Otra app empezó a reproducir: Nimbeat sigue (ajuste).")
                resumeOnFocus = false
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus = false   // reproducir a mano durante la interrupción lo vuelve a pedir
                if (isActive() && target == null) {
                    interrupted = busy || starting > 0
                    setPausedState(true)
                    saveSession()
                    resumeOnFocus = resumeAfterInterruption
                    add("Foco de audio", "Pausa pasajera (llamada, navegador o asistente).")
                    halts.note("Pausa pasajera: llamada, navegador o asistente (foco de audio)")
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (resumeOnFocus && onItsWay) {   // la elegida todavía no llega: sonará al llegar, sin que vuelva la anterior
                    interrupted = false
                    setPausedState(false)
                }
                else if (resumeOnFocus && playing && paused) { resume(); add("Foco de audio", "Se recuperó: sigue la reproducción.") }
                else if (resumeOnFocus && suspended && !busy && lostKey?.let { sameOutput(it) } == true) {
                    add("Foco de audio", "Se recuperó, y la salida que se cortó también: sigue la reproducción.")
                    play()
                }
                resumeOnFocus = false
            }
        }
    }

    // ---------------------------------------------------------------- salida

    fun selectOutput(o: Output) {
        if (o == output) return
        scope.launch {
            swapping {
                val wasPlaying = playing && target == null   // en su turno: mientras esperaba se pudo detener
                val at = live?.position ?: 0.0
                busy = wasPlaying
                openingAt = at
                bind(soundKey)
                stopLocked()
                // Automático conserva el DAC si ya lo tiene: Android no podría usarlo hasta reconectar el cable.
                val keepsDac = o == Output.EXCLUSIVE || o == Output.AUTO
                if (dacName != null && !keepsDac) releaseDac("cambio a ${o.label}")
                if (o == Output.SYSTEM || o == Output.EXCLUSIVE) mixer.clear()
                autoExclusive = o == Output.AUTO && (dacName != null || releasedDac)
                output = o
                saveProfile()
                warning = if (o == Output.SHARED && releasedDac)
                    str(R.string.pl_release_dac) else null
                warning?.let { add("Aviso", it) }
                if (wasPlaying && index >= 0 && target == null) fullStart(index, at)
            }
        }
    }

    /** Usar o no la salida directa al Quad DAC (D-138). Si suena por los audífonos con cable, se reabre en el mismo punto. */
    fun changeQuadDirect(on: Boolean) {
        if (on == quadDirect) return
        quadDirect = on
        prefs.edit().putBoolean("quadDirect", on).apply()
        if (!on) directNote = null
        if (localKey == WIRED) reopenHere(if (on) "Quad DAC directo: encendido" else "Quad DAC directo: apagado")
    }

    fun setDsdPreference(d: DsdPref) {
        dsdPref = d
        saveProfile()
    }

    /** Permiso para quitarle bits, con dither, a lo que el DAC no puede recibir entero (D-292). Vale desde la próxima vez que se abra la salida. */
    fun changeReduceBits(on: Boolean) {
        reduceBits = on
        saveProfile()
    }

    private fun clockKey(report: JSONObject) = "clock:" + report.optString("id")

    /**
     * Avanzado (D-115): fuerza una fuente de reloj del DAC (-1 = automático). Se guarda para ese modelo de DAC y,
     * si suena en exclusivo, se reabre en el mismo punto.
     */
    fun selectClock(id: Int) {
        val r = usbReport ?: return
        if (id == clockChoice) return
        scope.launch {
            swapping {
                prefs.edit().apply { if (id < 0) remove(clockKey(r)) else putInt(clockKey(r), id) }.apply()
                usbReport = JSONObject(withContext(Dispatchers.IO) { engine.usbSetClock(id) })
                add("Reloj del DAC", if (id < 0) "Automático" else "Fuente $id elegida a mano (se guarda para este modelo)")
                if (playing && playingOutput == Output.EXCLUSIVE) {
                    val at = live?.position ?: 0.0
                    busy = true
                    openingAt = at
                    bind(soundKey)
                    stopLocked()
                    fullStart(index, at)
                }
            }
        }
    }

    /**
     * Cambia el modo de volumen en exclusivo. Si cambia la forma de enviar el DSD, se reabre en el mismo punto. Con una canción
     * abriéndose no hace falta nada más: usa el modo nuevo ([startExclusive]).
     */
    fun selectVolumeMode(m: VolumeMode) {
        if (m == volumeMode) return
        val reopen = playing && playingOutput == Output.EXCLUSIVE && source?.dsd == true &&
            (m == VolumeMode.SOFTWARE || volumeMode == VolumeMode.SOFTWARE)
        volumeMode = m
        loudFrom = null
        saveProfile()
        add("Volumen en exclusivo", m.label)
        if (reopen) reopenHere("Volumen en exclusivo")
        else if (playing && playingOutput == Output.EXCLUSIVE) {
            setupVolume(lastWire)
            pushVolume()
            source?.let { path = buildPath(it) }
        }
    }

    /**
     * El volumen no se puede bajar, la barra pide menos que el máximo y nadie confirmó que suene así (D-340). Con la barra en 0 no
     * hay nada que preguntar: calla.
     */
    private fun tooLoud() = volumeControl == VolumeControl.FIXED && exclusiveVolume > 0f && exclusiveVolume < 1f &&
        exclusiveVolume < (loudFrom ?: 1f)

    /** El volumen es fijo y no hay nada que mover: suena al máximo. En 0, o mientras se pregunta, la barra sí se mueve. */
    val volumeStuck: Boolean get() = volumeControl == VolumeControl.FIXED && exclusiveVolume > 0f && loudAsk == null

    /** En pausa, con un aviso que ofrece bajar el volumen de otra forma o confirmar. No toca la ganancia. */
    private fun askLoud() {
        gate.block()
        if (volumeMode == VolumeMode.SOFTWARE) return   // un DSD que empezó antes de elegir Software: ya se reabre convertido
        resumeOnFocus = false
        setPausedState(true)
        // En Automático solo pasa con DSD sin convertir (D-26): lo que lo baja es Software.
        loudAsk = if (volumeMode == VolumeMode.DAC && source?.dsd != true) VolumeMode.AUTO else VolumeMode.SOFTWARE
        silenceNotice = str(if (volumeMode == VolumeMode.DAC) R.string.pl_loud_dac else R.string.pl_loud_dsd).also {
            if (message != it) { add("En pausa por el volumen", it); halts.note("Pausa: sonaría al máximo del DAC") }
            message = it
        }
    }

    /** Confirma que suene al máximo del DAC. Vale hasta desconectarlo, cambiar el modo de volumen o bajar la barra. */
    fun playLoud() {
        if (loudAsk == null) return
        loudFrom = exclusiveVolume
        add("Volumen", "Se confirmó que suene al máximo del DAC")
        if (playing) pushVolume()
        play()
    }

    /** Cambia al modo de volumen que ofrece el aviso y sigue la canción. */
    fun playSofter() {
        val mode = loudAsk ?: return
        loudAsk = null
        halted = false
        interrupted = false   // la reapertura no pasa por [play], que es quien lo borra
        val dsd = source?.dsd == true
        selectVolumeMode(mode)
        if (!playing || !dsd) play()   // con DSD, la reapertura ya la hace sonar
    }

    // ---------------------------------------------------------------- volumen (D-26)

    /** Barra de volumen: 0..1. En exclusivo mueve el volumen de Nimbeat (USB o digital); si no, el de Android. */
    fun setVolume(v: Float) {
        val x = v.coerceIn(0f, 1f)
        when (volumeControl) {
            VolumeControl.HARDWARE, VolumeControl.SOFTWARE, VolumeControl.FIXED, VolumeControl.NONE -> {
                exclusiveVolume = x
                if (x < (loudFrom ?: 0f)) loudFrom = null
                if (target == null) pushVolume()
            }
            VolumeControl.ANDROID -> {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(x * max), 0)
                androidVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.coerceAtLeast(1)
            }
            VolumeControl.REMOTE -> {
                remoteVolume = x
                remoteCommandAt = System.currentTimeMillis()
                remoteVolumeJob?.cancel()
                remoteVolumeJob = scope.launch { delay(120); runCatching { renderer?.setVolume(x) } }
            }
        }
    }

    /** Al soltar la barra: se guarda y se actualiza la ruta de señal. */
    fun commitVolume() {
        if (volumeControl != VolumeControl.REMOTE) saveProfile()
        if (volumeControl == VolumeControl.SOFTWARE || volumeControl == VolumeControl.HARDWARE || volumeControl == VolumeControl.FIXED) {
            add("Volumen", volumeText())
            source?.let { path = buildPath(it) }
        }
    }

    /** Volumen desde la sesión multimedia (botones con la app cerrada, D-116): [steps] de 0 a [VOLUME_STEPS]. */
    fun setVolumeSteps(steps: Int) {
        if (volumeControl != VolumeControl.HARDWARE && volumeControl != VolumeControl.SOFTWARE && volumeControl != VolumeControl.REMOTE) return
        setVolume(steps.coerceIn(0, VOLUME_STEPS).toFloat() / VOLUME_STEPS)
        commitVolume()
    }

    fun volumeSteps(): Int = Math.round((if (volumeControl == VolumeControl.REMOTE) remoteVolume else exclusiveVolume) * VOLUME_STEPS)

    /** Botones de volumen del teléfono. true si Nimbeat los usó (en exclusivo, Android no controla el DAC). */
    fun onVolumeKey(up: Boolean): Boolean {
        if (!playing) return false
        return when (volumeControl) {
            VolumeControl.HARDWARE, VolumeControl.SOFTWARE, VolumeControl.REMOTE -> {
                setVolume((volumeSteps() + if (up) 1 else -1).toFloat() / VOLUME_STEPS)
                commitVolume()
                true
            }
            VolumeControl.FIXED -> {
                if (volumeStuck) message = str(R.string.pl_fixed_volume)
                else if (up && exclusiveVolume <= 0f) {   // callada: subirla pregunta
                    setVolume(1f / VOLUME_STEPS)
                    commitVolume()
                }
                true
            }
            else -> false
        }
    }

    fun volumeText(): String = when (volumeControl) {
        VolumeControl.NONE -> str(R.string.pl_vol_nimbeat, dbText(exclusiveVolume))
        VolumeControl.HARDWARE -> str(R.string.pl_vol_hw, dbText(exclusiveVolume))
        VolumeControl.SOFTWARE -> if (exclusiveVolume >= 1f) str(R.string.pl_digital_100)
            else str(R.string.pl_vol_digital, dbText(exclusiveVolume))
        VolumeControl.FIXED -> if (exclusiveVolume <= 0f) str(R.string.pl_vol_fixed_zero) else str(R.string.pl_vol_fixed, if (source?.dsd == true) str(R.string.pl_dsd_unconverted) else str(R.string.volmode_dac))
        VolumeControl.ANDROID -> str(R.string.pl_vol_android, Math.round(androidVolume * 100))
        VolumeControl.REMOTE -> str(R.string.pl_vol_remote, target?.name ?: str(R.string.pl_the_device), Math.round(remoteVolume * 100))
    }

    private suspend fun readDacVolume() { usbVolume = withContext(Dispatchers.IO) { runCatching { JSONObject(engine.usbVolume()) }.getOrNull() } }

    /** Decide qué controla el volumen para la salida que acaba de abrirse. */
    private fun setupVolume(w: JSONObject?) {
        val out = playingOutput
        if (out == Output.EXCLUSIVE) {
            val hw = dacVolume
            val pcm = w != null && !w.optBoolean("dop") && !w.optBoolean("nativeDsd")
            volumeControl = when (volumeMode) {
                VolumeMode.AUTO -> if (hw) VolumeControl.HARDWARE else if (pcm) VolumeControl.SOFTWARE else VolumeControl.FIXED
                VolumeMode.DAC -> if (hw) VolumeControl.HARDWARE else VolumeControl.FIXED
                VolumeMode.SOFTWARE -> if (pcm) VolumeControl.SOFTWARE else VolumeControl.FIXED
            }
        } else if (out != null) {
            volumeControl = VolumeControl.ANDROID
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            androidVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.coerceAtLeast(1)
        } else {
            volumeControl = VolumeControl.NONE
        }
    }

    /** Aplica el volumen a la salida abierta. En el DAC, espera a que lo acepte. */
    private suspend fun applyVolume() {
        when (volumeControl) {
            VolumeControl.SOFTWARE -> gate.digital(gainOf(exclusiveVolume), lift = dacVolume && dacLowered)
            VolumeControl.HARDWARE -> gate.dac(if (exclusiveVolume <= 0f) -200.0 else dbOf(exclusiveVolume), mute = exclusiveVolume <= 0f)
            VolumeControl.NONE, VolumeControl.REMOTE -> {}   // no hay salida abierta aquí: al abrirse se aplica
            // Sin [playing], la que suena ya se está cambiando por otra: calla sin preguntar, y la que llega aplica su volumen.
            VolumeControl.FIXED -> if (tooLoud() && playing) askLoud() else {
                if (loudAsk != null) clearSilenceNotice()   // la barra se movió a 0 o al 100 %: ya no hay nada que preguntar
                gate.digital(1.0, mute = exclusiveVolume <= 0f || tooLoud())
            }
            VolumeControl.ANDROID -> gate.digital(1.0)
        }
    }

    private fun pushVolume() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { applyVolume() }   // en el acto; solo espera al DAC
    }

    private suspend fun releaseDac(why: String) {
        if (dacName == null) return
        gate.connected(0)
        val r = withContext(Dispatchers.IO) {
            engine.stop()
            engine.usbDetach()
            usb.releaseToSystem(engine::usbReconnectKernel)
        }
        add("DAC liberado ($why)", r)
        dacName = null
        usbReport = null
        releasedDac = true
    }

    /** La conexión con el DAC ya no existe: se suelta lo que quedaba de ella. */
    private suspend fun dropDac() {
        gate.connected(0)
        withContext(Dispatchers.IO) {
            if (engineUsed) engine.usbDetach()
            usb.close()
        }
        dacName = null
        usbReport = null
    }

    /** El permiso USB, si falta. No se espera para siempre: sin respuesta o si se pide Detener, es un no, y la canción no pierde su punto. */
    private suspend fun askPermission(dev: UsbDevice): Boolean {
        var given = false
        val ask = scope.launch { given = usb.requestPermission(dev) }
        asking = ask
        if (withTimeoutOrNull(PERMISSION_WAIT_MS) { ask.join() } == null) ask.cancel()
        asking = null
        return given
    }

    /** Toma el DAC en modo exclusivo (pide permiso si hace falta). */
    private suspend fun attachDac(): String? {
        if (dacName != null && usb.device != null) {
            // Si el DAC se reconectó (o se reinició) sin que llegara el aviso de Android, la conexión vieja ya no sirve.
            val name = usb.device?.deviceName
            if (usb.findAudioDevices().any { it.deviceName == name }) return null
            dropDac()
            add("DAC USB", "La conexión anterior con el DAC ya no existe (se reconectó): se abre de nuevo.")
        }
        val dev = usb.findAudioDevices().firstOrNull() ?: return str(R.string.pl_no_dac)
        if (!askPermission(dev)) return str(R.string.pl_no_dac_perm)
        var report = withContext(Dispatchers.IO) {   // tomar sus interfaces y leer sus relojes: órdenes que un DAC puede tardar en contestar
            engine.usbDetach()
            usb.open(dev)?.let { JSONObject(engine.usbAttach(it.first, it.second)) }
        } ?: return str(R.string.pl_dac_open_denied)
        gate.connected(report.optInt("connection"))
        val saved = prefs.getInt(clockKey(report), -1)
        if (saved >= 0) {
            report = JSONObject(withContext(Dispatchers.IO) { engine.usbSetClock(saved) })
            add("Reloj del DAC", "Elegido a mano para este modelo: fuente $saved (Avanzado)")
        }
        usbReport = report
        heldDac = usbKey(dev)
        loudFrom = null
        dacName = listOfNotNull(dev.manufacturerName, dev.productName).joinToString(" ").ifBlank { usb.describe(dev) }
        add("DAC USB: ${usb.describe(dev)}", report.toString(2))
        return null
    }

    private fun usbDacDevice(): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull(AndroidMixer::isUsb)

    // ---------------------------------------------------------------- arranque

    /** Cómo terminó un intento de abrir una canción. */
    private enum class Opening { STARTED, NO_SONG, NO_NETWORK, NO_OUTPUT }

    /**
     * Abre la pista [i] desde cero, la lleva a [at] segundos y abre la salida. Si no se puede, queda en pausa en ese punto, sin nada
     * de la anterior en pantalla: Reproducir lo intenta otra vez (D-343). Con [ops] tomado.
     */
    private suspend fun fullStart(i: Int, at: Double) {
        if (target != null) return remoteStart(i, at)
        if (openSong(i, at) != Opening.STARTED) notStarted(i, at)
    }

    /**
     * La salida puede ser todavía la de la canción anterior: se cierra después, en su turno, porque puede tardar y lo que se ve ya es
     * una canción en pausa. Si antes empezó otra, no hay nada que cerrar.
     */
    private fun notStarted(i: Int, at: Double) {
        halts.note("Quedó en pausa: " + (notOpened?.let { "la canción no se abrió (${it.why})" } ?: "no se abrió la salida${message?.let { " ($it)" }.orEmpty()}"))
        closed()
        lastWire = null; lastUsb = null; lastAaudio = null; lastMix = null
        signal = null
        path = null
        live = null
        source = formats[i]
        parkAt(i, at)
        scope.launch { ops.withLock { if (!playing) quiet() } }
    }

    /** Lo de [fullStart], sin decidir qué pasa si no se puede: el aviso ya está puesto. Con [ops] tomado. */
    private suspend fun openSong(i: Int, at: Double): Opening {
        syncDevice()
        if (!wanted) setPausedState(true)   // lo que quede de la anterior calla, y se ve en pausa mientras se abre
        busy = true
        openingAt = at
        opening = i
        try {
            poll?.cancel()
            poll = null
            playing = false
            jumpTarget = -1
            suspended = false
            ended = false
            if (boundGone()) { quiet(); return Opening.NO_OUTPUT }
            val t = queue[i]
            val opened = openWithFallback(i) { engine.openFile(it, i) }
            val info = opened.json
            notOpened = opened.trouble
            opened.trouble?.let { trouble ->
                fail(str(R.string.pl_cant_open_x, t.name, whyNot(opened, queue[i].uri)))
                add("Motivo", trouble.why)
                return if (trouble.kind == OpenTrouble.Kind.SONG) Opening.NO_SONG else Opening.NO_NETWORK
            }
            val src = parseSource(info)
            formats[i] = src
            index = i
            decoderAt = i
            source = src
            loadMeta(i)
            add("Pista ${i + 1}: ${queue[i].name}", info.toString(2))
            if (at > 0) withContext(Dispatchers.IO) { engine.seek(i, at) }   // lee el archivo: sin red puede tardar
            return if (startOutput(src, at)) Opening.STARTED else Opening.NO_OUTPUT
        } finally {
            busy = false
            opening = -1
            if (!playing && wakeLock.isHeld) wakeLock.release()   // no se pudo abrir: el teléfono puede dormir
        }
    }

    /** Prepara el motor para la pista actual y abre la salida elegida. Con [ops] tomado. */
    private suspend fun startOutput(src: Source, at: Double = 0.0): Boolean {
        // La salida se fue y volvió mientras se abría el archivo: los ajustes y el camino son los suyos, no los del teléfono.
        if (bound != null && bound != localKey) syncDevice()
        live = Live(at, src.seconds, 0, 0, "")   // mientras espera al DAC no queda la posición de la anterior
        engineUsed = true
        gate.arm()   // la salida arranca callada: la suelta began()
        engine.setDsp(dsp.engineConfig())
        engine.setReplayGain(rgEngineMode(), rgUntaggedDb, rgPreventClip)
        clips = 0
        lastCut = -1
        nextQueuedFor = -1
        nextTry.clear()
        gaplessNext = null
        btPlaying = null
        if (boundGone()) return false   // se fue mientras se abría el archivo
        val ok = if (!deviceKey.startsWith("usb:")) startPhone(src)
        else when (output) {
            Output.AUTO -> startAuto(src)
            Output.EXCLUSIVE -> startExclusive(src)
            Output.SHARED -> startAndroid(src, shared = true, auto = false)
            Output.SYSTEM -> startAndroid(src, shared = false, auto = false)
        }
        return ok   // la siguiente la pide [pollStats], que empieza ya: así los botones no esperan a que la nube la entregue
    }

    /**
     * Las salidas del teléfono (altavoz, con cable, Bluetooth). Con audífonos con cable en un LG con Quad DAC, primero la
     * salida directa (D-138); si Android no la da (otra app la tiene, un efecto activo), la normal, y se dice por qué.
     */
    private suspend fun startPhone(src: Source): Boolean {
        if (localOutputs.any { it.key == localKey && it.kind == LocalKind.BLUETOOTH }) return startBluetooth(src, localKey)
        if (!(quadDacPhone && quadDirect && localKey == WIRED)) {
            directNote = null
            return startAndroid(src, shared = false, auto = true, deviceIdOverride = localDeviceId)
        }
        // Las frecuencias de la salida directa: lo demás lo remuestrea Nimbeat; el DSD va a PCM. Si al final suena por la
        // salida normal, el motor ya quedó preparado así (Android mezcla igual).
        val w = prepare(NativeEngine.DsdMode.DOP, DIRECT_RATES, dsdToPcm = true) ?: return false
        val r = withContext(Dispatchers.IO) { JSONObject(engine.directStart()) }
        if (!r.has("error")) {
            directNote = null
            add("Salida · Quad DAC directo", "Cable: ${w.toString(2)}\nDirecta: ${r.toString(2)}")
            lastWire = w; lastUsb = null; lastAaudio = r; lastMix = null
            signal = signalOf(w)
            directNow = true
            began(Output.SYSTEM, w)
            path = buildPath(src)
            volumeNote()
            return true
        }
        val reason = r.optString("reason")
        add("Quad DAC directo: no se pudo", "$reason: ${r.optString("error")}")
        directNote = when (reason) {
            "busy" -> str(R.string.pl_quad_busy)
            "rate" -> str(R.string.pl_quad_rate, khz(w.getInt("sampleRate")))
            "unavailable" -> str(R.string.pl_quad_unavailable, r.optString("error"))
            else -> str(R.string.pl_quad_refused, r.optString("error"))
        }
        val ok = startAndroid(src, shared = false, auto = true, deviceIdOverride = localDeviceId, prepared = w)
        if (ok) directNote?.let { warning = it }
        return ok
    }

    // ---------------------------------------------------------------- códec Bluetooth (D-139, D-345, D-346)

    /** La dirección de unos audífonos Bluetooth a partir de su clave de salida, o null si Android no la da. */
    fun btAddress(key: String): String? = key.removePrefix("bt:").takeIf { key.startsWith("bt:") && BtCodecs.isAddress(it) }

    /** La clave de ahora de una salida que se abrió con [key]: al dar el permiso, la de unos audífonos cambia. */
    fun outputKey(key: String): String = btAliases[key] ?: key

    /** Hay permiso para los audífonos. Las pantallas se enteran cuando cambia. */
    fun btAllowed(): Boolean = btAllowed || bt.hasPermission()

    /** El permiso de los audífonos se dio o se quitó: se vuelven a mirar, sin tocar lo que suena. */
    fun permissionsChanged() {
        val now = bt.hasPermission()
        if (now == btAllowed) return
        btAllowed = now
        if (now) str(R.string.bt_no_nearby).let { why ->   // lo que decía que falta ya no es cierto (la música no se toca)
            btSaid.entries.removeAll { why in it.value }
            if (btNote?.contains(why) == true) { if (warning == btNote) warning = null; btNote = null; refreshPath() }
        }
        if (!playing && !busy) syncDevice() else refreshShown()
        localOutputs.filter { it.kind == LocalKind.BLUETOOTH && it.connected }.forEach { o -> scope.launch { refreshBt(o.key) } }
    }

    /**
     * Lo guardado de unos audífonos (nombre, códec y ecualizador) cuando Android tapaba su dirección pasa a la clave con la
     * dirección, y lo que suena en ellos sigue siendo de la misma salida.
     */
    private fun adoptBt(key: String, name: String) {
        val address = btAddress(key) ?: return
        for (old in listOf("bt:" + BtCodecs.mask(address), "bt:$name")) {
            names[old]?.let { n ->
                if (key in names && old != "bt:$name") return@let
                if (key !in names) names[key] = n
                if (old == "bt:$name") names.remove(old)   // otros audífonos iguales no heredan el nombre
                prefs.edit().putString("names", JSONObject(names.toMap()).toString()).apply()
            }
            listOf("btCodec:", "dsp:").forEach { kind ->
                val saved = prefs.getString(kind + old, null)
                if (saved != null && !prefs.contains(kind + key)) { prefs.edit().putString(kind + key, saved).apply(); btProfiles.remove(key) }
            }
            if (localOutputs.any { it.key == old }) btAliases[old] = key
            if (localKey == old) localKey = key
            if (localChoice == old) localChoice = key
            if (soundKey == old) soundKey = key
            if (bound == old) bound = key
        }
    }

    /**
     * Al reconectar unos audífonos se olvida la calidad pedida, y se vuelve a pedir. Cambiar el códec también los hace irse y volver:
     * eso no es otra conexión ([BtAsks]), o se pediría sin fin.
     */
    private fun watchBt(now: List<LocalOutput>) {
        // Con otro número de dispositivo se fueron y volvieron entre dos miradas.
        localOutputs.filter { o -> o.kind == LocalKind.BLUETOOTH && now.none { it.key == o.key && it.deviceId == o.deviceId } }.forEach { btAsks.gone(it.key) }
        now.forEach { o ->
            when (btAsks.back(o.key)) {
                BtAsks.Back.NEW -> { btAsked.remove(o.key); btStatus.remove(o.key); btSaid.remove(o.key) }
                BtAsks.Back.LOST -> if (btAsked.remove(o.key) != null) {   // estuvieron fuera demasiado para afirmar que quedó
                    btStatus.remove(o.key)
                    btAsks.last(o.key)?.let { btSaid[o.key] = str(R.string.bt_said_gone, it.text) }
                }
                BtAsks.Back.BLINK, null -> {}
            }
        }
    }

    private fun usesLe(key: String) = localOutputs.any { it.key == key && it.leAudio }

    fun btProfileOf(key: String): BtProfile = btProfiles.getOrPut(key) { BtProfile.of(prefs.getString("btCodec:$key", null)) }

    /** Guarda el perfil de códec de estos audífonos y lo aplica (si suenan, se reabre en el mismo punto). */
    fun setBtProfile(key: String, p: BtProfile) {
        btProfiles[key] = p
        prefs.edit().putString("btCodec:$key", p.json()).apply()
        if (p.mode != BtProfile.Mode.SYSTEM) applyBtNow(key) else { btTurn++; btAsks.forget(key); btSaid.remove(key) }
    }

    /**
     * Aplica ya el perfil y deja en [btSaid] qué pasó. Si suenan esos audífonos y hay algo que cambiar, reabre en el mismo punto;
     * si no suenan, pone el modo Fijo directamente.
     */
    fun applyBtNow(key: String) {
        val turn = ++btTurn
        val wait = str(R.string.bt_applying)
        btSaid[key] = wait
        scope.launch {
            delay(250)   // por si se eligen varias cosas seguidas
            btWork.withLock {
                if (turn != btTurn) return@launch   // se eligió otra cosa mientras tanto: vale la última
                btAsks.forget(key)   // lo pide la persona: se pide aunque ya se hubiera pedido
                if (!(playing && target == null && localKey == key)) { applyFixed(key); return@launch refreshBt(key) }
                val done = settledBt(key)
                if (done != null) { btSaid[key] = done; return@launch }
                btAsked.remove(key)
            }
            reopenHere("Códec Bluetooth")
            yield()
            ops.withLock { }   // ya se reabrió, o no se pudo
            if (btSaid[key] == wait) message?.let { btSaid[key] = it } ?: btSaid.remove(key)
        }
    }

    /** Suena en estos audífonos: por qué no hace falta reabrir (ya está así, o no se puede), o null si hay algo que cambiar. */
    private suspend fun settledBt(key: String): String? {
        val p = btProfileOf(key)
        val st = readBt(key) ?: return str(R.string.bt_said_no, whyNoBt(key))
        val cap = BtPlan.cap(st, p) ?: return str(R.string.bt_said_no, str(R.string.bt_not_askable))
        val rates = BtPlan.rates(st, p, cap)
        // Según la canción: con el mismo códec, el motor elegiría la misma frecuencia que ya le entrega.
        val rate = if (p.mode == BtProfile.Mode.FIXED) rates.first() else lastWire?.optInt("sampleRate")?.takeIf { it in rates && cap.type == st.current.type }
        if (rate == null || rate != lastWire?.optInt("sampleRate") || !BtPlan.sure(st.current, BtPlan.want(st, p, cap, rate))) return null
        return str(R.string.bt_said_same, st.current.text)
    }

    /** El códec de estos audífonos, con la calidad pedida si Android no la dice; null si no se puede leer. */
    private suspend fun readBt(key: String): BtCodecs.Status? {
        val addr = btAddress(key)?.takeUnless { usesLe(key) } ?: return null
        val read = withContext(Dispatchers.IO) { bt.status(addr) } ?: return null
        if (read.current.type != BtCodecs.LDAC) btAsked.remove(key)   // si después vuelve a LDAC, no será por lo que se pidió
        val st = read.copy(current = read.current.asking(btAsked[key]))
        if (btStatus[key]?.current?.raw != st.current.raw) add("Códec Bluetooth (${nameOfKey(key)})", "Android informa: ${st.current.raw}")
        btStatus[key] = st
        btError.remove(key)
        return st
    }

    private suspend fun whyNoBt(key: String): String {
        if (usesLe(key)) return str(R.string.bt_le)
        val addr = btAddress(key) ?: return str(if (bt.hasPermission()) R.string.pl_bt_no_address else R.string.bt_no_nearby)
        return withContext(Dispatchers.IO) { bt.statusError(addr) } ?: str(R.string.bt_failed)
    }

    /** Vuelve a leer el códec de estos audífonos; si suenan, también se corrige lo que dice la ruta. */
    suspend fun refreshBt(key: String) {
        val st = readBt(key)
        if (st == null) {
            btStatus.remove(key)
            if (btAddress(key) != null) btError[key] = whyNoBt(key)
            return
        }
        val src = source ?: return
        if (playing && target == null && soundKey == key && btPlaying != st.current) { btPlaying = st.current; path = buildPath(src) }
    }

    /** Pide [want] y cuenta cómo quedó. La calidad queda anotada, porque muchos teléfonos no la informan después. */
    private suspend fun askBt(key: String, address: String, want: BtCodecs.Config): BtCodecs.Result {
        btAsks.begin(key, want)
        var refused = false
        val r = try { withContext(Dispatchers.IO) { bt.apply(address, want) }.also { refused = it is BtCodecs.Result.Refused } } finally { btAsks.end(key, refused) }
        val got = when (r) { is BtCodecs.Result.Done -> r.status; is BtCodecs.Result.Ignored -> r.status; is BtCodecs.Result.Refused -> null }
        if (got?.current?.type == BtCodecs.LDAC && want.type == BtCodecs.LDAC && want.specific1 in BtCodecs.LDAC_QUALITIES) btAsked[key] = want.specific1
        fun BtCodecs.Status.noted() = copy(current = current.asking(btAsked[key])).also { btStatus[key] = it }
        val told = when (r) {
            is BtCodecs.Result.Done -> BtCodecs.Result.Done(r.status.noted())
            is BtCodecs.Result.Ignored -> BtCodecs.Result.Ignored(r.status?.noted())
            is BtCodecs.Result.Refused -> r
        }
        add("Códec Bluetooth (${nameOfKey(key)})", "Pedido ${want.text}: " + when (told) {
            is BtCodecs.Result.Done -> "quedó ${told.status.current.text}\n${told.status.current.raw}"
            is BtCodecs.Result.Ignored -> told.status?.current?.let { "Android lo aceptó pero quedó ${it.text}\n${it.raw}" } ?: "Android lo aceptó, pero después no dijo con qué códec van"
            is BtCodecs.Result.Refused -> "no se pudo: ${told.why}" + (bt.lastError?.let { "\n$it" } ?: "")
        })
        btSaid[key] = when (told) {
            is BtCodecs.Result.Done -> str(R.string.bt_said_done, told.status.current.text)
            is BtCodecs.Result.Ignored -> notDone(key, want, told)
            is BtCodecs.Result.Refused -> str(R.string.bt_said_no, told.why)
        }
        return told
    }

    /** Se pidió [want] y no quedó. Si Android dejó de contestar no se sabe, y no se culpa a los audífonos ni al teléfono. */
    private fun notDone(key: String, want: BtCodecs.Config, r: BtCodecs.Result.Ignored): String =
        r.status?.let { str(R.string.pl_bt_ignored, want.text, it.current.text) }
            ?: str(if (localOutputs.any { it.key == key && it.connected }) R.string.bt_said_unknown else R.string.bt_said_gone, want.text)

    /** No se le pide [want] otra vez a unos audífonos que van con [now] ([BtAsks]): lo que hay que decir, si hay algo. */
    private fun notAsked(key: String, want: BtCodecs.Config, now: BtCodecs.Config): String? = when {
        btAsks.gaveUp(key) -> str(R.string.bt_said_gave_up).also { btSaid[key] = it }
        btAsks.last(key) == want && !BtPlan.accepted(now, want) -> str(R.string.pl_bt_ignored, want.text, now.text)
        else -> null   // sigue valiendo lo que se dijo al pedirlo
    }

    /** Modo Fijo: al conectar los audífonos (o al pedirlo), pone el códec elegido sin esperar a reproducir. [tell]: decir también que ya estaba. */
    private suspend fun applyFixed(key: String, tell: Boolean = true) {
        val p = btProfileOf(key)
        if (p.mode == BtProfile.Mode.FOLLOW) btSaid[key] = str(R.string.bt_said_later)
        if (p.mode != BtProfile.Mode.FIXED) return
        val st = readBt(key)
        val addr = btAddress(key)
        if (st == null || addr == null) { if (tell) btSaid[key] = str(R.string.bt_said_no, whyNoBt(key)); return }   // al conectar, no pisa cómo terminó el último pedido
        val cap = BtPlan.cap(st, p)
        if (cap == null) { btSaid[key] = str(R.string.bt_said_no, str(R.string.bt_not_askable)); return }
        val want = BtPlan.want(st, p, cap, BtPlan.rates(st, p, cap).first())
        if (tell && BtPlan.sure(st.current, want)) btSaid[key] = str(R.string.bt_said_same, st.current.text)
        else if (tell || !BtPlan.same(st.current, want) && btAsks.may(key, want, once = true)) askBt(key, addr, want)
        else if (!BtPlan.same(st.current, want)) notAsked(key, want, st.current)
    }

    private fun nameOfKey(key: String) = localOutputs.firstOrNull { it.key == key }?.let { nameOf(it) } ?: BtCodecs.hide(key)

    /** Los audífonos conectados para el informe: lo que Android dice de su códec, tal cual, y sin su dirección completa. */
    private fun btReport(): String = localOutputs.filter { it.kind == LocalKind.BLUETOOTH && it.connected }.joinToString("") { o ->
        val p = btProfileOf(o.key)
        val st = btStatus[o.key]
        "\n== Bluetooth: ${nameOf(o)} ==\n" + listOfNotNull(
            "Tipo: " + if (o.leAudio) "LE Audio" else "A2DP",
            "Dirección: " + (btAddress(o.key)?.let(BtCodecs::mask) ?: "Android no la da"),
            "Dispositivos cercanos: " + (if (bt.hasPermission()) "permitido" else "sin permiso") +
                (btAddress(o.key)?.takeIf { bt.needsAuthorization }?.let { if (bt.isAuthorized(it)) " · autorizados" else " · sin autorizar" } ?: ""),
            "Modo: ${p.mode.name} · códec ${p.codec ?: "-"} · ${p.rate} Hz · ${p.bits} bit · calidad ${p.ldac}",
            st?.let { "Ahora: ${it.current.text}\n  ${it.current.raw}" } ?: ("Códec: sin leer" + (btError[o.key]?.let { " ($it)" } ?: "")),
            st?.selectable?.takeIf { it.isNotEmpty() }?.joinToString("\n", "Admiten:\n") { "  ${it.name}: ${it.raw}" },
            bt.lastError?.let { "Último error: $it" },
        ).joinToString("\n") + "\n"
    }

    /**
     * Audífonos Bluetooth. Con un perfil de códec (Fijo o Según la canción), el motor prepara la frecuencia que irá en el
     * códec (convierte con soxr lo que haga falta) y se le pide ese códec a Android antes de abrir la salida. Si no se
     * puede, suena igual y se dice por qué.
     */
    private suspend fun startBluetooth(src: Source, key: String): Boolean {
        directNote = null
        btNote = null
        val p = btProfileOf(key)
        if (p.mode == BtProfile.Mode.SYSTEM || usesLe(key)) {
            val ok = startAndroid(src, shared = false, auto = true, deviceIdOverride = localDeviceId)
            if (ok) scope.launch { refreshBt(key) }   // solo para decir con qué códec suena: no hace esperar a la música
            return ok
        }
        // De a uno: al conectar los audífonos también se pide su códec, y a la vez se pediría dos veces.
        val (w, now) = btWork.withLock {
            val addr = btAddress(key)
            val st = readBt(key)
            val cap = st?.let { BtPlan.cap(it, p) }
            if (st == null || cap == null || addr == null) {
                btNote = if (st == null) str(R.string.pl_bt_read_failed, whyNoBt(key)) else str(R.string.pl_bt_refused, str(R.string.bt_not_askable), st.current.text)
                btSaid[key] = btNote!!
                add("Códec Bluetooth", btNote!!)
                val ok = startAndroid(src, shared = false, auto = true, deviceIdOverride = localDeviceId)
                if (ok) { btPlaying = st?.current; btNote?.let { warning = it }; path = buildPath(src) }
                return ok
            }
            val w = prepare(NativeEngine.DsdMode.DOP, BtPlan.rates(st, p, cap).toIntArray(), dsdToPcm = true) ?: return false
            val want = BtPlan.want(st, p, cap, w.getInt("sampleRate"))
            var now = st.current
            if (BtPlan.same(st.current, want)) btSaid[key] = str(R.string.bt_said_done, now.text)
            else if (!btAsks.may(key, want, once = p.mode == BtProfile.Mode.FIXED || expected != null)) btNote = notAsked(key, want, now)
            else when (val r = askBt(key, addr, want)) {
                is BtCodecs.Result.Done -> now = r.status.current
                is BtCodecs.Result.Ignored -> {
                    r.status?.let { now = it.current }
                    btNote = notDone(key, want, r)
                }
                is BtCodecs.Result.Refused -> btNote = str(R.string.pl_bt_refused, r.why, now.text)
            }
            w to now
        }
        val ok = startAndroid(src, shared = false, auto = true, deviceIdOverride = localDeviceId, prepared = w)
        if (ok) { btPlaying = now; btNote?.let { warning = it }; path = buildPath(src) }
        return ok
    }

    /** D-27: compartido mientras alcance; exclusivo cuando el archivo lo necesita, y desde ahí hasta reconectar. */
    private suspend fun startAuto(src: Source): Boolean {
        if (usb.findAudioDevices().isEmpty()) return startAndroid(src, shared = false, auto = true)   // sin DAC USB
        if (!autoExclusive) {
            val why = exclusiveReason(src) ?: return startAndroid(src, shared = true, auto = true)
            autoExclusive = true
            mixer.clear()
            warning = str(R.string.pl_auto_to_exclusive, why)
            add("Automático → Exclusivo", why)
        }
        return startExclusive(src)
    }

    private fun exclusiveReason(src: Source): String? {
        if (src.dsd) return str(R.string.pl_track_is_dsd, src.dsdMultiple)
        val dev = usbDacDevice() ?: return str(R.string.pl_android_no_dac)
        val rates = mixer.rates(dev)
        if (rates.isNotEmpty() && src.sampleRate !in rates) return str(R.string.pl_android_no_rate, khz(src.sampleRate))
        return null
    }

    private suspend fun startExclusive(src: Source): Boolean {
        attachDac()?.let { fail(it); return false }
        // Pasar a Software (o salir) mientras se abre un DSD cambia cómo se envía: se vuelve a preparar, todavía callada (D-340).
        while (true) {
            val software = volumeMode == VolumeMode.SOFTWARE
            val w = openDac(src) ?: return false
            if (src.dsd && software != (volumeMode == VolumeMode.SOFTWARE)) continue
            began(Output.EXCLUSIVE, w)
            path = buildPath(src)
            return true
        }
    }

    /** Prepara la canción para el DAC tomado y abre su salida, callada. El formato de cable, o null si no se pudo. */
    private suspend fun openDac(src: Source): JSONObject? {
        readDacVolume()
        val nativeDsd = when (dsdPref) {
            DsdPref.NATIVE -> true
            DsdPref.DOP -> false
            // D-28: nativo si el DAC lo anuncia (para esta frecuencia, si la pista es DSD); si no, DoP.
            DsdPref.AUTO -> if (src.dsd) dacAcceptsDsd(src.sampleRate, true) else dacHasRawDsd()
        }
        val mode = if (nativeDsd) NativeEngine.DsdMode.NATIVE_MSB_FIRST else NativeEngine.DsdMode.DOP
        // DSD a PCM (D-26, D-113): con volumen por software, para poder bajarlo, o si el DAC no acepta este DSD.
        dsdPcmReason = when {
            !src.dsd -> null
            dsp.active && dsp.dsdProcessed -> str(R.string.pl_dsd_dsp) +
                str(R.string.pl_dsd_keep_native)
            volumeMode == VolumeMode.SOFTWARE -> str(R.string.pl_dsd_software)
            !dacAcceptsDsd(src.sampleRate, nativeDsd) -> str(R.string.pl_dac_no_dsd, src.dsdMultiple)
            else -> null
        }
        dsdPcmReason?.let { if (src.dsd && volumeMode != VolumeMode.SOFTWARE) add("DSD → PCM", it) }
        // El motor elige frecuencia y bits juntos entre lo que ofrece el DAC (D-292), con más bits si va a calcular (D-341).
        val w = withContext(Dispatchers.IO) { JSONObject(engine.prepareUsb(mode, dsdPcmReason != null, reduceBits, processed = processes())) }
        if (w.has("error")) { fail(refusal(w) ?: w.getString("error")); return null }
        val r = withContext(Dispatchers.IO) { JSONObject(engine.usbStart()) }
        if (r.has("error")) {
            quiet()
            fail(usbError(r.getString("error"), r.optInt("code")))
            return null
        }
        readDacVolume()   // la unidad es la de la entrada que quedó abierta (D-294)
        add("Salida · Exclusivo", "Cable: ${w.toString(2)}\nUSB: ${r.toString(2)}")
        lastWire = w; lastUsb = r; lastAaudio = null; lastMix = null; directNow = false
        signal = signalOf(w)
        return w
    }

    /**
     * Nimbeat va a cambiar las muestras (D-341): el volumen lo lleva él, o hay ecualizador, crossfeed, balance o ReplayGain. Se
     * mira al abrir el DAC; mover la barra o encender algo después no reabre la salida.
     */
    private fun processes(): Boolean = volumeMode == VolumeMode.SOFTWARE || volumeMode == VolumeMode.AUTO && !dacVolume ||
        dsp.active || rgMode != RgMode.OFF

    /**
     * Salida de Android. Compartido: el motor convierte lo que Android no ofrece para el DAC (frecuencias, DSD).
     * En Automático ([auto]) no se convierte nada: lo que no cabe hace que la salida se reabra en exclusivo.
     * Sistema: Android elige el dispositivo y remuestrea si quiere; el DSD se convierte a PCM.
     */
    private suspend fun startAndroid(src: Source, shared: Boolean, auto: Boolean, deviceIdOverride: Int = 0, prepared: JSONObject? = null): Boolean {
        val dev = if (shared) usbDacDevice() else null
        if (shared && dev == null) {
            fail(if (releasedDac) str(R.string.pl_dac_not_yet)
                 else str(R.string.pl_no_usb_dac))
            return false
        }
        val rates = if (dev != null && !auto) mixer.rates(dev) else IntArray(0)
        val w = prepared ?: prepare(NativeEngine.DsdMode.DOP, rates, dsdToPcm = !auto || !shared) ?: return false
        signal = signalOf(w)
        val rate = w.getInt("sampleRate")
        var outcome: AndroidMixer.Outcome? = null
        var deviceId = 0
        val container: NativeEngine.Container
        if (dev != null) {
            deviceId = dev.id
            // Las fuentes en float (MP3, AAC, Opus, Vorbis) tienen 24 bits de precisión: se tratan como 24 bit.
            val bits = if (src.floatSource && !w.optBoolean("resampled")) 24 else w.getInt("validBits")
            val bp24 = withContext(Dispatchers.IO) { mixer.hasBitPerfect(dev, rate, 2, NativeEngine.Container.S24_PACKED) }
            container = AndroidMixer.sharedContainerFor(bits, bp24)   // D-109
            outcome = withContext(Dispatchers.IO) { mixer.request(dev, rate, 2, container, preferBitPerfect = true) }
            add("Mezclador de Android", "${outcome.result}: ${outcome.detail}\nOfrecidos: ${outcome.offered}")
        } else {
            mixer.clear()
            deviceId = deviceIdOverride   // el altavoz, con cable o un Bluetooth elegidos a mano (0 = Android decide)
            container = NativeEngine.Container.FLOAT   // D-22: Android mezcla en float de todos modos
        }
        val r = withContext(Dispatchers.IO) { JSONObject(engine.androidStart(deviceId, container)) }
        if (r.has("error")) {
            quiet()
            fail(str(R.string.pl_android_out_failed, r.getString("error")))
            return false
        }
        if (boundGone()) { quiet(); return false }   // o mientras se abría la salida: todavía callada
        if (expected?.let { !openedOn(it, r.optInt("deviceId")) } == true) {   // todavía callada
            quiet()
            add("Salida de Android", "Al reabrir, Android eligió otra (dispositivo ${r.optInt("deviceId")}): no suena ahí")
            return false
        }
        add("Salida · ${if (shared) "Compartido" else "Sistema"}", "Cable: ${w.toString(2)}\nAAudio: ${r.toString(2)}")
        lastWire = w; lastUsb = null; lastAaudio = r; lastMix = outcome; directNow = false
        began(if (shared) Output.SHARED else Output.SYSTEM, w)
        path = buildPath(src)
        volumeNote()
        return true
    }

    private fun signalOf(info: JSONObject): Signal? = info.optJSONObject("signal")?.let(Signal::of)

    private suspend fun prepare(mode: NativeEngine.DsdMode, rates: IntArray, dsdToPcm: Boolean): JSONObject? {
        val w = withContext(Dispatchers.IO) { JSONObject(engine.prepare(mode, rates, dsdToPcm)) }
        if (w.has("error")) { fail(w.getString("error")); return null }
        return w
    }

    /** La salida ya está abierta y callada: se aplica el volumen, se pide el foco y recién ahí se suelta la música (D-288). */
    @android.annotation.SuppressLint("WakelockTimeout")
    private suspend fun began(o: Output, w: JSONObject) {
        playingOutput = o
        outputId++
        soundKey = localKey
        lostKey = null
        playing = true
        // Pausa, Detener o una llamada llegaron mientras esperaba su turno o se abría (reabrir quita la pausa): mandan (D-288).
        if (!wanted) setPausedState(true)
        // El USB directo no tiene a Android detrás que mantenga despierto el teléfono: sin esto, con la pantalla
        // apagada el sistema se suspende y el DAC deja de recibir audio.
        wakeLock.acquire()
        setupVolume(w)
        applyVolume()
        letSound()
        if (paused) {   // abierta en pausa: cuenta la pausa larga
            setPausedState(true)
            saveSession()
        }
        outputStartedAt = System.currentTimeMillis()
        stallWarned = false
        follow()
    }

    /** Sigue lo que informa el motor de la salida abierta. */
    private fun follow() {
        poll?.cancel()
        poll = outputId.let { id -> scope.launch { pollStats(id) } }
    }

    /**
     * Entrega al motor la pista que sigue a [after] para encadenarla sin pausa (D-13). Si no abre, se anota cuándo volver a
     * intentarlo ([NextTry]). [give]: cómo se la entrega. Con [ops] tomado.
     */
    private suspend fun queueNext(after: Int, give: (Int, Int) -> String = { fd, n -> engine.setNext(fd, n) }) {
        val n = nextOf(after)
        if (after != nextQueuedFor) nextTry.clear()   // la espera era por la de otra canción
        nextQueuedFor = after
        nextGiven = false
        gaplessNext = null
        if (n !in queue.indices) return nextTry.clear()
        val mine = outputId
        queueing = mine
        try {
            val r = openWithFallback(n) { give(it, n) }
            if (r.json.optString("error") == "taken") return
            r.trouble?.let { return nextFailed(n, it) }
            nextTry.clear()
            nextGiven = true
            formats[n] = parseSource(r.json)
            gaplessNext = r.json.optBoolean("gapless")
            loadMeta(n)
        } finally { if (queueing == mine) queueing = -1 }
    }

    private fun nextFailed(n: Int, trouble: OpenTrouble) {
        nextTry.failed(trouble)
        add("Siguiente pista", "No se pudo abrir \"${queue[n].name}\": ${trouble.why}")
    }

    /** Vuelve a intentar la que sigue a [after]. Llegar al archivo puede tardar mucho sin red: eso no ocupa el turno de nadie. */
    private suspend fun retryNext(id: Int, after: Int) {
        queueing = id
        try {
            val n = nextOf(after)
            val song = queue.getOrNull(n) ?: return
            val held = if (isLocal(song.uri)) null else
                try { withContext(Dispatchers.IO) { fdOf(song.uri) } } catch (e: CannotOpen) { return nextFailed(n, e.trouble) }
            try {
                ops.withLock { if (playing && id == outputId && decoderAt == after && queue.getOrNull(nextOf(after)) === song) queueNext(after) }
            } finally { withContext(Dispatchers.IO) { runCatching { held?.close() } } }
        } finally { if (queueing == id) queueing = -1 }
    }

    /**
     * La salida [id] sonó hasta el final: cambia el formato, se acabó la cola, o la siguiente no se había podido abrir (D-342).
     */
    private suspend fun onOutputEnded(id: Int) = swapping {
        // Se detuvo mientras esperaba su turno, o la persona ya eligió otra: suena esa, no la que seguía (D-344).
        if (!playing || id != outputId || starting > 0) return@swapping
        poll?.cancel()
        poll = null
        val n = nextOf(index)
        if (n !in queue.indices) return@swapping endOfQueue()
        bind(soundKey)
        // El motor de ahora, no el de cuando terminó: pudo recibir la siguiente mientras tanto.
        val e = withContext(Dispatchers.IO) { JSONObject(engine.stats()) }.getJSONObject("engine")
        playing = false
        openingAt = 0.0
        // En el mismo paso que playing = false: la sesión no puede ver un detenido entre dos canciones (D-299).
        busy = true
        try {
            if (e.optBoolean("hasNext") && e.optInt("nextId", n) == n) {
                add("Cambio de formato", "La pista ${n + 1} tiene otro formato de cable: se reabre la salida.")
                val info = JSONObject(withContext(Dispatchers.IO) { engine.advance() })
                if (!info.has("error")) {
                    val src = parseSource(info)
                    formats[n] = src
                    index = n
                    decoderAt = n
                    source = src
                    loadMeta(n)
                    if (!startOutput(src)) notStarted(n, 0.0)
                    return@swapping
                }
            }
            playFrom(n)
        } finally {
            if (!playing && wakeLock.isHeld) wakeLock.release()
        }
    }

    private suspend fun endOfQueue() {
        add("Fin de la cola", liveSummary())
        halts.note("Fin de la cola")
        closed()
        ended = true
        abandonFocus()
        quiet()
    }

    /**
     * La cola llegó a [first] y el motor no la tenía: último intento (D-342). Si falla solo esa canción (dañada, borrada, sin
     * permiso), avisa y sigue con la próxima que abra, hasta [NextTry.MOST_SKIPS]. Si no hay red, queda en pausa en ella. Con red y
     * sin respuesta no se sabe cuál de las dos es: se prueba una más. Que el DAC rechace una canción detiene la cola (D-292).
     */
    private suspend fun playFrom(first: Int) {
        val name = titleOf(first)
        if (nextTry.mustWait()) return stopAt(first, str(R.string.pl_next_busy, name))
        var i = first
        var unreachable = -1   // la primera a la que no se llegó
        for (skipped in 0..NextTry.MOST_SKIPS) {
            when (openSong(i, 0.0)) {
                Opening.STARTED -> {
                    if (skipped > 0) message = if (skipped == 1) str(R.string.pl_skipped_one, name) else str(R.string.pl_skipped_many, skipped)
                    return
                }
                Opening.NO_OUTPUT -> return notStarted(i, 0.0)
                Opening.NO_NETWORK -> {
                    val busyServer = notOpened?.kind == OpenTrouble.Kind.BUSY   // a ese no se le pide otra más
                    val at = if (unreachable >= 0) unreachable else i
                    if (busyServer || unreachable >= 0 || !online())
                        return stopAt(at, str(if (busyServer) R.string.pl_next_busy else R.string.pl_next_offline, titleOf(at)))
                    unreachable = i
                }
                Opening.NO_SONG -> {}
            }
            if (halted && stopping?.isActive == true || starting > 0) return notStarted(i, 0.0)   // manda lo que pidió la persona
            if (skipped + 1 == NextTry.MOST_SKIPS) return stopAt(i, str(R.string.pl_skips_stop, NextTry.MOST_SKIPS))
            val next = stepFrom(i)
            if (next < 0 || next == first) {
                if (unreachable >= 0) return stopAt(unreachable, str(R.string.pl_next_offline, titleOf(unreachable)))
                val why = message
                index = i
                endOfQueue()
                message = why
                return
            }
            i = next
        }
    }

    private fun titleOf(i: Int): String = queue[i].let { it.info?.title ?: it.name }

    private fun stopAt(i: Int, notice: String) {
        notStarted(i, 0.0)
        fail(notice)
    }

    private fun online(): Boolean = context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null

    private fun fail(text: String) {
        if (stopping?.isActive != true) message = text   // si ya se pidió Detener, no hay nada que avisar
        add("Error", text)
    }

    /** Por qué el DAC no puede recibir la canción (D-292), con lo que sí ofrece y qué se puede hacer. null: el error es otro. */
    private fun refusal(w: JSONObject): String? = when (w.optString("reason")) {
        "noPcm" -> str(R.string.pl_dac_no_pcm)
        "bits" -> {
            val offers = w.getJSONArray("offers").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .joinToString(", ") { str(R.string.pl_dac_offer, it.getInt("bits"), khz(it.getInt("maxRate"))) }
            str(R.string.pl_dac_no_bits, w.getInt("needBits"), khz(w.getInt("rate")), w.getInt("hereBits"), offers, str(R.string.dac_reduce_bits))
        }
        else -> null
    }

    /** [code]: el errno, si lo hay. 19 es ENODEV: el DAC ya no está. */
    private fun usbError(e: String, code: Int = 0) =
        if (code == 19 || e.contains("No such device", true)) str(R.string.pl_dac_gone) else str(R.string.pl_usb_out_died, e)

    /**
     * Si el DAC acepta este DSD tal cual (D-113): nativo en palabras de 32 bit, o DoP en PCM de 24 bit a la
     * frecuencia que necesita (DSD64 = 176,4 kHz). Sin informe del DAC se intenta igual.
     */
    private fun dacAcceptsDsd(dsdRate: Int, native: Boolean): Boolean {
        val alts = usbReport?.optJSONArray("alts") ?: return true
        val wireRate = dsdRate / if (native) 32 else 16
        return (0 until alts.length()).map { alts.getJSONObject(it) }.any { a ->
            val kind = if (native) a.optBoolean("rawDsd") && a.optInt("subslot") == 4 else a.optBoolean("pcm") && a.optInt("bits") >= 24
            val r = a.optJSONArray("rates")
            a.optInt("channels") == 2 && kind && r != null && (0 until r.length()).any { r.getInt(it) == wireRate }
        }
    }

    private fun dacHasRawDsd(): Boolean {
        val alts = usbReport?.optJSONArray("alts") ?: return false
        return (0 until alts.length()).any { alts.getJSONObject(it).optBoolean("rawDsd") }
    }

    /** Cómo abrir una URI que no es del teléfono (la biblioteca: descargas o streaming de la nube, D-53). */
    var openRemote: (suspend (Uri) -> ParcelFileDescriptor?)? = null

    /** La copia que sigue cuando una falla (D-147): canción, regla y copias ya probadas. La da la biblioteca. */
    var alternativeFn: (suspend (Long, CopyPolicy, Set<Long>) -> app.nimbeat.library.Playable?)? = null

    /** Vuelve a elegir la copia de varias canciones con su regla (al cambiar el modo de la cola). */
    var resolveFn: (suspend (List<Pair<Long, CopyPolicy>>) -> List<app.nimbeat.library.Playable?>)? = null

    /** La regla que vale para [t]: la copia fijada › el modo de la cola › la regla de su playlist › Ajustes (D-147). */
    fun policyFor(t: Track): CopyPolicy = CopyPolicy(queueMode, queueOrder).over(t.rule)

    /**
     * Abre la pista [i] con [op]. Si su copia falla, prueba la siguiente según la regla (D-147), la deja en la cola y
     * avisa de dónde sonó. Con [ops] tomado.
     */
    private suspend fun openWithFallback(i: Int, op: (Int) -> String): Answer {
        var r = withFd(queue[i].uri, op)
        val tried = HashSet<Long>()
        val fn = alternativeFn ?: return r
        while (true) {
            val trouble = r.trouble ?: break
            val t = queue.getOrNull(i) ?: break
            val p = t.info ?: break
            val failed = p.copy?.instanceId?.takeIf { it > 0 } ?: break
            if (!tried.add(failed)) break
            val alt = try { fn(p.trackId, policyFor(t), tried) } catch (e: CancellationException) { throw e } catch (e: Exception) { null } ?: break
            queue[i] = t.withCopy(alt)
            val why = if (trouble.kind == OpenTrouble.Kind.SONG) str(R.string.pl_couldnt_open) else str(R.string.pl_no_answer)
            message = str(R.string.pl_played_from, copyName(alt), copyName(p), why)
            add("Copia de respaldo", "\"${t.name}\": ${copyName(p)} $why (${trouble.why}); se abre la de ${copyName(alt)}")
            r = withFd(queue[i].uri, op)
        }
        return r
    }

    private fun copyName(p: app.nimbeat.library.Playable): String = p.copy?.let { c ->
        when {
            c.offline -> str(R.string.pl_phone_download)
            c.sourceKind == app.nimbeat.library.db.SourceKind.LOCAL -> str(R.string.pl_the_phone)
            else -> c.sourceName.substringBefore(" · ")
        }
    } ?: str(R.string.pl_other_copy)

    /**
     * Cambia el modo de calidad de la cola (D-147) y vuelve a elegir la copia de lo que viene. Con [applyNow], también la
     * que suena: si cambia de copia, sigue desde el mismo punto con la nueva.
     */
    fun setQueueMode(mode: CopyMode, order: List<Long> = queueOrder, applyNow: Boolean = false) {
        queueMode = mode
        queueOrder = order
        scope.launch { reresolve(applyNow) }
    }

    private suspend fun reresolve(applyNow: Boolean) {
        val fn = resolveFn ?: return
        val from = if (applyNow) index.coerceAtLeast(0) else firstEditable
        val slice = queue.toList().withIndex().filter { it.index >= from && it.value.info != null }
        if (slice.isEmpty()) return
        val fresh = try { fn(slice.map { it.value.info!!.trackId to policyFor(it.value) }) } catch (e: CancellationException) { throw e } catch (e: Exception) { return }
        val changed = slice.zip(fresh).filter { (old, p) -> p != null && (p.uri != old.value.uri.toString() || p.available != old.value.info?.available) }
            .associate { (old, p) -> old.value.key to p!! }
        if (changed.isEmpty()) return
        val current = queue.getOrNull(index)
        editQueue { items, first ->
            for (k in items.indices) if (k >= first) changed[items[k].first.key]?.let { items[k] = items[k].first.withCopy(it) to null }
        }
        if (applyNow && current != null) changed[current.key]?.let { p -> swapCurrent(current, p) }
    }

    /** Cambia la copia de lo que suena y sigue desde el mismo punto. */
    private fun swapCurrent(current: Track, p: app.nimbeat.library.Playable, pin: Long? = current.rule?.pin) {
        val i = queue.indexOfFirst { it.key == current.key }.takeIf { it >= 0 } ?: return
        val at = positionSeconds()
        val wasPlaying = playing && !paused
        queue[i] = current.withCopy(p, pin)
        formats.remove(i)
        if (wasPlaying || playing) playIndex(i, at.coerceAtLeast(0.01)) else { resumeAt = at; suspended = true }
    }

    /** "Usar esta copia" en la cola (D-147): solo para esta vez; si es la que suena, sigue desde el mismo punto. */
    fun useCopy(t: Track, p: app.nimbeat.library.Playable) {
        val pin = p.copy?.instanceId
        if (queue.getOrNull(index)?.key == t.key) return swapCurrent(t, p, pin)
        editQueue { items, first ->
            val k = items.indexOfFirst { it.first.key == t.key }
            if (k >= first) items[k] = t.withCopy(p, pin) to null
        }
    }

    private fun isLocal(u: Uri) = u.scheme == "content" || u.scheme == "file"

    /** Lo que respondió el motor sobre un archivo, y por qué no sirvió, si no sirvió. */
    private class Answer(val json: JSONObject, val trouble: OpenTrouble?)
    private class CannotOpen(val trouble: OpenTrouble) : Exception(trouble.why)

    /** El archivo, del teléfono o de la nube. Si no se puede, [CannotOpen] dice por qué. */
    private suspend fun fdOf(u: Uri): ParcelFileDescriptor = try {
        (if (isLocal(u)) context.contentResolver.openFileDescriptor(u, "r") else openRemote?.invoke(u)) ?: throw CannotOpen(OpenTrouble.MISSING)
    } catch (e: CancellationException) { throw e } catch (e: CannotOpen) { throw e } catch (e: Exception) {
        throw CannotOpen(OpenTrouble.of(e, remote = !isLocal(u)))
    }

    /** Le entrega [u] al motor con [op]. El motor duplica el fd: el nuestro se cierra enseguida y el suyo vive lo que dure la pista. */
    private suspend fun withFd(u: Uri, op: (Int) -> String): Answer = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject(fdOf(u).use { op(it.fd) })
            Answer(json, if (json.has("error") && json.optString("error") != "taken") OpenTrouble.of(json, remote = !isLocal(u)) else null)
        } catch (e: CannotOpen) { Answer(JSONObject(), e.trouble) }
    }

    /** Por qué no se abrió, para la persona. */
    private fun whyNot(r: Answer, u: Uri): String = when {
        r.json.has("error") && r.trouble?.kind == OpenTrouble.Kind.SONG -> r.json.getString("error")
        isLocal(u) -> str(R.string.pl_file_not_delivered)
        r.trouble?.kind == OpenTrouble.Kind.BUSY -> str(R.string.pl_server_busy)
        r.trouble?.kind == OpenTrouble.Kind.SONG -> str(R.string.pl_song_unavailable)
        else -> str(R.string.pl_cloud_failed)
    }

    private fun parseSource(info: JSONObject) = Source(
        codec = info.getString("codec"), dsd = info.getString("kind") == "DSD",
        sampleRate = info.getInt("sampleRate"), channels = info.getInt("channels"), bits = info.getInt("bits"),
        seconds = info.getDouble("seconds"), lossless = info.optBoolean("lossless", true),
        floatSource = info.optBoolean("floatSource"), bitrate = info.optInt("bitrate"),
        dsdMultiple = info.optInt("dsdMultiple"),
        rgTrack = info.optDouble("rgTrack").takeUnless { it.isNaN() }, rgAlbum = info.optDouble("rgAlbum").takeUnless { it.isNaN() },
        rgTrackPeak = info.optDouble("rgTrackPeak").takeUnless { it.isNaN() }, rgAlbumPeak = info.optDouble("rgAlbumPeak").takeUnless { it.isNaN() },
    )

    // ---------------------------------------------------------------- etiquetas

    /** Lee título, artista, álbum y portada de la pista [i] (con lo que entiende Android), una sola vez por archivo. */
    /** El análisis guardado de la pista que suena (si cambió la pista). */
    private fun loadAnalysis(i: Int) {
        if (analysisFor == i && analysis != null) return
        analysisFor = i
        analysis = null
        val c = queue.getOrNull(i)?.info?.copy ?: return
        if (c.instanceId <= 0) return
        scope.launch {
            val a = loadAnalysisFn?.invoke(c.instanceId, c.rev) ?: return@launch
            if (analysisFor == i && analysis == null) { analysis = a; source?.let { path = buildPath(it) } }
        }
    }

    /** El motor terminó de analizar la pista [i] (D-140). */
    private fun onAnalysis(i: Int, j: JSONObject) {
        val t = queue.getOrNull(i) ?: return
        val c = t.info?.copy
        val a = AnalysisEntity(
            instanceId = c?.instanceId ?: 0, rev = c?.rev ?: "", mqa = j.optInt("mqa"), mqaRate = j.optInt("mqaRate"),
            mqaStudio = j.optBoolean("mqaStudio"), upsampled = j.optBoolean("upsampled"), lossy = j.optBoolean("lossy"),
            padded = j.optBoolean("padded"), realBits = j.optInt("realBits"), cutoffHz = j.optInt("cutoffHz"),
            analyzedAt = System.currentTimeMillis(),
        )
        val key = "${t.uri}|$i"
        if (j.optString("verdict") == "short" || j.optString("verdict") == "skipped") return
        if (analysisFor == i && analysis?.copy(analyzedAt = 0) == a.copy(analyzedAt = 0)) return
        analysisFor = i
        analysis = a
        source?.let { path = buildPath(it) }
        if (analysisSaved.add(key)) {
            add("Análisis", analysisText(a) + " · " + j.toString())
            if (a.instanceId > 0) saveAnalysisFn?.invoke(a)
        }
    }

    /** Lo que dice el análisis, en una línea (D-140). */
    fun analysisText(a: AnalysisEntity): String {
        val parts = mutableListOf<String>()
        // D-145: solo se informa MQA; la calidad la dice el archivo.
        if (a.mqa >= 2) parts += (if (a.mqaStudio) "MQA Studio" else "MQA") + (if (a.mqaRate > 0) str(R.string.info_mqa_original, khz(a.mqaRate)) else "")
        else parts += str(R.string.pl_not_mqa)
        return parts.joinToString(" · ")
    }

    private fun loadMeta(i: Int) {
        val t = queue.getOrNull(i) ?: return
        if (meta.containsKey(t.uri)) return
        t.tags?.let { tags ->   // de la biblioteca: ya leídas; solo falta la portada
            meta[t.uri] = tags
            val art = t.artPath ?: return
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { runCatching { java.io.File(art).readBytes() }.getOrNull()?.let(::smallArt) } ?: return@launch
                if (meta[t.uri] === tags) meta[t.uri] = TrackMeta(tags.title, tags.artist, tags.album, bytes)
            }
            return
        }
        val fallback = TrackMeta(t.name.substringBeforeLast('.'), null, null, null)
        meta[t.uri] = fallback
        scope.launch {
            val m = withContext(Dispatchers.IO) { readMeta(t.uri) } ?: return@launch
            if (meta[t.uri] === fallback) meta[t.uri] = TrackMeta(m.title.ifBlank { fallback.title }, m.artist, m.album, m.art)
        }
    }

    private fun readMeta(u: Uri): TrackMeta? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, u)
            fun tag(k: Int) = r.extractMetadata(k)?.trim()?.takeIf { it.isNotEmpty() }
            TrackMeta(
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: "",
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                art = r.embeddedPicture?.let(::smallArt),
            )
        } finally { r.release() }
    }.getOrNull()

    /** La portada viaja a la notificación por Binder: se reduce a 512 px si es grande. */
    private fun smallArt(b: ByteArray): ByteArray? {
        if (b.size <= 256 * 1024) return b
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 512) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bmp.recycle()
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- estadísticas en vivo

    private suspend fun pollStats(id: Int) {
        while (scope.isActive && playing && id == outputId) {
            val asked = queueing == id   // si mientras tanto se entrega la siguiente, este informe todavía no la trae
            val s = JSONObject(withContext(Dispatchers.IO) { engine.stats() })
            val e = s.getJSONObject("engine")
            val before = clips
            clips = e.optJSONObject("heard")?.optLong("clips") ?: 0
            if (clips != before) refreshPath()   // la ruta dice cuántas
            val out = playingOutput
            val sb = StringBuilder()
            var xruns = 0
            var ended = false
            if (out == Output.EXCLUSIVE) {
                val u = s.optJSONObject("usb")
                if (u != null && u.has("alt")) {
                    sb.append("USB ${u.optString("mode")} · alt ${u.optInt("alt")} · ${u.optInt("bits")} bit en ${u.optInt("subslot")} bytes\n")
                    sb.append("Frecuencia: pedida ${u.optInt("wireRate")} · confirmada ${u.optInt("confirmedRate")} · enviada %.1f Hz".format(u.optDouble("measuredRate", 0.0)) +
                        (if (u.optBoolean("rateSetAgain")) " · el DAC cambió a ${u.optInt("rateBeforeAlt")} Hz al activar el alt: se volvió a fijar" else "") + "\n")
                    sb.append("Reloj: fuente ${u.optInt("clockSource")}" + (if (clockChoice >= 0) " (a mano)" else "") + " · " +
                        when (u.optInt("clockValid", -1)) { 1 -> "válido"; 0 -> "NO válido"; else -> "el DAC no informa si es válido" } + "\n")
                    sb.append("Feedback ${if (u.optBoolean("asyncFeedback")) "asíncrono" else "no"} · ok ${u.optLong("feedbackPackets")} · URB con error ${u.optLong("urbErrors")}")
                }
                if (u != null && u.has("error")) {
                    outputLost(id, "DAC USB: ${u.getString("error")} (paso ${u.optString("stage")}, código ${u.optInt("code")})",
                        usbError(u.getString("error"), u.optInt("code")))
                    return
                }
                ended = u != null && !u.optBoolean("running", true)
            } else {
                val a = s.optJSONObject("android")
                if (a != null) {
                    xruns = a.optInt("xruns")
                    if (a.optBoolean("direct")) sb.append("Quad DAC directo · salida ${a.optInt("output")} a ${a.optInt("sampleRate")} Hz ${a.optString("format")} · " +
                        "dispositivo ${a.optInt("deviceId")} · búfer ${a.optInt("bufferFrames")} · cortes $xruns")
                    else sb.append("AAudio ${a.optInt("sampleRate")} Hz ${a.optString("format")} · dispositivo ${a.optInt("deviceId")} · ráfaga ${a.optInt("framesPerBurst")} · búfer ${a.optInt("bufferFrames")} · xruns $xruns")
                    if (a.optBoolean("direct") && (a.optBoolean("disconnected") || a.has("writeError"))) {
                        // Se desconectaron los audífonos, o se reinició el audio de Android.
                        outputLost(id, "Quad DAC directo: Android lo cerró (error ${a.optInt("writeError")})", str(R.string.pl_android_out_gone))
                        return
                    }
                    if (a.optBoolean("disconnected") || a.optBoolean("died")) {   // murió: no es el final de la canción (D-293)
                        outputLost(id, "Android: ${a.optString("error")} (paso ${a.optString("stage")}, código ${a.optInt("code")})",
                            if (a.optBoolean("disconnected")) str(R.string.pl_android_out_gone) else str(R.string.pl_android_out_died, a.optString("error")))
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
                        warning = str(R.string.pl_stalled)
                        add("⚠ Audio atascado", "Android avanzó %.1f s en %.1f s".format(consumed, elapsed))
                    }
                }
            }
            val underruns = e.getLong("underruns")
            sb.append("\nMotor: silencios $underruns · cola ${e.getLong("buffered")} frames" + (if (e.optBoolean("paused")) " · en pausa" else "") +
                (e.optLong("clips").takeIf { it > 0 }?.let { " · recortes $clips en esta pista, $it desde que se abrió la salida" } ?: "") +
                (e.optString("conversion").takeIf { it.isNotEmpty() }?.let { "\nConversión: $it" } ?: ""))
            // Pista que suena según la salida (D-11): puede cambiar sin reabrir nada (gapless).
            val playingTrack = e.optInt("trackId", index)
            if (jumpTarget >= 0 && playingTrack == jumpTarget) jumpTarget = -1
            // Lo que se muestra es de la canción que se oye, no de la que el motor ya está preparando (D-291).
            val now = e.optJSONObject("heard")?.let(Signal::of)
            var changed = jumpTarget < 0 && now != null && now != signal
            if (changed) signal = now
            if (jumpTarget < 0 && playingTrack != index && playingTrack in queue.indices) {
                add("Gapless → pista ${playingTrack + 1}", queue[playingTrack].name)
                index = playingTrack
                formats[playingTrack]?.let { source = it }
                changed = true
                loadMeta(playingTrack)
            }
            if (changed) refreshPath()
            e.optJSONObject("interrupted")?.let { onInterrupted(it) }
            e.optJSONObject("analysis")?.let { onAnalysis(playingTrack, it) }
            live = Live(e.optDouble("position"), e.optDouble("duration"), underruns, xruns, sb.toString())
            if (volumeControl == VolumeControl.ANDROID) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val before = androidVolume
                androidVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.coerceAtLeast(1)
                if (lastMix != null && (before >= 1f) != (androidVolume >= 1f)) source?.let { path = buildPath(it) }
            }
            // En cuanto el decodificador pasa a la pista siguiente, se le entrega la que viene después.
            val decoderTrack = e.optInt("decoderTrack", index)
            decoderAt = decoderTrack
            if (!e.optBoolean("hasNext") && !asked && queueing != id && !ended) {
                if (nextQueuedFor != decoderTrack || nextGiven) {
                    queueing = id
                    scope.launch { try { ops.withLock { if (playing && id == outputId) queueNext(decoderTrack) } } finally { if (queueing == id) queueing = -1 } }
                } else if (!paused && nextTry.due(e.optDouble("duration") - e.optDouble("position"))) scope.launch { retryNext(id, decoderTrack) }
            }
            if (ended) {
                scope.launch { onOutputEnded(id) }
                return
            }
            delay(250)
        }
    }

    /**
     * La canción no terminó: se cortó (D-289). El motor lo informa cuando deja de oírse y sigue con la próxima, como al
     * final de cualquier canción; aquí solo se avisa, una vez por corte.
     */
    private fun onInterrupted(j: JSONObject) {
        val at = j.optLong("at")
        if (at == lastCut) return
        lastCut = at
        val t = queue.getOrNull(j.optInt("trackId", -1)) ?: return
        val why = when {
            j.optString("reason") == "short" -> R.string.pl_cut_short
            isLocal(t.uri) -> R.string.pl_cut_read
            else -> R.string.pl_cut_cloud
        }
        message = str(why, t.info?.title ?: t.name, time(j.optDouble("position", 0.0)))
        add("Lectura interrumpida", "\"${t.name}\": ${j.optString("error")}")
    }

    private fun liveSummary(): String = live?.let { "%s de %s\n%s".format(time(it.position), time(it.duration), it.line) } ?: ""

    /** Con un DAC por Android (Compartido): si el volumen de Android no está al 100 %, se dice en la ruta de señal. */
    private fun volumeNote() {
        if (!stallWarned) warning = null   // los avisos de la salida anterior ya no corresponden
        val pct = androidPercent()
        if (lastMix != null && pct < 100) add("Volumen de Android", "Al $pct %: con un DAC conviene dejarlo al 100 % y usar el volumen del DAC.")
    }

    private fun androidPercent(): Int {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    // ---------------------------------------------------------------- ruta de señal (D-73)

    private fun buildPath(src: Source): Path? {
        val w = lastWire ?: return null
        val stages = mutableListOf<Stage>()
        // Un MP3, AAC, Opus o Vorbis no tiene bits propios: los de `bits` son los del decodificador.
        stages += Stage("Origen", "${src.codec} · " + if (src.dsd) "DSD${src.dsdMultiple} (${khz(src.sampleRate)})" else
            (if (src.floatSource && !src.lossless) "" else "${src.bits} bit / ") + khz(src.sampleRate) + (if (src.lossless) str(R.string.pl_dot_lossless) else str(R.string.pl_dot_lossy_kbps, src.bitrate / 1000)))
        if (analysisFor != index) loadAnalysis(index)
        analysis?.takeIf { it.mqa >= 2 }?.let { stages += Stage("MQA", analysisText(it)) }
        stages += Stage("Decodificador", when {
            src.dsd -> str(R.string.pl_dsd_reader)
            else -> "FFmpeg" + (if (src.floatSource) str(R.string.pl_float_decode) else "") +
                (if (src.channels == 1) str(R.string.pl_mono_dup) else "")
        })
        val wRate = w.getInt("sampleRate")
        val wBits = signal?.sentBits?.takeIf { it > 0 } ?: w.getInt("validBits")   // los de esta canción: puede ir encadenada a otra
        val dithered = signal?.reduced == true
        val conversion = signal?.conversionText.orEmpty()
        val resampled = signal?.conversion == Signal.Conversion.RESAMPLE
        val dsdPcm = signal?.conversion == Signal.Conversion.DSD_TO_PCM
        stages += Stage("Motor", when {
            w.optBoolean("dop") -> str(R.string.pl_dop_wire, khz(wRate))
            w.optBoolean("nativeDsd") -> str(R.string.pl_native_dsd_wire, khz(wRate))
            dsdPcm -> "DSD → PCM $wBits bit / ${khz(wRate)} · $conversion" + (if (dithered) str(R.string.pl_with_dither) else "")
            resampled -> str(R.string.pl_resample_wire, khz(src.sampleRate), khz(wRate), conversion) + (if (dithered) str(R.string.pl_bits_dither, wBits) else "")
            dithered && src.floatSource -> str(R.string.pl_float_wire, wBits, khz(wRate))
            dithered -> str(R.string.pl_reduced_wire, src.bits, wBits, khz(wRate))
            else -> str(R.string.pl_pcm_wire, wBits, khz(wRate)) +
                (if (!src.floatSource && src.bits < wBits) str(R.string.pl_padded, src.bits, wBits) else "")
        })
        val pcmWire = !w.optBoolean("dop") && !w.optBoolean("nativeDsd")
        stages += processingStages(src, pcmWire)
        val processed = pcmWire && (dsp.active || gainOf(src) != 0.0)
        val digitalVolume = volumeControl == VolumeControl.SOFTWARE && exclusiveVolume < 1f
        // Lo procesado se redondea a 24 bits de todos modos: ahí solo cuenta como reducción quedar por debajo.
        val reduced = dithered && (wBits < 24 || !processed && !digitalVolume)
        when (volumeControl) {
            VolumeControl.HARDWARE, VolumeControl.SOFTWARE, VolumeControl.FIXED -> stages += Stage("Volumen", volumeText() +
                (if (digitalVolume) str(R.string.pl_tpdf, usbStatsBits()) else ""))
            else -> {}
        }
        val level: Level
        var note: String? = null
        var evidence: Evidence? = null
        val usbStats = lastUsb
        if (usbStats != null) {
            val confirmed = usbStats.optInt("confirmedRate")
            stages += Stage("Salida", str(R.string.pl_usb_direct, dacName.orEmpty(), usbStats.optString("mode"), usbStats.optInt("bits")) +
                (if (confirmed > 0) str(R.string.pl_dac_confirmed, khz(confirmed)) else str(R.string.pl_dac_silent)))
            evidence = if (confirmed == 0) Evidence.COMPATIBLE else if (confirmed == wRate) Evidence.CONFIRMED else null
            level = when {
                confirmed != 0 && confirmed != wRate -> Level.RATE_MISMATCH
                usbStats.optInt("clockValid", -1) == 0 -> Level.CLOCK_INVALID
                dsdPcm -> Level.DSD_TO_PCM
                resampled -> Level.RESAMPLED_NIMBEAT
                reduced -> Level.REDUCED_BITS
                digitalVolume -> Level.DIGITAL_VOLUME
                else -> Level.PATH_BIT_PERFECT
            }
            note = when (level) {
                Level.PATH_BIT_PERFECT -> if (w.optBoolean("dop")) str(R.string.pl_dop_intact) else null
                Level.DSD_TO_PCM -> dsdPcmReason ?: str(R.string.pl_dsd_to_pcm)
                Level.RESAMPLED_NIMBEAT -> str(R.string.pl_dac_no_rate, khz(src.sampleRate))
                Level.REDUCED_BITS -> if (src.floatSource) str(R.string.pl_float_note, wBits) else str(R.string.pl_reduced_note, src.bits, khz(wRate), wBits)
                Level.DIGITAL_VOLUME -> str(R.string.pl_at_100)
                Level.CLOCK_INVALID -> str(R.string.pl_clock_bad) +
                    str(R.string.pl_clock_bad2)
                else -> null
            }
        } else {
            val a = lastAaudio
            val actual = a?.optInt("sampleRate") ?: 0
            val fmt = a?.optString("format") ?: ""
            val mix = lastMix
            if (mix != null) {
                stages += Stage("Android", str(R.string.pl_mixer_x, mix.detail))
                androidPercent().takeIf { it < 100 }?.let {
                    stages += Stage("Volumen", str(R.string.pl_android_vol_low, it))
                }
                stages += Stage("Salida", str(R.string.pl_usb_via_android, khz(actual), fmt))
                if (mix.result == AndroidMixer.Result.BIT_PERFECT || mix.result == AndroidMixer.Result.NO_RESAMPLING) evidence = Evidence.REQUESTED
                level = when {
                    mix.result == AndroidMixer.Result.RESAMPLED || mix.result == AndroidMixer.Result.NOT_AVAILABLE -> Level.RESAMPLED
                    dsdPcm -> Level.DSD_TO_PCM
                    resampled -> Level.RESAMPLED_NIMBEAT
                    mix.result == AndroidMixer.Result.BIT_PERFECT -> Level.BIT_PERFECT_REQUESTED
                    else -> Level.NO_RESAMPLING
                }
                note = when (level) {
                    Level.NO_RESAMPLING -> str(R.string.pl_mixer_no_resample)
                    Level.RESAMPLED -> mix.detail
                    Level.DSD_TO_PCM -> str(R.string.pl_android_no_dsd)
                    Level.RESAMPLED_NIMBEAT -> str(R.string.pl_android_no_rate_resample, khz(src.sampleRate))
                    else -> null
                }
            } else if (a?.optBoolean("direct") == true) {
                stages += Stage("Android", str(R.string.pl_no_mixer, a.optInt("output"), khz(actual)))
                stages += Stage("Volumen", str(R.string.pl_quad_volume, androidPercent()))
                stages += Stage("Salida", str(R.string.pl_quad_out, deviceLabel, khz(actual)))
                level = when {
                    dsdPcm -> Level.DSD_TO_PCM
                    resampled -> Level.RESAMPLED_NIMBEAT
                    else -> Level.DIRECT
                }
                note = when (level) {
                    Level.DSD_TO_PCM -> str(R.string.pl_quad_no_dsd)
                    Level.RESAMPLED_NIMBEAT -> str(R.string.pl_quad_resample, khz(src.sampleRate))
                    else -> str(R.string.pl_quad_note1, khz(actual)) +
                        str(R.string.pl_quad_note2)
                }
            } else {
                val where = if (localDeviceId != 0) str(R.string.pl_chosen_x, deviceLabel) else str(R.string.pl_android_picks, deviceLabel)
                stages += Stage("Salida", "$where · AAudio ${khz(actual)} $fmt")
                btPlaying?.let { stages += Stage("Bluetooth", (if (it.known) str(R.string.pl_codec_x, it.text) else it.text) + (if (it.rate > 0 && it.rate != actual) str(R.string.pl_android_converts, khz(actual), khz(it.rate)) else "") + (it.silence?.let { s -> ". $s." } ?: "")) }
                level = if (dsdPcm) Level.DSD_TO_PCM else Level.MIXED
                note = btNote ?: directNote ?: btPlaying?.let { str(R.string.pl_bt_compresses, it.name) } ?: if (dsdPcm) str(R.string.pl_dsd_then_mix)
                    else str(R.string.pl_android_mixes)
            }
        }
        if (processed && level in BIT_PERFECT_LEVELS) return Path(Level.PROCESSED, processedNote(), stages, evidence)
        return Path(level, note, stages, evidence)
    }

    private fun usbStatsBits(): Int = (lastUsb?.optInt("bits") ?: 24).coerceIn(16, 24)

    // ---------------------------------------------------------------- equipos de la red (fase 4, D-124)

    /**
     * Cambia dónde suena: un equipo de la red ([dev]) o este teléfono (null). Lo que sonaba sigue en el mismo punto en el
     * destino nuevo; si estaba en pausa, queda en pausa.
     */
    fun selectTarget(dev: RemoteDevice?) {
        if (dev?.id == target?.id || connecting != null) return
        scope.launch {
            swapping {
                val i = index
                val at = positionSeconds()
                val had = i in queue.indices && (playing || suspended)
                val wasPlaying = playing && !paused
                // Conectar puede tardar: mientras tanto la canción sigue en su punto, no detenida (D-344).
                busy = had && wasPlaying
                if (target != null) remoteDisconnect() else if (playing) { stopLocked(); abandonFocus() }
                if (had) parkAt(i, at)
                halted = !wasPlaying   // desde aquí cuenta lo que se pida mientras conecta
                interrupted = false
                if (dev == null) {
                    add("Salida", "Vuelve a este teléfono")
                    syncDevice()
                    bind(localKey)
                    if (had && wasPlaying) fullStart(i, at)
                    return@swapping
                }
                connecting = dev
                val r = try { remotes.connect(dev) } catch (e: Exception) {
                    fail(str(R.string.pl_connect_failed, dev.name, e.message ?: e.javaClass.simpleName))
                    null
                } finally { connecting = null }
                if (r == null) return@swapping   // queda en pausa en el teléfono
                renderer = r
                target = dev
                remoteInfo = describeCaps(r)
                add("Salida · ${dev.kind.label}", "${dev.name} ${dev.model}\n${remoteInfo}")
                // Pausa o Detener mientras conectaba: no se le manda nada, así no suena ni un instante. Reproducir la carga ahí.
                val play = !halted
                if (had && stopping?.isActive != true && (play || !wasPlaying)) {
                    settleHalt()
                    remoteStart(i, resumeAt, play)
                } else {
                    settleHalt()
                    setPausedState(false)
                }
            }
        }
    }

    private fun describeCaps(r: Renderer): String {
        val f = r.caps.mimes.map { it.removePrefix("audio/").uppercase() }.sorted().joinToString(", ").ifEmpty { str(R.string.pl_not_reported) }
        val next = when {
            r.device.kind == RemoteDevice.Kind.CAST -> str(R.string.pl_cast_preload)
            r.supportsNext -> str(R.string.pl_gets_next)
            else -> str(R.string.pl_no_next)
        }
        return str(R.string.pl_accepts, f, next)
    }

    /** Abre una canción para el servidor de audio (del teléfono o de la nube). */
    private suspend fun openForRemote(u: Uri): ParcelFileDescriptor? =
        if (isLocal(u)) withContext(Dispatchers.IO) { runCatching { context.contentResolver.openFileDescriptor(u, "r") }.getOrNull() }
        else runCatching { openRemote?.invoke(u) }.getOrNull()

    private fun songOf(t: Track): Publisher.Song {
        val m = meta[t.uri] ?: t.tags
        val file = t.info?.copy?.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: t.name
        return Publisher.Song(t.key, t.uri, file, m?.title?.ifBlank { null } ?: t.name.substringBeforeLast('.'), m?.artist, m?.album,
            t.artPath, m?.art, t.info?.copy?.offline == true)
    }

    private suspend fun prepareRemote(i: Int, r: Renderer): Publisher.Prepared {
        val force = when {
            remoteAlwaysPcm(r.device.id) -> str(R.string.pl_force_pcm)
            dsp.active || rgMode != RgMode.OFF -> str(R.string.pl_force_dsp)
            else -> null
        }
        return publisher.prepare(songOf(queue[i]), r, force, processing())
    }

    /**
     * La canción llegó al equipo, o no va a llegar: desde aquí cuenta la pausa del equipo. Pero si otra espera su turno, una Pausa de
     * mientras tanto también es para ella.
     */
    private fun settleHalt() { if (inLine == 0) halted = false }

    /** Carga la pista [i] en el equipo desde [at] segundos. Con [ops] tomado. */
    private suspend fun remoteStart(i: Int, at: Double, play: Boolean = true) {
        val r = renderer ?: return
        if (i !in queue.indices) return
        busy = true
        openingAt = at
        try {
            remotePoll?.cancel()
            remotePoll = null
            val prep = try { prepareRemote(i, r) } catch (e: Exception) {
                fail(str(R.string.pl_prepare_failed, queue[i].name, r.device.name, e.message ?: e.javaClass.simpleName))
                return remoteWaits(i, at)
            }
            if (play && halted) return remoteWaits(i, at)   // Pausa o Detener llegaron antes de mandarla
            try {
                r.load(prep.item, at)
                if (!play || halted) runCatching { r.pause() }
            } catch (e: Exception) {
                fail(str(R.string.pl_remote_play_failed, r.device.name, queue[i].name, e.message ?: e.javaClass.simpleName))
                return remoteWaits(i, at, silence = true)   // no se sabe con qué se quedó el equipo
            }
            val sounds = play && !halted
            settleHalt()
            remoteNow = prep
            remoteNext = null
            remoteNextIndex = -1
            warning = null
            index = i
            decoderAt = i
            ended = false
            suspended = false
            val src = sourceOf(prep.source)
            formats[i] = src
            source = src
            loadMeta(i)
            playing = true
            paused = !sounds
            playingOutput = null
            remoteCommandAt = System.currentTimeMillis()
            live = Live(at, prep.source.seconds, 0, 0, "")
            volumeControl = if (r.hasVolume) VolumeControl.REMOTE else VolumeControl.NONE
            path = remotePath(prep, r)
            holdLocks(sounds)
            add("Pista ${i + 1} en ${r.device.name}", "${queue[i].name}\n${deliveryText(prep.item)}\n${prep.item.url.substringBefore("?")}")
            queueRemoteNext(prep)
            remotePoll = scope.launch { pollRemote() }
        } finally {
            busy = false
        }
    }

    /**
     * La canción [i] no llegó al equipo: queda en pausa en [at], y Reproducir la manda otra vez. Si el equipo seguía con la anterior, o
     * con [silence], se le pide que calle: en su turno, porque puede tardar, y no si antes se le mandó otra.
     */
    private fun remoteWaits(i: Int, at: Double, silence: Boolean = playing && !paused) {
        if (silence) renderer?.let { r -> scope.launch { ops.withLock { if (!playing && renderer === r) runCatching { r.stop() } } } }
        playing = false
        paused = false
        settleHalt()
        volumeControl = VolumeControl.NONE
        holdLocks(false)
        parkAt(i, at)
    }

    /** Le entrega al equipo la siguiente de la cola (o ninguna). Con [ops] tomado. */
    private suspend fun remoteQueueNext() {
        val r = renderer ?: return
        if (!r.supportsNext) { remoteNext = null; remoteNextIndex = -1; return }
        val n = nextOf(index)
        if (n !in queue.indices) {
            runCatching { r.setNext(null) }
            remoteNext = null
            remoteNextIndex = -1
            gaplessNext = null
            return
        }
        val prep = try { prepareRemote(n, r) } catch (e: Exception) {
            add("Siguiente en ${r.device.name}", "No se pudo preparar \"${queue[n].name}\": ${e.message}")
            return
        }
        try {
            r.setNext(prep.item)
            remoteNext = prep
            remoteNextIndex = n
            formats[n] = sourceOf(prep.source)
            gaplessNext = r.device.kind == RemoteDevice.Kind.DLNA
            loadMeta(n)
        } catch (e: Exception) {
            add("Siguiente en ${r.device.name}", "El equipo no aceptó la siguiente: ${e.message}. Se cargará al terminar.")
            remoteNext = null
            remoteNextIndex = -1
        }
    }

    private suspend fun pollRemote() {
        var sawPlay = false
        var errors = 0
        var lastPos = 0.0
        while (scope.isActive && playing && target != null) {
            // Cerca del final se pregunta más seguido: así la pantalla cambia de canción casi junto con el equipo.
            val left = remoteNow?.source?.seconds?.minus(lastPos) ?: 99.0
            delay(if (remoteNext != null && !paused && left < 4) 250 else 1000)
            val r = renderer ?: return
            val now = remoteNow ?: return
            val st = try { r.status() } catch (e: Exception) {
                if (++errors >= 6) {
                    fail(str(R.string.pl_remote_lost, r.device.name))
                    halts.note("Se perdió la conexión con el equipo de la red")
                    ops.withLock {
                        remoteHalt(stop = false)
                        if (index in queue.indices) { suspended = true; parked = true }   // se reanuda en el mismo punto
                    }
                    return
                }
                continue
            }
            errors = 0
            val nx = remoteNext
            // El equipo pasó solo a la siguiente: por la dirección que informa o porque volvió a empezar al terminar.
            val wrapped = nx != null && st.state == RemoteState.PLAYING && lastPos > now.source.seconds - 6 && st.position < 3 && now.source.seconds > 8
            if (nx != null && ((st.currentUrl != null && st.currentUrl == nx.item.url && now.item.url != nx.item.url) || wrapped)) {
                ops.withLock { remoteAdvanced(st) }
                sawPlay = true
                lastPos = st.position
                continue
            }
            val fresh = System.currentTimeMillis() - remoteCommandAt > 2500
            when (st.state) {
                RemoteState.PLAYING, RemoteState.PAUSED -> {
                    sawPlay = true
                    if (fresh) paused = st.state == RemoteState.PAUSED
                }
                RemoteState.ENDED, RemoteState.STOPPED, RemoteState.NO_MEDIA -> if (sawPlay && fresh) {
                    scope.launch { onRemoteEnded(now) }
                    return
                }
                RemoteState.ERROR -> if (fresh) {
                    fail(st.error ?: "${r.device.name} no pudo reproducir la canción.")
                    scope.launch { onRemoteEnded(now) }
                    return
                }
                RemoteState.BUFFERING -> {}
            }
            if (st.volume != null && fresh) remoteVolume = st.volume
            lastPos = st.position
            live = Live(st.position, st.duration.takeIf { it > 0 } ?: now.source.seconds, 0, 0,
                "${r.device.name} · " + when (st.state) {
                    RemoteState.PLAYING -> "reproduciendo"; RemoteState.PAUSED -> "en pausa"; RemoteState.BUFFERING -> "cargando"
                    else -> st.state.name.lowercase()
                })
            holdLocks(!paused)
        }
    }

    /** El equipo pasó a la siguiente que tenía por adelantado. Con [ops] tomado. */
    private suspend fun remoteAdvanced(st: RemoteStatus) {
        val nx = remoteNext ?: return
        val r = renderer ?: return
        val n = remoteNextIndex
        remoteNow = nx
        remoteNext = null
        remoteNextIndex = -1
        if (n in queue.indices) {
            index = n
            decoderAt = n
            source = sourceOf(nx.source)
            loadMeta(n)
            add("En ${r.device.name} → pista ${n + 1}", queue[n].name)
        }
        path = remotePath(nx, r)
        // La posición de la nueva ya, sin esperar la próxima consulta.
        live = Live(st.position, nx.source.seconds, 0, 0, "${r.device.name} · reproduciendo")
        queueRemoteNext(nx)
    }

    /** Entrega la que sigue a [now] en su turno: prepararla no demora la pantalla ni los botones. */
    private fun queueRemoteNext(now: Publisher.Prepared) {
        scope.launch { ops.withLock { if (playing && remoteNow === now) remoteQueueNext() } }
    }

    /** Terminó [now] y el equipo no tenía la siguiente: se carga a mano (con una pausa corta) o termina la cola. */
    private suspend fun onRemoteEnded(now: Publisher.Prepared) {
        ops.withLock {
            // Mientras esperaba su turno se eligió otra, o ya se le mandó: suena esa, no la que seguía (D-344).
            if (target == null || !playing || starting > 0 || remoteNow !== now) return@withLock
            val n = nextOf(index)
            if (n in queue.indices) remoteStart(n, 0.0)
            else {
                add("Fin de la cola", target?.name ?: "")
                remoteHalt(stop = false)
                ended = true
            }
        }
    }

    private fun remotePlay() {
        val r = renderer ?: return
        when {
            // Se está mandando otra: si se había pausado, ya no. La que sonaba no vuelve.
            busy || starting > 0 -> paused = false
            playing && paused -> {
                paused = false
                remoteCommandAt = System.currentTimeMillis()
                holdLocks(true)
                scope.launch { runCatching { r.play() }.onFailure { fail("${r.device.name}: ${it.message}") } }
            }
            playing -> {}
            ended -> playIndex(0)
            index >= 0 -> playIndex(index, if (suspended) resumeAt else 0.0)
        }
    }

    private fun remotePause(by: By) {
        val r = renderer ?: return
        if (playing && !paused || busy || starting > 0) halts.note("Pausa en el equipo de la red: ${by.name()}")
        if (busy || starting > 0) halted = true   // la que se está mandando no suena al llegar
        val sounds = playing && !paused
        if (sounds || halted) paused = true
        if (!sounds) return
        remoteCommandAt = System.currentTimeMillis()
        holdLocks(false)
        scope.launch { runCatching { r.pause() }.onFailure { fail("${r.device.name}: ${it.message}") } }
    }

    private fun remoteSeek(seconds: Double) {
        val r = renderer ?: return
        if (!playing) { resumeAt = seconds.coerceAtLeast(0.0); return }
        live = live?.copy(position = seconds)
        remoteCommandAt = System.currentTimeMillis()
        scope.launch { runCatching { r.seek(seconds) }.onFailure { fail(str(R.string.pl_remote_seek_failed, r.device.name, it.message.orEmpty())) } }
    }

    /** Deja de sonar en el equipo (sigue conectado). Con [ops] tomado. */
    private suspend fun remoteHalt(stop: Boolean) {
        remotePoll?.cancel()
        remotePoll = null
        if (stop) renderer?.let { r -> runCatching { r.stop() } }
        if (playing) resumeAt = live?.position ?: 0.0
        playing = false
        paused = false
        volumeControl = VolumeControl.NONE
        holdLocks(false)
    }

    /** Se desconecta del equipo y vuelve todo a este teléfono. Con [ops] tomado. */
    private suspend fun remoteDisconnect() {
        remoteHalt(stop = true)
        renderer?.let { r -> runCatching { r.release() } }
        renderer = null
        target = null
        settleHalt()
        remoteInfo = null
        remoteNow = null
        remoteNext = null
        server.unpublishAll()
        path = null
    }

    @android.annotation.SuppressLint("WakelockTimeout")
    private fun holdLocks(on: Boolean) {
        if (on) { if (!wakeLock.isHeld) wakeLock.acquire() } else if (wakeLock.isHeld) wakeLock.release()
        remoteActive = on
    }

    /**
     * Hace falta el Wi-Fi (D-344): un equipo de la red suena, o la canción de ahora o la que sigue vienen de la nube o de un servidor.
     * No para archivos del teléfono ni con la música en pausa hace rato, detenida o esperando que la persona la retome.
     */
    private fun needsWifi(): Boolean = if (target != null) remoteActive else
        (playing || busy) && !resting && (fromNetwork(index) || fromNetwork(nextOf(index)))

    private fun fromNetwork(i: Int): Boolean = queue.getOrNull(i)?.let { !isLocal(it.uri) && it.info?.copy?.offline != true } ?: false

    private fun sourceOf(s: app.nimbeat.remote.Formats.Source) = Source(
        codec = s.codec, dsd = s.dsd, sampleRate = s.sampleRate, channels = 2, bits = s.bits, seconds = s.seconds,
        lossless = s.lossless, floatSource = false, bitrate = 0, dsdMultiple = if (s.dsd) s.sampleRate / 44_100 / 64 else 0,
    )

    private fun deliveryText(item: RemoteItem): String = when (val d = item.delivery) {
        RemoteItem.Delivery.Original -> str(R.string.pl_served_original, item.mime)
        RemoteItem.Delivery.Direct -> str(R.string.pl_direct_cloud)
        is RemoteItem.Delivery.Converted -> str(R.string.pl_converts_to, d.detail, d.reason)
    }

    private fun remotePath(prep: Publisher.Prepared, r: Renderer): Path {
        val src = prep.source
        val stages = mutableListOf<Stage>()
        stages += Stage("Origen", "${src.codec} · " + if (src.dsd) "DSD (${khz(src.sampleRate)})" else
            "${src.bits} bit / ${khz(src.sampleRate)}" + if (src.lossless) str(R.string.pl_dot_lossless) else str(R.string.pl_dot_lossy))
        val d = prep.item.delivery
        stages += Stage("Envío", deliveryText(prep.item))
        if (d is RemoteItem.Delivery.Converted) stages += processingStages(sourceOf(src), true)
        stages += Stage("Equipo", "${r.device.kind.label} · ${r.device.name}" + when (r.device.kind) {
            RemoteDevice.Kind.CAST -> str(R.string.pl_cast_decodes)
            RemoteDevice.Kind.DLNA -> str(R.string.pl_device_decodes)
        })
        stages += Stage("Entre canciones", when {
            r.device.kind == RemoteDevice.Kind.CAST -> str(R.string.pl_cast_preload2)
            r.supportsNext -> str(R.string.pl_gets_next2)
            else -> str(R.string.pl_no_next2)
        })
        if (r.hasVolume) stages += Stage("Volumen", str(R.string.pl_devices_own))
        val level = when (d) {
            RemoteItem.Delivery.Original, RemoteItem.Delivery.Direct -> Level.REMOTE_ORIGINAL
            is RemoteItem.Delivery.Converted ->
                if (!src.dsd && src.lossless && d.sampleRate == src.sampleRate && d.bits >= src.bits) Level.REMOTE_PCM else Level.REMOTE_CONVERTED
        }
        if (d is RemoteItem.Delivery.Converted && (dsp.active || rgMode != RgMode.OFF) && level == Level.REMOTE_PCM)
            return Path(Level.PROCESSED, processedNote() + str(R.string.pl_device_decides_tail), stages)
        val note = when (level) {
            Level.REMOTE_PCM -> str(R.string.pl_container_only, d.let { (it as RemoteItem.Delivery.Converted).container.mime })
            Level.REMOTE_CONVERTED -> str(R.string.pl_device_decides)
            else -> str(R.string.pl_device_decides)
        }
        return Path(level, note, stages)
    }

    // ---------------------------------------------------------------- fase 5: ecualizador y ReplayGain (D-126)

    /** Lo que necesita un motor que convierte para un equipo de la red. */
    private fun processing() = Publisher.Processing(dsp.engineConfig(), rgEngineMode(), rgUntaggedDb, rgPreventClip)

    private fun loadDsp(key: String): Eq.Settings =
        prefs.getString("dsp:$key", null)?.let { runCatching { Eq.settingsOf(JSONObject(it)) }.getOrNull() } ?: Eq.Settings()

    /** Carga los ajustes de la salida donde suena, si cambió. */
    private fun syncDsp() {
        val key = target?.id ?: localKey
        if (key == dspKey) return
        dspKey = key
        dsp = loadDsp(key)
        pushDsp()
    }

    /** El nombre de la salida dueña de [dsp], para mostrar "Ecualizador de …". */
    fun dspOutputName(): String = target?.let { nameOf(it) } ?: localOutputs.firstOrNull { it.key == dspKey }?.let { nameOf(it) } ?: deviceLabel

    /** ¿La salida dueña de [dsp] es un DAC USB? (solo ahí tiene sentido elegir DSD nativo o procesado). */
    fun dspIsDac(): Boolean = target == null && dspKey.startsWith("usb:")

    /** Cambia los ajustes de la salida actual: suenan al instante (el motor funde la curva en 20 ms). */
    fun updateDsp(s: Eq.Settings) {
        val before = dsp
        if (s == before) return
        dsp = s
        prefs.edit().putString("dsp:$dspKey", Eq.toJson(s).toString()).apply()
        pushDsp()
        // DSD sonando nativo o por DoP: si ahora hay que procesarlo (o deja de hacer falta), se reabre en el mismo punto.
        val needs = { e: Eq.Settings -> e.active && e.dsdProcessed }
        if (target == null && playing && source?.dsd == true && needs(before) != needs(s)) reopenHere("Ecualizador")
    }

    private fun pushDsp() {
        if (engineUsed) engine.setDsp(dsp.engineConfig())
        if (target != null) publisher.update(processing())
        refreshPath()
    }

    fun savePreset(name: String) {
        val p = dsp.preset.copy(name = name.trim().take(40).ifEmpty { "Mi preset" })
        val i = userPresets.indexOfFirst { it.name == p.name }
        if (i >= 0) userPresets[i] = p else userPresets += p
        savePresets()
        updateDsp(dsp.copy(preset = p, base = p.name))
    }

    /** Agrega un preset importado (AutoEQ, archivo) y lo deja sonando. */
    fun addPreset(p: Eq.Preset) {
        val i = userPresets.indexOfFirst { it.name == p.name }
        if (i >= 0) userPresets[i] = p else userPresets += p
        savePresets()
        updateDsp(dsp.copy(eqOn = true, preset = p, base = p.name))
    }

    fun deletePreset(name: String) {
        userPresets.removeAll { it.name == name }
        savePresets()
    }

    private fun savePresets() {
        prefs.edit().putString("eqPresets", org.json.JSONArray().apply { userPresets.forEach { put(Eq.toJson(it)) } }.toString()).apply()
    }

    fun changeReplayGain(mode: RgMode = rgMode, untaggedDb: Double = rgUntaggedDb, preventClip: Boolean = rgPreventClip) {
        rgMode = mode
        rgUntaggedDb = untaggedDb
        rgPreventClip = preventClip
        prefs.edit().putString("rgMode", mode.name).putFloat("rgUntagged", untaggedDb.toFloat()).putBoolean("rgPreventClip", preventClip).apply()
        pushRg()
    }

    /** 0 apagado, 1 canción, 2 álbum (lo que entiende el motor). */
    private fun rgEngineMode(): Int = when (rgMode) {
        RgMode.OFF -> 0
        RgMode.TRACK -> 1
        RgMode.ALBUM -> 2
        RgMode.AUTO -> if (albumInOrder()) 2 else 1
    }

    /** Suena un álbum en orden: varias canciones del mismo álbum y sin aleatorio. */
    fun albumInOrder(): Boolean {
        if (shuffle || queue.size < 2) return false
        val keys = queue.map { it.info?.album ?: meta[it.uri]?.album ?: it.tags?.album ?: it.folder }
        return keys.first().isNotBlank() && keys.all { it == keys.first() }
    }

    private fun pushRg() {
        if (engineUsed) engine.setReplayGain(rgEngineMode(), rgUntaggedDb, rgPreventClip)
        signal = signal?.copy(gainDb = source?.let(::replayGainFor)?.first ?: 0.0)   // el motor lo confirma enseguida
        if (target != null) publisher.update(processing())
        refreshPath()
    }

    /** La ganancia de ReplayGain para [src] con los ajustes actuales, y de dónde sale (igual que el motor). */
    fun replayGainFor(src: Source): Pair<Double, String>? {
        val mode = rgEngineMode()
        if (mode == 0) return null
        val (g, peak, from) = when {
            mode == 2 && src.rgAlbum != null -> Triple(src.rgAlbum, src.rgAlbumPeak, "del álbum")
            src.rgTrack != null -> Triple(src.rgTrack, src.rgTrackPeak, "de la canción")
            src.rgAlbum != null -> Triple(src.rgAlbum, src.rgAlbumPeak, "del álbum (la canción no tiene)")
            else -> Triple(rgUntaggedDb, null, "sin etiquetas")
        }
        var lin = Math.pow(10.0, g / 20)
        var limited = false
        if (rgPreventClip && peak != null && peak > 0 && lin * peak > 1) { lin = 1 / peak; limited = true }
        return 20 * kotlin.math.log10(lin) to (from + if (limited) ", limitada por el pico" else "")
    }

    /** Los dB que ReplayGain le cambia a [src], según el motor. */
    private fun gainOf(src: Source): Double = signal?.gainDb ?: replayGainFor(src)?.first ?: 0.0

    /** Etapas de la ruta de señal para el procesado (D-64: todo esto quita el bit-perfect). */
    private fun processingStages(src: Source, pcm: Boolean): List<Stage> {
        val out = mutableListOf<Stage>()
        if (rgMode != RgMode.OFF) out += Stage("ReplayGain", if (!pcm) str(R.string.pl_not_dsd_dop) else
            replayGainFor(src)!!.let { (db, from) -> "${rgMode.label}" + (if (rgMode == RgMode.AUTO) " (${if (rgEngineMode() == 2) str(R.string.pl_album_lc) else str(R.string.pl_song_lc)})" else "") +
                ": ${Eq.db(db)}, $from" }, applied = pcm && (target != null || gainOf(src) != 0.0))
        if (dsp.eqActive) out += Stage("Ecualizador", if (!pcm) str(R.string.pl_eq_not_dsd) else
            str(R.string.pl_eq_stage, Eq.label(dsp.preset.name), dsp.preset.bands.size, Eq.db(dsp.preset.preampDb)) +
                (if (dsp.preset.autoPreamp) str(R.string.pl_auto_paren) else "") + str(R.string.pl_double_precision))
        if (dsp.crossfeed > 0) out += Stage("Crossfeed", if (!pcm) str(R.string.pl_not_dsd) else str(R.string.pl_bauer, Eq.CROSSFEED[dsp.crossfeed]))
        if (dsp.balance != 0.0) out += Stage("Balance", if (!pcm) str(R.string.pl_not_dsd) else balanceText(dsp.balance))
        return out
    }

    private fun processedNote(): String {
        val what = listOfNotNull(
            str(R.string.pl_proc_eq).takeIf { dsp.eqActive }, str(R.string.pl_proc_crossfeed).takeIf { dsp.crossfeed > 0 },
            str(R.string.pl_proc_balance).takeIf { dsp.balance != 0.0 }, "ReplayGain".takeIf { rgMode != RgMode.OFF && (target != null || source?.let(::gainOf) != 0.0) },
        )
        val list = if (what.size > 1) what.dropLast(1).joinToString(", ") + str(R.string.pl_and) + what.last() else what.firstOrNull() ?: str(R.string.pl_proc_generic)
        return str(if (what.size > 1) R.string.pl_proc_note_many else R.string.pl_proc_note_one, list.replaceFirstChar { it.uppercase() }) +
            if (clips > 0) str(R.string.pl_proc_clipped, clips) else ""
    }

    private fun refreshPath() {
        val src = source ?: return
        if (target != null) { val r = renderer; val n = remoteNow; if (r != null && n != null) path = remotePath(n, r) }
        else if (playing && lastWire != null) path = buildPath(src)
    }

    /** Vuelve a abrir la salida en el mismo punto (cambió algo que decide el formato de cable). */
    private fun reopenHere(why: String) {
        scope.launch {
            swapping {
                if (!playing || target != null) return@swapping
                val at = live?.position ?: 0.0
                add(why, "Se reabre la salida en el mismo punto")
                busy = true
                openingAt = at
                bind(soundKey)
                stopLocked()
                fullStart(index, at)
            }
        }
    }

    // ---------------------------------------------------------------- avisos del sistema

    private val usbDetached = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION")
            val dev = i.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
            val held = usb.device?.deviceName == dev.deviceName
            if (coming && (held && playingOutput == Output.EXCLUSIVE || usbKey(dev) in boundComing))   // sonaba ahí, o la elegida se pidió para ahí
                loseComing("se desconectó el DAC", str(R.string.pl_dac_disconnected))
            if (held) {
                gate.connected(0)   // una orden de volumen en vuelo ya no cuenta
                scope.launch {
                    swapping {
                        val other = usb.device.let { it != null && it.deviceName != dev.deviceName }   // mientras tanto se abrió en otro
                        if (playing && playingOutput == Output.EXCLUSIVE && !other) lose("Se desconectó el cable del DAC", str(R.string.pl_dac_disconnected), maybeBack = false)
                        if (usb.device?.deviceName == dev.deviceName) dropDac()
                    }
                }
            }
            releasedDac = false   // al reconectar el cable, Android vuelve a ver el DAC
            autoExclusive = false
            syncDevice(excluding = dev.deviceName)
            quietIfGone()
            if (output == Output.SHARED) warning = null
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            comeback.becameNoisy()
            // La salida de Android se desconectó (audífonos, Bluetooth o el DAC): pausa, para no seguir por el altavoz.
            if (coming) {
                // Con el ajuste apagado, si sonara la salida se cerraría sola y quedaría en pausa igual: aquí nadie la sigue. No cuenta
                // si lo que suena, o la salida para la que se pidió, no es una de esas.
                if (if (playingOutput != null) playingOutput != Output.EXCLUSIVE && (pauseOnDisconnect || soundKey != SPEAKER)
                    else boundComing.any { !it.startsWith("usb:") })
                    loseComing("se desconectaron los audífonos o el Bluetooth", str(R.string.pl_android_out_gone))
            } else if (pauseOnDisconnect && playing && !paused && playingOutput != Output.EXCLUSIVE && target == null) {
                pause { "se desconectaron los audífonos o el Bluetooth" }
                add("Salida de audio desconectada", "Pausa (los audífonos o el Bluetooth se desconectaron).")
            }
        }
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (added.any(AndroidMixer::isUsb)) add("Android ve un DAC USB", added.filter(AndroidMixer::isUsb).joinToString { "${it.productName} (id ${it.id})" })
            val outputs = added.filter { AndroidMixer.isUsb(it) || it.type in BT_TYPES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (outputs.isEmpty()) return
            // Unos audífonos Bluetooth con perfil Fijo: se les pone su códec al conectarse (D-139).
            added.filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }.map { bt.key(it.address, it.productName?.toString().orEmpty()) }.filter { btAddress(it) != null }.forEach { key ->
                scope.launch { delay(1500); btWork.withLock { if (btProfileOf(key).mode == BtProfile.Mode.FIXED) applyFixed(key, tell = false) } }
            }
            localChoice = null   // se conectó algo: suena ahí, como hace Android
            if (!playing && !busy) syncDevice() else refreshShown()
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (!playing && !busy) syncDevice() else refreshShown()
            quietIfGone()
        }
    }

    private fun registerListeners() {
        ContextCompat.registerReceiver(context, usbDetached, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED), ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_EXPORTED)
        am.registerAudioDeviceCallback(devices, null)
    }

    /** Sonando: solo se actualiza la lista y qué salida se muestra (la salida no se toca en plena canción). */
    private fun refreshShown() {
        refreshLocal()
        if (deviceKey == PHONE && localChoice == null) defaultLocal()?.let { localKey = it.key; deviceLabel = nameOf(it) }
    }

    // Va después de declarar los receptores: Kotlin inicializa en el orden del archivo. Antes se registraban desde el
    // primer init, cuando todavía eran null, y Android no entregaba ni "audífonos desconectados" ni "DAC desconectado".
    init { registerListeners() }

    /**
     * Nadie usa Nimbeat (la app se cerró sin reproducir): se cierra la salida y el DAC vuelve a Android.
     * El reproductor sigue vivo por si se vuelve a abrir la app en el mismo proceso.
     */
    fun shutdown() {
        scope.launch {
            ops.withLock {
                stopLocked()
                suspended = false
                abandonFocus()
                mixer.clear()
                if (dacName != null) releaseDac("app cerrada") else dropDac()
                if (target != null) remoteDisconnect()
                server.stop()
            }
        }
    }

    /** Las pruebas de interfaz cancelan el trabajo de fondo al terminar, para no tocar recursos ya cerrados. */
    @androidx.annotation.VisibleForTesting
    internal fun cancelBackgroundWorkForTest() {
        scope.cancel()
        // Los avisos del sistema son de todos: un reproductor ya cerrado no puede callar al de la prueba siguiente.
        listOf(usbDetached, noisy).forEach { runCatching { context.unregisterReceiver(it) } }
        am.unregisterAudioDeviceCallback(devices)
    }

    // ---------------------------------------------------------------- informe

    fun report(): String = buildString {
        appendLine("Nimbeat ${versionName()} · informe")
        appendLine("Equipo: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        target?.let { appendLine("Suena en: ${it.name} (${it.kind.label}${it.model.takeIf { m -> m.isNotBlank() }?.let { m -> ", $m" } ?: ""})" + (remoteInfo?.let { i -> " · $i" } ?: "")) }
        appendLine("Dispositivo: $deviceLabel")
        appendLine("Salida elegida: ${output.label}" + (if (output == Output.AUTO && autoExclusive) " (ahora en exclusivo)" else "") +
            (dacName?.let { " · DAC en exclusivo: $it" } ?: ""))
        appendLine("Volumen: ${volumeMode.label} · ${volumeText()}" + (usbVolume?.takeIf { it.optBoolean("available") }?.let {
            " · DAC por USB de %.1f a %.1f dB".format(Locale("es"), it.optDouble("minDb"), it.optDouble("maxDb")) } ?: ""))
        current?.let { appendLine("Pista ${index + 1} de ${queue.size}: ${it.name}" + (meta[it.uri]?.let { m ->
            " · " + listOfNotNull(m.title, m.artist, m.album).joinToString(" · ") } ?: "")) }
        if (suspended) appendLine((if (parked) "En pausa tras cambiar de salida" else "Salida cerrada por pausa larga") + " (se reanuda en ${time(resumeAt)})")
        path?.let { p ->
            appendLine("Ruta de señal: ${p.level?.label ?: "-"}" + (p.note?.let { " ($it)" } ?: ""))
            p.evidence?.let { appendLine("  Frecuencia: " + when (it) {
                Evidence.CONFIRMED -> "confirmada por el DAC"
                Evidence.REQUESTED -> "solicitada a Android, sin confirmar"
                Evidence.COMPATIBLE -> "enviada tal cual; el DAC no informa la suya"
            }) }
            p.stages.forEach { appendLine("  ${it.title}: ${it.detail}") }
        }
        live?.let { appendLine("En vivo: ${liveSummary()}") }
        append(btReport())
        halts.lines().takeIf { it.isNotEmpty() }?.let { appendLine("\n== Por qué se detuvo la música ==\n" + it.joinToString("\n")) }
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
        private val nextKey = java.util.concurrent.atomic.AtomicLong()
        const val PHONE = "phone"
        const val SPEAKER = "speaker"
        const val WIRED = "wired"
        /** A2DP, y LE Audio (auriculares, parlante, difusión). */
        private val BT_TYPES = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26, 27, 30)
        const val RANGE_DB = 60.0      // la barra va de −60 dB a 0 dB (y abajo del todo, silencio)
        const val STEP_DB = 2.0        // un toque de los botones de volumen
        const val VOLUME_STEPS = (RANGE_DB / STEP_DB).toInt()   // 30 pasos de 2 dB (la sesión multimedia los usa)
        private val APP = By { "la app" }
        /** Lo que se espera a que el servicio llegue al primer plano. Android da un servicio en mucho menos. */
        const val FOREGROUND_WAIT_MS = 2_000L
        /** En pausa este rato, el Wi-Fi ya no se retiene, aunque la salida siga abierta. */
        const val REST_MS = 300_000L
        /** Lo que se espera la respuesta al permiso USB. Si llega después, el permiso queda dado para la próxima vez. */
        const val PERMISSION_WAIT_MS = 60_000L
        val LONG_PAUSE_OPTIONS = listOf(5, 15, 30, 0)          // D-29: minutos de pausa larga que cierran la salida; 0 = nunca
        fun dbOf(v: Float): Double = RANGE_DB * (v - 1.0)
        fun gainOf(v: Float): Double = if (v <= 0f) 0.0 else Math.pow(10.0, dbOf(v) / 20.0)
        fun dbText(v: Float): String = if (v <= 0f) str(R.string.pl_silence) else if (v >= 1f) "0 dB" else "%.1f dB".format(app.nimbeat.ui.UiText.locale, dbOf(v))
        fun balanceText(b: Double): String = when {
            b == 0.0 -> str(R.string.pl_center)
            b < 0 -> str(R.string.pl_right_lower, Math.round(-b * 100))
            else -> str(R.string.pl_left_lower, Math.round(b * 100))
        }
        private val BIT_PERFECT_LEVELS = setOf(Level.PATH_BIT_PERFECT, Level.BIT_PERFECT_REQUESTED, Level.NO_RESAMPLING, Level.DIGITAL_VOLUME, Level.DIRECT)
        fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(app.nimbeat.ui.UiText.locale, hz / 1000.0)
        fun time(s: Double): String {
            val t = s.toLong().coerceAtLeast(0)
            return "%d:%02d".format(t / 60, t % 60)
        }
    }
}
