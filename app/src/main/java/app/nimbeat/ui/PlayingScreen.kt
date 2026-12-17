package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.selected
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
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
private enum class Panel(@androidx.annotation.StringRes val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    COVER(R.string.panel_cover, LineIcons.Playing), LYRICS(R.string.panel_lyrics, LineIcons.Lyrics), QUEUE(R.string.panel_queue, LineIcons.Queue), EQ(R.string.panel_eq, LineIcons.Eq)
}

/**
 * Reproduciendo (Reproductor E, D-121): portada centrada, datos de la copia (origen, formato, bits/kHz, bitrate y
 * tamaño), controles abajo y los botones de panel encima del menú. En pantallas anchas, dos columnas (3d).
 */
@Composable
fun PlayingScreen(player: Player, library: Library, open: (Page) -> Unit, onSignalPath: () -> Unit, onOutputs: () -> Unit, onPicker: () -> Unit = onOutputs,
                  onEqualizer: () -> Unit = {}, actions: SongActions? = null, onSources: () -> Unit = {},
                  onLyrics: (LyricsPage) -> Unit = {}, onClose: (() -> Unit)? = null) {
    val track = player.current
    if (track == null) {
        NothingPlaying(player, library, actions, onSources)
        return
    }
    var panel by rememberSaveable { mutableStateOf(Panel.COVER) }
    var volume by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val top: @Composable () -> Unit = { TopLine(player, library, open, actions, onClose, track, volume) { volume = !volume } }
        val stage: @Composable (Modifier) -> Unit = { m -> Stage(player, library, track, panel, volume, onPicker, onEqualizer, onLyrics, m) }
        val bottom: @Composable ColumnScope.() -> Unit = {
            TrackInfo(player, track, library, open, onSignalPath)
            SeekBar(player)
            Transport(player)
            if (player.suspended && !player.parked) Text(stringResource(R.string.play_suspended),
                color = Nb.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            ActionRow(player, panel, { panel = if (panel == it) Panel.COVER else it }, onPicker)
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

/**
 * Cola vacía (D-127). Al abrir, Nimbeat retoma la última cola en pausa, así que esto se ve poco: arranques rápidos
 * si hay biblioteca, o cómo agregar música si no hay. Los archivos sueltos se abren con "Abrir con Nimbeat".
 */
@Composable
private fun NothingPlaying(player: Player, library: Library, actions: SongActions?, onSources: () -> Unit) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val songs by remember { library.dao.songsIn(0L) }.collectAsState(emptyList())
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val recent by remember { library.dao.recentAlbums(1) }.collectAsState(emptyList())
    val liked by remember { library.dao.likedSongs(0L) }.collectAsState(emptyList())
    val list = sources ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        player.message?.let { Banner(it) }
        if (list.isEmpty() || songs.isEmpty() && list.all { it.files == 0 }) {
            Spacer(Modifier.height(32.dp))
            Box(Modifier.size(96.dp).background(Nb.surface2, CircleShape).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                Icon(LineIcons.Playing, null, tint = Nb.accent, modifier = Modifier.size(40.dp))
            }
            Text(stringResource(R.string.play_empty_title), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, textAlign = TextAlign.Center,
                lineHeight = 32.sp, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.play_empty_body),
                fontSize = 15.sp, lineHeight = 22.sp, color = Nb.soft, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            StartTile(LineIcons.Folder, Nb.phone, stringResource(R.string.play_start_folder), stringResource(R.string.play_start_folder_hint), onSources)
            StartTile(LineIcons.Cloud, Nb.cloud, stringResource(R.string.play_start_dropbox), stringResource(R.string.play_start_dropbox_hint), onSources)
        } else {
            Text(stringResource(R.string.play_label_caps), fontSize = 11.sp, fontFamily = Mono, color = Nb.muted, letterSpacing = 1.sp)
            Text(stringResource(R.string.play_what_now), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            Text(stringResource(R.string.play_queue_empty, pluralStringResource(R.plurals.songs, songs.size, thousands(songs.size))), fontSize = 14.sp, color = Nb.soft)
            Row(
                Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(30.dp)).background(Nb.accent)
                    .clickable(role = Role.Button) { actions?.play?.invoke(songs.map { it.id }, 0, true) },
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(LineIcons.Shuffle, null, tint = Nb.onAccent, modifier = Modifier.size(22.dp))
                Text(stringResource(R.string.play_shuffle_all), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Nb.onAccent)
            }
            SectionLabel(stringResource(R.string.play_to_start))
            val last = recent.firstOrNull()?.let { r -> albums.firstOrNull { it.id == r.albumId } }
            if (last != null) StartTile(LineIcons.Playing, Nb.accent, last.title, stringResource(R.string.play_continue_album, last.artist)) {
                actions?.playAlbums?.invoke(listOf(last.id), false)
            }
            if (albums.isNotEmpty()) StartTile(LineIcons.Dice, Nb.accent, stringResource(R.string.play_random_album), stringResource(R.string.play_from_your_albums, pluralStringResource(R.plurals.albums, albums.size, thousands(albums.size)))) {
                actions?.playAlbums?.invoke(listOf(albums.random().id), false)
            }
            StartTile(LineIcons.Plus, Nb.cloud, stringResource(R.string.play_recent), stringResource(R.string.play_recent_hint)) {
                actions?.play?.invoke(songs.sortedByDescending { it.addedAt }.take(50).map { it.id }, 0, false)
            }
            if (liked.isNotEmpty()) StartTile(LineIcons.Heart, Like, stringResource(R.string.liked), pluralStringResource(R.plurals.songs, liked.size, thousands(liked.size)) + " · " + stringResource(R.string.shuffle).lowercase()) {
                actions?.play?.invoke(liked.map { it.id }, 0, true)
            }
            Text(str(R.string.np_resume_note),
                fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted)
        }
    }
}

@Composable
private fun StartTile(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, detail: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(shape).background(Nb.surface, shape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).background(Nb.surface2, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
    }
}

/** "Reproduciendo desde <álbum>" (o "Reproduciendo en <equipo>") y el volumen (D-127). */
@Composable
private fun TopLine(player: Player, library: Library, open: (Page) -> Unit, actions: SongActions?, onClose: (() -> Unit)?, track: Player.Track, volumeOpen: Boolean, onVolume: () -> Unit) {
    val album = (player.meta[track.uri] ?: track.tags)?.album
    val remote = player.target
    val scope = rememberCoroutineScope()
    // stringResource(R.string.playing_from) es un enlace al álbum (D-161, N-2), como el nombre del álbum bajo el título.
    val link = remote == null && track.info != null && !album.isNullOrBlank()
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        // ⌄ cierra la capa (D-153); a la derecha, ⋮ y el volumen. Una sola fila, como en el diseño.
        Box(Modifier.width(88.dp)) { if (onClose != null) IconTap(LineIcons.Down, stringResource(R.string.close_playing), onClose, tint = Nb.soft) }
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(enabled = link, onClickLabel = stringResource(R.string.go_to_album)) {
            val id = track.info?.trackId ?: return@clickable
            scope.launch {
                val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                if (albumId != null) open(Page.Album(albumId))
            }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (remote != null) stringResource(R.string.playing_on) else stringResource(R.string.playing_from), fontSize = 11.sp, color = Nb.soft)
            Text(remote?.let { player.nameOf(it) } ?: album?.takeIf { it.isNotBlank() } ?: stringResource(R.string.your_queue), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.width(88.dp), horizontalArrangement = Arrangement.End) {
            // Menú ⋮ de la canción que suena (D-161, N-2): las mismas acciones que en las listas, sin las de la cola.
            val id = track.info?.trackId
            if (actions != null && id != null) Box {
                var menu by remember { mutableStateOf(false) }
                IconTap(LineIcons.More, stringResource(R.string.song_more_options), { menu = true }, tint = Nb.soft)
                DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                    DropdownMenuItem({ Text(stringResource(R.string.add_to_playlist_ellipsis), color = Nb.text) }, { menu = false; actions.addToPlaylist(listOf(id)) })
                    DropdownMenuItem({ Text(stringResource(R.string.go_to_album), color = Nb.text) }, {
                        menu = false
                        scope.launch {
                            val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                            if (albumId != null) open(Page.Album(albumId))
                        }
                    })
                    DropdownMenuItem({ Text(stringResource(R.string.info), color = Nb.text) }, { menu = false; actions.info(id) })
                }
            } else Spacer(Modifier.width(44.dp))
            IconTap(LineIcons.Volume, if (volumeOpen) stringResource(R.string.hide_volume) else stringResource(R.string.volume), onVolume, tint = if (volumeOpen) Nb.accent else Nb.soft)
        }
    }
}

@Composable
private fun QualityPlaceholder() {
    Text(stringResource(R.string.signal_path), fontSize = 11.sp, fontFamily = Mono, color = Nb.soft,
        modifier = Modifier.background(Nb.surface2, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
}

/**
 * Portada que se desliza (D-161, N-3): a la izquierda, la siguiente canción; a la derecha, la anterior. Sigue al dedo
 * y vuelve a su lugar si no se pasa el umbral. Con "Quitar animaciones" del sistema cambia sin moverse. Los botones de
 * anterior y siguiente siguen siendo la alternativa sin gesto.
 */
@Composable
private fun SwipeCover(player: Player, track: Player.Track, modifier: Modifier) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val still = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val dx = remember { androidx.compose.animation.core.Animatable(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(track.uri) { dx.snapTo(0f) }
    Box(
        modifier
            .graphicsLayer { translationX = if (still) 0f else dx.value; alpha = 1f - (kotlin.math.abs(dx.value) / (size.width * 1.6f)).coerceIn(0f, 0.5f) }
            .pointerInput(track.uri) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val v = dx.value
                        scope.launch {
                            when {
                                v <= -threshold && player.hasNext -> { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); player.next() }
                                v >= threshold -> { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); player.previous() }
                            }
                            dx.animateTo(0f, androidx.compose.animation.core.tween(if (still) 0 else 200))
                        }
                    },
                    onDragCancel = { scope.launch { dx.animateTo(0f) } },
                ) { change, amount -> change.consume(); scope.launch { dx.snapTo(dx.value + amount) } }
            },
    ) { ArtImage(track.artPath, Modifier.fillMaxSize(), corner = 20.dp, px = 900) }
}

/** El área grande: portada, letras, cola o ecualizador. Los avisos y el volumen van encima. */
@Composable
private fun Stage(player: Player, library: Library, track: Player.Track, panel: Panel, volume: Boolean, onOutputs: () -> Unit, onEqualizer: () -> Unit,
                  onLyrics: (LyricsPage) -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        when (panel) {
            Panel.COVER -> {
                val side = min(maxWidth, maxHeight) - 8.dp
                SwipeCover(player, track, Modifier.size(side).align(Alignment.Center))
            }
            Panel.LYRICS -> LyricsPanel(player, library, track, onLyrics)
            Panel.QUEUE -> QueuePanel(player, library)
            Panel.EQ -> EqQuickPanel(player, onEqualizer)
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            player.message?.let { Banner(it) }
            player.warning?.let { Banner(it) }
        }
        if (volume) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            NbCard(spacing = 4.dp, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.volume), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                    TextAction(stringResource(R.string.output_link), onOutputs)
                }
                VolumeSlider(player)
            }
        }
    }
}

/** Título, artista · álbum (año), origen y los datos técnicos de la copia que suena (D-121). */
@Composable
private fun TrackInfo(player: Player, track: Player.Track, library: Library, open: (Page) -> Unit, onSignalPath: () -> Unit) {
    val m = player.meta[track.uri] ?: track.tags
    val copy = track.info?.copy
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m?.title ?: track.name, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            track.info?.trackId?.let { id -> LikeButton(library, id) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            m?.artist?.let { artist ->
                Text(artist, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(enabled = track.info != null, onClickLabel = stringResource(R.string.go_to_artist)) {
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
                    modifier = Modifier.weight(1f, fill = false).clickable(enabled = track.info != null, onClickLabel = stringResource(R.string.go_to_album)) {
                        val id = track.info?.trackId ?: return@clickable
                        scope.launch {
                            val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                            if (albumId != null) open(Page.Album(albumId))
                        }
                    })
            }
        }
        Spacer(Modifier.height(4.dp))
        SignalStrip(player, track, onSignalPath)
    }
}

/** Me gusta (D-127): se guarda en la biblioteca por canción, así una canción repetida en varias fuentes queda marcada una vez. */
@Composable
private fun LikeButton(library: Library, trackId: Long) {
    val liked by remember(trackId) { library.dao.likedFlow(trackId) }.collectAsState(false)
    val scope = rememberCoroutineScope()
    IconTap(if (liked) HeartFilled else LineIcons.Heart, if (liked) stringResource(R.string.unlike) else stringResource(R.string.liked), {
        library.setLiked(trackId, !liked)
    }, tint = if (liked) Like else Nb.text)
}

internal val Like: androidx.compose.ui.graphics.Color get() = Nb.like

/**
 * La ruta de señal en una línea (F2, D-127): de dónde viene → cómo va → a dónde llega. El color de las líneas es la
 * calidad (violeta bit-perfect, verde sin pérdida, amarillo con pérdida). Al tocarla se abre la ruta completa.
 */
@Composable
private fun SignalStrip(player: Player, track: Player.Track, onSignalPath: () -> Unit) {
    val copy = track.info?.copy
    val src = player.source
    val level = player.path?.level
    val color = level?.let { toneColor(it.tone) } ?: Nb.muted
    val kind = sourceKindOf(track)
    val from = when {
        copy?.offline == true -> str(R.string.np_downloaded)
        else -> kindName(kind)
    }
    val fromIcon = if (copy?.offline == true) LineIcons.Phone else kindIcon(kind)
    val fromColor = if (copy?.offline == true) Nb.phone else Nb.sourceColor(copy?.colorIndex ?: -1, kind)
    // D-148: si suena una descarga convertida, el formato es el del archivo descargado (lo dice el motor).
    val converted = copy?.offline == true && copy.offlineNote.contains(" · ")
    val format = (if (converted) src?.codec?.uppercase(Locale.ROOT) else null) ?: copy?.format ?: src?.codec?.uppercase(Locale.ROOT)
    val res = when {
        src?.dsd == true -> "DSD${src.dsdMultiple}"
        src != null -> "${src.bits}/${kilo(src.sampleRate)}"
        copy != null && copy.sampleRate > 0 -> "${copy.bitDepth}/${kilo(copy.sampleRate)}"
        else -> null
    }
    val dsd = src?.dsd == true || format == "DSF" || format == "DFF"
    val quality = copy?.takeIf { !converted || src == null }?.let { qualityOf(it.sampleRate, it.bitDepth, dsd, it.format, it.bitrateKbps) }
        ?: src?.let { qualityOf(it.sampleRate, it.bits, it.dsd, format, it.bitrate / 1000) }
    val (outName, outIcon) = liveOutput(player)
    val pathLabel = stringResource(R.string.signal_path_cd, level?.label ?: stringResource(R.string.no_data))
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(shape).background(Nb.surface, shape).border(1.dp, Nb.line, shape)
            .clickable(onClickLabel = stringResource(R.string.open_signal_path), role = Role.Button, onClick = onSignalPath)
            .semantics { contentDescription = pathLabel }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(fromIcon, null, tint = fromColor, modifier = Modifier.size(16.dp))
        Text(from, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
        Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(2.dp).background(color, RoundedCornerShape(1.dp)))
        Text(listOfNotNull(format, res).joinToString(" "), fontSize = 11.sp, fontFamily = Mono, color = Nb.text, maxLines = 1)
        Box(Modifier.weight(1f).padding(horizontal = 8.dp).height(2.dp).background(color, RoundedCornerShape(1.dp)))
        Icon(outIcon, null, tint = Nb.text, modifier = Modifier.size(16.dp))
        Text(outName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp).widthIn(max = 120.dp))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // Sello de calidad del archivo (D-128); sin él, el punto del color del nivel.
        if (quality != null && quality.tier != Quality.Tier.LOSSY) QualityTag(quality, 18.dp) else Box(Modifier.size(7.dp).background(color, CircleShape))
        player.analysis?.takeIf { it.mqa >= 2 }?.let { a ->   // D-145: solo MQA
            Spacer(Modifier.width(4.dp)); AnalysisTag(true, 18.dp, a.mqaStudio)
        }
        // La franja dice qué pasó y cuántos pasos hay detrás (D-161, N-1); el detalle, al tocarla.
        val steps = player.path?.stages?.size?.let { it + 1 }
        Text(level?.let { it.label + (steps?.let { n -> " · " + pluralStringResource(R.plurals.steps, n, n) + " ›" } ?: "") } ?: stringResource(R.string.signal_path), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 6.dp))
        val kbps = src?.bitrate?.takeIf { it > 0 }?.let { it / 1000 } ?: copy?.bitrateKbps?.takeIf { it > 0 }
        Text(listOfNotNull(kbps?.let { "${thousands(it)} kbps" }, copy?.size?.takeIf { it > 0 }?.let(::megabytes)).joinToString(" · "),
            fontSize = 11.sp, fontFamily = Mono, color = Nb.muted, maxLines = 1)
    }
}

/** 44100 → "44.1", 96000 → "96": para "24/96". */
private fun kilo(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else "%.1f".format(Locale.ROOT, hz / 1000.0)

/** Letras · Cola · Ecualizador y la salida, pegados al menú (D-127). Tocar de nuevo el activo vuelve a la portada. */
@Composable
private fun ActionRow(player: Player, panel: Panel, onPanel: (Panel) -> Unit, onPicker: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(Panel.LYRICS, Panel.QUEUE, Panel.EQ).forEach { p ->
            ActionButton(p.icon, stringResource(p.label), panel == p, Modifier.weight(1f), null) { onPanel(p) }
        }
        val (name, icon) = liveOutput(player)
        val remote = player.target
        ActionButton(icon, name, false, Modifier.weight(1f), if (remote != null) stringResource(R.string.play_on_named, player.nameOf(remote)) else stringResource(R.string.play_on),
            accent = true, onClick = onPicker)
    }
}

@Composable
private fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, modifier: Modifier, desc: String?,
                         accent: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val tint = when { accent -> Nb.accent; on -> Nb.text; else -> Nb.soft }
    Column(
        modifier.height(56.dp).clip(shape).background(if (on) Nb.surface2 else androidx.compose.ui.graphics.Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on; if (desc != null) contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (accent) Icon(LineIcons.Up, null, tint = tint, modifier = Modifier.size(12.dp))
        }
    }
}

/** El tipo de fuente de lo que suena: la copia elegida o, para el catálogo de Tidal, el esquema tidal://. */
internal fun sourceKindOf(track: Player.Track): String =
    track.info?.copy?.sourceKind ?: if (track.uri.scheme == "tidal") SourceKind.TIDAL else SourceKind.LOCAL

/** "Dropbox · /Soda Stereo/Canción Animal", "Descargada de Dropbox · …", "Teléfono · Música/…", "Tidal · streaming, sin descarga". */
private fun origin(track: Player.Track): String {
    val c0 = track.info?.copy
    // D-148: la calidad de la descarga, si no es la original ("· Bajo espacio").
    val note = c0?.offlineNote?.substringBefore(" · ")?.takeIf { c0.offline && it.isNotEmpty() && it != "Máxima" }?.let { " · $it" }.orEmpty()
    if (sourceKindOf(track) == SourceKind.TIDAL) return if (c0?.offline == true) str(R.string.np_downloaded_from, "Tidal") + note else str(R.string.np_tidal_streaming)
    return originOf(track) + note
}

private fun originOf(track: Player.Track): String {
    val c = track.info?.copy ?: return str(R.string.np_phone) + (track.folder.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
    val folder = "/" + c.path.substringBeforeLast('/', "")
    return when {
        c.sourceKind == SourceKind.LOCAL -> (str(R.string.np_phone) + " · ${c.sourceName}$folder").trimEnd('/')
        c.sourceKind in SourceKind.SERVERS -> "${kindName(c.sourceKind)} · ${c.sourceName}".let { if (c.offline) str(R.string.np_downloaded_from, it) else it }
        c.sourceKind in SourceKind.NETWORK -> "${c.sourceName.substringBefore(" · ")} · $folder".trimEnd('/').let { if (c.offline) str(R.string.np_downloaded_from, it) else it }
        c.offline -> str(R.string.np_downloaded_from, "Dropbox · $folder")
        else -> "Dropbox · $folder"
    }
}

internal fun megabytes(bytes: Long): String =
    if (bytes < 1_048_576) "${(bytes + 1023) / 1024} KB" else "%.1f MB".format(Locale("es"), bytes / 1_048_576.0)

@Composable
private fun Transport(player: Player) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconTap(LineIcons.Shuffle, if (player.shuffle) stringResource(R.string.shuffle_on) else stringResource(R.string.shuffle_off), { player.toggleShuffle() },
            tint = if (player.shuffle) Nb.accent else Nb.soft)
        val enabled = !player.busy
        RoundButton(TransportIcons.Previous, stringResource(R.string.previous), enabled, big = false) { player.previous() }
        BigPlay(player.playing && !player.paused, enabled) { player.togglePause() }
        RoundButton(TransportIcons.Next, stringResource(R.string.next), enabled && player.hasNext, big = false) { player.next() }
        IconTap(if (player.repeat == Player.Repeat.ONE) LineIcons.RepeatOne else LineIcons.Repeat, player.repeat.label, { player.cycleRepeat() },
            tint = if (player.repeat == Player.Repeat.OFF) Nb.soft else Nb.accent)
    }
}

@Composable
private fun BigPlay(playing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    Box(
        Modifier.size(72.dp).clip(CircleShape).background(if (enabled) Nb.accent else Nb.surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(if (playing) TransportIcons.Pause else TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(34.dp)) }
}

// ---------------------------------------------------------------- cola (D-121)

@Composable
private fun QueuePanel(player: Player, library: Library) {
    var choosing by remember { mutableStateOf<Player.Track?>(null) }
    choosing?.let { t -> CopyChooserDialog(library, player, t) { choosing = null } }
    val pick: (Player.Track) -> Unit = { choosing = it }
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
                Text(stringResource(R.string.panel_queue) + " · " + pluralStringResource(R.plurals.songs, queue.size, thousands(queue.size)), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.soft, modifier = Modifier.weight(1f))
                if (queue.size > first) TextAction(stringResource(R.string.queue_clear_upcoming), { player.clearUpcoming() }, color = Nb.soft)
            }
            // D-147: el modo de calidad de esta cola (máxima calidad, ahorrar datos, solo el teléfono…).
            if (queue.any { it.info != null }) Row(Modifier.padding(top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                QueueModeChip(player, library)
                val skipped = queue.count { it.blocked }
                if (skipped > 0) Text(pluralStringResource(R.plurals.skipped, skipped, thousands(skipped)), fontSize = 11.sp, color = Nb.muted,
                    modifier = Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        entries.getOrNull(current)?.let { (i, t) -> item(key = "now${t.key}") { QueueLine(player, i, t, first, queue.lastIndex, label = str(R.string.np_playing_now), editable = false, onCopy = pick) } }
        items(locked, key = { "lock${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, label = stringResource(R.string.queue_on_the_way), editable = false, onCopy = pick) }
        if (userAdded.isNotEmpty()) {
            item { QueueHeader(stringResource(R.string.queue_added_by_you)) }
            items(userAdded, key = { it.second.key }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, null, editable = true, onCopy = pick) }
        }
        if (rest.isNotEmpty()) {
            item { QueueHeader(if (restFrom.isNullOrBlank()) stringResource(R.string.queue_after) else stringResource(R.string.queue_after_from, restFrom)) }
            items(rest, key = { it.second.key }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, null, editable = true, onCopy = pick) }
        }
        if (queue.size <= first) item {
            Text(stringResource(R.string.queue_nothing_next), fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
private fun QueueHeader(text: String) = SectionLabel(text, Modifier.padding(top = 10.dp))

@Composable
private fun QueueLine(player: Player, i: Int, t: Player.Track, first: Int, last: Int, label: String?, editable: Boolean, onCopy: (Player.Track) -> Unit) {
    val m = player.meta[t.uri] ?: t.tags
    val now = i == player.index
    Row(
        Modifier.fillMaxWidth().alpha(if (t.blocked) .45f else 1f).clip(RoundedCornerShape(12.dp)).background(if (now) Nb.surface2 else Nb.bg)
            .clickable(onClickLabel = stringResource(R.string.play)) { if (!now) player.queue.indexOfFirst { it.key == t.key }.takeIf { it >= 0 }?.let(player::playIndex) }.padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtImage(t.artPath, Modifier.size(38.dp), corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: t.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Nb.text,
                fontWeight = if (now) FontWeight.Bold else FontWeight.SemiBold)
            Text(listOfNotNull(label, m?.artist ?: t.folder.takeIf { it.isNotEmpty() }).joinToString(" · "), fontSize = 12.sp,
                color = if (label != null) Nb.accent else Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // La copia que suena (D-147): se toca para elegir otra, solo para esta vez.
            t.info?.let { p ->
                val pinned = t.rule?.pin != null && t.rule.pin == p.copy?.instanceId
                Row(Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.queue_pick_copy, m?.title ?: t.name)) { onCopy(t) }
                    .padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    p.copy?.let { c -> Box(Modifier.size(6.dp).clip(CircleShape).background(Nb.sourceColor(c.colorIndex, if (c.offline) SourceKind.LOCAL else c.sourceKind))) }
                    if (pinned) Icon(LineIcons.Lock, "fijada", tint = Nb.soft, modifier = Modifier.size(11.dp))
                    Text(if (t.blocked) stringResource(R.string.queue_no_phone_copy) else copyLine(p).orEmpty(), fontFamily = Mono, fontSize = 10.sp,
                        color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(LineIcons.Down, null, tint = Nb.muted, modifier = Modifier.size(11.dp))
                }
            }
        }
        if (editable) {
            IconTap(LineIcons.Up, stringResource(R.string.queue_move_up, m?.title ?: t.name), { player.moveInQueue(t, i - 1) }, tint = if (i > first) Nb.soft else Nb.surface2)
            IconTap(LineIcons.Down, stringResource(R.string.queue_move_down, m?.title ?: t.name), { player.moveInQueue(t, i + 1) }, tint = if (i < last) Nb.soft else Nb.surface2)
            IconTap(LineIcons.Close, stringResource(R.string.queue_remove, m?.title ?: t.name), { player.removeFromQueue(t) }, tint = Nb.muted)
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
        item { SubpageHeader(stringResource(R.string.signal_path), onBack, subtitle = stringResource(R.string.signal_path_subtitle)) }
        item { SignalPathCard(player.path, track?.let(::origin)) }
        item { BitPerfectCard(player) }
        if (track != null) item {
            NbCard(spacing = 6.dp) {
                Text(stringResource(R.string.file), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(origin(track), fontSize = 13.sp, color = Nb.soft)
                track.info?.copy?.takeIf { it.sourceKind != SourceKind.TIDAL }?.let { c ->
                    Text(c.path.substringAfterLast('/'), fontFamily = Mono, fontSize = 12.sp, color = Nb.muted)
                    if (c.size > 0) Text("${megabytes(c.size)} · ${c.format}", fontFamily = Mono, fontSize = 12.sp, color = Nb.muted)
                }
                player.gaplessNext?.let { g ->
                    if (player.playing) Text(
                        if (g) stringResource(R.string.gapless_yes) else stringResource(R.string.gapless_no),
                        color = if (g) Nb.good else Nb.muted, fontSize = 12.sp,
                    )
                }
            }
        }
        item {
            NbCard(spacing = 4.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.volume), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                    TextAction(stringResource(R.string.outputs_link), onOutputs)
                }
                VolumeSlider(player)
            }
        }
    }
}

/**
 * stringResource(R.string.bp_title) (D-158): con un DAC USB, apaga lo que cambia la señal (ecualizador, crossfeed, balance,
 * ReplayGain) y pide la salida exclusiva, con Deshacer. El modo de volumen no se toca: pasarlo a "solo el DAC" con un DAC
 * que no acepta volumen por USB dejaría la música al máximo.
 */
@Composable
private fun BitPerfectCard(player: Player) {
    var undo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val usb = player.target == null && player.localOutputs.any { it.key == player.deviceKey && it.kind == Player.LocalKind.USB && it.connected }
    if (!usb) return
    val d = player.dsp
    val changes = buildList {
        if (d.eqActive) add(stringResource(R.string.bp_eq_off))
        if (d.crossfeed > 0) add(stringResource(R.string.bp_crossfeed_off))
        if (d.balance != 0.0) add(stringResource(R.string.bp_center_balance))
        if (player.rgMode != Player.RgMode.OFF) add(stringResource(R.string.bp_rg_off))
        if (player.output != Player.Output.EXCLUSIVE) add(stringResource(R.string.bp_exclusive))
    }
    val restore = undo
    if (restore != null) {
        NbCard(spacing = 6.dp) {
            Text(stringResource(R.string.bp_done), fontSize = 13.sp, color = Nb.text)
            Actions { TextAction(stringResource(R.string.undo), { restore(); undo = null }) }
        }
        return
    }
    if (changes.isEmpty() || player.path?.level == Player.Level.PATH_BIT_PERFECT) return
    NbCard(spacing = 6.dp) {
        Text(stringResource(R.string.bp_title), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        changes.forEach { Text("· $it", fontSize = 13.sp, color = Nb.soft, lineHeight = 18.sp) }
        Text(stringResource(R.string.bp_volume_note), fontSize = 12.sp, color = Nb.muted, lineHeight = 17.sp)
        Actions {
            TextAction(stringResource(R.string.apply), {
                val before = Triple(d, player.rgMode, player.output)
                player.updateDsp(d.copy(eqOn = false, crossfeed = 0, balance = 0.0))
                if (player.rgMode != Player.RgMode.OFF) player.changeReplayGain(Player.RgMode.OFF)
                player.selectOutput(Player.Output.EXCLUSIVE)
                undo = {
                    player.updateDsp(before.first)
                    if (before.second != Player.RgMode.OFF) player.changeReplayGain(before.second)
                    player.selectOutput(before.third)
                }
            })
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
internal fun SignalPathCard(path: Player.Path?, source: String? = null) {
    NbCard(spacing = 10.dp) {
        Text(stringResource(R.string.signal_path), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        if (path == null) {
            Text(stringResource(R.string.signal_path_empty), color = Nb.soft, fontSize = 13.sp)
            return@NbCard
        }
        // Pasos con nombres claros (D-158): la fuente primero y cada paso del motor con el nombre de su etapa.
        val steps = (if (source != null) listOf(Player.Stage("Fuente", source)) else emptyList()) + path.stages
        path.level?.let { QualityChip(it) }
        Text(pathSummary(steps.size, path.level), fontFamily = Mono, fontSize = 12.sp, color = Nb.soft)
        path.note?.let { Text(it, color = Nb.soft, fontSize = 13.sp, lineHeight = 18.sp) }
        Column {
            steps.forEachIndexed { i, s ->
                Row {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(22.dp)) {
                        Box(Modifier.padding(top = 1.dp).size(20.dp).background(Nb.surface2, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontFamily = Mono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        }
                        if (i < steps.lastIndex) Box(Modifier.width(2.dp).height(30.dp).background(Nb.surface2))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.padding(bottom = 6.dp)) {
                        Text(stepName(s.title), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Nb.text)
                        Text(s.detail, color = Nb.soft, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
    }
}

/** El nombre que ve la persona para cada etapa del motor (D-158): qué le pasa a la señal, no cómo se llama por dentro. */
internal fun stepName(title: String) = when (title) {
    "Origen" -> str(R.string.step_file)
    "MQA" -> str(R.string.step_file_mqa)
    "Decodificador" -> str(R.string.step_decoding)
    "Motor" -> str(R.string.step_rate)
    "ReplayGain", "Ecualizador", "Crossfeed", "Balance" -> str(R.string.step_process, stageTitle(title))
    "Android" -> str(R.string.step_out_android)
    "Bluetooth" -> str(R.string.step_out_bt)
    "Equipo" -> str(R.string.step_out_device)
    else -> stageTitle(title)
}

/** El título de una etapa del motor en el idioma de la interfaz (el motor los nombra en español, como identificadores). */
private fun stageTitle(title: String) = when (title) {
    "Ecualizador" -> str(R.string.equalizer)
    "Volumen" -> str(R.string.volume)
    "Salida" -> str(R.string.step_output)
    "Fuente" -> str(R.string.step_source)
    "Envío" -> str(R.string.step_delivery)
    "Entre canciones" -> str(R.string.step_between)
    else -> title
}

/** "6 pasos · nada cambió" solo cuando el nivel lo asegura; si no, el nivel dice qué pasó. */
internal fun pathSummary(steps: Int, level: Player.Level?): String {
    // Solo lo confirmado: "solicitado" o el Quad DAC (con el volumen de Android) no aseguran que nada cambió.
    val unchanged = level in setOf(Player.Level.PATH_BIT_PERFECT, Player.Level.REMOTE_ORIGINAL, Player.Level.REMOTE_PCM)
    return str(R.string.path_summary, qty(R.plurals.steps, steps), when {
        unchanged -> str(R.string.path_unchanged)
        level != null -> level.label.replaceFirstChar { it.lowercase() }
        else -> str(R.string.path_no_engine)
    })
}
