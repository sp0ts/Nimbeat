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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nimbeat.library.Library
import app.nimbeat.library.db.TrackEntity
import app.nimbeat.player.Player
import kotlinx.coroutines.flow.flowOf

/**
 * Inicio, provisional hasta la 3d (que suma seguir escuchando y agregados recientemente con el historial):
 * dónde suena, lo que suena, cuánto hay en la biblioteca y álbumes para redescubrir.
 */
@Composable
fun HomeScreen(library: Library, player: Player, nav: Navigation) {
    val count by remember { library.dao.trackCount() }.collectAsState(0)
    val albums by remember { library.dao.albums() }.collectAsState(emptyList())
    val seed = rememberSaveable { (0..Int.MAX_VALUE).random() }
    val shuffled = remember(albums, seed) { albums.shuffled(kotlin.random.Random(seed)).take(12) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Inicio", modifier = Modifier.weight(1f))
                OutputChip(player) { nav.openSettings(SettingsPage.Outputs) }
            }
        }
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
        } else {
            item {
                SectionLabel("Para redescubrir")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shuffled, key = { it.id }) { a ->
                        Column(Modifier.width(132.dp).clickable { nav.openLibrary(Page.Album(a.id)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ArtImage(a.artPath, Modifier.fillMaxWidth().aspectRatio(1f))
                            Text(a.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.artist, fontSize = 12.sp, color = Nb.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item {
                SectionLabel("Biblioteca")
                NbCard(onClick = { nav.select(MainTab.LIBRARY) }) {
                    Text(plural(count, "canción", "canciones") + " · " + plural(albums.size, "álbum", "álbumes"), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Nb.text)
                    Text("Seguir escuchando y agregados recientemente llegan en la fase 3d.", fontSize = 12.sp, color = Nb.muted)
                }
            }
        }
    }
}

/** Chip con la salida actual (DAC o Android). Abre Ajustes › Salidas. */
@Composable
internal fun OutputChip(player: Player, onClick: () -> Unit) {
    val exclusive = player.output == Player.Output.EXCLUSIVE || (player.output == Player.Output.AUTO && player.autoExclusive)
    val label = player.dacName?.takeIf { exclusive } ?: player.output.label
    Row(
        Modifier.background(Nb.surface, RoundedCornerShape(50)).border(1.dp, Nb.surface2, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(if (exclusive) Nb.good else Nb.muted, CircleShape))
        Spacer(Modifier.width(7.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Nb.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { contentDescription = "Salida: $label" })
    }
}

/** Buscar (D-121): canciones, artistas y álbumes en una búsqueda que no distingue tildes. Agrupada en la 3b. */
@Composable
fun SearchScreen(library: Library, play: (List<TrackEntity>, Int) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results by remember(query) {
        if (Library.ftsQuery(query).isBlank()) flowOf(emptyList()) else library.search(query)
    }.collectAsState(emptyList())
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp)) {
        item { ScreenTitle("Buscar") }
        item { Spacer(Modifier.height(14.dp)); SearchField(query, { query = it }, "Canciones, artistas o álbumes") }
        if (query.isNotBlank()) {
            item { SectionLabel(plural(results.size, "canción", "canciones")) }
            itemsIndexed(results, key = { _, t -> t.id }) { i, t -> SongRow(t, showAlbum = true) { play(results, i) } }
        }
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
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(fontFamily = Manrope, fontSize = 14.sp, color = Nb.text),
                cursorBrush = SolidColor(Nb.accent), modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder })
        }
        if (value.isNotEmpty()) IconTap(LineIcons.Close, "Borrar", { onChange("") }, tint = Nb.muted)
    }
}

/** "1 canción", "4.318 canciones". */
internal fun plural(n: Int, one: String, many: String) = "${thousands(n)} ${if (n == 1) one else many}"
