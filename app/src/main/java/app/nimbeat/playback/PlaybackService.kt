package app.nimbeat.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import app.nimbeat.ui.trackOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.nimbeat.MainActivity
import app.nimbeat.NimbeatApp
import app.nimbeat.R

/**
 * Sesión multimedia (D-16): notificación, pantalla de bloqueo, Bluetooth, segundo plano y, en exclusivo,
 * los botones de volumen con la app cerrada. Media3 solo maneja la sesión: el audio sigue en el motor.
 * Es también la biblioteca que ve Android Auto (D-136, [AutoBrowser]).
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var callback: AutoLibraryCallback? = null
    private val app get() = application as NimbeatApp
    private val nimbeat get() = app.player

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).setChannelName(R.string.notification_channel).build()
        )
        val player = SessionPlayer(nimbeat)
        val library = app.library
        val cb = AutoLibraryCallback(AutoBrowser(library)) { ids, start ->
            val tracks = library.playablesOf(ids).map(::trackOf)
            withContext(Dispatchers.Main) {
                if (tracks.isNotEmpty()) {
                    player.queueSetByBrowser()
                    nimbeat.setQueue(tracks, start.coerceIn(0, tracks.size - 1))
                }
            }
        }
        callback = cb
        session = MediaLibrarySession.Builder(this, player, cb).setId("nimbeat").setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    // Se cerró la app desde recientes: si suena, sigue sonando; si no, se libera todo (también el DAC).
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!nimbeat.isActive()) {
            nimbeat.shutdown()
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.let { s ->
            s.player.release()
            s.release()
        }
        session = null
        callback?.release()
        callback = null
        // Sin pantalla ni sesión: nadie puede reanudar desde aquí. La salida se cierra y el DAC vuelve a Android.
        if (!nimbeat.isActive()) nimbeat.shutdown()
        super.onDestroy()
    }
}
