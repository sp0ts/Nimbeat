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
    data object Outputs : SettingsPage
    data object Equalizer : SettingsPage
    data object AutoEq : SettingsPage
    data object Appearance : SettingsPage
    data object Diagnostics : SettingsPage
    data object DirectProbe : SettingsPage
    data object About : SettingsPage
    data object Lyrics : SettingsPage
}

@Composable
fun SettingsHost(library: Library, player: Player, ui: UiSettings, nav: Navigation, onCopy: () -> Unit, onShare: () -> Unit) {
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
        SettingsPage.Outputs -> OutputsPage(player, back, onEqualizer = { open(SettingsPage.Equalizer) })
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
    }
}

/** Una entrada del buscador de ajustes: dónde está y con qué palabras se encuentra. */
private class Entry(val title: String, val where: String, val words: String, val page: SettingsPage)

/** El índice en el idioma de la interfaz; las palabras clave quedan en español y la búsqueda también mira título y lugar. */
private fun settingsIndex() = listOf(
    Entry(str(R.string.idx_add_phone_folder), "01 " + str(R.string.node_sources), "fuente local almacenamiento escanear local storage phone scan folder", SettingsPage.Sources),
    Entry(str(R.string.play_start_dropbox), "01 " + str(R.string.node_sources), "nube cuenta login escanear actualizar cloud account sign in scan refresh", SettingsPage.Sources),
    Entry(str(R.string.srv_connect_server), "01 " + str(R.string.node_sources), "navidrome subsonic airsonic gonic jellyfin plex servidor propio streaming own server", SettingsPage.ConnectServer()),
    Entry(str(R.string.sources_add_network), "01 " + str(R.string.node_sources), "nas smb samba windows compartida sftp ssh ftp webdav nextcloud red casa nas shared network home folder", SettingsPage.AddNetwork()),
    Entry(str(R.string.panel_lyrics), str(R.string.idx_the_app), "letra lyrics lrc lrclib sincronizar karaoke desfase buscar lyrics sync offset search", SettingsPage.Lyrics),
    Entry("Tidal", "01 " + str(R.string.node_sources), "streaming cuenta conectar me gusta favoritos calidad hi-res sincronizar account connect likes favorites quality", SettingsPage.Tidal),
    Entry(str(R.string.idx_organize), "01 " + str(R.string.node_sources) + " › " + str(R.string.idx_one_source), "carpetas etiquetas tags rapido folders tags fast", SettingsPage.Sources),
    Entry(str(R.string.idx_cover_source), "01 " + str(R.string.node_sources) + " › " + str(R.string.idx_one_source), "cover caratula imagen arte artwork image art", SettingsPage.Sources),
    Entry(str(R.string.idx_artists), "02 " + str(R.string.tab_library), "artista invitados aparece en featuring artist guests appears on", SettingsPage.Library),
    Entry(str(R.string.idx_open_library), "02 " + str(R.string.tab_library), "unificada ultima inicio unified last home start", SettingsPage.Library),
    Entry(str(R.string.idx_duplicates), "02 " + str(R.string.tab_library), "duplicados copias emparejar unir duplicates copies match merge", SettingsPage.Library),
    Entry(str(R.string.idx_history), "02 " + str(R.string.tab_library), "historial borrar seguir escuchando privacidad history clear keep listening privacy", SettingsPage.Library),
    Entry("MQA", "02 " + str(R.string.tab_library), "mqa studio revisar segundo plano master review background", SettingsPage.Library),
    Entry(str(R.string.idx_offline), "03 " + str(R.string.node_storage), "offline descargar avion espacio download airplane storage space", SettingsPage.Storage),
    Entry(str(R.string.idx_dl_quality), "03 " + str(R.string.node_storage), "maxima intermedia bajo espacio opus flac convertir tidal maximum medium low space convert", SettingsPage.Storage),
    Entry(str(R.string.idx_cache_limit), "03 " + str(R.string.node_storage), "cache streaming espacio vaciar gb cache space clear", SettingsPage.Storage),
    Entry(str(R.string.idx_long_pause), "04 " + str(R.string.node_playback), "bateria pausa cerrar salida minutos battery sleep timer pause close output minutes", SettingsPage.Playback),
    Entry(str(R.string.idx_other_apps), "04 " + str(R.string.node_playback), "foco audio llamada pausar retomar notificaciones audio focus call pause resume notifications", SettingsPage.Playback),
    Entry(str(R.string.idx_pause_unplug), "04 " + str(R.string.node_playback), "audifonos bluetooth desconectar headphones disconnect", SettingsPage.Playback),
    Entry("Gapless", "04 " + str(R.string.node_playback), "sin pausa encadenar gapless", SettingsPage.Playback),
    Entry("ReplayGain", "04 " + str(R.string.node_playback), "normalizar volumen ganancia normalize loudness replay gain volume", SettingsPage.Playback),
    Entry(str(R.string.equalizer), "06 " + str(R.string.equalizer), "eq gráfico paramétrico bandas graves agudos preset curva eq graphic parametric bands bass treble curve", SettingsPage.Equalizer),
    Entry("AutoEQ", "06 " + str(R.string.equalizer), "audifonos corrección autoeq importar equalizer apo parametric headphones correction import", SettingsPage.Equalizer),
    Entry("Crossfeed", "06 " + str(R.string.equalizer), "crossfeed audifonos bs2b mezcla canales headphones mix channels", SettingsPage.Equalizer),
    Entry("Balance", "06 " + str(R.string.equalizer), "balance izquierda derecha canal oido left right channel ear", SettingsPage.Equalizer),
    Entry(str(R.string.idx_resampling), "05 " + str(R.string.node_engine), "soxr frecuencia khz sample rate resampler frequency", SettingsPage.Engine),
    Entry(str(R.string.idx_dsd_pcm), "05 " + str(R.string.node_engine), "dsd dop nativo convertir native convert", SettingsPage.Engine),
    Entry("Dither", "05 " + str(R.string.node_engine), "volumen software bits software volume bits", SettingsPage.Engine),
    Entry(str(R.string.idx_output_mode), "07 " + str(R.string.node_outputs), "exclusivo compartido sistema automatico usb dac bit perfect exclusive shared system automatic", SettingsPage.Outputs),
    Entry(str(R.string.volume), "07 " + str(R.string.node_outputs), "volumen dac software exclusivo volume software exclusive", SettingsPage.Outputs),
    Entry(str(R.string.idx_dsd_dop), "07 " + str(R.string.node_outputs), "dsd dop nativo native", SettingsPage.Outputs),
    Entry(str(R.string.idx_dac_clock), "07 " + str(R.string.node_outputs), "reloj clock fuente avanzado clock source advanced", SettingsPage.Outputs),
    Entry(str(R.string.idx_cast), "07 " + str(R.string.node_outputs), "chromecast cast dlna upnp red wifi parlante televisor tv reproducir en otro equipo network speaker tv play on another device", SettingsPage.Outputs),
    Entry(str(R.string.idx_dac_settings), "07 " + str(R.string.node_outputs), "perfil perfiles dispositivo dac olvidar profile profiles device forget", SettingsPage.Outputs),
    Entry(str(R.string.idx_palette), str(R.string.setup_look), "tema color nocturno medianoche bosque ambar vino grafito oled theme color night midnight forest amber wine graphite", SettingsPage.Appearance),
    Entry(str(R.string.idx_cover_color), str(R.string.setup_look), "color portada acento cover color accent", SettingsPage.Appearance),
    Entry(str(R.string.idx_lib_picker), str(R.string.setup_look), "fuentes botones menu desplegable fonts buttons menu", SettingsPage.Appearance),
    Entry(str(R.string.idx_report), str(R.string.idx_diagnostics), "log error copiar compartir informe log copy share report", SettingsPage.Diagnostics),
    Entry(str(R.string.idx_quad_probe), str(R.string.idx_direct_out), "quad dac lg hifi directo bit-perfect g7 v50 direct", SettingsPage.DirectProbe),
    Entry(str(R.string.idx_version), str(R.string.idx_about), "version licencia ffmpeg soxr version license", SettingsPage.About),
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
    val cacheLimit = library.streamCacheLimitMb shl 20

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { ScreenTitle(stringResource(R.string.tab_you)) }
        // El perfil del asistente, visible y cambiable sin repetirlo (D-163, Y-3).
        item { ProfileLine(player, ui) }
        item { Spacer(Modifier.height(14.dp)); SearchField(query, { query = it }, stringResource(R.string.you_search_hint)) }
        if (q.isNotBlank()) {
            item { SectionLabel(stringResource(if (hits.isEmpty()) R.string.no_results else R.string.results)) }
            items(hits, key = { it.title }) { e ->
                NbCard(onClick = { open(e.page) }, padding = 14.dp, spacing = 2.dp, modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(e.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text(e.where, fontSize = 12.sp, color = Nb.soft)
                }
            }
            return@LazyColumn
        }
        item {
            Spacer(Modifier.height(14.dp))
            OutputTile(player) { open(SettingsPage.Outputs) }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(stringResource(R.string.tab_library), Modifier.weight(1f).fillMaxHeight(), onClick = { open(SettingsPage.Sources) }) {
                    Text(thousands(count), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text(pluralStringResource(R.plurals.songs_word, count) + " · " + pluralStringResource(R.plurals.sources, sources.size, sources.size), fontSize = 12.sp, color = Nb.soft)
                }
                // "Música descargada" arriba (D-163, Y-2); la caché y los límites quedan en 03 Almacenamiento.
                Tile(stringResource(R.string.you_downloaded), Modifier.weight(1f).fillMaxHeight(), onClick = { open(SettingsPage.Storage) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Ring(if (cacheLimit > 0) cacheUsed.toFloat() / cacheLimit else 0f)
                        Column {
                            Text(thousands(usage.files), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                            Text(stringResource(R.string.you_offline_bytes, bytes(usage.bytes)), fontSize = 11.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        item { SectionLabel(stringResource(R.string.you_chain)) }
        item {
            val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
            val addHint = stringResource(R.string.node_sources_hint)
            val nodes = listOf(
                Node("01", stringResource(R.string.node_sources), sources.map { kindName(it.kind) }.distinct().joinToString().ifEmpty { addHint }, SettingsPage.Sources),
                Node("02", stringResource(R.string.tab_library), stringResource(R.string.node_library_hint), SettingsPage.Library),
                Node("03", stringResource(R.string.node_storage), stringResource(R.string.node_storage_hint, bytes(usage.bytes), bytes(cacheUsed), library.streamCacheLimitMb / 1024), SettingsPage.Storage),
                Node("04", stringResource(R.string.node_playback), stringResource(R.string.node_playback_hint), SettingsPage.Playback),
                Node("05", stringResource(R.string.node_engine), stringResource(R.string.node_engine_hint), SettingsPage.Engine, Nb.good),
                Node("06", stringResource(R.string.panel_eq), eqSummary(player), SettingsPage.Equalizer, if (player.dsp.active) Nb.accent else Nb.good),
                Node("07", stringResource(R.string.node_outputs), player.target?.let { stringResource(R.string.search_in, player.nameOf(it)) } ?: (player.deviceLabel + if (player.deviceKey != Player.PHONE) " · ${player.output.label}" else ""), SettingsPage.Outputs, Nb.good),
            )
            Column { nodes.forEachIndexed { i, n -> ChainNode(n, last = i == nodes.lastIndex, greenLine = i >= 4) { n.page?.let(open) } } }
        }
        item { SectionLabel(stringResource(R.string.you_the_app)) }
        item {
            val apps = listOf(
                AppItem(stringResource(R.string.appearance), Nb.palette.name, SettingsPage.Appearance),
                AppItem(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_hint), SettingsPage.Diagnostics),
                AppItem(stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_hint), null),
                AppItem(stringResource(R.string.about), stringResource(R.string.about_hint, BuildConfig.VERSION_NAME), SettingsPage.About),
                AppItem(stringResource(R.string.panel_lyrics), lyricsSummary(library), SettingsPage.Lyrics),
                AppItem("Android Auto", stringResource(R.string.android_auto_hint), null),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { a ->
                            Tile(null, Modifier.weight(1f).alpha(if (a.page == null) 0.6f else 1f), onClick = a.page?.let { p -> { open(p) } }, padding = 12.dp) {
                                Text(a.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                                Text(a.detail, fontSize = 11.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.profile_named, name(ui.profile ?: ListenerProfile.AUDIOPHILE)), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Nb.muted)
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
