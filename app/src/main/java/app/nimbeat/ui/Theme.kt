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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Build
import app.nimbeat.library.SourceColors
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceRow
import app.nimbeat.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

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
    // Tokens del rediseño de fidelidad (05-fidelidad §6). Los valores son los del prototipo, sin aproximar.
    val glass: Color, val glassLine: Color, val chip: Color, val skeleton: Color,
    val okBg: Color, val warnBg: Color, val badBg: Color, val barDark: Color,
)

object Schemes {
    val Light = Scheme(
        bg = Color(0xFFF7F4F3), surface = Color(0xFFFDFCFC), surface2 = Color(0xFFEFE9EA), selected = Color(0xFFE4DBDE), sheet = Color(0xFFFBF8F8),
        ink = Color(0xFF1B1418), onInk = Color(0xFFFFFFFF), soft = Color(0xFF473D43), muted = Color(0xFF5E5459), line = Color(0x1F1B1418),
        good = Color(0xFF16683A), warn = Color(0xFF7A410C), danger = Color(0xFF9A2C25), like = Color(0xFFB8325E),
        cloud = Color(SourceColors.LIGHT[0]), phone = Color(SourceColors.LIGHT[2]), tidal = Color(SourceColors.LIGHT[3]),
        server = Color(SourceColors.LIGHT[4]), network = Color(SourceColors.LIGHT[1]),
        mist = Color(0xFFDCE6F0),
        glass = Color.White.copy(alpha = 0.66f), glassLine = Color.White.copy(alpha = 0.80f),
        chip = Color(0x0F1B1418), skeleton = Color(0x141B1418),
        okBg = Color(0xFFE3F1E8), warnBg = Color(0xFFF6E9DA), badBg = Color(0xFFF8E1DE), barDark = Color.White.copy(alpha = 0.66f),
    )
    val Dark = Scheme(
        bg = Color(0xFF140E12), surface = Color(0xFF1F191D), surface2 = Color(0xFF2A2328), selected = Color(0xFF3A3036), sheet = Color(0xFF211820),
        ink = Color(0xFFF5EEF2), onInk = Color(0xFF140E12), soft = Color(0xFFDCCDD5), muted = Color(0xFFC9B8C2), line = Color(0x1FFFFFFF),
        good = Color(0xFF7FDCA4), warn = Color(0xFFF2C08A), danger = Color(0xFFFF9E92), like = Color(0xFFF08AA8),
        cloud = Color(SourceColors.DARK[0]), phone = Color(SourceColors.DARK[2]), tidal = Color(SourceColors.DARK[3]),
        server = Color(SourceColors.DARK[4]), network = Color(SourceColors.DARK[1]),
        mist = Color(0xFF1E2436),
        glass = Color.White.copy(alpha = 0.07f), glassLine = Color.White.copy(alpha = 0.11f),
        chip = Color(0x14FFFFFF), skeleton = Color(0x14FFFFFF),
        okBg = Color(0xFF6FD39B).copy(alpha = 0.14f), warnBg = Color(0xFFF0B86E).copy(alpha = 0.14f),
        badBg = Color(0xFFFF786E).copy(alpha = 0.14f), barDark = Color(0xFF281C24).copy(alpha = 0.90f),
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
    /** Las tres manchas de la malla (F1), o null: se derivan del color de reposo de la paleta. */
    var mesh by mutableStateOf<List<Color>?>(null)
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
    val primary get() = scheme.ink
    val onPrimary get() = scheme.onInk
    val muted get() = scheme.muted
    val text get() = scheme.ink
    val ink get() = scheme.ink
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
    val glass get() = if (Build.VERSION.SDK_INT >= 31) scheme.glass else scheme.sheet.copy(alpha = 0.90f)
    val glassLine get() = scheme.glassLine
    val chip get() = scheme.chip
    val skeleton get() = scheme.skeleton
    val okBg get() = scheme.okBg
    val warnBg get() = scheme.warnBg
    val badBg get() = scheme.badBg
    val barDark get() = scheme.barDark

    /** Resuelve el color de una fuente en un solo lugar (D-175). */
    fun sourceColor(source: SourceRow): Color = sourceColor(source.colorIndex, source.kind)
    fun sourceColor(source: SourceEntity): Color = sourceColor(source.colorIndex, source.kind)
    fun sourceColor(index: Int, kind: String): Color =
        sourceColor(if (index in 0 until SourceColors.COUNT) index else SourceColors.preferred(kind) ?: 0)
    fun sourceColor(index: Int): Color {
        val palette = if (dark) SourceColors.DARK else SourceColors.LIGHT
        return Color(palette[index.coerceIn(0, SourceColors.COUNT - 1)])
    }
    /** Color de la malla: el de la portada si hay y se pidió, si no el de reposo. */
    val mood get() = tint?.accent ?: palette.accent
}

/** Color según la portada: [accent] cumple contraste AA (4,5:1) sobre el fondo y [onAccent] sobre el acento (D-104). */
@Immutable
data class Tint(val accent: Color, val onAccent: Color, val selected: Color)

/** Estado de Haze compartido por la malla y las superficies de vidrio (D-176). */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/** Gradiente radial elíptico del prototipo: color pleno al centro y transparente al 70 % de cada radio. */
private class EllipticalGradient(
    private val color: Color, private val cx: Float, private val cy: Float, private val rx: Float, private val ry: Float,
) : ShaderBrush() {
    override fun createShader(size: Size): android.graphics.Shader {
        val shader = android.graphics.RadialGradient(
            0f, 0f, 1f,
            intArrayOf(color.toArgb(), color.toArgb(), color.copy(alpha = 0f).toArgb()),
            floatArrayOf(0f, 0.7f, 1f), android.graphics.Shader.TileMode.CLAMP,
        )
        shader.setLocalMatrix(android.graphics.Matrix().apply { postScale(rx, ry); postTranslate(cx, cy) })
        return shader
    }

    override fun equals(other: Any?) = other is EllipticalGradient && other.color == color && other.cx == cx &&
        other.cy == cy && other.rx == rx && other.ry == ry
    override fun hashCode() = (((color.hashCode() * 31 + cx.hashCode()) * 31 + cy.hashCode()) * 31 + rx.hashCode()) * 31 + ry.hashCode()
}

/**
 * Vidrio de Ambient (D-176): Haze real de 20 dp en Android 12+ y vidrio al 90 % sin blur en Android 9–11. Se aplica
 * solo a barra, mini y hojas, nunca a listas ni portadas. El llamador recorta con la forma antes de este modificador.
 */
@Composable
fun Modifier.nbGlass(shape: Shape): Modifier {
    val state = LocalHazeState.current
    val blur = state != null && hazeAvailable
    val withBlur = if (blur) hazeEffect(state = state) {
        blurRadius = 20.dp
        noiseFactor = 0f
        backgroundColor = Color.Transparent
        tints = emptyList()
    } else this
    return withBlur.background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
}

/**
 * Haze usa RenderScript, que Robolectric no implementa (`getSurface` nulo). En la JVM se dibuja el vidrio sin blur;
 * en Android 12+ el blur está habilitado. El resto de degradados y colores no cambia.
 */
internal val hazeAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= 31 && !Build.FINGERPRINT.contains("robolectric", ignoreCase = true)

/**
 * Fuente de Haze para el contenido de una pantalla. Va solo en el contenedor que hace scroll: la barra, el riel y el
 * mini son hermanos suyos, no parte de su propia fuente (corrección F4/F5).
 */
@Composable
fun Modifier.nbHazeSource(): Modifier {
    val state = LocalHazeState.current ?: return this
    return if (hazeAvailable) hazeSource(state) else this
}

/**
 * Fondo de Ambient (D-150): la base del tema y tres manchas suaves con el color de la portada (o el de reposo). Las
 * manchas son tenues para que el texto conserve su contraste (D-161); el cambio de color dura 300 ms.
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = Nb.dark
    val haze = rememberHazeState(blurEnabled = hazeAvailable)
    val rest = CoverColor.restingMesh(Nb.palette.accent, dark)
    val tones = Nb.mesh?.takeIf { it.size == 3 } ?: rest
    val m1 by animateColorAsState(tones[0], tween(300), label = "mesh-1")
    val m2 by animateColorAsState(tones[1], tween(300), label = "mesh-2")
    val m3 by animateColorAsState(tones[2], tween(300), label = "mesh-3")
    val bg = Nb.bg
    CompositionLocalProvider(LocalHazeState provides haze) {
    Box(modifier.drawBehind {
        drawRect(bg)
        // Tres elipses del `.app` del prototipo: color pleno en el centro, transparente al 70 % del radio.
        drawRect(EllipticalGradient(m1, size.width * 0.15f, 0f, size.width * 0.90f, size.height * 0.45f))
        drawRect(EllipticalGradient(m2, size.width, size.height * 0.20f, size.width * 0.70f, size.height * 0.40f))
        drawRect(EllipticalGradient(m3, size.width * 0.50f, size.height, size.width * 0.80f, size.height * 0.50f))
    }) { content() }
    }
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

/** Escala tipográfica propia de Ambient (05-fidelidad §6): tamaños, interlineados y pesos del prototipo. */
object NbType {
    private fun style(size: Float, line: Float, weight: FontWeight, spacing: Float = 0f) = TextStyle(
        fontFamily = UiFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
    )

    val screenTitle = style(32f, 34f, FontWeight.ExtraBold, -0.8f)
    val albumTitle = style(28f, 31f, FontWeight.ExtraBold, -0.8f)
    val playerTitle = style(24f, 28f, FontWeight.ExtraBold)
    val section = style(18f, 23f, FontWeight.ExtraBold)
    val cardTitle = style(17f, 22f, FontWeight.ExtraBold)
    val rowTitle = style(15f, 20f, FontWeight.Bold)
    val body = style(15f, 22f, FontWeight.Medium)
    val secondary: TextStyle get() = style(13f, 18f, FontWeight.Medium).copy(color = Nb.muted)
    val chip = style(13.5f, 18f, FontWeight.Bold)
    val button = style(14.5f, 18f, FontWeight.ExtraBold)
    val navLabel = style(13.5f, 18f, FontWeight.ExtraBold)
    val badge = style(11f, 14f, FontWeight.ExtraBold, 0.2f)
    /** Solo para rótulos como SETTINGS, OUTPUTS, PLAYING o TOP RESULT: se dibuja en mayúsculas. */
    val overline = style(12f, 16f, FontWeight.Bold, 0.6f)
    /** Datos técnicos en Hanken; la ruta de señal y Diagnóstico conservan JetBrains Mono. */
    val technical = style(13f, 18f, FontWeight.Medium)
}

/** Sombras del prototipo (05-fidelidad §6): desplazamiento, desenfoque y color exactos. */
@Immutable
data class NbShadow(val dx: Dp, val dy: Dp, val blur: Dp, val color: Color)

object NbShadows {
    val cover = NbShadow(0.dp, 12.dp, 30.dp, Color.Black.copy(alpha = 0.18f))
    val tile = NbShadow(0.dp, 10.dp, 22.dp, Color.Black.copy(alpha = 0.14f))
    val bar = NbShadow(0.dp, 10.dp, 30.dp, Color(0xFF28141E).copy(alpha = 0.12f))
    val mini = NbShadow(0.dp, 10.dp, 30.dp, Color(0xFF28141E).copy(alpha = 0.14f))
    val sheet = NbShadow(0.dp, (-10).dp, 40.dp, Color.Black.copy(alpha = 0.20f))
}

private fun typography(): Typography {
    return Typography(
        displayLarge = NbType.screenTitle, displayMedium = NbType.albumTitle, displaySmall = NbType.playerTitle,
        headlineLarge = NbType.screenTitle, headlineMedium = NbType.albumTitle, headlineSmall = NbType.playerTitle,
        titleLarge = NbType.section, titleMedium = NbType.cardTitle, titleSmall = NbType.rowTitle,
        bodyLarge = NbType.body, bodyMedium = NbType.body, bodySmall = NbType.secondary.copy(color = Color.Unspecified),
        labelLarge = NbType.button, labelMedium = NbType.chip, labelSmall = NbType.badge,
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
