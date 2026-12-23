package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Desplazamiento rápido con letra (D-160, `.fscroll`). Aparece mientras la lista se mueve; se arrastra la manija y una
 * burbuja muestra la inicial de lo que queda arriba. [labels] son los textos de las filas que se ordenan, en el mismo
 * orden; van al final de la cuadrícula salvo [trailing] elementos (un pie). Con pocas filas no aparece.
 */
@Composable
internal fun FastScroller(state: LazyGridState, labels: List<String>, modifier: Modifier = Modifier, trailing: Int = 0) {
    if (labels.size < 40) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else { delay(1200); visible = false }
    }
    // Cuántos elementos hay antes de las filas (cabecera, avisos, botones).
    fun leading() = state.layoutInfo.totalItemsCount - labels.size - trailing
    val fraction by remember(labels) {
        derivedStateOf {
            val i = (state.firstVisibleItemIndex - leading()).coerceIn(0, labels.lastIndex)
            if (labels.size <= 1) 0f else i.toFloat() / labels.lastIndex
        }
    }
    val shown = if (dragging) dragFraction else fraction
    val index = (shown * labels.lastIndex).roundToInt().coerceIn(0, labels.lastIndex)
    BoxWithConstraints(modifier.fillMaxHeight().width(88.dp)) {
        val thumb = 44.dp
        val handleLabel = androidx.compose.ui.res.stringResource(R.string.fast_scroll)
        val density = LocalDensity.current
        val track = with(density) { (maxHeight - thumb).toPx() }.coerceAtLeast(1f)
        AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200)), modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.offset { IntOffset(0, (shown * track).roundToInt()) }, contentAlignment = Alignment.TopEnd) {
                if (dragging) {
                    val letter = labels[index].trim().firstOrNull { it.isLetterOrDigit() }?.uppercase(Locale.ROOT) ?: "#"
                    // `.bub`: 52, con la punta abajo a la derecha, 4 más arriba que la manija.
                    Box(Modifier.offset(x = (-30).dp, y = (-4).dp).size(52.dp)
                        .background(Nb.primary, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomEnd = 6.dp, bottomStart = 26.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(letter, fontFamily = UiFont, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Nb.onPrimary)
                    }
                }
                // La manija: 28 × 44 para el dedo, una barra de 6 (8 al arrastrar) a la vista.
                Box(
                    Modifier.size(28.dp, thumb).semantics { contentDescription = handleLabel }
                        .pointerInput(labels) {
                            detectVerticalDragGestures(
                                onDragStart = { dragging = true; dragFraction = fraction },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, amount ->
                                change.consume()
                                dragFraction = (dragFraction + amount / track).coerceIn(0f, 1f)
                                val i = (dragFraction * labels.lastIndex).roundToInt()
                                scope.launch { state.scrollToItem((leading() + i).coerceAtLeast(0)) }
                            }
                        },
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(Modifier.padding(end = 4.dp).width(if (dragging) 8.dp else 6.dp).height(thumb)
                        .background(Nb.muted.copy(alpha = 0.7f), RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}
