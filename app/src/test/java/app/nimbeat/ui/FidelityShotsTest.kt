package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.longClick
import app.nimbeat.library.CopyMode
import app.nimbeat.library.Library
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.scan.LibrarySource
import app.nimbeat.library.scan.Listing
import app.nimbeat.library.scan.SourceFile
import app.nimbeat.library.tags.RangeReader
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Capturas para comparar la app con el prototipo aprobado (docs/rediseno/05-fidelidad.md). Recorre las pantallas en
 * claro y oscuro al tamaño del prototipo (390 × 800 dp) y deja una PNG por paso en app/build/fidelity/, con el mismo
 * nombre que la referencia en docs/rediseno/fidelidad/referencias/. Solo corre con NIMBEAT_SHOTS=1.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Las pantallas se prueban en español (D-152: inglés por defecto); el asistente, en inglés.
@Config(qualifiers = "en-w390dp-h800dp-xxhdpi", application = android.app.Application::class)
class FidelityShotsTest {
    /** Solo corre con NIMBEAT_SHOTS=1 (herramienta de fidelidad, ver docs/rediseno/05-fidelidad.md); en la CI se salta. */
    @org.junit.Before fun onlyWhenAsked() = org.junit.Assume.assumeTrue(System.getenv("NIMBEAT_SHOTS") == "1")

    /**
     * Carga las clases de búfer del código nativo de Robolectric antes de sembrar la biblioteca. Sin esto, la primera
     * búsqueda ocurre en un hilo de Room y el proceso se cae con «Class not found: java/nio/FloatBuffer».
     */
    @org.junit.Before fun loadNativeBuffers() {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
        bmp.recycle()
    }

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
        val dir = File(System.getProperty("user.dir"), "build/fidelity").apply { mkdirs() }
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
            // Ya está donde se quería: algo más alto que ese espacio (una portada con su título) no cabe en él, y corregir
            // menos de un par de píxeles lo movía arriba y abajo sin terminar nunca.
            if (found != null && kotlin.math.abs(dy) < 3f) return true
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
            // En una pantalla baja el minirreproductor queda casi a la mitad: el dedo se mantiene por encima.
            // En horizontal, por el margen derecho de la lista: ni el minirreproductor ni la curva del ecualizador llegan hasta ahí.
            val x = if (land) width - 6 * density else centerX
            // Y al volver hacia arriba, desde debajo del encabezado que queda fijo.
            val middle = if (land) (if (d < 0) height * .45f + kotlin.math.abs(d) / 2 else centerY) else if (compose.activity.resources.configuration.screenHeightDp < 700) minOf(centerY, height * 0.7f - kotlin.math.abs(d) / 2) else centerY
            val from = androidx.compose.ui.geometry.Offset(x, middle + d / 2)
            val to = androidx.compose.ui.geometry.Offset(x, middle - d / 2)
            // Se deja el dedo quieto antes de soltar: sin inercia, así el toque siguiente no la frena.
            down(from)
            for (k in 1..10) moveTo(from + (to - from) * (k / 10f), delayMillis = 16)
            advanceEventTime(200)
            up()
        }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    /** Cierra la hoja abierta. La pulsación larga puede haberse repetido (ver [longPress]) y abrir otra después: también la cierra. */
    private fun closeSheet() {
        repeat(4) {
            compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle(); Thread.sleep(50)
            if (compose.onAllNodesWithTag("sheet").fetchSemanticsNodes().isNotEmpty()) back()
        }
        waitFor { idleMain(); compose.onAllNodesWithTag("sheet").fetchSemanticsNodes().isEmpty() }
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

    /** Las portadas se decodifican fuera del hilo principal (ArtImage): espera la clave que se va a dibujar. */
    private fun waitArt(path: String, px: Int = 300) {
        val key = "$path@$px"
        // En horizontal la portada puede quedar bajo el borde y no pedirse todavía: se la espera poco y se sigue.
        if (land) runCatching { waitFor(1500) { artCache.get(key) != null } } else waitFor { artCache.get(key) != null }
        repeat(3) {
            compose.mainClock.advanceTimeBy(80)
            Thread.sleep(30)
            compose.waitForIdle()
        }
    }

    /** Escribe en el campo de Search, volviendo antes arriba (el campo se desplaza con la lista). */
    private fun searchFor(query: String) {
        scrollTop()
        waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(query)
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
            compose.onAllNodes(hasContentDescription("Close Now playing")).fetchSemanticsNodes().isNotEmpty()) tapDesc("Close Now playing")
        compose.onNode((hasText(label) or hasContentDescription(label)) and hasClickAction() and hasAnyAncestor(hasTestTag("menu"))).performClick()
        compose.waitForIdle()
    }

    /** Reproduciendo es una capa que se abre desde el minirreproductor (D-153). */
    private fun openPlaying(close: String = "Close Now playing") {
        compose.waitUntil(15000) { compose.onAllNodesWithTag("miniplayer").fetchSemanticsNodes().isNotEmpty() }
        // Se toca la portada o el título (a la izquierda); el chip de salida a la derecha abre la hoja de Sonido.
        // En CI lento el primer toque puede caer mientras el mini reproductor aún se acomoda: se reintenta.
        compose.waitUntil(15000) {
            val open = compose.onAllNodes(hasContentDescription(close)).fetchSemanticsNodes().isNotEmpty()
            if (!open) compose.onAllNodesWithTag("miniplayer").fetchSemanticsNodes().firstOrNull()?.let {
                compose.onNodeWithTag("miniplayer").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.2f, centerY)) }
            }
            open
        }
        compose.waitForIdle()
    }

    private fun tapDesc(label: String) {
        if (land) {
            // En horizontal puede faltar desplazarse para verlo, o tenerlo el minirreproductor encima: se lo trae y se usa su acción.
            val target = hasContentDescription(label) and hasClickAction()
            waitFor { idleMain(); compose.onAllNodes(target).fetchSemanticsNodes().isNotEmpty() || (compose.onAllNodesWithTag("sheet").fetchSemanticsNodes().isEmpty() && scrollToNode(target)) }
            compose.onAllNodes(target)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
            return
        }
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

    /** Salidas del prototipo que no existen como hardware en Robolectric. */
    private fun seedOutputs(player: Player) {
        val btKey = "bt:fixture:wh1000"
        if (player.localOutputs.none { it.key == btKey }) {
            player.localOutputs.add(Player.LocalOutput(btKey, Player.LocalKind.BLUETOOTH, "WH-1000XM5", 11, true))
        }
        player.names[btKey] = "WH-1000XM5"
        if (player.localOutputs.none { it.key == Player.SPEAKER }) {
            player.localOutputs.add(Player.LocalOutput(Player.SPEAKER, Player.LocalKind.SPEAKER, "Phone speaker", 0, true))
        }
        player.names[Player.SPEAKER] = "Phone speaker"
        player.remotes.keepDevicesForTest = true
        if (player.remotes.devices.none { it.id == "fixture:living" }) {
            player.remotes.devices.add(app.nimbeat.remote.RemoteDevice("fixture:living", "Living room",
                app.nimbeat.remote.RemoteDevice.Kind.CAST, "sends the original file"))
        }
    }

    private fun fixtureLyrics() = listOf(
        "[00:08.00]Se enciende la mañana",
        "[00:24.00]Un millón de años luz",
        "[00:41.00]Viajan por la oscuridad",
        "[01:02.00]La ciudad respira otra vez",
        "[01:24.00]Cada estrella tiene una voz",
        "[01:48.00]Y la noche aprende a escuchar",
        "[02:10.00]El silencio cruza la ventana",
        "[02:35.00]La distancia se hace canción",
        "[02:51.00]Y vuelve a casa la luz",
        "[03:14.00]Sin apuro, sin final",
        "[03:38.00]Un millón de años luz",
        "[04:05.00]Seguimos aquí",
    ).joinToString("\n")

    /** Estado de UI de Reproduciendo para F0: FLAC 24/96 por el FiiO Q11 en exclusivo, en 2:41 de 5:18. */
    private fun playingPath() = Player.Path(
        Player.Level.PATH_BIT_PERFECT, null,
        listOf(
            Player.Stage("Origen", "FLAC · 24 bit / 96 kHz · lossless"),
            Player.Stage("Decodificador", "FFmpeg · bit-exact"),
            Player.Stage("Motor", "PCM 24 bit / 96 kHz"),
            Player.Stage("Volumen", "DAC volume"),
            Player.Stage("Salida", "FiiO Q11 · USB exclusive · 96 kHz"),
        ),
    )

    private fun playingSource() = Player.Source(
        codec = "flac", dsd = false, sampleRate = 96_000, channels = 2, bits = 24, seconds = 318.0,
        lossless = true, floatSource = false, bitrate = 4_608_000, dsdMultiple = 0,
    )

    private val failed = mutableListOf<String>()

    /** Un paso que falla no corta los demás: deja su captura con «-fallo» y la prueba termina en rojo (ver [noFailures]). */
    private fun step(name: String, block: () -> Unit) {
        try { block(); statusBar(); shot(name) } catch (e: Throwable) {
            println("FIDELITY FAIL $name: ${e.message?.take(160)}")
            failed += "$name: ${e.message?.take(160)}"
            runCatching { shot(name + "-fallo") }
        }
    }

    /**
     * En horizontal casi todo queda bajo el borde y la captura no lo muestra: comprueba que arrastrando la lista se llega a [text] y
     * se ve, y vuelve al principio. Un texto al que no se llega cuenta como un paso fallado.
     */
    private fun reach(name: String, text: String) {
        if (!land) return
        try { idleMain(); scrollToNodeOrFail(hasText(text, substring = true)); scrollTop() } catch (e: Throwable) {
            println("FIDELITY FAIL $name, llegar a $text: ${e.message?.take(160)}")
            failed += "$name, llegar a $text: ${e.message?.take(160)}"
        }
    }

    @org.junit.After fun noFailures() = assertEquals("Pasos sin capturar", emptyList<String>(), failed)

    /** La app con la barra de estado del prototipo (30 dp): Robolectric no tiene ninguna y todo quedaría 30 más arriba. */
    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { NimbeatTheme(content) }
        compose.waitForIdle()
        statusBar()
        compose.waitForIdle()
    }

    /** Un teléfono en horizontal: ancho de tableta y muy poco alto. */
    private val land get() = compose.activity.resources.configuration.screenHeightDp < 500

    /** Alto del teclado simulado (px de la vista); 0 sin teclado. */
    private var keyboard = 0

    /** El campo de una hoja con el teclado abierto: la hoja sube y sus botones siguen a la vista. */
    private fun fieldWithKeyboard(name: String) {
        fun calm() = repeat(5) { compose.mainClock.advanceTimeBy(200); idleMain(); compose.waitForIdle() }
        step(name) {
            keyboard = (262 * compose.activity.resources.displayMetrics.density).toInt()
            compose.onNode(hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("sheet"))).performClick(); statusBar(); calm()
        }
        keyboard = 0; statusBar(); calm()
    }

    /** En horizontal, la barra de navegación de tres botones a un lado (LG V50 y G7) en vez de la de gestos. */
    private var buttons = false

    private fun statusBar() = compose.runOnUiThread {
        val view = compose.activity.window.decorView
        val px = view.resources.displayMetrics.density
        // Teléfono en horizontal: barra de estado de 24, gestos abajo y la cámara a la izquierda; con [buttons], los tres botones a la derecha.
        val land = view.resources.configuration.screenHeightDp < 500
        fun dp(n: Int) = (n * px).toInt()
        val top = dp(if (land) 24 else 30)
        val nav = if (!land) androidx.core.graphics.Insets.NONE else if (buttons) androidx.core.graphics.Insets.of(0, 0, dp(48), 0) else androidx.core.graphics.Insets.of(0, 0, 0, dp(16))
        val insets = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, top, 0, 0))
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), nav)
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(), androidx.core.graphics.Insets.of(if (land) dp(30) else 0, 0, 0, 0))
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.ime(), androidx.core.graphics.Insets.of(0, 0, 0, if (land) keyboard.coerceAtMost(dp(200)) else keyboard))
            .setVisible(androidx.core.view.WindowInsetsCompat.Type.ime(), keyboard > 0).build()
        // Directo a la vista de Compose: las de la actividad ya consumieron los suyos.
        val views = ArrayDeque(listOf<android.view.View>(view.findViewById(android.R.id.content)))
        while (views.isNotEmpty()) {
            val v = views.removeFirst()
            if (v.javaClass.simpleName == "AndroidComposeView") androidx.core.view.ViewCompat.dispatchApplyWindowInsets(v, insets)
            else (v as? android.view.ViewGroup)?.let { g -> repeat(g.childCount) { views += g.getChildAt(it) } }
        }
    }

    private fun capture(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode) }
        ui.clearSearchHistory()
        ui.rememberSearch("fito")
        ui.rememberSearch("kind of blue")
        ui.rememberSearch("cerati")
        val aeqDir = File(compose.activity.cacheDir, "autoeq").apply { mkdirs() }
        File(aeqDir, "autoeq_index.md").writeText(listOf(
            "- [Sennheiser HD 600](./oratory1990/over-ear/Sennheiser%20HD%20600) by oratory1990 on Innerfidelity",
            "- [Sennheiser HD 650](./oratory1990/over-ear/Sennheiser%20HD%20650) by oratory1990 on Innerfidelity",
            "- [Sennheiser HD 560S](./oratory1990/over-ear/Sennheiser%20HD%20560S) by oratory1990 on Innerfidelity",
        ).joinToString("\n"))
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        require(album.size == 10)
        val queued = runBlocking {
            val db = library.dao.allTracks().first()
            val addedIds = listOf("Blue in Green", "El amor después del amor").mapNotNull { title -> db.firstOrNull { it.title == title }?.id }
            val added = library.playablesOf(addedIds).map(::trackOf).map { it.copy(addedByUser = true) }
            listOf(album[1]) + added + album.drop(2)
        }
        player.showPlayingForTest(queued, 0, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        runBlocking { library.lyrics.saveOwn(lyricsRequestOf(player, album[1]), fixtureLyrics()) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-01-home") {
                waitFor {
                    compose.onAllNodesWithText(thousands(seeded.own), substring = true).fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithText("Canción Animal", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                waitArt(seeded.covers.getValue("animal"), 300)
            }
            step("$prefix-02-library-albums") {
                tab("Library")
                waitFor {
                    compose.onAllNodesWithText(thousands(seeded.own), substring = true).fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithText("Clics Modernos").fetchSemanticsNodes().isNotEmpty()
                }
                waitArt(seeded.covers.getValue("clics"), 300)
                waitArt(seeded.covers.getValue("ram"), 300)
            }
            step("$prefix-37-filter") {
                tapDesc("Filter and sort")
                waitFor { compose.onAllNodesWithText("Available offline only").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-03-library-artists") {
                tap("Artists"); waitFor { compose.onAllNodesWithText("Charly García").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("clics"), 200)
                waitArt(seeded.covers.getValue("ram"), 200)
            }
            step("$prefix-04-library-songs") {
                tap("Songs"); waitFor { compose.onAllNodesWithText("Play all").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-05-library-playlists") {
                tap("Playlists"); waitFor { compose.onAllNodesWithText("84 songs").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-06-library-folders") {
                tap("Folders"); waitFor { compose.onAllNodesWithText("Dropbox", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-07-album") {
                tap("Albums"); scrollTo("Canción Animal")
                tap("Canción Animal")
                waitFor {
                    compose.onAllNodesWithText("Shuffle").fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithText("Plays from Dropbox", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                waitArt(seeded.covers.getValue("animal"), 600)
            }
            step("$prefix-40-copies") {
                tapAction("Which copy plays")
                waitFor { compose.onAllNodesWithText("Change the order in You › Playback").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            back()
            step("$prefix-08-artist") {
                tap("Artists"); waitFor { compose.onAllNodesWithText("Charly García").fetchSemanticsNodes().isNotEmpty() }
                scrollTo("Gustavo Cerati")
                tap("Gustavo Cerati"); waitFor { compose.onAllNodesWithText("Play all").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("bocanada"), 600)
            }
            back()
            step("$prefix-09-search") { tab("Search") }
            step("$prefix-10-search-results") {
                compose.onNode(hasSetTextAction()).performTextInput("cerati")
                compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
                waitFor { compose.onAllNodesWithText("Gustavo Cerati", substring = true).fetchSemanticsNodes().isNotEmpty() }
                waitFor { compose.onAllNodesWithText("Bocanada").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("bocanada"), 300)
            }
            step("$prefix-11-you") {
                tab("You")
                youReady()
            }
            step("$prefix-12-you-sources") {
                tap("Sources")
                waitFor { compose.onAllNodesWithText("1,712", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-38-addsrc") {
                tapDesc("Add a source")
                waitFor { compose.onAllNodesWithText("Add a source").fetchSemanticsNodes().isNotEmpty() }
            }
            back()   // el centro del velo queda bajo la hoja: se cierra con Atrás
            step("$prefix-23-srcpage") {
                val row = hasText("Dropbox") and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("sources-list"))
                waitFor { idleMain(); compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForIdle()
                waitFor { compose.onAllNodesWithText("Update now").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            back()
            step("$prefix-31-playing") {
                tab("Home"); openPlaying()
                waitFor { compose.onAllNodesWithText("Un millón de años luz").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 900)
            }
            step("$prefix-32-playing-lyrics") {
                tap("Lyrics")
                waitFor { compose.onAllNodesWithText("La distancia se hace canción", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-33-playing-queue") { tap("Up next") }
            step("$prefix-35-path") {
                tapAction("Open the signal path")
                waitFor { compose.onAllNodesWithText("Signal path").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-34-sound-sheet") {
                compose.onAllNodes(hasContentDescription("Sound", substring = true) and hasClickAction())[0]
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForIdle()
            }
            back()
            tab("You")
            waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            step("$prefix-50-autoeq") {
                compose.onNode(hasSetTextAction()).performTextReplacement("AutoEQ")
                compose.waitForIdle()
                val hit = hasText("AutoEQ") and hasClickAction() and !hasSetTextAction()
                waitFor { compose.onAllNodes(hit).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(hit)[0].performClick()
                compose.waitForIdle()
                scrollTo("Find your headphones in AutoEQ")
                tap("Find your headphones in AutoEQ")
                waitFor { compose.onAllNodesWithText("AutoEQ").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-50b-autoeq-results") {
                compose.onNode(hasSetTextAction()).performTextInput("Sennheiser")
                compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
                waitFor { compose.onAllNodesWithText("Sennheiser HD 600").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            back()
            step("$prefix-51-licenses") {
                waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasSetTextAction()).performTextReplacement("licenses")
                compose.waitForIdle()
                val hit = hasText("Licenses") and hasClickAction()
                waitFor { compose.onAllNodes(hit).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(hit)[0].performClick()
                compose.waitForIdle()
                waitFor { compose.onAllNodesWithText("FFmpeg", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-52-tidal-login") {
                waitFor { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasSetTextAction()).performTextReplacement("Tidal")
                compose.waitForIdle()
                val hit = hasText("Tidal") and hasClickAction() and !hasSetTextAction()
                waitFor { compose.onAllNodes(hit).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(hit)[0].performClick()
                compose.waitForIdle()
                scrollTo("Connect Tidal")
                tap("Connect Tidal")
                waitFor { compose.onAllNodesWithText("Sign in to Tidal", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Couldn't open the sign-in page", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Connect Tidal").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /** Los demás estados de Inicio (paso 1): más abajo, sin nada en cola, las vistas «See all», una fuente con error y sin música. */
    private fun captureHome(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val player = Player(compose.activity)
        var shown by androidx.compose.runtime.mutableStateOf(player)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        try {
            show { androidx.compose.runtime.key(shown) { RootScreen(library, shown, ui, onCopy = {}, onShare = {}) } }
            step("$prefix-01-home-b") {
                waitFor { compose.onAllNodesWithText("Your library").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 300)
                repeat(3) { drag(compose.activity.window.decorView.height * 0.5f); compose.waitForIdle() }
                waitArt(seeded.covers.getValue("ram"), 300)
            }
            step("$prefix-01-home-added") {
                repeat(3) { drag(-compose.activity.window.decorView.height * 0.5f) }
                scrollTo("Recently added")
                compose.onAllNodesWithText("See all").let { it[it.fetchSemanticsNodes().indices.minBy { i ->
                    val title = compose.onNodeWithText("Recently added").fetchSemanticsNode().boundsInRoot.center.y
                    kotlin.math.abs(it[i].fetchSemanticsNode().boundsInRoot.center.y - title) }] }.performClick()
                waitFor { compose.onAllNodesWithText("Albums by date added, newest first").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("ram"), 300)
            }
            back()
            step("$prefix-01-home-idle") {
                compose.runOnUiThread { shown = Player(compose.activity) }
                waitFor { compose.onAllNodesWithText("track 2 of 10", substring = true).fetchSemanticsNodes().isNotEmpty() }
                if (!land) waitFor { compose.onAllNodesWithText("Keep listening").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 300)
            }
            reach("$prefix-01-home-idle", "Keep listening")
            step("$prefix-01-home-error") {
                compose.runOnUiThread { shown = player }
                val nas = seeded.sources.getValue("nas")
                Thread { dao.updateSource(dao.source(nas)!!.copy(lastError = "Can't reach nas.local. Check that it is on and on the same network.")) }.apply { start(); join() }
                waitFor { compose.onAllNodesWithText("4 of 5 sources up to date", substring = true).fetchSemanticsNodes().isNotEmpty() }
                // El estado llega antes que los álbumes: sin esto, a veces salía el esqueleto de carga.
                if (!land) waitFor { compose.onAllNodesWithText("Keep listening").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 300)
            }
            reach("$prefix-01-home-error", "Keep listening")
            step("$prefix-01-home-empty") {
                compose.runOnUiThread { shown = Player(compose.activity) }
                Thread { runBlocking { dao.sourceRows().first() }.forEach { dao.deleteSource(it.id) }; dao.deleteOrphanTracks(); dao.deleteOrphanAlbums() }.apply { start(); join() }
                waitFor { compose.onAllNodesWithText("Add a source").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /** Dropbox y el teléfono como los guarda la app: el identificador de la cuenta y la dirección de Android (inventados), y no los textos del prototipo. */
    private fun realAccounts(dao: app.nimbeat.library.db.LibraryDao, person: String) = dao.sources().forEach { s ->
        when (s.kind) {
            SourceKind.DROPBOX -> dao.updateSource(s.copy(name = "$person · /Music", account = "dbid:AAAinventado-0123"))
            SourceKind.LOCAL -> dao.updateSource(s.copy(name = "Music", root = "content://com.android.externalstorage.documents/tree/primary%3AMusic"))
        }
    }

    /** Toca un chip de fuente o de calidad (también si quedó fuera de la pantalla), no un texto igual de una portada. */
    private fun chip(label: String) {
        val m = hasText(label) and androidx.compose.ui.test.isSelectable()
        compose.waitUntil(15000) { compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(m)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /**
     * Los demás estados de Biblioteca (paso 2): cabecera fija, filtros activos, sin resultados, una fuente con error,
     * Tidal, las carpetas de una sola fuente, cargando y vacía. Las pestañas salen en [capture].
     */
    private fun captureLibrary(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun db(block: () -> Unit) = Thread(block).apply { start(); join() }
        fun seen(text: String) = waitFor { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun close() { back(); waitFor { compose.onAllNodesWithText("Available offline only").fetchSemanticsNodes().isEmpty() } }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab("Library")
            seen("Clics Modernos")
            waitArt(seeded.covers.getValue("clics"), 300)
            step("$prefix-lib-scrolled") {
                drag(compose.activity.window.decorView.height * 0.3f)
                seen("My music · " + thousands(seeded.own))
                waitArt(seeded.covers.getValue("amor"), 300)
            }
            repeat(3) { drag(-compose.activity.window.decorView.height * 0.5f) }
            step("$prefix-lib-filter-set") {
                tapDesc("Filter and sort")
                tap("Hi-Res"); tap("Year")
                // En tableta es una hoja común, que oculta a TalkBack lo de atrás: se mira en ella que «Year» quedó elegido.
                waitFor { compose.onAllNodesWithText("by Year").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(hasText("Year") and androidx.compose.ui.test.isSelected()).fetchSemanticsNodes().isNotEmpty() }
            }
            close()
            step("$prefix-lib-filtered") { seen("Random Access Memories"); waitArt(seeded.covers.getValue("ram"), 300) }
            step("$prefix-lib-noresults") {
                chip("Phone")   // en el teléfono no hay ningún álbum Hi-Res
                seen("Nothing matches")
            }
            tap("Show all qualities")
            chip("All")
            step("$prefix-lib-offline") {
                tapDesc("Filter and sort, filters on"); tapDesc("Available offline only"); close()
                seen("Available offline")
                waitArt(seeded.covers.getValue("bocanada"), 300)
            }
            tapDesc("Remove filter Available offline")
            tapDesc("Remove filter by Year")
            step("$prefix-lib-error") {
                val nas = seeded.sources.getValue("nas")
                db { dao.updateSource(dao.source(nas)!!.copy(lastError = "Can't reach nas.local. Check that it is on and on the same network.")) }
                seen("NAS needs attention")
                waitArt(seeded.covers.getValue("clics"), 300)
            }
            db { dao.updateSource(dao.source(seeded.sources.getValue("nas"))!!.copy(lastError = null)) }
            var sampleAccounts = emptyList<SourceEntity>()
            db { sampleAccounts = dao.sources() }
            step("$prefix-lib-folders-one") {
                chip("Dropbox"); tap("Folders")
                seen("Personal account")
            }
            step("$prefix-lib-folders-accounts") {
                db { realAccounts(dao, "Ana") }
                chip("All"); tap("Folders")
                seen("Internal storage › Music"); seen("Ana · /Music")
                assertEquals(0, compose.onAllNodesWithText("dbid:", substring = true).fetchSemanticsNodes().size)
            }
            db { sampleAccounts.forEach(dao::updateSource) }
            step("$prefix-lib-tidal") {
                tap("Streaming"); tap("Albums")
                seen("Catalogue")
                waitFor { compose.onAllNodesWithText("410 songs on Tidal", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            // La primera carga de Tidal (D-349): las etapas, la línea con lo que falta y la pausa sin internet.
            @Suppress("UNCHECKED_CAST")
            val tidal = library.tidal.state as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalState>
            val stages = app.nimbeat.library.tidal.TidalLoad.Stage.entries
            fun load(stage: Int, done: Int, total: Int) = app.nimbeat.library.tidal.TidalLoad(stages[stage], done, total, mapOf(stages[0] to 5012))
            step("$prefix-lib-load-songs") {
                tap("Songs"); tidal.value = tidal.value.copy(syncing = true, load = load(0, 300, 5012)); seen("Bringing your Tidal music")
            }
            step("$prefix-lib-load-albums") { tap("Albums"); tidal.value = tidal.value.copy(load = load(2, 340, 2500)); seen("Completing albums") }
            step("$prefix-lib-load-open") { tap("Completing albums"); seen("Bringing your Tidal music") }
            step("$prefix-lib-load-paused") { tidal.value = tidal.value.copy(load = load(2, 340, 2500).copy(paused = true)); seen("loading is paused") }
            tidal.value = tidal.value.copy(syncing = false, load = null)
            // Cargando: la primera actualización de una fuente, con la biblioteca todavía sin canciones.
            ui.selectLibrary(0)
            // Se quitan las fuentes (con ellas sus canciones) y se vuelven a crear vacías.
            db {
                val sources = dao.sources()
                sources.forEach { dao.deleteSource(it.id) }
                dao.deleteOrphanTracks(); dao.deleteOrphanAlbums(); dao.deleteOrphanArtists()
                sources.forEach { dao.insertSource(it) }
            }
            @Suppress("UNCHECKED_CAST")
            val scans = Library::class.java.getDeclaredField("_scans").apply { isAccessible = true }.get(library)
                as kotlinx.coroutines.flow.MutableStateFlow<Map<Long, app.nimbeat.library.scan.ScanState>>
            step("$prefix-lib-loading") {
                scans.value = mapOf(seeded.sources.getValue("nas") to app.nimbeat.library.scan.ScanState(app.nimbeat.library.scan.ScanState.Phase.LISTING))
                waitFor { compose.onAllNodesWithText("Finding files", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-lib-loading-list") { tap("Songs") }
            step("$prefix-lib-empty") {
                scans.value = emptyMap()
                db { runBlocking { dao.sourceRows().first() }.forEach { dao.deleteSource(it.id) }; dao.deleteOrphanTracks(); dao.deleteOrphanAlbums() }
                seen("No music yet")
            }
            step("$prefix-lib-connect") { tap("Streaming"); seen("Connect your Tidal account") }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM); ui.selectLibrary(0) }
    }

    /** La pestaña «Catalogue» (con Tidal elegido), contra un servidor simulado con los mixes del prototipo. */
    private fun captureCatalogue(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val server = okhttp3.mockwebserver.MockWebServer()
        val images = HashMap<String, ByteArray>()
        val mixes = listOf("Jazz mix" to "train", "Rock en español mix" to "animal", "New from artists you follow" to "bocanada", "Daily discovery" to "ram")
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val path = request.requestUrl!!.encodedPath
                images[path.substringAfterLast('/')]?.let { return okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(it)) }
                if (!path.endsWith("/pages/my_collection_my_mixes")) return okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                val items = org.json.JSONArray(mixes.mapIndexed { i, (title, cover) ->
                    org.json.JSONObject().put("id", "00mix$i").put("mixType", "DAILY_MIX").put("title", title).put("subTitle", "Tidal · updated today")
                        .put("images", org.json.JSONObject().put("MEDIUM", org.json.JSONObject().put("url", server.url("/img/$cover").toString())))
                })
                return okhttp3.mockwebserver.MockResponse().setBody(org.json.JSONObject().put("items", items).toString())
                    .setHeader("Content-Type", "application/json")
            }
        }
        server.start()
        val seeded = FidelityFixture.seed(compose.activity, server.url("/v1/").toString() to server.url("/auth/").toString())
        // La sesión se pone después de sembrar: con ella desde el principio, la app sincronizaría y cambiaría los datos.
        val api = seeded.library.tidal.api!!
        @Suppress("UNCHECKED_CAST")
        val session = api.javaClass.getDeclaredField("_session").apply { isAccessible = true }.get(api)
            as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalSession?>
        session.value = app.nimbeat.library.tidal.TidalSession("tok", "ref", "Bearer",
            System.currentTimeMillis() + 3_600_000, 7, "CL", "s", pkce = true)
        mixes.forEach { (_, cover) -> images[cover] = File(seeded.covers.getValue(cover)).readBytes() }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(seeded.sources.getValue("tidal")) }
        val album = runBlocking { seeded.library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        try {
            show { RootScreen(seeded.library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-lib-catalogue") {
                tab("Library")
                tap("Catalogue")
                waitFor { compose.onAllNodesWithText("Jazz mix").fetchSemanticsNodes().isNotEmpty() }
                // Las imágenes se piden al servidor y se decodifican fuera del hilo principal.
                repeat(20) { compose.mainClock.advanceTimeBy(80); Thread.sleep(50); compose.waitForIdle() }
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM); ui.selectLibrary(0); server.shutdown() }
    }

    /** Lo que el prototipo da por hecho y los datos de prueba no traen: descargas, MusicBrainz y en qué álbumes aparece un artista. */
    private fun albumData(seeded: FidelityFixture.Seeded) {
        val cache = compose.activity.cacheDir   // la actividad solo se puede pedir en el hilo de la prueba
        var error: Throwable? = null
        Thread { runCatching { fillAlbumData(seeded, cache) }.onFailure { error = it } }.apply { start(); join() }
        error?.let { throw AssertionError("Datos del álbum sin preparar", it) }
    }

    private fun fillAlbumData(seeded: FidelityFixture.Seeded, cache: File) {
        val dao = seeded.library.dao
        val db = seeded.library.db.openHelper.writableDatabase
        val dir = File(cache, "album-downloads").apply { mkdirs() }
        // «8 of 10 downloaded»: las ocho primeras, con la copia de Dropbox.
        seeded.tracks.getValue("animal").forEachIndexed { i, id ->
            db.execSQL("UPDATE instances SET mbRecording = 'mb-animal-$i' WHERE trackId = $id")
            if (i < 8) dao.instancesOf(id).first { it.sourceId == seeded.sources.getValue("dropbox") }.let { copy ->
                val f = File(dir, "${copy.id}.flac").apply { writeBytes(ByteArray(1000)) }
                dao.insertOffline(app.nimbeat.library.db.OfflineEntity(copy.id, f.path, copy.rev, f.length(), 0, quality = "max"))
            }
        }
        // Gustavo Cerati, en «Canción Animal» (Appears on).
        val cerati = dao.artistId(app.nimbeat.library.Names.key("Gustavo Cerati"))!!
        seeded.tracks.getValue("animal").take(2).forEach { dao.insertTrackArtist(app.nimbeat.library.db.TrackArtistEntity(it, app.nimbeat.library.db.TrackArtistEntity.TRACK, cerati, 1)) }
        // Dos discos en «Rumours».
        db.execSQL("UPDATE tracks SET disc = 2, number = number - 6 WHERE number > 6 AND id IN (${seeded.tracks.getValue("rumours").joinToString(",")})")
        // Títulos largos y sin portada en «Blue Train», con dos artistas del álbum.
        val train = seeded.tracks.getValue("train")
        val name = "The Complete Blue Train Sessions at Van Gelder Studio, Hackensack (Remastered)"
        val monk = dao.insertArtist(app.nimbeat.library.db.ArtistEntity(key = "thelonious monk quartet", name = "Thelonious Monk Quartet"))
        val both = "John Coltrane; Thelonious Monk Quartet"
        db.execSQL("UPDATE albums SET title = '$name', artist = '$both', artPath = NULL WHERE id = ${seeded.albums.getValue("train")}")
        db.execSQL("UPDATE tracks SET album = '$name', albumArtist = '$both' WHERE id IN (${train.joinToString(",")})")
        db.execSQL("UPDATE tracks SET title = 'Blue Train (alternate take 8, with the complete studio talk before it)' WHERE id = ${train[0]}")
        train.forEach { dao.insertTrackArtist(app.nimbeat.library.db.TrackArtistEntity(it, app.nimbeat.library.db.TrackArtistEntity.ALBUM, monk, 1)) }
    }

    /** Álbum, artista, copias y menú de canción (paso 3), con sus hojas y sus estados. */
    private fun captureAlbum(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        albumData(seeded)
        val library = seeded.library
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun art(id: String, px: Int) = waitArt(seeded.covers.getValue(id), px)
        fun open(title: String, wait: String) { scrollTo(title); tap(title); seen(wait) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab("Library")
            seen("Clics Modernos")
            step("$prefix-07-album-full") { open("Canción Animal", "Plays from Dropbox"); seen("8 of 10 downloaded"); art("animal", 600) }
            step("$prefix-36-menu") { tapDesc("More options for (En) el séptimo día"); seen("Info and copies"); art("animal", 200) }
            back()
            step("$prefix-36-menu-cloud") {
                scrollTo("Cae el sol")   // de las que no están descargadas
                tapDesc("More options for Cae el sol"); seen("Download")
            }
            step("$prefix-41-info") {
                back(); drag(-compose.activity.window.decorView.height * 0.5f)
                tapDesc("More options for (En) el séptimo día"); tap("Info and copies"); seen("Matched by MusicBrainz ID.")
            }
            step("$prefix-41-info-end") {
                repeat(3) { compose.onNode(hasTestTag("sheet")).performTouchInput { swipeUp() }; compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
            }
            back()
            step("$prefix-40-copies-full") { if (land) scrollTop(); tapAction("Which copy plays"); seen("Backup") }
            back()
            step("$prefix-42-album-menu") { tapDesc("More options for Canción Animal"); seen("Add to Up next") }
            step("$prefix-42-album-modes") { tap("More play options"); seen("Play only what") }
            back()
            step("$prefix-44-snack") {
                tapDesc("More options for (En) el séptimo día"); tap("Add to Up next")
                waitFor { idleMain(); compose.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-07-album-end") {
                waitFor { idleMain(); compose.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }   // que el aviso ya se haya ido
                repeat(3) { drag(compose.activity.window.decorView.height * 0.5f) }
            }
            back()
            step("$prefix-07-album-long") {
                open("Random Access Memories", "Not downloaded"); art("ram", 600)
            }
            step("$prefix-07-album-mixed") { repeat(3) { drag(compose.activity.window.decorView.height * 0.5f) } }
            back()
            step("$prefix-07-album-discs") { open("Rumours", "Not downloaded"); scrollTo("DISC 2"); art("rumours", 600) }
            back()
            // Solo está en Tidal: se abre desde Streaming (D-349).
            ui.selectLibrary(STREAMING)
            step("$prefix-07-album-nocover") { open("The Complete Blue Train Sessions at Van Gelder Studio, Hackensack (Remastered)", "Plays from Tidal") }
            back()
            ui.selectLibrary(0)
            step("$prefix-07-album-one") { open("Kind of Blue", "Plays from NAS"); art("kob", 600) }
            step("$prefix-40-copies-one") { tapAction("Which copy plays"); seen("smb://nas.local/music") }
            back()
            step("$prefix-41-info-one") { tapDesc("More options for So What"); tap("Info and copies"); seen("1 COPY") }
            back(); back()
            step("$prefix-07-album-offline") {
                library.onlineCheck = { false }
                open("Kind of Blue", "No copy can play right now")
            }
            step("$prefix-40-copies-offline") { tapAction("Which copy plays"); seen("Can't play now") }
            back(); back()
            library.onlineCheck = { true }
            // Cargando: la base no responde mientras sus hilos están ocupados.
            val free = java.util.concurrent.CountDownLatch(1)
            step("$prefix-07-album-loading") {
                scrollTo("Artaud")
                repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
                tap("Artaud")
            }
            free.countDown()
            step("$prefix-07-album-gone") {
                seen("Pescado Rabioso")
                Thread { library.db.openHelper.writableDatabase.execSQL("DELETE FROM albums WHERE id = ${seeded.albums.getValue("artaud")}"); library.db.invalidationTracker.refreshVersionsAsync() }.apply { start(); join() }
                seen("This album is no longer here")
            }
            back()
            tap("Artists")
            step("$prefix-08-artist-full") { open("Gustavo Cerati", "1 album"); art("bocanada", 300); art("animal", 300) }   // la imagen junta dos portadas
            step("$prefix-43-artist-menu") { tapDesc("More options for Gustavo Cerati"); seen("Use one of their albums") }
            step("$prefix-43-artist-covers") { tap("Use one of their albums"); seen("Image for Gustavo Cerati"); art("animal", 300) }
            back()
            step("$prefix-08-artist-appears") { drag(compose.activity.window.decorView.height * 0.5f); art("animal", 300) }
            back()
            ui.selectLibrary(STREAMING)   // John Coltrane solo está en Tidal
            step("$prefix-08-artist-noimage") { open("John Coltrane", "Play all"); seen("5 songs") }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM); ui.selectLibrary(0); library.onlineCheck = { true } }
    }

    /**
     * Search (paso 6): sin texto, cada tipo de mejor resultado, «See all», los filtros por fuente, sin resultados,
     * cargando, teclado abierto y biblioteca vacía. Con [low], solo lo que cambia en una pantalla baja. La 09 y la 10
     * salen en [capture].
     */
    private fun captureSearch(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        albumData(seeded)
        val library = seeded.library
        val dao = library.dao
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        ui.clearSearchHistory()
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun art(id: String, px: Int = 300) = waitArt(seeded.covers.getValue(id), px)
        fun end() { repeat(4) { drag(compose.activity.window.decorView.height * 0.4f) } }
        fun press(text: String) = compose.onAllNodes(hasText(text, substring = true) and hasClickAction())[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        fun seeAll(label: String, wait: String) { scrollTo(label.substringAfterLast(' ').replaceFirstChar { it.uppercase() }); press(label); seen(wait) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab("Search")
            seen("Jellyfin")   // los chips salen de las fuentes
            if (!low) step("$prefix-search-norecents") { seen("Search by loose words") }
            compose.runOnUiThread { ui.rememberSearch("fito"); ui.rememberSearch("kind of blue"); ui.rememberSearch("cerati") }
            if (low) {
                step("$prefix-09-search") { seen("kind of blue") }
                step("$prefix-10-search-results") { searchFor("cerati"); seen("TOP RESULT"); if (!land) seen("Bocanada"); art("bocanada") }
                reach("$prefix-10-search-results", "Bocanada")
                step("$prefix-10-search-results-end") { end() }
                step("$prefix-search-none") { searchFor("qwzx"); seen("No results for “qwzx”") }
                return
            }
            step("$prefix-10-search-results-end") { searchFor("cerati"); seen("TOP RESULT"); if (!land) seen("Bocanada"); end(); art("animal", 200) }
            step("$prefix-search-song-top") { searchFor("un millon"); seen("Song · Soda Stereo"); art("animal") }
            step("$prefix-search-album-top") { searchFor("bocanada"); seen("Album · Gustavo Cerati"); art("bocanada") }
            step("$prefix-search-artist-top") { searchFor("soda"); seen("Artist · "); art("animal", 200) }
            // Buscando en todo van dos grupos (D-349); con una parte elegida, las secciones completas.
            step("$prefix-search-groups") { searchFor("a"); seen("My music"); seen("See all ("); art("animal", 200) }
            step("$prefix-search-groups-end") { scrollTo("Saved in your Tidal"); end() }
            step("$prefix-search-many") { scrollTop(); chip("My music"); seen("See all artists"); art("animal", 200) }
            step("$prefix-search-many-end") { end(); seen("See all songs") }
            step("$prefix-search-seeall-songs") { press("See all songs"); seen("for “a”") }
            back()
            step("$prefix-search-seeall-albums") { seeAll("See all albums", "for “a”"); art("amor", 200) }
            back()
            step("$prefix-search-seeall-artists") { seeAll("See all artists", "for “a”") }
            back()
            scrollTop(); chip("All")
            step("$prefix-search-long") { searchFor("blue train"); seen("alternate take 8"); seen("TOP RESULT") }
            step("$prefix-search-scope-nas") { searchFor("kind of blue"); chip("NAS"); seen("TOP RESULT"); art("kob") }
            step("$prefix-search-scope-phone") { chip("Phone"); searchFor("bocanada"); seen("Album · Gustavo Cerati"); art("bocanada") }
            step("$prefix-search-scope-none") { chip("NAS"); searchFor("rumours"); seen("Search everything") }
            step("$prefix-search-everything") { tap("Search everything"); seen("Album · Fleetwood Mac"); art("rumours") }
            step("$prefix-search-none") { searchFor("qwzx"); seen("No results for “qwzx”") }
            step("$prefix-search-keyboard") {
                keyboard = (300 * compose.activity.resources.displayMetrics.density).toInt()
                searchFor("a"); seen("See all ("); statusBar(); compose.waitForIdle()
                repeat(6) { drag(compose.activity.window.decorView.height * 0.25f) }
                art("animal", 200)
            }
            keyboard = 0
            statusBar()
            // Cargando: la base no responde mientras sus hilos están ocupados.
            val free = java.util.concurrent.CountDownLatch(1)
            step("$prefix-search-loading") {
                searchFor("")
                repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
                searchFor("artaud")
                waitFor { compose.onAllNodes(hasContentDescription("Loading results")).fetchSemanticsNodes().isNotEmpty() }
            }
            free.countDown()
            seen("Pescado Rabioso")
            step("$prefix-search-empty-library") {
                Thread { runBlocking { dao.sourceRows().first() }.forEach { dao.deleteSource(it.id) }; dao.deleteOrphanTracks(); dao.deleteOrphanAlbums(); dao.deleteOrphanArtists() }
                    .apply { start(); join() }
                searchFor("cerati"); seen("No results for “cerati”")
            }
        } finally { keyboard = 0; ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * El catálogo de Tidal en Search (con resultados, sin nada, con error, sin conexión y cargando) y las novedades de
     * «Catalogue», contra un servidor simulado.
     */
    private fun captureSearchTidal(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val server = okhttp3.mockwebserver.MockWebServer()
        fun cover(n: Int) = "0000000$n-0000-0000-0000-000000000000"
        fun page(items: List<org.json.JSONObject>) = org.json.JSONObject().put("items", org.json.JSONArray(items)).put("totalNumberOfItems", items.size)
        fun artist(id: Long, name: String) = org.json.JSONObject().put("id", id).put("name", name)
        fun tags(hiRes: Boolean) = org.json.JSONObject().put("tags", org.json.JSONArray().put("LOSSLESS").apply { if (hiRes) put("HIRES_LOSSLESS") })
        fun albumJson(id: Long, title: String, by: String, year: Int, hiRes: Boolean, art: Int) = org.json.JSONObject().put("id", id)
            .put("title", title).put("numberOfTracks", 10).put("duration", 2400).put("releaseDate", "$year-11-20").put("type", "ALBUM")
            .put("audioQuality", if (hiRes) "HI_RES_LOSSLESS" else "LOSSLESS").put("cover", cover(art))
            .put("artists", org.json.JSONArray().put(artist(5, by))).put("mediaMetadata", tags(hiRes))
        fun track(id: Long, title: String, album: String, art: Int, hiRes: Boolean, ready: Boolean = true) = org.json.JSONObject().put("id", id)
            .put("title", title).put("trackNumber", 1).put("volumeNumber", 1).put("duration", 215).put("isrc", "ARX0000000$id")
            .put("audioQuality", if (hiRes) "HI_RES_LOSSLESS" else "LOSSLESS").put("streamReady", ready).put("allowStreaming", ready)
            .put("artists", org.json.JSONArray().put(artist(5, "Gustavo Cerati")))
            .put("album", org.json.JSONObject().put("id", 200).put("title", album).put("cover", cover(art))).put("mediaMetadata", tags(hiRes))
        val found = org.json.JSONObject()
            .put("artists", page(listOf(artist(5, "Gustavo Cerati"), artist(6, "Gustavo Santaolalla"))))
            .put("albums", page(listOf(albumJson(200, "Fuerza Natural", "Gustavo Cerati", 2009, true, 1),
                albumJson(201, "Siempre es hoy, edición aniversario con todas las tomas descartadas del estudio", "Gustavo Cerati", 2002, false, 2))))
            .put("tracks", page(listOf(track(1, "Crimen", "Ahí vamos", 3, true),
                track(2, "Lisa (versión extendida para radio con introducción hablada)", "Siempre es hoy, edición aniversario", 2, false),
                track(3, "Adiós", "Ahí vamos", 3, false, ready = false))))
        val free = java.util.concurrent.CountDownLatch(1)
        fun ok(body: Any) = okhttp3.mockwebserver.MockResponse().setBody(body.toString()).setHeader("Content-Type", "application/json")
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val url = request.requestUrl!!
                val path = url.encodedPath
                if (path.endsWith("/albums/200/tracks")) return ok(page(listOf(track(1, "Crimen", "Fuerza Natural", 1, true))))
                if (path.endsWith("/artists/5/albums")) return ok(page(listOf(albumJson(200, "Fuerza Natural", "Gustavo Cerati", 2026, true, 1),
                    albumJson(201, "Siempre es hoy, edición aniversario con todas las tomas descartadas del estudio", "Gustavo Cerati", 2026, false, 2))))
                if (request.method == "POST" || request.method == "DELETE") return ok("{}")
                if (!path.endsWith("/search")) return okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                return when (url.queryParameter("query")) {
                    "cerati", "crimen lisa" -> ok(found)
                    "fallo", "soda" -> okhttp3.mockwebserver.MockResponse().setResponseCode(500)
                    // La conexión se corta a mitad de la respuesta: para la app, sin conexión.
                    "corte" -> ok(found).setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    "lento" -> { free.await(60, java.util.concurrent.TimeUnit.SECONDS); ok(org.json.JSONObject()) }
                    else -> ok(org.json.JSONObject())
                }
            }
        }
        server.start()
        val seeded = FidelityFixture.seed(compose.activity, server.url("/v1/").toString() to server.url("/auth/").toString())
        val library = seeded.library
        val api = library.tidal.api!!
        @Suppress("UNCHECKED_CAST")
        val session = api.javaClass.getDeclaredField("_session").apply { isAccessible = true }.get(api)
            as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalSession?>
        session.value = app.nimbeat.library.tidal.TidalSession("tok", "ref", "Bearer",
            System.currentTimeMillis() + 3_600_000, 7, "CL", "s", pkce = true)
        @Suppress("UNCHECKED_CAST")
        val favorites = library.tidal.javaClass.getDeclaredField("_favorites").apply { isAccessible = true }.get(library.tidal)
            as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalFavorites>
        favorites.value = app.nimbeat.library.tidal.TidalFavorites(artists = setOf(5L))
        // El estado («conectado») solo se recalcula en algunos momentos: se pide ahora que ya hay sesión.
        library.tidal.javaClass.getDeclaredMethod("refreshState").apply { isAccessible = true }.invoke(library.tidal)
        val until = System.currentTimeMillis() + 10_000
        while (!library.tidal.state.value.connected) { check(System.currentTimeMillis() < until) { "Tidal sin conectar" }; Thread.sleep(20) }
        // Las portadas del catálogo, ya en la caché de imágenes de Tidal: en la prueba no se sale a internet.
        val images = File(compose.activity.cacheDir, "tidal-img").apply { mkdirs() }
        val covers = listOf("train", "bocanada", "amor").mapIndexed { i, id ->
            val link = "https://resources.tidal.com/images/${cover(i + 1).replace('-', '/')}/640x640.jpg"
            val name = java.security.MessageDigest.getInstance("SHA-1").digest(link.toByteArray()).joinToString("") { "%02x".format(it) }
            File(images, "$name.jpg").also { File(seeded.covers.getValue(id)).copyTo(it, overwrite = true) }.path
        }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        ui.clearSearchHistory()
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun art() { waitArt(covers[0], 200); waitArt(covers[2], 200) }
        fun end() { repeat(4) { drag(compose.activity.window.decorView.height * 0.4f) } }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab("Search")
            step("$prefix-search-tidal") {
                searchFor("cerati"); scrollTo("Fuerza Natural"); art()
                // El campo, con el foco, puede volver a traer la lista arriba al llegar los resultados: se baja de nuevo.
                scrollTo("Fuerza Natural")
            }
            step("$prefix-search-tidal-songs") { scrollTo("Crimen"); drag(compose.activity.window.decorView.height * 0.2f); art() }
            step("$prefix-search-tidal-end") { end(); seen("adds only to your Nimbeat library"); art() }
            step("$prefix-search-tidal-only") { searchFor("crimen lisa"); seen("Nothing for \"crimen lisa\" here."); scrollTop(); art() }
            step("$prefix-search-tidal-nothing") {
                searchFor("kind of blue"); scrollTo("Nothing in the Tidal catalog."); waitArt(seeded.covers.getValue("kob"), 300)
            }
            step("$prefix-search-tidal-error") { searchFor("fallo"); seen("Retry"); seen("No results for “fallo”") }
            step("$prefix-search-tidal-error-library") { searchFor("soda"); scrollTo("Canción Animal") ; end(); seen("Retry") }
            step("$prefix-search-tidal-offline") { searchFor("corte"); seen("Tidal is unreachable"); seen("Showing results from your library only.") }
            step("$prefix-search-tidal-loading") {
                searchFor("lento")
                waitFor { compose.onAllNodes(hasContentDescription("Loading results")).fetchSemanticsNodes().isNotEmpty() }
                compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
            }
            free.countDown()
            step("$prefix-search-tidal-scope") { searchFor("cerati"); chip("Streaming"); scrollTo("From the Tidal catalogue"); art() }
            chip("All")
            searchFor("")
            step("$prefix-lib-releases") {
                tab("Library")
                tap("Streaming")
                tap("Catalogue")
                scrollTo("Fuerza Natural")
                waitArt(covers[0], 300); waitArt(covers[1], 300)
            }
            step("$prefix-lib-releases-added") {
                compose.onAllNodes(hasContentDescription("Add to your library") and hasClickAction())[0]
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                waitFor { idleMain(); compose.onAllNodes(hasContentDescription("Remove from your library")).fetchSemanticsNodes().isNotEmpty() }
            }
        } finally { free.countDown(); ui.changeThemeMode(ThemeMode.SYSTEM); ui.selectLibrary(0); server.shutdown() }
    }

    /** Con sesión de Tidal ([pkce]: por la web, con Hi-Res), puesta después de sembrar: así la app no sincroniza ni cambia los datos. */
    private fun tidalSignedIn(library: Library, pkce: Boolean = true) {
        val api = library.tidal.api!!
        @Suppress("UNCHECKED_CAST")
        val session = api.javaClass.getDeclaredField("_session").apply { isAccessible = true }.get(api)
            as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalSession?>
        session.value = app.nimbeat.library.tidal.TidalSession("tok", "ref", "Bearer", System.currentTimeMillis() + 3_600_000, 7, "CL", "s", pkce = pkce)
        library.tidal.javaClass.getDeclaredMethod("refreshState").apply { isAccessible = true }.invoke(library.tidal)
        waitFor { library.tidal.state.value.connected && library.tidal.state.value.hiRes == pkce }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> flowOf(owner: Any, field: String) = owner.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(owner) as kotlinx.coroutines.flow.MutableStateFlow<T>

    /**
     * Sources, la página de cada fuente y la hoja «Add a source» (paso 10), con sus estados: actualizando, con error, con la
     * sesión vencida, muchas, parecidas y con nombres largos, dos muy distintas, una y ninguna. Con [low], solo lo que cambia
     * en una pantalla baja o ancha.
     */
    private fun captureSources(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        fun source(key: String, change: (app.nimbeat.library.db.SourceEntity) -> app.nimbeat.library.db.SourceEntity) =
            db { dao.updateSource(change(dao.source(seeded.sources.getValue(key))!!)) }
        val scans = flowOf<Map<Long, app.nimbeat.library.scan.ScanState>>(library, "_scans")
        fun scan(key: String, done: Int, total: Int, detail: String = "", phase: app.nimbeat.library.scan.ScanState.Phase = app.nimbeat.library.scan.ScanState.Phase.READING) {
            scans.value = scans.value + (seeded.sources.getValue(key) to app.nimbeat.library.scan.ScanState(phase, done, total, detail))
        }
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        source("dropbox") { it.copy(lastScanAt = now - 5 * 60_000L) }
        source("nas") { it.copy(lastScanAt = now - 26 * hour) }
        source("phone") { it.copy(lastScanAt = now - 9 * 24 * hour) }
        source("tidal") { it.copy(lastScanAt = now - hour - 1000) }
        tidalSignedIn(library)
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun gone(text: String) = waitFor { idleMain(); !has(text) }
        fun end() { repeat(4) { drag(compose.activity.window.decorView.height * 0.4f) } }
        fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        /** Abre la fila de una fuente: el nombre también está en la nube y en los avisos, que no se tocan. */
        fun openSource(name: String) {
            val row = hasText(name) and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("sources-list"))
            waitFor { idleMain(); compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }   // al volver, la página se lee otra vez
            scrollToNodeOrFail(row)
            compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.waitForIdle()
        }
        val sources = r(app.nimbeat.R.string.you_sources_title)
        val update = r(app.nimbeat.R.string.source_update_now)
        val cover = r(app.nimbeat.R.string.sources_cover_art)
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(r(app.nimbeat.R.string.tab_you)); youReady(); backdrop(mode == ThemeMode.DARK)
            tap(sources)
            step("$prefix-sources") { seen(thousands(1712)); seen(r(app.nimbeat.R.string.sources_overlap_note)); settle() }
            step("$prefix-sources-end") { end() }
            scrollTop()
            step("$prefix-sources-add") { tapDesc(r(app.nimbeat.R.string.sources_add)); seen(r(app.nimbeat.R.string.sources_add_server)); settle() }
            back()
            step("$prefix-sources-scan") { scan("nas", 802, 1292); seen("62"); settle() }
            scans.value = emptyMap()
            openSource("Dropbox")
            step("$prefix-src-dropbox") { if (land) scrollTo(update) else seen(update); settle() }
            if (!low) {
                step("$prefix-src-name") { tap(r(app.nimbeat.R.string.name)); seen(r(app.nimbeat.R.string.sources_name_body)); settle() }
                fieldWithKeyboard("$prefix-src-name-kb")
                back()
                step("$prefix-src-organize") { tap(r(app.nimbeat.R.string.sources_organize)); seen(r(app.nimbeat.R.string.sources_options_note)); seen(".flac"); settle() }
                back()
                step("$prefix-src-cover") { tap(cover); seen(r(app.nimbeat.R.string.sources_cover_body)); settle() }
                back()
                step("$prefix-src-location") { tap(r(app.nimbeat.R.string.source_location)); settle() }
                back()
            }
            step("$prefix-src-remove") { if (land) scrollTo(r(app.nimbeat.R.string.sources_remove_x, "Dropbox")); tap(r(app.nimbeat.R.string.sources_remove_x, "Dropbox")); seen(r(app.nimbeat.R.string.sources_remove_ask, "Dropbox")); settle() }
            back(); back()
            openSource("NAS")
            step("$prefix-src-nas") { if (land) scrollTo(r(app.nimbeat.R.string.sources_test)) else seen(r(app.nimbeat.R.string.sources_test)); settle() }
            step("$prefix-src-scan") { if (land) scrollTop(); scan("nas", 802, 1292); seen("62"); if (!low) seen(r(app.nimbeat.R.string.cancel)); settle() }
            scans.value = emptyMap()
            step("$prefix-src-error") {
                source("nas") { it.copy(lastError = "Couldn't list NAS: failed to connect to nas.local", lastScanAt = now - 18 * 60_000L) }
                seen(r(app.nimbeat.R.string.retry)); seen("nas.local"); settle()
            }
            back()
            if (!low) {
                openSource("Phone")
                step("$prefix-src-phone") { seen("Music"); settle() }
                back()
            }
            openSource("Jellyfin")
            step("$prefix-src-jellyfin") { seen("jellyfin.home:8096"); settle() }
            back(); scrollTop()
            step("$prefix-sources-error") {
                source("dropbox") { it.copy(lastError = app.nimbeat.library.dropbox.DropboxSource.RECONNECT) }
                seen(r(app.nimbeat.R.string.reconnect)); seen(r(app.nimbeat.R.string.retry)); settle()
            }
            step("$prefix-sources-error-end") { end() }
            if (!low) step("$prefix-sources-offline") {
                scrollTop()
                listOf("dropbox", "nas", "tidal", "jellyfin").forEach { k -> source(k) { it.copy(lastError = "Couldn't read it: unable to resolve host") } }
                seen(r(app.nimbeat.R.string.sources_many_failed, 4)); settle()
            }
            listOf("dropbox", "nas", "tidal", "jellyfin").forEach { k -> source(k) { it.copy(lastError = null) } }
            if (!low) {
                scrollTop()
                step("$prefix-sources-login") { compose.runOnUiThread { library.dropbox.begin(false) }; seen(r(app.nimbeat.R.string.sources_dropbox_waiting)); settle() }
                compose.runOnUiThread { library.dropbox.reset() }
                step("$prefix-sources-scan-all") { scan("nas", 802, 1292); scan("dropbox", 300, 0, phase = app.nimbeat.library.scan.ScanState.Phase.LISTING); scan("tidal", 3, 40, "Tidal: albums"); seen(r(app.nimbeat.R.string.sources_updating_many, 3)); settle() }
                scans.value = emptyMap()
            }
            // Cinco fuentes igual de grandes y con nombres largos: los círculos entran y los nombres no se pisan.
            val names = listOf("Dropbox personal de la familia", "Servidor de la casa de la playa", "Tarjeta de memoria del teléfono", "Discoteca compartida del trabajo", "Copia de seguridad del disco viejo")
            scrollTop()
            step("$prefix-sources-equal") {
                db {
                    val sql = library.db.openHelper.writableDatabase
                    val ids = seeded.sources.values.toList()
                    ids.forEachIndexed { i, id -> sql.execSQL("UPDATE instances SET location = location || '#' || id, sourceId = $id WHERE id % 5 = $i") }
                    ids.forEachIndexed { i, id -> dao.setSourceLabel(id, names[i]) }
                }
                seen(names[0]); settle()
            }
            step("$prefix-sources-equal-end") { end() }
            scrollTop()
            if (!low) step("$prefix-sources-many") {
                db {
                    val sql = library.db.openHelper.writableDatabase
                    listOf("Dropbox (work)" to SourceKind.DROPBOX, "Plex" to SourceKind.PLEX, "SFTP" to SourceKind.SFTP).forEachIndexed { i, (name, kind) ->
                        val id = dao.insertSource(app.nimbeat.library.db.SourceEntity(kind = kind, name = name, root = "/$i", account = "a$i", label = name, lastScanAt = now - 60_000L))
                        sql.execSQL("UPDATE instances SET sourceId = $id WHERE id % 5 = ${i + 1} AND id % 10 = ${i + 1}")
                    }
                }
                seen("Plex"); settle()
            }
            // La del S24: 4.264 canciones en una y 150 en otra.
            step("$prefix-sources-two") {
                db {
                    val sql = library.db.openHelper.writableDatabase
                    val (big, small) = seeded.sources.getValue("dropbox") to seeded.sources.getValue("phone")
                    sql.execSQL("UPDATE instances SET sourceId = $big")
                    sql.execSQL("UPDATE instances SET sourceId = $small WHERE id IN (SELECT id FROM instances ORDER BY id LIMIT 150)")
                    sql.execSQL("DELETE FROM instances WHERE sourceId = $big AND id NOT IN (SELECT id FROM instances WHERE sourceId = $big ORDER BY id LIMIT 4264)")
                    runBlocking { dao.sourceRows().first() }.forEach { if (it.id != big && it.id != small) dao.deleteSource(it.id) else dao.setSourceLabel(it.id, null) }
                    dao.deleteOrphanTracks()
                }
                seen(thousands(4264)); gone("Plex"); settle()
            }
            step("$prefix-sources-one") {
                db { dao.deleteSource(seeded.sources.getValue("phone")); dao.deleteOrphanTracks() }
                gone("Phone"); settle()
            }
            step("$prefix-sources-empty") {
                db { dao.deleteSource(seeded.sources.getValue("dropbox")); dao.deleteOrphanTracks(); dao.deleteOrphanAlbums() }
                seen(r(app.nimbeat.R.string.home_run_setup)); settle()
            }
        } finally { scans.value = emptyMap(); ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * La página de Tidal en Sources (paso 10): su fuente, sus hojas, sincronizando, con elementos omitidos, conectada por
     * código, con la sesión cerrada o vencida, sin conectar y sin claves en el APK.
     */
    private fun captureTidalSource(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val tidalId = seeded.sources.getValue("tidal")
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        val now = System.currentTimeMillis()
        db {
            dao.updateSource(dao.source(tidalId)!!.copy(lastScanAt = now - 3_601_000L))
            listOf(Triple(true, "Un millón de años luz", true), Triple(false, "Blue Train", true), Triple(true, "Lisa", false)).forEachIndexed { i, (out, title, on) ->
                dao.insertTidalChange(app.nimbeat.library.db.TidalChangeEntity(at = 1_766_500_000_000L - i * 3_600_000L, outbound = out, kind = "tracks", ref = "$i", title = title, on = on, pending = i == 2))
            }
        }
        compose.activity.getSharedPreferences("tidal", android.content.Context.MODE_PRIVATE).edit().putString("counts", "312,28,41,6").putLong("lastSync", now - 3_601_000L).commit()
        tidalSignedIn(library)
        val state = flowOf<app.nimbeat.library.tidal.TidalState>(library.tidal, "_state")
        val scans = flowOf<Map<Long, app.nimbeat.library.scan.ScanState>>(library, "_scans")
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun end() { repeat(4) { drag(compose.activity.window.decorView.height * 0.4f) } }
        fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        fun sheet(name: String, row: Int, has: Int, data: String? = null) {
            step("$prefix-$name") { scrollTo(r(row)); tap(r(row)); seen(r(has)); data?.let(::seen); settle() }
            back()
        }
        val account = r(app.nimbeat.R.string.ts_account)
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(r(app.nimbeat.R.string.tab_you)); youReady(); backdrop(mode == ThemeMode.DARK)
            tap(r(app.nimbeat.R.string.you_sources_title))
            step("$prefix-src-tidal") {
                val row = hasText("Tidal") and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("sources-list"))
                waitFor { idleMain(); compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
                scrollToNodeOrFail(row); compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); seen(account); seen(thousands(410)); settle()
            }
            step("$prefix-src-tidal-end") { end() }
            if (!low) {
                sheet("tidal-quality", app.nimbeat.R.string.ts_quality, app.nimbeat.R.string.ts_quality_mobile_body)
                sheet("tidal-enters", app.nimbeat.R.string.ts_what_enters, app.nimbeat.R.string.ts_playlists_body)
                sheet("tidal-follow", app.nimbeat.R.string.ts_on_follow, app.nimbeat.R.string.ts_follow_albums_body)
                sheet("tidal-two-way", app.nimbeat.R.string.ts_two_way, app.nimbeat.R.string.ts_changes_legend, data = "Lisa")
                sheet("tidal-owned", app.nimbeat.R.string.ts_if_owned, app.nimbeat.R.string.ts_prefer_mine_body)
                sheet("tidal-offline", app.nimbeat.R.string.ts_offline, app.nimbeat.R.string.ts_offline_body)
            }
            step("$prefix-tidal-account") { scrollTo(account); tap(account); seen(r(app.nimbeat.R.string.ts_web_login)); settle() }
            if (!low) step("$prefix-tidal-signout") { tap(r(app.nimbeat.R.string.ts_sign_out)); seen(r(app.nimbeat.R.string.ts_sign_out_ask)); settle() }
            back(); scrollTop()
            step("$prefix-tidal-syncing") {
                scans.value = mapOf(tidalId to app.nimbeat.library.scan.ScanState(app.nimbeat.library.scan.ScanState.Phase.READING, 12, 28, "Tidal: albums"))
                state.value = state.value.copy(syncing = true)
                seen("12 / 28"); settle()
            }
            scans.value = emptyMap()
            step("$prefix-tidal-issues") {
                state.value = state.value.copy(syncing = false, syncIssues = listOf(
                    app.nimbeat.library.tidal.TidalSyncIssue("Album", "Fuerza Natural", "incomplete list"),
                    app.nimbeat.library.tidal.TidalSyncIssue("Playlist", "Domingos largos de lluvia, café y vinilos que no terminan nunca", "HTTP 404")))
                seen(r(app.nimbeat.R.string.ts_show_list)); settle()
            }
            step("$prefix-tidal-issues-list") { tap(r(app.nimbeat.R.string.ts_show_list)); seen("HTTP 404"); settle() }
            back()
            state.value = state.value.copy(syncIssues = emptyList())
            if (!low) {
                step("$prefix-tidal-code") { state.value = state.value.copy(hiRes = false); seen(r(app.nimbeat.R.string.ts_signed_in_code)); scrollTo(account); tap(account); seen(r(app.nimbeat.R.string.ts_upgrade_hires)); settle() }
                back(); scrollTop()
                step("$prefix-tidal-error") {
                    db { dao.updateSource(dao.source(tidalId)!!.copy(lastError = "Tidal asks to wait a moment (HTTP 429).")) }
                    seen(r(app.nimbeat.R.string.retry)); settle()
                }
            }
            step("$prefix-tidal-expired") {
                db { dao.updateSource(dao.source(tidalId)!!.copy(lastError = "The Tidal session expired. Connect the account again.")) }
                state.value = state.value.copy(connected = false)
                seen(r(app.nimbeat.R.string.ts_connect_tidal)); settle()
            }
            if (!low) {
                step("$prefix-tidal-signed-out") {
                    db { dao.updateSource(dao.source(tidalId)!!.copy(lastError = null)) }
                    seen(r(app.nimbeat.R.string.sources_signed_out)); settle()
                }
                step("$prefix-sources-signed-out") { back(); seen(r(app.nimbeat.R.string.sources_x_signed_out, "Tidal")); settle() }
                val open = hasText("Tidal") and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("sources-list"))
                waitFor { idleMain(); compose.onAllNodes(open).fetchSemanticsNodes().isNotEmpty() }
                scrollToNodeOrFail(open); compose.onAllNodes(open)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                step("$prefix-tidal-connect") {
                    db { dao.deleteSource(tidalId) }
                    state.value = state.value.copy(sourceId = null); seen(r(app.nimbeat.R.string.ts_connect_account)); settle()
                }
                step("$prefix-tidal-nokeys") { state.value = state.value.copy(available = false); seen(r(app.nimbeat.R.string.ts_no_keys)); settle() }
            }
        } finally {
            compose.activity.getSharedPreferences("tidal", android.content.Context.MODE_PRIVATE).edit().clear().commit()
            scans.value = emptyMap(); ui.changeThemeMode(ThemeMode.SYSTEM)
        }
    }

    /**
     * Las páginas del catálogo de Tidal (paso 10): álbum (también con dos discos, agregado y con me gusta), artista y mix, su
     * menú, la información de una canción, la calidad, cargando y sin conexión. Con [low], solo lo que cambia.
     */
    private fun captureTidalPages(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val server = okhttp3.mockwebserver.MockWebServer()
        val images = HashMap<String, ByteArray>()
        fun cover(n: Int) = "0000000$n-0000-0000-0000-000000000000"
        fun page(items: List<org.json.JSONObject>) = org.json.JSONObject().put("items", org.json.JSONArray(items)).put("totalNumberOfItems", items.size)
        fun artist(id: Long, name: String) = org.json.JSONObject().put("id", id).put("name", name).put("picture", cover(4))
        fun tags(hiRes: Boolean) = org.json.JSONObject().put("tags", org.json.JSONArray().put("LOSSLESS").apply { if (hiRes) put("HIRES_LOSSLESS") })
        fun albumJson(id: Long, title: String, year: Int, hiRes: Boolean, art: Int, type: String = "ALBUM") = org.json.JSONObject().put("id", id)
            .put("title", title).put("numberOfTracks", 6).put("duration", 1520).put("releaseDate", "$year-11-20").put("type", type).put("explicit", id == 200L)
            .put("audioQuality", if (hiRes) "HI_RES_LOSSLESS" else "LOSSLESS").put("cover", cover(art))
            .put("artists", org.json.JSONArray().put(artist(5, "Gustavo Cerati"))).put("mediaMetadata", tags(hiRes))
        fun track(id: Long, title: String, n: Int, disc: Int = 1, hiRes: Boolean = true, ready: Boolean = true, guest: String? = null) = org.json.JSONObject().put("id", id)
            .put("title", title).put("trackNumber", n).put("volumeNumber", disc).put("duration", 200 + 17 * id).put("isrc", "ARX0000000$id")
            .put("audioQuality", if (hiRes) "HI_RES_LOSSLESS" else "LOSSLESS").put("streamReady", ready).put("allowStreaming", ready).put("streamStartDate", "2009-09-01")
            .put("artists", org.json.JSONArray().put(artist(5, "Gustavo Cerati")).apply { if (guest != null) put(artist(9, guest)) })
            .put("album", org.json.JSONObject().put("id", 200).put("title", "Fuerza Natural").put("cover", cover(1))).put("mediaMetadata", tags(hiRes))
        val tracks = listOf(track(1, "Fuerza natural", 1), track(2, "Deja vu", 2), track(3, "Magia (versión extendida para radio con introducción hablada)", 3, guest = "Fernando Samalea"),
            track(4, "Amor sin rodeos", 1, 2, hiRes = false), track(5, "Tracción a sangre", 2, 2), track(6, "Desastre", 3, 2, ready = false))
        val free = java.util.concurrent.CountDownLatch(1)
        fun ok(body: Any) = okhttp3.mockwebserver.MockResponse().setBody(body.toString()).setHeader("Content-Type", "application/json")
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                val path = request.requestUrl!!.encodedPath
                images[path.substringAfterLast('/')]?.let { return okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(it)) }
                return when {
                    request.method != "GET" -> ok("{}")
                    path.endsWith("/albums/200/tracks") -> ok(page(tracks))
                    path.endsWith("/albums/200") -> ok(albumJson(200, "Fuerza Natural", 2009, true, 1))
                    path.endsWith("/albums/202") -> { free.await(60, java.util.concurrent.TimeUnit.SECONDS); ok(albumJson(202, "Siempre es hoy", 2002, false, 2)) }
                    path.endsWith("/artists/5/toptracks") -> ok(page(tracks.take(5)))
                    path.endsWith("/artists/5/albums") -> ok(page(listOf(albumJson(200, "Fuerza Natural", 2026, true, 1), albumJson(201, "Ahí vamos, edición aniversario con todas las tomas descartadas", 2006, false, 2),
                        albumJson(202, "Siempre es hoy", 2002, false, 3), albumJson(203, "Crimen", 2006, false, 2, "SINGLE"))))
                    path.endsWith("/search") -> ok(org.json.JSONObject().put("artists", page(listOf(artist(5, "Gustavo Cerati")))))
                    path.endsWith("/artists/5") -> ok(artist(5, "Gustavo Cerati"))
                    path.endsWith("/pages/my_collection_my_mixes") -> ok(org.json.JSONObject().put("items", org.json.JSONArray(listOf(org.json.JSONObject().put("id", "00mix0").put("mixType", "DAILY_MIX")
                        .put("title", "Rock en español mix").put("subTitle", "Gustavo Cerati, Soda Stereo, Charly García")
                        .put("images", org.json.JSONObject().put("MEDIUM", org.json.JSONObject().put("url", server.url("/img/mix").toString())))))))
                    path.endsWith("/mixes/00mix0/items") -> ok(page(tracks.map { org.json.JSONObject().put("type", "track").put("item", it) }))
                    else -> okhttp3.mockwebserver.MockResponse().setResponseCode(500)
                }
            }
        }
        server.start()
        val seeded = FidelityFixture.seed(compose.activity, server.url("/v1/").toString() to server.url("/auth/").toString())
        val library = seeded.library
        images["mix"] = File(seeded.covers.getValue("animal")).readBytes()
        tidalSignedIn(library)
        val favorites = flowOf<app.nimbeat.library.tidal.TidalFavorites>(library.tidal, "_favorites")
        favorites.value = app.nimbeat.library.tidal.TidalFavorites(tracks = setOf(2L), artists = setOf(5L))
        // Las portadas del catálogo, ya en la caché de imágenes de Tidal: en la prueba no se sale a internet.
        val cached = File(compose.activity.cacheDir, "tidal-img").apply { mkdirs() }
        fun cache(n: Int, id: String, px: Int): String {
            val link = "https://resources.tidal.com/images/${cover(n).replace('-', '/')}/${px}x$px.jpg"
            val name = java.security.MessageDigest.getInstance("SHA-1").digest(link.toByteArray()).joinToString("") { "%02x".format(it) }
            return File(cached, "$name.jpg").also { File(seeded.covers.getValue(id)).copyTo(it, overwrite = true) }.path
        }
        val covers = listOf("train", "bocanada", "amor").mapIndexed { i, id -> cache(i + 1, id, 640) }
        val photo = cache(4, "bocanada", 750)
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(seeded.sources.getValue("tidal")) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        fun half() = drag(compose.activity.window.decorView.height * 0.35f)
        val more = r(app.nimbeat.R.string.td_add_to_the_library)
        val library0 = r(app.nimbeat.R.string.tab_library)
        fun open(title: String) { scrollTo(title); tap(title) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(library0); tap(r(app.nimbeat.R.string.lib_tab_catalog)); if (land) scrollTo("Rock en español mix") else seen("Rock en español mix"); backdrop(mode == ThemeMode.DARK)
            step("$prefix-td-album") { open("Fuerza Natural"); seen(more); waitArt(covers[0], 600); settle() }
            step("$prefix-td-album-songs") { scrollTo("Deja vu"); settle() }
            if (!low) {
                step("$prefix-td-song-info") { scrollTo("Amor sin rodeos"); longPress("Amor sin rodeos", r(app.nimbeat.R.string.info_not_in_lib)); settle() }
                closeSheet(); scrollTop()
                step("$prefix-td-album-menu") {
                    compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.more_options_x, "Fuerza Natural")) and hasClickAction())[0]
                        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                    seen(r(app.nimbeat.R.string.add_to_queue)); settle()
                }
                closeSheet()
                step("$prefix-td-quality") { tapAction(r(app.nimbeat.R.string.cr_change_x, r(app.nimbeat.R.string.ts_quality))); seen(r(app.nimbeat.R.string.cr_aac)); settle() }
                closeSheet()
                step("$prefix-td-album-liked") {
                    favorites.value = favorites.value.copy(albums = setOf(200L)); scrollTop(); seen(r(app.nimbeat.R.string.td_in_lib_and_fav)); settle()
                }
            }
            back(); scrollTop()
            step("$prefix-td-mix") { open("Rock en español mix"); if (land) scrollTo("Deja vu") else seen("Deja vu"); waitArt(covers[0], 200); repeat(6) { Thread.sleep(80); settle() } }
            step("$prefix-td-artist") {
                tab(r(app.nimbeat.R.string.tab_search))
                // Otra búsqueda que la de [captureSearchTidal]: la app recuerda la última del catálogo, también entre pruebas.
                searchFor("gustavo"); scrollTo(r(app.nimbeat.R.string.td_following))
                // La del catálogo es la última: antes puede estar la del artista de la biblioteca.
                val rows = compose.onAllNodes(hasText("Gustavo Cerati") and hasText(r(app.nimbeat.R.string.search_kind_artist)) and hasClickAction())
                rows[rows.fetchSemanticsNodes().size - 1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                if (!land) seen(r(app.nimbeat.R.string.td_top)); waitArt(photo, 600); waitArt(covers[0], 200); settle()
            }
            reach("$prefix-td-artist", r(app.nimbeat.R.string.td_top))
            step("$prefix-td-artist-albums") { scrollTo(r(app.nimbeat.R.string.albums_title)); waitArt(covers[1], 300); settle() }
            if (!low) step("$prefix-td-artist-end") { repeat(4) { half() }; seen(r(app.nimbeat.R.string.td_eps)); waitArt(covers[1], 300); settle() }
            step("$prefix-td-error") { scrollToNodeOrFail(hasText("Ahí vamos", substring = true)); compose.onAllNodes(hasText("Ahí vamos", substring = true) and hasClickAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); seen(r(app.nimbeat.R.string.retry)); settle() }
            back()
            if (!low) step("$prefix-td-loading") { open("Siempre es hoy"); settle() }
        } finally { free.countDown(); ui.changeThemeMode(ThemeMode.SYSTEM); ui.selectLibrary(0); server.shutdown() }
    }

    /** «Biblioteca» entera en la barra a 360 dp y las hojas en español. */
    private fun captureSpanish(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        albumData(seeded)
        val library = seeded.library
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val queued = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(queued, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        runBlocking { library.lyrics.saveOwn(lyricsRequestOf(player, queued[1]), fixtureLyrics()) }
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-library") { tab("Biblioteca"); seen("Clics Modernos"); waitArt(seeded.covers.getValue("clics"), 300) }
            step("$prefix-07-album") { scrollTo("Canción Animal"); tap("Canción Animal"); seen("8 de 10 descargadas"); waitArt(seeded.covers.getValue("animal"), 600) }
            step("$prefix-36-menu") { tapDesc("Más opciones de (En) el séptimo día"); seen("Información y copias") }
            step("$prefix-41-info") { tap("Información y copias"); seen("Unidas por") }
            back()
            step("$prefix-40-copies") { tapAction("Cuál copia suena"); seen("Respaldo") }
            back(); back()
            step("$prefix-31-playing") { openPlaying("Cerrar Reproduciendo"); waitArt(seeded.covers.getValue("animal"), 900) }
            step("$prefix-33-playing-queue") { tap("Cola"); seen("AGREGADAS POR TI") }
            step("$prefix-32-playing-lyrics") { tap("Letras"); seen("La distancia se hace canción") }
            step("$prefix-32-lyrics-options") { tapDesc("Más opciones de Un millón de años luz"); tap("Opciones de la letra"); seen("Buscar otra en LRCLIB") }
            back()
            compose.runOnUiThread {
                player.showPlayingForTest(queued, 1, 161.01, playingSource(), processedPath(), "FiiO Q11")
                player.updateDsp(app.nimbeat.player.Eq.Settings(eqOn = true, preset = hdPreset(), base = hdPreset().name, crossfeed = 2))
            }
            step("$prefix-34-sound-processed") { tap("Sonido"); seen("Todos los ajustes de sonido"); seen("1 de 6 pasos cambia el sonido") }
            back()
            step("$prefix-35-path-processed") { tapAction("Abrir la ruta de señal"); seen("Del archivo al oído") }
            step("$prefix-35-path-processed-end") { scrollTo("¿Qué significan los niveles?") }
            back()
            // Search en español (paso 6).
            tapDesc("Cerrar Reproduciendo")
            tab("Buscar")
            step("$prefix-09-search") { seen("Busca por palabras sueltas"); seen("Jellyfin") }
            step("$prefix-10-search-results") { searchFor("cerati"); seen("MEJOR RESULTADO"); seen("Bocanada"); waitArt(seeded.covers.getValue("bocanada"), 300) }
            step("$prefix-search-many") { searchFor("a"); chip("Mi música"); seen("Ver todos los artistas"); waitArt(seeded.covers.getValue("animal"), 200) }
            step("$prefix-search-seeall") { scrollTo("Canciones"); compose.onAllNodes(hasText("Ver todas las canciones", substring = true) and hasClickAction())[0]
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); seen("para “a”") }
            back()
            step("$prefix-search-none") { searchFor("qwzx"); seen("Sin resultados para “qwzx”") }
            step("$prefix-lib-folders-accounts") {
                Thread { realAccounts(library.dao, "Ana") }.apply { start(); join() }
                tab("Biblioteca"); tap("Carpetas")
                seen("Almacenamiento interno › Music"); seen("Ana · /Music")
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * Reproduciendo, cola y letras (paso 4): los paneles, sus hojas y sus estados. Las pantallas 31 a 35 salen en
     * [capture]. Con [low], solo lo que cambia en una pantalla baja.
     */
    private fun capturePlayer(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val player = Player(compose.activity)
        player.onSeekForTest = {}
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        val added = runBlocking {
            val db = library.dao.allTracks().first()
            val ids = listOf("Blue in Green", "El amor después del amor").mapNotNull { title -> db.firstOrNull { it.title == title }?.id }
            library.playablesOf(ids).map(::trackOf).map { it.copy(addedByUser = true) }
        }
        val queued = listOf(album[1]) + added + album.drop(2)
        val online = library.lyrics.online
        library.lyrics.online = false
        fun play(tracks: List<Player.Track> = queued, path: Player.Path = playingPath(), source: Player.Source = playingSource()) =
            compose.runOnUiThread { player.showPlayingForTest(tracks, 0, 161.01, source, path, "FiiO Q11") }
        play()
        seedOutputs(player)
        runBlocking {
            library.lyrics.saveOwn(lyricsRequestOf(player, album[1]), fixtureLyrics())
            library.lyrics.saveOwn(lyricsRequestOf(player, album[2]), "Primera línea sin tiempo\nSegunda línea sin tiempo\nTercera línea, algo más larga para ver cómo se parte en dos renglones\nCuarta línea")
        }
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun art() = waitArt(seeded.covers.getValue("animal"), 900)
        fun menu(title: String) = tapDesc("More options for $title")
        fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            openPlaying()
            seen("Un millón de años luz")
            if (low) {
                step("$prefix-31-playing") { art() }
                // La columna entera se desplaza (no es una lista): se arrastra la pantalla.
                fun swipe(up: Boolean) {
                    // En dos columnas se desplaza la de los controles, a la derecha.
                    compose.onRoot().performTouchInput {
                        val x = if (land) width * .75f else centerX
                        val (low, high) = if (land) height * .85f to height * .25f else bottom - 1 to top
                        val (a, b) = if (up) low to high else high to low
                        swipe(androidx.compose.ui.geometry.Offset(x, a), androidx.compose.ui.geometry.Offset(x, b), 600)
                    }
                    settle()
                }
                step("$prefix-31-playing-end") { swipe(true); waitFor { compose.onAllNodesWithText("Up next")[0].isDisplayed() } }
                repeat(2) { swipe(false) }
                step("$prefix-32-playing-lyrics") { tap("Lyrics"); seen("La distancia se hace canción") }
                step("$prefix-33-playing-queue") { tap("Up next"); seen("ADDED BY YOU"); waitArt(seeded.covers.getValue("animal"), 300); settle() }
                step("$prefix-34-sound-sheet") { tap("Sound"); seen("All sound settings"); settle() }
                back()
                step("$prefix-35-path") { tapAction("Open the signal path"); seen("From the file to your ears"); settle() }
                return
            }
            step("$prefix-36-menu-playing") { art(); menu("Un millón de años luz"); seen("Info and copies") }
            back()
            step("$prefix-34-sound-button") { tap("Sound"); seen("All sound settings"); seen("6 steps · nothing changed") }
            back()
            step("$prefix-31-loading") {
                compose.runOnUiThread { player.showBusyForTest(true) }
                seen("Buffering from"); art()
            }
            compose.runOnUiThread { player.showBusyForTest(false) }
            step("$prefix-31-error") {
                compose.runOnUiThread { player.notify("NAS is offline. Playing the Dropbox copy of this song instead.") }
                seen("NAS is offline"); art()
            }
            compose.runOnUiThread { player.clearMessage() }
            // Cada nivel de la franja: solo lo que dicen las etapas.
            val base = playingPath().stages
            step("$prefix-31-level-processed") {
                play(path = Player.Path(Player.Level.PROCESSED, null, base.take(3) + Player.Stage("Ecualizador", "Flat") +
                    Player.Stage("Crossfeed", "Medium") + base.drop(3)))
                seen("Lossless, processed"); art()
            }
            step("$prefix-31-level-mixed") {
                play(path = Player.Path(Player.Level.MIXED, null, base.take(3) + Player.Stage("Android", "Android mixer · 48 kHz") +
                    Player.Stage("Volumen", "Android volume") + base.drop(4)))
                seen("Mixed by Android"); art()
            }
            step("$prefix-31-level-altered") {
                play(path = Player.Path(Player.Level.RESAMPLED, null, base.take(3) + Player.Stage("Android", "Android mixer · 48 kHz") +
                    Player.Stage("Bluetooth", "LDAC · 990 kbps") + Player.Stage("Salida", "WH-1000XM5")))
                // Con Bluetooth el volumen es el de Android.
                compose.runOnUiThread { player.showOutputForTest(control = Player.VolumeControl.ANDROID) }
                seen("Bluetooth compresses"); art()
            }
            step("$prefix-31-long") {
                val long = "Blue Train (alternate take 8, with the complete studio talk before it)"
                play(listOf(queued[0].copy(tags = Player.TrackMeta(long,
                    "John Coltrane & Thelonious Monk Quartet with a very long list of guests", "The Complete Blue Train Sessions at Van Gelder Studio", null),
                    info = queued[0].info?.copy(title = long))) + queued.drop(1))
                seen("alternate take 8"); art()
            }
            step("$prefix-31-nocover") {
                play(listOf(queued[0].copy(artPath = null)) + queued.drop(1))
                seen("Un millón de años luz"); settle()
            }
            play()
            // Letras.
            step("$prefix-32-lyrics-menu") { tap("Lyrics"); seen("La distancia se hace canción"); menu("Un millón de años luz"); seen("Info and copies"); seen("Lyrics options") }
            step("$prefix-32-lyrics-options") { tap("Lyrics options"); seen("Search LRCLIB for another") }
            step("$prefix-32-lyrics-offset") { tap("Shift timing ±"); seen("Offset +0.00 s") }
            tapDesc("Close offset")
            step("$prefix-32-lyrics-footer") { scrollTo("Lyrics options"); seen("synced.") }
            step("$prefix-32-lyrics-unsynced") { play(listOf(album[2]) + album.drop(3)); seen("These lyrics have no timing") }
            step("$prefix-32-lyrics-missing") { play(listOf(album[4]) + album.drop(5)); seen("No lyrics for this song") }
            // Buscando: la base no responde mientras sus hilos están ocupados.
            val free = java.util.concurrent.CountDownLatch(1)
            step("$prefix-32-lyrics-searching") {
                repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
                play(listOf(album[5]) + album.drop(6))
                seen("Looking for the lyrics")
            }
            free.countDown()
            play()
            // Cola.
            step("$prefix-33-queue-long") {
                tap("Up next"); seen("ADDED BY YOU"); waitArt(seeded.covers.getValue("animal"), 300)
                repeat(2) { drag(compose.activity.window.decorView.height * 0.3f) }
            }
            repeat(3) { drag(-compose.activity.window.decorView.height * 0.4f) }
            step("$prefix-33-queue-menu") { menu("Un millón de años luz"); seen("Quality of this queue") }
            back()
            step("$prefix-33-queue-longpress") { longPress("Té para tres", "Choose another copy of Té para tres") }
            back()
            step("$prefix-33-queue-snack") {
                tapDesc("Remove Blue in Green from the queue")
                seen("Removed from Up next"); settle()
            }
            step("$prefix-33-queue-empty") {
                tap("Clear"); seen("Nothing added"); settle()
            }
            // Sin nada en cola.
            step("$prefix-31-nothing") {
                waitFor { idleMain(); compose.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }   // que el aviso ya se haya ido
                compose.runOnUiThread { player.showQueueForTest(emptyList(), -1) }
                seen("What shall we play?"); seen("4,318 songs"); seen("Recently added"); seen("Liked songs"); settle()
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM); library.lyrics.online = online }
    }

    private fun hdPreset() = app.nimbeat.player.Eq.Preset("HD 650 (AutoEQ)", app.nimbeat.player.Eq.Kind.PARAMETRIC,
        listOf(app.nimbeat.player.Eq.Band(app.nimbeat.player.Eq.Type.PEAK, 3000.0, -3.0, 1.2)))

    private fun processedPath() = playingPath().stages.let { base ->
        Player.Path(Player.Level.PROCESSED, null, base.take(3) + Player.Stage("Ecualizador", "HD 650 (AutoEQ) · 1 band") +
            Player.Stage("Crossfeed", "Bauer · Medium") + base.drop(3))
    }

    /**
     * Paso 5: la hoja de Sonido (`SH.sound`) y la ruta de señal (`V.path`) en sus estados. Las salidas y el volumen que
     * no existen en Robolectric se ponen con los ganchos de prueba, sin abrir ningún audio.
     */
    private fun captureSound(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val player = Player(compose.activity)
        player.onSeekForTest = {}
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val queued = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        val dac = "usb:fidelity:q11"
        val bt = "bt:fixture:wh1000"
        val living = app.nimbeat.remote.RemoteDevice("fixture:living", "Living room", app.nimbeat.remote.RemoteDevice.Kind.CAST,
            "sends the original file")
        val eqOff = app.nimbeat.player.Eq.Settings(preset = hdPreset(), base = hdPreset().name)
        val eqOn = eqOff.copy(eqOn = true, crossfeed = 2)
        val base = playingPath().stages
        /** Deja el reproductor como se pide, desde la base: bit-perfect por el DAC en exclusivo. */
        fun state(
            path: Player.Path = playingPath(), source: Player.Source = playingSource(), dsp: app.nimbeat.player.Eq.Settings = eqOff,
            output: String = dac, control: Player.VolumeControl = Player.VolumeControl.HARDWARE, usbMode: Player.Output = Player.Output.EXCLUSIVE,
            remote: app.nimbeat.remote.RemoteDevice? = null, connecting: app.nimbeat.remote.RemoteDevice? = null, label: String = "Q11",
        ) = compose.runOnUiThread {
            player.showPlayingForTest(queued, 1, 161.01, source, path, "FiiO Q11")
            player.showOutputForTest(output, control, usbMode, remote, connecting, label)
            player.updateDsp(dsp)
        }
        compose.runOnUiThread { player.showPlayingForTest(queued, 1, 161.01, playingSource(), playingPath(), "FiiO Q11") }
        // El volumen de Android al 60 %, para ver el deslizador con algo lleno.
        compose.activity.getSystemService(android.media.AudioManager::class.java).let { am ->
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) * 0.6f).toInt(), 0)
        }
        seedOutputs(player)
        state()
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
        fun sheet() { tap("Sound"); seen("All sound settings"); settle() }
        fun path() { tapAction("Open the signal path"); seen("From the file to your ears"); settle() }
        fun noSnack() = waitFor { idleMain(); compose.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty() }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            openPlaying()
            seen("Un millón de años luz")
            step("$prefix-34-sound-perfect") { sheet(); seen("6 steps · nothing changed"); seen("Volume is on the FiiO Q11 knob"); seen("HD 650 (AutoEQ)") }
            back()
            step("$prefix-35-path-perfect") { path(); seen("Every step keeps the original samples") }
            step("$prefix-35-path-meanings") { tap("What do the levels mean?"); seen("Each level says"); scrollTo("What do the levels mean?") }
            back()
            // Sin pérdida, procesado: «Make it bit-perfect» y Deshacer.
            state(processedPath(), dsp = eqOn)
            step("$prefix-34-sound-processed") { sheet(); seen("1 of 6 steps changes the sound"); seen("This turns off the equalizer, turns off crossfeed. You can undo it.") }
            step("$prefix-34-sound-after-bp") {
                tap("Make it bit-perfect")
                assertEquals(false, player.dsp.eqOn)
                assertEquals(0, player.dsp.crossfeed)
                // Lo que haría el motor al rehacer la ruta.
                compose.runOnUiThread { player.showPlayingForTest(queued, 1, 161.01, playingSource(), playingPath(), "FiiO Q11") }
                seen("Undo"); seen("6 steps · nothing changed"); settle()
            }
            tap("Undo")
            assertEquals(true, player.dsp.eqOn)
            assertEquals(2, player.dsp.crossfeed)
            back()
            state(processedPath(), dsp = eqOn)
            step("$prefix-35-path-processed") { path(); seen("Lossless, but step 4 changes the sound"); seen("Make it bit-perfect") }
            step("$prefix-35-path-processed-end") { scrollTo("What do the levels mean?") }
            step("$prefix-35-path-after-bp") {
                scrollTo("Make it bit-perfect"); tap("Make it bit-perfect"); seen("Undo"); settle()
                assertEquals(false, player.dsp.eqOn)
            }
            noSnack()
            back()
            // Alterado por Bluetooth, con el DAC conectado.
            val btPath = Player.Path(Player.Level.MIXED, "Android mixes and Bluetooth compresses with LDAC.",
                base.take(3) + Player.Stage("Salida", "Chosen: WH-1000XM5 · AAudio 48 kHz float") + Player.Stage("Bluetooth", "Codec LDAC · 990 kbps"))
            state(btPath, output = bt, control = Player.VolumeControl.ANDROID, label = "WH-1000XM5")
            step("$prefix-34-sound-bluetooth") { sheet(); seen("Bluetooth re-encodes the music"); seen("Choose another output") }
            back()
            step("$prefix-35-path-bluetooth") { path(); seen("Choose another output") }
            step("$prefix-34-sound-from-path") { scrollTo("Choose another output"); tap("Choose another output"); seen("All sound settings"); settle() }
            back(); back()
            // Altavoz, mezclado por Android.
            val speakerPath = Player.Path(Player.Level.MIXED, "Android mixes with the other apps and may resample.",
                base.take(3) + Player.Stage("Salida", "Phone speaker · AAudio 48 kHz float"))
            state(speakerPath, output = Player.SPEAKER, control = Player.VolumeControl.ANDROID, label = "Phone speaker")
            step("$prefix-34-sound-speaker") { sheet(); seen("Mixed by Android") }
            back()
            step("$prefix-35-path-speaker") { path(); seen("Choose another output") }
            back()
            // Bit-perfect solicitado: el DAC compartido por el mezclador de Android.
            val requested = Player.Path(Player.Level.BIT_PERFECT_REQUESTED, null, base.take(3) +
                Player.Stage("Android", "Mixer: bit-perfect requested at 96 kHz") + Player.Stage("Salida", "USB through Android · 96 kHz"))
            state(requested, control = Player.VolumeControl.ANDROID, usbMode = Player.Output.SHARED)
            step("$prefix-34-sound-requested") { sheet(); seen("Bit-perfect requested"); seen("switches to exclusive output") }
            back()
            step("$prefix-35-path-requested") { path() }
            back()
            // Volumen digital de Nimbeat (el DAC no tiene volumen por USB).
            state(Player.Path(Player.Level.DIGITAL_VOLUME, "At 100% the signal passes untouched again (bit-perfect).", base),
                control = Player.VolumeControl.SOFTWARE)
            step("$prefix-34-sound-software-volume") { sheet(); seen("Digital volume with dither") }
            back()
            // DSD por DoP, con volumen fijo.
            val dsd = Player.Source(codec = "dsd", dsd = true, sampleRate = 2_822_400, channels = 2, bits = 1, seconds = 318.0,
                lossless = true, floatSource = false, bitrate = 5_645_000, dsdMultiple = 64)
            state(Player.Path(Player.Level.PATH_BIT_PERFECT, "If the DAC shows DSD, the DoP arrived intact.", base), source = dsd,
                control = Player.VolumeControl.FIXED)
            step("$prefix-34-sound-dsd") { sheet(); seen("Fixed (unconverted DSD)") }
            back()
            step("$prefix-35-path-dsd") { path(); seen("the DoP arrived intact") }
            back()
            // Equipo de la red.
            val cast = Player.Path(Player.Level.REMOTE_ORIGINAL, "From there the device decides: Nimbeat can't see whether it plays it unchanged.", listOf(
                base[0], Player.Stage("Envío", "The original file (audio/flac)"), Player.Stage("Equipo", "Chromecast · Living room"),
                Player.Stage("Entre canciones", "The next one is preloaded"), Player.Stage("Volumen", "The device's own volume")))
            state(cast, output = dac, control = Player.VolumeControl.REMOTE, remote = living)
            step("$prefix-34-sound-network") { sheet(); seen("Original file to the device") }
            back()
            step("$prefix-35-path-network") { path() }
            back()
            state(connecting = living)
            step("$prefix-34-sound-connecting") { sheet() }
            back()
            // La búsqueda en la red sin equipos.
            state()
            sheet()
            compose.runOnUiThread { player.remotes.devices.clear(); player.remotes.showSearchForTest(true) }
            step("$prefix-34-sound-searching") { seen("Looking for Chromecast and DLNA") }
            compose.runOnUiThread { player.remotes.showSearchForTest(false) }
            step("$prefix-34-sound-none") { seen("No devices found on your network."); seen("Search again") }
            compose.runOnUiThread {
                player.remotes.showSearchForTest(false, "Connect to a Wi-Fi network to see the devices in your home.")
                player.notify("Couldn't connect to Living room.")
            }
            step("$prefix-34-sound-problem") { seen("Connect to a Wi-Fi network"); seen("Couldn't connect") }
            // Nombres largos y sin nada sonando.
            compose.runOnUiThread {
                player.clearMessage()
                player.remotes.showSearchForTest(false)
                player.remotes.devices.add(living.copy(name = "Living room speakers by the window, second floor"))
                player.names[dac] = "FiiO Q11 on the desk with the long braided cable"
                player.names[bt] = "WH-1000XM5 of the living room sofa, the black ones"
            }
            step("$prefix-34-sound-long") { seen("second floor"); settle() }
            compose.runOnUiThread { player.showQueueForTest(emptyList(), -1) }
            step("$prefix-34-sound-nothing") {
                waitFor { idleMain(); compose.onAllNodesWithText("Path ›").fetchSemanticsNodes().isEmpty() }
                settle()
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * El fondo ya en el tema pedido: los colores de la portada se calculan aparte y entran en 300 ms. Sin esto, la primera
     * captura podía salir a mitad del cambio (con manchas oscuras en el tema claro).
     */
    private fun backdrop(dark: Boolean) {
        waitFor {
            idleMain(); compose.mainClock.advanceTimeBy(100); compose.waitForIdle()
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height / 8, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val light = android.graphics.Color.luminance(bmp.getPixel(view.width * 15 / 100, 4))
            bmp.recycle()
            if (dark) light < .2f else light > .5f
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    /** El fondo ya tomó el color de la portada (rojo), o ya lo dejó por el de reposo. */
    private fun tint(red: Boolean) {
        waitFor {
            idleMain(); compose.mainClock.advanceTimeBy(100); compose.waitForIdle()
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height / 8, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val c = bmp.getPixel(view.width * 15 / 100, 4)
            bmp.recycle()
            (android.graphics.Color.red(c) - android.graphics.Color.blue(c) > 8) == red
        }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    /** You ya leyó todo lo que muestra: fuentes, canciones, descargas, reproducciones del mes y espacio. */
    private fun youReady() {
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        val r = compose.activity.resources
        val month = r.getString(app.nimbeat.R.string.you_history_detail, "").trim()
        val offline = r.getString(app.nimbeat.R.string.you_download_detail, "").trim()
        waitFor { idleMain(); has(r.getQuantityString(app.nimbeat.R.plurals.you_connected, 5, 5)) && has(thousands(4318)) && has(month) && has(offline) }
    }

    /**
     * You, la hoja de perfil y el historial (paso 7): los dos perfiles, la búsqueda de ajustes, descargas, una fuente que
     * pide iniciar sesión, otra sin conexión, cargando y sin fuentes; historial corto, largo, apagado y vacío. Con [low],
     * solo lo que cambia en una pantalla baja o ancha.
     */
    private fun captureYou(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        albumData(seeded)
        val library = seeded.library
        val dao = library.dao
        val resolver = compose.activity.contentResolver
        val cache = compose.activity.cacheDir
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0); changeProfile(ListenerProfile.AUDIOPHILE) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        val now = System.currentTimeMillis()
        val old = now - 20L * 24 * 3600 * 1000
        // Como en el prototipo: 312 canciones descargadas (2,1 GB) y 1.204 reproducciones en el mes.
        db {
            val file = File(cache, "you-download.flac").apply { writeBytes(ByteArray(1000)) }
            val sql = library.db.openHelper.writableDatabase
            sql.execSQL("INSERT OR IGNORE INTO offline (instanceId, path, rev, size, addedAt, quality, format, checkedAt) " +
                "SELECT id, '${file.path}', rev, 7300000, 0, 'max', '', 0 FROM instances WHERE id NOT IN (SELECT instanceId FROM offline) LIMIT 304")
            val gone = seeded.sources.getValue("nas")
            repeat(1194) { dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = gone, location = "you:$it", playedAt = old - it * 1000L)) }
        }
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun gone(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
        fun end() { repeat(5) { drag(compose.activity.window.decorView.height * 0.4f) } }
        fun twelve() = seen(thousands(1204))
        val you = r(app.nimbeat.R.string.tab_you)
        val essential = r(app.nimbeat.R.string.setup_essential)
        val essentialOn = r(app.nimbeat.R.string.profile_on, essential)
        val history = r(app.nimbeat.R.string.lib_history)
        val sheet = r(app.nimbeat.R.string.profile)
        try {
            android.provider.Settings.System.putString(resolver, android.provider.Settings.System.TIME_12_24, "24")
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-you-full") { tab(you); youReady(); twelve(); seen(thousands(312)); if (!land) seen("GB"); backdrop(mode == ThemeMode.DARK) }
            reach("$prefix-you-full", "GB")
            step("$prefix-you-end") { end() }
            scrollTop()
            step("$prefix-39-profile") { tap(r(app.nimbeat.R.string.change)); seen(sheet); compose.mainClock.advanceTimeBy(400) }
            step("$prefix-profile-snack") {
                compose.onNode(hasText(essential) and androidx.compose.ui.test.isSelectable())
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                seen(essentialOn); gone(sheet); compose.mainClock.advanceTimeBy(300)
            }
            step("$prefix-39-profile-essential") {
                compose.mainClock.advanceTimeBy(5000); gone(essentialOn)
                tap(r(app.nimbeat.R.string.change)); seen(sheet); compose.mainClock.advanceTimeBy(400)
            }
            back()
            compose.runOnUiThread { ui.changeProfile(ListenerProfile.AUDIOPHILE) }
            if (!low) {
                step("$prefix-you-search") { searchFor("dsd"); seen(r(app.nimbeat.R.string.results).uppercase()) }
                step("$prefix-you-search-none") { searchFor("qwzx"); seen(r(app.nimbeat.R.string.no_results).uppercase()) }
                searchFor("")
                step("$prefix-you-downloaded") {
                    tap(r(app.nimbeat.R.string.you_downloaded)); seen(r(app.nimbeat.R.string.lib_albums))
                    waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.lib_filters_on))).fetchSemanticsNodes().isNotEmpty() }
                    // Los álbumes descargados y sus portadas, no el esqueleto.
                    seen("Clics Modernos"); waitArt(seeded.covers.getValue("clics"), 300); waitArt(seeded.covers.getValue("ram"), 300)
                }
                back()
            }
            db { dao.deletePlaysBefore(old + 1000) }
            step("$prefix-history") {
                tap(history); seen(r(app.nimbeat.R.string.history_today).uppercase()); seen("FLAC 24/96"); seen("21:31")
                waitArt(seeded.covers.getValue("animal"), 300); waitArt(seeded.covers.getValue("kob"), 300)
                waitArt(seeded.covers.getValue("bocanada"), 300)
            }
            step("$prefix-history-end") { end(); seen("Instant Crush"); waitArt(seeded.covers.getValue("ram"), 300) }
            // Un historial largo: más de cien, con la que ya no está, un título largo y la hora de 12.
            android.provider.Settings.System.putString(resolver, android.provider.Settings.System.TIME_12_24, "12")
            db {
                fun play(id: String, i: Int, at: Long) = dao.insertPlay(app.nimbeat.library.db.PlayEntity(
                    sourceId = dao.instancesOf(seeded.tracks.getValue(id)[i]).first().sourceId, location = dao.instancesOf(seeded.tracks.getValue(id)[i]).first().location, playedAt = at))
                val day = 24L * 3600 * 1000
                play("train", 0, now)
                dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = seeded.sources.getValue("nas"), location = "ya-no-existe", playedAt = now - 1000))
                repeat(230) { play(listOf("artaud", "amor", "clics")[it % 3], it % 5, now - 8 * day - it * 3L * day) }
            }
            step("$prefix-history-long") { scrollTop(); seen("alternate take 8"); if (!land) seen(r(app.nimbeat.R.string.history_missing)) }
            reach("$prefix-history-long", r(app.nimbeat.R.string.history_missing))
            if (!low) {
                step("$prefix-history-earlier") { scrollTo(r(app.nimbeat.R.string.history_earlier).uppercase()); waitArt(seeded.covers.getValue("artaud"), 300) }
                // 100 filas, la cabecera, los cuatro grupos, el botón y el pie; las 242, sin el botón.
                fun bottom(index: Int) = waitFor { idleMain(); runCatching { compose.onNode(verticalList).performScrollToIndex(index) }.isSuccess }
                step("$prefix-history-more") { bottom(106); seen(r(app.nimbeat.R.string.history_more)); seen(r(app.nimbeat.R.string.history_footer)) }
                step("$prefix-history-all") {
                    tap(r(app.nimbeat.R.string.history_more)); bottom(206)
                    tap(r(app.nimbeat.R.string.history_more)); bottom(247)
                    seen(r(app.nimbeat.R.string.history_footer)); gone(r(app.nimbeat.R.string.history_more))
                }
                step("$prefix-history-off") { scrollTop(); compose.runOnUiThread { library.setKeepHistory(false) }; seen(r(app.nimbeat.R.string.history_turn_on)) }
                tap(r(app.nimbeat.R.string.history_turn_on))
                step("$prefix-history-empty") { db { dao.clearPlays() }; seen(r(app.nimbeat.R.string.history_empty)) }
            }
            back()
            // Una fuente sin conexión (como en el prototipo, You no avisa) y otra que pide volver a iniciar sesión.
            step("$prefix-you-error") {
                scrollTop()
                db {
                    dao.updateSource(dao.source(seeded.sources.getValue("nas"))!!.copy(lastError = "Can't reach nas.local."))
                    dao.updateSource(dao.source(seeded.sources.getValue("dropbox"))!!.copy(lastError = app.nimbeat.library.dropbox.DropboxSource.RECONNECT))
                }
                seen(r(app.nimbeat.R.string.reconnect))
            }
            // Cargando: la base no responde mientras sus hilos están ocupados.
            val free = java.util.concurrent.CountDownLatch(1)
            step("$prefix-you-loading") {
                tab(r(app.nimbeat.R.string.tab_home))
                repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
                tab(you)
                waitFor { compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.loading))).fetchSemanticsNodes().isNotEmpty() }
            }
            free.countDown()
            seen(r(app.nimbeat.R.string.reconnect))
            step("$prefix-you-empty") {
                db { runBlocking { dao.sourceRows().first() }.forEach { dao.deleteSource(it.id) }; dao.deleteOrphanTracks(); dao.deleteOrphanAlbums() }
                seen(r(app.nimbeat.R.string.you_none_connected)); seen(thousands(0))
            }
        } finally {
            android.provider.Settings.System.putString(resolver, android.provider.Settings.System.TIME_12_24, null)
            ui.changeProfile(ListenerProfile.AUDIOPHILE); ui.selectLibrary(0); ui.changeThemeMode(ThemeMode.SYSTEM)
        }
    }

    /**
     * Las ocho páginas de Ajustes (paso 8), sus hojas y sus estados: cada interruptor encendido y apagado, filas que no
     * están en este teléfono, con y sin DAC, equipos de la red, descargas y caché, confirmaciones y los dos perfiles.
     * Con [low], solo lo que cambia en una pantalla baja o ancha.
     */
    private fun captureSettings(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val cache = compose.activity.cacheDir
        val dark = mode == ThemeMode.DARK
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        /** Un estado que en el teléfono viene de la red o de una descarga: se escribe en su flujo. */
        fun <T> push(owner: Any, field: String, value: T) {
            @Suppress("UNCHECKED_CAST")
            (owner.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(owner) as kotlinx.coroutines.flow.MutableStateFlow<T>).value = value
        }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply {
            finishSetup(); changeThemeMode(mode); selectLibrary(0); changeProfile(ListenerProfile.AUDIOPHILE); changeOpenLastLibrary(true)
        }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        val dac = "usb:fidelity:q11"
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        player.changeReplayGain(Player.RgMode.OFF, preventClip = true, untaggedDb = -6.0)
        val eqOff = app.nimbeat.player.Eq.Settings(preset = hdPreset(), base = hdPreset().name)
        player.updateDsp(eqOff)
        val stream = File(cache, "stream").apply { deleteRecursively(); mkdirs() }
        fun fillCache() { java.io.RandomAccessFile(File(stream, "a.flac"), "rw").use { it.setLength(1_503_238_553) } }
        fillCache()
        library.streamCacheLimitMb = 2048
        fun download() {
            val file = File(cache, "settings-download.flac").apply { writeBytes(ByteArray(1000)) }
            library.db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO offline (instanceId, path, rev, size, addedAt, quality, format, checkedAt) " +
                "SELECT id, '${file.path}', rev, 7300000, 0, 'max', '', 0 FROM instances WHERE id NOT IN (SELECT instanceId FROM offline) LIMIT 312")
        }
        db {
            download()
            val gone = seeded.sources.getValue("nas")
            repeat(1194) { dao.insertPlay(app.nimbeat.library.db.PlayEntity(sourceId = gone, location = "set:$it", playedAt = System.currentTimeMillis() - 20L * 24 * 3600 * 1000 - it * 1000L)) }
        }
        runBlocking { library.lyrics.saveOwn(lyricsRequestOf(player, album[1]), fixtureLyrics()) }
        val tidalOff = library.tidal.state.value
        push(library.tidal, "_state", tidalOff.copy(connected = true))
        // Encendida sin empezar a buscar: aquí no hay internet.
        push(library, "_artistWeb", true)
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
        val sheetTag = hasAnyAncestor(hasTestTag("sheet"))
        fun sheetGone() = waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isEmpty() }
        /** Baja hasta [text]. En una pantalla baja, a tramos cortos: el arrastre de [scrollTo] empezaría sobre el mini. */
        fun reach(text: String) {
            val height = compose.activity.window.decorView.height
            val target = hasText(text) and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
            if (low) repeat(12) {
                val at = compose.onAllNodes(target)
                val seen = at.fetchSemanticsNodes().indices.any { at[it].isDisplayed() && at[it].fetchSemanticsNode().boundsInRoot.bottom < height * 0.6f }
                if (seen) return
                drag(height * 0.25f)
            }
            if (compose.onAllNodes(target).fetchSemanticsNodes().isEmpty()) scrollTo(text)
        }
        /** Abre la hoja de la fila [row]. */
        fun sheet(row: Int) { val t = r(row); reach(t); tap(t); waitFor { idleMain(); compose.onAllNodes(sheetTag).fetchSemanticsNodes().isNotEmpty() }; settle() }
        fun inSheet(text: String) {
            val m = hasText(text, substring = true) and hasClickAction() and sheetTag
            waitFor { idleMain(); compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(m)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
        }
        fun close() { back(); sheetGone(); settle() }
        fun end() { repeat(5) { drag(compose.activity.window.decorView.height * 0.4f) }; settle() }
        val you = r(app.nimbeat.R.string.tab_you)
        fun page(title: Int) {
            tab(you); scrollTop(); reach(r(title))
            // «Library» también es una pestaña del menú: se toca la fila.
            val row = hasText(r(title)) and hasClickAction() and !hasAnyAncestor(hasTestTag("menu"))
            compose.onAllNodes(row)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.waitForIdle()
            seen(r(app.nimbeat.R.string.settings_breadcrumb)); settle()
        }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(you); backdrop(dark)

            // ---- Playback
            step("$prefix-13-set-playback") { page(app.nimbeat.R.string.playback_title); seen(r(app.nimbeat.R.string.pb_copy)) }
            step("$prefix-set-playback-end") { end() }
            step("$prefix-set-rg") { sheet(app.nimbeat.R.string.replaygain) }
            close()
            if (!low) {
                step("$prefix-set-gapless") { scrollTop(); sheet(app.nimbeat.R.string.pb_gapless) }; close()
                step("$prefix-set-copy") { sheet(app.nimbeat.R.string.pb_copy) }; close()
                step("$prefix-set-untagged") { sheet(app.nimbeat.R.string.pb_rg_untagged) }; close()
                step("$prefix-set-other") { sheet(app.nimbeat.R.string.pb_other_apps) }; close()
                step("$prefix-set-long") { sheet(app.nimbeat.R.string.pb_long_pause) }; close()
                step("$prefix-set-info") { tapDesc(r(app.nimbeat.R.string.settings_about_x, r(app.nimbeat.R.string.pb_rg_avoid_clip))); settle() }; close()
                step("$prefix-set-playback-changed") {
                    compose.runOnUiThread {
                        library.preferQuality = false
                        player.changeReplayGain(Player.RgMode.AUTO, untaggedDb = -9.0); player.changePauseOnOtherApp(false)
                        player.changeResumeAfterInterruption(false); player.changePauseOnDisconnect(false); player.setLongPause(0)
                    }
                    page(app.nimbeat.R.string.playback_title); seen("−9 dB")
                }
                compose.runOnUiThread {
                    library.preferQuality = true
                    player.changeReplayGain(Player.RgMode.OFF, untaggedDb = -6.0); player.changePauseOnOtherApp(true)
                    player.changeResumeAfterInterruption(true); player.changePauseOnDisconnect(true); player.setLongPause(5)
                }
            }

            // ---- Sound & outputs
            step("$prefix-14-set-sound") { page(app.nimbeat.R.string.group_sound_outputs); seen("Living room"); seen("WH-1000XM5") }
            if (!low) {
                compose.runOnUiThread { player.toggleKind("bt") }
                step("$prefix-set-sound-folded") { settle(); assertEquals(0, compose.onAllNodesWithText("WH-1000XM5").fetchSemanticsNodes().size) }
                compose.runOnUiThread { player.toggleKind("bt") }
            }
            step("$prefix-set-sound-end") { end() }
            step("$prefix-set-outputs-list") { sheet(app.nimbeat.R.string.out_each) }
            step("$prefix-set-output-remote") { inSheet("Living room") }
            close()
            if (!low) {
                fun option(name: String) { sheet(app.nimbeat.R.string.out_each); inSheet(name) }
                step("$prefix-set-output-dac") { option("FiiO Q11") }
                step("$prefix-set-output-rename") { tapDesc(r(app.nimbeat.R.string.rename)); settle() }
                fieldWithKeyboard("$prefix-set-output-rename-kb"); close()
                step("$prefix-set-output-speaker") { option("Phone speaker") }; close()
                // Sin DAC, y con otro conocido y desconectado; un Bluetooth con su códec; buscando en la red.
                val key = "bt:00:11:22:33:44:55"
                fun m(vararg hz: Int) = hz.fold(0) { a, h -> a or app.nimbeat.player.BtCodecs.rateMask(h) }
                val codecs = app.nimbeat.player.BtCodecs.Companion
                val ldac = app.nimbeat.player.BtCodecs.Config(codecs.LDAC, m(44_100, 48_000, 88_200, 96_000), 0x1 or 0x2 or 0x4, 0x2, 0)
                val aac = app.nimbeat.player.BtCodecs.Config(codecs.AAC, m(44_100, 48_000), 0x1, 0x2, 0)
                val sbc = app.nimbeat.player.BtCodecs.Config(codecs.SBC, m(44_100, 48_000), 0x1, 0x3, 0)
                player.bt.testStatus = { app.nimbeat.player.BtCodecs.Status(app.nimbeat.player.BtCodecs.Config(codecs.LDAC, m(96_000), 0x2, 0x2, 1003L),
                    listOf(sbc, aac, ldac), listOf(sbc, aac, ldac)) }
                fun knownKa5() = compose.runOnUiThread {
                    player.localOutputs.removeAll { it.key == dac || it.key.startsWith("usb:") || it.kind == Player.LocalKind.BLUETOOTH }
                    player.localOutputs.add(0, Player.LocalOutput("usb:fidelity:ka5", Player.LocalKind.USB, "FiiO KA5", -1, false))
                    player.localOutputs.add(Player.LocalOutput(key, Player.LocalKind.BLUETOOTH, "Sony WH-1000XM4", 7, true))
                    if (player.localOutputs.none { it.key == Player.SPEAKER }) player.localOutputs.add(Player.LocalOutput(Player.SPEAKER, Player.LocalKind.SPEAKER, "Phone speaker", 0, true))
                    player.showOutputForTest(key, Player.VolumeControl.ANDROID, Player.Output.SHARED, label = "Sony WH-1000XM4")
                    player.showBusyForTest(false)
                    player.remotes.showSearchForTest(true)
                    player.updateDsp(eqOff.copy(eqOn = true, crossfeed = 2, balance = -0.2))
                }
                knownKa5()
                step("$prefix-set-sound-bt") { page(app.nimbeat.R.string.group_sound_outputs); seen("Sony WH-1000XM4"); seen("LDAC") }
                step("$prefix-set-sound-bt-end") { end() }
                step("$prefix-set-codec") { sheet(app.nimbeat.R.string.out_bt_codec); inSheet(app.nimbeat.player.BtProfile.Mode.FIXED.label); seen("990") }; close()
                waitFor { idleMain(); player.btSaid[key].let { it != null && it != r(app.nimbeat.R.string.bt_applying) } }   // terminó de aplicarse
                knownKa5()   // cambiar el códec vuelve a mirar las salidas del teléfono, que aquí no tiene ninguna
                step("$prefix-set-output-stored") { option("FiiO KA5") }; close()
                // Suena en un equipo de la red, y mientras se conecta.
                val living = player.remotes.devices.first { it.id == "fixture:living" }
                compose.runOnUiThread { player.remotes.showSearchForTest(false, null); player.showOutputForTest(key, Player.VolumeControl.REMOTE, remote = living, label = "Living room") }
                step("$prefix-set-sound-remote") { page(app.nimbeat.R.string.group_sound_outputs); seen("Living room") }
                step("$prefix-set-output-remote-live") { option("Living room") }; close()
                compose.runOnUiThread { player.showOutputForTest(key, Player.VolumeControl.ANDROID, remote = null, connectingTo = living, label = "Sony WH-1000XM4") }
                step("$prefix-set-sound-connecting") { scrollTop(); compose.mainClock.advanceTimeBy(300) }
                // LG con Quad DAC y audífonos con cable; sin equipos en la red.
                compose.runOnUiThread {
                    player.quadDacPhone = true
                    player.localOutputs.removeAll { it.key == key }
                    player.localOutputs.add(Player.LocalOutput(Player.WIRED, Player.LocalKind.WIRED, r(app.nimbeat.R.string.kind_wired), 9, true))
                    player.remotes.devices.clear()
                    player.showOutputForTest(Player.WIRED, Player.VolumeControl.ANDROID, connectingTo = null, label = "Wired headphones")
                }
                step("$prefix-set-sound-wired") { scrollTop(); seen(r(app.nimbeat.R.string.out_none_found)) }
                step("$prefix-set-quad") { option(r(app.nimbeat.R.string.kind_wired)); inSheet(r(app.nimbeat.R.string.quad_title)) }; close()
                compose.runOnUiThread {
                    player.quadDacPhone = false
                    player.localOutputs.removeAll { it.kind == Player.LocalKind.WIRED || it.kind == Player.LocalKind.USB }
                    player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
                    seedOutputs(player); player.updateDsp(eqOff)
                }
            }

            // ---- Library
            step("$prefix-15-set-library") { page(app.nimbeat.R.string.library_title); seen(thousands(1204)); seen(r(app.nimbeat.R.string.lib_mqa_left, 1247)) }
            step("$prefix-set-library-end") { end() }
            step("$prefix-set-history-clear") { sheet(app.nimbeat.R.string.lib_history_clear) }; close()
            if (!low) {
                step("$prefix-set-artists") { scrollTop(); sheet(app.nimbeat.R.string.lib_artists_from) }; close()
                step("$prefix-set-open") { sheet(app.nimbeat.R.string.lib_on_open) }; close()
                step("$prefix-set-dup") { sheet(app.nimbeat.R.string.lib_duplicates) }; close()
                step("$prefix-set-photo") { sheet(app.nimbeat.R.string.lib_artist_image) }; close()
                step("$prefix-set-fanart") { sheet(app.nimbeat.R.string.lib_fanart_key) }
                fieldWithKeyboard("$prefix-set-fanart-kb"); close()
                push(library, "_artistImages", app.nimbeat.library.Library.ArtistImageState(done = 512, total = 512, found = 298, skipped = 14))
                step("$prefix-set-images") { sheet(app.nimbeat.R.string.lib_images_again) }; close()
                push(library, "_artistImages", app.nimbeat.library.Library.ArtistImageState(running = true, done = 120, total = 512, found = 61))
                push(library, "_regrouping", true)
                step("$prefix-set-library-busy") { scrollTop(); seen(r(app.nimbeat.R.string.lib_regrouping)); seen("120") }
                push(library, "_regrouping", false)
                push(library, "_artistImages", app.nimbeat.library.Library.ArtistImageState())
                push(library, "_artistWeb", false)
                compose.runOnUiThread { library.setKeepHistory(false); ui.changeArtistsPerTrack(true); ui.changeOpenLastLibrary(false) }
                step("$prefix-set-library-off") { scrollTop(); seen(r(app.nimbeat.R.string.lib_fanart_off)) }
                push(library, "_artistWeb", true)
                compose.runOnUiThread { library.setKeepHistory(true); ui.changeArtistsPerTrack(false); ui.changeOpenLastLibrary(true) }
            }

            // ---- Storage
            step("$prefix-16-set-storage") { page(app.nimbeat.R.string.storage_title); seen("312"); seen("GB"); seen(app.nimbeat.library.DownloadQuality.MAX.uiLabel) }
            step("$prefix-set-cache") { sheet(app.nimbeat.R.string.storage_cache) }; close()
            if (!low) {
                step("$prefix-set-cache-clear") { sheet(app.nimbeat.R.string.storage_clear_cache) }
                step("$prefix-set-cache-empty") { inSheet(r(app.nimbeat.R.string.storage_clear_cache)); seen(r(app.nimbeat.R.string.storage_cache_empty)); seen(r(app.nimbeat.R.string.storage_cleared)); settle() }
                step("$prefix-set-quality") { compose.mainClock.advanceTimeBy(5000); sheet(app.nimbeat.R.string.storage_quality) }
                inSheet(app.nimbeat.library.DownloadQuality.LOW.uiLabel); sheetGone()
                push(library.downloads, "_state", app.nimbeat.library.DownloadState(queued = 12, done = 3, failed = 2, current = "(En) el séptimo día", lastError = "Timeout"))
                step("$prefix-set-downloads") { compose.mainClock.advanceTimeBy(5000); scrollTo(r(app.nimbeat.R.string.storage_downloads)); seen(r(app.nimbeat.R.string.storage_failed_n, 2)) }
                step("$prefix-set-downloads-sheet") { sheet(app.nimbeat.R.string.storage_downloads) }
                step("$prefix-set-convert") { inSheet(r(app.nimbeat.R.string.storage_convert_to, app.nimbeat.library.DownloadQuality.LOW.uiLabel)) }; close()
                push(library.downloads, "_state", app.nimbeat.library.DownloadState())
                db { library.db.openHelper.writableDatabase.execSQL("DELETE FROM offline"); library.db.invalidationTracker.refreshVersionsAsync() }
                step("$prefix-set-downloads-none") { page(app.nimbeat.R.string.storage_title); seen(r(app.nimbeat.R.string.storage_no_downloads)) }
                db { download(); library.db.invalidationTracker.refreshVersionsAsync() }
                fillCache()
                library.downloadQuality = app.nimbeat.library.DownloadQuality.MAX
            }

            // ---- Lyrics
            step("$prefix-17-set-lyrics") { page(app.nimbeat.R.string.panel_lyrics); seen(r(app.nimbeat.R.string.ly_saved_counts, "0", "1").substringAfter("· ")) }
            if (!low) {
                step("$prefix-set-lsize") { sheet(app.nimbeat.R.string.ly_text_size) }; close()
                step("$prefix-set-saved") { sheet(app.nimbeat.R.string.ly_saved) }; close()
                step("$prefix-set-sync") { sheet(app.nimbeat.R.string.ly_how_sync) }; close()
                push(library.tidal, "_state", tidalOff)
                library.lyrics.online = false; library.lyrics.large = true
                step("$prefix-set-lyrics-off") { page(app.nimbeat.R.string.panel_lyrics); seen(r(app.nimbeat.R.string.ly_tidal_off)); seen(r(app.nimbeat.R.string.ly_saved_counts, "0", "1").substringAfter("· ")) }
                library.lyrics.online = true; library.lyrics.large = false
            }

            // ---- Appearance & language
            step("$prefix-18-set-appearance") { page(app.nimbeat.R.string.group_appearance_language); seen(r(app.nimbeat.R.string.idle_color_on)) }
            step("$prefix-set-appearance-end") { end() }
            if (!low) {
                step("$prefix-set-language") { sheet(app.nimbeat.R.string.language_title) }; close()
                compose.runOnUiThread { ui.changeCoverColor(false); ui.setPalette(Palettes.all[2]) }
                step("$prefix-set-appearance-off") { scrollTop(); seen(r(app.nimbeat.R.string.idle_color_off)); tint(red = false) }
                compose.runOnUiThread { ui.changeCoverColor(true); ui.setPalette(Palettes.all[0]) }
            }

            // ---- Advanced
            step("$prefix-19-set-advanced") { page(app.nimbeat.R.string.advanced); seen(r(app.nimbeat.R.string.engine_resample)); tint(red = true) }
            if (!low) {
                step("$prefix-set-resample") { sheet(app.nimbeat.R.string.engine_resample) }; close()
                step("$prefix-set-dsdpcm") { sheet(app.nimbeat.R.string.engine_dsd_pcm) }; close()
                step("$prefix-set-clock") {
                    val report = org.json.JSONObject().put("clocks", org.json.JSONArray(listOf(3, 9).map { org.json.JSONObject().put("type", "fuente").put("id", it) }))
                    compose.runOnUiThread {
                        Player::class.java.getDeclaredMethod("setUsbReport", org.json.JSONObject::class.java).apply { isAccessible = true }.invoke(player, report)
                    }
                    sheet(app.nimbeat.R.string.out_clock)
                }; close()
                player.quadDacPhone = true
                step("$prefix-set-advanced-clock") { page(app.nimbeat.R.string.advanced); seen(r(app.nimbeat.R.string.quad_on)) }
                step("$prefix-set-diagnostics") {
                    tap(r(app.nimbeat.R.string.diagnostics)); seen(r(app.nimbeat.R.string.diag_report)); settle()
                }
                step("$prefix-set-report") { sheet(app.nimbeat.R.string.diag_report) }; close()
                player.quadDacPhone = false
            }
            step("$prefix-set-essential") {
                compose.runOnUiThread { ui.changeProfile(ListenerProfile.ESSENTIAL) }
                tab(you); scrollTop(); seen(r(app.nimbeat.R.string.profile_essential_hint)); seen("312"); if (!land) seen("GB"); end()
            }
            reach("$prefix-set-essential", "GB")
            step("$prefix-set-advanced-folded") { page(app.nimbeat.R.string.advanced); seen(r(app.nimbeat.R.string.adv_folded)) }
            step("$prefix-set-advanced-unfolded") { tap(r(app.nimbeat.R.string.adv_folded)); seen(r(app.nimbeat.R.string.engine_resample)); settle() }
            compose.runOnUiThread { ui.changeProfile(ListenerProfile.AUDIOPHILE) }

            // ---- About
            step("$prefix-set-permissions") { page(app.nimbeat.R.string.perm_title); seen(r(app.nimbeat.R.string.perm_choose)) }
            step("$prefix-20-set-about") { page(app.nimbeat.R.string.about_title); seen(r(app.nimbeat.R.string.about_licenses)) }
            if (!low) {
                step("$prefix-set-version") { sheet(app.nimbeat.R.string.about_version) }; close()
                step("$prefix-set-licenses") { tap(r(app.nimbeat.R.string.about_licenses)); seen("FFmpeg"); settle() }
                step("$prefix-set-license") { tap("FFmpeg 8.0.4"); settle() }; close()
            }
        } finally {
            stream.deleteRecursively()
            ui.changeProfile(ListenerProfile.AUDIOPHILE); ui.changeThemeMode(ThemeMode.SYSTEM)
            player.cancelBackgroundWorkForTest()
        }
    }

    /** Library con la revisión de MQA (en las demás capturas no hay, porque la app de prueba no es NimbeatApp). */
    private fun captureMqa(prefix: String, mode: ThemeMode) {
        val library = FidelityFixture.seed(compose.activity).library
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode) }
        val scan = app.nimbeat.MqaScan(compose.activity, library, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Job()))
        try {
            show { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(Nb.bg)) { LibrarySettingsPage(library, ui, {}, {}, scan) } }
            step("$prefix-set-mqa") {
                waitFor { idleMain(); compose.onAllNodesWithText(compose.activity.getString(app.nimbeat.R.string.lib_mqa_loading)).fetchSemanticsNodes().isEmpty() }
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * Paso 9: el ecualizador (`V.eq`) y la página del DAC (`V.dac`) en sus estados y con sus hojas. Con [low], solo lo que
     * cambia en una pantalla baja o ancha.
     */
    private fun captureEqDac(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dark = mode == ThemeMode.DARK
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0); changeProfile(ListenerProfile.AUDIOPHILE) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        val dac = "usb:fidelity:q11"
        fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
        fun on(block: () -> Unit) { compose.runOnUiThread(block); compose.waitForIdle() }
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
        val sheetTag = hasAnyAncestor(hasTestTag("sheet"))
        fun close() { back(); waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isEmpty() }; settle() }
        fun press(text: String, among: SemanticsMatcher) {
            val m = hasText(text) and hasClickAction() and among
            waitFor { idleMain(); compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(m)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
        }
        fun inSheet(text: String) = press(text, sheetTag)
        val inPage = !hasAnyAncestor(hasTestTag("menu")) and !sheetTag
        /** Llega a la fila [text]. En una pantalla baja, a tramos cortos desde arriba: el arrastre de [scrollTo] empezaría sobre el mini. */
        fun reach(text: String) {
            if (!low) return scrollTo(text)
            val height = compose.activity.window.decorView.height
            val target = hasText(text) and hasClickAction() and inPage
            fun at() = compose.onAllNodes(target).let { all ->
                all.fetchSemanticsNodes().indices.any { all[it].isDisplayed() && all[it].fetchSemanticsNode().boundsInRoot.bottom < height * (if (prefix.startsWith("tablet")) .97f else .75f) }
            }
            scrollTop()
            waitFor { idleMain(); if (!at()) drag(height * .25f); at() }
        }
        /** Abre la hoja de la fila [text]. */
        fun sheet(text: String) {
            reach(text); press(text, inPage)
            waitFor { idleMain(); compose.onAllNodes(sheetTag).fetchSemanticsNodes().isNotEmpty() }; settle()
        }
        fun end() { repeat(5) { drag(compose.activity.window.decorView.height * 0.4f) }; settle() }
        /** El final del ecualizador: arrastrar desde la curva movería una banda, así que se llega por su última fila. */
        fun eqEnd() { reach(r(app.nimbeat.R.string.how_it_works)); drag(compose.activity.window.decorView.height * 0.3f); settle() }
        /** Toca la curva en la fracción [x] de su ancho, a la altura de 0 dB. */
        fun touchCurve(x: Float) {
            val curve = hasContentDescription(r(app.nimbeat.R.string.eq_curve_x, "").trim().trimEnd(','), substring = true)
            waitFor { idleMain(); compose.onAllNodes(curve).fetchSemanticsNodes().size == 1 }
            compose.onNode(curve)
                .performTouchInput { click(androidx.compose.ui.geometry.Offset(width * x, height * .44f)) }
            settle()
        }
        fun open(title: String) {
            tab(r(app.nimbeat.R.string.tab_you)); scrollTop()
            reach(r(app.nimbeat.R.string.group_sound_outputs)); press(r(app.nimbeat.R.string.group_sound_outputs), inPage)
            reach(title); press(title, inPage)
            waitFor { idleMain(); compose.onAllNodesWithText(r(app.nimbeat.R.string.settings_breadcrumb)).fetchSemanticsNodes().isEmpty() }
            settle()
        }
        fun playing(path: Player.Path = playingPath()) = on { player.showPlayingForTest(album, 1, 161.01, playingSource(), path, "FiiO Q11"); seedOutputs(player) }
        // La curva del prototipo, con sus mismas ganancias.
        val gains = listOf(3.2, 2.1, 0.0, -1.4, -0.8, 0.0, 1.6, 3.4, -2.1, 1.2)
        val hd = Eq.Preset("HD 650 (AutoEQ)", Eq.Kind.G10, Eq.graphic(Eq.Kind.G10, gains), source = "AutoEQ · oratory1990")
        val late = Eq.Preset(if (prefix.startsWith("es")) "Mi noche" else "My late night", Eq.Kind.G10, Eq.graphic(Eq.Kind.G10, List(10) { if (it < 3) 2.5 else 0.0 }))
        val long = Eq.Preset("Beyerdynamic DT 1990 Pro balanced pads", Eq.Kind.PARAMETRIC, listOf(
            Eq.Band(Eq.Type.LOW_SHELF, 105.0, 5.5, .7), Eq.Band(Eq.Type.PEAK, 210.0, -2.4, .9), Eq.Band(Eq.Type.PEAK, 1450.0, 1.8, 1.6),
            Eq.Band(Eq.Type.PEAK, 5600.0, -4.3, 3.2), Eq.Band(Eq.Type.HIGH_SHELF, 9000.0, -3.1, .7)), source = "ParametricEQ · DT 1990 Pro.txt")
        val eqOn = Eq.Settings(eqOn = true, preset = hd, base = hd.name)
        val eqTitle = r(app.nimbeat.R.string.equalizer)
        val dacTitle = r(app.nimbeat.R.string.out_x_settings, "FiiO Q11")
        try {
            playing()
            on { player.addPreset(hd); player.updateDsp(eqOn.copy(eqOn = false)) }
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(r(app.nimbeat.R.string.tab_you)); backdrop(dark)

            // ---- El ecualizador
            step("$prefix-22-eq") { open(eqTitle); seen(if (low) r(app.nimbeat.R.string.eq_drag_hint) else r(app.nimbeat.R.string.eq_off_intact)) }
            playing(processedPath()); on { player.updateDsp(eqOn) }
            step("$prefix-eq-on") { scrollTop(); seen(if (low) r(app.nimbeat.R.string.eq_drag_hint) else "oratory1990"); settle() }
            step("$prefix-eq-end") { eqEnd() }
            step("$prefix-eq-band") { scrollTop(); touchCurve(if (low && prefix.startsWith("tablet")) .5f else .66f); seen(r(app.nimbeat.R.string.eq_gain)) }
            step("$prefix-eq-preamp") { sheet(r(app.nimbeat.R.string.eq_preamp)) }; close()
            if (!low) {
                val flat = r(app.nimbeat.R.string.eqp_flat)
                step("$prefix-eq-flat") { scrollTop(); press(flat, inPage); seen(r(app.nimbeat.R.string.eq_flat_intact)) }
                step("$prefix-eq-modified") {
                    on { player.updateDsp(Eq.Settings(eqOn = true, preset = Eq.convert(Eq.BUILT_IN[1], Eq.Kind.G15), base = Eq.BUILT_IN[1].name)) }
                    scrollTop(); seen(r(app.nimbeat.R.string.eq_modified, Eq.label(Eq.BUILT_IN[1].name))); settle()
                }
                step("$prefix-eq-5") { press(r(app.nimbeat.R.string.eq_n_bands, 5), inPage); assertEquals(Eq.Kind.G5, player.dsp.preset.kind) }
                // Muchos preajustes, uno propio de nombre largo e importado, en paramétrico y saturando.
                on {
                    player.addPreset(late)
                    listOf("Sony WH-1000XM5", "Moondrop Aria", "Sennheiser HD 600").forEach { player.addPreset(hd.copy(name = it)) }
                    player.addPreset(long)
                    Player::class.java.getDeclaredMethod("setClips", Long::class.java).apply { isAccessible = true }.invoke(player, 128L)
                }
                step("$prefix-eq-parametric") { scrollTop(); seen("DT 1990 Pro.txt"); seen("128"); settle() }
                step("$prefix-eq-parametric-band") { touchCurve(.30f); seen(r(app.nimbeat.R.string.eq_remove_band)) }
                step("$prefix-eq-parametric-band-end") { drag(compose.activity.window.decorView.height * 0.4f); settle() }
                on { Player::class.java.getDeclaredMethod("setClips", Long::class.java).apply { isAccessible = true }.invoke(player, 0L) }
                step("$prefix-eq-own") { scrollTo(r(app.nimbeat.R.string.eq_delete_x, long.name)); settle() }
                step("$prefix-eq-delete") { sheet(r(app.nimbeat.R.string.eq_delete_x, long.name)) }; close()
                step("$prefix-eq-save") { sheet(r(app.nimbeat.R.string.eq_save_preset)) }
                fieldWithKeyboard("$prefix-eq-save-kb"); close()
                step("$prefix-eq-output") { sheet(r(app.nimbeat.R.string.eq_per_output)) }; close()
                step("$prefix-eq-preamp-manual") { sheet(r(app.nimbeat.R.string.eq_preamp)); inSheet(r(app.nimbeat.R.string.eq_manual)); seen(r(app.nimbeat.R.string.eq_manual_x, "", "").substringBefore(":")) }; close()
                step("$prefix-eq-crossfeed") { sheet(r(app.nimbeat.R.string.crossfeed)) }
                inSheet(r(app.nimbeat.R.string.cf_soft)); settle(); assertEquals(1, player.dsp.crossfeed)
                on { player.updateDsp(player.dsp.copy(balance = -0.2)) }
                step("$prefix-eq-balance") { sheet(r(app.nimbeat.R.string.balance)) }; close()
                step("$prefix-eq-dsd") { sheet("DSD") }; close()
                step("$prefix-eq-how") { sheet(r(app.nimbeat.R.string.how_it_works)) }; close()
                scrollTop(); press(r(app.nimbeat.R.string.eq_n_bands, 10), inPage)   // suelta la banda elegida
                step("$prefix-eq-off-crossfeed") { on { player.updateDsp(player.dsp.copy(eqOn = false)) }; scrollTop(); seen(r(app.nimbeat.R.string.eq_off_processed)) }
                // DSD nativo: no se aplica.
                playing(playingPath().stages.let { b -> Player.Path(Player.Level.PATH_BIT_PERFECT, null, b.take(3) + Player.Stage("Ecualizador", r(app.nimbeat.R.string.pl_eq_not_dsd)) + b.drop(3)) })
                on { player.updateDsp(eqOn.copy(dsdProcessed = false)) }
                step("$prefix-eq-dsd-native") { scrollTop(); seen(r(app.nimbeat.R.string.eq_not_applied)); settle() }
                // Otra salida: tiene el suyo, y sin DAC no hay DSD que elegir.
                playing(processedPath())
                on {
                    player.localOutputs.add(Player.LocalOutput("bt:00:11:22:33:44:55", Player.LocalKind.BLUETOOTH, "Sony WH-1000XM4", 7, true))
                    player.showOutputForTest("bt:00:11:22:33:44:55", Player.VolumeControl.ANDROID, Player.Output.SHARED, label = "Sony WH-1000XM4")
                    player.updateDsp(Eq.Settings(eqOn = true, preset = Eq.BUILT_IN[4], base = Eq.BUILT_IN[4].name))
                }
                step("$prefix-eq-bt") { eqEnd() }
                on { player.localOutputs.removeAll { it.kind == Player.LocalKind.BLUETOOTH } }
            }

            // ---- La página del DAC
            fun state(path: Player.Path = playingPath(), control: Player.VolumeControl = Player.VolumeControl.HARDWARE, output: Player.Output = Player.Output.EXCLUSIVE) {
                playing(path)
                on { player.updateDsp(eqOn.copy(eqOn = false)); player.showOutputForTest(dac, control, output, label = "FiiO Q11") }
            }
            state()
            step("$prefix-21-dac") { open(dacTitle); seen(r(app.nimbeat.R.string.dac_mode_exclusive)) }
            step("$prefix-dac-end") { end() }
            step("$prefix-dac-help") { sheet(r(app.nimbeat.R.string.what_does_it_mean)) }; close()
            if (!low) {
                step("$prefix-dac-forget") { sheet(r(app.nimbeat.R.string.out_forget_dac)) }; close()
                state(output = Player.Output.AUTO)
                step("$prefix-dac-auto") { scrollTop(); seen(r(app.nimbeat.R.string.dac_auto_note)); settle() }
                state(playingPath().copy(level = Player.Level.RESAMPLED, note = null), Player.VolumeControl.ANDROID, Player.Output.SHARED)
                step("$prefix-dac-shared") { scrollTop(); seen(r(app.nimbeat.R.string.dac_mode_shared)); settle() }
                state(playingPath().copy(level = Player.Level.MIXED, note = null), Player.VolumeControl.ANDROID, Player.Output.SYSTEM)
                step("$prefix-dac-system") { scrollTop(); seen(r(app.nimbeat.R.string.dac_mode_system)); settle() }
                state(playingPath().copy(level = Player.Level.DIGITAL_VOLUME, note = r(app.nimbeat.R.string.pl_at_100)), Player.VolumeControl.SOFTWARE)
                step("$prefix-dac-digital") { scrollTop(); seen(r(app.nimbeat.R.string.dac_volume_nimbeat)); settle() }
                state(control = Player.VolumeControl.FIXED)
                step("$prefix-dac-fixed") { scrollTop(); seen(r(app.nimbeat.R.string.dac_volume_fixed)); settle() }
                // Con advertencias del reproductor, su reloj con varias fuentes y ocupado.
                state(playingPath().copy(level = Player.Level.CLOCK_INVALID, note = r(app.nimbeat.R.string.pl_clock_bad)))
                on {
                    val report = org.json.JSONObject().put("clocks", org.json.JSONArray(listOf(3, 9).map { org.json.JSONObject().put("type", "fuente").put("id", it) }))
                    Player::class.java.getDeclaredMethod("setUsbReport", org.json.JSONObject::class.java).apply { isAccessible = true }.invoke(player, report)
                    Player::class.java.getDeclaredMethod("setWarning", String::class.java).apply { isAccessible = true }.invoke(player, r(app.nimbeat.R.string.pl_release_dac))
                    player.showBusyForTest(true)
                }
                step("$prefix-dac-warning") { scrollTop(); seen(r(app.nimbeat.R.string.pl_release_dac)); settle() }
                step("$prefix-dac-warning-end") { end() }
                on { Player::class.java.getDeclaredMethod("setWarning", String::class.java).apply { isAccessible = true }.invoke(player, null); player.showBusyForTest(false) }
                // Suena otra salida; desconectado; y sin ningún DAC, con la página ya abierta.
                on {
                    player.localOutputs.add(Player.LocalOutput(Player.SPEAKER, Player.LocalKind.SPEAKER, "Phone speaker", 0, true))
                    player.showOutputForTest(Player.SPEAKER, Player.VolumeControl.ANDROID, Player.Output.SYSTEM, label = "Phone speaker")
                }
                step("$prefix-dac-other") { scrollTop(); seen(r(app.nimbeat.R.string.out_not_in_use)); settle() }
                on { val i = player.localOutputs.indexOfFirst { it.key == dac }; player.localOutputs[i] = Player.LocalOutput(dac, Player.LocalKind.USB, "FiiO Q11", -1, false) }
                step("$prefix-dac-unplugged") { scrollTop(); seen(r(app.nimbeat.R.string.out_not_connected)); settle() }
                step("$prefix-dac-forget-ask") { sheet(r(app.nimbeat.R.string.out_forget_dac)) }; close()
                on { player.localOutputs.removeAll { it.key == dac } }
                step("$prefix-dac-none") { seen(r(app.nimbeat.R.string.clock_no_dac)); settle() }
            }
        } finally {
            ui.changeThemeMode(ThemeMode.SYSTEM)
            player.cancelBackgroundWorkForTest()
        }
    }

    /**
     * Playlists e importación (paso 11): la pestaña con cada estado de una importación, la página de una playlist (propia, de
     * Tidal, de un enlace, Me gusta), sus hojas y sus estados, agregar canciones a una y la hoja de importar. Con [low],
     * solo lo que cambia en una pantalla baja o ancha.
     */
    private fun capturePlaylists(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val sql = library.db.openHelper.writableDatabase
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        fun change(vararg q: String) = db { q.forEach(sql::execSQL); library.db.invalidationTracker.refreshVersionsAsync() }
        fun idOf(name: String): Long { var id = 0L; db { id = runBlocking { dao.playlists().first() }.first { it.name == name }.id }; return id }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        val import = flowOf<app.nimbeat.library.playlists.Playlists.ImportState>(library.playlists, "_state")
        fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        fun half(times: Int = 1) = repeat(times) { drag(compose.activity.window.decorView.height * 0.4f) }
        fun art(vararg ids: String, px: Int = 300) = ids.forEach { waitArt(seeded.covers.getValue(it), px) }
        fun sheetGone() = waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isEmpty() }
        fun close() { back(); sheetGone(); settle() }
        /** La barra de calidades ya se calculó: con ella llegan también las portadas y la calidad de cada fila. */
        fun mixed() = waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.pl_quality_x, "").trim(), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        val more = r(app.nimbeat.R.string.pl_more_options)
        fun songMore(title: String) = tapDesc(r(app.nimbeat.R.string.more_options_x, title))
        /** Abre una playlist y espera sus canciones con su calidad y sus portadas. */
        fun open(name: String, vararg covers: String) {
            scrollTo(name); tap(name); mixed()
            // La portada (300) y las filas a la vista (120; en Me gusta, 300), cada una con su tamaño.
            if (!land) covers.forEach { id -> waitFor { idleMain(); artCache.snapshot().keys.any { it.startsWith(seeded.covers.getValue(id) + "@") } } }
            if (name != r(app.nimbeat.R.string.liked)) covers.firstOrNull()?.let { waitArt(seeded.covers.getValue(it), 120) }
            repeat(3) { Thread.sleep(60); settle() }
        }
        /** Los avisos de abajo se van solos. */
        fun noSnack(text: String) = waitFor(20000) { idleMain(); compose.mainClock.advanceTimeBy(500); !has(text) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(r(app.nimbeat.R.string.tab_library)); seen(thousands(seeded.own)); backdrop(mode == ThemeMode.DARK)
            tap(r(app.nimbeat.R.string.lib_playlists)); seen("Rock nacional")
            val liked = r(app.nimbeat.R.string.liked)
            step("$prefix-pl-tab") { seen("Domingo"); art("animal", "clics", "artaud"); if (!low) art("rumours", "ram"); settle() }
            // La importación: leyendo, buscando, ya importada, con error y terminada (con y sin canciones que faltan).
            fun state(name: String, st: app.nimbeat.library.playlists.Playlists.ImportState, wait: String) = step("$prefix-$name") { import.value = st; seen(wait); settle() }
            val running = app.nimbeat.library.playlists.Playlists.ImportState(running = true, name = "Domingo", origin = app.nimbeat.library.db.PlaylistOrigin.SPOTIFY, done = 24, total = 40)
            state("pl-tab-importing", running, "60%")
            if (!low) {
                state("pl-tab-reading", running.copy(name = r(app.nimbeat.R.string.pl_importing), total = 0), "Spotify")
                state("pl-tab-existing", app.nimbeat.library.playlists.Playlists.ImportState(name = "Domingo", origin = app.nimbeat.library.db.PlaylistOrigin.SPOTIFY, existingId = 1), r(app.nimbeat.R.string.refresh))
                state("pl-tab-error", app.nimbeat.library.playlists.Playlists.ImportState(error = "Spotify answered 404: the playlist isn't public."), "404")
                state("pl-tab-done", app.nimbeat.library.playlists.Playlists.ImportState(name = "Rutas del sur", origin = app.nimbeat.library.db.PlaylistOrigin.APPLE, matched = 25, imported = 25, result = "x", playlistId = 1), "Rutas del sur")
            }
            state("pl-tab-missing", app.nimbeat.library.playlists.Playlists.ImportState(name = "Domingo", origin = app.nimbeat.library.db.PlaylistOrigin.SPOTIFY, matched = 92, imported = 100, remoteTotal = 240, result = "x", playlistId = 1), "240")
            import.value = app.nimbeat.library.playlists.Playlists.ImportState(); settle()

            // Las hojas de la pestaña: nueva e importar.
            step("$prefix-pl-new") { tap(r(app.nimbeat.R.string.new_playlist)); seen(r(app.nimbeat.R.string.create)); settle() }
            if (!low) step("$prefix-pl-new-name") { compose.onNode(hasSetTextAction()).performTextInput("Para el auto"); settle() }
            close()
            val importIt = r(app.nimbeat.R.string.pl_import)
            step("$prefix-pl-import") { tap(importIt); seen(r(app.nimbeat.R.string.pl_import_title)); seen("Dropbox"); settle() }
            fun link(text: String) { compose.onNode(hasSetTextAction()).performTextReplacement(text); compose.waitForIdle() }
            step("$prefix-pl-import-link") { link("https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U?si=x"); seen(r(app.nimbeat.R.string.pl_detected, "Spotify")); settle() }
            step("$prefix-pl-import-keyboard") { keyboard = (290 * compose.activity.resources.displayMetrics.density).toInt(); statusBar(); settle() }
            keyboard = 0; statusBar(); settle()
            if (!low) {
                step("$prefix-pl-import-tidal") { link("https://tidal.com/browse/playlist/36ea71a8-445e-41a4-82ab-6628c581535d"); seen(r(app.nimbeat.R.string.pl_detected, "Tidal")); settle() }
                step("$prefix-pl-import-bad") { link("https://example.com/lista"); seen(r(app.nimbeat.R.string.pl_not_a_link)); settle() }
                link("")
                step("$prefix-pl-import-file") { tap(r(app.nimbeat.R.string.pl_from_file)); seen(r(app.nimbeat.R.string.pl_in_dropbox)); settle() }
                step("$prefix-pl-import-dropbox") { tap(r(app.nimbeat.R.string.pl_in_dropbox)); seen(r(app.nimbeat.R.string.retry)); settle() }
            }
            close()

            // Me gusta y las tres playlists del prototipo.
            step("$prefix-pl-liked") { open(liked, "animal", "kob", "bocanada", "amor") }
            back()
            // Las de la cuenta de Tidal están en Streaming (D-349).
            scrollTop(); tap(sectionName(streaming = true))
            step("$prefix-pl-jazz") { open("Late night jazz", "kob", "train") }
            if (!low) {
                step("$prefix-pl-jazz-menu") { tapDesc(more); seen(r(app.nimbeat.R.string.pl_duplicate)); settle() }
                close()
            }
            back()
            scrollTop(); tap(sectionName(streaming = false))
            step("$prefix-pl-dom") { open("Domingo", "rumours", "ram", "amor", "bocanada") }
            step("$prefix-pl-dom-review") { tap(r(app.nimbeat.R.string.pl_review)); if (land) scrollTo("Missing song 1") else seen("Missing song 1"); settle() }
            if (!low) {
                step("$prefix-pl-missing-menu") { songMore("Missing song 1"); seen(r(app.nimbeat.R.string.pl_search_library_ellipsis)); settle() }
                close()
            }
            if (land) scrollTop()
            tap(r(app.nimbeat.R.string.pl_see_all))
            if (!low) step("$prefix-pl-dom-menu") { tapDesc(more); seen(r(app.nimbeat.R.string.pl_update_from_link)); settle() }
            if (!low) close()
            back()
            step("$prefix-pl-rock") { open("Rock nacional", "clics", "artaud", "animal", "amor") }
            step("$prefix-pl-rock-menu") { tapDesc(more); seen(r(app.nimbeat.R.string.pl_delete)); settle() }
            step("$prefix-pl-delete") { tap(r(app.nimbeat.R.string.pl_delete)); seen(r(app.nimbeat.R.string.pl_delete_x, "Rock nacional")); settle() }
            close()
            if (!low) {
                step("$prefix-pl-modes") {
                    compose.onAllNodes(hasText(r(app.nimbeat.R.string.play)) and hasClickAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
                    seen(r(app.nimbeat.R.string.cr_play_quality)); settle()
                }
                close()
                // Arrastrando la segunda hacia abajo: la tercera ya pasó arriba.
                val handle = compose.onNode(hasContentDescription(r(app.nimbeat.R.string.move_x, "No me dejan salir")))
                val row = 56 * compose.activity.resources.displayMetrics.density
                step("$prefix-pl-drag") {
                    handle.performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, row * .5f)); moveBy(androidx.compose.ui.geometry.Offset(0f, row * .35f)) }
                    settle()
                }
                handle.performTouchInput { up() }
                settle()
                step("$prefix-pl-song-menu") { songMore("Los dinosaurios"); seen(r(app.nimbeat.R.string.pl_remove_from)); art("clics", px = 200); settle() }
                step("$prefix-pl-removed") { tap(r(app.nimbeat.R.string.pl_remove_from)); sheetGone(); seen(r(app.nimbeat.R.string.undo)); settle() }
                noSnack(r(app.nimbeat.R.string.undo))
                step("$prefix-pl-rock-end") { half(6); settle() }
                scrollTop()
                step("$prefix-pl-edit") { tapDesc(more); tap(r(app.nimbeat.R.string.pl_edit)); seen(r(app.nimbeat.R.string.pl_edit_title)); seen("No me dejan salir"); settle() }
                step("$prefix-pl-add") { tap(r(app.nimbeat.R.string.pl_add_songs)); seen(r(app.nimbeat.R.string.pl_pick_songs)); seen("Bocanada"); settle() }
                back(); back()
            }
            // Agregar a una playlist, desde el ⋮ de la playlist.
            step("$prefix-pl-add-to") { scrollTop(); tapDesc(more); tap(r(app.nimbeat.R.string.pl_add_to_other)); seen("Domingo"); settle(); art("clics", px = 120); settle() }
            step("$prefix-pl-added") { compose.onAllNodes(hasText("Domingo") and hasAnyAncestor(hasTestTag("sheet")))[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                sheetGone(); seen(r(app.nimbeat.R.string.pl_added_to, "Domingo")); settle() }
            noSnack(r(app.nimbeat.R.string.pl_added_to, "Domingo"))
            back(); scrollTop()
            if (low) return

            // Una con todo lo que el prototipo no dibuja: imagen propia, nombre y descripción largos, regla, descargas, una
            // copia fijada, una encontrada por parecido y las que no pueden sonar sin conexión.
            val rock = idOf("Rock nacional")
            albumData(seeded)
            val own = File(compose.activity.filesDir, "own.png")
            db {
                val dropbox = seeded.sources.getValue("dropbox")
                File(seeded.covers.getValue("train")).copyTo(own, overwrite = true)
                sql.execSQL("UPDATE playlists SET name = 'Música para manejar de noche por la costanera, con la ventana abajo', description = 'Lo que suena en la ruta cuando ya no queda nadie más despierto y falta mucho para llegar.', imagePath = '${own.path}', copyRule = 'ORDER', copyOrder = '$dropbox' WHERE id = $rock")
                val animal = seeded.tracks.getValue("animal")
                val nas = dao.instancesOf(animal[1]).first { it.sourceId != dropbox }
                val key = dao.track(animal[1])!!.matchKey
                sql.execSQL("DELETE FROM playlist_items WHERE playlistId = $rock AND position < 14")
                sql.execSQL("UPDATE playlist_items SET pinInstance = ${nas.id} WHERE playlistId = $rock AND matchKey = '${key.replace("'", "''")}'")
                sql.execSQL("UPDATE playlist_items SET matchedBy = 'APROX' WHERE playlistId = $rock AND title = 'Cantata de puentes amarillos'")
                library.db.invalidationTracker.refreshVersionsAsync()
            }
            val night = "Música para manejar de noche por la costanera, con la ventana abajo"
            step("$prefix-pl-own") { open(night, "artaud"); waitFor { artCache.get(own.path + "@600") != null }; settle() }
            step("$prefix-pl-own-menu") { tapDesc(more); seen(r(app.nimbeat.R.string.pl_remove_downloads)); settle() }
            close()
            step("$prefix-pl-own-songs") { half(); art("animal", px = 120); settle() }
            step("$prefix-pl-pick-copy") { songMore("Un millón de años luz"); tap(r(app.nimbeat.R.string.pl_pick_copy)); seen(r(app.nimbeat.R.string.pl_back_to_rule)); settle() }
            close(); back()
            step("$prefix-pl-offline") {
                library.onlineCheck = { false }
                // Se abre donde había quedado, así que se vuelve arriba.
                scrollTo(night); tap(night); seen(r(app.nimbeat.R.string.lib_no_copy_plays)); scrollTop(); mixed(); settle()
            }
            step("$prefix-pl-offline-songs") { half(); art("animal", px = 120); settle() }
            back(); library.onlineCheck = { true }
            // Vacía, de una sola canción sin portada y la que se borra mientras se ve.
            runBlocking { library.playlists.create("Para el auto"); library.playlists.create("Una sola", seeded.tracks.getValue("train").take(1)) }
            step("$prefix-pl-empty") { scrollTo("Para el auto"); tap("Para el auto"); seen(r(app.nimbeat.R.string.pl_empty)); settle() }
            back()
            step("$prefix-pl-one") { open("Una sola") }
            step("$prefix-pl-gone") { change("DELETE FROM playlists WHERE name = 'Una sola'"); seen(r(app.nimbeat.R.string.pl_gone_title)); settle() }
            back()
            // Actualizar desde el enlace: si no se pudo leer, sin cambios y con cambios.
            val reader = object : app.nimbeat.library.playlists.LinkReader(okhttp3.OkHttpClient(), "test") {
                var page: app.nimbeat.library.playlists.PlaylistLinks.Page? = null
                override suspend fun read(link: app.nimbeat.library.playlists.PlaylistLinks.Link) = page ?: throw app.nimbeat.library.playlists.PlaylistLinks.LinkException("Spotify answered 404: the playlist isn't public.")
            }
            library.playlists.javaClass.getDeclaredField("reader").apply { isAccessible = true }.set(library.playlists, reader)
            val dom = idOf("Domingo")
            var songs = emptyList<Candidate>()
            change("UPDATE playlists SET originRef = 'https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U' WHERE id = $dom", "DELETE FROM playlist_items WHERE playlistId = $dom AND userAdded = 1")
            db { songs = dao.playlistItemEntities(dom).map { Candidate(it.title, it.artist, it.album) } }
            step("$prefix-pl-update-error") { open("Domingo", "rumours"); tapDesc(r(app.nimbeat.R.string.pl_update_from_link)); seen("404"); settle() }
            step("$prefix-pl-update-same") { reader.page = app.nimbeat.library.playlists.PlaylistLinks.Page("Domingo", songs); tap(r(app.nimbeat.R.string.retry)); seen(r(app.nimbeat.R.string.pl_up_to_date)); settle() }
            back()
            step("$prefix-pl-update") {
                reader.page = app.nimbeat.library.playlists.PlaylistLinks.Page("Domingo", songs.drop(3) + Candidate("Persiana Americana", "Soda Stereo") + Candidate("Fuerza natural", "Gustavo Cerati"))
                tapDesc(r(app.nimbeat.R.string.pl_update_from_link)); seen("Persiana Americana"); tap(r(app.nimbeat.R.string.choose)); settle()
            }
            back(); back()
            // Cargando: la base no responde mientras sus hilos están ocupados.
            val free = java.util.concurrent.CountDownLatch(1)
            step("$prefix-pl-loading") {
                scrollTo("Domingo")
                repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
                tap("Domingo"); settle()
            }
            free.countDown()
            mixed(); back(); scrollTop()
            // Un enlace compartido desde la app del servicio, con la importación ya en marcha.
            step("$prefix-pl-import-shared") {
                import.value = running
                compose.runOnUiThread { IncomingLink.text.value = "https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U?si=x" }
                waitFor { idleMain(); compose.onAllNodes(hasTestTag("sheet")).fetchSemanticsNodes().isNotEmpty() }; settle()
            }
            close(); import.value = app.nimbeat.library.playlists.Playlists.ImportState()
            change("DELETE FROM playlists", "DELETE FROM likes")
            step("$prefix-pl-tab-none") { seen(r(app.nimbeat.R.string.pl_none_title)); seen(r(app.nimbeat.R.string.pl_liked_empty_short)); settle() }
            step("$prefix-pl-liked-empty") { tap(liked); seen(r(app.nimbeat.R.string.pl_no_liked)); settle() }
        } finally {
            keyboard = 0
            ui.changeThemeMode(ThemeMode.SYSTEM); library.onlineCheck = { true }
        }
    }

    /** F4: en tableta (≥ 700 dp) el menú es un riel de 84 y el mini se contiene a 560. */
    private fun captureTablet(prefix: String, mode: ThemeMode) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        runBlocking { library.lyrics.saveOwn(lyricsRequestOf(player, album[1]), fixtureLyrics()) }
        ui.clearSearchHistory()
        ui.rememberSearch("fito")
        ui.rememberSearch("cerati")
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-rail") {
                waitFor { compose.onAllNodesWithText(thousands(seeded.own), substring = true).fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 300)
            }
            step("$prefix-library") {
                tab("Library")
                waitFor { compose.onAllNodesWithText("Clics Modernos").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-37-filter") {
                tapDesc("Filter and sort")
                waitFor { compose.onAllNodesWithText("Available offline only").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-07-album") {
                scrollTo("Canción Animal"); tap("Canción Animal")
                waitFor { compose.onAllNodesWithText("Plays from Dropbox", substring = true).fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 600)
            }
            step("$prefix-36-menu") {
                tapDesc("More options for (En) el séptimo día")
                waitFor { compose.onAllNodesWithText("Info and copies").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 200)
            }
            back(); back()
            step("$prefix-08-artist") {
                tap("Artists"); scrollTo("Gustavo Cerati"); tap("Gustavo Cerati")
                waitFor { compose.onAllNodesWithText("Play all").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("bocanada"), 600)
            }
            back()
            step("$prefix-playing") {
                openPlaying()
                waitFor { compose.onAllNodesWithText("Un millón de años luz").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("animal"), 900)
            }
            step("$prefix-playing-lyrics") {
                tap("Lyrics")
                waitFor { compose.onAllNodesWithText("La distancia se hace canción", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-playing-queue") { tap("Up next") }
            step("$prefix-34-sound-sheet") {
                tap("Sound")
                waitFor { compose.onAllNodesWithText("All sound settings", substring = true).fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-35-path") {
                tapAction("Open the signal path")
                waitFor { compose.onAllNodesWithText("From the file to your ears").fetchSemanticsNodes().isNotEmpty() }
            }
            back()
            step("$prefix-you") {
                tab("You")
                youReady()
            }
            step("$prefix-09-search") {
                tab("Search")
                // Los chips salen de las fuentes, que llegan de la base después que las recientes.
                waitFor { compose.onAllNodesWithText("Recent").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText("Jellyfin").fetchSemanticsNodes().isNotEmpty() }
            }
            step("$prefix-10-search-results") {
                compose.onNode(hasSetTextAction()).performTextInput("cerati")
                waitFor { compose.onAllNodesWithText("TOP RESULT").fetchSemanticsNodes().isNotEmpty() }
                if (!land) waitFor { compose.onAllNodesWithText("Bocanada").fetchSemanticsNodes().isNotEmpty() }
                waitArt(seeded.covers.getValue("bocanada"), 300)
            }
            reach("$prefix-10-search-results", "Bocanada")
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /** Los bordes del diseño de tableta: justo en 700 dp, justo por debajo, y un teléfono en horizontal con los tres botones a un lado. */
    private fun captureEdge(prefix: String, mode: ThemeMode, threeButtons: Boolean = false) {
        artCache.evictAll()
        buttons = threeButtons
        val seeded = FidelityFixture.seed(compose.activity)
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { seeded.library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun seen(text: String) = waitFor { idleMain(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        try {
            show { RootScreen(seeded.library, player, ui, onCopy = {}, onShare = {}) }
            step("$prefix-home") { seen(thousands(seeded.own)); if (!land) seen("Keep listening"); waitArt(seeded.covers.getValue("animal")) }
            reach("$prefix-home", "Keep listening")
            step("$prefix-library") { tab("Library"); seen("Clics Modernos"); waitArt(seeded.covers.getValue("clics")) }
            step("$prefix-filter") { tapDesc("Filter and sort"); seen("Available offline only") }
            back()
            step("$prefix-playing") { openPlaying(); waitArt(seeded.covers.getValue("animal"), 900) }
            step("$prefix-sound") { tap("Sound"); seen("All sound settings"); compose.mainClock.advanceTimeBy(400) }
        } finally { buttons = false; ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * El asistente de primer inicio (paso 12): sus seis pantallas sin fuentes y con ellas, con y sin DAC USB, en Audiophile y
     * Essential, saltarlo, retomarlo, repetirlo, y los estados de cada fuente. Con [low], solo lo que cambia en una pantalla
     * baja o ancha.
     */
    private fun captureSetup(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val player = Player(compose.activity)
        seedOutputs(player)
        val q11 = Player.LocalOutput("usb:fixture:q11", Player.LocalKind.USB, "FiiO Q11", 9, true)
        val ui = UiSettings(compose.activity).apply { changeThemeMode(mode); selectLibrary(0) }
        var library by androidx.compose.runtime.mutableStateOf(Library(compose.activity, "clave", MemoryCredentials(),
            tidalKeys = app.nimbeat.library.tidal.TidalKeys("fidelity-device", "fidelity-secret", "fidelity-pkce", "fidelity-pkce-secret")).also { it.onlineCheck = { true } })
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun settle() { repeat(5) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        fun ui(block: () -> Unit) { compose.runOnUiThread(block); settle() }
        fun go(step: Int, title: Int) { ui { ui.changeSetupStep(step) }; seen(r(title)); settle() }
        fun end() {
            val body = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            compose.onAllNodes(body)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 5000f) }
            settle()
        }
        fun dac(on: Boolean) = ui {
            player.localOutputs.remove(q11)
            if (on) player.localOutputs.add(0, q11)
            player.names[q11.key] = "FiiO Q11"
            player.showOutputForTest(key = if (on) q11.key else "bt:fixture:wh1000", mode = if (on) Player.Output.EXCLUSIVE else Player.Output.AUTO)
        }
        val profile = app.nimbeat.R.string.setup_profile_title
        val where = app.nimbeat.R.string.setup_sources_title
        val sound = app.nimbeat.R.string.setup_sound_title
        val look = app.nimbeat.R.string.setup_look_title
        val shown = "$prefix-setup"
        try {
            show { androidx.compose.runtime.key(library) { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
            dac(true)
            step("$shown-w0") { seen(r(app.nimbeat.R.string.setup_start)); backdrop(mode == ThemeMode.DARK); settle() }
            if (!low) {
                step("$shown-w0-lang") {
                    tap(if (UiText.locale.language == "es") "Español" else "English"); seen(r(app.nimbeat.R.string.system_follows)); settle()
                }
                back()
            }
            step("$shown-w1") { tap(r(app.nimbeat.R.string.setup_start)); seen(r(profile)); settle() }
            step("$shown-w1-skip") { tap(r(app.nimbeat.R.string.setup_skip)); seen(r(app.nimbeat.R.string.setup_skip_title)); settle() }
            back()
            if (!low) {
                step("$shown-w1-nodac") { dac(false) }
                step("$shown-w1-essential") { tap(r(app.nimbeat.R.string.setup_essential)); settle() }
                step("$shown-w3-nodac") { go(3, sound) }
                step("$shown-w3-nodac-end") { end() }
                step("$shown-w3-speaker") { ui { player.showOutputForTest(key = Player.SPEAKER) }; seen("Phone speaker") }
                dac(false)
                step("$shown-w5-nodac") { go(6, app.nimbeat.R.string.setup_summary_title) }
                dac(true)
                ui { player.showOutputForTest(key = q11.key, mode = Player.Output.AUTO) }
                step("$shown-w3-dac-essential") { go(3, sound) }
                go(1, profile)
                dac(true)
                tap(r(app.nimbeat.R.string.setup_audiophile))
            } else tap(r(app.nimbeat.R.string.setup_audiophile))
            step("$shown-w2") { go(2, where); seen(r(app.nimbeat.R.string.setup_continue_without_music)); settle() }
            step("$shown-w2-end") { end() }
            if (!low) {
                step("$shown-w2-dropbox") { go(2, where); tap("Dropbox"); seen(r(app.nimbeat.R.string.setup_dropbox_open)); settle() }
                back()
                val login = flowOf<app.nimbeat.library.dropbox.DropboxConnector.State>(library.dropbox, "_state")
                step("$shown-w2-dropbox-failed") {
                    login.value = app.nimbeat.library.dropbox.DropboxConnector.State.Failed("Couldn't connect Dropbox: timeout"); seen("timeout"); settle()
                }
                login.value = app.nimbeat.library.dropbox.DropboxConnector.State.Idle
                step("$shown-w2-server") { tap(r(app.nimbeat.R.string.sources_add_server)); seen("Navidrome"); settle() }
                back(); seen(r(where))
            }
            step("$shown-w3") { go(3, sound) }
            step("$shown-w3-end") { end() }
            if (!low) {
                step("$shown-w3-album") { go(2, where); go(3, sound); tap(r(app.nimbeat.R.string.rg_album)); settle() }
                step("$shown-w3-album-end") { end() }
                tap(r(app.nimbeat.R.string.rg_off))
            }
            step("$shown-w4") { go(4, look) }
            step("$shown-w4-end") { end() }
            if (!low) {
                step("$shown-w4-off") { go(3, sound); go(4, look); ui { ui.changeCoverColor(false) } }
                ui { ui.changeCoverColor(true) }
            }
            step("$shown-permissions") { go(5, app.nimbeat.R.string.perm_setup_title) }
            step("$shown-w5") { go(6, app.nimbeat.R.string.setup_summary_title) }
            step("$shown-resume") { go(3, sound); ui { ui.openSetup(resume = true) }; seen(r(app.nimbeat.R.string.setup_back_title)); settle() }
            step("$shown-card") {
                tap(r(app.nimbeat.R.string.setup_continue)); seen(r(sound)); settle()
                tap(r(app.nimbeat.R.string.setup_skip)); seen(r(app.nimbeat.R.string.setup_skip_now)); settle(); tap(r(app.nimbeat.R.string.setup_skip_now))
                seen(r(app.nimbeat.R.string.setup_card_title)); seen(r(app.nimbeat.R.string.home_empty_title)); settle()
            }

            // Con fuentes: las del prototipo, en todos sus estados.
            val seeded = FidelityFixture.seed(compose.activity)
            val dao = seeded.library.dao
            fun db(block: () -> Unit) {
                var error: Throwable? = null
                Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
                error?.let { throw AssertionError("Datos sin preparar", it) }
            }
            fun source(key: String, change: (SourceEntity) -> SourceEntity) = db { dao.updateSource(change(dao.source(seeded.sources.getValue(key))!!)) }
            val now = System.currentTimeMillis()
            seeded.sources.keys.forEach { k -> source(k) { it.copy(lastScanAt = now - 60_000L) } }
            tidalSignedIn(seeded.library)
            ui { ui.changeSetupStep(2); ui.openSetup(); library = seeded.library }
            step("$shown-w2-five") { seen(r(where)); seen(thousands(1712)); settle() }
            step("$shown-w2-five-end") { end() }
            step("$shown-w5-five") { go(6, app.nimbeat.R.string.setup_summary_title); seen(thousands(4318)); settle() }
            if (!low) {
                val scans = flowOf<Map<Long, app.nimbeat.library.scan.ScanState>>(library, "_scans")
                step("$shown-w2-states") {
                    source("nas") { it.copy(lastError = "Could not reach nas.local") }
                    db { dao.updateSource(dao.source(seeded.sources.getValue("dropbox"))!!.copy(lastError = app.nimbeat.library.dropbox.DropboxSource.RECONNECT)) }
                    scans.value = mapOf(seeded.sources.getValue("phone") to app.nimbeat.library.scan.ScanState(app.nimbeat.library.scan.ScanState.Phase.READING, 1057, 1204))
                    go(2, where); seen(thousands(1057)); seen("nas.local"); settle()
                }
                step("$shown-w2-states-end") { end() }
                scans.value = emptyMap()
                source("nas") { it.copy(lastError = null) }
                source("dropbox") { it.copy(lastError = null) }
                step("$shown-w2-empty") {
                    db { dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Notes", root = "content://nimbeat.fidelity/primary:Notes", account = "", lastScanAt = now)) }
                    seen(r(app.nimbeat.R.string.setup_src_empty)); settle()
                }
                ui { ui.finishSetup(); ui.openSetup() }
                step("$shown-rerun1") { seen(r(profile)); settle() }
                step("$shown-rerun5") { go(6, app.nimbeat.R.string.setup_summary_again) }
                step("$shown-closed") { go(1, profile); tapDesc(r(app.nimbeat.R.string.close)); seen(r(app.nimbeat.R.string.setup_closed)); seen(r(app.nimbeat.R.string.home_your_library)); waitArt(seeded.covers.getValue("animal"), 300) }
            }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * Copias, descargas y playlists (paso 13, láminas 6 a 8 y 12 a 16): las hojas de descargar, de la regla y de otra copia;
     * editar, agregar, actualizar y vincular; y una carpeta. En la versión corta, solo lo que cambia con el tamaño o el idioma.
     */
    private fun captureCopies(prefix: String, mode: ThemeMode, short: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val dao = library.dao
        val sql = library.db.openHelper.writableDatabase
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        fun change(vararg q: String) { db { q.forEach(sql::execSQL); library.db.invalidationTracker.refreshVersionsAsync() } }
        fun idOf(name: String): Long { var id = 0L; db { id = runBlocking { dao.playlists().first() }.first { it.name == name }.id }; return id }
        val dropbox = seeded.sources.getValue("dropbox")
        val animal = seeded.tracks.getValue("animal")
        // Una carpeta con subcarpetas y canciones a la vez, y otra vacía.
        db {
            sql.execSQL("UPDATE instances SET folder = 'Rock/Soda Stereo', path = replace(path, 'Soda Stereo/Canción Animal', 'Rock/Soda Stereo') WHERE sourceId = $dropbox AND trackId IN (${animal.take(5).joinToString()})")
            sql.execSQL("UPDATE instances SET folder = 'Rock/Soda Stereo/Canción Animal' WHERE sourceId = $dropbox AND trackId IN (${animal.drop(5).joinToString()})")
            sql.execSQL("UPDATE instances SET folder = 'Rock/Soda Stereo/Live' WHERE id IN (SELECT id FROM instances WHERE sourceId = $dropbox AND folder = 'zzz Archive/Archive' LIMIT 24)")
            sql.execSQL("UPDATE instances SET folder = 'Rock/Various/Recopilaciones y ediciones especiales de aniversario remasterizadas' WHERE id IN (SELECT id FROM instances WHERE sourceId = $dropbox AND folder = 'zzz Archive/Archive' LIMIT 208)")
        }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(animal).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun settle() { repeat(5) { compose.mainClock.advanceTimeBy(150); Thread.sleep(20); idleMain(); compose.waitForIdle() } }
        fun art(id: String, px: Int = 120) = waitArt(seeded.covers.getValue(id), px)
        val inSheet = hasAnyAncestor(hasTestTag("sheet"))
        fun pick(text: String) { compose.onAllNodes(hasText(text) and hasClickAction() and inSheet)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle() }
        fun close() { closeSheet(); settle() }
        fun keyboard(dp: Int) { keyboard = (dp * compose.activity.resources.displayMetrics.density).toInt(); statusBar(); settle() }
        fun type(text: String) { compose.onNode(hasSetTextAction()).performTextReplacement(text); settle() }
        fun loading() = waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.loading))).fetchSemanticsNodes().isNotEmpty() }
        fun loaded() { waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.loading))).fetchSemanticsNodes().isEmpty() }; settle() }
        /** Mientras corre [block], ni la base ni los archivos responden: lo que se abre se queda cargando. */
        fun held(block: () -> Unit) {
            val free = java.util.concurrent.CountDownLatch(1)
            repeat(8) { library.db.queryExecutor.execute { free.await(60, java.util.concurrent.TimeUnit.SECONDS) } }
            repeat(64) { kotlinx.coroutines.Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { free.await(60, java.util.concurrent.TimeUnit.SECONDS) }) }
            try { block() } finally { free.countDown() }
        }
        /** Como [step], con la captura mientras carga lo que abre [open]; [then] espera a que termine. */
        fun stepHeld(name: String, open: () -> Unit, then: () -> Unit) = try { held { open(); settle(); statusBar(); shot(name) }; then() } catch (e: Throwable) {
            println("FIDELITY FAIL $name: ${e.message?.take(160)}"); failed += "$name: ${e.message?.take(160)}"
        }
        val dir = File(compose.activity.cacheDir, "copies").apply { mkdirs() }
        fun offline(tracks: List<Long>, quality: String) = db {
            tracks.forEach { t ->
                val i = dao.instancesOf(t).first { it.sourceId == dropbox }
                val f = File(dir, "${i.id}").apply { writeBytes(ByteArray(10)) }
                dao.insertOffline(app.nimbeat.library.db.OfflineEntity(i.id, f.path, i.rev, 40_000_000, 0, quality = quality))
            }
            library.db.invalidationTracker.refreshVersionsAsync()
        }
        /** Toca lo que tiene esa descripción aunque lo tape el mini en una pantalla baja. */
        fun press(label: String) {
            val node = hasContentDescription(label) and hasClickAction()
            waitFor { idleMain(); compose.onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(node)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.waitForIdle()
        }
        val x = "$prefix-13b"
        val more = r(app.nimbeat.R.string.pl_more_options)
        val download = r(app.nimbeat.R.string.lib_download_album)
        fun menu(option: String) { press(r(app.nimbeat.R.string.more_options_x, "Canción Animal")); seen(option); pick(option) }
        fun openPlaylist(name: String) { scrollTo(name); tap(name); seen(r(app.nimbeat.R.string.play)); waitFor { idleMain(); compose.onAllNodes(hasContentDescription(more)).fetchSemanticsNodes().isNotEmpty() }; settle() }
        fun option(id: Int) { press(more); seen(r(id)); pick(r(id)) }
        try {
            show { RootScreen(library, player, ui, onCopy = {}, onShare = {}) }
            tab(r(app.nimbeat.R.string.tab_library)); seen(thousands(seeded.own)); backdrop(mode == ThemeMode.DARK)

            // Lámina 6: descargar un álbum.
            tap(r(app.nimbeat.R.string.albums_title)); scrollTo("Canción Animal"); tap("Canción Animal"); waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.more_options_x, "Canción Animal"))).fetchSemanticsNodes().isNotEmpty() }; settle()
            val ready = r(app.nimbeat.R.string.dl_size_approx)
            step("$x-dl") { menu(download); seen(ready); settle() }
            close()
            if (!short) {
                press(r(app.nimbeat.R.string.more_options_x, "Canción Animal")); seen(download)
                stepHeld("$x-dl-calc", { pick(download); seen(r(app.nimbeat.R.string.dl_calculating)) }) { seen(ready) }
                close()
            }
            offline(animal.take(3), "max")
            step("$x-dl-conv") { menu(download); seen(ready); pick(app.nimbeat.library.DownloadQuality.LOW.uiLabel); compose.onAllNodes(inSheet and androidx.compose.ui.test.isToggleable())[0].performClick(); settle() }
            close()
            if (!short) {
                offline(animal, "max")
                step("$x-dl-none") { menu(download); seen(r(app.nimbeat.R.string.dl_nothing_left)); settle() }
                close()
            }
            change("DELETE FROM offline")
            back(); scrollTop()

            // Láminas 12 y 13: editar una playlist y agregarle canciones.
            tap(r(app.nimbeat.R.string.lib_playlists)); seen("Domingo")
            openPlaylist("Rock nacional")
            step("$x-rule-pl") { option(app.nimbeat.R.string.pl_rule_title); pick(r(app.nimbeat.R.string.cr_one_source_first)); seen("NAS"); settle() }
            close()
            val pickSongs = r(app.nimbeat.R.string.pl_pick_songs)
            val edit = r(app.nimbeat.R.string.pl_edit)
            fun openEdit() { option(app.nimbeat.R.string.pl_edit); seen(r(app.nimbeat.R.string.pl_drag_to_sort).trim().uppercase()); art("clics"); settle() }
            step("$x-edit") { openEdit() }
            step("$x-edit-rm") { val one = r(app.nimbeat.R.string.remove_x, "Los dinosaurios"); if (short) scrollToNodeOrFail(hasContentDescription(one)); press(one); seen(r(app.nimbeat.R.string.undo)); settle() }
            tap(r(app.nimbeat.R.string.undo)); seen("Los dinosaurios")
            scrollTop(); settle()
            step("$x-edit-kb") {
                if (land) drag(compose.activity.window.decorView.height * .25f)   // el campo queda bajo el minirreproductor
                compose.onAllNodes(hasSetTextAction())[1].performTextReplacement(""); compose.onAllNodes(hasSetTextAction())[1].performClick(); keyboard(262)
            }
            keyboard(0)
            step("$x-add") {
                scrollTo(r(app.nimbeat.R.string.pl_add_songs)); tap(r(app.nimbeat.R.string.pl_add_songs)); seen(pickSongs); loaded()
                type("kind"); seen("So What"); tap("So What"); tap("Blue in Green"); art("kob"); settle()
            }
            step("$x-add-kb") { compose.onNode(hasSetTextAction()).performClick(); keyboard(262) }
            keyboard(0)
            if (!short) {
                step("$x-add-already") { type("animal"); seen(r(app.nimbeat.R.string.pl_already_in)); art("animal"); settle() }
                step("$x-add-none") { type("xyzzy"); seen(r(app.nimbeat.R.string.try_fewer_words)); settle() }
                step("$x-add-alb") { type(""); tap(r(app.nimbeat.R.string.albums_title)); seen("Kind of Blue"); tap("Rumours"); art("rumours"); seen("11"); settle() }
                step("$x-add-liked") { tap(r(app.nimbeat.R.string.liked)); seen("Miles Davis"); settle() }
                step("$x-add-liked-none") { change("DELETE FROM likes"); seen(r(app.nimbeat.R.string.pl_liked_none)); settle() }
                back(); seen("Los dinosaurios"); scrollTop(); settle()
                stepHeld("$x-add-load", { tap(r(app.nimbeat.R.string.pl_add_songs)); loading() }) { loaded() }
            }
            back(); back(); scrollTop()
            if (!short) {
                val own = File(compose.activity.filesDir, "own.png")
                File(seeded.covers.getValue("train")).copyTo(own, overwrite = true)
                press(more); seen(edit)
                stepHeld("$x-edit-load", { pick(edit); loading() }) { loaded() }
                back()
                change("UPDATE playlists SET name = 'Música para manejar de noche por la costanera, con la ventana abajo', description = 'Lo que suena en la ruta cuando ya no queda nadie más despierto y falta mucho para llegar.', imagePath = '${own.path}' WHERE id = ${idOf("Rock nacional")}",
                    "UPDATE playlist_items SET title = 'Sinfonía inconclusa para una noche de tormenta (versión en vivo)', matchKey = NULL WHERE playlistId = ${idOf("Rock nacional")} AND position = 1")
                step("$x-edit-own") { seen("costanera"); option(app.nimbeat.R.string.pl_edit); seen(r(app.nimbeat.R.string.pl_use_covers)); art("clics"); settle() }
                back()
            }
            back(); scrollTop()

            // Lámina 15: vincular la que falta.
            openPlaylist("Domingo")
            fun link(title: String, option: Int) { scrollTo(title); press(r(app.nimbeat.R.string.more_options_x, title)); seen(r(option)); pick(r(option)) }
            val dom = idOf("Domingo")
            change("UPDATE playlist_items SET title = 'Blue in Green', artist = 'John Coltrane' WHERE playlistId = $dom AND title = 'Missing song 1'",
                "UPDATE playlist_items SET title = 'Improvisación para guitarra, cuerdas y cinta en el estudio de la calle larga', artist = 'Conjunto Experimental de Música del Sur' WHERE playlistId = $dom AND title = 'Missing song 2'")
            tap(r(app.nimbeat.R.string.pl_review)); if (land) scrollToNodeOrFail(hasText("John Coltrane", substring = true)) else seen("John Coltrane")
            step("$x-link") { link("Blue in Green", app.nimbeat.R.string.pl_search_library_ellipsis); seen(r(app.nimbeat.R.string.pl_not_in_library_lower)); seen("Kind of Blue"); art("kob"); settle() }
            step("$x-link-kb") { compose.onNode(hasSetTextAction() and inSheet).performClick(); keyboard(262) }
            keyboard(0)
            step("$x-link-none") { compose.onNode(hasSetTextAction() and inSheet).performTextReplacement("xyzzy"); seen(r(app.nimbeat.R.string.try_fewer_words)); settle() }
            close()
            if (!short) {
                scrollTo("Blue in Green"); press(r(app.nimbeat.R.string.more_options_x, "Blue in Green")); seen(r(app.nimbeat.R.string.pl_search_library_ellipsis))
                stepHeld("$x-link-load", { pick(r(app.nimbeat.R.string.pl_search_library_ellipsis)); loading() }) { seen("Kind of Blue") }
                close()
                step("$x-link-long") { link("Improvisación para guitarra, cuerdas y cinta en el estudio de la calle larga", app.nimbeat.R.string.pl_search_library_ellipsis); seen(r(app.nimbeat.R.string.try_fewer_words)); settle() }
                close()
            }
            if (land) scrollTop()
            tap(r(app.nimbeat.R.string.pl_see_all)); settle(); scrollTop()

            // Lámina 14: actualizar desde el enlace.
            val reader = object : app.nimbeat.library.playlists.LinkReader(okhttp3.OkHttpClient(), "test") {
                var page: app.nimbeat.library.playlists.PlaylistLinks.Page? = null
                var wait: kotlinx.coroutines.CompletableDeferred<Unit>? = null
                override suspend fun read(link: app.nimbeat.library.playlists.PlaylistLinks.Link): app.nimbeat.library.playlists.PlaylistLinks.Page {
                    wait?.await()
                    return page ?: throw app.nimbeat.library.playlists.PlaylistLinks.LinkException("Spotify answered 404: the playlist isn't public.")
                }
            }
            library.playlists.javaClass.getDeclaredField("reader").apply { isAccessible = true }.set(library.playlists, reader)
            var songs = emptyList<Candidate>()
            change("UPDATE playlists SET originRef = 'https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U' WHERE id = $dom", "DELETE FROM playlist_items WHERE playlistId = $dom AND userAdded = 1")
            db { songs = dao.playlistItemEntities(dom).map { Candidate(it.title, it.artist, it.album) } }
            fun page(items: List<Candidate>, total: Int? = null) { reader.page = app.nimbeat.library.playlists.PlaylistLinks.Page("Domingo", items, total) }
            val new = listOf(Candidate("Persiana Americana", "Soda Stereo"), Candidate("Fuerza natural", "Gustavo Cerati"))
            val update = r(app.nimbeat.R.string.pl_update_from_link)
            if (!short) {
                val go = kotlinx.coroutines.CompletableDeferred<Unit>().also { reader.wait = it }
                step("$x-upd-read") { press(update); seen(r(app.nimbeat.R.string.pl_reading_page, "Spotify")); settle() }
                step("$x-upd-err") { go.complete(Unit); reader.wait = null; seen("404"); settle() }
                step("$x-upd-same") { page(songs); tap(r(app.nimbeat.R.string.retry)); seen(r(app.nimbeat.R.string.pl_up_to_date)); settle() }
                back()
                step("$x-upd-part") { page(songs.take(30) + new, 40); press(update); seen(r(app.nimbeat.R.string.pl_partial_body)); settle() }
                back()
                step("$x-upd-many") { page(songs.take(4) + (1..60).map { Candidate("Song $it", "Artist $it") }); press(update); seen(r(app.nimbeat.R.string.and_n_more, 10)); settle(); repeat(9) { drag(compose.activity.window.decorView.height * .4f) }; settle() }
                back()
            }
            page(songs.drop(3) + new)
            step("$x-upd-all") { press(update); seen("Persiana Americana"); settle() }
            step("$x-upd") {
                tap(r(app.nimbeat.R.string.choose))
                if (land) scrollToNodeOrFail(hasText(songs[1].title) and androidx.compose.ui.test.isToggleable())
                compose.onAllNodes(hasText(songs[1].title) and androidx.compose.ui.test.isToggleable())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            }
            back(); back(); scrollTop()

            // Lámina 16: una carpeta.
            tap(r(app.nimbeat.R.string.lib_folders)); seen("Dropbox"); settle()
            // El mini también dice el artista: se toca la carpeta, que trae su cuenta de archivos.
            fun soda() = compose.onAllNodes(hasText("Soda Stereo") and hasText("34 ", substring = true) and hasClickAction())[0].performClick()
            step("$x-fold-root") { compose.onAllNodes(hasText("Dropbox") and hasText("/Music", substring = true) and hasClickAction())[0].performClick(); seen("Rock"); seen("/Music"); settle() }
            step("$x-fold") { tap("Rock"); seen("34 "); soda(); if (land) scrollTo("Té para tres") else seen("Té para tres"); art("animal", 300); settle() }
            back()
            if (!short) {
                seen("34 "); settle()
                stepHeld("$x-fold-load", { soda(); loading() }) { loaded() }
                back()
                step("$x-fold-long") { tap("Various"); seen("Recopilaciones"); settle() }
                tap("Recopilaciones y ediciones especiales de aniversario remasterizadas"); seen("zzz Archive")
                step("$x-fold-empty") { change("UPDATE instances SET folder = 'x' WHERE sourceId = $dropbox AND folder LIKE 'Rock/Various%'"); seen(r(app.nimbeat.R.string.lib_empty_folder)); settle() }
                back(); back()
            }
            back(); back()

            // Láminas 7 y 8: la calidad de la cola y otra copia, con lo que suena en la cola.
            openPlaying(r(app.nimbeat.R.string.close_playing))
            tap(r(app.nimbeat.R.string.panel_queue)); seen("Té para tres"); settle()
            val playing = r(app.nimbeat.R.string.more_options_x, "Un millón de años luz")
            fun quality() { press(playing); seen(r(app.nimbeat.R.string.cr_queue_quality)); pick(r(app.nimbeat.R.string.cr_queue_quality)); seen(r(app.nimbeat.R.string.cr_apply_now)); settle() }
            step("$x-rule-q") { quality() }
            step("$x-rule-ord") { pick(app.nimbeat.library.CopyMode.ORDER.uiLabel); settle() }
            close()
            fun choose(title: String) { val o = r(app.nimbeat.R.string.queue_pick_copy, title); longPress(title, o); pick(o) }
            step("$x-copy") { choose("Té para tres"); seen(r(app.nimbeat.R.string.cr_which_copy).uppercase()); art("animal", 200); settle() }
            close()
            if (!short) {
                val other = r(app.nimbeat.R.string.queue_pick_copy, "Té para tres")
                longPress("Té para tres", other)
                stepHeld("$x-copy-load", { pick(other); loading() }) { loaded() }
                close()
                offline(listOf(animal[2]), "low")
                step("$x-copy-blocked") { library.onlineCheck = { false }; choose("Té para tres"); seen(r(app.nimbeat.R.string.cr_dot_blocked).trim()); settle() }
                close(); library.onlineCheck = { true }
            }
        } finally { keyboard = 0; library.onlineCheck = { true }; ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * Conectar fuentes (paso 13, láminas 1 a 5): Tidal, servidor, Plex, carpeta de red y elegir la carpeta, en sus hojas.
     * Todo contra una red simulada ([FakeNet]) y con datos inventados: ninguna cuenta ni dirección es real.
     */
    private fun captureConnect(prefix: String, mode: ThemeMode, low: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val net = FakeNet(library)
        fun db(block: () -> Unit) {
            var error: Throwable? = null
            Thread { runCatching(block).onFailure { error = it } }.apply { start(); join() }
            error?.let { throw AssertionError("Datos sin preparar", it) }
        }
        // Para agregar Tidal no puede estar ya (también en la lámina).
        db { library.dao.deleteSource(seeded.sources.getValue("tidal")) }
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 161.01, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun gone(text: String) = waitFor { idleMain(); !has(text) }
        fun settle() { repeat(5) { compose.mainClock.advanceTimeBy(150); idleMain(); compose.waitForIdle() } }
        fun pick(text: String) = compose.onAllNodes(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("sheet")))[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick).also { compose.waitForIdle() }
        fun close() { repeat(3) { if (compose.onAllNodesWithTag("sheet").fetchSemanticsNodes().isNotEmpty()) back() }; settle() }
        fun add(row: Int) { tapDesc(r(app.nimbeat.R.string.sources_add)); seen(r(app.nimbeat.R.string.sources_add_server)); pick(r(row)) }
        fun field(label: Int) = compose.onNode(hasContentDescription(r(label)) and hasSetTextAction())
        val address = app.nimbeat.R.string.srv_address
        val user = app.nimbeat.R.string.srv_user
        val password = app.nimbeat.R.string.srv_password
        fun write(vararg f: Pair<Int, String>) {
            f.forEach { (label, text) -> field(label).performTextReplacement(text) }
            compose.runOnUiThread { compose.activity.currentFocus?.clearFocus() }; settle()
        }
        fun keyboard(dp: Int) { keyboard = (dp * compose.activity.resources.displayMetrics.density).toInt(); statusBar(); settle() }
        /** Lo que se escribió queda recordado entre pasos: se empieza cada uno en blanco. */
        fun blank(user: Int) = write(address to "", user to "", password to "")
        val server = app.nimbeat.R.string.sources_add_server
        val folder = app.nimbeat.R.string.network_folder
        val connect = app.nimbeat.R.string.srv_connect
        val x = "$prefix-13"
        // Lo que no se puede leer en una prueba (SMB, la huella de SFTP) se muestra con la misma pieza, en una hoja aparte.
        val extra = Sheets()
        try {
            show {
                androidx.compose.foundation.layout.Box {
                    RootScreen(library, player, ui, onCopy = {}, onShare = {})
                    androidx.compose.runtime.CompositionLocalProvider(LocalSheets provides extra) { SheetOverlay(extra) }
                }
            }
            tab(r(app.nimbeat.R.string.tab_you)); seen(r(app.nimbeat.R.string.you_sources_title)); settle(); backdrop(mode == ThemeMode.DARK)
            tap(r(app.nimbeat.R.string.you_sources_title)); seen(thousands(1712)); settle()

            // Lámina 1: Tidal.
            net.hold = setOf("device_authorization")
            net.on("device_authorization", """{"deviceCode":"dc","userCode":"ABCDE","verificationUri":"link.tidal.com","verificationUriComplete":"link.tidal.com/ABCDE","expiresIn":300,"interval":2}""")
            net.on("oauth2/token", """{"error":"authorization_pending"}""", 400)
            fun tidal() { tapDesc(r(app.nimbeat.R.string.sources_add)); seen(r(app.nimbeat.R.string.sources_add_server)); pick("Tidal"); seen(r(app.nimbeat.R.string.ts_web_or_code)); settle() }
            step("$x-tidal") { tidal() }
            step("$x-tidal-code-load") { pick(r(app.nimbeat.R.string.ts_use_code)); seen(r(app.nimbeat.R.string.ts_connect_code)); settle() }
            step("$x-tidal-code") { net.hold = emptySet(); seen("ABCDE"); settle() }
            step("$x-tidal-code-err") {
                net.on("oauth2/token", """{"error":"expired_token"}""", 400)
                seen(r(app.nimbeat.R.string.ts_new_code)); settle()
            }
            close()
            step("$x-tidal-web") { tidal(); pick(r(app.nimbeat.R.string.ts_use_web)); seen(r(app.nimbeat.R.string.ts_sign_in_page)); settle() }
            fun web(): android.webkit.WebView {
                val all = ArrayDeque(listOf<android.view.View>(compose.activity.window.decorView))
                while (all.isNotEmpty()) { val v = all.removeFirst(); if (v is android.webkit.WebView) return v; (v as? android.view.ViewGroup)?.let { g -> repeat(g.childCount) { all += g.getChildAt(it) } } }
                throw AssertionError("Sin vista web")
            }
            fun request(url: String) = object : android.webkit.WebResourceRequest {
                override fun getUrl() = android.net.Uri.parse(url)
                override fun isForMainFrame() = true
                override fun isRedirect() = false
                override fun hasGesture() = false
                override fun getMethod() = "GET"
                override fun getRequestHeaders() = emptyMap<String, String>()
            }
            step("$x-tidal-web-blocked") {
                val error = android.webkit.FakeWebError("net::ERR_CONNECTION_REFUSED")
                compose.runOnUiThread { val v = web(); org.robolectric.Shadows.shadowOf(v).webViewClient.onReceivedError(v, request("https://login.tidal.com/authorize"), error) }
                seen(r(app.nimbeat.R.string.ts_page_blocked, "login.tidal.com")); settle()
            }
            step("$x-tidal-web-wait") {
                net.hold = setOf("oauth2/token")
                compose.runOnUiThread { val v = web(); org.robolectric.Shadows.shadowOf(v).webViewClient.shouldOverrideUrlLoading(v, request("https://tidal.com/android/login/auth?code=example")) }
                seen(r(app.nimbeat.R.string.ts_connecting)); settle()
            }
            back(); net.hold = emptySet(); seen(thousands(1712))

            // Lámina 2: un servidor.
            net.navidrome("music.local:4533", "example12")
            step("$x-srv") { add(server); seen(r(app.nimbeat.R.string.srv_connect_server)); settle() }
            step("$x-srv-keyboard") {
                write(address to "http://music.local:4533", user to "listener", password to "exam")
                field(password).performClick(); keyboard(262)
            }
            keyboard(0)
            step("$x-srv-bad") { write(password to "example1"); pick(r(connect)); seen(r(app.nimbeat.R.string.srv_bad_login)); settle() }
            step("$x-srv-ok") { write(password to "example12"); pick(r(app.nimbeat.R.string.srv_test)); seen("Navidrome 0.54"); settle() }
            step("$x-srv-busy") { net.hold = setOf("rest/ping"); pick(r(connect)); seen(r(app.nimbeat.R.string.srv_connecting)); settle() }
            close(); net.hold = emptySet()
            step("$x-srv-http") {
                add(server); seen(r(app.nimbeat.R.string.srv_connect_server)); pick("Jellyfin")
                write(address to "http://music.example.com:8096", user to "listener", password to "example12"); seen(r(app.nimbeat.R.string.srv_http_warn))
            }
            blank(user); pick("Navidrome / Subsonic"); close()
            if (!low) {
                step("$x-srv-long") {
                    add(server); seen(r(app.nimbeat.R.string.srv_connect_server))
                    write(address to "https://navidrome.un-dominio-muy-largo.example.com:4533/biblioteca/principal", user to "una.persona.con.nombre.largo@example.com", password to "example12")
                    net.fail("un-dominio-muy-largo") { java.net.ConnectException() }
                    pick(r(app.nimbeat.R.string.srv_test)); seen(r(app.nimbeat.R.string.srv_no_answer)); settle()
                }
                blank(user); close()
            }
            // Volver a conectar: desde el aviso rojo de la fuente.
            db { library.dao.updateSource(library.dao.source(seeded.sources.getValue("jellyfin"))!!.copy(root = "http://music.local:8096", account = "listener", lastError = "Invalid user or password")) }
            step("$x-srv-reconnect") { tap(r(app.nimbeat.R.string.reconnect)); seen(r(app.nimbeat.R.string.srv_reconnect_x, "Jellyfin")); settle() }
            close()
            db { library.dao.updateSource(library.dao.source(seeded.sources.getValue("jellyfin"))!!.copy(lastError = null)) }

            // Lámina 3: Plex.
            net.plex("4F7K", listOf("Living room NAS" to true, "Studio" to false))
            step("$x-plex") { add(server); pick("Plex"); seen(r(app.nimbeat.R.string.srv_plex_sign_in)); settle() }
            step("$x-plex-pin") { pick(r(app.nimbeat.R.string.srv_plex_sign_in)); seen("4F7K"); settle() }
            step("$x-plex-pick") { net.approved = true; seen("Studio"); settle() }
            step("$x-plex-err") { pick("Studio"); seen(r(app.nimbeat.R.string.srv_no_address, "Studio")); settle() }
            step("$x-plex-busy") { net.hold = setOf("living-room-nas"); pick("Living room NAS"); seen(r(app.nimbeat.R.string.srv_connecting_x, "Living room NAS")); settle() }
            close(); net.hold = emptySet()
            step("$x-plex-none") {
                net.plex("4F7K", emptyList()); add(server); pick(r(app.nimbeat.R.string.srv_plex_sign_in)); seen(r(app.nimbeat.R.string.srv_plex_none)); settle()
            }
            step("$x-plex-long") {
                net.approved = false; net.plex("q7w3hq9x2m5c8v1b4n6k0z9ya", emptyList())
                pick(r(app.nimbeat.R.string.srv_plex_sign_in)); seen("q7w3hq9x2m5c8v1b4n6k0z9ya"); settle()
            }
            pick("Navidrome / Subsonic"); close()

            // Lámina 4: una carpeta de red.
            val domain = app.nimbeat.R.string.net_user_domain
            val test = app.nimbeat.R.string.net_test_pick
            step("$x-net") { add(folder); seen(r(test)); settle() }
            step("$x-net-keyboard") {
                pick("SFTP"); write(address to "sftp://nas.local/music", user to "lis"); field(user).performClick(); keyboard(262)
            }
            keyboard(0)
            step("$x-net-dav") {
                pick("WebDAV"); write(address to "http://files.example.com/dav/Music", user to "listener", password to "example12"); seen(r(app.nimbeat.R.string.srv_http_warn))
            }
            net.webdav("https://nas.home/music", listOf("Albums", "Charly García", "Fito Páez", "Miles Davis", "Pescado Rabioso", "Soda Stereo", "Various") + (1..14).map { "Disc %02d".format(it) }, songs = 12)
            net.webdav("https://nas.home/music/Albums", emptyList(), songs = 48)
            step("$x-net-err") {
                net.fail("files.example.com") { java.net.ConnectException() }
                write(address to "https://files.example.com/dav/Music"); pick(r(test)); seen(r(app.nimbeat.R.string.srv_no_answer)); settle()
            }
            step("$x-net-busy") { net.hold = setOf("nas.home"); write(address to "https://nas.home/music"); pick(r(test)); seen(r(app.nimbeat.R.string.net_reading)); settle() }

            // Lámina 5: elegir la carpeta.
            step("$x-pick-net") { net.hold = emptySet(); seen("Charly García"); settle() }
            step("$x-pick-net-end") { compose.onNodeWithTag("sheet-list").performScrollToIndex(21); settle() }
            step("$x-pick-none") { compose.onNodeWithTag("sheet-list").performScrollToIndex(0); settle(); pick("Albums"); seen(r(app.nimbeat.R.string.net_no_subfolders)); settle() }
            close()
            step("$x-net-smb") { add(folder); pick("SMB"); write(address to "\\\\nas.local\\music", domain to "listener", password to "example12") }
            pick("SMB"); blank(domain); close()
            db { library.dao.updateSource(library.dao.source(seeded.sources.getValue("nas"))!!.copy(root = "smb://nas.local/music", account = "listener", lastError = "Invalid user or password")) }
            step("$x-net-reconnect") { tap(r(app.nimbeat.R.string.reconnect)); seen(r(app.nimbeat.R.string.srv_reconnect_x, "NAS")); settle() }
            close()
            db { library.dao.updateSource(library.dao.source(seeded.sources.getValue("nas"))!!.copy(lastError = null)) }
            fun folders(path: String, names: List<String>, songs: Int, note: String? = null, saving: Boolean = false) {
                compose.runOnUiThread {
                    extra.show {
                        FolderPicker(str(app.nimbeat.R.string.net_music_folder_body), path, root = false, content = Result.success(FolderContent(names, songs)), onUp = {}, onOpen = {}, note = note, enabled = !saving) {
                            if (saving) app.nimbeat.ui.components.StatusLine(str(app.nimbeat.R.string.saving), androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally), app.nimbeat.ui.components.StatusTone.Scan)
                            SheetButton(str(app.nimbeat.R.string.net_use_folder), {}, enabled = !saving)
                        }
                    }
                }
                seen(path); settle()
            }
            step("$x-pick-smb") { folders("smb://nas.local/music", listOf("Albums", "Charly García", "Fito Páez", "Miles Davis", "Pescado Rabioso", "Soda Stereo", "Various"), 12) }
            step("$x-pick-sftp") { folders("sftp://nas.local/music/Live", emptyList(), 48, r(app.nimbeat.R.string.net_fingerprint, "SHA256:EXAMPLE0a1b2c3d4e5f6g7h8i9j")) }
            step("$x-pick-saving") { folders("smb://nas.local/music", listOf("Albums", "Charly García", "Fito Páez"), 12, saving = true) }
            step("$x-pick-long") {
                folders("smb://nas.local/Biblioteca de música familiar/Ediciones especiales y remasterizadas/Conciertos en vivo", listOf("Soda Stereo - El último concierto (Edición remasterizada 2007, dos discos)", "Spinetta y las bandas eternas - Estadio José Amalfitani, 4 de diciembre de 2009", "Vivo"), 1204)
            }
            compose.runOnUiThread { extra.close() }; settle()

            val account = app.nimbeat.library.dropbox.DropboxAccount("dbid:example", "Listener", "listener@example.com")
            net.dropbox(mapOf("" to listOf("Camera", "Documents", "Music", "Projects", "Work"), "/Music" to listOf("Live")), mapOf("/Music" to 1))
            step("$x-pick-db") { compose.runOnUiThread { net.chooseDropbox(library, account) }; seen("listener@example.com"); if (!land) seen("Projects"); settle() }
            reach("$x-pick-db", "Projects")
            step("$x-pick-load") { if (land) compose.onNodeWithTag("sheet").performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, height * .6f), androidx.compose.ui.geometry.Offset(centerX, height * .2f), 400) };  net.hold = setOf("list_folder"); pick("Music"); seen("/Music"); settle() }
            net.hold = emptySet(); seen("Live")
            step("$x-pick-err") { net.fail("list_folder") { java.io.IOException("No connection") }; pick("Live"); seen(r(app.nimbeat.R.string.folder_unreadable)); settle() }
            close(); gone("listener@example.com")
        } finally { keyboard = 0; net.hold = emptySet(); ui.changeThemeMode(ThemeMode.SYSTEM) }
    }

    /**
     * AutoEQ, salida directa, diagnóstico y letras (paso 13, láminas 9 a 11, 17 y 18). La red la responde [FakeNet]; el teléfono y
     * los resultados de la salida directa, [ProbeStage]. Todo es inventado, también los versos y los registros.
     */
    private fun captureTools(prefix: String, mode: ThemeMode, short: Boolean = false) {
        artCache.evictAll()
        val seeded = FidelityFixture.seed(compose.activity)
        val library = seeded.library
        val net = FakeNet(library)
        val index = File(compose.activity.cacheDir, "autoeq").apply { mkdirs() }.resolve("autoeq_index.md")
        index.writeText(listOf("HD 600" to "oratory1990", "HD 600" to "crinacle", "HD 650" to "oratory1990", "HD 660S" to "Rtings", "HD 6XX" to "crinacle", "HD 560S" to "oratory1990")
            .joinToString("\n") { (m, by) -> "- [Sennheiser $m](./$by/over-ear/Sennheiser%20${m.replace(" ", "%20")}) by $by" } +
            "\n- [Example Audio Reference Studio Monitor Limited Anniversary Edition (balanced cable, new pads)](./example/over-ear/long) by an example lab with a long name on a measuring rig")
        val player = Player(compose.activity)
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode); selectLibrary(0) }
        val album = runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }
        player.showPlayingForTest(album, 1, 29.1, playingSource(), playingPath(), "FiiO Q11")
        seedOutputs(player)
        player.log.clear(); (1..24).forEach { player.log += "10:42:%02d Example event %d: output open, 96 kHz, buffer %d frames".format(it, it, 960 * it) }
        val stage = ProbeStage(compose.activity, "Directo · 32 bit · 192 kHz".takeIf { !short && mode == ThemeMode.LIGHT || prefix.startsWith("es") })
        fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
        fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun seen(text: String) = waitFor { idleMain(); has(text) }
        fun gone(text: String) = waitFor { idleMain(); !has(text) }
        fun settle() { repeat(5) { compose.mainClock.advanceTimeBy(150); Thread.sleep(20); idleMain(); compose.waitForIdle() } }
        fun keyboard(dp: Int) { keyboard = (dp * compose.activity.resources.displayMetrics.density).toInt(); statusBar(); settle() }
        fun type(text: String) {
            if (land && compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()) scrollToNodeOrFail(hasSetTextAction())
            compose.onNode(hasSetTextAction()).performTextReplacement(text); settle()
        }
        fun unfocus() { compose.runOnUiThread { compose.activity.currentFocus?.clearFocus() }; settle() }
        fun waiting() = waitFor { idleMain(); compose.onAllNodes(hasContentDescription(r(app.nimbeat.R.string.searching))).fetchSemanticsNodes().isNotEmpty() }
        val x = "$prefix-13c"
        val you = r(app.nimbeat.R.string.tab_you)
        fun page(vararg rows: Int) { tab(you); settle(); type(""); scrollTop(); rows.forEach { scrollTo(r(it)); tap(r(it)); settle() } }
        /** Mientras corre [block], ni la base ni los archivos responden. */
        fun held(block: () -> Unit) {
            val free = java.util.concurrent.CountDownLatch(1)
            repeat(64) { kotlinx.coroutines.Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { free.await(60, java.util.concurrent.TimeUnit.SECONDS) }) }
            try { block() } finally { free.countDown() }
        }
        /** Como [step], con la captura mientras carga lo que abre [open]; [then] espera a que termine. */
        fun stepHeld(name: String, open: () -> Unit, then: () -> Unit) = try { held { open(); settle(); statusBar(); shot(name) }; then() } catch (e: Throwable) {
            println("FIDELITY FAIL $name: ${e.message?.take(160)}"); failed += "$name: ${e.message?.take(160)}"
        }
        fun measured(by: String) = r(app.nimbeat.R.string.eq_measured_by, by)
        // AutoEQ usa la conexión del sistema: con este proxy, que no existe, nunca sale a internet.
        val proxy = listOf("https.proxyHost" to "127.0.0.1", "https.proxyPort" to "9").associate { (k, v) -> k to System.setProperty(k, v) }
        try {
            show {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides stage.context) {
                    RootScreen(library, player, ui, onCopy = {}, onShare = {})
                }
            }
            tab(you); seen(r(app.nimbeat.R.string.you_sources_title)); settle(); backdrop(mode == ThemeMode.DARK)

            // Lámina 9: AutoEQ.
            type("AutoEQ")
            compose.onAllNodes(hasText("AutoEQ") and hasClickAction() and !hasSetTextAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            scrollTo(r(app.nimbeat.R.string.eq_find_autoeq)); tap(r(app.nimbeat.R.string.eq_find_autoeq))
            step("$x-aeq") { seen(r(app.nimbeat.R.string.eq_autoeq_subtitle).take(30)); settle() }
            if (!short) stepHeld("$x-aeq-find", { type("Senn"); waiting(); unfocus() }) { seen("Sennheiser HD 650") }
            step("$x-aeq-res") { type("Sennheiser HD 6"); seen("Sennheiser HD 650"); unfocus() }
            step("$x-aeq-kb") { compose.onNode(hasSetTextAction()).performClick(); keyboard(262) }
            keyboard(0); unfocus()
            if (!short) {
                stepHeld("$x-aeq-load", {
                    compose.onAllNodes(hasText(measured("oratory1990")) and hasClickAction())[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                    seen(r(app.nimbeat.R.string.loading))
                }) { step("$x-aeq-fix-err") { seen(r(app.nimbeat.R.string.eq_fix_failed, "Sennheiser HD 600")); settle() } }
                step("$x-aeq-none") { type("My headphones 900"); seen(r(app.nimbeat.R.string.no_results)); unfocus() }
            }
            step("$x-aeq-long") { type("Example Audio"); seen("Example Audio Reference"); unfocus() }
            index.delete()
            step("$x-aeq-err") { back(); if (land) scrollTo(r(app.nimbeat.R.string.eq_find_autoeq)); tap(r(app.nimbeat.R.string.eq_find_autoeq)); settle(); type("Sennheiser HD 6"); seen(r(app.nimbeat.R.string.eq_index_failed)); unfocus() }

            // Lámina 11: diagnóstico.
            @Suppress("UNCHECKED_CAST")
            (Player::class.java.getDeclaredField("live\$delegate").apply { isAccessible = true }.get(player) as androidx.compose.runtime.MutableState<Player.Live?>).let {
                it.value = it.value?.copy(line = "96000 Hz · 24 bit · example output · buffer 48 ms · 0 dropouts")
            }
            (library.tidal.diagnostics as? kotlinx.coroutines.flow.MutableStateFlow<List<String>>)?.value = (1..12).map { "10:41:%02d example: event $it".format(it) }
            page(app.nimbeat.R.string.advanced, app.nimbeat.R.string.diagnostics)
            step("$x-diag") { seen(r(app.nimbeat.R.string.diag_log_body, 24)); settle() }
            step("$x-diag-log") { tap(r(app.nimbeat.R.string.diag_show_log)); seen("Example event 24:"); settle() }
            compose.runOnUiThread { player.log.clear() }

            // Lámina 10: salida directa. En la app la abre Diagnóstico y lee el teléfono; aquí se escribe lo que diría.
            scrollTop(); scrollTo(r(app.nimbeat.R.string.direct_test))
            step("$x-dp") {
                tap(r(app.nimbeat.R.string.direct_test)); seen(r(app.nimbeat.R.string.dp_open_hifi)); waitFor { idleMain(); stage.probe.info.isNotEmpty() }
                stage.phone(); settle()
            }
            fun methods() { scrollTo(r(app.nimbeat.R.string.dp_tone_rate).uppercase()); drag(if (short) 700f else 1150f); settle() }
            stage.verdict("mixer", "Mezclador (salida 13 a 48000 Hz)", app.nimbeat.player.DirectProbeRunner.Tone.NEUTRAL)
            stage.verdict("d24", "Salida directa: corre a 96000 Hz, aparte del mezclador (salida 29 a 96000 Hz)", app.nimbeat.player.DirectProbeRunner.Tone.GOOD)
            stage.plays("d24", "Salida 29 a 96000 Hz · 12 s")
            step("$x-dp-play") { methods() }
            stage.plays(null)
            stage.verdict("d824", "Otra salida, pero no corre a 96000 Hz (salida 21 a 48000 Hz)", app.nimbeat.player.DirectProbeRunner.Tone.WARN)
            stage.verdict("d32", "Android no lo aceptó (código -22)", app.nimbeat.player.DirectProbeRunner.Tone.BAD)
            compose.runOnUiThread {
                stage.probe.results.clear()
                stage.probe.results += "10:42:07 Directo · 24 bit · 96 kHz → Salida directa: corre a 96000 Hz, aparte del mezclador (salida 29 a 96000 Hz) · mezclador: búfer grande 13 a 48000 Hz, rápida 21 a 48000 Hz"
                stage.probe.results += "10:43:15 Directo · 32 bit · 96 kHz → Android no lo aceptó (código -22) · mezclador: búfer grande 13 a 48000 Hz, rápida 21 a 48000 Hz"
            }
            step("$x-dp-end") { scrollTo(r(app.nimbeat.R.string.dp_results).uppercase()); repeat(3) { drag(900f) }; settle() }

            // Lámina 17: buscar otra letra.
            openPlaying(r(app.nimbeat.R.string.close_playing)); tap(r(app.nimbeat.R.string.panel_lyrics)); seen(r(app.nimbeat.R.string.ly_none)); settle()
            val verses = listOf("Primer verso inventado de ejemplo", "Segundo verso inventado, un poco más largo", "Tercero de prueba, bastante más largo que todos los demás", "Cuarto verso de ejemplo", "Quinto verso de ejemplo", "Sexto verso de ejemplo", "Séptimo verso de ejemplo")
            fun lrc() = verses.mapIndexed { i, v -> "[00:%02d.40]$v".format(12 + i * 7) }.joinToString("\n")
            fun found(id: Int, title: String, album: String, seconds: Int, sync: Boolean) = org.json.JSONObject().put("id", id).put("trackName", title).put("artistName", "Soda Stereo").put("albumName", album)
                .put("duration", seconds).put("plainLyrics", verses.joinToString("\n")).put("syncedLyrics", if (sync) lrc() else org.json.JSONObject.NULL)
            val long = album[1].info!!.let { (it.durationMs / 1000).toInt() }
            val search = r(app.nimbeat.R.string.ly_results_note).take(30)
            net.on("lrclib.net/api/search", org.json.JSONArray().put(found(1, "Un millón de años luz", "Canción Animal", long, true)).put(found(2, "Un millón de años luz (en vivo, edición de ejemplo)", "Example live album", 362, true))
                .put(found(3, "Un millón de años luz", "Canción Animal, edición especial de aniversario remasterizada", long, false)).toString())
            net.hold = setOf("api/search")
            step("$x-ly-s-load") { tap(r(app.nimbeat.R.string.tab_search)); seen(search); waiting(); settle() }
            net.hold = emptySet()
            step("$x-ly-s") { seen("Example live album"); settle() }
            step("$x-ly-s-kb") { compose.onNode(hasSetTextAction()).performClick(); keyboard(262) }
            keyboard(0)
            if (!short) {
                net.on("lrclib.net/api/search", "[]"); step("$x-ly-s-none") { type("Soda Stereo zzz"); seen(r(app.nimbeat.R.string.ly_no_results)); unfocus() }
            }
            net.fail("lrclib.net/api/search") { java.io.IOException("x") }; step("$x-ly-s-err") { type("Soda Stereo Un millón"); seen(r(app.nimbeat.R.string.ly_search_failed_title)); unfocus() }
            back(); seen(r(app.nimbeat.R.string.ly_none))

            // Lámina 18: editar y sincronizar.
            step("$x-ly-e-empty") { tap(r(app.nimbeat.R.string.ly_write_or_paste)); seen(r(app.nimbeat.R.string.ly_empty)); settle() }
            step("$x-ly-e") { type(lrc()); unfocus() }
            step("$x-ly-e-kb") { type(verses.joinToString("\n")); compose.onNode(hasSetTextAction()).performClick(); keyboard(262) }
            if (!short) step("$x-ly-e-long") { type((1..6).joinToString("\n") { verses.joinToString("\n") }); settle() }
            type(verses.joinToString("\n"))
            keyboard(0); unfocus()
            /** Suena la canción [i], en pausa: así la posición queda en [at]. */
            fun still(i: Int, at: Double) { compose.runOnUiThread { player.showPlayingForTest(album, i, at, playingSource(), playingPath(), "FiiO Q11"); player.pause() }; settle() }
            step("$x-ly-y") {
                tap(r(app.nimbeat.R.string.ly_sync)); seen(r(app.nimbeat.R.string.ly_sync_hint))
                still(1, 12.4); tap(r(app.nimbeat.R.string.ly_mark_line_n, 1))
                still(1, 19.4); tap(r(app.nimbeat.R.string.ly_mark_line_n, 2))
                still(1, 29.1)
            }
            step("$x-ly-y-other") { still(2, 29.1); seen(r(app.nimbeat.R.string.ly_other_song_title)); settle() }
            step("$x-ly-y-end") {
                for (n in 3..7) { still(1, 5.4 + n * 7); tap(r(app.nimbeat.R.string.ly_mark_line_n, n)) }
                seen(r(app.nimbeat.R.string.ly_save_synced)); settle()
            }
        } finally {
            keyboard = 0; net.hold = emptySet(); ui.changeThemeMode(ThemeMode.SYSTEM)
            proxy.forEach { (k, v) -> if (v == null) System.clearProperty(k) else System.setProperty(k, v) }
        }
    }

    @Test fun shotsLight() = capture("light", ThemeMode.LIGHT)
    @Test fun shotsDark() = capture("dark", ThemeMode.DARK)
    @Test fun setupLight() = captureSetup("light", ThemeMode.LIGHT)
    @Test fun setupDark() = captureSetup("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun setupSpanishLight() = captureSetup("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun setupSpanishDark() = captureSetup("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun setupLowLight() = captureSetup("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun setupLowDark() = captureSetup("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun setupTabletLight() = captureSetup("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun setupTabletDark() = captureSetup("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun homeLight() = captureHome("light", ThemeMode.LIGHT)
    @Test fun homeDark() = captureHome("dark", ThemeMode.DARK)
    @Test fun libraryLight() = captureLibrary("light", ThemeMode.LIGHT)
    @Test fun libraryDark() = captureLibrary("dark", ThemeMode.DARK)
    @Test fun albumLight() = captureAlbum("light", ThemeMode.LIGHT)
    @Test fun albumDark() = captureAlbum("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun spanishLight() = captureSpanish("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun spanishDark() = captureSpanish("es-dark", ThemeMode.DARK)
    @Test fun searchLight() = captureSearch("light", ThemeMode.LIGHT)
    @Test fun searchDark() = captureSearch("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun searchLowLight() = captureSearch("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun searchLowDark() = captureSearch("low-dark", ThemeMode.DARK, low = true)
    @Test fun searchTidalLight() = captureSearchTidal("light", ThemeMode.LIGHT)
    @Test fun searchTidalDark() = captureSearchTidal("dark", ThemeMode.DARK)
    @Test fun youLight() = captureYou("light", ThemeMode.LIGHT)
    @Test fun youDark() = captureYou("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun youLowLight() = captureYou("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun youLowDark() = captureYou("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun youSpanishLight() = captureYou("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun youSpanishDark() = captureYou("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun youTabletLight() = captureYou("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun youTabletDark() = captureYou("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun settingsLight() = captureSettings("light", ThemeMode.LIGHT)
    @Test fun settingsDark() = captureSettings("dark", ThemeMode.DARK)
    @Test fun settingsMqaLight() = captureMqa("light", ThemeMode.LIGHT)
    @Test fun settingsMqaDark() = captureMqa("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun settingsLowLight() = captureSettings("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun settingsLowDark() = captureSettings("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun settingsSpanishLight() = captureSettings("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun settingsSpanishDark() = captureSettings("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun settingsTabletLight() = captureSettings("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun settingsTabletDark() = captureSettings("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun eqDacLight() = captureEqDac("light", ThemeMode.LIGHT)
    @Test fun eqDacDark() = captureEqDac("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun eqDacLowLight() = captureEqDac("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun eqDacLowDark() = captureEqDac("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun eqDacSpanishLight() = captureEqDac("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun eqDacSpanishDark() = captureEqDac("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun eqDacTabletLight() = captureEqDac("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun eqDacTabletDark() = captureEqDac("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun sourcesLight() = captureSources("light", ThemeMode.LIGHT)
    @Test fun sourcesDark() = captureSources("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun sourcesLowLight() = captureSources("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun sourcesLowDark() = captureSources("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun sourcesSpanishLight() = captureSources("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun sourcesSpanishDark() = captureSources("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun sourcesTabletLight() = captureSources("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun sourcesTabletDark() = captureSources("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun copiesLight() = captureCopies("light", ThemeMode.LIGHT)
    @Test fun copiesDark() = captureCopies("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun copiesLowLight() = captureCopies("low-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun copiesLowDark() = captureCopies("low-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun copiesSpanishLight() = captureCopies("es-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun copiesSpanishDark() = captureCopies("es-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun copiesTabletLight() = captureCopies("tablet-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun copiesTabletDark() = captureCopies("tablet-dark", ThemeMode.DARK, short = true)
    @Test fun toolsLight() = captureTools("light", ThemeMode.LIGHT)
    @Test fun toolsDark() = captureTools("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun toolsLowLight() = captureTools("low-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun toolsLowDark() = captureTools("low-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun toolsSpanishLight() = captureTools("es-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun toolsSpanishDark() = captureTools("es-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun toolsTabletLight() = captureTools("tablet-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun toolsTabletDark() = captureTools("tablet-dark", ThemeMode.DARK, short = true)
    @Test fun connectLight() = captureConnect("light", ThemeMode.LIGHT)
    @Test fun connectDark() = captureConnect("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun connectLowLight() = captureConnect("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun connectLowDark() = captureConnect("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun connectSpanishLight() = captureConnect("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun connectSpanishDark() = captureConnect("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun connectTabletLight() = captureConnect("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun connectTabletDark() = captureConnect("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun tidalSourceLight() = captureTidalSource("light", ThemeMode.LIGHT)
    @Test fun tidalSourceDark() = captureTidalSource("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun tidalSourceLowLight() = captureTidalSource("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun tidalSourceLowDark() = captureTidalSource("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun tidalSourceSpanishLight() = captureTidalSource("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun tidalSourceSpanishDark() = captureTidalSource("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tidalSourceTabletLight() = captureTidalSource("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tidalSourceTabletDark() = captureTidalSource("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun tidalPagesLight() = captureTidalPages("light", ThemeMode.LIGHT)
    @Test fun tidalPagesDark() = captureTidalPages("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun tidalPagesLowLight() = captureTidalPages("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun tidalPagesLowDark() = captureTidalPages("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun tidalPagesSpanishLight() = captureTidalPages("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun tidalPagesSpanishDark() = captureTidalPages("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tidalPagesTabletLight() = captureTidalPages("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tidalPagesTabletDark() = captureTidalPages("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun playlistsLight() = capturePlaylists("light", ThemeMode.LIGHT)
    @Test fun playlistsDark() = capturePlaylists("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun playlistsLowLight() = capturePlaylists("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun playlistsLowDark() = capturePlaylists("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun playlistsSpanishLight() = capturePlaylists("es-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "es-w360dp-h740dp-xxhdpi") fun playlistsSpanishDark() = capturePlaylists("es-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun playlistsTabletLight() = capturePlaylists("tablet-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun playlistsTabletDark() = capturePlaylists("tablet-dark", ThemeMode.DARK, low = true)
    @Test fun catalogueLight() = captureCatalogue("light", ThemeMode.LIGHT)
    @Test fun catalogueDark() = captureCatalogue("dark", ThemeMode.DARK)
    @Test fun playerLight() = capturePlayer("light", ThemeMode.LIGHT)
    @Test fun playerDark() = capturePlayer("dark", ThemeMode.DARK)
    @Test fun soundLight() = captureSound("light", ThemeMode.LIGHT)
    @Test fun soundDark() = captureSound("dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun playerLowLight() = capturePlayer("low-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w360dp-h560dp-xxhdpi") fun playerLowDark() = capturePlayer("low-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tabletLight() = captureTablet("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun tabletDark() = captureTablet("tablet-dark", ThemeMode.DARK)

    // Tableta (≥ 700 dp): lo que no sale en los pasos anteriores.
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun homeTabletLight() = captureHome("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun homeTabletDark() = captureHome("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun libraryTabletLight() = captureLibrary("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun libraryTabletDark() = captureLibrary("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun albumTabletLight() = captureAlbum("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun albumTabletDark() = captureAlbum("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun catalogueTabletLight() = captureCatalogue("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun catalogueTabletDark() = captureCatalogue("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun searchTabletLight() = captureSearch("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun searchTabletDark() = captureSearch("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun searchTidalTabletLight() = captureSearchTidal("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun searchTidalTabletDark() = captureSearchTidal("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun playerTabletLight() = capturePlayer("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun playerTabletDark() = capturePlayer("tablet-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun soundTabletLight() = captureSound("tablet-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w900dp-h800dp-xxhdpi") fun soundTabletDark() = captureSound("tablet-dark", ThemeMode.DARK)

    // Teléfono en horizontal (ancho ≥ 700 y poca altura): diseño de tableta en 360 dp de alto.
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun screensLandLight() = captureTablet("land-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun screensLandDark() = captureTablet("land-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun homeLandLight() = captureHome("land-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun homeLandDark() = captureHome("land-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun libraryLandLight() = captureLibrary("land-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun libraryLandDark() = captureLibrary("land-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun albumLandLight() = captureAlbum("land-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun albumLandDark() = captureAlbum("land-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun setupLandLight() = captureSetup("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun setupLandDark() = captureSetup("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun searchLandLight() = captureSearch("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun searchLandDark() = captureSearch("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun youLandLight() = captureYou("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun youLandDark() = captureYou("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun settingsLandLight() = captureSettings("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun settingsLandDark() = captureSettings("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun eqDacLandLight() = captureEqDac("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun eqDacLandDark() = captureEqDac("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun sourcesLandLight() = captureSources("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun sourcesLandDark() = captureSources("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun copiesLandLight() = captureCopies("land-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun copiesLandDark() = captureCopies("land-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun toolsLandLight() = captureTools("land-light", ThemeMode.LIGHT, short = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun toolsLandDark() = captureTools("land-dark", ThemeMode.DARK, short = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun connectLandLight() = captureConnect("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun connectLandDark() = captureConnect("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun tidalSourceLandLight() = captureTidalSource("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun tidalSourceLandDark() = captureTidalSource("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun tidalPagesLandLight() = captureTidalPages("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun tidalPagesLandDark() = captureTidalPages("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun playlistsLandLight() = capturePlaylists("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun playlistsLandDark() = capturePlaylists("land-dark", ThemeMode.DARK, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun playerLandLight() = capturePlayer("land-light", ThemeMode.LIGHT, low = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun playerLandDark() = capturePlayer("land-dark", ThemeMode.DARK, low = true)

    // Justo en 700 dp, justo por debajo, y los tres botones de navegación a un lado (LG V50 y G7 en horizontal).
    @Test @Config(qualifiers = "en-w700dp-h900dp-xxhdpi") fun edge700Light() = captureEdge("w700-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w700dp-h900dp-xxhdpi") fun edge700Dark() = captureEdge("w700-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w699dp-h900dp-xxhdpi") fun edge699Light() = captureEdge("w699-light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = "en-w699dp-h900dp-xxhdpi") fun edge699Dark() = captureEdge("w699-dark", ThemeMode.DARK)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun edgeButtonsLight() = captureEdge("land-buttons-light", ThemeMode.LIGHT, threeButtons = true)
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-xxhdpi") fun edgeButtonsDark() = captureEdge("land-buttons-dark", ThemeMode.DARK, threeButtons = true)
}
