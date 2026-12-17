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

    @Test fun typographyScaleMatchesPrototype() {
        assertEquals(32f, NbType.screenTitle.fontSize.value)
        assertEquals(34f, NbType.screenTitle.lineHeight.value)
        assertEquals(FontWeight.ExtraBold, NbType.screenTitle.fontWeight)
        assertEquals(-0.8f, NbType.screenTitle.letterSpacing.value, 0.001f)
        assertEquals(28f, NbType.albumTitle.fontSize.value)
        assertEquals(31f, NbType.albumTitle.lineHeight.value)
        assertEquals(24f, NbType.playerTitle.fontSize.value)
        assertEquals(28f, NbType.playerTitle.lineHeight.value)
        assertEquals(18f, NbType.section.fontSize.value)
        assertEquals(23f, NbType.section.lineHeight.value)
        assertEquals(17f, NbType.cardTitle.fontSize.value)
        assertEquals(15f, NbType.rowTitle.fontSize.value)
        assertEquals(FontWeight.Bold, NbType.rowTitle.fontWeight)
        assertEquals(22f, NbType.body.lineHeight.value)
        assertEquals(FontWeight.Medium, NbType.body.fontWeight)
        assertEquals(13f, NbType.secondary.fontSize.value)
        assertEquals(Nb.muted, NbType.secondary.color)
        assertEquals(13.5f, NbType.chip.fontSize.value)
        assertEquals(14.5f, NbType.button.fontSize.value)
        assertEquals(13.5f, NbType.navLabel.fontSize.value)
        assertEquals(11f, NbType.badge.fontSize.value)
        assertEquals(0.2f, NbType.badge.letterSpacing.value, 0.001f)
        assertEquals(12f, NbType.overline.fontSize.value)
        assertEquals(0.6f, NbType.overline.letterSpacing.value, 0.001f)
        assertEquals(0.18f, NbShadows.cover.color.alpha, 0.002f)
        assertEquals(12f, NbShadows.cover.dy.value)
        assertEquals(30f, NbShadows.cover.blur.value)
        assertEquals(true, NbType.badge.fontWeight == FontWeight.ExtraBold && NbType.button.fontWeight == FontWeight.ExtraBold)
    }
}
