package app.nimbeat.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.PlaylistItemRow
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.PlaylistRow
import app.nimbeat.library.db.SongRow
import app.nimbeat.library.dropbox.DropboxEntry
import app.nimbeat.library.playlists.Match
import app.nimbeat.library.playlists.PlaylistService
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.playlists.RemotePlaylist
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- pestaña Playlists (fase 6)

/** La pestaña Playlists de la Biblioteca: Me gusta, las playlists y los botones para crear o importar. */
internal fun LazyGridScope.playlistsTab(
    rows: List<PlaylistRow>, liked: Int, state: Playlists.ImportState, actions: SongActions,
    onNew: () -> Unit, onImport: () -> Unit, onClearState: () -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Actions {
            TextAction("Nueva playlist", onNew)
            TextAction("Importar", onImport)
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) { ImportStatus(state, actions, onClearState) }
    item(span = { GridItemSpan(maxLineSpan) }, key = "liked") {
        PlaylistLine("Me gusta", plural(liked, "canción", "canciones"), null, liked = true) { actions.open(Page.Liked) }
    }
    if (rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
        Text("Crea una playlist o importa las tuyas: archivos M3U o PLS, CSV de Spotify, Apple Music o Tidal, o directo desde Spotify y Tidal.",
            fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(vertical = 8.dp))
    }
    items(rows.size, key = { "p" + rows[it].id }, span = { GridItemSpan(maxLineSpan) }) { i ->
        val p = rows[i]
        PlaylistLine(p.name, plural(p.items, "canción", "canciones") + (if (p.unmatched > 0) " · ${thousands(p.unmatched)} sin emparejar" else "") +
            originLabel(p.origin).let { if (it.isEmpty()) "" else " · $it" }, p.artPath) { actions.open(Page.Playlist(p.id)) }
    }
}

private fun originLabel(origin: String) = when (origin) {
    PlaylistOrigin.SPOTIFY -> "Spotify"
    PlaylistOrigin.TIDAL -> "Tidal"
    PlaylistOrigin.M3U -> "M3U"
    PlaylistOrigin.PLS -> "PLS"
    PlaylistOrigin.CSV -> "CSV"
    else -> ""
}

@Composable
private fun PlaylistLine(name: String, sub: String, art: String?, liked: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir $name", onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Nb.surface2), contentAlignment = Alignment.Center) {
            when {
                liked -> Icon(HeartFilled, null, tint = Nb.accent, modifier = Modifier.size(24.dp))
                art != null -> ArtImage(art, Modifier.fillMaxSize(), corner = 10.dp, px = 200)
                else -> Icon(LineIcons.Queue, null, tint = Nb.muted, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
    }
}

/** Avance o resultado de la última importación. */
@Composable
internal fun ImportStatus(state: Playlists.ImportState, actions: SongActions, onClear: () -> Unit) {
    when {
        state.running -> NbCard(spacing = 8.dp, padding = 14.dp) {
            Text("Importando \"${state.name}\"…", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            if (state.total > 0) Text("Emparejando con tu biblioteca: ${thousands(state.done)} de ${thousands(state.total)}", fontSize = 12.sp, color = Nb.soft)
            ThinProgress(if (state.total > 0) state.done / state.total.toFloat() else null)
        }
        state.result != null -> NbCard(spacing = 8.dp, padding = 14.dp) {
            Text(state.result.orEmpty(), fontSize = 13.sp, lineHeight = 18.sp, color = Nb.text)
            Actions {
                state.playlistId?.let { id -> TextAction("Abrir", { onClear(); actions.open(Page.Playlist(id)) }) }
                TextAction("Listo", onClear, color = Nb.muted)
            }
        }
        state.error != null -> NbCard(spacing = 8.dp, padding = 14.dp) {
            Text("No se pudo importar: ${state.error}", fontSize = 13.sp, lineHeight = 18.sp, color = Nb.danger)
            Actions { TextAction("Listo", onClear, color = Nb.muted) }
        }
    }
}

// ---------------------------------------------------------------- página de una playlist

@Composable
internal fun PlaylistPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val songs by remember(id) { library.dao.playlistSongs(id) }.collectAsState(emptyList())
    val byId = remember(songs) { songs.associateBy { it.id } }
    var onlyMissing by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf<PlaylistItemRow?>(null) }
    val list = items ?: return
    val ids = list.mapNotNull { it.trackId }
    val missing = list.count { it.trackId == null }
    val totalMs = list.sumOf { it.trackId?.let(byId::get)?.durationMs ?: it.durationMs }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { SubpageHeader(playlist?.name ?: "Playlist", onBack, subtitle = plural(list.size, "canción", "canciones") + " · " + longTime(totalMs) +
            originLabel(playlist?.origin.orEmpty()).let { if (it.isEmpty()) "" else " · importada de $it" }) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                Actions {
                    TextAction("Reproducir", { actions.play(ids, 0, false) }, enabled = ids.isNotEmpty())
                    TextAction("Aleatorio", { actions.play(ids, 0, true) }, enabled = ids.isNotEmpty())
                    TextAction("A la cola", { actions.addToQueue(ids) }, enabled = ids.isNotEmpty())
                }
                Actions {
                    TextAction("Cambiar nombre", { rename = true })
                    TextAction(if (confirmDelete) "¿Seguro? Borrar" else "Borrar playlist", {
                        if (confirmDelete) { pl.delete(id); onBack() } else confirmDelete = true
                    }, color = Nb.danger)
                }
            }
        }
        if (missing > 0) item {
            NbCard(spacing = 6.dp, padding = 14.dp) {
                Text("${plural(missing, "canción no está", "canciones no están")} en tu biblioteca", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.warn)
                Text("No suenan hasta vincularlas. Se vuelven a buscar solas después de cada escaneo; también puedes elegirlas a mano.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                Actions { TextAction(if (onlyMissing) "Ver todas" else "Ver solo las que faltan", { onlyMissing = !onlyMissing }) }
            }
        }
        if (list.isEmpty()) item {
            Text("Vacía. Agrega canciones desde el menú ⋮ de cualquier canción o con \"Agregar a playlist\" en un álbum.",
                fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(vertical = 10.dp))
        }
        val shown = if (onlyMissing) list.withIndex().filter { it.value.trackId == null } else list.withIndex().toList()
        items(shown, key = { it.value.id }) { (i, item) ->
            val song = item.trackId?.let(byId::get)
            PlaylistItemLine(item, song, i, list.size,
                onPlay = { item.trackId?.let { t -> actions.play(ids, ids.indexOf(t), false) } ?: run { linking = item } },
                onLink = { linking = item },
                onMove = { to -> pl.move(id, i, to) },
                onRemove = { pl.remove(item.id) },
                actions = actions)
        }
    }
    if (rename) NameDialog("Cambiar nombre", playlist?.name.orEmpty(), "Guardar", { pl.rename(id, it); rename = false }, { rename = false })
    linking?.let { LinkDialog(library, it) { linking = null } }
}

@Composable
private fun PlaylistItemLine(
    item: PlaylistItemRow, song: SongRow?, index: Int, size: Int, onPlay: () -> Unit, onLink: () -> Unit,
    onMove: (Int) -> Unit, onRemove: () -> Unit, actions: SongActions,
) {
    var menu by remember { mutableStateOf(false) }
    val found = item.trackId != null
    Row(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${index + 1}", fontFamily = Mono, color = Nb.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 10.dp))
        Column(Modifier.weight(1f)) {
            Text(song?.title ?: item.title, fontSize = 15.sp, color = if (found) Nb.text else Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (found) "${song?.artist ?: item.artist} · ${song?.album ?: item.album}" else "${item.artist} · no está en tu biblioteca",
                color = if (found) Nb.muted else Nb.warn, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (song != null) qualityOf(song.rate, song.bits, song.dsd, song.formats, song.kbps)?.let { SongQuality(it) }
        if (song != null && !song.available) SourceDot(cloud = true, size = 6.dp)
        if (!found) TextAction("Vincular", onLink)
        Box {
            IconTap(LineIcons.More, "Más opciones de ${item.title}", { menu = true }, tint = Nb.muted)
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                val t = item.trackId
                if (t != null) {
                    DropdownMenuItem({ Text("Reproducir a continuación", color = Nb.text) }, { menu = false; actions.playNext(listOf(t)) })
                    DropdownMenuItem({ Text("Agregar a la cola", color = Nb.text) }, { menu = false; actions.addToQueue(listOf(t)) })
                    song?.let { s -> DropdownMenuItem({ Text("Ir al álbum", color = Nb.text) }, { menu = false; actions.open(Page.Album(s.albumId)) }) }
                }
                DropdownMenuItem({ Text(if (found) "Cambiar la canción vinculada…" else "Vincular a una canción…", color = Nb.text) }, { menu = false; onLink() })
                if (index > 0) DropdownMenuItem({ Text("Subir", color = Nb.text) }, { menu = false; onMove(index - 1) })
                if (index < size - 1) DropdownMenuItem({ Text("Bajar", color = Nb.text) }, { menu = false; onMove(index + 1) })
                if (index > 0) DropdownMenuItem({ Text("Al principio", color = Nb.text) }, { menu = false; onMove(0) })
                DropdownMenuItem({ Text("Quitar de la playlist", color = Nb.danger) }, { menu = false; onRemove() })
            }
        }
    }
    if (item.matchedBy == Match.FUZZY && found) Text("Emparejada por parecido: revisa que sea la correcta.", fontSize = 11.sp, color = Nb.muted,
        modifier = Modifier.padding(start = 22.dp, bottom = 4.dp))
}

/** "1 h 12 min" o "42 min". */
private fun longTime(ms: Long): String {
    val min = (ms / 60_000).toInt()
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

// ---------------------------------------------------------------- Me gusta

@Composable
internal fun LikedPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val songs by remember { library.dao.likedSongs(0) }.collectAsState(emptyList())
    val ids = songs.map { it.id }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { SubpageHeader("Me gusta", onBack, subtitle = plural(songs.size, "canción", "canciones") + " · la última primero") }
        item {
            Actions {
                TextAction("Reproducir", { actions.play(ids, 0, false) }, enabled = ids.isNotEmpty())
                TextAction("Aleatorio", { actions.play(ids, 0, true) }, enabled = ids.isNotEmpty())
                TextAction("Agregar a playlist", { actions.addToPlaylist(ids) }, enabled = ids.isNotEmpty())
            }
        }
        if (songs.isEmpty()) item {
            Text("Toca el corazón en Reproduciendo para guardar una canción aquí.", fontSize = 13.sp, color = Nb.soft, modifier = Modifier.padding(vertical = 10.dp))
        }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, s -> SongLine(s, showAlbum = true, actions = actions) { actions.play(ids, i, false) } }
    }
}

// ---------------------------------------------------------------- diálogos

/** Pide un nombre (crear o renombrar una playlist). */
@Composable
internal fun NameDialog(title: String, initial: String, confirm: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(title, color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = { NbTextField(text, { text = it.take(120) }, "Nombre") },
        confirmButton = { TextAction(confirm, { onDone(text) }, enabled = text.isNotBlank()) },
        dismissButton = { TextAction("Cancelar", onDismiss, color = Nb.muted) },
    )
}

@Composable
internal fun NbTextField(value: String, onChange: (String) -> Unit, label: String, mono: Boolean = false) {
    Box(Modifier.fillMaxWidth().background(Nb.surface2, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp)) {
        if (value.isEmpty()) Text(label, fontSize = 14.sp, color = Nb.muted)
        BasicTextField(value, onChange, singleLine = true,
            textStyle = TextStyle(fontFamily = if (mono) Mono else Manrope, fontSize = if (mono) 13.sp else 15.sp, color = Nb.text),
            cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
    }
}

/** Elegir a qué playlist agregar canciones, o crear una nueva con ellas. */
@Composable
internal fun AddToPlaylistDialog(library: Library, ids: List<Long>, onDismiss: () -> Unit) {
    val rows by remember { library.playlists.all() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("Nueva playlist", "", "Crear", { name -> scope.launch { library.playlists.create(name, ids) }; onDismiss() }, onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text("Agregar ${plural(ids.size, "canción", "canciones")} a…", color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(LineIcons.Plus, null, tint = Nb.accent, modifier = Modifier.size(20.dp))
                        Text("Nueva playlist", color = Nb.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                items(rows, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { library.playlists.add(p.id, ids); onDismiss() }.padding(vertical = 10.dp)) {
                        Text(p.name, color = Nb.text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(thousands(p.items), color = Nb.muted, fontFamily = Mono, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = { TextAction("Cancelar", onDismiss, color = Nb.muted) },
    )
}

/** Vincular a mano una canción de una playlist: se busca en la biblioteca (empieza con su título y artista). */
@Composable
private fun LinkDialog(library: Library, item: PlaylistItemRow, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("${item.title} ${item.artist}".trim()) }
    val blank = Library.ftsQuery(query).isBlank()
    val results by remember(query) { if (blank) flowOf(emptyList()) else library.search(query) }.collectAsState(emptyList())
    // Si con artista no aparece nada, se prueba solo con el título.
    LaunchedEffect(results, query) { if (!blank && results.isEmpty() && query == "${item.title} ${item.artist}".trim() && item.title.isNotBlank()) query = item.title }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = {
            Column {
                Text("Vincular", color = Nb.text, fontWeight = FontWeight.ExtraBold)
                Text("${item.title} · ${item.artist}", color = Nb.soft, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NbTextField(query, { query = it }, "Buscar en tu biblioteca")
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (results.isEmpty()) item { Text("Sin resultados. Prueba con menos palabras.", color = Nb.muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                    items(results.take(40), key = { it.id }) { t ->
                        Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Vincular con ${t.title}") { library.playlists.link(item.id, t.id); onDismiss() }
                            .padding(vertical = 8.dp)) {
                            Text(t.title, color = Nb.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${t.artist} · ${t.album}" + (if (t.durationMs > 0) " · " + Player.time(t.durationMs / 1000.0) else ""),
                                color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextAction("Cancelar", onDismiss, color = Nb.muted) },
    )
}

// ---------------------------------------------------------------- importar

@Composable
internal fun ImportPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val state by pl.state.collectAsState()
    val events by pl.serviceEvents.collectAsState()
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let(pl::importFile) }
    var dropboxFiles by remember { mutableStateOf<List<Pair<Long, DropboxEntry>>?>(null) }
    var dropboxBusy by remember { mutableStateOf(false) }
    var dropboxError by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SubpageHeader("Importar playlists", onBack, subtitle = "Se emparejan con tus archivos; no se reproduce desde los servicios.") }
        item { ImportStatus(state, actions, pl::clearState) }
        item {
            OptionCard("Un archivo del teléfono", "M3U, M3U8 o PLS (de otro reproductor o de tu PC), o CSV exportado de un servicio.") {
                Actions { TextAction("Elegir archivo", { picker.launch(arrayOf("*/*")) }, enabled = !state.running) }
                OptionNote("CSV: Spotify con exportify.net; Apple Music, Tidal, YouTube Music y otros con TuneMyMusic o Soundiiz (exportar a archivo CSV).")
            }
        }
        if (sources.any { it.kind == app.nimbeat.library.db.SourceKind.DROPBOX }) item {
            OptionCard("En tu Dropbox", "Busca archivos M3U, M3U8, PLS y CSV dentro de tus carpetas de música.") {
                val files = dropboxFiles
                when {
                    dropboxBusy -> Text("Buscando…", fontSize = 13.sp, color = Nb.soft)
                    files == null -> Actions {
                        TextAction("Buscar en Dropbox", {
                            dropboxBusy = true; dropboxError = null
                            scope.launch {
                                runCatching { library.dropboxPlaylistFiles() }.onSuccess { dropboxFiles = it }.onFailure { dropboxError = it.message ?: "sin conexión" }
                                dropboxBusy = false
                            }
                        })
                    }
                    files.isEmpty() -> Text("No hay archivos de playlist en tus carpetas de Dropbox.", fontSize = 13.sp, color = Nb.soft)
                    else -> files.forEach { (sourceId, e) ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !state.running) { library.importDropboxPlaylist(sourceId, e) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.pathDisplay.substringAfterLast('/'), fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.pathDisplay.substringBeforeLast('/').ifEmpty { "/" }, fontSize = 11.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("Importar", color = Nb.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                dropboxError?.let { Text("No se pudo buscar: $it", fontSize = 12.sp, color = Nb.danger) }
            }
        }
        pl.services.forEach { service -> item(key = service.id + events.first) { ServiceCard(library, service, state.running, events.second) } }
    }
}

/** Conectar Spotify o Tidal con la app propia del usuario y elegir qué playlists importar. */
@Composable
private fun ServiceCard(library: Library, service: PlaylistService, busy: Boolean, loginError: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf(service.clientId.orEmpty()) }
    var lists by remember { mutableStateOf<List<RemotePlaylist>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val chosen = remember { mutableStateListOf<String>() }
    val portal = if (service.id == "spotify") "developer.spotify.com/dashboard" else "developer.tidal.com/dashboard"
    OptionCard(service.label, if (service.connected) "Conectado. Elige qué playlists importar." else
        "Para conectarlo necesitas registrar tu propia app (gratis) en $portal. Nimbeat solo lee tus playlists.") {
        if (!service.connected) {
            Text("1. Crea una app en $portal.\n2. Como Redirect URI pon exactamente:", fontSize = 13.sp, lineHeight = 19.sp, color = Nb.soft)
            SelectionContainer { Text(service.redirectUri, fontFamily = Mono, fontSize = 13.sp, color = Nb.text) }
            Text("3. Copia el Client ID de tu app y pégalo aquí (no hace falta el Client Secret).", fontSize = 13.sp, lineHeight = 19.sp, color = Nb.soft)
            NbTextField(clientId, { clientId = it.trim().take(80) }, "Client ID de ${service.label}", mono = true)
            Actions {
                TextAction("Conectar", {
                    library.playlists.setClientId(service, clientId)
                    error = null
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(service.startLogin()))) }.onFailure { error = it.message }
                }, enabled = clientId.length >= 8)
            }
            loginError?.let { Text(it, fontSize = 12.sp, color = Nb.danger) }
        } else {
            val l = lists
            when {
                loading -> Text("Leyendo tus playlists…", fontSize = 13.sp, color = Nb.soft)
                l == null -> Actions {
                    TextAction("Ver mis playlists", {
                        loading = true; error = null
                        scope.launch {
                            runCatching { service.playlists() }.onSuccess { lists = it }.onFailure { error = it.message ?: "sin conexión" }
                            loading = false
                        }
                    })
                    TextAction("Desconectar", { library.playlists.disconnect(service) }, color = Nb.danger)
                }
                else -> {
                    l.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable { if (p.id in chosen) chosen.remove(p.id) else chosen.add(p.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(p.id in chosen, { if (it) chosen.add(p.id) else chosen.remove(p.id) },
                                colors = CheckboxDefaults.colors(checkedColor = Nb.accent, uncheckedColor = Nb.muted, checkmarkColor = Nb.bg))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.tracks >= 0) Text(plural(p.tracks, "canción", "canciones"), fontSize = 11.sp, color = Nb.muted)
                            }
                        }
                    }
                    Actions {
                        TextAction(if (chosen.isEmpty()) "Importar" else "Importar ${chosen.size}", {
                            library.playlists.importRemote(service, l.filter { it.id in chosen }); chosen.clear()
                        }, enabled = chosen.isNotEmpty() && !busy)
                        TextAction(if (chosen.size == l.size) "Ninguna" else "Todas", {
                            if (chosen.size == l.size) chosen.clear() else { chosen.clear(); chosen.addAll(l.map { it.id }) }
                        }, color = Nb.muted)
                    }
                    OptionNote("Si importas de nuevo una playlist, se actualiza y se conservan las canciones que vinculaste a mano.")
                }
            }
            error?.let { Text("Error: $it", fontSize = 12.sp, color = Nb.danger) }
        }
    }
}
