package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import android.content.Context
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.scan.ScanState
import app.nimbeat.player.Player
import app.nimbeat.ui.components.CoverTile
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.QualityBadge
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.SheetSurface
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.Toggle
import app.nimbeat.ui.components.CopyDots
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

/** Páginas de la pestaña Biblioteca (D-121). */
sealed interface Page {
    data object Home : Page
    data class Album(val id: Long) : Page
    data class Artist(val id: Long, val name: String) : Page
    /** Una carpeta de una fuente ("" es la raíz). */
    data class Folder(val sourceId: Long, val path: String, val title: String) : Page
    /** Playlists (fase 6). */
    data class Playlist(val id: Long) : Page
    data class PlaylistEdit(val id: Long) : Page
    data class PlaylistAdd(val id: Long) : Page
    data class PlaylistUpdate(val id: Long) : Page
    data object Liked : Page
    /** Importar por enlace (D-131); [link] llega al compartir desde Spotify, Apple Music o Tidal. */
    data class Import(val link: String = "") : Page
    /** Catálogo de Tidal (D-132): un álbum, un artista o un mix que no tienen que estar en la biblioteca. */
    data class TidalAlbum(val id: Long, val title: String) : Page
    data class TidalArtist(val id: Long, val name: String) : Page
    data class TidalMix(val id: String, val title: String) : Page
}

/** Lo que se puede hacer con canciones desde cualquier lista (por id de canción). */
class SongActions(
    val play: (ids: List<Long>, start: Int, shuffle: Boolean) -> Unit,
    val playNext: (List<Long>) -> Unit,
    val addToQueue: (List<Long>) -> Unit,
    val open: (Page) -> Unit,
    /** Todas las canciones de estos álbumes, en orden (artista entero). */
    val playAlbums: (albumIds: List<Long>, shuffle: Boolean) -> Unit,
    /** Abre el diálogo para agregar estas canciones a una playlist. */
    val addToPlaylist: (List<Long>) -> Unit = {},
    /** Canciones del catálogo de Tidal (D-132): las que ya están en la biblioteca suenan con su copia. */
    val playTidal: (tracks: List<app.nimbeat.library.tidal.TTrack>, start: Int, mode: QueueMode) -> Unit = { _, _, _ -> },
    /** Descargar (true) o quitar la descarga (false) de estas canciones, sueltas (D-144). */
    val download: (ids: List<Long>, on: Boolean) -> Unit = { _, _ -> },
    /** Abrir la hoja con los metadatos de la canción (D-144). */
    val info: (Long) -> Unit = {},
    /** Para las listas que no traen el estado de descarga (Buscar, carpetas, artista, playlists): se consulta al abrir ⋮. */
    val downloadState: suspend (Long) -> app.nimbeat.library.TrackDownload? = { null },
    /**
     * Reproducir con una regla de copia (D-147): la de una playlist ([rule], con las copias fijadas en [pins]) y, si no es
     * "Según ajustes", el modo de la cola ([mode]).
     */
    val playWith: (ids: List<Long>, start: Int, shuffle: Boolean, rule: app.nimbeat.library.CopyPolicy, pins: Map<Long, Long>, mode: app.nimbeat.library.CopyMode) -> Unit =
        { ids, start, shuffle, _, _, _ -> play(ids, start, shuffle) },
)

/** Un pedido de otra pantalla para abrir Biblioteca en una vista concreta (D-159, H-4). Se consume al llegar. */
internal object LibraryJump {
    const val ADDED = "added"
    var view by androidx.compose.runtime.mutableStateOf<String?>(null)
}

internal val LocalTidalLibrary = compositionLocalOf<Library?> { null }

private enum class Tab(@androidx.annotation.StringRes val label: Int) { ALBUMS(R.string.lib_albums), ARTISTS(R.string.lib_artists), SONGS(R.string.lib_songs), PLAYLISTS(R.string.lib_playlists), FOLDERS(R.string.lib_folders) }

private enum class AlbumSort(@androidx.annotation.StringRes val label: Int) { ARTIST(R.string.sort_artist), TITLE(R.string.sort_title), YEAR(R.string.sort_year), ADDED(R.string.sort_added_albums) }
private enum class SongSort(@androidx.annotation.StringRes val label: Int) { TITLE(R.string.sort_title), ARTIST(R.string.sort_artist), ALBUM(R.string.sort_album), ADDED(R.string.sort_added_songs) }
private enum class ArtistSort(@androidx.annotation.StringRes val label: Int) { NAME(R.string.sort_name), TRACKS(R.string.sort_most_songs) }

/** Las páginas de la biblioteca: muestra la de arriba de la pila; "atrás" lo resuelve la navegación (D-134). */
@Composable
internal fun LibraryBrowser(library: Library, ui: UiSettings, actions: SongActions, stack: List<Page>, onBack: () -> Unit, onSources: () -> Unit,
                            onTidalSettings: () -> Unit = onSources) {
    val back = onBack   // vuelve a donde se estaba (D-134), no solo a la página de abajo
    // Cada página guarda su estado (pestaña, orden, posición de la lista) al abrir otra encima: "atrás" vuelve igual.
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val page = stack.last()
    saved.SaveableStateProvider(page.toString()) { LibraryPageContent(library, ui, actions, page, back, onSources, onTidalSettings) }
}

@Composable
private fun LibraryPageContent(library: Library, ui: UiSettings, actions: SongActions, page: Page, back: () -> Unit, onSources: () -> Unit, onTidalSettings: () -> Unit) {
    when (page) {
        Page.Home -> LibraryHome(library, ui, actions, onSources, onTidalSettings)
        is Page.Album -> AlbumPage(library, page.id, actions, back)
        is Page.Artist -> ArtistPage(library, page, ui.artistsPerTrack, actions, back)
        is Page.Folder -> FolderPage(library, page, actions, back)
        is Page.Playlist -> PlaylistPage(library, page.id, actions, back)
        Page.Liked -> LikedPage(library, actions, back)
        is Page.Import -> ImportPage(library, page.link, actions, back)
        is Page.PlaylistEdit -> PlaylistEditPage(library, page.id, actions, back)
        is Page.PlaylistAdd -> PlaylistAddPage(library, page.id, back)
        is Page.PlaylistUpdate -> PlaylistUpdatePage(library, page.id, back)
        is Page.TidalAlbum -> TidalAlbumPage(library, page, actions, back)
        is Page.TidalArtist -> TidalArtistPage(library, page, actions, back)
        is Page.TidalMix -> TidalMixPage(library, page, actions, back)
    }
}

@Composable
internal fun LibraryHome(library: Library, ui: UiSettings, actions: SongActions, onSources: () -> Unit, onTidalSettings: () -> Unit = onSources) {
    var tab by rememberSaveable { mutableStateOf(Tab.ALBUMS) }
    var albumSort by rememberSaveable { mutableStateOf(AlbumSort.ARTIST) }
    var songSort by rememberSaveable { mutableStateOf(SongSort.ARTIST) }
    var artistSort by rememberSaveable { mutableStateOf(ArtistSort.NAME) }
    var onlyOffline by rememberSaveable { mutableStateOf(false) }
    var quality by rememberSaveable { mutableStateOf(QualityFilter.ALL) }
    var tidalCatalogView by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showFilters) { RootModal.open = showFilters }
    DisposableEffect(Unit) { onDispose { RootModal.open = false } }
    LaunchedEffect(LibraryJump.view) {
        when (LibraryJump.view) {
            LibraryJump.ADDED -> { tab = Tab.ALBUMS; albumSort = AlbumSort.ADDED; tidalCatalogView = false }
        }
        LibraryJump.view = null
    }

    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val known = sources ?: return   // todavía cargando: no se muestra "vacía" un instante
    val src = ui.librarySource.takeIf { id -> known.any { it.id == id } } ?: 0L
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember(src) { library.dao.albumsIn(src) }.collectAsState(emptyList())
    val artists by remember(src, ui.artistsPerTrack) { library.dao.artistsIn(ui.artistsPerTrack, src) }.collectAsState(emptyList())
    val songs by remember(src, tab) { if (tab == Tab.SONGS) library.dao.songsIn(src) else flowOf(emptyList()) }.collectAsState(emptyList())
    val folders by remember(src, tab) { if (tab == Tab.FOLDERS && src != 0L) library.dao.folders(src) else flowOf(emptyList()) }.collectAsState(emptyList())
    val playlistRows by remember(tab) { if (tab == Tab.PLAYLISTS) library.playlists.all() else flowOf(emptyList()) }.collectAsState(emptyList())
    val liked by remember(tab) { if (tab == Tab.PLAYLISTS) library.dao.likedSongs(0) else flowOf(emptyList()) }.collectAsState(emptyList())
    val playlistArts by remember(tab) { if (tab == Tab.PLAYLISTS) library.dao.playlistArts().map(::groupArts) else flowOf(emptyMap()) }.collectAsState(emptyMap())
    val importState by library.playlists.state.collectAsState()
    var newPlaylist by remember { mutableStateOf(false) }
    val uiScope = rememberCoroutineScope()
    val scans by library.scans.collectAsState()
    val regrouping by library.regrouping.collectAsState()
    val online = rememberOnline()
    val scanning = scans.entries.firstOrNull { it.value.running }
    val tidalShown = known.firstOrNull { it.id == src }?.kind == SourceKind.TIDAL
    val catalog = rememberTidalCatalog(library, tidalShown && tidalCatalogView)

    val shownAlbums = remember(albums, albumSort, onlyOffline, quality) {
        albums.filter { (!onlyOffline || it.offlineTracks >= it.tracks) && quality.accepts(it.rate, it.bits, it.dsd) }
            .let { list ->
                when (albumSort) {
                    AlbumSort.ARTIST -> list
                    AlbumSort.TITLE -> list.sortedBy { it.title.lowercase(Locale.ROOT) }
                    AlbumSort.YEAR -> list.sortedWith(compareByDescending<AlbumRow> { it.year }.thenBy { it.title.lowercase(Locale.ROOT) })
                    AlbumSort.ADDED -> list.sortedByDescending { it.addedAt }
                }
            }
    }
    val artByAlbum = remember(albums) { albums.associate { it.id to it.artPath } }
    val kindsByAlbum = remember(albums) { albums.associate { a ->
        a.id to ALL_KINDS.filter { it in a.kinds.orEmpty().split(',') }.map { kindColor(it) }
    } }
    val shownSongs = remember(songs, songSort, onlyOffline, quality) {
        songs.filter { (!onlyOffline || it.available) && quality.accepts(it.rate, it.bits, it.dsd) }.let { list ->
            when (songSort) {
                SongSort.TITLE -> list
                SongSort.ARTIST -> list.sortedWith(compareBy<SongRow> { it.artist.lowercase(Locale.ROOT) }.thenBy { it.album.lowercase(Locale.ROOT) }.thenBy { it.disc }.thenBy { it.number })
                SongSort.ALBUM -> list.sortedWith(compareBy<SongRow> { it.album.lowercase(Locale.ROOT) }.thenBy { it.disc }.thenBy { it.number })
                SongSort.ADDED -> list.sortedByDescending { it.addedAt }
            }
        }
    }
    val shownArtists = remember(artists, artistSort) { if (artistSort == ArtistSort.TRACKS) artists.sortedByDescending { it.tracks } else artists }
    val filterActive = quality != QualityFilter.ALL || onlyOffline || when (tab) {
        Tab.ALBUMS -> albumSort != AlbumSort.ARTIST
        Tab.SONGS -> songSort != SongSort.ARTIST
        Tab.ARTISTS -> artistSort != ArtistSort.NAME
        else -> false
    }

    if (newPlaylist) NameDialog(stringResource(R.string.new_playlist), "", stringResource(R.string.create), { name ->
        newPlaylist = false
        uiScope.launch { actions.open(Page.Playlist(library.playlists.create(name))) }
    }, { newPlaylist = false })
    // Desplazamiento rápido con letra (D-160) según el orden elegido; sin orden alfabético no aparece.
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val scrollLabels: List<String> = when {
        tidalShown && tidalCatalogView -> emptyList()
        tab == Tab.ALBUMS -> when (albumSort) {
            AlbumSort.ARTIST -> shownAlbums.map { it.artist }
            AlbumSort.TITLE -> shownAlbums.map { it.title }
            AlbumSort.YEAR -> shownAlbums.map { if (it.year > 0) it.year.toString() else "#" }
            AlbumSort.ADDED -> emptyList()
        }
        tab == Tab.ARTISTS && artistSort == ArtistSort.NAME -> shownArtists.map { it.name }
        tab == Tab.SONGS -> when (songSort) {
            SongSort.TITLE -> shownSongs.map { it.title }
            SongSort.ARTIST -> shownSongs.map { it.artist }
            SongSort.ALBUM -> shownSongs.map { it.album }
            SongSort.ADDED -> emptyList()
        }
        else -> emptyList()
    }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                val shownCount = if (src == 0L) count else known.firstOrNull { it.id == src }?.files ?: count
                val subtitle = pluralStringResource(R.plurals.songs, shownCount, thousands(shownCount)) +
                    if (src == 0L) " " + pluralStringResource(R.plurals.lib_header_from_sources, known.size, known.size) else ""
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.tab_library), style = NbType.screenTitle, color = Nb.text,
                            modifier = Modifier.semantics { heading() })
                        Text(subtitle, style = NbType.secondary, color = Nb.muted)
                    }
                    IconButton44(LineIcons.Filter, stringResource(if (filterActive) R.string.lib_filters_on else R.string.lib_filter_sort),
                        { showFilters = true }, badge = filterActive)
                }
            }
            if (known.isNotEmpty()) {
                full { LibrarySelector(known, count, src, scans, false, { ui.selectLibrary(it) }, onSources) }   // fila de fuentes siempre (D-157)
            }
            if (tidalShown) {
                full { TidalLibraryCard(library, tidalCatalogView, { tidalCatalogView = it }, onTidalSettings) }
                if (tidalCatalogView) {
                    tidalCatalog(library, catalog, actions)
                    return@LazyVerticalGrid
                }
            }

            // Estados: escaneando, reagrupando, sin conexión, errores (3b).
            scanning?.let { (id, st) -> full { ScanCard(known.firstOrNull { it.id == id }?.name, st) } }
            if (regrouping) full { Banner(stringResource(R.string.lib_regrouping), Nb.accent) }
            val cloudShown = known.any { it.kind != SourceKind.LOCAL && (src == 0L || it.id == src) }
            if (!online && cloudShown) full {
                NbCard(spacing = 8.dp, padding = 14.dp) {
                    Text(stringResource(R.string.lib_offline_title), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Nb.text)
                    Text(stringResource(R.string.lib_offline_body), fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                    if (!onlyOffline) Actions { TextAction(stringResource(R.string.lib_only_available), { onlyOffline = true }) }
                }
            }
            known.filter { it.lastError != null && (src == 0L || it.id == src) && scans[it.id]?.running != true }.forEach { s ->
                full {
                    NbCard(spacing = 6.dp, padding = 14.dp) {
                        Text(stringResource(R.string.lib_source_failed, s.name), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.danger)
                        Text(s.lastError.orEmpty(), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                        Actions {
                            TextAction(stringResource(R.string.retry), { library.scan(s.id) })
                            TextAction(stringResource(R.string.sources), onSources)
                        }
                    }
                }
            }

            if (known.isEmpty()) {
                full { EmptyCard(stringResource(R.string.lib_empty_title), stringResource(R.string.lib_empty_body), stringResource(R.string.add_music), onSources) }
                return@LazyVerticalGrid
            }
            if (count == 0 && scanning == null) {
                full { EmptyCard(stringResource(R.string.lib_no_songs_title), stringResource(R.string.lib_no_songs_body), stringResource(R.string.lib_see_sources), onSources) }
                return@LazyVerticalGrid
            }
            item(key = "tabs", span = { GridItemSpan(maxLineSpan) }) {
                SegmentedPill(Tab.entries.map { stringResource(it.label) }, tab.ordinal, { tab = Tab.entries[it] })
            }
            when (tab) {
                Tab.ALBUMS -> {
                    if (shownAlbums.isEmpty()) full { NoneText(stringResource(if (scanning != null) R.string.lib_albums_loading else R.string.lib_no_albums_filter)) }
                    items(shownAlbums, key = { it.id }) { a -> AlbumTile(a) { actions.open(Page.Album(a.id)) } }
                }
                Tab.ARTISTS -> {
                    items(shownArtists, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { a -> ArtistRowView(a) { actions.open(Page.Artist(a.id, a.name)) } }
                }
                Tab.SONGS -> {
                    if (shownSongs.isNotEmpty()) full {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(stringResource(R.string.play_all), { actions.play(shownSongs.map { it.id }, 0, false) },
                                icon = TransportIcons.Play)
                            SecondaryButton(stringResource(R.string.shuffle), { actions.play(shownSongs.map { it.id }, 0, true) },
                                icon = LineIcons.Shuffle)
                            Spacer(Modifier.weight(1f))
                            Text(str(R.string.lib_by_x, stringResource(SongSort.entries[songSort.ordinal].label).lowercase()),
                                style = NbType.secondary, color = Nb.muted)
                        }
                    }
                    items(shownSongs.size, key = { shownSongs[it].id }, span = { GridItemSpan(maxLineSpan) }) { i ->
                        val ids = remember(shownSongs) { shownSongs.map { it.id } }
                        SongLine(shownSongs[i], showAlbum = true, actions = actions, artPath = artByAlbum[shownSongs[i].albumId],
                            copyColors = kindsByAlbum[shownSongs[i].albumId].orEmpty()) {
                            actions.play(ids, i, false)
                        }
                    }
                }
                Tab.PLAYLISTS -> playlistsTab(playlistRows, playlistArts, liked.size, liked.sumOf { it.durationMs }, importState, actions,
                    onNew = { newPlaylist = true }, onImport = { actions.open(Page.Import()) }, onClearState = library.playlists::clearState,
                    likedArts = liked.mapNotNull { artByAlbum[it.albumId] }.distinct().take(4))
                Tab.FOLDERS -> {
                    if (src == 0L) {
                        full {
                            GlassGroup {
                                known.forEachIndexed { index, s ->
                                    if (index > 0) GroupDivider()
                                    val hasFolders = !hasNoFolders(s.kind)
                                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                        .clickable(enabled = hasFolders) { actions.open(Page.Folder(s.id, "", s.name)) }
                                        .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        RowIcon(if (hasFolders) LineIcons.Folder else LineIcons.Info, tint = Nb.ink)
                                        Column(Modifier.weight(1f)) {
                                            Text(s.label?.takeIf { it.isNotBlank() } ?: s.name.ifBlank { kindName(s.kind) },
                                                fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val detail = when {
                                                !hasFolders -> str(R.string.lib_no_folders_short)
                                                s.kind == SourceKind.LOCAL -> "Internal storage › " + s.root.substringAfterLast(':').ifEmpty { s.root }
                                                s.kind == SourceKind.DROPBOX -> listOf(s.account, s.root).filter { it.isNotBlank() }.joinToString(" · ")
                                                else -> s.root.ifBlank { s.name }
                                            }
                                            Text(detail, fontSize = 13.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (hasFolders) Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    } else if (tidalShown) {
                        full { NoneText(stringResource(R.string.lib_no_folders_tidal)) }
                    } else if (known.firstOrNull { it.id == src }?.kind in SourceKind.SERVERS) {
                        full { NoneText(stringResource(R.string.lib_no_folders_server)) }
                    } else {
                        val children = childFolders(folders, "")
                        items(children, key = { "f${it.first}" }, span = { GridItemSpan(maxLineSpan) }) { (path, files) ->
                            val source = known.firstOrNull { it.id == src }
                            FolderLine(path.substringAfterLast('/'), pluralStringResource(R.plurals.files, files, thousands(files)), color = source?.let { Nb.sourceColor(it) } ?: Nb.muted) {
                                actions.open(Page.Folder(src, path, path.substringAfterLast('/')))
                            }
                        }
                    }
                }
            }
        }
        // Cabecera fija (L-1): al pasar las pestañas, quedan arriba con el título reducido.
        val hasTabs = count > 0 || scanning != null
        val pinned by rememberPinned(grid, anchor = "tabs", top = "title")
        AnimatedVisibility(
            visible = hasTabs && pinned && !(tidalShown && tidalCatalogView),
            enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val where = known.firstOrNull { it.id == src }
            Column(
                Modifier.fillMaxWidth().background(Nb.surface.copy(alpha = 0.96f)).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    listOfNotNull(stringResource(R.string.tab_library), where?.name, thousands(if (where == null) count else where.files)).joinToString(" · "),
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Segmented(Tab.entries.map { stringResource(it.label) }, tab.ordinal, { tab = Tab.entries[it] })
            }
        }
        FastScroller(grid, scrollLabels, Modifier.align(Alignment.TopEnd))
        if (showFilters) {
            BackHandler { showFilters = false }
            Box(Modifier.fillMaxSize().background(Color(0x6B140E12)).clickable(onClick = { showFilters = false }))
            LibraryFilterSheet(
                quality = quality, onQuality = { quality = it }, onlyOffline = onlyOffline, onOffline = { onlyOffline = it },
                tab = tab, albumSort = albumSort, onAlbumSort = { albumSort = it }, songSort = songSort, onSongSort = { songSort = it },
                artistSort = artistSort, onArtistSort = { artistSort = it }, onDismiss = { showFilters = false },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * Verdadero cuando el elemento [anchor] ya pasó por arriba de la lista. Si no está a la vista, se decide por [top]:
 * con el título visible la lista está arriba; sin él, ya se bajó (también tras un salto del desplazamiento rápido).
 */
@Composable
internal fun rememberPinned(grid: LazyGridState, anchor: Any, top: Any) = remember(grid) {
    derivedStateOf {
        val v = grid.layoutInfo.visibleItemsInfo
        val a = v.firstOrNull { it.key == anchor }
        if (a != null) a.offset.y < 0 else v.isNotEmpty() && v.none { it.key == top }
    }
}

private fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

internal fun hiRes(rate: Int, bits: Int, dsd: Boolean) = dsd || rate > 48000 || bits > 16

/** "24/96", "16/44,1", "DSD"; vacío si no se sabe. */
internal fun qualityLabel(rate: Int, bits: Int, dsd: Boolean, format: String? = null): String = when {
    dsd -> if (rate > 0) "DSD${rate / 44100}" else "DSD"
    rate <= 0 -> format.orEmpty()
    else -> (if (bits > 0) "$bits/" else "") + (if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(Locale("es"), rate / 1000.0))
}

/** Las subcarpetas directas de [path] con cuántos archivos tienen dentro (en cualquier nivel). */
internal fun childFolders(all: List<app.nimbeat.library.db.FolderCount>, path: String): List<Pair<String, Int>> {
    val prefix = if (path.isEmpty()) "" else "$path/"
    val out = LinkedHashMap<String, Int>()
    for (f in all) {
        if (!f.folder.startsWith(prefix) || f.folder == path) continue
        val child = prefix + f.folder.removePrefix(prefix).substringBefore('/')
        out[child] = (out[child] ?: 0) + f.files
    }
    return out.entries.map { it.key to it.value }.sortedBy { it.first.lowercase(Locale.ROOT) }
}

// ---------------------------------------------------------------- selector, barras y estados

/** D-105: una fila de botones (por defecto) o un menú desplegable agrupado por tipo. */
@Composable
private fun LibrarySelector(
    sources: List<SourceRow>, total: Int, selected: Long, scans: Map<Long, ScanState>, menu: Boolean,
    onSelect: (Long) -> Unit, onAdd: () -> Unit,
) {
    if (!menu) {
        LibraryTiles(sources, total, selected, scans, onSelect, onAdd)
        return
    }
    var open by remember { mutableStateOf(false) }
    val current = sources.firstOrNull { it.id == selected }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Nb.surface2).clickable(onClickLabel = str(R.string.lib_choose)) { open = true }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            current?.let { KindDot(it.kind) }
            Text(current?.let(::libraryName) ?: str(R.string.lib_unified), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Icon(LineIcons.Down, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(open, { open = false }, containerColor = Nb.surface2) {
            DropdownMenuItem({ Text(str(R.string.lib_unified), color = Nb.text) }, { open = false; onSelect(0) })
            val own = sources.filter { it.kind in SourceKind.SERVERS || it.kind in SourceKind.NETWORK }
            val groups = listOf(str(R.string.lib_group_cloud) to sources.filter { it.kind != SourceKind.LOCAL && it !in own }, str(R.string.lib_group_network) to own,
                str(R.string.lib_group_phone) to sources.filter { it.kind == SourceKind.LOCAL })
            groups.filter { it.second.isNotEmpty() }.forEach { (label, list) ->
                Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Nb.muted, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
                list.forEach { s -> DropdownMenuItem({ Text(libraryName(s), color = Nb.text) }, { open = false; onSelect(s.id) }, leadingIcon = { KindDot(s.kind) }) }
            }
        }
    }
}


/** Resumen de la biblioteca elegida (D-127): nombre, cantidades y estado de la fuente. */
@Composable
private fun LibrarySummary(source: SourceRow?, songs: Int, albums: Int, artists: Int, sources: Int) {
    // Una línea en vez de una tarjeta (D-160): las pastillas de arriba ya dicen qué fuente es; aquí, cuánto y dónde.
    val counts = pluralStringResource(if (source == null) R.plurals.songs else R.plurals.files, songs, thousands(songs)) + " · " +
        pluralStringResource(R.plurals.albums, albums, thousands(albums)) + " · " + pluralStringResource(R.plurals.artists, artists, thousands(artists))
    val where = when {
        source == null -> if (sources == 1) stringResource(R.string.lib_one_source) else stringResource(R.string.lib_merges_sources, sources)
        source.kind == SourceKind.LOCAL -> stringResource(R.string.lib_on_phone, source.root.substringAfterLast(':').ifEmpty { source.root })
        source.kind == SourceKind.TIDAL -> stringResource(R.string.lib_tidal_account)
        source.kind in SourceKind.SERVERS -> kindName(source.kind) + " · " + source.root.substringAfter("://")
        source.kind in SourceKind.NETWORK -> stringResource(R.string.lib_on_network, source.root)
        else -> stringResource(R.string.lib_in_cloud, source.root.ifEmpty { "/" })
    }
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(counts, fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(where, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilterSheet(
    quality: QualityFilter, onQuality: (QualityFilter) -> Unit, onlyOffline: Boolean, onOffline: (Boolean) -> Unit,
    tab: Tab, albumSort: AlbumSort, onAlbumSort: (AlbumSort) -> Unit, songSort: SongSort, onSongSort: (SongSort) -> Unit,
    artistSort: ArtistSort, onArtistSort: (ArtistSort) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier,
) {
    SheetSurface(modifier.clickable(onClick = {})) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(str(R.string.lib_filter_sort), style = NbType.cardTitle, color = Nb.text, modifier = Modifier.weight(1f))
        }
        Text(str(R.string.lib_quality_header).uppercase(), style = NbType.overline, color = Nb.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            QualityFilter.entries.forEach { q ->
                app.nimbeat.ui.components.Chip(str(q.label), selected = quality == q, onClick = { onQuality(q) })
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str(R.string.lib_offline_only), style = NbType.rowTitle, color = Nb.text)
                Text(str(R.string.lib_offline_only_detail), style = NbType.secondary, color = Nb.muted)
            }
            Toggle(onlyOffline, onOffline, label = str(R.string.lib_offline_only))
        }
        when (tab) {
            Tab.ALBUMS -> {
                Text(str(R.string.lib_sort_albums_by).uppercase(), style = NbType.overline, color = Nb.muted)
                AlbumSort.entries.forEachIndexed { i, option ->
                    RadioRow(str(option.label), albumSort == option, { onAlbumSort(option) })
                }
            }
            Tab.SONGS -> {
                Text(str(R.string.lib_sort_songs_by).uppercase(), style = NbType.overline, color = Nb.muted)
                SongSort.entries.forEachIndexed { i, option ->
                    RadioRow(str(option.label), songSort == option, { onSongSort(option) })
                }
            }
            Tab.ARTISTS -> {
                Text(str(R.string.lib_sort_artists_by).uppercase(), style = NbType.overline, color = Nb.muted)
                ArtistSort.entries.forEachIndexed { i, option ->
                    RadioRow(str(option.label), artistSort == option, { onArtistSort(option) })
                }
            }
            else -> {}
        }
    }
}

/** Orden (menú) y filtros de una pestaña. */
@Composable
private fun Toolbar(sorts: List<String>, sort: Int, onSort: (Int) -> Unit, filters: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = str(R.string.lib_change_order)) { open = true }.padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(LineIcons.Sort, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                Text(sorts[sort], fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.soft, maxLines = 1)
            }
            DropdownMenu(open, { open = false }, containerColor = Nb.surface2) {
                sorts.forEachIndexed { i, label ->
                    DropdownMenuItem({ Text(label, color = if (i == sort) Nb.accent else Nb.text, fontWeight = if (i == sort) FontWeight.Bold else FontWeight.Normal) },
                        { open = false; onSort(i) })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        filters()
    }
}

@Composable
private fun ScanCard(name: String?, st: ScanState) {
    NbCard(spacing = 6.dp, padding = 12.dp) {
        val what = if (st.detail == "Portadas") str(R.string.lib_covers) else str(R.string.lib_reading_tags)
        Text(
            (name?.let { "$it · " } ?: "") + when (st.phase) {
                ScanState.Phase.READING -> str(R.string.lib_scan_progress, what, st.done, st.total)
                else -> str(R.string.lib_scan_finding, st.done)
            },
            fontSize = 13.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        ThinProgress(if (st.total > 0) st.done.toFloat() / st.total else null)
        if (st.detail.startsWith("La biblioteca ya está armada")) Text(str(R.string.lib_scan_browse), fontSize = 12.sp, color = Nb.soft)
    }
}

@Composable
internal fun EmptyCard(title: String, text: String, action: String?, onAction: () -> Unit) {
    NbCard(spacing = 10.dp) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
        if (action != null) Actions { TextAction(action, onAction) }
    }
}

@Composable
private fun NoneText(text: String) = Text(text, fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(vertical = 4.dp))

/** Conexión a internet, para el aviso "sin conexión" (3b). */
@Composable
internal fun rememberOnline(): Boolean {
    // Robolectric no trae una red activa; para las capturas de fidelidad la Biblioteca debe verse como en el prototipo.
    if (android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) return true
    val context = LocalContext.current
    val cm = remember { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    var online by remember { mutableStateOf(cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: true) }
    DisposableEffect(cm) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = cm.activeNetwork != null && cm.activeNetwork != network }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    return online
}

// ---------------------------------------------------------------- filas y tarjetas

@Composable
internal fun AlbumTile(a: AlbumRow, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val quality = albumQuality(a)
    val kindList = ALL_KINDS.filter { it in a.kinds.orEmpty().split(',') }
    val colors = kindList.map { kindColor(it) }
    val subtitle = a.artist + (quality?.detail?.takeIf { it.isNotBlank() }?.replace(",", ".")?.let { " · $it" } ?: "")
    BoxWithConstraints(modifier.fillMaxWidth()) {
        CoverTile(a.artPath, a.title, subtitle = subtitle, coverSize = maxWidth,
            badge = quality?.tier?.label?.takeIf { it.isNotBlank() }, onClick = onClick,
            footer = if (colors.size <= 1) null else {
                {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CopyDots(colors, label = if (colors.size > 1) str(R.string.lib_copies, colors.size) else null)
                        if (colors.size > 1) Text(str(R.string.lib_copies, colors.size), fontSize = 12.sp, color = Nb.muted)
                    }
                }
            })
    }
}

@Composable
internal fun albumQuality(a: AlbumRow): Quality? {
    if (a.kinds != SourceKind.TIDAL) return qualityOf(a.rate, a.bits, a.dsd, a.formats, a.kbps)
    val library = LocalTidalLibrary.current ?: return null
    val audio by remember(library, a.id) { library.tidalAlbumAudio(a.id) }.collectAsState(null)
    return audio?.badge(cover = true)
}

@Composable
internal fun ArtistRowView(a: ArtistRow, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtistAvatar(a, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(qty(R.plurals.albums, a.albums, thousands(a.albums)) + " · " + qty(R.plurals.songs, a.tracks, thousands(a.tracks)), color = Nb.muted, fontSize = 12.sp)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FolderLine(name: String, detail: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(LineIcons.Folder, null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name.ifEmpty { "/" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = Nb.muted, fontSize = 12.sp)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
    }
}

/** Una canción de una lista, con su menú: a continuación, a la cola, ir al álbum. */
@Composable
internal fun SongLine(s: SongRow, showAlbum: Boolean, actions: SongActions, number: Boolean = false,
                      artPath: String? = null, copyColors: List<Color> = emptyList(), lookup: Boolean = false, onClick: () -> Unit) {
    val library = LocalTidalLibrary.current
    val q = if (s.tidalOnly && library != null) {
        val audio by remember(library, s.id) { library.tidalSongAudio(s.id) }.collectAsState(null)
        // Con portada el formato va aparte: aquí solo la calidad, para no repetirlo.
        audio?.badge(cover = artPath != null)
    } else if (s.tidalOnly) null else qualityOf(s.rate, s.bits, s.dsd, s.formats, s.kbps)
    val sub = if (artPath != null) listOf(s.artist, listOfNotNull(q?.format?.uppercase(), q?.detail?.replace(",", ".")).filter { it.isNotBlank() }.joinToString(" "))
        .filter { it.isNotBlank() }.joinToString(" · ") else if (showAlbum) "${s.artist} · ${s.album}" else s.artist
    SongLineView(
        id = s.id, title = s.title, sub = sub,
        number = if (number) (if (s.number > 0) "${s.number}" else "·") else null,
        quality = q,
        available = s.available, durationMs = s.durationMs, albumId = s.albumId.takeIf { showAlbum },
        actions = actions, onClick = onClick, mqa = s.mqa, cloud = s.cloud, offline = s.offline,
        artPath = artPath, copyColors = copyColors, lookup = lookup,
    )
}

/** Variante para listas que solo tienen la canción (carpetas, artista). */
@Composable
internal fun TrackLine(t: TrackEntity, actions: SongActions, onClick: () -> Unit) = SongLineView(
    id = t.id, title = t.title, sub = "${t.artist} · ${t.album}", number = null, quality = null, available = true,
    durationMs = t.durationMs, albumId = t.albumId, actions = actions, onClick = onClick, lookup = true,
)

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SongLineView(
    id: Long, title: String, sub: String, number: String?, quality: Quality?, available: Boolean, durationMs: Long,
    albumId: Long?, actions: SongActions, onClick: () -> Unit, mqa: Boolean = false, cloud: Boolean = false, offline: Boolean = false,
    lookup: Boolean = false, artPath: String? = null, copyColors: List<Color> = emptyList(),
) {
    var menu by remember { mutableStateOf(false) }
    // Sin el estado de descarga en la fila: se pregunta al abrir el menú.
    val looked by produceState<app.nimbeat.library.TrackDownload?>(null, menu, id) { if (menu && lookup) value = actions.downloadState(id) }
    val canDownload = if (lookup) looked?.canDownload == true else cloud && !offline && !available
    val isOffline = if (lookup) looked?.offline == true else offline
    // Mantener presionada: los metadatos de la canción (D-144).
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClickLabel = str(R.string.see_info), onLongClick = { actions.info(id) })
        .padding(vertical = 6.dp), verticalAlignment = if (number != null) Alignment.Top else Alignment.CenterVertically) {
        if (artPath != null) {
            ArtImage(artPath, Modifier.size(44.dp), corner = 10.dp)
            Spacer(Modifier.width(8.dp))
        }
        if (number != null) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.TopEnd) {
                Text(number, color = Nb.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp), textAlign = TextAlign.End)
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = if (number != null || artPath != null) FontWeight.Bold else FontWeight.Normal,
                color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (number != null) {
                if (durationMs > 0) Text(Player.time(durationMs / 1000.0), color = Nb.muted, fontSize = 13.sp)
            } else Text(sub, color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (number == null && artPath == null && quality != null) SongQuality(quality, mqa)
        if (number == null && artPath == null && !available) SourceDot(cloud = true, size = 6.dp)
        if (number == null && artPath == null && durationMs > 0) Text(Player.time(durationMs / 1000.0), fontFamily = Mono, color = Nb.muted, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
        if (artPath != null && copyColors.isNotEmpty()) {
            CopyDots(copyColors)
            Spacer(Modifier.width(8.dp))
        }
        Box {
            IconTap(LineIcons.More, str(R.string.more_options_x, title), { menu = true }, tint = Nb.muted)
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                DropdownMenuItem({ Text(str(R.string.play_next), color = Nb.text) }, { menu = false; actions.playNext(listOf(id)) })
                DropdownMenuItem({ Text(str(R.string.add_to_queue), color = Nb.text) }, { menu = false; actions.addToQueue(listOf(id)) })
                DropdownMenuItem({ Text(str(R.string.add_to_playlist_ellipsis), color = Nb.text) }, { menu = false; actions.addToPlaylist(listOf(id)) })
                if (albumId != null) DropdownMenuItem({ Text(str(R.string.go_to_album), color = Nb.text) }, { menu = false; actions.open(Page.Album(albumId)) })
                // Descarga de una sola canción (D-144): solo las que tienen copia en una nube propia.
                if (canDownload) DropdownMenuItem({ Text(str(R.string.download), color = Nb.text) }, { menu = false; actions.download(listOf(id), true) })
                if (isOffline) DropdownMenuItem({ Text(str(R.string.remove_download), color = Nb.text) }, { menu = false; actions.download(listOf(id), false) })
                DropdownMenuItem({ Text(str(R.string.info), color = Nb.text) }, { menu = false; actions.info(id) })
            }
        }
    }
}

// ---------------------------------------------------------------- páginas

@Composable
private fun AlbumPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val album by remember(id) { library.dao.album(id) }.collectAsState(null)
    val songs by remember(id) { library.dao.albumSongs(id) }.collectAsState(emptyList())
    val tracks by remember(id) { library.dao.albumTracks(id) }.collectAsState(emptyList())
    val rows by remember(id) { library.dao.albumsByIds(listOf(id)) }.collectAsState(emptyList())
    val tidalOn by library.tidal.state.collectAsState()
    val cloud by remember(id, tidalOn.connected) { library.dao.albumCloudTrackIds(id, tidalOn.connected) }.collectAsState(emptyList())
    var downloadAsk by remember { mutableStateOf(false) }
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val artistId by produceState<Long?>(null, album?.artist) {
        value = album?.artist?.let { name -> withContext(Dispatchers.IO) { library.dao.artistId(app.nimbeat.library.Names.key(name)) } }
    }
    val dl by library.downloads.state.collectAsState()
    val a = album
    val row = rows.firstOrNull()
    val cloudTracks = tracks.filter { it.id in cloud }
    val downloaded = cloudTracks.count { it.id in offline }
    val discs = songs.map { it.disc }.distinct().size > 1
    val ids = songs.map { it.id }
    // L-4: de dónde suena el álbum, con la misma elección de copia que usa el motor ("Copia que suena", D-53).
    val looks by produceState<Map<Long, Library.TrackLook>>(emptyMap(), ids, offline) { value = library.looksOf(ids) }
    val sourceRows by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    var showCopies by remember { mutableStateOf(false) }
    if (showCopies) BackHandler { showCopies = false }
    LaunchedEffect(showCopies) { RootModal.open = showCopies }
    DisposableEffect(Unit) { onDispose { RootModal.open = false } }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { IconButton44(LineIcons.Back, str(R.string.back), onBack) }
        if (a == null) return@LazyColumn
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                val coverShape = RoundedCornerShape(22.dp)
                Box(Modifier.size(248.dp).shadow(30.dp, coverShape, ambientColor = Color.Black.copy(alpha = .35f),
                    spotColor = Color.Black.copy(alpha = .35f)).clip(coverShape)) {
                    ArtImage(a.artPath, Modifier.matchParentSize(), corner = 22.dp)
                }
                Spacer(Modifier.height(3.dp))
                Text(a.title, style = NbType.albumTitle, color = Nb.text, textAlign = TextAlign.Center)
                Text(a.artist, color = Nb.text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = artistId != null, onClickLabel = str(R.string.go_to_artist)) {
                        artistId?.let { actions.open(Page.Artist(it, a.artist)) }
                    }.padding(horizontal = 6.dp, vertical = 2.dp))
                val total = songs.sumOf { it.durationMs } / 60000
                Text(listOfNotNull(a.year.takeIf { it > 0 }?.toString(), qty(R.plurals.songs, songs.size, thousands(songs.size)), total.takeIf { it > 0 }?.let { "$it min" })
                    .joinToString(" · "), color = Nb.soft, fontSize = 13.sp)
                val playingCopy = looks.values.flatMap { it.copies }.firstOrNull { it.plays }
                val copyColor = playingCopy?.let { c ->
                    if (c.colorIndex in 0 until app.nimbeat.library.SourceColors.COUNT) Nb.sourceColor(c.colorIndex) else kindColor(c.kind)
                } ?: Nb.muted
                val copyLine = playsFromLine(looks.values).orEmpty()
                Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Nb.glass).border(1.dp, Nb.glassLine, RoundedCornerShape(22.dp))
                    .clickable(role = Role.Button, onClick = { showCopies = true }).semantics { contentDescription = str(R.string.lib_which_copy) }
                    .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).background(copyColor, CircleShape))
                    Text(copyLine, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Nb.text, maxLines = 1)
                    Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
                }
                var albumMenu by remember { mutableStateOf(false) }
                var modes by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(str(R.string.play), { actions.play(ids, 0, false) }, enabled = ids.isNotEmpty(), icon = TransportIcons.Play)
                    SecondaryButton(str(R.string.shuffle), { actions.play(ids, 0, true) }, enabled = ids.isNotEmpty(), icon = LineIcons.Shuffle)
                    Box {
                        IconButton44(LineIcons.More, str(R.string.more_options_x, a.title), { albumMenu = true })
                        DropdownMenu(albumMenu, { albumMenu = false }, containerColor = Nb.surface) {
                            DropdownMenuItem({ Text(str(R.string.to_queue), color = Nb.text) }, { albumMenu = false; actions.addToQueue(ids) })
                            DropdownMenuItem({ Text(str(R.string.add_to_playlist), color = Nb.text) }, { albumMenu = false; actions.addToPlaylist(ids) })
                            DropdownMenuItem({ Text(str(R.string.lib_play_modes), color = Nb.text) }, { albumMenu = false; modes = true })
                            if (cloudTracks.isNotEmpty()) {
                                DropdownMenuItem({ Text(str(R.string.lib_offline_x, downloaded, cloudTracks.size) +
                                    if (dl.active) str(R.string.lib_dot_downloading) else "", color = Nb.muted) }, { albumMenu = false })
                                DropdownMenuItem({ Text(str(R.string.download), color = Nb.text) }, { albumMenu = false; downloadAsk = true })
                                if (downloaded > 0) DropdownMenuItem({ Text(str(R.string.remove_download), color = Nb.text) },
                                    { albumMenu = false; library.downloads.remove(cloudTracks) })
                            }
                        }
                    }
                }
                PlayModesMenu(modes, { modes = false }) { m -> actions.playWith(ids, 0, false, app.nimbeat.library.CopyPolicy(), emptyMap(), m) }
                if (downloadAsk) DownloadDialogHost(library, str(R.string.lib_download_album), cloudTracks.map { it.id }, library.downloadQuality,
                    onClose = { downloadAsk = false })
                Spacer(Modifier.height(6.dp))
            }
        }
        itemsIndexed(songs, key = { _, t -> t.id }) { i, s ->
            if (discs && (i == 0 || songs[i - 1].disc != s.disc)) Text(str(R.string.lib_disc_n, s.disc), fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.padding(top = 8.dp))
            SongLine(s, showAlbum = false, actions = actions, number = true) { actions.play(ids, i, false) }
        }
    }
    if (showCopies) {
        val copies = looks.values.flatMap { it.copies }.distinctBy { it.sourceId to it.source }
        Box(Modifier.fillMaxSize().background(Color(0x6B140E12)).clickable(onClick = { showCopies = false }))
        AlbumCopiesSheet(a?.title.orEmpty(), copies, sourceRows, Modifier.align(Alignment.BottomCenter))
    }
    }
}

@Composable
private fun AlbumCopiesSheet(title: String, copies: List<Library.TrackCopy>, sourceRows: List<SourceRow>, modifier: Modifier = Modifier) {
    SheetSurface(modifier.clickable(onClick = {})) {
        Text(title, style = NbType.cardTitle, color = Nb.text)
        Text(pluralStringResource(R.plurals.lib_in_sources, copies.size, copies.size), style = NbType.secondary, color = Nb.muted)
        copies.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(9.dp).background(if (c.colorIndex >= 0) Nb.sourceColor(c.colorIndex) else kindColor(c.kind), CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(c.source, style = NbType.rowTitle, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val host = sourceRows.firstOrNull { it.id == c.sourceId }?.root?.substringAfter("://")?.trimEnd('/').orEmpty()
                    val detail = listOf(c.format.uppercase(), qualityLabel(c.rate, c.bits, false).replace(",", "."), host)
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    Text(detail, style = NbType.secondary, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (c.plays) Text(str(R.string.lib_plays_first), style = NbType.badge, color = Nb.good,
                    modifier = Modifier.background(Nb.okBg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str(R.string.lib_which_copy), style = NbType.rowTitle, color = Nb.text)
                Text(str(R.string.lib_copy_order_hint), style = NbType.secondary, color = Nb.muted)
            }
            Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * "Suena desde NAS · FLAC 24/96 · 2 copias" (L-4): la fuente de la copia que suena en cada canción, con su calidad si
 * es la misma en todo el álbum y cuántas copias hay si hay más de una. Con varias fuentes: "Suena desde Teléfono (8) y
 * Dropbox (4)". Null mientras no se sabe.
 */
internal fun playsFromLine(looks: Collection<Library.TrackLook>): String? {
    if (looks.isEmpty()) return null
    val playing = looks.mapNotNull { l -> l.copies.firstOrNull { it.plays } }
    if (playing.isEmpty()) return str(R.string.lib_no_copy_plays)
    val bySource = playing.groupBy { it.source }
    val copies = looks.maxOf { it.copies.size }
    val parts = mutableListOf<String>()
    if (bySource.size == 1) {
        parts += str(R.string.lib_plays_from, bySource.keys.first())
        val q = playing.map { c -> listOf(c.format.uppercase(), qualityLabel(c.rate, c.bits, c.format.uppercase() in DSD_FORMATS)).filter { it.isNotBlank() }.joinToString(" ") }.distinct()
        q.singleOrNull()?.takeIf { it.isNotBlank() }?.let { parts += it }
    } else {
        val list = bySource.entries.sortedByDescending { it.value.size }.map { "${it.key} (${it.value.size})" }
        parts += str(R.string.lib_plays_from_many, list.dropLast(1).joinToString(", "), list.last())
    }
    if (copies > 1) parts += str(R.string.lib_copies, copies)
    if (playing.size < looks.size) parts += str(R.string.lib_no_copy_n, looks.size - playing.size)
    return parts.joinToString(" · ")
}

private val DSD_FORMATS = setOf("DSF", "DFF", "DSD")

@Composable
private fun ArtistPage(library: Library, page: Page.Artist, perTrack: Boolean, actions: SongActions, onBack: () -> Unit) {
    val albums by remember(page.id) { library.dao.albumsBy(page.id) }.collectAsState(emptyList())
    val appears by remember(page.id) { library.dao.appearsOn(page.id) }.collectAsState(emptyList())
    val songs by remember(page.id, perTrack) { if (perTrack) library.dao.tracksBy(page.id) else flowOf(emptyList()) }.collectAsState(emptyList())
    val own = remember(albums) { albums.map { it.id }.toSet() }
    val loose = songs.filter { it.albumId !in own }
    val row by remember(page.id) { library.dao.artistRow(page.id) }.collectAsState(null)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        full { Row(Modifier.fillMaxWidth()) { IconButton44(LineIcons.Back, str(R.string.back), onBack) } }
        full {
            ArtistHeader(library, page, row, albums + appears,
                qty(R.plurals.albums, albums.size, thousands(albums.size)) + " · " +
                    qty(R.plurals.songs, albums.sumOf { it.tracks }, thousands(albums.sumOf { it.tracks })) +
                    (if (appears.isNotEmpty()) str(R.string.lib_dot_appears_on, appears.size) else ""),
                onPlayAll = { actions.playAlbums(albums.map { it.id }, false) },
                onShuffle = { actions.playAlbums(albums.map { it.id }, true) })
        }
        if (albums.isNotEmpty()) {
            full { app.nimbeat.ui.components.SectionHeader(str(R.string.albums_title), Modifier.padding(top = 10.dp)) }
            items(albums, key = { "a${it.id}" }) { a -> AlbumTile(a) { actions.open(Page.Album(a.id)) } }
        }
        if (appears.isNotEmpty()) {
            full { SectionLabel(str(R.string.lib_appears_on)) }
            items(appears, key = { "p${it.id}" }) { a -> AlbumTile(a) { actions.open(Page.Album(a.id)) } }
        }
        if (loose.isNotEmpty()) {
            full { SectionLabel(str(R.string.lib_songs_other_albums)) }
            items(loose.size, key = { "t${loose[it].id}" }, span = { GridItemSpan(maxLineSpan) }) { i ->
                TrackLine(loose[i], actions) { actions.play(loose.map { it.id }, i, false) }
            }
        }
    }
}

/** Cabecera del artista (D-129): su imagen, el nombre y str(R.string.pl_change_image) (un álbum suyo, una foto o lo automático). */
@Composable
private fun ArtistHeader(library: Library, page: Page.Artist, row: ArtistRow?, albums: List<AlbumRow>, subtitle: String,
                         onPlayAll: () -> Unit, onShuffle: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var chooseAlbum by remember { mutableStateOf(false) }
    val key = row?.key.orEmpty()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null || key.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            bytes?.let { library.setArtistPhoto(key, it) }
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ArtistAvatar(row ?: ArtistRow(page.id, page.name, 0, 0), 168.dp)
        Spacer(Modifier.height(4.dp))
        Text(page.name, style = NbType.albumTitle, color = Nb.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(subtitle, style = NbType.secondary, color = Nb.muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(str(R.string.play_all), onPlayAll, enabled = albums.isNotEmpty(), icon = TransportIcons.Play)
            SecondaryButton(str(R.string.shuffle), onShuffle, enabled = albums.isNotEmpty(), icon = LineIcons.Shuffle)
            if (key.isNotEmpty()) Box {
                IconButton44(LineIcons.More, str(R.string.pl_change_image), { menu = true })
                DropdownMenu(menu, { menu = false }, containerColor = Nb.surface) {
                    if (albums.any { it.artPath != null }) DropdownMenuItem({ Text(str(R.string.lib_one_of_their_albums), color = Nb.text) }, { menu = false; chooseAlbum = true })
                    DropdownMenuItem({ Text(str(R.string.lib_photo_from_phone), color = Nb.text) }, {
                        menu = false
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                    if (row?.userPath != null || row?.userAlbumArt != null)
                        DropdownMenuItem({ Text(str(R.string.lib_back_to_auto), color = Nb.text) }, { menu = false; library.clearArtistChoice(key) })
                }
            }
        }
    }
    if (chooseAlbum) {
        AlertDialog(
            onDismissRequest = { chooseAlbum = false }, containerColor = Nb.surface,
            title = { Text(str(R.string.lib_image_of, page.name), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
            text = {
                LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)) {
                    items(albums.filter { it.artPath != null }, key = { it.id }) { a ->
                        ArtImage(a.artPath, Modifier.fillMaxWidth().aspectRatio(1f).clickable(onClickLabel = str(R.string.lib_use_x, a.title)) {
                            library.setArtistAlbum(key, a.id); chooseAlbum = false
                        }.semantics { contentDescription = a.title }, corner = 10.dp, px = 200)
                    }
                }
            },
            confirmButton = { TextAction(str(R.string.cancel), { chooseAlbum = false }) },
        )
    }
}

@Composable
private fun FolderPage(library: Library, page: Page.Folder, actions: SongActions, onBack: () -> Unit) {
    val folders by remember(page.sourceId) { library.dao.folders(page.sourceId) }.collectAsState(emptyList())
    val tracks by remember(page) { library.dao.folderTracks(page.sourceId, page.path) }.collectAsState(emptyList())
    val children = remember(folders, page.path) { childFolders(folders, page.path) }
    val ids = tracks.map { it.id }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { SubpageHeader(page.title.ifEmpty { "/" }, onBack, subtitle = page.path.ifEmpty { null }) }
        items(children.size) { i ->
            val (path, files) = children[i]
            FolderLine(path.substringAfterLast('/'), pluralStringResource(R.plurals.files, files, thousands(files)), color = Nb.phone) {
                actions.open(Page.Folder(page.sourceId, path, path.substringAfterLast('/')))
            }
        }
        if (tracks.isNotEmpty()) item {
            Actions {
                TextAction(str(R.string.play), { actions.play(ids, 0, false) })
                TextAction(str(R.string.shuffle), { actions.play(ids, 0, true) })
                TextAction(str(R.string.to_queue), { actions.addToQueue(ids) })
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t -> TrackLine(t, actions) { actions.play(ids, i, false) } }
        if (children.isEmpty() && tracks.isEmpty()) item { NoneText(str(R.string.lib_empty_folder)) }
    }
}

// ---------------------------------------------------------------- portadas

internal val artCache = LruCache<String, ImageBitmap>(80)

/** Portada desde el archivo de la biblioteca, reducida a ~[px] px y guardada en memoria. */
@Composable
internal fun ArtImage(path: String?, modifier: Modifier, corner: Dp = 12.dp, px: Int = 300) {
    val key = path?.let { "$it@$px" }
    val bitmap by produceState(key?.let { artCache.get(it) }, key) {
        if (path != null && value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= px) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()?.also { artCache.put(key, it) }
        }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Nb.surface2), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♪", color = Nb.muted, fontSize = 22.sp)
    }
}
