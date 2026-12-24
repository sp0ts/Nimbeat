package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.SourceColors

// Componentes del sistema de diseño (D-121). Medidas y colores salen de la maqueta aprobada.

/** Cabecera de una página: volver, título con su subtítulo y la acción a la derecha. */
@Composable
fun SubpageHeader(title: String, onBack: () -> Unit, subtitle: String? = null, action: (@Composable () -> Unit)? = null) =
    app.nimbeat.ui.components.ScreenHeader(title, subtitle = subtitle, onBack = onBack, action = action)

/**
 * Una página con campos: con el teclado abierto termina justo encima de él, así que ni el final de la lista ni lo anclado abajo
 * quedan tapados (`.withkb .scr`). El menú y el minirreproductor quedan detrás del teclado.
 */
@Composable
internal fun KeyboardPage(content: @Composable BoxWithConstraintsScope.() -> Unit) {
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val space = if (keyboard > 0.dp) (LocalBottomSpace.current - keyboard).coerceAtLeast(16.dp) else LocalBottomSpace.current
    CompositionLocalProvider(LocalBottomSpace provides space) { BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = keyboard), content = content) }
}

@Composable
fun IconTap(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Nb.text) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Texto de una línea que se achica (hasta [min]) en vez de cortarse: menú, segmentados, nombres de paletas. */
@Composable
fun FitText(text: String, max: TextUnit, color: Color, weight: FontWeight = FontWeight.Bold, min: TextUnit = 8.sp, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = TextStyle(fontFamily = UiFont, fontWeight = weight, color = color), maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = max, stepSize = 0.25.sp))
}

/** Opciones excluyentes en píldora (`.tabs`), del ancho de la pantalla: contenedor de 24 y opciones de 40, elegida en `primary`. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Row(modifier.fillMaxWidth().clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (sel) Nb.primary else Color.Transparent)
                    .clickable(enabled = enabled && !sel) { onSelect(i) }
                    .semantics { this.selected = sel; role = Role.Tab },
                contentAlignment = Alignment.Center,
            ) {
                FitText(label, 13.5.sp, (if (sel) Nb.onPrimary else Nb.muted).copy(alpha = if (enabled) 1f else 0.6f), min = 9.sp,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** Barra de progreso fina, como en la maqueta. */
@Composable
fun ThinProgress(fraction: Float?, color: Color = Nb.accent, modifier: Modifier = Modifier) {
    if (fraction == null) {
        androidx.compose.material3.LinearProgressIndicator(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = color, trackColor = Nb.surface2)
        return
    }
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Nb.surface2)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(color, RoundedCornerShape(3.dp)))
    }
}

/** Punto de color de la fuente: azul nube, verde teléfono. */
@Composable
fun SourceDot(cloud: Boolean, size: Dp = 8.dp) {
    Box(Modifier.size(size).background(if (cloud) Nb.cloud else Nb.phone, CircleShape))
}

/** Color preferido de un tipo cuando no hay una fuente concreta; con fuente, usar siempre `Nb.sourceColor(source)`. */
fun kindColor(kind: String): Color = Nb.sourceColor(SourceColors.preferred(kind) ?: 0)

/** Nombre corto de cada tipo de fuente. */
fun kindName(kind: String): String = when (kind) {
    app.nimbeat.library.db.SourceKind.LOCAL -> str(R.string.np_phone)
    app.nimbeat.library.db.SourceKind.TIDAL -> "Tidal"
    app.nimbeat.library.db.SourceKind.SUBSONIC -> "Subsonic"
    app.nimbeat.library.db.SourceKind.JELLYFIN -> "Jellyfin"
    app.nimbeat.library.db.SourceKind.PLEX -> "Plex"
    app.nimbeat.library.db.SourceKind.SMB -> "SMB"
    app.nimbeat.library.db.SourceKind.SFTP -> "SFTP"
    app.nimbeat.library.db.SourceKind.FTP -> "FTP"
    app.nimbeat.library.db.SourceKind.WEBDAV -> "WebDAV"
    else -> "Dropbox"
}

/** Todos los tipos de fuente, en el orden en que se muestran (filtros de Buscar, resúmenes). */
val ALL_KINDS = listOf(
    app.nimbeat.library.db.SourceKind.LOCAL, app.nimbeat.library.db.SourceKind.DROPBOX, app.nimbeat.library.db.SourceKind.TIDAL,
    app.nimbeat.library.db.SourceKind.SUBSONIC, app.nimbeat.library.db.SourceKind.JELLYFIN, app.nimbeat.library.db.SourceKind.PLEX,
    app.nimbeat.library.db.SourceKind.SMB, app.nimbeat.library.db.SourceKind.SFTP, app.nimbeat.library.db.SourceKind.FTP,
    app.nimbeat.library.db.SourceKind.WEBDAV,
)

/** Fuentes cuya música no está en carpetas propias (la ordena el servicio): Tidal y los servidores. */
fun hasNoFolders(kind: String) = kind == app.nimbeat.library.db.SourceKind.TIDAL || kind in app.nimbeat.library.db.SourceKind.SERVERS
