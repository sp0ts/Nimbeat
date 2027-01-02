namespace Nimbeat.Data;

// El resto de las consultas de LibraryDao.kt: Me gusta, historial, descargas, playlists, Tidal, letras y análisis.

/// <summary>Me gusta (D-127), por la clave de la canción: sobrevive a reagrupar y vale para todas sus copias.</summary>
public sealed class LikeRepo(SqlSession db)
{
    public bool IsLiked(long trackId) => db.Number("SELECT EXISTS(SELECT 1 FROM likes l JOIN tracks t ON t.matchKey = l.matchKey WHERE t.id = @id)", ("id", trackId)) != 0;
    public bool IsLiked(string matchKey) => db.Number("SELECT EXISTS(SELECT 1 FROM likes WHERE matchKey = @v)", ("v", matchKey)) != 0;
    public void Like(long trackId, long at) => db.Execute("INSERT OR REPLACE INTO likes (matchKey, likedAt) SELECT matchKey, @at FROM tracks WHERE id = @id", ("at", at), ("id", trackId));
    public void Unlike(long trackId) => db.Execute("DELETE FROM likes WHERE matchKey = (SELECT matchKey FROM tracks WHERE id = @id)", ("id", trackId));
    public int Count() => (int)db.Number("SELECT COUNT(*) FROM likes");
    /// <summary>Las canciones de la biblioteca con Me gusta, para encender los corazones de una lista.</summary>
    public List<long> Tracks() => db.Query("SELECT t.id FROM likes l JOIN tracks t ON t.matchKey = l.matchKey", r => r.Long());
    /// <summary>La más reciente primero; una por canción aunque esté repetida.</summary>
    public List<SongRow> Songs(long source) => db.Query(Sql.Song + "JOIN likes l ON l.matchKey = t.matchKey WHERE (@src = 0 OR i.sourceId = @src) GROUP BY t.matchKey ORDER BY MAX(l.likedAt) DESC",
        SongRow.Read, ("src", source));
}

/// <summary>El historial de escucha: solo queda en este PC (D-174).</summary>
public sealed class HistoryRepo(SqlSession db)
{
    public void Add(PlayEntity p) => db.Insert("plays", PlayEntity.Columns, p.Values());
    public List<PlayEntity> OfSource(long sourceId) => db.Query("SELECT sourceId, location, playedAt, id FROM plays WHERE sourceId = @src", r => new PlayEntity(r.Long(), r.Text(), r.Long(), r.Long()), ("src", sourceId));
    /// <summary>Un archivo cambió de lugar: su historial va con él.</summary>
    public void Move(long sourceId, string from, string to) => db.Execute("UPDATE plays SET location = @to WHERE sourceId = @src AND location = @from", ("to", to), ("src", sourceId), ("from", from));
    public int CountSince(long since) => (int)db.Number("SELECT COUNT(*) FROM plays WHERE playedAt >= @since", ("since", since));
    /// <summary>Una fila por reproducción, de la más reciente a la más vieja.</summary>
    public List<HistoryPlay> Page(int limit, int offset) => db.Query("""
        SELECT p.id, p.playedAt, t.id, t.title, t.artist, t.album, t.albumId, a.artPath, t.durationMs, s.id, s.kind
        FROM plays p JOIN sources s ON s.id = p.sourceId LEFT JOIN instances i ON i.sourceId = p.sourceId AND i.location = p.location
        LEFT JOIN tracks t ON t.id = i.trackId LEFT JOIN albums a ON a.id = t.albumId ORDER BY p.playedAt DESC, p.id DESC LIMIT @n OFFSET @from
        """, HistoryPlay.Read, ("n", limit), ("from", offset));
    /// <summary>Álbumes escuchados, del más reciente al más antiguo.</summary>
    public List<AlbumPlay> RecentAlbums(int limit) => db.Query("""
        SELECT t.albumId, MAX(p.playedAt) AS lastPlayed FROM plays p JOIN instances i ON i.sourceId = p.sourceId AND i.location = p.location JOIN tracks t ON t.id = i.trackId
        GROUP BY t.albumId ORDER BY lastPlayed DESC LIMIT @n
        """, r => new AlbumPlay(r.Long(), r.Long()), ("n", limit));
    /// <summary>La última vez de cada canción que sonó.</summary>
    public List<TrackPlay> LastPlayed() => db.Query("""
        SELECT i.trackId, MAX(p.playedAt) FROM plays p JOIN instances i ON i.sourceId = p.sourceId AND i.location = p.location WHERE i.trackId IS NOT NULL GROUP BY i.trackId
        """, r => new TrackPlay(r.Long(), r.Long()));
    public void DeleteBefore(long before) => db.Execute("DELETE FROM plays WHERE playedAt < @before", ("before", before));
    public void Clear() => db.Execute("DELETE FROM plays");
}

/// <summary>Descargas para escuchar sin conexión (D-47).</summary>
public sealed class OfflineRepo(SqlSession db)
{
    private const string Select = $"SELECT {OfflineEntity.Columns} FROM offline ";
    public void Put(OfflineEntity o) => db.Insert("offline", OfflineEntity.Columns, o.Values(), or: "REPLACE");
    public void Delete(long instanceId) => db.Execute("DELETE FROM offline WHERE instanceId = @id", ("id", instanceId));
    public OfflineEntity? Get(long instanceId) => db.One(Select + "WHERE instanceId = @id", OfflineEntity.Read, ("id", instanceId));
    public List<OfflineEntity> Get(IEnumerable<long> instanceIds) => db.Query(Select + $"WHERE instanceId IN {Sql.Ids}", OfflineEntity.Read, ("ids", instanceIds));
    public List<OfflineEntity> All() => db.Query(Select, OfflineEntity.Read);
    public List<OfflineEntity> OfKind(string kind) => db.Query($"SELECT {OfflineEntity.OfO} FROM offline o JOIN instances i ON i.id = o.instanceId JOIN sources s ON s.id = i.sourceId WHERE s.kind = @kind",
        OfflineEntity.Read, ("kind", kind));
    public List<string> Paths() => db.Query("SELECT path FROM offline", r => r.Text());
    public void SetChecked(long instanceId, long at) => db.Execute("UPDATE offline SET checkedAt = @at WHERE instanceId = @id", ("at", at), ("id", instanceId));
    /// <summary>Canciones con al menos una copia descargada vigente.</summary>
    public List<long> Tracks() => db.Query("SELECT DISTINCT i.trackId FROM offline o JOIN instances i ON i.id = o.instanceId WHERE o.rev = i.rev AND i.trackId IS NOT NULL", r => r.Long());
    public OfflineUsage Usage() => db.One("SELECT COUNT(*), COALESCE(SUM(size), 0) FROM offline", r => new OfflineUsage(r.Int(), r.Long()))!;
    public List<OfflineQualityUsage> ByQuality() => db.Query("SELECT quality, COUNT(*), COALESCE(SUM(size), 0) FROM offline GROUP BY quality", r => new OfflineQualityUsage(r.Text(), r.Int(), r.Long()));
}

public sealed class PlaylistRepo(SqlSession db)
{
    private const string Select = $"SELECT {PlaylistEntity.Columns} FROM playlists ", SelectItem = $"SELECT {PlaylistItemEntity.Columns} FROM playlist_items ";
    /// <summary>La canción de la biblioteca que le corresponde a <c>it</c>: la de su mismo álbum, si la hay.</summary>
    private const string TrackOfItem = """
        COALESCE((SELECT t2.id FROM tracks t2 JOIN albums a2 ON a2.id = t2.albumId WHERE t2.matchKey = it.matchKey AND a2.key = it.albumKey LIMIT 1),
                 (SELECT MIN(t3.id) FROM tracks t3 WHERE t3.matchKey = it.matchKey))
        """;

    public long Insert(PlaylistEntity p) => db.Insert("playlists", PlaylistEntity.Columns, p.Values());
    public void Update(PlaylistEntity p) => db.Update("playlists", PlaylistEntity.Columns, p.Values());
    public PlaylistEntity? Get(long id) => db.One(Select + "WHERE id = @id", PlaylistEntity.Read, ("id", id));
    public PlaylistEntity? ByOrigin(string origin, string originRef) => db.One(Select + "WHERE origin = @origin AND originRef = @ref LIMIT 1", PlaylistEntity.Read, ("origin", origin), ("ref", originRef));
    public List<PlaylistEntity> ByOrigin(string origin) => db.Query(Select + "WHERE origin = @origin", PlaylistEntity.Read, ("origin", origin));
    public void Rename(long id, string name, long at) => db.Execute("UPDATE playlists SET name = @name, updatedAt = @at WHERE id = @id", ("name", name), ("at", at), ("id", id));
    public void Touch(long id, long at) => db.Execute("UPDATE playlists SET updatedAt = @at WHERE id = @id", ("at", at), ("id", id));
    public void Delete(long id) => db.Execute("DELETE FROM playlists WHERE id = @id", ("id", id));
    public void SetCopyRule(long id, string rule, string order) => db.Execute("UPDATE playlists SET copyRule = @rule, copyOrder = @order WHERE id = @id", ("rule", rule), ("order", order), ("id", id));
    public void SetDownloadQuality(long id, string quality) => db.Execute("UPDATE playlists SET downloadQuality = @v WHERE id = @id", ("v", quality), ("id", id));

    /// <summary>Todas, con sus cantidades y la portada de la primera canción emparejada que exista.</summary>
    public List<PlaylistRow> Rows() => db.Query("""
        SELECT p.id, p.name, p.origin, (SELECT COUNT(*) FROM playlist_items it WHERE it.playlistId = p.id),
          (SELECT COUNT(*) FROM playlist_items it WHERE it.playlistId = p.id AND NOT EXISTS (SELECT 1 FROM tracks t WHERE t.matchKey = it.matchKey)), p.updatedAt,
          (SELECT a.artPath FROM playlist_items it JOIN tracks t ON t.matchKey = it.matchKey JOIN albums a ON a.id = t.albumId
             WHERE it.playlistId = p.id AND a.artPath IS NOT NULL ORDER BY it.position LIMIT 1), p.description, p.imagePath,
          (SELECT COALESCE(SUM(it.durationMs), 0) FROM playlist_items it WHERE it.playlistId = p.id), p.refreshedAt, p.remoteTotal
        FROM playlists p ORDER BY p.updatedAt DESC
        """, PlaylistRow.Read);
    public List<PlaylistArt> Arts() => db.Query("""
        SELECT it.playlistId, a.artPath FROM playlist_items it JOIN tracks t ON t.matchKey = it.matchKey JOIN albums a ON a.id = t.albumId WHERE a.artPath IS NOT NULL
        GROUP BY it.playlistId, a.id ORDER BY it.playlistId, MIN(it.position)
        """, r => new PlaylistArt(r.Long(), r.Text()));

    // ------------------------------------------------------------------ canciones

    /// <summary>En orden, con la canción de la biblioteca que le corresponde a cada una.</summary>
    public List<PlaylistItemRow> Items(long id) => db.Query($"""
        SELECT it.id, it.position, it.title, it.artist, it.album, it.durationMs, it.matchedBy, it.userAdded, it.pinInstance, {TrackOfItem}
        FROM playlist_items it WHERE it.playlistId = @id ORDER BY it.position, it.id
        """, PlaylistItemRow.Read, ("id", id));
    /// <summary>Las canciones (con calidad y disponibilidad) que suenan en una playlist.</summary>
    public List<SongRow> Songs(long id) => db.Query(Sql.Song + $"WHERE t.id IN (SELECT {TrackOfItem} FROM playlist_items it WHERE it.playlistId = @id) GROUP BY t.id", SongRow.Read, ("id", id));
    public List<PlaylistItemEntity> ItemEntities(long id) => db.Query(SelectItem + "WHERE playlistId = @id ORDER BY position, id", PlaylistItemEntity.Read, ("id", id));
    public PlaylistItemEntity? Item(long id) => db.One(SelectItem + "WHERE id = @id", PlaylistItemEntity.Read, ("id", id));
    /// <summary>−1 si está vacía.</summary>
    public int LastPosition(long id) => (int)db.Number("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlistId = @id", ("id", id));
    public void InsertItems(IEnumerable<PlaylistItemEntity> items) { foreach (var i in items) db.Insert("playlist_items", PlaylistItemEntity.Columns, i.Values()); }
    public void UpdateItems(IEnumerable<PlaylistItemEntity> items) { foreach (var i in items) db.Update("playlist_items", PlaylistItemEntity.Columns, i.Values()); }
    public void DeleteItem(long id) => db.Execute("DELETE FROM playlist_items WHERE id = @id", ("id", id));
    public void PinItem(long id, long? instanceId) => db.Execute("UPDATE playlist_items SET pinInstance = @v WHERE id = @id", ("v", instanceId), ("id", id));
    public void Clear(long id) => db.Execute("DELETE FROM playlist_items WHERE playlistId = @id", ("id", id));
    /// <summary>Las que faltan emparejar (o cuya canción ya no está), para volver a intentarlo tras un escaneo.</summary>
    public List<PlaylistItemEntity> Unmatched() => db.Query(SelectItem + """
        WHERE matchedBy != 'MANO' AND (matchKey IS NULL OR NOT EXISTS (SELECT 1 FROM tracks t WHERE t.matchKey = playlist_items.matchKey))
        """, PlaylistItemEntity.Read);
    /// <summary>Las claves que usan las playlists propias: lo de Tidal que está ahí no se quita de la biblioteca.</summary>
    public List<string> OwnMatchKeys() => db.Query("""
        SELECT DISTINCT matchKey FROM playlist_items it JOIN playlists p ON p.id = it.playlistId WHERE p.origin NOT IN ('TIDAL_SYNC', 'SERVER_SYNC') AND matchKey IS NOT NULL
        """, r => r.Text());
}

/// <summary>Lo de la cuenta de Tidal que no es una canción de la biblioteca (D-132, D-143).</summary>
public sealed class TidalRepo(SqlSession db)
{
    private const string SelectChange = $"SELECT {TidalChangeEntity.Columns} FROM tidal_changes ";
    public long Insert(TidalChangeEntity c) => db.Insert("tidal_changes", TidalChangeEntity.Columns, c.Values());
    public void Update(TidalChangeEntity c) => db.Update("tidal_changes", TidalChangeEntity.Columns, c.Values());
    public List<TidalChangeEntity> Pending() => db.Query(SelectChange + "WHERE pending = 1 ORDER BY id", TidalChangeEntity.Read);
    public List<TidalChangeEntity> SentSince(long since) => db.Query(SelectChange + "WHERE outbound = 1 AND pending = 0 AND error IS NULL AND at > @since ORDER BY id", TidalChangeEntity.Read, ("since", since));
    public List<TidalChangeEntity> Changes(int limit) => db.Query(SelectChange + "ORDER BY id DESC LIMIT @n", TidalChangeEntity.Read, ("n", limit));
    public void TrimChanges(int keep) => db.Execute("DELETE FROM tidal_changes WHERE id NOT IN (SELECT id FROM tidal_changes ORDER BY id DESC LIMIT @n) AND pending = 0", ("n", keep));
    public void ClearChanges() => db.Execute("DELETE FROM tidal_changes");

    public void Put(TidalPinEntity p) => db.Insert("tidal_pins", TidalPinEntity.Columns, p.Values(), or: "REPLACE");
    public List<TidalPinEntity> Pins() => db.Query($"SELECT {TidalPinEntity.Columns} FROM tidal_pins", TidalPinEntity.Read);
    public void DeletePins(IEnumerable<long> ids) => db.Execute($"DELETE FROM tidal_pins WHERE trackId IN {Sql.Ids}", ("ids", ids));
    public void ClearPins() => db.Execute("DELETE FROM tidal_pins");

    public void Put(TidalKeptEntity k) => db.Insert("tidal_kept", TidalKeptEntity.Columns, k.Values(), or: "REPLACE");
    public List<TidalKeptEntity> Kept() => db.Query($"SELECT {TidalKeptEntity.Columns} FROM tidal_kept", TidalKeptEntity.Read);
    public void DeleteKept(string kind, IEnumerable<long> refs) => db.Execute($"DELETE FROM tidal_kept WHERE kind = @kind AND ref IN {Sql.Ids}", ("kind", kind), ("ids", refs));
    public void ClearKept() => db.Execute("DELETE FROM tidal_kept");

    /// <summary>El id en Tidal de una canción, si tiene copia ahí.</summary>
    public string? LocationOf(long trackId) => db.Text("SELECT i.location FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = @id AND s.kind = 'TIDAL' LIMIT 1", ("id", trackId));
    public List<TidalQualityRef> OfTrack(long trackId) => db.Query("""
        SELECT i.sourceId, i.location, i.rev FROM instances i JOIN sources s ON s.id = i.sourceId WHERE i.trackId = @id AND s.kind = 'TIDAL'
        """, Quality, ("id", trackId));
    public List<TidalQualityRef> OfAlbum(long albumId) => db.Query("""
        SELECT i.sourceId, i.location, i.rev FROM tracks t JOIN instances i ON i.trackId = t.id JOIN sources s ON s.id = i.sourceId WHERE t.albumId = @id AND s.kind = 'TIDAL'
        """, Quality, ("id", albumId));
    private static TidalQualityRef Quality(Row r) => new(r.Long(), r.Text(), r.Text());
}

/// <summary>Letras guardadas (D-133).</summary>
public sealed class LyricsRepo(SqlSession db)
{
    private const string Found = "source IN ('EMBEDDED', 'FILE', 'TIDAL', 'LRCLIB')";
    public LyricsEntity? Get(string key) => db.One($"SELECT {LyricsEntity.Columns} FROM lyrics WHERE key = @v", LyricsEntity.Read, ("v", key));
    public void Put(LyricsEntity l) => db.Insert("lyrics", LyricsEntity.Columns, l.Values(), or: "REPLACE");
    public void Delete(string key) => db.Execute("DELETE FROM lyrics WHERE key = @v", ("v", key));
    public int Count(string source) => (int)db.Number("SELECT COUNT(*) FROM lyrics WHERE source = @v", ("v", source));
    /// <summary>Lo encontrado solo (archivo, Tidal, LRCLIB): se vuelve a buscar. Lo del usuario y las quitadas se quedan.</summary>
    public void ClearFound() => db.Execute($"DELETE FROM lyrics WHERE {Found}");
    public int FoundCount() => (int)db.Number($"SELECT COUNT(*) FROM lyrics WHERE {Found}");
}

/// <summary>El análisis de cada copia: MQA y falsos Hi-Res (D-140, D-145).</summary>
public sealed class AnalysisRepo(SqlSession db)
{
    /// <summary>
    /// Copias que falta revisar si son MQA: FLAC, WAV o AIFF estéreo a 44,1–96 kHz, sin análisis vigente. De la nube solo las de 24 bit
    /// (las de 16 casi nunca son MQA y habría que bajar todo); del PC también 16. Tidal no: ya no tiene MQA.
    /// </summary>
    private const string Waiting = """
        FROM instances i JOIN sources s ON s.id = i.sourceId LEFT JOIN analysis an ON an.instanceId = i.id AND an.rev = i.rev
        WHERE an.instanceId IS NULL AND s.kind != 'TIDAL' AND i.format IN ('FLAC', 'WAV', 'AIFF') AND i.channels = 2
        AND i.sampleRate IN (44100, 48000, 88200, 96000) AND (i.bitDepth >= 24 OR (s.kind = 'LOCAL' AND i.bitDepth >= 16))
        """ + "\n";

    public void Put(AnalysisEntity a) => db.Insert("analysis", AnalysisEntity.Columns, a.Values(), or: "REPLACE");
    public AnalysisEntity? Get(long instanceId) => db.One($"SELECT {AnalysisEntity.Columns} FROM analysis WHERE instanceId = @id", AnalysisEntity.Read, ("id", instanceId));
    public int MqaCount() => (int)db.Number("SELECT COUNT(*) FROM analysis WHERE mqa >= 2");
    public void Prune() => db.Execute("DELETE FROM analysis WHERE instanceId NOT IN (SELECT id FROM instances)");
    /// <param name="all">False: solo las del PC (con la red medida o sin ella).</param>
    /// <param name="skip">Las que fallaron en esta sesión.</param>
    public List<MqaCandidate> Pending(bool all, IEnumerable<long> skip, int limit) => db.Query($"""
        SELECT i.id, i.uri, i.rev, i.size, i.bitrateKbps, s.kind {Waiting}
        AND (@all OR s.kind = 'LOCAL') AND i.id NOT IN {Sql.Ids} ORDER BY s.kind = 'LOCAL' DESC, i.scannedAt DESC LIMIT @n
        """, MqaCandidate.Read, ("all", all), ("ids", skip), ("n", limit));
    public int PendingCount() => (int)db.Number("SELECT COUNT(*) " + Waiting);
}

/// <summary>La cola del reproductor (D-127). Lo que dice su JSON: <see cref="Player.MusicPlayer.Saved"/>.</summary>
public sealed class QueueRepo(SqlSession db)
{
    public void Put(Player.SavedQueue q, long now) => db.Execute("INSERT OR REPLACE INTO player_queue (id, json, position, atMs, savedAt) VALUES (1, @json, @i, @at, @now)",
        ("json", q.Json), ("i", q.Index), ("at", (long)(q.At * 1000)), ("now", now));
    /// <summary>Solo el punto: la cola es la misma.</summary>
    public void Move(int index, double at, long now) => db.Execute("UPDATE player_queue SET position = @i, atMs = @at, savedAt = @now", ("i", index), ("at", (long)(at * 1000)), ("now", now));
    public Player.SavedQueue? Get() => db.One("SELECT json, position, atMs FROM player_queue", r => new Player.SavedQueue(r.Text(), r.Int(), r.Long() / 1000.0));
    public void Clear() => db.Execute("DELETE FROM player_queue");
}
