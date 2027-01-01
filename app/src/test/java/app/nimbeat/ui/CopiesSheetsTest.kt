package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.nimbeat.R
import app.nimbeat.library.CopyMode
import app.nimbeat.library.DownloadQuality
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.playlists.Candidate
import app.nimbeat.library.playlists.LinkReader
import app.nimbeat.library.playlists.PlaylistLinks
import app.nimbeat.player.Player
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Copias, descargas y playlists (paso 13): descargar con su calidad, las reglas con «Apply», otra copia en la cola, editar,
 * agregar, actualizar y vincular, y una carpeta. Con los datos de muestra del prototipo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h800dp-xxhdpi", application = android.app.Application::class)
class CopiesSheetsTest {
    // Ver AppScreensTest: con este despachador las corrutinas de la pantalla vuelven al hilo principal.
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private lateinit var seeded: FidelityFixture.Seeded
    private val library get() = seeded.library
    private val dao get() = library.dao
    private lateinit var player: Player
    private val inSheet = hasAnyAncestor(hasTestTag("sheet"))
    private val more by lazy { r(R.string.pl_more_options) }

    @Before fun open() {
        seeded = FidelityFixture.seed(compose.activity)
        // Robolectric prepara su código nativo con la primera imagen que se lee, y se cae si dos hilos la leen a la vez
        // («Class not found: java/nio/…»): se lee una aquí, antes de que la pantalla pida varias.
        val png = java.io.File(compose.activity.cacheDir, "first.png")
        png.outputStream().use { android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(android.graphics.BitmapFactory.decodeFile(png.path))
        player = Player(compose.activity)
        player.showQueueForTest(runBlocking { library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }, 1)
        val ui = UiSettings(compose.activity).apply { finishSetup(); selectLibrary(0) }
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        click(hasContentDescription(r(R.string.tab_library)) or hasText(r(R.string.tab_library)))
        seen(thousands(seeded.own))
    }

    private fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun idleMain() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun waitFor(what: String = "", done: () -> Boolean) {
        val until = System.currentTimeMillis() + 15_000
        while (true) {
            compose.waitForIdle(); idleMain()
            if (done()) return
            if (System.currentTimeMillis() > until) throw AssertionError("No se cumplió: $what")
            compose.mainClock.advanceTimeBy(50); Thread.sleep(10)
        }
    }
    private fun nodes(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes()
    private fun has(m: SemanticsMatcher) = nodes(m).isNotEmpty()
    private fun has(text: String) = has(hasText(text, substring = true))
    private fun seen(text: String) = waitFor("ver «$text»") { has(text) }
    private fun click(m: SemanticsMatcher) {
        waitFor("tocar ${m.description}") { has(m and hasClickAction()) }
        compose.onAllNodes(m and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun click(text: String) = click(hasText(text))
    private fun click(text: Int) = click(r(text))
    private fun pick(text: String) = click(hasText(text) and inSheet)
    private fun pick(text: Int) = pick(r(text))
    private fun press(description: String) = click(hasContentDescription(description))
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun sheetGone() = waitFor("cerrar la hoja") { !has(hasTestTag("sheet")) }
    private fun loading() = waitFor("filas grises") { has(hasContentDescription(r(R.string.loading))) }
    private fun loaded() = waitFor("terminar de cargar") { !has(hasContentDescription(r(R.string.loading))) }
    private fun type(text: String) { compose.onNode(hasSetTextAction()).performTextReplacement(text); compose.waitForIdle() }
    private fun text(i: Int) = compose.onAllNodes(hasSetTextAction())[i].fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun write(i: Int, text: String) { compose.onAllNodes(hasSetTextAction())[i].performTextReplacement(text); compose.waitForIdle() }
    /** Mientras corre [block], ni la base ni los archivos responden: lo que se abre se queda cargando. */
    private fun held(block: () -> Unit) {
        val free = CountDownLatch(1)
        repeat(8) { library.db.queryExecutor.execute { free.await(60, TimeUnit.SECONDS) } }
        repeat(64) { Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable { free.await(60, TimeUnit.SECONDS) }) }
        try { block() } finally { free.countDown() }
    }
    /** Deja correr un rato lo que espera un cuadro, para lo que NO tiene que aparecer. */
    private fun rest() = repeat(8) { compose.mainClock.advanceTimeBy(100); idleMain(); compose.waitForIdle(); Thread.sleep(10) }

    private fun playlist(name: String): Long {
        click(R.string.lib_playlists)
        waitFor("la playlist $name") { has(hasText(name) and hasClickAction()) }
        click(name)
        waitFor { has(hasContentDescription(more)) }
        return io { dao.playlists().first().first { it.name == name }.id }
    }
    private fun option(id: Int) { press(more); pick(id) }
    private fun items(id: Long) = io { dao.playlistItemEntities(id) }

    // ---------------------------------------------------------------- 6: descargar

    @Test fun downloadingAPlaylistRemembersItsQuality() {
        val id = playlist("Rock nacional")
        waitFor("saber qué copias hay") { has(hasContentDescription(r(R.string.pl_quality_x, "").trim(), substring = true)) }
        press(more)
        val download = compose.onNode(hasText(r(R.string.download)) and hasClickAction() and inSheet)
        held {
            pick(R.string.pl_download)
            seen(r(R.string.dl_calculating))
            download.assertIsNotEnabled()
            pick(DownloadQuality.LOW.uiLabel)   // se puede elegir antes de saber los tamaños
        }
        seen("≈ ")
        download.assertIsEnabled()
        back(); sheetGone()
        assertEquals("cerrar no recuerda nada", null, io { library.playlistDownloadQuality(id) })
        option(R.string.pl_download); seen("≈ "); pick(DownloadQuality.LOW.uiLabel); pick(R.string.download)
        sheetGone()
        waitFor("recordar la calidad") { io { library.playlistDownloadQuality(id) } == DownloadQuality.LOW }
        assertEquals("la general no cambia", DownloadQuality.MAX, library.downloadQuality)
        rest()   // que la página se entere del cambio
        option(R.string.pl_download)
        compose.onNode(hasText(DownloadQuality.LOW.uiLabel) and hasClickAction() and inSheet).assertIsSelected()
    }

    @Test fun theSwitchAlsoConvertsWhatIsDownloaded() {
        val dropbox = seeded.sources.getValue("dropbox")
        val dir = java.io.File(compose.activity.cacheDir, "copies").apply { mkdirs() }
        io {
            seeded.tracks.getValue("animal").forEach { t ->
                val i = dao.instancesOf(t).first { it.sourceId == dropbox }
                val f = java.io.File(dir, "${i.id}").apply { writeBytes(ByteArray(10)) }
                dao.insertOffline(app.nimbeat.library.db.OfflineEntity(i.id, f.path, i.rev, 10, 0, quality = "max"))
            }
        }
        click(R.string.albums_title); seen("Clics Modernos")
        compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(10); compose.waitForIdle()
        click("Canción Animal"); press(r(R.string.more_options_x, "Canción Animal"))
        pick(R.string.lib_download_album)
        val download = compose.onNode(hasText(r(R.string.download)) and hasClickAction() and inSheet)
        seen(r(R.string.dl_nothing_left)); download.assertIsNotEnabled()
        assertFalse("en su misma calidad no hay nada que pasar", has(isToggleable() and inSheet))
        pick(DownloadQuality.LOW.uiLabel)
        waitFor { has(isToggleable() and inSheet) }
        download.assertIsNotEnabled()
        click(isToggleable() and inSheet)
        compose.onNode(isToggleable() and inSheet).assertIsOn()
        download.assertIsEnabled()
    }

    // ---------------------------------------------------------------- 7 y 8: las reglas y otra copia

    @Test fun aPlaylistRuleChangesOnlyWithApply() {
        val id = playlist("Rock nacional")
        val nas = seeded.sources.getValue("nas")
        option(R.string.pl_rule_title); pick(R.string.cr_one_source_first); pick("NAS")
        back(); sheetGone()
        assertEquals(CopyMode.SETTINGS, io { library.playlistPolicy(id) }.mode)
        option(R.string.pl_rule_title)
        compose.onNode(hasText(CopyMode.SETTINGS.uiLabel) and hasClickAction() and inSheet).assertIsSelected()
        pick(R.string.cr_one_source_first); pick("NAS"); pick(R.string.cr_apply)
        sheetGone()
        waitFor("guardar la regla") { io { library.playlistPolicy(id) }.let { it.mode == CopyMode.ORDER && it.order == listOf(nas) } }
    }

    private fun openQueue() {
        waitFor { has(hasTestTag("miniplayer")) }
        waitFor("abrir Reproduciendo") {
            val open = has(hasContentDescription(r(R.string.close_playing)))
            if (!open) compose.onAllNodes(hasTestTag("miniplayer"))[0].performTouchInput { down(center.copy(x = width * .2f)); up() }
            open
        }
        click(R.string.panel_queue); seen("Té para tres")
    }

    @Test fun theQueueOrderChangesOnlyWithApply() {
        openQueue()
        fun open() { press(r(R.string.more_options_x, "Un millón de años luz")); pick(R.string.cr_queue_quality); pick(CopyMode.ORDER.uiLabel); waitFor { has(hasText("Dropbox") and inSheet) } }
        open(); press(r(R.string.cr_move_down, "Dropbox"))
        back(); sheetGone()
        assertEquals(CopyMode.SETTINGS, player.queueMode)
        open()
        compose.onNode(hasContentDescription(r(R.string.cr_move_up, "Dropbox")) and hasClickAction()).assertIsNotEnabled()   // lo de antes no quedó
        press(r(R.string.cr_move_down, "Dropbox"))
        assertFalse("apagado de entrada", nodes(isToggleable() and inSheet).single().config[SemanticsProperties.ToggleableState] == androidx.compose.ui.state.ToggleableState.On)
        pick(R.string.cr_apply); sheetGone()
        assertEquals(CopyMode.ORDER, player.queueMode)
        assertEquals(listOf("nas", "dropbox").map { seeded.sources.getValue(it) }, player.queueOrder.take(2))
        assertEquals(5, player.queueOrder.size)
    }

    @Test fun pickingACopyChangesOnlyThatSong() {
        openQueue()
        val other = r(R.string.queue_pick_copy, "Té para tres")
        repeat(2) { if (!has(other)) { compose.onAllNodes(hasText("Té para tres") and hasClickAction())[0].performTouchInput { longClick() }; rest() } }
        held { pick(other); loading(); assertFalse(has(r(R.string.lib_no_copy_plays))) }
        seen("NAS")
        assertFalse("la que suena no se toca", has(hasText(r(R.string.cr_plays)) and hasClickAction() and inSheet))
        click(SemanticsMatcher("usar la del NAS") { it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == r(R.string.cr_use_copy, "NAS") })
        sheetGone()
        waitFor("cambiar la copia") { player.queue[2].info?.copy?.sourceKind == SourceKind.SMB }
        assertEquals(1, player.queue.count { it.info?.copy?.sourceKind == SourceKind.SMB })
    }

    // ---------------------------------------------------------------- 12: editar

    @Test fun editingRemovesWithUndoAndBackSaves() {
        val id = playlist("Rock nacional")
        val before = items(id)
        option(R.string.pl_edit)
        seen("Los dinosaurios")
        assertEquals("Rock nacional", text(0)); assertEquals("Sundays, loud", text(1))
        press(r(R.string.remove_x, "Los dinosaurios"))
        seen(r(R.string.pl_removed_x, "Los dinosaurios"))
        waitFor("quitarla") { items(id).size == before.size - 1 }
        click(R.string.undo)
        waitFor("devolverla a su lugar") { items(id).map { it.title } == before.map { it.title } }
        // Lo escrito sigue ahí al volver de «Add songs», y Atrás lo guarda.
        write(0, "Rock para manejar"); write(1, "De noche")
        click(R.string.pl_add_songs); seen(r(R.string.pl_pick_songs)); back()
        seen(r(R.string.pl_edit_title)); waitFor { has(hasSetTextAction()) }
        assertEquals("Rock para manejar", text(0)); assertEquals("De noche", text(1))
        back()
        waitFor("guardar") { io { dao.playlists().first() }.first { it.id == id }.let { it.name == "Rock para manejar" && it.description == "De noche" } }
        seen("Rock para manejar")
        option(R.string.pl_edit); waitFor { has(hasSetTextAction()) }
        write(0, "Otra vez"); click(R.string.done)
        waitFor("guardar con «Done»") { io { dao.playlists().first() }.first { it.id == id }.name == "Otra vez" }
    }

    // ---------------------------------------------------------------- 13: agregar

    @Test fun addingSeveralSongsAndAnAlbumTogether() {
        io { library.playlists.create("Para el auto", seeded.tracks.getValue("kob")) }
        val id = playlist("Para el auto")
        val before = items(id).size
        option(R.string.pl_edit)
        waitFor { has(hasText(r(R.string.pl_add_songs)) and hasClickAction()) }
        held {
            click(R.string.pl_add_songs)
            loading(); rest()
            assertFalse("mientras lee no dice que no hay nada", has(r(R.string.no_results)))
        }
        loaded()
        type("persiana"); seen(r(R.string.no_results))
        type("animal"); click("Té para tres"); click("De música ligera")
        assertTrue(has(r(R.string.pl_add_x, compose.activity.resources.getQuantityString(R.plurals.songs, 2, "2"))))
        type(""); click(R.string.albums_title); click("Artaud")
        val artaud = seeded.tracks.getValue("artaud")
        val total = 2 + artaud.size
        val button = r(R.string.pl_add_x, compose.activity.resources.getQuantityString(R.plurals.songs, total, "$total"))
        seen(button)
        click(R.string.songs_title); type("animal")
        waitFor { has(hasText("Té para tres") and isToggleable()) }
        compose.onAllNodes(hasText("Té para tres") and isToggleable())[0].assertIsOn()   // lo elegido sigue al cambiar de pestaña y de búsqueda
        // Salir con Atrás no agrega nada y la próxima vez se empieza de nuevo.
        back(); seen(r(R.string.pl_edit_title))
        assertEquals(before, items(id).size)
        waitFor { has(hasText(r(R.string.pl_add_songs)) and hasClickAction()) }
        click(R.string.pl_add_songs); seen(r(R.string.pl_pick_songs)); assertEquals("", text(0))
        type("animal"); click("Té para tres"); click(R.string.albums_title); type(""); click("Artaud")
        click(r(R.string.pl_add_x, compose.activity.resources.getQuantityString(R.plurals.songs, total - 1, "${total - 1}")))
        waitFor("agregarlas") { items(id).size == before + total - 1 }
        // Las que ya están no se pueden volver a elegir.
        waitFor { has(hasText(r(R.string.pl_add_songs)) and hasClickAction()) }
        click(R.string.pl_add_songs); seen(r(R.string.pl_pick_songs)); type("animal"); seen(r(R.string.pl_already_in))
        compose.onAllNodes(hasText("Té para tres") and isToggleable())[0].assertIsNotEnabled()
    }

    // ---------------------------------------------------------------- 14: actualizar

    private class Reader : LinkReader(okhttp3.OkHttpClient(), "test") {
        var page: PlaylistLinks.Page? = null
        override suspend fun read(link: PlaylistLinks.Link) = page ?: throw PlaylistLinks.LinkException("404")
    }

    @Test fun updatingRemovesAllChosenOrNone() {
        val id = io { dao.playlists().first().first { it.name == "Domingo" }.id }
        val reader = Reader()
        library.playlists.javaClass.getDeclaredField("reader").apply { isAccessible = true }.set(library.playlists, reader)
        io { library.db.openHelper.writableDatabase.execSQL("UPDATE playlists SET originRef = 'https://open.spotify.com/playlist/37i9dQZF1DWXRqgorJj26U' WHERE id = $id") }
        library.db.invalidationTracker.refreshVersionsAsync()
        val old = items(id).filter { !it.userAdded }
        val gone = old.take(3)
        reader.page = PlaylistLinks.Page("Domingo", old.drop(3).map { Candidate(it.title, it.artist, it.album) } + Candidate("Fuerza natural", "Gustavo Cerati"))
        playlist("Domingo")
        fun open() { press(r(R.string.pl_update_from_link)); seen("Fuerza natural") }
        open()
        seen(r(R.string.pl_apply_x, 1, 3))   // de entrada, todas
        assertFalse("con «All» no se eligen", has(isToggleable()))
        click(R.string.none_f); seen(r(R.string.pl_apply_x, 1, 0))
        click(R.string.choose); seen(r(R.string.pl_apply_x, 1, 3))
        click(hasText(gone[1].title) and isToggleable())
        seen(r(R.string.pl_apply_x, 1, 2))
        // Atrás no aplica nada, y al volver a entrar está como al principio.
        back(); assertTrue(items(id).map { it.id }.containsAll(gone.map { it.id }))
        open(); seen(r(R.string.pl_apply_x, 1, 3))
        click(R.string.choose); click(hasText(gone[1].title) and isToggleable())
        click(r(R.string.pl_apply_x, 1, 2))
        waitFor("aplicar") { items(id).any { it.title == "Fuerza natural" } }
        val now = items(id).map { it.id }.toSet()
        assertEquals(listOf(false, true, false), gone.map { it.id in now })
    }

    // ---------------------------------------------------------------- 15: vincular

    @Test fun tappingAResultLinksTheMissingSong() {
        val id = playlist("Domingo")
        val missing = items(id).first { it.title == "Missing song 1" }
        click(R.string.pl_review)
        press(r(R.string.more_options_x, missing.title))
        held {
            pick(R.string.pl_search_library_ellipsis)
            loading(); rest()
            assertFalse("mientras busca no dice que no hay nada", has(r(R.string.no_results)))
        }
        seen(r(R.string.pl_not_in_library_lower))
        seen(r(R.string.no_results))
        assertEquals("sin nada con el artista, prueba solo con el título", missing.title, text(0))
        type("bocanada"); seen("Tabú")
        click(SemanticsMatcher("vincular con Tabú") { it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == r(R.string.pl_link_with, "Tabú") })
        sheetGone()
        val tabu = io { dao.track(seeded.tracks.getValue("bocanada").first { t -> dao.track(t)!!.title == "Tabú" })!! }
        waitFor("vincularla") { items(id).first { it.id == missing.id }.matchKey == tabu.matchKey }
        assertEquals("sigue en su lugar", missing.position, items(id).first { it.id == missing.id }.position)
    }

    // ---------------------------------------------------------------- 16: una carpeta

    @Test fun aFolderWithThousandsOfSongsStaysLazy() {
        click(R.string.lib_folders)
        click(hasText("Dropbox") and hasText("/Music", substring = true))
        seen("zzz Archive")
        held { click("zzz Archive"); loading(); rest(); assertFalse("mientras lee no dice que está vacía", has(r(R.string.lib_empty_folder))) }
        click(hasText("Archive") and hasText("files", substring = true))
        seen("zzz Archive 0001")
        val songs = hasText("zzz Archive ", substring = true) and hasClickAction()
        assertTrue("solo las que caben", nodes(songs).size in 5..40)
        val list = compose.onAllNodes(hasScrollToIndexAction())
        list[0].performScrollToIndex(1000); compose.waitForIdle(); rest()
        assertTrue(nodes(songs).size in 5..40)
        assertFalse(has("zzz Archive 0001"))
        back(); back(); seen("Personal account")
    }
}
