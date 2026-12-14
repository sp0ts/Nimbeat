package app.nimbeat.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Un álbum para las listas, con lo que se muestra en su tarjeta: la mejor calidad de sus copias, si tiene copias en el
 * teléfono o en la nube, cuántas canciones están disponibles sin conexión y cuándo se agregó.
 */
data class AlbumRow(
    val id: Long, val title: String, val artist: String, val year: Int, val artPath: String?, val tracks: Int,
    val rate: Int = 0, val bits: Int = 0, val dsd: Boolean = false, val onPhone: Boolean = false, val inCloud: Boolean = false,
    val addedAt: Long = 0, val offlineTracks: Int = 0, val formats: String? = null, val kbps: Int = 0,
)

/** Una canción para las listas, con la mejor calidad de sus copias y si se puede escuchar sin conexión. */
data class SongRow(
    val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val disc: Int, val number: Int,
    val year: Int, val durationMs: Long, val rate: Int, val bits: Int, val dsd: Boolean, val available: Boolean, val addedAt: Long,
    val formats: String? = null, val kbps: Int = 0,
)

data class FolderCount(val folder: String, val files: Int)
data class SourceFolder(val sourceId: Long, val folder: String)
data class FolderArt(val sourceId: Long, val folder: String, val artPath: String)
data class AlbumPlay(val albumId: Long, val lastPlayed: Long)

/** Columnas de [AlbumRow]: álbum + canciones + copias (+ descargas vigentes). Termina en el FROM: falta WHERE/GROUP BY. */
const val ALBUM_SELECT = """SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(DISTINCT t.id) AS tracks,
    MAX(i.sampleRate) AS rate, MAX(i.bitDepth) AS bits, MAX(i.format IN ('DSF', 'DFF')) AS dsd,
    GROUP_CONCAT(DISTINCT i.format) AS formats, MAX(i.bitrateKbps) AS kbps,
    MAX(s.kind = 'LOCAL') AS onPhone, MAX(s.kind != 'LOCAL') AS inCloud, MIN(i.scannedAt) AS addedAt,
    COUNT(DISTINCT CASE WHEN s.kind = 'LOCAL' OR o.instanceId IS NOT NULL THEN t.id END) AS offlineTracks
    FROM albums a JOIN tracks t ON t.albumId = a.id JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
    LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev"""

const val SONG_SELECT = """SELECT t.id, t.title, t.artist, t.album, t.albumId, t.disc, t.number, t.year, t.durationMs,
    MAX(i.sampleRate) AS rate, MAX(i.bitDepth) AS bits, MAX(i.format IN ('DSF', 'DFF')) AS dsd,
    GROUP_CONCAT(DISTINCT i.format) AS formats, MAX(i.bitrateKbps) AS kbps,
    MAX(s.kind = 'LOCAL' OR o.instanceId IS NOT NULL) AS available, MIN(i.scannedAt) AS addedAt
    FROM tracks t JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
    LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev"""

private const val ALBUM_ORDER = "ORDER BY a.artist COLLATE NOCASE, a.year, a.title COLLATE NOCASE"
data class ArtistRow(val id: Long, val name: String, val albums: Int, val tracks: Int)
data class OfflineUsage(val files: Int, val bytes: Long)
data class SourceRow(
    val id: Long, val kind: String, val name: String, val root: String, val lastScanAt: Long, val lastError: String?, val files: Int,
    val organizeBy: String, val coverFrom: String,
)

@Dao
interface LibraryDao {
    // ------------------------------------------------------------------ fuentes

    @Insert fun insertSource(s: SourceEntity): Long
    @Update fun updateSource(s: SourceEntity)
    @Query("SELECT * FROM sources WHERE id = :id") fun source(id: Long): SourceEntity?
    @Query("SELECT * FROM sources") fun sources(): List<SourceEntity>
    @Query("DELETE FROM sources WHERE id = :id") fun deleteSource(id: Long)
    @Query("UPDATE sources SET organizeBy = :organizeBy WHERE id = :id") fun setOrganizeBy(id: Long, organizeBy: String)
    @Query("UPDATE sources SET coverFrom = :coverFrom WHERE id = :id") fun setCoverFrom(id: Long, coverFrom: String)
    @Query("""SELECT s.id, s.kind, s.name, s.root, s.lastScanAt, s.lastError, COUNT(i.id) AS files, s.organizeBy, s.coverFrom
              FROM sources s LEFT JOIN instances i ON i.sourceId = s.id GROUP BY s.id ORDER BY s.id""")
    fun sourceRows(): Flow<List<SourceRow>>

    // ------------------------------------------------------------------ copias

    @Insert fun insertInstance(i: InstanceEntity): Long
    @Update fun updateInstance(i: InstanceEntity)
    @Query("SELECT location, rev FROM instances WHERE sourceId = :sourceId") fun revs(sourceId: Long): List<LocationRev>
    @Query("SELECT * FROM instances WHERE sourceId = :sourceId AND location = :location") fun instance(sourceId: Long, location: String): InstanceEntity?
    @Query("SELECT * FROM instances WHERE sourceId = :sourceId AND folder = :folder") fun folderInstances(sourceId: Long, folder: String): List<InstanceEntity>
    @Query("DELETE FROM instances WHERE sourceId = :sourceId AND location IN (:locations)") fun deleteInstances(sourceId: Long, locations: List<String>)
    @Query("SELECT * FROM instances WHERE id = :id") fun instanceById(id: Long): InstanceEntity?
    @Query("SELECT * FROM instances WHERE trackId = :trackId") fun instancesOf(trackId: Long): List<InstanceEntity>
    @Query("""SELECT COUNT(*) FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId
              WHERE i.sourceId = :sourceId AND i.folder = :folder AND a.artPath IS NOT NULL""")
    fun folderHasArt(sourceId: Long, folder: String): Int

    // ------------------------------------------------------------------ canciones, álbumes y artistas

    @Insert fun insertTrack(t: TrackEntity): Long
    @Update fun updateTrack(t: TrackEntity)
    @Query("SELECT * FROM tracks WHERE mbRecording = :mbid") fun tracksByMbid(mbid: String): List<TrackEntity>
    @Query("SELECT * FROM tracks WHERE isrc = :isrc") fun tracksByIsrc(isrc: String): List<TrackEntity>
    @Query("SELECT * FROM tracks WHERE matchKey = :key") fun tracksByKey(key: String): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertAlbum(a: AlbumEntity): Long
    @Query("SELECT * FROM albums WHERE `key` = :key") fun albumByKey(key: String): AlbumEntity?
    @Query("UPDATE albums SET artPath = :path WHERE id = :id") fun setAlbumArt(id: Long, path: String)
    @Query("UPDATE albums SET year = :year WHERE id = :id AND year = 0") fun setAlbumYear(id: Long, year: Int)

    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertArtist(a: ArtistEntity): Long
    @Query("SELECT id FROM artists WHERE `key` = :key") fun artistId(key: String): Long?
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertTrackArtist(r: TrackArtistEntity)

    /** Lo que quedó sin copias tras un escaneo. Primero canciones, después álbumes y artistas. */
    @Query("DELETE FROM tracks WHERE id NOT IN (SELECT trackId FROM instances WHERE trackId IS NOT NULL)") fun deleteOrphanTracks()
    @Query("DELETE FROM albums WHERE id NOT IN (SELECT albumId FROM tracks)") fun deleteOrphanAlbums()
    @Query("DELETE FROM artists WHERE id NOT IN (SELECT artistId FROM track_artists)") fun deleteOrphanArtists()
    @Query("SELECT artPath FROM albums WHERE artPath IS NOT NULL") fun artPaths(): List<String>

    // ------------------------------------------------------------------ pantalla

    @Query("$ALBUM_SELECT GROUP BY a.id $ALBUM_ORDER") fun albums(): Flow<List<AlbumRow>>

    /** Los álbumes con copias en la fuente [src] (0: todas, la biblioteca unificada). */
    @Query("$ALBUM_SELECT WHERE :src = 0 OR i.sourceId = :src GROUP BY a.id $ALBUM_ORDER") fun albumsIn(src: Long): Flow<List<AlbumRow>>

    @Query("$ALBUM_SELECT WHERE a.id IN (:ids) GROUP BY a.id") fun albumsByIds(ids: List<Long>): Flow<List<AlbumRow>>

    /** Artistas del álbum (o todos, con invitados: [all]) con canciones en la fuente [src] (0: todas). */
    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId
              WHERE (r.role = 1 OR :all) AND (:src = 0 OR t.id IN (SELECT trackId FROM instances WHERE sourceId = :src))
              GROUP BY ar.id ORDER BY ar.name COLLATE NOCASE""")
    fun artistsIn(all: Boolean, src: Long): Flow<List<ArtistRow>>
    fun artists(all: Boolean): Flow<List<ArtistRow>> = artistsIn(all, 0)

    /** Álbumes del artista (como artista del álbum). */
    @Query("""$ALBUM_SELECT WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = :artistId AND r.role = 1)
              GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE""")
    fun albumsBy(artistId: Long): Flow<List<AlbumRow>>

    /** Álbumes en los que aparece como invitado (artista de alguna canción, no del álbum). */
    @Query("""$ALBUM_SELECT WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = :artistId AND r.role = 0)
                AND a.id NOT IN (SELECT t3.albumId FROM tracks t3 JOIN track_artists r3 ON r3.trackId = t3.id WHERE r3.artistId = :artistId AND r3.role = 1)
              GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE""")
    fun appearsOn(artistId: Long): Flow<List<AlbumRow>>

    /** Canciones del artista que no están en sus álbumes (con "Artistas: de cada canción", para la página del artista). */
    @Query("""SELECT t.* FROM tracks t JOIN track_artists r ON r.trackId = t.id WHERE r.artistId = :artistId AND r.role = 0
              ORDER BY t.album COLLATE NOCASE, t.disc, t.number""")
    fun tracksBy(artistId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM albums WHERE id = :id") fun album(id: Long): Flow<AlbumEntity?>
    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY disc, number, title COLLATE NOCASE") fun albumTracks(albumId: Long): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") fun allTracks(): Flow<List<TrackEntity>>
    @Query("$SONG_SELECT WHERE :src = 0 OR i.sourceId = :src GROUP BY t.id ORDER BY t.title COLLATE NOCASE") fun songsIn(src: Long): Flow<List<SongRow>>
    @Query("$SONG_SELECT WHERE t.albumId = :albumId GROUP BY t.id ORDER BY t.disc, t.number, t.title COLLATE NOCASE") fun albumSongs(albumId: Long): Flow<List<SongRow>>
    @Query("SELECT * FROM tracks WHERE id IN (:ids)") fun tracks(ids: List<Long>): List<TrackEntity>
    @Query("SELECT artPath FROM albums WHERE id = :id") fun artOf(id: Long): String?

    @Query("""SELECT t.* FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH :query
              ORDER BY t.artist COLLATE NOCASE, t.album COLLATE NOCASE, t.disc, t.number LIMIT 300""")
    fun search(query: String): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks") fun trackCount(): Flow<Int>

    /** Búsqueda agrupada: artistas y álbumes por su clave normalizada (sin tildes ni mayúsculas). */
    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId
              WHERE ar.`key` LIKE :pattern GROUP BY ar.id ORDER BY tracks DESC LIMIT 12""")
    fun searchArtists(pattern: String): Flow<List<ArtistRow>>
    @Query("$ALBUM_SELECT WHERE a.`key` LIKE :pattern GROUP BY a.id ORDER BY a.title COLLATE NOCASE LIMIT 30")
    fun searchAlbums(pattern: String): Flow<List<AlbumRow>>

    // ------------------------------------------------------------------ carpetas (pestaña Carpetas)

    @Query("SELECT folder, COUNT(*) AS files FROM instances WHERE sourceId = :src GROUP BY folder ORDER BY folder COLLATE NOCASE")
    fun folders(src: Long): Flow<List<FolderCount>>
    @Query("""SELECT DISTINCT t.* FROM tracks t JOIN instances i ON i.trackId = t.id WHERE i.sourceId = :src AND i.folder = :folder
              ORDER BY i.path COLLATE NOCASE""")
    fun folderTracks(src: Long, folder: String): Flow<List<TrackEntity>>

    // ------------------------------------------------------------------ reagrupar sin escanear (D-122)

    @Query("UPDATE instances SET trackId = NULL WHERE sourceId IN (:ids)") fun detach(ids: List<Long>)
    @Query("SELECT DISTINCT sourceId, folder FROM instances WHERE sourceId IN (:ids)") fun sourceFolders(ids: List<Long>): List<SourceFolder>
    @Query("""SELECT DISTINCT i.sourceId, i.folder, a.artPath FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId
              WHERE a.artPath IS NOT NULL AND i.sourceId IN (:ids)""")
    fun folderArt(ids: List<Long>): List<FolderArt>
    @Query("SELECT DISTINCT t.albumId FROM instances i JOIN tracks t ON t.id = i.trackId WHERE i.sourceId = :sourceId AND i.folder = :folder")
    fun folderAlbums(sourceId: Long, folder: String): List<Long>
    /** Un archivo de la fuente con carpeta de artista y álbum, para el ejemplo de "Organizar por". */
    @Query("SELECT * FROM instances WHERE sourceId = :sourceId ORDER BY (LENGTH(path) - LENGTH(REPLACE(path, '/', ''))) >= 2 DESC, path LIMIT 1")
    fun sampleInstance(sourceId: Long): Flow<InstanceEntity?>

    // ------------------------------------------------------------------ Me gusta (D-127)

    @Query("SELECT EXISTS(SELECT 1 FROM likes l JOIN tracks t ON t.matchKey = l.matchKey WHERE t.id = :trackId)")
    fun likedFlow(trackId: Long): Flow<Boolean>
    @Query("INSERT OR REPLACE INTO likes (matchKey, likedAt) SELECT matchKey, :at FROM tracks WHERE id = :trackId")
    fun like(trackId: Long, at: Long)
    @Query("DELETE FROM likes WHERE matchKey = (SELECT matchKey FROM tracks WHERE id = :trackId)") fun unlike(trackId: Long)
    @Query("SELECT COUNT(*) FROM likes") fun likeCount(): Flow<Int>
    /** Las canciones con Me gusta, la más reciente primero; una por canción aunque esté repetida. */
    @Query("$SONG_SELECT JOIN likes l ON l.matchKey = t.matchKey WHERE (:src = 0 OR i.sourceId = :src) GROUP BY t.matchKey ORDER BY MAX(l.likedAt) DESC")
    fun likedSongs(src: Long): Flow<List<SongRow>>

    // ------------------------------------------------------------------ historial (fase 3d)

    @Insert fun insertPlay(p: PlayEntity)
    /** Álbumes escuchados, del más reciente al más antiguo. */
    @Query("""SELECT t.albumId AS albumId, MAX(p.playedAt) AS lastPlayed FROM plays p
              JOIN instances i ON i.sourceId = p.sourceId AND i.location = p.location JOIN tracks t ON t.id = i.trackId
              GROUP BY t.albumId ORDER BY lastPlayed DESC LIMIT :limit""")
    fun recentAlbums(limit: Int): Flow<List<AlbumPlay>>
    @Query("DELETE FROM plays WHERE playedAt < :before") fun deletePlaysBefore(before: Long)
    @Query("DELETE FROM plays") fun clearPlays()

    // ------------------------------------------------------------------ descargas (D-47)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertOffline(o: OfflineEntity)
    @Query("DELETE FROM offline WHERE instanceId = :instanceId") fun deleteOffline(instanceId: Long)
    @Query("SELECT * FROM offline WHERE instanceId IN (:instanceIds)") fun offlineOf(instanceIds: List<Long>): List<OfflineEntity>
    @Query("SELECT * FROM offline WHERE instanceId = :instanceId") fun offline(instanceId: Long): OfflineEntity?
    @Query("SELECT path FROM offline") fun offlinePaths(): List<String>
    /** Pistas con al menos una copia descargada vigente. */
    @Query("SELECT DISTINCT i.trackId FROM offline o JOIN instances i ON i.id = o.instanceId WHERE o.rev = i.rev AND i.trackId IS NOT NULL")
    fun offlineTrackIds(): Flow<List<Long>>
    @Query("SELECT COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM offline") fun offlineUsage(): Flow<OfflineUsage>
    /** Pistas del álbum que tienen alguna copia en la nube (las que tiene sentido descargar). */
    @Query("SELECT DISTINCT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId JOIN tracks t ON t.id = i.trackId WHERE t.albumId = :albumId AND s.kind != 'LOCAL'")
    fun albumCloudTrackIds(albumId: Long): Flow<List<Long>>
}

data class LocationRev(val location: String, val rev: String)
