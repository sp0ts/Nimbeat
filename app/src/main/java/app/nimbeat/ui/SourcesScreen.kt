package app.nimbeat.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.Cover
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.Organize
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.server.Servers
import app.nimbeat.library.tidal.TidalState
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone
import app.nimbeat.ui.components.TextLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// You › Sources (`V.sources`), la página de cada fuente (`V.srcpage`) y la hoja «Add a source» (`SH.addsrc`), D-274.

/** Cómo está una fuente. [problem]: 2 si pide iniciar sesión, 1 si no se pudo actualizar, 0 si está bien (D-163). */
internal class SourceStatus(val text: String, val tone: StatusTone, val problem: Int)

/** El nombre de una fuente en Sources: el que le puso la persona, o el suyo. */
internal fun sourceTitle(s: SourceRow): String = s.label?.takeIf { it.isNotBlank() } ?: when {
    s.kind == SourceKind.DROPBOX || s.kind == SourceKind.TIDAL -> libraryName(s)
    // La biblioteca le pone «Teléfono» a la carpeta raíz, siempre en español.
    s.kind == SourceKind.LOCAL && s.name == "Teléfono" -> str(R.string.np_phone)
    else -> s.name.ifBlank { kindName(s.kind) }
}

/** Qué es la fuente, bajo su nombre: «Cloud», «Network folder · SMB», «Server · Plex» (sin repetir lo que ya dice el nombre). */
internal fun sourceKindLine(s: SourceRow): String {
    val base = str(when (s.kind) {
        SourceKind.LOCAL -> R.string.sources_kind_phone
        SourceKind.TIDAL -> R.string.sources_kind_streaming
        in SourceKind.SERVERS -> R.string.sources_kind_server
        in SourceKind.NETWORK -> R.string.sources_kind_network
        else -> R.string.sources_kind_cloud
    })
    val kind = kindName(s.kind)
    return if (s.kind == SourceKind.LOCAL || sourceTitle(s).contains(kind, ignoreCase = true)) base else "$base · $kind"
}

/** El avance de lo que se está leyendo, de 0 a 1; null si todavía no se sabe cuánto es. Tidal cuenta por partes: no da un total. */
internal fun progressOf(s: SourceRow, scan: ScanState?): Float? =
    if (s.kind != SourceKind.TIDAL && scan?.phase == ScanState.Phase.READING && scan.total > 0) scan.done.toFloat() / scan.total else null

/** El mismo avance en porcentaje, sin redondear hacia arriba, como en Inicio y en Library: 100 es que terminó. */
private fun percentOf(scan: ScanState) = scan.done * 100 / scan.total

@Composable
internal fun sourceStatus(s: SourceRow, scan: ScanState?, tidal: TidalState): SourceStatus {
    val progress = progressOf(s, scan)
    return when {
        needsReconnect(s, scan) -> SourceStatus(str(R.string.sources_sign_in_again), StatusTone.Bad, 2)
        scan?.running == true -> SourceStatus(
            if (progress != null) str(R.string.sources_updating_pct, percentOf(scan)) else str(R.string.sources_updating_short), StatusTone.Scan, 0)
        // La sesión de Tidal se cerró a mano: su música sigue en la biblioteca, sin sonar.
        signedOut(s, tidal) -> SourceStatus(str(R.string.sources_signed_out), StatusTone.Warn, 1)
        s.lastError != null || scan?.phase == ScanState.Phase.ERROR ->
            SourceStatus(if (s.lastScanAt > 0) str(R.string.sources_not_updated_since, ago(s.lastScanAt)) else str(R.string.sources_not_updated), StatusTone.Warn, 1)
        s.lastScanAt <= 0 -> SourceStatus(str(R.string.sources_never_updated), StatusTone.Warn, 0)
        else -> SourceStatus(updatedText(s), StatusTone.Ok, 0)
    }
}

private fun signedOut(s: SourceRow, tidal: TidalState) = s.kind == SourceKind.TIDAL && tidal.sourceId == s.id && !tidal.connected

/** «just now», «18 min ago», «3 h ago», «2 days ago». */
private fun ago(at: Long): String {
    val min = ((System.currentTimeMillis() - at) / 60_000L).coerceAtLeast(0).toInt()
    return when {
        min < 1 -> str(R.string.td_just_now)
        min < 60 -> str(R.string.td_min_ago, min)
        min < 48 * 60 -> str(R.string.td_h_ago, min / 60)
        else -> qty(R.plurals.days_ago, min / 1440)
    }
}

/** Una fuente al día: cuándo se actualizó. Un servidor que respondió hace menos de una hora, «Server reachable». */
@Composable
private fun updatedText(s: SourceRow): String {
    val min = (System.currentTimeMillis() - s.lastScanAt) / 60_000L
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(s.lastScanAt).atZone(zone)
    val locale = UiText.locale
    val today = LocalDate.now(zone)
    return when {
        s.kind in SourceKind.SERVERS && min < 60 -> str(R.string.sources_status_server)
        min < 1 -> str(R.string.sources_status_synced_now)
        min < 60 -> str(R.string.sources_status_synced_minutes, min.toInt())
        s.kind == SourceKind.TIDAL && min < 24 * 60 -> str(R.string.sources_status_synced_hours, (min / 60).toInt())
        at.toLocalDate() == today -> str(R.string.sources_status_updated_today,
            at.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a", locale)))
        else -> str(R.string.sources_status_updated,
            at.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (at.year == today.year) "dMMM" else "dMMMy"), locale)))
    }
}

/** ¿La fuente pide volver a iniciar sesión? */
internal fun needsReconnect(s: SourceRow, scan: ScanState?): Boolean {
    if (scan?.running == true) return false
    val text = (scan?.takeIf { it.phase == ScanState.Phase.ERROR }?.detail ?: s.lastError) ?: return false
    fun says(vararg words: String) = words.any { text.contains(it, ignoreCase = true) }
    return when (s.kind) {
        SourceKind.DROPBOX -> text == DropboxSource.RECONNECT
        SourceKind.TIDAL -> says("caducó", "expired")
        in SourceKind.SERVERS -> text == Servers.RECONNECT || says("clave", "password")
        in SourceKind.NETWORK -> says("clave", "huella", "password", "fingerprint")
        else -> false
    }
}

@Composable
internal fun SourcesPage(library: Library, onBack: () -> Unit, open: (SettingsPage) -> Unit, onSetup: () -> Unit) {
    // null: todavía no se leyó la biblioteca. Así no se ve por un instante «No music yet».
    val rows by remember { library.dao.sourceRows() }.collectAsState(null)
    val songs by remember { library.dao.trackCount() }.collectAsState(null)
    val shared by remember { library.dao.duplicateTrackCount() }.collectAsState(null)
    val scans by library.scans.collectAsState()
    val login by library.dropbox.state.collectAsState()
    val tidal by library.tidal.state.collectAsState()
    val sheets = LocalSheets.current
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? -> if (uri != null) library.addLocalFolder(uri) }

    fun connectDropbox() {
        val url = library.dropbox.begin(chooseAccount = rows.orEmpty().any { it.kind == SourceKind.DROPBOX })
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun add() = sheets.show {
        AddSourceSheet(tidal, onPhone = { sheets.close(); picker.launch(null) }, onDropbox = { sheets.close(); connectDropbox() },
            onOpen = { page -> sheets.close(); open(page) })
    }

    (login as? DropboxConnector.State.Choose)?.let { DropboxFolderDialog(library, it.account) }
    val title = str(R.string.you_sources_title)
    val list = rows
    val total = songs
    val sources = list.orEmpty()
    SubPage(title, onBack, modifier = Modifier.testTag("sources-list"), subtitleUnderHeader = true,
        subtitle = when {
            sources.isEmpty() || total == null -> ""
            // Con una sola fuente no hay nada en «más de una».
            sources.size == 1 -> qty(R.plurals.songs, total, thousands(total))
            else -> str(R.string.sources_header_counts, thousands(total), thousands(shared ?: 0))
        },
        action = if (sources.isEmpty()) null else {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton44(LineIcons.Refresh, str(R.string.sources_update_all), {
                        library.scanAll()
                        sheets.snack = Snack(str(R.string.sources_updating_all))
                    }, iconSize = 18.dp)
                    IconButton44(LineIcons.Plus, str(R.string.sources_add), ::add, filled = true)
                }
            }
        }) {
        if (list == null || total == null) {
            item(key = "loading") {
                Skeleton(Modifier.fillMaxWidth().height(202.dp), RoundedCornerShape(22.dp))
                SkeletonRows(4, Modifier.padding(top = 14.dp), gap = 14.dp, label = str(R.string.loading))
            }
            return@SubPage
        }
        if (login !is DropboxConnector.State.Idle && login !is DropboxConnector.State.Choose) item(key = "login") { DropboxLogin(login) { library.dropbox.reset() } }
        if (list.isEmpty()) {
            item(key = "empty") { EmptyLibrary(onAdd = ::add, onSetup = onSetup) }
            return@SubPage
        }
        // La que pide iniciar sesión y la que no se pudo actualizar, primero (D-163); el resto, de más a menos canciones.
        item(key = "sources") {
            val status = list.associate { it.id to sourceStatus(it, scans[it.id], tidal) }
            fun problem(s: SourceRow) = status.getValue(s.id).problem
            val names = sourceNames(list)
            val ordered = list.sortedWith(compareByDescending<SourceRow> { problem(it) }.thenByDescending { it.files })
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CloudCard(list, names, failed = list.filter { problem(it) == 1 }.mapTo(HashSet()) { it.id },
                    progress = list.mapNotNull { s -> progressOf(s, scans[s.id])?.let { s.id to it } }.toMap(), bestFirst = library.preferQuality)
                // Sin red fallan casi todas a la vez: un aviso por cada una taparía la lista, y el motivo está en su página.
                val failing = ordered.filter { problem(it) == 1 }
                val together = failing.size > 2
                if (together) Banner(str(R.string.sources_many_failed_body), title = str(R.string.sources_many_failed, failing.size), tone = BannerTone.Warn,
                    icon = LineIcons.Info, actionLabel = str(R.string.retry), onAction = { failing.forEach { library.scan(it.id) } })
                ordered.filter { problem(it) == 2 || problem(it) == 1 && !together }.forEach { s ->
                    SourceProblem(library, s, names.getValue(s.id), scans[s.id], tidal) {
                        if (s.kind == SourceKind.DROPBOX) connectDropbox() else reconnect(context, library, list, s, open)
                    }
                }
                UpdatingBanner(list.filter { scans[it.id]?.running == true }, names, scans)
                GlassGroup {
                    ordered.forEachIndexed { i, s ->
                        SourceListRow(names.getValue(s.id), s, status.getValue(s.id), first = i == 0) {
                            open(if (s.kind == SourceKind.TIDAL) SettingsPage.Tidal else SettingsPage.Source(s.id))
                        }
                    }
                }
                if (list.size <= 2) PrimaryButton(str(R.string.sources_add), ::add, icon = LineIcons.Plus, iconSize = 20.dp)
            }
        }
    }
}

/** El nombre de cada fuente; dos de Dropbox con la misma carpeta se distinguen por la cuenta. */
private fun sourceNames(list: List<SourceRow>): Map<Long, String> {
    val short = list.associate { it.id to sourceTitle(it) }
    return list.associate { s ->
        val same = s.kind == SourceKind.DROPBOX && s.label.isNullOrBlank() && short.values.count { it == short[s.id] } > 1
        s.id to if (same) "Dropbox · " + s.name.replace(" · /", " · ") else short.getValue(s.id)
    }
}

/** La nube de 260 y qué significan los cruces. */
@Composable
private fun CloudCard(list: List<SourceRow>, names: Map<Long, String>, failed: Set<Long>, progress: Map<Long, Float>, bestFirst: Boolean) {
    GlassCard(Modifier.fillMaxWidth()) {
        SourceCloud(list, Modifier.align(Alignment.CenterHorizontally).size(260.dp, 131.7.dp), failed, progress, large = true, name = { names[it.id].orEmpty() })
        // Con una sola fuente no hay cruces que explicar.
        if (list.size > 1) Text(str(R.string.sources_overlap_note) + " " + str(if (bestFirst) R.string.lib_best_first else R.string.lib_device_first),
            style = NbType.sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

/** Una fuente (`.li`): su punto (discontinuo si no se pudo actualizar), el nombre con cuántas canciones trae y su estado. */
@Composable
private fun SourceListRow(name: String, s: SourceRow, status: SourceStatus, first: Boolean, onClick: () -> Unit) {
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 56.dp else 55.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SourceDot(Nb.sourceColor(s), 12.dp, dashed = status.problem == 1)
        Column(Modifier.weight(1f)) {
            Row {
                Text(name, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).alignByBaseline())
                Text(" · " + thousands(s.files), style = NbType.secondary.tabular().copy(fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.alignByBaseline())
            }
            StatusLine(status.text, tone = status.tone, style = NbType.status.copy(fontSize = 12.5.sp), maxLines = 1)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

/** El punto de color de una fuente; [dashed], solo el borde (`1.5px dashed`). */
@Composable
private fun SourceDot(color: Color, size: Dp, dashed: Boolean = false) {
    val muted = Nb.muted
    Box(Modifier.size(size).then(if (!dashed) Modifier.background(color, CircleShape) else Modifier.drawBehind {
        val w = 1.5.dp.toPx()
        drawCircle(muted, (this.size.minDimension - w) / 2, Offset(this.size.width / 2, this.size.height / 2),
            style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.2.dp.toPx()))))
    }))
}

/** El aviso de una fuente con problemas: pide iniciar sesión («Reconnect») o no se pudo actualizar, con su motivo («Retry»). */
@Composable
internal fun SourceProblem(library: Library, s: SourceRow, name: String, scan: ScanState?, tidal: TidalState, onReconnect: () -> Unit) {
    val paused = if (s.files > 0) qty(R.plurals.you_songs_paused, s.files, thousands(s.files)) else str(R.string.sources_sign_in_body)
    val reason = (scan?.takeIf { it.phase == ScanState.Phase.ERROR }?.detail ?: s.lastError).orEmpty().lineSequence().first().trim()
    when {
        needsReconnect(s, scan) -> Banner(
            // Una carpeta de red dice por qué no deja entrar (la clave, o que la huella del servidor cambió).
            if (s.kind in SourceKind.NETWORK) sentence(reason) + " " + paused else paused,
            title = str(R.string.you_sign_in_again, name), tone = BannerTone.Bad, icon = LineIcons.Cloud,
            actionLabel = str(R.string.reconnect), onAction = onReconnect)
        signedOut(s, tidal) -> Banner(str(R.string.sources_signed_out_body), title = str(R.string.sources_x_signed_out, name),
            tone = BannerTone.Warn, icon = LineIcons.Info, actionLabel = str(R.string.reconnect), onAction = onReconnect)
        else -> {
            val elsewhere by remember(s.id) { library.dao.copiedElsewhere(s.id) }.collectAsState(0)
            Banner(listOfNotNull(sentence(reason).takeIf { it.isNotEmpty() },
                elsewhere.takeIf { it > 0 }?.let { qty(R.plurals.sources_other_copy, it, thousands(it)) }).joinToString(" "),
                title = str(R.string.status_needs_attention, name), tone = BannerTone.Warn, icon = LineIcons.Info,
                actionLabel = str(R.string.retry), onAction = { library.scan(s.id) })
        }
    }
}

private fun sentence(text: String) = if (text.isEmpty() || text.last() in ".!?…") text else "$text."

/** Lo que se está actualizando (`banner ok`): con una fuente, por dónde va; con varias, cuántas son. */
@Composable
internal fun UpdatingBanner(running: List<SourceRow>, names: Map<Long, String>, scans: Map<Long, ScanState>) {
    val s = running.firstOrNull() ?: return
    if (running.size > 1) {
        Banner(str(R.string.sources_updating_many_body), title = str(R.string.sources_updating_many, running.size), tone = BannerTone.Ok, icon = LineIcons.Refresh)
        return
    }
    val scan = scans[s.id] ?: return
    val pct = if (progressOf(s, scan) != null) " · ${percentOf(scan)}%" else ""
    Banner(scanText(s, scan), title = str(R.string.status_updating, names[s.id].orEmpty()) + pct, tone = BannerTone.Ok, icon = LineIcons.Refresh)
}

/** Por dónde va lo que se está leyendo. */
internal fun scanText(s: SourceRow, scan: ScanState): String = when {
    // Tidal va por partes y cada una dice cuál es: «albums», «playlist Viaje».
    s.kind == SourceKind.TIDAL -> scan.detail.removePrefix("Tidal: ").replaceFirstChar { it.uppercase() } +
        (if (scan.total > 0 && scan.done > 0) " · ${thousands(scan.done)} / ${thousands(scan.total)}" else "")
    scan.phase == ScanState.Phase.LISTING -> if (scan.done > 0) qty(R.plurals.sources_found, scan.done, thousands(scan.done)) else str(R.string.sources_looking)
    scan.detail == "Portadas" -> str(R.string.sources_reading_covers, thousands(scan.done), thousands(scan.total))
    scan.total > 0 -> str(R.string.sources_reading, thousands(scan.done), thousands(scan.total))
    else -> str(R.string.sources_looking)
}

/** La conexión con Dropbox en curso: esperando al navegador, conectando o lo que falló. */
@Composable
internal fun DropboxLogin(login: DropboxConnector.State, onReset: () -> Unit) = when (login) {
    DropboxConnector.State.Waiting -> Banner(str(R.string.sources_dropbox_waiting), tone = BannerTone.Ok, icon = LineIcons.Cloud,
        actionLabel = str(R.string.cancel), onAction = onReset)
    DropboxConnector.State.Working -> Banner(str(R.string.sources_dropbox_connecting), tone = BannerTone.Ok, icon = LineIcons.Refresh)
    is DropboxConnector.State.Failed -> Banner(login.message, tone = BannerTone.Bad, icon = LineIcons.Cloud, actionLabel = str(R.string.dismiss_notice), onAction = onReset)
    else -> Unit
}

/** La hoja «Add a source»: qué se puede conectar. Tidal no sale si ya está conectado. */
@Composable
internal fun AddSourceSheet(tidal: TidalState, onPhone: () -> Unit, onDropbox: () -> Unit, onOpen: (SettingsPage) -> Unit) {
    SheetTitle(str(R.string.sources_add))
    SheetText(str(R.string.sources_add_intro))
    AddSourceRow(LineIcons.Phone, str(R.string.sources_kind_phone), str(R.string.sources_add_phone_short), onPhone)
    AddSourceRow(LineIcons.Cloud, "Dropbox", str(R.string.sources_add_dropbox_short), onDropbox)
    AddSourceRow(LineIcons.Server, str(R.string.sources_add_server), str(R.string.sources_add_server_short)) { onOpen(SettingsPage.ConnectServer()) }
    AddSourceRow(LineIcons.Folder, str(R.string.network_folder), str(R.string.sources_add_network_short)) { onOpen(SettingsPage.AddNetwork()) }
    if (!tidal.connected) AddSourceRow(LineIcons.Playing, "Tidal", str(if (tidal.available) R.string.sources_add_tidal_short else R.string.sources_add_tidal_unset)) {
        onOpen(if (tidal.available) SettingsPage.TidalLogin else SettingsPage.Tidal)
    }
}

@Composable
private fun AddSourceRow(icon: ImageVector, title: String, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowIcon(icon, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            Text(note, style = NbType.secondary)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------- la página de una fuente

/** Una fuente: cuántas canciones trae y cómo está, su nombre, cómo se organiza (D-122), dónde está, probarla y quitarla. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourcePage(library: Library, id: Long, onBack: () -> Unit, open: (SettingsPage) -> Unit = {}) {
    // El Flow no se comparte entre colectores: la hoja abierta y la página leen cada una lo último.
    val rows by remember { library.dao.sourceRows() }.collectAsState(null)
    val scans by library.scans.collectAsState()
    val tidal by library.tidal.state.collectAsState()
    val regrouping by library.regrouping.collectAsState()
    val context = LocalContext.current
    val sheets = LocalSheets.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    val s = rows?.firstOrNull { it.id == id }
    if (rows != null && s == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val status = s?.let { sourceStatus(it, scans[it.id], tidal) }
    SubPage(s?.let(::sourceTitle).orEmpty(), onBack, subtitle = s?.let(::sourceKindLine).orEmpty(), subtitleUnderHeader = true) {
        if (s == null || status == null) return@SubPage
        val name = sourceTitle(s)
        val scan = scans[s.id]
        val running = scan?.running == true
        item(key = "status") { SourceCard(s, status) }
        if (running) item(key = "updating") { UpdatingBanner(listOf(s), mapOf(s.id to name), scans) }
        else if (status.problem > 0) item(key = "problem") {
            SourceProblem(library, s, name, scan, tidal) { reconnect(context, library, rows.orEmpty(), s, open) }
        }
        item(key = "options") {
            GlassGroup {
                SettingRow(str(R.string.name), name, first = true) { sheets.show { NameSheet(library, s) } }
                // Un servidor ordena su música y da sus portadas.
                if (s.kind !in SourceKind.SERVERS) {
                    SettingRow(str(R.string.sources_organize), if (regrouping) str(R.string.lib_regrouping) else str(if (s.organizeBy == Organize.FOLDERS) R.string.folders else R.string.tags),
                        enabled = !regrouping) { sheets.show { OrganizeSheet(library, s) } }
                    SettingRow(str(R.string.sources_cover_art), str(if (s.coverFrom == Cover.EMBEDDED) R.string.sources_cover_embedded_first else R.string.sources_cover_folder_first),
                        enabled = !running) { sheets.show { CoverSheet(library, s) } }
                }
                SettingRow(str(if (s.kind == SourceKind.LOCAL) R.string.folder else R.string.source_location), locationOf(s)) { sheets.show { LocationSheet(s) } }
                if (s.kind in SourceKind.SERVERS || s.kind in SourceKind.NETWORK) SettingRow(str(R.string.sources_change_login)) {
                    open(if (s.kind in SourceKind.SERVERS) SettingsPage.ConnectServer(s.id) else SettingsPage.AddNetwork(s.id))
                }
            }
        }
        if (s.kind in SourceKind.SERVERS) item(key = "server") { Text(str(R.string.sources_server_note), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
        item(key = "actions") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (running) SecondaryButton(str(R.string.cancel), { library.cancel(s.id) }, icon = LineIcons.Close)
                else SecondaryButton(str(R.string.source_update_now), { library.scan(s.id) }, icon = LineIcons.Refresh)
                if (s.kind in SourceKind.SERVERS || s.kind in SourceKind.NETWORK) SecondaryButton(str(if (testing) R.string.srv_testing else R.string.sources_test), {
                    testing = true
                    scope.launch {
                        val result = try {
                            library.testConnection(s.id)
                            str(R.string.sources_test_ok)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // El aviso de «vuelve a iniciar sesión» de la biblioteca está siempre en español: es una marca, no un texto.
                            if (e.message == Servers.RECONNECT) str(R.string.you_sign_in_again, name) else connectError(e)
                        }
                        testing = false
                        sheets.snack = Snack(result)
                    }
                }, enabled = !testing)
            }
        }
        item(key = "remove") {
            RemoveSource(name, str(R.string.sources_remove_body, name)) { library.remove(s.id) }
        }
    }
}

/** La tarjeta de arriba: el punto de 14, cuántas canciones y el estado. */
@Composable
internal fun SourceCard(s: SourceRow, status: SourceStatus) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SourceDot(Nb.sourceColor(s), 14.dp, dashed = status.problem == 1)
            Column(Modifier.weight(1f)) {
                Text(qty(R.plurals.songs, s.files, thousands(s.files)), style = NbType.optionTitle.tabular(), color = Nb.ink)
                Text(status.text, style = NbType.sub.tabular())
            }
        }
    }
}

/** «Remove NAS» en rojo: pregunta en una hoja, con lo que pasa. */
@Composable
internal fun RemoveSource(name: String, body: String, onRemove: () -> Unit) {
    val sheets = LocalSheets.current
    TextLink(str(R.string.sources_remove_x, name), {
        sheets.show {
            ConfirmSheet(str(R.string.sources_remove_ask, name), body, str(R.string.sources_remove_x, name)) {
                onRemove()
                sheets.snack = Snack(str(R.string.sources_removing, name))
            }
        }
    }, color = Nb.danger)
}

/** El nombre de una fuente en toda la app; vacío, el suyo. */
@Composable
internal fun NameSheet(library: Library, s: SourceRow) {
    val sheets = LocalSheets.current
    val own = remember(s) { sourceTitle(s.copy(label = null)) }
    fun save(name: String) {
        library.setLabel(s.id, name.trim().takeIf { it.isNotEmpty() && it != own })
        sheets.close()
    }
    SheetTitle(str(R.string.name))
    RenameField(sourceTitle(s), str(R.string.name), str(R.string.sources_name_body), onSave = ::save, onCancel = sheets::close)
    if (!s.label.isNullOrBlank()) SheetOption(str(R.string.restore_original), { save("") }, LineIcons.Refresh, description = own)
}

/** Por etiquetas o por carpetas (D-122), con una canción suya de ejemplo. Queda abierta para ver el cambio. */
@Composable
private fun OrganizeSheet(library: Library, s: SourceRow) {
    val regrouping by library.regrouping.collectAsState()
    val sample by remember(s.id) { library.dao.sampleInstance(s.id) }.collectAsState(null)
    val folders by remember(s.id) { library.dao.sourceRows().map { l -> (l.firstOrNull { it.id == s.id } ?: s).organizeBy == Organize.FOLDERS } }
        .collectAsState(s.organizeBy == Organize.FOLDERS)
    SheetTitle(str(R.string.sources_organize))
    SheetText(str(R.string.sources_organize_body))
    Choices(listOf(Choice(str(R.string.tags), str(R.string.sources_by_tags_note)), Choice(str(R.string.folders), str(R.string.sources_by_folders_note))), if (folders) 1 else 0) {
        if (!regrouping) library.setOrganizeBy(s.id, if (it == 1) Organize.FOLDERS else Organize.TAGS)
    }
    sample?.let { OrganizeExample(it, folders) }
    SheetText(str(if (regrouping) R.string.lib_regrouping else R.string.sources_options_note))
}

/** Un archivo real de la fuente: qué artista, álbum y título le tocan en cada modo. */
@Composable
private fun OrganizeExample(i: InstanceEntity, byFolders: Boolean) {
    val v = if (byFolders) app.nimbeat.library.Librarian.fromFoldersOf(i) else i
    GlassCard(Modifier.fillMaxWidth()) {
        Text(i.path, style = NbType.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
        listOf(str(R.string.artist) to v.albumArtist.ifBlank { v.artist }, str(R.string.album) to v.album,
            str(R.string.title) to (if (v.number > 0) "${v.number}. " else "") + v.title).forEach { (label, value) ->
            Row {
                Text(label, style = NbType.sub, modifier = Modifier.width(72.dp))
                Text(value.ifBlank { "—" }, style = NbType.sub, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CoverSheet(library: Library, s: SourceRow) {
    ChoiceSheet(str(R.string.sources_cover_art), listOf(Choice(str(R.string.sources_cover_folder), str(R.string.sources_cover_folder_note)),
        Choice(str(R.string.sources_cover_embedded), str(R.string.sources_cover_embedded_note))),
        if (s.coverFrom == Cover.EMBEDDED) 1 else 0, str(R.string.sources_cover_body)) { library.setCoverFrom(s.id, if (it == 1) Cover.EMBEDDED else Cover.FOLDER) }
}

/** Cuenta y carpeta de la fuente; la raíz de Dropbox no tiene nombre propio. */
internal fun locationOf(s: SourceRow): String = sourceDetail(s).let { if (s.kind == SourceKind.DROPBOX && s.root.isEmpty()) listOf(it, "/").filter { p -> p.isNotBlank() }.joinToString(" · ") else it }

/** Dónde está la fuente, entero (en la fila puede quedar cortado) y con qué usuario entra. */
@Composable
private fun LocationSheet(s: SourceRow) {
    SheetTitle(str(if (s.kind == SourceKind.LOCAL) R.string.folder else R.string.source_location))
    SheetText(locationOf(s))
    // En Plex la cuenta es un identificador interno.
    if (s.account.isNotBlank() && (s.kind in SourceKind.NETWORK || s.kind in SourceKind.SERVERS && s.kind != SourceKind.PLEX)) SheetFact(str(R.string.srv_user), s.account)
}
