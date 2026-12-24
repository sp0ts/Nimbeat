package app.nimbeat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import app.nimbeat.library.SourceColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F1: los tokens de color y la escala tipográfica son exactamente los del prototipo (05-fidelidad §6 y §7). */
class FidelityTokensTest {
    private fun Color.hex() = "%08X".format(toArgb())

    @Test fun lightSchemeMatchesPrototype() {
        val s = Schemes.Light
        assertEquals("FFF7F4F3", s.bg.hex())
        assertEquals("FF1B1418", s.ink.hex())
        assertEquals("FF5E5459", s.muted.hex())
        assertEquals("FFFBF8F8", s.sheet.hex())
        assertEquals("FFE3F1E8", s.okBg.hex())
        assertEquals("FFF6E9DA", s.warnBg.hex())
        assertEquals("FFF8E1DE", s.badBg.hex())
        assertEquals("FFFFFF", s.glass.hex().substring(2))
        assertEquals(0.66f, s.glass.alpha, 0.002f)
        assertEquals("FFFFFF", s.glassLine.hex().substring(2))
        assertEquals(0.80f, s.glassLine.alpha, 0.002f)
        assertEquals("1B1418", s.chip.hex().substring(2))
        assertEquals(0.06f, s.chip.alpha, 0.002f)
        assertEquals(0.08f, s.skeleton.alpha, 0.002f)
        assertEquals("1B1418", s.ink.hex().substring(2))
        assertEquals("FFFFFFFF", s.onInk.hex())
    }

    @Test fun darkSchemeMatchesPrototype() {
        val s = Schemes.Dark
        assertEquals("FF140E12", s.bg.hex())
        assertEquals("FFF5EEF2", s.ink.hex())
        assertEquals("FFC9B8C2", s.muted.hex())
        assertEquals("FF211820", s.sheet.hex())
        assertEquals("6FD39B", s.okBg.hex().substring(2))
        assertEquals(0.14f, s.okBg.alpha, 0.002f)
        assertEquals("F0B86E", s.warnBg.hex().substring(2))
        assertEquals(0.14f, s.warnBg.alpha, 0.002f)
        assertEquals("FF786E", s.badBg.hex().substring(2))
        assertEquals(0.14f, s.badBg.alpha, 0.002f)
        assertEquals("FFFFFF", s.glass.hex().substring(2))
        assertEquals(0.07f, s.glass.alpha, 0.002f)
        assertEquals("FFFFFF", s.glassLine.hex().substring(2))
        assertEquals(0.11f, s.glassLine.alpha, 0.002f)
        assertEquals("FFFFFF", s.chip.hex().substring(2))
        assertEquals(0.08f, s.chip.alpha, 0.002f)
        assertEquals("281C24", s.barDark.hex().substring(2))
        assertEquals(0.90f, s.barDark.alpha, 0.002f)
        assertEquals("F5EEF2", s.ink.hex().substring(2))
        assertEquals("FF140E12", s.onInk.hex())
    }

    @Test fun sourcePaletteMatchesPrototype() {
        assertEquals(
            listOf("1F5FD1", "1A7A43", "C23B22", "4A4550", "7B3FC4", "0E7C86", "A2451B", "5B6B1E"),
            SourceColors.LIGHT.map { "%06X".format(it and 0xFFFFFF) },
        )
        assertEquals(
            listOf("7FA8FF", "6FD39B", "FF8A73", "D6D0DA", "C29BFF", "6FD6DE", "FFA77A", "C3D46F"),
            SourceColors.DARK.map { "%06X".format(it and 0xFFFFFF) },
        )
        try {
            Nb.mode = ThemeMode.LIGHT
            assertEquals("FF1F5FD1", Nb.sourceColor(0).hex())
            assertEquals("FFC23B22", Nb.sourceColor(2).hex())
            Nb.mode = ThemeMode.DARK
            assertEquals("FF7FA8FF", Nb.sourceColor(0).hex())
            assertEquals("FFD6D0DA", Nb.sourceColor(3).hex())
        } finally {
            Nb.mode = ThemeMode.SYSTEM
        }
    }

    /** Valores de `prototipo/home/app.css` (D-259), en el orden de la hoja: tamaño, interlineado (veces el tamaño), peso y espaciado. */
    @Test fun typographyScaleMatchesPrototype() {
        fun check(name: String, style: androidx.compose.ui.text.TextStyle, size: Float, line: Float, weight: FontWeight, spacing: Float = 0f) {
            assertEquals("$name: tamaño", size, style.fontSize.value)
            assertEquals("$name: el interlineado va en em", androidx.compose.ui.unit.TextUnitType.Em, style.lineHeight.type)
            assertEquals("$name: interlineado", line, style.lineHeight.value, 0.001f)
            assertEquals("$name: peso", weight, style.fontWeight)
            assertEquals("$name: espaciado", spacing, style.letterSpacing.value, 0.001f)
        }
        check("h2.t", NbType.screenTitle, 28f, 1.1f, FontWeight.ExtraBold, -0.8f)
        check("h2.t con volver", NbType.pageTitle, 22f, 1.1f, FontWeight.ExtraBold, -0.8f)
        check("h2.t de Inicio", NbType.greeting, 20f, 1.1f, FontWeight.ExtraBold, -0.8f)
        check("h2.t del álbum", NbType.albumTitle, 24f, 1.1f, FontWeight.ExtraBold, -0.8f)
        check("h3.t", NbType.section, 17f, 1.5f, FontWeight.ExtraBold)
        check("Your library", NbType.cardTitle, 16f, 1.5f, FontWeight.ExtraBold)
        check(".opt b", NbType.optionTitle, 15f, 1.5f, FontWeight.Bold)
        check(".device", NbType.body, 15f, 1.5f, FontWeight.Normal)
        check(".li .tx b", NbType.rowTitle, 14.5f, 1.5f, FontWeight.Bold)
        check(".li .tx span", NbType.secondary, 12.5f, 1.5f, FontWeight.Normal)
        check(".sub", NbType.sub, 13f, 1.5f, FontWeight.Normal)
        check(".alb b", NbType.coverTitle, 14f, 1.25f, FontWeight.Bold)
        check("título en un estante", NbType.shelfTitle, 13.5f, 1.5f, FontWeight.Bold)
        check(".chip", NbType.chip, 13.5f, 1.5f, FontWeight.Bold)
        check(".btn", NbType.button, 14.5f, 1.5f, FontWeight.ExtraBold)
        check(".nav button", NbType.navLabel, 13.5f, 1.5f, FontWeight.ExtraBold)
        check(".status", NbType.status, 13.5f, 1.3f, FontWeight.SemiBold)
        check(".q", NbType.badge, 11f, 1.5f, FontWeight.ExtraBold, 0.2f)
        check(".pill", NbType.pill, 12f, 1.5f, FontWeight.ExtraBold)
        check(".glab", NbType.overline, 12.5f, 1.5f, FontWeight.ExtraBold)
        assertEquals(Nb.muted, NbType.secondary.color)
        assertEquals(Nb.muted, NbType.sub.color)
    }

    @Test fun shadowsMatchPrototype() {
        fun check(name: String, s: NbShadow, dy: Float, blur: Float, color: String, alpha: Float) {
            assertEquals("$name: desplazamiento", dy, s.dy.value)
            assertEquals("$name: desenfoque", blur, s.blur.value)
            assertEquals("$name: color", color, s.color.hex().substring(2))
            assertEquals("$name: opacidad", alpha, s.color.alpha, 0.002f)
        }
        check("portada del álbum", NbShadows.cover, 20f, 40f, "000000", 0.20f)
        check(".alb .cv", NbShadows.tile, 10f, 22f, "000000", 0.14f)
        check(".pbtn", NbShadows.play, 4f, 12f, "000000", 0.20f)
        check(".tog::after", NbShadows.knob, 1f, 3f, "000000", 0.25f)
        check(".nav", NbShadows.bar, 10f, 30f, "28141E", 0.12f)
        check(".mini", NbShadows.mini, 10f, 30f, "28141E", 0.14f)
        check(".sheet", NbShadows.sheet, -10f, 40f, "000000", 0.20f)
    }

    /** La barra y el minirreproductor: en oscuro `rgba(40,28,36,.9)`; en claro el vidrio, que necesita el desenfoque de Android 12+. */
    @Test fun barGlassMatchesPrototype() {
        try {
            Nb.mode = ThemeMode.DARK
            assertEquals(Schemes.Dark.barDark, Nb.barGlass)
            assertEquals(Schemes.Dark.glass, Nb.glass)
            Nb.mode = ThemeMode.LIGHT
            assertEquals(Schemes.Light.glass, Nb.glass)
            if (android.os.Build.VERSION.SDK_INT >= 31) assertEquals(Schemes.Light.glass, Nb.barGlass)
        } finally {
            Nb.mode = ThemeMode.SYSTEM
        }
    }
}
