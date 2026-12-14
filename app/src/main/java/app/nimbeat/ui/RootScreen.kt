package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.player.Player
import kotlinx.coroutines.launch

/** Las 5 pestañas del menú inferior, siempre visible (D-121). */
enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Inicio", LineIcons.Home),
    LIBRARY("Biblioteca", LineIcons.Library),
    PLAYING("Reproduciendo", LineIcons.Playing),
    SEARCH("Buscar", LineIcons.Search),
    SETTINGS("Ajustes", LineIcons.Settings),
}

/**
 * Estado de la navegación: la pestaña activa y una pila de páginas por pestaña (Biblioteca y Ajustes tienen
 * subpáginas). "Atrás" vuelve dentro de la pestaña; en la raíz de una pestaña vuelve a Inicio.
 */
class Navigation {
    var tab by mutableStateOf(MainTab.HOME)
    val library = mutableStateListOf<Page>(Page.Home)
    val settings = mutableStateListOf<SettingsPage>(SettingsPage.Main)

    fun select(t: MainTab) {
        if (t == tab) when (t) {   // tocar la pestaña activa vuelve a su raíz
            MainTab.LIBRARY -> library.retainRoot()
            MainTab.SETTINGS -> settings.retainRoot()
            else -> Unit
        }
        tab = t
    }

    fun openSettings(vararg path: SettingsPage) {
        settings.retainRoot()
        settings.addAll(path)
        tab = MainTab.SETTINGS
    }

    fun openLibrary(page: Page) {
        library.retainRoot()
        if (page != Page.Home) library += page
        tab = MainTab.LIBRARY
    }

    val canGoBack get() = when (tab) {
        MainTab.LIBRARY -> library.size > 1
        MainTab.SETTINGS -> settings.size > 1
        else -> false
    } || tab != MainTab.HOME

    fun back() {
        when {
            tab == MainTab.LIBRARY && library.size > 1 -> library.removeAt(library.lastIndex)
            tab == MainTab.SETTINGS && settings.size > 1 -> settings.removeAt(settings.lastIndex)
            else -> tab = MainTab.HOME
        }
    }

    private fun <T> MutableList<T>.retainRoot() { while (size > 1) removeAt(lastIndex) }
}

@Composable
fun RootScreen(library: Library, player: Player, ui: UiSettings, onCopy: () -> Unit, onShare: () -> Unit) {
    val nav = remember { Navigation() }
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    val scope = rememberCoroutineScope()
    val play: (List<TrackEntity>, Int) -> Unit = { tracks, start ->
        scope.launch {
            val ps = library.playables(tracks)
            if (ps.isEmpty()) return@launch
            val first = tracks.getOrNull(start)?.id
            player.setQueue(
                ps.map { p -> Player.Track(Uri.parse(p.uri), p.title, p.folder, Player.TrackMeta(p.title, p.artist, p.album, null), p.artPath) },
                ps.indexOfFirst { it.trackId == first }.coerceAtLeast(0),
            )
        }
    }
    Column(Modifier.fillMaxSize().background(Nb.bg)) {
        Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) {
            when (nav.tab) {
                MainTab.HOME -> HomeScreen(library, player, nav)
                MainTab.LIBRARY -> LibraryBrowser(library, play, nav.library, ui.artistsPerTrack,
                    onAddMusic = { nav.openSettings(SettingsPage.Sources) })
                MainTab.PLAYING -> PlayingScreen(player, onOutputs = { nav.openSettings(SettingsPage.Outputs) })
                MainTab.SEARCH -> SearchScreen(library, play)
                MainTab.SETTINGS -> SettingsHost(library, player, ui, nav, onCopy, onShare)
            }
        }
        if (nav.tab != MainTab.PLAYING) MiniPlayer(player) { nav.select(MainTab.PLAYING) }
        BottomBar(nav.tab, nav::select)
    }
}

@Composable
internal fun BottomBar(current: MainTab, onSelect: (MainTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Nb.surface.copy(alpha = 0.6f).compositeOver(Nb.bg))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Nb.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).testTag("menu")) {
            MainTab.entries.forEach { t ->
                val on = t == current
                Column(
                    Modifier.weight(1f).fillMaxSize().clickable(role = Role.Tab, onClickLabel = t.label) { onSelect(t) }
                        .semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(width = 52.dp, height = 30.dp).clip(RoundedCornerShape(15.dp))
                            .background(if (on) Nb.selected else androidx.compose.ui.graphics.Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) { Icon(t.icon, null, tint = if (on) Nb.accent.lighten() else Nb.muted, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.height(4.dp))
                    FitText(t.label, 10.sp, if (on) Nb.text else Nb.muted, FontWeight.SemiBold, min = 8.5.sp, modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.Color.compositeOver(bg: androidx.compose.ui.graphics.Color) =
    androidx.compose.ui.graphics.lerp(bg, copy(alpha = 1f), alpha)

private fun androidx.compose.ui.graphics.Color.lighten() =
    androidx.compose.ui.graphics.lerp(this, androidx.compose.ui.graphics.Color.White, 0.25f)

/** Minirreproductor sobre el menú, en todas las pestañas menos Reproduciendo (D-121). */
@Composable
internal fun MiniPlayer(player: Player, onOpen: () -> Unit) {
    val t = player.current ?: return
    val m = player.meta[t.uri] ?: t.tags
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clip(shape).background(Nb.surface2, shape)
            .clickable(onClickLabel = "Abrir Reproduciendo", onClick = onOpen).padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ArtImage(t.artPath, Modifier.size(44.dp), corner = 10.dp)
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: t.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(m?.artist, m?.album).joinToString(" · ").ifEmpty { t.folder },
                color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val playingNow = player.playing && !player.paused
        IconTap(if (playingNow) TransportIcons.Pause else TransportIcons.Play, if (playingNow) "Pausa" else "Reproducir",
            { if (!player.busy) player.togglePause() })
        IconTap(TransportIcons.Next, "Siguiente", { if (player.index + 1 < player.queue.size) player.next() })
    }
}
