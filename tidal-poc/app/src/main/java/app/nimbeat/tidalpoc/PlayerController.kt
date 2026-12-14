package app.nimbeat.tidalpoc

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class PlayerState(
    val track: Track? = null,
    val stream: StreamInfo? = null,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    /** Formato que recibe el decodificador de Android (lo que de verdad suena). */
    val decoderFormat: String? = null,
    val error: String? = null,
)

/** Reproductor estándar de Android (ExoPlayer). Sin motor propio, ecualizador ni bit-perfect. */
@OptIn(UnstableApi::class)
class PlayerController(context: Context) {
    val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val http = DefaultHttpDataSource.Factory().setUserAgent(TidalConfig.USER_AGENT)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = _state.update { it.copy(playing = isPlaying) }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update { it.copy(buffering = playbackState == Player.STATE_BUFFERING) }
                if (playbackState == Player.STATE_READY) updateDecoderFormat()
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) = updateDecoderFormat()

            override fun onPlayerError(error: PlaybackException) {
                val msg = "${error.errorCodeName}: ${error.cause?.message ?: error.message}"
                DebugLog.add("Error del reproductor: $msg")
                _state.update { it.copy(error = msg, playing = false) }
            }
        })
    }

    fun setLoading(track: Track) {
        exo.stop()
        _state.value = PlayerState(track = track, loading = true)
    }

    fun fail(track: Track, message: String) {
        _state.value = PlayerState(track = track, error = message)
    }

    fun play(track: Track, stream: StreamInfo) {
        if (stream.encrypted) {
            fail(track, "Tidal entregó esta canción cifrada; esta prueba no la puede reproducir.")
            return
        }
        val item = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).build(),
            )
        val source = when (stream.kind) {
            "DASH" -> {
                // Manifiesto que viene dentro de la respuesta de Tidal: se pasa ya leído.
                val manifest = DashManifestParser().parse(
                    Uri.parse("https://api.tidal.com/"),
                    stream.mpd!!.byteInputStream(),
                )
                DashMediaSource.Factory(http).createMediaSource(manifest, item.build())
            }
            else -> ProgressiveMediaSource.Factory(http).createMediaSource(item.setUri(stream.url).build())
        }
        _state.value = PlayerState(track = track, stream = stream, loading = false)
        exo.setMediaSource(source)
        exo.prepare()
        exo.play()
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun seekTo(ms: Long) = exo.seekTo(ms)

    private fun updateDecoderFormat() {
        val f = exo.audioFormat ?: return
        val text = buildString {
            append(f.sampleMimeType ?: f.codecs ?: "?")
            if (f.sampleRate > 0) append(" · ${"%.1f".format(f.sampleRate / 1000.0)} kHz")
            if (f.channelCount > 0) append(" · ${f.channelCount} canales")
            if (f.bitrate > 0) append(" · ${f.bitrate / 1000} kbps")
        }
        if (text != _state.value.decoderFormat) {
            DebugLog.add("Decodificador: $text")
            _state.update { it.copy(decoderFormat = text) }
        }
    }
}
