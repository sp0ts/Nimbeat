package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.SourceColors
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Muestrario de tokens F1 (05-fidelidad §6 y §7). Solo corre con NIMBEAT_SHOTS=1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w390dp-h1120dp-xxhdpi", application = android.app.Application::class)
class FidelityTokenShotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun lightTokens() = capture(ThemeMode.LIGHT, "light")
    @Test fun darkTokens() = capture(ThemeMode.DARK, "dark")

    private fun capture(mode: ThemeMode, prefix: String) {
        assumeTrue(System.getenv("NIMBEAT_SHOTS") == "1")
        val ui = UiSettings(compose.activity).apply { finishSetup(); changeThemeMode(mode) }
        Nb.mesh = CoverColor.meshFrom(Color(0xFF8E2A33), mode == ThemeMode.DARK)
        try {
            compose.setContent { NimbeatTheme { TokenBoard(mode) } }
            compose.waitForIdle()
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val dir = File(System.getProperty("user.dir"), "build/fidelity-tokens").apply { mkdirs() }
            File(dir, "$prefix-tokens.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            Nb.mesh = null
            ui.changeThemeMode(ThemeMode.SYSTEM)
        }
    }
}

@Composable
private fun TokenBoard(mode: ThemeMode) {
    val dark = mode == ThemeMode.DARK
    val s = if (dark) Schemes.Dark else Schemes.Light
    AmbientBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Ambient tokens", style = NbType.screenTitle, color = Nb.ink)
            Text("F1 · ${if (dark) "Oscuro" else "Claro"} · valores del prototipo", style = NbType.secondary)

            TokenSection("COLOR")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("bg" to s.bg, "ink" to s.ink, "muted" to s.muted, "sheet" to s.sheet).forEach { (n, c) ->
                    Swatch(n, c, Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("glass" to s.glass, "glassLine" to s.glassLine, "chip" to s.chip, "skeleton" to s.skeleton).forEach { (n, c) ->
                    Swatch(n, c, Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("okBg" to s.okBg, "warnBg" to s.warnBg, "badBg" to s.badBg, "barDark" to s.barDark).forEach { (n, c) ->
                    Swatch(n, c, Modifier.weight(1f))
                }
            }

            val glassShape = RoundedCornerShape(22.dp)
            Column(
                Modifier.fillMaxWidth().clip(glassShape).nbGlass(glassShape).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("GlassCard · 22 dp · radio 20 dp · Haze", style = NbType.cardTitle, color = Nb.ink)
                Text("primary ${Color(s.ink.toArgb()).hex()}  ·  onPrimary ${Color(s.onInk.toArgb()).hex()}", style = NbType.secondary)
            }

            TokenSection("FUENTES · 8 COLORES")
            val names = listOf("Dropbox", "Red", "Phone", "Tidal", "Server", "+5", "+6", "+7")
            for (row in 0..1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in 0..3) {
                        val index = row * 4 + i
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(Nb.sourceColor(index)))
                            Text(names[index], style = NbType.badge, color = Nb.ink)
                            Text("%06X".format((if (dark) SourceColors.DARK else SourceColors.LIGHT)[index] and 0xFFFFFF), style = NbType.badge, color = Nb.muted, fontSize = 9.sp)
                        }
                    }
                }
            }

            TokenSection("TIPOGRAFÍA")
            Text("Library", style = NbType.screenTitle, color = Nb.ink)
            Text("Canción Animal", style = NbType.albumTitle, color = Nb.ink)
            Text("Un millón de años luz", style = NbType.playerTitle, color = Nb.ink)
            Text("Keep listening", style = NbType.section, color = Nb.ink)
            Text("Your library", style = NbType.cardTitle, color = Nb.ink)
            Text("Dreams  ·  rowTitle 15/20 Bold", style = NbType.rowTitle, color = Nb.ink)
            Text("15/22 Medium · texto de cuerpo", style = NbType.body, color = Nb.ink)
            Text("13/18 Medium · texto secundario", style = NbType.secondary)
            Text("13.5 Bold · chip      14.5 ExtraBold · button", style = NbType.button, color = Nb.ink)
            Text("SETTINGS · OUTPUTS · PLAYING", style = NbType.overline, color = Nb.muted)
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun TokenSection(text: String) {
    Text(text, style = NbType.overline, color = Nb.muted, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Swatch(name: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(color).border(1.dp, Nb.line, RoundedCornerShape(10.dp)))
        Text(name, style = NbType.badge, color = Nb.ink)
        Text("%08X".format(color.toArgb()).takeLast(6), style = NbType.badge, color = Nb.muted, fontSize = 9.sp)
    }
}

private fun Color.hex() = "%08X".format(toArgb())
