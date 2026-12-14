package app.nimbeat.library

import app.nimbeat.library.playlists.RemotePlaylist
import app.nimbeat.library.playlists.SpotifyImport
import app.nimbeat.library.playlists.TidalImport
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URLDecoder

/** Importar de Spotify y Tidal (D-55) contra servidores simulados: login PKCE, listas y canciones. */
@RunWith(RobolectricTestRunner::class)
class ServicesTest {
    private lateinit var server: MockWebServer
    private val forms = mutableListOf<String>()
    private var rateLimited = 1

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = URLDecoder.decode(request.path!!, "UTF-8")
                if (request.method == "POST") {
                    forms += request.body.readUtf8()
                    return json("""{"access_token":"A","refresh_token":"R","expires_in":3600}""")
                }
                if (request.getHeader("Authorization") != "Bearer A") return MockResponse().setResponseCode(401)
                val base = server.url("/").toString().trimEnd('/')
                return when {
                    // Spotify
                    path.startsWith("/v1/me/playlists") -> json("""{"items":[{"id":"p1","name":"Rock","tracks":{"total":2},"owner":{"display_name":"yo"}}],"next":null}""")
                    path.startsWith("/v1/playlists/p1/items") && rateLimited-- > 0 -> MockResponse().setResponseCode(429).setHeader("Retry-After", "1")
                    path.startsWith("/v1/playlists/p1/items?limit=100") -> json("""{"items":[
                        {"item":{"type":"track","name":"Puente","artists":[{"name":"Gustavo Cerati"}],"album":{"name":"Bocanada"},"duration_ms":300000,"external_ids":{"isrc":"ARX1"}}},
                        {"item":{"type":"episode","name":"Podcast"}}],"next":"$base/v1/playlists/p1/items?offset=2"}""")
                    path.startsWith("/v1/playlists/p1/items?offset=2") -> json("""{"items":[
                        {"track":{"name":"Té Para Tres","artists":[{"name":"Soda Stereo"},{"name":"Andrea Álvarez"}],"album":{"name":"Comfort"},"duration_ms":200000}}],"next":null}""")
                    path.startsWith("/v1/me/tracks") -> json("""{"items":[{"track":{"name":"Lago en el Cielo","artists":[{"name":"Cerati"}],"album":{"name":"Bocanada"},"duration_ms":1}}]}""")
                    // Tidal
                    path == "/v2/users/me" -> json("""{"data":{"id":"77","attributes":{"country":"CL"}}}""")
                    path.startsWith("/v2/playlists?") -> json("""{"data":[{"id":"t1","type":"playlists","attributes":{"name":"Mía","numberOfItems":2}}],"links":{}}""")
                    path.startsWith("/v2/userCollections/77") -> json("""{"data":[],"included":[{"id":"t2","type":"playlists","attributes":{"name":"Guardada","numberOfItems":5}}],"links":{}}""")
                    path.startsWith("/v2/playlists/t1/relationships/items") && "cursor" !in path ->
                        json("""{"data":[{"id":"10","type":"tracks"},{"id":"v","type":"videos"}],"links":{"next":"/v2/playlists/t1/relationships/items?countryCode=CL&page[cursor]=x"}}""")
                    path.startsWith("/v2/playlists/t1/relationships/items") -> json("""{"data":[{"id":"11","type":"tracks"}],"links":{}}""")
                    path.startsWith("/v2/tracks?") -> json("""{"data":[
                        {"id":"11","type":"tracks","attributes":{"title":"Crimen","isrc":"ARY","duration":"PT4M2S","version":null},
                          "relationships":{"artists":{"data":[{"id":"a1","type":"artists"}]},"albums":{"data":[{"id":"b1","type":"albums"}]}}},
                        {"id":"10","type":"tracks","attributes":{"title":"Puente","isrc":"ARX1","duration":"PT5M","version":"Live"},
                          "relationships":{"artists":{"data":[{"id":"a1","type":"artists"}]},"albums":{"data":[]}}}],
                        "included":[{"id":"a1","type":"artists","attributes":{"name":"Gustavo Cerati"}},{"id":"b1","type":"albums","attributes":{"title":"Ahí Vamos"}}]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    private fun json(s: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(s)
    private fun base() = server.url("/").toString().trimEnd('/')

    @Test fun spotify() = runBlocking {
        val creds = MemoryCredentials()
        val s = SpotifyImport(OkHttpClient(), creds, api = base() + "/v1", accounts = base())
        assertFalse(s.connected)
        s.clientId = " abc123 "
        val url = s.startLogin().toHttpUrl()
        assertEquals("abc123", url.queryParameter("client_id"))
        assertEquals("nimbeat://spotify", url.queryParameter("redirect_uri"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        s.completeLogin("nimbeat://spotify?code=C0DE&state=" + url.queryParameter("state"))
        assertTrue(s.connected)
        assertTrue(forms.single().contains("code_verifier="))
        assertFalse(forms.single().contains("secret"))

        val lists = s.playlists()
        assertEquals(listOf("Canciones que te gustan", "Rock"), lists.map { it.name })
        val tracks = s.tracks(lists[1])   // con un 429 de por medio
        assertEquals(listOf("Puente", "Té Para Tres"), tracks.map { it.title })
        assertEquals("Soda Stereo, Andrea Álvarez", tracks[1].artist)
        assertEquals("ARX1", tracks[0].isrc)
        assertEquals("Lago en el Cielo", s.tracks(lists[0]).single().title)

        s.disconnect()
        assertFalse(s.connected)
    }

    @Test fun badStateIsRejected() {
        val s = SpotifyImport(OkHttpClient(), MemoryCredentials(), api = base(), accounts = base())
        s.clientId = "abc"
        s.startLogin()
        assertTrue(runCatching { runBlocking { s.completeLogin("nimbeat://spotify?code=x&state=otro") } }.isFailure)
        assertFalse(s.connected)
    }

    @Test fun tidal() = runBlocking {
        val creds = MemoryCredentials()
        val t = TidalImport(OkHttpClient(), creds, api = base() + "/v2", login = base() + "/authorize", token = base() + "/token")
        t.clientId = "tid"
        val url = t.startLogin().toHttpUrl()
        t.completeLogin("nimbeat://tidal?code=c&state=" + url.queryParameter("state"))
        val lists = t.playlists()
        assertEquals(listOf("Mía", "Guardada"), lists.map { it.name })
        val tracks = t.tracks(RemotePlaylist("t1", "Mía", 2))
        assertEquals(listOf("Puente (Live)", "Crimen"), tracks.map { it.title })   // orden de la playlist; sin el video
        assertEquals("Gustavo Cerati", tracks[1].artist); assertEquals("Ahí Vamos", tracks[1].album)
        assertEquals(242_000, tracks[1].durationMs)
        assertEquals(300_000, TidalImport.isoDuration("PT5M"))
    }
}
