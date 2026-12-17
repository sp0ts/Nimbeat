package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Componentes del sistema de diseño (D-121). Medidas y colores salen de la maqueta aprobada.

/** Título grande de una pestaña (Inicio, Biblioteca, Buscar, Ajustes). */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp, color = Nb.text)
        if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Nb.muted)
    }
}

/** El número de un paso de la cadena de Ajustes, en un círculo. */
@Composable
fun StepBadge(step: String, color: Color = Nb.accent, size: Dp = 30.dp) {
    Box(Modifier.size(size).border(2.dp, color, CircleShape), contentAlignment = Alignment.Center) {
        Text(step, fontFamily = Mono, fontSize = if (size > 32.dp) 11.sp else 10.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

/** Cabecera de un submenú: volver, número del paso (si lo tiene) y título. */
@Composable
fun SubpageHeader(
    title: String, onBack: () -> Unit, step: String? = null, stepColor: Color = Nb.accent, subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 0.dp)) {
            IconTap(LineIcons.Back, str(R.string.back), onBack)
            if (step != null) { StepBadge(step, stepColor); Spacer(Modifier.width(10.dp)) }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            if (action != null) { Spacer(Modifier.weight(1f)); action() }
        }
        if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Nb.soft, lineHeight = 19.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp, end = 4.dp))
    }
}

@Composable
fun IconTap(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Nb.text) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Etiqueta de sección en mayúsculas (DEL ARCHIVO AL OÍDO, LA APP, NUBE…). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Nb.muted,
        modifier = modifier.padding(start = 4.dp, top = 22.dp, bottom = 10.dp))
}

/** Tarjeta base: fondo de superficie y esquinas de 16 dp. */
@Composable
fun NbCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = Nb.surface, radius: Dp = 16.dp,
    padding: Dp = 16.dp, spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.fillMaxWidth().clip(shape).background(color, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing), content = content,
    )
}

/** Etiqueta de algo que todavía no existe: "FASE 5", "3B". Durante el desarrollo se ve en gris (D-121). */
@Composable
fun PhaseTag(text: String, color: Color = Nb.muted) {
    Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, color = color)
}

/**
 * El molde de una opción de submenú (D-121): título, una línea que explica qué hace y el control.
 * Con [soon] la opción se ve en gris con su fase y no responde.
 */
@Composable
fun OptionCard(
    title: String, help: String?, modifier: Modifier = Modifier, badge: String? = null, soon: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    NbCard(modifier.alpha(if (soon != null) 0.55f else 1f), padding = 0.dp, spacing = 0.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.weight(1f))
                (soon ?: badge)?.let { PhaseTag(it) }
            }
            if (help != null) Text(help, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
            else Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (soon != null) DisabledScope { content() } else content()
            }
        }
    }
}

@Composable
private fun DisabledScope(content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalEnabled provides false) { Column(content = content) }
}

/** Las opciones dentro de una tarjeta "próximamente" no responden. */
val LocalEnabled = androidx.compose.runtime.compositionLocalOf { true }

/** Nota bajo un control, en el color del acento: explica qué pasa con la opción elegida. */
@Composable
fun OptionNote(text: String) {
    if (text.isNotEmpty()) Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.accent.copy(alpha = 0.9f))
}

/** Texto de una línea que se achica (hasta [min]) en vez de cortarse: menú, segmentados, nombres de paletas. */
@Composable
fun FitText(text: String, max: TextUnit, color: Color, weight: FontWeight = FontWeight.Bold, min: TextUnit = 8.sp, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = TextStyle(fontFamily = UiFont, fontWeight = weight, color = color), maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = max, stepSize = 0.25.sp))
}

/** Control segmentado en forma de píldora, como en la maqueta. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val on = enabled && LocalEnabled.current
    val shape = RoundedCornerShape(22.dp)
    Row(modifier.fillMaxWidth().height(44.dp).clip(shape).border(1.dp, Nb.selected.copy(alpha = 0.8f), shape)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).height(44.dp).background(if (sel) Nb.selected else Color.Transparent)
                    .clickable(enabled = on && !sel) { onSelect(i) }
                    .semantics { this.selected = sel; role = Role.Tab },
                contentAlignment = Alignment.Center,
            ) {
                FitText(label, 12.sp, if (sel) Nb.text else Nb.soft.copy(alpha = if (on) 1f else 0.6f), min = 9.sp,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** Una línea con interruptor: título, ayuda y el interruptor a la derecha. */
@Composable
fun SwitchLine(title: String, help: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val on = enabled && LocalEnabled.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = on, role = Role.Switch) { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            if (help != null) Text(help, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
        }
        Switch(
            checked = checked, onCheckedChange = null, enabled = on,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Nb.onAccent, checkedTrackColor = Nb.accent,
                uncheckedThumbColor = Nb.muted, uncheckedTrackColor = Nb.surface2, uncheckedBorderColor = Nb.selected,
            ),
        )
    }
}

/** Botón de texto en el color del acento (Actualizar, Opciones, Vaciar caché…). */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun TextAction(text: String, onClick: () -> Unit, color: Color = Nb.accent, enabled: Boolean = true, onLongClick: (() -> Unit)? = null) {
    val on = enabled && LocalEnabled.current
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
            .then(if (onLongClick == null) Modifier.clickable(enabled = on, role = Role.Button, onClick = onClick)
                else Modifier.combinedClickable(enabled = on, role = Role.Button, onLongClickLabel = str(R.string.more_ways_to_play), onLongClick = onLongClick, onClick = onClick))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) color else color.copy(alpha = 0.4f)) }
}

/** Fila de acciones de texto alineada con el texto de la tarjeta (el relleno del botón queda hacia afuera). */
@Composable
fun Actions(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.offset(x = (-14).dp), verticalAlignment = Alignment.CenterVertically, content = content)

/** Botón ancho con borde punteado para agregar algo (carpeta, cuenta). */
@Composable
fun AddButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).border(1.dp, Nb.selected, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(LineIcons.Plus, null, tint = Nb.text, modifier = Modifier.size(20.dp))
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    }
}

/** Dato técnico en letra monoespaciada dentro de una píldora (FLAC, 24 bit / 96 kHz…). */
@Composable
fun MonoPill(text: String, color: Color = Nb.text, background: Color = Nb.surface2) {
    Text(text, fontFamily = Mono, fontSize = 11.sp, color = color, maxLines = 1,
        modifier = Modifier.background(background, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp))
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

/** Aviso destacado (errores, advertencias del motor). */
@Composable
fun Banner(text: String, color: Color = Nb.warn) {
    Text(
        text, fontSize = 13.sp, lineHeight = 18.sp, color = Nb.text,
        modifier = Modifier.fillMaxWidth().background(color.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(12.dp),
    )
}

/** Botón redondo de transporte. */
@Composable
fun RoundButton(icon: ImageVector, label: String, enabled: Boolean, big: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.size(if (big) 64.dp else 46.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (big) Nb.accent else Nb.surface2,
            contentColor = if (big) Nb.onAccent else Nb.text,
            disabledContainerColor = Nb.surface2.copy(alpha = 0.5f), disabledContentColor = Nb.muted,
        ),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(if (big) 30.dp else 22.dp)) }
}

/** Punto de color de la fuente: azul nube, verde teléfono. */
@Composable
fun SourceDot(cloud: Boolean, size: Dp = 8.dp) {
    Box(Modifier.size(size).background(if (cloud) Nb.cloud else Nb.phone, CircleShape))
}

/** Punto de color de una fuente por su tipo (Teléfono, Dropbox, Tidal). */
@Composable
fun KindDot(kind: String, size: Dp = 8.dp) {
    Box(Modifier.size(size).background(kindColor(kind), CircleShape))
}

/** Color de cada tipo de fuente: verde teléfono, azul Dropbox, blanco Tidal. */
fun kindColor(kind: String): Color = when (kind) {
    app.nimbeat.library.db.SourceKind.LOCAL -> Nb.phone
    app.nimbeat.library.db.SourceKind.TIDAL -> Nb.tidal
    in app.nimbeat.library.db.SourceKind.SERVERS -> Nb.server
    in app.nimbeat.library.db.SourceKind.NETWORK -> Nb.network
    else -> Nb.cloud
}

/** Sigla de cada tipo de fuente (ronda 3 de Tidal): TE, DB, TD. */
fun kindMark(kind: String): String = when (kind) {
    app.nimbeat.library.db.SourceKind.LOCAL -> "TE"
    app.nimbeat.library.db.SourceKind.TIDAL -> "TD"
    app.nimbeat.library.db.SourceKind.SUBSONIC -> "SU"
    app.nimbeat.library.db.SourceKind.JELLYFIN -> "JF"
    app.nimbeat.library.db.SourceKind.PLEX -> "PX"
    app.nimbeat.library.db.SourceKind.SMB -> "SMB"
    app.nimbeat.library.db.SourceKind.SFTP -> "SF"
    app.nimbeat.library.db.SourceKind.FTP -> "FTP"
    app.nimbeat.library.db.SourceKind.WEBDAV -> "WD"
    else -> "DB"
}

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

/** La sigla de una fuente en una píldora con su color: dónde está un álbum o una canción. */
@Composable
fun SourceMark(kind: String, modifier: Modifier = Modifier) {
    val c = kindColor(kind)
    Text(kindMark(kind), fontFamily = Mono, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1,
        modifier = modifier.border(1.dp, c.copy(alpha = 0.55f), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
            .semantics { contentDescription = kindName(kind) })
}
