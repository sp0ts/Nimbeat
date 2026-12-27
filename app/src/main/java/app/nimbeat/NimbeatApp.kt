package app.nimbeat

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import app.nimbeat.ui.UiSettings
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** El reproductor vive con el proceso: la pantalla puede cerrarse mientras la sesión multimedia sigue sonando. */
class NimbeatApp : Application() {
    companion object {
        private const val CRASH_FILE = "last_crash.txt"
        const val REVIVE_WAIT_MS = 10_000L
        const val REVIVE_AGAIN_MS = 60_000L
    }
    val library: Library by lazy {
        Library(this, BuildConfig.DROPBOX_APP_KEY, userAgent = "Nimbeat/${BuildConfig.VERSION_NAME} (Android music player)",
            // Claves de cliente de Tidal (D-132): llegan al compilar desde local.properties o los secretos de la CI; sin ellas, no hay Tidal.
            tidalKeys = app.nimbeat.library.tidal.TidalKeys(BuildConfig.TIDAL_DEVICE_CLIENT_ID, BuildConfig.TIDAL_DEVICE_CLIENT_SECRET,
                BuildConfig.TIDAL_PKCE_CLIENT_ID, BuildConfig.TIDAL_PKCE_CLIENT_SECRET)).also { it.converter = EngineConverter }
    }
    val ui: UiSettings by lazy { UiSettings(this) }
    /** La prueba de la salida directa del teléfono (D-137). */
    val directProbe by lazy { app.nimbeat.player.DirectProbeRunner(this) }
    /** Revisión de MQA en segundo plano (D-145). */
    val mqaScan by lazy { MqaScan(this, library, MainScope()) }
    val player: Player by lazy { Player(this).also { it.openRemote = library::open; it.directLink = library::directLink
        it.loadAnalysisFn = library::analysisOf; it.saveAnalysisFn = { a -> library.saveAnalysis(a) }
        it.alternativeFn = library::alternative; it.resolveFn = library::resolve } }

    override fun onCreate() {
        super.onCreate()
        app.nimbeat.ui.UiText.init(this)
        // Los mensajes de la biblioteca (errores de conexión, avance de Tidal) en el idioma de la interfaz.
        app.nimbeat.library.LibText.english = { app.nimbeat.ui.UiText.locale.language != "es" }
        recordCrashes()
        // El estado del reproductor es estado de Compose. Sin pantalla abierta (por ejemplo, si la reproducción la
        // retoma un botón Bluetooth), nadie publicaría sus cambios: la sesión multimedia no se enteraría.
        val main = Handler(Looper.getMainLooper())
        val pending = AtomicBoolean(false)
        Snapshot.registerGlobalWriteObserver {
            if (pending.compareAndSet(false, true)) main.post {
                pending.set(false)
                Snapshot.sendApplyNotifications()
            }
        }
        recordPlays()
        watchDownloads()
        watchWidgets()
        watchMqa()
        rememberState()
    }

    /** Al terminar de agregar canciones (cualquier escaneo) y al abrir la app: revisar MQA de lo nuevo (D-145). */
    private fun watchMqa() = MainScope().launch {
        mqaScan.kick(delayMs = 20_000)
        var wasRunning = false
        library.scans.collect { states ->
            val running = states.values.any { it.running }
            if (wasRunning && !running) mqaScan.kick(delayMs = 2_000)
            wasRunning = running
        }
    }

    /** Si Android cierra la app, su informe dirá si sonaba (D-344). */
    private fun rememberState() = MainScope().launch {
        player   // como en watchWidgets
        snapshotFlow { if (player.isActive()) "sonando" else if (player.playing || player.suspended) "en pausa" else "sin música" }
            .distinctUntilChanged().collect { withContext(Dispatchers.Default) { ExitReasons.remember(this@NimbeatApp, it) } }
    }

    /** Los widgets (D-142) siguen la canción, la pausa y la portada. */
    private fun watchWidgets() = MainScope().launch {
        player   // antes de mirarlo: crearlo dentro de snapshotFlow cierra la app (pasa si Android la abre sin pantalla)
        snapshotFlow {
            val t = player.current
            listOf(t?.uri, t?.let { player.meta[it.uri]?.title }, t?.let { player.meta[it.uri]?.art != null }, player.playing && !player.paused)
        }.distinctUntilChanged().collectLatest {
            delay(150)
            withContext(Dispatchers.Default) { runCatching { Widgets.update(this@NimbeatApp, player) } }
        }
    }

    /** Mientras haya descargas en la cola, un trabajo en segundo plano mantiene viva la app (D-141). */
    private fun watchDownloads() = MainScope().launch {
        library.downloads.state.map { it.active }.distinctUntilChanged().collect { active ->
            if (active) DownloadWorker.start(this@NimbeatApp)
        }
    }

    /**
     * Si la app se cierra por un error, guarda qué pasó (sin datos de cuentas) para el informe de Diagnóstico; luego deja
     * que Android la cierre como siempre.
     */
    private fun recordCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val at = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
                java.io.File(filesDir, CRASH_FILE).writeText("$at · ${BuildConfig.VERSION_NAME} · hilo ${thread.name}\n" + e.stackTraceToString().take(12_000))
            }
            previous?.uncaughtException(thread, e)
        }
    }

    private var revivedAt = -REVIVE_AGAIN_MS

    /**
     * El servicio de la sesión se cerró con música sonando (D-344). Se conecta como la pantalla, que es lo que lo crea, y Media3 lo pasa
     * a primer plano. Si en 10 s no llegó, o si acaba de pasar lo mismo, la música queda en pausa con un aviso.
     */
    fun reviveService() {
        val now = android.os.SystemClock.elapsedRealtime()
        val again = now - revivedAt < REVIVE_AGAIN_MS
        revivedAt = now
        if (again) return player.leftWithoutForeground("El servicio se volvió a cerrar con música sonando")
        player.noteService("El servicio se cerró con música sonando: se vuelve a levantar")
        MainScope().launch {
            delay(500)   // que el que se cierra termine de cerrarse
            val token = androidx.media3.session.SessionToken(this@NimbeatApp, android.content.ComponentName(this@NimbeatApp, app.nimbeat.playback.PlaybackService::class.java))
            val link = androidx.media3.session.MediaController.Builder(this@NimbeatApp, token).buildAsync()
            try {
                val back = kotlinx.coroutines.withTimeoutOrNull(REVIVE_WAIT_MS) {
                    while (player.isActive() && player.foreground?.invoke() != true) delay(100)
                    true
                }
                if (back == null) player.leftWithoutForeground("El servicio no volvió a primer plano")
            } finally { androidx.media3.session.MediaController.releaseFuture(link) }
        }
    }

    /** El último cierre inesperado, para el informe; null si no hubo. */
    fun lastCrash(): String? = runCatching { java.io.File(filesDir, CRASH_FILE).takeIf { it.exists() }?.readText() }.getOrNull()

    /**
     * Historial de escucha (fase 3d): una canción de la biblioteca cuenta como escuchada tras 30 s sonando (o la mitad, si
     * es más corta). Vive con el proceso, así que cuenta también con la pantalla cerrada.
     */
    private fun recordPlays() = MainScope().launch {
        player   // como en watchWidgets
        snapshotFlow { player.current?.takeIf { it.info != null } }.collectLatest { t ->
            val p = t?.info ?: return@collectLatest
            val need = minOf(30L, (p.durationMs / 2000).takeIf { it > 0 } ?: 30L)
            var heard = 0L
            while (heard < need) {
                delay(1000)
                if (player.playing && !player.paused) heard++
            }
            library.recordPlay(p)
        }
    }
}

/**
 * Las calidades de descarga (D-148): el motor convierte en el teléfono a FLAC 16 bits (Intermedia) u Opus 160 kbps
 * (Bajo espacio). Devuelve el formato que quedó, como "FLAC 16/48" u "Opus 160".
 */
object EngineConverter : app.nimbeat.library.AudioConverter {
    override suspend fun convert(input: java.io.File, output: java.io.File, quality: app.nimbeat.library.DownloadQuality,
                                 tags: Map<String, String>): String = withContext(Dispatchers.Default) {
        val target = if (quality == app.nimbeat.library.DownloadQuality.LOW) app.nimbeat.engine.Transcoder.OPUS160
                     else app.nimbeat.engine.Transcoder.FLAC16
        val json = android.os.ParcelFileDescriptor.open(input, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            app.nimbeat.engine.Transcoder().use { t ->
                kotlinx.coroutines.coroutineScope {
                    // Si se cancela la descarga, el motor corta la conversión y borra el archivo a medias.
                    val watch = launch { try { kotlinx.coroutines.awaitCancellation() } finally { t.cancel() } }
                    try { t.run(pfd.fd, output.path, target, tags) } finally { watch.cancel() }
                }
            }
        }
        val o = org.json.JSONObject(json)
        if (o.optBoolean("cancelled")) throw kotlinx.coroutines.CancellationException("Conversión cancelada")   // no es un fallo: sigue en la cola
        if (o.has("error")) throw java.io.IOException(app.nimbeat.ui.str(R.string.convert_failed, o.getString("error")))
        if (o.optString("format").equals("opus", ignoreCase = true)) "Opus 160"
        else "FLAC ${o.optInt("bits", 16)}/" + (o.optInt("rate") / 1000.0).let { k ->
            if (k == Math.floor(k)) k.toInt().toString() else ("%.1f".format(java.util.Locale.ROOT, k)).replace('.', ',') }
    }
}
