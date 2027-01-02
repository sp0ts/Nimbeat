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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.media3.session.CommandButton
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
    private val main = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    /** El Me gusta de la canción que suena, para el botón de la notificación (D-164). */
    @Volatile private var liked = false
    private var callback: AutoLibraryCallback? = null
    private val app get() = application as NimbeatApp
    private val nimbeat get() = app.player

    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
        val player = SessionPlayer(nimbeat) { whoAsks() }
        nimbeat.foreground = inForeground
        setListener(object : Listener {
            // Android no dejó pasar a primer plano (la app estaba detrás): sin él no puede seguir sonando (D-344).
            override fun onForegroundServiceStartNotAllowedException() {
                nimbeat.leftWithoutForeground("Android no dejó pasar a primer plano")
                tellStopped()
            }
        })
        val library = app.library
        // Me gusta en la notificación (D-164): un botón de corazón que marca o desmarca la canción que suena.
        val like = androidx.media3.session.SessionCommand(LIKE, android.os.Bundle.EMPTY)
        val toggleLike = {
            nimbeat.current?.info?.trackId?.let { id -> library.setLiked(id, !liked) }
            Unit
        }
        val cb = AutoLibraryCallback(AutoBrowser(library), custom = mapOf(like to toggleLike)) { ids, start ->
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
        main.launch {
            androidx.compose.runtime.snapshotFlow { nimbeat.current?.info?.trackId }
                .flatMapLatest { id -> if (id == null) flowOf(null) else library.dao.likedFlow(id) }
                .collect { on ->
                    liked = on == true
                    val icon = if (on == true) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
                    val buttons = if (on == null) emptyList() else listOf(
                        CommandButton.Builder(icon).setDisplayName(getString(if (on) R.string.notification_unlike else R.string.notification_like))
                            .setSessionCommand(like).build())
                    session?.setMediaButtonPreferences(buttons)
                }
        }
    }

    private companion object {
        const val LIKE = "app.nimbeat.LIKE"
        const val STOPPED_ID = 7201
    }

    /** El servicio está en primer plano: Media3 lo pidió y Android lo aceptó. */
    private var onStage = false
    private val inForeground = { onStage }

    // Media3 llama aquí cada vez que cambia la sesión, y el futuro termina cuando ya pasó (o no) a primer plano.
    override fun onUpdateNotificationAsync(session: MediaSession, startInForegroundRequired: Boolean): com.google.common.util.concurrent.ListenableFuture<Void> {
        if (!startInForegroundRequired) onStage = false
        val done = super.onUpdateNotificationAsync(session, startInForegroundRequired)
        if (startInForegroundRequired) done.addListener({
            onStage = runCatching { done.get() }.isSuccess && (android.os.Build.VERSION.SDK_INT < 29 || foregroundServiceType != 0)
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
        return done
    }

    /** Quién manda la orden en curso, para Diagnóstico: el paquete, traducido si es de los de siempre. */
    private fun whoAsks(): String = when (val from = session?.controllerForCurrentRequest?.packageName) {
        null, "android", MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME -> "un botón del sistema (audífonos, auto o notificación)"
        packageName, "com.android.systemui" -> "la notificación"
        "com.android.bluetooth" -> "el Bluetooth"
        "com.google.android.projection.gearhead" -> "Android Auto"
        else -> from
    }

    /** Un aviso que no necesita primer plano: tocarlo abre la app, donde Reproducir sí puede. */
    private fun tellStopped() {
        val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
        val channel = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        runCatching {
            manager.createNotificationChannel(android.app.NotificationChannel(channel, getString(R.string.notification_channel), android.app.NotificationManager.IMPORTANCE_LOW))
            manager.notify(STOPPED_ID, android.app.Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_w_note)
                .setContentTitle(getString(R.string.notification_stopped)).setContentText(getString(R.string.notification_stopped_text))
                .setContentIntent(session?.sessionActivity).setAutoCancel(true).build())
        }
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
        main.cancel()
        session?.let { s ->
            s.player.release()
            s.release()
        }
        session = null
        callback?.release()
        callback = null
        if (nimbeat.foreground === inForeground) nimbeat.foreground = null
        // Sin pantalla ni sesión: nadie puede reanudar desde aquí. La salida se cierra y el DAC vuelve a Android. Con música
        // sonando, el servicio se vuelve a levantar: sin él, Android la calla o la congela (D-344).
        if (!nimbeat.isActive()) nimbeat.shutdown() else app.reviveService()
        super.onDestroy()
    }
}
