package app.nimbeat.tidalpoc

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PocRoot(app: PocApp) {
    var session by remember { mutableStateOf(app.tidal.session) }
    Box(Modifier.safeDrawingPadding()) {
        if (session == null) {
            LoginScreen(app.tidal) { session = it }
        } else {
            MainScreen(app, onLogout = {
                app.player.exo.stop()
                app.tidal.logout()
                session = null
            }, onSessionLost = { session = null })
        }
    }
}

// ---------------- Login ----------------

@Composable
private fun LoginScreen(tidal: TidalClient, onLoggedIn: (TidalSession) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pkce by remember { mutableStateOf<PkceLogin?>(null) }
    var device by remember { mutableStateOf<DeviceLogin?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pasteMode by remember { mutableStateOf(false) }

    val web = pkce
    if (web != null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Inicia sesión en Tidal", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { pkce = null; pasteMode = false }) { Text("Cancelar") }
            }
            val finish: (String) -> Unit = { redirect ->
                busy = true
                scope.launch {
                    try {
                        onLoggedIn(tidal.finishPkceLogin(web, redirect))
                    } catch (e: Exception) {
                        error = e.message
                        DebugLog.add("Login web falló: ${e.message}")
                    } finally {
                        busy = false
                        pkce = null
                        pasteMode = false
                    }
                }
            }
            when {
                busy -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                pasteMode -> PasteRedirect(onSubmit = finish)
                else -> Column {
                    TextButton(onClick = {
                        pasteMode = true
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url)))
                    }) { Text("¿No carga? Abrir en el navegador") }
                    LoginWebView(web.url, finish)
                }
            }
        }
        return
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Tidal · prueba de concepto", style = MaterialTheme.typography.headlineSmall)
        Text(
            "App separada de Nimbeat para comprobar que se puede conectar a Tidal y reproducir. " +
                "Necesitas una suscripción de Tidal activa.",
            style = MaterialTheme.typography.bodyMedium,
        )

        Button(onClick = { error = null; pkce = tidal.startPkceLogin() }, Modifier.fillMaxWidth()) {
            Text("Iniciar sesión (web, permite Hi-Res)")
        }

        val d = device
        if (d == null) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            val login = tidal.startDeviceLogin()
                            device = login
                            onLoggedIn(tidal.awaitDeviceLogin(login))
                        } catch (e: Exception) {
                            error = e.message
                            DebugLog.add("Login con código falló: ${e.message}")
                        } finally {
                            busy = false
                            device = null
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Iniciar sesión con código (hasta calidad CD)") }
        } else {
            Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Abre el enlace y confirma este código:")
                    Text(d.userCode, fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Text(d.url, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url))) }) {
                        Text("Abrir el enlace")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Esperando la confirmación…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(
            "La sesión web es la única con la que Tidal entrega Hi-Res. " +
                "Si algo falla, en la app conectada está la pestaña Registro con lo que respondió Tidal.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Plan B del login web: se inicia sesión en el navegador y se pega la dirección final. */
@Composable
private fun PasteRedirect(onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Inicia sesión en el navegador. Al terminar, Tidal muestra una página de error (\"Oops\"): " +
                "es lo esperado. Copia la dirección completa de esa página y pégala aquí. " +
                "Usa el mismo intento: si cancelas, hay que empezar de nuevo.",
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Dirección (https://tidal.com/android/login/auth?code=…)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(enabled = text.contains("code="), onClick = { onSubmit(text.trim()) }) { Text("Continuar") }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginWebView(url: String, onRedirect: (String) -> Unit) {
    var done by remember { mutableStateOf(false) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    private fun check(target: String): Boolean {
                        if (!target.startsWith(TidalConfig.PKCE_REDIRECT)) return false
                        if (!done) {
                            done = true
                            DebugLog.add("Login web: redirección recibida")
                            onRedirect(target)
                        }
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        check(request.url.toString())

                    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                        if (check(url)) view.stopLoading() else super.onPageStarted(view, url, favicon)
                    }
                }
                loadUrl(url)
            }
        },
    )
}

// ---------------- App conectada ----------------

private enum class Tab(val label: String) { SEARCH("Buscar"), FAVORITES("Favoritos"), SETTINGS("Ajustes"), LOG("Registro") }

@Composable
private fun MainScreen(app: PocApp, onLogout: () -> Unit, onSessionLost: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.SEARCH) }
    val scope = rememberCoroutineScope()
    val play: (Track) -> Unit = { track -> playTrack(app, scope, track, onSessionLost) }

    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.SEARCH -> SearchTab(app.tidal, play, onSessionLost)
                Tab.FAVORITES -> FavoritesTab(app.tidal, play, onSessionLost)
                Tab.SETTINGS -> SettingsTab(app, onLogout)
                Tab.LOG -> LogTab()
            }
        }
        MiniPlayer(app.player)
        NavigationBar {
            Tab.entries.forEach { t ->
                NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = {}, label = { Text(t.label) })
            }
        }
    }
}

private fun playTrack(app: PocApp, scope: CoroutineScope, track: Track, onSessionLost: () -> Unit) {
    app.player.setLoading(track)
    scope.launch {
        try {
            app.player.play(track, app.tidal.stream(track, app.store.quality))
        } catch (e: Exception) {
            DebugLog.add("No se pudo reproducir ${track.id}: ${e.message}")
            app.player.fail(track, e.message ?: e.toString())
            if (app.tidal.session == null) onSessionLost()
        }
    }
}

@Composable
private fun SearchTab(tidal: TidalClient, onPlay: (Track) -> Unit, onSessionLost: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run() {
        if (query.isBlank()) return
        loading = true
        error = null
        scope.launch {
            try {
                results = tidal.search(query.trim())
                if (results.isEmpty()) error = "Sin resultados"
            } catch (e: Exception) {
                error = e.message
                if (tidal.session == null) onSessionLost()
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Canción, artista o álbum") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run() }),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
        TrackList(results, loading, error, onPlay)
    }
}

@Composable
private fun FavoritesTab(tidal: TidalClient, onPlay: (Track) -> Unit, onSessionLost: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            tracks = tidal.favoriteTracks()
            if (tracks.isEmpty()) error = "No tienes canciones en favoritos"
        } catch (e: Exception) {
            error = e.message
            if (tidal.session == null) onSessionLost()
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Mis canciones favoritas (${tracks.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { scope.launch { reload++ } }) { Text("Recargar") }
        }
        TrackList(tracks, loading, error, onPlay)
    }
}

@Composable
private fun TrackList(tracks: List<Track>, loading: Boolean, error: String?, onPlay: (Track) -> Unit) {
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        error != null && tracks.isEmpty() -> Text(error, Modifier.padding(16.dp))
        else -> LazyColumn(Modifier.fillMaxSize()) {
            items(tracks, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = t.streamable) { onPlay(t) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(
                            "${t.artist} · ${t.album}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(qualityBadge(t), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(formatTime(t.durationSec * 1000L), style = MaterialTheme.typography.labelSmall)
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

private fun qualityBadge(t: Track): String = when {
    !t.streamable -> "No disponible"
    "HIRES_LOSSLESS" in t.tags -> "HI-RES"
    "LOSSLESS" in t.tags || t.audioQuality == "LOSSLESS" -> "CD"
    else -> t.audioQuality
}

@Composable
private fun SettingsTab(app: PocApp, onLogout: () -> Unit) {
    val session = app.tidal.session
    var quality by remember { mutableStateOf(app.store.quality) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Cuenta", style = MaterialTheme.typography.titleMedium)
        if (session != null) {
            Text("Usuario ${session.userId} · país ${session.countryCode}")
            Text(if (session.pkce) "Login web: Hi-Res disponible" else "Login con código: máximo calidad CD")
        }
        OutlinedButton(onClick = onLogout) { Text("Cerrar sesión") }

        Spacer(Modifier.height(8.dp))
        Text("Calidad que se pide a Tidal", style = MaterialTheme.typography.titleMedium)
        Quality.entries.forEach { q ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = q == quality, onClick = { quality = q; app.store.quality = q }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = q == quality, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(q.label)
            }
        }
        Text(
            "Tidal entrega la mejor que tenga la canción hasta la que pidas. Se aplica a la próxima canción.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun LogTab() {
    val entries by DebugLog.entries.collectAsState()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Registro Tidal", DebugLog.all()))
            }) { Text("Copiar todo") }
            OutlinedButton(onClick = { DebugLog.clear() }) { Text("Borrar") }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            items(entries) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

// ---------------- Barra de reproducción ----------------

@Composable
private fun MiniPlayer(controller: PlayerController) {
    val state by controller.state.collectAsState()
    val track = state.track ?: return
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(track.id) {
        while (true) {
            if (!dragging) position = controller.exo.currentPosition
            duration = controller.exo.duration.takeIf { it > 0 } ?: (track.durationSec * 1000L)
            delay(500)
        }
    }

    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                when {
                    state.loading || state.buffering -> CircularProgressIndicator(Modifier.width(28.dp).height(28.dp), strokeWidth = 2.dp)
                    state.error == null -> TextButton(onClick = controller::togglePlay) {
                        Text(if (state.playing) "❚❚" else "▶", fontSize = 22.sp)
                    }
                }
            }
            if (state.error != null) {
                Text(state.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else if (state.stream != null) {
                Slider(
                    value = if (dragging) dragValue else if (duration > 0) position.toFloat() / duration else 0f,
                    onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = {
                        controller.seekTo((dragValue * duration).toLong())
                        position = (dragValue * duration).toLong()
                        dragging = false
                    },
                    modifier = Modifier.height(28.dp),
                )
                Row {
                    Text("${formatTime(position)} / ${formatTime(duration)}", style = MaterialTheme.typography.labelSmall)
                }
                Text("Tidal: ${state.stream!!.describe()}", style = MaterialTheme.typography.labelSmall)
                state.decoderFormat?.let { Text("Android: $it", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
