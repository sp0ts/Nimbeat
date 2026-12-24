package app.nimbeat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [ArtImage] en el mismo sitio de la composición (como en el minirreproductor): al cambiar de ruta nunca queda la portada anterior. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class ArtImageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var path by mutableStateOf<String?>(null)
    private var placeholder = 0

    @Before fun clear() = artCache.evictAll()

    /** Portada lisa puesta ya en la caché: Robolectric no decodifica imágenes fuera del hilo principal. */
    private fun cover(name: String, color: Int): String {
        val p = "/portadas/$name.png"
        artCache.put("$p@300", Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.asImageBitmap())
        return p
    }

    private fun show(first: String?) {
        path = first
        compose.setContent {
            NimbeatTheme {
                placeholder = Nb.surface2.toArgb()
                ArtImage(path, Modifier.fillMaxSize(), corner = 0.dp)
            }
        }
    }

    private fun change(to: String?) {
        compose.runOnIdle { path = to }
        compose.waitForIdle()
    }

    /** Color dibujado abajo a la izquierda, lejos de las esquinas y de la nota del marcador. */
    private fun shown(): Int {
        compose.waitForIdle()
        return compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            bmp.getPixel(view.width / 4, view.height * 3 / 4)
        }
    }

    @Test fun otherCover() {
        val red = cover("roja", Color.RED)
        val blue = cover("azul", Color.BLUE)
        show(red)
        assertEquals(Color.RED, shown())
        change(blue)
        assertEquals(Color.BLUE, shown())
        change(red)
        assertEquals(Color.RED, shown())
    }

    @Test fun noCover() {
        val red = cover("roja", Color.RED)
        show(red)
        assertEquals(Color.RED, shown())
        change(null)
        assertEquals(placeholder, shown())
        change(red)
        assertEquals(Color.RED, shown())
    }

    @Test fun coverNotLoaded() {
        val red = cover("roja", Color.RED)
        show(red)
        assertEquals(Color.RED, shown())
        // No está en la caché ni existe el archivo: se queda el marcador.
        change("/portadas/no-existe.png")
        assertEquals(placeholder, shown())
    }
}
