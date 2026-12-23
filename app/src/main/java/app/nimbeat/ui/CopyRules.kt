package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.CopyMode
import app.nimbeat.library.CopyPolicy
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.TidalQuality
import app.nimbeat.player.Player
import kotlinx.coroutines.launch

// Qué copia suena (D-147): el modo de la cola, la regla de cada playlist, la copia elegida y la calidad de Tidal.

/** Los modos que se eligen para una cola (todos) y para una playlist (los que tienen sentido guardados). */
internal val QUEUE_MODES = CopyMode.entries.toList()
internal val PLAYLIST_MODES = listOf(CopyMode.SETTINGS, CopyMode.DEVICE, CopyMode.QUALITY, CopyMode.ORDER)

/** El nombre de una regla, como se muestra en un chip. Para una playlist, "Orden propio" es str(R.string.cr_one_source_first). */
internal fun ruleLabel(mode: CopyMode, order: List<Long>, sources: List<SourceEntity>, playlist: Boolean): String = when {
    mode == CopyMode.ORDER && playlist -> str(R.string.cr_first_x, sources.firstOrNull { it.id == order.firstOrNull() }?.let(::sourceLabel) ?: str(R.string.idx_one_source))
    else -> mode.uiLabel
}

internal fun sourceLabel(s: SourceEntity): String = s.label ?: when (s.kind) {
    SourceKind.LOCAL -> str(R.string.np_phone)
    SourceKind.DROPBOX -> "Dropbox"
    SourceKind.TIDAL -> "Tidal"
    else -> s.name.substringBefore(" · ")
}

@Composable
internal fun rememberSources(library: Library): List<SourceEntity> =
    produceState(emptyList<SourceEntity>(), library) { value = library.sourceList() }.value

/**
 * Elegir la regla: un modo y, con "Orden propio", las fuentes en orden (en una playlist, una sola fuente primero).
 * [applyNow]: para la cola, si también cambia la copia de la que suena.
 */
@Composable
internal fun CopyModeDialog(
    title: String, modes: List<CopyMode>, mode: CopyMode, order: List<Long>, sources: List<SourceEntity>, playlist: Boolean,
    onApply: (CopyMode, List<Long>, Boolean) -> Unit, onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(mode) }
    val all = remember(sources) { sources.map { it.id } }
    var list by remember(sources) { mutableStateOf(order.filter { it in all } + all.filter { it !in order }) }
    var applyNow by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(title, color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                modes.forEach { m ->
                    val on = m == chosen
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Nb.accent.copy(alpha = .12f) else Nb.surface)
                        .clickable(onClickLabel = m.uiLabel) { chosen = m }.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (on) Nb.accent else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
                            if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Nb.accent))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (m == CopyMode.ORDER && playlist) str(R.string.cr_one_source_first) else m.uiLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                            Text(if (m == CopyMode.ORDER && playlist) str(R.string.cr_one_source_detail) else m.uiDetail,
                                fontSize = 12.sp, lineHeight = 16.sp, color = Nb.soft)
                        }
                    }
                }
                if (chosen == CopyMode.ORDER) {
                    Spacer(Modifier.height(6.dp))
                    if (sources.isEmpty()) Text(str(R.string.cr_no_sources), fontSize = 12.sp, color = Nb.muted)
                    list.forEachIndexed { i, id ->
                        val s = sources.firstOrNull { it.id == id } ?: return@forEachIndexed
                        Row(Modifier.fillMaxWidth().padding(start = 28.dp)
                            .then(if (playlist) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = str(R.string.cr_first_x, sourceLabel(s))) { list = listOf(id) + list.filter { it != id } } else Modifier)
                            .padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (playlist) (if (i == 0) "●" else "○") else "${i + 1}", fontFamily = Mono, fontSize = 12.sp,
                                color = if (i == 0) Nb.accent else Nb.muted, modifier = Modifier.width(18.dp))
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Nb.sourceColor(s)))
                            Text(sourceLabel(s), fontSize = 13.sp, color = Nb.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!playlist) {
                                IconTap(LineIcons.Up, str(R.string.cr_move_up, sourceLabel(s)), { if (i > 0) list = list.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) } },
                                    tint = if (i > 0) Nb.soft else Nb.surface2)
                                IconTap(LineIcons.Down, str(R.string.cr_move_down, sourceLabel(s)), { if (i < list.lastIndex) list = list.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) } },
                                    tint = if (i < list.lastIndex) Nb.soft else Nb.surface2)
                            }
                        }
                    }
                }
                if (!playlist) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = str(R.string.cr_apply_now)) { applyNow = !applyNow }
                    .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).border(2.dp, if (applyNow) Nb.accent else Nb.muted, RoundedCornerShape(5.dp))
                        .background(if (applyNow) Nb.accent else Nb.surface), contentAlignment = Alignment.Center) {
                        if (applyNow) Icon(LineIcons.Check, null, tint = Nb.onAccent, modifier = Modifier.size(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.cr_apply_now), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        Text(str(R.string.cr_apply_now_body), fontSize = 12.sp, color = Nb.soft)
                    }
                }
            }
        },
        confirmButton = { TextAction(str(R.string.cr_apply), { onApply(chosen, if (chosen == CopyMode.ORDER) list else emptyList(), applyNow) }) },
        dismissButton = { TextAction(str(R.string.cancel), onDismiss, color = Nb.muted) },
    )
}

/** El chip de la cabecera de la Cola: "Calidad: Según ajustes ▾" (D-147). */
@Composable
internal fun QueueModeChip(player: Player, library: Library) {
    var open by remember { mutableStateOf(false) }
    val sources = rememberSources(library)
    val mode = player.queueMode
    RuleChip(str(R.string.info_quality), ruleLabel(mode, player.queueOrder, sources, playlist = false), mode != CopyMode.SETTINGS) { open = true }
    if (open) CopyModeDialog(str(R.string.cr_queue_quality), QUEUE_MODES, mode, player.queueOrder, sources, playlist = false,
        onApply = { m, o, now -> open = false; player.setQueueMode(m, o, now) }, onDismiss = { open = false })
}

/** Un chip con una etiqueta y su valor, que se toca para cambiarlo. */
@Composable
internal fun RuleChip(label: String, value: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(50)).background(if (active) Nb.accent.copy(alpha = .16f) else Nb.surface2)
        .clickable(onClickLabel = str(R.string.cr_change_x, label)) { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = "$label: $value" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 12.sp, color = Nb.soft)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (active) Nb.accent else Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(LineIcons.Down, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
    }
}

/**
 * Elegir otra copia de una canción de la cola (D-147), solo para esta vez: las que pueden sonar arriba, las bloqueadas
 * (sin conexión o "Solo en el teléfono") atenuadas.
 */
@Composable
internal fun CopyChooserDialog(library: Library, player: Player, track: Player.Track, onDismiss: () -> Unit) {
    val info = track.info ?: return onDismiss()
    val policy = player.policyFor(track)
    val copies by produceState<List<Library.TrackCopy>?>(null, track.key) { value = library.copiesOf(info.trackId, policy) }
    val scope = rememberCoroutineScope()
    val current = info.copy?.instanceId
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(str(R.string.cr_which_copy), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${info.title} · ${info.artist}", fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                val list = copies
                if (list == null) ThinProgress(null)
                else list.forEach { c ->
                    val on = c.instanceId == current
                    Row(Modifier.fillMaxWidth().alpha(if (c.blocked) .45f else 1f).clip(RoundedCornerShape(12.dp))
                        .background(if (on) Nb.accent.copy(alpha = .12f) else Nb.surface2)
                        .clickable(enabled = !on && !c.blocked, onClickLabel = str(R.string.cr_use_copy, c.source)) {
                            scope.launch {
                                library.playableWith(info.trackId, c.instanceId, policy.mode)?.let { player.useCopy(track, it) }
                                onDismiss()
                            }
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Nb.sourceColor(c.colorIndex, c.kind)))
                        Column(Modifier.weight(1f)) {
                            Text(c.source + (if (c.downloaded) str(R.string.cr_dot_downloaded) else ""), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                            Text(copyDetail(c) + (if (c.blocked) str(R.string.cr_dot_blocked) else ""), fontFamily = Mono, fontSize = 11.sp, color = Nb.soft)
                        }
                        if (on) Text(str(R.string.cr_plays), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.accent)
                    }
                }
                Text(str(R.string.cr_once),
                    fontSize = 12.sp, lineHeight = 16.sp, color = Nb.muted, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextAction(str(R.string.close), onDismiss, color = Nb.muted) },
    )
}

/** "FLAC 24/96" o "MP3 320 kbps". */
internal fun copyDetail(c: Library.TrackCopy): String {
    val q = qualityOf(c.rate, c.bits, c.format == "DSF" || c.format == "DFF", c.format, c.kbps)
    return listOfNotNull(c.format.takeIf { it.isNotEmpty() }, q?.detail?.takeIf { it.isNotEmpty() }).joinToString(" ")
}

/** Lo corto de una copia para la fila de la cola: "Dropbox · FLAC 24/96". */
internal fun copyLine(p: app.nimbeat.library.Playable): String? = p.copy?.let { c ->
    val where = when {
        c.offline -> str(R.string.np_downloaded)
        c.sourceKind == SourceKind.LOCAL -> str(R.string.np_phone)
        c.sourceKind == SourceKind.TIDAL -> "Tidal"
        c.sourceKind == SourceKind.DROPBOX -> "Dropbox"
        else -> c.sourceName.substringBefore(" · ")
    }
    val q = qualityOf(c.sampleRate, c.bitDepth, c.format == "DSF" || c.format == "DFF", c.format, c.bitrateKbps)
    val tidalQ = if (c.sourceKind == SourceKind.TIDAL && !c.offline) android.net.Uri.parse(p.uri).getQueryParameter("q")?.let(TidalQuality::label) else null
    // D-148: una descarga convertida dice en qué quedó ("Descargada · Opus 160"), no el formato del original.
    val converted = c.offlineNote.substringAfter(" · ", "").takeIf { c.offline && it.isNotEmpty() }
    listOfNotNull(where, converted ?: tidalQ ?: listOfNotNull(c.format.takeIf { it.isNotEmpty() }, q?.detail?.takeIf { it.isNotEmpty() }).joinToString(" ").takeIf { it.isNotEmpty() })
        .joinToString(" · ")
}

/** Mantener presionado Reproducir (D-147): reproducir esta lista con un modo de calidad para la cola. */
@Composable
internal fun PlayModesMenu(open: Boolean, onDismiss: () -> Unit, onPick: (CopyMode) -> Unit) {
    DropdownMenu(open, onDismiss, containerColor = Nb.surface2) {
        playModes().forEach { (m, label) -> DropdownMenuItem({ Text(label, color = Nb.text) }, { onDismiss(); onPick(m) }) }
    }
}

private fun playModes() = listOf(CopyMode.QUALITY to str(R.string.cr_play_quality), CopyMode.SAVE_DATA to str(R.string.cr_play_save),
    CopyMode.DEVICE to str(R.string.cr_play_device), CopyMode.DEVICE_ONLY to str(R.string.cr_play_device_only))

/** Lo mismo, dentro de una hoja (el menú del álbum). */
@Composable
internal fun PlayModesSheet(onPick: (CopyMode) -> Unit) {
    SheetTitle(str(R.string.lib_play_modes))
    playModes().forEach { (m, label) -> SheetOption(label, { onPick(m) }) }
}

/** "Tidal · Hi-Res ▾" en Buscar y en las páginas de Tidal (D-147): la calidad de lo que suena desde el catálogo. */
@Composable
internal fun TidalQualityChip(library: Library, modifier: Modifier = Modifier) {
    val q by library.tidal.catalogQualityFlow.collectAsState()
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        RuleChip("Tidal", if (q.isEmpty()) str(R.string.cr_by_network) else tidalQualityLabel(q), q.isNotEmpty()) { open = true }
        DropdownMenu(open, { open = false }, containerColor = Nb.surface2) {
            listOf("" to str(R.string.cr_by_network_settings), TidalQuality.HI_RES to str(R.string.cr_hires), TidalQuality.LOSSLESS to str(R.string.cr_cd),
                TidalQuality.HIGH to str(R.string.cr_aac)).forEach { (v, label) ->
                DropdownMenuItem({ Text(label, color = if (v == q) Nb.accent else Nb.text, fontWeight = if (v == q) FontWeight.Bold else FontWeight.Normal) },
                    { open = false; library.tidal.catalogQuality = v })
            }
        }
    }
}
