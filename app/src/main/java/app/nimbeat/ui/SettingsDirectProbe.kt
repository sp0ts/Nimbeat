package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.nimbeat.player.DirectProbeRunner
import app.nimbeat.player.Player

/**
 * Diagnóstico › Salida directa (D-137): prueba si el Quad DAC de LG puede recibir el audio sin el mezclador de Android.
 * Al salir de la página el tono se detiene.
 */
@Composable
internal fun DirectProbePage(probe: DirectProbeRunner, player: Player, onBack: () -> Unit) {
    LaunchedEffect(Unit) { probe.loadInfo() }
    DisposableEffect(Unit) { onDispose { probe.stop() } }
    SubPage(str(R.string.idx_direct_out), onBack, subtitle = str(R.string.dp_sub)) {
        probe.unfinished?.let { last ->
            item {
                OptionCard(str(R.string.dp_last_title), str(R.string.dp_last_body, last)) {}
            }
        }
        item {
            OptionCard(str(R.string.dp_this_phone), null) {
                if (probe.info.isEmpty()) Text(str(R.string.dp_checking), fontSize = 12.sp, color = Nb.soft) else MonoBlock(probe.info.joinToString("\n"))
            }
        }
        item {
            OptionCard("Hi-Fi Quad DAC", str(R.string.dp_quad_body)) {
                Actions { TextAction(str(R.string.dp_open_hifi), { probe.openLgSettings() }) }
            }
        }
        item {
            OptionCard(str(R.string.dp_tone_rate), str(R.string.dp_tone_body)) {
                Segmented(probe.rates.map { String.format(app.nimbeat.ui.UiText.locale, "%.1f", it / 1000.0).removeSuffix(".0").removeSuffix(",0") }, probe.rates.indexOf(probe.rate),
                    { probe.rate = probe.rates[it] }, enabled = probe.playing == null)
            }
        }
        probe.attempts.forEach { a ->
            item(key = a.key) {
                val mine = probe.playing == a.key
                OptionCard(a.title, a.help) {
                    probe.verdicts[a.key]?.let { v ->
                        Text(v.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = when (v.tone) {
                            DirectProbeRunner.Tone.GOOD -> Nb.good
                            DirectProbeRunner.Tone.BAD -> Nb.danger
                            DirectProbeRunner.Tone.WARN -> Nb.warn
                            DirectProbeRunner.Tone.NEUTRAL -> Nb.soft
                        })
                    }
                    if (mine) probe.live?.let { Text(it, fontSize = 12.sp, color = Nb.soft, fontFamily = Mono) }
                    Row(Modifier.fillMaxWidth()) {
                        Actions {
                            if (mine) TextAction(str(R.string.dp_stop), { probe.stop() })
                            else TextAction(str(R.string.srv_test), {
                                if (player.playing && !player.paused) player.pause()
                                probe.play(a)
                            }, enabled = probe.ready && probe.playing == null)
                        }
                    }
                }
            }
        }
        item {
            OptionCard(str(R.string.dp_adb), str(R.string.dp_adb_body)) {
                MonoBlock("adb shell dumpsys media.audio_flinger")
            }
        }
        if (probe.results.isNotEmpty()) item {
            OptionCard(str(R.string.dp_results), str(R.string.dp_results_body)) { MonoBlock(probe.results.joinToString("\n")) }
        }
    }
}
