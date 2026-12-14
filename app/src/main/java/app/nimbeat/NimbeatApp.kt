package app.nimbeat

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import app.nimbeat.ui.UiSettings
import java.util.concurrent.atomic.AtomicBoolean

/** El reproductor vive con el proceso: la pantalla puede cerrarse mientras la sesión multimedia sigue sonando. */
class NimbeatApp : Application() {
    val library: Library by lazy { Library(this, BuildConfig.DROPBOX_APP_KEY) }
    val ui: UiSettings by lazy { UiSettings(this) }
    val player: Player by lazy { Player(this).also { it.openRemote = library::open } }

    override fun onCreate() {
        super.onCreate()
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
    }
}
