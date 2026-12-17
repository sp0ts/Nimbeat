package app.nimbeat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Íconos de transporte propios (24 × 24), para no sumar la biblioteca completa de íconos de Material.
object TransportIcons {
    private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(fill = SolidColor(Color.Black), pathBuilder = block).build()

    val Play = icon("play") { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
    val Pause = icon("pause") {
        moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
        moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
    }
    val Next = icon("next") {
        moveTo(6f, 6f); lineTo(14.5f, 12f); lineTo(6f, 18f); close()
        moveTo(16f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(16f, 18f); close()
    }
    val Previous = icon("previous") {
        moveTo(18f, 6f); lineTo(9.5f, 12f); lineTo(18f, 18f); close()
        moveTo(6f, 6f); lineTo(8f, 6f); lineTo(8f, 18f); lineTo(6f, 18f); close()
    }
    val Stop = icon("stop") { moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close() }
}

/** Íconos de línea de la maqueta (D-121): trazos SVG de 24 × 24 que se tiñen con el color del texto. */
object LineIcons {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private fun icon(name: String, width: Float, vararg d: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        d.forEach {
            b.addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        return b.build()
    }

    val Home = icon("inicio", 1.8f, "M3 11 12 4l9 7v9H15v-6H9v6H3z")
    val Library = icon("biblioteca", 1.8f, "M5 4v16M10 4v16M15 5l4 15")
    val Playing = icon("reproduciendo", 2f, "M5 10v4M9 6v12M13 9v6M17 4v16M21 10v4")
    val Search = icon("buscar", 1.8f, circle(11f, 11f, 7f), "m20 20-4-4")
    val You = icon("tú", 1.8f, circle(12f, 8f, 4f), "M4.5 20a7.5 7.5 0 0 1 15 0")
    val Settings = icon("ajustes", 1.8f, "M4 7h9M19 7h1M4 17h3M13 17h7", circle(16f, 7f, 2.5f), circle(10f, 17f, 2.5f))
    val Back = icon("volver", 2f, "M15 5l-7 7 7 7")
    val Chevron = icon("abrir", 2.2f, "M9 6l6 6-6 6")
    val Cloud = icon("nube", 1.8f, "M7 18h10a4 4 0 0 0 .5-8A6 6 0 0 0 6 9.5 4.3 4.3 0 0 0 7 18z")
    val Phone = icon("telefono", 1.8f, "M9 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M11 18h2")
    val Plus = icon("agregar", 2f, "M12 5v14M5 12h14")
    val Dac = icon("dac", 1.8f, "M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", circle(15f, 12f, 2.5f), "M7 10h3M7 14h3")
    val Server = icon("servidor", 1.8f, "M5 4h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M5 14h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z", "M8 7h.01M8 17h.01")
    val Network = icon("carpeta de red", 1.8f, "M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", "M12 15v3", "M6 20h12", circle(12f, 20f, 0.6f))
    val Folder = icon("carpeta", 1.8f, "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Close = icon("cerrar", 2f, "M6 6l12 12M18 6 6 18")
    val Cast = icon("transmitir", 1.8f, "M3 8V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6", "M3 12a8 8 0 0 1 8 8", "M3 16a4 4 0 0 1 4 4", "M3 20h.01")
    val Speaker = icon("parlante", 1.8f, "M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", circle(12f, 14f, 3.5f), "M12 7v.01")
    val Check = icon("elegido", 2.2f, "M5 12.5l4.5 4.5L19 7.5")
    val Lock = icon("fijada", 2f, "M6 11h12v9H6z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    val Shuffle = icon("aleatorio", 1.9f, "M4 7h3c4 0 6 10 10 10h3", "M4 17h3c1.6 0 2.8-1.6 3.9-3.6M13.2 9.6C14.2 8 15.4 7 17 7h3", "M18 4l3 3-3 3", "M18 14l3 3-3 3")
    val Repeat = icon("repetir", 1.9f, "M4 11V9a2 2 0 0 1 2-2h13", "M16 4l3 3-3 3", "M20 13v2a2 2 0 0 1-2 2H5", "M8 20l-3-3 3-3")
    val RepeatOne = icon("repetir una", 1.9f, "M4 11V9a2 2 0 0 1 2-2h13", "M16 4l3 3-3 3", "M20 13v2a2 2 0 0 1-2 2H5", "M8 20l-3-3 3-3", "M11.5 10.5 12.5 10v4.5")
    val Volume = icon("volumen", 1.8f, "M4 10v4h4l5 4V6L8 10z", "M16 9a4 4 0 0 1 0 6", "M18.5 6.5a8 8 0 0 1 0 11")
    val Handle = icon("mover", 2f, "M5 9h14M5 15h14")
    val More = icon("mas", 2.4f, "M12 5.5v.01M12 12v.01M12 18.5v.01")
    val Up = icon("subir", 2f, "M6 15l6-6 6 6")
    val Down = icon("bajar", 2f, "M6 9l6 6 6-6")
    val Edit = icon("cambiar nombre", 1.8f, "M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16z", "M13.5 6.5l4 4")
    val Sort = icon("ordenar", 1.8f, "M4 7h10M4 12h7M4 17h4", "M17 5v14", "M14 16l3 3 3-3")
    val Lyrics = icon("letras", 1.8f, "M4 5h16v11H9l-5 4z", "M8 9h8M8 12h5")
    val Queue = icon("cola", 1.8f, "M4 6h12M4 11h12M4 16h7", "M15 14v6l5-3z")
    val Eq = icon("ecualizador", 1.8f, "M6 4v6M6 14v6M12 4v2M12 10v10M18 4v10M18 18v2M4 12h4M10 8h4M16 16h4")
    val Note = icon("nota", 1.8f, circle(7f, 17.5f, 2.8f), circle(17f, 15.5f, 2.8f), "M9.8 17.5V6l10-2v11.5")
    val Link = icon("enlace", 1.9f, "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1")
    val Refresh = icon("actualizar", 1.9f, "M20 11a8 8 0 0 0-14.6-4.5L4 8", "M4 4v4h4", "M4 13a8 8 0 0 0 14.6 4.5L20 16", "M20 20v-4h-4")
    val Image = icon("imagen", 1.8f, "M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", circle(9f, 9f, 1.6f), "M20 16l-5-5-9 9")
    val Minus = icon("quitar", 2f, circle(12f, 12f, 9f), "M8 12h8")
    val Download = icon("descargar", 1.9f, "M12 4v11", "M7 10l5 5 5-5", "M5 20h14")
    val Share = icon("compartir", 1.8f, "M12 15V4", "M8 8l4-4 4 4", "M5 13v6a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-6")
    val Heart = icon("me gusta", 2f, "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z")
    val Unified = icon("biblioteca unificada", 2f, circle(6f, 5f, 2.2f), circle(6f, 19f, 2.2f), circle(18f, 12f, 2.2f), "M8 6.2c4 1.3 5 4 7.8 5.3M8 17.8c4-1.3 5-4 7.8-5.3")
    // Sellos de calidad (D-128): diseños propios, no el logo oficial "Hi-Res Audio".
    val HiRes = icon("alta resolución", 2.4f, "M3 15h3v-4h3V6h3v8h3v-3h3v4h3")
    val DsdBars = icon("DSD", 2f, "M3 12h2M7 8v8M11 5v14M15 8v8M19 11v2")
    val Disc = icon("calidad CD", 2f, circle(12f, 12f, 9f), circle(12f, 12f, 2.5f))
    /** Tidal: tres rombos, sin el logo de la marca. */
    val Tidal = icon("Tidal", 1.8f, "M4 9l3-3 3 3-3 3z", "M10 9l3-3 3 3-3 3z", "M16 9l3-3 3 3-3 3z", "M10 15l3-3 3 3-3 3z")
    val Dice = icon("al azar", 1.8f, "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z", "M9 9h.01M15 9h.01M9 15h.01M15 15h.01")
}

/** El corazón lleno de Me gusta (D-127). */
val HeartFilled: ImageVector = ImageVector.Builder("me gusta", 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"), fill = SolidColor(Color.Black),
        stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round).build()
