using System.Collections.Concurrent;
using System.Diagnostics;
using System.Threading.Channels;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Tags;

namespace Nimbeat.Scan;

/// <summary>
/// Escaneo de una fuente con archivos (D-42, <c>Scanner.kt</c>): lista lo que hay, lo compara con lo guardado y lee solo lo nuevo o cambiado. Lee varios archivos a la vez y guarda
/// por carpetas: si se cancela o se cierra la app, lo leído queda y la próxima vez sigue desde ahí.
/// <para>Solo se quita lo que falta en una lista completa. Un archivo que cambió de carpeta o de nombre se reconoce y conserva su copia: con ella van el historial, lo fijado en una
/// playlist y su análisis. Me gusta y playlists van por la clave de la canción.</para>
/// </summary>
/// <param name="merge">Juntar las copias de una misma canción (<see cref="Settings.Duplicates"/>).</param>
public sealed class Scanner(LibraryDatabase db, ArtStore art, Func<bool> merge)
{
    private const int MostCover = 12 << 20, FilesAtOnce = 200, UnitsAhead = 12, FilesPerWrite = 500;
    private static readonly TimeSpan BetweenWrites = TimeSpan.FromSeconds(1), BetweenReports = TimeSpan.FromMilliseconds(150);
    /// <summary>Lleva al final la revisión de un archivo que se agregó sin leer, porque no está descargado.</summary>
    private const string Unread = "*";

    /// <summary>Un archivo ya leído. Sin etiquetas: el lector no lo entiende. <paramref name="Failed"/>: no se pudo abrir, y se vuelve a intentar.</summary>
    private sealed record FileRead(SourceFile File, TrackTags? Tags, bool Failed);
    /// <param name="Covers">La portada que trae cada álbum dentro de sus archivos.</param>
    /// <param name="Loose">La imagen suelta de la carpeta, y si se llama como una portada (si no, es la única que hay).</param>
    private sealed record Unit(string Folder, List<FileRead> Files, IReadOnlyDictionary<string, string> Covers, (string Path, bool Named)? Loose);

    /// <summary>Lo de un escaneo que comparten sus partes.</summary>
    private sealed class Job(long id, SourceEntity options, IFileSource source, CancellationToken cancel)
    {
        public readonly long Id = id;
        public readonly IFileSource Source = source;
        public readonly CancellationToken Cancel = cancel;
        public readonly bool ByFolder = options.OrganizeBy == Organize.Folders, EmbeddedFirst = options.Cover == CoverFrom.Embedded;
        public readonly SemaphoreSlim Gate = new(Math.Max(1, source.Concurrency));
        public required ILookup<string, SourceFile> Images { get; init; }
        /// <summary>Álbumes, por carpeta y clave, que ya tienen portada o que otra canción ya está buscando.</summary>
        public required ConcurrentDictionary<(string Folder, string Album), bool> Covered { get; init; }
        public int Read;
        private int complaints;
        /// <summary>Un archivo que no se pudo leer bien, sin su nombre. Si son muchos, solo los primeros: el registro no puede ser eso.</summary>
        public void Complain(SourceFile f, string what, Exception? e = null) { if (Interlocked.Increment(ref complaints) <= 20) Log.Warn(Area.Scan, $"Un archivo {f.Extension} de {f.Size >> 10} KB {what}", e); }
    }

    /// <param name="byHand">Lo pidió la persona: solo así una carpeta que quedó vacía vacía también la fuente.</param>
    public async Task ScanAsync(long id, IFileSource source, bool byHand, Action<ScanState> report, CancellationToken cancel)
    {
        var clock = Stopwatch.StartNew();
        report(new(ScanPhase.Listing));
        var listing = await source.ListAsync(n => report(new(ScanPhase.Listing, n)), cancel).ConfigureAwait(false);
        var listed = clock.Elapsed;
        var (options, known, withArt) = await db.ReadAsync(s => (s.Sources.Get(id), s.Instances.Known(id).ToDictionary(k => k.Location), s.Instances.AlbumsWithArt(id)), cancel).ConfigureAwait(false);
        if (options == null) return;   // la quitaron mientras se listaba

        var present = new Dictionary<string, SourceFile>();
        foreach (var f in listing.Audio) present[f.Location] = f;
        if (listing.Complete && present.Count == 0 && known.Count > 0 && !byHand) throw new SourceTroubleException(SourceTrouble.Empty, "La carpeta está vacía y antes tenía música: no se quita nada");
        var complete = listing.Complete && !known.Values.Any(k => listing.Closed.Any(c => k.Folder == c || k.Location == c || k.Folder.StartsWith(c + "/", StringComparison.Ordinal)));
        if (!complete && listing.Complete) Log.Warn(Area.Scan, "Hay carpetas con música que ahora no dejan leer: no se quita nada");

        var moved = complete ? await MoveAsync(id, known, present, cancel).ConfigureAwait(false) : 0;
        var gone = complete ? known.Values.Where(k => !present.ContainsKey(k.Location)).ToList() : [.. listing.Removed.Select(known.GetValueOrDefault).OfType<KnownFile>()];
        // Carpetas que solo perdieron archivos: se vuelve a decidir el artista de sus álbumes.
        var shrunk = gone.Select(k => k.Folder).ToHashSet();
        if (gone.Count > 0) await db.WriteAsync(s => s.Instances.Delete(id, gone.Select(k => k.Location)), cancel).ConfigureAwait(false);

        var pending = present.Values.Where(f => !IsSame(known.GetValueOrDefault(f.Location)?.Rev, f)).ToList();
        var fresh = pending.Where(f => !known.ContainsKey(f.Location)).ToList();
        var job = new Job(id, options, source, cancel)
        {
            Images = listing.Images.ToLookup(i => i.Folder), Covered = new(withArt.Select(a => KeyValuePair.Create((a.Folder, a.Key[..a.Key.IndexOf('|')]), true)).DistinctBy(p => p.Key)),
        };
        if (job.ByFolder && fresh.Count > 0) await PlaceByFolderAsync(job, fresh).ConfigureAwait(false);

        var unread = listing.Closed.Count;
        ScanState Now() => new(ScanPhase.Reading, Volatile.Read(ref job.Read), pending.Count);
        report(Now());
        if (pending.Count > 0) unread += await ReadAllAsync(job, pending, shrunk, () => report(Now())).ConfigureAwait(false);
        await LateCoversAsync(job, pending).ConfigureAwait(false);
        await db.WriteAsync(s =>
        {
            var librarian = new Librarian(s, merge());
            foreach (var folder in shrunk) librarian.Attach(s.Instances.OfFolder(id, folder));
            s.Tracks.DeleteOrphans();
            s.Sources.SetScanned(id, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), listing.Cursor ?? options.Cursor);
        }, cancel).ConfigureAwait(false);
        report(new(ScanPhase.Done, pending.Count, pending.Count) { New = fresh.Count, Changed = pending.Count - fresh.Count - moved, Removed = gone.Count, Unread = unread });
        Log.Info(Area.Scan, $"Fuente {id} al día en {clock.Elapsed.TotalSeconds:0.0} s (la lista, {listed.TotalSeconds:0.0}): {present.Count} canciones, {fresh.Count} nuevas, {pending.Count - fresh.Count - moved} cambiadas, {moved} movidas, {gone.Count} quitadas, {unread} sin leer. {source.Cost}".TrimEnd());
    }

    /// <summary>Lo guardado corresponde a ese archivo. Uno que dejó de estar descargado no cambió.</summary>
    private static bool IsSame(string? rev, SourceFile f) => rev == f.Rev || f.Asleep && rev == f.Rev + Unread;

    /// <summary>
    /// Archivos que cambiaron de carpeta o de nombre: los reconoce por su revisión, que lleva tamaño y fecha exacta. Conservan su copia y su historial, y quedan por leer. Sirve
    /// también cuando se corre una numeración (01 pasa a 02, y 02 a 03). Deja <paramref name="known"/> como quedó la base.
    /// </summary>
    private async Task<int> MoveAsync(long id, Dictionary<string, KnownFile> known, Dictionary<string, SourceFile> present, CancellationToken cancel)
    {
        var lost = known.Values.Where(k => k.Rev.Length > 0 && !(present.TryGetValue(k.Location, out var f) && IsSame(k.Rev, f))).ToLookup(k => k.Rev.TrimEnd(Unread[0]));
        if (lost.Count == 0) return 0;
        var moves = new List<(KnownFile From, SourceFile To)>();
        foreach (var found in present.Values.Where(f => !IsSame(known.GetValueOrDefault(f.Location)?.Rev, f)).GroupBy(f => f.Rev))
        {
            var (from, to) = (lost[found.Key].ToList(), found.ToList());
            // Varios archivos iguales: se emparejan los que conservan el nombre y, si queda uno de cada lado, ese.
            foreach (var t in to.ToList())
                if (from.Find(k => NameOf(k.Location) == t.Name) is { } same) { moves.Add((same, t)); from.Remove(same); to.Remove(t); }
            if (from.Count == 1 && to.Count == 1) moves.Add((from[0], to[0]));
        }
        if (moves.Count == 0) return 0;
        var taken = moves.Select(m => m.From.Location).ToHashSet();
        // En el lugar nuevo había otro archivo, que ya no está.
        var replaced = moves.Select(m => m.To.Location).Where(l => known.ContainsKey(l) && !taken.Contains(l)).ToList();
        await db.WriteAsync(s =>
        {
            if (replaced.Count > 0) s.Instances.Delete(id, replaced);
            foreach (var l in replaced) s.History.Move(id, l, "\u0001" + l);   // lo escuchado ahí no es de la que llega
            // En dos pasos, porque un lugar nuevo puede ser todavía el viejo de otro.
            foreach (var (from, to) in moves) { s.Instances.Move(from.Id, "\u0001" + from.Id, to.Uri, to.Path, to.Folder); s.History.Move(id, from.Location, "\u0001" + from.Id); }
            foreach (var (from, to) in moves) { s.Instances.Move(from.Id, to.Location, to.Uri, to.Path, to.Folder); s.History.Move(id, "\u0001" + from.Id, to.Location); }
        }, cancel).ConfigureAwait(false);
        foreach (var l in replaced) known.Remove(l);
        foreach (var l in taken) known.Remove(l);
        foreach (var (from, to) in moves) known[to.Location] = new(from.Id, to.Location, to.Folder, "");
        Log.Info(Area.Scan, $"{moves.Count} archivos cambiaron de lugar o de nombre");
        return moves.Count;
    }
    private static string NameOf(string path) => path[(path.LastIndexOf('/') + 1)..];

    /// <summary>
    /// Por carpetas (D-122) lo nuevo entra ya con los datos de la ruta: la biblioteca aparece con la lista. Queda sin revisión, así la lectura que sigue lo completa y, si se corta, se
    /// retoma.
    /// </summary>
    private async Task PlaceByFolderAsync(Job job, List<SourceFile> fresh)
    {
        foreach (var some in fresh.GroupBy(f => f.Folder).Chunk(50))
            await db.WriteAsync(s =>
            {
                var librarian = new Librarian(s, merge());
                foreach (var folder in some)
                {
                    foreach (var f in folder) s.Instances.Insert(CopyOf(job.Id, f, null) with { Rev = "" });
                    librarian.Attach(s.Instances.OfFolder(job.Id, folder.Key));
                }
            }, job.Cancel).ConfigureAwait(false);
    }

    // ------------------------------------------------------------- leer

    /// <summary>Lee los archivos por carpetas, varias a la vez, y las guarda en orden. Devuelve cuántos no se pudieron abrir.</summary>
    private async Task<int> ReadAllAsync(Job job, List<SourceFile> pending, HashSet<string> shrunk, Action report)
    {
        using var stop = CancellationTokenSource.CreateLinkedTokenSource(job.Cancel);
        var ahead = Channel.CreateBounded<Task<Unit>>(UnitsAhead);
        var reading = new ConcurrentBag<Task>();
        var feeding = Task.Run(async () =>
        {
            try
            {
                foreach (var folder in pending.GroupBy(f => f.Folder).OrderBy(g => g.Key, StringComparer.Ordinal))
                    foreach (var (n, files) in folder.OrderBy(f => f.Path, StringComparer.Ordinal).Chunk(FilesAtOnce).Index())   // una carpeta enorme se guarda por partes
                    {
                        var unit = ReadUnitAsync(job, folder.Key, files, loose: n == 0, stop.Token);
                        reading.Add(unit);
                        await ahead.Writer.WriteAsync(unit, stop.Token).ConfigureAwait(false);
                    }
                ahead.Writer.Complete();
            }
            catch (Exception e) { ahead.Writer.Complete(e); }
        }, stop.Token);

        // Se guarda de a varias carpetas, cerca de una vez por segundo: guardar cada una haría que las pantallas se redibujen sin parar.
        var (ready, count, failed, last, told) = (new List<Unit>(), 0, 0, Stopwatch.StartNew(), Stopwatch.StartNew());
        async Task SaveAsync(CancellationToken cancel)
        {
            if (ready.Count == 0) return;
            await db.WriteAsync(s => { foreach (var u in ready) Save(s, job, u); }, cancel).ConfigureAwait(false);
            foreach (var u in ready) shrunk.Remove(u.Folder);
            ready.Clear();
            count = 0;
            last.Restart();
            report();
        }
        var first = true;
        try
        {
            await foreach (var task in ahead.Reader.ReadAllAsync(stop.Token).ConfigureAwait(false))
            {
                while (!task.IsCompleted)
                {
                    await Task.WhenAny(task, Task.Delay(BetweenReports, stop.Token)).ConfigureAwait(false);
                    if (told.Elapsed > BetweenReports) { told.Restart(); report(); }
                    if (last.Elapsed > BetweenWrites) await SaveAsync(job.Cancel).ConfigureAwait(false);
                    stop.Token.ThrowIfCancellationRequested();
                }
                var unit = await task.ConfigureAwait(false);
                ready.Add(unit);
                count += unit.Files.Count;
                failed += unit.Files.Count(f => f.Failed);
                if (first || count >= FilesPerWrite || last.Elapsed > BetweenWrites) { await SaveAsync(job.Cancel).ConfigureAwait(false); first = false; }
            }
        }
        finally
        {
            stop.Cancel();
            await feeding.ContinueWith(_ => { }, TaskScheduler.Default).ConfigureAwait(false);
            await Task.WhenAll(reading).ContinueWith(t => _ = t.Exception, TaskScheduler.Default).ConfigureAwait(false);
            await SaveAsync(CancellationToken.None).ConfigureAwait(false);   // también si se canceló: lo leído queda
        }
        return failed;
    }

    /// <summary>Las etiquetas de unos archivos de una carpeta y su portada (D-122): la imagen suelta o la que traen adentro, según la fuente; si falta la preferida, la otra.</summary>
    private async Task<Unit> ReadUnitAsync(Job job, string folder, SourceFile[] files, bool loose, CancellationToken stop)
    {
        var cover = CoverIn(job, folder);
        // Una imagen que no se llama como una portada puede ser cualquier cosa: se busca además la de los archivos.
        var inside = job.EmbeddedFirst || cover is not { Named: true };
        var (covers, skipped) = (new ConcurrentDictionary<string, string>(), new ConcurrentQueue<(string Album, SourceFile File)>());

        async Task<FileRead> Read(SourceFile f, bool picture)
        {
            await job.Gate.WaitAsync(stop).ConfigureAwait(false);
            try
            {
                if (f.Asleep) return new(f, null, false);
                string? claimed = null;
                bool Want(TrackTags t)
                {
                    var album = Librarian.AlbumKey(CopyOf(job.Id, f, t), job.ByFolder);
                    if (job.Covered.TryAdd((folder, album), true)) { claimed = album; return true; }
                    if (!covers.ContainsKey(album)) skipped.Enqueue((album, f));
                    return false;
                }
                var r = await job.Source.OpenAsync(f, src => AudioTagReader.ReadAsync(src, picture ? Want : null), stop).ConfigureAwait(false);
                if (claimed != null)
                {
                    if (r?.Picture is { } image && await art.SaveAsync(image).ConfigureAwait(false) is { } path) covers[claimed] = path;
                    else job.Covered.TryRemove((folder, claimed), out _);
                }
                if (r?.Damaged == true) job.Complain(f, "está dañado o cortado: queda lo que se alcanzó a leer");
                return new(f, r == null ? null : r.Tags with { Lyrics = "" }, false);
            }
            catch (Exception e) when (e is not (OperationCanceledException or SourceTroubleException)) { job.Complain(f, "no se pudo abrir: se vuelve a intentar la próxima vez", e); return new(f, null, true); }
            finally { job.Gate.Release(); Interlocked.Increment(ref job.Read); }
        }

        var read = await Task.WhenAll(files.Select((f, n) => Read(f, inside && (job.Source.Cheap || n == 0 && loose)))).ConfigureAwait(false);
        // Un álbum cuya primera canción no traía portada: se mira en alguna más.
        foreach (var some in skipped.GroupBy(x => x.Album))
            foreach (var (album, file) in some.Take(3))
                if (!covers.ContainsKey(album) && !job.Covered.ContainsKey((folder, album))) { await Read(file, picture: true).ConfigureAwait(false); Interlocked.Decrement(ref job.Read); }

        (string, bool)? saved = null;
        if (loose && cover is { } c && (c.Named && !job.EmbeddedFirst || covers.IsEmpty) && await SaveLooseAsync(job, c.File, stop).ConfigureAwait(false) is { } made) saved = (made, c.Named);
        return new(folder, [.. read], covers, saved);
    }

    private async Task<string?> SaveLooseAsync(Job job, SourceFile image, CancellationToken stop)
    {
        await job.Gate.WaitAsync(stop).ConfigureAwait(false);
        try { return await job.Source.ReadAsync(image, MostCover, stop).ConfigureAwait(false) is { } bytes ? await art.SaveAsync(bytes).ConfigureAwait(false) : null; }
        finally { job.Gate.Release(); }
    }

    private static (SourceFile File, bool Named)? CoverIn(Job job, string folder)
    {
        if (BestCover([.. job.Images[folder]]) is { } own) return own;
        // La de un álbum de varios discos suele estar en la carpeta que los contiene.
        var cut = folder.LastIndexOf('/');
        return PathTags.IsDisc(folder[(cut + 1)..]) && BestCover([.. job.Images[cut < 0 ? "" : folder[..cut]]]) is { Named: true } above ? above : null;
    }

    private static readonly string[] CoverNames = ["cover", "folder", "front", "albumart", "album", "art"];

    /// <summary>La imagen que una carpeta usa de portada: una con un nombre conocido o, si no, la única que haya.</summary>
    public static (SourceFile File, bool Named)? BestCover(IReadOnlyList<SourceFile> images)
    {
        static string Bare(SourceFile f) => System.IO.Path.GetFileNameWithoutExtension(f.Name).ToLowerInvariant();
        foreach (var name in CoverNames) if (images.FirstOrDefault(i => Bare(i) == name) is { } exact) return (exact, true);
        if (images.FirstOrDefault(i => CoverNames.Any(n => Bare(i).StartsWith(n, StringComparison.Ordinal))) is { } close) return (close, true);
        return images.Count == 1 ? (images[0], false) : null;
    }

    // ------------------------------------------------------------- guardar

    private void Save(SqlSession s, Job job, Unit u)
    {
        var touched = new HashSet<string>();   // los álbumes de la carpeta que cambiaron
        foreach (var (f, tags, failed) in u.Files)
        {
            var (old, now) = (s.Instances.At(job.Id, f.Location), CopyOf(job.Id, f, tags));
            if (failed) { if (old != null) continue; now = now with { Rev = "" }; }   // no se pudo abrir: queda por leer
            else if (f.Asleep) now = (old is { FromPath: false } ? old with { Size = f.Size } : now) with { Rev = f.Rev + Unread };   // lo que ya se sabía vale más que su ruta
            touched.Add(Librarian.AlbumKey(now, job.ByFolder));
            if (old != null) touched.Add(Librarian.AlbumKey(old, job.ByFolder));
            if (old == null) s.Instances.Insert(now); else s.Instances.Update(now with { Id = old.Id, TrackId = old.TrackId });
        }
        var all = s.Instances.OfFolder(job.Id, u.Folder);
        foreach (var album in new Librarian(s, merge()).Attach(all, touched).GroupBy(p => p.Album, p => Names.Key(p.Copy.Album)))
        {
            if (s.Albums.Art(album.Key) != null) continue;
            var inside = album.Select(k => u.Covers.GetValueOrDefault(k)).FirstOrDefault(p => p != null);
            // Una imagen suelta que no se llama como portada vale si no hay otra y la carpeta es de un solo álbum.
            var (named, lone) = u.Loose is { } l ? l.Named ? (l.Path, null) : (null, all.DistinctBy(c => Librarian.AlbumKey(c, job.ByFolder)).Count() == 1 ? l.Path : null) : default((string?, string?));
            if (((job.EmbeddedFirst ? inside ?? named : named ?? inside) ?? lone) is { } path) s.Albums.SetArt(album.Key, path);
        }
    }

    private static InstanceEntity CopyOf(long source, SourceFile f, TrackTags? t)
    {
        var p = PathTags.Parse(f.Path);
        static string Or(string? a, string b) => string.IsNullOrWhiteSpace(a) ? b : a;
        var format = f.Extension switch { _ when t?.Codec is { Length: > 0 } codec => codec, "m4a" or "mp4" => "AAC", "oga" => "OGG", "aif" or "aifc" => "AIFF", var ext => ext.ToUpperInvariant() };
        return new(source, f.Location, f.Uri, f.Path, f.Folder, f.Rev, f.Size, null, format, Or(t?.Title, p.Title), Or(t?.Artist, p.Artist), Or(t?.Album, p.Album), t?.AlbumArtist ?? "", t?.Genre ?? "",
            t?.Year ?? 0, t is { Disc: > 0 } ? t.Disc : p.Disc, t is { Track: > 0 } ? t.Track : p.Track, t?.DurationMs ?? 0, t?.SampleRate ?? 0, t?.BitDepth ?? 0, t?.Channels ?? 0, t?.BitrateKbps ?? 0,
            t?.Isrc ?? "", t?.MbRecording ?? "", FromPath: t?.HasText != true, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
    }

    // ------------------------------------------------------------- portadas

    /// <summary>Una portada suelta que apareció después, en una carpeta cuyas canciones no cambiaron.</summary>
    private async Task LateCoversAsync(Job job, List<SourceFile> pending)
    {
        if (job.Images.Count == 0) return;
        var just = pending.Select(f => f.Folder).ToHashSet();
        foreach (var folder in (await db.ReadAsync(s => s.Instances.FoldersWithoutArt(job.Id), job.Cancel).ConfigureAwait(false)).Where(f => !just.Contains(f)))
            if (CoverIn(job, folder) is { Named: true } cover && await SaveLooseAsync(job, cover.File, job.Cancel).ConfigureAwait(false) is { } path)
                await db.WriteAsync(s => { foreach (var a in s.Instances.AlbumsOfFolder(job.Id, folder)) if (s.Albums.Art(a) == null) s.Albums.SetArt(a, path); }, job.Cancel).ConfigureAwait(false);
    }

    /// <summary>
    /// Cambió la portada preferida de la fuente (D-122): una lectura por carpeta, sin volver a leer etiquetas. Si la preferida no existe en una, el álbum conserva la que tenía.
    /// </summary>
    public async Task RefreshCoversAsync(long id, IFileSource source, Action<ScanState> report, CancellationToken cancel)
    {
        report(new(ScanPhase.Listing));
        var listing = await source.ListAsync(n => report(new(ScanPhase.Listing, n)), cancel).ConfigureAwait(false);
        if (await db.ReadAsync(s => s.Sources.Get(id), cancel).ConfigureAwait(false) is not { } options) return;
        var job = new Job(id, options, source, cancel) { Images = listing.Images.ToLookup(i => i.Folder), Covered = new() };
        var (folders, done) = (listing.Audio.GroupBy(f => f.Folder).ToList(), 0);
        foreach (var some in folders.Chunk(job.Source.Concurrency * 4))
        {
            var made = await Task.WhenAll(some.Select(async g =>
            {
                if (job.EmbeddedFirst) return (await ReadUnitAsync(job, g.Key, [.. g.OrderBy(f => f.Path, StringComparer.Ordinal).Take(FilesAtOnce)], loose: false, cancel).ConfigureAwait(false)) with { Loose = null };
                return new Unit(g.Key, [], new Dictionary<string, string>(), CoverIn(job, g.Key) is { Named: true } c && await SaveLooseAsync(job, c.File, cancel).ConfigureAwait(false) is { } path ? (path, true) : null);
            })).ConfigureAwait(false);
            await db.WriteAsync(s =>
            {
                foreach (var u in made)
                {
                    if (u.Loose is { } loose) foreach (var a in s.Instances.AlbumsOfFolder(id, u.Folder)) s.Albums.SetArt(a, loose.Path);
                    if (u.Covers.Count == 0) continue;
                    foreach (var c in s.Instances.OfFolder(id, u.Folder))
                        if (c.TrackId is { } t && u.Covers.TryGetValue(Librarian.AlbumKey(c, job.ByFolder), out var path) && s.Tracks.Get(t) is { } track) s.Albums.SetArt(track.AlbumId, path);
                }
            }, cancel).ConfigureAwait(false);
            report(new(ScanPhase.Reading, done += some.Length, folders.Count));
        }
        report(new(ScanPhase.Done, folders.Count, folders.Count));
    }
}
