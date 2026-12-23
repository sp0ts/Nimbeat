package app.nimbeat.ui

import androidx.compose.ui.res.stringResource
import app.nimbeat.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nimbeat.BuildConfig
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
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
    // You guarda su lugar (desplazamiento y búsqueda) mientras se está en una de sus páginas: «Atrás» vuelve igual (D-134).
    val saved = rememberSaveableStateHolder()
    when (val page = nav.settings.last()) {
        SettingsPage.Main -> saved.SaveableStateProvider("you") {
            YouScreen(library, player, ui, open, onDownloaded = {
                ui.selectLibrary(0)
                LibraryJump.view = LibraryJump.OFFLINE
                nav.openLibrary(Page.Home)
            })
        }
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
internal class SettingsEntry(val title: String, val where: String, val words: String, val page: SettingsPage)

/** El índice en el idioma de la interfaz; las palabras clave quedan en español y la búsqueda también mira título y lugar. */
internal fun settingsIndex() = listOf(
    SettingsEntry(str(R.string.idx_add_phone_folder), str(R.string.you_sources_title), "fuente local almacenamiento escanear local storage phone scan folder", SettingsPage.Sources),
    SettingsEntry(str(R.string.play_start_dropbox), str(R.string.you_sources_title), "nube cuenta login escanear actualizar cloud account sign in scan refresh", SettingsPage.Sources),
    SettingsEntry(str(R.string.srv_connect_server), str(R.string.you_sources_title), "navidrome subsonic airsonic gonic jellyfin plex servidor propio streaming own server", SettingsPage.ConnectServer()),
    SettingsEntry(str(R.string.sources_add_network), str(R.string.you_sources_title), "nas smb samba windows compartida sftp ssh ftp webdav nextcloud red casa nas shared network home folder", SettingsPage.AddNetwork()),
    SettingsEntry(str(R.string.panel_lyrics), str(R.string.panel_lyrics), "letra lyrics lrc lrclib sincronizar karaoke desfase buscar lyrics sync offset search", SettingsPage.Lyrics),
    SettingsEntry("Tidal", str(R.string.you_sources_title), "streaming cuenta conectar me gusta favoritos calidad hi-res sincronizar account connect likes favorites quality", SettingsPage.Tidal),
    SettingsEntry(str(R.string.idx_organize), str(R.string.you_sources_title), "carpetas etiquetas tags rapido folders tags fast", SettingsPage.Sources),
    SettingsEntry(str(R.string.idx_cover_source), str(R.string.you_sources_title), "cover caratula imagen arte artwork image art", SettingsPage.Sources),
    SettingsEntry(str(R.string.idx_artists), str(R.string.tab_library), "artista invitados aparece en featuring artist guests appears on", SettingsPage.Library),
    SettingsEntry(str(R.string.idx_open_library), str(R.string.tab_library), "unificada ultima inicio unified last home start", SettingsPage.Library),
    SettingsEntry(str(R.string.idx_duplicates), str(R.string.tab_library), "duplicados copias emparejar unir duplicates copies match merge", SettingsPage.Library),
        SettingsEntry(str(R.string.idx_history), str(R.string.lib_history), "historial escuchar reciente seguir escuchando history recent listening", SettingsPage.History),
        SettingsEntry(str(R.string.lib_history_clear), str(R.string.tab_library), "historial borrar clear history privacy", SettingsPage.Library),
    SettingsEntry("MQA", str(R.string.tab_library), "mqa studio revisar segundo plano master review background", SettingsPage.Library),
    SettingsEntry(str(R.string.idx_offline), str(R.string.node_storage), "offline descargar avion espacio download airplane storage space", SettingsPage.Storage),
    SettingsEntry(str(R.string.idx_dl_quality), str(R.string.node_storage), "maxima intermedia bajo espacio opus flac convertir tidal maximum medium low space convert", SettingsPage.Storage),
    SettingsEntry(str(R.string.idx_cache_limit), str(R.string.node_storage), "cache streaming espacio vaciar gb cache space clear", SettingsPage.Storage),
    SettingsEntry(str(R.string.idx_long_pause), str(R.string.node_playback), "bateria pausa cerrar salida minutos battery sleep timer pause close output minutes", SettingsPage.Playback),
    SettingsEntry(str(R.string.idx_other_apps), str(R.string.node_playback), "foco audio llamada pausar retomar notificaciones audio focus call pause resume notifications", SettingsPage.Playback),
    SettingsEntry(str(R.string.idx_pause_unplug), str(R.string.node_playback), "audifonos bluetooth desconectar headphones disconnect", SettingsPage.Playback),
    SettingsEntry("Gapless", str(R.string.node_playback), "sin pausa encadenar gapless", SettingsPage.Playback),
    SettingsEntry("ReplayGain", str(R.string.node_playback), "normalizar volumen ganancia normalize loudness replay gain volume", SettingsPage.Playback),
    SettingsEntry(str(R.string.equalizer), str(R.string.group_sound_outputs), "eq gráfico paramétrico bandas graves agudos preset curva eq graphic parametric bands bass treble curve", SettingsPage.Equalizer),
    SettingsEntry("AutoEQ", str(R.string.group_sound_outputs), "audifonos corrección autoeq importar equalizer apo parametric headphones correction import", SettingsPage.Equalizer),
    SettingsEntry("Crossfeed", str(R.string.group_sound_outputs), "crossfeed audifonos bs2b mezcla canales headphones mix channels", SettingsPage.Equalizer),
    SettingsEntry("Balance", str(R.string.group_sound_outputs), "balance izquierda derecha canal oido left right channel ear", SettingsPage.Equalizer),
    SettingsEntry(str(R.string.idx_resampling), str(R.string.advanced), "soxr frecuencia khz sample rate resampler frequency", SettingsPage.Engine),
    SettingsEntry(str(R.string.idx_dsd_pcm), str(R.string.advanced), "dsd dop nativo convertir native convert", SettingsPage.Engine),
    SettingsEntry("Dither", str(R.string.advanced), "volumen software bits software volume bits", SettingsPage.Engine),
    SettingsEntry(str(R.string.idx_output_mode), str(R.string.group_sound_outputs), "exclusivo compartido sistema automatico usb dac bit perfect exclusive shared system automatic", SettingsPage.Outputs),
    SettingsEntry(str(R.string.volume), str(R.string.group_sound_outputs), "volumen dac software exclusivo volume software exclusive", SettingsPage.Outputs),
    SettingsEntry(str(R.string.idx_dsd_dop), str(R.string.group_sound_outputs), "dsd dop nativo native", SettingsPage.Outputs),
    SettingsEntry(str(R.string.idx_dac_clock), str(R.string.group_sound_outputs), "reloj clock fuente avanzado clock source advanced", SettingsPage.Outputs),
    SettingsEntry(str(R.string.idx_cast), str(R.string.group_sound_outputs), "chromecast cast dlna upnp red wifi parlante televisor tv reproducir en otro equipo network speaker tv play on another device", SettingsPage.Outputs),
    SettingsEntry(str(R.string.idx_dac_settings), str(R.string.group_sound_outputs), "perfil perfiles dispositivo dac olvidar profile profiles device forget", SettingsPage.Outputs),
    SettingsEntry(str(R.string.idx_palette), str(R.string.group_appearance_language), "tema color nocturno medianoche bosque ambar vino grafito oled theme color night midnight forest amber wine graphite", SettingsPage.Appearance),
    SettingsEntry(str(R.string.idx_cover_color), str(R.string.group_appearance_language), "color portada acento cover color accent", SettingsPage.Appearance),
    SettingsEntry(str(R.string.idx_lib_picker), str(R.string.group_appearance_language), "fuentes botones menu desplegable fonts buttons menu", SettingsPage.Appearance),
    SettingsEntry(str(R.string.idx_report), str(R.string.advanced), "log error copiar compartir informe log copy share report", SettingsPage.Diagnostics),
    SettingsEntry(str(R.string.idx_quad_probe), str(R.string.advanced), "quad dac lg hifi directo bit-perfect g7 v50 direct", SettingsPage.DirectProbe),
    SettingsEntry(str(R.string.idx_version), str(R.string.about), "version licencia ffmpeg soxr version license", SettingsPage.About),
)

/** Advanced: las herramientas de motor y diagnóstico que antes eran nodos 05 y mosaicos de "La app". */
@Composable
private fun AdvancedPage(onBack: () -> Unit, open: (SettingsPage) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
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

/** "4.318" en español (como siempre); "4,318" en los demás idiomas (E9). */
internal fun thousands(n: Int) = "%,d".format(java.util.Locale.ROOT, n).let { if (app.nimbeat.ui.UiText.locale.language == "es") it.replace(',', '.') else it }

internal fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024)).replace('.', ',')
    else -> "${b shr 20} MB"
}

