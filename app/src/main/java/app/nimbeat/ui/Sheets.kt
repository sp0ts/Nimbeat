package app.nimbeat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.ui.components.SheetSurface
import app.nimbeat.ui.components.Snackbar
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

/**
 * Las hojas de abajo (`st.sheet` del prototipo): una a la vez, sobre toda la pantalla (barra de estado, menú y mini
 * incluidos). Las abre cualquier pantalla y las dibuja [SheetOverlay] en la raíz; abrir otra reemplaza la que había.
 */
internal class Sheets {
    var content by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null); private set
    var snack by mutableStateOf<Snack?>(null)

    private var onClose: (() -> Unit)? = null

    val open get() = content != null

    /** Abre [sheet]; [onClose] avisa cuando deja de estar (se cerró o la reemplazó otra). */
    fun show(onClose: (() -> Unit)? = null, sheet: @Composable ColumnScope.() -> Unit) {
        val previous = this.onClose.takeIf { content !== sheet }
        content = sheet
        this.onClose = onClose
        previous?.invoke()
    }

    fun close() {
        content = null
        val closed = onClose
        onClose = null
        closed?.invoke()
    }

    /** Cierra solo si la que está abierta es [sheet]. */
    fun dismiss(sheet: @Composable ColumnScope.() -> Unit) { if (content === sheet) close() }
}

/** Aviso breve (`.snack`) con «Deshacer» si [undo] no es null. */
internal class Snack(val text: String, val undo: (() -> Unit)? = null)

internal val LocalSheets = staticCompositionLocalOf { Sheets() }

private val VEIL = Color(0x6B140E12)
/** Lo que dura un aviso en pantalla (`snack()`). */
private const val SNACK_MS = 4200L

/** El velo y la hoja abierta (`.veil` y `.sheet`): abajo a todo el ancho; desde 700 dp, de 420 en la esquina. */
@Composable
internal fun SheetOverlay(sheets: Sheets) {
    val content = sheets.content ?: return
    BackHandler { sheets.close() }
    val focus = LocalFocusManager.current
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { focus.clearFocus(); fade.animateTo(1f, tween(200)) }   // sin foco, el teclado de Buscar no tapa la hoja
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        val tallest = maxHeight * 0.86f
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(VEIL)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = str(R.string.close)) { sheets.close() }
            .semantics { contentDescription = str(R.string.close) })
        key(content) {
            val rise = remember { Animatable(0f) }
            LaunchedEffect(Unit) { rise.animateTo(1f, tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) }
            val shape = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            val place = if (wide) Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 16.dp).width(420.dp)
            else Modifier.align(Alignment.BottomCenter)
            // Sin capa aparte: con ella la sombra saldría recortada mientras aparece.
            SheetSurface(place.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = rise.value
                translationY = (1f - rise.value) * 40.dp.toPx()
            }.nbShadow(NbShadows.sheet, shape).heightIn(max = tallest).pointerInput(Unit) { detectTapGestures { } }.testTag("sheet"), shape, rememberScrollState(), content)
        }
    }
}

/**
 * El aviso de abajo: 150 sobre el borde (encima del mini y del menú), 86 con Reproduciendo abierto ([player]) o 16 si
 * hay una hoja; se va solo.
 */
@Composable
internal fun BoxScope.SnackOverlay(sheets: Sheets, player: Boolean = false) {
    val snack = sheets.snack ?: return
    LaunchedEffect(snack) { delay(SNACK_MS); if (sheets.snack === snack) sheets.snack = null }
    key(snack) {
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(220)) }
        Snackbar(snack.text, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = if (sheets.open) 16.dp else if (player) 86.dp else 150.dp)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = rise.value
                translationY = (1f - rise.value) * 40.dp.toPx()
            }.semantics { liveRegion = LiveRegionMode.Polite },
            actionLabel = snack.undo?.let { str(R.string.undo) }, onAction = snack.undo?.let { undo -> { sheets.snack = null; undo() } })
    }
}

/** Título de una hoja (`h3.t`). */
@Composable
internal fun SheetTitle(text: String) = Text(text, style = NbType.section, color = Nb.ink, modifier = Modifier.semantics { heading() })

/**
 * Fila de una hoja (`.opt`): alto mínimo 52, ícono de 20 y texto de 15, separados 12. Con [onClick] null solo informa
 * («Ya está en este teléfono») y va atenuada.
 */
@Composable
internal fun SheetOption(
    title: String, onClick: (() -> Unit)?, icon: ImageVector? = null, description: String? = null, danger: Boolean = false,
    trailing: ImageVector? = null,
) {
    val color = when { onClick == null -> Nb.muted; danger -> Nb.danger; else -> Nb.ink }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = color)
            if (description != null) Text(description, style = NbType.secondary)
        }
        if (trailing != null) Icon(trailing, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

/** Al final de una hoja con un campo: deja libre el alto del teclado, para que no tape lo que va debajo del campo. */
@Composable
internal fun KeyboardSpace() {
    val hidden = WindowInsets.ime.asPaddingValues().calculateBottomPadding() - WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (hidden > 0.dp) Spacer(Modifier.height(hidden))
}

/** Tarjeta en fila dentro de una hoja (`.card.row` con relleno y separación de 12). [modifier] va dentro de su forma (p. ej. tocarla). */
@Composable
internal fun SheetCardRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).then(modifier).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
