package app.nimbeat.ui

import app.nimbeat.R

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.net.NetAddress
import app.nimbeat.library.net.NetAuthException
import app.nimbeat.library.net.NetFolder
import app.nimbeat.library.server.PlexPin
import app.nimbeat.library.server.PlexServer
import app.nimbeat.library.server.ServerAuthException
import app.nimbeat.library.server.ServerException
import app.nimbeat.library.server.ServerInfo
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.FormField
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/*
 * Las hojas de conectar un servidor y agregar una carpeta de red (D-135, D-277). La clave solo viaja al servidor y se
 * guarda cifrada en el teléfono; nunca en la base de datos. Mientras se escribe vive solo en la hoja: al cerrarla se
 * olvida (ConnectDrafts recuerda lo demás).
 */

private val SERVER_KINDS = listOf(SourceKind.SUBSONIC, SourceKind.JELLYFIN, SourceKind.PLEX)
private val NET_KINDS = listOf(SourceKind.SMB, SourceKind.SFTP, SourceKind.FTP, SourceKind.WEBDAV)

/** Un motivo de falla que se entiende: sin nombres de clases de Java. */
internal fun connectError(e: Throwable): String = when (e) {
    is ServerAuthException, is NetAuthException -> e.message ?: str(R.string.srv_bad_login)
    is java.net.UnknownHostException -> str(R.string.srv_not_found)
    is java.net.ConnectException, is java.net.NoRouteToHostException -> str(R.string.srv_no_answer)
    is java.net.SocketTimeoutException, is kotlinx.coroutines.TimeoutCancellationException -> str(R.string.srv_timeout)
    is javax.net.ssl.SSLException -> str(R.string.srv_ssl)
    is ServerException -> e.message ?: str(R.string.srv_error)
    else -> e.message?.takeIf { it.isNotBlank() } ?: str(R.string.srv_cant_connect)
}

private fun serverHint(kind: String) = when (kind) {
    SourceKind.SUBSONIC -> "http://192.168.1.10:4533"
    SourceKind.JELLYFIN -> "http://192.168.1.10:8096"
    else -> ""
}

private fun serverHelp(kind: String) = when (kind) {
    SourceKind.SUBSONIC -> str(R.string.srv_help_subsonic)
    SourceKind.JELLYFIN -> str(R.string.srv_help_jellyfin)
    else -> str(R.string.srv_help_plex)
}

/** Conectar un servidor: Navidrome/Subsonic, Jellyfin o Plex. Con [source], vuelve a iniciar sesión en ese. */
@Composable
internal fun ColumnScope.ServerSheet(library: Library, source: SourceRow?) {
    val sheets = LocalSheets.current
    val draft = "server:${source?.id ?: ""}"
    var form by remember { mutableStateOf(sheets.drafts[draft] ?: ConnectDrafts.Draft(source?.kind ?: SourceKind.SUBSONIC, source?.root.orEmpty(), source?.account.orEmpty())) }
    var password by remember { mutableStateOf("") }   // solo mientras la hoja está abierta
    var busy by remember { mutableStateOf<String?>(null) }
    var works by remember { mutableStateOf<ServerInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val passwordFocus = remember { FocusRequester() }
    fun clear() { works = null; error = null }
    fun edit(next: ConnectDrafts.Draft) { form = next; sheets.drafts[draft] = next; clear() }
    val done = { sheets.drafts.remove(draft); sheets.close() }
    fun run(what: String, block: suspend () -> Unit) {
        focus.clearFocus()   // sin el teclado se ve cómo va
        busy = what; clear()
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                busy = null
            }
        }
    }
    SheetTitle(if (source != null) str(R.string.srv_reconnect_x, sourceTitle(source)) else str(R.string.srv_connect_server))
    if (source == null) OptionTabs(listOf("Navidrome / Subsonic", "Jellyfin", "Plex"), SERVER_KINDS.indexOf(form.kind), { edit(form.copy(kind = SERVER_KINDS[it])) },
        short = listOf("Navidrome", "Jellyfin", "Plex"), enabled = busy == null)
    if (form.kind == SourceKind.PLEX) return PlexLogin(library, done)
    val ready = busy == null && form.address.isNotBlank() && form.user.isNotBlank()
    fun connect() { if (ready) run(str(R.string.srv_connecting)) { library.connectServer(form.kind, form.address, form.user, password); done() } }
    SheetText(serverHelp(form.kind))
    FormField(form.address, { edit(form.copy(address = it.trim())) }, str(R.string.srv_address), placeholder = str(R.string.srv_address_x, serverHint(form.kind)),
        icon = LineIcons.Server, keyboardType = KeyboardType.Uri, readOnly = busy != null)
    if (form.address.startsWith("http://", true) && !looksLocal(form.address)) HttpWarning()
    FormField(form.user, { edit(form.copy(user = it)) }, str(R.string.srv_user), icon = LineIcons.You, readOnly = busy != null)
    FormField(password, { password = it; clear() }, str(R.string.srv_password), icon = LineIcons.Lock, password = true, readOnly = busy != null,
        focusRequester = passwordFocus, onGo = ::connect)
    if (source != null) LaunchedEffect(Unit) { passwordFocus.requestFocus() }   // lo demás ya está escrito
    works?.let { i ->
        val title = str(R.string.srv_works, "${i.product} ${i.version}".trim())
        if (i.name.isBlank() || i.name == i.product) Banner(title, tone = BannerTone.Ok, icon = LineIcons.Check, strong = true) else Banner(i.name, title = title, tone = BannerTone.Ok, icon = LineIcons.Check)
    }
    Status(busy, error)
    ButtonPair {
        SheetButton(str(R.string.srv_test), { run(str(R.string.srv_testing)) { works = library.servers.test(form.kind, form.address, form.user, password) } },
            Modifier.weight(1f), enabled = ready, secondary = true)
        SheetButton(str(R.string.srv_connect), ::connect, Modifier.weight(1f), enabled = ready)
    }
}

@Composable
private fun HttpWarning() = Text(str(R.string.srv_http_warn), style = NbType.sub, color = Nb.warn, modifier = Modifier.padding(horizontal = 6.dp))

/** Cómo va, o por qué no se pudo. */
@Composable
private fun Status(busy: String?, error: String?) {
    if (busy != null) StatusLine(busy, tone = StatusTone.Scan) else if (error != null) ProblemBanner(error)
}

/** Plex: PIN en la página de Plex, esperar la confirmación y elegir el servidor. */
@Composable
private fun ColumnScope.PlexLogin(library: Library, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf<PlexPin?>(null) }
    var servers by remember { mutableStateOf<List<PlexServer>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf<PlexServer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var none by remember { mutableStateOf(false) }
    fun openPlex(p: PlexPin) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.authUrl))) } }
    // Espera a que confirmes en la página de Plex (hasta 10 minutos). Al cerrar la hoja o cambiar de tipo, deja de esperar.
    LaunchedEffect(pin) {
        val p = pin ?: return@LaunchedEffect
        try {
            val t = withTimeout(10 * 60_000L) {
                var got: String? = null
                while (got == null) {
                    delay(2_000)
                    got = runCatching { library.servers.plexAuth.checkPin(p) }.getOrNull()
                }
                got
            }
            busy = str(R.string.srv_finding)
            val found = library.servers.plexAuth.servers(t)
            busy = null
            if (found.isEmpty()) none = true else servers = found
            pin = null
        } catch (e: TimeoutCancellationException) {
            error = str(R.string.srv_plex_timeout); busy = null; pin = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = connectError(e); busy = null; pin = null
        }
    }
    fun signIn() {
        busy = str(R.string.srv_opening_plex); error = null; none = false
        scope.launch {
            try {
                val p = library.servers.plexAuth.startPin()
                pin = p
                openPlex(p)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                busy = null
            }
        }
    }
    fun connect(s: PlexServer) {
        connecting = s; error = null
        scope.launch {
            try {
                val uri = library.servers.plexAuth.reachable(s) ?: throw java.io.IOException(str(R.string.srv_no_address, s.name))
                library.connectPlex(s, uri, s.id)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                connecting = null
            }
        }
    }
    val waiting = pin
    val list = servers
    error?.let { ProblemBanner(it) }
    if (none) ProblemBanner(str(R.string.srv_plex_none), BannerTone.Warn)
    when {
        list != null -> {
            GroupLabel(str(R.string.srv_pick))
            SheetText(str(R.string.srv_plex_order))
            list.forEach { s ->
                val now = connecting == s
                SheetCardRow(Modifier.clickable(enabled = connecting == null, role = Role.Button) { connect(s) }.dimmed(connecting != null && !now)) {
                    RowIcon(LineIcons.Server, iconSize = 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(s.name, style = NbType.optionTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (now) StatusLine(str(R.string.srv_connecting_x, s.name), tone = StatusTone.Scan, style = NbType.status.copy(fontSize = 12.5.sp))
                        else Text(str(if (s.connections.any { it.local }) R.string.srv_home_and_net else R.string.srv_over_net), style = NbType.sub)
                    }
                    if (!now) Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        waiting != null -> {
            SheetText(str(R.string.srv_plex_opened))
            GlassCard(Modifier.fillMaxWidth(), PaddingValues(16.dp)) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BigCode(waiting.code) } }
            StatusLine(busy ?: str(R.string.srv_plex_confirm), Modifier.align(Alignment.CenterHorizontally), StatusTone.Scan)
            ButtonPair {
                SheetButton(str(R.string.cancel), { pin = null; busy = null }, Modifier.weight(1f), secondary = true)
                SheetButton(str(R.string.srv_open_again), { openPlex(waiting) }, Modifier.weight(1f))
            }
        }
        else -> {
            SheetText(str(R.string.srv_help_plex))
            Status(busy, null)
            SheetButton(str(R.string.srv_plex_sign_in), ::signIn, enabled = busy == null, icon = LineIcons.Globe)
        }
    }
}

private fun netHint(kind: String) = when (kind) {
    SourceKind.SMB -> str(R.string.net_hint_smb)
    SourceKind.SFTP -> str(R.string.net_hint_sftp)
    SourceKind.FTP -> str(R.string.net_hint_ftp)
    else -> str(R.string.net_hint_webdav)
}

private fun netHelp(kind: String) = when (kind) {
    SourceKind.SMB -> str(R.string.net_help_smb)
    SourceKind.SFTP -> str(R.string.net_help_sftp)
    SourceKind.FTP -> str(R.string.net_help_ftp)
    else -> str(R.string.net_help_webdav)
}

/** La carpeta de red que se está mirando: dónde se probó, con qué datos, y lo que hay en [path] (null mientras se lee). */
private class NetBrowse(val base: NetAddress, val user: String, val password: String, val path: String, val content: Result<Pair<List<NetFolder>, Int>>?) {
    fun at(path: String, content: Result<Pair<List<NetFolder>, Int>>?) = NetBrowse(base, user, password, path, content)
    val address get() = if (path.isEmpty()) base else base.child(path)
}

/** Agregar carpeta de red: SMB, SFTP, FTP o WebDAV, y luego elegir la carpeta. Con [source], vuelve a pedir la clave. */
@Composable
internal fun ColumnScope.NetworkSheet(library: Library, source: SourceRow?) {
    val sheets = LocalSheets.current
    val draft = "network:${source?.id ?: ""}"
    var form by remember { mutableStateOf(sheets.drafts[draft] ?: ConnectDrafts.Draft(source?.kind ?: SourceKind.SMB, source?.root.orEmpty(), source?.account.orEmpty())) }
    var password by remember { mutableStateOf("") }   // solo mientras la hoja está abierta
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var browse by remember { mutableStateOf<NetBrowse?>(null) }
    var hostKey by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val passwordFocus = remember { FocusRequester() }
    fun edit(next: ConnectDrafts.Draft) { form = next; sheets.drafts[draft] = next; error = null }
    suspend fun read(b: NetBrowse): Pair<List<NetFolder>, Int> {
        val (content, key) = library.network.browse(b.address, b.user, b.password)
        if (key != null) hostKey = key
        return content
    }
    fun test() {
        if (busy != null || form.address.isBlank()) return
        focus.clearFocus()
        error = null
        val base = runCatching { NetAddress.parse(form.address, form.kind) }.getOrElse { error = it.message; return }
        if (source == null && form.kind != base.kind) edit(form.copy(kind = base.kind))
        busy = str(R.string.net_reading)
        hostKey = null
        scope.launch {
            val at = NetBrowse(base, form.user, password, "", null)
            try {
                browse = at.at("", Result.success(read(at)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                busy = null
            }
        }
    }
    /** Entra a otra carpeta. Si aún se leía una, esa ya no importa. */
    fun go(path: String) {
        val b = browse?.at(path, null) ?: return
        reading?.cancel()
        browse = b
        error = null
        reading = scope.launch {
            val content = try {
                Result.success(read(b))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(java.io.IOException(connectError(e)))
            }
            browse = b.at(path, content)
        }
    }
    fun use(b: NetBrowse) {
        busy = str(R.string.saving); error = null
        scope.launch {
            try {
                library.addNetworkFolder(b.address, b.user, b.password, hostKey)
                sheets.drafts.remove(draft)
                sheets.close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                busy = null
            }
        }
    }
    val b = browse
    if (b != null) {
        // Atrás vuelve a la dirección, con todo escrito.
        BackHandler(enabled = busy == null) { reading?.cancel(); browse = null; error = null }
        val folders = b.content?.getOrNull()?.first
        FolderPicker(str(R.string.net_music_folder_body), b.address.toString(), root = b.path.isEmpty(),
            content = b.content?.map { (l, songs) -> FolderContent(l.map { it.name }, songs) },
            onUp = { go(b.path.substringBeforeLast('/', "")) },
            onOpen = { i -> folders?.getOrNull(i)?.let { go(if (b.path.isEmpty()) it.name else "${b.path}/${it.name}") } },
            note = hostKey?.let { str(R.string.net_fingerprint, it) }, enabled = busy == null) {
            busy?.let { StatusLine(it, Modifier.align(Alignment.CenterHorizontally), StatusTone.Scan) }
            error?.let { ProblemBanner(it) }
            SheetButton(str(R.string.net_use_folder), { use(b) }, enabled = busy == null && folders != null)
        }
        return
    }
    SheetTitle(if (source != null) str(R.string.srv_reconnect_x, sourceTitle(source)) else str(R.string.net_folder))
    if (source == null) OptionTabs(listOf("SMB", "SFTP", "FTP", "WebDAV"), NET_KINDS.indexOf(form.kind), { edit(form.copy(kind = NET_KINDS[it])) }, enabled = busy == null)
    SheetText(netHelp(form.kind))
    FormField(form.address, { edit(form.copy(address = it)) }, str(R.string.srv_address), placeholder = netHint(form.kind),
        icon = LineIcons.Network, keyboardType = KeyboardType.Uri, readOnly = busy != null)
    if (form.address.trim().startsWith("http://", true) && !looksLocal(form.address.trim())) HttpWarning()
    FormField(form.user, { edit(form.copy(user = it)) }, str(if (form.kind == SourceKind.SMB) R.string.net_user_domain else R.string.srv_user),
        icon = LineIcons.You, readOnly = busy != null)
    FormField(password, { password = it; error = null }, str(R.string.srv_password), icon = LineIcons.Lock, password = true, readOnly = busy != null,
        focusRequester = passwordFocus, onGo = ::test)
    if (source != null) LaunchedEffect(Unit) { passwordFocus.requestFocus() }
    Status(busy, error)
    SheetButton(str(R.string.net_test_pick), ::test, enabled = busy == null && form.address.isNotBlank())
}

/** ¿Es una dirección de la casa (IP privada o nombre sin dominio)? Entonces http sin cifrar no preocupa tanto. */
internal fun looksLocal(url: String): Boolean {
    val host = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
    return host.isEmpty() || host == "localhost" || !host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") ||
        host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("127.") ||
        Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host)
}
