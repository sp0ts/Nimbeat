package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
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
import app.nimbeat.player.Player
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
 * La interfaz dibujada en el PC (Robolectric): comprueba que se vea lo principal de cada pantalla y deja capturas en
 * app/build/screens/ para revisarlas. Nació porque la dev12/dev13 salía en blanco por un ancho de fila mal declarado.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class AppScreensTest {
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

    /** Room responde en otro hilo: se espera a que el texto aparezca (hasta 15 s) y que se vea. */
    private fun see(text: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    /** Las listas se llenan desde Room en otro hilo: se reintenta (hasta 15 s) hasta que el texto exista y se pueda llegar a él. */
    private fun scrollTo(text: String) {
        val until = System.currentTimeMillis() + 15000
        while (true) {
            compose.waitForIdle()
            val ok = runCatching { compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text)) }
            if (ok.isSuccess) break
            if (System.currentTimeMillis() > until) throw ok.exceptionOrNull()!!
            compose.mainClock.advanceTimeBy(50)   // el reloj de Compose en la prueba: deja correr lo que espera un cuadro
            Thread.sleep(20)
        }
        see(text)
    }

    private fun tab(label: String) {
        compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(hasTestTag("menu"))).performClick()
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.waitUntil(15000) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText(text) and hasClickAction())[0].performClick()
        compose.waitForIdle()
    }

    private fun back() { compose.onNodeWithContentDescription("Volver").performClick(); compose.waitForIdle() }

    /** El reproductor escucha "audífonos desconectados" y "DAC desconectado" (antes se registraban cuando todavía eran null). */
    @Test fun playerListensForDisconnects() {
        Player(compose.activity)
        val actions = org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).registeredReceivers
            .flatMap { w -> (0 until w.intentFilter.countActions()).map { w.intentFilter.getAction(it) } }
        assert(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY in actions) { "falta BECOMING_NOISY: $actions" }
        assert(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED in actions) { "falta USB_DEVICE_DETACHED: $actions" }
    }

    /**
     * La app entera (D-121): menú de 5, Biblioteca, Buscar, Reproduciendo y cada página de Ajustes, con una captura
     * de cada una. El reproductor es el real, pero sin el motor nativo (se carga recién al reproducir).
     */
    @Test fun appPagesRender() {
        val context = compose.activity
        val library = Library(context, "clave", MemoryCredentials())
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Música", root = "/Musica/Libreria", account = "a"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf(
                "Soda Stereo/Canción Animal/01.flac" to flac("TITLE=(En) El Séptimo Día", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=1", "DATE=1990"),
                "Soda Stereo/Canción Animal/02.flac" to flac("TITLE=Té Para Tres (feat. Andrea Álvarez)", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2"),
                "Cerati/Bocanada/01.flac" to flac("TITLE=Tabú", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=1", "DATE=1999"),
                "Varios/Rock 90/01.flac" to flac("TITLE=A", "ARTIST=Uno", "ALBUM=Rock 90"),
                "Varios/Rock 90/02.flac" to flac("TITLE=B", "ARTIST=Dos", "ALBUM=Rock 90"),
            ))) {}
        }
        val player = Player(context)
        val ui = UiSettings(context)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }

        // Inicio y Biblioteca
        see("PARA REDESCUBRIR")
        shot("00-inicio")
        tab("Biblioteca")
        see("5 canciones")
        scrollTo("Canción Animal")
        shot("01-biblioteca")
        tap("Artistas")
        scrollTo("Gustavo Cerati")
        shot("02-artistas")
        tap("Canciones")
        scrollTo("Tabú")
        shot("03-canciones")
        tap("Álbumes")
        scrollTo("Canción Animal")
        tap("Canción Animal")
        see("Reproducir")
        see("Descargar")
        see("Sin conexión: 0 de 2 descargadas")
        see("(En) El Séptimo Día")
        shot("04-album")
        back()
        see("5 canciones")

        // Buscar sin tildes, y Reproduciendo vacío
        tab("Buscar")
        compose.onNode(hasSetTextAction()).performTextInput("te para")
        see("Té Para Tres (feat. Andrea Álvarez)")
        shot("05-buscar")
        tab("Reproduciendo")
        see("Nada sonando")
        see("Ruta de señal")
        shot("06-reproduciendo")

        // Ajustes: tablero, cadena y cada submenú
        tab("Ajustes")
        see("Sonando en".uppercase())
        see("Del archivo al oído".uppercase())
        shot("07-ajustes")
        scrollTo("La app".uppercase())
        shot("08-ajustes-abajo")
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("Fuentes y cuentas"))
        tap("Fuentes y cuentas")
        see("Dropbox · Música")
        see("/Musica/Libreria")
        scrollTo("Conectar Dropbox")
        see("Agregar carpeta del teléfono")
        shot("09-fuentes")
        tap("Opciones")
        see("Organizar por")
        see("Quitar esta fuente")
        shot("10-fuente")
        back(); back()

        val pages = listOf(
            "Biblioteca" to "Artistas", "Descargas y caché" to "Caché de lo escuchado", "Reproducción" to "Pausa larga",
            "Motor" to "Remuestreo", "Salidas" to "Modo",
        )
        pages.forEachIndexed { i, (page, inside) ->
            val node = hasText(page) and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
            compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(node)
            compose.onAllNodes(node)[0].performClick()
            compose.waitForIdle()
            see(inside)
            shot("%02d-%s".format(11 + i, java.text.Normalizer.normalize(page.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z ]"), "").replace(' ', '-')))
            back()
        }

        scrollTo("Apariencia")
        tap("Apariencia")
        see("Paleta")
        tap("Bosque")
        shot("16-apariencia-bosque")
        tap("Nocturno")
        back()
        scrollTo("Diagnóstico")
        tap("Diagnóstico")
        see("Copiar informe")
        shot("17-diagnostico")
        back()
        scrollTo("Acerca de")
        tap("Acerca de")
        see("Licencias de terceros".uppercase())
        shot("18-acerca")
        back()

        // El buscador de ajustes lleva a la página
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToIndex(0)
        compose.onNode(hasSetTextAction()).performTextInput("dsd")
        see("DSD nativo o DoP")
        shot("19-buscar-ajuste")
        tap("DSD nativo o DoP")
        see("Modo")
    }
}
