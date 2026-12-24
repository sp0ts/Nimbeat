package app.nimbeat.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.style.LineHeightStyle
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
    /** Los tres colores del fondo de Reproduciendo (`--pt`, `--pt2`, `--pbase`) para la portada que suena, o null. */
    var player by mutableStateOf<List<Color>?>(null)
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
    /** Vidrio de tarjetas, chips y botones (`--glass`): no lleva desenfoque, así que es igual en todos los Android. */
    val glass get() = scheme.glass
    /**
     * Vidrio de la barra, el riel y el minirreproductor: en oscuro `rgba(40,28,36,.9)`; en claro `--glass`, que necesita el
     * desenfoque de Android 12+ para leerse. En Android 9 a 11 va al 90 % sin desenfoque (D-176).
     */
    val barGlass get() = when {
        dark -> scheme.barDark
        Build.VERSION.SDK_INT >= 31 -> scheme.glass
        else -> scheme.sheet.copy(alpha = 0.90f)
    }
    val glassLine get() = scheme.glassLine
    val chip get() = scheme.chip
    val skeleton get() = scheme.skeleton
    val okBg get() = scheme.okBg
    val warnBg get() = scheme.warnBg
    val badBg get() = scheme.badBg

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

/**
 * `radial-gradient(rx ry at cx cy, color 0%, transparent 70%)`: el color solo es pleno en el centro y baja de forma
 * pareja hasta ser transparente al 70 % de cada radio ([end]).
 */
internal class EllipticalGradient(
    private val color: Color, private val cx: Float, private val cy: Float, private val rx: Float, private val ry: Float,
    private val end: Float = 0.7f,
) : ShaderBrush() {
    override fun createShader(size: Size): android.graphics.Shader {
        val shader = android.graphics.RadialGradient(
            0f, 0f, end, color.toArgb(), color.copy(alpha = 0f).toArgb(), android.graphics.Shader.TileMode.CLAMP,
        )
        shader.setLocalMatrix(android.graphics.Matrix().apply { postScale(rx, ry); postTranslate(cx, cy) })
        return shader
    }

    override fun equals(other: Any?) = other is EllipticalGradient && other.color == color && other.cx == cx &&
        other.cy == cy && other.rx == rx && other.ry == ry && other.end == end
    override fun hashCode() =
        ((((color.hashCode() * 31 + cx.hashCode()) * 31 + cy.hashCode()) * 31 + rx.hashCode()) * 31 + ry.hashCode()) * 31 + end.hashCode()
}

/**
 * Vidrio de la barra, el riel y el minirreproductor (D-176): fondo [Nb.barGlass], borde de 1 dp y, en Android 12+,
 * `backdrop-filter: blur(20px)` con Haze. Nunca en listas ni portadas. El llamador recorta con la forma antes.
 */
@Composable
fun Modifier.nbGlass(shape: Shape): Modifier {
    val state = LocalHazeState.current
    val withBlur = if (state != null && hazeAvailable) hazeEffect(state = state) {
        blurRadius = cssBlur(20.dp)
        noiseFactor = 0f
        backgroundColor = Color.Transparent
        tints = emptyList()
    } else this
    // El borde ocupa lugar, como en CSS: el contenido empieza 1 dp más adentro.
    return withBlur.background(Nb.barGlass, shape).border(1.dp, Nb.glassLine, shape).padding(1.dp)
}

/**
 * Radio de desenfoque de Android equivalente a `blur(N px)` de CSS. En CSS, N es la desviación estándar; Android la
 * calcula como 0,57735 × radio.
 */
internal fun cssBlur(sigma: Dp): Dp = sigma / 0.57735f

/**
 * Haze usa RenderScript, que Robolectric no implementa (`getSurface` nulo). En la JVM se dibuja el vidrio sin blur;
 * en Android 12+ el blur está habilitado. El resto de degradados y colores no cambia.
 */
internal val hazeAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= 31 && !Build.FINGERPRINT.contains("robolectric", ignoreCase = true)

/**
 * Fondo de Ambient (D-150), el `.app` del prototipo: la base del tema y tres manchas con el color de la portada (o el de
 * reposo). El cambio de color dura 300 ms. [overlay] es lo que flota encima (barra, riel y minirreproductor): su vidrio
 * desenfoca el fondo y el contenido, que por eso son una sola fuente de Haze, hermana y no madre de lo que flota.
 * [tones] fija las tres manchas, sin mirar la portada (el asistente).
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier, overlay: (@Composable BoxScope.() -> Unit)? = null, tones: List<Color>? = null, content: @Composable () -> Unit,
) {
    val haze = rememberHazeState(blurEnabled = hazeAvailable)
    val mesh = tones ?: Nb.mesh?.takeIf { it.size == 3 } ?: CoverColor.restingMesh(Nb.palette, Nb.dark)
    val m1 by animateColorAsState(mesh[0], tween(300), label = "mesh-1")
    val m2 by animateColorAsState(mesh[1], tween(300), label = "mesh-2")
    val m3 by animateColorAsState(mesh[2], tween(300), label = "mesh-3")
    val bg = Nb.bg
    val source = if (overlay != null && hazeAvailable) Modifier.hazeSource(haze) else Modifier
    Box(modifier) {
        Box(Modifier.matchParentSize().then(source).drawBehind {
            drawRect(bg)
            // En CSS la primera capa va arriba: se dibujan al revés.
            drawRect(EllipticalGradient(m3, size.width * 0.50f, size.height, size.width * 0.80f, size.height * 0.50f))
            drawRect(EllipticalGradient(m2, size.width, size.height * 0.20f, size.width * 0.70f, size.height * 0.40f))
            drawRect(EllipticalGradient(m1, size.width * 0.15f, 0f, size.width * 0.90f, size.height * 0.45f))
        }) { content() }
        if (overlay != null) CompositionLocalProvider(LocalHazeState provides haze) { overlay() }
    }
}

/**
 * Lugar que ocupan la barra y el minirreproductor sobre el contenido: 176 en el teléfono, 110 sin minirreproductor y 100
 * con riel (`.scr`), más la barra del sistema. Cada pantalla lo deja libre al final de su lista.
 */
val LocalBottomSpace = compositionLocalOf { 24.dp }

/** Relleno de una pantalla (`.scr`): 6 arriba, 18 a los lados y [LocalBottomSpace] abajo, más [extraBottom]. */
@Composable
fun screenPadding(horizontal: Dp = 18.dp, extraBottom: Dp = 0.dp): PaddingValues =
    PaddingValues(start = horizontal, end = horizontal, top = 6.dp, bottom = LocalBottomSpace.current + extraBottom)

/** Separación desde abajo de lo que va anclado al borde (botones, avisos): queda 8 por encima de la barra o del minirreproductor. */
@Composable
fun anchoredBottomSpace(): Dp = (LocalBottomSpace.current - 24.dp).coerceAtLeast(0.dp)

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

/**
 * Escala tipográfica del CSS del prototipo (D-259). El texto hereda `15px/1.5` con peso 400, así que el interlineado es
 * 1,5 veces el tamaño salvo donde el CSS dice otra cosa, y cada línea ocupa su alto completo, también cuando es una sola.
 */
object NbType {
    /** Como en CSS: el interlineado se reparte arriba y abajo del texto y no se recorta en la primera ni la última línea. */
    private val cssLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    private fun style(size: Float, weight: FontWeight, line: Float = 1.5f, spacing: Float = 0f) = TextStyle(
        fontFamily = UiFont, fontSize = size.sp, lineHeight = line.em, fontWeight = weight, letterSpacing = spacing.sp,
        lineHeightStyle = cssLines,
    )

    /** `h2.t`: título de una pestaña y nombre del artista. */
    val screenTitle = style(28f, FontWeight.ExtraBold, 1.1f, -0.8f)
    /** `h2.t` de una página con botón de volver. */
    val pageTitle = style(22f, FontWeight.ExtraBold, 1.1f, -0.8f)
    /** `h2.t` del saludo de Inicio. */
    val greeting = style(20f, FontWeight.ExtraBold, 1.1f, -0.8f)
    /** `h2.t` del álbum y la playlist. */
    val albumTitle = style(24f, FontWeight.ExtraBold, 1.1f, -0.8f)
    /** `h3.t`: estantes, secciones y títulos de hoja. */
    val section = style(17f, FontWeight.ExtraBold)
    /** «Your library». */
    val cardTitle = style(16f, FontWeight.ExtraBold)
    /** Texto de una opción (`.opt b`). */
    val optionTitle = style(15f, FontWeight.Bold)
    val body = style(15f, FontWeight.Normal)
    /** `.li .tx b` y `.li .tx span`. */
    val rowTitle = style(14.5f, FontWeight.Bold)
    val secondary: TextStyle get() = style(12.5f, FontWeight.Normal).copy(color = Nb.muted)
    /** `.sub`: subtítulos y explicaciones. */
    val sub: TextStyle get() = style(13f, FontWeight.Normal).copy(color = Nb.muted)
    /** Título de una portada en cuadrícula (`.alb b`) y en un estante de Inicio. */
    val coverTitle = style(14f, FontWeight.Bold, 1.25f)
    val shelfTitle = style(13.5f, FontWeight.Bold)
    val chip = style(13.5f, FontWeight.Bold)
    val button = style(14.5f, FontWeight.ExtraBold)
    val navLabel = style(13.5f, FontWeight.ExtraBold)
    val status = style(13.5f, FontWeight.SemiBold, 1.3f)
    val badge = style(11f, FontWeight.ExtraBold, spacing = 0.2f)
    val pill = style(12f, FontWeight.ExtraBold)
    /** `.glab`: rótulos como SETTINGS u OUTPUTS, en mayúsculas. */
    val overline = style(12.5f, FontWeight.ExtraBold)
}

/** Alto natural de Hanken Grotesk: 1,303 veces el tamaño (tabla `hhea`). */
private const val NATURAL_LINE = 1.303f

/**
 * Para los títulos con interlineado menor que el alto natural de la fuente (1,1 o 1,25): Compose agrega ese faltante como
 * relleno arriba y abajo del texto; en CSS la caja mide justo el interlineado y las letras sobresalen.
 */
fun Modifier.cssLineBox(style: TextStyle): Modifier = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val extra = ((NATURAL_LINE - style.lineHeight.value) * style.fontSize.toPx()).coerceAtLeast(0f).roundToInt()
    layout(text.width, (text.height - extra).coerceAtLeast(0)) { text.place(0, -extra / 2) }
}

/** `.num`: cifras de ancho fijo. */
fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

/** Sombra de CSS: desplazamiento, desenfoque y color. */
@Immutable
data class NbShadow(val dx: Dp, val dy: Dp, val blur: Dp, val color: Color)

object NbShadows {
    val cover = NbShadow(0.dp, 20.dp, 40.dp, Color.Black.copy(alpha = 0.20f))
    /** `.pcv`: la portada de Reproduciendo. */
    val player = NbShadow(0.dp, 30.dp, 60.dp, Color.Black.copy(alpha = 0.35f))
    val tile = NbShadow(0.dp, 10.dp, 22.dp, Color.Black.copy(alpha = 0.14f))
    val play = NbShadow(0.dp, 4.dp, 12.dp, Color.Black.copy(alpha = 0.20f))
    val knob = NbShadow(0.dp, 1.dp, 3.dp, Color.Black.copy(alpha = 0.25f))
    val bar = NbShadow(0.dp, 10.dp, 30.dp, Color(0xFF28141E).copy(alpha = 0.12f))
    val mini = NbShadow(0.dp, 10.dp, 30.dp, Color(0xFF28141E).copy(alpha = 0.14f))
    val sheet = NbShadow(0.dp, (-10).dp, 40.dp, Color.Black.copy(alpha = 0.20f))
}

/**
 * `box-shadow` del CSS. La elevación de Compose no sirve: calcula la sombra con luces propias y no respeta el
 * desplazamiento ni el color. Como en CSS, no se dibuja debajo de la forma, que puede ser translúcida.
 */
fun Modifier.nbShadow(spec: NbShadow, shape: Shape): Modifier = drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val paint = Paint().apply { color = spec.color }
    // En CSS la desviación es la mitad del desenfoque.
    paint.asFrameworkPaint().maskFilter =
        android.graphics.BlurMaskFilter(cssBlur(spec.blur / 2).toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
    onDrawBehind {
        clipPath(path, ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.save()
                canvas.translate(spec.dx.toPx(), spec.dy.toPx())
                canvas.drawPath(path, paint)
                canvas.restore()
            }
        }
    }
}

private fun typography(): Typography {
    return Typography(
        displayLarge = NbType.screenTitle, displayMedium = NbType.albumTitle, displaySmall = NbType.pageTitle,
        headlineLarge = NbType.screenTitle, headlineMedium = NbType.albumTitle, headlineSmall = NbType.pageTitle,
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
