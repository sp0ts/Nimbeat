package app.nimbeat.ui

import app.nimbeat.player.DirectProbeRunner
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Los textos de la prueba de salida directa: el motor y [DirectProbeRunner] los escriben en español y la página los muestra
 * en el idioma de la interfaz. En español salen iguales, letra por letra; en inglés no queda ninguno en español ni se
 * pierde un número. Los resultados salen del propio juicio de la prueba, así que si cambia una frase, esto falla.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DirectProbeTextTest {
    private val runner = DirectProbeRunner(RuntimeEnvironment.getApplication())
    private val direct = runner.attempts.first { it.key == "d24" }
    private val normal = runner.attempts.first { it.key == "mixer" }

    private fun out(o: Int, rate: Int, frames: Int = 0) = JSONObject().put("output", o).put("outputRate", rate).put("outputFrames", frames)
    private fun opened(o: Int, rate: Int, frames: Int = 0) = JSONObject().put("ok", true).put("out", out(o, rate, frames))
    private fun refused(error: String = "", status: Int = 0) = JSONObject().put("ok", false).put("error", error).put("status", status)
    private val mixers = DirectProbeRunner.Mixers(out(21, 48_000), out(13, 48_000))
    private val unknown = DirectProbeRunner.Mixers(null, null)

    /** Todos los resultados que puede dar la prueba. */
    private val verdicts = listOf(
        runner.judge(direct, 96_000, refused(status = -22), null, mixers),
        runner.judge(direct, 96_000, opened(581, 96_000), -1, mixers),
        runner.judge(direct, 96_000, opened(581, 96_000), 0, unknown),
        runner.judge(normal, 96_000, opened(21, 48_000), 0, mixers),
        runner.judge(direct, 96_000, opened(13, 48_000, 960), 0, mixers),
        runner.judge(direct, 96_000, opened(581, 48_000), 0, mixers),
        runner.judge(normal, 96_000, opened(581, 96_000), 0, mixers),
        runner.judge(direct, 96_000, opened(581, 96_000, 7680), 0, mixers),
    ).map { it.text } + reasons().map { runner.judge(direct, 96_000, refused(error = it), null, mixers).text }

    private fun reasons() = listOf("Solo Android 9 a 11 (este equipo: API 35)", "Faltan funciones: set (3 candidatas), start (0 candidatas)",
        "libaudioclient.so no está cargada en el proceso", "no se pudo leer /system/lib64/libaudioclient.so", "no se pudo mapear /system/lib64/libaudioclient.so",
        "archivo vacío", "no es ELF", "ELF de otra arquitectura", "sin segmentos", "sin segmento cargable", "sin tabla de secciones", "sin tabla de símbolos dinámicos")

    private val label = "${direct.title} · 44.1 kHz"
    private val live = listOf("Abriendo…", "Salida 581 a 96000 Hz · 12 s", "Salida null a null Hz · 1 s · dispositivo 7 · error al escribir -32")
    private val results = verdicts.map { "10:42:07 $label → $it · ${mixers.text}" } + listOf("10:42:07 $label → ${verdicts[2]} · ${unknown.text}",
        "10:42:07 $label: Android cortó el sonido (error -32)", "10:42:07 La prueba \"$label\" no terminó: la app se cerró mientras sonaba.")
    private val facts = (ProbeStage.PHONE.toList() + listOf("Quad DAC declarado: false", "Quad DAC declarado: no se puede leer", "Ajuste Hi-Fi (hifi_mode): no se puede leer",
        "Salida ahora: Bluetooth (el Quad DAC no se usa)", "Salida ahora: USB (el Quad DAC no se usa)", "Salida ahora: salida de línea con cable",
        "Salida ahora: altavoz (conecta audífonos con cable)", "Funciones del sistema: no se pudo cargar el motor")) + reasons().map { "Funciones del sistema: $it" }

    private fun all(): List<Pair<String, String>> = verdicts.map { it to DirectProbeText.verdict(it) } + live.map { it to DirectProbeText.live(it) } +
        results.map { it to DirectProbeText.result(it) } + runner.attempts.flatMap { listOf(it.title to DirectProbeText.title(it.key, it.title), it.help to DirectProbeText.help(it.key, it.help)) } +
        (label to DirectProbeText.label(label))
    private fun shown(fact: String) = DirectProbeText.fact(fact).let { it.label + ": " + it.value + (it.detail?.let { d -> "\n  $d" } ?: "") }
    private fun numbers(s: String) = Regex("""-?\d+(\.\d+)?""").findAll(s).map { it.value }.toList().sorted()

    @Config(qualifiers = "es")
    @Test fun inSpanishNothingChanges() {
        for ((text, said) in all()) assertEquals(text, said)
        // De los datos del teléfono solo cambia la mayúscula y el sí o no.
        for (f in facts) assertEquals(f.replace(": true", ": Sí").replace(": false", ": No").lowercase(), shown(f).lowercase())
    }

    @Config(qualifiers = "en")
    @Test fun inEnglishNothingStaysInSpanish() {
        val spanish = Regex("""[áéíóúñ¿¡]|\b(el|la|los|las|no se|con|sin|salida|código|búfer|mezclador|equipo|ajuste|funciones|faltan|candidatas|directo|prueba|cortó|error al|archivo|otra)\b""", RegexOption.IGNORE_CASE)
        val lines = all() + facts.map { it to shown(it) }
        for ((text, said) in lines) {
            assertFalse("sin traducir: $said", spanish.containsMatchIn(said))
            assertEquals("los números de «$text»", numbers(text), numbers(said))
        }
        assertEquals("Direct output: runs at 96000 Hz, separate from the mixer (output 581 at 96000 Hz · buffer 7680)", DirectProbeText.verdict(verdicts[7]))
        assertEquals("Direct · 24-bit · 44.1 kHz", DirectProbeText.label(label))
    }

    @Config(qualifiers = "en")
    @Test fun whatIsNotKnownIsShownAsIs() {
        assertEquals("Algo nuevo", DirectProbeText.verdict("Algo nuevo"))
        assertEquals("Android didn't accept it (algo nuevo)", DirectProbeText.verdict("Android no lo aceptó (algo nuevo)"))
        assertEquals("Dato nuevo", DirectProbeText.fact("Dato nuevo: 7").label)
        assertTrue(DirectProbeText.result("x").contains("x"))
    }

    /** El informe que se copia o se comparte sigue siendo el de la prueba, sin traducir y con todo. */
    @Config(qualifiers = "en")
    @Test fun theReportKeepsItsData() {
        val stage = ProbeStage(RuntimeEnvironment.getApplication(), "Directo · 32 bit · 192 kHz")
        stage.phone()
        val report = stage.probe.report()
        assertTrue(ProbeStage.PHONE.all { it in report })
        assertTrue("La prueba \"Directo · 32 bit · 192 kHz\" no terminó: la app se cerró mientras sonaba." in report)
    }
}
