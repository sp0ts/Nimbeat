package app.nimbeat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.ToggleTrack

// Las filas y hojas de las páginas de Ajustes (`setRow` y `SH.ssel`, D-272).

/**
 * Una fila de ajustes que abre algo (`.li`): título, una línea con la explicación corta ([note]) y el valor de ahora
 * ([value], en negrita), y la flecha. [state] es lo que dice el lector de pantalla si la fila despliega algo. Con [onClick] null solo informa;
 * con [enabled] false además va atenuada. [padding] es el de arriba y abajo: 8 en las que llevan una explicación larga. [action] es un
 * enlace en vez de la flecha.
 */
@Composable
internal fun SettingRow(
    title: String, note: String? = null, value: String? = null, first: Boolean = false, enabled: Boolean = true,
    end: ImageVector = LineIcons.Chevron, state: String? = null, padding: Dp = 4.dp, action: String? = null, onClick: (() -> Unit)?,
) {
    if (!first) GroupDivider()
    val tap = if (onClick != null && enabled) Modifier.clickable(role = Role.Button, onClick = onClick).semantics { if (state != null) stateDescription = state }
        else Modifier.semantics(mergeDescendants = true) { if (!enabled) disabled() }
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 56.dp else 55.dp).then(tap).padding(vertical = padding),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingText(title, note, value, enabled, Modifier.weight(1f))
        if (action != null) Text(action, style = NbType.chip, color = Nb.ink)
        else if (onClick != null && enabled) Icon(end, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingText(title: String, note: String?, value: String?, enabled: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = NbType.rowTitle, color = if (enabled) Nb.ink else Nb.muted)
        val ink = if (enabled) Nb.ink else Nb.muted
        // Con el valor, la línea mide como la del título: en el CSS el `b` de adentro también es de 14,5.
        if (value != null) Text(buildAnnotatedString {
            if (note != null) append("$note · ")
            withStyle(SpanStyle(fontSize = NbType.rowTitle.fontSize, fontWeight = FontWeight.Bold, color = ink)) { append(value) }
        }, style = NbType.secondary.copy(lineHeight = NbType.rowTitle.fontSize * 1.5f).tabular())
        else if (note != null) Text(note, style = NbType.secondary.tabular())
    }
}

/**
 * Una fila con interruptor (`.li[role=switch]`): tocarla lo cambia. Con [info], el botón «i» de 44 antes del interruptor
 * abre una hoja con la explicación completa (D-172), sin mover el interruptor de su columna.
 */
@Composable
internal fun SettingSwitch(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, note: String? = null, first: Boolean = false,
    enabled: Boolean = true, info: String? = null,
) {
    val sheets = LocalSheets.current
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 56.dp else 55.dp)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingText(title, note, null, enabled, Modifier.weight(1f).padding(end = if (info == null) 12.dp else 4.dp))
        if (info != null) {
            val about = str(R.string.settings_about_x, title)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { sheets.show { InfoSheet(title, info) } }
                .semantics { contentDescription = about }, contentAlignment = Alignment.Center) {
                Icon(LineIcons.Info, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
            }
        }
        ToggleTrack(checked, enabled)
    }
}

/** Una fila que hace algo (`.li`), con el ícono en su cuadro (`.ico`) y la flecha si abre otra cosa; [danger], en rojo. */
@Composable
internal fun ActionRow(
    title: String, onClick: () -> Unit, note: String? = null, icon: ImageVector? = null, first: Boolean = false,
    chevron: Boolean = false, danger: Boolean = false,
) {
    if (!first) GroupDivider()
    val fg = if (danger) Nb.danger else Nb.ink
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 56.dp else 55.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) RowIcon(icon, tint = fg, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = fg)
            if (note != null) Text(note, style = NbType.secondary.tabular())
        }
        if (chevron) Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

/**
 * Opciones en píldora (`.tabs`) que tratan de caber enteras: si no entran con los 12 del CSS, primero se juntan un poco,
 * después usan sus nombres cortos ([short]) y, si ni así, la fila se desplaza.
 */
@Composable
internal fun OptionTabs(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, short: List<String> = options, enabled: Boolean = true,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        /** El relleno a cada lado con el que entran todas, hasta 12. */
        fun room(names: List<String>): Dp = with(density) {
            val text = names.sumOf { measurer.measure(it, NbType.chip, softWrap = false, maxLines = 1).size.width + 1 }
            ((maxWidth - 10.dp - 2.dp * (names.size - 1) - text.toDp()) / (names.size * 2)).coerceAtMost(12.dp)
        }
        val (names, padding) = listOf(options, short).map { it to room(it) }.firstOrNull { it.second >= 6.dp } ?: (short to 12.dp)
        SegmentedPill(names, selected, { if (it != selected) onSelect(it) }, tabPadding = padding, enabled = enabled)
    }
}

/** Una opción de [ChoiceSheet]: su nombre y qué hace. */
internal class Choice(val label: String, val note: String? = null)

/** Hoja para elegir un valor (`SH.ssel`): título, explicación y las opciones con círculo. Elegir lo aplica y cierra. */
@Composable
internal fun ChoiceSheet(title: String, options: List<Choice>, selected: Int, body: String? = null, foot: String? = null, onPick: (Int) -> Unit) {
    val sheets = LocalSheets.current
    SheetTitle(title)
    if (body != null) SheetText(body)
    Choices(options, selected) { onPick(it); sheets.close() }
    if (foot != null) SheetText(foot)
}

/** Las opciones con círculo de una hoja, sin separación entre ellas. */
@Composable
internal fun Choices(options: List<Choice>, selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.selectableGroup()) {
        options.forEachIndexed { i, o ->
            // `.opt`: 52 en total; con explicación, 4 de aire arriba y abajo por si ocupa varias líneas.
            if (o.note == null) RadioRow(o.label, i == selected, { onPick(i) })
            else RadioRow(o.label, i == selected, { onPick(i) }, Modifier.padding(vertical = 4.dp), o.note, minHeight = 44.dp)
        }
    }
}

/** Texto explicativo de una hoja (`p.sub`). */
@Composable
internal fun SheetText(text: String) = Text(text, style = NbType.sub)

/** Hoja que solo explica. */
@Composable
internal fun InfoSheet(title: String, body: String) {
    SheetTitle(title)
    SheetText(body)
}

/** Un dato con su valor a la derecha, dentro de una hoja. */
@Composable
internal fun SheetFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = NbType.sub, modifier = Modifier.weight(1f))
        Text(value, style = NbType.sub.tabular().copy(fontWeight = FontWeight.Bold, color = Nb.ink))
    }
}

/** Hoja de confirmación de algo que no se puede deshacer: qué pasa, la acción (en rojo si borra) y «Cancelar». */
@Composable
internal fun ConfirmSheet(title: String, body: String, action: String, danger: Boolean = true, onConfirm: () -> Unit) {
    val sheets = LocalSheets.current
    SheetTitle(title)
    SheetText(body)
    Column {
        SheetOption(action, { sheets.close(); onConfirm() }, if (danger) LineIcons.Trash else LineIcons.Check, danger = danger)
        SheetOption(str(R.string.cancel), { sheets.close() }, LineIcons.Close)
    }
}
