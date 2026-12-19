package app.nimbeat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Generado desde appOnly de docs/rediseno/fidelidad/iconos.json. No editar a mano. */
internal object FidelityAppIcons {
    private fun icon(name: String, vararg paths: FidelityIconPath): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { p -> b.addPath(addPathNodes(p.data), stroke = SolidColor(Color.Black), strokeLineWidth = p.width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
        return b.build()
    }

    val settings = icon("settings", FidelityIconPath("M4 7h8M16 7h4M4 17h4M12 17h8"), FidelityIconPath("M14 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"), FidelityIconPath("M6 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"))
    val network = icon("network", FidelityIconPath("M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM12 15v3M6 20h12M12 20h.01"))
    val speaker = icon("speaker", FidelityIconPath("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z"), FidelityIconPath("M8.5 14a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0"), FidelityIconPath("M12 7v.01"))
    val repeatOne = icon("repeat-one", FidelityIconPath("M4 11V9a2 2 0 0 1 2-2h13M16 4l3 3-3 3M20 13v2a2 2 0 0 1-2 2H5M8 20l-3-3 3-3M11.5 10.5 12.5 10v4.5"))
    val up = icon("up", FidelityIconPath("M6 15l6-6 6 6"))
    val edit = icon("edit", FidelityIconPath("M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16zM13.5 6.5l4 4"))
    val sort = icon("sort", FidelityIconPath("M4 7h10M4 12h7M4 17h4M17 5v14M14 16l3 3 3-3"))
    val note = icon("note", FidelityIconPath("M4.2 17.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0"), FidelityIconPath("M14.2 15.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0"), FidelityIconPath("M9.8 17.5V6l10-2v11.5"))
    val image = icon("image", FidelityIconPath("M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z"), FidelityIconPath("M7.4 9a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0"), FidelityIconPath("M20 16l-5-5-9 9"))
    val minus = icon("minus", FidelityIconPath("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0"), FidelityIconPath("M8 12h8"))
    val share = icon("share", FidelityIconPath("M12 15V4M8 8l4-4 4 4M5 13v6a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-6"))
    val unified = icon("unified", FidelityIconPath("M3.8 5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M3.8 19a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M15.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M8 6.2c4 1.3 5 4 7.8 5.3M8 17.8c4-1.3 5-4 7.8-5.3"))
    val hiRes = icon("hi-res", FidelityIconPath("M4 6v12M10 6v12M4 12h6M13 18V6h3.2a3.3 3.3 0 0 1 0 6.6H13m3.5 0L20 18"))
    val disc = icon("disc", FidelityIconPath("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0"), FidelityIconPath("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0"))
    val tidal = icon("tidal", FidelityIconPath("M9.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M7.8 7.8a6 6 0 0 0 0 8.4M16.2 7.8a6 6 0 0 1 0 8.4M5 5a10 10 0 0 0 0 14M19 5a10 10 0 0 1 0 14"))
    val dsdBars = icon("dsd", FidelityIconPath("M3 12h2M7 8v8M11 5v14M15 8v8M19 11v2"))
    val dice = icon("dice", FidelityIconPath("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3zM9 9h.01M15 9h.01M9 15h.01M15 15h.01"))
    val stop = icon("stop", FidelityIconPath("M8 5h8a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z"))

    val byName: Map<String, ImageVector> = linkedMapOf(
        "Settings" to settings,
        "Network" to network,
        "Speaker" to speaker,
        "RepeatOne" to repeatOne,
        "Up" to up,
        "Edit" to edit,
        "Sort" to sort,
        "Note" to note,
        "Image" to image,
        "Minus" to minus,
        "Share" to share,
        "Unified" to unified,
        "HiRes" to hiRes,
        "Disc" to disc,
        "Tidal" to tidal,
        "DsdBars" to dsdBars,
        "Dice" to dice,
        "Stop" to stop
    )
}
