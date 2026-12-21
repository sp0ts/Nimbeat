package app.nimbeat.player

import app.nimbeat.engine.DIRECT_RATES
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * D-138: el criterio de la prueba de salida directa. Se compara con las salidas del mezclador de música (búfer grande y
 * rápida), no con una pista sin banderas: en el G7 esa también puede recibir la salida directa (dev33 marcaba amarillo).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es")
class DirectProbeRunnerTest {
    private val runner = DirectProbeRunner(RuntimeEnvironment.getApplication())
    private val d24 = runner.attempts.first { it.key == "d24" }
    private val normal = runner.attempts.first { it.key == "mixer" }
    // Lo que vio el G7: mezcladores a 48 kHz (salidas 13 y 21), la directa 581 a 96 kHz.
    private val g7 = DirectProbeRunner.Mixers(out(21, 48_000), out(13, 48_000))

    private fun out(o: Int, rate: Int) = JSONObject().put("output", o).put("outputRate", rate)
    private fun opened(o: Int, rate: Int) = JSONObject().put("ok", true).put("out", out(o, rate).put("outputFrames", 7680))

    @Test fun directOutputAtTheRequestedRateIsGood() {
        val v = runner.judge(d24, 96_000, opened(581, 96_000), 0, g7)
        assertEquals(DirectProbeRunner.Tone.GOOD, v.tone)
    }

    @Test fun directOutputAt48kIsStillGoodWhenItIsNotAMixer() {
        // A 48 kHz la frecuencia no distingue nada: lo que manda es que no sea una salida del mezclador.
        assertEquals(DirectProbeRunner.Tone.GOOD, runner.judge(d24, 48_000, opened(581, 48_000), 0, g7).tone)
    }

    @Test fun goingToAMixerIsBad() {
        assertEquals(DirectProbeRunner.Tone.BAD, runner.judge(d24, 96_000, opened(21, 48_000), 0, g7).tone)
        assertEquals(DirectProbeRunner.Tone.BAD, runner.judge(d24, 96_000, opened(13, 48_000), 0, g7).tone)
    }

    @Test fun anotherOutputAtAnotherRateIsAWarning() {
        assertEquals(DirectProbeRunner.Tone.WARN, runner.judge(d24, 96_000, opened(581, 48_000), 0, g7).tone)
    }

    @Test fun unknownMixersCannotDecide() {
        val none = DirectProbeRunner.Mixers(null, null)
        assertEquals(DirectProbeRunner.Tone.WARN, runner.judge(d24, 96_000, opened(581, 96_000), 0, none).tone)
    }

    @Test fun theNormalAttemptIsOnlyInformative() {
        assertEquals(DirectProbeRunner.Tone.NEUTRAL, runner.judge(normal, 96_000, opened(21, 48_000), 0, g7).tone)
        // En el G7, una pista sin banderas puede recibir una salida aparte: se informa, sin juzgar.
        assertEquals(DirectProbeRunner.Tone.NEUTRAL, runner.judge(normal, 96_000, opened(581, 96_000), 0, g7).tone)
    }

    @Test fun rejectedOrNotStartedIsBad() {
        assertEquals(DirectProbeRunner.Tone.BAD, runner.judge(d24, 96_000, JSONObject().put("ok", false).put("status", -22), null, g7).tone)
        assertEquals(DirectProbeRunner.Tone.BAD, runner.judge(d24, 96_000, opened(581, 96_000), -1, g7).tone)
    }

    @Test fun directRatesMatchTheG7Policy() {
        assertEquals(listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000), DIRECT_RATES.toList())
    }
}
