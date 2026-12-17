package app.nimbeat.remote

import app.nimbeat.R
import app.nimbeat.ui.str

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.nimbeat.engine.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil

/**
 * Prepara cada canción para un equipo de la red (D-124): la abre con el motor para saber qué es, decide si va intacta o
 * convertida ([Formats.plan]) y la publica en el [MediaServer] (o, en Chromecast con Dropbox, le da el enlace directo).
 */
class Publisher(
    private val context: Context,
    private val server: MediaServer,
    /** Abre una canción (del teléfono o de la nube). */
    private val openFd: suspend (Uri) -> ParcelFileDescriptor?,
    /** Enlace directo a la nube (Dropbox), o null si la canción está en el teléfono o descargada. */
    private val directLink: suspend (Uri) -> String?,
) {
    class Prepared(val item: RemoteItem, val source: Formats.Source)

    /** Ecualizador y ReplayGain para los motores que convierten (D-126): [dsp] como lo recibe [NativeEngine.setDsp]. */
    class Processing(val dsp: DoubleArray, val rgMode: Int, val rgUntaggedDb: Double, val rgPreventClip: Boolean) {
        fun applyTo(e: NativeEngine) {
            e.setDsp(dsp)
            e.setReplayGain(rgMode, rgUntaggedDb, rgPreventClip)
        }
    }

    @Volatile private var processing: Processing? = null
    private val running = java.util.concurrent.CopyOnWriteArraySet<NativeEngine>()

    /** Cambió el ecualizador o ReplayGain: se aplica también a lo que se está convirtiendo. */
    fun update(p: Processing) {
        processing = p
        running.forEach { runCatching { p.applyTo(it) } }
    }

    data class Song(
        val key: Long, val uri: Uri, val fileName: String, val title: String, val artist: String?, val album: String?,
        val artPath: String?, val artBytes: ByteArray?, val offline: Boolean,
    )

    suspend fun prepare(song: Song, renderer: Renderer, forceConvert: String?, processing: Processing): Prepared = withContext(Dispatchers.IO) {
        this@Publisher.processing = processing
        val ip = RemoteDevices.localAddress(context)?.hostAddress ?: throw RemoteException(str(R.string.rm_no_wifi))
        server.start()
        val base = "http://$ip:${server.port}"
        val ext = song.fileName.substringAfterLast('.', "").lowercase()
        val (src, size) = probe(song.uri, ext)
        // Tidal (D-132): el audio llega en otro envase (MP4 por segmentos) y su dirección caduca; se entrega convertido.
        val plan = Formats.plan(src, renderer.caps, forceConvert ?: if (song.uri.scheme == "tidal") str(R.string.rm_tidal_converted) else null)
        val art = artPath(song)?.let { "$base$it" }
        val item = when (plan) {
            is Formats.Plan.Original -> {
                val direct = if (renderer is CastRenderer && !song.offline && song.uri.scheme != "content" && song.uri.scheme != "file")
                    runCatching { directLink(song.uri) }.getOrNull() else null
                if (direct != null) {
                    RemoteItem(song.key, direct, plan.mime, song.title, song.artist, song.album, art, src.seconds, RemoteItem.Delivery.Direct)
                } else {
                    val body = ChannelBody(size) { channel(song.uri) }
                    val path = server.publish(MediaServer.Entry(body, plan.mime, dlnaProfile(plan.mime)), "${song.key}.$ext")
                    RemoteItem(song.key, "$base$path", plan.mime, song.title, song.artist, song.album, art, src.seconds, RemoteItem.Delivery.Original)
                }
            }
            is Formats.Plan.Convert -> {
                val container = if (plan.container == Formats.Container.WAV24) NativeEngine.Container.S24_PACKED else NativeEngine.Container.S16
                val wire = wireOf(song.uri, plan.rates)
                val rate = wire.getInt("sampleRate")
                val frames = ceil(src.seconds * rate).toLong()
                val body = ConvertedBody(plan.container, rate, 2, frames) { start -> EnginePcm(song.uri, plan.rates, start.toDouble() / rate, container) }
                val mime = plan.mime(rate)
                val path = server.publish(MediaServer.Entry(body, mime, if (plan.container == Formats.Container.L16) "LPCM" else null),
                    "${song.key}.${plan.container.ext}")
                val bits = plan.container.bits
                val detail = "${if (plan.container == Formats.Container.L16) "L16" else "WAV"} $bits bit / ${Formats.khz(rate)}" +
                    (wire.optString("conversion").takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
                RemoteItem(song.key, "$base$path", mime, song.title, song.artist, song.album, art, src.seconds,
                    RemoteItem.Delivery.Converted(plan.container, rate, bits, plan.reason, detail))
            }
        }
        Prepared(item, src)
    }

    /** Abre la canción con el motor: formato y duración (sin preparar la salida). */
    private suspend fun probe(uri: Uri, ext: String): Pair<Formats.Source, Long> {
        val pfd = openFd(uri) ?: throw RemoteException(str(R.string.rm_cant_open_song))
        return pfd.use { p ->
            val info = NativeEngine().use { e -> JSONObject(e.openFile(p.fd, 0)) }
            if (info.has("error")) throw RemoteException(info.getString("error"))
            Formats.Source(
                ext = ext, codec = info.getString("codec"), dsd = info.getString("kind") == "DSD",
                sampleRate = info.getInt("sampleRate"), bits = info.getInt("bits"), seconds = info.getDouble("seconds"),
                lossless = info.optBoolean("lossless", true),
            ) to p.statSize
        }
    }

    /** La frecuencia y conversión que elegiría el motor para [rates] (igual que al abrir una salida). */
    private suspend fun wireOf(uri: Uri, rates: IntArray): JSONObject {
        val pfd = openFd(uri) ?: throw RemoteException(str(R.string.rm_cant_open_song))
        return NativeEngine().use { e ->
            pfd.use { e.openFile(it.fd, 0) }
            val w = JSONObject(e.prepare(NativeEngine.DsdMode.DOP, rates, dsdToPcm = true))
            e.stop()
            if (w.has("error")) throw RemoteException(w.getString("error"))
            w
        }
    }

    private fun channel(uri: Uri): java.nio.channels.FileChannel {
        val pfd = runBlocking { openFd(uri) } ?: throw java.io.IOException(str(R.string.rm_couldnt_open))
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).channel
    }

    private fun artPath(song: Song): String? {
        val bytes = song.artPath?.let { runCatching { File(it).readBytes() }.getOrNull() } ?: song.artBytes ?: return null
        val mime = if (bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
        return server.publish(MediaServer.Entry(BytesBody(bytes), mime, if (mime == "image/png") "PNG_LRG" else "JPEG_MED"),
            "${song.key}.${if (mime == "image/png") "png" else "jpg"}")
    }

    private fun dlnaProfile(mime: String): String? = when (mime) {
        "audio/mpeg" -> "MP3"
        "audio/wav" -> "WAV"
        else -> null
    }

    /** El motor convirtiendo la canción desde [startSeconds]: PCM a la frecuencia que elige para [rates]. */
    private inner class EnginePcm(uri: Uri, rates: IntArray, startSeconds: Double, private val container: NativeEngine.Container) : PcmStream {
        private val engine = NativeEngine()
        private val buffer: ByteBuffer = ByteBuffer.allocateDirect(64 * 1024)

        init {
            val pfd = runBlocking { openFd(uri) } ?: run { engine.close(); throw java.io.IOException(str(R.string.rm_couldnt_open_song)) }
            var ok = pfd.use { !JSONObject(engine.openFile(it.fd, 0)).has("error") }
            processing?.applyTo(engine)
            if (ok && startSeconds > 0) engine.seek(0, startSeconds)
            ok = ok && !JSONObject(engine.prepare(NativeEngine.DsdMode.DOP, rates, dsdToPcm = true)).has("error")
            if (!ok) { engine.close(); throw java.io.IOException(str(R.string.rm_engine_convert)) }
            running += engine
        }

        override fun read(buf: ByteArray, off: Int, len: Int): Int {
            val frame = 2 * container.bytes
            val want = (minOf(len, buffer.capacity()) / frame) * frame
            if (want == 0) return 0
            buffer.clear()
            val n = engine.readWire(buffer, want, container)
            if (n <= 0) return n
            buffer.get(buf, off, n)
            return n
        }

        override fun close() {
            running -= engine
            engine.stop()
            engine.close()
        }
    }
}
