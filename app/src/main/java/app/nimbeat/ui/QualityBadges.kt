package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.tidal.TidalAudioFormat
import java.util.Locale

/**
 * Calidad de un álbum o una canción para los sellos (D-128). Hi-Res = todo lo que supera a un CD
 * (más de 16 bits o más de 48 kHz); si un álbum mezcla calidades, cuenta la más alta.
 */
internal data class Quality(val tier: Tier, val format: String, val detail: String) {
    enum class Tier(val label: String) { HIRES("HI-RES"), DSD("DSD"), CD("CD"), LOSSY(""), UNCLASSIFIED("") }
}

/** Orden para elegir el formato que se muestra cuando hay copias en varios. */
private val FORMAT_ORDER = listOf("DSF", "DFF", "FLAC", "ALAC", "WAV", "W64", "AIFF", "APE", "WV", "TTA", "OPUS", "AAC", "OGG", "MP3")

internal fun qualityOf(rate: Int, bits: Int, dsd: Boolean, formats: String?, kbps: Int): Quality? {
    val list = formats.orEmpty().split(',').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }
    val lossless = dsd || list.any { it in Library.LOSSLESS }
    val pool = if (lossless) list.filter { it in Library.LOSSLESS } else list
    val format = pool.minByOrNull { FORMAT_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
        ?.let { if (it == "OPUS") "Opus" else it } ?: if (dsd) "DSD" else ""
    return when {
        dsd -> Quality(Quality.Tier.DSD, format, qualityLabel(rate, bits, true))
        list.isEmpty() && rate <= 0 -> null
        !lossless -> Quality(Quality.Tier.LOSSY, format, if (kbps > 0) "${kbps}k" else "")
        hiRes(rate, bits, false) -> Quality(Quality.Tier.HIRES, format, qualityLabel(rate, bits, false))
        else -> Quality(Quality.Tier.CD, format, qualityLabel(rate, bits, false))
    }
}

internal fun TidalAudioFormat.badge(cover: Boolean = false): Quality {
    val tier = when {
        codec !in Library.LOSSLESS -> Quality.Tier.LOSSY
        hiRes(sampleRate, bitDepth, false) -> Quality.Tier.HIRES
        bitDepth > 0 && sampleRate > 0 -> Quality.Tier.CD
        else -> Quality.Tier.UNCLASSIFIED
    }
    val detail = listOfNotNull(
        codec.takeIf { !cover && tier.label.isNotEmpty() },
        if (sampleRate > 0) qualityLabel(sampleRate, bitDepth, false) else bitDepth.takeIf { it > 0 }?.let { "$it bit" },
        averageKbps.takeIf { it > 0 && !cover }?.let { if (estimatedAverage) "≈$it kbps" else "$it kbps" },
    ).joinToString(" · ")
    return Quality(tier, codec, detail)
}

private val GoldTop = Color(0xFFF6DD92)
private val GoldBottom = Color(0xFFC9963A)
private val Dsd = Color(0xFFB9A3E8)
private val Silver = Color(0xFFECF0F6)
private val Lossy = Color(0xFF8D859E)
private val Ink = Color(0xFF15121C)

/** Color del nivel: borde de la franja y texto del formato. */
internal fun Quality.Tier.color(): Color = when (this) {
    Quality.Tier.HIRES -> Color(0xFFE8C26A)
    Quality.Tier.DSD -> Dsd
    Quality.Tier.CD -> Color(0xFFD5DBE4)
    Quality.Tier.LOSSY, Quality.Tier.UNCLASSIFIED -> Lossy
}

private fun Quality.Tier.icon(): ImageVector? = when (this) {
    Quality.Tier.HIRES -> LineIcons.HiRes
    Quality.Tier.DSD -> LineIcons.DsdBars
    Quality.Tier.CD -> LineIcons.Disc
    Quality.Tier.LOSSY, Quality.Tier.UNCLASSIFIED -> null
}

private fun Quality.Tier.fill(): Brush = when (this) {
    Quality.Tier.HIRES -> Brush.linearGradient(listOf(GoldTop, GoldBottom))
    Quality.Tier.DSD -> SolidColor(Dsd)
    Quality.Tier.CD -> SolidColor(Silver.copy(alpha = .94f))
    Quality.Tier.LOSSY, Quality.Tier.UNCLASSIFIED -> SolidColor(Color(0xFF2A2535))
}

private fun Quality.spoken() = listOf(if (tier == Quality.Tier.LOSSY) str(R.string.qb_lossy) else tier.label.lowercase(Locale.ROOT).replace("hi-res", "Hi-Res"), format, detail)
    .filter { it.isNotEmpty() }.joinToString(" ")

/** La etiqueta del nivel (sello A): HI-RES, DSD o CD. Con pérdida muestra el formato apagado. */
@Composable
internal fun QualityTag(q: Quality, height: Dp = 20.dp) {
    val icon = q.tier.icon()
    val label = q.tier.label.ifEmpty { q.format }
    Row(
        Modifier.height(height).clip(RoundedCornerShape(6.dp)).background(q.tier.fill()).padding(start = 5.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val ink = if (q.tier.label.isEmpty()) Color(0xFFB7AEC7) else Ink
        icon?.let { Icon(it, null, tint = ink, modifier = Modifier.size(height * .6f)) }
        val size = (height.value * .46f).sp
        Text(label, fontSize = size, lineHeight = size, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp, color = ink, maxLines = 1,
            style = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)))
    }
}

/**
 * Sellos sobre una portada (A + B, D-128): la etiqueta del nivel arriba a la izquierda y, abajo, una franja
 * con el formato a la izquierda (color del nivel) y la calidad a la derecha. Con pérdida no lleva etiqueta.
 */
@Composable
internal fun BoxScope.CoverBadges(q: Quality?, compact: Boolean = false) {
    q ?: return
    Box(Modifier.matchParentSize().semantics { contentDescription = q.spoken() })
    if (q.tier.label.isNotEmpty()) {
        Box(Modifier.align(Alignment.TopStart).padding(if (compact) 6.dp else 8.dp).shadow(3.dp, RoundedCornerShape(6.dp))) {
            QualityTag(q, if (compact) 18.dp else 22.dp)
        }
    }
    val c = q.tier.color()
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (compact) 22.dp else 26.dp).background(Color(0xB80C0A12))) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(c))
        Row(Modifier.matchParentSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(q.format, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .8.sp, color = c, maxLines = 1, modifier = Modifier.weight(1f))
            Text(q.detail, fontSize = 10.sp, fontFamily = Mono, color = Color(0xFFECE8F4), maxLines = 1)
        }
    }
}

/** MQA según el análisis (D-140, D-145), en verde azulado. Es un sello propio, no el logo de MQA. */
@Composable
internal fun AnalysisTag(mqa: Boolean, height: Dp = 18.dp, studio: Boolean = false) {
    if (!mqa) return
    val size = (height.value * .46f).sp
    val style = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (mqa) Box(Modifier.height(height).clip(RoundedCornerShape(6.dp)).background(MqaColor).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(if (studio) "MQA STUDIO" else "MQA", fontSize = size, lineHeight = size, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp, color = Ink, maxLines = 1, style = style)
        }
    }
}

internal val MqaColor = Color(0xFF5FD4C4)

/** En la fila de una canción: la etiqueta y la calidad (y MQA si el análisis lo encontró, D-145). */
@Composable
internal fun SongQuality(q: Quality, mqa: Boolean = false) {
    Row(Modifier.padding(end = 8.dp).semantics(mergeDescendants = true) {
            contentDescription = q.spoken() + (if (mqa) ", MQA" else "")
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        QualityTag(q, 18.dp)
        AnalysisTag(mqa, 18.dp)
        if (q.detail.isNotEmpty()) Text(q.detail, fontFamily = Mono, fontSize = 10.sp, color = Nb.soft, maxLines = 1)
    }
}
