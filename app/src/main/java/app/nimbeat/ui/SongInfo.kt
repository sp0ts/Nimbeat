package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.CopyDetails
import app.nimbeat.library.SongDetails
import app.nimbeat.library.db.LyricsSource
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.tidal.TTrack
import app.nimbeat.library.tidal.TidalQuality
import app.nimbeat.player.Player
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Metadatos de una canción (D-144), al mantenerla presionada o desde ⋮ › Información: las etiquetas y, por cada
 * copia (teléfono, Dropbox, Tidal, servidores…), su archivo, calidad y si está descargada. La primera copia es la que suena.
 */
@Composable
internal fun SongInfoDialog(d: SongDetails, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(d.track.title, color = Nb.text, fontWeight = FontWeight.ExtraBold, maxLines = 2) },
        text = { SongInfoContent(d) },
        confirmButton = { TextButton(onDismiss) { Text(str(R.string.close), color = Nb.accent, fontWeight = FontWeight.Bold) } },
    )
}

/**
 * Información de una canción del catálogo de Tidal (mantenerla presionada): si ya está en la biblioteca ([details]), lo
 * mismo que [SongInfoDialog]; si no, lo que dice Tidal de ella.
 */
@Composable
internal fun TidalTrackInfoDialog(t: TTrack, details: SongDetails?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(t.title, color = Nb.text, fontWeight = FontWeight.ExtraBold, maxLines = 2) },
        text = {
            val d = details
            if (d != null) SongInfoContent(d) else Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel(str(R.string.info_in_catalog))
                InfoRow(str(R.string.sort_title), t.title)
                InfoRow(str(R.string.sort_artist), t.artists.joinToString(", "))
                InfoRow(str(R.string.sort_album), t.album)
                InfoRow(str(R.string.info_album_artist), t.albumArtist)
                InfoRow(str(R.string.info_disc_track), listOf(t.disc, t.number).joinToString(" · ") { if (it > 0) "$it" else "—" })
                InfoRow(str(R.string.sort_year), t.year?.takeIf { it > 0 }?.toString())
                InfoRow(str(R.string.info_duration), t.durationSec.takeIf { it > 0 }?.let { Player.time(it.toDouble()) })
                InfoRow("ISRC", t.isrc)
                InfoRow(str(R.string.info_quality), tidalQuality(t.quality, t.hiRes).let { listOf(it.tier.label, it.format, it.detail).filter { x -> x.isNotEmpty() }.joinToString(" · ") })
                InfoRow(str(R.string.info_tidal_id), t.id.toString())
                InfoRow(str(R.string.td_in_library), if (t.streamable) str(R.string.info_not_in_lib) else str(R.string.td_not_in_country))
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(str(R.string.close), color = Nb.accent, fontWeight = FontWeight.Bold) } },
    )
}

@Composable
internal fun SongInfoContent(d: SongDetails) {
    val t = d.track
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(str(R.string.info_tags))
        InfoRow(str(R.string.sort_title), t.title)
        InfoRow(str(R.string.sort_artist), t.artist)
        InfoRow(str(R.string.sort_album), t.album)
        InfoRow(str(R.string.info_album_artist), t.albumArtist)
        InfoRow(str(R.string.info_disc_track), listOf(t.disc, t.number).joinToString(" · ") { if (it > 0) "$it" else "—" })
        InfoRow(str(R.string.sort_year), t.year.takeIf { it > 0 }?.toString())
        InfoRow(str(R.string.info_genre), t.genre)
        InfoRow(str(R.string.info_duration), t.durationMs.takeIf { it > 0 }?.let { Player.time(it / 1000.0) })
        InfoRow("ISRC", t.isrc)
        InfoRow("MusicBrainz", t.mbRecording)
        InfoRow(str(R.string.info_lyrics), d.lyrics?.let(::lyricsName))
        d.copies.forEachIndexed { n, c -> CopyBlock(c, first = n == 0, count = d.copies.size) }
    }
}

@Composable
private fun CopyBlock(c: CopyDetails, first: Boolean, count: Int) {
    val i = c.instance
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SourceMark(c.sourceKind)
        Text(c.sourceName, color = Nb.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
        if (first && count > 1) Text("SUENA ESTA", fontFamily = Mono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Nb.onAccent,
            modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Nb.accent).padding(horizontal = 6.dp, vertical = 2.dp))
        c.analysis?.takeIf { it.mqa >= 2 }?.let { a -> AnalysisTag(mqa = true, studio = a.mqaStudio) }
    }
    if (c.sourceKind == SourceKind.TIDAL) {
        val audio = c.tidalQuality?.actual
        InfoRow(str(R.string.info_requested_quality), c.tidalQuality?.requested?.let(TidalQuality::label))
        InfoRow(str(R.string.info_received_format), audio?.codec)
        InfoRow(str(R.string.step_rate), audio?.sampleRate?.takeIf { it > 0 }?.let(::rate))
        InfoRow("Bits", audio?.bitDepth?.takeIf { it > 0 }?.let { "$it bit" })
        InfoRow(str(R.string.info_average_bitrate), audio?.averageKbps?.takeIf { it > 0 }?.let {
            if (audio.estimatedAverage) "≈$it kbps" else "$it kbps"
        })
    } else {
        qualityOf(i.sampleRate, i.bitDepth, i.format in listOf("DSF", "DFF"), i.format, i.bitrateKbps)?.let { q ->
            Row(Modifier.padding(vertical = 2.dp)) { SongQuality(q) }
        }
        InfoRow(str(R.string.info_format), listOfNotNull(i.format.ifBlank { null }, channels(i.channels)).joinToString(" · "))
        InfoRow(str(R.string.step_rate), i.sampleRate.takeIf { it > 0 }?.let(::rate))
        InfoRow("Bits", i.bitDepth.takeIf { it > 0 }?.let { if (i.format in listOf("DSF", "DFF")) "1 (DSD)" else "$it bit" })
        InfoRow(str(R.string.info_bitrate), i.bitrateKbps.takeIf { it > 0 }?.let { "$it kbps" })
        InfoRow(str(R.string.info_size), i.size.takeIf { it > 0 }?.let(::bytes))
    }
    c.analysis?.takeIf { it.mqa >= 2 }?.let { a ->
        InfoRow("MQA", (if (a.mqaStudio) "MQA Studio" else "MQA") + (if (a.mqaRate > 0) str(R.string.info_mqa_original, rate(a.mqaRate)) else ""))
    }
    InfoRow(if (c.sourceKind == SourceKind.TIDAL) str(R.string.info_tidal_id) else str(R.string.info_path), if (c.sourceKind == SourceKind.TIDAL) i.location else i.path)
    InfoRow(str(R.string.ts_offline), when {
        c.sourceKind == SourceKind.LOCAL -> str(R.string.lib_group_phone)
        c.offline -> str(R.string.np_downloaded) + c.offlineNote.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
        c.sourceKind == SourceKind.TIDAL -> str(R.string.info_tidal_streaming)
        else -> str(R.string.info_not_downloaded)
    })
    if (i.fromPath) InfoRow(str(R.string.info_data), str(R.string.info_from_path))
    InfoRow(str(R.string.info_added), SimpleDateFormat("d MMM yyyy, HH:mm", app.nimbeat.ui.UiText.locale).format(Date(i.scannedAt)))
}

@Composable
private fun InfoRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, color = Nb.muted, fontSize = 12.sp, modifier = Modifier.width(118.dp))
        Text(value, color = Nb.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

private fun rate(hz: Int) = if (hz >= 1_000_000) "DSD${hz / 44100}" else
    (if (hz % 1000 == 0) "${hz / 1000}" else String.format(Locale("es"), "%.1f", hz / 1000.0)) + " kHz"
private fun channels(n: Int) = when (n) { 0 -> null; 1 -> "mono"; 2 -> str(R.string.info_stereo); else -> str(R.string.info_channels, n) }
private fun lyricsName(source: String) = when (source) {
    LyricsSource.EMBEDDED -> str(R.string.info_lyrics_embedded)
    LyricsSource.FILE -> str(R.string.info_lyrics_lrc)
    LyricsSource.TIDAL -> "Tidal"
    LyricsSource.LRCLIB -> "LRCLIB"
    LyricsSource.USER -> str(R.string.info_lyrics_user)
    LyricsSource.NONE -> str(R.string.info_lyrics_removed)
    else -> source
}
