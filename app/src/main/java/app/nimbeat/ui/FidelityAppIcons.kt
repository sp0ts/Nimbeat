package app.nimbeat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Los 18 iconos propios que no tienen par en el prototipo. Se redibujan en el mismo lenguaje del JSON: viewBox 24,
 * contorno, trazo 1,8, extremos y uniones redondeadas (F2).
 */
internal object FidelityAppIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        return b.build()
    }

    val settings = icon("settings", "M4 7h8M16 7h4M4 17h4M12 17h8", circle(16f, 7f, 2f), circle(8f, 17f, 2f))
    val network = icon("network", "M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
        "M12 15v3", "M6 20h12", "M12 20h.01")
    val speaker = icon("speaker", "M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        circle(12f, 14f, 3.5f), "M12 7v.01")
    val repeatOne = icon("repeat-one", "M4 11V9a2 2 0 0 1 2-2h13", "M16 4l3 3-3 3", "M20 13v2a2 2 0 0 1-2 2H5",
        "M8 20l-3-3 3-3", "M11.5 10.5 12.5 10v4.5")
    val up = icon("up", "M6 15l6-6 6 6")
    val edit = icon("edit", "M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16z", "M13.5 6.5l4 4")
    val sort = icon("sort", "M4 7h10M4 12h7M4 17h4", "M17 5v14", "M14 16l3 3 3-3")
    val note = icon("note", circle(7f, 17.5f, 2.8f), circle(17f, 15.5f, 2.8f), "M9.8 17.5V6l10-2v11.5")
    val image = icon("image", "M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z",
        circle(9f, 9f, 1.6f), "M20 16l-5-5-9 9")
    val minus = icon("minus", circle(12f, 12f, 9f), "M8 12h8")
    val share = icon("share", "M12 15V4", "M8 8l4-4 4 4", "M5 13v6a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-6")
    val unified = icon("unified", circle(6f, 5f, 2.2f), circle(6f, 19f, 2.2f), circle(18f, 12f, 2.2f),
        "M8 6.2c4 1.3 5 4 7.8 5.3M8 17.8c4-1.3 5-4 7.8-5.3")
    val hiRes = icon("hi-res", "M3 13h2v-3h2v6h2V6h2v12h2v-7h2v5h2v-3h2")
    val dsdBars = icon("dsd", "M3 12h2M7 8v8M11 5v14M15 8v8M19 11v2")
    val disc = icon("disc", circle(12f, 12f, 9f), circle(12f, 12f, 2.5f))
    val tidal = icon("tidal", "M4 9l3-3 3 3-3 3z", "M10 9l3-3 3 3-3 3z", "M16 9l3-3 3 3-3 3z", "M10 15l3-3 3 3-3 3z")
    val dice = icon("dice", "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z",
        "M9 9h.01M15 9h.01M9 15h.01M15 15h.01")
    val stop = icon("stop", "M8 5h8a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z")

    val byName: Map<String, ImageVector> = linkedMapOf(
        "Settings" to settings, "Network" to network, "Speaker" to speaker, "RepeatOne" to repeatOne, "Up" to up,
        "Edit" to edit, "Sort" to sort, "Note" to note, "Image" to image, "Minus" to minus, "Share" to share,
        "Unified" to unified, "HiRes" to hiRes, "DsdBars" to dsdBars, "Disc" to disc, "Tidal" to tidal, "Dice" to dice,
        "Stop" to stop,
    )
}
