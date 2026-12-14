package app.nimbeat.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.scan.ScanState
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Biblioteca provisional de la fase 2 (la interfaz de verdad es la fase 3): fuentes, álbumes, artistas, canciones y búsqueda. */
private sealed interface Page {
    data object Home : Page
    data class Album(val id: Long) : Page
    data class Artist(val id: Long, val name: String) : Page
}

private enum class Tab(val label: String) { ALBUMS("Álbumes"), ARTISTS("Artistas"), SONGS("Canciones") }

@Composable
fun LibraryScreen(library: Library, player: Player, onOpenPlayer: () -> Unit) {
    val stack = remember { mutableStateListOf<Page>(Page.Home) }
    val page = stack.last()
    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
    val scope = rememberCoroutineScope()
    val play: (List<TrackEntity>, Int) -> Unit = { tracks, start ->
        scope.launch {
            val ps = library.playables(tracks)
            if (ps.isEmpty()) return@launch
            val first = tracks.getOrNull(start)?.id
            player.setQueue(
                ps.map { p ->
                    Player.Track(Uri.parse(p.uri), p.title, p.folder, Player.TrackMeta(p.title, p.artist, p.album, null), p.artPath)
                },
                ps.indexOfFirst { it.trackId == first }.coerceAtLeast(0),
            )
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (page) {
                Page.Home -> LibraryHome(library, play, open = { stack += it })
                is Page.Album -> AlbumPage(library, page.id, play)
                is Page.Artist -> ArtistPage(library, page, open = { stack += it })
            }
        }
        MiniPlayer(player, onOpenPlayer)
    }
}

@Composable
private fun LibraryHome(library: Library, play: (List<TrackEntity>, Int) -> Unit, open: (Page) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.ALBUMS) }
    var query by rememberSaveable { mutableStateOf("") }
    var allArtists by rememberSaveable { mutableStateOf(false) }
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val artists by remember(allArtists) { library.dao.artists(allArtists) }.collectAsState(emptyList())
    val songs by remember(tab) { if (tab == Tab.SONGS) library.dao.allTracks() else flowOf(emptyList()) }.collectAsState(emptyList())
    val results by remember(query) {
        if (Library.ftsQuery(query).isBlank()) flowOf(emptyList()) else library.search(query)
    }.collectAsState(emptyList())
    val searching = query.isNotBlank()
    val full = GridItemSpan(Int.MAX_VALUE)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { full }) {
            Column {
                Text("Biblioteca", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("$count canciones · versión provisional de la fase 2", color = Nocturno.Muted, fontSize = 13.sp)
            }
        }
        item(span = { full }) { Sources(library) }
        item(span = { full }) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Buscar canciones, artistas o álbumes") })
        }
        if (searching) {
            item(span = { full }) { Text("${results.size} resultados", color = Nocturno.Muted, fontSize = 13.sp) }
            itemsIndexedFull(results) { i, t -> SongRow(t, showAlbum = true) { play(results, i) } }
            return@LazyVerticalGrid
        }
        item(span = { full }) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Tab.entries.forEachIndexed { i, t ->
                    SegmentedButton(tab == t, { tab = t }, SegmentedButtonDefaults.itemShape(i, Tab.entries.size)) { Text(t.label) }
                }
            }
        }
        when (tab) {
            Tab.ALBUMS -> items(albums, key = { it.id }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
            Tab.ARTISTS -> {
                item(span = { full }) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(!allArtists, { allArtists = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Del álbum") }
                        SegmentedButton(allArtists, { allArtists = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Todos") }
                    }
                }
                items(artists, key = { it.id }, span = { full }) { a -> ArtistRowView(a) { open(Page.Artist(a.id, a.name)) } }
            }
            Tab.SONGS -> itemsIndexedFull(songs) { i, t -> SongRow(t, showAlbum = true) { play(songs, i) } }
        }
        item(span = { full }) { Spacer(Modifier.height(16.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.itemsIndexedFull(
    list: List<TrackEntity>, content: @Composable (Int, TrackEntity) -> Unit,
) = items(list.size, key = { list[it].id }, span = { GridItemSpan(Int.MAX_VALUE) }) { content(it, list[it]) }

@Composable
private fun Sources(library: Library) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) library.addLocalFolder(uri)
    }
    Card("Fuentes") {
        if (sources.isEmpty()) Text("Agrega una carpeta del teléfono con tu música. Nimbeat lee las etiquetas y arma la biblioteca; " +
            "los archivos no se tocan.", color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        sources.forEach { s -> SourceLine(library, s, scans[s.id]) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { picker.launch(null) }) { Text("Agregar carpeta") }
            if (sources.isNotEmpty()) OutlinedButton(onClick = { library.scanAll() }) { Text("Actualizar todo") }
        }
    }
}

@Composable
private fun SourceLine(library: Library, s: SourceRow, scan: ScanState?) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Nocturno.SurfaceHigh, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${if (s.kind == "LOCAL") "Teléfono" else s.kind} · ${s.name}", fontWeight = FontWeight.SemiBold)
        val status = when (scan?.phase) {
            ScanState.Phase.LISTING -> "Buscando archivos… ${scan.done}"
            ScanState.Phase.READING -> "Leyendo etiquetas: ${scan.done} de ${scan.total}"
            ScanState.Phase.DONE -> "Listo: ${scan.detail}" + if (scan.total > 0) " (${scan.total} leídos)" else " (sin cambios)"
            ScanState.Phase.CANCELLED, ScanState.Phase.ERROR -> scan.detail
            null -> "${s.files} archivos" + (s.lastError?.let { " · último error: $it" } ?: "")
        }
        Text(status, color = if (scan?.phase == ScanState.Phase.ERROR) Nocturno.Warn else Nocturno.Muted, fontSize = 13.sp)
        if (scan?.phase == ScanState.Phase.READING && scan.total > 0) {
            LinearProgressIndicator({ scan.done.toFloat() / scan.total }, Modifier.fillMaxWidth())
            if (scan.detail.isNotEmpty()) Text(scan.detail, color = Nocturno.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (scan?.running == true) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row {
            if (scan?.running == true) TextButton(onClick = { library.cancel(s.id) }) { Text("Cancelar") }
            else TextButton(onClick = { library.scan(s.id) }) { Text("Actualizar") }
            TextButton(onClick = { if (confirm) library.remove(s.id) else confirm = true }) {
                Text(if (confirm) "¿Seguro? Quitar" else "Quitar", color = if (confirm) Nocturno.Warn else Nocturno.Primary)
            }
        }
    }
}

@Composable
private fun AlbumTile(a: AlbumRow, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ArtImage(a.artPath, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(a.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(a.artist + (if (a.year > 0) " · ${a.year}" else ""), color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistRowView(a: ArtistRow, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(a.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${a.albums} álbumes · ${a.tracks} canciones", color = Nocturno.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SongRow(t: TrackEntity, showAlbum: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!showAlbum) Text(if (t.number > 0) "${t.number}" else "·", color = Nocturno.Muted, fontSize = 13.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (showAlbum) "${t.artist} · ${t.album}" else t.artist, color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.durationMs > 0) Text(Player.time(t.durationMs / 1000.0), color = Nocturno.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun AlbumPage(library: Library, id: Long, play: (List<TrackEntity>, Int) -> Unit) {
    val album by remember(id) { library.dao.album(id) }.collectAsState(null)
    val tracks by remember(id) { library.dao.albumTracks(id) }.collectAsState(emptyList())
    val a = album ?: return
    val discs = tracks.map { it.disc }.distinct().size > 1
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ArtImage(a.artPath, Modifier.fillMaxWidth(0.7f).aspectRatio(1f))
                Text(a.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(a.artist + (if (a.year > 0) " · ${a.year}" else "") + " · ${tracks.size} canciones", color = Nocturno.Muted)
                FilledTonalButton(onClick = { play(tracks, 0) }, enabled = tracks.isNotEmpty()) { Text("Reproducir") }
                Spacer(Modifier.height(6.dp))
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            if (discs && (i == 0 || tracks[i - 1].disc != t.disc)) Text("Disco ${t.disc}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            SongRow(t, showAlbum = false) { play(tracks, i) }
        }
    }
}

@Composable
private fun ArtistPage(library: Library, page: Page.Artist, open: (Page) -> Unit) {
    val albums by remember(page.id) { library.dao.albumsBy(page.id) }.collectAsState(emptyList())
    val appears by remember(page.id) { library.dao.appearsOn(page.id) }.collectAsState(emptyList())
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        val full = GridItemSpan(Int.MAX_VALUE)
        item(span = { full }) { Text(page.name, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        if (albums.isNotEmpty()) {
            item(span = { full }) { Text("Álbumes", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            items(albums, key = { "a${it.id}" }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
        }
        if (appears.isNotEmpty()) {
            item(span = { full }) { Text("Aparece en", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            items(appears, key = { "p${it.id}" }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
        }
    }
}

@Composable
private fun MiniPlayer(player: Player, onOpen: () -> Unit) {
    val t = player.current ?: return
    val m = player.meta[t.uri]
    Row(
        Modifier.fillMaxWidth().background(Nocturno.SurfaceHigh).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: t.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(m?.artist, m?.album).joinToString(" · "), color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val playingNow = player.playing && !player.paused
        RoundButton(if (playingNow) TransportIcons.Pause else TransportIcons.Play, if (playingNow) "Pausa" else "Reproducir",
            enabled = !player.busy, big = false) { player.togglePause() }
        RoundButton(TransportIcons.Next, "Siguiente", enabled = player.index + 1 < player.queue.size, big = false) { player.next() }
    }
}

// ---------------------------------------------------------------- portadas

private val artCache = LruCache<String, ImageBitmap>(80)

/** Portada desde el archivo de la biblioteca, reducida a ~300 px y guardada en memoria. */
@Composable
internal fun ArtImage(path: String?, modifier: Modifier, corner: Dp = 12.dp) {
    val bitmap by produceState(path?.let { artCache.get(it) }, path) {
        if (path != null && value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 300) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()?.also { artCache.put(path, it) }
        }
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Nocturno.SurfaceHigh), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♪", color = Nocturno.Muted, fontSize = 28.sp)
    }
}

