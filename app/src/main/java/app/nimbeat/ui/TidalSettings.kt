package app.nimbeat.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.nimbeat.library.Library
import app.nimbeat.library.tidal.DeviceLogin
import app.nimbeat.library.tidal.PkceLogin
import app.nimbeat.library.tidal.TidalApi
import app.nimbeat.library.tidal.TidalQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Ajustes › Fuentes y cuentas › Tidal y su inicio de sesión (D-132, ronda 3 de la maqueta de Tidal).

/** La cuenta de Tidal: sincronización, qué entra, me gusta en las dos direcciones, calidad y quitar. */
@Composable
internal fun TidalSettingsPage(library: Library, onBack: () -> Unit, onLogin: () -> Unit) {
    val tidal = library.tidal
    val s by tidal.state.collectAsState()
    val changes by remember { tidal.changes(30) }.collectAsState(emptyList())
    var followAlbums by remember { mutableStateOf(tidal.followAlbums) }
    var wifi by remember { mutableStateOf(tidal.wifiQuality) }
    var mobile by remember { mutableStateOf(tidal.mobileQuality) }
    var preferTidal by remember { mutableStateOf(tidal.preferTidal) }
    var confirm by remember { mutableStateOf(false) }
    var showSyncIssues by remember { mutableStateOf(false) }
    val qualities = listOf(TidalQuality.HI_RES, TidalQuality.LOSSLESS, TidalQuality.HIGH)
    SubPage("Tidal", onBack, step = "01", stepColor = Nb.tidal,
        subtitle = "Tu cuenta de Tidal como una fuente más: lo que tiene me gusta o sigues entra a la biblioteca y suena por el motor de Nimbeat.") {
        if (!s.available) {
            item { Banner("Este APK no tiene ningún método de acceso a Tidal configurado. Instala una versión con acceso web o con código.") }
            return@SubPage
        }
        if (!s.connected) {
            item {
                OptionCard("Conectar tu cuenta", "Inicias sesión en la página de Tidal: Nimbeat nunca ve tu contraseña. Necesitas una suscripción activa.") {
                    AddButton("Conectar Tidal", onLogin)
                }
            }
            item {
                Text("Tidal usa su API no oficial (la de sus apps). Puede cambiar sin aviso y entonces hay que actualizar Nimbeat.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp))
            }
            return@SubPage
        }
        item {
            NbCard(spacing = 6.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(LineIcons.Tidal, null, tint = Nb.tidal, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Cuenta conectada", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        Text(if (s.hiRes) "inicio de sesión web · hasta Hi-Res" else "conectada con un código · hasta calidad CD",
                            fontSize = 12.sp, color = Nb.muted)
                    }
                }
                val syncStatus = if (!s.syncing && s.syncIssues.isNotEmpty()) "Sincronización incompleta" else syncLabel(s)
                Text(syncStatus + if (!s.syncing) " · cada 15 min y al abrir la app" else "", fontSize = 13.sp,
                    color = if (s.error != null || s.syncIssues.isNotEmpty()) Nb.warn else Nb.soft)
                s.error?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.warn) }
                if (s.syncing) ThinProgress(null, color = Nb.tidal)
                Actions {
                    TextAction("Sincronizar ahora", { tidal.syncNow() }, enabled = !s.syncing)
                    if (!s.hiRes && tidal.pkceAvailable) TextAction("Pasar a Hi-Res", onLogin)
                    TextAction("Cerrar sesión", { tidal.logout() }, color = Nb.soft)
                }
            }
        }
        if (s.syncIssues.isNotEmpty()) {
            item {
                OptionCard("Elementos no sincronizados (${s.syncIssues.size})", null) {
                    TextAction(if (showSyncIssues) "Ocultar lista" else "Mostrar lista", { showSyncIssues = !showSyncIssues })
                }
            }
            if (showSyncIssues) items(s.syncIssues.size) { index ->
                val issue = s.syncIssues[index]
                NbCard(spacing = 4.dp, padding = 12.dp) {
                    Text(issue.name, fontSize = 14.sp, color = Nb.text)
                    Text("${issue.kind} · ${issue.reason}", fontSize = 12.sp, color = Nb.warn)
                }
            }
        }
        item {
            OptionCard("Qué entra a tu biblioteca",
                "Siempre entra lo que tiene me gusta o sigues en Tidal. Para sacar algo, quítale el me gusta: también se quita en Tidal.") {
                CountLine("Canciones con me gusta", s.tracks)
                CountLine("Álbumes con me gusta", s.albums)
                CountLine("Artistas que sigues", s.artists)
                CountLine("Tus playlists de Tidal", s.playlists)
                Text("Tus playlists de Tidal se ven en Biblioteca › Playlists y se actualizan solas; para editar una, usa Duplicar para editar.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted)
            }
        }
        item {
            OptionCard("Al seguir un artista", null) {
                Segmented(listOf("Solo el artista", "También sus álbumes"), if (followAlbums) 1 else 0, {
                    followAlbums = it == 1; tidal.followAlbums = followAlbums
                })
                OptionNote(if (followAlbums) "Entra toda su discografía de Tidal, y cada álbum nuevo que saque."
                    else "El artista aparece en tu biblioteca y sus lanzamientos nuevos te llegan en el catálogo. Sus álbumes los agregas tú.")
            }
        }
        item {
            OptionCard("Me gusta en las dos direcciones",
                "Un me gusta o un seguir que pones en Nimbeat se escribe en tu cuenta de Tidal al instante. Lo que haces en la app o la web de Tidal llega aquí en la siguiente sincronización.") {
                if (changes.isEmpty()) Text("Todavía no hay cambios.", fontSize = 13.sp, color = Nb.soft)
                changes.take(12).forEach { c -> ChangeLine(c) }
                Text("→ de Nimbeat a Tidal · ← de Tidal a Nimbeat. Sin conexión, los cambios esperan y se envían después.",
                    fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted)
            }
        }
        item {
            OptionCard("Calidad con Wi-Fi", "La más alta que tenga la canción, hasta este límite." + if (!s.hiRes) " Con la cuenta conectada por código, el máximo es calidad CD." else "") {
                Segmented(qualities.map(TidalQuality::label), qualities.indexOf(wifi).coerceAtLeast(0), { wifi = qualities[it]; tidal.wifiQuality = wifi })
            }
        }
        item {
            OptionCard("Calidad con datos móviles", "Hi-Res gasta unos 70 MB por canción; calidad CD, unos 30 MB.") {
                Segmented(qualities.map(TidalQuality::label), qualities.indexOf(mobile).coerceAtLeast(0), { mobile = qualities[it]; tidal.mobileQuality = mobile })
            }
        }
        item {
            OptionCard("Si la canción también está en tu biblioteca", null) {
                Segmented(listOf("Preferir mi copia", "Preferir Tidal"), if (preferTidal) 1 else 0, { preferTidal = it == 1; tidal.preferTidal = preferTidal })
                OptionNote(if (preferTidal) "Suena desde Tidal aunque la tengas, salvo que no haya conexión: entonces suena tu copia."
                    else "Orden de D-53: descargada, luego la de mayor calidad, luego la fuente más rápida. Tidal queda de respaldo.")
            }
        }
        item {
            OptionCard("Sin conexión", "Las canciones de Tidal no se descargan. En playlists y en la cola se saltan cuando no hay internet, y se ven atenuadas. Lo escuchado queda un tiempo en la caché de streaming.") {}
        }
        item {
            OptionCard("Quitar Tidal", "Sale de tu biblioteca lo que solo estaba en Tidal. Tus playlists lo conservan como no disponible y tus me gusta siguen en tu cuenta de Tidal.") {
                Actions {
                    if (!confirm) TextAction("Quitar Tidal", { confirm = true }, color = Nb.danger)
                    else {
                        TextAction("¿Seguro? Quitar", { s.sourceId?.let(library::remove); confirm = false; onBack() }, color = Nb.danger)
                        TextAction("Cancelar", { confirm = false })
                    }
                }
            }
        }
    }
}

@Composable
private fun CountLine(label: String, n: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f))
        Text(thousands(n), fontFamily = Mono, fontSize = 13.sp, color = Nb.soft)
    }
}

private val changeTime = SimpleDateFormat("d MMM HH:mm", Locale("es"))

@Composable
private fun ChangeLine(c: app.nimbeat.library.db.TidalChangeEntity) {
    val verb = when (c.kind) {
        "artists" -> if (c.on) "Seguir" else "Dejar de seguir"
        else -> if (c.on) "Me gusta" else "Quitaste me gusta"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (c.outbound) "→" else "←", fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = if (c.outbound) Nb.accent else Nb.tidal, modifier = Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("$verb · ${c.title}", fontSize = 13.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(changeTime.format(Date(c.at)) + when {
                c.pending -> " · esperando conexión"
                c.error != null -> " · Tidal no lo aceptó: ${c.error}"
                else -> ""
            }, fontSize = 11.sp, color = if (c.error != null) Nb.warn else Nb.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- inicio de sesión

/**
 * Conectar Tidal. Principal: la página de inicio de sesión de Tidal dentro de la app (hasta Hi-Res); Nimbeat solo
 * recibe el código de vuelta, nunca la contraseña. Respaldo discreto: un código para confirmar en link.tidal.com.
 */
@Composable
internal fun TidalLoginPage(library: Library, onBack: () -> Unit, onDone: () -> Unit) {
    val tidal = library.tidal
    var useCode by remember(tidal) { mutableStateOf(!tidal.pkceAvailable && tidal.deviceAvailable) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val web = remember(tidal, useCode) { if (!useCode && tidal.pkceAvailable) tidal.startPkceLogin() else null }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            SubpageHeader("Conectar Tidal", onBack, step = "01", stepColor = Nb.tidal)
        }
        when {
            working -> Busy("Conectando con tu cuenta de Tidal…")
            useCode -> DeviceCodeLogin(library, onDone) { useCode = false }
            web == null -> Box(Modifier.padding(16.dp)) { Banner("Tidal no está disponible en este APK.") }
            else -> {
                error?.let { Box(Modifier.padding(horizontal = 16.dp)) { Banner(it) } }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Inicia sesión en la página de Tidal. Nimbeat no ve tu contraseña.", fontSize = 12.sp, color = Nb.muted,
                        modifier = Modifier.weight(1f).padding(start = 12.dp))
                    if (tidal.deviceAvailable) TextAction("¿No carga? Conectar con un código", { useCode = true }, color = Nb.soft)
                }
                LoginWebView(web) { redirect ->
                    working = true
                    scope.launch {
                        try {
                            library.tidal.finishPkceLogin(web, redirect)
                            onDone()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            working = false
                            error = "No se pudo conectar: " + tidalError(e)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Busy(text: String) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), color = Nb.tidal, strokeWidth = 2.dp)
        Text(text, fontSize = 14.sp, color = Nb.soft)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginWebView(login: PkceLogin, onRedirect: (String) -> Unit) {
    var done by remember { mutableStateOf(false) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            // Sesión de navegador limpia: cada conexión empieza en la página de inicio de sesión de Tidal.
            CookieManager.getInstance().removeAllCookies(null)
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    private fun check(target: String): Boolean {
                        if (!TidalApi.isPkceRedirect(target)) return false
                        if (!done) { done = true; onRedirect(target) }
                        return true
                    }
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        request.isForMainFrame && check(request.url.toString())
                    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                        if (check(url)) view.stopLoading() else super.onPageStarted(view, url, favicon)
                    }
                }
                loadUrl(login.url)
            }
        },
    )
}

/** Respaldo: un código que confirmas en link.tidal.com desde cualquier navegador (hasta calidad CD). */
@Composable
private fun DeviceCodeLogin(library: Library, onDone: () -> Unit, onWeb: () -> Unit) {
    var login by remember { mutableStateOf<DeviceLogin?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(attempt) {
        error = null
        login = null
        try {
            val l = library.tidal.startDeviceLogin()
            login = l
            library.tidal.awaitDeviceLogin(l)
            onDone()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = tidalError(e)
        }
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OptionCard("Conectar con un código", "Abre el enlace en cualquier navegador (también en el PC), inicia sesión y confirma este código. Con este método la calidad máxima es calidad CD.") {
            val l = login
            when {
                error != null -> {
                    Banner(error.orEmpty())
                    Actions { TextAction("Pedir otro código", { attempt++ }) }
                }
                l == null -> ThinProgress(null, color = Nb.tidal)
                else -> {
                    Text(l.userCode, fontFamily = Mono, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Nb.text, letterSpacing = 4.sp)
                    Text(l.url, fontFamily = Mono, fontSize = 13.sp, color = Nb.accent)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Nb.tidal, strokeWidth = 2.dp)
                        Text("Esperando la confirmación…", fontSize = 13.sp, color = Nb.soft)
                    }
                    Actions {
                        TextAction("Abrir enlace", {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (l.url.startsWith("http")) l.url else "https://${l.url}"))) }
                        })
                        TextAction("Copiar código", { clipboard.setText(AnnotatedString(l.userCode)) })
                    }
                }
            }
        }
        if (library.tidal.pkceAvailable) Actions { TextAction("Volver al inicio de sesión web", onWeb, color = Nb.soft) }
    }
}
