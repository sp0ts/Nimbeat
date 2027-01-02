package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import app.nimbeat.NimbeatApp
import app.nimbeat.player.Player
import app.nimbeat.player.Player.VolumeMode
import app.nimbeat.player.PlayerRig
import app.nimbeat.player.PlayerStartTest.Bench
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** D-344: con la canción elegida en camino, Pausa se puede tocar en Reproduciendo y en el minirreproductor, y dice lo que pasa. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class BusyPauseTest : PlayerRig() {
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())

    private fun buttons(what: String) = compose.onAllNodesWithContentDescription(what)

    @Test fun pauseWorksWhileTheChosenArrives() {
        val slow = CountDownLatch(1)
        plugDac()
        profile(VolumeMode.SOFTWARE, bar(-30.0))
        playing()
        player.openRemote = { slow.await(60, TimeUnit.SECONDS); ParcelFileDescriptor.open(File(tracks[1].uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY) }
        player.queue[1] = Player.Track(Uri.parse("nube://1/1"), "Nube 1", "")
        compose.setContent {
            NimbeatTheme {
                Column(Modifier.fillMaxSize().background(Nb.bg)) {
                    Box(Modifier.weight(1f)) { PlayingScreen(player, (context as NimbeatApp).library, open = {}, onSignalPath = {}, onOutputs = {}) }
                    MiniPlayer(player, onOpen = {})
                }
            }
        }
        try {
            player.playIndex(1, 30.0)
            until("abriéndola") { player.busy }
            compose.waitForIdle()
            assertTrue(Bench.sounding)
            for (place in 0..1) {
                shot("61-pausa-mientras-llega")
                buttons("Pause").assertCountEquals(2)
                buttons("Pause")[place].performClick()
                compose.waitForIdle()
                assertTrue("sigue abriéndose", player.busy)
                assertFalse("calla", Bench.sounding || player.isActive())
                buttons("Play").assertCountEquals(2)
                shot("61-en-pausa-mientras-llega")
                buttons("Play")[place].performClick()
                compose.waitForIdle()
                assertTrue(player.isActive())
            }
        } finally { slow.countDown() }
        until("la elegida") { Bench.sounding && player.index == 1 }
        compose.waitForIdle()
        buttons("Pause").assertCountEquals(2)
    }

    private fun shot(name: String) {
        val view = compose.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
