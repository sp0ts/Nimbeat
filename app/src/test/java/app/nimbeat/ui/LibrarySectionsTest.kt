package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import app.nimbeat.R
import app.nimbeat.library.db.PlaylistEntity
import app.nimbeat.library.db.PlaylistOrigin
import app.nimbeat.library.tidal.TidalLoad
import app.nimbeat.library.tidal.TidalState
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La Biblioteca en dos partes, Mi música y Streaming (D-349), con los datos de [FidelityFixture]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w390dp-h800dp-xxhdpi", application = android.app.Application::class)
class LibrarySectionsTest {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private lateinit var seeded: FidelityFixture.Seeded
    private lateinit var ui: UiSettings
    private val dao get() = seeded.library.dao
    private val mine by lazy { r(R.string.lib_section_mine) }
    private val streaming by lazy { r(R.string.lib_section_streaming) }

    @Before fun prepare() {
        // Ver CopiesSheetsTest: la primera imagen se lee aquí, antes de que la pantalla pida varias a la vez.
        val png = java.io.File(compose.activity.cacheDir, "first.png")
        png.outputStream().use { android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(android.graphics.BitmapFactory.decodeFile(png.path))
        seeded = FidelityFixture.seed(compose.activity)
        ui = UiSettings(compose.activity).apply { finishSetup(); selectLibrary(0) }
    }

    private fun r(id: Int, vararg args: Any) = if (args.isEmpty()) compose.activity.getString(id) else compose.activity.getString(id, *args)
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun idle() { compose.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun has(text: String) = has(hasText(text, substring = true))
    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 15_000
        while (true) {
            idle()
            if (done()) return
            check(System.currentTimeMillis() < until) { "No llegó: $what" }
            compose.mainClock.advanceTimeBy(100); Thread.sleep(20)
        }
    }
    private fun seen(text: String) = waitFor(text) { has(text) }
    private fun gone(text: String) = waitFor("sin $text") { !has(text) }
    private fun tap(m: SemanticsMatcher) {
        waitFor("${m.description}") { has(m and hasClickAction()) }
        compose.onAllNodes(m and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); idle()
    }
    private fun tap(text: String) = tap(hasText(text))
    /** Baja por la lista hasta que aparezca (ver ToolsPagesTest: performScrollToNode no termina con este despachador). */
    private fun reach(m: SemanticsMatcher, step: Int = 1) = waitFor("llegar a ${m.description}") {
        var i = 0
        while (!has(m) && runCatching { compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(i); i += step }.isSuccess) compose.waitForIdle()
        has(m)
    }
    private fun selected(text: String) = waitFor("$text elegido") { has(hasText(text) and isSelected()) }
    private fun app(tab: Int = R.string.tab_library) {
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(seeded.library, player, ui, onCopy = {}, onShare = {}) } }
        tap(hasContentDescription(r(tab)) or hasText(r(tab)))
    }
    @Suppress("UNCHECKED_CAST")
    private val tidal get() = seeded.library.tidal.state as MutableStateFlow<TidalState>
    private fun deleteSource(key: String) = io { dao.deleteSource(seeded.sources.getValue(key)); dao.deleteOrphanTracks(); dao.deleteOrphanAlbums() }

    @Test fun eachPartShowsOnlyItsMusic() {
        app()
        selected(mine)
        seen(thousands(seeded.own)); seen("4 fuentes")
        assertFalse("Tidal no es una fuente de Mi música", has(hasText("Tidal") and hasClickAction()))
        assertTrue(has(r(R.string.lib_folders))); assertFalse(has(r(R.string.lib_tab_catalog)))

        tap(streaming); selected(streaming)
        seen("410 canciones en Tidal")
        assertTrue(has(r(R.string.lib_tab_catalog))); assertFalse(has(r(R.string.lib_folders)))
        assertFalse("sin las fuentes propias", has(hasText("Dropbox", substring = true)))
        gone("Clics Modernos")   // solo está en lo propio
        tap(r(R.string.lib_songs))
        reach(hasText(r(R.string.lib_also_mine), substring = true), step = 6)   // Rumours, por ejemplo, está también en Dropbox

        tap(mine); selected(mine); seen(thousands(seeded.own))
    }

    @Test fun withOnlyTidalItOpensInStreamingAndMineInvitesToAddASource() {
        for (key in listOf("dropbox", "nas", "phone", "jellyfin")) deleteSource(key)
        app()
        selected(streaming); seen("410 canciones en Tidal")
        tap(mine); selected(mine)
        seen(r(R.string.lib_own_empty_title)); assertTrue(has(hasText(r(R.string.home_add_source)) and hasClickAction()))
    }

    @Test fun withoutAnAccountStreamingInvitesToConnect() {
        deleteSource("tidal")
        app()
        selected(mine); tap(streaming)
        seen(r(R.string.td_connect_title)); assertTrue(has(hasText(r(R.string.ts_connect_tidal)) and hasClickAction()))
    }

    @Test fun theFirstLoadShowsItsStagesAndThePause() {
        app(); tap(streaming); seen("410 canciones en Tidal")
        tidal.value = tidal.value.copy(syncing = true, load = TidalLoad(TidalLoad.Stage.SONGS, 300, 5012))
        seen(r(R.string.td_load_title)); seen(r(R.string.td_load_n_of, "300", thousands(5012)))
        seen(r(R.string.td_load_subtitle, "410", thousands(5012)))
        tidal.value = tidal.value.copy(load = TidalLoad(TidalLoad.Stage.ALBUMS, 340, 2500, mapOf(TidalLoad.Stage.SONGS to 5012)))
        gone(r(R.string.td_load_title)); seen("340 de ")
        tap(r(R.string.td_load_doing_albums))
        seen(r(R.string.td_load_title)); seen(thousands(5012))
        tidal.value = tidal.value.copy(syncing = false, load = tidal.value.load!!.copy(paused = true))
        seen(r(R.string.td_paused_title)); gone(r(R.string.td_load_title))
        tap(mine); gone(r(R.string.td_paused_title))
        tap(streaming); tidal.value = tidal.value.copy(load = null)
        gone(r(R.string.td_paused_title))
    }

    @Test fun playlistsGoWhereTheyComeFrom() {
        io {
            dao.insertPlaylist(PlaylistEntity(name = "Hecha aquí", origin = PlaylistOrigin.NIMBEAT, createdAt = 1, updatedAt = 1))
            dao.insertPlaylist(PlaylistEntity(name = "De mi cuenta", origin = PlaylistOrigin.TIDAL_SYNC, originRef = "u1", createdAt = 1, updatedAt = 1))
        }
        app(); tap(r(R.string.lib_playlists))
        seen("Hecha aquí"); assertFalse(has("De mi cuenta")); assertTrue(has(r(R.string.new_playlist)))
        tap(streaming)
        seen("De mi cuenta"); gone("Hecha aquí"); assertFalse(has(r(R.string.new_playlist)))
    }

    @Test fun searchingEverythingGroupsByPart() {
        app(R.string.tab_search)
        seen(streaming)
        compose.onNode(hasSetTextAction()).performTextReplacement("dreams"); idle()
        compose.onNode(hasSetTextAction()).performTextReplacement("a"); idle()
        seen(r(R.string.see_all_n, 0).substringBefore("0"))
        reach(hasText(r(R.string.search_saved_tidal)))
        seen(r(R.string.search_saved_tidal))
    }

    @Test fun homeCountsBothPartsAndAddsOnlyOwnMusic() {
        app(R.string.tab_home)
        seen("${thousands(seeded.own)} en Mi música · 410 en Streaming")
        reach(hasText(r(R.string.home_added_own)))
    }
}
