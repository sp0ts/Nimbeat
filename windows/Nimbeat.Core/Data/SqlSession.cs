using System.Collections.Concurrent;
using System.Text;
using System.Text.RegularExpressions;
using Microsoft.Data.Sqlite;

namespace Nimbeat.Data;

/// <summary>
/// Las tablas, para saber a quién avisar cuando algo cambia. Una tabla nueva se agrega aquí, en <see cref="SqlSession.NamesOf"/> y en
/// <see cref="Migrations"/>.
/// </summary>
[Flags]
public enum Tables : long
{
    None = 0, Sources = 1, Instances = 1 << 1, Albums = 1 << 2, Artists = 1 << 3, Tracks = 1 << 4, TrackArtists = 1 << 5, Offline = 1 << 6, Plays = 1 << 7, Likes = 1 << 8,
    ArtistImages = 1 << 9, Playlists = 1 << 10, PlaylistItems = 1 << 11, TidalChanges = 1 << 12, TidalPins = 1 << 13, TidalKept = 1 << 14, Lyrics = 1 << 15, Analysis = 1 << 16, PlayerQueue = 1 << 17,
}

/// <summary>La fila que se está leyendo. Cada llamada toma la columna que sigue, en el orden del SELECT.</summary>
public sealed class Row
{
    private SqliteDataReader reader = null!;
    private int at;

    internal Row Next(SqliteDataReader r) { reader = r; at = 0; return this; }
    public long Long() => reader.GetInt64(at++);
    public int Int() => (int)reader.GetInt64(at++);
    public bool Flag() => reader.GetInt64(at++) != 0;
    public string Text() => reader.GetString(at++);
    public long? LongOrNull() { var i = at++; return reader.IsDBNull(i) ? null : reader.GetInt64(i); }
    public string? TextOrNull() { var i = at++; return reader.IsDBNull(i) ? null : reader.GetString(i); }
}

/// <summary>
/// Una conexión abierta con las consultas de la biblioteca: se recibe dentro de <see cref="LibraryDatabase.ReadAsync"/> o
/// <see cref="LibraryDatabase.WriteAsync"/>, y solo vale ahí. Anota qué tablas lee y cuáles cambia.
/// </summary>
public sealed partial class SqlSession : IDisposable
{
    private readonly SqliteConnection connection;
    private readonly Dictionary<string, SqliteCommand> prepared = [];
    private readonly Dictionary<string, string> built = [];
    private readonly Row row = new();
    private static readonly ConcurrentDictionary<string, (Tables Reads, Tables Changes)> Known = new();

    internal SqlSession(SqliteConnection connection)
    {
        this.connection = connection;
        (Sources, Instances, Tracks, Albums, Artists) = (new(this), new(this), new(this), new(this), new(this));
        (Likes, History, Offline, Playlists, Tidal, Lyrics, Analysis, Queue) = (new(this), new(this), new(this), new(this), new(this), new(this), new(this), new(this));
    }

    public SourceRepo Sources { get; }
    public InstanceRepo Instances { get; }
    public TrackRepo Tracks { get; }
    public AlbumRepo Albums { get; }
    public ArtistRepo Artists { get; }
    public LikeRepo Likes { get; }
    public HistoryRepo History { get; }
    public OfflineRepo Offline { get; }
    public PlaylistRepo Playlists { get; }
    public TidalRepo Tidal { get; }
    public LyricsRepo Lyrics { get; }
    public AnalysisRepo Analysis { get; }
    public QueueRepo Queue { get; }

    internal Tables Reads { get; private set; }
    internal Tables Changes { get; private set; }
    internal void Forget() => (Reads, Changes) = (Tables.None, Tables.None);

    // ------------------------------------------------------------------ lo que usan las consultas

    /// <summary>Las filas de una consulta. Los datos van siempre aparte, nunca dentro del texto: <c>("id", id)</c> es <c>@id</c>.</summary>
    public List<T> Query<T>(string sql, Func<Row, T> read, params ReadOnlySpan<(string Name, object? Value)> data)
    {
        using var r = Prepare(sql, data).ExecuteReader();
        Reads |= TablesOf(sql).Reads;
        var list = new List<T>();
        while (r.Read()) list.Add(read(row.Next(r)));
        return list;
    }

    /// <summary>La primera fila, o null si no hay.</summary>
    public T? One<T>(string sql, Func<Row, T> read, params ReadOnlySpan<(string Name, object? Value)> data) where T : class
    {
        using var r = Prepare(sql, data).ExecuteReader();
        Reads |= TablesOf(sql).Reads;
        return r.Read() ? read(row.Next(r)) : null;
    }

    /// <summary>Un solo número; 0 si no hay fila o es nulo.</summary>
    public long Number(string sql, params ReadOnlySpan<(string Name, object? Value)> data) => Single(sql, data) is long n ? n : 0;
    public long? NumberOrNull(string sql, params ReadOnlySpan<(string Name, object? Value)> data) => Single(sql, data) as long?;
    public string? Text(string sql, params ReadOnlySpan<(string Name, object? Value)> data) => Single(sql, data) as string;

    private object? Single(string sql, ReadOnlySpan<(string, object?)> data)
    {
        Reads |= TablesOf(sql).Reads;
        return Prepare(sql, data).ExecuteScalar();
    }

    /// <summary>Cambia datos. Devuelve cuántas filas cambió.</summary>
    public int Execute(string sql, params ReadOnlySpan<(string Name, object? Value)> data)
    {
        var n = Prepare(sql, data).ExecuteNonQuery();
        if (n != 0) Changes |= TablesOf(sql).Changes;
        return n;
    }

    /// <summary>
    /// Agrega una fila y devuelve su id. <paramref name="columns"/> es la lista de columnas del registro: la última, <c>id</c>, se deja a
    /// SQLite si vale 0. Con <paramref name="or"/> «IGNORE» devuelve −1 si ya estaba.
    /// </summary>
    internal long Insert(string table, string columns, object?[] values, string or = "")
    {
        var auto = columns.EndsWith(", id", StringComparison.Ordinal) && values[^1] is 0L;
        var n = Execute(Build($"+{or}{(auto ? "*" : "")}{table}", () =>
        {
            var names = columns.Split(", ");
            if (auto) names = names[..^1];
            return $"INSERT {(or.Length > 0 ? $"OR {or} " : "")}INTO {table} ({string.Join(", ", names.Select(Quote))}) VALUES ({string.Join(", ", names.Select((_, i) => "@c" + i))})";
        }), Cells(auto ? values.AsSpan(0, values.Length - 1) : values));
        return n == 0 ? -1 : connection.Handle is { } h ? SQLitePCL.raw.sqlite3_last_insert_rowid(h) : -1;
    }

    /// <summary>Reescribe la fila del <c>id</c> que va al final de <paramref name="values"/>.</summary>
    internal void Update(string table, string columns, object?[] values) => Execute(Build("=" + table, () =>
    {
        var names = columns.Split(", ");
        return $"UPDATE {table} SET {string.Join(", ", names[..^1].Select((c, i) => $"{Quote(c)} = @c{i}"))} WHERE id = @c{names.Length - 1}";
    }), Cells(values));

    private static (string, object?)[] Cells(ReadOnlySpan<object?> values)
    {
        var cells = new (string, object?)[values.Length];
        for (var i = 0; i < cells.Length; i++) cells[i] = ("c" + i, values[i]);
        return cells;
    }

    private static string Quote(string column) => column[0] == '"' ? column : $"\"{column}\"";

    private string Build(string key, Func<string> sql)
    {
        if (!built.TryGetValue(key, out var text)) built[key] = text = sql();
        return text;
    }

    private SqliteCommand Prepare(string sql, ReadOnlySpan<(string Name, object? Value)> data)
    {
        if (!prepared.TryGetValue(sql, out var c))
        {
            prepared[sql] = c = connection.CreateCommand();
            c.CommandText = sql;
            foreach (var (name, _) in data) c.Parameters.Add(new SqliteParameter { ParameterName = "@" + name });
        }
        for (var i = 0; i < data.Length; i++) c.Parameters[i].Value = Cell(data[i].Value);
        return c;
    }

    /// <summary>Una lista viaja como JSON y en la consulta se abre con <c>IN (SELECT value FROM json_each(@ids))</c>: no tiene límite de largo.</summary>
    private static object Cell(object? value) => value switch
    {
        null => DBNull.Value,
        bool b => b ? 1L : 0L,
        string s => s,
        IEnumerable<long> ids => "[" + string.Join(',', ids) + "]",
        IEnumerable<string> texts => Json(texts),
        _ => value,
    };

    private static string Json(IEnumerable<string> texts)
    {
        var b = new StringBuilder("[");
        foreach (var t in texts) b.Append(b.Length > 1 ? "," : "").Append('"').Append(System.Text.Encodings.Web.JavaScriptEncoder.UnsafeRelaxedJsonEscaping.Encode(t)).Append('"');
        return b.Append(']').ToString();
    }

    // ------------------------------------------------------------------ qué tablas toca cada consulta

    private static readonly Dictionary<string, Tables> NamesOf = new(StringComparer.OrdinalIgnoreCase)
    {
        ["sources"] = Tables.Sources, ["instances"] = Tables.Instances, ["albums"] = Tables.Albums, ["artists"] = Tables.Artists, ["tracks"] = Tables.Tracks,
        ["tracks_fts"] = Tables.Tracks, ["track_artists"] = Tables.TrackArtists, ["offline"] = Tables.Offline, ["plays"] = Tables.Plays, ["likes"] = Tables.Likes,
        ["artist_images"] = Tables.ArtistImages, ["playlists"] = Tables.Playlists, ["playlist_items"] = Tables.PlaylistItems, ["tidal_changes"] = Tables.TidalChanges,
        ["tidal_pins"] = Tables.TidalPins, ["tidal_kept"] = Tables.TidalKept, ["lyrics"] = Tables.Lyrics, ["analysis"] = Tables.Analysis, ["player_queue"] = Tables.PlayerQueue,
    };

    /// <summary>Lo que se borra solo al borrar una fila de esa tabla (ON DELETE CASCADE).</summary>
    private static Tables WithChildren(Tables t) => t | t switch
    {
        Tables.Sources => Tables.Instances | Tables.Offline | Tables.Plays,
        Tables.Instances => Tables.Offline,
        Tables.Tracks or Tables.Artists => Tables.TrackArtists,
        Tables.Playlists => Tables.PlaylistItems,
        _ => Tables.None,
    };

    internal static (Tables Reads, Tables Changes) TablesOf(string sql) => Known.GetOrAdd(sql, static text =>
    {
        var (reads, changes) = (Tables.None, Tables.None);
        foreach (Match m in Words().Matches(text)) reads |= NamesOf.GetValueOrDefault(m.Value);
        foreach (Match m in Targets().Matches(text))
        {
            var t = NamesOf.GetValueOrDefault(m.Groups[2].Value);
            changes |= m.Groups[1].Value[0] is 'U' or 'u' ? t : WithChildren(t);
        }
        return (reads, changes);
    });

    [GeneratedRegex(@"\w+")] private static partial Regex Words();
    [GeneratedRegex(@"\b(INSERT\s+(?:OR\s+\w+\s+)?INTO|UPDATE|DELETE\s+FROM)\s+[""`]?(\w+)", RegexOptions.IgnoreCase)] private static partial Regex Targets();

    public void Dispose()
    {
        foreach (var c in prepared.Values) c.Dispose();
        connection.Dispose();
    }

    /// <summary>Solo para abrir, migrar y los BEGIN y COMMIT: no anota tablas.</summary>
    internal void Raw(string sql)
    {
        using var c = connection.CreateCommand();
        c.CommandText = sql;
        c.ExecuteNonQuery();
    }
}
