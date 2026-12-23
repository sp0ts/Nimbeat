package app.nimbeat.ui

import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.R

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.DownloadQuality
import app.nimbeat.library.DownloadState
import app.nimbeat.library.Library
import app.nimbeat.library.db.OfflineUsage
import app.nimbeat.library.dropbox.DropboxAccount
import androidx.compose.ui.layout.layout
import app.nimbeat.library.dropbox.DropboxFolderListing

/** Cuerpo de una página de Ajustes: su cabecera y los bloques separados 14. */
@Composable
internal fun SubPage(
    title: String, onBack: () -> Unit, subtitle: String? = null, subtitleUnderHeader: Boolean = false,
    state: androidx.compose.foundation.lazy.LazyListState? = null,
    action: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier.fillMaxSize(), state = state ?: androidx.compose.foundation.lazy.rememberLazyListState(),
        contentPadding = screenPadding(), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // En `.scr` el primer bloque va pegado a la cabecera: se descuenta la separación de la lista.
        item(key = "header") { Box(Modifier.layout { measurable, constraints ->
            val header = measurable.measure(constraints)
            layout(header.width, header.height - 14.dp.roundToPx()) { header.place(0, 0) }
        }) { SubpageHeader(title, onBack, if (subtitleUnderHeader && subtitle != null) subtitle else str(R.string.settings_breadcrumb), action) } }
        content()
    }
}

/** Elegir la carpeta de música dentro de Dropbox, navegando desde la raíz. */
@Composable
internal fun DropboxFolderDialog(library: Library, account: DropboxAccount) {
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

// ---------------------------------------------------------------- Storage

private val CACHE_OPTIONS = listOf(1024L, 2048L, 5120L, 10240L)

@Composable
internal fun StoragePage(library: Library, onBack: () -> Unit) {
    val sheets = LocalSheets.current
    val scope = rememberCoroutineScope()
    val usage by remember { library.dao.offlineUsage() }.collectAsState(null)
    val dl by library.downloads.state.collectAsState()
    val byQuality by remember { library.dao.offlineByQuality() }.collectAsState(emptyList())
    var limit by remember { mutableStateOf(library.streamCacheLimitMb) }
    var refresh by remember { mutableIntStateOf(0) }
    val used by produceState<Long?>(null, refresh, dl.done, limit) { value = library.streamCacheUsed() }
    var quality by remember { mutableStateOf(library.downloadQuality) }
    SubPage(str(R.string.storage_title), onBack) {
        item {
            GlassGroup {
                SettingRow(str(R.string.storage_cache), str(R.string.storage_cache_note), "${limit / 1024} GB", first = true) {
                    sheets.show {
                        SheetTitle(str(R.string.storage_cache))
                        SheetText(str(R.string.storage_cache_body))
                        val now = used ?: 0L
                        SheetFact(str(R.string.used), str(R.string.storage_used_of, size(now), limit / 1024))
                        ThinProgress(if (limit > 0) now.toFloat() / (limit shl 20) else 0f, color = Nb.ink)
                        Choices(CACHE_OPTIONS.map { Choice("${it / 1024} GB") }, CACHE_OPTIONS.indexOf(limit)) {
                            limit = CACHE_OPTIONS[it]; library.streamCacheLimitMb = limit; refresh++; sheets.close()
                        }
                    }
                }
                SettingRow(str(R.string.storage_downloads), usage?.let { u ->
                    listOfNotNull(
                        if (dl.active) str(R.string.storage_left, dl.queued) else null,
                        if (u.files > 0) qty(R.plurals.songs, u.files, thousands(u.files)) + " · " + size(u.bytes)
                        else if (!dl.active) str(R.string.storage_no_downloads) else null,
                        if (dl.failed > 0) str(R.string.storage_failed_n, dl.failed) else null,
                    ).joinToString(" · ")
                }) {
                    sheets.show { DownloadsSheet(usage ?: OfflineUsage(0, 0), byQuality, dl, quality) { library.downloads.convertAll(it) } }
                }
                val empty = used == 0L
                SettingRow(str(R.string.storage_clear_cache), used?.let { if (empty) str(R.string.storage_cache_empty) else size(it) }, enabled = !empty) {
                    sheets.show {
                        ConfirmSheet(str(R.string.storage_clear_ask), str(R.string.storage_clear_body, size(used ?: 0L)), str(R.string.storage_clear_cache)) {
                            scope.launch { library.clearStreamCache().join(); refresh++ }
                            sheets.snack = Snack(str(R.string.storage_cleared))
                        }
                    }
                }
                SettingRow(str(R.string.storage_quality), value = quality.uiLabel) {
                    sheets.show {
                        val all = DownloadQuality.entries
                        ChoiceSheet(str(R.string.storage_quality), all.map { Choice(it.uiLabel, it.uiDetail + when (it) {
                            DownloadQuality.MAX -> "."
                            DownloadQuality.MID -> str(R.string.storage_mid_note)
                            DownloadQuality.LOW -> str(R.string.storage_low_note)
                        }) }, all.indexOf(quality), str(R.string.storage_quality_body), str(R.string.storage_convert_note)) {
                            quality = all[it]; library.downloadQuality = quality
                        }
                    }
                }
                SettingRow(str(R.string.storage_wifi_only), str(R.string.settings_later), enabled = false, onClick = null)
            }
        }
    }
}

/** Lo descargado: cuánto ocupa y en qué calidad, cómo va la cola y pasar todo a la calidad elegida. */
@Composable
private fun DownloadsSheet(usage: OfflineUsage, byQuality: List<app.nimbeat.library.db.OfflineQualityUsage>, dl: DownloadState, quality: DownloadQuality,
                           onConvert: (DownloadQuality) -> Unit) {
    val sheets = LocalSheets.current
    SheetTitle(str(R.string.storage_downloads))
    SheetText(str(R.string.storage_offline_body))
    SheetFact(qty(R.plurals.songs, usage.files, thousands(usage.files)), size(usage.bytes))
    val groups = byQuality.groupBy { DownloadQuality.of(it.quality) }
    if (groups.size > 1 || groups.keys.any { it != DownloadQuality.MAX }) DownloadQuality.entries.forEach { q ->
        groups[q]?.let { g -> SheetFact(q.uiLabel, "${thousands(g.sumOf { it.files })} · ${size(g.sumOf { it.bytes })}") }
    }
    if (dl.active) {
        Text(str(R.string.storage_downloading, dl.current, dl.queued), style = NbType.sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        ThinProgress(null, color = Nb.ink)
    }
    if (dl.failed > 0) Text(str(R.string.storage_failed, dl.failed, dl.lastError.orEmpty()), style = NbType.sub, color = Nb.warn)
    val others = byQuality.filter { DownloadQuality.of(it.quality) != quality }.sumOf { it.files }
    if (others > 0) SheetOption(str(R.string.storage_convert_to, quality.uiLabel), {
        sheets.show {
            ConfirmSheet(str(R.string.storage_convert_title, quality.uiLabel),
                str(R.string.storage_convert_redo, thousands(others), quality.uiLabel) +
                    str(if (quality == DownloadQuality.MAX) R.string.storage_convert_max else R.string.storage_convert_local) + " " +
                    str(R.string.storage_convert_meanwhile),
                str(R.string.convert), danger = false) { onConvert(quality) }
        }
    }, LineIcons.Refresh)
}
