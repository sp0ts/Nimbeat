package app.nimbeat.ui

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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.TextStyle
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
import java.util.Locale
import kotlin.math.abs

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
                if (s.offline) TextAction(str(R.string.retry), { force++ }, color = c.ink)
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
    SheetOption(str(if (synced) R.string.ly_resync_by_hand else R.string.ly_sync_by_hand), run(sync))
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
            TextAction(str(R.string.ly_sync_by_hand), onSync, color = c.ink)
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
        if (offset != 0L) TextAction(str(R.string.ly_no_offset), { onChange(0) }, color = c.muted)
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
private fun PlayerPill(text: String, icon: ImageVector?, modifier: Modifier = Modifier, filled: Boolean = true, onClick: () -> Unit) {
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

@Composable
internal fun LyricsSearchPage(library: Library, page: LyricsPage.Search, onBack: () -> Unit) {
    val r = page.request
    var query by remember { mutableStateOf(listOf(r.artist, r.title).filter { it.isNotBlank() }.joinToString(" ")) }
    var results by remember { mutableStateOf<List<LyricsCandidate>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(450)
        results = null
        error = null
        results = runCatching { library.lyrics.search(query) }.getOrElse { error = str(R.string.ly_search_failed); emptyList() }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SubpageHeader(str(R.string.ly_search_title), onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · ")) }
        item { SearchField(query, { query = it }, str(R.string.ly_artist_title)) }
        item { Text(str(R.string.ly_results_note),
            fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft) }
        val list = results
        when {
            list == null -> item { LyricsLoadingRow() }
            error != null -> item { Banner(error!!) }
            list.isEmpty() -> item {
                NbCard(spacing = 6.dp) {
                    Text(str(R.string.ly_no_results), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text(str(R.string.ly_no_results_body), fontSize = 12.sp, color = Nb.soft)
                }
            }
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

@Composable
private fun LyricsLoadingRow() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Nb.accent))
        Text(str(R.string.searching), fontSize = 13.sp, color = Nb.soft)
    }
}

@Composable
private fun CandidateCard(c: LyricsCandidate, durationMs: Long, onPick: () -> Unit) {
    val diff = if (durationMs > 0) abs(c.durationSec - durationMs / 1000.0) else -1.0
    NbCard(onClick = onPick, spacing = 6.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (c.hasSync) "SINCRONIZADA" else "SIN TIEMPOS", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                color = if (c.hasSync) Nb.onAccent else Nb.soft,
                modifier = Modifier.background(if (c.hasSync) Nb.accent else Nb.surface2, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Text(listOf(c.artist, c.album).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Player.time(c.durationSec), fontSize = 11.sp, fontFamily = Mono, color = if (diff in 0.0..2.0) Nb.good else Nb.muted)
            if (diff in 0.0..2.0) Text(str(R.string.ly_same_duration), fontSize = 11.sp, color = Nb.good)
        }
        Lrc.parse(c.best.orEmpty()).lines.filter { it.text.isNotBlank() }.take(2).forEach {
            Text(it.text, fontSize = 13.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            else text = read.trimStart('﻿')
        }
    }
    val r = page.request
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubpageHeader(str(R.string.ly_edit), onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · "))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(str(R.string.paste), null, { clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { text = it } }, filled = false, modifier = Modifier.weight(1f))
            PillButton(str(R.string.ly_import_lrc), null, { importer.launch(arrayOf("*/*")) }, filled = false, modifier = Modifier.weight(1f))
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nb.surface)
                .border(1.dp, Nb.selected.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(14.dp),
        ) {
            if (text.isEmpty()) Text(str(R.string.ly_editor_hint),
                fontSize = 14.sp, lineHeight = 20.sp, color = Nb.muted)
            BasicTextField(text, { text = it }, textStyle = TextStyle(fontFamily = UiFont, fontSize = 15.sp, lineHeight = 22.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .semantics { contentDescription = str(R.string.ly_text) })
        }
        val count = parsed.lines.count { it.text.isNotBlank() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (count == 0) str(R.string.ly_empty) else qty(R.plurals.lines, count, thousands(count)) + if (parsed.synced) str(R.string.ly_dot_synced) else str(R.string.ly_dot_unsynced),
                fontSize = 12.sp, fontFamily = Mono, color = if (parsed.synced) Nb.good else Nb.soft, modifier = Modifier.weight(1f))
            if (text.isNotEmpty()) TextAction(str(R.string.ly_clear_all), { text = "" }, color = Nb.soft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(str(R.string.ly_sync), null, { onSync(LyricsPage.Sync(r, text)) }, filled = false, enabled = count > 0, modifier = Modifier.weight(1f))
            PillButton(str(R.string.save), LineIcons.Check, {
                scope.launch { library.lyrics.saveOwn(r, text); onBack() }
            }, enabled = count > 0, modifier = Modifier.weight(1f))
        }
    }
}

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
    LaunchedEffect(next) { if (lines.isNotEmpty()) list.centerOn(next.coerceAtMost(lines.lastIndex)) }
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubpageHeader(str(R.string.ly_sync_by_hand), onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · "))
        if (!sameSong) Banner(str(R.string.ly_other_song, r.title))
        NbCard(padding = 12.dp, spacing = 4.dp, color = Nb.surface2) {
            Text(str(R.string.ly_sync_hint), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text(str(R.string.ly_sync_body),
                fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(lines) { i, l ->
                val done = i < marks.size
                val now = i == marks.size
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (now) Nb.surface2 else Nb.bg).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (done) Lrc.stamp(marks[i]) else "--:--.--", fontSize = 11.sp, fontFamily = Mono,
                        color = if (done) Nb.good else Nb.muted, modifier = Modifier.width(72.dp))
                    Text(l, fontSize = if (now) 17.sp else 15.sp, fontWeight = if (now) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = when { now -> Nb.text; done -> Nb.soft; else -> Nb.muted }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(str(R.string.ly_progress, marks.size, lines.size) + " · ${Lrc.stamp(position.coerceAtLeast(0))}", fontSize = 12.sp, fontFamily = Mono, color = Nb.soft,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(str(R.string.ly_to_start), LineIcons.Refresh, {
                marks.clear()
                if (sameSong) { player.seek(0.0); if (player.paused) player.togglePause() }
            }, filled = false, enabled = sameSong, modifier = Modifier.weight(1f))
            PillButton(str(R.string.undo), null, {
                if (marks.isNotEmpty()) {
                    marks.removeAt(marks.lastIndex)
                    if (sameSong) player.seek(((marks.lastOrNull() ?: 0L) - 1_000).coerceAtLeast(0) / 1000.0)
                }
            }, filled = false, enabled = marks.isNotEmpty(), modifier = Modifier.weight(1f))
        }
        if (marks.size < lines.size) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(if (sameSong) Nb.accent else Nb.surface2)
                    .clickable(enabled = sameSong, onClickLabel = str(R.string.ly_mark_line)) { marks += position.coerceAtLeast((marks.lastOrNull() ?: -1L) + 1) },
                contentAlignment = Alignment.Center,
            ) {
                Text(str(R.string.ly_mark_line_n, marks.size + 1), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (sameSong) Nb.onAccent else Nb.muted)
            }
        } else {
            PillButton(str(R.string.ly_save_synced), LineIcons.Check, {
                scope.launch {
                    library.lyrics.saveOwn(r, Lrc.format(lines.mapIndexed { i, l -> LyricLine(marks[i], l) }))
                    onDone()
                }
            }, modifier = Modifier.fillMaxWidth().height(56.dp))
        }
    }
}

// ---------------------------------------------------------------- Ajustes › Letras

@Composable
internal fun LyricsSettingsPage(library: Library, onBack: () -> Unit) {
    val lyrics = library.lyrics
    var online by remember { mutableStateOf(lyrics.online) }
    var tidal by remember { mutableStateOf(lyrics.useTidal) }
    var large by remember { mutableStateOf(lyrics.large) }
    val found by lyrics.foundCount.collectAsState(0)
    val own by lyrics.ownCount.collectAsState(0)
    val removed by lyrics.removedCount.collectAsState(0)
    val tidalOn = library.tidal.state.collectAsState().value.connected
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SubpageHeader(str(R.string.panel_lyrics), onBack, subtitle = str(R.string.ly_where)) }
        item {
            OptionCard(str(R.string.ly_where_searched), str(R.string.ly_order)) {
                listOf(
                    "1" to str(R.string.ly_src_embedded),
                    "2" to str(R.string.ly_src_lrc),
                    "3" to str(R.string.ly_src_tidal),
                    "4" to str(R.string.ly_src_lrclib),
                ).forEach { (n, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StepBadge(n, size = 24.dp)
                        Text(t, fontSize = 13.sp, color = Nb.text)
                    }
                }
                OptionNote(str(R.string.ly_own_wins))
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.ly_search_lrclib), secondary = str(R.string.ly_search_online_body),
                    trailing = { app.nimbeat.ui.components.Toggle(online, { online = it; lyrics.online = it }, label = str(R.string.ly_search_lrclib)) },
                    onClick = { online = !online; lyrics.online = online })
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.ly_use_tidal),
                    secondary = if (tidalOn) str(R.string.ly_tidal_on) else str(R.string.ly_tidal_off),
                    trailing = { app.nimbeat.ui.components.Toggle(tidal && tidalOn, { tidal = it; lyrics.useTidal = it }, enabled = tidalOn, label = str(R.string.ly_use_tidal)) },
                    onClick = if (tidalOn) ({ tidal = !tidal; lyrics.useTidal = tidal }) else null)
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.RadioRow(str(R.string.size_normal), !large, { large = false; lyrics.large = false })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.RadioRow(str(R.string.size_large), large, { large = true; lyrics.large = true })
            }
        }
        item {
            OptionCard(str(R.string.ly_saved), str(R.string.ly_saved_body)) {
                Row { Text(str(R.string.ly_found), fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$found", fontFamily = Mono, color = Nb.soft) }
                Row { Text(str(R.string.ly_yours), fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$own", fontFamily = Mono, color = Nb.soft) }
                Row { Text(str(R.string.ly_removed), fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$removed", fontFamily = Mono, color = Nb.soft) }
                if (!confirm) TextAction(str(R.string.ly_research_found), { confirm = true }, enabled = found > 0)
                else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextAction(str(R.string.ly_confirm_delete, found), { confirm = false; scope.launch { lyrics.clearFound() } }, color = Nb.warn)
                    TextAction(str(R.string.cancel), { confirm = false }, color = Nb.soft)
                }
                OptionNote(str(R.string.ly_kept))
            }
        }
        item {
            OptionCard(str(R.string.ly_how_sync), str(R.string.ly_how_sync_body))
        }
    }
}

/** El resumen para el nodo de Ajustes. */
internal fun lyricsSummary(library: Library): String =
    if (library.lyrics.online) str(R.string.ly_sources_all) else str(R.string.ly_sources_local)
