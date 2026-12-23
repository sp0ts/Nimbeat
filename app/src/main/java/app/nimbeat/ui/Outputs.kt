package app.nimbeat.ui

import app.nimbeat.R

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextAlign
import app.nimbeat.player.Eq
import app.nimbeat.ui.components.TextLink
import app.nimbeat.ui.components.Toggle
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
import androidx.compose.foundation.layout.width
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
            !o.connected -> str(R.string.out_not_connected)
            live && kind == Player.LocalKind.USB && o.key == player.deviceKey -> str(R.string.out_playing_here_mode, player.output.label)
            live -> str(R.string.out_playing_here)
            kind == Player.LocalKind.USB -> str(R.string.out_connected)
            else -> kind.label
        }
        OutItem(o.key, player.nameOf(o), detail, live, icon)
    }
    val net = remoteList(player).map { d ->
        OutItem(d.id, player.nameOf(d), if (player.target?.id == d.id) str(R.string.out_kind_playing_here, d.kind.label) else listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "),
            player.target?.id == d.id, if (d.kind == RemoteDevice.Kind.CAST) LineIcons.Cast else LineIcons.Speaker)
    }
    return listOf(
        OutSection("usb", str(R.string.out_usb_dac), local(Player.LocalKind.USB, LineIcons.Dac)),
        OutSection("bt", "Bluetooth", local(Player.LocalKind.BLUETOOTH, LineIcons.Bluetooth)),
        OutSection("wired", str(R.string.out_wired), local(Player.LocalKind.WIRED, LineIcons.Volume)),
        OutSection("speaker", str(R.string.out_speaker), local(Player.LocalKind.SPEAKER, LineIcons.Phone)),
        OutSection("net", str(R.string.out_network), net),
    )
}

/**
 * Salidas: todas las salidas agrupadas por tipo, en cuadrícula. Al tocar una se ven sus opciones debajo de su grupo;
 * cada grupo se pliega tocando su título, y cada salida se puede renombrar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutputsPage(player: Player, onBack: () -> Unit, onEqualizer: () -> Unit = {}, onDac: (() -> Unit)? = null) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val current = chosen ?: player.target?.id ?: player.localKey
    val sections = sectionsOf(player)
    SubPage(str(R.string.outputs), onBack, subtitle = str(R.string.out_subtitle)) {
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
                        if (onDac != null) item(key = "open-dac") {
                            app.nimbeat.ui.components.GlassGroup {
                                app.nimbeat.ui.components.ListRow(player.deviceLabel, secondary = str(R.string.out_dac_page),
                                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = onDac)
                            }
                        } else dacPanel(player) { info = it }
                    }
                    local.kind == Player.LocalKind.USB -> storedDacPanel(player, local) { chosen = null }
                    else -> localHeader(player, local)
                }
            }
        }
        item {
            OptionCard(str(R.string.equalizer), str(R.string.out_eq_body),
                badge = if (player.dsp.active) str(R.string.state_active) else str(R.string.state_off)) {
                Text(str(R.string.out_eq_now, player.dspOutputName(), if (player.dsp.eqActive) player.dsp.preset.name else str(R.string.state_off_lower)), fontSize = 12.sp, color = Nb.soft)
                Actions { TextAction(str(R.string.out_open_eq), onEqualizer) }
            }
        }
    }
    info?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { info = null }, containerColor = Nb.surface,
            confirmButton = { TextButton(onClick = { info = null }) { Text(str(R.string.got_it), color = Nb.accent) } },
            title = { Text(title, color = Nb.text) },
            text = { Text(body, lineHeight = 20.sp, color = Nb.soft) },
        )
    }
}

/** Página propia del DAC conectado: modo, volumen, DSD, reloj y olvidar, en lenguaje Ambient. */
@Composable
internal fun DacPage(player: Player, onBack: () -> Unit) {
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    SubPage(player.deviceLabel, onBack, subtitle = str(R.string.out_dac_page), subtitleUnderHeader = true) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(str(R.string.out_mode), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text(player.output.hint, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                    Segmented(Player.Output.entries.map { it.short }, player.output.ordinal, { player.selectOutput(Player.Output.entries[it]) }, enabled = !player.busy)
                    if (player.output == Player.Output.AUTO) OptionNote(
                        if (player.autoExclusive) player.dacName?.let { str(R.string.out_now_exclusive_named, it) } ?: str(R.string.out_now_exclusive) else str(R.string.out_now_shared))
                    if (player.output == Player.Output.EXCLUSIVE) OptionNote(
                        player.dacName?.let { str(R.string.out_exclusive_dac, it) } ?: str(R.string.out_dac_on_play))
                    Actions { TextAction(str(R.string.what_does_it_mean), { info = player.output.label to explainOutput(player.output) }) }
                }
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(str(R.string.volume), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    if (player.target == null) VolumeSlider(player)
                    if (player.output == Player.Output.EXCLUSIVE || player.output == Player.Output.AUTO) {
                        Text(str(R.string.out_in_exclusive), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        Segmented(Player.VolumeMode.entries.map { it.label }, player.volumeMode.ordinal, { player.selectVolumeMode(Player.VolumeMode.entries[it]) }, enabled = !player.busy)
                        OptionNote(player.volumeMode.hint)
                        Actions { TextAction(str(R.string.what_does_it_mean), { info = str(R.string.out_exclusive_volume) to explainVolume() }) }
                    }
                }
            }
        }
        if (player.output != Player.Output.SYSTEM) item {
            app.nimbeat.ui.components.GlassGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DSD", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text(str(R.string.out_dsd_body), fontSize = 12.sp, color = Nb.soft)
                    Segmented(Player.DsdPref.entries.map { it.label }, player.dsdPref.ordinal, { player.setDsdPreference(Player.DsdPref.entries[it]) }, enabled = !player.playing)
                    if (player.playing) OptionNote(str(R.string.out_change_when_stopped))
                }
            }
        }
        if (exclusiveNow && player.dacClocks.size > 1) item {
            app.nimbeat.ui.components.GlassGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(str(R.string.out_clock), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text(str(R.string.out_clock_body), fontSize = 12.sp, color = Nb.soft)
                    val opts = listOf(-1) + player.dacClocks
                    Segmented(opts.map { if (it < 0) "Auto" else "$it" }, opts.indexOf(player.clockChoice).coerceAtLeast(0), { player.selectClock(opts[it]) }, enabled = !player.busy)
                }
            }
        }
        item {
            Actions { TextAction(str(R.string.out_forget), { player.forgetDac(player.deviceKey); onBack() }, color = Nb.danger) }
        }
    }
    info?.let { (title, body) -> AlertDialog(
        onDismissRequest = { info = null }, containerColor = Nb.surface,
        confirmButton = { TextButton(onClick = { info = null }) { Text(str(R.string.got_it), color = Nb.accent) } },
        title = { Text(title, color = Nb.text) }, text = { Text(body, lineHeight = 20.sp, color = Nb.soft) },
    ) }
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
            .clickable(onClickLabel = if (folded) str(R.string.show_x, title) else str(R.string.hide_x, title), onClick = onToggle).padding(vertical = 8.dp, horizontal = 4.dp),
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
                r.searching -> str(R.string.out_searching)
                r.note != null -> r.note!!
                r.devices.isEmpty() -> str(R.string.out_none_found)
                else -> qty(R.plurals.out_devices_found, r.devices.size)
            },
            fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f),
        )
        TextAction(str(R.string.out_search_again), { r.refresh() }, enabled = !r.searching)
    }
}

/** La tarjeta de arriba de cada salida del teléfono: qué es, si suena ahí, y elegirla. El nombre se cambia en el chip. */
private fun androidx.compose.foundation.lazy.LazyListScope.localHeader(player: Player, o: Player.LocalOutput) {
    item(key = "p-" + o.key) {
        val here = player.target == null && player.localKey == o.key
        OptionCard(player.nameOf(o), explainLocal(o.kind), badge = if (here) str(R.string.out_playing_here) else o.kind.label) {
            if (here && o.kind != Player.LocalKind.USB) AndroidVolumeSlider(player)
            if (!here) Actions { TextAction(str(R.string.out_play_here), { player.selectLocal(o.key) }, enabled = player.connecting == null) }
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
    OptionCard(str(R.string.out_bt_codec), str(R.string.out_bt_codec_body),
        badge = status?.current?.name ?: "—") {
        when {
            !player.bt.hasPermission() -> {
                OptionNote(str(R.string.out_bt_permission))
                Actions { TextAction(str(R.string.allow), { if (Build.VERSION.SDK_INT >= 31) permission.launch(Manifest.permission.BLUETOOTH_CONNECT) }) }
            }
            else -> {
                Text(status?.let { str(R.string.out_now_x, it.current.text) } ?: (str(R.string.out_codec_unreadable) + (player.btError[key]?.let { ": $it" } ?: "")),
                    fontSize = 13.sp, color = if (status != null) Nb.text else Nb.soft)
                if (player.bt.needsAuthorization && !player.bt.isAuthorized(addr)) {
                    OptionNote(str(R.string.out_bt_authorize_note))
                    Actions {
                        TextAction(str(R.string.out_bt_authorize), {
                            if (Build.VERSION.SDK_INT >= 33) player.bt.authorize(addr,
                                { sender -> association.launch(IntentSenderRequest.Builder(sender).build()) },
                                { ok, why -> message = if (ok) null else str(R.string.out_not_authorized) + (why?.let { ": $it" } ?: ""); tick++ })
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
                        Label(str(R.string.out_codec))
                        Segmented(codecs.map { BtCodecs.codecName(it) }, codecs.indexOf(type).coerceAtLeast(0),
                            { player.setBtProfile(key, p.copy(codec = codecs[it], rate = 0, bits = 0)) })
                    }
                    if (p.mode == BtProfile.Mode.FIXED && cap != null) {
                        val rates = cap.rateList.filter { it >= 44_100 }
                        if (rates.size > 1) {
                            Label(str(R.string.out_rate))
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
                        Label(str(R.string.out_ldac_quality))
                        val q = p.ldac.takeIf { it != 0L } ?: status.current.specific1.takeIf { status.current.type == BtCodecs.LDAC } ?: 1003L
                        val qs = BtCodecs.LDAC_QUALITY
                        Segmented(qs.map { it.second.removeSuffix(" kbps") }, qs.indexOfFirst { it.first == q }.coerceAtLeast(0),
                            { player.setBtProfile(key, p.copy(ldac = qs[it].first)) })
                    }
                    Actions {
                        TextAction(str(R.string.out_apply_now), { player.applyBtNow(key); scope.launch { kotlinx.coroutines.delay(3500); tick++ } })
                        TextAction(str(R.string.out_read_again), { tick++ })
                    }
                }
                (message ?: player.btNote.takeIf { player.localKey == key })?.let { OptionNote(it) }
                if (p.mode == BtProfile.Mode.FOLLOW) OptionNote(str(R.string.out_bt_follow_note))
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
    OptionCard(str(R.string.out_quad_title), str(R.string.out_quad_body),
        badge = when {
            !player.quadDirect -> str(R.string.state_off)
            player.directNow -> str(R.string.out_quad_live)
            player.directNote != null -> str(R.string.out_unavailable)
            else -> str(R.string.state_on)
        }) {
        SwitchLine(str(R.string.out_quad_use), str(R.string.out_quad_use_hint), player.quadDirect, player::changeQuadDirect)
        player.directNote?.let { OptionNote(it) }
        if (player.quadDirect) OptionNote(str(R.string.out_quad_note))
        Actions { TextAction(str(R.string.out_quad_settings), { app.nimbeat.player.openLgHifiSettings(context) }) }
    }
}

private fun explainLocal(kind: Player.LocalKind) = when (kind) {
    Player.LocalKind.SPEAKER -> str(R.string.out_explain_speaker)
    Player.LocalKind.WIRED -> str(R.string.out_explain_wired)
    Player.LocalKind.BLUETOOTH -> str(R.string.out_explain_bt)
    Player.LocalKind.USB -> str(R.string.out_explain_usb)
}

/** El DAC conectado: los ajustes de siempre, ahora guardados solo para él. */
private fun androidx.compose.foundation.lazy.LazyListScope.dacPanel(player: Player, onInfo: (Pair<String, String>) -> Unit) {
    val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    item {
        OptionCard(str(R.string.out_mode), player.output.hint, badge = player.deviceLabel.take(18)) {
            Segmented(Player.Output.entries.map { it.short }, player.output.ordinal, { player.selectOutput(Player.Output.entries[it]) }, enabled = !player.busy)
            if (player.output == Player.Output.AUTO) OptionNote(
                if (player.autoExclusive) player.dacName?.let { str(R.string.out_now_exclusive_named, it) } ?: str(R.string.out_now_exclusive)
                else str(R.string.out_now_shared))
            if (player.output == Player.Output.EXCLUSIVE) OptionNote(
                player.dacName?.let { str(R.string.out_exclusive_dac, it) } ?: str(R.string.out_dac_on_play))
            Actions { TextAction(str(R.string.what_does_it_mean), { onInfo(player.output.label to explainOutput(player.output)) }) }
        }
    }
    item {
        OptionCard(str(R.string.volume), null) {
            if (player.target == null) VolumeSlider(player)
            if (player.output == Player.Output.EXCLUSIVE || player.output == Player.Output.AUTO) {
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.out_in_exclusive), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Segmented(Player.VolumeMode.entries.map { it.label }, player.volumeMode.ordinal, { player.selectVolumeMode(Player.VolumeMode.entries[it]) }, enabled = !player.busy)
                OptionNote(player.volumeMode.hint)
                Actions { TextAction(str(R.string.what_does_it_mean), { onInfo(str(R.string.out_exclusive_volume) to explainVolume()) }) }
            }
        }
    }
    if (player.output != Player.Output.SYSTEM) item {
        OptionCard("DSD", str(R.string.out_dsd_body)) {
            Segmented(Player.DsdPref.entries.map { it.label }, player.dsdPref.ordinal, { player.setDsdPreference(Player.DsdPref.entries[it]) }, enabled = !player.playing)
            if (player.playing) OptionNote(str(R.string.out_change_when_stopped))
        }
    }
    if (exclusiveNow && player.dacClocks.size > 1) item {
        OptionCard(str(R.string.out_clock), str(R.string.out_clock_body),
            badge = if (player.clockChoice >= 0) str(R.string.out_manual) else str(R.string.advanced)) {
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
        OptionCard(player.nameOf(o), if (o.connected) str(R.string.out_stored_connected)
            else str(R.string.out_stored_disconnected), badge = str(R.string.out_usb_dac)) {
            Text(str(R.string.out_mode), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.Output.entries.map { it.short }, p.output.ordinal, { set(p.copy(output = Player.Output.entries[it])) })
            Text(str(R.string.out_exclusive_volume), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.VolumeMode.entries.map { it.label }, p.volumeMode.ordinal, { set(p.copy(volumeMode = Player.VolumeMode.entries[it])) })
            Text("DSD", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
            Segmented(Player.DsdPref.entries.map { it.label }, p.dsdPref.ordinal, { set(p.copy(dsdPref = Player.DsdPref.entries[it])) })
            OptionNote(str(R.string.out_saved_volume, Player.dbText(p.volume)))
            Actions {
                if (o.connected) TextAction(str(R.string.out_play_here), { player.selectLocal(key) }, enabled = player.connecting == null)
                if (!o.connected) TextAction(str(R.string.out_forget), { player.forgetDac(key); onForget() }, color = Nb.warn)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.remotePanel(player: Player, d: RemoteDevice) {
    val here = player.target?.id == d.id
    item(key = "p-" + d.id) {
        OptionCard(player.nameOf(d), listOf(d.kind.label, d.model).filter { it.isNotBlank() }.joinToString(" · "), badge = if (here) str(R.string.out_playing) else null) {
            when {
                player.connecting?.id == d.id -> OptionNote(str(R.string.out_connecting))
                here -> {
                    player.remoteInfo?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft) }
                    if (player.volumeControl == Player.VolumeControl.REMOTE) VolumeSlider(player)
                    Actions { TextAction(str(R.string.out_back_to_phone), { player.selectTarget(null) }) }
                }
                else -> Actions { TextAction(str(R.string.out_play_here), { player.selectTarget(d) }, enabled = player.connecting == null) }
            }
        }
    }
    item(key = "f-" + d.id) {
        var pcm by remember(d.id) { mutableStateOf(player.remoteAlwaysPcm(d.id)) }
        OptionCard(str(R.string.out_format), str(R.string.out_format_body)) {
            Segmented(listOf(str(R.string.out_format_original), str(R.string.out_format_pcm)), if (pcm) 1 else 0, { pcm = it == 1; player.setRemoteAlwaysPcm(d.id, pcm) })
            OptionNote(if (pcm) str(R.string.out_from_next_song) else str(R.string.out_converted_anyway))
        }
    }
    item(key = "e-" + d.id) {
        OptionCard(str(R.string.out_how_it_plays), null) {
            Text(str(if (d.kind == RemoteDevice.Kind.CAST) R.string.out_explain_cast else R.string.out_explain_dlna), fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft)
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
        role = Role.Tab, onClickLabel = it.name, onClick = onClick, onLongClickLabel = str(R.string.rename), onLongClick = onEdit)
    Column(
        modifier.clip(shape).background(if (on) Nb.surface2 else Nb.surface, shape)
            .border(1.dp, if (on || editing) Nb.accent else Nb.surface, shape)
            .then(tap).semantics { selected = on }.padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(it.icon, null, tint = if (on) Nb.accent else Nb.soft, modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            if (on && !editing) {
                ChipButton(LineIcons.Edit, str(R.string.rename), Nb.soft, onEdit)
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
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = str(R.string.name) })
            Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(1.dp).background(Nb.accent))
            Text(str(R.string.out_rename_empty), fontSize = 10.sp, lineHeight = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                ChipButton(LineIcons.Close, str(R.string.cancel), Nb.soft) { onRename(null) }
                Spacer(Modifier.size(4.dp))
                ChipButton(LineIcons.Check, str(R.string.save), Nb.accent) { onRename(text.text) }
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
    Text(str(R.string.out_android_volume, Math.round(player.androidVolume * 100)), fontSize = 12.sp, color = Nb.soft)
}

// ---------------------------------------------------------------- hoja de Sonido (`SH.sound`, D-153 y D-125)

/**
 * La hoja «Sonido»: el nivel de la ruta con lo que se puede hacer, dónde suena, el volumen de esa salida y el ecualizador y
 * el crossfeed. Se abre desde el chip y el botón Sound de Reproduciendo y desde el minirreproductor. Se queda abierta al
 * elegir salida; lo que suena sigue en el mismo punto.
 */
@Composable
internal fun SoundSheet(player: Player, onSettings: () -> Unit, onSignalPath: () -> Unit, onEqualizer: () -> Unit) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    val sheets = LocalSheets.current
    val before = remember { player.message }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        SheetTitle(str(R.string.sound))
        TextLink(str(R.string.sound_all_settings), onSettings, color = Nb.muted)
    }
    val path = player.path.takeIf { player.current != null }
    if (path?.level != null) SoundLevel(player, path, path.level, onSignalPath)
    // Un aviso que llega con la hoja abierta (p. ej. no se pudo conectar a un equipo) quedaría tapado: se dice aquí.
    player.message?.takeIf { it != before }?.let { SheetNotice(it) }
    SoundOutputs(player)
    NetworkState(player)
    SoundVolume(player)
    Box(Modifier.fillMaxWidth().height(1.dp).background(Nb.line))
    val dsp = player.dsp
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = str(R.string.sound_open_equalizer), onClick = onEqualizer),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(LineIcons.Eq, null, tint = Nb.ink, modifier = Modifier.size(20.dp))
        val balance = if (dsp.balance != 0.0) " · " + str(R.string.eq_balance_x, Player.balanceText(dsp.balance).lowercase()) else ""
        OptionText(str(R.string.equalizer), Eq.label(dsp.preset.name) + balance, Modifier.weight(1f))
        SheetToggle(dsp.eqOn, { player.updateDsp(dsp.copy(eqOn = it)) }, Modifier, str(R.string.equalizer))
    }
    // Apagado muestra la intensidad que se pondrá al encenderlo.
    val set = { on: Boolean -> player.updateDsp(dsp.copy(crossfeed = if (on) CROSSFEED_ON else 0)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value = dsp.crossfeed > 0, role = Role.Switch, onValueChange = set),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(LineIcons.Volume, null, tint = Nb.ink, modifier = Modifier.size(20.dp))
        OptionText(str(R.string.crossfeed), Eq.CROSSFEED.getOrElse(if (dsp.crossfeed > 0) dsp.crossfeed else CROSSFEED_ON) { "" }, Modifier.weight(1f))
        SheetToggle(dsp.crossfeed > 0, set, Modifier.clearAndSetSemantics { }, null)
    }
}

/** La intensidad de crossfeed que pone el interruptor de la hoja («Medium»). */
private const val CROSSFEED_ON = 2

/** Título y explicación de una fila de hoja (`.opt .tx`). */
@Composable
private fun OptionText(title: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = NbType.optionTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(detail, style = NbType.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** El interruptor dentro de una fila: ocupa los 44 del CSS (su área táctil de 48 sobresale). */
@Composable
private fun SheetToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier, label: String?) {
    Box(Modifier.width(44.dp).height(48.dp), contentAlignment = Alignment.Center) {
        Toggle(checked, onChange, modifier.requiredSize(48.dp), label = label)
    }
}

/**
 * El aviso del nivel. Con un DAC USB y algo que cambia la señal ofrece «Make it bit-perfect»; si la salida altera el
 * sonido y hay un DAC conectado sin usar, «Choose another output»; si no, «Path ›».
 */
@Composable
private fun SoundLevel(player: Player, path: Player.Path, level: Player.Level, onSignalPath: () -> Unit) {
    val sheets = LocalSheets.current
    val tone = soundTone(level, path.stages)
    val summary = soundSummary(player, path)
    val changes = bitPerfectChanges(player)
    val dac = player.localOutputs.firstOrNull {
        it.kind == Player.LocalKind.USB && it.connected && (player.target != null || it.key != player.localKey)
    }
    val (fg, _) = toneColors(tone)
    when {
        changes.isNotEmpty() -> LevelBanner(tone, level.label, summary, onClick = onSignalPath) {
            BannerButton(str(R.string.bp_title), fg) { applyBitPerfect(player, sheets) }
            // Qué hará, que se puede deshacer y la advertencia del volumen, siempre a la vista.
            Text(bitPerfectText(changes) + " " + str(R.string.bp_volume_note), style = NbType.secondary, color = fg)
        }
        tone == SoundTone.BAD && dac != null -> LevelBanner(tone, level.label, summary, onClick = onSignalPath) {
            BannerButton(str(R.string.sound_choose_output), fg) { switchTo(player, sheets, dac.key) }
        }
        else -> LevelBanner(tone, level.label, summary, end = str(R.string.sound_path_link), onClick = onSignalPath)
    }
}

/** «Choose another output»: pasa al DAC conectado, con «Deshacer» para volver a donde sonaba. */
private fun switchTo(player: Player, sheets: Sheets, key: String) {
    if (player.connecting != null) return
    val remote = player.target
    val local = player.localKey
    player.selectLocal(key)
    val name = player.localOutputs.firstOrNull { it.key == key }?.let { player.nameOf(it) }.orEmpty()
    sheets.snack = Snack(str(R.string.sound_switched, name)) {
        if (remote != null) player.selectTarget(remote) else player.selectLocal(local)
    }
}

/** El botón dentro de un aviso (`.btn` con el color del aviso y el texto del color de la hoja). */
@Composable
private fun BannerButton(text: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).background(color, shape).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(text, style = NbType.button, color = Nb.sheet, textAlign = TextAlign.Center)
    }
}

/** Un aviso del reproductor dentro de la hoja. */
@Composable
private fun SheetNotice(text: String) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape).padding(horizontal = 12.dp, vertical = 10.dp)
        .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LineIcons.Info, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        Text(text, style = NbType.chip.copy(fontWeight = FontWeight.Normal), color = Nb.ink, modifier = Modifier.weight(1f))
    }
}

/** Las salidas en una sola lista con círculo (`.opt[role=radio]`): el DAC solo si está conectado, y los equipos de la red. */
@Composable
private fun SoundOutputs(player: Player) {
    val sheets = LocalSheets.current
    Column(Modifier.fillMaxWidth()) {
        sectionsOf(player).forEach { sec ->
            sec.items.forEach items@{ i ->
                val local = player.localOutputs.firstOrNull { it.key == i.key }
                val net = sec.id == "net"
                if (sec.id == "usb" && local?.connected != true) return@items
                val detail = when {
                    net || local?.connected == false -> i.detail
                    local?.kind == Player.LocalKind.USB -> if (i.live) "${local.kind.label} · ${player.output.label}" else local.kind.label
                    local?.kind == Player.LocalKind.SPEAKER -> str(R.string.sound_built_in)
                    local?.kind == Player.LocalKind.BLUETOOTH -> listOfNotNull(local.kind.label,
                        player.btPlaying?.takeIf { i.live }?.let { c ->
                            listOfNotNull(c.name, BtCodecs.ldacName(c.specific1).takeIf { c.type == BtCodecs.LDAC }).joinToString(" ")
                        }).joinToString(" · ")
                    else -> local?.kind?.label ?: i.detail
                }
                val icon = if (local?.kind == Player.LocalKind.SPEAKER) LineIcons.Volume else i.icon
                SoundOutput(icon, i.name, detail, on = i.live, busy = net && player.connecting?.id == i.key) {
                    if (i.live || player.connecting != null) return@SoundOutput
                    if (net) {
                        remoteList(player).firstOrNull { it.id == i.key }?.let(player::selectTarget)
                        sheets.snack = null   // el círculo de «conectando» ya lo dice
                    } else {
                        player.selectLocal(i.key)
                        sheets.snack = if (player.playing && !player.paused) Snack(str(R.string.sound_playing_on, i.name)) else null
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundOutput(icon: ImageVector, name: String, detail: String, on: Boolean, busy: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clickable(role = Role.RadioButton, onClickLabel = str(R.string.play_on_x, name), onClick = onClick).semantics { selected = on },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = Nb.ink, modifier = Modifier.size(20.dp))
        OptionText(name, detail, Modifier.weight(1f))
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Nb.ink, strokeWidth = 2.dp)
        else Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) Nb.ink else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(11.dp).background(Nb.ink, CircleShape).semantics { contentDescription = str(R.string.selected) })
        }
    }
}

/**
 * Lo que pasa con la búsqueda en la red cuando no hay equipos a la vista o algo falló, con «Buscar de nuevo». Con equipos
 * en la lista no ocupa lugar: se vuelve a buscar al abrir la hoja y desde «All sound settings».
 */
@Composable
private fun NetworkState(player: Player) {
    val r = player.remotes
    if (r.devices.isNotEmpty() && r.note == null) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (r.searching) CircularProgressIndicator(Modifier.size(18.dp), color = Nb.muted, strokeWidth = 2.dp)
        else Icon(LineIcons.Cast, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        Text(if (r.searching) str(R.string.out_searching) else r.note ?: str(R.string.out_none_found), style = NbType.sub,
            modifier = Modifier.weight(1f))
        if (!r.searching) TextLink(str(R.string.out_search_again), { r.refresh() }, color = Nb.ink)
    }
}

/**
 * El volumen de donde suena: deslizador para Android, el volumen digital de Nimbeat o el equipo de la red; con el volumen en
 * el DAC, solo el aviso de que se maneja ahí. Sin saberlo todavía (nada sonando en un DAC), nada.
 */
@Composable
private fun SoundVolume(player: Player) {
    val control = player.volumeControl
    val usb = player.target == null && player.localOutputs.any { it.key == player.localKey && it.kind == Player.LocalKind.USB }
    when {
        player.target != null -> if (control == Player.VolumeControl.REMOTE) VolumeRow(player.remoteVolume, { player.setVolume(it) }, { player.commitVolume() })
        !usb || control == Player.VolumeControl.ANDROID -> {
            LaunchedEffect(player.localKey) { player.readAndroidVolume() }
            VolumeRow(player.androidVolume, { player.changeAndroidVolume(it) }, {})
        }
        control == Player.VolumeControl.HARDWARE -> VolumeNote(str(R.string.sound_volume_note, liveOutput(player).first), Nb.muted)
        control == Player.VolumeControl.SOFTWARE -> Column {
            VolumeRow(player.exclusiveVolume, { player.setVolume(it) }, { player.commitVolume() })
            Text(player.volumeText(), style = NbType.secondary)
        }
        control == Player.VolumeControl.FIXED -> VolumeNote(player.volumeText(), Nb.warn)
    }
}

@Composable
private fun VolumeNote(text: String, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LineIcons.Volume, null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, style = NbType.sub, color = color)
    }
}

/** El deslizador de volumen (`input[type=range]`): pista de 8 y perilla de 16 en tinta, en una fila de 44. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeRow(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val label = str(R.string.volume)
    val ink = Nb.ink
    val track = Nb.line
    val edge = Nb.muted
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LineIcons.Volume, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone,
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
            thumb = { Box(Modifier.size(16.dp).background(ink, CircleShape)) },
            track = { state ->
                // La pista llega hasta los bordes: la de Material deja media perilla a cada lado.
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    val side = 8.dp.toPx()
                    val full = size.width + side * 2
                    val at = state.value.coerceIn(0f, 1f)
                    val round = CornerRadius(size.height / 2)
                    drawRoundRect(track, Offset(-side, 0f), Size(full, size.height), round)
                    drawRoundRect(edge.copy(alpha = .45f), Offset(-side, 0f), Size(full, size.height), round, style = Stroke(1.dp.toPx()))
                    drawRoundRect(ink, Offset(-side, 0f), Size(side + size.width * at, size.height), round)
                }
            },
        )
    }
}

internal fun explainOutput(o: Player.Output) = when (o) {
    Player.Output.AUTO -> str(R.string.out_explain_auto)
    Player.Output.EXCLUSIVE -> str(R.string.out_explain_exclusive)
    Player.Output.SHARED -> str(R.string.out_explain_shared)
    Player.Output.SYSTEM -> str(R.string.out_explain_system)
}

internal fun explainVolume() = str(R.string.out_explain_volume)
