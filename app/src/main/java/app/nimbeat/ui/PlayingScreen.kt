package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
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
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.OutputChip
import app.nimbeat.ui.components.PlayerTabs
import app.nimbeat.ui.components.QualityStrip
import app.nimbeat.ui.components.Transport as AmbientTransport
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val top: @Composable () -> Unit = { TopLine(player, library, open, actions, onClose, track, onPicker) }
        val stage: @Composable (Modifier) -> Unit = { m -> Stage(player, library, track, panel, false, onPicker, onEqualizer, onLyrics, m) }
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
private fun TopLine(player: Player, library: Library, open: (Page) -> Unit, actions: SongActions?, onClose: (() -> Unit)?, track: Player.Track, onOutput: () -> Unit) {
    val album = (player.meta[track.uri] ?: track.tags)?.album
    val remote = player.target
    val scope = rememberCoroutineScope()
    val link = remote == null && track.info != null && !album.isNullOrBlank()
    val label = if (remote != null) stringResource(R.string.playing_on) else stringResource(R.string.playing_from)
    val name = remote?.let { player.nameOf(it) } ?: album?.takeIf { it.isNotBlank() } ?: stringResource(R.string.your_queue)
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onClose != null) IconButton44(LineIcons.Down, stringResource(R.string.close_playing), onClose, tint = Nb.ink)
        else Spacer(Modifier.size(44.dp))
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(enabled = link, onClickLabel = stringResource(R.string.go_to_album)) {
            val id = track.info?.trackId ?: return@clickable
            scope.launch {
                val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                if (albumId != null) open(Page.Album(albumId))
            }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 11.sp, color = Nb.muted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (link) Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
            }
        }
        val (fullName, icon) = liveOutput(player)
        val short = if (remote != null) player.nameOf(remote) else player.deviceLabel
        val level = player.path?.level
        OutputChip(icon, short.ifBlank { fullName }, level?.tone?.let(::toneColor) ?: Nb.muted, onClick = onOutput,
            contentDescription = stringResource(R.string.sound_chip, short.ifBlank { fullName }) + (level?.let { ", ${it.label}" } ?: ""))
        val id = track.info?.trackId
        if (actions != null && id != null) Box {
            var menu by remember { mutableStateOf(false) }
            IconButton44(LineIcons.More, stringResource(R.string.song_more_options), { menu = true })
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface) {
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
        } else Spacer(Modifier.size(44.dp))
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
            .shadow(18.dp, RoundedCornerShape(26.dp), clip = false)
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
    ) { ArtImage(track.artPath, Modifier.fillMaxSize(), corner = 26.dp, px = 900) }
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
            val album = copy?.year?.takeIf { it > 0 }?.toString()
            if (album != null) {
                if (m?.artist != null) Text(" · ", fontSize = 15.sp, color = Nb.soft)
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
    val color = level?.tone?.let(::toneColor) ?: Nb.muted
    val converted = copy?.offline == true && copy.offlineNote.contains(" · ")
    val format = (if (converted) src?.codec?.uppercase(Locale.ROOT) else null) ?: copy?.format ?: src?.codec?.uppercase(Locale.ROOT) ?: ""
    val bits = if (converted) src?.bits ?: 0 else copy?.bitDepth?.takeIf { it > 0 } ?: src?.bits ?: 0
    val rate = if (converted) src?.sampleRate ?: 0 else copy?.sampleRate?.takeIf { it > 0 } ?: src?.sampleRate ?: 0
    val kbps = src?.bitrate?.takeIf { it > 0 }?.let { it / 1000 } ?: copy?.bitrateKbps?.takeIf { it > 0 }
    val detail = (listOfNotNull(format.takeIf { it.isNotBlank() },
        if (bits > 0 && rate > 0) "$bits bit / ${kilo(rate)} kHz" else null) +
        listOfNotNull(kbps?.let { "${thousands(it)} kbps" })).joinToString(" · ")
    val steps = player.path?.stages?.size?.let { it + 1 }
    val pathLabel = stringResource(R.string.signal_path_cd, level?.label ?: stringResource(R.string.no_data))
    QualityStrip(level = level?.label ?: stringResource(R.string.signal_path),
        summary = if (steps != null) pathSummary(steps, level) else stringResource(R.string.path_no_engine),
        detail = detail, color = color, dots = 6, onClick = onSignalPath,
        modifier = Modifier.semantics { contentDescription = pathLabel },
        onClickLabel = stringResource(R.string.open_signal_path))
}

/** 44100 → "44.1", 96000 → "96": para "24/96". */
private fun kilo(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else "%.1f".format(Locale.ROOT, hz / 1000.0)

/** Letras · Cola · Ecualizador y la salida, pegados al menú (D-127). Tocar de nuevo el activo vuelve a la portada. */
@Composable
private fun ActionRow(player: Player, panel: Panel, onPanel: (Panel) -> Unit, onPicker: () -> Unit) {
    PlayerTabs(listOf(stringResource(R.string.panel_lyrics), stringResource(R.string.panel_queue), stringResource(R.string.sound)),
        selected = when (panel) { Panel.LYRICS -> 0; Panel.QUEUE -> 1; Panel.EQ -> 2; else -> null },
        onSelect = { i -> when (i) {
            0 -> onPanel(Panel.LYRICS); 1 -> onPanel(Panel.QUEUE); else -> onPanel(Panel.EQ)
        } },
        icons = mapOf(0 to LineIcons.Lyrics, 1 to LineIcons.Queue, 2 to LineIcons.Eq), equalWidth = true)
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
    val enabled = !player.busy
    AmbientTransport(playing = player.playing && !player.paused, shuffle = player.shuffle, repeat = player.repeat != Player.Repeat.OFF,
        onShuffle = { player.toggleShuffle() }, onPrevious = { if (enabled) player.previous() },
        onPlayPause = { if (enabled) player.togglePause() }, onNext = { if (enabled && player.hasNext) player.next() },
        onRepeat = { player.cycleRepeat() })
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
    var qualityOpen by remember { mutableStateOf(false) }
    val sources = rememberSources(library)
    choosing?.let { t -> CopyChooserDialog(library, player, t) { choosing = null } }
    if (qualityOpen) CopyModeDialog(str(R.string.cr_queue_quality), QUEUE_MODES, player.queueMode, player.queueOrder, sources, playlist = false,
        onApply = { m, o, now -> qualityOpen = false; player.setQueueMode(m, o, now) }, onDismiss = { qualityOpen = false })
    val pick: (Player.Track) -> Unit = { choosing = it }
    val queue = player.queue.toList()
    val current = player.index
    val first = player.firstEditable.coerceAtMost(queue.size)
    val entries = queue.mapIndexed { i, t -> i to t }
    val userAdded = entries.drop(first).takeWhile { it.second.addedByUser }
    val rest = entries.drop(first + userAdded.size)
    val locked = entries.subList((current + 1).coerceIn(0, queue.size), first.coerceAtLeast((current + 1).coerceIn(0, queue.size)))
    val restFrom = rest.firstOrNull()?.second?.let { (player.meta[it.uri] ?: it.tags)?.album ?: it.folder }
    val skipped = queue.count { it.blocked }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        item { QueueHeading(str(R.string.np_playing_now)) }
        entries.getOrNull(current)?.let { (i, t) -> item(key = "now${t.key}") { QueueLine(player, i, t, first, queue.lastIndex, editable = false, onCopy = pick, onQuality = { qualityOpen = true }) } }
        if (skipped > 0) item {
            Text(pluralStringResource(R.plurals.skipped, skipped, thousands(skipped)), fontSize = 11.sp, color = Nb.muted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }
        items(locked, key = { "lock${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, editable = false, onCopy = pick, onQuality = { qualityOpen = true }) }
        if (userAdded.isNotEmpty()) {
            item { QueueHeading(str(R.string.queue_added_by_you), actionLabel = str(R.string.queue_clear_short), onAction = { player.clearUpcoming() }) }
            items(userAdded, key = { "added${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, editable = true, onCopy = pick, onQuality = { qualityOpen = true }) }
        }
        if (rest.isNotEmpty()) {
            item { QueueHeading(if (restFrom.isNullOrBlank()) str(R.string.queue_after) else str(R.string.queue_coming_up_from, restFrom), lock = true,
                actionLabel = if (userAdded.isEmpty()) str(R.string.queue_clear_short) else null, onAction = if (userAdded.isEmpty()) ({ player.clearUpcoming() }) else null) }
            items(rest, key = { "rest${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, editable = true, onCopy = pick, onQuality = { qualityOpen = true }) }
        }
        if (queue.size <= first) item {
            Text(stringResource(R.string.queue_nothing_next), fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
private fun QueueHeading(text: String, lock: Boolean = false, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = NbType.overline, color = Nb.muted,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (lock) Icon(LineIcons.Lock, null, tint = Nb.muted, modifier = Modifier.size(14.dp))
        if (actionLabel != null && onAction != null) TextAction(actionLabel, onAction, color = Nb.soft)
    }
}

@Composable
private fun QueueLine(player: Player, i: Int, t: Player.Track, first: Int, last: Int, editable: Boolean, onCopy: (Player.Track) -> Unit, onQuality: () -> Unit) {
    val m = player.meta[t.uri] ?: t.tags
    val now = i == player.index
    val title = m?.title ?: t.name
    var menu by remember(t.key) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().alpha(if (t.blocked) .45f else 1f)
            .clickable(onClickLabel = stringResource(R.string.play)) { if (!now) player.queue.indexOfFirst { it.key == t.key }.takeIf { it >= 0 }?.let(player::playIndex) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (editable && t.addedByUser) {
            val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 38.dp.toPx() }
            var dragBy by remember(t.key) { mutableStateOf(0f) }
            Box(Modifier.width(28.dp).height(44.dp).pointerInput(t.key, i, first, last) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, delta ->
                        change.consume(); dragBy += delta
                        if (dragBy > threshold && i < last) { player.moveInQueue(t, i + 1); dragBy = 0f }
                        else if (dragBy < -threshold && i > first) { player.moveInQueue(t, i - 1); dragBy = 0f }
                    },
                    onDragEnd = { dragBy = 0f }, onDragCancel = { dragBy = 0f },
                )
            }, contentAlignment = Alignment.Center) {
                Icon(LineIcons.Handle, stringResource(R.string.queue_drag_x, title), tint = Nb.soft, modifier = Modifier.size(20.dp))
            }
        } else Spacer(Modifier.width(28.dp))
        ArtImage(t.artPath, Modifier.size(44.dp), corner = 10.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
            Text(title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Nb.text, fontWeight = FontWeight.Bold)
            Text(m?.artist ?: t.folder.takeIf { it.isNotEmpty() }.orEmpty(), fontSize = 13.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (editable) IconTap(LineIcons.Close, stringResource(R.string.queue_remove, title), { player.removeFromQueue(t) }, tint = Nb.soft)
        Box {
            IconTap(LineIcons.More, stringResource(R.string.more_options_x, title), { menu = true }, tint = Nb.muted)
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                DropdownMenuItem({ Text(str(R.string.cr_queue_quality), color = Nb.text) }, { menu = false; onQuality() })
                if (t.info != null) DropdownMenuItem({ Text(str(R.string.queue_pick_copy, title), color = Nb.text) }, { menu = false; onCopy(t) })
                if (editable) {
                    DropdownMenuItem({ Text(str(R.string.queue_move_up, title), color = if (i > first) Nb.text else Nb.muted) }, { menu = false; player.moveInQueue(t, i - 1) }, enabled = i > first)
                    DropdownMenuItem({ Text(str(R.string.queue_move_down, title), color = if (i < last) Nb.text else Nb.muted) }, { menu = false; player.moveInQueue(t, i + 1) }, enabled = i < last)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- ruta de señal (pantalla completa)

/** La ruta de señal a pantalla completa (se abre con el chip de calidad, D-121). */
@Composable
fun SignalPathPage(player: Player, onBack: () -> Unit, onOutputs: () -> Unit) {
    val track = player.current
    val path = player.path
    var meanings by rememberSaveable { mutableStateOf(false) }
    val steps = (if (track != null) listOf(Player.Stage("Fuente", origin(track))) else emptyList()) + path?.stages.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { SubpageHeader(documentTitle(), onBack, subtitle = stringResource(R.string.signal_path_subtitle)) }
        if (path == null) {
            item { Text(stringResource(R.string.signal_path_empty), color = Nb.soft, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp)) }
        } else {
            val level = path.level
            val tint = level?.let { toneColor(it.tone) } ?: Nb.muted
            val good = level?.tone == Player.Tone.GOOD
            val bannerBg = if (good) Nb.okBg else tint.copy(alpha = .12f)
            val stepBg = if (good) Nb.okBg else tint.copy(alpha = .14f)
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bannerBg).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(LineIcons.Check, null, tint = tint, modifier = Modifier.size(22.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(level?.label ?: stringResource(R.string.path_no_engine), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = tint)
                        val note = path.note ?: if (level == Player.Level.PATH_BIT_PERFECT) stringResource(R.string.path_banner_good)
                            else pathSummary(steps.size, level)
                        if (note.isNotBlank()) Text(note, fontSize = 13.sp, color = tint.copy(alpha = .82f), lineHeight = 18.sp)
                    }
                }
            }
            item {
                Column {
                    steps.forEachIndexed { i, s ->
                        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                            Column(Modifier.width(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.padding(top = 2.dp).size(26.dp).clip(CircleShape).background(stepBg), contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", fontFamily = Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tint)
                                }
                                if (i < steps.lastIndex) Box(Modifier.width(2.dp).weight(1f).background(Nb.line))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f).padding(bottom = 18.dp)) {
                                Text(stepName(s.title), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                                val processing = s.title == "Motor"
                                Text(if (processing) processingMain(player) else s.detail, fontSize = 14.sp, color = Nb.text, lineHeight = 19.sp, modifier = Modifier.padding(top = 2.dp))
                                val note = if (processing) processingNote(player, s.detail) else stageExplanation(s.title)?.let { stringResource(it) }.orEmpty()
                                if (note.isNotBlank()) Text(note, fontSize = 12.sp, color = Nb.muted, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nb.surface).clickable(onClickLabel = stringResource(R.string.path_meaning_title)) { meanings = !meanings }.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.path_meaning_title), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
                        Icon(if (meanings) LineIcons.Down else LineIcons.Chevron, null, tint = Nb.soft, modifier = Modifier.size(18.dp))
                    }
                    if (meanings) Text(stringResource(R.string.path_meaning_body), fontSize = 13.sp, color = Nb.soft, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun documentTitle(): String = stringResource(R.string.signal_path)

private fun stageExplanation(title: String): Int? = when (title) {
    "Fuente" -> R.string.path_note_source
    "Origen" -> R.string.path_note_file
    "Decodificador" -> R.string.path_note_decode
    "Volumen" -> R.string.path_note_volume
    "Salida" -> R.string.path_note_output
    else -> null
}

@Composable
private fun processingMain(player: Player): String {
    val d = player.dsp
    val active = buildList {
        if (d.eqActive) add(str(R.string.equalizer))
        if (d.crossfeed > 0) add(str(R.string.crossfeed))
        if (player.rgMode != Player.RgMode.OFF) add(str(R.string.replaygain))
    }
    return if (active.isEmpty()) str(R.string.path_nothing_applied) else str(R.string.path_applied_x, active.joinToString(", "))
}

@Composable
private fun processingNote(player: Player, rate: String): String {
    val d = player.dsp
    val off = buildList {
        if (!d.eqActive) add(str(R.string.equalizer))
        if (d.crossfeed == 0) add(str(R.string.crossfeed))
        if (player.rgMode == Player.RgMode.OFF) add(str(R.string.replaygain))
    }
    return listOfNotNull(if (off.isEmpty()) null else str(R.string.path_off_x, off.joinToString(", ")), rate).joinToString(" · ")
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
    var width by remember { mutableStateOf(0) }
    val enabled = player.source != null && !player.busy
    val shown = dragging ?: (position / duration).toFloat().coerceIn(0f, 1f)
    val seekDescription = stringResource(R.string.seek_description, Player.time(shown * duration), Player.time(duration))
    Column(Modifier.padding(horizontal = 4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(24.dp).onSizeChanged { width = it.width }
            .pointerInput(enabled, width, duration) {
                detectTapGestures { p -> if (enabled && width > 0) player.seek((p.x / width).coerceIn(0f, 1f) * duration) }
            }
            .pointerInput(enabled, width, duration) {
                detectHorizontalDragGestures(
                    onDragStart = { p -> if (enabled && width > 0) dragging = (p.x / width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let { player.seek(it * duration) }; dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, amount -> if (enabled && width > 0) { change.consume(); dragging = ((dragging ?: shown) + amount / width).coerceIn(0f, 1f) } }
            }
            .onKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        val delta = if (event.key == Key.DirectionLeft) -5.0 else 5.0
                        dragging = null
                        player.seek((player.positionSeconds() + delta).coerceIn(0.0, duration))
                        true
                    }
                    else -> false
                }
            }
            .focusable(enabled = enabled)
            .semantics {
                contentDescription = seekDescription
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { value ->
                    if (enabled) {
                        dragging = null
                        player.seek(value.coerceIn(0f, 1f) * duration)
                        true
                    } else false
                }
            }
        ) {
            val cy = size.height / 2f
            val r = 3.dp.toPx()
            drawRoundRect(color = Nb.line, topLeft = Offset(0f, cy - r), size = Size(size.width, r * 2), cornerRadius = CornerRadius(r))
            drawRoundRect(color = Nb.primary, topLeft = Offset(0f, cy - r), size = Size(size.width * shown, r * 2), cornerRadius = CornerRadius(r))
            drawCircle(color = Nb.primary, radius = 7.dp.toPx(), center = Offset((size.width * shown).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx()), cy))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Player.time(shown * duration), fontFamily = Mono, fontSize = 13.sp, color = Nb.soft)
            Text("-" + Player.time((duration - shown * duration).coerceAtLeast(0.0)), fontFamily = Mono, fontSize = 13.sp, color = Nb.soft)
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
    "Motor" -> str(R.string.step_processing)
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
