package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.nimbeat.NimbeatApp
import app.nimbeat.R
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerRig
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** D-340: el aviso de que sonaría al máximo se ve en Reproduciendo, con sus dos salidas, y las dos funcionan. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi")
class LoudNoticeTest : PlayerRig() {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun show() {
        Bench.hardware = false
        plugDac()
        profile(VolumeMode.DAC, bar(-40.0))
        open()
        until("el aviso") { player.loudAsk != null }
        compose.setContent {
            NimbeatTheme { Box(Modifier.fillMaxSize().background(Nb.bg)) { PlayingScreen(player, (context as NimbeatApp).library, open = {}, onSignalPath = {}, onOutputs = {}) } }
        }
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.pl_loud_dac)).assertIsDisplayed()
    }

    @Test fun theSaferChoicePlaysAtTheBar() {
        show()
        shot("60-sonaria-al-maximo")
        compose.onNodeWithText("Usar Automático").performClick()
        until("música") { Bench.sounding }
        assertEquals(gain(-40.0), Bench.level, 1e-4)
        assertNeverLouder(-40.0)
    }

    @Test fun confirmingPlaysAtTheTop() {
        show()
        compose.onNodeWithText("Sonar al máximo").performClick()
        until("música") { Bench.sounding }
        assertEquals(1.0, Bench.level, 1e-6)
        assertTrue(player.message == null)
    }

    /** Un DSD callado por la barra en 0: en la hoja Sonido la barra se puede mover, y al subirla aparecen las dos salidas. */
    @Test fun inTheSoundSheetASilentBarCanBeRaised() {
        Bench.hardware = false
        Bench.dsd = true
        plugDac()
        profile(VolumeMode.AUTO, 0f)
        playing()
        assertEquals(0.0, Bench.level, 0.0)
        val sheets = Sheets()
        compose.setContent {
            NimbeatTheme { CompositionLocalProvider(LocalSheets provides sheets) {
                Column(Modifier.fillMaxSize().background(Nb.sheet).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoundSheet(player, onSettings = {}, onSignalPath = {}, onEqualizer = {})
                }
            } }
        }
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.pl_vol_fixed_zero)).assertIsDisplayed()
        shot("62-callada-en-0")
        compose.onNodeWithContentDescription(text(R.string.volume)).performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }
        compose.waitForIdle()
        assertTrue(player.paused && !Bench.sounding)
        assertEquals(0.4f, player.exclusiveVolume, 0.01f)
        compose.waitUntil(10_000) { idle(); compose.onAllNodesWithText("Sonar al máximo").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Sonar al máximo").performScrollTo().assertIsDisplayed()
        shot("62-al-subir-pregunta")
        compose.onNodeWithText("Usar Software").performClick()
        until("música") { Bench.sounding && !player.busy }
        assertEquals(app.nimbeat.player.Player.gainOf(player.exclusiveVolume), Bench.level, 1e-4)
    }

    private fun shot(name: String) {
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
