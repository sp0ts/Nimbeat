package app.nimbeat.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.dropbox.DropboxAuth
import app.nimbeat.library.dropbox.DropboxAuthException
import app.nimbeat.library.dropbox.DropboxClient
import app.nimbeat.library.dropbox.DropboxSource
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Cliente, login y fuente de Dropbox contra un servidor simulado (MockWebServer). */
@RunWith(RobolectricTestRunner::class)
class DropboxTest {
    private lateinit var server: MockWebServer
    private val calls = CopyOnWriteArrayList<String>()
    private val tokenCount = AtomicInteger()
    private var tokenResponse: () -> MockResponse = { json("""{"access_token":"tok${tokenCount.get()}","expires_in":14400}""") }
    private val queued = HashMap<String, ArrayDeque<MockResponse>>()

    /** Dropbox simulado: id → (ruta, rev, bytes). */
    private data class Remote(val path: String, val rev: String, val data: ByteArray)
    private val remote = LinkedHashMap<String, Remote>()
    private val pendingChanges = ArrayList<JSONObject>()
    private val downloads = CopyOnWriteArrayList<String>()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                calls += path
                synchronized(queued) { queued[path]?.removeFirstOrNull() }?.let { return it }
                return when (path) {
                    "/oauth2/token" -> { tokenCount.incrementAndGet(); tokenResponse() }
                    "/2/files/list_folder" -> listFolder(JSONObject(request.body.readUtf8()))
                    "/2/files/list_folder/continue" -> listContinue(JSONObject(request.body.readUtf8()).getString("cursor"))
                    "/2/files/download" -> download(request)
                    "/2/users/get_current_account" ->
                        json("""{"account_id":"dbid:1","email":"a@b.c","name":{"display_name":"Prueba"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private fun queue(path: String, vararg r: MockResponse) = synchronized(queued) { queued.getOrPut(path) { ArrayDeque() }.addAll(r) }

    private fun fileJson(id: String, r: Remote) = JSONObject().put(".tag", "file").put("id", id).put("name", r.path.substringAfterLast('/'))
        .put("path_lower", r.path.lowercase()).put("path_display", r.path).put("rev", r.rev).put("size", r.data.size)

    // Dos páginas en el listado completo, para probar has_more; después, solo los cambios pendientes.
    private fun listFolder(body: JSONObject): MockResponse {
        val root = body.getString("path").lowercase()
        val all = remote.filter { it.value.path.lowercase().startsWith("$root/") }.map { (id, r) -> fileJson(id, r) }
        val half = all.size / 2
        return json(JSONObject().put("entries", JSONArray(all.take(half))).put("cursor", "page2").put("has_more", true).toString())
            .also { secondPage = all.drop(half) }
    }
    private var secondPage: List<JSONObject> = emptyList()
    private var cursorN = 0

    private fun listContinue(cursor: String): MockResponse = when (cursor) {
        "page2" -> json(JSONObject().put("entries", JSONArray(secondPage)).put("cursor", "c${++cursorN}").put("has_more", false).toString())
        "c$cursorN" -> {
            val changes = ArrayList(pendingChanges).also { pendingChanges.clear() }
            json(JSONObject().put("entries", JSONArray(changes)).put("cursor", "c${++cursorN}").put("has_more", false).toString())
        }
        else -> json("""{"error_summary":"reset/.."}""", 409)
    }

    @Volatile private var slowDownloads = 0L

    private fun download(request: RecordedRequest): MockResponse {
        if (slowDownloads > 0) Thread.sleep(slowDownloads)
        val id = JSONObject(request.getHeader("Dropbox-API-Arg")!!).getString("path")
        val r = remote[id] ?: return json("""{"error_summary":"path/not_found/"}""", 409)
        downloads += id
        val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(r.data))
        val (a, b) = range.removePrefix("bytes=").split('-').map { it.toInt() }
        return MockResponse().setResponseCode(206).setBody(Buffer().write(r.data.copyOfRange(a, minOf(b + 1, r.data.size))))
    }

    private val http = OkHttpClient()
    private fun auth() = DropboxAuth("clave", http, tokenUrl = server.url("/oauth2/token").toString())
    private fun client(refresh: () -> String = { "refresh-1" }) = DropboxClient(auth(), refresh, http,
        apiHost = server.url("/").toString().trimEnd('/'), contentHost = server.url("/").toString().trimEnd('/'))

    // ------------------------------------------------------------------ login y cliente

    @Test fun authorizeUrlUsesPkceAndCanForceAccountChoice() {
        val a = auth()
        val url = a.authorizeUrl("v".repeat(64), "estado", chooseAccount = true).toHttpUrl()
        assertEquals("clave", url.queryParameter("client_id"))
        assertEquals("db-clave://oauth2", url.queryParameter("redirect_uri"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals(DropboxAuth.challenge("v".repeat(64)), url.queryParameter("code_challenge"))
        assertEquals("offline", url.queryParameter("token_access_type"))
        assertEquals("true", url.queryParameter("force_reauthentication"))
        assertEquals(null, a.authorizeUrl("v".repeat(64), "estado", chooseAccount = false).toHttpUrl().queryParameter("force_reauthentication"))
        // RFC 7636: el desafío es SHA-256 en base64url sin relleno (43 caracteres)
        assertEquals(43, DropboxAuth.challenge("abc").length)
        assertFalse(DropboxAuth.challenge("abc").contains('='))
    }

    @Test fun refreshesOnceReusesTokenAndRetriesAfter429And401() = runBlocking {
        val c = client()
        c.currentAccount(); c.currentAccount()
        assertEquals(1, tokenCount.get())
        // 429 con Retry-After: espera y repite
        queue("/2/users/get_current_account", MockResponse().setResponseCode(429).setHeader("Retry-After", "0"))
        assertEquals("Prueba", c.currentAccount().displayName)
        // 401: renueva el token una vez y repite
        queue("/2/users/get_current_account", json("{}", 401))
        assertEquals("dbid:1", c.currentAccount().accountId)
        assertEquals(2, tokenCount.get())
        // permiso revocado: el refresh devuelve 400 y se pide reconectar
        tokenResponse = { json("""{"error":"invalid_grant"}""", 400) }
        queue("/2/users/get_current_account", json("{}", 401))
        try { c.currentAccount(); fail() } catch (_: DropboxAuthException) {}
    }

    /** Tras un 429, ninguna otra llamada le vuelve a pedir nada a Dropbox hasta que pase lo que pidió esperar (D-342). */
    @Test fun aWaitAskedByDropboxIsForEveryone() = runBlocking {
        val c = client()
        c.currentAccount()
        calls.clear()
        assertEquals(null, c.waiting())
        queue("/2/users/get_current_account", MockResponse().setResponseCode(429).setHeader("Retry-After", "2"))
        val first = launch(kotlinx.coroutines.Dispatchers.IO) { c.currentAccount() }
        while (calls.isEmpty()) kotlinx.coroutines.delay(5)
        kotlinx.coroutines.delay(300)   // la respuesta llegó
        val second = launch(kotlinx.coroutines.Dispatchers.IO) { c.currentAccount() }
        kotlinx.coroutines.delay(1000)
        assertEquals(1, calls.size)
        // Quien no puede esperar tanto sabe por qué y cuánto falta.
        c.waiting()!!.let { assertEquals(429, it.status); assertTrue("${it.retryAfterMs}", it.retryAfterMs!! in 1..2000) }
        first.join(); second.join()
        assertEquals(3, calls.size)
        assertEquals(null, c.waiting())
    }

    /** Lo que no se pudo abrir dice por qué, con el código y la espera que pidió. */
    @Test fun aFailureTellsItsCode() = runBlocking {
        val c = client()
        try { c.fetchFrom("id:nada", 0) {}; fail() } catch (e: app.nimbeat.library.dropbox.DropboxApiException) {
            assertEquals(409, e.status)
            assertEquals(null, e.retryAfterMs)
        }
    }

    @Test fun retriesWhenTheConnectionDrops() = runBlocking {
        val c = client()
        fun cut(body: String) = json(body).setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        queue("/2/users/get_current_account", cut("""{"account_id":"${"x".repeat(4000)}"}"""))
        assertEquals("dbid:1", c.currentAccount().accountId)
        // una lectura de etiquetas cortada a la mitad se repite entera
        remote["id:1"] = Remote("/M/A/B/01.flac", "a1", ByteArray(5000) { it.toByte() })
        queue("/2/files/download", cut("y".repeat(4000)).setResponseCode(206))
        assertTrue(ByteArray(3000) { (it + 10).toByte() }.contentEquals(c.download("id:1", 10, 3000)))
    }

    @Test fun apiArgEscapesNonAscii() {
        val arg = JSONObject().put("path", "/Música/Ñandú")
        val header = DropboxClient.apiArg(arg)
        assertTrue(header.all { it.code < 0x7F })
        assertEquals("/Música/Ñandú", JSONObject(header).getString("path"))
    }

    // ------------------------------------------------------------------ fuente y escaneo

    @Test fun scanListsIncrementallyAndReadsOnlyChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.dao()
        val scanner = Scanner(db, ArtStore(context))
        val store = File(context.filesDir, "dropbox/test.list").also { it.delete() }
        try {
            remote["id:1"] = Remote("/Musica/Libreria/Cerati/Bocanada/01 Tabú.flac", "a1",
                flac("TITLE=Tabú", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=1"))
            remote["id:2"] = Remote("/Musica/Libreria/Cerati/Bocanada/02 Engaña.flac", "a1",
                flac("TITLE=Engaña", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=2"))
            remote["id:3"] = Remote("/Musica/Libreria/Spinetta/Artaud/01 Todas las hojas.flac", "a1",
                flac("TITLE=Todas las hojas son del viento", "ARTIST=Pescado Rabioso", "ALBUM=Artaud", "TRACKNUMBER=1"))
            remote["id:4"] = Remote("/Musica/Libreria/Spinetta/Artaud/notas.txt", "a1", ByteArray(10))
            remote["id:5"] = Remote("/Otra/fuera.flac", "a1", flac("TITLE=Fuera"))
            val id = dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/Musica/Libreria", account = "dbid:1"))
            val src = DropboxSource(id, "/Musica/Libreria/", client(), store)

            var last: ScanState? = null
            scanner.scan(id, src) { last = it }
            assertEquals(ScanState.Phase.DONE, last!!.phase)
            assertEquals(3, last!!.total)
            assertEquals(listOf("Bocanada", "Artaud"), dao.albums().first().map { it.title })   // por artista
            val inst = dao.instance(id, "id:1")!!
            assertEquals("Cerati/Bocanada/01 Tabú.flac", inst.path)
            assertEquals(DropboxSource.uriOf(id, "id:1"), inst.uri)
            assertTrue(inst.uri.startsWith("nimbeat-dropbox://$id/"))
            assertTrue(store.exists())

            // Cambios: se borra la carpeta de Spinetta, cambia una canción y llega otra nueva.
            remote.remove("id:3")
            remote["id:2"] = remote["id:2"]!!.copy(rev = "a2", data = flac("TITLE=Engaña (remaster)", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=2"))
            remote["id:6"] = Remote("/Musica/Libreria/Cerati/Bocanada/03 Puente.flac", "a1",
                flac("TITLE=Puente", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=3"))
            pendingChanges += JSONObject().put(".tag", "deleted").put("path_lower", "/musica/libreria/spinetta").put("path_display", "/Musica/Libreria/Spinetta")
            pendingChanges += fileJson("id:2", remote["id:2"]!!)
            pendingChanges += fileJson("id:6", remote["id:6"]!!)
            downloads.clear()
            val listCalls = calls.count { it == "/2/files/list_folder" }

            scanner.scan(id, DropboxSource(id, "/Musica/Libreria", client(), store)) { last = it }
            assertEquals(listCalls, calls.count { it == "/2/files/list_folder" })   // con el cursor: sin listado completo
            assertEquals(2, last!!.total)
            assertEquals(setOf("id:2", "id:6"), downloads.toSet())
            assertEquals(listOf("Bocanada"), dao.albums().first().map { it.title })
            assertEquals(listOf("Tabú", "Engaña (remaster)", "Puente"), dao.albumTracks(dao.albums().first()[0].id).first().map { it.title })

            // Un cursor vencido vuelve a listar todo, sin releer lo que no cambió.
            cursorN += 10
            downloads.clear()
            scanner.scan(id, DropboxSource(id, "/Musica/Libreria", client(), store)) { last = it }
            assertEquals(ScanState.Phase.DONE, last!!.phase)
            assertEquals(0, last!!.total)
            assertTrue(downloads.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun networkErrorStopsTheScanInsteadOfStoringPathTags() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val store = File(context.filesDir, "dropbox/test2.list").also { it.delete() }
        try {
            remote["id:1"] = Remote("/M/A/B/01.flac", "a1", flac("TITLE=Uno", "ARTIST=A", "ALBUM=B"))
            remote["id:2"] = Remote("/M/A/B/02.flac", "a1", flac("TITLE=Dos", "ARTIST=A", "ALBUM=B"))
            val id = db.dao().insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "x"))
            // el servidor falla siempre con 400 en las descargas: no es un archivo ilegible, es un problema de la fuente
            repeat(20) { queue("/2/files/download", json("""{"error_summary":"bad"}""", 400)) }
            try {
                Scanner(db, ArtStore(context)).scan(id, DropboxSource(id, "/M", client(), store)) {}
                fail()
            } catch (_: Scanner.SourceFailure) {}
            assertEquals(0, db.dao().folderInstances(id, "A/B").size)
        } finally {
            db.close()
        }
    }

    /**
     * Rendimiento con una red lenta (200 ms por pedido): 20 álbumes de 4 FLAC con portada incrustada de 300 KB.
     * Cada canción debe costar un solo pedido (más la portada de la primera de cada carpeta) y las carpetas se
     * leen a la vez: antes eran 2 pedidos por canción y una carpeta detrás de otra (~12 s aquí).
     */
    @Test fun slowNetworkScanUsesOneReadPerSongAndOverlapsFolders() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val store = File(context.filesDir, "dropbox/test3.list").also { it.delete() }
        try {
            var n = 0
            for (a in 1..20) for (t in 1..4) remote["id:${++n}"] = Remote("/M/Artista $a/Album $a/0$t.flac", "r",
                flacWithPicture(300_000, "TITLE=T$t", "ARTIST=Artista $a", "ALBUM=Album $a", "TRACKNUMBER=$t"))
            val id = db.dao().insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Dropbox", root = "/M", account = "x"))
            slowDownloads = 200
            val t0 = System.currentTimeMillis()
            var last: ScanState? = null
            val src = DropboxSource(id, "/M", client(), store)
            Scanner(db, ArtStore(context)).scan(id, src) { last = it }
            val ms = System.currentTimeMillis() - t0
            println("Escaneo lento: $ms ms, ${downloads.size} lecturas, ${last!!.detail}")
            assertEquals(ScanState.Phase.DONE, last!!.phase)
            assertEquals(20, db.dao().albums().first().size)
            assertEquals(80 + 20, downloads.size)   // una por canción + la portada de la primera de cada álbum
            assertTrue("tardó $ms ms", ms < 6000)
            assertTrue(last!!.detail.contains("lecturas a Dropbox"))
        } finally {
            slowDownloads = 0
            db.close()
        }
    }
}
