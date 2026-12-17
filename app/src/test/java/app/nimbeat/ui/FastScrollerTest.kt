package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D-160: el desplazamiento rápido aparece al moverse la lista y, al arrastrarlo, lleva lejos. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class FastScrollerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun appearsWhenScrollingAndJumpsWhenDragged() {
        val names = (0 until 200).map { i -> "${'A' + i / 8} artista $i" }
        lateinit var state: LazyGridState
        compose.setContent {
            state = rememberLazyGridState()
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize().testTag("grid"), state = state) {
                    items(names) { Text(it, Modifier.height(48.dp)) }
                }
                FastScroller(state, names, Modifier.align(Alignment.TopEnd))
            }
        }
        // Quieta, no hay manija.
        assertTrue(compose.onAllNodesWithContentDescription("Desplazamiento rápido").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("grid").performTouchInput { swipeUp() }
        compose.waitUntil(3000) { compose.onAllNodesWithContentDescription("Desplazamiento rápido").fetchSemanticsNodes().isNotEmpty() }
        val before = state.firstVisibleItemIndex
        compose.onNodeWithContentDescription("Desplazamiento rápido").performTouchInput { swipeDown(startY = centerY, endY = centerY + 1200f) }
        compose.waitForIdle()
        assertTrue("antes $before, después ${state.firstVisibleItemIndex}", state.firstVisibleItemIndex > before + 40)
    }

    @Test fun shortListsHaveNoScroller() {
        compose.setContent {
            val state = rememberLazyGridState()
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize(), state = state) { items(10) { Text("fila $it") } }
                FastScroller(state, List(10) { "fila $it" })
            }
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithContentDescription("Desplazamiento rápido").fetchSemanticsNodes().isEmpty())
    }
}
