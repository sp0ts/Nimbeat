package app.nimbeat.ui.components

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.widthIn
import app.nimbeat.R
import app.nimbeat.ui.NbShadow
import app.nimbeat.ui.NbShadows
import app.nimbeat.ui.nbShadow
import app.nimbeat.ui.tabular
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.ui.LineIcons
import app.nimbeat.ui.cssLineBox
import app.nimbeat.ui.Nb
import app.nimbeat.ui.NbType

/** Tarjeta de vidrio de Ambient (`.card`): radio 22, borde 1 glassLine, relleno 12×14. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(1.dp).padding(padding),
        verticalArrangement = verticalArrangement, content = content,
    )
}

/** Grupo de filas de ajustes (`.grp`): vidrio radio 22, relleno 2×12, divisores `line` entre filas. */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
            .padding(horizontal = 13.dp, vertical = 3.dp), content = content,
    )
}

/**
 * Un tramo de una tarjeta de vidrio (`.card`, `.grp`), para las que pueden tener miles de filas: cada fila de la lista perezosa
 * dibuja su parte, y juntas se ven como una sola. El relleno lo pone cada fila.
 */
fun Modifier.glassSlice(first: Boolean, last: Boolean): Modifier = drawBehind {
    val radius = 22.dp.toPx()
    val line = 1.dp.toPx()
    val top = if (first) 0f else -radius * 2
    val bottom = if (last) size.height else size.height + radius * 2
    clipRect {
        drawRoundRect(Nb.glass, Offset(0f, top), Size(size.width, bottom - top), CornerRadius(radius))
        drawRoundRect(Nb.glassLine, Offset(line / 2, top + line / 2), Size(size.width - line, bottom - top - line), CornerRadius(radius - line / 2), Stroke(line))
    }
}

@Composable
fun GroupDivider(modifier: Modifier = Modifier) = HorizontalDivider(modifier.fillMaxWidth(), thickness = 1.dp, color = Nb.line)

/** Botón de ícono de 44 dp (`.ib`): vidrio circular, plano o relleno ([filled], la acción principal), con punto de aviso opcional. */
@Composable
fun IconButton44(
    icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, plain: Boolean = false,
    badge: Boolean = false, enabled: Boolean = true, filled: Boolean = false, tint: Color = if (filled) Nb.onPrimary else Nb.ink,
    iconSize: Dp = 20.dp,
) {
    val shape = CircleShape
    val surface = if (plain) Modifier else if (filled) Modifier.background(Nb.primary, shape) else Modifier.background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
    Box(
        modifier.size(44.dp).clip(shape).then(surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(9.dp)
            .border(2.dp, Nb.bg, CircleShape).background(Nb.warn, CircleShape))
    }
}

/**
 * Cabecera de pantalla (`hdr()`): alto mínimo 52, separación 10. Con [onBack] lleva el botón de volver y el título de 22;
 * sin él, el de 28. El subtítulo va debajo del título, en la misma columna, y la acción a la derecha.
 */
@Composable
fun ScreenHeader(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onBack != null) IconButton44(LineIcons.Back, stringResource(R.string.back), onBack)
        Column(Modifier.weight(1f)) {
            val style = if (onBack != null) NbType.pageTitle else NbType.screenTitle
            if (title.isNotEmpty()) Text(title, style = style, color = Nb.ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.cssLineBox(style))
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = NbType.sub.tabular())
        }
        action?.invoke()
    }
}

/** Título de sección en oración (`h3.t` 17 ExtraBold) con su enlace opcional a la derecha. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = NbType.section, color = Nb.ink, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) TextLink(actionLabel, onAction, color = Nb.muted)
    }
}

/** Contenedor de 36 × 36 radio 12 con fondo `chip` para el ícono de una fila (`.ico`). */
@Composable
fun RowIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Nb.ink, label: String? = null, iconSize: Dp = 20.dp, background: Color = Nb.chip) {
    Box(modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(background),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = NbType.overline,
        color = Nb.muted, modifier = modifier.padding(horizontal = 6.dp))
}

/** Fila base de listas y ajustes (`.li`, `.opt`): mínimo 56, separación 12, título 15 Bold y secundaria 13. */
@Composable
fun ListRow(
    title: String, modifier: Modifier = Modifier, secondary: String? = null, active: Boolean = false,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null, role: Role = Role.Button, minHeight: Dp = 56.dp, secondaryLines: Int = 1,
) {
    val clickableModifier = if (onClick != null) Modifier.clickable(role = role, onClick = onClick) else Modifier
    Row(
        modifier.fillMaxWidth().heightIn(min = minHeight).then(clickableModifier).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle,
                color = if (active) Nb.good else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (secondary != null) Text(secondary, style = NbType.secondary,
                color = Nb.muted, maxLines = secondaryLines, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Interruptor 44 × 26 (`.tog`) con perilla de 20 y área táctil de 48. */
@Composable
fun Toggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, label: String? = null) {
    val stateModifier = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    Box(
        modifier.size(48.dp).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .then(stateModifier),
        contentAlignment = Alignment.Center,
    ) { ToggleTrack(checked, enabled) }
}

/** Solo el dibujo del interruptor, para una fila que ya se toca entera. */
@Composable
fun ToggleTrack(checked: Boolean, enabled: Boolean = true) {
    val knob by animateDpAsState(if (checked) 21.dp else 3.dp, tween(200), label = "toggle-knob")
    Box(Modifier.alpha(if (enabled) 1f else 0.45f).width(44.dp).height(26.dp).clip(RoundedCornerShape(13.dp)).background(if (checked) Nb.primary else Nb.line)) {
        Box(Modifier.offset(x = knob).align(Alignment.CenterStart).size(20.dp).nbShadow(NbShadows.knob, CircleShape)
            .background(if (checked) Nb.onPrimary else Color.White, CircleShape))
    }
}

enum class BannerTone { Ok, Warn, Bad }

/** Banner de estado (`.banner`): radio 18, fondo y texto del tono, ícono de 18, acción opcional. */
@Composable
fun Banner(
    text: String, modifier: Modifier = Modifier, title: String? = null, tone: BannerTone = BannerTone.Warn,
    icon: ImageVector? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null,
    /** Con una acción de texto largo, va debajo del mensaje en vez de a la derecha. */
    stacked: Boolean = false,
    /** El mensaje va en negrita, como un título: para un aviso de una sola frase, sin explicación. */
    strong: Boolean = false,
    /** Otra cosa debajo del mensaje, alineada con él (varias acciones); recibe el color del tono. */
    below: (@Composable (Color) -> Unit)? = null,
) {
    val fg = when (tone) { BannerTone.Ok -> Nb.good; BannerTone.Warn -> Nb.warn; BannerTone.Bad -> Nb.danger }
    val bg = when (tone) { BannerTone.Ok -> Nb.okBg; BannerTone.Warn -> Nb.warnBg; BannerTone.Bad -> Nb.badBg }
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            if (title != null) Text(title, style = NbType.chip, color = fg)
            Text(text, style = if (strong) NbType.chip else NbType.chip.copy(fontWeight = FontWeight.Normal), color = fg)
            if (stacked && actionLabel != null && onAction != null) TextLink(actionLabel, onAction, color = fg)
            below?.invoke(fg)
        }
        if (!stacked && actionLabel != null && onAction != null) TextLink(actionLabel, onAction, Modifier.padding(horizontal = 6.dp), color = fg)
    }
}

@Composable
fun EmptyState(title: String, modifier: Modifier = Modifier, body: String? = null, icon: ImageVector? = null, vertical: Dp = 36.dp,
               action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = vertical),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Icon(icon, null, tint = Nb.muted, modifier = Modifier.size(30.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.ink, textAlign = TextAlign.Center)
        if (body != null) Text(body, color = Nb.muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 280.dp))
        action()
    }
}

internal fun reduceMotion(context: android.content.Context): Boolean =
    runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

/** Bloque de esqueleto (`.sk`): brillo animado de 1,2 s que se apaga con "reducir movimiento". */
@Composable
fun Skeleton(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), animated: Boolean = true) {
    val context = LocalContext.current
    val still = remember(context) { reduceMotion(context) }
    val transition = rememberInfiniteTransition(label = "skeleton-shimmer")
    val phase by transition.animateFloat(-1f, 1f,
        infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "skeleton-phase")
    val shine = Color.White.copy(alpha = if (Nb.dark) 0.07f else 0.55f)
    val shimmer = if (still || !animated) Modifier else Modifier.drawWithContent {
        drawContent()
        val w = size.width.coerceAtLeast(1f)
        val x = phase * w * 2f
        drawRect(Brush.linearGradient(listOf(Color.Transparent, shine, Color.Transparent), Offset(x - w, 0f), Offset(x + w, 0f)))
    }
    Box(modifier.clip(shape).background(Nb.skeleton, shape).then(shimmer))
}

/** Aviso breve con acción (`.snack`). */
@Composable
fun Snackbar(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().nbShadow(NbShadow(0.dp, 10.dp, 30.dp, Color.Black.copy(alpha = .3f)), RoundedCornerShape(16.dp))
        .clip(RoundedCornerShape(16.dp)).background(Nb.ink).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(message, style = NbType.body.copy(fontSize = 14.sp), color = Nb.onPrimary, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) TextLink(actionLabel, onAction, color = Nb.onPrimary, inset = 12.dp)   // `.snack button`
    }
}

/**
 * Fila de opciones excluyentes (`.opt`): alto mínimo 52, título 15, explicación 12,5 y el círculo (`.radio`) a la derecha.
 * [trailing] es un dato corto antes del círculo (lo que ocupa cada calidad).
 */
@Composable
fun RadioRow(
    label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, description: String? = null, minHeight: Dp = 52.dp,
    trailing: String? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = minHeight).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = NbType.optionTitle, color = Nb.ink)
            if (description != null) Text(description, style = NbType.secondary)
        }
        if (trailing != null) Text(trailing, style = NbType.sub.tabular(), maxLines = 1)
        RadioMark(selected)
    }
}

/** El círculo de una opción excluyente (`.radio`). */
@Composable
fun RadioMark(selected: Boolean) {
    Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (selected) Nb.ink else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
        if (selected) Box(Modifier.size(11.dp).background(Nb.ink, CircleShape))
    }
}

/** La marca redonda para elegir varias (`.tick`): 24, con el visto de 15; [danger] es la de lo que se va a quitar, en rojo. */
@Composable
fun TickMark(checked: Boolean, danger: Boolean = false) {
    Box(Modifier.size(24.dp).then(if (checked) Modifier.background(if (danger) Nb.danger else Nb.primary, CircleShape) else Modifier.border(2.dp, Nb.muted, CircleShape)),
        contentAlignment = Alignment.Center) {
        if (checked) Icon(LineIcons.Check, null, tint = if (danger) Nb.sheet else Nb.onPrimary, modifier = Modifier.size(15.dp))
    }
}

/** Fila de opción con contenido a izquierda/derecha (`.opt`), alto mínimo 52. */
@Composable
fun OptionRow(
    title: String, modifier: Modifier = Modifier, description: String? = null, onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    ListRow(title, modifier, description, leading = leading, trailing = trailing, onClick = onClick, minHeight = 52.dp)
}

/**
 * Superficie de hoja inferior (`.sheet`): radio 28 arriba, asa 36×4, relleno 8×18×22. El modal lo aporta el llamador. Con
 * [scroll] se desplaza entera, asa y relleno incluidos (`overflow-y:auto`): el contenido llega hasta el borde.
 */
@Composable
fun SheetSurface(
    modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), scroll: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().clip(shape).background(Nb.sheet).then(if (scroll != null) Modifier.verticalScroll(scroll) else Modifier).navigationBarsPadding()
        .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp).width(36.dp).height(4.dp).background(Nb.line, RoundedCornerShape(2.dp)))
        content()
    }
}
