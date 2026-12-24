package app.nimbeat.ui

import app.nimbeat.R

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import app.nimbeat.library.db.PlaylistItemRow
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.PlaylistRow
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.playlists.Match
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import app.nimbeat.library.db.SongRow
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.Pill
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.TextLink
import kotlin.math.abs
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.PillTone
import app.nimbeat.ui.components.SearchField
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer

// Playlists (fase 6, D-131): mismo lenguaje visual que el resto de la app (tarjetas de superficie, acento, Mono para
// datos técnicos y los sellos de calidad de D-128).

/** Nombre del origen para mostrar (en mayúsculas en las franjas). */
internal fun originName(origin: String) = when (origin) {
    PlaylistOrigin.SPOTIFY -> "Spotify"
    PlaylistOrigin.APPLE -> "Apple Music"
    PlaylistOrigin.TIDAL -> "Tidal"
    PlaylistOrigin.TIDAL_SYNC -> str(R.string.pl_origin_tidal_sync)
    PlaylistOrigin.SERVER_SYNC -> str(R.string.pl_origin_server)
    PlaylistOrigin.M3U -> "M3U"
    PlaylistOrigin.PLS -> "PLS"
    "CSV" -> "CSV"
    else -> "Nimbeat"
}

internal fun originColor(origin: String) = when (origin) {
    PlaylistOrigin.SPOTIFY -> Color(0xFF1ED760)
    PlaylistOrigin.APPLE -> Color(0xFFFA586A)
    PlaylistOrigin.TIDAL, PlaylistOrigin.TIDAL_SYNC -> Nb.tidal
    PlaylistOrigin.SERVER_SYNC -> Nb.server
    else -> Nb.accent
}

/** str(R.string.today_lower), str(R.string.yesterday_lower), "hace 3 días"… */
internal fun relativeDay(at: Long, now: Long = System.currentTimeMillis()): String {
    if (at <= 0) return ""
    val days = ((now - at) / 86_400_000L).toInt()
    return when {
        days <= 0 -> str(R.string.today_lower)
        days == 1 -> str(R.string.yesterday_lower)
        days < 14 -> qty(R.plurals.days_ago, days)
        days < 60 -> qty(R.plurals.weeks_ago, days / 7)
        days < 730 -> qty(R.plurals.months_ago, days / 30)
        else -> qty(R.plurals.years_ago, days / 365)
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

/** La pestaña Playlists de la Biblioteca (`V.lib`): botones, «Liked songs» primero y la cuadrícula de playlists. */
internal fun LazyGridScope.playlistsTab(
    rows: List<PlaylistRow>, arts: Map<Long, List<String>>, liked: Int, likedMs: Long, state: Playlists.ImportState,
    actions: SongActions, onNew: () -> Unit, onImport: () -> Unit, onClearState: () -> Unit, likedArts: List<String> = emptyList(),
    columns: Int = 2,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            app.nimbeat.ui.components.SmallButton(str(R.string.new_playlist), onNew, icon = LineIcons.Plus, iconSize = 16.dp)
            app.nimbeat.ui.components.SmallButton(str(R.string.pl_import), onImport, icon = LineIcons.Link, filled = false, iconSize = 16.dp)
        }
    }
    if (state.running || state.result != null || state.error != null || state.existingId != null)
        item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(top = 12.dp)) { ImportStatus(state, actions.open, onClearState) } }
    item(key = "liked") {
        LikedTile(liked, likedArts, Modifier.padding(top = tileTop(0, columns))) { actions.open(Page.Liked) }
    }
    items(rows.size, key = { "p" + rows[it].id }) { i ->
        PlaylistTile(rows[i], arts[rows[i].id].orEmpty(), Modifier.padding(top = tileTop(i + 1, columns))) {
            actions.open(Page.Playlist(rows[i].id))
        }
    }
    if (rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
        GlassCard(Modifier.padding(top = 14.dp).fillMaxWidth()) {
            Text(str(R.string.pl_none_title), style = NbType.rowTitle, color = Nb.ink)
            Text(str(R.string.pl_none_body), style = NbType.secondary)
        }
    }
}

/** Con dos o tres discos el mosaico los repite, como en el prototipo; con uno solo, la portada entera. */
private fun mosaic(arts: List<String>) = if (arts.size in 2..3) List(4) { arts[it % arts.size] } else arts

@Composable
private fun LikedTile(count: Int, arts: List<String>, modifier: Modifier, onClick: () -> Unit) {
    LibraryGridTile(str(R.string.liked), onClick, modifier, onClickLabel = str(R.string.pl_open_liked), cover = { LikedCover(arts) }) {
        Text(if (count == 0) str(R.string.pl_liked_empty_short) else qty(R.plurals.songs, count, thousands(count)), style = NbType.secondary.tabular())
    }
}

@Composable
private fun PlaylistTile(p: PlaylistRow, arts: List<String>, modifier: Modifier, onClick: () -> Unit) {
    LibraryGridTile(p.name, onClick, modifier, onClickLabel = str(R.string.open_x, p.name), cover = {
        PlaylistCover(p.imagePath, mosaic(arts), Modifier.matchParentSize(), corner = 16.dp)
    }) {
        // `.alb span`: si faltan canciones se dice cuántas; si vino de fuera, de dónde.
        if (p.unmatched > 0) Text(
            str(R.string.pl_tile_partial, thousands(p.items - p.unmatched), thousands(p.items), thousands(p.unmatched)),
            style = NbType.secondary.tabular().copy(color = Nb.warn, fontWeight = FontWeight.Bold),
        ) else Text(listOfNotNull(qty(R.plurals.songs, p.items, thousands(p.items)), tileOrigin(p.origin)).joinToString(" · "),
            style = NbType.secondary.tabular())
    }
}

/** «from Tidal», «from Spotify link»; null en las hechas en Nimbeat. */
private fun tileOrigin(origin: String): String? = when (origin) {
    PlaylistOrigin.SPOTIFY, PlaylistOrigin.APPLE, PlaylistOrigin.TIDAL -> str(R.string.pl_tile_from, str(R.string.pl_tile_link, originName(origin)))
    PlaylistOrigin.TIDAL_SYNC -> str(R.string.pl_tile_from, "Tidal")
    PlaylistOrigin.SERVER_SYNC -> str(R.string.pl_tile_from, originName(origin))
    PlaylistOrigin.M3U, PlaylistOrigin.PLS, "CSV" -> str(R.string.pl_tile_from, originName(origin))
    else -> null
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
                else Modifier.combinedClickable(enabled = enabled, onLongClickLabel = str(R.string.pl_more_play_modes), onLongClick = onLongClick, onClick = onClick))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        val c = if (!enabled) Nb.muted else if (filled) Nb.onAccent else Nb.text
        icon?.let { Icon(it, null, tint = c, modifier = Modifier.size(17.dp)) }
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1)
    }
}

// ---------------------------------------------------------------- página de una playlist

/**
 * Una playlist (`V.playlist`): portada con nombre, cantidad y origen; los avisos (canciones que faltan, solo lectura, sin
 * conexión), la barra de calidades, los botones y las canciones, que se arrastran para ordenarlas. Lo demás está en el ⋮.
 */
@Composable
internal fun PlaylistPage(library: Library, id: Long, actions: SongActions, onBack: () -> Unit) {
    val pl = library.playlists
    val sheets = LocalSheets.current
    val loaded by remember(id) { pl.playlist(id).map { Read(it) } }.collectAsState(null)
    val items by remember(id) { pl.items(id) }.collectAsState(null)
    val arts by remember(id) { library.dao.playlistArts().map { l -> l.filter { it.playlistId == id }.map { it.artPath }.take(4) } }.collectAsState(emptyList())
    val offline by remember { library.dao.offlineTrackIds() }.collectAsState(emptyList())
    val p = loaded?.value
    val list = items.orEmpty()
    val trackIds = remember(list) { list.mapNotNull { it.trackId } }
    // D-147: la regla de esta playlist, las copias fijadas por canción y, sin conexión, solo lo del teléfono.
    val rule = CopyPolicy(CopyMode.of(p?.copyRule), CopyPolicy.parseOrder(p?.copyOrder.orEmpty()))
    val pins = remember(list) { list.mapNotNull { r -> r.trackId?.let { t -> r.pinInstance?.let { t to it } } }.toMap() }
    // La conexión la decide la biblioteca (la misma que elige la copia); el aviso de Android solo hace volver a mirar.
    val net = rememberOnline()
    val online = remember(net) { library.isOnline() }
    // Null mientras no se leyeron las canciones: sin eso se vería por un instante una barra de calidades en cero.
    val looks by produceState<Map<Long, Library.TrackLook>?>(null, items != null, trackIds, rule, pins, offline.size, online) {
        if (items != null) value = library.looksOf(trackIds) { tid -> rule.copy(pin = pins[tid]) }
    }
    val sources = rememberSources(library)
    var ruleDialog by remember { mutableStateOf(false) }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    var linking by remember { mutableStateOf<PlaylistItemRow?>(null) }
    val missing = list.count { it.trackId == null }
    val ids = trackIds.distinct()
    val play: (Int, Boolean, CopyMode) -> Unit = { start, shuffle, mode -> actions.playWith(ids, start, shuffle, rule, pins, mode) }
    // Playlists de tu cuenta de Tidal (D-132): se actualizan solas desde Tidal y no se editan aquí.
    val readOnly = p != null && PlaylistOrigin.readOnly(p.origin)
    val uiScope = rememberCoroutineScope()
    // D-148: descargar la playlist en su calidad (si no tiene, la de Ajustes). Tidal solo con sesión.
    val tidalState by library.tidal.state.collectAsState()
    val downloadable = remember(looks, tidalState.connected) {
        looks.orEmpty().filterValues { l -> l.copies.none { it.kind == SourceKind.LOCAL } &&
            l.copies.any { it.cloud && (it.kind != SourceKind.TIDAL || tidalState.connected) || it.downloaded } }.keys.toList()
    }
    val downloaded = downloadable.count { t -> looks?.get(t)?.copies?.any { it.downloaded } == true }
    val ownQuality = p?.downloadQuality?.takeIf { it.isNotBlank() }?.let(app.nimbeat.library.DownloadQuality::of)
    val downloadQuality = (ownQuality ?: library.downloadQuality).uiLabel + if (ownQuality != null) "" else str(R.string.pl_by_default)
    var downloadAsk by remember { mutableStateOf(false) }
    val duplicate = { uiScope.launch { actions.open(Page.PlaylistEdit(pl.duplicate(id))) }; Unit }
    val ruleText = str(R.string.pl_plays_x, ruleLabel(rule.mode, rule.order, sources, playlist = true))
    val playing = trackIds.mapNotNull { t -> looks?.get(t)?.copies?.firstOrNull { it.plays } }

    fun openModes() = sheets.show { PlayModesSheet { m -> sheets.close(); play(0, false, m) } }

    fun openMenu() = sheets.show {
        SheetTitle(p?.name.orEmpty())
        if (ids.isNotEmpty()) {
            SheetOption(str(R.string.add_to_queue), { sheets.close(); actions.addToQueue(ids) })
            SheetOption(str(R.string.pl_add_to_other), { sheets.close(); actions.addToPlaylist(ids) })
            SheetOption(str(R.string.lib_play_modes), ::openModes, trailing = LineIcons.Chevron)
            // Desde dónde suenan, si es desde más de una fuente.
            val bySource = playing.groupBy { it.sourceId }.values.sortedByDescending { it.size }
            val from = when {
                bySource.size > 1 -> bySource.joinToString(", ") { "${copySource(it.first())}\u00A0${thousands(it.size)}" }
                playing.isNotEmpty() && playing.all { it.kind == SourceKind.TIDAL } && rule.mode == CopyMode.SETTINGS -> str(R.string.pl_all_tidal)
                else -> null
            }
            SheetOption(str(R.string.pl_rule_title), { sheets.close(); ruleDialog = true },
                description = listOfNotNull(ruleText, from).joinToString(" · "), trailing = LineIcons.Chevron)
        }
        if (downloadable.isNotEmpty()) SheetOption(str(R.string.pl_download), { sheets.close(); downloadAsk = true },
            description = (if (downloaded == 0) str(R.string.pl_not_downloaded) else str(R.string.pl_downloaded_of, thousands(downloaded), thousands(downloadable.size))) +
                " · " + downloadQuality)
        if (downloaded > 0) SheetOption(str(R.string.pl_remove_downloads), {
            sheets.close()
            uiScope.launch { library.downloads.remove(withContext(Dispatchers.IO) { library.dao.tracks(downloadable) }) }
        })
        if (readOnly) SheetOption(str(R.string.pl_duplicate), { sheets.close(); duplicate() })
        else SheetOption(str(R.string.pl_edit), { sheets.close(); actions.open(Page.PlaylistEdit(id)) })
        if (p != null && PlaylistOrigin.isLink(p.origin))
            SheetOption(str(R.string.pl_update_from_link), { sheets.close(); actions.open(Page.PlaylistUpdate(id)) })
        if (!readOnly) SheetOption(str(R.string.pl_delete), {
            sheets.show {
                ConfirmSheet(str(R.string.pl_delete_x, p?.name.orEmpty()), str(R.string.pl_delete_body), str(R.string.pl_delete)) { pl.delete(id); onBack() }
            }
        }, danger = true)
    }

    fun remove(item: PlaylistItemRow) {
        uiScope.launch { pl.removeForUndo(item.id)?.let { e -> sheets.snack = Snack(str(R.string.pl_removed_x, e.title)) { pl.restore(e) } } }
    }

    val state = rememberLazyListState()
    val reorder = remember(id, state) { RowReorder(state) { pl.reorder(id, it) } }
    LaunchedEffect(list) { reorder.listChanged() }
    val rows = reorder.sorted(list).let { l -> if (onlyMissing) l.filter { it.trackId == null } else l }

    if (loaded == null || items == null) {
        LoadingPage(onBack)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = screenPadding()) {
        item(key = "back") { ScreenHeader("", onBack = onBack) }
        if (p == null) {
            item(key = "gone") { EmptyState(str(R.string.pl_gone_title), body = str(R.string.pl_gone_body), icon = LineIcons.Note) }
            return@LazyColumn
        }
        item(key = "head") {
            val totalMs = list.sumOf { it.durationMs }
            PlaylistHead(p.name, listOfNotNull(
                listOfNotNull(qty(R.plurals.songs, list.size, thousands(list.size)), longTime(totalMs).takeIf { totalMs > 0 },
                    p.description.takeIf { it.isNotBlank() }).joinToString(" · "),
                originLine(p.origin, p.refreshedAt, p.createdAt),
            )) { PlaylistCover(p.imagePath, mosaic(arts), Modifier.matchParentSize(), corner = 16.dp) }
        }
        if (missing > 0) item(key = "missing") {
            Banner(qty(if (p.origin == PlaylistOrigin.NIMBEAT) R.plurals.pl_not_there else R.plurals.pl_not_found_yet, missing, thousands(missing)), Modifier.padding(top = 12.dp),
                title = str(if (p.origin == PlaylistOrigin.NIMBEAT) R.string.pl_in_library else R.string.pl_matched, thousands(list.size - missing), thousands(list.size)),
                icon = LineIcons.Info, actionLabel = str(if (onlyMissing) R.string.pl_see_all else R.string.pl_review), onAction = { onlyMissing = !onlyMissing })
        }
        if (readOnly) item(key = "readonly") {
            Banner(str(if (p.origin == PlaylistOrigin.SERVER_SYNC) R.string.pl_readonly_server else R.string.pl_readonly_tidal), Modifier.padding(top = 12.dp),
                title = str(R.string.pl_readonly_title), tone = BannerTone.Ok, icon = LineIcons.Lock, actionLabel = str(R.string.pl_duplicate_short), onAction = duplicate)
        }
        // D-147: sin conexión solo suenan las copias del teléfono (y las descargadas); el resto se ve atenuado y se salta.
        if (!online && looks != null && trackIds.isNotEmpty()) item(key = "offline") {
            val ready = trackIds.count { t -> looks?.get(t)?.copies?.any { it.plays } == true }
            Banner(str(R.string.pl_offline_ready, thousands(ready), thousands(trackIds.size)), Modifier.padding(top = 12.dp), icon = LineIcons.Info)
        }
        if (trackIds.isNotEmpty()) item(key = "quality") {
            Box(Modifier.padding(top = 12.dp)) {
                QualityMix(looks?.let { l -> trackIds.map { l[it]?.copies?.firstOrNull { c -> c.plays }?.quality()?.tier } })
            }
        }
        // Lo que no viene de fábrica: una regla propia, lo descargado y lo que la página del servicio no mostró.
        if (rule.mode != CopyMode.SETTINGS) item(key = "rule") {
            RulePill(ruleText, Modifier.padding(top = 12.dp)) { ruleDialog = true }
        }
        if (downloaded > 0) item(key = "downloads") {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(LineIcons.Download, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
                Text(str(R.string.pl_downloaded_of, thousands(downloaded), thousands(downloadable.size)) + " · " + downloadQuality, style = NbType.sub.tabular())
            }
        }
        val remote = p.remoteTotal
        if (remote != null && remote > list.size && PlaylistOrigin.isLink(p.origin)) item(key = "remote") {
            Text(str(R.string.pl_remote_says, originName(p.origin), thousands(remote)), style = NbType.sub, modifier = Modifier.padding(top = 12.dp))
        }
        item(key = "actions") {
            val link = PlaylistOrigin.isLink(p.origin)
            // Mantener presionado Reproducir (D-147): máxima calidad, ahorrar datos o solo lo del teléfono, para esta cola.
            PlayRow(ids.isNotEmpty(), { play(0, false, CopyMode.SETTINGS) }, { play(0, true, CopyMode.SETTINGS) }, onModes = ::openModes, more = if (link) 2 else 1) {
                if (link) IconButton44(LineIcons.Refresh, str(R.string.pl_update_from_link), { actions.open(Page.PlaylistUpdate(id)) })
                IconButton44(LineIcons.More, str(R.string.pl_more_options), ::openMenu)
            }
        }
        if (list.isEmpty()) item(key = "empty") {
            EmptyState(str(R.string.pl_empty), body = if (readOnly) null else str(R.string.pl_empty_body)) {
                if (!readOnly) PrimaryButton(str(R.string.pl_add_songs), { actions.open(Page.PlaylistAdd(id)) }, icon = LineIcons.Plus)
            }
        }
        items(rows, key = { it.id }) { item ->
            PlaylistSongRow(library, item, item.trackId?.let { looks?.get(it) }, actions = actions, readOnly = readOnly,
                reorder = reorder.takeIf { !readOnly && !onlyMissing }, order = { rows.map { it.id } },
                onPlay = { item.trackId?.let { t -> play(ids.indexOf(t).coerceAtLeast(0), false, CopyMode.SETTINGS) } ?: run { if (!readOnly) linking = item } },
                onLink = { linking = item }, onRemove = { remove(item) })
        }
    }
    if (downloadAsk) DownloadDialogHost(library, str(R.string.pl_download), downloadable, ownQuality ?: library.downloadQuality,
        onClose = { downloadAsk = false }, remember = { q -> library.setPlaylistDownloadQuality(id, q) })
    linking?.let { LinkDialog(library, it) { linking = null } }
    if (ruleDialog) CopyModeDialog(str(R.string.pl_rule_title), PLAYLIST_MODES, rule.mode, rule.order, sources, playlist = true,
        onApply = { m, o, _ -> ruleDialog = false; library.setPlaylistPolicy(id, CopyPolicy(m, if (m == CopyMode.ORDER) o.take(1) else emptyList())) },
        onDismiss = { ruleDialog = false })
}

/** «From Tidal · read-only · updated today», «From Spotify link · updated 2 weeks ago», «From M3U · imported yesterday»; null si es de Nimbeat. */
private fun originLine(origin: String, refreshedAt: Long, createdAt: Long): String? {
    if (origin == PlaylistOrigin.NIMBEAT) return null
    val service = PlaylistOrigin.isLink(origin)
    val name = when {
        service -> str(R.string.pl_tile_link, originName(origin))
        origin == PlaylistOrigin.TIDAL_SYNC -> "Tidal"
        else -> originName(origin)
    }
    val fromService = service || PlaylistOrigin.readOnly(origin)
    return listOfNotNull(str(R.string.pl_from_x, name), str(R.string.pl_read_only).takeIf { PlaylistOrigin.readOnly(origin) },
        relativeDay(if (fromService) refreshedAt else createdAt).takeIf { it.isNotEmpty() }
            ?.let { str(if (fromService) R.string.pl_updated_x else R.string.pl_imported_x, it) }).joinToString(" · ")
}

/** La cabecera de una playlist: portada de 120 y, al lado, el nombre de 24 con sus líneas. */
@Composable
private fun PlaylistHead(name: String, lines: List<String>, cover: @Composable BoxScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(120.dp).clip(RoundedCornerShape(16.dp)), content = cover)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = NbType.albumTitle, color = Nb.ink, modifier = Modifier.semantics { heading() }.cssLineBox(NbType.albumTitle))
            lines.forEach { Text(it, style = NbType.sub.tabular()) }
        }
    }
}

/**
 * Reproducir, Aleatorio (atenuados si no hay nada que suene) y los [more] botones redondos de [buttons]. Si no entran en una
 * línea (en español, a 360 de ancho), Aleatorio queda solo con su ícono.
 */
@Composable
private fun PlayRow(enabled: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit, onModes: (() -> Unit)? = null, more: Int = 0, buttons: @Composable () -> Unit = {}) {
    val look = Modifier.alpha(if (enabled) 1f else 0.45f)
    val play = str(R.string.play)
    val shuffle = str(R.string.shuffle)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        // Cada botón: relleno de 18 a cada lado, ícono de 16 y 8 hasta el texto; el secundario suma su borde.
        val text = with(LocalDensity.current) { listOf(play, shuffle).sumOf { measurer.measure(it, NbType.button, softWrap = false, maxLines = 1).size.width }.toDp() }
        val fits = text + 60.dp * 2 + 2.dp + 10.dp + 54.dp * more <= maxWidth
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(play, onPlay, look, enabled = enabled, icon = TransportIcons.Play, iconSize = 16.dp,
                onLongClick = onModes, longClickLabel = str(R.string.pl_more_play_modes))
            if (fits) SecondaryButton(shuffle, onShuffle, look, enabled = enabled, icon = LineIcons.Shuffle, iconSize = 16.dp)
            else IconButton44(LineIcons.Shuffle, shuffle, onShuffle, enabled = enabled, iconSize = 18.dp)
            buttons()
        }
    }
}

/**
 * La barra de calidades (`.bar`) y sus cantidades. [tiers] lleva la calidad con que suena cada canción (null si no se sabe:
 * ese tramo queda vacío); es null mientras se calcula. El DSD solo sale si hay.
 */
@Composable
private fun QualityMix(tiers: List<Quality.Tier?>?) {
    val parts = listOf(
        Triple(R.string.pl_n_hires, Nb.good, Quality.Tier.HIRES), Triple(R.string.pl_n_dsd, Nb.good.copy(alpha = .55f), Quality.Tier.DSD),
        Triple(R.string.pl_n_cd, Nb.muted, Quality.Tier.CD), Triple(R.string.pl_n_lossy, Nb.warn, Quality.Tier.LOSSY),
    ).map { (label, color, tier) -> Triple(label, color, tiers.orEmpty().count { it == tier }) }.filter { it.first != R.string.pl_n_dsd || it.third > 0 }
    val known = parts.sumOf { it.third }
    val text = parts.joinToString(" · ") { str(it.first, thousands(it.third)) }
    val label = str(R.string.pl_quality_x, text)
    Column(Modifier.clearAndSetSemantics { if (tiers != null) contentDescription = label }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Nb.line)) {
            parts.filter { it.third > 0 }.forEach { (_, color, n) -> Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(color)) }
            val unknown = tiers.orEmpty().size - known
            if (unknown > 0) Spacer(Modifier.weight(unknown.toFloat()))
        }
        // Mientras se calcula, la línea ya ocupa su lugar.
        Text(if (tiers == null) "" else text, style = NbType.sub.tabular())
    }
}

/** La regla propia de la playlist (D-147), en la píldora con que un álbum dice de dónde suena (`.copyl`); se toca para cambiarla. */
@Composable
private fun RulePill(text: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(modifier.heightIn(min = 44.dp).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
        .clickable(role = Role.Button, onClickLabel = str(R.string.pl_change_rule), onClick = onClick).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = NbType.sub, color = Nb.ink, modifier = Modifier.weight(1f, fill = false))
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
    }
}

/**
 * La página mientras se lee, con la forma que va a tener. Va aparte de la lista: al volver con Atrás, la lista recién aparece
 * con sus canciones y queda donde estaba.
 */
@Composable
private fun LoadingPage(onBack: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item { ScreenHeader("", onBack = onBack) }
        item { PlaylistSkeleton() }
    }
}

@Composable
private fun PlaylistSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Skeleton(Modifier.size(120.dp), RoundedCornerShape(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Skeleton(Modifier.fillMaxWidth(.8f).height(24.dp), RoundedCornerShape(12.dp))
                Skeleton(Modifier.fillMaxWidth(.5f).height(14.dp), RoundedCornerShape(7.dp))
            }
        }
        Skeleton(Modifier.fillMaxWidth().height(8.dp), RoundedCornerShape(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Skeleton(Modifier.width(96.dp).height(44.dp), RoundedCornerShape(22.dp))
            Skeleton(Modifier.width(112.dp).height(44.dp), RoundedCornerShape(22.dp))
        }
        SkeletonRows(6, label = str(R.string.loading))
    }
}

// ---------------------------------------------------------------- las canciones

/**
 * Ordenar arrastrando: mientras se arrastra, la lista sigue el orden de aquí; al soltar se guarda con [commit] y vuelve a
 * mandar el de la base. Las filas pueden medir distinto (las que llevan una nota debajo).
 */
@Stable
internal class RowReorder(private val state: LazyListState, private val commit: (List<Long>) -> Unit) {
    private var order by mutableStateOf<List<Long>?>(null)
    private var before: List<Long> = emptyList()
    var dragging by mutableStateOf<Long?>(null); private set
    var offset by mutableFloatStateOf(0f); private set

    fun sorted(list: List<PlaylistItemRow>): List<PlaylistItemRow> {
        val rank = order?.withIndex()?.associate { it.value to it.index } ?: return list
        return list.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    fun listChanged() { if (dragging == null) order = null }

    fun start(id: Long, ids: List<Long>) { before = ids; order = ids; offset = 0f; dragging = id }

    fun drag(dy: Float) {
        val ids = order ?: return
        val i = ids.indexOf(dragging ?: return)
        offset += dy
        val to = if (offset > 0) i + 1 else i - 1
        val other = ids.getOrNull(to) ?: return
        val size = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == other }?.size ?: return
        if (abs(offset) <= size / 2) return
        order = ids.toMutableList().apply { add(to, removeAt(i)) }
        offset -= if (offset > 0) size else -size
        // La lista se ancla a su primera fila: si es una de las que cambian de lugar, se iría detrás de ella.
        state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }

    fun end() {
        order?.takeIf { it != before }?.let(commit)
        dragging = null
        offset = 0f
    }
}

/** El asa para arrastrar una fila: el ícono ocupa 18 como en el prototipo, pero responde en 46 de ancho y todo el alto. */
@Composable
private fun DragHandle(id: Long, title: String, reorder: RowReorder, order: () -> List<Long>) {
    val ids by rememberUpdatedState(order)
    Box(Modifier.width(18.dp).height(48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(46.dp, 48.dp).semantics { contentDescription = str(R.string.move_x, title) }.pointerInput(id, reorder) {
            detectVerticalDragGestures(onDragStart = { reorder.start(id, ids()) }, onDragEnd = reorder::end, onDragCancel = reorder::end) { change, dy ->
                change.consume()
                reorder.drag(dy)
            }
        }, contentAlignment = Alignment.Center) { Icon(LineIcons.Handle, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) }
    }
}

/** Imagen de la fila: portada del álbum, si no la foto del artista (en círculo), si no la nota; borde punteado si falta. */
@Composable
private fun RowThumb(look: Library.TrackLook?, missing: Boolean) {
    val size = 44.dp
    val corner = 12.dp
    when {
        missing -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            Canvas(Modifier.matchParentSize()) {
                drawRoundRect(Nb.muted.copy(alpha = .6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()),
                    style = Stroke(1.5f, pathEffect = dash))
            }
            Icon(LineIcons.Note, null, tint = Nb.muted, modifier = Modifier.size(size * .42f))
        }
        look?.art != null && look.artistPhoto -> ArtImage(look.art, Modifier.size(size).clip(CircleShape), corner = size / 2, px = 120)
        look?.art != null -> ArtImage(look.art, Modifier.size(size), corner = corner, px = 120)
        else -> NoteArt(Modifier.size(size).clip(RoundedCornerShape(corner)), iconSize = size * .45f)
    }
}

/**
 * Una canción de la playlist (`songRow` con el asa delante): portada, título (en verde si suena), artista y calidad con que
 * va a sonar, los puntos de sus copias (la que suena, primero) y ⋮. Debajo, solo si hace falta: que no está en la
 * biblioteca, que ninguna copia puede sonar ahora o que se encontró por parecido.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistSongRow(
    library: Library, item: PlaylistItemRow, look: Library.TrackLook?, actions: SongActions, readOnly: Boolean,
    reorder: RowReorder?, order: () -> List<Long>, onPlay: () -> Unit, onLink: () -> Unit, onRemove: () -> Unit,
) {
    val sheets = LocalSheets.current
    val found = item.trackId != null
    val copies = look?.copies.orEmpty()
    val copy = copies.firstOrNull { it.plays }
    val blocked = found && look != null && copy == null   // sin copia que pueda sonar ahora (D-147)
    val playing = found && actions.playing() == item.trackId
    val dragged = reorder?.dragging == item.id
    val lift = if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = reorder?.offset ?: 0f }
        .nbShadow(NbShadows.tile, RoundedCornerShape(12.dp)).background(Nb.sheet, RoundedCornerShape(12.dp)) else Modifier
    Row(lift.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (reorder != null) DragHandle(item.id, item.title, reorder, order)
        // Mantener presionada: los metadatos de la canción (D-144).
        Row(Modifier.weight(1f).heightIn(min = 56.dp).combinedClickable(onClick = onPlay, onLongClickLabel = str(R.string.see_info),
            onLongClick = { item.trackId?.let(actions.info) }).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.weight(1f).alpha(if (blocked) .45f else 1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (found && look == null) Skeleton(Modifier.size(44.dp), RoundedCornerShape(12.dp)) else RowThumb(look, !found)
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = NbType.rowTitle, color = if (playing) Nb.good else if (found) Nb.ink else Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detail = if (found) copy?.let { playsAs(library, item.trackId!!, it) } else item.album
                    Text(listOf(item.artist, detail.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), style = NbType.secondary.tabular(),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when {
                        !found -> Text(str(R.string.pl_not_in_library), style = NbType.secondary, color = Nb.warn)
                        blocked -> Text(str(R.string.lib_no_copy_plays), style = NbType.secondary)
                        item.matchedBy == Match.FUZZY -> Text(str(R.string.pl_fuzzy), style = NbType.secondary)
                    }
                }
                if (copies.isNotEmpty()) Row(Modifier.clearAndSetSemantics { contentDescription = copies.joinToString("; ", transform = ::copyDescription) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (copies.any { it.pinned }) Icon(LineIcons.Lock, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
                    if (copy?.downloaded == true) Icon(LineIcons.Download, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
                    CopyDots(copies.distinctBy { it.sourceId }.map { Nb.sourceColor(it.colorIndex, it.kind) })
                }
            }
            if (!found) TextLink(str(R.string.search_action), onLink, Modifier.semantics { contentDescription = str(R.string.pl_search_x, item.title) }, inset = 6.dp)
            // Una canción que no está en la biblioteca, en una playlist de solo lectura, no tiene nada más que ofrecer.
            if (found || !readOnly) IconButton44(LineIcons.More, str(R.string.more_options_x, item.title), {
                val extra = if (readOnly) emptyList() else listOfNotNull(
                    // D-147: fijar una copia para la canción en esta playlist (o volver a la regla).
                    if (copies.size > 1) SongMenuOptions.Extra(str(R.string.pl_pick_copy), LineIcons.Lock) {
                        sheets.show { PickCopySheet(item.title, copies) { instance -> sheets.close(); library.pinPlaylistItem(item.id, instance) } }
                    } else null,
                    SongMenuOptions.Extra(str(if (found) R.string.pl_change_link else R.string.pl_search_library_ellipsis), LineIcons.Link, onClick = onLink),
                    SongMenuOptions.Extra(str(R.string.pl_remove_from), LineIcons.Trash, danger = true, onClick = onRemove),
                )
                val options = SongMenuOptions(extra = extra)
                val track = item.trackId
                if (track != null) actions.menu(track, options)
                else sheets.show { MissingSongMenu(item.title, item.artist, options, sheets::close) }
            }, plain = true)
        }
    }
}

/** El formato y la calidad con que suena: los de la copia; en Tidal, los que informa Tidal, como en Library. */
@Composable
private fun playsAs(library: Library, trackId: Long, copy: Library.TrackCopy): String {
    if (copy.kind != SourceKind.TIDAL) return copy.qualityLine()
    val audio by remember(library, trackId) { library.tidalSongAudio(trackId) }.collectAsState(null)
    return audio?.badge(cover = true)?.line().orEmpty()
}

/** «Dropbox, it's the one that plays, downloaded in Medium», para TalkBack. */
private fun copyDescription(c: Library.TrackCopy): String = copySource(c) + (if (c.plays) str(R.string.pl_cd_plays) else "") +
    (if (c.pinned) str(R.string.pl_cd_pinned) else "") +
    (if (c.downloaded) str(R.string.pl_cd_downloaded) + (c.offlineNote.takeIf { it.isNotEmpty() }?.let { str(R.string.pl_cd_in, offlineNoteLabel(it)) }.orEmpty()) else "")

/** Las copias de una canción (`SH.copies`): tocar una la fija en esta playlist (D-147); null vuelve a la regla. */
@Composable
private fun PickCopySheet(title: String, copies: List<Library.TrackCopy>, onPin: (Long?) -> Unit) {
    SheetTitle(title)
    SheetText(str(R.string.pl_pick_copy_body))
    copies.forEach { c ->
        val name = copySource(c)
        SheetCardRow(Modifier.clickable(role = Role.Button, onClickLabel = str(R.string.cr_use_copy, name)) { onPin(c.instanceId) }) {
            Box(Modifier.size(12.dp).background(Nb.sourceColor(c.colorIndex, c.kind), CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(name, style = NbType.optionTitle, color = Nb.ink)
                val note = if (c.downloaded) str(R.string.np_downloaded) + c.offlineNote.takeIf { it.isNotEmpty() }?.let { " · " + offlineNoteLabel(it) }.orEmpty() else null
                Text(listOfNotNull(if (c.kind == SourceKind.TIDAL) str(R.string.copy_streaming) else c.qualityLine().takeIf { it.isNotBlank() }, note).joinToString(" · "),
                    style = NbType.sub.tabular())
            }
            when {
                c.pinned -> Pill(str(R.string.pl_pinned_here))
                c.plays -> Pill(str(R.string.pl_plays_here))
                c.blocked -> Text(str(R.string.lib_cant_play_now), style = NbType.sub)
                else -> Text(str(R.string.lib_backup), style = NbType.sub)
            }
        }
    }
    if (copies.any { it.pinned }) SheetOption(str(R.string.pl_back_to_rule), { onPin(null) }, LineIcons.Refresh)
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
    val sheets = LocalSheets.current

    val save = {
        if (p != null && (name != p.name || description != p.description)) pl.describe(id, name ?: p.name, description ?: p.description)
        onBack()
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(extraBottom = 64.dp)) {
            item {
                ScreenHeader(str(R.string.pl_edit_title), onBack = save) { TextLink(str(R.string.done), save, inset = 6.dp) }
            }
            item {
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCover(p?.imagePath, arts, Modifier.size(96.dp), corner = 12.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { picker.launch(arrayOf("image/*")) }.padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(LineIcons.Image, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                            Text(str(R.string.pl_change_image), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.accent)
                        }
                        if (p?.imagePath != null) TextAction(str(R.string.pl_use_covers), { pl.setImage(id, null) }, color = Nb.muted)
                        else Text(str(R.string.pl_no_image), fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            item {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FieldLabel(str(R.string.name))
                    NbTextField(name.orEmpty(), { name = it.take(120) }, str(R.string.name))
                    FieldLabel(str(R.string.description))
                    NbTextField(description.orEmpty(), { description = it.take(300) }, str(R.string.pl_description_hint), singleLine = false)
                }
            }
            item {
                Box(Modifier.padding(top = 18.dp, bottom = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = str(R.string.pl_add_songs)) { actions.open(Page.PlaylistAdd(id)) }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        drawRoundRect(Nb.accent.copy(alpha = .7f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                            style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LineIcons.Plus, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                        Text(str(R.string.pl_add_songs), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.accent)
                    }
                }
            }
            item { SectionLabel(qty(R.plurals.songs, local.size, thousands(local.size)) + str(R.string.pl_drag_to_sort), Modifier.padding(top = 0.dp)) }
            items(local, key = { it.id }) { item ->
                val dragged = dragging == item.id
                Row(
                    Modifier.fillMaxWidth().height(64.dp).zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged) offset else 0f; shadowElevation = if (dragged) 12f else 0f }
                        .clip(RoundedCornerShape(12.dp)).background(if (dragged) Nb.sheet else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = str(R.string.remove_x, item.title)) {
                        scope.launch { pl.removeForUndo(item.id)?.let { e -> sheets.snack = Snack(str(R.string.pl_removed_x, e.title)) { pl.restore(e) } } }
                    }, contentAlignment = Alignment.Center) {
                        Icon(LineIcons.Minus, null, tint = Nb.danger, modifier = Modifier.size(22.dp))
                    }
                    RowThumb(item.trackId?.let(looks::get), item.trackId == null)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = NbType.rowTitle, color = if (item.trackId != null) Nb.ink else Nb.muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.artist, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.size(44.dp).semantics { contentDescription = str(R.string.move_x, item.title) }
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
                        Icon(LineIcons.Handle, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                    }
                }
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(extraBottom = 64.dp)) {
            item { SubpageHeader(str(R.string.pl_add_songs), onBack, subtitle = playlist?.name?.let { str(R.string.pl_to_x, it) }) }
            item {
                Column(Modifier.padding(top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchField(query, { query = it }, placeholder = str(R.string.search_your_library), clearLabel = str(R.string.delete), iconSize = 18.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(str(R.string.songs_title), str(R.string.albums_title), str(R.string.liked)).forEachIndexed { i, label -> Chip(label, selected = mode == i, onClick = { mode = i }) }
                    }
                }
            }
            if (mode == 1) {
                if (albums.isEmpty()) item { EmptyHint(str(R.string.pl_no_albums)) }
                items(albums.take(300), key = { "a" + it.id }) { a ->
                    val on = a.id in albumPicks
                    PickRow(a.title, a.sub, on, false, art = a.art) {
                        if (on) albumPicks.remove(a.id) else scope.launch {
                            albumPicks[a.id] = withContext(Dispatchers.IO) { library.dao.albumSongs(a.id).first().map { it.id } }
                        }
                    }
                }
            } else {
                if (songs.isEmpty()) item { EmptyHint(if (mode == 2) str(R.string.pl_no_liked) else str(R.string.no_results_fewer_words)) }
                items(songs.take(500), key = { "s" + it.id }) { s ->
                    val already = s.id in inList
                    PickRow(s.title, s.sub, s.id in chosen, already) { if (s.id in chosen) chosen.remove(s.id) else chosen.add(s.id) }
                }
            }
        }
        BottomButton(if (total.isEmpty()) str(R.string.pl_pick_songs) else str(R.string.pl_add_x, qty(R.plurals.songs, total.size, thousands(total.size))),
            total.isNotEmpty(), LineIcons.Plus) { pl.add(id, total); onBack() }
    }
}

/** El botón de abajo, a todo el ancho, encima de la lista. */
@Composable
private fun BoxScope.BottomButton(text: String, enabled: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = anchoredBottomSpace()).padding(horizontal = 18.dp, vertical = 12.dp).background(Nb.bg, RoundedCornerShape(22.dp))) {
        PrimaryButton(text, onClick, Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f), enabled = enabled, icon = icon)
    }
}

@Composable
private fun EmptyHint(text: String) = Text(text, fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(vertical = 12.dp))

@Composable
private fun PickRow(title: String, sub: String, on: Boolean, already: Boolean, art: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = !already, onClick = onClick).padding(vertical = 4.dp)
        .graphicsLayer { alpha = if (already) .45f else 1f },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (art != null) ArtImage(art, Modifier.size(44.dp), corner = 12.dp, px = 120)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (already) str(R.string.pl_already_in) else sub, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(24.dp).clip(CircleShape).then(if (on || already) Modifier.background(Nb.accent) else Modifier.border(1.5.dp, Nb.muted, CircleShape)),
            contentAlignment = Alignment.Center) {
            if (on || already) Icon(LineIcons.Check, null, tint = Nb.onAccent, modifier = Modifier.size(15.dp))
        }
    }
}

// ---------------------------------------------------------------- Me gusta

/** Me gusta, con la página de una playlist. No se edita ni se ordena: va de la última marcada a la primera. */
@Composable
internal fun LikedPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val loaded by remember { library.dao.likedSongs(0) }.collectAsState(null)
    val albums by remember { library.dao.albumsIn(0) }.collectAsState(emptyList())
    val colorsOf = albumCopyColors(library)
    val songs = loaded.orEmpty()
    val ids = remember(songs) { songs.map { it.id } }
    val byId = remember(albums) { albums.associateBy { it.id } }
    val state = rememberLazyListState()
    if (loaded == null) {
        LoadingPage(onBack)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = screenPadding()) {
        item(key = "back") { ScreenHeader("", onBack = onBack) }
        item(key = "head") {
            PlaylistHead(str(R.string.liked), listOf(qty(R.plurals.songs, songs.size, thousands(songs.size)) + if (songs.size > 1) str(R.string.pl_latest_first) else "")) {
                LikedCover(remember(songs, byId) { likedArts(songs) { byId[it]?.artPath } })
            }
        }
        if (songs.isNotEmpty()) item(key = "quality") {
            Box(Modifier.padding(top = 12.dp)) {
                QualityMix(remember(songs) { songs.map { s -> if (s.tidalOnly) null else qualityOf(s.rate, s.bits, s.dsd, s.formats, s.kbps)?.tier } })
            }
        }
        item(key = "actions") {
            PlayRow(ids.isNotEmpty(), { actions.play(ids, 0, false) }, { actions.play(ids, 0, true) })
        }
        if (songs.isEmpty()) item(key = "empty") { EmptyState(str(R.string.pl_no_liked), body = str(R.string.pl_liked_empty)) }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
            val album = byId[s.albumId]
            LibrarySongRow(s, album?.artPath, album?.let(colorsOf).orEmpty(), actions, Modifier) { actions.play(ids, i, false) }
        }
    }
}

/** Las portadas de Me gusta para el mosaico: las de los últimos cuatro discos marcados. */
internal fun likedArts(songs: List<SongRow>, artOf: (Long) -> String?) = songs.mapNotNull { artOf(it.albumId) }.distinct().take(4)

/** La portada de Me gusta: el mosaico o, sin ninguna portada, el corazón sobre el color de la portada que suena. */
@Composable
private fun BoxScope.LikedCover(arts: List<String>) {
    if (arts.isNotEmpty()) PlaylistCover(null, mosaic(arts), Modifier.matchParentSize(), corner = 16.dp)
    else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Nb.accent.copy(alpha = .92f), Nb.accent.copy(alpha = .55f)))), contentAlignment = Alignment.Center) {
        Icon(HeartFilled, null, tint = Nb.onAccent, modifier = Modifier.size(48.dp))
    }
}

// ---------------------------------------------------------------- nueva playlist y agregar a una

/** Pide el nombre de una playlist nueva. */
@Composable
internal fun NewPlaylistSheet(onCreate: (String) -> Unit) {
    val sheets = LocalSheets.current
    SheetTitle(str(R.string.new_playlist))
    RenameField("", placeholder = str(R.string.name), note = null, max = 120, confirm = str(R.string.create), required = true, onSave = onCreate, onCancel = sheets::close)
    KeyboardSpace()
}

/** Las playlists que se pueden editar (las de tu cuenta de Tidal y las de un servidor, no: D-132) y las portadas de cada una. */
internal class EditablePlaylists(val rows: List<PlaylistRow>, val arts: Map<Long, List<String>>)

internal suspend fun editablePlaylists(library: Library) = withContext(Dispatchers.IO) {
    EditablePlaylists(library.playlists.all().first().filterNot { PlaylistOrigin.readOnly(it.origin) }, groupArts(library.dao.playlistArts().first()))
}

/** Elegir a qué playlist agregar canciones, o crear una nueva con ellas. Se leen antes de abrir la hoja, que así sale completa. */
@Composable
internal fun AddToPlaylistSheet(playlists: EditablePlaylists, count: Int, onNew: () -> Unit, onPick: (PlaylistRow) -> Unit) {
    SheetTitle(str(R.string.pl_add_x_to, qty(R.plurals.songs, count, thousands(count))))
    PlaylistOption(str(R.string.new_playlist), null, onNew) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Nb.chip), contentAlignment = Alignment.Center) {
            Icon(LineIcons.Plus, null, tint = Nb.ink, modifier = Modifier.size(20.dp))
        }
    }
    playlists.rows.forEach { p ->
        PlaylistOption(p.name, qty(R.plurals.songs, p.items, thousands(p.items)), { onPick(p) }) {
            PlaylistCover(p.imagePath, mosaic(playlists.arts[p.id].orEmpty()), Modifier.size(44.dp), corner = 12.dp, px = 120)
        }
    }
}

@Composable
private fun PlaylistOption(title: String, note: String?, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        cover()
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = NbType.secondary.tabular())
        }
    }
}

// ---------------------------------------------------------------- campo de texto y vincular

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
                textStyle = TextStyle(fontFamily = if (mono) Mono else UiFont, fontSize = if (mono) 13.sp else 15.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent),
                visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = if (password) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false)
                    else if (mono) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, autoCorrectEnabled = false)
                    else androidx.compose.foundation.text.KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
        }
    }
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
                Text(str(R.string.search_your_library), color = Nb.text, fontWeight = FontWeight.ExtraBold)
                Text("${item.title} · ${item.artist}", color = Nb.soft, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NbTextField(query, { query = it }, str(R.string.search_your_library), leading = LineIcons.Search)
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (results.isEmpty()) item { Text(str(R.string.no_results_fewer_words), color = Nb.muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                    items(results.take(40), key = { it.id }) { t ->
                        Column(Modifier.fillMaxWidth().clickable(onClickLabel = str(R.string.pl_link_with, t.title)) { library.playlists.link(item.id, t.id); onDismiss() }
                            .padding(vertical = 8.dp)) {
                            Text(t.title, color = Nb.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${t.artist} · ${t.album}" + (if (t.durationMs > 0) " · " + Player.time(t.durationMs / 1000.0) else ""),
                                color = Nb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextAction(str(R.string.cancel), onDismiss, color = Nb.muted) },
    )
}

// ---------------------------------------------------------------- actualizar desde el enlace

private enum class RemoveChoice(@androidx.annotation.StringRes val labelId: Int) {
    ALL(R.string.all_f), PICK(R.string.choose), NONE(R.string.none_f);

    val label: String get() = str(labelId)
}

@Composable
internal fun PlaylistUpdatePage(library: Library, id: Long, onBack: () -> Unit) {
    val pl = library.playlists
    val playlist by remember(id) { pl.playlist(id) }.collectAsState(null)
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Playlists.UpdatePreview>?>(null, id, attempt) { value = null; value = runCatching { pl.previewUpdate(id) } }
    var choice by rememberSaveable { mutableStateOf(RemoveChoice.ALL) }
    val keep = remember { mutableStateListOf<Long>() }   // con str(R.string.choose): las que NO se quitan
    var applying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val service = originName(playlist?.origin.orEmpty())

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(extraBottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SubpageHeader(str(R.string.refresh), onBack, subtitle = listOfNotNull(playlist?.name, str(R.string.pl_from_lower, service)).joinToString(" · ")) }
            val r = result
            when {
                r == null -> item {
                    Banner(str(R.string.pl_reading_page, service), tone = BannerTone.Ok, icon = LineIcons.Refresh)
                }
                r.isFailure -> item {
                    Banner(r.exceptionOrNull()?.message ?: str(R.string.no_connection_lower), title = str(R.string.pl_link_unreadable), tone = BannerTone.Bad, icon = LineIcons.Link,
                        actionLabel = str(R.string.retry), onAction = { attempt++ })
                }
                else -> {
                    val u = r.getOrThrow()
                    if (u.added.isEmpty() && u.removed.isEmpty()) item {
                        Banner(str(R.string.pl_no_changes, service), title = str(R.string.pl_up_to_date), tone = BannerTone.Ok, icon = LineIcons.Check)
                    }
                    if (u.added.isNotEmpty()) item {
                        ChangeCard("+${u.added.size}", PillTone.Ok, if (u.added.size == 1) str(R.string.pl_new_song) else str(R.string.pl_new_songs), str(R.string.pl_added_at_end)) {
                            u.added.take(50).forEach { c -> ChangeLine(c.title, c.artist, struck = false) }
                            if (u.added.size > 50) Text(str(R.string.and_n_more, u.added.size - 50), fontSize = 12.sp, color = Nb.muted)
                        }
                    }
                    if (u.removed.isNotEmpty()) item {
                        ChangeCard("−${u.removed.size}", PillTone.Bad, str(R.string.pl_removed_in, u.service), str(R.string.pl_remove_too)) {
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
                    if (u.partial) item { SheetText(str(R.string.pl_partial_page, u.service)) }
                    item { SheetText(str(R.string.pl_manual_kept)) }
                }
            }
        }
        result?.getOrNull()?.let { u ->
            val removeIds = when (choice) {
                RemoveChoice.ALL -> u.removed.map { it.id }.toSet()
                RemoveChoice.NONE -> emptySet()
                RemoveChoice.PICK -> u.removed.map { it.id }.filter { it !in keep }.toSet()
            }
            val label = if (u.added.isEmpty() && u.removed.isEmpty()) str(R.string.done) else str(R.string.pl_apply_x, u.added.size, removeIds.size)
            BottomButton(label, !applying) {
                applying = true
                scope.launch {
                    if (u.added.isEmpty() && removeIds.isEmpty()) pl.markRefreshed(id).join() else pl.applyUpdate(u, removeIds)
                    applying = false; onBack()
                }
            }
        }
    }
}

@Composable
private fun ChangeCard(badge: String, tone: PillTone, title: String, help: String, content: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(badge, tone = tone)
            Column {
                Text(title, style = NbType.optionTitle, color = Nb.ink)
                Text(help, style = NbType.secondary)
            }
        }
        content()
    }
}

@Composable
private fun ChangeLine(title: String, artist: String, struck: Boolean) {
    Column {
        Text(title, style = NbType.rowTitle, color = if (struck) Nb.muted else Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (struck) TextDecoration.LineThrough else null)
        Text(artist, style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
