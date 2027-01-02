package app.nimbeat.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.Names
import app.nimbeat.library.db.SourceKind
import app.nimbeat.library.db.SourceRow
import app.nimbeat.player.Eq
import app.nimbeat.player.Player
import app.nimbeat.ui.components.Banner
import app.nimbeat.ui.components.BannerTone
import app.nimbeat.ui.components.GlassCard
import app.nimbeat.ui.components.GlassGroup
import app.nimbeat.ui.components.GroupDivider
import app.nimbeat.ui.components.GroupLabel
import app.nimbeat.ui.components.RowIcon
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SearchField
import app.nimbeat.ui.components.Skeleton

/**
 * You (`V.you`): el perfil, la tarjeta de fuentes, la música descargada, el historial de escucha y los ajustes en ocho
 * grupos con su buscador. [onDownloaded] abre Library con lo disponible sin conexión.
 */
@Composable
internal fun YouScreen(library: Library, player: Player, ui: UiSettings, open: (SettingsPage) -> Unit, onDownloaded: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = Names.key(query)
    val hits = remember(q) {
        if (q.isBlank()) emptyList()
        else settingsIndex().filter { e -> q.split(' ').all { it in Names.key(e.title + " " + e.words + " " + e.where) } }
    }
    // null: todavía no se leyó la biblioteca. Así no se ve por un instante «0 songs».
    val count by remember { library.dao.trackCount() }.collectAsState(null)
    val sourceRows by remember { library.dao.sourceRows() }.collectAsState(null)
    val usage by remember { library.dao.offlineUsage() }.collectAsState(null)
    val monthStart = remember { System.currentTimeMillis() - MONTH_MS }
    val plays by remember(monthStart) { library.dao.playCountSince(monthStart) }.collectAsState(null)
    val cacheUsed by produceState<Long?>(null) { value = library.streamCacheUsed() }
    val scans by library.scans.collectAsState()
    val sheets = LocalSheets.current
    val context = LocalContext.current

    val sources = sourceRows
    val songs = count
    // El esqueleto solo la primera vez: al volver de una página, la lista conserva su lugar.
    var seen by rememberSaveable { mutableStateOf(false) }
    val ready = sources != null && songs != null
    LaunchedEffect(ready) { if (ready) seen = true }
    if (!ready && !seen) {
        val loading = stringResource(R.string.loading)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
            item(key = "head") { ScreenHeader(stringResource(R.string.tab_you)) }
            item(key = "loading") {
                Skeleton(Modifier.fillMaxWidth().height(110.dp), RoundedCornerShape(22.dp))
                SkeletonRows(5, Modifier.padding(top = 14.dp), gap = 14.dp, label = loading)
            }
        }
        return
    }
    val signIn = sources?.firstOrNull { needsReconnect(it, scans[it.id]) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "head") { ScreenHeader(stringResource(R.string.tab_you)) }
        item(key = "profile") { ProfileLine(ui) { sheets.show { ProfileSheet(player, ui, sheets) } } }
        if (signIn != null) item(key = "signIn") {
            SignInAgain(signIn) { reconnect(context, library, sources, signIn, open) }
        }
        item(key = "sources") {
            Box(Modifier.padding(top = if (signIn != null) 14.dp else 0.dp)) {
                if (sources == null || songs == null) Skeleton(Modifier.fillMaxWidth().height(99.5.dp), RoundedCornerShape(22.dp))
                else SourcesCard(sources, songs) { open(SettingsPage.Sources) }
            }
        }
        item(key = "music") {
            GlassGroup(Modifier.padding(top = 14.dp)) {
                YouRow(LineIcons.Download, stringResource(R.string.you_downloaded), usage?.let {
                    stringResource(R.string.you_download_detail, pluralStringResource(R.plurals.songs, it.files, thousands(it.files)))
                }, first = true, onClick = onDownloaded)
                YouRow(LineIcons.Clock, stringResource(R.string.lib_history), plays?.let {
                    stringResource(R.string.you_history_detail, pluralStringResource(R.plurals.plays, it, thousands(it)))
                }) { open(SettingsPage.History) }
            }
        }
        // `.glab` acerca lo que sigue 6: queda a 8 del buscador.
        item(key = "settings") { GroupLabel(stringResource(R.string.settings), Modifier.padding(top = 14.dp)) }
        item(key = "search") {
            SearchField(query, { query = it }, Modifier.padding(top = 8.dp), placeholder = stringResource(R.string.you_search_hint),
                clearLabel = stringResource(R.string.delete), iconSize = 18.dp, endPadding = 7.dp)
        }
        if (q.isNotBlank()) {
            item(key = "hits") {
                GroupLabel(stringResource(if (hits.isEmpty()) R.string.no_results else R.string.results), Modifier.padding(top = 14.dp))
                if (hits.isNotEmpty()) GlassGroup(Modifier.padding(top = 8.dp)) {
                    hits.forEachIndexed { i, e -> YouRow(null, e.title, e.where, first = i == 0) { open(e.page) } }
                }
            }
            return@LazyColumn
        }
        item(key = "groups") {
            GlassGroup(Modifier.padding(top = 14.dp)) {
                YouRow(LineIcons.Play2, stringResource(R.string.node_playback), stringResource(R.string.group_playback_sub), first = true) {
                    open(SettingsPage.Playback)
                }
                YouRow(LineIcons.Eq, stringResource(R.string.group_sound_outputs), stringResource(R.string.group_sound_outputs_now, player.dspOutputName(),
                    if (player.dsp.eqActive) Eq.label(player.dsp.preset.name) else stringResource(R.string.state_off_lower))) { open(SettingsPage.Outputs()) }
                YouRow(LineIcons.Library, stringResource(R.string.tab_library), stringResource(R.string.group_library_sub)) { open(SettingsPage.Library) }
                YouRow(LineIcons.Folder, stringResource(R.string.node_storage), usage?.let { u -> cacheUsed?.let { c ->
                    stringResource(R.string.group_storage_sub, size(u.bytes), size(c))
                } }) { open(SettingsPage.Storage) }
                YouRow(LineIcons.Lyrics, stringResource(R.string.panel_lyrics), stringResource(R.string.group_lyrics_sub)) { open(SettingsPage.Lyrics) }
                YouRow(LineIcons.Palette, stringResource(R.string.group_appearance_language), stringResource(R.string.group_appearance_sub,
                    stringResource(when (ui.themeMode) {
                        ThemeMode.SYSTEM -> R.string.system
                        ThemeMode.LIGHT -> R.string.light
                        ThemeMode.DARK -> R.string.dark
                    }), if (UiText.locale.language == "es") "Español" else "English")) { open(SettingsPage.Appearance) }
                YouRow(LineIcons.Wrench, stringResource(R.string.advanced), stringResource(
                    if (ui.profile == ListenerProfile.ESSENTIAL) R.string.group_advanced_folded else R.string.group_advanced_sub)) { open(SettingsPage.Advanced()) }
                YouRow(LineIcons.Lock, stringResource(R.string.perm_title), stringResource(R.string.perm_sub)) { open(SettingsPage.Permissions) }
                YouRow(LineIcons.Info, stringResource(R.string.about), stringResource(R.string.group_about_sub)) { open(SettingsPage.About) }
            }
        }
    }
}

/** [bytes] con el separador decimal del idioma. */
internal fun size(b: Long) = bytes(b).let { if (UiText.locale.language == "es") it else it.replace(',', '.') }

/** Abre lo mismo que Fuentes para volver a iniciar sesión en [s]. */
internal fun reconnect(context: Context, library: Library, sources: List<SourceRow>, s: SourceRow, open: (SettingsPage) -> Unit) = when (s.kind) {
    SourceKind.TIDAL -> open(SettingsPage.TidalLogin)
    in SourceKind.SERVERS -> open(SettingsPage.ConnectServer(s.id))
    in SourceKind.NETWORK -> open(SettingsPage.AddNetwork(s.id))
    else -> {   // Dropbox: la vuelta del navegador (elegir la carpeta) se atiende en Fuentes.
        val url = library.dropbox.begin(chooseAccount = sources.any { it.kind == SourceKind.DROPBOX })
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        open(SettingsPage.Sources)
    }
}

@Composable
private fun SignInAgain(s: SourceRow, onReconnect: () -> Unit) {
    Banner(if (s.files > 0) pluralStringResource(R.plurals.you_songs_paused, s.files, thousands(s.files)) else s.lastError.orEmpty(),
        title = stringResource(R.string.you_sign_in_again, s.label?.takeIf { it.isNotBlank() } ?: s.name.ifBlank { kindName(s.kind) }),
        tone = BannerTone.Bad, icon = LineIcons.Cloud, actionLabel = stringResource(R.string.reconnect), onAction = onReconnect)
}

/** El perfil (`.profl`): alto 44, pegado 6 a la cabecera. Toda la fila abre «Your profile». */
@Composable
private fun ProfileLine(ui: UiSettings, onClick: () -> Unit) {
    val essential = ui.profile == ListenerProfile.ESSENTIAL
    val name = stringResource(R.string.profile_named, stringResource(if (essential) R.string.setup_essential else R.string.setup_audiophile))
    val tagline = stringResource(if (essential) R.string.profile_essential_hint else R.string.profile_audiophile_hint)
    Row(Modifier.offset(y = (-6).dp).fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(LineIcons.You, null, tint = Nb.muted, modifier = Modifier.size(16.dp))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Nb.ink)) { append(name) }
            append(" · ")
            append(tagline)
        }, style = NbType.chip.copy(fontWeight = FontWeight.Normal), color = Nb.muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        Text(stringResource(R.string.change), style = NbType.chip, color = Nb.muted, maxLines = 1)
    }
}

/** La tarjeta de fuentes: la nube de 104, cuántas hay y cuántas canciones, y «Manage ›». */
@Composable
private fun SourcesCard(sources: List<SourceRow>, songs: Int, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sources.isEmpty()) EmptyCloud(Modifier.size(104.dp, 52.7.dp)) else SourceCloud(sources, Modifier.size(104.dp, 52.7.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(stringResource(R.string.you_sources_title), style = NbType.optionTitle.copy(fontSize = 16.sp), color = Nb.ink)
                Text(if (sources.isEmpty()) stringResource(R.string.you_none_connected)
                    else stringResource(R.string.you_connected_songs, pluralStringResource(R.plurals.you_connected, sources.size, sources.size),
                        pluralStringResource(R.plurals.songs, songs, thousands(songs))), style = NbType.sub.tabular())
                Box(Modifier.heightIn(min = 28.dp), contentAlignment = Alignment.CenterStart) {
                    Text(stringResource(if (sources.isEmpty()) R.string.you_add_source else R.string.you_manage), style = NbType.chip, color = Nb.ink)
                }
            }
        }
    }
}

/** La nube punteada de cuando no hay fuentes (`cloud(w, {empty:true})`). */
@Composable
private fun EmptyCloud(modifier: Modifier) {
    val ink = Nb.ink.copy(alpha = .5f)
    Canvas(modifier) {
        val k = size.width / 300f
        scale(k, k, Offset.Zero) {
            drawPath(EMPTY_CLOUD, ink, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
        }
    }
}

/** Una fila de You (`.li` dentro de `.grp`): 56 de alto con su línea, ícono de 18 en su cuadro y flecha de 18. */
@Composable
private fun YouRow(icon: ImageVector?, title: String, secondary: String?, first: Boolean = false, onClick: () -> Unit) {
    if (!first) GroupDivider()
    Row(Modifier.fillMaxWidth().heightIn(min = if (first) 56.dp else 55.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) RowIcon(icon, iconSize = 18.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = NbType.rowTitle, color = Nb.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (secondary != null) Text(secondary, style = NbType.secondary.tabular(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(LineIcons.Chevron, null, tint = Nb.ink, modifier = Modifier.size(18.dp))
    }
}

/** La hoja «Your profile» (`SH.profile`). Elegir uno lo aplica, cierra la hoja y avisa abajo. */
@Composable
internal fun ProfileSheet(player: Player, ui: UiSettings, sheets: Sheets) {
    val current = ui.profile ?: ListenerProfile.AUDIOPHILE
    SheetTitle(stringResource(R.string.profile))
    Text(stringResource(R.string.profile_body), style = NbType.sub)
    Column(Modifier.padding(top = 6.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListenerProfile.entries.forEach { p ->
            val essential = p == ListenerProfile.ESSENTIAL
            val name = stringResource(if (essential) R.string.setup_essential else R.string.setup_audiophile)
            val done = stringResource(R.string.profile_on, name)
            ProfileCard(name, stringResource(if (essential) R.string.profile_essential_body else R.string.profile_audiophile_body), p == current) {
                // El que ya está no se vuelve a aplicar: cambiaría el ReplayGain elegido a mano.
                if (p != current) chooseProfile(p, player, ui)
                sheets.close()
                sheets.snack = Snack(done)
            }
        }
    }
}

/** Un perfil (`.card.row`): nombre, explicación y círculo. El elegido lleva un contorno de 2 a 1 de distancia. */
@Composable
private fun ProfileCard(name: String, body: String, selected: Boolean, onClick: () -> Unit) {
    val ink = Nb.ink
    val outline = if (!selected) Modifier else Modifier.drawBehind {
        val out = 2.dp.toPx()   // 1 de separación y medio trazo
        drawRoundRect(ink, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(24.dp.toPx()), Stroke(2.dp.toPx()))
    }
    GlassCard(Modifier.fillMaxWidth().then(outline).clip(RoundedCornerShape(22.dp)).selectable(selected, role = Role.RadioButton, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = NbType.optionTitle, color = ink)
                Text(body, style = NbType.sub)
            }
            Box(Modifier.size(22.dp).border(2.dp, if (selected) ink else Nb.muted, CircleShape), contentAlignment = Alignment.Center) {
                if (selected) Box(Modifier.size(11.dp).background(ink, CircleShape))
            }
        }
    }
}
