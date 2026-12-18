package app.nimbeat.ui

import app.nimbeat.R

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import app.nimbeat.BuildConfig
import app.nimbeat.player.Player

// ---------------------------------------------------------------- 02 Biblioteca (lo que vale para todas las fuentes, D-122)

@Composable
internal fun LibrarySettingsPage(library: app.nimbeat.library.Library, ui: UiSettings, onBack: () -> Unit, onSources: () -> Unit) {
    var merge by remember { mutableStateOf(library.mergeDuplicates) }
    val regrouping by library.regrouping.collectAsState()
    var clearAsk by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    val keepHistory by library.keepHistory.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val scan = (context as? app.nimbeat.NimbeatApp)?.mqaScan
    val st = scan?.state?.collectAsState()?.value
    val counts by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, st?.checked, st?.running) { value = library.analysisCounts() }
    var on by remember { mutableStateOf(scan?.enabled ?: false) }
    val mqaInfo = counts?.let { (found, left) -> str(R.string.lib_mqa_found, found) + when {
        st?.running == true -> str(R.string.lib_mqa_checking, left); left == 0 -> str(R.string.lib_mqa_all_checked)
        st?.waitingWifi == true -> str(R.string.lib_mqa_waiting_wifi, left); else -> str(R.string.lib_mqa_left, left)
    } } ?: str(R.string.lib_mqa_loading)
    SubPage(str(R.string.library_title), onBack) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.you_sources_title), leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Cloud) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "sources" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.artists_title), secondary = str(if (ui.artistsPerTrack) R.string.lib_artists_track else R.string.lib_artists_album),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "artists" })
                app.nimbeat.ui.components.GroupDivider()
                ArtistImageOptions(library, ui)
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.lib_on_open), secondary = str(if (ui.openLastLibrary) R.string.lib_last_used else R.string.lib_unified),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "open" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.lib_duplicates), secondary = str(if (merge) R.string.lib_merge else R.string.lib_show_all),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "dup" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.lib_history), secondary = str(R.string.lib_history_body),
                    trailing = { app.nimbeat.ui.components.Toggle(keepHistory, { library.setKeepHistory(it) }, label = str(R.string.history_keep)) },
                    onClick = { library.setKeepHistory(!keepHistory) })
            }
        }
        item {
            val clearLabel = if (clearAsk) str(R.string.confirm_delete) else str(R.string.lib_history_clear)
            Actions {
                TextAction(clearLabel, { if (clearAsk) { library.clearHistory(); clearAsk = false } else clearAsk = true }, color = Nb.danger)
                if (clearAsk) TextAction(str(R.string.no), { clearAsk = false })
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow("MQA", secondary = mqaInfo,
                    trailing = { app.nimbeat.ui.components.Toggle(on, { v -> on = v; scan?.enabled = v }, enabled = scan != null, label = str(R.string.lib_mqa_switch)) },
                    onClick = if (scan != null) ({ on = !on; scan.enabled = on }) else null)
                Text(str(R.string.lib_mqa_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
                Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnalysisTag(mqa = true); Text(str(R.string.lib_mqa_where), fontSize = 12.sp, color = Nb.soft)
                }
            }
        }
    }
    if (dialog.isNotEmpty()) androidx.compose.material3.AlertDialog(
        onDismissRequest = { dialog = "" }, containerColor = Nb.sheet,
        title = { Text(str(when (dialog) { "sources" -> R.string.you_sources_title; "artists" -> R.string.artists_title; "open" -> R.string.lib_on_open; "dup" -> R.string.lib_duplicates; else -> R.string.lib_artist_image }), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (dialog) {
                    "sources" -> {
                        Text(str(R.string.lib_settings_per_source), fontSize = 12.sp, color = Nb.soft)
                        Actions { TextAction(str(R.string.you_manage), { dialog = ""; onSources() }) }
                    }
                    "artists" -> {
                        Text(str(R.string.lib_artists_body), fontSize = 12.sp, color = Nb.soft)
                        Segmented(listOf(str(R.string.lib_artists_album), str(R.string.lib_artists_track)), if (ui.artistsPerTrack) 1 else 0, { ui.changeArtistsPerTrack(it == 1) })
                        OptionNote(if (ui.artistsPerTrack) str(R.string.lib_artists_track_note) else str(R.string.lib_artists_album_note))
                    }
                    "open" -> {
                        Text(str(R.string.lib_on_open_body), fontSize = 12.sp, color = Nb.soft)
                        Segmented(listOf(str(R.string.lib_unified), str(R.string.lib_last_used)), if (ui.openLastLibrary) 1 else 0, { ui.changeOpenLastLibrary(it == 1) })
                        OptionNote(str(R.string.lib_on_open_note))
                    }
                    "dup" -> {
                        Text(str(R.string.lib_duplicates_body), fontSize = 12.sp, color = Nb.soft)
                        Segmented(listOf(str(R.string.lib_merge), str(R.string.lib_show_all)), if (merge) 0 else 1, { merge = it == 0; library.mergeDuplicates = merge }, enabled = !regrouping)
                        OptionNote(if (merge) str(R.string.lib_merge_note) else str(R.string.lib_show_all_note))
                        if (regrouping) Text(str(R.string.lib_regrouping), fontSize = 12.sp, color = Nb.accent)
                    }
                    else -> ArtistImageSheet(library, ui)
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { dialog = "" }) { Text(str(R.string.got_it), color = Nb.accent) } },
    )
}

/** Imagen de los artistas (D-129): fila compacta y hoja con respaldo, búsqueda y clave. */
@Composable
private fun ArtistImageOptions(library: app.nimbeat.library.Library, ui: UiSettings) {
    var open by remember { mutableStateOf(false) }
    app.nimbeat.ui.components.ListRow(str(R.string.lib_artist_image), secondary = ui.artistFallback.label,
        trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { open = true })
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false }, containerColor = Nb.sheet,
        title = { Text(str(R.string.lib_artist_image), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ArtistImageSheet(library, ui) } },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text(str(R.string.got_it), color = Nb.accent) } },
    )
}

@Composable
private fun ArtistImageSheet(library: app.nimbeat.library.Library, ui: UiSettings) {
    val web by library.artistWeb.collectAsState()
    val st by library.artistImages.collectAsState()
    Text(str(R.string.lib_artist_image_body), fontSize = 12.sp, color = Nb.soft)
    val opts = ArtistFallback.entries
    Segmented(opts.map { it.label }, ui.artistFallback.ordinal, { ui.changeArtistFallback(opts[it]) })
    OptionNote(str(R.string.lib_fallback_prefix) + when (ui.artistFallback) {
        ArtistFallback.LAST -> str(R.string.lib_fallback_last); ArtistFallback.MOSAIC2 -> str(R.string.lib_fallback_mosaic2); ArtistFallback.MOSAIC4 -> str(R.string.lib_fallback_mosaic4)
    })
    SwitchLine(str(R.string.lib_search_online), str(R.string.lib_search_online_hint), web, { library.artistWebEnabled = it })
    if (web) {
        Text(when {
            st.running -> str(R.string.lib_art_running, thousands(st.done), thousands(st.total), thousands(st.found)) + (if (st.skipped > 0) str(R.string.lib_art_later, thousands(st.skipped)) else "")
            st.error != null -> str(R.string.lib_art_stopped, st.error ?: "")
            st.total > 0 -> str(R.string.lib_art_done, thousands(st.found), thousands(st.total - st.skipped)) + (if (st.skipped > 0) str(R.string.lib_art_skipped, thousands(st.skipped)) else "")
            else -> str(R.string.lib_art_up_to_date)
        }, fontSize = 12.sp, lineHeight = 17.sp, color = if (st.error != null) Nb.warn else Nb.soft)
        FanartKeyField(library)
        Actions {
            if (!st.running && (st.error != null || st.skipped > 0)) TextAction(str(R.string.lib_search_missing), { library.refreshArtistImages() })
            TextAction(str(R.string.lib_search_all_again), { library.refreshArtistImages(again = true) }, enabled = !st.running)
        }
    }
}

/** Clave personal de fanart.tv (opcional): mejores fotos. Se guarda cifrada en el teléfono. */
@Composable
private fun FanartKeyField(library: app.nimbeat.library.Library) {
    var saved by remember { mutableStateOf(library.fanartKey != null) }
    var text by remember { mutableStateOf("") }
    Text(str(R.string.lib_fanart_key), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    if (saved) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(str(R.string.lib_fanart_saved), fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
            TextAction(str(R.string.remove), { library.fanartKey = null; saved = false }, color = Nb.danger)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().height(44.dp).background(Nb.bg, RoundedCornerShape(12.dp)).border(1.dp, Nb.selected, RoundedCornerShape(12.dp))
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text(str(R.string.lib_fanart_hint), fontSize = 14.sp, color = Nb.muted)
                BasicTextField(text, { text = it.trim().take(64) }, singleLine = true, textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = Nb.text),
                    cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = str(R.string.lib_fanart_desc) })
            }
            TextAction(str(R.string.save), { library.fanartKey = text; text = ""; saved = true }, enabled = text.length >= 8)
        }
        OptionNote(str(R.string.lib_fanart_note))
    }
}

// ---------------------------------------------------------------- 04 Reproducción

private fun pauseLabels() = mapOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 0 to str(R.string.never))

@Composable
internal fun PlaybackPage(library: app.nimbeat.library.Library, player: Player, onBack: () -> Unit) {
    var dialog by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(library.preferQuality) }
    val modeText = when (player.rgMode) {
        Player.RgMode.OFF -> str(R.string.state_off_lower)
        Player.RgMode.TRACK -> str(R.string.pb_rg_track)
        Player.RgMode.ALBUM -> str(R.string.pb_rg_album)
        Player.RgMode.AUTO -> str(if (player.albumInOrder()) R.string.pb_rg_auto_album else R.string.pb_rg_auto_track)
    }
    val untagged = listOf(0.0, -3.0, -6.0, -9.0)
    val untaggedLabel = { v: Double -> if (v == 0.0) "0 dB" else "−${(-v).toInt()} dB" }
    val longLabel = { v: Int -> pauseLabels().getValue(v) }
    val copyLabel = { if (quality) str(R.string.pb_copy_best) else str(R.string.pb_copy_phone) }
    SubPage(str(R.string.playback_title), onBack) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.gapless), secondary = str(R.string.pb_gapless_body),
                    trailing = { app.nimbeat.ui.components.Toggle(true, {}, label = str(R.string.gapless)) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_copy), secondary = copyLabel(),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "copy" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.replaygain), secondary = modeText,
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "rg" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_rg_untagged), secondary = untaggedLabel(player.rgUntaggedDb),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "untagged" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_rg_avoid_clip), secondary = str(R.string.pb_rg_avoid_clip_hint),
                    trailing = { app.nimbeat.ui.components.Toggle(player.rgPreventClip, { player.changeReplayGain(preventClip = it) }, enabled = player.rgMode != Player.RgMode.OFF, label = str(R.string.pb_rg_avoid_clip)) },
                    onClick = if (player.rgMode != Player.RgMode.OFF) ({ player.changeReplayGain(preventClip = !player.rgPreventClip) }) else null)
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_other_apps),
                    secondary = if (player.pauseOnOtherApp) str(R.string.pb_pause_other) else str(R.string.pb_keep_playing),
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { dialog = "other" })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_resume_call),
                    trailing = { app.nimbeat.ui.components.Toggle(player.resumeAfterInterruption, player::changeResumeAfterInterruption, label = str(R.string.pb_resume_call)) },
                    onClick = { player.changeResumeAfterInterruption(!player.resumeAfterInterruption) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_pause_unplug),
                    trailing = { app.nimbeat.ui.components.Toggle(player.pauseOnDisconnect, player::changePauseOnDisconnect, label = str(R.string.pb_pause_unplug)) },
                    onClick = { player.changePauseOnDisconnect(!player.pauseOnDisconnect) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.pb_long_pause), secondary = str(R.string.pb_long_pause_body),
                    trailing = { Text(longLabel(player.longPauseMinutes), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text) },
                    onClick = { dialog = "long" })
            }
        }
    }
    if (dialog.isNotEmpty()) androidx.compose.material3.AlertDialog(
        onDismissRequest = { dialog = "" }, containerColor = Nb.sheet,
        title = { Text(str(when (dialog) { "copy" -> R.string.pb_copy; "rg" -> R.string.replaygain; "untagged" -> R.string.pb_rg_untagged; "other" -> R.string.pb_other_apps; else -> R.string.pb_long_pause }), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (dialog) {
                    "copy" -> {
                        Text(str(R.string.pb_copy_body), fontSize = 12.sp, color = Nb.soft)
                        app.nimbeat.ui.components.RadioRow(str(R.string.pb_copy_phone), !quality, { quality = false; library.preferQuality = false; dialog = "" })
                        app.nimbeat.ui.components.RadioRow(str(R.string.pb_copy_best), quality, { quality = true; library.preferQuality = true; dialog = "" })
                        OptionNote(if (quality) str(R.string.pb_copy_best_note) else str(R.string.pb_copy_phone_note))
                    }
                    "rg" -> {
                        Text(str(R.string.pb_rg_body), fontSize = 12.sp, color = Nb.soft)
                        Player.RgMode.entries.forEach { mode -> app.nimbeat.ui.components.RadioRow(mode.label, player.rgMode == mode, { player.changeReplayGain(mode = mode); dialog = "" }) }
                        OptionNote(modeText)
                    }
                    "untagged" -> {
                        Text(str(R.string.pb_rg_untagged), fontSize = 13.sp, color = Nb.soft)
                        untagged.forEach { v -> app.nimbeat.ui.components.RadioRow(untaggedLabel(v), player.rgUntaggedDb == v, { player.changeReplayGain(untaggedDb = v); dialog = "" }) }
                    }
                    "other" -> {
                        app.nimbeat.ui.components.RadioRow(str(R.string.pb_pause_other), player.pauseOnOtherApp, { player.changePauseOnOtherApp(true); dialog = "" })
                        app.nimbeat.ui.components.RadioRow(str(R.string.pb_keep_playing), !player.pauseOnOtherApp, { player.changePauseOnOtherApp(false); dialog = "" })
                        OptionNote(str(R.string.pb_pause_other_hint))
                    }
                    else -> {
                        Text(str(R.string.pb_long_pause_body), fontSize = 12.sp, color = Nb.soft)
                        Player.LONG_PAUSE_OPTIONS.forEach { v -> app.nimbeat.ui.components.RadioRow(longLabel(v), player.longPauseMinutes == v, { player.setLongPause(v); dialog = "" }) }
                        if (player.longPauseMinutes == 0) OptionNote(str(R.string.pb_long_pause_never))
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { dialog = "" }) { Text(str(R.string.got_it), color = Nb.accent) } },
    )
}


// ---------------------------------------------------------------- 05 Motor

@Composable
internal fun EnginePage(onBack: () -> Unit) {
    SubPage(str(R.string.engine_title), onBack) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.engine_resample), secondary = str(R.string.engine_resample_body),
                    trailing = { Text(str(R.string.automatic), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.engine_dsd_pcm), secondary = str(R.string.engine_dsd_pcm_body),
                    trailing = { Text(str(R.string.automatic), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.engine_digital_volume), secondary = str(R.string.engine_digital_volume_body),
                    trailing = { Text(str(R.string.automatic), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.engine_filter), secondary = str(R.string.engine_filter_body),
                    trailing = { PhaseTag(str(R.string.phase_5)) })
            }
        }
    }
}

// ---------------------------------------------------------------- Apariencia

/**
 * Idioma de la interfaz (E9, D-152): en Android 13 o superior, el idioma por app del sistema (Sistema, English,
 * Español); Android lo guarda y reabre la pantalla. En versiones anteriores, Nimbeat sigue el idioma del teléfono.
 */
@Composable
private fun LanguageOption() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val title = androidx.compose.ui.res.stringResource(app.nimbeat.R.string.language_title)
    if (android.os.Build.VERSION.SDK_INT < 33) {
        OptionCard(title, androidx.compose.ui.res.stringResource(app.nimbeat.R.string.language_follows_phone)) {}
        return
    }
    val lm = remember { context.getSystemService(android.app.LocaleManager::class.java) }
    val tags = listOf("", "en", "es")
    var current by remember { mutableStateOf(lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()) }
    OptionCard(title, androidx.compose.ui.res.stringResource(app.nimbeat.R.string.language_body)) {
        Segmented(
            listOf(androidx.compose.ui.res.stringResource(app.nimbeat.R.string.language_system), "English", "Español"),
            tags.indexOf(current).coerceAtLeast(0),
            { i ->
                current = tags[i]
                lm.applicationLocales = if (tags[i].isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(tags[i])
            },
        )
    }
}

@Composable
internal fun AppearancePage(ui: UiSettings, onBack: () -> Unit) {
    SubPage(str(R.string.appearance_title), onBack) {
        item {
            Text(str(R.string.theme), style = NbType.overline, color = Nb.muted, modifier = Modifier.padding(bottom = 4.dp))
            app.nimbeat.ui.components.GlassGroup {
                val labels = listOf(str(R.string.system), str(R.string.light), str(R.string.dark))
                ThemeMode.entries.forEachIndexed { i, mode ->
                    if (i > 0) app.nimbeat.ui.components.GroupDivider()
                    app.nimbeat.ui.components.RadioRow(labels[i], ui.themeMode == mode, { ui.changeThemeMode(mode) })
                }
            }
        }
        item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.cover_color_switch), secondary = str(R.string.cover_color_hint),
                    trailing = { app.nimbeat.ui.components.Toggle(ui.coverColor, ui::changeCoverColor, label = str(R.string.cover_color_switch)) },
                    onClick = { ui.changeCoverColor(!ui.coverColor) })
            }
        }
        item {
            Text(str(R.string.idle_color), style = NbType.overline, color = Nb.muted)
            Text(str(R.string.idle_color_body), fontSize = 12.sp, color = Nb.muted, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Palettes.all.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p -> PaletteSwatch(p, p.id == ui.paletteId, Modifier.weight(1f)) { ui.setPalette(p) } }
                    }
                }
            }
        }
        item { LanguageOption() }
    }
}

@Composable
private fun PaletteSwatch(p: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.background(Nb.surface, shape).border(2.dp, if (selected) Nb.text else Nb.line, shape)
            .clickable(role = Role.RadioButton, onClickLabel = p.name, onClick = onClick).semantics { this.selected = selected }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(36.dp).background(p.accent, CircleShape))
        FitText(p.name, 13.sp, Nb.text, FontWeight.ExtraBold, min = 10.sp)
    }
}

// ---------------------------------------------------------------- Diagnóstico

@Composable
internal fun DiagnosticsPage(player: Player, tidalLog: List<String>, onBack: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit,
                             onDirectProbe: () -> Unit) {
    var showLog by remember { mutableStateOf(false) }
    var showTidal by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    SubPage(str(R.string.diagnostics_title), onBack) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                val chev: @Composable () -> Unit = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }
                app.nimbeat.ui.components.ListRow(str(R.string.diag_report), secondary = str(R.string.diag_report_body), trailing = chev,
                    onClick = { reportOpen = true })
                player.live?.let { live ->
                    app.nimbeat.ui.components.GroupDivider()
                    Text(str(R.string.diag_live), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.padding(top = 8.dp))
                    MonoBlock(live.line)
                }
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.diag_direct), secondary = str(R.string.diag_direct_body),
                    trailing = { TextAction(str(R.string.diag_open_test), onDirectProbe) }, onClick = onDirectProbe)
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(str(R.string.diag_log), secondary = str(R.string.diag_log_body, player.log.size),
                    trailing = { TextAction(if (showLog) str(R.string.diag_hide_log) else str(R.string.diag_show_log), { showLog = !showLog }) },
                    onClick = { showLog = !showLog })
            }
        }
        if (showLog) item { player.log.asReversed().take(40).forEach { MonoBlock(it) } }
        if (tidalLog.isNotEmpty()) item {
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow("Tidal", secondary = str(R.string.diag_tidal_body, tidalLog.size),
                    trailing = { TextAction(if (showTidal) str(R.string.diag_hide_log) else str(R.string.diag_show_log), { showTidal = !showTidal }) },
                    onClick = { showTidal = !showTidal })
            }
        }
        if (showTidal) item { tidalLog.asReversed().take(40).forEach { MonoBlock(it) } }
    }
    if (reportOpen) androidx.compose.material3.AlertDialog(
        onDismissRequest = { reportOpen = false }, containerColor = Nb.sheet,
        title = { Text(str(R.string.diag_report), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = { Text(str(R.string.diag_report_body), fontSize = 12.sp, color = Nb.soft) },
        confirmButton = {
            Actions {
                TextAction(str(R.string.diag_copy), { onCopy(); reportOpen = false })
                TextAction(str(R.string.share), { onShare(); reportOpen = false })
                TextAction(str(R.string.close), { reportOpen = false })
            }
        },
    )
}

@Composable
internal fun MonoBlock(text: String) {
    SelectionContainer {
        Text(text, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp, color = Nb.text,
            modifier = Modifier.fillMaxWidth().background(Nb.surface2, RoundedCornerShape(10.dp)).padding(10.dp))
    }
}

// ---------------------------------------------------------------- Acerca de

@Composable
internal fun AboutPage(onBack: () -> Unit, onSetup: () -> Unit = {}) {
    var selected by remember { mutableStateOf<Pair<String, String>?>(null) }
    SubPage(str(R.string.about_title), onBack) {
        item {
            app.nimbeat.ui.components.GlassGroup {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NimbeatLogo(Modifier.size(44.dp))
                    Column { Text("Nimbeat", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text); Text(BuildConfig.VERSION_NAME, fontFamily = Mono, fontSize = 12.sp, color = Nb.soft) }
                }
                Text(str(R.string.about_body), fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft, modifier = Modifier.padding(bottom = 4.dp))
                Actions { TextAction(androidx.compose.ui.res.stringResource(app.nimbeat.R.string.setup_run_again), onSetup) }
            }
        }
        item { SectionLabel(str(R.string.about_licenses), Modifier.padding(top = 4.dp)) }
        item {
            app.nimbeat.ui.components.GlassGroup {
                licenses().forEachIndexed { i, (name, text) ->
                    if (i > 0) app.nimbeat.ui.components.GroupDivider()
                    app.nimbeat.ui.components.ListRow(name, trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) }, onClick = { selected = name to text })
                }
            }
        }
    }
    selected?.let { (name, text) -> androidx.compose.material3.AlertDialog(
        onDismissRequest = { selected = null }, containerColor = Nb.sheet,
        title = { Text(name, color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = { Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { selected = null }) { Text(str(R.string.got_it), color = Nb.accent) } },
    ) }
}

private fun licenses() = listOf(
    "FFmpeg 8.0.4" to str(R.string.lic_ffmpeg),
    "libsoxr 0.1.3" to str(R.string.lic_soxr),
    "libopus 1.5.2" to str(R.string.lic_opus),
    "Mod Aurora / Aurora" to str(R.string.lic_aurora),
    str(R.string.lic_fonts_name) to "SIL Open Font License 1.1.",
    str(R.string.lic_androidx_name) to "Apache 2.0.",
    "HiddenApiBypass (LSPosed)" to str(R.string.lic_hiddenapi),
)
