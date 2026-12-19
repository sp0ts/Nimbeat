package app.nimbeat.library.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una fuente: un servicio más una cuenta (D-48), o una carpeta del teléfono. */
@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,                 // SourceKind
    val name: String,                 // apodo editable
    val root: String,                 // carpeta: URI del árbol (SAF) o ruta en la nube
    val account: String = "",         // cuenta del servicio (vacío en local)
    val cursor: String? = null,       // listado incremental de la nube
    val lastScanAt: Long = 0,
    val lastError: String? = null,
    /** D-122: de dónde salen artista, álbum y título ([Organize]). */
    @ColumnInfo(defaultValue = Organize.TAGS) val organizeBy: String = Organize.TAGS,
    /** D-122: qué portada se prefiere ([Cover]); si falta, se usa la otra. */
    @ColumnInfo(defaultValue = Cover.FOLDER) val coverFrom: String = Cover.FOLDER,
    /** Nombre que le puso el usuario a esta biblioteca (fase 6); null: el automático. */
    val label: String? = null,
    /** Color de la fuente en la paleta de 8 (D-175). −1: todavía sin asignar; se resuelve al arrancar. */
    @ColumnInfo(defaultValue = "-1") val colorIndex: Int = -1,
)

object SourceKind {
    const val LOCAL = "LOCAL"
    const val DROPBOX = "DROPBOX"
    /** Tidal (D-132): favoritos, álbumes, artistas seguidos y playlists de la cuenta; se escucha por streaming. */
    const val TIDAL = "TIDAL"
    /** Servidores propios (D-135): la API da los datos de cada canción; se escucha el original por streaming. */
    const val SUBSONIC = "SUBSONIC"
    const val JELLYFIN = "JELLYFIN"
    const val PLEX = "PLEX"
    /** Carpetas de red (D-135): se escanean como las de Dropbox, leyendo las etiquetas. */
    const val SMB = "SMB"
    const val SFTP = "SFTP"
    const val FTP = "FTP"
    const val WEBDAV = "WEBDAV"
    val SERVERS = setOf(SUBSONIC, JELLYFIN, PLEX)
    val NETWORK = setOf(SMB, SFTP, FTP, WEBDAV)
}

object Organize {
    const val TAGS = "TAGS"
    /** `Artista/Álbum/NN - Título`: la biblioteca aparece con el listado, las etiquetas solo completan datos. */
    const val FOLDERS = "FOLDERS"
}

object Cover {
    const val FOLDER = "FOLDER"
    const val EMBEDDED = "EMBEDDED"
}

/**
 * Una copia concreta de una canción en una fuente (D-51), con las etiquetas que trae ese archivo.
 * La canción "canónica" a la que pertenece es [trackId].
 */
@Entity(
    tableName = "instances",
    indices = [Index(value = ["sourceId", "location"], unique = true), Index("trackId"), Index(value = ["sourceId", "folder"])],
    foreignKeys = [ForeignKey(entity = SourceEntity::class, parentColumns = ["id"], childColumns = ["sourceId"], onDelete = ForeignKey.CASCADE)],
)
data class InstanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val location: String,             // id estable dentro de la fuente (documento SAF, id de Dropbox)
    val uri: String,                  // cómo abrirla (content://… o dropbox:<id>)
    val path: String,                 // ruta relativa a la raíz, para mostrar
    val folder: String,               // carpeta relativa (agrupa los álbumes)
    val rev: String,                  // cambia si el archivo cambia: solo entonces se vuelve a leer
    val size: Long,
    val trackId: Long? = null,
    val format: String,               // FLAC, MP3, DSF…
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val year: Int,
    val disc: Int,
    val number: Int,
    val durationMs: Long,
    val sampleRate: Int,
    val bitDepth: Int,
    val channels: Int,
    val bitrateKbps: Int,
    val isrc: String,
    val mbRecording: String,
    val fromPath: Boolean,            // sin etiquetas legibles: datos sacados de la ruta
    val scannedAt: Long,
)

@Entity(tableName = "albums", indices = [Index(value = ["key"], unique = true)])
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,                  // título y artista del álbum normalizados
    val title: String,
    val artist: String,               // artista del álbum, para mostrar
    val year: Int,
    val artPath: String? = null,
)

@Entity(tableName = "artists", indices = [Index(value = ["key"], unique = true)])
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val name: String,
)

/** La canción en abstracto (D-51): una por grabación, aunque esté en varias fuentes o formatos. */
@Entity(tableName = "tracks", indices = [Index("albumId"), Index("matchKey"), Index("isrc"), Index("mbRecording")])
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artist: String,               // artistas de la pista, para mostrar
    val albumId: Long,
    val album: String,
    val albumArtist: String,
    val disc: Int,
    val number: Int,
    val year: Int,
    val genre: String,
    val durationMs: Long,
    val matchKey: String,
    val isrc: String,
    val mbRecording: String,
)

/** Artistas de cada pista (D-56): rol 0 = de la pista, 1 = del álbum. */
@Entity(
    tableName = "track_artists",
    primaryKeys = ["trackId", "role", "artistId"],
    indices = [Index("artistId")],
    foreignKeys = [
        ForeignKey(entity = TrackEntity::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ArtistEntity::class, parentColumns = ["id"], childColumns = ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TrackArtistEntity(val trackId: Long, val role: Int, val artistId: Long, val position: Int) {
    companion object {
        const val TRACK = 0
        const val ALBUM = 1
    }
}

/** Búsqueda (D-50): título, artistas y álbum de cada canción. */
@Fts4(contentEntity = TrackEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)   // sin tildes ni mayúsculas
@Entity(tableName = "tracks_fts")
data class TrackFts(val title: String, val artist: String, val album: String, val albumArtist: String)

/**
 * Una copia descargada para escuchar sin conexión (D-47): el archivo entero de una instancia de la nube, en el
 * almacenamiento de la app. Vale mientras la [rev] coincida con la de la instancia.
 */
@Entity(
    tableName = "offline",
    foreignKeys = [ForeignKey(entity = InstanceEntity::class, parentColumns = ["id"], childColumns = ["instanceId"], onDelete = ForeignKey.CASCADE)],
)
data class OfflineEntity(
    @PrimaryKey val instanceId: Long,
    val path: String,
    val rev: String,
    val size: Long,
    val addedAt: Long,
    /** D-148: la calidad pedida ("max", "mid", "low"; vacío = máxima, de antes de la dev40). */
    @ColumnInfo(defaultValue = "") val quality: String = "",
    /** Cómo quedó el archivo ("FLAC 16/48", "Opus 160"…); vacío = como el original. */
    @ColumnInfo(defaultValue = "") val format: String = "",
    /** Última vez que se confirmó que se puede seguir teniendo (Tidal: cada 30 días); 0 = [addedAt]. */
    @ColumnInfo(defaultValue = "0") val checkedAt: Long = 0,
)

/**
 * Una escucha (fase 3d): la copia que sonó, por fuente y ubicación, para que el historial sobreviva a reagrupar la
 * biblioteca (las canciones pueden cambiar de id; las copias no).
 */
@Entity(
    tableName = "plays",
    indices = [Index("playedAt"), Index(value = ["sourceId", "location"])],
    foreignKeys = [ForeignKey(entity = SourceEntity::class, parentColumns = ["id"], childColumns = ["sourceId"], onDelete = ForeignKey.CASCADE)],
)
data class PlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val location: String,
    val playedAt: Long,
)

/**
 * Una canción marcada con Me gusta (D-127). Se guarda por [matchKey] (artista + título), no por id: así sobrevive a
 * reagrupar la biblioteca y una misma canción en varias fuentes queda marcada una sola vez.
 */
@Entity(tableName = "likes")
data class LikeEntity(
    @PrimaryKey val matchKey: String,
    val likedAt: Long,
)

/**
 * Imagen de un artista (D-129), por la clave normalizada del nombre: sobrevive a reagrupar la biblioteca.
 * Lo elegido a mano ([userPath] o [userAlbumKey]) pasa delante de lo encontrado en internet ([webPath]).
 */
@Entity(tableName = "artist_images")
data class ArtistImageEntity(
    @PrimaryKey val key: String,
    val userPath: String? = null,       // imagen subida por el usuario
    val userAlbumKey: String? = null,   // álbum elegido por el usuario (clave del álbum)
    val webPath: String? = null,        // encontrada en internet
    val mbid: String? = null,           // identificador de MusicBrainz verificado
    val checkedAt: Long = 0,            // cuándo se buscó en internet (0: nunca)
)

/**
 * Una playlist de Nimbeat (fase 6, D-54): propia o importada ([origin] y [originRef] dicen de dónde, para poder
 * volver a importarla). Sus canciones pueden ser de cualquier fuente.
 */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val origin: String = PlaylistOrigin.NIMBEAT,
    val originRef: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    /** Texto libre del usuario (D-131). */
    @ColumnInfo(defaultValue = "") val description: String = "",
    /** Imagen elegida por el usuario (archivo propio de la app); null = mosaico de portadas. */
    val imagePath: String? = null,
    /** Cuándo se leyó por última vez del enlace (0 = nunca o no es de un servicio). */
    @ColumnInfo(defaultValue = "0") val refreshedAt: Long = 0,
    /** Cuántas canciones dice tener en el servicio, si lo dice (para avisar si la página mostró menos). */
    val remoteTotal: Int? = null,
    /** Copia que suena en esta playlist (D-147): nombre de [app.nimbeat.library.CopyMode]; vacío = según Ajustes. */
    @ColumnInfo(defaultValue = "") val copyRule: String = "",
    /** Para "Orden propio": ids de fuente separados por coma, la primera manda. */
    @ColumnInfo(defaultValue = "") val copyOrder: String = "",
    /** Calidad de descarga de esta playlist (D-148); vacío = la de Ajustes › Descargas. */
    @ColumnInfo(defaultValue = "") val downloadQuality: String = "",
)

object PlaylistOrigin {
    const val NIMBEAT = "NIMBEAT"
    const val M3U = "M3U"
    const val PLS = "PLS"
    const val SPOTIFY = "SPOTIFY"
    const val APPLE = "APPLE"
    const val TIDAL = "TIDAL"
    /** Una playlist de la cuenta de Tidal (D-132): se actualiza sola desde Tidal y no se edita en Nimbeat. */
    const val TIDAL_SYNC = "TIDAL_SYNC"
    /** Una playlist de un servidor propio (D-135): como las de Tidal, se actualiza sola y no se edita en Nimbeat. */
    const val SERVER_SYNC = "SERVER_SYNC"
    /** Solo lectura: se duplica para editarla. */
    fun readOnly(origin: String) = origin == TIDAL_SYNC || origin == SERVER_SYNC
    /** Importada por enlace de un servicio: se puede actualizar desde el enlace. */
    fun isLink(origin: String) = origin == SPOTIFY || origin == APPLE || origin == TIDAL
}

/**
 * Una canción de una playlist (D-52, D-54). Se guarda con sus datos (como venían al importarla) y, si se emparejó, por
 * [matchKey] (artista + título, como Me gusta) más la clave de su álbum: así sobrevive a reagrupar la biblioteca y
 * suena la mejor copia de cualquier fuente. Sin [matchKey] queda "sin emparejar" y se puede vincular a mano.
 */
@Entity(
    tableName = "playlist_items",
    indices = [Index(value = ["playlistId", "position"]), Index("matchKey")],
    foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE)],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val position: Int,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val isrc: String = "",
    val mbRecording: String = "",
    val path: String = "",             // ruta del archivo en un M3U/PLS
    val matchKey: String? = null,
    val albumKey: String = "",
    /** Cómo se emparejó: [Match] (MBID, ISRC, RUTA, DATOS, APROX, MANO) o vacío si falta. */
    val matchedBy: String = "",
    val addedAt: Long = 0,
    /** Agregada a mano por el usuario (no viene del enlace): actualizar desde el enlace nunca la quita. */
    @ColumnInfo(defaultValue = "0") val userAdded: Boolean = false,
    /** Copia fijada para esta canción en esta playlist (id de instancia, D-147); si desaparece, vuelve la regla. */
    val pinInstance: Long? = null,
)

/**
 * Registro de "me gusta" y seguidos entre Nimbeat y Tidal (D-132): [outbound] de Nimbeat a Tidal, si no de Tidal a
 * Nimbeat. Un cambio hacia Tidal queda [pending] mientras no se pudo enviar (sin conexión) y se reintenta.
 */
@Entity(tableName = "tidal_changes", indices = [Index("pending")])
data class TidalChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val outbound: Boolean,
    /** tracks, albums, artists o playlists (como en la API de Tidal). */
    val kind: String,
    val ref: String,
    val title: String,
    val on: Boolean,
    val pending: Boolean = false,
    val error: String? = null,
)

/**
 * Una canción del catálogo de Tidal agregada a una playlist de Nimbeat sin ser favorita (D-132): queda en la
 * biblioteca mientras alguna playlist la use. [json]: sus datos, para armarla sin volver a pedirlos.
 */
@Entity(tableName = "tidal_pins")
data class TidalPinEntity(@PrimaryKey val trackId: Long, val json: String, val addedAt: Long)

/**
 * Canción (kind "TRACK") o álbum ("ALBUM") de Tidal agregado a la biblioteca **sin** me gusta (D-143):
 * queda en Nimbeat aunque no esté en tus favoritos de Tidal. [json]: los datos de la canción, para armarla sin pedirlos.
 */
@Entity(tableName = "tidal_kept", primaryKeys = ["kind", "ref"])
data class TidalKeptEntity(val kind: String, val ref: Long, val json: String, val addedAt: Long)

/** De dónde salió la letra de una canción (D-133). [NONE]: el usuario la quitó y no se vuelve a buscar sola. */
object LyricsSource {
    const val EMBEDDED = "EMBEDDED"
    const val FILE = "FILE"
    const val TIDAL = "TIDAL"
    const val LRCLIB = "LRCLIB"
    const val USER = "USER"
    const val NONE = "NONE"
}

/**
 * La letra guardada de una canción (D-133), por la clave de la canción ([TrackEntity.matchKey]) para que sobreviva a
 * reorganizar la biblioteca; fuera de la biblioteca, "tidal:<id>" o "uri:<dirección>". [text]: LRC o texto plano.
 * [offsetMs]: desfase elegido por el usuario (positivo = la letra va antes).
 */
@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val key: String,
    val source: String,
    val text: String,
    val synced: Boolean,
    @ColumnInfo(defaultValue = "0") val offsetMs: Long = 0,
    val ref: String? = null,
    val updatedAt: Long,
)

/**
 * Lo que el motor encontró al analizar una copia mientras sonaba (D-140): MQA y señales de un falso Hi-Res. Por
 * instancia y versión del archivo ([rev]): si el archivo cambia, el análisis ya no vale.
 */
@Entity(tableName = "analysis")
data class AnalysisEntity(
    @PrimaryKey val instanceId: Long,
    val rev: String,
    /** Firmas MQA encontradas (0: no es MQA; 1: posible; 2 o más: MQA). */
    val mqa: Int,
    val mqaRate: Int,
    val mqaStudio: Boolean,
    /** Parece venir de 44,1/48 kHz llevado a más frecuencia. */
    val upsampled: Boolean,
    /** Corte de frecuencia propio de un MP3/AAC. */
    val lossy: Boolean,
    /** 24 bits con los de abajo siempre en cero (un 16 bits rellenado). */
    val padded: Boolean,
    val realBits: Int,
    val cutoffHz: Int,
    val analyzedAt: Long,
)
