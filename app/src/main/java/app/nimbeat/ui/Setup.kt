package app.nimbeat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.player.Player

/**
 * Asistente de primer inicio (D-154): Bienvenida, Perfil, Fuentes, Sonido, Apariencia y Resumen. Cada elección se
 * guarda al momento; al cerrarlo a mitad, Inicio ofrece retomarlo. Se repite desde Tú › Acerca de.
 * Los textos están en recursos, en inglés y español (D-152).
 */
@Composable
fun SetupWizard(library: Library, player: Player, ui: UiSettings, onAddSources: () -> Unit) {
    val step = ui.setupStep.coerceIn(0, LAST)
    BackHandler { if (step > 0 && !(ui.setupRerun && step == 1)) ui.changeSetupStep(step - 1) else ui.pauseSetup() }
    AmbientBackground(Modifier.fillMaxSize().testTag("setup")) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            if (step in 1 until LAST) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = stringResource(when (step) { 1 -> R.string.setup_profile; 2 -> R.string.setup_sources; 3 -> R.string.setup_sound; else -> R.string.setup_look })
                Text(stringResource(R.string.setup_step_of_named, step, LAST - 1, name), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.muted, modifier = Modifier.weight(1f))
                TextAction(stringResource(R.string.setup_skip), ui::pauseSetup, color = Nb.text)
            }
            if (step in 1 until LAST) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(LAST - 1) { i ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < step) Nb.text else Nb.line))
                }
            }
            AnimatedContent(step, Modifier.weight(1f), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }, label = "step") { s ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (s) {
                        0 -> Welcome(ui)
                        1 -> ProfileStep(player, ui)
                        2 -> SourcesStep(library, onAddSources)
                        3 -> SoundStep(player)
                        4 -> LookStep(ui)
                        else -> Summary(library, player, ui)
                    }
                }
            }
            if (step > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!(ui.setupRerun && step == 1)) TextAction(stringResource(R.string.setup_back), { ui.changeSetupStep(step - 1) }, color = Nb.text)
                Spacer(Modifier.weight(1f))
                if (step < LAST) PrimaryPill(stringResource(R.string.setup_next)) { ui.changeSetupStep(step + 1) }
                else PrimaryPill(stringResource(if (ui.setupRerun) R.string.setup_save else R.string.setup_finish), onClick = ui::finishSetup)
            }
        }
    }
}

private const val LAST = 5

@Composable
private fun ColumnScope.Welcome(ui: UiSettings) {
    Spacer(Modifier.height(32.dp))
    val logo = stringResource(R.string.setup_logo)
    NimbeatLogo(Modifier.size(112.dp).align(Alignment.CenterHorizontally).semantics { contentDescription = logo })
    Text("Nimbeat", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() })
    Text(stringResource(R.string.setup_tagline), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Nb.text, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.setup_welcome_body), fontSize = 15.sp, lineHeight = 22.sp, color = Nb.muted, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    PrimaryPill(stringResource(R.string.setup_start), Modifier.fillMaxWidth()) { ui.changeSetupStep(1) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextAction(stringResource(R.string.setup_later), ui::pauseSetup, color = Nb.text) }
    Text(stringResource(R.string.setup_language_note), fontSize = 12.sp, color = Nb.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ProfileStep(player: Player, ui: UiSettings) {
    val dac = player.localOutputs.any { it.kind == Player.LocalKind.USB && it.connected }
    val suggested = if (dac) ListenerProfile.AUDIOPHILE else ListenerProfile.ESSENTIAL
    val chosen = ui.profile ?: suggested
    StepTitle(stringResource(R.string.setup_profile_title), stringResource(R.string.setup_profile_body))
    ListenerProfile.entries.forEach { p ->
        val on = p == chosen
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Nb.surface.copy(alpha = 0.9f), shape)
                .border(if (on) 2.dp else 1.dp, if (on) Nb.text else Nb.line, shape)
                .clickable(role = Role.RadioButton) { choose(p, player, ui) }.semantics { selected = on }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(22.dp).border(2.dp, if (on) Nb.text else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(11.dp).background(Nb.text, CircleShape))
                }
                Text(stringResource(if (p == ListenerProfile.AUDIOPHILE) R.string.setup_audiophile else R.string.setup_essential),
                    fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
            }
            val body = stringResource(if (p == ListenerProfile.AUDIOPHILE) R.string.setup_audiophile_body else R.string.setup_essential_body)
            body.split(". ").map { it.trimEnd('.') }.filter { it.isNotBlank() }.forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("•", fontSize = 14.sp, color = Nb.muted)
                    Text(line, fontSize = 14.sp, lineHeight = 20.sp, color = Nb.muted)
                }
            }
            if (p == suggested) Text(stringResource(if (dac) R.string.setup_suggested_dac else R.string.setup_suggested),
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.good)
        }
    }
    // Sin elección todavía: se aplica la sugerida para que "Continuar" deje valores coherentes.
    if (ui.profile == null) androidx.compose.runtime.LaunchedEffect(Unit) { choose(suggested, player, ui) }
}

/** El perfil solo cambia el valor de partida de ReplayGain: Audiófilo lo apaga (ruta intacta), Esencial nivela por álbum. */
private fun choose(p: ListenerProfile, player: Player, ui: UiSettings) {
    ui.changeProfile(p)
    player.changeReplayGain(if (p == ListenerProfile.AUDIOPHILE) Player.RgMode.OFF else Player.RgMode.ALBUM)
}

@Composable
private fun SourcesStep(library: Library, onAddSources: () -> Unit) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    StepTitle(stringResource(R.string.setup_sources_title), stringResource(R.string.setup_sources_body))
    Text(stringResource(R.string.setup_sources_kinds), fontSize = 13.sp, lineHeight = 19.sp, color = Nb.muted)
    if (sources.isEmpty()) Text(stringResource(R.string.setup_sources_none), fontSize = 14.sp, color = Nb.text)
    sources.forEach { s ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Nb.surface.copy(alpha = 0.9f)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(10.dp).background(if (s.lastError == null) Nb.good else Nb.danger, CircleShape))
            Text(s.label ?: s.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text, modifier = Modifier.weight(1f))
            Text("${s.files}", fontFamily = Mono, fontSize = 12.sp, color = Nb.muted)
        }
    }
    AddButton(stringResource(if (sources.isEmpty()) R.string.setup_sources_add else R.string.setup_sources_add_more), onAddSources)
    Text(stringResource(R.string.setup_sources_return), fontSize = 12.sp, color = Nb.muted)
}

@Composable
private fun SoundStep(player: Player) {
    StepTitle(stringResource(R.string.setup_sound_title), stringResource(R.string.setup_sound_body))
    val name = player.target?.let(player::nameOf) ?: player.deviceLabel
    val level = player.path?.level
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Nb.surface.copy(alpha = 0.9f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.setup_sound_output).uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp, color = Nb.muted)
        Text(name, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).background(level?.let { toneColor(it.tone) } ?: Nb.muted, CircleShape))
            Text(level?.label ?: stringResource(R.string.setup_sound_no_level), fontSize = 14.sp, color = Nb.text)
        }
    }
    Text(stringResource(R.string.setup_rg_title), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    val modes = listOf(Player.RgMode.OFF, Player.RgMode.ALBUM, Player.RgMode.TRACK)
    Segmented(
        listOf(stringResource(R.string.setup_rg_off), stringResource(R.string.setup_rg_album), stringResource(R.string.setup_rg_track)),
        modes.indexOf(player.rgMode).coerceAtLeast(0), { player.changeReplayGain(modes[it]) },
    )
    Text(stringResource(if (player.rgMode == Player.RgMode.OFF) R.string.setup_rg_off_note else R.string.setup_rg_on_note),
        fontSize = 13.sp, lineHeight = 19.sp, color = Nb.muted)
    Text(stringResource(R.string.setup_sound_more), fontSize = 13.sp, lineHeight = 19.sp, color = Nb.muted)
}

@Composable
private fun LookStep(ui: UiSettings) {
    StepTitle(stringResource(R.string.setup_look_title), null)
    Text(stringResource(R.string.setup_theme), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    Segmented(listOf(stringResource(R.string.setup_theme_system), stringResource(R.string.setup_theme_light), stringResource(R.string.setup_theme_dark)),
        ui.themeMode.ordinal, { ui.changeThemeMode(ThemeMode.entries[it]) })
    SwitchLine(stringResource(R.string.setup_cover_color), stringResource(R.string.setup_cover_color_body), ui.coverColor, ui::changeCoverColor)
    Text(stringResource(R.string.setup_resting), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
    Text(stringResource(R.string.setup_resting_body), fontSize = 13.sp, color = Nb.muted)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Palettes.all.forEach { p ->
            val on = p.id == ui.paletteId
            Box(
                Modifier.size(48.dp).clip(CircleShape).border(if (on) 3.dp else 1.dp, if (on) Nb.text else Nb.line, CircleShape)
                    .clickable(role = Role.RadioButton, onClickLabel = p.name) { ui.setPalette(p) }
                    .semantics { selected = on; contentDescription = p.name }.padding(6.dp).background(p.accent, CircleShape),
            )
        }
    }
}

@Composable
private fun Summary(library: Library, player: Player, ui: UiSettings) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    StepTitle(stringResource(R.string.setup_summary_title), stringResource(R.string.setup_summary_body))
    val rg = when (player.rgMode) {
        Player.RgMode.OFF -> R.string.setup_rg_off
        Player.RgMode.TRACK -> R.string.setup_rg_track
        else -> R.string.setup_rg_album
    }
    val theme = when (ui.themeMode) { ThemeMode.SYSTEM -> R.string.setup_theme_system; ThemeMode.LIGHT -> R.string.setup_theme_light; ThemeMode.DARK -> R.string.setup_theme_dark }
    app.nimbeat.ui.components.GlassGroup {
        SummaryRow(stringResource(R.string.setup_profile),
            stringResource(if (ui.profile == ListenerProfile.ESSENTIAL) R.string.setup_essential else R.string.setup_audiophile)) { ui.changeSetupStep(1) }
        app.nimbeat.ui.components.GroupDivider()
        SummaryRow(stringResource(R.string.setup_sources),
            if (sources.isEmpty()) stringResource(R.string.setup_sources_none) else stringResource(R.string.setup_sources_count, sources.size)) { ui.changeSetupStep(2) }
        app.nimbeat.ui.components.GroupDivider()
        SummaryRow(stringResource(R.string.setup_sound), "ReplayGain: " + stringResource(rg)) { ui.changeSetupStep(3) }
        app.nimbeat.ui.components.GroupDivider()
        SummaryRow(stringResource(R.string.setup_look), stringResource(theme) + " · " + Nb.palette.name) { ui.changeSetupStep(4) }
    }
}

@Composable
private fun SummaryRow(title: String, value: String, onChange: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.muted)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
        }
        TextAction(stringResource(R.string.setup_change), onChange, color = Nb.text)
    }
}

@Composable
private fun StepTitle(title: String, body: String?) {
    Text(title, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, modifier = Modifier.semantics { heading() })
    if (body != null) Text(body, fontSize = 15.sp, lineHeight = 22.sp, color = Nb.muted)
}

/** Botón primario de Ambient: píldora de tinta (D-150). */
@Composable
internal fun PrimaryPill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 52.dp).widthIn(min = 140.dp).clip(RoundedCornerShape(26.dp)).background(Nb.accent)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Nb.onAccent) }
}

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

/** Tarjeta de Inicio cuando el asistente quedó a medias (D-154). */
@Composable
fun FinishSetupCard(ui: UiSettings) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Nb.surface.copy(alpha = 0.9f))
            .border(1.dp, Nb.line, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.setup_card_title), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
        Text(stringResource(R.string.setup_card_body), fontSize = 13.sp, lineHeight = 19.sp, color = Nb.muted)
        Actions {
            TextAction(stringResource(R.string.setup_card_continue), { ui.openSetup() }, color = Nb.text)
            TextAction(stringResource(R.string.setup_card_dismiss), ui::finishSetup, color = Nb.muted)
        }
    }
}
