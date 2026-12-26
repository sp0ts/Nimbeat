package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        File("build/screens").apply { mkdirs() }.resolve("60-sonaria-al-maximo.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
}
