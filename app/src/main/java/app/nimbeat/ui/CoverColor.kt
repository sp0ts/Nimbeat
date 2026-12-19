package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * Color según la portada (D-103, D-104): el color más vivo y abundante de la portada, aclarado hasta que se lea sobre el
 * fondo de la paleta con contraste AA (4,5:1). Si la portada es gris (blanco y negro), no hay acento: queda la paleta.
 */
object CoverColor {
    fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return max(la, lb).toDouble() / min(la, lb)
    }

    /** El acento para una portada (archivo de la biblioteca) sobre el fondo [bg]; null si no tiene color. */
    fun tintFor(path: String, bg: Color): Tint? {
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = BitmapFactory.decodeFile(path, o) ?: return null
        return try { tintFor(bmp, bg) } finally { bmp.recycle() }
    }

    fun tintFor(bitmap: Bitmap, bg: Color): Tint? {
        val raw = dominant(bitmap) ?: return null
        return tintFrom(raw, bg)
    }

    /** El color más abundante y con saturación de la portada, sin ajustar aún para contraste. */
    private fun dominant(bitmap: Bitmap): Color? {
        val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val pixels = IntArray(32 * 32)
        small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        if (small !== bitmap) small.recycle()
        // Histograma por tono (24 sectores), pesado por saturación: gana el color vivo que más ocupa.
        val weight = DoubleArray(24)
        val sum = Array(24) { DoubleArray(3) }
        val hsv = FloatArray(3)
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            val bucket = (hsv[0] / 15f).toInt().coerceIn(0, 23)
            val w = (hsv[1] * hsv[2]).toDouble()
            weight[bucket] += w
            sum[bucket][0] += android.graphics.Color.red(p) * w
            sum[bucket][1] += android.graphics.Color.green(p) * w
            sum[bucket][2] += android.graphics.Color.blue(p) * w
        }
        val best = weight.indices.maxBy { weight[it] }
        if (weight[best] < pixels.size * 0.02) return null   // casi sin color
        val w = weight[best]
        return Color((sum[best][0] / w / 255).toFloat(), (sum[best][1] / w / 255).toFloat(), (sum[best][2] / w / 255).toFloat())
    }

    /** Las tres manchas de la malla de la portada (F1): pastel en claro y profundas en oscuro. */
    fun meshFor(path: String, dark: Boolean): List<Color>? {
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = BitmapFactory.decodeFile(path, o) ?: return null
        return try { dominant(bmp)?.let { meshFrom(it, dark) } } finally { bmp.recycle() }
    }

    /**
     * Tono de malla a partir del color dominante. En claro: luminosidad HSL 87–92 % y saturación ≤ 55 %; en oscuro:
     * luminosidad 12–19 % (aún más profunda que la banda 12–22 % para que el texto secundario conserve 4,5:1).
     */
    fun meshFrom(raw: Color, dark: Boolean): List<Color> {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(
            android.graphics.Color.rgb((raw.red * 255).toInt(), (raw.green * 255).toInt(), (raw.blue * 255).toInt()), hsl,
        )
        val h = hsl[0]
        val s = hsl[1].coerceIn(0.08f, 0.80f)
        return if (dark) listOf(
            hslColor(h, (s * 0.9f).coerceAtMost(0.55f), 0.19f),
            hslColor((h + 9f) % 360f, (s * 0.8f).coerceAtMost(0.48f), 0.15f),
            hslColor((h + 22f) % 360f, (s * 0.65f).coerceAtMost(0.40f), 0.12f),
        ) else listOf(
            hslColor(h, (s * 0.9f).coerceAtMost(0.55f), 0.87f),
            hslColor((h + 9f) % 360f, (s * 0.8f).coerceAtMost(0.47f), 0.89f),
            hslColor((h + 22f) % 360f, (s * 0.65f).coerceAtMost(0.38f), 0.92f),
        )
    }

    /** Sin portada o con "Colour from the cover" apagado: las tres manchas salen del color de reposo. */
    fun restingMesh(accent: Color, dark: Boolean): List<Color> = meshFrom(accent, dark)

    /** Ajusta [raw] para el fondo [bg]: saturación moderada, luz suficiente para AA, y el texto encima (claro u oscuro). */
    fun tintFrom(raw: Color, bg: Color): Tint {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(android.graphics.Color.rgb((raw.red * 255).toInt(), (raw.green * 255).toInt(), (raw.blue * 255).toInt()), hsl)
        hsl[1] = hsl[1].coerceIn(0.35f, 0.75f)
        hsl[2] = hsl[2].coerceAtLeast(0.55f)
        var accent = fromHsl(hsl)
        while (contrast(accent, bg) < 4.5 && hsl[2] < 0.97f) {
            hsl[2] += 0.02f
            accent = fromHsl(hsl)
        }
        val dark = lerp(bg, Color.Black, 0.3f)
        val onAccent = if (contrast(dark, accent) >= contrast(Color.White, accent)) dark else Color.White
        return Tint(accent, onAccent, lerp(bg, accent, 0.28f))
    }

    private fun fromHsl(hsl: FloatArray) = Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    private fun hslColor(h: Float, s: Float, l: Float) = fromHsl(floatArrayOf(h, s, l))
}
