package app.nimbeat.ui

import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.R
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import app.nimbeat.library.db.LyricsSource

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.lyrics.Lrc
import app.nimbeat.library.lyrics.LyricLine
import app.nimbeat.library.lyrics.Lyrics
import app.nimbeat.library.lyrics.LyricsCandidate
import app.nimbeat.library.lyrics.LyricsRequest
import app.nimbeat.library.lyrics.LyricsState
import app.nimbeat.player.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.Pill
import app.nimbeat.ui.components.SearchField
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone
import app.nimbeat.ui.components.TextLink

/** Las páginas de letras a pantalla completa (D-133), sobre Reproduciendo. Llevan la canción con la que se abrieron. */
sealed interface LyricsPage {
    val request: LyricsRequest
    data class Search(override val request: LyricsRequest) : LyricsPage
    data class Edit(override val request: LyricsRequest, val initial: String) : LyricsPage
    data class Sync(override val request: LyricsRequest, val text: String) : LyricsPage
}

/** La canción que suena, para pedir su letra: los datos de la biblioteca o, si no, sus etiquetas. */
internal fun lyricsRequestOf(player: Player, track: Player.Track): LyricsRequest {
    val m = player.meta[track.uri] ?: track.tags
    val info = track.info
    return LyricsRequest(
        trackId = info?.trackId, uri = track.uri.toString(),
        title = info?.title?.takeIf { it.isNotBlank() } ?: m?.title ?: track.name.substringBeforeLast('.'),
        artist = info?.artist?.takeIf { it.isNotBlank() } ?: m?.artist.orEmpty(),
        album = info?.album?.takeIf { it.isNotBlank() } ?: m?.album.orEmpty(),
        durationMs = info?.durationMs?.takeIf { it > 0 } ?: ((player.live?.duration ?: 0.0) * 1000).toLong(),
        sourceId = info?.copy?.sourceId, location = info?.copy?.location,
    )
}

/** La posición de lo que suena en ms, suavizada entre los avisos del motor para que la línea cambie a tiempo. */
@Composable
private fun rememberPositionMs(player: Player): State<Long> = produceState(0L, player) {
    // Solo se interpola mientras suena: en pausa no queda un bucle vivo.
    snapshotFlow { player.positionSeconds() to (player.playing && !player.paused) }.collectLatest { (raw, running) ->
        val base = (raw * 1000).toLong()
        val at = System.nanoTime() / 1_000_000
        value = base
        while (running) {
            delay(50)
            value = base + (System.nanoTime() / 1_000_000 - at).coerceAtMost(1_500)
        }
    }
}

private fun seconds(ms: Long) = String.format(app.nimbeat.ui.UiText.locale, "%+.2f s", ms / 1000.0)

// ---------------------------------------------------------------- panel del reproductor

/**
 * Reproduciendo › Letras (D-133, `.lyr`): cada línea con su hora; la que suena se resalta y queda al centro; tocar una
 * línea salta a ese punto. Al final, de dónde salió y «Opciones de la letra» (también en el ⋮ de arriba, por
 * [options]). Nunca queda vacío: mientras busca, sin letra, quitada o instrumental, siempre ofrece qué hacer.
 */
@Composable
internal fun LyricsPanel(
    player: Player, library: Library, track: Player.Track, open: (LyricsPage) -> Unit, options: MutableState<(() -> Unit)?>,
) {
    val c = LocalPlayerColors.current
    val lyrics = library.lyrics
    val request = remember(track.key, track.uri) { lyricsRequestOf(player, track) }
    val version by lyrics.version.collectAsState()
    var force by remember(request) { mutableIntStateOf(0) }
    var state by remember(request) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    LaunchedEffect(request, version, force) {
        if (force > 0) state = LyricsState.Loading
        state = runCatching { lyrics.load(request, force = force > 0) }.getOrElse { LyricsState.Missing(lyrics.online, offline = true) }
    }
    val scope = rememberCoroutineScope()
    val sheets = LocalSheets.current
    var offsetOpen by remember(request) { mutableStateOf(false) }
    val shown = state as? LyricsState.Shown
    val openOptions: (() -> Unit)? = shown?.let { s ->
        {
            sheets.show {
                LyricsOptionsSheet(s.text.synced, close = sheets::close,
                    search = { open(LyricsPage.Search(request)) }, edit = { open(LyricsPage.Edit(request, s.raw)) },
                    sync = { open(LyricsPage.Sync(request, s.raw)) }, offset = { offsetOpen = true },
                    remove = { scope.launch { lyrics.remove(request) } })
            }
        }
    }
    DisposableEffect(request, shown) {
        options.value = openOptions
        onDispose { options.value = null }
    }
    Column(Modifier.fillMaxSize()) {
        when (val s = state) {
            LyricsState.Loading -> LyricsLoading()
            is LyricsState.Shown -> {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (s.text.synced) SyncedLyrics(player, s, lyrics.large) { LyricsFooter(s, openOptions) }
                    else PlainLyrics(s, lyrics.large, { open(LyricsPage.Sync(request, s.raw)) }) { LyricsFooter(s, openOptions) }
                }
                if (offsetOpen && s.text.synced) OffsetCard(s.offsetMs, onChange = { scope.launch { lyrics.setOffset(request, it) } }, onClose = { offsetOpen = false })
            }
            LyricsState.Instrumental -> LyricsMessage(
                "♪", str(R.string.ly_instrumental), str(R.string.ly_instrumental_body),
            ) {
                PlayerPill(str(R.string.ly_add), LineIcons.Edit, filled = false) { open(LyricsPage.Edit(request, "")) }
                PlayerPill(str(R.string.tab_search), LineIcons.Search, filled = false) { open(LyricsPage.Search(request)) }
            }
            LyricsState.Removed -> LyricsMessage(
                "—", str(R.string.ly_removed_title), str(R.string.ly_removed_body),
            ) {
                PlayerPill(str(R.string.ly_search_again), LineIcons.Refresh) { scope.launch { state = LyricsState.Loading; state = lyrics.reset(request) } }
                PlayerPill(str(R.string.ly_write), LineIcons.Edit, filled = false) { open(LyricsPage.Edit(request, "")) }
            }
            is LyricsState.Missing -> LyricsMessage(
                "♪", str(R.string.ly_none),
                when {
                    s.offline -> str(R.string.ly_none_offline)
                    !s.searchedOnline -> str(R.string.ly_none_file)
                    else -> str(R.string.ly_none_anywhere)
                },
            ) {
                PlayerPill(str(R.string.tab_search), LineIcons.Search) { open(LyricsPage.Search(request)) }
                PlayerPill(str(R.string.ly_write_or_paste), LineIcons.Edit, filled = false) { open(LyricsPage.Edit(request, "")) }
                if (s.offline) TextLink(str(R.string.retry), { force++ }, color = c.ink, inset = 8.dp)
            }
        }
    }
}

/** `SH.lmenu`: lo que se puede hacer con la letra que se ve. */
@Composable
private fun LyricsOptionsSheet(
    synced: Boolean, close: () -> Unit, search: () -> Unit, edit: () -> Unit, sync: () -> Unit, offset: () -> Unit, remove: () -> Unit,
) {
    fun run(action: () -> Unit): () -> Unit = { close(); action() }
    SheetTitle(str(R.string.panel_lyrics))
    SheetOption(str(R.string.ly_menu_search), run(search))
    SheetOption(str(R.string.ly_menu_edit), run(edit))
    SheetOption(str(R.string.ly_menu_import), run(edit))
    SheetOption(str(R.string.ly_sync_by_hand), run(sync))
    if (synced) SheetOption(str(R.string.ly_menu_shift), run(offset))
    SheetOption(str(R.string.ly_remove), run(remove), danger = true)
}

/** Al final de la letra: de dónde salió (y el desfase, si hay) y «Opciones de la letra». */
@Composable
private fun LyricsFooter(s: LyricsState.Shown, options: (() -> Unit)?) {
    val c = LocalPlayerColors.current
    val source = when (s.source) {
        LyricsSource.EMBEDDED -> str(R.string.ly_from_embedded)
        LyricsSource.FILE -> str(R.string.ly_from_lrc)
        LyricsSource.USER -> str(R.string.ly_from_you)
        else -> Lyrics.sourceName(s.source)
    }
    val text = str(if (s.text.synced) R.string.ly_footer_synced else R.string.ly_footer_unsynced, source) +
        (s.offsetMs.takeIf { it != 0L }?.let { " " + str(R.string.ly_offset_x, seconds(it)) + "." } ?: "")
    Column(Modifier.padding(top = 6.dp)) {
        Text(text, style = NbType.body.copy(fontSize = 12.5.sp), color = c.muted)
        if (options != null) Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = options),
            contentAlignment = Alignment.CenterStart) {
            Text(str(R.string.ly_options), style = NbType.body.copy(fontSize = 13.5.sp), fontWeight = FontWeight.Bold, color = c.ink)
        }
    }
}

@Composable
private fun SyncedLyrics(player: Player, s: LyricsState.Shown, large: Boolean, footer: @Composable () -> Unit) {
    val c = LocalPlayerColors.current
    val position by rememberPositionMs(player)
    val lines = s.text.lines
    val current = s.text.lineAt(position + s.offsetMs)
    val list = rememberLazyListState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    val follow = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) touchedAt = System.currentTimeMillis()
                return Offset.Zero
            }
        }
    }
    val following = System.currentTimeMillis() - touchedAt > 4_000 || touchedAt == 0L
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Media pantalla de margen arriba y abajo: así hasta la primera y la última línea pueden quedar al centro.
        val pad = maxHeight * 0.5f
        // La línea que suena va al centro: arriba las que pasaron, abajo las que vienen (para prepararse).
        LaunchedEffect(current, following) {
            if (following && current >= 0) list.centerOn(current)
            else if (following && current < 0) list.animateScrollToItem(0)
        }
        LazyColumn(Modifier.fillMaxSize().fadeEdges().nestedScroll(follow), state = list,
            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = pad, bottom = pad), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(lines) { i, line -> LyricRow(line, i == current, s.offsetMs, large, player) }
            item { footer() }
        }
        if (!following && current >= 0) Text(
            str(R.string.ly_back_to_line), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.base,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).clip(RoundedCornerShape(50)).background(c.ink)
                .clickable { touchedAt = 0L }.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Desplaza la lista para que la fila [index] quede con su centro en el centro de la lista. */
internal suspend fun LazyListState.centerOn(index: Int) {
    fun find() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (find() == null) animateScrollToItem(index)
    val item = find() ?: return
    val mid = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            animateScrollBy((item.offset + item.size / 2 - mid).toFloat(), tween(300))
}

/** Las líneas se desvanecen arriba y abajo en vez de cortarse en seco (`mask-image` 12 % / 88 %). */
private fun Modifier.fadeEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

@Composable
private fun LyricRow(line: LyricLine, now: Boolean, offset: Long, large: Boolean, player: Player) {
    val c = LocalPlayerColors.current
    val color by animateColorAsState(if (now) c.ink else c.muted, label = "lyric")
    val size = if (large) (if (now) 22.sp else 19.sp) else (if (now) 18.sp else 15.sp)
    val at = (line.timeMs - offset).coerceAtLeast(0) / 1000.0
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = str(R.string.ly_go_to_line)) { player.seek(at) }
            .heightIn(min = 30.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(Player.time(at), style = NbType.body.copy(fontSize = 11.sp).tabular(), color = c.muted, maxLines = 1,
            modifier = Modifier.widthIn(min = 32.dp))
        Text(line.text.ifBlank { "♪" }, style = NbType.body.copy(fontSize = size, lineHeight = size * 1.25f),
            fontWeight = if (now) FontWeight.ExtraBold else FontWeight.SemiBold, color = color, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PlainLyrics(s: LyricsState.Shown, large: Boolean, onSync: () -> Unit, footer: @Composable () -> Unit) {
    val c = LocalPlayerColors.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 2.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PlayerCard {
            Text(str(R.string.ly_unsynced_title), style = NbType.rowTitle, color = c.ink)
            Text(str(R.string.ly_unsynced_body), style = NbType.body.copy(fontSize = 12.5.sp), color = c.muted)
            TextLink(str(R.string.ly_sync_by_hand), onSync, color = c.ink)
        }
        val size = if (large) 19.sp else 15.sp
        s.text.lines.forEach { l ->
            Text(l.text.ifBlank { " " }, style = NbType.body.copy(fontSize = size, lineHeight = size * 1.35f), fontWeight = FontWeight.SemiBold, color = c.ink)
        }
        footer()
    }
}

@Composable
private fun OffsetCard(offset: Long, onChange: (Long) -> Unit, onClose: () -> Unit) {
    val c = LocalPlayerColors.current
    PlayerCard(Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str(R.string.ly_offset_x, seconds(offset)), style = NbType.rowTitle, color = c.ink)
                Text(str(R.string.ly_offset_hint), style = NbType.body.copy(fontSize = 12.sp), color = c.muted)
            }
            IconTap(LineIcons.Close, str(R.string.ly_close_offset), onClose, tint = c.ink)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerPill(str(R.string.ly_later), null, filled = false, modifier = Modifier.weight(1f)) { onChange(offset - 250) }
            PlayerPill(str(R.string.ly_earlier), null, filled = false, modifier = Modifier.weight(1f)) { onChange(offset + 250) }
        }
        if (offset != 0L) TextLink(str(R.string.ly_no_offset), { onChange(0) }, color = c.muted)
    }
}

/** Una tarjeta de vidrio sobre el fondo de Reproduciendo. */
@Composable
private fun PlayerCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalPlayerColors.current
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(c.glass).border(1.dp, c.glassLine, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** Botón de píldora de 44: lleno (tinta) o de vidrio. */
@Composable
internal fun PlayerPill(text: String, icon: ImageVector?, modifier: Modifier = Modifier, filled: Boolean = true, onClick: () -> Unit) {
    val c = LocalPlayerColors.current
    val shape = RoundedCornerShape(22.dp)
    val ink = if (filled) c.base else c.ink
    Row(modifier.heightIn(min = 44.dp).clip(shape).background(if (filled) c.ink else c.glass).border(1.dp, if (filled) c.ink else c.glassLine, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(text, style = NbType.chip.copy(fontWeight = FontWeight.ExtraBold), color = ink, maxLines = 1)
    }
}

@Composable
private fun LyricsLoading() {
    val c = LocalPlayerColors.current
    Column(Modifier.fillMaxSize().padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        listOf(0.55f, 0.8f, 0.68f, 0.74f, 0.5f).forEachIndexed { i, w ->
            Box(Modifier.fillMaxWidth(w).height(if (i == 2) 18.dp else 14.dp).background(c.ink.copy(alpha = if (i == 2) .45f else .28f), RoundedCornerShape(7.dp)))
        }
        Text(str(R.string.ly_searching_lyrics), style = NbType.body.copy(fontSize = 13.sp), color = c.muted)
    }
}

@Composable
private fun LyricsMessage(mark: String, title: String, text: String, actions: @Composable () -> Unit) {
    val c = LocalPlayerColors.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(c.glass).border(1.dp, c.glassLine, CircleShape), contentAlignment = Alignment.Center) {
            Text(mark, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
        }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, textAlign = TextAlign.Center)
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = c.muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

// ---------------------------------------------------------------- buscar otra letra

/** Lo encontrado y a qué responde: hasta que llega lo de ahora, no se puede decir que no hay nada. */
private class LyricsFound(val query: String, val result: Result<List<LyricsCandidate>>)

private fun songOf(r: LyricsRequest) = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
internal fun LyricsSearchPage(library: Library, page: LyricsPage.Search, onBack: () -> Unit) {
    val r = page.request
    var query by remember { mutableStateOf(listOf(r.artist, r.title).filter { it.isNotBlank() }.joinToString(" ")) }
    var found by remember { mutableStateOf<LyricsFound?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        if (query.isBlank()) { found = null; return@LaunchedEffect }
        delay(450)
        found = LyricsFound(query, attempt { library.lyrics.search(query) })
    }
    // Lo anterior sigue a la vista mientras se busca con lo que se acaba de escribir, si había algo.
    val shown = found?.takeIf { it.query == query || !it.result.getOrNull().isNullOrEmpty() }?.result
    val list = shown?.getOrNull()
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = screenPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // La cabecera ya trae su separación de abajo: con el campo van juntos.
        item {
            SubpageHeader(str(R.string.ly_search_title), onBack, subtitle = songOf(r))
            SearchField(query, { query = it }, placeholder = str(R.string.ly_artist_title), clearLabel = str(R.string.delete), iconSize = 18.dp, endPadding = 7.dp, form = true)
        }
        item { Text(str(R.string.ly_results_note), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
        when {
            query.isBlank() -> { }
            shown == null -> item {
                val label = str(R.string.searching)
                Column(Modifier.semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { Skeleton(Modifier.fillMaxWidth().height(104.dp), RoundedCornerShape(22.dp)) }
                }
            }
            list == null -> item { Banner(str(R.string.ly_check_connection), title = str(R.string.ly_search_failed_title), tone = BannerTone.Bad, icon = LineIcons.Info) }
            list.isEmpty() -> item { EmptyState(str(R.string.ly_no_results), body = str(R.string.ly_no_results_body)) }
            else -> list.forEach { c ->
                item(key = c.id) {
                    CandidateCard(c, r.durationMs) {
                        scope.launch { library.lyrics.choose(r, c); onBack() }
                    }
                }
            }
        }
    }
}

/** Una letra encontrada: título, si trae tiempos, de qué versión es y sus dos primeras líneas. */
@Composable
private fun CandidateCard(c: LyricsCandidate, durationMs: Long, onPick: () -> Unit) {
    val diff = if (durationMs > 0) abs(c.durationSec - durationMs / 1000.0) else -1.0
    val shape = RoundedCornerShape(22.dp)
    GlassCard(Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onPick), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(c.title, style = NbType.optionTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (c.hasSync) Pill(str(R.string.ly_synced)) else Text(str(R.string.ly_no_timing), style = NbType.sub)
        }
        // Si no cabe se corta el álbum, nunca la duración.
        val version = listOf(c.artist, c.album).filter { it.isNotBlank() }.joinToString(" · ")
        Row {
            if (version.isNotEmpty()) Text(version, style = NbType.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text((if (version.isEmpty()) "" else " · ") + Player.time(c.durationSec) + if (diff in 0.0..2.0) " · " else "", style = NbType.sub.tabular(), maxLines = 1)
            if (diff in 0.0..2.0) Text(str(R.string.ly_same_duration), style = NbType.sub.copy(fontWeight = FontWeight.Bold), color = Nb.good, maxLines = 1)
        }
        val first = Lrc.parse(c.best.orEmpty()).lines.filter { it.text.isNotBlank() }.take(2)
        if (first.isNotEmpty()) Column(Modifier.padding(top = 4.dp)) {
            first.forEach { Text(it.text, style = NbType.body.copy(fontSize = 13.5.sp), color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

// ---------------------------------------------------------------- editar

/** Escribir, pegar o importar una letra (texto o LRC) para la canción. Lo guardado es tuyo: nunca se pisa solo. */
@Composable
internal fun LyricsEditPage(library: Library, page: LyricsPage.Edit, onBack: () -> Unit, onSync: (LyricsPage.Sync) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(page.initial) }
    val parsed = remember(text) { Lrc.parse(text) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readBytes().take(512 * 1024).toByteArray(), Charsets.UTF_8) } }.getOrNull()
            }
            if (read.isNullOrBlank()) Toast.makeText(context, str(R.string.ly_cant_read_file), Toast.LENGTH_SHORT).show()
            else text = read.trimStart('\uFEFF')
        }
    }
    val r = page.request
    val count = parsed.lines.count { it.text.isNotBlank() }
    val actions: @Composable () -> Unit = {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (count == 0) Text(str(R.string.ly_empty), style = NbType.sub, modifier = Modifier.weight(1f))
            else StatusLine(qty(R.plurals.lines, count, thousands(count)) + str(if (parsed.synced) R.string.ly_dot_synced else R.string.ly_dot_unsynced),
                Modifier.weight(1f), if (parsed.synced) StatusTone.Ok else StatusTone.Warn)
            if (text.isNotEmpty()) TextLink(str(R.string.ly_clear_all), { text = "" })
        }
        ButtonPair {
            SheetButton(str(R.string.ly_sync), { onSync(LyricsPage.Sync(r, text)) }, Modifier.weight(1f), enabled = count > 0, secondary = true)
            SheetButton(str(R.string.save), { scope.launch { library.lyrics.saveOwn(r, text); onBack() } }, Modifier.weight(1f), enabled = count > 0, icon = LineIcons.Check)
        }
    }
    // Con el teclado abierto termina encima de él: la cuenta, Sincronizar y Guardar quedan siempre a la vista. En un teléfono en
    // horizontal con teclado no queda lugar para el campo y para ellos: ahí van debajo del campo y se desplaza todo junto.
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val tight = maxHeight < 260.dp
        Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = if (tight) 0.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val room = maxHeight
                FillWithLast(Modifier.verticalScroll(rememberScrollState()).heightIn(min = if (tight) 0.dp else room), min = 112.dp, top = {
                    Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        SubpageHeader(str(R.string.ly_edit), onBack, subtitle = songOf(r))
                        ButtonPair {
                            SecondaryButton(str(R.string.paste), { clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { text = it } }, Modifier.weight(1f))
                            SecondaryButton(str(R.string.ly_import_lrc), { importer.launch(arrayOf("*/*")) }, Modifier.weight(1f))
                        }
                    }
                }, under = {
                    if (tight) Column(Modifier.padding(top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { actions() }
                }) { LyricsArea(text) { text = it } }
            }
            if (!tight) actions()
        }
    }
}

/**
 * [top], debajo [last] con todo el alto que queda (el mínimo que recibe) y [under] al final. [last] nunca mide menos de [min]:
 * entonces crece y se desplaza.
 */
@Composable
private fun FillWithLast(modifier: Modifier, min: Dp, top: @Composable () -> Unit, under: @Composable () -> Unit = {}, last: @Composable () -> Unit) =
    Layout(listOf(top, last, under), modifier) { (above, middle, below), limits ->
        val wide = limits.copy(minHeight = 0)
        val head = above.map { it.measure(wide) }
        val foot = below.map { it.measure(wide) }
        val used = head.sumOf { it.height } + foot.sumOf { it.height }
        val rest = maxOf(min.roundToPx(), limits.minHeight - used)
        val body = middle.map { it.measure(wide.copy(minHeight = rest, maxHeight = rest)) }
        layout(limits.maxWidth, used + rest) {
            var y = 0
            head.forEach { it.place(0, y); y += it.height }
            body.forEach { it.place(0, y) }
            y += rest
            foot.forEach { it.place(0, y); y += it.height }
        }
    }

/** El campo de la letra (`.area`), que se desplaza por dentro; los tiempos `[mm:ss.xx]` van en gris. */
@Composable
private fun LyricsArea(text: String, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    var focused by remember { mutableStateOf(false) }
    val style = NbType.body.copy(lineHeight = 22.5.sp, color = Nb.ink)
    val muted = Nb.muted
    val stamps = remember(muted) {
        VisualTransformation { t ->
            TransformedText(AnnotatedString(t.text, STAMP.findAll(t.text).map { AnnotatedString.Range(SpanStyle(color = muted), it.range.first, it.range.last + 1) }.toList()), OffsetMapping.Identity)
        }
    }
    Box(Modifier.fillMaxSize().clip(shape).background(Nb.glass, shape).border(1.dp, if (focused) Nb.ink else Nb.glassLine, shape).padding(horizontal = 17.dp)) {
        BasicTextField(text, onChange, textStyle = style.tabular(), cursorBrush = SolidColor(Nb.accent), visualTransformation = stamps,
            modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.verticalScroll(rememberScrollState()).padding(vertical = 13.dp)
                .semantics { contentDescription = str(R.string.ly_text) },
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text(str(R.string.ly_editor_hint), style = style, color = muted)
                    field()
                }
            })
    }
}

private val STAMP = Regex("""\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]""")

// ---------------------------------------------------------------- sincronizar a mano

/**
 * Sincronizar tocando (D-133): la canción suena desde el principio y se toca "Marcar" al empezar cada línea.
 * Sin IA ni servicios: el tiempo de cada línea es el momento exacto en que se tocó.
 */
@Composable
internal fun LyricsSyncPage(player: Player, library: Library, page: LyricsPage.Sync, onDone: () -> Unit, onBack: () -> Unit) {
    val r = page.request
    val lines = remember(page.text) { Lrc.parse(page.text).lines.map { it.text }.filter { it.isNotBlank() } }
    val marks = remember(page.text) { mutableStateListOf<Long>() }
    val position by rememberPositionMs(player)
    val scope = rememberCoroutineScope()
    val sameSong = player.current?.let { lyricsRequestOf(player, it).uri } == r.uri
    val list = rememberLazyListState()
    val next = marks.size
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // En una pantalla baja, la explicación se desplaza con las líneas para no dejarlas sin lugar.
        val low = maxHeight < 600.dp
        LaunchedEffect(next) { if (lines.isNotEmpty()) list.centerOn((if (low) 1 else 0) + next.coerceAtMost(lines.lastIndex)) }
        Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 20.dp)) {
            SubpageHeader(str(R.string.ly_sync_by_hand), onBack, subtitle = songOf(r))
            Column(Modifier.weight(1f).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!sameSong) Banner(str(R.string.ly_other_song_body, r.title), title = str(R.string.ly_other_song_title), icon = LineIcons.Info)
                if (!low) SyncHint()
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (low) item { Box(Modifier.padding(bottom = 10.dp)) { SyncHint() } }
                    itemsIndexed(lines) { i, l -> SyncRow(l, marks.getOrNull(i), now = i == marks.size) }
                }
                Text(str(R.string.ly_progress, marks.size, lines.size) + " · ${Lrc.stamp(position.coerceAtLeast(0))}", style = NbType.sub.tabular(),
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                ButtonPair {
                    SheetButton(str(R.string.ly_to_start), {
                        marks.clear()
                        if (sameSong) { player.seek(0.0); if (player.paused) player.togglePause() }
                    }, Modifier.weight(1f), enabled = sameSong, icon = LineIcons.Refresh, secondary = true)
                    SheetButton(str(R.string.undo), {
                        if (marks.isNotEmpty()) {
                            marks.removeAt(marks.lastIndex)
                            if (sameSong) player.seek(((marks.lastOrNull() ?: 0L) - 1_000).coerceAtLeast(0) / 1000.0)
                        }
                    }, Modifier.weight(1f), enabled = marks.isNotEmpty(), secondary = true)
                }
                if (marks.size < lines.size) BigButton(str(R.string.ly_mark_line_n, marks.size + 1), enabled = sameSong, clickLabel = str(R.string.ly_mark_line)) {
                    marks += position.coerceAtLeast((marks.lastOrNull() ?: -1L) + 1)
                } else BigButton(str(R.string.ly_save_synced), size = 17.sp, icon = LineIcons.Check) {
                    scope.launch {
                        library.lyrics.saveOwn(r, Lrc.format(lines.mapIndexed { i, l -> LyricLine(marks[i], l) }))
                        onDone()
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncHint() = GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(str(R.string.ly_sync_hint), style = NbType.optionTitle, color = Nb.ink)
    Text(str(R.string.ly_sync_body), style = NbType.sub)
}

/** Una línea por sincronizar (`.lrow`): su tiempo, en verde si ya se marcó, y el texto; la que sigue va destacada. */
@Composable
private fun SyncRow(text: String, mark: Long?, now: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().then(if (now) Modifier.background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(1.dp) else Modifier)
            .heightIn(min = if (now) 38.dp else 40.dp).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (mark != null) Lrc.stamp(mark) else "--:--.--", fontSize = 12.sp, fontFamily = Mono, color = if (mark != null) Nb.good else Nb.muted, maxLines = 1,
            modifier = Modifier.widthIn(min = 74.dp))
        Text(text, style = NbType.body.copy(fontSize = if (now) 18.sp else 15.sp, fontWeight = if (now) FontWeight.ExtraBold else FontWeight.SemiBold),
            color = if (now) Nb.ink else Nb.muted, modifier = Modifier.weight(1f))
    }
}

/** El botón que se toca sin mirar: 64 de alto, radio 32. */
@Composable
private fun BigButton(text: String, enabled: Boolean = true, size: TextUnit = 18.sp, icon: ImageVector? = null, clickLabel: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    Row(Modifier.fillMaxWidth().dimmed(!enabled).heightIn(min = 64.dp).clip(shape).background(Nb.primary, shape)
        .clickable(enabled = enabled, onClickLabel = clickLabel, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, tint = Nb.onPrimary, modifier = Modifier.size(20.dp))
        Text(text, style = NbType.button.copy(fontSize = size), color = Nb.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Ajustes › Letras

@Composable
internal fun LyricsSettingsPage(library: Library, onBack: () -> Unit) {
    val lyrics = library.lyrics
    val sheets = LocalSheets.current
    var online by remember { mutableStateOf(lyrics.online) }
    var tidal by remember { mutableStateOf(lyrics.useTidal) }
    var large by remember { mutableStateOf(lyrics.large) }
    val found by lyrics.foundCount.collectAsState(null)
    val own by lyrics.ownCount.collectAsState(null)
    val removed by lyrics.removedCount.collectAsState(0)
    val tidalOn = library.tidal.state.collectAsState().value.connected
    val scope = rememberCoroutineScope()
    SubPage(str(R.string.panel_lyrics), onBack) {
        item {
            GlassGroup {
                SettingSwitch(str(R.string.ly_search_lrclib), online, { online = it; lyrics.online = it }, note = str(R.string.ly_search_note), first = true,
                    info = str(R.string.ly_search_online_body))
                SettingSwitch(str(R.string.ly_use_tidal), tidal && tidalOn, { tidal = it; lyrics.useTidal = it },
                    note = if (tidalOn) null else str(R.string.ly_tidal_off), enabled = tidalOn, info = str(R.string.ly_tidal_on))
                SettingRow(str(R.string.ly_text_size), value = str(if (large) R.string.size_large else R.string.size_normal)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.ly_text_size), listOf(Choice(str(R.string.size_normal)), Choice(str(R.string.size_large))),
                            if (large) 1 else 0) { large = it == 1; lyrics.large = large }
                    }
                }
                SettingRow(str(R.string.ly_saved), found?.let { f -> own?.let { o ->
                    if (f + o == 0) str(R.string.ly_saved_none) else str(R.string.ly_saved_counts, thousands(f), thousands(o))
                } }) {
                    sheets.show {
                        val automatic = found ?: 0
                        SheetTitle(str(R.string.ly_saved))
                        SheetText(str(R.string.ly_saved_body))
                        SheetFact(str(R.string.ly_found), thousands(automatic))
                        SheetFact(str(R.string.ly_yours), thousands(own ?: 0))
                        SheetFact(str(R.string.ly_removed), thousands(removed))
                        SheetOption(str(R.string.ly_research_found), if (automatic == 0) null else ({
                            sheets.show {
                                ConfirmSheet(str(R.string.ly_again_ask), str(R.string.ly_again_body, thousands(automatic)), str(R.string.ly_research_found)) {
                                    scope.launch { lyrics.clearFound() }
                                    sheets.snack = Snack(str(R.string.ly_again_done))
                                }
                            }
                        }), LineIcons.Refresh)
                        SheetText(str(R.string.ly_kept))
                    }
                }
                val sync = str(R.string.ly_how_sync)
                SettingRow(sync, str(R.string.ly_how_sync_note), end = LineIcons.Info) { sheets.show { InfoSheet(sync, str(R.string.ly_how_sync_body)) } }
            }
        }
        item { Text(str(R.string.ly_order_foot), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
    }
}
