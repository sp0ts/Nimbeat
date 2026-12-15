package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Las 5 pestañas del menú inferior, siempre visible (D-121). */
/** Texto compartido a Nimbeat desde otra app (Compartir › Nimbeat). */
object IncomingLink {
    val text = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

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
    /** Reproduciendo › Ruta de señal a pantalla completa. */
    var signalPath by mutableStateOf(false)
    /** "Reproducir en" abierto encima de todo (4a). */
    var outputPicker by mutableStateOf(false)
    /** Reproduciendo › Letras: buscar otra, editar o sincronizar a mano (D-133). */
    val lyrics = mutableStateListOf<LyricsPage>()

    fun select(t: MainTab) {
        if (t == tab) when (t) {   // tocar la pestaña activa vuelve a su raíz
            MainTab.LIBRARY -> library.retainRoot()
            MainTab.SETTINGS -> settings.retainRoot()
            MainTab.PLAYING -> { signalPath = false; lyrics.clear() }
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
        MainTab.PLAYING -> signalPath || lyrics.isNotEmpty()
        else -> false
    } || tab != MainTab.HOME || outputPicker

    fun back() {
        when {
            outputPicker -> outputPicker = false
            tab == MainTab.LIBRARY && library.size > 1 -> library.removeAt(library.lastIndex)
            tab == MainTab.SETTINGS && settings.size > 1 -> settings.removeAt(settings.lastIndex)
            tab == MainTab.PLAYING && lyrics.isNotEmpty() -> lyrics.removeAt(lyrics.lastIndex)
            tab == MainTab.PLAYING && signalPath -> signalPath = false
            else -> tab = MainTab.HOME
        }
    }

    private fun <T> MutableList<T>.retainRoot() { while (size > 1) removeAt(lastIndex) }
}

@Composable
fun RootScreen(library: Library, player: Player, ui: UiSettings, onCopy: () -> Unit, onShare: () -> Unit) {
    val nav = remember { Navigation() }
    // Reproduciendo recuerda su panel (Letras, Cola…) al volver de Buscar o Editar letra.
    val playingState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // Enlace de playlist compartido desde Spotify, Apple Music o Tidal (D-131): abre Importar con él.
    val shared by IncomingLink.text.collectAsState()
    LaunchedEffect(shared) { shared?.let { nav.openLibrary(Page.Import(it)); IncomingLink.text.value = null } }
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    val scope = rememberCoroutineScope()
    val tracksOf: suspend (List<Long>) -> List<Player.Track> = { ids -> library.playablesOf(ids).map(::trackOf) }
    var addToPlaylist by remember { mutableStateOf<List<Long>?>(null) }
    val actions = remember(library, player) {
        SongActions(
            play = { ids, start, shuffle ->
                scope.launch {
                    val tracks = tracksOf(ids)
                    if (tracks.isEmpty()) return@launch
                    val first = ids.getOrNull(start)
                    if (shuffle) player.setQueue(tracks.shuffled(), 0)
                    else player.setQueue(tracks, tracks.indexOfFirst { it.info?.trackId == first }.coerceAtLeast(0))
                }
            },
            playNext = { ids -> scope.launch { tracksOf(ids).takeIf { it.isNotEmpty() }?.let(player::playNext) } },
            addToQueue = { ids -> scope.launch { tracksOf(ids).takeIf { it.isNotEmpty() }?.let(player::addToQueue) } },
            open = { page -> if (nav.tab == MainTab.LIBRARY) nav.library += page else nav.openLibrary(page) },
            playAlbums = { albumIds, shuffle ->
                scope.launch {
                    val ids = withContext(Dispatchers.IO) { albumIds.flatMap { library.dao.albumTracks(it).first() }.map { it.id } }
                    val tracks = tracksOf(ids)
                    if (tracks.isNotEmpty()) player.setQueue(if (shuffle) tracks.shuffled() else tracks, 0)
                }
            },
            addToPlaylist = { ids -> if (ids.isNotEmpty()) addToPlaylist = ids },
            playTidal = { list, start, mode ->
                scope.launch {
                    val playable = list.filter { it.streamable }
                    val first = list.getOrNull(start)?.let(playable::indexOf)?.coerceAtLeast(0) ?: 0
                    val tracks = tidalPlayerTracks(library, playable)
                    if (tracks.isEmpty()) return@launch
                    when (mode) {
                        QueueMode.PLAY -> player.setQueue(tracks, first.coerceAtMost(tracks.lastIndex))
                        QueueMode.SHUFFLE -> player.setQueue(tracks.shuffled(), 0)
                        QueueMode.NEXT -> player.playNext(tracks)
                        QueueMode.QUEUE -> player.addToQueue(tracks)
                    }
                }
            },
        )
    }
    addToPlaylist?.let { ids -> AddToPlaylistDialog(library, ids) { addToPlaylist = null } }
    // Retomar al abrir (D-127): la última cola de la biblioteca, en pausa y en el mismo punto.
    LaunchedEffect(Unit) {
        val (ids, i, at) = player.savedSession() ?: return@LaunchedEffect
        val byId = library.playablesOf(ids).map(::trackOf).associateBy { it.info?.trackId }
        val tracks = ids.mapNotNull { byId[it] }
        val start = byId[ids.getOrNull(i)]?.let(tracks::indexOf) ?: 0
        player.restoreSession(tracks, start, if (tracks.getOrNull(start)?.info?.trackId == ids.getOrNull(i)) at else 0.0)
    }
    // Color según la portada (D-103, D-104): el acento sigue a la portada que suena; la base es la paleta.
    val art = player.current?.artPath
    LaunchedEffect(art, ui.coverColor, Nb.palette) {
        Nb.tint = if (!ui.coverColor || art == null) null
            else withContext(Dispatchers.Default) { runCatching { CoverColor.tintFor(art, Nb.palette.bg) }.getOrNull() }
    }
    CompositionLocalProvider(LocalArtistArt provides rememberArtistArt(library, ui)) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Nb.bg)) {
        // Tableta u horizontal (3d): el menú pasa a un riel a la izquierda.
        val rail = maxWidth >= 600.dp
        val content: @Composable () -> Unit = {
            when (nav.tab) {
                MainTab.HOME -> HomeScreen(library, player, nav, actions, ui)
                MainTab.LIBRARY -> LibraryBrowser(library, ui, actions, nav.library, onSources = { nav.openSettings(SettingsPage.Sources) },
                    onTidalSettings = { nav.openSettings(SettingsPage.Sources, SettingsPage.Tidal) })
                MainTab.PLAYING -> when (val lp = nav.lyrics.lastOrNull()) {
                    is LyricsPage.Search -> LyricsSearchPage(library, lp, onBack = { nav.back() })
                    is LyricsPage.Edit -> LyricsEditPage(library, lp, onBack = { nav.back() }, onSync = { nav.lyrics += it })
                    is LyricsPage.Sync -> LyricsSyncPage(player, library, lp, onDone = { nav.lyrics.clear() }, onBack = { nav.back() })
                    null -> playingState.SaveableStateProvider("playing") { if (nav.signalPath) SignalPathPage(player, onBack = { nav.signalPath = false }, onOutputs = { nav.openSettings(SettingsPage.Outputs) })
                    else PlayingScreen(player, library, open = actions.open, onSignalPath = { nav.signalPath = true }, onOutputs = { nav.openSettings(SettingsPage.Outputs) }, onEqualizer = { nav.openSettings(SettingsPage.Equalizer) },
                        actions = actions, onSources = { nav.openSettings(SettingsPage.Sources) },
                        onPicker = { nav.outputPicker = true }, onLyrics = { nav.lyrics += it }) }
                }
                MainTab.SEARCH -> SearchScreen(library, actions)
                MainTab.SETTINGS -> SettingsHost(library, player, ui, nav, onCopy, onShare)
            }
        }
        if (rail) {
            Row(Modifier.fillMaxSize()) {
                SideRail(nav.tab, nav::select)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) { content() }
                    if (nav.tab != MainTab.PLAYING) Box(Modifier.navigationBarsPadding()) { MiniPlayer(player, { nav.outputPicker = true }) { nav.select(MainTab.PLAYING) } }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) { content() }
                if (nav.tab != MainTab.PLAYING) MiniPlayer(player, { nav.outputPicker = true }) { nav.select(MainTab.PLAYING) }
                BottomBar(nav.tab, nav::select)
            }
        }
        if (nav.outputPicker) OutputPicker(player, onDismiss = { nav.outputPicker = false },
            onSettings = { nav.outputPicker = false; nav.openSettings(SettingsPage.Outputs) })
    }
    }
}

/** Una pista de la cola desde la biblioteca: con sus etiquetas, portada y la copia elegida. */
internal fun trackOf(p: app.nimbeat.library.Playable) =
    Player.Track(Uri.parse(p.uri), p.title, p.folder, Player.TrackMeta(p.title, p.artist, p.album, null), p.artPath, info = p)

/** El menú de 5 como riel vertical, para tableta y horizontal (3d). */
@Composable
internal fun SideRail(current: MainTab, onSelect: (MainTab) -> Unit) {
    Row(Modifier.fillMaxHeight().background(Nb.surface.copy(alpha = 0.6f).compositeOver(Nb.bg))) {
        Column(
            Modifier.fillMaxHeight().width(88.dp).statusBarsPadding().navigationBarsPadding().testTag("menu"),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MainTab.entries.forEach { t -> TabButton(t, t == current, Modifier.fillMaxWidth().height(64.dp)) { onSelect(t) } }
        }
        Box(Modifier.fillMaxHeight().width(1.dp).background(Nb.line))
    }
}

@Composable
internal fun BottomBar(current: MainTab, onSelect: (MainTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Nb.surface.copy(alpha = 0.6f).compositeOver(Nb.bg))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Nb.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).testTag("menu")) {
            MainTab.entries.forEach { t -> TabButton(t, t == current, Modifier.weight(1f).fillMaxSize()) { onSelect(t) } }
        }
    }
}

@Composable
private fun TabButton(t: MainTab, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(role = Role.Tab, onClickLabel = t.label, onClick = onClick).semantics { selected = on },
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

private fun androidx.compose.ui.graphics.Color.compositeOver(bg: androidx.compose.ui.graphics.Color) =
    androidx.compose.ui.graphics.lerp(bg, copy(alpha = 1f), alpha)

private fun androidx.compose.ui.graphics.Color.lighten() =
    androidx.compose.ui.graphics.lerp(this, androidx.compose.ui.graphics.Color.White, 0.25f)

/** Minirreproductor sobre el menú, en todas las pestañas menos Reproduciendo (D-121). */
@Composable
internal fun MiniPlayer(player: Player, onPicker: () -> Unit = {}, onOpen: () -> Unit) {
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
            val where = player.target?.let { "En ${player.nameOf(it)}" }
            Text(where ?: listOfNotNull(m?.artist, m?.album).joinToString(" · ").ifEmpty { t.folder },
                color = if (where != null) Nb.accent else Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val playingNow = player.playing && !player.paused
        if (player.target != null || player.remotes.devices.isNotEmpty() || player.localOutputs.count { it.connected } > 1)
            IconTap(LineIcons.Cast, "Reproducir en", onPicker, tint = if (player.target != null) Nb.accent else Nb.soft)
        IconTap(if (playingNow) TransportIcons.Pause else TransportIcons.Play, if (playingNow) "Pausa" else "Reproducir",
            { if (!player.busy) player.togglePause() })
        IconTap(TransportIcons.Next, "Siguiente", { if (player.hasNext) player.next() })
    }
}
