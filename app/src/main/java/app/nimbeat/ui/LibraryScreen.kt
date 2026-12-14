package app.nimbeat.ui

import android.graphics.BitmapFactory
import android.util.LruCache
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.scan.ScanState
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/** Páginas de la pestaña Biblioteca. Provisional hasta la 3b (orden, filtros, carpetas y selector de fuentes). */
sealed interface Page {
    data object Home : Page
    data class Album(val id: Long) : Page
    data class Artist(val id: Long, val name: String) : Page
}

private enum class Tab(val label: String) { ALBUMS("Álbumes"), ARTISTS("Artistas"), SONGS("Canciones") }

/** Las páginas de la biblioteca con su propia pila para "atrás". */
@Composable
internal fun LibraryBrowser(
    library: Library, play: (List<TrackEntity>, Int) -> Unit,
    stack: MutableList<Page> = remember { mutableStateListOf(Page.Home) },
    artistsPerTrack: Boolean = false, onAddMusic: () -> Unit = {},
) {
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    when (val page = stack.last()) {
        Page.Home -> LibraryHome(library, play, open = { stack += it }, artistsPerTrack, onAddMusic)
        is Page.Album -> AlbumPage(library, page.id, play, back)
        is Page.Artist -> ArtistPage(library, page, open = { stack += it }, back)
    }
}

@Composable
internal fun LibraryHome(
    library: Library, play: (List<TrackEntity>, Int) -> Unit, open: (Page) -> Unit,
    artistsPerTrack: Boolean, onAddMusic: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.ALBUMS) }
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val artists by remember(artistsPerTrack) { library.dao.artists(artistsPerTrack) }.collectAsState(emptyList())
    val songs by remember(tab) { if (tab == Tab.SONGS) library.dao.allTracks() else flowOf(emptyList()) }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val scanning = scans.values.firstOrNull { it.running }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ScreenTitle("Biblioteca", plural(count, "canción", "canciones"))
        }
        if (scanning != null) item(span = { GridItemSpan(maxLineSpan) }) {
            NbCard(spacing = 6.dp, padding = 12.dp) {
                Text(if (scanning.phase == ScanState.Phase.READING) "Leyendo etiquetas: ${scanning.done} de ${scanning.total}" else "Buscando archivos… ${scanning.done}",
                    fontSize = 13.sp, color = Nb.text)
                ThinProgress(if (scanning.total > 0) scanning.done.toFloat() / scanning.total else null)
            }
        }
        if (count == 0 && scanning == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                NbCard(spacing = 10.dp) {
                    Text("La biblioteca está vacía", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text("Las fuentes se agregan en Ajustes › Fuentes y cuentas: carpetas del teléfono o Dropbox.",
                        fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                    Actions { TextAction("Agregar música", onAddMusic) }
                }
            }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Segmented(Tab.entries.map { it.label }, tab.ordinal, { tab = Tab.entries[it] })
        }
        when (tab) {
            Tab.ALBUMS -> items(albums, key = { it.id }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
            Tab.ARTISTS -> items(artists, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { a -> ArtistRowView(a) { open(Page.Artist(a.id, a.name)) } }
            Tab.SONGS -> itemsIndexedFull(songs) { i, t -> SongRow(t, showAlbum = true) { play(songs, i) } }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.itemsIndexedFull(
    list: List<TrackEntity>, content: @Composable (Int, TrackEntity) -> Unit,
) = items(list.size, key = { list[it].id }, span = { GridItemSpan(maxLineSpan) }) { content(it, list[it]) }

@Composable
private fun AlbumTile(a: AlbumRow, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ArtImage(a.artPath, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(a.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(a.artist + (if (a.year > 0) " · ${a.year}" else ""), color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistRowView(a: ArtistRow, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(Nb.surface2, CircleShape), contentAlignment = Alignment.Center) {
            Text(a.name.take(1).uppercase(), fontWeight = FontWeight.ExtraBold, color = Nb.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(plural(a.albums, "álbum", "álbumes") + " · " + plural(a.tracks, "canción", "canciones"), color = Nb.muted, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun SongRow(t: TrackEntity, showAlbum: Boolean, offline: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!showAlbum) Text(if (t.number > 0) "${t.number}" else "·", fontFamily = Mono, color = Nb.muted, fontSize = 12.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (showAlbum) "${t.artist} · ${t.album}" else t.artist, color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (offline) Text("↓", color = Nb.accent, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp).semantics { contentDescription = "Descargada" })
        if (t.durationMs > 0) Text(Player.time(t.durationMs / 1000.0), fontFamily = Mono, color = Nb.muted, fontSize = 11.sp)
    }
}

@Composable
private fun AlbumPage(library: Library, id: Long, play: (List<TrackEntity>, Int) -> Unit, onBack: () -> Unit) {
    val album by remember(id) { library.dao.album(id) }.collectAsState(null)
    val tracks by remember(id) { library.dao.albumTracks(id) }.collectAsState(emptyList())
    val cloud by remember(id) { library.dao.albumCloudTrackIds(id) }.collectAsState(emptyList())
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val dl by library.downloads.state.collectAsState()
    val a = album
    val cloudTracks = tracks.filter { it.id in cloud }
    val downloaded = cloudTracks.count { it.id in offline }
    val discs = tracks.map { it.disc }.distinct().size > 1
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { SubpageHeader("", onBack) }
        if (a == null) return@LazyColumn
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                ArtImage(a.artPath, Modifier.fillMaxWidth(0.66f).aspectRatio(1f), corner = 16.dp)
                Spacer(Modifier.height(4.dp))
                Text(a.title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(a.artist + (if (a.year > 0) " · ${a.year}" else "") + " · " + plural(tracks.size, "canción", "canciones"), color = Nb.soft, fontSize = 14.sp)
                Actions {
                    TextAction("Reproducir", { play(tracks, 0) }, enabled = tracks.isNotEmpty())
                    if (cloudTracks.isNotEmpty()) {
                        if (downloaded < cloudTracks.size) TextAction("Descargar", { library.downloads.enqueue(cloudTracks) })
                        if (downloaded > 0) TextAction("Quitar descarga", { library.downloads.remove(cloudTracks) })
                    }
                }
                if (cloudTracks.isNotEmpty()) Text(
                    "Sin conexión: $downloaded de ${cloudTracks.size} descargadas" + if (dl.active) " · descargando…" else "",
                    color = Nb.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            if (discs && (i == 0 || tracks[i - 1].disc != t.disc)) Text("Disco ${t.disc}", fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.padding(top = 8.dp))
            SongRow(t, showAlbum = false, offline = t.id in offline) { play(tracks, i) }
        }
    }
}

@Composable
private fun ArtistPage(library: Library, page: Page.Artist, open: (Page) -> Unit, onBack: () -> Unit) {
    val albums by remember(page.id) { library.dao.albumsBy(page.id) }.collectAsState(emptyList())
    val appears by remember(page.id) { library.dao.appearsOn(page.id) }.collectAsState(emptyList())
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { SubpageHeader(page.name, onBack) }
        if (albums.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Álbumes") }
            items(albums, key = { "a${it.id}" }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
        }
        if (appears.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Aparece en") }
            items(appears, key = { "p${it.id}" }) { a -> AlbumTile(a) { open(Page.Album(a.id)) } }
        }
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
    Box(modifier.clip(RoundedCornerShape(corner)).background(Nb.surface2), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♪", color = Nb.muted, fontSize = 22.sp)
    }
}

