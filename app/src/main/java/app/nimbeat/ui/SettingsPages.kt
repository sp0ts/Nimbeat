package app.nimbeat.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.BuildConfig
import app.nimbeat.MqaScan
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.tidal.BlockProbe
import app.nimbeat.player.Player
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.RadioRow

// Las páginas de Ajustes (`V.setpage`, D-272): un grupo de filas por página; elegir un valor abre una hoja con sus opciones.

// ---------------------------------------------------------------- Playback

@Composable
internal fun PlaybackPage(library: Library, player: Player, onBack: () -> Unit) {
    val sheets = LocalSheets.current
    var best by remember { mutableStateOf(library.preferQuality) }
    val leveled = player.rgMode != Player.RgMode.OFF
    SubPage(str(R.string.playback_title), onBack) {
        item {
            GlassGroup {
                // No se puede apagar: la fila lo dice en vez de mostrar un interruptor que no responde.
                val gapless = str(R.string.pb_gapless)
                SettingRow(gapless, str(R.string.pb_gapless_note), str(R.string.pb_always_on), first = true, end = LineIcons.Info) {
                    sheets.show { InfoSheet(gapless, str(R.string.pb_gapless_body)) }
                }
                SettingRow(str(R.string.pb_copy), str(R.string.pb_copy_note), str(if (best) R.string.pb_copy_best else R.string.pb_copy_phone)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.pb_copy), listOf(
                            Choice(str(R.string.pb_copy_best), str(R.string.pb_copy_best_note)),
                            Choice(str(R.string.pb_copy_phone), str(R.string.pb_copy_phone_note)),
                        ), if (best) 0 else 1, str(R.string.pb_copy_body)) { best = it == 0; library.preferQuality = best }
                    }
                }
                SettingRow(str(R.string.replaygain), str(R.string.pb_rg_note), player.rgMode.label) { sheets.show { ReplayGainSheet(player) } }
                SettingRow(str(R.string.pb_rg_untagged), value = decibels(player.rgUntaggedDb)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.pb_rg_untagged), UNTAGGED_DB.map { Choice(decibels(it)) }, UNTAGGED_DB.indexOf(player.rgUntaggedDb),
                            str(R.string.pb_rg_untagged_body)) { player.changeReplayGain(untaggedDb = UNTAGGED_DB[it]) }
                    }
                }
                SettingSwitch(str(R.string.pb_rg_avoid_clip), player.rgPreventClip, { player.changeReplayGain(preventClip = it) },
                    note = if (leveled) null else str(R.string.pb_rg_needed), enabled = leveled, info = str(R.string.pb_rg_avoid_clip_hint))
                SettingRow(str(R.string.pb_other_apps), value = str(if (player.pauseOnOtherApp) R.string.pb_pause_other else R.string.pb_keep_playing)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.pb_other_apps), listOf(Choice(str(R.string.pb_pause_other)),
                            Choice(str(R.string.pb_keep_playing), str(R.string.pb_pause_other_hint))), if (player.pauseOnOtherApp) 0 else 1) {
                            player.changePauseOnOtherApp(it == 0)
                        }
                    }
                }
                SettingSwitch(str(R.string.pb_resume_call), player.resumeAfterInterruption, player::changeResumeAfterInterruption)
                SettingSwitch(str(R.string.pb_pause_unplug), player.pauseOnDisconnect, player::changePauseOnDisconnect)
                SettingRow(str(R.string.pb_long_pause), str(R.string.pb_long_pause_note), longPause(player.longPauseMinutes)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.pb_long_pause),
                            Player.LONG_PAUSE_OPTIONS.map { Choice(longPause(it), if (it == 0) str(R.string.pb_long_pause_never) else null) },
                            Player.LONG_PAUSE_OPTIONS.indexOf(player.longPauseMinutes), str(R.string.pb_long_pause_body)) {
                            player.setLongPause(Player.LONG_PAUSE_OPTIONS[it])
                        }
                    }
                }
            }
        }
    }
}

private val UNTAGGED_DB = listOf(0.0, -3.0, -6.0, -9.0)
private fun decibels(v: Double) = if (v == 0.0) "0 dB" else "−${(-v).toInt()} dB"
private fun longPause(minutes: Int) = if (minutes == 0) str(R.string.never) else str(R.string.pb_after_min, minutes)

/** La hoja de ReplayGain: se abre desde Playback y desde Sound & outputs. */
@Composable
internal fun ReplayGainSheet(player: Player) {
    ChoiceSheet(str(R.string.replaygain), Player.RgMode.entries.map { mode ->
        Choice(mode.label, when (mode) {
            Player.RgMode.OFF -> null
            Player.RgMode.TRACK -> str(R.string.pb_rg_track)
            Player.RgMode.ALBUM -> str(R.string.pb_rg_album)
            Player.RgMode.AUTO -> str(if (player.albumInOrder()) R.string.pb_rg_auto_album else R.string.pb_rg_auto_track)
        })
    }, player.rgMode.ordinal, str(R.string.pb_rg_body)) { player.changeReplayGain(mode = Player.RgMode.entries[it]) }
}

// ---------------------------------------------------------------- Library (lo que vale para todas las fuentes, D-122)

@Composable
internal fun LibrarySettingsPage(
    library: Library, ui: UiSettings, onBack: () -> Unit, onSources: () -> Unit,
    scan: MqaScan? = (LocalContext.current.applicationContext as? app.nimbeat.NimbeatApp)?.mqaScan,
) {
    val sheets = LocalSheets.current
    var merge by remember { mutableStateOf(library.mergeDuplicates) }
    val regrouping by library.regrouping.collectAsState()
    val keepHistory by library.keepHistory.collectAsState()
    val monthStart = remember { System.currentTimeMillis() - MONTH_MS }
    val plays by remember(monthStart) { library.dao.playCountSince(monthStart) }.collectAsState(null)
    val web by library.artistWeb.collectAsState()
    val images by library.artistImages.collectAsState()
    var fanart by remember { mutableStateOf(library.fanartKey != null) }
    val st = scan?.state?.collectAsState()?.value
    val counts by produceState<Pair<Int, Int>?>(null, st?.checked, st?.running) { value = library.analysisCounts() }
    var mqa by remember { mutableStateOf(scan?.enabled ?: false) }
    val mqaNote = counts?.let { (found, left) -> str(R.string.lib_mqa_found, found) + when {
        st?.running == true -> str(R.string.lib_mqa_checking, left)
        left == 0 -> str(R.string.lib_mqa_all_checked)
        st?.waitingWifi == true -> str(R.string.lib_mqa_waiting_wifi, left)
        else -> str(R.string.lib_mqa_left, left)
    } } ?: str(R.string.lib_mqa_loading)
    SubPage(str(R.string.library_title), onBack) {
        item {
            GlassGroup {
                SettingRow(str(R.string.lib_artists_from), value = str(if (ui.artistsPerTrack) R.string.lib_artists_track else R.string.lib_artists_album), first = true) {
                    sheets.show {
                        ChoiceSheet(str(R.string.lib_artists_from), listOf(
                            Choice(str(R.string.lib_artists_album), str(R.string.lib_artists_album_note)),
                            Choice(str(R.string.lib_artists_track), str(R.string.lib_artists_track_note)),
                        ), if (ui.artistsPerTrack) 1 else 0, str(R.string.lib_artists_body)) { ui.changeArtistsPerTrack(it == 1) }
                    }
                }
                SettingRow(str(R.string.lib_on_open), value = str(if (ui.openLastLibrary) R.string.lib_last_used else R.string.lib_unified)) {
                    sheets.show {
                        ChoiceSheet(str(R.string.lib_on_open), listOf(Choice(str(R.string.lib_unified)), Choice(str(R.string.lib_last_used))),
                            if (ui.openLastLibrary) 1 else 0, str(R.string.lib_on_open_body) + " " + str(R.string.lib_on_open_note)) { ui.changeOpenLastLibrary(it == 1) }
                    }
                }
                // Mientras se reorganiza la biblioteca no se puede volver a cambiar.
                SettingRow(str(R.string.lib_duplicates), note = if (regrouping) str(R.string.lib_regrouping) else null,
                    value = if (regrouping) null else str(if (merge) R.string.lib_merge else R.string.lib_show_all), enabled = !regrouping) {
                    sheets.show {
                        ChoiceSheet(str(R.string.lib_duplicates), listOf(
                            Choice(str(R.string.lib_merge), str(R.string.lib_merge_note)),
                            Choice(str(R.string.lib_show_all), str(R.string.lib_show_all_note)),
                        ), if (merge) 0 else 1, str(R.string.lib_duplicates_body)) { merge = it == 0; library.mergeDuplicates = merge }
                    }
                }
                SettingSwitch(str(R.string.lib_mqa_switch), mqa, { mqa = it; scan?.enabled = it }, note = mqaNote, enabled = scan != null,
                    info = str(R.string.lib_mqa_body) + " " + str(R.string.lib_mqa_where))
                SettingSwitch(str(R.string.lib_search_online), web, { library.artistWebEnabled = it }, info = str(R.string.lib_search_online_hint))
                if (web) {
                    SettingRow(str(R.string.lib_images_again), note = when {
                        images.running -> str(R.string.lib_art_running, thousands(images.done), thousands(images.total), thousands(images.found))
                        images.error != null -> str(R.string.lib_images_stopped)
                        images.total > 0 -> str(R.string.lib_images_done, thousands(images.found))
                        else -> str(R.string.lib_images_current)
                    }, onClick = if (images.running) null else ({ sheets.show { ArtistImagesSheet(library) } }))
                }
                SettingRow(str(R.string.lib_artist_image), value = ui.artistFallback.label) {
                    sheets.show {
                        val all = ArtistFallback.entries
                        ChoiceSheet(str(R.string.lib_artist_image), all.map { Choice(it.label, str(when (it) {
                            ArtistFallback.LAST -> R.string.lib_fallback_last
                            ArtistFallback.MOSAIC2 -> R.string.lib_fallback_mosaic2
                            ArtistFallback.MOSAIC4 -> R.string.lib_fallback_mosaic4
                        })) }, ui.artistFallback.ordinal, str(R.string.lib_artist_image_body)) { ui.changeArtistFallback(all[it]) }
                    }
                }
                SettingRow(str(R.string.lib_fanart_key), str(when {
                    !web -> R.string.lib_fanart_off
                    fanart -> R.string.lib_fanart_set
                    else -> R.string.lib_fanart_unset
                }), enabled = web) { sheets.show { FanartSheet(library, fanart) { fanart = it } } }
                SettingSwitch(str(R.string.history_keep), keepHistory, { library.setKeepHistory(it) },
                    note = plays?.let { str(R.string.you_history_detail, qty(R.plurals.plays, it, thousands(it))) }, info = str(R.string.lib_history_body))
                SettingRow(str(R.string.lib_history_clear)) {
                    sheets.show {
                        ConfirmSheet(str(R.string.lib_history_clear_ask), str(R.string.lib_history_clear_body), str(R.string.lib_history_clear)) {
                            library.clearHistory()
                            sheets.snack = Snack(str(R.string.lib_history_cleared))
                        }
                    }
                }
                SettingRow(str(R.string.you_sources_title), str(R.string.lib_sources_note), onClick = onSources)
            }
        }
    }
}

internal const val MONTH_MS = 30L * 24 * 3600 * 1000

/** Cómo fue la búsqueda de imágenes de los artistas y cómo repetirla (D-129). */
@Composable
private fun ArtistImagesSheet(library: Library) {
    val sheets = LocalSheets.current
    val st by library.artistImages.collectAsState()
    SheetTitle(str(R.string.lib_images_again))
    SheetText(when {
        st.running -> str(R.string.lib_art_running, thousands(st.done), thousands(st.total), thousands(st.found)) +
            (if (st.skipped > 0) str(R.string.lib_art_later, thousands(st.skipped)) else "")
        st.error != null -> str(R.string.lib_art_stopped, st.error ?: "")
        st.total > 0 -> str(R.string.lib_art_done, thousands(st.found), thousands(st.total - st.skipped)) +
            (if (st.skipped > 0) str(R.string.lib_art_skipped, thousands(st.skipped)) else "")
        else -> str(R.string.lib_art_up_to_date)
    })
    Column {
        if (!st.running && (st.error != null || st.skipped > 0))
            SheetOption(str(R.string.lib_search_missing), { library.refreshArtistImages(); sheets.close() }, LineIcons.Search)
        if (!st.running) SheetOption(str(R.string.lib_search_all_again), { library.refreshArtistImages(again = true); sheets.close() }, LineIcons.Refresh)
    }
}

/** Clave personal de fanart.tv (opcional): mejores fotos. Se guarda cifrada en el teléfono. */
@Composable
private fun FanartSheet(library: Library, saved: Boolean, onSaved: (Boolean) -> Unit) {
    val sheets = LocalSheets.current
    var text by remember { mutableStateOf("") }
    SheetTitle(str(R.string.lib_fanart_key))
    if (saved) {
        SheetText(str(R.string.lib_fanart_saved))
        SheetOption(str(R.string.remove), { library.fanartKey = null; onSaved(false); sheets.close() }, LineIcons.Trash, danger = true)
        return
    }
    SheetText(str(R.string.lib_fanart_note))
    SheetField(text, { text = it.trim().take(64) }, str(R.string.lib_fanart_hint), str(R.string.lib_fanart_desc), mono = true)
    app.nimbeat.ui.components.PrimaryButton(str(R.string.save), { library.fanartKey = text; onSaved(true); sheets.close() },
        Modifier.fillMaxWidth(), enabled = text.length >= 8)
    KeyboardSpace()
}

/** Un campo de texto de una línea dentro de una hoja. */
@Composable
internal fun SheetField(text: String, onChange: (String) -> Unit, hint: String, label: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.fillMaxWidth().height(48.dp).background(Nb.glass, shape).border(1.dp, Nb.line, shape).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        if (text.isEmpty()) Text(hint, style = NbType.body, color = Nb.muted)
        BasicTextField(text, onChange, singleLine = true, textStyle = if (mono) TextStyle(fontFamily = Mono, fontSize = 14.sp, color = Nb.ink) else NbType.body.copy(color = Nb.ink),
            cursorBrush = SolidColor(Nb.ink), modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
    }
}

// ---------------------------------------------------------------- Appearance & language

@Composable
internal fun AppearancePage(ui: UiSettings, onBack: () -> Unit) {
    SubPage(str(R.string.group_appearance_language), onBack) {
        item {
            GlassGroup(Modifier.selectableGroup()) {
                ThemeMode.entries.forEachIndexed { i, mode ->
                    val label = str(when (mode) { ThemeMode.SYSTEM -> R.string.system; ThemeMode.LIGHT -> R.string.light; ThemeMode.DARK -> R.string.dark })
                    if (i > 0) GroupDivider()
                    RadioRow(label, ui.themeMode == mode, { ui.changeThemeMode(mode) },
                        description = if (mode == ThemeMode.SYSTEM) str(R.string.system_follows) else null, minHeight = if (i == 0) 52.dp else 51.dp)
                }
            }
        }
        item {
            GlassGroup {
                SettingSwitch(str(R.string.cover_color_switch), ui.coverColor, ui::changeCoverColor, note = str(R.string.cover_color_note), first = true)
            }
        }
        item {
            GroupLabel(str(R.string.idle_color))
            Text(str(if (ui.coverColor) R.string.idle_color_on else R.string.idle_color_off), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp))
            Column(Modifier.padding(top = 6.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Palettes.all.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p -> PaletteSwatch(p, p.id == ui.paletteId, Modifier.weight(1f)) { ui.setPalette(p) } }
                    }
                }
            }
        }
        item { GlassGroup { LanguageRow() } }
    }
}

/** Un color de reposo (`.card.col`): círculo de [dot] y nombre. El elegido lleva un contorno de 2 a 1 de distancia. */
@Composable
internal fun PaletteSwatch(p: Palette, selected: Boolean, modifier: Modifier, dot: Dp = 36.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val ink = Nb.ink
    val outline = if (!selected) Modifier else Modifier.drawBehind {
        val out = 2.dp.toPx()   // 1 de separación y medio trazo
        drawRoundRect(ink, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(24.dp.toPx()), Stroke(2.dp.toPx()))
    }
    Column(
        modifier.then(outline).clip(shape).background(Nb.glass, shape).border(1.dp, Nb.glassLine, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 9.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(dot).background(p.accent, CircleShape).border(1.dp, Nb.line, CircleShape))
        FitText(p.name, 13.sp, Nb.ink, FontWeight.Bold, min = 10.sp)
    }
}

/** El idioma de la interfaz: [spoken] es el que se ve; [value] dice además si sigue al sistema; [open] abre la hoja para elegirlo. */
internal class AppLanguage(val spoken: String, val value: String, val open: () -> Unit)

/**
 * Idioma de la interfaz (E9, D-152): en Android 13 o superior, el idioma por app del sistema (Sistema, English,
 * Español); Android lo guarda y reabre la pantalla. En versiones anteriores, Nimbeat sigue el idioma del teléfono y la hoja
 * lo explica.
 */
@Composable
internal fun appLanguage(): AppLanguage {
    val title = str(R.string.language_title)
    val spoken = if (UiText.locale.language == "es") "Español" else "English"
    val sheets = LocalSheets.current
    if (Build.VERSION.SDK_INT < 33) return AppLanguage(spoken, spoken) { sheets.show { InfoSheet(title, str(R.string.language_follows_phone)) } }
    val context = LocalContext.current
    val lm = remember { context.getSystemService(LocaleManager::class.java) }
    val tags = listOf("", "en", "es")
    var current by remember { mutableStateOf(lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()) }
    return AppLanguage(spoken, if (current.isEmpty()) str(R.string.group_appearance_sub, str(R.string.language_system), spoken) else spoken) {
        sheets.show {
            ChoiceSheet(title, listOf(Choice(str(R.string.language_system), str(R.string.system_follows)), Choice("English"), Choice("Español")),
                tags.indexOf(current).coerceAtLeast(0)) { i ->
                current = tags[i]
                lm.applicationLocales = if (tags[i].isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tags[i])
            }
        }
    }
}

/** La fila del idioma en Ajustes. Antes de Android 13 solo informa. */
@Composable
private fun LanguageRow() {
    val title = str(R.string.language_title)
    if (Build.VERSION.SDK_INT < 33) SettingRow(title, str(R.string.language_follows_phone), first = true, onClick = null)
    else appLanguage().let { SettingRow(title, it.value, first = true, onClick = it.open) }
}

// ---------------------------------------------------------------- Advanced

/**
 * Advanced: abierto en el perfil Audiophile; en Essential sale plegado y se despliega con un toque (D-259 sobre D-167).
 * El perfil siempre está a la vista. Con [unfolded] (desde el buscador) llega desplegado.
 */
@Composable
internal fun AdvancedPage(player: Player, ui: UiSettings, unfolded: Boolean, onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    val sheets = LocalSheets.current
    val essential = ui.profile == ListenerProfile.ESSENTIAL
    var shown by rememberSaveable(essential) { mutableStateOf(!essential || unfolded) }
    SubPage(str(R.string.advanced), onBack) {
        item {
            GlassGroup {
                if (essential) SettingRow(str(R.string.adv_folded), str(R.string.adv_folded_note), first = true,
                    end = if (shown) LineIcons.Up else LineIcons.Down, state = str(if (shown) R.string.unfolded else R.string.folded)) { shown = !shown }
                if (shown) {
                    SettingRow(str(R.string.engine_resample), str(R.string.engine_resample_note), str(R.string.automatic), first = !essential) {
                        sheets.show { ResamplingSheet() }
                    }
                    SettingRow(str(R.string.engine_dsd_pcm), str(R.string.engine_dsd_pcm_note), str(R.string.automatic)) {
                        sheets.show { InfoSheet(str(R.string.engine_dsd_pcm), str(R.string.engine_dsd_pcm_body)) }
                    }
                    DacClockRow(player)
                    QuadDacRow(player)
                    SettingRow(str(R.string.diagnostics), str(R.string.diagnostics_hint)) { open(SettingsPage.Diagnostics) }
                    SettingRow(str(R.string.direct_test), str(R.string.direct_test_note)) { open(SettingsPage.DirectProbe) }
                }
                SettingRow(str(R.string.profile), str(R.string.profile_row_note), str(if (essential) R.string.setup_essential else R.string.setup_audiophile)) {
                    sheets.show { ProfileSheet(player, ui, sheets) }
                }
            }
        }
    }
}

/** Remuestreo: cuándo y cómo se hace, el volumen digital y lo que todavía no se puede elegir (D-171). */
@Composable
private fun ResamplingSheet() {
    SheetTitle(str(R.string.engine_resample))
    SheetText(str(R.string.engine_resample_body))
    listOf(R.string.engine_digital_volume to R.string.engine_digital_volume_body, R.string.engine_filter to R.string.engine_filter_body).forEach { (title, body) ->
        Column(Modifier.padding(top = 4.dp)) {
            Text(str(title), style = NbType.optionTitle, color = Nb.ink)
            SheetText(str(body))
        }
    }
}

/** El reloj del DAC (D-115): solo se puede forzar en exclusivo y si el DAC tiene más de uno. */
@Composable
private fun DacClockRow(player: Player) {
    val sheets = LocalSheets.current
    val usb = player.target == null && player.deviceKey.startsWith("usb:")
    val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val clocks = player.dacClocks
    val can = usb && exclusive && clocks.size > 1
    SettingRow(str(R.string.out_clock), when {
        !usb -> str(R.string.clock_no_dac)
        !exclusive || (clocks.isEmpty() && !player.playing) -> str(R.string.clock_exclusive)   // se conocen al abrir el DAC
        player.clockChoice >= 0 -> str(R.string.clock_source, player.deviceLabel, player.clockChoice)
        else -> str(R.string.clock_follows, player.deviceLabel)
    }, enabled = can) {
        sheets.show {
            val options = listOf(-1) + player.dacClocks
            ChoiceSheet(str(R.string.out_clock), options.map { Choice(if (it < 0) str(R.string.automatic) else str(R.string.clock_source_n, it)) },
                options.indexOf(player.clockChoice).coerceAtLeast(0), str(R.string.out_clock_body)) { if (!player.busy) player.selectClock(options[it]) }
        }
    }
}

// ---------------------------------------------------------------- Diagnóstico

@Composable
internal fun DiagnosticsPage(player: Player, tidalLog: List<String>, onBack: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit,
                             onDirectProbe: () -> Unit, blocks: BlockProbe? = null, onBlocks: () -> Unit = {}) {
    val sheets = LocalSheets.current
    var showLog by remember { mutableStateOf(false) }
    var showTidal by remember { mutableStateOf(false) }
    SubPage(str(R.string.diagnostics_title), onBack) {
        item {
            GlassGroup {
                SettingRow(str(R.string.diag_report), str(R.string.diag_report_body), first = true, padding = 8.dp) {
                    sheets.show {
                        SheetTitle(str(R.string.diag_report))
                        SheetText(str(R.string.diag_report_body))
                        Column {
                            SheetOption(str(R.string.diag_copy), { onCopy(); sheets.close() }, LineIcons.Check)
                            SheetOption(str(R.string.share), { onShare(); sheets.close() }, LineIcons.Share)
                        }
                    }
                }
                SettingRow(str(R.string.direct_test), str(R.string.diag_direct_body), padding = 8.dp, onClick = onDirectProbe)
            }
        }
        player.live?.let { live ->
            item { GroupLabel(str(R.string.diag_live)) }
            item { MonoBlock(live.line) }
        }
        item { LogCard(str(R.string.diag_log), str(R.string.diag_log_body, player.log.size), player.log, showLog) { showLog = !showLog } }
        if (tidalLog.isNotEmpty()) item { LogCard("Tidal", str(R.string.diag_tidal_body, tidalLog.size), tidalLog, showTidal) { showTidal = !showTidal } }
        // La prueba de D-347: solo con la cuenta conectada.
        if (blocks != null) item {
            GlassGroup {
                SettingRow(str(R.string.diag_blocks), if (blocks.running) str(R.string.diag_blocks_running) else blocks.result ?: str(R.string.diag_blocks_body),
                    first = true, enabled = !blocks.running, padding = 8.dp, action = str(R.string.diag_blocks_run), onClick = onBlocks)
            }
        }
    }
}

/** Un registro: cuántos eventos tiene y «Ver registro», que abre los últimos 40 (el más nuevo arriba) en la misma tarjeta. */
@Composable
private fun LogCard(title: String, body: String, lines: List<String>, shown: Boolean, onToggle: () -> Unit) {
    GlassGroup {
        SettingRow(title, body, first = true, action = str(if (shown) R.string.diag_hide_log else R.string.diag_show_log), onClick = onToggle)
        if (shown && lines.isNotEmpty()) {
            GroupDivider()
            Box(Modifier.padding(vertical = 10.dp)) { MonoBlock(lines.asReversed().take(40).joinToString("\n")) }
        }
    }
}

/** Texto técnico (`.mono`), que se puede seleccionar. */
@Composable
internal fun MonoBlock(text: String) {
    SelectionContainer {
        Text(text, fontFamily = Mono, fontSize = 12.sp, lineHeight = 18.6.sp, color = Nb.ink,
            modifier = Modifier.fillMaxWidth().background(Nb.chip, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

// ---------------------------------------------------------------- About

@Composable
internal fun AboutPage(onBack: () -> Unit, onLicenses: () -> Unit, onSetup: () -> Unit) {
    val sheets = LocalSheets.current
    SubPage(str(R.string.about_title), onBack) {
        item {
            GlassGroup {
                SettingRow(str(R.string.about_version), BuildConfig.VERSION_NAME, first = true) {
                    sheets.show {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            NimbeatLogo(Modifier.size(44.dp))
                            Column {
                                SheetTitle("Nimbeat")
                                Text(BuildConfig.VERSION_NAME, style = NbType.sub.tabular())
                            }
                        }
                        SheetText(str(R.string.about_body))
                    }
                }
                SettingRow(str(R.string.about_licenses), str(R.string.about_licenses_note), onClick = onLicenses)
                SettingRow(str(R.string.setup_run_again), str(R.string.setup_run_again_note), onClick = onSetup)
            }
        }
    }
}

/** Las licencias de lo que usa Nimbeat; cada una abre su texto. */
@Composable
internal fun LicensesPage(onBack: () -> Unit) {
    val sheets = LocalSheets.current
    SubPage(str(R.string.about_licenses), onBack) {
        item {
            GlassGroup {
                licenses().forEachIndexed { i, (name, text) -> SettingRow(name, first = i == 0) { sheets.show { InfoSheet(name, text) } } }
            }
        }
    }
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
