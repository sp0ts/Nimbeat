package app.nimbeat.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.nimbeat.ui.AmbientBackground
import app.nimbeat.ui.LineIcons
import app.nimbeat.ui.Nb
import app.nimbeat.ui.NbType
import app.nimbeat.ui.NimbeatTheme
import app.nimbeat.ui.ThemeMode
import app.nimbeat.ui.TransportIcons

/** Catálogo vivo de F3: se usa en las vistas previas y en la lámina de componentes. */
@Composable
fun FidelityComponentCatalog(coverPath: String? = null) {
    val nav = listOf(NavItem("Home", LineIcons.Home), NavItem("Library", LineIcons.Library),
        NavItem("Search", LineIcons.Search), NavItem("You", LineIcons.You))
    var query by remember { mutableStateOf("cerati") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Ambient components", style = NbType.screenTitle, color = Nb.ink)
        Text("F3 · medidas del prototipo · claro y oscuro", style = NbType.secondary)
        GroupLabel("Botones")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Play", {}, icon = TransportIcons.Play)
            SecondaryButton("Shuffle", {}, icon = LineIcons.Shuffle)
            SmallButton("New", {}, icon = LineIcons.Plus)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton44(LineIcons.Filter, "Filter", {})
            IconButton44(LineIcons.Filter, "Filter active", {}, badge = true)
            IconButton44(LineIcons.More, "More", {}, plain = true)
            TextLink("See all", {})
        }
        GroupLabel("Chips, pestañas y búsqueda")
        val chipShape = RoundedCornerShape(20.dp)
        SourceChips {
            Chip("All", selected = true, count = "4,318")
            Chip("Dropbox", count = "1,712", dotColor = Nb.sourceColor(0))
            Chip("NAS", count = "1,292", dotColor = Nb.sourceColor(1))
            Chip("Add source", dashed = true, icon = LineIcons.Plus)
        }
        SegmentedPill(listOf("Albums", "Artists", "Songs", "Playlists"), 0, {})
        SearchField(query, { query = it }, placeholder = "Songs, artists or albums")
        GroupLabel("Portada, fila y grupo")
        CoverTile(coverPath, "Canción Animal", subtitle = "Soda Stereo · 24/96", badge = "HI-RES", showPlay = true)
        GlassCard(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RowIcon(LineIcons.Play2)
                Column(Modifier.weight(1f)) {
                    Text("Your library", style = NbType.cardTitle, color = Nb.ink)
                    Text("4,318 songs · 612 in more than one source", style = NbType.secondary)
                }
                CopyDots(listOf(Nb.sourceColor(0), Nb.sourceColor(1), Nb.sourceColor(2)))
            }
            Text("GlassCard · radio 22 · 12×14", style = NbType.secondary)
        }
        GlassGroup {
            ListRow("Gapless playback", secondary = "No silence between tracks", leading = { RowIcon(LineIcons.Playing) },
                trailing = { Toggle(true, {}) })
            GroupDivider()
            ListRow("ReplayGain", secondary = "Off", leading = { RowIcon(LineIcons.Eq) },
                trailing = { Icon(LineIcons.Chevron, null, tint = Nb.muted, modifier = Modifier.size(18.dp)) }, onClick = {})
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Toggle(true, {})
            Toggle(false, {})
            StatusLine("All 5 sources up to date", Modifier.weight(1f))
            Pill("Bit-perfect")
        }
        Banner("All 5 sources up to date", tone = BannerTone.Ok, icon = LineIcons.Check, actionLabel = "Retry", onAction = {})
        Banner("NAS is offline", tone = BannerTone.Warn, icon = LineIcons.Info, actionLabel = "Retry", onAction = {})
        Banner("Dropbox needs you to sign in again", tone = BannerTone.Bad, icon = LineIcons.Cloud, actionLabel = "Reconnect", onAction = {})
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Skeleton(Modifier.weight(1f).height(48.dp), animated = false)
            Skeleton(Modifier.weight(1f).height(48.dp), animated = false)
        }
        EmptyState("Nothing played yet", body = "What you listen to will show up here.", icon = LineIcons.Clock)
        GroupLabel("Hojas y opciones")
        Box(Modifier.fillMaxWidth().background(Color(0x6B140E12), RoundedCornerShape(24.dp))) {
            SheetSurface(Modifier.padding(top = 24.dp)) {
                Text("Which copy plays", style = NbType.cardTitle, color = Nb.ink)
                RadioRow("Best quality", true, {}, description = "FLAC 24/96 first")
                RadioRow("Downloaded first", false, {})
                OptionRow("More settings", description = "Outputs, EQ and balance", leading = { RowIcon(LineIcons.Eq) })
                Snackbar("History cleared", actionLabel = "Undo", onAction = {})
            }
        }
        GroupLabel("Mini, navegación y reproducción")
        MiniPlayer(coverPath, "Un millón de años luz", "Soda Stereo", .51f, LineIcons.Dac, "Q11", Nb.good,
            playing = true, onTogglePlay = {}, onClick = {}, onOutputClick = {})
        PillNavBar(nav, 0, {})
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            NavRail(nav, 1, {})
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QualityStrip("Bit-perfect path", "6 steps · nothing changed", "FLAC · 24 bit / 96 kHz")
                PlayerTabs(listOf("Lyrics", "Up next", "Sound"), 1, {}, icons = mapOf(0 to LineIcons.Lyrics, 1 to LineIcons.Queue, 2 to LineIcons.Eq))
            }
        }
        Transport(playing = true, shuffle = false, repeat = false, onShuffle = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onRepeat = {})
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PreviewFrame(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val previous = Nb.mode
    Nb.mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT
    NimbeatTheme { AmbientBackground(Modifier.fillMaxSize()) { content() } }
    Nb.mode = previous
}

@Preview(name = "Componentes · claro", uiMode = Configuration.UI_MODE_NIGHT_NO, widthDp = 390, heightDp = 2600, showBackground = true)
@Preview(name = "Componentes · oscuro", uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 390, heightDp = 2600, showBackground = true)
@Composable
fun FidelityComponentsPreview() = PreviewFrame { FidelityComponentCatalog() }
