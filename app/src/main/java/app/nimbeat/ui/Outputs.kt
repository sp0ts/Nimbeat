package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player
import app.nimbeat.remote.RemoteDevice

// ---------------------------------------------------------------- 07 Salidas (D-121, fase 4)

/**
 * Salidas: primero se elige el dispositivo (el teléfono, cada DAC conocido y los equipos de la red) y debajo se ven sus
 * opciones. Cada DAC recuerda las suyas y se aplican al conectarlo (4a).
 */
@Composable
internal fun OutputsPage(player: Player, onBack: () -> Unit) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val current = chosen ?: player.target?.id ?: player.deviceKey
    val remotes = remoteList(player)
    SubPage("Salidas", onBack, step = "07", stepColor = Nb.good, subtitle = "Dónde suena Nimbeat y cómo llega el sonido. Cada DAC recuerda sus ajustes.") {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeviceChip("Este teléfono", if (player.deviceKey == Player.PHONE) "Altavoz, jack, Bluetooth" else "Sin uso: hay un DAC",
                    on = current == Player.PHONE, live = player.deviceKey == Player.PHONE && player.target == null) { chosen = Player.PHONE }
                player.knownDacs.entries.sortedBy { it.value }.forEach { (key, name) ->
                    val connected = key == player.deviceKey
                    DeviceChip(name, if (connected) "USB · conectado" else "USB · sin conectar", on = current == key,
                        live = connected && player.target == null) { chosen = key }
                }
                remotes.forEach { d ->
                    DeviceChip(d.name, d.kind.label + if (player.target?.id == d.id) " · sonando" else "", on = current == d.id,
                        live = player.target?.id == d.id) { chosen = d.id }
                }
            }
        }
        item { NetworkLine(player) }
        when {
            current == Player.PHONE -> phonePanel(player)
            current.startsWith("usb:") -> if (current == player.deviceKey) dacPanel(player) { info = it } else storedDacPanel(player, current) { chosen = null }
            else -> remotes.firstOrNull { it.id == current }?.let { remotePanel(player, it) }
                ?: item { OptionCard("Equipo no encontrado", "Ya no aparece en la red. Revisa que esté encendido y en la misma Wi-Fi, y toca Buscar.") }
        }
        item {
            OptionCard("Ecualizador", "Un preset para cada salida.", soon = "Fase 5") { Segmented(listOf("Plano", "Preset"), 0, {}) }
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

/** Los equipos encontrados, más el que suena aunque ya no responda a la búsqueda. */
private fun remoteList(player: Player): List<RemoteDevice> {
    val list = player.remotes.devices.toMutableList()
    player.target?.let { t -> if (list.none { it.id == t.id }) list.add(0, t) }
    return list
}

@Composable
private fun NetworkLine(player: Player) {
    val r = player.remotes
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (r.searching) CircularProgressIndicator(Modifier.size(14.dp), color = Nb.accent, strokeWidth = 2.dp)
        Text(
            when {
                r.searching -> "Buscando Chromecast y DLNA en tu red…"
                r.note != null -> r.note!!
                r.devices.isEmpty() -> "No encontré equipos en tu red."
                else -> "En tu red: " + r.devices.size.let { if (it == 1) "1 equipo" else "$it equipos" }
            },
            fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f),
        )
        TextAction("Buscar de nuevo", { r.refresh() }, enabled = !r.searching)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.phonePanel(player: Player) {
    item {
        OptionCard("Este teléfono", "Sin un DAC USB, Nimbeat usa la salida de Android: altavoz, audífonos con cable o Bluetooth. " +
            "Android maneja el volumen, mezcla con las otras apps y puede remuestrear. La ruta de señal lo indica.") {
            if (player.deviceKey != Player.PHONE) OptionNote("Ahora hay un DAC conectado (${player.deviceLabel}): mandan sus ajustes.")
            else if (player.target == null) VolumeSlider(player)
            else OptionNote("Ahora suena en ${player.target?.name}. Para volver al teléfono, elígelo en Reproducir en.")
        }
    }
}

/** El DAC conectado: los ajustes de siempre, ahora guardados solo para él. */
private fun androidx.compose.foundation.lazy.LazyListScope.dacPanel(player: Player, onInfo: (Pair<String, String>) -> Unit) {
    val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    item {
        OptionCard("Modo", player.output.hint, badge = player.deviceLabel.take(18)) {
            Segmented(Player.Output.entries.map { it.short }, player.output.ordinal, { player.selectOutput(Player.Output.entries[it]) }, enabled = !player.busy)
            if (player.output == Player.Output.AUTO) OptionNote(
                if (player.autoExclusive) "Ahora en exclusivo" + (player.dacName?.let { ": $it" } ?: "") + ". Vuelve a compartido al reconectar el cable."
                else "Ahora en compartido. Pasa a exclusivo con DSD o con frecuencias que Android no ofrece.")
            if (player.output == Player.Output.EXCLUSIVE) OptionNote(
                player.dacName?.let { "DAC en exclusivo: $it" } ?: "El DAC se toma al reproducir (Android pedirá permiso la primera vez).")
            Actions { TextAction("¿Qué significa?", { onInfo(player.output.label to explainOutput(player.output)) }) }
        }
    }
    item {
        OptionCard("Volumen", null) {
            if (player.target == null) VolumeSlider(player)
            if (player.output == Player.Output.EXCLUSIVE || player.output == Player.Output.AUTO) {
                Spacer(Modifier.height(4.dp))
                Text("En exclusivo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Segmented(Player.VolumeMode.entries.map { it.label }, player.volumeMode.ordinal, { player.selectVolumeMode(Player.VolumeMode.entries[it]) }, enabled = !player.busy)
                OptionNote(player.volumeMode.hint)
                Actions { TextAction("¿Qué significa?", { onInfo("Volumen en exclusivo" to EXPLAIN_VOLUME) }) }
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
}

/** Un DAC que no está conectado: sus ajustes se pueden cambiar y se aplican al conectarlo. */
private fun androidx.compose.foundation.lazy.LazyListScope.storedDacPanel(player: Player, key: String, onForget: () -> Unit) {
    item {
        var p by remember(key) { mutableStateOf(player.profileOf(key)) }
        fun set(n: Player.Profile) { p = n; player.editProfile(key, n) }
        OptionCard(player.knownDacs[key] ?: "DAC", "No está conectado. Estos ajustes se aplican solos cuando lo conectes.") {
            Text("Modo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.Output.entries.map { it.short }, p.output.ordinal, { set(p.copy(output = Player.Output.entries[it])) })
            Text("Volumen en exclusivo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.VolumeMode.entries.map { it.label }, p.volumeMode.ordinal, { set(p.copy(volumeMode = Player.VolumeMode.entries[it])) })
            Text("DSD", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.DsdPref.entries.map { it.label }, p.dsdPref.ordinal, { set(p.copy(dsdPref = Player.DsdPref.entries[it])) })
            OptionNote("Volumen guardado: ${Player.dbText(p.volume)}")
            Actions { TextAction("Olvidar este DAC", { player.forgetDac(key); onForget() }, color = Nb.warn) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.remotePanel(player: Player, d: RemoteDevice) {
    val here = player.target?.id == d.id
    item {
        OptionCard(d.name, listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "), badge = if (here) "Sonando" else null) {
            when {
                player.connecting?.id == d.id -> OptionNote("Conectando…")
                here -> {
                    player.remoteInfo?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft) }
                    if (player.volumeControl == Player.VolumeControl.REMOTE) VolumeSlider(player)
                    Actions { TextAction("Volver al teléfono", { player.selectTarget(null) }) }
                }
                else -> Actions { TextAction("Reproducir aquí", { player.selectTarget(d) }, enabled = player.connecting == null) }
            }
        }
    }
    item {
        var pcm by remember(d.id) { mutableStateOf(player.remoteAlwaysPcm(d.id)) }
        OptionCard("Formato", "Original: el archivo tal cual, si el equipo lo acepta; si no, Nimbeat lo convierte a PCM. " +
            "Siempre PCM: para equipos que fallan con algún formato.") {
            Segmented(listOf("Original si lo acepta", "Siempre PCM"), if (pcm) 1 else 0, { pcm = it == 1; player.setRemoteAlwaysPcm(d.id, pcm) })
            OptionNote(if (pcm) "Se aplica desde la próxima canción." else "Lo que el equipo no acepta (DSD, ALAC, APE…) se convierte igual.")
        }
    }
    item {
        OptionCard("Cómo suena aquí", null) {
            Text(if (d.kind == RemoteDevice.Kind.CAST) EXPLAIN_CAST else EXPLAIN_DLNA, fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft)
        }
    }
}

@Composable
private fun DeviceChip(name: String, detail: String, on: Boolean, live: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.widthIn(min = 132.dp, max = 200.dp).clip(shape).background(if (on) Nb.surface2 else Nb.surface, shape)
            .border(1.dp, if (on) Nb.accent else Nb.surface, shape)
            .clickable(role = Role.Tab, onClickLabel = name, onClick = onClick).semantics { selected = on }.padding(14.dp),
    ) {
        Box(Modifier.size(10.dp).background(if (live) Nb.good else Nb.muted.copy(alpha = 0.6f), CircleShape))
        Spacer(Modifier.height(10.dp))
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, fontSize = 11.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- Reproducir en (selector de salida, 4a)

/**
 * "Reproducir en": este teléfono (con el DAC si hay uno) o un equipo de la red. Se abre desde Reproduciendo y desde el
 * minirreproductor; al elegir, lo que suena sigue en el mismo punto en el destino nuevo.
 */
@Composable
internal fun OutputPicker(player: Player, onDismiss: () -> Unit, onSettings: () -> Unit) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Cerrar", onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 560.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Nb.surface)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reproducir en", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.weight(1f))
                IconTap(LineIcons.Close, "Cerrar", onDismiss, tint = Nb.soft)
            }
            val dac = player.deviceKey != Player.PHONE
            PickerRow(
                icon = if (dac) LineIcons.Dac else LineIcons.Phone, name = if (dac) player.deviceLabel else "Este teléfono",
                detail = if (dac) "DAC USB · ${player.output.label}" else "Altavoz, audífonos o Bluetooth",
                on = player.target == null, busy = false,
            ) { player.selectTarget(null); onDismiss() }
            SectionLabel("En tu red", Modifier.padding(top = 0.dp))
            remoteList(player).forEach { d ->
                PickerRow(
                    icon = if (d.kind == RemoteDevice.Kind.CAST) LineIcons.Cast else LineIcons.Speaker, name = d.name,
                    detail = listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "),
                    on = player.target?.id == d.id, busy = player.connecting?.id == d.id,
                ) { player.selectTarget(d); onDismiss() }
            }
            NetworkLine(player)
            Actions { TextAction("Ajustes de salidas ›", onSettings) }
        }
    }
}

@Composable
private fun PickerRow(icon: ImageVector, name: String, detail: String, on: Boolean, busy: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (on) Nb.surface2 else Color.Transparent, shape)
            .clickable(role = Role.RadioButton, onClickLabel = "Reproducir en $name", onClick = onClick).semantics { selected = on }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = if (on) Nb.accent else Nb.soft, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            busy -> CircularProgressIndicator(Modifier.size(18.dp), color = Nb.accent, strokeWidth = 2.dp)
            on -> Icon(LineIcons.Check, "Elegido", tint = Nb.accent, modifier = Modifier.size(20.dp))
        }
    }
}

internal fun explainOutput(o: Player.Output) = when (o) {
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

internal const val EXPLAIN_VOLUME =
    "En exclusivo Android no controla el volumen: lo maneja Nimbeat con la barra y con los botones del teléfono.\n\n" +
    "Automático: si el DAC acepta volumen por USB, se le ordena al DAC y la señal llega intacta. Si no, el volumen " +
    "se aplica en Nimbeat en 64 bits con dither; al 100 % la señal pasa sin tocar (bit-perfect). El DSD nativo o DoP " +
    "queda a volumen fijo para no convertirlo.\n\n" +
    "Solo el DAC: Nimbeat nunca toca la señal. Si el DAC no acepta volumen por USB, se usa su perilla.\n\n" +
    "Software: siempre en Nimbeat. El DSD se convierte a PCM para poder bajarlo.\n\n" +
    "En Compartido y Sistema la barra mueve el volumen de Android."

private const val EXPLAIN_CAST =
    "El teléfono le dice al Chromecast qué reproducir y el Chromecast lo lee por la red: el teléfono puede apagar la pantalla.\n\n" +
    "Acepta FLAC, MP3, AAC, Ogg y WAV hasta 24 bit / 96 kHz. Lo demás (DSD, ALAC, APE, WavPack, o más de 96 kHz) " +
    "lo convierte Nimbeat a WAV con su motor.\n\n" +
    "Las canciones de Dropbox que no están descargadas las lee directo de Dropbox, sin pasar por el teléfono.\n\n" +
    "El receptor de Google no hace gapless: entre canciones queda un silencio corto."

private const val EXPLAIN_DLNA =
    "Nimbeat le ordena al equipo qué reproducir y el teléfono le entrega el archivo por tu Wi-Fi: el teléfono tiene que " +
    "seguir en la misma red mientras suena.\n\n" +
    "Al conectarse, Nimbeat le pregunta qué formatos acepta. Lo que acepta va tal cual (incluido DSD, si lo anuncia); " +
    "lo demás lo convierte Nimbeat a WAV, o a L16 si el equipo solo acepta eso.\n\n" +
    "Si el equipo acepta recibir la siguiente canción por adelantado, hay gapless (si el equipo lo cumple)."
