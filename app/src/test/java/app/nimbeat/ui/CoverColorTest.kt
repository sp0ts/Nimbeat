package app.nimbeat.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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

    /** El texto principal y el secundario se leen sobre las tres manchas (compuestas sobre el fondo), con cualquier portada. */
    @Test fun meshKeepsAaForTextOverEveryHueAndMode() {
        for (h in 0 until 360 step 15) for (s in listOf(0.2f, 0.5f, 0.8f, 1f)) {
            val raw = Color(androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h.toFloat(), s, 0.5f)))
            for (dark in listOf(false, true)) {
                val scheme = if (dark) Schemes.Dark else Schemes.Light
                val tones = CoverColor.meshFrom(raw, dark)
                assertEquals(3, tones.size)
                assertEquals("la tercera mancha es fija (mood, app.js)", scheme.mist, tones[2])
                for (tone in tones) {
                    val seen = tone.compositeOver(scheme.bg)
                    assertTrue("ink $h/$s/$dark ${CoverColor.contrast(seen, scheme.ink)}", CoverColor.contrast(seen, scheme.ink) >= 4.5)
                    assertTrue("muted $h/$s/$dark ${CoverColor.contrast(seen, scheme.muted)}", CoverColor.contrast(seen, scheme.muted) >= 4.5)
                }
                for (tone in tones.take(2)) {
                    val hsl = FloatArray(3)
                    androidx.core.graphics.ColorUtils.colorToHSL(tone.copy(alpha = 1f).toArgb(), hsl)
                    if (dark) assertTrue("$h/$s ${hsl[2]}", hsl[2] in 0.12f..0.34f) else {
                        assertTrue("$h/$s ${hsl[2]}", hsl[2] in 0.84f..0.97f)
                        assertTrue("$h/$s ${hsl[1]}", hsl[1] <= 0.77f)
                    }
                }
            }
        }
    }

    @Test fun restingMeshFollowsThePrototype() {
        for (p in Palettes.all) for (dark in listOf(false, true)) {
            val scheme = if (dark) Schemes.Dark else Schemes.Light
            val tones = CoverColor.restingMesh(p, dark)
            for (tone in tones) assertTrue("${p.name}/$dark", CoverColor.contrast(tone.compositeOver(scheme.bg), scheme.muted) >= 4.5)
            if (dark && p == Palettes.Grafito) assertTrue(tones.all { it == Color.Black }) else assertEquals(scheme.mist, tones[2])
        }
    }

    /** Las portadas de muestra dan manchas cercanas a las que el prototipo trae a mano (`tint` y `lt`, `data.js`). */
    @Test fun meshOfTheSampleCoversIsCloseToThePrototype() {
        val prototype = mapOf(   // portada: [tint[1], tint[0]] y [lt[0], lt[1]]
            "animal" to listOf(0x3A1416, 0x8E2A33, 0xF1C4C2, 0xF6DAD3), "bocanada" to listOf(0x121F33, 0x2C4A6E, 0xC9DAEA, 0xDCE3F0),
            "kob" to listOf(0x0F1F33, 0x2E5A88, 0xC7D8EC, 0xD9E4F1), "train" to listOf(0x0E2033, 0x1F4A70, 0xC6D8E8, 0xDDE6EE),
            "clics" to listOf(0x3A2A06, 0x9A7410, 0xF2DE9E, 0xF4E8C4), "artaud" to listOf(0x2A2414, 0x6B5A2E, 0xEFE2BF, 0xF3EAD3),
            "rumours" to listOf(0x2A221B, 0x6E5B48, 0xE9E2D6, 0xEFE8DD), "ram" to listOf(0x1B1B1E, 0x4A4A52, 0xDCDCE2, 0xE8E8EC),
        )
        for ((id, wanted) in prototype) {
            val cover = CoverColorTest::class.java.getResourceAsStream("/fidelity/covers/$id.png")!!.use(android.graphics.BitmapFactory::decodeStream)
            val tones = CoverColor.meshFor(cover, true).take(2) + CoverColor.meshFor(cover, false).take(2)
            tones.zip(wanted).forEachIndexed { i, (tone, rgb) ->
                val bg = if (i < 2) Schemes.Dark.bg else Schemes.Light.bg
                val alpha = if (i == 1) 0x55 / 255f else 1f
                val got = tone.compositeOver(bg)
                val want = Color(0xFF000000 or rgb.toLong()).copy(alpha = alpha).compositeOver(bg)
                val off = maxOf(kotlin.math.abs(got.red - want.red), kotlin.math.abs(got.green - want.green), kotlin.math.abs(got.blue - want.blue)) * 255
                assertTrue("$id, mancha $i: se aparta $off de 255", off <= 32f)
            }
        }
    }
}
