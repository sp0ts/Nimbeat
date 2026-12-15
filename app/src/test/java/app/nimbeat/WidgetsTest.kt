package app.nimbeat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.nimbeat.library.db.AnalysisEntity
import app.nimbeat.player.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Widgets (D-142) y el texto del análisis (D-140). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h760dp-xxhdpi", application = android.app.Application::class)
class WidgetsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun emptyStateOpensTheApp() {
        val s = Widgets.state(Player(context))
        assertTrue(s.empty)
        assertEquals("Nada sonando", s.title)
    }

    @Test fun widgetsRender() {
        val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 90, 60)) }
        val playing = Widgets.State("Infeliz", "Arcángel", "Historias de un Capricornio", "FLAC · 24/96", true, art, false)
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(40, 52, 70)); setPadding(24, 24, 24, 24) }
        for ((w, s) in listOf(WidgetSmall() to playing, WidgetLarge() to playing, WidgetSmall() to Widgets.state(Player(context)))) {
            val v = w.views(context, s).apply(context, FrameLayout(context))
            col.addView(v, LinearLayout.LayoutParams(1000, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 30 })
        }
        col.measure(View.MeasureSpec.makeMeasureSpec(1048, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        col.layout(0, 0, col.measuredWidth, col.measuredHeight)
        val titles = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) titles += v.text.toString(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(col)
        assertTrue(titles.toString(), titles.count { it == "Infeliz" } == 2 && "FLAC · 24/96" in titles && "Nada sonando" in titles)
        val bmp = Bitmap.createBitmap(col.width, col.height, Bitmap.Config.ARGB_8888)
        col.draw(Canvas(bmp))
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "60-widgets.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun analysisText() {
        val p = Player(context)
        fun a(mqa: Int = 0, rate: Int = 0, studio: Boolean = false, up: Boolean = false, lossy: Boolean = false, padded: Boolean = false, bits: Int = 24, cut: Int = 0) =
            AnalysisEntity(1, "r", mqa, rate, studio, up, lossy, padded, bits, cut, 0)
        assertEquals("MQA Studio · original 96 kHz", p.analysisText(a(mqa = 5, rate = 96000, studio = true)))
        assertTrue(p.analysisText(a(up = true, cut = 22000)).startsWith("Hi-Res dudoso: corte en 22"))
        assertTrue(p.analysisText(a(lossy = true, cut = 16500)).contains("MP3 o AAC"))
        assertTrue(p.analysisText(a(padded = true, bits = 16)).contains("Bits reales: 16"))
        assertTrue(p.analysisText(a(cut = 47000)).startsWith("Sin señales de falso Hi-Res"))
    }
}
