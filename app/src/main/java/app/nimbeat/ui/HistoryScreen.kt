package app.nimbeat.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.HistoryPlay
import app.nimbeat.library.db.SongRow
import app.nimbeat.ui.components.CopyDots
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Cuántas reproducciones se leen por vez. */
private const val PAGE = 100
/** SQLite de Android 9 a 11 admite 999 valores por consulta. */
private const val MAX_IDS = 900

internal enum class HistoryDay(@androidx.annotation.StringRes val label: Int) {
    TODAY(R.string.history_today), YESTERDAY(R.string.history_yesterday), WEEK(R.string.history_week), EARLIER(R.string.history_earlier);

    companion object {
        /** Una fecha futura (cambió el reloj o la zona horaria) cuenta como hoy: ninguna reproducción queda sin mostrar. */
        fun of(date: LocalDate, today: LocalDate): HistoryDay = when (ChronoUnit.DAYS.between(date, today)) {
            in Long.MIN_VALUE..0L -> TODAY
            1L -> YESTERDAY
            in 2L..6L -> WEEK
            else -> EARLIER
        }
    }
}

/** Historial de escucha (`V.history`, D-174): lo que sonó, agrupado por el día local, de 100 en 100. */
@Composable
internal fun ListeningHistoryPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val enabled by library.keepHistory.collectAsState()
    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    // Una más de las que se muestran: así se sabe si quedan otras.
    val plays by remember(limit) { library.dao.historyPage(limit + 1, 0) }.collectAsState(null)
    val rows = remember(plays, limit) { plays.orEmpty().take(limit) }
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val groups = remember(rows, today) { rows.groupBy { HistoryDay.of(Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate(), today) } }

    // La calidad de cada canción y las fuentes de su álbum, como en Library.
    val ids = remember(rows) { rows.mapNotNull { it.trackId }.distinct() }
    val songs by remember(ids) { songRows(library, ids) }.collectAsState(emptyList())
    val songById = remember(songs) { songs.associateBy { it.id } }
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val albumById = remember(albums) { albums.associateBy { it.id } }
    val colorsOf = albumCopyColors(library)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "head") { ScreenHeader(stringResource(R.string.lib_history), subtitle = stringResource(R.string.history_subtitle), onBack = onBack) }
        if (!enabled) {
            item(key = "off") {
                EmptyState(stringResource(R.string.history_off)) {
                    PrimaryButton(stringResource(R.string.history_turn_on), { library.setKeepHistory(true) })
                }
            }
            return@LazyColumn
        }
        if (plays == null) {
            item(key = "loading") { SkeletonRows(6, label = stringResource(R.string.loading)) }
            return@LazyColumn
        }
        if (rows.isEmpty()) {
            item(key = "empty") { EmptyState(stringResource(R.string.history_empty)) }
            return@LazyColumn
        }
        HistoryDay.entries.filter { it in groups }.forEachIndexed { g, day ->
            item(key = "h-$day") {
                // `.glab` acerca lo que sigue 6 y la sección separa 2: la primera fila sube 4.
                GroupLabel(stringResource(day.label), Modifier.padding(top = if (g == 0) 0.dp else 14.dp).layout { measurable, constraints ->
                    val label = measurable.measure(constraints)
                    layout(label.width, label.height - 4.dp.roundToPx()) { label.place(0, 0) }
                })
            }
            itemsIndexed(groups.getValue(day), key = { _, p -> "p-${p.playId}" }) { i, p ->
                HistoryRow(p, day, zone, songById[p.trackId], p.albumId?.let(albumById::get)?.let(colorsOf) ?: listOf(kindColor(p.sourceKind)),
                    actions, Modifier.padding(top = if (i == 0) 0.dp else 2.dp))
            }
        }
        if (plays.orEmpty().size > limit) item(key = "more") {
            SecondaryButton(stringResource(R.string.history_more), { limit += PAGE }, modifier = Modifier.padding(top = 14.dp).fillMaxWidth())
        }
        item(key = "foot") { Text(stringResource(R.string.history_footer), style = NbType.sub, modifier = Modifier.padding(top = 27.dp)) }
    }
}

private fun songRows(library: Library, ids: List<Long>): Flow<List<SongRow>> =
    if (ids.isEmpty()) flowOf(emptyList()) else combine(ids.chunked(MAX_IDS).map(library.dao::songRows)) { parts -> parts.flatMap { it } }

/** Una reproducción: la fila de Library y, a la derecha, la hora (hoy y ayer), el día de la semana o la fecha. */
@Composable
private fun HistoryRow(p: HistoryPlay, day: HistoryDay, zone: ZoneId, song: SongRow?, dots: List<Color>, actions: SongActions, modifier: Modifier) {
    val locale = UiText.locale
    val time = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a", locale)
    val at = Instant.ofEpochMilli(p.playedAt).atZone(zone)
    fun pattern(skeleton: String) = at.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    val shown = when (day) {
        HistoryDay.TODAY, HistoryDay.YESTERDAY -> at.format(time)
        HistoryDay.WEEK -> at.format(DateTimeFormatter.ofPattern("EEE", locale))
        HistoryDay.EARLIER -> pattern(if (at.year == LocalDate.now(zone).year) "dMMM" else "dMMMy")
    }
    // El lector de pantalla dice también la hora de las que solo muestran el día.
    val spoken = if (day == HistoryDay.TODAY || day == HistoryDay.YESTERDAY) shown else "$shown, ${at.format(time)}"
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val id = p.trackId
        if (id == null) GoneRow(dots, Modifier.weight(1f))
        else {
            val play = { actions.play(listOf(id), 0, false) }
            if (song != null) LibrarySongRow(song, p.artPath, dots, actions, Modifier.weight(1f), play)
            else SongRowView(id, p.title.orEmpty(), p.artist.orEmpty(), p.artPath, dots, actions, SongMenuOptions(), Modifier.weight(1f), play)
        }
        Text(shown, style = NbType.secondary.copy(fontSize = 12.sp).tabular(), textAlign = TextAlign.End, maxLines = 1, softWrap = false,
            modifier = Modifier.widthIn(min = 44.dp).alpha(if (id == null) GONE else 1f).semantics { contentDescription = spoken })
    }
}

private const val GONE = .5f

/** Una canción que ya no está en la biblioteca: atenuada, sin reproducir ni menú, con el punto de su fuente. */
@Composable
private fun GoneRow(dots: List<Color>, modifier: Modifier) {
    Row(modifier.heightIn(min = 56.dp).alpha(GONE).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(null, Modifier.size(44.dp), corner = 12.dp)
        Text(stringResource(R.string.history_missing), style = NbType.rowTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        CopyDots(dots)
        Spacer(Modifier.size(44.dp))   // el lugar del ⋮: los puntos quedan alineados con los de las demás filas
    }
}
