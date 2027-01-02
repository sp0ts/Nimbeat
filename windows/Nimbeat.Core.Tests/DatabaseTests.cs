using Microsoft.Data.Sqlite;
using Nimbeat.Data;
using Nimbeat.Library;

namespace Nimbeat.Tests;

public sealed class DatabaseTests : IDisposable
{
    private readonly Temp dir = new();
    private string File1 => dir["library.db"];
    public void Dispose() => dir.Dispose();

    /// <summary>Una canción con su álbum, su artista y una copia en esa fuente.</summary>
    internal static long Add(SqlSession s, long source, string artist, string album, string title, int number = 1, string? location = null, string format = "FLAC", int rate = 44100, int bits = 16)
    {
        var (albumKey, matchKey) = (Names.Key(album) + "|" + Names.Key(artist), Names.Key(artist) + "|" + Names.Key(title));
        s.Albums.Insert(new AlbumEntity(albumKey, album, artist, 1990));
        var a = s.Albums.ByKey(albumKey)!;
        var track = s.Tracks.ByKey(matchKey).Find(t => t.AlbumId == a.Id)?.Id ?? 0;
        if (track == 0)
        {
            track = s.Tracks.Insert(new TrackEntity(title, artist, a.Id, album, artist, 1, number, 1990, "Rock", 200_000, matchKey));
            s.Artists.Insert(new ArtistEntity(Names.Key(artist), artist));
            var who = s.Artists.Id(Names.Key(artist))!.Value;
            s.Artists.Link(new(track, TrackArtistEntity.OfTrack, who, 0));
            s.Artists.Link(new(track, TrackArtistEntity.OfAlbum, who, 0));
        }
        location ??= $"{artist}/{album}/{number:00} - {title}.flac";
        s.Instances.Insert(new InstanceEntity(source, location, location, location, $"{artist}/{album}", "1", 1000, track, format, title, artist, album, artist, "Rock", 1990, 1, number,
            200_000, rate, bits, 2, 900, "", "", false, 5));
        return track;
    }

    private static SourceEntity Source(string kind) => new(kind, kind, "/" + kind);

    [Fact]
    public async Task ItIsCreatedWithAllItsQueries()
    {
        await using var db = await LibraryDatabase.OpenAsync(File1);
        var (pc, tidal, song) = await db.WriteAsync(s =>
        {
            var (a, b) = (s.Sources.Insert(Source(SourceKind.Local)), s.Sources.Insert(Source(SourceKind.Tidal)));
            var t = Add(s, a, "Soda Stereo", "Canción Animal", "Té para tres", 3);
            Add(s, b, "Soda Stereo", "Canción Animal", "Té para tres", 3, "77", rate: 96000, bits: 24);
            Add(s, b, "Gustavo Cerati", "Bocanada", "Puente", 3, "78");
            s.Likes.Like(t, 10);
            s.History.Add(new PlayEntity(a, "Soda Stereo/Canción Animal/03 - Té para tres.flac", 99));
            return (a, b, t);
        });

        // Mi música, Streaming y todo (D-349)
        Assert.Equal(["Canción Animal"], (await db.ReadAsync(s => s.Albums.Rows(SourceKind.OwnSources))).Select(a => a.Title));
        Assert.Equal(["Bocanada", "Canción Animal"], (await db.ReadAsync(s => s.Albums.Rows(tidal))).Select(a => a.Title));
        Assert.Equal(2, (await db.ReadAsync(s => s.Albums.Rows(0))).Count);
        var row = (await db.ReadAsync(s => s.Tracks.Songs(SourceKind.OwnSources))).Single();
        Assert.Equal((44100, 16, true, false, song), (row.Rate, row.Bits, row.Available, row.TidalOnly, row.Id));   // la calidad es la de la copia propia
        Assert.Equal([song], await db.ReadAsync(s => s.Tracks.TidalAlsoOwn()));
        Assert.Equal((1, 2), (await db.ReadAsync(s => s.Tracks.Count(SourceKind.OwnSources)), await db.ReadAsync(s => s.Tracks.Count(0))));
        Assert.Equal(["Soda Stereo"], (await db.ReadAsync(s => s.Artists.In(SourceKind.OwnSources, false))).Select(a => a.Name));

        Assert.Equal([song], (await db.ReadAsync(s => s.Likes.Songs(0))).Select(x => x.Id));
        Assert.Equal("Té para tres", (await db.ReadAsync(s => s.History.Page(10, 0))).Single().Title);

        // Quitar una fuente se lleva sus copias y su historial; las huérfanas se limpian aparte
        await db.WriteAsync(s => { s.Sources.Delete(tidal); s.Tracks.DeleteOrphans(); });
        Assert.Equal(1, await db.ReadAsync(s => s.Tracks.Count()));
        await db.WriteAsync(s => s.Sources.Delete(pc));
        Assert.Empty(await db.ReadAsync(s => s.History.Page(10, 0)));
    }

    /// <summary>Todas las consultas, al menos una vez: un nombre de columna mal escrito solo se ve al correrla.</summary>
    [Fact]
    public async Task EveryQueryRuns()
    {
        await using var db = await LibraryDatabase.OpenAsync(File1);
        await db.WriteAsync(s =>
        {
            var src = s.Sources.Insert(Source(SourceKind.Dropbox) with { Label = "x" });
            var other = s.Sources.Insert(Source(SourceKind.Tidal));
            var t = Add(s, src, "Ana", "Uno", "Dos", bits: 24);
            Add(s, other, "Ana", "Uno", "Dos", location: "5");
            var copy = s.Instances.OfTrack(t)[0];
            var album = s.Albums.ByKey("uno|ana")!;
            var ana = s.Artists.Id("ana")!.Value;
            s.Sources.Update(s.Sources.Get(src)! with { Name = "y" });
            Assert.Equal("y", s.Sources.All()[0].Name);
            s.Sources.SetOrganizeBy(src, Organize.Folders); s.Sources.SetCoverFrom(src, CoverFrom.Embedded); s.Sources.SetLabel(src, null); s.Sources.SetColor(src, 3);
            Assert.Equal((1, "FOLDERS", 3), (s.Sources.Rows()[0].Files, s.Sources.Rows()[0].OrganizeBy, s.Sources.Rows()[0].ColorIndex));
            Assert.Equal(1, s.Sources.CopiedElsewhere(src));

            s.Instances.Update(copy with { Rev = "2" });
            Assert.Equal("2", s.Instances.Known(src).Single().Rev); Assert.Equal(2, s.Instances.OfTracks([t]).Count);
            Assert.NotNull(s.Instances.At(src, copy.Location)); Assert.NotNull(s.Instances.Get(copy.Id)); Assert.NotNull(s.Instances.Sample(src));
            Assert.Single(s.Instances.OfFolder(src, copy.Folder)); Assert.Single(s.Instances.OfSource(src)); Assert.Single(s.Instances.Folders(src));
            Assert.Single(s.Instances.ByFileName("01 - dos.FLAC")); Assert.Equal(t, s.Instances.TrackAt(src, copy.Location)); Assert.Null(s.Instances.TrackAt(src, "no"));
            Assert.False(s.Instances.FolderHasArt(src, copy.Folder)); Assert.Equal([copy.Folder], s.Instances.FoldersWithoutArt(src)); Assert.Empty(s.Instances.AlbumsWithArt(src));
            s.Albums.SetArt(album.Id, "a.jpg"); s.Albums.SetYear(album.Id, 2000);
            Assert.True(s.Instances.FolderHasArt(src, copy.Folder)); Assert.Single(s.Instances.ArtOf([src])); Assert.Single(s.Instances.FoldersOf([src])); Assert.Single(s.Instances.AlbumsOfFolder(src, copy.Folder));
            Assert.Equal(("a.jpg", 1990), (s.Albums.Art(album.Id), s.Albums.Get(album.Id)!.Year)); Assert.Single(s.Albums.ArtPaths());
            Assert.Single(s.Albums.Rows([album.Id])); Assert.Single(s.Albums.By(ana)); Assert.Empty(s.Albums.AppearsOn(ana)); Assert.Equal("Ana", s.Albums.Artist(album.Id)!.Name);
            Assert.Equal([t], s.Albums.CloudTracks(album.Id, false));
            Assert.Single(s.Albums.Search("uno")); Assert.Single(s.Albums.Search("uno", SourceKind.OwnKind)); Assert.Empty(s.Albums.Search("uno", SourceKind.Plex));

            s.Tracks.Update(s.Tracks.Get(t)! with { Isrc = "I", MbRecording = "M" });
            Assert.Single(s.Tracks.ByIsrc("I")); Assert.Single(s.Tracks.ByMbid("M")); Assert.Single(s.Tracks.Get([t])); Assert.Single(s.Tracks.All()); Assert.Equal("ana|dos", s.Tracks.MatchKey(t));
            Assert.Single(s.Tracks.OfAlbum(album.Id)); Assert.Single(s.Tracks.OfFolder(src, copy.Folder)); Assert.Single(s.Tracks.OfGuest(ana)); Assert.Single(s.Tracks.AlbumSongs(album.Id)); Assert.Single(s.Tracks.Songs([t]));
            Assert.Single(s.Tracks.Search("dos")); Assert.Single(s.Tracks.Search("dos", SourceKind.OwnKind)); Assert.Empty(s.Tracks.Search("dos", SourceKind.Plex)); Assert.Empty(s.Tracks.Search("  ¡! ")); Assert.Single(s.Tracks.Matching("dos ana"));
            Assert.Equal((1, 1), (s.Tracks.Duplicates(), s.Tracks.InSeveralSources())); Assert.False(s.Tracks.HasOwnOffline());

            Assert.Single(s.Artists.In(src, true)); Assert.Single(s.Artists.Albums(src, false)); Assert.Equal("Ana", s.Artists.Get(ana)!.Name); Assert.Equal(ana, s.Artists.Main(t)!.Id); Assert.Equal("ana", s.Artists.MainKey(t));
            Assert.Single(s.Artists.Search("an")); Assert.Single(s.Artists.Search("an", SourceKind.Tidal)); Assert.Single(s.Artists.Covers()); Assert.Single(s.Artists.ToCheck());
            s.Artists.PutImage(new("ana", UserPath: "foto", WebPath: "web")); Assert.Equal("foto", s.Artists.Image("ana")!.UserPath); Assert.Equal(2, s.Artists.ImagePaths().Count); Assert.Equal(1, s.Artists.WebFound());
            s.Artists.ResetWeb(); Assert.Empty(s.Artists.ToCheck()); Assert.Single(s.Artists.Titles(ana, 5)); Assert.Single(s.Artists.Recordings(ana, 5));

            s.Sources.SetError(src, "AWAY"); Assert.Equal("AWAY", s.Sources.Get(src)!.LastError); s.Sources.SetScanned(src, 8, "c"); Assert.Equal((8L, null, "c"), (s.Sources.Get(src)!.LastScanAt, s.Sources.Get(src)!.LastError, s.Sources.Get(src)!.Cursor));
            s.Likes.Like(t, 1); Assert.True(s.Likes.IsLiked(t)); Assert.True(s.Likes.IsLiked("ana|dos")); Assert.Equal(1, s.Likes.Count()); Assert.Equal([t], s.Likes.Tracks()); s.Likes.Unlike(t); Assert.False(s.Likes.IsLiked(t));
            s.History.Add(new(src, "antes", 50)); s.History.Move(src, "antes", copy.Location); Assert.Equal(copy.Location, s.History.OfSource(src).Single().Location); Assert.Equal(1, s.History.CountSince(10)); Assert.Single(s.History.RecentAlbums(3)); Assert.Equal(new TrackPlay(t, 50), s.History.LastPlayed().Single()); s.History.DeleteBefore(60); Assert.Empty(s.History.Page(5, 0)); s.History.Clear();

            s.Offline.Put(new(copy.Id, "f", "2", 9, 1, "mid")); s.Offline.SetChecked(copy.Id, 7); Assert.Equal(7, s.Offline.Get(copy.Id)!.CheckedAt); Assert.Single(s.Offline.Get([copy.Id])); Assert.Single(s.Offline.All());
            Assert.Single(s.Offline.OfKind(SourceKind.Dropbox)); Assert.Single(s.Offline.Paths()); Assert.Equal([t], s.Offline.Tracks()); Assert.Equal(9, s.Offline.Usage().Bytes); Assert.Equal("mid", s.Offline.ByQuality().Single().Quality);
            Assert.True(s.Tracks.HasOwnOffline()); s.Offline.Delete(copy.Id);

            var list = s.Playlists.Insert(new("L", PlaylistOrigin.Spotify, "ref", 1, 1, RemoteTotal: 9));
            s.Playlists.InsertItems([new(list, 0, "Dos", "Ana", DurationMs: 5, MatchKey: "ana|dos", AlbumKey: "uno|ana"), new(list, 1, "No está", "Nadie")]);
            s.Playlists.Rename(list, "M", 2); s.Playlists.Touch(list, 3); s.Playlists.SetCopyRule(list, "ORDER", "1,2"); s.Playlists.SetDownloadQuality(list, "low");
            s.Playlists.Update(s.Playlists.Get(list)! with { Description = "d" });
            var p = s.Playlists.Rows().Single();
            Assert.Equal(("M", 2, 1, "a.jpg", 5L, 9, "d"), (p.Name, p.Items, p.Unmatched, p.ArtPath, p.DurationMs, p.RemoteTotal, p.Description));
            Assert.Equal([t, null], s.Playlists.Items(list).Select(i => i.TrackId)); Assert.Single(s.Playlists.Songs(list)); Assert.Single(s.Playlists.Arts()); Assert.Equal(1, s.Playlists.LastPosition(list));
            var items = s.Playlists.ItemEntities(list);
            s.Playlists.UpdateItems([items[1] with { Title = "Otra" }]); Assert.Equal("Otra", s.Playlists.Item(items[1].Id)!.Title); Assert.Single(s.Playlists.Unmatched()); Assert.Equal(["ana|dos"], s.Playlists.OwnMatchKeys());
            s.Playlists.PinItem(items[0].Id, 4); s.Playlists.DeleteItem(items[1].Id); Assert.NotNull(s.Playlists.ByOrigin(PlaylistOrigin.Spotify, "ref")); Assert.Single(s.Playlists.ByOrigin(PlaylistOrigin.Spotify));
            s.Playlists.Clear(list); Assert.Equal(-1, s.Playlists.LastPosition(list)); s.Playlists.Delete(list);

            var change = s.Tidal.Insert(new(5, true, "tracks", "1", "T", true, true)); Assert.Single(s.Tidal.Pending()); s.Tidal.Update(s.Tidal.Changes(5)[0] with { Pending = false }); Assert.Equal(change, s.Tidal.SentSince(1).Single().Id);
            s.Tidal.TrimChanges(0); Assert.Empty(s.Tidal.Changes(5)); s.Tidal.ClearChanges();
            s.Tidal.Put(new TidalPinEntity(1, "{}", 1)); Assert.Single(s.Tidal.Pins()); s.Tidal.DeletePins([1]); s.Tidal.ClearPins();
            s.Tidal.Put(new TidalKeptEntity("TRACK", 1, "{}", 1)); Assert.Single(s.Tidal.Kept()); s.Tidal.DeleteKept("TRACK", [1]); s.Tidal.ClearKept();
            Assert.Equal("5", s.Tidal.LocationOf(t)); Assert.Single(s.Tidal.OfTrack(t)); Assert.Single(s.Tidal.OfAlbum(album.Id));

            s.Lyrics.Put(new("ana|dos", LyricsSource.LrcLib, "la", false, 0, null, 1)); Assert.Equal("la", s.Lyrics.Get("ana|dos")!.Text); Assert.Equal(1, s.Lyrics.Count(LyricsSource.LrcLib)); Assert.Equal(1, s.Lyrics.FoundCount());
            s.Lyrics.ClearFound(); s.Lyrics.Delete("ana|dos"); Assert.Equal(0, s.Lyrics.FoundCount());

            Assert.Single(s.Analysis.Pending(true, [], 5)); Assert.Empty(s.Analysis.Pending(false, [], 5)); Assert.Empty(s.Analysis.Pending(true, [copy.Id], 5)); Assert.Equal(1, s.Analysis.PendingCount());
            s.Analysis.Put(new(copy.Id, "2", 2, 96000, false, false, false, false, 24, 0, 1)); Assert.Equal(2, s.Analysis.Get(copy.Id)!.Mqa); Assert.Equal(1, s.Analysis.MqaCount()); Assert.Equal(0, s.Analysis.PendingCount()); Assert.True(s.Tracks.Songs([t])[0].Mqa);

            s.Instances.Detach([src]); s.Instances.Delete(src, [copy.Location]); s.Analysis.Prune(); Assert.Null(s.Analysis.Get(copy.Id));
        });
    }

    [Theory]
    [InlineData("te para", "Té para Tres (feat. Andrea Álvarez)")]
    [InlineData("TÉ TRES", "Té para Tres (feat. Andrea Álvarez)")]
    [InlineData("alvarez", "Té para Tres (feat. Andrea Álvarez)")]
    [InlineData("nandu", "El Ñandú")]
    [InlineData("соль", "Соль")]
    public async Task SearchIgnoresAccentsAndCase(string typed, string found)
    {
        await using var db = await LibraryDatabase.OpenAsync(File1);
        await db.WriteAsync(s =>
        {
            var src = s.Sources.Insert(Source(SourceKind.Local));
            Add(s, src, "Soda Stereo", "Canción Animal", "Té para Tres (feat. Andrea Álvarez)", 1);
            Add(s, src, "Mercedes", "Raíces", "El Ñandú", 2);
            Add(s, src, "Кино", "Группа", "Соль", 3);
        });
        Assert.Equal([found], (await db.ReadAsync(s => s.Tracks.Search(typed))).Select(t => t.Title));
        // Por partes del nombre, también en álbumes y artistas
        Assert.Equal(["Canción Animal"], (await db.ReadAsync(s => s.Albums.Search("cancion"))).Select(a => a.Title));
        Assert.Equal(["Soda Stereo"], (await db.ReadAsync(s => s.Artists.Search("SODÁ"))).Select(a => a.Name));
    }

    [Fact]
    public async Task MigratingKeepsEverythingAndLeavesACopy()
    {
        await using (var old = await LibraryDatabase.OpenAsync(File1)) await old.WriteAsync(s => Add(s, s.Sources.Insert(Source(SourceKind.Local)), "Ana", "Uno", "Dos"));
        Migration[] next = [.. Migrations.All, new(Migrations.All[^1].Version + 1, "prueba", s => s.Raw("ALTER TABLE tracks ADD COLUMN stars INTEGER NOT NULL DEFAULT 3; CREATE TABLE windows_only (id INTEGER PRIMARY KEY)"))];
        await using (var db = await LibraryDatabase.OpenAsync(File1, next))
        {
            Assert.False(db.WasDamaged);
            Assert.Equal("Dos", (await db.ReadAsync(s => s.Tracks.Songs(0))).Single().Title);
            Assert.Equal(3, await db.ReadAsync(s => s.Number("SELECT stars FROM tracks")));
            Assert.Single(await db.ReadAsync(s => s.Tracks.Search("dos")));
        }
        var copy = Assert.Single(Directory.GetFiles(dir.Root, "*.copia"));
        await using var before = await LibraryDatabase.OpenAsync(copy);
        Assert.Equal(1, await before.ReadAsync(s => s.Tracks.Count()));
    }

    /// <summary>Un error en la migración no deja la base a medias ni la aparta: la próxima versión puede intentarlo otra vez.</summary>
    [Fact]
    public async Task AFailedMigrationChangesNothing()
    {
        await using (var old = await LibraryDatabase.OpenAsync(File1)) await old.WriteAsync(s => Add(s, s.Sources.Insert(Source(SourceKind.Local)), "Ana", "Uno", "Dos"));
        Migration[] bad = [.. Migrations.All, new(99, "mala", s => { s.Raw("DELETE FROM tracks"); s.Raw("CREATE TABLE tracks (id INTEGER)"); })];
        await Assert.ThrowsAsync<SqliteException>(() => LibraryDatabase.OpenAsync(File1, bad));
        await using var db = await LibraryDatabase.OpenAsync(File1);
        Assert.Equal(1, await db.ReadAsync(s => s.Tracks.Count()));
    }

    [Fact]
    public async Task ADamagedOneIsSetAsideAndAnotherStarts()
    {
        await File.WriteAllTextAsync(File1, string.Concat(Enumerable.Repeat("esto no es una base ", 400)));
        await using (var db = await LibraryDatabase.OpenAsync(File1))
        {
            Assert.True(db.WasDamaged);
            Assert.Equal(0, await db.ReadAsync(s => s.Tracks.Count()));
            await db.WriteAsync(s => { var src = s.Sources.Insert(Source(SourceKind.Local)); for (var i = 1; i < 400; i++) Add(s, src, "Ana", "Uno", "Canción " + i, i); });
        }
        Assert.Single(Directory.GetFiles(dir.Root, "library-apartada-*.db"));

        // Páginas de adentro pisadas: se abre, pero no está sana
        var bytes = await File.ReadAllBytesAsync(File1);
        for (var i = bytes.Length / 2; i < bytes.Length / 2 + 20_000; i++) bytes[i] = 0x5A;
        await File.WriteAllBytesAsync(File1, bytes);
        await using var again = await LibraryDatabase.OpenAsync(File1);
        Assert.True(again.WasDamaged);
    }

    [Fact]
    public async Task OneFromANewerAppIsSetAsideToo()
    {
        await using (await LibraryDatabase.OpenAsync(File1, [.. Migrations.All, new(50, "del futuro", s => s.Raw("CREATE TABLE futuro (id INTEGER)"))])) { }
        await using var db = await LibraryDatabase.OpenAsync(File1);
        Assert.True(db.WasDamaged);
    }

    [Fact]
    public async Task AWriteIsAllOrNothing()
    {
        await using var db = await LibraryDatabase.OpenAsync(File1);
        var told = Tables.None;
        db.Changed += t => told |= t;
        await Assert.ThrowsAsync<InvalidOperationException>(() => db.WriteAsync(s => { s.Sources.Insert(Source(SourceKind.Local)); throw new InvalidOperationException(); }));
        Assert.Empty(await db.ReadAsync(s => s.Sources.All()));
        Assert.Equal(Tables.None, told);
        await db.WriteAsync(s => s.Sources.Insert(Source(SourceKind.Local)));
        Assert.Equal(Tables.Sources | Tables.Instances | Tables.Offline | Tables.Plays, told);
    }

    [Fact]
    public async Task AScreenSeesTheChangesOfItsTables()
    {
        await using var db = await LibraryDatabase.OpenAsync(File1);
        var seen = new System.Collections.Concurrent.BlockingCollection<int>();
        using var live = db.Watch(s => s.Tracks.Count(0), seen.Add);
        int Next() { Assert.True(seen.TryTake(out var n, 5000)); return n; }
        Assert.Equal(0, Next());
        await db.WriteAsync(s => Add(s, s.Sources.Insert(Source(SourceKind.Local)), "Ana", "Uno", "Dos"));
        Assert.Equal(1, Next());
        await db.WriteAsync(s => s.Lyrics.Put(new("x", "USER", "y", false, 0, null, 1)));   // no es asunto suyo
        Assert.False(seen.TryTake(out _, 500));
        await db.WriteAsync(s => s.Sources.Delete(1));   // se lleva las copias por la clave foránea
        Assert.Equal(0, Next());
    }

    /// <summary>La base de Windows tiene las mismas tablas, columnas e índices que la de Android.</summary>
    [Fact]
    public async Task ItHasTheTablesOfAndroid()
    {
        var root = AppContext.BaseDirectory;
        while (!Directory.Exists(Path.Combine(root, "library", "schemas"))) root = Path.GetDirectoryName(root)!;
        var last = Directory.GetFiles(Path.Combine(root, "library", "schemas", "app.nimbeat.library.db.LibraryDatabase")).MaxBy(f => int.Parse(Path.GetFileNameWithoutExtension(f)))!;
        using var doc = System.Text.Json.JsonDocument.Parse(await File.ReadAllTextAsync(last));
        await using var db = await LibraryDatabase.OpenAsync(File1);
        foreach (var e in doc.RootElement.GetProperty("database").GetProperty("entities").EnumerateArray())
        {
            var table = e.GetProperty("tableName").GetString()!;
            var mine = await db.ReadAsync(s => s.Query($"SELECT name, type, \"notnull\" FROM pragma_table_info('{table}')", r => (r.Text(), r.Text(), r.Flag())));
            if (table != "tracks_fts") Assert.Equal(e.GetProperty("fields").EnumerateArray().Select(f => (f.GetProperty("columnName").GetString()!, f.GetProperty("affinity").GetString()!, f.TryGetProperty("notNull", out var n) && n.GetBoolean())).OrderBy(x => x), mine.OrderBy(x => x));
            else Assert.Equal(["album", "albumArtist", "artist", "title"], mine.Select(m => m.Item1).Order());
            if (!e.TryGetProperty("indices", out var indices)) continue;
            foreach (var i in indices.EnumerateArray())
                Assert.Equal(1, await db.ReadAsync(s => s.Number("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = @n", ("n", i.GetProperty("name").GetString()))));
        }
    }
}
