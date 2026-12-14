package app.nimbeat.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class AlbumRow(val id: Long, val title: String, val artist: String, val year: Int, val artPath: String?, val tracks: Int)
data class ArtistRow(val id: Long, val name: String, val albums: Int, val tracks: Int)
data class OfflineUsage(val files: Int, val bytes: Long)
data class SourceRow(val id: Long, val kind: String, val name: String, val root: String, val lastScanAt: Long, val lastError: String?, val files: Int)

@Dao
interface LibraryDao {
    // ------------------------------------------------------------------ fuentes

    @Insert fun insertSource(s: SourceEntity): Long
    @Update fun updateSource(s: SourceEntity)
    @Query("SELECT * FROM sources WHERE id = :id") fun source(id: Long): SourceEntity?
    @Query("SELECT * FROM sources") fun sources(): List<SourceEntity>
    @Query("DELETE FROM sources WHERE id = :id") fun deleteSource(id: Long)
    @Query("""SELECT s.id, s.kind, s.name, s.root, s.lastScanAt, s.lastError, COUNT(i.id) AS files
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

    @Query("""SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(t.id) AS tracks FROM albums a JOIN tracks t ON t.albumId = a.id
              GROUP BY a.id ORDER BY a.artist COLLATE NOCASE, a.year, a.title COLLATE NOCASE""")
    fun albums(): Flow<List<AlbumRow>>

    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId
              WHERE r.role = 1 OR :all GROUP BY ar.id ORDER BY ar.name COLLATE NOCASE""")
    fun artists(all: Boolean): Flow<List<ArtistRow>>

    /** Álbumes del artista (como artista del álbum) o en los que aparece como invitado. */
    @Query("""SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(DISTINCT t.id) AS tracks FROM albums a JOIN tracks t ON t.albumId = a.id
              WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = :artistId AND r.role = 1)
              GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE""")
    fun albumsBy(artistId: Long): Flow<List<AlbumRow>>

    @Query("""SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(DISTINCT t.id) AS tracks FROM albums a JOIN tracks t ON t.albumId = a.id
              WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = :artistId AND r.role = 0)
                AND a.id NOT IN (SELECT t3.albumId FROM tracks t3 JOIN track_artists r3 ON r3.trackId = t3.id WHERE r3.artistId = :artistId AND r3.role = 1)
              GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE""")
    fun appearsOn(artistId: Long): Flow<List<AlbumRow>>

    @Query("SELECT * FROM albums WHERE id = :id") fun album(id: Long): Flow<AlbumEntity?>
    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY disc, number, title COLLATE NOCASE") fun albumTracks(albumId: Long): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") fun allTracks(): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks WHERE id IN (:ids)") fun tracks(ids: List<Long>): List<TrackEntity>
    @Query("SELECT artPath FROM albums WHERE id = :id") fun artOf(id: Long): String?

    @Query("""SELECT t.* FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH :query
              ORDER BY t.artist COLLATE NOCASE, t.album COLLATE NOCASE, t.disc, t.number LIMIT 300""")
    fun search(query: String): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks") fun trackCount(): Flow<Int>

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
