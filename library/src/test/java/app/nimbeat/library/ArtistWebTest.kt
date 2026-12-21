package app.nimbeat.library

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URLDecoder

/** Imagen de artistas en internet (D-129) contra MusicBrainz, fanart.tv y Wikidata simulados. */
@RunWith(RobolectricTestRunner::class)
class ArtistWebTest {
    private lateinit var server: MockWebServer
    private val requests = mutableListOf<String>()
    /** Cuántas veces más responder 503 a la búsqueda de artistas (MusicBrainz saturado). */
    private var busy = 0
    private val photo = byteArrayOf(1, 2, 3, 4)
    private val fanartPhoto = byteArrayOf(9, 9, 9)

    // Dos "Nirvana": el de 1987 (Seattle) y el de 1965 (Reino Unido). Solo el primero tiene "Lithium".
    private val seattle = "5b11f4ce-a62d-471e-81fc-a69a8278c7da"
    private val uk = "9282c8b4-ca0b-4c6b-b7e3-4f7762dfc4d6"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = URLDecoder.decode(request.path!!, "UTF-8")
                synchronized(requests) { requests += path }
                return when {
                    path.startsWith("/ws/2/artist?") && busy > 0 -> { busy--; MockResponse().setResponseCode(503).setHeader("Retry-After", "1") }
                    path.startsWith("/ws/2/recording/rec-lithium") -> json("""{"title":"Lithium","artist-credit":[
                        {"name":"Nirvana","artist":{"id":"$seattle","name":"Nirvana","sort-name":"Nirvana"}}]}""")
                    path.startsWith("/ws/2/artist?") -> json("""{"artists":[
                        {"id":"$uk","name":"Nirvana","sort-name":"Nirvana","score":100},
                        {"id":"$seattle","name":"Nirvana","sort-name":"Nirvana","score":100},
                        {"id":"x","name":"Nirvana Tribute","score":60}]}""")
                    path.startsWith("/ws/2/recording?") && "arid:$seattle" in path -> json("""{"recordings":[
                        {"title":"Lithium","releases":[{"title":"Nevermind"}]}]}""")
                    path.startsWith("/ws/2/recording?") -> json("""{"recordings":[{"title":"Rainbow Chaser","releases":[{"title":"x"}]}]}""")
                    path.startsWith("/ws/2/artist/$seattle") -> json("""{"relations":[
                        {"type":"official homepage","url":{"resource":"https://example.com"}},
                        {"type":"wikidata","url":{"resource":"https://www.wikidata.org/wiki/Q11649"}}]}""")
                    path == "/wiki/Special:EntityData/Q11649.json" -> json("""{"entities":{"Q11649":{"claims":{"P18":[
                        {"mainsnak":{"datavalue":{"value":"Nirvana around 1992.jpg"}}}]}}}}""")
                    path.startsWith("/wiki/Special:FilePath/Nirvana around 1992.jpg") -> MockResponse().setBody(Buffer().write(photo))
                    path.startsWith("/v3/music/$seattle") -> json("""{"artistthumb":[{"url":"${server.url("/thumb.jpg")}","likes":"3"}]}""")
                    path == "/thumb.jpg" -> MockResponse().setBody(Buffer().write(fanartPhoto))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    private fun json(s: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(s)

    private fun web(): ArtistWeb {
        val base = server.url("/").toString().trimEnd('/')
        return ArtistWeb(OkHttpClient(), "Nimbeat/test", base, base, base, base, mbInterval = 0, retryBaseMs = 10, retries = 3)
    }

    @Test fun busyMusicBrainzIsRetried() = runBlocking {
        busy = 2
        val r = web().find("Nirvana", listOf("Lithium"), fanartKey = null)
        assertEquals(seattle, r.mbid)
        assertEquals(3, requests.count { it.startsWith("/ws/2/artist?") })
    }

    @Test fun stillBusyAfterRetriesIsReported() {
        busy = 10
        val e = runCatching { runBlocking { web().find("Nirvana", listOf("Lithium"), fanartKey = null) } }.exceptionOrNull()
        assertTrue(e is ArtistWeb.Busy)
        assertEquals(4, requests.count { it.startsWith("/ws/2/artist?") })   // 1 + 3 reintentos
    }

    @Test fun recordingIdFromTagsGivesTheExactArtist() = runBlocking {
        val r = web().find("Nirvana", listOf("Lithium"), fanartKey = null, recordings = listOf("rec-lithium"))
        assertEquals(seattle, r.mbid)
        assertTrue(requests.none { it.startsWith("/ws/2/artist?") })   // sin buscar por nombre
    }

    @Test fun verifiesWithASongAndUsesWikidata() = runBlocking {
        val r = web().find("Nirvana", listOf("Lithium", "In Bloom"), fanartKey = null)
        assertEquals(seattle, r.mbid)
        assertArrayEquals(photo, r.image)
        // El de Reino Unido se descartó: ninguna de sus grabaciones se llama como una canción de la biblioteca.
        assertTrue(requests.any { "arid:$uk" in it })
        assertTrue(requests.none { it.startsWith("/ws/2/artist/$uk") })
    }

    @Test fun homonymWithoutMatchingSongIsRejected() = runBlocking {
        val r = web().find("Nirvana", listOf("Una canción que no existe"), fanartKey = null)
        assertNull(r.mbid)
        assertNull(r.image)
    }

    @Test fun fanartFirstWhenThereIsAKey() = runBlocking {
        val r = web().find("Nirvana", listOf("lithium"), fanartKey = "clave-de-prueba")
        assertEquals(seattle, r.mbid)
        assertArrayEquals(fanartPhoto, r.image)
        assertTrue(requests.any { it.startsWith("/v3/music/$seattle") && "api_key=clave-de-prueba" in it })
        assertTrue(requests.none { it.startsWith("/wiki/") })
    }

    @Test fun sendsUserAgentAndRespectsRateLimit() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val slow = ArtistWeb(OkHttpClient(), "Nimbeat/test", base, base, base, base, mbInterval = 300)
        val t0 = System.currentTimeMillis()
        slow.find("Nirvana", listOf("Lithium"), "k")   // búsqueda + 2 verificaciones = 3 consultas a MusicBrainz
        assertTrue(System.currentTimeMillis() - t0 >= 600)
        assertEquals("Nimbeat/test", server.takeRequest().getHeader("User-Agent"))
    }
}
