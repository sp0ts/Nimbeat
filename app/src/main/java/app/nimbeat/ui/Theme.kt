package app.nimbeat.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import app.nimbeat.R

/**
 * Color de reposo (D-156): las 6 paletas de antes. Ambient (D-150) las usa para teñir el fondo cuando no suena nada
 * o cuando "Color de la portada" está apagado. [accent] es el tono; los demás campos se conservan por compatibilidad.
 */
@Immutable
data class Palette(
    val id: String, val name: String, val hint: String,
    val bg: Color, val surface: Color, val surface2: Color, val selected: Color, val accent: Color, val muted: Color,
    val onAccent: Color,
)

object Palettes {
    val Nocturno = Palette("nocturno", "Nocturne", "morado", Color(0xFF100E16), Color(0xFF1A1723), Color(0xFF251F31), Color(0xFF3A3150), Color(0xFFB9A3E8), Color(0xFF9A92AB), Color(0xFF14111B))
    val Medianoche = Palette("medianoche", "Midnight", "azul", Color(0xFF0C0F17), Color(0xFF151A26), Color(0xFF1E2534), Color(0xFF2A3A5A), Color(0xFF8FB4F0), Color(0xFF8F9AB0), Color(0xFF0B1220))
    val Bosque = Palette("bosque", "Forest", "verde", Color(0xFF0C120F), Color(0xFF141C17), Color(0xFF1C2820), Color(0xFF26422F), Color(0xFF8FD1A8), Color(0xFF8FA597), Color(0xFF0B1A11))
    val Ambar = Palette("ambar", "Amber", "cálido", Color(0xFF13100B), Color(0xFF1E1912), Color(0xFF2A2219), Color(0xFF4A3820), Color(0xFFF0B86E), Color(0xFFAA9C88), Color(0xFF1C1207))
    val Vino = Palette("vino", "Wine", "borgoña", Color(0xFF140C10), Color(0xFF21141A), Color(0xFF2D1B23), Color(0xFF4A2535), Color(0xFFE8A0B8), Color(0xFFAB929D), Color(0xFF1E0A13))
    val Grafito = Palette("grafito", "Graphite", "neutro", Color(0xFF000000), Color(0xFF121212), Color(0xFF1C1C1C), Color(0xFF333338), Color(0xFFD6D6DC), Color(0xFF9A9A9F), Color(0xFF111114))
    val all = listOf(Nocturno, Medianoche, Bosque, Ambar, Vino, Grafito)
    fun byId(id: String?) = all.firstOrNull { it.id == id } ?: Nocturno
}

/** Tema de la app (D-151): el del sistema (por defecto), claro u oscuro. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Tokens de color de Ambient para un modo (ver `docs/rediseno/02-sistema-de-diseno.md`). */
@Immutable
data class Scheme(
    val bg: Color, val surface: Color, val surface2: Color, val selected: Color, val sheet: Color,
    val ink: Color, val onInk: Color, val soft: Color, val muted: Color, val line: Color,
    val good: Color, val warn: Color, val danger: Color, val like: Color,
    val cloud: Color, val phone: Color, val tidal: Color, val server: Color, val network: Color,
    /** Tercera mancha de la malla: un azul neutro que acompaña a cualquier portada. */
    val mist: Color,
)

object Schemes {
    val Light = Scheme(
        bg = Color(0xFFF7F4F3), surface = Color(0xFFFDFCFC), surface2 = Color(0xFFEFE9EA), selected = Color(0xFFE4DBDE), sheet = Color(0xFFFBF8F8),
        ink = Color(0xFF1B1418), onInk = Color(0xFFFFFFFF), soft = Color(0xFF473D43), muted = Color(0xFF5E5459), line = Color(0x1F1B1418),
        good = Color(0xFF16683A), warn = Color(0xFF7A410C), danger = Color(0xFF9A2C25), like = Color(0xFFB8325E),
        cloud = Color(0xFF3D74D9), phone = Color(0xFF2F7F47), tidal = Color(0xFF5C5560), server = Color(0xFFB45A28), network = Color(0xFF1F7F78),
        mist = Color(0xFFDCE6F0),
    )
    val Dark = Scheme(
        bg = Color(0xFF140E12), surface = Color(0xFF1F191D), surface2 = Color(0xFF2A2328), selected = Color(0xFF3A3036), sheet = Color(0xFF211820),
        ink = Color(0xFFF5EEF2), onInk = Color(0xFF140E12), soft = Color(0xFFDCCDD5), muted = Color(0xFFC9B8C2), line = Color(0x1FFFFFFF),
        good = Color(0xFF7FDCA4), warn = Color(0xFFF2C08A), danger = Color(0xFFFF9E92), like = Color(0xFFF08AA8),
        cloud = Color(0xFF6C9CF2), phone = Color(0xFF7FD18F), tidal = Color(0xFFE9E6EF), server = Color(0xFFF29A6C), network = Color(0xFF5FC9C2),
        mist = Color(0xFF1E2436),
    )
}

/**
 * Colores activos. Cada lectura pasa por un estado de Compose: al cambiar el tema, el color de reposo o la portada se
 * vuelve a dibujar toda la app sin reiniciarla. Los nombres son los de antes del rediseño para que todas las pantallas
 * tomen Ambient sin cambios (D-166).
 */
object Nb {
    /** Color de reposo (D-156). */
    var palette by mutableStateOf(Palettes.Nocturno)
    /** Color tomado de la portada que suena (D-103, D-161), o null. En Ambient tiñe la malla del fondo. */
    var tint by mutableStateOf<Tint?>(null)
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    /** Si el sistema está en modo oscuro; lo actualiza la actividad. */
    var systemDark by mutableStateOf(true)
    val dark get() = when (mode) { ThemeMode.SYSTEM -> systemDark; ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val scheme get() = if (dark) Schemes.Dark else Schemes.Light

    val bg get() = scheme.bg
    val surface get() = scheme.surface
    val surface2 get() = scheme.surface2
    val selected get() = scheme.selected
    val sheet get() = scheme.sheet
    /** En Ambient el acento es la tinta: el color lo ponen la portada y el estado, no un color de marca (D-150). */
    val accent get() = scheme.ink
    val onAccent get() = scheme.onInk
    val muted get() = scheme.muted
    val text get() = scheme.ink
    /** Texto secundario con más contraste que [muted], para ayudas dentro de tarjetas. */
    val soft get() = scheme.soft
    val good get() = scheme.good
    val warn get() = scheme.warn
    val danger get() = scheme.danger
    val like get() = scheme.like
    val cloud get() = scheme.cloud
    val phone get() = scheme.phone
    /** Tidal (D-132): sigla TD en un gris, sin logo. */
    val tidal get() = scheme.tidal
    /** Servidores propios (D-135): Navidrome/Subsonic, Jellyfin y Plex. */
    val server get() = scheme.server
    /** Carpetas de red (D-135): SMB, SFTP, FTP y WebDAV. */
    val network get() = scheme.network
    val line get() = scheme.line
    /** Color de la malla: el de la portada si hay y se pidió, si no el de reposo. */
    val mood get() = tint?.accent ?: palette.accent
}

/** Color según la portada: [accent] cumple contraste AA (4,5:1) sobre el fondo y [onAccent] sobre el acento (D-104). */
@Immutable
data class Tint(val accent: Color, val onAccent: Color, val selected: Color)

/**
 * Fondo de Ambient (D-150): la base del tema y tres manchas suaves con el color de la portada (o el de reposo). Las
 * manchas son tenues para que el texto conserve su contraste (D-161); el cambio de color dura 300 ms.
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = Nb.dark
    val mood by animateColorAsState(Nb.mood, tween(300), label = "mood")
    val rest by animateColorAsState(Nb.palette.accent, tween(300), label = "rest")
    val bg = Nb.bg
    val mist = Nb.scheme.mist
    Box(modifier.drawBehind {
        drawRect(bg)
        val r = size.maxDimension * 0.75f
        fun blob(c: Color, a: Float, x: Float, y: Float) = drawRect(
            Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = 0f)), Offset(size.width * x, size.height * y), r))
        blob(mood, if (dark) 0.30f else 0.38f, 0.1f, 0.0f)
        blob(rest, if (dark) 0.14f else 0.20f, 1.0f, 0.35f)
        blob(mist, if (dark) 0.55f else 0.60f, 0.3f, 1.05f)
    }) { content() }
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Hanken Grotesk para todo el texto (D-165). */
val UiFont = FontFamily(
    Font(R.font.hanken_grotesk_400, FontWeight.Normal), Font(R.font.hanken_grotesk_500, FontWeight.Medium),
    Font(R.font.hanken_grotesk_600, FontWeight.SemiBold), Font(R.font.hanken_grotesk_700, FontWeight.Bold),
    Font(R.font.hanken_grotesk_800, FontWeight.ExtraBold),
)

/** JetBrains Mono para los datos técnicos: formato, kHz, bits, tiempos y rutas (D-121). */
val Mono = FontFamily(listOf(400, 500, 700).map { variable(R.font.jetbrains_mono, it) })

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.m() = copy(fontFamily = UiFont)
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
    val s = Nb.scheme
    val scheme = if (Nb.dark) darkColorScheme(
        primary = s.ink, onPrimary = s.onInk,
        secondary = s.good, onSecondary = s.bg,
        background = s.bg, onBackground = s.ink,
        surface = s.sheet, onSurface = s.ink,
        surfaceVariant = s.surface2, onSurfaceVariant = s.muted,
        surfaceContainerHighest = s.surface2, surfaceContainerHigh = s.sheet, surfaceContainer = s.sheet, surfaceContainerLow = s.surface,
        secondaryContainer = s.selected, onSecondaryContainer = s.ink,
        outline = s.muted, outlineVariant = s.line,
        error = s.danger,
    ) else lightColorScheme(
        primary = s.ink, onPrimary = s.onInk,
        secondary = s.good, onSecondary = s.onInk,
        background = s.bg, onBackground = s.ink,
        surface = s.sheet, onSurface = s.ink,
        surfaceVariant = s.surface2, onSurfaceVariant = s.muted,
        surfaceContainerHighest = s.surface2, surfaceContainerHigh = s.sheet, surfaceContainer = s.sheet, surfaceContainerLow = s.surface,
        secondaryContainer = s.selected, onSecondaryContainer = s.ink,
        outline = s.muted, outlineVariant = s.line,
        error = s.danger,
    )
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    UiText.res = res
    // Al cerrarse la pantalla no se guarda su referencia: los textos vuelven a los de la app.
    androidx.compose.runtime.DisposableEffect(res) { onDispose { if (UiText.res === res) UiText.res = null } }
    MaterialTheme(colorScheme = scheme, typography = NbTypography, content = content)
}
