package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.server.JellyfinApi
import app.nimbeat.library.server.PlexApi
import app.nimbeat.library.server.PlexAuth
import app.nimbeat.library.server.ServerAuthException
import app.nimbeat.library.server.SubsonicApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentLinkedQueue

/** Servidores propios (D-135) contra servidores simulados: Navidrome/Subsonic, Jellyfin y Plex. */
@RunWith(RobolectricTestRunner::class)
class ServersTest {
    private lateinit var server: MockWebServer
    private val requests = ConcurrentLinkedQueue<RecordedRequest>()
    private val http = OkHttpClient()
    /** El "archivo original" que entregan los tres servidores. */
    private val audio = ByteArray(300_000) { (it * 7 % 251).toByte() }
    @Volatile private var subsonicDownloadAllowed = true
    @Volatile private var subsonicNeedsPlain = false
    @Volatile private var starredOnServer = setOf<String>()
    /** Lo que entrega el servidor cuando convierte (D-146). */
    private val converted = "OggS-version-liviana".toByteArray()

    private fun json(o: JSONObject, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(o.toString())
    private fun sub(body: JSONObject.() -> Unit) =
        json(JSONObject().put("subsonic-response", JSONObject().put("status", "ok").put("version", "1.16.1").put("type", "navidrome").put("serverVersion", "0.53.0").apply(body)))

    /** El archivo con Range: 206 desde la posición pedida. */
    private fun file(r: RecordedRequest): MockResponse {
        val range = r.getHeader("Range")?.removePrefix("bytes=")
        if (range == null) return MockResponse().setHeader("Content-Type", "audio/flac").setBody(Buffer().write(audio))
        val start = range.substringBefore('-').toInt()
        val end = range.substringAfter('-').toIntOrNull() ?: (audio.size - 1)
        return MockResponse().setResponseCode(206).setHeader("Content-Type", "audio/flac")
            .setHeader("Content-Range", "bytes $start-$end/${audio.size}").setBody(Buffer().write(audio.copyOfRange(start, end + 1)))
    }

    private fun song(id: String, title: String, n: Int, artists: List<String>, extra: JSONObject.() -> Unit = {}) = JSONObject()
        .put("id", id).put("title", title).put("album", "Signos").put("albumId", "al1").put("artist", artists.joinToString(" & "))
        .put("artists", JSONArray(artists.map { JSONObject().put("name", it) })).put("track", n).put("discNumber", 1).put("duration", 200)
        .put("size", audio.size).put("suffix", "flac").put("bitRate", 900).put("path", "Soda Stereo/Signos/0$n - $title.flac")
        .put("samplingRate", 96000).put("bitDepth", 24).put("channelCount", 2).put("isrc", JSONArray().put("ARF01860000$n")).apply(extra)

    private fun jfItem(id: String, title: String, n: Int) = JSONObject().put("Id", id).put("Name", title).put("Album", "Doble Vida")
        .put("AlbumId", "jal").put("AlbumArtist", "Soda Stereo").put("Artists", JSONArray().put("Soda Stereo")).put("IndexNumber", n)
        .put("ParentIndexNumber", 1).put("ProductionYear", 1988).put("RunTimeTicks", 2_000_000_000L)
        .put("ProviderIds", JSONObject().put("MusicBrainzTrack", "mb-$id"))
        .put("MediaSources", JSONArray().put(JSONObject().put("Path", "/data/musica/Soda Stereo/Doble Vida/0$n $title.flac").put("Size", audio.size)
            .put("Container", "flac").put("MediaStreams", JSONArray().put(JSONObject().put("Type", "Audio").put("Codec", "flac")
                .put("SampleRate", 44100).put("BitDepth", 16).put("Channels", 2).put("BitRate", 1_000_000)))))

    private fun plexTrack(key: Int, title: String, n: Int, withStream: Boolean) = JSONObject().put("ratingKey", "$key").put("title", title)
        .put("grandparentTitle", "Soda Stereo").put("parentTitle", "Canción Animal").put("parentRatingKey", "500").put("index", n)
        .put("parentIndex", 1).put("parentYear", 1990).put("duration", 200_000).put("parentThumb", "/library/metadata/500/thumb/1")
        .put("Guid", JSONArray().put(JSONObject().put("id", "mbid://plex-mb-$key")))
        .put("Media", JSONArray().put(JSONObject().put("audioCodec", "flac").put("container", "flac").put("bitrate", 2000).put("audioChannels", 2)
            .put("Part", JSONArray().put(JSONObject().put("key", "/library/parts/$key/1700000000/file.flac").put("file", "/musica/0$n $title.flac")
                .put("size", audio.size).apply {
                    if (withStream) put("Stream", JSONArray().put(JSONObject().put("streamType", 2).put("samplingRate", 192000).put("bitDepth", 24).put("channels", 2)))
                }))))

    private fun plex(o: JSONObject) = json(JSONObject().put("MediaContainer", o))

    @Before fun setUp() {
        testNetwork(metered = false)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val url = request.requestUrl!!
                val path = url.encodedPath
                return when {
                    // ---------------- Subsonic / Navidrome
                    path.startsWith("/rest/") && subsonicNeedsPlain && url.queryParameter("p") == null ->
                        json(JSONObject().put("subsonic-response", JSONObject().put("status", "failed").put("error", JSONObject().put("code", 41).put("message", "token"))))
                    path.startsWith("/rest/") && url.queryParameter("u") != "ana" ->
                        json(JSONObject().put("subsonic-response", JSONObject().put("status", "failed").put("error", JSONObject().put("code", 40).put("message", "Wrong username or password"))))
                    path == "/rest/ping" -> sub {}
                    path == "/rest/getAlbumList2" -> sub {
                        put("albumList2", JSONObject().put("album", JSONArray().put(JSONObject().put("id", "al1").put("name", "Signos")
                            .put("artist", "Soda Stereo").put("year", 1986).put("coverArt", "al-al1"))))
                    }
                    path == "/rest/search3" -> sub {
                        val songs = if ((url.queryParameter("songOffset") ?: "0") == "0") listOf(
                            song("s1", "Prófugos", 1, listOf("Soda Stereo")),
                            song("s2", "Persiana Americana", 3, listOf("Soda Stereo")),
                            song("s3", "Final Caja Negra", 8, listOf("Soda Stereo", "Andrea Álvarez")) { remove("samplingRate"); remove("bitDepth") },
                        ) else emptyList()
                        put("searchResult3", JSONObject().put("song", JSONArray(songs)))
                    }
                    path == "/rest/getPlaylists" -> sub {
                        put("playlists", JSONObject().put("playlist", JSONArray().put(JSONObject().put("id", "pl1").put("name", "Para el auto")
                            .put("songCount", 2).put("changed", "2026-12-01"))))
                    }
                    path == "/rest/getPlaylist" -> sub {
                        put("playlist", JSONObject().put("id", "pl1").put("entry", JSONArray().put(song("s2", "Persiana Americana", 3, listOf("Soda Stereo")))
                            .put(song("s1", "Prófugos", 1, listOf("Soda Stereo")))))
                    }
                    path == "/rest/getCoverArt" -> MockResponse().setResponseCode(404)
                    path == "/rest/getStarred2" -> sub {
                        put("starred2", JSONObject().put("song", JSONArray(starredOnServer.map { song(it, it, 1, listOf("Soda Stereo")) })))
                    }
                    path == "/rest/star" || path == "/rest/unstar" || path == "/rest/scrobble" -> sub {}
                    path == "/rest/getMusicFolders" -> sub {
                        put("musicFolders", JSONObject().put("musicFolder", JSONArray().put(JSONObject().put("id", 1).put("name", "Música"))
                            .put(JSONObject().put("id", 2).put("name", "Audiolibros"))))
                    }
                    path == "/rest/stream" && url.queryParameter("format") == "opus" ->
                        MockResponse().setHeader("Content-Type", "audio/ogg").setBody(Buffer().write(converted))
                    path == "/rest/download" && !subsonicDownloadAllowed ->
                        json(JSONObject().put("subsonic-response", JSONObject().put("status", "failed").put("error", JSONObject().put("code", 50).put("message", "no download"))))
                    path == "/rest/download" || path == "/rest/stream" -> file(request)

                    // ---------------- Jellyfin
                    path == "/Users/AuthenticateByName" -> {
                        val body = JSONObject(request.body.readUtf8())
                        if (body.optString("Pw") != "clave") MockResponse().setResponseCode(401)
                        else json(JSONObject().put("AccessToken", "jf-token").put("User", JSONObject().put("Id", "u1").put("Name", "ana")))
                    }
                    // Jellyfin: sus rutas empiezan con mayúscula y piden el token (salvo la información pública).
                    path.matches(Regex("/[A-Z].*")) && path != "/System/Info/Public" && request.getHeader("Authorization")?.contains("Token=\"jf-token\"") != true ->
                        MockResponse().setResponseCode(401)
                    path == "/System/Info/Public" -> json(JSONObject().put("ServerName", "Casa").put("Version", "10.10.3").put("ProductName", "Jellyfin Server"))
                    path == "/Users/Me" -> json(JSONObject().put("Id", "u1"))
                    path == "/UserViews" -> json(JSONObject().put("Items", JSONArray()
                        .put(JSONObject().put("Id", "lib1").put("Name", "Música").put("CollectionType", "music"))
                        .put(JSONObject().put("Id", "lib2").put("Name", "Películas").put("CollectionType", "movies"))))
                    path == "/Items" && url.queryParameter("Filters") == "IsFavorite" ->
                        json(JSONObject().put("Items", JSONArray().put(JSONObject().put("Id", "j2"))).put("TotalRecordCount", 1))
                    path.startsWith("/Users/u1/FavoriteItems/") || path.startsWith("/Users/u1/PlayedItems/") -> json(JSONObject())
                    path == "/Audio/j1/stream.ogg" -> MockResponse().setHeader("Content-Type", "audio/ogg").setBody(Buffer().write(converted))
                    path == "/Items" && url.queryParameter("IncludeItemTypes") == "Audio" -> {
                        val start = url.queryParameter("StartIndex")!!.toInt()
                        val all = listOf(jfItem("j1", "En la Ciudad de la Furia", 1), jfItem("j2", "Corazón Delator", 2), jfItem("j3", "Lo que Sangra", 3))
                        // Páginas de 2 para probar que sigue pidiendo (el cliente pide 500, el servidor da menos).
                        json(JSONObject().put("Items", JSONArray(all.drop(start).take(2))).put("TotalRecordCount", all.size))
                    }
                    path == "/Items" && url.queryParameter("IncludeItemTypes") == "Playlist" ->
                        json(JSONObject().put("Items", JSONArray().put(JSONObject().put("Id", "jp1").put("Name", "Nocturna").put("ChildCount", 1).put("MediaType", "Audio"))))
                    path == "/Playlists/jp1/Items" -> json(JSONObject().put("Items", JSONArray().put(jfItem("j2", "Corazón Delator", 2))))
                    path.startsWith("/Items/") && path.endsWith("/Images/Primary") -> MockResponse().setResponseCode(404)
                    path.startsWith("/Audio/") && path.endsWith("/stream") -> if (url.queryParameter("static") == "true") file(request) else MockResponse().setResponseCode(400)

                    // ---------------- plex.tv y Plex Media Server
                    path == "/api/v2/pins" -> json(JSONObject().put("id", 77).put("code", "abcd"))
                    path == "/api/v2/pins/77" -> json(JSONObject().put("id", 77).put("authToken", if (pinApproved) "user-token" else JSONObject.NULL))
                    path == "/api/v2/resources" -> MockResponse().setHeader("Content-Type", "application/json").setBody(JSONArray()
                        .put(JSONObject().put("name", "Reproductor").put("provides", "client,player"))
                        .put(JSONObject().put("name", "NAS").put("provides", "server").put("clientIdentifier", "srv1").put("accessToken", "srv-token")
                            .put("connections", JSONArray()
                                .put(JSONObject().put("uri", "http://192.0.2.1:9").put("local", true).put("relay", false))
                                .put(JSONObject().put("uri", server.url("/").toString().trimEnd('/')).put("local", false).put("relay", false))))
                        .toString())
                    request.getHeader("X-Plex-Token") != "srv-token" && url.queryParameter("X-Plex-Token") != "srv-token" -> MockResponse().setResponseCode(401)
                    path == "/identity" -> plex(JSONObject().put("machineIdentifier", "srv1"))
                    path == "/" -> plex(JSONObject().put("friendlyName", "NAS de la casa").put("version", "1.41"))
                    path == "/library/sections" -> plex(JSONObject().put("Directory", JSONArray()
                        .put(JSONObject().put("key", "3").put("type", "artist").put("title", "Música"))
                        .put(JSONObject().put("key", "1").put("type", "movie").put("title", "Películas"))))
                    path == "/library/sections/3/all" -> plex(JSONObject().put("totalSize", 2).put("Metadata", JSONArray()
                        .put(plexTrack(601, "Un Millón de Años Luz", 1, false)).put(plexTrack(602, "Té para Tres", 2, false))))
                    path == "/library/metadata/601,602" || path == "/library/metadata/601%2C602" -> plex(JSONObject().put("Metadata", JSONArray()
                        .put(plexTrack(601, "Un Millón de Años Luz", 1, true)).put(plexTrack(602, "Té para Tres", 2, true))))
                    path == "/library/metadata/602" -> plex(JSONObject().put("Metadata", JSONArray().put(plexTrack(602, "Té para Tres", 2, true))))
                    path == "/playlists" -> plex(JSONObject().put("Metadata", JSONArray().put(JSONObject().put("ratingKey", "900").put("title", "Domingo")
                        .put("updatedAt", 1700).put("leafCount", 1))))
                    path == "/playlists/900/items" -> plex(JSONObject().put("Metadata", JSONArray().put(plexTrack(602, "Té para Tres", 2, false))))
                    path.startsWith("/library/parts/") -> file(request)
                    path.startsWith("/photo/") -> MockResponse().setResponseCode(404)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @Volatile private var pinApproved = false

    @After fun tearDown() = server.shutdown()

    private fun newLibrary() = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials())

    private suspend fun awaitScan(library: Library, id: Long): ScanState = withTimeout(20_000) {
        library.scans.first { it[id]?.phase == ScanState.Phase.DONE || it[id]?.phase == ScanState.Phase.ERROR }.getValue(id)
    }

    private suspend fun readAll(api: app.nimbeat.library.server.ServerApi, id: String, offset: Long): ByteArray {
        val out = ByteArrayOutputStream()
        api.fetchFrom(id, offset) { it.copyTo(out) }
        return out.toByteArray()
    }

    @Test fun subsonicSyncsTracksPlaylistsAndReadsTheOriginal() = runBlocking(Dispatchers.IO) {
        val library = newLibrary()
        val base = server.url("/").toString()
        // Clave incorrecta: se avisa y no se guarda nada.
        try { library.connectServer(SourceKind.SUBSONIC, base, "otro", "x"); fail() } catch (e: ServerAuthException) { }
        assertTrue(library.dao.sources().isEmpty())

        val id = library.connectServer(SourceKind.SUBSONIC, base, "ana", "secreta")
        val done = awaitScan(library, id)
        assertEquals(done.detail, ScanState.Phase.DONE, done.phase)
        assertEquals("Navidrome", library.dao.source(id)!!.name)
        // La clave nunca viaja: md5 con sal en cada pedido.
        val ping = requests.first { it.requestUrl!!.encodedPath == "/rest/ping" && it.requestUrl!!.queryParameter("u") == "ana" }.requestUrl!!
        assertNull(ping.queryParameter("p"))
        assertNotNull(ping.queryParameter("t")); assertNotNull(ping.queryParameter("s"))

        val inst = library.dao.sourceInstances(id).sortedBy { it.number }
        assertEquals(listOf("Prófugos", "Persiana Americana", "Final Caja Negra"), inst.map { it.title })
        assertTrue(inst.all { it.format == "FLAC" && it.albumArtist == "Soda Stereo" && it.folder == "album:al1" })
        assertEquals(96000, inst[0].sampleRate); assertEquals(24, inst[0].bitDepth)
        assertEquals("Soda Stereo; Andrea Álvarez", inst[2].artist)
        assertEquals("ARF018600001", inst[0].isrc)
        assertEquals("Soda Stereo/Signos/01 - Prófugos.flac", inst[0].path)
        assertEquals(1, library.dao.albums().first().size)

        // La playlist del servidor: solo lectura, emparejada con las canciones de la biblioteca.
        val p = library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).single()
        assertEquals("Para el auto", p.name)
        assertTrue(PlaylistOrigin.readOnly(p.origin))
        assertEquals(listOf("Persiana Americana", "Prófugos"), library.dao.playlistItemEntities(p.id).map { it.title })
        assertTrue(library.dao.playlistItemEntities(p.id).all { it.matchKey != null })

        // El original con Range; sin permiso de descarga se pide por stream (también sin convertir).
        val api = SubsonicApi(http, base, "ana", "secreta")
        assertArrayEquals(audio.copyOfRange(1000, audio.size), readAll(api, "s1", 1000))
        subsonicDownloadAllowed = false
        assertArrayEquals(audio.copyOfRange(5, audio.size), readAll(api, "s1", 5))
        val streamed = requests.last { it.requestUrl!!.encodedPath == "/rest/stream" }.requestUrl!!
        assertEquals("raw", streamed.queryParameter("format"))
        assertTrue(api.directUrl("s1")!!.contains("/rest/stream"))

        // Una segunda sincronización sin cambios no cambia nada; quitar la fuente borra todo.
        library.scan(id)
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
        library.remove(id).join()
        assertTrue(library.dao.sourceInstances(id).isEmpty())
        assertTrue(library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).isEmpty())
        assertFalse(library.servers.hasLogin(id))
    }

    /** Vuelve a sincronizar y espera a que termine esta vez (no la anterior). */
    private suspend fun rescan(library: Library, id: Long) {
        val before = library.dao.source(id)!!.lastScanAt
        library.scan(id)
        withTimeout(20_000) { while (library.dao.source(id)!!.lastScanAt == before) kotlinx.coroutines.delay(50) }
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
    }

    private fun requestsTo(path: String) = requests.filter { it.requestUrl!!.encodedPath == path }

    @Test fun subsonicStarsGoBothWaysAndPlaysCount() = runBlocking(Dispatchers.IO) {
        starredOnServer = setOf("s2")
        val library = newLibrary()
        val id = library.connectServer(SourceKind.SUBSONIC, server.url("/").toString(), "ana", "secreta")
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
        fun liked(loc: String) = library.dao.isTrackLiked(library.dao.trackOf(id, loc)!!)
        // Primera vez: lo marcado en el servidor llega aquí.
        assertTrue(liked("s2")); assertFalse(liked("s1"))

        // Me gusta aquí: estrella en el servidor al instante.
        library.setLiked(library.dao.trackOf(id, "s1")!!, true).join()
        assertEquals("s1", requestsTo("/rest/star").last().requestUrl!!.queryParameter("id"))

        // En otra app se quitó s2 (y quedó s1): al actualizar se refleja aquí.
        starredOnServer = setOf("s1")
        rescan(library, id)
        assertFalse(liked("s2")); assertTrue(liked("s1"))

        // Reproducciones: se cuentan, salvo que se apague.
        library.servers.scrobble(id, "s1")
        val scrobble = requestsTo("/rest/scrobble").single().requestUrl!!
        assertEquals("s1", scrobble.queryParameter("id")); assertEquals("true", scrobble.queryParameter("submission"))
        library.servers.setCountPlays(id, false)
        library.servers.scrobble(id, "s1")
        assertEquals(1, requestsTo("/rest/scrobble").size)

        // Sin sincronizar me gusta no se manda nada.
        library.servers.setSyncLikes(id, false)
        val stars = requestsTo("/rest/star").size + requestsTo("/rest/unstar").size
        library.setLiked(library.dao.trackOf(id, "s3")!!, true).join()
        assertEquals(stars, requestsTo("/rest/star").size + requestsTo("/rest/unstar").size)
    }

    @Test fun subsonicLibrariesPlaylistsAndConvertedQuality() = runBlocking(Dispatchers.IO) {
        val library = newLibrary()
        val base = server.url("/").toString()
        val id = library.connectServer(SourceKind.SUBSONIC, base, "ana", "secreta")
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)

        // Bibliotecas: sin Audiolibros, solo se pide la de música.
        assertEquals(listOf("Música", "Audiolibros"), library.servers.folders(id).map { it.name })
        library.servers.setExcludedFolders(id, setOf("2"))
        requests.clear()
        rescan(library, id)
        assertEquals(setOf("1"), requestsTo("/rest/search3").map { it.requestUrl!!.queryParameter("musicFolderId") }.toSet())

        // Copiar playlists apagado: se borran las copias.
        assertEquals(1, library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).size)
        library.servers.setCopyPlaylists(id, false)
        assertTrue(library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).isEmpty())

        // Con una calidad elegida suena la versión que convierte el servidor (Opus), y queda en la caché.
        library.servers.setQuality(id, false, 192); library.servers.setQuality(id, true, 192)
        val inst = library.dao.sourceInstances(id).first { it.location == "s1" }
        val pfd = library.open(android.net.Uri.parse(inst.uri))!!
        val bytes = java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
        pfd.close()
        assertArrayEquals(converted, bytes)
        val asked = requestsTo("/rest/stream").last().requestUrl!!
        assertEquals("opus", asked.queryParameter("format")); assertEquals("192", asked.queryParameter("maxBitRate"))
        val before = requestsTo("/rest/stream").size
        library.open(android.net.Uri.parse(inst.uri))!!.close()
        assertEquals(before, requestsTo("/rest/stream").size)   // la segunda vez, desde la caché

        assertEquals("ogg", app.nimbeat.library.server.Servers.extOfType("audio/ogg; codecs=opus"))
        assertEquals("mp3", app.nimbeat.library.server.Servers.extOfType("audio/mpeg"))
        assertEquals("m4a", app.nimbeat.library.server.Servers.extOfType("audio/mp4"))
    }

    @Test fun jellyfinLibrariesFavoritesAndConversion() = runBlocking(Dispatchers.IO) {
        val library = newLibrary()
        val id = library.connectServer(SourceKind.JELLYFIN, server.url("/").toString(), "ana", "clave")
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
        assertEquals(listOf("Música"), library.servers.folders(id).map { it.name })
        // El favorito del servidor llega como me gusta; uno puesto aquí va al servidor.
        assertTrue(library.dao.isTrackLiked(library.dao.trackOf(id, "j2")!!))
        library.setLiked(library.dao.trackOf(id, "j1")!!, true).join()
        assertEquals("POST", requestsTo("/Users/u1/FavoriteItems/j1").last().method)
        library.setLiked(library.dao.trackOf(id, "j1")!!, false).join()
        assertEquals("DELETE", requestsTo("/Users/u1/FavoriteItems/j1").last().method)

        val api = JellyfinApi(http, server.url("/").toString(), library.servers.clientId,
            app.nimbeat.library.server.JellyfinSession("jf-token", "u1", "ana"))
        val out = ByteArrayOutputStream()
        var type = ""
        api.fetchConverted("j1", 160) { c -> type = c.contentType; c.input.copyTo(out) }
        assertArrayEquals(converted, out.toByteArray())
        assertTrue(type.startsWith("audio/ogg"))
        val asked = requestsTo("/Audio/j1/stream.ogg").last().requestUrl!!
        assertEquals("opus", asked.queryParameter("audioCodec")); assertEquals("160000", asked.queryParameter("audioBitRate"))
        library.servers.scrobble(id, "j1")
        assertEquals("POST", requestsTo("/Users/u1/PlayedItems/j1").single().method)
    }

    @Test fun subsonicFallsBackToEncodedPasswordForLdap() = runBlocking(Dispatchers.IO) {
        subsonicNeedsPlain = true
        val info = SubsonicApi(http, server.url("/").toString(), "ana", "clé").info()
        assertEquals("Navidrome", info.product)
        val last = requests.last().requestUrl!!
        assertEquals("enc:" + "clé".toByteArray().joinToString("") { "%02x".format(it) }, last.queryParameter("p"))
    }

    @Test fun normalizesWhatPeopleType() {
        assertEquals("http://musica.casa:4533/", SubsonicApi.normalizeUrl("musica.casa:4533/app/").toString())
        assertEquals("https://jf.casa/", JellyfinApi.normalizeUrl("https://jf.casa/web/#/home.html").toString())
        assertEquals("http://10.0.0.5:32400/", PlexApi.normalizeUrl("10.0.0.5:32400/web/index.html#!/").toString())
    }

    @Test fun jellyfinLogsInPagesAndMirrorsPlaylists() = runBlocking(Dispatchers.IO) {
        val library = newLibrary()
        val base = server.url("/").toString()
        try { library.connectServer(SourceKind.JELLYFIN, base, "ana", "mala"); fail() } catch (e: ServerAuthException) { }
        val id = library.connectServer(SourceKind.JELLYFIN, base, "ana", "clave")
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
        assertEquals("Casa", library.dao.source(id)!!.name)
        val inst = library.dao.sourceInstances(id).sortedBy { it.number }
        assertEquals(3, inst.size)   // dos páginas
        assertEquals("data/musica/Soda Stereo/Doble Vida/01 En la Ciudad de la Furia.flac", inst[0].path)
        assertEquals(44100, inst[0].sampleRate); assertEquals(16, inst[0].bitDepth); assertEquals(1000, inst[0].bitrateKbps)
        assertEquals(200_000L, inst[0].durationMs)
        assertEquals("mb-j1", inst[0].mbRecording)
        assertEquals(1988, inst[0].year)
        val p = library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).single()
        assertEquals("Nocturna", p.name)
        // La clave no se guarda: solo el token.
        val auth = requests.filter { it.requestUrl!!.encodedPath == "/Items" }.map { it.getHeader("Authorization")!! }
        assertTrue(auth.all { it.contains("Token=\"jf-token\"") && it.contains("DeviceId=\"${library.servers.clientId}\"") })

        val api = JellyfinApi(http, base, "dev", app.nimbeat.library.server.JellyfinSession("jf-token", "u1", "ana"))
        assertArrayEquals(audio.copyOfRange(77, audio.size), readAll(api, "j1", 77))
        assertTrue(api.directUrl("j1")!!.endsWith("/Audio/j1/stream?static=true&api_key=jf-token"))
    }

    @Test fun plexPinServersFormatsAndPlaylists() = runBlocking(Dispatchers.IO) {
        val library = newLibrary()
        val auth = PlexAuth(http, library.servers.clientId, server.url("/").toString())
        val pin = auth.startPin()
        assertEquals("abcd", pin.code)
        assertTrue(pin.authUrl.startsWith("https://app.plex.tv/auth#?clientID="))
        assertNull(auth.checkPin(pin))
        pinApproved = true
        val token = auth.checkPin(pin)!!
        val servers = auth.servers(token)
        assertEquals(listOf("NAS"), servers.map { it.name })
        // La dirección "de la casa" no responde: se usa la siguiente.
        val uri = auth.reachable(servers.single())!!
        assertEquals(server.url("/").toString().trimEnd('/'), uri)

        val id = library.connectPlex(servers.single(), uri, "ana")
        assertEquals(ScanState.Phase.DONE, awaitScan(library, id).phase)
        assertEquals("NAS de la casa", library.dao.source(id)!!.name)
        val inst = library.dao.sourceInstances(id).sortedBy { it.number }
        assertEquals(listOf("Un Millón de Años Luz", "Té para Tres"), inst.map { it.title })
        // El listado no trae frecuencia: se completó con una sola consulta de a varios.
        assertEquals(listOf(192000, 192000), inst.map { it.sampleRate })
        assertEquals("plex-mb-601", inst[0].mbRecording)
        assertEquals(1, requests.count { it.requestUrl!!.encodedPath.startsWith("/library/metadata/601") })
        assertEquals("Domingo", library.dao.playlistsByOrigin(PlaylistOrigin.SERVER_SYNC).single().name)

        val api = PlexApi(http, uri, "srv-token", "c")
        assertArrayEquals(audio.copyOfRange(10, audio.size), readAll(api, "602", 10))   // pregunta la ruta del archivo
        assertTrue(api.directUrl("602")!!.contains("/library/parts/602/1700000000/file.flac?X-Plex-Token=srv-token"))
    }
}
