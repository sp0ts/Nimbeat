namespace Nimbeat.Data;

// Lo que devuelven las consultas de las pantallas: varias tablas juntas en una fila. Equivalen a las de LibraryDao.kt.

/// <summary>
/// Un álbum para las listas, con lo que se muestra en su tarjeta: la mejor calidad de sus copias, dónde están, cuántas canciones suenan
/// sin conexión y cuándo se agregó.
/// </summary>
/// <param name="InCloud">Solo la nube propia. Tidal va en <paramref name="InTidal"/>: es streaming, no se descarga.</param>
/// <param name="Kinds">Los tipos de fuente con copias, separados por coma.</param>
/// <param name="Sources">Los ids de esas fuentes, separados por coma.</param>
public sealed record AlbumRow(long Id, string Title, string Artist, int Year, string? ArtPath, int Tracks, int Rate, int Bits, bool Dsd, string? Formats, int Kbps,
    bool OnPc, bool InCloud, bool InTidal, string? Kinds, long AddedAt, int OfflineTracks, string? Sources, long DurationMs, string? Genre)
{
    internal static AlbumRow Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Int(), r.TextOrNull(), r.Int(), r.Int(), r.Int(), r.Flag(), r.TextOrNull(), r.Int(),
        r.Flag(), r.Flag(), r.Flag(), r.TextOrNull(), r.Long(), r.Int(), r.TextOrNull(), r.LongOrNull() ?? 0, r.TextOrNull());
}

/// <summary>Una canción para las listas, con la mejor calidad de sus copias y si se puede escuchar sin conexión.</summary>
/// <param name="Mqa">D-140: el análisis encontró MQA en alguna copia.</param>
/// <param name="Cloud">Tiene copia en una nube propia (se puede descargar; Tidal no).</param>
/// <param name="Offline">Alguna copia ya está descargada (D-144).</param>
/// <param name="ArtPath">La portada de su álbum.</param>
/// <param name="Sources">Los ids de las fuentes donde está, separados por coma.</param>
public sealed record SongRow(long Id, string Title, string Artist, string Album, long AlbumId, int Disc, int Number, int Year, long DurationMs, int Rate, int Bits, bool Dsd,
    string? Formats, int Kbps, bool Available, long AddedAt, bool Mqa, bool Cloud, bool Offline, bool TidalOnly,
    string Genre, string? ArtPath, string? Sources)
{
    internal static SongRow Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Text(), r.Long(), r.Int(), r.Int(), r.Int(), r.Long(), r.Int(), r.Int(), r.Flag(),
        r.TextOrNull(), r.Int(), r.Flag(), r.Long(), r.Flag(), r.Flag(), r.Flag(), r.Flag(), r.Text(), r.TextOrNull(), r.TextOrNull());
}

/// <summary>Un artista con su imagen (D-129): lo elegido a mano y lo encontrado en internet; los álbumes van aparte (<c>Covers</c>).</summary>
public sealed record ArtistRow(long Id, string Name, int Albums, int Tracks, string Key, string? UserPath, string? UserAlbumArt, string? WebPath)
{
    internal static ArtistRow Read(Row r) => new(r.Long(), r.Text(), r.Int(), r.Int(), r.Text(), r.TextOrNull(), r.TextOrNull(), r.TextOrNull());
}

/// <summary>Portada de un álbum de un artista, para la imagen de respaldo (último álbum o mosaico, D-129).</summary>
public sealed record ArtistCover(long ArtistId, string ArtPath);
/// <summary>Un artista al que se puede ir: su página y su nombre.</summary>
public sealed record ArtistRef(long Id, string Name);
/// <summary>Un álbum en el que está un artista.</summary>
public sealed record ArtistAlbum(long ArtistId, long AlbumId);
/// <summary>Lo necesario para buscar un artista en internet.</summary>
public sealed record ArtistToCheck(long Id, string Key, string Name);

public sealed record SourceRow(long Id, string Kind, string Name, string Root, long LastScanAt, string? LastError, int Files, string OrganizeBy, string CoverFrom,
    string? Label, string Account, int ColorIndex)
{
    internal static SourceRow Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Text(), r.Long(), r.TextOrNull(), r.Int(), r.Text(), r.Text(), r.TextOrNull(), r.Text(), r.Int());
}

/// <summary>Una playlist para la lista: cuántas canciones tiene, cuántas faltan emparejar y una portada.</summary>
public sealed record PlaylistRow(long Id, string Name, string Origin, int Items, int Unmatched, long UpdatedAt, string? ArtPath, string Description, string? ImagePath,
    long DurationMs, long RefreshedAt, int? RemoteTotal)
{
    internal static PlaylistRow Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Int(), r.Int(), r.Long(), r.TextOrNull(), r.Text(), r.TextOrNull(), r.Long(), r.Long(), (int?)r.LongOrNull());
}

/// <summary>Portadas de los álbumes de una playlist, en el orden en que aparecen (para el mosaico).</summary>
public sealed record PlaylistArt(long PlaylistId, string ArtPath);

/// <summary>Una canción de una playlist con la canción de la biblioteca que le corresponde ahora (<see cref="TrackId"/>, o null si falta).</summary>
public sealed record PlaylistItemRow(long Id, int Position, string Title, string Artist, string Album, long DurationMs, string MatchedBy, bool UserAdded, long? PinInstance, long? TrackId)
{
    internal static PlaylistItemRow Read(Row r) => new(r.Long(), r.Int(), r.Text(), r.Text(), r.Text(), r.Long(), r.Text(), r.Flag(), r.LongOrNull(), r.LongOrNull());
}

/// <summary>Una reproducción del historial con los datos de la canción y de la fuente que sonó. Sin canción, si ya no está.</summary>
public sealed record HistoryPlay(long PlayId, long PlayedAt, long? TrackId, string? Title, string? Artist, string? Album, long? AlbumId, string? ArtPath, long? DurationMs,
    long SourceId, string SourceKind)
{
    internal static HistoryPlay Read(Row r) => new(r.Long(), r.Long(), r.LongOrNull(), r.TextOrNull(), r.TextOrNull(), r.TextOrNull(), r.LongOrNull(), r.TextOrNull(), r.LongOrNull(), r.Long(), r.Text());
}

/// <summary>El archivo de una canción en este PC: la raíz de la fuente y la ruta dentro de ella.</summary>
public sealed record LocalCopy(long TrackId, string Root, string Path);
/// <summary>Cuándo sonó por última vez una canción.</summary>
public sealed record TrackPlay(long TrackId, long LastPlayed);
public sealed record AlbumPlay(long AlbumId, long LastPlayed);
public sealed record OfflineUsage(int Files, long Bytes);
/// <summary>Lo descargado de una calidad (D-148): vacío es el original.</summary>
public sealed record OfflineQualityUsage(string Quality, int Files, long Bytes);
public sealed record FolderCount(string Folder, int Files);
public sealed record SourceFolder(long SourceId, string Folder);
public sealed record FolderArt(long SourceId, string Folder, string ArtPath);
public sealed record TidalQualityRef(long SourceId, string Location, string Rev);
public sealed record LocationRev(string Location, string Rev);

/// <summary>Una copia por revisar si es MQA (D-145).</summary>
public sealed record MqaCandidate(long Id, string Uri, string Rev, long Size, int BitrateKbps, string Kind)
{
    internal static MqaCandidate Read(Row r) => new(r.Long(), r.Text(), r.Text(), r.Long(), r.Int(), r.Text());
}
