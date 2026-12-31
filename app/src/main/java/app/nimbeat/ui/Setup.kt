package app.nimbeat.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.library.dropbox.DropboxConnector
import app.nimbeat.library.scan.ScanState
import app.nimbeat.library.tidal.TidalState
import app.nimbeat.player.BtProfile
import app.nimbeat.player.Player
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.Chip
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.RadioRow
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.SecondaryButton
import app.nimbeat.ui.components.SmallButton
import app.nimbeat.ui.components.TextLink
import app.nimbeat.ui.components.reduceMotion

// Asistente de primer inicio (D-154, D-276): `fidelidad/prototipo/asistente` (`.wz` en su CSS).

/** Los cinco pasos con barra de progreso; el 0 es la bienvenida y [SUMMARY], el resumen. */
private const val STEPS = 5
private const val SUMMARY = 6

/**
 * Bienvenida, perfil, fuentes, sonido, apariencia, permisos (D-345) y resumen. Cada elección se guarda al momento. Saltarlo lleva a Inicio,
 * que ofrece seguir; cerrar la app a mitad lo retoma con «Welcome back». Se repite desde You › About. Conectar una fuente
 * se hace aquí mismo y vuelve al paso de Fuentes.
 */
@Composable
internal fun SetupWizard(library: Library, player: Player, ui: UiSettings, sheets: Sheets) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val step = ui.setupStep.coerceIn(0, SUMMARY)
    // Fuera de cada paso: al volver de conectar una fuente, la lista sigue donde estaba.
    val scroll = key(step, ui.setupResume) { rememberScrollState() }
    val cloud = remember { CloudMemory() }
    // Al retomarlo se empieza por «Welcome back», aunque la app se haya cerrado conectando una fuente.
    LaunchedEffect(ui.setupResume) { if (ui.setupResume) page = null }
    val context = LocalContext.current
    val pause = { useSuggestedProfile(player, ui); ui.pauseSetup() }
    val close = {
        ui.pauseSetup()
        sheets.snack = Snack(context.getString(R.string.setup_closed))
    }
    val first = if (ui.setupRerun) 1 else 0
    BackHandler {
        when {
            ui.setupResume || step == 0 -> pause()
            step > first -> ui.changeSetupStep(step - 1)
            else -> close()
        }
    }
    CompositionLocalProvider(LocalSheets provides sheets) {
        BoxWithConstraints(Modifier.fillMaxSize().testTag("setup")) {
            val wide = maxWidth >= WIDE
            AmbientBackground(Modifier.fillMaxSize().then(if (sheets.open) Modifier.clearAndSetSemantics { } else Modifier), tones = setupMesh()) {
                Box(Modifier.fillMaxSize().statusBarsPadding().sideInsets()) {
                    val at = page
                    val connect = rememberConnect(library) { page = connectPage(it) }
                    if (at != null) ConnectPage(library, at, connect, onBack = { page = null })
                    else Column(Modifier.fillMaxSize().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
                        when {
                            ui.setupResume -> Resume(ui, step, scroll)
                            step == 0 -> Welcome(ui, scroll, pause)
                            else -> {
                                StepBar(ui, step, onClose = close) { sheets.show { SkipSheet(player, ui, pause) } }
                                Body(scroll) {
                                    when (step) {
                                        1 -> ProfileStep(player, ui)
                                        2 -> SourcesStep(library, cloud, connect::open)
                                        3 -> SoundStep(player, ui)
                                        4 -> LookStep(ui)
                                        5 -> PermissionsStep(library, player)
                                        else -> Summary(library, player, ui)
                                    }
                                }
                                StepButton(library, player, ui, step)
                            }
                        }
                    }
                }
            }
            // La vuelta del navegador puede llegar con cualquier paso a la vista, o con la app recién abierta.
            val login by library.dropbox.state.collectAsState()
            DropboxFolderSheet(library, login)
            SheetOverlay(sheets)
            SnackOverlay(sheets, wide, player = true)
        }
    }
}

/** El fondo del asistente: el color de reposo elegido, y no la portada, para verlo cambiar en el paso de apariencia. */
@Composable
private fun setupMesh(): List<Color> =
    CoverColor.restingMesh(Nb.palette, Nb.dark).let { if (Nb.dark) it else listOf(it[0], Color(0xFFF3D3CF), it[2]) }

/** Sin perfil elegido se usa el sugerido: es lo que el asistente muestra marcado y lo que dice la hoja de saltar. */
private fun useSuggestedProfile(player: Player, ui: UiSettings) {
    if (ui.profile == null && !ui.setupRerun) chooseProfile(suggestedProfile(player), player, ui)
}

private fun connectedDac(player: Player): Player.LocalOutput? {
    val dacs = player.localOutputs.filter { it.kind == Player.LocalKind.USB && it.connected }
    return dacs.firstOrNull { it.key == player.deviceKey } ?: dacs.firstOrNull()
}

private fun suggestedProfile(player: Player) = if (connectedDac(player) != null) ListenerProfile.AUDIOPHILE else ListenerProfile.ESSENTIAL

/** El perfil que se ve marcado. Al repetir la configuración sin haber elegido nunca, el mismo que muestra You. */
private fun shownProfile(player: Player, ui: UiSettings) =
    ui.profile ?: if (ui.setupRerun) ListenerProfile.AUDIOPHILE else suggestedProfile(player)

/** El perfil cambia el valor de partida de ReplayGain (Audiófilo lo apaga; Esencial nivela por álbum) y si Avanzado sale plegado. */
internal fun chooseProfile(p: ListenerProfile, player: Player, ui: UiSettings) {
    ui.changeProfile(p)
    player.changeReplayGain(if (p == ListenerProfile.AUDIOPHILE) Player.RgMode.OFF else Player.RgMode.ALBUM)
}

private fun profileName(p: ListenerProfile) = str(if (p == ListenerProfile.AUDIOPHILE) R.string.setup_audiophile else R.string.setup_essential)

// ---------------------------------------------------------------- marco

private fun stepName(step: Int) = str(when (step) { 1 -> R.string.setup_profile; 2 -> R.string.setup_sources; 3 -> R.string.setup_sound; 4 -> R.string.setup_look; else -> R.string.perm_title })

/** Márgenes negativos del CSS: [top] y [bottom] acercan lo que está arriba y abajo. */
private fun Modifier.pull(top: Dp = 0.dp, bottom: Dp = 0.dp) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    layout(p.width, (p.height - top.roundToPx() - bottom.roundToPx()).coerceAtLeast(0)) { p.place(0, -top.roundToPx()) }
}

private val LEAD get() = NbType.body.copy(fontSize = 15.5.sp, color = Nb.muted)
private fun title(size: Float) = NbType.screenTitle.copy(fontSize = size.sp, lineHeight = 1.08.em, letterSpacing = (-0.9).sp)

/** El contenido del paso (`.body`): se desplaza entre la barra de progreso y el botón. */
@Composable
private fun ColumnScope.Body(scroll: ScrollState, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 6.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

/** Como [Body], con el contenido al medio cuando sobra lugar (bienvenida y «Welcome back»). */
@Composable
private fun ColumnScope.CenteredBody(scroll: ScrollState, gap: Dp, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight).padding(top = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically), content = content)
    }
}

/** Botón del asistente (`.wz .foot .btn`): 52 de alto y 15,5; el secundario, 48. */
@Composable
private fun WideButton(text: String, onClick: () -> Unit, secondary: Boolean = false) {
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = if (secondary) 48.dp else 52.dp).clip(shape)
        .then(if (secondary) Modifier.background(Nb.glass, shape).border(1.dp, Nb.line, shape) else Modifier.background(Nb.primary, shape))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(text, style = NbType.button.copy(fontSize = 15.5.sp), color = if (secondary) Nb.ink else Nb.onPrimary, textAlign = TextAlign.Center)
    }
}

/** Volver (o cerrar, al repetirlo), los cinco tramos y «Skip»; debajo, en qué paso está (`.top` y `.prg`). */
@Composable
private fun StepBar(ui: UiSettings, step: Int, onClose: () -> Unit, onSkip: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ui.setupRerun && step == 1) IconButton44(LineIcons.Close, str(R.string.close), onClose, plain = true)
        else IconButton44(LineIcons.Back, str(R.string.back), { ui.changeSetupStep(step - 1) }, plain = true)
        val now = step.coerceAtMost(STEPS)
        val label = str(R.string.setup_step_of_named, now, STEPS, stepName(now))
        Row(Modifier.weight(1f).semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(now.toFloat(), 1f..STEPS.toFloat(), STEPS - 2) },
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(STEPS) { i ->
                val fill by animateFloatAsState(if (i < step) 1f else 0f, tween(300, easing = EaseOut), label = "step-$i")
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Nb.line)) {
                    Box(Modifier.fillMaxWidth(fill).height(6.dp).background(Nb.primary, RoundedCornerShape(3.dp)))
                }
            }
        }
        if (step < SUMMARY && !ui.setupRerun) TextLink(str(R.string.setup_skip), onSkip, inset = 8.dp)
    }
    if (step < SUMMARY) {
        val at = str(R.string.setup_step_of_named, step, STEPS, stepName(step))
        Text(if (ui.setupRerun) str(R.string.setup_step_again, at) else at, style = NbType.sub, modifier = Modifier.pull(top = 4.dp))
    }
}

@Composable
private fun StepButton(library: Library, player: Player, ui: UiSettings, step: Int) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(null)
    val text = str(when {
        step == SUMMARY -> if (ui.setupRerun) R.string.setup_save else R.string.setup_finish
        step == STEPS -> R.string.setup_see_summary
        step == 2 && sources?.isEmpty() == true -> R.string.setup_continue_without_music
        else -> R.string.setup_next
    })
    WideButton(text, {
        if (step == 1) useSuggestedProfile(player, ui)
        if (step == SUMMARY) ui.finishSetup() else ui.changeSetupStep(step + 1)
    })
}

@Composable
private fun StepTitle(text: String, body: String? = null) {
    val style = title(30f)
    Text(text, style = style, color = Nb.ink, modifier = Modifier.semantics { heading() }.cssLineBox(style))
    if (body != null) Text(body, style = LEAD)
}

/** Explicación bajo unas opciones (`.sub` con margen de 6): queda a 8 de ellas. */
@Composable
private fun Note(text: String) = Text(text, style = NbType.sub, modifier = Modifier.pull(top = 6.dp).padding(horizontal = 6.dp))

/** Rótulo (`.glab`): lo que sigue queda a 8. */
@Composable
private fun Label(text: String) = GroupLabel(text, Modifier.pull(bottom = 6.dp))

/** La barra de avance (`.bar`): 8 de alto. */
@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Nb.line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).background(Nb.ink))
    }
}

// ---------------------------------------------------------------- bienvenida, retomar y saltar

/** La marca (`.mark.breathe`): la nube cruzada por el pulso, que crece un 4 % cada 6 segundos. */
@Composable
private fun Mark() {
    val context = LocalContext.current
    val still = remember(context) { reduceMotion(context) }
    val breath = if (still) 1f else {
        val size by rememberInfiniteTransition(label = "mark").animateFloat(1f, 1.04f, infiniteRepeatable(tween(3000, easing = EaseInOut), RepeatMode.Reverse), label = "breathe")
        size
    }
    val ink = Nb.ink
    val name = str(R.string.setup_logo)
    Canvas(Modifier.size(96.dp).scale(breath).semantics { contentDescription = name }) {
        scale(size.width / 120f, size.width / 120f, Offset.Zero) {
            drawCircle(Color(0xFFC23B22), 28f, Offset(46f, 62f), alpha = .55f)
            drawCircle(Color(0xFF1F5FD1), 32f, Offset(72f, 52f), alpha = .5f)
            drawCircle(Color(0xFF1A7A43), 22f, Offset(66f, 78f), alpha = .5f)
            val pulse = Path().apply {
                moveTo(14f, 70f); relativeLineTo(22f, 0f); relativeLineTo(6f, -16f); relativeLineTo(8f, 30f); relativeLineTo(8f, -40f)
                relativeLineTo(8f, 34f); relativeLineTo(6f, -8f); relativeLineTo(34f, 0f)
            }
            drawPath(pulse, ink, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun ColumnScope.Welcome(ui: UiSettings, scroll: ScrollState, onLater: () -> Unit) {
    val language = appLanguage()
    CenteredBody(scroll, 18.dp) {
        Mark()
        val style = title(38f)
        Text(str(R.string.setup_tagline), style = style, color = Nb.ink, modifier = Modifier.semantics { heading() }.cssLineBox(style))
        Text(str(R.string.setup_welcome_body), style = LEAD)
        Chip(language.spoken, onClick = language.open, icon = LineIcons.Globe, iconSize = 18.dp, gap = 8.dp)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WideButton(str(R.string.setup_later), onLater, secondary = true)
        WideButton(str(R.string.setup_start), { ui.changeSetupStep(1) })
    }
    Text(str(R.string.setup_welcome_foot), style = NbType.sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

/** «Welcome back» (`RES`): la app se cerró con el asistente a medias. */
@Composable
private fun ColumnScope.Resume(ui: UiSettings, step: Int, scroll: ScrollState) {
    CenteredBody(scroll, 16.dp) {
        Mark()
        StepTitle(str(R.string.setup_back_title))
        if (step > STEPS) Text(str(R.string.setup_back_summary), style = LEAD)
        else {
            val name = stepName(step)
            val body = str(R.string.setup_back_body, name, step, STEPS)
            Text(buildAnnotatedString {
                val i = body.indexOf(name)
                append(body.substring(0, i))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Nb.ink)) { append(name) }
                append(body.substring(i + name.length))
            }, style = LEAD)
        }
        ProgressBar((step - 1f) / STEPS)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WideButton(str(R.string.setup_start_over), { ui.resumeSetup(0) }, secondary = true)
        WideButton(str(R.string.setup_continue), { ui.resumeSetup() })
    }
}

/** «Skip setup?» (`SH.skip`): con qué queda la app mientras tanto. */
@Composable
private fun SkipSheet(player: Player, ui: UiSettings, onSkip: () -> Unit) {
    val sheets = LocalSheets.current
    val dac = connectedDac(player)
    SheetTitle(str(R.string.setup_skip_title))
    SheetText(str(R.string.setup_skip_body, listOfNotNull(
        str(R.string.setup_skip_profile, profileName(shownProfile(player, ui))),
        if (dac != null) str(R.string.setup_skip_usb, player.profileOf(dac.key).output.label) else null,
        str(when (ui.themeMode) { ThemeMode.SYSTEM -> R.string.setup_skip_theme_system; ThemeMode.LIGHT -> R.string.setup_skip_theme_light; ThemeMode.DARK -> R.string.setup_skip_theme_dark }),
        if (ui.coverColor) str(R.string.setup_summary_cover) else str(R.string.setup_skip_resting, Nb.palette.name),
    ).joinToString(", ")))
    PrimaryButton(str(R.string.setup_skip_now), { sheets.close(); onSkip() }, Modifier.fillMaxWidth())
    SecondaryButton(str(R.string.setup_keep_going), { sheets.close() }, Modifier.fillMaxWidth())
}

// ---------------------------------------------------------------- 1 · perfil

@Composable
private fun ProfileStep(player: Player, ui: UiSettings) {
    StepTitle(str(R.string.setup_profile_title), str(R.string.setup_profile_body))
    val suggested = suggestedProfile(player)
    val chosen = shownProfile(player, ui)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ListenerProfile.entries.forEach { p ->
            val audiophile = p == ListenerProfile.AUDIOPHILE
            ProfileChoice(profileName(p), str(if (audiophile) R.string.setup_audiophile_lead else R.string.setup_essential_lead),
                str(if (audiophile) R.string.setup_audiophile_points else R.string.setup_essential_points).lines(), p == chosen,
                tag = if (ui.profile != null || ui.setupRerun || p != suggested) null
                    else str(if (audiophile) R.string.setup_suggested_dac else R.string.setup_suggested)) {
                // El que ya está no se vuelve a aplicar: cambiaría el ReplayGain elegido a mano (D-271).
                if (p != ui.profile) chooseProfile(p, player, ui)
            }
        }
    }
}

/** Un perfil (`.choice`): el elegido lleva el borde de tinta. */
@Composable
private fun ProfileChoice(name: String, lead: String, points: List<String>, selected: Boolean, tag: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Nb.glass, shape)
        .border(if (selected) 2.5.dp else 1.5.dp, if (selected) Nb.ink else Nb.glassLine, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(17.5.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(top = 2.dp).size(22.dp).border(2.dp, if (selected) Nb.ink else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(11.dp).background(Nb.ink, CircleShape))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = NbType.section.copy(fontWeight = FontWeight.Bold), color = Nb.ink)
            Text(lead, style = NbType.body.copy(fontSize = 14.sp), color = Nb.muted)
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val dot = Nb.muted
                points.forEach { point ->
                    Row {
                        Canvas(Modifier.size(18.dp, 20.25.dp)) { drawCircle(dot, 2.4.dp.toPx(), Offset(5.dp.toPx(), size.height / 2)) }
                        Text(point, style = NbType.body.copy(fontSize = 13.5.sp), color = Nb.muted)
                    }
                }
            }
            if (tag != null) Text(tag, style = NbType.pill, color = Nb.good,
                modifier = Modifier.background(Nb.okBg, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 3.dp))
        }
    }
}

// ---------------------------------------------------------------- 2 · fuentes

/** Una fila con ícono (`.srow`): 64 de alto, título de 15 y detalle de 12,5; [end] es lo que se puede hacer. */
@Composable
private fun SetupRow(
    icon: ImageVector, title: String, detail: String, first: Boolean = false, detailColor: Color = Nb.muted, onClick: (() -> Unit)? = null,
    below: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null,
) {
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 64.dp else 63.dp)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { })
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowIcon(icon, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.optionTitle, color = Nb.ink)
            Text(detail, style = NbType.secondary.tabular(), color = detailColor)
            below?.invoke()
        }
        end?.invoke()
    }
}

/** Lo que hay que recordar de la nube mientras se conecta una fuente: las que ya se vieron con música. */
private class CloudMemory { var seen: Set<Long>? = null }

/** Las fuentes que se pueden conectar, en el orden del prototipo. */
private val SOURCE_ROWS = listOf(setOf(SourceKind.LOCAL), setOf(SourceKind.DROPBOX), SourceKind.NETWORK.toSet(), SourceKind.SERVERS.toSet(), setOf(SourceKind.TIDAL))

@Composable
private fun SourcesStep(library: Library, cloud: CloudMemory, open: (SettingsPage) -> Unit) {
    val rows by remember { library.dao.sourceRows() }.collectAsState(null)
    val songs by remember { library.dao.trackCount() }.collectAsState(null)
    val shared by remember { library.dao.duplicateTrackCount() }.collectAsState(0)
    val scans by library.scans.collectAsState()
    val login by library.dropbox.state.collectAsState()
    val tidal by library.tidal.state.collectAsState()
    val sheets = LocalSheets.current
    val context = LocalContext.current
    val list = rows.orEmpty()
    // La carpeta sin música que se está cambiando por otra; -1 al agregar una nueva.
    var replacing by rememberSaveable { mutableStateOf(-1L) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        list.firstOrNull { it.id == replacing && it.root != uri.toString() }?.let { library.remove(it.id) }
        library.addLocalFolder(uri)
    }
    fun phone(empty: SourceRow? = null) { replacing = empty?.id ?: -1L; picker.launch(null) }
    fun dropbox() = sheets.show { DropboxSheet { openDropbox(context, library, list) } }
    fun add(row: Int) = when (row) {
        0 -> phone()
        1 -> dropbox()
        2 -> open(SettingsPage.AddNetwork())
        3 -> open(SettingsPage.ConnectServer())
        else -> open(if (tidal.available) SettingsPage.TidalLogin else SettingsPage.Tidal)
    }

    StepTitle(str(R.string.setup_sources_title), str(R.string.setup_sources_body))
    CloudCard(list, songs, shared, list.any { scans[it.id]?.running == true }, cloud)
    val dropboxes = list.any { it.kind == SourceKind.DROPBOX }
    if (dropboxes && login !is DropboxConnector.State.Idle && login !is DropboxConnector.State.Choose) DropboxLogin(login) { library.dropbox.reset() }
    GlassGroup(Modifier.fillMaxWidth()) {
        SOURCE_ROWS.forEachIndexed { i, kinds ->
            val connected = list.filter { it.kind in kinds }.sortedBy { it.id }
            if (connected.isEmpty()) {
                if (i == 1 && login is DropboxConnector.State.Waiting) SetupRow(LineIcons.Cloud, "Dropbox", str(R.string.sources_dropbox_waiting),
                    onClick = { library.dropbox.reset() }) { RowAction(str(R.string.cancel)) }
                else if (i == 1 && login is DropboxConnector.State.Working) SetupRow(LineIcons.Cloud, "Dropbox", str(R.string.sources_dropbox_connecting))
                else {
                    val failed = (login as? DropboxConnector.State.Failed)?.takeIf { i == 1 }
                    val how = str(when (i) {
                        0 -> R.string.setup_src_phone_sub
                        1 -> R.string.sources_add_dropbox_short
                        2 -> R.string.sources_add_network_short
                        3 -> R.string.sources_add_server_short
                        else -> if (tidal.available) R.string.setup_src_tidal_sub else R.string.sources_add_tidal_unset
                    })
                    SetupRow(sourceIcon(i), sourceKindTitle(i), failed?.message ?: how, first = i == 0, detailColor = if (failed != null) Nb.danger else Nb.muted,
                        onClick = { if (failed != null) openDropbox(context, library, list) else add(i) }) {
                        RowAction(str(if (failed != null) R.string.retry else R.string.setup_add))
                    }
                }
            } else connected.forEachIndexed { k, s ->
                ConnectedRow(s, i, scans[s.id], tidal, first = i == 0 && k == 0, onRetry = { library.scan(s.id) },
                    onPick = { if (i == 0) phone(s) else add(i) },
                    onReconnect = {
                        if (s.kind == SourceKind.DROPBOX) openDropbox(context, library, list)
                        else reconnect(context, library, list, s, open)
                    })
            }
        }
    }
    if (list.isNotEmpty()) TextLink(str(R.string.setup_sources_add_more), {
        sheets.show {
            AddSourceSheet(tidal, onPhone = { sheets.close(); phone() }, onDropbox = { dropbox() }, onOpen = { page -> sheets.close(); open(page) })
        }
    })
    Text(str(R.string.setup_sources_scan_note), style = NbType.sub)
}

private fun openDropbox(context: android.content.Context, library: Library, list: List<SourceRow>) {
    val url = library.dropbox.begin(chooseAccount = list.any { it.kind == SourceKind.DROPBOX })
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun sourceIcon(row: Int) = when (row) { 0 -> LineIcons.Phone; 1 -> LineIcons.Cloud; 2 -> LineIcons.Folder; 3 -> LineIcons.Server; else -> LineIcons.Playing }

private fun sourceKindTitle(row: Int) = when (row) {
    0 -> str(R.string.sources_kind_phone)
    1 -> "Dropbox"
    2 -> str(R.string.network_folder)
    3 -> str(R.string.sources_add_server)
    else -> "Tidal"
}

/** Lo que hace la fila al tocarla (`.lnk`). */
@Composable
private fun RowAction(text: String) = Text(text, style = NbType.chip, color = Nb.ink, maxLines = 1)

/** Una fuente ya conectada: leyéndose, lista (✓), sin música, con un fallo o pidiendo iniciar sesión. */
@Composable
private fun ConnectedRow(
    s: SourceRow, row: Int, scan: ScanState?, tidal: TidalState, first: Boolean, onRetry: () -> Unit, onPick: () -> Unit, onReconnect: () -> Unit,
) {
    val title = s.label?.takeIf { it.isNotBlank() } ?: sourceKindTitle(row)
    val status = sourceStatus(s, scan, tidal)
    val folders = s.kind == SourceKind.LOCAL || s.kind == SourceKind.DROPBOX || s.kind in SourceKind.NETWORK
    when {
        scan?.running == true -> SetupRow(sourceIcon(row), title, scanLine(s, scan), first, below = if (s.kind == SourceKind.TIDAL) null else {
            { ProgressBar(progressOf(s, scan) ?: 0f, Modifier.padding(top = 6.dp)) }
        })
        status.problem == 2 || s.kind == SourceKind.TIDAL && !tidal.connected && status.problem == 1 ->
            SetupRow(sourceIcon(row), title, status.text, first, Nb.danger, onReconnect) { RowAction(str(R.string.reconnect)) }
        status.problem == 1 -> SetupRow(sourceIcon(row), title,
            (scan?.takeIf { it.phase == ScanState.Phase.ERROR }?.detail ?: s.lastError).orEmpty().lineSequence().first().trim().ifEmpty { status.text },
            first, Nb.danger, onRetry) { RowAction(str(R.string.retry)) }
        // Sin haberse leído todavía (recién agregada, o se canceló): cero canciones no quiere decir que no haya.
        s.files == 0 && s.lastScanAt <= 0 -> SetupRow(sourceIcon(row), title, status.text, first, onClick = onRetry) { RowAction(str(R.string.retry)) }
        s.files == 0 && folders -> SetupRow(sourceIcon(row), title, str(R.string.setup_src_empty), first, Nb.warn, onPick) { RowAction(str(R.string.setup_src_pick)) }
        else -> SetupRow(sourceIcon(row), title, listOf(qty(R.plurals.songs, s.files, thousands(s.files)), locationOf(s)).filter { it.isNotBlank() }.joinToString(" · "), first) {
            Icon(LineIcons.Check, str(R.string.setup_src_added), tint = Nb.good, modifier = Modifier.size(20.dp))
        }
    }
}

/** «Looking for music… 1,057 songs»; Tidal y las portadas dicen por qué parte van. */
private fun scanLine(s: SourceRow, scan: ScanState): String = when {
    s.kind == SourceKind.TIDAL || scan.detail == "Portadas" -> scanText(s, scan)
    scan.done > 0 -> str(R.string.setup_src_looking) + " " + qty(R.plurals.songs, scan.done, thousands(scan.done))
    else -> str(R.string.setup_src_looking)
}

/** La nube del asistente (`cloud()`), con cuántas canciones hay y cuántas están repetidas. Una fuente nueva aparece creciendo. */
@Composable
private fun CloudCard(list: List<SourceRow>, songs: Int?, shared: Int, scanning: Boolean, memory: CloudMemory) {
    val total = songs ?: 0
    val withMusic = list.filter { it.files > 0 }.mapTo(HashSet()) { it.id }
    val fresh = memory.seen?.let { withMusic - it }.orEmpty()
    val pop = remember { Animatable(1f) }
    var popping by remember { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(withMusic, songs != null) {
        if (songs == null) return@LaunchedEffect
        memory.seen = withMusic
        if (fresh.isEmpty()) return@LaunchedEffect
        popping = fresh
        pop.snapTo(0.4f)
        pop.animateTo(1f, tween(400, easing = CubicBezierEasing(0.2f, 1.4f, 0.4f, 1f)))
        popping = emptySet()
    }
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SetupCloud(list, 230.dp, popping.associateWith { pop.value })
        Text(when {
            total > 0 -> qty(R.plurals.setup_from_sources, list.size, qty(R.plurals.songs, total, thousands(total)), list.size)
            scanning -> str(R.string.setup_src_looking)
            else -> str(R.string.setup_no_music_yet)
        }, style = NbType.optionTitle.copy(fontWeight = FontWeight.ExtraBold).tabular(), color = Nb.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (shared > 0) Text(qty(R.plurals.setup_shared, shared, thousands(shared)), style = NbType.sub.tabular(), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** La nube de [width]: punteada mientras no hay fuentes. */
@Composable
private fun ColumnScope.SetupCloud(list: List<SourceRow>, width: Dp, grow: Map<Long, Float> = emptyMap()) {
    val modifier = Modifier.align(Alignment.CenterHorizontally).size(width, width * (152f / 300f))
    if (list.isNotEmpty()) return SourceCloud(list, modifier, grow = grow)
    val ink = Nb.ink.copy(alpha = .45f)
    val none = str(R.string.setup_sources_none)
    Canvas(modifier.semantics { contentDescription = none }) {
        val k = size.width / 300f
        scale(k, k, Offset.Zero) { drawPath(EMPTY_CLOUD, ink, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))) }
    }
}

/** «Connect Dropbox» (`SH.dropbox`): qué va a pasar antes de abrir el navegador. */
@Composable
private fun DropboxSheet(onOpen: () -> Unit) {
    val sheets = LocalSheets.current
    SheetTitle(str(R.string.setup_dropbox_title))
    SheetText(str(R.string.setup_dropbox_body))
    PrimaryButton(str(R.string.setup_dropbox_open), { sheets.close(); onOpen() }, Modifier.fillMaxWidth())
    SecondaryButton(str(R.string.cancel), { sheets.close() }, Modifier.fillMaxWidth())
}

/** La página de Tidal abierta en el asistente, como texto para que sobreviva a que Android vuelva a crear la pantalla. */
private fun connectPage(page: SettingsPage): String = if (page == SettingsPage.TidalWeb) "tidal-web" else "tidal"

/** Las páginas de Sources que se abren dentro del asistente (lo demás son hojas): al terminar o con Atrás se vuelve al paso. */
@Composable
private fun ConnectPage(library: Library, page: String, connect: Connect, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalTidalLibrary provides library, LocalBottomSpace provides 24.dp + bottom) {
        if (page == "tidal-web") TidalWebPage(library, onBack, onDone = onBack, onCode = { onBack(); connect.tidalCode() })
        else TidalSettingsPage(library, onBack, onLogin = { connect.open(SettingsPage.TidalLogin) }, onWeb = { connect.open(SettingsPage.TidalWeb) })
    }
}

// ---------------------------------------------------------------- 3 · sonido

/** Lo que se sabe de la ruta: su nivel, qué cambia y, de los seis pasos, cuáles. */
private class SetupPath(val title: String, val note: String, val color: Color, val steps: List<Boolean>)

/**
 * La ruta de la salida actual: la de verdad si algo está sonando; si no, lo que se sabe por los ajustes. Que un DAC reciba
 * los datos intactos solo se comprueba al reproducir, así que antes no se afirma (D-167).
 */
@Composable
private fun setupPath(player: Player, dac: Player.LocalOutput?): SetupPath? {
    val here = player.target == null && (dac == null || player.localKey == dac.key)
    val path = player.path.takeIf { player.current != null && here }
    val level = path?.level
    if (level != null) return SetupPath(level.label, soundSummary(player, path), toneColors(soundTone(level, path.stages)).first, shownSteps(player, path).map { it.changes })
    if (dac == null) return null
    val p = player.profileOf(dac.key)
    val exclusive = p.output == Player.Output.EXCLUSIVE || p.output == Player.Output.AUTO
    val loudness = player.rgMode != Player.RgMode.OFF
    val eq = here && player.dsp.active
    val volume = exclusive && p.volumeMode == Player.VolumeMode.SOFTWARE
    val steps = List(6) { it == 3 && (loudness || eq) || it == 4 && volume || it == 5 && p.output == Player.Output.SYSTEM }
    return when {
        loudness || eq || volume -> SetupPath(str(R.string.level_processed), str(when {
            loudness -> R.string.setup_path_loudness
            eq -> R.string.setup_path_eq
            else -> R.string.setup_path_volume
        }), Nb.warn, steps)
        p.output == Player.Output.SYSTEM -> SetupPath(str(R.string.level_mixed), str(R.string.setup_path_later), Nb.warn, steps)
        p.output == Player.Output.EXCLUSIVE -> SetupPath(str(R.string.setup_path_ready), str(R.string.setup_path_later), Nb.good, steps)
        else -> SetupPath(str(R.string.setup_path_untouched), str(R.string.setup_path_later), Nb.good, steps)
    }
}

@Composable
private fun SoundStep(player: Player, ui: UiSettings) {
    val dac = connectedDac(player)
    StepTitle(str(R.string.setup_sound_title))
    OutputCard(player, dac)
    if (dac != null && shownProfile(player, ui) == ListenerProfile.AUDIOPHILE) DacOptions(player, dac)
    else GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(str(R.string.setup_handled_title), style = NbType.optionTitle, color = Nb.ink)
        Text(handledText(player, dac), style = NbType.sub)
    }
    Label(str(R.string.setup_loudness))
    // «Automático» solo está si ya se eligió en Ajustes: el asistente no lo ofrece, pero tampoco lo esconde.
    val modes = listOf(Player.RgMode.OFF, Player.RgMode.ALBUM, Player.RgMode.TRACK) + listOfNotNull(Player.RgMode.AUTO.takeIf { player.rgMode == it })
    OptionTabs(modes.map { it.label }, modes.indexOf(player.rgMode), { player.changeReplayGain(modes[it]) })
    Note(str(if (player.rgMode == Player.RgMode.OFF) R.string.setup_rg_off_note else R.string.setup_rg_on_note))
    Text(str(R.string.setup_usb_permission), style = NbType.sub)
}

/** Dónde suena: el DAC conectado con su ruta, o la salida actual con lo que conviene saber de ella. */
@Composable
private fun OutputCard(player: Player, dac: Player.LocalOutput?) {
    val remote = player.target
    val local = player.localOutputs.firstOrNull { it.key == player.localKey }
    val bluetooth = dac == null && remote == null && local?.kind == Player.LocalKind.BLUETOOTH
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (dac != null) 10.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val icon = when {
                dac != null -> LineIcons.Dac
                remote != null -> LineIcons.Cast
                bluetooth -> LineIcons.Bluetooth
                local?.kind == Player.LocalKind.WIRED -> LineIcons.Volume
                else -> LineIcons.Phone
            }
            if (dac != null) RowIcon(icon, tint = Nb.onPrimary, iconSize = 18.dp, background = Nb.primary) else RowIcon(icon, iconSize = 18.dp)
            Column(Modifier.weight(1f)) {
                Text(if (dac != null) str(R.string.setup_sound_dac_connected, player.nameOf(dac)) else outputName(player), style = NbType.optionTitle, color = Nb.ink)
                Text(if (dac != null) str(R.string.kind_usb) else listOfNotNull(outputKind(player), player.btStatus[player.localKey]?.current?.text.takeIf { bluetooth })
                    .joinToString(" · "), style = NbType.sub)
            }
        }
        setupPath(player, dac)?.let { PathLine(it) }
        when {
            dac != null -> Unit
            bluetooth -> Banner(str(R.string.setup_bt_note), tone = BannerTone.Warn, icon = LineIcons.Info)
            else -> Text(str(R.string.setup_no_dac_note), style = NbType.sub)
        }
    }
}

private fun outputName(player: Player): String =
    player.target?.let(player::nameOf) ?: player.localOutputs.firstOrNull { it.key == player.localKey }?.let(player::nameOf) ?: player.deviceLabel

private fun outputKind(player: Player): String? =
    player.target?.kind?.label ?: player.localOutputs.firstOrNull { it.key == player.localKey }?.kind?.label

/** Los seis pasos de la ruta, en ámbar los que cambian el sonido, y el nivel debajo. */
@Composable
private fun PathLine(path: SetupPath) {
    val ink = Nb.ink
    Canvas(Modifier.fillMaxWidth().height(14.dp).clearAndSetSemantics { }) {
        val k = minOf(size.width / 280f, size.height / 16f)
        val left = (size.width - 280f * k) / 2
        val gap = 240f / (path.steps.size - 1).coerceAtLeast(1)
        drawLine(ink.copy(alpha = .35f), Offset(left + 20f * k, size.height / 2), Offset(left + 260f * k, size.height / 2), 1.5f * k)
        path.steps.forEachIndexed { i, changes -> drawCircle(if (changes) Color(0xFFC27A1E) else ink, 4.5f * k, Offset(left + (20f + i * gap) * k, size.height / 2)) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(path.title, style = NbType.chip, color = path.color)
        Text(path.note, style = NbType.sub, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** Modo USB, volumen y DSD del DAC conectado: los mismos ajustes y nombres de su página. */
@Composable
private fun DacOptions(player: Player, dac: Player.LocalOutput) {
    val live = dac.key == player.deviceKey
    var stored by remember(dac.key, live) { mutableStateOf(player.profileOf(dac.key)) }
    val p = if (live) Player.Profile(player.output, player.volumeMode, player.dsdPref, player.exclusiveVolume, player.reduceBits) else stored
    fun save(n: Player.Profile) { stored = n; player.editProfile(dac.key, n) }
    val enabled = !live || !player.busy
    Label(str(R.string.setup_usb_mode))
    // «Sistema» solo si ya se eligió en Ajustes.
    val outputs = Player.Output.entries.filter { it != Player.Output.SYSTEM || p.output == it }
    OptionTabs(outputs.map { it.label }, outputs.indexOf(p.output), { i -> if (live) player.selectOutput(outputs[i]) else save(p.copy(output = outputs[i])) },
        short = outputs.map { it.short }, enabled = enabled)
    Note(str(when (p.output) {
        Player.Output.AUTO -> R.string.dac_auto_note
        Player.Output.EXCLUSIVE -> R.string.dac_exclusive_note
        Player.Output.SHARED -> R.string.dac_shared_note
        Player.Output.SYSTEM -> R.string.dac_system_note
    }))
    if (p.output == Player.Output.EXCLUSIVE || p.output == Player.Output.AUTO) {
        Label(str(R.string.volume))
        val volumes = Player.VolumeMode.entries
        OptionTabs(volumes.map { it.label }, p.volumeMode.ordinal, { i -> if (live) player.selectVolumeMode(volumes[i]) else save(p.copy(volumeMode = volumes[i])) }, enabled = enabled)
    }
    if (p.output != Player.Output.SYSTEM) {
        Label("DSD")
        val dsd = Player.DsdPref.entries
        val locked = live && player.playing
        OptionTabs(dsd.map { it.label }, p.dsdPref.ordinal, { i -> if (live) player.setDsdPreference(dsd[i]) else save(p.copy(dsdPref = dsd[i])) }, enabled = !locked)
        Note(str(when {
            locked -> R.string.out_change_when_stopped
            p.dsdPref == Player.DsdPref.AUTO -> R.string.dac_dsd_auto_note
            p.dsdPref == Player.DsdPref.DOP -> R.string.dac_dsd_dop_note
            else -> R.string.dac_dsd_native_note
        }))
    }
}

/** «We'll handle the technical part»: qué hace de verdad la app con la salida actual. */
private fun handledText(player: Player, dac: Player.LocalOutput?): String {
    if (dac != null) {
        val p = player.profileOf(dac.key)
        val automatic = p.output == Player.Output.AUTO && p.volumeMode == Player.VolumeMode.AUTO && p.dsdPref == Player.DsdPref.AUTO
        return if (automatic) str(R.string.setup_handled_dac) else str(R.string.setup_handled_chosen, dacSummary(p))
    }
    val bluetooth = player.target == null && player.localOutputs.any { it.key == player.localKey && it.kind == Player.LocalKind.BLUETOOTH }
    return str(if (!bluetooth) R.string.setup_handled_other else when (player.btProfileOf(player.localKey).mode) {
        BtProfile.Mode.SYSTEM -> R.string.setup_handled_bt
        BtProfile.Mode.FOLLOW -> R.string.setup_handled_bt_follow
        BtProfile.Mode.FIXED -> R.string.setup_handled_bt_fixed
    })
}

// ---------------------------------------------------------------- 4 · apariencia

private fun themeName(mode: ThemeMode) = str(when (mode) { ThemeMode.SYSTEM -> R.string.system; ThemeMode.LIGHT -> R.string.light; ThemeMode.DARK -> R.string.dark })

@Composable
private fun LookStep(ui: UiSettings) {
    StepTitle(str(R.string.setup_look_title))
    Label(str(R.string.theme))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ThemeMode.entries.forEach { mode ->
            RadioRow(themeName(mode), ui.themeMode == mode, { ui.changeThemeMode(mode) }, description = if (mode == ThemeMode.SYSTEM) str(R.string.system_follows) else null)
        }
    }
    GlassGroup(Modifier.fillMaxWidth()) {
        SettingSwitch(str(R.string.setup_cover_color), ui.coverColor, ui::changeCoverColor, note = str(R.string.setup_cover_color_body), first = true)
    }
    Label(str(R.string.setup_resting))
    Text(str(if (ui.coverColor) R.string.setup_resting_body else R.string.setup_resting_always), style = NbType.sub, modifier = Modifier.pull(top = 6.dp).padding(horizontal = 6.dp))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Palettes.all.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p -> PaletteSwatch(p, p.id == ui.paletteId, Modifier.weight(1f), dot = 34.dp) { ui.setPalette(p) } }
            }
        }
    }
    val language = appLanguage()
    SetupRow(LineIcons.Globe, str(R.string.language_title), language.value, first = true, onClick = language.open) {
        Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------- 5 · permisos

@Composable
private fun PermissionsStep(library: Library, player: Player) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Permissions.noteShown(context) }
    StepTitle(str(R.string.perm_setup_title), str(R.string.perm_setup_body))
    PermissionList(library, player)
}

// ---------------------------------------------------------------- resumen

@Composable
private fun ColumnScope.Summary(library: Library, player: Player, ui: UiSettings) {
    val rows by remember { library.dao.sourceRows() }.collectAsState(null)
    val songs by remember { library.dao.trackCount() }.collectAsState(null)
    val list = rows.orEmpty().sortedByDescending { it.files }
    SetupCloud(list, 220.dp)
    val style = title(30f)
    Text(str(if (ui.setupRerun) R.string.setup_summary_again else R.string.setup_summary_title), style = style, color = Nb.ink, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() }.cssLineBox(style))
    GlassGroup(Modifier.fillMaxWidth()) {
        val profile = shownProfile(player, ui)
        SummaryRow(str(R.string.setup_profile), profileName(profile),
            str(if (profile == ListenerProfile.ESSENTIAL) R.string.setup_summary_essential_note else R.string.setup_summary_audiophile_note), first = true) { ui.changeSetupStep(1) }
        SummaryRow(str(R.string.setup_sources),
            if (list.isEmpty()) str(R.string.setup_sources_none) else str(R.string.you_connected_songs, qty(R.plurals.you_connected, list.size, list.size),
                qty(R.plurals.songs, songs ?: 0, thousands(songs ?: 0))),
            if (list.isEmpty()) str(R.string.setup_summary_sources_note) else list.joinToString { sourceTitle(it) }) { ui.changeSetupStep(2) }
        val dac = connectedDac(player)
        val path = setupPath(player, dac)
        SummaryRow(str(R.string.setup_sound),
            if (dac != null) player.nameOf(dac) + " · " + player.profileOf(dac.key).output.label else listOfNotNull(outputName(player), outputKind(player)).distinct().joinToString(" · "),
            if (dac != null && path != null && player.rgMode == Player.RgMode.OFF) path.title else str(R.string.setup_summary_loudness, player.rgMode.label)) { ui.changeSetupStep(3) }
        SummaryRow(str(R.string.setup_look), themeName(ui.themeMode) + " · " + if (ui.coverColor) str(R.string.setup_summary_cover) else Nb.palette.name,
            str(R.string.setup_summary_language, appLanguage().spoken)) { ui.changeSetupStep(4) }
    }
    Text(str(R.string.setup_summary_foot), style = NbType.sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun SummaryRow(title: String, value: String, note: String, first: Boolean = false, onChange: () -> Unit) {
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
            Text(title, style = NbType.secondary)
            Text(value, style = NbType.optionTitle.tabular(), color = Nb.ink)
            Text(note, style = NbType.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val label = str(R.string.setup_change_x, title)
        TextLink(str(R.string.change), onChange, Modifier.semantics { contentDescription = label })
    }
}

// ---------------------------------------------------------------- fuera del asistente

/** Logo (D-155): la nube de fuentes (tres círculos que se cruzan) atravesada por un pulso. */
@Composable
fun NimbeatLogo(modifier: Modifier = Modifier, color: Color = Nb.text, mood: Color = Nb.mood) {
    Canvas(modifier) {
        val w = size.minDimension
        drawCircle(mood.copy(alpha = 0.55f), w * 0.26f, Offset(w * 0.36f, w * 0.55f))
        drawCircle(color.copy(alpha = 0.18f), w * 0.30f, Offset(w * 0.60f, w * 0.45f))
        drawCircle(mood.copy(alpha = 0.30f), w * 0.20f, Offset(w * 0.70f, w * 0.66f))
        val p = Path().apply {
            moveTo(w * 0.04f, w * 0.56f); lineTo(w * 0.34f, w * 0.56f); lineTo(w * 0.42f, w * 0.30f)
            lineTo(w * 0.52f, w * 0.80f); lineTo(w * 0.60f, w * 0.44f); lineTo(w * 0.66f, w * 0.56f); lineTo(w * 0.96f, w * 0.56f)
        }
        drawPath(p, color, style = Stroke(w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Tarjeta de Inicio cuando el asistente quedó a medias (`V[6]`, D-154): cuántos pasos se hicieron, seguir o dejarlo. */
@Composable
fun FinishSetupCard(ui: UiSettings) {
    val sheets = LocalSheets.current
    val done = (ui.setupStep - 1).coerceIn(0, STEPS)
    val later = str(R.string.setup_card_dismissed)
    GlassCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(str(R.string.setup_card_title), style = NbType.cardTitle, color = Nb.ink)
        Text(qty(R.plurals.setup_card_body, done, done, STEPS), style = NbType.sub)
        ProgressBar(done.toFloat() / STEPS)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton(str(R.string.setup_continue), { ui.openSetup() })
            SmallButton(str(R.string.setup_card_dismiss), { ui.finishSetup(); sheets.snack = Snack(later) }, filled = false)
        }
    }
}
