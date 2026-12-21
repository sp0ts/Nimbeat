package app.nimbeat.ui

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
        modifier.fillMaxWidth().height(height).semantics { contentDescription = "Curva del ecualizador" }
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
        }.getOrNull() ?: "Importado"
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
        val preset = text?.let { Eq.parse(it, cleanName(name), "Archivo: $name") }
        if (preset != null) { player.addPreset(preset); selected = null } else player.notify("\"$name\" no tiene filtros que Nimbeat entienda (ParametricEQ.txt de AutoEQ o Equalizer APO).")
    }
    fun set(n: Eq.Settings) = player.updateDsp(n)
    fun setPreset(n: Eq.Preset) = set(s.copy(preset = n))
    val modified = (Eq.BUILT_IN + player.userPresets).firstOrNull { it.name == s.base }?.let { it != p } ?: false

    SubPage("Ecualizador", onBack, step = "06", subtitle = "De ${player.dspOutputName()}. Cada salida guarda el suyo: al cambiar de salida cambia solo.") {
        item {
            NbCard(spacing = 10.dp) {
                SwitchLine("Ecualizador", if (s.eqOn) "${p.name}${if (modified) " (modificado)" else ""}" else "Apagado: la señal pasa intacta", s.eqOn, { set(s.copy(eqOn = it)) })
                EqCurve(p, s.eqOn, selected, 190.dp, onSelect = { selected = it }, onChange = { i, b ->
                    set(s.copy(eqOn = true, preset = p.copy(bands = p.bands.toMutableList().also { it[i] = b })))   // tocar la curva lo enciende
                })
                FreqAxis()
                Row {
                    Text("Preamplificación ${Eq.db(p.preampDb)}${if (p.autoPreamp) " (automática)" else ""}", fontSize = 12.sp, color = Nb.soft, modifier = Modifier.weight(1f))
                    Text(if (s.active) "Procesado" else "Bit-perfect", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (s.active) Nb.accent else Nb.good)
                }
                if (player.clips > 0 && s.active) OptionNote("Saturó ${player.clips} muestras: baja la preamplificación o algunas bandas.")
            }
        }
        item {
            OptionCard("Bandas", if (p.kind.graphic) "Arrastra los puntos de la curva o elige una banda para ajustarla fino." else
                "Paramétrico: arrastra un punto en frecuencia y ganancia, o elige una banda para cambiar su tipo y su Q.") {
                Segmented(Eq.Kind.entries.map { it.label }, p.kind.ordinal, { k -> selected = null; setPreset(Eq.convert(p, Eq.Kind.entries[k])) })
                val sel = selected?.let { p.bands.getOrNull(it) }
                if (sel != null) BandEditor(p, selected!!, sel, { b -> setPreset(p.copy(bands = p.bands.toMutableList().also { it[selected!!] = b })) },
                    onRemove = { setPreset(p.copy(bands = p.bands.toMutableList().also { it.removeAt(selected!!) })); selected = null })
                if (!p.kind.graphic) Actions {
                    if (p.bands.size < 32) TextAction("Agregar banda", {
                        setPreset(p.copy(bands = p.bands + Eq.Band(Eq.Type.PEAK, 1000.0, 0.0, 1.0)))
                        selected = p.bands.size
                    })
                    TextAction("Todo a 0 dB", { setPreset(p.copy(bands = p.bands.map { if (it.type.hasGain) it.copy(gain = 0.0) else it })) }, color = Nb.soft)
                } else Actions { TextAction("Todo a 0 dB", { setPreset(p.copy(bands = p.bands.map { it.copy(gain = 0.0) })) }, color = Nb.soft) }
            }
        }
        item {
            OptionCard("Preamplificación", "Automática: baja lo justo para que la curva nunca pase de 0 dB y no sature (D-62).") {
                Segmented(listOf("Automática", "Manual"), if (p.autoPreamp) 0 else 1, { setPreset(p.copy(autoPreamp = it == 0, preamp = if (it == 1) p.preampDb else p.preamp)) })
                if (!p.autoPreamp) {
                    Slider(p.preamp.toFloat(), { setPreset(p.copy(preamp = Math.round(it * 2) / 2.0)) }, valueRange = -20f..6f, colors = sliderColors())
                    Text("Manual: ${Eq.db(p.preamp)}. La automática sería ${Eq.db(Eq.autoPreamp(p.bands))}.", fontSize = 12.sp, color = Nb.soft)
                }
            }
        }
        item {
            OptionCard("Presets", p.source?.let { "Sonando: ${p.name} · $it" }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (Eq.BUILT_IN + player.userPresets).forEach { pr ->
                        Chip(pr.name, on = s.base == pr.name) { selected = null; set(s.copy(eqOn = true, preset = pr, base = pr.name)) }
                    }
                }
                if (naming) NameField(if (player.userPresets.any { it.name == s.base }) s.base else "", { player.savePreset(it); naming = false }, { naming = false })
                Actions {
                    TextAction("Guardar como…", { naming = true })
                    if (player.userPresets.any { it.name == s.base }) TextAction("Borrar", { player.deletePreset(s.base) }, color = Nb.warn)
                }
                Actions {
                    TextAction("Buscar en AutoEQ", onAutoEq)
                    TextAction("Importar archivo", { importer.launch(arrayOf("text/*", "application/octet-stream")) })
                }
                Text("AutoEQ corrige la respuesta de miles de audífonos. Importar acepta ParametricEQ.txt de AutoEQ y configuraciones de Equalizer APO.",
                    fontSize = 11.sp, lineHeight = 15.sp, color = Nb.muted)
            }
        }
        item {
            OptionCard("Crossfeed", "Para audífonos: mezcla un poco de cada canal en el otro, como al escuchar parlantes. Cansa menos con grabaciones muy separadas.") {
                Segmented(Eq.CROSSFEED, s.crossfeed, { set(s.copy(crossfeed = it)) })
            }
        }
        item {
            OptionCard("Balance", "Baja un canal para compensar una diferencia entre oídos o audífonos.") {
                Slider(s.balance.toFloat(), { v -> set(s.copy(balance = (Math.round(v * 20) / 20.0).let { if (abs(it) < 0.025) 0.0 else it })) },
                    valueRange = -1f..1f, colors = sliderColors())
                Row {
                    Text("Izquierda", fontSize = 11.sp, color = Nb.muted, modifier = Modifier.weight(1f))
                    Text(Player.balanceText(s.balance), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text("Derecha", fontSize = 11.sp, color = Nb.muted, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                if (s.balance != 0.0) Actions { TextAction("Centrar", { set(s.copy(balance = 0.0)) }) }
            }
        }
        if (player.dspIsDac()) item {
            OptionCard("DSD", "El DSD nativo y el DoP no se pueden ecualizar: hay que convertirlos a PCM. Con todo apagado, el DSD siempre va nativo.") {
                Segmented(listOf("Procesar (a PCM)", "Nativo sin procesar"), if (s.dsdProcessed) 0 else 1, { set(s.copy(dsdProcessed = it == 0)) })
                OptionNote(if (s.dsdProcessed) "Con algo activo, el DSD se convierte a PCM y se ecualiza." else "El DSD sigue nativo o DoP y sin ecualizar; el PCM sí se ecualiza.")
            }
        }
        item {
            OptionCard("Cómo funciona", null) {
                Text("Filtros en doble precisión antes del volumen y del dither. Los cambios suenan al instante, con un fundido de 20 ms. " +
                    "Encendido no es bit-perfect (la ruta de señal lo dice); apagado o en plano, la señal pasa intacta. " +
                    "En un equipo de la red, encenderlo o apagarlo se aplica desde la próxima canción.",
                    fontSize = 12.sp, lineHeight = 18.sp, color = Nb.soft)
            }
        }
    }
}

private fun cleanName(file: String) = file.substringBeforeLast('.').removeSuffix(" ParametricEQ").removeSuffix(" GraphicEQ").ifBlank { "Importado" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandEditor(p: Eq.Preset, i: Int, b: Eq.Band, onChange: (Eq.Band) -> Unit, onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Nb.bg.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text("Banda ${i + 1} · ${Eq.hz(b.freq)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
            Text(if (b.type.hasGain) Eq.db(b.gain) else b.type.label, fontFamily = Mono, fontSize = 12.sp, color = Nb.accent)
        }
        if (!p.kind.graphic) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Eq.Type.entries.forEach { t -> Chip(t.label, small = true, on = t == b.type) { onChange(b.copy(type = t)) } }
        }
        if (b.type.hasGain) {
            Text("Ganancia", fontSize = 11.sp, color = Nb.muted)
            Slider(b.gain.toFloat(), { onChange(b.copy(gain = Math.round(it * (if (p.kind.graphic) 2 else 10)) / (if (p.kind.graphic) 2.0 else 10.0))) },
                valueRange = -15f..15f, colors = sliderColors())
        }
        if (!p.kind.graphic) {
            Text("Frecuencia", fontSize = 11.sp, color = Nb.muted)
            Slider(xOf(b.freq).toFloat(), { onChange(b.copy(freq = Math.round(fOf(it.toDouble())).toDouble())) }, colors = sliderColors())
            Text("Q ${String.format(java.util.Locale.US, "%.2f", b.q).replace('.', ',')}", fontSize = 11.sp, color = Nb.muted)
            val qx = ((ln(b.q) - ln(0.1)) / (ln(10.0) - ln(0.1))).toFloat()
            Slider(qx.coerceIn(0f, 1f), { onChange(b.copy(q = Math.round(0.1 * 100.0.pow(it.toDouble()) * 100) / 100.0)) }, colors = sliderColors())
            Actions { TextAction("Quitar banda", onRemove, color = Nb.warn) }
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
        if (text.isEmpty()) Text("Nombre del preset", fontSize = 14.sp, color = Nb.muted)
        BasicTextField(text, { text = it.take(40) }, singleLine = true, textStyle = TextStyle(fontFamily = Manrope, fontSize = 15.sp, color = Nb.text),
            cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Nombre del preset" })
    }
    Actions {
        TextAction("Guardar", { onDone(text) })
        TextAction("Cancelar", onCancel, color = Nb.soft)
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
        status = "Buscando…"
        runCatching { auto.search(query) }
            .onSuccess { results = it; status = if (it.isEmpty()) "Sin resultados para \"$query\"." else null }
            .onFailure { status = "No se pudo bajar el índice de AutoEQ: ${it.message ?: "sin conexión"}" }
    }
    SubPage("AutoEQ", onBack, subtitle = "Correcciones medidas para miles de audífonos (proyecto AutoEQ, github.com/jaakkopasanen/AutoEq). La primera búsqueda baja el índice, unos 850 KB.") {
        item { SearchField(query, { query = it }, "Modelo de tus audífonos (ej. HD 600, FH3)") }
        status?.let { item { Text(it, fontSize = 13.sp, color = Nb.soft, modifier = Modifier.padding(4.dp)) } }
        items(results, key = { it.path }) { e ->
            NbCard(onClick = {
                if (loading != null) return@NbCard
                loading = e.path
                scope.launch {
                    runCatching { auto.load(e) }
                        .onSuccess { player.addPreset(it); onBack() }
                        .onFailure { status = "No se pudo bajar la corrección de ${e.name}: ${it.message ?: "sin conexión"}" }
                    loading = null
                }
            }, padding = 14.dp, spacing = 2.dp) {
                Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                Text(if (loading == e.path) "Cargando…" else "Medido por ${e.source}", fontSize = 12.sp, color = Nb.soft)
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
        "Crossfeed ${Eq.CROSSFEED[s.crossfeed].lowercase()}".takeIf { s.crossfeed > 0 },
        "Balance: ${Player.balanceText(s.balance).lowercase()}".takeIf { s.balance != 0.0 },
    )
    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = androidx.compose.ui.Alignment.Center) {
        NbCard(spacing = 8.dp) {
            SwitchLine("Ecualizador · ${player.dspOutputName()}", if (s.eqOn) s.preset.name else "Apagado", s.eqOn, { player.updateDsp(s.copy(eqOn = it)) })
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(extra.joinToString(" · ").ifEmpty { if (s.active) "Procesado: no es bit-perfect" else "Bit-perfect" },
                    fontSize = 12.sp, color = if (s.active) Nb.soft else Nb.good, modifier = Modifier.weight(1f))
                TextAction("Abrir ›", onOpen)
            }
            EqCurve(s.preset, s.eqOn, null, 90.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (Eq.BUILT_IN + player.userPresets).forEach { pr ->
                    Chip(pr.name, small = true, on = s.base == pr.name) { player.updateDsp(s.copy(eqOn = true, preset = pr, base = pr.name)) }
                }
            }
        }
    }
}
