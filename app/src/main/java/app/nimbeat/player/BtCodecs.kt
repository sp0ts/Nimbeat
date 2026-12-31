package app.nimbeat.player

import app.nimbeat.ui.str
import app.nimbeat.R
import androidx.annotation.StringRes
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.util.Locale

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
    data class Config(
        val type: Int, val rates: Int, val bits: Int, val channels: Int, val specific1: Long,
        val specific2: Long = 0, val specific3: Long = 0, val specific4: Long = 0,
        /** La calidad LDAC que pidió Nimbeat, si Android no dice cuál quedó (D-346); 0 = ninguna. */
        val asked: Long = 0,
        /** Cómo lo llama Android, si no es de los conocidos. */
        val label: String? = null,
    ) {
        val name get() = codecName(type, label)
        val known get() = type in KNOWN
        /** La calidad LDAC que informa Android o, si no la informa, la pedida; 0 si no se sabe. */
        val quality get() = if (type != LDAC) 0L else if (specific1 in LDAC_QUALITIES) specific1 else asked
        /** Los kbps son lo que se pidió, no lo que dice Android. */
        val unconfirmed get() = type == LDAC && specific1 !in LDAC_QUALITIES && asked in LDAC_QUALITIES
        fun asking(q: Long?) = if (type == LDAC && specific1 !in LDAC_QUALITIES && q != null) copy(asked = q) else this
        /** "LDAC 990 kbps", "LDAC 909 kbps (pedido)" o "AAC". */
        val brief get() = name + (ldacName(quality, rate)?.let { " " + if (unconfirmed) str(R.string.bt_asked, it) else it } ?: "")
        /** Lo que Android no dice de los kbps, o null si los dice. */
        val silence: String? get() = when {
            type != LDAC -> str(R.string.bt_no_kbps, name)
            unconfirmed -> str(R.string.bt_unconfirmed)
            quality == 0L -> str(R.string.bt_no_quality)
            else -> null
        }
        /** Los valores tal como los da Android, para Diagnóstico. */
        val raw get() = "tipo $type${label?.let { " «$it»" } ?: ""} · frecuencia 0x${rates.toString(16)} · bits 0x${bits.toString(16)} · canales 0x${channels.toString(16)} · " +
            "codecSpecific1 a 4: $specific1, $specific2, $specific3, $specific4" + if (asked != 0L) " · calidad pedida $asked" else ""
        val rate get() = RATES.firstOrNull { rates and it.first != 0 }?.second ?: 0
        val bitDepth get() = BITS.firstOrNull { bits and it.first != 0 }?.second ?: 0
        val rateList get() = RATES.filter { rates and it.first != 0 }.map { it.second }
        val bitList get() = BITS.filter { bits and it.first != 0 }.map { it.second }
        /** "LDAC 990 kbps · 24 bit / 96 kHz". */
        val text get() = buildString {
            append(brief)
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
    @Volatile private var proxy: BluetoothA2dp? = null
    private class Waiting(val answer: CompletableDeferred<BluetoothA2dp> = CompletableDeferred(), val since: Long = System.nanoTime())
    private var waiting: Waiting? = null   // protegido por [lock]
    private val lock = Any()

    /** Solo para las pruebas de pantalla: el estado que se lee en vez de pedírselo a Android. */
    internal var testStatus: ((String) -> Status?)? = null
    /** La espera entre dos miradas a cómo quedó un pedido. Las pruebas ponen la de su reloj. */
    internal var pause: suspend (Long) -> Unit = { delay(it) }

    /**
     * La clave de salida de unos audífonos: "bt:" y su dirección. Sin "dispositivos cercanos", Android la da vacía o tapada
     * («XX:XX:XX:XX:EE:FF»): va el nombre o la tapada. Recién dado el permiso puede seguir dándola así: se busca entre los emparejados.
     */
    fun key(address: String?, name: String): String {
        val a = address?.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }
        if (a != null && isAddress(a)) return "bt:$a"
        return "bt:" + (paired(a, name) ?: a ?: name)
    }

    @SuppressLint("MissingPermission")
    private fun paired(masked: String?, name: String): String? {
        if (!hasPermission()) return null
        return runCatching {
            adapter?.bondedDevices.orEmpty().filter { d -> if (masked != null) masks(masked, d.address) else d.name == name }.map { it.address }.singleOrNull()
        }.getOrNull()
    }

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
        val cdm = context.getSystemService(CompanionDeviceManager::class.java) ?: return done(false, str(R.string.bt_no_companion))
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
        lastError = null
        val a2dp = a2dp() ?: return null
        val device = device(address) ?: return null
        return try { parseStatus(call(a2dp, "getCodecStatus", device)) } catch (e: Exception) { describe(e); null }
    }

    /** Por qué no se pudo leer (para el informe y la pantalla). */
    suspend fun statusError(address: String): String? {
        if (!hasPermission()) return str(R.string.bt_no_nearby)
        val a2dp = a2dp() ?: return str(R.string.bt_no_access)
        val device = device(address) ?: return str(R.string.bt_bad_address)
        return try {
            if (parseStatus(call(a2dp, "getCodecStatus", device)) == null) str(R.string.bt_not_a2dp) else null
        } catch (e: Throwable) {
            describe(e)
        }
    }

    /** Pide el códec [want] (una sola frecuencia y una sola profundidad) y espera hasta 3 s a que quede. */
    suspend fun apply(address: String, want: Config): Result {
        if (!hasPermission()) return Result.Refused(str(R.string.bt_no_nearby))
        if (needsAuthorization && !isAuthorized(address)) return Result.Refused(str(R.string.bt_not_authorized))
        val a2dp = a2dp() ?: return Result.Refused(str(R.string.bt_no_access))
        val device = device(address) ?: return Result.Refused(str(R.string.bt_bad_address))
        try {
            call(a2dp, "setCodecConfigPreference", device, build(want))
        } catch (e: Throwable) {
            return Result.Refused(describe(e))
        }
        var last: Status? = null
        repeat(12) {
            pause(250)
            last = runCatching { parseStatus(call(a2dp, "getCodecStatus", device)) }.getOrNull()
            val c = last?.current
            if (c != null && BtPlan.accepted(c, want)) return Result.Done(last!!)
        }
        return Result.Ignored(last)
    }

    // ---------------------------------------------------------------- por dentro

    /**
     * La conexión con el servicio de Bluetooth. Se pide una sola vez aunque lean varios a la vez: Android la guarda, vuelve a
     * avisar al mismo [listener] si el Bluetooth se apaga y se enciende, y una segunda quedaría abierta sin que nadie la use.
     * Se espera hasta 3 s desde que se pidió; pasado eso, solo un momento, para que un servicio que no contesta no trabe la música.
     */
    private suspend fun a2dp(): BluetoothA2dp? {
        proxy?.let { return it }
        if (!hasPermission()) return null
        val ad = adapter ?: return null
        exemptHiddenApis()
        val mine: Waiting
        val first: Boolean
        synchronized(lock) {
            proxy?.let { return it }
            first = waiting == null
            mine = waiting ?: Waiting().also { waiting = it }
        }
        if (first && !runCatching { ad.getProfileProxy(context, listener, BluetoothProfile.A2DP) }.getOrDefault(false)) {
            synchronized(lock) { if (waiting === mine) waiting = null }   // no quedó pedida: la próxima vez se intenta de nuevo
            mine.answer.cancel()
            return proxy
        }
        val left = 3000 - (System.nanoTime() - mine.since) / 1_000_000
        withTimeoutOrNull(left.coerceAtLeast(300)) { mine.answer.join() }
        return proxy
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            val a2dp = proxy as? BluetoothA2dp ?: return
            synchronized(lock) { this@BtCodecs.proxy = a2dp; waiting.also { waiting = null } }?.answer?.complete(a2dp)
        }
        override fun onServiceDisconnected(profile: Int) = synchronized(lock) { proxy = null; if (waiting == null) waiting = Waiting() }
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

    internal fun build(c: Config): Any =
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

    internal fun parseConfig(c: Any?): Config? {
        c ?: return null
        val type = (get(c, "getCodecType") as? Number)?.toInt() ?: return null
        return Config(
            type = type,
            rates = (get(c, "getSampleRate") as? Number)?.toInt() ?: 0,
            bits = (get(c, "getBitsPerSample") as? Number)?.toInt() ?: 0,
            channels = (get(c, "getChannelMode") as? Number)?.toInt() ?: 0,
            specific1 = specific(c, 1), specific2 = specific(c, 2), specific3 = specific(c, 3), specific4 = specific(c, 4),
            label = if (type in KNOWN) null else label(c, type),
        )
    }

    private fun specific(c: Any, n: Int) = (get(c, "getCodecSpecific$n") as? Number)?.toLong() ?: 0

    /** El nombre que da Android a un códec que Nimbeat no conoce (los de Samsung, LHDC…), o null si tampoco lo sabe. */
    private fun label(c: Any, type: Int): String? {
        val said = get(c, "getExtendedCodecType")?.let { get(it, "getCodecName") } as? String
            ?: runCatching { c.javaClass.getMethod("getCodecName", Int::class.javaPrimitiveType).invoke(null, type) }.getOrNull() as? String
        return said?.trim()?.takeIf { it.isNotEmpty() && !it.contains("UNKNOWN", true) && !it.contains("INVALID", true) }
    }

    private fun get(o: Any, name: String): Any? = runCatching { o.javaClass.getMethod(name).invoke(o) }.getOrNull()

    /** Lo último que respondió Android al negarse, tal cual, para Diagnóstico. */
    @Volatile var lastError: String? = null; private set

    private fun describe(e: Throwable): String {
        lastError = hide(e.javaClass.simpleName + (e.message?.let { ": ${it.take(200)}" } ?: ""))
        return str(when (e) {
            is SecurityException -> R.string.bt_not_allowed
            is NoSuchMethodException -> R.string.bt_no_function
            else -> R.string.bt_failed
        })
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

        private val KNOWN = SBC..OPUS

        /** Calidad de LDAC (codecSpecific1), como en Opciones de desarrollador: 990, 660, 330 y adaptativa. */
        val LDAC_QUALITIES = 1000L..1003L
        const val LDAC_ADAPTIVE = 1003L

        val RATES = listOf(0x1 to 44_100, 0x2 to 48_000, 0x4 to 88_200, 0x8 to 96_000, 0x10 to 176_400, 0x20 to 192_000, 0x100 to 32_000, 0x80 to 24_000, 0x40 to 16_000)
        val BITS = listOf(0x1 to 16, 0x2 to 24, 0x4 to 32)

        fun rateMask(hz: Int) = RATES.firstOrNull { it.second == hz }?.first ?: 0
        fun bitsMask(b: Int) = BITS.firstOrNull { it.second == b }?.first ?: 0

        /** El nombre de un códec; de uno desconocido, el que da Android ([label]) o de quién es: nunca su número. */
        fun codecName(type: Int, label: String? = null) = when (type) {
            SBC -> "SBC"; AAC -> "AAC"; APTX -> "aptX"; APTX_HD -> "aptX HD"; LDAC -> "LDAC"; LC3 -> "LC3"; OPUS -> "Opus"
            else -> when {
                label != null && label.contains("SSC", ignoreCase = true) -> "Samsung SSC"
                label != null -> label
                Build.MANUFACTURER.equals("samsung", ignoreCase = true) -> str(R.string.bt_codec_samsung)
                else -> str(R.string.bt_codec_other)
            }
        }

        /** Los kbps de cada calidad fija, que dependen de la frecuencia: a 44,1 y 88,2 kHz son algo menos (con 0, los nominales). */
        fun ldacKbps(quality: Long, rate: Int): Int? {
            val i = (quality - LDAC_QUALITIES.first).toInt()
            return (if (rate > 0 && rate % 44_100 == 0) listOf(909, 606, 303) else listOf(990, 660, 330)).getOrNull(i)
        }

        /** "990 kbps", "adaptativo" (varía solo y Android no dice cuánto va), o null si no se sabe. */
        fun ldacName(quality: Long, rate: Int): String? =
            if (quality == LDAC_ADAPTIVE) str(R.string.bt_adaptive) else ldacKbps(quality, rate)?.let { "$it kbps" }

        fun isAddress(a: String) = BluetoothAdapter.checkBluetoothAddress(a.uppercase(Locale.ROOT))

        /** Una dirección como la tapa Android: solo las dos últimas partes. */
        fun mask(address: String) = "XX:XX:XX:XX" + address.takeLast(6)
        fun masks(masked: String, address: String) = mask(address).equals(masked, ignoreCase = true)

        /** [text] con las direcciones tapadas, para Diagnóstico. */
        fun hide(text: String) = Regex("(?:[0-9A-Fa-f]{2}:){4}([0-9A-Fa-f]{2}:[0-9A-Fa-f]{2})").replace(text) { "XX:XX:XX:XX:" + it.groupValues[1] }

        /** La profundidad para un códec: 24 si la admite; si no, 32; si no, 16. */
        fun bestBits(cap: Config): Int = cap.bitList.let { l -> if (24 in l) 24 else if (32 in l) 32 else l.firstOrNull() ?: 16 }

        private fun khz(hz: Int) = if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(app.nimbeat.ui.UiText.locale, "%.1f kHz", hz / 1000.0)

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
    enum class Mode(@StringRes private val labelId: Int, @StringRes private val hintId: Int) {
        SYSTEM(R.string.bt_mode_system, R.string.bt_mode_system_hint),
        FIXED(R.string.bt_mode_fixed, R.string.bt_mode_fixed_hint),
        FOLLOW(R.string.bt_mode_follow, R.string.bt_mode_follow_hint);

        val label: String get() = str(labelId)
        val hint: String get() = str(hintId)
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
    /** Si se puede pedir: los nuevos que Android solo nombra (sin un número propio), no. */
    fun askable(type: Int) = type in 0..999

    /** Las capacidades del códec elegido (o del actual si el elegido no está entre los que admiten los audífonos). */
    fun cap(st: BtCodecs.Status, p: BtProfile): BtCodecs.Config? {
        val type = p.codec?.takeIf { t -> st.selectable.any { it.type == t } } ?: st.current.type
        if (!askable(type)) return null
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
            st.current.type == BtCodecs.LDAC -> st.current.quality.takeIf { it != 0L } ?: st.current.specific1
            else -> 1003L   // LDAC adaptativo, el que usa Android por defecto
        }
        return BtCodecs.Config(cap.type, BtCodecs.rateMask(rate), BtCodecs.bitsMask(bits), BtCodecs.CHANNEL_STEREO, s1)
    }

    private fun alike(a: BtCodecs.Config, b: BtCodecs.Config) = a.type == b.type && a.rates == b.rates && a.bits == b.bits

    /** No hay nada que pedir: [now] ya es [want]. Una calidad que nadie eligió da igual; una elegida que no se ha pedido, no. */
    fun same(now: BtCodecs.Config, want: BtCodecs.Config) =
        alike(now, want) && (want.type != BtCodecs.LDAC || want.specific1 !in BtCodecs.LDAC_QUALITIES || now.quality == want.specific1)

    /** Como [same], pero seguro: si se eligió una calidad y Android no la confirma, no se sabe (D-346). */
    fun sure(now: BtCodecs.Config, want: BtCodecs.Config) =
        same(now, want) && (want.type != BtCodecs.LDAC || want.specific1 !in BtCodecs.LDAC_QUALITIES || !now.unconfirmed)

    /** Quedó lo pedido, según lo que Android informa: muchos teléfonos no dicen la calidad LDAC (D-346). */
    fun accepted(now: BtCodecs.Config, want: BtCodecs.Config) =
        alike(now, want) && (now.type != BtCodecs.LDAC || now.specific1 !in BtCodecs.LDAC_QUALITIES || want.specific1 !in BtCodecs.LDAC_QUALITIES ||
            now.specific1 == want.specific1)
}
