package app.nimbeat.ui

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.nimbeat.R
import app.nimbeat.player.Player
import app.nimbeat.ui.components.NavItem
import app.nimbeat.ui.components.NavRail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * El diseño desde 700 dp (`@container app (min-width: 700px)`), también en un teléfono en horizontal: medidas del menú, del
 * minirreproductor, de las hojas y del aviso, y que nada quede bajo la cámara, los tres botones o el teclado.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w900dp-h800dp-mdpi", application = android.app.Application::class)
class TabletTest {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private lateinit var seeded: FidelityFixture.Seeded
    private val library get() = seeded.library
    private lateinit var player: Player
    private lateinit var ui: UiSettings
    private val inSheet = hasAnyAncestor(hasTestTag("sheet"))

    @Before fun open() {
        seeded = FidelityFixture.seed(compose.activity)
        // Como en CopiesSheetsTest: una imagen leída aquí, antes de que la pantalla pida varias a la vez.
        val png = java.io.File(compose.activity.cacheDir, "first.png")
        png.outputStream().use { android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(android.graphics.BitmapFactory.decodeFile(png.path))
        player = Player(compose.activity)
        player.showQueueForTest(runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }, 1)
        ui = UiSettings(compose.activity).apply { finishSetup(); selectLibrary(0) }
    }

    private fun app(insets: () -> Unit = { bars(status = 30) }) {
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        compose.waitForIdle(); insets()
        waitFor("el menú") { has(hasTestTag("menu")) && has(hasTestTag("miniplayer")) }
    }

    /** Lo que ocupan las barras del sistema, la cámara y el teclado, en dp. */
    private fun bars(status: Int = 0, bottom: Int = 0, right: Int = 0, cutout: Int = 0, keyboard: Int = 0) {
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, status, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, right, bottom))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(cutout, 0, 0, 0))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0).build()
            val views = ArrayDeque(listOf<View>(compose.activity.findViewById(android.R.id.content)))
            while (views.isNotEmpty()) {
                val v = views.removeFirst()
                if (v.javaClass.simpleName == "AndroidComposeView") ViewCompat.dispatchApplyWindowInsets(v, insets)
                else (v as? ViewGroup)?.let { g -> repeat(g.childCount) { views += g.getChildAt(it) } }
            }
        }
        rest()
    }

    private fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
    private fun idleMain() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun rest() = repeat(8) { compose.mainClock.advanceTimeBy(100); idleMain(); compose.waitForIdle(); Thread.sleep(10) }
    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 15_000
        while (true) {
            compose.waitForIdle(); idleMain()
            if (done()) return
            if (System.currentTimeMillis() > until) throw AssertionError("No se cumplió: $what")
            compose.mainClock.advanceTimeBy(50); Thread.sleep(10)
        }
    }
    private fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun click(m: SemanticsMatcher) {
        waitFor("tocar ${m.description}") { has(m and hasClickAction()) }
        compose.onAllNodes(m and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun click(text: String) = click(hasText(text))
    private fun tab(id: Int) = click(hasContentDescription(r(id)) and hasAnyAncestor(hasTestTag("menu")))
    /** Dónde está, en dp (la prueba corre a 1 px por dp). */
    private fun place(m: SemanticsMatcher): Rect {
        waitFor("ver ${m.description}") { has(m) }
        rest()
        return compose.onAllNodes(m)[0].fetchSemanticsNode().boundsInRoot
    }
    private fun place(tag: String) = place(hasTestTag(tag))
    private fun near(what: String, expected: Float, actual: Float) = assertEquals(what, expected, actual, 1.01f)

    @Test fun menuAndMiniPlayerMeasureWhatTheCssSays() {
        app()
        val menu = place("menu")
        near("menú, izquierda", 12f, menu.left); near("menú, arriba", 42f, menu.top)
        near("menú, ancho", 84f, menu.width); near("menú, abajo", 788f, menu.bottom)
        val item = place(hasContentDescription(r(R.string.tab_you)) and hasAnyAncestor(hasTestTag("menu")))
        near("botón, alto", 64f, item.height); near("botón, ancho (84 menos relleno y borde)", 66f, item.width)
        val mini = place("miniplayer")
        near("mini, izquierda", 108f, mini.left); near("mini, ancho", 560f, mini.width); near("mini, abajo", 788f, mini.bottom)
    }

    private fun addToQueue() {
        tab(R.string.tab_library)
        click(hasText("Canción Animal"))
        click(hasContentDescription(r(R.string.more_options_x, "(En) el séptimo día")))
        click(hasText(r(R.string.add_to_queue)) and inSheet)
    }

    @Test fun theNoticeStaysOffTheMenuAndAboveTheMiniPlayer() {
        app(); addToQueue()
        val snack = place("snack"); val menu = place("menu"); val mini = place("miniplayer")
        assertTrue("el aviso no toca el menú: $snack", snack.left >= menu.right + 12f)
        near("6 sobre el mini, como en el teléfono", mini.top - 6f, snack.bottom)
        near("4 más adentro que el mini", mini.left + 4f, snack.left); near("4 más adentro que el mini", mini.right - 4f, snack.right)
    }

    @Test @Config(qualifiers = "en-w390dp-h1600dp-mdpi") fun onThePhoneTheNoticeKeepsItsPlace() {
        app(); addToQueue()
        val snack = place("snack")
        near("izquierda", 16f, snack.left); near("derecha", 374f, snack.right); near("abajo", 1450f, snack.bottom)
    }

    @Test fun theLibraryFilterIsACornerSheet() {
        app()
        tab(R.string.tab_library)
        click(hasContentDescription(r(R.string.lib_filter_sort)))
        val sheet = place("sheet")
        near("ancho", 420f, sheet.width); near("a 16 de la derecha", 884f, sheet.right); near("a 16 de abajo", 784f, sheet.bottom)
        assertFalse("el menú sigue detrás del velo", RootModal.open)
        // Elegir algo se ve al momento en la hoja abierta y se queda al cerrarla.
        click(hasText(r(R.string.lib_offline_only)) and inSheet or (SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState) and inSheet))
        rest()
        val on = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, androidx.compose.ui.state.ToggleableState.On)
        waitFor("el interruptor encendido") { has(on and inSheet) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("cerrar la hoja") { !has(hasTestTag("sheet")) }
        waitFor("el filtro puesto") { has(hasContentDescription(r(R.string.lib_filters_on))) }
        assertTrue("Atrás solo cierra la hoja", has(hasText(r(R.string.lib_playlists))))
    }

    /**
     * Como una persona: arrastra la hoja abierta (o la página) hasta que [m] se ve entero, sin que el minirreproductor ni el menú lo
     * tapen, y lo toca con el dedo. Si no se puede llegar o el toque cae en otra cosa, la prueba falla.
     */
    private fun finger(m: SemanticsMatcher) {
        val sheet = has(hasTestTag("sheet"))
        val target = if (sheet) m and hasClickAction() and inSheet else m and hasClickAction()
        val area = if (sheet) place("sheet") else Rect(place("menu").right, 24f, place("miniplayer").right, place("miniplayer").top)
        repeat(60) {
            rest()
            compose.onAllNodes(target).fetchSemanticsNodes().map { it.boundsInRoot }.firstOrNull { b ->
                // Los nodos salen recortados por lo que los contiene: la mitad del dedo (24) tiene que caber a cada lado.
                b.height >= 24f && b.center.y >= area.top + 24f && b.center.y <= area.bottom - 12f
            }?.let { b ->
                compose.onAllNodes(isRoot())[0].performTouchInput { click(b.center) }
                rest(); return
            }
            val x = if (sheet) area.center.x else area.right - 40f
            val from = area.bottom - 20f
            compose.onAllNodes(isRoot())[0].performTouchInput {
                down(Offset(x, from)); for (k in 1..10) moveBy(Offset(0f, -9f), delayMillis = 16)
                advanceEventTime(200); up()
            }
        }
        throw AssertionError("No llego con el dedo a ${m.description}")
    }
    private fun goBack() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; rest() }
    private fun sideways() = app { bars(status = 24, bottom = 16, cutout = 30) }

    private fun filterByFinger() {
        tab(R.string.tab_library)
        waitFor("los álbumes") { has(hasText("Clics Modernos")) }
        finger(hasContentDescription(r(R.string.lib_filter_sort)))
        finger(hasText(r(R.string.quality_hires)))
        finger(hasText(r(R.string.sort_year)))
        waitFor("«Year» elegido") { has(hasText(r(R.string.sort_year)) and isSelected() and inSheet) }
        goBack()
        waitFor("cerrar la hoja") { !has(hasTestTag("sheet")) }
        // Los dos quedan como etiquetas arriba de los álbumes, y se quitan tocándolos.
        val year = hasText(r(R.string.lib_filter_by, r(R.string.sort_year)))
        waitFor("el orden puesto") { has(year) }
        finger(year)
        waitFor("quitar el orden") { !has(year) }
    }
    @Test fun theFilterAnswersToTheFinger() { app(); filterByFinger() }
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysTheFilterAnswersToTheFinger() { sideways(); filterByFinger() }

    /** En horizontal, el ⋮ de una canción que queda bajo el borde y la última opción de su menú se alcanzan y se tocan. */
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysASongMenuAnswersToTheFinger() {
        sideways()
        tab(R.string.tab_library)
        waitFor("los álbumes") { has(hasText("Clics Modernos")) }
        finger(hasText("Canción Animal"))
        waitFor("el álbum") { has(hasText("Soda Stereo")) && !has(hasContentDescription(r(R.string.lib_filter_sort))) }
        finger(hasContentDescription(r(R.string.more_options_x, "(En) el séptimo día")))
        waitFor("el menú") { has(hasText(r(R.string.play_next)) and inSheet) }
        finger(hasText(r(R.string.menu_info_copies)))
        waitFor("la información") { has(hasText("FLAC", substring = true) and inSheet) && !has(hasText(r(R.string.play_next)) and inSheet) }
    }

    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysAPlaylistIsDeletedWithTheFinger() {
        sideways()
        tab(R.string.tab_library)
        finger(hasText(r(R.string.lib_playlists)))
        waitFor("las playlists") { has(hasText("Rock nacional")) }
        finger(hasText("Rock nacional"))
        finger(hasContentDescription(r(R.string.pl_more_options)))
        finger(hasText(r(R.string.pl_delete)))
        waitFor("la pregunta") { has(hasText(r(R.string.pl_delete_x, "Rock nacional"))) }
        finger(hasText(r(R.string.pl_delete)))
        waitFor("borrarla") { runBlocking(Dispatchers.IO) { library.dao.playlists().first() }.none { it.name == "Rock nacional" } }
    }

    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysASourceIsRemovedWithTheFinger() {
        sideways()
        tab(R.string.tab_you)
        finger(hasText(r(R.string.you_sources_title), substring = true))
        finger(hasText("Dropbox") and hasAnyAncestor(hasTestTag("sources-list")))
        val remove = hasText(r(R.string.sources_remove_x, "Dropbox"))
        finger(remove)
        waitFor("la pregunta") { has(hasText(r(R.string.sources_remove_ask, "Dropbox")) and inSheet) }
        finger(remove)
        waitFor("quitarla") { runBlocking(Dispatchers.IO) { library.dao.sourceRows().first() }.none { it.kind == "DROPBOX" } }
    }

    /** Con el teclado en horizontal, el campo de la letra se ve y Guardar se alcanza desplazando (antes el campo quedaba sin alto). */
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysTheLyricsFieldIsVisibleWithTheKeyboard() {
        val song = player.current!!
        compose.setContent {
            NimbeatTheme { Box(Modifier.safeDrawingPadding()) { LyricsEditPage(library, LyricsPage.Edit(lyricsRequestOf(player, song), "One\nTwo\nThree"), {}, {}) } }
        }
        bars(status = 24, bottom = 16, cutout = 30, keyboard = 200)
        val column = SemanticsMatcher("la página") { n -> n.config.getOrElseNullable(SemanticsProperties.VerticalScrollAxisRange) { null }?.let { it.maxValue() > 0f } == true }
        compose.onAllNodes(column)[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 90f) }; rest()
        assertTrue("el campo se ve: ${place(hasSetTextAction())}", place(hasSetTextAction()).height >= 60f)
        compose.onAllNodes(column)[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 500f) }; rest()
        val save = place(hasText(r(R.string.save)) and hasClickAction())
        assertTrue("Guardar, sobre el teclado: $save", save.bottom <= 160.5f && save.height >= 44f)
    }

    /** Agregar canciones, en horizontal y con teclado: el botón de abajo ya no tapa el campo. */
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysTheAddButtonDoesNotCoverTheField() {
        val id = runBlocking(Dispatchers.IO) { library.dao.playlists().first() }.first { it.name == "Rock nacional" }.id
        compose.setContent { NimbeatTheme { Box(Modifier.statusBarsPadding()) { PlaylistAddPage(library, id) {} } } }
        bars(status = 24, bottom = 16, keyboard = 200)
        assertTrue("el campo, a la vista", place(hasSetTextAction()).bottom <= 160f)
        val list = SemanticsMatcher("la lista") { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) && it.config.contains(SemanticsActions.ScrollToIndex) }
        compose.onAllNodes(list)[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 80f) }; rest()
        val field = place(hasSetTextAction())
        val go = place(hasText(r(R.string.pl_pick_songs)))
        assertTrue("el botón va debajo del campo: $field $go", go.top >= field.bottom)
        bars(status = 24, bottom = 16)
        val fixed = place(hasText(r(R.string.pl_pick_songs)))
        assertTrue("sin teclado, fijo abajo: $fixed", fixed.bottom > 200f && fixed.bottom <= 360f)
    }

    /** Con la letra del sistema más grande, «Biblioteca» entra entera en el botón (desde 1,3 se cortaba). */
    @Test @Config(qualifiers = "es-w900dp-h800dp-mdpi") fun theMenuNamesAreNeverCut() {
        var scale by mutableStateOf(1f)
        val items = listOf(R.string.tab_home, R.string.tab_library, R.string.tab_search, R.string.tab_you).map { NavItem(r(it), LineIcons.Search) }
        compose.setContent { NimbeatTheme { CompositionLocalProvider(LocalDensity provides Density(1f, scale)) { NavRail(items, 1, {}) } } }
        for (s in listOf(1f, 1.3f, 2f)) {
            compose.runOnUiThread { scale = s }; rest()
            for (item in items) {
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                compose.onNode(hasText(item.label), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out)
                val line = out.single()
                val wide = line.multiParagraph.maxIntrinsicWidth
                assertTrue("${item.label} con letra x$s: $wide", wide <= 66.5f)
            }
        }
    }

    @Test @Config(qualifiers = "en-w699dp-h800dp-mdpi") fun justUnder700TheDesignIsThePhones() {
        app()
        val menu = place("menu")
        near("la barra va abajo", 786f, menu.bottom); near("de lado a lado", 675f, menu.width)
    }

    @Test @Config(qualifiers = "en-w700dp-h800dp-mdpi") fun at700TheMenuGoesToTheSide() {
        app()
        near("menú, ancho", 84f, place("menu").width)
        val mini = place("miniplayer")
        near("mini, izquierda", 108f, mini.left); assertTrue("el mini cabe: $mini", mini.right <= 688.5f)
    }

    /** LG V50 y G7 en horizontal: la muesca a la izquierda y los tres botones a la derecha. */
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysNothingGoesUnderTheCameraOrTheButtons() {
        app { bars(status = 24, right = 48, cutout = 30) }
        near("menú", 42f, place("menu").left)
        val title = place(hasText(r(R.string.tab_library)) and hasAnyAncestor(hasTestTag("menu")))
        assertTrue("el botón entero a la vista: $title", title.bottom <= 348f)
        val mini = place("miniplayer")
        near("mini, izquierda", 138f, mini.left); assertTrue("mini, derecha: $mini", mini.right <= 732f)
        tab(R.string.tab_library)
        click(hasContentDescription(r(R.string.lib_filter_sort)))
        val sheet = place("sheet")
        near("hoja, derecha", 780f - 48f - 16f, sheet.right); near("hoja, abajo", 344f, sheet.bottom)
        assertTrue("la hoja no pasa sobre la barra de estado: $sheet", sheet.top >= 24f)
    }

    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun sidewaysThePlayerShowsItsControls() {
        app { bars(status = 24, bottom = 16, cutout = 30) }
        click(hasTestTag("miniplayer") or hasAnyAncestor(hasTestTag("miniplayer")))
        // El botón grande de reproducir o pausar, entero y sin desplazar.
        val big = SemanticsMatcher("el botón de 72") { it.boundsInRoot.height in 70f..74f && it.boundsInRoot.width in 70f..74f && it.config.contains(SemanticsActions.OnClick) }
        val play = place(big)
        assertTrue("a la vista: $play", play.bottom <= 344f && play.right <= 780f)
        // Lo de abajo (Letra, En cola, Sonido) llega entero desplazando la columna de los controles.
        val column = SemanticsMatcher("la columna de los controles") { it.config.getOrElseNullable(SemanticsProperties.VerticalScrollAxisRange) { null }?.let { r -> r.maxValue() > 0f } == true && it.boundsInRoot.left > 380f }
        compose.onNode(column).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 500f) }; rest()
        val sound = place(hasText(r(R.string.sound)) and hasClickAction())
        assertTrue("Sonido entero: $sound", sound.bottom <= 344f && sound.height >= 44f)
        val close = place(hasContentDescription(r(R.string.close_playing)))
        assertTrue("cerrar, fuera de la cámara: $close", close.left >= 30f)
    }

    @Test @Config(qualifiers = "en-w780dp-h260dp-land-mdpi") fun aVeryLowMenuScrolls() {
        app { bars(status = 24) }
        val you = hasContentDescription(r(R.string.tab_you)) and hasAnyAncestor(hasTestTag("menu"))
        // performScrollTo no termina con StandardTestDispatcher (ver FidelityShotsTest.scrollToNode).
        compose.onNodeWithTag("menu").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 500f) }
        assertTrue("You entero: ${place(you)}", place(you).bottom <= 248f)
        tab(R.string.tab_you)
        waitFor("You abierto") { has(you and isSelected()) }
    }

    // ---------------------------------------------------------------- restos del diseño anterior

    private fun sheet(content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        val sheets = Sheets()
        compose.setContent { NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) { Box { SheetOverlay(sheets) } } } }
        sheets.show(sheet = content)
        waitFor("la hoja") { has(hasTestTag("sheet")) }
    }

    /** Una página de Ajustes en una pantalla muy alta, para que se vean todas sus filas. */
    private fun page(at: SettingsPage) {
        val nav = Navigation().apply { openSettings(at) }
        val sheets = Sheets()
        compose.setContent { NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) { Box {
            SettingsHost(library, player, ui, nav, {}, {}, SongActions({ _, _, _ -> }, {}, {}, {}, { _, _ -> }))
            SheetOverlay(sheets)
        } } } }
    }

    /** `.opt`: 52 cada opción, también las que llevan explicación. */
    @Test @Config(qualifiers = "en-w390dp-h800dp-mdpi") fun optionsMeasure52() {
        sheet { Choices(listOf(Choice("One"), Choice("Two", "With a note"), Choice("Three", "Another note"), Choice("Four")), 0) {} }
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)
        rest()
        val y = compose.onAllNodes(radio and inSheet).fetchSemanticsNodes().map { it.boundsInRoot.center.y }
        assertEquals(4, y.size)
        y.zipWithNext().forEach { (a, b) -> near("de una opción a la siguiente", 52f, b - a) }
    }

    /** Con el teclado abierto, el campo y «Save» quedan por encima. */
    private fun aboveKeyboard(button: String, keyboard: Int = 262) {
        waitFor("el campo") { has(hasSetTextAction() and inSheet) }
        val height = compose.activity.window.decorView.height
        bars(status = 30, keyboard = keyboard)
        listOf(hasSetTextAction() and inSheet, hasText(button) and hasClickAction() and inSheet).forEach {
            val at = place(it)
            assertTrue("${it.description} sobre el teclado: $at", at.bottom <= height - keyboard && at.height >= 16f)
        }
    }

    @Test @Config(qualifiers = "en-w390dp-h800dp-mdpi") fun aSourceNameLeavesRoomForTheKeyboard() {
        val row = runBlocking(Dispatchers.IO) { library.dao.sourceRows().first().first() }
        sheet { NameSheet(library, row) }
        aboveKeyboard(r(R.string.save))
    }

    @Test @Config(qualifiers = "en-w390dp-h2400dp-mdpi") fun anOutputNameLeavesRoomForTheKeyboard() {
        player.localOutputs.add(Player.LocalOutput(Player.SPEAKER, Player.LocalKind.SPEAKER, "Phone speaker", 0, true))
        page(SettingsPage.Outputs())
        click(r(R.string.out_each))
        waitFor("las salidas") { has(hasText("Phone speaker", substring = true) and hasClickAction() and inSheet) }
        click(hasText("Phone speaker", substring = true) and inSheet)
        click(hasContentDescription(r(R.string.rename)) and inSheet)
        aboveKeyboard(r(R.string.save))
    }

    @Test @Config(qualifiers = "en-w390dp-h2400dp-mdpi") fun aPresetNameLeavesRoomForTheKeyboard() {
        page(SettingsPage.Equalizer)
        click(r(R.string.eq_save_preset))
        aboveKeyboard(r(R.string.save))
    }

    @Test @Config(qualifiers = "en-w390dp-h2400dp-mdpi") fun theFanartKeyLeavesRoomForTheKeyboard() {
        library.artistWebEnabled = true
        page(SettingsPage.Library)
        click(hasText(r(R.string.lib_fanart_key)))
        aboveKeyboard(r(R.string.save))
    }

    /** El chip de calidad del catálogo en Search dice la elegida y abre su hoja. */
    @Test @Config(qualifiers = "en-w390dp-h800dp-mdpi") fun theCatalogueQualityChipOpensItsSheet() {
        library.tidal.catalogQuality = ""
        val sheets = Sheets()
        compose.setContent { NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) { Box { TidalQualityChip(library); SheetOverlay(sheets) } } } }
        val chip = hasText("Tidal · " + r(R.string.cr_by_network))
        near("alto del chip", 40f, place(chip).height)
        click(chip)
        click(hasText(r(R.string.cr_cd)) and inSheet)
        waitFor("cerrar la hoja") { !has(hasTestTag("sheet")) }
        assertFalse(has(chip)); assertTrue(library.tidal.catalogQuality.isNotEmpty())
        library.tidal.catalogQuality = ""
    }
}
