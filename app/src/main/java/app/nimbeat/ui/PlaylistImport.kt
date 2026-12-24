package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.dropbox.DropboxEntry
import app.nimbeat.library.playlists.PlaylistLinks
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.TextLink
import kotlinx.coroutines.CancellationException

// Importar una playlist (D-131): la hoja del prototipo (`SH.import`), los archivos y cómo va.

/**
 * Lo que abre la hoja «Import a playlist», con el enlace que llegó de otra app o vacía. Vive en la pestaña Playlists: el
 * selector de archivos de Android responde aunque la hoja ya se haya cerrado.
 */
@Composable
internal fun rememberPlaylistImport(library: Library, open: (Page) -> Unit): (String) -> Unit {
    val sheets = LocalSheets.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let(library.playlists::importFile) }
    return remember(library, sheets, picker) {
        val pick = { sheets.close(); picker.launch(arrayOf("*/*")) }
        val files = { dropbox: Boolean ->
            if (dropbox) sheets.show { ImportFileSheet(onPhone = pick, onDropbox = { sheets.show { DropboxFilesSheet(library) } }) } else pick()
        };
        { link: String -> sheets.show { ImportSheet(library, link, onFile = files, open = { sheets.close(); open(it) }) } }
    }
}

/**
 * Pegar el enlace de una playlist (`SH.import`). Con un enlace reconocido dice de qué servicio es y qué trae. [shared] es
 * el que se compartió desde la app del servicio: se importa enseguida y la hoja muestra cómo va; si no, eso se ve en la
 * pestaña.
 */
@Composable
private fun ImportSheet(library: Library, shared: String, onFile: (dropbox: Boolean) -> Unit, open: (Page) -> Unit) {
    val pl = library.playlists
    val sheets = LocalSheets.current
    val state by pl.state.collectAsState()
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val dropbox = sources.any { it.kind == SourceKind.DROPBOX }
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf(shared) }
    var tried by remember { mutableStateOf(false) }
    val detected = remember(text) { pl.detect(text) }
    val short = remember(text) { PlaylistLinks.isShortLink(text) }
    val valid = detected != null || short
    LaunchedEffect(shared) { if (shared.isNotBlank() && valid && !state.running) pl.importLink(shared) }
    fun start() {
        if (state.running) return
        if (valid) { pl.importLink(text); sheets.close() } else tried = true
    }

    SheetTitle(str(R.string.pl_import_title))
    SheetText(str(R.string.pl_import_subtitle))
    LinkField(text, { text = it.trim(); tried = false }, onPaste = { clipboard.getText()?.text?.let { t -> text = PlaylistLinks.firstUrl(t) ?: t.trim() } }, onDone = ::start)
    when {
        detected != null -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LinkKind(str(R.string.pl_detected, originName(detected.origin)), detected.origin)
            SheetText(str(if (detected.origin == PlaylistOrigin.TIDAL) R.string.pl_tidal_public else R.string.pl_full) + ". " + str(R.string.pl_public_only))
        }
        short -> LinkKind(str(R.string.pl_spotify_short), PlaylistOrigin.SPOTIFY)
        text.isNotBlank() -> Text(str(R.string.pl_not_a_link), style = NbType.sub, color = Nb.warn)
        tried -> SheetText(str(R.string.pl_copy_link_hint))
    }
    PrimaryButton(str(if (state.running) R.string.pl_importing else R.string.pl_import), ::start,
        Modifier.fillMaxWidth().alpha(if (state.running) 0.45f else 1f), enabled = !state.running)
    if (shared.isNotBlank()) ImportStatus(state, open) { pl.clearState(); sheets.close() }
    FileOption(LineIcons.Folder, str(R.string.pl_from_file), str(if (dropbox) R.string.pl_from_file_both else R.string.pl_from_file_phone),
        enabled = !state.running) { onFile(dropbox) }
    KeyboardSpace()
}

/** El campo del enlace (`.field`): vacío ofrece pegar; escrito, borrarlo. */
@Composable
private fun LinkField(value: String, onChange: (String) -> Unit, onPaste: () -> Unit, onDone: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val label = str(R.string.pl_link)
    Row(Modifier.fillMaxWidth().height(48.dp).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(start = 15.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(LineIcons.Link, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 16.sp, lineHeight = 22.sp, color = Nb.ink),
            cursorBrush = SolidColor(Nb.accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onDone() }), modifier = Modifier.weight(1f).semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("https://open.spotify.com/playlist/…", style = NbType.body.copy(fontSize = 16.sp), color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            })
        if (value.isEmpty()) TextLink(str(R.string.paste), onPaste, inset = 12.dp)
        else IconButton44(LineIcons.Close, str(R.string.pl_link_clear), { onChange("") }, plain = true, tint = Nb.muted, iconSize = 18.dp)
    }
}

/** De qué servicio es el enlace, con su color. */
@Composable
private fun LinkKind(text: String, origin: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(9.dp).background(originColor(origin), CircleShape))
        Text(text, style = NbType.chip, color = Nb.ink)
    }
}

/** Una fila con su ícono en el cuadro (`.opt` con `.ico`). */
@Composable
private fun FileOption(icon: ImageVector, title: String, note: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowIcon(icon, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            Text(note, style = NbType.secondary)
        }
    }
}

/** «From a file» con Dropbox conectado: del teléfono o de las carpetas de música de Dropbox. */
@Composable
private fun ImportFileSheet(onPhone: () -> Unit, onDropbox: () -> Unit) {
    SheetTitle(str(R.string.pl_from_file))
    FileOption(LineIcons.Phone, str(R.string.sources_kind_phone), str(R.string.pl_m3u_body), onClick = onPhone)
    FileOption(LineIcons.Cloud, str(R.string.pl_in_dropbox), str(R.string.pl_m3u_dropbox_body), onClick = onDropbox)
}

/** Los archivos de playlist que hay en Dropbox; tocar uno lo importa. */
@Composable
private fun DropboxFilesSheet(library: Library) {
    val sheets = LocalSheets.current
    var attempt by remember { mutableIntStateOf(0) }
    val found by produceState<Result<List<Pair<Long, DropboxEntry>>>?>(null, attempt) {
        value = null
        value = try { Result.success(library.dropboxPlaylistFiles()) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    SheetTitle(str(R.string.pl_m3u_dropbox))
    val result = found
    val files = result?.getOrNull()
    when {
        result == null -> {
            SheetText(str(R.string.searching))
            SkeletonRows(2, label = str(R.string.searching))
        }
        files == null -> Banner(str(R.string.pl_search_failed, result.exceptionOrNull()?.message ?: str(R.string.no_connection_lower)), tone = BannerTone.Bad,
            icon = LineIcons.Cloud, actionLabel = str(R.string.retry), onAction = { attempt++ })
        files.isEmpty() -> SheetText(str(R.string.pl_no_dropbox_files))
        else -> files.forEach { (sourceId, e) ->
            FileOption(LineIcons.Folder, e.pathDisplay.substringAfterLast('/'), e.pathDisplay.substringBeforeLast('/').ifEmpty { "/" }) {
                library.importDropboxPlaylist(sourceId, e)
                sheets.close()
            }
        }
    }
}

/** Cómo va la importación o cómo terminó: en la pestaña Playlists y, si el enlace llegó de otra app, también en la hoja. */
@Composable
internal fun ImportStatus(state: Playlists.ImportState, open: (Page) -> Unit, onClear: () -> Unit) {
    when {
        state.running -> Banner(
            if (state.total > 0) str(R.string.pl_import_progress, thousands(state.done), thousands(state.total))
            else str(R.string.pl_reading_page, originName(state.origin).takeIf { state.origin.isNotEmpty() } ?: str(R.string.pl_the_playlist)),
            title = if (state.total > 0) str(R.string.pl_importing_x, state.name) + " · ${state.done * 100 / state.total}%" else state.name.ifEmpty { str(R.string.pl_importing) },
            tone = BannerTone.Ok, icon = LineIcons.Refresh)
        state.existingId != null -> Banner(str(R.string.pl_already_body), title = str(R.string.pl_already_imported, state.name), tone = BannerTone.Ok, icon = LineIcons.Info) { color ->
            val existing = state.existingId ?: return@Banner
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                TextLink(str(R.string.refresh), { onClear(); open(Page.PlaylistUpdate(existing)) }, color = color)
                TextLink(str(R.string.open), { onClear(); open(Page.Playlist(existing)) }, color = color)
                TextLink(str(R.string.done), onClear, color = color)
            }
        }
        state.result != null -> {
            val missing = state.imported - state.matched
            val notes = listOfNotNull(
                if (missing > 0) qty(R.plurals.pl_missing_link, missing, thousands(missing)) else null,
                state.remoteTotal?.let { total ->
                    if (total > 0) str(R.string.pl_page_showed, originName(state.origin), thousands(state.imported), thousands(total))
                    else str(R.string.pl_spotify_partial, Playlists.SPOTIFY_PAGE)
                },
            )
            Banner(listOf(str(R.string.pl_matched, thousands(state.matched), thousands(state.imported)) + ".").plus(notes).joinToString(" "), title = state.name,
                tone = if (notes.isEmpty()) BannerTone.Ok else BannerTone.Warn, icon = if (notes.isEmpty()) LineIcons.Check else LineIcons.Info) { color ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    state.playlistId?.let { id -> TextLink(str(R.string.open), { onClear(); open(Page.Playlist(id)) }, color = color) }
                    TextLink(str(R.string.done), onClear, color = color)
                }
            }
        }
        state.error != null -> Banner(state.error.orEmpty(), title = str(R.string.pl_import_failed), tone = BannerTone.Bad, icon = LineIcons.Info,
            actionLabel = str(R.string.done), onAction = onClear)
    }
}
