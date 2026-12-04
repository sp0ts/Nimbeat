package app.nimbeat.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.nimbeat.MainActivity
import app.nimbeat.NimbeatApp
import app.nimbeat.R

/**
 * Sesión multimedia (D-16): notificación, pantalla de bloqueo, Bluetooth, segundo plano y, en exclusivo,
 * los botones de volumen con la app cerrada. Media3 solo maneja la sesión: el audio sigue en el motor.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val nimbeat get() = (application as NimbeatApp).player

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
        session = MediaSession.Builder(this, SessionPlayer(nimbeat)).setId("nimbeat").setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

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
        // Sin pantalla ni sesión: nadie puede reanudar desde aquí. La salida se cierra y el DAC vuelve a Android.
        if (!nimbeat.isActive()) nimbeat.shutdown()
        super.onDestroy()
    }
}
