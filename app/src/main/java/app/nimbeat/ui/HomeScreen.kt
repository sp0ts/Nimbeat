package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.flowOf
import app.nimbeat.library.db.SourceKind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll

/**
 * Inicio (D-121, fase 3d): lo que suena, seguir escuchando (historial), agregados recientemente y para redescubrir
 * (álbumes al azar que no sonaron hace poco).
 */
@Composable
fun HomeScreen(library: Library, player: Player, nav: Navigation, actions: SongActions, ui: UiSettings) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val plays by remember { library.dao.recentAlbums(40) }.collectAsState(emptyList())
    val seed = rememberSaveable { (0..Int.MAX_VALUE).random() }
    val byId = remember(albums) { albums.associateBy { it.id } }
    val recent = remember(plays, byId) { plays.mapNotNull { byId[it.albumId] }.take(12) }
    val added = remember(albums) { albums.sortedByDescending { it.addedAt }.take(12) }
    val rediscover = remember(albums, plays, seed) {
        val heard = plays.map { it.albumId }.toSet()
        albums.filter { it.id !in heard }.ifEmpty { albums }.shuffled(kotlin.random.Random(seed)).take(12)
    }
    // Se leen fuera de la lista: las filas condicionales cambian con la composición, no a mitad de una medida.
    val idle = player.current == null
    val setupDone = ui.setupDone
    val hasSources = sources.isNotEmpty()
    val empty = count == 0
    val hasRecent = recent.isNotEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item {
            // Saludo chico y una línea con el estado real de la biblioteca (D-159, H-2). La salida va en el minirreproductor.
            Text(greeting(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.muted)
            Text("Nimbeat", fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.semantics { heading() })
            StatusLine(sources, scans) { nav.openSettings(SettingsPage.Sources) }
        }
        if (!setupDone) item(key = "setup") { Box(Modifier.padding(top = 12.dp)) { FinishSetupCard(ui) } }
        // Retomar (D-159, H-1): solo si no hay cola; con cola, el minirreproductor ya la muestra.
        if (idle) recent.firstOrNull()?.let { a ->
            item(key = "resume") {
                SectionLabel(stringResource(R.string.home_resume))
                NbCard(onClick = { nav.openLibrary(Page.Album(a.id)) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ArtImage(a.artPath, Modifier.size(64.dp), corner = 12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(a.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.artist, fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val playLabel = stringResource(R.string.play_item, a.title)
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Nb.accent)
                            .clickable(onClickLabel = playLabel) { actions.playAlbums(listOf(a.id), false) }
                            .semantics { contentDescription = playLabel }, contentAlignment = Alignment.Center) {
                            Icon(TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
        // Tu biblioteca (D-157, R-13): la nube de fuentes proporcional a las canciones y su leyenda.
        if (hasSources) item(key = "cloud") {
            SectionLabel(stringResource(R.string.home_your_library))
            SourceCloudCard(sources, count, scans, onSource = { ui.selectLibrary(it); nav.select(MainTab.LIBRARY) },
                onSources = { nav.openSettings(SettingsPage.Sources) })
        }
        if (empty) {
            item(key = "empty") {
                SectionLabel(stringResource(R.string.home_your_music))
                NbCard(spacing = 10.dp) {
                    Text(stringResource(R.string.home_empty_title), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text(stringResource(R.string.home_empty_body),
                        fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                    Actions { TextAction(stringResource(R.string.add_music), { nav.openSettings(SettingsPage.Sources) }) }
                }
            }
            return@LazyColumn
        }
        if (hasRecent) item(key = "recent") { AlbumShelf(stringResource(R.string.home_keep_listening), recent, nav, actions) }
        // "Ver todo" lleva a su vista (D-159, H-4): los álbumes de la biblioteca ordenados por fecha de llegada.
        item(key = "added") { AlbumShelf(stringResource(R.string.home_recently_added), added, nav, actions, seeAll = { LibraryJump.view = LibraryJump.ADDED; nav.openLibrary(Page.Home) }) }
        item(key = "rediscover") { AlbumShelf(stringResource(R.string.home_rediscover), rediscover, nav, actions) }
    }
}

/** La línea de estado de Inicio: el problema más importante primero, luego lo que se está actualizando. */
@Composable
private fun StatusLine(sources: List<app.nimbeat.library.db.SourceRow>, scans: Map<Long, app.nimbeat.library.scan.ScanState>, onSources: () -> Unit) {
    if (sources.isEmpty()) return
    val broken = sources.firstOrNull { it.lastError != null }
    val scanning = sources.firstOrNull { scans[it.id]?.running == true }
    val (text, color) = when {
        broken != null -> stringResource(R.string.status_needs_attention, broken.label ?: broken.name) to Nb.danger
        scanning != null -> {
            val st = scans[scanning.id]
            val pct = st?.takeIf { it.total > 0 }?.let { " · ${it.done * 100 / it.total} %" } ?: ""
            stringResource(R.string.status_updating, scanning.label ?: scanning.name) + pct to Nb.warn
        }
        sources.size == 1 -> stringResource(R.string.status_one_ok) to Nb.good
        else -> stringResource(R.string.status_all_ok, sources.size) to Nb.good
    }
    Row(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.open_sources), onClick = onSources)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Nb.text)
    }
}

/**
 * Nube de fuentes (D-157): un círculo por fuente, con el área proporcional a sus canciones, y la leyenda con las 4
 * más grandes y "+N más" (D-159, H-3). Tocar una fuente abre la Biblioteca filtrada por ella.
 */
@Composable
private fun SourceCloudCard(sources: List<app.nimbeat.library.db.SourceRow>, total: Int, scans: Map<Long, app.nimbeat.library.scan.ScanState>,
                            onSource: (Long) -> Unit, onSources: () -> Unit) {
    val sorted = remember(sources) { sources.sortedByDescending { it.files } }
    NbCard(padding = 16.dp, spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SourceCloud(sorted, Modifier.size(112.dp))
            Column(Modifier.weight(1f)) {
                Text(pluralStringResource(R.plurals.songs, total, thousands(total)), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(pluralStringResource(R.plurals.cloud_from_sources, sources.size, sources.size), fontSize = 13.sp, lineHeight = 18.sp, color = Nb.muted)
            }
        }
        sorted.take(4).forEach { s ->
            val scan = scans[s.id]?.takeIf { it.running }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.open_item, s.label ?: s.name)) { onSource(s.id) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(12.dp).background(Nb.sourceColor(s), CircleShape))
                Text(s.label ?: s.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(when {
                    s.lastError != null -> stringResource(R.string.source_has_problems)
                    scan != null -> stringResource(R.string.source_updating)
                    else -> "%,d".format(s.files)
                }, fontSize = 12.sp, fontFamily = Mono, color = if (s.lastError != null) Nb.danger else Nb.muted)
            }
        }
        Actions {
            if (sorted.size > 4) TextAction(stringResource(R.string.n_more, sorted.size - 4), onSources)
            TextAction(stringResource(R.string.sources_link), onSources)
        }
    }
}

/** Los círculos de la nube: el más grande al centro y los demás alrededor; las fuentes muy chicas se juntan en "otras". */
@Composable
private fun SourceCloud(sorted: List<app.nimbeat.library.db.SourceRow>, modifier: Modifier) {
    val colors = sorted.map { Nb.sourceColor(it) }
    val others = sorted.getOrNull(4)?.let { Nb.sourceColor(it) } ?: Nb.muted
    androidx.compose.foundation.Canvas(modifier.semantics { contentDescription = str(R.string.sources_colon) + sorted.joinToString { it.label ?: it.name } }) {
        val total = sorted.sumOf { it.files }.coerceAtLeast(1).toFloat()
        val main = sorted.take(4)
        val rest = sorted.drop(4).sumOf { it.files }
        val max = size.minDimension * 0.42f
        val spots = listOf(0.42f to 0.48f, 0.76f to 0.30f, 0.74f to 0.74f, 0.22f to 0.82f, 0.18f to 0.20f)
        fun r(n: Int) = (max * kotlin.math.sqrt(n / total)).coerceAtLeast(size.minDimension * 0.07f)
        main.forEachIndexed { i, s ->
            val (x, y) = spots[i]
            drawCircle(colors[i].copy(alpha = 0.85f), r(s.files), androidx.compose.ui.geometry.Offset(size.width * x, size.height * y))
        }
        if (rest > 0) drawCircle(others.copy(alpha = 0.6f), r(rest), androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.20f))
    }
}

@Composable
private fun greeting(): String = stringResource(when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.greeting_morning
    in 12..19 -> R.string.greeting_afternoon
    else -> R.string.greeting_evening
})

/** Una fila de álbumes que se desliza de lado: tocar abre el álbum; el botón lo reproduce. */
@Composable
private fun AlbumShelf(title: String, list: List<app.nimbeat.library.db.AlbumRow>, nav: Navigation, actions: SongActions, seeAll: (() -> Unit)? = null) {
    if (list.isEmpty()) return
    Column {
        if (seeAll == null) SectionLabel(title)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(title, Modifier.weight(1f))
            TextAction(stringResource(R.string.see_all_link), seeAll)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { a ->
                val playLabel = stringResource(R.string.play_item, a.title)
                Column(Modifier.width(132.dp).clickable(onClickLabel = stringResource(R.string.open_item, a.title)) { nav.openLibrary(Page.Album(a.id)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))) {
                        ArtImage(a.artPath, Modifier.matchParentSize())
                        CoverBadges(qualityOf(a.rate, a.bits, a.dsd, a.formats, a.kbps), compact = true)
                        // Área táctil de 44 dp (E11) con el círculo visible de 34 dp.
                        Box(Modifier.align(Alignment.TopEnd).padding(1.dp).size(44.dp).clip(CircleShape)
                            .clickable(onClickLabel = playLabel) { actions.playAlbums(listOf(a.id), false) }
                            .semantics { contentDescription = playLabel },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(34.dp).background(Nb.accent, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(a.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(a.artist, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** Chip con la salida actual (DAC o Android). Abre Ajustes › Salidas. */
@Composable
internal fun OutputChip(player: Player, onClick: () -> Unit) {
    val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val label = player.target?.let(player::nameOf) ?: player.deviceLabel
    Row(
        Modifier.background(Nb.surface, RoundedCornerShape(50)).border(1.dp, Nb.surface2, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(if (exclusive || player.target != null) Nb.good else Nb.muted, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { contentDescription = "Salida: $label" })
    }
}

/**
 * Buscar (D-121, 3b): artistas, álbumes y canciones agrupados; sin tildes ni mayúsculas. Con Tidal conectado (D-132),
 * eliges dónde buscar y, en "Todo" o "Tidal", se suman los resultados del catálogo de Tidal.
 */
@Composable
fun SearchScreen(library: Library, actions: SongActions) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf<String?>(null) }   // null = todo; si no, un tipo de fuente
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val tidal by library.tidal.state.collectAsState()
    val kinds = remember(sources) { ALL_KINDS.filter { k -> sources.any { it.kind == k } } }
    val where = scope?.takeIf { it in kinds }
    val blank = Library.ftsQuery(query).isBlank()
    val songs by remember(query, where) { if (blank) flowOf(emptyList()) else library.search(query, where) }.collectAsState(emptyList())
    val artists by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchArtists(query, where) }.collectAsState(emptyList())
    val albums by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchAlbums(query, where) }.collectAsState(emptyList())
    val catalogOn = tidal.connected && (where == null || where == SourceKind.TIDAL)
    val catalog = rememberTidalSearch(library, if (blank) "" else query, catalogOn)
    var allArtists by rememberSaveable(query, where) { mutableStateOf(false) }
    var allSongs by rememberSaveable(query, where) { mutableStateOf(false) }
    // Los textos se leen aquí: dentro de la lista no hay contexto de composición.
    val sectionLabel = when (where) {
        null -> stringResource(R.string.search_in_library)
        SourceKind.TIDAL -> stringResource(R.string.search_in_library_tidal)
        else -> stringResource(R.string.search_in, kindName(where))
    }
    val catalogLabel = stringResource(R.string.search_tidal_catalog)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { ScreenTitle(stringResource(R.string.tab_search)) }
        item {
            Spacer(Modifier.height(14.dp))
            // Al abrir Buscar sin texto, el campo toma el foco y aparece el teclado (D-162, S-4).
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
            SearchField(query, { query = it }, focus = focus, placeholder = when (where) {
                null -> stringResource(if (tidal.connected) R.string.search_hint_tidal else R.string.search_hint)
                SourceKind.LOCAL -> stringResource(R.string.search_hint_phone)
                else -> stringResource(R.string.search_hint_in, kindName(where))
            })
        }
        if (kinds.size > 1) item {
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScopeChip(stringResource(R.string.search_scope_all), null, where == null) { scope = null }
                kinds.forEach { k -> ScopeChip(kindName(k), k, where == k) { scope = k } }
            }
        }
        if (blank) {
            item { Text(stringResource(R.string.search_tip), fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 14.dp)) }
            return@LazyColumn
        }
        val mine = songs.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty()
        if (!mine && !catalogOn) {
            item { Text(stringResource(R.string.search_no_results, query), fontSize = 14.sp, color = Nb.soft, modifier = Modifier.padding(top = 14.dp)) }
            return@LazyColumn
        }
        val label = sectionLabel
        if (!mine) item { SectionLabel(label); Text(stringResource(R.string.search_nothing_here, query), fontSize = 13.sp, color = Nb.soft) }
        // Mejor resultado con Play (D-162, S-1): el artista o álbum cuyo nombre empieza como lo escrito; si no, lo primero.
        // No se repite abajo, en su sección.
        val top = bestMatch(query, artists, albums, songs)
        if (top != null) item {
            SectionLabel(stringResource(R.string.search_top_result))
            TopResultCard(top, actions, songs, albums)
        }
        val shownArtists = artists.filter { top !is Top.Artist || it.id != top.a.id }
        val shownAlbums = albums.filter { top !is Top.Album || it.id != top.a.id }
        val shownSongs = songs.filter { top !is Top.Song || it.id != top.t.id }
        // 3 por sección y "Ver todo (N)" (D-162, S-3); se abre en el lugar y vuelve a cerrarse.
        if (shownArtists.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.search_section_artists, label)) }
            items(if (allArtists) shownArtists else shownArtists.take(3), key = { "ar${it.id}" }) { a -> ArtistRowView(a) { actions.open(Page.Artist(a.id, a.name)) } }
            if (shownArtists.size > 3) item { SeeAllToggle(allArtists, shownArtists.size) { allArtists = !allArtists } }
        }
        if (shownAlbums.isNotEmpty()) item {
            SectionLabel(stringResource(R.string.search_section_albums, label))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shownAlbums, key = { "al${it.id}" }) { a -> Box(Modifier.width(132.dp)) { AlbumTile(a) { actions.open(Page.Album(a.id)) } } }
            }
        }
        if (shownSongs.isNotEmpty()) {
            item { SectionLabel(label + " · " + pluralStringResource(R.plurals.songs, shownSongs.size, thousands(shownSongs.size))) }
            itemsIndexed(if (allSongs) shownSongs else shownSongs.take(3), key = { _, t -> "t${t.id}" }) { _, t ->
                TrackLine(t, actions) { actions.play(songs.map { it.id }, songs.indexOf(t), false) }
            }
            if (shownSongs.size > 3) item { SeeAllToggle(allSongs, shownSongs.size) { allSongs = !allSongs } }
        }
        if (catalogOn) tidalSearchResults(library, catalog, actions, catalogLabel)
    }
}

private sealed interface Top {
    data class Artist(val a: app.nimbeat.library.db.ArtistRow) : Top
    data class Album(val a: app.nimbeat.library.db.AlbumRow) : Top
    data class Song(val t: app.nimbeat.library.db.TrackEntity) : Top
}

private fun bestMatch(query: String, artists: List<app.nimbeat.library.db.ArtistRow>, albums: List<app.nimbeat.library.db.AlbumRow>,
                      songs: List<app.nimbeat.library.db.TrackEntity>): Top? {
    val q = app.nimbeat.library.Names.key(query)
    fun starts(name: String) = q.isNotEmpty() && app.nimbeat.library.Names.key(name).startsWith(q)
    artists.firstOrNull { starts(it.name) }?.let { return Top.Artist(it) }
    albums.firstOrNull { starts(it.title) }?.let { return Top.Album(it) }
    songs.firstOrNull { starts(it.title) }?.let { return Top.Song(it) }
    return albums.firstOrNull()?.let(Top::Album) ?: songs.firstOrNull()?.let(Top::Song) ?: artists.firstOrNull()?.let(Top::Artist)
}

@Composable
private fun TopResultCard(top: Top, actions: SongActions, songs: List<app.nimbeat.library.db.TrackEntity>, albums: List<app.nimbeat.library.db.AlbumRow>) {
    val (title, sub) = when (top) {
        is Top.Artist -> top.a.name to stringResource(R.string.search_kind_artist) + " · " + pluralStringResource(R.plurals.songs, top.a.tracks, thousands(top.a.tracks))
        is Top.Album -> top.a.title to stringResource(R.string.search_kind_album) + " · " + top.a.artist
        is Top.Song -> top.t.title to stringResource(R.string.search_kind_song) + " · " + top.t.artist
    }
    val open = {
        when (top) {
            is Top.Artist -> actions.open(Page.Artist(top.a.id, top.a.name))
            is Top.Album -> actions.open(Page.Album(top.a.id))
            is Top.Song -> actions.open(Page.Album(top.t.albumId))
        }
    }
    NbCard(onClick = open, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (top) {
                is Top.Artist -> ArtistAvatar(top.a, 64.dp)
                is Top.Album -> ArtImage(top.a.artPath, Modifier.size(64.dp), corner = 12.dp)
                is Top.Song -> ArtImage(albums.firstOrNull { it.id == top.t.albumId }?.artPath, Modifier.size(64.dp), corner = 12.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // El artista no tiene una acción de "reproducir todo" en la app: se abre (no se inventa una función).
            if (top !is Top.Artist) {
                val label = stringResource(R.string.play_item, title)
                Box(Modifier.size(52.dp).clip(CircleShape).background(Nb.accent)
                    .clickable(onClickLabel = label) {
                        when (top) {
                            is Top.Album -> actions.playAlbums(listOf(top.a.id), false)
                            is Top.Song -> actions.play(songs.map { it.id }, songs.indexOf(top.t).coerceAtLeast(0), false)
                            else -> Unit
                        }
                    }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                    Icon(TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SeeAllToggle(open: Boolean, total: Int, onClick: () -> Unit) {
    Box(Modifier.padding(top = 2.dp, bottom = 4.dp)) { TextAction(if (open) stringResource(R.string.see_less) else stringResource(R.string.see_all_n, total), onClick) }
}

/** Un filtro de Buscar: dónde buscar, con la sigla de la fuente. */
@Composable
private fun ScopeChip(text: String, kind: String?, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        // 44 dp para tocar (E11); la pastilla visible sigue en 32 dp.
        Modifier.height(44.dp).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(vertical = 6.dp)
            .clip(shape).background(if (on) Nb.selected else Nb.surface, shape)
            .border(1.dp, if (on) (kind?.let(::kindColor) ?: Nb.accent).copy(alpha = 0.6f) else Nb.line, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (kind != null) SourceMark(kind) else Icon(LineIcons.Unified, null, tint = Nb.accent, modifier = Modifier.size(14.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.text else Nb.soft)
    }
}

/** Campo de búsqueda redondeado de la maqueta. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, focus: FocusRequester? = null) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).background(Nb.surface, RoundedCornerShape(22.dp))
            .border(1.dp, Nb.selected.copy(alpha = 0.7f), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LineIcons.Search, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = Nb.muted, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 14.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().let { m -> focus?.let { m.focusRequester(it) } ?: m }
                    .semantics { contentDescription = placeholder })
        }
        if (value.isNotEmpty()) IconTap(LineIcons.Close, str(R.string.delete), { onChange("") }, tint = Nb.muted)
    }
}

/** "1 canción", "4.318 canciones". */
internal fun plural(n: Int, one: String, many: String) = "${thousands(n)} ${if (n == 1) one else many}"
