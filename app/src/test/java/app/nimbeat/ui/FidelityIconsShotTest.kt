package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Lado app de la lámina F2 (44 del prototipo + 18 propios). Solo corre con NIMBEAT_SHOTS=1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h1160dp-xxhdpi", application = android.app.Application::class)
class FidelityIconsShotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun iconSheet() {
        assumeTrue(System.getenv("NIMBEAT_SHOTS") == "1")
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(ThemeMode.LIGHT) }
        try {
            compose.setContent { NimbeatTheme { IconBoard() } }
            compose.waitForIdle()
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val dir = File(System.getProperty("user.dir"), "build/fidelity-icons").apply { mkdirs() }
            File(dir, "app-icons.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { ui.changeThemeMode(ThemeMode.SYSTEM) }
    }
}

@Composable
private fun IconBoard() {
    Box(Modifier.fillMaxSize().background(Nb.bg)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Iconos", style = NbType.screenTitle, color = Nb.ink)
            Text("F2 · 44 del prototipo · 18 propios redibujados", style = NbType.secondary)
            IconSection("DEL PROTOTIPO · 44")
            IconGrid(FidelityIconVectors.byName)
            Spacer(Modifier.height(2.dp))
            IconSection("PROPIOS DE LA APP · 18")
            IconGrid(FidelityAppIcons.byName)
        }
    }
}

@Composable
private fun IconSection(text: String) = Text(text, style = NbType.overline, color = Nb.muted)

@Composable
private fun IconGrid(icons: Map<String, ImageVector>) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (row in icons.entries.chunked(4)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (entry in row) IconCell(entry.key, entry.value, Modifier.weight(1f))
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun IconCell(name: String, vector: ImageVector, modifier: Modifier = Modifier) {
    Column(modifier.height(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(vector, null, tint = Nb.ink, modifier = Modifier.size(28.dp))
        Text(name, style = NbType.badge.copy(fontSize = 9.sp, letterSpacing = 0.sp), color = Nb.muted,
            textAlign = TextAlign.Center, maxLines = 1)
    }
}
