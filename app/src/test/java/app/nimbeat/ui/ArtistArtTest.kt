package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.db.ArtistRow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Imagen de los artistas (D-129): el respaldo (último álbum, mosaico de 2 y de 4), lo elegido a mano y la inicial. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class ArtistArtTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun cover(dir: File, name: String, color: Int): String {
        val f = File(dir, "$name.png")
        val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Robolectric no decodifica imágenes fuera del hilo principal (aborta): se dejan ya en la caché de portadas.
        listOf(50, 100, 200, 600).forEach { px -> artCache.put("${f.path}@$px", bmp.asImageBitmap()) }
        return f.path
    }

    @Test fun fallbacks() {
        val dir = compose.activity.cacheDir
        val covers = listOf(Color.rgb(220, 80, 60), Color.rgb(60, 140, 220), Color.rgb(230, 190, 60), Color.rgb(90, 180, 110))
            .mapIndexed { i, c -> cover(dir, "c$i", c) }
        val chosen = cover(dir, "elegida", Color.rgb(150, 90, 200))
        val artist = ArtistRow(1, "Soda Stereo", 4, 40)
        compose.setContent {
            NimbeatTheme {
                Column(Modifier.fillMaxSize().background(Nb.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ArtistFallback.entries.forEach { fb ->
                        CompositionLocalProvider(LocalArtistArt provides ArtistArt(mapOf(1L to covers), web = false, fallback = fb)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ArtistAvatar(artist, 72.dp)
                                Text("  ${fb.label}", color = Nb.text, fontSize = 16.sp)
                            }
                        }
                    }
                    CompositionLocalProvider(LocalArtistArt provides ArtistArt(mapOf(1L to covers), web = false, fallback = ArtistFallback.MOSAIC4)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArtistAvatar(artist.copy(userPath = chosen), 72.dp)
                            Text("  Elegida a mano (pasa delante)", color = Nb.text, fontSize = 16.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArtistAvatar(ArtistRow(2, "Gustavo Cerati", 1, 1), 72.dp)
                            Text("  Sin portadas: la inicial", color = Nb.text, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(out, "41-artistas-imagen.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
