package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.BuildConfig
import app.nimbeat.player.Player

// ---------------------------------------------------------------- 02 Biblioteca (lo que vale para todas las fuentes, D-122)

@Composable
internal fun LibrarySettingsPage(library: app.nimbeat.library.Library, ui: UiSettings, onBack: () -> Unit, onSources: () -> Unit) {
    var merge by remember { mutableStateOf(library.mergeDuplicates) }
    val regrouping by library.regrouping.collectAsState()
    var clearAsk by remember { mutableStateOf(false) }
    SubPage("Biblioteca", onBack, step = "02", subtitle = "Vale para todas las fuentes y reordena al instante, sin volver a escanear.") {
        item {
            NbCard(onClick = onSources, color = Nb.bg, padding = 12.dp, modifier = Modifier.border(1.dp, Nb.selected, RoundedCornerShape(14.dp))) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(LineIcons.Cloud, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                    Text("Organizar por y Portada se eligen en cada fuente, en 01 Fuentes y cuentas.", fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                }
            }
        }
        item {
            OptionCard("Artistas", "Quién aparece en la lista de artistas.") {
                Segmented(listOf("Del álbum", "De cada canción"), if (ui.artistsPerTrack) 1 else 0, { ui.changeArtistsPerTrack(it == 1) })
                OptionNote(if (ui.artistsPerTrack) "Cada artista de cada canción tiene su entrada, también los invitados."
                           else "Un álbum con invitados queda bajo un solo artista. Los invitados lo ven en \"Aparece en\".")
            }
        }
        item {
            OptionCard("Al abrir la app", "Qué biblioteca se muestra primero.") {
                Segmented(listOf("Biblioteca unificada", "La última usada"), if (ui.openLastLibrary) 1 else 0, { ui.changeOpenLastLibrary(it == 1) })
                OptionNote("La biblioteca se elige arriba en Biblioteca: Todo o una fuente.")
            }
        }
        item {
            OptionCard("Canciones repetidas", "La misma canción en el teléfono y en la nube.") {
                Segmented(listOf("Unir copias", "Mostrar todas"), if (merge) 0 else 1, {
                    merge = it == 0
                    library.mergeDuplicates = merge
                }, enabled = !regrouping)
                OptionNote(if (merge) "Aparece una vez y suena la copia de mejor calidad; a igual calidad, la del teléfono."
                           else "Cada copia aparece por separado, con su fuente.")
                if (regrouping) Text("Reorganizando…", fontSize = 12.sp, color = Nb.accent)
            }
        }
        item {
            OptionCard("Historial de escucha", "Para Seguir escuchando y Para redescubrir, en Inicio. Solo queda en el teléfono.") {
                Actions {
                    TextAction(if (clearAsk) "¿Seguro? Borrar" else "Borrar el historial", { if (clearAsk) { library.clearHistory(); clearAsk = false } else clearAsk = true }, color = Nb.danger)
                    if (clearAsk) TextAction("No", { clearAsk = false })
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 04 Reproducción

private val PAUSE_LABELS = mapOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 0 to "Nunca")

@Composable
internal fun PlaybackPage(player: Player, onBack: () -> Unit) {
    SubPage("Reproducción", onBack, step = "04") {
        item {
            OptionCard("Gapless", "Las canciones seguidas suenan sin silencio entre ellas, también entre formatos iguales de fuentes distintas.", badge = "Siempre") {}
        }
        item {
            val opts = Player.LONG_PAUSE_OPTIONS
            OptionCard("Pausa larga", "Tras este tiempo en pausa se cierra la salida para ahorrar batería. Al reanudar sigue en el mismo punto.") {
                Segmented(opts.map { PAUSE_LABELS.getValue(it) }, opts.indexOf(player.longPauseMinutes).coerceAtLeast(0), { player.setLongPause(opts[it]) })
                if (player.longPauseMinutes == 0) OptionNote("La salida queda abierta mientras la app esté en pausa. En Exclusivo el teléfono sigue despierto.")
            }
        }
        item {
            OptionCard("Otras apps y llamadas", null) {
                SwitchLine("Pausar si otra app empieza a sonar", "Si se apaga, Nimbeat sigue sonando junto con la otra app.",
                    player.pauseOnOtherApp, player::changePauseOnOtherApp)
                SwitchLine("Retomar tras una llamada", "También tras el asistente o un video corto.",
                    player.resumeAfterInterruption, player::changeResumeAfterInterruption)
                SwitchLine("Pausar al desconectar", "Audífonos, Bluetooth o el DAC en Compartido y Sistema, para no seguir por el altavoz.",
                    player.pauseOnDisconnect, player::changePauseOnDisconnect)
            }
        }
        item {
            OptionCard("ReplayGain", "Iguala el volumen entre canciones o álbumes con las etiquetas de ganancia.", soon = "Fase 5") {
                Segmented(listOf("Apagado", "Canción", "Álbum"), 0, {})
            }
        }
    }
}

// ---------------------------------------------------------------- 05 Motor

@Composable
internal fun EnginePage(onBack: () -> Unit) {
    SubPage("Motor", onBack, step = "05", stepColor = Nb.good,
        subtitle = "Lo que hace Nimbeat con la señal antes de entregarla a la salida. La ruta de señal de Reproduciendo muestra qué pasó con cada canción.") {
        item {
            OptionCard("Remuestreo", "Solo cuando la salida no acepta la frecuencia del archivo. Lo hace soxr en calidad muy alta, para que Android no vuelva a remuestrear.", badge = "Automático") {}
        }
        item {
            OptionCard("DSD a PCM", "Solo cuando el DAC no acepta DSD (ni nativo ni DoP), con volumen en software, o en Compartido y Sistema.", badge = "Automático") {}
        }
        item {
            OptionCard("Volumen digital", "Cuando el DAC no acepta volumen por USB: en 64 bits con dither. Al 100 % la señal pasa sin tocar.", badge = "Automático") {}
        }
        item {
            OptionCard("Filtro de remuestreo y dither", "Elegir el filtro de soxr y el tipo de dither.", soon = "Fase 5") {
                Segmented(listOf("Muy alta", "Fase lineal", "Fase mínima"), 0, {})
            }
        }
    }
}

// ---------------------------------------------------------------- 07 Salidas

@Composable
internal fun OutputsPage(player: Player, onBack: () -> Unit) {
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    SubPage("Salidas", onBack, step = "07", stepColor = Nb.good, subtitle = "Cómo llega el sonido de Nimbeat a tus audífonos o tu DAC.") {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeviceChip(player.dacName ?: "DAC USB", if (player.dacName != null) "USB · ${if (exclusiveNow) "exclusivo" else "por Android"}" else "Sin conectar",
                    active = player.dacName != null)
                DeviceChip("Este teléfono", "Altavoz, jack y Bluetooth", active = player.dacName == null)
                DeviceChip("Chromecast y DLNA", "Fase 4", active = false, dim = true)
            }
        }
        item {
            OptionCard("Modo", player.output.hint, badge = null) {
                Segmented(Player.Output.entries.map { it.short }, player.output.ordinal, { player.selectOutput(Player.Output.entries[it]) }, enabled = !player.busy)
                if (player.output == Player.Output.AUTO) OptionNote(
                    if (player.autoExclusive) "Ahora en exclusivo" + (player.dacName?.let { ": $it" } ?: "") + ". Vuelve a compartido al reconectar el cable."
                    else "Ahora en compartido. Pasa a exclusivo con DSD o con frecuencias que Android no ofrece.")
                if (player.output == Player.Output.EXCLUSIVE) OptionNote(
                    player.dacName?.let { "DAC en exclusivo: $it" } ?: "El DAC se toma al reproducir (Android pedirá permiso la primera vez).")
                Actions { TextAction("¿Qué significa?", { info = player.output.label to explainOutput(player.output) }) }
            }
        }
        item {
            OptionCard("Volumen", null) {
                VolumeSlider(player)
                if (player.output == Player.Output.EXCLUSIVE || player.output == Player.Output.AUTO) {
                    Spacer(Modifier.height(4.dp))
                    Text("En exclusivo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Segmented(Player.VolumeMode.entries.map { it.label }, player.volumeMode.ordinal, { player.selectVolumeMode(Player.VolumeMode.entries[it]) }, enabled = !player.busy)
                    OptionNote(player.volumeMode.hint)
                    Actions { TextAction("¿Qué significa?", { info = "Volumen en exclusivo" to EXPLAIN_VOLUME }) }
                }
            }
        }
        if (player.output != Player.Output.SYSTEM) item {
            OptionCard("DSD", "Automático: nativo si el DAC lo anuncia, si no DoP. Se aplica al reproducir.") {
                Segmented(Player.DsdPref.entries.map { it.label }, player.dsdPref.ordinal, { player.setDsdPreference(Player.DsdPref.entries[it]) }, enabled = !player.playing)
                if (player.playing) OptionNote("Se puede cambiar con la reproducción detenida.")
            }
        }
        if (exclusiveNow && player.dacClocks.size > 1) item {
            OptionCard("Reloj del DAC", "Nimbeat lo detecta solo. Cámbialo solo si este DAC suena mal a alguna frecuencia y Auto no lo resuelve: se guarda para este modelo de DAC.",
                badge = if (player.clockChoice >= 0) "A mano" else "Avanzado") {
                val opts = listOf(-1) + player.dacClocks
                Segmented(opts.map { if (it < 0) "Auto" else "$it" }, opts.indexOf(player.clockChoice).coerceAtLeast(0), { player.selectClock(opts[it]) }, enabled = !player.busy)
            }
        }
        item {
            OptionCard("Ecualizador", "Un preset para cada salida.", soon = "Fase 5") { Segmented(listOf("Plano", "Preset"), 0, {}) }
        }
        item {
            Text("Por ahora estos ajustes valen para todas las salidas. Los perfiles por dispositivo (cada DAC o audífono con su modo y volumen) llegan con Chromecast y DLNA en la fase 4.",
                fontSize = 12.sp, lineHeight = 18.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
    }
    info?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { info = null }, containerColor = Nb.surface,
            confirmButton = { TextButton(onClick = { info = null }) { Text("Entendido", color = Nb.accent) } },
            title = { Text(title, color = Nb.text) },
            text = { Text(body, lineHeight = 20.sp, color = Nb.soft) },
        )
    }
}

@Composable
private fun DeviceChip(name: String, detail: String, active: Boolean, dim: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.widthIn(min = 132.dp).background(if (active) Nb.surface2 else Nb.surface, shape)
            .border(1.dp, if (active) Nb.accent else Nb.surface, shape).padding(14.dp),
    ) {
        Box(Modifier.size(10.dp).background(if (active) Nb.good else if (dim) Nb.selected else Nb.muted.copy(alpha = 0.6f), CircleShape))
        Spacer(Modifier.height(10.dp))
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (dim) Nb.muted else Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, fontSize = 11.sp, color = Nb.soft, maxLines = 1)
    }
}

private fun explainOutput(o: Player.Output) = when (o) {
    Player.Output.AUTO ->
        "Empieza en Compartido: el DAC sigue disponible para las otras apps y Android no remuestrea lo que ofrece.\n\n" +
        "Cuando una pista lo necesita (DSD, o una frecuencia que Android no ofrece para el DAC, como 88,2 kHz en " +
        "el S24), pasa a Exclusivo para reproducirla tal cual. Desde ahí sigue en Exclusivo hasta que reconectes el " +
        "cable, porque Android no puede volver a usar el DAC antes.\n\nSin DAC USB, usa la salida del sistema."
    Player.Output.EXCLUSIVE ->
        "Nimbeat le habla directo al DAC por USB, sin pasar por Android. Es la máxima calidad: bit-perfect, " +
        "todas las frecuencias del DAC, DSD nativo y DoP.\n\nMientras Nimbeat tenga el DAC, las otras apps y las " +
        "notificaciones suenan por el teléfono. Al cambiar a otra salida, Android solo vuelve a usar el DAC " +
        "después de desconectar y conectar el cable."
    Player.Output.SHARED ->
        "El audio va por Android, pero Nimbeat le pide que abra el DAC a la frecuencia y resolución del archivo. " +
        "Así no hay remuestreo y el DAC sigue disponible para las otras apps.\n\nNo es bit-perfect: pasa por el " +
        "mezclador de Android. Deja el volumen de Android al 100 % y controla el volumen con el DAC.\n\n" +
        "Lo que Android no ofrece lo convierte Nimbeat antes de entregarlo: las frecuencias que faltan se remuestrean " +
        "con soxr en muy alta calidad y el DSD se convierte a PCM. Así Android no vuelve a remuestrear."
    Player.Output.SYSTEM ->
        "La salida normal de Android: altavoz, audífonos con cable, Bluetooth o el DAC, según lo que tenga elegido " +
        "el sistema. Android mezcla con las otras apps y puede cambiar la frecuencia. El DSD se convierte a PCM."
}

private const val EXPLAIN_VOLUME =
    "En exclusivo Android no controla el volumen: lo maneja Nimbeat con la barra y con los botones del teléfono.\n\n" +
    "Automático: si el DAC acepta volumen por USB, se le ordena al DAC y la señal llega intacta. Si no, el volumen " +
    "se aplica en Nimbeat en 64 bits con dither; al 100 % la señal pasa sin tocar (bit-perfect). El DSD nativo o DoP " +
    "queda a volumen fijo para no convertirlo.\n\n" +
    "Solo el DAC: Nimbeat nunca toca la señal. Si el DAC no acepta volumen por USB, se usa su perilla.\n\n" +
    "Software: siempre en Nimbeat. El DSD se convierte a PCM para poder bajarlo.\n\n" +
    "En Compartido y Sistema la barra mueve el volumen de Android."

// ---------------------------------------------------------------- Apariencia

@Composable
internal fun AppearancePage(ui: UiSettings, onBack: () -> Unit) {
    SubPage("Apariencia", onBack) {
        item {
            OptionCard("Paleta", "Seis paletas oscuras. Cambian toda la app al instante.") {
                Palettes.all.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p -> PaletteSwatch(p, p.id == ui.paletteId, Modifier.weight(1f)) { ui.setPalette(p) } }
                    }
                }
            }
        }
        item {
            OptionCard("Color según la portada", "Los acentos se tiñen con la portada que suena, siempre con texto legible.") {
                SwitchLine("Teñir con la portada", "La base sigue siendo la paleta. Las portadas en blanco y negro dejan el acento de la paleta.",
                    ui.coverColor, ui::changeCoverColor)
            }
        }
        item {
            OptionCard("Selector de bibliotecas", "Cómo se eligen las fuentes arriba de la Biblioteca.") {
                Segmented(listOf("Botones", "Menú desplegable"), if (ui.selectorMenu) 1 else 0, { ui.changeSelectorMenu(it == 1) })
                OptionNote(if (ui.selectorMenu) "Un menú agrupado por tipo: Nube y En el teléfono. Para cuando hay muchas fuentes."
                           else "Una fila: Todo, y un botón por fuente.")
            }
        }
    }
}

@Composable
private fun PaletteSwatch(p: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.background(p.bg, shape).border(2.dp, if (selected) p.accent else p.surface2, shape)
            .clickable(role = Role.RadioButton, onClickLabel = p.name, onClick = onClick).semantics { this.selected = selected }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(18.dp).background(p.accent, CircleShape))
            Box(Modifier.size(18.dp).background(p.selected, CircleShape))
            Box(Modifier.size(18.dp).background(p.surface2, CircleShape))
        }
        FitText(p.name, 13.sp, Nb.text, FontWeight.ExtraBold, min = 10.sp)
        Text(p.hint, fontSize = 11.sp, color = p.muted, maxLines = 1)
    }
}

// ---------------------------------------------------------------- Diagnóstico

@Composable
internal fun DiagnosticsPage(player: Player, onBack: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit) {
    var showLog by remember { mutableStateOf(false) }
    SubPage("Diagnóstico", onBack, subtitle = "Si algo suena mal o falla, el informe ayuda a encontrar la causa.") {
        item {
            OptionCard("Informe", "El DAC, la salida, la ruta de señal y lo último que pasó. No incluye tus cuentas ni tus archivos.") {
                Actions {
                    TextAction("Copiar informe", onCopy)
                    TextAction("Compartir", onShare)
                }
            }
        }
        player.live?.let { live -> item { OptionCard("En vivo", null) { MonoBlock(live.line) } } }
        item {
            OptionCard("Registro", "${player.log.size} eventos de esta sesión.") {
                Actions { TextAction(if (showLog) "Ocultar registro" else "Ver registro", { showLog = !showLog }) }
                if (showLog) player.log.asReversed().take(40).forEach { MonoBlock(it) }
            }
        }
    }
}

@Composable
private fun MonoBlock(text: String) {
    SelectionContainer {
        Text(text, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp, color = Nb.text,
            modifier = Modifier.fillMaxWidth().background(Nb.surface2, RoundedCornerShape(10.dp)).padding(10.dp))
    }
}

// ---------------------------------------------------------------- Acerca de

@Composable
internal fun AboutPage(onBack: () -> Unit) {
    SubPage("Acerca de", onBack) {
        item {
            NbCard {
                Text("Nimbeat", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(BuildConfig.VERSION_NAME, fontFamily = Mono, fontSize = 12.sp, color = Nb.soft)
                Text("Reproductor para tu música del teléfono y la nube, con salida bit-perfect a DAC USB y DSD.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
            }
        }
        item { SectionLabel("Licencias de terceros", Modifier.padding(top = 4.dp)) }
        LICENSES.forEach { (name, text) ->
            item {
                NbCard(spacing = 2.dp, padding = 14.dp) {
                    Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                }
            }
        }
    }
}

private val LICENSES = listOf(
    "FFmpeg 8.0.4" to "LGPL 2.1 o posterior. Sin componentes GPL ni nonfree, enlazado de forma dinámica.",
    "libsoxr 0.1.3" to "LGPL 2.1 o posterior, enlazado de forma dinámica.",
    "Mod Aurora / Aurora" to "Apache 2.0. Lector de etiquetas y cliente de Dropbox portados, con la atribución en cada archivo.",
    "Manrope y JetBrains Mono" to "SIL Open Font License 1.1.",
    "AndroidX, Jetpack Compose, Room, Media3 y OkHttp" to "Apache 2.0.",
)

