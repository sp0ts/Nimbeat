package app.nimbeat.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import app.nimbeat.ui.FitText
import app.nimbeat.ui.nbShadow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import app.nimbeat.ui.nbGlass
import app.nimbeat.ui.tabular
import kotlin.math.roundToInt

/** Chip de salida del mini (`.och`): 44 de alto, radio 22, borde `line`, vidrio, ícono 16, nombre 12,5 ExtraBold y punto de 7. */
@Composable
fun OutputChip(
    icon: ImageVector, name: String, qualityColor: Color, modifier: Modifier = Modifier, onClick: () -> Unit = {},
    contentDescription: String = name,
) {
    val shape = RoundedCornerShape(22.dp)
    Row(modifier.height(44.dp).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.line, shape)
        .clickable(role = Role.Button, onClick = onClick).semantics { this.contentDescription = contentDescription }
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = Nb.ink, modifier = Modifier.size(16.dp))
        Text(name, style = NbType.chip.copy(fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold), color = Nb.ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 82.dp))
        Box(Modifier.size(7.dp).background(qualityColor, CircleShape))
    }
}

/** Línea de progreso del mini (`.prog`): 2 dp, radio 1, pista `line`, avance `ink`. */
@Composable
fun MiniProgress(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(2.dp).clip(RoundedCornerShape(1.dp)).background(Nb.line)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(Nb.ink))
    }
}

/**
 * Minirreproductor (`.mini`): vidrio 24, relleno 7, sombra, portada 42 radio 12, título 14, artista 12,5, chip de
 * salida de 44, play/pausa circular de 44 y progreso de 2. Ocupa todo el ancho que le da el llamador.
 */
@Composable
fun MiniPlayer(
    artPath: String?, title: String, artist: String, progress: Float, outputIcon: ImageVector, outputName: String,
    qualityColor: Color, playing: Boolean, onTogglePlay: () -> Unit, onClick: () -> Unit, onOutputClick: () -> Unit,
    outputDescription: String = outputName, modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.fillMaxWidth().nbShadow(NbShadows.mini, shape).clip(shape).nbGlass(shape)) {
        Row(Modifier.fillMaxWidth().padding(7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArtImage(artPath, Modifier.size(42.dp), corner = 12.dp, px = 200)
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artist, style = NbType.secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            OutputChip(outputIcon, outputName, qualityColor, onClick = onOutputClick, contentDescription = outputDescription)
            Box(Modifier.size(44.dp).clip(CircleShape).background(Nb.primary)
                .clickable(role = Role.Button, onClick = onTogglePlay), contentAlignment = Alignment.Center) {
                Icon(if (playing) TransportIcons.Pause else TransportIcons.Play, if (playing) "Pause" else "Play", tint = Nb.onPrimary,
                    modifier = Modifier.size(18.dp))
            }
        }
        MiniProgress(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp))
    }
}

/** Un destino de la barra o riel. */
data class NavItem(val label: String, val icon: ImageVector)

@Composable
private fun NavButton(item: NavItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier, rail: Boolean) {
    val fontScale = LocalDensity.current.fontScale
    val shape = RoundedCornerShape(if (rail) 20.dp else 26.dp)
    val contentColor by animateColorAsState(if (selected) Nb.onPrimary else Nb.muted, tween(200), label = "nav-text")
    val fill by animateColorAsState(if (selected) Nb.primary else Nb.primary.copy(alpha = 0f), tween(200), label = "nav-fill")
    Box(modifier.height(if (rail) 64.dp else 52.dp).clip(shape).background(fill)
        .selectable(selected = selected, role = Role.Tab, onClick = onClick).semantics { contentDescription = item.label },
        contentAlignment = Alignment.Center) {
        if (rail) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(item.icon, null, tint = contentColor, modifier = Modifier.size(20.dp))
                // Con la letra del sistema más grande, «Biblioteca» no entra en los 66 del botón: se achica en vez de cortarse.
                FitText(item.label, 12.sp, contentColor, FontWeight.ExtraBold, min = 5.sp, modifier = Modifier.padding(vertical = 1.dp))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(item.icon, null, tint = contentColor, modifier = Modifier.size(20.dp))
                if (selected && fontScale <= 1.3f) Text(item.label, style = NbType.navLabel, color = contentColor, maxLines = 1)
            }
        }
    }
}

/**
 * Barra inferior en píldora (`.nav`): radio 32, relleno 5, botón de 52; elegido relleno `primary` con nombre. Los botones
 * miden lo mismo, salvo que el nombre del elegido no entre («Biblioteca» en 360 dp): ese toma lo que necesita y los demás
 * se reparten el resto.
 */
@Composable
fun PillNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(32.dp)
    Layout(
        content = { items.forEachIndexed { i, item -> NavButton(item, i == selected, { onSelect(i) }, Modifier, rail = false) } },
        modifier = modifier.fillMaxWidth().nbShadow(NbShadows.bar, shape).clip(shape).nbGlass(shape).padding(5.dp),
    ) { buttons, constraints ->
        val height = 52.dp.roundToPx()
        val free = (constraints.maxWidth - 4.dp.roundToPx() * (buttons.size - 1)).toFloat()
        val share = free / buttons.size
        val name = buttons.getOrNull(selected)?.maxIntrinsicWidth(height) ?: 0
        val wide = if (name <= share || buttons.size < 2) share else (name + 24.dp.toPx()).coerceAtMost(free)
        val rest = if (wide == share) share else (free - wide) / (buttons.size - 1)
        var x = 0f
        val placed = buttons.mapIndexed { i, button ->
            val from = x.roundToInt()
            x += if (i == selected) wide else rest
            val placeable = button.measure(Constraints.fixed(x.roundToInt() - from, height))
            x += 4.dp.roundToPx()
            from to placeable
        }
        layout(constraints.maxWidth, height) { placed.forEach { (at, button) -> button.placeRelative(at, 0) } }
    }
}

/** Riel lateral (`.nav` a ≥ 700 dp): 84 de ancho, radio 28, relleno 8, botones de 64 con nombre. */
@Composable
fun NavRail(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    // Si no caben los cuatro (ventana muy baja), se desplaza.
    Column(modifier.width(84.dp).nbShadow(NbShadows.bar, shape).clip(shape).nbGlass(shape).verticalScroll(rememberScrollState()).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items.forEachIndexed { i, item -> NavButton(item, i == selected, { onSelect(i) }, Modifier.fillMaxWidth(), rail = true) }
    }
}

/**
 * Franja de calidad de Reproduciendo (`.strip`): radio 16, relleno 8×12 y borde de 1. Arriba, los pasos de la ruta como
 * puntos unidos (el dibujo de 280×16 del prototipo, centrado a 14 de alto); los de [changed], que cambian el sonido, con
 * anillo del color [color]. Debajo, el nivel y qué pasó; y el formato ([detail]) con los kbps ([rate]).
 */
@Composable
fun QualityStrip(
    level: String, summary: String, detail: String, modifier: Modifier = Modifier, color: Color = Nb.good,
    dots: Int = 6, onClick: (() -> Unit)? = null, onClickLabel: String? = null,
    rate: String = "", changed: Set<Int> = emptySet(), ink: Color = Nb.ink, muted: Color = Nb.muted,
    glass: Color = Nb.glass, glassLine: Color = Nb.glassLine,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(glass, shape).border(1.dp, glassLine, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier)
        .padding(horizontal = 13.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val k = minOf(size.width / 280.dp.toPx(), size.height / 16.dp.toPx()) * density
            val left = (size.width - 280f * k) / 2f
            val cy = 8f * k
            val steps = dots.coerceAtLeast(1)
            fun x(i: Int) = left + k * (if (steps == 1) 140f else 20f + i * 240f / (steps - 1))
            if (steps > 1) drawLine(ink.copy(alpha = .4f), Offset(x(0), cy), Offset(x(steps - 1), cy), 1.5f * k)
            repeat(steps) { i ->
                if (i in changed) {
                    drawCircle(color, 6.5f * k, Offset(x(i), cy), style = Stroke(1.5f * k))
                    drawCircle(color, 4f * k, Offset(x(i), cy))
                } else drawCircle(ink, 4.5f * k, Offset(x(i), cy))
            }
        }
        val line = NbType.body.copy(fontSize = 12.5.sp).tabular()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(level, style = line, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary, style = line, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        val small = NbType.body.copy(fontSize = 12.sp).tabular()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(detail, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (rate.isNotEmpty()) Text(rate, style = small, color = muted, maxLines = 1)
        }
    }
}

/** Controles de transporte (`.tr`): pausa central de 72, laterales de 52; los activos, sobre gris al 22 %. */
@Composable
fun Transport(
    playing: Boolean, shuffle: Boolean, repeat: Boolean, onShuffle: () -> Unit, onPrevious: () -> Unit,
    onPlayPause: () -> Unit, onNext: () -> Unit, onRepeat: () -> Unit, modifier: Modifier = Modifier,
    repeatOne: Boolean = false, ink: Color = Nb.ink, onInk: Color = Nb.onPrimary,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TransportButton(LineIcons.Shuffle, "Shuffle", onShuffle, ink, 20.dp, active = shuffle)
        TransportButton(TransportIcons.Previous, "Previous", onPrevious, ink, 26.dp)
        Box(Modifier.size(72.dp).clip(CircleShape).background(ink).clickable(role = Role.Button, onClick = onPlayPause),
            contentAlignment = Alignment.Center) {
            Icon(if (playing) TransportIcons.Pause else TransportIcons.Play, if (playing) "Pause" else "Play", tint = onInk,
                modifier = Modifier.size(28.dp))
        }
        TransportButton(TransportIcons.Next, "Next", onNext, ink, 26.dp)
        TransportButton(LineIcons.Repeat, "Repeat", onRepeat, ink, 20.dp, active = repeat, badge = if (repeatOne) "1" else null)
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector, label: String, onClick: () -> Unit, ink: Color, iconSize: Dp, active: Boolean = false, badge: String? = null,
) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(if (active) Color(0x387F7F7F) else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = ink, modifier = Modifier.size(iconSize))
        if (badge != null) Text(badge, style = NbType.body.copy(fontSize = 10.sp), fontWeight = FontWeight.ExtraBold, color = ink,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp))
    }
}

/** Fila de píldoras de Reproduciendo (`.prow`): 48 de alto, radio 24, separación 8. */
@Composable
fun PlayerTabs(labels: List<String>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
               icons: Map<Int, ImageVector> = emptyMap(), equalWidth: Boolean = false,
               ink: Color = Nb.ink, onInk: Color = Nb.onPrimary, glass: Color = Nb.glass, glassLine: Color = Nb.glassLine) {
    val outer = if (equalWidth) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    Row(modifier.then(outer), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            val weight = if (equalWidth) Modifier.weight(1f) else Modifier
            Row(weight.height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) ink else glass)
                .border(1.dp, if (on) ink else glassLine, RoundedCornerShape(24.dp))
                .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                icons[i]?.let { Icon(it, null, tint = if (on) onInk else ink, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(label, style = NbType.chip.copy(fontWeight = FontWeight.ExtraBold), color = if (on) onInk else ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
