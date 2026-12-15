package app.nimbeat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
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
        val ui = app.ui   // antes del tema: carga la paleta guardada
        setContent {
            NimbeatTheme {
                RootScreen(app.library, player, ui, onCopy = ::copyReport, onShare = ::shareReport)
            }
        }
        openWith(intent)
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
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Informe Nimbeat", report()))
    }

    /**
     * El informe del reproductor, el registro de Tidal si hay cuenta (sin datos de la cuenta ni claves, D-132) y el último
     * cierre inesperado de la app, si lo hubo.
     */
    private fun report(): String {
        val app = application as NimbeatApp
        val tidal = app.library.tidal.diagnostics.value
        return player.report() +
            (if (tidal.isEmpty()) "" else "\n\n== Tidal ==\n" + tidal.takeLast(40).joinToString("\n")) +
            app.directProbe.report() +
            (app.lastCrash()?.let { "\n\n== Último cierre inesperado ==\n$it" } ?: "")
    }

    private fun shareReport() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Informe Nimbeat")
            .putExtra(Intent.EXTRA_TEXT, report())
        startActivity(Intent.createChooser(send, "Compartir informe"))
    }
}
