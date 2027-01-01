package app.nimbeat.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.OWN_KIND
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SearchField
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.SourceChips
import app.nimbeat.ui.components.TextLink
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** Las secciones de Search con vista completa («See all», `V.sall`). */
enum class SearchSection { ARTISTS, ALBUMS, SONGS }

/** Cuántos resultados de cada sección se ven en Search (D-162); el resto está en «See all». */
private const val PER_SECTION = 3

/**
 * Lo encontrado en la biblioteca, con la búsqueda que lo produjo: así se sabe si ya es de lo que está escrito. Las tres
 * listas llegan juntas: mientras se escribe se ve lo anterior entero, nunca mezclado con lo nuevo.
 */
private class Found(
    val key: Pair<String, String?>?,
    val songs: List<TrackEntity> = emptyList(), val artists: List<ArtistRow> = emptyList(), val albums: List<AlbumRow> = emptyList(),
)

/**
 * Search (`V.search`, D-270): campo, chips de dónde buscar y, sin texto, las búsquedas recientes; con texto, el mejor
 * resultado, tres por sección y, con Tidal conectado (D-132), su catálogo. Al buscar en todo con música propia y de Tidal, los
 * resultados van en dos grupos, Mi música y Streaming (D-349). [seeAll] es la vista completa de una sección.
 */
@Composable
fun SearchScreen(
    library: Library, actions: SongActions, ui: UiSettings, seeAll: SearchSection?, onSeeAll: (SearchSection) -> Unit, onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf<String?>(null) }   // null = todo; si no, un tipo de fuente u OWN_KIND
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val tidal by library.tidal.state.collectAsState()
    val kinds = remember(sources) { sources.map { it.kind }.distinct() }
    // Con música propia y de Tidal se elige entre las dos partes y, si hay varias, entre las fuentes propias.
    val ownKinds = kinds.filter { it != SourceKind.TIDAL }
    val split = ownKinds.isNotEmpty() && SourceKind.TIDAL in kinds
    val scopes = if (split) listOf(OWN_KIND, SourceKind.TIDAL) + ownKinds.takeIf { it.size > 1 }.orEmpty() else kinds
    val where = scope?.takeIf { it in scopes }
    val blank = Library.ftsQuery(query).isBlank()
    val key = query to where
    fun foundIn(kind: String?) = combine(library.search(query, kind), library.searchArtists(query, kind), library.searchAlbums(query, kind)) { t, ar, al ->
        Found(query to kind, t, ar, al)
    }
    val found by remember(query, where) { if (blank) flowOf(Found(key)) else foundIn(where) }.collectAsState(Found(null))
    val grouped = split && where == null && !blank && seeAll == null
    val groups by remember(query, grouped) {
        if (!grouped) flowOf(null) else combine(foundIn(OWN_KIND), foundIn(SourceKind.TIDAL)) { own, streaming -> own to streaming }
    }.collectAsState(null)
    val songs = if (blank) emptyList() else found.songs
    val artists = if (blank) emptyList() else found.artists
    val albums = if (blank) emptyList() else found.albums
    // Las consultas responden en otro hilo: hasta entonces no se puede decir que no hay nada.
    val pending = found.key != key || grouped && groups?.first?.key?.first != query
    var retry by remember { mutableIntStateOf(0) }
    val catalogOn = tidal.connected && (where == null || where == SourceKind.TIDAL)
    val catalog = rememberTidalSearch(library, if (blank) "" else query, catalogOn && seeAll == null, retry)
    LaunchedEffect(query) { if (!blank) { kotlinx.coroutines.delay(700); ui.rememberSearch(query) } }

    // Portada y fuentes de cada canción salen de su álbum, esté o no entre los álbumes encontrados.
    val allAlbums by remember { library.dao.albums() }.collectAsState(emptyList())
    val albumById = remember(allAlbums) { allAlbums.associateBy { it.id } }
    val colorsOf = albumCopyColors(library)
    fun scopeName(kind: String) = if (split && (kind == OWN_KIND || kind == SourceKind.TIDAL)) sectionName(streaming = kind == SourceKind.TIDAL) else
        sources.firstOrNull { it.kind == kind }?.let { it.label?.takeIf { l -> l.isNotBlank() } ?: it.name.ifBlank { kindName(kind) } }
            ?: kindName(kind)

    // Mejor resultado con Play (D-162, S-1): no se repite abajo, en su sección.
    val top = bestMatch(found.key?.first ?: query, artists, albums, songs)
    val shownArtists = artists.filter { top !is Top.Artist || it.id != top.a.id }
    val shownAlbums = albums.filter { top !is Top.Album || it.id != top.a.id }
    val shownSongs = songs.filter { top !is Top.Song || it.id != top.t.id }
    /** Las filas de un grupo: lo mejor de cada clase, sin repetir el mejor resultado. */
    val ownGroup = groups?.first?.let { Group(it, top) }
    val streamingGroup = groups?.second?.let { Group(it, top) }
    val visible = when (seeAll) {
        SearchSection.SONGS -> songs
        null -> if (grouped) ownGroup?.songs.orEmpty() + streamingGroup?.songs.orEmpty() + listOfNotNull((top as? Top.Song)?.t) else shownSongs.take(PER_SECTION) + listOfNotNull((top as? Top.Song)?.t)
        else -> emptyList()
    }
    val ids = visible.map { it.id }.distinct()
    val songRows by remember(ids) {
        if (ids.isEmpty()) flowOf(emptyList()) else library.dao.songRows(ids)
    }.collectAsState(emptyList())
    val rowById = remember(songRows) { songRows.associateBy { it.id } }
    val row: (TrackEntity) -> SongRow = { t -> rowById[t.id] ?: provisionalRow(t, albumById[t.albumId]) }
    val songItem: @Composable (TrackEntity, Modifier) -> Unit = { t, modifier ->
        LibrarySongRow(row(t), albumById[t.albumId]?.artPath, albumById[t.albumId]?.let(colorsOf).orEmpty(), actions, modifier) {
            // Una canción de un grupo puede no estar entre las primeras de toda la búsqueda: entonces suena sola.
            val at = songs.indexOfFirst { it.id == t.id }
            if (at >= 0) actions.play(songs.map { it.id }, at, false) else actions.play(listOf(t.id), 0, false)
        }
    }
    val artistItem: @Composable (ArtistRow, Modifier) -> Unit = { a, modifier ->
        SearchRow(a.name, stringResource(R.string.search_kind_artist) + " · " + pluralStringResource(R.plurals.albums, a.albums, thousands(a.albums)),
            modifier, leading = { ArtistAvatar(a, 48.dp) }) { actions.open(Page.Artist(a.id, a.name)) }
    }
    val albumItem: @Composable (AlbumRow, Modifier) -> Unit = { a, modifier ->
        val kind = if (grouped) stringResource(R.string.search_kind_album) else null   // en un grupo van mezclados con lo demás
        val detail = albumQuality(a)?.detail?.takeIf { it.isNotBlank() }?.replace(",", ".")
        val colors = colorsOf(a)
        SearchRow(a.title, listOfNotNull(kind, a.artist.takeIf { it.isNotBlank() }, a.year.takeIf { it > 0 }?.toString(), detail).joinToString(" · "),
            modifier, leading = { ArtImage(a.artPath, Modifier.size(48.dp), corner = 12.dp, px = 200) },
            trailing = if (colors.isEmpty()) null else ({ CopyDots(colors, label = stringResource(R.string.search_sources)) }),
            clickLabel = stringResource(R.string.open_x, a.title)) { actions.open(Page.Album(a.id)) }
    }

    val mainList = rememberLazyListState()
    // El teclado no tapa el final: lo que ocupa de más que la barra y el minirreproductor se deja libre.
    val keyboard = (WindowInsets.ime.asPaddingValues().calculateBottomPadding() - LocalBottomSpace.current).coerceAtLeast(0.dp)
    val padding: PaddingValues = screenPadding(extraBottom = if (keyboard > 0.dp) keyboard + 8.dp else 0.dp)

    if (seeAll != null) {
        val count = when (seeAll) { SearchSection.ARTISTS -> artists.size; SearchSection.ALBUMS -> albums.size; SearchSection.SONGS -> songs.size }
        key(seeAll) {
            LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = padding) {
                item(key = "head") {
                    ScreenHeader(stringResource(seeAll.title), onBack = onBack,
                        subtitle = if (pending) null else if (where == null) stringResource(R.string.search_for_n, count, query)
                        else stringResource(R.string.search_for_n_in, count, query, scopeName(where)))
                }
                when (seeAll) {
                    SearchSection.ARTISTS -> itemsIndexed(artists, key = { _, a -> "ar${a.id}" }) { _, a -> artistItem(a, Modifier) }
                    SearchSection.ALBUMS -> itemsIndexed(albums, key = { _, a -> "al${a.id}" }) { _, a -> albumItem(a, Modifier) }
                    SearchSection.SONGS -> itemsIndexed(songs, key = { _, t -> "t${t.id}" }) { _, t -> songItem(t, Modifier) }
                }
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), state = mainList, contentPadding = padding) {
        item(key = "head") { ScreenHeader(stringResource(R.string.tab_search)) }
        item(key = "field") {
            // Al abrir Buscar sin texto, el campo toma el foco y aparece el teclado (D-162, S-4).
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
            SearchField(query, { query = it }, placeholder = when (where) {
                null -> stringResource(R.string.search_hint)
                SourceKind.LOCAL -> stringResource(R.string.search_hint_phone)
                SourceKind.TIDAL -> stringResource(R.string.search_hint_in, kindName(where))
                else -> stringResource(R.string.search_hint_in, scopeName(where))
            }, focusRequester = focus, iconSize = 18.dp, endPadding = 7.dp)
        }
        if (kinds.size > 1) item(key = "chips") {
            SourceChips(Modifier.padding(top = 12.dp).bleed(18.dp), horizontal = 18.dp) {
                Chip(stringResource(R.string.search_scope_all), selected = where == null, onClick = { scope = null })
                scopes.forEach { k ->
                    // Las dos partes van sin punto; cada fuente, con su color.
                    val color = if (split && (k == OWN_KIND || k == SourceKind.TIDAL)) null
                        else sources.firstOrNull { it.kind == k }?.let { Nb.sourceColor(it) } ?: kindColor(k)
                    Chip(scopeName(k), selected = where == k, dotColor = color, onClick = { scope = k })
                }
            }
        }
        if (blank) {
            if (ui.recentSearches.isNotEmpty()) {
                item(key = "recent") { SectionTitle(stringResource(R.string.search_recent), Modifier.padding(top = 12.dp)) }
                itemsIndexed(ui.recentSearches, key = { _, r -> "recent-${r.first}" }) { i, (text, _) ->
                    SearchRow(text, null, Modifier.padding(top = if (i == 0) 10.dp else 0.dp),
                        leading = { RowIcon(LineIcons.Clock, iconSize = 18.dp) }, clickLabel = stringResource(R.string.search_x, text)) { query = text }
                }
            }
            item(key = "tip") { Text(stringResource(R.string.search_tip), style = NbType.sub, modifier = Modifier.padding(top = 12.dp)) }
            return@LazyColumn
        }

        val mine = songs.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty()
        // El catálogo solo se consulta desde dos letras, y un momento después de dejar de escribir.
        val catalogAsked = catalogOn && query.trim().length >= 2
        val catalogPending = catalogAsked && (catalog.query != query.trim() || catalog.loading)
        val catalogHas = catalogAsked && catalog.result?.let { it.artists.isNotEmpty() || it.albums.isNotEmpty() || it.tracks.isNotEmpty() } == true
        val catalogFailed = catalogAsked && !catalogPending && catalog.error != null
        if (!mine && !catalogHas) {
            if (pending || catalogPending) {
                item(key = "loading") { SkeletonRows(6, Modifier.padding(top = 12.dp)) }
                return@LazyColumn
            }
            if (catalogFailed) tidalUnreachable(catalog) { retry++ }
            item(key = "empty") {
                EmptyState(stringResource(R.string.search_empty_title, query), Modifier.padding(top = 12.dp),
                    body = if (where == null) stringResource(R.string.search_empty_body)
                    else stringResource(R.string.search_empty_body_in, scopeName(where))) {
                    if (where != null) SecondaryButton(stringResource(R.string.search_everything), { scope = null })
                }
            }
            return@LazyColumn
        }
        if (!mine && !pending) item(key = "nothing") {
            Text(stringResource(R.string.search_nothing_here, query), style = NbType.sub, modifier = Modifier.padding(top = 12.dp))
        }
        if (top != null) {
            item(key = "topLabel") {
                Text(stringResource(R.string.search_top_result).uppercase(), style = NbType.overline, color = Nb.muted,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp))
            }
            item(key = "top") {
                TopResultCard(top, actions, songs, (top as? Top.Song)?.let { row(it.t) }, albumById, Modifier.padding(top = 4.dp))
            }
        }
        if (grouped) {
            fun group(g: Group?, kind: String) {
                if (g == null || g.total == 0) return
                item(key = "g$kind") {
                    GroupHeader(scopeName(kind), g.total.takeIf { it > g.size }, if (kind == SourceKind.TIDAL) stringResource(R.string.search_saved_tidal) else null) { scope = kind }
                }
                itemsIndexed(g.artists, key = { _, a -> "g$kind-ar${a.id}" }) { i, a -> artistItem(a, Modifier.firstRow(i)) }
                itemsIndexed(g.albums, key = { _, a -> "g$kind-al${a.id}" }) { i, a -> albumItem(a, Modifier.firstRow(i + g.artists.size)) }
                itemsIndexed(g.songs, key = { _, t -> "g$kind-t${t.id}" }) { i, t -> songItem(t, Modifier.firstRow(i + g.artists.size + g.albums.size)) }
            }
            group(ownGroup, OWN_KIND)
            group(streamingGroup, SourceKind.TIDAL)
        }
        if (!grouped && shownArtists.isNotEmpty()) {
            item(key = "arH") { ResultsHeader(SearchSection.ARTISTS, shownArtists.size, onSeeAll) }
            itemsIndexed(shownArtists.take(PER_SECTION), key = { _, a -> "ar${a.id}" }) { i, a -> artistItem(a, Modifier.firstRow(i)) }
        }
        if (!grouped && shownAlbums.isNotEmpty()) {
            item(key = "alH") { ResultsHeader(SearchSection.ALBUMS, shownAlbums.size, onSeeAll) }
            itemsIndexed(shownAlbums.take(PER_SECTION), key = { _, a -> "al${a.id}" }) { i, a -> albumItem(a, Modifier.firstRow(i)) }
        }
        if (!grouped && shownSongs.isNotEmpty()) {
            item(key = "soH") { ResultsHeader(SearchSection.SONGS, shownSongs.size, onSeeAll) }
            itemsIndexed(shownSongs.take(PER_SECTION), key = { _, t -> "t${t.id}" }) { i, t -> songItem(t, Modifier.firstRow(i)) }
        }
        if (catalogAsked) {
            if (catalogFailed) tidalUnreachable(catalog) { retry++ }
            else tidalSearchResults(library, catalog, catalogPending, actions)
        }
    }
}

/** Lo que se ve de una parte al buscar en todo: un artista, dos álbumes y tres canciones. [total] cuenta todo lo encontrado. */
private class Group(found: Found, top: Top?) {
    private val allArtists = found.artists.filter { top !is Top.Artist || it.id != top.a.id }
    private val allAlbums = found.albums.filter { top !is Top.Album || it.id != top.a.id }
    private val allSongs = found.songs.filter { top !is Top.Song || it.id != top.t.id }
    val artists = allArtists.take(1)
    val albums = allAlbums.take(2)
    val songs = allSongs.take(PER_SECTION)
    val size = artists.size + albums.size + songs.size
    val total = allArtists.size + allAlbums.size + allSongs.size
}

/** El título de una parte con «Ver todo (N)», que busca solo en ella, y debajo de dónde sale. */
@Composable
private fun GroupHeader(title: String, count: Int?, note: String?, onSeeAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(title, Modifier.weight(1f))
            if (count != null) TextLink(stringResource(R.string.see_all_n, count), onSeeAll, color = Nb.muted)
        }
        if (note != null) Text(note, style = NbType.overline, color = Nb.muted)
    }
}

private val SearchSection.title: Int
    get() = when (this) {
        SearchSection.ARTISTS -> R.string.artists_title
        SearchSection.ALBUMS -> R.string.albums_title
        SearchSection.SONGS -> R.string.songs_title
    }

/** La primera fila de una sección queda a 10 de su título; las demás van seguidas. */
private fun Modifier.firstRow(index: Int): Modifier = padding(top = if (index == 0) 10.dp else 0.dp)

/** `h3.t` de una sección de resultados. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = NbType.section, color = Nb.ink, modifier = modifier.semantics { heading() })

/** El título de una sección con «See all … (N)» cuando no entran todos. */
@Composable
private fun ResultsHeader(section: SearchSection, count: Int, onSeeAll: (SearchSection) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(section.title), Modifier.weight(1f))
        if (count > PER_SECTION) {
            val label = when (section) {
                SearchSection.ARTISTS -> R.string.see_all_artists_n
                SearchSection.ALBUMS -> R.string.see_all_albums_n
                SearchSection.SONGS -> R.string.see_all_songs_n
            }
            TextLink(stringResource(label, count), { onSeeAll(section) }, color = Nb.muted)
        }
    }
}

/** `.li` de Search: imagen o ícono, título de 14,5 y, si la hay, una línea de 12,5. */
@Composable
internal fun SearchRow(
    title: String, secondary: String?, modifier: Modifier = Modifier, leading: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null, clickLabel: String? = null, onClick: () -> Unit,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = clickLabel, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (secondary != null) Text(secondary, style = NbType.secondary.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Mientras no hay nada que mostrar (`skList`). */
@Composable
internal fun SkeletonRows(count: Int, modifier: Modifier = Modifier, gap: Dp = 10.dp, label: String = stringResource(R.string.search_loading)) {
    Column(modifier.semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Skeleton(Modifier.size(44.dp), RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp), RoundedCornerShape(7.dp))
                    Skeleton(Modifier.fillMaxWidth(0.4f).height(12.dp), RoundedCornerShape(6.dp))
                }
            }
        }
    }
}

/** Antes de que llegue la fila con la calidad de la canción, va la de su álbum. */
private fun provisionalRow(t: TrackEntity, a: AlbumRow?) = SongRow(t.id, t.title, t.artist, t.album, t.albumId, t.disc, t.number, t.year,
    t.durationMs, a?.rate ?: 0, a?.bits ?: 0, a?.dsd ?: false, true, a?.addedAt ?: 0, a?.formats, a?.kbps ?: 0, cloud = a?.inCloud ?: false)

private sealed interface Top {
    data class Artist(val a: ArtistRow) : Top
    data class Album(val a: AlbumRow) : Top
    data class Song(val t: TrackEntity) : Top
}

private fun bestMatch(query: String, artists: List<ArtistRow>, albums: List<AlbumRow>, songs: List<TrackEntity>): Top? {
    val q = Names.key(query)
    fun starts(name: String) = q.isNotEmpty() && Names.key(name).startsWith(q)
    artists.firstOrNull { starts(it.name) }?.let { return Top.Artist(it) }
    albums.firstOrNull { starts(it.title) }?.let { return Top.Album(it) }
    songs.firstOrNull { starts(it.title) }?.let { return Top.Song(it) }
    artists.firstOrNull { Names.key(it.name).contains(q) }?.let { return Top.Artist(it) }
    return albums.firstOrNull()?.let(Top::Album) ?: songs.firstOrNull()?.let(Top::Song) ?: artists.firstOrNull()?.let(Top::Artist)
}

/** La tarjeta del mejor resultado (`.card.top`): imagen de 92, nombre de 19, qué es y Play de 56. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopResultCard(
    top: Top, actions: SongActions, songs: List<TrackEntity>, song: SongRow?, albumById: Map<Long, AlbumRow>, modifier: Modifier = Modifier,
) {
    val (title, sub) = when (top) {
        is Top.Artist -> top.a.name to stringResource(R.string.search_kind_artist) + " · " +
            pluralStringResource(R.plurals.albums, top.a.albums, thousands(top.a.albums)) + " · " +
            pluralStringResource(R.plurals.songs, top.a.tracks, thousands(top.a.tracks))
        is Top.Album -> top.a.title to listOfNotNull(stringResource(R.string.search_kind_album), top.a.artist.takeIf { it.isNotBlank() },
            top.a.year.takeIf { it > 0 }?.toString()).joinToString(" · ")
        is Top.Song -> {
            val library = LocalTidalLibrary.current
            val q = if (song?.tidalOnly == true && library != null) {
                val audio by remember(library, song.id) { library.tidalSongAudio(song.id) }.collectAsState(null)
                audio?.badge(cover = true)
            } else song?.let { qualityOf(it.rate, it.bits, it.dsd, it.formats, it.kbps) }
            val format = listOfNotNull(q?.format?.uppercase(), q?.detail?.replace(",", ".")).filter { it.isNotBlank() }.joinToString(" ")
            top.t.title to listOf(stringResource(R.string.search_kind_song), top.t.artist, format).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }
    val open = {
        when (top) {
            is Top.Artist -> actions.open(Page.Artist(top.a.id, top.a.name))
            is Top.Album -> actions.open(Page.Album(top.a.id))
            is Top.Song -> actions.open(Page.Album(top.t.albumId))
        }
    }
    GlassCard(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = open),
        padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            when (top) {
                is Top.Artist -> ArtistAvatar(top.a, 92.dp)
                is Top.Album -> ArtImage(top.a.artPath, Modifier.size(92.dp), corner = 16.dp)
                is Top.Song -> ArtImage(albumById[top.t.albumId]?.artPath, Modifier.size(92.dp), corner = 16.dp)
            }
            Column(Modifier.weight(1f).heightIn(min = 44.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val style = NbType.section.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 1.2.em)
                Text(title, style = style, color = Nb.ink, modifier = Modifier.cssLineBox(style))
                Text(sub, style = NbType.sub.tabular())
            }
            val label = stringResource(R.string.play_item, title)
            Box(Modifier.size(56.dp).clip(CircleShape).background(Nb.primary)
                .clickable(role = Role.Button, onClickLabel = label) {
                    when (top) {
                        is Top.Album -> actions.playAlbums(listOf(top.a.id), false)
                        is Top.Song -> actions.play(songs.map { it.id }, songs.indexOf(top.t).coerceAtLeast(0), false)
                        is Top.Artist -> actions.play(songs.map { it.id }, 0, false)
                    }
                }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Icon(TransportIcons.Play, null, tint = Nb.onPrimary, modifier = Modifier.size(22.dp))
            }
        }
    }
}
