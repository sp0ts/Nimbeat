package app.nimbeat.library

import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.CsvPlaylists
import app.nimbeat.library.playlists.ImportedPlaylist
import app.nimbeat.library.playlists.Match
import app.nimbeat.library.playlists.PlaylistFiles
import app.nimbeat.library.playlists.PlaylistMatcher
import app.nimbeat.library.playlists.Playlists
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Playlists (fase 6): lectura de M3U/PLS/CSV, emparejamiento D-52 y edición. */
@RunWith(RobolectricTestRunner::class)
class PlaylistsTest {
    private class Fake(val files: Map<String, ByteArray>) : LibrarySource {
        override val concurrency = 1
        override suspend fun list(onFound: (Int) -> Unit) =
            Listing(files.map { (p, d) -> SourceFile("id:$p", "content://x/$p", p, d.size.toLong(), "1") }, emptyList())
        override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
            val d = files.getValue(file.path)
            return block(RangeReader(d.size.toLong()) { o, l -> d.copyOfRange(o.toInt(), (o + l).toInt()) })
        }
        override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
    }

    private lateinit var library: Library

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        library = Library(ApplicationProvider.getApplicationContext(), "clave", MemoryCredentials())
        val id = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Música", root = "content://x"))
        Scanner(library.db, ArtStore(ApplicationProvider.getApplicationContext())).scan(id, Fake(mapOf(
            "Soda Stereo/Canción Animal/01 - Un Millón de Años Luz.flac" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo",
                "ALBUM=Canción Animal", "ISRC=ARF019000123", seconds = 300),
            "Soda Stereo/Canción Animal/02 - De Música Ligera.flac" to flac("TITLE=De Música Ligera", "ARTIST=Soda Stereo",
                "ALBUM=Canción Animal", "MUSICBRAINZ_TRACKID=aaaaaaaa-0000-0000-0000-000000000001", seconds = 213),
            "Soda Stereo/Comfort y Música para Volar/01 - De Música Ligera.flac" to flac("TITLE=De Música Ligera", "ARTIST=Soda Stereo",
                "ALBUM=Comfort y Música para Volar", seconds = 260),
            "Cerati/Bocanada/03 - Puente.flac" to flac("TITLE=Puente", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", seconds = 300),
            "Cerati/Siempre es Hoy/01 - Puente.flac" to flac("TITLE=Otra", "ARTIST=Gustavo Cerati", "ALBUM=Siempre es Hoy", seconds = 100),
        ))) {}
    }

    @After fun tearDown() = library.db.close()

    private fun matcher() = PlaylistMatcher(library.dao)
    private fun titleOf(f: PlaylistMatcher.Found?) = f?.let { it.track.title + " / " + it.track.album }

    @Test fun matchingOrder() = runBlocking(Dispatchers.IO) {
        val m = matcher()
        // MBID e ISRC, aunque el texto no coincida
        assertEquals(Match.MBID, m.match(Candidate("x", "y", mbRecording = "AAAAAAAA-0000-0000-0000-000000000001"))?.by)
        assertEquals("Un Millón de Años Luz / Canción Animal", titleOf(m.match(Candidate("x", "y", isrc = "AR-F01-90-00123"))))
        // Ruta de un M3U de Windows: el nombre se repite en dos álbumes; decide la carpeta
        val p = m.match(Candidate("", "", path = "D:\\Musica\\Soda Stereo\\Comfort y Música para Volar\\01 - De Música Ligera.flac"))
        assertEquals(Match.PATH, p?.by); assertEquals("De Música Ligera / Comfort y Música para Volar", titleOf(p))
        // Mismo nombre de archivo sin carpeta que ayude: no adivina por la ruta, decide por título (Puente)
        assertEquals("Puente / Bocanada", titleOf(m.match(Candidate("Puente", "Gustavo Cerati", path = "x/01 - Puente.flac"))))
        // Datos: sin tildes, "Remastered" y varios artistas; la duración elige la versión
        val d = m.match(Candidate("De Musica Ligera - Remastered 2007", "Soda Stereo, Otro", durationMs = 259_000))
        assertEquals(Match.DATA, d?.by); assertEquals("De Música Ligera / Comfort y Música para Volar", titleOf(d))
        // El álbum también elige
        assertEquals("De Música Ligera / Canción Animal", titleOf(m.match(Candidate("De música ligera", "SODA STEREO", album = "Canción Animal"))))
        // Lo que no está
        assertNull(m.match(Candidate("Persiana Americana", "Soda Stereo")))
    }

    @Test fun filesAreParsed() {
        val m3u = PlaylistFiles.parse("Viaje.m3u8", "#EXTM3U\n#PLAYLIST:De viaje\n#EXTINF:300,Soda Stereo - Un Millón de Años Luz\n" +
            "../Soda Stereo/Canción Animal/01 - Un Millón de Años Luz.flac\nhttp://radio.example/stream\nCerati\\Bocanada\\03 - Puente.flac\n").single()
        assertEquals("De viaje", m3u.name)
        assertEquals(2, m3u.items.size)
        assertEquals("Soda Stereo", m3u.items[0].artist); assertEquals(300_000, m3u.items[0].durationMs)
        assertEquals("Puente", m3u.items[1].title); assertEquals("Bocanada", m3u.items[1].album)

        val pls = PlaylistFiles.parse("x.pls", "[playlist]\nFile1=a/b/02 - Uno.mp3\nTitle1=Banda - Uno\nLength1=200\nNumberOfEntries=1\n").single()
        assertEquals(Candidate("Uno", "Banda", "b", 200_000, path = "a/b/02 - Uno.mp3"), pls.items.single())

        // Exportify (Spotify): comillas, comas dentro de un campo y duración en ms
        val exportify = CsvPlaylists.parse("Favoritas", "\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Album Name\",\"Duration (ms)\",\"ISRC\"\n" +
            "\"spotify:track:1\",\"Puente\",\"Gustavo Cerati\",\"Bocanada\",\"300000\",\"ARX\"\n" +
            "\"spotify:track:2\",\"Té Para Tres, en vivo\",\"Soda Stereo, Andrea Álvarez\",\"Comfort\",\"200000\",\"\"\n").single()
        assertEquals("Favoritas", exportify.name)
        assertEquals(Candidate("Té Para Tres, en vivo", "Soda Stereo, Andrea Álvarez", "Comfort", 200_000, ""), exportify.items[1])
        // TuneMyMusic: punto y coma, varias playlists en un archivo y duración "m:ss"
        val tmm = CsvPlaylists.parse("x", "Track name;Artist name;Album;Playlist name;Duration\nA;B;C;Uno;3:05\nD;E;F;Dos;\n")
        assertEquals(listOf("Uno", "Dos"), tmm.map { it.name })
        assertEquals(185_000, tmm[0].items[0].durationMs)
        // Codificación de M3U viejos de Windows
        assertEquals("Canción", Playlists.decode("Canción".toByteArray(charset("windows-1252"))))
    }

    @Test fun importEditAndRematch() = runBlocking(Dispatchers.IO) {
        val pl = library.playlists
        val (id, matched) = pl.save(ImportedPlaylist("Mix", listOf(
            Candidate("Puente", "Gustavo Cerati"),
            Candidate("Persiana Americana", "Soda Stereo"),
            Candidate("Un Millón de Años Luz", "Soda Stereo"),
        ), ref = "spotify-123"), PlaylistOrigin.SPOTIFY)
        assertEquals(2, matched)
        var items = pl.items(id).first()
        assertEquals(listOf("Puente", "Persiana Americana", "Un Millón de Años Luz"), items.map { it.title })
        assertNull(items[1].trackId)
        assertEquals(1, pl.all().first().single().unmatched)

        // Vincular a mano, reordenar, quitar
        val luz = items[2].trackId!!
        pl.link(items[1].id, luz).join()
        pl.move(id, 2, 0).join()
        items = pl.items(id).first()
        assertEquals(listOf("Un Millón de Años Luz", "Puente", "Persiana Americana"), items.map { it.title })
        assertEquals(Match.MANUAL, items[2].matchedBy); assertEquals(luz, items[2].trackId)
        pl.remove(items[1].id).join()
        assertEquals(2, pl.items(id).first().size)

        // Volver a importar la misma playlist: se reemplaza y el vínculo a mano se conserva
        val (again, _) = pl.save(ImportedPlaylist("Mix 2", listOf(Candidate("Persiana Americana", "Soda Stereo"), Candidate("Nueva", "X")),
            ref = "spotify-123"), PlaylistOrigin.SPOTIFY)
        assertEquals(id, again)
        items = pl.items(id).first()
        assertEquals("Mix 2", pl.all().first().single().name)
        assertEquals(luz, items[0].trackId)

        // Agregar desde la biblioteca y crear con canciones
        val puente = library.dao.tracksByKey("gustavo cerati|puente").first().id
        val nueva = pl.create("Mías", listOf(puente))
        assertEquals(listOf(puente), pl.items(nueva).first().map { it.trackId })

        // "Nueva" aparece en la biblioteca: el reintento la empareja
        val unmatched = pl.items(id).first().single { it.title == "Nueva" }
        assertNull(unmatched.trackId)
        library.dao.updateTrack(library.dao.track(puente)!!.copy(matchKey = "x|nueva"))
        pl.rematch().join()
        assertTrue(pl.items(id).first().single { it.title == "Nueva" }.trackId != null)
    }

    @Test fun phoneCopyOrQuality() = runBlocking(Dispatchers.IO) {
        assertEquals(false, library.preferQuality)
        library.preferQuality = true
        assertEquals(true, library.preferQuality)
    }
}
