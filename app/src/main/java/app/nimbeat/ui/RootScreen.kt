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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import app.nimbeat.ui.components.MiniPlayer as AmbientMiniPlayer
import app.nimbeat.ui.components.NavItem
import app.nimbeat.ui.components.NavRail
import app.nimbeat.ui.components.PillNavBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import app.nimbeat.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Texto compartido a Nimbeat desde otra app (Compartir › Nimbeat). */
object IncomingLink {
    val text = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/** Una hoja modal de pantalla (p. ej. Filtros de Library) oculta el marco mientras está abierta. */
internal object RootModal {
    var open by mutableStateOf(false)
}

/**
 * Los destinos (D-153): 4 en el menú (Inicio, Biblioteca, Buscar y Tú, donde viven los ajustes). Reproduciendo no va
 * en el menú: es una capa que se abre desde el minirreproductor y se cierra con Atrás.
 */
enum class MainTab(@androidx.annotation.StringRes val label: Int, val icon: ImageVector, val inMenu: Boolean = true) {
    HOME(R.string.tab_home, LineIcons.Home),
    LIBRARY(R.string.tab_library, LineIcons.Library),
    PLAYING(R.string.tab_playing, LineIcons.Playing, inMenu = false),
    SEARCH(R.string.tab_search, LineIcons.Search),
    SETTINGS(R.string.tab_you, LineIcons.You),
}

/**
 * Estado de la navegación: la pestaña activa, las páginas abiertas en cada una (Biblioteca, Ajustes y las de
 * Reproduciendo) y un **historial** de dónde estuvo el usuario. "Atrás" (el del sistema y la flecha de cada página)
 * vuelve siempre al lugar exacto desde donde se tocó, aunque fuera otra pestaña; sin historial, vuelve a Inicio.
 * Tocar Ajustes en el menú abre siempre su menú principal.
 */
class Navigation {
    var tab by mutableStateOf(MainTab.HOME); private set
    val library = mutableStateListOf<Page>(Page.Home)
    val settings = mutableStateListOf<SettingsPage>(SettingsPage.Main)
    /** Reproduciendo › Ruta de señal a pantalla completa. */
    var signalPath by mutableStateOf(false); private set
    /** "Reproducir en" abierto encima de todo (4a). No entra al historial: Atrás solo lo cierra. */
    var outputPicker by mutableStateOf(false)
    /** Reproduciendo › Letras: buscar otra, editar o sincronizar a mano (D-133). */
    val lyrics = mutableStateListOf<LyricsPage>()

    /** Un lugar de la app: lo que hace falta para volver a dibujarlo igual. */
    private data class Spot(val tab: MainTab, val library: List<Page>, val settings: List<SettingsPage>,
                            val signalPath: Boolean, val lyrics: List<LyricsPage>)
    private val history = mutableStateListOf<Spot>()

    private fun here() = Spot(tab, library.toList(), settings.toList(), signalPath, lyrics.toList())

    private fun restore(s: Spot) {
        library.replaceWith(s.library)
        settings.replaceWith(s.settings)
        lyrics.replaceWith(s.lyrics)
        signalPath = s.signalPath
        tab = s.tab
    }

    /** Cambia de lugar y recuerda de dónde se vino (si de verdad cambió algo). */
    private fun go(change: () -> Unit) {
        val before = here()
        change()
        if (here() != before) {
            history += before
            if (history.size > MAX_HISTORY) history.removeAt(0)
        }
    }

    /** Una pestaña del menú. La activa vuelve a su raíz; Ajustes abre siempre su menú principal. */
    fun select(t: MainTab) = go {
        if (t == tab || t == MainTab.SETTINGS) when (t) {
            MainTab.LIBRARY -> library.retainRoot()
            MainTab.SETTINGS -> settings.retainRoot()
            MainTab.PLAYING -> { signalPath = false; lyrics.clear() }
            else -> Unit
        }
        tab = t
    }

    /** Ajustes en una página concreta (por ejemplo, Salidas desde Reproduciendo). */
    fun openSettings(vararg path: SettingsPage) = go {
        settings.retainRoot()
        settings.addAll(path)
        tab = MainTab.SETTINGS
    }

    /** Una subpágina dentro de Ajustes. */
    fun pushSettings(page: SettingsPage) = go { settings += page }

    /** Una página de la biblioteca: encima de la actual si ya se está en Biblioteca; si no, sobre su inicio. */
    fun openLibrary(page: Page) = go {
        if (tab != MainTab.LIBRARY) library.retainRoot()
        if (page != library.last()) library += page
        tab = MainTab.LIBRARY
    }

    fun showSignalPath() = go { signalPath = true; tab = MainTab.PLAYING }

    fun openLyrics(page: LyricsPage) = go { lyrics += page; tab = MainTab.PLAYING }

    /** Guardada la letra: vuelve al panel de Letras, como si se tocara Atrás en cada página de letras abierta. */
    fun finishLyrics() {
        while (lyrics.isNotEmpty() && history.isNotEmpty()) back()
        lyrics.clear()
    }

    val canGoBack get() = outputPicker || history.isNotEmpty() || tab != MainTab.HOME

    fun back() {
        when {
            outputPicker -> outputPicker = false
            history.isNotEmpty() -> restore(history.removeAt(history.lastIndex))
            else -> restore(Spot(MainTab.HOME, listOf(Page.Home), listOf(SettingsPage.Main), false, emptyList()))
        }
    }

    private fun <T> MutableList<T>.retainRoot() { while (size > 1) removeAt(lastIndex) }
    private fun <T> MutableList<T>.replaceWith(items: List<T>) { clear(); addAll(items) }

    private companion object { const val MAX_HISTORY = 100 }
}

@Composable
fun RootScreen(library: Library, player: Player, ui: UiSettings, onCopy: () -> Unit, onShare: () -> Unit) {
    val nav = remember { Navigation() }
    // Reproduciendo recuerda su panel (Letras, Cola…) al volver de Buscar o Editar letra.
    // Cada pestaña guarda su estado (texto de Buscar, filtros, posición de las listas) mientras se está en otra.
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // Enlace de playlist compartido desde Spotify, Apple Music o Tidal (D-131): abre Importar con él.
    val shared by IncomingLink.text.collectAsState()
    LaunchedEffect(shared) { shared?.let { nav.openLibrary(Page.Import(it)); IncomingLink.text.value = null } }
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val tracksOf: suspend (List<Long>) -> List<Player.Track> = { ids -> library.playablesOf(ids).map(::trackOf) }
    var addToPlaylist by remember { mutableStateOf<List<Long>?>(null) }
    var infoFor by remember { mutableStateOf<app.nimbeat.library.SongDetails?>(null) }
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
            playWith = { ids, start, shuffle, rule, pins, mode ->
                scope.launch {
                    // D-147: la regla de la playlist (y sus copias fijadas) y, encima, el modo elegido para la cola.
                    val tracks = library.playablesOf(ids, app.nimbeat.library.CopyPolicy(mode).over(rule), pins).map { p ->
                        trackOf(p).copy(rule = rule.copy(pin = pins[p.trackId]))
                    }
                    if (tracks.isEmpty()) return@launch
                    val first = ids.getOrNull(start)
                    val list = if (shuffle) tracks.shuffled() else tracks
                    val at = if (shuffle) 0 else list.indexOfFirst { it.info?.trackId == first }.coerceAtLeast(0)
                    player.setQueue(list, at, mode)
                }
            },
            playNext = { ids -> scope.launch { tracksOf(ids).takeIf { it.isNotEmpty() }?.let(player::playNext) } },
            addToQueue = { ids -> scope.launch { tracksOf(ids).takeIf { it.isNotEmpty() }?.let(player::addToQueue) } },
            open = { page -> nav.openLibrary(page) },
            playAlbums = { albumIds, shuffle ->
                scope.launch {
                    val ids = withContext(Dispatchers.IO) { albumIds.flatMap { library.dao.albumTracks(it).first() }.map { it.id } }
                    val tracks = tracksOf(ids)
                    if (tracks.isNotEmpty()) player.setQueue(if (shuffle) tracks.shuffled() else tracks, 0)
                }
            },
            addToPlaylist = { ids -> if (ids.isNotEmpty()) addToPlaylist = ids },
            download = { ids, on ->
                scope.launch {
                    val tracks = withContext(Dispatchers.IO) { ids.mapNotNull(library.dao::track) }
                    if (on) library.downloads.enqueue(tracks) else library.downloads.remove(tracks)
                    player.notify(context.getString(if (on) R.string.download_started else R.string.download_removed))
                }
            },
            // Los datos se leen antes de abrir el diálogo: se abre ya completo.
            // Se vuelve al hilo principal para abrir el diálogo (en las pruebas, la corrutina seguía en el hilo de E/S).
            info = { id -> scope.launch(kotlinx.coroutines.Dispatchers.Main) { infoFor = library.songDetails(id) } },
            downloadState = { id -> library.downloadState(id) },
            playTidal = { list, start, mode ->
                scope.launch {
                    val playable = list.filter { it.streamable }
                    val first = list.getOrNull(start)?.let(playable::indexOf)?.coerceAtLeast(0) ?: 0
                    val tracks = try {
                        tidalPlayerTracks(library, playable)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {   // un fallo inesperado avisa; no cierra la app
                        player.notify(context.getString(R.string.tidal_play_failed, e.message ?: e.javaClass.simpleName))
                        return@launch
                    }
                    if (tracks.isEmpty()) { player.notify(context.getString(R.string.tidal_no_tracks)); return@launch }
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
    infoFor?.let { d -> SongInfoDialog(d) { infoFor = null } }
    val shuffleLibrary: () -> Unit = {
        scope.launch {
            val ids = withContext(Dispatchers.IO) { library.dao.allTracks().first().map { it.id } }
            if (ids.isNotEmpty()) actions.play(ids, 0, true)
        }
    }
    val tidalInfoId = infoFor?.takeIf { d -> d.copies.any { it.tidalQuality != null } }?.track?.id
    LaunchedEffect(tidalInfoId) {
        if (tidalInfoId != null) library.songDetailsChanges(tidalInfoId).collect { details ->
            if (infoFor?.track?.id == tidalInfoId) infoFor = details
        }
    }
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
    val dark = Nb.dark
    LaunchedEffect(art, ui.coverColor, Nb.palette, dark) {
        if (!ui.coverColor || art == null) {
            Nb.tint = null
            Nb.mesh = null
        } else {
            val colors = withContext(Dispatchers.Default) {
                runCatching { CoverColor.tintFor(art, Nb.palette.bg) to CoverColor.meshFor(art, dark) }.getOrNull()
            }
            Nb.tint = colors?.first
            Nb.mesh = colors?.second
        }
    }
    // Asistente de primer inicio (D-154): solo sin fuentes y sin haberlo terminado. Quien actualiza con fuentes ya
    // configuradas no lo ve.
    LaunchedEffect(Unit) {
        if (ui.setupDone) return@LaunchedEffect
        val none = withContext(Dispatchers.IO) { library.dao.sourceRows().first().isEmpty() }
        if (none) ui.openSetup() else if (ui.setupStep == 0) ui.finishSetup()
    }
    if (ui.setupOpen) {
        SetupWizard(library, player, ui, onAddSources = { ui.hideSetup(); nav.openSettings(SettingsPage.Sources) })
        return
    }
    CompositionLocalProvider(LocalArtistArt provides rememberArtistArt(library, ui), LocalTidalLibrary provides library) {
    AmbientBackground(Modifier.fillMaxSize()) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Tableta u horizontal (3d): el menú pasa a un riel a la izquierda.
        val rail = maxWidth >= 700.dp
        val content: @Composable () -> Unit = {
            when (nav.tab) {
                MainTab.HOME -> tabState.SaveableStateProvider("home") { HomeScreen(library, player, nav, actions, ui) }
                MainTab.LIBRARY -> LibraryBrowser(library, ui, actions, nav.library, onBack = nav::back, onSources = { nav.openSettings(SettingsPage.Sources) },
                    onTidalSettings = { nav.openSettings(SettingsPage.Sources, SettingsPage.Tidal) })
                MainTab.PLAYING -> when (val lp = nav.lyrics.lastOrNull()) {
                    is LyricsPage.Search -> LyricsSearchPage(library, lp, onBack = { nav.back() })
                    is LyricsPage.Edit -> LyricsEditPage(library, lp, onBack = { nav.back() }, onSync = nav::openLyrics)
                    is LyricsPage.Sync -> LyricsSyncPage(player, library, lp, onDone = nav::finishLyrics, onBack = { nav.back() })
                    null -> tabState.SaveableStateProvider("playing") { if (nav.signalPath) SignalPathPage(player, onBack = nav::back, onOutputs = { nav.openSettings(SettingsPage.Outputs) })
                    else Column {
                        // Reproduciendo es una capa (D-153): se cierra hacia donde se estaba.
                        // Sonando algo, ⌄ va en la fila de "Reproduciendo desde"; sin nada, en su propia fila.
                        if (player.current == null) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { IconTap(LineIcons.Down, stringResource(R.string.close_playing), nav::back, tint = Nb.soft) }
                        PlayingScreen(player, library, open = actions.open, onSignalPath = nav::showSignalPath, onOutputs = { nav.openSettings(SettingsPage.Outputs) }, onEqualizer = { nav.openSettings(SettingsPage.Equalizer) },
                        actions = actions, onSources = { nav.openSettings(SettingsPage.Sources) },
                        onPicker = { nav.outputPicker = true }, onLyrics = nav::openLyrics, onClose = nav::back) } }
                }
            MainTab.SEARCH -> tabState.SaveableStateProvider("search") { SearchScreen(library, actions, ui) }
                MainTab.SETTINGS -> SettingsHost(library, player, ui, nav, onCopy, onShare, actions)
            }
        }
        // Reproduciendo cubre todo, sin menú ni minirreproductor (D-153).
        val overlay = nav.tab == MainTab.PLAYING
        val modal = RootModal.open
        if (rail) {
            Row(Modifier.fillMaxSize()) {
                if (!overlay && !modal) SideRail(nav.tab, nav::select)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding().nbHazeSource()) { content() }
                    if (!overlay && !modal) Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        MiniPlayer(player, onPicker = { nav.outputPicker = true }, onShuffleAll = shuffleLibrary,
                            onOpen = { nav.select(MainTab.PLAYING) })
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding().nbHazeSource()) { content() }
                if (!overlay) {
                    if (modal) {
                        Spacer(Modifier.navigationBarsPadding())
                    } else {
                    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                        MiniPlayer(player, onPicker = { nav.outputPicker = true }, onShuffleAll = shuffleLibrary,
                            onOpen = { nav.select(MainTab.PLAYING) })
                    }
                    BottomBar(nav.tab, nav::select)
                    }
                } else Spacer(Modifier.navigationBarsPadding())
            }
        }
        if (nav.outputPicker) OutputPicker(player, onDismiss = { nav.outputPicker = false },
            onSettings = { nav.outputPicker = false; nav.openSettings(SettingsPage.Outputs) },
            onSignalPath = { nav.outputPicker = false; nav.showSignalPath() },
            onEqualizer = { nav.outputPicker = false; nav.openSettings(SettingsPage.Equalizer) })
    }
    }
    }
}

/** Una pista de la cola desde la biblioteca: con sus etiquetas, portada y la copia elegida. */
internal fun trackOf(p: app.nimbeat.library.Playable) =
    Player.Track(Uri.parse(p.uri), p.title, p.folder, Player.TrackMeta(p.title, p.artist, p.album, null), p.artPath, info = p)

/** El menú como riel vertical, para tableta y horizontal (3d, D-153). */
@Composable
internal fun SideRail(current: MainTab, onSelect: (MainTab) -> Unit) {
    val tabs = MainTab.entries.filter { it.inMenu }
    val items = tabs.map { NavItem(stringResource(it.label), it.icon) }
    Box(
        Modifier.fillMaxHeight().width(96.dp).statusBarsPadding().navigationBarsPadding()
            .padding(start = 12.dp, top = 42.dp, bottom = 12.dp),
    ) {
        NavRail(items, tabs.indexOf(current), { onSelect(tabs[it]) }, Modifier.fillMaxHeight().testTag("menu"))
    }
}

/** Menú flotante en píldora (Ambient, D-150 y D-153; F4: PillNavBar del prototipo). */
@Composable
internal fun BottomBar(current: MainTab, onSelect: (MainTab) -> Unit) {
    val tabs = MainTab.entries.filter { it.inMenu }
    val items = tabs.map { NavItem(stringResource(it.label), it.icon) }
    PillNavBar(items, tabs.indexOf(current), { onSelect(tabs[it]) },
        Modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp).testTag("menu"))
}

@Composable
private fun TabButton(t: MainTab, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(t.label)
    Column(
        modifier.clickable(role = Role.Tab, onClickLabel = label, onClick = onClick).semantics { selected = on },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(width = 52.dp, height = 28.dp).clip(RoundedCornerShape(14.dp))
                .background(if (on) Nb.selected else androidx.compose.ui.graphics.Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(t.icon, null, tint = if (on) Nb.text else Nb.muted, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(3.dp))
        FitText(label, 11.sp, if (on) Nb.text else Nb.muted, if (on) FontWeight.Bold else FontWeight.SemiBold, min = 8.5.sp, modifier = Modifier.padding(horizontal = 2.dp))
    }
}


/**
 * Minirreproductor en píldora sobre el menú (D-153). Lleva el chip de salida, que abre la hoja de Sonido desde
 * cualquier pantalla. Sin nada en la cola, invita a elegir qué escuchar (abre Reproduciendo, I-49).
 */
@Composable
internal fun MiniPlayer(player: Player, onPicker: () -> Unit = {}, onShuffleAll: (() -> Unit)? = null, onOpen: () -> Unit) {
    val t = player.current
    if (t == null) {
        val shape = RoundedCornerShape(24.dp)
        val idle = stringResource(R.string.mini_idle)
        val openLabel = stringResource(R.string.open_playing)
        val shuffle = onShuffleAll != null
        val idleAction = onShuffleAll ?: onOpen
        val idleActionLabel = if (shuffle) stringResource(R.string.play_shuffle_all) else openLabel
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().testTag("miniplayer").clip(shape).nbGlass(shape)
                .clickable(onClickLabel = openLabel, onClick = onOpen).padding(7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Nb.chip), contentAlignment = Alignment.Center) {
                Icon(LineIcons.Note, null, tint = Nb.soft, modifier = Modifier.size(20.dp))
            }
            Text(idle, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Nb.primary)
                .clickable(onClickLabel = idleActionLabel, role = Role.Button, onClick = idleAction), contentAlignment = Alignment.Center) {
                Icon(if (shuffle) LineIcons.Shuffle else LineIcons.Chevron, idleActionLabel, tint = Nb.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        return
    }
    val m = player.meta[t.uri] ?: t.tags
    val duration = player.durationOf(player.index) ?: 0.0
    val progress = if (duration > 0.0) (player.positionSeconds() / duration).toFloat().coerceIn(0f, 1f) else 0f
    val local = player.localOutputs.firstOrNull { it.key == player.localKey }
    val outputIcon = when {
        player.target != null -> LineIcons.Cast
        local?.kind == Player.LocalKind.USB || player.localKey.startsWith("usb:") -> LineIcons.Dac
        local?.kind == Player.LocalKind.BLUETOOTH -> LineIcons.Bluetooth
        local?.kind == Player.LocalKind.WIRED -> LineIcons.Volume
        else -> LineIcons.Speaker
    }
    val outputName = player.target?.let(player::nameOf) ?: player.deviceLabel
    val level = player.path?.level
    val dot = level?.tone?.let(::toneColor) ?: Nb.muted
    val outputDescription = stringResource(R.string.sound_chip, outputName) + (level?.let { ", ${it.label}" } ?: "")
    val playingNow = player.playing && !player.paused
    AmbientMiniPlayer(
        artPath = t.artPath, title = m?.title ?: t.name, artist = m?.artist ?: t.folder, progress = progress,
        outputIcon = outputIcon, outputName = outputName, qualityColor = dot, playing = playingNow,
        onTogglePlay = { if (!player.busy) player.togglePause() }, onClick = onOpen, onOutputClick = onPicker,
        outputDescription = outputDescription, modifier = Modifier.widthIn(max = 560.dp).testTag("miniplayer"),
    )
}

/**
 * Chip de salida (D-153): el punto con el color del nivel de calidad y el nombre corto de la salida. Abre la hoja de
 * Sonido. El nivel también va en palabras para el lector de pantalla (no solo el color).
 */
@Composable
internal fun SoundChip(player: Player, onClick: () -> Unit) {
    val level = player.path?.level
    val name = player.target?.let(player::nameOf) ?: player.deviceLabel
    val dot = level?.let { toneColor(it.tone) } ?: Nb.muted
    val label = stringResource(R.string.sound_chip, name) + (level?.let { ", ${it.label}" } ?: "")
    Box(
        Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(14.dp)).background(Nb.selected).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(8.dp).background(dot, androidx.compose.foundation.shape.CircleShape))
            Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 84.dp))
        }
    }
}
