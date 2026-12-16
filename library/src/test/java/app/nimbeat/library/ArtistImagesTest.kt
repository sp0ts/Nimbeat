package app.nimbeat.library

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** Imagen de los artistas en la biblioteca (D-129): respaldo por álbumes, búsqueda en internet y elección a mano. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtistImagesTest {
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

    private fun png(color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Encuentra foto para "Soda Stereo"; a "Desconocido" no lo encuentra. Anota qué se buscó. */
    private inner class FakeWeb : ArtistWeb(OkHttpClient(), "test") {
        val asked = mutableListOf<Pair<String, List<String>>>()
        override suspend fun find(name: String, titles: List<String>, fanartKey: String?, recordings: List<String>): Result {
            synchronized(asked) { asked += name to titles }
            return if (name == "Soda Stereo") Result("mbid-soda", png(Color.RED)) else Result(null, null)
        }
    }

    @Test fun fallbackWebAndManualChoice() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val web = FakeWeb()
        assertTrue(png(Color.RED).isNotEmpty())   // los gráficos de Robolectric funcionan (si no, el error sale aquí y no como espera)
        val library = Library(context, "clave", MemoryCredentials(), web = web)
        try {
            val dao = library.dao
            val id = dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Música", root = "content://x"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf(
                "Soda/Signos/01.flac" to flac("TITLE=Persiana Americana", "ARTIST=Soda Stereo", "ALBUM=Signos", "DATE=1986"),
                "Soda/Animal/01.flac" to flac("TITLE=Té Para Tres", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "DATE=1990"),
                "X/Y/01.flac" to flac("TITLE=Algo", "ARTIST=Desconocido", "ALBUM=Y", "DATE=2000"),
            ))) {}
            library.db.openHelper.writableDatabase.execSQL("UPDATE albums SET artPath = '/art/' || title || '.jpg'")
            val soda = dao.artists(false).first().single { it.name == "Soda Stereo" }

            // Respaldo: portadas del más nuevo al más viejo.
            val covers = dao.artistCovers().first().filter { it.artistId == soda.id }.map { it.artPath }
            assertEquals(listOf("/art/Canción Animal.jpg", "/art/Signos.jpg"), covers)
            assertEquals(2, dao.artistsToCheck().size)

            // Internet: se busca con títulos de sus canciones; solo Soda tiene foto.
            library.artistWebEnabled = true
            withTimeout(30_000) { while (library.artistImages.value.let { it.running || it.done < 2 }) delay(20) }
            assertEquals(1, library.artistImages.value.found)
            assertTrue(web.asked.single { it.first == "Soda Stereo" }.second.containsAll(listOf("Persiana Americana", "Té Para Tres")))
            assertNotNull(dao.artistRow(soda.id).first()!!.webPath)
            assertEquals("mbid-soda", dao.artistImage(soda.key)!!.mbid)
            assertTrue(dao.artistsToCheck().isEmpty())   // el no encontrado tampoco se repite

            // A mano: un álbum suyo pasa delante; volver a lo automático lo quita.
            val signos = dao.albums().first().single { it.title == "Signos" }
            library.setArtistAlbum(soda.key, signos.id).join()
            assertEquals("/art/Signos.jpg", dao.artistRow(soda.id).first()!!.userAlbumArt)
            library.setArtistPhoto(soda.key, png(Color.BLUE)).join()
            val row = dao.artistRow(soda.id).first()!!
            assertNotNull(row.userPath)
            assertNull(row.userAlbumArt)   // la foto reemplaza al álbum elegido
            library.clearArtistChoice(soda.key).join()
            dao.artistRow(soda.id).first()!!.let { assertNull(it.userPath); assertNull(it.userAlbumArt); assertNotNull(it.webPath) }

            // "Buscar todo de nuevo" vuelve a preguntar por los dos.
            web.asked.clear()
            library.refreshArtistImages(again = true)
            withTimeout(30_000) { while (web.asked.size < 2 || library.artistImages.value.running) delay(20) }
            assertEquals(2, web.asked.size)
        } finally {
            library.artistWebEnabled = false
            library.db.close()
        }
    }
}
