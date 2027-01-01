package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.longClick
import app.nimbeat.library.ArtStore
import app.nimbeat.library.CopyMode
import app.nimbeat.library.Library
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.Scanner
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
// Las pantallas se prueban en español (D-152: inglés por defecto); el asistente, en inglés.
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class AppScreensTest {
    /*
     * Con el despachador por defecto de las pruebas (sin confinar), una corrutina de la UI que vuelve de
     * withContext(IO) sigue en un hilo de fondo: compone o mide a la vez que el hilo principal y la CI fallaba a veces
     * ("performMeasureAndLayout called during measure layout", diálogos creados fuera del hilo principal). Con
     * StandardTestDispatcher vuelve al hilo principal, como en el teléfono. Por eso los desplazamientos van de a un
     * paso y esperando (ver [scrollToNode]).
     */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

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
        val canvas = Canvas(bmp)
        view.draw(canvas)
        // Diálogos y menús van en otra ventana: se pintan encima, en su lugar de la pantalla (con el velo si es un diálogo).
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val windows = (global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<android.view.View>)
            .filter { it !== view && it.isShown && it.width > 0 }
        if (windows.isNotEmpty()) {
            val origin = IntArray(2).also(view::getLocationOnScreen)
            if (compose.onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().isNotEmpty()) canvas.drawColor(0x99000000.toInt())
            windows.forEach { w ->
                val at = IntArray(2).also(w::getLocationOnScreen)
                canvas.save(); canvas.translate((at[0] - origin[0]).toFloat(), (at[1] - origin[1]).toFloat()); w.draw(canvas); canvas.restore()
            }
        }
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Room responde en otro hilo: se espera a que el texto aparezca (hasta 15 s) y que se vea. Bajo Robolectric, una
     * consulta de Room que se suscribe a la vez que otras a veces no entrega su primer resultado (pasa desde la dev24 en
     * la CI, con los datos ya en la base): con [retry] se sale y se vuelve a la pantalla una vez, como haría una persona.
     */
    private fun see(text: String, retry: (() -> Unit)? = null) {
        if (!waitText(text) && (retry == null || run { retry(); !waitText(text) })) throw AssertionError("No aparece \"$text\"")
        // El mini muestra título y artista: el mismo texto puede estar en la pantalla y en el mini.
        // Y puede existir un instante antes de quedar a la vista (una hoja que sube): se espera, no se mira una sola vez.
        val until = System.currentTimeMillis() + 15000
        while (true) {
            val nodes = compose.onAllNodesWithText(text)
            if ((0 until nodes.fetchSemanticsNodes().size).any { runCatching { nodes[it].isDisplayed() }.getOrDefault(false) }) return
            if (System.currentTimeMillis() > until) throw AssertionError("No se ve \"$text\"")
            compose.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
    }

    private fun waitText(text: String): Boolean {
        val until = System.currentTimeMillis() + 15000
        while (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) {
            if (System.currentTimeMillis() > until) return false
            compose.mainClock.advanceTimeBy(50)   // como en scrollTo: deja correr lo que espera un cuadro
            Thread.sleep(20)
        }
        return true
    }

    private val verticalList = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    /**
     * Lleva lo que cumple [target] a la mitad de arriba de la lista vertical de la pantalla, arrastrando con el dedo y
     * esperando entre pasos: primero hacia abajo y, al llegar al final, hacia arriba. No abajo, porque ahí lo tapan el
     * minirreproductor y el menú; tampoco al borde de arriba, para que se vea el título de su tarjeta. performScrollToNode y performScrollTo de Compose no esperan entre pasos y, con
     * StandardTestDispatcher, el desplazamiento queda en cola y no terminan nunca.
     */
    private fun scrollToNode(target: SemanticsMatcher): Boolean {
        var down = true
        repeat(120) {
            compose.waitForIdle()
            val list = compose.onAllNodes(verticalList).fetchSemanticsNodes().firstOrNull()
            // Solo cuenta lo que se ve: la lista compone por adelantado filas que todavía no están en la pantalla.
            val matches = compose.onAllNodes(target)
            val found = matches.fetchSemanticsNodes().indices
                .firstOrNull { runCatching { matches[it].isDisplayed() }.getOrDefault(false) }?.let { matches[it].fetchSemanticsNode() }
            if (list == null) return found != null
            val view = list.boundsInRoot
            val range = list.config[SemanticsProperties.VerticalScrollAxisRange]
            val before = range.value()
            val dy = if (found != null) {
                val top = found.boundsInRoot.top
                // Ya está en la mitad de arriba (o fuera de la lista, como un encabezado fijo): listo.
                if (top >= view.top && found.boundsInRoot.bottom <= view.top + view.height * 0.6f) return true
                (top - (view.top + view.height * 0.35f)).coerceIn(-view.height * 0.5f, view.height * 0.5f)
            } else if (down) view.height * 0.5f else -view.height * 0.5f
            drag(dy)
            if (range.value() == before) {
                if (found != null) return true   // no se puede mover más: queda donde está
                if (down) down = false else return false
            }
        }
        return false
    }

    /** Arrastra la lista vertical [dy] px hacia arriba (positivo) o hacia abajo, sin inercia. */
    private fun drag(dy: Float) {
        compose.onAllNodes(verticalList)[0].performTouchInput {
            // El arrastre empieza a mover la lista recién pasado el umbral táctil: se suma para que se mueva dy.
            val d = dy + Math.signum(dy) * viewConfiguration.touchSlop
            val from = androidx.compose.ui.geometry.Offset(centerX, centerY + d / 2)
            val to = androidx.compose.ui.geometry.Offset(centerX, centerY - d / 2)
            // Se deja el dedo quieto antes de soltar: sin inercia, así el toque siguiente no la frena.
            down(from)
            for (k in 1..10) moveTo(from + (to - from) * (k / 10f), delayMillis = 16)
            advanceEventTime(200)
            up()
        }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    /** Como [scrollToNode], y falla si no llega. */
    private fun scrollToNodeOrFail(target: SemanticsMatcher) {
        // La página puede estar todavía leyendo la biblioteca (un esqueleto, sin la fila): se vuelve a mirar, como en scrollTo.
        val until = System.currentTimeMillis() + 15000
        while (!scrollToNode(target)) {
            if (System.currentTimeMillis() > until) throw AssertionError("No llego a $target")
            compose.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
    }

    /**
     * Espera (hasta [ms]) a que se cumpla [done], dejando correr entre medio lo que la interfaz tiene pendiente (con
     * StandardTestDispatcher las corrutinas de la UI avanzan solo así).
     */
    private fun waitFor(ms: Long = 15000, done: () -> Boolean) {
        val until = System.currentTimeMillis() + ms
        while (true) {
            compose.waitForIdle()
            if (done()) return
            if (System.currentTimeMillis() > until) throw AssertionError("No se cumplió en $ms ms")
            compose.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
    }

    /** Vuelve al principio de la lista de la pantalla. */
    private fun scrollTop() {
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToIndex(0)
        compose.waitForIdle()
    }

    /** Las listas se llenan desde Room en otro hilo: se reintenta (hasta 15 s) hasta que el texto exista y se pueda llegar a él. */
    private fun scrollTo(text: String, retry: (() -> Unit)? = null) {
        var retryLeft = retry
        var until = System.currentTimeMillis() + 15000
        while (!scrollToNode(hasText(text))) {
            if (System.currentTimeMillis() > until) {
                val r = retryLeft ?: throw AssertionError("No llego a \"$text\"")
                retryLeft = null; r(); until = System.currentTimeMillis() + 15000
            }
            compose.mainClock.advanceTimeBy(50)   // el reloj de Compose en la prueba: deja correr lo que espera un cuadro
            Thread.sleep(20)
        }
        see(text)
    }

    private fun tab(label: String) {
        // Reproduciendo cubre el menú (D-153): se cierra como lo haría una persona.
        if (compose.onAllNodes(hasTestTag("menu")).fetchSemanticsNodes().isEmpty() &&
            compose.onAllNodes(hasContentDescription("Cerrar Reproduciendo")).fetchSemanticsNodes().isNotEmpty()) tapDesc("Cerrar Reproduciendo")
        compose.onNode((hasText(label) or hasContentDescription(label)) and hasClickAction() and hasAnyAncestor(hasTestTag("menu"))).performClick()
        compose.waitForIdle()
    }

    /** Reproduciendo es una capa que se abre desde el minirreproductor (D-153). */
    private fun openPlaying() {
        compose.waitUntil(15000) { compose.onAllNodesWithTag("miniplayer").fetchSemanticsNodes().isNotEmpty() }
        // Se toca la portada o el título (a la izquierda); el chip de salida a la derecha abre la hoja de Sonido.
        // En CI lento el primer toque puede caer mientras el mini reproductor aún se acomoda: se reintenta.
        compose.waitUntil(15000) {
            val open = compose.onAllNodes(hasContentDescription("Cerrar Reproduciendo")).fetchSemanticsNodes().isNotEmpty()
            if (!open) compose.onAllNodesWithTag("miniplayer").fetchSemanticsNodes().firstOrNull()?.let {
                compose.onNodeWithTag("miniplayer").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.2f, centerY)) }
            }
            open
        }
        compose.waitForIdle()
    }

    private fun tapDesc(label: String) {
        compose.waitUntil(15000) { compose.onAllNodes(hasContentDescription(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasContentDescription(label) and hasClickAction())[0].performClick()
        compose.waitForIdle()
    }

    /**
     * Mantener presionado hasta que aparezca [until]. El diálogo lee los datos en otro hilo: se deja correr el hilo
     * principal. Bajo Robolectric la pulsación larga a veces no se registra: se repite una vez.
     */
    private fun longPress(text: String, until: String) {
        repeat(2) {
            compose.onAllNodes(hasText(text) and hasClickAction())[0].performTouchInput { longClick() }
            val end = System.currentTimeMillis() + 10000
            while (System.currentTimeMillis() < end) {
                idleMain(); compose.waitForIdle()
                if (compose.onAllNodesWithText(until).fetchSemanticsNodes().isNotEmpty()) return
                Thread.sleep(50)
            }
        }
        throw AssertionError("No aparece \"$until\" al mantener presionado \"$text\"")
    }

    /** Toca lo que tiene esa etiqueta de acción (para los que no tienen texto ni descripción propios). */
    private fun tapAction(label: String) {
        val m = SemanticsMatcher("se toca para \"$label\"") {
            it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == label
        }
        compose.waitUntil(15000) { compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(m)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.waitUntil(15000) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        // El primero que se ve: la lista puede tener precargado (fuera de la pantalla) otro nodo con el mismo texto.
        val all = compose.onAllNodes(hasText(text) and hasClickAction())
        val n = all.fetchSemanticsNodes().size
        // La acción de la semántica y no un toque inyectado: si la página aún se está desplazando o animando
        // (al volver de otra), el toque caía en la posición vieja y la navegación no ocurría.
        val node = (0 until n).firstOrNull { all[it].isDisplayed() }?.let { all[it] } ?: all[0]
        node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** "Atrás" del sistema (el botón Volver puede haber quedado fuera de la pantalla tras desplazar). */
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }

    private fun idleMain() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    private fun seeSome(text: String) =
        compose.waitUntil(15000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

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
    /** Lee "enlaces" sin red: la página que devuelve se puede cambiar para probar Actualizar. */
    private class FakeLinks : app.nimbeat.library.playlists.LinkReader(okhttp3.OkHttpClient(), "test") {
        var next = app.nimbeat.library.playlists.PlaylistLinks.Page("Clásicos", listOf(
            Candidate("Vieja que se quita", "Nadie"),
            Candidate("Tabú", "Gustavo Cerati"),
            Candidate("Canción que no tengo", "Otra banda"),
        ))
        override suspend fun resolve(text: String) = app.nimbeat.library.playlists.PlaylistLinks.detect(text)!!
        override suspend fun read(link: app.nimbeat.library.playlists.PlaylistLinks.Link) = next
    }
    private val links = FakeLinks()

    @Test fun appPagesRender() {
        val context = compose.activity
        val library = Library(context, "clave", MemoryCredentials(), links = links).also { it.onlineCheck = { true } }   // Robolectric no informa red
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
        val ui = UiSettings(context).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }

        // Inicio y Biblioteca
        see("Tu biblioteca")
        see("Fuentes")
        scrollTo("Agregados recientemente")
        scrollTo("Para redescubrir")
        shot("00-inicio")
        tab("Biblioteca")
        seeSome("de 1 fuente")
        tapDesc("Filtrar y ordenar")
        see("Calidad CD")
        back()
        scrollTo("Canción Animal") { tab("Inicio"); tab("Biblioteca") }
        shot("01-biblioteca")
        scrollTo("Artistas")
        tap("Artistas")
        scrollTo("Gustavo Cerati")
        shot("02-artistas")
        // Página del artista (D-129): imagen (aquí la inicial: los álbumes de prueba no tienen portada) y la hoja para cambiarla
        tap("Gustavo Cerati")
        tapDesc("Más opciones de Gustavo Cerati")
        see("Imagen del artista")
        see("Elegir una foto")
        back()
        seeSome("1 álbum")
        shot("02b-artista")
        back()
        seeSome("de 1 fuente")
        tap("Artistas")
        tap("Canciones")
        scrollTo("Tabú")
        shot("03-canciones")
        tap("Álbumes")
        scrollTo("Canción Animal")
        tap("Canción Animal")
        see("Reproducir")
        see("Aleatorio")
        // L-4: de dónde suena (aquí sin red, así que lo de Dropbox no puede sonar).
        compose.waitUntil(15000) {
            compose.onAllNodes(hasText("Suena desde", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasText("Ninguna copia puede sonar ahora")).fetchSemanticsNodes().isNotEmpty()
        }
        shot("04-album")
        scrollTo("(En) El Séptimo Día")
        back()
        seeSome("de 1 fuente")
        tap("Carpetas")
        tap("a · /Musica/Libreria")   // la fila de la fuente (el chip de arriba se llama igual)
        see("Soda Stereo")
        see("Cerati")
        shot("04b-carpetas")
        tap("Soda Stereo")
        tap("Canción Animal")
        see("(En) El Séptimo Día")
        back(); back(); back()
        tab("Biblioteca")

        // Playlists (fase 6, D-131): la pestaña, una playlist con copias, editar, agregar, importar por enlace y actualizar.
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val tabu = library.dao.search(Library.ftsQuery("tabu")).first().first().id
            library.playlists.create("Para el auto", listOf(tabu), description = "Lo que suena en la ruta")
        }
        library.playlists.importLink("https://music.apple.com/cl/playlist/clasicos/pl.abc123")
        compose.waitUntil(15000) { library.playlists.state.value.result != null || library.playlists.state.value.error != null }
        assertEquals(null, library.playlists.state.value.error)
        library.playlists.clearState()
        tap("Playlists")
        see("Me gusta")
        scrollTo("Para el auto") { tap("Álbumes"); tap("Playlists") }
        see("Importar")
        shot("04c-playlists")
        tap("Para el auto")
        see("Tabú")
        seeSome("Lo que suena en la ruta")
        seeSome("Gustavo Cerati · FLAC")   // la calidad de la copia que suena, cuando termina de calcularse
        assertTrue(compose.onAllNodes(hasContentDescription("Dropbox, es la que suena")).fetchSemanticsNodes().isNotEmpty())
        shot("04d-playlist")
        tapDesc("Más opciones de la playlist")
        seeSome("Suena: Según ajustes")
        tap("Editar la playlist")
        see("Editar playlist")
        see("Lo que suena en la ruta")
        shot("04f-editar")
        tap("Agregar canciones")
        see("Ya está en la playlist")
        shot("04g-agregar")
        back(); back(); back()
        scrollTo("Clásicos")
        tap("Clásicos")
        see("No está en tu biblioteca")
        shot("04h-playlist-enlace")
        links.next = links.next.copy(items = links.next.items.drop(1) + Candidate("Persiana Americana", "Soda Stereo"))
        seeSome("Desde enlace de Apple Music · actualizada hoy")
        seeSome("2 canciones todavía no están en tu biblioteca.")
        tap("Revisar")
        see("Ver todas")
        see("No está en tu biblioteca")
        tapDesc("Actualizar desde el enlace")
        see("Canción nueva")
        see("Se quitaron en Apple Music")
        tap("Elegir")
        shot("04i-actualizar")
        back(); back()
        scrollTo("Importar")
        tap("Importar")
        see("Importar una playlist")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U?si=x")
        see("Spotify · playlist")
        seeSome("La playlist completa")
        see("Desde un archivo")
        shot("04e-importar")
        back()
        tap("Álbumes")

        // Buscar sin tildes, y Reproduciendo vacío
        tab("Buscar")
        compose.onNode(hasSetTextAction()).performTextInput("te para")
        see("Té Para Tres (feat. Andrea Álvarez)")
        shot("05-buscar")
        compose.onNode(hasSetTextAction()).performTextReplacement("soda")
        see("MEJOR RESULTADO") { compose.onNode(hasSetTextAction()).performTextReplacement("sod"); compose.waitForIdle(); compose.onNode(hasSetTextAction()).performTextReplacement("soda") }
        see("Álbumes") { compose.onNode(hasSetTextAction()).performTextReplacement("sod"); compose.waitForIdle(); compose.onNode(hasSetTextAction()).performTextReplacement("soda") }
        see("Soda Stereo")
        shot("05b-buscar-agrupado")
        openPlaying()
        see("¿Qué escuchamos?")
        see("Aleatorio de todo")
        shot("06-reproduciendo")

        // Ajustes: tablero, cadena y cada submenú
        tab("Tú")
        see("Fuentes")
        see("Reproducción")
        shot("07-ajustes")
        scrollTo("Apariencia e idioma")
        shot("08-ajustes-abajo")
        scrollToNodeOrFail(hasText("Fuentes"))
        tap("Fuentes")
        val dropbox = hasText("Dropbox") and hasClickAction() and hasAnyAncestor(hasTestTag("sources-list"))
        waitFor { idleMain(); compose.onAllNodes(dropbox).fetchSemanticsNodes().isNotEmpty() }
        tapDesc("Agregar una fuente")
        see("Inicia sesión y elige una carpeta")
        see("En este teléfono")
        shot("09-fuentes")
        back()
        compose.onAllNodes(dropbox)[0].performClick()
        compose.waitForIdle()
        see("Actualizar ahora")
        // Por carpetas (D-122): la hoja muestra el cambio en una canción y la fila queda al día.
        tap("Organizar por")
        seeSome("Solo para esta fuente")
        compose.onAllNodes(hasText("Carpetas") and androidx.compose.ui.test.isSelectable())[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.sources().single().organizeBy } == app.nimbeat.library.db.Organize.FOLDERS }
        back()
        waitFor { idleMain(); compose.onAllNodes(hasText("Organizar por") and hasText("Carpetas")).fetchSemanticsNodes().isNotEmpty() }
        tap("Organizar por")
        compose.onAllNodes(hasText("Etiquetas") and androidx.compose.ui.test.isSelectable())[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.sources().single().organizeBy } == app.nimbeat.library.db.Organize.TAGS }
        waitFor { idleMain(); !library.regrouping.value }
        back()
        // Quitarla pregunta antes; Cancelar la deja.
        scrollTo("Quitar Dropbox")
        tap("Quitar Dropbox")
        see("¿Quitar Dropbox?")
        tap("Cancelar")
        shot("10-fuente")
        back(); back()

        val pages = listOf(
            "Biblioteca" to "Artistas según", "Almacenamiento" to "Límite de la caché", "Reproducción" to "Qué copia suena",
            "Avanzado" to "Remuestreo", "Sonido y salidas" to "Buscar de nuevo",
        )
        pages.forEachIndexed { i, (page, inside) ->
            val node = hasText(page) and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
            scrollToNodeOrFail(node)
            compose.onAllNodes(node)[0].performClick()
            compose.waitForIdle()
            see(inside)
            shot("%02d-%s".format(11 + i, java.text.Normalizer.normalize(page.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z ]"), "").replace(' ', '-')))
            back()
        }

        // Ecualizador (fase 5, D-126): preset, bandas, crossfeed; y ReplayGain en Reproducción.
        val soundNode = hasText("Sonido y salidas") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
        scrollToNodeOrFail(soundNode)
        compose.onAllNodes(soundNode)[0].performClick()
        compose.waitForIdle()
        scrollTo("Ecualizador")
        tap("Ecualizador")
        scrollTo("PRESETS")
        scrollTo("Más graves")
        tap("Más graves")
        org.junit.Assert.assertTrue(player.dsp.eqActive)
        org.junit.Assert.assertTrue(player.dsp.preset.preampDb < 0)
        scrollTo("15 bandas")
        tap("15 bandas")
        org.junit.Assert.assertEquals(app.nimbeat.player.Eq.Kind.G15, player.dsp.preset.kind)
        scrollTop()
        shot("14b-ecualizador")
        scrollTo("Crossfeed")
        tap("Crossfeed")   // abre su hoja (D-273)
        see("Medio")
        tap("Medio")
        org.junit.Assert.assertEquals(2, player.dsp.crossfeed)
        scrollTo("Paramétrico")
        tap("Paramétrico")
        scrollTo("Agregar banda")
        tap("Agregar banda")
        scrollTo("Quitar banda")
        shot("14c-ecualizador-parametrico")
        back()
        back()
        val rep = hasText("Reproducción") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
        scrollToNodeOrFail(rep)
        compose.onAllNodes(rep)[0].performClick()
        compose.waitForIdle()
        tap("ReplayGain")
        see("Automático")
        tap("Automático")   // la hoja lo aplica y se cierra
        org.junit.Assert.assertEquals(app.nimbeat.player.Player.RgMode.AUTO, player.rgMode)
        scrollTo("Evitar saturación")
        shot("14d-replaygain")
        back()

        // Salidas por tipo (D-125): el altavoz y un Bluetooth, en una cuadrícula, con nombre editable en su hoja.
        val audio = org.robolectric.Shadows.shadowOf(context.getSystemService(android.media.AudioManager::class.java))
        compose.runOnUiThread {
            audio.addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                .setType(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build(), true)
            audio.addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                .setType(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build(), true)
        }
        idleMain()
        val salidas = hasText("Sonido y salidas") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
        scrollToNodeOrFail(salidas)
        compose.onAllNodes(salidas)[0].performClick()
        compose.waitForIdle()
        see("SALIDAS")
        seeSome("Altavoz del teléfono")
        shot("15b-salidas-tipos")
        scrollTo("Opciones de cada salida")
        tap("Opciones de cada salida")
        val inSheet = hasClickAction() and hasAnyAncestor(hasTestTag("sheet"))
        val sheetRow = hasText("robolectric") and inSheet   // Robolectric llama así al Bluetooth
        waitFor { compose.onAllNodes(sheetRow).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(sheetRow)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        tapDesc("Cambiar nombre")   // el lápiz, junto al nombre
        shot("15c-salidas-nombre")
        compose.onNode(hasSetTextAction()).performTextReplacement("Audífonos de viaje")
        tap("Guardar")
        seeSome("Audífonos de viaje")
        shot("15d-salidas-renombrada")
        org.junit.Assert.assertEquals("Audífonos de viaje", player.names.values.first())
        back()
        scrollTo("Audífonos de viaje")   // también en su tarjeta
        back()

        scrollTo("Apariencia e idioma")
        tap("Apariencia e idioma")
        see("Sigue a tu teléfono")
        scrollTo("Color de reposo".uppercase())
        tap("Forest")
        scrollTo("Color según la portada")
        shot("16-apariencia-bosque")
        scrollTo("Idioma")   // E9: Sistema, English o Español (Android 13+)
        tap("Idioma")
        see("English")
        see("Español")
        back()
        tap("Nocturne")
        back()
        scrollTo("Avanzado")
        tap("Avanzado")
        scrollTo("Diagnóstico")
        tap("Diagnóstico")
        see("Prueba de salida directa")
        tap("Informe")
        see("Copiar informe")
        see("Compartir")
        back()
        shot("17-diagnostico")
        back()
        back()
        scrollTo("Acerca de")
        tap("Acerca de")
        see("Versión")
        tap("Licencias")
        seeSome("FFmpeg")
        shot("18-acerca")
        back()
        back()

        // El buscador de ajustes lleva a la página
        scrollTop()
        compose.onNode(hasSetTextAction()).performTextInput("dsd")
        see("DSD nativo o DoP")
        shot("19-buscar-ajuste")
        tap("DSD nativo o DoP")
        see("SALIDAS")
    }

    /**
     * Tidal (D-132) contra un servidor simulado, con una sesión ya guardada: tarjeta y catálogo en la Biblioteca, álbum
     * del catálogo, Buscar con el catálogo, playlist de tu cuenta (solo lectura) y Ajustes › Tidal.
     */
    @Test fun tidalScreens() {
        val server = okhttp3.mockwebserver.MockWebServer()
        fun ok(body: Any) = okhttp3.mockwebserver.MockResponse().setBody(body.toString()).setHeader("Content-Type", "application/json")
        fun page(items: List<org.json.JSONObject>) = org.json.JSONObject().put("items", org.json.JSONArray(items)).put("totalNumberOfItems", items.size)
        fun artist(id: Long, name: String) = org.json.JSONObject().put("id", id).put("name", name)
        fun album(id: Long, title: String, released: String, hiRes: Boolean) = org.json.JSONObject().put("id", id).put("title", title)
            .put("numberOfTracks", 2).put("duration", 400).put("releaseDate", released).put("type", "ALBUM")
            .put("audioQuality", if (hiRes) "HI_RES_LOSSLESS" else "LOSSLESS").put("artists", org.json.JSONArray().put(artist(5, "Gustavo Cerati")))
            .put("mediaMetadata", org.json.JSONObject().put("tags", org.json.JSONArray().put("LOSSLESS").apply { if (hiRes) put("HIRES_LOSSLESS") }))
        fun track(id: Long, title: String, n: Int) = org.json.JSONObject().put("id", id).put("title", title).put("trackNumber", n)
            .put("volumeNumber", 1).put("duration", 200).put("isrc", "ARX00000000$id").put("audioQuality", "HI_RES_LOSSLESS")
            .put("streamReady", true).put("allowStreaming", true).put("artists", org.json.JSONArray().put(artist(5, "Gustavo Cerati")))
            .put("album", org.json.JSONObject().put("id", 200).put("title", "Ahí vamos (2026 Remaster)"))
            .put("mediaMetadata", org.json.JSONObject().put("tags", org.json.JSONArray().put("LOSSLESS").put("HIRES_LOSSLESS")))
        val tracks = listOf(track(1, "Crimen", 1), track(2, "Adiós", 2))
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val path = request.requestUrl!!.encodedPath
                return when {
                    path.endsWith("/favorites/tracks") && request.method == "GET" -> ok(page(listOf(org.json.JSONObject().put("item", tracks[0]))))
                    path.endsWith("/favorites/albums") -> ok(page(emptyList()))
                    path.endsWith("/favorites/artists") -> ok(page(listOf(org.json.JSONObject().put("item", artist(5, "Gustavo Cerati")))))
                    path.endsWith("/favorites/playlists") -> ok(page(emptyList()))
                    path.endsWith("/users/7/playlists") -> ok(page(listOf(org.json.JSONObject().put("uuid", "p1").put("title", "Viaje")
                        .put("lastUpdated", "2026-12-01").put("numberOfTracks", 2))))
                    path.endsWith("/playlists/p1/items") -> ok(page(tracks.map { org.json.JSONObject().put("type", "track").put("item", it) }))
                    path.endsWith("/artists/5/albums") -> ok(page(listOf(album(200, "Ahí vamos (2026 Remaster)", "2026-11-20", true))))
                    path.endsWith("/albums/200") -> ok(album(200, "Ahí vamos (2026 Remaster)", "2026-11-20", true))
                    path.endsWith("/albums/200/tracks") -> ok(page(tracks))
                    path.endsWith("/search") -> ok(org.json.JSONObject()
                        .put("artists", page(listOf(artist(5, "Gustavo Cerati"))))
                        .put("albums", page(listOf(album(200, "Ahí vamos (2026 Remaster)", "2026-11-20", true))))
                        .put("tracks", page(tracks + track(3, "Bocanada", 3))))
                    request.method == "POST" || request.method == "DELETE" -> ok("{}")
                    else -> okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val context = compose.activity
            val credentials = MemoryCredentials()
            credentials.put(app.nimbeat.library.tidal.TidalApi.SESSION, app.nimbeat.library.tidal.TidalSession("tok", "ref", "Bearer",
                System.currentTimeMillis() + 3_600_000, 7, "CL", "s", pkce = true).toJson())
            val library = Library(context, "clave", credentials, tidalKeys = app.nimbeat.library.tidal.TidalKeys("d", "ds", "p", "ps"),
                tidalHosts = server.url("/v1/").toString() to server.url("/auth/").toString())
            library.onlineCheck = { true }
            runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.tidal.sync() }
            val player = Player(context)
            val ui = UiSettings(context).apply { finishSetup() }
            compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }

            tab("Biblioteca")
            // Con solo Tidal, la Biblioteca se abre en Streaming (D-349).
            seeSome("canciones en Tidal")
            scrollTo("Ahí vamos (2026 Remaster)") { tab("Inicio"); tab("Biblioteca") }
            shot("40-tidal-biblioteca")
            scrollTop()   // las pestañas, con «Catálogo» en lugar de «Carpetas»
            tap("Catálogo")
            scrollTo("Novedades de artistas que sigues")
            scrollTo("Ahí vamos (2026 Remaster)")
            shot("41-tidal-catalogo")
            tap("Ahí vamos (2026 Remaster)")
            see("Álbum del catálogo de Tidal")
            see("Agregar a la biblioteca")
            scrollTo("Adiós")
            shot("42-tidal-album")
            // D-143: agregar el álbum a la biblioteca sin me gusta en Tidal.
            scrollTo("Agregar a la biblioteca")
            tap("Agregar a la biblioteca")
            see("En tu biblioteca. En Tidal no se marcó nada.")
            assertEquals(true, 200L in library.tidal.kept.value.albums)
            assertEquals(false, 200L in library.tidal.favorites.value.albums)
            shot("42b-tidal-album-agregado")
            back()

            // Playlist de tu cuenta: solo lectura, con "Duplicar para editar".
            tap("Playlists")
            // Las playlists de la cuenta llegan del servidor falso en otro hilo: si tardan, se vuelve a entrar a la pestaña.
            scrollTo("Viaje") { tap("Álbumes"); tap("Playlists") }
            tap("Viaje")
            seeSome("Desde Tidal · solo lectura")
            see("Playlist de solo lectura")
            see("Duplicar")
            shot("43-tidal-playlist")
            tapDesc("Más opciones de la playlist")
            seeSome("Todas suenan desde Tidal")
            see("Duplicar para editar")
            back(); back()

            tab("Buscar")
            compose.onNode(hasSetTextAction()).performTextInput("cerati")
            scrollTo("En el catálogo de Tidal")
            scrollTo("Siguiendo")   // el artista ya se sigue en la cuenta
            shot("44-tidal-buscar")
            // Armar la cola de Tidal desde el hilo principal, como en el teléfono al tocar una canción: no debe consultar la
            // base en ese hilo (Room lo prohíbe y la app se cerraba en la dev29/dev30 con las del catálogo).
            assertEquals(android.os.Looper.getMainLooper().thread, Thread.currentThread())
            val found = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.tidal.search("cerati").tracks }
            val fromMain = runBlocking { tidalPlayerTracks(library, found) }
            assertEquals(listOf("Crimen", "Adiós", "Bocanada"), fromMain.map { it.name })
            assertEquals(listOf(true, true, false), fromMain.map { it.info != null })   // Bocanada no está en la biblioteca
            // Reproducir una canción del catálogo que no está en la biblioteca (la dev29/dev30 se cerraba aquí: la base se
            // consultaba en el hilo principal). Sin motor en el PC no suena, pero la cola queda con ella y sin cierre.
            scrollTo("Bocanada")
            // Mantener presionada una canción del catálogo que no está en la biblioteca: lo que dice Tidal de ella.
            longPress("Bocanada", until = "No (agrégala con +)")
            seeSome("Id en Tidal")
            shot("44b-tidal-info-catalogo")
            back()
            tap("Bocanada")
            // Sin motor en el PC la pista no abre (no hay openRemote): queda en la cola con el aviso, sin cerrar la app.
            compose.waitUntil(15000) { idleMain(); player.queue.isNotEmpty() && player.message != null }
            assertEquals(listOf("Crimen", "Adiós", "Bocanada"), player.queue.map { it.name })
            val bocanada = player.queue[2]
            assertEquals("tidal", bocanada.uri.scheme)
            assertEquals(null, bocanada.info)   // no está en la biblioteca: es la que cerraba la app
            assertEquals(true, player.message!!.startsWith("No se pudo abrir \"Bocanada\""))

            tab("Tú")
            scrollTop()
            tap("Fuentes")
            val tidalRow = hasText("Tidal") and hasClickAction()
            compose.waitUntil(15000) { idleMain(); compose.onAllNodes(hasTestTag("sources-list")).fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(15000) { idleMain(); compose.onAllNodes(tidalRow).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("sources-list").performScrollToNode(tidalRow)
            compose.waitUntil(15000) { idleMain(); compose.onAllNodes(tidalRow).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(tidalRow)[0].performClick()
            compose.waitForIdle()
            scrollTo("Sesión iniciada · con Hi-Res")
            ui.changeThemeMode(ThemeMode.LIGHT); compose.waitForIdle(); shot("tidal-ajustes-claro")
            ui.changeThemeMode(ThemeMode.DARK); compose.waitForIdle(); shot("tidal-ajustes-oscuro")
            shot("45-tidal-ajustes")
            scrollTo("Calidad de streaming")
            see("Hi-Res con Wi-Fi · Calidad CD con datos móviles")
            tap("Calidad de streaming")
            seeSome("CON DATOS MÓVILES")
            // Las dos calidades se eligen en la misma hoja, que queda abierta.
            compose.onAllNodes(hasText("AAC 320 (gasta menos datos)") and androidx.compose.ui.test.isSelectable())[1]
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
            assertEquals(app.nimbeat.library.tidal.TidalQuality.HIGH, library.tidal.mobileQuality)
            assertEquals(app.nimbeat.library.tidal.TidalQuality.HI_RES, library.tidal.wifiQuality)
            shot("46-tidal-ajustes-calidad")
            back()
            see("Hi-Res con Wi-Fi · AAC 320 con datos móviles")
        } finally {
            server.shutdown()
        }
    }

    private fun sampleLibrary(lrclib: String? = null): Library {
        val context = compose.activity
        val library = Library(context, "clave", MemoryCredentials(), lrclibBase = lrclib).also { it.onlineCheck = { true } }
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Música", root = "/Musica/Libreria", account = "a"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf(
                "Soda Stereo/Canción Animal/01.flac" to flac("TITLE=(En) El Séptimo Día", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=1", "DATE=1990"),
                "Soda Stereo/Canción Animal/02.flac" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2", "DATE=1990"),
                "Soda Stereo/Canción Animal/03.flac" to flac("TITLE=De Música Ligera", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=3", "DATE=1990"),
            ))) {}
        }
        return library
    }

    /**
     * Qué copia suena (D-147): el modo de calidad de la cola, elegir otra copia en una fila, la regla de una playlist y
     * la copia fijada. "Un Millón de Años Luz" está en Dropbox y en el teléfono; las otras dos, solo en Dropbox.
     */
    @Test fun copyRulesScreens() {
        val library = sampleLibrary()
        val context = compose.activity
        val ids = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val phone = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://t"))
            Scanner(library.db, ArtStore(context)).scan(phone, Fake(mapOf(
                "Telefono/02.flac" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2", "DATE=1990"),
            ))) {}
            library.dao.allTracks().first().sortedBy { it.number }.map { it.id }
        }
        assertEquals(3, ids.size)
        val million = ids[1]
        val pid = runBlocking { library.playlists.create("Ruta", ids) }
        val player = Player(context)
        player.resolveFn = library::resolve
        val ui = UiSettings(context).apply { finishSetup() }
        player.showQueueForTest(runBlocking { library.playablesOf(ids).map(::trackOf) }, 0)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        openPlaying()
        tap("Cola")
        seeSome("SONANDO")
        // El ⋮ de arriba (la hoja de la canción que suena) trae lo de la cola mientras está abierta.
        tapDesc("Más opciones de (En) El Séptimo Día")
        tap("Calidad de esta cola")
        see("Calidad de esta cola")
        see("Máxima calidad")
        see("Aplicar también a la que suena")
        shot("65-cola-calidad")
        tap("Solo en el teléfono")
        tap("Aplicar")
        // La que solo está en Dropbox se salta; la que también está en el teléfono pasa a esa copia.
        compose.waitUntil(15000) { idleMain(); player.queue.count { it.blocked } == 1 }
        assertEquals(CopyMode.DEVICE_ONLY, player.queueMode)
        assertEquals(SourceKind.LOCAL, player.queue[1].info?.copy?.sourceKind)
        seeSome("1 se salta")
        shot("66-cola-solo-telefono")
        longPress("Un Millón de Años Luz", "Elegir otra copia de Un Millón de Años Luz")
        tap("Elegir otra copia de Un Millón de Años Luz")
        see("¿QUÉ COPIA SUENA?")
        seeSome("no puede sonar ahora")
        shot("67-cola-elegir-copia")
        back()   // la hoja no lleva botón de cerrar: se cierra con Atrás o tocando fuera

        // La playlist: su regla y una copia fijada.
        tab("Biblioteca")
        tap("Playlists")
        scrollTo("Ruta") { tap("Álbumes"); tap("Playlists") }
        tap("Ruta")
        tapDesc("Más opciones de la playlist")
        seeSome("Suena: Según ajustes")
        tap("Qué copia suena en esta playlist")
        see("Una fuente primero")
        tap("Una fuente primero")
        tapAction("Primero Teléfono")
        shot("68-playlist-regla")
        tap("Aplicar")
        compose.waitUntil(15000) { runBlocking { library.playlistPolicy(pid) }.mode == CopyMode.ORDER }
        see("Suena: Primero Teléfono")
        scrollTo("Un Millón de Años Luz")
        tapDesc("Más opciones de Un Millón de Años Luz")
        tap("Elegir qué copia suena aquí…")
        seeSome("La que elijas suena siempre")
        tapAction("Usar la copia de Dropbox")
        compose.waitUntil(15000) { runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.playlistItemEntities(pid) }.any { it.pinInstance != null } }
        compose.waitUntil(15000) { compose.onAllNodes(hasContentDescription("fijada en esta playlist", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("69-playlist-fijada")
        // Al reproducir, la fijada manda: Dropbox aunque la regla diga el teléfono primero.
        val pinned = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.playablesOf(listOf(million), library.playlistPolicy(pid), mapOf(million to library.dao.playlistItemEntities(pid).first { it.pinInstance != null }.pinInstance!!)) }
        assertEquals(SourceKind.DROPBOX, pinned.single().copy?.sourceKind)
    }

    /**
     * Las hojas del paso 3 del rediseño: el menú de una canción (sin ofrecer ir al álbum en el que ya se está), la cola con
     * «Deshacer», la información con el motivo de la copia que suena y las copias del álbum, que llevan a Reproducción.
     */
    @Test fun albumSheets() {
        val library = sampleLibrary()
        val context = compose.activity
        val ids = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val phone = library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Teléfono", root = "content://t"))
            Scanner(library.db, ArtStore(context)).scan(phone, Fake(mapOf(
                "Telefono/02.flac" to flac("TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2", "DATE=1990"),
            ))) {}
            library.dao.allTracks().first().sortedBy { it.number }.map { it.id }
        }
        val player = Player(context)
        val ui = UiSettings(context).apply { finishSetup() }
        player.showQueueForTest(runBlocking { library.playablesOf(ids).map(::trackOf) }, 0)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        fun gone(text: String) = compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
        tab("Biblioteca"); tap("Álbumes"); scrollTo("Canción Animal"); tap("Canción Animal")
        scrollTo("Un Millón de Años Luz")
        tapDesc("Más opciones de Un Millón de Años Luz")
        seeSome("Información y copias")
        see("Ya está en este dispositivo")
        see("Ir al artista")
        assertEquals(0, compose.onAllNodesWithText("Ir al álbum").fetchSemanticsNodes().size)

        tap("Agregar a la cola")
        seeSome("Agregada a la cola")
        compose.waitUntil(15000) { idleMain(); player.queue.size == 4 }
        tap("Deshacer")
        compose.waitUntil(15000) { idleMain(); player.queue.size == 3 }
        assertEquals(ids, player.queue.map { it.info?.trackId })
        gone("Agregada a la cola")

        tapDesc("Más opciones de Un Millón de Años Luz")
        tap("Información y copias")
        seeSome("2 COPIAS")
        see("Suena esta")
        see("Unidas por título y artista. La primera copia suena porque ya está en este dispositivo.")
        back()
        gone("Suena esta")

        tapAction("Cuál copia suena")
        see("En 2 fuentes. La copia de este dispositivo suena primero.")
        see("Suena en 2 canciones")
        see("Suena en 1 canción")
        tap("Cuál copia suena")
        gone("Suena en 2 canciones")
        back()
        seeSome("Canción Animal")   // Atrás desde Reproducción vuelve al álbum

        tapDesc("Más opciones de Un Millón de Años Luz")
        tap("Ir al artista")
        see("Reproducir todo")
        tapDesc("Más opciones de Soda Stereo")
        see("Imagen del artista")
        see("Elegir una foto")
        back()
    }

    /** En español y a 360 dp, el nombre de la pestaña elegida entra entero en la barra («Biblioteca» salía «Bibliote»). */
    @Test fun selectedTabNameFits() {
        val selected = androidx.compose.runtime.mutableStateOf(MainTab.LIBRARY)
        compose.setContent { NimbeatTheme { BottomBar(selected.value, { selected.value = it }) } }
        MainTab.entries.filter { it.inMenu }.forEach { t ->
            compose.runOnUiThread { selected.value = t }
            val name = compose.activity.getString(t.label)
            compose.waitUntil(15000) {
                compose.mainClock.advanceTimeBy(50)
                compose.onAllNodes(hasText(name), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNode(hasText(name), useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
            // No hasVisualOverflow: con un texto simple Compose lo da por cierto siempre que le sobra ancho.
            val r = results.single()
            check(r.lineCount == 1 && r.multiParagraph.maxIntrinsicWidth <= r.size.width) {
                "\"$name\" no entra: necesita ${r.multiParagraph.maxIntrinsicWidth} y tiene ${r.size.width}"
            }
        }
    }

    /** Reproductor E (D-121) con una cola cargada (sin el motor): datos de la copia, paneles, cola editable y ruta de señal. */
    @Test fun playerScreen() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val tracks = runBlocking {
            val ids = library.dao.allTracks().first().sortedBy { it.number }.map { it.id }
            library.playablesOf(ids).map(::trackOf)
        }
        player.showQueueForTest(tracks, 0)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        openPlaying()
        see("(En) El Séptimo Día")
        see("Reproduciendo desde")
        seeSome("Canción Animal")
        seeSome("FLAC")
        compose.onNodeWithContentDescription("Me gusta").assertExists()
        shot("20-reproductor")
        tap("Cola")
        seeSome("SONANDO")
        see("DESPUÉS, DE CANCIÓN ANIMAL")
        shot("21-cola")
        // Bajar la segunda: queda tercera (la cola se edita sin motor porque no está sonando)
        scrollTo("Un Millón de Años Luz")
        // Las filas no traen ⋮ ni × (solo las agregadas a mano): lo demás está al mantener presionada.
        longPress("Un Millón de Años Luz", "Bajar Un Millón de Años Luz")
        tap("Bajar Un Millón de Años Luz")
        compose.waitUntil(5000) { idleMain(); player.queue.getOrNull(2)?.name == "Un Millón de Años Luz" }
        scrollTo("De Música Ligera")
        longPress("De Música Ligera", "Quitar De Música Ligera de la cola")
        tap("Quitar De Música Ligera de la cola")
        compose.waitUntil(5000) { idleMain(); player.queue.size == 2 }
        library.lyrics.online = false
        tap("Letras")
        see("Sin letra para esta canción")
        // Como en el prototipo, «Sonido» abre la hoja de Sonido; el ecualizador se abre desde su fila.
        tap("Sonido")
        see("Todos los ajustes de sonido ›")
        shot("22-sonido")
        tapAction("Abrir el ecualizador")
        scrollTo("Guardar como preset")
        shot("22b-ecualizador")
        back()
        see("Sonido")
        compose.onNodeWithContentDescription("Ruta de señal: sin datos").performClick()
        compose.waitForIdle()
        see("Del archivo al oído")
        shot("23-ruta-de-senal")
        back()
        see("Sonido")
        // Reproducir en (4a): el selector se abre encima y Atrás lo cierra.
        compose.onAllNodes(hasContentDescription("Sonido", substring = true) and hasClickAction())[0].performClick()
        compose.waitForIdle()
        see("Todos los ajustes de sonido ›")
        shot("24-reproducir-en")
        back()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Todos los ajustes de sonido ›").fetchSemanticsNodes().isEmpty() }
    }

    /** El Seek nuevo conserva semántica de barra, TalkBack puede moverlo y D-pad lo mueve de a 5 s. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun seekAccessibilityAndDpad() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val tracks = runBlocking {
            val ids = library.dao.allTracks().first().sortedBy { it.number }.map { it.id }
            library.playablesOf(ids).map(::trackOf)
        }
        val source = Player.Source(codec = "flac", dsd = false, sampleRate = 96_000, channels = 2, bits = 24,
            seconds = 318.0, lossless = true, floatSource = false, bitrate = 4_608_000, dsdMultiple = 0)
        val path = Player.Path(Player.Level.PATH_BIT_PERFECT, null, listOf(Player.Stage("Origen", "FLAC · 24 bit / 96 kHz · lossless")))
        player.showPlayingForTest(tracks, 0, 60.0, source, path, "FiiO Q11")
        player.onSeekForTest = {}
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        openPlaying()
        val seek = compose.onNode(hasContentDescription("Posición", substring = true))
        seek.assertExists()
        val node = seek.fetchSemanticsNode()
        val range = node.config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(60.0 / 318.0, range.current.toDouble(), 0.01)
        assertEquals("Posición ${Player.time(60.0)} de ${Player.time(318.0)}", node.config[SemanticsProperties.ContentDescription].single())
        seek.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0.5f) }
        compose.waitForIdle()
        assertEquals(159.0, player.positionSeconds(), 2.0)
        seek.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.waitForIdle()
        seek.performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        assertEquals(164.0, player.positionSeconds(), 2.0)
    }

    /** Historial de escucha (D-174): agrupación por día local, filas con fuente/hora y estado apagado con Turn on. */
    @Test fun listeningHistoryStatesAndGroups() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val now = System.currentTimeMillis()
        val ids = runBlocking { library.dao.allTracks().first().sortedBy { it.number }.map { it.id } }
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val a = library.dao.instancesOf(ids[0]).first()
            val b = library.dao.instancesOf(ids[1]).first()
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = a.sourceId, location = a.location, playedAt = now))
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = b.sourceId, location = b.location, playedAt = now - 86_400_000L))
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = a.sourceId, location = a.location, playedAt = now - 5 * 86_400_000L))
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = a.sourceId, location = "ya-no-existe", playedAt = now - 10 * 86_400_000L))
            val rows = library.dao.historyPage(100, 0).first()
            assertEquals(listOf(now, now - 86_400_000L, now - 5 * 86_400_000L, now - 10 * 86_400_000L), rows.map { it.playedAt })
            assertEquals(listOf(ids[0], ids[1], ids[0], null), rows.map { it.trackId })
        }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        tap("Historial de escucha")
        see("Lo que escuchaste hace poco")
        see("HOY"); see("AYER"); see("ESTA SEMANA")
        see("Ya no está en tu biblioteca")
        // Con el reloj cambiado, una fecha futura cuenta como hoy: ninguna reproducción queda sin mostrar.
        val today = java.time.LocalDate.of(2026, 12, 23)
        assertEquals(listOf(HistoryDay.TODAY, HistoryDay.TODAY, HistoryDay.YESTERDAY, HistoryDay.WEEK, HistoryDay.WEEK, HistoryDay.EARLIER),
            listOf(-3L, 0L, 1L, 2L, 6L, 7L).map { HistoryDay.of(today.minusDays(it), today) })
        shot("historial-datos")
        compose.runOnUiThread { library.setKeepHistory(false) }
        see("El historial de escucha está apagado")
        shot("historial-apagado")
        tap("Encender")
        see("HOY")
        library.clearHistory()
        compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText("Todavía no has escuchado nada").fetchSemanticsNodes().isNotEmpty() }
        shot("historial-vacio")
    }

    /** Las fechas siguen al país del teléfono; los decimales, solo al idioma (D-346). */
    private fun oldDate(expected: String) {
        val library = sampleLibrary()
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val at = java.time.LocalDateTime.of(2024, 12, 9, 12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = 1, location = "ya-no-existe", playedAt = at))
        }
        compose.setContent { NimbeatTheme { ListeningHistoryPage(library, SongActions({ _, _, _ -> }, {}, {}, {}, { _, _ -> }), onBack = {}) } }
        see(expected)
    }
    @Test @Config(qualifiers = "en-rGB") fun datesInTheUnitedKingdom() = oldDate("9 Dec 2024")
    @Test @Config(qualifiers = "en-rUS") fun datesInTheUnitedStates() = oldDate("Dec 9, 2024")
    @Test @Config(qualifiers = "es-rMX") fun datesInMexico() = oldDate("9 dic 2024")

    /**
     * You (paso 7): el perfil cambia solo el ReplayGain y volver a elegir el mismo no lo toca; volver de un resultado del
     * buscador conserva lo escrito; «Música descargada» abre Biblioteca con lo disponible sin conexión, y Atrás vuelve.
     */
    @Test fun youProfileSearchAndDownloads() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeProfile(ListenerProfile.AUDIOPHILE); selectLibrary(0) }
        player.changeReplayGain(Player.RgMode.TRACK)
        fun pick(name: String) {
            tap("Cambiar"); see("Tu perfil")
            compose.onNode(hasText(name) and androidx.compose.ui.test.isSelectable())
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
            see("Perfil $name activado")
            assertEquals(0, compose.onAllNodesWithText("Tu perfil").fetchSemanticsNodes().size)
        }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        seeSome("todo a la vista")
        pick("Audiófilo")
        assertEquals(Player.RgMode.TRACK, player.rgMode)
        pick("Esencial")
        assertEquals(ListenerProfile.ESSENTIAL, ui.profile)
        assertEquals(Player.RgMode.ALBUM, player.rgMode)
        seeSome("valores que funcionan")
        pick("Audiófilo")
        assertEquals(Player.RgMode.OFF, player.rgMode)

        compose.onNode(hasSetTextAction()).performTextReplacement("replaygain")
        see("RESULTADOS")
        tap("ReplayGain")
        compose.waitUntil(15000) { idleMain(); compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        back()
        see("RESULTADOS")
        compose.onNode(hasSetTextAction() and hasText("replaygain")).assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("")

        tap("Música descargada")
        see("Disponible sin conexión")
        back()
        seeSome("todo a la vista")
    }

    /** Cada entrada del buscador de Tú lleva a una página donde está esa opción, también en Esencial (D-272). */
    @Test fun settingsSearchLeadsToEachOption() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        player.quadDacPhone = true
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeProfile(ListenerProfile.ESSENTIAL); selectLibrary(0) }
        compose.runOnUiThread {
            player.localOutputs += Player.LocalOutput("usb:prueba", Player.LocalKind.USB, "FiiO Q11", 5, true)
            player.localOutputs += Player.LocalOutput("bt:00:11:22:33:44:55", Player.LocalKind.BLUETOOTH, "Sony WH-1000XM4", 7, true)
        }
        // Lo que se ve al llegar, cuando el título de la entrada no es el de la fila.
        val lands = mapOf(
            "Modo de salida" to "Ajustes de FiiO Q11", "Volumen" to "Ajustes de FiiO Q11", "DSD nativo o DoP" to "Ajustes de FiiO Q11",
            "Ajustes de cada DAC" to "Ajustes de FiiO Q11", "Reducir bits si el DAC no llega" to "Ajustes de FiiO Q11", "Cambiar el nombre de una salida" to "Opciones de cada salida",
            "Chromecast y DLNA" to "Buscar de nuevo", "AutoEQ" to "Busca tus audífonos en AutoEQ",
            "Artistas del álbum o de cada canción" to "Artistas según", "Biblioteca al abrir Nimbeat" to "Al abrir Nimbeat",
            "MQA" to "Buscar MQA en segundo plano", "Imágenes de los artistas" to "Imágenes de artistas de internet",
            "Tema" to "Sigue a tu teléfono", "Color de reposo" to "COLOR DE REPOSO",
            "Agregar carpeta de red" to "Carpeta de red", "Volumen digital y dither" to "Remuestreo", "Informe y registro" to "Informe",
        )
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        try {
            settingsIndex().forEach { entry ->
                waitFor { idleMain(); compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 1 }
                compose.onNode(hasSetTextAction()).performTextReplacement(entry.title)
                val hit = hasText(entry.title) and hasClickAction() and !hasSetTextAction() and !hasAnyAncestor(hasTestTag("menu"))
                waitFor { idleMain(); compose.onAllNodes(hit).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(hit)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForIdle()
                waitFor { idleMain(); compose.onAllNodesWithText("RESULTADOS").fetchSemanticsNodes().isEmpty() }
                // De las fuentes solo se comprueba que llegue a su página (paso 10): agregar es el + de arriba.
                if (entry.page == SettingsPage.Sources) waitFor { idleMain(); compose.onAllNodes(hasTestTag("sources-list")).fetchSemanticsNodes().isNotEmpty() }
                else try { scrollTo(lands[entry.title] ?: entry.title) } catch (e: Throwable) { throw AssertionError("«${entry.title}» no lleva a su opción", e) }
                back()
                waitFor { idleMain(); compose.onAllNodesWithText("RESULTADOS").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally { player.cancelBackgroundWorkForTest() }
    }

    /** Cada control del ecualizador sigue y hace lo suyo tras pasar al diseño del prototipo (D-273). */
    @Test fun equalizerKeepsEveryControl() {
        val player = Player(compose.activity)
        val dac = "usb:prueba"
        compose.runOnUiThread {
            player.localOutputs += Player.LocalOutput(dac, Player.LocalKind.USB, "FiiO Q11", 5, true)
            player.showOutputForTest(dac, Player.VolumeControl.HARDWARE, Player.Output.EXCLUSIVE, label = "FiiO Q11")
            player.updateDsp(app.nimbeat.player.Eq.Settings())
        }
        val sheets = Sheets()
        var autoEq = 0
        compose.setContent {
            NimbeatTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalSheets provides sheets) {
                    androidx.compose.foundation.layout.Box { EqualizerPage(player, {}, { autoEq++ }); SheetOverlay(sheets) }
                }
            }
        }
        fun closeSheet() { compose.runOnUiThread { sheets.close() }; waitFor { idleMain(); !sheets.open } }
        fun row(text: String) { scrollTo(text); tap(text) }
        compose.onNodeWithContentDescription("Ecualizador").performClick()
        assertTrue(player.dsp.eqOn)
        tap("Más claridad"); assertEquals("Más claridad", player.dsp.base); assertTrue(player.dsp.active)
        row("Preamplificación"); tap("Manual"); assertFalse(player.dsp.preset.autoPreamp); closeSheet()
        row("Todo a 0 dB"); assertTrue(player.dsp.preset.bands.all { it.gain == 0.0 })
        row("Crossfeed"); tap("Fuerte"); assertEquals(3, player.dsp.crossfeed)
        compose.runOnUiThread { player.updateDsp(player.dsp.copy(balance = 0.4)) }
        row("Balance"); tap("Centrar"); assertEquals(0.0, player.dsp.balance, 0.0); closeSheet()
        row("DSD"); tap("Nativo sin procesar"); assertFalse(player.dsp.dsdProcessed)
        row("Cómo funciona"); see("Cómo funciona"); closeSheet()
        row("Busca tus audífonos en AutoEQ"); assertEquals(1, autoEq)
        // Guardar uno propio y eliminarlo: pregunta antes, y lo que suena no cambia.
        row("Guardar como preset")
        compose.onNodeWithContentDescription("Nombre del preset").performTextInput("Mi noche")
        tap("Guardar")
        assertEquals(listOf("Mi noche"), player.userPresets.map { it.name }); assertEquals("Mi noche", player.dsp.base)
        row("Eliminar «Mi noche»"); assertEquals(1, player.userPresets.size); tap("Borrar")
        assertTrue(player.userPresets.isEmpty()); assertEquals("Mi noche", player.dsp.preset.name)
        // Paramétrico: agregar, cambiar el tipo y quitar.
        row("Paramétrico"); assertEquals(app.nimbeat.player.Eq.Kind.PARAMETRIC, player.dsp.preset.kind)
        val bands = player.dsp.preset.bands.size
        row("Agregar banda"); assertEquals(bands + 1, player.dsp.preset.bands.size)
        row("Notch"); assertEquals(app.nimbeat.player.Eq.Type.NOTCH, player.dsp.preset.bands.last().type)
        row("Quitar banda"); assertEquals(bands, player.dsp.preset.bands.size)
    }

    /** La página del DAC es la del DAC con que se abrió: sus ajustes guardados si no está en uso, y olvidarlo (D-273). */
    @Test fun dacPageStaysOnItsDac() {
        val player = Player(compose.activity)
        val dac = "usb:prueba"
        compose.runOnUiThread {
            player.localOutputs += Player.LocalOutput(dac, Player.LocalKind.USB, "FiiO Q11", 5, true)
            player.knownDacs[dac] = "FiiO Q11"
            player.showOutputForTest(dac, Player.VolumeControl.FIXED, Player.Output.EXCLUSIVE, label = "FiiO Q11")
        }
        val sheets = Sheets()
        var backs = 0
        compose.setContent {
            NimbeatTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalSheets provides sheets) {
                    androidx.compose.foundation.layout.Box { DacPage(player, { backs++ }); SheetOverlay(sheets) }
                }
            }
        }
        scrollTo("Fijo (Solo el DAC): usa la perilla del DAC")
        scrollTo("Nativo"); tap("Nativo"); assertEquals(Player.DsdPref.NATIVE, player.dsdPref)
        // Un solo interruptor para quitarle bits a lo que no cabe, apagado de entrada (D-292).
        val reduce = "Reducir bits si el DAC no llega"
        scrollTo(reduce); assertFalse(player.reduceBits)
        for (on in listOf(true, false, true)) { tap(reduce); compose.waitForIdle(); assertEquals(on, player.reduceBits) }
        // En uso no se olvida: lo explica y no se va.
        scrollTo("Olvidar este DAC"); tap("Olvidar este DAC")
        waitFor { idleMain(); sheets.open }
        assertEquals(0, backs); compose.runOnUiThread { sheets.close() }
        compose.runOnUiThread {
            player.localOutputs[0] = Player.LocalOutput(dac, Player.LocalKind.USB, "FiiO Q11", -1, false)
            player.showOutputForTest(Player.PHONE, Player.VolumeControl.ANDROID, label = "Teléfono")
        }
        scrollTo("Sin conectar")
        val phone = player.output
        scrollTo("Compartido"); tap("Compartido")
        assertEquals(Player.Output.SHARED, player.profileOf(dac).output); assertEquals(phone, player.output)
        compose.waitForIdle(); compose.onNodeWithText(reduce).assertDoesNotExist()   // solo cuenta en exclusivo
        scrollTo("Exclusivo"); tap("Exclusivo"); scrollTo(reduce)
        assertTrue(player.profileOf(dac).reduceBits)   // lo que se eligió para ese DAC, y se puede cambiar sin tenerlo conectado
        tap(reduce); assertFalse(player.profileOf(dac).reduceBits); assertTrue(player.reduceBits)
        scrollTo("Olvidar este DAC"); tap("Olvidar este DAC"); tap("Olvidar")
        assertEquals(1, backs); assertFalse(player.knownDacs.containsKey(dac))
    }

    /** Cada tipo de salida se pliega tocando su título, se recuerda al volver a abrir la app y se despliega (D-125). */
    @Test fun outputGroupsFoldAndAreRemembered() {
        val library = sampleLibrary()
        val ui = UiSettings(compose.activity).apply { finishSetup(); selectLibrary(0) }
        val audio = org.robolectric.Shadows.shadowOf(compose.activity.getSystemService(android.media.AudioManager::class.java))
        compose.runOnUiThread {
            listOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).forEach {
                audio.addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder().setType(it).build(), true)
            }
        }
        var player by androidx.compose.runtime.mutableStateOf(Player(compose.activity))
        /** El título de un grupo, con lo que dice TalkBack de su estado. */
        fun title(name: String, state: String) = hasText(name.uppercase()) and hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
        fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        fun toggle(name: String, from: String, to: String) {
            scrollToNodeOrFail(title(name, from))
            compose.onNode(title(name, from)).performClick()
            waitFor { idleMain(); has(title(name, to)) }
        }
        /** La tarjeta de una salida en la cuadrícula: con un botón de opción, a diferencia de su nombre en otros sitios. */
        val speaker = hasText("Altavoz del teléfono") and androidx.compose.ui.test.isSelectable() and !hasAnyAncestor(hasTestTag("sheet"))
        val bluetooth = hasText("robolectric") and androidx.compose.ui.test.isSelectable() and !hasAnyAncestor(hasTestTag("sheet"))
        fun open() { tab("Tú"); scrollTo("Sonido y salidas"); tap("Sonido y salidas"); see("SALIDAS") }
        compose.setContent { NimbeatTheme { androidx.compose.runtime.key(player) { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } } }
        try {
            open()
            waitFor { idleMain(); has(speaker) && has(bluetooth) }
            listOf("Altavoz", "Bluetooth", "En tu red").forEach { assertEquals(it, true, has(title(it, "Desplegado"))) }
            // Los tipos sin salidas no salen, salvo la red.
            listOf("DAC USB", "Con cable").forEach { assertEquals(it, false, has(hasText(it.uppercase()))) }
            see("Buscar de nuevo")

            toggle("Altavoz", "Desplegado", "Plegado")
            assertEquals(false, has(speaker))
            assertEquals(true, has(bluetooth))
            toggle("En tu red", "Desplegado", "Plegado")
            assertEquals(false, has(hasText("Buscar de nuevo")))
            // Plegada, la salida sigue en «Opciones de cada salida».
            scrollTo("Opciones de cada salida"); tap("Opciones de cada salida")
            waitFor { idleMain(); has(hasText("Altavoz del teléfono") and hasClickAction() and hasAnyAncestor(hasTestTag("sheet"))) }
            back(); back()

            // Otra vez desde cero: lo plegado sale de lo guardado.
            player.cancelBackgroundWorkForTest()
            compose.runOnUiThread { player = Player(compose.activity) }
            compose.waitForIdle()
            assertEquals(listOf("speaker", "net"), player.foldedKinds.toList())
            open()
            waitFor { idleMain(); has(bluetooth) }
            assertEquals(true, has(title("Altavoz", "Plegado")))
            assertEquals(false, has(speaker))
            back()

            // El buscador lleva a la red con el grupo a la vista, sin cambiar lo guardado.
            scrollTop()
            compose.onNode(hasSetTextAction()).performTextReplacement("Chromecast y DLNA")
            val hit = hasText("Chromecast y DLNA") and hasClickAction() and !hasSetTextAction()
            waitFor { idleMain(); has(hit) }
            compose.onNode(hit).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            see("Buscar de nuevo")
            assertEquals(true, has(title("En tu red", "Desplegado")))
            assertEquals(listOf("speaker", "net"), player.foldedKinds.toList())
            toggle("En tu red", "Desplegado", "Plegado")
            assertEquals(listOf("speaker", "net"), player.foldedKinds.toList())

            toggle("Altavoz", "Plegado", "Desplegado")
            waitFor { idleMain(); has(speaker) }
            toggle("En tu red", "Plegado", "Desplegado")
            see("Buscar de nuevo")
            assertEquals(emptyList<String>(), player.foldedKinds.toList())
        } finally { player.cancelBackgroundWorkForTest() }
    }

    /** Avanzado: plegado en Esencial (todo a un toque), abierto en Audiófilo; el perfil siempre a la vista (D-259, D-272). */
    @Test fun advancedFoldsInEssential() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeProfile(ListenerProfile.ESSENTIAL); selectLibrary(0) }
        val rows = listOf("Remuestreo", "DSD a PCM", "Reloj del DAC", "Quad DAC de LG", "Diagnóstico", "Prueba de salida directa")
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        scrollTo("Plegado en el perfil Esencial")
        tap("Avanzado")
        see("Opciones avanzadas")
        rows.forEach { assertEquals(it, 0, compose.onAllNodesWithText(it).fetchSemanticsNodes().size) }
        see("Tu perfil")
        tap("Opciones avanzadas")
        rows.forEach { see(it) }
        see("No está en este teléfono")
        see("Sin DAC USB conectado")
        tap("Tu perfil")
        compose.onNode(hasText("Audiófilo") and androidx.compose.ui.test.isSelectable())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText("Opciones avanzadas").fetchSemanticsNodes().isEmpty() }
        rows.forEach { see(it) }
    }

    /** Las filas de Ajustes cambian lo que dicen: valores de las hojas, interruptores y borrados con confirmación (D-272). */
    @Test fun settingsRowsDoWhatTheySay() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeProfile(ListenerProfile.AUDIOPHILE); selectLibrary(0) }
        player.changeReplayGain(Player.RgMode.OFF, untaggedDb = -6.0)
        fun open(page: String) { tab("Tú"); scrollTo(page); tap(page) }
        /** Elige [option] en la hoja que abre [row]. */
        fun choose(row: String, option: String) {
            scrollTo(row); tap(row)
            val o = hasText(option) and androidx.compose.ui.test.isSelectable()
            waitFor { idleMain(); compose.onAllNodes(o).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(o)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitFor { idleMain(); compose.onAllNodes(o).fetchSemanticsNodes().isEmpty() }
        }
        val switchOff = SemanticsMatcher("apagado o no disponible") { androidx.compose.ui.semantics.SemanticsProperties.Disabled in it.config }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }

        open("Reproducción")
        choose("Qué copia suena", "Primero la del teléfono"); assertEquals(false, library.preferQuality)
        choose("Qué copia suena", "La de mejor calidad"); assertEquals(true, library.preferQuality)
        scrollTo("Evitar saturación")
        compose.onNode(hasText("Evitar saturación") and switchOff).assertExists()   // sin ReplayGain no hace nada
        choose("ReplayGain", "Álbum"); assertEquals(Player.RgMode.ALBUM, player.rgMode)
        compose.onNode(hasText("Evitar saturación") and switchOff).assertDoesNotExist()
        choose("Ganancia de canciones sin etiquetas", "−3 dB"); assertEquals(-3.0, player.rgUntaggedDb, 0.0)
        choose("Si suena otra app", "Seguir reproduciendo"); assertEquals(false, player.pauseOnOtherApp)
        choose("Si suena otra app", "Pausar"); assertEquals(true, player.pauseOnOtherApp)
        choose("Pausa larga", "A los 15 min"); assertEquals(15, player.longPauseMinutes)
        choose("Pausa larga", "A los 5 min")
        back()

        open("Sonido y salidas")
        scrollTo("Crossfeed"); tap("Crossfeed"); assertEquals(2, player.dsp.crossfeed)
        tap("Crossfeed"); assertEquals(0, player.dsp.crossfeed)
        scrollTo("Mantener el DSD nativo")   // sin DAC USB no aplica
        compose.onNode(hasText("Mantener el DSD nativo") and switchOff).assertExists()
        choose("ReplayGain", "Apagado"); assertEquals(Player.RgMode.OFF, player.rgMode)
        back()

        open("Biblioteca")
        choose("Artistas según", "Los artistas de cada canción"); assertEquals(true, ui.artistsPerTrack)
        choose("Artistas según", "El artista del álbum"); assertEquals(false, ui.artistsPerTrack)
        choose("Al abrir Nimbeat", "Todas las fuentes"); assertEquals(false, ui.openLastLibrary)
        choose("Al abrir Nimbeat", "La última usada"); assertEquals(true, ui.openLastLibrary)
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            library.dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = 1, location = "x", playedAt = System.currentTimeMillis()))
        }
        scrollTo("Borrar el historial de escucha"); tap("Borrar el historial de escucha")
        see("¿Borrar el historial de escucha?"); tap("Cancelar")
        fun plays() = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.playCountSince(0).first() }
        assertEquals(1, plays())   // cancelar no borra
        tap("Borrar el historial de escucha"); see("¿Borrar el historial de escucha?")
        val clear = hasText("Borrar el historial de escucha") and hasClickAction() and hasAnyAncestor(hasTestTag("sheet"))
        compose.onNode(clear).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); plays() == 0 }
        see("Historial de escucha borrado")
        back()

        open("Almacenamiento")
        choose("Límite de la caché", "2 GB"); assertEquals(2048L, library.streamCacheLimitMb)
        choose("Calidad de las descargas", "Intermedia"); assertEquals(app.nimbeat.library.DownloadQuality.MID, library.downloadQuality)
        choose("Calidad de las descargas", "Máxima")
        back()

        open("Apariencia e idioma")
        see("Sigue a tu teléfono")
        tap("Oscuro"); assertEquals(ThemeMode.DARK, ui.themeMode)
        tap("Sistema"); assertEquals(ThemeMode.SYSTEM, ui.themeMode)
        scrollTo("Color según la portada"); val cover = ui.coverColor
        tap("Color según la portada"); assertEquals(!cover, ui.coverColor)
        tap("Color según la portada"); assertEquals(cover, ui.coverColor)
    }

    /** Letras (D-133): LRCLIB simulado, panel sincronizado, desfase, buscar otra, editar, sincronizar, quitar y Ajustes. */
    @Test fun lyricsScreens() {
        val synced = "[00:00.50]Estoy aquí sentado\n[00:04.00]esperando el séptimo día\n[00:08.00]sin novedad\n[00:12.00]y no hay nada más"
        fun item(id: Int, sync: Boolean) = org.json.JSONObject().put("id", id).put("trackName", "(En) El Séptimo Día").put("artistName", "Soda Stereo")
            .put("albumName", "Canción Animal").put("duration", 215).put("instrumental", false)
            .put("plainLyrics", synced.replace(Regex("\\[[^]]+]"), "")).put("syncedLyrics", if (sync) synced else org.json.JSONObject.NULL)
        val server = okhttp3.mockwebserver.MockWebServer()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/get") -> okhttp3.mockwebserver.MockResponse().setBody(item(1, true).toString())
                    path.startsWith("/api/search") -> okhttp3.mockwebserver.MockResponse().setBody(org.json.JSONArray().put(item(1, true)).put(item(2, false)).toString())
                    else -> okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val library = sampleLibrary(server.url("/api/").toString())
            val player = Player(compose.activity)
            val ui = UiSettings(compose.activity).apply { finishSetup() }
            val tracks = runBlocking {
                val ids = library.dao.allTracks().first().sortedBy { it.number }.map { it.id }
                library.playablesOf(ids).map(::trackOf)
            }
            player.showQueueForTest(tracks, 0, at = 8.5)   // suena la tercera línea
            compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
            openPlaying()
            tap("Letras")
            see("Estoy aquí sentado")
            // La línea que suena queda al centro del panel (antes quedaba abajo y no se veía lo que venía).
            compose.waitUntil(15000) {
                compose.waitForIdle()
                val line = compose.onNode(hasText("sin novedad")).fetchSemanticsNode()
                val panel = line.parent!!.boundsInRoot
                kotlin.math.abs(line.boundsInRoot.center.y - panel.center.y) < 4f
            }
            see("y no hay nada más")
            shot("47-letras")
            // Al final de la letra: de dónde salió y sus opciones.
            scrollTo("Letra de LRCLIB, sincronizada.")
            tap("Opciones de la letra")
            tap("Ajustar desfase ±")
            tap("Adelantar")
            seeSome("Desfase +0,25 s")
            shot("48-letras-desfase")
            // También desde el ⋮ de arriba.
            tapDesc("Más opciones de (En) El Séptimo Día")
            seeSome("Información y copias")   // la hoja llega después: antes, el texto del pie todavía está a la vista
            tap("Opciones de la letra")
            tap("Buscar otra en LRCLIB")
            see("Buscar letra")
            seeSome("Sincronizada")
            seeSome("Sin tiempos")
            shot("49-letras-buscar")
            back()
            see("Estoy aquí sentado")
            tapDesc("Más opciones de (En) El Séptimo Día")
            seeSome("Información y copias")   // la hoja llega después: antes, el texto del pie todavía está a la vista
            tap("Opciones de la letra")
            tap("Editar")
            seeSome("[00:04.00]esperando el séptimo día")
            shot("50-letras-editar")
            tap("Sincronizar")
            see("Toca Marcar justo cuando empieza cada línea.")
            see("Marcar línea 1")
            shot("51-letras-sincronizar")
            back()
            back()
            see("Estoy aquí sentado")
            tapDesc("Más opciones de (En) El Séptimo Día")
            seeSome("Información y copias")   // la hoja llega después: antes, el texto del pie todavía está a la vista
            tap("Opciones de la letra")
            tap("Quitar letra")
            see("Quitaste la letra")
            shot("52-letras-quitada")
            tab("Tú")
            scrollTo("Letras")
            tap("Letras")
            see("Buscar en LRCLIB")
            shot("53-letras-ajustes")
            scrollTo("Letras guardadas")
            tap("Letras guardadas")
            see("Quitadas")
            shot("54-letras-ajustes-abajo")
        } finally {
            server.shutdown()
        }
    }

    /** Tableta u horizontal (3d): el menú pasa a un riel y el reproductor a dos columnas. */
    @Config(qualifiers = "es-w900dp-h600dp-land-mdpi")
    @Test fun tabletLayout() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        scrollTo("Para redescubrir")
        shot("30-tableta-inicio")
        tab("Biblioteca")
        scrollTo("Canción Animal")
        shot("31-tableta-biblioteca")
        val tracks = runBlocking { library.playablesOf(library.dao.allTracks().first().map { it.id }).map(::trackOf) }
        player.showQueueForTest(tracks, 0)
        openPlaying()
        see("Reproduciendo desde")
        shot("32-tableta-reproductor")
    }

    /** D-154: el asistente de primer inicio, paso a paso, sin fuentes (aparece solo). En inglés, el idioma por defecto. */
    @Config(qualifiers = "en-w360dp-h760dp-xxhdpi")
    @Test fun setupWizard() {
        val library = Library(compose.activity, "clave", MemoryCredentials())
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity)
        fun snapBoth(name: String) {
            ui.changeThemeMode(ThemeMode.LIGHT); compose.waitForIdle(); shot("$name-light")
            ui.changeThemeMode(ThemeMode.DARK); compose.waitForIdle(); shot("$name-dark")
            ui.changeThemeMode(ThemeMode.LIGHT); compose.waitForIdle()
        }
        compose.runOnUiThread { player.localOutputs += Player.LocalOutput("usb:qa", Player.LocalKind.USB, "FiiO Q11", 9, true) }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        see("All your music.\nOne library.")
        shot("80-asistente-bienvenida")
        snapBoth("w0")
        tap("Get started")
        see("How do you like to listen?")
        snapBoth("w1")
        tap("Audiophile")
        shot("81-asistente-perfil")
        tap("Continue")
        see("Where is your music?")
        shot("82-asistente-fuentes")
        snapBoth("w2")
        tap("Continue without music")
        see("Where do you listen?")
        compose.runOnUiThread {
            player.selectOutput(Player.Output.EXCLUSIVE)
            player.selectVolumeMode(Player.VolumeMode.DAC)
            player.setDsdPreference(Player.DsdPref.DOP)
        }
        compose.waitForIdle()
        shot("83-asistente-sonido")
        snapBoth("w3")
        tap("Skip")
        see("Skip setup?")
        tap("Skip for now")
        see("Finish setting up")
        shot("w-resume")
        tap("Continue setup")
        see("Where do you listen?")
        tap("Continue")
        see("Make it yours")
        tap("Light")
        shot("84-asistente-apariencia-claro")
        ui.changeThemeMode(ThemeMode.SYSTEM); compose.waitForIdle()
        snapBoth("w4")
        ui.changeThemeMode(ThemeMode.SYSTEM); compose.waitForIdle()
        tap("Continue")
        see("Optional permissions")
        snapBoth("w4-permisos")
        ui.changeThemeMode(ThemeMode.SYSTEM); compose.waitForIdle()
        tap("See summary")
        see("You're all set")
        shot("85-asistente-resumen")
        snapBoth("w5")
        // Sin música en la biblioteca no hay minirreproductor (D-264): se vería solo mientras Room cuenta las canciones.
        val context = compose.activity
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Música", root = "/Musica", account = "a"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf("01.flac" to flac("TITLE=Uno")))) {}
        }
        tap("Start listening")
        assertEquals(true, ui.setupDone)
        // E9: el menú y el minirreproductor también en inglés.
        // F4: el nombre visible queda solo en la pestaña elegida; las demás conservan su descripción accesible.
        see("Home")
        for (label in listOf("Library", "Search", "You")) {
            check(compose.onAllNodes(hasContentDescription(label) and hasAnyAncestor(hasTestTag("menu")))
                .fetchSemanticsNodes().isNotEmpty()) { "Falta la pestaña accesible $label" }
        }
        seeSome("Nothing playing")
        shot("86-menu-en-ingles")
        ui.changeThemeMode(ThemeMode.SYSTEM)
    }

    private fun seenDesc(label: String) =
        compose.waitUntil(15000) { compose.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }

    /** D-276: «Skip» dice qué queda puesto y deja la tarjeta en Inicio, también al volver a abrir la app; «Not now» la quita. */
    @Config(qualifiers = "en-w360dp-h760dp-xxhdpi")
    @Test fun setupSkippedWaitsInHome() {
        val library = Library(compose.activity, "clave", MemoryCredentials())
        val player = Player(compose.activity)
        var ui by androidx.compose.runtime.mutableStateOf(UiSettings(compose.activity))
        compose.setContent { NimbeatTheme { androidx.compose.runtime.key(ui) { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } } }
        see("Get started")
        // Sin DAC: el perfil sugerido es Essential, y saltar desde la bienvenida lo deja puesto con su ReplayGain.
        assertEquals(null, ui.profile)
        tap("I'll set it up later")
        see("Finish setting up")
        assertEquals(ListenerProfile.ESSENTIAL, ui.profile)
        assertEquals(Player.RgMode.ALBUM, player.rgMode)
        seeSome("0 of 5 steps done")
        // Al abrir la app otra vez sigue en Inicio, no en el asistente.
        compose.runOnUiThread { ui = UiSettings(compose.activity) }
        see("Finish setting up")
        assertEquals(false, ui.setupOpen)
        tap("Continue setup")
        see("How do you like to listen?")
        tap("Continue")
        see("Where is your music?")
        tap("Skip")
        seeSome("Essential profile")
        tap("Keep going")
        see("Where is your music?")
        tap("Skip")
        tap("Skip for now")
        seeSome("1 of 5 steps done")
        tap("Not now")
        seeSome("You can run setup again")
        assertEquals(true, ui.setupDone)
        assertEquals(0, compose.onAllNodesWithText("Finish setting up").fetchSemanticsNodes().size)
    }

    /** D-154: cerrada la app a mitad, al abrirla pregunta si seguir en el paso guardado; «Start over» no borra lo elegido. */
    @Config(qualifiers = "en-w360dp-h760dp-xxhdpi")
    @Test fun setupClosedMidwayComesBack() {
        val library = Library(compose.activity, "clave", MemoryCredentials())
        val player = Player(compose.activity)
        UiSettings(compose.activity).apply { openSetup(); chooseProfile(ListenerProfile.AUDIOPHILE, player, this); changeSetupStep(3) }
        var ui by androidx.compose.runtime.mutableStateOf(UiSettings(compose.activity))
        compose.setContent { NimbeatTheme { androidx.compose.runtime.key(ui) { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } } }
        see("Welcome back")
        see("You stopped at Sound, step 3 of 5. Everything you chose is saved.")
        tap("Continue setup")
        see("Where do you listen?")
        compose.runOnUiThread { ui = UiSettings(compose.activity) }
        see("Welcome back")
        tap("Start over")
        see("Get started")
        assertEquals(ListenerProfile.AUDIOPHILE, ui.profile)
        assertEquals(0, ui.setupStep)
    }

    /** D-276: conectar una fuente se hace dentro del asistente y Atrás vuelve al paso de Fuentes, no a Ajustes. */
    @Config(qualifiers = "en-w360dp-h760dp-xxhdpi")
    @Test fun setupConnectsSourcesAndReturns() {
        val library = Library(compose.activity, "clave", MemoryCredentials())
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { changeSetupStep(2); openSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        see("Where is your music?")
        see("Continue without music")
        for ((row, page) in listOf("Your server" to "Connect a server", "Network folder" to "Network folder", "Tidal" to "Tidal")) {
            tap(row)
            see(page)
            compose.waitUntil(15000) { compose.onAllNodesWithText("Where is your music?").fetchSemanticsNodes().isEmpty() }
            back()
            see("Where is your music?")
            assertEquals(2, ui.setupStep)
        }
        tap("Dropbox")
        see("Connect Dropbox")
        back()
        see("Where is your music?")
        // Lo que ya está conectado se ve con sus canciones, y el botón deja de decir «sin música».
        val context = compose.activity
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Ana · /Musica", root = "/Musica", account = "a"))
            Scanner(library.db, ArtStore(context)).scan(id, Fake(mapOf("01.flac" to flac("TITLE=Uno"), "02.flac" to flac("TITLE=Dos")))) {}
        }
        see("2 songs from 1 source")
        see("Continue")
        seenDesc("Added")
        back()
        see("How do you like to listen?")
    }

    /**
     * «Run setup again» con la app ya configurada: parte de lo que hay, sin cambiarlo por abrirlo, y muestra los valores de
     * verdad del DAC (antes, el volumen automático se veía como «Software» y el DSD automático, como «PCM»).
     */
    @Config(qualifiers = "en-w360dp-h760dp-xxhdpi")
    @Test fun setupAgainKeepsWhatIsSet() {
        val library = Library(compose.activity, "clave", MemoryCredentials())
        val player = Player(compose.activity)
        compose.runOnUiThread { player.localOutputs += Player.LocalOutput("usb:qa", Player.LocalKind.USB, "FiiO Q11", 9, true) }
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        player.changeReplayGain(Player.RgMode.AUTO)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        see("Welcome to Nimbeat")
        compose.runOnUiThread { ui.openSetup() }
        seeSome("Set up again")
        assertEquals(0, compose.onAllNodesWithText("Skip").fetchSemanticsNodes().size)
        tap("Continue"); see("Where is your music?")
        tap("Continue without music"); see("Where do you listen?")
        // Nunca eligió perfil: abrir y avanzar no le pone uno ni le cambia el ReplayGain.
        assertEquals(null, ui.profile)
        assertEquals(Player.RgMode.AUTO, player.rgMode)
        assertEquals(Player.Output.AUTO, player.output)
        assertEquals("Automatic elegido en USB, volumen, DSD y ReplayGain", 4,
            compose.onAllNodes(hasText("Automatic") and androidx.compose.ui.test.isSelected()).fetchSemanticsNodes().size)
        back(); back(); back()
        seeSome("already saved")
        assertEquals(false, ui.setupOpen)
        assertEquals(true, ui.setupDone)
    }

    /** D-151: el modo claro de verdad, en las pantallas principales. */
    @Test fun lightTheme() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(ThemeMode.LIGHT) }
        try {
            compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        see("Tu biblioteca")
            shot("90-claro-inicio")
            tab("Biblioteca")
            scrollTo("Canción Animal")
            shot("91-claro-biblioteca")
            tab("Tú")
            shot("92-claro-tu")
            val tracks = runBlocking { library.playablesOf(library.dao.allTracks().first().map { it.id }).map(::trackOf) }
            player.showQueueForTest(tracks, 0)
            openPlaying()
            see("Reproduciendo desde")
            shot("93-claro-reproduciendo")
        } finally {
            ui.changeThemeMode(ThemeMode.SYSTEM)
        }
    }

    /** Buscar recuerda el texto y los resultados al volver de un álbum (otra pestaña) con Atrás. */
    @Test fun searchKeepsItsQueryAfterBack() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Buscar")
        compose.onNode(hasSetTextAction()).performTextInput("animal")
        tap("Canción Animal")
        see("Aleatorio")
        back()
        seeSome("Canción Animal")
        compose.onNode(hasSetTextAction() and hasText("animal")).assertExists()
        shot("43-buscar-al-volver")
    }

    /** D-144: mantener presionada una canción abre sus metadatos; ⋮ ofrece descargarla sola. */
    @Test fun songInfoAndSingleDownload() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Buscar")
        compose.onNode(hasSetTextAction()).performTextInput("animal")
        tap("Canción Animal")
        scrollTo("Un Millón de Años Luz")
        longPress("Un Millón de Años Luz", until = "ETIQUETAS")
        see("ETIQUETAS")
        seeSome("Soda Stereo/Canción Animal/02.flac")
        seeSome("Se transmite al reproducir")
        shot("62-informacion-cancion")
        back()
        tapDesc("Más opciones de Un Millón de Años Luz")
        compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText("Información y copias").fetchSemanticsNodes().isNotEmpty() }
        check(compose.onAllNodesWithText("Descargar").fetchSemanticsNodes().isNotEmpty())   // Descargar sigue en el menú de la canción
        shot("63-menu-cancion")
        // En Buscar la fila no trae el estado de descarga: se consulta al abrir ⋮ y también ofrece Descargar.
        tap("Información y copias")   // reemplaza el menú (y abre la información otra vez)
        compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText("ETIQUETAS").fetchSemanticsNodes().isNotEmpty() }
        back()
        back()
        seeSome("Un Millón de Años Luz")
        tapDesc("Más opciones de Un Millón de Años Luz")
        compose.waitUntil(15000) { idleMain(); compose.onAllNodesWithText("Descargar").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Información y copias").assertExists()
        shot("64-menu-cancion-buscar")
    }

    /**
     * La página de una playlist (paso 11): ordenar arrastrando el asa, quitar con «Deshacer», volver al mismo lugar, mantener
     * presionada, agregar sus canciones a otra o a una nueva, y borrarla con confirmación.
     */
    @Test fun playlistPageActions() {
        val library = sampleLibrary()
        val ids = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.allTracks().first().sortedBy { it.number }.map { it.id } }
        val ruta = runBlocking { library.playlists.create("Ruta", ids) }
        val otra = runBlocking { library.playlists.create("Otra") }
        fun titles(id: Long) = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.playlistItemEntities(id) }.map { it.title }
        val before = titles(ruta)
        assertEquals(3, before.size)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Biblioteca"); tap("Playlists")
        scrollTo("Ruta") { tap("Álbumes"); tap("Playlists") }
        tap("Ruta")
        see(before[0])
        waitFor { idleMain(); compose.onAllNodes(hasContentDescription("Calidad:", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        // La primera baja dos lugares; se guarda al soltar.
        val row = 60 * compose.activity.resources.displayMetrics.density
        compose.onNode(hasContentDescription("Mover ${before[0]}")).performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, row / 4)) }; up() }
        val moved = listOf(before[1], before[2], before[0])
        waitFor { idleMain(); titles(ruta) == moved }
        // Quitar y deshacer: vuelve a su lugar.
        tapDesc("Más opciones de ${before[2]}"); tap("Quitar de la playlist")
        waitFor { idleMain(); titles(ruta).size == 2 }
        seeSome("Quitaste \"${before[2]}\"")
        tap("Deshacer")
        waitFor { idleMain(); titles(ruta) == moved }
        longPress(before[1], "ETIQUETAS")
        back()
        // A otra playlist y a una nueva, desde el ⋮.
        tapDesc("Más opciones de la playlist"); tap("Agregar a otra playlist…")
        see("Agregar 3 canciones a…")
        compose.onAllNodes(hasText("Otra") and hasAnyAncestor(hasTestTag("sheet")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); titles(otra) == moved }
        seeSome("Agregado a \"Otra\"")
        tapDesc("Más opciones de la playlist"); tap("Agregar a otra playlist…")
        see("Agregar 3 canciones a…")
        compose.onAllNodes(hasText("Nueva playlist") and hasAnyAncestor(hasTestTag("sheet")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        see("Crear")
        assertTrue(compose.onNode(hasText("Crear") and hasClickAction()).fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled))   // sin nombre
        compose.onNode(hasSetTextAction()).performTextInput("Tercera")
        tap("Crear")
        waitFor { idleMain(); runBlocking { library.playlists.all().first() }.any { it.name == "Tercera" && it.items == 3 } }
        // Borrar pregunta antes.
        tapDesc("Más opciones de la playlist"); tap("Borrar playlist")
        see("¿Borrar \"Ruta\"?")
        tap("Cancelar")
        assertEquals(3, titles(ruta).size)
        tapDesc("Más opciones de la playlist"); tap("Borrar playlist"); see("¿Borrar \"Ruta\"?"); tap("Borrar playlist")
        waitFor { idleMain(); runBlocking { library.playlists.all().first() }.none { it.name == "Ruta" } }
        see("Tercera")   // de vuelta en la pestaña
    }

    /** Al volver a una playlist larga, queda donde estaba (D-134). */
    @Test fun playlistKeepsItsPlace() {
        val library = sampleLibrary()
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.playlists.create("Larga")
            library.dao.insertPlaylistItems(List(40) { app.nimbeat.library.db.PlaylistItemEntity(playlistId = id, position = it, title = "Canción número $it", artist = "Nadie") })
            library.playlists.add(id, library.dao.allTracks().first().map { it.id }).join()
        }
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Biblioteca"); tap("Playlists")
        scrollTo("Larga") { tap("Álbumes"); tap("Playlists") }
        tap("Larga")
        scrollTo("Un Millón de Años Luz")
        tapDesc("Más opciones de Un Millón de Años Luz"); tap("Ir al álbum")
        seeSome("Suena desde")
        back()
        see("Canción número 39")
    }

    /** Escanea [files] en una fuente nueva de [library]. */
    private fun addMusic(library: Library, files: Map<String, ByteArray>) {
        val art = ArtStore(compose.activity)   // la actividad solo se puede pedir en el hilo de la prueba
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val id = library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Otra", root = "/Otra", account = "b"))
            Scanner(library.db, art).scan(id, Fake(files)) {}
        }
    }

    /** Dónde está [text] en la pantalla (el borde de arriba, en px). */
    private fun topOf(text: String): Float {
        val all = compose.onAllNodesWithText(text)
        return all.fetchSemanticsNodes().indices.first { all[it].isDisplayed() }.let { all[it].fetchSemanticsNode().boundsInRoot.top }
    }

    /** Al volver a un álbum largo, queda donde estaba (D-134). */
    @Test fun albumKeepsItsPlace() {
        val library = sampleLibrary()
        addMusic(library, (1..40).associate { "Largo/$it.flac" to flac("TITLE=Pista $it", "ARTIST=Nadie", "ALBUM=Disco largo", "TRACKNUMBER=$it") })
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Biblioteca"); tap("Álbumes")
        scrollTo("Disco largo"); tap("Disco largo")
        scrollTo("Pista 25")
        val before = topOf("Pista 25")
        tapDesc("Más opciones de Pista 25"); tap("Ir al artista")
        seeSome("1 álbum")
        back()
        see("Pista 25")
        assertEquals(before, topOf("Pista 25"), 1f)
    }

    /** Al volver a un artista, queda donde estaba (D-134): entre sus álbumes y entre sus canciones en otros álbumes, que llegan aparte. */
    @Test fun artistKeepsItsPlace() {
        val library = sampleLibrary()
        addMusic(library, (1..12).associate { "Nadie/$it.flac" to flac("TITLE=Tema $it", "ARTIST=Nadie", "ALBUM=Disco %02d".format(it), "TRACKNUMBER=1") } +
            (1..30).associate { "Varios/$it.flac" to flac("TITLE=Suelta $it", "ARTIST=Nadie", "ALBUMARTIST=Compilado", "ALBUM=Reunión", "TRACKNUMBER=$it") })
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeArtistsPerTrack(true) }
        val player = Player(compose.activity)
        try {
            compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
            tab("Biblioteca"); tap("Artistas")
            scrollTo("Nadie"); tap("Nadie")
            scrollTo("Disco 09")
            val album = topOf("Disco 09")
            tap("Disco 09")
            seeSome("Suena desde")
            back()
            see("Disco 09")
            assertEquals(album, topOf("Disco 09"), 1f)
            scrollTo("Suelta 20")
            val song = topOf("Suelta 20")
            tapDesc("Más opciones de Suelta 20"); tap("Ir al álbum")
            seeSome("Suena desde")
            back()
            see("Suelta 20")
            assertEquals(song, topOf("Suelta 20"), 1f)
        } finally { ui.changeArtistsPerTrack(false) }
    }

    /** Biblioteca › Carpetas dice la cuenta y la carpeta como las lee una persona, no el identificador de Dropbox ni la dirección de Android. */
    @Test fun foldersShowReadableNames() {
        val library = sampleLibrary()
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            library.dao.insertSource(SourceEntity(kind = SourceKind.DROPBOX, name = "Ana · /Discos", root = "/Discos", account = "dbid:AAAinventado-0123"))
            library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Music", root = "content://com.android.externalstorage.documents/tree/primary%3AMusic"))
            library.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Jazz", root = "content://com.android.externalstorage.documents/tree/0000-1111%3AMusic%2FJazz"))
        }
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Biblioteca"); tap("Carpetas")
        // Cada fila: el nombre de la fuente y, debajo, su cuenta y su carpeta.
        fun row(name: String): List<String> {
            val m = hasText(name) and hasClickAction() and !androidx.compose.ui.test.isSelectable()
            waitFor { idleMain(); compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
            return compose.onAllNodes(m)[0].fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        }
        assertEquals(listOf("Ana · /Discos", "Ana · /Discos"), row("Ana · /Discos"))
        assertEquals(listOf("Music", "Almacenamiento interno › Music"), row("Music"))
        assertEquals(listOf("Jazz", "Tarjeta SD › Music/Jazz"), row("Jazz"))
    }

    /** Importar (paso 11): el enlace compartido desde otra app abre la hoja y se importa solo; desde la pestaña, la hoja se cierra y el avance queda en ella. */
    @Test fun importsFromSheetAndShare() {
        val library = sampleLibrary()
        val links = FakeLinks().apply { next = next.copy(items = next.items.drop(1) + Candidate("Un Millón de Años Luz", "Soda Stereo")) }
        library.playlists.javaClass.getDeclaredField("reader").apply { isAccessible = true }.set(library.playlists, links)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        val link = "https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U"
        compose.runOnUiThread { IncomingLink.text.value = "Escucha esta playlist: $link" }
        see("Importar una playlist")
        seeSome("1 de 3 encontradas.")
        // «Listo» de la hoja la cierra y quita el aviso.
        compose.onAllNodes(hasText("Listo") and hasAnyAncestor(hasTestTag("sheet")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isEmpty() }
        see("Clásicos")   // en la pestaña Playlists
        // El mismo enlace, a mano: ya está importada.
        tap("Importar")
        see("Importar una playlist")
        val button = hasText("Importar") and hasClickAction() and hasAnyAncestor(hasTestTag("sheet"))
        compose.onNode(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        see("Copia el enlace con Compartir › Copiar enlace")   // vacío: dice cómo conseguirlo
        compose.onNode(hasSetTextAction()).performTextInput(link)
        seeSome("La playlist completa")
        compose.onNode(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isEmpty() }
        seeSome("Ya importaste \"Clásicos\"")
        tap("Abrir")
        seeSome("1 de 3 encontradas")
        assertEquals(1, runBlocking { library.playlists.all().first() }.size)
    }

    /**
     * Calidades de descarga (D-148): la hoja al descargar un álbum (con el tamaño de cada calidad), Ajustes › Descargas
     * (la calidad por defecto, lo descargado por calidad y "Convertir lo descargado") y la línea de la playlist.
     */
    @Test fun downloadQualityScreens() {
        val library = sampleLibrary()
        library.converter = null
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val ids = runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.allTracks().first().sortedBy { it.number }.map { it.id } }
        runBlocking { library.playlists.create("Para el auto", ids) }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Biblioteca")
        tap("Álbumes")
        scrollTo("Canción Animal")
        tap("Canción Animal")
        tapDesc("Más opciones de Canción Animal")
        tap("Descargar el álbum")
        see("Intermedia")
        see("Intermedia")
        see("Bajo espacio")
        seeSome("3 canciones por bajar")
        shot("70-descargar-calidad")
        tap("Bajo espacio")
        val confirm = compose.onAllNodes(hasText("Descargar") and hasClickAction())
        confirm[confirm.fetchSemanticsNodes().size - 1].performClick()
        compose.waitForIdle()
        // Se pusieron en la cola (aquí no hay Dropbox de verdad: se dan por bajadas en Máxima a mano).
        waitFor { library.downloads.state.value.let { it.queued > 0 || it.failed > 0 } }
        waitFor(30000) { library.downloads.state.value.queued == 0 }
        val cache = compose.activity.cacheDir
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            library.dao.allTracks().first().forEach { t ->
                val i = library.dao.instancesOf(t.id).first()
                val f = java.io.File(cache, "dl-${i.id}.flac").apply { writeBytes(ByteArray(1000)) }
                library.dao.insertOffline(app.nimbeat.library.db.OfflineEntity(i.id, f.path, i.rev, f.length(), 0, quality = "max"))
            }
        }
        back()

        // La playlist: cuántas hay descargadas y en qué calidad.
        tap("Playlists")
        scrollTo("Para el auto") { tap("Álbumes"); tap("Playlists") }
        tap("Para el auto")
        seeSome("Descargadas 3 de 3 · Máxima · por defecto")
        shot("71-playlist-descargas")
        back()

        // Ajustes › Descargas: elegir Bajo espacio ofrece pasar lo descargado.
        tab("Tú")
        val node = hasText("Almacenamiento") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
        waitFor { idleMain(); scrollToNode(node) }   // You muestra un esqueleto mientras lee la biblioteca
        compose.onAllNodes(node)[0].performClick()
        compose.waitForIdle()
        see("Calidad de las descargas")
        tap("Calidad de las descargas")
        tap("Bajo espacio")
        assertEquals(app.nimbeat.library.DownloadQuality.LOW, library.downloadQuality)
        see("Bajo espacio")
        tap("Descargas")
        see("Convertir lo descargado a Bajo espacio")
        shot("72-ajustes-descargas")
        tap("Convertir lo descargado a Bajo espacio")
        see("¿Pasar todo a Bajo espacio?")
        shot("73-convertir-descargas")
        tap("Cancelar")
    }

    /** La página de Tidal mide su verificación en 100vh: con otro alto que MATCH_PARENT la vista web la deja en 0. */
    @Test fun tidalLoginPageFillsItsSpace() {
        val library = Library(compose.activity, "clave", MemoryCredentials(), tidalKeys = app.nimbeat.library.tidal.TidalKeys("d", "ds", "p", "ps"))
        compose.setContent { NimbeatTheme { TidalWebPage(library, onBack = {}, onDone = {}, onCode = {}) } }
        compose.waitForIdle()
        fun find(v: android.view.View): android.webkit.WebView? = v as? android.webkit.WebView
            ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val web = find(compose.activity.window.decorView) ?: throw AssertionError("No hay vista web")
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, web.layoutParams.height)
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, web.layoutParams.width)
    }

    @Test fun tidalWithoutClientKeysShowsSetupHint() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        tap("Fuentes")
        tapDesc("Agregar una fuente")
        // La hoja no es una lista perezosa (scrollTo no la mueve) y la fila de Tidal queda bajo el borde: se pulsa por semántica.
        compose.onNode(hasText("Sin configurar en este APK") and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        seeSome("Este APK no tiene ningún método de acceso a Tidal configurado")
        assertEquals(0, compose.onAllNodesWithText("Conectar Tidal").fetchSemanticsNodes().size)
    }

    /** Fuentes avisa de cada una que pide iniciar sesión y «Reconectar» lleva a donde se arregla; quitar una la borra tras confirmar. */
    @Test fun sourcesOfferReconnect() {
        val library = sampleLibrary()
        val dropbox = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            library.dao.insertSource(SourceEntity(kind = SourceKind.SMB, name = "NAS", root = "smb://nas/musica", account = "ana", lastError = "Usuario o clave no válidos"))
            library.dao.sources().first { it.kind == SourceKind.DROPBOX }.also { library.dao.updateSource(it.copy(lastError = app.nimbeat.library.dropbox.DropboxSource.RECONNECT)) }
        }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        val reconnect = hasText("Reconectar") and hasClickAction() and hasAnyAncestor(hasTestTag("sources-list"))
        fun openSources() {
            tab("Tú"); tap("Fuentes")
            waitFor { idleMain(); compose.onAllNodes(reconnect).fetchSemanticsNodes().size == 2 }
        }
        openSources()
        seeSome("Dropbox pide volver a iniciar sesión")
        seeSome("NAS pide volver a iniciar sesión")
        // Dropbox, con más canciones, va primero: abre el navegador y la página queda esperando.
        compose.onAllNodes(reconnect)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); library.dropbox.state.value == app.nimbeat.library.dropbox.DropboxConnector.State.Waiting }
        see("Esperando el login de Dropbox en el navegador…")
        library.dropbox.reset()
        // La carpeta de red vuelve a pedir la clave, con su dirección ya puesta.
        compose.onAllNodes(reconnect)[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        see("Volver a conectar NAS")
        seeSome("smb://nas/musica")
        back()
        waitFor { idleMain(); compose.onAllNodes(reconnect).fetchSemanticsNodes().size == 2 }
        val row = hasText("Dropbox") and hasText("Vuelve a iniciar sesión") and hasClickAction()
        scrollToNodeOrFail(row)
        compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        see("Reconectar")
        scrollTo("Quitar Dropbox")
        tap("Quitar Dropbox")
        seeSome("Tus archivos no se tocan")
        compose.onAllNodes(hasText("Quitar Dropbox") and hasClickAction() and hasAnyAncestor(hasTestTag("sheet")))[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor { idleMain(); runBlocking(kotlinx.coroutines.Dispatchers.IO) { library.dao.source(dropbox.id) } == null }
        waitFor { idleMain(); compose.onAllNodes(reconnect).fetchSemanticsNodes().size == 1 }   // y vuelve a la lista
    }

    /** Ajustes › Fuentes: conectar un servidor (Subsonic, Plex) y agregar una carpeta de red (D-135). */
    @Test fun serverAndNetworkPages() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        tap("Fuentes")
        tapDesc("Agregar una fuente")
        see("Tu servidor")
        shot("40-fuentes")
        tap("Tu servidor")
        see("Navidrome / Subsonic")
        seeSome("Probar")
        shot("41-conectar-servidor")
        tap("Plex")
        see("Iniciar sesión en Plex")
        back()
        tapDesc("Agregar una fuente")
        see("Carpeta de red")
        tap("Carpeta de red")
        see("SMB")
        seeSome("Probar y elegir carpeta")
        shot("42-carpeta-de-red")
        tap("SFTP")
        seeSome("huella")
        back()
        see("Fuentes")
    }

    /** D-137: la prueba de la salida directa se abre desde Diagnóstico y, sin el motor nativo (JVM), no se cae. */
    @Test fun directProbePage() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        scrollTo("Avanzado")
        tap("Avanzado")
        scrollTo("Diagnóstico")
        tap("Diagnóstico")
        scrollTo("Prueba de salida directa")
        shot("44-diagnostico")
        tap("Prueba de salida directa")
        see("Abrir ajustes Hi-Fi")
        see("Funciones del sistema")
        see("No se pudo cargar el motor")
        shot("45-salida-directa")
        scrollTo("COMPROBAR CON ADB")
        see("Directo · 24 bit")
        shot("46-salida-directa-intentos")
        back()
        see("Prueba de salida directa")
        see("Informe")
    }

    /** D-138: con audífonos con cable en un LG con Quad DAC, Salidas muestra la salida directa y se puede apagar. */
    @Test fun btCodecCard() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        fun m(vararg hz: Int) = hz.fold(0) { a, r -> a or app.nimbeat.player.BtCodecs.rateMask(r) }
        val B = app.nimbeat.player.BtCodecs.Companion
        val ldac = app.nimbeat.player.BtCodecs.Config(B.LDAC, m(44_100, 48_000, 88_200, 96_000), 0x1 or 0x2 or 0x4, 0x2, 0)
        val aac = app.nimbeat.player.BtCodecs.Config(B.AAC, m(44_100, 48_000), 0x1, 0x2, 0)
        val sbc = app.nimbeat.player.BtCodecs.Config(B.SBC, m(44_100, 48_000), 0x1, 0x3, 0)
        val current = app.nimbeat.player.BtCodecs.Config(B.LDAC, m(96_000), 0x2, 0x2, 1003L)
        player.bt.testStatus = { app.nimbeat.player.BtCodecs.Status(current, listOf(sbc, aac, ldac), listOf(sbc, aac, ldac)) }
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        try {
                compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
            compose.runOnUiThread {
                player.localOutputs += Player.LocalOutput("bt:00:11:22:33:44:55", Player.LocalKind.BLUETOOTH, "Sony WH-1000XM4", 7, true)
            }
            tab("Tú")
            val salidas = hasText("Sonido y salidas") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
            scrollToNodeOrFail(salidas)
            compose.onAllNodes(salidas)[0].performClick()
            compose.waitForIdle()
            scrollTo("Códec Bluetooth")
            tap("Códec Bluetooth")   // la fila de los audífonos conectados abre su hoja
            see("Ahora: LDAC adaptativo · 24 bit / 96 kHz")
            tap("Fijo")
            compose.waitForIdle()
            assertEquals(app.nimbeat.player.BtProfile.Mode.FIXED, player.btProfileOf("bt:00:11:22:33:44:55").mode)
            see("Calidad LDAC")
            see("Frecuencia")
            see("Aplicar ahora")
            tap("990")
            compose.waitForIdle()
            assertEquals(1000L, player.btProfileOf("bt:00:11:22:33:44:55").ldac)
            see("Aplicar ahora")
            shot("48-bt-codec")
        } finally { player.cancelBackgroundWorkForTest() }
    }

    @Test fun quadDacCard() {
        val library = sampleLibrary()
        val player = Player(compose.activity)
        player.quadDacPhone = true
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val audio = org.robolectric.Shadows.shadowOf(compose.activity.getSystemService(android.media.AudioManager::class.java))
        compose.runOnUiThread {
            audio.addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                .setType(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build(), true)
            audio.addOutputDevice(org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                .setType(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build(), true)
        }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        tab("Tú")
        val salidas = hasText("Sonido y salidas") and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
        scrollToNodeOrFail(salidas)
        compose.onAllNodes(salidas)[0].performClick()
        compose.waitForIdle()
        see("SALIDAS")
        scrollTo("Opciones de cada salida")
        tap("Opciones de cada salida")
        val row = hasText("Audífonos con cable") and hasClickAction() and hasAnyAncestor(hasTestTag("sheet"))
        waitFor { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        see("Encendido · con audífonos con cable")
        tap("Quad DAC de LG")
        see("Usar la salida directa")
        shot("47-quad-dac")
        assertEquals(true, player.quadDirect)
        tap("Usar la salida directa")
        compose.waitForIdle()
        assertEquals(false, player.quadDirect)
        tap("Usar la salida directa")
        assertEquals(true, player.quadDirect)
        // La misma hoja, desde Avanzado.
        back(); back()
        scrollTo("Avanzado")
        tap("Avanzado")
        scrollTo("Quad DAC de LG")
        tap("Quad DAC de LG")
        see("Usar la salida directa")
    }
}
