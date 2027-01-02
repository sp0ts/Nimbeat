using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Settings;

namespace Nimbeat.Player;

/// <summary>
/// Lo que el reproductor guarda en la base y lee de ella: la cola y el punto en que va (D-127), el historial y los análisis de MQA. La biblioteca se puede abrir después que la
/// ventana: nada de esto espera en la interfaz.
/// </summary>
public sealed class PlayerStore
{
    private static readonly TimeSpan Soon = TimeSpan.FromMilliseconds(700);
    private const long TwoYears = 730L * 24 * 3600 * 1000;

    private readonly MusicPlayer player;
    private readonly Func<Task<LibraryDatabase>> database;
    private readonly CopyChooser copies;
    private readonly AppSettings settings;
    private readonly TimeProvider clock;
    private bool queueToo, waiting, restored, closed;

    public PlayerStore(MusicPlayer player, Func<Task<LibraryDatabase>> database, CopyChooser copies, AppSettings settings, TimeProvider clock)
    {
        (this.player, this.database, this.copies, this.settings, this.clock) = (player, database, copies, settings, clock);
        player.Remember += Later;
        player.Listened += song => Run("anotar una canción escuchada", db => HeardAsync(db, song));
        player.Analyzed += (song, a) => { if (song.Copy is { } c) Run("guardar un análisis", db => db.WriteAsync(s => { if (s.Instances.Get(c.Id)?.Rev == c.File.Rev) s.Analysis.Put(new(c.Id, c.File.Rev, a.Level, a.OriginalRate, a.Studio, a.Upsampled, a.Lossy, a.Padded, a.RealBits, a.CutoffHz, Now)); })); };
        player.KnownAnalysis = async song => await (await database()).ReadAsync(s => s.Analysis.Get(song.Copy!.Id)) is { } a && a.Rev == song.Copy!.File.Rev
            ? new(a.Mqa, a.MqaRate, a.MqaStudio, a.Upsampled, a.Lossy, a.Padded, a.RealBits, a.CutoffHz) : null;
    }

    private long Now => clock.GetUtcNow().ToUnixTimeMilliseconds();

    private async void Run(string what, Func<LibraryDatabase, Task> work)
    {
        try { await work(await database()); }
        catch (Exception e) { Log.Error(Area.Data, "No se pudo " + what, e); }   // la música no depende de esto
    }

    /// <summary>Se guardan los últimos 2 años, con el historial encendido.</summary>
    private Task HeardAsync(LibraryDatabase db, Song song)
    {
        if (!settings.KeepHistory.Value || song.Copy is not { } c) return Task.CompletedTask;
        return db.WriteAsync(s => { s.History.Add(new(c.Source.Id, c.File.Location, Now)); s.History.DeleteBefore(Now - TwoYears); });
    }

    // ------------------------------------------------------------- la cola

    // Los cambios llegan de a varios: se guarda el último, un momento después.
    private async void Later(bool queueChanged)
    {
        queueToo |= queueChanged;
        if (waiting || closed) return;
        waiting = true;
        try { await Task.Delay(Soon, clock); if (!closed) await SaveAsync(); }
        catch (Exception e) { Log.Error(Area.Data, "No se pudo guardar la cola", e); }
        finally { waiting = false; }
    }

    /// <summary>Al cerrar la app: guarda lo último, y nada más después.</summary>
    public Task CloseAsync() { closed = true; return SaveAsync(); }

    /// <summary>Guarda la cola y el punto de ahora.</summary>
    public async Task SaveAsync()
    {
        if (!restored && player.Queue.Count == 0) return;   // todavía no se retomó la de la vez anterior: no se borra
        var (all, saved) = (queueToo, player.Saved());
        queueToo = false;
        await (await database()).WriteAsync(s => { if (saved == null) s.Queue.Clear(); else if (all || s.Queue.Get() == null) s.Queue.Put(saved, Now); else s.Queue.Move(saved.Index, saved.At, Now); });
    }

    /// <summary>La cola de la última vez, en pausa y en su punto. Lo que ya no está en la biblioteca ni en el disco se salta.</summary>
    public async Task RestoreAsync()
    {
        try
        {
            var db = await database();
            if (await db.ReadAsync(s => s.Queue.Get()) is not { } saved || player.Queue.Count > 0) return;
            var (songs, from) = MusicPlayer.Read(saved.Json);
            var ids = songs.Select(s => s.Track).Where(t => t > 0).Distinct().ToList();
            var rows = (await db.ReadAsync(s => s.Tracks.Songs(ids))).ToDictionary(r => r.Id);
            var chosen = await copies.ForAsync([.. ids.Select(t => (t, new CopyPolicy()))]);
            var copyOf = ids.Zip(chosen).ToDictionary(x => x.First, x => x.Second);
            var (list, at, point) = (new List<Song>(), 0, 0.0);
            foreach (var (i, s) in songs.Index())
            {
                if (i == saved.Index) at = list.Count;
                var made = s.Loose is { } loose ? File.Exists(loose.File) ? loose : null
                    : rows.TryGetValue(s.Track, out var row) && copyOf[s.Track] is { } copy ? Song.Of(row, copy) : null;
                if (made == null) continue;
                if (i == saved.Index) point = saved.At;
                list.Add(made with { Added = s.Added });
            }
            player.Restore(list, Math.Min(at, list.Count - 1), point, from);
        }
        catch (Exception e) { Log.Error(Area.Data, "No se pudo retomar la cola", e); }
        finally { restored = true; }
    }
}
