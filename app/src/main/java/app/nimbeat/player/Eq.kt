package app.nimbeat.player

import app.nimbeat.ui.str
import app.nimbeat.R
import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ecualizador, crossfeed y balance (fase 5, D-60 a D-64, D-126): el modelo, la curva de respuesta (la misma matemática
 * que el motor, para dibujarla y calcular la preamplificación automática) y la importación de AutoEQ / Equalizer APO.
 */
object Eq {

    /** Tipos de filtro; el orden es el código que entiende el motor. */
    enum class Type(@StringRes private val labelId: Int, val short: String, val hasGain: Boolean) {
        PEAK(R.string.eqt_peak, "PK", true),
        LOW_SHELF(R.string.eqt_low_shelf, "LS", true),
        HIGH_SHELF(R.string.eqt_high_shelf, "HS", true),
        LOW_PASS(R.string.eqt_low_pass, "LP", false),
        HIGH_PASS(R.string.eqt_high_pass, "HP", false),
        NOTCH(R.string.eqt_notch, "NO", false),
        BAND_PASS(R.string.eqt_band_pass, "BP", false);

        val label: String get() = str(labelId)
    }

    data class Band(val type: Type, val freq: Double, val gain: Double, val q: Double)

    /** Gráfico de 5, 10 o 15 bandas, o paramétrico (bandas libres). */
    enum class Kind(private val labelText: String?, val freqs: List<Double>, val q: Double) {
        G5("5", listOf(60.0, 230.0, 910.0, 3600.0, 14000.0), 0.7),
        G10("10", listOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0), 1.41),
        G15("15", listOf(25.0, 40.0, 63.0, 100.0, 160.0, 250.0, 400.0, 630.0, 1000.0, 1600.0, 2500.0, 4000.0, 6300.0, 10000.0, 16000.0), 2.15),
        PARAMETRIC(null, emptyList(), 1.0);

        val label: String get() = labelText ?: str(R.string.eq_parametric)

        val graphic get() = this != PARAMETRIC
    }

    data class Preset(
        val name: String,
        val kind: Kind,
        val bands: List<Band>,
        /** Preamplificación automática: lo justo para que la curva no supere 0 dB. */
        val autoPreamp: Boolean = true,
        val preamp: Double = 0.0,
        /** De dónde salió (AutoEQ, un archivo); null si la hizo el usuario o viene incluido. */
        val source: String? = null,
    ) {
        val flat get() = bands.all { it.type.hasGain && it.gain == 0.0 } && (autoPreamp || preamp == 0.0)
        val preampDb get() = if (autoPreamp) autoPreamp(bands) else preamp
    }

    fun graphic(kind: Kind, gains: List<Double> = List(kind.freqs.size) { 0.0 }) =
        kind.freqs.zip(gains).map { (f, g) -> Band(Type.PEAK, f, g, kind.q) }

    val FLAT = Preset("Plano", Kind.G10, graphic(Kind.G10))

    /** Presets incluidos (gráfico de 10 bandas). */
    val BUILT_IN: List<Preset> = listOf(
        FLAT,
        Preset("Más graves", Kind.G10, graphic(Kind.G10, listOf(5.0, 4.0, 3.0, 1.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0))),
        Preset("Voces", Kind.G10, graphic(Kind.G10, listOf(-2.0, -1.5, -1.0, 0.0, 1.5, 3.0, 3.0, 2.0, 0.5, 0.0))),
        Preset("Agudos suaves", Kind.G10, graphic(Kind.G10, listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -0.5, -1.5, -3.0, -4.0))),
        Preset("Loudness", Kind.G10, graphic(Kind.G10, listOf(5.0, 4.0, 2.0, 0.0, -1.0, -1.0, 0.0, 1.5, 3.0, 4.0))),
        Preset("Más claridad", Kind.G10, graphic(Kind.G10, listOf(0.0, 0.0, -1.0, -1.5, -1.0, 0.0, 1.5, 3.0, 3.0, 2.0))),
    )

    /** Ajustes de una salida (D-63): lo que suena por ella. */
    data class Settings(
        val eqOn: Boolean = false,
        val preset: Preset = FLAT,
        /** El preset guardado del que partió (para mostrar "modificado"). */
        val base: String = FLAT.name,
        val balance: Double = 0.0,
        /** 0 apagado, 1 suave, 2 medio, 3 fuerte. */
        val crossfeed: Int = 0,
        /** DSD con algo activo: true = se convierte a PCM y se procesa (D-126); false = sigue nativo sin procesar. */
        val dsdProcessed: Boolean = true,
    ) {
        val eqActive get() = eqOn && !preset.flat
        /** Algo cambia la señal. */
        val active get() = eqActive || balance != 0.0 || crossfeed > 0

        /** Lo que recibe el motor: [eqOn, preampDb, balance, crossfeed, bandas, (tipo, Hz, dB, Q)…]. */
        fun engineConfig(): DoubleArray {
            val on = eqActive
            val bands = if (on) preset.bands.take(32) else emptyList()
            val out = DoubleArray(5 + bands.size * 4)
            out[0] = if (on) 1.0 else 0.0
            out[1] = if (on) preset.preampDb else 0.0
            out[2] = balance
            out[3] = crossfeed.toDouble()
            out[4] = bands.size.toDouble()
            bands.forEachIndexed { i, b ->
                out[5 + i * 4] = b.type.ordinal.toDouble()
                out[6 + i * 4] = b.freq
                out[7 + i * 4] = if (b.type.hasGain) b.gain else 0.0
                out[8 + i * 4] = b.q
            }
            return out
        }
    }

    // ---------------------------------------------------------------- respuesta (igual que Dsp.cpp, RBJ)

    private fun coef(b: Band, rate: Double): DoubleArray? {
        if (b.type.hasGain && b.gain == 0.0) return null
        val nyq = rate / 2
        var f = b.freq
        if (f <= 0) return null
        if (f >= nyq * 0.98) {
            if (b.type == Type.PEAK || b.type == Type.NOTCH || b.type == Type.BAND_PASS || b.type == Type.LOW_PASS) return null
            f = nyq * 0.98
        }
        f = max(f, 1.0)
        val q = b.q.coerceIn(0.025, 100.0)
        val a = 10.0.pow(b.gain / 40)
        val w0 = 2 * PI * f / rate
        val cs = cos(w0)
        val alpha = sin(w0) / (2 * q)
        val sA = 2 * sqrt(a) * alpha
        val c = when (b.type) {
            Type.PEAK -> doubleArrayOf(1 + alpha * a, -2 * cs, 1 - alpha * a, 1 + alpha / a, -2 * cs, 1 - alpha / a)
            Type.LOW_SHELF -> doubleArrayOf(a * ((a + 1) - (a - 1) * cs + sA), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - sA),
                (a + 1) + (a - 1) * cs + sA, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - sA)
            Type.HIGH_SHELF -> doubleArrayOf(a * ((a + 1) + (a - 1) * cs + sA), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - sA),
                (a + 1) - (a - 1) * cs + sA, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - sA)
            Type.LOW_PASS -> doubleArrayOf((1 - cs) / 2, 1 - cs, (1 - cs) / 2, 1 + alpha, -2 * cs, 1 - alpha)
            Type.HIGH_PASS -> doubleArrayOf((1 + cs) / 2, -(1 + cs), (1 + cs) / 2, 1 + alpha, -2 * cs, 1 - alpha)
            Type.NOTCH -> doubleArrayOf(1.0, -2 * cs, 1.0, 1 + alpha, -2 * cs, 1 - alpha)
            Type.BAND_PASS -> doubleArrayOf(alpha, 0.0, -alpha, 1 + alpha, -2 * cs, 1 - alpha)
        }
        return c
    }

    /** Respuesta de una banda en dB a [f] Hz. */
    fun bandDb(b: Band, f: Double, rate: Double = 48000.0): Double {
        val c = coef(b, rate) ?: return 0.0
        val w = 2 * PI * f / rate
        // H(e^-jw) = (b0 + b1 e^-jw + b2 e^-2jw) / (a0 + a1 e^-jw + a2 e^-2jw)
        val nr = c[0] + c[1] * cos(w) + c[2] * cos(2 * w)
        val ni = -c[1] * sin(w) - c[2] * sin(2 * w)
        val dr = c[3] + c[4] * cos(w) + c[5] * cos(2 * w)
        val di = -c[4] * sin(w) - c[5] * sin(2 * w)
        val mag = hypot(nr, ni) / hypot(dr, di)
        return 20 * log10(max(mag, 1e-12))
    }

    /** Respuesta de todas las bandas juntas en dB (sin preamplificación). */
    fun curveDb(bands: List<Band>, f: Double, rate: Double = 48000.0) = bands.sumOf { bandDb(it, f, rate) }

    /** Frecuencias para dibujar y para buscar el máximo: 20 Hz a 20 kHz en escala logarítmica. */
    fun logFreqs(n: Int = 240): DoubleArray = DoubleArray(n) { 20.0 * 1000.0.pow(it / (n - 1.0)) }

    /** D-62: preamplificación para que el punto más alto de la curva quede en 0 dB (nunca sube). Redondeada a 0,1 dB. */
    fun autoPreamp(bands: List<Band>): Double {
        val peak = logFreqs().maxOf { curveDb(bands, it) }
        return if (peak <= 0) 0.0 else -kotlin.math.ceil(peak * 10) / 10
    }

    /** Cambia un preset de gráfico a otro número de bandas (o a paramétrico) conservando la forma de la curva. */
    fun convert(p: Preset, to: Kind): Preset {
        if (to == p.kind) return p
        if (to == Kind.PARAMETRIC) return p.copy(kind = to)
        val gains = to.freqs.map { f -> (curveDb(p.bands, f) * 2).let { Math.round(it) / 2.0 }.coerceIn(-15.0, 15.0) }
        return p.copy(kind = to, bands = fit(to, gains))
    }

    /**
     * Ganancias de un gráfico que hacen que la curva pase por [targets] en sus frecuencias: las bandas vecinas se suman,
     * así que se corrige unas vueltas.
     */
    fun fit(kind: Kind, targets: List<Double>, freqs: List<Double> = kind.freqs, q: Double = kind.q, rounds: Int = 8): List<Band> {
        var gains = targets.toMutableList()
        repeat(rounds) {
            val bands = freqs.zip(gains).map { (f, g) -> Band(Type.PEAK, f, g, q) }
            gains = freqs.indices.map { i -> (gains[i] + (targets[i] - curveDb(bands, freqs[i]))).coerceIn(-20.0, 20.0) }.toMutableList()
        }
        return freqs.zip(gains).map { (f, g) -> Band(Type.PEAK, f, Math.round(g * 10) / 10.0, q) }
    }

    // ---------------------------------------------------------------- importar (D-63)

    /**
     * Lee un `ParametricEQ.txt` de AutoEQ o una configuración de Equalizer APO: líneas `Preamp:` y `Filter N: ON PK Fc … Gain … Q …`,
     * o una línea `GraphicEQ: f g; f g; …` (se aproxima con 31 bandas de tercio de octava). null si no hay nada que entender.
     */
    fun parse(text: String, name: String, source: String?): Preset? {
        var preamp: Double? = null
        val bands = mutableListOf<Band>()
        var graphic: List<Pair<Double, Double>>? = null
        val num = Regex("""[-+]?\d+(?:[.,]\d+)?""")
        fun after(line: String, key: String): Double? {
            val i = line.indexOf(key, ignoreCase = true)
            if (i < 0) return null
            return num.find(line, i + key.length)?.value?.replace(',', '.')?.toDoubleOrNull()
        }
        for (raw in text.lines()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("Preamp:", ignoreCase = true) -> preamp = (preamp ?: 0.0) + (after(line, "Preamp:") ?: 0.0)
                line.startsWith("GraphicEQ:", ignoreCase = true) -> graphic = line.substringAfter(':').split(';').mapNotNull { p ->
                    val v = num.findAll(p).map { it.value.replace(',', '.').toDouble() }.toList()
                    if (v.size >= 2) v[0] to v[1] else null
                }
                line.startsWith("Filter", ignoreCase = true) -> {
                    val words = line.substringAfter(':').trim().split(Regex("\\s+"))
                    if (words.firstOrNull()?.equals("ON", ignoreCase = true) != true) continue
                    val code = words.getOrNull(1)?.uppercase() ?: continue
                    val type = when (code) {
                        "PK", "PEQ", "MODAL" -> Type.PEAK
                        "LS", "LSC", "LSQ", "LS 6DB", "LS 12DB" -> Type.LOW_SHELF
                        "HS", "HSC", "HSQ", "HS 6DB", "HS 12DB" -> Type.HIGH_SHELF
                        "LP", "LPQ" -> Type.LOW_PASS
                        "HP", "HPQ" -> Type.HIGH_PASS
                        "NO" -> Type.NOTCH
                        "BP" -> Type.BAND_PASS
                        else -> null
                    } ?: continue
                    val fc = after(line, "Fc") ?: continue
                    val gain = after(line, "Gain") ?: 0.0
                    val q = after(line, " Q") ?: if (type == Type.LOW_SHELF || type == Type.HIGH_SHELF) 0.707 else if (type.hasGain) 1.0 else 0.707
                    bands += Band(type, fc, gain, q)
                }
            }
        }
        val g = graphic
        if (bands.isEmpty() && g != null && g.size >= 2) {
            val thirds = listOf(20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0, 200.0, 250.0, 315.0, 400.0, 500.0, 630.0, 800.0,
                1000.0, 1250.0, 1600.0, 2000.0, 2500.0, 3150.0, 4000.0, 5000.0, 6300.0, 8000.0, 10000.0, 12500.0, 16000.0, 20000.0)
            val pts = g.sortedBy { it.first }
            fun at(f: Double): Double {
                if (f <= pts.first().first) return pts.first().second
                if (f >= pts.last().first) return pts.last().second
                val k = pts.indexOfLast { it.first <= f }
                val (f0, g0) = pts[k]; val (f1, g1) = pts[k + 1]
                val t = (ln(f) - ln(f0)) / (ln(f1) - ln(f0))
                return g0 + (g1 - g0) * t
            }
            bands += fit(Kind.PARAMETRIC, thirds.map(::at), thirds, 4.32)
        }
        if (bands.isEmpty()) return null
        val manual = preamp
        return Preset(name, Kind.PARAMETRIC, bands.take(32), autoPreamp = manual == null, preamp = manual ?: 0.0, source = source)
    }

    // ---------------------------------------------------------------- guardar

    fun toJson(p: Preset): JSONObject = JSONObject().apply {
        put("name", p.name); put("kind", p.kind.name); put("auto", p.autoPreamp); put("preamp", p.preamp)
        p.source?.let { put("source", it) }
        put("bands", JSONArray().apply {
            p.bands.forEach { b -> put(JSONArray().put(b.type.name).put(b.freq).put(b.gain).put(b.q)) }
        })
    }

    fun presetOf(o: JSONObject): Preset? = runCatching {
        val arr = o.getJSONArray("bands")
        Preset(
            o.getString("name"), Kind.valueOf(o.getString("kind")),
            (0 until arr.length()).map { i -> arr.getJSONArray(i).let { Band(Type.valueOf(it.getString(0)), it.getDouble(1), it.getDouble(2), it.getDouble(3)) } },
            o.optBoolean("auto", true), o.optDouble("preamp", 0.0), o.optString("source").ifEmpty { null },
        )
    }.getOrNull()

    fun toJson(s: Settings): JSONObject = JSONObject().apply {
        put("eqOn", s.eqOn); put("preset", toJson(s.preset)); put("base", s.base)
        put("balance", s.balance); put("crossfeed", s.crossfeed); put("dsdProcessed", s.dsdProcessed)
    }

    fun settingsOf(o: JSONObject): Settings = Settings(
        o.optBoolean("eqOn"), o.optJSONObject("preset")?.let(::presetOf) ?: FLAT, o.optString("base", FLAT.name),
        o.optDouble("balance", 0.0).coerceIn(-1.0, 1.0), o.optInt("crossfeed", 0).coerceIn(0, 3), o.optBoolean("dsdProcessed", true),
    )

    /** "+3,5 dB" */
    fun db(v: Double): String = (if (v > 0) "+" else if (v < 0) "−" else "") + String.format(java.util.Locale.US, "%.1f", abs(v)).replace('.', ',') + " dB"

    fun hz(f: Double): String = when {
        f >= 10000 -> "${Math.round(f / 1000)} kHz"
        f >= 1000 -> String.format(java.util.Locale.US, "%.1f", f / 1000).replace('.', ',').removeSuffix(",0") + " kHz"
        else -> "${Math.round(f)} Hz"
    }

    val CROSSFEED: List<String> get() = listOf(str(R.string.rg_off), str(R.string.cf_soft), str(R.string.cf_medium), str(R.string.cf_strong))

    /**
     * El nombre de un preset para mostrar. Los incluidos se guardan y se comparan por su nombre en español (así quedan
     * los ajustes guardados); aquí se traducen al idioma de la interfaz. Los del usuario se muestran tal cual.
     */
    fun label(name: String): String = when (name) {
        "Plano" -> str(R.string.eqp_flat)
        "Más graves" -> str(R.string.eqp_bass)
        "Voces" -> str(R.string.eqp_vocals)
        "Agudos suaves" -> str(R.string.eqp_soft_treble)
        "Más claridad" -> str(R.string.eqp_clarity)
        else -> name
    }
}
