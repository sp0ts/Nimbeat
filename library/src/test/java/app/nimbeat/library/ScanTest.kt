package app.nimbeat.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.LibraryDatabase
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Escaneo, agrupación en canciones, álbumes y artistas, y búsqueda, con una fuente simulada en memoria. */
@RunWith(RobolectricTestRunner::class)
class ScanTest {
    private lateinit var db: LibraryDatabase
    private lateinit var scanner: Scanner
    private val dao get() = db.dao()

    /** Fuente en memoria: ruta → (revisión, bytes). Cuenta las lecturas para comprobar el escaneo incremental. */
    private class FakeSource : LibrarySource {
        val files = LinkedHashMap<String, Pair<String, ByteArray>>()
        var opened = 0
        override val concurrency = 3
        override suspend fun list(onFound: (Int) -> Unit) = Listing(
            files.map { (path, f) -> SourceFile("id:$path", "fake:$path", path, f.second.size.toLong(), f.first) }, emptyList())
        override suspend fun <T> open(file: SourceFile, block: suspend (RangeReader) -> T): T {
            opened++
            val data = files.getValue(file.path).second
            return block(RangeReader(data.size.toLong()) { off, len -> data.copyOfRange(off.toInt(), (off + len).toInt()) })
        }
        override suspend fun image(file: SourceFile, max: Int): ByteArray? = null
    }

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        scanner = Scanner(db, ArtStore(context))
    }

    @After fun tearDown() = db.close()

    private fun source(): Long = dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "prueba", root = "x"))

    private fun scan(id: Long, src: FakeSource): ScanState {
        var last: ScanState? = null
        runBlocking { scanner.scan(id, src) { last = it } }
        return last!!
    }

    @Test fun albumsArtistsAndCompilations() = runBlocking {
        val id = source()
        val src = FakeSource()
        src.files["Soda Stereo/Canción Animal/01.flac"] = "1" to flac("TITLE=(En) El Séptimo Día", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=1", "DATE=1990")
        src.files["Soda Stereo/Canción Animal/02.flac"] = "1" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2")
        src.files["Soda Stereo/Canción Animal/03.flac"] = "1" to flac("TITLE=Té Para Tres (feat. Andrea Álvarez)", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=3")
        // Recopilación sin artista del álbum: un solo álbum de "Varios artistas"
        src.files["Recopilados/Rock 90/01.flac"] = "1" to flac("TITLE=A", "ARTIST=Uno", "ALBUM=Rock 90")
        src.files["Recopilados/Rock 90/02.flac"] = "1" to flac("TITLE=B", "ARTIST=Dos; Tres", "ALBUM=Rock 90")
        // Sin etiquetas: los datos salen de la ruta
        src.files["Charly García/Clics Modernos/04 - Nos Siguen Pegando Abajo.flac"] = "1" to ByteArray(3000) { 7 }
        val st = scan(id, src)
        assertEquals(ScanState.Phase.DONE, st.phase)
        assertEquals(6, st.total)

        val albums = dao.albums().first()
        assertEquals(listOf("Charly García", "Soda Stereo", "Varios artistas"), albums.map { it.artist })
        assertEquals(listOf(1, 3, 2), albums.map { it.tracks })
        assertEquals(1990, albums[1].year)

        val tracks = dao.albumTracks(albums[1].id).first()
        assertEquals(listOf(1, 2, 3), tracks.map { it.number })
        assertEquals("Soda Stereo; Andrea Álvarez", tracks[2].artist)

        val charly = dao.albumTracks(albums[0].id).first().single()
        assertEquals("Nos Siguen Pegando Abajo", charly.title)
        assertEquals(4, charly.number)

        // Artistas del álbum (D-56): sin invitados; todos los artistas: con invitados y los de la recopilación
        assertEquals(listOf("Charly García", "Soda Stereo", "Varios artistas"), dao.artists(all = false).first().map { it.name })
        val all = dao.artists(all = true).first().map { it.name }
        assertTrue(all.containsAll(listOf("Andrea Álvarez", "Uno", "Dos", "Tres")))
        val andrea = dao.artists(all = true).first().first { it.name == "Andrea Álvarez" }
        assertEquals(listOf("Canción Animal"), dao.appearsOn(andrea.id).first().map { it.title })
        assertEquals(0, dao.albumsBy(andrea.id).first().size)

        // Búsqueda sin tildes y por prefijos
        assertEquals(listOf("Té Para Tres (feat. Andrea Álvarez)"), dao.search(Library.ftsQuery("te para")).first().map { it.title })
        assertEquals(3, dao.search(Library.ftsQuery("cancion anim")).first().size)
    }

    @Test fun sameSongInTwoSourcesIsOneTrack() = runBlocking {
        val a = source()
        val b = source()
        val fa = FakeSource().apply { files["X/Y/01.flac"] = "1" to flac("TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco", "TRACKNUMBER=1") }
        val fb = FakeSource().apply { files["otra/ruta/1.flac"] = "9" to flac("TITLE=cancion", "ARTIST=GRUPO", "ALBUM=Disco", "TRACKNUMBER=1", seconds = 201) }
        scan(a, fa)
        scan(b, fb)
        val tracks = dao.allTracks().first()
        assertEquals(1, tracks.size)
        assertEquals(2, dao.instancesOf(tracks[0].id).size)
        assertEquals(1, dao.albums().first().size)
        // Más de 2 s de diferencia: otra grabación
        fb.files["otra/ruta/2.flac"] = "1" to flac("TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco", seconds = 260)
        scan(b, fb)
        assertEquals(2, dao.allTracks().first().size)
    }

    @Test fun incrementalRescan() = runBlocking {
        val id = source()
        val src = FakeSource()
        src.files["A/B/01.flac"] = "1" to flac("TITLE=Uno", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=1")
        src.files["A/B/02.flac"] = "1" to flac("TITLE=Dos", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=2")
        src.files["A/C/01.flac"] = "1" to flac("TITLE=Tres", "ARTIST=A", "ALBUM=C", "TRACKNUMBER=1")
        scan(id, src)
        assertEquals(3, src.opened)

        // Sin cambios: no se lee nada
        val st = scan(id, src)
        assertEquals(3, src.opened)
        assertEquals(0, st.total)

        // Un archivo cambió (otra revisión) y otro se borró: se lee solo el cambiado y el álbum vacío desaparece
        src.files["A/B/02.flac"] = "2" to flac("TITLE=Dos (remaster)", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=2", "DATE=2020")
        src.files.remove("A/C/01.flac")
        scan(id, src)
        assertEquals(4, src.opened)
        val albums = dao.albums().first()
        assertEquals(listOf("B"), albums.map { it.title })
        assertEquals(listOf("Uno", "Dos (remaster)"), dao.albumTracks(albums[0].id).first().map { it.title })
        assertEquals(2020, albums[0].year)
        assertEquals(2, dao.allTracks().first().size)
    }

    /** D-122: por carpetas los nombres salen de la ruta; cambiar de modo solo reagrupa (no lee archivos). */
    @Test fun organizeByFoldersRegroupsWithoutReading() = runBlocking {
        val id = source()
        val src = FakeSource()
        // Etiquetas "desordenadas": un invitado como artista y el álbum escrito distinto en una pista
        src.files["Cerati/Bocanada/01 - Tabú.flac"] = "1" to flac("TITLE=Tabu", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=1", "DATE=1999")
        src.files["Cerati/Bocanada/02 - Engaña.flac"] = "1" to flac("TITLE=Engaña", "ARTIST=Cerati & Invitado", "ALBUM=Bocanada (Remaster)", "TRACKNUMBER=2")
        scan(id, src)
        assertEquals(2, dao.albums().first().size)   // por etiquetas: dos álbumes
        val opened = src.opened

        dao.setOrganizeBy(id, app.nimbeat.library.db.Organize.FOLDERS)
        Librarian.regroup(db, listOf(id)) { true }
        assertEquals(opened, src.opened)   // no se leyó nada
        val albums = dao.albums().first()
        assertEquals(listOf("Bocanada"), albums.map { it.title })
        assertEquals("Cerati", albums[0].artist)
        assertEquals(1999, albums[0].year)
        assertEquals(listOf("Tabú", "Engaña"), dao.albumTracks(albums[0].id).first().map { it.title })
        // Las etiquetas siguen guardadas: volver a etiquetas deja todo como antes
        dao.setOrganizeBy(id, app.nimbeat.library.db.Organize.TAGS)
        Librarian.regroup(db, listOf(id)) { true }
        assertEquals(2, dao.albums().first().size)
        assertEquals(listOf("Tabu", "Engaña").sorted(), dao.allTracks().first().map { it.title }.sorted())
    }

    /** Por carpetas, lo nuevo aparece antes de leer etiquetas; la lectura completa duración y calidad sin cambiar nombres. */
    @Test fun foldersModeScan() = runBlocking {
        val id = dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "p", root = "x", organizeBy = app.nimbeat.library.db.Organize.FOLDERS))
        val src = FakeSource()
        src.files["Soda Stereo/Signos/03 - Prófugos.flac"] = "1" to flac("TITLE=Profugos", "ARTIST=Soda", "ALBUM=Signos (1986)", "TRACKNUMBER=3", seconds = 250)
        val seen = mutableListOf<ScanState>()
        runBlocking { scanner.scan(id, src) { seen += it } }
        assert(seen.any { it.detail.startsWith("La biblioteca ya está armada") })
        val t = dao.allTracks().first().single()
        assertEquals("Prófugos", t.title)
        assertEquals("Soda Stereo", t.albumArtist)
        assertEquals(3, t.number)
        assertEquals(250_000L, t.durationMs)
        // Leída: tiene su revisión real (no se vuelve a leer)
        assertEquals(0, scan(id, src).total)
    }

    /** D-122 "Canciones repetidas: mostrar todas": cada copia es su propia canción. */
    @Test fun showAllDuplicates() = runBlocking {
        val a = source()
        val b = source()
        scan(a, FakeSource().apply { files["X/Y/01.flac"] = "1" to flac("TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco", "TRACKNUMBER=1") })
        scan(b, FakeSource().apply { files["Z/1.flac"] = "1" to flac("TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco", "TRACKNUMBER=1") })
        assertEquals(1, dao.allTracks().first().size)
        Librarian.regroup(db, listOf(a, b)) { false }
        assertEquals(2, dao.allTracks().first().size)
        assertEquals(1, dao.albums().first().size)
        Librarian.regroup(db, listOf(a, b)) { true }
        assertEquals(1, dao.allTracks().first().size)
    }

    /** Filtro por fuente y búsqueda agrupada de artistas y álbumes. */
    @Test fun sourceFilterAndGroupedSearch() = runBlocking {
        val a = source()
        val b = source()
        scan(a, FakeSource().apply { files["S/C/01.flac"] = "1" to flac("TITLE=Té para tres", "ARTIST=Soda Stereo", "ALBUM=Canción Animal") })
        scan(b, FakeSource().apply { files["G/B/01.flac"] = "1" to flac("TITLE=Tabú", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada") })
        assertEquals(listOf("Canción Animal"), dao.albumsIn(a).first().map { it.title })
        assertEquals(2, dao.albumsIn(0).first().size)
        assertEquals(listOf("Gustavo Cerati"), dao.artistsIn(false, b).first().map { it.name })
        assertEquals(listOf("Gustavo Cerati"), dao.searchArtists(Library.likePattern("cerati")).first().map { it.name })
        assertEquals(listOf("Canción Animal"), dao.searchAlbums(Library.likePattern("cancion")).first().map { it.title })
        assertEquals(listOf("Té para tres"), dao.songsIn(a).first().map { it.title })
        assert(dao.songsIn(a).first().single().available)   // en el teléfono
    }
}
