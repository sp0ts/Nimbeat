package app.nimbeat.ui

import app.nimbeat.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import app.nimbeat.library.Library
import app.nimbeat.player.Player

/** Las páginas de Ajustes: los ocho grupos de You (D-272), con sus páginas de detalle, y las fuentes. */
sealed interface SettingsPage {
    data object Main : SettingsPage
    data object Sources : SettingsPage
    data class Source(val id: Long) : SettingsPage
    /** 01 › Tidal (D-132) y su inicio de sesión. */
    data object Tidal : SettingsPage
    /** Una hoja, no una página: la abre [Connect], como [ConnectServer] y [AddNetwork]. */
    data object TidalLogin : SettingsPage
    /** La página web de Tidal, a pantalla completa (D-277). */
    data object TidalWeb : SettingsPage
    /** 01 › Conectar un servidor (D-135); con [sourceId], volver a iniciar sesión en uno ya agregado. */
    data class ConnectServer(val sourceId: Long? = null) : SettingsPage
    /** 01 › Agregar carpeta de red (D-135); con [sourceId], volver a pedir la clave. */
    data class AddNetwork(val sourceId: Long? = null) : SettingsPage
    data object Library : SettingsPage
    data object Storage : SettingsPage
    data object Playback : SettingsPage
    /** [unfolded]: con las opciones a la vista también en Essential (se llega así desde el buscador). */
    data class Advanced(val unfolded: Boolean = false) : SettingsPage
    /** [unfold]: el tipo de salida que llega a la vista aunque esté plegado (se llega así desde el buscador). */
    data class Outputs(val unfold: String? = null) : SettingsPage
    data object Dac : SettingsPage
    data object Equalizer : SettingsPage
    data object AutoEq : SettingsPage
    data object Appearance : SettingsPage
    data object Diagnostics : SettingsPage
    data object DirectProbe : SettingsPage
    data object Permissions : SettingsPage
    data object About : SettingsPage
    data object Licenses : SettingsPage
    data object Lyrics : SettingsPage
    data object History : SettingsPage
}

@Composable
fun SettingsHost(library: Library, player: Player, ui: UiSettings, nav: Navigation, onCopy: () -> Unit, onShare: () -> Unit, actions: SongActions) {
    val connect = rememberConnect(library, nav::pushSettings)
    val open: (SettingsPage) -> Unit = connect::open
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
        SettingsPage.Sources -> SourcesPage(library, back, open, onSetup = ui::openSetup)
        is SettingsPage.Source -> SourcePage(library, page.id, back, open)
        SettingsPage.Tidal -> TidalSettingsPage(library, back, onLogin = { open(SettingsPage.TidalLogin) }, onWeb = { open(SettingsPage.TidalWeb) })
        SettingsPage.TidalWeb -> TidalWebPage(library, back, onDone = back, onCode = { back(); connect.tidalCode() })
        // Son hojas: nunca quedan como página. Si algo las abriera así, se muestra la hoja sobre la página anterior.
        SettingsPage.TidalLogin, is SettingsPage.ConnectServer, is SettingsPage.AddNetwork -> LaunchedEffect(page) { back(); open(page) }
        SettingsPage.Library -> LibrarySettingsPage(library, ui, back, onSources = { open(SettingsPage.Sources) })
        SettingsPage.Storage -> StoragePage(library, back)
        SettingsPage.Playback -> PlaybackPage(library, player, back)
        is SettingsPage.Advanced -> AdvancedPage(player, ui, page.unfolded, back, open)
        is SettingsPage.Outputs -> OutputsPage(player, back, onEqualizer = { open(SettingsPage.Equalizer) }, onDac = { open(SettingsPage.Dac) }, unfold = page.unfold)
        SettingsPage.Dac -> DacPage(player, back)
        SettingsPage.Equalizer -> EqualizerPage(player, back, onAutoEq = { open(SettingsPage.AutoEq) })
        SettingsPage.AutoEq -> AutoEqPage(player, back)
        SettingsPage.Appearance -> AppearancePage(ui, back)
        SettingsPage.Diagnostics -> DiagnosticsPage(player, library.tidal.diagnostics.collectAsState().value, back, onCopy, onShare,
            onDirectProbe = { open(SettingsPage.DirectProbe) },
            blocks = library.tidal.blockProbe.collectAsState().value.takeIf { library.tidal.state.collectAsState().value.connected },
            onBlocks = { library.tidal.probeBlocks() })
        SettingsPage.DirectProbe -> {
            val context = LocalContext.current.applicationContext
            val probe = (context as? app.nimbeat.NimbeatApp)?.directProbe ?: remember { app.nimbeat.player.DirectProbeRunner(context) }
            DirectProbePage(probe, player, back)
        }
        SettingsPage.Permissions -> PermissionsPage(library, player, back)
        SettingsPage.About -> AboutPage(back, onLicenses = { open(SettingsPage.Licenses) }, onSetup = { ui.openSetup() })
        SettingsPage.Licenses -> LicensesPage(back)
        SettingsPage.Lyrics -> LyricsSettingsPage(library, back)
        SettingsPage.History -> ListeningHistoryPage(library, actions, back)
    }
}

/** Una entrada del buscador de ajustes: dónde está y con qué palabras se encuentra. */
internal class SettingsEntry(val title: String, val where: String, val words: String, val page: SettingsPage)

/**
 * El índice en el idioma de la interfaz: el título y el lugar son los de la fila; las palabras clave van en los dos
 * idiomas. Lo que está en Advanced llega desplegado aunque el perfil sea Essential, y «En tu red», aunque esté plegado.
 */
internal fun settingsIndex(): List<SettingsEntry> {
    val sources = str(R.string.you_sources_title)
    val playback = str(R.string.node_playback)
    val sound = str(R.string.group_sound_outputs)
    val library = str(R.string.tab_library)
    val storage = str(R.string.node_storage)
    val lyrics = str(R.string.panel_lyrics)
    val look = str(R.string.group_appearance_language)
    val advanced = str(R.string.advanced)
    val about = str(R.string.about)
    val unfolded = SettingsPage.Advanced(unfolded = true)
    return listOf(
        SettingsEntry(str(R.string.idx_add_phone_folder), sources, "fuente local almacenamiento escanear local storage phone scan folder", SettingsPage.Sources),
        SettingsEntry(str(R.string.play_start_dropbox), sources, "nube cuenta login escanear actualizar cloud account sign in scan refresh", SettingsPage.Sources),
        SettingsEntry(str(R.string.srv_connect_server), sources, "navidrome subsonic airsonic gonic jellyfin plex servidor propio streaming own server", SettingsPage.ConnectServer()),
        SettingsEntry(str(R.string.sources_add_network), sources, "nas smb samba windows compartida sftp ssh ftp webdav nextcloud red casa nas shared network home folder", SettingsPage.AddNetwork()),
        SettingsEntry("Tidal", sources, "streaming cuenta conectar me gusta favoritos calidad hi-res sincronizar account connect likes favorites quality", SettingsPage.Tidal),
        SettingsEntry(str(R.string.idx_organize), sources, "carpetas etiquetas tags rapido folders tags fast", SettingsPage.Sources),
        SettingsEntry(str(R.string.idx_cover_source), sources, "cover caratula imagen arte artwork image art", SettingsPage.Sources),

        SettingsEntry(str(R.string.pb_gapless), playback, "sin pausa encadenar gapless silencio silence", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_copy), playback, "copia duplicados calidad telefono nube preferir copy quality phone cloud prefer", SettingsPage.Playback),
        SettingsEntry(str(R.string.replaygain), playback, "normalizar volumen ganancia normalize loudness replay gain volume", SettingsPage.Playback),
        SettingsEntry(str(R.string.idx_replaygain_untagged), playback, "replaygain etiquetas volumen tags volume", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_rg_avoid_clip), playback, "replaygain saturar distorsion pico clip distortion peak", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_other_apps), playback, "otras apps foco audio pausar notificaciones other apps audio focus pause notifications", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_resume_call), playback, "llamada retomar interrupcion call resume interruption", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_pause_unplug), playback, "audifonos bluetooth desconectar headphones disconnect unplug", SettingsPage.Playback),
        SettingsEntry(str(R.string.pb_long_pause), playback, "bateria pausa cerrar salida minutos battery sleep timer pause close output minutes", SettingsPage.Playback),

        SettingsEntry(str(R.string.idx_output_mode), sound, "exclusivo compartido sistema automatico usb dac bit perfect exclusive shared system automatic", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.volume), sound, "volumen dac software exclusivo volume software exclusive", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.idx_dsd_dop), sound, "dsd dop nativo native", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.dac_reduce_bits), sound, "dac exclusivo profundidad dither 16 24 bit exclusive depth", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.idx_dac_settings), sound, "perfil perfiles dispositivo dac olvidar profile profiles device forget", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.idx_rename_output), sound, "renombrar nombre salida altavoz audifonos rename name output speaker headphones", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.out_bt_codec), sound, "ldac aptx aac sbc audifonos inalambricos wireless headphones codec", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.idx_cast), sound, "chromecast cast dlna upnp red wifi parlante televisor tv reproducir en otro equipo network speaker tv play on another device", SettingsPage.Outputs(NET_OUTPUTS)),
        SettingsEntry(str(R.string.sound_dsd_native), sound, "dsd nativo procesar ecualizador process equalizer", SettingsPage.Outputs()),
        SettingsEntry(str(R.string.equalizer), sound, "eq gráfico paramétrico bandas graves agudos preset curva eq graphic parametric bands bass treble curve", SettingsPage.Equalizer),
        SettingsEntry("AutoEQ", sound, "audifonos corrección autoeq importar equalizer apo parametric headphones correction import", SettingsPage.Equalizer),
        SettingsEntry(str(R.string.crossfeed), sound, "crossfeed audifonos bs2b mezcla canales headphones mix channels", SettingsPage.Equalizer),
        SettingsEntry(str(R.string.balance), sound, "balance izquierda derecha canal oido left right channel ear", SettingsPage.Equalizer),

        SettingsEntry(str(R.string.idx_artists), library, "artista invitados aparece en featuring artist guests appears on", SettingsPage.Library),
        SettingsEntry(str(R.string.idx_open_library), library, "unificada ultima inicio unified last home start", SettingsPage.Library),
        SettingsEntry(str(R.string.lib_duplicates), library, "duplicados repetidas copias emparejar unir duplicates copies match merge", SettingsPage.Library),
        SettingsEntry("MQA", library, "mqa studio revisar segundo plano master review background", SettingsPage.Library),
        SettingsEntry(str(R.string.idx_artist_images), library, "foto artista mosaico internet musicbrainz wikidata photo artist mosaic online", SettingsPage.Library),
        SettingsEntry(str(R.string.lib_fanart_key), library, "fanart clave api imagen artista key image artist", SettingsPage.Library),
        SettingsEntry(str(R.string.idx_history), str(R.string.tab_you), "historial escuchar reciente seguir escuchando history recent listening", SettingsPage.History),
        SettingsEntry(str(R.string.history_keep), library, "historial privacidad guardar history privacy", SettingsPage.Library),
        SettingsEntry(str(R.string.lib_history_clear), library, "historial borrar clear history privacy", SettingsPage.Library),

        SettingsEntry(str(R.string.storage_cache), storage, "cache streaming espacio gb cache space", SettingsPage.Storage),
        SettingsEntry(str(R.string.idx_offline), storage, "offline descargar avion espacio sin conexion convertir download airplane storage space convert", SettingsPage.Storage),
        SettingsEntry(str(R.string.storage_clear_cache), storage, "cache vaciar borrar espacio clear delete space", SettingsPage.Storage),
        SettingsEntry(str(R.string.idx_dl_quality), storage, "maxima intermedia bajo espacio opus flac convertir tidal maximum medium low space convert", SettingsPage.Storage),

        SettingsEntry(str(R.string.ly_search_lrclib), lyrics, "letra buscar internet lyrics lrc lrclib search online sincronizar sync karaoke", SettingsPage.Lyrics),
        SettingsEntry(str(R.string.ly_use_tidal), lyrics, "letra tidal lyrics", SettingsPage.Lyrics),
        SettingsEntry(str(R.string.ly_text_size), lyrics, "letra tamaño grande lyrics font size large", SettingsPage.Lyrics),
        SettingsEntry(str(R.string.ly_saved), lyrics, "letra guardadas buscar de nuevo cache saved search again", SettingsPage.Lyrics),
        SettingsEntry(str(R.string.ly_how_sync), lyrics, "letra lrc sincronizar karaoke desfase lyrics sync offset", SettingsPage.Lyrics),

        SettingsEntry(str(R.string.theme), look, "tema claro oscuro sistema theme light dark system", SettingsPage.Appearance),
        SettingsEntry(str(R.string.cover_color_switch), look, "color portada acento teñir cover color accent tint", SettingsPage.Appearance),
        SettingsEntry(str(R.string.idle_color), look, "paleta color nocturno medianoche bosque ambar vino grafito oled palette color night midnight forest amber wine graphite", SettingsPage.Appearance),
        SettingsEntry(str(R.string.language_title), look, "idioma español ingles language english spanish", SettingsPage.Appearance),

        SettingsEntry(str(R.string.engine_resample), advanced, "soxr frecuencia khz sample rate resampler frequency", unfolded),
        SettingsEntry(str(R.string.idx_digital_volume), advanced, "volumen software bits filtro software volume bits filter", unfolded),
        SettingsEntry(str(R.string.engine_dsd_pcm), advanced, "dsd dop nativo convertir native convert", unfolded),
        SettingsEntry(str(R.string.out_clock), advanced, "reloj clock fuente avanzado clock source advanced", unfolded),
        SettingsEntry(str(R.string.quad_title), advanced, "quad dac lg hifi directo audifonos cable g7 v50 direct wired", unfolded),
        SettingsEntry(str(R.string.idx_report), advanced, "log error copiar compartir informe cierre log copy share report crash", SettingsPage.Diagnostics),
        SettingsEntry(str(R.string.direct_test), advanced, "quad dac lg hifi directo bit-perfect g7 v50 direct", SettingsPage.DirectProbe),
        SettingsEntry(str(R.string.profile), advanced, "perfil audiofilo esencial profile audiophile essential", unfolded),

        SettingsEntry(str(R.string.perm_title), str(R.string.tab_you), "permisos notificaciones bateria restringida segundo plano almacenamiento carpetas bluetooth dispositivos cercanos permissions notifications battery restricted background storage folders nearby devices", SettingsPage.Permissions),
        SettingsEntry(str(R.string.about_version), about, "version acerca about", SettingsPage.About),
        SettingsEntry(str(R.string.about_licenses), about, "licencia ffmpeg soxr license open source", SettingsPage.Licenses),
        SettingsEntry(str(R.string.setup_run_again), about, "asistente inicio configuracion wizard assistant first run setup", SettingsPage.About),
    )
}

/** "4.318" en español (como siempre); "4,318" en los demás idiomas (E9). */
internal fun thousands(n: Int) = "%,d".format(java.util.Locale.ROOT, n).let { if (app.nimbeat.ui.UiText.locale.language == "es") it.replace(',', '.') else it }

internal fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024)).replace('.', ',')
    else -> "${b shr 20} MB"
}

