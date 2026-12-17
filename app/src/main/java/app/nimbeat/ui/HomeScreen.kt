package app.nimbeat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.flowOf
import app.nimbeat.library.db.SourceKind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll

/**
 * Inicio (D-121, fase 3d): lo que suena, seguir escuchando (historial), agregados recientemente y para redescubrir
 * (álbumes al azar que no sonaron hace poco).
 */
@Composable
fun HomeScreen(library: Library, player: Player, nav: Navigation, actions: SongActions, ui: UiSettings) {
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val scans by library.scans.collectAsState()
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val plays by remember { library.dao.recentAlbums(40) }.collectAsState(emptyList())
    val seed = rememberSaveable { (0..Int.MAX_VALUE).random() }
    val byId = remember(albums) { albums.associateBy { it.id } }
    val recent = remember(plays, byId) { plays.mapNotNull { byId[it.albumId] }.take(12) }
    val added = remember(albums) { albums.sortedByDescending { it.addedAt }.take(12) }
    val rediscover = remember(albums, plays, seed) {
        val heard = plays.map { it.albumId }.toSet()
        albums.filter { it.id !in heard }.ifEmpty { albums }.shuffled(kotlin.random.Random(seed)).take(12)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle(greeting(), modifier = Modifier.weight(1f))
                OutputChip(player) { nav.openSettings(SettingsPage.Outputs) }
            }
        }
        if (!ui.setupDone) item { Box(Modifier.padding(top = 12.dp)) { FinishSetupCard(ui) } }
        player.current?.let { t ->
            item {
                SectionLabel("Sonando ahora")
                val m = player.meta[t.uri] ?: t.tags
                NbCard(onClick = { nav.select(MainTab.PLAYING) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ArtImage(t.artPath, Modifier.size(64.dp), corner = 12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(m?.title ?: t.name, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(m?.artist, m?.album).joinToString(" · "), fontSize = 13.sp, color = Nb.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            player.path?.level?.let { Spacer(Modifier.height(6.dp)); QualityChip(it) }
                        }
                    }
                }
            }
        }
        if (sources.isNotEmpty()) item {
            SectionLabel("Tus bibliotecas")
            LibraryTiles(sources, count, null, scans, { ui.selectLibrary(it); nav.select(MainTab.LIBRARY) }, { nav.openSettings(SettingsPage.Sources) })
        }
        if (count == 0) {
            item {
                SectionLabel("Tu música")
                NbCard(spacing = 10.dp) {
                    Text("Todavía no hay música", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Nb.text)
                    Text("Agrega una carpeta del teléfono o conecta Dropbox. Nimbeat lee las etiquetas y arma la biblioteca; tus archivos no se tocan.",
                        fontSize = 13.sp, lineHeight = 18.sp, color = Nb.soft)
                    Actions { TextAction("Agregar música", { nav.openSettings(SettingsPage.Sources) }) }
                }
            }
            return@LazyColumn
        }
        if (recent.isNotEmpty()) item { AlbumShelf("Seguir escuchando", recent, nav, actions) }
        item { AlbumShelf("Agregados recientemente", added, nav, actions) }
        item { AlbumShelf("Para redescubrir", rediscover, nav, actions) }
    }
}

private fun greeting(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Buenos días"
    in 12..19 -> "Buenas tardes"
    else -> "Buenas noches"
}

/** Una fila de álbumes que se desliza de lado: tocar abre el álbum; el botón lo reproduce. */
@Composable
private fun AlbumShelf(title: String, list: List<app.nimbeat.library.db.AlbumRow>, nav: Navigation, actions: SongActions) {
    if (list.isEmpty()) return
    Column {
        SectionLabel(title)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { a ->
                Column(Modifier.width(132.dp).clickable(onClickLabel = "Abrir ${a.title}") { nav.openLibrary(Page.Album(a.id)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))) {
                        ArtImage(a.artPath, Modifier.matchParentSize())
                        CoverBadges(qualityOf(a.rate, a.bits, a.dsd, a.formats, a.kbps), compact = true)
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).clip(CircleShape).background(Nb.accent)
                            .clickable(onClickLabel = "Reproducir ${a.title}") { actions.playAlbums(listOf(a.id), false) }
                            .semantics { contentDescription = "Reproducir ${a.title}" },
                            contentAlignment = Alignment.Center) {
                            Icon(TransportIcons.Play, null, tint = Nb.onAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(a.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(a.artist, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** Chip con la salida actual (DAC o Android). Abre Ajustes › Salidas. */
@Composable
internal fun OutputChip(player: Player, onClick: () -> Unit) {
    val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val label = player.target?.let(player::nameOf) ?: player.deviceLabel
    Row(
        Modifier.background(Nb.surface, RoundedCornerShape(50)).border(1.dp, Nb.surface2, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(if (exclusive || player.target != null) Nb.good else Nb.muted, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { contentDescription = "Salida: $label" })
    }
}

/**
 * Buscar (D-121, 3b): artistas, álbumes y canciones agrupados; sin tildes ni mayúsculas. Con Tidal conectado (D-132),
 * eliges dónde buscar y, en "Todo" o "Tidal", se suman los resultados del catálogo de Tidal.
 */
@Composable
fun SearchScreen(library: Library, actions: SongActions) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf<String?>(null) }   // null = todo; si no, un tipo de fuente
    val sources by remember { library.dao.sourceRows() }.collectAsState(emptyList())
    val tidal by library.tidal.state.collectAsState()
    val kinds = remember(sources) { ALL_KINDS.filter { k -> sources.any { it.kind == k } } }
    val where = scope?.takeIf { it in kinds }
    val blank = Library.ftsQuery(query).isBlank()
    val songs by remember(query, where) { if (blank) flowOf(emptyList()) else library.search(query, where) }.collectAsState(emptyList())
    val artists by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchArtists(query, where) }.collectAsState(emptyList())
    val albums by remember(query, where) { if (blank) flowOf(emptyList()) else library.searchAlbums(query, where) }.collectAsState(emptyList())
    val catalogOn = tidal.connected && (where == null || where == SourceKind.TIDAL)
    val catalog = rememberTidalSearch(library, if (blank) "" else query, catalogOn)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { ScreenTitle("Buscar") }
        item {
            Spacer(Modifier.height(14.dp))
            SearchField(query, { query = it }, when (where) {
                null -> if (tidal.connected) "Buscar en tu biblioteca y en Tidal" else "Canciones, artistas o álbumes"
                else -> "Buscar en " + when (where) { SourceKind.LOCAL -> "el teléfono"; else -> kindName(where) }
            })
        }
        if (kinds.size > 1) item {
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScopeChip("Todo", null, where == null) { scope = null }
                kinds.forEach { k -> ScopeChip(kindName(k), k, where == k) { scope = k } }
            }
        }
        if (blank) {
            item { Text("Busca por palabras sueltas: \"cerati boc\" encuentra Bocanada.", fontSize = 13.sp, color = Nb.muted, modifier = Modifier.padding(top = 14.dp)) }
            return@LazyColumn
        }
        val mine = songs.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty()
        if (!mine && !catalogOn) {
            item { Text("Sin resultados para \"$query\".", fontSize = 14.sp, color = Nb.soft, modifier = Modifier.padding(top = 14.dp)) }
            return@LazyColumn
        }
        val label = when (where) {
            null -> "En tu biblioteca"
            SourceKind.TIDAL -> "En tu biblioteca · desde Tidal"
            else -> "En " + kindName(where)
        }
        if (!mine) item { SectionLabel(label); Text("Nada con \"$query\" aquí.", fontSize = 13.sp, color = Nb.soft) }
        if (artists.isNotEmpty()) {
            item { SectionLabel("$label · artistas") }
            items(artists.take(5), key = { "ar${it.id}" }) { a -> ArtistRowView(a) { actions.open(Page.Artist(a.id, a.name)) } }
        }
        if (albums.isNotEmpty()) item {
            SectionLabel("$label · álbumes")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(albums, key = { "al${it.id}" }) { a -> Box(Modifier.width(132.dp)) { AlbumTile(a) { actions.open(Page.Album(a.id)) } } }
            }
        }
        if (songs.isNotEmpty()) {
            item { SectionLabel("$label · " + plural(songs.size, "canción", "canciones")) }
            itemsIndexed(songs, key = { _, t -> "t${t.id}" }) { i, t -> TrackLine(t, actions) { actions.play(songs.map { it.id }, i, false) } }
        }
        if (catalogOn) tidalSearchResults(library, catalog, actions, "En el catálogo de Tidal")
    }
}

/** Un filtro de Buscar: dónde buscar, con la sigla de la fuente. */
@Composable
private fun ScopeChip(text: String, kind: String?, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.height(32.dp).clip(shape).background(if (on) Nb.selected else Nb.surface, shape)
            .border(1.dp, if (on) (kind?.let(::kindColor) ?: Nb.accent).copy(alpha = 0.6f) else Nb.line, shape)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (kind != null) SourceMark(kind) else Icon(LineIcons.Unified, null, tint = Nb.accent, modifier = Modifier.size(14.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Nb.text else Nb.soft)
    }
}

/** Campo de búsqueda redondeado de la maqueta. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).background(Nb.surface, RoundedCornerShape(22.dp))
            .border(1.dp, Nb.selected.copy(alpha = 0.7f), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LineIcons.Search, null, tint = Nb.muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = Nb.muted, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = UiFont, fontSize = 14.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder })
        }
        if (value.isNotEmpty()) IconTap(LineIcons.Close, "Borrar", { onChange("") }, tint = Nb.muted)
    }
}

/** "1 canción", "4.318 canciones". */
internal fun plural(n: Int, one: String, many: String) = "${thousands(n)} ${if (n == 1) one else many}"
