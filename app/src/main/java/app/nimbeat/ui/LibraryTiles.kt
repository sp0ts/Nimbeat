package app.nimbeat.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
 * y el progreso del escaneo; al final, "Agregar". Lo usan Inicio y Biblioteca.
 */
@Composable
internal fun LibraryTiles(
    sources: List<SourceRow>, total: Int, selected: Long?, scans: Map<Long, ScanState>,
    onSelect: (Long) -> Unit, onAdd: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LibraryTile(LineIcons.Unified, Nb.accent, "Unificada", "Todas", plural(total, "canción", "canciones"), selected == 0L, null) { onSelect(0) }
        sources.forEach { s ->
            LibraryTile(
                kindIcon(s.kind), kindColor(s.kind), tileTitle(s), tileFolder(s),
                if (s.kind == SourceKind.TIDAL) plural(s.files, "canción", "canciones") else plural(s.files, "archivo", "archivos"),
                selected == s.id, scans[s.id]?.takeIf { it.running },
            ) { onSelect(s.id) }
        }
        LibraryTile(LineIcons.Plus, Nb.muted, "Agregar", "Fuente", "", false, null, dashed = true, onClick = onAdd)
    }
}

@Composable
private fun LibraryTile(
    icon: ImageVector, tint: Color, name: String, folder: String, sub: String, on: Boolean, scan: ScanState?,
    dashed: Boolean = false, onClick: () -> Unit,
) {
    Column(
        Modifier.width(112.dp).clip(RoundedCornerShape(16.dp))
            .background(if (on) Nb.selected else if (dashed) Color.Transparent else Nb.surface)
            .then(if (dashed || on) Modifier.border(1.dp, if (on) tint.copy(alpha = .6f) else Nb.line, RoundedCornerShape(16.dp)) else Modifier)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(folder, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        if (scan != null) {
            val f = if (scan.total > 0) scan.done.toFloat() / scan.total else 0f
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Nb.surface2)) {
                Box(Modifier.fillMaxWidth(f.coerceIn(0.04f, 1f)).height(4.dp).background(tint))
            }
            Text(if (scan.total > 0) "${thousands(scan.done)} de ${thousands(scan.total)}" else "Buscando…", fontSize = 11.sp, color = Nb.soft, maxLines = 1)
        } else {
            Text(sub, fontSize = 11.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** En la tarjeta: el tipo arriba ("Dropbox", "Teléfono", "Tidal") y la carpeta debajo, en hasta dos líneas, para que no se corte. */
private fun tileTitle(s: SourceRow) = s.label?.takeIf { it.isNotBlank() } ?: kindName(s.kind)
private fun tileFolder(s: SourceRow) = when (s.kind) {
    SourceKind.DROPBOX -> s.name.substringAfter(" · ", "").substringAfterLast('/').ifEmpty { "Todo Dropbox" }
    SourceKind.TIDAL -> "Tu cuenta"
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
internal enum class QualityFilter(val label: String) {
    ALL("Todo"), HIRES("Hi-Res"), DSD("DSD"), CD("Calidad CD");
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
        QualityFilter.entries.forEach { q -> Chip(q.label, quality == q) { onQuality(q) } }
        Chip("Sin conexión", offline, onOffline)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.onAccent else Nb.soft, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) Nb.accent else Nb.surface)
            .clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }.padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
