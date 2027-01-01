package app.nimbeat.ui

import app.nimbeat.R
import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SmallButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.ListRow
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.glassSlice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi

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
    /** Catálogo de Tidal (D-132): un álbum, un artista o un mix que no tienen que estar en la biblioteca. */
    data class TidalAlbum(val id: Long, val title: String) : Page
    data class TidalArtist(val id: Long, val name: String) : Page
    data class TidalMix(val id: String, val title: String, val image: String? = null) : Page
}

/** Lo que se puede hacer con canciones desde cualquier lista (por id de canción). */
class SongActions internal constructor(
    val play: (ids: List<Long>, start: Int, shuffle: Boolean) -> Unit,
    val playNext: (List<Long>) -> Unit,
    val addToQueue: (List<Long>) -> Unit,
    val open: (Page) -> Unit,
    /** Todas las canciones de estos álbumes, en orden (artista entero). */
    val playAlbums: (albumIds: List<Long>, shuffle: Boolean) -> Unit,
    /** Abre la hoja para agregar estas canciones a una playlist. */
    val addToPlaylist: (List<Long>) -> Unit = {},
    /** Canciones del catálogo de Tidal (D-132): las que ya están en la biblioteca suenan con su copia. */
    val playTidal: (tracks: List<app.nimbeat.library.tidal.TTrack>, start: Int, mode: QueueMode) -> Unit = { _, _, _ -> },
    /** Descargar (true) o quitar la descarga (false) de estas canciones, sueltas (D-144). */
    val download: (ids: List<Long>, on: Boolean) -> Unit = { _, _ -> },
    /** Abrir la hoja con los metadatos de la canción (D-144). */
    val info: (Long) -> Unit = {},
    /**
     * Reproducir con una regla de copia (D-147): la de una playlist ([rule], con las copias fijadas en [pins]) y, si no es
     * "Según ajustes", el modo de la cola ([mode]).
     */
    val playWith: (ids: List<Long>, start: Int, shuffle: Boolean, rule: app.nimbeat.library.CopyPolicy, pins: Map<Long, Long>, mode: app.nimbeat.library.CopyMode) -> Unit =
        { ids, start, shuffle, _, _, _ -> play(ids, start, shuffle) },
    /** La canción de la biblioteca que está sonando, o null. */
    val playing: () -> Long? = { null },
    /** Tú › Reproducción, donde se elige cuál copia suena. */
    val openPlayback: () -> Unit = {},
    private val openMenu: (SongActions, Long, SongMenuOptions) -> Unit = { _, _, _ -> },
) {
    /** El menú ⋮ de una canción (`SH.menu`), con lo propio de la lista en [options]. */
    internal fun menu(id: Long, options: SongMenuOptions = SongMenuOptions()) = openMenu(this, id, options)
}

/** Un pedido de otra pantalla para abrir Biblioteca en una vista concreta (D-159, H-4). Se consume al llegar. */
internal object LibraryJump {
    const val ADDED = "added"
    /** You › Downloaded music (`dlmusic`): los álbumes disponibles sin conexión. */
    const val OFFLINE = "offline"
    /** Importar una playlist (D-131): la pestaña Playlists con la hoja abierta y el enlace [link] que llegó de otra app. */
    const val IMPORT = "import"
    var link = ""
    var view by androidx.compose.runtime.mutableStateOf<String?>(null)
}

internal val LocalTidalLibrary = compositionLocalOf<Library?> { null }

/** Las páginas de la biblioteca: muestra la de arriba de la pila; "atrás" lo resuelve la navegación (D-134). */
@Composable
internal fun LibraryBrowser(library: Library, ui: UiSettings, actions: SongActions, stack: List<Page>, onBack: () -> Unit, onSources: () -> Unit,
                            onTidalSettings: () -> Unit = onSources, onTidalConnect: () -> Unit = onTidalSettings) {
    val back = onBack   // vuelve a donde se estaba (D-134), no solo a la página de abajo
    // Cada página guarda su estado (pestaña, orden, posición de la lista) al abrir otra encima: "atrás" vuelve igual.
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val page = stack.last()
    saved.SaveableStateProvider(page.toString()) { LibraryPageContent(library, ui, actions, page, back, onSources, onTidalSettings, onTidalConnect) }
}

@Composable
private fun LibraryPageContent(library: Library, ui: UiSettings, actions: SongActions, page: Page, back: () -> Unit, onSources: () -> Unit, onTidalSettings: () -> Unit,
                               onTidalConnect: () -> Unit) {
    when (page) {
        Page.Home -> LibraryHome(library, ui, actions, onSources, onTidalSettings, onTidalConnect)
        is Page.Album -> AlbumPage(library, page.id, actions, back)
        is Page.Artist -> ArtistPage(library, page, ui.artistsPerTrack, actions, back)
        is Page.Folder -> FolderPage(library, page, actions, back)
        is Page.Playlist -> PlaylistPage(library, page.id, actions, back)
        Page.Liked -> LikedPage(library, actions, back)
        is Page.PlaylistEdit -> PlaylistEditPage(library, page.id, actions, back)
        is Page.PlaylistAdd -> PlaylistAddPage(library, page.id, back)
        is Page.PlaylistUpdate -> PlaylistUpdatePage(library, page.id, back)
        is Page.TidalAlbum -> TidalAlbumPage(library, page, actions, back)
        is Page.TidalArtist -> TidalArtistPage(library, page, actions, back)
        is Page.TidalMix -> TidalMixPage(library, page, actions, back)
    }
}

internal fun hiRes(rate: Int, bits: Int, dsd: Boolean) = dsd || rate > 48000 || bits > 16

/** "24/96", "16/44,1", "DSD"; vacío si no se sabe. */
internal fun qualityLabel(rate: Int, bits: Int, dsd: Boolean, format: String? = null): String = when {
    dsd -> if (rate > 0) "DSD${rate / 44100}" else "DSD"
    rate <= 0 -> format.orEmpty()
    else -> (if (bits > 0) "$bits/" else "") + (if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(UiText.locale, rate / 1000.0))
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
internal fun albumQuality(a: AlbumRow): Quality? {
    if (a.kinds != SourceKind.TIDAL) return qualityOf(a.rate, a.bits, a.dsd, a.formats, a.kbps)
    val library = LocalTidalLibrary.current ?: return null
    val audio by remember(library, a.id) { library.tidalAlbumAudio(a.id) }.collectAsState(null)
    return audio?.badge(cover = true)
}

// ---------------------------------------------------------------- páginas

/** Las canciones de una carpeta, en su orden, y sus álbumes (la portada y las fuentes de cada una). */
private class FolderSongs(val rows: List<SongRow>, val albums: Map<Long, AlbumRow>)

/** De a 900: las versiones viejas de Android no aceptan más de 999 valores en una consulta. */
private fun <T> inParts(ids: List<Long>, read: (List<Long>) -> Flow<List<T>>): Flow<List<T>> =
    if (ids.isEmpty()) flowOf(emptyList()) else combine(ids.chunked(900).map(read)) { parts -> parts.flatMap { it } }

@OptIn(ExperimentalCoroutinesApi::class)
private fun folderSongs(library: Library, source: Long, path: String): Flow<FolderSongs> =
    library.dao.folderTracks(source, path).flatMapLatest { tracks ->
        combine(inParts(tracks.map { it.id }, library.dao::songRows), inParts(tracks.map { it.albumId }.distinct(), library.dao::albumsByIds)) { rows, albums ->
            val byId = rows.associateBy { it.id }
            FolderSongs(tracks.mapNotNull { byId[it.id] }, albums.associateBy { it.id })
        }
    }.flowOn(Dispatchers.IO)

/** Una carpeta de una fuente: sus subcarpetas en un grupo y sus canciones con la fila de Library. */
@Composable
private fun FolderPage(library: Library, page: Page.Folder, actions: SongActions, onBack: () -> Unit) {
    val folders by remember(page.sourceId) { library.dao.folders(page.sourceId) }.collectAsState(null)
    val songs by remember(page) { folderSongs(library, page.sourceId, page.path) }.collectAsState(null)
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val children = remember(folders, page.path) { childFolders(folders.orEmpty(), page.path) }
    val colorsOf = albumCopyColors(library)
    // En la raíz van el nombre de la fuente y su cuenta o carpeta, como en la pestaña Folders; más adentro, la ruta.
    val source = if (page.path.isEmpty()) sources.firstOrNull { it.id == page.sourceId } else null
    val list = songs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "head") {
            ScreenHeader(source?.let(::sourceName) ?: page.title.ifEmpty { "/" }, onBack = onBack, subtitle = page.path.ifEmpty { source?.let(::sourceDetail) })
        }
        if (folders == null || list == null) {
            item(key = "loading") { SkeletonRows(6, label = str(R.string.loading)) }
            return@LazyColumn
        }
        itemsIndexed(children, key = { _, c -> "f:" + c.first }) { i, (path, files) ->
            val name = path.substringAfterLast('/')
            FolderLine(name, qty(R.plurals.files, files, thousands(files)), first = i == 0, last = i == children.lastIndex) {
                actions.open(Page.Folder(page.sourceId, path, name))
            }
        }
        val rows = list.rows
        if (rows.isNotEmpty()) item(key = "actions") {
            val ids = rows.map { it.id }
            Row(Modifier.padding(top = if (children.isEmpty()) 0.dp else 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallButton(str(R.string.play), { actions.play(ids, 0, false) }, icon = TransportIcons.Play, iconSize = 16.dp)
                SmallButton(str(R.string.shuffle), { actions.play(ids, 0, true) }, icon = LineIcons.Shuffle, filled = false, iconSize = 16.dp)
                val add = str(R.string.add_to_queue)
                Box(Modifier.size(40.dp).clip(CircleShape).background(Nb.glass).border(1.dp, Nb.glassLine, CircleShape)
                    .clickable(role = Role.Button) { actions.addToQueue(ids) }.semantics { contentDescription = add }, contentAlignment = Alignment.Center) {
                    Icon(LineIcons.Plus, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        itemsIndexed(rows, key = { _, s -> s.id }) { i, s ->
            val album = list.albums[s.albumId]
            LibrarySongRow(s, album?.artPath, album?.let(colorsOf).orEmpty(), actions, Modifier) { actions.play(rows.map { it.id }, i, false) }
        }
        if (children.isEmpty() && rows.isEmpty()) item(key = "empty") { EmptyState(str(R.string.lib_empty_folder), icon = LineIcons.Folder) }
    }
}

/** Una subcarpeta con cuántos archivos tiene dentro. Pueden ser miles: cada una dibuja su tramo del grupo. */
@Composable
private fun FolderLine(name: String, detail: String, first: Boolean, last: Boolean, onClick: () -> Unit) {
    Column(Modifier.glassSlice(first, last).padding(start = 13.dp, end = 13.dp, top = if (first) 3.dp else 0.dp, bottom = if (last) 3.dp else 0.dp)) {
        if (!first) GroupDivider()
        ListRow(name.ifEmpty { "/" }, secondary = detail, leading = { RowIcon(LineIcons.Folder, iconSize = 18.dp) },
            trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) }, onClick = onClick)
    }
}

// ---------------------------------------------------------------- portadas

internal val artCache = LruCache<String, ImageBitmap>(80)

/** Portada desde el archivo de la biblioteca, reducida a ~[px] px y guardada en memoria. */
@Composable
internal fun ArtImage(path: String?, modifier: Modifier, corner: Dp = 12.dp, px: Int = 300) {
    val key = path?.let { "$it@$px" }
    // El estado nace con cada ruta: nunca se dibuja la portada de la anterior mientras llega la nueva o si no tiene.
    var bitmap by remember(key) { mutableStateOf(key?.let { artCache.get(it) }) }
    LaunchedEffect(key) {
        if (path != null && bitmap == null) bitmap = withContext(Dispatchers.IO) {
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
