package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.PlaylistItemEntity
import app.nimbeat.library.db.PlaylistItemRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.player.Player
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.FormArea
import app.nimbeat.ui.components.FormField
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.Pill
import app.nimbeat.ui.components.PillTone
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SearchField
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.SourceChips
import app.nimbeat.ui.components.TextLink
import app.nimbeat.ui.components.TickMark
import app.nimbeat.ui.components.glassSlice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Cambiar una playlist (paso 13): editarla, agregarle canciones, vincular a mano las que faltan y actualizarla desde su enlace.
 */

/** Los ids elegidos, que se conservan al cambiar de pestaña o si Android vuelve a crear la pantalla. */
private val IdsSaver = listSaver<SnapshotStateList<Long>, LongArray>(save = { listOf(it.toLongArray()) }, restore = { l -> mutableStateListOf(*l.first().toTypedArray()) })

// ---------------------------------------------------------------- editar

/** Editar una playlist: imagen, nombre, descripción y sus canciones, para agregar, quitar y ordenar. Atrás y «Listo» guardan. */
@Composable
internal fun PlaylistEditPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val sheets = LocalSheets.current
    val loaded by remember(id) { pl.playlist(id).map { Read(it) } }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val arts by remember(id) { library.dao.playlistArts().map { l -> l.filter { it.playlistId == id }.map { it.artPath }.take(4) } }.collectAsState(emptyList())
    val list = items.orEmpty()
    val trackIds = remember(list) { list.mapNotNull { it.trackId } }
    val looks by produceState<Map<Long, Library.TrackLook>?>(null, items != null, trackIds) { if (items != null) value = library.looksOf(trackIds) }
    val scope = rememberCoroutineScope()
    // Null mientras no se toca: así se ve lo guardado.
    var name by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var description by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val p = loaded?.value
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { pl.setImage(id, it) } }
    val state = rememberLazyListState()
    val reorder = remember(id, state) { RowReorder(state) { pl.reorder(id, it) } }
    LaunchedEffect(list) { reorder.listChanged() }
    val rows = reorder.sorted(list)

    val save = {
        val newName = name ?: p?.name.orEmpty()
        val newDescription = description ?: p?.description.orEmpty()
        if (p != null && (newName != p.name || newDescription != p.description)) pl.describe(id, newName, newDescription)
        name = null; description = null   // al abrirla otra vez se ve lo guardado
        onBack()
    }
    BackHandler(onBack = save)

    KeyboardPage {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = screenPadding()) {
            item(key = "head") {
                ScreenHeader(str(R.string.pl_edit_title), onBack = save) { TextLink(str(R.string.done), save, inset = 6.dp) }
            }
            if (loaded == null || items == null) {
                item(key = "loading") { SkeletonRows(6, label = str(R.string.loading)) }
                return@LazyColumn
            }
            if (p == null) {
                item(key = "gone") { EmptyState(str(R.string.pl_gone_title), body = str(R.string.pl_gone_body), icon = LineIcons.Note) }
                return@LazyColumn
            }
            item(key = "form") {
                Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlaylistCover(p.imagePath, mosaic(arts), Modifier.size(96.dp), corner = 16.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallButton(str(R.string.pl_change_image), { picker.launch(arrayOf("image/*")) }, icon = LineIcons.Image, filled = false, iconSize = 16.dp)
                            if (p.imagePath != null) TextLink(str(R.string.pl_use_covers), { pl.setImage(id, null) }, Modifier.height(36.dp), inset = 4.dp)
                            else Text(str(R.string.pl_no_image), style = NbType.sub, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                    }
                    GroupLabel(str(R.string.name))
                    FormField(name ?: p.name, { name = it.take(120) }, str(R.string.name), prose = true)
                    GroupLabel(str(R.string.description))
                    FormArea(description ?: p.description, { description = it.take(300) }, str(R.string.description), placeholder = str(R.string.pl_description_hint))
                    SecondaryButton(str(R.string.pl_add_songs), { actions.open(Page.PlaylistAdd(id)) }, Modifier.fillMaxWidth(), icon = LineIcons.Plus)
                    GroupLabel(qty(R.plurals.songs, rows.size, thousands(rows.size)) + if (rows.size > 1) str(R.string.pl_drag_to_sort) else "")
                }
            }
            items(rows, key = { it.id }) { item ->
                EditRow(item, item.trackId?.let { looks?.get(it) }, looks != null, reorder, order = { rows.map { it.id } }) {
                    scope.launch { pl.removeForUndo(item.id)?.let { e -> sheets.snack = Snack(str(R.string.pl_removed_x, e.title)) { pl.restore(e) } } }
                }
            }
        }
    }
}

/** Una canción al editar: quitar, portada, título, artista y el asa para ordenar. */
@Composable
private fun EditRow(item: PlaylistItemRow, look: Library.TrackLook?, ready: Boolean, reorder: RowReorder, order: () -> List<Long>, onRemove: () -> Unit) {
    val found = item.trackId != null
    Row(Modifier.dragged(reorder, item.id).fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // El botón sobresale 10 del margen, como en la lámina: así el ícono queda más cerca del borde.
        Box(Modifier.width(34.dp).wrapContentWidth(Alignment.End, unbounded = true)) {
            IconButton44(LineIcons.Minus, str(R.string.remove_x, item.title), onRemove, plain = true, tint = Nb.danger, iconSize = 22.dp)
        }
        if (found && !ready) Skeleton(Modifier.size(44.dp), RoundedCornerShape(12.dp)) else RowThumb(look, !found)
        Column(Modifier.weight(1f)) {
            Text(item.title, style = NbType.rowTitle, color = if (found) Nb.ink else Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.artist, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DragHandle(item.id, item.title, reorder, width = 32.dp, order = order)
    }
}

// ---------------------------------------------------------------- agregar canciones

private const val SONGS = 0
private const val ALBUMS = 1
private const val LIKED = 2

/** Una canción o un álbum para elegir. */
private class Pick(val id: Long, val title: String, val sub: String, val art: String?)

/** Lo encontrado y a qué responde: hasta que llega lo de ahora, no se puede decir que no hay nada. */
private class PickFound<T>(val query: String, val mode: Int, val list: List<T>)

/** Las portadas de los álbumes, leídas una vez cada una. Se usa fuera del hilo principal. */
private class AlbumArts(private val library: Library) {
    private val known = HashMap<Long, String?>()
    operator fun get(album: Long): String? = if (album in known) known[album] else library.dao.artOf(album).also { known[album] = it }
}

/** Las que se pueden elegir según lo escrito: hasta 500 canciones o 300 álbumes; con más, se busca. */
private fun picks(library: Library, mode: Int, query: String): Flow<List<Pick>> {
    val dao = library.dao
    val blank = Library.ftsQuery(query).isBlank()
    val key = Names.key(query)
    fun matches(title: String, artist: String) = blank || Names.key("$title $artist").contains(key)
    fun songs(l: List<SongRow>) = AlbumArts(library).let { arts -> l.take(500).map { Pick(it.id, it.title, "${it.artist} · ${it.album}", arts[it.albumId]) } }
    return when {
        mode == ALBUMS -> dao.albumsIn(0).map { l -> l.filter { matches(it.title, it.artist) }.take(300).map { Pick(it.id, it.title, it.artist, it.artPath) } }
        mode == LIKED -> dao.likedSongs(0).map { l -> songs(l.filter { matches(it.title, it.artist) }) }
        blank -> dao.songsIn(0).map(::songs)
        else -> library.search(query).map { l -> AlbumArts(library).let { arts -> l.map { Pick(it.id, it.title, "${it.artist} · ${it.album}", arts[it.albumId]) } } }
    }.flowOn(Dispatchers.IO)
}

/** Agregar canciones a una playlist: se eligen varias, sueltas, por álbum o de Me gusta, y se agregan juntas. */
@Composable
internal fun PlaylistAddPage(library: Library, id: Long, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val inList = remember(items) { items.orEmpty().mapNotNull { it.trackId }.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(SONGS) }
    val chosen = rememberSaveable(saver = IdsSaver) { mutableStateListOf() }
    val albums = rememberSaveable(saver = IdsSaver) { mutableStateListOf() }
    val albumSongs = remember { mutableStateMapOf<Long, List<Long>>() }
    LaunchedEffect(albums.toList()) {
        albums.filter { it !in albumSongs }.forEach { a -> albumSongs[a] = withContext(Dispatchers.IO) { library.dao.albumSongs(a).first().map { it.id } } }
    }
    val blank = Library.ftsQuery(query).isBlank()
    val found by remember(query, mode) { picks(library, mode, query).map { PickFound(query, mode, it) } }.collectAsState(null)
    val list = found?.takeIf { it.mode == mode && (it.query == query || it.list.isNotEmpty()) }?.list.takeIf { items != null }
    val total = remember(chosen.toList(), albums.toList(), albumSongs.toMap(), inList) { (chosen + albums.flatMap { albumSongs[it].orEmpty() }).distinct().filter { it !in inList } }

    val state = rememberLazyListState()
    // La página guarda lo elegido mientras se está en otra; al salir de ella, la próxima vez empieza de nuevo.
    val leave = { chosen.clear(); albums.clear(); query = ""; mode = SONGS; state.requestScrollToItem(0); onBack() }
    BackHandler(onBack = leave)

    val go = if (total.isEmpty()) str(R.string.pl_pick_songs) else str(R.string.pl_add_x, qty(R.plurals.songs, total.size, thousands(total.size)))
    KeyboardPage {
        // Un teléfono en horizontal con el teclado abierto: fijo abajo, el botón tapaba el campo; ahí va debajo de él.
        val tight = maxHeight < 200.dp
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = screenPadding(extraBottom = if (tight) 0.dp else 64.dp)) {
            item(key = "head") { ScreenHeader(str(R.string.pl_add_songs), onBack = leave, subtitle = playlist?.name?.let { str(R.string.pl_to_x, it) }) }
            item(key = "field") {
                SearchField(query, { query = it }, placeholder = str(R.string.search_your_library), clearLabel = str(R.string.delete), iconSize = 18.dp, endPadding = 7.dp, form = true)
            }
            item(key = "modes") {
                SourceChips(Modifier.padding(vertical = 12.dp)) {
                    listOf(R.string.songs_title, R.string.albums_title, R.string.liked).forEachIndexed { i, label -> Chip(str(label), selected = mode == i, onClick = { mode = i }) }
                }
            }
            if (tight) item(key = "go") {
                PrimaryButton(go, { pl.add(id, total); leave() }, Modifier.fillMaxWidth().padding(bottom = 12.dp).dimmed(total.isEmpty()), enabled = total.isNotEmpty(), icon = LineIcons.Plus)
            }
            if (list == null) item(key = "loading") { SkeletonRows(6, label = str(R.string.loading)) }
            else if (list.isEmpty()) item(key = "none") {
                when {
                    !blank -> EmptyState(str(R.string.no_results), body = str(R.string.try_fewer_words))
                    mode == LIKED -> EmptyState(str(R.string.pl_liked_none), icon = LineIcons.Heart)
                    else -> EmptyState(str(R.string.lib_empty_title))
                }
            } else {
                val on = if (mode == ALBUMS) albums else chosen
                items(list, key = { "$mode-${it.id}" }) { p -> PickRow(p, p.id in on, mode != ALBUMS && p.id in inList) { if (!on.remove(p.id)) on.add(p.id) } }
            }
        }
        if (!tight) BottomButton(go, total.isNotEmpty(), LineIcons.Plus) { pl.add(id, total); leave() }
    }
}

/** El botón fijo de una página (`.pfoot`): a todo el ancho, encima de la lista y del minirreproductor o del teclado. */
@Composable
internal fun BoxScope.BottomButton(text: String, enabled: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val bottom = (anchoredBottomSpace() + 6.dp).coerceAtLeast(12.dp)
    val shadow = NbShadow(0.dp, 10.dp, 30.dp, Color(0xFF28141E).copy(alpha = if (enabled) .18f else .08f))
    // Apagado es translúcido: debajo lleva el fondo de la página, para que no se lean las filas a través de él.
    Box(Modifier.align(Alignment.BottomCenter).padding(start = 18.dp, end = 18.dp, bottom = bottom).nbShadow(shadow, shape).background(Nb.bg, shape)) {
        PrimaryButton(text, onClick, Modifier.fillMaxWidth().dimmed(!enabled), enabled = enabled, icon = icon)
    }
}

@Composable
private fun PickRow(p: Pick, on: Boolean, already: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on || already, enabled = !already, role = Role.Checkbox) { onClick() }.padding(vertical = 4.dp).dimmed(already),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(p.art, Modifier.size(44.dp), corner = 12.dp, px = 120)
        Column(Modifier.weight(1f)) {
            Text(p.title, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (already) str(R.string.pl_already_in) else p.sub, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TickMark(on || already)
    }
}

// ---------------------------------------------------------------- vincular a mano

private class LinkResult(val track: TrackEntity, val art: String?)

/**
 * Vincular a mano una canción de una playlist: se busca en la biblioteca y tocar un resultado la vincula. Empieza con su
 * título y artista; si con eso no aparece nada, prueba solo con el título. Va sola en la hoja, abierta con `aboveKeyboard`.
 */
@Composable
internal fun LinkSheet(library: Library, item: PlaylistItemRow, look: Library.TrackLook?) {
    val sheets = LocalSheets.current
    val first = remember { "${item.title} ${item.artist}".trim() }
    var query by remember { mutableStateOf(first) }
    val found by remember(query) {
        if (Library.ftsQuery(query).isBlank()) flowOf(PickFound(query, 0, emptyList()))
        else library.search(query).map { l -> AlbumArts(library).let { arts -> PickFound(query, 0, l.take(40).map { LinkResult(it, arts[it.albumId]) }) } }.flowOn(Dispatchers.IO)
    }.collectAsState(null)
    val f = found
    val onlyTitle = f != null && f.query == query && f.list.isEmpty() && query == first && item.title.isNotBlank() && item.title != first
    LaunchedEffect(onlyTitle) { if (onlyTitle) query = item.title }
    val linked = item.trackId != null
    ListSheet {
        item(key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetTitle(str(R.string.search_your_library))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RowThumb(look, !linked)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = NbType.optionTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(item.artist, if (linked) item.album else str(R.string.pl_not_in_library_lower)).filter { it.isNotBlank() }.joinToString(" · "),
                            style = NbType.sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item(key = "field") {
            SearchField(query, { query = it }, Modifier.padding(vertical = 10.dp), placeholder = str(R.string.search_your_library), clearLabel = str(R.string.delete),
                iconSize = 18.dp, endPadding = 7.dp, form = true)
        }
        when {
            query.isBlank() -> Unit
            f == null || onlyTitle || f.list.isEmpty() && f.query != query -> item(key = "loading") { SkeletonRows(4, label = str(R.string.loading), gap = 0.dp) }
            f.list.isEmpty() -> item(key = "none") { NothingInSheet() }
            else -> items(f.list, key = { it.track.id }) { r ->
                val t = r.track
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = str(R.string.pl_link_with, t.title)) {
                    library.playlists.link(item.id, t.id)
                    sheets.close()
                }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ArtImage(r.art, Modifier.size(44.dp), corner = 12.dp, px = 120)
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(t.artist, t.album, if (t.durationMs > 0) Player.time(t.durationMs / 1000.0) else null).filter { it.isNotBlank() }.joinToString(" · "),
                            style = NbType.secondary.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** «Sin resultados» dentro de una hoja (`.empty` con menos aire: 22 arriba y abajo). */
@Composable
private fun NothingInSheet() = EmptyState(str(R.string.no_results), body = str(R.string.try_fewer_words), vertical = 22.dp)

// ---------------------------------------------------------------- actualizar desde el enlace

private enum class RemoveChoice(@androidx.annotation.StringRes val labelId: Int) {
    ALL(R.string.all_f), PICK(R.string.choose), NONE(R.string.none_f)
}

/** Actualizar una playlist desde su enlace: las nuevas se agregan al final y de las quitadas se elige cuáles se van también. */
@Composable
internal fun PlaylistUpdatePage(library: Library, id: Long, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Playlists.UpdatePreview>?>(null, id, attempt) {
        value = null
        value = try { Result.success(pl.previewUpdate(id)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    var choice by rememberSaveable { mutableStateOf(RemoveChoice.ALL) }
    val keep = rememberSaveable(saver = IdsSaver) { mutableStateListOf() }   // con «Elegir»: las que NO se quitan
    var applying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val service = playlist?.let { originName(it.origin) }
    val leave = { choice = RemoveChoice.ALL; keep.clear(); onBack() }
    BackHandler(onBack = leave)
    val removeIds = result?.getOrNull()?.removed.orEmpty().map { it.id }.filter { choice == RemoveChoice.ALL || choice == RemoveChoice.PICK && it !in keep }.toSet()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(extraBottom = 64.dp)) {
            item(key = "head") {
                ScreenHeader(str(R.string.pl_update_from_link), onBack = leave, subtitle = service?.let { listOfNotNull(playlist?.name, str(R.string.pl_from_lower, it)).joinToString(" · ") })
            }
            val r = result
            val e = r?.exceptionOrNull()
            when {
                r == null -> {
                    if (service != null) item(key = "reading") { Banner(str(R.string.pl_reading_page, service), tone = BannerTone.Ok, icon = LineIcons.Refresh, strong = true) }
                    item(key = "loading") { SkeletonRows(5, Modifier.padding(top = 14.dp), label = str(R.string.loading)) }
                }
                e != null -> item(key = "error") {
                    Banner(e.message ?: str(R.string.no_connection_lower), title = str(R.string.pl_link_unreadable), tone = BannerTone.Bad, icon = LineIcons.Link,
                        actionLabel = str(R.string.retry), onAction = { attempt++ })
                }
                else -> changes(r.getOrThrow(), choice, { choice = it }, removeIds) { id -> if (!keep.remove(id)) keep.add(id) }
            }
        }
        result?.getOrNull()?.let { u ->
            BottomButton(if (u.added.isEmpty() && u.removed.isEmpty()) str(R.string.done) else str(R.string.pl_apply_x, u.added.size, removeIds.size), !applying) {
                applying = true
                scope.launch {
                    if (u.added.isEmpty() && removeIds.isEmpty()) pl.markRefreshed(id).join() else pl.applyUpdate(u, removeIds)
                    applying = false; leave()
                }
            }
        }
    }
}

/** Lo que cambió en la página del servicio. Las quitadas pueden ser miles: cada una dibuja su tramo de la tarjeta. */
private fun LazyListScope.changes(u: Playlists.UpdatePreview, choice: RemoveChoice, onChoice: (RemoveChoice) -> Unit, removing: Set<Long>, onToggle: (Long) -> Unit) {
    var first = true
    fun block(key: String, content: @Composable LazyItemScope.() -> Unit) {
        val top = if (first) 0.dp else 14.dp
        first = false
        item(key = key) { Box(Modifier.padding(top = top)) { content() } }
    }
    if (u.added.isEmpty() && u.removed.isEmpty() && !u.partial) block("same") {
        Banner(str(R.string.pl_no_changes, u.service), title = str(R.string.pl_up_to_date), tone = BannerTone.Ok, icon = LineIcons.Check)
    }
    if (u.added.isNotEmpty()) block("added") {
        GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChangeHead("+${u.added.size}", PillTone.Ok, str(if (u.added.size == 1) R.string.pl_new_song else R.string.pl_new_songs), str(R.string.pl_added_at_end))
            u.added.take(50).forEach { c -> ChangeLine(c.title, c.artist, struck = false) }
            if (u.added.size > 50) Text(str(R.string.and_n_more, u.added.size - 50), style = NbType.sub)
        }
    }
    if (u.removed.isNotEmpty()) {
        block("removed") {
            Column(Modifier.fillMaxWidth().glassSlice(first = true, last = false).padding(start = 15.dp, end = 15.dp, top = 13.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChangeHead("−${u.removed.size}", PillTone.Bad, str(R.string.pl_removed_in, u.service), str(R.string.pl_remove_too))
                SegmentedPill(RemoveChoice.entries.map { str(it.labelId) }, choice.ordinal, { onChoice(RemoveChoice.entries[it]) }, Modifier.fillMaxWidth())
            }
        }
        itemsIndexed(u.removed, key = { _, e -> e.id }) { i, e -> RemovedLine(e, e.id in removing, choice == RemoveChoice.PICK, i == u.removed.lastIndex) { onToggle(e.id) } }
    }
    if (u.partial) block("partial") { Banner(str(R.string.pl_partial_body), title = str(R.string.pl_partial_title, u.service), icon = LineIcons.Info) }
    block("kept") { Text(str(R.string.pl_manual_kept), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
}

@Composable
private fun RemovedLine(e: PlaylistItemEntity, removing: Boolean, choosing: Boolean, last: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().glassSlice(first = false, last = last).padding(start = 15.dp, end = 15.dp, bottom = if (last) 13.dp else 0.dp)
        .then(if (choosing) Modifier.toggleable(removing, role = Role.Checkbox) { onToggle() } else Modifier),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (choosing) TickMark(removing, danger = true)
        ChangeLine(e.title, e.artist, struck = removing)
    }
}

@Composable
private fun ChangeHead(badge: String, tone: PillTone, title: String, help: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill(badge, tone = tone)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            Text(help, style = NbType.sub)
        }
    }
}

@Composable
private fun ChangeLine(title: String, artist: String, struck: Boolean) {
    Column(Modifier.heightIn(min = 46.dp).padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = NbType.rowTitle, color = if (struck) Nb.muted else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (struck) TextDecoration.LineThrough else null)
        Text(artist, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
