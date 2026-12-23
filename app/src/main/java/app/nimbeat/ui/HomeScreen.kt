package app.nimbeat.ui

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.HistoryPlay
import app.nimbeat.library.db.SourceRow
import app.nimbeat.ui.components.ShelfTile
import app.nimbeat.ui.components.Skeleton
import app.nimbeat.ui.components.StatusTone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.SectionHeader
import app.nimbeat.ui.components.TextLink
import kotlinx.coroutines.flow.flowOf
import app.nimbeat.library.db.SourceKind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll

/** Las vistas «See all» de los estantes de Inicio (`V.shelf`). */
enum class HomeShelf { ADDED, REDISCOVER }

/**
 * Inicio (`V.home` del prototipo): saludo y estado de las fuentes, retomar, la nube de fuentes y los tres estantes:
 * seguir escuchando (historial), agregados recientemente y para redescubrir.
 */
@Composable
fun HomeScreen(library: Library, player: Player, nav: Navigation, actions: SongActions, ui: UiSettings) {
    // null: todavía no se leyó la biblioteca. Así no se ve por un instante «No music yet».
    val sourceRows by remember { library.dao.sourceRows() }.collectAsState(null)
    val albumRows by remember { library.dao.albums() }.collectAsState(null)
    val songCount by remember { library.dao.trackCount() }.collectAsState(null)
    val scans by library.scans.collectAsState()
    val duplicates by remember { library.dao.duplicateTrackCount() }.collectAsState(0)
    val plays by remember { library.dao.recentAlbums(ALL_PLAYED) }.collectAsState(null)
    val last by remember { library.dao.historyPage(20, 0) }.collectAsState(emptyList())
    val now = remember { System.currentTimeMillis() }
    val seed = rememberSaveable { (0..Int.MAX_VALUE).random() }
    val sources = sourceRows.orEmpty()
    val albums = albumRows.orEmpty()
    val lastPlayed = remember(plays) { plays.orEmpty().associate { it.albumId to it.lastPlayed } }
    val stale = remember(albums, lastPlayed, now) { notPlayedLately(albums, lastPlayed, now) }

    val byId = remember(albums) { albums.associateBy { it.id } }
    val recent = remember(plays, byId) { plays.orEmpty().asSequence().mapNotNull { byId[it.albumId] }.take(12).toList() }
    val added = remember(albums) { albums.sortedByDescending { it.addedAt }.take(12) }
    val rediscover = remember(albums, stale, seed) { stale.ifEmpty { albums }.shuffled(kotlin.random.Random(seed)).take(12) }
    val newAlbums = remember(albums, now) { albums.count { it.addedAt >= now - DAY_MS } }
    val scanning = sources.any { scans[it.id]?.running == true }
    val broken = sources.firstOrNull { it.lastError != null && scans[it.id]?.running != true }
    val count = songCount ?: 0
    val loading = sourceRows == null || albumRows == null || songCount == null || plays == null || (count == 0 && scanning)
    // Retomar (D-159, H-1): solo si no hay cola; con cola, el minirreproductor ya la muestra.
    val resume = if (player.current == null) last.firstOrNull { it.trackId != null && it.albumId != null } else null
    val addSource = { nav.openSettings(SettingsPage.Sources) }

    val blocks = buildList<Pair<String, @Composable () -> Unit>> {
        if (!ui.setupDone) add("setup" to { FinishSetupCard(ui) })
        if (broken != null) add("problem" to { SourceProblem(broken) { library.scan(broken.id) } })
        when {
            loading -> add("loading" to { HomeSkeleton() })
            count == 0 -> add("empty" to { EmptyLibrary(onAdd = addSource, onSetup = ui::openSetup) })
            else -> {
                resume?.let { add("resume" to { ResumeCard(library, it, actions) }) }
                // Tu biblioteca (D-157, R-13): la nube de fuentes proporcional a las canciones y su leyenda.
                if (sources.isNotEmpty()) add("cloud" to {
                    SourceCloudCard(sources, count, duplicates, broken?.id,
                        onSource = { ui.selectLibrary(it); nav.select(MainTab.LIBRARY) }, onSources = addSource)
                })
                if (recent.isNotEmpty()) add("recent" to {
                    AlbumShelf(stringResource(R.string.home_keep_listening), recent, nav, actions) { nav.openSettings(SettingsPage.History) }
                })
                add("added" to {
                    AlbumShelf(stringResource(R.string.home_recently_added), added, nav, actions) { nav.openShelf(HomeShelf.ADDED) }
                })
                add("rediscover" to {
                    AlbumShelf(stringResource(R.string.home_rediscover), rediscover, nav, actions) {
                        if (stale.isEmpty()) nav.select(MainTab.LIBRARY) else nav.openShelf(HomeShelf.REDISCOVER)
                    }
                })
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding(horizontal = 0.dp)) {
        item(key = "head") {
            if (!loading && count == 0) app.nimbeat.ui.components.ScreenHeader(stringResource(R.string.home_welcome), Modifier.padding(horizontal = 18.dp))
            else Column(Modifier.padding(horizontal = 18.dp).heightIn(min = 52.dp).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                // El saludo es el título. La salida va en el minirreproductor.
                Text(greeting(), style = NbType.greeting, color = Nb.ink, modifier = Modifier.semantics { heading() }.cssLineBox(NbType.greeting))
                HomeStatus(sources, scans, newAlbums) { nav.openSettings(SettingsPage.Sources) }
            }
        }
        // Los bloques van separados 14 entre sí; el primero, pegado al saludo (`.col`).
        itemsIndexed(blocks, key = { _, b -> b.first }) { i, (key, block) ->
            val side = if (key in SHELVES) 0.dp else 18.dp
            Box(Modifier.padding(start = side, end = side, top = if (i == 0) 0.dp else 14.dp)) { block() }
        }
    }
}

private const val DAY_MS = 86_400_000L
private const val ALL_PLAYED = 100_000
private val SHELVES = setOf("recent", "added", "rediscover")

/** Los álbumes que no suenan hace seis meses o de los que no hay ninguna reproducción guardada. */
internal fun notPlayedLately(albums: List<AlbumRow>, lastPlayed: Map<Long, Long>, now: Long): List<AlbumRow> {
    val limit = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).minusMonths(6).toInstant().toEpochMilli()
    return albums.filter { a -> (lastPlayed[a.id] ?: 0L) < limit }
}

/** La línea de estado de Inicio: el problema más importante primero, luego lo que se está actualizando. */
@Composable
private fun HomeStatus(sources: List<SourceRow>, scans: Map<Long, app.nimbeat.library.scan.ScanState>, newAlbums: Int, onSources: () -> Unit) {
    if (sources.isEmpty()) return
    val broken = sources.filter { it.lastError != null }
    val scanning = sources.firstOrNull { scans[it.id]?.running == true }
    val (text, tone) = when {
        // Mientras se reintenta la fuente que falló, manda lo que se está actualizando.
        scanning != null && broken.all { scans[it.id]?.running == true } -> {
            val pct = scans[scanning.id]?.takeIf { it.total > 0 }?.let { " · ${it.done * 100 / it.total} %" }.orEmpty()
            stringResource(R.string.status_updating, scanning.label ?: scanning.name) + pct to StatusTone.Scan
        }
        broken.isNotEmpty() -> broken.first().let { b ->
            stringResource(R.string.status_needs_attention, b.label ?: b.name) +
                (if (sources.size > 1) " · " + stringResource(R.string.status_some_ok, sources.size - broken.size, sources.size) else "") to StatusTone.Warn
        }
        else -> (if (sources.size == 1) stringResource(R.string.status_one_ok) else stringResource(R.string.status_all_ok, sources.size)) +
            (if (newAlbums > 0) " · " + pluralStringResource(R.plurals.home_new_albums, newAlbums, newAlbums) else "") to StatusTone.Ok
    }
    app.nimbeat.ui.components.StatusLine(text, tone = tone, modifier = Modifier.clickable(onClickLabel = stringResource(R.string.open_sources), onClick = onSources))
}

/** Una fuente que falló (`banner warn`): el motivo tal como lo dio la fuente y el botón para reintentar. */
@Composable
private fun SourceProblem(source: SourceRow, onRetry: () -> Unit) {
    app.nimbeat.ui.components.Banner(source.lastError.orEmpty(), title = stringResource(R.string.status_needs_attention, source.label ?: source.name),
        tone = app.nimbeat.ui.components.BannerTone.Warn, icon = LineIcons.Info, actionLabel = stringResource(R.string.retry), onAction = onRetry)
}

@Composable
private fun HomeSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Skeleton(Modifier.fillMaxWidth().height(150.dp), RoundedCornerShape(22.dp))
        Skeleton(Modifier.fillMaxWidth(.4f).height(18.dp), RoundedCornerShape(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(3) { Skeleton(Modifier.weight(1f, fill = false).size(120.dp), RoundedCornerShape(16.dp)) }
        }
    }
}

/** Sin música (`emptyLib`): la nube punteada, agregar una fuente y volver a abrir el asistente. */
@Composable
internal fun EmptyLibrary(onAdd: () -> Unit, onSetup: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val ink = Nb.ink.copy(alpha = .5f)
        androidx.compose.foundation.Canvas(Modifier.size(200.dp, 101.3.dp)) {
            val k = size.width / 300f
            scale(k, k, androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(EMPTY_CLOUD, ink, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
            }
        }
        Text(stringResource(R.string.home_empty_title), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.ink)
        Text(stringResource(R.string.home_empty_body), style = NbType.sub.copy(fontSize = 14.sp), textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 280.dp))
        app.nimbeat.ui.components.PrimaryButton(stringResource(R.string.home_add_source), onAdd, icon = LineIcons.Plus)
        TextLink(stringResource(R.string.home_run_setup), onSetup)
    }
}

private val EMPTY_CLOUD by lazy {
    androidx.compose.ui.graphics.vector.PathParser().parsePathString("M86 118a30 30 0 0 1 6-59 44 44 0 0 1 84-8 32 32 0 0 1 40 67z").toPath()
}

/** Retomar: la última canción escuchada, dentro de su álbum. Toda la tarjeta la vuelve a poner. */
@Composable
private fun ResumeCard(library: Library, play: HistoryPlay, actions: SongActions) {
    val albumId = play.albumId ?: return
    val tracks by remember(albumId) { library.dao.albumTracks(albumId) }.collectAsState(emptyList())
    val index = tracks.indexOfFirst { it.id == play.trackId }
    val title = play.title.orEmpty()
    GlassCard(Modifier.clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClickLabel = stringResource(R.string.play_item, title)) {
        if (index >= 0) actions.play(tracks.map { it.id }, index, false) else play.trackId?.let { actions.play(listOf(it), 0, false) }
    }, padding = PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ArtImage(play.artPath, Modifier.size(64.dp), corner = 14.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(stringResource(R.string.home_resume), style = NbType.sub)
                Text(title, style = NbType.optionTitle.copy(fontSize = 15.5.sp, lineHeight = 1.2.em), color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(play.artist, if (index >= 0) stringResource(R.string.home_track_of, index + 1, tracks.size) else null,
                    relativeDay(play.playedAt)).joinToString(" · "), style = NbType.sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(44.dp).background(Nb.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(TransportIcons.Play, null, tint = Nb.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Nube de fuentes (D-157): un círculo por fuente, con el área proporcional a sus canciones, y la leyenda con las 4
 * más grandes y "+N más" (D-159, H-3). Tocar una fuente abre la Biblioteca filtrada por ella.
 */
@Composable
private fun SourceCloudCard(sources: List<SourceRow>, total: Int, duplicates: Int, failed: Long?, onSource: (Long) -> Unit, onSources: () -> Unit) {
    val sorted = remember(sources) { sources.sortedByDescending { it.files } }
    val songLabel = pluralStringResource(R.plurals.songs, total, thousands(total))
    val summary = stringResource(R.string.home_shared_summary, thousands(duplicates))
    GlassCard(padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_your_library), style = NbType.cardTitle, color = Nb.ink, modifier = Modifier.weight(1f).semantics { heading() })
            TextLink(stringResource(R.string.sources_link), onSources, trailing = LineIcons.Chevron)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SourceCloud(sorted, Modifier.width(140.dp).height(71.dp), failed)
            Column(Modifier.weight(1f)) {
                val shown = if (sorted.size > 5) sorted.take(4) else sorted
                shown.forEach { s ->
                    LegendRow(Nb.sourceColor(s), s.label ?: s.name, s.files, stringResource(R.string.open_item, s.label ?: s.name),
                        note = if (s.id == failed) stringResource(R.string.home_source_failed) else null) { onSource(s.id) }
                }
                if (sorted.size > shown.size) {
                    val rest = sorted.drop(shown.size)
                    LegendRow(otherSources(), stringResource(R.string.n_more, rest.size), rest.sumOf { it.files }, stringResource(R.string.open_sources), onClick = onSources)
                }
            }
        }
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Nb.ink)) { append(songLabel) }
            append(" · ")
            append(summary)
        }, style = NbType.sub.tabular())
    }
}

@Composable
private fun LegendRow(color: Color, name: String, songs: Int, label: String, note: String? = null, onClick: () -> Unit) {
    val text = NbType.body.copy(fontSize = 13.sp)
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp).clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(buildAnnotatedString {
            append(name)
            if (note != null) withStyle(SpanStyle(color = Nb.muted)) { append(" · $note") }
        }, style = text, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(thousands(songs), style = text.tabular(), color = Nb.muted, maxLines = 1)
    }
}

private fun otherSources() = if (Nb.dark) Color(0xFFBDB3BA) else Color(0xFF8A8088)

/** Un círculo de la nube, en el sistema de coordenadas del prototipo (300 × 152). */
internal data class CloudCircle(val x: Float, val y: Float, val r: Float, val source: SourceRow?, val name: String)

/**
 * Los círculos de la nube: posiciones del prototipo y área proporcional a las canciones. El más grande mide siempre 46,
 * así que la nube entra completa con cualquier biblioteca. Con más de cinco fuentes, el quinto círculo junta las demás.
 */
internal fun cloudCircles(sorted: List<SourceRow>): List<CloudCircle> {
    val spots = listOf(130f to 66f, 170f to 104f, 186f to 58f, 92f to 102f, 222f to 108f)
    val max = sorted.firstOrNull()?.files?.coerceAtLeast(1) ?: return emptyList()
    val shown = if (sorted.size > 5) sorted.take(4) else sorted
    val circles = shown.mapIndexed { i, s ->
        val r = 46f * kotlin.math.sqrt(s.files / max.toFloat())
        CloudCircle(spots[i].first, spots[i].second, r.coerceIn(5f, 46f), s, s.label?.takeIf { it.isNotBlank() } ?: s.name)
    }
    return if (sorted.size > 5) circles + CloudCircle(222f, 108f, 26f, null, "+${sorted.size - 4}") else circles
}

/** La nube de fuentes (`cloud()`): los círculos se mezclan donde se cruzan. [failed] va punteada; los nombres, desde 200 dp de ancho. */
@Composable
internal fun SourceCloud(sorted: List<SourceRow>, modifier: Modifier, failed: Long? = null) {
    val circles = remember(sorted) { cloudCircles(sorted.sortedByDescending { it.files }) }
    val dark = Nb.dark
    val ink = Nb.ink
    val others = otherSources()
    val measurer = rememberTextMeasurer()
    val description = str(R.string.sources_colon) + sorted.joinToString { it.label ?: it.name }
    androidx.compose.foundation.Canvas(modifier.semantics { contentDescription = description }) {
        // Como un SVG con `viewBox`: se escala parejo y queda centrada.
        val k = minOf(size.width / 300f, size.height / 152f)
        val dx = (size.width - 300f * k) / 2
        val dy = (size.height - 152f * k) / 2
        for (c in circles) {
            val center = androidx.compose.ui.geometry.Offset(dx + c.x * k, dy + c.y * k)
            if (failed != null && c.source?.id == failed) drawCircle(ink.copy(alpha = .6f), c.r * k, center,
                style = Stroke(2f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * k, 5f * k))))
            else drawCircle((c.source?.let(Nb::sourceColor) ?: others).copy(alpha = if (dark) 0.42f else 0.5f), c.r * k, center,
                blendMode = if (dark) BlendMode.Screen else BlendMode.Multiply)
        }
        if (300f * k >= 199.dp.toPx()) for (c in circles.filter { it.r >= 30f }) {
            val label = measurer.measure(c.name, NbType.badge.copy(fontSize = (11f * k).toSp(), fontWeight = FontWeight.Bold, letterSpacing = 0.sp, color = ink),
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (c.r * 2 * k).toInt()))
            drawText(label, topLeft = androidx.compose.ui.geometry.Offset(dx + c.x * k - label.size.width / 2f, dy + c.y * k - label.size.height / 2f))
        }
    }
}

/** El saludo cambia a las 12 y a las 19, como en el prototipo. */
@Composable
private fun greeting(): String = stringResource(when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 0..11 -> R.string.greeting_morning
    in 12..18 -> R.string.greeting_afternoon
    else -> R.string.greeting_evening
})

/** Un estante de álbumes que se desliza de lado y se detiene en cada portada: tocar abre el álbum; el botón lo reproduce. */
@Composable
private fun AlbumShelf(title: String, list: List<AlbumRow>, nav: Navigation, actions: SongActions, seeAll: () -> Unit) {
    if (list.isEmpty()) return
    val state = rememberLazyListState()
    val start = if (LocalConfiguration.current.screenWidthDp >= 700) 18.dp else 0.dp
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title, Modifier.padding(horizontal = 18.dp), actionLabel = stringResource(R.string.see_all_link), onAction = seeAll)
        // `scroll-snap-type: x mandatory` sin margen: en el teléfono la primera portada queda pegada al
        // borde (referencia light-01-home); en tableta, alineada con el título (light-tablet-home).
        LazyRow(state = state, flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
            contentPadding = PaddingValues(start = start, end = 18.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { a ->
                ShelfTile(a.artPath, a.title, a.artist, onClick = { nav.openLibrary(Page.Album(a.id)) }, onPlay = { actions.playAlbums(listOf(a.id), false) })
            }
        }
    }
}

/** «See all» de un estante: los álbumes en cuadrícula, agrupados por la fecha en que llegaron o en que sonaron por última vez. */
@Composable
internal fun HomeShelfPage(library: Library, shelf: HomeShelf, nav: Navigation) {
    val added = shelf == HomeShelf.ADDED
    val all by remember { library.dao.albums() }.collectAsState(emptyList())
    val plays by remember { library.dao.recentAlbums(ALL_PLAYED) }.collectAsState(emptyList())
    val now = remember { System.currentTimeMillis() }
    val lastPlayed = remember(plays) { plays.associate { it.albumId to it.lastPlayed } }
    val albums = remember(all, lastPlayed) { if (added) all.sortedByDescending { it.addedAt } else notPlayedLately(all, lastPlayed, now) }
    val groups = remember(shelf, albums, lastPlayed, now) {
        if (added) albums.groupBy { addedGroup(it.addedAt, now) }
        else albums.sortedByDescending { lastPlayed[it.id] ?: 0L }.groupBy { playedGroup(lastPlayed[it.id], now) }
    }
    val dots = albumCopyColors(library)
    val wide = LocalConfiguration.current.screenWidthDp >= 700
    LazyVerticalGrid(GridCells.Fixed(if (wide) 4 else 2), Modifier.fillMaxSize(), contentPadding = screenPadding(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            SubpageHeader(stringResource(if (added) R.string.home_recently_added else R.string.home_rediscover), nav::back,
                subtitle = stringResource(if (added) R.string.home_added_sub else R.string.home_rediscover_sub))
        }
        var first = true
        groups.forEach { (label, list) ->
            val top = if (first) 0.dp else 18.dp
            first = false
            item(key = "g-$label", span = { GridItemSpan(maxLineSpan) }) {
                Text(label.uppercase(), style = NbType.overline, color = Nb.muted, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = top, bottom = 2.dp))
            }
            itemsIndexed(list, key = { _, a -> a.id }) { i, a ->
                LibraryAlbumTile(a, dots(a), Modifier.padding(top = if (i < (if (wide) 4 else 2)) 0.dp else 14.dp)) { nav.openLibrary(Page.Album(a.id)) }
            }
        }
    }
}

/** «This week», «Earlier this month» o el mes, con el año si no es el actual. */
internal fun addedGroup(at: Long, now: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        day > today.minusDays(7) -> str(R.string.history_week)
        day.year == today.year && day.month == today.month -> str(R.string.home_earlier_month)
        else -> monthName(day, today)
    }
}

/** «Not played since June», «Not played for over a year» o, sin ninguna reproducción guardada, «No plays recorded». */
internal fun playedGroup(at: Long?, now: Long): String {
    if (at == null) return str(R.string.home_never_played)
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return if (day < today.minusYears(1)) str(R.string.home_not_played_year) else str(R.string.home_not_played_since, monthName(day, today))
}

private fun monthName(day: LocalDate, today: LocalDate): String =
    day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "LLLL" else "LLLL yyyy", UiText.res?.configuration?.locales?.get(0) ?: java.util.Locale.getDefault()))

/**
 * Buscar (D-121, 3b): artistas, álbumes y canciones agrupados; sin tildes ni mayúsculas. Con Tidal conectado (D-132),
 * eliges dónde buscar y, en "Todo" o "Tidal", se suman los resultados del catálogo de Tidal.
 */
@Composable
fun SearchScreen(library: Library, actions: SongActions, ui: UiSettings) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf<String?>(null) }   // null = todo; si no, un tipo de fuente
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val tidal by library.tidal.state.collectAsState()
    val kinds = remember(sources) { sources.map { it.kind }.distinct() }
    val where = scope?.takeIf { it in kinds }
    val blank = Library.ftsQuery(query).isBlank()
    val songs by remember(query, where) { if (blank) flowOf(emptyList()) else library.search(query, where) }.collectAsState(emptyList())
    val artists by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchArtists(query, where) }.collectAsState(emptyList())
    val albums by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchAlbums(query, where) }.collectAsState(emptyList())
    val catalogOn = tidal.connected && (where == null || where == SourceKind.TIDAL)
    val catalog = rememberTidalSearch(library, if (blank) "" else query, catalogOn)
    var allArtists by rememberSaveable(query, where) { mutableStateOf(false) }
    var allSongs by rememberSaveable(query, where) { mutableStateOf(false) }
    // Los textos se leen aquí: dentro de la lista no hay contexto de composición.
    val sectionLabel = when (where) {
        null -> stringResource(R.string.search_in_library)
        SourceKind.TIDAL -> stringResource(R.string.search_in_library_tidal)
        else -> stringResource(R.string.search_in, kindName(where))
    }
    val catalogLabel = stringResource(R.string.search_tidal_catalog)
    val albumBySearch = remember(albums) { albums.associateBy { it.id } }
    LaunchedEffect(query) { if (!blank) { kotlinx.coroutines.delay(700); ui.rememberSearch(query) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item { ScreenTitle(stringResource(R.string.tab_search)) }
        item {
            Spacer(Modifier.height(14.dp))
            // Al abrir Buscar sin texto, el campo toma el foco y aparece el teclado (D-162, S-4).
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
            app.nimbeat.ui.components.SearchField(query, { query = it }, placeholder = when (where) {
                null -> stringResource(if (tidal.connected) R.string.search_hint_tidal else R.string.search_hint)
                SourceKind.LOCAL -> stringResource(R.string.search_hint_phone)
                else -> stringResource(R.string.search_hint_in, kindName(where))
            }, focusRequester = focus)
        }
        if (kinds.size > 1) item {
            app.nimbeat.ui.components.SourceChips(Modifier.padding(top = 10.dp)) {
                app.nimbeat.ui.components.Chip(stringResource(R.string.search_scope_all), selected = where == null, onClick = { scope = null })
                kinds.forEach { k ->
                    val label = sources.firstOrNull { it.kind == k }?.let { it.label?.takeIf { l -> l.isNotBlank() } ?: it.name.ifBlank { kindName(k) } }
                        ?: kindName(k)
                    app.nimbeat.ui.components.Chip(label, selected = where == k, dotColor = kindColor(k), onClick = { scope = k })
                }
            }
        }
        if (blank) {
            if (ui.recentSearches.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.search_recent), Modifier.padding(top = 14.dp, bottom = 4.dp)) }
                items(ui.recentSearches, key = { "recent-${it.first}" }) { (text, _) ->
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.search_x, text)) { query = text }
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Nb.glass), contentAlignment = Alignment.Center) {
                            Icon(LineIcons.Clock, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(text, fontSize = 15.sp, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item { Text(stringResource(R.string.search_tip), fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 16.dp)) }
            return@LazyColumn
        }
        val mine = songs.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty()
        if (!mine && !catalogOn) {
            item { Text(stringResource(R.string.search_no_results, query), fontSize = 14.sp, color = Nb.soft, modifier = Modifier.padding(top = 14.dp)) }
            return@LazyColumn
        }
        val label = sectionLabel
        if (!mine) item { SectionLabel(label); Text(stringResource(R.string.search_nothing_here, query), fontSize = 13.sp, color = Nb.soft) }
        // Mejor resultado con Play (D-162, S-1): el artista o álbum cuyo nombre empieza como lo escrito; si no, lo primero.
        // No se repite abajo, en su sección.
        val top = bestMatch(query, artists, albums, songs)
        if (top != null) item {
            SectionLabel(stringResource(R.string.search_top_result))
            TopResultCard(top, actions, songs, albums)
        }
        val shownArtists = artists.filter { top !is Top.Artist || it.id != top.a.id }
        val shownAlbums = albums.filter { top !is Top.Album || it.id != top.a.id }
        val shownSongs = songs.filter { top !is Top.Song || it.id != top.t.id }
        if (shownArtists.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.artists_title), Modifier.padding(top = 12.dp, bottom = 4.dp),
                actionLabel = if (shownArtists.size > 3) (if (allArtists) stringResource(R.string.see_less) else stringResource(R.string.see_all_n, shownArtists.size)) else null,
                onAction = if (shownArtists.size > 3) ({ allArtists = !allArtists }) else null) }
            items(if (allArtists) shownArtists else shownArtists.take(3), key = { "ar${it.id}" }) { a -> ArtistRowView(a) { actions.open(Page.Artist(a.id, a.name)) } }
        }
        if (shownAlbums.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.albums_title), Modifier.padding(top = 12.dp, bottom = 4.dp)) }
            items(shownAlbums, key = { "al${it.id}" }) { a -> SearchAlbumResult(a) { actions.open(Page.Album(a.id)) } }
        }
        if (shownSongs.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.songs_title), Modifier.padding(top = 12.dp, bottom = 2.dp),
                actionLabel = if (shownSongs.size > 3) (if (allSongs) stringResource(R.string.see_less) else stringResource(R.string.see_all_songs_n, shownSongs.size)) else null,
                onAction = if (shownSongs.size > 3) ({ allSongs = !allSongs }) else null) }
            itemsIndexed(if (allSongs) shownSongs else shownSongs.take(3), key = { _, t -> "t${t.id}" }) { _, t ->
                SongLine(searchSongRow(t, albumBySearch[t.albumId]), showAlbum = false, actions = actions, artPath = albumBySearch[t.albumId]?.artPath,
                    copyColors = searchKinds(albumBySearch[t.albumId]?.kinds)) {
                    actions.play(songs.map { it.id }, songs.indexOf(t), false)
                }
            }
        }
        if (catalogOn) tidalSearchResults(library, catalog, actions, catalogLabel)
    }
}

private sealed interface Top {
    data class Artist(val a: app.nimbeat.library.db.ArtistRow) : Top
    data class Album(val a: app.nimbeat.library.db.AlbumRow) : Top
    data class Song(val t: app.nimbeat.library.db.TrackEntity) : Top
}

private fun bestMatch(query: String, artists: List<app.nimbeat.library.db.ArtistRow>, albums: List<app.nimbeat.library.db.AlbumRow>,
                      songs: List<app.nimbeat.library.db.TrackEntity>): Top? {
    val q = app.nimbeat.library.Names.key(query)
    fun starts(name: String) = q.isNotEmpty() && app.nimbeat.library.Names.key(name).startsWith(q)
    artists.firstOrNull { starts(it.name) }?.let { return Top.Artist(it) }
    albums.firstOrNull { starts(it.title) }?.let { return Top.Album(it) }
    songs.firstOrNull { starts(it.title) }?.let { return Top.Song(it) }
    artists.firstOrNull { app.nimbeat.library.Names.key(it.name).contains(q) }?.let { return Top.Artist(it) }
    return albums.firstOrNull()?.let(Top::Album) ?: songs.firstOrNull()?.let(Top::Song) ?: artists.firstOrNull()?.let(Top::Artist)
}

private fun searchKinds(kinds: String?): List<androidx.compose.ui.graphics.Color> =
    ALL_KINDS.filter { it in kinds.orEmpty().split(',') }.map(::kindColor)

private fun searchSongRow(t: app.nimbeat.library.db.TrackEntity, a: app.nimbeat.library.db.AlbumRow?) =
    app.nimbeat.library.db.SongRow(t.id, t.title, t.artist, t.album, t.albumId, t.disc, t.number, t.year, t.durationMs,
        a?.rate ?: 0, a?.bits ?: 0, a?.dsd ?: false, true, a?.addedAt ?: 0, a?.formats, a?.kbps ?: 0, cloud = a?.inCloud ?: false)

@Composable
private fun SearchAlbumResult(a: app.nimbeat.library.db.AlbumRow, onClick: () -> Unit) {
    val q = albumQuality(a)
    val sub = listOfNotNull(a.artist.takeIf { it.isNotBlank() }, a.year.takeIf { it > 0 }?.toString(), q?.detail?.replace(",", "."))
        .joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open_x, a.title), onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ArtImage(a.artPath, Modifier.size(48.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 13.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val colors = searchKinds(a.kinds)
        if (colors.isNotEmpty()) app.nimbeat.ui.components.CopyDots(colors, label = stringResource(R.string.search_sources))
    }
}

@Composable
private fun TopResultCard(top: Top, actions: SongActions, songs: List<app.nimbeat.library.db.TrackEntity>, albums: List<app.nimbeat.library.db.AlbumRow>) {
    val (title, sub) = when (top) {
        is Top.Artist -> top.a.name to stringResource(R.string.search_kind_artist) + " · " +
            pluralStringResource(R.plurals.albums, top.a.albums, thousands(top.a.albums)) + " · " +
            pluralStringResource(R.plurals.songs, top.a.tracks, thousands(top.a.tracks))
        is Top.Album -> top.a.title to stringResource(R.string.search_kind_album) + " · " + top.a.artist
        is Top.Song -> top.t.title to stringResource(R.string.search_kind_song) + " · " + top.t.artist
    }
    val open = {
        when (top) {
            is Top.Artist -> actions.open(Page.Artist(top.a.id, top.a.name))
            is Top.Album -> actions.open(Page.Album(top.a.id))
            is Top.Song -> actions.open(Page.Album(top.t.albumId))
        }
    }
    NbCard(onClick = open, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (top) {
                is Top.Artist -> ArtistAvatar(top.a, 104.dp)
                is Top.Album -> ArtImage(top.a.artPath, Modifier.size(104.dp), corner = 12.dp)
                is Top.Song -> ArtImage(albums.firstOrNull { it.id == top.t.albumId }?.artPath, Modifier.size(104.dp), corner = 12.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, fontSize = 12.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val label = stringResource(R.string.play_item, title)
            Box(Modifier.size(56.dp).clip(CircleShape).background(Nb.primary)
                .clickable(onClickLabel = label) {
                    when (top) {
                        is Top.Album -> actions.playAlbums(listOf(top.a.id), false)
                        is Top.Song -> actions.play(songs.map { it.id }, songs.indexOf(top.t).coerceAtLeast(0), false)
                        is Top.Artist -> actions.play(songs.map { it.id }, 0, false)
                    }
                }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Icon(TransportIcons.Play, null, tint = Nb.onPrimary, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun SeeAllToggle(open: Boolean, total: Int, onClick: () -> Unit) {
    Box(Modifier.padding(top = 2.dp, bottom = 4.dp)) { TextAction(if (open) stringResource(R.string.see_less) else stringResource(R.string.see_all_n, total), onClick) }
}

/** Un filtro de Buscar: dónde buscar, con la sigla de la fuente. */
@Composable
private fun ScopeChip(text: String, kind: String?, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        // 44 dp para tocar (E11); la pastilla visible sigue en 32 dp.
        Modifier.height(44.dp).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(vertical = 6.dp)
            .clip(shape).background(if (on) Nb.selected else Nb.surface, shape)
            .border(1.dp, if (on) (kind?.let(::kindColor) ?: Nb.accent).copy(alpha = 0.6f) else Nb.line, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (kind != null) SourceMark(kind) else Icon(LineIcons.Unified, null, tint = Nb.accent, modifier = Modifier.size(14.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.text else Nb.soft)
    }
}

/** Campo de búsqueda redondeado de la maqueta. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, focus: FocusRequester? = null) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).background(Nb.surface, RoundedCornerShape(22.dp))
            .border(1.dp, Nb.selected.copy(alpha = 0.7f), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LineIcons.Search, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = Nb.muted, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 14.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().let { m -> focus?.let { m.focusRequester(it) } ?: m }
                    .semantics { contentDescription = placeholder })
        }
        if (value.isNotEmpty()) IconTap(LineIcons.Close, str(R.string.delete), { onChange("") }, tint = Nb.muted)
    }
}

/** "1 canción", "4.318 canciones". */
internal fun plural(n: Int, one: String, many: String) = "${thousands(n)} ${if (n == 1) one else many}"
