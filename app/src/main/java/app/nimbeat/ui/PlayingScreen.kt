package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.em
import app.nimbeat.library.DownloadQuality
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
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import app.nimbeat.ui.components.PlayerTabs
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.QualityStrip
import app.nimbeat.ui.components.Transport as AmbientTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.runtime.rememberUpdatedState

/** Los paneles del reproductor (D-121): cambian lo de arriba sin mover los controles. */
private enum class Panel { COVER, LYRICS, QUEUE }

/**
 * Colores propios de Reproduciendo (`.player`): el fondo de la portada ([top], [side] y [base]: `--pt`, `--pt2` y
 * `--pbase`), la tinta [ink] y el texto secundario [muted] (`--pf` y `--pmu`) y el vidrio de `.pg`.
 */
internal class PlayerColors(val dark: Boolean, val top: Color, val side: Color, val base: Color) {
    val ink = if (dark) Color(0xFFFCEDEB) else Color(0xFF1B1418)
    val muted = if (dark) DARK_MUTED else LIGHT_MUTED
    val glass = Color.White.copy(alpha = if (dark) .10f else .55f)
    val glassLine = Color.White.copy(alpha = if (dark) .14f else .80f)

    companion object {
        val DARK_MUTED = Color(0xFFE2C6C1)
        val LIGHT_MUTED = Color(0xFF4F454A)
    }
}

/** Los colores de lo que suena; sin portada o con «Color de la portada» apagado, los del color de reposo. */
@Composable
internal fun playerColors(): PlayerColors {
    val dark = Nb.dark
    val tones = Nb.player ?: remember(Nb.palette, dark) {
        if (dark && Nb.palette.id == Palettes.Grafito.id) List(3) { Color.Black } else CoverColor.playerFrom(Nb.palette.accent, dark)
    }
    return PlayerColors(dark, tones[0], tones[1], tones[2])
}

internal val LocalPlayerColors = compositionLocalOf<PlayerColors> { error("Fuera de Reproduciendo") }

/** El fondo de Reproduciendo: dos degradados sobre `--pbase`, hasta detrás de las barras del sistema. */
@Composable
internal fun PlayerBackdrop(modifier: Modifier = Modifier) {
    val c = playerColors()
    val top by animateColorAsState(c.top, tween(300), label = "player-top")
    val side by animateColorAsState(c.side, tween(300), label = "player-side")
    val base by animateColorAsState(c.base, tween(300), label = "player-base")
    Box(modifier.drawBehind {
        drawRect(base)
        // En CSS la primera capa va arriba: se dibujan al revés.
        drawRect(EllipticalGradient(side, 0f, size.height, size.width * 0.80f, size.height * 0.50f))
        drawRect(EllipticalGradient(top, size.width * 0.50f, size.height * 0.18f, size.width, size.height * 0.55f, end = 0.75f))
    })
}

/**
 * Reproduciendo (`playerHTML`): arriba de dónde suena, la salida y ⋮; la portada o el panel abierto (letras, cola o
 * ecualizador); y abajo título, franja de calidad, progreso, controles y Letras · Cola · Sonido. Desde 700 dp (o a lo
 * ancho desde 600), dos columnas.
 */
@Composable
fun PlayingScreen(player: Player, library: Library, open: (Page) -> Unit, onSignalPath: () -> Unit, onOutputs: () -> Unit, onPicker: () -> Unit = onOutputs,
                  actions: SongActions? = null, onSources: () -> Unit = {},
                  onLyrics: (LyricsPage) -> Unit = {}, onClose: (() -> Unit)? = null) {
    val colors = playerColors()
    CompositionLocalProvider(LocalPlayerColors provides colors, LocalContentColor provides colors.ink) {
        val track = player.current
        if (track == null) NothingPlaying(player, library, actions, onSources, onClose)
        else NowPlaying(player, library, track, open, onSignalPath, onPicker, actions, onLyrics, onClose)
    }
}

@Composable
private fun NowPlaying(
    player: Player, library: Library, track: Player.Track, open: (Page) -> Unit, onSignalPath: () -> Unit, onPicker: () -> Unit,
    actions: SongActions?, onLyrics: (LyricsPage) -> Unit, onClose: (() -> Unit)?,
) {
    var panel by rememberSaveable { mutableStateOf(Panel.COVER) }
    val lyricsOptions = remember { mutableStateOf<(() -> Unit)?>(null) }
    val sheets = LocalSheets.current
    val sources = rememberSources(library)
    val openQuality = {
        sheets.show {
            CopyModeSheet(library, str(R.string.cr_queue_quality), QUEUE_MODES, player.queueMode, player.queueOrder, sources, playlist = false, onApply = player::setQueueMode)
        }
    }
    val quality by rememberUpdatedState(openQuality)
    val queueActions = remember(player, sheets) {
        QueueActions(player, sheets, { t -> sheets.show { CopyChooserSheet(library, player, t) } }, { quality() })
    }

    val trackId = track.info?.trackId
    // El ⋮: la hoja de canción del paso 3, más lo propio del panel abierto.
    val extras = buildList {
        if (panel == Panel.QUEUE) {
            add(SongMenuOptions.Extra(str(R.string.cr_queue_quality), LineIcons.Sort, onClick = openQuality))
            if (player.queue.size > player.firstEditable) add(SongMenuOptions.Extra(str(R.string.queue_clear_upcoming), LineIcons.Close) { queueActions.clearUpcoming() })
        }
        if (panel == Panel.LYRICS) lyricsOptions.value?.let { openLyrics -> add(SongMenuOptions.Extra(str(R.string.ly_options), LineIcons.Lyrics) { openLyrics() }) }
    }
    val menuTitle = (player.meta[track.uri] ?: track.tags)?.title ?: track.name
    val menuArtist = (player.meta[track.uri] ?: track.tags)?.artist.orEmpty()
    val menu: (() -> Unit)? = when {
        actions != null && trackId != null -> ({ actions.menu(trackId, SongMenuOptions(extra = extras)) })
        extras.isNotEmpty() -> ({ sheets.show { MissingSongMenu(menuTitle, menuArtist, SongMenuOptions(extra = extras), sheets::close) } })
        else -> null
    }

    val top: @Composable () -> Unit = { TopRow(player, library, open, track, onClose, onPicker, menuTitle, menu) }
    val stage: @Composable (Modifier) -> Unit = { m ->
        Stage(player, library, track, panel, onLyrics, lyricsOptions, queueActions, m)
    }
    val bottom: @Composable () -> Unit = {
        val c = LocalPlayerColors.current
        player.message?.let { PlayerBanner(it) }
        player.warning?.let { PlayerBanner(it) }
        TitleRow(player, track, library, open)
        if (player.busy) LoadingStrip(track) else SignalStrip(player, track, onSignalPath)
        SeekBar(player)
        Transport(player)
        if (player.suspended && !player.parked) Text(stringResource(R.string.play_suspended), style = NbType.body.copy(fontSize = 12.sp),
            color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        ActionRow(panel, onSound = onPicker) { panel = if (panel == it) Panel.COVER else it }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp || maxWidth >= 600.dp && maxWidth > maxHeight
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        // Pantalla baja o letra grande: se desplaza en vez de aplastar la portada o dejar controles fuera.
        val low = !wide && maxHeight < 600.dp * scale
        // Un teléfono en horizontal: menos aire arriba, abajo y entre partes, para que los controles queden a la vista sin desplazar.
        val short = wide && maxHeight < 420.dp * scale
        val gap = if (short) 6.dp else 12.dp
        when {
            wide -> Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = if (short) 4.dp else 10.dp, bottom = if (short) 8.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(gap)) {
                top()
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    stage(Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) { bottom() }
                    }
                }
            }
            low -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                top()
                stage(Modifier.fillMaxWidth().height(if (panel == Panel.COVER) 200.dp else 260.dp))
                bottom()
            }
            else -> Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                top()
                stage(Modifier.weight(1f).fillMaxWidth())
                bottom()
            }
        }
    }
}

/** Botón redondo de 44 de Reproduciendo (`.ib.pg`); el de cerrar lleva borde y el ⋮ no. */
@Composable
private fun PlayerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, border: Boolean, onClick: () -> Unit) {
    val c = LocalPlayerColors.current
    Box(Modifier.size(44.dp).clip(CircleShape).background(c.glass)
        .then(if (border) Modifier.border(1.dp, c.glassLine, CircleShape) else Modifier)
        .clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c.ink, modifier = Modifier.size(20.dp))
    }
}

/** «Reproduciendo desde <álbum>» (o «Reproduciendo en <equipo>»), la salida y ⋮. */
@Composable
private fun TopRow(
    player: Player, library: Library, open: (Page) -> Unit, track: Player.Track, onClose: (() -> Unit)?, onOutput: () -> Unit,
    title: String, menu: (() -> Unit)?,
) {
    val c = LocalPlayerColors.current
    val album = (player.meta[track.uri] ?: track.tags)?.album
    val remote = player.target
    val scope = rememberCoroutineScope()
    val link = remote == null && track.info != null && !album.isNullOrBlank()
    val label = if (remote != null) stringResource(R.string.playing_on) else stringResource(R.string.playing_from)
    val name = remote?.let { player.nameOf(it) } ?: album?.takeIf { it.isNotBlank() } ?: stringResource(R.string.your_queue)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onClose != null) PlayerButton(LineIcons.Down, stringResource(R.string.close_playing), border = true, onClose)
        else Spacer(Modifier.size(44.dp))
        Column(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
            .clickable(enabled = link, onClickLabel = stringResource(R.string.go_to_album)) {
                val id = track.info?.trackId ?: return@clickable
                scope.launch {
                    val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                    if (albumId != null) open(Page.Album(albumId))
                }
            }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(label, style = NbType.body.copy(fontSize = 11.sp, letterSpacing = 0.3.sp), color = c.muted, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = NbType.body.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (link) Icon(LineIcons.Chevron, null, tint = c.muted.copy(alpha = .7f), modifier = Modifier.size(14.dp))
            }
        }
        val (fullName, icon) = liveOutput(player)
        val short = if (remote != null) player.nameOf(remote) else player.deviceLabel
        val level = player.path?.level
        val desc = stringResource(R.string.sound_chip, short.ifBlank { fullName }) + (level?.let { ", ${it.label}" } ?: "")
        Row(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(c.glass)
            .clickable(role = Role.Button, onClick = onOutput).semantics { contentDescription = desc }.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(16.dp))
            Text(shortOutputName(short.ifBlank { fullName }), style = NbType.body.copy(fontSize = 12.5.sp), fontWeight = FontWeight.ExtraBold,
                color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
            Box(Modifier.size(7.dp).background(levelColor(level, player.path?.stages.orEmpty()) ?: c.muted, CircleShape))
        }
        if (menu != null) PlayerButton(LineIcons.More, str(R.string.more_options_x, title), border = false, menu)
        else Spacer(Modifier.size(44.dp))
    }
}

/**
 * Portada que se desliza (D-161, N-3): a la izquierda, la siguiente canción; a la derecha, la anterior. Sigue al dedo
 * girando un poco (`#pcv`): al pasar los 70 dp sale por un lado y la nueva entra por el otro. Con «Quitar animaciones»
 * del sistema cambia sin moverse. Los botones de anterior y siguiente siguen siendo la alternativa sin gesto.
 */
@Composable
private fun SwipeCover(player: Player, track: Player.Track, modifier: Modifier) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val still = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val scope = rememberCoroutineScope()
    val dx = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 70.dp.toPx() }
    LaunchedEffect(track.uri) { if (!leaving) dx.snapTo(0f) }
    Box(
        modifier
            .graphicsLayer {
                val d = if (still) 0f else dx.value
                translationX = d * 0.6f
                rotationZ = d / density * 0.01f
                alpha = 1f - (kotlin.math.abs(d / density) / 600f).coerceAtMost(0.5f)
                // Sin capa aparte: con ella la sombra saldría recortada mientras se arrastra.
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .nbShadow(NbShadows.player, RoundedCornerShape(26.dp))
            .pointerInput(track.uri) {
                val width = size.width.toFloat()
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val v = dx.value
                        val way = if (v <= -threshold && player.hasNext) -1 else if (v >= threshold) 1 else 0
                        scope.launch {
                            if (way == 0) dx.animateTo(0f, tween(if (still) 0 else 200))
                            else {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                leaving = true
                                // Sale hasta -120 % de la portada (el desplazamiento es 0,6 del dedo) y la nueva entra desde el 40 %.
                                if (!still) dx.animateTo(way * width * 2f, tween(180))
                                if (way < 0) player.next() else player.previous()
                                if (still) dx.snapTo(0f) else { dx.snapTo(-way * width * 0.67f); dx.animateTo(0f, tween(220)) }
                                leaving = false
                            }
                        }
                    },
                    onDragCancel = { scope.launch { dx.animateTo(0f) } },
                ) { change, amount -> change.consume(); scope.launch { dx.snapTo(dx.value + amount) } }
            },
    ) {
        ArtImage(track.artPath, Modifier.fillMaxSize(), corner = 26.dp, px = 900)
    }
}

/** El área grande: portada (hasta 290), letras o cola. */
@Composable
private fun Stage(player: Player, library: Library, track: Player.Track, panel: Panel, onLyrics: (LyricsPage) -> Unit,
                  lyricsOptions: MutableState<(() -> Unit)?>, queueActions: QueueActions, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        when (panel) {
            Panel.COVER -> SwipeCover(player, track, Modifier.size(min(min(maxWidth, maxHeight), 290.dp)))
            Panel.LYRICS -> LyricsPanel(player, library, track, onLyrics, lyricsOptions)
            Panel.QUEUE -> QueuePanel(player, queueActions)
        }
    }
}

/** `.banner.pg`: un aviso del reproductor (p. ej. que suena otra copia), encima del título. */
@Composable
private fun PlayerBanner(text: String) {
    val c = LocalPlayerColors.current
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.glass).border(1.dp, c.glassLine, shape).padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LineIcons.Info, null, tint = c.ink, modifier = Modifier.size(18.dp))
        Text(text, style = NbType.body.copy(fontSize = 13.5.sp), color = c.ink, modifier = Modifier.weight(1f))
    }
}

/** Título (22), artista · año y Me gusta. */
@Composable
private fun TitleRow(player: Player, track: Player.Track, library: Library, open: (Page) -> Unit) {
    val c = LocalPlayerColors.current
    val m = player.meta[track.uri] ?: track.tags
    val copy = track.info?.copy
    val scope = rememberCoroutineScope()
    val titleStyle = NbType.body.copy(fontSize = 22.sp, lineHeight = 1.15.em, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
    val sub = NbType.body.copy(fontSize = 14.5.sp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(m?.title ?: track.name, style = titleStyle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.cssLineBox(titleStyle))
            Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                m?.artist?.let { artist ->
                    Box(Modifier.weight(1f, fill = false).heightIn(min = 32.dp).clickable(enabled = track.info != null, onClickLabel = stringResource(R.string.go_to_artist)) {
                        scope.launch {
                            val name = Names.splitArtists(artist).firstOrNull() ?: artist
                            val id = withContext(Dispatchers.IO) { library.dao.artistId(Names.key(name)) }
                            if (id != null) open(Page.Artist(id, name))
                        }
                    }, contentAlignment = Alignment.CenterStart) {
                        Text(artist, style = sub, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val year = copy?.year?.takeIf { it > 0 }?.toString()
                if (year != null) {
                    if (m?.artist != null) Text(" · ", style = sub, color = c.muted)
                    Box(Modifier.heightIn(min = 32.dp).clickable(enabled = track.info != null, onClickLabel = stringResource(R.string.go_to_album)) {
                        val id = track.info?.trackId ?: return@clickable
                        scope.launch {
                            val albumId = withContext(Dispatchers.IO) { library.dao.tracks(listOf(id)).firstOrNull()?.albumId }
                            if (albumId != null) open(Page.Album(albumId))
                        }
                    }, contentAlignment = Alignment.CenterStart) {
                        Text(year, style = sub, color = c.muted, maxLines = 1)
                    }
                }
            }
        }
        track.info?.trackId?.let { id -> LikeButton(library, id) }
    }
}

/** Me gusta (D-127): se guarda en la biblioteca por canción, así una canción repetida en varias fuentes queda marcada una vez. */
@Composable
private fun LikeButton(library: Library, trackId: Long) {
    val c = LocalPlayerColors.current
    val liked by remember(trackId) { library.dao.likedFlow(trackId) }.collectAsState(false)
    val label = if (liked) stringResource(R.string.unlike) else stringResource(R.string.liked)
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button) { library.setLiked(trackId, !liked) }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(if (liked) HeartFilled else LineIcons.Heart, null, tint = c.ink, modifier = Modifier.size(20.dp))
    }
}

internal val Like: androidx.compose.ui.graphics.Color get() = Nb.like

/** Lo que pasa con el sonido, para el color de la salida y de los pasos: `.dot` del chip (`lvl()` del prototipo). */
private fun levelColor(level: Player.Level?, stages: List<Player.Stage>): Color? = level?.let {
    when (soundTone(it, stages)) {
        SoundTone.BAD -> Color(0xFFFF9E92)
        SoundTone.WARN -> Color(0xFFF0B86E)
        SoundTone.OK -> Color(0xFF6FD39B)
    }
}

/** Verde, ámbar o rojo (`lvl()`): el mismo criterio en el punto del chip, la franja, la hoja de Sonido y la ruta. */
internal enum class SoundTone { OK, WARN, BAD }

internal fun soundTone(level: Player.Level, stages: List<Player.Stage>): SoundTone = when {
    level == Player.Level.RESAMPLED || level == Player.Level.RATE_MISMATCH || level == Player.Level.CLOCK_INVALID ||
        stages.any { it.title == "Bluetooth" } -> SoundTone.BAD
    level == Player.Level.PROCESSED || level == Player.Level.DIGITAL_VOLUME || level == Player.Level.RESAMPLED_NIMBEAT ||
        level == Player.Level.DSD_TO_PCM || level == Player.Level.REMOTE_CONVERTED || level == Player.Level.MIXED -> SoundTone.WARN
    else -> SoundTone.OK
}

/** Los niveles que aseguran que nada cambió; con los demás no se afirma. */
private val UNCHANGED_LEVELS = setOf(Player.Level.PATH_BIT_PERFECT, Player.Level.REMOTE_ORIGINAL, Player.Level.REMOTE_PCM)

/** La explicación bajo el nivel en la hoja de Sonido: solo lo que la app sabe de [path]. */
internal fun soundSummary(player: Player, path: Player.Path): String {
    val shown = shownSteps(player, path)
    val steps = shown.size
    if (path.level in UNCHANGED_LEVELS) return pathSummary(steps, path.level)
    if (path.stages.any { it.title == "Bluetooth" }) return str(R.string.sound_bt_reencodes)
    val changed = shown.count { it.changes }
    return if (changed == 0) qty(R.plurals.steps, steps) else qty(R.plurals.sound_steps_change, changed, changed, qty(R.plurals.steps, steps))
}

private val PROCESSING_STAGES = setOf("ReplayGain", "Ecualizador", "Crossfeed", "Balance")

/**
 * Un paso de los que ve la persona (D-158): una o varias etapas del motor bajo un mismo nombre. [title] es el nombre
 * del motor que lo identifica («Origen», «Motor», «Salida»…).
 */
internal data class ShownStep(val title: String, val parts: List<Part>) {
    /** [unknown]: no la dio el motor; se sabe que está, pero no si cambia las muestras. */
    data class Part(val stage: Player.Stage, val changed: Boolean = false, val unknown: Boolean = false)

    val changes: Boolean get() = parts.any { it.changed }
}

/** Bajo qué paso va cada etapa. Las de un equipo de la red («Envío», «Equipo», «Entre canciones») quedan como están. */
private fun stepOf(stage: String) = when (stage) {
    "Origen", "MQA" -> "Origen"
    "Motor", in PROCESSING_STAGES -> "Motor"
    "Android", "Salida", "Bluetooth" -> "Salida"
    else -> stage
}

/**
 * Los pasos de la ruta (Source, File, Decode, Processing, Volume, Output), a partir de las etapas del motor. Es la única
 * agrupación: la usan la ruta, la hoja de Sonido y la franja de Reproduciendo, para que los tres cuenten lo mismo.
 * [source] es de dónde viene la canción; null la deja fuera.
 */
internal fun shownSteps(player: Player, path: Player.Path, source: String? = ""): List<ShownStep> {
    val changed = changedStages(player, path)
    val parts = path.stages.mapIndexed { i, s -> ShownStep.Part(s, changed = i + 1 in changed) }.toMutableList()
    // Con el volumen de Android (el mismo caso en que la hoja muestra su deslizador) el motor no siempre da la etapa.
    if (player.target == null && player.volumeControl == Player.VolumeControl.ANDROID && path.stages.none { it.title == "Volumen" }) {
        parts += ShownStep.Part(Player.Stage("Volumen", str(R.string.path_volume_android)), unknown = true)
    }
    val grouped = parts.groupBy { stepOf(it.stage.title) }
    // La salida va al final: por Android, el motor la nombra antes que el volumen.
    val steps = grouped.keys.sortedBy { it == "Salida" }.map { ShownStep(it, grouped.getValue(it)) }
    val first = source?.let { ShownStep("Fuente", listOf(ShownStep.Part(Player.Stage("Fuente", it)))) }
    return listOfNotNull(first) + steps
}

/**
 * Las etapas de la ruta que cambian el sonido (su número en el dibujo, contando la fuente como 0). Solo las que la app
 * sabe que actuaron: ante la duda, no se marca.
 */
private fun changedStages(player: Player, path: Player.Path): Set<Int> {
    val level = path.level
    val android = path.stages.indexOfFirst { it.title == "Android" }
    return path.stages.mapIndexedNotNull { i, s ->
        val changed = when (s.title) {
            // Con la ruta bit-perfect solo queda el DSD intacto: las etapas dicen que no se aplicaron.
            in PROCESSING_STAGES -> level != Player.Level.PATH_BIT_PERFECT
            "Motor" -> level == Player.Level.RESAMPLED_NIMBEAT || level == Player.Level.DSD_TO_PCM
            "Volumen" -> level == Player.Level.DIGITAL_VOLUME ||
                player.volumeControl == Player.VolumeControl.SOFTWARE && player.exclusiveVolume < 1f && level != Player.Level.PATH_BIT_PERFECT ||
                android in 0 until i && !player.directNow
            "Android" -> level == Player.Level.RESAMPLED
            "Bluetooth" -> true
            "Salida" -> level == Player.Level.RATE_MISMATCH || level == Player.Level.CLOCK_INVALID
            "Envío" -> level == Player.Level.REMOTE_CONVERTED
            else -> false
        }
        if (changed) i + 1 else null
    }.toSet()
}

/** La segunda línea de la franja: «6 pasos · nada cambió» solo si el nivel lo asegura; si no, qué cambió (o solo los pasos). */
private fun stripSummary(player: Player, path: Player.Path, shown: List<ShownStep>): String {
    val steps = shown.size
    val level = path.level
    if (level in UNCHANGED_LEVELS) return pathSummary(steps, level)
    val marked = shown.flatMap { step -> step.parts.filter { it.changed }.map { it.stage.title } }
    val processing = marked.filter { it in PROCESSING_STAGES }.map {
        when (it) { "Ecualizador" -> str(R.string.strip_eq); "Crossfeed" -> str(R.string.crossfeed); else -> it }
    }
    val parts = listOfNotNull(
        str(R.string.strip_bluetooth).takeIf { "Bluetooth" in marked },
        if (processing.isEmpty()) null else str(R.string.strip_processing, processing.joinToString(", ")),
        when {
            "Volumen" !in marked || level == Player.Level.DIGITAL_VOLUME -> null
            player.volumeControl == Player.VolumeControl.SOFTWARE -> str(R.string.strip_volume_digital)
            else -> str(R.string.strip_volume_android)
        },
    )
    return if (parts.isEmpty()) qty(R.plurals.steps, steps) else parts.joinToString(" · ")
}

/**
 * La franja de calidad (`.strip`): los pasos de la ruta, el nivel, qué pasó, y el formato y los kbps de lo que suena.
 * Al tocarla se abre la ruta completa.
 */
@Composable
private fun SignalStrip(player: Player, track: Player.Track, onSignalPath: () -> Unit) {
    val c = LocalPlayerColors.current
    val copy = track.info?.copy
    val src = player.source
    val path = player.path
    val level = path?.level
    val converted = copy?.offline == true && copy.offlineNote.contains(" · ")
    val format = (if (converted) src?.codec?.uppercase(Locale.ROOT) else null) ?: copy?.format ?: src?.codec?.uppercase(Locale.ROOT) ?: ""
    val bits = if (converted) src?.bits ?: 0 else copy?.bitDepth?.takeIf { it > 0 } ?: src?.bits ?: 0
    val rate = if (converted) src?.sampleRate ?: 0 else copy?.sampleRate?.takeIf { it > 0 } ?: src?.sampleRate ?: 0
    val kbps = src?.bitrate?.takeIf { it > 0 }?.let { it / 1000 } ?: copy?.bitrateKbps?.takeIf { it > 0 }
    val detail = listOfNotNull(format.takeIf { it.isNotBlank() },
        if (bits > 0 && rate > 0) "$bits bit / ${kilo(rate)} kHz" else null).joinToString(" · ")
    val shown = path?.let { shownSteps(player, it) }
    val changed = shown.orEmpty().let { steps -> steps.indices.filter { steps[it].changes }.toSet() }
    val pathLabel = stringResource(R.string.signal_path_cd, level?.label ?: stringResource(R.string.no_data))
    QualityStrip(level = level?.label ?: stringResource(R.string.signal_path),
        summary = if (path != null) stripSummary(player, path, shown.orEmpty()) else stringResource(R.string.path_no_engine),
        detail = detail, rate = kbps?.let { "${thousands(it)} kbps" }.orEmpty(), changed = changed,
        color = levelColor(level, path?.stages.orEmpty()) ?: c.ink, dots = shown?.size ?: 6, onClick = onSignalPath,
        ink = c.ink, muted = c.muted, glass = c.glass, glassLine = c.glassLine,
        modifier = Modifier.semantics { contentDescription = pathLabel },
        onClickLabel = stringResource(R.string.open_signal_path))
}

/** 44100 → "44.1", 96000 → "96": para "24/96". */
private fun kilo(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else "%.1f".format(Locale.ROOT, hz / 1000.0)

/**
 * Mientras abre la canción (`.strip` de carga). El prototipo muestra el porcentaje; la app no lo sabe, así que la barra
 * se mueve sin decir cuánto falta.
 */
@Composable
private fun LoadingStrip(track: Player.Track) {
    val c = LocalPlayerColors.current
    val copy = track.info?.copy
    val kind = sourceKindOf(track)
    val from = when {
        kind == SourceKind.LOCAL || copy?.offline == true -> null
        kind == SourceKind.TIDAL -> "Tidal"
        kind == SourceKind.DROPBOX -> "Dropbox"
        else -> copy?.sourceName?.substringBefore(" · ")
    }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.glass).border(1.dp, c.glassLine, shape).padding(horizontal = 13.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(if (from == null) stringResource(R.string.strip_opening) else str(R.string.strip_buffering, from),
            style = NbType.body.copy(fontSize = 12.5.sp), fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val move = rememberInfiniteTransition(label = "loading")
        val at by move.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "loading-at")
        Canvas(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
            drawRect(Color(0x4D7F7F7F))
            // Arranca a la vista (también con las animaciones del sistema apagadas), sale por la derecha y vuelve a entrar.
            val x = ((at + 0.26f) % 1f) * 1.35f - 0.35f
            drawRoundRect(c.ink, Offset(size.width * x, 0f), Size(size.width * 0.35f, size.height), CornerRadius(size.height / 2))
        }
    }
}

/** Letras · Cola · Sonido (`.prow`). Tocar de nuevo el panel activo vuelve a la portada; Sonido abre su hoja (`SH.sound`). */
@Composable
private fun ActionRow(panel: Panel, onSound: () -> Unit, onPanel: (Panel) -> Unit) {
    val c = LocalPlayerColors.current
    PlayerTabs(listOf(stringResource(R.string.panel_lyrics), stringResource(R.string.panel_queue), stringResource(R.string.sound)),
        selected = when (panel) { Panel.LYRICS -> 0; Panel.QUEUE -> 1; else -> null },
        onSelect = { i -> if (i == 2) onSound() else onPanel(if (i == 0) Panel.LYRICS else Panel.QUEUE) },
        icons = mapOf(0 to LineIcons.Lyrics, 1 to LineIcons.Queue, 2 to LineIcons.Eq), equalWidth = true,
        ink = c.ink, onInk = c.base, glass = c.glass, glassLine = c.glassLine)
}

// ---------------------------------------------------------------- nada en cola

/**
 * Cola vacía (`demo:empty`, D-127): «¿Qué escuchamos?» con los arranques rápidos si hay biblioteca, o cómo agregar música
 * si no hay. Al abrir, Nimbeat retoma la última cola en pausa, así que esto se ve poco.
 */
@Composable
private fun NothingPlaying(player: Player, library: Library, actions: SongActions?, onSources: () -> Unit, onClose: (() -> Unit)?) {
    val c = LocalPlayerColors.current
    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val loaded by remember { library.dao.songsIn(0L) }.collectAsState(null)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val recent by remember { library.dao.recentAlbums(1) }.collectAsState(emptyList())
    val liked by remember { library.dao.likedSongs(0L) }.collectAsState(emptyList())
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onClose != null) PlayerButton(LineIcons.Down, stringResource(R.string.close_playing), border = true, onClose)
        // Hasta que la biblioteca responda no se muestran filas con «0 canciones».
        val list = sources ?: return@Column
        val songs = loaded ?: return@Column
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                player.message?.let { PlayerBanner(it) }
                val title = NbType.screenTitle
                if (list.isEmpty() || songs.isEmpty() && list.all { it.files == 0 }) {
                    Text(stringResource(R.string.play_empty_title), style = title, color = c.ink, modifier = Modifier.cssLineBox(title).semantics { heading() })
                    Text(stringResource(R.string.play_empty_body), style = NbType.body, color = c.muted)
                    StartRow(LineIcons.Folder, stringResource(R.string.play_start_folder), stringResource(R.string.play_start_folder_hint), onSources)
                    StartRow(LineIcons.Cloud, stringResource(R.string.play_start_dropbox), stringResource(R.string.play_start_dropbox_hint), onSources)
                } else {
                    Text(stringResource(R.string.play_what_now), style = title, color = c.ink, modifier = Modifier.cssLineBox(title).semantics { heading() })
                    StartRow(LineIcons.Shuffle, stringResource(R.string.play_shuffle_everything), pluralStringResource(R.plurals.songs, songs.size, thousands(songs.size))) {
                        actions?.play?.invoke(songs.map { it.id }, 0, true)
                    }
                    val last = recent.firstOrNull()?.let { r -> albums.firstOrNull { it.id == r.albumId } }
                    if (last != null) StartRow(LineIcons.Clock, stringResource(R.string.play_last_album), last.title) {
                        actions?.playAlbums?.invoke(listOf(last.id), false)
                    }
                    if (albums.isNotEmpty()) StartRow(LineIcons.Library, stringResource(R.string.play_random_album), stringResource(R.string.play_random_hint)) {
                        actions?.playAlbums?.invoke(listOf(albums.random().id), false)
                    }
                    val newest = remember(songs) { songs.sortedByDescending { it.addedAt }.take(50) }
                    val names = newest.distinctBy { it.albumId }.map { it.album }
                    if (names.isNotEmpty()) StartRow(LineIcons.Plus, stringResource(R.string.play_recent),
                        if (names.size == 1) names[0] else str(R.string.play_recent_more, names[0], thousands(names.size - 1))) {
                        actions?.play?.invoke(newest.map { it.id }, 0, false)
                    }
                    if (liked.isNotEmpty()) StartRow(LineIcons.Heart, stringResource(R.string.liked), pluralStringResource(R.plurals.songs, liked.size, thousands(liked.size))) {
                        actions?.play?.invoke(liked.map { it.id }, 0, true)
                    }
                    Text(str(R.string.np_resume_note), style = NbType.body.copy(fontSize = 12.sp), color = c.muted)
                }
            }
        }
    }
}

/** Fila de «¿Qué escuchamos?» (`.li.pg` de radio 18). */
@Composable
private fun StartRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, onClick: () -> Unit) {
    val c = LocalPlayerColors.current
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(c.glass).border(1.dp, c.glassLine, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = c.ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = NbType.body.copy(fontSize = 12.5.sp).tabular(), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** El tipo de fuente de lo que suena: la copia elegida o, para el catálogo de Tidal, el esquema tidal://. */
internal fun sourceKindOf(track: Player.Track): String =
    track.info?.copy?.sourceKind ?: if (track.uri.scheme == "tidal") SourceKind.TIDAL else SourceKind.LOCAL

/** "Dropbox · /Soda Stereo/Canción Animal", "Descargada de Dropbox · …", "Teléfono · Música/…", "Tidal · streaming, sin descarga". */
private fun origin(track: Player.Track): String {
    val c0 = track.info?.copy
    // D-148: la calidad de la descarga, si no es la original ("· Bajo espacio"), en el idioma de la interfaz.
    val note = c0?.offlineNote?.takeIf { c0.offline && it.isNotEmpty() }?.substringBefore(" · ")?.takeIf { it != DownloadQuality.MAX.label }
        ?.let { " · " + offlineNoteLabel(it) }.orEmpty()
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
    val c = LocalPlayerColors.current
    val enabled = !player.busy
    AmbientTransport(playing = player.playing && !player.paused, shuffle = player.shuffle, repeat = player.repeat != Player.Repeat.OFF,
        onShuffle = { player.toggleShuffle() }, onPrevious = { if (enabled) player.previous() },
        onPlayPause = { if (enabled) player.togglePause() }, onNext = { if (enabled && player.hasNext) player.next() },
        onRepeat = { player.cycleRepeat() }, repeatOne = player.repeat == Player.Repeat.ONE, ink = c.ink, onInk = c.base)
}

// ---------------------------------------------------------------- cola (D-121)

/** Lo que se puede hacer con la cola; quitar y vaciar avisan abajo con «Deshacer». */
private class QueueActions(
    private val player: Player, val sheets: Sheets, val pickCopy: (Player.Track) -> Unit, val quality: () -> Unit,
) {
    fun remove(t: Player.Track) = drop(listOf(t), str(R.string.pl_removed_queue)) { player.removeFromQueue(t) }

    /** «Vaciar» de «Agregadas por ti»: solo lo agregado a mano. */
    fun clearAdded(added: List<Player.Track>) = drop(added, str(R.string.pl_queue_cleared)) { player.removeFromQueue(added) }

    /** Todo lo que viene después. */
    fun clearUpcoming() = drop(player.queue.drop(player.firstEditable), str(R.string.pl_queue_cleared)) { player.clearUpcoming() }

    private fun drop(tracks: List<Player.Track>, text: String, edit: () -> Unit) {
        val at = player.queue.indexOfFirst { t -> tracks.any { it.key == t.key } }
        if (at < 0) return
        edit()
        sheets.snack = Snack(text) { player.restoreToQueue(tracks, at) }
    }
}

/** `.qlist`: lo que suena, «Agregadas por ti» y lo que sigue del álbum. */
@Composable
private fun QueuePanel(player: Player, actions: QueueActions) {
    val c = LocalPlayerColors.current
    val queue = player.queue.toList()
    val current = player.index
    val first = player.firstEditable.coerceAtMost(queue.size)
    val entries = queue.mapIndexed { i, t -> i to t }
    val userAdded = entries.drop(first).takeWhile { it.second.addedByUser }
    val rest = entries.drop(first + userAdded.size)
    val locked = entries.subList((current + 1).coerceIn(0, queue.size), first.coerceAtLeast((current + 1).coerceIn(0, queue.size)))
    val restFrom = rest.firstOrNull()?.second?.let { (player.meta[it.uri] ?: it.tags)?.album ?: it.folder }
    val skipped = queue.count { it.blocked }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { QueueHeading(str(R.string.np_playing_now)) }
        entries.getOrNull(current)?.let { (i, t) -> item(key = "now${t.key}") { QueueLine(player, i, t, first, queue.lastIndex, actions) } }
        if (skipped > 0) item {
            Text(pluralStringResource(R.plurals.skipped, skipped, thousands(skipped)), style = NbType.body.copy(fontSize = 11.sp), color = c.muted)
        }
        items(locked, key = { "lock${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, actions) }
        item {
            QueueHeading(str(R.string.queue_added_by_you), actionLabel = str(R.string.queue_clear_short).takeIf { userAdded.isNotEmpty() },
                onAction = { actions.clearAdded(userAdded.map { it.second }) })
        }
        if (userAdded.isEmpty()) item {
            Text(stringResource(R.string.queue_nothing_added), style = NbType.body.copy(fontSize = 13.sp), color = c.muted,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        items(userAdded, key = { "added${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, actions, added = true) }
        if (rest.isNotEmpty()) {
            item { QueueHeading(if (restFrom.isNullOrBlank()) str(R.string.queue_after) else str(R.string.queue_coming_up_from, restFrom), lock = true) }
            items(rest, key = { "rest${it.second.key}" }) { (i, t) -> QueueLine(player, i, t, first, queue.lastIndex, actions) }
        }
    }
}

@Composable
private fun QueueHeading(text: String, lock: Boolean = false, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val c = LocalPlayerColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // Con botón, el título ocupa el resto y lo empuja al borde; sin él, el candado queda pegado al texto.
        Text(text.uppercase(), style = NbType.overline, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = actionLabel != null))
        if (lock) Icon(LineIcons.Lock, null, tint = c.muted, modifier = Modifier.size(14.dp))
        if (actionLabel != null && onAction != null) {
            Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = onAction),
                contentAlignment = Alignment.Center) {
                Text(actionLabel, style = NbType.body.copy(fontSize = 13.5.sp), fontWeight = FontWeight.Bold, color = c.ink)
            }
        }
    }
}

/**
 * Una canción de la cola (`.li` de 40 de portada). Tocarla la reproduce; las agregadas se arrastran y se quitan con ×.
 * Mantener presionada abre lo demás (otra copia, subir, bajar, quitar y la calidad de la cola).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueLine(player: Player, i: Int, t: Player.Track, first: Int, last: Int, actions: QueueActions, added: Boolean = false) {
    val c = LocalPlayerColors.current
    val m = player.meta[t.uri] ?: t.tags
    val now = i == player.index
    val title = m?.title ?: t.name
    val artist = m?.artist ?: t.folder
    val more = str(R.string.more_options_x, title)
    Row(
        Modifier.fillMaxWidth().alpha(if (t.blocked) .45f else 1f).clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClickLabel = stringResource(R.string.play), onLongClickLabel = more,
                onLongClick = { actions.sheets.show { QueueMenu(player, t, title, artist, actions) } },
                onClick = { if (!now) player.queue.indexOfFirst { it.key == t.key }.takeIf { it >= 0 }?.let(player::playIndex) })
            .heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (added) {
            val threshold = with(LocalDensity.current) { 38.dp.toPx() }
            var dragBy by remember(t.key) { mutableStateOf(0f) }
            // El ícono ocupa 18 como en el prototipo, pero se arrastra desde 44.
            Box(Modifier.width(18.dp).height(44.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.requiredSize(44.dp).pointerInput(t.key, i, first, last) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, delta ->
                            change.consume(); dragBy += delta
                            if (dragBy > threshold && i < last) { player.moveInQueue(t, i + 1); dragBy = 0f }
                            else if (dragBy < -threshold && i > first) { player.moveInQueue(t, i - 1); dragBy = 0f }
                        },
                        onDragEnd = { dragBy = 0f }, onDragCancel = { dragBy = 0f },
                    )
                }, contentAlignment = Alignment.Center) {
                    Icon(LineIcons.Handle, stringResource(R.string.queue_drag_x, title), tint = c.ink, modifier = Modifier.size(18.dp))
                }
            }
        }
        ArtImage(t.artPath, Modifier.size(40.dp), corner = 10.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, style = NbType.body.copy(fontSize = 12.5.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (added) {
            val label = stringResource(R.string.queue_remove, title)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { actions.remove(t) }.semantics { contentDescription = label },
                contentAlignment = Alignment.Center) {
                Icon(LineIcons.Close, null, tint = c.ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** La hoja de una canción de la cola (mantener presionada). */
@Composable
private fun QueueMenu(player: Player, t: Player.Track, title: String, artist: String, actions: QueueActions) {
    val i = player.queue.indexOfFirst { it.key == t.key }
    if (i < 0) return
    val first = player.firstEditable
    val close = actions.sheets::close
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(t.artPath, Modifier.size(48.dp), corner = 12.dp, px = 200)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.semantics { heading() })
            if (artist.isNotBlank()) Text(artist, style = NbType.sub)
        }
    }
    if (t.info != null) SheetOption(str(R.string.queue_pick_copy, title), { close(); actions.pickCopy(t) }, LineIcons.Refresh)
    if (i >= first) {
        SheetOption(str(R.string.queue_move_up, title), if (i > first) ({ close(); player.moveInQueue(t, i - 1) }) else null, LineIcons.Up)
        SheetOption(str(R.string.queue_move_down, title), if (i < player.queue.lastIndex) ({ close(); player.moveInQueue(t, i + 1) }) else null, LineIcons.Down)
        SheetOption(str(R.string.queue_remove, title), { close(); actions.remove(t) }, LineIcons.Close)
    }
    SheetOption(str(R.string.cr_queue_quality), { close(); actions.quality() }, LineIcons.Sort)
}

// ---------------------------------------------------------------- ruta de señal (pantalla completa)

/**
 * La ruta de señal (`V.path`): cabecera, aviso del nivel, los pasos reales del archivo a la salida, el botón que
 * corresponde al nivel y qué significan los niveles.
 */
@Composable
fun SignalPathPage(player: Player, onBack: () -> Unit, onSound: () -> Unit) {
    val track = player.current
    val path = player.path
    val sheets = LocalSheets.current
    var meanings by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(extraBottom = 16.dp)) {
        // Sin separación entre la cabecera y el aviso, como en el prototipo.
        item { SubpageHeader(stringResource(R.string.signal_path), onBack, subtitle = stringResource(R.string.signal_path_subtitle)) }
        if (path == null) {
            item { Text(stringResource(R.string.signal_path_empty), style = NbType.sub, modifier = Modifier.padding(top = 14.dp)) }
        } else item {
            val level = path.level
            val tone = level?.let { soundTone(it, path.stages) } ?: SoundTone.WARN
            val steps = shownSteps(player, path, track?.let { origin(it) })
            // Sin pérdida y procesado: el aviso dice qué paso cambia, como el prototipo, y lo que explica el motor
            // (qué hace el procesado, si saturó) pasa al paso del procesamiento.
            val namesSteps = level == Player.Level.PROCESSED && steps.any { it.title == "Motor" && it.changes }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LevelBanner(tone, level?.label ?: stringResource(R.string.path_no_engine), when {
                    namesSteps -> changedStepsText(steps.indices.filter { steps[it].changes }.map { it + 1 }, player.source?.lossless != false)
                    else -> path.note ?: if (level == Player.Level.PATH_BIT_PERFECT) stringResource(R.string.path_banner_good)
                        else soundSummary(player, path)
                })
                Column {
                    steps.forEachIndexed { i, step ->
                        PathStep(player, step, i + 1, stepState(player, path, step), last = i == steps.lastIndex,
                            engineNote = path.note.takeIf { namesSteps })
                    }
                }
                if (level != Player.Level.PATH_BIT_PERFECT) {
                    val changes = bitPerfectChanges(player)
                    if (changes.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PrimaryButton(stringResource(R.string.bp_title), { applyBitPerfect(player, sheets) }, Modifier.fillMaxWidth())
                        // La advertencia del volumen va con el botón, a la vista.
                        Text(bitPerfectText(changes) + " " + stringResource(R.string.bp_volume_note), style = NbType.secondary)
                    } else if (tone != SoundTone.OK) PrimaryButton(stringResource(R.string.sound_choose_output), onSound, Modifier.fillMaxWidth())
                }
                LevelMeanings(meanings) { meanings = !meanings }
            }
        }
    }
}

/** «Lossless, but step 4 changes the sound»; sin «Lossless» si el archivo ya venía con pérdida. */
internal fun changedStepsText(numbers: List<Int>, lossless: Boolean): String =
    if (numbers.size == 1) str(if (lossless) R.string.path_banner_step else R.string.path_banner_step_lossy, numbers.first())
    else str(if (lossless) R.string.path_banner_steps else R.string.path_banner_steps_lossy,
        numbers.dropLast(1).joinToString(", ") + str(R.string.pl_and) + numbers.last())

/**
 * Cómo se marca un paso: verde solo si se sabe que no cambió nada; «!» si cambió; neutro si no se puede saber. En el
 * orden de menor a mayor: en un paso con varias etapas manda la peor.
 */
internal enum class StepState { KEEPS, UNKNOWN, CHANGES, ALTERS }

internal fun stepState(player: Player, path: Player.Path, step: ShownStep): StepState =
    step.parts.maxOf { if (it.unknown) StepState.UNKNOWN else stageState(player, path, it.stage, it.changed) }

private fun stageState(player: Player, path: Player.Path, s: Player.Stage, changed: Boolean): StepState {
    val level = path.level
    // La salida de este teléfono solo está confirmada con el DAC USB directo.
    val outputUnknown = level != null && level !in UNCHANGED_LEVELS && (player.target != null || !player.deviceKey.startsWith("usb:") ||
        level == Player.Level.BIT_PERFECT_REQUESTED || level == Player.Level.NO_RESAMPLING || path.stages.any { it.title == "Android" })
    return when {
        changed -> if (s.title == "Bluetooth" ||
            (s.title == "Salida" || s.title == "Android") && level != null && soundTone(level, path.stages) == SoundTone.BAD) StepState.ALTERS
        else StepState.CHANGES
        level == null || s.title == "Equipo" || s.title == "Entre canciones" -> StepState.UNKNOWN
        player.target != null && s.title == "Volumen" -> StepState.UNKNOWN
        outputUnknown && (s.title == "Salida" || s.title == "Android" || s.title == "Volumen") -> StepState.UNKNOWN
        else -> StepState.KEEPS
    }
}

/** Un paso (`.step`): círculo de 28 con su número, la línea hasta el siguiente y sus textos. */
@Composable
private fun PathStep(player: Player, step: ShownStep, number: Int, state: StepState, last: Boolean, engineNote: String?) {
    val (fg, bg) = when (state) {
        StepState.KEEPS -> Nb.good to Nb.okBg
        StepState.UNKNOWN -> Nb.muted to Nb.line
        StepState.CHANGES -> Nb.warn to Nb.warnBg
        StepState.ALTERS -> Nb.danger to Nb.badBg
    }
    val line = Nb.line
    val changedLabel = stringResource(R.string.path_step_changes)
    Row(Modifier.fillMaxWidth().then(if (last) Modifier else Modifier.drawBehind {
        drawRect(line, Offset(13.dp.toPx(), 26.dp.toPx()), Size(2.dp.toPx(), size.height - 24.dp.toPx()))
    }).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val marked = state == StepState.CHANGES || state == StepState.ALTERS
        Box(Modifier.size(28.dp).clip(CircleShape).background(bg)
            .then(if (marked) Modifier.semantics { contentDescription = changedLabel } else Modifier), contentAlignment = Alignment.Center) {
            Text(if (marked) "!" else "$number", style = NbType.badge.copy(fontSize = 12.5.sp), color = fg,
                modifier = if (marked) Modifier.clearAndSetSemantics { } else Modifier)
        }
        Column(Modifier.weight(1f)) {
            Text(stepName(step.title), style = NbType.optionTitle, color = Nb.ink)
            val processing = step.title == "Motor"
            val engine = step.parts.firstOrNull { it.stage.title == "Motor" }
            // Lo que cambia la señal, una línea por cosa: la conversión del motor (si la hay) y cada procesado.
            val applied = if (!processing) emptyList() else listOfNotNull(engine?.takeIf { it.changed }?.stage?.detail) +
                step.parts.filter { it.stage.title in PROCESSING_STAGES }.map { "${stageTitle(it.stage.title)}: ${it.stage.detail}" }
            val main = when {
                processing -> if (applied.isEmpty()) processingMain(player) else applied.joinToString("\n")
                // La salida por Android y el códec Bluetooth se nombran: comparten el paso con la salida.
                else -> step.parts.joinToString("\n") {
                    if (it.stage.title == "Android" || it.stage.title == "Bluetooth") "${it.stage.title}: ${it.stage.detail}" else it.stage.detail
                }
            }
            val note = when {
                processing -> listOf(processingNote(player, engine?.takeUnless { it.changed }?.stage?.detail), engineNote.orEmpty())
                    .filter { it.isNotBlank() }.joinToString("\n")
                // De un volumen que el motor no describe no se afirma nada.
                step.parts.all { it.unknown } -> ""
                else -> stageExplanation(step.title)?.let { stringResource(it) }.orEmpty()
            }
            val detail = NbType.body.copy(fontSize = 13.5.sp)
            Text(main, style = detail, color = Nb.ink, modifier = Modifier.padding(top = 2.dp))
            if (note.isNotBlank()) Text(note, style = detail, color = Nb.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** «What do the levels mean?» (`details.card`): se abre y se cierra. */
@Composable
private fun LevelMeanings(open: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val ink = Nb.ink
    val title = stringResource(R.string.path_meaning_title)
    Column(Modifier.fillMaxWidth().clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
        .padding(horizontal = 15.dp, vertical = 13.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable(role = Role.Button, onClickLabel = title, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // El triángulo de `summary`: apunta a la derecha cerrado y hacia abajo abierto.
            Canvas(Modifier.size(9.dp)) {
                val w = size.width
                val triangle = androidx.compose.ui.graphics.Path().apply {
                    if (open) { moveTo(0f, w * 0.1f); lineTo(w, w * 0.1f); lineTo(w / 2, w * 0.95f) }
                    else { moveTo(w * 0.1f, 0f); lineTo(w * 0.95f, w / 2); lineTo(w * 0.1f, w) }
                    close()
                }
                drawPath(triangle, ink)
            }
            Text(title, style = NbType.body, fontWeight = FontWeight.Bold, color = ink)
        }
        if (open) Text(stringResource(R.string.path_meaning_body), style = NbType.sub, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * El aviso del nivel (`.banner`): ícono, título y explicación en su color. [end] es «Path ›»; [below], lo que va debajo
 * en el mismo aviso. Con [onClick] se abre la ruta al tocarlo (con [below], al tocar el título).
 */
@Composable
internal fun LevelBanner(
    tone: SoundTone, title: String, text: String, end: String? = null, onClick: (() -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val (fg, bg) = toneColors(tone)
    val open = if (onClick == null) Modifier
        else Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.open_signal_path), onClick = onClick)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).then(if (below == null) open else Modifier)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().then(if (below != null) open else Modifier), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (tone == SoundTone.OK) LineIcons.Check else LineIcons.Info, null, tint = fg, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = NbType.chip, color = fg)
                if (text.isNotBlank()) Text(text, style = NbType.chip.copy(fontWeight = FontWeight.Normal), color = fg)
            }
            if (end != null) Text(end, style = NbType.chip, color = fg)
        }
        below?.invoke(this)
    }
}

/** El color del texto y del fondo de cada tono. */
@Composable
internal fun toneColors(tone: SoundTone): Pair<Color, Color> = when (tone) {
    SoundTone.OK -> Nb.good to Nb.okBg
    SoundTone.WARN -> Nb.warn to Nb.warnBg
    SoundTone.BAD -> Nb.danger to Nb.badBg
}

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
private fun processingNote(player: Player, rate: String?): String {
    val d = player.dsp
    val off = buildList {
        if (!d.eqActive) add(str(R.string.equalizer))
        if (d.crossfeed == 0) add(str(R.string.crossfeed))
        if (player.rgMode == Player.RgMode.OFF) add(str(R.string.replaygain))
    }
    val offText = when (off.size) {
        0 -> null
        1 -> str(R.string.path_off_one, off.first())
        else -> str(R.string.path_off_x, off.joinToString(", "))
    }
    return listOfNotNull(offText, rate).joinToString(" · ")
}

/**
 * «Make it bit-perfect» (D-158): con un DAC USB en uso, apaga lo que cambia la señal (ecualizador, crossfeed, balance,
 * ReplayGain) y pide la salida exclusiva, con Deshacer. El modo de volumen no se toca: pasarlo a "solo el DAC" con un DAC
 * que no acepta volumen por USB dejaría la música al máximo. Devuelve lo que haría ahora (texto de cada cambio); vacío
 * si no hay nada que hacer.
 */
internal fun bitPerfectChanges(player: Player): List<Int> {
    val usb = player.target == null && player.localOutputs.any { it.key == player.deviceKey && it.kind == Player.LocalKind.USB && it.connected }
    if (!usb || player.path?.level == Player.Level.PATH_BIT_PERFECT) return emptyList()
    val d = player.dsp
    return buildList {
        if (d.eqActive) add(R.string.bp_this_eq)
        if (d.crossfeed > 0) add(R.string.bp_this_crossfeed)
        if (d.balance != 0.0) add(R.string.bp_this_balance)
        if (player.rgMode != Player.RgMode.OFF) add(R.string.bp_this_rg)
        if (player.output != Player.Output.EXCLUSIVE) add(R.string.bp_this_exclusive)
    }
}

/** «This turns off the equalizer, turns off crossfeed. You can undo it.» */
internal fun bitPerfectText(changes: List<Int>): String = str(R.string.bp_this, changes.joinToString(", ") { str(it) })

/** Aplica «Make it bit-perfect» y avisa abajo con «Deshacer», que repone lo que había. */
internal fun applyBitPerfect(player: Player, sheets: Sheets) {
    val d = player.dsp
    val before = Triple(d, player.rgMode, player.output)
    val dac = player.deviceKey
    player.updateDsp(d.copy(eqOn = false, crossfeed = 0, balance = 0.0))
    if (player.rgMode != Player.RgMode.OFF) player.changeReplayGain(Player.RgMode.OFF)
    player.selectOutput(Player.Output.EXCLUSIVE)
    // «Bit-perfect» solo si la ruta ya lo asegura.
    val done = if (player.path?.level == Player.Level.PATH_BIT_PERFECT) R.string.sound_bp_now else R.string.sound_changes_applied
    sheets.snack = Snack(str(done)) {
        // Los ajustes son de ese DAC: si ya no está en uso, no se vuelcan en otra salida.
        if (player.target == null && player.deviceKey == dac) {
            player.updateDsp(before.first)
            if (before.second != Player.RgMode.OFF) player.changeReplayGain(before.second)
            player.selectOutput(before.third)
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

/** `.seek`: pista de 6 con pulgar de 14 (se arrastra desde 24 de alto) y los tiempos debajo. */
@Composable
private fun SeekBar(player: Player) {
    val c = LocalPlayerColors.current
    val live = player.live
    val duration = (live?.duration?.takeIf { it > 0 } ?: player.source?.seconds
        ?: player.current?.info?.durationMs?.takeIf { it > 0 }?.let { it / 1000.0 } ?: 0.0).coerceAtLeast(0.001)
    val position = player.positionSeconds()
    var dragging by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableStateOf(0) }
    val enabled = player.source != null && !player.busy
    val shown = dragging ?: (position / duration).toFloat().coerceIn(0f, 1f)
    val seekDescription = stringResource(R.string.seek_description, Player.time(shown * duration), Player.time(duration))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().requiredHeight(24.dp).onSizeChanged { width = it.width }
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
                drawRoundRect(color = Color(0x4D7F7F7F), topLeft = Offset(0f, cy - r), size = Size(size.width, r * 2), cornerRadius = CornerRadius(r))
                drawRoundRect(color = c.ink, topLeft = Offset(0f, cy - r), size = Size(size.width * shown, r * 2), cornerRadius = CornerRadius(r))
                drawCircle(color = c.ink, radius = 7.dp.toPx(), center = Offset(size.width * shown, cy))
            }
        }
        val times = NbType.body.copy(fontSize = 12.sp).tabular()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Player.time(shown * duration), style = times, color = c.muted)
            Text("\u2212" + Player.time((duration - shown * duration).coerceAtLeast(0.0)), style = times, color = c.muted)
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
