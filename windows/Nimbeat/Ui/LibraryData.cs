using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Una playlist para el menú lateral y los menús: su fila y las portadas de su mosaico.</summary>
internal sealed record PlaylistCard(PlaylistRow Row, IReadOnlyList<string> Covers)
{
    public bool ReadOnly => PlaylistOrigin.ReadOnly(Row.Origin);
}

/// <summary>
/// Lo que las pantallas leen de la biblioteca una y otra vez: se guarda en memoria hasta que cambie algo en la base, para que volver a una lista larga sea inmediato. Todo se
/// usa desde el hilo de la interfaz.
/// </summary>
internal sealed class LibraryData
{
    private const Tables Music = Tables.Sources | Tables.Instances | Tables.Albums | Tables.Tracks | Tables.Offline | Tables.Analysis;
    private readonly Hub hub;
    private readonly Dictionary<string, Task> kept = [];
    private Tables waiting;

    public LibraryData(Hub hub)
    {
        this.hub = hub;
        hub.Run(StartAsync);
    }

    private async Task StartAsync()
    {
        var db = await hub.App.Library;
        db.Changed += changed => hub.Later(() => OnChanged(changed));
        db.Watch(s => s.Sources.Rows(), rows =>
        {
            // Mientras se lee una, su cantidad cambia a cada rato: eso no es otro menú, solo otro número.
            var same = rows.Select(r => r with { Files = 0, LastScanAt = 0 }).SequenceEqual(Sources.Select(r => r with { Files = 0, LastScanAt = 0 }));
            Sources = rows;
            if (same) SourcesMoved?.Invoke(); else SourcesChanged?.Invoke();
        });
        hub.App.Sources.Changed += () => { if (Interlocked.Exchange(ref telling, 1) == 0) hub.Later(MovedAsync); };
        db.Watch(s => s.Likes.Tracks(), ids => { Liked = [.. ids]; LikedChanged?.Invoke(); });
        db.Watch(s => (s.Playlists.Rows(), s.Playlists.Arts(), s.Likes.Count()), x =>
        {
            var arts = x.Item2.ToLookup(a => a.PlaylistId, a => a.ArtPath);
            Playlists = [.. x.Item1.Select(p => new PlaylistCard(p, [.. arts[p.Id].Take(4)]))];
            LikedCount = x.Item3;
            PlaylistsChanged?.Invoke();
        });
    }

    public IReadOnlyList<SourceRow> Sources { get; private set; } = [];
    public IReadOnlyList<SourceRow> OwnSources => [.. Sources.Where(s => s.Kind != SourceKind.Tidal)];
    public SourceRow? Source(long id) => Sources.FirstOrDefault(s => s.Id == id);
    public event Action? SourcesChanged;
    /// <summary>Las fuentes son las mismas, pero cambió cuánto tienen o en qué va su lectura: unas pocas veces por segundo, solo para poner al día los números.</summary>
    public event Action? SourcesMoved;
    private int telling;
    private async void MovedAsync()
    {
        await Task.Delay(150);
        Volatile.Write(ref telling, 0);
        SourcesMoved?.Invoke();
    }
    /// <summary>Las canciones con Me gusta.</summary>
    public HashSet<long> Liked { get; private set; } = [];
    public int LikedCount { get; private set; }
    public event Action? LikedChanged;
    public IReadOnlyList<PlaylistCard> Playlists { get; private set; } = [];
    public event Action? PlaylistsChanged;
    /// <summary>Cambió la música: quien la muestra la vuelve a pedir. Un escaneo escribe muchas veces por segundo; esto llega unas pocas.</summary>
    public event Action? Changed;

    /// <summary>El nombre que le puso la persona a una fuente o, si no, el suyo.</summary>
    public static string NameOf(SourceRow s) => s.Label ?? (s.Name.Length > 0 ? s.Name : s.Kind);
    /// <summary>El color de una fuente en el tema de ahora (D-175).</summary>
    public static Windows.UI.Color ColorOf(SourceRow s)
    {
        var palette = Ambient.Dark ? SourceColors.Dark : SourceColors.Light;
        return Ambient.Rgb(palette[Math.Clamp(s.ColorIndex, 0, palette.Length - 1)]);
    }

    /// <param name="source">0 todas, −1 lo propio (Mi música) o el id de una.</param>
    public Task<List<SongRow>> Songs(long source) => Keep($"songs {source}", s => s.Tracks.Songs(source));
    public Task<List<AlbumRow>> Albums(long source) => Keep($"albums {source}", s => s.Albums.Rows(source));
    public Task<List<SongRow>> AlbumSongs(long album) => Keep($"album {album}", s => s.Tracks.AlbumSongs(album));
    /// <summary>Cuándo sonó cada canción por última vez.</summary>
    public async Task<Dictionary<long, long>> LastPlayed() => await (await hub.App.Library).ReadAsync(s => s.History.LastPlayed().ToDictionary(p => p.TrackId, p => p.LastPlayed));

    /// <summary>Las canciones de varios álbumes, en el orden de la lista.</summary>
    public async Task<List<SongRow>> SongsOf(IEnumerable<long> albums)
    {
        var all = new List<SongRow>();
        foreach (var id in albums) all.AddRange(await AlbumSongs(id));
        return all;
    }

    private Task<List<T>> Keep<T>(string key, Func<SqlSession, List<T>> read)
    {
        if (kept.TryGetValue(key, out var task) && !task.IsFaulted) return (Task<List<T>>)task;
        var fresh = ReadAsync(read);
        kept[key] = fresh;
        return fresh;
    }
    private async Task<List<T>> ReadAsync<T>(Func<SqlSession, List<T>> read) => await (await hub.App.Library).ReadAsync(read);

    private void OnChanged(Tables changed)
    {
        if ((changed & Music) == 0) return;
        kept.Clear();
        if (waiting == Tables.None) _ = TellAsync();
        waiting |= changed;
    }

    private async Task TellAsync()
    {
        await Task.Delay(150);
        waiting = Tables.None;
        Changed?.Invoke();
    }
}
