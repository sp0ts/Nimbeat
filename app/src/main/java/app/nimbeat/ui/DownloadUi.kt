package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.DownloadEstimate
import app.nimbeat.library.DownloadQuality
import app.nimbeat.library.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que ocupa cada calidad, en una línea corta: "Opus 160 kbps". */
internal fun qualityShort(q: DownloadQuality): String = when (q) {
    DownloadQuality.MAX -> str(R.string.dl_original)
    DownloadQuality.MID -> "FLAC 16 bits"
    DownloadQuality.LOW -> "Opus 160 kbps"
}

/** Una fila con un círculo de selección, el nombre de la calidad, su detalle y, si se sabe, el tamaño. */
@Composable
internal fun QualityRow(q: DownloadQuality, selected: Boolean, size: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) Nb.accent.copy(alpha = .12f) else Nb.surface)
        .clickable(role = Role.RadioButton, onClickLabel = q.uiLabel, onClick = onClick)
        .semantics { this.selected = selected }.padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(18.dp).clip(CircleShape).border(2.dp, if (selected) Nb.accent else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(8.dp).clip(CircleShape).background(Nb.accent))
        }
        Column(Modifier.weight(1f)) {
            Text(q.uiLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text(q.uiDetail, fontSize = 12.sp, lineHeight = 16.sp, color = Nb.soft)
        }
        if (size != null) Text(size, fontFamily = Mono, fontSize = 12.sp, color = if (selected) Nb.text else Nb.muted)
    }
}

/**
 * Descargar un álbum o una playlist (D-148): se elige la calidad viendo cuánto ocuparía cada una.
 * Si algunas ya están descargadas en otra calidad, se puede pasarlas también a la elegida.
 */
@Composable
internal fun DownloadDialog(
    library: Library, title: String, trackIds: List<Long>, initial: DownloadQuality,
    onDownload: (DownloadQuality, replace: Boolean) -> Unit, onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(initial) }
    var replace by remember { mutableStateOf(false) }
    val estimates by produceState<Map<DownloadQuality, DownloadEstimate>?>(null, trackIds) {
        value = DownloadQuality.entries.associateWith { library.estimateDownload(trackIds, it) }
    }
    val e = estimates?.get(chosen)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Nb.surface,
        title = { Text(title, color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DownloadQuality.entries.forEach { q ->
                    val size = estimates?.get(q)?.let { if (it.tracks == 0) "—" else if (it.bytes < 1L shl 20) "< 1 MB" else "≈ " + bytes(it.bytes) }
                    QualityRow(q, q == chosen, size) { chosen = q }
                }
                Spacer(Modifier.height(6.dp))
                when {
                    e == null -> Text(str(R.string.dl_calculating), fontSize = 12.sp, color = Nb.muted)
                    else -> {
                        Text(buildString {
                            append(if (e.tracks == 0) str(R.string.dl_nothing_left) else qty(R.plurals.dl_songs_to_get, e.tracks, thousands(e.tracks)))
                            if (e.already > 0) append(str(R.string.dl_already_x, e.already))
                        }, fontSize = 12.sp, color = Nb.soft)
                        if (e.tracks > 0) Text(str(R.string.dl_size_approx), fontSize = 11.sp, color = Nb.muted)
                    }
                }
                if (e != null && e.otherQuality > 0) Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = str(R.string.dl_convert_too)) { replace = !replace }
                    .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).border(2.dp, if (replace) Nb.accent else Nb.muted, RoundedCornerShape(5.dp))
                        .background(if (replace) Nb.accent else Nb.surface), contentAlignment = Alignment.Center) {
                        if (replace) Icon(LineIcons.Check, null, tint = Nb.onAccent, modifier = Modifier.size(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.dl_convert_x, qty(R.plurals.dl_downloaded_ones, e.otherQuality, thousands(e.otherQuality)), chosen.uiLabel), fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, color = Nb.text)
                        Text(str(R.string.dl_other_quality), fontSize = 12.sp, color = Nb.soft)
                    }
                }
            }
        },
        confirmButton = {
            TextAction(str(R.string.download), { onDownload(chosen, replace) },
                enabled = e != null && (e.tracks > 0 || (replace && e.otherQuality > 0)))
        },
        dismissButton = { TextAction(str(R.string.cancel), onDismiss, color = Nb.muted) },
    )
}

/** Abre [DownloadDialog] y pone en la cola lo elegido; [remember] guarda la calidad (p. ej. la de la playlist). */
@Composable
internal fun DownloadDialogHost(
    library: Library, title: String, trackIds: List<Long>?, initial: DownloadQuality,
    onClose: () -> Unit, remember: (DownloadQuality) -> Unit = {},
) {
    if (trackIds == null) return
    DownloadDialog(library, title, trackIds, initial, onDownload = { q, replace ->
        // En el alcance de las descargas: este diálogo se cierra ahora y su alcance se cancelaría antes de leer la base.
        library.downloads.enqueueIds(trackIds, q, replace)
        onClose()
        remember(q)
    }, onDismiss = onClose)
}
