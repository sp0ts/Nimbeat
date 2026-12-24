package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.MemoryCredentials
import app.nimbeat.library.db.SourceEntity
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.dropbox.DropboxAccount
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.tidal.TidalKeys
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Conectar fuentes en hojas (paso 13): qué se recuerda al cerrarlas, qué se cancela y el botón fijo de elegir carpeta. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h800dp-xxhdpi", application = android.app.Application::class)
class ConnectSheetsTest {
    // Ver AppScreensTest: con este despachador las corrutinas de la pantalla vuelven al hilo principal.
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private val both = TidalKeys("d", "ds", "p", "ps")
    private lateinit var library: Library
    private lateinit var net: FakeNet
    private val inSheet = hasAnyAncestor(hasTestTag("sheet"))

    private fun library(keys: TidalKeys = TidalKeys("", "", "", "")) = Library(compose.activity, "clave", MemoryCredentials(), tidalKeys = keys).also {
        library = it; net = FakeNet(it)
        runBlocking(Dispatchers.IO) { it.dao.insertSource(SourceEntity(kind = SourceKind.LOCAL, name = "Phone", root = "content://x/primary:Music", account = "")) }
    }

    /** La app entera, en Fuentes. */
    private fun openSources() {
        val ui = UiSettings(compose.activity).apply { finishSetup() }
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        click(hasContentDescription(r(R.string.tab_you)) or hasText(r(R.string.tab_you)))
        click(hasText(r(R.string.you_sources_title)))
        waitFor { has(hasTestTag("sources-list")) }
    }

    private fun r(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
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
    private fun seen(text: String) = waitFor("ver «$text»") { has(hasText(text, substring = true)) }
    private fun click(m: SemanticsMatcher) {
        waitFor("tocar ${m.description}") { has(m and hasClickAction()) }
        compose.onAllNodes(m and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun tap(text: Int) = click(hasText(r(text)) and inSheet)
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun field(label: Int) = compose.onNode(hasContentDescription(r(label)) and hasSetTextAction())
    private fun write(label: Int, text: String) { field(label).performTextReplacement(text); compose.waitForIdle() }
    private fun text(label: Int) = field(label).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun sheetGone() = waitFor("cerrar la hoja") { !has(hasTestTag("sheet")) }
    private fun add(row: Int) { click(hasContentDescription(r(R.string.sources_add))); tap(row) }
    private fun sources() = runBlocking(Dispatchers.IO) { library.dao.sources() }

    @Test fun serverSheetRemembersAllButThePassword() {
        library(); net.navidrome("music.home:4533", "right")
        openSources()
        add(R.string.sources_add_server)
        val connect = compose.onNode(hasText(r(R.string.srv_connect)) and hasClickAction() and inSheet)
        connect.assertIsNotEnabled()
        write(R.string.srv_address, "http://music.home:4533"); write(R.string.srv_user, "listener"); write(R.string.srv_password, "wrong")
        connect.assertIsEnabled()
        tap(R.string.srv_connect)
        seen("Invalid user or password")
        assertEquals("la clave sigue mientras la hoja está abierta", 5, text(R.string.srv_password).length)
        back(); sheetGone()
        add(R.string.sources_add_server)
        assertEquals("http://music.home:4533", text(R.string.srv_address))
        assertEquals("listener", text(R.string.srv_user))
        assertEquals("", text(R.string.srv_password))
        // «Test» dice qué encontró y no guarda nada.
        write(R.string.srv_password, "right")
        tap(R.string.srv_test)
        seen(r(R.string.srv_works, "Navidrome 0.54"))
        assertEquals(1, sources().size)
        // La tecla del teclado conecta; conectado, no queda nada escrito para la próxima.
        field(R.string.srv_password).performImeAction()
        sheetGone()
        waitFor("guardar el servidor") { sources().any { it.kind == SourceKind.SUBSONIC && it.account == "listener" } }
        add(R.string.sources_add_server)
        assertEquals("", text(R.string.srv_address)); assertEquals("", text(R.string.srv_user)); assertEquals("", text(R.string.srv_password))
    }

    /** Lo que se guarda por si Android vuelve a crear la pantalla no lleva la clave, tampoco la que venga en la dirección. */
    @Test fun draftsNeverHoldAPassword() {
        val drafts = ConnectDrafts()
        drafts["a"] = ConnectDrafts.Draft(SourceKind.WEBDAV, "https://ana:secreta@nube.casa/dav/ana@casa/Music", "ana")
        drafts["b"] = ConnectDrafts.Draft(SourceKind.SMB, "\\\\ana:secreta@nas\\music", "")
        drafts["c"] = ConnectDrafts.Draft(SourceKind.SFTP, "sftp://nas/home/ana@casa", "ana")
        val saved = with(ConnectDrafts.Saver) { SaverScope { true }.save(drafts) }!!
        assertFalse(saved.toString(), "secreta" in saved.toString())
        val back = ConnectDrafts.Saver.restore(saved)!!
        assertEquals("https://nube.casa/dav/ana@casa/Music", back["a"]!!.address)
        assertEquals("\\\\nas\\music", back["b"]!!.address)
        assertEquals(ConnectDrafts.Draft(SourceKind.SFTP, "sftp://nas/home/ana@casa", "ana"), back["c"])
    }

    @Test fun reconnectAsksOnlyForThePassword() {
        library()
        runBlocking(Dispatchers.IO) {
            library.dao.insertSource(SourceEntity(kind = SourceKind.SUBSONIC, name = "Casa", root = "http://music.home:4533", account = "listener", lastError = "Usuario o clave no válidos"))
        }
        openSources()
        click(hasText(r(R.string.reconnect)))
        seen(r(R.string.srv_reconnect_x, "Casa"))
        assertEquals("http://music.home:4533", text(R.string.srv_address)); assertEquals("listener", text(R.string.srv_user)); assertEquals("", text(R.string.srv_password))
        assertFalse("no se elige el tipo", has(hasText("Jellyfin") and inSheet))
    }

    /** Cerrar mientras conecta: no queda nada esperando ni aparece el error después. */
    @Test fun closingWhileTestingStopsWaiting() {
        library(); net.navidrome("music.home:4533", "right"); net.hold = setOf("rest/ping")
        openSources()
        add(R.string.sources_add_server)
        write(R.string.srv_address, "http://music.home:4533"); write(R.string.srv_user, "listener"); write(R.string.srv_password, "wrong")
        tap(R.string.srv_test)
        seen(r(R.string.srv_testing))
        back(); sheetGone()
        net.hold = emptySet()
        add(R.string.sources_add_server)
        repeat(10) { compose.mainClock.advanceTimeBy(100); idleMain(); compose.waitForIdle(); Thread.sleep(10) }
        assertFalse(has(hasText("Invalid user or password"))); assertFalse(has(hasText(r(R.string.srv_testing))))
    }

    @Test fun networkFolderPicksWithTheButtonAlwaysInView() {
        library()
        val names = (1..80).map { "Folder %02d".format(it) }
        net.webdav("https://nas.home/music", names, songs = 12)
        net.webdav("https://nas.home/music/Folder%2080", emptyList(), songs = 3)
        openSources()
        add(R.string.network_folder)
        write(R.string.srv_address, "https://nas.home/music"); write(R.string.net_user_domain, "listener"); write(R.string.srv_password, "clave")
        tap(R.string.net_test_pick)
        val use = compose.onNode(hasText(r(R.string.net_use_folder)) and hasClickAction() and inSheet)
        waitFor { has(hasText("Folder 01")) }
        use.assertIsDisplayed(); use.assertIsEnabled()
        val place = use.getBoundsInRoot()
        compose.onNodeWithTag("sheet-list").performScrollToIndex(80)
        compose.waitForIdle()
        use.assertIsDisplayed()
        assertEquals("el botón no se mueve al desplazar", place, use.getBoundsInRoot())
        assertTrue("queda sobre el borde de abajo", place.bottom.value > 700)
        // Entrar: mientras se lee hay filas grises (no «No subfolders») y no se puede elegir todavía.
        net.hold = setOf("Folder%2080")
        click(hasText("Folder 80"))
        seen("https://nas.home/music/Folder 80")
        assertFalse(has(hasText(r(R.string.net_no_subfolders)))); assertTrue(has(hasContentDescription(r(R.string.net_reading))))
        use.assertIsNotEnabled()
        net.hold = emptySet()
        seen(r(R.string.net_no_subfolders))
        // Atrás vuelve al formulario con todo escrito, también la clave: la hoja sigue abierta.
        back()
        assertEquals("https://nas.home/music", text(R.string.srv_address)); assertEquals(5, text(R.string.srv_password).length)
        // Cerrada y abierta otra vez, todo menos la clave.
        back(); sheetGone()
        add(R.string.network_folder)
        assertEquals("https://nas.home/music", text(R.string.srv_address)); assertEquals("listener", text(R.string.srv_user)); assertEquals("", text(R.string.srv_password))
        write(R.string.srv_password, "clave")
        tap(R.string.net_test_pick)
        click(hasContentDescription(r(R.string.folder_up)).not() and hasText("Folder 01"))
        waitFor { has(hasContentDescription(r(R.string.folder_up)) and hasClickAction()) }
        click(hasContentDescription(r(R.string.folder_up)))
        waitFor { has(hasText("Folder 01")) }
        tap(R.string.net_use_folder)
        sheetGone()
        waitFor("guardar la carpeta") { sources().any { it.kind == SourceKind.WEBDAV && it.root == "https://nas.home/music" } }
    }

    @Test fun tidalAsksWebOrCode() {
        library(both)
        net.on("device_authorization", """{"deviceCode":"dc","userCode":"ABCDE","verificationUri":"link.tidal.com","verificationUriComplete":"link.tidal.com/ABCDE","expiresIn":300,"interval":2}""")
        net.on("oauth2/token", """{"error":"authorization_pending"}""", 400)
        openSources()
        click(hasContentDescription(r(R.string.sources_add))); click(hasText("Tidal") and inSheet)
        seen(r(R.string.ts_web_or_code))
        // Con código: pide uno y espera; cerrar la hoja deja de preguntar.
        tap(R.string.ts_use_code)
        seen("ABCDE"); seen("link.tidal.com")
        waitFor("preguntar por el código") { net.count("oauth2/token") >= 2 }
        back(); sheetGone()
        val asked = net.count("oauth2/token")
        repeat(20) { compose.mainClock.advanceTimeBy(1_000); idleMain(); compose.waitForIdle() }
        assertTrue("al cerrar no se sigue preguntando", net.count("oauth2/token") <= asked + 1)
        // En la web: a pantalla completa, sin menú ni minirreproductor.
        assertTrue(has(hasTestTag("menu")))
        click(hasContentDescription(r(R.string.sources_add))); click(hasText("Tidal") and inSheet)
        tap(R.string.ts_use_web)
        seen(r(R.string.ts_sign_in_page))
        assertFalse(has(hasTestTag("sheet"))); assertFalse(has(hasTestTag("menu"))); assertFalse(has(hasTestTag("miniplayer")))
        // Si no carga, el código; y de ahí se puede volver a la web.
        click(hasText(r(R.string.ts_not_loading)))
        seen("ABCDE")
        assertFalse(has(hasText(r(R.string.ts_sign_in_page))))
        tap(R.string.ts_back_web)
        seen(r(R.string.ts_sign_in_page)); assertFalse(has(hasTestTag("sheet")))
        back()
        waitFor { has(hasTestTag("sources-list")) && has(hasTestTag("menu")) }
    }

    /** Con un solo método configurado no se pregunta. */
    @Test fun tidalWithOneMethodSkipsTheChoice() {
        library(TidalKeys("", "", "p", "ps"))
        openSources()
        click(hasContentDescription(r(R.string.sources_add))); click(hasText("Tidal") and inSheet)
        seen(r(R.string.ts_sign_in_page))
        assertFalse("sin claves de código no se ofrece", has(hasText(r(R.string.ts_not_loading))))
    }

    @Test fun switchToHiResGoesStraightToTheWeb() {
        library(both)
        val api = library.tidal.api!!
        @Suppress("UNCHECKED_CAST")
        (api.javaClass.getDeclaredField("_session").apply { isAccessible = true }.get(api) as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalSession?>).value =
            app.nimbeat.library.tidal.TidalSession("tok", "ref", "Bearer", System.currentTimeMillis() + 3_600_000, 7, "CL", "s", pkce = false)
        runBlocking(Dispatchers.IO) { library.dao.insertSource(SourceEntity(kind = SourceKind.TIDAL, name = "Tidal", root = "tidal", account = "7")) }
        library.tidal.javaClass.getDeclaredMethod("refreshState").apply { isAccessible = true }.invoke(library.tidal)
        openSources()
        click(hasText("Tidal") and hasAnyAncestor(hasTestTag("sources-list")))
        waitFor { has(hasText(r(R.string.ts_account))) }
        click(hasText(r(R.string.ts_account)))
        tap(R.string.ts_upgrade_hires)
        seen(r(R.string.ts_sign_in_page))
        assertFalse(has(hasText(r(R.string.ts_web_or_code))))
        back(); seen(r(R.string.ts_account))
    }

    @Test fun plexStopsWaitingWhenTheSheetCloses() {
        library(); net.plex("4F7K", listOf("Living room NAS" to true, "Studio" to false))
        openSources()
        add(R.string.sources_add_server)
        click(hasText("Plex") and inSheet)
        tap(R.string.srv_plex_sign_in)
        seen("4F7K")
        waitFor("preguntar a Plex") { net.count("GET https://plex.tv/api/v2/pins") >= 2 }
        back(); sheetGone()
        val asked = net.count("api/v2/pins")
        repeat(20) { compose.mainClock.advanceTimeBy(1_000); idleMain(); compose.waitForIdle() }
        assertTrue("al cerrar no se sigue preguntando", net.count("api/v2/pins") <= asked + 1)
        // Al volver recuerda que era Plex, y aprobado en su página se elige el servidor.
        add(R.string.sources_add_server)
        tap(R.string.srv_plex_sign_in)
        seen("4F7K")
        net.approved = true
        seen("Studio"); seen(r(R.string.srv_home_and_net))
        // Ninguno responde: se dice cuál y se puede probar otro.
        click(hasText("Studio"))
        seen(r(R.string.srv_no_address, "Studio"))
        assertTrue(has(hasText("Living room NAS") and hasClickAction()))
    }

    /** Sin servidores se puede volver a entrar (p. ej., con otra cuenta). */
    @Test fun plexWithoutServersCanSignInAgain() {
        library(); net.plex("4F7K", emptyList()); net.approved = true
        openSources()
        add(R.string.sources_add_server); click(hasText("Plex") and inSheet); tap(R.string.srv_plex_sign_in)
        seen(r(R.string.srv_plex_none))
        compose.onNode(hasText(r(R.string.srv_plex_sign_in)) and hasClickAction()).assertIsEnabled()
    }

    /** El asistente (paso 12) abre las mismas hojas sobre su paso, y la web de Tidal vuelve a él. */
    @Test fun setupOpensTheSameSheets() {
        library(both)
        runBlocking(Dispatchers.IO) { library.dao.sources().forEach { library.dao.deleteSource(it.id) } }   // con fuentes no se abre solo
        val ui = UiSettings(compose.activity)
        val player = Player(compose.activity)
        compose.setContent { NimbeatTheme { RootScreen(library, player, ui, onCopy = {}, onShare = {}) } }
        seen(r(R.string.setup_start))
        compose.runOnUiThread { ui.changeSetupStep(2) }
        seen(r(R.string.setup_sources_title))
        click(hasText(r(R.string.sources_add_server)))
        write(R.string.srv_address, "http://music.home:4533"); write(R.string.srv_password, "clave")
        back(); sheetGone()
        seen(r(R.string.setup_sources_title))
        click(hasText(r(R.string.sources_add_server)))
        assertEquals("http://music.home:4533", text(R.string.srv_address)); assertEquals("", text(R.string.srv_password))
        back(); sheetGone()
        click(hasText("Tidal")); tap(R.string.ts_use_web)
        seen(r(R.string.ts_sign_in_page))
        assertFalse(has(hasText(r(R.string.setup_sources_title))))
        back()
        seen(r(R.string.setup_sources_title))
    }

    private val account = DropboxAccount("dbid:1", "Listener", "listener@example.com")

    @Test fun dropboxFolderSheetPicksAndCancels() {
        library()
        net.dropbox(mapOf("" to listOf("Camera", "Music"), "/Music" to listOf("Albums")), mapOf("/Music" to 48))
        openSources()
        compose.runOnUiThread { net.chooseDropbox(library, account) }
        seen("listener@example.com")
        click(hasText("Music") and inSheet)
        seen("48 songs right here")
        // Cerrar la hoja cancela la conexión, como «Cancel».
        back(); sheetGone()
        waitFor("cancelar") { library.dropbox.state.value == DropboxConnector.State.Idle }
        compose.runOnUiThread { net.chooseDropbox(library, account) }
        seen("listener@example.com"); seen(r(R.string.sources_dropbox_root))   // otra vez desde la raíz
        tap(R.string.cancel); sheetGone()
        waitFor("cancelar") { library.dropbox.state.value == DropboxConnector.State.Idle }
        assertTrue(sources().none { it.kind == SourceKind.DROPBOX })
        // Elegida la carpeta, se agrega y la hoja se cierra sin cancelar.
        compose.runOnUiThread { net.chooseDropbox(library, account) }
        click(hasText("Music") and inSheet); seen("Albums")
        tap(R.string.net_use_folder); sheetGone()
        waitFor("agregar la carpeta") { sources().any { it.kind == SourceKind.DROPBOX && it.root == "/Music" } }
    }

    /** Si solo se va la pantalla que muestra la hoja, la conexión sigue esperando: no es lo mismo que cerrarla. */
    @Test fun leavingTheScreenDoesNotCancelDropbox() {
        library(); net.dropbox(mapOf("" to listOf("Music")))
        val sheets = Sheets()
        var on by androidx.compose.runtime.mutableStateOf(true)
        net.chooseDropbox(library, account)
        compose.setContent {
            NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) { Box { if (on) DropboxFolderSheet(library, library.dropbox.state.value); SheetOverlay(sheets) } } }
        }
        seen("listener@example.com")
        compose.runOnUiThread { on = false }
        sheetGone()
        assertEquals(DropboxConnector.State.Choose(account), library.dropbox.state.value)
    }
}
