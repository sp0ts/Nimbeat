package app.nimbeat.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import app.nimbeat.player.BtCodecs
import app.nimbeat.player.BtPlan
import app.nimbeat.player.BtProfile
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player
import app.nimbeat.remote.RemoteDevice

// ---------------------------------------------------------------- 07 Salidas (D-121, D-124, D-125)

/** Una salida en la cuadrícula: del teléfono (altavoz, con cable, Bluetooth, DAC) o de la red. */
private data class OutItem(val key: String, val name: String, val detail: String, val live: Boolean, val icon: ImageVector)

/** Un tipo de salida: se pliega tocando su título. */
private data class OutSection(val id: String, val title: String, val items: List<OutItem>)

/** La salida que suena ahora y su ícono: el botón de salida de Reproduciendo (D-127). */
internal fun liveOutput(player: Player): Pair<String, ImageVector> =
    sectionsOf(player).flatMap { it.items }.firstOrNull { it.live }?.let { it.name to it.icon } ?: (player.dspOutputName() to LineIcons.Speaker)

private fun sectionsOf(player: Player): List<OutSection> {
    fun local(kind: Player.LocalKind, icon: ImageVector) = player.localOutputs.filter { it.kind == kind }.map { o ->
        val live = player.target == null && player.localKey == o.key
        val detail = when {
            !o.connected -> "Sin conectar"
            live && kind == Player.LocalKind.USB && o.key == player.deviceKey -> "Suena aquí · ${player.output.label}"
            live -> "Suena aquí"
            kind == Player.LocalKind.USB -> "Conectado"
            else -> kind.label
        }
        OutItem(o.key, player.nameOf(o), detail, live, icon)
    }
    val net = remoteList(player).map { d ->
        OutItem(d.id, player.nameOf(d), if (player.target?.id == d.id) "${d.kind.label} · suena aquí" else listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "),
            player.target?.id == d.id, if (d.kind == RemoteDevice.Kind.CAST) LineIcons.Cast else LineIcons.Speaker)
    }
    return listOf(
        OutSection("usb", "DAC USB", local(Player.LocalKind.USB, LineIcons.Dac)),
        OutSection("bt", "Bluetooth", local(Player.LocalKind.BLUETOOTH, LineIcons.Volume)),
        OutSection("wired", "Con cable", local(Player.LocalKind.WIRED, LineIcons.Volume)),
        OutSection("speaker", "Altavoz", local(Player.LocalKind.SPEAKER, LineIcons.Phone)),
        OutSection("net", "En tu red", net),
    )
}

/**
 * Salidas: todas las salidas agrupadas por tipo, en cuadrícula. Al tocar una se ven sus opciones debajo de su grupo;
 * cada grupo se pliega tocando su título, y cada salida se puede renombrar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutputsPage(player: Player, onBack: () -> Unit, onEqualizer: () -> Unit = {}) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val current = chosen ?: player.target?.id ?: player.localKey
    val sections = sectionsOf(player)
    SubPage("Salidas", onBack, step = "07", stepColor = Nb.good, subtitle = "Dónde suena Nimbeat y cómo llega el sonido. Cada DAC recuerda sus ajustes.") {
        sections.forEach { sec ->
            if (sec.items.isEmpty() && sec.id != "net") return@forEach
            val folded = sec.id in player.foldedKinds
            item(key = "h-" + sec.id) { SectionHeader(sec.title, sec.items.size, folded) { player.toggleKind(sec.id) } }
            if (folded) return@forEach
            if (sec.id == "net") item(key = "net-line") { NetworkLine(player) }
            if (sec.items.isNotEmpty()) item(key = "g-" + sec.id) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 2) {
                    sec.items.forEach { it ->
                        DeviceChip(it, on = current == it.key, editing = editing == it.key, Modifier.weight(1f),
                            onClick = { chosen = it.key; editing = null },
                            onEdit = { chosen = it.key; editing = it.key },
                            onRename = { name -> if (name != null) player.rename(it.key, name); editing = null })
                    }
                    if (sec.items.size % 2 == 1) Spacer(Modifier.weight(1f))
                }
            }
            sec.items.firstOrNull { it.key == current }?.let { sel ->
                val local = player.localOutputs.firstOrNull { it.key == sel.key }
                when {
                    local == null -> remoteList(player).firstOrNull { it.id == sel.key }?.let { remotePanel(player, it) }
                    local.kind == Player.LocalKind.USB && local.key == player.deviceKey && local.connected -> {
                        localHeader(player, local)
                        dacPanel(player) { info = it }
                    }
                    local.kind == Player.LocalKind.USB -> storedDacPanel(player, local) { chosen = null }
                    else -> localHeader(player, local)
                }
            }
        }
        item {
            OptionCard("Ecualizador", "Cada salida guarda su ecualizador, crossfeed y balance; al cambiar de salida cambian solos.",
                badge = if (player.dsp.active) "Activo" else "Apagado") {
                Text("Ahora, de ${player.dspOutputName()}: " + if (player.dsp.eqActive) player.dsp.preset.name else "apagado", fontSize = 12.sp, color = Nb.soft)
                Actions { TextAction("Abrir ecualizador", onEqualizer) }
            }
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
private fun SectionHeader(title: String, count: Int, folded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = if (folded) "Mostrar $title" else "Ocultar $title", onClick = onToggle).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Nb.muted, modifier = Modifier.weight(1f))
        if (count > 0) Text("$count", fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(end = 6.dp))
        Icon(if (folded) LineIcons.Down else LineIcons.Up, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
    }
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

/** La tarjeta de arriba de cada salida del teléfono: qué es, si suena ahí, y elegirla. El nombre se cambia en el chip. */
private fun androidx.compose.foundation.lazy.LazyListScope.localHeader(player: Player, o: Player.LocalOutput) {
    item(key = "p-" + o.key) {
        val here = player.target == null && player.localKey == o.key
        OptionCard(player.nameOf(o), explainLocal(o.kind), badge = if (here) "Suena aquí" else o.kind.label) {
            if (here && o.kind != Player.LocalKind.USB) AndroidVolumeSlider(player)
            if (!here) Actions { TextAction("Reproducir aquí", { player.selectLocal(o.key) }, enabled = player.connecting == null) }
        }
    }
    if (o.kind == Player.LocalKind.WIRED && player.quadDacPhone) item(key = "quad") { QuadDacCard(player) }
    if (o.kind == Player.LocalKind.BLUETOOTH && o.connected && player.btAddress(o.key) != null) item(key = "btc-" + o.key) { BtCodecCard(player, o.key) }
}

/** El códec Bluetooth de estos audífonos y su perfil (D-139). */
@Composable
private fun BtCodecCard(player: Player, key: String) {
    val addr = player.btAddress(key) ?: return   // sin dirección no se puede pedir su códec (la tarjeta no se muestra)
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val association = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { tick++ }
    LaunchedEffect(key, tick) { player.refreshBt(key) }
    val status = player.btStatus[key]
    val p = player.btProfileOf(key)
    OptionCard("Códec Bluetooth", "Nimbeat puede elegir el códec, la frecuencia y los bits de estos audífonos, y recordarlos.",
        badge = status?.current?.name ?: "—") {
        when {
            !player.bt.hasPermission() -> {
                OptionNote("Para leer y cambiar el códec, Nimbeat necesita el permiso «Dispositivos cercanos».")
                Actions { TextAction("Permitir", { if (Build.VERSION.SDK_INT >= 31) permission.launch(Manifest.permission.BLUETOOTH_CONNECT) }) }
            }
            else -> {
                Text(status?.let { "Ahora: ${it.current.text}" } ?: "No se pudo leer el códec" + (player.btError[key]?.let { ": $it" } ?: ""),
                    fontSize = 13.sp, color = if (status != null) Nb.text else Nb.soft)
                if (player.bt.needsAuthorization && !player.bt.isAuthorized(addr)) {
                    OptionNote("Desde Android 14, para cambiar el códec hay que autorizar estos audífonos una vez (ventana del sistema).")
                    Actions {
                        TextAction("Autorizar estos audífonos", {
                            if (Build.VERSION.SDK_INT >= 33) player.bt.authorize(addr,
                                { sender -> association.launch(IntentSenderRequest.Builder(sender).build()) },
                                { ok, why -> message = if (ok) null else "No quedó autorizado" + (why?.let { ": $it" } ?: ""); tick++ })
                        })
                    }
                }
                Segmented(BtProfile.Mode.entries.map { it.label }, p.mode.ordinal, { player.setBtProfile(key, p.copy(mode = BtProfile.Mode.entries[it])) })
                OptionNote(p.mode.hint)
                val type = p.codec?.takeIf { t -> status?.selectable?.any { it.type == t } == true } ?: status?.current?.type
                val cap = status?.selectable?.firstOrNull { it.type == type }
                if (p.mode != BtProfile.Mode.SYSTEM && status != null) {
                    val codecs = status.selectable.map { it.type }.distinct()
                    if (codecs.size > 1) {
                        Label("Códec")
                        Segmented(codecs.map { BtCodecs.codecName(it) }, codecs.indexOf(type).coerceAtLeast(0),
                            { player.setBtProfile(key, p.copy(codec = codecs[it], rate = 0, bits = 0)) })
                    }
                    if (p.mode == BtProfile.Mode.FIXED && cap != null) {
                        val rates = cap.rateList.filter { it >= 44_100 }
                        if (rates.size > 1) {
                            Label("Frecuencia")
                            val r = BtPlan.rates(status, p, cap).first()
                            Segmented(rates.map { khzShort(it) }, rates.indexOf(r).coerceAtLeast(0), { player.setBtProfile(key, p.copy(rate = rates[it])) })
                        }
                        val bits = cap.bitList
                        if (bits.size > 1) {
                            Label("Bits")
                            val b = p.bits.takeIf { it in bits } ?: BtCodecs.bestBits(cap)
                            Segmented(bits.map { "$it" }, bits.indexOf(b).coerceAtLeast(0), { player.setBtProfile(key, p.copy(bits = bits[it])) })
                        }
                    }
                    if (type == BtCodecs.LDAC) {
                        Label("Calidad LDAC")
                        val q = p.ldac.takeIf { it != 0L } ?: status.current.specific1.takeIf { status.current.type == BtCodecs.LDAC } ?: 1003L
                        val qs = BtCodecs.LDAC_QUALITY
                        Segmented(qs.map { it.second.removeSuffix(" kbps") }, qs.indexOfFirst { it.first == q }.coerceAtLeast(0),
                            { player.setBtProfile(key, p.copy(ldac = qs[it].first)) })
                    }
                    Actions {
                        TextAction("Aplicar ahora", { player.applyBtNow(key); scope.launch { kotlinx.coroutines.delay(3500); tick++ } })
                        TextAction("Leer de nuevo", { tick++ })
                    }
                }
                (message ?: player.btNote.takeIf { player.localKey == key })?.let { OptionNote(it) }
                if (p.mode == BtProfile.Mode.FOLLOW) OptionNote("Con «Según la canción» Nimbeat convierte con soxr a la frecuencia del códec cuando el archivo no calza; " +
                    "Android y los audífonos igual comprimen el audio (el Bluetooth no es sin pérdida).")
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.padding(top = 6.dp))

private fun khzShort(hz: Int) = if (hz % 1000 == 0) "${hz / 1000}" else String.format(java.util.Locale.ROOT, "%.1f", hz / 1000.0).replace('.', ',')

/** La salida directa al Quad DAC de LG (D-138), en la salida con cable. */
@Composable
private fun QuadDacCard(player: Player) {
    val context = LocalContext.current
    OptionCard("Quad DAC · directo", "Con audífonos con cable, el audio va al Quad DAC sin el mezclador de Android, en 24 bit a la frecuencia del archivo.",
        badge = when {
            !player.quadDirect -> "Apagado"
            player.directNow -> "Suena así"
            player.directNote != null -> "No disponible"
            else -> "Encendido"
        }) {
        SwitchLine("Usar la salida directa", "Si Android no la da, suena por el mezclador y se dice por qué.", player.quadDirect, player::changeQuadDirect)
        player.directNote?.let { OptionNote(it) }
        if (player.quadDirect) OptionNote("Solo una app a la vez puede usarla: si LG Music u otro reproductor la tiene (aunque esté en pausa), ciérralo. " +
            "Los ecualizadores de otras apps también la impiden. El volumen sigue en los botones del teléfono; lo aplica el Quad DAC.")
        Actions { TextAction("Ajustes Hi-Fi Quad DAC", { app.nimbeat.player.openLgHifiSettings(context) }) }
    }
}

private fun explainLocal(kind: Player.LocalKind) = when (kind) {
    Player.LocalKind.SPEAKER -> "El altavoz del teléfono. Android maneja el volumen, mezcla con las otras apps y puede remuestrear."
    Player.LocalKind.WIRED -> "Audífonos o equipo en el conector del teléfono. Android maneja el volumen y puede remuestrear."
    Player.LocalKind.BLUETOOTH -> "Bluetooth comprime el audio con un códec; abajo puedes elegirlo y Nimbeat lo recuerda para estos audífonos. Android maneja el volumen."
    Player.LocalKind.USB -> "DAC por USB: aquí eliges cómo le llega el sonido. Sus ajustes se guardan solo para él."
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

/** Un DAC que no es la salida actual (desconectado, u otra salida elegida): sus ajustes se aplican al usarlo. */
private fun androidx.compose.foundation.lazy.LazyListScope.storedDacPanel(player: Player, o: Player.LocalOutput, onForget: () -> Unit) {
    val key = o.key
    item(key = "p-" + key) {
        var p by remember(key) { mutableStateOf(player.profileOf(key)) }
        fun set(n: Player.Profile) { p = n; player.editProfile(key, n) }
        OptionCard(player.nameOf(o), if (o.connected) "Conectado, pero ahora suena en otra salida. Estos ajustes se aplican al elegirlo."
            else "No está conectado. Estos ajustes se aplican solos cuando lo conectes.", badge = "DAC USB") {
            Text("Modo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.Output.entries.map { it.short }, p.output.ordinal, { set(p.copy(output = Player.Output.entries[it])) })
            Text("Volumen en exclusivo", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.VolumeMode.entries.map { it.label }, p.volumeMode.ordinal, { set(p.copy(volumeMode = Player.VolumeMode.entries[it])) })
            Text("DSD", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.DsdPref.entries.map { it.label }, p.dsdPref.ordinal, { set(p.copy(dsdPref = Player.DsdPref.entries[it])) })
            OptionNote("Volumen guardado: ${Player.dbText(p.volume)}")
            Actions {
                if (o.connected) TextAction("Reproducir aquí", { player.selectLocal(key) }, enabled = player.connecting == null)
                if (!o.connected) TextAction("Olvidar", { player.forgetDac(key); onForget() }, color = Nb.warn)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.remotePanel(player: Player, d: RemoteDevice) {
    val here = player.target?.id == d.id
    item(key = "p-" + d.id) {
        OptionCard(player.nameOf(d), listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "), badge = if (here) "Sonando" else null) {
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
    item(key = "f-" + d.id) {
        var pcm by remember(d.id) { mutableStateOf(player.remoteAlwaysPcm(d.id)) }
        OptionCard("Formato", "Original: el archivo tal cual, si el equipo lo acepta; si no, Nimbeat lo convierte a PCM. " +
            "Siempre PCM: para equipos que fallan con algún formato.") {
            Segmented(listOf("Original si lo acepta", "Siempre PCM"), if (pcm) 1 else 0, { pcm = it == 1; player.setRemoteAlwaysPcm(d.id, pcm) })
            OptionNote(if (pcm) "Se aplica desde la próxima canción." else "Lo que el equipo no acepta (DSD, ALAC, APE…) se convierte igual.")
        }
    }
    item(key = "e-" + d.id) {
        OptionCard("Cómo suena aquí", null) {
            Text(if (d.kind == RemoteDevice.Kind.CAST) EXPLAIN_CAST else EXPLAIN_DLNA, fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft)
        }
    }
}

/**
 * Un chip de la cuadrícula de Salidas. El nombre se cambia aquí mismo (D-125): el lápiz del chip elegido
 * o una pulsación larga lo vuelven un campo de texto; ✓ o la tecla Listo guardan, ✕ cancela. Vacío vuelve al nombre original.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceChip(
    it: OutItem, on: Boolean, editing: Boolean, modifier: Modifier,
    onClick: () -> Unit, onEdit: () -> Unit, onRename: (String?) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val tap = if (editing) Modifier else Modifier.combinedClickable(
        role = Role.Tab, onClickLabel = it.name, onClick = onClick, onLongClickLabel = "Cambiar nombre", onLongClick = onEdit)
    Column(
        modifier.clip(shape).background(if (on) Nb.surface2 else Nb.surface, shape)
            .border(1.dp, if (on || editing) Nb.accent else Nb.surface, shape)
            .then(tap).semantics { selected = on }.padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(it.icon, null, tint = if (on) Nb.accent else Nb.soft, modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            if (on && !editing) {
                ChipButton(LineIcons.Edit, "Cambiar nombre", Nb.soft, onEdit)
                Spacer(Modifier.size(6.dp))
            }
            Box(Modifier.size(10.dp).background(if (it.live) Nb.good else Nb.muted.copy(alpha = 0.4f), CircleShape))
        }
        Spacer(Modifier.height(10.dp))
        if (editing) {
            var text by remember { mutableStateOf(TextFieldValue(it.name, TextRange(0, it.name.length))) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            BasicTextField(text, { v -> text = if (v.text.length <= 40) v else v.copy(text = v.text.take(40)) }, singleLine = true,
                textStyle = TextStyle(fontFamily = UiFont, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onRename(text.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Nombre" })
            Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(1.dp).background(Nb.accent))
            Text("Vacío vuelve al nombre original", fontSize = 10.sp, lineHeight = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                ChipButton(LineIcons.Close, "Cancelar", Nb.soft) { onRename(null) }
                Spacer(Modifier.size(4.dp))
                ChipButton(LineIcons.Check, "Guardar", Nb.accent) { onRename(text.text) }
            }
        } else {
            Text(it.name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(it.detail, fontSize = 11.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Un botón redondo chico dentro de un chip (lápiz, ✓, ✕), con área táctil de 44 dp (E11). */
@Composable
private fun ChipButton(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp))
    }
}

/** El volumen de Android, para las salidas que maneja Android (altavoz, con cable, Bluetooth). */
@Composable
private fun AndroidVolumeSlider(player: Player) {
    LaunchedEffect(Unit) { player.readAndroidVolume() }
    androidx.compose.material3.Slider(value = player.androidVolume, onValueChange = { player.changeAndroidVolume(it) }, colors = sliderColors())
    Text("Volumen de Android: ${Math.round(player.androidVolume * 100)} %", fontSize = 12.sp, color = Nb.soft)
}

// ---------------------------------------------------------------- Reproducir en (selector de salida, 4a, D-125)

/**
 * "Reproducir en": las salidas del teléfono (altavoz, con cable, Bluetooth, DAC) y los equipos de la red. Se abre desde
 * Reproduciendo y el minirreproductor; al elegir, lo que suena sigue en el mismo punto en el destino nuevo.
 */
@Composable
internal fun OutputPicker(player: Player, onDismiss: () -> Unit, onSettings: () -> Unit,
                          onSignalPath: (() -> Unit)? = null, onEqualizer: (() -> Unit)? = null) {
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
                .navigationBarsPadding().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sonido", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.weight(1f))
                IconTap(LineIcons.Close, "Cerrar", onDismiss, tint = Nb.soft)
            }
            // Hoja de Sonido (D-153): cómo llega la música ahora, a un toque desde cualquier pantalla.
            player.path?.level?.let { level ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).background(toneColor(level.tone), CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(level.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        player.path?.note?.let { Text(it, fontSize = 12.sp, color = Nb.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            if (onSignalPath != null || onEqualizer != null) Actions {
                onSignalPath?.let { TextAction("Ruta de señal ›", it) }
                onEqualizer?.let { TextAction("Ecualizador ›", it) }
            }
            SectionLabel("Reproducir en")
            sectionsOf(player).forEach { sec ->
                val items = if (sec.id == "usb") sec.items.filter { i -> player.localOutputs.any { it.key == i.key && it.connected } } else sec.items
                if (sec.id == "net") SectionLabel("En tu red", Modifier.padding(top = 0.dp))
                else if (items.isEmpty()) return@forEach
                items.forEach { i ->
                    val remote = sec.id == "net"
                    PickerRow(i.icon, i.name, if (remote) i.detail else sec.title + if (i.live) " · suena aquí" else "", on = i.live,
                        busy = remote && player.connecting?.id == i.key) {
                        if (remote) remoteList(player).firstOrNull { it.id == i.key }?.let(player::selectTarget) else player.selectLocal(i.key)
                        onDismiss()
                    }
                }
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
