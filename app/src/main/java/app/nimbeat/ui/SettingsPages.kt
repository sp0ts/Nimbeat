package app.nimbeat.ui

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
    SubPage("Biblioteca", onBack, step = "02", subtitle = "Vale para todas las fuentes y reordena al instante, sin volver a escanear.") {
        item {
            NbCard(onClick = onSources, color = Nb.bg, padding = 12.dp, modifier = Modifier.border(1.dp, Nb.selected, RoundedCornerShape(14.dp))) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(LineIcons.Cloud, null, tint = Nb.accent, modifier = Modifier.size(18.dp))
                    Text("Organizar por y Portada se eligen en cada fuente, en 01 Fuentes y cuentas.", fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                }
            }
        }
        item {
            OptionCard("Artistas", "Quién aparece en la lista de artistas.") {
                Segmented(listOf("Del álbum", "De cada canción"), if (ui.artistsPerTrack) 1 else 0, { ui.changeArtistsPerTrack(it == 1) })
                OptionNote(if (ui.artistsPerTrack) "Cada artista de cada canción tiene su entrada, también los invitados."
                           else "Un álbum con invitados queda bajo un solo artista. Los invitados lo ven en \"Aparece en\".")
            }
        }
        item { ArtistImageOptions(library, ui) }
        item {
            OptionCard("Al abrir la app", "Qué biblioteca se muestra primero.") {
                Segmented(listOf("Biblioteca unificada", "La última usada"), if (ui.openLastLibrary) 1 else 0, { ui.changeOpenLastLibrary(it == 1) })
                OptionNote("La biblioteca se elige arriba en Biblioteca: Todo o una fuente.")
            }
        }
        item {
            OptionCard("Canciones repetidas", "La misma canción en el teléfono y en la nube.") {
                Segmented(listOf("Unir copias", "Mostrar todas"), if (merge) 0 else 1, {
                    merge = it == 0
                    library.mergeDuplicates = merge
                }, enabled = !regrouping)
                OptionNote(if (merge) "Aparece una vez y suena la copia de mejor calidad; a igual calidad, la del teléfono."
                           else "Cada copia aparece por separado, con su fuente.")
                if (regrouping) Text("Reorganizando…", fontSize = 12.sp, color = Nb.accent)
            }
        }
        item {
            OptionCard("Historial de escucha", "Para Seguir escuchando y Para redescubrir, en Inicio. Solo queda en el teléfono.") {
                Actions {
                    TextAction(if (clearAsk) "¿Seguro? Borrar" else "Borrar el historial", { if (clearAsk) { library.clearHistory(); clearAsk = false } else clearAsk = true }, color = Nb.danger)
                    if (clearAsk) TextAction("No", { clearAsk = false })
                }
            }
        }
        item {
            // D-145: MQA se revisa en segundo plano al agregar canciones; solo se marca lo que es MQA.
            val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
            val scan = (context as? app.nimbeat.NimbeatApp)?.mqaScan
            val st = scan?.state?.collectAsState()?.value
            val counts by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, st?.checked, st?.running) { value = library.analysisCounts() }
            var on by remember { mutableStateOf(scan?.enabled ?: false) }
            OptionCard("MQA", "Al agregar canciones, Nimbeat revisa en segundo plano cuáles son MQA, varias a la vez y sin " +
                "reproducirlas. Las del teléfono se leen directo; de la nube baja solo los primeros megas, y solo con Wi-Fi.") {
                SwitchLine("Revisar MQA al agregar canciones", null, on, { v -> on = v; scan?.enabled = v }, enabled = scan != null)
                Text(counts?.let { (found, left) ->
                    "MQA encontradas: $found · " + when {
                        st?.running == true -> "revisando… faltan $left"
                        left == 0 -> "todo revisado"
                        st?.waitingWifi == true -> "faltan $left de la nube: se revisan con Wi-Fi"
                        else -> "faltan $left"
                    }
                } ?: "…", fontSize = 13.sp, color = Nb.text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnalysisTag(mqa = true)
                    Text("Aparece en el reproductor, las listas y la información de la canción.", fontSize = 12.sp, color = Nb.soft)
                }
            }
        }
    }
}

/** Imagen de los artistas (D-129): respaldo, búsqueda en internet (apagada por defecto) y clave de fanart.tv. */
@Composable
private fun ArtistImageOptions(library: app.nimbeat.library.Library, ui: UiSettings) {
    val web by library.artistWeb.collectAsState()
    val st by library.artistImages.collectAsState()
    OptionCard("Imagen de los artistas", "Lo que elijas a mano en la página de un artista (un álbum suyo o una foto) pasa siempre delante.") {
        val opts = ArtistFallback.entries
        Segmented(opts.map { it.label }, ui.artistFallback.ordinal, { ui.changeArtistFallback(opts[it]) })
        OptionNote("Si no hay imagen elegida ni de internet: " + when (ui.artistFallback) {
            ArtistFallback.LAST -> "la portada de su álbum más nuevo."
            ArtistFallback.MOSAIC2 -> "sus dos álbumes más nuevos, en mitades."
            ArtistFallback.MOSAIC4 -> "sus cuatro álbumes más nuevos, en cuadrícula."
        })
        SwitchLine("Buscar en internet",
            "Envía los nombres de tus artistas y algunos títulos de canciones a MusicBrainz y Wikidata (y a fanart.tv si pones tu clave). " +
                "Solo se acepta un artista si tiene un álbum con una canción igual a una tuya.",
            web, { library.artistWebEnabled = it })
        if (web) {
            Text(
                when {
                    st.running -> "Buscando: ${thousands(st.done)} de ${thousands(st.total)} · ${thousands(st.found)} con foto" +
                        (if (st.skipped > 0) " · ${thousands(st.skipped)} para después" else "")
                    st.error != null -> "Se detuvo (${st.error}). Lo que falta se busca la próxima vez o con Buscar de nuevo."
                    st.total > 0 -> "Listo: ${thousands(st.found)} fotos nuevas de ${thousands(st.total - st.skipped)} artistas revisados." +
                        (if (st.skipped > 0) " ${thousands(st.skipped)} quedaron para la próxima vez (servicio saturado)." else "")
                    else -> "Al día. Los artistas nuevos se buscan al terminar cada escaneo."
                },
                fontSize = 12.sp, lineHeight = 17.sp, color = if (st.error != null) Nb.warn else Nb.soft,
            )
            FanartKeyField(library)
            Actions {
                if (!st.running && (st.error != null || st.skipped > 0)) TextAction("Buscar lo que falta", { library.refreshArtistImages() })
                TextAction("Buscar todo de nuevo", { library.refreshArtistImages(again = true) }, enabled = !st.running)
            }
        }
    }
}

/** Clave personal de fanart.tv (opcional): mejores fotos. Se guarda cifrada en el teléfono. */
@Composable
private fun FanartKeyField(library: app.nimbeat.library.Library) {
    var saved by remember { mutableStateOf(library.fanartKey != null) }
    var text by remember { mutableStateOf("") }
    Text("Clave de fanart.tv (opcional)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    if (saved) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Guardada en el teléfono. Se usa antes que Wikidata.", fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
            TextAction("Quitar", { library.fanartKey = null; saved = false }, color = Nb.danger)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().height(44.dp).background(Nb.bg, RoundedCornerShape(12.dp)).border(1.dp, Nb.selected, RoundedCornerShape(12.dp))
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Tu clave personal", fontSize = 14.sp, color = Nb.muted)
                BasicTextField(text, { text = it.trim().take(64) }, singleLine = true, textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = Nb.text),
                    cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Clave de fanart.tv" })
            }
            TextAction("Guardar", { library.fanartKey = text; text = ""; saved = true }, enabled = text.length >= 8)
        }
        OptionNote("Se pide gratis en fanart.tv (Profile › API key). Sin clave se usan las fotos de Wikidata.")
    }
}

// ---------------------------------------------------------------- 04 Reproducción

private val PAUSE_LABELS = mapOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 0 to "Nunca")

@Composable
internal fun PlaybackPage(library: app.nimbeat.library.Library, player: Player, onBack: () -> Unit) {
    SubPage("Reproducción", onBack, step = "04") {
        item {
            OptionCard("Gapless", "Las canciones seguidas suenan sin silencio entre ellas, también entre formatos iguales de fuentes distintas.", badge = "Siempre") {}
        }
        item {
            val opts = Player.LONG_PAUSE_OPTIONS
            OptionCard("Pausa larga", "Tras este tiempo en pausa se cierra la salida para ahorrar batería. Al reanudar sigue en el mismo punto.") {
                Segmented(opts.map { PAUSE_LABELS.getValue(it) }, opts.indexOf(player.longPauseMinutes).coerceAtLeast(0), { player.setLongPause(opts[it]) })
                if (player.longPauseMinutes == 0) OptionNote("La salida queda abierta mientras la app esté en pausa. En Exclusivo el teléfono sigue despierto.")
            }
        }
        item {
            OptionCard("Otras apps y llamadas", null) {
                SwitchLine("Pausar si otra app empieza a sonar", "Si se apaga, Nimbeat sigue sonando junto con la otra app.",
                    player.pauseOnOtherApp, player::changePauseOnOtherApp)
                SwitchLine("Retomar tras una llamada", "También tras el asistente o un video corto.",
                    player.resumeAfterInterruption, player::changeResumeAfterInterruption)
                SwitchLine("Pausar al desconectar", "Audífonos, Bluetooth o el DAC en Compartido y Sistema, para no seguir por el altavoz.",
                    player.pauseOnDisconnect, player::changePauseOnDisconnect)
            }
        }
        item {
            var quality by remember { mutableStateOf(library.preferQuality) }
            OptionCard("Copia que suena", "Si la misma canción está en el teléfono y en la nube (D-53).") {
                Segmented(listOf("La del teléfono", "La de mejor calidad"), if (quality) 1 else 0, { quality = it == 1; library.preferQuality = quality })
                OptionNote(if (quality) "Suena la de mejor calidad aunque esté en la nube; a igual calidad, la del teléfono."
                           else "Suena la copia del teléfono o la descargada, sin gastar datos. La de la nube solo si no hay otra.")
            }
        }
        item {
            OptionCard("ReplayGain", "Iguala el volumen entre canciones con las etiquetas de ganancia de los archivos. No hace falta volver a escanear.") {
                val modes = Player.RgMode.entries
                Segmented(modes.map { it.label }, player.rgMode.ordinal, { player.changeReplayGain(mode = modes[it]) })
                OptionNote(when (player.rgMode) {
                    Player.RgMode.OFF -> "Apagado: el volumen de cada archivo queda como viene (bit-perfect)."
                    Player.RgMode.TRACK -> "Cada canción a un volumen parecido. Activarlo quita el bit-perfect."
                    Player.RgMode.ALBUM -> "Cada álbum a un volumen parecido, respetando las diferencias dentro del álbum. Quita el bit-perfect."
                    Player.RgMode.AUTO -> "El del álbum si escuchas un álbum en orden; el de cada canción en aleatorio o con canciones sueltas" +
                        (if (player.albumInOrder()) " (ahora: álbum)." else " (ahora: canción).") + " Quita el bit-perfect."
                })
                if (player.rgMode != Player.RgMode.OFF) {
                    Text("Canciones sin etiquetas", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    val opts = listOf(0.0, -3.0, -6.0, -9.0)
                    Segmented(opts.map { if (it == 0.0) "0 dB" else "−${(-it).toInt()} dB" }, opts.indexOf(player.rgUntaggedDb).coerceAtLeast(0),
                        { player.changeReplayGain(untaggedDb = opts[it]) })
                    SwitchLine("Evitar saturación", "Si subir la ganancia haría saturar el pico, sube solo hasta el límite.",
                        player.rgPreventClip, { player.changeReplayGain(preventClip = it) })
                    OptionNote("Se aplica en un segundo (lo que ya estaba en la cola sigue igual). No se aplica al DSD nativo ni al DoP.")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 05 Motor

@Composable
internal fun EnginePage(onBack: () -> Unit) {
    SubPage("Motor", onBack, step = "05", stepColor = Nb.good,
        subtitle = "Lo que hace Nimbeat con la señal antes de entregarla a la salida. La ruta de señal de Reproduciendo muestra qué pasó con cada canción.") {
        item {
            OptionCard("Remuestreo", "Solo cuando la salida no acepta la frecuencia del archivo. Lo hace soxr en calidad muy alta, para que Android no vuelva a remuestrear.", badge = "Automático") {}
        }
        item {
            OptionCard("DSD a PCM", "Solo cuando el DAC no acepta DSD (ni nativo ni DoP), con volumen en software, o en Compartido y Sistema.", badge = "Automático") {}
        }
        item {
            OptionCard("Volumen digital", "Cuando el DAC no acepta volumen por USB: en 64 bits con dither. Al 100 % la señal pasa sin tocar.", badge = "Automático") {}
        }
        item {
            OptionCard("Filtro de remuestreo y dither", "Elegir el filtro de soxr y el tipo de dither.", soon = "Fase 5") {
                Segmented(listOf("Muy alta", "Fase lineal", "Fase mínima"), 0, {})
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
    SubPage("Apariencia", onBack) {
        item {
            OptionCard("Tema", "Claro, oscuro o el que use el teléfono.") {
                Segmented(listOf("Sistema", "Claro", "Oscuro"), ui.themeMode.ordinal, { ui.changeThemeMode(ThemeMode.entries[it]) })
            }
        }
        item {
            OptionCard("Color de reposo", "Tiñe el fondo cuando no suena nada o cuando el color de la portada está apagado.") {
                Palettes.all.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p -> PaletteSwatch(p, p.id == ui.paletteId, Modifier.weight(1f)) { ui.setPalette(p) } }
                    }
                }
            }
        }
        item {
            OptionCard("Color según la portada", "El fondo se tiñe con la portada que suena, siempre con texto legible.") {
                SwitchLine("Teñir con la portada", "Las portadas en blanco y negro dejan el color de reposo.",
                    ui.coverColor, ui::changeCoverColor)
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
    SubPage("Diagnóstico", onBack, subtitle = "Si algo suena mal o falla, el informe ayuda a encontrar la causa.") {
        item {
            OptionCard("Informe", "El DAC, la salida, la ruta de señal y lo último que pasó. No incluye tus cuentas ni tus archivos.") {
                Actions {
                    TextAction("Copiar informe", onCopy)
                    TextAction("Compartir", onShare)
                }
            }
        }
        player.live?.let { live -> item { OptionCard("En vivo", null) { MonoBlock(live.line) } } }
        item {
            OptionCard("Salida directa del teléfono", "Prueba si el Quad DAC de LG (G7, V50) puede recibir el audio sin el mezclador de Android. Android 9 a 11.", badge = "PRUEBA") {
                Actions { TextAction("Abrir prueba", onDirectProbe) }
            }
        }
        item {
            OptionCard("Registro", "${player.log.size} eventos de esta sesión.") {
                Actions { TextAction(if (showLog) "Ocultar registro" else "Ver registro", { showLog = !showLog }) }
                if (showLog) player.log.asReversed().take(40).forEach { MonoBlock(it) }
            }
        }
        if (tidalLog.isNotEmpty()) item {
            OptionCard("Tidal", "${tidalLog.size} eventos: login, sincronización y reproducción. No incluye tokens ni tu contraseña.") {
                Actions { TextAction(if (showTidal) "Ocultar registro" else "Ver registro", { showTidal = !showTidal }) }
                if (showTidal) tidalLog.asReversed().take(40).forEach { MonoBlock(it) }
            }
        }
    }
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
    SubPage("Acerca de", onBack) {
        item {
            NbCard {
                NimbeatLogo(Modifier.size(56.dp))
                Text("Nimbeat", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                Text(BuildConfig.VERSION_NAME, fontFamily = Mono, fontSize = 12.sp, color = Nb.soft)
                Text("Reproductor para tu música del teléfono y la nube, con salida bit-perfect a DAC USB y DSD.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                Actions { TextAction(androidx.compose.ui.res.stringResource(app.nimbeat.R.string.setup_run_again), onSetup) }
            }
        }
        item { SectionLabel("Licencias de terceros", Modifier.padding(top = 4.dp)) }
        LICENSES.forEach { (name, text) ->
            item {
                NbCard(spacing = 2.dp, padding = 14.dp) {
                    Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
                }
            }
        }
    }
}

private val LICENSES = listOf(
    "FFmpeg 8.0.4" to "LGPL 2.1 o posterior. Sin componentes GPL ni nonfree, enlazado de forma dinámica.",
    "libsoxr 0.1.3" to "LGPL 2.1 o posterior, enlazado de forma dinámica.",
    "libopus 1.5.2" to "BSD de 3 cláusulas. Dentro de FFmpeg, para las descargas en Bajo espacio.",
    "Mod Aurora / Aurora" to "Apache 2.0. Lector de etiquetas y cliente de Dropbox portados, con la atribución en cada archivo.",
    "Hanken Grotesk y JetBrains Mono" to "SIL Open Font License 1.1.",
    "AndroidX, Jetpack Compose, Room, Media3 y OkHttp" to "Apache 2.0.",
    "HiddenApiBypass (LSPosed)" to "Apache License 2.0. Para leer y cambiar el códec Bluetooth.",
)

