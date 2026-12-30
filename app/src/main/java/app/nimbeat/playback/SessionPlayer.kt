package app.nimbeat.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player.Commands
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import app.nimbeat.player.Player
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Adaptador de la sesión multimedia sobre el reproductor de Nimbeat (D-16). Media3 ve un "Player" con la cola,
 * la posición y los controles, pero cada orden se traduce a [Player], que maneja el motor. Media3 nunca toca el audio.
 *
 * En exclusivo, con volumen por USB o digital, la sesión se declara de volumen remoto (D-116): Android manda los
 * botones de volumen a Nimbeat aunque la app esté cerrada, en pasos de 2 dB. Con un Chromecast o un equipo DLNA (fase 4),
 * los botones mueven el volumen del equipo.
 */
@OptIn(UnstableApi::class)
class SessionPlayer(private val p: Player, private val by: Player.By = Player.By { "la sesión multimedia" }) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val scope = MainScope()

    /** Lo que cambia la sesión. La posición no está: se lee al momento con [Player.positionSeconds]. */
    private data class Shape(
        val queue: List<Player.Track>, val index: Int, val playing: Boolean, val paused: Boolean, val busy: Boolean,
        val suspended: Boolean, val active: Boolean, val ended: Boolean, val volume: Player.VolumeControl, val steps: Int,
        val meta: Map<*, Player.TrackMeta>, val duration: Double?,
    )

    init {
        scope.launch {
            snapshotFlow {
                Shape(p.queue.toList(), p.index, p.playing, p.paused, p.busy, p.suspended, p.isActive(), p.ended, p.volumeControl,
                    p.volumeSteps(), p.meta.toMap(), p.live?.duration)
            }.collect { invalidateState() }
        }
    }

    override fun getState(): State {
        val commands = Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SEEK_TO_DEFAULT_POSITION,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_MEDIA_ITEM,
            COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_RELEASE,
            // Android Auto y "Reproducir…" por voz (D-136): la cola la arma AutoLibraryCallback antes de llegar aquí.
            COMMAND_SET_MEDIA_ITEM,
        )
        val b = State.Builder()
        // Volumen remoto solo cuando Nimbeat controla el volumen del DAC; si es fijo, los botones no hacen nada.
        when (p.volumeControl) {
            Player.VolumeControl.HARDWARE, Player.VolumeControl.SOFTWARE, Player.VolumeControl.REMOTE -> {
                commands.addAll(COMMAND_GET_DEVICE_VOLUME, COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS, COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)
                b.setDeviceInfo(remote).setDeviceVolume(p.volumeSteps())
            }
            Player.VolumeControl.FIXED -> {
                commands.add(COMMAND_GET_DEVICE_VOLUME)
                val silent = p.exclusiveVolume <= 0f   // con la barra en 0 calla, y los botones la suben: Nimbeat pregunta antes (D-340)
                if (silent) commands.add(COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)
                b.setDeviceInfo(remote).setDeviceVolume(if (silent) 0 else Player.VOLUME_STEPS)
            }
            else -> {}
        }
        b.setAvailableCommands(commands.build())

        val queue = p.queue
        if (queue.isEmpty()) return b.setPlaybackState(STATE_IDLE).build()
        b.setPlaylist(queue.mapIndexed { i, t -> item(i, t) })
        b.setCurrentMediaItemIndex(p.index.coerceIn(0, queue.size - 1))
        b.setContentPositionMs { (p.positionSeconds() * 1000).toLong() }
        val state = when {
            p.busy -> STATE_BUFFERING
            p.playing || p.suspended -> STATE_READY
            p.ended -> STATE_ENDED
            else -> STATE_IDLE   // detenido: la notificación queda, se puede descartar, y el primer plano se suelta al rato (D-299)
        }
        b.setPlaybackState(state)
        b.setPlayWhenReady((p.busy || p.playing) && p.isActive(), PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        return b.build()
    }

    private fun item(i: Int, t: Player.Track): MediaItemData {
        val m = p.meta[t.uri]
        val md = MediaMetadata.Builder()
            .setTitle(m?.title ?: t.name.substringBeforeLast('.'))
            .setArtist(m?.artist)
            .setAlbumTitle(m?.album)
            .setIsPlayable(true)
            .setIsBrowsable(false)
        // La portada, solo en la canción actual: Media3 decodifica y guarda una imagen por cada canción de la cola que la
        // traiga (varios MB cada una, en el hilo principal), y en una cola larga Android puede cerrar la app (D-299).
        if (i == p.index) m?.art?.let { md.setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
        val seconds = p.durationOf(i)
        return MediaItemData.Builder("$i|${t.uri}")
            .setMediaItem(MediaItem.Builder().setMediaId(i.toString()).setUri(t.uri).setMediaMetadata(md.build()).build())
            .setDurationUs(seconds?.let { (it * 1_000_000).toLong() } ?: C.TIME_UNSET)
            .setIsSeekable(true)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        // Tras elegir algo en el auto, Media3 manda "reproducir" enseguida: la cola nueva ya empieza sola y un "reproducir"
        // adelantado reabriría la pista anterior.
        if (playWhenReady && android.os.SystemClock.elapsedRealtime() < holdPlayUntil) return done
        if (playWhenReady) p.play() else p.pause(by)
        return done
    }

    /** La cola la acaba de poner Android Auto (D-136): se ignora el "reproducir" que llega detrás. */
    fun queueSetByBrowser() { holdPlayUntil = android.os.SystemClock.elapsedRealtime() + 2_000 }
    private var holdPlayUntil = 0L

    // La cola ya la puso AutoLibraryCallback (con la copia elegida de cada canción); aquí no hay nada más que hacer.
    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> = done

    override fun handlePrepare(): ListenableFuture<*> = done

    override fun handleStop(): ListenableFuture<*> {
        p.stop(by)
        return done
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when {
            // Al final de la cola, "reproducir" llega como "ir al inicio" + "reproducir": vuelve a empezar la cola,
            // igual que el botón de la app.
            p.ended && seekCommand == COMMAND_SEEK_TO_DEFAULT_POSITION -> p.play()
            mediaItemIndex in p.queue.indices -> p.seekTo(mediaItemIndex, if (positionMs == C.TIME_UNSET) 0.0 else positionMs / 1000.0)
        }
        return done
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        p.setVolumeSteps(deviceVolume)
        return done
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        p.onVolumeKey(true)
        return done
    }

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        p.onVolumeKey(false)
        return done
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return done
    }

    private companion object {
        val done: ListenableFuture<*> = Futures.immediateVoidFuture()
        val remote: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0).setMaxVolume(Player.VOLUME_STEPS).build()
    }
}
