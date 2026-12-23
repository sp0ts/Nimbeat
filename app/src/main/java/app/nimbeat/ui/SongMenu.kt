package app.nimbeat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.nimbeat.R
import app.nimbeat.library.Library
import app.nimbeat.library.db.ArtistRef
import app.nimbeat.library.db.SourceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Lo que muestra el menú de una canción. Se lee entero antes de abrir la hoja, para que no cambie de alto al llegar. */
internal data class SongMenuData(
    val id: Long, val title: String, val artist: String, val artPath: String?, val quality: String, val albumId: Long?,
    val mainArtist: ArtistRef?, val canDownload: Boolean, val offline: Boolean, val onPhone: Boolean,
)

/**
 * Lo propio de la lista desde donde se abre: [album] y [artist] son la página en la que ya se está (no se ofrece ir a
 * ella) y [extra] sus acciones, que van al final (p. ej. «Quitar de la playlist»).
 */
internal class SongMenuOptions(val album: Long? = null, val artist: Long? = null, val extra: List<Extra> = emptyList()) {
    class Extra(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)
}

internal suspend fun songMenuOf(library: Library, id: Long): SongMenuData? = withContext(Dispatchers.IO) {
    val t = library.dao.track(id) ?: return@withContext null
    val look = library.looksOf(listOf(id))[id]
    val copy = look?.copies?.let { list -> list.firstOrNull { it.plays } ?: list.firstOrNull() }
    val quality = if (copy?.kind == SourceKind.TIDAL) library.tidalSongAudio(id).first()?.badge(cover = true)?.line() else copy?.qualityLine()
    val download = library.downloadState(id)
    SongMenuData(id, t.title, t.artist, look?.art, quality.orEmpty(), t.albumId, library.dao.mainArtist(id), download.canDownload, download.offline,
        onPhone = look?.copies.orEmpty().any { it.kind == SourceKind.LOCAL })
}

/** «FLAC 24/96», «MP3 320 kbps». */
internal fun Quality.line(): String {
    val rate = if (tier == Quality.Tier.LOSSY && detail.endsWith("k")) detail.removeSuffix("k") + " kbps" else detail.replace(",", ".")
    return listOf(format.uppercase(), rate).filter { it.isNotBlank() }.joinToString(" ")
}

internal fun Library.TrackCopy.quality(): Quality? = qualityOf(rate, bits, format == "DSF" || format == "DFF", format, kbps)

internal fun Library.TrackCopy.qualityLine(): String = quality()?.line() ?: format.uppercase()

/** El menú ⋮ de una canción (`SH.menu`): el mismo en todas las listas. */
@Composable
internal fun SongMenu(song: SongMenuData, options: SongMenuOptions, actions: SongActions, close: () -> Unit) {
    val ids = listOf(song.id)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage(song.artPath, Modifier.size(48.dp), corner = 12.dp, px = 200)
        Column(Modifier.weight(1f)) {
            Text(song.title, style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.semantics { heading() })
            Text(listOf(song.artist, song.quality).filter { it.isNotBlank() }.joinToString(" · "), style = NbType.sub.tabular())
        }
    }
    SheetOption(str(R.string.play_next), { close(); actions.playNext(ids) }, LineIcons.Queue)
    SheetOption(str(R.string.add_to_queue), { close(); actions.addToQueue(ids) }, LineIcons.Plus)
    SheetOption(str(R.string.add_to_playlist), { close(); actions.addToPlaylist(ids) }, LineIcons.Library)
    if (song.albumId != null && song.albumId != options.album)
        SheetOption(str(R.string.go_to_album), { close(); actions.open(Page.Album(song.albumId)) }, LineIcons.Library)
    if (song.mainArtist != null && song.mainArtist.id != options.artist)
        SheetOption(str(R.string.go_to_artist), { close(); actions.open(Page.Artist(song.mainArtist.id, song.mainArtist.name)) }, LineIcons.You)
    // Descarga de una sola canción (D-144): solo las que tienen copia fuera del teléfono.
    if (song.canDownload) SheetOption(str(R.string.download), { close(); actions.download(ids, true) }, LineIcons.Download)
    if (song.offline) SheetOption(str(R.string.remove_download), { close(); actions.download(ids, false) }, LineIcons.Download)
    if (!song.canDownload && !song.offline && song.onPhone) SheetOption(str(R.string.menu_on_device), null, LineIcons.Download)
    // La información reemplaza esta hoja: no se cierra antes, para que el velo no parpadee mientras se lee.
    SheetOption(str(R.string.menu_info_copies), { actions.info(song.id) }, LineIcons.Info)
    options.extra.forEach { e -> SheetOption(e.label, { close(); e.onClick() }, e.icon, danger = e.danger) }
}

/** El de una canción de playlist que no está en la biblioteca: solo sus acciones propias. */
@Composable
internal fun MissingSongMenu(title: String, artist: String, options: SongMenuOptions, close: () -> Unit) {
    Column {
        Text(title, style = NbType.optionTitle, color = Nb.ink, modifier = Modifier.semantics { heading() })
        if (artist.isNotBlank()) Text(artist, style = NbType.sub)
    }
    options.extra.forEach { e -> SheetOption(e.label, { close(); e.onClick() }, e.icon, danger = e.danger) }
}
