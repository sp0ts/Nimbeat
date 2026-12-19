package app.nimbeat.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.nimbeat.ui.AmbientBackground
import app.nimbeat.ui.Nb
import app.nimbeat.ui.NimbeatTheme
import app.nimbeat.ui.ThemeMode
import app.nimbeat.ui.UiSettings
import app.nimbeat.ui.artCache
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Lámina F3: catálogo real de componentes con sus medidas, en claro y oscuro. Solo corre con NIMBEAT_SHOTS=1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h2600dp-xxhdpi", application = android.app.Application::class)
class FidelityComponentShotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun componentsLight() = capture(ThemeMode.LIGHT, "light")
    @Test fun componentsDark() = capture(ThemeMode.DARK, "dark")

    private fun capture(mode: ThemeMode, prefix: String) {
        assumeTrue(System.getenv("NIMBEAT_SHOTS") == "1")
        artCache.evictAll()
        val context = compose.activity
        val dir = File(context.filesDir, "fidelity-covers").apply { mkdirs() }
        val cover = File(dir, "animal.png")
        FidelityComponentShotsTest::class.java.getResourceAsStream("/fidelity/covers/animal.png")!!.use { input ->
            cover.outputStream().use(input::copyTo)
        }
        val ui = UiSettings(context).apply { finishSetup(); changeThemeMode(mode) }
        Nb.mesh = app.nimbeat.ui.CoverColor.meshFrom(androidx.compose.ui.graphics.Color(0xFF8E2A33), mode == ThemeMode.DARK)
        try {
            compose.setContent {
                NimbeatTheme { AmbientBackground(Modifier.fillMaxSize()) { FidelityComponentCatalog(cover.absolutePath) } }
            }
            compose.waitForIdle()
            repeat(30) {
                Thread.sleep(50)
                compose.mainClock.advanceTimeBy(100)
                compose.waitForIdle()
                if (artCache.size() >= 2) return@repeat
            }
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val out = File(System.getProperty("user.dir"), "build/fidelity-components").apply { mkdirs() }
            File(out, "$prefix-components.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            Nb.mesh = null
            ui.changeThemeMode(ThemeMode.SYSTEM)
        }
    }
}
