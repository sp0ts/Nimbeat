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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.clip
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone
import app.nimbeat.ui.components.TextLink
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.DeviceLogin
import app.nimbeat.library.tidal.PkceLogin
import app.nimbeat.library.tidal.TidalApi
import app.nimbeat.library.tidal.TidalQuality
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date

// Ajustes › Fuentes y cuentas › Tidal y su inicio de sesión (D-132, ronda 3 de la maqueta de Tidal).

/**
 * La página de Tidal (`V.srcpage` de Tidal): cuántas canciones trae y su estado, el nombre, la calidad, qué entra, qué pasa
 * al seguir un artista y la cuenta. Debajo, lo que el prototipo no dibuja: me gusta en las dos direcciones, qué copia suena
 * y sin conexión.
 */
@Composable
internal fun TidalSettingsPage(library: Library, onBack: () -> Unit, onLogin: () -> Unit, onWeb: () -> Unit) {
    val tidal = library.tidal
    val sheets = LocalSheets.current
    val s by tidal.state.collectAsState()
    val rows by remember { library.dao.sourceRows() }.collectAsState(null)
    val scans by library.scans.collectAsState()
    var followAlbums by remember { mutableStateOf(tidal.followAlbums) }
    var preferTidal by remember { mutableStateOf(tidal.preferTidal) }
    val wifi = remember { mutableStateOf(tidal.wifiQuality) }
    val mobile = remember { mutableStateOf(tidal.mobileQuality) }
    val row = rows?.firstOrNull { it.kind == SourceKind.TIDAL }
    val name = row?.let(::sourceTitle) ?: "Tidal"
    val status = row?.let { sourceStatus(it, scans[it.id], s) }
    SubPage(name, onBack, subtitle = str(R.string.sources_kind_streaming), subtitleUnderHeader = true) {
        if (!s.available) item(key = "keys") { app.nimbeat.ui.components.Banner(str(R.string.ts_no_keys), icon = LineIcons.Info) }
        if (row != null && status != null) item(key = "status") { SourceCard(row, status) }
        else if (rows == null && s.connected) item(key = "status") { Skeleton(Modifier.fillMaxWidth().height(68.dp), RoundedCornerShape(22.dp)) }
        if (s.available && !s.connected) {
            item(key = "connect") {
                GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text(str(when {
                            row == null -> R.string.ts_connect_account
                            needsReconnect(row, scans[row.id]) -> R.string.you_sign_in_again
                            else -> R.string.sources_x_signed_out
                        }, name), style = NbType.optionTitle, color = Nb.ink)
                        // Con la sesión cerrada, lo que ya entró sigue en la biblioteca sin sonar.
                        Text(str(if (row != null) R.string.sources_signed_out_body else R.string.ts_intro), style = NbType.sub, modifier = Modifier.padding(bottom = 6.dp))
                        Text(str(R.string.ts_connect_body), style = NbType.sub)
                    }
                    PrimaryButton(str(R.string.ts_connect_tidal), onLogin)
                }
            }
            item(key = "unofficial") { Text(str(R.string.ts_unofficial), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
        }
        if (s.connected) {
            if (row != null && s.syncing) item(key = "syncing") { UpdatingBanner(listOf(row), mapOf(row.id to name), scans) }
            else if (row != null && status != null && status.problem > 0) item(key = "problem") {
                SourceProblem(library, row, name, scans[row.id], s, onReconnect = onLogin)
            }
            if (!s.syncing && s.syncIssues.isNotEmpty()) item(key = "issues") {
                app.nimbeat.ui.components.Banner(str(R.string.ts_sync_incomplete_body), title = str(R.string.ts_not_synced, s.syncIssues.size),
                    icon = LineIcons.Info, actionLabel = str(R.string.ts_show_list), onAction = { sheets.show { SyncIssuesSheet(s.syncIssues) } }, stacked = true)
            }
            item(key = "options") {
                GlassGroup {
                    SettingRow(str(R.string.name), name, first = true) { row?.let { sheets.show { NameSheet(library, it) } } }
                    SettingRow(str(R.string.ts_quality), str(R.string.ts_quality_both, tidalQualityLabel(wifi.value), tidalQualityLabel(mobile.value))) {
                        sheets.show { TidalQualitySheet(library, s.hiRes, wifi, mobile) }
                    }
                    SettingRow(str(R.string.ts_what_enters), str(R.string.ts_what_enters_short)) { sheets.show { WhatEntersSheet(library) } }
                    SettingRow(str(R.string.ts_on_follow), str(if (followAlbums) R.string.ts_also_albums else R.string.ts_artist_only)) {
                        sheets.show {
                            ChoiceSheet(str(R.string.ts_on_follow), listOf(Choice(str(R.string.ts_artist_only), str(R.string.ts_follow_artist_body)),
                                Choice(str(R.string.ts_also_albums), str(R.string.ts_follow_albums_body))), if (followAlbums) 1 else 0) {
                                if (followAlbums != (it == 1)) { followAlbums = it == 1; tidal.followAlbums = followAlbums }
                            }
                        }
                    }
                    SettingRow(str(R.string.ts_account), str(if (s.hiRes) R.string.ts_signed_in_web else R.string.ts_signed_in_code)) {
                        sheets.show { TidalAccountSheet(library, onUpgrade = { sheets.close(); onWeb() }) }
                    }
                }
            }
            item(key = "more") {
                GlassGroup {
                    SettingRow(str(R.string.ts_two_way), str(R.string.ts_two_way_short), first = true) { sheets.show { TwoWaySheet(library) } }
                    SettingRow(str(R.string.ts_if_owned), str(if (preferTidal) R.string.ts_prefer_tidal else R.string.ts_prefer_mine)) {
                        sheets.show {
                            ChoiceSheet(str(R.string.ts_if_owned), listOf(Choice(str(R.string.ts_prefer_mine), str(R.string.ts_prefer_mine_body)),
                                Choice(str(R.string.ts_prefer_tidal), str(R.string.ts_prefer_tidal_body))), if (preferTidal) 1 else 0) {
                                preferTidal = it == 1
                                tidal.preferTidal = preferTidal
                            }
                        }
                    }
                    SettingRow(str(R.string.ts_offline), str(R.string.ts_offline_short)) { sheets.show { InfoSheet(str(R.string.ts_offline), str(R.string.ts_offline_body)) } }
                }
            }
            item(key = "sync") {
                SecondaryButton(str(if (s.syncing) R.string.sources_updating_short else R.string.source_update_now), { tidal.syncNow() }, enabled = !s.syncing, icon = LineIcons.Refresh)
            }
        }
        if (row != null) item(key = "remove") {
            RemoveSource(name, str(R.string.ts_remove_body)) { library.remove(row.id); onBack() }
        }
    }
}

/** La calidad con Wi-Fi y con datos móviles (D-132), en una hoja que queda abierta para elegir las dos. */
@Composable
private fun TidalQualitySheet(library: Library, hiRes: Boolean, wifi: MutableState<String>, mobile: MutableState<String>) {
    val qualities = listOf(TidalQuality.HI_RES, TidalQuality.LOSSLESS, TidalQuality.HIGH)
    val names = listOf(R.string.cr_hires, R.string.cr_cd, R.string.cr_aac).map { Choice(str(it)) }
    SheetTitle(str(R.string.ts_quality))
    SheetText(str(R.string.ts_quality_wifi_body) + if (!hiRes) str(R.string.ts_quality_code_max) else "")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GroupLabel(str(R.string.ts_quality_wifi))
        Choices(names, qualities.indexOf(wifi.value)) { wifi.value = qualities[it]; library.tidal.wifiQuality = qualities[it] }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GroupLabel(str(R.string.ts_quality_mobile))
        Choices(names, qualities.indexOf(mobile.value)) { mobile.value = qualities[it]; library.tidal.mobileQuality = qualities[it] }
    }
    SheetText(str(R.string.ts_quality_mobile_body))
}

/** Qué entra a la biblioteca y cuánto hay de cada cosa. */
@Composable
private fun WhatEntersSheet(library: Library) {
    val s by library.tidal.state.collectAsState()
    SheetTitle(str(R.string.ts_what_enters))
    SheetText(str(R.string.ts_what_enters_body))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SheetFact(str(R.string.ts_liked_songs), thousands(s.tracks))
        SheetFact(str(R.string.ts_liked_albums), thousands(s.albums))
        SheetFact(str(R.string.ts_followed_artists), thousands(s.artists))
        SheetFact(str(R.string.ts_your_playlists), thousands(s.playlists))
    }
    SheetText(str(R.string.ts_playlists_body))
}

/** La cuenta: cómo se inició sesión, cada cuánto se sincroniza, pasar a Hi-Res y cerrar sesión. */
@Composable
private fun TidalAccountSheet(library: Library, onUpgrade: () -> Unit) {
    val sheets = LocalSheets.current
    val s by library.tidal.state.collectAsState()
    SheetTitle(str(R.string.ts_account))
    SheetText(str(if (s.hiRes) R.string.ts_web_login else R.string.ts_code_login))
    SheetText(syncLabel(s) + str(R.string.ts_sync_every))
    Column {
        if (!s.hiRes && library.tidal.pkceAvailable) SheetOption(str(R.string.ts_upgrade_hires), onUpgrade, LineIcons.HiRes)
        SheetOption(str(R.string.ts_sign_out), {
            sheets.show {
                ConfirmSheet(str(R.string.ts_sign_out_ask), str(R.string.ts_sign_out_body), str(R.string.ts_sign_out)) { library.tidal.logout() }
            }
        }, LineIcons.Close, danger = true)
    }
}

/** Me gusta en las dos direcciones: los últimos cambios, hacia y desde Tidal. */
@Composable
private fun TwoWaySheet(library: Library) {
    // null: todavía no se leyeron. Así no se ve por un instante que no hay cambios.
    val changes by remember { library.tidal.changes(30) }.collectAsState(null)
    SheetTitle(str(R.string.ts_two_way))
    SheetText(str(R.string.ts_two_way_body))
    if (changes?.isEmpty() == true) SheetText(str(R.string.ts_no_changes))
    changes.orEmpty().take(12).forEach { ChangeLine(it) }
    SheetText(str(R.string.ts_changes_legend))
}

/** Lo que Tidal no entregó entero en la última sincronización. */
@Composable
private fun SyncIssuesSheet(issues: List<app.nimbeat.library.tidal.TidalSyncIssue>) {
    SheetTitle(str(R.string.ts_not_synced, issues.size))
    issues.forEach { issue ->
        Column {
            Text(issue.name, style = NbType.optionTitle, color = Nb.ink)
            Text("${issue.kind} · ${issue.reason}", style = NbType.secondary)
        }
    }
}

private val changeTime get() = SimpleDateFormat(UiText.datePattern("dMMM") + " HH:mm", UiText.dates)

@Composable
private fun ChangeLine(c: app.nimbeat.library.db.TidalChangeEntity) {
    val verb = when (c.kind) {
        "artists" -> if (c.on) str(R.string.follow) else str(R.string.unfollow)
        else -> if (c.on) str(R.string.ts_liked_one) else str(R.string.ts_unliked)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (c.outbound) "→" else "←", style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text("$verb · ${c.title}", style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(changeTime.format(Date(c.at)) + when {
                c.pending -> str(R.string.ts_dot_waiting)
                c.error != null -> str(R.string.ts_dot_rejected, c.error.orEmpty())
                else -> ""
            }, style = NbType.secondary, color = if (c.error != null) Nb.warn else Nb.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- inicio de sesión

/**
 * Conectar Tidal, en una hoja: primero se elige entre la página web de Tidal (hasta Hi-Res) y un código para confirmar en
 * cualquier navegador (calidad CD). Con [startCode] va directo al código. [onWeb] abre la página web.
 */
@Composable
internal fun ColumnScope.TidalConnectSheet(library: Library, startCode: Boolean, onWeb: () -> Unit) {
    val sheets = LocalSheets.current
    val tidal = library.tidal
    var useCode by remember { mutableStateOf(startCode) }
    when {
        !tidal.pkceAvailable && !tidal.deviceAvailable -> {
            SheetTitle(str(R.string.ts_connect_tidal))
            app.nimbeat.ui.components.Banner(str(R.string.ts_not_in_apk), icon = LineIcons.Info)
        }
        useCode && tidal.deviceAvailable -> DeviceCodeLogin(library, onDone = sheets::close, onWeb = onWeb)
        else -> {
            SheetTitle(str(R.string.ts_connect_tidal))
            SheetText(str(R.string.ts_connect_body))
            SheetButton(str(R.string.ts_use_web), onWeb)
            SheetButton(str(R.string.ts_use_code), { useCode = true }, secondary = true)
            SheetText(str(R.string.ts_web_or_code))
        }
    }
}

/**
 * La página de inicio de sesión de Tidal dentro de la app, a pantalla completa: sin menú ni minirreproductor (D-277).
 * Nimbeat solo recibe el código de vuelta, nunca la contraseña. Si no carga, [onCode] ofrece el código.
 */
@Composable
internal fun TidalWebPage(library: Library, onBack: () -> Unit, onDone: () -> Unit, onCode: () -> Unit) {
    val tidal = library.tidal
    var blocked by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val web = remember(tidal) { if (tidal.pkceAvailable) tidal.startPkceLogin() else null }
    // La página de Tidal termina sobre la barra del sistema o el teclado: sus botones no quedan debajo.
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp)) {
            SubpageHeader(str(R.string.ts_connect_tidal), onBack, str(R.string.ts_sign_in_page))
            val space = Modifier.padding(top = 14.dp)
            if (web == null) app.nimbeat.ui.components.Banner(str(R.string.ts_not_in_apk), space, icon = LineIcons.Info)
            if (!working) {
                error?.let { app.nimbeat.ui.components.Banner(it, space, title = str(R.string.srv_cant_connect), tone = BannerTone.Bad, icon = LineIcons.Info) }
                blocked?.let { app.nimbeat.ui.components.Banner(str(R.string.ts_page_blocked_body), space, title = str(R.string.ts_page_blocked, it), icon = LineIcons.Info) }
                if (tidal.deviceAvailable) TextLink(str(R.string.ts_not_loading), onCode, Modifier.padding(top = 6.dp))
            }
        }
        if (working) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { StatusLine(str(R.string.ts_connecting), tone = StatusTone.Scan) }
        else if (web != null) LoginWebView(web, Modifier.padding(top = 4.dp).weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
            onProblem = { address, what, blocking ->
                tidal.noteLoginPage("$address → $what")
                if (blocking) blocked = address.substringBefore('/')
            }) { redirect ->
            working = true
            scope.launch {
                try {
                    tidal.finishPkceLogin(web, redirect)
                    onDone()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    working = false
                    error = tidalError(e)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginWebView(login: PkceLogin, modifier: Modifier, onProblem: (address: String, what: String, blocking: Boolean) -> Unit, onRedirect: (String) -> Unit) {
    var done by remember { mutableStateOf(false) }
    AndroidView(
        modifier = modifier,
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

/**
 * Un código que confirmas en link.tidal.com desde cualquier navegador (hasta calidad CD). La espera vive con la hoja: al
 * cerrarla o pasar a la web se cancela, y no estorba al otro inicio de sesión.
 */
@Composable
private fun ColumnScope.DeviceCodeLogin(library: Library, onDone: () -> Unit, onWeb: () -> Unit) {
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
    SheetTitle(str(R.string.ts_connect_code))
    SheetText(str(R.string.ts_code_body))
    val l = login
    if (error != null) {
        app.nimbeat.ui.components.Banner(error.orEmpty(), title = str(R.string.srv_cant_connect), tone = BannerTone.Bad, icon = LineIcons.Info)
        SheetButton(str(R.string.ts_new_code), { attempt++ }, icon = LineIcons.Refresh)
    } else {
        GlassCard(Modifier.fillMaxWidth(), PaddingValues(if (l != null) 16.dp else 18.dp)) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (l != null) 6.dp else 10.dp), Alignment.CenterHorizontally) {
                if (l != null) {
                    BigCode(l.userCode)
                    // La dirección a mano, sin el código que lleva detrás: es para escribirla en otro equipo.
                    Text(Uri.parse(l.url).host ?: l.url, style = NbType.sub)
                } else {
                    Skeleton(Modifier.width(150.dp).height(30.dp), RoundedCornerShape(10.dp))
                    Skeleton(Modifier.width(110.dp).height(12.dp), RoundedCornerShape(6.dp))
                }
            }
        }
        if (l != null) StatusLine(str(R.string.ts_waiting), Modifier.align(Alignment.CenterHorizontally), StatusTone.Scan)
        SheetButton(str(R.string.ts_open_link), { l?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.url))) } } },
            enabled = l != null, icon = LineIcons.Globe)
        SheetButton(str(R.string.ts_copy_code), { l?.let { clipboard.setText(AnnotatedString(it.userCode)) } }, enabled = l != null, secondary = true)
    }
    if (library.tidal.pkceAvailable) TextLink(str(R.string.ts_back_web), onWeb, Modifier.align(Alignment.CenterHorizontally))
}
