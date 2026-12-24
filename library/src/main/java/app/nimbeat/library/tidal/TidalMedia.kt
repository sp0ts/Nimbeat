package app.nimbeat.library.tidal

import app.nimbeat.library.tr
import app.nimbeat.library.stream.RangeFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference

/**
 * Una pista de Tidal como un archivo para el motor (D-132): un tamaño conocido y un [RangeFetcher] que lo lee desde
 * cualquier punto, para que entre por la misma lectura por partes que Dropbox (seek, gapless y caché incluidos).
 *
 * - Calidad CD y AAC: Tidal da un archivo directo; se lee con Range.
 * - Hi-Res: Tidal da segmentos DASH (un MP4 fragmentado partido en trozos). El archivo virtual es el segmento de
 *   inicio + los segmentos uno tras otro, que es un MP4 válido. Si los segmentos no traen su propio índice (`sidx`), se
 *   agrega uno global después del inicio para que el seek salte directo en vez de recorrer todos los fragmentos.
 *   Los dos casos se comprobaron con FFmpeg: la salida es idéntica bit a bit a la del FLAC original, también tras seeks.
 */
class TidalMedia private constructor(
    val size: Long, val ext: String, internal val audioFormat: TidalAudioFormat, val fetcher: RangeFetcher,
) {

    companion object {
        /** [refresh]: vuelve a pedir la pista a Tidal (las direcciones firmadas caducan). */
        suspend fun prepare(http: OkHttpClient, stream: TStream, durationMs: Long = 0, refresh: suspend () -> TStream): TidalMedia = when (stream) {
            is TStream.Direct -> direct(http, stream, durationMs, refresh)
            is TStream.Dash -> dash(http, stream, refresh)
            is TStream.Encrypted -> throw IOException(tr("Tidal entregó esta pista cifrada: Nimbeat no puede reproducirla", "Tidal sent this track encrypted: Nimbeat can't play it"))
        }

        private suspend fun direct(http: OkHttpClient, first: TStream.Direct, durationMs: Long, refresh: suspend () -> TStream): TidalMedia {
            var url = first.url
            val (size, head) = withContext(Dispatchers.IO) { probe(http, url, 42) }
            val flac = flacStreamInfo(head)
            val rate = flac?.first?.takeIf { it > 0 } ?: first.sampleRate
            val codec = if (flac != null) "FLAC" else first.audioCodec
            val ext = if (codec == "FLAC") "flac" else "m4a"
            val bits = if (codec in setOf("FLAC", "ALAC")) flac?.second ?: first.bitDepth else 0
            val seconds = if (flac != null && flac.first > 0) flac.third.toDouble() / flac.first else 0.0
            val estimated = seconds <= 0 && durationMs > 0 && codec.isNotEmpty()
            val average = TidalAudioFormat.averageKbps(size, if (estimated) durationMs / 1000.0 else seconds)
            val format = TidalAudioFormat(first.quality, codec, rate, bits, average, estimated)
            return TidalMedia(size, ext, format) { offset, consume ->
                withContext(Dispatchers.IO) {
                    try {
                        get(http, url, offset, null, consume)
                    } catch (e: Expired) {
                        val again = refresh() as? TStream.Direct ?: throw IOException(tr("Tidal ya no entrega esta pista", "Tidal no longer serves this track"))
                        if (again.copy(url = first.url) != first || probe(http, again.url, 1).first != size) {
                            throw IOException(tr("Tidal cambió el formato de la pista", "Tidal changed the track's format"))
                        }
                        url = again.url
                        get(http, url, offset, null, consume)
                    }
                }
            }
        }

        private suspend fun dash(http: OkHttpClient, first: TStream.Dash, refresh: suspend () -> TStream): TidalMedia {
            val mpd = Mpd.parse(first.mpd)
            val segments = AtomicReference(mpd.segments)
            val init = withContext(Dispatchers.IO) { whole(http, mpd.initUrl) }
            val gate = Semaphore(8)
            val probes = coroutineScope {
                mpd.segments.mapIndexed { i, url ->
                    async(Dispatchers.IO) { gate.withPermit { probe(http, url, if (i == 0) 64 else 1) } }
                }.awaitAll()
            }
            val sizes = probes.map { it.first }
            val needsIndex = !hasBox(probes.first().second, "sidx")
            val head = if (needsIndex) init + sidx(mpd, sizes) else init
            val starts = LongArray(sizes.size + 1).also { s ->
                s[0] = head.size.toLong()
                sizes.forEachIndexed { i, n -> s[i + 1] = s[i] + n }
            }
            val ext = if (first.codec.contains("flac", true)) "mp4" else "m4a"
            val size = starts.last()
            val seconds = if (mpd.timescale > 0) mpd.durations.sum().toDouble() / mpd.timescale else 0.0
            val rate = first.sampleRate.takeIf { it > 0 }
                ?: Regex("audioSamplingRate=\"(\\d+)\"").find(first.mpd)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val bits = if (first.lossless) first.bitDepth else 0
            val format = TidalAudioFormat(first.quality, first.audioCodec, rate, bits, TidalAudioFormat.averageKbps(size, seconds))
            return TidalMedia(size, ext, format) { offset, consume ->
                withContext(Dispatchers.IO) {
                    val parent = coroutineContext.job
                    // InputStream.read es síncrono. Renovar en este hilo de E/S sin volver a iniciar el consumidor.
                    val chain = SegmentChain(http, head, starts, offset, segments.get()) {
                        val again = runBlocking(parent) { refresh() } as? TStream.Dash
                            ?: throw IOException(tr("Tidal ya no entrega esta pista", "Tidal no longer serves this track"))
                        val next = Mpd.parse(again.mpd)
                        if (again.copy(mpd = first.mpd) != first || next.timescale != mpd.timescale ||
                            next.start != mpd.start || next.durations != mpd.durations ||
                            !whole(http, next.initUrl).contentEquals(init)) {
                            throw IOException(tr("Tidal cambió el formato de la pista", "Tidal changed the track's format"))
                        }
                        next.segments.also(segments::set)
                    }
                    chain.feed(consume)
                }
            }
        }

        /** Tamaño total (por Content-Range) y los primeros [bytes] bytes. */
        private fun probe(http: OkHttpClient, url: String, bytes: Int): Pair<Long, ByteArray> {
            val req = Request.Builder().url(url).header("Range", "bytes=0-${bytes - 1}").build()
            http.newCall(req).execute().use { r ->
                if (r.code == 403 || r.code == 410) throw Expired()
                if (!r.isSuccessful) throw IOException(tr("Tidal respondió ${r.code} al pedir el audio", "Tidal answered ${r.code} when asked for the audio"))
                val head = r.body?.byteStream()?.use { it.readUpTo(bytes) } ?: ByteArray(0)
                val total = r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    ?: r.body?.contentLength()?.takeIf { r.code == 200 && it > 0 }
                    ?: throw IOException(tr("Tidal no dijo el tamaño del audio", "Tidal didn't say the audio size"))
                return total to head
            }
        }

        private fun whole(http: OkHttpClient, url: String): ByteArray =
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException(tr("Tidal respondió ${r.code} al pedir el inicio del audio", "Tidal answered ${r.code} when asked for the start of the audio"))
                r.body?.bytes() ?: throw IOException(tr("Tidal respondió sin contenido", "Tidal sent an empty answer"))
            }

        /** Abre [url] desde [offset] (hasta [end] si se da) y se lo pasa a [consume]. */
        private fun get(http: OkHttpClient, url: String, offset: Long, end: Long?, consume: (InputStream) -> Unit) {
            val range = if (end != null) "bytes=$offset-${end - 1}" else "bytes=$offset-"
            val req = Request.Builder().url(url).apply { if (offset > 0 || end != null) header("Range", range) }.build()
            http.newCall(req).execute().use { r ->
                if (r.code == 403 || r.code == 410) throw Expired()
                if (!r.isSuccessful) throw IOException(tr("Tidal respondió ${r.code} al leer el audio", "Tidal answered ${r.code} while reading the audio"))
                val input = r.body?.byteStream() ?: throw IOException(tr("Tidal respondió sin contenido", "Tidal sent an empty answer"))
                if (offset > 0 && r.code != 206) input.skipFully(offset)
                consume(input)
            }
        }

        /** ¿Empieza el segmento con una caja [type] (después de un posible `styp`)? */
        internal fun hasBox(head: ByteArray, type: String): Boolean {
            var at = 0
            repeat(3) {
                if (at + 8 > head.size) return false
                val size = ByteBuffer.wrap(head, at, 4).int.toLong() and 0xffffffffL
                val name = String(head, at + 4, 4, Charsets.ISO_8859_1)
                if (name == type) return true
                if (size < 8) return false
                at += size.toInt()
            }
            return false
        }

        /** Un `sidx` (versión 0) con una referencia por segmento; el primer segmento empieza justo después. */
        internal fun sidx(mpd: Mpd, sizes: List<Long>): ByteArray {
            val n = sizes.size
            val b = ByteBuffer.allocate(32 + 12 * n)
            b.putInt(32 + 12 * n).put("sidx".toByteArray(Charsets.ISO_8859_1))
            b.putInt(0)                       // versión 0, sin flags
            b.putInt(1)                       // reference_ID: la pista de audio
            b.putInt(mpd.timescale.toInt())
            b.putInt(mpd.start.toInt())       // earliest_presentation_time
            b.putInt(0)                       // first_offset: los segmentos siguen sin hueco
            b.putShort(0).putShort(n.toShort())
            for (i in 0 until n) {
                b.putInt((sizes[i] and 0x7fffffffL).toInt())       // reference_type 0 (medios) + tamaño
                b.putInt(mpd.durations[i].toInt())
                b.putInt(0x90000000.toInt())                       // empieza con SAP de tipo 1
            }
            return b.array()
        }

        private fun InputStream.readUpTo(n: Int): ByteArray {
            val out = ByteArray(n)
            var got = 0
            while (got < n) { val r = read(out, got, n - got); if (r < 0) break; got += r }
            return out.copyOf(got)
        }

        private fun InputStream.skipFully(n: Long) {
            var left = n
            while (left > 0) {
                val s = skip(left)
                if (s > 0) left -= s else if (read() < 0) return else left--
            }
        }
    }

    /** La dirección firmada caducó: hay que pedir la pista otra vez. */
    private class Expired : IOException(tr("La dirección de Tidal caducó", "The Tidal address expired"))

    /** Lee el archivo virtual desde [offset]: la cabecera en memoria y después cada segmento a medida que se consume. */
    private class SegmentChain(
        private val http: OkHttpClient, private val head: ByteArray, private val starts: LongArray, offset: Long,
        private var segments: List<String>, private var renew: (() -> List<String>)?,
    ) : InputStream() {
        private var pos = offset
        private var current: InputStream? = null
        private var response: okhttp3.Response? = null
        private var segment = -1

        fun feed(consume: (InputStream) -> Unit) = try { consume(this) } finally { close() }

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= starts.last()) return -1
            if (pos < head.size) {
                val n = minOf(len.toLong(), head.size - pos).toInt()
                System.arraycopy(head, pos.toInt(), b, off, n)
                pos += n
                return n
            }
            val i = segmentAt(pos)
            if (i != segment || current == null) {
                try {
                    openSegment(i)
                } catch (e: Expired) {
                    val retry = renew ?: throw e
                    renew = null
                    segments = retry()
                    openSegment(i)
                }
            }
            val n = current!!.read(b, off, minOf(len.toLong(), starts[i + 1] - pos).toInt())
            if (n < 0) throw IOException(tr("Tidal cortó el segmento ${i + 1}", "Tidal cut segment ${i + 1}"))
            pos += n
            if (pos >= starts[i + 1]) closeSegment()
            return n
        }

        private fun segmentAt(p: Long): Int {
            var i = java.util.Arrays.binarySearch(starts, p)
            if (i < 0) i = -i - 2
            return i.coerceIn(0, starts.size - 2)
        }

        private fun openSegment(i: Int) {
            closeSegment()
            val within = pos - starts[i]
            val req = Request.Builder().url(segments[i]).apply { if (within > 0) header("Range", "bytes=$within-") }.build()
            val r = http.newCall(req).execute()
            if (r.code == 403 || r.code == 410) { r.close(); throw Expired() }
            if (!r.isSuccessful) { r.close(); throw IOException(tr("Tidal respondió ${r.code} al leer el segmento ${i + 1}", "Tidal answered ${r.code} while reading segment ${i + 1}")) }
            response = r
            val size = starts[i + 1] - starts[i]
            val length = r.body!!.contentLength()
            val expected = if (r.code == 206) size - within else size
            if ((length >= 0 && length != expected) ||
                (r.code == 206 && r.header("Content-Range") != "bytes $within-${size - 1}/$size")) {
                throw IOException(tr("Tidal cambió el segmento ${i + 1}", "Tidal changed segment ${i + 1}"))
            }
            val input = r.body!!.byteStream()
            if (within > 0 && r.code != 206) input.skipFully(within)
            current = input
            segment = i
        }

        private fun closeSegment() {
            runCatching { response?.close() }
            response = null
            current = null
            segment = -1
        }

        override fun close() = closeSegment()
    }
}

/** Lo que Nimbeat necesita de un MPD de Tidal: el inicio, los segmentos y sus duraciones. */
internal class Mpd(val initUrl: String, val segments: List<String>, val durations: List<Long>, val timescale: Long, val start: Long) {
    companion object {
        fun parse(xml: String): Mpd {
            val template = Regex("<SegmentTemplate\\b([^>]*)>").find(xml)?.groupValues?.get(1)
                ?: throw IOException(tr("Tidal entregó un MPD sin SegmentTemplate", "Tidal sent an MPD without SegmentTemplate"))
            fun attr(src: String, name: String) = Regex("\\b$name=\"([^\"]*)\"").find(src)?.groupValues?.get(1)?.let(::unescape)
            val timescale = attr(template, "timescale")?.toLongOrNull() ?: 1
            val init = attr(template, "initialization") ?: throw IOException(tr("MPD sin segmento de inicio", "MPD without an initialization segment"))
            val media = attr(template, "media") ?: throw IOException(tr("MPD sin segmentos", "MPD without segments"))
            val startNumber = attr(template, "startNumber")?.toIntOrNull() ?: 1
            val durations = ArrayList<Long>()
            var start = -1L
            Regex("<S\\b([^>]*)/?>").findAll(xml).forEach { m ->
                val a = m.groupValues[1]
                val d = attr(a, "d")?.toLongOrNull() ?: return@forEach
                if (start < 0) start = attr(a, "t")?.toLongOrNull() ?: 0
                repeat(1 + (attr(a, "r")?.toIntOrNull() ?: 0).coerceAtLeast(0)) { durations += d }
            }
            if (durations.isEmpty()) throw IOException(tr("MPD sin línea de tiempo", "MPD without a timeline"))
            val urls = durations.indices.map { media.replace("\$Number\$", (startNumber + it).toString()) }
            return Mpd(init, urls, durations, timescale, start.coerceAtLeast(0))
        }

        private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
    }
}

