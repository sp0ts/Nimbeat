package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import app.nimbeat.R
import app.nimbeat.player.BtProfile
import app.nimbeat.player.BtStage
import app.nimbeat.player.Player
import app.nimbeat.player.PlayerRig
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** El códec Bluetooth en pantalla (D-345, D-346), con los audífonos de mentira de [BtStage]. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", shadows = [BtStage.Headset::class], application = android.app.Application::class)
class BluetoothSheetTest : PlayerRig() {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private val sheets = Sheets()
    private val codec get() = text(R.string.out_bt_codec)

    @Before fun headset() = BtStage.reset()
    @org.junit.After fun forgetLanguage() { UiText.res = null }

    private fun has(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun has(t: String) = has(hasText(t, substring = true))
    private fun wait(what: String, done: () -> Boolean) = until(what) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); done() }
    private fun seen(t: String) = wait("ver «$t»\n${onScreen()}") { has(t) }
    private fun onScreen() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        .joinToString("\n") { it.config[SemanticsProperties.Text].joinToString(" / ") }
    private fun tap(t: String) {
        wait("poder tocar «$t»") { has(hasText(t) and hasClickAction()) }
        compose.onAllNodes(hasText(t) and hasClickAction()).let { it[it.fetchSemanticsNodes().lastIndex] }.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }
    private fun marked(t: String) = compose.onAllNodes(hasText(t) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
        .single().config.getOrNull(SemanticsProperties.Selected) == true
    private fun shot(name: String) {
        repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(p: Player = Player(context)) {
        player = p
        compose.setContent {
            NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) {
                Box(Modifier.fillMaxSize().background(Nb.bg)) {
                    OutputsPage(player, onBack = {}, onEqualizer = {}, onDac = {})
                    SheetOverlay(sheets)
                    SnackOverlay(sheets)
                }
            } }
        }
        compose.waitForIdle()
    }

    @Test fun withoutPermissionTheRowIsThereAndSaysWhatIsMissing() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        show()
        tap(codec)
        seen(text(R.string.out_bt_permission))
        assertTrue(has(hasText(text(R.string.allow)) and hasClickAction()))
        shot("70-bt-sin-permiso")
    }

    @Test fun anEmptyAddressAlsoShowsTheRow() {
        BtStage.forbid(); BtStage.connect("")
        show()
        tap(codec)
        seen(text(R.string.out_bt_permission))
    }

    @Test fun anUnknownQualityIsNotMarkedAndTapping990AsksForIt() {
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        show()
        player.setBtProfile(BtStage.KEY, BtProfile(BtProfile.Mode.FIXED, rate = 96_000))
        until("96 kHz") { BtStage.current.rates == 0x8 }
        tap(codec)
        seen("990")
        listOf("990", "660", "330", "adaptativo").forEach { assertFalse("$it marcada sin saberlo", marked(it)) }
        tap("990")
        until("pedir 1000") { BtStage.asked.lastOrNull()?.s1 == 1000L }
        wait("990 marcada") { marked("990") }
    }

    @Test fun aQualityThatAndroidDoesNotReportIsNotAFailure() {
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        player = Player(context)
        player.setBtProfile(BtStage.KEY, BtProfile(BtProfile.Mode.FOLLOW, ldac = 1000))
        player.setQueue(tracks, 0)
        until("música") { Bench.sounding && player.playing && !player.busy }
        assertEquals(1000L, BtStage.asked.last().s1)
        assertEquals(null, player.btNote)
        assertEquals(null, player.warning)
    }

    /** Con una calidad ya elegida que se pedirá al reproducir, no se dice que falta elegir. */
    @Test fun aChosenQualityIsNotAskedForAgainInWords() {
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        show()
        tap(codec)
        tap("Según la canción")
        seen(text(R.string.bt_quality_pick))
        tap("990")
        wait("990 marcada") { marked("990") }
        seen(text(R.string.bt_no_quality))
        assertFalse(has(text(R.string.bt_quality_pick)))
        shot("78-bt-calidad-elegida")
    }

    @Test fun anAnswerThatNeverComesIsExplained() {
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        show()
        tap(codec)
        tap("Fijo")
        seen("Ya estaba así")
        BtStage.mutesAfterAsk = true
        tap("909")
        seen("Se pidió LDAC 909 kbps · 24 bit / 44,1 kHz, pero no se pudo comprobar si quedó: Android no respondió.")
        shot("79-bt-sin-respuesta")
    }

    /** Preguntado más de una vez sin un sí: se lleva a los ajustes, sin afirmar que Android ya no pregunta. */
    @Test fun afterTheQuestionTheSettingsAreOffered() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        repeat(2) { Permissions.noteAnswer(compose.activity, Permissions.NEARBY) }
        show()
        tap(codec)
        seen("Si Android no muestra la pregunta, puedes permitirlo en los ajustes de la app.")
        assertTrue(has(hasText(text(R.string.perm_open)) and hasClickAction()))
        shot("80-bt-ajustes")
    }

    /** El permiso se da con la hoja abierta: la clave cambia y la hoja sigue ahí, ya con el códec. */
    @Test fun allowingItWithTheSheetOpenShowsTheCodec() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        show()
        tap(codec)
        seen(text(R.string.out_bt_permission))
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS, tell = false)
        compose.runOnUiThread { player.permissionsChanged() }
        seen("Ahora: LDAC · 24 bit / 44,1 kHz")
        seen("Android no dice con qué calidad va.")
        assertFalse(has(text(R.string.out_bt_permission)))
    }

    @Test fun theOptionsOfTheHeadphonesAlsoFollowTheNewKey() {
        BtStage.forbid(); BtStage.connect(BtStage.MASKED)
        show()
        tap(text(R.string.out_each)); tap(BtStage.NAME)
        seen(text(R.string.bt_row_permission))
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS, tell = false)
        compose.runOnUiThread { player.permissionsChanged() }
        seen("LDAC · 24 bit / 44,1 kHz")
        assertTrue("la hoja sigue abierta", sheets.open)
    }

    @Test fun unauthorizedHeadphonesAskForIt() {
        BtStage.refuses = "no association"
        BtStage.allow(); BtStage.connect(BtStage.ADDRESS)
        show()
        tap(codec)
        seen(text(R.string.out_bt_authorize_note))
        assertTrue(has(hasText(text(R.string.out_bt_authorize)) and hasClickAction()))
        assertFalse("sin un error al lado", has(text(R.string.out_codec_unreadable)))
        shot("71-bt-sin-autorizar")
    }

    @Test fun leAudioIsExplained() {
        BtStage.allow(); BtStage.connect(BtStage.ADDRESS, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)
        show()
        seen("${BtStage.NAME} · LE Audio")
        tap(codec)
        seen(text(R.string.bt_le_body))
        assertFalse(has(text(R.string.out_apply_now)))
    }

    @Test fun anAddressThatNeverComesIsExplained() {
        BtStage.allow(); BtStage.connect("")
        show()
        tap(codec)
        seen(text(R.string.bt_no_address_body))
    }

    @Test fun androidModeShowsTheCodecAndWhatTheySupport() {
        BtStage.current = BtStage.Raw(app.nimbeat.player.BtCodecs.AAC, 0x1, 0x1)
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        show()
        seen("${BtStage.NAME} · AAC · 16 bit / 44,1 kHz")
        tap(codec)
        seen("Ahora: AAC · 16 bit / 44,1 kHz")
        seen("Android no informa los kbps de AAC.")
        seen("SBC hasta 48 kHz, AAC hasta 48 kHz, LDAC hasta 96 kHz")
        assertFalse(has(text(R.string.out_apply_now)))
        shot("72-bt-modo-android")
    }

    @Test fun applyingAlwaysSaysWhatHappened() {
        BtStage.allow(); BtStage.authorize(); BtStage.connect(BtStage.ADDRESS)
        show()
        tap(codec)
        tap("Según la canción")
        seen(text(R.string.bt_said_later))
        tap("Fijo")
        seen("Ya estaba así: LDAC · 24 bit / 44,1 kHz.")
        tap("909")
        seen("Listo, quedó así: LDAC 909 kbps (pedido) · 24 bit / 44,1 kHz.")
        seen("Android no confirma la calidad.")
        shot("73-bt-pedido")
        // El teléfono no confirma la calidad: se pide otra vez, y no se dice que ya estaba.
        val before = BtStage.asked.size
        tap(text(R.string.out_apply_now))
        until("pedirla otra vez") { BtStage.asked.size == before + 1 }
        seen("Listo, quedó así: LDAC 909 kbps (pedido) · 24 bit / 44,1 kHz.")
        assertFalse(has("Ya estaba así"))
        BtStage.refuses = "no"
        tap("606")
        seen("No se pudo cambiar: el teléfono no lo permite.")
    }

    // Sin el permiso: en Android 9 no existe, y se va directo al códec; desde Android 12 hay que darlo.
    private fun firstLook() { BtStage.connect(BtStage.ADDRESS); show(); tap(codec) }
    @Test @Config(sdk = [28]) fun android9NeedsNoPermission() { firstLook(); seen("Ahora: LDAC"); assertFalse(has(text(R.string.allow))) }
    @Test @Config(sdk = [31]) fun android12Asks() { firstLook(); seen(text(R.string.out_bt_permission)) }
    @Test @Config(sdk = [33]) fun android13Asks() { firstLook(); seen(text(R.string.out_bt_permission)) }
    @Test @Config(sdk = [36]) fun android16Asks() { firstLook(); seen(text(R.string.out_bt_permission)) }
}
