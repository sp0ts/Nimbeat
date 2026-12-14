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

/** Pantallas provisionales de las fases 1 y 2: la interfaz de verdad llega en la fase 3. */
class MainActivity : ComponentActivity() {
    private lateinit var player: Player
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = (application as NimbeatApp).player
        // Conectarse a la sesión crea el servicio: así, al reproducir, Media3 lo pasa a primer plano (D-16).
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        setContent {
            NimbeatTheme {
                RootScreen((application as NimbeatApp).library, player, onCopy = ::copyReport, onShare = ::shareReport)
            }
        }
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
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Informe Nimbeat", player.report()))
    }

    private fun shareReport() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Informe Nimbeat")
            .putExtra(Intent.EXTRA_TEXT, player.report())
        startActivity(Intent.createChooser(send, "Compartir informe"))
    }
}
