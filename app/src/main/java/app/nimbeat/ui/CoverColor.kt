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
        val h = histogram(bitmap, minSaturation = 0.25f, minValue = 0.2f)
        val best = h.weight.indices.maxBy { h.weight[it] }
        if (h.weight[best] < h.pixels * 0.02) return null   // casi sin color
        return tintFrom(h.color(best), bg)
    }

    /** Tonos de la portada en 24 sectores, cada píxel con el peso de su saturación: gana el color vivo que más ocupa. */
    private class Histogram(val pixels: Int) {
        val weight = DoubleArray(24)
        val sum = Array(24) { DoubleArray(3) }
        fun color(bucket: Int): Color = weight[bucket].let { w ->
            Color((sum[bucket][0] / w / 255).toFloat(), (sum[bucket][1] / w / 255).toFloat(), (sum[bucket][2] / w / 255).toFloat())
        }
    }

    private fun histogram(bitmap: Bitmap, minSaturation: Float, minValue: Float): Histogram {
        val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val pixels = IntArray(32 * 32)
        small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        if (small !== bitmap) small.recycle()
        val h = Histogram(pixels.size)
        val hsv = FloatArray(3)
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < minSaturation || hsv[2] < minValue) continue
            val bucket = (hsv[0] / 15f).toInt().coerceIn(0, 23)
            val w = (hsv[1] * hsv[2]).toDouble()
            h.weight[bucket] += w
            h.sum[bucket][0] += android.graphics.Color.red(p) * w
            h.sum[bucket][1] += android.graphics.Color.green(p) * w
            h.sum[bucket][2] += android.graphics.Color.blue(p) * w
        }
        return h
    }

    /** Las manchas del fondo para una portada, o null si no se puede leer. */
    fun meshFor(path: String, dark: Boolean): List<Color>? {
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = BitmapFactory.decodeFile(path, o) ?: return null
        return try { meshFor(bmp, dark) } finally { bmp.recycle() }
    }

    /** Los colores del fondo de Reproduciendo para una portada, o null si no se puede leer. */
    fun playerFor(path: String, dark: Boolean): List<Color>? {
        val o = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = BitmapFactory.decodeFile(path, o) ?: return null
        return try {
            val (first, second) = colorsOf(bmp)
            playerFrom(first, dark, second)
        } finally { bmp.recycle() }
    }

    /**
     * Fondo de Reproduciendo (`playerHTML`): `--pt` (arriba, detrás de la portada), `--pt2` (abajo a la izquierda) y
     * `--pbase`. En el prototipo cada disco los trae a mano (`tint` en oscuro y `lt` en claro, `data.js`); aquí se
     * calculan de la portada con esas luminosidades. Si hace falta, se oscurecen (o aclaran) para que el texto
     * secundario (`--pmu`) conserve 4,5:1.
     */
    fun playerFrom(raw: Color, dark: Boolean, second: Color? = null): List<Color> {
        val (h, s) = hueAndSaturation(raw)
        val (h2, s2) = second?.let(::hueAndSaturation) ?: (h to s)
        val pmu = if (dark) PlayerColors.DARK_MUTED else PlayerColors.LIGHT_MUTED
        fun ensure(hue: Float, sat: Float, lightness: Float): Color {
            var l = lightness
            while (contrast(hslColor(hue, sat, l), pmu) < 4.5 && l > 0.03f && l < 0.98f) l += if (dark) -0.01f else 0.01f
            return hslColor(hue, sat, l)
        }
        return if (dark) listOf(ensure(h, s.coerceAtMost(0.56f), 0.33f), ensure(h2, s2.coerceAtMost(0.50f), 0.14f), ensure(h, s.coerceAtMost(0.45f), 0.075f))
        else listOf(ensure(h, s.coerceAtMost(0.66f), 0.85f), ensure(h2, s2.coerceAtMost(0.70f), 0.89f), ensure(h, s.coerceAtMost(0.60f), 0.965f))
    }

    /** El color que más ocupa (también los apagados) y, si hay otro bien distinto y abundante, ese como segundo. */
    private fun colorsOf(bitmap: Bitmap): Pair<Color, Color?> {
        val h = histogram(bitmap, minSaturation = 0.04f, minValue = 0.1f)
        val best = h.weight.indices.maxBy { h.weight[it] }
        if (h.weight[best] <= 0.0) return Color.Gray to null
        val second = h.weight.indices
            .filter { val d = kotlin.math.abs(it - best); min(d, 24 - d) >= 3 && h.weight[it] >= h.weight[best] * 0.3 }
            .maxByOrNull { h.weight[it] }
        return h.color(best) to second?.let(h::color)
    }

    /**
     * A diferencia del acento, aquí también cuentan los colores apagados: una portada gris o sepia tiñe el fondo de gris
     * o sepia, como en el prototipo. Si hay un segundo color que ocupa bastante, la segunda mancha es de ese color.
     */
    fun meshFor(bitmap: Bitmap, dark: Boolean): List<Color> {
        val (first, second) = colorsOf(bitmap)
        return meshFrom(first, dark, second)
    }

    /**
     * Las tres manchas (`mood`, `app.js`): dos de la portada y la tercera siempre igual. En el prototipo cada disco trae
     * sus colores a mano (`lt` y `tint`, `data.js`); aquí se calculan de [raw] con la misma luminosidad: 85 % y 89,5 % en
     * claro; en oscuro, 13 % y un tono de 33 % al 33 % de opacidad. En claro sube lo que haga falta para que el texto
     * secundario conserve 4,5:1 (D-161).
     */
    fun meshFrom(raw: Color, dark: Boolean, second: Color? = null): List<Color> {
        val (h, s) = hueAndSaturation(raw)
        if (dark) return listOf(
            hslColor(h, s.coerceAtMost(0.80f), 0.13f),
            hslColor(h, s.coerceAtMost(0.80f), 0.33f).copy(alpha = 0x55 / 255f),
            Schemes.Dark.mist,
        )
        val (h2, s2) = second?.let(::hueAndSaturation) ?: ((h + 6f) % 360f to s)
        return listOf(
            readable(h, s.coerceAtMost(0.75f), 0.85f), readable(h2, s2.coerceAtMost(0.70f), 0.895f), Schemes.Light.mist,
        )
    }

    private fun hueAndSaturation(c: Color): Pair<Float, Float> {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(
            android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsl,
        )
        return hsl[0] to hsl[1]
    }

    private fun readable(h: Float, s: Float, lightness: Float): Color {
        var l = lightness
        while (contrast(hslColor(h, s, l), Schemes.Light.muted) < 4.5 && l < 0.97f) l += 0.01f
        return hslColor(h, s, l)
    }

    /** Sin portada o con «Colour from the cover» apagado (`mood`): el color de reposo; Graphite oscuro es negro. */
    fun restingMesh(palette: Palette, dark: Boolean): List<Color> = when {
        dark && palette.id == Palettes.Grafito.id -> List(3) { Color.Black }
        dark -> listOf(Color(0xFF2A2233), palette.accent.copy(alpha = 0x33 / 255f), Schemes.Dark.mist)
        else -> listOf(palette.accent.copy(alpha = 0x66 / 255f), Color(0xFFEFE7EA), Schemes.Light.mist)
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
    private fun hslColor(h: Float, s: Float, l: Float) = fromHsl(floatArrayOf(h, s, l))
}
