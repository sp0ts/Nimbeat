package app.nimbeat.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.nimbeat.engine.DirectProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * La prueba de la salida directa del teléfono (D-137), con su estado para la pantalla y el informe de Diagnóstico.
 *
 * Cada intento abre primero, sin sonar, una salida normal (la referencia: el mezclador de Android) para saber cuál es y a
 * qué frecuencia corre. Luego abre la salida pedida y hace sonar un tono hasta que se detiene (como máximo un minuto).
 * Es directa si Android le dio otra salida y esa corre a la frecuencia pedida; si la manda al mezclador, no lo es.
 *
 * Antes de llamar al sistema se anota qué intento empieza; si la app se cierra sola en medio, la próxima vez se avisa
 * y ese intento queda marcado (no se repite solo).
 */
class DirectProbeRunner(private val context: Context) {

    data class Attempt(val key: String, val title: String, val help: String, val format: Int, val flags: Int)

    enum class Tone { GOOD, BAD, NEUTRAL, WARN }
    data class Verdict(val text: String, val tone: Tone)

    val attempts = listOf(
        Attempt("mixer", "Mezclador de Android", "La referencia: el camino normal, el de hoy.", DirectProbe.FORMAT_FLOAT, DirectProbe.FLAG_NONE),
        Attempt("d24", "Directo · 24 bit", "El formato que usan UAPP y Poweramp en el G7.", DirectProbe.FORMAT_24_PACKED, DirectProbe.FLAG_DIRECT),
        Attempt("d824", "Directo · 24 bit en 32", "Las mismas muestras de 24 bit, en contenedor de 32.", DirectProbe.FORMAT_8_24, DirectProbe.FLAG_DIRECT),
        Attempt("d32", "Directo · 32 bit", "32 bit enteros, si el teléfono los acepta.", DirectProbe.FORMAT_32, DirectProbe.FLAG_DIRECT),
    )
    val rates = listOf(44_100, 48_000, 96_000, 192_000, 384_000)

    var rate by mutableStateOf(96_000)
    /** El intento que suena ahora (su clave), o null. */
    var playing by mutableStateOf<String?>(null); private set
    /** Lo que se ve mientras suena: salida, frecuencia y segundos. */
    var live by mutableStateOf<String?>(null); private set
    val verdicts = mutableStateMapOf<String, Verdict>()
    val results = mutableStateListOf<String>()
    var info by mutableStateOf<List<String>>(emptyList()); private set
    /** El intento que no terminó la vez anterior (la app se cerró mientras sonaba), o null. */
    val unfinished: String?
    var ready by mutableStateOf(false); private set

    private val prefs = context.getSharedPreferences("direct_probe", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val native = Mutex()
    private var job: Job? = null

    init {
        unfinished = prefs.getString(PENDING, null)
        if (unfinished != null) {
            prefs.edit().remove(PENDING).commit()
            results += "${now()} La prueba \"$unfinished\" no terminó: la app se cerró mientras sonaba."
        }
    }

    /** Lee el estado del teléfono y si las funciones del sistema están (la primera vez carga el motor nativo). */
    suspend fun loadInfo() {
        info = withContext(Dispatchers.IO) {
            val s = runCatching { DirectProbe.symbols() }.getOrNull()
            ready = s?.optBoolean("ready") == true
            val lines = mutableListOf(
                "Equipo: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Quad DAC declarado: " + prop("persist.product.lge.hifiquaddac"),
                "Ajuste Hi-Fi (hifi_mode): " + (runCatching { Settings.Global.getString(context.contentResolver, "hifi_mode") }.getOrNull() ?: "no se puede leer"),
                "Salida ahora: " + outputNow(),
            )
            lines += when {
                s == null -> "Funciones del sistema: no se pudo cargar el motor"
                ready -> "Funciones del sistema: encontradas\n  ${s.optString("set")}"
                else -> "Funciones del sistema: ${s.optString("error")}"
            }
            lines
        }
    }

    fun openLgSettings() {
        val hifi = Intent("com.android.settings.HIFI_MODE_SETTINGS").setPackage("com.android.settings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(hifi)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: SecurityException) {
            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Hace sonar [a] a la frecuencia elegida. Si ya sonaba otro, lo detiene primero. */
    fun play(a: Attempt) {
        val wanted = rate
        job?.cancel()
        job = scope.launch {
            native.withLock { withContext(Dispatchers.IO) { closeNative() } }
            playing = a.key
            live = "Abriendo…"
            val label = "${a.title} · ${wanted / 1000.0} kHz".replace(".0 kHz", " kHz")
            val verdict = native.withLock {
                withContext(Dispatchers.IO) {
                    prefs.edit().putString(PENDING, label).commit()
                    // La referencia: una salida normal con la misma frecuencia, sin sonar.
                    val ref = DirectProbe.open(wanted, DirectProbe.FORMAT_FLOAT, DirectProbe.FLAG_NONE)
                    val mixer = ref.optJSONObject("out")
                    DirectProbe.close()
                    val r = DirectProbe.open(wanted, a.format, a.flags)
                    val started = if (r.optBoolean("ok")) DirectProbe.start() else null
                    judge(a, wanted, r, started, mixer?.optInt("output") ?: 0, mixer?.optInt("outputRate") ?: 0)
                }
            }
            verdicts[a.key] = verdict
            results += "${now()} $label → ${verdict.text}"
            if (!isRunning()) { finish(); return@launch }
            // Suena hasta que se detiene, como máximo un minuto. Cada segundo, qué salida usa y cuánto lleva.
            repeat(60) { second ->
                val st = native.withLock { withContext(Dispatchers.IO) { DirectProbe.status() } }
                val out = st.optJSONObject("out")
                val err = st.optInt("writeError")
                live = "Salida ${out?.optInt("output")} a ${out?.optInt("outputRate")} Hz · ${second + 1} s" +
                    (if (st.has("routedDevice")) " · dispositivo ${st.optInt("routedDevice")}" else "") +
                    (if (err != 0) " · error al escribir $err" else "")
                if (err != 0) {
                    results += "${now()} $label: Android cortó el sonido (error $err)"
                    finish()
                    return@launch
                }
                delay(1000)
            }
            finish()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        scope.launch { finish() }
    }

    private suspend fun finish() {
        native.withLock { withContext(Dispatchers.IO) { closeNative() } }
        playing = null
        live = null
    }

    private fun closeNative() {
        runCatching { DirectProbe.close() }
        prefs.edit().remove(PENDING).commit()
    }

    private suspend fun isRunning() =
        native.withLock { withContext(Dispatchers.IO) { runCatching { DirectProbe.status().optBoolean("running") }.getOrDefault(false) } }

    private fun judge(a: Attempt, rate: Int, r: org.json.JSONObject, started: Int?, mixerOutput: Int, mixerRate: Int): Verdict {
        if (!r.optBoolean("ok")) {
            val why = r.optString("error").ifEmpty { "código ${r.optInt("status")}" }
            return Verdict("Android no lo aceptó ($why)", Tone.BAD)
        }
        if (started != 0) return Verdict("Se abrió pero no arrancó (código $started)", Tone.BAD)
        val out = r.optJSONObject("out")
        val output = out?.optInt("output") ?: 0
        val outRate = out?.optInt("outputRate") ?: 0
        val frames = out?.optInt("outputFrames")?.takeIf { it > 0 }?.let { " · búfer $it" } ?: ""
        val where = "salida $output a $outRate Hz$frames"
        return when {
            a.flags == DirectProbe.FLAG_NONE -> Verdict("Mezclador: $where", Tone.NEUTRAL)
            output == mixerOutput -> Verdict("Va al mezclador ($where): no es directo", Tone.BAD)
            outRate != rate -> Verdict("Otra salida, pero no corre a $rate Hz ($where)", Tone.WARN)
            outRate == mixerRate -> Verdict("Otra salida a $rate Hz, igual que el mezclador: confirmar con adb ($where)", Tone.WARN)
            else -> Verdict("Salida directa: corre a $rate Hz, aparte del mezclador ($where)", Tone.GOOD)
        }
    }

    private fun outputNow(): String {
        val am = context.getSystemService(AudioManager::class.java)
        val types = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        return when {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP in types -> "Bluetooth (el Quad DAC no se usa)"
            AudioDeviceInfo.TYPE_USB_HEADSET in types || AudioDeviceInfo.TYPE_USB_DEVICE in types -> "USB (el Quad DAC no se usa)"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES in types || AudioDeviceInfo.TYPE_WIRED_HEADSET in types -> "audífonos con cable"
            AudioDeviceInfo.TYPE_LINE_ANALOG in types -> "salida de línea con cable"
            else -> "altavoz (conecta audífonos con cable)"
        }
    }

    private fun prop(name: String) = runCatching { DirectProbe.property(name) }.getOrDefault("").ifEmpty { "no se puede leer" }

    /** Para el informe de Diagnóstico; vacío si nunca se usó la prueba. */
    fun report(): String =
        if (results.isEmpty()) "" else "\n\n== Salida directa (prueba) ==\n" + (info.joinToString("\n").ifEmpty { "" }) +
            (if (info.isEmpty()) "" else "\n") + results.joinToString("\n")

    private fun now() = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())

    private companion object {
        const val PENDING = "pending"
    }
}
