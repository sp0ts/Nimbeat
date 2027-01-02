package app.nimbeat.remote

import app.nimbeat.R
import app.nimbeat.ui.str

/**
 * Qué se le manda a un equipo de la red (D-124): el archivo original si lo acepta, o una conversión a PCM hecha por el
 * motor de Nimbeat (WAV, o L16 si el equipo solo acepta eso). Convertir un archivo sin pérdida a la misma frecuencia y
 * resolución no cambia ni una muestra: solo cambia el envase.
 */
object Formats {
    /** Lo que se sabe del archivo: la extensión y lo que informa el motor al abrirlo. */
    data class Source(
        val ext: String, val codec: String, val dsd: Boolean, val sampleRate: Int, val bits: Int, val seconds: Double,
        val lossless: Boolean = true,
    )

    /** Lo que acepta el equipo. [mimes] en minúsculas, sin parámetros; [l16Rates] vacío = cualquiera. */
    data class Caps(
        val mimes: Set<String>, val maxRate: Int, val maxBits: Int = 24,
        val l16Rates: Set<Int> = emptySet(),
    )

    enum class Container(val mime: String, val ext: String) {
        WAV24("audio/wav", "wav"), WAV16("audio/wav", "wav"), L16("audio/L16", "pcm");
        val bits: Int get() = if (this == WAV24) 24 else 16
    }

    sealed class Plan {
        /** El archivo tal cual. */
        data class Original(val mime: String) : Plan()
        /** Convertido por Nimbeat a [container], a la mejor de [rates] (el motor elige igual que con un DAC). */
        data class Convert(val container: Container, val rates: IntArray, val reason: String) : Plan() {
            fun mime(rate: Int, channels: Int = 2): String =
                if (container == Container.L16) "audio/L16;rate=$rate;channels=$channels" else container.mime
        }
    }

    /** Lo que acepta el receptor estándar de Chromecast (D-23): hasta 24 bit / 96 kHz, sin DSD ni ALAC. */
    val CAST = Caps(setOf("audio/flac", "audio/mpeg", "audio/mp4", "audio/ogg", "audio/wav"), maxRate = 96_000)

    private val CAST_RATES = intArrayOf(44_100, 48_000, 88_200, 96_000)
    private val ALL_RATES = intArrayOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)

    /** Nombres alternativos que usan los equipos DLNA para el mismo formato. */
    private val ALIASES = mapOf(
        "audio/x-flac" to "audio/flac",
        "audio/mp3" to "audio/mpeg", "audio/x-mp3" to "audio/mpeg", "audio/mpeg3" to "audio/mpeg",
        "audio/x-m4a" to "audio/mp4", "audio/m4a" to "audio/mp4", "audio/aac" to "audio/mp4", "audio/x-aac" to "audio/mp4",
        "audio/vnd.dlna.adts" to "audio/aac-adts",
        "audio/x-ogg" to "audio/ogg", "application/ogg" to "audio/ogg", "audio/opus" to "audio/ogg", "audio/vorbis" to "audio/ogg",
        "audio/x-wav" to "audio/wav", "audio/wave" to "audio/wav", "audio/vnd.wave" to "audio/wav",
        "audio/x-aiff" to "audio/aiff", "audio/aif" to "audio/aiff",
        "audio/x-alac" to "audio/alac", "audio/x-ape" to "audio/ape", "audio/x-monkeys-audio" to "audio/ape",
        "audio/x-wavpack" to "audio/wavpack", "audio/x-wv" to "audio/wavpack",
        "audio/x-dsf" to "audio/dsf", "audio/x-dff" to "audio/dff", "audio/x-dsd" to "audio/dsd", "audio/dsd" to "audio/dsd",
        "audio/l16" to "audio/l16",
    )

    fun normalize(mime: String): String {
        val m = mime.substringBefore(';').trim().lowercase()
        return ALIASES[m] ?: m
    }

    /** Lo que el equipo tendría que aceptar para recibir el archivo tal cual (con qué MIME se le anuncia). */
    internal fun originalMimes(s: Source): List<Pair<String, String>> {
        val ext = s.ext.lowercase()
        return when {
            s.dsd && ext == "dsf" -> listOf("audio/dsf" to "audio/x-dsf", "audio/dsd" to "audio/x-dsd")
            s.dsd -> listOf("audio/dff" to "audio/x-dff", "audio/dsd" to "audio/x-dsd")
            s.codec == "FLAC" -> listOf("audio/flac" to "audio/flac")
            s.codec == "MP3" -> listOf("audio/mpeg" to "audio/mpeg")
            s.codec == "AAC" && ext in setOf("m4a", "mp4", "m4b") -> listOf("audio/mp4" to "audio/mp4")
            s.codec == "AAC" -> listOf("audio/aac-adts" to "audio/vnd.dlna.adts", "audio/mp4" to "audio/aac")
            s.codec == "ALAC" -> listOf("audio/alac" to "audio/x-alac")
            s.codec == "Opus" || s.codec == "Vorbis" -> listOf("audio/ogg" to "audio/ogg")
            s.codec == "APE" -> listOf("audio/ape" to "audio/x-ape")
            s.codec == "WavPack" -> listOf("audio/wavpack" to "audio/x-wavpack")
            s.codec == "PCM" && ext == "wav" -> listOf("audio/wav" to "audio/wav")
            s.codec == "PCM" && (ext == "aif" || ext == "aiff" || ext == "aifc") -> listOf("audio/aiff" to "audio/aiff")
            else -> emptyList()
        }
    }

    /**
     * El plan para [s] en un equipo con [caps]. Con [forceConvert] (el motivo: el ajuste del equipo para los que fallan
     * con algún formato, o el ecualizador activo) siempre se convierte.
     */
    fun plan(s: Source, caps: Caps, forceConvert: String? = null): Plan {
        val accepted = caps.mimes.map(::normalize).toSet()
        val tooHigh = !s.dsd && (s.sampleRate > caps.maxRate || s.bits > caps.maxBits)
        val original = originalMimes(s).firstOrNull { it.first in accepted }
        if (forceConvert == null && original != null && !tooHigh) return Plan.Original(original.second)
        val reason = when {
            forceConvert != null -> forceConvert
            s.dsd && original == null -> str(R.string.rm_no_dsd)
            tooHigh -> str(R.string.rm_up_to, caps.maxBits, khz(caps.maxRate))
            else -> str(R.string.rm_no_codec, s.codec)
        }
        val rates = (if (caps === CAST) CAST_RATES else ALL_RATES).filter { it <= caps.maxRate }.toIntArray()
        return when {
            "audio/wav" in accepted || accepted.isEmpty() ->
                Plan.Convert(if (caps.maxBits >= 24) Container.WAV24 else Container.WAV16, rates, reason)
            "audio/l16" in accepted -> {
                val r = if (caps.l16Rates.isEmpty()) rates else caps.l16Rates.sorted().toIntArray()
                Plan.Convert(Container.L16, r, reason)
            }
            else -> Plan.Convert(Container.WAV24, rates, reason)   // sin otra opción: WAV, el formato que casi todos aceptan
        }
    }

    /** Lo que acepta un equipo DLNA según su lista de protocolos ("http-get:*:audio/flac:*,..."). */
    fun capsFromProtocolInfo(sink: String): Caps {
        val mimes = mutableSetOf<String>()
        val l16 = mutableSetOf<Int>()
        for (entry in sink.split(',')) {
            val parts = entry.trim().split(':')
            if (parts.size < 3 || !parts[0].equals("http-get", true)) continue
            val raw = parts[2].trim()
            val m = normalize(raw)
            if (!m.startsWith("audio/") && m != "application/ogg") continue
            mimes += m
            if (m == "audio/l16") Regex("rate=(\\d+)", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull()?.let { l16 += it }
        }
        return Caps(mimes, maxRate = 384_000, l16Rates = l16)
    }

    fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(app.nimbeat.ui.UiText.locale, hz / 1000.0)
}
