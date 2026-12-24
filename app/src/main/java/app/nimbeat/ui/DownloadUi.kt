package app.nimbeat.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.DownloadEstimate
import app.nimbeat.library.DownloadQuality
import app.nimbeat.library.Library
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone

/**
 * Descargar un álbum o una playlist (D-148): se elige la calidad viendo cuánto ocuparía cada una. Si algunas ya están
 * descargadas en otra calidad, se puede pasarlas también a la elegida. [onDownloaded] recibe la calidad con que se bajó (la
 * playlist recuerda la suya).
 */
@Composable
internal fun DownloadSheet(library: Library, title: String, trackIds: List<Long>, initial: DownloadQuality, onDownloaded: (DownloadQuality) -> Unit = {}) {
    val sheets = LocalSheets.current
    var chosen by remember { mutableStateOf(initial) }
    var replace by remember { mutableStateOf(false) }
    val estimates by produceState<Map<DownloadQuality, DownloadEstimate>?>(null) {
        value = DownloadQuality.entries.associateWith { library.estimateDownload(trackIds, it) }
    }
    val e = estimates?.get(chosen)
    SheetTitle(title)
    Column(Modifier.selectableGroup()) {
        DownloadQuality.entries.forEach { q ->
            val size = estimates?.get(q)?.let { if (it.tracks == 0) "—" else if (it.bytes < 1L shl 20) "< 1 MB" else "≈ " + bytes(it.bytes) }
            RadioRow(q.uiLabel, q == chosen, { chosen = q }, Modifier.padding(vertical = 4.dp), q.uiDetail, minHeight = 44.dp, trailing = size)
        }
    }
    if (e == null) StatusLine(str(R.string.dl_calculating), tone = StatusTone.Scan)
    else {
        SheetText((if (e.tracks == 0) str(R.string.dl_nothing_left) else qty(R.plurals.dl_songs_to_get, e.tracks, thousands(e.tracks))) +
            (if (e.already > 0) str(R.string.dl_already_x, e.already) else "") + if (e.tracks > 0) "\n" + str(R.string.dl_size_approx) else "")
        if (e.otherQuality > 0) SheetSwitch(str(R.string.dl_convert_x, qty(R.plurals.dl_downloaded_ones, e.otherQuality, thousands(e.otherQuality)), chosen.uiLabel),
            replace, { replace = it }, str(R.string.dl_other_quality))
    }
    SheetButton(str(R.string.download), {
        // En el alcance de las descargas: esta hoja se cierra ahora y el suyo se cancelaría antes de leer la base.
        library.downloads.enqueueIds(trackIds, chosen, replace)
        sheets.close()
        onDownloaded(chosen)
    }, enabled = e != null && (e.tracks > 0 || (replace && e.otherQuality > 0)), icon = LineIcons.Download)
}
