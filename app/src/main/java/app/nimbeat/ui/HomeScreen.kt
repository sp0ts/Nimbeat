package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player

@Composable
fun HomeScreen(player: Player, onCopy: () -> Unit, onShare: () -> Unit) {
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) player.loadFolder(uri)
    }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) player.loadFiles(uris)
    }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            Modifier.fillMaxSize().safeDrawingPadding(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column {
                    Text("Nimbeat", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Versión de desarrollo · motor de la fase 1c", color = Nocturno.Muted, fontSize = 13.sp)
                }
            }
            item {
                NowPlaying(
                    player,
                    onFolder = { folderPicker.launch(null) },
                    onFiles = { filesPicker.launch(arrayOf("audio/*", "application/octet-stream")) },
                )
            }
            player.message?.let { item { Banner(it, Nocturno.Warn) } }
            player.warning?.let { item { Banner(it, Nocturno.Warn) } }
            item { OutputCard(player) { o -> info = o.label to explain(o) } }
            item { VolumeCard(player) { m -> info = "Volumen en exclusivo" to explainVolume() } }
            item { SignalPath(player.path) }
            player.live?.let { live -> item { Card("En vivo") { Mono(live.line) } } }

            if (player.queue.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Cola · ${player.queue.size} pistas", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showQueue = !showQueue }) { Text(if (showQueue) "Ocultar" else "Mostrar") }
                    }
                }
                if (showQueue) {
                    itemsIndexed(player.queue, key = { i, t -> "$i:${t.uri}" }) { i, t ->
                        QueueRow(i, t, current = i == player.index, playing = player.playing) { player.playIndex(i) }
                    }
                }
            }

            item {
                Card("Informe") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onCopy) { Text("Copiar informe") }
                        OutlinedButton(onClick = onShare) { Text("Compartir") }
                    }
                    TextButton(onClick = { showLog = !showLog }) {
                        Text(if (showLog) "Ocultar registro" else "Ver registro (${player.log.size})")
                    }
                    AnimatedVisibility(showLog) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            player.log.asReversed().take(40).forEach { Mono(it) }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    info?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { info = null },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Entendido") } },
            title = { Text(title) },
            text = { Text(body, lineHeight = 20.sp) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlaying(player: Player, onFolder: () -> Unit, onFiles: () -> Unit) {
    val src = player.source
    val track = player.current
    Card(null) {
        if (track == null) {
            Text("Elige una carpeta o archivos del teléfono", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("FLAC, ALAC, WAV, AIFF, APE, WavPack, MP3, AAC, Opus, Vorbis, DSF o DFF. Las pistas se ordenan por carpeta y nombre.",
                color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        } else {
            Text("Pista ${player.index + 1} de ${player.queue.size}" + (if (track.folder.isNotEmpty()) " · ${track.folder}" else ""),
                color = Nocturno.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val m = player.meta[track.uri]
            Text(m?.title ?: track.name, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            listOfNotNull(m?.artist, m?.album).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), color = Nocturno.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (src != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(src.codec)
                    Pill(if (src.dsd) "DSD${src.dsdMultiple}" else "${src.bits} bit")
                    if (!src.dsd) Pill(Player.khz(src.sampleRate))
                    Pill(when (src.channels) { 1 -> "mono"; 2 -> "estéreo"; else -> "${src.channels} canales" })
                    Pill(if (src.lossless) "sin pérdida" else "${src.bitrate / 1000} kbps")
                }
            }
            SeekBar(player)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            val enabled = track != null && !player.busy
            RoundButton(TransportIcons.Previous, "Anterior", enabled, big = false) { player.previous() }
            RoundButton(if (player.playing && !player.paused) TransportIcons.Pause else TransportIcons.Play,
                if (player.playing && !player.paused) "Pausa" else "Reproducir", enabled, big = true) { player.togglePause() }
            RoundButton(TransportIcons.Next, "Siguiente", enabled && player.index + 1 < player.queue.size, big = false) { player.next() }
            RoundButton(TransportIcons.Stop, "Detener", player.playing || player.suspended, big = false) { player.stop() }
        }
        if (player.suspended) Text("En pausa larga: la salida se cerró para ahorrar batería. Al reanudar se vuelve a abrir en el mismo punto.",
            color = Nocturno.Muted, fontSize = 12.sp)
        player.gaplessNext?.let { g ->
            if (player.playing) Text(
                if (g) "La siguiente pista se encadena sin pausa (gapless)." else "La siguiente pista tiene otro formato: la salida se reabre entre ambas.",
                color = if (g) Nocturno.Good else Nocturno.Muted, fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !player.busy, onClick = onFolder) { Text("Carpeta") }
            OutlinedButton(enabled = !player.busy, onClick = onFiles) { Text("Archivos") }
        }
    }
}

@Composable
private fun SeekBar(player: Player) {
    val live = player.live
    val duration = (live?.duration?.takeIf { it > 0 } ?: player.source?.seconds ?: 0.0).coerceAtLeast(0.001)
    val position = player.positionSeconds()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: (position / duration).toFloat().coerceIn(0f, 1f)
    Slider(
        value = shown,
        onValueChange = { dragging = it },
        onValueChangeFinished = { dragging?.let { player.seek(it * duration) }; dragging = null },
        enabled = player.source != null && !player.busy,
        colors = SliderDefaults.colors(thumbColor = Nocturno.Primary, activeTrackColor = Nocturno.Primary, inactiveTrackColor = Nocturno.SurfaceHigh),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(Player.time(shown * duration), fontSize = 12.sp, color = Nocturno.Muted)
        Text(Player.time(duration), fontSize = 12.sp, color = Nocturno.Muted)
    }
}

/** Salida · Avanzado (D-115): reloj del DAC a mano, para DAC que no cumplen el estándar. Plegado por defecto. */
@Composable
private fun AdvancedClock(player: Player) {
    var open by remember { mutableStateOf(player.clockChoice >= 0) }
    Text((if (open) "▾ " else "▸ ") + "Avanzado (experimental)" + if (player.clockChoice >= 0) " · reloj a mano" else "",
        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (player.clockChoice >= 0) Nocturno.Warn else Nocturno.Muted,
        modifier = Modifier.clickable { open = !open })
    if (!open) return
    Text("Reloj del DAC", fontSize = 13.sp)
    val opts = listOf(-1) + player.dacClocks
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        opts.forEachIndexed { i, id ->
            SegmentedButton(
                selected = player.clockChoice == id, enabled = !player.busy,
                onClick = { player.selectClock(id) },
                shape = SegmentedButtonDefaults.itemShape(i, opts.size),
            ) { Text(if (id < 0) "Auto" else "$id", maxLines = 1, fontSize = 13.sp) }
        }
    }
    Text("Nimbeat encuentra solo el reloj de la reproducción. Cámbialo solo si este DAC suena mal a alguna frecuencia " +
        "y Auto no lo resuelve: la elección se guarda para este modelo de DAC.", color = Nocturno.Muted, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
private fun OutputCard(player: Player, onInfo: (Player.Output) -> Unit) {
    Card("Salida") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Player.Output.entries.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = player.output == o, enabled = !player.busy,
                    onClick = { player.selectOutput(o) },
                    shape = SegmentedButtonDefaults.itemShape(i, Player.Output.entries.size),
                ) { Text(o.short, maxLines = 1, fontSize = 13.sp) }
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            Text(player.output.hint, color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
            InfoDot { onInfo(player.output) }
        }
        if (player.output == Player.Output.AUTO) {
            Text(if (player.autoExclusive) "Ahora en exclusivo" + (player.dacName?.let { ": $it" } ?: "") + ". Vuelve a compartido al reconectar el cable."
                 else "Ahora en compartido. Pasa a exclusivo con DSD o con frecuencias que Android no ofrece.",
                fontSize = 13.sp, color = if (player.autoExclusive) Nocturno.Good else Nocturno.Muted)
        }
        val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
        if (player.output == Player.Output.EXCLUSIVE) {
            Text(player.dacName?.let { "DAC en exclusivo: $it" } ?: "El DAC se toma al reproducir (Android pedirá permiso la primera vez).",
                fontSize = 13.sp, color = if (player.dacName != null) Nocturno.Good else Nocturno.Muted)
        }
        if (exclusiveNow && player.dacClocks.size > 1) AdvancedClock(player)
        if (exclusiveNow || player.output == Player.Output.AUTO) {
            if (player.source?.dsd == true) {
                Text("DSD", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Player.DsdPref.entries.forEachIndexed { i, d ->
                        SegmentedButton(
                            selected = player.dsdPref == d, enabled = !player.playing,
                            onClick = { player.setDsdPreference(d) },
                            shape = SegmentedButtonDefaults.itemShape(i, Player.DsdPref.entries.size),
                        ) { Text(d.label, maxLines = 1) }
                    }
                }
                Text("Automático usa DSD nativo si el DAC lo anuncia y si no, DoP. Se aplica al reproducir.", color = Nocturno.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VolumeCard(player: Player, onInfo: (Player.VolumeMode) -> Unit) {
    Card("Volumen") {
        val control = player.volumeControl
        val value = if (control == Player.VolumeControl.ANDROID) player.androidVolume else player.exclusiveVolume
        Slider(
            value = value,
            onValueChange = { player.setVolume(it) },
            onValueChangeFinished = { player.commitVolume() },
            enabled = control != Player.VolumeControl.FIXED,
            colors = SliderDefaults.colors(thumbColor = Nocturno.Primary, activeTrackColor = Nocturno.Primary, inactiveTrackColor = Nocturno.SurfaceHigh),
        )
        Text(player.volumeText(), fontSize = 13.sp, lineHeight = 18.sp,
            color = if (control == Player.VolumeControl.FIXED) Nocturno.Warn else Nocturno.Muted)
        val usesExclusive = player.output == Player.Output.EXCLUSIVE || player.output == Player.Output.AUTO
        if (usesExclusive) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("En exclusivo", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                InfoDot { onInfo(player.volumeMode) }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Player.VolumeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = player.volumeMode == m, enabled = !player.busy,
                        onClick = { player.selectVolumeMode(m) },
                        shape = SegmentedButtonDefaults.itemShape(i, Player.VolumeMode.entries.size),
                    ) { Text(m.label, maxLines = 1, fontSize = 13.sp) }
                }
            }
            Text(player.volumeMode.hint, color = Nocturno.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun QueueRow(i: Int, t: Player.Track, current: Boolean, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (current) Nocturno.SurfaceHigh else Nocturno.Surface, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (current && playing) "▸" else "${i + 1}", color = if (current) Nocturno.Primary else Nocturno.Muted,
            fontSize = 13.sp, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, color = if (current) Nocturno.Text else Nocturno.Text.copy(alpha = 0.85f))
            if (t.folder.isNotEmpty()) Text(t.folder, fontSize = 11.sp, color = Nocturno.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SignalPath(path: Player.Path?) {
    Card("Ruta de señal") {
        if (path == null) {
            Text("Aparece al reproducir: muestra cada paso desde el archivo hasta el DAC.", color = Nocturno.Muted, fontSize = 13.sp)
            return@Card
        }
        path.level?.let { level ->
            val color = when (level.tone) {
                Player.Tone.GOOD -> Nocturno.Good
                Player.Tone.WARN -> Nocturno.Warn
                Player.Tone.NEUTRAL -> Nocturno.Muted
            }
            Row(
                Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(level.label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
        path.note?.let { Text(it, color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp) }
        Column {
            path.stages.forEachIndexed { i, s ->
                Row {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(18.dp)) {
                        Box(Modifier.padding(top = 5.dp).size(9.dp).background(Nocturno.Primary, CircleShape))
                        if (i < path.stages.lastIndex) Box(Modifier.width(2.dp).height(34.dp).background(Nocturno.SurfaceHigh))
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.padding(bottom = 6.dp)) {
                        Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(s.detail, color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
    }
}

private fun explain(o: Player.Output) = when (o) {
    Player.Output.AUTO ->
        "Empieza en Compartido: el DAC sigue disponible para las otras apps y Android no remuestrea lo que ofrece.\n\n" +
        "Cuando una pista lo necesita (DSD, o una frecuencia que Android no ofrece para el DAC, como 88,2 kHz en " +
        "el S24), pasa a Exclusivo para reproducirla tal cual. Desde ahí sigue en Exclusivo hasta que reconectes el " +
        "cable, porque Android no puede volver a usar el DAC antes.\n\nSin DAC USB, usa la salida del sistema."
    Player.Output.EXCLUSIVE ->
        "Nimbeat le habla directo al DAC por USB, sin pasar por Android. Es la máxima calidad: bit-perfect, " +
        "todas las frecuencias del DAC, DSD nativo y DoP.\n\nMientras Nimbeat tenga el DAC, las otras apps y las " +
        "notificaciones suenan por el teléfono. Al cambiar a otra salida, Android solo vuelve a usar el DAC " +
        "después de desconectar y conectar el cable."
    Player.Output.SHARED ->
        "El audio va por Android, pero Nimbeat le pide que abra el DAC a la frecuencia y resolución del archivo. " +
        "Así no hay remuestreo y el DAC sigue disponible para las otras apps.\n\nNo es bit-perfect: pasa por el " +
        "mezclador de Android. Deja el volumen de Android al 100 % y controla el volumen con el DAC.\n\n" +
        "Lo que Android no ofrece lo convierte Nimbeat antes de entregarlo: las frecuencias que faltan se remuestrean " +
        "con soxr en muy alta calidad y el DSD se convierte a PCM. Así Android no vuelve a remuestrear."
    Player.Output.SYSTEM ->
        "La salida normal de Android: altavoz, audífonos con cable, Bluetooth o el DAC, según lo que tenga elegido " +
        "el sistema. Android mezcla con las otras apps y puede cambiar la frecuencia. El DSD se convierte a PCM."
}

private fun explainVolume() =
    "En exclusivo Android no controla el volumen: lo maneja Nimbeat con la barra y con los botones del teléfono " +
    "(mientras la app está abierta).\n\n" +
    "Automático: si el DAC acepta volumen por USB, se le ordena al DAC y la señal llega intacta. Si no, el volumen " +
    "se aplica en Nimbeat en 64 bits con dither; al 100 % la señal pasa sin tocar (bit-perfect). El DSD nativo o DoP " +
    "queda a volumen fijo para no convertirlo.\n\n" +
    "Solo el DAC: Nimbeat nunca toca la señal. Si el DAC no acepta volumen por USB, se usa su perilla.\n\n" +
    "Software: siempre en Nimbeat. El DSD se convierte a PCM para poder bajarlo.\n\n" +
    "En Compartido y Sistema la barra mueve el volumen de Android."

@Composable
private fun RoundButton(icon: ImageVector, label: String, enabled: Boolean, big: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.size(if (big) 60.dp else 46.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (big) Nocturno.Primary else Nocturno.SurfaceHigh,
            contentColor = if (big) Color(0xFF14111B) else Nocturno.Text,
        ),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(if (big) 30.dp else 22.dp)) }
}

@Composable
private fun Card(title: String?, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Nocturno.Surface, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        content()
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, fontSize = 12.sp, color = Nocturno.Text, maxLines = 1,
        modifier = Modifier.background(Nocturno.SurfaceHigh, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
private fun InfoDot(onClick: () -> Unit) {
    Box(
        Modifier.padding(start = 8.dp).size(24.dp).border(1.dp, Nocturno.Muted, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("i", color = Nocturno.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Banner(text: String, color: Color) {
    Text(
        text, fontSize = 13.sp, lineHeight = 18.sp, color = Nocturno.Text,
        modifier = Modifier.fillMaxWidth().background(color.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(12.dp),
    )
}

@Composable
private fun Mono(text: String) {
    SelectionContainer {
        Text(
            text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
            modifier = Modifier.fillMaxWidth().background(Nocturno.SurfaceHigh, RoundedCornerShape(10.dp)).padding(10.dp),
        )
    }
}
