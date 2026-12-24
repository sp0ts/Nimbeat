package app.nimbeat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.AlbumRow
import app.nimbeat.library.db.ArtistRow
import app.nimbeat.ui.components.IconButton44
import app.nimbeat.ui.components.PrimaryButton
import app.nimbeat.ui.components.ScreenHeader
import app.nimbeat.ui.components.SecondaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un artista (`V.artist`): su imagen, sus álbumes, en cuáles aparece y sus canciones sueltas en otros álbumes. */
@Composable
internal fun ArtistPage(library: Library, page: Page.Artist, perTrack: Boolean, actions: SongActions, onBack: () -> Unit) {
    val loadedAlbums by remember(page.id) { library.dao.albumsBy(page.id) }.collectAsState(null)
    val loadedAppears by remember(page.id) { library.dao.appearsOn(page.id) }.collectAsState(null)
    val loadedSongs by remember(page.id, perTrack) { if (perTrack) library.dao.tracksBy(page.id) else flowOf(emptyList()) }.collectAsState(null)
    val row by remember(page.id) { library.dao.artistRow(page.id) }.collectAsState(null)
    val dots = albumCopyColors(library)
    val loading = loadedAlbums == null || loadedAppears == null || loadedSongs == null
    val albums = loadedAlbums.orEmpty()
    val appears = loadedAppears.orEmpty()
    val own = remember(albums) { albums.map { it.id }.toSet() }
    val loose = loadedSongs.orEmpty().filter { it.albumId !in own }
    val looseIds = loose.map { it.id }
    val looks by produceState<Map<Long, Library.TrackLook>>(emptyMap(), looseIds) { if (looseIds.isNotEmpty()) value = library.looksOf(looseIds) }
    val columns = if (LocalConfiguration.current.screenWidthDp >= 700) 4 else 2
    // El esqueleto usa otra posición: con la guardada, tan corto, la recortaría y al volver con Atrás la lista quedaría arriba (D-134).
    val state = rememberLazyGridState()
    val skeletonState = remember { LazyGridState() }
    LazyVerticalGrid(GridCells.Fixed(columns), state = if (loading) skeletonState else state, contentPadding = screenPadding(),
        horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        full { ScreenHeader("", onBack = onBack) }
        full {
            val tracks = albums.sumOf { it.tracks }
            val subtitle = when {
                loading -> ""
                albums.isEmpty() && appears.isNotEmpty() -> qty(R.plurals.artist_appears_on_n, appears.size)
                else -> qty(R.plurals.albums, albums.size, thousands(albums.size)) + " · " + qty(R.plurals.songs, tracks, thousands(tracks))
            }
            fun play(shuffle: Boolean) =
                if (albums.isNotEmpty()) actions.playAlbums(albums.map { it.id }, shuffle) else actions.play(looseIds, 0, shuffle)
            ArtistHeader(library, page, row, albums + appears, subtitle, canPlay = albums.isNotEmpty() || looseIds.isNotEmpty(), onPlay = ::play)
        }
        if (loading) {
            full { GridTitle(str(R.string.albums_title)) }
            items(columns) { SkeletonTile(Modifier.padding(top = 10.dp)) }
            return@LazyVerticalGrid
        }
        if (albums.isNotEmpty()) {
            full { GridTitle(str(R.string.albums_title)) }
            itemsIndexed(albums, key = { _, a -> "a${a.id}" }) { i, a ->
                LibraryAlbumTile(a, dots(a), Modifier.padding(top = if (i < columns) 10.dp else 14.dp)) { actions.open(Page.Album(a.id)) }
            }
        }
        if (appears.isNotEmpty()) {
            full { GridTitle(str(R.string.lib_appears_on)) }
            itemsIndexed(appears, key = { _, a -> "p${a.id}" }) { i, a ->
                LibraryAlbumTile(a, dots(a), Modifier.padding(top = if (i < columns) 10.dp else 14.dp)) { actions.open(Page.Album(a.id)) }
            }
        }
        if (loose.isNotEmpty()) {
            full { GridTitle(str(R.string.lib_songs_other_albums)) }
            itemsIndexed(loose, key = { _, t -> "t${t.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, t ->
                val look = looks[t.id]
                SongRowView(t.id, t.title, "${t.artist} · ${t.album}", look?.art, look?.copies.orEmpty().map { Nb.sourceColor(it.colorIndex, it.kind) }.distinct(),
                    actions, SongMenuOptions(artist = page.id), Modifier.padding(top = if (i == 0) 6.dp else 0.dp)) { actions.play(looseIds, i, false) }
            }
        }
    }
}

/** `h3.t` sobre una cuadrícula: 18 por encima. */
@Composable
internal fun GridTitle(text: String) =
    Text(text, style = NbType.section, color = Nb.ink, modifier = Modifier.padding(top = 18.dp).semantics { heading() })

/** Cabecera del artista (D-129): su imagen, el nombre, cuánto hay suyo y sus acciones. */
@Composable
private fun ArtistHeader(
    library: Library, page: Page.Artist, row: ArtistRow?, albums: List<AlbumRow>, subtitle: String, canPlay: Boolean, onPlay: (shuffle: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheets = LocalSheets.current
    val key = row?.key.orEmpty()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null || key.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            bytes?.let { library.setArtistPhoto(key, it) }
        }
    }
    val covers = albums.filter { it.artPath != null }.distinctBy { it.id }

    // La hoja lee lo último: el artista puede llegar después de abrirla.
    val latest by rememberUpdatedState(row)
    val latestCovers by rememberUpdatedState(covers)

    /** La imagen del artista (`SH.armenu`): un álbum suyo, una foto o lo automático. */
    fun openMenu() = sheets.show {
        val now = latest
        SheetTitle(str(R.string.artist_image))
        // Lo que no aplica se muestra atenuado: sin portadas no hay cuál elegir y lo automático ya puede estar puesto.
        SheetOption(str(R.string.lib_one_of_their_albums), if (now == null || latestCovers.isEmpty()) null else {
            { sheets.show { ArtistCovers(page.name, latestCovers) { a -> sheets.close(); library.setArtistAlbum(now.key, a.id) } } }
        })
        SheetOption(str(R.string.lib_photo_from_phone), if (now == null) null else {
            {
                sheets.close()
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        })
        SheetOption(str(R.string.lib_back_to_auto), if (now == null || now.userPath == null && now.userAlbumArt == null) null else {
            { sheets.close(); library.clearArtistChoice(now.key) }
        })
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ArtistAvatar(row ?: ArtistRow(page.id, page.name, 0, 0), 150.dp)
        Text(page.name, style = NbType.screenTitle, color = Nb.ink, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }.cssLineBox(NbType.screenTitle))
        Text(subtitle, style = NbType.sub.tabular())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(str(R.string.play_all), { onPlay(false) }, enabled = canPlay, icon = TransportIcons.Play, iconSize = 16.dp)
            SecondaryButton(str(R.string.shuffle), { onPlay(true) }, enabled = canPlay, icon = LineIcons.Shuffle, iconSize = 16.dp)
            IconButton44(LineIcons.More, str(R.string.more_options_x, page.name), ::openMenu)
        }
    }
}

/** Elegir la portada de un álbum suyo como imagen. */
@Composable
private fun ArtistCovers(name: String, albums: List<AlbumRow>, onPick: (AlbumRow) -> Unit) {
    SheetTitle(str(R.string.lib_image_of, name))
    albums.chunked(3).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            line.forEach { a ->
                ArtImage(a.artPath, Modifier.weight(1f).aspectRatio(1f).clickable(role = Role.Button, onClickLabel = str(R.string.lib_use_x, a.title)) { onPick(a) }
                    .semantics { contentDescription = a.title }, corner = 12.dp)
            }
            repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
