package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import android.content.Context
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.scan.ScanState
import app.nimbeat.player.Player
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.QualityBadge
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.Toggle
import app.nimbeat.ui.components.CopyDots
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import kotlinx.coroutines.Dispatchers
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
class SongActions internal constructor(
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
    var view by androidx.compose.runtime.mutableStateOf<String?>(null)
}

internal val LocalTidalLibrary = compositionLocalOf<Library?> { null }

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

/** Una canción de una lista, con su menú ⋮. */
@Composable
internal fun SongLine(s: SongRow, showAlbum: Boolean, actions: SongActions, artPath: String? = null, copyColors: List<Color> = emptyList(), onClick: () -> Unit) {
    val library = LocalTidalLibrary.current
    val q = if (s.tidalOnly && library != null) {
        val audio by remember(library, s.id) { library.tidalSongAudio(s.id) }.collectAsState(null)
        // Con portada el formato va aparte: aquí solo la calidad, para no repetirlo.
        audio?.badge(cover = artPath != null)
    } else if (s.tidalOnly) null else qualityOf(s.rate, s.bits, s.dsd, s.formats, s.kbps)
    val sub = if (artPath != null) listOf(s.artist, listOfNotNull(q?.format?.uppercase(), q?.detail?.replace(",", ".")).filter { it.isNotBlank() }.joinToString(" "))
        .filter { it.isNotBlank() }.joinToString(" · ") else if (showAlbum) "${s.artist} · ${s.album}" else s.artist
    SongLineView(id = s.id, title = s.title, sub = sub, quality = q, available = s.available, durationMs = s.durationMs,
        actions = actions, onClick = onClick, mqa = s.mqa, artPath = artPath, copyColors = copyColors)
}

/** Variante para listas que solo tienen la canción (carpetas). */
@Composable
internal fun TrackLine(t: TrackEntity, actions: SongActions, onClick: () -> Unit) = SongLineView(
    id = t.id, title = t.title, sub = "${t.artist} · ${t.album}", quality = null, available = true,
    durationMs = t.durationMs, actions = actions, onClick = onClick,
)

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SongLineView(
    id: Long, title: String, sub: String, quality: Quality?, available: Boolean, durationMs: Long, actions: SongActions, onClick: () -> Unit,
    mqa: Boolean = false, artPath: String? = null, copyColors: List<Color> = emptyList(),
) {
    // Mantener presionada: los metadatos de la canción (D-144).
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClickLabel = str(R.string.see_info), onLongClick = { actions.info(id) })
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (artPath != null) {
            ArtImage(artPath, Modifier.size(44.dp), corner = 10.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = if (artPath != null) FontWeight.Bold else FontWeight.Normal,
                color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (artPath == null) {
            if (quality != null) SongQuality(quality, mqa)
            if (!available) SourceDot(cloud = true, size = 6.dp)
            if (durationMs > 0) Text(Player.time(durationMs / 1000.0), fontFamily = Mono, color = Nb.muted, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
        } else if (copyColors.isNotEmpty()) {
            CopyDots(copyColors)
            Spacer(Modifier.width(8.dp))
        }
        IconTap(LineIcons.More, str(R.string.more_options_x, title), { actions.menu(id) }, tint = Nb.muted)
    }
}

// ---------------------------------------------------------------- páginas

@Composable
private fun FolderPage(library: Library, page: Page.Folder, actions: SongActions, onBack: () -> Unit) {
    val folders by remember(page.sourceId) { library.dao.folders(page.sourceId) }.collectAsState(emptyList())
    val tracks by remember(page) { library.dao.folderTracks(page.sourceId, page.path) }.collectAsState(emptyList())
    val children = remember(folders, page.path) { childFolders(folders, page.path) }
    val ids = tracks.map { it.id }
    LazyColumn(contentPadding = screenPadding(), modifier = Modifier.fillMaxSize()) {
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
