package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.db.LyricsSource
import java.util.Locale

@Composable
internal fun InfoRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, color = Nb.muted, fontSize = 12.sp, modifier = Modifier.width(118.dp))
        Text(value, color = Nb.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

internal fun rate(hz: Int) = if (hz >= 1_000_000) "DSD${hz / 44100}" else
    (if (hz % 1000 == 0) "${hz / 1000}" else String.format(Locale.ROOT, "%.1f", hz / 1000.0)) + " kHz"
internal fun channels(n: Int) = when (n) { 0 -> null; 1 -> "mono"; 2 -> str(R.string.info_stereo); else -> str(R.string.info_channels, n) }
internal fun lyricsName(source: String) = when (source) {
    LyricsSource.EMBEDDED -> str(R.string.info_lyrics_embedded)
    LyricsSource.FILE -> str(R.string.info_lyrics_lrc)
    LyricsSource.TIDAL -> "Tidal"
    LyricsSource.LRCLIB -> "LRCLIB"
    LyricsSource.USER -> str(R.string.info_lyrics_user)
    LyricsSource.NONE -> str(R.string.info_lyrics_removed)
    else -> source
}
