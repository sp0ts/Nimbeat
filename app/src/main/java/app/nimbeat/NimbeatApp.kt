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
    companion object { private const val CRASH_FILE = "last_crash.txt" }
    val library: Library by lazy {
        Library(this, BuildConfig.DROPBOX_APP_KEY, userAgent = "Nimbeat/${BuildConfig.VERSION_NAME} (Android music player)",
            // Claves de cliente de Tidal (D-132): llegan al compilar desde local.properties o los secretos de la CI; sin ellas, no hay Tidal.
            tidalKeys = app.nimbeat.library.tidal.TidalKeys(BuildConfig.TIDAL_DEVICE_CLIENT_ID, BuildConfig.TIDAL_DEVICE_CLIENT_SECRET,
                BuildConfig.TIDAL_PKCE_CLIENT_ID, BuildConfig.TIDAL_PKCE_CLIENT_SECRET))
    }
    val ui: UiSettings by lazy { UiSettings(this) }
    /** La prueba de la salida directa del teléfono (D-137). */
    val directProbe by lazy { app.nimbeat.player.DirectProbeRunner(this) }
    /** Revisión de MQA en segundo plano (D-145). */
    val mqaScan by lazy { MqaScan(this, library, MainScope()) }
    val player: Player by lazy { Player(this).also { it.openRemote = library::open; it.directLink = library::directLink
        it.loadAnalysisFn = library::analysisOf; it.saveAnalysisFn = { a -> library.saveAnalysis(a) } } }

    override fun onCreate() {
        super.onCreate()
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
        prepareNext()
        watchDownloads()
        watchWidgets()
        watchMqa()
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

    /** Los widgets (D-142) siguen la canción, la pausa y la portada. */
    private fun watchWidgets() = MainScope().launch {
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

    /** El último cierre inesperado, para el informe; null si no hubo. */
    fun lastCrash(): String? = runCatching { java.io.File(filesDir, CRASH_FILE).takeIf { it.exists() }?.readText() }.getOrNull()

    /**
     * Historial de escucha (fase 3d): una canción de la biblioteca cuenta como escuchada tras 30 s sonando (o la mitad, si
     * es más corta). Vive con el proceso, así que cuenta también con la pantalla cerrada.
     */
    /** Con Wi-Fi, las dos canciones que vienen se bajan a la caché (D-147): si después se corta, suenan igual. */
    private fun prepareNext() = MainScope().launch {
        snapshotFlow { player.current?.key to player.upcoming(2).map { it.key } }.distinctUntilChanged().collectLatest {
            library.prefetch(player.upcoming(2).mapNotNull { it.info })
        }
    }

    private fun recordPlays() = MainScope().launch {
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
