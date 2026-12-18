package app.nimbeat.ui

import app.nimbeat.R

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.player.AutoEq
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

// ---------------------------------------------------------------- 06 Ecualizador (fase 5, D-126)

private const val RANGE_DB = 15.0

/** x (0..1) de una frecuencia en la escala de 20 Hz a 20 kHz. */
private fun xOf(f: Double) = (log10(f / 20.0) / 3.0).coerceIn(0.0, 1.0)
private fun fOf(x: Double) = 20.0 * 1000.0.pow(x.coerceIn(0.0, 1.0))

/**
 * La curva de respuesta en vivo: rejilla, la curva de las bandas y un punto por banda. Con [onChange], los puntos se
 * arrastran (gráfico: solo la ganancia; paramétrico: frecuencia y ganancia) y un toque elige la banda más cercana.
 */
@Composable
internal fun EqCurve(
    preset: Eq.Preset, on: Boolean, selected: Int?, height: Dp, modifier: Modifier = Modifier,
    onSelect: ((Int) -> Unit)? = null, onChange: ((Int, Eq.Band) -> Unit)? = null,
) {
    val current by rememberUpdatedState(preset)
    val select by rememberUpdatedState(onSelect)
    val change by rememberUpdatedState(onChange)
    val freqs = remember { Eq.logFreqs(160) }
    val curve = remember(preset) { freqs.map { Eq.curveDb(preset.bands, it) } }
    val accent = if (on) Nb.accent else Nb.muted
    val grid = Nb.selected.copy(alpha = 0.6f)
    fun handleY(b: Eq.Band) = if (b.type.hasGain) b.gain else 0.0
    Canvas(
        modifier.fillMaxWidth().height(height).semantics { contentDescription = str(R.string.eq_curve) }
            .then(if (onChange == null) Modifier else Modifier
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val p = current
                        val near = p.bands.indices.minByOrNull { i ->
                            val b = p.bands[i]
                            val dx = xOf(b.freq) * size.width - pos.x
                            val dy = (0.5 - handleY(b) / RANGE_DB / 2) * size.height - pos.y
                            dx * dx + dy * dy
                        }
                        if (near != null) select?.invoke(near)
                    }
                }
                .pointerInput(Unit) {
                    var dragging = -1
                    detectDragGestures(
                        onDragStart = { pos ->
                            val p = current
                            dragging = p.bands.indices.minByOrNull { i -> abs(xOf(p.bands[i].freq) * size.width - pos.x) } ?: -1
                            if (dragging >= 0) select?.invoke(dragging)
                        },
                        onDrag = { ch, _ ->
                            val p = current
                            val b = p.bands.getOrNull(dragging) ?: return@detectDragGestures
                            val y = ch.position.y / size.height
                            val gain = ((0.5 - y) * 2 * RANGE_DB).coerceIn(-RANGE_DB, RANGE_DB)
                            val step = if (p.kind.graphic) 0.5 else 0.1
                            val g = Math.round(gain / step) * step
                            val nb = if (p.kind.graphic) b.copy(gain = g) else {
                                val f = fOf((ch.position.x / size.width).toDouble())
                                b.copy(freq = Math.round(f).toDouble().coerceIn(20.0, 20000.0), gain = if (b.type.hasGain) g else b.gain)
                            }
                            if (nb != b) change?.invoke(dragging, nb)
                        },
                    )
                }),
    ) {
        val w = size.width
        val h = size.height
        fun y(db: Double) = ((0.5 - db / RANGE_DB / 2) * h).toFloat()
        for (db in listOf(-12.0, -6.0, 6.0, 12.0)) drawLine(grid, Offset(0f, y(db)), Offset(w, y(db)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        drawLine(grid, Offset(0f, y(0.0)), Offset(w, y(0.0)), 1.5f)
        for (f in listOf(100.0, 1000.0, 10000.0)) drawLine(grid, Offset((xOf(f) * w).toFloat(), 0f), Offset((xOf(f) * w).toFloat(), h), 1f)
        val path = Path()
        freqs.forEachIndexed { i, f ->
            val px = (xOf(f) * w).toFloat()
            val py = y(curve[i].coerceIn(-RANGE_DB * 1.2, RANGE_DB * 1.2))
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, accent, style = Stroke(width = 3.dp.toPx()))
        preset.bands.forEachIndexed { i, b ->
            val c = Offset((xOf(b.freq) * w).toFloat(), y(handleY(b)))
            val sel = i == selected
            drawCircle(if (sel) Nb.text else accent, radius = (if (sel) 8 else 6).dp.toPx(), center = c)
            drawCircle(Nb.bg, radius = (if (sel) 4 else 3).dp.toPx(), center = c)
        }
    }
}

/** Etiquetas de frecuencia bajo la curva. */
@Composable
private fun FreqAxis() {
    Box(Modifier.fillMaxWidth().height(18.dp)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            listOf(20.0 to "20", 100.0 to "100", 1000.0 to "1k", 10000.0 to "10k").forEach { (f, t) ->
                val x = maxWidth * xOf(f).toFloat()
                Text(t, fontFamily = Mono, fontSize = 10.sp, lineHeight = 14.sp, color = Nb.muted, softWrap = false, maxLines = 1,
                    modifier = Modifier.padding(start = (x - (if (f > 20) 8.dp else 0.dp)).coerceAtLeast(0.dp)))
            }
        }
    }
}

@Composable
private fun EqSection(title: String, help: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    app.nimbeat.ui.components.GlassGroup(modifier = Modifier.padding(vertical = 2.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            if (help != null) Text(help, fontSize = 12.sp, lineHeight = 17.sp, color = Nb.soft)
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqualizerPage(player: Player, onBack: () -> Unit, onAutoEq: () -> Unit) {
    val s = player.dsp
    val p = s.preset
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: str(R.string.eq_imported)
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
        val preset = text?.let { Eq.parse(it, cleanName(name), str(R.string.eq_file_x, name)) }
        if (preset != null) { player.addPreset(preset); selected = null } else player.notify(str(R.string.eq_no_filters, name))
    }
    fun set(n: Eq.Settings) = player.updateDsp(n)
    fun setPreset(n: Eq.Preset) = set(s.copy(preset = n))
    val modified = (Eq.BUILT_IN + player.userPresets).firstOrNull { it.name == s.base }?.let { it != p } ?: false

    SubPage(str(R.string.equalizer), onBack, step = "06", subtitle = str(R.string.eq_subtitle, player.dspOutputName())) {
        item {
            val stateLabel = if (s.eqOn) if (modified) str(R.string.eq_modified, Eq.label(p.name)) else Eq.label(p.name) else str(R.string.eq_off_intact)
            app.nimbeat.ui.components.GlassGroup {
                app.nimbeat.ui.components.ListRow(str(R.string.equalizer), secondary = stateLabel,
                    trailing = { app.nimbeat.ui.components.Toggle(s.eqOn, { set(s.copy(eqOn = it)) }, label = str(R.string.equalizer)) },
                    onClick = { set(s.copy(eqOn = !s.eqOn)) })
            }
        }
        item {
            NbCard(spacing = 10.dp) {
                EqCurve(p, s.eqOn, selected, 190.dp, onSelect = { selected = it }, onChange = { i, b ->
                    set(s.copy(eqOn = true, preset = p.copy(bands = p.bands.toMutableList().also { it[i] = b })))   // tocar la curva lo enciende
                })
                FreqAxis()
                Row {
                    Text(str(if (p.autoPreamp) R.string.eq_preamp_auto_x else R.string.eq_preamp_x, Eq.db(p.preampDb)), fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                    Text(if (s.active) str(R.string.eq_processed) else "Bit-perfect", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (s.active) Nb.accent else Nb.good)
                }
                if (player.clips > 0 && s.active) OptionNote(qty(R.plurals.eq_clipped, player.clips.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), player.clips))
            }
        }
        item {
            EqSection(str(R.string.eq_bands), str(if (p.kind.graphic) R.string.eq_bands_graphic else R.string.eq_bands_parametric)) {
                Segmented(Eq.Kind.entries.map { it.label }, p.kind.ordinal, { k -> selected = null; setPreset(Eq.convert(p, Eq.Kind.entries[k])) })
                val sel = selected?.let { p.bands.getOrNull(it) }
                if (sel != null) BandEditor(p, selected!!, sel, { b -> setPreset(p.copy(bands = p.bands.toMutableList().also { it[selected!!] = b })) },
                    onRemove = { setPreset(p.copy(bands = p.bands.toMutableList().also { it.removeAt(selected!!) })); selected = null })
                if (!p.kind.graphic) Actions {
                    if (p.bands.size < 32) TextAction(str(R.string.eq_add_band), {
                        setPreset(p.copy(bands = p.bands + Eq.Band(Eq.Type.PEAK, 1000.0, 0.0, 1.0)))
                        selected = p.bands.size
                    })
                    TextAction(str(R.string.eq_all_zero), { setPreset(p.copy(bands = p.bands.map { if (it.type.hasGain) it.copy(gain = 0.0) else it })) }, color = Nb.soft)
                } else Actions { TextAction(str(R.string.eq_all_zero), { setPreset(p.copy(bands = p.bands.map { it.copy(gain = 0.0) })) }, color = Nb.soft) }
            }
        }
        item {
            EqSection(str(R.string.eq_preamp), str(R.string.eq_preamp_body)) {
                Segmented(listOf(str(R.string.eq_automatic), str(R.string.eq_manual)), if (p.autoPreamp) 0 else 1, { setPreset(p.copy(autoPreamp = it == 0, preamp = if (it == 1) p.preampDb else p.preamp)) })
                if (!p.autoPreamp) {
                    Slider(p.preamp.toFloat(), { setPreset(p.copy(preamp = Math.round(it * 2) / 2.0)) }, valueRange = -20f..6f, colors = sliderColors())
                    Text(str(R.string.eq_manual_x, Eq.db(p.preamp), Eq.db(Eq.autoPreamp(p.bands))), fontSize = 12.sp, color = Nb.soft)
                }
            }
        }
        item {
            EqSection(str(R.string.eq_presets), p.source?.let { str(R.string.eq_playing_x, Eq.label(p.name), it) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (Eq.BUILT_IN + player.userPresets).forEach { pr ->
                        Chip(Eq.label(pr.name), on = s.base == pr.name) { selected = null; set(s.copy(eqOn = true, preset = pr, base = pr.name)) }
                    }
                }
                if (naming) NameField(if (player.userPresets.any { it.name == s.base }) s.base else "", { player.savePreset(it); naming = false }, { naming = false })
                Actions {
                    TextAction(str(R.string.eq_save_as), { naming = true })
                    if (player.userPresets.any { it.name == s.base }) TextAction(str(R.string.delete), { player.deletePreset(s.base) }, color = Nb.warn)
                }
                Actions {
                    TextAction(str(R.string.eq_search_autoeq), onAutoEq)
                    TextAction(str(R.string.eq_import_file), { importer.launch(arrayOf("text/*", "application/octet-stream")) })
                }
                Text(str(R.string.eq_autoeq_note),
                    fontSize = 11.sp, lineHeight = 15.sp, color = Nb.muted)
            }
        }
        item {
            EqSection(str(R.string.crossfeed), str(R.string.eq_crossfeed_body)) {
                Segmented(Eq.CROSSFEED, s.crossfeed, { set(s.copy(crossfeed = it)) })
            }
        }
        item {
            EqSection(str(R.string.balance), str(R.string.eq_balance_body)) {
                Slider(s.balance.toFloat(), { v -> set(s.copy(balance = (Math.round(v * 20) / 20.0).let { if (abs(it) < 0.025) 0.0 else it })) },
                    valueRange = -1f..1f, colors = sliderColors())
                Row {
                    Text(str(R.string.left), fontSize = 11.sp, color = Nb.muted, modifier = Modifier.weight(1f))
                    Text(Player.balanceText(s.balance), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text(str(R.string.right), fontSize = 11.sp, color = Nb.muted, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                if (s.balance != 0.0) Actions { TextAction(str(R.string.center), { set(s.copy(balance = 0.0)) }) }
            }
        }
        if (player.dspIsDac()) item {
            EqSection("DSD", str(R.string.eq_dsd_body)) {
                Segmented(listOf(str(R.string.eq_dsd_process), str(R.string.eq_dsd_native)), if (s.dsdProcessed) 0 else 1, { set(s.copy(dsdProcessed = it == 0)) })
                OptionNote(if (s.dsdProcessed) str(R.string.eq_dsd_processed_note) else str(R.string.eq_dsd_native_note))
            }
        }
        item {
            EqSection(str(R.string.how_it_works), null) {
                Text(str(R.string.eq_how_body),
                    fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft)
            }
        }
    }
}

private fun cleanName(file: String) = file.substringBeforeLast('.').removeSuffix(" ParametricEQ").removeSuffix(" GraphicEQ").ifBlank { str(R.string.eq_imported) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandEditor(p: Eq.Preset, i: Int, b: Eq.Band, onChange: (Eq.Band) -> Unit, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Nb.bg.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(str(R.string.eq_band_x, i + 1, Eq.hz(b.freq)), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
            Text(if (b.type.hasGain) Eq.db(b.gain) else b.type.label, fontFamily = Mono, fontSize = 12.sp, color = Nb.accent)
        }
        if (!p.kind.graphic) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Eq.Type.entries.forEach { t -> Chip(t.label, small = true, on = t == b.type) { onChange(b.copy(type = t)) } }
        }
        if (b.type.hasGain) {
            Text(str(R.string.eq_gain), fontSize = 11.sp, color = Nb.muted)
            Slider(b.gain.toFloat(), { onChange(b.copy(gain = Math.round(it * (if (p.kind.graphic) 2 else 10)) / (if (p.kind.graphic) 2.0 else 10.0))) },
                valueRange = -15f..15f, colors = sliderColors())
        }
        if (!p.kind.graphic) {
            Text(str(R.string.out_rate), fontSize = 11.sp, color = Nb.muted)
            Slider(xOf(b.freq).toFloat(), { onChange(b.copy(freq = Math.round(fOf(it.toDouble())).toDouble())) }, colors = sliderColors())
            Text("Q ${String.format(java.util.Locale.US, "%.2f", b.q).replace('.', ',')}", fontSize = 11.sp, color = Nb.muted)
            val qx = ((ln(b.q) - ln(0.1)) / (ln(10.0) - ln(0.1))).toFloat()
            Slider(qx.coerceIn(0f, 1f), { onChange(b.copy(q = Math.round(0.1 * 100.0.pow(it.toDouble()) * 100) / 100.0)) }, colors = sliderColors())
            Actions { TextAction(str(R.string.eq_remove_band), onRemove, color = Nb.warn) }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, small: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.heightIn(min = if (small) 30.dp else 36.dp).background(if (on) Nb.selected else Nb.surface2, shape)
            .border(1.dp, if (on) Nb.accent else Nb.surface2, shape)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = if (small) 10.dp else 14.dp, vertical = 7.dp),
    ) { Text(text, fontSize = if (small) 12.sp else 13.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.text else Nb.soft) }
}

@Composable
private fun NameField(initial: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    Box(Modifier.fillMaxWidth().background(Nb.bg, RoundedCornerShape(12.dp)).border(1.dp, Nb.selected, RoundedCornerShape(12.dp)).padding(12.dp)) {
        if (text.isEmpty()) Text(str(R.string.eq_preset_name), fontSize = 14.sp, color = Nb.muted)
        BasicTextField(text, { text = it.take(40) }, singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 15.sp, color = Nb.text),
            cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = str(R.string.eq_preset_name) })
    }
    Actions {
        TextAction(str(R.string.save), { onDone(text) })
        TextAction(str(R.string.cancel), onCancel, color = Nb.soft)
    }
}

/** Buscar un audífono en AutoEQ: escribir el modelo y elegirlo carga su corrección como preset. */
@Composable
internal fun AutoEqPage(player: Player, onBack: () -> Unit) {
    val context = LocalContext.current
    val auto = remember { AutoEq(java.io.File(context.cacheDir, "autoeq")) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AutoEq.Entry>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        if (query.trim().length < 2) { results = emptyList(); status = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        status = str(R.string.searching)
        runCatching { auto.search(query) }
            .onSuccess { results = it; status = if (it.isEmpty()) str(R.string.eq_no_results, query) else null }
            .onFailure { status = str(R.string.eq_index_failed, it.message ?: str(R.string.no_connection_lower)) }
    }
    SubPage("AutoEQ", onBack, subtitle = str(R.string.eq_autoeq_subtitle)) {
        item { SearchField(query, { query = it }, str(R.string.eq_autoeq_hint)) }
        status?.let { item { Text(it, fontSize = 13.sp, color = Nb.soft, modifier = Modifier.padding(4.dp)) } }
        items(results, key = { it.path }) { e ->
            NbCard(onClick = {
                if (loading != null) return@NbCard
                loading = e.path
                scope.launch {
                    runCatching { auto.load(e) }
                        .onSuccess { player.addPreset(it); onBack() }
                        .onFailure { status = str(R.string.eq_fix_failed, e.name, it.message ?: str(R.string.no_connection_lower)) }
                    loading = null
                }
            }, padding = 14.dp, spacing = 2.dp) {
                Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Text(if (loading == e.path) str(R.string.loading) else str(R.string.eq_measured_by, e.source), fontSize = 12.sp, color = Nb.soft)
            }
        }
    }
}

/** El panel Ecualizador de Reproduciendo: la curva, encender y apagar, y los presets; lo demás en Ajustes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqQuickPanel(player: Player, onOpen: () -> Unit) {
    val s = player.dsp
    val extra = listOfNotNull(
        str(R.string.eq_crossfeed_x, Eq.CROSSFEED[s.crossfeed].lowercase()).takeIf { s.crossfeed > 0 },
        str(R.string.eq_balance_x, Player.balanceText(s.balance).lowercase()).takeIf { s.balance != 0.0 },
    )
    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = androidx.compose.ui.Alignment.Center) {
        NbCard(spacing = 8.dp) {
            SwitchLine(str(R.string.eq_on_output, player.dspOutputName()), if (s.eqOn) Eq.label(s.preset.name) else str(R.string.state_off), s.eqOn, { player.updateDsp(s.copy(eqOn = it)) })
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(extra.joinToString(" · ").ifEmpty { if (s.active) str(R.string.eq_processed_not_bp) else "Bit-perfect" },
                    fontSize = 12.sp, color = if (s.active) Nb.soft else Nb.good, modifier = Modifier.weight(1f))
                TextAction(str(R.string.open_link), onOpen)
            }
            EqCurve(s.preset, s.eqOn, null, 90.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (Eq.BUILT_IN + player.userPresets).forEach { pr ->
                    Chip(Eq.label(pr.name), small = true, on = s.base == pr.name) { player.updateDsp(s.copy(eqOn = true, preset = pr, base = pr.name)) }
                }
            }
        }
    }
}
