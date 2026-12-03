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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player

@Composable
fun HomeScreen(player: Player, onCopy: () -> Unit, onShare: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) player.open(uri)
    }
    var info by remember { mutableStateOf<Player.Output?>(null) }
    var showLog by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("Nimbeat", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("Versión de desarrollo · motor de la fase 1a", color = Nocturno.Muted, fontSize = 13.sp)
            }

            NowPlaying(player, onPick = { picker.launch(arrayOf("audio/*", "application/octet-stream", "*/*")) })

            player.message?.let { Banner(it, Nocturno.Warn) }
            player.warning?.let { Banner(it, Nocturno.Warn) }

            Card("Salida") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Player.Output.entries.forEachIndexed { i, o ->
                        SegmentedButton(
                            selected = player.output == o, enabled = !player.busy,
                            onClick = { player.selectOutput(o) },
                            shape = SegmentedButtonDefaults.itemShape(i, Player.Output.entries.size),
                        ) { Text(o.label, maxLines = 1) }
                    }
                }
                Row(verticalAlignment = Alignment.Top) {
                    Text(player.output.hint, color = Nocturno.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                    InfoDot { info = player.output }
                }
                if (player.output == Player.Output.EXCLUSIVE) {
                    Text(player.dacName?.let { "DAC en exclusivo: $it" } ?: "El DAC se toma al reproducir (Android pedirá permiso la primera vez).",
                        fontSize = 13.sp, color = if (player.dacName != null) Nocturno.Good else Nocturno.Muted)
                    if (player.source?.dsd == true) {
                        Text("DSD", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            Player.DsdPref.entries.forEachIndexed { i, d ->
                                SegmentedButton(
                                    selected = player.dsdPref == d, enabled = !player.playing,
                                    onClick = { player.dsdPref = d },
                                    shape = SegmentedButtonDefaults.itemShape(i, Player.DsdPref.entries.size),
                                ) { Text(d.label, maxLines = 1) }
                            }
                        }
                        Text("Automático usa DSD nativo si el DAC lo anuncia y si no, DoP.", color = Nocturno.Muted, fontSize = 12.sp)
                    }
                }
            }

            SignalPath(player.path)

            player.live?.let { live ->
                Card("En vivo") { Mono(live.line) }
            }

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
            Spacer(Modifier.height(24.dp))
        }
    }

    info?.let { o ->
        AlertDialog(
            onDismissRequest = { info = null },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Entendido") } },
            title = { Text(o.label) },
            text = { Text(explain(o), lineHeight = 20.sp) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlaying(player: Player, onPick: () -> Unit) {
    val src = player.source
    Card(null) {
        if (src == null) {
            Text("Elige un archivo de audio del teléfono", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("FLAC, ALAC, WAV, AIFF, APE, WavPack, MP3, AAC, Opus, Vorbis, DSF o DFF.", color = Nocturno.Muted, fontSize = 13.sp)
        } else {
            Text(src.name, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(src.codec)
                Pill(if (src.dsd) "DSD${src.dsdMultiple}" else "${src.bits} bit")
                if (!src.dsd) Pill(Player.khz(src.sampleRate))
                Pill(when (src.channels) { 1 -> "mono"; 2 -> "estéreo"; else -> "${src.channels} canales" })
                Pill(if (src.lossless) "sin pérdida" else "${src.bitrate / 1000} kbps")
            }
            val played = player.live?.played ?: 0.0
            val total = src.seconds.coerceAtLeast(0.001)
            LinearProgressIndicator(
                progress = { (played / total).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                color = Nocturno.Primary, trackColor = Nocturno.SurfaceHigh,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(played), fontSize = 12.sp, color = Nocturno.Muted)
                Text(time(src.seconds), fontSize = 12.sp, color = Nocturno.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (player.playing) {
                Button(onClick = { player.stop() }) { Text("■  Detener") }
            } else {
                Button(enabled = src != null && !player.busy, onClick = { player.play() }) { Text("▶  Reproducir") }
            }
            OutlinedButton(enabled = !player.busy, onClick = onPick) { Text(if (src == null) "Elegir archivo" else "Otro archivo") }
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
    Player.Output.EXCLUSIVE ->
        "Nimbeat le habla directo al DAC por USB, sin pasar por Android. Es la máxima calidad: bit-perfect, " +
        "todas las frecuencias del DAC, DSD nativo y DoP.\n\nMientras Nimbeat tenga el DAC, las otras apps y las " +
        "notificaciones suenan por el teléfono. Al cambiar a otra salida, Android solo vuelve a usar el DAC " +
        "después de desconectar y conectar el cable."
    Player.Output.SHARED ->
        "El audio va por Android, pero Nimbeat le pide que abra el DAC a la frecuencia y resolución del archivo. " +
        "Así no hay remuestreo y el DAC sigue disponible para las otras apps.\n\nNo es bit-perfect: pasa por el " +
        "mezclador de Android. Deja el volumen de Android al 100 % y controla el volumen con el DAC. " +
        "Las frecuencias que Android no ofrece se remuestrean y el DSD todavía no se puede usar aquí (llega en la parte 1c)."
    Player.Output.SYSTEM ->
        "La salida normal de Android: altavoz, audífonos con cable, Bluetooth o el DAC, según lo que tenga elegido " +
        "el sistema. Android mezcla con las otras apps y puede cambiar la frecuencia."
}

private fun time(s: Double): String {
    val t = s.toLong().coerceAtLeast(0)
    return "%d:%02d".format(t / 60, t % 60)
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
