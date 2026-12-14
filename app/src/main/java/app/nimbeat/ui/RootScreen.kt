package app.nimbeat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.nimbeat.library.Library
import app.nimbeat.player.Player

/** Raíz provisional: pestañas Biblioteca (fase 2) y Reproductor (pantalla de pruebas de la fase 1). */
@Composable
fun RootScreen(library: Library, player: Player, onCopy: () -> Unit, onShare: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Biblioteca") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Reproductor") })
            }
            Box(Modifier.weight(1f)) {
                if (tab == 0) LibraryScreen(library, player, onOpenPlayer = { tab = 1 })
                else HomeScreen(player, onCopy, onShare)
            }
        }
    }
}
