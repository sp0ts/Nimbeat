using System.Diagnostics;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Scan;
using Nimbeat.Settings;
using Xunit.Abstractions;
using static Nimbeat.Tests.Bits;

namespace Nimbeat.Tests;

/// <summary>Carpetas de verdad en el disco: listarlas, vigilarlas y todo el servicio de biblioteca encima.</summary>
public sealed class LocalLibraryTests(ITestOutputHelper output) : IAsyncLifetime
{
    private readonly Temp dir = new();
    private readonly AppSettings settings = new(null);
    private LibraryDatabase db = null!;
    private MusicLibrary library = null!;
    private string Music => dir["Música"];

    async Task IAsyncLifetime.InitializeAsync()
    {
        Directory.CreateDirectory(Music);
        db = await LibraryDatabase.OpenAsync(dir["library.db"]);
        library = new(Task.FromResult(db), settings, new ArtStore(dir["art"]), _ => new(Fast: true, Portable: false));
    }
    async Task IAsyncLifetime.DisposeAsync() { await library.DisposeAsync(); await db.DisposeAsync(); settings.Dispose(); dir.Dispose(); }

    private string Put(string path, params string[] fields)
    {
        var full = Path.Combine(Music, path);
        Directory.CreateDirectory(Path.GetDirectoryName(full)!);
        File.WriteAllBytes(full, Flac(fields.Length > 0 ? fields : ["TITLE=" + Path.GetFileNameWithoutExtension(path), "ARTIST=A", "ALBUM=" + Path.GetFileName(Path.GetDirectoryName(full)!)]));
        return full;
    }
    private static async Task Until(Func<Task<bool>> ready, string what)
    {
        for (var i = 0; i < 300; i++) { if (await ready()) return; await Task.Delay(50); }
        Assert.Fail("No pasó: " + what);
    }
    private Task Idle() => Until(() => Task.FromResult(!library.Busy), "terminar de leer");
    private async Task<long> Add(string? path = null) { var id = (await library.AddFolderAsync(path ?? Music)).Id; await Idle(); return id; }
    private Task<List<string>> Titles() => db.ReadAsync(s => s.Tracks.All().ConvertAll(t => t.Title));

    private static Task<SourceListing> List(string root) => new LocalFolder(root).ListAsync(_ => { }, default);

    [Fact]
    public async Task ListingAFolder()
    {
        Put("Japón/東京事変/教育/01 林檎の唄.flac"); Put("Ñandú/Ünïcode 🎵/ａ.FLAC"); Put("suelta.flac");
        var deep = string.Join('/', Enumerable.Repeat("carpeta con un nombre bastante largo para una ruta", 8)) + "/final.flac";   // más de 400 letras
        Put(deep);
        Put(".oculta/x.flac"); File.SetAttributes(Path.Combine(Music, ".oculta"), FileAttributes.Hidden); Put("._basura.flac");
        if (OperatingSystem.IsWindows()) Put("...And Justice for All/One.flac");   // en Linux, un punto delante es oculto
        File.WriteAllText(Path.Combine(Music, "notas.txt"), "x"); File.WriteAllBytes(Path.Combine(Music, "cover.jpg"), Image);
        var outside = Directory.CreateDirectory(dir["fuera"]).FullName;
        File.WriteAllBytes(Path.Combine(outside, "enlazada.flac"), Flac(["TITLE=E"]));
        Directory.CreateSymbolicLink(Path.Combine(Music, "enlace"), outside);
        Directory.CreateSymbolicLink(Path.Combine(outside, "de vuelta"), Music);   // un círculo
        Directory.CreateSymbolicLink(Path.Combine(Music, "a mí misma"), Music);
        Directory.CreateSymbolicLink(Path.Combine(Music, "otra vez"), outside);   // la misma, otra vez: no se repite
        Directory.CreateSymbolicLink(Path.Combine(Music, "rota"), dir["no existe"]);

        var l = await List(Music);
        Assert.True(l.Complete);
        var linked = l.Audio.Single(f => f.Name == "enlazada.flac");
        if (OperatingSystem.IsWindows()) Assert.Contains(l.Audio, f => f.Path == "...And Justice for All/One.flac");
        Assert.Equal(new[] { "Japón/東京事変/教育/01 林檎の唄.flac", "Ñandú/Ünïcode 🎵/ａ.FLAC", "suelta.flac", deep, linked.Path }.Order(), l.Audio.Select(f => f.Path).Where(p => !p.StartsWith("...", StringComparison.Ordinal)).Order());
        Assert.Contains(linked.Path, new[] { "enlace/enlazada.flac", "otra vez/enlazada.flac" });
        Assert.Equal(["rota"], l.Closed);   // por si el disco del otro lado vuelve
        Assert.Equal(["cover.jpg"], l.Images.Select(f => f.Path));
        Assert.All(l.Audio, f => Assert.True(File.Exists(f.Uri) && f.Size > 0));
        Assert.Equal(SourceTrouble.Away, (await Assert.ThrowsAsync<SourceTroubleException>(() => List(dir["no existe"]))).Trouble);

        Assert.True(LocalFolder.IsAsleep((FileAttributes)0x400000 | FileAttributes.Archive));
        Assert.False(LocalFolder.IsAsleep(FileAttributes.Archive | FileAttributes.ReadOnly));
    }

    [Fact]
    public async Task ALongPathIsReadAndItsFileIsFound()
    {
        Put(string.Join('/', Enumerable.Repeat("carpeta con un nombre bastante largo para una ruta", 8)) + "/東京.flac", "TITLE=Honda", "ARTIST=A", "ALBUM=B");
        await Add();
        var song = (await db.ReadAsync(s => s.Tracks.Songs(0))).Single();
        var copy = Assert.Single(await new CopyChooser(() => Task.FromResult(db), () => new(false, false), () => true).ForAsync([(song.Id, new())]))!;
        Assert.Equal(("Honda", true, true), (song.Title, copy.Available, File.Exists(copy.LocalPath)));
    }

    [Fact]
    public async Task AFolderThatGoesAwayLosesNothing()
    {
        Put("B/uno.flac"); Put("B/dos.flac");
        var id = await Add();
        var (copies, track) = await db.ReadAsync(s => (s.Instances.OfSource(id), s.Tracks.All()[0].Id));
        await db.WriteAsync(s => { s.Likes.Like(track, 1); s.History.Add(new(id, copies[0].Location, 5)); });
        Directory.Move(Music, dir["desconectado"]);
        await library.ScanAsync(id);
        Assert.Equal((ScanPhase.Failed, SourceTrouble.Away), (library.StateOf(id)!.Phase, library.StateOf(id)!.Problem!.Trouble));
        var saved = SourceProblem.Parse((await db.ReadAsync(s => s.Sources.Get(id)))!.LastError)!;
        Assert.Equal(SourceTrouble.Away, saved.Trouble);
        Assert.Matches("^[A-Z]{3}-[0-9A-F]{4}$", saved.Code);
        Assert.Equal(2, (await Titles()).Count);

        Directory.Move(dir["desconectado"], Music);
        await library.ScanAsync(id);
        Assert.Equal((ScanPhase.Done, 0), (library.StateOf(id)!.Phase, library.StateOf(id)!.Total));   // nada que volver a leer
        Assert.Null((await db.ReadAsync(s => s.Sources.Get(id)))!.LastError);
        Assert.Equal((2, 1, 1), ((await Titles()).Count, await db.ReadAsync(s => s.Likes.Count()), (await db.ReadAsync(s => s.History.Page(5, 0))).Count));
    }

    [Fact]
    public async Task FoldersInsideOthers()
    {
        Put("Rock/B/uno.flac"); Put("Jazz/C/dos.flac"); Put("Jazz/C/tres.flac");
        var rock = await Add(Path.Combine(Music, "Rock"));
        var at = (await db.ReadAsync(s => s.Instances.OfSource(rock))).Single();
        await db.WriteAsync(s => s.History.Add(new(rock, at.Location, 5)));
        Assert.Equal((rock, true), (await library.AddFolderAsync(Path.Combine(Music, "Rock", "B"))) is var x ? (x.Id, x.Already) : default);
        await Idle();
        // La que la contiene la absorbe: la misma copia, con su historial, y nada repetido
        var all = await Add();
        Assert.Equal([all], (await db.ReadAsync(s => s.Sources.All())).Select(s => s.Id));
        var copies = await db.ReadAsync(s => s.Instances.OfSource(all));
        Assert.Equal(["Jazz/C/dos.flac", "Jazz/C/tres.flac", "Rock/B/uno.flac"], copies.Select(c => c.Location).Order());
        Assert.Equal((at.Id, "Rock/B"), copies.Where(c => c.Title == "uno").Select(c => (c.Id, c.Folder)).Single());
        Assert.Equal("uno", (await db.ReadAsync(s => s.History.Page(5, 0))).Single().Title);
        Assert.Equal(all, (await library.AddFolderAsync(Music)).Id);
        Assert.Equal(2, (await db.ReadAsync(s => s.Sources.All())).Single().ColorIndex);   // el color de este PC (D-175)
    }

    [Fact]
    public async Task ChangingTheFolderOfASource()
    {
        Put("B/uno.flac"); Put("B/dos.flac");
        var id = await Add();
        var before = await db.ReadAsync(s => s.Instances.OfSource(id));
        Directory.Move(Music, dir["Otro lugar"]);
        Assert.True(await library.MoveAsync(id, dir["Otro lugar"]));
        await Idle();
        Assert.Equal((ScanPhase.Done, 0), (library.StateOf(id)!.Phase, library.StateOf(id)!.Total));
        var after = await db.ReadAsync(s => s.Instances.OfSource(id));
        Assert.Equal(before.Select(c => (c.Id, c.Location)), after.Select(c => (c.Id, c.Location)));
        Assert.All(after, c => Assert.True(File.Exists(c.Uri)));
        // A una vacía: no borra, lo dice
        Directory.CreateDirectory(dir["vacía"]);
        Assert.True(await library.MoveAsync(id, dir["vacía"]));
        await Idle();
        Assert.Equal((SourceTrouble.Empty, 2), (library.StateOf(id)!.Problem!.Trouble, (await Titles()).Count));
        // Ni a una que ya es de otra fuente
        var other = await Add(dir["Otro lugar"]);
        Assert.False(await library.MoveAsync(other, dir["vacía"]));
    }

    [Fact]
    public async Task RemovingCanBeUndone()
    {
        Put("B/uno.flac"); Put("B/dos.flac");
        File.WriteAllBytes(Path.Combine(Music, "B", "cover.jpg"), [0xFF, 0xD8, .. Zeros(200)]);
        var id = await Add();
        await db.WriteAsync(s => s.History.Add(new(id, "B/uno.flac", 5)));
        var undo = await library.RemoveAsync(id);
        Assert.Equal((0, 0), ((await Titles()).Count, (await db.ReadAsync(s => s.Sources.All())).Count));
        Assert.True(File.Exists(Path.Combine(Music, "B", "uno.flac")));
        await undo();
        await Idle();
        Assert.Equal(["dos", "uno"], await Titles());
        Assert.Equal(("uno", true), ((await db.ReadAsync(s => s.History.Page(5, 0))).Single().Title, (await db.ReadAsync(s => s.Albums.Rows(0))).Single().ArtPath != null));
    }

    [Fact]
    public async Task ChangingHowItIsOrganized()
    {
        Put("Ana/Uno/01 - Ruta.flac", "TITLE=Etiqueta", "ARTIST=Otra", "ALBUM=Dos");
        var id = await Add();
        await library.SetOrganizeAsync(id, Organize.Folders);
        Assert.Equal(["Ruta"], await Titles());
        await library.RenameAsync(id, " Mis discos ");
        Assert.Equal("Mis discos", (await db.ReadAsync(s => s.Sources.Get(id)))!.Label);
        Put("Ana/Uno/copia.flac", "TITLE=Etiqueta", "ARTIST=Otra", "ALBUM=Dos");
        await library.SetOrganizeAsync(id, Organize.Tags);
        await library.ScanAsync(id);
        Assert.Single(await Titles());
        settings.Duplicates.Value = Duplicates.All;   // mostrar todas
        await Until(async () => (await Titles()).Count == 2, "reagrupar al cambiar el ajuste");
    }

    /// <summary>Con la carpeta vigilada: un álbum que se copia, uno que se borra, y un disco que se va y vuelve.</summary>
    [Fact]
    public async Task ChangesAreNoticed()
    {
        Put("B/uno.flac");
        await Add();
        var calls = new List<(long, bool?)>();
        using var watch = new FolderWatch(id => { lock (calls) calls.Add((id, null)); }, (id, there) => { lock (calls) calls.Add((id, there)); }, calm: TimeSpan.FromMilliseconds(200), check: TimeSpan.FromMilliseconds(100));
        watch.Set([new(7, Music, false)]);
        Task Called(params (long, bool?)[] what) => Until(() => { lock (calls) { if (calls.Count < what.Length) return Task.FromResult(false); Assert.Equal(what, calls); calls.Clear(); return Task.FromResult(true); } }, string.Join(", ", what));
        await Task.Delay(500);   // que empiece a mirar
        File.WriteAllText(Path.Combine(Music, "notas.txt"), "nada que ver");
        await Task.Delay(500);
        lock (calls) Assert.Empty(calls);
        for (var i = 0; i < 20; i++) Put($"Nuevo/{i}.flac");
        await Called((7, null));   // una vez, y no veinte
        Directory.Delete(Path.Combine(Music, "B"), recursive: true);
        await Called((7, null));
        Directory.Move(Music, dir["lejos"]);
        await Until(() => { lock (calls) return Task.FromResult(calls.Contains((7, false))); }, "notar que se fue");
        await Task.Delay(400);
        lock (calls) calls.Clear();
        Directory.Move(dir["lejos"], Music);
        await Called((7, true));
        await Task.Delay(300);
        lock (calls) calls.Clear();
        Put("Otro/y.flac");
        await Called((7, null));   // vuelve a vigilar la que volvió
    }

    [Fact]
    public async Task OpeningTheAppFindsWhatChanged()
    {
        Put("B/uno.flac");
        var id = await Add();
        await db.WriteAsync(s => s.Sources.SetScanned(id, 1, null));
        Put("B/dos.flac");
        await library.StartAsync();
        await Until(async () => (await Titles()).Count == 2, "leer lo nuevo al abrir");
        await Idle();
        await Task.Delay(1500);   // que empiece a vigilar
        Put("B/tres.flac");
        await Until(async () => (await Titles()).Count == 3, "leer lo nuevo con la app abierta");
    }

    /// <summary>Diez mil canciones en mil álbumes: cuánto tarda y cuánta memoria pide.</summary>
    [Fact]
    public async Task TenThousandSongs()
    {
        for (var a = 0; a < 1000; a++)
            for (var i = 1; i <= 10; i++)
                Put($"Artista {a / 5}/Disco {a}/{i:00} - Canción.flac", $"TITLE=Canción {i} del disco {a}", $"ARTIST=Artista {a / 5}", $"ALBUM=Disco {a}", $"TRACKNUMBER={i}", "DATE=1990", "GENRE=Rock");
        long peak = 0;
        var before = GC.GetTotalMemory(forceFullCollection: true);
        using var meter = new Timer(_ => peak = Math.Max(peak, GC.GetTotalMemory(false)), null, 0, 20);
        var clock = Stopwatch.StartNew();
        var id = await Add();
        var first = clock.Elapsed;
        Assert.Equal((10_000, 1000), ((await Titles()).Count, (await db.ReadAsync(s => s.Albums.Rows(0))).Count));
        clock.Restart();
        await library.ScanAsync(id);
        var again = clock.Elapsed;
        Assert.Equal(0, library.StateOf(id)!.Total);
        clock.Restart();
        await library.RegroupAsync();
        output.WriteLine($"Primera vez {first.TotalSeconds:0.0} s · sin cambios {again.TotalMilliseconds:0} ms · reagrupar {clock.Elapsed.TotalSeconds:0.0} s · memoria {(peak - before) >> 20} MB más");
        Assert.True(first < TimeSpan.FromSeconds(60) && again < TimeSpan.FromSeconds(5), $"{first} {again}");
        Assert.True(peak - before < 200 << 20, $"{(peak - before) >> 20} MB");
    }
}
