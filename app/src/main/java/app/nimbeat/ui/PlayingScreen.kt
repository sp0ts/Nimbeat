package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player

/**
 * Reproduciendo, provisional hasta la 3c (Reproductor E, D-121): portada, datos, controles, volumen, ruta de señal
 * y cola, en una sola columna. Sin nada sonando permite abrir una carpeta o archivos sueltos del teléfono.
 */
@Composable
fun PlayingScreen(player: Player, onOutputs: () -> Unit) {
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) player.loadFolder(uri)
    }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) player.loadFiles(uris)
    }
    val track = player.current
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reproduciendo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.muted, modifier = Modifier.weight(1f).padding(start = 4.dp))
                player.path?.level?.let { QualityChip(it) }
            }
        }
        if (track == null) {
            item {
                NbCard(spacing = 10.dp) {
                    Text("Nada sonando", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text("Elige algo en Biblioteca o Buscar. También puedes abrir una carpeta o archivos del teléfono sin agregarlos a la biblioteca.",
                        fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                    Actions {
                        TextAction("Abrir carpeta", { folderPicker.launch(null) }, enabled = !player.busy)
                        TextAction("Abrir archivos", { filesPicker.launch(arrayOf("audio/*", "application/octet-stream")) }, enabled = !player.busy)
                    }
                }
            }
        } else {
            item { NowPlaying(player, track) }
        }
        player.message?.let { item { Banner(it) } }
        player.warning?.let { item { Banner(it) } }
        if (track != null) item { VolumeLine(player, onOutputs) }
        item { SignalPathCard(player.path) }
        if (player.queue.isNotEmpty()) {
            item { SectionLabel("Cola · " + plural(player.queue.size, "canción", "canciones"), Modifier.padding(top = 0.dp)) }
            itemsIndexed(player.queue, key = { i, t -> "$i:${t.uri}" }) { i, t ->
                QueueRow(i, t, player.meta[t.uri] ?: t.tags, current = i == player.index, playing = player.playing) { player.playIndex(i) }
            }
        }
    }
}

@Composable
private fun NowPlaying(player: Player, track: Player.Track) {
    val src = player.source
    val m = player.meta[track.uri] ?: track.tags
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ArtImage(track.artPath, Modifier.fillMaxWidth(0.82f).aspectRatio(1f), corner = 20.dp)
        Spacer(Modifier.height(2.dp))
        Text(m?.title ?: track.name, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Nb.text, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOfNotNull(m?.artist, m?.album).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), color = Nb.soft, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (track.folder.isNotEmpty()) Text(track.folder, fontFamily = Mono, color = Nb.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (src != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoPill(src.codec)
                MonoPill(if (src.dsd) "DSD${src.dsdMultiple}" else "${src.bits} bit / ${Player.khz(src.sampleRate)}")
                if (src.channels != 2) MonoPill(if (src.channels == 1) "mono" else "${src.channels} canales")
                if (src.bitrate > 0) MonoPill("${src.bitrate / 1000} kbps")
            }
        }
        SeekBar(player)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            val enabled = !player.busy
            RoundButton(TransportIcons.Previous, "Anterior", enabled, big = false) { player.previous() }
            val playingNow = player.playing && !player.paused
            RoundButton(if (playingNow) TransportIcons.Pause else TransportIcons.Play, if (playingNow) "Pausa" else "Reproducir", enabled, big = true) { player.togglePause() }
            RoundButton(TransportIcons.Next, "Siguiente", enabled && player.index + 1 < player.queue.size, big = false) { player.next() }
            RoundButton(TransportIcons.Stop, "Detener", player.playing || player.suspended, big = false) { player.stop() }
        }
        if (player.suspended) Text("En pausa larga: la salida se cerró para ahorrar batería. Al reanudar sigue en el mismo punto.",
            color = Nb.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        player.gaplessNext?.let { g ->
            if (player.playing) Text(
                if (g) "La siguiente se encadena sin pausa (gapless)." else "La siguiente tiene otro formato: la salida se reabre entre ambas.",
                color = if (g) Nb.good else Nb.muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun QualityChip(level: Player.Level) {
    val color = toneColor(level.tone)
    Row(
        Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(level.label, fontFamily = Mono, color = color, fontSize = 11.sp, maxLines = 1)
    }
}

internal fun toneColor(t: Player.Tone) = when (t) {
    Player.Tone.GOOD -> Nb.good
    Player.Tone.WARN -> Nb.warn
    Player.Tone.NEUTRAL -> Nb.soft
}

@Composable
private fun SeekBar(player: Player) {
    val live = player.live
    val duration = (live?.duration?.takeIf { it > 0 } ?: player.source?.seconds ?: 0.0).coerceAtLeast(0.001)
    val position = player.positionSeconds()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: (position / duration).toFloat().coerceIn(0f, 1f)
    Column {
        Slider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seek(it * duration) }; dragging = null },
            enabled = player.source != null && !player.busy,
            colors = sliderColors(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Player.time(shown * duration), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted)
            Text(Player.time(duration), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted)
        }
    }
}

@Composable
internal fun sliderColors() = SliderDefaults.colors(
    thumbColor = Nb.accent, activeTrackColor = Nb.accent, inactiveTrackColor = Nb.surface2,
    disabledThumbColor = Nb.muted, disabledActiveTrackColor = Nb.muted, disabledInactiveTrackColor = Nb.surface2,
)

/** Volumen a mano desde Reproduciendo; el resto de la salida está en Ajustes › Salidas. */
@Composable
private fun VolumeLine(player: Player, onOutputs: () -> Unit) {
    NbCard(spacing = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volumen", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
            TextAction("Salida ›", onOutputs)
        }
        VolumeSlider(player)
    }
}

@Composable
internal fun VolumeSlider(player: Player) {
    val control = player.volumeControl
    val value = if (control == Player.VolumeControl.ANDROID) player.androidVolume else player.exclusiveVolume
    Slider(
        value = value, onValueChange = { player.setVolume(it) }, onValueChangeFinished = { player.commitVolume() },
        enabled = control != Player.VolumeControl.FIXED, colors = sliderColors(),
    )
    Text(player.volumeText(), fontSize = 12.sp, lineHeight = 17.sp, color = if (control == Player.VolumeControl.FIXED) Nb.warn else Nb.soft)
}

@Composable
internal fun SignalPathCard(path: Player.Path?) {
    NbCard(spacing = 10.dp) {
        Text("Ruta de señal", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        if (path == null) {
            Text("Aparece al reproducir: muestra cada paso desde el archivo hasta el DAC.", color = Nb.soft, fontSize = 13.sp)
            return@NbCard
        }
        path.level?.let { QualityChip(it) }
        path.note?.let { Text(it, color = Nb.soft, fontSize = 13.sp, lineHeight = 18.sp) }
        Column {
            path.stages.forEachIndexed { i, s ->
                Row {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(18.dp)) {
                        Box(Modifier.padding(top = 5.dp).size(9.dp).background(Nb.accent, CircleShape))
                        if (i < path.stages.lastIndex) Box(Modifier.width(2.dp).height(34.dp).background(Nb.surface2))
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.padding(bottom = 6.dp)) {
                        Text(s.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text)
                        Text(s.detail, color = Nb.soft, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(i: Int, t: Player.Track, m: Player.TrackMeta?, current: Boolean, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (current) Nb.surface2 else Nb.surface, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (current && playing) "▶︎" else "${i + 1}", fontFamily = Mono, color = if (current) Nb.accent else Nb.muted,
            fontSize = 12.sp, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: t.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Nb.text,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
            val sub = m?.artist ?: t.folder
            if (!sub.isNullOrEmpty()) Text(sub, fontSize = 11.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
