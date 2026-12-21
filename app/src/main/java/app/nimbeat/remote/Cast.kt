package app.nimbeat.remote

import android.content.Context
import android.net.Uri
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueData
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.api.PendingResult
import com.google.android.gms.common.api.Result
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Opciones de Cast (D-23, D-124): el receptor estándar de Google, sin registrar una app propia. La notificación y la
 * sesión multimedia de Cast se apagan: las maneja Nimbeat con Media3 (D-16), como con cualquier otra salida.
 */
class NimbeatCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setCastMediaOptions(CastMediaOptions.Builder().setNotificationOptions(null).setMediaSessionEnabled(false).build())
        .setStopReceiverApplicationWhenEndingSession(true)
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/** Búsqueda de Chromecast con MediaRouter y conexión con el framework de Cast. Todo en el hilo principal. */
class CastLink(private val context: Context) {
    private var castContext: CastContext? = null
    private val router by lazy { MediaRouter.getInstance(context) }
    private val selector by lazy {
        MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
            .build()
    }
    private var onChange: (() -> Unit)? = null
    private val callback = object : MediaRouter.Callback() {
        override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) { onChange?.invoke() }
        override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) { onChange?.invoke() }
        override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) { onChange?.invoke() }
    }
    /** Por qué no hay Chromecast (sin Google Play Services, por ejemplo). */
    var unavailable: String? = null; private set

    /** Inicia el framework de Cast. false si este teléfono no lo tiene. */
    suspend fun init(): Boolean {
        if (castContext != null) return true
        if (unavailable != null) return false
        return try {
            castContext = suspendCancellableCoroutine { c ->
                CastContext.getSharedInstance(context, Executors.newSingleThreadExecutor())
                    .addOnSuccessListener { c.resume(it) }
                    .addOnFailureListener { c.resumeWithException(it) }
            }
            true
        } catch (e: Exception) {
            unavailable = "Chromecast no está disponible en este teléfono (${e.message ?: "sin Google Play Services"})"
            false
        }
    }

    fun startDiscovery(active: Boolean, changed: () -> Unit) {
        onChange = changed
        router.addCallback(selector, callback,
            if (active) MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
            else MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
    }

    fun stopDiscovery() {
        router.removeCallback(callback)
        onChange = null
    }

    fun devices(): List<RemoteDevice> = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }.map { r ->
        val cd = CastDevice.getFromBundle(r.extras)
        RemoteDevice("cast:" + (cd?.deviceId ?: r.id), r.name, RemoteDevice.Kind.CAST, cd?.modelName ?: r.description ?: "")
    }

    /** Se conecta al Chromecast (selecciona la ruta y espera la sesión). */
    suspend fun connect(dev: RemoteDevice): CastRenderer {
        val ctx = castContext ?: throw RemoteException(unavailable ?: "Chromecast no está listo")
        val route = router.routes.firstOrNull { r ->
            val cd = CastDevice.getFromBundle(r.extras)
            "cast:" + (cd?.deviceId ?: r.id) == dev.id
        } ?: throw RemoteException("El Chromecast ya no aparece en la red")
        val sm = ctx.sessionManager
        sm.currentCastSession?.takeIf { it.isConnected && it.castDevice?.deviceId == CastDevice.getFromBundle(route.extras)?.deviceId }
            ?.let { return CastRenderer(dev, it, this) }
        val session = withTimeout(25_000) {
            suspendCancellableCoroutine { c ->
                val l = object : SessionManagerListener<CastSession> {
                    fun done(s: CastSession?, error: String?) {
                        sm.removeSessionManagerListener(this, CastSession::class.java)
                        if (!c.isActive) return
                        if (s != null) c.resume(s) else c.resumeWithException(RemoteException(error ?: "No se pudo conectar"))
                    }
                    override fun onSessionStarted(s: CastSession, id: String) = done(s, null)
                    override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) = done(s, null)
                    override fun onSessionStartFailed(s: CastSession, error: Int) = done(null, "El Chromecast no aceptó la conexión (código $error)")
                    override fun onSessionResumeFailed(s: CastSession, error: Int) = done(null, "El Chromecast no aceptó la conexión (código $error)")
                    override fun onSessionEnded(s: CastSession, error: Int) {}
                    override fun onSessionEnding(s: CastSession) {}
                    override fun onSessionStarting(s: CastSession) {}
                    override fun onSessionResuming(s: CastSession, id: String) {}
                    override fun onSessionSuspended(s: CastSession, reason: Int) {}
                }
                sm.addSessionManagerListener(l, CastSession::class.java)
                c.invokeOnCancellation { sm.removeSessionManagerListener(l, CastSession::class.java) }
                router.selectRoute(route)
            }
        }
        return CastRenderer(dev, session, this)
    }

    fun disconnect() {
        castContext?.sessionManager?.endCurrentSession(true)
        router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
    }
}

/**
 * Un Chromecast conectado. La cola remota lleva la canción actual y la siguiente (con precarga), así el Chromecast
 * pasa solo de una a otra: queda un silencio corto, porque el receptor estándar no hace gapless.
 */
class CastRenderer(override val device: RemoteDevice, private val session: CastSession, private val link: CastLink) : Renderer {
    override val caps: Formats.Caps = Formats.CAST
    override val supportsNext = true
    override val hasVolume = true
    private val rmc: RemoteMediaClient get() = session.remoteMediaClient ?: throw RemoteException("Se perdió la conexión con el Chromecast")

    override suspend fun load(item: RemoteItem, at: Double) {
        val queue = MediaQueueData.Builder().setItems(listOf(queueItem(item))).setStartIndex(0)
            .setRepeatMode(MediaStatus.REPEAT_MODE_REPEAT_OFF).build()
        val req = MediaLoadRequestData.Builder().setQueueData(queue).setAutoplay(true).setCurrentTime((at * 1000).toLong()).build()
        rmc.load(req).await("cargar la canción")
    }

    override suspend fun setNext(item: RemoteItem?) {
        val c = rmc
        val st = c.mediaStatus ?: return
        val after = st.queueItems.dropWhile { it.itemId != st.currentItemId }.drop(1).map { it.itemId }
        if (after.isNotEmpty()) c.queueRemoveItems(after.toIntArray(), null).await("cambiar la siguiente")
        if (item != null) c.queueAppendItem(queueItem(item), null).await("agregar la siguiente")
    }

    override suspend fun play() { rmc.play().await("reproducir") }
    override suspend fun pause() { rmc.pause().await("pausar") }
    override suspend fun stop() { rmc.stop().await("detener") }
    override suspend fun seek(seconds: Double) {
        rmc.seek(MediaSeekOptions.Builder().setPosition((seconds * 1000).toLong()).build()).await("adelantar")
    }

    override suspend fun setVolume(v: Float) { session.volume = v.coerceIn(0f, 1f).toDouble() }

    override suspend fun status(): RemoteStatus {
        if (!session.isConnected) return RemoteStatus(RemoteState.ERROR, 0.0, 0.0, null, error = "Se perdió la conexión con el Chromecast")
        val c = rmc
        val st = c.mediaStatus
        val state = when (st?.playerState) {
            MediaStatus.PLAYER_STATE_PLAYING -> RemoteState.PLAYING
            MediaStatus.PLAYER_STATE_PAUSED -> RemoteState.PAUSED
            MediaStatus.PLAYER_STATE_BUFFERING, MediaStatus.PLAYER_STATE_LOADING -> RemoteState.BUFFERING
            MediaStatus.PLAYER_STATE_IDLE -> when (st.idleReason) {
                MediaStatus.IDLE_REASON_FINISHED -> RemoteState.ENDED
                MediaStatus.IDLE_REASON_ERROR -> RemoteState.ERROR
                else -> RemoteState.STOPPED
            }
            else -> RemoteState.NO_MEDIA
        }
        return RemoteStatus(
            state, c.approximateStreamPosition / 1000.0, c.streamDuration.coerceAtLeast(0) / 1000.0,
            c.mediaInfo?.contentUrl ?: c.mediaInfo?.contentId, session.volume.toFloat(),
            if (state == RemoteState.ERROR) "El Chromecast no pudo reproducir la canción" else null,
        )
    }

    override fun release() = link.disconnect()

    private fun queueItem(item: RemoteItem): MediaQueueItem {
        val md = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, item.title)
            item.artist?.let { putString(MediaMetadata.KEY_ARTIST, it) }
            item.album?.let { putString(MediaMetadata.KEY_ALBUM_TITLE, it) }
            item.artUrl?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val info = MediaInfo.Builder(item.url).setContentUrl(item.url).setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(item.mime).setMetadata(md)
            .apply { if (item.seconds > 0) setStreamDuration((item.seconds * 1000).toLong()) }
            .build()
        return MediaQueueItem.Builder(info).setAutoplay(true).setPreloadTime(20.0)
            .setCustomData(JSONObject().put("key", item.key)).build()
    }

    private suspend fun <R : Result> PendingResult<R>.await(what: String): R = suspendCancellableCoroutine { c ->
        setResultCallback { r ->
            if (r.status.isSuccess) c.resume(r)
            else c.resumeWithException(RemoteException("El Chromecast no pudo $what" + (r.status.statusMessage?.let { " ($it)" } ?: "")))
        }
    }
}
