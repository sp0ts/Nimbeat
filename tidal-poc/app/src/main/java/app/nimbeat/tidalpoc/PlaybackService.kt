package app.nimbeat.tidalpoc

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Servicio de Media3: notificación y reproducción con la pantalla apagada. Nada más. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession.Builder(this, (application as PocApp).player.exo).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        // El reproductor es de la app, no del servicio: solo se suelta la sesión.
        session?.release()
        session = null
        super.onDestroy()
    }
}
