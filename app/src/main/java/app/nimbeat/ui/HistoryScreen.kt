package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.HistoryPlay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Historial de escucha (D-174): una página de 100 reproducciones, agrupadas por el día local. */
@Composable
internal fun ListeningHistoryPage(library: Library, actions: SongActions, onBack: () -> Unit) {
    val enabled by library.keepHistory.collectAsState()
    var limit by remember { mutableStateOf(100) }
    val plays by remember(limit) { library.dao.historyPage(limit, 0) }.collectAsState(null)
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val time = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val groups = listOf(
        str(R.string.history_today) to { d: LocalDate -> d == today },
        str(R.string.history_yesterday) to { d: LocalDate -> d == today.minusDays(1) },
        str(R.string.history_week) to { d: LocalDate -> ChronoUnit.DAYS.between(d, today) in 2..6 },
        str(R.string.history_earlier) to { d: LocalDate -> ChronoUnit.DAYS.between(d, today) > 6 },
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { SubpageHeader(stringResource(R.string.lib_history), onBack, subtitle = stringResource(R.string.history_subtitle)) }
        if (!enabled) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.history_off), style = NbType.cardTitle, color = Nb.text, textAlign = TextAlign.Center)
                    app.nimbeat.ui.components.PrimaryButton(stringResource(R.string.history_turn_on), { library.setKeepHistory(true) })
                }
            }
        } else if (plays == null) {
            items(4) { Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                app.nimbeat.ui.components.Skeleton(Modifier.size(48.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    app.nimbeat.ui.components.Skeleton(Modifier.fillMaxWidth(.55f).size(16.dp, 12.dp))
                    app.nimbeat.ui.components.Skeleton(Modifier.padding(top = 6.dp).fillMaxWidth(.35f).size(12.dp, 12.dp))
                }
            } }
        } else if (plays!!.isEmpty()) {
            item { Text(stringResource(R.string.history_empty), style = NbType.secondary, color = Nb.muted, modifier = Modifier.padding(top = 22.dp)) }
        } else {
            val rows = plays.orEmpty()
            groups.forEach { (label, matches) ->
                val hits = rows.filter { matches(Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate()) }
                if (hits.isNotEmpty()) {
                    item(key = "h-$label") { Text(label.uppercase(), style = NbType.overline, color = Nb.muted,
                        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp)) }
                    items(hits, key = { "p-${it.playId}" }) { p ->
                        HistoryRow(p, time, zone, actions)
                    }
                }
            }
            if (rows.size >= limit) item {
                app.nimbeat.ui.components.SecondaryButton(stringResource(R.string.see_all_n, 100), { limit += 100 },
                    modifier = Modifier.padding(top = 10.dp))
            }
            item { Text(stringResource(R.string.history_footer), fontSize = 12.sp, color = Nb.muted,
                modifier = Modifier.padding(top = 16.dp, start = 4.dp)) }
        }
    }
}

@Composable
private fun HistoryRow(p: HistoryPlay, time: DateTimeFormatter, zone: ZoneId, actions: SongActions) {
    var menu by remember(p.playId) { mutableStateOf(false) }
    var confirmInfo by remember(p.playId) { mutableStateOf(false) }
    val track = p.trackId
    val title = p.title ?: str(R.string.history_missing)
    Row(Modifier.fillMaxWidth().alpha(if (track == null) 0.5f else 1f)
        .then(if (track == null) Modifier else Modifier.clickable(onClickLabel = stringResource(R.string.play_item, title)) {
            actions.play(listOf(track), 0, false)
        }).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(p.artPath, Modifier.size(48.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val artist = p.artist
            if (artist != null) Text(artist, fontSize = 13.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        app.nimbeat.ui.components.CopyDots(listOf(kindColor(p.sourceKind)), label = p.sourceKind)
        Spacer(Modifier.width(8.dp))
        Text(time.format(Instant.ofEpochMilli(p.playedAt).atZone(zone)), fontSize = 12.sp, color = Nb.muted, fontFamily = Mono)
        if (track != null) Box {
            val ids = listOf(track)
            IconTap(LineIcons.More, stringResource(R.string.more_options_x, title), { menu = true }, tint = Nb.muted)
            DropdownMenu(menu, { menu = false }, containerColor = Nb.surface2) {
                DropdownMenuItem({ Text(str(R.string.play_next), color = Nb.text) }, { menu = false; actions.playNext(ids) })
                DropdownMenuItem({ Text(str(R.string.add_to_queue), color = Nb.text) }, { menu = false; actions.addToQueue(ids) })
                DropdownMenuItem({ Text(str(R.string.add_to_playlist_ellipsis), color = Nb.text) }, { menu = false; actions.addToPlaylist(ids) })
                DropdownMenuItem({ Text(str(R.string.info), color = Nb.text) }, { menu = false; confirmInfo = true })
            }
        }
    }
    if (confirmInfo && track != null) { actions.info(track); confirmInfo = false }
}
