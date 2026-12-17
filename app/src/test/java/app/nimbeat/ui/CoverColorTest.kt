package app.nimbeat.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** D-104: el acento tomado de la portada siempre se lee sobre el fondo, y el texto encima del acento también. */
@RunWith(RobolectricTestRunner::class)
class CoverColorTest {
    private val samples = listOf(
        Color(0xFF7A2E2A), Color(0xFF0A1F5C), Color(0xFF1B5E20), Color(0xFFFFEB3B), Color(0xFF4A148C),
        Color(0xFF000033), Color(0xFFFF0000), Color(0xFF00FFFF), Color(0xFF3E2723),
    )

    @Test fun everyPaletteAndColorMeetsAA() {
        for (p in Palettes.all) for (c in samples) {
            val t = CoverColor.tintFrom(c, p.bg)
            assertTrue("${p.name} $c: acento ${CoverColor.contrast(t.accent, p.bg)}", CoverColor.contrast(t.accent, p.bg) >= 4.5)
            assertTrue("${p.name} $c: texto ${CoverColor.contrast(t.onAccent, t.accent)}", CoverColor.contrast(t.onAccent, t.accent) >= 4.5)
        }
    }

    @Test fun picksTheMainColorAndIgnoresGray() {
        val red = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color(0xFF202020).toArgb())
            for (x in 0 until 40) for (y in 0 until 25) setPixel(x, y, Color(0xFFB0302A).toArgb())
        }
        val t = CoverColor.tintFor(red, Palettes.Nocturno.bg)!!
        assertTrue("rojo esperado: ${t.accent}", t.accent.red > t.accent.green && t.accent.red > t.accent.blue)
        val gray = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color(0xFF808080).toArgb()) }
        assertNull(CoverColor.tintFor(gray, Palettes.Nocturno.bg))
    }

    @Test fun meshKeepsAaForTextOverEveryHueAndMode() {
        for (h in 0 until 360 step 15) for (s in listOf(0.2f, 0.5f, 0.8f)) {
            val raw = Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h.toFloat(), s, 0.5f)))
            for (dark in listOf(false, true)) {
                val tones = CoverColor.meshFrom(raw, dark)
                assertEquals(3, tones.size)
                val ink = if (dark) Schemes.Dark.ink else Schemes.Light.ink
                val muted = if (dark) Schemes.Dark.muted else Schemes.Light.muted
                for (tone in tones) {
                    assertTrue("ink $h/$s/$dark ${CoverColor.contrast(tone, ink)}", CoverColor.contrast(tone, ink) >= 4.5)
                    assertTrue("muted $h/$s/$dark ${CoverColor.contrast(tone, muted)}", CoverColor.contrast(tone, muted) >= 4.5)
                    val hsl = FloatArray(3)
                    androidx.core.graphics.ColorUtils.colorToHSL(tone.toArgb(), hsl)
                    if (dark) assertTrue(hsl[2] in 0.115f..0.195f) else {
                        assertTrue(hsl[2] in 0.865f..0.925f)
                        assertTrue(hsl[1] <= 0.551f)
                    }
                }
            }
        }
    }
}
