package app.nimbeat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.nimbeat.R

/** Una de las 6 paletas fijas (D-101, D-102). Todas oscuras (D-100); el texto principal es el mismo en todas. */
@Immutable
data class Palette(
    val id: String, val name: String, val hint: String,
    val bg: Color, val surface: Color, val surface2: Color, val selected: Color, val accent: Color, val muted: Color,
    /** Texto sobre el acento (botón de reproducir, chips activos). */
    val onAccent: Color,
)

object Palettes {
    val Nocturno = Palette("nocturno", "Nocturno", "morado", Color(0xFF100E16), Color(0xFF1A1723), Color(0xFF251F31), Color(0xFF3A3150), Color(0xFFB9A3E8), Color(0xFF9A92AB), Color(0xFF14111B))
    val Medianoche = Palette("medianoche", "Medianoche", "azul", Color(0xFF0C0F17), Color(0xFF151A26), Color(0xFF1E2534), Color(0xFF2A3A5A), Color(0xFF8FB4F0), Color(0xFF8F9AB0), Color(0xFF0B1220))
    val Bosque = Palette("bosque", "Bosque", "verde", Color(0xFF0C120F), Color(0xFF141C17), Color(0xFF1C2820), Color(0xFF26422F), Color(0xFF8FD1A8), Color(0xFF8FA597), Color(0xFF0B1A11))
    val Ambar = Palette("ambar", "Ámbar", "cálido", Color(0xFF13100B), Color(0xFF1E1912), Color(0xFF2A2219), Color(0xFF4A3820), Color(0xFFF0B86E), Color(0xFFAA9C88), Color(0xFF1C1207))
    val Vino = Palette("vino", "Vino", "borgoña", Color(0xFF140C10), Color(0xFF21141A), Color(0xFF2D1B23), Color(0xFF4A2535), Color(0xFFE8A0B8), Color(0xFFAB929D), Color(0xFF1E0A13))
    val Grafito = Palette("grafito", "Grafito", "negro OLED", Color(0xFF000000), Color(0xFF121212), Color(0xFF1C1C1C), Color(0xFF333338), Color(0xFFD6D6DC), Color(0xFF9A9A9F), Color(0xFF111114))
    val all = listOf(Nocturno, Medianoche, Bosque, Ambar, Vino, Grafito)
    fun byId(id: String?) = all.firstOrNull { it.id == id } ?: Nocturno
}

/**
 * Colores de la paleta activa. Cada lectura pasa por un estado de Compose: al elegir otra paleta en Apariencia se
 * vuelve a dibujar toda la app sin reiniciarla.
 */
object Nb {
    var palette by mutableStateOf(Palettes.Nocturno)
    /** Acento tomado de la portada que suena (D-103), o null: el de la paleta. La base de la paleta no cambia. */
    var tint by mutableStateOf<Tint?>(null)
    val bg get() = palette.bg
    val surface get() = palette.surface
    val surface2 get() = palette.surface2
    val selected get() = tint?.selected ?: palette.selected
    val accent get() = tint?.accent ?: palette.accent
    val muted get() = palette.muted
    val onAccent get() = tint?.onAccent ?: palette.onAccent
    val text = Color(0xFFECE8F4)
    /** Texto secundario más claro que [muted], para ayudas dentro de tarjetas. */
    val soft = Color(0xFFA9A1B9)
    val good = Color(0xFF8FD1A8)
    val warn = Color(0xFFF0B86E)
    val danger = Color(0xFFF2A0A0)
    val cloud = Color(0xFF6C9CF2)
    val phone = Color(0xFF7FD18F)
    /** Tidal (D-132): sigla TD en un gris claro, sin logo. */
    val tidal = Color(0xFFE9E6EF)
    /** Servidores propios (D-135): Navidrome/Subsonic, Jellyfin y Plex. */
    val server = Color(0xFFF29A6C)
    /** Carpetas de red (D-135): SMB, SFTP, FTP y WebDAV. */
    val network = Color(0xFF5FC9C2)
    val line = Color(0x14FFFFFF)
}

/** Acento según la portada: [accent] cumple contraste AA (4,5:1) sobre el fondo y [onAccent] sobre el acento (D-104). */
@Immutable
data class Tint(val accent: Color, val onAccent: Color, val selected: Color)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Manrope para todo el texto (D-121). */
val Manrope = FontFamily(listOf(400, 500, 600, 700, 800).map { variable(R.font.manrope, it) })

/** JetBrains Mono para los datos técnicos: formato, kHz, bits, tiempos y rutas (D-121). */
val Mono = FontFamily(listOf(400, 500, 700).map { variable(R.font.jetbrains_mono, it) })

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.m() = copy(fontFamily = Manrope)
    return Typography(
        displayLarge = base.displayLarge.m(), displayMedium = base.displayMedium.m(), displaySmall = base.displaySmall.m(),
        headlineLarge = base.headlineLarge.m(), headlineMedium = base.headlineMedium.m(), headlineSmall = base.headlineSmall.m(),
        titleLarge = base.titleLarge.m(), titleMedium = base.titleMedium.m(), titleSmall = base.titleSmall.m(),
        bodyLarge = base.bodyLarge.m(), bodyMedium = base.bodyMedium.m(), bodySmall = base.bodySmall.m(),
        labelLarge = base.labelLarge.m(), labelMedium = base.labelMedium.m(), labelSmall = base.labelSmall.m(),
    )
}

private val NbTypography = typography()

@Composable
fun NimbeatTheme(content: @Composable () -> Unit) {
    val p = Nb.palette
    val scheme = darkColorScheme(
        primary = Nb.accent, onPrimary = Nb.onAccent,
        secondary = Nb.good, onSecondary = Color(0xFF0F1A13),
        background = p.bg, onBackground = Nb.text,
        surface = p.surface, onSurface = Nb.text,
        surfaceVariant = p.surface2, onSurfaceVariant = p.muted,
        surfaceContainerHighest = p.surface2, surfaceContainerHigh = p.surface2, surfaceContainer = p.surface,
        secondaryContainer = Nb.selected, onSecondaryContainer = Nb.text,
        outline = Nb.selected, outlineVariant = p.surface2,
        error = Nb.danger,
    )
    MaterialTheme(colorScheme = scheme, typography = NbTypography, content = content)
}
