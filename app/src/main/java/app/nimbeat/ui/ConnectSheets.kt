package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SecondaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Conectar fuentes en hojas (paso 13): Tidal, servidores, carpetas de red y elegir la carpeta de música. Aquí está lo que
 * comparten; cada formulario está en SettingsServers.kt y TidalSettings.kt.
 */

/**
 * Lo escrito en los formularios de conectar, para cuando la hoja se cierra a medias (tocar afuera la cierra). Nunca la
 * clave: ese campo no existe aquí, y la que venga dentro de la dirección se quita.
 */
internal class ConnectDrafts(private val drafts: MutableMap<String, Draft> = HashMap()) {
    data class Draft(val kind: String, val address: String = "", val user: String = "")

    operator fun get(key: String): Draft? = drafts[key]
    operator fun set(key: String, draft: Draft) { drafts[key] = draft.copy(address = draft.address.replace(USER_INFO, "$1")) }
    fun remove(key: String) { drafts.remove(key) }

    companion object {
        /** `https://ana:clave@nube/ana@casa` → `https://nube/ana@casa`: solo lo que va antes del servidor. */
        private val USER_INFO = Regex("""^(\w+://|//|\\\\)?[^/\\]*@""")
        val Saver = Saver<ConnectDrafts, ArrayList<String>>(
            save = { d -> d.drafts.flatMapTo(ArrayList()) { (k, v) -> listOf(k, v.kind, v.address, v.user) } },
            restore = { list -> ConnectDrafts(list.chunked(4).associateTo(HashMap()) { (k, kind, address, user) -> k to Draft(kind, address, user) }) },
        )
    }
}

/** Abre las hojas de conectar una fuente. Lo que no es una de ellas va a [page], como una página más. */
internal class Connect(private val library: Library, private val sheets: Sheets, private val scope: CoroutineScope, private val page: (SettingsPage) -> Unit) {
    fun open(to: SettingsPage) {
        val tidal = library.tidal
        when (to) {
            // Con un solo método no hay nada que elegir.
            SettingsPage.TidalLogin -> if (tidal.pkceAvailable && !tidal.deviceAvailable) page(SettingsPage.TidalWeb) else tidal(code = !tidal.pkceAvailable)
            is SettingsPage.ConnectServer -> of(to.sourceId) { s -> sheets.show(aboveKeyboard = true) { ServerSheet(library, s) } }
            is SettingsPage.AddNetwork -> of(to.sourceId) { s -> sheets.show(aboveKeyboard = true) { NetworkSheet(library, s) } }
            else -> page(to)
        }
    }

    /** Tidal con un código, sin pasar por la elección (desde la página web que no carga). */
    fun tidalCode() = tidal(code = true)

    private fun tidal(code: Boolean) = sheets.show { TidalConnectSheet(library, code, onWeb = { sheets.close(); page(SettingsPage.TidalWeb) }) }

    /** La fuente que se vuelve a conectar se lee antes de abrir la hoja: sale ya con su dirección y su usuario. */
    private fun of(sourceId: Long?, show: (SourceRow?) -> Unit) {
        if (sourceId == null) return show(null)
        scope.launch(Dispatchers.Main) {
            val row = withContext(Dispatchers.IO) { library.dao.sourceRows().first() }.firstOrNull { it.id == sourceId } ?: return@launch
            show(row)
        }
    }
}

@Composable
internal fun rememberConnect(library: Library, page: (SettingsPage) -> Unit): Connect {
    val sheets = LocalSheets.current
    val scope = rememberCoroutineScope()
    val open by rememberUpdatedState(page)
    return remember(library, sheets, scope) { Connect(library, sheets, scope) { open(it) } }
}

// ---------------------------------------------------------------- piezas

/** Dos botones del mismo ancho, uno al lado del otro. */
@Composable
internal fun ButtonPair(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** Lo que no se puede usar, atenuado (`.off`). */
internal fun Modifier.dimmed(off: Boolean) = if (off) alpha(0.45f) else this

/** Botón a todo el ancho de la hoja, atenuado si no se puede usar. */
@Composable
internal fun SheetButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, icon: ImageVector? = null, secondary: Boolean = false) =
    if (secondary) SecondaryButton(text, onClick, modifier.dimmed(!enabled), enabled, icon) else PrimaryButton(text, onClick, modifier.dimmed(!enabled), enabled, icon)

/** Por qué no se pudo: una frase en rojo. */
@Composable
internal fun ProblemBanner(text: String, tone: BannerTone = BannerTone.Bad) = Banner(text, tone = tone, icon = LineIcons.Info, strong = true)

/** El código para confirmar en otra página (`.code`). Los largos (Plex da de unas 25 letras) van más chicos y se parten. */
@Composable
internal fun BigCode(code: String) {
    val long = code.length > 10
    val line = if (long) 24.sp else 36.sp
    // La caja de una línea mide el interlineado, como en CSS: la fuente es algo más alta y las letras sobresalen.
    val box = if (long) Modifier else with(LocalDensity.current) { Modifier.height(line.toDp()).wrapContentHeight(unbounded = true) }
    Text(code, box, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = if (long) 17.sp else 30.sp, lineHeight = line,
        letterSpacing = if (long) 1.sp else 5.sp, color = Nb.ink, textAlign = TextAlign.Center)
}

// ---------------------------------------------------------------- elegir la carpeta

/** Lo que hay en una carpeta: los nombres de sus subcarpetas y cuántas canciones están directamente en ella. */
internal class FolderContent(val folders: List<String>, val songs: Int)

/**
 * Elegir la carpeta de música, en una hoja larga: subir, dónde se está, las subcarpetas y el botón fijo. [content] es null
 * mientras se lee; [note] va al final (la huella de SFTP) y [error] es lo que falló al guardar.
 */
@Composable
internal fun FolderPicker(
    body: String, path: String, root: Boolean, content: Result<FolderContent>?, onUp: () -> Unit, onOpen: (Int) -> Unit,
    note: String? = null, enabled: Boolean = true, footer: @Composable ColumnScope.() -> Unit,
) {
    LongSheet(footer, remember(path) { LazyListState() }) {
        item(key = "where") {
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetTitle(str(R.string.net_music_folder))
                SheetText(body)
                FolderCard(path, content?.getOrNull()?.songs ?: 0, canGoUp = !root && enabled, onUp)
            }
        }
        val folders = content?.getOrNull()?.folders
        when {
            content == null -> item(key = "loading") { SkeletonRows(6, label = str(R.string.net_reading)) }
            folders == null -> item(key = "error") {
                val why = content.exceptionOrNull()?.message.orEmpty()
                if (why.isBlank()) Banner(str(R.string.folder_unreadable), tone = BannerTone.Bad, icon = LineIcons.Folder, strong = true)
                else Banner(why, title = str(R.string.folder_unreadable), tone = BannerTone.Bad, icon = LineIcons.Folder)
            }
            folders.isEmpty() -> item(key = "none") { Text(str(R.string.net_no_subfolders), style = NbType.sub, modifier = Modifier.padding(vertical = 6.dp)) }
            else -> items(folders.size) { i ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, role = Role.Button) { onOpen(i) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RowIcon(LineIcons.Folder, iconSize = 18.dp)
                    Text(folders[i], style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
                    Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (note != null) item(key = "note") { Text(note, style = NbType.sub.copy(fontSize = 12.sp, lineBreak = LineBreak.Simple), modifier = Modifier.padding(top = 10.dp)) }
    }
}

/** Dónde se está, con el botón de subir (`.card.row`). */
@Composable
private fun FolderCard(path: String, songs: Int, canGoUp: Boolean, onUp: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(start = 9.dp, end = 13.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton44(LineIcons.Up, str(R.string.folder_up), onUp, plain = true, enabled = canGoUp)
        Column(Modifier.weight(1f)) {
            Text(path, style = NbType.rowTitle.copy(lineBreak = LineBreak.Simple), color = Nb.ink)
            if (songs > 0) Text(qty(R.plurals.net_songs_here, songs, thousands(songs)), style = NbType.sub.tabular())
        }
    }
}

/** Una carpeta de Dropbox leída, con la ruta de cada subcarpeta. */
private class DropboxRead(val content: Result<FolderContent>, val paths: List<String>)

/**
 * Al volver de Dropbox en el navegador: elegir la carpeta de música, en una hoja. Cerrarla (Atrás, tocar afuera, «Cancel»)
 * cancela la conexión; si solo se va la pantalla que la muestra (p. ej., al cambiar el idioma), la conexión sigue esperando.
 */
@Composable
internal fun DropboxFolderSheet(library: Library, login: DropboxConnector.State) {
    val account = (login as? DropboxConnector.State.Choose)?.account ?: return
    val sheets = LocalSheets.current
    key(account.accountId) {
        var path by rememberSaveable { mutableStateOf("") }
        DisposableEffect(sheets) {
            var leaving = false
            val sheet: @Composable ColumnScope.() -> Unit = {
                val read by produceState<DropboxRead?>(null, path) {
                    value = null
                    value = try {
                        val l = library.dropboxFolders(account.accountId, path)
                        DropboxRead(Result.success(FolderContent(l.folders.map { it.name }, l.audioFiles)), l.folders.map { it.path })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        DropboxRead(Result.failure(e), emptyList())
                    }
                }
                FolderPicker(listOf("Dropbox", account.displayName, account.email).filter { it.isNotBlank() }.joinToString(" · "),
                    path.ifEmpty { str(R.string.sources_dropbox_root) }, root = path.isEmpty(), content = read?.content,
                    onUp = { path = path.substringBeforeLast('/', "") }, onOpen = { i -> read?.paths?.getOrNull(i)?.let { path = it } }) {
                    ButtonPair {
                        SheetButton(str(R.string.cancel), { sheets.close() }, Modifier.weight(1f), secondary = true)
                        SheetButton(str(R.string.net_use_folder), { leaving = true; library.addDropbox(account, path) }, Modifier.weight(1f))
                    }
                }
            }
            sheets.show(onClose = { if (!leaving) library.cancelDropbox(account.accountId) }, sheet = sheet)
            onDispose { leaving = true; sheets.dismiss(sheet) }
        }
    }
}
