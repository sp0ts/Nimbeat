package app.nimbeat.library.net

import app.nimbeat.library.tr

import app.nimbeat.library.scan.LibrarySource
import okhttp3.Credentials as BasicAuth
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WebDAV (Nextcloud, ownCloud, NAS, Apache, rclone…): PROPFIND carpeta por carpeta (Depth 1, porque muchos servidores
 * no permiten "infinity") y GET con Range para leer trozos.
 */
class WebDavFs(http: OkHttpClient, private val address: NetAddress, user: String, password: String) : RemoteFs {
    private val auth = if (user.isEmpty()) null else BasicAuth.basic(user, password, Charsets.UTF_8)
    private val http = http
    private val root: HttpUrl = ("${address.scheme}://${address.host}" +
        (if (address.port != NetAddress.defaultPort(address.scheme)) ":${address.port}" else "") + "/").toHttpUrl()
        .newBuilder().apply { address.path.split('/').filter { it.isNotEmpty() }.forEach { addPathSegment(it) } }.addPathSegment("").build()

    private fun urlOf(rel: String): HttpUrl = root.newBuilder().apply {
        removePathSegment(root.pathSize - 1)   // el "" final
        rel.split('/').filter { it.isNotEmpty() }.forEach { addPathSegment(it) }
    }.build()

    private fun request(url: HttpUrl) = Request.Builder().url(url).apply { auth?.let { header("Authorization", it) } }

    private data class Entry(val rel: String, val dir: Boolean, val size: Long, val modified: Long)

    /** Lo que hay directamente en [rel]. */
    private fun list(rel: String): List<Entry> {
        val url = urlOf(rel).let { if (rel.isEmpty()) root else it.newBuilder().addPathSegment("").build() }
        val body = PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType())
        val text = http.newCall(request(url).method("PROPFIND", body).header("Depth", "1").build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw NetAuthException(tr("Usuario o clave no válidos (HTTP ${r.code})", "Invalid user or password (HTTP ${r.code})"))
            if (r.code == 404) throw IOException(tr("La carpeta /$rel no existe en el servidor", "The folder /$rel doesn't exist on the server"))
            if (r.code != 207 && !r.isSuccessful) throw IOException(tr("El servidor respondió HTTP ${r.code}", "The server answered HTTP ${r.code}"))
            r.body?.string().orEmpty()
        }
        val doc = runCatching {
            DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(text.byteInputStream())
        }.getOrElse { throw IOException(tr("Respuesta que no es WebDAV (¿es la dirección correcta?)", "Not a WebDAV answer (is the address right?)")) }
        val base = URLDecoder.decode(root.encodedPath, "UTF-8").trimEnd('/')
        val responses = doc.getElementsByTagNameNS(DAV, "response")
        val out = ArrayList<Entry>()
        for (i in 0 until responses.length) {
            val e = responses.item(i) as Element
            val href = e.text("href") ?: continue
            val path = URLDecoder.decode(href.substringAfter("://").let { if (href.contains("://")) "/" + it.substringAfter('/') else href }.replace("+", "%2B"), "UTF-8")
            if (!path.startsWith(base)) continue
            val r = path.removePrefix(base).trim('/')
            if (r == rel.trim('/')) continue   // la carpeta misma
            val dir = e.getElementsByTagNameNS(DAV, "collection").length > 0
            val size = e.text("getcontentlength")?.trim()?.toLongOrNull() ?: 0L
            val modified = e.text("getlastmodified")?.let { runCatching { HTTP_DATE.get()!!.parse(it.trim())?.time }.getOrNull() } ?: 0L
            out += Entry(r, dir, size, modified)
        }
        return out
    }

    private fun Element.text(local: String): String? = getElementsByTagNameNS(DAV, local).item(0)?.textContent

    override fun walk(onFile: (NetFile) -> Unit) {
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty()) {
            for (e in list(pending.removeFirst())) {
                val name = e.rel.substringAfterLast('/')
                if (hiddenName(name)) continue
                if (e.dir) pending += e.rel else onFile(NetFile(e.rel, e.size, e.modified))
            }
        }
    }

    override fun folders(path: String): Pair<List<NetFolder>, Int> {
        val all = list(path.trim('/'))
        val dirs = all.filter { it.dir && !hiddenName(it.rel.substringAfterLast('/')) }.map { NetFolder(it.rel.substringAfterLast('/'), it.rel) }.sortedBy { it.name.lowercase() }
        return dirs to all.count { !it.dir && it.rel.substringAfterLast('.', "").lowercase() in LibrarySource.AUDIO }
    }

    override fun read(path: String, offset: Long, length: Int): ByteArray =
        http.newCall(request(urlOf(path)).header("Range", "bytes=$offset-${offset + length - 1}").build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw NetAuthException(tr("Sin permiso para leer $path (HTTP ${r.code})", "No permission to read $path (HTTP ${r.code})"))
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} al leer $path")
            val input = r.body?.byteStream() ?: throw IOException(tr("sin contenido", "empty answer"))
            if (r.code == 200 && offset > 0) input.skipFully(offset)
            input.readUpTo(length)
        }

    override fun stream(path: String, offset: Long, consume: (InputStream) -> Unit) {
        http.newCall(request(urlOf(path)).apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()).execute().use { r ->
            if (r.code == 416) return
            if (r.code == 401 || r.code == 403) throw NetAuthException(tr("Sin permiso para leer $path (HTTP ${r.code})", "No permission to read $path (HTTP ${r.code})"))
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} al leer $path")
            val input = r.body?.byteStream() ?: throw IOException(tr("sin contenido", "empty answer"))
            if (r.code == 200 && offset > 0) input.skipFully(offset)
            consume(input)
        }
    }

    override fun close() = Unit

    companion object {
        private const val DAV = "DAV:"
        private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        private val HTTP_DATE = ThreadLocal.withInitial { SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US) }
    }
}

internal fun InputStream.skipFully(n: Long) {
    var left = n
    while (left > 0) {
        val s = skip(left)
        if (s > 0) { left -= s; continue }
        if (read() < 0) return
        left--
    }
}
