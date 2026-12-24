package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.player.DirectProbeRunner
import app.nimbeat.player.Player
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.SegmentedPill
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone

/**
 * Diagnóstico › Salida directa (D-137): prueba si el Quad DAC de LG puede recibir el audio sin el mezclador de Android.
 * Al salir de la página el tono se detiene. Los textos de la prueba se traducen al mostrarlos ([DirectProbeText]).
 */
@Composable
internal fun DirectProbePage(probe: DirectProbeRunner, player: Player, onBack: () -> Unit) {
    LaunchedEffect(Unit) { probe.loadInfo() }
    DisposableEffect(Unit) { onDispose { probe.stop() } }
    SubPage(str(R.string.direct_test), onBack) {
        item { Text(str(R.string.dp_sub), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
        probe.unfinished?.let { last ->
            item { Banner(str(R.string.dp_last_body, DirectProbeText.label(last)), title = str(R.string.dp_last_title), icon = LineIcons.Info) }
        }
        item { GroupLabel(str(R.string.dp_this_phone)) }
        item {
            // Los datos se pueden seleccionar para copiarlos.
            SelectionContainer {
                GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (probe.info.isEmpty()) StatusLine(str(R.string.dp_checking), tone = StatusTone.Scan)
                    else probe.info.forEach { PhoneFact(DirectProbeText.fact(it)) }
                }
            }
        }
        item {
            GlassGroup { SettingRow(str(R.string.dp_open_hifi), str(R.string.dp_quad_body), first = true, padding = 8.dp) { probe.openLgSettings() } }
        }
        item { GroupLabel(str(R.string.dp_tone_rate)) }
        item {
            SegmentedPill(probe.rates.map { String.format(UiText.locale, "%.1f", it / 1000.0).removeSuffix(".0").removeSuffix(",0") }, probe.rates.indexOf(probe.rate),
                { probe.rate = probe.rates[it] }, Modifier.fillMaxWidth(), enabled = probe.playing == null)
        }
        item { Text(str(R.string.dp_tone_body), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
        item {
            GlassGroup {
                probe.attempts.forEachIndexed { i, a ->
                    if (i > 0) GroupDivider()
                    AttemptRow(probe, a) {
                        if (player.playing && !player.paused) player.pause()
                        probe.play(a)
                    }
                }
            }
        }
        item { GroupLabel(str(R.string.dp_adb)) }
        item { TechCard(str(R.string.dp_adb_body), "adb shell dumpsys media.audio_flinger") }
        if (probe.results.isNotEmpty()) {
            item { GroupLabel(str(R.string.dp_results)) }
            item { TechCard(str(R.string.dp_results_body), probe.results.joinToString("\n") { DirectProbeText.result(it) }) }
        }
    }
}

/** Un dato del teléfono (`.fact`): qué es, a la izquierda, y su valor; debajo, el nombre técnico si lo trae. */
@Composable
private fun PhoneFact(fact: DirectProbeText.Fact) {
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(fact.label, style = NbType.sub)
            Text(fact.value, style = NbType.sub.tabular().copy(fontWeight = FontWeight.Bold, color = Nb.ink), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (fact.detail != null) Text(fact.detail, fontFamily = Mono, fontSize = 11.sp, lineHeight = 16.sp, color = Nb.muted)
    }
}

/** Un método: qué hace, cómo resultó, lo que pasa mientras suena y su botón. Suena uno a la vez: los demás esperan. */
@Composable
private fun AttemptRow(probe: DirectProbeRunner, a: DirectProbeRunner.Attempt, onTest: () -> Unit) {
    val mine = probe.playing == a.key
    val title = DirectProbeText.title(a.key, a.title)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).heightIn(min = 36.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = NbType.rowTitle, color = Nb.ink)
            Text(DirectProbeText.help(a.key, a.help), style = NbType.secondary)
            probe.verdicts[a.key]?.let { v ->
                val color = when (v.tone) {
                    DirectProbeRunner.Tone.GOOD -> Nb.good
                    DirectProbeRunner.Tone.BAD -> Nb.danger
                    DirectProbeRunner.Tone.WARN -> Nb.warn
                    DirectProbeRunner.Tone.NEUTRAL -> Nb.muted
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.padding(top = 4.dp).size(8.dp).background(color, CircleShape))
                    Text(DirectProbeText.verdict(v.text), style = NbType.status.copy(fontSize = 12.5.sp), color = color)
                }
            }
            if (mine) probe.live?.let { Text(DirectProbeText.live(it), fontFamily = Mono, fontSize = 11.5.sp, lineHeight = 17.sp, color = Nb.muted) }
        }
        val action = str(if (mine) R.string.dp_stop else R.string.srv_test)
        val on = mine || probe.ready && probe.playing == null
        // Los cuatro botones dicen lo mismo: TalkBack agrega de cuál es cada uno.
        SmallButton(action, { if (mine) probe.stop() else onTest() }, Modifier.dimmed(!on).semantics { contentDescription = "$action · $title" }, enabled = on, filled = mine)
    }
}

/** Una explicación con su texto técnico debajo. */
@Composable
private fun TechCard(body: String, tech: String) {
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(body, style = NbType.sub)
        MonoBlock(tech)
    }
}
