using Nimbeat.Data;
using Nimbeat.Sample;
using Nimbeat.Settings;

namespace Nimbeat.Tests;

public sealed class SampleTests
{
    [Fact]
    public async Task ItIsARealLibraryInARealDatabase()
    {
        using var dir = new Temp();
        var paths = new AppPaths(dir.Root);
        using var settings = new AppSettings(null);
        await using var db = await LibraryDatabase.OpenAsync(paths.Database);
        Assert.True(await SampleLibrary.FillAsync(db, paths, settings));
        Assert.False(await SampleLibrary.FillAsync(db, paths, settings));   // ya tiene música: no se toca
        var (own, all, lists, history, liked) = await db.ReadAsync(s => (s.Albums.Rows(SourceKind.OwnSources), s.Albums.Rows(0), s.Playlists.Rows(), s.History.Page(500, 0), s.Likes.Songs(0)));
        Assert.Equal(24, all.Count);
        Assert.True(own.Count is > 15 and < 24, $"{own.Count} propios");
        Assert.All(all, a => Assert.True(File.Exists(a.ArtPath)));
        Assert.Contains(all, a => a.Dsd && a.Rate == 2_822_400);
        Assert.Equal(8, lists.Count);
        Assert.Contains(lists, p => p.Name == "Domingo" && p.Unmatched == 4);
        Assert.True(history.Count > 300 && history.TrueForAll(h => h.TrackId != null));
        Assert.Equal(12, liked.Count);
        Assert.Equal([0, 1, 2, 3, 4], (await db.ReadAsync(s => s.Sources.Rows())).Select(r => r.ColorIndex).Order());
        if (Environment.GetEnvironmentVariable("NIMBEAT_MUESTRA") is { } keep) File.Copy(all[0].ArtPath!, keep, true);
    }
}
