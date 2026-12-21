package app.nimbeat.ui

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
    SubPage("Salida directa", onBack, subtitle = "Prueba si el Quad DAC de LG puede recibir el audio sin pasar por el mezclador de Android.") {
        probe.unfinished?.let { last ->
            item {
                OptionCard("La prueba anterior no terminó", "\"$last\": la app se cerró mientras sonaba. Si se cerró sola, esa forma no sirve en este teléfono; anótalo en el informe.") {}
            }
        }
        item {
            OptionCard("Este teléfono", null) {
                if (probe.info.isEmpty()) Text("Revisando…", fontSize = 12.sp, color = Nb.soft) else MonoBlock(probe.info.joinToString("\n"))
            }
        }
        item {
            OptionCard("Hi-Fi Quad DAC", "Nimbeat no puede encenderlo: se activa en los ajustes de sonido de LG. Déjalo encendido y usa audífonos con cable.") {
                Actions { TextAction("Abrir ajustes Hi-Fi", { probe.openLgSettings() }) }
            }
        }
        item {
            OptionCard("Frecuencia del tono", "Suena un tono suave de 440 Hz hasta que lo detienes (máximo un minuto). Baja el volumen antes de probar.") {
                Segmented(probe.rates.map { String.format(java.util.Locale.ROOT, "%.1f", it / 1000.0).removeSuffix(".0").replace('.', ',') }, probe.rates.indexOf(probe.rate),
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
                            if (mine) TextAction("Detener", { probe.stop() })
                            else TextAction("Probar", {
                                if (player.playing && !player.paused) player.pause()
                                probe.play(a)
                            }, enabled = probe.ready && probe.playing == null)
                        }
                    }
                }
            }
        }
        item {
            OptionCard("Comprobar con adb", "Mientras suena el tono, con el teléfono conectado al PC. Directa de verdad: \"type 1 (DIRECT)\" y la frecuencia elegida; con el mezclador sale \"type 0 (MIXER)\" a 48000 Hz.") {
                MonoBlock("adb shell dumpsys media.audio_flinger")
            }
        }
        if (probe.results.isNotEmpty()) item {
            OptionCard("Resultados", "También van al final del informe de Diagnóstico.") { MonoBlock(probe.results.joinToString("\n")) }
        }
    }
}
