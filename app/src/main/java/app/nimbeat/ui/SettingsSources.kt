package app.nimbeat.ui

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
    subtitle: String? = null, state: androidx.compose.foundation.lazy.LazyListState? = null,
    action: (@Composable () -> Unit)? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(), state = state ?: androidx.compose.foundation.lazy.rememberLazyListState(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Column(Modifier.padding(start = 0.dp)) { SubpageHeader(title, onBack, step, stepColor, subtitle, action) } }
        content()
    }
}

// ---------------------------------------------------------------- 01 Fuentes y cuentas

@Composable
internal fun SourcesPage(library: Library, onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val login by library.dropbox.state.collectAsState()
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
    SubPage("Fuentes y cuentas", onBack, step = "01",
        subtitle = "De dónde sale tu música. Nimbeat lee las etiquetas y arma la biblioteca; los archivos no se tocan.",
        state = list, action = { IconTap(LineIcons.Plus, "Agregar una fuente", { scope.launch { list.animateScrollToItem(list.layoutInfo.totalItemsCount - 1) } }) }) {
        if (trouble.isNotEmpty()) item { SectionLabel("Necesitan atención", Modifier.padding(top = 0.dp)) }
        trouble.forEach { s -> item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = { reconnect(s) }) } }
        if (local.isNotEmpty()) item { SectionLabel("En el teléfono", Modifier.padding(top = 0.dp)) }
        local.forEach { s -> item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = connectDropbox) } }
        if (cloud.isNotEmpty()) item { SectionLabel("Nube y streaming", Modifier.padding(top = 0.dp)) }
        (cloud + own).forEachIndexed { i, s ->
            if (i == cloud.size) item { SectionLabel("Servidores y red de la casa", Modifier.padding(top = 0.dp)) }
            item(key = s.id) { SourceCard(library, s, scans[s.id], onOptions = { open(optionsOf(s)) }, onReconnect = { reconnect(s) }) }
        }
        item {
            when (val l = login) {
                DropboxConnector.State.Waiting -> NbCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Esperando el login de Dropbox en el navegador…", color = Nb.soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextAction("Cancelar", { library.dropbox.reset() })
                    }
                }
                DropboxConnector.State.Working -> NbCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Nb.accent, strokeWidth = 2.dp)
                        Text("Conectando con Dropbox…", color = Nb.soft, fontSize = 13.sp)
                    }
                }
                is DropboxConnector.State.Failed -> Banner(l.message)
                is DropboxConnector.State.Choose -> DropboxFolderDialog(library, l.account)
                DropboxConnector.State.Idle -> Unit
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                AddButton("Agregar carpeta del teléfono", { picker.launch(null) })
                AddButton("Conectar Dropbox", connectDropbox)
                if (tidal.available && !tidal.connected) AddButton("Conectar Tidal", { open(SettingsPage.TidalLogin) })
                AddButton("Conectar un servidor", { open(SettingsPage.ConnectServer()) })
                AddButton("Agregar carpeta de red", { open(SettingsPage.AddNetwork()) })
                if (login is DropboxConnector.State.Failed) Actions { TextAction("Cerrar el aviso", { library.dropbox.reset() }) }
                if (sources.size > 1) Actions { TextAction("Actualizar todo", { library.scanAll() }) }
                Text("Servidor: Navidrome, Subsonic, Jellyfin o Plex. Carpeta de red: SMB, SFTP, FTP o WebDAV (un NAS o un PC de la casa).",
                    fontSize = 12.sp, lineHeight = 18.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

private fun scanStatus(s: SourceRow, scan: ScanState?): String = when (scan?.phase) {
    ScanState.Phase.LISTING -> "Buscando archivos… ${scan.done}"
    ScanState.Phase.READING -> "Leyendo etiquetas: ${scan.done} de ${scan.total}"
    ScanState.Phase.DONE -> "Listo: ${scan.detail}" + if (scan.total > 0) " (${scan.total} leídos)" else " (sin cambios)"
    ScanState.Phase.CANCELLED, ScanState.Phase.ERROR -> scan.detail
    null -> (if (hasNoFolders(s.kind)) plural(s.files, "canción", "canciones") else "${thousands(s.files)} archivos") +
        (s.lastError?.let { " · último error: $it" } ?: "")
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
            if (scan?.running == true) TextAction("Cancelar", { library.cancel(s.id) }) else TextAction("Actualizar", { library.scan(s.id) })
            TextAction("Opciones", onOptions)
            if (needsReconnect(s, scan)) TextAction("Reconectar", onReconnect)
        }
    }
}

private fun needsReconnect(s: SourceRow, scan: ScanState?) = scan?.running != true && when (s.kind) {
    SourceKind.DROPBOX -> s.lastError == DropboxSource.RECONNECT || scan?.detail == DropboxSource.RECONNECT
    SourceKind.TIDAL -> (scan?.detail ?: s.lastError)?.contains("caducó") == true
    in SourceKind.SERVERS -> (scan?.detail ?: s.lastError) == app.nimbeat.library.server.Servers.RECONNECT ||
        (scan?.phase == ScanState.Phase.ERROR || s.lastError != null) && (scan?.detail ?: s.lastError).orEmpty().contains("clave", true)
    in SourceKind.NETWORK -> (scan?.phase == ScanState.Phase.ERROR || s.lastError != null) &&
        (scan?.detail ?: s.lastError).orEmpty().let { it.contains("clave", true) || it.contains("huella", true) }
    else -> false
}

@Composable
private fun SourceHeading(s: SourceRow) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(kindIcon(s.kind), null, tint = kindColor(s.kind), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(sourceTitle(s), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when (s.kind) {
                SourceKind.LOCAL -> "Carpeta del teléfono"; SourceKind.TIDAL -> "Tu cuenta · streaming"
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
        ThinProgress(scan.done.toFloat() / scan.total, color = kindColor(s.kind))
        Text("Los álbumes aparecen mientras se leen. Si se corta, sigue donde quedó.", fontSize = 12.sp, color = Nb.muted)
    } else if (scan?.running == true) ThinProgress(null, color = kindColor(s.kind))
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
    SubPage(when { s == null -> ""; s.kind == SourceKind.LOCAL -> "Carpeta"; s.kind in SourceKind.NETWORK -> "Carpeta de red"; else -> kindName(s.kind) },
        onBack, step = "01", stepColor = s?.let { kindColor(it.kind) } ?: Nb.accent) {
        if (s == null) return@SubPage
        val scan = scans[s.id]
        item {
            NbCard(spacing = 6.dp) {
                SourceHeading(s)
                ScanLines(s, scan)
                Actions {
                    if (scan?.running == true) TextAction("Cancelar", { library.cancel(s.id) }) else TextAction("Actualizar", { library.scan(s.id) })
                    if (s.kind in SourceKind.SERVERS) TextAction("Cambiar usuario o clave", { open(SettingsPage.ConnectServer(s.id)) }, color = Nb.soft)
                    if (s.kind in SourceKind.NETWORK) TextAction("Cambiar usuario o clave", { open(SettingsPage.AddNetwork(s.id)) }, color = Nb.soft)
                }
            }
        }
        if (s.kind in SourceKind.SERVERS) item {
            Text("La música la ordena el servidor: artista, álbum y portadas salen de él. Sus playlists se copian aquí y se actualizan solas (solo lectura).",
                fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
        if (s.kind !in SourceKind.SERVERS) item {
            Text("Solo para esta fuente. Cambiar una opción reordena al instante, sin volver a escanear.",
                fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
        item(key = "name" + s.id) {
            var name by remember(s.id) { mutableStateOf(s.label.orEmpty()) }
            OptionCard("Nombre", "Cómo se llama esta biblioteca en Inicio, en Biblioteca y en el selector. Vacío: el nombre de la carpeta.") {
                NbTextField(name, { name = it.take(40) }, libraryName(s.copy(label = null)))
                Actions {
                    TextAction("Guardar", { library.setLabel(s.id, name.trim().ifEmpty { null }) }, enabled = name.trim() != s.label.orEmpty())
                    if (s.label != null) TextAction("Volver al original", { name = ""; library.setLabel(s.id, null) }, color = Nb.muted)
                }
            }
        }
        if (s.kind !in SourceKind.SERVERS) item {
            val byFolders = s.organizeBy == Organize.FOLDERS
            OptionCard("Organizar por", "De dónde salen artista, álbum, número y título.") {
                Segmented(listOf("Etiquetas", "Carpetas"), if (byFolders) 1 else 0,
                    { library.setOrganizeBy(s.id, if (it == 1) Organize.FOLDERS else Organize.TAGS) }, enabled = !regrouping)
                OptionNote(if (byFolders) "Artista/Álbum/NN - Título. Lo nuevo aparece con el listado, en segundos; las etiquetas solo completan duración, calidad y disco."
                           else "Lo que dicen las etiquetas de cada archivo. Si un archivo no tiene, se usa la ruta.")
                sample?.let { i -> OrganizeExample(i, byFolders) }
            }
        }
        if (s.kind !in SourceKind.SERVERS) item {
            val embedded = s.coverFrom == Cover.EMBEDDED
            OptionCard("Portada", "Cuál usar primero. Si falta, se usa la otra.") {
                Segmented(listOf("Imagen de la carpeta", "Incrustada"), if (embedded) 1 else 0,
                    { library.setCoverFrom(s.id, if (it == 1) Cover.EMBEDDED else Cover.FOLDER) }, enabled = scan?.running != true)
                OptionNote(if (embedded) "La que trae la primera canción de cada álbum. Al cambiar se lee una canción por álbum."
                           else "cover, folder, front o album en la carpeta del álbum. Al cambiar se baja una imagen por álbum.")
            }
        }
        item {
            Column(Modifier.padding(top = 6.dp)) {
                Actions {
                    TextAction(if (confirm) "¿Seguro? Quitar" else "Quitar esta fuente", { if (confirm) library.remove(s.id) else confirm = true }, color = Nb.danger)
                    if (confirm) TextAction("No", { confirm = false })
                }
                Text("Las canciones descargadas de esta fuente también se borran. Tus archivos no se tocan.",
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
        title = { Text("Carpeta de música", color = Nb.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${account.displayName} · ${account.email}", color = Nb.muted, fontSize = 12.sp)
                Text(path.ifEmpty { "/ (todo Dropbox)" }, fontFamily = Mono, fontWeight = FontWeight.Bold, color = Nb.text, fontSize = 13.sp)
                val r = listing
                when {
                    r == null -> CircularProgressIndicator(Modifier.size(24.dp), color = Nb.accent)
                    r.isFailure -> Text("No se pudo leer la carpeta: ${r.exceptionOrNull()?.message}", color = Nb.warn, fontSize = 13.sp)
                    else -> {
                        val l = r.getOrThrow()
                        if (l.audioFiles > 0) Text("${l.audioFiles} canciones directamente aquí (más las de las subcarpetas)", color = Nb.muted, fontSize = 12.sp)
                        LazyColumn(Modifier.height(300.dp)) {
                            if (path.isNotEmpty()) item {
                                Text("↑ Subir", color = Nb.accent, modifier = Modifier.fillMaxWidth()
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
                            if (l.folders.isEmpty()) item { Text("Sin subcarpetas", color = Nb.muted, fontSize = 13.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { library.addDropbox(account, path) }) { Text("Usar esta carpeta", color = Nb.accent) } },
        dismissButton = { TextButton(onClick = { library.cancelDropbox(account.accountId) }) { Text("Cancelar", color = Nb.soft) } },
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
    SubPage("Almacenamiento", onBack, step = "03", subtitle = "Lo que Nimbeat guarda en el teléfono para la música de la nube.") {
        item {
            OptionCard("Calidad de las descargas", "La que se usa al descargar. En un álbum o una playlist puedes elegir otra al tocar Descargar.") {
                val all = app.nimbeat.library.DownloadQuality.entries
                Segmented(all.map { it.label }, all.indexOf(quality), { i -> quality = all[i]; library.downloadQuality = quality })
                OptionNote(quality.detail + when (quality) {
                    app.nimbeat.library.DownloadQuality.MAX -> "."
                    app.nimbeat.library.DownloadQuality.MID -> ". Lo que ya es FLAC calidad CD o con pérdida queda igual; DSD pasa a FLAC 24 bits."
                    app.nimbeat.library.DownloadQuality.LOW -> ". Lo que ya viene con pérdida (MP3, AAC) no se vuelve a comprimir."
                })
                Text("Se convierte en el teléfono después de bajar el archivo. Tidal se descarga de a una canción.", fontSize = 12.sp, color = Nb.muted)
            }
        }
        item {
            OptionCard("Sin conexión", "Lo descargado con Descargar. Android no lo borra y no cuenta en el límite de la caché. Lo de Tidal se borra al cerrar sesión.") {
                Text("${usage.files} canciones · ${bytes(usage.bytes)}", fontFamily = Mono, fontSize = 13.sp, color = Nb.text)
                // Cuánto hay de cada calidad (lo de antes de la dev40 es el original).
                val groups = byQuality.groupBy { app.nimbeat.library.DownloadQuality.of(it.quality) }
                if (groups.size > 1 || groups.keys.any { it != app.nimbeat.library.DownloadQuality.MAX }) app.nimbeat.library.DownloadQuality.entries.forEach { q ->
                    val g = groups[q] ?: return@forEach
                    Row {
                        Text(q.label, fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                        Text("${g.sumOf { it.files }} · ${bytes(g.sumOf { it.bytes })}", fontFamily = Mono, fontSize = 12.sp, color = Nb.text)
                    }
                }
                val others = byQuality.filter { app.nimbeat.library.DownloadQuality.of(it.quality) != quality }.sumOf { it.files }
                if (others > 0) Actions { TextAction("Convertir lo descargado a ${quality.label}", { convertAsk = quality }) }
                if (dl.active) {
                    Text("Descargando ${dl.current} · faltan ${dl.queued}", color = Nb.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ThinProgress(null)
                }
                if (dl.failed > 0) Text("No se pudieron descargar ${dl.failed}: ${dl.lastError}", color = Nb.warn, fontSize = 12.sp)
            }
        }
        item {
            OptionCard("Caché de lo escuchado", "Lo que se reproduce desde la nube queda guardado para la próxima vez. Al llenarse se borra lo menos escuchado.") {
                Row {
                    Text("Usado", fontSize = 13.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                    Text("${bytes(used)} de ${limit / 1024} GB", fontFamily = Mono, fontSize = 12.sp, color = Nb.text)
                }
                ThinProgress(if (limit > 0) used.toFloat() / (limit shl 20) else 0f)
                Spacer(Modifier.height(4.dp))
                Text("Límite", fontSize = 12.sp, color = Nb.muted)
                Segmented(CACHE_OPTIONS.map { "${it / 1024} GB" }, CACHE_OPTIONS.indexOf(limit).coerceAtLeast(0), { i ->
                    limit = CACHE_OPTIONS[i]; library.streamCacheLimitMb = limit; refresh++
                })
                Actions { TextAction("Vaciar caché", { library.clearStreamCache(); refresh++ }) }
            }
        }
        item {
            OptionCard("Descargar solo con Wi-Fi", "Esperar a una red Wi-Fi para bajar.", soon = "Más adelante") {}
        }
    }
    convertAsk?.let { q ->
        val others = byQuality.filter { app.nimbeat.library.DownloadQuality.of(it.quality) != q }.sumOf { it.files }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { convertAsk = null }, containerColor = Nb.surface,
            title = { Text("¿Pasar todo a ${q.label}?", color = Nb.text, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(buildString {
                    append("Se rehacen ${thousands(others)} descargas en ${q.label}. ")
                    append(if (q == app.nimbeat.library.DownloadQuality.MAX) "Para volver al original hay que bajarlas otra vez de la nube."
                           else "Se convierte desde el archivo que ya está en el teléfono, sin volver a bajarlo, salvo que haga falta más calidad.")
                    append(" Mientras tanto se sigue escuchando lo que hay.")
                }, color = Nb.soft, fontSize = 14.sp, lineHeight = 20.sp)
            },
            confirmButton = { TextAction("Convertir", { library.downloads.convertAll(q); convertAsk = null }) },
            dismissButton = { TextAction("Cancelar", { convertAsk = null }, color = Nb.muted) },
        )
    }
}

/** Un archivo real de la fuente: qué sale de la ruta y qué de las etiquetas en cada modo (D-122). */
@Composable
private fun OrganizeExample(i: app.nimbeat.library.db.InstanceEntity, byFolders: Boolean) {
    val v = if (byFolders) app.nimbeat.library.Librarian.fromFoldersOf(i) else i
    Column(Modifier.fillMaxWidth().background(Nb.bg, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(i.path, fontFamily = Mono, fontSize = 11.sp, color = Nb.muted, maxLines = 2)
        listOf("Artista" to v.albumArtist.ifBlank { v.artist }, "Álbum" to v.album, "Título" to (if (v.number > 0) "${v.number}. " else "") + v.title).forEach { (k, value) ->
            Row {
                Text(k, fontSize = 12.sp, color = Nb.soft, modifier = Modifier.width(64.dp))
                Text(value.ifBlank { "—" }, fontSize = 12.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
