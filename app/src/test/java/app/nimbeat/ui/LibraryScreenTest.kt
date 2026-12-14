package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * La biblioteca provisional dibujada en el PC (Robolectric): comprueba que se vea lo principal y deja capturas en
 * app/build/screens/ para revisarlas. La dev12/dev13 salía en blanco por un ancho de fila mal declarado en la cuadrícula.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class LibraryScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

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

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Room responde en otro hilo: se espera a que el texto aparezca (hasta 5 s) y que se vea. */
    private fun see(text: String) {
        compose.waitUntil(5000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun scrollTo(text: String) {
        compose.waitForIdle()
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text))
        see(text)
    }

    @Test fun libraryPagesRender() {
        val context = compose.activity
        val library = Library(context, "clave", MemoryCredentials())
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Música", root = "/M", account = "a"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf(
                "Soda Stereo/Canción Animal/01.flac" to flac("TITLE=(En) El Séptimo Día", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=1", "DATE=1990"),
                "Soda Stereo/Canción Animal/02.flac" to flac("TITLE=Té Para Tres (feat. Andrea Álvarez)", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2"),
                "Cerati/Bocanada/01.flac" to flac("TITLE=Tabú", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=1", "DATE=1999"),
                "Varios/Rock 90/01.flac" to flac("TITLE=A", "ARTIST=Uno", "ALBUM=Rock 90"),
                "Varios/Rock 90/02.flac" to flac("TITLE=B", "ARTIST=Dos", "ALBUM=Rock 90"),
            ))) {}
        }
        val stack = mutableStateListOf<Page>(Page.Home)
        compose.setContent { NimbeatTheme { Surface(color = MaterialTheme.colorScheme.background) { LibraryBrowser(library, { _, _ -> }, stack) } } }

        see("Agregar carpeta")
        see("Conectar Dropbox")
        see("5 canciones · versión provisional de la fase 2")
        see("Almacenamiento")
        shot("0-inicio")
        scrollTo("Canción Animal")
        shot("1-albumes")

        scrollTo("Artistas")
        compose.onNodeWithText("Artistas").performClick()
        scrollTo("Gustavo Cerati")
        see("Gustavo Cerati")
        shot("2-artistas")

        scrollTo("Canciones")
        compose.onNodeWithText("Canciones").performClick()
        scrollTo("Tabú")
        see("Tabú")
        shot("3-canciones")

        scrollTo("Álbumes")
        compose.onNodeWithText("Álbumes").performClick()
        scrollTo("Canción Animal")
        compose.onNodeWithText("Canción Animal").performClick()
        see("Reproducir")
        see("Descargar")
        see("Sin conexión: 0 de 2 descargadas")
        see("(En) El Séptimo Día")
        shot("4-album")
    }
}
