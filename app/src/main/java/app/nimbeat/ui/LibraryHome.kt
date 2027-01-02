package app.nimbeat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.scan.ScanState
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.ListRow
import app.nimbeat.ui.components.QualityBadge
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.SheetSurface
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.Toggle
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.nimbeat.library.db.OWN_SOURCES
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.tidal.TidalLoad
import app.nimbeat.ui.components.PrimaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Pestañas de la Biblioteca. En Streaming, «Catalogue» ocupa el lugar de «Folders» (D-160, D-349). */
private enum class Tab(@androidx.annotation.StringRes val label: Int) {
    ALBUMS(R.string.lib_albums), ARTISTS(R.string.lib_artists), SONGS(R.string.lib_songs), PLAYLISTS(R.string.lib_playlists),
    FOLDERS(R.string.lib_folders), CATALOG(R.string.lib_tab_catalog),
}

private enum class AlbumSort(@androidx.annotation.StringRes val label: Int) { ARTIST(R.string.sort_artist), TITLE(R.string.sort_title), YEAR(R.string.sort_year), ADDED(R.string.sort_added_albums) }
private enum class SongSort(@androidx.annotation.StringRes val label: Int) { TITLE(R.string.sort_title), ARTIST(R.string.sort_artist), ALBUM(R.string.sort_album), ADDED(R.string.sort_added_songs) }
private enum class ArtistSort(@androidx.annotation.StringRes val label: Int) { NAME(R.string.sort_name), TRACKS(R.string.sort_most_songs) }

/** El margen lateral de la pantalla (`.scr`). */
private val Side = 18.dp

/**
 * La Biblioteca del prototipo (`V.lib`): cabecera, fila de fuentes y pestañas (que quedan fijas al bajar), avisos, filtros
 * activos y el contenido de la pestaña elegida. Con Tidal se divide en Mi música y Streaming, que no se mezclan (D-349).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryHome(library: Library, ui: UiSettings, actions: SongActions, onSources: () -> Unit, onTidalSettings: () -> Unit = onSources,
                         onTidalConnect: () -> Unit = onTidalSettings) {
    var savedTab by rememberSaveable { mutableStateOf(Tab.ALBUMS) }
    var albumSort by rememberSaveable { mutableStateOf(AlbumSort.ARTIST) }
    var songSort by rememberSaveable { mutableStateOf(SongSort.ARTIST) }
    var artistSort by rememberSaveable { mutableStateOf(ArtistSort.NAME) }
    var onlyOffline by rememberSaveable { mutableStateOf(false) }
    var quality by rememberSaveable { mutableStateOf(QualityFilter.ALL) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val wide = isWide()
    LaunchedEffect(showFilters, wide) { RootModal.open = showFilters && !wide }
    DisposableEffect(Unit) { onDispose { RootModal.open = false } }
    val grid = rememberLazyGridState()
    val importPlaylist = rememberPlaylistImport(library, actions.open)
    LaunchedEffect(LibraryJump.view) {
        when (LibraryJump.view) {
            LibraryJump.IMPORT -> {
                ui.selectLibrary(OWN_SOURCES)   // las importadas quedan en Mi música
                savedTab = Tab.PLAYLISTS
                importPlaylist(LibraryJump.link)
                grid.scrollToItem(0)   // arriba se ve cómo va la importación
            }
            LibraryJump.ADDED -> { savedTab = Tab.ALBUMS; albumSort = AlbumSort.ADDED }
            LibraryJump.OFFLINE -> {
                savedTab = Tab.ALBUMS; onlyOffline = true
                // Si todo lo que hay sin conexión se descargó de Tidal, está en Streaming.
                val own = withContext(Dispatchers.IO) { library.dao.hasOwnOffline() || library.dao.offlineOfKind(SourceKind.TIDAL).isEmpty() }
                ui.selectLibrary(if (own) OWN_SOURCES else STREAMING)
            }
        }
        LibraryJump.view = null
    }

    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val known = sources.orEmpty()
    val tidal by library.tidal.state.collectAsState()
    val tidalRow = known.firstOrNull { it.kind == SourceKind.TIDAL }
    val own = known.filter { it.kind != SourceKind.TIDAL }
    // Sin Tidal en este APK no hay nada que separar: queda el título de siempre.
    val split = tidalRow != null || tidal.available
    val streaming = split && when (ui.librarySource) {
        STREAMING -> true
        0L -> own.isEmpty() && tidalRow != null
        else -> ui.librarySource == tidalRow?.id
    }
    val current = if (streaming) tidalRow else own.firstOrNull { it.id == ui.librarySource }
    val src = current?.id ?: if (streaming) STREAMING else OWN_SOURCES
    /** Las fuentes de las que se ve música ahora. */
    val shown = if (current != null) listOf(current) else if (streaming) emptyList() else own
    val tabs = listOf(Tab.ALBUMS, Tab.ARTISTS, Tab.SONGS, Tab.PLAYLISTS, if (streaming) Tab.CATALOG else Tab.FOLDERS)
    val tab = if (savedTab in tabs) savedTab else Tab.ALBUMS
    val filtering = quality != QualityFilter.ALL || onlyOffline

    val count by remember(src) { library.dao.trackCountIn(src) }.collectAsState(null)
    val ownCount by remember { library.dao.trackCountIn(OWN_SOURCES) }.collectAsState(0)
    val loadedAlbums by remember(src) { library.dao.albumsIn(src) }.collectAsState(null)
    val albums = loadedAlbums.orEmpty()
    val loadedArtists by remember(src, ui.artistsPerTrack) { library.dao.artistsIn(ui.artistsPerTrack, src) }.collectAsState(null)
    val artists = loadedArtists.orEmpty()
    val artistAlbums by remember(src, ui.artistsPerTrack, tab, filtering) {
        if (tab == Tab.ARTISTS && filtering) library.dao.artistAlbums(ui.artistsPerTrack, src) else flowOf(null)
    }.collectAsState(null)
    val loadedSongs by remember(src, tab) { if (tab == Tab.SONGS) library.dao.songsIn(src) else flowOf(null) }.collectAsState(null)
    val songs = loadedSongs.orEmpty()
    val alsoOwn by remember(streaming, tab) {
        if (streaming && tab == Tab.SONGS) library.dao.tidalAlsoOwn().map { it.toSet() } else flowOf(emptySet<Long>())
    }.collectAsState(emptySet())
    val loadedPlaylists by remember(tab) { if (tab == Tab.PLAYLISTS) library.playlists.all() else flowOf(null) }.collectAsState(null)
    val liked by remember(tab) { if (tab == Tab.PLAYLISTS) library.dao.likedSongs(0) else flowOf(emptyList()) }.collectAsState(emptyList())
    // Me gusta es una sola lista: sus portadas salen de las dos partes.
    val allArt by remember(tab) { if (tab == Tab.PLAYLISTS) library.dao.albums().map { l -> l.associate { it.id to it.artPath } } else flowOf(emptyMap()) }.collectAsState(emptyMap())
    val playlistArts by remember(tab) { if (tab == Tab.PLAYLISTS) library.dao.playlistArts().map(::groupArts) else flowOf(emptyMap()) }.collectAsState(emptyMap())
    val importState by library.playlists.state.collectAsState()
    val sheets = LocalSheets.current
    val uiScope = rememberCoroutineScope()
    val scans by library.scans.collectAsState()
    val regrouping by library.regrouping.collectAsState()
    val online = rememberOnline()
    val scanning = scans.entries.firstOrNull { (id, scan) -> scan.running && shown.any { it.id == id } }
    val catalog = rememberTidalCatalog(library, tab == Tab.CATALOG)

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
    val kindColors = sourceKindColors(known)
    fun colorsOf(a: AlbumRow): List<Color> = copyColors(a, kindColors)
    val kindsByAlbum = remember(albums, kindColors) { albums.associate { it.id to colorsOf(it) } }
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
    // Con un filtro, solo los artistas con algún álbum que lo cumpla (como `V.lib`).
    val shownArtists = remember(artists, artistSort, artistAlbums, shownAlbums, filtering) {
        val kept = if (!filtering) artists else {
            val albumIds = shownAlbums.mapTo(HashSet()) { it.id }
            val ids = artistAlbums.orEmpty().filter { it.albumId in albumIds }.mapTo(HashSet()) { it.artistId }
            artists.filter { it.id in ids }
        }
        if (artistSort == ArtistSort.TRACKS) kept.sortedByDescending { it.tracks } else kept
    }
    val sortChip: Pair<Int, () -> Unit>? = when {
        tab == Tab.ALBUMS && albumSort != AlbumSort.ARTIST -> albumSort.label to { albumSort = AlbumSort.ARTIST }
        tab == Tab.SONGS && songSort != SongSort.ARTIST -> songSort.label to { songSort = SongSort.ARTIST }
        tab == Tab.ARTISTS && artistSort != ArtistSort.NAME -> artistSort.label to { artistSort = ArtistSort.NAME }
        else -> null
    }
    val filterActive = filtering || sortChip != null

    // Sin ninguna fuente, o Streaming sin una cuenta: no hay pestañas que mostrar.
    val connect = streaming && sources != null && tidalRow == null
    val empty = connect || sources != null && own.isEmpty() && !streaming
    val loading = sources == null || count == null || (count == 0 && scanning != null) || when (tab) {
        Tab.ALBUMS -> loadedAlbums == null
        Tab.ARTISTS -> loadedArtists == null || (filtering && artistAlbums == null)
        Tab.SONGS -> loadedSongs == null
        Tab.PLAYLISTS -> loadedPlaylists == null
        else -> false
    }

    val chipsScroll = rememberScrollState()
    val columns = if (wide) 4 else 2
    val sixDp = with(LocalDensity.current) { 6.dp.roundToPx() }
    val pinned by rememberPinned(grid, anchor = "tabs", top = "title", threshold = sixDp)
    val showPinned = pinned && !empty && sources != null
    // Desplazamiento rápido con letra (D-160) según el orden elegido; sin orden alfabético no aparece.
    val scrollLabels: List<String> = when {
        loading -> emptyList()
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

    val total = count ?: 0
    val section = if (split) sectionName(streaming) else stringResource(R.string.tab_library)
    val choose: (Long) -> Unit = { id ->
        ui.selectLibrary(id)
        uiScope.launch { grid.scrollToItem(0) }
    }
    val bars: @Composable () -> Unit = {
        LibraryTiles(own, ownCount, if (current == null) 0L else src, scans, { choose(if (it == 0L) OWN_SOURCES else it) }, Modifier.bleed(Side), chipsScroll, Side)
    }
    val tabRow: @Composable () -> Unit = {
        SegmentedPill(tabs.map { stringResource(it.label) }, tabs.indexOf(tab), { savedTab = tabs[it] }, Modifier.fillMaxWidth(),
            tabPadding = 9.dp, textStyle = NbType.chip.copy(fontSize = 13.sp))
    }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(columns),
            contentPadding = screenPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                val songsText = pluralStringResource(R.plurals.songs, total, thousands(total))
                val load = tidal.load
                val subtitle = when {
                    connect -> stringResource(R.string.lib_streaming_sub)
                    empty || sources == null || count == null -> null
                    streaming && load != null && !load.paused && load.stage == TidalLoad.Stage.SONGS && load.total > 0 ->
                        stringResource(R.string.td_load_subtitle, thousands(total), thousands(maxOf(load.total, total)))
                    streaming -> stringResource(R.string.lib_in_tidal, songsText) + if (load != null) "" else
                        " · " + if (tidal.syncing) stringResource(R.string.td_syncing_short) else syncLabel(tidal)
                    current != null -> "$songsText " + stringResource(R.string.lib_header_in, sourceName(current))
                    else -> "$songsText " + pluralStringResource(R.plurals.lib_header_from_sources, own.size, own.size)
                }
                val filter: @Composable () -> Unit = {
                    IconButton44(LineIcons.Filter, stringResource(if (filterActive) R.string.lib_filters_on else R.string.lib_filter_sort),
                        { showFilters = true }, badge = filterActive)
                }
                if (split) SectionedHeader(streaming, subtitle, { choose(if (it) tidalRow?.id ?: STREAMING else OWN_SOURCES) },
                    onSubtitle = onTidalSettings.takeIf { streaming && !connect }, subtitleAction = stringResource(R.string.lib_tidal_settings), action = filter)
                else ScreenHeader(section, subtitle = subtitle, action = filter)
            }
            if (connect) {
                full { ConnectStreaming(onTidalConnect) }
                return@LazyVerticalGrid
            }
            if (empty && tidalRow != null) {
                full {
                    EmptyState(stringResource(R.string.lib_own_empty_title), Modifier.padding(top = 12.dp), body = stringResource(R.string.lib_own_empty_body)) {
                        SecondaryButton(stringResource(R.string.home_add_source), onSources)
                    }
                }
                return@LazyVerticalGrid
            }
            if (empty) {
                full { EmptyLibrary(onAdd = onSources, onSetup = ui::openSetup) }
                return@LazyVerticalGrid
            }
            // `.lhead`: fuentes y pestañas. Arriba de los chips quedan 6 de su relleno y 8 del título reducido, aún cerrado.
            item(key = "tabs", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.padding(top = if (sources == null || streaming) 8.dp else 14.dp, bottom = 8.dp)
                        // Con la cabecera fija encima, esta copia no se ve ni se lee.
                        .then(if (showPinned) Modifier.alpha(0f).clearAndSetSemantics { } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (sources != null && !streaming) bars()
                    tabRow()
                }
            }

            // Avisos: sin conexión, fuentes con error, actualizando, reagrupando y la primera carga de Tidal.
            val paused = streaming && tidal.load?.paused == true
            val cloudShown = !paused && shown.any { it.kind != SourceKind.LOCAL }
            if (!online && cloudShown) notice {
                Banner(stringResource(R.string.lib_offline_body), title = stringResource(R.string.lib_offline_title), tone = BannerTone.Warn,
                    icon = LineIcons.Info, actionLabel = stringResource(R.string.lib_only_available).takeIf { !onlyOffline },
                    onAction = { onlyOffline = true }, stacked = true)
            }
            shown.filter { it.lastError != null && !paused && scans[it.id]?.running != true }.forEach { s ->
                notice {
                    val open = stringResource(R.string.open_sources)
                    Banner(s.lastError.orEmpty(), Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = open, onClick = onSources),
                        title = stringResource(R.string.status_needs_attention, sourceName(s)), tone = BannerTone.Warn, icon = LineIcons.Info,
                        actionLabel = stringResource(R.string.retry), onAction = { library.scan(s.id) })
                }
            }
            if (paused) notice { TidalPaused() }
            // Tidal muestra su primera carga; las siguientes solo se dicen en la línea de la cabecera.
            if (streaming) tidal.load?.takeIf { !it.paused }?.let { notice { TidalLoadCard(it) } }
            else scanning?.let { (id, st) -> notice { ScanCard(known.firstOrNull { it.id == id }, st) } }
            if (regrouping) notice { GlassCard(Modifier.fillMaxWidth()) { Text(stringResource(R.string.lib_regrouping), style = NbType.sub) } }

            // Filtros activos, cada uno con su × para quitarlo.
            if (filterActive) notice {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (quality != QualityFilter.ALL) ActiveFilter(stringResource(quality.label)) { quality = QualityFilter.ALL }
                    if (onlyOffline) ActiveFilter(stringResource(R.string.lib_filter_offline_chip)) { onlyOffline = false }
                    sortChip?.let { (label, clear) -> ActiveFilter(stringResource(R.string.lib_filter_by, stringResource(label)), clear) }
                }
            }

            if (loading) {
                librarySkeleton(columns, tiles = tab == Tab.ALBUMS || tab == Tab.PLAYLISTS)
                return@LazyVerticalGrid
            }
            if (total == 0) {
                full {
                    EmptyState(stringResource(R.string.lib_no_songs_title), Modifier.padding(top = 12.dp), body = stringResource(R.string.lib_no_songs_body)) {
                        SecondaryButton(stringResource(R.string.lib_see_sources), onSources)
                    }
                }
                return@LazyVerticalGrid
            }
            val nothing = @Composable { noun: Int ->
                NothingMatches(noun, quality, current?.let(::sourceName), onQuality = { quality = QualityFilter.ALL }, onOffline = { onlyOffline = false })
            }
            when (tab) {
                Tab.ALBUMS -> {
                    if (shownAlbums.isEmpty() && filtering) full { nothing(R.string.lib_nothing_albums) }
                    itemsIndexed(shownAlbums, key = { _, a -> a.id }) { i, a ->
                        LibraryAlbumTile(a, kindsByAlbum[a.id].orEmpty(), Modifier.padding(top = tileTop(i, columns))) { actions.open(Page.Album(a.id)) }
                    }
                }
                Tab.ARTISTS -> {
                    if (shownArtists.isEmpty() && filtering) full { nothing(R.string.lib_nothing_artists) }
                    itemsIndexed(shownArtists, key = { _, a -> a.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, a ->
                        LibraryArtistRow(a, Modifier.padding(top = if (i == 0) 12.dp else 0.dp)) { actions.open(Page.Artist(a.id, a.name)) }
                    }
                }
                Tab.SONGS -> {
                    if (shownSongs.isEmpty() && filtering) full { nothing(R.string.lib_nothing_songs) }
                    if (shownSongs.isNotEmpty()) notice {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SmallButton(stringResource(R.string.play_all), { actions.play(shownSongs.map { it.id }, 0, false) },
                                icon = TransportIcons.Play, iconSize = 16.dp)
                            SmallButton(stringResource(R.string.shuffle), { actions.play(shownSongs.map { it.id }, 0, true) },
                                icon = LineIcons.Shuffle, filled = false, iconSize = 16.dp)
                            Text(stringResource(R.string.lib_by_x, stringResource(songSort.label).lowercase()), style = NbType.sub,
                                textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                        }
                    }
                    itemsIndexed(shownSongs, key = { _, s -> s.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, s ->
                        val ids = remember(shownSongs) { shownSongs.map { it.id } }
                        LibrarySongRow(s, artByAlbum[s.albumId], kindsByAlbum[s.albumId].orEmpty(), actions,
                            Modifier.padding(top = if (i == 0) 12.dp else 0.dp), note = if (s.id in alsoOwn) stringResource(R.string.lib_also_mine) else null) { actions.play(ids, i, false) }
                    }
                    if (shownSongs.isNotEmpty()) notice {
                        Text(stringResource(R.string.lib_long_lists), style = NbType.sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
                Tab.PLAYLISTS -> playlistsTab(loadedPlaylists.orEmpty().filter { !split || (it.origin == PlaylistOrigin.TIDAL_SYNC) == streaming }, playlistArts, liked.size, liked.sumOf { it.durationMs }, importState, actions,
                    onNew = { sheets.show { NewPlaylistSheet { name -> sheets.close(); uiScope.launch { actions.open(Page.Playlist(library.playlists.create(name))) } } } },
                    onImport = { importPlaylist("") }, onClearState = library.playlists::clearState, likedArts = likedArts(liked, allArt::get), columns = columns, streaming = streaming)
                Tab.FOLDERS -> notice { SourceFolders(shown, actions) }
                Tab.CATALOG -> tidalCatalog(library, catalog, actions, columns)
            }
        }

        // Cabecera fija (`.scrolled .lhead`): el título reducido, las fuentes y las pestañas.
        AnimatedVisibility(showPinned, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
            val mini by transition.animateDp({ tween(200) }, label = "lib-mini") { if (it == EnterExitState.Visible) 22.dp else 0.dp }
            val line = Nb.line
            Column(
                Modifier.fillMaxWidth()
                    // El CSS lleva el fondo al 86 % y desenfoque; aquí no hay desenfoque sobre listas (D-176) y va al 94 %.
                    .background(Nb.bg.copy(alpha = 0.94f))
                    .drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = Side, end = Side, top = 6.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(section + " · " + thousands(total), style = NbType.optionTitle.copy(fontWeight = FontWeight.ExtraBold),
                    color = Nb.ink, maxLines = 1, modifier = Modifier.height(mini).semantics { heading() })
                if (!streaming) bars()
                tabRow()
            }
        }
        // `.fscroll`: de 150 desde arriba de la pantalla (120 bajo la barra de estado) a 14 sobre el final de la lista.
        FastScroller(grid, scrollLabels, Modifier.align(Alignment.TopEnd).padding(top = 120.dp, end = 2.dp, bottom = LocalBottomSpace.current + 14.dp),
            trailing = if (tab == Tab.SONGS) 1 else 0)
        if (showFilters) {
            val options: @Composable () -> Unit = {
                FilterOptions(
                    quality = quality, onQuality = { quality = it }, onlyOffline = onlyOffline, onOffline = { onlyOffline = it },
                    tab = tab, albumSort = albumSort, onAlbumSort = { albumSort = it }, songSort = songSort, onSongSort = { songSort = it },
                    artistSort = artistSort, onArtistSort = { artistSort = it },
                )
            }
            if (wide) {
                // En tableta va en la esquina, como las demás hojas, y el velo cubre también el menú.
                val sheets = LocalSheets.current
                DisposableEffect(Unit) {
                    val sheet: @Composable ColumnScope.() -> Unit = { options() }
                    sheets.show(onClose = { showFilters = false }, sheet = sheet)
                    onDispose { sheets.dismiss(sheet) }
                }
            } else {
                BackHandler { showFilters = false }
                Box(Modifier.fillMaxSize().background(Color(0x6B140E12)).clickable(onClick = { showFilters = false }))
                LibraryFilterSheet(Modifier.align(Alignment.BottomCenter), options)
            }
        }
    }
}

/**
 * Verdadero cuando el elemento [anchor] ya pasó por arriba de la lista (más de [threshold] píxeles). Si no está a la vista,
 * se decide por [top]: con el título visible la lista está arriba; sin él, ya se bajó (también tras un salto del
 * desplazamiento rápido).
 */
@Composable
internal fun rememberPinned(grid: LazyGridState, anchor: Any, top: Any, threshold: Int = 0) = remember(grid, threshold) {
    derivedStateOf {
        val v = grid.layoutInfo.visibleItemsInfo
        val a = v.firstOrNull { it.key == anchor }
        if (a != null) a.offset.y < -threshold else v.isNotEmpty() && v.none { it.key == top }
    }
}

/** Ensancha [horizontal] a cada lado del margen de la pantalla: las filas que llegan a los bordes (`margin: 0 -18px`). */
internal fun Modifier.bleed(horizontal: Dp) = layout { measurable, constraints ->
    val extra = horizontal.roundToPx()
    val width = constraints.maxWidth + 2 * extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

internal fun LazyGridScope.full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }

/** Un elemento a todo lo ancho, separado 12 del anterior (`.col { gap: 12px }`). */
private fun LazyGridScope.notice(content: @Composable () -> Unit) = full { Box(Modifier.padding(top = 12.dp)) { content() } }

/** Separación de una portada de la cuadrícula: 12 bajo lo anterior en la primera fila, 14 entre filas (`.grid`). */
internal fun tileTop(index: Int, columns: Int): Dp = if (index < columns) 12.dp else 14.dp

internal fun sourceName(s: SourceRow) = s.label?.takeIf { it.isNotBlank() } ?: s.name.ifBlank { kindName(s.kind) }

@Composable
private fun ActiveFilter(label: String, onRemove: () -> Unit) {
    val description = stringResource(R.string.lib_remove_filter, label)
    Chip(label, Modifier.semantics { contentDescription = description }, selected = true, onClick = onRemove, trailing = LineIcons.Close)
}

/** Sin nada que cumpla el filtro: dice cuál es y ofrece quitarlo. */
@Composable
private fun NothingMatches(noun: Int, quality: QualityFilter, source: String?, onQuality: () -> Unit, onOffline: () -> Unit) {
    val where = source ?: stringResource(R.string.lib_your_library_lower)
    val byQuality = quality != QualityFilter.ALL
    val body = if (byQuality) stringResource(noun, stringResource(quality.label), where) else stringResource(R.string.lib_nothing_offline, where)
    EmptyState(stringResource(R.string.lib_nothing_title), Modifier.padding(top = 12.dp), body = body) {
        SecondaryButton(stringResource(if (byQuality) R.string.lib_show_all_qualities else R.string.lib_show_everything),
            if (byQuality) onQuality else onOffline)
    }
}

/** Esqueleto de la pestaña mientras carga (`skGrid` para portadas, `skList(7)` para filas). */
private fun LazyGridScope.librarySkeleton(columns: Int, tiles: Boolean) {
    if (tiles) {
        items(4) { i -> SkeletonTile(Modifier.padding(top = tileTop(i, columns))) }
    } else items(7, span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Skeleton(Modifier.size(44.dp), RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp), RoundedCornerShape(7.dp))
                Skeleton(Modifier.fillMaxWidth(0.4f).height(12.dp), RoundedCornerShape(6.dp))
            }
        }
    }
}

@Composable
internal fun SkeletonTile(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(150.dp), RoundedCornerShape(18.dp))
        Skeleton(Modifier.fillMaxWidth(0.7f).height(14.dp), RoundedCornerShape(7.dp))
        Skeleton(Modifier.fillMaxWidth(0.5f).height(12.dp), RoundedCornerShape(6.dp))
    }
}

/** Una portada de la cuadrícula (`.alb`): cuadrada con sombra, título de 14 y detalle de 12,5 que puede ocupar dos líneas. */
@Composable
internal fun LibraryGridTile(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier, onClickLabel: String? = null,
    cover: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit, detail: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clickable(onClickLabel = onClickLabel, onClick = onClick), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).nbShadow(NbShadows.tile, shape).clip(shape), content = cover)
        Text(title, style = NbType.coverTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).cssLineBox(NbType.coverTitle))
        detail()
    }
}

/** Puntos de copias: un color por fuente (D-175); si hay dos fuentes del mismo tipo, el de la primera. */
@Composable
private fun sourceKindColors(sources: List<SourceRow>): Map<String, Color> =
    ALL_KINDS.associateWith { kind -> sources.firstOrNull { it.kind == kind }?.let { Nb.sourceColor(it) } ?: kindColor(kind) }

private fun copyColors(a: AlbumRow, colors: Map<String, Color>): List<Color> =
    ALL_KINDS.filter { it in a.kinds.orEmpty().split(',') }.map { colors.getValue(it) }

/** Los puntos de copias de cada álbum, para las páginas que no tienen ya las fuentes a mano. */
@Composable
internal fun albumCopyColors(library: Library): (AlbumRow) -> List<Color> {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val colors = sourceKindColors(sources)
    return { copyColors(it, colors) }
}

/** Un álbum (`albTile`): artista, calidad y, con más de una copia, sus puntos y la cuenta en la misma línea. */
@Composable
internal fun LibraryAlbumTile(a: AlbumRow, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    val quality = albumQuality(a)
    val copies = if (colors.size > 1) stringResource(R.string.lib_copies, colors.size) else null
    val lead = a.artist + (quality?.detail?.takeIf { it.isNotBlank() }?.replace(",", ".")?.let { " · $it" } ?: "")
    LibraryGridTile(a.title, onClick, modifier, cover = {
        ArtImage(a.artPath, Modifier.matchParentSize(), corner = 16.dp)
        quality?.tier?.label?.takeIf { it.isNotBlank() }?.let { QualityBadge(it, Modifier.align(Alignment.BottomStart).padding(8.dp)) }
    }) {
        val text = buildAnnotatedString {
            append(lead)
            if (copies != null) {
                append(" · ")
                appendInlineContent("dots", "●".repeat(colors.size))
                append(" $copies")
            }
        }
        val width = with(LocalDensity.current) { (7.dp * colors.size + 3.dp * (colors.size - 1).coerceAtLeast(0)).toSp() }
        val height = with(LocalDensity.current) { 7.dp.toSp() }
        Text(text, style = NbType.secondary.tabular(), inlineContent = mapOf(
            "dots" to InlineTextContent(Placeholder(width, height, PlaceholderVerticalAlign.TextCenter)) { CopyDots(colors) },
        ))
    }
}

/** Un artista (`.li`): foto redonda de 52, nombre, cuántos álbumes y canciones, y la flecha. */
@Composable
private fun LibraryArtistRow(a: ArtistRow, modifier: Modifier, onClick: () -> Unit) {
    ListRow(a.name, modifier,
        secondary = qty(R.plurals.albums, a.albums, thousands(a.albums)) + " · " + qty(R.plurals.songs, a.tracks, thousands(a.tracks)),
        leading = { ArtistAvatar(a, 52.dp) },
        trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) },
        onClick = onClick)
}

/** Una canción (`songRow`): portada de 44, título (en verde si es la que suena), artista y formato (o [note]), copias y ⋮. */
@Composable
internal fun LibrarySongRow(s: SongRow, artPath: String?, dots: List<Color>, actions: SongActions, modifier: Modifier, note: String? = null,
                            onClick: () -> Unit) {
    val library = LocalTidalLibrary.current
    val q = if (s.tidalOnly && library != null) {
        val audio by remember(library, s.id) { library.tidalSongAudio(s.id) }.collectAsState(null)
        audio?.badge(cover = true)
    } else if (s.tidalOnly) null else qualityOf(s.rate, s.bits, s.dsd, s.formats, s.kbps)
    val format = listOfNotNull(q?.format?.uppercase(), q?.detail?.replace(",", ".")).filter { it.isNotBlank() }.joinToString(" ")
    val sub = listOf(s.artist, note ?: format).filter { it.isNotBlank() }.joinToString(" · ")
    SongRowView(s.id, s.title, sub, artPath, dots, actions, SongMenuOptions(), modifier, onClick)
}

/** La fila de una canción con portada: la de Library y la de los artistas. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SongRowView(id: Long, title: String, sub: String, artPath: String?, dots: List<Color>, actions: SongActions, options: SongMenuOptions,
                         modifier: Modifier = Modifier, onClick: () -> Unit) {
    val playing = actions.playing() == id
    // Mantener presionada: los metadatos de la canción (D-144).
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp)
        .combinedClickable(onClick = onClick, onLongClickLabel = str(R.string.see_info), onLongClick = { actions.info(id) })
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(artPath, Modifier.size(44.dp), corner = 12.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = if (playing) Nb.good else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = NbType.secondary.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (dots.isNotEmpty()) CopyDots(dots)
        IconButton44(LineIcons.More, str(R.string.more_options_x, title), { actions.menu(id, options) }, plain = true)
    }
}

/** La pestaña Folders (`.grp`): cada fuente con su carpeta, o el aviso de que no tiene. */
@Composable
private fun SourceFolders(sources: List<SourceRow>, actions: SongActions) {
    GlassGroup(Modifier.fillMaxWidth()) {
        sources.forEachIndexed { index, s ->
            if (index > 0) GroupDivider()
            val hasFolders = !hasNoFolders(s.kind)
            val detail = if (hasFolders) sourceDetail(s).ifBlank { s.name } else str(R.string.lib_no_folders_short)
            ListRow(sourceName(s), secondary = detail, secondaryLines = if (hasFolders) 1 else 2,
                leading = { RowIcon(if (hasFolders) LineIcons.Folder else LineIcons.Info, iconSize = 18.dp) },
                trailing = if (!hasFolders) null else {
                    { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) }
                },
                onClick = if (!hasFolders) null else { { actions.open(Page.Folder(s.id, "", sourceName(s))) } })
        }
    }
}

/** Streaming sin una cuenta conectada. */
@Composable
private fun ConnectStreaming(onConnect: () -> Unit) {
    EmptyState(stringResource(R.string.td_connect_title), body = stringResource(R.string.td_connect_body), icon = LineIcons.Tidal, vertical = 72.dp) {
        PrimaryButton(stringResource(R.string.ts_connect_tidal), onConnect)
        Text(stringResource(R.string.td_connect_need), style = NbType.sub, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ScanCard(source: SourceRow?, st: ScanState) {
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val what = if (st.detail == "Portadas") str(R.string.lib_covers) else str(R.string.lib_reading_tags)
        Text(
            (source?.name?.let { "$it · " } ?: "") + when (st.phase) {
                ScanState.Phase.READING -> str(R.string.lib_scan_progress, what, st.done, st.total)
                else -> str(R.string.lib_scan_finding, st.done)
            },
            style = NbType.sub.tabular(), color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        ThinProgress(if (st.total > 0) st.done.toFloat() / st.total else null)
        if (st.detail.startsWith("La biblioteca ya está armada")) Text(str(R.string.lib_scan_browse), style = NbType.secondary)
    }
}

/** La hoja «Filter and sort» (`SH.filter`) en el teléfono; en tableta, [FilterOptions] va en la hoja común. */
@Composable
private fun LibraryFilterSheet(modifier: Modifier, options: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // `.sheet`: como mucho el 86 % del alto; si no entra, se desplaza.
        SheetSurface(Modifier.heightIn(max = maxHeight * 0.86f).pointerInput(Unit) { detectTapGestures { } }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { options() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterOptions(
    quality: QualityFilter, onQuality: (QualityFilter) -> Unit, onlyOffline: Boolean, onOffline: (Boolean) -> Unit,
    tab: Tab, albumSort: AlbumSort, onAlbumSort: (AlbumSort) -> Unit, songSort: SongSort, onSongSort: (SongSort) -> Unit,
    artistSort: ArtistSort, onArtistSort: (ArtistSort) -> Unit,
) {
    Text(str(R.string.lib_filter_sort), style = NbType.section, color = Nb.ink, modifier = Modifier.semantics { heading() })
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SheetLabel(str(R.string.lib_quality_header))
        // `.chips` dentro de la hoja: conserva su relleno de 2×18.
        FlowRow(Modifier.padding(horizontal = 18.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            QualityFilter.entries.forEach { q -> Chip(str(q.label), selected = quality == q, onClick = { onQuality(q) }) }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(str(R.string.lib_offline_only), style = NbType.optionTitle, color = Nb.ink)
            Text(str(R.string.lib_offline_only_detail), style = NbType.secondary)
        }
        Toggle(onlyOffline, onOffline, label = str(R.string.lib_offline_only))
    }
    // `.glab` queda a 4 de sus opciones (10 de hueco menos 6 de margen).
    fun label(id: Int) = @Composable { SheetLabel(str(id)) }
    when (tab) {
        Tab.ALBUMS -> SheetGroup(label(R.string.lib_sort_albums_by)) {
            AlbumSort.entries.forEach { o -> RadioRow(str(o.label), albumSort == o, { onAlbumSort(o) }) }
        }
        Tab.SONGS -> SheetGroup(label(R.string.lib_sort_songs_by)) {
            SongSort.entries.forEach { o -> RadioRow(str(o.label), songSort == o, { onSongSort(o) }) }
        }
        Tab.ARTISTS -> SheetGroup(label(R.string.lib_sort_artists_by)) {
            ArtistSort.entries.forEach { o -> RadioRow(str(o.label), artistSort == o, { onArtistSort(o) }) }
        }
        else -> {}
    }
}

@Composable
private fun SheetGroup(label: @Composable () -> Unit, options: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { label(); Column(content = options) }

/** `.glab`: rótulo en mayúsculas con 6 de sangría. */
@Composable
private fun SheetLabel(text: String) =
    Text(text.uppercase(), style = NbType.overline, color = Nb.muted, modifier = Modifier.padding(horizontal = 6.dp))
