using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Un álbum (<c>PAGES.album</c>): su portada y sus canciones, con un título por disco. Las copias, la descarga, «Más de…» y las otras formas de reproducir las completa el paso P6.
/// </summary>
internal sealed partial class AlbumPage : Page
{
    private readonly StackPanel column = new();
    private SongTable? table;
    private ScrollViewer? scroll;
    private AlbumRow? album;

    public AlbumPage(Hub hub, Place place) : base(hub, place)
    {
        Loaded += (_, _) => hub.Library.Changed += Again;
        Unloaded += (_, _) => hub.Library.Changed -= Again;
    }
    private void Again() => Hub.Run(LoadAsync);
    public void ScrollTo(double y) => scroll?.ChangeView(null, y, null, true);

    protected override async Task LoadAsync()
    {
        var songs = await Hub.Library.AlbumSongs(Place.Number);
        album = (await Hub.Library.Albums(0)).Find(a => a.Id == Place.Number);
        if (album == null) { Content = Controls.Empty(S, Tx.album_gone, Tx.album_gone_body); Hub.Places.Drop(p => p.Page == "album" && p.Id == Place.Id); return; }
        var (a, q) = (album, Quality.Of(album.Rate, album.Bits, album.Dsd, album.Formats, album.Kbps));
        var total = songs.Sum(s => s.DurationMs);
        Say($"{Tx.songs_n(songs.Count)} · {Listing.Minutes(total)}");
        var discs = songs.Select(s => s.Disc).Distinct().Count();

        column.Children.Clear();
        column.Children.Add(Hero.Make(S, a.ArtPath, a.Title, Facts(a, songs.Count, total, discs), null,
            Controls.Solid(S, Icons.Play, Tx.play, () => Hub.Do.PlayAlbum(a)), Controls.Second(S, Icons.Shuffle, Tx.shuffle, () => Hub.Do.PlayAlbum(a, shuffle: true)), More(by => Menus.Show(by, Hub.Do.AlbumMenu(a)), a.Title)));
        ((FrameworkElement)column.Children[0]).ContextRequested += (_, e) => { e.Handled = true; var by = (FrameworkElement)column.Children[0]; Menus.ShowAt(by, e.TryGetPosition(by, out var p) ? p : null, Hub.Do.AlbumMenu(a)); };

        var before = new Dictionary<int, IReadOnlyList<object>>();
        if (discs > 1) for (var i = 0; i < songs.Count; i++) if (i == 0 || songs[i].Disc != songs[i - 1].Disc) before[i] = [Tx.info_disc(songs[i].Disc)];
        var old = table;
        table = Keep("canciones", new SongTable(Hub, new(TableKind.Album, () => new Origin(a.Title, new("album", Place.Id, Place.Part))) { UsualQuality = q?.Label, Streaming = Place.Part == "streaming" }));
        table.Show(songs, before);
        if (old != null) table.Restore(old.Save());
        var header = table.Header(Ambient.None, lines: false);
        column.Children.Add(header);
        column.Children.Add(table);
        var note = Controls.Text(Tx.added_x(Tx.Lower(Listing.Ago(a.AddedAt))) + (a.OnPc ? " · " + Tx.in_this_pc : a.OfflineTracks > 0 ? " · " + Tx.n_downloaded(a.OfflineTracks, a.Tracks) : ""), 13, 500, S.Muted, line: 19);
        note.Margin = new(20, 14, 20, 26);
        column.Children.Add(note);
        if (scroll == null) { scroll = Scroll(column); Content = table.Sticky(scroll, header); } else { ((Grid)Content).Children.Clear(); Content = table.Sticky(scroll, header); }
    }

    private StackPanel Facts(AlbumRow a, int songs, long ms, int discs)
    {
        var rest = string.Join(" · ", new[] { a.Year > 0 ? a.Year.ToString() : "", a.Genre ?? "", discs > 1 ? Tx.n_discs(discs) : "", Tx.songs_n(songs), Listing.Minutes(ms) }.Where(t => t.Length > 0));
        FrameworkElement who = Pages.Has("artista") ? Controls.Link(S, a.Artist, () => Hub.Do.GoArtist(a), size: 13.5) : Controls.Text(a.Artist, 13.5, 700, S.Ink);
        var t = Controls.Text(" · " + rest, 13.5, 500, S.Muted);
        who.VerticalAlignment = t.VerticalAlignment = VerticalAlignment.Center;
        return new StackPanel { Orientation = Orientation.Horizontal, Children = { who, t } };
    }

    /// <summary>El botón ⋮ de la cabecera.</summary>
    public static Btn More(Action<Btn> open, string title)
    {
        Btn b = null!;
        b = Controls.Icon(S, Icons.More, Tx.more_x(title), () => open(b), plain: false, role: Role.Menu);
        b.BorderBrush = S.Line;
        return b;
    }
}

/// <summary>La cabecera de un álbum o una playlist (<c>.dhero</c>): la portada, el título, sus datos y los botones.</summary>
internal static class Hero
{
    public static Grid Make(Scheme s, string? cover, string title, FrameworkElement facts, FrameworkElement? picture, params ReadOnlySpan<UIElement> buttons)
    {
        if (picture == null) { var c = new CoverView(s, 148, 6); c.Show(cover); picture = c; }
        var art = new Grid { Width = 148, Height = 148, VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Shadow(6, 18, 6, .16f), picture } };
        var head = Controls.Title(title, s, 26, 32, 800);
        (head.TextWrapping, head.MaxLines, head.CharacterSpacing) = (TextWrapping.Wrap, 2, -23);
        var row = new Wrap { Margin = new(0, 2, 0, 0) };
        foreach (var b in buttons) row.Children.Add(b);
        var words = new StackPanel { Spacing = 8, VerticalAlignment = VerticalAlignment.Center, Children = { head, facts, row } };
        return new Grid { ColumnSpacing = 20, Margin = new(20, 14, 20, 14), Background = Ambient.None, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { art, words.At(column: 1) } };
    }
}
