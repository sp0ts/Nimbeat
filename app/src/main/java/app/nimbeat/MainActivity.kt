package app.nimbeat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.nimbeat.player.Player
import app.nimbeat.ui.HomeScreen
import app.nimbeat.ui.NimbeatTheme

/** Pantalla provisional de la fase 1: el reproductor real llega con las fases de biblioteca e interfaz. */
class MainActivity : ComponentActivity() {
    private lateinit var player: Player

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = Player(applicationContext)
        setContent {
            NimbeatTheme {
                HomeScreen(player, onCopy = ::copyReport, onShare = ::shareReport)
            }
        }
    }

    // En exclusivo Android no controla el DAC: los botones de volumen mueven el volumen de Nimbeat (D-26).
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if ((up || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && player.onVolumeKey(up)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        player.release()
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
