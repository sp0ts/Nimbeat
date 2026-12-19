package app.nimbeat.player

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Fase 5 (D-126): la curva, la preamplificación automática, presets y la importación de AutoEQ / Equalizer APO. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es")
class EqTest {
    @Test fun peakResponseMatchesItsGain() {
        val b = Eq.Band(Eq.Type.PEAK, 1000.0, 6.0, 1.41)
        assertEquals(6.0, Eq.bandDb(b, 1000.0), 0.001)
        assertTrue(abs(Eq.bandDb(b, 50.0)) < 0.1)
        assertEquals(-12.0, Eq.bandDb(Eq.Band(Eq.Type.LOW_SHELF, 100.0, -12.0, 0.707), 20.0), 0.3)
        // Por encima de Nyquist un pico no hace nada (y no rompe).
        assertEquals(0.0, Eq.bandDb(Eq.Band(Eq.Type.PEAK, 30000.0, 6.0, 1.0), 1000.0), 0.0)
    }

    @Test fun autoPreampKeepsTheCurveUnderZero() {
        val bands = Eq.graphic(Eq.Kind.G10, listOf(6.0, 4.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -3.0))
        val pre = Eq.autoPreamp(bands)
        val peak = Eq.logFreqs().maxOf { Eq.curveDb(bands, it) }
        assertTrue(pre < 0 && peak + pre <= 0.0001 && peak + pre > -0.11)
        assertEquals(0.0, Eq.autoPreamp(Eq.graphic(Eq.Kind.G10, List(10) { -2.0 })), 0.0)   // solo baja: no hace falta
    }

    @Test fun flatIsNotActiveAndSendsNothing() {
        val s = Eq.Settings(eqOn = true)
        assertFalse(s.active)
        assertEquals(0.0, s.engineConfig()[0], 0.0)
        val on = s.copy(preset = Eq.BUILT_IN[1])
        assertTrue(on.active)
        val c = on.engineConfig()
        assertEquals(1.0, c[0], 0.0)
        assertEquals(on.preset.preampDb, c[1], 0.0)
        assertEquals(10.0, c[4], 0.0)
        assertEquals(31.0, c[6], 0.0)   // primera banda: 31 Hz
        assertTrue(Eq.Settings(crossfeed = 2).active)
        assertTrue(Eq.Settings(balance = -0.2).active)
    }

    @Test fun convertKeepsTheShape() {
        val p = Eq.BUILT_IN.first { it.name == "Más graves" }
        val g15 = Eq.convert(p, Eq.Kind.G15)
        assertEquals(15, g15.bands.size)
        for (f in listOf(40.0, 100.0, 1000.0, 10000.0)) assertEquals(Eq.curveDb(p.bands, f), Eq.curveDb(g15.bands, f), 0.6)
        assertEquals(Eq.Kind.PARAMETRIC, Eq.convert(p, Eq.Kind.PARAMETRIC).kind)
    }

    @Test fun parsesAutoEqParametric() {
        val text = """
            Preamp: -6.0 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 180 Hz Gain -3.3 dB Q 0.57
            Filter 3: ON HSC Fc 10000 Hz Gain -1.1 dB Q 0.70
            Filter 4: OFF PK Fc 900 Hz Gain 9 dB Q 1
            Filter 5: ON HP Fc 20 Hz
        """.trimIndent()
        val p = Eq.parse(text, "1Custom SA02", "AutoEQ")!!
        assertEquals(4, p.bands.size)
        assertEquals(Eq.Band(Eq.Type.LOW_SHELF, 105.0, 5.5, 0.70), p.bands[0])
        assertEquals(Eq.Type.HIGH_PASS, p.bands[3].type)
        assertFalse(p.autoPreamp)
        assertEquals(-6.0, p.preamp, 0.0)
        assertEquals(Eq.Kind.PARAMETRIC, p.kind)
        assertNull(Eq.parse("nada útil", "x", null))
    }

    @Test fun parsesGraphicEq() {
        val text = "GraphicEQ: 20 6; 100 6; 200 0; 1000 0; 5000 -4; 20000 -4"
        val p = Eq.parse(text, "APO", null)!!
        assertTrue(p.bands.size in 20..32)
        assertEquals(6.0, Eq.curveDb(p.bands, 50.0), 1.0)
        assertEquals(0.0, Eq.curveDb(p.bands, 500.0), 1.0)
        assertEquals(-4.0, Eq.curveDb(p.bands, 10000.0), 1.0)
        assertTrue(p.autoPreamp)
    }

    @Test fun settingsSurviveSaving() {
        val s = Eq.Settings(true, Eq.BUILT_IN[2].copy(autoPreamp = false, preamp = -3.5, source = "AutoEQ · x"), "Voces", 0.25, 3, false)
        assertEquals(s, Eq.settingsOf(JSONObject(Eq.toJson(s).toString())))
    }

    @Test fun autoEqIndex() {
        val idx = AutoEq.parseIndex("""
            # Index
            - [1MORE Aero (ANC Off)](./HypetheSonics/GRAS%20RA0045%20in-ear/1MORE%20Aero%20(ANC%20Off)) by HypetheSonics on GRAS RA0045
            - [FiiO FH1](./crinacle/711%20in-ear/FiiO%20FH1) by crinacle on 711
        """.trimIndent())
        assertEquals(2, idx.size)
        assertEquals("1MORE Aero (ANC Off)", idx[0].name)
        assertEquals("HypetheSonics/GRAS%20RA0045%20in-ear/1MORE%20Aero%20(ANC%20Off)", idx[0].path)
        assertEquals("crinacle on 711", idx[1].source)
        assertNotNull(idx.firstOrNull { "fh1" in it.key })
    }
}
