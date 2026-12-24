package app.nimbeat.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.player.AutoEq
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SourceChips
import app.nimbeat.ui.components.TextLink
import app.nimbeat.ui.components.Toggle
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.EmptyState
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SearchField
import app.nimbeat.ui.components.StatusLine
import app.nimbeat.ui.components.StatusTone
import app.nimbeat.ui.components.glassSlice

// ---------------------------------------------------------------- 06 Ecualizador (fase 5, D-126; como `V.eq`, D-273)

private const val RANGE_DB = 15.0

/** x (0..1) de una frecuencia en la escala de 20 Hz a 20 kHz. */
private fun xOf(f: Double) = (log10(f / 20.0) / 3.0).coerceIn(0.0, 1.0)
private fun fOf(x: Double) = 20.0 * 1000.0.pow(x.coerceIn(0.0, 1.0))

/** Decibeles y frecuencias con la coma o el punto del idioma. */
private fun String.localized() = if (java.text.DecimalFormatSymbols.getInstance(UiText.locale).decimalSeparator == '.') replace(',', '.') else this
private fun db(v: Double) = Eq.db(v).localized()
private fun hz(f: Double) = Eq.hz(f).localized()

/**
 * El lienzo de la curva (`svg.eq`): 320 × 160 unidades en 150 dp de alto, centrado. Las bandas van de 14 a 306, los 0 dB en
 * 70 y ±15 dB caben con su punto entero; bajo 140, las frecuencias.
 */
private class EqPlot(val width: Float, val unit: Float, kind: Eq.Kind) {
    private val low = if (kind.graphic) kind.freqs.first() else 20.0
    private val high = if (kind.graphic) kind.freqs.last() else 20000.0
    val left = (width - 320 * unit) / 2
    fun x(f: Double) = (left + (14 + ln(f / low) / ln(high / low) * 292) * unit).toFloat()
    fun freq(x: Float) = low * (high / low).pow(((x - left) / unit - 14) / 292.0)
    fun y(db: Double) = ((70 - (db / (RANGE_DB + 1.5)).coerceIn(-1.0, 1.0) * 70) * unit).toFloat()
    fun gain(y: Float) = ((70 - y / unit) / 70 * (RANGE_DB + 1.5)).coerceIn(-RANGE_DB, RANGE_DB)
}

private fun handle(b: Eq.Band) = if (b.type.hasGain) b.gain else 0.0

/** Las frecuencias que se rotulan: las de las bandas (una por medio si son 15) o, en paramétrico, las de siempre. */
private fun axis(kind: Eq.Kind): List<Double> = when (kind) {
    Eq.Kind.PARAMETRIC -> listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0)
    Eq.Kind.G15 -> kind.freqs.filterIndexed { i, _ -> i % 2 == 0 }
    else -> kind.freqs
}

private fun axisLabel(f: Double) = if (f < 1000) "${Math.round(f)}" else hz(f).removeSuffix(" kHz") + "k"

/**
 * La curva de respuesta en vivo: la línea de 0 dB, un punto por banda y la respuesta de todas juntas. Los puntos se
 * arrastran (gráfico: solo la ganancia; paramétrico: frecuencia y ganancia) y un toque elige la banda más cercana.
 */
@Composable
private fun EqCurve(preset: Eq.Preset, selected: Int?, onSelect: (Int) -> Unit, onChange: (Int, Eq.Band) -> Unit) {
    val current by rememberUpdatedState(preset)
    val select by rememberUpdatedState(onSelect)
    val change by rememberUpdatedState(onChange)
    val ink = Nb.ink
    val paper = Nb.bg
    val measurer = rememberTextMeasurer()
    val label = str(R.string.eq_curve_x, Eq.label(preset.name))
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val p = current
                    val plot = EqPlot(size.width.toFloat(), size.height / 160f, p.kind)
                    p.bands.indices.minByOrNull { i -> (Offset(plot.x(p.bands[i].freq), plot.y(handle(p.bands[i]))) - pos).getDistanceSquared() }
                        ?.let { select(it) }
                }
            }
            .pointerInput(Unit) {
                var dragging = -1
                detectDragGestures(
                    onDragStart = { pos ->
                        val p = current
                        val plot = EqPlot(size.width.toFloat(), size.height / 160f, p.kind)
                        dragging = p.bands.indices.minByOrNull { i -> abs(plot.x(p.bands[i].freq) - pos.x) } ?: -1
                        if (dragging >= 0) select(dragging)
                    },
                    onDrag = { ch, _ ->
                        val p = current
                        val b = p.bands.getOrNull(dragging) ?: return@detectDragGestures
                        val plot = EqPlot(size.width.toFloat(), size.height / 160f, p.kind)
                        val step = if (p.kind.graphic) 0.5 else 0.1
                        val g = Math.round(plot.gain(ch.position.y) / step) * step
                        val nb = if (p.kind.graphic) b.copy(gain = g) else
                            b.copy(freq = Math.round(plot.freq(ch.position.x)).toDouble().coerceIn(20.0, 20000.0), gain = if (b.type.hasGain) g else b.gain)
                        if (nb != b) change(dragging, nb)
                    },
                )
            },
    ) {
        val unit = size.height / 160f
        val plot = EqPlot(size.width, unit, preset.kind)
        val right = plot.left + 320 * unit
        drawLine(ink.copy(alpha = .25f), Offset(plot.left, plot.y(0.0)), Offset(right, plot.y(0.0)), unit)
        preset.bands.forEachIndexed { i, b ->
            val c = Offset(plot.x(b.freq), plot.y(handle(b)))
            drawCircle(if (i == selected) ink else paper, radius = 6 * unit, center = c)
            drawCircle(ink, radius = 6 * unit, center = c, style = Stroke(2 * unit))
            if (i == selected) drawCircle(ink.copy(alpha = .3f), radius = 10 * unit, center = c, style = Stroke(2 * unit))
        }
        val path = Path()
        for (k in 0..160) {
            val px = plot.left + k * 2 * unit
            val py = plot.y(Eq.curveDb(preset.bands, plot.freq(px)))
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, ink, style = Stroke(width = 2.4f * unit))
        axis(preset.kind).forEach { f ->
            val text = measurer.measure(axisLabel(f), TextStyle(fontFamily = UiFont, fontSize = (10 * unit).toSp()), softWrap = false, maxLines = 1)
            drawText(text, ink.copy(alpha = .7f), Offset(plot.x(f) - text.size.width / 2f, 156 * unit - text.firstBaseline))
        }
    }
}

/**
 * El ecualizador de la salida donde suena (`V.eq`): el interruptor en la cabecera, cuántas bandas, la curva, los preajustes y
 * de dónde traerlos. Debajo, lo que el prototipo no dibuja y la app tiene: preamplificación, crossfeed, balance y DSD.
 */
@Composable
internal fun EqualizerPage(player: Player, onBack: () -> Unit, onAutoEq: () -> Unit) {
    val sheets = LocalSheets.current
    val s = player.dsp
    val p = s.preset
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: str(R.string.eq_imported)
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
        val preset = text?.let { Eq.parse(it, cleanName(name), str(R.string.eq_file_x, name)) }
        if (preset != null) { player.addPreset(preset); selected = null } else sheets.snack = Snack(str(R.string.eq_no_filters, name))
    }
    fun set(n: Eq.Settings) = player.updateDsp(n)
    fun setPreset(n: Eq.Preset) = set(player.dsp.copy(preset = n))
    val equalizer = str(R.string.equalizer)

    SubPage(equalizer, onBack, subtitle = str(R.string.group_sound_outputs), subtitleUnderHeader = true,
        action = { Toggle(s.eqOn, { set(s.copy(eqOn = it)) }, label = equalizer) }) {
        item {
            OptionTabs(Eq.Kind.entries.map { if (it.graphic) str(R.string.eq_n_bands, it.freqs.size) else it.label }, p.kind.ordinal,
                { k -> selected = null; setPreset(Eq.convert(p, Eq.Kind.entries[k])) }, short = Eq.Kind.entries.map { it.label })
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCard(Modifier.fillMaxWidth().alpha(if (s.eqOn) 1f else .55f), padding = PaddingValues(10.dp)) {
                    EqCurve(p, selected, onSelect = { selected = it }, onChange = { i, b ->
                        // Tocar la curva lo enciende.
                        val now = player.dsp
                        set(now.copy(eqOn = true, preset = now.preset.copy(bands = now.preset.bands.toMutableList().also { if (i in it.indices) it[i] = b })))
                    })
                    // El hueco de 6,5 es el que deja un `svg` en línea bajo su base.
                    Row(Modifier.padding(top = 6.5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(str(if (p.autoPreamp) R.string.eq_preamp_auto_short else R.string.eq_preamp_short, db(p.preampDb)), style = NbType.sub.tabular())
                        Text(str(R.string.eq_drag_hint), style = NbType.sub, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
                EqWarnings(player)
            }
        }
        val band = selected?.let { p.bands.getOrNull(it) }
        if (band != null || !p.kind.graphic) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (band != null) BandEditor(p, selected!!, band, { b -> setPreset(p.copy(bands = p.bands.toMutableList().also { it[selected!!] = b })) },
                    onRemove = { setPreset(p.copy(bands = p.bands.toMutableList().also { it.removeAt(selected!!) })); selected = null })
                if (!p.kind.graphic && p.bands.size < 32) Chip(str(R.string.eq_add_band), icon = LineIcons.Plus, onClick = {
                    setPreset(p.copy(bands = p.bands + Eq.Band(Eq.Type.PEAK, 1000.0, 0.0, 1.0)))
                    selected = p.bands.size
                })
            }
        }
        item {
            Column {
                GroupLabel(str(R.string.eq_presets), Modifier.padding(bottom = 8.dp))
                PresetChips(player) { pr -> selected = null; set(s.copy(eqOn = true, preset = pr, base = pr.name)) }
                Text(eqState(player), style = NbType.sub, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp))
            }
        }
        item {
            GlassGroup {
                ActionRow(str(R.string.eq_find_autoeq), onAutoEq, icon = LineIcons.Search, first = true, chevron = true)
                ActionRow(str(R.string.eq_import), { importer.launch(arrayOf("text/*", "application/octet-stream")) },
                    note = str(R.string.eq_import_note), icon = LineIcons.Download, chevron = true)
                val own = player.userPresets.any { it.name == s.base }
                ActionRow(str(R.string.eq_save_preset), {
                    sheets.show {
                        SheetTitle(str(R.string.eq_save_preset))
                        RenameField(if (own) s.base else "", str(R.string.eq_preset_name), str(R.string.eq_save_note),
                            onSave = { player.savePreset(it); sheets.close() }, onCancel = sheets::close)
                        KeyboardSpace()
                    }
                }, icon = LineIcons.Plus)
                if (own) ActionRow(str(R.string.eq_delete_x, s.base), {
                    sheets.show {
                        ConfirmSheet(str(R.string.eq_delete_ask, s.base), str(R.string.eq_delete_body), str(R.string.delete)) { player.deletePreset(s.base) }
                    }
                }, icon = LineIcons.Trash, danger = true)
                // Cada salida tiene siempre el suyo: no hay nada que apagar, la fila lo dice (como en D-272).
                val perOutput = str(R.string.eq_per_output)
                val output = player.dspOutputName()
                SettingRow(perOutput, str(R.string.eq_per_output_note, output), end = LineIcons.Info) {
                    sheets.show { InfoSheet(perOutput, str(R.string.eq_subtitle, output)) }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel(str(R.string.sound_processing))
                GlassGroup {
                    val preamp = str(R.string.eq_preamp)
                    SettingRow(preamp, value = "${str(if (p.autoPreamp) R.string.eq_automatic else R.string.eq_manual)} (${db(p.preampDb)})", first = true) {
                        sheets.show { PreampSheet(player) }
                    }
                    ActionRow(str(R.string.eq_all_zero), { setPreset(p.copy(bands = p.bands.map { if (it.type.hasGain) it.copy(gain = 0.0) else it })) })
                    val crossfeed = str(R.string.crossfeed)
                    SettingRow(crossfeed, value = Eq.CROSSFEED[s.crossfeed]) {
                        sheets.show {
                            ChoiceSheet(crossfeed, Eq.CROSSFEED.map { Choice(it) }, player.dsp.crossfeed, str(R.string.eq_crossfeed_body)) {
                                set(player.dsp.copy(crossfeed = it))
                            }
                        }
                    }
                    SettingRow(str(R.string.balance), value = Player.balanceText(s.balance)) { sheets.show { BalanceSheet(player) } }
                    if (player.dspIsDac()) SettingRow("DSD", value = str(if (s.dsdProcessed) R.string.eq_dsd_process else R.string.eq_dsd_native)) {
                        sheets.show {
                            ChoiceSheet("DSD", listOf(
                                Choice(str(R.string.eq_dsd_process), str(R.string.eq_dsd_processed_note)),
                                Choice(str(R.string.eq_dsd_native), str(R.string.eq_dsd_native_note)),
                            ), if (player.dsp.dsdProcessed) 0 else 1, str(R.string.eq_dsd_body)) { set(player.dsp.copy(dsdProcessed = it == 0)) }
                        }
                    }
                    val how = str(R.string.how_it_works)
                    SettingRow(how) {
                        sheets.show {
                            InfoSheet(how, str(R.string.eq_how_body))
                            SheetText(str(R.string.eq_bands_graphic))
                            SheetText(str(R.string.eq_bands_parametric))
                            SheetText(str(R.string.eq_autoeq_note))
                        }
                    }
                }
            }
        }
    }
}

/** Lo que hay que saber ya: que está saturando, o que el DSD que suena sale sin procesar. Nunca se atenúa. */
@Composable
private fun EqWarnings(player: Player) {
    if (player.clips > 0 && player.dsp.active)
        Banner(qty(R.plurals.eq_clipped, player.clips.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), player.clips), icon = LineIcons.Info)
    if (skipsDsd(player))
        Banner(str(R.string.eq_not_applied_body), title = str(R.string.eq_not_applied), icon = LineIcons.Info)
}

/** ¿Lo que suena es DSD que sale sin procesar, con algo encendido? Lo dice la ruta de señal. */
private fun skipsDsd(player: Player): Boolean {
    val skipped = setOf(str(R.string.pl_eq_not_dsd), str(R.string.pl_not_dsd))
    return player.dsp.active && player.current != null && player.path?.stages.orEmpty().any { it.detail in skipped }
}

/** Qué preajuste es, si está cambiado y de dónde salió, y qué le pasa a la señal. */
private fun eqState(player: Player): String {
    val s = player.dsp
    val p = s.preset
    val saved = (Eq.BUILT_IN + player.userPresets).firstOrNull { it.name == s.base }
    val name = Eq.label(p.name).let { if (saved != null && saved != p) str(R.string.eq_modified, it) else it }
    // El nombre a secas ya lo dice la ficha elegida.
    val what = if (p.source != null || saved == null || saved != p) listOfNotNull(name, p.source).joinToString(" · ") + "\n" else ""
    return what + str(when {
        skipsDsd(player) -> R.string.eq_not_applied
        !s.eqOn && !s.active -> R.string.eq_off_intact
        !s.eqOn -> R.string.eq_off_processed
        s.active -> R.string.eq_processed_not_bp
        else -> R.string.eq_flat_intact
    })
}

/** Los preajustes incluidos y los propios (`.chips`), de borde a borde; el elegido queda a la vista. */
@Composable
private fun PresetChips(player: Player, onPick: (Eq.Preset) -> Unit) {
    val scroll = rememberScrollState()
    val base = player.dsp.base
    var span by remember { mutableStateOf<IntRange?>(null) }
    LaunchedEffect(base, span, scroll.viewportSize) {
        val at = span ?: return@LaunchedEffect
        val view = scroll.viewportSize
        if (view > 0 && (at.first < scroll.value || at.last > scroll.value + view)) scroll.scrollTo(at.first)
    }
    SourceChips(Modifier.bleed(18.dp), scroll, horizontal = 18.dp) {
        (Eq.BUILT_IN + player.userPresets).forEach { pr ->
            val on = base == pr.name
            Chip(Eq.label(pr.name), if (!on) Modifier else Modifier.onPlaced {
                val x = it.positionInParent().x.toInt()
                span = x..x + it.size.width
            }, selected = on, onClick = { onPick(pr) })
        }
    }
}

private fun cleanName(file: String) = file.substringBeforeLast('.').removeSuffix(" ParametricEQ").removeSuffix(" GraphicEQ").ifBlank { str(R.string.eq_imported) }

/** Automática o manual y, a mano, cuánto. */
@Composable
private fun PreampSheet(player: Player) {
    val p = player.dsp.preset
    fun set(n: Eq.Preset) = player.updateDsp(player.dsp.copy(preset = n))
    val title = str(R.string.eq_preamp)
    SheetTitle(title)
    SheetText(str(R.string.eq_preamp_body))
    OptionTabs(listOf(str(R.string.eq_automatic), str(R.string.eq_manual)), if (p.autoPreamp) 0 else 1,
        { set(p.copy(autoPreamp = it == 0, preamp = if (it == 1) p.preampDb else p.preamp)) })
    if (!p.autoPreamp) {
        RangeSlider(p.preamp.toFloat(), { set(p.copy(preamp = Math.round(it * 2) / 2.0)) }, title, Modifier.padding(horizontal = 8.dp),
            range = -20f..6f, valueText = db(p.preamp))
        SheetText(str(R.string.eq_manual_x, db(p.preamp), db(Eq.autoPreamp(p.bands))))
    }
    EqWarnings(player)
}

/** El balance entre los dos canales; cerca del centro se queda en el centro. */
@Composable
private fun BalanceSheet(player: Player) {
    val balance = player.dsp.balance
    fun set(v: Double) = player.updateDsp(player.dsp.copy(balance = v))
    val title = str(R.string.balance)
    SheetTitle(title)
    SheetText(str(R.string.eq_balance_body))
    RangeSlider(balance.toFloat(), { v -> set((Math.round(v * 20) / 20.0).let { if (abs(it) < 0.025) 0.0 else it }) }, title,
        Modifier.padding(horizontal = 8.dp), range = -1f..1f, center = true, valueText = Player.balanceText(balance))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(str(R.string.left), style = NbType.secondary, modifier = Modifier.weight(1f))
        Text(Player.balanceText(balance), style = NbType.chip, color = Nb.ink)
        Text(str(R.string.right), style = NbType.secondary, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
    if (balance != 0.0) SecondaryButton(str(R.string.center), { set(0.0) }, Modifier.fillMaxWidth())
}

/** La banda elegida: su ganancia y, en paramétrico, su tipo, frecuencia, Q y quitarla. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandEditor(p: Eq.Preset, i: Int, b: Eq.Band, onChange: (Eq.Band) -> Unit, onRemove: () -> Unit) {
    @Composable fun setting(label: String, value: String, slider: @Composable (Modifier) -> Unit) = Column {
        Row {
            Text(label, style = NbType.sub, modifier = Modifier.weight(1f))
            Text(value, style = NbType.chip.tabular(), color = Nb.ink)
        }
        slider(Modifier.padding(horizontal = 8.dp))
    }
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(str(R.string.eq_band_x, i + 1, hz(b.freq)), style = NbType.optionTitle, color = Nb.ink)
        if (!p.kind.graphic) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Eq.Type.entries.forEach { t -> Chip(t.label, selected = t == b.type, onClick = { onChange(b.copy(type = t)) }) }
        }
        if (b.type.hasGain) {
            val steps = if (p.kind.graphic) 2 else 10
            val label = str(R.string.eq_gain)
            setting(label, db(b.gain)) { m ->
                RangeSlider(b.gain.toFloat(), { onChange(b.copy(gain = Math.round(it * steps) / steps.toDouble())) }, label, m,
                    range = -15f..15f, center = true, valueText = db(b.gain))
            }
        }
        if (!p.kind.graphic) {
            val rate = str(R.string.eq_frequency)
            setting(rate, hz(b.freq)) { m ->
                RangeSlider(xOf(b.freq).toFloat(), { onChange(b.copy(freq = Math.round(fOf(it.toDouble())).toDouble())) }, rate, m, valueText = hz(b.freq))
            }
            val q = String.format(UiText.locale, "%.2f", b.q)
            val qx = ((ln(b.q) - ln(0.1)) / (ln(10.0) - ln(0.1))).toFloat()
            setting("Q", q) { m ->
                RangeSlider(qx.coerceIn(0f, 1f), { onChange(b.copy(q = Math.round(0.1 * 100.0.pow(it.toDouble()) * 100) / 100.0)) }, "Q", m, valueText = q)
            }
            TextLink(str(R.string.eq_remove_band), onRemove, color = Nb.danger)
        }
    }
}

// ---------------------------------------------------------------- AutoEQ

/** Lo encontrado y a qué responde: hasta que llega lo de ahora, no se puede decir que no hay nada. */
private class AutoEqFound(val query: String, val result: Result<List<AutoEq.Entry>>)

/** Buscar un audífono en AutoEQ: escribir el modelo y elegirlo carga su corrección como preset y vuelve al ecualizador. */
@Composable
internal fun AutoEqPage(player: Player, onBack: () -> Unit) {
    val context = LocalContext.current
    val auto = remember { AutoEq(java.io.File(context.cacheDir, "autoeq")) }
    AutoEqPage(player, onBack, search = { auto.search(it) }, load = { auto.load(it) })
}

@Composable
internal fun AutoEqPage(player: Player, onBack: () -> Unit, search: suspend (String) -> List<AutoEq.Entry>, load: suspend (AutoEq.Entry) -> Eq.Preset) {
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<AutoEqFound?>(null) }
    /** La corrección que se está bajando, y la que no se pudo bajar con su motivo. */
    var loading by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<Pair<String, Throwable>?>(null) }
    val scope = rememberCoroutineScope()
    val short = query.trim().length < 2
    LaunchedEffect(query) {
        failed = null
        if (short) { found = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        found = AutoEqFound(query, attempt { search(query) })
    }
    // Lo anterior sigue a la vista mientras se busca con lo que se acaba de escribir, si había algo.
    val shown = found?.takeIf { it.query == query || !it.result.getOrNull().isNullOrEmpty() }?.result
    val list = shown?.getOrNull()
    fun pick(e: AutoEq.Entry) {
        if (loading != null) return
        loading = e.path; failed = null
        scope.launch {
            attempt { load(e) }.onSuccess { player.addPreset(it); onBack() }.onFailure { failed = e.name to it }
            loading = null
        }
    }
    KeyboardPage {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
            item(key = "head") { ScreenHeader("AutoEQ", onBack = onBack, subtitle = str(R.string.equalizer)) }
            item(key = "field") {
                SearchField(query, { query = it }, Modifier.padding(bottom = 14.dp), placeholder = str(R.string.eq_autoeq_hint),
                    clearLabel = str(R.string.delete), iconSize = 18.dp, endPadding = 7.dp, form = true)
            }
            failed?.let { (name, why) -> item(key = "failed") { Problem(str(R.string.eq_fix_failed, name), why, Modifier.padding(bottom = 14.dp)) } }
            when {
                short -> item(key = "about") { Text(str(R.string.eq_autoeq_subtitle), style = NbType.sub, modifier = Modifier.padding(horizontal = 6.dp)) }
                shown == null -> item(key = "loading") { SkeletonRows(5, gap = 14.dp, label = str(R.string.searching)) }
                list == null -> item(key = "error") { Problem(str(R.string.eq_index_failed), shown.exceptionOrNull()) }
                list.isEmpty() -> item(key = "none") { EmptyState(str(R.string.no_results), body = str(R.string.eq_no_results, query)) }
                else -> itemsIndexed(list, key = { _, e -> e.path }) { i, e -> AutoEqRow(e, i == 0, i == list.lastIndex, loading) { pick(e) } }
            }
        }
    }
}

/** El resultado de [block]; si se canceló (se escribió otra cosa o se salió), no es un error. */
internal suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try { Result.success(block()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) }

/** Lo que falló y por qué; sin red, el motivo del sistema viene en inglés y con la dirección. */
@Composable
private fun Problem(title: String, why: Throwable?, modifier: Modifier = Modifier) {
    val offline = why == null || why is java.net.UnknownHostException || why is java.net.SocketException || why is java.net.SocketTimeoutException
    val text = why?.message?.takeIf { !offline && it.isNotBlank() } ?: str(R.string.no_connection)
    Banner(text.replaceFirstChar { it.uppercase() }, modifier, title = title, tone = BannerTone.Bad, icon = LineIcons.Info)
}

/** Un audífono: su nombre y quién lo midió. Mientras baja la corrección de uno, los demás esperan atenuados. */
@Composable
private fun AutoEqRow(e: AutoEq.Entry, first: Boolean, last: Boolean, loading: String?, onPick: () -> Unit) {
    val mine = loading == e.path
    Column(Modifier.fillMaxWidth().glassSlice(first, last).padding(start = 13.dp, end = 13.dp, top = if (first) 3.dp else 0.dp, bottom = if (last) 3.dp else 0.dp)) {
        if (!first) GroupDivider()
        Row(Modifier.fillMaxWidth().dimmed(loading != null && !mine).heightIn(min = if (first) 56.dp else 55.dp)
            .clickable(enabled = loading == null, role = Role.Button, onClick = onPick).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(e.name, style = NbType.rowTitle, color = Nb.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (mine) StatusLine(str(R.string.loading), tone = StatusTone.Scan, style = NbType.status.copy(fontSize = 12.5.sp))
                else Text(str(R.string.eq_measured_by, e.source), style = NbType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
        }
    }
}
