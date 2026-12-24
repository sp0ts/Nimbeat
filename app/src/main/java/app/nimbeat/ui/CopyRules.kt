package app.nimbeat.ui

import app.nimbeat.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.TidalQuality
import app.nimbeat.player.Player
import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.selection.selectableGroup
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.GlassGroup
import androidx.compose.runtime.key
import app.nimbeat.ui.components.GroupDivider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import app.nimbeat.ui.components.RadioMark
import app.nimbeat.ui.components.IconButton44
import androidx.compose.ui.semantics.heading
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.Pill
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Rect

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
 * Elegir la regla: un modo y, con «Orden propio», las fuentes en orden (en una playlist, una sola fuente primero). No cambia
 * nada hasta «Aplicar». [sources] son las que la página ya leyó; en la cola se puede aplicar también a la que suena.
 */
@Composable
internal fun CopyModeSheet(
    library: Library, title: String, modes: List<CopyMode>, mode: CopyMode, order: List<Long>, sources: List<SourceEntity>, playlist: Boolean,
    onApply: (CopyMode, List<Long>, now: Boolean) -> Unit,
) {
    val sheets = LocalSheets.current
    val known by produceState(sources.ifEmpty { null }, library) { value = library.sourceList() }
    val all = known.orEmpty()
    var chosen by remember { mutableStateOf(mode) }
    var picked by remember { mutableStateOf(order) }
    var applyNow by remember { mutableStateOf(false) }
    val list = picked.mapNotNull { id -> all.firstOrNull { it.id == id } } + all.filter { it.id !in picked }
    // Al elegir el orden propio, las fuentes aparecen más abajo: la hoja se corre hasta el final, con «Aplicar» a la vista.
    val bring = remember { BringIntoViewRequester() }
    val end = with(LocalDensity.current) { Rect(0f, 0f, 1f, 66.dp.toPx()) }   // el botón y el margen de abajo de la hoja
    LaunchedEffect(chosen, known != null) { if (chosen == CopyMode.ORDER && mode != CopyMode.ORDER) { withFrameNanos { }; bring.bringIntoView(end) } }

    fun move(from: Int, to: Int) { if (to in list.indices) picked = list.map { it.id }.toMutableList().apply { add(to, removeAt(from)) } }

    SheetTitle(title)
    Column(Modifier.selectableGroup()) {
        modes.forEach { m ->
            val one = m == CopyMode.ORDER && playlist
            RadioRow(if (one) str(R.string.cr_one_source_first) else m.uiLabel, m == chosen, { chosen = m }, Modifier.padding(vertical = 4.dp),
                if (one) str(R.string.cr_one_source_detail) else m.uiDetail, minHeight = 44.dp)
        }
    }
    if (chosen == CopyMode.ORDER) {
        if (known?.isEmpty() == true) SheetText(str(R.string.cr_no_sources))
        else GlassGroup(Modifier.fillMaxWidth()) {
            list.forEachIndexed { i, s ->
                key(s.id) {
                    if (i > 0) GroupDivider()
                    val name = sourceLabel(s)
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (!playlist) Modifier else Modifier.clickable(role = Role.RadioButton,
                        onClickLabel = str(R.string.cr_first_x, name)) { picked = listOf(s.id) + list.map { it.id }.filter { it != s.id } }.semantics { selected = i == 0 }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!playlist) Text("${i + 1}", style = NbType.sub.tabular(), modifier = Modifier.width(14.dp))
                        Box(Modifier.size(12.dp).background(Nb.sourceColor(s), CircleShape))
                        Text(name, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (playlist) RadioMark(i == 0)
                        else {
                            IconButton44(LineIcons.Up, str(R.string.cr_move_up, name), { move(i, i - 1) }, plain = true, enabled = i > 0)
                            IconButton44(LineIcons.Down, str(R.string.cr_move_down, name), { move(i, i + 1) }, plain = true, enabled = i < list.lastIndex)
                        }
                    }
                }
            }
        }
    }
    if (!playlist) Column {
        if (chosen != CopyMode.ORDER) GroupDivider()
        SheetSwitch(str(R.string.cr_apply_now), applyNow, { applyNow = it }, str(R.string.cr_apply_now_body))
    }
    Box(Modifier.bringIntoViewRequester(bring)) {
        SheetButton(str(R.string.cr_apply), { sheets.close(); onApply(chosen, if (chosen == CopyMode.ORDER) list.map { it.id } else emptyList(), applyNow) })
    }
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
 * Elegir otra copia de una canción de la cola (D-147), solo para esta vez (`SH.copies`): las que pueden sonar arriba; las
 * bloqueadas (sin conexión o «Solo en el teléfono»), atenuadas.
 */
@Composable
internal fun CopyChooserSheet(library: Library, player: Player, track: Player.Track) {
    val info = track.info ?: return
    val sheets = LocalSheets.current
    val policy = remember(track) { player.policyFor(track) }
    val copies by produceState<List<Library.TrackCopy>?>(null, track.key) { value = library.copiesOf(info.trackId, policy) }
    val scope = rememberCoroutineScope()
    val current = info.copy?.instanceId
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(track.artPath, Modifier.size(48.dp), corner = 12.dp, px = 200)
        Column(Modifier.weight(1f)) {
            Text(info.title, style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.semantics { heading() })
            if (info.artist.isNotBlank()) Text(info.artist, style = NbType.sub)
        }
    }
    GroupLabel(str(R.string.cr_which_copy))
    val list = copies
    if (list == null) {
        val loading = str(R.string.loading)
        repeat(2) { i -> Skeleton(Modifier.fillMaxWidth().height(62.dp).then(if (i == 0) Modifier.semantics { contentDescription = loading } else Modifier), RoundedCornerShape(22.dp)) }
    } else if (list.isEmpty()) SheetText(str(R.string.lib_no_copy_plays))
    else list.forEach { c ->
        val on = c.instanceId == current
        val name = copySource(c)
        val pick: Modifier = if (on || c.blocked) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = str(R.string.cr_use_copy, name)) {
            scope.launch {
                library.playableWith(info.trackId, c.instanceId, policy.mode)?.let { player.useCopy(track, it) }
                sheets.close()
            }
        }
        Box(Modifier.dimmed(c.blocked)) {
            SheetCardRow(pick) {
                Box(Modifier.size(12.dp).background(Nb.sourceColor(c.colorIndex, c.kind), CircleShape))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(name, style = NbType.optionTitle, color = Nb.ink)
                    Text((if (c.kind == SourceKind.TIDAL) str(R.string.copy_streaming) else c.qualityLine()) + (if (c.downloaded) str(R.string.cr_dot_downloaded) +
                        c.offlineNote.takeIf { it.isNotEmpty() }?.let { str(R.string.pl_cd_in, offlineNoteLabel(it)) }.orEmpty() else "") +
                        if (c.blocked) str(R.string.cr_dot_blocked) else "", style = NbType.sub.tabular())
                }
                if (on) Pill(str(R.string.cr_plays))
            }
        }
    }
    SheetText(str(R.string.cr_once))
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

private fun playModes() = listOf(CopyMode.QUALITY to str(R.string.cr_play_quality), CopyMode.SAVE_DATA to str(R.string.cr_play_save),
    CopyMode.DEVICE to str(R.string.cr_play_device), CopyMode.DEVICE_ONLY to str(R.string.cr_play_device_only))

/** Reproducir una lista con un modo de calidad para la cola (D-147): en el menú del álbum y de la playlist, o al mantener presionado Reproducir. */
@Composable
internal fun PlayModesSheet(onPick: (CopyMode) -> Unit) {
    SheetTitle(str(R.string.lib_play_modes))
    playModes().forEach { (m, label) -> SheetOption(label, { onPick(m) }) }
}

/** "Tidal · Hi-Res ▾" en Buscar (D-147): la calidad de lo que suena desde el catálogo. */
@Composable
internal fun TidalQualityChip(library: Library, modifier: Modifier = Modifier) {
    val q by library.tidal.catalogQualityFlow.collectAsState()
    val sheets = LocalSheets.current
    RuleChip("Tidal", if (q.isEmpty()) str(R.string.cr_by_network) else tidalQualityLabel(q), q.isNotEmpty(), modifier) { sheets.show { CatalogQualitySheet(library) } }
}

/** La hoja de esa calidad, también en las páginas de Tidal: según la red (la de su página de fuente) o una fija. */
@Composable
internal fun CatalogQualitySheet(library: Library) {
    val q = library.tidal.catalogQuality
    val values = listOf("", TidalQuality.HI_RES, TidalQuality.LOSSLESS, TidalQuality.HIGH)
    ChoiceSheet(str(R.string.td_catalog_quality), listOf(Choice(str(R.string.cr_by_network), str(R.string.cr_by_network_settings)),
        Choice(str(R.string.cr_hires)), Choice(str(R.string.cr_cd)), Choice(str(R.string.cr_aac))), values.indexOf(q)) { library.tidal.catalogQuality = values[it] }
}
