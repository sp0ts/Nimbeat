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
        val raw = Color((sum[best][0] / w / 255).toFloat(), (sum[best][1] / w / 255).toFloat(), (sum[best][2] / w / 255).toFloat())
        return tintFrom(raw, bg)
    }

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
}
