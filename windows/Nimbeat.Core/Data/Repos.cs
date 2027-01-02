namespace Nimbeat.Data;

// Las consultas de LibraryDao.kt (fuentes, copias, canciones, álbumes y artistas), repartidas por tema. Las demás, en ReposMore.cs.

/// <summary>Trozos de consulta que se repiten.</summary>
internal static class Sql
{
    /// <summary>En una fila mixta, los datos del archivo propio no se combinan con los anuncios del catálogo de Tidal.</summary>
    private const string CopyQuality = """
        COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.sampleRate END), MAX(i.sampleRate)),
        COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.bitDepth END), MAX(i.bitDepth)),
        MAX(i.format IN ('DSF', 'DFF')),
        COALESCE(GROUP_CONCAT(DISTINCT CASE WHEN s.kind != 'TIDAL' THEN i.format END), GROUP_CONCAT(DISTINCT i.format)),
        COALESCE(MAX(CASE WHEN s.kind != 'TIDAL' THEN i.bitrateKbps END), MAX(i.bitrateKbps))
        """;

    /// <summary>Las columnas de <see cref="AlbumRow"/>. Termina en el FROM: falta el WHERE y el GROUP BY.</summary>
    public const string Album = $"""
        SELECT a.id, a.title, a.artist, a.year, a.artPath, COUNT(DISTINCT t.id), {CopyQuality},
        MAX(s.kind = 'LOCAL'), MAX(s.kind NOT IN ('LOCAL', 'TIDAL')), MAX(s.kind = 'TIDAL'), GROUP_CONCAT(DISTINCT s.kind), MIN(i.scannedAt),
        COUNT(DISTINCT CASE WHEN s.kind = 'LOCAL' OR o.instanceId IS NOT NULL THEN t.id END),
        (SELECT GROUP_CONCAT(DISTINCT x.sourceId) FROM tracks y JOIN instances x ON x.trackId = y.id WHERE y.albumId = a.id),
        (SELECT SUM(d.durationMs) FROM tracks d WHERE d.albumId = a.id), (SELECT d.genre FROM tracks d WHERE d.albumId = a.id AND d.genre != '' LIMIT 1)
        FROM albums a JOIN tracks t ON t.albumId = a.id JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
        LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev
        """ + "\n";

    /// <summary>Las columnas de <see cref="SongRow"/>, también hasta el FROM.</summary>
    public const string Song = $"""
        SELECT t.id, t.title, t.artist, t.album, t.albumId, t.disc, t.number, t.year, t.durationMs, {CopyQuality},
        MAX(s.kind = 'LOCAL' OR o.instanceId IS NOT NULL), MIN(i.scannedAt), MAX(COALESCE(an.mqa, 0) >= 2), MAX(s.kind NOT IN ('LOCAL', 'TIDAL')),
        MAX(o.instanceId IS NOT NULL), MIN(s.kind = 'TIDAL'), t.genre, (SELECT al.artPath FROM albums al WHERE al.id = t.albumId),
        (SELECT GROUP_CONCAT(DISTINCT x.sourceId) FROM instances x WHERE x.trackId = t.id)
        FROM tracks t JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId
        LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev
        LEFT JOIN analysis an ON an.instanceId = i.id AND an.rev = i.rev
        """ + "\n";

    /// <summary>La copia está en la fuente <c>@src</c> (0: cualquiera; −1: lo propio, todo menos Tidal) o es del tipo <c>@kind</c>.</summary>
    public const string InSource = "(@src = 0 OR i.sourceId = @src OR (@src = -1 AND s.kind != 'TIDAL'))";
    public const string InKind = "(s.kind = @kind OR (@kind = 'OWN' AND s.kind != 'TIDAL'))";
    public const string TrackInSource = """
        (@src = 0 OR t.id IN (SELECT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.sourceId = @src OR (@src = -1 AND s.kind != 'TIDAL')))
        """;

    /// <summary>La imagen de un artista (D-129).</summary>
    public const string ArtistImage = "ar.key, im.userPath, ua.artPath, im.webPath";
    public const string ArtistImageJoin = "LEFT JOIN artist_images im ON im.key = ar.key LEFT JOIN albums ua ON ua.key = im.userAlbumKey";
    /// <summary>Una lista de números o de textos: <c>@ids</c> llega como JSON.</summary>
    public const string Ids = "(SELECT value FROM json_each(@ids))";
}

public sealed class SourceRepo(SqlSession db)
{
    private const string Table = "sources";
    public long Insert(SourceEntity s) => db.Insert(Table, SourceEntity.Columns, s.Values());
    public void Update(SourceEntity s) => db.Update(Table, SourceEntity.Columns, s.Values());
    public SourceEntity? Get(long id) => db.One($"SELECT {SourceEntity.Columns} FROM sources WHERE id = @id", SourceEntity.Read, ("id", id));
    public List<SourceEntity> All() => db.Query($"SELECT {SourceEntity.Columns} FROM sources ORDER BY id", SourceEntity.Read);
    public void Delete(long id) => db.Execute("DELETE FROM sources WHERE id = @id", ("id", id));
    public void SetOrganizeBy(long id, string organizeBy) => db.Execute("UPDATE sources SET organizeBy = @v WHERE id = @id", ("v", organizeBy), ("id", id));
    public void SetCoverFrom(long id, string coverFrom) => db.Execute("UPDATE sources SET coverFrom = @v WHERE id = @id", ("v", coverFrom), ("id", id));
    public void SetLabel(long id, string? label) => db.Execute("UPDATE sources SET label = @v WHERE id = @id", ("v", label), ("id", id));
    public void SetColor(long id, int colorIndex) => db.Execute("UPDATE sources SET colorIndex = @v WHERE id = @id", ("v", colorIndex), ("id", id));

    /// <summary>Cómo terminó de ponerse al día: cuándo, y qué le pasa ahora (<see cref="Scan.SourceTrouble"/>); null: nada.</summary>
    public void SetScanned(long id, long at, string? cursor) => db.Execute("UPDATE sources SET lastScanAt = @at, lastError = NULL, cursor = @cursor WHERE id = @id", ("at", at), ("cursor", cursor), ("id", id));
    public void SetError(long id, string? error) => db.Execute("UPDATE sources SET lastError = @v WHERE id = @id AND lastError IS NOT @v", ("v", error), ("id", id));

    /// <summary>Las fuentes con cuántos archivos tiene cada una.</summary>
    public List<SourceRow> Rows() => db.Query("""
        SELECT s.id, s.kind, s.name, s.root, s.lastScanAt, s.lastError, COUNT(i.id), s.organizeBy, s.coverFrom, s.label, s.account, s.colorIndex
        FROM sources s LEFT JOIN instances i ON i.sourceId = s.id GROUP BY s.id ORDER BY s.id
        """, SourceRow.Read);

    /// <summary>Cuántas canciones de la fuente tienen además una copia en otra que no falló: suenan desde ahí.</summary>
    public int CopiedElsewhere(long id) => (int)db.Number("""
        SELECT COUNT(DISTINCT i.trackId) FROM instances i WHERE i.sourceId = @id AND EXISTS (SELECT 1 FROM instances o
        JOIN sources s ON s.id = o.sourceId WHERE o.trackId = i.trackId AND o.sourceId != @id AND s.lastError IS NULL)
        """, ("id", id));
}

/// <summary>Las copias: un archivo de una fuente.</summary>
public sealed class InstanceRepo(SqlSession db)
{
    private const string Table = "instances", Select = $"SELECT {InstanceEntity.Columns} FROM instances ";

    public long Insert(InstanceEntity i) => db.Insert(Table, InstanceEntity.Columns, i.Values());
    public void Update(InstanceEntity i) => db.Update(Table, InstanceEntity.Columns, i.Values());
    public void SetTrack(long id, long track) => db.Execute("UPDATE instances SET trackId = @v WHERE id = @id", ("v", track), ("id", id));
    /// <summary>Lo que hay guardado de una fuente, para comparar con su lista y leer solo lo nuevo.</summary>
    public List<KnownFile> Known(long sourceId) => db.Query("SELECT id, location, folder, rev FROM instances WHERE sourceId = @src", r => new KnownFile(r.Long(), r.Text(), r.Text(), r.Text()), ("src", sourceId));
    /// <summary>La copia está ahora en otro lugar de su fuente. Sin revisión: falta volver a leerla.</summary>
    public void Move(long id, string location, string uri, string path, string folder) =>
        db.Execute("UPDATE instances SET location = @location, uri = @uri, path = @path, folder = @folder, rev = '' WHERE id = @id", ("location", location), ("uri", uri), ("path", path), ("folder", folder), ("id", id));
    /// <summary>La carpeta de la fuente cambió: la ruta completa de cada archivo también.</summary>
    public void SetUris(long sourceId, string root) => db.Execute("UPDATE instances SET uri = @root || REPLACE(path, '/', @slash) WHERE sourceId = @src",
        ("root", root), ("slash", Path.DirectorySeparatorChar.ToString()), ("src", sourceId));
    /// <summary>Todo lo de una fuente pasa a otra que la contiene, bajo la carpeta <paramref name="prefix"/> («Rock/»), con su historial.</summary>
    public void Absorb(long from, long to, string prefix)
    {
        db.Execute("UPDATE plays SET sourceId = @to, location = @prefix || location WHERE sourceId = @from", ("to", to), ("prefix", prefix), ("from", from));
        db.Execute("UPDATE instances SET sourceId = @to, location = @prefix || location, path = @prefix || path, folder = RTRIM(@prefix || folder, '/') WHERE sourceId = @from", ("to", to), ("prefix", prefix), ("from", from));
    }
    public InstanceEntity? At(long sourceId, string location) => db.One(Select + "WHERE sourceId = @src AND location = @location", InstanceEntity.Read, ("src", sourceId), ("location", location));
    public List<InstanceEntity> OfFolder(long sourceId, string folder) => db.Query(Select + "WHERE sourceId = @src AND folder = @folder", InstanceEntity.Read, ("src", sourceId), ("folder", folder));
    public List<InstanceEntity> OfSource(long sourceId) => db.Query(Select + "WHERE sourceId = @src", InstanceEntity.Read, ("src", sourceId));
    public List<InstanceEntity> OfTrack(long trackId) => db.Query(Select + "WHERE trackId = @id", InstanceEntity.Read, ("id", trackId));
    /// <summary>Las copias de varias canciones, para elegir cuál suena.</summary>
    public List<InstanceEntity> OfTracks(IEnumerable<long> trackIds) => db.Query(Select + $"WHERE trackId IN {Sql.Ids}", InstanceEntity.Read, ("ids", trackIds));
    public InstanceEntity? Get(long id) => db.One(Select + "WHERE id = @id", InstanceEntity.Read, ("id", id));
    /// <summary>Solo con la lista completa de la fuente: una incompleta nunca borra.</summary>
    public void Delete(long sourceId, IEnumerable<string> locations) =>
        db.Execute($"DELETE FROM instances WHERE sourceId = @src AND location IN {Sql.Ids}", ("src", sourceId), ("ids", locations));

    /// <summary>Un archivo de la fuente con carpeta de artista y álbum, para el ejemplo de «Organizar por».</summary>
    public InstanceEntity? Sample(long sourceId) =>
        db.One(Select + "WHERE sourceId = @src ORDER BY (LENGTH(path) - LENGTH(REPLACE(path, '/', ''))) >= 2 DESC, path LIMIT 1", InstanceEntity.Read, ("src", sourceId));

    /// <summary>Copias cuyo archivo se llama <paramref name="name"/> (sin importar mayúsculas): para emparejar rutas de un M3U.</summary>
    public List<InstanceEntity> ByFileName(string name) => db.Query(Select + @"WHERE trackId IS NOT NULL AND (path = @name COLLATE NOCASE OR path LIKE @pattern ESCAPE '\')", InstanceEntity.Read,
        ("name", name), ("pattern", "%/" + name.Replace(@"\", @"\\").Replace("%", @"\%").Replace("_", @"\_")));

    /// <summary>La canción de una copia, o null si no está.</summary>
    public long? TrackAt(long sourceId, string location) => db.NumberOrNull("SELECT trackId FROM instances WHERE sourceId = @src AND location = @location", ("src", sourceId), ("location", location));

    /// <summary>Qué álbumes (por su clave) de cada carpeta ya tienen portada, y qué carpetas tienen alguno sin ella.</summary>
    public List<(string Folder, string Key)> AlbumsWithArt(long sourceId) => db.Query("""
        SELECT DISTINCT i.folder, a.key FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId WHERE i.sourceId = @src AND a.artPath IS NOT NULL
        """, r => (r.Text(), r.Text()), ("src", sourceId));
    public List<string> FoldersWithoutArt(long sourceId) => db.Query("""
        SELECT DISTINCT i.folder FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId WHERE i.sourceId = @src AND a.artPath IS NULL
        """, r => r.Text(), ("src", sourceId));

    public bool FolderHasArt(long sourceId, string folder) => db.Number("""
        SELECT EXISTS(SELECT 1 FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId WHERE i.sourceId = @src AND i.folder = @folder AND a.artPath IS NOT NULL)
        """, ("src", sourceId), ("folder", folder)) != 0;

    // ------------------------------------------------------------------ carpetas

    public List<FolderCount> Folders(long sourceId) => db.Query("SELECT folder, COUNT(*) FROM instances WHERE sourceId = @src GROUP BY folder ORDER BY folder COLLATE NOCASE",
        r => new FolderCount(r.Text(), r.Int()), ("src", sourceId));

    // ------------------------------------------------------------------ reagrupar sin escanear (D-122)

    public void Detach(IEnumerable<long> sourceIds) => db.Execute($"UPDATE instances SET trackId = NULL WHERE sourceId IN {Sql.Ids}", ("ids", sourceIds));
    public List<SourceFolder> FoldersOf(IEnumerable<long> sourceIds) => db.Query($"SELECT DISTINCT sourceId, folder FROM instances WHERE sourceId IN {Sql.Ids}",
        r => new SourceFolder(r.Long(), r.Text()), ("ids", sourceIds));
    public List<FolderArt> ArtOf(IEnumerable<long> sourceIds) => db.Query($"""
        SELECT DISTINCT i.sourceId, i.folder, a.artPath FROM instances i JOIN tracks t ON t.id = i.trackId JOIN albums a ON a.id = t.albumId
        WHERE a.artPath IS NOT NULL AND i.sourceId IN {Sql.Ids}
        """, r => new FolderArt(r.Long(), r.Text(), r.Text()), ("ids", sourceIds));
    public List<long> AlbumsOfFolder(long sourceId, string folder) => db.Query("SELECT DISTINCT t.albumId FROM instances i JOIN tracks t ON t.id = i.trackId WHERE i.sourceId = @src AND i.folder = @folder",
        r => r.Long(), ("src", sourceId), ("folder", folder));
}

/// <summary>Las canciones. <c>source</c> es siempre el id de una fuente, 0 para todas o <see cref="SourceKind.OwnSources"/> para lo propio.</summary>
public sealed class TrackRepo(SqlSession db)
{
    private const string Table = "tracks", Select = $"SELECT {TrackEntity.Columns} FROM tracks ";
    private const string InOrder = "ORDER BY t.artist COLLATE NOCASE, t.album COLLATE NOCASE, t.disc, t.number LIMIT 300";

    public long Insert(TrackEntity t) => db.Insert(Table, TrackEntity.Columns, t.Values());
    public void Update(TrackEntity t) => db.Update(Table, TrackEntity.Columns, t.Values());
    public TrackEntity? Get(long id) => db.One(Select + "WHERE id = @id", TrackEntity.Read, ("id", id));
    public List<TrackEntity> Get(IEnumerable<long> ids) => db.Query(Select + $"WHERE id IN {Sql.Ids}", TrackEntity.Read, ("ids", ids));
    public List<TrackEntity> ByMbid(string mbid) => db.Query(Select + "WHERE mbRecording = @v", TrackEntity.Read, ("v", mbid));
    public List<TrackEntity> ByIsrc(string isrc) => db.Query(Select + "WHERE isrc = @v", TrackEntity.Read, ("v", isrc));
    public List<TrackEntity> ByKey(string matchKey) => db.Query(Select + "WHERE matchKey = @v", TrackEntity.Read, ("v", matchKey));
    public string? MatchKey(long id) => db.Text("SELECT matchKey FROM tracks WHERE id = @id", ("id", id));
    /// <summary>Lo que quedó sin copias tras un escaneo. Primero canciones, después álbumes y artistas.</summary>
    public void DeleteOrphans()
    {
        db.Execute("DELETE FROM tracks WHERE id NOT IN (SELECT trackId FROM instances WHERE trackId IS NOT NULL)");
        db.Execute("DELETE FROM albums WHERE id NOT IN (SELECT albumId FROM tracks)");
        db.Execute("DELETE FROM artists WHERE id NOT IN (SELECT artistId FROM track_artists)");
    }

    public List<TrackEntity> All() => db.Query(Select + "ORDER BY title COLLATE NOCASE", TrackEntity.Read);
    public List<TrackEntity> OfAlbum(long albumId) => db.Query(Select + "WHERE albumId = @id ORDER BY disc, number, title COLLATE NOCASE", TrackEntity.Read, ("id", albumId));
    public List<TrackEntity> OfFolder(long sourceId, string folder) => db.Query($"""
        SELECT {TrackEntity.OfT} FROM tracks t JOIN instances i ON i.trackId = t.id WHERE i.sourceId = @src AND i.folder = @folder GROUP BY t.id ORDER BY MIN(i.path) COLLATE NOCASE
        """, TrackEntity.Read, ("src", sourceId), ("folder", folder));
    /// <summary>Canciones del artista que no están en sus álbumes («Aparece en», con «Artistas: de cada canción»).</summary>
    public List<TrackEntity> OfGuest(long artistId) => db.Query($"""
        SELECT {TrackEntity.OfT} FROM tracks t JOIN track_artists r ON r.trackId = t.id WHERE r.artistId = @id AND r.role = 0 ORDER BY t.album COLLATE NOCASE, t.disc, t.number
        """, TrackEntity.Read, ("id", artistId));

    public List<SongRow> Songs(long source) => db.Query(Sql.Song + $"WHERE {Sql.InSource} GROUP BY t.id ORDER BY t.title COLLATE NOCASE", SongRow.Read, ("src", source));
    public List<SongRow> AlbumSongs(long albumId) => db.Query(Sql.Song + "WHERE t.albumId = @id GROUP BY t.id ORDER BY t.disc, t.number, t.title COLLATE NOCASE", SongRow.Read, ("id", albumId));
    /// <summary>Las filas de unas canciones sueltas. No vienen en el orden pedido.</summary>
    public List<SongRow> Songs(IEnumerable<long> ids) => db.Query(Sql.Song + $"WHERE t.id IN {Sql.Ids} GROUP BY t.id", SongRow.Read, ("ids", ids));

    // ------------------------------------------------------------------ buscar

    /// <summary>Por palabras, sin tildes ni mayúsculas. <paramref name="kind"/>: solo en un tipo de fuente o en lo propio (<see cref="SourceKind.OwnKind"/>).</summary>
    public List<TrackEntity> Search(string text, string? kind = null)
    {
        var query = Library.Names.FtsQuery(text);
        if (query.Length == 0) return [];
        return kind == null
            ? db.Query($"SELECT {TrackEntity.OfT} FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH @q {InOrder}", TrackEntity.Read, ("q", query))
            : db.Query($"""
                SELECT {TrackEntity.OfT} FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH @q
                AND EXISTS (SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = t.id AND {Sql.InKind}) {InOrder}
                """, TrackEntity.Read, ("q", query), ("kind", kind));
    }

    /// <summary>Canciones por palabras del título y el artista, para el emparejamiento aproximado. <paramref name="query"/> ya va en la forma de FTS.</summary>
    public List<TrackEntity> Matching(string query) =>
        db.Query($"SELECT {TrackEntity.OfT} FROM tracks t JOIN tracks_fts f ON f.rowid = t.id WHERE tracks_fts MATCH @q LIMIT 40", TrackEntity.Read, ("q", query));

    // ------------------------------------------------------------------ cuántas

    public int Count() => (int)db.Number("SELECT COUNT(*) FROM tracks");
    public int Count(long source) => (int)db.Number($"SELECT COUNT(DISTINCT i.trackId) FROM instances i JOIN sources s ON s.id = i.sourceId WHERE {Sql.InSource}", ("src", source));
    /// <summary>Canciones con más de una copia; se cuenta una vez cada una.</summary>
    public int Duplicates() => (int)db.Number("SELECT COUNT(*) FROM (SELECT trackId FROM instances WHERE trackId IS NOT NULL GROUP BY trackId HAVING COUNT(*) > 1)");
    /// <summary>Canciones que están en más de una fuente.</summary>
    public int InSeveralSources() => (int)db.Number("SELECT COUNT(*) FROM (SELECT trackId FROM instances WHERE trackId IS NOT NULL GROUP BY trackId HAVING COUNT(DISTINCT sourceId) > 1)");
    /// <summary>Las canciones de Tidal que además tienen una copia propia.</summary>
    public List<long> TidalAlsoOwn() => db.Query("""
        SELECT DISTINCT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId WHERE s.kind = 'TIDAL' AND i.trackId IS NOT NULL
        AND EXISTS (SELECT 1 FROM instances o JOIN sources os ON os.id = o.sourceId WHERE o.trackId = i.trackId AND os.kind != 'TIDAL')
        """, r => r.Long());
    /// <summary>Hay música propia que suena sin conexión: en el PC o descargada.</summary>
    public bool HasOwnOffline() => db.Number("""
        SELECT EXISTS(SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId LEFT JOIN offline o ON o.instanceId = i.id AND o.rev = i.rev
        WHERE s.kind = 'LOCAL' OR (s.kind != 'TIDAL' AND o.instanceId IS NOT NULL))
        """) != 0;
}

public sealed class AlbumRepo(SqlSession db)
{
    private const string Select = $"SELECT {AlbumEntity.Columns} FROM albums ", InOrder = "ORDER BY a.artist COLLATE NOCASE, a.year, a.title COLLATE NOCASE";
    private const string Found = "(a.key LIKE @pattern OR a.artist LIKE @pattern)";

    /// <summary>−1 si ya hay uno con esa clave.</summary>
    public long Insert(AlbumEntity a) => db.Insert("albums", AlbumEntity.Columns, a.Values(), or: "IGNORE");
    public AlbumEntity? ByKey(string key) => db.One(Select + "WHERE key = @v", AlbumEntity.Read, ("v", key));
    public AlbumEntity? Get(long id) => db.One(Select + "WHERE id = @id", AlbumEntity.Read, ("id", id));
    public void SetArt(long id, string path) => db.Execute("UPDATE albums SET artPath = @v WHERE id = @id", ("v", path), ("id", id));
    public void SetYear(long id, int year) => db.Execute("UPDATE albums SET year = @v WHERE id = @id AND year = 0", ("v", year), ("id", id));
    public string? Art(long id) => db.Text("SELECT artPath FROM albums WHERE id = @id", ("id", id));
    /// <summary>Las portadas en uso: las demás se pueden borrar del disco.</summary>
    public List<string> ArtPaths() => db.Query("SELECT artPath FROM albums WHERE artPath IS NOT NULL", r => r.Text());

    public List<AlbumRow> Rows(long source) => db.Query(Sql.Album + $"WHERE {Sql.InSource} GROUP BY a.id {InOrder}", AlbumRow.Read, ("src", source));
    public List<AlbumRow> Rows(IEnumerable<long> ids) => db.Query(Sql.Album + $"WHERE a.id IN {Sql.Ids} GROUP BY a.id", AlbumRow.Read, ("ids", ids));
    /// <summary>Álbumes del artista (como artista del álbum).</summary>
    public List<AlbumRow> By(long artistId) => db.Query(Sql.Album + """
        WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = @id AND r.role = 1)
        GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE
        """, AlbumRow.Read, ("id", artistId));
    /// <summary>Álbumes en los que aparece como invitado (artista de alguna canción, no del álbum).</summary>
    public List<AlbumRow> AppearsOn(long artistId) => db.Query(Sql.Album + """
        WHERE a.id IN (SELECT t2.albumId FROM tracks t2 JOIN track_artists r ON r.trackId = t2.id WHERE r.artistId = @id AND r.role = 0)
          AND a.id NOT IN (SELECT t3.albumId FROM tracks t3 JOIN track_artists r3 ON r3.trackId = t3.id WHERE r3.artistId = @id AND r3.role = 1)
        GROUP BY a.id ORDER BY a.year, a.title COLLATE NOCASE
        """, AlbumRow.Read, ("id", artistId));

    /// <summary>Con <paramref name="kind"/>, solo los que tienen copias de ese tipo de fuente. La fila describe todas sus copias.</summary>
    public List<AlbumRow> Search(string text, string? kind = null) => kind == null
        ? db.Query(Sql.Album + $"WHERE {Found} GROUP BY a.id ORDER BY a.title COLLATE NOCASE LIMIT 30", AlbumRow.Read, ("pattern", Library.Names.LikePattern(text)))
        : db.Query(Sql.Album + $"WHERE {Found} GROUP BY a.id HAVING MAX({Sql.InKind}) ORDER BY a.title COLLATE NOCASE LIMIT 30", AlbumRow.Read,
            ("pattern", Library.Names.LikePattern(text)), ("kind", kind));

    /// <summary>El primer artista de un álbum: con varios («A; B», D-257) el texto del álbum no es el nombre de ninguno.</summary>
    public ArtistRef? Artist(long albumId) => db.One("""
        SELECT ar.id, ar.name FROM track_artists r JOIN artists ar ON ar.id = r.artistId JOIN tracks t ON t.id = r.trackId
        WHERE t.albumId = @id AND r.role = 1 ORDER BY r.position LIMIT 1
        """, r => new ArtistRef(r.Long(), r.Text()), ("id", albumId));

    /// <summary>Canciones del álbum con copia en la nube (las que tiene sentido descargar); Tidal, solo con sesión (D-148).</summary>
    public List<long> CloudTracks(long albumId, bool tidal) => db.Query("""
        SELECT DISTINCT i.trackId FROM instances i JOIN sources s ON s.id = i.sourceId JOIN tracks t ON t.id = i.trackId
        WHERE t.albumId = @id AND s.kind != 'LOCAL' AND (s.kind != 'TIDAL' OR @tidal)
        """, r => r.Long(), ("id", albumId), ("tidal", tidal));
}

public sealed class ArtistRepo(SqlSession db)
{
    private const string Rows = $"""
        SELECT ar.id, ar.name, COUNT(DISTINCT t.albumId), COUNT(DISTINCT t.id) AS songs, {Sql.ArtistImage}
        FROM artists ar JOIN track_artists r ON r.artistId = ar.id JOIN tracks t ON t.id = r.trackId {Sql.ArtistImageJoin}
        """ + "\n";

    /// <summary>−1 si ya hay uno con esa clave.</summary>
    public long Insert(ArtistEntity a) => db.Insert("artists", ArtistEntity.Columns, a.Values(), or: "IGNORE");
    public long? Id(string key) => db.NumberOrNull("SELECT id FROM artists WHERE key = @v", ("v", key));
    public void Unlink(long trackId) => db.Execute("DELETE FROM track_artists WHERE trackId = @id", ("id", trackId));
    public void Link(TrackArtistEntity r) => db.Insert("track_artists", TrackArtistEntity.Columns, r.Values(), or: "IGNORE");

    /// <summary>Artistas del álbum (o todos, con invitados: <paramref name="guests"/>) con canciones en esa fuente.</summary>
    public List<ArtistRow> In(long source, bool guests) => db.Query(Rows + $"WHERE (r.role = 1 OR @all) AND {Sql.TrackInSource} GROUP BY ar.id ORDER BY ar.name COLLATE NOCASE", ArtistRow.Read,
        ("all", guests), ("src", source));
    /// <summary>Qué artista tiene canciones en qué álbum, con las mismas reglas que <see cref="In"/> (para filtrar artistas).</summary>
    public List<ArtistAlbum> Albums(long source, bool guests) => db.Query($"""
        SELECT DISTINCT r.artistId, t.albumId FROM track_artists r JOIN tracks t ON t.id = r.trackId WHERE (r.role = 1 OR @all) AND {Sql.TrackInSource}
        """, r => new ArtistAlbum(r.Long(), r.Long()), ("all", guests), ("src", source));
    /// <summary>Un artista con su imagen, para su página. No cuenta álbumes ni canciones.</summary>
    public ArtistRow? Get(long id) => db.One($"SELECT ar.id, ar.name, 0, 0, {Sql.ArtistImage} FROM artists ar {Sql.ArtistImageJoin} WHERE ar.id = @id", ArtistRow.Read, ("id", id));
    /// <summary>El artista principal de una canción, para «Ir al artista» y para buscar su foto.</summary>
    public ArtistRef? Main(long trackId) => db.One("""
        SELECT ar.id, ar.name FROM track_artists r JOIN artists ar ON ar.id = r.artistId WHERE r.trackId = @id ORDER BY r.role, r.position LIMIT 1
        """, r => new ArtistRef(r.Long(), r.Text()), ("id", trackId));
    public string? MainKey(long trackId) => db.Text("SELECT ar.key FROM track_artists r JOIN artists ar ON ar.id = r.artistId WHERE r.trackId = @id ORDER BY r.role, r.position LIMIT 1", ("id", trackId));

    public List<ArtistRow> Search(string text, string? kind = null) => kind == null
        ? db.Query(Rows + "WHERE ar.key LIKE @pattern GROUP BY ar.id ORDER BY songs DESC LIMIT 12", ArtistRow.Read, ("pattern", Library.Names.LikePattern(text)))
        : db.Query(Rows + $"""
            WHERE ar.key LIKE @pattern AND EXISTS (SELECT 1 FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = t.id AND {Sql.InKind})
            GROUP BY ar.id ORDER BY songs DESC LIMIT 12
            """, ArtistRow.Read, ("pattern", Library.Names.LikePattern(text)), ("kind", kind));

    // ------------------------------------------------------------------ imágenes (D-129)

    /// <summary>Portadas de los álbumes de cada artista: primero donde es artista del álbum, del más nuevo al más viejo.</summary>
    public List<ArtistCover> Covers() => db.Query("""
        SELECT r.artistId, a.artPath FROM track_artists r JOIN tracks t ON t.id = r.trackId JOIN albums a ON a.id = t.albumId WHERE a.artPath IS NOT NULL
        GROUP BY r.artistId, a.id ORDER BY r.artistId, MAX(r.role) DESC, a.year DESC, a.id DESC
        """, r => new ArtistCover(r.Long(), r.Text()));
    public ArtistImageEntity? Image(string key) => db.One($"SELECT {ArtistImageEntity.Columns} FROM artist_images WHERE key = @v", ArtistImageEntity.Read, ("v", key));
    public void PutImage(ArtistImageEntity e) => db.Insert("artist_images", ArtistImageEntity.Columns, e.Values(), or: "REPLACE");
    /// <summary>Las imágenes en uso: las demás se pueden borrar del disco.</summary>
    public List<string> ImagePaths() => db.Query("SELECT userPath FROM artist_images WHERE userPath IS NOT NULL UNION SELECT webPath FROM artist_images WHERE webPath IS NOT NULL", r => r.Text());
    public void ResetWeb() => db.Execute("UPDATE artist_images SET checkedAt = 0, webPath = NULL, mbid = NULL");
    public int WebFound() => (int)db.Number("SELECT COUNT(*) FROM artist_images WHERE webPath IS NOT NULL");
    /// <summary>Artistas del álbum sin buscar en internet y sin imagen elegida a mano.</summary>
    public List<ArtistToCheck> ToCheck() => db.Query("""
        SELECT DISTINCT ar.id, ar.key, ar.name FROM artists ar JOIN track_artists r ON r.artistId = ar.id AND r.role = 1 LEFT JOIN artist_images im ON im.key = ar.key
        WHERE im.key IS NULL OR (im.checkedAt = 0 AND im.userPath IS NULL AND im.userAlbumKey IS NULL) ORDER BY ar.name COLLATE NOCASE
        """, r => new ArtistToCheck(r.Long(), r.Text(), r.Text()));
    /// <summary>Títulos de canciones del artista, para verificar que el de internet es el mismo.</summary>
    public List<string> Titles(long artistId, int limit) => db.Query("SELECT DISTINCT t.title FROM tracks t JOIN track_artists r ON r.trackId = t.id WHERE r.artistId = @id LIMIT @n",
        r => r.Text(), ("id", artistId), ("n", limit));
    /// <summary>Ids de grabación de MusicBrainz de sus canciones (de las etiquetas): dan el artista exacto.</summary>
    public List<string> Recordings(long artistId, int limit) => db.Query("""
        SELECT DISTINCT t.mbRecording FROM tracks t JOIN track_artists r ON r.trackId = t.id WHERE r.artistId = @id AND t.mbRecording != '' LIMIT @n
        """, r => r.Text(), ("id", artistId), ("n", limit));
}
