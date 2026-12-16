package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.nimbeat.library.CopyMode
import app.nimbeat.library.CopyPolicy
import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.PlaylistArt
import app.nimbeat.library.db.PlaylistItemEntity
import app.nimbeat.library.db.PlaylistItemRow
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.PlaylistRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.dropbox.DropboxEntry
import app.nimbeat.library.playlists.Match
import app.nimbeat.library.playlists.PlaylistLinks
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Playlists (fase 6, D-131): mismo lenguaje visual que el resto de la app (tarjetas de superficie, acento, Mono para
// datos técnicos y los sellos de calidad de D-128).

private val CoverHiRes = Color(0xFFD9B25A)
private val CoverDsd = Color(0xFFB9A3E8)
private val CoverCd = Color(0xFFDDE2EA)
private val CoverLossy = Color(0xFF5A5268)
private val Amber = Color(0xFFE8B86A)

/** Nombre del origen para mostrar (en mayúsculas en las franjas). */
internal fun originName(origin: String) = when (origin) {
    PlaylistOrigin.SPOTIFY -> "Spotify"
    PlaylistOrigin.APPLE -> "Apple Music"
    PlaylistOrigin.TIDAL -> "Tidal"
    PlaylistOrigin.TIDAL_SYNC -> "tu cuenta de Tidal"
    PlaylistOrigin.SERVER_SYNC -> "tu servidor"
    PlaylistOrigin.M3U -> "M3U"
    PlaylistOrigin.PLS -> "PLS"
    "CSV" -> "CSV"
    else -> "Nimbeat"
}

private fun originColor(origin: String) = when (origin) {
    PlaylistOrigin.SPOTIFY -> Color(0xFF1ED760)
    PlaylistOrigin.APPLE -> Color(0xFFFA586A)
    PlaylistOrigin.TIDAL, PlaylistOrigin.TIDAL_SYNC -> Nb.tidal
    PlaylistOrigin.SERVER_SYNC -> Nb.server
    else -> Nb.accent
}

/** "hoy", "ayer", "hace 3 días"… */
internal fun relativeDay(at: Long, now: Long = System.currentTimeMillis()): String {
    if (at <= 0) return ""
    val days = ((now - at) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "hoy"
        days == 1 -> "ayer"
        days < 14 -> "hace $days días"
        days < 60 -> "hace ${days / 7} semanas"
        days < 730 -> "hace ${days / 30} meses"
        else -> "hace ${days / 365} años"
    }
}

/** "3 h 12 min" o "42 min". */
private fun longTime(ms: Long): String {
    val min = (ms / 60_000).toInt()
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

/** Portadas de cada playlist, hasta 4, en el orden en que aparecen. */
internal fun groupArts(list: List<PlaylistArt>): Map<Long, List<String>> =
    list.groupBy({ it.playlistId }, { it.artPath }).mapValues { it.value.take(4) }

// ---------------------------------------------------------------- portada (mosaico)

/** Imagen propia, mosaico de 2×2 portadas, una portada sola o la nota de Nimbeat si no hay ninguna. */
@Composable
internal fun PlaylistCover(image: String?, arts: List<String>, modifier: Modifier, corner: Dp = 12.dp, px: Int = 300) {
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(Nb.surface2)) {
        when {
            image != null -> ArtImage(image, Modifier.matchParentSize(), corner = corner, px = px * 2)
            arts.size >= 4 -> Column(Modifier.matchParentSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) {
                    for (c in 0..1) ArtImage(arts[r * 2 + c], Modifier.weight(1f).fillMaxHeight(), corner = 0.dp, px = px)
                }
            }
            arts.isNotEmpty() -> ArtImage(arts[0], Modifier.matchParentSize(), corner = corner, px = px * 2)
            else -> NoteArt(Modifier.matchParentSize())
        }
    }
}

/** La nota musical sobre un degradé del acento: cuando no hay ninguna imagen. */
@Composable
private fun NoteArt(modifier: Modifier, iconSize: Dp? = null) {
    Box(modifier.background(Brush.linearGradient(listOf(Nb.accent.copy(alpha = .28f), Nb.surface2))), contentAlignment = Alignment.Center) {
        Icon(LineIcons.Note, null, tint = Nb.accent, modifier = if (iconSize != null) Modifier.size(iconSize) else Modifier.fillMaxSize(.36f))
    }
}

// ---------------------------------------------------------------- pestaña Playlists

/** La pestaña Playlists de la Biblioteca: botones, Me gusta destacado y la cuadrícula de playlists. */
internal fun LazyGridScope.playlistsTab(
    rows: List<PlaylistRow>, arts: Map<Long, List<String>>, liked: Int, likedMs: Long, state: Playlists.ImportState,
    actions: SongActions, onNew: () -> Unit, onImport: () -> Unit, onClearState: () -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Nueva", LineIcons.Plus, onNew, filled = false)
            PillButton("Importar enlace", LineIcons.Link, onImport, filled = false)
        }
    }
    if (state.running || state.result != null || state.error != null || state.existingId != null)
        item(span = { GridItemSpan(maxLineSpan) }) { ImportStatus(state, actions, onClearState) }
    item(span = { GridItemSpan(maxLineSpan) }, key = "liked") { LikedCard(liked, likedMs) { actions.open(Page.Liked) } }
    item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Tus playlists", Modifier.padding(top = 0.dp)) }
    if (rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
        NbCard(spacing = 6.dp) {
            Text("Todavía no tienes playlists", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text("Crea una con \"Nueva\" o pega el enlace de una playlist pública de Spotify, Apple Music o Tidal.",
                fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
        }
    }
    items(rows.size, key = { "p" + rows[it].id }) { i -> PlaylistTile(rows[i], arts[rows[i].id].orEmpty()) { actions.open(Page.Playlist(rows[i].id)) } }
}

@Composable
private fun LikedCard(count: Int, ms: Long, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(Nb.accent.copy(alpha = .20f), Nb.surface)))
            .clickable(onClickLabel = "Abrir Me gusta", onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Nb.accent), contentAlignment = Alignment.Center) {
            Icon(HeartFilled, null, tint = Nb.onAccent, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f)) {
            Text("Me gusta", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            Text(if (count == 0) "Toca el corazón en Reproduciendo" else plural(count, "canción", "canciones"), fontSize = 13.sp, color = Nb.soft)
        }
        if (ms > 0) Text(longTime(ms), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted)
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun PlaylistTile(p: PlaylistRow, arts: List<String>, onClick: () -> Unit) {
    val found = p.items - p.unmatched
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Abrir ${p.name}", onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            PlaylistCover(p.imagePath, arts, Modifier.matchParentSize())
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                .background(Color(0xD1100E16)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(originColor(p.origin)))
                Spacer(Modifier.width(5.dp))
                Text(originName(p.origin).uppercase(), fontFamily = Mono, fontSize = 9.sp, letterSpacing = .6.sp, color = Nb.soft,
                    maxLines = 1, modifier = Modifier.weight(1f))
                val missing = p.unmatched > 0
                Text(if (missing) "$found/${p.items}" else thousands(p.items), fontFamily = Mono, fontSize = 10.sp, maxLines = 1,
                    color = if (missing) Amber else Nb.text,
                    modifier = if (missing) Modifier.border(1.dp, Color(0xFF5A4526), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp) else Modifier)
            }
        }
        Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp))
        Text(plural(p.items, "canción", "canciones") + (if (p.durationMs > 0) " · " + longTime(p.durationMs) else ""),
            fontSize = 12.sp, color = Nb.muted, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

/** Botón de píldora: relleno con el acento (principal) o con borde (secundario). */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun PillButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit, filled: Boolean = true,
                        enabled: Boolean = true, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier.height(40.dp).clip(shape)
            .then(if (filled) Modifier.background(if (enabled) Nb.accent else Nb.surface2) else Modifier.border(1.dp, Nb.line.copy(alpha = .3f), shape).background(Nb.surface))
            .then(if (onLongClick == null) Modifier.clickable(enabled = enabled, onClick = onClick)
                else Modifier.combinedClickable(enabled = enabled, onLongClickLabel = "Más formas de reproducir", onLongClick = onLongClick, onClick = onClick))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        val c = if (!enabled) Nb.muted else if (filled) Nb.onAccent else Nb.text
        icon?.let { Icon(it, null, tint = c, modifier = Modifier.size(17.dp)) }
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1)
    }
}

/** Avance o resultado de la última importación (también en la pestaña). */
@Composable
internal fun ImportStatus(state: Playlists.ImportState, actions: SongActions, onClear: () -> Unit) {
    when {
        state.running -> NbCard(spacing = 8.dp, padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.origin.isNotEmpty()) Box(Modifier.size(8.dp).clip(CircleShape).background(originColor(state.origin)))
                Text(if (state.total > 0) "Importando \"${state.name}\"" else state.name.ifEmpty { "Importando…" },
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (state.total > 0) "Buscando en tu biblioteca: ${thousands(state.done)} de ${thousands(state.total)}"
                else "Leyendo la página pública de ${originName(state.origin).takeIf { state.origin.isNotEmpty() } ?: "la playlist"}…",
                fontSize = 12.sp, color = Nb.soft)
            ThinProgress(if (state.total > 0) state.done / state.total.toFloat() else null)
        }
        state.existingId != null -> NbCard(spacing = 8.dp, padding = 14.dp) {
            val existing = state.existingId ?: return@NbCard
            Text("Ya importaste \"${state.name}\"", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text("Para traer los cambios del enlace, actualízala: eliges qué hacer con las canciones quitadas.", fontSize = 12.sp,
                lineHeight = 17.sp, color = Nb.soft)
            Actions {
                TextAction("Actualizar", { onClear(); actions.open(Page.PlaylistUpdate(existing)) })
                TextAction("Abrir", { onClear(); actions.open(Page.Playlist(existing)) })
                TextAction("Listo", onClear, color = Nb.muted)
            }
        }
        state.result != null -> NbCard(spacing = 6.dp, padding = 14.dp) {
            Text(state.name, fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(thousands(state.matched), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text("de ${thousands(state.imported)} encontradas", fontSize = 14.sp, color = Nb.soft, modifier = Modifier.padding(bottom = 4.dp))
            }
            val missing = state.imported - state.matched
            if (missing > 0) Text("${plural(missing, "falta", "faltan")}: puedes buscarlas en tu biblioteca o vincularlas a mano.",
                fontSize = 12.sp, lineHeight = 17.sp, color = Amber)
            state.remoteTotal?.let { total ->
                Text(if (total > 0) "La página de ${originName(state.origin)} mostró ${thousands(state.imported)} de ${thousands(total)}."
                    else "Spotify no entregó el resto: llegaron solo las primeras ${Playlists.SPOTIFY_PAGE}. Prueba Actualizar más tarde.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
            }
            Actions {
                state.playlistId?.let { id -> TextAction("Abrir", { onClear(); actions.open(Page.Playlist(id)) }) }
                TextAction("Listo", onClear, color = Nb.muted)
            }
        }
        state.error != null -> NbCard(spacing = 8.dp, padding = 14.dp) {
            Text("No se pudo importar", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.danger)
            Text(state.error.orEmpty(), fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
            Actions { TextAction("Listo", onClear, color = Nb.muted) }
        }
    }
}

// ---------------------------------------------------------------- página de una playlist

/** Cómo suena cada canción: la calidad de la copia que suena. */
private fun Library.TrackCopy.quality(): Quality? = qualityOf(rate, bits, format == "DSF" || format == "DFF", format, kbps)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaylistPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val arts by remember(id) { library.dao.playlistArts().map { l -> l.filter { it.playlistId == id }.map { it.artPath }.take(4) } }.collectAsState(emptyList())
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val list = items ?: return
    val trackIds = remember(list) { list.mapNotNull { it.trackId } }
    // D-147: la regla de esta playlist, las copias fijadas por canción y, sin conexión, solo lo del teléfono.
    val rule = CopyPolicy(CopyMode.of(playlist?.copyRule), CopyPolicy.parseOrder(playlist?.copyOrder.orEmpty()))
    val pins = remember(list) { list.mapNotNull { r -> r.trackId?.let { t -> r.pinInstance?.let { t to it } } }.toMap() }
    // La conexión la decide la biblioteca (la misma que elige la copia); el aviso de Android solo hace volver a mirar.
    val net = rememberOnline()
    val online = remember(net) { library.isOnline() }
    val looks by produceState<Map<Long, Library.TrackLook>>(emptyMap(), trackIds, rule, pins, offline.size, online) {
        value = library.looksOf(trackIds) { tid -> rule.copy(pin = pins[tid]) }
    }
    val sources = rememberSources(library)
    var ruleDialog by remember { mutableStateOf(false) }
    var playModes by remember { mutableStateOf(false) }
    val play: (Int, Boolean, CopyMode) -> Unit = { start, shuffle, mode -> actions.playWith(ids0(trackIds), start, shuffle, rule, pins, mode) }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf<PlaylistItemRow?>(null) }
    val p = playlist
    val missing = list.count { it.trackId == null }
    val totalMs = list.sumOf { it.durationMs }
    val ids = trackIds.distinct()
    // Playlists de tu cuenta de Tidal (D-132): se actualizan solas desde Tidal y no se editan aquí.
    val readOnly = p != null && PlaylistOrigin.readOnly(p.origin)
    val uiScope = rememberCoroutineScope()
    // D-148: descargar la playlist en su calidad (si no tiene, la de Ajustes). Tidal solo con sesión.
    val tidalState by library.tidal.state.collectAsState()
    val downloadable = remember(looks, tidalState.connected) {
        looks.filterValues { l -> l.copies.none { it.kind == SourceKind.LOCAL } &&
            l.copies.any { it.cloud && (it.kind != SourceKind.TIDAL || tidalState.connected) || it.downloaded } }.keys.toList()
    }
    val downloadedCount = downloadable.count { t -> looks[t]?.copies?.any { it.downloaded } == true }
    val ownQuality = p?.downloadQuality?.takeIf { it.isNotBlank() }?.let(app.nimbeat.library.DownloadQuality::of)
    var downloadAsk by remember { mutableStateOf(false) }
    val duplicate = { uiScope.launch { actions.open(Page.PlaylistEdit(pl.duplicate(id))) }; Unit }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Nb.surface, Nb.bg))).padding(start = 16.dp, end = 16.dp, top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconTap(LineIcons.Back, "Volver", onBack)
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconTap(LineIcons.More, "Más opciones de la playlist", { menu = true })
                        DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                            DropdownMenuItem({ Text("Agregar a la cola", color = Nb.text) }, { menu = false; actions.addToQueue(ids) }, enabled = ids.isNotEmpty())
                            DropdownMenuItem({ Text("Agregar a otra playlist…", color = Nb.text) }, { menu = false; actions.addToPlaylist(ids) }, enabled = ids.isNotEmpty())
                            if (readOnly) DropdownMenuItem({ Text("Duplicar para editar", color = Nb.text) }, { menu = false; duplicate() })
                            else DropdownMenuItem({ Text("Editar", color = Nb.text) }, { menu = false; actions.open(Page.PlaylistEdit(id)) })
                            if (p != null && PlaylistOrigin.isLink(p.origin))
                                DropdownMenuItem({ Text("Actualizar desde el enlace", color = Nb.text) }, { menu = false; actions.open(Page.PlaylistUpdate(id)) })
                            if (!readOnly) DropdownMenuItem({ Text("Borrar playlist", color = Nb.danger) }, { menu = false; confirmDelete = true })
                        }
                    }
                }
                PlaylistCover(p?.imagePath, arts, Modifier.widthIn(max = 220.dp).fillMaxWidth(.56f).aspectRatio(1f).shadow(18.dp, RoundedCornerShape(16.dp)),
                    corner = 16.dp, px = 400)
                Spacer(Modifier.height(14.dp))
                Text(p?.name.orEmpty(), fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (!p?.description.isNullOrBlank()) Text(p?.description.orEmpty(), fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                Text(plural(list.size, "canción", "canciones") + (if (totalMs > 0) " · " + longTime(totalMs) else ""),
                    fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 4.dp))
                if (p != null && p.origin != PlaylistOrigin.NIMBEAT) {
                    val link = PlaylistOrigin.isLink(p.origin)
                    Row(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(Nb.surface2)
                        .clickable(enabled = link, onClickLabel = "Actualizar desde el enlace") { actions.open(Page.PlaylistUpdate(id)) }
                        .padding(start = 10.dp, end = if (link) 6.dp else 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(originColor(p.origin)))
                        Text("Desde ${originName(p.origin)}" + (if (readOnly) " · se actualiza sola" else "") +
                            (relativeDay(if (link || readOnly) p.refreshedAt else p.createdAt).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                            fontSize = 12.sp, color = Nb.soft)
                        if (link) Icon(LineIcons.Refresh, null, tint = Nb.accent, modifier = Modifier.size(16.dp))
                    }
                }
                Row(Modifier.padding(top = 16.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        // Mantener presionado (D-147): máxima calidad, ahorrar datos o solo lo del teléfono, para esta cola.
                        PillButton("Reproducir", TransportIcons.Play, { play(0, false, CopyMode.SETTINGS) }, enabled = ids.isNotEmpty(), onLongClick = { playModes = true })
                        PlayModesMenu(playModes, { playModes = false }) { m -> play(0, false, m) }
                    }
                    PillButton("Aleatorio", LineIcons.Shuffle, { play(0, true, CopyMode.SETTINGS) }, filled = false, enabled = ids.isNotEmpty())
                    val editLabel = if (readOnly) "Duplicar para editar" else "Editar la playlist"
                    Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, Nb.line.copy(alpha = .3f), CircleShape).background(Nb.surface)
                        .clickable(onClickLabel = editLabel) { if (readOnly) duplicate() else actions.open(Page.PlaylistEdit(id)) }
                        .semantics { contentDescription = editLabel }, contentAlignment = Alignment.Center) {
                        Icon(LineIcons.Edit, null, tint = Nb.text, modifier = Modifier.size(18.dp))
                    }
                }
                if (readOnly) Text(if (p?.origin == PlaylistOrigin.SERVER_SYNC) "Es de tu servidor y se actualiza sola. Para cambiarla, usa Duplicar para editar o edítala en el servidor."
                    else "Es de tu cuenta de Tidal y se actualiza sola. Para cambiarla, usa Duplicar para editar o edítala en Tidal.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(bottom = 6.dp))
                val kinds = remember(looks) { looks.values.mapNotNull { l -> l.copies.firstOrNull { it.plays }?.kind }.groupingBy { it }.eachCount() }
                if (kinds.size > 1) Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ALL_KINDS.forEach { k ->
                        kinds[k]?.let { n ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                SourceMark(k); Text(thousands(n), fontFamily = Mono, fontSize = 11.sp, color = Nb.soft)
                            }
                        }
                    }
                }
            }
        }
        if (list.isNotEmpty()) item(key = "coverage") {
            CoverageCard(list, looks, missing, onlyMissing, { onlyMissing = !onlyMissing }, ruleLabel(rule.mode, rule.order, sources, playlist = true),
                rule.mode != CopyMode.SETTINGS, online, p?.remoteTotal, p?.origin.orEmpty(), onChangeRule = { ruleDialog = true },
                download = if (downloadable.isEmpty()) null else DownloadLine(downloadedCount, downloadable.size,
                    (ownQuality ?: library.downloadQuality).label, ownQuality != null, onDownload = { downloadAsk = true },
                    onRemove = { uiScope.launch { library.downloads.remove(withContext(Dispatchers.IO) { library.dao.tracks(downloadable) }) } }))
        }
        if (list.isEmpty() && !readOnly) item {
            NbCard(Modifier.padding(16.dp), spacing = 8.dp) {
                Text("Playlist vacía", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Text("Agrega canciones de tu biblioteca. También puedes usar \"Agregar a playlist\" desde el menú ⋮ de cualquier canción o álbum.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                PillButton("Agregar canciones", LineIcons.Plus, { actions.open(Page.PlaylistAdd(id)) })
            }
        }
        val shown = if (onlyMissing) list.withIndex().filter { it.value.trackId == null } else list.withIndex().toList()
        items(shown, key = { it.value.id }) { (_, item) ->
            PlaylistSongRow(item, item.trackId?.let(looks::get),
                onPlay = { item.trackId?.let { t -> play(ids.indexOf(t).coerceAtLeast(0), false, CopyMode.SETTINGS) } ?: run { if (!readOnly) linking = item } },
                onLink = { linking = item }, onRemove = { pl.remove(item.id) }, actions = actions, readOnly = readOnly,
                onPin = { instanceId -> library.pinPlaylistItem(item.id, instanceId) })
        }
    }
    if (downloadAsk) DownloadDialogHost(library, "Descargar la playlist", downloadable, ownQuality ?: library.downloadQuality,
        onClose = { downloadAsk = false }, remember = { q -> library.setPlaylistDownloadQuality(id, q) })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false }, containerColor = Nb.surface,
        title = { Text("¿Borrar \"${p?.name.orEmpty()}\"?", color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Se borra la playlist de Nimbeat. Tus archivos no se tocan.", color = Nb.soft) },
        confirmButton = { TextAction("Borrar", { confirmDelete = false; pl.delete(id); onBack() }, color = Nb.danger) },
        dismissButton = { TextAction("Cancelar", { confirmDelete = false }, color = Nb.muted) },
    )
    linking?.let { LinkDialog(library, it) { linking = null } }
    if (ruleDialog) CopyModeDialog("Qué copia suena en esta playlist", PLAYLIST_MODES, rule.mode, rule.order, sources, playlist = true,
        onApply = { m, o, _ -> ruleDialog = false; library.setPlaylistPolicy(id, CopyPolicy(m, if (m == CopyMode.ORDER) o.take(1) else emptyList())) },
        onDismiss = { ruleDialog = false })
}

private fun ids0(trackIds: List<Long>) = trackIds.distinct()

/** "48 de 50 en tu biblioteca", la barra de calidades y qué copia suena. */
@Composable
private fun CoverageCard(
    list: List<PlaylistItemRow>, looks: Map<Long, Library.TrackLook>, missing: Int, onlyMissing: Boolean, onToggleMissing: () -> Unit,
    rule: String, custom: Boolean, online: Boolean, remoteTotal: Int?, origin: String, onChangeRule: () -> Unit,
    download: DownloadLine? = null,
) {
    val tiers = list.mapNotNull { it.trackId }.mapNotNull { looks[it]?.copies?.firstOrNull { c -> c.plays }?.quality()?.tier }
    val counts = listOf(
        Triple("Hi-Res", CoverHiRes, tiers.count { it == Quality.Tier.HIRES }),
        Triple("DSD", CoverDsd, tiers.count { it == Quality.Tier.DSD }),
        Triple("CD", CoverCd, tiers.count { it == Quality.Tier.CD }),
        Triple("Con pérdida", CoverLossy, tiers.count { it == Quality.Tier.LOSSY }),
    )
    val unknown = (list.size - missing - tiers.size).coerceAtLeast(0)
    NbCard(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp), spacing = 10.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${thousands(list.size - missing)} de ${thousands(list.size)} en tu biblioteca", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = Nb.text, modifier = Modifier.weight(1f))
            if (missing > 0) Text(if (onlyMissing) "Ver todas" else "Ver ${if (missing == 1) "la que falta" else "las $missing que faltan"}",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Amber,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggleMissing).padding(horizontal = 4.dp, vertical = 2.dp))
        }
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Nb.surface2)) {
            counts.filter { it.third > 0 }.forEach { (_, c, n) -> Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(c)) }
            if (unknown > 0) Box(Modifier.weight(unknown.toFloat()).fillMaxHeight().background(Nb.muted.copy(alpha = .4f)))
            if (missing > 0) Canvas(Modifier.weight(missing.toFloat()).fillMaxHeight()) {
                drawRect(Amber.copy(alpha = .18f))
                var x = -size.height
                while (x < size.width) { drawLine(Amber.copy(alpha = .7f), Offset(x, size.height), Offset(x + size.height, 0f), 1.5f); x += 5f }
            }
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            counts.filter { it.third > 0 }.forEach { (label, c, n) -> Legend(label, c, n) }
            if (missing > 0) Legend("Faltan", Amber, missing)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Nb.line))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(TransportIcons.Play, null, tint = Nb.accent, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(6.dp))
            val kinds = list.mapNotNull { it.trackId }.mapNotNull { looks[it]?.copies?.firstOrNull { c -> c.plays }?.kind }
            val onlyTidal = kinds.isNotEmpty() && kinds.all { it == SourceKind.TIDAL }
            Text(if (onlyTidal && !custom) "Todas suenan desde Tidal, por streaming" else "Suena: $rule",
                fontSize = 12.sp, color = if (custom) Nb.text else Nb.soft, fontWeight = if (custom) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
            Text("Cambiar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Cambiar qué copia suena en esta playlist", onClick = onChangeRule).padding(4.dp))
        }
        download?.let { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LineIcons.Download, null, tint = if (d.done > 0) Nb.accent else Nb.soft, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (d.done == 0) "Sin descargar" else "Descargadas ${thousands(d.done)} de ${thousands(d.total)}", fontSize = 12.sp,
                        lineHeight = 16.sp, color = Nb.soft)
                    Text(d.quality + if (d.own) "" else " · por defecto", fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1,
                        color = if (d.own) Nb.text else Nb.muted, fontWeight = if (d.own) FontWeight.Bold else FontWeight.Normal)
                }
                if (d.done > 0) Text("Quitar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.muted,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Quitar las descargas de esta playlist", onClick = d.onRemove).padding(4.dp))
                Text("Descargar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.accent,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Descargar la playlist", onClick = d.onDownload).padding(4.dp))
            }
        }
        // D-147: sin conexión solo suenan las copias del teléfono (y las descargadas); el resto se ve atenuado y se salta.
        if (!online) {
            val found = list.mapNotNull { it.trackId }
            val ready = found.count { t -> looks[t]?.copies?.any { it.plays } == true }
            Text("Sin conexión: ${thousands(ready)} de ${thousands(found.size)} suenan desde el teléfono",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Amber)
        }
        if (remoteTotal != null && remoteTotal > list.count { true } && PlaylistOrigin.isLink(origin))
            OptionNote("${originName(origin)} dice que tiene ${thousands(remoteTotal)} canciones, pero su página mostró menos.")
    }
}

/** La línea de descargas de la tarjeta de la playlist (D-148): cuántas hay, en qué calidad y los botones. */
internal class DownloadLine(val done: Int, val total: Int, val quality: String, val own: Boolean, val onDownload: () -> Unit, val onRemove: () -> Unit)

@Composable
private fun Legend(label: String, color: Color, n: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text("$label ", fontSize = 11.sp, color = Nb.soft)
        Text(thousands(n), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted)
    }
}

/** Imagen de la fila: portada del álbum, si no la foto del artista (en círculo), si no la nota; borde punteado si falta. */
@Composable
private fun RowThumb(look: Library.TrackLook?, missing: Boolean, size: Dp = 48.dp) {
    when {
        missing -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            Canvas(Modifier.matchParentSize()) {
                drawRoundRect(Nb.muted.copy(alpha = .6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                    style = Stroke(1.5f, pathEffect = dash))
            }
            Icon(LineIcons.Note, null, tint = Nb.muted, modifier = Modifier.size(size * .42f))
        }
        look?.art != null && look.artistPhoto -> ArtImage(look.art, Modifier.size(size).clip(CircleShape), corner = size / 2, px = 120)
        look?.art != null -> ArtImage(look.art, Modifier.size(size), corner = 8.dp, px = 120)
        else -> NoteArt(Modifier.size(size).clip(RoundedCornerShape(8.dp)), iconSize = size * .45f)
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PlaylistSongRow(
    item: PlaylistItemRow, look: Library.TrackLook?, onPlay: () -> Unit, onLink: () -> Unit, onRemove: () -> Unit, actions: SongActions,
    readOnly: Boolean = false, onPin: (Long?) -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    val found = item.trackId != null
    val playing = look?.copies?.firstOrNull { it.plays }
    val blocked = found && look != null && playing == null   // sin copia que pueda sonar ahora (D-147)
    val dl by produceState<app.nimbeat.library.TrackDownload?>(null, menu, item.trackId) {
        item.trackId?.takeIf { menu }?.let { value = actions.downloadState(it) }
    }
    // Mantener presionada: los metadatos de la canción (D-144).
    Row(Modifier.fillMaxWidth().alpha(if (blocked) .45f else 1f).combinedClickable(onClick = onPlay, onLongClickLabel = "Ver información",
        onLongClick = { item.trackId?.let(actions.info) }).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowThumb(look, !found)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (found) Nb.text else Nb.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                playing?.quality()?.takeIf { it.tier != Quality.Tier.LOSSY }?.let { Spacer(Modifier.width(6.dp)); QualityTag(it, 16.dp) }
            }
            Text(listOf(item.artist, item.album).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp, color = Nb.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (found) {
                val copies = look?.copies.orEmpty()
                if (copies.isNotEmpty()) FlowRow(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) { copies.forEach { CopyPill(it, if (readOnly || copies.size < 2) null else onPin) } }
                if (blocked) Text("Sin copia en el teléfono: se salta sin conexión", fontSize = 11.sp, color = Nb.muted)
                if (item.matchedBy == Match.FUZZY) Text("Encontrada por parecido: revisa que sea la correcta.", fontSize = 11.sp, color = Nb.muted)
            } else {
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No está en tu biblioteca", fontSize = 12.sp, color = Amber)
                    Text("Buscar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.accent,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Buscar ${item.title} en tu biblioteca", onClick = onLink)
                            .padding(horizontal = 4.dp, vertical = 2.dp))
                }
            }
        }
        Box {
            IconTap(LineIcons.More, "Más opciones de ${item.title}", { menu = true }, tint = Nb.muted)
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                val t = item.trackId
                if (t != null) {
                    DropdownMenuItem({ Text("Reproducir a continuación", color = Nb.text) }, { menu = false; actions.playNext(listOf(t)) })
                    DropdownMenuItem({ Text("Agregar a la cola", color = Nb.text) }, { menu = false; actions.addToQueue(listOf(t)) })
                    DropdownMenuItem({ Text("Agregar a otra playlist…", color = Nb.text) }, { menu = false; actions.addToPlaylist(listOf(t)) })
                    if (dl?.canDownload == true) DropdownMenuItem({ Text("Descargar", color = Nb.text) }, { menu = false; actions.download(listOf(t), true) })
                    if (dl?.offline == true) DropdownMenuItem({ Text("Quitar descarga", color = Nb.text) }, { menu = false; actions.download(listOf(t), false) })
                    DropdownMenuItem({ Text("Información", color = Nb.text) }, { menu = false; actions.info(t) })
                }
                if (!readOnly) {
                    DropdownMenuItem({ Text(if (found) "Cambiar la canción vinculada…" else "Buscar en tu biblioteca…", color = Nb.text) }, { menu = false; onLink() })
                    DropdownMenuItem({ Text("Quitar de la playlist", color = Nb.danger) }, { menu = false; onRemove() })
                }
            }
        }
    }
}

/** Una copia: fuente (punto de color) y calidad; la que suena va marcada con ▶ y el acento; ↓ si está descargada. */
@Composable
private fun CopyPill(c: Library.TrackCopy, onPin: ((Long?) -> Unit)? = null) {
    val q = c.quality()
    val detail = listOfNotNull(c.format.takeIf { it.isNotEmpty() }, q?.detail?.takeIf { it.isNotEmpty() }).joinToString(" ")
    val shape = RoundedCornerShape(11.dp)
    var menu by remember { mutableStateOf(false) }
    Box {
    Row(
        Modifier.height(22.dp).alpha(if (c.blocked) .5f else 1f).clip(shape)
            .then(if (c.plays) Modifier.background(Nb.accent.copy(alpha = .16f)).border(1.dp, Nb.accent.copy(alpha = .8f), shape)
                else Modifier.background(Nb.surface2))
            .then(if (onPin != null) Modifier.clickable(onClickLabel = "Opciones de la copia de ${c.source}") { menu = true } else Modifier)
            .padding(horizontal = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${c.source}, $detail" + (if (c.plays) ", es la que suena" else "") +
                (if (c.pinned) ", fijada en esta playlist" else "") + (if (c.downloaded) ", descargada" + c.offlineNote.takeIf { it.isNotEmpty() }?.let { " en $it" }.orEmpty() else "") },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (c.pinned) Icon(LineIcons.Lock, null, tint = if (c.plays) Nb.accent else Nb.soft, modifier = Modifier.size(10.dp))
        else if (c.plays) Text("▶", fontSize = 8.sp, color = Nb.accent)
        Box(Modifier.size(6.dp).clip(CircleShape).background(kindColor(c.kind)))
        Text(c.source + (if (detail.isNotEmpty()) " · $detail" else "") + (if (c.downloaded) " ↓" else ""), fontFamily = Mono, fontSize = 10.sp,
            color = if (c.plays) Nb.text else Nb.soft, maxLines = 1)
    }
    // D-147: fijar esta copia para la canción en esta playlist (o volver a la regla).
    if (onPin != null) DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
        if (c.pinned) DropdownMenuItem({ Text("Volver a la regla de la playlist", color = Nb.text) }, { menu = false; onPin(null) })
        else DropdownMenuItem({ Text("Usar esta en esta playlist", color = Nb.text) }, { menu = false; onPin(c.instanceId) })
    }
    }
}

// ---------------------------------------------------------------- editar

@Composable
internal fun PlaylistEditPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val arts by remember(id) { library.dao.playlistArts().map { l -> l.filter { it.playlistId == id }.map { it.artPath }.take(4) } }.collectAsState(emptyList())
    val trackIds = items.orEmpty().mapNotNull { it.trackId }
    val looks by produceState<Map<Long, Library.TrackLook>>(emptyMap(), trackIds) { value = library.looksOf(trackIds) }
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var description by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val p = playlist
    LaunchedEffect(p?.id) { if (p != null) { if (name == null) name = p.name; if (description == null) description = p.description } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { pl.setImage(id, it) } }

    val local = remember { mutableStateListOf<PlaylistItemRow>() }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(items) { if (dragging == null) items?.let { local.clear(); local.addAll(it) } }
    val rowPx = with(LocalDensity.current) { 64.dp.toPx() }
    var undo by remember { mutableStateOf<PlaylistItemEntity?>(null) }
    LaunchedEffect(undo) { if (undo != null) { delay(6000); undo = null } }

    val save = {
        if (p != null && (name != p.name || description != p.description)) pl.describe(id, name ?: p.name, description ?: p.description)
        onBack()
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTap(LineIcons.Back, "Volver", save)
                    Text("Editar playlist", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.weight(1f))
                    Text("Listo", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.accent,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = save).padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            item {
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCover(p?.imagePath, arts, Modifier.size(96.dp), corner = 12.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { picker.launch(arrayOf("image/*")) }.padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(LineIcons.Image, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                            Text("Cambiar imagen", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.accent)
                        }
                        if (p?.imagePath != null) TextAction("Usar las portadas", { pl.setImage(id, null) }, color = Nb.muted)
                        else Text("Sin imagen propia: mosaico de portadas.", fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            item {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FieldLabel("Nombre")
                    NbTextField(name.orEmpty(), { name = it.take(120) }, "Nombre")
                    FieldLabel("Descripción")
                    NbTextField(description.orEmpty(), { description = it.take(300) }, "Para qué es, cuándo la escuchas…", singleLine = false)
                }
            }
            item {
                Box(Modifier.padding(top = 18.dp, bottom = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Agregar canciones") { actions.open(Page.PlaylistAdd(id)) }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        drawRoundRect(Nb.accent.copy(alpha = .7f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                            style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LineIcons.Plus, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                        Text("Agregar canciones", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.accent)
                    }
                }
            }
            item { SectionLabel("${plural(local.size, "canción", "canciones")} · arrastra ≡ para ordenar", Modifier.padding(top = 0.dp)) }
            items(local, key = { it.id }) { item ->
                val dragged = dragging == item.id
                Row(
                    Modifier.fillMaxWidth().height(64.dp).zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) offset else 0f; shadowElevation = if (dragged) 12f else 0f }
                        .clip(RoundedCornerShape(12.dp)).background(if (dragged) Nb.surface2 else Nb.bg),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Quitar ${item.title}") {
                        scope.launch { pl.removeForUndo(item.id)?.let { undo = it } }
                    }, contentAlignment = Alignment.Center) {
                        Icon(LineIcons.Minus, null, tint = Nb.danger, modifier = Modifier.size(22.dp))
                    }
                    RowThumb(item.trackId?.let(looks::get), item.trackId == null, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (item.trackId != null) Nb.text else Nb.muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.artist, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.size(44.dp).semantics { contentDescription = "Mover ${item.title}" }
                        .pointerInput(item.id) {
                            detectDragGestures(
                                onDragStart = { dragging = item.id; offset = 0f },
                                onDragEnd = { pl.reorder(id, local.map { it.id }); dragging = null; offset = 0f },
                                onDragCancel = { pl.reorder(id, local.map { it.id }); dragging = null; offset = 0f },
                            ) { change, d ->
                                change.consume()
                                offset += d.y
                                val i = local.indexOfFirst { it.id == item.id }
                                if (offset > rowPx / 2 && i in 0 until local.lastIndex) { local.add(i + 1, local.removeAt(i)); offset -= rowPx }
                                else if (offset < -rowPx / 2 && i > 0) { local.add(i - 1, local.removeAt(i)); offset += rowPx }
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(LineIcons.Handle, null, tint = Nb.muted, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        undo?.let { u ->
            Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp)).background(Nb.surface2).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Quitaste \"${u.title}\"", fontSize = 14.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextAction("Deshacer", { pl.restore(u); undo = null })
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) = Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Nb.muted)

// ---------------------------------------------------------------- agregar canciones

private data class Pick(val id: Long, val title: String, val sub: String, val art: String?)

@Composable
internal fun PlaylistAddPage(library: Library, id: Long, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(emptyList())
    val inList = remember(items) { items.mapNotNull { it.trackId }.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val chosen = remember { mutableStateListOf<Long>() }
    val albumPicks = remember { mutableStateMapOf<Long, List<Long>>() }
    val scope = rememberCoroutineScope()
    val blank = Library.ftsQuery(query).isBlank()
    val songs by remember(query, mode) {
        when (mode) {
            0 -> if (blank) library.dao.songsIn(0).map { l -> l.map { Pick(it.id, it.title, "${it.artist} · ${it.album}", null) } }
                else library.search(query).map { l -> l.map { Pick(it.id, it.title, "${it.artist} · ${it.album}", null) } }
            2 -> library.dao.likedSongs(0).map { l -> l.filter { blank || Names.key("${it.title} ${it.artist}").contains(Names.key(query)) }
                .map { Pick(it.id, it.title, "${it.artist} · ${it.album}", null) } }
            else -> flowOf(emptyList())
        }
    }.collectAsState(emptyList())
    val albums by remember(query, mode) {
        if (mode != 1) flowOf(emptyList()) else library.dao.albumsIn(0).map { l ->
            l.filter { blank || Names.key("${it.title} ${it.artist}").contains(Names.key(query)) }.map { Pick(it.id, it.title, it.artist, it.artPath) }
        }
    }.collectAsState(emptyList())
    val total = (chosen + albumPicks.values.flatten()).distinct().filter { it !in inList }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp)) {
            item { SubpageHeader("Agregar canciones", onBack, subtitle = playlist?.name?.let { "a \"$it\"" }) }
            item {
                Column(Modifier.padding(top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NbTextField(query, { query = it }, "Buscar en tu biblioteca", leading = LineIcons.Search)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Canciones", "Álbumes", "Me gusta").forEachIndexed { i, label -> FilterChip(label, mode == i) { mode = i } }
                    }
                }
            }
            if (mode == 1) {
                if (albums.isEmpty()) item { EmptyHint("Sin álbumes que coincidan.") }
                items(albums.take(300), key = { "a" + it.id }) { a ->
                    val on = a.id in albumPicks
                    PickRow(a.title, a.sub, on, false, art = a.art) {
                        if (on) albumPicks.remove(a.id) else scope.launch {
                            albumPicks[a.id] = withContext(Dispatchers.IO) { library.dao.albumSongs(a.id).first().map { it.id } }
                        }
                    }
                }
            } else {
                if (songs.isEmpty()) item { EmptyHint(if (mode == 2) "Todavía no hay canciones en Me gusta." else "Sin resultados. Prueba con menos palabras.") }
                items(songs.take(500), key = { "s" + it.id }) { s ->
                    val already = s.id in inList
                    PickRow(s.title, s.sub, s.id in chosen, already) { if (s.id in chosen) chosen.remove(s.id) else chosen.add(s.id) }
                }
            }
        }
        PillButton(if (total.isEmpty()) "Elige canciones" else "Agregar ${plural(total.size, "canción", "canciones")}", LineIcons.Plus, {
            pl.add(id, total); onBack()
        }, enabled = total.isNotEmpty(), modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth().height(48.dp))
    }
}

@Composable
private fun EmptyHint(text: String) = Text(text, fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(vertical = 12.dp))

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.onAccent else Nb.soft,
        modifier = Modifier.clip(shape).background(if (on) Nb.accent else Nb.surface).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp))
}

@Composable
private fun PickRow(title: String, sub: String, on: Boolean, already: Boolean, art: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !already, onClick = onClick).padding(vertical = 8.dp)
        .graphicsLayer { alpha = if (already) .45f else 1f },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (art != null) ArtImage(art, Modifier.size(44.dp), corner = 8.dp, px = 120)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (already) "Ya está en la playlist" else sub, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(24.dp).clip(CircleShape).then(if (on || already) Modifier.background(Nb.accent) else Modifier.border(1.5.dp, Nb.muted, CircleShape)),
            contentAlignment = Alignment.Center) {
            if (on || already) Icon(LineIcons.Check, null, tint = Nb.onAccent, modifier = Modifier.size(15.dp))
        }
    }
}

// ---------------------------------------------------------------- Me gusta

@Composable
internal fun LikedPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val songs by remember { library.dao.likedSongs(0) }.collectAsState(emptyList())
    val ids = songs.map { it.id }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) { IconTap(LineIcons.Back, "Volver", onBack) }
                Box(Modifier.size(150.dp).shadow(18.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Nb.accent, Nb.accent.copy(alpha = .45f)))), contentAlignment = Alignment.Center) {
                    Icon(HeartFilled, null, tint = Nb.onAccent, modifier = Modifier.size(56.dp))
                }
                Text("Me gusta", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.padding(top = 14.dp))
                Text(plural(songs.size, "canción", "canciones") + " · la última primero", fontSize = 13.sp, color = Nb.muted)
                Row(Modifier.padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Reproducir", TransportIcons.Play, { actions.play(ids, 0, false) }, enabled = ids.isNotEmpty())
                    PillButton("Aleatorio", LineIcons.Shuffle, { actions.play(ids, 0, true) }, filled = false, enabled = ids.isNotEmpty())
                }
            }
        }
        if (songs.isEmpty()) item {
            Text("Toca el corazón en Reproduciendo para guardar una canción aquí.", fontSize = 13.sp, color = Nb.soft, modifier = Modifier.padding(vertical = 10.dp))
        }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, s -> SongLine(s, showAlbum = true, actions = actions) { actions.play(ids, i, false) } }
    }
}

// ---------------------------------------------------------------- diálogos

/** Pide un nombre (crear una playlist). */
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
internal fun NbTextField(
    value: String, onChange: (String) -> Unit, label: String, mono: Boolean = false, singleLine: Boolean = true,
    leading: androidx.compose.ui.graphics.vector.ImageVector? = null, password: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().background(Nb.surface2, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        leading?.let { Icon(it, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(label, fontSize = 14.sp, color = Nb.muted)
            BasicTextField(value, onChange, singleLine = singleLine, minLines = if (singleLine) 1 else 2,
                textStyle = TextStyle(fontFamily = if (mono) Mono else Manrope, fontSize = if (mono) 13.sp else 15.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent),
                visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = if (password) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false)
                    else if (mono) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, autoCorrectEnabled = false)
                    else androidx.compose.foundation.text.KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
        }
    }
}

/** Elegir a qué playlist agregar canciones, o crear una nueva con ellas. */
@Composable
internal fun AddToPlaylistDialog(library: Library, ids: List<Long>, onDismiss: () -> Unit) {
    // Las playlists de tu cuenta de Tidal no se editan aquí (D-132).
    val rows by remember { library.playlists.all().map { l -> l.filterNot { PlaylistOrigin.readOnly(it.origin) } } }.collectAsState(emptyList())
    val arts by remember { library.dao.playlistArts().map(::groupArts) }.collectAsState(emptyMap())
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
                    Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Nb.accent.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                            Icon(LineIcons.Plus, null, tint = Nb.accent, modifier = Modifier.size(20.dp))
                        }
                        Text("Nueva playlist", color = Nb.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                items(rows, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { library.playlists.add(p.id, ids); onDismiss() }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlaylistCover(p.imagePath, arts[p.id].orEmpty(), Modifier.size(44.dp), corner = 10.dp, px = 120)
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
                Text("Buscar en tu biblioteca", color = Nb.text, fontWeight = FontWeight.ExtraBold)
                Text("${item.title} · ${item.artist}", color = Nb.soft, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NbTextField(query, { query = it }, "Buscar en tu biblioteca", leading = LineIcons.Search)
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

// ---------------------------------------------------------------- importar por enlace

@Composable
internal fun ImportPage(library: Library, initial: String, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val state by pl.state.collectAsState()
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var text by rememberSaveable { mutableStateOf(initial) }
    val detected = remember(text) { pl.detect(text) }
    val short = remember(text) { PlaylistLinks.isShortLink(text) }
    // Llegó compartido desde otra app: se importa enseguida.
    LaunchedEffect(initial) { if (initial.isNotBlank() && (pl.detect(initial) != null || PlaylistLinks.isShortLink(initial)) && !state.running) pl.importLink(initial) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let(pl::importFile) }
    var dropboxFiles by remember { mutableStateOf<List<Pair<Long, DropboxEntry>>?>(null) }
    var dropboxBusy by remember { mutableStateOf(false) }
    var dropboxError by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SubpageHeader("Importar playlist", onBack, subtitle = "Pega el enlace de una playlist pública. Se busca cada canción en tu biblioteca.") }
        item {
            NbCard(spacing = 10.dp, padding = 14.dp) {
                NbTextField(text, { text = it.trim() }, "https://open.spotify.com/playlist/…", mono = true, leading = LineIcons.Link)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        detected != null -> {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(originColor(detected.origin)))
                            Spacer(Modifier.width(7.dp))
                            Text("${originName(detected.origin)} · playlist", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                        }
                        short -> Text("Enlace corto de Spotify", fontSize = 13.sp, color = Nb.text, modifier = Modifier.weight(1f))
                        text.isNotBlank() -> Text("No es un enlace de playlist de Spotify, Apple Music o Tidal", fontSize = 12.sp, lineHeight = 16.sp,
                            color = Nb.warn, modifier = Modifier.weight(1f))
                        else -> Text("Copia el enlace con Compartir › Copiar enlace", fontSize = 12.sp, color = Nb.muted, modifier = Modifier.weight(1f))
                    }
                    if (text.isBlank()) TextAction("Pegar", { clipboard.getText()?.text?.let { t -> text = PlaylistLinks.firstUrl(t) ?: t.trim() } })
                    else TextAction("Borrar", { text = "" }, color = Nb.muted)
                }
                PillButton(if (state.running) "Importando…" else "Importar", null, { pl.importLink(text) },
                    enabled = (detected != null || short) && !state.running, modifier = Modifier.fillMaxWidth())
            }
        }
        item { ImportStatus(state, actions, pl::clearState) }
        item { SectionLabel("También desde la app del servicio", Modifier.padding(top = 0.dp)) }
        item {
            NbCard(spacing = 6.dp, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(LineIcons.Share, null, tint = Nb.accent, modifier = Modifier.size(20.dp))
                    Text("Compartir › Nimbeat", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                }
                Text("En Spotify, Apple Music o Tidal abre la playlist, toca Compartir y elige Nimbeat: se importa sola.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
            }
        }
        item { SectionLabel("Funciona con", Modifier.padding(top = 0.dp)) }
        item {
            NbCard(spacing = 10.dp, padding = 14.dp) {
                ServiceLine(PlaylistOrigin.SPOTIFY, "La playlist completa")
                ServiceLine(PlaylistOrigin.APPLE, "La playlist completa")
                ServiceLine(PlaylistOrigin.TIDAL, "Las canciones que muestra su reproductor público")
                OptionNote("Solo playlists públicas. No necesitas cuenta: Nimbeat lee la página pública del enlace y nunca reproduce desde el servicio.")
            }
        }
        item { SectionLabel("Archivo de playlist", Modifier.padding(top = 0.dp)) }
        item {
            OptionCard("M3U o PLS", "De otro reproductor o de tu PC, guardado en el teléfono.") {
                Actions { TextAction("Elegir archivo", { picker.launch(arrayOf("*/*")) }, enabled = !state.running) }
            }
        }
        if (sources.any { it.kind == SourceKind.DROPBOX }) item {
            OptionCard("M3U o PLS en tu Dropbox", "Busca archivos de playlist dentro de tus carpetas de música.") {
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
    }
}

@Composable
private fun ServiceLine(origin: String, help: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(originColor(origin)))
        Column {
            Text(originName(origin), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text(help, fontSize = 12.sp, color = Nb.muted)
        }
    }
}

// ---------------------------------------------------------------- actualizar desde el enlace

private enum class RemoveChoice(val label: String) { ALL("Todas"), PICK("Elegir"), NONE("Ninguna") }

@Composable
internal fun PlaylistUpdatePage(library: Library, id: Long, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Playlists.UpdatePreview>?>(null, id, attempt) { value = null; value = runCatching { pl.previewUpdate(id) } }
    var choice by rememberSaveable { mutableStateOf(RemoveChoice.ALL) }
    val keep = remember { mutableStateListOf<Long>() }   // con "Elegir": las que NO se quitan
    var applying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val service = originName(playlist?.origin.orEmpty())

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SubpageHeader("Actualizar", onBack, subtitle = listOfNotNull(playlist?.name, "desde $service").joinToString(" · ")) }
            val r = result
            when {
                r == null -> item {
                    NbCard(spacing = 8.dp, padding = 14.dp) {
                        Text("Leyendo la página pública de $service…", fontSize = 14.sp, color = Nb.text)
                        ThinProgress(null)
                    }
                }
                r.isFailure -> item {
                    NbCard(spacing = 8.dp, padding = 14.dp) {
                        Text("No se pudo leer el enlace", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.danger)
                        Text(r.exceptionOrNull()?.message ?: "sin conexión", fontSize = 13.sp, color = Nb.soft)
                        Actions { TextAction("Reintentar", { attempt++ }) }
                    }
                }
                else -> {
                    val u = r.getOrThrow()
                    if (u.added.isEmpty() && u.removed.isEmpty()) item {
                        NbCard(spacing = 6.dp, padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(LineIcons.Check, null, tint = Nb.good, modifier = Modifier.size(20.dp))
                                Text("Está al día", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                            }
                            Text("No hay canciones nuevas ni quitadas en $service.", fontSize = 13.sp, color = Nb.soft)
                        }
                    }
                    if (u.added.isNotEmpty()) item {
                        ChangeCard("+${u.added.size}", Nb.good, if (u.added.size == 1) "Canción nueva" else "Canciones nuevas", "Se agregan al final de la playlist.") {
                            u.added.take(50).forEach { c -> ChangeLine(c.title, c.artist, struck = false) }
                            if (u.added.size > 50) Text("y ${u.added.size - 50} más", fontSize = 12.sp, color = Nb.muted)
                        }
                    }
                    if (u.removed.isNotEmpty()) item {
                        ChangeCard("−${u.removed.size}", Nb.danger, "Se quitaron en ${u.service}", "¿Las quitas también de tu playlist?") {
                            Segmented(RemoveChoice.entries.map { it.label }, choice.ordinal, { choice = RemoveChoice.entries[it]; keep.clear() })
                            u.removed.forEach { e ->
                                val removing = when (choice) { RemoveChoice.ALL -> true; RemoveChoice.NONE -> false; RemoveChoice.PICK -> e.id !in keep }
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = choice == RemoveChoice.PICK) { if (e.id in keep) keep.remove(e.id) else keep.add(e.id) }
                                    .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (choice == RemoveChoice.PICK) Box(Modifier.size(20.dp).clip(RoundedCornerShape(6.dp))
                                        .then(if (removing) Modifier.background(Nb.danger) else Modifier.border(1.5.dp, Nb.muted, RoundedCornerShape(6.dp))),
                                        contentAlignment = Alignment.Center) { if (removing) Icon(LineIcons.Check, null, tint = Nb.bg, modifier = Modifier.size(13.dp)) }
                                    Box(Modifier.weight(1f)) { ChangeLine(e.title, e.artist, struck = removing) }
                                }
                            }
                        }
                    }
                    if (u.partial) item { OptionNote("La página de ${u.service} mostró solo una parte de la playlist: no se puede saber qué canciones se quitaron.") }
                    item { OptionNote("Lo que agregaste o vinculaste a mano se mantiene.") }
                }
            }
        }
        result?.getOrNull()?.let { u ->
            val removeIds = when (choice) {
                RemoveChoice.ALL -> u.removed.map { it.id }.toSet()
                RemoveChoice.NONE -> emptySet()
                RemoveChoice.PICK -> u.removed.map { it.id }.filter { it !in keep }.toSet()
            }
            val label = if (u.added.isEmpty() && u.removed.isEmpty()) "Listo" else "Aplicar: +${u.added.size}, −${removeIds.size}"
            PillButton(label, null, {
                applying = true
                scope.launch {
                    if (u.added.isEmpty() && removeIds.isEmpty()) pl.markRefreshed(id).join() else pl.applyUpdate(u, removeIds)
                    applying = false; onBack()
                }
            }, enabled = !applying, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth().height(48.dp))
        }
    }
}

@Composable
private fun ChangeCard(badge: String, color: Color, title: String, help: String, content: @Composable () -> Unit) {
    NbCard(spacing = 10.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(badge, fontFamily = Mono, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = .14f)).padding(horizontal = 8.dp, vertical = 3.dp))
            Column {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Text(help, fontSize = 12.sp, color = Nb.muted)
            }
        }
        content()
    }
}

@Composable
private fun ChangeLine(title: String, artist: String, struck: Boolean) {
    Column {
        Text(title, fontSize = 14.sp, color = if (struck) Nb.muted else Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (struck) TextDecoration.LineThrough else null)
        Text(artist, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

