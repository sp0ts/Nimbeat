package app.nimbeat.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.db.OfflineUsage
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.dropbox.DropboxAccount
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.dropbox.DropboxFolderListing
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Biblioteca provisional de la fase 2 (la interfaz de verdad es la fase 3): fuentes, álbumes, artistas, canciones y búsqueda. */
internal sealed interface Page {
    data object Home : Page
    data class Album(val id: Long) : Page
    data class Artist(val id: Long, val name: String) : Page
}

private enum class Tab(val label: String) { ALBUMS("Álbumes"), ARTISTS("Artistas"), SONGS("Canciones") }

@Composable
fun LibraryScreen(library: Library, player: Player, onOpenPlayer: () -> Unit) {
    val stack = remember { mutableStateListOf<Page>(Page.Home) }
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
        Box(Modifier.weight(1f)) { LibraryBrowser(library, play, stack) }
        MiniPlayer(player, onOpenPlayer)
    }
}

/** Las páginas de la biblioteca con su propia pila para "atrás" (sin el reproductor: así se prueba en el PC). */
@Composable
internal fun LibraryBrowser(library: Library, play: (List<TrackEntity>, Int) -> Unit, stack: MutableList<Page> = remember { mutableStateListOf(Page.Home) }) {
    when (val page = stack.last()) {
        Page.Home -> LibraryHome(library, play, open = { stack += it })
        is Page.Album -> AlbumPage(library, page.id, play)
        is Page.Artist -> ArtistPage(library, page, open = { stack += it })
    }
}

@Composable
internal fun LibraryHome(library: Library, play: (List<TrackEntity>, Int) -> Unit, open: (Page) -> Unit) {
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

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Biblioteca", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("$count canciones · versión provisional de la fase 2", color = Nocturno.Muted, fontSize = 13.sp)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Sources(library) }
        item(span = { GridItemSpan(maxLineSpan) }) { Storage(library) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Buscar canciones, artistas o álbumes") })
        }
        if (searching) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("${results.size} resultados", color = Nocturno.Muted, fontSize = 13.sp) }
            itemsIndexedFull(results) { i, t -> SongRow(t, showAlbum = true) { play(results, i) } }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Tab.entries.forEachIndexed { i, t ->
                    SegmentedButton(tab == t, { tab = t }, SegmentedButtonDefaults.itemShape(i, Tab.entries.size)) { Text(t.label) }
                }
            }
        }
        when (tab) {
            Tab.ALBUMS -> items(albums, key = { it.id }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
            Tab.ARTISTS -> {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(!allArtists, { allArtists = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Del álbum") }
                        SegmentedButton(allArtists, { allArtists = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Todos") }
                    }
                }
                items(artists, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { a -> ArtistRowView(a) { open(Page.Artist(a.id, a.name)) } }
            }
            Tab.SONGS -> itemsIndexedFull(songs) { i, t -> SongRow(t, showAlbum = true) { play(songs, i) } }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.itemsIndexedFull(
    list: List<TrackEntity>, content: @Composable (Int, TrackEntity) -> Unit,
) = items(list.size, key = { list[it].id }, span = { GridItemSpan(maxLineSpan) }) { content(it, list[it]) }

@Composable
private fun Sources(library: Library) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val login by library.dropbox.state.collectAsState()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) library.addLocalFolder(uri)
    }
    val connectDropbox = {
        val url = library.dropbox.begin(chooseAccount = sources.any { it.kind == SourceKind.DROPBOX })
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        Unit
    }
    Card("Fuentes") {
        if (sources.isEmpty()) Text("Agrega una carpeta del teléfono o conecta Dropbox. Nimbeat lee las etiquetas y arma la biblioteca; " +
            "los archivos no se tocan.", color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        sources.forEach { s -> SourceLine(library, s, scans[s.id], onReconnect = connectDropbox) }
        when (val l = login) {
            DropboxConnector.State.Waiting -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Esperando el login de Dropbox en el navegador…", color = Nocturno.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { library.dropbox.reset() }) { Text("Cancelar") }
            }
            DropboxConnector.State.Working -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Conectando con Dropbox…", color = Nocturno.Muted, fontSize = 13.sp)
            }
            is DropboxConnector.State.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.message, color = Nocturno.Warn, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { library.dropbox.reset() }) { Text("Cerrar") }
            }
            is DropboxConnector.State.Choose -> DropboxFolderDialog(library, l.account)
            DropboxConnector.State.Idle -> Unit
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { picker.launch(null) }) { Text("Agregar carpeta") }
            FilledTonalButton(onClick = connectDropbox) { Text("Conectar Dropbox") }
        }
        if (sources.size > 1) OutlinedButton(onClick = { library.scanAll() }) { Text("Actualizar todo") }
    }
}

/** Descargas sin conexión y caché de streaming (D-47). Solo con fuentes de la nube. */
@Composable
private fun Storage(library: Library) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    if (sources.none { it.kind != SourceKind.LOCAL }) return
    val usage by remember { library.dao.offlineUsage() }.collectAsState(OfflineUsage(0, 0))
    val dl by library.downloads.state.collectAsState()
    var limit by remember { mutableStateOf(library.streamCacheLimitMb) }
    var refresh by remember { mutableStateOf(0) }
    val used by produceState(0L, refresh, dl.done, limit) { value = library.streamCacheUsed() }
    Card("Almacenamiento") {
        Text("Descargadas para escuchar sin conexión: ${usage.files} canciones · ${bytes(usage.bytes)}", fontSize = 14.sp)
        if (dl.active) {
            Text("Descargando ${dl.current} · faltan ${dl.queued}", color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (dl.failed > 0) Text("No se pudieron descargar ${dl.failed}: ${dl.lastError}", color = Nocturno.Warn, fontSize = 12.sp)
        Text("Caché de streaming (lo que escuchaste): ${bytes(used)} de ${limit / 1024} GB", fontSize = 14.sp)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            CACHE_OPTIONS.forEachIndexed { i, mb ->
                SegmentedButton(limit == mb, { limit = mb; library.streamCacheLimitMb = mb; refresh++ },
                    SegmentedButtonDefaults.itemShape(i, CACHE_OPTIONS.size)) { Text("${mb / 1024} GB") }
            }
        }
        TextButton(onClick = { library.clearStreamCache(); refresh++ }) { Text("Vaciar caché") }
    }
}

private val CACHE_OPTIONS = listOf(1024L, 2048L, 5120L, 10240L)

private fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    else -> "${b shr 20} MB"
}

/** Elegir la carpeta de música dentro de Dropbox, navegando desde la raíz. */
@Composable
private fun DropboxFolderDialog(library: Library, account: DropboxAccount) {
    var path by rememberSaveable { mutableStateOf("") }
    val listing by produceState<Result<DropboxFolderListing>?>(null, path) {
        value = null
        value = runCatching { library.dropboxFolders(account.accountId, path) }
    }
    AlertDialog(
        onDismissRequest = { library.cancelDropbox(account.accountId) },
        title = { Text("Carpeta de música") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${account.displayName} · ${account.email}", color = Nocturno.Muted, fontSize = 12.sp)
                Text(path.ifEmpty { "/ (todo Dropbox)" }, fontWeight = FontWeight.SemiBold)
                val r = listing
                when {
                    r == null -> CircularProgressIndicator(Modifier.size(24.dp))
                    r.isFailure -> Text("No se pudo leer la carpeta: ${r.exceptionOrNull()?.message}", color = Nocturno.Warn, fontSize = 13.sp)
                    else -> {
                        val l = r.getOrThrow()
                        if (l.audioFiles > 0) Text("${l.audioFiles} canciones directamente aquí (más las de las subcarpetas)", color = Nocturno.Muted, fontSize = 12.sp)
                        LazyColumn(Modifier.height(300.dp)) {
                            if (path.isNotEmpty()) item {
                                Text("↑ Subir", color = Nocturno.Primary, modifier = Modifier.fillMaxWidth()
                                    .clickable { path = path.substringBeforeLast('/', "") }.padding(vertical = 10.dp))
                            }
                            items(l.folders.size) { i ->
                                val f = l.folders[i]
                                Text("📁 ${f.name}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().clickable { path = f.path }.padding(vertical = 10.dp))
                            }
                            if (l.folders.isEmpty()) item { Text("Sin subcarpetas", color = Nocturno.Muted, fontSize = 13.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { library.addDropbox(account, path) }) { Text("Usar esta carpeta") } },
        dismissButton = { TextButton(onClick = { library.cancelDropbox(account.accountId) }) { Text("Cancelar") } },
    )
}

@Composable
private fun SourceLine(library: Library, s: SourceRow, scan: ScanState?, onReconnect: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Nocturno.SurfaceHigh, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${if (s.kind == SourceKind.LOCAL) "Teléfono" else "Dropbox"} · ${s.name}", fontWeight = FontWeight.SemiBold)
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
            if (s.kind == SourceKind.DROPBOX && scan?.running != true && (s.lastError == DropboxSource.RECONNECT || scan?.detail == DropboxSource.RECONNECT))
                TextButton(onClick = onReconnect) { Text("Reconectar") }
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
private fun SongRow(t: TrackEntity, showAlbum: Boolean, offline: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!showAlbum) Text(if (t.number > 0) "${t.number}" else "·", color = Nocturno.Muted, fontSize = 13.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (showAlbum) "${t.artist} · ${t.album}" else t.artist, color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (offline) Text("↓", color = Nocturno.Primary, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
        if (t.durationMs > 0) Text(Player.time(t.durationMs / 1000.0), color = Nocturno.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun AlbumPage(library: Library, id: Long, play: (List<TrackEntity>, Int) -> Unit) {
    val album by remember(id) { library.dao.album(id) }.collectAsState(null)
    val tracks by remember(id) { library.dao.albumTracks(id) }.collectAsState(emptyList())
    val cloud by remember(id) { library.dao.albumCloudTrackIds(id) }.collectAsState(emptyList())
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val dl by library.downloads.state.collectAsState()
    val a = album ?: return
    val cloudTracks = tracks.filter { it.id in cloud }
    val downloaded = cloudTracks.count { it.id in offline }
    val discs = tracks.map { it.disc }.distinct().size > 1
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ArtImage(a.artPath, Modifier.fillMaxWidth(0.7f).aspectRatio(1f))
                Text(a.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(a.artist + (if (a.year > 0) " · ${a.year}" else "") + " · ${tracks.size} canciones", color = Nocturno.Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { play(tracks, 0) }, enabled = tracks.isNotEmpty()) { Text("Reproducir") }
                    if (cloudTracks.isNotEmpty()) {
                        if (downloaded < cloudTracks.size) OutlinedButton(onClick = { library.downloads.enqueue(cloudTracks) }) { Text("Descargar") }
                        if (downloaded > 0) OutlinedButton(onClick = { library.downloads.remove(cloudTracks) }) { Text("Quitar descarga") }
                    }
                }
                if (cloudTracks.isNotEmpty()) Text(
                    "Sin conexión: $downloaded de ${cloudTracks.size} descargadas" + if (dl.active) " · descargando…" else "",
                    color = Nocturno.Muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            if (discs && (i == 0 || tracks[i - 1].disc != t.disc)) Text("Disco ${t.disc}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            SongRow(t, showAlbum = false, offline = t.id in offline) { play(tracks, i) }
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
        item(span = { GridItemSpan(maxLineSpan) }) { Text(page.name, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        if (albums.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Álbumes", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            items(albums, key = { "a${it.id}" }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
        }
        if (appears.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Aparece en", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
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

