package app.nimbeat.ui

import app.nimbeat.R

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.net.NetAddress
import app.nimbeat.library.net.NetAuthException
import app.nimbeat.library.net.NetFolder
import app.nimbeat.library.server.PlexPin
import app.nimbeat.library.server.PlexServer
import app.nimbeat.library.server.ServerAuthException
import app.nimbeat.library.server.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/*
 * 01 › Conectar un servidor y Agregar carpeta de red (D-135). La clave solo viaja al servidor y se guarda cifrada en el
 * teléfono; nunca en la base de datos.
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

/** Ajustes › Fuentes › Conectar un servidor: Navidrome/Subsonic, Jellyfin o Plex. Con [sourceId], vuelve a iniciar sesión. */
@Composable
private fun SvcSection(title: String, help: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    app.nimbeat.ui.components.GlassGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            if (help != null) Text(help, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
            content()
        }
    }
}

@Composable
internal fun ConnectServerPage(library: Library, kind0: String?, sourceId: Long?, onBack: () -> Unit, onDone: () -> Unit) {
    val existing = existingSource(library, sourceId)
    var kind by rememberSaveable { mutableStateOf(kind0 ?: SourceKind.SUBSONIC) }
    var url by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(existing?.id) { existing?.let { kind = it.kind; if (url.isEmpty()) url = it.root; if (user.isEmpty()) user = it.account } }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()
    fun run(what: String, block: suspend () -> String?) {
        busy = what; result = null
        scope.launch {
            try {
                block()?.let { result = true to it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result = false to connectError(e)
            } finally {
                busy = null
            }
        }
    }
    SubPage(if (existing != null) str(R.string.srv_reconnect) else str(R.string.srv_connect_server), onBack,
        subtitle = str(R.string.srv_connect_body)) {
        if (existing == null) item {
            Segmented(listOf("Navidrome / Subsonic", "Jellyfin", "Plex"), SERVER_KINDS.indexOf(kind), { kind = SERVER_KINDS[it]; result = null },
                enabled = busy == null)
        }
        item { Text(serverHelp(kind), fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp)) }
        if (kind == SourceKind.PLEX) {
            item { PlexLogin(library, onDone) }
            return@SubPage
        }
        item {
            SvcSection(str(R.string.srv_server), null) {
                NbTextField(url, { url = it.trim(); result = null }, str(R.string.srv_address_x, serverHint(kind)), mono = true, leading = LineIcons.Server)
                NbTextField(user, { user = it; result = null }, str(R.string.srv_user))
                NbTextField(password, { password = it; result = null }, str(R.string.srv_password), password = true)
                if (url.startsWith("http://", true) && !looksLocal(url))
                    Text(str(R.string.srv_http_warn), fontSize = 12.sp, color = Nb.warn)
            }
        }
        item {
            val ready = busy == null && url.isNotBlank() && user.isNotBlank()
            Actions {
                TextAction(str(R.string.srv_test), {
                    run(str(R.string.srv_testing)) { library.servers.test(kind, url, user, password).let { i -> str(R.string.srv_works, "${i.product} ${i.version}".trim()) + " · " + i.name } }
                }, enabled = ready, color = Nb.soft)
                TextAction(str(R.string.srv_connect), {
                    run(str(R.string.srv_connecting)) { library.connectServer(kind, url, user, password); onDone(); null }
                }, enabled = ready)
            }
        }
        item { Status(busy, result, Nb.server) }
    }
}

/** Plex: PIN en la página de Plex, esperar la confirmación y elegir el servidor. */
@Composable
private fun PlexLogin(library: Library, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf<PlexPin?>(null) }
    var token by remember { mutableStateOf<String?>(null) }
    var servers by remember { mutableStateOf<List<PlexServer>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Espera a que confirmes en la página de Plex (hasta 10 minutos).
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
            token = t
            busy = str(R.string.srv_finding)
            servers = library.servers.plexAuth.servers(t)
            busy = null
        } catch (e: CancellationException) {
            if (e is kotlinx.coroutines.TimeoutCancellationException) { error = str(R.string.srv_plex_timeout); pin = null } else throw e
        } catch (e: Exception) {
            error = connectError(e); busy = null
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        error?.let { Banner(it) }
        val list = servers
        when {
            list != null -> SvcSection(str(R.string.srv_pick), if (list.isEmpty()) str(R.string.srv_plex_none) else str(R.string.srv_plex_order)) {
                list.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = busy == null) {
                        busy = str(R.string.srv_connecting_x, s.name); error = null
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
                                busy = null
                            }
                        }
                    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(LineIcons.Server, null, tint = Nb.server, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.connections.count { it.local }.let { l -> if (l > 0) str(R.string.srv_home_and_net) else str(R.string.srv_over_net) },
                                fontSize = 12.sp, color = Nb.muted)
                        }
                        Text("›", color = Nb.muted, fontSize = 18.sp)
                    }
                }
            }
            pin != null -> SvcSection(str(R.string.srv_plex_confirm), str(R.string.srv_plex_opened)) {
                Text(pin!!.code, fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Actions {
                    TextAction(str(R.string.srv_open_again), { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pin!!.authUrl))) } }, color = Nb.soft)
                    TextAction(str(R.string.cancel), { pin = null }, color = Nb.muted)
                }
            }
            else -> AddButton(str(R.string.srv_plex_sign_in), {
                busy = str(R.string.srv_opening_plex); error = null
                scope.launch {
                    try {
                        val p = library.servers.plexAuth.startPin()
                        pin = p
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.authUrl))) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = connectError(e)
                    } finally {
                        busy = null
                    }
                }
            }, enabled = busy == null)
        }
        if (token != null && servers == null || busy != null) Status(busy, null, Nb.server)
    }
}

private fun netHint(kind: String) = when (kind) {
    SourceKind.SMB -> "\\\\192.168.1.10\\Musica"
    SourceKind.SFTP -> "sftp://192.168.1.10/home/ana/Musica"
    SourceKind.FTP -> "ftp://192.168.1.10/Musica"
    else -> "https://nube.casa/remote.php/dav/files/ana/Musica"
}

private fun netHelp(kind: String) = when (kind) {
    SourceKind.SMB -> str(R.string.net_help_smb)
    SourceKind.SFTP -> str(R.string.net_help_sftp)
    SourceKind.FTP -> str(R.string.net_help_ftp)
    else -> str(R.string.net_help_webdav)
}

/** Ajustes › Fuentes › Agregar carpeta de red: SMB, SFTP, FTP o WebDAV. Con [sourceId], vuelve a pedir la clave. */
@Composable
internal fun AddNetworkPage(library: Library, sourceId: Long?, onBack: () -> Unit, onDone: () -> Unit) {
    val existing = existingSource(library, sourceId)
    var kind by rememberSaveable { mutableStateOf(SourceKind.SMB) }
    var address by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(existing?.id) { existing?.let { kind = it.kind; if (address.isEmpty()) address = it.root; if (user.isEmpty()) user = it.account } }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Lo que se probó: la dirección base, la carpeta dentro de ella, su contenido y la huella SFTP vista.
    var base by remember { mutableStateOf<NetAddress?>(null) }
    var rel by remember { mutableStateOf("") }
    var listing by remember { mutableStateOf<Pair<List<NetFolder>, Int>?>(null) }
    var hostKey by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun browse(b: NetAddress, path: String) {
        busy = str(R.string.net_reading); error = null
        scope.launch {
            try {
                val (l, key) = library.network.browse(if (path.isEmpty()) b else b.child(path), user, password)
                base = b; rel = path; listing = l
                if (key != null) hostKey = key
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = connectError(e)
            } finally {
                busy = null
            }
        }
    }
    val reset = { base = null; listing = null; rel = ""; error = null }
    SubPage(if (existing != null) str(R.string.srv_reconnect) else str(R.string.net_folder), onBack,
        subtitle = str(R.string.net_folder_body)) {
        if (existing == null) item {
            Segmented(listOf("SMB", "SFTP", "FTP", "WebDAV"), NET_KINDS.indexOf(kind), { kind = NET_KINDS[it]; reset() }, enabled = busy == null)
        }
        item { Text(netHelp(kind), fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp)) }
        item {
            SvcSection(str(R.string.net_where), null) {
                NbTextField(address, { address = it; reset() }, netHint(kind), mono = true, leading = LineIcons.Network)
                NbTextField(user, { user = it; reset() }, if (kind == SourceKind.SMB) str(R.string.net_user_domain) else str(R.string.srv_user))
                NbTextField(password, { password = it; reset() }, str(R.string.srv_password), password = true)
                if (address.trim().startsWith("http://", true) && !looksLocal(address))
                    Text(str(R.string.srv_http_warn), fontSize = 12.sp, color = Nb.warn)
            }
        }
        if (listing == null) item {
            Actions {
                TextAction(str(R.string.net_test_pick), {
                    val parsed = runCatching { NetAddress.parse(address, kind) }
                    parsed.onSuccess { a -> if (existing == null) kind = a.kind; browse(a, "") }
                        .onFailure { error = it.message }
                }, enabled = busy == null && address.isNotBlank())
            }
        }
        item { Status(busy, error?.let { false to it }, Nb.network) }
        val l = listing
        val b = base
        if (l != null && b != null) {
            item {
                SvcSection(str(R.string.net_music_folder), str(R.string.net_music_folder_body)) {
                    Text(b.child(rel).toString(), fontFamily = Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 2)
                    if (l.second > 0) Text(qty(R.plurals.net_songs_here, l.second, l.second), fontSize = 12.sp, color = Nb.muted)
                    if (rel.isNotEmpty()) Text(str(R.string.net_up), color = Nb.accent, fontSize = 14.sp, modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = busy == null) { browse(b, rel.substringBeforeLast('/', "")) }.padding(vertical = 8.dp))
                    l.first.forEach { f ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = busy == null) { browse(b, if (rel.isEmpty()) f.name else "$rel/${f.name}") }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(LineIcons.Folder, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                            Text(f.name, color = Nb.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (l.first.isEmpty()) Text(str(R.string.net_no_subfolders), color = Nb.muted, fontSize = 13.sp)
                    hostKey?.let { Text(str(R.string.net_fingerprint, it), fontFamily = Mono, fontSize = 10.sp, color = Nb.muted, maxLines = 2) }
                    Actions {
                        TextAction(str(R.string.net_use_folder), {
                            busy = str(R.string.saving)
                            scope.launch {
                                try {
                                    library.addNetworkFolder(if (rel.isEmpty()) b else b.child(rel), user, password, hostKey)
                                    onDone()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = connectError(e)
                                } finally {
                                    busy = null
                                }
                            }
                        }, enabled = busy == null)
                    }
                }
            }
        }
    }
}

/** La fuente que se vuelve a conectar (la base de datos se lee fuera del hilo de la pantalla). */
@Composable
private fun existingSource(library: Library, sourceId: Long?): app.nimbeat.library.db.SourceRow? {
    if (sourceId == null) return null
    val rows by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    return rows.firstOrNull { it.id == sourceId }
}

@Composable
private fun Status(busy: String?, result: Pair<Boolean, String>?, color: androidx.compose.ui.graphics.Color) {
    when {
        busy != null -> Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
            Text(busy, fontSize = 13.sp, color = Nb.soft)
        }
        result != null -> if (result.first) Banner(result.second, color = Nb.phone) else Banner(result.second)
    }
}

/** ¿Es una dirección de la casa (IP privada o nombre sin dominio)? Entonces http sin cifrar no preocupa tanto. */
internal fun looksLocal(url: String): Boolean {
    val host = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
    return host.isEmpty() || host == "localhost" || !host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") ||
        host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("127.") ||
        Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host)
}
