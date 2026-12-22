package app.nimbeat.ui

import app.nimbeat.R

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TidalCodeSection(title: String, help: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    app.nimbeat.ui.components.GlassGroup {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            if (help != null) Text(help, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
            content()
        }
    }
}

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
    var dialog by remember { mutableStateOf("") }
    var showSyncIssues by remember { mutableStateOf(false) }
    val qualities = listOf(TidalQuality.HI_RES, TidalQuality.LOSSLESS, TidalQuality.HIGH)
    val chev: @Composable () -> Unit = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }
    SubPage("Tidal", onBack, subtitle = str(R.string.ts_intro), subtitleUnderHeader = true) {
        if (!s.available) {
            item { Banner(str(R.string.ts_no_keys)) }
            return@SubPage
        }
        if (!s.connected) {
            item {
                app.nimbeat.ui.components.GlassGroup {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(str(R.string.ts_connect_account), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                        Text(str(R.string.ts_connect_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                        AddButton(str(R.string.ts_connect_tidal), onLogin)
                    }
                }
            }
            item { Text(str(R.string.ts_unofficial), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp)) }
            return@SubPage
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(LineIcons.Tidal, null, tint = Nb.tidal, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(str(R.string.ts_connected), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                            Text(if (s.hiRes) str(R.string.ts_web_login) else str(R.string.ts_code_login), fontSize = 12.sp, color = Nb.muted)
                        }
                    }
                    val syncStatus = if (!s.syncing && s.syncIssues.isNotEmpty()) str(R.string.ts_sync_incomplete) else syncLabel(s)
                    Text(syncStatus + if (!s.syncing) str(R.string.ts_sync_every) else "", fontSize = 13.sp,
                        color = if (s.error != null || s.syncIssues.isNotEmpty()) Nb.warn else Nb.soft)
                    s.error?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.warn) }
                    if (s.syncing) ThinProgress(null, color = Nb.tidal)
                    Actions {
                        TextAction(str(R.string.ts_sync_now), { tidal.syncNow() }, enabled = !s.syncing)
                        if (!s.hiRes && tidal.pkceAvailable) TextAction(str(R.string.ts_upgrade_hires), onLogin)
                        TextAction(str(R.string.ts_sign_out), { tidal.logout() }, color = Nb.soft)
                    }
                }
            }
        }
        if (s.syncIssues.isNotEmpty()) {
            item {
                OptionCard(str(R.string.ts_not_synced, s.syncIssues.size), null) {
                    TextAction(str(if (showSyncIssues) R.string.ts_hide_list else R.string.ts_show_list), { showSyncIssues = !showSyncIssues })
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
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.ts_what_enters), secondary = str(R.string.ts_what_enters_body), trailing = chev, onClick = { dialog = "enters" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_on_follow), secondary = str(if (followAlbums) R.string.ts_also_albums else R.string.ts_artist_only), trailing = chev, onClick = { dialog = "follow" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_two_way), secondary = str(R.string.ts_two_way_body), trailing = chev, onClick = { dialog = "two-way" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_quality_wifi), secondary = TidalQuality.label(wifi), trailing = chev, onClick = { dialog = "wifi" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_quality_mobile), secondary = TidalQuality.label(mobile), trailing = chev, onClick = { dialog = "mobile" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_if_owned), secondary = str(if (preferTidal) R.string.ts_prefer_tidal else R.string.ts_prefer_mine), trailing = chev, onClick = { dialog = "owned" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.ts_offline), secondary = str(R.string.ts_offline_body), trailing = chev, onClick = { dialog = "offline" })
            }
        }
        item {
            Actions {
                TextAction(str(R.string.ts_remove), { dialog = "remove" }, color = Nb.danger)
            }
        }
    }
    if (dialog.isNotEmpty()) androidx.compose.material3.AlertDialog(
        onDismissRequest = { dialog = "" }, containerColor = Nb.sheet,
        title = { Text(str(when (dialog) { "enters" -> R.string.ts_what_enters; "follow" -> R.string.ts_on_follow; "two-way" -> R.string.ts_two_way; "wifi" -> R.string.ts_quality_wifi; "mobile" -> R.string.ts_quality_mobile; "owned" -> R.string.ts_if_owned; "offline" -> R.string.ts_offline; else -> R.string.ts_remove }), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (dialog) {
                    "enters" -> {
                        Text(str(R.string.ts_what_enters_body), fontSize = 12.sp, color = Nb.soft)
                        CountLine(str(R.string.ts_liked_songs), s.tracks)
                        CountLine(str(R.string.ts_liked_albums), s.albums)
                        CountLine(str(R.string.ts_followed_artists), s.artists)
                        CountLine(str(R.string.ts_your_playlists), s.playlists)
                        Text(str(R.string.ts_playlists_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted)
                    }
                    "follow" -> {
                        app.nimbeat.ui.components.RadioRow(str(R.string.ts_artist_only), !followAlbums, { followAlbums = false; tidal.followAlbums = false; dialog = "" })
                        app.nimbeat.ui.components.RadioRow(str(R.string.ts_also_albums), followAlbums, { followAlbums = true; tidal.followAlbums = true; dialog = "" })
                        OptionNote(if (followAlbums) str(R.string.ts_follow_albums_body) else str(R.string.ts_follow_artist_body))
                    }
                    "two-way" -> {
                        Text(str(R.string.ts_two_way_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                        if (changes.isEmpty()) Text(str(R.string.ts_no_changes), fontSize = 13.sp, color = Nb.soft)
                        changes.take(12).forEach { c -> ChangeLine(c) }
                        Text(str(R.string.ts_changes_legend), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted)
                    }
                    "wifi" -> {
                        Text(str(R.string.ts_quality_wifi_body) + if (!s.hiRes) str(R.string.ts_quality_code_max) else "", fontSize = 12.sp, color = Nb.soft)
                        Segmented(qualities.map(TidalQuality::label), qualities.indexOf(wifi).coerceAtLeast(0), { wifi = qualities[it]; tidal.wifiQuality = wifi })
                    }
                    "mobile" -> {
                        Text(str(R.string.ts_quality_mobile_body), fontSize = 12.sp, color = Nb.soft)
                        Segmented(qualities.map(TidalQuality::label), qualities.indexOf(mobile).coerceAtLeast(0), { mobile = qualities[it]; tidal.mobileQuality = mobile })
                    }
                    "owned" -> {
                        app.nimbeat.ui.components.RadioRow(str(R.string.ts_prefer_mine), !preferTidal, { preferTidal = false; tidal.preferTidal = false; dialog = "" })
                        app.nimbeat.ui.components.RadioRow(str(R.string.ts_prefer_tidal), preferTidal, { preferTidal = true; tidal.preferTidal = true; dialog = "" })
                        OptionNote(if (preferTidal) str(R.string.ts_prefer_tidal_body) else str(R.string.ts_prefer_mine_body))
                    }
                    "offline" -> Text(str(R.string.ts_offline_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                    else -> {
                        Text(str(R.string.ts_remove_body), fontSize = 12.sp, color = Nb.soft)
                        Actions {
                            if (!confirm) TextAction(str(R.string.ts_remove), { confirm = true }, color = Nb.danger)
                            else {
                                TextAction(str(R.string.ts_confirm_remove), { s.sourceId?.let(library::remove); confirm = false; dialog = ""; onBack() }, color = Nb.danger)
                                TextAction(str(R.string.cancel), { confirm = false }, color = Nb.muted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { dialog = "" }) { Text(str(R.string.got_it), color = Nb.accent) } },
    )
}

@Composable
private fun CountLine(label: String, n: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f))
        Text(thousands(n), fontFamily = Mono, fontSize = 13.sp, color = Nb.soft)
    }
}

private val changeTime get() = SimpleDateFormat("d MMM HH:mm", app.nimbeat.ui.UiText.locale)

@Composable
private fun ChangeLine(c: app.nimbeat.library.db.TidalChangeEntity) {
    val verb = when (c.kind) {
        "artists" -> if (c.on) str(R.string.follow) else str(R.string.unfollow)
        else -> if (c.on) str(R.string.liked) else str(R.string.ts_unliked)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (c.outbound) "→" else "←", fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = if (c.outbound) Nb.accent else Nb.tidal, modifier = Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("$verb · ${c.title}", fontSize = 13.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(changeTime.format(Date(c.at)) + when {
                c.pending -> str(R.string.ts_dot_waiting)
                c.error != null -> str(R.string.ts_dot_rejected, c.error.orEmpty())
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
    // La página web termina donde empieza el minirreproductor: sus botones quedarían debajo.
    Column(Modifier.fillMaxSize().padding(bottom = anchoredBottomSpace())) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp)) {
            SubpageHeader(str(R.string.ts_connect_tidal), onBack)
        }
        when {
            working -> Busy(str(R.string.ts_connecting))
            useCode -> DeviceCodeLogin(library, onDone) { useCode = false }
            web == null -> Box(Modifier.padding(16.dp)) { Banner(str(R.string.ts_not_in_apk)) }
            else -> {
                error?.let { Box(Modifier.padding(horizontal = 16.dp)) { Banner(it) } }
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(str(R.string.ts_sign_in_page), fontSize = 12.sp, color = Nb.muted,
                        modifier = Modifier.padding(start = 12.dp))
                    if (tidal.deviceAvailable) TextAction(str(R.string.ts_not_loading), { useCode = true }, color = Nb.soft)
                }
                LoginWebView(web, onProblem = { address, what, blocking ->
                    tidal.noteLoginPage("$address → $what")
                    if (blocking) error = str(R.string.ts_page_blocked, address.substringBefore('/'))
                }) { redirect ->
                    working = true
                    scope.launch {
                        try {
                            library.tidal.finishPkceLogin(web, redirect)
                            onDone()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            working = false
                            error = str(R.string.ts_connect_failed, tidalError(e))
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
private fun LoginWebView(login: PkceLogin, onProblem: (address: String, what: String, blocking: Boolean) -> Unit, onRedirect: (String) -> Unit) {
    var done by remember { mutableStateOf(false) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                // Con el alto por defecto (WRAP_CONTENT) la vista web calcula 100vh como 0: la verificación antirrobots que
                // Tidal muestra tras el correo mide 100vh, así que quedaba invisible y no se podía continuar.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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
                    // Al diagnóstico va la dirección sin parámetros: pueden traer datos de la cuenta.
                    private fun address(u: Uri) = u.host.orEmpty() + u.path.orEmpty().take(60)
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, e: WebResourceError) =
                        onProblem(address(request.url), e.description?.toString().orEmpty(),
                            request.isForMainFrame || request.url.host.orEmpty().endsWith("captcha-delivery.com"))
                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, r: WebResourceResponse) =
                        onProblem(address(request.url), "HTTP ${r.statusCode}", false)
                }
                // Sesión de navegador limpia: cada conexión empieza en la página de inicio de sesión de Tidal. Se carga al
                // terminar de borrar; si no, el borrado se llevaba también las cookies que la página acababa de crear.
                val cookies = CookieManager.getInstance()
                cookies.setAcceptThirdPartyCookies(this, true)   // la verificación va en un marco de otro dominio
                cookies.removeAllCookies { loadUrl(login.url) }
            }
        },
        onRelease = { it.destroy() },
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
        TidalCodeSection(str(R.string.ts_connect_code), str(R.string.ts_code_body)) {
            val l = login
            when {
                error != null -> {
                    Banner(error.orEmpty())
                    Actions { TextAction(str(R.string.ts_new_code), { attempt++ }) }
                }
                l == null -> ThinProgress(null, color = Nb.tidal)
                else -> {
                    Text(l.userCode, fontFamily = Mono, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Nb.text, letterSpacing = 4.sp)
                    Text(l.url, fontFamily = Mono, fontSize = 13.sp, color = Nb.accent)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Nb.tidal, strokeWidth = 2.dp)
                        Text(str(R.string.ts_waiting), fontSize = 13.sp, color = Nb.soft)
                    }
                    Actions {
                        TextAction(str(R.string.ts_open_link), {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (l.url.startsWith("http")) l.url else "https://${l.url}"))) }
                        })
                        TextAction(str(R.string.ts_copy_code), { clipboard.setText(AnnotatedString(l.userCode)) })
                    }
                }
            }
        }
        if (library.tidal.pkceAvailable) Actions { TextAction(str(R.string.ts_back_web), onWeb, color = Nb.soft) }
    }
}
