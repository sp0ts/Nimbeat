package app.nimbeat.ui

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
    is ServerAuthException, is NetAuthException -> e.message ?: "Usuario o clave no válidos"
    is java.net.UnknownHostException -> "No se encontró el servidor. Revisa la dirección."
    is java.net.ConnectException, is java.net.NoRouteToHostException -> "El servidor no responde. ¿Está encendido y en la misma red?"
    is java.net.SocketTimeoutException, is kotlinx.coroutines.TimeoutCancellationException -> "El servidor tardó demasiado en responder."
    is javax.net.ssl.SSLException -> "No se pudo establecer la conexión segura (certificado HTTPS)."
    is ServerException -> e.message ?: "El servidor respondió con un error"
    else -> e.message?.takeIf { it.isNotBlank() } ?: "No se pudo conectar"
}

private fun serverHint(kind: String) = when (kind) {
    SourceKind.SUBSONIC -> "http://192.168.1.10:4533"
    SourceKind.JELLYFIN -> "http://192.168.1.10:8096"
    else -> ""
}

private fun serverHelp(kind: String) = when (kind) {
    SourceKind.SUBSONIC -> "Navidrome, Airsonic, Gonic, Ampache o cualquier servidor compatible con Subsonic. La dirección es la misma que abres en el navegador."
    SourceKind.JELLYFIN -> "La dirección de tu Jellyfin (la que abres en el navegador) y tu usuario."
    else -> "Inicias sesión en la página de Plex con tu cuenta; Nimbeat no ve tu contraseña. Después eliges el servidor."
}

/** Ajustes › Fuentes › Conectar un servidor: Navidrome/Subsonic, Jellyfin o Plex. Con [sourceId], vuelve a iniciar sesión. */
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
    SubPage(if (existing != null) "Volver a conectar" else "Conectar un servidor", onBack, step = "01", stepColor = Nb.server,
        subtitle = "Tu propio servidor de música, en casa o en internet. La música se escucha por streaming y se puede descargar.") {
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
            OptionCard("Servidor", null) {
                NbTextField(url, { url = it.trim(); result = null }, "Dirección · " + serverHint(kind), mono = true, leading = LineIcons.Server)
                NbTextField(user, { user = it; result = null }, "Usuario")
                NbTextField(password, { password = it; result = null }, "Clave", password = true)
                if (url.startsWith("http://", true) && !looksLocal(url))
                    Text("Esta dirección no va cifrada (http). Si el servidor está en internet, conviene usar https.", fontSize = 12.sp, color = Nb.warn)
            }
        }
        item {
            val ready = busy == null && url.isNotBlank() && user.isNotBlank()
            Actions {
                TextAction("Probar", {
                    run("Probando…") { library.servers.test(kind, url, user, password).let { i -> "Funciona: ${i.product} ${i.version}".trim() + " · " + i.name } }
                }, enabled = ready, color = Nb.soft)
                TextAction("Conectar", {
                    run("Conectando…") { library.connectServer(kind, url, user, password); onDone(); null }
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
            busy = "Buscando tus servidores…"
            servers = library.servers.plexAuth.servers(t)
            busy = null
        } catch (e: CancellationException) {
            if (e is kotlinx.coroutines.TimeoutCancellationException) { error = "Se acabó el tiempo para confirmar en Plex."; pin = null } else throw e
        } catch (e: Exception) {
            error = connectError(e); busy = null
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        error?.let { Banner(it) }
        val list = servers
        when {
            list != null -> OptionCard("Elige el servidor", if (list.isEmpty()) "Tu cuenta de Plex no tiene servidores." else "Se prueba primero la dirección de la casa y luego la de internet.") {
                list.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = busy == null) {
                        busy = "Conectando con ${s.name}…"; error = null
                        scope.launch {
                            try {
                                val uri = library.servers.plexAuth.reachable(s) ?: throw java.io.IOException("${s.name} no responde en ninguna de sus direcciones.")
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
                            Text(s.connections.count { it.local }.let { l -> if (l > 0) "En la casa y por internet" else "Por internet" },
                                fontSize = 12.sp, color = Nb.muted)
                        }
                        Text("›", color = Nb.muted, fontSize = 18.sp)
                    }
                }
            }
            pin != null -> OptionCard("Confirma en Plex", "Se abrió la página de Plex. Inicia sesión y acepta; esta pantalla sigue sola.") {
                Text(pin!!.code, fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Actions {
                    TextAction("Abrir de nuevo", { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pin!!.authUrl))) } }, color = Nb.soft)
                    TextAction("Cancelar", { pin = null }, color = Nb.muted)
                }
            }
            else -> AddButton("Iniciar sesión en Plex", {
                busy = "Abriendo Plex…"; error = null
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
    SourceKind.SMB -> "Carpeta compartida de Windows, macOS o un NAS (Synology, QNAP…). La dirección lleva el equipo y la carpeta compartida. Para entrar como invitado, deja el usuario vacío."
    SourceKind.SFTP -> "Por SSH, en un NAS, un PC con Linux o un servidor. La primera vez se recuerda la huella del servidor; si cambia, Nimbeat no envía la clave."
    SourceKind.FTP -> "FTP o FTPS (ftps://). Sin usuario entra como anónimo."
    else -> "Nextcloud, ownCloud, un NAS u otro servidor WebDAV. Usa https si el servidor está en internet."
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
        busy = "Leyendo la carpeta…"; error = null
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
    SubPage(if (existing != null) "Volver a conectar" else "Carpeta de red", onBack, step = "01", stepColor = Nb.network,
        subtitle = "Música en un NAS o un PC de la casa. Se lee como una carpeta más: etiquetas, portadas y letras.") {
        if (existing == null) item {
            Segmented(listOf("SMB", "SFTP", "FTP", "WebDAV"), NET_KINDS.indexOf(kind), { kind = NET_KINDS[it]; reset() }, enabled = busy == null)
        }
        item { Text(netHelp(kind), fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp)) }
        item {
            OptionCard("Dónde está", null) {
                NbTextField(address, { address = it; reset() }, netHint(kind), mono = true, leading = LineIcons.Network)
                NbTextField(user, { user = it; reset() }, if (kind == SourceKind.SMB) "Usuario (o DOMINIO\\usuario)" else "Usuario")
                NbTextField(password, { password = it; reset() }, "Clave", password = true)
                if (address.trim().startsWith("http://", true) && !looksLocal(address))
                    Text("Esta dirección no va cifrada (http). Si el servidor está en internet, conviene usar https.", fontSize = 12.sp, color = Nb.warn)
            }
        }
        if (listing == null) item {
            Actions {
                TextAction("Probar y elegir carpeta", {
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
                OptionCard("Carpeta de música", "Elige la carpeta donde está tu música; se leen también sus subcarpetas.") {
                    Text(b.child(rel).toString(), fontFamily = Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 2)
                    if (l.second > 0) Text("${l.second} canciones directamente aquí (más las de las subcarpetas)", fontSize = 12.sp, color = Nb.muted)
                    if (rel.isNotEmpty()) Text("↑ Subir", color = Nb.accent, fontSize = 14.sp, modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = busy == null) { browse(b, rel.substringBeforeLast('/', "")) }.padding(vertical = 8.dp))
                    l.first.forEach { f ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = busy == null) { browse(b, if (rel.isEmpty()) f.name else "$rel/${f.name}") }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(LineIcons.Folder, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                            Text(f.name, color = Nb.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (l.first.isEmpty()) Text("Sin subcarpetas", color = Nb.muted, fontSize = 13.sp)
                    hostKey?.let { Text("Huella del servidor: $it", fontFamily = Mono, fontSize = 10.sp, color = Nb.muted, maxLines = 2) }
                    Actions {
                        TextAction("Usar esta carpeta", {
                            busy = "Guardando…"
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
