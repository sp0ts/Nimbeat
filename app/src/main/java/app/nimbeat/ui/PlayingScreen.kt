package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.SourceKind
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Los paneles del reproductor (D-121): cambian lo de arriba sin mover los controles. */
private enum class Panel(val label: String) { COVER("Portada"), LYRICS("Letras"), QUEUE("Cola"), EQ("Ecualizador") }

/**
 * Reproduciendo (Reproductor E, D-121): portada centrada, datos de la copia (origen, formato, bits/kHz, bitrate y
 * tamaño), controles abajo y los botones de panel encima del menú. En pantallas anchas, dos columnas (3d).
 */
@Composable
fun PlayingScreen(player: Player, library: Library, open: (Page) -> Unit, onSignalPath: () -> Unit, onOutputs: () -> Unit, onPicker: () -> Unit = onOutputs) {
    val track = player.current
    if (track == null) {
        NothingPlaying(player)
        return
    }
    var panel by rememberSaveable { mutableStateOf(Panel.COVER) }
    var volume by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val top: @Composable () -> Unit = { TopLine(player, track, onSignalPath, volume, { volume = !volume }, onPicker) }
        val stage: @Composable (Modifier) -> Unit = { m -> Stage(player, track, panel, volume, onPicker, m) }
        val bottom: @Composable ColumnScope.() -> Unit = {
            TrackInfo(player, track, library, open)
            SeekBar(player)
            Transport(player)
            if (player.suspended && !player.parked) Text("En pausa larga: la salida se cerró para ahorrar batería. Al reanudar sigue en el mismo punto.",
                color = Nb.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Segmented(Panel.entries.map { it.label }, panel.ordinal, { panel = Panel.entries[it] })
        }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    top()
                    stage(Modifier.weight(1f).fillMaxWidth())
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) { bottom() }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                top()
                stage(Modifier.weight(1f).fillMaxWidth())
                bottom()
            }
        }
    }
}

@Composable
private fun NothingPlaying(player: Player) {
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) player.loadFolder(uri)
    }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) player.loadFiles(uris)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(12.dp))
        ScreenTitle("Reproduciendo")
        NbCard(spacing = 10.dp) {
            Text("Nada sonando", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            Text("Elige algo en Biblioteca o Buscar. También puedes abrir una carpeta o archivos del teléfono sin agregarlos a la biblioteca.",
                fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
            Actions {
                TextAction("Abrir carpeta", { folderPicker.launch(null) }, enabled = !player.busy)
                TextAction("Abrir archivos", { filesPicker.launch(arrayOf("audio/*", "application/octet-stream")) }, enabled = !player.busy)
            }
        }
        player.message?.let { Banner(it) }
    }
}

/** "Reproduciendo de <álbum>", volumen y el chip de calidad que abre la ruta de señal. */
@Composable
private fun TopLine(player: Player, track: Player.Track, onSignalPath: () -> Unit, volumeOpen: Boolean, onVolume: () -> Unit, onPicker: () -> Unit) {
    val album = (player.meta[track.uri] ?: track.tags)?.album
    val remote = player.target
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                remote != null -> "En ${player.nameOf(remote)}"
                album.isNullOrBlank() -> "Reproduciendo"
                else -> "Reproduciendo de $album"
            },
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        IconTap(LineIcons.Cast, if (remote != null) "Reproducir en: ${player.nameOf(remote)}" else "Reproducir en", onPicker,
            tint = if (remote != null || player.connecting != null) Nb.accent else Nb.soft)
        IconTap(LineIcons.Volume, if (volumeOpen) "Ocultar volumen" else "Volumen", onVolume, tint = if (volumeOpen) Nb.accent else Nb.soft)
        val level = player.path?.level
        Row(
            Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Abrir la ruta de señal", role = Role.Button, onClick = onSignalPath)
                .semantics { contentDescription = "Ruta de señal: ${level?.label ?: "sin datos"}" },
        ) { if (level != null) QualityChip(level) else QualityPlaceholder() }
    }
}

@Composable
private fun QualityPlaceholder() {
    Text("Ruta de señal", fontSize = 11.sp, fontFamily = Mono, color = Nb.soft,
        modifier = Modifier.background(Nb.surface2, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
}

/** El área grande: portada, letras, cola o ecualizador. Los avisos y el volumen van encima. */
@Composable
private fun Stage(player: Player, track: Player.Track, panel: Panel, volume: Boolean, onOutputs: () -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        when (panel) {
            Panel.COVER -> {
                val side = min(maxWidth, maxHeight) - 8.dp
                ArtImage(track.artPath, Modifier.size(side).align(Alignment.Center), corner = 20.dp, px = 900)
            }
            Panel.LYRICS -> SoonPanel("Letras", "Las letras sincronizadas llegan en la fase 8: la línea que suena se resalta.", "Fase 8")
            Panel.QUEUE -> QueuePanel(player)
            Panel.EQ -> EqPanel()
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            player.message?.let { Banner(it) }
            player.warning?.let { Banner(it) }
        }
        if (volume) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            NbCard(spacing = 4.dp, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volumen", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                    TextAction("Salida ›", onOutputs)
                }
                VolumeSlider(player)
            }
        }
    }
}

@Composable
private fun SoonPanel(title: String, text: String, phase: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        listOf(0.6f, 0.8f).forEach { Box(Modifier.fillMaxWidth(it).height(14.dp).background(Nb.surface2, RoundedCornerShape(7.dp))) }
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Nb.accent)
        listOf(0.72f, 0.56f).forEach { Box(Modifier.fillMaxWidth(it).height(14.dp).background(Nb.surface2, RoundedCornerShape(7.dp))) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhaseTag(phase)
            Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
        }
    }
}

@Composable
private fun EqPanel() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        NbCard(spacing = 12.dp) {
            Row {
                Text("Ecualizador", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                Text("Apagado", fontSize = 13.sp, color = Nb.soft)
            }
            Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k").forEach { b ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.width(4.dp).height(110.dp).background(Nb.surface2, RoundedCornerShape(2.dp)), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(14.dp).background(Nb.muted, CircleShape))
                        }
                        Text(b, fontFamily = Mono, fontSize = 9.sp, color = Nb.muted)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhaseTag("Fase 5")
                Text("Encenderlo quita el bit-perfect y lo avisa.", fontSize = 12.sp, color = Nb.soft)
            }
        }
    }
}

/** Título, artista · álbum (año), origen y los datos técnicos de la copia que suena (D-121). */
@Composable
private fun TrackInfo(player: Player, track: Player.Track, library: Library, open: (Page) -> Unit) {
    val m = player.meta[track.uri] ?: track.tags
    val copy = track.info?.copy
    val src = player.source
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(m?.title ?: track.name, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            m?.artist?.let { artist ->
                Text(artist, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(enabled = track.info != null, onClickLabel = "Ir al artista") {
                        scope.launch {
                            val name = Names.splitArtists(artist).firstOrNull() ?: artist
                            val id = withContext(Dispatchers.IO) { library.dao.artistId(Names.key(name)) }
                            if (id != null) open(Page.Artist(id, name))
                        }
                    })
            }
            val album = m?.album?.let { a -> a + (copy?.year?.takeIf { it > 0 }?.let { " ($it)" } ?: "") }
            if (album != null) {
                if (m.artist != null) Text(" · ", fontSize = 15.sp, color = Nb.soft)
                Text(album, fontSize = 15.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(enabled = track.info != null, onClickLabel = "Ir al álbum") {
                        val id = track.info?.trackId ?: return@clickable
                        scope.launch {
                            val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                            if (albumId != null) open(Page.Album(albumId))
                        }
                    })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val cloud = copy != null && copy.sourceKind != SourceKind.LOCAL && !copy.offline
            Icon(if (cloud) LineIcons.Cloud else LineIcons.Phone, null, tint = if (cloud) Nb.cloud else Nb.phone, modifier = Modifier.size(15.dp))
            Text(origin(track), fontSize = 12.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val format = copy?.format ?: src?.codec?.uppercase(Locale.ROOT)
            format?.let { MonoPill(it, Nb.accent) }
            if (src != null) MonoPill(if (src.dsd) "DSD${src.dsdMultiple} · ${Player.khz(src.sampleRate)}" else "${src.bits} bit / ${Player.khz(src.sampleRate)}")
            else if (copy != null && copy.sampleRate > 0) MonoPill("${copy.bitDepth} bit / ${Player.khz(copy.sampleRate)}")
            if (src != null && src.channels != 2) MonoPill(if (src.channels == 1) "mono" else "${src.channels} canales")
            val kbps = src?.bitrate?.takeIf { it > 0 }?.let { it / 1000 } ?: copy?.bitrateKbps?.takeIf { it > 0 }
            kbps?.let { MonoPill("${thousands(it)} kbps") }
            copy?.size?.takeIf { it > 0 }?.let { MonoPill(megabytes(it)) }
        }
    }
}

/** "Dropbox · /Soda Stereo/Canción Animal", "Descargada de Dropbox · …", "Teléfono · Música/…". */
private fun origin(track: Player.Track): String {
    val c = track.info?.copy ?: return "Teléfono" + (track.folder.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
    val folder = "/" + c.path.substringBeforeLast('/', "")
    return when {
        c.sourceKind == SourceKind.LOCAL -> "Teléfono · ${c.sourceName}$folder".trimEnd('/')
        c.offline -> "Descargada de Dropbox · $folder"
        else -> "Dropbox · $folder"
    }
}

internal fun megabytes(bytes: Long): String =
    if (bytes < 1_048_576) "${(bytes + 1023) / 1024} KB" else "%.1f MB".format(Locale("es"), bytes / 1_048_576.0)

@Composable
private fun Transport(player: Player) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconTap(LineIcons.Shuffle, if (player.shuffle) "Aleatorio: activado" else "Aleatorio: desactivado", { player.toggleShuffle() },
            tint = if (player.shuffle) Nb.accent else Nb.soft)
        val enabled = !player.busy
        RoundButton(TransportIcons.Previous, "Anterior", enabled, big = false) { player.previous() }
        BigPlay(player.playing && !player.paused, enabled) { player.togglePause() }
        RoundButton(TransportIcons.Next, "Siguiente", enabled && player.hasNext, big = false) { player.next() }
        IconTap(if (player.repeat == Player.Repeat.ONE) LineIcons.RepeatOne else LineIcons.Repeat, player.repeat.label, { player.cycleRepeat() },
            tint = if (player.repeat == Player.Repeat.OFF) Nb.soft else Nb.accent)
    }
}

@Composable
private fun BigPlay(playing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(72.dp).clip(CircleShape).background(if (enabled) Nb.accent else Nb.surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (playing) "Pausa" else "Reproducir" },
        contentAlignment = Alignment.Center,
    ) { Icon(if (playing) TransportIcons.Pause else TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(34.dp)) }
}

// ---------------------------------------------------------------- cola (D-121)

@Composable
private fun QueuePanel(player: Player) {
    // Una copia de la cola al dibujar: la lista perezosa no puede leer posiciones que una edición ya quitó.
    val queue = player.queue.toList()
    val current = player.index
    val first = player.firstEditable.coerceAtMost(queue.size)
    val entries = queue.mapIndexed { i, t -> i to t }
    val userAdded = entries.drop(first).takeWhile { it.second.addedByUser }
    val rest = entries.drop(first + userAdded.size)
    val locked = entries.subList((current + 1).coerceIn(0, queue.size), first.coerceAtLeast((current + 1).coerceIn(0, queue.size)))
    val restFrom = rest.firstOrNull()?.second?.let { (player.meta[it.uri] ?: it.tags)?.album ?: it.folder }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cola · " + plural(queue.size, "canción", "canciones"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.soft, modifier = Modifier.weight(1f))
                if (queue.size > first) TextAction("Vaciar lo que sigue", { player.clearUpcoming() }, color = Nb.soft)
            }
        }
        entries.getOrNull(current)?.let { (i, t) -> item(key = "now${t.key}") { QueueLine(player, i, t, first, queue.lastIndex, label = "Sonando", editable = false) } }
        items(locked, key = { "lock${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, label = "En camino", editable = false) }
        if (userAdded.isNotEmpty()) {
            item { QueueHeader("Agregadas por ti") }
            items(userAdded, key = { it.second.key }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, null, editable = true) }
        }
        if (rest.isNotEmpty()) {
            item { QueueHeader(if (restFrom.isNullOrBlank()) "Después" else "Después, de $restFrom") }
            items(rest, key = { it.second.key }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, null, editable = true) }
        }
        if (queue.size <= first) item {
            Text("No sigue nada más. Desde la biblioteca: ⋮ › Agregar a la cola.", fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
private fun QueueHeader(text: String) = SectionLabel(text, Modifier.padding(top = 10.dp))

@Composable
private fun QueueLine(player: Player, i: Int, t: Player.Track, first: Int, last: Int, label: String?, editable: Boolean) {
    val m = player.meta[t.uri] ?: t.tags
    val now = i == player.index
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (now) Nb.surface2 else Nb.bg)
            .clickable(onClickLabel = "Reproducir") { if (!now) player.queue.indexOfFirst { it.key == t.key }.takeIf { it >= 0 }?.let(player::playIndex) }.padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtImage(t.artPath, Modifier.size(38.dp), corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: t.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Nb.text,
                fontWeight = if (now) FontWeight.Bold else FontWeight.SemiBold)
            Text(listOfNotNull(label, m?.artist ?: t.folder.takeIf { it.isNotEmpty() }).joinToString(" · "), fontSize = 12.sp,
                color = if (label != null) Nb.accent else Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (editable) {
            IconTap(LineIcons.Up, "Subir ${m?.title ?: t.name}", { player.moveInQueue(t, i - 1) }, tint = if (i > first) Nb.soft else Nb.surface2)
            IconTap(LineIcons.Down, "Bajar ${m?.title ?: t.name}", { player.moveInQueue(t, i + 1) }, tint = if (i < last) Nb.soft else Nb.surface2)
            IconTap(LineIcons.Close, "Quitar ${m?.title ?: t.name} de la cola", { player.removeFromQueue(t) }, tint = Nb.muted)
        } else {
            t.info?.durationMs?.takeIf { it > 0 }?.let { Text(Player.time(it / 1000.0), fontFamily = Mono, fontSize = 11.sp, color = Nb.muted, modifier = Modifier.padding(end = 12.dp)) }
        }
    }
}

// ---------------------------------------------------------------- ruta de señal (pantalla completa)

/** La ruta de señal a pantalla completa (se abre con el chip de calidad, D-121). */
@Composable
fun SignalPathPage(player: Player, onBack: () -> Unit, onOutputs: () -> Unit) {
    val track = player.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { SubpageHeader("Ruta de señal", onBack, subtitle = "Del archivo al oído") }
        item { SignalPathCard(player.path) }
        if (track != null) item {
            NbCard(spacing = 6.dp) {
                Text("Archivo", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(origin(track), fontSize = 13.sp, color = Nb.soft)
                track.info?.copy?.let { c ->
                    Text(c.path.substringAfterLast('/'), fontFamily = Mono, fontSize = 12.sp, color = Nb.muted)
                    if (c.size > 0) Text("${megabytes(c.size)} · ${c.format}", fontFamily = Mono, fontSize = 12.sp, color = Nb.muted)
                }
                player.gaplessNext?.let { g ->
                    if (player.playing) Text(
                        if (g) "La siguiente se encadena sin pausa (gapless)." else "La siguiente tiene otro formato: la salida se reabre entre ambas.",
                        color = if (g) Nb.good else Nb.muted, fontSize = 12.sp,
                    )
                }
            }
        }
        item {
            NbCard(spacing = 4.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volumen", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                    TextAction("Salidas ›", onOutputs)
                }
                VolumeSlider(player)
            }
        }
    }
}

// ---------------------------------------------------------------- piezas compartidas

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
    val duration = (live?.duration?.takeIf { it > 0 } ?: player.source?.seconds
        ?: player.current?.info?.durationMs?.takeIf { it > 0 }?.let { it / 1000.0 } ?: 0.0).coerceAtLeast(0.001)
    val position = player.positionSeconds()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: (position / duration).toFloat().coerceIn(0f, 1f)
    Column(Modifier.padding(horizontal = 4.dp)) {
        Slider(
            value = shown,
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seek(it * duration) }; dragging = null },
            enabled = player.source != null && !player.busy,
            colors = sliderColors(),
            modifier = Modifier.height(32.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Player.time(shown * duration), fontFamily = Mono, fontSize = 12.sp, color = Nb.soft)
            Text(Player.time(duration), fontFamily = Mono, fontSize = 12.sp, color = Nb.soft)
        }
    }
}

@Composable
internal fun sliderColors() = SliderDefaults.colors(
    thumbColor = Nb.accent, activeTrackColor = Nb.accent, inactiveTrackColor = Nb.surface2,
    disabledThumbColor = Nb.muted, disabledActiveTrackColor = Nb.muted, disabledInactiveTrackColor = Nb.surface2,
)

@Composable
internal fun VolumeSlider(player: Player) {
    val control = player.volumeControl
    val value = when (control) {
        Player.VolumeControl.ANDROID -> player.androidVolume
        Player.VolumeControl.REMOTE -> player.remoteVolume
        else -> player.exclusiveVolume
    }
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
