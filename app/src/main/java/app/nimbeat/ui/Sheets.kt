package app.nimbeat.ui

import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.selection.toggleable
import app.nimbeat.ui.components.ToggleTrack
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

/**
 * Las hojas de abajo (`st.sheet` del prototipo): una a la vez, sobre toda la pantalla (barra de estado, menú y mini
 * incluidos). Las abre cualquier pantalla y las dibuja [SheetOverlay] en la raíz; abrir otra reemplaza la que había.
 */
internal class Sheets(
    /** Lo escrito en «Conectar un servidor» y «Carpeta de red» cuando se cierran a medias. */
    val drafts: ConnectDrafts = ConnectDrafts(),
) {
    var content by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null); private set
    var snack by mutableStateOf<Snack?>(null)
    /** La hoja abierta tiene campos: el teclado la sube en vez de taparla. */
    var aboveKeyboard by mutableStateOf(false); private set

    private var onClose: (() -> Unit)? = null

    val open get() = content != null

    /**
     * Abre [sheet]; [onClose] avisa cuando deja de estar (se cerró o la reemplazó otra). Con [aboveKeyboard], el teclado
     * la sube y se ve su final, con los botones: entonces no lleva [KeyboardSpace].
     */
    fun show(onClose: (() -> Unit)? = null, aboveKeyboard: Boolean = false, sheet: @Composable ColumnScope.() -> Unit) {
        val previous = this.onClose.takeIf { content !== sheet }
        content = sheet
        this.aboveKeyboard = aboveKeyboard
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

/** El lugar de la hoja abierta: su alto máximo y lo que la barra del sistema ocupa abajo dentro de ella. */
internal class SheetRoom(val tallest: Dp, val bottomInset: Dp)

internal val LocalSheetRoom = compositionLocalOf { SheetRoom(560.dp, 0.dp) }

/** El velo y la hoja abierta (`.veil` y `.sheet`): abajo a todo el ancho; desde 700 dp, de 420 en la esquina. */
@Composable
internal fun SheetOverlay(sheets: Sheets) {
    val content = sheets.content ?: return
    BackHandler { sheets.close() }
    val focus = LocalFocusManager.current
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { focus.clearFocus(); fade.animateTo(1f, tween(200)) }   // sin foco, el teclado de Buscar no tapa la hoja
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE
        val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val keyboard = if (sheets.aboveKeyboard) (WindowInsets.ime.asPaddingValues().calculateBottomPadding() - systemBottom).coerceAtLeast(0.dp) else 0.dp
        // Sobre el teclado queda poco: en pantallas bajas la hoja puede llegar hasta la barra de estado.
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // En la esquina, con el teléfono en horizontal, tampoco pasa sobre la barra de estado.
        val free = maxHeight - statusBar - if (wide) systemBottom + 16.dp else 0.dp
        val most = if (wide) minOf(maxHeight * 0.86f, free) else maxHeight * 0.86f
        val tallest = if (keyboard == 0.dp) most else maxOf(most - keyboard, minOf(280.dp, free - keyboard))
        val room = SheetRoom(tallest, if (wide) 0.dp else systemBottom)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(VEIL)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = str(R.string.close)) { sheets.close() }
            .semantics { contentDescription = str(R.string.close) })
        key(content) {
            val rise = remember { Animatable(0f) }
            LaunchedEffect(Unit) { rise.animateTo(1f, tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) }
            val shape = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            val scroll = rememberScrollState()
            // Al subir el teclado se ve el final de la hoja; el campo donde se escribe se mantiene a la vista solo (FormField).
            LaunchedEffect(keyboard > 0.dp) {
                if (keyboard > 0.dp) withTimeoutOrNull(500) { snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) } }
            }
            val place = if (wide) Modifier.align(Alignment.BottomEnd).sideInsets().padding(bottom = keyboard).navigationBarsPadding().padding(end = 16.dp, bottom = 16.dp).width(420.dp)
            else Modifier.align(Alignment.BottomCenter).sideInsets().padding(bottom = keyboard)
            // Sin capa aparte: con ella la sombra saldría recortada mientras aparece.
            CompositionLocalProvider(LocalSheetRoom provides room) { SheetSurface(place.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = rise.value
                translationY = (1f - rise.value) * 40.dp.toPx()
            }.nbShadow(NbShadows.sheet, shape).heightIn(max = tallest).pointerInput(Unit) { detectTapGestures { } }.testTag("sheet"), shape, scroll, content) }
        }
    }
}

/**
 * El aviso de abajo: 150 sobre el borde (encima del mini y del menú), 86 con Reproduciendo abierto ([player]) o 16 si
 * hay una hoja; se va solo. En tableta ([wide]) el prototipo no lo adapta y pasaría sobre el menú: va igual que en el
 * teléfono respecto de lo que tiene debajo, 6 sobre el minirreproductor y 4 más adentro, dentro de la hoja, o al centro.
 */
@Composable
internal fun BoxScope.SnackOverlay(sheets: Sheets, wide: Boolean = false, player: Boolean = false) {
    val snack = sheets.snack ?: return
    LaunchedEffect(snack) { delay(SNACK_MS); if (sheets.snack === snack) sheets.snack = null }
    key(snack) {
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(220)) }
        val place = when {
            !wide -> Modifier.align(Alignment.BottomCenter).sideInsets().navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = if (sheets.open) 16.dp else if (player) 86.dp else 150.dp)
            sheets.open -> Modifier.align(Alignment.BottomEnd).sideInsets().navigationBarsPadding().padding(end = 32.dp, bottom = 32.dp).width(388.dp)
            player -> Modifier.align(Alignment.BottomCenter).sideInsets().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 86.dp).widthIn(max = 560.dp)
            else -> Modifier.align(Alignment.BottomStart).sideInsets().navigationBarsPadding().padding(start = 112.dp, end = 16.dp, bottom = 78.dp).widthIn(max = 552.dp)
        }
        Snackbar(snack.text, place.testTag("snack")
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

/** Interruptor dentro de una hoja (`.opt`), con su explicación; se toca la fila entera. */
@Composable
internal fun SheetSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit, description: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            if (description != null) Text(description, style = NbType.secondary)
        }
        ToggleTrack(checked)
    }
}

/**
 * El contenido de una hoja larga (`.sheet.long`): ocupa siempre el alto máximo, [content] se desplaza y [footer] (`.sfoot`)
 * queda fijo abajo, con una línea arriba. Va solo, como único contenido de la hoja: el título es parte de [content], que
 * separa sus elementos por su cuenta.
 */
@Composable
internal fun LongSheet(footer: @Composable ColumnScope.() -> Unit, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val room = LocalSheetRoom.current
    Column(Modifier.fillMaxWidth().layout { measurable, constraints ->
        // Sale de los márgenes de la hoja (18 a los lados, 22 abajo) hasta sus bordes; arriba queda el asa.
        val side = SHEET_SIDE.roundToPx()
        val below = (SHEET_BOTTOM + room.bottomInset).roundToPx()
        val height = (room.tallest - SHEET_TOP).roundToPx().coerceAtLeast(below)
        val body = measurable.measure(Constraints.fixed(constraints.maxWidth + side * 2, height))
        layout(constraints.maxWidth, height - below) { body.place(-side, 0) }
    }) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("sheet-list"), state, PaddingValues(start = SHEET_SIDE, end = SHEET_SIDE, bottom = 10.dp), content = content)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Nb.line))
        Column(Modifier.fillMaxWidth().padding(start = SHEET_SIDE, end = SHEET_SIDE, top = 12.dp, bottom = SHEET_BOTTOM + room.bottomInset),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = footer)
    }
}

/**
 * Una lista perezosa como único contenido de la hoja, sin pie: la hoja mide lo que ocupa [content] hasta el alto máximo y
 * desde ahí se desplaza. Como en [LongSheet], el título es parte de [content]. Con un campo y `aboveKeyboard` se ve desde
 * arriba, no desde el final.
 */
@Composable
internal fun ListSheet(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val room = LocalSheetRoom.current
    val end = SHEET_BOTTOM + room.bottomInset
    LazyColumn(Modifier.layout { measurable, constraints ->
        val side = SHEET_SIDE.roundToPx()
        val below = end.roundToPx()
        val body = measurable.measure(Constraints(constraints.maxWidth + side * 2, constraints.maxWidth + side * 2, 0,
            (room.tallest - SHEET_TOP).roundToPx().coerceAtLeast(below)))
        layout(constraints.maxWidth, (body.height - below).coerceAtLeast(0)) { body.place(-side, 0) }
    }.testTag("sheet-list"), state, PaddingValues(start = SHEET_SIDE, end = SHEET_SIDE, bottom = end), content = content)
}

/** Los rellenos de la hoja (SheetSurface): a los lados, abajo, y arriba el asa con su separación. */
private val SHEET_SIDE = 18.dp
private val SHEET_BOTTOM = 22.dp
private val SHEET_TOP = 26.dp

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
