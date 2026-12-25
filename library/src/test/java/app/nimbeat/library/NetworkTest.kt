package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.lyrics.LyricsRequest
import app.nimbeat.library.net.NetAddress
import app.nimbeat.library.net.Network
import app.nimbeat.library.scan.ScanState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URLDecoder
import java.util.Base64

/** Una carpeta WebDAV de punta a punta (D-135): probar, agregar, escanear leyendo etiquetas por partes y la letra .lrc. */
@RunWith(RobolectricTestRunner::class)
class NetworkTest {
    private lateinit var server: MockWebServer
    private val files = mapOf(
        "/dav/Música/Soda Stereo/Signos/01 - Prófugos.flac" to flac("TITLE=Prófugos", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=1"),
        "/dav/Música/Soda Stereo/Signos/03 - Persiana Americana.flac" to flac("TITLE=Persiana Americana", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=3"),
        "/dav/Música/Soda Stereo/Signos/01 - Prófugos.lrc" to "[00:01.00]Tengo un gato en la cabeza".toByteArray(),
    )
    /** Las descargas enteras entregan esto; las primeras [cuts] se cortan a mitad. */
    private var big: ByteArray? = null
    private var cuts = 0
    private val auth = "Basic " + Base64.getEncoder().encodeToString("ana:clave".toByteArray())

    private fun enc(p: String) = p.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun multistatus(dir: String): String {
        val children = (files.keys.map { it.removePrefix(dir) }.filter { it.isNotEmpty() && it != it.removePrefix("/").let { "" } }
            .map { it.trimStart('/') }.map { it.substringBefore('/') to it.contains('/') }.distinct())
        val self = "<d:response><d:href>${enc(dir)}/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>"
        val items = children.joinToString("") { (name, isDir) ->
            val full = "$dir/$name"
            if (isDir) "<d:response><d:href>${enc(full)}/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>"
            else "<d:response><d:href>http://${server.hostName}:${server.port}${enc(full)}</d:href><d:propstat><d:prop><d:resourcetype/>" +
                "<d:getcontentlength>${files.getValue(full).size}</d:getcontentlength><d:getlastmodified>Mon, 01 Dec 2026 10:00:00 GMT</d:getlastmodified></d:prop></d:propstat></d:response>"
        }
        return "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\">$self$items</d:multistatus>"
    }

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") != auth) return MockResponse().setResponseCode(401)
                val path = URLDecoder.decode(request.requestUrl!!.encodedPath, "UTF-8")
                if (request.method == "PROPFIND") {
                    val dir = path.trimEnd('/')
                    return if (files.keys.any { it.startsWith("$dir/") }) MockResponse().setResponseCode(207).setBody(multistatus(dir)) else MockResponse().setResponseCode(404)
                }
                val body = files[path] ?: return MockResponse().setResponseCode(404)
                val range = request.getHeader("Range")?.removePrefix("bytes=") ?: return MockResponse().setBody(Buffer().write(big ?: body))
                    .apply { if (cuts-- > 0) socketPolicy = SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY }
                val start = range.substringBefore('-').toInt()
                val end = minOf(range.substringAfter('-').toIntOrNull() ?: (body.size - 1), body.size - 1)
                return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $start-$end/${body.size}")
                    .setBody(Buffer().write(body.copyOfRange(start, end + 1)))
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    @Test fun webdavFolderScansReadsLyricsAndForgetsThePassword() = runBlocking(Dispatchers.IO) {
        val credentials = MemoryCredentials()
        val library = Library(ApplicationProvider.getApplicationContext(), "clave", credentials)
        val address = NetAddress.parse("http://${server.hostName}:${server.port}/dav/M%C3%BAsica")
        assertEquals(SourceKind.WEBDAV, address.kind)
        // Probar: subcarpetas de la dirección.
        val (browse, _) = library.network.browse(address, "ana", "clave")
        assertEquals(listOf("Soda Stereo"), browse.first.map { it.name })

        val id = library.addNetworkFolder(address, "ana", "clave", null)
        val done = withTimeout(20_000) { library.scans.first { it[id]?.phase == ScanState.Phase.DONE || it[id]?.phase == ScanState.Phase.ERROR }.getValue(id) }
        assertEquals(done.detail, ScanState.Phase.DONE, done.phase)
        val s = library.dao.source(id)!!
        assertEquals("Música · ${server.hostName}", s.name)
        assertEquals("ana", s.account)
        assertTrue(credentials.get("net.$id")!!.contains("clave"))
        val inst = library.dao.sourceInstances(id).sortedBy { it.number }
        assertEquals(listOf("Prófugos", "Persiana Americana"), inst.map { it.title })
        assertEquals("Soda Stereo/Signos/01 - Prófugos.flac", inst[0].path)
        assertEquals(Network.uriOf(id, inst[0].path), inst[0].uri)
        assertTrue(inst.all { it.format == "FLAC" && it.sampleRate == 44100 })

        // La letra .lrc al lado de la canción.
        library.lyrics.online = false
        val lyric = library.lyrics.load(LyricsRequest(trackId = inst[0].trackId, uri = inst[0].uri, title = "Prófugos", artist = "Soda Stereo",
            album = "Signos", durationMs = 200_000, sourceId = id, location = inst[0].location))
        assertTrue(lyric.toString(), (lyric as app.nimbeat.library.lyrics.LyricsState.Shown).raw.contains("Tengo un gato"))

        // Sus canciones que también están en otra fuente, sin contar las que fallaron.
        val other = library.dao.insertSource(app.nimbeat.library.db.SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "x"))
        library.dao.insertInstance(inst[0].copy(id = 0, sourceId = other, location = "copia"))
        assertEquals(1, library.dao.copiedElsewhere(id).first())
        library.dao.updateSource(library.dao.source(other)!!.copy(lastError = "sin permiso"))
        assertEquals(0, library.dao.copiedElsewhere(id).first())

        // Probar la conexión usa la clave guardada y no cambia nada.
        library.testConnection(id)
        library.network.saveSecret(id, "otra", null)
        try { library.testConnection(id); org.junit.Assert.fail() } catch (e: app.nimbeat.library.net.NetAuthException) { }
        assertEquals(null, library.dao.source(id)!!.lastError)

        library.remove(id).join()
        assertEquals(null, credentials.get("net.$id"))
    }

    /** D-289: una descarga cortada se repite desde cero, y si no llega entera no deja nada ni pisa la que había. */
    @Test fun aCutDownloadLeavesNothingBehind() = runBlocking(Dispatchers.IO) {
        val library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials())
        val id = library.addNetworkFolder(NetAddress.parse("http://${server.hostName}:${server.port}/dav/M%C3%BAsica"), "ana", "clave", null)
        withTimeout(20_000) { library.scans.first { it[id]?.phase == ScanState.Phase.DONE } }
        val inst = library.dao.sourceInstances(id).first { it.number == 1 }
        val dir = java.io.File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "cut").apply { deleteRecursively(); mkdirs() }
        val target = java.io.File(dir, "song.flac")
        val s = library.dao.source(id)!!
        big = ByteArray(700_000) { (it * 31).toByte() }
        cuts = 1
        library.network.downloadTo(s, inst, target)
        assertTrue("al reintentar, el archivo sale entero y una sola vez (${target.length()} bytes)", big!!.contentEquals(target.readBytes()))
        target.writeText("la copia buena")
        cuts = 100
        try { library.network.downloadTo(s, inst, target); org.junit.Assert.fail() } catch (e: java.io.IOException) { }
        assertEquals(listOf("song.flac"), dir.list()!!.toList())
        assertEquals("la copia buena", target.readText())
    }
}
