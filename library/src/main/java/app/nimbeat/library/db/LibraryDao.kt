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
    /** Tiene copias en Tidal (D-132): streaming, no se descarga. [inCloud] es solo la nube propia (Dropbox). */
    val inTidal: Boolean = false,
    /** Los tipos de fuente con copias, separados por coma (para las marcas de cada fuente). */
    val kinds: String? = null,
)

/** Una canción para las listas, con la mejor calidad de sus copias y si se puede escuchar sin conexión. */
data class SongRow(
    val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val disc: Int, val number: Int,
    val year: Int, val durationMs: Long, val rate: Int, val bits: Int, val dsd: Boolean, val available: Boolean, val addedAt: Long,
    val formats: String? = null, val kbps: Int = 0,
    /** D-140: el análisis encontró MQA en alguna copia. */
    val mqa: Boolean = false,
    /** Tiene copia en una nube propia (se puede descargar; Tidal no) y si alguna ya está descargada (D-144). */
    val cloud: Boolean = false, val offline: Boolean = false, val tidalOnly: Boolean = false,
)

data class TidalQualityRef(val sourceId: Long, val location: String, val rev: String)

/** Una copia por revisar si es MQA (D-145). */
data class MqaCandidate(val id: Long, val uri: String, val rev: String, val size: Long, val bitrateKbps: Int, val kind: String)

data class FolderCount(val folder: String, val files: Int)
data class SourceFolder(val sourceId: Long, val folder: String)
data class FolderArt(val sourceId: Long, val folder: String, val artPath: String)
data class AlbumPlay(val albumId: Long, val lastPlayed: Long)

// En una fila mixta, los datos del archivo propio no se combinan con los anuncios del catálogo de Tidal.
private const val COPY_QUALITY = """
    COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.sampleRate END), MAX(i.sampleRate)) AS rate,
    COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.bitDepth END), MAX(i.bitDepth)) AS bits,
    MAX(i.format IN ('DSF', 'DFF')) AS dsd,
    COALESCE(GROUP_CONCAT(DISTINCT CASE WHEN s.kind != 'TIDAL' THEN i.format END), GROUP_CONCAT(DISTINCT i.format)) AS formats,
    COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.bitrateKbps END), MAX(i.bitrateKbps)) AS kbps"""

/** Columnas de [AlbumRow]: álbum + canciones + copias (+ descargas vigentes). Termina en el FROM: falta WHERE/GROUP BY. */
const val ALBUM_SELECT = """SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(DISTINCT t.id) AS tracks,
    $COPY_QUALITY,
    MAX(s.kind = 'LOCAL') AS onPhone, MAX(s.kind NOT IN ('LOCAL', 'TIDAL')) AS inCloud, MAX(s.kind = 'TIDAL') AS inTidal, GROUP_CONCAT(DISTINCT s.kind) AS kinds, MIN(i.scannedAt) AS addedAt,
    COUNT(DISTINCT CASE WHEN s.kind = 'LOCAL' OR o.instanceId IS NOT NULL THEN t.id END) AS offlineTracks
    FROM albums a JOIN tracks t ON t.albumId = a.id JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
    LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev"""

const val SONG_SELECT = """SELECT t.id, t.title, t.artist, t.album, t.albumId, t.disc, t.number, t.year, t.durationMs,
    $COPY_QUALITY,
    MAX(s.kind = 'LOCAL' OR o.instanceId IS NOT NULL) AS available, MIN(i.scannedAt) AS addedAt,
    MAX(COALESCE(an.mqa, 0) >= 2) AS mqa, MAX(s.kind NOT IN ('LOCAL', 'TIDAL')) AS cloud, MAX(o.instanceId IS NOT NULL) AS offline,
    MIN(s.kind = 'TIDAL') AS tidalOnly
    FROM tracks t JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
    LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev
    LEFT JOIN analysis an ON an.instanceId = i.id AND an.rev = i.rev"""

/** Columnas e uniones de la imagen de un artista (D-129). */
private const val ARTIST_IMAGE = "ar.`key` AS `key`, im.userPath AS userPath, ua.artPath AS userAlbumArt, im.webPath AS webPath"
private const val ARTIST_IMAGE_JOIN = "LEFT JOIN artist_images im ON im.`key` = ar.`key` LEFT JOIN albums ua ON ua.`key` = im.userAlbumKey"

/** En vez del id de una fuente o de su tipo: todo lo propio, es decir, todas las fuentes menos Tidal (D-349). */
const val OWN_SOURCES = -1L
const val OWN_KIND = "OWN"

/** La copia está en la fuente `:src` (0: cualquiera; [OWN_SOURCES]: lo propio) o es del tipo `:kind`. */
private const val IN_SOURCE = "(:src = 0 OR i.sourceId = :src OR (:src = $OWN_SOURCES AND s.kind != 'TIDAL'))"
private const val IN_KIND = "(s.kind = :kind OR (:kind = '$OWN_KIND' AND s.kind != 'TIDAL'))"
private const val TRACK_IN_SOURCE = """(:src = 0 OR t.id IN (SELECT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId
              WHERE i.sourceId = :src OR (:src = $OWN_SOURCES AND s.kind != 'TIDAL')))"""

private const val ALBUM_ORDER = "ORDER BY a.artist COLLATE NOCASE, a.year, a.title COLLATE NOCASE"
data class ArtistRow(
    val id: Long, val name: String, val albums: Int, val tracks: Int,
    // Imagen (D-129): lo elegido a mano y lo encontrado en internet; los álbumes van aparte (artistCovers).
    val key: String = "", val userPath: String? = null, val userAlbumArt: String? = null, val webPath: String? = null,
)
/** Portada de un álbum de un artista, para la imagen de respaldo (último álbum o mosaico, D-129). */
data class ArtistCover(val artistId: Long, val artPath: String)
/** Un artista al que se puede ir: su página y su nombre. */
data class ArtistRef(val id: Long, val name: String)
/** Un álbum en el que está un artista. */
data class ArtistAlbum(val artistId: Long, val albumId: Long?)
/** Lo necesario para buscar un artista en internet. */
data class ArtistToCheck(val id: Long, val key: String, val name: String)
data class OfflineUsage(val files: Int, val bytes: Long)
/** Lo descargado de una calidad (D-148): "" es lo de antes de la dev40 (el original). */
data class OfflineQualityUsage(val quality: String, val files: Int, val bytes: Long)
data class SourceRow(
    val id: Long, val kind: String, val name: String, val root: String, val lastScanAt: Long, val lastError: String?, val files: Int,
    val organizeBy: String, val coverFrom: String, val label: String? = null, val account: String = "",
    /** Posición en la paleta de colores de fuente (D-175). */
    val colorIndex: Int = -1,
)

/** Una playlist para la lista (fase 6): cuántas canciones tiene, cuántas faltan emparejar y una portada. */
data class PlaylistRow(
    val id: Long, val name: String, val origin: String, val items: Int, val unmatched: Int, val updatedAt: Long, val artPath: String?,
    val description: String = "", val imagePath: String? = null, val durationMs: Long = 0, val refreshedAt: Long = 0,
    val remoteTotal: Int? = null,
)

/** Portadas de los álbumes de una playlist, en el orden en que aparecen (para el mosaico). */
data class PlaylistArt(val playlistId: Long, val artPath: String)

/** Una canción de una playlist con la canción de la biblioteca que le corresponde ahora ([trackId], o null si falta). */
data class PlaylistItemRow(
    val id: Long, val position: Int, val title: String, val artist: String, val album: String, val durationMs: Long,
    val matchedBy: String, val trackId: Long?, val userAdded: Boolean = false, val pinInstance: Long? = null,
)

/** Una reproducción del historial con los datos de la canción y de la fuente que sonó. */
data class HistoryPlay(
    val playId: Long, val playedAt: Long, val trackId: Long?, val title: String?, val artist: String?, val album: String?,
    val albumId: Long?, val artPath: String?, val durationMs: Long?, val sourceId: Long, val sourceKind: String,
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
    @Query("UPDATE sources SET label = :label WHERE id = :id") fun setSourceLabel(id: Long, label: String?)
    @Query("UPDATE sources SET colorIndex = :colorIndex WHERE id = :id") fun setSourceColor(id: Long, colorIndex: Int)
    @Query("""SELECT s.id, s.kind, s.name, s.root, s.lastScanAt, s.lastError, COUNT(i.id) AS files, s.organizeBy, s.coverFrom, s.label, s.account, s.colorIndex
              FROM sources s LEFT JOIN instances i ON i.sourceId = s.id GROUP BY s.id ORDER BY s.id""")
    fun sourceRows(): Flow<List<SourceRow>>
    /** Cuántas canciones de la fuente [id] tienen además una copia en otra que no falló: suenan desde ahí. */
    @Query("""SELECT COUNT(DISTINCT i.trackId) FROM instances i WHERE i.sourceId = :id AND EXISTS (SELECT 1 FROM instances o
              JOIN sources s ON s.id = o.sourceId WHERE o.trackId = i.trackId AND o.sourceId != :id AND s.lastError IS NULL)""")
    fun copiedElsewhere(id: Long): Flow<Int>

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

    /** Los álbumes con copias en la fuente [src] (0: todas; [OWN_SOURCES]: todas menos Tidal). */
    @Query("$ALBUM_SELECT WHERE $IN_SOURCE GROUP BY a.id $ALBUM_ORDER") fun albumsIn(src: Long): Flow<List<AlbumRow>>

    @Query("$ALBUM_SELECT WHERE a.id IN (:ids) GROUP BY a.id") fun albumsByIds(ids: List<Long>): Flow<List<AlbumRow>>

    /** Artistas del álbum (o todos, con invitados: [all]) con canciones en la fuente [src] (0: todas). */
    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks, $ARTIST_IMAGE
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId $ARTIST_IMAGE_JOIN
              WHERE (r.role = 1 OR :all) AND $TRACK_IN_SOURCE
              GROUP BY ar.id ORDER BY ar.name COLLATE NOCASE""")
    fun artistsIn(all: Boolean, src: Long): Flow<List<ArtistRow>>

    /** Qué artista tiene canciones en qué álbum, con las mismas reglas que [artistsIn] (para filtrar artistas). */
    @Query("""SELECT DISTINCT r.artistId AS artistId, t.albumId AS albumId FROM track_artists r JOIN tracks t ON t.id = r.trackId
              WHERE (r.role = 1 OR :all) AND $TRACK_IN_SOURCE""")
    fun artistAlbums(all: Boolean, src: Long): Flow<List<ArtistAlbum>>
    fun artists(all: Boolean): Flow<List<ArtistRow>> = artistsIn(all, 0)

    /** Un artista con su imagen (página del artista). */
    @Query("SELECT ar.id, ar.name, 0 AS albums, 0 AS tracks, $ARTIST_IMAGE FROM artists ar $ARTIST_IMAGE_JOIN WHERE ar.id = :id")
    fun artistRow(id: Long): Flow<ArtistRow?>

    /** Portadas de los álbumes de cada artista: primero donde es artista del álbum, del más nuevo al más viejo. */
    @Query("""SELECT r.artistId AS artistId, a.artPath AS artPath FROM track_artists r JOIN tracks t ON t.id = r.trackId
              JOIN albums a ON a.id = t.albumId WHERE a.artPath IS NOT NULL
              GROUP BY r.artistId, a.id ORDER BY r.artistId, MAX(r.role) DESC, a.year DESC, a.id DESC""")
    fun artistCovers(): Flow<List<ArtistCover>>

    @Query("SELECT * FROM artist_images WHERE `key` = :key") fun artistImage(key: String): ArtistImageEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putArtistImage(e: ArtistImageEntity)
    @Query("SELECT userPath FROM artist_images WHERE userPath IS NOT NULL UNION SELECT webPath FROM artist_images WHERE webPath IS NOT NULL")
    fun artistImagePaths(): List<String>
    @Query("UPDATE artist_images SET checkedAt = 0, webPath = NULL, mbid = NULL") fun resetArtistWeb()
    @Query("SELECT COUNT(*) FROM artist_images WHERE webPath IS NOT NULL") fun artistWebFound(): Flow<Int>

    /** Artistas del álbum sin buscar en internet y sin imagen elegida a mano. */
    @Query("""SELECT DISTINCT ar.id, ar.`key` AS `key`, ar.name FROM artists ar JOIN track_artists r ON r.artistId = ar.id AND r.role = 1
              LEFT JOIN artist_images im ON im.`key` = ar.`key`
              WHERE im.`key` IS NULL OR (im.checkedAt = 0 AND im.userPath IS NULL AND im.userAlbumKey IS NULL)
              ORDER BY ar.name COLLATE NOCASE""")
    fun artistsToCheck(): List<ArtistToCheck>

    /** Títulos de canciones del artista, para verificar que el de internet es el mismo (D-129). */
    @Query("SELECT DISTINCT t.title FROM tracks t JOIN track_artists r ON r.trackId = t.id WHERE r.artistId = :artistId LIMIT :limit")
    fun artistTitles(artistId: Long, limit: Int): List<String>

    /** Ids de grabación de MusicBrainz de sus canciones (de las etiquetas): dan el artista exacto. */
    @Query("""SELECT DISTINCT t.mbRecording FROM tracks t JOIN track_artists r ON r.trackId = t.id
              WHERE r.artistId = :artistId AND t.mbRecording != '' LIMIT :limit""")
    fun artistRecordings(artistId: Long, limit: Int): List<String>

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
    @Query("SELECT * FROM albums WHERE id = :id") fun albumEntity(id: Long): AlbumEntity?
    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY disc, number, title COLLATE NOCASE") fun albumTracks(albumId: Long): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE") fun allTracks(): Flow<List<TrackEntity>>
    @Query("$SONG_SELECT WHERE $IN_SOURCE GROUP BY t.id ORDER BY t.title COLLATE NOCASE") fun songsIn(src: Long): Flow<List<SongRow>>
    @Query("$SONG_SELECT WHERE t.albumId = :albumId GROUP BY t.id ORDER BY t.disc, t.number, t.title COLLATE NOCASE") fun albumSongs(albumId: Long): Flow<List<SongRow>>
    /** Las filas de unas canciones sueltas (Search: la calidad y lo de Tidal de cada una). */
    @Query("$SONG_SELECT WHERE t.id IN (:ids) GROUP BY t.id") fun songRows(ids: List<Long>): Flow<List<SongRow>>
    @Query("SELECT * FROM tracks WHERE id IN (:ids)") fun tracks(ids: List<Long>): List<TrackEntity>
    @Query("SELECT artPath FROM albums WHERE id = :id") fun artOf(id: Long): String?

    @Query("""SELECT t.* FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH :query
              ORDER BY t.artist COLLATE NOCASE, t.album COLLATE NOCASE, t.disc, t.number LIMIT 300""")
    fun search(query: String): Flow<List<TrackEntity>>

    /** Buscar dentro de un tipo de fuente (Buscar › Teléfono, Dropbox o Tidal). */
    @Query("""SELECT t.* FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH :query
              AND EXISTS (SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = t.id AND $IN_KIND)
              ORDER BY t.artist COLLATE NOCASE, t.album COLLATE NOCASE, t.disc, t.number LIMIT 300""")
    fun searchIn(query: String, kind: String): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks") fun trackCount(): Flow<Int>
    /** Cuántas canciones distintas hay en la fuente [src] (0: todas; [OWN_SOURCES]: todas menos Tidal). */
    @Query("SELECT COUNT(DISTINCT i.trackId) FROM instances i JOIN sources s ON s.id = i.sourceId WHERE $IN_SOURCE")
    fun trackCountIn(src: Long): Flow<Int>
    /** Las canciones de Tidal que además tienen una copia propia. */
    @Query("""SELECT DISTINCT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId WHERE s.kind = 'TIDAL'
              AND EXISTS (SELECT 1 FROM instances o JOIN sources os ON os.id = o.sourceId WHERE o.trackId = i.trackId AND os.kind != 'TIDAL')""")
    fun tidalAlsoOwn(): Flow<List<Long>>
    /** Hay música propia que suena sin conexión: en el teléfono o descargada. */
    @Query("""SELECT EXISTS(SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev
              WHERE s.kind = 'LOCAL' OR (s.kind != 'TIDAL' AND o.instanceId IS NOT NULL))""")
    fun hasOwnOffline(): Boolean
    /** Canciones que existen en más de una fuente (o con más de una copia); se cuenta una vez cada una. */
    @Query("SELECT COUNT(*) FROM (SELECT trackId FROM instances WHERE trackId IS NOT NULL GROUP BY trackId HAVING COUNT(*) > 1)")
    fun duplicateTrackCount(): Flow<Int>

    /** Búsqueda agrupada: artistas y álbumes por su clave normalizada (sin tildes ni mayúsculas). */
    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks, $ARTIST_IMAGE
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId $ARTIST_IMAGE_JOIN
              WHERE ar.`key` LIKE :pattern GROUP BY ar.id ORDER BY tracks DESC LIMIT 12""")
    fun searchArtists(pattern: String): Flow<List<ArtistRow>>
    @Query("""SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId) AS albums, COUNT(DISTINCT t.id) AS tracks, $ARTIST_IMAGE
              FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId $ARTIST_IMAGE_JOIN
              WHERE ar.`key` LIKE :pattern
              AND EXISTS (SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = t.id AND $IN_KIND)
              GROUP BY ar.id ORDER BY tracks DESC LIMIT 12""")
    fun searchArtistsIn(pattern: String, kind: String): Flow<List<ArtistRow>>
    @Query("$ALBUM_SELECT WHERE (a.`key` LIKE :pattern OR a.artist LIKE :pattern) GROUP BY a.id ORDER BY a.title COLLATE NOCASE LIMIT 30")
    fun searchAlbums(pattern: String): Flow<List<AlbumRow>>
    /** Como [searchAlbums], solo los que tienen copias de ese tipo de fuente. La fila describe todas sus copias. */
    @Query("""$ALBUM_SELECT WHERE (a.`key` LIKE :pattern OR a.artist LIKE :pattern) GROUP BY a.id HAVING MAX($IN_KIND)
              ORDER BY a.title COLLATE NOCASE LIMIT 30""")
    fun searchAlbumsIn(pattern: String, kind: String): Flow<List<AlbumRow>>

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
    @Query("SELECT COUNT(*) FROM plays WHERE playedAt >= :since") fun playCountSince(since: Long): Flow<Int>
    /** Historial paginado: una fila por reproducción, de la más reciente a la más vieja. */
    @Query("""SELECT p.id AS playId, p.playedAt AS playedAt, t.id AS trackId, t.title AS title, t.artist AS artist,
              t.album AS album, t.albumId AS albumId, a.artPath AS artPath, t.durationMs AS durationMs,
              s.id AS sourceId, s.kind AS sourceKind
              FROM plays p JOIN sources s ON s.id = p.sourceId
              LEFT JOIN instances i ON i.sourceId = p.sourceId AND i.location = p.location
              LEFT JOIN tracks t ON t.id = i.trackId LEFT JOIN albums a ON a.id = t.albumId
              ORDER BY p.playedAt DESC, p.id DESC LIMIT :limit OFFSET :offset""")
    fun historyPage(limit: Int, offset: Int): Flow<List<HistoryPlay>>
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
    @Query("SELECT o.* FROM offline o JOIN instances i ON i.id = o.instanceId JOIN sources s ON s.id = i.sourceId WHERE s.kind = :kind")
    fun offlineOfKind(kind: String): List<OfflineEntity>
    @Query("SELECT * FROM offline") fun allOffline(): List<OfflineEntity>
    @Query("UPDATE offline SET checkedAt = :at WHERE instanceId = :instanceId") fun setOfflineChecked(instanceId: Long, at: Long)
    /** Pistas con al menos una copia descargada vigente. */
    @Query("SELECT DISTINCT i.trackId FROM offline o JOIN instances i ON i.id = o.instanceId WHERE o.rev = i.rev AND i.trackId IS NOT NULL")
    fun offlineTrackIds(): Flow<List<Long>>
    @Query("SELECT COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM offline") fun offlineUsage(): Flow<OfflineUsage>
    @Query("SELECT quality, COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM offline GROUP BY quality") fun offlineByQuality(): Flow<List<OfflineQualityUsage>>
    /** Pistas del álbum que tienen alguna copia en la nube (las que tiene sentido descargar); Tidal solo con sesión (D-148). */
    @Query("SELECT DISTINCT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId JOIN tracks t ON t.id = i.trackId WHERE t.albumId = :albumId AND s.kind != 'LOCAL' AND (s.kind != 'TIDAL' OR :tidal)")
    fun albumCloudTrackIds(albumId: Long, tidal: Boolean = false): Flow<List<Long>>

    // ------------------------------------------------------------------ playlists (fase 6)

    @Insert fun insertPlaylist(p: PlaylistEntity): Long
    @Query("SELECT * FROM playlists WHERE id = :id") fun playlist(id: Long): PlaylistEntity?
    @Query("SELECT * FROM playlists WHERE id = :id") fun playlistFlow(id: Long): Flow<PlaylistEntity?>
    @Query("SELECT * FROM playlists WHERE origin = :origin AND originRef = :ref LIMIT 1") fun playlistByOrigin(origin: String, ref: String): PlaylistEntity?
    @Update fun updatePlaylist(p: PlaylistEntity)
    @Query("UPDATE playlists SET name = :name, updatedAt = :at WHERE id = :id") fun renamePlaylist(id: Long, name: String, at: Long)
    @Query("UPDATE playlists SET updatedAt = :at WHERE id = :id") fun touchPlaylist(id: Long, at: Long)
    @Query("DELETE FROM playlists WHERE id = :id") fun deletePlaylist(id: Long)

    /** Las playlists con sus cantidades y la portada de la primera canción emparejada que exista. */
    @Query("""SELECT p.id, p.name, p.origin, p.updatedAt, p.description, p.imagePath, p.refreshedAt, p.remoteTotal,
              (SELECT COALESCE(SUM(it.durationMs), 0) FROM playlist_items it WHERE it.playlistId = p.id) AS durationMs,
              (SELECT COUNT(*) FROM playlist_items it WHERE it.playlistId = p.id) AS items,
              (SELECT COUNT(*) FROM playlist_items it WHERE it.playlistId = p.id
                 AND NOT EXISTS (SELECT 1 FROM tracks t WHERE t.matchKey = it.matchKey)) AS unmatched,
              (SELECT a.artPath FROM playlist_items it JOIN tracks t ON t.matchKey = it.matchKey JOIN albums a ON a.id = t.albumId
                 WHERE it.playlistId = p.id AND a.artPath IS NOT NULL ORDER BY it.position LIMIT 1) AS artPath
              FROM playlists p ORDER BY p.updatedAt DESC""")
    fun playlists(): Flow<List<PlaylistRow>>

    @Query("""SELECT it.playlistId AS playlistId, a.artPath AS artPath FROM playlist_items it JOIN tracks t ON t.matchKey = it.matchKey
              JOIN albums a ON a.id = t.albumId WHERE a.artPath IS NOT NULL
              GROUP BY it.playlistId, a.id ORDER BY it.playlistId, MIN(it.position)""")
    fun playlistArts(): Flow<List<PlaylistArt>>

    /** El artista principal de una canción (para buscar su foto si el álbum no tiene portada). */
    @Query("""SELECT ar.`key` FROM track_artists r JOIN artists ar ON ar.id = r.artistId WHERE r.trackId = :trackId
              ORDER BY r.role, r.position LIMIT 1""")
    fun mainArtistKey(trackId: Long): String?
    /** El mismo artista, para «Ir al artista». */
    @Query("""SELECT ar.id AS id, ar.name AS name FROM track_artists r JOIN artists ar ON ar.id = r.artistId WHERE r.trackId = :trackId
              ORDER BY r.role, r.position LIMIT 1""")
    fun mainArtist(trackId: Long): ArtistRef?
    /** El primer artista de un álbum: con varios («A; B», D-257) el texto del álbum no es el nombre de ninguno. */
    @Query("""SELECT ar.id AS id, ar.name AS name FROM track_artists r JOIN artists ar ON ar.id = r.artistId JOIN tracks t ON t.id = r.trackId
              WHERE t.albumId = :albumId AND r.role = 1 ORDER BY r.position LIMIT 1""")
    fun albumArtist(albumId: Long): ArtistRef?

    /** Canciones de una playlist, en orden, con la canción de la biblioteca de su mismo álbum si la hay. */
    @Query("""SELECT it.id, it.position, it.title, it.artist, it.album, it.durationMs, it.matchedBy, it.userAdded, it.pinInstance,
              COALESCE((SELECT t.id FROM tracks t JOIN albums a ON a.id = t.albumId WHERE t.matchKey = it.matchKey AND a.`key` = it.albumKey LIMIT 1),
                       (SELECT MIN(t.id) FROM tracks t WHERE t.matchKey = it.matchKey)) AS trackId
              FROM playlist_items it WHERE it.playlistId = :id ORDER BY it.position, it.id""")
    fun playlistItems(id: Long): Flow<List<PlaylistItemRow>>

    /** Las canciones (con calidad y disponibilidad) que suenan en una playlist. */
    @Query("""$SONG_SELECT WHERE t.id IN (SELECT COALESCE(
                 (SELECT t2.id FROM tracks t2 JOIN albums a2 ON a2.id = t2.albumId WHERE t2.matchKey = it.matchKey AND a2.`key` = it.albumKey LIMIT 1),
                 (SELECT MIN(t3.id) FROM tracks t3 WHERE t3.matchKey = it.matchKey))
              FROM playlist_items it WHERE it.playlistId = :id) GROUP BY t.id""")
    fun playlistSongs(id: Long): Flow<List<SongRow>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :id ORDER BY position, id") fun playlistItemEntities(id: Long): List<PlaylistItemEntity>
    @Query("SELECT * FROM playlist_items WHERE id = :id") fun playlistItem(id: Long): PlaylistItemEntity?
    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlistId = :id") fun lastPosition(id: Long): Int
    @Insert fun insertPlaylistItems(items: List<PlaylistItemEntity>)
    @Update fun updatePlaylistItems(items: List<PlaylistItemEntity>)
    @Query("DELETE FROM playlist_items WHERE id = :id") fun deletePlaylistItem(id: Long)
    @Query("UPDATE playlist_items SET pinInstance = :instanceId WHERE id = :id") fun pinPlaylistItem(id: Long, instanceId: Long?)
    @Query("UPDATE playlists SET copyRule = :rule, copyOrder = :order WHERE id = :id") fun setPlaylistCopyRule(id: Long, rule: String, order: String)
    @Query("UPDATE playlists SET downloadQuality = :quality WHERE id = :id") fun setPlaylistDownloadQuality(id: Long, quality: String)
    @Query("DELETE FROM playlist_items WHERE playlistId = :id") fun clearPlaylist(id: Long)

    /** Las que faltan emparejar (o cuya canción ya no está), para volver a intentarlo tras un escaneo. */
    @Query("""SELECT * FROM playlist_items it WHERE it.matchedBy != 'MANO'
              AND (it.matchKey IS NULL OR NOT EXISTS (SELECT 1 FROM tracks t WHERE t.matchKey = it.matchKey))""")
    fun unmatchedItems(): List<PlaylistItemEntity>

    @Query("SELECT * FROM tracks WHERE id = :id") fun track(id: Long): TrackEntity?

    // ------------------------------------------------------------------ Tidal (D-132)

    @Insert fun insertTidalChange(c: TidalChangeEntity): Long
    @Update fun updateTidalChange(c: TidalChangeEntity)
    @Query("SELECT * FROM tidal_changes WHERE pending = 1 ORDER BY id") fun pendingTidalChanges(): List<TidalChangeEntity>
    @Query("SELECT * FROM tidal_changes WHERE outbound = 1 AND pending = 0 AND error IS NULL AND at > :since ORDER BY id") fun sentTidalChangesSince(since: Long): List<TidalChangeEntity>
    @Query("SELECT * FROM tidal_changes ORDER BY id DESC LIMIT :limit") fun tidalChanges(limit: Int): Flow<List<TidalChangeEntity>>
    @Query("DELETE FROM tidal_changes WHERE id NOT IN (SELECT id FROM tidal_changes ORDER BY id DESC LIMIT :keep) AND pending = 0") fun trimTidalChanges(keep: Int)
    @Query("DELETE FROM tidal_changes") fun clearTidalChanges()

    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putTidalPin(p: TidalPinEntity)
    @Query("SELECT * FROM tidal_pins") fun tidalPins(): List<TidalPinEntity>
    @Query("DELETE FROM tidal_pins WHERE trackId IN (:ids)") fun deleteTidalPins(ids: List<Long>)
    @Query("DELETE FROM tidal_pins") fun clearTidalPins()
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putTidalKept(k: TidalKeptEntity)
    @Query("SELECT * FROM tidal_kept") fun tidalKept(): List<TidalKeptEntity>
    @Query("DELETE FROM tidal_kept WHERE kind = :kind AND ref IN (:refs)") fun deleteTidalKept(kind: String, refs: List<Long>)
    @Query("DELETE FROM tidal_kept") fun clearTidalKept()

    @Query("SELECT * FROM instances WHERE sourceId = :sourceId") fun sourceInstances(sourceId: Long): List<InstanceEntity>
    @Query("SELECT DISTINCT matchKey FROM playlist_items it JOIN playlists p ON p.id = it.playlistId WHERE p.origin NOT IN ('TIDAL_SYNC', 'SERVER_SYNC') AND matchKey IS NOT NULL")
    fun ownPlaylistMatchKeys(): List<String>
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertAnalysis(a: AnalysisEntity)
    @Query("SELECT * FROM analysis WHERE instanceId = :instanceId") fun analysisOf(instanceId: Long): AnalysisEntity?
    @Query("SELECT COUNT(*) FROM analysis WHERE mqa >= 2") fun mqaCount(): Int
        @Query("DELETE FROM analysis WHERE instanceId NOT IN (SELECT id FROM instances)") fun pruneAnalysis()
    /**
     * Copias que falta revisar si son MQA (D-145): FLAC, WAV o AIFF estéreo a 44,1–96 kHz, sin análisis vigente.
     * De la nube solo las de 24 bit (las de 16 bit casi nunca son MQA y habría que bajar todo); del teléfono también 16.
     * Tidal no (ya no tiene MQA). [all] = false: solo las del teléfono (sin Wi-Fi).
     */
    @Query("""SELECT i.id, i.uri, i.rev, i.size, i.bitrateKbps, s.kind FROM instances i JOIN sources s ON s.id = i.sourceId
        LEFT JOIN analysis an ON an.instanceId = i.id AND an.rev = i.rev
        WHERE an.instanceId IS NULL AND s.kind != 'TIDAL' AND i.format IN ('FLAC', 'WAV', 'AIFF') AND i.channels = 2
        AND i.sampleRate IN (44100, 48000, 88200, 96000) AND (i.bitDepth >= 24 OR (s.kind = 'LOCAL' AND i.bitDepth >= 16))
        AND (:all OR s.kind = 'LOCAL') AND i.id NOT IN (:skip)
        ORDER BY s.kind = 'LOCAL' DESC, i.scannedAt DESC LIMIT :limit""")
    fun mqaPending(all: Boolean, skip: List<Long>, limit: Int): List<MqaCandidate>
    @Query("""SELECT COUNT(*) FROM instances i JOIN sources s ON s.id = i.sourceId
        LEFT JOIN analysis an ON an.instanceId = i.id AND an.rev = i.rev
        WHERE an.instanceId IS NULL AND s.kind != 'TIDAL' AND i.format IN ('FLAC', 'WAV', 'AIFF') AND i.channels = 2
        AND i.sampleRate IN (44100, 48000, 88200, 96000) AND (i.bitDepth >= 24 OR (s.kind = 'LOCAL' AND i.bitDepth >= 16))""")
    fun mqaPendingCount(): Int
    @Query("SELECT EXISTS(SELECT 1 FROM likes WHERE matchKey = :key)") fun isLiked(key: String): Boolean
    @Query("SELECT * FROM playlists WHERE origin = :origin") fun playlistsByOrigin(origin: String): List<PlaylistEntity>
    /** El id de la canción de una copia de Tidal ([location] = id de pista en Tidal). */
    @Query("SELECT trackId FROM instances WHERE sourceId = :sourceId AND location = :location") fun trackOf(sourceId: Long, location: String): Long?
    /** La pista de Tidal de una canción, si tiene copia en Tidal. */
    @Query("SELECT i.location FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = :trackId AND s.kind = 'TIDAL' LIMIT 1")
    fun tidalLocationOf(trackId: Long): String?
    @Query("""SELECT i.sourceId, i.location, i.rev FROM instances i JOIN sources s ON s.id = i.sourceId
        WHERE i.trackId = :trackId AND s.kind = 'TIDAL'""")
    fun tidalFormatsOfTrack(trackId: Long): Flow<List<TidalQualityRef>>

    @Query("""SELECT i.sourceId, i.location, i.rev FROM tracks t JOIN instances i ON i.trackId = t.id
        JOIN sources s ON s.id = i.sourceId WHERE t.albumId = :albumId AND s.kind = 'TIDAL'""")
    fun tidalFormatsOfAlbum(albumId: Long): Flow<List<TidalQualityRef>>

    // ------------------------------------------------------------------ letras (D-133)

    @Query("SELECT * FROM lyrics WHERE `key` = :key") fun lyricsOf(key: String): LyricsEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun putLyrics(l: LyricsEntity)
    @Query("DELETE FROM lyrics WHERE `key` = :key") fun deleteLyrics(key: String)
    @Query("SELECT COUNT(*) FROM lyrics WHERE source = :source") fun lyricsCount(source: String): Flow<Int>
    /** Lo encontrado solo (archivo, Tidal, LRCLIB): se vuelve a buscar. Lo del usuario y las quitadas se quedan. */
    @Query("DELETE FROM lyrics WHERE source IN ('EMBEDDED', 'FILE', 'TIDAL', 'LRCLIB')") fun clearFoundLyrics()
    @Query("SELECT COUNT(*) FROM lyrics WHERE source IN ('EMBEDDED', 'FILE', 'TIDAL', 'LRCLIB')") fun foundLyricsCount(): Flow<Int>
    @Query("SELECT matchKey FROM tracks WHERE id = :id") fun matchKeyOf(id: Long): String?
    @Query("SELECT * FROM instances WHERE sourceId = :sourceId AND location = :location LIMIT 1") fun instanceAt(sourceId: Long, location: String): InstanceEntity?

    /** Copias cuyo archivo se llama [name] (sin importar mayúsculas): para emparejar rutas de un M3U. */
    @Query("SELECT * FROM instances WHERE trackId IS NOT NULL AND (path = :name COLLATE NOCASE OR path LIKE :pattern ESCAPE '\\')")
    fun instancesByFileName(name: String, pattern: String): List<InstanceEntity>

    /** Canciones por palabras del título y artista (búsqueda, para el emparejamiento aproximado). */
    @Query("SELECT t.* FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH :query LIMIT 40")
    fun tracksMatching(query: String): List<TrackEntity>
}

data class LocationRev(val location: String, val rev: String)
