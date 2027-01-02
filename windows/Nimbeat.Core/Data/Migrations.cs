namespace Nimbeat.Data;

/// <summary>Un cambio de la base: a qué versión la lleva y cómo. Corre entero o no corre.</summary>
public sealed record Migration(int Version, string What, Action<SqlSession> Run);

/// <summary>
/// La historia de la base. Cada cambio se agrega <b>al final</b>, con el número que sigue; uno que ya salió en una versión no se toca.
/// Antes de correr los que falten, la base se copia (<see cref="LibraryDatabase"/>).
/// <para>Para agregar una tabla o una columna: una <see cref="Migration"/> nueva con su SQL (<c>s.Raw("ALTER TABLE …")</c> o
/// <c>CREATE TABLE</c>), con un valor por defecto en las columnas; su registro en Entities.cs y sus consultas en un repositorio. Una tabla
/// nueva va además en <see cref="Tables"/> y en <c>SqlSession.NamesOf</c>, para que las pantallas se enteren de sus cambios.</para>
/// </summary>
public static class Migrations
{
    public static readonly IReadOnlyList<Migration> All =
    [
        new(1, "las tablas de Android, versión 14 (library/schemas/…/14.json)", s => s.Raw(First)),
        new(2, "la cola guardada, para retomarla al abrir", s => s.Raw(PlayerQueue)),
    ];

    /// <summary>Una sola fila. El punto cambia seguido y la cola puede ser de miles: van en columnas aparte.</summary>
    private const string PlayerQueue = """
        CREATE TABLE player_queue (id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1), json TEXT NOT NULL, position INTEGER NOT NULL, atMs INTEGER NOT NULL, savedAt INTEGER NOT NULL);
        """;

    private const string First = """
        CREATE TABLE sources (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, kind TEXT NOT NULL, name TEXT NOT NULL, root TEXT NOT NULL, account TEXT NOT NULL, cursor TEXT,
            lastScanAt INTEGER NOT NULL, lastError TEXT, organizeBy TEXT NOT NULL DEFAULT 'TAGS', coverFrom TEXT NOT NULL DEFAULT 'FOLDER', label TEXT, colorIndex INTEGER NOT NULL DEFAULT -1);

        CREATE TABLE instances (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sourceId INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE, location TEXT NOT NULL, uri TEXT NOT NULL,
            path TEXT NOT NULL, folder TEXT NOT NULL, rev TEXT NOT NULL, size INTEGER NOT NULL, trackId INTEGER, format TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL,
            album TEXT NOT NULL, albumArtist TEXT NOT NULL, genre TEXT NOT NULL, year INTEGER NOT NULL, disc INTEGER NOT NULL, number INTEGER NOT NULL, durationMs INTEGER NOT NULL,
            sampleRate INTEGER NOT NULL, bitDepth INTEGER NOT NULL, channels INTEGER NOT NULL, bitrateKbps INTEGER NOT NULL, isrc TEXT NOT NULL, mbRecording TEXT NOT NULL,
            fromPath INTEGER NOT NULL, scannedAt INTEGER NOT NULL);
        CREATE UNIQUE INDEX index_instances_sourceId_location ON instances (sourceId, location);
        CREATE INDEX index_instances_trackId ON instances (trackId);
        CREATE INDEX index_instances_sourceId_folder ON instances (sourceId, folder);

        CREATE TABLE albums (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, key TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, year INTEGER NOT NULL, artPath TEXT);
        CREATE UNIQUE INDEX index_albums_key ON albums (key);

        CREATE TABLE artists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, key TEXT NOT NULL, name TEXT NOT NULL);
        CREATE UNIQUE INDEX index_artists_key ON artists (key);

        CREATE TABLE tracks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, albumId INTEGER NOT NULL, album TEXT NOT NULL, albumArtist TEXT NOT NULL,
            disc INTEGER NOT NULL, number INTEGER NOT NULL, year INTEGER NOT NULL, genre TEXT NOT NULL, durationMs INTEGER NOT NULL, matchKey TEXT NOT NULL, isrc TEXT NOT NULL,
            mbRecording TEXT NOT NULL);
        CREATE INDEX index_tracks_albumId ON tracks (albumId);
        CREATE INDEX index_tracks_matchKey ON tracks (matchKey);
        CREATE INDEX index_tracks_isrc ON tracks (isrc);
        CREATE INDEX index_tracks_mbRecording ON tracks (mbRecording);

        CREATE TABLE track_artists (trackId INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, role INTEGER NOT NULL, artistId INTEGER NOT NULL REFERENCES artists(id) ON DELETE CASCADE,
            position INTEGER NOT NULL, PRIMARY KEY(trackId, role, artistId));
        CREATE INDEX index_track_artists_artistId ON track_artists (artistId);

        -- Buscar: el índice no repite los textos, los toma de tracks. Los disparadores lo mantienen al día.
        CREATE VIRTUAL TABLE tracks_fts USING FTS4(title, artist, album, albumArtist, tokenize=unicode61, content=`tracks`);
        CREATE TRIGGER tracks_fts_before_update BEFORE UPDATE ON tracks BEGIN DELETE FROM tracks_fts WHERE docid = OLD.rowid; END;
        CREATE TRIGGER tracks_fts_before_delete BEFORE DELETE ON tracks BEGIN DELETE FROM tracks_fts WHERE docid = OLD.rowid; END;
        CREATE TRIGGER tracks_fts_after_update AFTER UPDATE ON tracks BEGIN
            INSERT INTO tracks_fts(docid, title, artist, album, albumArtist) VALUES (NEW.rowid, NEW.title, NEW.artist, NEW.album, NEW.albumArtist); END;
        CREATE TRIGGER tracks_fts_after_insert AFTER INSERT ON tracks BEGIN
            INSERT INTO tracks_fts(docid, title, artist, album, albumArtist) VALUES (NEW.rowid, NEW.title, NEW.artist, NEW.album, NEW.albumArtist); END;

        CREATE TABLE offline (instanceId INTEGER NOT NULL PRIMARY KEY REFERENCES instances(id) ON DELETE CASCADE, path TEXT NOT NULL, rev TEXT NOT NULL, size INTEGER NOT NULL,
            addedAt INTEGER NOT NULL, quality TEXT NOT NULL DEFAULT '', format TEXT NOT NULL DEFAULT '', checkedAt INTEGER NOT NULL DEFAULT 0);

        CREATE TABLE plays (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sourceId INTEGER NOT NULL REFERENCES sources(id) ON DELETE CASCADE, location TEXT NOT NULL, playedAt INTEGER NOT NULL);
        CREATE INDEX index_plays_playedAt ON plays (playedAt);
        CREATE INDEX index_plays_sourceId_location ON plays (sourceId, location);

        CREATE TABLE likes (matchKey TEXT NOT NULL PRIMARY KEY, likedAt INTEGER NOT NULL);
        CREATE TABLE artist_images (key TEXT NOT NULL PRIMARY KEY, userPath TEXT, userAlbumKey TEXT, webPath TEXT, mbid TEXT, checkedAt INTEGER NOT NULL);

        CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, origin TEXT NOT NULL, originRef TEXT NOT NULL, createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL, description TEXT NOT NULL DEFAULT '', imagePath TEXT, refreshedAt INTEGER NOT NULL DEFAULT 0, remoteTotal INTEGER, copyRule TEXT NOT NULL DEFAULT '',
            copyOrder TEXT NOT NULL DEFAULT '', downloadQuality TEXT NOT NULL DEFAULT '');
        CREATE TABLE playlist_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, playlistId INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, position INTEGER NOT NULL,
            title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, durationMs INTEGER NOT NULL, isrc TEXT NOT NULL, mbRecording TEXT NOT NULL, path TEXT NOT NULL, matchKey TEXT,
            albumKey TEXT NOT NULL, matchedBy TEXT NOT NULL, addedAt INTEGER NOT NULL, userAdded INTEGER NOT NULL DEFAULT 0, pinInstance INTEGER);
        CREATE INDEX index_playlist_items_playlistId_position ON playlist_items (playlistId, position);
        CREATE INDEX index_playlist_items_matchKey ON playlist_items (matchKey);

        CREATE TABLE tidal_changes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at INTEGER NOT NULL, outbound INTEGER NOT NULL, kind TEXT NOT NULL, ref TEXT NOT NULL, title TEXT NOT NULL,
            "on" INTEGER NOT NULL, pending INTEGER NOT NULL, error TEXT);
        CREATE INDEX index_tidal_changes_pending ON tidal_changes (pending);
        CREATE TABLE tidal_pins (trackId INTEGER NOT NULL PRIMARY KEY, json TEXT NOT NULL, addedAt INTEGER NOT NULL);
        CREATE TABLE tidal_kept (kind TEXT NOT NULL, ref INTEGER NOT NULL, json TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(kind, ref));

        CREATE TABLE lyrics (key TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL, text TEXT NOT NULL, synced INTEGER NOT NULL, offsetMs INTEGER NOT NULL DEFAULT 0, ref TEXT, updatedAt INTEGER NOT NULL);
        CREATE TABLE analysis (instanceId INTEGER NOT NULL PRIMARY KEY, rev TEXT NOT NULL, mqa INTEGER NOT NULL, mqaRate INTEGER NOT NULL, mqaStudio INTEGER NOT NULL, upsampled INTEGER NOT NULL,
            lossy INTEGER NOT NULL, padded INTEGER NOT NULL, realBits INTEGER NOT NULL, cutoffHz INTEGER NOT NULL, analyzedAt INTEGER NOT NULL);
        """;
}
