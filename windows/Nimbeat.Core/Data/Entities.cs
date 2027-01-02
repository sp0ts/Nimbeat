namespace Nimbeat.Data;

// Las tablas de la biblioteca: las mismas de Android (library/…/db/Entities.kt), con sus nombres y valores por defecto. Cada registro
// sabe leerse de una fila y escribirse en ella; las columnas van siempre en el mismo orden en `Columns`, `Read` y `Values`.

public static class SourceKind
{
    public const string Local = "LOCAL", Dropbox = "DROPBOX";
    /// <summary>Favoritos, álbumes, artistas seguidos y playlists de la cuenta; se escucha por streaming (D-132).</summary>
    public const string Tidal = "TIDAL";
    /// <summary>Servidores propios (D-135): la API da los datos de cada canción; se escucha el original por streaming.</summary>
    public const string Subsonic = "SUBSONIC", Jellyfin = "JELLYFIN", Plex = "PLEX";
    /// <summary>Carpetas de red (D-135): se escanean como las de Dropbox, leyendo las etiquetas.</summary>
    public const string Smb = "SMB", Sftp = "SFTP", Ftp = "FTP", WebDav = "WEBDAV";
    public static bool IsServer(string kind) => kind is Subsonic or Jellyfin or Plex;
    public static bool IsNetwork(string kind) => kind is Smb or Sftp or Ftp or WebDav;

    /// <summary>En vez del id de una fuente o de su tipo: todo lo propio, es decir, todas las fuentes menos Tidal (D-349).</summary>
    public const long OwnSources = -1;
    public const string OwnKind = "OWN";
}

public static class Organize
{
    public const string Tags = "TAGS";
    /// <summary><c>Artista/Álbum/NN - Título</c>: la biblioteca aparece con el listado, las etiquetas solo completan datos.</summary>
    public const string Folders = "FOLDERS";
}

public static class CoverFrom
{
    public const string Folder = "FOLDER", Embedded = "EMBEDDED";
}

/// <summary>Una fuente: un servicio más una cuenta (D-48), o una carpeta del PC.</summary>
/// <param name="Name">Apodo editable.</param>
/// <param name="Root">La carpeta: su ruta en el PC o en la nube.</param>
/// <param name="Account">Cuenta del servicio (vacío en local).</param>
/// <param name="Cursor">Listado incremental de la nube.</param>
/// <param name="OrganizeBy">D-122: de dónde salen artista, álbum y título (<see cref="Organize"/>).</param>
/// <param name="Cover">D-122: qué portada se prefiere (<see cref="Data.CoverFrom"/>); si falta, se usa la otra.</param>
/// <param name="Label">Nombre que le puso el usuario a esta biblioteca; null: el automático.</param>
/// <param name="ColorIndex">Color en la paleta de 8 (D-175). −1: todavía sin asignar.</param>
public sealed record SourceEntity(string Kind, string Name, string Root, string Account = "", string? Cursor = null, long LastScanAt = 0, string? LastError = null,
    string OrganizeBy = Organize.Tags, string Cover = CoverFrom.Folder, string? Label = null, int ColorIndex = -1, long Id = 0)
{
    internal const string Columns = "kind, name, root, account, cursor, lastScanAt, lastError, organizeBy, coverFrom, label, colorIndex, id";
    internal static SourceEntity Read(Row r) => new(r.Text(), r.Text(), r.Text(), r.Text(), r.TextOrNull(), r.Long(), r.TextOrNull(), r.Text(), r.Text(), r.TextOrNull(), r.Int(), r.Long());
    internal object?[] Values() => [Kind, Name, Root, Account, Cursor, LastScanAt, LastError, OrganizeBy, Cover, Label, ColorIndex, Id];
}

/// <summary>
/// Una copia concreta de una canción en una fuente (D-51), con las etiquetas que trae ese archivo. La canción a la que pertenece es
/// <see cref="TrackId"/>.
/// </summary>
/// <param name="Location">Id estable dentro de la fuente (la ruta, o el id de Dropbox).</param>
/// <param name="Uri">Cómo abrirla.</param>
/// <param name="Path">Ruta relativa a la raíz, para mostrar.</param>
/// <param name="Folder">Carpeta relativa (agrupa los álbumes).</param>
/// <param name="Rev">Cambia si el archivo cambia: solo entonces se vuelve a leer.</param>
/// <param name="FromPath">Sin etiquetas legibles: datos sacados de la ruta.</param>
public sealed record InstanceEntity(long SourceId, string Location, string Uri, string Path, string Folder, string Rev, long Size, long? TrackId, string Format,
    string Title, string Artist, string Album, string AlbumArtist, string Genre, int Year, int Disc, int Number, long DurationMs, int SampleRate, int BitDepth,
    int Channels, int BitrateKbps, string Isrc, string MbRecording, bool FromPath, long ScannedAt, long Id = 0)
{
    internal const string Columns = "sourceId, location, uri, path, folder, rev, size, trackId, format, title, artist, album, albumArtist, genre, year, disc, number, " +
        "durationMs, sampleRate, bitDepth, channels, bitrateKbps, isrc, mbRecording, fromPath, scannedAt, id";
    internal static InstanceEntity Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Text(), r.Text(), r.Text(), r.Long(), r.LongOrNull(), r.Text(), r.Text(), r.Text(), r.Text(), r.Text(),
        r.Text(), r.Int(), r.Int(), r.Int(), r.Long(), r.Int(), r.Int(), r.Int(), r.Int(), r.Text(), r.Text(), r.Flag(), r.Long(), r.Long());
    internal object?[] Values() => [SourceId, Location, Uri, Path, Folder, Rev, Size, TrackId, Format, Title, Artist, Album, AlbumArtist, Genre, Year, Disc, Number,
        DurationMs, SampleRate, BitDepth, Channels, BitrateKbps, Isrc, MbRecording, FromPath, ScannedAt, Id];
}

/// <param name="Key">Título y artista del álbum normalizados.</param>
/// <param name="Artist">Artista del álbum, para mostrar.</param>
public sealed record AlbumEntity(string Key, string Title, string Artist, int Year, string? ArtPath = null, long Id = 0)
{
    internal const string Columns = "key, title, artist, year, artPath, id";
    internal static AlbumEntity Read(Row r) => new(r.Text(), r.Text(), r.Text(), r.Int(), r.TextOrNull(), r.Long());
    internal object?[] Values() => [Key, Title, Artist, Year, ArtPath, Id];
}

public sealed record ArtistEntity(string Key, string Name, long Id = 0)
{
    internal const string Columns = "key, name, id";
    internal object?[] Values() => [Key, Name, Id];
}

/// <summary>La canción en abstracto (D-51): una por grabación, aunque esté en varias fuentes o formatos.</summary>
public sealed record TrackEntity(string Title, string Artist, long AlbumId, string Album, string AlbumArtist, int Disc, int Number, int Year, string Genre,
    long DurationMs, string MatchKey, string Isrc = "", string MbRecording = "", long Id = 0)
{
    internal const string Columns = "title, artist, albumId, album, albumArtist, disc, number, year, genre, durationMs, matchKey, isrc, mbRecording, id";
    /// <summary>Las mismas columnas cuando la tabla se llama <c>t</c> en la consulta.</summary>
    internal const string OfT = "t.title, t.artist, t.albumId, t.album, t.albumArtist, t.disc, t.number, t.year, t.genre, t.durationMs, t.matchKey, t.isrc, t.mbRecording, t.id";
    internal static TrackEntity Read(Row r) => new(r.Text(), r.Text(), r.Long(), r.Text(), r.Text(), r.Int(), r.Int(), r.Int(), r.Text(), r.Long(), r.Text(), r.Text(), r.Text(), r.Long());
    internal object?[] Values() => [Title, Artist, AlbumId, Album, AlbumArtist, Disc, Number, Year, Genre, DurationMs, MatchKey, Isrc, MbRecording, Id];
}

/// <summary>Artistas de cada pista (D-56).</summary>
public sealed record TrackArtistEntity(long TrackId, int Role, long ArtistId, int Position)
{
    public const int OfTrack = 0, OfAlbum = 1;
    internal const string Columns = "trackId, role, artistId, position";
    internal object?[] Values() => [TrackId, Role, ArtistId, Position];
}

/// <summary>
/// Una copia descargada para escuchar sin conexión (D-47): el archivo entero de una copia de la nube. Vale mientras <see cref="Rev"/>
/// coincida con la de la copia.
/// </summary>
/// <param name="Quality">D-148: la calidad pedida ("max", "mid", "low"; vacío = máxima).</param>
/// <param name="Format">Cómo quedó el archivo («FLAC 16/48», «Opus 160»…); vacío = como el original.</param>
/// <param name="CheckedAt">Última vez que se confirmó que se puede seguir teniendo (Tidal: cada 30 días); 0 = <paramref name="AddedAt"/>.</param>
public sealed record OfflineEntity(long InstanceId, string Path, string Rev, long Size, long AddedAt, string Quality = "", string Format = "", long CheckedAt = 0)
{
    internal const string Columns = "instanceId, path, rev, size, addedAt, quality, format, checkedAt";
    internal const string OfO = "o.instanceId, o.path, o.rev, o.size, o.addedAt, o.quality, o.format, o.checkedAt";
    internal static OfflineEntity Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Long(), r.Long(), r.Text(), r.Text(), r.Long());
    internal object?[] Values() => [InstanceId, Path, Rev, Size, AddedAt, Quality, Format, CheckedAt];
}

/// <summary>
/// Una escucha: la copia que sonó, por fuente y ubicación, para que el historial sobreviva a reagrupar la biblioteca (las canciones
/// pueden cambiar de id; las copias no).
/// </summary>
public sealed record PlayEntity(long SourceId, string Location, long PlayedAt, long Id = 0)
{
    internal const string Columns = "sourceId, location, playedAt, id";
    internal object?[] Values() => [SourceId, Location, PlayedAt, Id];
}

/// <summary>
/// Imagen de un artista (D-129), por la clave del nombre: sobrevive a reagrupar la biblioteca. Lo elegido a mano (<see cref="UserPath"/>
/// o <see cref="UserAlbumKey"/>) pasa delante de lo encontrado en internet (<see cref="WebPath"/>).
/// </summary>
/// <param name="CheckedAt">Cuándo se buscó en internet (0: nunca).</param>
public sealed record ArtistImageEntity(string Key, string? UserPath = null, string? UserAlbumKey = null, string? WebPath = null, string? Mbid = null, long CheckedAt = 0)
{
    internal const string Columns = "key, userPath, userAlbumKey, webPath, mbid, checkedAt";
    internal static ArtistImageEntity Read(Row r) => new(r.Text(), r.TextOrNull(), r.TextOrNull(), r.TextOrNull(), r.TextOrNull(), r.Long());
    internal object?[] Values() => [Key, UserPath, UserAlbumKey, WebPath, Mbid, CheckedAt];
}

public static class PlaylistOrigin
{
    public const string Nimbeat = "NIMBEAT", M3u = "M3U", Pls = "PLS", Spotify = "SPOTIFY", Apple = "APPLE", Tidal = "TIDAL";
    /// <summary>Una playlist de la cuenta de Tidal (D-132) o de un servidor propio (D-135): se actualiza sola y no se edita en Nimbeat.</summary>
    public const string TidalSync = "TIDAL_SYNC", ServerSync = "SERVER_SYNC";
    /// <summary>Solo lectura: se duplica para editarla.</summary>
    public static bool ReadOnly(string origin) => origin is TidalSync or ServerSync;
    /// <summary>Importada por enlace de un servicio: se puede actualizar desde el enlace.</summary>
    public static bool IsLink(string origin) => origin is Spotify or Apple or Tidal;
}

/// <summary>
/// Una playlist de Nimbeat (D-54): propia o importada (<see cref="Origin"/> y <see cref="OriginRef"/> dicen de dónde, para poder volver
/// a importarla). Sus canciones pueden ser de cualquier fuente.
/// </summary>
/// <param name="ImagePath">Imagen elegida por el usuario; null = mosaico de portadas.</param>
/// <param name="RefreshedAt">Cuándo se leyó por última vez del enlace (0 = nunca o no es de un servicio).</param>
/// <param name="RemoteTotal">Cuántas canciones dice tener en el servicio, para avisar si la página mostró menos.</param>
/// <param name="CopyRule">Copia que suena en esta playlist (D-147): nombre del modo; vacío = según Ajustes.</param>
/// <param name="CopyOrder">Para «Orden propio»: ids de fuente separados por coma, la primera manda.</param>
/// <param name="DownloadQuality">Calidad de descarga de esta playlist (D-148); vacío = la de Ajustes.</param>
public sealed record PlaylistEntity(string Name, string Origin, string OriginRef, long CreatedAt, long UpdatedAt, string Description = "", string? ImagePath = null,
    long RefreshedAt = 0, int? RemoteTotal = null, string CopyRule = "", string CopyOrder = "", string DownloadQuality = "", long Id = 0)
{
    internal const string Columns = "name, origin, originRef, createdAt, updatedAt, description, imagePath, refreshedAt, remoteTotal, copyRule, copyOrder, downloadQuality, id";
    internal static PlaylistEntity Read(Row r) => new(r.Text(), r.Text(), r.Text(), r.Long(), r.Long(), r.Text(), r.TextOrNull(), r.Long(), (int?)r.LongOrNull(), r.Text(), r.Text(), r.Text(), r.Long());
    internal object?[] Values() => [Name, Origin, OriginRef, CreatedAt, UpdatedAt, Description, ImagePath, RefreshedAt, RemoteTotal, CopyRule, CopyOrder, DownloadQuality, Id];
}

/// <summary>
/// Una canción de una playlist (D-52, D-54). Se guarda con sus datos (como venían al importarla) y, si se emparejó, por
/// <see cref="MatchKey"/> más la clave de su álbum: así sobrevive a reagrupar la biblioteca y suena la mejor copia de cualquier fuente.
/// Sin <see cref="MatchKey"/> queda «sin emparejar» y se puede vincular a mano.
/// </summary>
/// <param name="Path">Ruta del archivo en un M3U o PLS.</param>
/// <param name="MatchedBy">Cómo se emparejó: MBID, ISRC, RUTA, DATOS, APROX o MANO; vacío si falta.</param>
/// <param name="UserAdded">Agregada a mano: actualizar desde el enlace nunca la quita.</param>
/// <param name="PinInstance">Copia fijada para esta canción en esta playlist (D-147); si desaparece, vuelve la regla.</param>
public sealed record PlaylistItemEntity(long PlaylistId, int Position, string Title, string Artist, string Album = "", long DurationMs = 0, string Isrc = "",
    string MbRecording = "", string Path = "", string? MatchKey = null, string AlbumKey = "", string MatchedBy = "", long AddedAt = 0, bool UserAdded = false,
    long? PinInstance = null, long Id = 0)
{
    internal const string Columns = "playlistId, position, title, artist, album, durationMs, isrc, mbRecording, path, matchKey, albumKey, matchedBy, addedAt, userAdded, pinInstance, id";
    internal static PlaylistItemEntity Read(Row r) => new(r.Long(), r.Int(), r.Text(), r.Text(), r.Text(), r.Long(), r.Text(), r.Text(), r.Text(), r.TextOrNull(), r.Text(), r.Text(),
        r.Long(), r.Flag(), r.LongOrNull(), r.Long());
    internal object?[] Values() => [PlaylistId, Position, Title, Artist, Album, DurationMs, Isrc, MbRecording, Path, MatchKey, AlbumKey, MatchedBy, AddedAt, UserAdded, PinInstance, Id];
}

/// <summary>
/// Registro de «me gusta» y seguidos entre Nimbeat y Tidal (D-132): <see cref="Outbound"/> de Nimbeat a Tidal; si no, al revés. Un cambio
/// hacia Tidal queda <see cref="Pending"/> mientras no se pudo enviar y se reintenta.
/// </summary>
/// <param name="Kind">tracks, albums, artists o playlists (como en la API de Tidal).</param>
public sealed record TidalChangeEntity(long At, bool Outbound, string Kind, string Ref, string Title, bool On, bool Pending = false, string? Error = null, long Id = 0)
{
    internal const string Columns = "at, outbound, kind, ref, title, \"on\", pending, error, id";
    internal static TidalChangeEntity Read(Row r) => new(r.Long(), r.Flag(), r.Text(), r.Text(), r.Text(), r.Flag(), r.Flag(), r.TextOrNull(), r.Long());
    internal object?[] Values() => [At, Outbound, Kind, Ref, Title, On, Pending, Error, Id];
}

/// <summary>
/// Una canción del catálogo de Tidal agregada a una playlist de Nimbeat sin ser favorita (D-132): queda en la biblioteca mientras alguna
/// playlist la use. <see cref="Json"/>: sus datos, para armarla sin volver a pedirlos.
/// </summary>
public sealed record TidalPinEntity(long TrackId, string Json, long AddedAt)
{
    internal const string Columns = "trackId, json, addedAt";
    internal static TidalPinEntity Read(Row r) => new(r.Long(), r.Text(), r.Long());
    internal object?[] Values() => [TrackId, Json, AddedAt];
}

/// <summary>Canción (<c>TRACK</c>) o álbum (<c>ALBUM</c>) de Tidal agregado a la biblioteca sin me gusta (D-143).</summary>
public sealed record TidalKeptEntity(string Kind, long Ref, string Json, long AddedAt)
{
    internal const string Columns = "kind, ref, json, addedAt";
    internal static TidalKeptEntity Read(Row r) => new(r.Text(), r.Long(), r.Text(), r.Long());
    internal object?[] Values() => [Kind, Ref, Json, AddedAt];
}

/// <summary>De dónde salió la letra de una canción (D-133).</summary>
public static class LyricsSource
{
    public const string Embedded = "EMBEDDED", File = "FILE", Tidal = "TIDAL", LrcLib = "LRCLIB", User = "USER";
    /// <summary>El usuario la quitó y no se vuelve a buscar sola.</summary>
    public const string None = "NONE";
}

/// <summary>
/// La letra guardada de una canción (D-133), por la clave de la canción para que sobreviva a reorganizar la biblioteca; fuera de la
/// biblioteca, «tidal:id» o «uri:dirección».
/// </summary>
/// <param name="Text">LRC o texto plano.</param>
/// <param name="OffsetMs">Desfase elegido por el usuario (positivo = la letra va antes).</param>
public sealed record LyricsEntity(string Key, string Source, string Text, bool Synced, long OffsetMs, string? Ref, long UpdatedAt)
{
    internal const string Columns = "key, source, text, synced, offsetMs, ref, updatedAt";
    internal static LyricsEntity Read(Row r) => new(r.Text(), r.Text(), r.Text(), r.Flag(), r.Long(), r.TextOrNull(), r.Long());
    internal object?[] Values() => [Key, Source, Text, Synced, OffsetMs, Ref, UpdatedAt];
}

/// <summary>
/// Lo que el motor encontró al analizar una copia mientras sonaba (D-140): MQA y señales de un falso Hi-Res. Si el archivo cambia
/// (<see cref="Rev"/>), el análisis ya no vale.
/// </summary>
/// <param name="Mqa">Firmas MQA encontradas (0: no es MQA; 1: posible; 2 o más: MQA).</param>
/// <param name="Upsampled">Parece venir de 44,1/48 kHz llevado a más frecuencia.</param>
/// <param name="Lossy">Corte de frecuencia propio de un MP3 o AAC.</param>
/// <param name="Padded">24 bits con los de abajo siempre en cero.</param>
public sealed record AnalysisEntity(long InstanceId, string Rev, int Mqa, int MqaRate, bool MqaStudio, bool Upsampled, bool Lossy, bool Padded, int RealBits, int CutoffHz, long AnalyzedAt)
{
    internal const string Columns = "instanceId, rev, mqa, mqaRate, mqaStudio, upsampled, lossy, padded, realBits, cutoffHz, analyzedAt";
    internal static AnalysisEntity Read(Row r) => new(r.Long(), r.Text(), r.Int(), r.Int(), r.Flag(), r.Flag(), r.Flag(), r.Flag(), r.Int(), r.Int(), r.Long());
    internal object?[] Values() => [InstanceId, Rev, Mqa, MqaRate, MqaStudio, Upsampled, Lossy, Padded, RealBits, CutoffHz, AnalyzedAt];
}
