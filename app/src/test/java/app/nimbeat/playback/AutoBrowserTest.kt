package app.nimbeat.playback

import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.ArtStore
import app.nimbeat.library.Library
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException

/** Android Auto (D-136): el árbol que ve el auto, la cola que arma cada toque o pedido por voz y las portadas. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es", application = android.app.Application::class)
class AutoBrowserTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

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

    private fun flac(vararg fields: String): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeBytes("fLaC"); write(0); write(0); write(0); write(34)
            writeShort(4096); writeShort(4096); write(ByteArray(6))
            writeLong((44100L shl 44) or (1L shl 41) or (15L shl 36) or (44100L * 215)); write(ByteArray(16))
            val c = ByteArrayOutputStream()
            DataOutputStream(c).apply {
                fun le32(v: Int) { write(v and 0xFF); write(v shr 8 and 0xFF); write(v shr 16 and 0xFF); write(v shr 24 and 0xFF) }
                le32(0); le32(fields.size); fields.forEach { val b = it.toByteArray(); le32(b.size); write(b) }
            }
            val cm = c.toByteArray()
            write(0x84); write(cm.size shr 16); write(cm.size shr 8 and 0xFF); write(cm.size and 0xFF); write(cm); write(ByteArray(64))
        }
        return out.toByteArray()
    }

    private fun song(artist: String, album: String, n: Int, title: String) =
        flac("TITLE=$title", "ARTIST=$artist", "ALBUM=$album", "TRACKNUMBER=$n", "DATE=1990")

    private fun library(): Library = Library(context, "clave", MemoryCredentials()).also { library ->
        library.onlineCheck = { true }
        runBlocking(Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Música", root = "content://x"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf(
                "a/1.flac" to song("Soda Stereo", "Canción Animal", 1, "(En) El Séptimo Día"),
                "a/2.flac" to song("Soda Stereo", "Canción Animal", 2, "Un Millón de Años Luz"),
                "a/3.flac" to song("Soda Stereo", "Canción Animal", 3, "De Música Ligera"),
                "b/1.flac" to song("Charly García", "Clics Modernos", 1, "Nos Siguen Pegando Abajo"),
                "b/2.flac" to song("Charly García", "Clics Modernos", 2, "No Me Dejan Salir"),
            ))) {}
        }
    }

    @Test fun browseTreeAndQueues(): Unit = runBlocking(Dispatchers.IO) {   // como en la sesión: fuera del hilo principal
        val library = library()
        val auto = AutoBrowser(library)
        // Cuatro pestañas, como pide Android Auto (D-164): Artistas va dentro de Álbumes.
        assertEquals(listOf("recent", "liked", "playlists", "albums"), auto.children("root").map { it.mediaId })
        assertTrue(auto.children("recent").isEmpty())

        val albums = auto.children("albums").filter { it.mediaId.startsWith("album:") }
        assertEquals("artists", auto.children("albums").first().mediaId)
        assertEquals(listOf("Canción Animal", "Clics Modernos"), albums.map { it.mediaMetadata.title.toString() }.sorted())
        val animal = albums.first { it.mediaMetadata.title.toString() == "Canción Animal" }
        assertTrue(animal.mediaMetadata.isBrowsable == true && animal.mediaMetadata.isPlayable == true)
        assertEquals(MediaMetadata.MEDIA_TYPE_ALBUM, animal.mediaMetadata.mediaType)

        // Dentro del álbum: las canciones en orden, cada una con su contexto.
        val songs = auto.children(animal.mediaId)
        assertEquals(listOf("(En) El Séptimo Día", "Un Millón de Años Luz", "De Música Ligera"), songs.map { it.mediaMetadata.title.toString() })
        assertTrue(songs.all { it.mediaId.endsWith(":" + animal.mediaId) && it.mediaMetadata.isPlayable == true })

        // Tocar la segunda: suena el álbum entero desde ella.
        val trackIds = library.dao.albumTracks(animal.mediaId.substringAfter(':').toLong()).first().map { it.id }
        assertEquals(trackIds to 1, auto.queueFor(listOf(songs[1].mediaId), 0, null))
        // Tocar el álbum (es reproducible): desde el principio.
        assertEquals(trackIds to 0, auto.queueFor(listOf(animal.mediaId), 0, null))

        // Artistas → sus álbumes.
        val artists = auto.children("artists")
        assertEquals(listOf("Charly García", "Soda Stereo"), artists.map { it.mediaMetadata.title.toString() })
        assertEquals(listOf("Clics Modernos"), auto.children(artists[0].mediaId).map { it.mediaMetadata.title.toString() })

        // Playlists: Me gusta es su propia pestaña; una playlist propia suena en su orden.
        assertTrue(auto.children("playlists").isEmpty())
        val pl = library.playlists.create("Ruta", listOf(trackIds[2], trackIds[0]))
        library.dao.like(trackIds[1], 1)
        val lists = auto.children("playlists")
        assertEquals(listOf("playlist:$pl"), lists.map { it.mediaId })
        assertEquals(listOf(trackIds[2], trackIds[0]) to 0, auto.queueFor(listOf("playlist:$pl"), 0, null))
        assertEquals(listOf(trackIds[1]) to 0, auto.queueFor(listOf("liked"), 0, null))
        val inPlaylist = auto.children("playlist:$pl")
        assertEquals(listOf(trackIds[2], trackIds[0]) to 1, auto.queueFor(listOf(inPlaylist[1].mediaId), 0, null))

        // Buscar en el auto: el álbum y la canción.
        val found = auto.search("animal")
        assertEquals(animal.mediaId, found.first().mediaId)
        assertTrue(auto.search("ligera").any { it.mediaMetadata.title.toString() == "De Música Ligera" })
        assertTrue(auto.search("  ").isEmpty())

        // "Reproduce Clics Modernos en Nimbeat": el álbum; "…De Música Ligera": la canción.
        val clics = library.dao.albumTracks(albums.first { it.mediaMetadata.title.toString() == "Clics Modernos" }.mediaId.substringAfter(':').toLong()).first().map { it.id }
        assertEquals(clics to 0, auto.queueFor(emptyList(), 0, "Clics Modernos"))
        assertEquals(listOf(trackIds[2]) to 0, auto.queueFor(emptyList(), 0, "de musica ligera"))
        // "Reproduce música en Nimbeat" sin historial: todo en aleatorio.
        assertEquals(5, auto.queueFor(emptyList(), 0, "").first.toSet().size)

        // Un id que el auto guardó: se vuelve a encontrar.
        assertEquals("Un Millón de Años Luz", auto.item(songs[1].mediaId)?.mediaMetadata?.title.toString())
        assertNull(auto.item("t:999999:"))
        library.db.close()
    }

    @Test fun artworkProviderServesOnlyCovers() {
        val art = File(context.filesDir, "art").apply { mkdirs() }
        File(art, "abc.jpg").writeBytes(byteArrayOf(1, 2, 3))
        File(context.filesDir, "secreto.json").writeText("{}")
        File(context.filesDir, "servers/playlist-images").mkdirs()
        File(context.filesDir, "servers/playlist-images/1-2.jpg").writeBytes(byteArrayOf(4))
        val provider = Robolectric.buildContentProvider(ArtProvider::class.java).create().get()

        val uri = AutoBrowser.artUri(File(art, "abc.jpg").path)!!
        assertEquals("content://${ArtProvider.AUTHORITY}/art/abc.jpg", uri.toString())
        provider.openFile(uri, "r").use { assertEquals(3L, it.statSize) }
        val server = AutoBrowser.artUri(File(context.filesDir, "servers/playlist-images/1-2.jpg").path)!!
        assertEquals("content://${ArtProvider.AUTHORITY}/servers/playlist-images/1-2.jpg", server.toString())
        provider.openFile(server, "r").close()
        // Fuera de las carpetas de imágenes no entrega nada.
        assertNull(AutoBrowser.artUri(File(context.filesDir, "secreto.json").path))
        listOf("art/../secreto.json", "art/%2E%2E%2Fsecreto.json", "secreto.json", "databases/library.db", "art/").forEach { p ->
            try {
                provider.openFile(Uri.parse("content://${ArtProvider.AUTHORITY}/$p"), "r").close()
                fail("entregó $p")
            } catch (_: FileNotFoundException) {
            }
        }
        try {
            provider.openFile(uri, "w").close()
            fail("abrió para escribir")
        } catch (_: SecurityException) {
        }
    }
}
