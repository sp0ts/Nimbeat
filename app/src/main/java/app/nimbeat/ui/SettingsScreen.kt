package app.nimbeat.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.BuildConfig
import app.nimbeat.library.Library
import app.nimbeat.library.db.OfflineUsage
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.Names
import app.nimbeat.player.Player

/** Las páginas de Ajustes (D-121). La cadena "Del archivo al oído" va de 01 a 07; el resto es "La app". */
sealed interface SettingsPage {
    data object Main : SettingsPage
    data object Sources : SettingsPage
    data class Source(val id: Long) : SettingsPage
    /** 01 › Tidal (D-132) y su inicio de sesión. */
    data object Tidal : SettingsPage
    data object TidalLogin : SettingsPage
    /** 01 › Conectar un servidor (D-135); con [sourceId], volver a iniciar sesión en uno ya agregado. */
    data class ConnectServer(val sourceId: Long? = null) : SettingsPage
    /** 01 › Agregar carpeta de red (D-135); con [sourceId], volver a pedir la clave. */
    data class AddNetwork(val sourceId: Long? = null) : SettingsPage
    data object Library : SettingsPage
    data object Storage : SettingsPage
    data object Playback : SettingsPage
    data object Engine : SettingsPage
    data object Advanced : SettingsPage
    data object Outputs : SettingsPage
    data object Dac : SettingsPage
    data object Equalizer : SettingsPage
    data object AutoEq : SettingsPage
    data object Appearance : SettingsPage
    data object Diagnostics : SettingsPage
    data object DirectProbe : SettingsPage
    data object About : SettingsPage
    data object Lyrics : SettingsPage
    data object History : SettingsPage
}

@Composable
fun SettingsHost(library: Library, player: Player, ui: UiSettings, nav: Navigation, onCopy: () -> Unit, onShare: () -> Unit, actions: SongActions) {
    val open: (SettingsPage) -> Unit = nav::pushSettings
    val back: () -> Unit = { nav.back() }
    when (val page = nav.settings.last()) {
        SettingsPage.Main -> SettingsMain(library, player, ui, open)
        SettingsPage.Sources -> SourcesPage(library, back, open)
        is SettingsPage.Source -> SourcePage(library, page.id, back, open)
        SettingsPage.Tidal -> TidalSettingsPage(library, back, onLogin = { open(SettingsPage.TidalLogin) })
        SettingsPage.TidalLogin -> TidalLoginPage(library, back, onDone = back)
        is SettingsPage.ConnectServer -> ConnectServerPage(library, null, page.sourceId, back, onDone = back)
        is SettingsPage.AddNetwork -> AddNetworkPage(library, page.sourceId, back, onDone = back)
        SettingsPage.Library -> LibrarySettingsPage(library, ui, back, onSources = { open(SettingsPage.Sources) })
        SettingsPage.Storage -> StoragePage(library, back)
        SettingsPage.Playback -> PlaybackPage(library, player, back)
        SettingsPage.Engine -> EnginePage(back)
        SettingsPage.Advanced -> AdvancedPage(back, open)
        SettingsPage.Outputs -> OutputsPage(player, back, onEqualizer = { open(SettingsPage.Equalizer) }, onDac = { open(SettingsPage.Dac) })
        SettingsPage.Dac -> DacPage(player, back)
        SettingsPage.Equalizer -> EqualizerPage(player, back, onAutoEq = { open(SettingsPage.AutoEq) })
        SettingsPage.AutoEq -> AutoEqPage(player, back)
        SettingsPage.Appearance -> AppearancePage(ui, back)
        SettingsPage.Diagnostics -> DiagnosticsPage(player, library.tidal.diagnostics.collectAsState().value, back, onCopy, onShare,
            onDirectProbe = { open(SettingsPage.DirectProbe) })
        SettingsPage.DirectProbe -> {
            val context = LocalContext.current.applicationContext
            val probe = (context as? app.nimbeat.NimbeatApp)?.directProbe ?: remember { app.nimbeat.player.DirectProbeRunner(context) }
            DirectProbePage(probe, player, back)
        }
        SettingsPage.About -> AboutPage(back, onSetup = { ui.openSetup(rerun = true) })
        SettingsPage.Lyrics -> LyricsSettingsPage(library, back)
        SettingsPage.History -> ListeningHistoryPage(library, actions, back)
    }
}

/** Una entrada del buscador de ajustes: dónde está y con qué palabras se encuentra. */
private class Entry(val title: String, val where: String, val words: String, val page: SettingsPage)

/** El índice en el idioma de la interfaz; las palabras clave quedan en español y la búsqueda también mira título y lugar. */
private fun settingsIndex() = listOf(
    Entry(str(R.string.idx_add_phone_folder), str(R.string.you_sources_title), "fuente local almacenamiento escanear local storage phone scan folder", SettingsPage.Sources),
    Entry(str(R.string.play_start_dropbox), str(R.string.you_sources_title), "nube cuenta login escanear actualizar cloud account sign in scan refresh", SettingsPage.Sources),
    Entry(str(R.string.srv_connect_server), str(R.string.you_sources_title), "navidrome subsonic airsonic gonic jellyfin plex servidor propio streaming own server", SettingsPage.ConnectServer()),
    Entry(str(R.string.sources_add_network), str(R.string.you_sources_title), "nas smb samba windows compartida sftp ssh ftp webdav nextcloud red casa nas shared network home folder", SettingsPage.AddNetwork()),
    Entry(str(R.string.panel_lyrics), str(R.string.panel_lyrics), "letra lyrics lrc lrclib sincronizar karaoke desfase buscar lyrics sync offset search", SettingsPage.Lyrics),
    Entry("Tidal", str(R.string.you_sources_title), "streaming cuenta conectar me gusta favoritos calidad hi-res sincronizar account connect likes favorites quality", SettingsPage.Tidal),
    Entry(str(R.string.idx_organize), str(R.string.you_sources_title), "carpetas etiquetas tags rapido folders tags fast", SettingsPage.Sources),
    Entry(str(R.string.idx_cover_source), str(R.string.you_sources_title), "cover caratula imagen arte artwork image art", SettingsPage.Sources),
    Entry(str(R.string.idx_artists), str(R.string.tab_library), "artista invitados aparece en featuring artist guests appears on", SettingsPage.Library),
    Entry(str(R.string.idx_open_library), str(R.string.tab_library), "unificada ultima inicio unified last home start", SettingsPage.Library),
    Entry(str(R.string.idx_duplicates), str(R.string.tab_library), "duplicados copias emparejar unir duplicates copies match merge", SettingsPage.Library),
        Entry(str(R.string.idx_history), str(R.string.lib_history), "historial escuchar reciente seguir escuchando history recent listening", SettingsPage.History),
        Entry(str(R.string.lib_history_clear), str(R.string.tab_library), "historial borrar clear history privacy", SettingsPage.Library),
    Entry("MQA", str(R.string.tab_library), "mqa studio revisar segundo plano master review background", SettingsPage.Library),
    Entry(str(R.string.idx_offline), str(R.string.node_storage), "offline descargar avion espacio download airplane storage space", SettingsPage.Storage),
    Entry(str(R.string.idx_dl_quality), str(R.string.node_storage), "maxima intermedia bajo espacio opus flac convertir tidal maximum medium low space convert", SettingsPage.Storage),
    Entry(str(R.string.idx_cache_limit), str(R.string.node_storage), "cache streaming espacio vaciar gb cache space clear", SettingsPage.Storage),
    Entry(str(R.string.idx_long_pause), str(R.string.node_playback), "bateria pausa cerrar salida minutos battery sleep timer pause close output minutes", SettingsPage.Playback),
    Entry(str(R.string.idx_other_apps), str(R.string.node_playback), "foco audio llamada pausar retomar notificaciones audio focus call pause resume notifications", SettingsPage.Playback),
    Entry(str(R.string.idx_pause_unplug), str(R.string.node_playback), "audifonos bluetooth desconectar headphones disconnect", SettingsPage.Playback),
    Entry("Gapless", str(R.string.node_playback), "sin pausa encadenar gapless", SettingsPage.Playback),
    Entry("ReplayGain", str(R.string.node_playback), "normalizar volumen ganancia normalize loudness replay gain volume", SettingsPage.Playback),
    Entry(str(R.string.equalizer), str(R.string.group_sound_outputs), "eq gráfico paramétrico bandas graves agudos preset curva eq graphic parametric bands bass treble curve", SettingsPage.Equalizer),
    Entry("AutoEQ", str(R.string.group_sound_outputs), "audifonos corrección autoeq importar equalizer apo parametric headphones correction import", SettingsPage.Equalizer),
    Entry("Crossfeed", str(R.string.group_sound_outputs), "crossfeed audifonos bs2b mezcla canales headphones mix channels", SettingsPage.Equalizer),
    Entry("Balance", str(R.string.group_sound_outputs), "balance izquierda derecha canal oido left right channel ear", SettingsPage.Equalizer),
    Entry(str(R.string.idx_resampling), str(R.string.advanced), "soxr frecuencia khz sample rate resampler frequency", SettingsPage.Engine),
    Entry(str(R.string.idx_dsd_pcm), str(R.string.advanced), "dsd dop nativo convertir native convert", SettingsPage.Engine),
    Entry("Dither", str(R.string.advanced), "volumen software bits software volume bits", SettingsPage.Engine),
    Entry(str(R.string.idx_output_mode), str(R.string.group_sound_outputs), "exclusivo compartido sistema automatico usb dac bit perfect exclusive shared system automatic", SettingsPage.Outputs),
    Entry(str(R.string.volume), str(R.string.group_sound_outputs), "volumen dac software exclusivo volume software exclusive", SettingsPage.Outputs),
    Entry(str(R.string.idx_dsd_dop), str(R.string.group_sound_outputs), "dsd dop nativo native", SettingsPage.Outputs),
    Entry(str(R.string.idx_dac_clock), str(R.string.group_sound_outputs), "reloj clock fuente avanzado clock source advanced", SettingsPage.Outputs),
    Entry(str(R.string.idx_cast), str(R.string.group_sound_outputs), "chromecast cast dlna upnp red wifi parlante televisor tv reproducir en otro equipo network speaker tv play on another device", SettingsPage.Outputs),
    Entry(str(R.string.idx_dac_settings), str(R.string.group_sound_outputs), "perfil perfiles dispositivo dac olvidar profile profiles device forget", SettingsPage.Outputs),
    Entry(str(R.string.idx_palette), str(R.string.group_appearance_language), "tema color nocturno medianoche bosque ambar vino grafito oled theme color night midnight forest amber wine graphite", SettingsPage.Appearance),
    Entry(str(R.string.idx_cover_color), str(R.string.group_appearance_language), "color portada acento cover color accent", SettingsPage.Appearance),
    Entry(str(R.string.idx_lib_picker), str(R.string.group_appearance_language), "fuentes botones menu desplegable fonts buttons menu", SettingsPage.Appearance),
    Entry(str(R.string.idx_report), str(R.string.advanced), "log error copiar compartir informe log copy share report", SettingsPage.Diagnostics),
    Entry(str(R.string.idx_quad_probe), str(R.string.advanced), "quad dac lg hifi directo bit-perfect g7 v50 direct", SettingsPage.DirectProbe),
    Entry(str(R.string.idx_version), str(R.string.about), "version licencia ffmpeg soxr version license", SettingsPage.About),
)

@Composable
private fun SettingsMain(library: Library, player: Player, ui: UiSettings, open: (SettingsPage) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = Names.key(query)
    val hits = remember(q) { if (q.isBlank()) emptyList() else settingsIndex().filter { e -> q.split(' ').all { it in Names.key(e.title + " " + e.words + " " + e.where) } } }
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val usage by remember { library.dao.offlineUsage() }.collectAsState(OfflineUsage(0, 0))
    val cacheUsed by produceState(0L) { value = library.streamCacheUsed() }
    val monthStart = remember { System.currentTimeMillis() - 30L * 24 * 3600 * 1000 }
    val plays by remember(monthStart) { library.dao.playCountSince(monthStart) }.collectAsState(0)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { ScreenTitle(stringResource(R.string.tab_you)) }
        item { ProfileLine(player, ui); Spacer(Modifier.height(8.dp)) }
        item {
            NbCard(onClick = { open(SettingsPage.Sources) }, padding = 14.dp, spacing = 4.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (sources.isNotEmpty()) SourceCloud(sources, Modifier.width(76.dp).height(40.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.you_sources_title), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                        Text(stringResource(R.string.you_connected_songs, sources.size, thousands(count)), fontSize = 13.sp, color = Nb.soft)
                        Text(stringResource(R.string.you_manage), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Nb.text)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(stringResource(R.string.you_downloaded),
                    secondary = stringResource(R.string.you_download_detail,
                        pluralStringResource(R.plurals.songs, usage.files, thousands(usage.files))),
                    leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Download) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { open(SettingsPage.Storage) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(stringResource(R.string.lib_history),
                    secondary = stringResource(R.string.you_history_detail, pluralStringResource(R.plurals.plays, plays, thousands(plays))),
                    leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Clock) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { open(SettingsPage.History) })
            }
        }
        item { Text(stringResource(R.string.settings).uppercase(), style = NbType.overline, color = Nb.muted,
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
        item {
            app.nimbeat.ui.components.SearchField(query, { query = it },
                placeholder = stringResource(R.string.you_search_hint), clearLabel = stringResource(R.string.delete))
        }
        if (q.isNotBlank()) {
            item { Text(stringResource(if (hits.isEmpty()) R.string.no_results else R.string.results).uppercase(), style = NbType.overline, color = Nb.muted,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)) }
            items(hits, key = { it.title }) { e ->
                app.nimbeat.ui.components.ListRow(e.title, secondary = e.where, onClick = { open(e.page) })
            }
            return@LazyColumn
        }
        item {
            Spacer(Modifier.height(10.dp))
            app.nimbeat.ui.components.GlassGroup {
                val groups = listOf(
                    Triple(R.string.node_playback, R.string.group_playback_sub, SettingsPage.Playback),
                    Triple(R.string.group_sound_outputs, R.string.group_sound_outputs_sub, SettingsPage.Outputs),
                    Triple(R.string.tab_library, R.string.group_library_sub, SettingsPage.Library),
                    Triple(R.string.node_storage, R.string.group_storage_sub, SettingsPage.Storage),
                    Triple(R.string.panel_lyrics, R.string.group_lyrics_sub, SettingsPage.Lyrics),
                    Triple(R.string.group_appearance_language, R.string.group_appearance_sub, SettingsPage.Appearance),
                    Triple(R.string.advanced, R.string.group_advanced_sub, SettingsPage.Advanced),
                    Triple(R.string.about, R.string.group_about_sub, SettingsPage.About),
                )
                val icons = listOf(LineIcons.Play, LineIcons.Eq, LineIcons.Library, LineIcons.Download, LineIcons.Lyrics, LineIcons.Palette, LineIcons.Wrench, LineIcons.Info)
                groups.forEachIndexed { i, (title, sub, page) ->
                    if (i > 0) app.nimbeat.ui.components.GroupDivider()
                    val subline = if (page == SettingsPage.Outputs)
                        stringResource(R.string.group_sound_outputs_now, player.dspOutputName(),
                            if (player.dsp.eqActive) app.nimbeat.player.Eq.label(player.dsp.preset.name) else stringResource(R.string.state_off_lower))
                    else stringResource(sub)
                    app.nimbeat.ui.components.ListRow(stringResource(title), secondary = subline,
                        leading = { app.nimbeat.ui.components.RowIcon(icons[i]) },
                        trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                        onClick = { open(page) })
                }
            }
        }
    }
}

/** Advanced: las herramientas de motor y diagnóstico que antes eran nodos 05 y mosaicos de "La app". */
@Composable
private fun AdvancedPage(onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        item { SubpageHeader(stringResource(R.string.advanced), onBack, subtitle = stringResource(R.string.group_advanced_sub)) }
        item {
            Spacer(Modifier.height(12.dp))
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(stringResource(R.string.node_engine), secondary = stringResource(R.string.node_engine_hint),
                    leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Wrench) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { open(SettingsPage.Engine) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(stringResource(R.string.diagnostics), secondary = stringResource(R.string.diagnostics_hint),
                    leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Info) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { open(SettingsPage.Diagnostics) })
                app.nimbeat.ui.components.GroupDivider()
                app.nimbeat.ui.components.ListRow(stringResource(R.string.idx_direct_out),
                    leading = { app.nimbeat.ui.components.RowIcon(LineIcons.Phone) },
                    trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(16.dp)) },
                    onClick = { open(SettingsPage.DirectProbe) })
            }
        }
    }
}

private fun eqSummary(player: Player): String {
    val s = player.dsp
    val parts = listOfNotNull(
        app.nimbeat.player.Eq.label(s.preset.name).takeIf { s.eqActive }, "crossfeed".takeIf { s.crossfeed > 0 }, "balance".takeIf { s.balance != 0.0 },
    )
    return (if (parts.isEmpty()) str(R.string.rg_off) else parts.joinToString(" · ")) + " · ${player.dspOutputName()}"
}

private class Node(val step: String, val title: String, val detail: String, val page: SettingsPage?, val color: Color? = null)
private class AppItem(val title: String, val detail: String, val page: SettingsPage?)

@Composable
private fun ChainNode(n: Node, last: Boolean, greenLine: Boolean, onClick: () -> Unit) {
    val ring = n.color ?: Nb.accent
    val enabled = n.page != null
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(if (enabled) 1f else 0.65f)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = n.title, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(36.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            StepBadge(n.step, ring, 36.dp)
            Box(Modifier.weight(1f).heightIn(min = 10.dp).width(2.dp)
                .background(if (last) Color.Transparent else if (greenLine) Nb.good.copy(alpha = 0.3f) else Nb.selected))
        }
        Row(Modifier.weight(1f).padding(top = 1.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(n.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(n.detail, fontSize = 12.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (enabled) Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.padding(top = 10.dp).size(16.dp))
        }
    }
}

@Composable
private fun Tile(
    label: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = Nb.surface,
    labelColor: Color = Nb.muted, padding: androidx.compose.ui.unit.Dp = 14.dp, content: @Composable () -> Unit,
) {
    NbCard(modifier, onClick = onClick, color = color, radius = 18.dp, padding = padding, spacing = 4.dp) {
        if (label != null) Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp, color = labelColor)
        content()
    }
}

/** "Sonando en": la salida actual y si la ruta es bit-perfect. */
@Composable
private fun OutputTile(player: Player, onClick: () -> Unit) {
    val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val level = player.path?.level
    val good = level?.tone == Player.Tone.GOOD
    val dac = player.deviceKey != Player.PHONE
    val name = player.target?.let(player::nameOf) ?: player.deviceLabel
    val detail = when {
        player.target != null -> player.target!!.kind.label + " · " + stringResource(R.string.out_on_network)
        !dac -> player.localOutputs.firstOrNull { it.key == player.localKey }?.kind?.label ?: stringResource(R.string.out_this_phone)
        exclusive -> stringResource(R.string.out_usb_exclusive, player.volumeMode.label.lowercase())
        player.output == Player.Output.SHARED -> stringResource(R.string.out_shared)
        player.output == Player.Output.AUTO -> stringResource(R.string.out_auto)
        else -> stringResource(R.string.out_android)
    }
    val tint = if (good) Nb.good else Nb.accent
    Tile(stringResource(R.string.playing_on_tile), Modifier.fillMaxWidth(), onClick = onClick, color = if (good) Nb.good.copy(alpha = 0.14f).compositeOn(Nb.surface) else Nb.surface, labelColor = tint) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, fontSize = 13.sp, color = Nb.soft, maxLines = 2)
            }
            if (level != null) MonoPill("● " + level.label.lowercase(), color = toneColor(level.tone), background = toneColor(level.tone).copy(alpha = 0.14f))
        }
    }
}

@Composable
private fun Ring(fraction: Float) {
    val track = Nb.surface2
    val fill = Nb.accent
    Canvas(Modifier.size(40.dp)) {
        val w = 6.dp.toPx()
        val inset = w / 2
        val arc = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
        drawArc(fill, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = Stroke(w))
    }
}

/** "4.318" en español (como siempre); "4,318" en los demás idiomas (E9). */
internal fun thousands(n: Int) = "%,d".format(java.util.Locale.ROOT, n).let { if (app.nimbeat.ui.UiText.locale.language == "es") it.replace(',', '.') else it }

internal fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024)).replace('.', ',')
    else -> "${b shr 20} MB"
}



private fun Color.compositeOn(bg: Color) = androidx.compose.ui.graphics.lerp(bg, copy(alpha = 1f), alpha)


@Composable
private fun ProfileLine(player: Player, ui: UiSettings) {
    var open by remember { mutableStateOf(false) }
    val audiophile = stringResource(R.string.setup_audiophile)
    val essential = stringResource(R.string.setup_essential)
    val name = { p: ListenerProfile -> if (p == ListenerProfile.ESSENTIAL) essential else audiophile }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(LineIcons.You, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        val profile = ui.profile ?: ListenerProfile.AUDIOPHILE
        val tagline = stringResource(if (profile == ListenerProfile.ESSENTIAL) R.string.profile_essential_hint else R.string.profile_audiophile_hint)
        Text(stringResource(R.string.profile_named, name(profile)) + " · " + tagline, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = Nb.muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextAction(stringResource(R.string.change), { open = true }, color = Nb.text)
    }
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false }, containerColor = Nb.sheet,
        title = { Text(stringResource(R.string.profile), color = Nb.text, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.profile_body),
                    fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                Segmented(listOf(audiophile, essential), if (ui.profile == ListenerProfile.ESSENTIAL) 1 else 0, {
                    val p = if (it == 1) ListenerProfile.ESSENTIAL else ListenerProfile.AUDIOPHILE
                    ui.changeProfile(p)
                    player.changeReplayGain(if (p == ListenerProfile.AUDIOPHILE) Player.RgMode.OFF else Player.RgMode.ALBUM)
                })
            }
        },
        confirmButton = { TextAction(stringResource(R.string.done), { open = false }, color = Nb.text) },
    )
}
