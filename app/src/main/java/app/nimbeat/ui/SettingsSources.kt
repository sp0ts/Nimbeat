package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.Cover
import app.nimbeat.library.db.Organize
import app.nimbeat.library.db.OfflineUsage
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.dropbox.DropboxAccount
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.dropbox.DropboxFolderListing
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.ScanState

/** Cuerpo de un submenú con su cabecera y el relleno de la maqueta. */
@Composable
internal fun SubPage(
    title: String, onBack: () -> Unit, step: String? = null, stepColor: androidx.compose.ui.graphics.Color = Nb.accent,
    subtitle: String? = null, subtitleUnderHeader: Boolean = false, state: androidx.compose.foundation.lazy.LazyListState? = null,
    action: (@Composable () -> Unit)? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(), state = state ?: androidx.compose.foundation.lazy.rememberLazyListState(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(start = 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    app.nimbeat.ui.components.IconButton44(LineIcons.Back, str(R.string.back), onBack)
                    Spacer(Modifier.width(8.dp))
                    Text(title, fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = Nb.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    action?.invoke()
                }
                Text(if (subtitleUnderHeader && subtitle != null) subtitle else str(R.string.settings_breadcrumb), fontSize = 13.sp, color = Nb.muted,
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp))
            }
        }
        content()
    }
}

// ---------------------------------------------------------------- 01 Fuentes y cuentas

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SourcesPage(library: Library, onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val totalSongs by remember { library.dao.trackCount() }.collectAsState(0)
    val duplicated by remember { library.dao.duplicateTrackCount() }.collectAsState(0)
    val scans by library.scans.collectAsState()
    val login by library.dropbox.state.collectAsState()
    var addOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) library.addLocalFolder(uri)
    }
    val connectDropbox = {
        val url = library.dropbox.begin(chooseAccount = sources.any { it.kind == SourceKind.DROPBOX })
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        Unit
    }
    // Problemas primero (D-163, Y-1): una fuente con error o que pide reconectar sube a su propia sección.
    val trouble = sources.filter { s -> needsReconnect(s, scans[s.id]) || (scans[s.id]?.running != true &&
        (scans[s.id]?.phase == ScanState.Phase.ERROR || (scans[s.id] == null && s.lastError != null))) }
    val rest = sources - trouble.toSet()
    val local = rest.filter { it.kind == SourceKind.LOCAL }
    val own = rest.filter { it.kind in SourceKind.SERVERS || it.kind in SourceKind.NETWORK }
    val cloud = rest.filter { it.kind != SourceKind.LOCAL && it !in own }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tidal by library.tidal.state.collectAsState()
    val optionsOf = { s: SourceRow -> if (s.kind == SourceKind.TIDAL) SettingsPage.Tidal else SettingsPage.Source(s.id) }
    val reconnect = { s: SourceRow ->
        when (s.kind) {
            SourceKind.TIDAL -> open(SettingsPage.TidalLogin)
            in SourceKind.SERVERS -> open(SettingsPage.ConnectServer(s.id))
            in SourceKind.NETWORK -> open(SettingsPage.AddNetwork(s.id))
            else -> connectDropbox()
        }
    }
    // "+" fijo en la cabecera (D-163, Y-4): lleva a las formas de agregar, que siguen al final de la lista.
    SubPage(str(R.string.you_sources_title), onBack,
        subtitle = str(R.string.sources_header_counts, thousands(totalSongs), thousands(duplicated)),
        subtitleUnderHeader = true,
        state = list, action = { app.nimbeat.ui.components.IconButton44(LineIcons.Plus, str(R.string.sources_add), { addOpen = true }) }) {
        if (sources.isNotEmpty()) item(key = "cloud") {
            NbCard(padding = 12.dp, spacing = 2.dp) {
                app.nimbeat.ui.SourceCloud(sources, Modifier.fillMaxWidth().height(116.dp))
                Text(str(R.string.sources_overlap_note), fontSize = 12.sp, color = Nb.soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        if (trouble.isNotEmpty()) item { SectionLabel(str(R.string.sources_attention), Modifier.padding(top = 0.dp)) }
        trouble.forEach { s -> item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = { reconnect(s) }) } }
        if (local.isNotEmpty()) item { SectionLabel(str(R.string.sources_on_phone), Modifier.padding(top = 0.dp)) }
        local.forEach { s -> item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = connectDropbox) } }
        if (cloud.isNotEmpty()) item { SectionLabel(str(R.string.sources_cloud), Modifier.padding(top = 0.dp)) }
        (cloud + own).forEachIndexed { i, s ->
            if (i == cloud.size) item { SectionLabel(str(R.string.sources_servers), Modifier.padding(top = 0.dp)) }
            item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = { reconnect(s) }) }
        }
        item {
            when (val l = login) {
                DropboxConnector.State.Waiting -> NbCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(str(R.string.sources_dropbox_waiting), color = Nb.soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextAction(str(R.string.cancel), { library.dropbox.reset() })
                    }
                }
                DropboxConnector.State.Working -> NbCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Nb.accent, strokeWidth = 2.dp)
                        Text(str(R.string.sources_dropbox_connecting), color = Nb.soft, fontSize = 13.sp)
                    }
                }
                is DropboxConnector.State.Failed -> Banner(l.message)
                is DropboxConnector.State.Choose -> DropboxFolderDialog(library, l.account)
                DropboxConnector.State.Idle -> Unit
            }
        }
    }
    if (addOpen) androidx.compose.material3.ModalBottomSheet(onDismissRequest = { addOpen = false }, containerColor = Nb.sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(str(R.string.sources_add), style = NbType.cardTitle, color = Nb.text)
            TextAction(str(R.string.cancel), { addOpen = false })
            Text(str(R.string.sources_kinds_note), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(bottom = 6.dp))
            app.nimbeat.ui.components.ListRow(str(R.string.sources_add_folder), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Phone) },
                trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                onClick = { addOpen = false; picker.launch(null) })
            app.nimbeat.ui.components.GroupDivider()
            app.nimbeat.ui.components.ListRow(str(R.string.play_start_dropbox), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Cloud) },
                trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                onClick = { addOpen = false; connectDropbox() })
            app.nimbeat.ui.components.GroupDivider()
            app.nimbeat.ui.components.ListRow(str(R.string.sources_connect_server), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Server) },
                trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                onClick = { addOpen = false; open(SettingsPage.ConnectServer()) })
            app.nimbeat.ui.components.GroupDivider()
            app.nimbeat.ui.components.ListRow(str(R.string.sources_add_network), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Folder) },
                trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                onClick = { addOpen = false; open(SettingsPage.AddNetwork()) })
            if (tidal.available && !tidal.connected) {
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.sources_connect_tidal), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Tidal) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { addOpen = false; open(SettingsPage.TidalLogin) })
            }
            if (login is DropboxConnector.State.Failed) TextAction(str(R.string.dismiss_notice), { library.dropbox.reset() })
            if (sources.size > 1) TextAction(str(R.string.sources_refresh_all), { library.scanAll() })
        }
    }
}


private fun scanStatus(s: SourceRow, scan: ScanState?): String = when (scan?.phase) {
    ScanState.Phase.LISTING -> str(R.string.scan_listing, scan.done)
    ScanState.Phase.READING -> str(R.string.scan_reading, scan.done, scan.total)
    ScanState.Phase.DONE -> if (scan.total > 0) str(R.string.scan_done_read, scan.detail, scan.total) else str(R.string.scan_done_nothing, scan.detail)
    ScanState.Phase.CANCELLED, ScanState.Phase.ERROR -> scan.detail
    null -> (if (hasNoFolders(s.kind)) qty(R.plurals.songs, s.files, thousands(s.files)) else qty(R.plurals.files, s.files, thousands(s.files))) +
        (s.lastError?.let { str(R.string.scan_last_error, it) } ?: "")
}

private fun sourceTitle(s: SourceRow) = when (s.kind) {
    SourceKind.LOCAL -> s.name
    SourceKind.TIDAL -> "Tidal"
    SourceKind.DROPBOX -> "Dropbox · ${s.name}"
    else -> libraryName(s)
}

@Composable
private fun SourceCard(library: Library, s: SourceRow, scan: ScanState?, onOptions: () -> Unit, onReconnect: () -> Unit) {
    NbCard(spacing = 6.dp) {
        SourceHeading(s)
        ScanLines(s, scan)
        Actions {
            if (scan?.running == true) TextAction(str(R.string.cancel), { library.cancel(s.id) }) else TextAction(str(R.string.refresh), { library.scan(s.id) })
            TextAction(str(R.string.options), onOptions)
            if (needsReconnect(s, scan)) TextAction(str(R.string.reconnect), onReconnect)
        }
    }
}

private fun needsReconnect(s: SourceRow, scan: ScanState?) = scan?.running != true && when (s.kind) {
    SourceKind.DROPBOX -> s.lastError == DropboxSource.RECONNECT || scan?.detail == DropboxSource.RECONNECT
    SourceKind.TIDAL -> (scan?.detail ?: s.lastError)?.let { it.contains("caducó") || it.contains("expired") } == true
    in SourceKind.SERVERS -> (scan?.detail ?: s.lastError) == app.nimbeat.library.server.Servers.RECONNECT ||
        (scan?.phase == ScanState.Phase.ERROR || s.lastError != null) && (scan?.detail ?: s.lastError).orEmpty().let { it.contains("clave", true) || it.contains("password", true) }
    in SourceKind.NETWORK -> (scan?.phase == ScanState.Phase.ERROR || s.lastError != null) &&
        (scan?.detail ?: s.lastError).orEmpty().let { it.contains("clave", true) || it.contains("huella", true) }
    else -> false
}

@Composable
private fun SourceHeading(s: SourceRow) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(kindIcon(s.kind), null, tint = Nb.sourceColor(s), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(sourceTitle(s), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when (s.kind) {
                SourceKind.LOCAL -> str(R.string.play_start_folder); SourceKind.TIDAL -> str(R.string.sources_tidal_account)
                in SourceKind.SERVERS -> s.root.substringAfter("://") + (if (s.account.isNotEmpty() && s.kind != SourceKind.PLEX) " · ${s.account}" else "")
                in SourceKind.NETWORK -> s.root + (if (s.account.isNotEmpty()) " · ${s.account}" else "")
                else -> s.root.ifEmpty { "/" }
            },
                fontFamily = Mono, fontSize = 11.sp, color = Nb.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ScanLines(s: SourceRow, scan: ScanState?) {
    Text(scanStatus(s, scan), fontSize = 13.sp, color = if (scan?.phase == ScanState.Phase.ERROR) Nb.warn else Nb.soft)
    if (scan?.phase == ScanState.Phase.READING && scan.total > 0) {
        ThinProgress(scan.done.toFloat() / scan.total, color = Nb.sourceColor(s))
        Text(str(R.string.sources_scan_note), fontSize = 12.sp, color = Nb.muted)
    } else if (scan?.running == true) ThinProgress(null, color = Nb.sourceColor(s))
}

/** 01 › una fuente: su estado, cómo se organiza (D-122) y quitarla. */
@Composable
internal fun SourcePage(library: Library, id: Long, onBack: () -> Unit, open: (SettingsPage) -> Unit = {}) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val scans by library.scans.collectAsState()
    val regrouping by library.regrouping.collectAsState()
    val sample by remember(id) { library.dao.sampleInstance(id) }.collectAsState(null)
    var confirm by remember { mutableStateOf(false) }
    val s = sources?.firstOrNull { it.id == id }
    if (sources != null && s == null) {   // se quitó: vuelve a la lista
        androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
        return
    }
    SubPage(when { s == null -> ""; s.kind == SourceKind.LOCAL -> str(R.string.folder); s.kind in SourceKind.NETWORK -> str(R.string.network_folder); else -> kindName(s.kind) },
        onBack, step = "01", stepColor = s?.let { Nb.sourceColor(it) } ?: Nb.accent) {
        if (s == null) return@SubPage
        val scan = scans[s.id]
        item {
            NbCard(spacing = 6.dp) {
                SourceHeading(s)
                ScanLines(s, scan)
                Actions {
                    if (scan?.running == true) TextAction(str(R.string.cancel), { library.cancel(s.id) }) else TextAction(str(R.string.refresh), { library.scan(s.id) })
                    if (s.kind in SourceKind.SERVERS) TextAction(str(R.string.sources_change_login), { open(SettingsPage.ConnectServer(s.id)) }, color = Nb.soft)
                    if (s.kind in SourceKind.NETWORK) TextAction(str(R.string.sources_change_login), { open(SettingsPage.AddNetwork(s.id)) }, color = Nb.soft)
                }
            }
        }
        if (s.kind in SourceKind.SERVERS) item {
            Text(str(R.string.sources_server_note),
                fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
        if (s.kind !in SourceKind.SERVERS) item {
            Text(str(R.string.sources_options_note),
                fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
        item(key = "name" + s.id) {
            var name by remember(s.id) { mutableStateOf(s.label.orEmpty()) }
            OptionCard(str(R.string.name), str(R.string.sources_name_body)) {
                NbTextField(name, { name = it.take(40) }, libraryName(s.copy(label = null)))
                Actions {
                    TextAction(str(R.string.save), { library.setLabel(s.id, name.trim().ifEmpty { null }) }, enabled = name.trim() != s.label.orEmpty())
                    if (s.label != null) TextAction(str(R.string.restore_original), { name = ""; library.setLabel(s.id, null) }, color = Nb.muted)
                }
            }
        }
        if (s.kind !in SourceKind.SERVERS) item {
            val byFolders = s.organizeBy == Organize.FOLDERS
            OptionCard(str(R.string.sources_organize), str(R.string.sources_organize_body)) {
                Segmented(listOf(str(R.string.tags), str(R.string.folders)), if (byFolders) 1 else 0,
                    { library.setOrganizeBy(s.id, if (it == 1) Organize.FOLDERS else Organize.TAGS) }, enabled = !regrouping)
                OptionNote(if (byFolders) str(R.string.sources_by_folders_note)
                           else str(R.string.sources_by_tags_note))
                sample?.let { i -> OrganizeExample(i, byFolders) }
            }
        }
        if (s.kind !in SourceKind.SERVERS) item {
            val embedded = s.coverFrom == Cover.EMBEDDED
            OptionCard(str(R.string.cover), str(R.string.sources_cover_body)) {
                Segmented(listOf(str(R.string.sources_cover_folder), str(R.string.sources_cover_embedded)), if (embedded) 1 else 0,
                    { library.setCoverFrom(s.id, if (it == 1) Cover.EMBEDDED else Cover.FOLDER) }, enabled = scan?.running != true)
                OptionNote(if (embedded) str(R.string.sources_cover_embedded_note)
                           else str(R.string.sources_cover_folder_note))
            }
        }
        item {
            Column(Modifier.padding(top = 6.dp)) {
                Actions {
                    TextAction(if (confirm) str(R.string.confirm_remove) else str(R.string.sources_remove), { if (confirm) library.remove(s.id) else confirm = true }, color = Nb.danger)
                    if (confirm) TextAction(str(R.string.no), { confirm = false })
                }
                Text(str(R.string.sources_remove_note),
                    fontSize = 12.sp, lineHeight = 18.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

/** Elegir la carpeta de música dentro de Dropbox, navegando desde la raíz. */
@Composable
private fun DropboxFolderDialog(library: Library, account: DropboxAccount) {
    var path by rememberSaveable { mutableStateOf("") }
    val listing by produceState<Result<DropboxFolderListing>?>(null, path) {
        value = null
        value = runCatching { library.dropboxFolders(account.accountId, path) }
    }
    AlertDialog(
        onDismissRequest = { library.cancelDropbox(account.accountId) },
        containerColor = Nb.surface,
        title = { Text(str(R.string.sources_music_folder), color = Nb.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(account.displayName + " · " + account.email, color = Nb.muted, fontSize = 12.sp)
                Text(path.ifEmpty { str(R.string.sources_dropbox_root) }, fontFamily = Mono, fontWeight = FontWeight.Bold, color = Nb.text, fontSize = 13.sp)
                val r = listing
                when {
                    r == null -> CircularProgressIndicator(Modifier.size(24.dp), color = Nb.accent)
                    r.isFailure -> Text(str(R.string.sources_folder_unreadable, r.exceptionOrNull()?.message.orEmpty()), color = Nb.warn, fontSize = 13.sp)
                    else -> {
                        val l = r.getOrThrow()
                        if (l.audioFiles > 0) Text(qty(R.plurals.sources_songs_here, l.audioFiles), color = Nb.muted, fontSize = 12.sp)
                        LazyColumn(Modifier.height(300.dp)) {
                            if (path.isNotEmpty()) item {
                                Text(str(R.string.sources_up), color = Nb.accent, modifier = Modifier.fillMaxWidth()
                                    .clickable { path = path.substringBeforeLast('/', "") }.padding(vertical = 10.dp))
                            }
                            items(l.folders.size) { i ->
                                val f = l.folders[i]
                                Row(Modifier.fillMaxWidth().clickable { path = f.path }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(LineIcons.Folder, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                                    Text(f.name, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (l.folders.isEmpty()) item { Text(str(R.string.sources_no_subfolders), color = Nb.muted, fontSize = 13.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { library.addDropbox(account, path) }) { Text(str(R.string.sources_use_folder), color = Nb.accent) } },
        dismissButton = { TextButton(onClick = { library.cancelDropbox(account.accountId) }) { Text(str(R.string.cancel), color = Nb.soft) } },
    )
}

// ---------------------------------------------------------------- 03 Almacenamiento

private val CACHE_OPTIONS = listOf(1024L, 2048L, 5120L, 10240L)

@Composable
internal fun StoragePage(library: Library, onBack: () -> Unit) {
    val usage by remember { library.dao.offlineUsage() }.collectAsState(OfflineUsage(0, 0))
    val dl by library.downloads.state.collectAsState()
    var limit by remember { mutableStateOf(library.streamCacheLimitMb) }
    var refresh by remember { mutableIntStateOf(0) }
    val used by produceState(0L, refresh, dl.done, limit) { value = library.streamCacheUsed() }
    val byQuality by remember { library.dao.offlineByQuality() }.collectAsState(emptyList())
    var quality by remember { mutableStateOf(library.downloadQuality) }
    var convertAsk by remember { mutableStateOf<app.nimbeat.library.DownloadQuality?>(null) }
    SubPage(str(R.string.storage_title), onBack, step = "03", subtitle = str(R.string.storage_subtitle)) {
        item {
            OptionCard(str(R.string.storage_quality), str(R.string.storage_quality_body)) {
                val all = app.nimbeat.library.DownloadQuality.entries
                Segmented(all.map { it.uiLabel }, all.indexOf(quality), { i -> quality = all[i]; library.downloadQuality = quality })
                OptionNote(quality.uiDetail + when (quality) {
                    app.nimbeat.library.DownloadQuality.MAX -> "."
                    app.nimbeat.library.DownloadQuality.MID -> str(R.string.storage_mid_note)
                    app.nimbeat.library.DownloadQuality.LOW -> str(R.string.storage_low_note)
                })
                Text(str(R.string.storage_convert_note), fontSize = 12.sp, color = Nb.muted)
            }
        }
        item {
            OptionCard(str(R.string.offline), str(R.string.storage_offline_body)) {
                Text(qty(R.plurals.songs, usage.files, thousands(usage.files)) + " · " + bytes(usage.bytes), fontFamily = Mono, fontSize = 13.sp, color = Nb.text)
                // Cuánto hay de cada calidad (lo de antes de la dev40 es el original).
                val groups = byQuality.groupBy { app.nimbeat.library.DownloadQuality.of(it.quality) }
                if (groups.size > 1 || groups.keys.any { it != app.nimbeat.library.DownloadQuality.MAX }) app.nimbeat.library.DownloadQuality.entries.forEach { q ->
                    val g = groups[q] ?: return@forEach
                    Row {
                        Text(q.uiLabel, fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                        Text("${g.sumOf { it.files }} · ${bytes(g.sumOf { it.bytes })}", fontFamily = Mono, fontSize = 12.sp, color = Nb.text)
                    }
                }
                val others = byQuality.filter { app.nimbeat.library.DownloadQuality.of(it.quality) != quality }.sumOf { it.files }
                if (others > 0) Actions { TextAction(str(R.string.storage_convert_to, quality.uiLabel), { convertAsk = quality }) }
                if (dl.active) {
                    Text(str(R.string.storage_downloading, dl.current.orEmpty(), dl.queued), color = Nb.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ThinProgress(null)
                }
                if (dl.failed > 0) Text(str(R.string.storage_failed, dl.failed, dl.lastError.orEmpty()), color = Nb.warn, fontSize = 12.sp)
            }
        }
        item {
            OptionCard(str(R.string.storage_cache), str(R.string.storage_cache_body)) {
                Row {
                    Text(str(R.string.used), fontSize = 13.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                    Text(str(R.string.storage_used_of, bytes(used), limit / 1024), fontFamily = Mono, fontSize = 12.sp, color = Nb.text)
                }
                ThinProgress(if (limit > 0) used.toFloat() / (limit shl 20) else 0f)
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.limit), fontSize = 12.sp, color = Nb.muted)
                Segmented(CACHE_OPTIONS.map { "${it / 1024} GB" }, CACHE_OPTIONS.indexOf(limit).coerceAtLeast(0), { i ->
                    limit = CACHE_OPTIONS[i]; library.streamCacheLimitMb = limit; refresh++
                })
                Actions { TextAction(str(R.string.storage_clear_cache), { library.clearStreamCache(); refresh++ }) }
            }
        }
        item {
            OptionCard(str(R.string.storage_wifi_only), str(R.string.storage_wifi_only_body), soon = str(R.string.later_soon)) {}
        }
    }
    convertAsk?.let { q ->
        val others = byQuality.filter { app.nimbeat.library.DownloadQuality.of(it.quality) != q }.sumOf { it.files }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { convertAsk = null }, containerColor = Nb.surface,
            title = { Text(str(R.string.storage_convert_title, q.uiLabel), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(buildString {
                    append(str(R.string.storage_convert_redo, thousands(others), q.uiLabel))
                    append(str(if (q == app.nimbeat.library.DownloadQuality.MAX) R.string.storage_convert_max else R.string.storage_convert_local))
                    append(" ")
                    append(str(R.string.storage_convert_meanwhile))
                }, color = Nb.soft, fontSize = 14.sp, lineHeight = 20.sp)
            },
            confirmButton = { TextAction(str(R.string.convert), { library.downloads.convertAll(q); convertAsk = null }) },
            dismissButton = { TextAction(str(R.string.cancel), { convertAsk = null }, color = Nb.muted) },
        )
    }
}

/** Un archivo real de la fuente: qué sale de la ruta y qué de las etiquetas en cada modo (D-122). */
@Composable
private fun OrganizeExample(i: app.nimbeat.library.db.InstanceEntity, byFolders: Boolean) {
    val v = if (byFolders) app.nimbeat.library.Librarian.fromFoldersOf(i) else i
    Column(Modifier.fillMaxWidth().background(Nb.bg, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(i.path, fontFamily = Mono, fontSize = 11.sp, color = Nb.muted, maxLines = 2)
        listOf(str(R.string.artist) to v.albumArtist.ifBlank { v.artist }, str(R.string.album) to v.album, str(R.string.title) to (if (v.number > 0) "${v.number}. " else "") + v.title).forEach { (k, value) ->
            Row {
                Text(k, fontSize = 12.sp, color = Nb.soft, modifier = Modifier.width(64.dp))
                Text(value.ifBlank { "—" }, fontSize = 12.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
