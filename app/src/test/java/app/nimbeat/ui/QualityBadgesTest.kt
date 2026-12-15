package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import app.nimbeat.library.db.AlbumRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Sellos de calidad (D-128): niveles bien elegidos y las portadas con la etiqueta y la franja. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class QualityBadgesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun tiers() {
        assertEquals(Quality.Tier.HIRES, qualityOf(96000, 24, false, "FLAC", 0)?.tier)
        assertEquals(Quality.Tier.HIRES, qualityOf(44100, 24, false, "ALAC", 0)?.tier)   // 24/44,1 cuenta (D-128)
        assertEquals(Quality.Tier.CD, qualityOf(44100, 16, false, "FLAC", 0)?.tier)
        assertEquals(Quality.Tier.DSD, qualityOf(2822400, 1, true, "DSF", 0)?.tier)
        val lossy = qualityOf(44100, 0, false, "MP3", 320)!!
        assertEquals(Quality.Tier.LOSSY, lossy.tier); assertEquals("320k", lossy.detail)
        // Copias mezcladas: manda la sin pérdida.
        assertEquals("FLAC", qualityOf(44100, 16, false, "MP3,FLAC", 320)?.format)
        assertEquals("24/96", qualityOf(96000, 24, false, "FLAC", 0)?.detail)
    }

    @Test fun covers() {
        fun album(id: Long, title: String, rate: Int, bits: Int, dsd: Boolean, formats: String, kbps: Int = 0) =
            AlbumRow(id, title, "Artista", 2000, null, 10, rate, bits, dsd, formats = formats, kbps = kbps)
        val albums = listOf(
            album(1, "Hi-Res 24/96", 96000, 24, false, "FLAC"),
            album(2, "DSD64", 2822400, 1, true, "DSF"),
            album(3, "Calidad CD", 44100, 16, false, "FLAC"),
            album(4, "Con pérdida", 44100, 0, false, "MP3", 320),
            album(5, "Hi-Res 24/44,1", 44100, 24, false, "ALAC"),
            album(6, "Mixto", 88200, 24, false, "MP3,FLAC", 320),
        )
        compose.setContent {
            NimbeatTheme {
                Column(Modifier.fillMaxSize().background(Nb.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    albums.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { a -> Column(Modifier.weight(1f)) { AlbumTile(a) {} } }
                        }
                    }
                    listOf(albums[0], albums[1], albums[2], albums[3]).forEach { a ->
                        qualityOf(a.rate, a.bits, a.dsd, a.formats, a.kbps)?.let { SongQuality(it) }
                    }
                    // Análisis (D-140): MQA y Hi-Res dudoso.
                    qualityOf(48000, 24, false, "FLAC", 0)?.let { SongQuality(it, mqa = true) }
                    qualityOf(96000, 24, false, "FLAC", 0)?.let { SongQuality(it, doubt = true) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Hi-Res FLAC 24/96", substring = true, useUnmergedTree = true)
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "40-sellos.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
