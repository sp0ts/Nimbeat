package app.nimbeat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Generado desde docs/rediseno/fidelidad/iconos.json. No editar a mano: usar herramientas/generar-iconos.py. */
internal data class FidelityIconPath(val data: String, val width: Float = 1.8f, val filled: Boolean = false)

internal object FidelityIconVectors {
    private fun icon(name: String, vararg paths: FidelityIconPath): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { p -> b.addPath(addPathNodes(p.data), fill = if (p.filled) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = p.width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
        return b.build()
    }

    val down = icon("down", FidelityIconPath("M6 9l6 6 6-6"))
    val heart = icon("heart", FidelityIconPath("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"))
    val heartf = icon("heartf", FidelityIconPath("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", filled = true))
    val shuffle = icon("shuffle", FidelityIconPath("M4 7h3l10 10h3M4 17h3l3-3M14 10l3-3h3M18 5l2 2-2 2M18 15l2 2-2 2"))
    val prev = icon("prev", FidelityIconPath("M7 6v12M18 6l-8 6 8 6z"))
    val next = icon("next", FidelityIconPath("M17 6v12M6 6l8 6-8 6z"))
    val repeat = icon("repeat", FidelityIconPath("M5 11V9a2 2 0 0 1 2-2h11l-3-3M19 13v2a2 2 0 0 1-2 2H6l3 3"))
    val pause = icon("pause", FidelityIconPath("M9 6v12M15 6v12"))
    val play = icon("play", FidelityIconPath("M8 5l11 7-11 7z", filled = true))
    val home = icon("home", FidelityIconPath("M4 11l8-7 8 7v9h-5v-6H9v6H4z"))
    val lib = icon("lib", FidelityIconPath("M5 4v16M10 4v16M15 4l4 16"))
    val search = icon("search", FidelityIconPath("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4"))
    val filter = icon("filter", FidelityIconPath("M4 7h16M7 12h10M10 17h4"))
    val user = icon("user", FidelityIconPath("M8.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0"), FidelityIconPath("M5 20a7 7 0 0 1 14 0"))
    val lyrics = icon("lyrics", FidelityIconPath("M5 6h14M5 10h14M5 14h9M5 18h6"))
    val queue = icon("queue", FidelityIconPath("M4 6h11M4 11h11M4 16h7M17 13v7M14 17l3 3 3-3"))
    val sliders = icon("sliders", FidelityIconPath("M6 4v16M12 4v16M18 4v16"), FidelityIconPath("M3.8 14a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M9.8 8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"), FidelityIconPath("M15.8 16a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0"))
    val speaker = icon("speaker", FidelityIconPath("M5 9h3l5-4v14l-5-4H5zM16 9a4 4 0 0 1 0 6"))
    val usb = icon("usb", FidelityIconPath("M12 3v14M9 6l3-3 3 3M8 11v2l4 3 4-3v-3M12 17a2 2 0 1 0 0 4 2 2 0 0 0 0-4z"))
    val bt = icon("bt", FidelityIconPath("M7 7l10 10-5 4V3l5 4L7 17"))
    val cast = icon("cast", FidelityIconPath("M3 8V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6M3 12a8 8 0 0 1 8 8M3 16a4 4 0 0 1 4 4M3 20h.01"))
    val cloud = icon("cloud", FidelityIconPath("M7 18a4 4 0 0 1-.6-8A6 6 0 0 1 18 9a4.5 4.5 0 0 1-.5 9z"))
    val download = icon("download", FidelityIconPath("M12 4v11M7 10l5 5 5-5M5 20h14"))
    val clock = icon("clock", FidelityIconPath("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"), FidelityIconPath("M12 8v4l3 2"))
    val info = icon("info", FidelityIconPath("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"), FidelityIconPath("M12 11v5M12 8h.01"))
    val chev = icon("chev", FidelityIconPath("M10 6l6 6-6 6"))
    val back = icon("back", FidelityIconPath("M15 6l-6 6 6 6"))
    val palette = icon("palette", FidelityIconPath("M12 4a8 8 0 1 0 0 16c1.2 0 1.6-.9 1.2-1.8-.5-1 .1-2.2 1.3-2.2H17a3 3 0 0 0 3-3A8 8 0 0 0 12 4z"))
    val wrench = icon("wrench", FidelityIconPath("M14.5 5.5a4 4 0 0 0 4.8 4.8L12 17.6 9.4 20a1.8 1.8 0 0 1-2.6-2.6L9.2 15l7.2-7.3"))
    val check = icon("check", FidelityIconPath("M5 12l4.5 4.5L19 7"))
    val more = icon("more", FidelityIconPath("M12 6h.01M12 12h.01M12 18h.01", width = 3f))
    val plus = icon("plus", FidelityIconPath("M12 5v14M5 12h14"))
    val x = icon("x", FidelityIconPath("M6 6l12 12M18 6L6 18"))
    val folder = icon("folder", FidelityIconPath("M4 7a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z"))
    val phone = icon("phone", FidelityIconPath("M9 3H15A2 2 0 0 1 17 5V19A2 2 0 0 1 15 21H9A2 2 0 0 1 7 19V5A2 2 0 0 1 9 3Z"), FidelityIconPath("M11 18h2"))
    val server = icon("server", FidelityIconPath("M6 4H18A2 2 0 0 1 20 6V9A2 2 0 0 1 18 11H6A2 2 0 0 1 4 9V6A2 2 0 0 1 6 4Z"), FidelityIconPath("M6 13H18A2 2 0 0 1 20 15V18A2 2 0 0 1 18 20H6A2 2 0 0 1 4 18V15A2 2 0 0 1 6 13Z"), FidelityIconPath("M8 7.5h.01M8 16.5h.01"))
    val wave = icon("wave", FidelityIconPath("M3 12h2M7 9v6M11 5v14M15 8v8M19 11v2"))
    val drag = icon("drag", FidelityIconPath("M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01", width = 3f))
    val link = icon("link", FidelityIconPath("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"))
    val refresh = icon("refresh", FidelityIconPath("M20 11a8 8 0 0 0-14-4.5L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4.5l2-2.5M20 20v-5h-5"))
    val globe = icon("globe", FidelityIconPath("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"), FidelityIconPath("M4 12h16M12 4a12 12 0 0 1 0 16M12 4a12 12 0 0 0 0 16"))
    val play2 = icon("play2", FidelityIconPath("M8 5l11 7-11 7z"))
    val lock = icon("lock", FidelityIconPath("M7 11H17A2 2 0 0 1 19 13V18A2 2 0 0 1 17 20H7A2 2 0 0 1 5 18V13A2 2 0 0 1 7 11Z"), FidelityIconPath("M8 11V8a4 4 0 0 1 8 0v3"))
    val trash = icon("trash", FidelityIconPath("M5 7h14M10 7V5h4v2M7 7l1 13h8l1-13"))

    val byName: Map<String, ImageVector> = mapOf(
        "down" to down, "heart" to heart, "heartf" to heartf, "shuffle" to shuffle, "prev" to prev, "next" to next, "repeat" to repeat, "pause" to pause, "play" to play, "home" to home, "lib" to lib, "search" to search, "filter" to filter, "user" to user, "lyrics" to lyrics, "queue" to queue, "sliders" to sliders, "speaker" to speaker, "usb" to usb, "bt" to bt, "cast" to cast, "cloud" to cloud, "download" to download, "clock" to clock, "info" to info, "chev" to chev, "back" to back, "palette" to palette, "wrench" to wrench, "check" to check, "more" to more, "plus" to plus, "x" to x, "folder" to folder, "phone" to phone, "server" to server, "wave" to wave, "drag" to drag, "link" to link, "refresh" to refresh, "globe" to globe, "play2" to play2, "lock" to lock, "trash" to trash
    )
}
