package app.nimbeat.remote

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Servidor de audio en la red local (fase 4b, D-124): entrega a un Chromecast o a un equipo DLNA la canción que
 * Nimbeat le ordenó reproducir, intacta o convertida. Solo sirve lo publicado con [publish], bajo una ruta con un
 * código al azar: nadie en la red puede pedir otro archivo del teléfono.
 *
 * HTTP/1.1 mínimo: GET y HEAD, rangos de bytes (para adelantar) y las cabeceras DLNA que piden algunos equipos.
 */
class MediaServer(private val bind: InetAddress? = null) {
    /** Lo que se entrega: un largo conocido y una forma de leerlo desde cualquier byte. */
    interface Body {
        val length: Long
        fun open(from: Long): InputStream
    }

    class Entry(val body: Body, val mime: String, val dlnaProfile: String? = null)

    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null
    private val entries = LinkedHashMap<String, Entry>()
    private val random = SecureRandom()
    /** Pedidos atendidos (para el diagnóstico y las pruebas). */
    @Volatile var requests = 0; private set

    val port: Int get() = server?.localPort ?: 0
    val running: Boolean get() = server?.isClosed == false

    @Synchronized
    fun start(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val s = ServerSocket(0, 16, bind)
        server = s
        val p = Executors.newCachedThreadPool { r -> Thread(r, "nimbeat-http").apply { isDaemon = true } }
        pool = p
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: IOException) { break }
                p.execute { serve(c) }
            }
        }, "nimbeat-http-accept").apply { isDaemon = true }.start()
        return s.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        pool?.shutdownNow()
        pool = null
        synchronized(entries) { entries.clear() }
    }

    /** Publica [entry] y devuelve su ruta ("/m/<código>/<nombre>"). Se guardan las últimas [KEEP]. */
    fun publish(entry: Entry, name: String): String {
        val code = ByteArray(12).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifEmpty { "audio" }
        val path = "/m/$code/$safe"
        synchronized(entries) {
            entries[path] = entry
            while (entries.size > KEEP) entries.remove(entries.keys.first())
        }
        return path
    }

    fun unpublishAll() = synchronized(entries) { entries.clear() }

    private fun serve(c: Socket) {
        c.use { sock ->
            try {
                sock.soTimeout = 30_000
                val input = BufferedInputStream(sock.getInputStream())
                val request = readHead(input) ?: return
                val lines = request.split("\r\n")
                val parts = lines.first().split(' ')
                if (parts.size < 2) return respond(sock.getOutputStream(), 400, "Bad Request")
                val method = parts[0]
                val path = parts[1].substringBefore('?')
                val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
                requests++
                val entry = synchronized(entries) { entries[path] }
                val out = sock.getOutputStream()
                if (method != "GET" && method != "HEAD") return respond(out, 405, "Method Not Allowed")
                if (entry == null) return respond(out, 404, "Not Found")
                send(out, method == "HEAD", entry, headers)
            } catch (_: SocketException) {
                // El equipo cortó la conexión (cambió de canción o adelantó): es normal.
            } catch (_: IOException) {
            }
        }
    }

    private fun send(out: OutputStream, head: Boolean, e: Entry, headers: Map<String, String>) {
        val total = e.body.length
        val range = parseRange(headers["range"], total)
        if (range == INVALID) {
            out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray())
            out.flush()
            return
        }
        val (from, to) = range ?: (0L to total - 1)
        val length = (to - from + 1).coerceAtLeast(0)
        val sb = StringBuilder()
        sb.append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: ${e.mime}\r\n")
        sb.append("Content-Length: $length\r\n")
        if (range != null) sb.append("Content-Range: bytes $from-$to/$total\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")   // el receptor de Cast es una página web
        sb.append("Server: Nimbeat UPnP/1.0 DLNADOC/1.50\r\n")
        if (headers.containsKey("getcontentfeatures.dlna.org") || headers.containsKey("transfermode.dlna.org")) {
            sb.append("transferMode.dlna.org: Streaming\r\n")
            sb.append("contentFeatures.dlna.org: ${contentFeatures(e.dlnaProfile)}\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        if (head || length == 0L) { out.flush(); return }
        e.body.open(from).use { input ->
            val buf = ByteArray(64 * 1024)
            var left = length
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        out.flush()
    }

    private fun respond(out: OutputStream, code: Int, text: String) {
        out.write("HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
    }

    companion object {
        const val KEEP = 24
        private val INVALID = -1L to -1L

        /** "DLNA.ORG_OP=01": se puede pedir desde cualquier byte (adelantar). */
        fun contentFeatures(profile: String?): String =
            (profile?.let { "DLNA.ORG_PN=$it;" } ?: "") + "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

        /** El rango pedido (desde, hasta inclusive); null si no pidió rango; [INVALID] si no se puede servir. */
        internal fun parseRange(header: String?, total: Long): Pair<Long, Long>? {
            val h = header?.trim()?.lowercase() ?: return null
            if (!h.startsWith("bytes=")) return null
            val spec = h.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val a = spec.substring(0, dash).trim()
            val b = spec.substring(dash + 1).trim()
            return when {
                a.isEmpty() && b.isNotEmpty() -> {   // los últimos N bytes
                    val n = b.toLongOrNull() ?: return null
                    if (n <= 0 || total == 0L) INVALID else (total - n).coerceAtLeast(0) to total - 1
                }
                else -> {
                    val from = a.toLongOrNull() ?: return null
                    if (from >= total) return INVALID
                    val to = b.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
                    if (to < from) INVALID else from to to
                }
            }
        }

        private fun readHead(input: InputStream): String? {
            val sb = StringBuilder()
            var last4 = 0
            while (sb.length < 16 * 1024) {
                val b = input.read()
                if (b < 0) return null
                sb.append(b.toChar())
                last4 = (last4 shl 8) or b
                if (last4 == 0x0D0A0D0A) return sb.substring(0, sb.length - 4)
            }
            return null
        }
    }
}

/** Un archivo con acceso aleatorio (un descriptor del teléfono o el archivo virtual de la nube). */
class ChannelBody(override val length: Long, private val openChannel: () -> java.nio.channels.FileChannel) : MediaServer.Body {
    override fun open(from: Long): InputStream {
        val ch = openChannel()
        ch.position(from)
        return java.nio.channels.Channels.newInputStream(ch)
    }
}

class BytesBody(private val bytes: ByteArray) : MediaServer.Body {
    override val length: Long get() = bytes.size.toLong()
    override fun open(from: Long): InputStream = bytes.inputStream(from.toInt(), bytes.size - from.toInt())
}
