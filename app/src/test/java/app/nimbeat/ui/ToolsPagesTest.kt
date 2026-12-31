package app.nimbeat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import app.nimbeat.R
import app.nimbeat.library.lyrics.LyricsRequest
import app.nimbeat.library.lyrics.LyricsState
import app.nimbeat.player.AutoEq
import app.nimbeat.player.DirectProbeRunner
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AutoEQ, la prueba de salida directa, el diagnóstico y las tres páginas de letras (paso 13, láminas 9 a 11, 17 y 18).
 * Nada toca la red ni el audio: [FakeNet] responde por LRCLIB y [ProbeStage] por el teléfono. Los versos son inventados.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h800dp-xxhdpi", application = android.app.Application::class)
class ToolsPagesTest {
    // Ver AppScreensTest: con este despachador las corrutinas de la pantalla vuelven al hilo principal.
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private lateinit var player: Player

    // Ver CopiesSheetsTest: la primera imagen se lee aquí, antes de que la pantalla pida varias a la vez.
    @Before fun prepare() {
        val png = java.io.File(compose.activity.cacheDir, "first.png")
        png.outputStream().use { android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(android.graphics.BitmapFactory.decodeFile(png.path))
        player = Player(compose.activity)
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
    /** Deja correr un rato, para lo que NO tiene que aparecer. */
    private fun rest() = repeat(12) { compose.mainClock.advanceTimeBy(100); idleMain(); compose.waitForIdle(); Thread.sleep(10) }
    private fun nodes(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes()
    private fun has(m: SemanticsMatcher) = nodes(m).isNotEmpty()
    private fun has(text: String) = has(hasText(text, substring = true))
    private fun seen(text: String) = waitFor("ver «$text»") { has(text) }
    private fun gone(text: String) = waitFor("que se vaya «$text»") { !has(text) }
    private fun click(m: SemanticsMatcher) {
        waitFor("tocar ${m.description}") { has(m and hasClickAction() and isEnabled()) }
        compose.onAllNodes(m and hasClickAction() and isEnabled())[0].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun click(text: String) = click(hasText(text))
    private fun click(text: Int) = click(r(text))
    private fun off(text: String) = assertTrue("«$text» no se puede tocar", has(hasText(text)) && !has(hasText(text) and hasClickAction() and isEnabled()))
    private fun on(text: String) = assertTrue("«$text» se puede tocar", has(hasText(text) and hasClickAction() and isEnabled()))
    private fun press(description: String) = click(hasContentDescription(description))
    /** Baja por la lista de la página hasta que aparezca (performScrollToNode no termina nunca con este despachador). */
    private fun reach(m: SemanticsMatcher) = waitFor("llegar a ${m.description}") {
        var i = 0
        while (!has(m) && runCatching { compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(i++) }.isSuccess) compose.waitForIdle()
        has(m)
    }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun type(text: String) { compose.onNode(hasSetTextAction()).performTextReplacement(text); compose.waitForIdle() }
    private fun written() = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun waiting() = has(hasContentDescription(r(R.string.searching)))

    /** La app entera, en Tú; [stage]: con esta prueba de salida directa. */
    private fun app(stage: ProbeStage? = null, seeded: FidelityFixture.Seeded = FidelityFixture.seed(compose.activity)): FidelityFixture.Seeded {
        val ui = UiSettings(compose.activity).apply { finishSetup(); selectLibrary(0) }
        val shot = @androidx.compose.runtime.Composable { NimbeatTheme { RootScreen(seeded.library, player, ui, onCopy = {}, onShare = {}) } }
        compose.setContent { if (stage == null) shot() else CompositionLocalProvider(LocalContext provides stage.context) { shot() } }
        return seeded
    }
    private fun you() { click(hasContentDescription(r(R.string.tab_you)) or hasText(r(R.string.tab_you))); waitFor("Tú") { has(hasSetTextAction()) } }
    private fun open(vararg rows: Int) = rows.forEach { row -> reach(hasText(r(row)) and hasClickAction()); click(row) }

    /** Suena la canción [i], sin motor: la posición es la que se le ponga. */
    private fun plays(songs: List<Player.Track>, i: Int) {
        player.onSeekForTest = { }
        player.showPlayingForTest(songs, i, 0.0, Player.Source("flac", false, 96_000, 2, 24, 318.0, true, false, 4_608_000, 0),
            Player.Path(Player.Level.PATH_BIT_PERFECT, null, emptyList()), "Example DAC")
    }

    // ---------------------------------------------------------------- 9: AutoEQ

    private val phones = listOf("oratory1990", "crinacle", "Rtings").map { AutoEq.Entry("Sennheiser HD 600", it, "$it/over-ear/HD%20600") } +
        AutoEq.Entry("Sennheiser HD 650", "oratory1990", "oratory1990/over-ear/HD%20650")
    private fun correction(e: AutoEq.Entry) = checkNotNull(Eq.parse("Preamp: -6.1 dB\nFilter 1: ON PK Fc 105 Hz Gain -2.0 dB Q 0.70", e.name, "AutoEQ · ${e.source}"))
    private var left = 0

    private fun autoEq(search: suspend (String) -> List<AutoEq.Entry>, load: suspend (AutoEq.Entry) -> Eq.Preset = ::correction) =
        compose.setContent { NimbeatTheme { AutoEqPage(player, onBack = { left++ }, search = search, load = load) } }

    @Test fun autoEqLoadsACorrectionAndGoesBack() {
        val index = CompletableDeferred<List<AutoEq.Entry>>()
        val file = CompletableDeferred<Unit>()
        autoEq({ index.await() }) { e -> file.await(); correction(e) }
        seen(r(R.string.eq_autoeq_subtitle).take(40))
        type("H"); rest()
        seen(r(R.string.eq_autoeq_subtitle).take(40))   // con una letra todavía no se busca
        type("HD 6")
        waitFor("filas grises mientras busca") { waiting() }
        rest(); assertFalse("no dice «sin resultados» antes de saberlo", has(r(R.string.no_results)))
        index.complete(phones)
        seen(r(R.string.eq_measured_by, "crinacle"))
        assertEquals(3, nodes(hasText("Sennheiser HD 600")).size)
        click(hasText(r(R.string.eq_measured_by, "crinacle")))
        seen(r(R.string.loading))
        off(r(R.string.eq_measured_by, "Rtings"))   // de a una
        assertEquals(0, left)
        file.complete(Unit)
        waitFor("volver") { left == 1 }
        val preset = player.userPresets.single { it.name == "Sennheiser HD 600" }
        assertEquals(1, preset.bands.size)
        assertEquals(preset, player.dsp.preset)
        assertTrue("queda aplicada", player.dsp.eqOn)
    }

    @Test fun autoEqSaysWhenThereIsNothing() {
        autoEq({ q -> phones.filter { q in it.name } })
        type("HD 6"); seen("Sennheiser HD 650")
        type("My headphones 900"); seen(r(R.string.eq_no_results, "My headphones 900"))
        assertTrue(has(hasText(r(R.string.no_results))))
        type(""); seen(r(R.string.eq_autoeq_subtitle).take(40)); gone(r(R.string.no_results))
    }

    @Test fun autoEqErrorsSayWhatFailedAndLetYouTryAgain() {
        var problem: Exception? = java.net.UnknownHostException("raw.example.com")
        autoEq({ problem?.let { throw it }; phones }) { e -> problem?.let { throw it }; correction(e) }
        type("HD 60"); seen(r(R.string.eq_index_failed)); seen(r(R.string.no_connection))
        assertFalse("el mensaje del sistema no se muestra", has("raw.example.com"))
        problem = java.io.IOException("AutoEQ answered 503")
        type("HD 6"); seen("AutoEQ answered 503")
        problem = null
        type("HD 600"); seen("Sennheiser HD 650"); gone(r(R.string.eq_index_failed))
        problem = IllegalStateException("the file has no filters")
        click(hasText(r(R.string.eq_measured_by, "Rtings")))
        seen(r(R.string.eq_fix_failed, "Sennheiser HD 600")); seen("The file has no filters")
        assertEquals("se queda en la página", 0, left)
        problem = null
        click(hasText(r(R.string.eq_measured_by, "Rtings")))
        waitFor("volver") { left == 1 }
    }

    @Test fun autoEqOpensFromTheEqualizerAndStartsAgain() {
        java.io.File(compose.activity.cacheDir, "autoeq").apply { mkdirs() }.resolve("autoeq_index.md")
            .writeText("- [Sennheiser HD 600](./oratory1990/over-ear/Sennheiser%20HD%20600) by oratory1990 on Innerfidelity")
        app(); you()
        type("AutoEQ"); click(hasText("AutoEQ") and !hasSetTextAction())
        open(R.string.eq_find_autoeq)
        seen(r(R.string.eq_autoeq_subtitle).take(40))
        type("hd 600"); seen(r(R.string.eq_measured_by, "oratory1990 on Innerfidelity"))
        back(); seen(r(R.string.eq_find_autoeq))
        click(R.string.eq_find_autoeq)
        seen(r(R.string.eq_autoeq_subtitle).take(40)); assertEquals("", written())
    }

    // ---------------------------------------------------------------- 10: salida directa

    private fun action(key: String) = DirectProbeText.title(key, "")
    private fun button(what: Int, key: String) = hasContentDescription(r(what) + " · " + action(key)) and hasClickAction()
    private fun openProbe(stage: ProbeStage, seeded: FidelityFixture.Seeded = FidelityFixture.seed(compose.activity)) {
        app(stage, seeded); you()
        open(R.string.advanced, R.string.diagnostics, R.string.direct_test)
        seen(r(R.string.dp_open_hifi))
        waitFor("los datos del teléfono") { stage.probe.info.isNotEmpty() }
        stage.phone(); compose.waitForIdle()
    }

    /** Los cuatro métodos, «Stop» y los resultados, con los textos de [words]. */
    private fun directOutput(words: Map<String, String>) {
        val album = FidelityFixture.seed(compose.activity)
        plays(io { album.library.playablesOf(album.tracks.getValue("animal")).map(::trackOf) }, 1)
        val stage = ProbeStage(compose.activity)
        val keys = listOf("mixer", "d24", "d824", "d32")
        openProbe(stage, album)
        for (w in listOf("phone", "quad", "yes", "output", "functions")) seen(words.getValue(w))
        seen("LGE LM-G710 (example) · Android 9 (API 28)"); seen("AudioTrack::set 9 (example)")
        reach(button(R.string.srv_test, "d32"))
        for (k in keys) assertTrue("probar $k", has(button(R.string.srv_test, k) and isEnabled()))

        // Mientras uno suena, los demás esperan y el suyo dice «Stop».
        assertEquals(96_000, stage.probe.rate)
        click(button(R.string.srv_test, "d24"))
        waitFor("que empiece") { stage.probe.playing == "d24" }
        seen(words.getValue("opening"))
        assertTrue("la música se pausa", player.paused)
        for (k in keys - "d24") assertFalse("$k espera", has(button(R.string.srv_test, k) and isEnabled()))
        stage.plays("d24", "Salida 29 a 96000 Hz · 12 s · dispositivo 7")
        seen(words.getValue("live"))
        click(button(R.string.dp_stop, "d24"))
        waitFor("que se detenga") { stage.probe.playing == null }
        gone(words.getValue("live"))
        assertTrue(has(button(R.string.srv_test, "d24") and isEnabled()))

        stage.verdict("mixer", "Mezclador (salida 13 a 48000 Hz)", DirectProbeRunner.Tone.NEUTRAL)
        stage.verdict("d24", "Salida directa: corre a 96000 Hz, aparte del mezclador (salida 29 a 96000 Hz)", DirectProbeRunner.Tone.GOOD)
        stage.verdict("d32", "Android no lo aceptó (código -22)", DirectProbeRunner.Tone.BAD)
        for (w in listOf("mixer", "direct", "refused")) seen(words.getValue(w))
        val line = "10:42:07 Directo · 24 bit · 96 kHz → Mezclador (salida 13 a 48000 Hz) · mezclador: búfer grande 13 a 48000 Hz, rápida 21 a 48000 Hz"
        compose.runOnUiThread { stage.probe.results += line }
        reach(hasText(words.getValue("result"), substring = true))
        assertTrue("el informe no se traduce", line in stage.probe.report())

        // Salir detiene el tono.
        stage.plays("d32"); compose.waitForIdle()
        back(); seen(r(R.string.diag_report))
        waitFor("que se detenga al salir") { stage.probe.playing == null }
    }

    @Test fun directOutputInEnglish() = directOutput(mapOf(
        "phone" to "Phone", "quad" to "Quad DAC declared", "yes" to "Yes", "output" to "Wired headphones", "functions" to "System functions",
        "opening" to "Opening…", "live" to "Output 29 at 96000 Hz · 12 s · device 7", "mixer" to "Mixer (output 13 at 48000 Hz)",
        "direct" to "Direct output: runs at 96000 Hz, separate from the mixer (output 29 at 96000 Hz)", "refused" to "Android didn't accept it (code -22)",
        "result" to "10:42:07 Direct · 24-bit · 96 kHz → Mixer (output 13 at 48000 Hz) · mixer: large buffer 13 at 48000 Hz, fast 21 at 48000 Hz"))

    @Config(qualifiers = "es-w390dp-h800dp-xxhdpi")
    @Test fun directOutputInSpanish() = directOutput(mapOf(
        "phone" to "Equipo", "quad" to "Quad DAC declarado", "yes" to "Sí", "output" to "Audífonos con cable", "functions" to "Funciones del sistema",
        "opening" to "Abriendo…", "live" to "Salida 29 a 96000 Hz · 12 s · dispositivo 7", "mixer" to "Mezclador (salida 13 a 48000 Hz)",
        "direct" to "Salida directa: corre a 96000 Hz, aparte del mezclador (salida 29 a 96000 Hz)", "refused" to "Android no lo aceptó (código -22)",
        "result" to "10:42:07 Directo · 24 bit · 96 kHz → Mezclador (salida 13 a 48000 Hz) · mezclador: búfer grande 13 a 48000 Hz, rápida 21 a 48000 Hz"))

    @Test fun directOutputWarnsAboutATestThatDidNotFinish() {
        openProbe(ProbeStage(compose.activity, "Directo · 32 bit · 192 kHz"))
        seen(r(R.string.dp_last_title)); seen("“Direct · 32-bit · 192 kHz”")
    }

    @Test fun directOutputNeedsTheSystemFunctions() {
        val stage = ProbeStage(compose.activity)
        app(stage); you()
        open(R.string.advanced, R.string.diagnostics, R.string.direct_test)
        seen(r(R.string.dp_no_engine))   // aquí no hay motor nativo
        reach(button(R.string.srv_test, "d32"))
        for (k in listOf("mixer", "d24", "d824", "d32")) assertFalse(has(button(R.string.srv_test, k) and isEnabled()))
    }

    // ---------------------------------------------------------------- 11: diagnóstico

    @Test fun theLogOpensInsideItsCard() {
        app(); you()
        player.log.clear(); (1..45).forEach { player.log += "10:00:%02d event %d.".format(it, it) }
        open(R.string.advanced, R.string.diagnostics)
        seen(r(R.string.diag_log_body, 45)); assertFalse(has("event 45."))
        click(hasText(r(R.string.diag_show_log)))
        seen("event 45.")
        val text = nodes(hasText("event 45.", substring = true)).single()
        val lines = text.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("").lines()
        assertEquals("los últimos 40", 40, lines.size)
        assertEquals("el más nuevo primero", "10:00:45 event 45.", lines.first()); assertEquals("10:00:06 event 6.", lines.last())
        assertTrue("debajo de su fila", text.boundsInRoot.top >= nodes(hasText(r(R.string.diag_hide_log))).single().boundsInRoot.bottom)
        click(hasText(r(R.string.diag_hide_log)))
        gone("event 45.")
    }

    /** La prueba de los bloques de Tidal (D-347): solo con la cuenta conectada, y el resultado queda en su fila. */
    @Suppress("UNCHECKED_CAST")
    @Test fun theTidalBlocksRowNeedsTheAccountAndKeepsItsResult() {
        val seeded = FidelityFixture.seed(compose.activity)
        val state = seeded.library.tidal.state as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.TidalState>
        val probe = seeded.library.tidal.blockProbe as kotlinx.coroutines.flow.MutableStateFlow<app.nimbeat.library.tidal.BlockProbe>
        app(seeded = seeded); you()
        state.value = state.value.copy(connected = false)
        open(R.string.advanced, R.string.diagnostics)
        seen(r(R.string.diag_log)); assertFalse(has(r(R.string.diag_blocks)))
        state.value = state.value.copy(connected = true)
        seen(r(R.string.diag_blocks_body))
        probe.value = app.nimbeat.library.tidal.BlockProbe(running = true)
        seen(r(R.string.diag_blocks_running))
        probe.value = app.nimbeat.library.tidal.BlockProbe(result = "500 of 500 albums")
        seen("500 of 500 albums")
    }

    // ---------------------------------------------------------------- 17 y 18: letras

    private val verses = listOf("Verso inventado uno", "Verso inventado dos", "Verso inventado tres")
    private fun lrc(vararg at: String) = verses.zip(at).joinToString("\n") { (v, t) -> "[$t]$v" }
    private fun candidate(id: Int, title: String, seconds: Int, sync: Boolean) = """{"id":$id,"trackName":"$title","artistName":"Soda Stereo","albumName":"Canción Animal",""" +
        """"duration":$seconds,"plainLyrics":"${verses.joinToString("\\n")}","syncedLyrics":${if (sync) "\"" + lrc("00:01.00", "00:04.00", "00:09.00").replace("\n", "\\n") + "\"" else "null"}}"""

    private lateinit var net: FakeNet
    private lateinit var song: LyricsRequest
    private lateinit var seeded: FidelityFixture.Seeded

    /** Reproduciendo, en Letras, con una canción sin letra. */
    private fun lyrics() {
        seeded = FidelityFixture.seed(compose.activity)
        net = FakeNet(seeded.library)
        player.showQueueForTest(io { seeded.library.playablesOf(seeded.tracks.getValue("animal")).map(::trackOf) }, 1, at = 10.0)
        song = lyricsRequestOf(player, player.current!!)
        app(seeded = seeded)
        click(hasText(song.title) and hasAnyAncestor(hasTestTag("miniplayer")))
        click(R.string.panel_lyrics); seen(r(R.string.ly_none))
    }
    private fun saved() = io { seeded.library.lyrics.load(song) } as? LyricsState.Shown
    private fun mark(n: Int, at: Double) { compose.runOnUiThread { player.seek(at) }; waitFor("la posición") { has(app.nimbeat.library.lyrics.Lrc.stamp((at * 1000).toLong())) }; click(hasText(r(R.string.ly_mark_line_n, n))) }

    @Test fun otherLyricsAreFoundAndChosen() {
        lyrics()
        net.on("lrclib.net/api/search", "[${candidate(1, "Canción de prueba", (song.durationMs / 1000).toInt(), true)},${candidate(2, "Canción de prueba (en vivo)", 999, false)}]")
        net.hold = setOf("api/search")
        click(R.string.tab_search)
        seen(r(R.string.ly_results_note).take(30))
        assertEquals("${song.artist} ${song.title}", written())
        waitFor("tarjetas grises") { waiting() }
        assertFalse(has(r(R.string.ly_no_results)))
        net.hold = emptySet()
        seen(r(R.string.ly_synced)); seen(r(R.string.ly_no_timing))
        assertEquals("solo la de la misma duración", 1, nodes(hasText(r(R.string.ly_same_duration), substring = true)).size)
        seen("Soda Stereo · Canción Animal"); seen("16:39"); seen(verses[0]); seen(verses[1]); assertFalse(has(verses[2]))

        net.on("lrclib.net/api/search", "[]"); type("zzz"); seen(r(R.string.ly_no_results)); seen(r(R.string.ly_no_results_body))
        net.fail("lrclib.net/api/search") { java.io.IOException("x") }; type("zz"); seen(r(R.string.ly_search_failed_title)); seen(r(R.string.ly_check_connection))
        type(""); gone(r(R.string.ly_search_failed_title)); rest(); assertFalse("sin nada escrito no hay «sin resultados»", has(r(R.string.ly_no_results)))
        net.on("lrclib.net/api/search", "[${candidate(3, "Canción de prueba", 999, true)}]"); type("prueba")
        click(hasText("Canción de prueba"))
        gone(r(R.string.ly_results_note).take(30))
        waitFor("guardar la elegida") { saved()?.text?.lines?.size == 3 }
    }

    @Test fun lyricsAreWrittenClearedAndSaved() {
        lyrics(); click(R.string.ly_write_or_paste)
        seen(r(R.string.ly_editor_hint).take(30)); seen(r(R.string.ly_empty))
        off(r(R.string.save)); off(r(R.string.ly_sync)); assertFalse(has(hasText(r(R.string.ly_clear_all))))
        type(verses.joinToString("\n")); seen("3 lines" + r(R.string.ly_dot_unsynced)); on(r(R.string.save))
        // Cambia la canción que suena: lo escrito sigue ahí, y es para la de antes.
        compose.runOnUiThread { player.showQueueForTest(player.queue.toList(), 2, at = 0.0) }; rest()
        assertEquals(verses.joinToString("\n"), written()); assertTrue(has(hasText(song.title, substring = true)))
        type(lrc("00:01.00", "00:04.00", "00:09.00")); seen("3 lines" + r(R.string.ly_dot_synced))
        assertEquals("las marcas solo cambian de color", lrc("00:01.00", "00:04.00", "00:09.00"), written())
        click(R.string.ly_clear_all); seen(r(R.string.ly_empty)); assertEquals("", written()); off(r(R.string.save))
        compose.activity.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("x", lrc("00:02.00", "00:05.00", "00:10.00")))
        click(R.string.paste); seen("3 lines" + r(R.string.ly_dot_synced))
        click(R.string.save)
        waitFor("guardar") { saved()?.source == app.nimbeat.library.db.LyricsSource.USER }
        assertEquals(listOf(2_000L, 5_000L, 10_000L), saved()!!.text.lines.map { it.timeMs })
        gone(r(R.string.ly_import_lrc))
    }

    @Test fun anLrcFileIsImported() {
        lyrics(); click(R.string.ly_write_or_paste); seen(r(R.string.ly_empty))
        val file = java.io.File(compose.activity.cacheDir, "example.lrc").apply { writeText("\uFEFF" + lrc("00:01.00", "00:04.00", "00:09.00")) }
        click(R.string.ly_import_lrc); compose.waitForIdle()
        val shadow = org.robolectric.Shadows.shadowOf(compose.activity)
        val asked = shadow.nextStartedActivityForResult
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, asked.intent.action)
        compose.runOnUiThread { shadow.receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(file))) }
        seen("3 lines" + r(R.string.ly_dot_synced))
        assertEquals("sin la marca invisible del principio", lrc("00:01.00", "00:04.00", "00:09.00"), written())
        // Un archivo que no se puede leer deja lo que había.
        click(R.string.ly_import_lrc); compose.waitForIdle()
        val again = shadow.nextStartedActivityForResult
        compose.runOnUiThread { shadow.receiveResult(again.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(java.io.File(file.parentFile, "missing.lrc")))) }
        waitFor("el aviso") { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == r(R.string.ly_cant_read_file) }
        assertEquals(lrc("00:01.00", "00:04.00", "00:09.00"), written())
    }

    @Test fun aLyricIsSyncedByHand() {
        lyrics(); click(R.string.ly_write_or_paste); type(verses.joinToString("\n")); click(R.string.ly_sync)
        seen(r(R.string.ly_sync_hint)); off(r(R.string.undo)); assertEquals(3, nodes(hasText("--:--.--")).size)
        val songs = player.queue.toList()
        fun still(i: Int) = compose.runOnUiThread { plays(songs, i); player.pause() }   // en pausa la posición no avanza sola
        still(1)
        mark(1, 5.0); mark(2, 8.5)
        seen(r(R.string.ly_progress, 2, 3)); seen("00:08.50")

        // Deshacer: vuelve un segundo antes de la línea anterior.
        click(R.string.undo); seen(r(R.string.ly_progress, 1, 3)); assertEquals(4.0, player.positionSeconds(), 0.01)
        // Otra canción: avisa, no deja marcar ni volver al inicio, y no pierde lo marcado.
        still(3)
        seen(r(R.string.ly_other_song_title)); seen(r(R.string.ly_other_song_body, song.title))
        off(r(R.string.ly_mark_line_n, 2)); off(r(R.string.ly_to_start)); on(r(R.string.undo))
        still(1)
        gone(r(R.string.ly_other_song_title)); seen(r(R.string.ly_progress, 1, 3))
        // Al inicio: borra las marcas, vuelve la canción a cero y la hace sonar.
        compose.runOnUiThread { player.seek(6.0) }
        click(R.string.ly_to_start); seen(r(R.string.ly_progress, 0, 3)); assertEquals(0.0, player.positionSeconds(), 0.01); assertFalse(player.paused)
        still(1)

        mark(1, 5.0); mark(2, 8.5); mark(3, 12.25)
        seen(r(R.string.ly_save_synced)); assertFalse(has(hasText(r(R.string.ly_mark_line_n, 4))))
        assertNull("todavía no se guarda", saved())
        click(R.string.ly_save_synced)
        waitFor("guardar") { saved() != null }
        assertEquals(listOf(5_000L, 8_500L, 12_250L), saved()!!.text.lines.map { it.timeMs }); assertEquals(verses, saved()!!.text.lines.map { it.text })
        gone(r(R.string.ly_sync_by_hand)); seen(verses[0])   // vuelve al panel, no al editor
    }
}
