package app.nimbeat.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import app.nimbeat.ui.nbShadow
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.ui.ArtImage
import app.nimbeat.ui.LineIcons
import app.nimbeat.ui.Nb
import app.nimbeat.ui.NbShadows
import app.nimbeat.ui.NbType
import app.nimbeat.ui.TransportIcons
import app.nimbeat.ui.UiFont
import androidx.compose.foundation.combinedClickable

private val ButtonShape = RoundedCornerShape(22.dp)

@Composable
private fun ButtonSurface(
    text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, filled: Boolean, small: Boolean,
    icon: ImageVector?, role: Role = Role.Button, iconSize: Dp = 18.dp, onLongClick: (() -> Unit)? = null, longClickLabel: String? = null,
) {
    val h = if (small) 40.dp else 44.dp
    val radius = if (small) 20.dp else 22.dp
    val shape = RoundedCornerShape(radius)
    val surface = if (filled) Modifier.background(Nb.primary, shape)
    else Modifier.background(Nb.glass, shape).border(1.dp, Nb.line, shape)
    val fg = if (filled) Nb.onPrimary else Nb.ink
    // El borde del secundario ocupa 1 dp, como en CSS.
    val surfaceModifier = modifier.heightIn(min = h).clip(shape).then(surface)
        .then(if (onLongClick == null) Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
            else Modifier.combinedClickable(enabled = enabled, role = role, onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick))
        .padding(horizontal = (if (small) 14.dp else 18.dp) + (if (filled) 0.dp else 1.dp))
    Row(
        surfaceModifier,
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(iconSize))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = NbType.button.copy(fontSize = if (small) 13.5.sp else 14.5.sp), color = fg, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** Botón principal de la app (`.btn`): 44 de alto, radio 22, relleno 0×18, 14,5 ExtraBold. */
@Composable
fun PrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, iconSize: Dp = 18.dp,
    onLongClick: (() -> Unit)? = null, longClickLabel: String? = null,
) = ButtonSurface(text, onClick, modifier, enabled, filled = true, small = false, icon = icon, iconSize = iconSize, onLongClick = onLongClick,
    longClickLabel = longClickLabel)

/** Botón secundario de vidrio con borde `line` (`.btn.sec`). */
@Composable
fun SecondaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, iconSize: Dp = 18.dp,
) = ButtonSurface(text, onClick, modifier, enabled, filled = false, small = false, icon = icon, iconSize = iconSize)

/** Botón chico (`.btn.sm`): 40 de alto, radio 20, relleno 0×14, 13,5 ExtraBold. */
@Composable
fun SmallButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, filled: Boolean = true,
    iconSize: Dp = 18.dp,
) = ButtonSurface(text, onClick, modifier, enabled, filled = filled, small = true, icon = icon, iconSize = iconSize)

/** Enlace de texto (`.lnk`): 13,5 Bold, altura táctil 44. */
@Composable
fun TextLink(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Nb.ink, enabled: Boolean = true,
    trailing: ImageVector? = null, inset: Dp = 0.dp,
) {
    val fg = if (enabled) color else Nb.muted
    Row(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = inset),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(text, style = NbType.chip, color = fg, maxLines = 1)
        if (trailing != null) Icon(trailing, null, tint = fg, modifier = Modifier.size(16.dp))
    }
}

/**
 * Chip de Ambient (`.chip`): alto 40, radio 20, relleno 0×13, 13,5 Bold. Elegido = `primary`; el número va en
 * peso Medium al 80 %. Puede llevar punto de fuente, ícono o borde discontinuo (agregar fuente).
 */
@Composable
fun Chip(
    label: String, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit = {}, count: String? = null,
    dotColor: Color? = null, icon: ImageVector? = null, dashed: Boolean = false, enabled: Boolean = true, trailing: ImageVector? = null,
    iconSize: Dp = 16.dp, gap: Dp = 6.dp,
) {
    val shape = RoundedCornerShape(20.dp)
    val bg = if (selected) Nb.primary else if (dashed) Color.Transparent else Nb.glass
    val fg = if (selected) Nb.onPrimary else if (dashed) Nb.muted else Nb.ink
    val border = when {
        dashed -> Modifier.drawBehind {
            drawRoundRect(color = Nb.muted, cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(
                width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
        }
        selected -> Modifier.border(1.dp, Nb.primary, shape)
        else -> Modifier.border(1.dp, Nb.glassLine, shape)
    }
    Row(
        modifier.heightIn(min = 40.dp).clip(shape).background(bg, shape).then(border)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        // Con borde discontinuo el punto también lo es (`.chip.off .dot`): la fuente no está respondiendo.
        if (dotColor != null) Box(Modifier.size(9.dp).then(if (dashed) Modifier.drawBehind {
            drawCircle(color = fg, radius = (size.minDimension - 1.5.dp.toPx()) / 2, style = Stroke(
                width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.dp.toPx()))))
        } else Modifier.background(dotColor, CircleShape)))
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(iconSize))
        Text(label, style = NbType.chip, color = fg, maxLines = 1, softWrap = false)
        if (count != null) Text(count, style = NbType.chip.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = .8f), maxLines = 1)
        if (trailing != null) Icon(trailing, null, tint = fg, modifier = Modifier.size(14.dp))
    }
}

/**
 * Fila horizontal desplazable de chips (`.chips`): separación 6 y relleno vertical 2. [horizontal] es el margen de los
 * lados dentro del desplazamiento, para las filas que llegan a los bordes de la pantalla.
 */
@Composable
fun SourceChips(
    modifier: Modifier = Modifier, state: ScrollState = rememberScrollState(), horizontal: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier.fillMaxWidth().horizontalScroll(state).padding(horizontal = horizontal, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

/**
 * Pestañas o segmentado en píldora (`.tabs`, `.seg`): contenedor 24, relleno 4, opciones de 40 y radio 20. Cada opción
 * mide su texto más [tabPadding] a cada lado y lo que sobra se reparte por igual (`flex: 1 0 auto`); si no entran, se
 * desplazan.
 */
@Composable
fun SegmentedPill(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, tabPadding: Dp = 12.dp,
    textStyle: TextStyle = NbType.chip, enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(24.dp)
    BoxWithConstraints(modifier.clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(1.dp)) {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val scroll = rememberScrollState()
        // Si las pestañas no caben (idiomas largos), la fila se desplaza sola hasta la elegida. Solo la fila: un
        // «bringIntoView» también movería la lista que la contiene.
        var chosen by remember { mutableStateOf(0 to 0) }
        LaunchedEffect(chosen, scroll.maxValue, scroll.viewportSize) {
            val (start, end) = chosen
            if (scroll.maxValue > 0 && scroll.maxValue < Int.MAX_VALUE) when {
                start < scroll.value -> scroll.animateScrollTo(start)
                end > scroll.value + scroll.viewportSize -> scroll.animateScrollTo(end - scroll.viewportSize)
            }
        }
        Layout(
            modifier = Modifier.horizontalScroll(scroll).padding(4.dp),
            content = {
                options.forEachIndexed { i, label ->
                    val on = i == selected
                    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Nb.primary else Color.Transparent)
                        .selectable(selected = on, enabled = enabled, role = Role.Tab, onClick = { onSelect(i) }).padding(horizontal = tabPadding),
                        contentAlignment = Alignment.Center) {
                        Text(label, style = textStyle, color = (if (on) Nb.onPrimary else Nb.muted).let { if (enabled) it else it.copy(alpha = .6f) },
                            maxLines = 1, softWrap = false)
                    }
                }
            },
        ) { measurables, _ ->
            val gap = 2.dp.roundToPx()
            val height = 40.dp.roundToPx()
            val natural = measurables.map { it.maxIntrinsicWidth(height) }
            val gaps = gap * (measurables.size - 1).coerceAtLeast(0)
            val spare = (width - 8.dp.roundToPx() - natural.sum() - gaps).coerceAtLeast(0)
            val placeables = measurables.mapIndexed { i, m ->
                val extra = spare / measurables.size + if (i < spare % measurables.size) 1 else 0
                m.measure(Constraints.fixed(natural[i] + extra, height))
            }
            layout(placeables.sumOf { it.width } + gaps, height) {
                // La elegida con los 4 de relleno a cada lado.
                placeables.getOrNull(selected)?.let { p ->
                    val start = placeables.take(selected).sumOf { it.width + gap }
                    chosen = start to start + p.width + 8.dp.roundToPx()
                }
                var x = 0
                placeables.forEach { it.place(x, 0); x += it.width + gap }
            }
        }
    }
}

/**
 * Campo de búsqueda de vidrio (`.field`): alto 48, radio 24, lupa 20 y borrar con ×. Con [form] es uno más de un formulario:
 * con el foco, el borde pasa a tinta y se mantiene a la vista sobre el teclado, como [FormField].
 */
@Composable
fun SearchField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "",
    focusRequester: FocusRequester? = null, clearLabel: String = "Clear search", iconSize: Dp = 20.dp, endPadding: Dp = 3.dp,
    form: Boolean = false,
) {
    val shape = RoundedCornerShape(24.dp)
    var focused by remember { mutableStateOf(false) }
    val field = if (form) modifier.fillMaxWidth().inViewAboveKeyboard(focused) else modifier.fillMaxWidth()
    Row(field.height(48.dp).clip(shape).background(Nb.glass, shape).border(1.dp, if (form && focused) Nb.ink else Nb.glassLine, shape)
        .padding(start = 15.dp, end = endPadding), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(LineIcons.Search, null, tint = Nb.muted, modifier = Modifier.size(iconSize))
        BasicTextField(value, onValueChange, modifier = Modifier.weight(1f).then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(if (form) Modifier.onFocusChanged { focused = it.isFocused } else Modifier),
            singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 16.sp, lineHeight = 22.sp, color = Nb.ink),
            cursorBrush = SolidColor(Nb.accent), decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, style = NbType.body.copy(fontSize = 16.sp), color = Nb.muted, maxLines = 1)
                    inner()
                }
            })
        if (value.isNotEmpty()) Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = { onValueChange("") })
            .semantics { contentDescription = clearLabel }, contentAlignment = Alignment.Center) {
            Icon(LineIcons.Close, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Campo de formulario (`.field`): alto 48, radio 24, ícono de 18 en tinta y texto de 16; con el foco, el borde pasa a
 * tinta. [label] lo nombra para TalkBack y [placeholder] es lo que se ve vacío. Con [onGo], la tecla del teclado termina
 * el formulario; sin él, pasa al campo siguiente. Con el teclado abierto se mantiene a la vista dentro de lo que lo contiene.
 * [prose] es para lo que se escribe con palabras (un nombre) y no direcciones o claves: el teclado corrige y sugiere.
 */
@Composable
fun FormField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = label,
    icon: ImageVector? = null, password: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text, readOnly: Boolean = false,
    focusRequester: FocusRequester? = null, onGo: (() -> Unit)? = null, prose: Boolean = false,
) {
    val shape = RoundedCornerShape(24.dp)
    var focused by remember { mutableStateOf(false) }
    val big = password && value.isNotEmpty()
    Row(modifier.fillMaxWidth().inViewAboveKeyboard(focused).height(48.dp).clip(shape).background(Nb.glass, shape)
        .border(1.dp, if (focused) Nb.ink else Nb.glassLine, shape).padding(start = 15.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Icon(icon, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        BasicTextField(value, onValueChange, singleLine = true, readOnly = readOnly,
            textStyle = TextStyle(fontFamily = UiFont, fontSize = if (big) 18.sp else 16.sp, lineHeight = 22.sp, color = Nb.ink, letterSpacing = if (big) 2.sp else 0.sp),
            cursorBrush = SolidColor(Nb.accent), visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, autoCorrectEnabled = prose,
                imeAction = if (onGo != null) ImeAction.Go else ImeAction.Next),
            keyboardActions = KeyboardActions(onGo = { onGo?.invoke() }),
            modifier = Modifier.weight(1f).then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, style = NbType.body.copy(fontSize = 16.sp), color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            })
    }
}

/**
 * Campo de varias líneas (`.area`): radio 22, relleno 12×16, texto de 15 y alto mínimo [minHeight]; crece con lo escrito. Lo
 * demás, como [FormField].
 */
@Composable
fun FormArea(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = label, minHeight: Dp = 74.dp) {
    val shape = RoundedCornerShape(22.dp)
    var focused by remember { mutableStateOf(false) }
    val style = NbType.body.copy(lineHeight = 22.5.sp, color = Nb.ink)
    BasicTextField(value, onValueChange, textStyle = style, cursorBrush = SolidColor(Nb.accent),
        modifier = modifier.fillMaxWidth().inViewAboveKeyboard(focused).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape).background(Nb.glass, shape)
                .border(1.dp, if (focused) Nb.ink else Nb.glassLine, shape).padding(horizontal = 17.dp, vertical = 13.dp)) {
                if (value.isEmpty()) Text(placeholder, style = style, color = Nb.muted)
                inner()
            }
        })
}

/** Con el foco y el teclado abierto, lleva el campo a la vista dentro de lo que lo contiene. */
@Composable
private fun Modifier.inViewAboveKeyboard(focused: Boolean): Modifier {
    val bring = remember { BringIntoViewRequester() }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(focused) {
        if (focused) snapshotFlow { ime.getBottom(density) }.collectLatest {
            if (it > 0) { repeat(2) { withFrameNanos { } }; bring.bringIntoView() }   // después de que la hoja se acomode
        }
    }
    return bringIntoViewRequester(bring)
}

/** Insignia de calidad (`.q`): abajo-izquierda, 11 ExtraBold blanco sobre #140E12 al 72 %, radio 8, relleno 2×7. */
@Composable
fun QualityBadge(text: String, modifier: Modifier = Modifier) {
    Text(text, style = NbType.badge, color = Color.White, maxLines = 1,
        modifier = modifier.background(Color(0xFF140E12).copy(alpha = .72f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
}

/** Puntos de color de las copias (`.copies`): 7 dp, separación 3. */
@Composable
fun CopyDots(colors: List<Color>, modifier: Modifier = Modifier, label: String? = null) {
    Row(modifier.then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { Box(Modifier.size(7.dp).background(it, CircleShape)) }
    }
}

/** Botón de reproducir sobre una portada (`.pbtn`): 44, blanco al 92 %, con sombra. */
@Composable
private fun CoverPlayButton(title: String, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(8.dp).size(44.dp).nbShadow(NbShadows.play, CircleShape).clip(CircleShape)
        .background(Color.White.copy(alpha = .92f)).clickable(role = Role.Button, onClick = onPlay),
        contentAlignment = Alignment.Center) {
        Icon(TransportIcons.Play, stringResource(R.string.play_item, title), tint = Color(0xFF1B1418), modifier = Modifier.size(18.dp))
    }
}

/** Álbum de un estante de Inicio (`.shelf > *`): portada de 120 sin sombra, con su botón de reproducir. */
@Composable
fun ShelfTile(artPath: String?, title: String, subtitle: String, onClick: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(120.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(120.dp)) {
            ArtImage(artPath, Modifier.matchParentSize(), corner = 16.dp)
            CoverPlayButton(title, onPlay, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.heightIn(min = 44.dp).padding(top = 4.dp)) {
            Text(title, style = NbType.shelfTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = NbType.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Portada de álbum en cuadrícula (`.alb`): radio 16 con sombra, insignia abajo-izquierda, título 14 y detalle 12,5. */
@Composable
fun CoverTile(
    artPath: String?, title: String, modifier: Modifier = Modifier, subtitle: String? = null, coverSize: Dp = 120.dp,
    badge: String? = null, showPlay: Boolean = false, onClick: (() -> Unit)? = null, onPlay: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.width(coverSize).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(coverSize).nbShadow(NbShadows.tile, shape).clip(shape)) {
            ArtImage(artPath, Modifier.matchParentSize(), corner = 16.dp)
            if (badge != null) QualityBadge(badge, Modifier.align(Alignment.BottomStart).padding(8.dp))
            if (showPlay) CoverPlayButton(title, onPlay ?: {}, Modifier.align(Alignment.BottomEnd))
        }
        Text(title, style = NbType.coverTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        if (subtitle != null) Text(subtitle, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        footer?.invoke()
    }
}

enum class StatusTone { Ok, Warn, Scan, Bad }

/** Línea de estado (`.status`): punto de 8 y texto de 13,5 SemiBold. Mientras se actualiza, el punto late (1,4 s). */
@Composable
fun StatusLine(
    text: String, modifier: Modifier = Modifier, tone: StatusTone = StatusTone.Ok, style: TextStyle = NbType.status, maxLines: Int = Int.MAX_VALUE,
) {
    val dot = when (tone) { StatusTone.Ok -> Nb.good; StatusTone.Warn -> Nb.warn; StatusTone.Scan -> Nb.ink; StatusTone.Bad -> Nb.danger }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(8.dp).then(if (tone == StatusTone.Scan) Modifier.pulse() else Modifier).background(dot, CircleShape))
        Text(text, style = style, color = Nb.muted, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** `nbpulse`: la opacidad baja a 0,25 y vuelve. Se queda quieto con «reducir movimiento». */
@Composable
private fun Modifier.pulse(): Modifier {
    val context = LocalContext.current
    if (remember(context) { reduceMotion(context) }) return this
    val alpha by rememberInfiniteTransition(label = "status-pulse").animateFloat(1f, 0.25f,
        infiniteRepeatable(tween(700, easing = EaseInOut), RepeatMode.Reverse), label = "status-pulse-alpha")
    return graphicsLayer { this.alpha = alpha }
}

enum class PillTone { Ok, Warn, Bad, Neutral }

/** Píldora compacta (`.pill`): 12 ExtraBold, relleno 4×10, radio 12. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, tone: PillTone = PillTone.Ok) {
    val fg = when (tone) { PillTone.Ok -> Nb.good; PillTone.Warn -> Nb.warn; PillTone.Bad -> Nb.danger; PillTone.Neutral -> Nb.muted }
    val bg = when (tone) { PillTone.Ok -> Nb.okBg; PillTone.Warn -> Nb.warnBg; PillTone.Bad -> Nb.badBg; PillTone.Neutral -> Nb.chip }
    Text(text, color = fg, style = NbType.pill, maxLines = 1,
        modifier = modifier.background(bg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
}
