package app.nimbeat.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.TransformOrigin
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

private fun sourceLabel(source: String, synced: Boolean) =
    Lyrics.sourceName(source) + if (synced) " · sincronizada" else " · sin tiempos"

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%+.2f s", ms / 1000.0).replace('.', ',')

// ---------------------------------------------------------------- panel del reproductor

/**
 * Reproduciendo › Letras (D-133): la línea que suena se resalta y queda al centro; tocar una línea salta a ese punto.
 * Nunca queda vacío: mientras busca, sin letra, quitada o instrumental, siempre ofrece qué hacer.
 */
@Composable
internal fun LyricsPanel(player: Player, library: Library, track: Player.Track, open: (LyricsPage) -> Unit) {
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
    var offsetOpen by remember(request) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        when (val s = state) {
            LyricsState.Loading -> LyricsLoading()
            is LyricsState.Shown -> {
                LyricsTopBar(sourceLabel(s.source, s.text.synced), s.offsetMs.takeIf { it != 0L }?.let(::seconds)) { close ->
                    if (s.text.synced) DropdownMenuItem({ MenuText("Ajustar desfase") }, { close(); offsetOpen = true })
                    DropdownMenuItem({ MenuText(if (s.text.synced) "Sincronizar de nuevo a mano" else "Sincronizar a mano") }, { close(); open(LyricsPage.Sync(request, s.raw)) })
                    DropdownMenuItem({ MenuText("Editar letra") }, { close(); open(LyricsPage.Edit(request, s.raw)) })
                    DropdownMenuItem({ MenuText("Buscar otra letra") }, { close(); open(LyricsPage.Search(request)) })
                    DropdownMenuItem({ MenuText("Quitar letra", Nb.warn) }, { close(); scope.launch { lyrics.remove(request) } })
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (s.text.synced) SyncedLyrics(player, s, lyrics.large) else PlainLyrics(s, lyrics.large) { open(LyricsPage.Sync(request, s.raw)) }
                }
                if (offsetOpen && s.text.synced) OffsetCard(s.offsetMs, onChange = { scope.launch { lyrics.setOffset(request, it) } }, onClose = { offsetOpen = false })
            }
            LyricsState.Instrumental -> LyricsMessage(
                "♪", "Instrumental", "Según LRCLIB, esta canción no tiene letra.",
            ) {
                PillButton("Agregar letra", LineIcons.Edit, { open(LyricsPage.Edit(request, "")) }, filled = false)
                PillButton("Buscar", LineIcons.Search, { open(LyricsPage.Search(request)) }, filled = false)
            }
            LyricsState.Removed -> LyricsMessage(
                "—", "Quitaste la letra", "No se vuelve a buscar sola para esta canción.",
            ) {
                PillButton("Buscar de nuevo", LineIcons.Refresh, { scope.launch { state = LyricsState.Loading; state = lyrics.reset(request) } })
                PillButton("Escribir", LineIcons.Edit, { open(LyricsPage.Edit(request, "")) }, filled = false)
            }
            is LyricsState.Missing -> LyricsMessage(
                "♪", "Sin letra para esta canción",
                when {
                    s.offline -> "No hay conexión: la letra se busca en internet cuando vuelva."
                    !s.searchedOnline -> "El archivo no trae letra. Activa Ajustes › Letras › Buscar en internet, o agrégala tú."
                    else -> "No está en el archivo ni en LRCLIB. Búscala con otras palabras o agrégala tú."
                },
            ) {
                PillButton("Buscar", LineIcons.Search, { open(LyricsPage.Search(request)) })
                PillButton("Escribir o pegar", LineIcons.Edit, { open(LyricsPage.Edit(request, "")) }, filled = false)
                if (s.offline) TextAction("Reintentar", { force++ })
            }
        }
    }
}

@Composable
private fun MenuText(text: String, color: androidx.compose.ui.graphics.Color = Nb.text) = Text(text, color = color)

/** Arriba del panel: de dónde salió la letra, el desfase si hay y el menú. */
@Composable
private fun LyricsTopBar(label: String, offset: String?, menu: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, fontFamily = Mono, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.background(Nb.surface2, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
        if (offset != null) Text("desfase $offset", fontSize = 11.sp, fontFamily = Mono, color = Nb.accent, modifier = Modifier.padding(start = 8.dp))
        Spacer(Modifier.weight(1f))
        Box {
            IconTap(LineIcons.More, "Opciones de la letra", { open = true }, tint = Nb.soft)
            DropdownMenu(open, { open = false }, containerColor = Nb.surface2) { menu { open = false } }
        }
    }
}

@Composable
private fun SyncedLyrics(player: Player, s: LyricsState.Shown, large: Boolean) {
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
        // Media pantalla arriba y abajo: así hasta la primera y la última línea pueden quedar en el centro.
        val pad = maxHeight * 0.5f
        LaunchedEffect(current, following) {
            if (!following) return@LaunchedEffect
            if (current < 0) { list.animateScrollToItem(0); return@LaunchedEffect }
            // La línea que suena va al centro: se ve lo que viene después y uno se prepara para el verso siguiente.
            if (list.layoutInfo.visibleItemsInfo.none { it.index == current }) list.scrollToItem(current)
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == current } ?: return@LaunchedEffect
            list.animateScrollBy(lyricCentreDelta(item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset).toFloat())
        }
        LazyColumn(Modifier.fillMaxSize().fadeEdges().nestedScroll(follow), state = list, contentPadding = PaddingValues(top = pad, bottom = pad)) {
            itemsIndexed(lines) { i, line -> LyricRow(line, i, current, s.offsetMs, large, player) }
        }
        if (!following && current >= 0) Text(
            "Volver a la línea", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.onAccent,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).clip(RoundedCornerShape(50)).background(Nb.accent)
                .clickable { touchedAt = 0L }.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Cuánto desplazar la lista para que el centro de la línea quede en el centro de la vista (D-148). */
internal fun lyricCentreDelta(itemOffset: Int, itemSize: Int, viewportStart: Int, viewportEnd: Int): Int =
    itemOffset + itemSize / 2 - (viewportStart + viewportEnd) / 2

/** Las líneas se desvanecen arriba y abajo en vez de cortarse en seco. */
private fun Modifier.fadeEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

@Composable
private fun LyricRow(line: LyricLine, i: Int, current: Int, offset: Long, large: Boolean, player: Player) {
    val now = i == current
    val color by animateColorAsState(when { now -> Nb.text; i < current -> Nb.muted; else -> Nb.soft.copy(alpha = 0.75f) }, label = "lyric")
    val scale by animateFloatAsState(if (now) 1f else 0.94f, label = "lyricScale")
    val size = if (large) 26.sp else 22.sp
    Text(
        line.text.ifBlank { "♪" }, fontSize = size, lineHeight = size * 1.25f, fontWeight = if (now) FontWeight.ExtraBold else FontWeight.Bold, color = color,
        modifier = Modifier.fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0.5f) }.clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Ir a esta línea") { player.seek(((line.timeMs - offset).coerceAtLeast(0)) / 1000.0) }
            .padding(horizontal = 8.dp, vertical = 7.dp),
    )
}

@Composable
private fun PlainLyrics(s: LyricsState.Shown, large: Boolean, onSync: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NbCard(padding = 12.dp, spacing = 6.dp, color = Nb.surface2) {
            Text("Esta letra no tiene tiempos", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text("Se muestra completa. Para que siga la canción, sincronízala tocando cada línea mientras suena.", fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
            TextAction("Sincronizar a mano", onSync)
        }
        val size = if (large) 22.sp else 18.sp
        s.text.lines.forEach { l ->
            Text(l.text.ifBlank { " " }, fontSize = size, lineHeight = size * 1.35f, fontWeight = FontWeight.SemiBold, color = Nb.text,
                modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
private fun OffsetCard(offset: Long, onChange: (Long) -> Unit, onClose: () -> Unit) {
    NbCard(padding = 12.dp, spacing = 8.dp, modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Desfase ${seconds(offset)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Text("Si la letra va atrasada, adelántala.", fontSize = 12.sp, color = Nb.soft)
            }
            IconTap(LineIcons.Close, "Cerrar desfase", onClose, tint = Nb.soft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Atrasar", null, { onChange(offset - 250) }, filled = false, modifier = Modifier.weight(1f))
            PillButton("Adelantar", null, { onChange(offset + 250) }, filled = false, modifier = Modifier.weight(1f))
        }
        if (offset != 0L) TextAction("Sin desfase", { onChange(0) }, color = Nb.soft)
    }
}

@Composable
private fun LyricsLoading() {
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        listOf(0.55f, 0.8f, 0.68f, 0.74f, 0.5f).forEachIndexed { i, w ->
            Box(Modifier.fillMaxWidth(w).height(if (i == 2) 20.dp else 14.dp).background(if (i == 2) Nb.selected else Nb.surface2, RoundedCornerShape(7.dp)))
        }
        Text("Buscando la letra…", fontSize = 13.sp, color = Nb.soft)
    }
}

@Composable
private fun LyricsMessage(mark: String, title: String, text: String, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Nb.surface2), contentAlignment = Alignment.Center) {
            Text(mark, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Nb.accent)
        }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, textAlign = TextAlign.Center)
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft, textAlign = TextAlign.Center)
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
        results = runCatching { library.lyrics.search(query) }.getOrElse { error = "No se pudo buscar: revisa la conexión."; emptyList() }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SubpageHeader("Buscar letra", onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · ")) }
        item { SearchField(query, { query = it }, "Artista y título") }
        item { Text("Resultados de LRCLIB, una base de letras abierta. Las sincronizadas van primero; la duración ayuda a elegir la misma versión.",
            fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft) }
        val list = results
        when {
            list == null -> item { LyricsLoadingRow() }
            error != null -> item { Banner(error!!) }
            list.isEmpty() -> item {
                NbCard(spacing = 6.dp) {
                    Text("Sin resultados", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text("Prueba solo con el título, o escribe la letra tú.", fontSize = 12.sp, color = Nb.soft)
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
        Text("Buscando…", fontSize = 13.sp, color = Nb.soft)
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
            if (diff in 0.0..2.0) Text("misma duración", fontSize = 11.sp, color = Nb.good)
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
            if (read.isNullOrBlank()) Toast.makeText(context, "No se pudo leer el archivo", Toast.LENGTH_SHORT).show()
            else text = read.trimStart('﻿')
        }
    }
    val r = page.request
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubpageHeader("Editar letra", onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · "))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Pegar", null, { clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { text = it } }, filled = false, modifier = Modifier.weight(1f))
            PillButton("Importar .lrc", null, { importer.launch(arrayOf("*/*")) }, filled = false, modifier = Modifier.weight(1f))
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nb.surface)
                .border(1.dp, Nb.selected.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(14.dp),
        ) {
            if (text.isEmpty()) Text("Escribe o pega la letra. Una línea por verso; con [mm:ss.xx] al inicio queda sincronizada.",
                fontSize = 14.sp, lineHeight = 20.sp, color = Nb.muted)
            BasicTextField(text, { text = it }, textStyle = TextStyle(fontFamily = Manrope, fontSize = 15.sp, lineHeight = 22.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .semantics { contentDescription = "Texto de la letra" })
        }
        val count = parsed.lines.count { it.text.isNotBlank() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (count == 0) "Vacía" else plural(count, "línea", "líneas") + if (parsed.synced) " · sincronizada" else " · sin tiempos",
                fontSize = 12.sp, fontFamily = Mono, color = if (parsed.synced) Nb.good else Nb.soft, modifier = Modifier.weight(1f))
            if (text.isNotEmpty()) TextAction("Borrar todo", { text = "" }, color = Nb.soft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Sincronizar", null, { onSync(LyricsPage.Sync(r, text)) }, filled = false, enabled = count > 0, modifier = Modifier.weight(1f))
            PillButton("Guardar", LineIcons.Check, {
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
    LaunchedEffect(next) { if (lines.isNotEmpty()) list.animateScrollToItem((next - 1).coerceAtLeast(0)) }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubpageHeader("Sincronizar a mano", onBack, subtitle = listOf(r.title, r.artist).filter { it.isNotBlank() }.joinToString(" · "))
        if (!sameSong) Banner("Esta letra es de \"${r.title}\", pero ahora suena otra canción. Vuelve a ella para sincronizar.")
        NbCard(padding = 12.dp, spacing = 4.dp, color = Nb.surface2) {
            Text("Toca Marcar justo cuando empieza cada línea.", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Text("Empieza desde el principio. Si te adelantas o atrasas, usa Deshacer: la canción vuelve un poco antes de esa línea.",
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
        Text("${marks.size} de ${lines.size} · ${Lrc.stamp(position.coerceAtLeast(0))}", fontSize = 12.sp, fontFamily = Mono, color = Nb.soft,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton("Al inicio", LineIcons.Refresh, {
                marks.clear()
                if (sameSong) { player.seek(0.0); if (player.paused) player.togglePause() }
            }, filled = false, enabled = sameSong, modifier = Modifier.weight(1f))
            PillButton("Deshacer", null, {
                if (marks.isNotEmpty()) {
                    marks.removeAt(marks.lastIndex)
                    if (sameSong) player.seek(((marks.lastOrNull() ?: 0L) - 1_000).coerceAtLeast(0) / 1000.0)
                }
            }, filled = false, enabled = marks.isNotEmpty(), modifier = Modifier.weight(1f))
        }
        if (marks.size < lines.size) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(if (sameSong) Nb.accent else Nb.surface2)
                    .clickable(enabled = sameSong, onClickLabel = "Marcar línea") { marks += position.coerceAtLeast((marks.lastOrNull() ?: -1L) + 1) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Marcar línea ${marks.size + 1}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (sameSong) Nb.onAccent else Nb.muted)
            }
        } else {
            PillButton("Guardar letra sincronizada", LineIcons.Check, {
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SubpageHeader("Letras", onBack, subtitle = "En Reproduciendo › Letras") }
        item {
            OptionCard("Dónde se busca", "En orden, y gana la primera que esté sincronizada:") {
                listOf(
                    "1" to "La letra incrustada en el archivo (FLAC, MP3, M4A…)",
                    "2" to "Un archivo .lrc con el mismo nombre, en la misma carpeta",
                    "3" to "Tidal, si la canción también está en tu cuenta",
                    "4" to "LRCLIB, en internet, si está activado abajo",
                ).forEach { (n, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StepBadge(n, size = 24.dp)
                        Text(t, fontSize = 13.sp, color = Nb.text)
                    }
                }
                OptionNote("La que escribes, importas o sincronizas a mano siempre gana y nunca se reemplaza sola.")
            }
        }
        item {
            OptionCard("Buscar en internet", "Si la canción no trae letra, se busca en LRCLIB, una base abierta y gratuita. Se envían artista, título, álbum y duración de lo que suena.") {
                SwitchLine("Buscar en LRCLIB", null, online, { online = it; lyrics.online = it })
            }
        }
        item {
            OptionCard("Letras de Tidal", if (tidalOn) "Para las canciones que también están en tu cuenta de Tidal." else "Conecta Tidal en Fuentes y cuentas para usar sus letras.") {
                SwitchLine("Usar las letras de Tidal", null, tidal && tidalOn, { tidal = it; lyrics.useTidal = it }, enabled = tidalOn)
            }
        }
        item {
            OptionCard("Tamaño del texto", null) {
                Segmented(listOf("Normal", "Grande"), if (large) 1 else 0, { large = it == 1; lyrics.large = large })
            }
        }
        item {
            OptionCard("Guardadas en el teléfono", "Las letras quedan guardadas para escucharlas sin conexión.") {
                Row { Text("Encontradas solas", fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$found", fontFamily = Mono, color = Nb.soft) }
                Row { Text("Tuyas", fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$own", fontFamily = Mono, color = Nb.soft) }
                Row { Text("Quitadas", fontSize = 14.sp, color = Nb.text, modifier = Modifier.weight(1f)); Text("$removed", fontFamily = Mono, color = Nb.soft) }
                if (!confirm) TextAction("Volver a buscar las encontradas", { confirm = true }, enabled = found > 0)
                else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextAction("¿Seguro? Borrar $found", { confirm = false; scope.launch { lyrics.clearFound() } }, color = Nb.warn)
                    TextAction("Cancelar", { confirm = false }, color = Nb.soft)
                }
                OptionNote("Las tuyas y las quitadas se conservan.")
            }
        }
        item {
            OptionCard("Sincronizar una letra", "En Reproduciendo › Letras › ⋮ › Sincronizar a mano: la canción suena y tocas Marcar al empezar cada línea. Sirve para letras sin tiempos o mal sincronizadas.")
        }
    }
}

/** El resumen para el nodo de Ajustes. */
internal fun lyricsSummary(library: Library): String =
    if (library.lyrics.online) "Archivo, .lrc, Tidal y LRCLIB" else "Archivo, .lrc y Tidal"
