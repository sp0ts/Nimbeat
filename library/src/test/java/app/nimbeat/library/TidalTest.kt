package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.OWN_KIND
import app.nimbeat.library.db.OWN_SOURCES
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.TidalChangeEntity
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import app.nimbeat.library.tidal.DeviceLogin
import app.nimbeat.library.tidal.PkceLogin
import app.nimbeat.library.tidal.TAlbum
import app.nimbeat.library.tidal.TStream
import app.nimbeat.library.tidal.TTrack
import app.nimbeat.library.tidal.TidalApi
import app.nimbeat.library.tidal.TidalException
import app.nimbeat.library.tidal.TidalKeys
import app.nimbeat.library.tidal.TidalLoad
import app.nimbeat.library.tidal.TidalMedia
import app.nimbeat.library.tidal.TidalQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Tidal (D-132) contra un servidor simulado: login con código, sincronización, me gusta en las dos direcciones y DASH. */
@RunWith(RobolectricTestRunner::class)
class TidalTest {
    private lateinit var server: MockWebServer
    private val requests = ConcurrentLinkedQueue<RecordedRequest>()
    @Volatile private var userId = 7L
    @Volatile private var favTracks = listOf(1L)
    @Volatile private var playlistUpdated = "2026-01-01"
    @Volatile private var playlistTracks = listOf(2L, 1L)
    @Volatile private var incompletePlaylist = false
    @Volatile private var albumStatus = 200
    @Volatile private var albumItemsStatus = 404
    @Volatile private var collectionStatuses = emptyMap<String, Int>()
    @Volatile private var combinedPlaylists: List<JSONObject>? = null
    @Volatile private var includeSecondAlbum = false
    @Volatile private var signosArtists = emptyList<String>()
    /** Lo que contesta la API oficial, y si se espera antes de dar los álbumes con me gusta. */
    @Volatile private var openStatus = 200
    @Volatile private var albumsGate: java.util.concurrent.CountDownLatch? = null
    @Volatile private var albumsCut = false
    @Volatile private var unavailableFavoriteTracks = emptySet<Long>()
    @Volatile private var unreadFavoriteTitles = emptyList<String>()
    /** Lo que anuncian las fichas y los totales de más: canciones que Tidal cuenta y ya no entrega. */
    @Volatile private var missingFavorites = 0
    @Volatile private var missingInAlbum = 0

    private fun track(id: Long, title: String, album: Long, albumTitle: String, n: Int, isrc: String, quality: String = "HI_RES_LOSSLESS") =
        JSONObject().put("id", id).put("title", title).put("trackNumber", n).put("volumeNumber", 1).put("duration", 200)
            .put("isrc", isrc).put("audioQuality", quality).put("streamReady", true).put("allowStreaming", true)
            .put("artists", JSONArray().put(JSONObject().put("name", "Soda Stereo")))
            .put("album", JSONObject().put("id", album).put("title", albumTitle).put("cover", JSONObject.NULL))
            .put("mediaMetadata", JSONObject().put("tags", JSONArray().put("LOSSLESS").apply { if (quality.startsWith("HI")) put("HIRES_LOSSLESS") }))

    private val tracks = mapOf(
        1L to track(1, "Persiana Americana", 10, "Signos", 3, "ARF018600003"),
        2L to track(2, "Prófugos", 10, "Signos", 1, "ARF018600001", quality = "LOSSLESS"),
        31L to track(31, "En la Ciudad de la Furia", 100, "Doble Vida", 1, "ARF018800001"),
        32L to track(32, "Corazón Delator", 100, "Doble Vida", 2, "ARF018800002"),
        41L to track(41, "Zoom", 300, "Sueño Stereo", 1, "ARF019500001"),
        51L to track(51, "Ella usó mi cabeza", 200, "Sueño Stereo", 2, "ARF019500002"),
    )

    private fun page(items: List<JSONObject>, missing: Int = 0) =
        JSONObject().put("items", JSONArray(items)).put("limit", 100).put("totalNumberOfItems", items.size + missing).toString()
    private fun ok(body: String) = MockResponse().setBody(body).setHeader("Content-Type", "application/json")

    private fun playlist(id: String) = JSONObject().put("uuid", id).put("title", "Viaje $id")
        .put("lastUpdated", playlistUpdated).put("numberOfTracks", playlistTracks.size)

    private fun favoriteAlbum(id: Long, title: String, count: Int) = JSONObject().put("item", JSONObject()
        .put("id", id).put("title", title).put("numberOfTracks", count)
        .put("artists", JSONArray().put(JSONObject().put("name", "Soda Stereo"))))

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.requestUrl!!.encodedPath
                collectionStatuses[path]?.let { return MockResponse().setResponseCode(it) }
                return when {
                    path.endsWith("/auth/device_authorization") -> ok(JSONObject().put("deviceCode", "dc").put("userCode", "ABCDE")
                        .put("verificationUriComplete", "link.tidal.com/ABCDE").put("expiresIn", 60).put("interval", 1).toString())
                    path.endsWith("/auth/token") -> ok(JSONObject().put("access_token", "tok").put("refresh_token", "ref")
                        .put("token_type", "Bearer").put("expires_in", 3600).toString())
                    path.endsWith("/v1/sessions") -> ok(JSONObject().put("userId", userId).put("countryCode", "CL").put("sessionId", "s").toString())
                    path.endsWith("/favorites/tracks") && request.method == "GET" -> {
                        val favorites = favTracks.map { id ->
                            val track = JSONObject(tracks.getValue(id).toString())
                            if (id in unavailableFavoriteTracks) track.put("allowStreaming", false)
                            JSONObject().put("item", track)
                        }
                        val unread = unreadFavoriteTitles.map { JSONObject().put("item", JSONObject().put("title", it)) }
                        ok(page(favorites + unread, missingFavorites))
                    }
                    path.endsWith("/favorites/tracks") && request.method == "POST" -> ok("{}")
                    path.contains("/favorites/tracks/") && request.method == "DELETE" -> ok("")
                    path.endsWith("/favorites/albums") && albumsCut -> MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AFTER_REQUEST)
                    path.endsWith("/favorites/albums") -> ok(page(buildList {
                        albumsGate?.await(10, TimeUnit.SECONDS)
                        add(favoriteAlbum(100, "Doble Vida", 2 + missingInAlbum))
                        if (includeSecondAlbum) add(favoriteAlbum(300, "Sueño Stereo", 1))
                    }))
                    path == "/v2/albums" -> if (openStatus == 200) ok(openAlbums(request.requestUrl!!.queryParameterValues("filter[id]").map { it!! }))
                        else ok("""{"errors":[{"code":"X","detail":"motivo"}]}""").setResponseCode(openStatus)
                    path.endsWith("/v1/albums/10") && signosArtists.isNotEmpty() -> ok(JSONObject().put("id", 10).put("title", "Signos")
                        .put("artists", JSONArray(signosArtists.map { JSONObject().put("name", it) })).toString())
                    path.endsWith("/favorites/artists") -> ok(page(listOf(JSONObject().put("item", JSONObject().put("id", 15).put("name", "Soda Stereo")))))
                    path.endsWith("/favorites/playlists") -> ok(page(emptyList()))
                    path.endsWith("/users/7/playlists") -> ok(page(listOf(playlist("p1").put("title", "Viaje"))))
                    path.endsWith("/users/8/playlists") -> ok(page(emptyList()))
                    path.endsWith("/users/7/playlistsAndFavoritePlaylists") -> {
                        val playlists = combinedPlaylists ?: return MockResponse().setResponseCode(404)
                        val limit = request.requestUrl!!.queryParameter("limit")!!.toInt()
                        val offset = request.requestUrl!!.queryParameter("offset")!!.toInt()
                        val items = playlists.drop(offset).take(limit).map { JSONObject().put("playlist", it) }
                        ok(JSONObject().put("items", JSONArray(items)).put("offset", offset)
                            .put("limit", limit).put("totalNumberOfItems", playlists.size).toString())
                    }
                    path.endsWith("/playlists/p1/items") && incompletePlaylist -> ok(JSONObject().put("items", JSONArray()
                        .put(JSONObject().put("type", "track").put("item", tracks.getValue(1)))
                        .put(JSONObject().put("type", "video"))).toString())
                    path.endsWith("/playlists/p1/items") || path.endsWith("/playlists/p2/items") ->
                        ok(page(playlistTracks.map { JSONObject().put("type", "track").put("item", tracks.getValue(it)) }))
                    path.endsWith("/albums/100/tracks") -> ok(page(listOf(tracks.getValue(31), tracks.getValue(32)), missingInAlbum)).setResponseCode(albumStatus)
                    path.endsWith("/albums/100/items") -> ok(page(listOf(
                        JSONObject().put("type", "Track").put("item", tracks.getValue(31)),
                        JSONObject().put("type", "track").put("item", tracks.getValue(32)),
                        JSONObject().put("type", "Video").put("item", tracks.getValue(51)),
                    ))).setResponseCode(albumItemsStatus)
                    path.endsWith("/tracks/31/playbackinfopostpaywall") -> {
                        val quality = request.requestUrl!!.queryParameter("audioquality")
                        val dash = quality == TidalQuality.HI_RES
                        val body = if (dash) fixture("out.mpd") else """{"urls":["https://example.test/song.flac"],"codecs":"flac"}""".toByteArray()
                        ok(JSONObject().put("audioQuality", quality).put("manifestMimeType", if (dash) "application/dash+xml" else "application/vnd.tidal.bts")
                            .put("manifest", java.util.Base64.getEncoder().encodeToString(body)).toString())
                    }
                    path.endsWith("/albums/200/tracks") -> ok(page(listOf(tracks.getValue(51))))
                    path.endsWith("/albums/300/tracks") -> ok(page(listOf(tracks.getValue(41))))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    @Test fun loginMethodsRequireTheirOwnCompletePair() {
        val pairs = listOf("" to "", "id" to " ", "\t" to "secret", "id" to "secret")
        for (device in pairs) for (web in pairs) {
            val keys = TidalKeys(device.first, device.second, web.first, web.second)
            assertEquals(device == pairs.last(), keys.deviceAvailable)
            assertEquals(web == pairs.last(), keys.pkceAvailable)
            assertEquals(device == pairs.last() || web == pairs.last(), keys.available)
            assertFalse(keys.toString().contains("secret"))
        }
    }

    @Test fun unavailableMethodsMakeNoRequests() = runBlocking {
        val http = OkHttpClient()
        fun api(keys: TidalKeys) = TidalApi(http, keys, MemoryCredentials(),
            apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
        val webOnly = api(TidalKeys("dev", "", "web", "secret"))
        val deviceOnly = api(TidalKeys("dev", "secret", "web", " "))
        assertTrue(runCatching { webOnly.startDeviceLogin() }.exceptionOrNull() is TidalException)
        assertTrue(runCatching { webOnly.awaitDeviceLogin(DeviceLogin("d", "u", "", 30, 1)) }.exceptionOrNull() is TidalException)
        assertTrue(runCatching { deviceOnly.startPkceLogin() }.exceptionOrNull() is TidalException)
        assertTrue(runCatching {
            deviceOnly.finishPkceLogin(PkceLogin("", "verifier", "key"), TidalApi.PKCE_REDIRECT + "?code=abc")
        }.exceptionOrNull() is TidalException)
        assertEquals(0, server.requestCount)
    }

    @Test fun pkceChecksExactReturnBeforeExchangingCode() = runBlocking {
        val api = TidalApi(OkHttpClient(), TidalKeys("", "", "web", "secret"), MemoryCredentials(),
            apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
        val login = api.startPkceLogin()
        val url = TidalApi.PKCE_REDIRECT
        for (invalid in listOf(
            url.replace("https:", "http:"), url.replace(".com", ".com.invalid"), url.replace(".com", ".com:444"),
            url.replace("tidal.com", "user@tidal.com"), url + "more", url + "/", url + "/../auth",
        )) {
            assertFalse(TidalApi.isPkceRedirect("$invalid?code=abc"))
            assertTrue(runCatching { api.finishPkceLogin(login, "$invalid?code=abc") }.exceptionOrNull() is TidalException)
        }
        for (query in listOf("code=", "code=a&code=b", "error=access_denied", "error=access_denied&code=a", "code=a#fragment")) {
            assertTrue(runCatching { api.finishPkceLogin(login, "$url?$query") }.exceptionOrNull() is TidalException)
        }
        assertEquals(0, server.requestCount)
        assertNull(api.session.value)
        assertTrue(api.finishPkceLogin(login, "$url?code=abc").pkce)
        val form = requests.first().body.readUtf8()
        assertTrue(form.contains("code_verifier=" + login.verifier))
        assertTrue(form.contains("client_id=web"))
    }

    @Test fun restoreAndRefreshUseOnlyTheOriginalLoginMethod() = runBlocking {
        val http = OkHttpClient()
        val device = TidalKeys("dev", "devsecret", "", "")
        val web = TidalKeys("", "", "web", "websecret")
        for (keys in listOf(device, web)) {
            val credentials = MemoryCredentials()
            fun api(config: TidalKeys) = TidalApi(http, config, credentials,
                apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
            val login = api(keys)
            val session = if (keys.pkceAvailable) login.finishPkceLogin(login.startPkceLogin(), TidalApi.PKCE_REDIRECT + "?code=x")
                else login.awaitDeviceLogin(login.startDeviceLogin())
            credentials.put(TidalApi.SESSION, session.copy(expiresAt = 0, refreshToken = "old").toJson())
            assertNull(api(if (keys.pkceAvailable) device else web).session.value)
            val restored = api(keys)
            requests.clear()
            restored.favoriteTracks()
            val refresh = requests.first().body.readUtf8()
            assertTrue(refresh.contains("grant_type=refresh_token"))
            assertTrue(refresh.contains("refresh_token=old"))
            assertTrue(refresh.contains("client_id=" + if (keys.pkceAvailable) "web" else "dev"))
            assertTrue(refresh.contains("client_secret=" + if (keys.pkceAvailable) "websecret" else "devsecret"))
            assertEquals("ref", api(keys).session.value?.refreshToken)
            restored.logout()
            assertNull(api(keys).session.value)
            assertNull(credentials.get(TidalApi.SESSION))
        }
    }

    @Test fun cancellingPendingDeviceLoginDoesNotSaveSession() = runBlocking {
        val credentials = MemoryCredentials()
        val api = TidalApi(OkHttpClient(), TidalKeys("dev", "secret", "", ""), credentials,
            apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
        val login = api.startDeviceLogin()
        server.takeRequest(5, TimeUnit.SECONDS)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = ok("""{"error":"authorization_pending"}""").setResponseCode(400)
        }
        val pending = launch(Dispatchers.IO) { api.awaitDeviceLogin(login) }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        pending.cancelAndJoin()
        assertTrue(pending.isCancelled)
        assertNull(credentials.get(TidalApi.SESSION))
        assertNull(api.session.value)
    }

    @Test fun partialPagesNeverCountAsConfirmedRemovals() = runBlocking {
        val api = TidalApi(OkHttpClient(), TidalKeys("dev", "secret", "", ""), MemoryCredentials(),
            apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
        api.awaitDeviceLogin(api.startDeviceLogin())
        // Lo que falta no impide usar lo leído, pero la lista queda marcada como incompleta.
        for ((body, size) in listOf("""{"items":[],"totalNumberOfItems":1}""" to 0, """{"items":[null]}""" to 0,
            """{"items":[{}]}""" to 0, """{"items":[{"id":1},null]}""" to 1, """{"items":[{"id":1}],"totalNumberOfItems":2}""" to 1,
            """{"items":[{"id":1}],"limit":100,"totalNumberOfItems":2}""" to 1)) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = ok(body)
            }
            for (list in listOf(api.albumTracks(100), api.artistAlbums(15, 60))) {
                assertEquals(body, size, list.size)
                assertFalse(body, list.complete)
            }
        }
        for (body in listOf("""{"items":[{"id":1}]}""", """{"items":[{"id":1}],"totalNumberOfItems":1}""", """{"items":[]}""")) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = ok(body)
            }
            assertTrue(body, api.albumTracks(100).complete)
        }
        // Una respuesta que no es una lista sí es un error.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = ok("{}")
        }
        assertTrue(runCatching { api.albumTracks(100) }.exceptionOrNull() is TidalException)
        // Tidal quita canciones de una página sin acortar el total: se avanza por su límite y no se repite ni se salta nada.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val offset = request.requestUrl!!.queryParameter("offset")!!.toInt()
                val items = JSONArray()
                for (id in offset + 1..minOf(offset + 100, 150)) if (id != 50) items.put(JSONObject().put("id", id))
                return ok(JSONObject().put("limit", 100).put("offset", offset).put("totalNumberOfItems", 150).put("items", items).toString())
            }
        }
        val filtered = api.albumTracks(100)
        assertEquals((1L..150L).filter { it != 50L }, filtered.map { it.id })
        assertFalse(filtered.complete)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val offset = request.requestUrl!!.queryParameter("offset")!!.toInt()
                val json = JSONObject().put("totalNumberOfItems", 10_001).put("offset", offset)
                val items = JSONArray()
                for (id in offset + 1..minOf(offset + 100, 10_001)) items.put(JSONObject().put("id", id))
                return ok(json.put("items", items).toString())
            }
        }
        assertEquals(10_001L, api.albumTracks(100).last().id)
        assertEquals(60, api.artistAlbums(15, 60).size)
    }

    /** La API oficial, como la describe su documentación: los artistas llegan aparte, en "included". Solo conoce Signos. */
    private fun openAlbums(ids: List<String>): String {
        val names = signosArtists.mapIndexed { i, name -> "a$i" to name }
        val found = if (names.isEmpty()) emptyList() else ids.filter { it == "10" }
        return JSONObject()
            .put("data", JSONArray(found.map { id -> JSONObject().put("id", id).put("type", "albums").put("relationships", JSONObject().put("artists",
                JSONObject().put("data", JSONArray(names.map { (ref) -> JSONObject().put("id", ref).put("type", "artists") })))) }))
            .put("included", JSONArray(names.reversed().map { (ref, name) ->
                JSONObject().put("id", ref).put("type", "artists").put("attributes", JSONObject().put("name", name)) }))
            .toString()
    }

    /** D-348: si la API oficial no acepta los bloques, se pide de a uno y la sesión sigue igual. */
    @Test fun refusedBlocksFallBackToOneByOneWithoutTouchingTheSession() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            signosArtists = listOf("Soda Stereo", "Andrea Álvarez", "Gustavo Cerati")
            openStatus = 401
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            assertEquals(signosArtists.joinToString("; "), library.dao.instance(sid, "1")!!.albumArtist)
            assertEquals("un solo intento por sincronización", 1, requests.count { it.requestUrl!!.encodedPath == "/v2/albums" })
            assertEquals("no se renueva la sesión", 1, requests.count { it.requestUrl!!.encodedPath.endsWith("/auth/token") })
            assertTrue(tidal.state.value.connected)
            assertNull(tidal.state.value.error)
        } finally { library.db.close() }
    }

    /** D-348: las canciones con me gusta se ven mientras Tidal todavía no entregó lo demás, y con sus artistas completos. */
    @Test fun likedSongsShowBeforeTheRestArrives() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        val gate = java.util.concurrent.CountDownLatch(1)
        try {
            signosArtists = listOf("Soda Stereo", "Andrea Álvarez")
            albumsGate = gate
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            val sync = tidal.syncNow()!!
            val shown = kotlinx.coroutines.withTimeout(8_000) { library.dao.allTracks().first { it.isNotEmpty() } }
            assertTrue("sigue sincronizando", sync.isActive)
            kotlinx.coroutines.withTimeout(8_000) { tidal.state.first { it.load?.let { l -> l.stage == TidalLoad.Stage.SONGS && l.done == 1 && l.total == 1 } == true } }
            assertEquals("Persiana Americana", shown.single().title)
            assertEquals("Soda Stereo; Andrea Álvarez", shown.single().albumArtist)
            gate.countDown()
            sync.join()
            assertNull("la primera carga terminó", tidal.state.value.load)
            tidal.sync()
            assertNull("las siguientes no son la primera", tidal.state.value.load)
            val after = library.dao.allTracks().first()
            assertEquals("la misma canción, no otra copia", shown.single().id, after.single { it.title == "Persiana Americana" }.id)
            assertTrue(library.dao.likedFlow(shown.single().id).first())
            assertTrue(tidal.diagnostics.value.any { "las primeras a los" in it })
        } finally { gate.countDown(); library.db.close() }
    }

    /** D-349: sin internet, la primera carga queda en pausa con lo que llegó, y después termina. */
    @Test fun firstLoadPausesOfflineAndFinishesLater() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            albumsCut = true
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            assertTrue(tidal.state.value.load!!.paused)
            assertEquals(listOf("Persiana Americana"), library.dao.allTracks().first().map { it.title })
            albumsCut = false
            tidal.sync()
            assertNull(tidal.state.value.load)
            assertNull(tidal.state.value.error)
            assertTrue(library.dao.allTracks().first().size > 1)
        } finally { library.db.close() }
    }

    /** D-349: lo propio es todo menos Tidal; una canción que está en los dos lados sale en los dos. */
    @Test fun ownMusicAndTidalAreListedApart() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            val dao = library.dao
            val sid = dao.sources().single().id
            val all = dao.allTracks().first()
            assertEquals(0, dao.trackCountIn(OWN_SOURCES).first())
            assertTrue(dao.albumsIn(OWN_SOURCES).first().isEmpty())
            assertFalse(dao.hasOwnOffline())

            // «Persiana Americana» está además en el teléfono.
            val phone = dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "x"))
            val copy = dao.instance(sid, "1")!!
            dao.insertInstance(copy.copy(id = 0, sourceId = phone, location = "a.flac", format = "FLAC"))
            val both = copy.trackId!!
            assertEquals(1, dao.trackCountIn(OWN_SOURCES).first())
            assertEquals(all.size, dao.trackCountIn(sid).first())
            assertEquals(listOf(both), dao.songsIn(OWN_SOURCES).first().map { it.id })
            assertEquals(listOf("Signos"), dao.albumsIn(OWN_SOURCES).first().map { it.title })
            assertEquals("la fila de Mi música no cuenta la copia de Tidal", SourceKind.LOCAL, dao.albumsIn(OWN_SOURCES).first().single().kinds)
            assertEquals(listOf(both), dao.tidalAlsoOwn().first())
            assertEquals(1, dao.artistsIn(false, OWN_SOURCES).first().single().tracks)
            assertTrue(dao.hasOwnOffline())
            assertEquals(listOf("Signos"), library.searchAlbums("s", OWN_KIND).first().map { it.title })
            assertTrue(library.searchAlbums("s", SourceKind.TIDAL).first().size > 1)
            assertEquals(listOf(both), library.search("persiana", OWN_KIND).first().map { it.id })
            assertTrue(library.search("furia", OWN_KIND).first().isEmpty())
            assertEquals(1, library.searchArtists("soda", OWN_KIND).first().single().tracks)
        } finally { library.db.close() }
    }

    @Test fun looseTracksTakeEveryArtistFromTheirAlbum() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            signosArtists = listOf("Soda Stereo", "Andrea Álvarez", "Gustavo Cerati")
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            tidal.sync()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            assertEquals(signosArtists.joinToString("; "), library.dao.instance(sid, "1")!!.albumArtist)
            // Llega en un bloque y una sola vez: la ficha suelta no se pide.
            assertEquals(1, requests.count { it.requestUrl!!.encodedPath == "/v2/albums" && "10" in it.requestUrl!!.queryParameterValues("filter[id]") })
            assertEquals(0, requests.count { it.requestUrl!!.encodedPath.endsWith("/v1/albums/10") })
        } finally { library.db.close() }
    }

    @Test fun loginSyncAndLikesBothWays() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "pkce", "pkcesecret"),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            // Una copia propia de "Prófugos" en el teléfono: debe sonar esa y no la de Tidal (D-53).
            val phone = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://x"))
            val bytes = flac("TITLE=Prófugos", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=1", seconds = 200)
            Scanner(library.db, ArtStore(context)).scan(phone, object : LibrarySource {
                override val concurrency = 1
                override suspend fun list(onFound: (Int) -> Unit) =
                    Listing(listOf(SourceFile("a", "content://x/a.flac", "Soda Stereo/Signos/01 - Prófugos.flac", bytes.size.toLong(), "1")), emptyList())
                override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T =
                    block(RangeReader(bytes.size.toLong()) { o, l -> bytes.copyOfRange(o.toInt(), (o + l).toInt()) })
                override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
            }) {}

            val tidal = library.tidal
            assertTrue(tidal.state.value.available)
            val login = tidal.startDeviceLogin()
            assertEquals("ABCDE", login.userCode)
            assertEquals("https://link.tidal.com/ABCDE", login.url)
            tidal.awaitDeviceLogin(login)
            tidal.syncNow()?.join()
            tidal.sync()

            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            assertEquals(setOf("1", "2", "31", "32"), library.dao.sourceInstances(sid).map { it.location }.toSet())
            // Persiana Americana tiene me gusta en Tidal: también en Nimbeat.
            val persiana = library.dao.trackOf(sid, "1")!!
            assertTrue(library.dao.likedFlow(persiana).first())
            // Hi-Res: 24 bits, frecuencia desconocida hasta reproducir.
            val hires = library.dao.instance(sid, "31")!!
            assertEquals(24, hires.bitDepth); assertEquals("FLAC", hires.format)

            // Prófugos: la del teléfono y la de Tidal son la misma canción; suena la del teléfono.
            val profugos = library.dao.trackOf(sid, "2")!!
            assertEquals(2, library.dao.instancesOf(profugos).size)
            assertEquals("content://x/a.flac", library.playablesOf(listOf(profugos)).single().uri)
            val mixed = library.playablesOf(listOf(persiana, profugos))
            assertTrue(mixed.first().uri.startsWith("tidal://$sid/1"))
            assertEquals("content://x/a.flac", mixed[1].uri)

            // D-147: reglas de copia. Prófugos está en el teléfono (FLAC 16/44,1) y en Tidal (calidad CD).
            library.onlineCheck = { true }   // Robolectric no informa red
            val phoneInst = library.dao.instancesOf(profugos).single { it.sourceId == phone }
            val tidalInst = library.dao.instancesOf(profugos).single { it.sourceId == sid }
            suspend fun uriWith(policy: CopyPolicy, id: Long = profugos) = library.playablesOf(listOf(id), policy).single().uri
            assertEquals("content://x/a.flac", uriWith(CopyPolicy(CopyMode.DEVICE)))
            assertEquals("content://x/a.flac", uriWith(CopyPolicy(CopyMode.SAVE_DATA)))
            // Orden propio con Tidal primero; y la copia fijada manda sobre cualquier modo.
            assertTrue(uriWith(CopyPolicy(CopyMode.ORDER, listOf(sid))).startsWith("tidal://$sid/2"))
            assertTrue(uriWith(CopyPolicy(CopyMode.DEVICE, pin = tidalInst.id)).startsWith("tidal://$sid/2"))
            // Máxima calidad pide Hi-Res a Tidal y Ahorrar datos, AAC (va en la URI).
            assertTrue(uriWith(CopyPolicy(CopyMode.QUALITY, pin = tidalInst.id)).endsWith("?q=${TidalQuality.HI_RES}"))
            assertTrue(uriWith(CopyPolicy(CopyMode.SAVE_DATA), persiana).endsWith("?q=${TidalQuality.HIGH}"))
            // La cola por encima de la playlist, sin perder la copia fijada.
            assertEquals(CopyPolicy(CopyMode.QUALITY, pin = 9), CopyPolicy(CopyMode.QUALITY).over(CopyPolicy(CopyMode.DEVICE, pin = 9)))
            assertEquals(CopyPolicy(CopyMode.DEVICE, pin = 9), CopyPolicy().over(CopyPolicy(CopyMode.DEVICE, pin = 9)))
            // Solo en el teléfono: lo que está solo en Tidal entra, pero no puede sonar (se salta).
            assertFalse(library.playablesOf(listOf(persiana), CopyPolicy(CopyMode.DEVICE_ONLY)).single().available)
            assertTrue(library.playablesOf(listOf(profugos), CopyPolicy(CopyMode.DEVICE_ONLY)).single().available)
            // Si una copia falla, la siguiente; si no queda ninguna, null.
            assertEquals(tidalInst.id, library.alternative(profugos, CopyPolicy(), setOf(phoneInst.id))!!.copy!!.instanceId)
            assertNull(library.alternative(profugos, CopyPolicy(), setOf(phoneInst.id, tidalInst.id)))
            // Elegir otra copia en la cola y ver las copias con la fijada marcada.
            assertTrue(library.playableWith(profugos, tidalInst.id)!!.uri.startsWith("tidal://"))
            val looks = library.looksOf(listOf(profugos)) { CopyPolicy(pin = tidalInst.id) }.getValue(profugos).copies
            assertEquals(listOf(true, false), looks.map { it.pinned })
            assertTrue(looks.first().plays)
            // Sin conexión: solo el teléfono; Tidal queda bloqueada.
            library.onlineCheck = { false }
            assertFalse(library.playablesOf(listOf(persiana)).single().available)
            assertEquals("content://x/a.flac", uriWith(CopyPolicy(CopyMode.ORDER, listOf(sid))))
            assertTrue(library.copiesOf(profugos).single { it.instanceId == tidalInst.id }.blocked)
            library.onlineCheck = { true }
            // La regla y la copia fijada se guardan en la playlist.
            val pid = library.playlists.create("Reglas", listOf(profugos))
            library.setPlaylistPolicy(pid, CopyPolicy(CopyMode.ORDER, listOf(sid))).join()
            assertEquals(CopyPolicy(CopyMode.ORDER, listOf(sid)), library.playlistPolicy(pid))
            val item = library.dao.playlistItemEntities(pid).single()
            library.pinPlaylistItem(item.id, tidalInst.id).join()
            assertEquals(tidalInst.id, library.playlists.items(pid).first().single().pinInstance)
            library.playlists.delete(pid)
            Thread.sleep(200)

            // La playlist de la cuenta queda de solo lectura, con sus dos canciones encontradas.
            val mirror = library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single()
            assertEquals("Viaje", mirror.name)
            assertTrue(library.dao.playlistItemEntities(mirror.id).all { it.matchKey != null })
            assertTrue(PlaylistOrigin.readOnly(mirror.origin))
            library.playlists.add(mirror.id, listOf(persiana))
            Thread.sleep(300)
            assertEquals(2, library.dao.playlistItemEntities(mirror.id).size)
            val copy = library.playlists.duplicate(mirror.id)
            assertEquals(PlaylistOrigin.NIMBEAT, library.dao.playlist(copy)!!.origin)

            // Nimbeat → Tidal: me gusta en "Corazón Delator" se envía a la cuenta.
            requests.clear()
            library.setLiked(library.dao.trackOf(sid, "32")!!, true).join()
            val post = waitFor { requests.firstOrNull { it.method == "POST" && it.path!!.contains("/favorites/tracks") } }
            assertEquals("trackIds=32", post.body.readUtf8())

            // Tidal → Nimbeat: se quitó el me gusta de Persiana Americana en Tidal. Sigue en la biblioteca (está en la
            // playlist Viaje) pero sin me gusta, y el registro lo anota.
            favTracks = listOf(32L)
            tidal.sync()
            assertFalse(library.dao.likedFlow(persiana).first())
            assertNotNull(library.dao.trackOf(sid, "1"))
            val log = library.dao.tidalChanges(10).first()
            assertTrue(log.any { !it.outbound && !it.on && it.ref == "1" })
            assertTrue(log.any { it.outbound && it.on && it.ref == "32" && !it.pending })
            assertEquals(1, tidal.state.value.tracks)

            // La caché tiene una pista y la red devuelve la otra más un video, sin total. Faltan canciones en ambas.
            val cachedPlaylist = File(context.filesDir, "tidal/playlists/p1.json")
            val partial = JSONArray().put(tracks.getValue(2)).toString()
            cachedPlaylist.writeText(partial)
            incompletePlaylist = true
            tidal.sync()
            assertNull(tidal.state.value.error)
            assertEquals(partial, cachedPlaylist.readText())
            assertEquals(persiana, library.dao.trackOf(sid, "1"))
            assertEquals(profugos, library.dao.trackOf(sid, "2"))
            assertEquals(2, library.dao.playlistItemEntities(mirror.id).size)
            incompletePlaylist = false
            tidal.sync()
            assertNull(tidal.state.value.error)
            assertEquals(2, JSONArray(cachedPlaylist.readText()).length())

            // Sin caché de álbum, un fallo se salta solo el álbum: sus canciones quedan y lo demás se sincroniza.
            assertTrue(File(context.filesDir, "tidal/albums/100.json").delete())
            playlistUpdated = "2026-01-02"
            playlistTracks = listOf(1L)
            val previous = tidal.favorites.value
            assertEquals(setOf(15L), previous.artists)
            for (status in listOf(429, 500)) {
                albumStatus = status
                tidal.sync()
                assertNull(tidal.state.value.error)
                assertTrue(library.scans.value[sid]!!.detail.contains("1 sin leer completo"))
                assertEquals(previous, tidal.favorites.value)
                assertNotNull(library.dao.trackOf(sid, "31"))
                // La playlist sí se leyó entera: su baja está confirmada.
                assertEquals(phone, library.dao.instancesOf(profugos).single().sourceId)
                assertEquals(1, library.dao.playlistItemEntities(library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id).size)
            }
            playlistUpdated = "2026-01-03"
            playlistTracks = listOf(2L, 1L)
            tidal.sync()
            assertEquals(2, library.dao.instancesOf(profugos).size)
            playlistUpdated = "2026-01-04"
            playlistTracks = listOf(1L)
            // Cancelar mientras se espera el álbum no debe confirmar la baja pendiente.
            albumStatus = 200
            val dispatcher = server.dispatcher
            val reading = CountDownLatch(1)
            val release = CountDownLatch(1)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.requestUrl!!.encodedPath.endsWith("/albums/100/tracks")) {
                        reading.countDown()
                        release.await(5, TimeUnit.SECONDS)
                    }
                    return dispatcher.dispatch(request)
                }
            }
            val pending = launch(Dispatchers.IO) { tidal.sync() }
            try {
                assertTrue(reading.await(5, TimeUnit.SECONDS))
                pending.cancel()
            } finally {
                release.countDown()
                pending.join()
                server.dispatcher = dispatcher
            }
            assertEquals(ScanState.Phase.CANCELLED, library.scans.value[sid]?.phase)
            assertEquals(2, library.dao.instancesOf(profugos).size)
            assertEquals(previous, tidal.favorites.value)
            repeat(2) { tidal.sync() }
            assertNull(tidal.state.value.error)
            assertEquals(phone, library.dao.instancesOf(profugos).single().sourceId)
            assertNull(library.dao.trackOf(sid, "2"))
            assertEquals(1, library.dao.playlistItemEntities(library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id).size)

            // Quitar Tidal: sale lo que solo estaba en Tidal; la copia del teléfono queda.
            library.remove(sid).join()
            assertTrue(library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).isEmpty())
            assertEquals(1, library.dao.instancesOf(profugos).size)
            assertFalse(tidal.state.first { !it.connected }.connected)
        } finally {
            library.db.close()
        }
    }

    @Test fun missingAlbumRoutesKeepSyncingAndRetryWithoutOverwritingTheCache() = runBlocking(Dispatchers.IO) {
        albumStatus = 404
        includeSecondAlbum = true
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            fun ids() = library.dao.sourceInstances(sid).map { it.location }.toSet()
            assertEquals(setOf("1", "2", "41"), ids())
            assertEquals(setOf(100L, 300L), tidal.favorites.value.albums)
            assertNull(tidal.state.value.error)
            assertEquals(ScanState.Phase.DONE, library.scans.value.getValue(sid).phase)
            assertTrue(library.scans.value.getValue(sid).detail.contains("álbum Doble Vida (HTTP 404)"))
            assertTrue(tidal.diagnostics.value.any { it.contains("GET albums/100/items → 404") })
            assertEquals("Doble Vida", tidal.state.value.syncIssues.single().name)
            assertEquals("Álbum", tidal.state.value.syncIssues.single().kind)

            albumItemsStatus = 200
            tidal.sync()
            assertEquals(setOf("1", "2", "31", "32", "41"), ids())
            assertFalse(library.scans.value.getValue(sid).detail.contains("sin leer completo"))
            assertTrue(tidal.state.value.syncIssues.isEmpty())
            val cache = File(context.filesDir, "tidal/albums/100.json")
            val cached = cache.readText()

            // Fuerza releer el álbum. El 404 de ambas rutas conserva sus pistas y el archivo previo.
            assertTrue(cache.setLastModified(1L))
            missingInAlbum = 1
            albumItemsStatus = 404
            favTracks = listOf(51L)
            tidal.sync()
            assertEquals(setOf("1", "2", "31", "32", "41", "51"), ids())
            assertEquals(cached, cache.readText())
            assertEquals(setOf(51L), tidal.favorites.value.tracks)
            assertTrue(library.scans.value.getValue(sid).detail.contains("álbum Doble Vida (HTTP 404)"))
            tidal.logout()
            assertTrue(tidal.state.value.syncIssues.isEmpty())
        } finally {
            library.db.close()
        }
    }

    @Test fun missingCollectionReadsAreIsolatedAndRecover() = runBlocking(Dispatchers.IO) {
        val library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials(),
            tidalKeys = TidalKeys("dev", "devsecret", "", ""), tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            val lastCompleteScan = library.dao.source(sid)!!.lastScanAt
            val initialFavorites = tidal.favorites.value
            val initialTracks = library.dao.sourceInstances(sid).map { it.location }.toSet()
            val mirrorId = library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id
            val sections = mapOf(
                "favorites/tracks" to "canciones con me gusta",
                "favorites/albums" to "álbumes con me gusta",
                "favorites/artists" to "artistas que sigues",
                "playlists" to "playlists propias",
                "favorites/playlists" to "playlists favoritas",
            )
            for ((route, name) in sections) {
                val path = "/v1/users/7/$route"
                collectionStatuses = mapOf(path to 404)
                requests.clear()
                tidal.sync()
                assertNull(tidal.state.value.error)
                assertEquals(ScanState.Phase.DONE, library.scans.value.getValue(sid).phase)
                assertTrue(library.scans.value.getValue(sid).detail.contains("$name (HTTP 404)"))
                assertEquals(lastCompleteScan, library.dao.source(sid)!!.lastScanAt)
                assertEquals(initialFavorites, tidal.favorites.value)
                assertEquals(initialTracks, library.dao.sourceInstances(sid).map { it.location }.toSet())
                assertEquals(mirrorId, library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id)
                val reads = requests.map { it.requestUrl!!.encodedPath }
                assertTrue(sections.keys.all { "/v1/users/7/$it" in reads })
            }
            assertTrue(tidal.diagnostics.value.none { it.contains("users/7/") })

            for (code in listOf(429, 403)) {
                collectionStatuses = mapOf("/v1/users/7/favorites/tracks" to code)
                requests.clear()
                tidal.sync()
                assertEquals(listOf("/v1/users/7/favorites/tracks"), requests.map { it.requestUrl!!.encodedPath })
                assertEquals(ScanState.Phase.ERROR, library.scans.value.getValue(sid).phase)
                assertTrue(tidal.state.value.error.orEmpty().contains("HTTP $code"))
                assertEquals(initialFavorites, tidal.favorites.value)
            }

            collectionStatuses = emptyMap()
            unavailableFavoriteTracks = setOf(41L)
            unreadFavoriteTitles = listOf("Otra canción", "Otra canción")
            favTracks = listOf(1L, 41L)
            tidal.sync()
            assertEquals(2, tidal.state.value.syncIssues.count { it.name == "Otra canción" && it.kind == "Canción" })
            assertEquals("Tidal indica que no está disponible", tidal.state.value.syncIssues.single { it.name == "Zoom" }.reason)
            assertEquals(setOf(1L, 41L), tidal.favorites.value.tracks)
            assertNull(library.dao.trackOf(sid, "41"))

            unavailableFavoriteTracks = emptySet()
            unreadFavoriteTitles = emptyList()
            tidal.sync()
            assertNull(tidal.state.value.error)
            assertFalse(library.scans.value.getValue(sid).detail.contains("sin leer completo"))
            assertTrue(tidal.state.value.syncIssues.isEmpty())
            assertTrue(library.dao.likedFlow(library.dao.trackOf(sid, "41")!!).first())
        } finally {
            library.db.close()
        }
    }

    @Test fun incompleteSyncKeepsTheSameAccountButNeverReusesAnotherAccountsData() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            suspend fun connect() {
                tidal.awaitDeviceLogin(tidal.startDeviceLogin())
                tidal.syncNow()?.join()
            }
            fun source() = library.dao.sources().single { it.kind == SourceKind.TIDAL }
            val local = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://local"))
            val localPlaylist = library.playlists.create("Local", emptyList())
            connect()
            val initialSource = source()
            val initialFavorites = tidal.favorites.value
            val mirrorId = library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id

            collectionStatuses = mapOf("/v1/users/7/favorites/tracks" to 404)
            connect()
            assertEquals(initialSource.id, source().id)
            assertEquals(initialFavorites, tidal.favorites.value)
            assertEquals(mirrorId, library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id)

            library.dao.insertTidalChange(TidalChangeEntity(at = System.currentTimeMillis(), outbound = true,
                kind = "tracks", ref = "1", title = "Persiana Americana", on = false, pending = true))
            val oldPlaylistCache = File(context.filesDir, "tidal/playlists/p1.json")
            assertTrue(oldPlaylistCache.isFile)
            collectionStatuses = mapOf("/v1/users/8/favorites/tracks" to 404, "/v1/users/8/favorites/albums" to 404,
                "/v1/users/8/favorites/playlists" to 404)
            userId = 8
            requests.clear()
            connect()

            assertEquals("8", source().account)
            assertFalse(initialSource.id == source().id)
            assertTrue(tidal.favorites.value.tracks.isEmpty())
            assertTrue(tidal.favorites.value.albums.isEmpty())
            assertTrue(library.dao.sourceInstances(source().id).isEmpty())
            assertTrue(library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).isEmpty())
            assertTrue(library.dao.pendingTidalChanges().isEmpty())
            assertTrue(requests.none { it.method != "GET" && it.requestUrl!!.encodedPath.startsWith("/v1/users/") })
            assertFalse(oldPlaylistCache.exists())
            assertNotNull(library.dao.source(local))
            assertNotNull(library.dao.playlist(localPlaylist))
        } finally {
            library.db.close()
        }
    }

    @Test fun combinedPlaylistsRecoverAMissingRouteAndKeepTheIndividualResults() = runBlocking(Dispatchers.IO) {
        collectionStatuses = mapOf("/v1/users/7/favorites/playlists" to 404)
        combinedPlaylists = listOf(playlist("p2"), playlist("p2"))
        val library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials(),
            tidalKeys = TidalKeys("dev", "devsecret", "", ""), tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            assertEquals(listOf("p1", "p2"), library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).map { it.originRef }.sorted())
            assertFalse(library.scans.value.getValue(sid).detail.contains("sin leer completo"))

            requests.clear()
            combinedPlaylists = (1..51).map { playlist("p$it") }
            val listings = tidal.api!!.playlistsAndFavorites()
            assertTrue(listings.complete)
            assertEquals((1..51).map { "p$it" }, listings.map { it.uuid })
            assertEquals(listOf("0", "50"), requests.map { it.requestUrl!!.queryParameter("offset") })
            assertTrue(requests.all { it.requestUrl!!.queryParameter("limit") == "50" })
        } finally {
            library.db.close()
        }
    }

    /** Tidal cuenta canciones que ya no entrega: la primera sincronización agrega el resto y las siguientes no quitan nada. */
    @Test fun unavailableTracksDoNotBlockSync() = runBlocking(Dispatchers.IO) {
        missingFavorites = 1
        missingInAlbum = 1
        incompletePlaylist = true
        val library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "", ""),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            tidal.sync()
            assertNull(tidal.state.value.error)
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id
            fun ids() = library.dao.sourceInstances(sid).map { it.location }.toSet()
            assertEquals(setOf("1", "31", "32"), ids())
            assertEquals(1, library.dao.playlistItemEntities(library.dao.playlistsByOrigin(PlaylistOrigin.TIDAL_SYNC).single().id).size)

            // Un me gusta que falta en una lista incompleta no se da por quitado.
            favTracks = listOf(2L)
            tidal.sync()
            assertEquals(setOf("1", "2", "31", "32"), ids())
            assertEquals(setOf(1L, 2L), tidal.favorites.value.tracks)
            assertTrue(library.dao.likedFlow(library.dao.trackOf(sid, "1")!!).first())

            // Con las listas enteras se vuelve a confiar en lo que dicen.
            missingFavorites = 0
            incompletePlaylist = false
            playlistTracks = listOf(2L)
            tidal.sync()
            assertEquals(setOf("2", "31", "32"), ids())
            assertEquals(setOf(2L), tidal.favorites.value.tracks)
        } finally {
            library.db.close()
        }
    }

    /** D-143: agregar de Tidal a la biblioteca sin me gusta; D-144: metadatos; D-145: qué falta revisar de MQA. */
    @Test fun keepWithoutLikeDetailsAndMqaPending() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), tidalKeys = TidalKeys("dev", "devsecret", "pkce", "pkcesecret"),
            tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
        try {
            val phone = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://x"))
            val bytes = flac("TITLE=Prófugos", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=1", seconds = 200)
            Scanner(library.db, ArtStore(context)).scan(phone, object : LibrarySource {
                override val concurrency = 1
                override suspend fun list(onFound: (Int) -> Unit) =
                    Listing(listOf(SourceFile("a", "content://x/a.flac", "Soda Stereo/Signos/01 - Prófugos.flac", bytes.size.toLong(), "1")), emptyList())
                override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T =
                    block(RangeReader(bytes.size.toLong()) { o, l -> bytes.copyOfRange(o.toInt(), (o + l).toInt()) })
                override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
            }) {}
            val tidal = library.tidal
            tidal.awaitDeviceLogin(tidal.startDeviceLogin())
            tidal.syncNow()?.join()
            tidal.sync()
            val sid = library.dao.sources().single { it.kind == SourceKind.TIDAL }.id

            // Una canción y un álbum del catálogo, a la biblioteca sin me gusta: no se manda nada a Tidal.
            requests.clear()
            assertEquals(1, tidal.keepTracks(listOf(TTrack.from(tracks.getValue(41))!!)))
            val album = TAlbum.from(JSONObject().put("id", 200).put("title", "Sueño Stereo").put("artists", JSONArray().put(JSONObject().put("name", "Soda Stereo"))))!!
            assertEquals(1, tidal.keepAlbum(album, listOf(TTrack.from(tracks.getValue(51))!!)))
            assertTrue(requests.none { it.method == "POST" || it.method == "PUT" })
            val zoom = library.dao.trackOf(sid, "41")!!
            assertNotNull(library.dao.trackOf(sid, "51"))
            assertFalse(library.dao.likedFlow(zoom).first())
            assertEquals(setOf(41L), tidal.kept.value.tracks); assertEquals(setOf(200L), tidal.kept.value.albums)

            // La sincronización las respeta aunque no estén en tus favoritos.
            tidal.sync()
            assertNotNull(library.dao.trackOf(sid, "41")); assertNotNull(library.dao.trackOf(sid, "51"))

            // Información de la canción: etiquetas y su copia de Tidal.
            val d = library.songDetails(zoom)!!
            assertEquals("Zoom", d.track.title)
            assertEquals(SourceKind.TIDAL, d.copies.single().sourceKind)
            // Prófugos: la del teléfono va primero (es la que suena).
            val profugos = library.dao.trackOf(sid, "2")!!
            assertEquals(SourceKind.LOCAL, library.songDetails(profugos)!!.copies.first().sourceKind)

            // Quitar lo agregado: sale en la siguiente sincronización.
            tidal.unkeep(trackIds = listOf(41L))?.join()
            tidal.sync()
            assertNull(library.dao.trackOf(sid, "41"))
            assertNotNull(library.dao.trackOf(sid, "51"))

            // MQA pendiente: la copia FLAC del teléfono sí (Tidal nunca); al guardar su análisis ya no.
            val pending = library.dao.mqaPending(all = false, skip = emptyList(), limit = 10)
            assertEquals(listOf(SourceKind.LOCAL), pending.map { it.kind })
            val inst = pending.single()
            library.dao.insertAnalysis(app.nimbeat.library.db.AnalysisEntity(inst.id, inst.rev, 0, 0, false, false, false, false, 0, 0, 1))
            assertTrue(library.dao.mqaPending(all = true, skip = emptyList(), limit = 10).isEmpty())
            assertEquals(0, library.dao.mqaPendingCount())
        } finally {
            library.db.close()
        }
    }

    @Test fun playbackRequestsFullTrackForBothMethods() = runBlocking {
        for (web in listOf(false, true)) {
            val api = TidalApi(OkHttpClient(), TidalKeys("dev", "secret", "web", "secret"), MemoryCredentials(),
                apiBase = server.url("/v1/").toString(), authBase = server.url("/auth/").toString())
            if (web) api.finishPkceLogin(api.startPkceLogin(), TidalApi.PKCE_REDIRECT + "?code=x")
            else api.awaitDeviceLogin(api.startDeviceLogin())
            val stream = api.playback(31, TidalQuality.HI_RES)
            val request = requests.last()
            assertEquals("Bearer tok", request.getHeader("Authorization"))
            val url = request.requestUrl!!
            assertEquals("/v1/tracks/31/playbackinfopostpaywall", url.encodedPath)
            assertEquals("FULL", url.queryParameter("assetpresentation"))
            assertEquals("STREAM", url.queryParameter("playbackmode"))
            val quality = if (web) TidalQuality.HI_RES else TidalQuality.LOSSLESS
            assertEquals(quality, url.queryParameter("audioquality"))
            assertEquals(quality, stream.quality)
            assertTrue(stream.lossless)
        }
    }

    // ------------------------------------------------------------------ Hi-Res por DASH

    private fun fixture(name: String) = javaClass.classLoader!!.getResourceAsStream("tidal-dash/$name")!!.readBytes()

    /** Sirve el inicio y los segmentos (con Range) y devuelve el MPD con direcciones absolutas. */
    private fun serveDash(stripIndex: Boolean): String {
        val segs = (1..3).associate { n -> "/seg-$n.mp4" to fixture("seg-$n.mp4").let { if (stripIndex) stripSidx(it) else it } }
        val files = segs + ("/init.mp4" to fixture("init.mp4"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val data = files[request.requestUrl!!.encodedPath] ?: return MockResponse().setResponseCode(404)
                val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(data))
                val (a, b) = range.removePrefix("bytes=").split('-')
                val from = a.toInt(); val to = if (b.isEmpty()) data.size - 1 else minOf(b.toInt(), data.size - 1)
                return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $from-$to/${data.size}")
                    .setBody(Buffer().write(data.copyOfRange(from, to + 1)))
            }
        }
        return String(fixture("out.mpd")).replace("initialization=\"init.mp4\"", "initialization=\"${server.url("/init.mp4")}\"")
            .replace("media=\"seg-\$Number\$.mp4\"", "media=\"${server.url("/seg-")}\$Number\$.mp4\"")
    }

    /** Un segmento como los de Tidal sin índice propio: se le quita la caja `sidx`. */
    private fun stripSidx(seg: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var at = 0
        while (at + 8 <= seg.size) {
            val size = java.nio.ByteBuffer.wrap(seg, at, 4).int
            if (String(seg, at + 4, 4, Charsets.ISO_8859_1) != "sidx") out.write(seg, at, size)
            at += size
        }
        return out.toByteArray()
    }

    private fun readAll(media: TidalMedia, from: Long): ByteArray = runBlocking {
        val out = ByteArrayOutputStream()
        media.fetcher.fetch(from) { it.copyTo(out) }
        out.toByteArray()
    }

    private fun checkDash(stripIndex: Boolean): Unit = runBlocking(Dispatchers.IO) {
        val mpd = serveDash(stripIndex)
        val media = TidalMedia.prepare(OkHttpClient(), TStream.Dash(mpd, "flac", 24, 96_000, TidalQuality.HI_RES)) { error("no caduca") }
        val all = readAll(media, 0)
        assertEquals(media.size, all.size.toLong())
        assertEquals("mp4", media.ext)
        // Desde la mitad (un seek): lo mismo que el final del archivo entero.
        val mid = media.size / 2 + 123
        assertArrayEquals(all.copyOfRange(mid.toInt(), all.size), readAll(media, mid))
        val init = fixture("init.mp4")
        assertArrayEquals(init, all.copyOfRange(0, init.size))
        // Sin índice en los segmentos se agrega uno global justo después del inicio.
        assertEquals(stripIndex, String(all, init.size + 4, 4, Charsets.ISO_8859_1) == "sidx")
        // Si hay FFmpeg en la máquina: el audio decodificado es idéntico al FLAC original.
        val ffmpeg = listOf("/usr/bin/ffmpeg", "/usr/local/bin/ffmpeg").firstOrNull { File(it).canExecute() }
        assumeTrue("sin ffmpeg", ffmpeg != null)
        val dir = createTempDir()
        val file = File(dir, "tidal.mp4").apply { writeBytes(all) }
        val ref = File(dir, "ref.flac").apply { writeBytes(fixture("ref.flac")) }
        fun md5(f: File): String {
            val p = ProcessBuilder(ffmpeg, "-v", "error", "-i", f.path, "-map", "0:a", "-f", "md5", "-").redirectErrorStream(true).start()
            val text = p.inputStream.bufferedReader().readText()
            p.waitFor(30, TimeUnit.SECONDS)
            return text.trim()
        }
        assertEquals(md5(ref), md5(file))
        dir.deleteRecursively()
        Unit
    }

    @Test fun dashWithSegmentIndex() = checkDash(stripIndex = false)
    @Test fun dashWithoutSegmentIndex() = checkDash(stripIndex = true)

    @Test fun dashRenewsOnlyAtExpiredSegmentIncludingAfterSeek() = runBlocking(Dispatchers.IO) {
        val mpd = serveDash(false)
        val files = server.dispatcher
        val first = TStream.Dash(mpd, "flac", 24, 96_000, TidalQuality.HI_RES)
        val fresh = first.copy(mpd = mpd.replace(".mp4", ".mp4?fresh=1"))
        val http = OkHttpClient()
        val expected = readAll(TidalMedia.prepare(http, first) { error("no caduca") }, 0)
        val second = fixture("init.mp4").size + fixture("seg-1.mp4").size
        for (offset in listOf(0, second - 127, second + 127)) {
            server.dispatcher = files
            var renewals = 0
            val media = TidalMedia.prepare(http, first) { renewals++; fresh }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl!!
                    if (url.encodedPath == "/seg-2.mp4" && url.queryParameter("fresh") == null)
                        return MockResponse().setResponseCode(410)
                    return files.dispatch(request)
                }
            }
            var consumers = 0
            val result = ByteArrayOutputStream()
            media.fetcher.fetch(offset.toLong()) { input -> consumers++; input.copyTo(result) }
            assertEquals(1, renewals)
            assertEquals(1, consumers)
            assertArrayEquals(expected.copyOfRange(offset, expected.size), result.toByteArray())
        }
    }

    @Test fun dashRejectsIncompatibleOrRepeatedRenewals() = runBlocking(Dispatchers.IO) {
        val mpd = serveDash(false)
        val files = server.dispatcher
        val first = TStream.Dash(mpd, "flac", 24, 96_000, TidalQuality.HI_RES)
        val http = OkHttpClient()
        val fresh = first.copy(mpd = mpd.replace(".mp4", ".mp4?fresh=1"))
        for (next in listOf(first, fresh.copy(sampleRate = 44_100), fresh.copy(mpd = fresh.mpd.replace("98304", "98305")))) {
            server.dispatcher = files
            var renewals = 0
            val media = TidalMedia.prepare(http, first) { renewals++; next }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.path == "/seg-2.mp4") return MockResponse().setResponseCode(403)
                    return files.dispatch(request)
                }
            }
            val result = ByteArrayOutputStream()
            val error = runCatching { media.fetcher.fetch(0) { it.copyTo(result) } }.exceptionOrNull()
            assertTrue(error is java.io.IOException)
            assertEquals(1, renewals)
            assertEquals(fixture("init.mp4").size + fixture("seg-1.mp4").size, result.size())
        }
    }

    @Test fun directStreamRefreshesExpiredUrl() = runBlocking(Dispatchers.IO) {
        val data = ByteArray(300_000) { (it % 251).toByte() }
        var calls = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                // La primera dirección caduca después de pedir el tamaño.
                if (path == "/old.flac" && calls++ > 0) return MockResponse().setResponseCode(403)
                val range = request.getHeader("Range")!!
                val (a, b) = range.removePrefix("bytes=").split('-')
                val from = a.toInt(); val to = if (b.isEmpty()) data.size - 1 else b.toInt()
                return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $from-$to/${data.size}")
                    .setBody(Buffer().write(data.copyOfRange(from, to + 1)))
            }
        }
        val fresh = TStream.Direct(server.url("/new.flac").toString(), "flac", 16, 44_100, TidalQuality.LOSSLESS)
        val media = TidalMedia.prepare(OkHttpClient(), TStream.Direct(server.url("/old.flac").toString(), "flac", 16, 44_100, TidalQuality.LOSSLESS)) { fresh }
        assertEquals(300_000L, media.size)
        assertEquals("flac", media.ext)
        assertArrayEquals(data.copyOfRange(1000, data.size), readAll(media, 1000))
    }

    private fun <T : Any> waitFor(block: () -> T?): T {
        val end = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < end) { block()?.let { return it }; Thread.sleep(50) }
        throw AssertionError("no llegó a tiempo")
    }
}
