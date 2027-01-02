using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Álbumes de Mi música, en cuadrícula o en lista (<c>PAGES.albumes</c>).</summary>
internal sealed partial class AlbumsPage(Hub hub, Place place) : LibraryPage(hub, place, "albumes", Tx.lib_albumes)
{
    private string shownAs = "";
    public Tiles? Tiles { get; private set; }

    protected override Sort Usual => new("artist");
    protected override IReadOnlyList<(string, string)> Sorts => [.. Listing.AlbumSorts.Select(s => (s, SongTable.TitleOf(s)))];
    protected override IEnumerable<FrameworkElement> Extras() => [Controls.Views(S, Tx.ui_view, [("grid", Icons.Grid, Tx.ui_grid), ("list", Icons.Rows, Tx.ui_list)], View, Choose)];

    protected override async Task ShowAsync()
    {
        var (sort, all) = (Sort.By, await Hub.Library.Albums(Filter.Source));
        var albums = await Task.Run(() => Listing.Order(all.Where(Filter.Now.Passes), sort));
        Say(albums.Sum(a => a.Tracks), albums.Count == 0 ? [] : [Controls.Second(S, Icons.Shuffle, Tx.shuffle, () => NowShuffle(albums), small: true)]);
        if (albums.Count == 0) { (Tiles, shownAs) = (null, ""); Put(Nothing()); return; }
        var fresh = Tiles == null || shownAs != View;
        if (fresh) Tiles = Keep("albumes", Albums.Make(Hub, View == "list", () => Sort, by => SortBy(new(by))));
        shownAs = View;
        Tiles!.Show([.. albums.Select(a => Albums.Item(a, sort == "title"))]);
        if (fresh) Put(Scroll(new StackPanel { Padding = View == "list" ? new(0, 3, 0, 26) : new(20, 14, 20, 26), Children = { Tiles } }), View == "list" ? Tiles.Header() : null);
    }

    private void NowShuffle(List<AlbumRow> albums) => Hub.Run(async () => await Hub.Player.PlayAsync(await Hub.Library.SongsOf(albums.Select(a => a.Id)), 0, new(Tx.your_library, new("albumes")), shuffle: true));
}

/// <summary>Álbumes para una cuadrícula o una lista, con lo que se hace con ellos. Lo usa cualquier pantalla que muestre álbumes.</summary>
internal static class Albums
{
    public static TileItem Item(AlbumRow a, bool byTitle = false, string? sub = null)
    {
        var q = Quality.Of(a.Rate, a.Bits, a.Dsd, a.Formats, a.Kbps);
        return new(a.Id, a.Title, a.ArtPath, sub ?? a.Artist)
        {
            Meta = q?.Detail ?? "", Sources = a.Sources, Badge = q?.Badge ?? "", Letter = Listing.Initial(byTitle ? a.Title : a.Artist), Length = (a.Tracks, a.DurationMs), Data = a,
            Cell = key => key switch
            {
                "artist" => a.Artist, "year" => a.Year > 0 ? a.Year.ToString() : "–", "genre" => a.Genre ?? "–", "tracks" => Fmt.Number(a.Tracks), "quality" => q?.Label ?? "–", "added" => Listing.Ago(a.AddedAt), "time" => Listing.Minutes(a.DurationMs), _ => "",
            },
        };
    }

    /// <param name="sort">El orden de ahora, si los encabezados de la lista ordenan.</param>
    /// <param name="part">La parte de la biblioteca donde se abren: «streaming» o vacío.</param>
    public static Tiles Make(Hub hub, bool asList, Func<Sort>? sort = null, Action<string>? sortBy = null, string part = "", string[]? columns = null) => new(hub, new(Tx.lib_albumes, t => hub.Go("album", t.Id, part))
    {
        Play = t => hub.Do.PlayAlbum((AlbumRow)t.Data!), Menu = t => hub.Do.AlbumMenu((AlbumRow)t.Data!), Songs = async list => await hub.Library.SongsOf(list.Select(t => t.Id)),
        From = () => new(Tx.your_library, new("albumes")), Artist = Pages.Has("artista") ? t => hub.Do.GoArtist((AlbumRow)t.Data!) : null,
        Columns = columns ?? ["artist", "year", "genre", "tracks", "quality", "src", "added", "time"], ListTitle = Tx.sort_album, Sort = sort, SortBy = sortBy, Sortable = k => k is "title" || Listing.AlbumSorts.Contains(k),
    }, asList);
}
