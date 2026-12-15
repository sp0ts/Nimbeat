package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.LyricsSource
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.lyrics.Lrc
import app.nimbeat.library.lyrics.LyricsRequest
import app.nimbeat.library.lyrics.LyricsState
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.AudioTagReader
import app.nimbeat.library.tags.Id3
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.first
import java.util.concurrent.atomic.AtomicInteger

/** Letras (D-133): formato LRC, letras incrustadas y el orden de búsqueda con LRCLIB simulado. */
@RunWith(RobolectricTestRunner::class)
class LyricsTest {
    private lateinit var server: MockWebServer
    private val lrclibCalls = AtomicInteger()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                lrclibCalls.incrementAndGet()
                val found = JSONObject().put("id", 99).put("artistName", "Soda Stereo").put("trackName", "Persiana Americana")
                    .put("albumName", "Signos").put("duration", 200.0).put("instrumental", false)
                    .put("plainLyrics", "Jugábamos a algo\nY se cerró la persiana").put("syncedLyrics", "[00:10.00]Jugábamos a algo\n[00:14.50]Y se cerró la persiana")
                return when {
                    url.encodedPath.endsWith("/get") && url.queryParameter("track_name") == "Persiana Americana" -> MockResponse().setBody(found.toString())
                    url.encodedPath.endsWith("/get") -> MockResponse().setResponseCode(404)
                    url.encodedPath.endsWith("/search") -> MockResponse().setBody(JSONArray().put(found).put(JSONObject(found.toString()).put("id", 100).put("syncedLyrics", JSONObject.NULL)).toString())
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    @Test fun lrcFormat() {
        val l = Lrc.parse("[ar:Soda Stereo]\n[offset:500]\n[00:01.00][00:20.00]Coro\n[00:05.5]<00:05.50>Una <00:06.00>línea\n\n")
        assertTrue(l.synced)
        assertEquals(listOf(500L, 5000L, 19500L), l.lines.map { it.timeMs })   // el offset adelanta medio segundo
        assertEquals("Una línea", l.lines[1].text)
        assertEquals(-1, l.lineAt(100))
        assertEquals(1, l.lineAt(10_000))
        assertEquals(2, l.lineAt(60_000))
        val plain = Lrc.parse("\n\nPrimera\n\nSegunda\n")
        assertFalse(plain.synced)
        assertEquals(listOf("Primera", "", "Segunda"), plain.lines.map { it.text })
        assertEquals("[01:02.34]Hola", Lrc.format(listOf(app.nimbeat.library.lyrics.LyricLine(62_340, "Hola"))))
    }

    @Test fun embeddedLyricsFromTags() = runBlocking {
        // FLAC: la sincronizada gana a la sin tiempos aunque venga después
        val bytes = flac("TITLE=x", "UNSYNCEDLYRICS=Hola\nChau", "LYRICS=[00:01.00]Hola\n[00:02.50]Chau")
        val tags = AudioTagReader.read(RangeReader(bytes.size.toLong()) { o, l -> bytes.copyOfRange(o.toInt(), (o + l).toInt()) }, false)!!.tags
        assertEquals("[00:01.00]Hola\n[00:02.50]Chau", tags.lyrics)

        // ID3 SYLT (tiempos en ms) pasa a LRC
        val sylt = ByteArrayOutputStream().apply {
            write(3); write("spa".toByteArray()); write(2); write(1); write(0)
            fun entry(text: String, ms: Int) { write(text.toByteArray()); write(0); write(ms ushr 24); write(ms ushr 16 and 0xFF); write(ms ushr 8 and 0xFF); write(ms and 0xFF) }
            entry("Hola", 1000); entry("Chau", 62_500)
        }.toByteArray()
        assertEquals("[00:01.00]Hola\n[01:02.50]Chau", Id3.sylt(sylt))
    }

    @Test fun searchOrderSaveRemoveAndOwn() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = Library(context, "clave", MemoryCredentials(), lrclibBase = server.url("/api/").toString())
        try {
            val phone = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://x"))
            val files = mapOf(
                "a" to flac("TITLE=Persiana Americana", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=3"),
                "b" to flac("TITLE=Prófugos", "ARTIST=Soda Stereo", "ALBUM=Signos", "TRACKNUMBER=1", "LYRICS=Huimos sin saber"),
            )
            Scanner(library.db, ArtStore(context)).scan(phone, object : LibrarySource {
                override val concurrency = 1
                override suspend fun list(onFound: (Int) -> Unit) = Listing(files.map { (id, b) ->
                    SourceFile(id, "fake://$id", "Soda Stereo/Signos/$id.flac", b.size.toLong(), "1") }, emptyList())
                override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
                    val b = files.getValue(file.location)
                    return block(RangeReader(b.size.toLong()) { o, l -> b.copyOfRange(o.toInt(), (o + l).toInt()) })
                }
                override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
            }) {}
            val tracks = library.dao.allTracks().first()
            fun req(title: String) = tracks.first { it.title == title }.let { t ->
                LyricsRequest(t.id, "fake://x", t.title, t.artist, t.album, 200_000, phone, if (title == "Prófugos") "b" else "a")
            }
            val lyrics = library.lyrics

            // Sin letra en el archivo: LRCLIB, sincronizada, y queda guardada
            val first = lyrics.load(req("Persiana Americana"))
            assertTrue(first is LyricsState.Shown)
            first as LyricsState.Shown
            assertEquals(LyricsSource.LRCLIB, first.source)
            assertTrue(first.text.synced)
            val calls = lrclibCalls.get()
            assertTrue(lyrics.load(req("Persiana Americana")) is LyricsState.Shown)
            assertEquals("la segunda vez sale de la base, sin pedir a LRCLIB", calls, lrclibCalls.get())

            // Quitarla: no se vuelve a buscar sola. Buscar de nuevo la trae otra vez.
            lyrics.remove(req("Persiana Americana"))
            assertEquals(LyricsState.Removed, lyrics.load(req("Persiana Americana")))
            assertTrue(lyrics.reset(req("Persiana Americana")) is LyricsState.Shown)

            // La propia gana y guarda el desfase
            lyrics.saveOwn(req("Persiana Americana"), "[00:01.00]Mía")
            lyrics.setOffset(req("Persiana Americana"), 300)
            val own = lyrics.load(req("Persiana Americana")) as LyricsState.Shown
            assertEquals(LyricsSource.USER, own.source)
            assertEquals(300L, own.offsetMs)

            // Con internet apagado y sin letra en ningún lado: falta, sin pedir nada
            lyrics.online = false
            val before = lrclibCalls.get()
            val missing = lyrics.load(LyricsRequest(null, "fake://otra", "Otra", "Nadie", "", 1000))
            assertEquals(LyricsState.Missing(searchedOnline = false), missing)
            assertEquals(before, lrclibCalls.get())
            lyrics.online = true

            // Buscar a mano: las sincronizadas primero
            val found = lyrics.search("soda persiana")
            assertEquals(listOf(99L, 100L), found.map { it.id })
        } finally {
            library.db.close()
        }
    }
}
