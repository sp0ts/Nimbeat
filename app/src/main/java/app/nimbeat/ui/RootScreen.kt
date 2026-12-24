package app.nimbeat.ui

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
    /** Inicio › «See all» de un estante, o null con Inicio a la vista. */
    var homeShelf by mutableStateOf<HomeShelf?>(null); private set
    /** Search › «See all» de una sección, o null con Search a la vista. */
    var searchAll by mutableStateOf<SearchSection?>(null); private set
    /** Reproduciendo › Ruta de señal a pantalla completa. */
    var signalPath by mutableStateOf(false); private set
    /** "Reproducir en" abierto encima de todo (4a). No entra al historial: Atrás solo lo cierra. */
    var outputPicker by mutableStateOf(false)
    /** Reproduciendo › Letras: buscar otra, editar o sincronizar a mano (D-133). */
    val lyrics = mutableStateListOf<LyricsPage>()

    /** Un lugar de la app: lo que hace falta para volver a dibujarlo igual. */
    private data class Spot(val tab: MainTab, val library: List<Page>, val settings: List<SettingsPage>,
                            val signalPath: Boolean, val lyrics: List<LyricsPage>, val homeShelf: HomeShelf? = null,
                            val searchAll: SearchSection? = null)
    private val history = mutableStateListOf<Spot>()

    private fun here() = Spot(tab, library.toList(), settings.toList(), signalPath, lyrics.toList(), homeShelf, searchAll)

    private fun restore(s: Spot) {
        library.replaceWith(s.library)
        settings.replaceWith(s.settings)
        lyrics.replaceWith(s.lyrics)
        signalPath = s.signalPath
        homeShelf = s.homeShelf
        searchAll = s.searchAll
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
            MainTab.HOME -> homeShelf = null
            MainTab.LIBRARY -> library.retainRoot()
            MainTab.SETTINGS -> settings.retainRoot()
            MainTab.PLAYING -> { signalPath = false; lyrics.clear() }
            MainTab.SEARCH -> searchAll = null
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

    /** «See all» de un estante de Inicio. */
    fun openShelf(shelf: HomeShelf) = go { homeShelf = shelf; tab = MainTab.HOME }

    /** «See all» de una sección de Search. */
    fun openSearchAll(section: SearchSection) = go { searchAll = section; tab = MainTab.SEARCH }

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
    // Enlace de playlist compartido desde Spotify, Apple Music o Tidal (D-131): abre la hoja de importar con él.
    val shared by IncomingLink.text.collectAsState()
    LaunchedEffect(shared) { shared?.let {
        LibraryJump.link = it
        LibraryJump.view = LibraryJump.IMPORT
        nav.openLibrary(Page.Home)
        IncomingLink.text.value = null
    } }
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    // Cerrada la vista de un estante, la próxima vez abre desde arriba.
    LaunchedEffect(nav.homeShelf) { if (nav.homeShelf == null) HomeShelf.entries.forEach { tabState.removeState("home-$it") } }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val tracksOf: suspend (List<Long>) -> List<Player.Track> = { ids -> library.playablesOf(ids).map(::trackOf) }
    // Con las hojas se recuerda lo escrito al conectar una fuente, también si Android vuelve a crear la pantalla. Nunca la clave.
    val drafts = rememberSaveable(saver = ConnectDrafts.Saver) { ConnectDrafts() }
    val sheets = remember { Sheets(drafts) }
    // Agrega a la cola y avisa abajo con «Deshacer», que quita solo lo recién agregado.
    val enqueue: (List<Long>, String, (List<Player.Track>) -> Unit) -> Unit = { ids, text, add ->
        scope.launch {
            val tracks = tracksOf(ids).ifEmpty { return@launch }
            val before = player.queue.mapTo(HashSet()) { it.key }
            add(tracks)
            if (before.isNotEmpty()) player.clearMessage()   // el aviso de abajo ya lo dice
            val undo = if (before.isEmpty()) null else {
                { player.queue.filter { it.key !in before && it.addedByUser }.forEach(player::removeFromQueue) }
            }
            sheets.snack = Snack(text, undo)
        }
    }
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
            playNext = { ids -> enqueue(ids, context.getString(R.string.pl_plays_next), player::playNext) },
            addToQueue = { ids ->
                enqueue(ids, if (ids.size == 1) context.getString(R.string.pl_added_queue) else context.getString(R.string.pl_n_added_queue, ids.size), player::addToQueue)
            },
            open = { page -> nav.openLibrary(page) },
            playAlbums = { albumIds, shuffle ->
                scope.launch {
                    val ids = withContext(Dispatchers.IO) { albumIds.flatMap { library.dao.albumTracks(it).first() }.map { it.id } }
                    val tracks = tracksOf(ids)
                    if (tracks.isNotEmpty()) player.setQueue(if (shuffle) tracks.shuffled() else tracks, 0)
                }
            },
            addToPlaylist = { ids ->
                fun done(name: String) { sheets.snack = Snack(context.getString(R.string.pl_added_to, name)) }
                val create: (String) -> Unit = { name -> sheets.close(); scope.launch { library.playlists.create(name, ids); done(name) } }
                if (ids.isNotEmpty()) scope.launch(Dispatchers.Main) {
                    val playlists = editablePlaylists(library)
                    sheets.show {
                        AddToPlaylistSheet(playlists, ids.size, onNew = { sheets.show { NewPlaylistSheet(create) } }) { p ->
                            sheets.close(); library.playlists.add(p.id, ids); done(p.name)
                        }
                    }
                }
            },
            download = { ids, on ->
                scope.launch {
                    val tracks = withContext(Dispatchers.IO) { ids.mapNotNull(library.dao::track) }
                    if (on) library.downloads.enqueue(tracks) else library.downloads.remove(tracks)
                    val text = context.getString(if (on) R.string.download_started else R.string.download_removed)
                    sheets.snack = Snack(text)
                }
            },
            // Los datos se leen antes de abrir la hoja: se abre ya completa.
            // Se vuelve al hilo principal para abrirla (en las pruebas, la corrutina seguía en el hilo de E/S).
            info = { id -> scope.launch(Dispatchers.Main) { library.songDetails(id)?.let { d -> sheets.show { SongInfoSheet(library, d) } } } },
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
            playing = { player.current?.info?.trackId },
            openPlayback = { nav.openSettings(SettingsPage.Playback) },
            openMenu = { actions, id, options ->
                scope.launch(Dispatchers.Main) { songMenuOf(library, id)?.let { song -> sheets.show { SongMenu(song, options, actions, sheets::close) } } }
            },
        )
    }
    val shuffleLibrary: () -> Unit = {
        scope.launch {
            val ids = withContext(Dispatchers.IO) { library.dao.allTracks().first().map { it.id } }
            if (ids.isNotEmpty()) actions.play(ids, 0, true)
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
            Nb.player = null
        } else {
            val colors = withContext(Dispatchers.Default) {
                runCatching {
                    Triple(CoverColor.tintFor(art, Nb.palette.bg), CoverColor.meshFor(art, dark), CoverColor.playerFor(art, dark))
                }.getOrNull()
            }
            Nb.tint = colors?.first
            Nb.mesh = colors?.second
            Nb.player = colors?.third
        }
    }
    // Asistente de primer inicio (D-154): la primera vez, sin fuentes; si la app se cerró a mitad, para retomarlo. Quien lo
    // saltó va a Inicio, que ofrece seguir, y quien actualiza con fuentes ya configuradas no lo ve. Al volver a crearse la
    // pantalla (p. ej., por cambiar el idioma) sigue como estaba.
    LaunchedEffect(Unit) {
        if (ui.setupDone || ui.setupOpen || ui.setupSkipped) return@LaunchedEffect
        if (ui.setupStep > 0) return@LaunchedEffect ui.openSetup(resume = true)
        val none = withContext(Dispatchers.IO) { library.dao.sourceRows().first().isEmpty() }
        if (none) ui.openSetup() else ui.finishSetup()
    }
    if (ui.setupOpen) {
        SetupWizard(library, player, ui, sheets)
        return
    }
    CompositionLocalProvider(LocalArtistArt provides rememberArtistArt(library, ui), LocalTidalLibrary provides library, LocalSheets provides sheets) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Tableta u horizontal (3d): el menú pasa a un riel a la izquierda.
        val rail = maxWidth >= WIDE
        val content: @Composable () -> Unit = {
            when (nav.tab) {
                MainTab.HOME -> when (val shelf = nav.homeShelf) {
                    null -> tabState.SaveableStateProvider("home") { HomeScreen(library, player, nav, actions, ui) }
                    else -> tabState.SaveableStateProvider("home-$shelf") { HomeShelfPage(library, shelf, nav) }
                }
                MainTab.LIBRARY -> LibraryBrowser(library, ui, actions, nav.library, onBack = nav::back, onSources = { nav.openSettings(SettingsPage.Sources) },
                    onTidalSettings = { nav.openSettings(SettingsPage.Sources, SettingsPage.Tidal) })
                MainTab.PLAYING -> when (val lp = nav.lyrics.lastOrNull()) {
                    is LyricsPage.Search -> LyricsSearchPage(library, lp, onBack = { nav.back() })
                    is LyricsPage.Edit -> LyricsEditPage(library, lp, onBack = { nav.back() }, onSync = nav::openLyrics)
                    is LyricsPage.Sync -> LyricsSyncPage(player, library, lp, onDone = nav::finishLyrics, onBack = { nav.back() })
                    null -> tabState.SaveableStateProvider("playing") { if (nav.signalPath) SignalPathPage(player, onBack = nav::back, onSound = { nav.outputPicker = true })
                    // Reproduciendo es una capa (D-153): se cierra hacia donde se estaba.
                    else PlayingScreen(player, library, open = actions.open, onSignalPath = nav::showSignalPath, onOutputs = { nav.openSettings(SettingsPage.Outputs()) },
                        actions = actions, onSources = { nav.openSettings(SettingsPage.Sources) },
                        onPicker = { nav.outputPicker = true }, onLyrics = nav::openLyrics, onClose = nav::back) }
                }
            MainTab.SEARCH -> tabState.SaveableStateProvider("search") {
                    SearchScreen(library, actions, ui, nav.searchAll, onSeeAll = nav::openSearchAll, onBack = nav::back)
                }
                MainTab.SETTINGS -> SettingsHost(library, player, ui, nav, onCopy, onShare, actions)
            }
        }
        // Reproduciendo cubre todo, sin menú ni minirreproductor (D-153).
        val overlay = nav.tab == MainTab.PLAYING
        // La página web de Tidal, tampoco (D-277).
        val bare = overlay || nav.tab == MainTab.SETTINGS && nav.settings.last() == SettingsPage.TidalWeb
        val bars = !bare && !RootModal.open
        // Sin nada sonando, el minirreproductor ofrece qué escuchar (I-49); sin música en la biblioteca no hay qué ofrecer.
        val hasMusic by remember { library.dao.trackCount() }.collectAsState(1)
        val mini = player.current != null || hasMusic > 0
        val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // El contenido pasa por debajo de la barra y del minirreproductor, que flotan (`.scr`, `.nav` y `.mini`).
        val bottomSpace = when { overlay -> 24.dp; rail -> 100.dp + systemBottom; mini -> 176.dp + systemBottom; else -> 110.dp + systemBottom }
        // Con una hoja abierta, lo de atrás no existe para TalkBack.
        AmbientBackground(Modifier.fillMaxSize().then(if (sheets.open) Modifier.clearAndSetSemantics { } else Modifier), overlay = {
            if (bars) {
                if (mini) MiniPlayer(player, onPicker = { nav.outputPicker = true }, onShuffleAll = shuffleLibrary,
                    onOpen = { nav.select(MainTab.PLAYING) }, modifier = Modifier.align(Alignment.BottomStart).sideInsets().navigationBarsPadding()
                        .padding(start = if (rail) 108.dp else 12.dp, end = 12.dp, bottom = if (rail) 12.dp else 84.dp))
                if (rail) SideRail(nav.tab, nav::select)
                else BottomBar(nav.tab, nav::select, Modifier.align(Alignment.BottomCenter))
            }
        }) {
            // Reproduciendo entra subiendo (`rise`) al abrirse, no al volver de letras o de la ruta, y trae su propio fondo.
            val rise = remember(overlay) { Animatable(if (overlay) 0f else 1f) }
            LaunchedEffect(rise) { rise.animateTo(1f, tween(300, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) }
            Box(Modifier.fillMaxSize().then(if (overlay) Modifier.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = rise.value
                translationY = (1f - rise.value) * 60.dp.toPx()
            } else Modifier)) {
                // La ruta de señal va sobre el fondo liso del tema, sin el color de la portada (`V.path`).
                if (overlay && nav.lyrics.isEmpty()) {
                    if (nav.signalPath) Box(Modifier.fillMaxSize().background(Nb.bg)) else PlayerBackdrop(Modifier.fillMaxSize())
                }
                Box(Modifier.fillMaxSize().statusBarsPadding().sideInsets().padding(start = if (rail && !bare) 104.dp else 0.dp)
                    .then(if (overlay) Modifier.navigationBarsPadding() else Modifier)) {
                    CompositionLocalProvider(LocalBottomSpace provides bottomSpace, LocalWide provides rail) { content() }
                }
            }
        }
        // La hoja de Sonido es una hoja más (velo, Atrás, tableta); [Navigation.outputPicker] dice si está abierta.
        if (nav.outputPicker) androidx.compose.runtime.DisposableEffect(Unit) {
            val sheet: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
                SoundSheet(player,
                    onSettings = { sheets.close(); nav.openSettings(SettingsPage.Outputs()) },
                    onSignalPath = { sheets.close(); nav.showSignalPath() },
                    onEqualizer = { sheets.close(); nav.openSettings(SettingsPage.Equalizer) })
            }
            sheets.show(onClose = { nav.outputPicker = false }, sheet = sheet)
            onDispose { sheets.dismiss(sheet) }
        }
        SheetOverlay(sheets)
        SnackOverlay(sheets, wide = rail, player = overlay)
    }
    }
}

/** Desde este ancho el diseño es el de tableta (`@container app (min-width: 700px)`). */
internal val WIDE = 700.dp

/** Si la app tiene el ancho de tableta: lo dice la raíz, que mide la ventana entera (la configuración puede descontar las barras). */
internal val LocalWide = compositionLocalOf<Boolean?> { null }

@Composable
internal fun isWide(): Boolean = LocalWide.current ?: (LocalConfiguration.current.screenWidthDp.dp >= WIDE)

/** Deja libre lo que ocupan a los lados la cámara y los tres botones con el teléfono en horizontal; en vertical no hay nada. */
@Composable
internal fun Modifier.sideInsets(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** Una pista de la cola desde la biblioteca: con sus etiquetas, portada y la copia elegida. */
internal fun trackOf(p: app.nimbeat.library.Playable) =
    Player.Track(Uri.parse(p.uri), p.title, p.folder, Player.TrackMeta(p.title, p.artist, p.album, null), p.artPath, info = p)

/** El menú como riel vertical, para tableta y horizontal (3d, D-153): a 12 del borde y de la barra de estado. */
@Composable
internal fun SideRail(current: MainTab, onSelect: (MainTab) -> Unit) {
    val tabs = MainTab.entries.filter { it.inMenu }
    val items = tabs.map { NavItem(stringResource(it.label), it.icon) }
    Box(Modifier.fillMaxHeight().sideInsets().width(96.dp).statusBarsPadding().navigationBarsPadding().padding(start = 12.dp, top = 12.dp, bottom = 12.dp)) {
        NavRail(items, tabs.indexOf(current), { onSelect(tabs[it]) }, Modifier.fillMaxHeight().testTag("menu"))
    }
}

/** Menú flotante en píldora (Ambient, D-150 y D-153; F4: PillNavBar del prototipo). */
@Composable
internal fun BottomBar(current: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    val tabs = MainTab.entries.filter { it.inMenu }
    val items = tabs.map { NavItem(stringResource(it.label), it.icon) }
    PillNavBar(items, tabs.indexOf(current), { onSelect(tabs[it]) },
        modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp).testTag("menu"))
}

/**
 * Minirreproductor en píldora sobre el menú (D-153). Lleva el chip de salida, que abre la hoja de Sonido desde
 * cualquier pantalla. Sin nada en la cola, invita a elegir qué escuchar (abre Reproduciendo, I-49).
 */
@Composable
internal fun MiniPlayer(player: Player, onPicker: () -> Unit = {}, onShuffleAll: (() -> Unit)? = null, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val t = player.current
    if (t == null) {
        val shape = RoundedCornerShape(24.dp)
        val idle = stringResource(R.string.mini_idle)
        val openLabel = stringResource(R.string.open_playing)
        val shuffle = onShuffleAll != null
        val idleAction = onShuffleAll ?: onOpen
        val idleActionLabel = if (shuffle) stringResource(R.string.play_shuffle_all) else openLabel
        Row(
            modifier.widthIn(max = 560.dp).fillMaxWidth().testTag("miniplayer").nbShadow(NbShadows.mini, shape).clip(shape).nbGlass(shape)
                .clickable(onClickLabel = openLabel, onClick = onOpen).padding(7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Nb.chip), contentAlignment = Alignment.Center) {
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
    // El punto ámbar del chip es más claro que el texto de aviso (`och()` del prototipo).
    val dot = when (level?.tone) { Player.Tone.WARN -> Color(0xFFC27A1E); null -> Nb.muted; else -> toneColor(level.tone) }
    val outputDescription = stringResource(R.string.sound_chip, outputName) + (level?.let { ", ${it.label}" } ?: "")
    val playingNow = player.playing && !player.paused
    AmbientMiniPlayer(
        artPath = t.artPath, title = m?.title ?: t.name, artist = m?.artist ?: t.folder, progress = progress,
        outputIcon = outputIcon, outputName = shortOutputName(outputName), qualityColor = dot, playing = playingNow,
        onTogglePlay = { if (!player.busy) player.togglePause() }, onClick = onOpen, onOutputClick = onPicker,
        outputDescription = outputDescription, modifier = modifier.widthIn(max = 560.dp).testTag("miniplayer"),
    )
}

/** Nombre corto de la salida para el chip: el modelo si lo hay («FiiO Q11» → «Q11»); si no, el nombre completo. */
internal fun shortOutputName(name: String): String =
    name.trim().split(Regex("\\s+")).takeIf { it.size > 1 }?.last()?.takeIf { w -> w.any(Char::isDigit) && w.any(Char::isLetter) } ?: name
