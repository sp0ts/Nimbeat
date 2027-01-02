using Nimbeat.Library;
using Nimbeat.Navigation;
using Xunit;

namespace Nimbeat.Core.Tests;

/// <summary>El historial de pantallas, lo elegido en una lista y las columnas que caben: las reglas de la maqueta.</summary>
public class NavigationTests
{
    private static string Names(History h) => string.Join(" ", h.All.Select(p => (ReferenceEquals(p, h.Here) ? "*" : "") + p.Page + p.Id));

    [Fact]
    public void BackReturnsToTheExactPlace()
    {
        var h = new History(new("albumes"));
        h.Leaving += () => h.Here.Memory.TryAdd("y", h.All.Count * 100);
        h.Go(new("album", "7"));
        Assert.False(h.Go(new("album", "7")));
        h.Go(new("canciones"));
        h.Back(); h.Back();
        Assert.Equal(("*albumes album7 canciones", 100, true), (Names(h), h.Here.Memory["y"], h.CanForward));
        h.Forward();
        Assert.Equal(200, h.Here.Memory["y"]);
        h.Go(new("playlist", "3"));   // lo de adelante se pierde
        Assert.Equal("albumes album7 *playlist3", Names(h));
    }

    /// <summary>D-134: desde Reproduciendo se va al álbum, y Volver abre Reproduciendo otra vez.</summary>
    [Fact]
    public void WhatWasOnTopComesBack()
    {
        var h = new History(new("albumes"));
        h.ShowOver("cola");
        h.Go(new("albumes"));   // el mismo lugar, pero con algo encima: cuenta como otro
        Assert.Equal(("albumes *albumes", (string?)null), (Names(h), h.Over));
        h.Back();
        Assert.Equal("cola", h.Over);
        h.Back("resumen"); Assert.Equal("resumen", h.Over);
        h.Back(); Assert.Equal((null, "albumes"), (h.Over, h.Here.Page));
    }

    [Fact]
    public void APassingScreenLeavesNoTrace()
    {
        var h = new History(new("playlist", "1"));
        h.Go(new("editar", "1"));
        h.Finish(new("playlist", "1"));
        Assert.Equal("*playlist1", Names(h));
        h.Go(new("autoeq"));
        h.Finish(new("ecualizador"));
        Assert.Equal("playlist1 *ecualizador", Names(h));
    }

    [Fact]
    public void WhatWasDeletedLeavesTheHistory()
    {
        var h = new History(new("playlists"));
        foreach (var p in new Place[] { new("playlist", "1"), new("playlists"), new("playlist", "2"), new("playlist", "1"), new("playlists") }) h.Go(p);
        h.Drop(p => p.Id == "1");
        Assert.Equal("playlists playlist2 *playlists", Names(h));
    }

    [Fact]
    public void SelectionFollowsItsSongs()
    {
        var s = new ListSelection();
        s.Follow([5, 6, 7, 6, 8]);
        s.Click(1); s.Click(3, shift: true);
        Assert.Equal([1, 2, 3], s.Chosen);
        s.Click(2, ctrl: true);
        Assert.Equal([1, 3], s.Chosen); Assert.Equal(2, s.Anchor);
        s.Follow([6, 8, 6, 5]);   // la misma canción dos veces: cada una sigue siendo la suya
        Assert.Equal([0, 2], s.Chosen);
        s.Follow([8, 6]);
        Assert.Equal([1], s.Chosen);
        s.All(); Assert.Equal(2, s.Count);
    }

    [Fact]
    public void ColumnsThatDontFitLeaveInOrder()
    {
        TableColumns.Fit At(double space, params string[] picked) => TableColumns.Arrange(TableColumns.Songs, [.. TableColumns.Usual, .. picked], space, 26, 60, 116, picked: picked);
        Assert.Empty(At(1200).Hidden);
        Assert.Equal(["src"], At(640).Hidden);               // lo que muestra la maqueta a 1180 con el panel abierto
        Assert.DoesNotContain("genre", At(640, "genre").Hidden);   // lo que se acaba de marcar se ve
        foreach (var w in new[] { 300.0, 640, 1500 })
        {
            var fit = At(w);
            Assert.Equal(w, fit.Widths.Sum() + 2 * TableColumns.Side + TableColumns.Gap * (fit.Widths.Length - 1), 3);
        }
    }

    [Fact]
    public void QualityUsesTheRulesOfAndroid()
    {
        Assert.Equal(("HI-RES", "FLAC 24/96"), (Quality.Of(96000, 24, false, "FLAC,MP3", 0)!.Badge, Quality.Of(96000, 24, false, "MP3,FLAC", 0)!.Label));
        Assert.Equal("DSD", Quality.Of(2822400, 1, true, "DSF", 0)!.Badge);
        Assert.Equal("DSD64", Quality.Of(2822400, 1, true, "DSF", 0)!.Detail);
        Assert.Equal(Tier.Cd, Quality.Of(44100, 16, false, "ALAC", 0)!.Tier);
        Assert.Equal("MP3", Quality.Of(44100, 0, false, "MP3", 320)!.Badge);
        Assert.Null(Quality.Of(0, 0, false, null, 0));
        Assert.Equal(('A', '#', 'Ñ'), (Listing.Initial("«Árbol»"), Listing.Initial("1990"), 'Ñ'));
    }
}
