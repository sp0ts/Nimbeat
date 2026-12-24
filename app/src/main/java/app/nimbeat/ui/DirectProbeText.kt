package app.nimbeat.ui

import androidx.annotation.StringRes
import app.nimbeat.R

/**
 * Los textos de la prueba de salida directa en el idioma de la interfaz. La prueba (DirectProbeRunner) y el motor los
 * escriben en español, y así van en el informe de Diagnóstico, que no cambia: aquí se traduce solo lo que se ve en su
 * página. Lo que no se reconoce sale tal cual, para no perder ningún dato.
 */
internal object DirectProbeText {
    /** El nombre y la explicación de cada método, por su clave y con el nombre que lleva en los registros. */
    private class Method(val key: String, val name: String, @StringRes val title: Int, @StringRes val help: Int)
    private val methods = listOf(
        Method("mixer", "Normal (sin pedir nada)", R.string.dp_m_mixer, R.string.dp_m_mixer_help),
        Method("d24", "Directo · 24 bit", R.string.dp_m_d24, R.string.dp_m_d24_help),
        Method("d824", "Directo · 24 bit en 32", R.string.dp_m_d824, R.string.dp_m_d824_help),
        Method("d32", "Directo · 32 bit", R.string.dp_m_d32, R.string.dp_m_d32_help),
    )
    fun title(key: String, name: String): String = methods.firstOrNull { it.key == key }?.let { str(it.title) } ?: name
    fun help(key: String, text: String): String = methods.firstOrNull { it.key == key }?.let { str(it.help) } ?: text

    /** «Directo · 24 bit · 96 kHz»: el método y la frecuencia de una prueba. */
    fun label(text: String): String {
        val m = methods.firstOrNull { text.startsWith(it.name + " · ") } ?: return text
        return str(m.title) + text.removePrefix(m.name)
    }

    /** Una frase conocida: cómo se escribe en español y cómo se dice con sus datos en el idioma de la interfaz. */
    private class Phrase(pattern: String, val say: (List<String>) -> String) { val regex = Regex(pattern) }
    private fun List<Phrase>.say(text: String): String? = firstNotNullOfOrNull { p -> p.regex.matchEntire(text)?.let { p.say(it.groupValues.drop(1)) } }

    private val where = Phrase("""salida (-?\d+) a (\d+) Hz(?: · búfer (\d+))?""") { (out, rate, buffer) ->
        str(R.string.dp_where, out, rate) + if (buffer.isEmpty()) "" else str(R.string.dp_buffer, buffer)
    }
    private fun where(text: String) = listOf(where).say(text) ?: text

    private val verdicts = listOf(
        Phrase("""Android no lo aceptó \(código (-?\d+)\)""") { (code) -> str(R.string.dp_v_rejected, str(R.string.dp_v_code, code)) },
        Phrase("""Android no lo aceptó \((.*)\)""") { (why) -> str(R.string.dp_v_rejected, missing(why)) },
        Phrase("""Se abrió pero no arrancó \(código (.*)\)""") { (code) -> str(R.string.dp_v_not_started, code) },
        Phrase("""No se pudo averiguar cuál es el mezclador: confirmar con adb \((.*)\)""") { (at) -> str(R.string.dp_v_unknown, where(at)) },
        Phrase("""Mezclador \((.*)\)""") { (at) -> str(R.string.dp_v_mixer, where(at)) },
        Phrase("""Va al mezclador \((.*)\): no es directo\. ¿Otra app de música abierta\?""") { (at) -> str(R.string.dp_v_to_mixer, where(at)) },
        Phrase("""Otra salida, pero no corre a (\d+) Hz \((.*)\)""") { (rate, at) -> str(R.string.dp_v_rate, rate, where(at)) },
        Phrase("""Android le dio una salida aparte del mezclador \((.*)\)""") { (at) -> str(R.string.dp_v_apart, where(at)) },
        Phrase("""Salida directa: corre a (\d+) Hz, aparte del mezclador \((.*)\)""") { (rate, at) -> str(R.string.dp_v_direct, rate, where(at)) },
    )
    /** El resultado de un método. */
    fun verdict(text: String): String = verdicts.say(text) ?: text

    private val live = listOf(
        Phrase("Abriendo…") { str(R.string.dp_opening) },
        Phrase("""Salida (\S+) a (\S+) Hz · (\d+) s(?: · dispositivo (-?\d+))?(?: · error al escribir (-?\d+))?""") { (out, rate, seconds, device, error) ->
            str(R.string.dp_live, out, rate, seconds) + (if (device.isEmpty()) "" else str(R.string.dp_live_device, device)) +
                if (error.isEmpty()) "" else str(R.string.dp_live_error, error)
        },
    )
    /** Lo que pasa mientras suena. */
    fun live(text: String): String = live.say(text) ?: text

    private val results = listOf(
        Phrase("""(\S+) La prueba "(.*)" no terminó: la app se cerró mientras sonaba\.""") { (time, test) -> "$time " + str(R.string.dp_r_unfinished, label(test)) },
        Phrase("""(\S+) (.*): Android cortó el sonido \(error (-?\d+)\)""") { (time, test, error) -> "$time " + str(R.string.dp_r_cut, label(test), error) },
        Phrase("""(\S+) (.*?) → (.*) · mezclador: búfer grande (\S+) a (\S+) Hz, rápida (\S+) a (\S+) Hz""") { g ->
            "${g[0]} ${label(g[1])} → ${verdict(g[2])} · " + str(R.string.dp_r_mixer, *g.drop(3).toTypedArray())
        },
    )
    /** Una línea del registro de resultados. */
    fun result(text: String): String = results.say(text) ?: text

    private val reasons = listOf(
        Phrase("""Solo Android 9 a 11 \(este equipo: API (.*)\)""") { (api) -> str(R.string.dp_e_android, api) },
        Phrase("""Faltan funciones: (.*)""") { (names) ->
            str(R.string.dp_e_missing, names.replace(Regex("""\((\d+) candidatas\)""")) { str(R.string.dp_e_candidates, it.groupValues[1]) })
        },
        Phrase("""(.*) no está cargada en el proceso""") { (lib) -> str(R.string.dp_e_not_loaded, lib) },
        Phrase("""no se pudo leer (.*)""") { (path) -> str(R.string.dp_e_read, path) },
        Phrase("""no se pudo mapear (.*)""") { (path) -> str(R.string.dp_e_map, path) },
        Phrase("archivo vacío") { str(R.string.dp_e_empty) },
        Phrase("no es ELF") { str(R.string.dp_e_not_elf) },
        Phrase("ELF de otra arquitectura") { str(R.string.dp_e_arch) },
        Phrase("sin segmentos") { str(R.string.dp_e_segments) },
        Phrase("sin segmento cargable") { str(R.string.dp_e_loadable) },
        Phrase("sin tabla de secciones") { str(R.string.dp_e_sections) },
        Phrase("sin tabla de símbolos dinámicos") { str(R.string.dp_e_symbols) },
    )
    /** Por qué no están las funciones del sistema. */
    private fun missing(why: String): String = reasons.say(why) ?: why

    /** Un dato del teléfono: qué es, su valor y, si trae más, el detalle técnico de debajo. */
    class Fact(val label: String, val value: String, val detail: String? = null)

    private val labels = mapOf("Equipo" to R.string.dp_f_phone, "Quad DAC declarado" to R.string.dp_f_quad, "Ajuste Hi-Fi (hifi_mode)" to R.string.dp_f_hifi,
        "Salida ahora" to R.string.dp_f_output, "Funciones del sistema" to R.string.dp_f_functions)
    private val values = mapOf(
        "true" to R.string.dp_yes, "false" to R.string.dp_no, "no se puede leer" to R.string.dp_unreadable,
        "Bluetooth (el Quad DAC no se usa)" to R.string.dp_o_bt, "USB (el Quad DAC no se usa)" to R.string.dp_o_usb,
        "audífonos con cable" to R.string.dp_o_wired, "salida de línea con cable" to R.string.dp_o_line,
        "altavoz (conecta audífonos con cable)" to R.string.dp_o_speaker,
        "encontradas" to R.string.dp_found, "no se pudo cargar el motor" to R.string.dp_no_engine,
    )
    fun fact(text: String): Fact {
        val (first, detail) = text.substringBefore('\n') to text.substringAfter('\n', "").trim()
        val name = first.substringBefore(": ")
        val value = first.substringAfter(": ", "")
        return Fact(labels[name]?.let { str(it) } ?: name, values[value]?.let { str(it) } ?: missing(value), detail.ifEmpty { null })
    }
}
