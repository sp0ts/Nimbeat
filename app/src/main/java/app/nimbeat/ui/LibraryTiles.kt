package app.nimbeat.ui

import app.nimbeat.R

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.scan.ScanState

/**
 * Selector de bibliotecas (D-127): la unificada con su icono propio y, al lado, cada fuente con su cantidad
 * y el progreso del escaneo; al final, str(R.string.lt_add). Lo usan Inicio y Biblioteca.
 */
@Composable
internal fun LibraryTiles(
    sources: List<SourceRow>, total: Int, selected: Long?, scans: Map<Long, ScanState>,
    onSelect: (Long) -> Unit, onAdd: () -> Unit,
) {
    // Filtros por fuente con su cantidad (D-157, L-1): chips de una línea en vez de tarjetas, para dejarle la pantalla a la música.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SourceChip(LineIcons.Unified, Nb.accent, str(R.string.lt_all), thousands(total), str(R.string.lt_all_sources) + qty(R.plurals.songs, total, thousands(total)),
            selected == 0L, null) { onSelect(0) }
        sources.forEach { s ->
            val unit = if (s.kind == SourceKind.TIDAL) qty(R.plurals.songs, s.files, thousands(s.files)) else qty(R.plurals.files, s.files, thousands(s.files))
            SourceChip(kindIcon(s.kind), Nb.sourceColor(s), tileTitle(s), thousands(s.files), "${libraryName(s)}: $unit",
                selected == s.id, scans[s.id]?.takeIf { it.running }) { onSelect(s.id) }
        }
        SourceChip(LineIcons.Plus, Nb.muted, str(R.string.lt_add), null, str(R.string.lt_add_source), false, null, dashed = true, onClick = onAdd)
    }
}

@Composable
private fun SourceChip(
    icon: ImageVector, tint: Color, name: String, count: String?, description: String, on: Boolean, scan: ScanState?,
    dashed: Boolean = false, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.height(44.dp).clip(shape)
            .background(if (on) Nb.selected else if (dashed) Color.Transparent else Nb.surface)
            .border(1.dp, if (on) tint.copy(alpha = .6f) else Nb.line, shape)
            .clickable(role = Role.Tab, onClickLabel = description, onClick = onClick)
            .semantics { selected = on }
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.text else Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp))
        when {
            // Escaneando: el avance en la misma pastilla.
            scan != null -> Text(if (scan.total > 0) "${scan.done * 100 / scan.total} %" else "…", fontSize = 12.sp, fontFamily = Mono, color = tint, maxLines = 1)
            count != null -> Text(count, fontSize = 12.sp, fontFamily = Mono, color = Nb.muted, maxLines = 1)
        }
    }
}

/** En la tarjeta: el tipo arriba ("Dropbox", "Teléfono", "Tidal") y la carpeta debajo, en hasta dos líneas, para que no se corte. */
private fun tileTitle(s: SourceRow) = s.label?.takeIf { it.isNotBlank() } ?: kindName(s.kind)
private fun tileFolder(s: SourceRow) = when (s.kind) {
    SourceKind.DROPBOX -> s.name.substringAfter(" · ", "").substringAfterLast('/').ifEmpty { str(R.string.lt_all_dropbox) }
    SourceKind.TIDAL -> str(R.string.lt_your_account)
    in SourceKind.SERVERS -> s.name
    in SourceKind.NETWORK -> s.name.substringBefore(" · ")
    else -> s.name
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

@Composable
internal fun QualityFilters(quality: QualityFilter, offline: Boolean, onQuality: (QualityFilter) -> Unit, onOffline: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QualityFilter.entries.forEach { q -> Chip(androidx.compose.ui.res.stringResource(q.label), quality == q) { onQuality(q) } }
        Chip(androidx.compose.ui.res.stringResource(app.nimbeat.R.string.lib_offline_title), offline, onOffline)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.onAccent else Nb.soft, maxLines = 1,
        // 44 dp de alto para tocar (E11): la pastilla visible queda igual y el resto es margen transparente.
        modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }
            .padding(vertical = 7.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Nb.accent else Nb.surface)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
