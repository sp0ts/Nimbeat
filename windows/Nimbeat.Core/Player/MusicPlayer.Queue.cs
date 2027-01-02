using System.Text.Json;
using System.Text.Json.Nodes;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>La cola guardada, para retomarla al volver a abrir (D-127).</summary>
/// <param name="Json">La cola, en la forma de <see cref="MusicPlayer.Saved"/>.</param>
/// <param name="Index">Cuál sonaba, y en qué segundo.</param>
public sealed record SavedQueue(string Json, int Index, double At);

// La cola: qué sigue, cambiarla mientras suena y encadenar la que sigue.
//
// La lista cambia en el acto, aunque el motor esté ocupado; después, en su turno, se le entrega la siguiente si ya no es la misma (Relink). Lo que ya sonó, lo que suena y lo que
// el motor ya empezó a leer no se toca: se edita desde FirstEditable.
public sealed partial class MusicPlayer
{
    private List<Song> queue = [];
    private List<int> unshuffled = [];   // el orden original de lo que venía al mezclar
    private int nextQueuedFor;           // la canción del decodificador para la que ya se buscó la siguiente
    private bool nextGiven;              // el motor la recibió: si ya no la tiene, es que la empezó, aunque sea la misma
    private int nextAsked;               // cuál se buscó; 0: ninguna
    private int queueing = -1;           // la salida (outputId) para la que se está buscando la siguiente

    public IReadOnlyList<Song> Queue => queue;
    public int Index => Current is { } s ? queue.IndexOf(s) : -1;
    /// <summary>De dónde salió esta cola.</summary>
    public Origin From { get; private set; } = Origin.Library;
    /// <summary>La calidad elegida para esta cola (D-147). «Según ajustes» deja la regla de cada playlist; dura lo que dure la cola.</summary>
    public CopyPolicy QueuePolicy { get; private set; } = new();
    public bool Shuffled => settings.Shuffle.Value;
    public RepeatMode Repeat => settings.Repeat.Value;

    /// <summary>La primera que se puede cambiar: la que sigue, o una más si el motor ya la está leyendo.</summary>
    public int FirstEditable
    {
        get
        {
            if (Current is not { } s) return 0;
            var i = queue.IndexOf(s) + 1;
            return running && coming == null && i < queue.Count && queue[i].Key == decoderAt ? i + 1 : i;
        }
    }

    private Song? Find(int key) => key == now?.Key ? now : queue.Find(s => s.Key == key);

    /// <summary>La que sigue según Repetir, o null.</summary>
    private Song? NextOf(Song s) => Repeat == RepeatMode.One && !s.Blocked ? s : StepFrom(s);

    /// <summary>La siguiente que puede sonar: salta las que no tienen copia.</summary>
    private Song? StepFrom(Song s)
    {
        var i = queue.IndexOf(s);
        for (var n = 0; n < queue.Count; n++)
        {
            if (++i >= queue.Count) { if (Repeat != RepeatMode.All) return null; i = 0; }
            if (!queue[i].Blocked) return queue[i];
        }
        return null;
    }

    // ------------------------------------------------------------- poner una cola

    /// <summary>
    /// Reemplaza la cola y empieza en una. Lo que la persona había agregado y todavía no sonaba se conserva, justo después (D-357). Con <paramref name="shuffle"/>, todas en otro
    /// orden; sin él, el aleatorio se apaga.
    /// </summary>
    public void PlayAll(IReadOnlyList<Song> list, int start, Origin from, bool shuffle = false)
    {
        if (list.Count == 0) { Say(Tx.nothing_to_play); return; }
        var kept = Upcoming.Where(s => s.Added).ToList();
        var order = list.ToList();
        unshuffled = [];
        if (shuffle)
        {
            unshuffled = [.. order.Select(s => s.Key)];
            Random.Shared.Shuffle(System.Runtime.InteropServices.CollectionsMarshal.AsSpan(order));
            start = 0;
        }
        var chosen = order[start];
        order.InsertRange(start + 1, kept);
        From = from;
        QueuePolicy = new();
        settings.Shuffle.Value = shuffle;
        formats.Clear();
        queue = order;
        Log.Info(Area.Engine, $"Cola de {order.Count} canciones{(shuffle ? ", en aleatorio" : "")}");
        PushReplayGain();
        Remember?.Invoke(true);
        Play(chosen);
    }

    /// <summary>Lo que viene después de lo que suena.</summary>
    public IReadOnlyList<Song> Upcoming => Current is { } s ? queue.GetRange(queue.IndexOf(s) + 1, queue.Count - queue.IndexOf(s) - 1) : queue;

    // ------------------------------------------------------------- cambiarla. Lo que se puede deshacer devuelve cómo

    /// <summary>«Reproducir a continuación». Sin nada en la cola, empieza a sonar.</summary>
    public Action? PlayNext(IReadOnlyList<Song> list, Origin from) => Add(list, from, first: true);
    /// <summary>«Agregar a la cola»: después de lo que ya se agregó a mano y antes del resto.</summary>
    public Action? Enqueue(IReadOnlyList<Song> list, Origin from) => Add(list, from, first: false);

    private Action? Add(IReadOnlyList<Song> list, Origin from, bool first)
    {
        if (list.Count == 0) return null;
        if (Current == null) { PlayAll(list, 0, from); return null; }
        var made = list.Select(s => s.Again(added: true)).ToList();
        Edit((all, at) =>
        {
            if (!first) while (at < all.Count && all[at].Added) at++;
            all.InsertRange(at, made);
        });
        return () => Remove(made);
    }

    /// <summary>Quita de lo que viene.</summary>
    public Action Remove(IReadOnlyList<Song> list)
    {
        var (keys, before) = (list.Select(s => s.Key).ToHashSet(), queue);
        Edit((all, first) => { for (var i = all.Count - 1; i >= first; i--) if (keys.Contains(all[i].Key)) all.RemoveAt(i); });
        return () => Restore(before);
    }

    /// <summary>Se detiene y vacía todo.</summary>
    public void Clear()
    {
        Stop("se vació la cola");
        (queue, now, suspended) = ([], null, false);
        Remember?.Invoke(true);
        TellSong();
    }

    /// <summary>Quita todo lo que viene; lo que suena sigue.</summary>
    public Action ClearUpcoming()
    {
        var before = queue;
        Edit((all, first) => all.RemoveRange(first, all.Count - first));
        return () => Restore(before);
    }

    /// <summary>
    /// Mueve una de lo que viene. Lugares contados desde la que sigue. Entre las agregadas a mano pasa a ser una de ellas, y fuera de ese grupo deja de serlo, como en la maqueta.
    /// </summary>
    public Action Move(Song song, int to)
    {
        var before = queue;
        Edit((all, first) =>
        {
            var from = all.IndexOf(song);
            if (from < first) return;
            all.RemoveAt(from);
            to = Math.Clamp(Current is { } s ? all.IndexOf(s) + 1 + to : to, first, all.Count);
            var mine = to == first || all[to - 1].Added && all[Math.Min(to, all.Count - 1)].Added;
            all.Insert(to, song with { Added = mine });
            Grouped(all, first);
        });
        return () => Restore(before);
    }

    /// <summary>Las agregadas a mano, primero.</summary>
    private static void Grouped(List<Song> all, int first)
    {
        var rest = all.GetRange(first, all.Count - first);
        all.RemoveRange(first, rest.Count);
        all.AddRange([.. rest.Where(s => s.Added), .. rest.Where(s => !s.Added)]);
    }

    /// <summary>«Deshacer»: lo que viene vuelve a estar como antes. Lo que ya sonó no se repite, y lo agregado después queda al final.</summary>
    private void Restore(List<Song> before) => Edit((all, first) =>
    {
        var gone = all.Take(first).ToHashSet();
        if (Current is { } s && before.IndexOf(s) is > 0 and var at) gone.UnionWith(before.Take(at));
        var known = before.ToHashSet();
        var later = all.Skip(first).Where(x => !known.Contains(x)).ToList();
        all.RemoveRange(first, all.Count - first);
        all.AddRange([.. before.Where(x => !gone.Contains(x)), .. later]);
    });

    /// <summary>Salta a una de lo que viene. Las agregadas a mano que quedan en el camino no se pierden: suenan después de ella.</summary>
    public void Jump(Song song)
    {
        if (!song.Blocked && queue.IndexOf(song) is var to && to > FirstEditable)
            Edit((all, first) =>
            {
                var skipped = all.GetRange(first, to - first).Where(s => s.Added).ToList();
                if (skipped.Count == 0) return;
                all.RemoveAll(skipped.Contains);
                all.InsertRange(all.IndexOf(song) + 1, skipped);
            }, link: false);
        Play(song);
    }

    /// <summary>Aleatorio: mezcla lo que viene, después de lo agregado a mano; al apagarlo vuelve el orden original, con lo agregado después al final.</summary>
    public void ToggleShuffle()
    {
        var on = !Shuffled;
        settings.Shuffle.Value = on;
        PushReplayGain();
        Edit((all, first) =>
        {
            var (mine, rest) = (all.Skip(first).Where(s => s.Added).ToArray(), all.Skip(first).Where(s => !s.Added).ToArray());
            all.RemoveRange(first, all.Count - first);
            if (on)
            {
                unshuffled = [.. rest.Select(s => s.Key)];
                Random.Shared.Shuffle(rest);
            }
            else
            {
                var order = unshuffled.Index().ToDictionary(x => x.Item, x => x.Index);
                rest = [.. rest.OrderBy(s => order.GetValueOrDefault(s.Key, int.MaxValue))];
            }
            all.AddRange([.. mine, .. rest]);
        });
        Tell();
    }

    public void CycleRepeat() => settings.Repeat.Value = (RepeatMode)(((int)Repeat + 1) % 3);

    /// <summary>Cambia la lista ahora y le avisa al motor en su turno.</summary>
    private void Edit(Action<List<Song>, int> edit, bool link = true)
    {
        var first = Math.Min(FirstEditable, queue.Count);
        var all = queue.ToList();
        edit(all, first);
        if (all.Count == queue.Count && all.Index().All(x => x.Item == queue[x.Index] && x.Item.Added == queue[x.Index].Added)) return;
        queue = all;
        PushReplayGain();
        Remember?.Invoke(true);
        TellSong();
        if (link) Relink();
    }

    private void Replace(Song old, Song made)
    {
        var all = queue.ToList();
        if (all.IndexOf(old) is >= 0 and var i) all[i] = made;
        queue = all;
        if (now == old) now = made;
        if (coming == old) coming = made;
        if (unshuffled.IndexOf(old.Key) is >= 0 and var u) unshuffled[u] = made.Key;
        Remember?.Invoke(true);
        TellSong();
    }

    // ------------------------------------------------------------- encadenar la que sigue (D-13)

    /// <summary>Si la que sigue ya no es la que se le entregó al motor, se la cambia, mientras no la haya empezado a leer.</summary>
    private void Relink()
    {
        if (!engineUsed || !running) return;
        Launch(() => InTurn(async () =>
        {
            if (!running || now is not { } song || decoderAt != song.Key || nextQueuedFor != song.Key || (NextOf(song)?.Key ?? 0) == nextAsked) return;
            // Primero sale la anterior: si la nueva no abre, no puede sonar una que ya no está en la cola.
            if (!await Off(() => engine.ClearNext(song.Key))) { Log.Info(Area.Engine, "El motor ya estaba leyendo la siguiente"); return; }
            nextTry.Clear();
            await QueueNext(song, song.Key);
        }));
    }

    /// <summary>Le entrega al motor la que sigue a <paramref name="after"/>. Si no abre, se anota cuándo volver a intentarlo. En su turno.</summary>
    private async Task QueueNext(Song after, int ifDecoding = -1)
    {
        var n = NextOf(after);
        if (after.Key != nextQueuedFor) nextTry.Clear();   // la espera era por la de otra canción
        nextQueuedFor = after.Key;
        nextAsked = n?.Key ?? 0;
        nextGiven = false;
        GaplessNext = null;
        if (n == null) { nextTry.Clear(); return; }
        var mine = outputId;
        queueing = mine;
        try
        {
            var r = await HandWithFallback(n, (media, key) => engine.Next(media, key, ifDecoding));
            nextAsked = r.Song.Key;
            if (r.Cancelled) { nextQueuedFor = 0; return; }
            if (r.Answer.Taken) return;
            if (r.Trouble is { } trouble) { NextFailed(trouble); return; }
            nextTry.Clear();
            nextGiven = true;
            formats[r.Song.Key] = r.Answer.Format!;
            GaplessNext = r.Answer.Gapless;
        }
        finally { if (queueing == mine) queueing = -1; }
    }

    private void NextFailed(OpenTrouble trouble)
    {
        nextTry.Failed(trouble);
        Log.Warn(Area.Engine, $"La siguiente no se pudo abrir ({trouble.Kind}): {trouble.Why}");
    }

    /// <summary>Vuelve a intentar la que sigue (D-342). Llegar al archivo puede tardar mucho sin red: eso no ocupa el turno de nadie.</summary>
    private async Task RetryNext(int id, Song after)
    {
        queueing = id;
        try
        {
            if (NextOf(after) is not { } song) return;
            if (song.Remote)
            {
                try { (await songs.OpenAsync(song, CancellationToken.None)).Source?.Dispose(); }   // ya se llega: lo que bajó queda en la caché
                catch (Exception e) { NextFailed(OpenTrouble.Of(e, song.Remote)); return; }
            }
            await InTurn(async () => { if (running && id == outputId && decoderAt == after.Key && NextOf(after) == song) await QueueNext(after); });
        }
        finally { if (queueing == id) queueing = -1; }
    }

    /// <summary>La salida sonó hasta el final: cambia el formato, se acabó la cola, o la siguiente no se había podido abrir (D-342).</summary>
    private Task OnOutputEnded(int id) => Swapping(async () =>
    {
        // Se detuvo mientras esperaba su turno, o la persona ya eligió otra: suena esa, no la que seguía.
        if (!running || id != outputId || starting > 0 || now is not { } song) return;
        Cancel(ref poll);
        if (NextOf(song) is not { } next) { await EndOfQueue(); return; }
        bound = soundKey;
        var s = await Off(engine.Stats);   // el motor de ahora: pudo recibir la siguiente mientras tanto
        running = false;
        openingAt = 0;
        busy = true;
        if (s.HasNext && s.NextTrack == next.Key)
        {
            var r = await Off(engine.Advance);
            if (r.Format is { } f)
            {
                Log.Info(Area.Output, $"La siguiente tiene otro formato ({f.Label}): se reabre la salida");
                Arrived(next, f);
                if (!await StartOutput(next, f, 0)) NotStarted(next, 0);
                return;
            }
        }
        await PlayFrom(next);
    });

    private async Task EndOfQueue()
    {
        Note("Fin de la cola");
        Closed();
        Ended = true;
        await Quiet();
        Remember?.Invoke(false);
        TellSong();
    }

    /// <summary>
    /// La cola llegó a una que el motor no tenía: último intento (D-342). Si falla solo esa canción, avisa y sigue con la próxima que abra, hasta <see cref="NextTry.MostSkips"/>.
    /// Si no hay red, queda en pausa en ella. Con red y sin respuesta no se sabe cuál de las dos es: se prueba una más. Que el DAC rechace una canción detiene la cola (D-292).
    /// </summary>
    private async Task PlayFrom(Song first)
    {
        void StopAt(Song s, string why) { NotStarted(s, 0); Fail(why); }
        if (nextTry.MustWait) { StopAt(first, Tx.pl_next_busy(first.Title)); return; }
        var song = first;
        Song? unreachable = null;   // la primera a la que no se llegó
        for (var skipped = 0; ; skipped++)
        {
            switch (await OpenSong(song, 0))
            {
                case Opening.Started:
                    if (skipped > 0) Say(skipped == 1 ? Tx.pl_skipped_one(first.Title) : Tx.pl_skipped_many(skipped));
                    return;
                case Opening.Cancelled: return;
                case Opening.NoOutput: NotStarted(attemptedSong ?? song, 0); return;
                case Opening.NoNetwork:
                    var serverBusy = notOpened?.Kind == TroubleKind.Busy;   // a ese no se le pide otra más
                    var at = unreachable ?? attemptedSong ?? song;
                    if (serverBusy || unreachable != null || !online()) { StopAt(at, serverBusy ? Tx.pl_next_busy(at.Title) : Tx.pl_next_offline(at.Title)); return; }
                    unreachable = at;
                    break;
            }
            song = attemptedSong ?? song;
            if (halted && stopping || starting > 0) { NotStarted(song, 0); return; }   // manda lo que pidió la persona
            if (skipped + 1 == NextTry.MostSkips) { StopAt(song, Tx.pl_skips_stop(NextTry.MostSkips)); return; }
            if (StepFrom(song) is not { } next || next == first)
            {
                if (unreachable != null) { StopAt(unreachable, Tx.pl_next_offline(unreachable.Title)); return; }
                now = song;
                await EndOfQueue();
                return;
            }
            song = next;
        }
    }

    // ------------------------------------------------------------- qué copia suena (D-147)

    private CopyPolicy PolicyOf(Song s) => QueuePolicy.Over(s.Rule);

    /// <summary>Cambia la calidad de esta cola y vuelve a elegir la copia de lo que viene; con <paramref name="applyNow"/>, también la que suena, desde el mismo punto.</summary>
    public void SetQueuePolicy(CopyPolicy policy, bool applyNow = false)
    {
        QueuePolicy = policy;
        Launch(async () =>
        {
            var slice = queue.Skip(applyNow ? Math.Max(0, Index) : FirstEditable).Where(s => s.TrackId > 0).Select(s => (s, PolicyOf(s))).ToList();
            var fresh = await songs.ChooseAsync(slice);
            var changed = new Dictionary<int, SongCopy>();
            foreach (var (i, (s, _)) in slice.Index())
                if (fresh[i] is { } c && (c.Id != s.Copy?.Id || c.Offline?.Path != s.Copy.Offline?.Path || c.Available != s.Copy.Available || c.Mode != s.Copy.Mode && !c.OnDevice)) changed[s.Key] = c;
            if (changed.Count == 0) return;
            var playing = Current;
            Edit((all, first) => { for (var i = first; i < all.Count; i++) if (changed.TryGetValue(all[i].Key, out var c)) all[i] = all[i].With(c); });
            if (applyNow && playing != null && playing == Current && changed.TryGetValue(playing.Key, out var mine)) SwapCurrent(playing, mine, playing.Rule);
        });
    }

    /// <summary>«Usar esta copia» en la cola: solo esta vez. Si es la que suena, sigue desde el mismo punto.</summary>
    public void UseCopy(Song song, SongCopy copy)
    {
        var rule = (song.Rule ?? new()) with { Pin = copy.Id, Once = true };
        if (song == Current) SwapCurrent(song, copy with { Why = "once" }, rule);
        else Edit((all, first) => { if (all.IndexOf(song) is var i && i >= first) all[i] = song.With(copy with { Why = "once" }, rule); });
    }

    private void SwapCurrent(Song song, SongCopy copy, CopyPolicy? rule)
    {
        var (at, open) = (Position, running || OnItsWay);
        var made = song.With(copy, rule);
        Replace(song, made);
        if (open) Play(made, Math.Max(0.01, at)); else if (suspended) resumeAt = at;
    }

    // ------------------------------------------------------------- guardar y retomar (D-127)

    /// <summary>La cola de ahora, para guardarla; null si no hay nada que retomar.</summary>
    public SavedQueue? Saved()
    {
        if (Current == null || Ended) return null;
        var (list, loose) = (new JsonArray(), new JsonObject());
        foreach (var (i, s) in queue.Index()) { list.Add((JsonNode)s.TrackId); if (s.File != null) loose[i.ToString()] = new JsonArray(s.File, s.Title, s.Artist, s.Album); }
        var o = new JsonObject { ["songs"] = list, ["added"] = new JsonArray([.. queue.Index().Where(x => x.Item.Added).Select(x => (JsonNode)x.Index)]), ["from"] = From.Name };
        if (loose.Count > 0) o["files"] = loose;
        if (From.Where is { } w) o["where"] = new JsonArray(w.Page, w.Id, w.Part, w.Query);
        return new(o.ToJsonString(), Index, Position);
    }

    /// <summary>Lo que hay que buscar en la biblioteca para retomar una cola guardada: el id de cada canción, o la canción misma si es un archivo suelto, y si se agregó a mano.</summary>
    public static (IReadOnlyList<(long Track, Song? Loose, bool Added)> Songs, Origin From) Read(string json)
    {
        using var doc = JsonDocument.Parse(json);
        var o = doc.RootElement;
        var added = o.GetProperty("added").EnumerateArray().Select(x => x.GetInt32()).ToHashSet();
        var files = o.TryGetProperty("files", out var found) ? found : default;
        Song? Loose(int i) => files.ValueKind == JsonValueKind.Object && files.TryGetProperty(i.ToString(), out var f) && f.GetArrayLength() == 4 ? new(f[1].GetString()!, f[2].GetString()!, f[3].GetString()!) { File = f[0].GetString() } : null;
        var all = o.GetProperty("songs").EnumerateArray().Select((x, i) => (x.GetInt64(), Loose(i), added.Contains(i))).ToList();
        Place? where = o.TryGetProperty("where", out var w) && w.GetArrayLength() == 4 ? new(w[0].GetString()!, w[1].GetString()!, w[2].GetString()!, w[3].GetString()!) : null;
        return (all, new(o.Text("from"), where));
    }

    /// <summary>La cola guardada, en pausa: Reproducir abre la salida y sigue en ese punto. Si mientras tanto ya se puso otra, no hace nada.</summary>
    public void Restore(IReadOnlyList<Song> list, int index, double at, Origin from)
    {
        if (queue.Count > 0 || index < 0 || index >= list.Count) return;
        (queue, now, From) = ([.. list], list[index], from);
        decoderAt = now.Key;
        (suspended, resumeAt) = (true, Math.Max(0, at));
        PushReplayGain();
        Log.Info(Area.Engine, $"Cola retomada: {list.Count} canciones, en la {index + 1}, a los {Fmt.Time(at)}");
        TellSong();
    }
}
