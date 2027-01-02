using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Scan;
using Nimbeat.Settings;
using Nimbeat.Tags;
using static Nimbeat.Tests.Bits;

namespace Nimbeat.Tests;

/// <summary>Escanear, agrupar y buscar, con una fuente en memoria: las pruebas de Android (ScanTest.kt) y lo que no se puede perder (una lista incompleta, archivos movidos).</summary>
public sealed class ScanTests : IAsyncLifetime
{
    /// <summary>Ruta → revisión y contenido. Cuenta lo que se abre.</summary>
    private sealed class FakeSource : IFileSource
    {
        public readonly Dictionary<string, (string Rev, byte[] Data)> Files = [];
        public readonly Dictionary<string, byte[]> Images = [];
        public readonly HashSet<string> Asleep = [], Locked = [];
        public List<string> Opened = [];
        public Func<SourceListing, SourceListing> Change = l => l;
        public Func<string, Task>? OnOpen;
        public int Concurrency { get; set; } = 3;
        public bool Cheap => true;
        public Task<SourceListing> ListAsync(Action<int> found, CancellationToken cancel) => Task.FromResult(Change(new(
            [.. Files.Select(f => new SourceFile(f.Key, "fake:" + f.Key, f.Key, f.Value.Data.Length, f.Value.Rev, Asleep.Contains(f.Key)))], [.. Images.Select(f => new SourceFile(f.Key, f.Key, f.Key, f.Value.Length, "1"))], Complete: true)));
        public async Task<T> OpenAsync<T>(SourceFile file, Func<RangeReader, Task<T>> read, CancellationToken cancel)
        {
            lock (Opened) Opened.Add(file.Path);
            if (OnOpen != null) await OnOpen(file.Path);
            if (Locked.Contains(file.Path)) throw new IOException("en uso");
            return await read(Reader(Files[file.Path].Data));
        }
        public Task<byte[]?> ReadAsync(SourceFile file, int most, CancellationToken cancel) => Task.FromResult<byte[]?>(Images[file.Path]);
        public void Put(string path, string rev, params string[] fields) => Files[path] = (rev, Flac(fields));
    }

    private readonly Temp dir = new();
    private LibraryDatabase db = null!;
    private Scanner scanner = null!;
    async Task IAsyncLifetime.InitializeAsync() { db = await LibraryDatabase.OpenAsync(dir["library.db"]); scanner = new(db, new ArtStore(dir["art"]), () => true); }
    async Task IAsyncLifetime.DisposeAsync() { await db.DisposeAsync(); dir.Dispose(); }

    private Task<long> Source(string organize = Organize.Tags) => db.WriteAsync(s => s.Sources.Insert(new(SourceKind.Local, "prueba", "x", OrganizeBy: organize)));
    private async Task<ScanState> Scan(long id, IFileSource src, bool byHand = false, List<ScanState>? seen = null)
    {
        ScanState? last = null;
        await scanner.ScanAsync(id, src, byHand, s => { last = s; lock (this) seen?.Add(s); }, default);
        return last!;
    }
    private Task<List<TrackEntity>> Tracks() => db.ReadAsync(s => s.Tracks.All());
    private Task<List<AlbumRow>> Albums() => db.ReadAsync(s => s.Albums.Rows(0));
    private Task<List<InstanceEntity>> Copies(long id) => db.ReadAsync(s => s.Instances.OfSource(id));

    // ------------------------------------------------------------- las de Android

    [Fact]
    public async Task AlbumsArtistsAndCompilations()
    {
        var (id, src) = (await Source(), new FakeSource());
        src.Put("Soda Stereo/Canción Animal/01.flac", "1", "TITLE=(En) El Séptimo Día", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=1", "DATE=1990");
        src.Put("Soda Stereo/Canción Animal/02.flac", "1", "TITLE=Un Millón de Años Luz", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=2");
        src.Put("Soda Stereo/Canción Animal/03.flac", "1", "TITLE=Té Para Tres (feat. Andrea Álvarez)", "ARTIST=Soda Stereo", "ALBUM=Canción Animal", "TRACKNUMBER=3");
        src.Put("Recopilados/Rock 90/01.flac", "1", "TITLE=A", "ARTIST=Uno", "ALBUM=Rock 90");   // sin artista del álbum: «Varios artistas»
        src.Put("Recopilados/Rock 90/02.flac", "1", "TITLE=B", "ARTIST=Dos; Tres", "ALBUM=Rock 90");
        src.Files["Charly García/Clics Modernos/04 - Nos Siguen Pegando Abajo.flac"] = ("1", [.. Enumerable.Repeat((byte)7, 3000)]);   // sin etiquetas: de la ruta
        var st = await Scan(id, src);
        Assert.Equal((ScanPhase.Done, 6, 6, 0), (st.Phase, st.Total, st.New, st.Unread));

        var albums = await Albums();
        Assert.Equal([("Charly García", 1, 0), ("Soda Stereo", 3, 1990), ("Varios artistas", 2, 0)], albums.Select(a => (a.Artist, a.Tracks, a.Year)));
        var soda = await db.ReadAsync(s => s.Tracks.OfAlbum(albums[1].Id));
        Assert.Equal([1, 2, 3], soda.Select(t => t.Number));
        Assert.Equal("Soda Stereo; Andrea Álvarez", soda[2].Artist);
        var charly = (await db.ReadAsync(s => s.Tracks.OfAlbum(albums[0].Id))).Single();
        Assert.Equal(("Nos Siguen Pegando Abajo", 4), (charly.Title, charly.Number));

        // Artistas del álbum (D-56), y todos con sus invitados
        Assert.Equal(["Charly García", "Soda Stereo", "Varios artistas"], (await db.ReadAsync(s => s.Artists.In(0, false))).Select(a => a.Name));
        var all = (await db.ReadAsync(s => s.Artists.In(0, true))).ToDictionary(a => a.Name, a => a.Id);
        Assert.Superset(new HashSet<string> { "Andrea Álvarez", "Uno", "Dos", "Tres" }, all.Keys.ToHashSet());
        Assert.Equal(["Canción Animal"], (await db.ReadAsync(s => s.Albums.AppearsOn(all["Andrea Álvarez"]))).Select(a => a.Title));
        Assert.Empty(await db.ReadAsync(s => s.Albums.By(all["Andrea Álvarez"])));

        Assert.Equal(["Té Para Tres (feat. Andrea Álvarez)"], (await db.ReadAsync(s => s.Tracks.Search("te para"))).Select(t => t.Title));
        Assert.Equal(3, (await db.ReadAsync(s => s.Tracks.Search("cancion anim"))).Count);
    }

    [Fact]
    public async Task TheSameSongInTwoSourcesIsOne()
    {
        var (a, b, fa, fb) = (await Source(), await Source(), new FakeSource(), new FakeSource());
        fa.Put("X/Y/01.flac", "1", "TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco", "TRACKNUMBER=1");
        fb.Files["otra/ruta/1.flac"] = ("9", Flac(["TITLE=cancion", "ARTIST=GRUPO", "ALBUM=Disco", "TRACKNUMBER=1"], seconds: 11));
        await Scan(a, fa);
        await Scan(b, fb);
        Assert.Equal(2, (await db.ReadAsync(s => s.Instances.OfTrack(s.Tracks.All().Single().Id))).Count);
        Assert.Single(await Albums());
        fb.Files["otra/ruta/2.flac"] = ("1", Flac(["TITLE=Canción", "ARTIST=Grupo", "ALBUM=Disco"], seconds: 70));   // más de 2 s de diferencia: otra grabación
        await Scan(b, fb);
        Assert.Equal(2, (await Tracks()).Count);

        // «Mostrar todas» (D-122): cada copia es su propia canción
        await db.WriteAsync(s => Librarian.Regroup(s, [a, b], merge: false));
        Assert.Equal((3, 1), ((await Tracks()).Count, (await Albums()).Count));
        await db.WriteAsync(s => Librarian.Regroup(s, [a, b], merge: true));
        Assert.Equal(2, (await Tracks()).Count);
    }

    [Fact]
    public async Task OnlyWhatChangedIsRead()
    {
        var (id, src) = (await Source(), new FakeSource());
        src.Put("A/B/01.flac", "1", "TITLE=Uno", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=1");
        src.Put("A/B/02.flac", "1", "TITLE=Dos", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=2");
        src.Put("A/C/01.flac", "1", "TITLE=Tres", "ARTIST=A", "ALBUM=C", "TRACKNUMBER=1");
        await Scan(id, src);
        Assert.Equal(3, src.Opened.Count);
        Assert.Equal((3, 0), (src.Opened.Count, (await Scan(id, src)).Total));

        src.Put("A/B/02.flac", "2", "TITLE=Dos (remaster)", "ARTIST=A; Invitada", "ALBUM=B", "TRACKNUMBER=2", "DATE=2020");
        src.Files.Remove("A/C/01.flac");
        var st = await Scan(id, src);
        Assert.Equal((4, 0, 1, 1), (src.Opened.Count, st.New, st.Changed, st.Removed));
        var album = Assert.Single(await Albums());
        Assert.Equal(("B", 2020), (album.Title, album.Year));
        Assert.Equal([("Uno", "A"), ("Dos (remaster)", "A; Invitada")], (await db.ReadAsync(s => s.Tracks.OfAlbum(album.Id))).Select(t => (t.Title, t.Artist)));
        Assert.Equal(["A", "Invitada"], (await db.ReadAsync(s => s.Artists.In(0, true))).Select(x => x.Name));
    }

    /// <summary>D-122: por carpetas los nombres salen de la ruta, y cambiar de modo solo reagrupa.</summary>
    [Fact]
    public async Task OrganizingByFoldersReadsNothing()
    {
        var (id, src) = (await Source(), new FakeSource());
        src.Put("Cerati/Bocanada/01 - Tabú.flac", "1", "TITLE=Tabu", "ARTIST=Gustavo Cerati", "ALBUM=Bocanada", "TRACKNUMBER=1", "DATE=1999");
        src.Put("Cerati/Bocanada/02 - Engaña.flac", "1", "TITLE=Engaña", "ARTIST=Cerati & Invitado", "ALBUM=Bocanada (Remaster)", "TRACKNUMBER=2");
        await Scan(id, src);
        Assert.Equal(2, (await Albums()).Count);

        await db.WriteAsync(s => { s.Sources.SetOrganizeBy(id, Organize.Folders); Librarian.Regroup(s, [id], true); });
        var album = Assert.Single(await Albums());
        Assert.Equal(("Bocanada", "Cerati", 1999), (album.Title, album.Artist, album.Year));
        Assert.Equal(["Tabú", "Engaña"], (await db.ReadAsync(s => s.Tracks.OfAlbum(album.Id))).Select(t => t.Title));
        await db.WriteAsync(s => { s.Sources.SetOrganizeBy(id, Organize.Tags); Librarian.Regroup(s, [id], true); });
        Assert.Equal(["Engaña", "Tabu"], (await Tracks()).Select(t => t.Title));
        Assert.Equal(2, src.Opened.Count);
    }

    [Fact]
    public async Task ByFoldersTheListIsEnoughToSeeTheLibrary()
    {
        var (id, src) = (await Source(Organize.Folders), new FakeSource());
        src.Files["Soda Stereo/Signos/03 - Prófugos.flac"] = ("1", Flac(["TITLE=Profugos", "ARTIST=Soda", "ALBUM=Signos (1986)", "TRACKNUMBER=3"], seconds: 25));
        var before = 0;
        src.OnOpen = async _ => before = (await Tracks()).Count;
        await Scan(id, src);
        Assert.Equal(1, before);   // ya se veía antes de leerla
        var t = (await Tracks()).Single();
        Assert.Equal(("Prófugos", "Soda Stereo", 3, 25_000L), (t.Title, t.AlbumArtist, t.Number, t.DurationMs));
        Assert.Equal(0, (await Scan(id, src)).Total);
    }

    // ------------------------------------------------------------- lo que no se puede perder

    private static FakeSource Three()
    {
        var src = new FakeSource();
        for (var i = 1; i <= 3; i++) src.Put($"A/B/0{i}.flac", "r" + i, $"TITLE=T{i}", "ARTIST=A", "ALBUM=B", $"TRACKNUMBER={i}");
        return src;
    }

    [Fact]
    public async Task AnIncompleteListNeverDeletes()
    {
        var (id, src) = (await Source(), Three());
        await Scan(id, src);
        async Task Still(int songs) => Assert.Equal(songs, (await Copies(id)).Count);

        src.Files.Remove("A/B/01.flac");
        src.Put("A/B/04.flac", "r4", "TITLE=T4", "ARTIST=A", "ALBUM=B", "TRACKNUMBER=4");
        src.Change = l => l with { Complete = false };
        await Scan(id, src);
        await Still(4);   // lo nuevo entra, lo que falta se queda

        src.Change = l => l with { Closed = ["A"] };   // una carpeta con música que no deja leer
        await Scan(id, src);
        await Still(4);

        var all = new Dictionary<string, (string, byte[])>(src.Files);
        src.Files.Clear();
        src.Change = l => l;
        Assert.Equal(SourceTrouble.Empty, (await Assert.ThrowsAsync<SourceTroubleException>(() => Scan(id, src))).Trouble);
        await Still(4);
        src.Change = _ => throw new IOException("se fue a mitad de la lista");
        await Assert.ThrowsAsync<IOException>(() => Scan(id, src));
        await Still(4);

        // De solo cambios: se va lo que nombra, y nada más
        src.Change = l => l with { Complete = false, Removed = ["A/B/02.flac", "no/existe.flac"], Cursor = "c9" };
        await Scan(id, src);
        await Still(3);
        Assert.Equal("c9", (await db.ReadAsync(s => s.Sources.Get(id)))!.Cursor);

        // Completa y sin errores: ahora sí. Y una carpeta cerrada donde no había nada no estorba
        foreach (var (k, v) in all) src.Files[k] = v;
        src.Change = l => l with { Closed = ["Otra"] };
        await Scan(id, src);
        Assert.Equal(["A/B/02.flac", "A/B/03.flac", "A/B/04.flac"], (await Copies(id)).Select(c => c.Path).Order());
        src.Files.Clear();
        src.Change = l => l;
        await Scan(id, src, byHand: true);   // la vació la persona, y lo pide ella
        await Still(0);
    }

    [Fact]
    public async Task MovedAndRenamedSongsKeepEverything()
    {
        var (id, src) = (await Source(), Three());
        await Scan(id, src);
        var before = (await Copies(id)).ToDictionary(c => c.Title);
        var list = await db.WriteAsync(s =>
        {
            foreach (var c in before.Values) s.History.Add(new(id, c.Location, c.Id));
            s.Likes.Like(before["T1"].TrackId!.Value, 5);
            var made = s.Playlists.Insert(new("L", PlaylistOrigin.Nimbeat, "", 1, 1));
            s.Playlists.InsertItems([new(made, 0, "T2", "A", MatchKey: "a|t2", AlbumKey: "b|a", PinInstance: before["T2"].Id)]);
            return made;
        });

        // La carpeta cambió de nombre, y una canción se fue a otra
        void Move(string from, string to) { src.Files[to] = src.Files[from]; src.Files.Remove(from); }
        Move("A/B/01.flac", "A (1990)/B/01.flac"); Move("A/B/02.flac", "A (1990)/B/02.flac"); Move("A/B/03.flac", "Otra/tres.flac");
        var st = await Scan(id, src);
        Assert.Equal((0, 0, 0), (st.New, st.Changed, st.Removed));
        async Task Same()
        {
            var after = (await Copies(id)).ToDictionary(c => c.Title);
            foreach (var (title, old) in before) Assert.Equal((old.Id, old.TrackId), (after[title].Id, after[title].TrackId));
            var plays = await db.ReadAsync(s => s.History.Page(10, 0));
            Assert.Equal(["T1", "T2", "T3"], plays.Select(p => p.Title).Order());
            Assert.All(plays, p => Assert.Equal(before[p.Title!].Id, p.PlayedAt));   // cada una con la suya
            Assert.Equal(["T1"], (await db.ReadAsync(s => s.Likes.Songs(0))).Select(x => x.Title));
            Assert.Equal((before["T2"].TrackId, before["T2"].Id), (await db.ReadAsync(s => s.Playlists.Items(list))).Select(i => (i.TrackId, i.PinInstance)).Single());
        }
        await Same();
        Assert.Equal("Otra", (await Copies(id)).Single(c => c.Title == "T3").Folder);

        // Se corrió la numeración: el 01 ahora se llama 02, y el 02, 03
        Move("A (1990)/B/02.flac", "A (1990)/B/03.flac"); Move("A (1990)/B/01.flac", "A (1990)/B/02.flac");
        await Scan(id, src);
        await Same();
        // Se intercambiaron los nombres
        (src.Files["A (1990)/B/02.flac"], src.Files["A (1990)/B/03.flac"]) = (src.Files["A (1990)/B/03.flac"], src.Files["A (1990)/B/02.flac"]);
        await Scan(id, src);
        await Same();
        Assert.Equal(0, (await Scan(id, src)).Total);

        // Otra canción ocupó el lugar de una que se fue: no hereda nada de ella
        src.Files["Otra/tres.flac"] = src.Files["A (1990)/B/02.flac"];
        src.Files.Remove("A (1990)/B/02.flac");
        await Scan(id, src);
        Assert.Equal(["T1", "T2"], (await Copies(id)).Select(c => c.Title).Order());
        Assert.Equal([null, "T1", "T2"], (await db.ReadAsync(s => s.History.Page(10, 0))).Select(p => p.Title).Order());
    }

    [Fact]
    public async Task CancellingKeepsWhatWasReadAndResumes()
    {
        var (id, src) = (await Source(), new FakeSource { Concurrency = 1 });
        for (var a = 0; a < 30; a++) for (var i = 1; i <= 10; i++) src.Put($"A/Disco {a:00}/{i:00}.flac", "1", $"TITLE=T{i}", "ARTIST=A", $"ALBUM=Disco {a}", $"TRACKNUMBER={i}");
        using var stop = new CancellationTokenSource();
        src.OnOpen = _ => { lock (src.Opened) if (src.Opened.Count == 150) stop.Cancel(); return Task.CompletedTask; };
        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => scanner.ScanAsync(id, src, false, _ => { }, stop.Token));
        var kept = (await Copies(id)).Count;
        Assert.InRange(kept, 100, 160);
        Assert.Equal(0, (await db.ReadAsync(s => s.Sources.Get(id)))!.LastScanAt);   // no terminó

        src.OnOpen = null;
        src.Opened.Clear();
        var st = await Scan(id, src);
        Assert.Equal((300 - kept, 300 - kept), (st.New, src.Opened.Count));
        Assert.Equal((300, 30), ((await Tracks()).Count, (await Albums()).Count));
    }

    /// <summary>Un archivo abierto por otra app se intenta otra vez; lo que ya se sabía de él no se pierde.</summary>
    [Fact]
    public async Task AFileThatDoesntOpenIsTriedAgain()
    {
        var (id, src) = (await Source(), Three());
        src.Locked.Add("A/B/01.flac");
        Assert.Equal((3, 1), (await Scan(id, src)) is var st ? (st.New, st.Unread) : default);
        Assert.Equal(["01", "T2", "T3"], (await Tracks()).Select(t => t.Title));
        src.Locked.Clear();
        await Scan(id, src);
        Assert.Equal(["T1", "T2", "T3"], (await Tracks()).Select(t => t.Title));
        src.Files["A/B/01.flac"] = ("nueva", src.Files["A/B/01.flac"].Data);
        src.Locked.Add("A/B/01.flac");
        await Scan(id, src);
        Assert.Equal(["T1", "T2", "T3"], (await Tracks()).Select(t => t.Title));
        // Si lo que no responde es la fuente, se detiene y no toca nada
        src.OnOpen = _ => throw new SourceTroubleException(SourceTrouble.Away, "se fue");
        await Assert.ThrowsAsync<SourceTroubleException>(() => Scan(id, src));
        Assert.Equal(3, (await Tracks()).Count);
    }

    /// <summary>OneDrive: lo que no está descargado no se abre; aparece con los datos de su ruta y se lee al bajarlo. Liberar espacio no es un cambio.</summary>
    [Fact]
    public async Task FilesInTheCloudAreNotDownloaded()
    {
        var (id, src) = (await Source(), new FakeSource());
        src.Put("Ana/Uno/01 - Ruta.flac", "1", "TITLE=Etiqueta", "ARTIST=Ana", "ALBUM=Uno");
        src.Asleep.Add("Ana/Uno/01 - Ruta.flac");
        await Scan(id, src);
        Assert.Equal((0, "Ruta"), (src.Opened.Count, (await Tracks()).Single().Title));
        Assert.Equal(0, (await Scan(id, src)).Total);
        src.Asleep.Clear();
        await Scan(id, src);
        Assert.Equal((1, "Etiqueta"), (src.Opened.Count, (await Tracks()).Single().Title));
        src.Asleep.Add("Ana/Uno/01 - Ruta.flac");
        Assert.Equal((0, "Etiqueta"), ((await Scan(id, src)).Total, (await Tracks()).Single().Title));
    }

    // ------------------------------------------------------------- portadas

    [Fact]
    public async Task CoversOfTheFolderAndOfTheFiles()
    {
        var (id, src) = (await Source(), new FakeSource());
        byte[] Art(byte n) => [0xFF, 0xD8, n, .. Zeros(100)];
        void Song(string path, string album, byte[]? cover) => src.Files[path] = ("1", Flac([$"TITLE={path}", "ARTIST=A", "ALBUM=" + album], cover));
        Song("Uno/1.flac", "Uno", Art(1)); src.Images["Uno/Cover.JPG"] = Art(10);
        Song("Dos/1.flac", "Dos", null); Song("Dos/2.flac", "Dos", Art(2)); src.Images["Dos/foto.png"] = Art(20);   // la primera no trae; «foto» no es nombre de portada
        Song("Tres/1.flac", "Tres", null); src.Images["Tres/foto.png"] = Art(30);   // es la única que hay
        Song("Cuatro/CD1/1.flac", "Cuatro", null); Song("Cuatro/CD2/1.flac", "Cuatro", null); src.Images["Cuatro/folder.jpg"] = Art(40);
        Song("Sueltas/a.flac", "X", Art(5)); Song("Sueltas/b.flac", "Y", Art(6)); Song("Sueltas/c.flac", "Z", null); src.Images["Sueltas/vacaciones.jpg"] = Art(50);   // cada álbum la suya
        await Scan(id, src);
        async Task<Dictionary<string, int>> Found() => (await Albums()).ToDictionary(a => a.Title, a => a.ArtPath == null ? 0 : File.ReadAllBytes(a.ArtPath)[2]);
        Assert.Equal(new() { ["Uno"] = 10, ["Dos"] = 2, ["Tres"] = 30, ["Cuatro"] = 40, ["X"] = 5, ["Y"] = 6, ["Z"] = 0 }, await Found());

        // Primero la incrustada: se cambia sin volver a leer las demás
        await db.WriteAsync(s => s.Sources.SetCoverFrom(id, CoverFrom.Embedded));
        await scanner.RefreshCoversAsync(id, src, _ => { }, default);
        Assert.Equal((1, 40), (await Found()) is var f ? (f["Uno"], f["Cuatro"]) : default);

        // Una portada que llega después, sin que cambien las canciones
        src.Images.Remove("Sueltas/vacaciones.jpg");
        src.Images["Sueltas/cover.jpg"] = Art(60);
        src.Opened.Clear();
        await Scan(id, src);
        Assert.Equal((60, 5, 0), (await Found()) is var g ? (g["Z"], g["X"], src.Opened.Count) : default);

        // Lo que ya no usa nadie se borra, pero no lo recién guardado
        var store = new ArtStore(dir["art"]);
        var used = await db.ReadAsync(s => s.Albums.ArtPaths());
        store.Prune(used);
        Assert.True(Directory.GetFiles(dir["art"]).Length > used.Distinct().Count());
        foreach (var x in Directory.GetFiles(dir["art"])) File.SetLastWriteTimeUtc(x, DateTime.UtcNow.AddDays(-1));
        store.Prune(used);
        Assert.Equal(used.Distinct().Order(), Directory.GetFiles(dir["art"]).Order());
        Assert.Null(await store.SaveAsync([1, 2, 3]));
    }

    /// <summary>Una carpeta con miles de canciones sueltas se guarda por partes, y lo de cada una no depende de las demás.</summary>
    [Fact]
    public async Task AHugeFolderIsSavedInParts()
    {
        var (id, src) = (await Source(), new FakeSource());
        for (var i = 0; i < 900; i++) src.Put($"{i:000}.flac", "1", $"TITLE=T{i}", $"ARTIST=A{i % 40}", $"ALBUM=D{i % 40}");
        await Scan(id, src);
        Assert.Equal((900, 40), ((await Tracks()).Count, (await Albums()).Count));
        Assert.All(await Albums(), a => Assert.StartsWith("A", a.Artist));
    }
}
