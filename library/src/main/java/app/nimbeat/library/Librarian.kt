package app.nimbeat.library

import app.nimbeat.library.db.AlbumEntity
import app.nimbeat.library.db.ArtistEntity
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.TrackArtistEntity
import app.nimbeat.library.db.TrackEntity
import kotlin.math.abs

/**
 * Ordena las copias en canciones, álbumes y artistas (D-51, D-52, D-56). Se llama dentro de una transacción,
 * carpeta por carpeta: el artista del álbum se decide mirando todas las pistas de ese álbum en la carpeta.
 */
class Librarian(private val dao: LibraryDao) {

    /** Vuelve a ubicar todas las copias de una carpeta. */
    fun attachFolder(instances: List<InstanceEntity>) {
        for (group in instances.groupBy { Names.key(it.album) }.values) {
            val albumArtist = albumArtistOf(group)
            group.forEach { attach(it, albumArtist) }
        }
    }

    /**
     * Artista del álbum: el de la etiqueta (el más repetido); si no hay, el artista principal si todas las pistas
     * lo comparten; si no, "Varios artistas" (recopilaciones sin etiqueta de artista del álbum).
     */
    fun albumArtistOf(group: List<InstanceEntity>): String {
        val tagged = group.map { it.albumArtist.trim() }.filter { it.isNotEmpty() }
        if (tagged.isNotEmpty()) return tagged.groupingBy { it }.eachCount().maxBy { it.value }.key
        val primaries = group.map { Names.splitArtists(it.artist).firstOrNull().orEmpty() }.distinctBy { Names.key(it) }
        return when {
            primaries.size == 1 -> primaries[0].ifBlank { Names.UNKNOWN_ARTIST }
            else -> Names.VARIOUS
        }
    }

    private fun attach(i: InstanceEntity, albumArtist: String) {
        val albumTitle = i.album.ifBlank { Names.UNKNOWN_ALBUM }
        val albumKey = Names.key(albumTitle) + "|" + Names.key(albumArtist)
        val album = dao.albumByKey(albumKey) ?: run {
            dao.insertAlbum(AlbumEntity(key = albumKey, title = albumTitle, artist = albumArtist, year = i.year))
            dao.albumByKey(albumKey)!!
        }
        if (i.year > 0) dao.setAlbumYear(album.id, i.year)

        val (cleanTitle, guests) = Names.featuring(i.title)
        val artists = (Names.splitArtists(i.artist.ifBlank { albumArtist }) + guests).distinctBy { Names.key(it) }
        val primary = artists.firstOrNull() ?: Names.UNKNOWN_ARTIST
        val matchKey = Names.key(primary) + "|" + Names.key(cleanTitle)
        val found = match(i, album.id, matchKey)
        // Si esta copia es la única de la canción, la canción toma sus datos nuevos (año, género, número…).
        if (found != null && dao.instancesOf(found.id).all { it.id == i.id }) {
            dao.updateTrack(found.copy(title = i.title, disc = i.disc, number = i.number, year = i.year, genre = i.genre,
                durationMs = i.durationMs, isrc = i.isrc, mbRecording = i.mbRecording))
        }
        val trackId = found?.id ?: insertTrack(i, album, albumArtist, artists, matchKey)
        if (i.trackId != trackId) dao.updateInstance(i.copy(trackId = trackId))
    }

    /**
     * La misma canción ya conocida en este álbum (D-52): por id de MusicBrainz, ISRC, o artista y título
     * normalizados, con la duración a ±2 s y sin chocar en disco y número. Solo dentro del mismo álbum: la misma
     * grabación en una recopilación sigue siendo otra entrada del álbum (unirlas es trabajo de la fase 6).
     */
    private fun match(i: InstanceEntity, albumId: Long, matchKey: String): TrackEntity? {
        val candidates = buildList {
            if (i.mbRecording.isNotEmpty()) addAll(dao.tracksByMbid(i.mbRecording))
            if (i.isrc.isNotEmpty()) addAll(dao.tracksByIsrc(i.isrc))
            addAll(dao.tracksByKey(matchKey))
        }
        return candidates.firstOrNull { t ->
            t.albumId == albumId &&
                (i.durationMs == 0L || t.durationMs == 0L || abs(i.durationMs - t.durationMs) <= 2000) &&
                !(i.number > 0 && t.number > 0 && (i.number != t.number || (i.disc > 0 && t.disc > 0 && i.disc != t.disc)))
        }
    }

    private fun insertTrack(i: InstanceEntity, album: AlbumEntity, albumArtist: String, artists: List<String>, matchKey: String): Long {
        val id = dao.insertTrack(TrackEntity(
            title = i.title, artist = artists.joinToString("; ").ifEmpty { Names.UNKNOWN_ARTIST },
            albumId = album.id, album = album.title, albumArtist = albumArtist,
            disc = i.disc, number = i.number, year = i.year, genre = i.genre, durationMs = i.durationMs,
            matchKey = matchKey, isrc = i.isrc, mbRecording = i.mbRecording,
        ))
        artists.ifEmpty { listOf(Names.UNKNOWN_ARTIST) }.forEachIndexed { n, name -> link(id, TrackArtistEntity.TRACK, name, n) }
        Names.splitArtists(albumArtist).forEachIndexed { n, name -> link(id, TrackArtistEntity.ALBUM, name, n) }
        return id
    }

    private fun link(trackId: Long, role: Int, name: String, position: Int) {
        val key = Names.key(name).ifEmpty { return }
        val artistId = dao.artistId(key) ?: dao.insertArtist(ArtistEntity(key = key, name = name))
        dao.insertTrackArtist(TrackArtistEntity(trackId, role, artistId, position))
    }

    fun cleanup() {
        dao.deleteOrphanTracks()
        dao.deleteOrphanAlbums()
        dao.deleteOrphanArtists()
    }
}
