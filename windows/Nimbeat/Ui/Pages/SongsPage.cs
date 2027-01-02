using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Canciones de Mi música (<c>PAGES.canciones</c>).</summary>
internal sealed partial class SongsPage(Hub hub, Place place) : LibraryPage(hub, place, "canciones", Tx.lib_canciones)
{
    private Btn? dense;
    public SongTable? Table { get; private set; }

    protected override Sort Usual => new("artist");
    protected override bool Inverts => true;
    protected override IReadOnlyList<(string, string)> Sorts => [.. Listing.SongSorts.Select(s => (s, SongTable.TitleOf(s)))];

    protected override IEnumerable<FrameworkElement> Extras()
    {
        var on = Hub.Settings.CompactRows.Value;
        dense = Controls.Icon(S, Icons.Rows, on ? Tx.ui_dense_on : Tx.ui_dense_off, Hub.Do.Dense.Do, 32, 16, role: Role.Toggle);
        dense.On = on;
        return [dense];
    }

    private static Origin From => Filter.Source > 0 ? new(Tx.your_library, new("canciones")) : Origin.Library;

    protected override async Task ShowAsync()
    {
        var (sort, all) = (Sort, await Hub.Library.Songs(Filter.Source));
        var played = sort.By == "played" || Hub.Settings.Columns.Value.Contains("played") ? await Hub.Library.LastPlayed() : null;
        var songs = await Task.Run(() => Listing.Order(all.Where(Filter.Now.Passes), sort, played));
        Say(songs.Count, songs.Count == 0 ? [] : [Controls.Solid(S, Icons.Play, Tx.play_all, () => Hub.Do.PlaySongs(Table!.Songs, 0, From), small: true), Controls.Second(S, Icons.Shuffle, Tx.shuffle, () => Hub.Do.PlaySongs(Table!.Songs, 0, From, shuffle: true), small: true)]);
        if (songs.Count == 0) { Table = null; Put(Nothing()); return; }
        var fresh = Table == null;
        if (fresh)
        {
            Table = Keep("canciones", new SongTable(Hub, new(TableKind.Library, () => From)
            {
                Sort = () => Sort, SortBy = by => SortBy(Sort.Toggle(by)),
                Letter = s => Listing.Initial(Sort.By switch { "artist" => s.Artist, "album" => s.Album, _ => s.Title }),
            }));
            Hub.Settings.Columns.Changed += OnColumns;
            Unloaded += (_, _) => Hub.Settings.Columns.Changed -= OnColumns;
        }
        Table!.Show(songs, played: played);
        if (fresh) Put(Scroll(new StackPanel { Padding = new(0, 3, 0, 26), Children = { Table } }), Table.Header());
    }

    private void OnColumns() { if (Hub.Settings.Columns.Value.Contains("played")) Hub.Run(ShowAsync); }

    /// <summary>10.000 canciones a partir de las que haya, para medir el desplazamiento (<c>--desplazar</c>).</summary>
    public async Task<ScrollViewer> ShowManyAsync(int count)
    {
        await Ready;
        var some = (await Hub.Library.Songs(0)) is { Count: > 0 } real ? real : [new(1, "Canción de prueba", "Artista", "Álbum", 1, 1, 1, 2020, 200_000, 96_000, 24, false, "FLAC", 0, true, 0, false, false, false, false, "Rock", null, "1")];
        var table = new SongTable(Hub, new(TableKind.Library, () => From));
        table.Show([.. Enumerable.Range(0, count).Select(i => some[i * 31 % some.Count] with { Id = i + 1 })]);
        var scroll = new ScrollViewer { Content = table };
        Put(scroll, table.Header());
        return scroll;
    }
}
