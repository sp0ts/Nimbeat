package app.nimbeat.ui

import app.nimbeat.R

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import app.nimbeat.player.BtCodecs
import app.nimbeat.player.BtPlan
import app.nimbeat.player.BtProfile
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
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.SecondaryButton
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.Player
import app.nimbeat.remote.RemoteDevice
import androidx.compose.ui.draw.alpha

// ---------------------------------------------------------------- Sound & outputs (D-121, D-124, D-125, D-272)

/** Una salida en la cuadrícula: del teléfono (altavoz, con cable, Bluetooth, DAC) o de la red. */
private data class OutItem(val key: String, val name: String, val detail: String, val live: Boolean, val icon: ImageVector)

/** Las salidas de un tipo: se pliegan tocando su título (D-125). */
private data class OutSection(val id: String, val title: String, val items: List<OutItem>)

/** El grupo «En tu red» en [Player.foldedKinds]. */
internal const val NET_OUTPUTS = "net"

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
        OutSection("usb", Player.LocalKind.USB.label, local(Player.LocalKind.USB, LineIcons.Dac)),
        OutSection("bt", Player.LocalKind.BLUETOOTH.label, local(Player.LocalKind.BLUETOOTH, LineIcons.Bluetooth)),
        OutSection("wired", Player.LocalKind.WIRED.label, local(Player.LocalKind.WIRED, LineIcons.Volume)),
        OutSection("speaker", Player.LocalKind.SPEAKER.label, local(Player.LocalKind.SPEAKER, LineIcons.Phone)),
        OutSection(NET_OUTPUTS, str(R.string.out_network), net),
    )
}

/**
 * Sound & outputs (`V.setpage` de sound): las salidas por tipo, en cuadrícula (tocar una hace sonar ahí, igual que la hoja
 * de Sonido; mantenerla abre sus opciones), los ajustes de cada una y lo que procesa el sonido. Cada tipo se pliega tocando
 * su título y se recuerda (D-125). Con [unfold] (desde el buscador) ese tipo llega a la vista aunque esté plegado.
 */
@Composable
internal fun OutputsPage(player: Player, onBack: () -> Unit, onEqualizer: () -> Unit, onDac: () -> Unit, unfold: String? = null) {
    DisposableEffect(Unit) {
        player.remotes.watch()
        onDispose { player.remotes.unwatch() }
    }
    val sheets = LocalSheets.current
    var shown by rememberSaveable { mutableStateOf(unfold) }
    val headphones = player.localOutputs.filter { it.kind == Player.LocalKind.BLUETOOTH && it.connected }
    headphones.forEach { o -> LaunchedEffect(o.key) { player.refreshBt(o.key) } }
    fun options(key: String) = sheets.show { OutputSheet(player, key) { sheets.close(); onDac() } }
    SubPage(str(R.string.group_sound_outputs), onBack) {
        item {
            GroupLabel(str(R.string.outputs))
            Column(Modifier.selectableGroup()) {
                sectionsOf(player).forEach { sec ->
                    if (sec.items.isEmpty() && sec.id != NET_OUTPUTS) return@forEach
                    val saved = sec.id in player.foldedKinds
                    val folded = saved && shown != sec.id
                    KindHeader(sec.title, sec.items.size, folded) {
                        if (shown == sec.id) shown = null
                        if (saved == folded) player.toggleKind(sec.id)   // si solo estaba a la vista por el buscador, ya quedó plegado
                    }
                    if (!folded) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            sec.items.chunked(2).forEach { pair ->
                                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { i -> OutputCard(player, i, Modifier.weight(1f).fillMaxHeight(), { playOn(player, sheets, i) { options(i.key) } }, { options(i.key) }) }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        if (sec.id == NET_OUTPUTS) NetworkLine(player)
                    }
                }
            }
        }
        item {
            GlassGroup {
                player.localOutputs.filter { it.kind == Player.LocalKind.USB }.forEachIndexed { n, o ->
                    val current = o.connected && o.key == player.deviceKey
                    SettingRow(str(R.string.out_x_settings, player.nameOf(o)),
                        if (o.connected) dacSummary(player.profileOf(o.key)) else str(R.string.out_kind_off, o.kind.label), first = n == 0) {
                        if (current) onDac() else options(o.key)
                    }
                }
                val dacs = player.localOutputs.any { it.kind == Player.LocalKind.USB }
                headphones.forEachIndexed { n, o ->
                    val name = player.nameOf(o)
                    SettingRow(str(R.string.out_bt_codec), btNow(player, o)?.let { "$name · $it" } ?: str(R.string.sound_codec_choose, name),
                        first = !dacs && n == 0) { sheets.show { BtCodecSheet(player, o.key) } }
                }
                SettingRow(str(R.string.out_each), str(R.string.out_each_note), first = !dacs && headphones.isEmpty()) {
                    sheets.show {
                        SheetTitle(str(R.string.out_each))
                        Column {
                            sectionsOf(player).flatMap { it.items }.forEach { i ->
                                SheetOption(i.name, { options(i.key) }, i.icon, i.detail, trailing = LineIcons.Chevron)
                            }
                        }
                    }
                }
            }
        }
        item {
            val dsp = player.dsp
            GroupLabel(str(R.string.sound_processing))
            GlassGroup(Modifier.padding(top = 8.dp)) {
                SettingRow(str(R.string.equalizer), equalizerNow(dsp), first = true, onClick = onEqualizer)
                SettingSwitch(str(R.string.crossfeed), dsp.crossfeed > 0, { on -> player.updateDsp(dsp.copy(crossfeed = if (on) CROSSFEED_ON else 0)) },
                    note = str(R.string.sound_crossfeed_note), info = str(R.string.eq_crossfeed_body) + " " + str(R.string.sound_crossfeed_level))
                SettingRow(str(R.string.replaygain), player.rgMode.label) { sheets.show { ReplayGainSheet(player) } }
                val dac = player.dspIsDac()
                SettingSwitch(str(R.string.sound_dsd_native), !dsp.dsdProcessed, { on -> player.updateDsp(dsp.copy(dsdProcessed = !on)) },
                    note = str(if (dac) R.string.sound_dsd_native_note else R.string.sound_dsd_dac_only), enabled = dac,
                    info = str(R.string.eq_dsd_body) + "\n\n" + str(R.string.eq_dsd_native_note))
            }
        }
        item { Text(str(R.string.out_eq_body), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
    }
}

/** El título de un tipo de salida (`.glab`, a 8 de sus tarjetas): cuántas tiene y si está plegado; tocarlo lo cambia. */
@Composable
private fun KindHeader(title: String, count: Int, folded: Boolean, onToggle: () -> Unit) {
    val state = str(if (folded) R.string.folded else R.string.unfolded)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = str(if (folded) R.string.show_x else R.string.hide_x, title), onClick = onToggle)
            .semantics { heading(); stateDescription = state }.padding(end = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        GroupLabel(title, Modifier.weight(1f))
        if (count > 0) Text("$count", style = NbType.overline.tabular(), color = Nb.muted, modifier = Modifier.padding(end = 6.dp))
        Icon(if (folded) LineIcons.Down else LineIcons.Up, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
    }
}

/** «On · HD 650 (AutoEQ)», con el balance si no está al centro. */
private fun equalizerNow(dsp: Eq.Settings): String {
    val balance = if (dsp.balance != 0.0) " · " + str(R.string.eq_balance_x, Player.balanceText(dsp.balance).lowercase()) else ""
    return str(R.string.sound_equalizer_state, str(if (dsp.eqOn) R.string.state_on else R.string.state_off), Eq.label(dsp.preset.name)) + balance
}

/** Los ajustes guardados de un DAC en una línea: el volumen y el DSD solo cuentan en los modos que los usan. */
internal fun dacSummary(p: Player.Profile): String = listOfNotNull(
    p.output.label,
    if (p.output == Player.Output.EXCLUSIVE || p.output == Player.Output.AUTO) str(when (p.volumeMode) {
        Player.VolumeMode.AUTO -> R.string.out_vol_auto
        Player.VolumeMode.DAC -> R.string.out_vol_dac
        Player.VolumeMode.SOFTWARE -> R.string.out_vol_software
    }) else null,
    if (p.output != Player.Output.SYSTEM) str(when (p.dsdPref) {
        Player.DsdPref.AUTO -> R.string.out_dsd_auto
        Player.DsdPref.DOP -> R.string.out_dsd_dop
        Player.DsdPref.NATIVE -> R.string.out_dsd_native
    }) else null,
).joinToString(" · ")

/** Hace sonar en [i]. Una salida que no está conectada no puede: se abren sus opciones ([onOff]). */
private fun playOn(player: Player, sheets: Sheets, i: OutItem, onOff: () -> Unit) {
    val local = player.localOutputs.firstOrNull { it.key == i.key }
    when {
        local?.connected == false -> onOff()
        i.live || player.connecting != null -> Unit
        local == null -> {
            remoteList(player).firstOrNull { it.id == i.key }?.let(player::selectTarget)
            sheets.snack = null   // el círculo de «conectando» ya lo dice
        }
        else -> {
            player.selectLocal(i.key)
            sheets.snack = if (player.playing && !player.paused) Snack(str(R.string.sound_playing_on, i.name)) else null
        }
    }
}

/** Una salida de la cuadrícula (`.card.col`): ícono, nombre y tipo; donde suena, en `primary`. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OutputCard(player: Player, i: OutItem, modifier: Modifier, onClick: () -> Unit, onOptions: () -> Unit) {
    val local = player.localOutputs.firstOrNull { it.key == i.key }
    val remote = if (local == null) remoteList(player).firstOrNull { it.id == i.key } else null
    val kind = local?.kind?.label ?: remote?.kind?.label.orEmpty()
    val detail = when {
        i.live -> str(if (player.playing && !player.paused) R.string.out_kind_playing else R.string.out_kind_selected, kind)
        local?.connected == false -> str(R.string.out_kind_off, kind)
        else -> kind
    }
    val shape = RoundedCornerShape(22.dp)
    val fg = if (i.live) Nb.onPrimary else Nb.ink
    Column(
        modifier.clip(shape).background(if (i.live) Nb.primary else Nb.glass, shape).border(1.dp, if (i.live) Nb.primary else Nb.glassLine, shape)
            .combinedClickable(role = Role.RadioButton, onClickLabel = str(R.string.play_on_x, i.name),
                onLongClickLabel = str(R.string.out_open_options, i.name), onLongClick = onOptions, onClick = onClick)
            .semantics { selected = i.live }.padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(if (local?.kind == Player.LocalKind.SPEAKER) LineIcons.Volume else i.icon, null, tint = fg, modifier = Modifier.size(20.dp))
            if (player.connecting?.id == i.key) CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        }
        Text(i.name, style = NbType.rowTitle.copy(fontSize = 14.sp), color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(detail, style = NbType.secondary.copy(fontSize = 12.sp), color = fg.copy(alpha = .8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Las opciones de una salida: su nombre (el lápiz lo cambia; vacío vuelve al original), qué es, el volumen si suena ahí,
 * reproducir ahí y lo propio de su tipo. La abren mantener presionada su tarjeta y «Options for each output».
 */
@Composable
private fun OutputSheet(player: Player, opened: String, onDac: () -> Unit) {
    val key = player.outputKey(opened)
    val sheets = LocalSheets.current
    val local = player.localOutputs.firstOrNull { it.key == key }
    val remote = if (local == null) remoteList(player).firstOrNull { it.id == key } else null
    if (local == null && remote == null) {   // se olvidó, o el equipo dejó de estar en la red
        LaunchedEffect(Unit) { sheets.close() }
        return
    }
    val here = if (local != null) player.target == null && player.localKey == key else player.target?.id == key
    var editing by remember { mutableStateOf(false) }
    val name = local?.let(player::nameOf) ?: remote?.let(player::nameOf).orEmpty()
    if (editing) RenameField(name, onSave = { player.rename(key, it); editing = false }) { editing = false }
    else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SheetTitle(name)
            Text(local?.let { o -> if (here) str(if (player.playing && !player.paused) R.string.out_kind_playing else R.string.out_kind_selected, o.kind.label) else if (o.connected) o.kind.label else str(R.string.out_kind_off, o.kind.label) }
                ?: listOfNotNull(remote?.kind?.label, remote?.model).filter { it.isNotBlank() }.joinToString(" · "), style = NbType.sub)
        }
        IconButton44(LineIcons.Edit, str(R.string.rename), { editing = true }, plain = true)
    }
    if (local != null) SheetText(when {
        local.kind != Player.LocalKind.USB || key == player.deviceKey -> explainLocal(local.kind)
        local.connected -> str(R.string.out_stored_connected)
        else -> str(R.string.out_stored_disconnected)
    })
    if (here && player.connecting == null) {
        if (remote != null) player.remoteInfo?.let { SheetText(it) }
        SoundVolume(player)
    }
    if (local?.kind == Player.LocalKind.USB && !(local.connected && key == player.deviceKey)) StoredDac(player, key)
    Column {
        when {
            player.connecting?.id == key -> SheetOption(str(R.string.out_connecting), null, LineIcons.Cast)
            here && remote != null -> SheetOption(str(R.string.out_back_to_phone), { player.selectTarget(null); sheets.close() }, LineIcons.Phone)
            !here && local?.connected != false -> SheetOption(str(R.string.out_play_here), if (player.connecting != null) null else ({
                if (remote != null) player.selectTarget(remote) else player.selectLocal(key)
                sheets.close()
            }), LineIcons.Play2)
        }
        if (local != null) when (local.kind) {
            Player.LocalKind.USB -> {
                if (local.connected && key == player.deviceKey) SheetOption(str(R.string.out_x_settings, name), onDac, LineIcons.Dac, trailing = LineIcons.Chevron)
                if (!local.connected) SheetOption(str(R.string.out_forget), { player.forgetDac(key); sheets.close() }, LineIcons.Trash, danger = true)
            }
            Player.LocalKind.BLUETOOTH -> if (local.connected)
                SheetOption(str(R.string.out_bt_codec), { sheets.show { BtCodecSheet(player, key) } }, LineIcons.Bluetooth, btNow(player, local), trailing = LineIcons.Chevron)
            Player.LocalKind.WIRED -> if (player.quadDacPhone)
                SheetOption(str(R.string.quad_title), { sheets.show { QuadDacSheet(player) } }, LineIcons.Wrench, quadNow(player), trailing = LineIcons.Chevron)
            Player.LocalKind.SPEAKER -> Unit
        }
    }
    if (remote != null) {
        var pcm by remember { mutableStateOf(player.remoteAlwaysPcm(key)) }
        Text(str(R.string.out_format), style = NbType.optionTitle, color = Nb.ink)
        SheetText(str(R.string.out_format_body))
        Choices(listOf(Choice(str(R.string.out_format_original), str(R.string.out_converted_anyway)), Choice(str(R.string.out_format_pcm), str(R.string.out_from_next_song))),
            if (pcm) 1 else 0) { pcm = it == 1; player.setRemoteAlwaysPcm(key, pcm) }
        val how = str(R.string.out_how_it_plays)
        SheetOption(how, { sheets.show { InfoSheet(how, str(if (remote.kind == RemoteDevice.Kind.CAST) R.string.out_explain_cast else R.string.out_explain_dlna)) } },
            LineIcons.Info, trailing = LineIcons.Chevron)
    }
    if (editing) KeyboardSpace()
}

/** Un nombre como campo de texto, con el teclado abierto: el de una salida o, con [label] y [note], otro. */
@Composable
internal fun RenameField(
    name: String, label: String = str(R.string.name), note: String? = str(R.string.out_rename_empty), max: Int = 40,
    confirm: String = str(R.string.save), required: Boolean = false, placeholder: String? = null, onSave: (String) -> Unit, onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val ready = !required || text.text.isNotBlank()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().height(48.dp).background(Nb.glass, shape).border(1.dp, Nb.line, shape).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        if (placeholder != null && text.text.isEmpty()) Text(placeholder, style = NbType.optionTitle.copy(fontWeight = FontWeight.Normal), color = Nb.muted)
        BasicTextField(text, { v -> text = if (v.text.length <= max) v else v.copy(text = v.text.take(max)) }, singleLine = true,
            textStyle = NbType.optionTitle.copy(color = Nb.ink), cursorBrush = SolidColor(Nb.ink),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (ready) onSave(text.text) }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label })
    }
    if (note != null) SheetText(note)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(str(R.string.cancel), onCancel, Modifier.weight(1f))
        PrimaryButton(confirm, { onSave(text.text) }, Modifier.weight(1f).alpha(if (ready) 1f else 0.45f), enabled = ready)
    }
}

/** Un DAC que no es la salida actual (desconectado, u otra elegida): sus ajustes se aplican al usarlo. */
@Composable
private fun StoredDac(player: Player, key: String) {
    var p by remember { mutableStateOf(player.profileOf(key)) }
    fun set(n: Player.Profile) { p = n; player.editProfile(key, n) }
    Label(str(R.string.out_mode))
    Segmented(Player.Output.entries.map { it.short }, p.output.ordinal, { set(p.copy(output = Player.Output.entries[it])) })
    Label(str(R.string.out_exclusive_volume))
    Segmented(Player.VolumeMode.entries.map { it.label }, p.volumeMode.ordinal, { set(p.copy(volumeMode = Player.VolumeMode.entries[it])) })
    Label("DSD")
    Segmented(Player.DsdPref.entries.map { it.label }, p.dsdPref.ordinal, { set(p.copy(dsdPref = Player.DsdPref.entries[it])) })
    SheetText(str(R.string.out_saved_volume, Player.dbText(p.volume)))
}

/**
 * La página de un DAC USB (`V.dac`): el nivel de la ruta, el modo, el volumen, el DSD, el reloj si tiene más de uno, qué
 * significa cada cosa y olvidarlo. Es siempre la del DAC con el que se abrió: si se desconecta, o suena otra salida, quedan
 * sus ajustes guardados.
 */
@Composable
internal fun DacPage(player: Player, onBack: () -> Unit) {
    val sheets = LocalSheets.current
    val opened = rememberSaveable { player.deviceKey }
    val key = if (opened.startsWith("usb:")) opened else player.deviceKey   // sin DAC al abrirla: el que se conecte
    val dac = player.localOutputs.firstOrNull { it.key == key && it.kind == Player.LocalKind.USB }
    val place = str(R.string.group_sound_outputs)
    if (dac == null) {
        SubPage(str(R.string.kind_usb), onBack, subtitle = place, subtitleUnderHeader = true) {
            item { EmptyState(str(R.string.clock_no_dac), body = str(R.string.out_no_dac_body), icon = LineIcons.Dac) }
        }
        return
    }
    val name = player.nameOf(dac)
    // Los ajustes en uso son del reproductor; los de un DAC que no está en uso se guardan para cuando lo esté.
    val live = key == player.deviceKey
    val here = live && player.target == null
    var stored by remember(key, live) { mutableStateOf(player.profileOf(key)) }
    val p = if (live) Player.Profile(player.output, player.volumeMode, player.dsdPref, player.exclusiveVolume, player.reduceBits) else stored
    fun save(n: Player.Profile) { stored = n; player.editProfile(key, n) }
    val exclusiveNow = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val before = remember { player.message }
    SubPage(name, onBack, subtitle = place, subtitleUnderHeader = true) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DacState(player, connected = dac.connected, here = here, exclusiveNow = exclusiveNow)
                // Lo que avisa el reproductor al cambiar de modo (p. ej. que hay que reconectar el cable).
                if (here) listOfNotNull(player.message?.takeIf { it != before }, player.warning).distinct().forEach { Banner(it, icon = LineIcons.Info) }
                if (here) LoudBanner(player, before)
            }
        }
        item {
            DacOption(str(R.string.out_mode)) {
                OptionTabs(Player.Output.entries.map { it.label }, p.output.ordinal, { i ->
                    val o = Player.Output.entries[i]
                    if (live) player.selectOutput(o) else save(p.copy(output = o))
                }, short = Player.Output.entries.map { it.short }, enabled = !live || !player.busy)
                DacNote(str(when (p.output) {
                    Player.Output.AUTO -> R.string.dac_auto_note
                    Player.Output.EXCLUSIVE -> R.string.dac_exclusive_note
                    Player.Output.SHARED -> R.string.dac_shared_note
                    Player.Output.SYSTEM -> R.string.dac_system_note
                }))
                if (here) when {
                    p.output == Player.Output.AUTO -> DacNote(if (!player.autoExclusive) str(R.string.out_now_shared)
                        else player.dacName?.let { str(R.string.out_now_exclusive_named, it) } ?: str(R.string.out_now_exclusive))
                    // Con el DAC tomado, su nombre completo está en «¿Qué significa?».
                    p.output == Player.Output.EXCLUSIVE && player.dacName == null -> DacNote(str(R.string.out_dac_on_play))
                }
            }
        }
        val exclusive = p.output == Player.Output.EXCLUSIVE || p.output == Player.Output.AUTO
        if (exclusive || here) item {
            DacOption(str(R.string.volume)) {
                if (exclusive) {
                    OptionTabs(Player.VolumeMode.entries.map { it.label }, p.volumeMode.ordinal, { i ->
                        val m = Player.VolumeMode.entries[i]
                        if (live) player.selectVolumeMode(m) else save(p.copy(volumeMode = m))
                    }, enabled = !live || !player.busy)
                    DacNote(str(when (p.volumeMode) {
                        Player.VolumeMode.AUTO -> R.string.dac_vol_auto_note
                        Player.VolumeMode.DAC -> R.string.dac_vol_dac_note
                        Player.VolumeMode.SOFTWARE -> R.string.dac_vol_software_note
                    }))
                }
                if (here) DacVolume(player) else DacNote(str(R.string.out_saved_volume, Player.dbText(p.volume)))
            }
        }
        if (p.output != Player.Output.SYSTEM) item {
            val locked = live && player.playing
            DacOption("DSD") {
                OptionTabs(Player.DsdPref.entries.map { it.label }, p.dsdPref.ordinal, { i ->
                    val d = Player.DsdPref.entries[i]
                    if (live) player.setDsdPreference(d) else save(p.copy(dsdPref = d))
                }, enabled = !locked)
                DacNote(str(when (p.dsdPref) {
                    Player.DsdPref.AUTO -> R.string.dac_dsd_auto_note
                    Player.DsdPref.DOP -> R.string.dac_dsd_dop_note
                    Player.DsdPref.NATIVE -> R.string.dac_dsd_native_note
                }))
                if (locked) DacNote(str(R.string.out_change_when_stopped))
            }
        }
        if (exclusive) item {
            val locked = live && player.playing
            GlassGroup {
                SettingSwitch(str(R.string.dac_reduce_bits), p.reduceBits, { on -> if (live) player.changeReduceBits(on) else save(p.copy(reduceBits = on)) },
                    note = str(if (locked) R.string.out_change_when_stopped else R.string.dac_reduce_bits_note), first = true, enabled = !locked,
                    info = str(R.string.dac_reduce_bits_body))
            }
        }
        if (here && exclusiveNow && player.dacClocks.size > 1) item {
            val options = listOf(-1) + player.dacClocks
            DacOption(str(R.string.out_clock)) {
                OptionTabs(options.map { if (it < 0) str(R.string.automatic) else "$it" }, options.indexOf(player.clockChoice).coerceAtLeast(0),
                    { player.selectClock(options[it]) }, enabled = !player.busy)
                DacNote(str(R.string.out_clock_body))
            }
        }
        item {
            GlassGroup {
                ActionRow(str(R.string.what_does_it_mean), { sheets.show { DacHelp(player.dacName.takeIf { here && exclusiveNow }) } }, first = true, chevron = true)
                // El que está en uso no se puede olvidar: la fila lo dice en vez de no hacer nada.
                val forget = str(R.string.out_forget_dac)
                ActionRow(forget, {
                    sheets.show {
                        if (live) InfoSheet(forget, str(R.string.out_forget_connected))
                        else ConfirmSheet(str(R.string.out_forget_ask, name), str(R.string.out_forget_body), str(R.string.out_forget)) {
                            player.forgetDac(key); onBack()
                        }
                    }
                }, note = if (live) str(R.string.out_forget_unplug) else null, danger = true)
            }
        }
    }
}

/** Cómo está el DAC ahora (`.banner`): el nivel de la ruta de lo que suena, o que no está en uso. */
@Composable
private fun DacState(player: Player, connected: Boolean, here: Boolean, exclusiveNow: Boolean) {
    if (!connected) return LevelBanner(SoundTone.WARN, str(R.string.out_not_connected), str(R.string.out_applies_on_connect))
    if (!here) return LevelBanner(SoundTone.WARN, str(R.string.out_not_in_use), str(R.string.out_applies_on_choose))
    val path = player.path.takeIf { player.current != null }
    val level = path?.level ?: return LevelBanner(SoundTone.OK, str(R.string.out_connected), str(R.string.out_nothing_here))
    val mode = str(when {
        player.output == Player.Output.SYSTEM -> R.string.dac_mode_system
        exclusiveNow -> R.string.dac_mode_exclusive
        else -> R.string.dac_mode_shared
    })
    val volume = when (player.volumeControl) {
        Player.VolumeControl.HARDWARE -> R.string.dac_volume_dac
        Player.VolumeControl.SOFTWARE -> R.string.dac_volume_nimbeat
        Player.VolumeControl.FIXED -> R.string.dac_volume_fixed
        Player.VolumeControl.ANDROID -> R.string.dac_volume_android
        else -> null
    }
    val tone = soundTone(level, path.stages)
    // Si algo cambia el sonido o el DAC no respondió bien, también el motivo que da el motor.
    val why = path.note?.takeIf { tone != SoundTone.OK }?.trim()
    LevelBanner(tone, level.label, listOfNotNull((if (volume == null) mode else "$mode, ${str(volume)}") + ".", why).joinToString(" "))
}

/** Un ajuste del DAC: su rótulo, las opciones y, a 6, sus explicaciones. */
@Composable
private fun DacOption(title: String, content: @Composable () -> Unit) {
    Column {
        GroupLabel(title)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun DacNote(text: String, color: Color = Nb.muted) = Text(text, style = NbType.sub, color = color, modifier = Modifier.padding(horizontal = 6.dp))

/** El volumen de este DAC: en exclusivo el de Nimbeat (por USB o digital), si no el de Android; fijo, no se mueve. */
@Composable
private fun DacVolume(player: Player) {
    val control = player.volumeControl
    val fixed = player.volumeStuck
    Column(Modifier.padding(horizontal = 6.dp)) {
        VolumeRow(if (control == Player.VolumeControl.ANDROID) player.androidVolume else player.exclusiveVolume,
            { player.setVolume(it) }, { player.commitVolume() }, enabled = !fixed)
        Text(player.volumeText(), style = NbType.secondary, color = if (fixed) Nb.warn else Nb.muted)
    }
}

/** Qué hace cada modo, el volumen en exclusivo y el DSD, en palabras simples. [held]: el DAC que Nimbeat tiene tomado. */
@Composable
private fun DacHelp(held: String?) {
    SheetTitle(str(R.string.what_does_it_mean))
    if (held != null) SheetText(str(R.string.out_exclusive_dac, held))
    @Composable fun section(title: String, body: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.semantics { heading() })
        SheetText(body)
    }
    Player.Output.entries.forEach { section(it.label, explainOutput(it)) }
    section(str(R.string.out_exclusive_volume), explainVolume())
    section("DSD", str(R.string.out_dsd_body) + "\n\n" + str(R.string.out_dsd_explain))
}

/** Los equipos encontrados, más el que suena aunque ya no responda a la búsqueda. */
private fun remoteList(player: Player): List<RemoteDevice> {
    val list = player.remotes.devices.toMutableList()
    player.target?.let { t -> if (list.none { it.id == t.id }) list.add(0, t) }
    return list
}

/** Cómo va la búsqueda en la red, bajo la cuadrícula, y «Buscar de nuevo». */
@Composable
private fun NetworkLine(player: Player) {
    val r = player.remotes
    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (r.searching) CircularProgressIndicator(Modifier.size(14.dp), color = Nb.muted, strokeWidth = 2.dp)
        Text(when {
            r.searching -> str(R.string.out_searching)
            r.note != null -> r.note!!
            r.devices.isEmpty() -> str(R.string.out_none_found)
            else -> qty(R.plurals.out_devices_found, r.devices.size)
        }, style = NbType.sub, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        TextLink(str(R.string.out_search_again), { r.refresh() }, enabled = !r.searching)
    }
}

/** En una línea: con qué códec van estos audífonos o, si no se puede saber, qué falta. null si todavía no se leyó. */
private fun btNow(player: Player, o: Player.LocalOutput): String? = when {
    !player.btAllowed() -> str(R.string.bt_row_permission)
    o.leAudio -> "LE Audio"
    else -> player.btStatus[o.key]?.current?.text
        ?: str(R.string.bt_row_authorize).takeIf { player.btError[o.key] != null && player.bt.needsAuthorization && player.btAddress(o.key)?.let(player.bt::isAuthorized) == false }
}

/**
 * El códec Bluetooth de unos audífonos y su perfil (D-139), o qué falta para verlo (D-345). [opened] es la clave con que se abrió: al
 * dar el permiso Android dice su dirección, y la clave cambia.
 */
@Composable
private fun BtCodecSheet(player: Player, opened: String) {
    val key = player.outputKey(opened)
    val o = player.localOutputs.firstOrNull { it.key == key && it.connected }
    val ask = rememberAsk(Manifest.permission.BLUETOOTH_CONNECT) { player.permissionsChanged() }
    SheetTitle(str(R.string.out_bt_codec))
    if (o != null) Text(player.nameOf(o), style = NbType.sub.copy(fontWeight = FontWeight.Bold, color = Nb.ink))
    when {
        o == null -> SheetText(str(R.string.bt_off))
        !player.btAllowed() -> {
            SheetText(str(R.string.out_bt_permission))
            if (ask.blocked) SheetText(str(R.string.perm_blocked))
            TextLink(str(if (ask.blocked) R.string.perm_open else R.string.allow), ask.request)
        }
        o.leAudio -> SheetText(str(R.string.bt_le_body))
        player.btAddress(key) == null -> SheetText(str(R.string.bt_no_address_body))
        else -> BtCodecOptions(player, key, player.btAddress(key)!!)
    }
}

@Composable
private fun BtCodecOptions(player: Player, key: String, address: String) {
    var tick by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var applied by remember { mutableStateOf(false) }   // el resultado se cuenta solo a quien cambió algo aquí
    val association = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { tick++ }
    LaunchedEffect(key, tick) { player.refreshBt(key) }
    val status = player.btStatus[key]
    val p = player.btProfileOf(key)
    val authorized = remember(key, tick) { !player.bt.needsAuthorization || player.bt.isAuthorized(address) }
    fun set(n: BtProfile) { applied = true; player.setBtProfile(key, n) }
    // Cómo terminó: también en el aviso de abajo, porque en un teléfono chico el final de la hoja queda fuera de la vista.
    val said = player.btSaid[key].takeIf { applied }
    val sheets = LocalSheets.current
    LaunchedEffect(said) { if (said != null && said != str(R.string.bt_applying)) sheets.snack = Snack(said) }
    SheetText(str(R.string.out_bt_codec_body))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status != null) {
            Text(str(R.string.out_now_x, status.current.text), style = NbType.optionTitle, color = Nb.ink)
            val pick = status.current.type == BtCodecs.LDAC && status.current.quality == 0L && p.ldac == 0L && p.mode != BtProfile.Mode.SYSTEM
            status.current.silence?.let { SheetText("$it." + if (pick) " " + str(R.string.bt_quality_pick) else "") }
            val able = status.selectable.distinctBy { it.type }
            if (p.mode == BtProfile.Mode.SYSTEM && able.isNotEmpty()) SheetText(str(R.string.bt_supports, able.joinToString(", ") { c ->
                c.rateList.maxOrNull()?.let { str(R.string.bt_supports_up_to, c.name, Player.khz(it)) } ?: c.name
            }))
        } else if (authorized) Text(str(R.string.out_codec_unreadable) + (player.btError[key]?.let { ": $it" } ?: ""), style = NbType.optionTitle, color = Nb.muted)
        if (!authorized) {
            SheetText(str(R.string.out_bt_authorize_note))
            TextLink(str(R.string.out_bt_authorize), {
                if (Build.VERSION.SDK_INT >= 33) player.bt.authorize(address,
                    { sender -> association.launch(IntentSenderRequest.Builder(sender).build()) },
                    { ok, why -> problem = if (ok) null else str(R.string.out_not_authorized) + (why?.let { ": $it" } ?: ""); tick++ })
            })
        }
        Segmented(BtProfile.Mode.entries.map { it.label }, p.mode.ordinal, { set(p.copy(mode = BtProfile.Mode.entries[it])) })
        SheetText(p.mode.hint)
        if (p.mode != BtProfile.Mode.SYSTEM && status != null) {
            val codecs = status.selectable.filter { BtPlan.askable(it.type) }.distinctBy { it.type }
            val cap = BtPlan.cap(status, p)
            val type = cap?.type ?: status.current.type
            if (codecs.size > 1) {
                Label(str(R.string.out_codec))
                Segmented(codecs.map { it.name }, codecs.indexOfFirst { it.type == type }, { set(p.copy(codec = codecs[it].type, rate = 0, bits = 0)) })
            }
            // Los kbps dependen de la frecuencia; según la canción varía, así que se ven los nominales y la nota dice los otros.
            val rate = if (p.mode == BtProfile.Mode.FIXED && cap != null) BtPlan.rates(status, p, cap).first() else 0
            if (p.mode == BtProfile.Mode.FIXED && cap != null) {
                val rates = cap.rateList.filter { it >= 44_100 }
                if (rates.size > 1) {
                    Label(str(R.string.out_rate))
                    Segmented(rates.map { khzShort(it) }, rates.indexOf(rate), { set(p.copy(rate = rates[it])) })
                }
                val bits = cap.bitList
                if (bits.size > 1) {
                    Label("Bits")
                    Segmented(bits.map { "$it" }, bits.indexOf(p.bits.takeIf { it in bits } ?: BtCodecs.bestBits(cap)), { set(p.copy(bits = bits[it])) })
                }
            }
            if (type == BtCodecs.LDAC) {
                Label(str(R.string.out_ldac_quality))
                // Sin saber la calidad no se marca ninguna: marcarla haría creer que ya se pidió (D-346).
                val qualities = BtCodecs.LDAC_QUALITIES.toList()
                Segmented(qualities.map { BtCodecs.ldacKbps(it, rate)?.toString() ?: str(R.string.bt_adaptive) },
                    qualities.indexOf(p.ldac.takeIf { it != 0L } ?: status.current.quality), { set(p.copy(ldac = qualities[it])) })
                if (p.mode == BtProfile.Mode.FOLLOW) SheetText(str(R.string.bt_ldac_441))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (p.mode != BtProfile.Mode.SYSTEM) TextLink(str(R.string.out_apply_now), { applied = true; problem = null; sheets.snack = null; player.applyBtNow(key) })
            TextLink(str(R.string.out_read_again), { tick++ })
        }
        (problem ?: said ?: player.btNote.takeIf { player.localKey == key })?.let { Text(it, style = NbType.sub, color = Nb.ink) }
        if (p.mode == BtProfile.Mode.FOLLOW) SheetText(str(R.string.out_bt_follow_note))
    }
}

@Composable
private fun Label(text: String) = Text(text, style = NbType.chip, color = Nb.ink, modifier = Modifier.padding(top = 4.dp))

private fun khzShort(hz: Int) = if (hz % 1000 == 0) "${hz / 1000}" else String.format(UiText.locale, "%.1f", hz / 1000.0)

/** La fila del Quad DAC de LG en Advanced (D-138): en otros teléfonos dice que no está. */
@Composable
internal fun QuadDacRow(player: Player) {
    val sheets = LocalSheets.current
    SettingRow(str(R.string.quad_title), if (player.quadDacPhone) quadNow(player) else str(R.string.quad_missing), enabled = player.quadDacPhone) {
        sheets.show { QuadDacSheet(player) }
    }
}

private fun quadNow(player: Player) = str(when {
    !player.quadDirect -> R.string.state_off
    player.directNow -> R.string.quad_live
    player.directNote != null -> R.string.quad_unavailable
    else -> R.string.quad_on
})

/** La salida directa al Quad DAC de LG con audífonos con cable (D-138). */
@Composable
private fun QuadDacSheet(player: Player) {
    val context = LocalContext.current
    SheetTitle(str(R.string.quad_title))
    SheetText(str(R.string.out_quad_body))
    SettingSwitch(str(R.string.out_quad_use), player.quadDirect, player::changeQuadDirect, note = str(R.string.out_quad_use_hint), first = true)
    player.directNote?.let { Text(it, style = NbType.sub, color = Nb.warn) }
    if (player.quadDirect) SheetText(str(R.string.out_quad_note))
    SheetOption(str(R.string.out_quad_settings), { app.nimbeat.player.openLgHifiSettings(context) }, LineIcons.Wrench, trailing = LineIcons.Chevron)
}

private fun explainLocal(kind: Player.LocalKind) = when (kind) {
    Player.LocalKind.SPEAKER -> str(R.string.out_explain_speaker)
    Player.LocalKind.WIRED -> str(R.string.out_explain_wired)
    Player.LocalKind.BLUETOOTH -> str(R.string.out_explain_bt)
    Player.LocalKind.USB -> str(R.string.out_explain_usb)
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
    LoudBanner(player, before)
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

/** Las opciones de una canción que sonaría al máximo (D-340). Si el aviso ya estaba al abrir la página ([before]), se repite aquí. */
@Composable
private fun LoudBanner(player: Player, before: String?) {
    if (player.loudAsk == null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        player.message?.takeIf { it == before }?.let { Banner(it, icon = LineIcons.Info) }
        LoudChoice(player) { label, main, onClick -> BannerButton(label, if (main) Nb.ink else Nb.muted, onClick) }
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
                        player.btPlaying?.takeIf { i.live }?.brief).joinToString(" · ")
                    else -> local?.kind?.label ?: i.detail
                }
                val icon = if (local?.kind == Player.LocalKind.SPEAKER) LineIcons.Volume else i.icon
                SoundOutput(icon, i.name, detail, on = i.live, busy = net && player.connecting?.id == i.key) {
                    playOn(player, sheets, i) {}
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
        control == Player.VolumeControl.SOFTWARE || control == Player.VolumeControl.FIXED && !player.volumeStuck -> Column {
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

/** El deslizador de volumen, con su ícono, en una fila de 44. */
@Composable
private fun VolumeRow(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LineIcons.Volume, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        RangeSlider(value, onChange, str(R.string.volume), Modifier.weight(1f), onDone = onDone, enabled = enabled)
    }
}

/** Un deslizador (`input[type=range]`): pista de 8 y perilla de 16 en tinta. Con [center], se llena desde la mitad. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangeSlider(
    value: Float, onChange: (Float) -> Unit, label: String, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f,
    onDone: () -> Unit = {}, enabled: Boolean = true, center: Boolean = false, valueText: String? = null,
) {
    val ink = if (enabled) Nb.ink else Nb.muted
    val track = Nb.line
    val edge = Nb.muted
    Slider(
        value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, enabled = enabled,
        modifier = modifier.semantics { contentDescription = label; if (valueText != null) stateDescription = valueText },
        thumb = { Box(Modifier.size(16.dp).background(ink, CircleShape)) },
        track = { state ->
            // La pista llega hasta los bordes: la de Material deja media perilla a cada lado.
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val side = 8.dp.toPx()
                val full = size.width + side * 2
                val at = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                val round = CornerRadius(size.height / 2)
                drawRoundRect(track, Offset(-side, 0f), Size(full, size.height), round)
                drawRoundRect(edge.copy(alpha = .45f), Offset(-side, 0f), Size(full, size.height), round, style = Stroke(1.dp.toPx()))
                if (center) {
                    val from = size.width / 2
                    val to = size.width * at
                    drawRect(ink, Offset(minOf(from, to), 0f), Size(kotlin.math.abs(to - from), size.height))
                } else drawRoundRect(ink, Offset(-side, 0f), Size(side + size.width * at, size.height), round)
            }
        },
    )
}

internal fun explainOutput(o: Player.Output) = when (o) {
    Player.Output.AUTO -> str(R.string.out_explain_auto)
    Player.Output.EXCLUSIVE -> str(R.string.out_explain_exclusive)
    Player.Output.SHARED -> str(R.string.out_explain_shared)
    Player.Output.SYSTEM -> str(R.string.out_explain_system)
}

internal fun explainVolume() = str(R.string.out_explain_volume)
