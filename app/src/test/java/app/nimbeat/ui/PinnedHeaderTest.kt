package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L-1: las pestañas de Biblioteca quedan fijas cuando pasan por arriba, y se sueltan al volver. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class PinnedHeaderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun pinsAfterTheTabsAndReleasesAtTheTop() {
        lateinit var grid: LazyGridState
        lateinit var pinned: State<Boolean>
        compose.setContent {
            grid = rememberLazyGridState()
            pinned = rememberPinned(grid, anchor = "tabs", top = "title")
            LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize(), state = grid) {
                item(key = "title") { Text("Biblioteca", Modifier.height(80.dp)) }
                item(key = "tabs") { Text("Pestañas", Modifier.height(40.dp)) }
                items(300, key = { it }) { Text("Canción $it", Modifier.height(56.dp)) }
            }
        }
        compose.waitForIdle()
        assertFalse(pinned.value)
        compose.runOnIdle { runBlocking { grid.scrollToItem(1, 20) } }   // pestañas a medio pasar
        compose.waitForIdle()
        assertTrue(pinned.value)
        compose.runOnIdle { runBlocking { grid.scrollToItem(250) } }     // salto lejos (desplazamiento rápido)
        compose.waitForIdle()
        assertTrue(pinned.value)
        compose.runOnIdle { runBlocking { grid.scrollToItem(0) } }
        compose.waitForIdle()
        assertFalse(pinned.value)
    }
}
