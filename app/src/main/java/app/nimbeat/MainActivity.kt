package app.nimbeat

import app.nimbeat.R

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.lifecycle.lifecycleScope
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.nimbeat.playback.PlaybackService
import app.nimbeat.player.Player
import app.nimbeat.ui.NimbeatTheme
import app.nimbeat.ui.Nb
import app.nimbeat.ui.Permissions
import app.nimbeat.ui.RootScreen
import com.google.common.util.concurrent.ListenableFuture

/** La única actividad: la interfaz es Compose (D-121) y el reproductor vive en la aplicación. */
class MainActivity : ComponentActivity() {
    private lateinit var player: Player
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = (application as NimbeatApp).player
        // Conectarse a la sesión crea el servicio: así, al reproducir, Media3 lo pasa a primer plano (D-16).
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        val app = application as NimbeatApp
        val ui = app.ui   // antes del tema: carga la paleta y el tema guardados
        Nb.systemDark = isNightMode(resources.configuration)
        setContent {
            // Íconos de la barra de estado legibles en el tema elegido (D-151), aunque no sea el del sistema.
            val dark = Nb.dark
            androidx.compose.runtime.LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                )
            }
            NimbeatTheme {
                RootScreen(app.library, player, ui, onCopy = ::copyReport, onShare = ::shareReport, checkPermissions = true)
            }
        }
        openWith(intent)
        askNotificationsForDownloads(app)
    }

    /**
     * Android 13 o más: la primera vez que hay descargas en la cola se pide permiso para mostrar su notificación
     * (D-141). Sin él, las descargas siguen igual, solo que sin el aviso de progreso.
     */
    private fun askNotificationsForDownloads(app: NimbeatApp) {
        val permission = Permissions.NOTIFICATIONS
        fun offered() = Permissions.shown(this) || Permissions.refused(this, permission) || Permissions.granted(this, permission)
        if (!Permissions.asksNotifications() || offered()) return
        lifecycleScope.launch {
            app.library.downloads.state.first { it.active }
            if (offered()) return@launch   // se ofreció en la lista de permisos mientras tanto (D-345)
            Permissions.noteAsked(this@MainActivity, permission)
            requestPermissions(arrayOf(permission), 41)   // sin respuesta que esperar
        }
    }

    private fun isNightMode(c: android.content.res.Configuration) =
        (c.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** La actividad no se recrea al cambiar el modo oscuro del sistema (manifest): el tema Sistema lo sigue aquí. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Nb.systemDark = isNightMode(newConfig)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openWith(intent)
    }

    /** "Abrir con Nimbeat" desde otra app: suena sin agregarse a la biblioteca (D-127). */
    private fun openWith(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            // Compartir una playlist desde Spotify, Apple Music o Tidal (D-131).
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { app.nimbeat.ui.IncomingLink.text.value = it }
            intent.action = null
            return
        }
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        intent.data = null
        player.loadFiles(listOf(uri))
    }

    /** Un permiso se puede dar o quitar en los ajustes del teléfono (D-345). */
    override fun onResume() {
        super.onResume()
        player.permissionsChanged()
    }

    override fun onStop() {
        super.onStop()
        player.saveSession()
    }

    // En exclusivo Android no controla el DAC: los botones de volumen mueven el volumen de Nimbeat (D-26).
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if ((up || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && player.onVolumeKey(up)) return true
        return super.onKeyDown(keyCode, event)
    }

    // El reproductor no se libera aquí: sigue sonando en segundo plano. Lo libera el servicio cuando nadie lo usa.
    override fun onDestroy() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        super.onDestroy()
    }

    private fun copyReport() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.report_title), report()))
    }

    /**
     * El informe del reproductor, el registro de Tidal si hay cuenta (sin datos de la cuenta ni claves, D-132), por qué Android cerró
     * la app las últimas veces (D-344) y el último cierre inesperado, si lo hubo.
     */
    private fun report(): String {
        val app = application as NimbeatApp
        val tidal = app.library.tidal.diagnostics.value
        return player.report() +
            (if (tidal.isEmpty()) "" else "\n\n== Tidal ==\n" + tidal.takeLast(40).joinToString("\n")) +
            app.directProbe.report() +
            (ExitReasons.last(app).takeIf { it.isNotEmpty() }?.let { "\n\n== Últimos cierres de la app, según Android ==\n" + it.joinToString("\n") } ?: "") +
            (app.lastCrash()?.let { "\n\n== Último cierre inesperado ==\n$it" } ?: "")
    }

    private fun shareReport() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.report_title))
            .putExtra(Intent.EXTRA_TEXT, report())
        startActivity(Intent.createChooser(send, getString(R.string.report_share)))
    }
}
