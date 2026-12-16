package app.nimbeat.library

import app.nimbeat.library.db.AlbumEntity
import app.nimbeat.library.db.ArtistEntity
import app.nimbeat.library.db.InstanceEntity
import app.nimbeat.library.db.LibraryDao
import app.nimbeat.library.db.Organize
import app.nimbeat.library.db.TrackArtistEntity
import app.nimbeat.library.db.TrackEntity
import kotlin.math.abs

/**
 * Ordena las copias en canciones, álbumes y artistas (D-51, D-52, D-56). Se llama dentro de una transacción,
 * carpeta por carpeta: el artista del álbum se decide mirando todas las pistas de ese álbum en la carpeta.
 */
class Librarian(private val dao: LibraryDao, private val mergeDuplicates: () -> Boolean = { true }) {

    /**
     * Vuelve a ubicar todas las copias de una carpeta (todas de la misma fuente). Si la fuente se organiza por carpetas
     * (D-122), artista, álbum y título salen de la ruta; las etiquetas quedan guardadas y solo completan el resto.
     */
    fun attachFolder(instances: List<InstanceEntity>) {
        if (instances.isEmpty()) return
        val byFolder = dao.source(instances[0].sourceId)?.organizeBy == Organize.FOLDERS
        val views = instances.map { if (byFolder) fromFolders(it) else it }
        for (group in views.groupBy { Names.key(it.album) }.values) {
            val albumArtist = albumArtistOf(group)
            group.forEach { attach(it, albumArtist) }
        }
    }

    /**
     * La copia vista "por carpetas": `Artista/Álbum/NN - Título`. Lo que la ruta no dice (sin carpeta de artista, sin
     * número) se completa con las etiquetas. El artista del álbum es la carpeta, así un álbum no se parte por invitados.
     */
    private fun fromFolders(i: InstanceEntity) = fromFoldersOf(i)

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
        // Se guarda la copia tal como está (con sus etiquetas), solo con la canción nueva: la vista por carpetas no se escribe.
        if (i.trackId != trackId) dao.instanceById(i.id)?.let { dao.updateInstance(it.copy(trackId = trackId)) }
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
        val merge = mergeDuplicates()
        return candidates.firstOrNull { t ->
            t.albumId == albumId &&
                // "Mostrar todas" (D-122): cada copia es su propia canción; solo se reconoce a sí misma.
                (merge || dao.instancesOf(t.id).all { it.id == i.id }) &&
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

    companion object {
        /** La copia vista "por carpetas", para mostrar el ejemplo en Ajustes. */
        fun fromFoldersOf(i: InstanceEntity): InstanceEntity {
            val p = PathTags.parse(i.path)
            return i.copy(
                title = p.title.ifBlank { i.title },
                artist = p.artist.ifBlank { i.artist },
                album = p.album.ifBlank { i.album },
                albumArtist = p.artist.ifBlank { i.albumArtist },
                number = if (p.track > 0) p.track else i.number,
                disc = if (p.disc > 0) p.disc else i.disc,
            )
        }

        /**
         * Vuelve a armar canciones, álbumes y artistas de las fuentes [ids] desde las copias guardadas (D-122), sin leer
         * archivos. Las portadas se conservan por carpeta; descargas e historial van por copia, así que no se pierden.
         */
        fun regroup(db: app.nimbeat.library.db.LibraryDatabase, ids: List<Long>, mergeDuplicates: () -> Boolean) {
            val dao = db.dao()
            val librarian = Librarian(dao, mergeDuplicates)
            db.runInTransaction {
                val art = dao.folderArt(ids).associate { (it.sourceId to it.folder) to it.artPath }
                dao.detach(ids)
                librarian.cleanup()
                for (f in dao.sourceFolders(ids)) {
                    librarian.attachFolder(dao.folderInstances(f.sourceId, f.folder))
                    art[f.sourceId to f.folder]?.let { path ->
                        dao.folderAlbums(f.sourceId, f.folder).forEach { if (dao.artOf(it) == null) dao.setAlbumArt(it, path) }
                    }
                }
                librarian.cleanup()
            }
        }
    }

    fun cleanup() {
        dao.deleteOrphanTracks()
        dao.deleteOrphanAlbums()
        dao.deleteOrphanArtists()
    }
}
