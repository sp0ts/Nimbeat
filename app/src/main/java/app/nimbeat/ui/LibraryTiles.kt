package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.scan.ScanState

/**
 * La fila de fuentes de la Biblioteca (`.chips`): «All» con el total y cada fuente con su punto de color y su cantidad (o
 * el avance mientras se actualiza). Una fuente que falló va con borde discontinuo y «error»; el motivo lo dice el aviso.
 */
@Composable
internal fun LibraryTiles(
    sources: List<SourceRow>, total: Int, selected: Long?, scans: Map<Long, ScanState>, onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier, state: ScrollState = rememberScrollState(), horizontal: Dp = 0.dp,
) {
    app.nimbeat.ui.components.SourceChips(modifier, state, horizontal) {
        app.nimbeat.ui.components.Chip(str(R.string.lt_all), selected = selected == 0L, count = thousands(total), onClick = { onSelect(0) })
        sources.forEach { s ->
            val scan = scans[s.id]?.takeIf { it.running }
            val broken = scan == null && s.lastError != null
            val count = when {
                broken -> str(R.string.home_source_failed)
                scan == null -> thousands(s.files)
                scan.total > 0 -> "${scan.done * 100 / scan.total} %"
                else -> "…"
            }
            app.nimbeat.ui.components.Chip(s.label?.takeIf { it.isNotBlank() } ?: s.name.ifBlank { kindName(s.kind) }, selected = selected == s.id, count = count,
                dotColor = Nb.sourceColor(s), dashed = broken && selected != s.id, onClick = { onSelect(s.id) })
        }
    }
}

/** Icono de cada tipo de fuente. */
internal fun kindIcon(kind: String) = when (kind) {
    SourceKind.LOCAL -> LineIcons.Phone
    SourceKind.TIDAL -> LineIcons.Tidal
    in SourceKind.SERVERS -> LineIcons.Server
    in SourceKind.NETWORK -> LineIcons.Network
    else -> LineIcons.Cloud
}

/** "Dropbox · Libreria", "Tidal", o el nombre de la carpeta del teléfono. */
internal fun libraryName(s: SourceRow) = s.label?.takeIf { it.isNotBlank() } ?: when (s.kind) {
    SourceKind.DROPBOX -> "Dropbox" + s.name.substringAfter(" · ", "").let { if (it.isEmpty() || it == "/") "" else " · " + it.substringAfterLast('/') }
    SourceKind.TIDAL -> "Tidal"
    in SourceKind.SERVERS -> kindName(s.kind).let { k -> if (s.name.equals(k, true)) k else "$k · ${s.name}" }
    in SourceKind.NETWORK -> kindName(s.kind) + " · " + s.name.substringBefore(" · ")
    else -> s.name
}

/** Filtro por calidad de la Biblioteca (D-127). */
internal enum class QualityFilter(@androidx.annotation.StringRes val label: Int) {
    ALL(app.nimbeat.R.string.search_scope_all), HIRES(app.nimbeat.R.string.quality_hires), DSD(app.nimbeat.R.string.quality_dsd), CD(app.nimbeat.R.string.quality_cd);
    fun accepts(rate: Int, bits: Int, dsd: Boolean) = when (this) {
        ALL -> true
        HIRES -> hiRes(rate, bits, dsd)
        DSD -> dsd
        CD -> !dsd && rate in 1..48000 && bits in 1..16
    }
}
