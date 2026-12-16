package app.nimbeat.player

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.util.Locale
import kotlin.coroutines.resume

/**
 * El códec Bluetooth (A2DP) de unos audífonos: leerlo y cambiarlo (D-139).
 *
 * Android no tiene una forma pública de hacerlo: el menú de Opciones de desarrollador llama a
 * BluetoothA2dp.getCodecStatus() y setCodecConfigPreference(), que no son públicas. Las apps como Bluetooth Codec Changer
 * las llaman igual, por reflexión, y aquí se hace lo mismo. Lo que pide cada versión (revisado en el código de Android):
 * - Android 9 a 12: el permiso de Bluetooth (en 12, "dispositivos cercanos").
 * - Android 13: "dispositivos cercanos".
 * - Android 14 a 16: además, que el usuario autorice esos audífonos una vez en una ventana del sistema (asociación de
 *   dispositivo complementario, CompanionDeviceManager). Sin eso, Android rechaza el cambio.
 * Cada fabricante puede bloquearlo igual: después de pedir un cambio se vuelve a leer el códec y solo cuenta lo que quedó.
 *
 * La configuración (BluetoothCodecConfig) se arma con su Builder público desde Android 13 y con el constructor (no
 * público) antes.
 */
class BtCodecs(private val context: Context) {

    /** Una configuración de códec. En las capacidades, [rates] y [bits] son máscaras con varias opciones. */
    data class Config(val type: Int, val rates: Int, val bits: Int, val channels: Int, val specific1: Long) {
        val name get() = codecName(type)
        val rate get() = RATES.firstOrNull { rates and it.first != 0 }?.second ?: 0
        val bitDepth get() = BITS.firstOrNull { bits and it.first != 0 }?.second ?: 0
        val rateList get() = RATES.filter { rates and it.first != 0 }.map { it.second }
        val bitList get() = BITS.filter { bits and it.first != 0 }.map { it.second }
        /** "LDAC 990 kbps · 24 bit / 96 kHz". */
        val text get() = buildString {
            append(name)
            if (type == LDAC) ldacName(specific1)?.let { append(" $it") }
            if (bitDepth > 0 || rate > 0) append(" · ")
            if (bitDepth > 0) append("$bitDepth bit")
            if (bitDepth > 0 && rate > 0) append(" / ")
            if (rate > 0) append(khz(rate))
        }
    }

    data class Status(val current: Config, val selectable: List<Config>, val local: List<Config>)

    /** Cómo quedó un pedido de cambio. */
    sealed class Result {
        data class Done(val status: Status) : Result()
        /** Android lo aceptó pero el códec no cambió a lo pedido (el audífono o el fabricante no lo permiten). */
        data class Ignored(val status: Status?) : Result()
        data class Refused(val why: String) : Result()
    }

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = manager?.adapter
    private var proxy: BluetoothA2dp? = null

    /** Solo para las pruebas de pantalla: el estado que se lee en vez de pedírselo a Android. */
    internal var testStatus: ((String) -> Status?)? = null

    /** Android 12 o más: hace falta el permiso "dispositivos cercanos". */
    fun hasPermission(): Boolean = testStatus != null || Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Android 14 o más: estos audífonos tienen que estar autorizados (asociados) para cambiar el códec. */
    val needsAuthorization: Boolean get() = Build.VERSION.SDK_INT >= 34

    fun isAuthorized(address: String): Boolean {
        if (Build.VERSION.SDK_INT < 34 || testStatus != null) return true
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return false
        return runCatching { cdm.myAssociations.any { it.deviceMacAddress?.toString().equals(address, ignoreCase = true) } }.getOrDefault(false)
    }

    /**
     * Pide autorizar estos audífonos (Android 14 o más). [launch] abre la ventana del sistema; [done] dice si quedó.
     */
    @RequiresApi(33)
    fun authorize(address: String, launch: (IntentSender) -> Unit, done: (Boolean, String?) -> Unit) {
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return done(false, "Este teléfono no permite asociar dispositivos")
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address.uppercase(Locale.ROOT)).build())
            .setSingleDevice(true).build()
        try {
            cdm.associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = launch(intentSender)
                override fun onAssociationCreated(associationInfo: android.companion.AssociationInfo) = done(true, null)
                override fun onFailure(error: CharSequence?) = done(false, error?.toString())
            })
        } catch (e: RuntimeException) {
            done(false, e.message ?: e.javaClass.simpleName)
        }
    }

    /** Lee el códec de los audífonos con esa dirección. null si no se puede (sin permiso, desconectados, bloqueado). */
    suspend fun status(address: String): Status? {
        testStatus?.let { return it(address) }
        val a2dp = a2dp() ?: return null
        val device = device(address) ?: return null
        return runCatching { parseStatus(call(a2dp, "getCodecStatus", device)) }.getOrNull()
    }

    /** Por qué no se pudo leer (para el informe y la pantalla). */
    suspend fun statusError(address: String): String? {
        if (!hasPermission()) return "falta el permiso de dispositivos cercanos"
        val a2dp = a2dp() ?: return "Android no dio acceso al Bluetooth"
        val device = device(address) ?: return "la dirección del audífono no es válida"
        return try {
            if (parseStatus(call(a2dp, "getCodecStatus", device)) == null) "el audífono no está conectado por A2DP" else null
        } catch (e: Throwable) {
            describe(e)
        }
    }

    /** Pide el códec [want] (una sola frecuencia y una sola profundidad) y espera hasta 3 s a que quede. */
    suspend fun apply(address: String, want: Config): Result {
        if (!hasPermission()) return Result.Refused("falta el permiso de dispositivos cercanos")
        if (needsAuthorization && !isAuthorized(address)) return Result.Refused("falta autorizar estos audífonos")
        val a2dp = a2dp() ?: return Result.Refused("Android no dio acceso al Bluetooth")
        val device = device(address) ?: return Result.Refused("la dirección del audífono no es válida")
        try {
            call(a2dp, "setCodecConfigPreference", device, build(want))
        } catch (e: Throwable) {
            return Result.Refused(describe(e))
        }
        var last: Status? = null
        repeat(12) {
            delay(250)
            last = runCatching { parseStatus(call(a2dp, "getCodecStatus", device)) }.getOrNull()
            val c = last?.current
            if (c != null && c.type == want.type && c.rates == want.rates && c.bits == want.bits &&
                (want.type != LDAC || c.specific1 == want.specific1)) return Result.Done(last!!)
        }
        return Result.Ignored(last)
    }

    // ---------------------------------------------------------------- por dentro

    @SuppressLint("MissingPermission")
    private suspend fun a2dp(): BluetoothA2dp? {
        proxy?.let { return it }
        if (!hasPermission()) return null
        val ad = adapter ?: return null
        exemptHiddenApis()
        val p = withTimeoutOrNull(3000) {
            suspendCancellableCoroutine { cont ->
                val ok = ad.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { if (cont.isActive) cont.resume(proxy as? BluetoothA2dp) }
                    override fun onServiceDisconnected(profile: Int) { this@BtCodecs.proxy = null }
                }, BluetoothProfile.A2DP)
                if (!ok && cont.isActive) cont.resume(null)
            }
        }
        proxy = p
        return p
    }

    private fun device(address: String): BluetoothDevice? {
        val a = address.uppercase(Locale.ROOT)
        if (!BluetoothAdapter.checkBluetoothAddress(a)) return null
        return runCatching { adapter?.getRemoteDevice(a) }.getOrNull()
    }

    private fun call(target: Any, name: String, vararg args: Any): Any? {
        val m = target.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == args.size }
            ?: throw NoSuchMethodException("BluetoothA2dp.$name")
        try {
            return m.invoke(target, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
    }

    private fun build(c: Config): Any =
        if (Build.VERSION.SDK_INT >= 33) {
            BluetoothCodecConfig.Builder().setCodecType(c.type).setCodecPriority(PRIORITY_HIGHEST).setSampleRate(c.rates)
                .setBitsPerSample(c.bits).setChannelMode(c.channels).setCodecSpecific1(c.specific1).build()
        } else {
            val k = Class.forName("android.bluetooth.BluetoothCodecConfig").constructors.first { it.parameterTypes.size == 9 }
            k.newInstance(c.type, PRIORITY_HIGHEST, c.rates, c.bits, c.channels, c.specific1, 0L, 0L, 0L)
        }

    private fun parseStatus(s: Any?): Status? {
        s ?: return null
        val current = parseConfig(get(s, "getCodecConfig")) ?: return null
        return Status(current, parseList(get(s, "getCodecsSelectableCapabilities")), parseList(get(s, "getCodecsLocalCapabilities")))
    }

    private fun parseList(v: Any?): List<Config> = when (v) {
        is Array<*> -> v.mapNotNull(::parseConfig)
        is Collection<*> -> v.mapNotNull(::parseConfig)
        else -> emptyList()
    }

    private fun parseConfig(c: Any?): Config? {
        c ?: return null
        val type = (get(c, "getCodecType") as? Number)?.toInt() ?: return null
        return Config(
            type = type,
            rates = (get(c, "getSampleRate") as? Number)?.toInt() ?: 0,
            bits = (get(c, "getBitsPerSample") as? Number)?.toInt() ?: 0,
            channels = (get(c, "getChannelMode") as? Number)?.toInt() ?: 0,
            specific1 = (get(c, "getCodecSpecific1") as? Number)?.toLong() ?: 0,
        )
    }

    private fun get(o: Any, name: String): Any? = runCatching { o.javaClass.getMethod(name).invoke(o) }.getOrNull()

    private fun describe(e: Throwable): String = when (e) {
        is SecurityException -> "Android no lo permite (" + (e.message?.take(120) ?: "permiso") + ")"
        is NoSuchMethodException -> "este Android no tiene la función (${e.message})"
        else -> e.javaClass.simpleName + (e.message?.let { ": ${it.take(120)}" } ?: "")
    }

    companion object {
        const val SBC = 0
        const val AAC = 1
        const val APTX = 2
        const val APTX_HD = 3
        const val LDAC = 4
        const val LC3 = 5
        const val OPUS = 6
        const val PRIORITY_HIGHEST = 1_000_000
        const val CHANNEL_STEREO = 0x2

        /** Calidad de LDAC (codecSpecific1), como en Opciones de desarrollador. */
        val LDAC_QUALITY = listOf(1000L to "990 kbps", 1001L to "660 kbps", 1002L to "330 kbps", 1003L to "adaptativo")

        val RATES = listOf(0x1 to 44_100, 0x2 to 48_000, 0x4 to 88_200, 0x8 to 96_000, 0x10 to 176_400, 0x20 to 192_000, 0x100 to 32_000, 0x80 to 24_000, 0x40 to 16_000)
        val BITS = listOf(0x1 to 16, 0x2 to 24, 0x4 to 32)

        fun rateMask(hz: Int) = RATES.firstOrNull { it.second == hz }?.first ?: 0
        fun bitsMask(b: Int) = BITS.firstOrNull { it.second == b }?.first ?: 0

        fun codecName(type: Int) = when (type) {
            SBC -> "SBC"; AAC -> "AAC"; APTX -> "aptX"; APTX_HD -> "aptX HD"; LDAC -> "LDAC"; LC3 -> "LC3"; OPUS -> "Opus"
            else -> "Códec $type"
        }

        fun ldacName(specific1: Long) = LDAC_QUALITY.firstOrNull { it.first == specific1 }?.second

        /** La profundidad para un códec: 24 si la admite; si no, 32; si no, 16. */
        fun bestBits(cap: Config): Int = cap.bitList.let { l -> if (24 in l) 24 else if (32 in l) 32 else l.firstOrNull() ?: 16 }

        private fun khz(hz: Int) = if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.ROOT, "%.1f kHz", hz / 1000.0).replace('.', ',')

        /** Para que la reflexión llegue a las funciones no públicas de Bluetooth en Android 9 en adelante. */
        private var exempted = false
        private fun exemptHiddenApis() {
            if (exempted) return
            exempted = true
            runCatching { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("Landroid/bluetooth/") }
        }
    }
}

/** El perfil de códec de unos audífonos (D-139). */
data class BtProfile(
    val mode: Mode = Mode.SYSTEM,
    /** Tipo de códec elegido (null = el que tenga). */
    val codec: Int? = null,
    /** Fijo: frecuencia y bits (0 = la mejor que admita). */
    val rate: Int = 0,
    val bits: Int = 0,
    /** LDAC: calidad (codecSpecific1); 0 = la que tenga. */
    val ldac: Long = 0,
) {
    enum class Mode(val label: String, val hint: String) {
        SYSTEM("Android", "Nimbeat no toca el códec: queda el que elijan Android y los audífonos."),
        FIXED("Fijo", "Al conectar estos audífonos (y al reproducir), Nimbeat pone el códec, la frecuencia y los bits elegidos."),
        FOLLOW("Según la canción", "En cada canción, Nimbeat pone en el códec la frecuencia del archivo (o la más cercana que admita) y la mayor profundidad. Al cambiar de frecuencia hay un corte breve."),
    }

    fun json(): String = JSONObject().put("mode", mode.name).put("codec", codec ?: -1).put("rate", rate).put("bits", bits).put("ldac", ldac).toString()

    companion object {
        fun of(s: String?): BtProfile = runCatching {
            val o = JSONObject(s!!)
            BtProfile(Mode.valueOf(o.getString("mode")), o.optInt("codec", -1).takeIf { it >= 0 }, o.optInt("rate"), o.optInt("bits"), o.optLong("ldac"))
        }.getOrDefault(BtProfile())
    }
}

/**
 * Qué códec pedir según el perfil (D-139). Sin Android: se prueba en la JVM.
 */
internal object BtPlan {
    /** Las capacidades del códec elegido (o del actual si el elegido no está entre los que admiten los audífonos). */
    fun cap(st: BtCodecs.Status, p: BtProfile): BtCodecs.Config? {
        val type = p.codec?.takeIf { t -> st.selectable.any { it.type == t } } ?: st.current.type
        return st.selectable.firstOrNull { it.type == type } ?: st.current.takeIf { it.type == type }
    }

    /**
     * Las frecuencias entre las que el motor puede elegir. Según la canción: todas las del códec desde 44,1 kHz (el motor
     * toma la del archivo o convierte a la más cercana). Fijo: la elegida; si no hay, la actual si el códec la admite, y
     * si no, la más alta hasta 96 kHz.
     */
    fun rates(st: BtCodecs.Status, p: BtProfile, cap: BtCodecs.Config): List<Int> {
        val all = cap.rateList.filter { it >= 44_100 }
        if (p.mode == BtProfile.Mode.FOLLOW) return all.ifEmpty { listOf(st.current.rate).filter { it > 0 }.ifEmpty { listOf(48_000) } }
        val r = p.rate.takeIf { it in cap.rateList }
            ?: st.current.rate.takeIf { it in cap.rateList }
            ?: all.filter { it <= 96_000 }.maxOrNull() ?: all.firstOrNull() ?: st.current.rate.takeIf { it > 0 } ?: 48_000
        return listOf(r)
    }

    /** La configuración a pedir: el códec de [cap], a [rate], con los bits del perfil (o los mejores) y la calidad LDAC. */
    fun want(st: BtCodecs.Status, p: BtProfile, cap: BtCodecs.Config, rate: Int): BtCodecs.Config {
        val bits = if (p.mode == BtProfile.Mode.FIXED) p.bits.takeIf { it in cap.bitList } ?: BtCodecs.bestBits(cap) else BtCodecs.bestBits(cap)
        val s1 = when {
            cap.type != BtCodecs.LDAC -> st.current.specific1.takeIf { st.current.type == cap.type } ?: 0L
            p.ldac != 0L -> p.ldac
            st.current.type == BtCodecs.LDAC -> st.current.specific1
            else -> 1003L   // LDAC adaptativo, el que usa Android por defecto
        }
        return BtCodecs.Config(cap.type, BtCodecs.rateMask(rate), BtCodecs.bitsMask(bits), BtCodecs.CHANNEL_STEREO, s1)
    }

    fun same(a: BtCodecs.Config, b: BtCodecs.Config) =
        a.type == b.type && a.rates == b.rates && a.bits == b.bits && (a.type != BtCodecs.LDAC || a.specific1 == b.specific1)
}
