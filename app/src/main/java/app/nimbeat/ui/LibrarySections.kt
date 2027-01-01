package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.tidal.TidalLoad
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.GlassCard

/** Las dos partes de la Biblioteca (D-349): lo propio (todas las fuentes menos Tidal) y el streaming (Tidal). */
internal fun sectionName(streaming: Boolean) = str(if (streaming) R.string.lib_section_streaming else R.string.lib_section_mine)

/**
 * La cabecera de la Biblioteca cuando hay Tidal: el título es el selector, con la parte elegida subrayada. Ocupa lo mismo
 * que el título de siempre. [onSubtitle] abre lo que explica la línea de abajo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionedHeader(streaming: Boolean, subtitle: String?, onSection: (Boolean) -> Unit, onSubtitle: (() -> Unit)?, subtitleAction: String? = null,
                             action: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Con la letra muy grande, los nombres pasan a dos líneas en vez de cortarse.
            FlowRow(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for (option in listOf(false, true)) {
                    val selected = option == streaming
                    val ink = Nb.ink
                    Box(Modifier.heightIn(min = 48.dp).selectable(selected, role = Role.Tab) { onSection(option) }
                        .drawBehind {
                            if (selected) drawRoundRect(ink, Offset(0f, size.height - 7.dp.toPx()), Size(22.dp.toPx(), 3.dp.toPx()), CornerRadius(2.dp.toPx()))
                        }, contentAlignment = Alignment.CenterStart) {
                        Text(sectionName(option), style = NbType.screenTitle.copy(fontSize = 26.sp), color = if (selected) ink else Nb.muted.copy(alpha = .72f),
                            maxLines = 1, modifier = if (selected) Modifier.semantics { heading() } else Modifier)
                    }
                }
            }
            action()
        }
        if (!subtitle.isNullOrEmpty()) Text(subtitle, style = NbType.sub.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = if (onSubtitle == null) Modifier else Modifier.clickable(onClickLabel = subtitleAction, role = Role.Button, onClick = onSubtitle))
    }
}

/**
 * La primera carga de Tidal (D-349): mientras llegan las canciones, las tres etapas; después, una línea con lo que falta,
 * que se abre al tocarla.
 */
@Composable
internal fun TidalLoadCard(load: TidalLoad) {
    var open by rememberSaveable { mutableStateOf(false) }
    val songs = load.stage == TidalLoad.Stage.SONGS
    val fraction = if (load.total > 0) load.done.toFloat() / load.total else 0f
    val count = if (load.total > 0) str(R.string.td_load_n_of, thousands(load.done), thousands(load.total)) else ""
    if (!songs && !open) {
        GlassCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClickLabel = str(R.string.td_load_details)) { open = true },
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(str(if (load.stage == TidalLoad.Stage.PLAYLISTS) R.string.td_load_doing_playlists else R.string.td_load_doing_albums),
                    style = NbType.rowTitle, color = Nb.ink, modifier = Modifier.weight(1f))
                Text(count, style = NbType.sub.tabular())
                Icon(LineIcons.Down, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
            }
            LoadBar(fraction)
        }
        return
    }
    val close = if (songs) Modifier else Modifier.clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClickLabel = str(R.string.td_load_less)) { open = false }
    GlassCard(Modifier.fillMaxWidth().then(close), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(str(R.string.td_load_title), style = NbType.cardTitle, color = Nb.ink)
            Text(str(R.string.td_load_body), style = NbType.sub)
        }
        for (stage in TidalLoad.Stage.entries) {
            val done = stage < load.stage
            val now = stage == load.stage
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StageMark(done, now)
                Text(str(when (stage) {
                    TidalLoad.Stage.SONGS -> R.string.td_load_songs
                    TidalLoad.Stage.PLAYLISTS -> R.string.td_load_playlists
                    TidalLoad.Stage.ALBUMS -> R.string.td_load_albums
                }), style = NbType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = if (done || now) Nb.ink else Nb.muted, modifier = Modifier.weight(1f))
                Text(when {
                    now -> count
                    done -> load.totals[stage]?.let(::thousands) ?: str(R.string.td_load_done)
                    else -> str(R.string.td_load_later)
                }, style = NbType.sub.tabular(), color = if (now) Nb.ink else Nb.muted)
            }
            if (now) Box(Modifier.padding(start = 30.dp)) { LoadBar(fraction) }
        }
    }
}

@Composable
private fun LoadBar(fraction: Float) = Box(Modifier.fillMaxWidth().heightIn(min = 4.dp).clip(RoundedCornerShape(2.dp)).background(Nb.line)) {
    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).heightIn(min = 4.dp).background(Nb.ink, RoundedCornerShape(2.dp)))
}

/** Lista (con ✓), en curso (con punto) o pendiente (vacía): se distinguen por la forma, no solo por el color. */
@Composable
private fun StageMark(done: Boolean, now: Boolean) = Box(
    if (done) Modifier.size(20.dp).background(Nb.good, CircleShape) else Modifier.size(20.dp).border(2.dp, if (now) Nb.ink else Nb.muted, CircleShape),
    contentAlignment = Alignment.Center,
) {
    if (done) Icon(LineIcons.Check, null, tint = Nb.bg, modifier = Modifier.size(13.dp))
    else if (now) Box(Modifier.size(8.dp).background(Nb.ink, CircleShape))
}

/** La primera carga se cortó por falta de internet: lo que llegó queda y sigue sola. */
@Composable
internal fun TidalPaused() = Banner(str(R.string.td_paused_body), title = str(R.string.td_paused_title), tone = BannerTone.Warn, icon = LineIcons.Info)
