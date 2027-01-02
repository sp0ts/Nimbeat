using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Las vistas de Reproduciendo (<c>PLAYER</c> en la maqueta), que tapan la pantalla y dejan a la vista la barra de título, el reproductor y la barra de estado. Una vista nueva (la letra, en
/// el paso P10) es una línea en <see cref="Tabs"/>.
/// </summary>
internal static class NowViews
{
    public const string Summary = "reproduciendo", Queue = "cola", Path = "ruta", Nothing = "nada-sonando";

    /// <summary>A cuál vuelve cada una; null cierra Reproduciendo.</summary>
    public static string? Parent(string? view) => null;

    /// <summary>Las pestañas de la derecha.</summary>
    internal static IReadOnlyList<(string Key, string Title, Func<Hub, FrameworkElement> Make)> Tabs =>
    [
        (Summary, Tx.ui_sum, hub => new NowSummary(hub)), (Queue, Tx.queue, hub => new QueueList(hub, Ambient.Player)), (Path, Tx.path, hub => new PathList(hub, Ambient.Player, small: false)),
    ];

    public static FrameworkElement Create(Hub hub, string view) => hub.Player.Current == null ? new NothingView(hub) : new PlayingView(hub, view == Nothing ? Summary : view);

    /// <summary>Todo lo propio, en cualquier orden.</summary>
    public static void ShuffleAll(Hub hub) => hub.Run(async () => await hub.Player.PlayAsync(await hub.Library.Songs(SourceKind.OwnSources), 0, Origin.Library, shuffle: true));
}

/// <summary>Reproduciendo en toda la ventana (<c>playerView</c>): la portada a la izquierda y, a la derecha, Resumen, Cola o Ruta.</summary>
internal sealed partial class PlayingView : UserControl
{
    private static readonly Scheme S = Ambient.Player;
    private readonly Hub hub;
    private readonly CoverView cover = new(S, 600, new CornerRadius(8), stretches: true);
    private readonly Grid square = new() { HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Bottom };
    private readonly TextBlock title = Controls.Text("", 26, 800, S.Ink, TextWrapping.Wrap, 32);
    private readonly StackPanel links = new() { Orientation = Orientation.Horizontal, Spacing = 12, Margin = new(0, 2, 0, 0) };
    private readonly Btn like, more;
    private readonly Grid root = new() { MaxWidth = 1360 }, panel = new() { Padding = new(0, 12, 0, 0) };
    private readonly StackPanel tabs;
    private readonly FrameworkElement origin;
    private readonly TextBlock originName = Controls.Text("", 12.5, 700, S.Ink, line: 18);

    public PlayingView(Hub hub, string view)
    {
        this.hub = hub;
        IsTabStop = false;
        square.Children.Add(Controls.Shadow(8, 40, 16, .3f));
        square.Children.Add(cover);
        title.MaxLines = 2;
        like = Controls.Icon(S, Icons.Heart, Tx.like, () => { if (hub.Player.Current is { TrackId: > 0 } s) hub.Do.Like(s.TrackId); }, size: 20, role: Role.Toggle);
        like.Fill(Ambient.None, S.Press);
        more = Controls.Icon(S, Icons.More, Tx.song_options, () => OpenMenu(more!, null), role: Role.Menu);
        var words = new StackPanel { Children = { title, links } };
        var under = new Grid { ColumnSpacing = 4, ColumnDefinitions = { new() { Width = GridLength.Auto, MaxWidth = 2000 }, Controls.Auto(), Controls.Auto() }, Children = { new Trail { Gap = 10, Flexible = words, Children = { words, like, more } } } };
        Grid.SetColumnSpan((FrameworkElement)under.Children[0], 3);
        var holder = new Grid { Children = { square } };
        holder.SizeChanged += (_, e) => square.Width = square.Height = Math.Max(80, Math.Min(640, Math.Min(e.NewSize.Width, e.NewSize.Height)));
        var left = new Grid { RowSpacing = 14, RowDefinitions = { new() { MaxHeight = 640 }, Controls.AutoRow() }, Children = { holder, under.At(row: 1) } };
        left.ContextRequested += (_, e) => { e.Handled = true; OpenMenu(left, e.TryGetPosition(left, out var p) ? p : null); };

        tabs = Controls.Tabs(S, Tx.tab_playing, [.. NowViews.Tabs.Select(t => (t.Key, t.Title))], view, hub.Places.ShowOver, height: 38, size: 14, pad: 10);
        tabs.Margin = new(-10, 0, 0, 0);
        var (say, go) = (Controls.Text(Tx.playing_from, 12.5, 500, S.Muted, line: 18), hub.Player.From.Where);
        var line = Controls.Row(5, say, originName);
        origin = go != null && Pages.Has(go.Page) ? new Btn(line, Tx.playing_from, () => hub.Places.Go(new(go.Page, go.Id, go.Part, go.Query)), Role.Link) { Underlined = originName } : line;
        origin.HorizontalAlignment = HorizontalAlignment.Right;
        var bar = new Grid { ColumnSpacing = 14, BorderBrush = S.Line, BorderThickness = new(0, 0, 0, 1), ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { tabs, origin.At(column: 1) } };
        panel.Children.Add(NowViews.Tabs.First(t => t.Key == view).Make(hub));
        var right = new Grid { RowDefinitions = { Controls.AutoRow(), new() }, Children = { bar, panel.At(row: 1) } };
        root.ColumnDefinitions.Add(Controls.Star(1.08));
        root.ColumnDefinitions.Add(Controls.Star());
        root.Children.Add(left);
        root.Children.Add(right.At(column: 1));
        Content = root;
        SizeChanged += (_, e) =>
        {
            var wide = e.NewSize.Width >= 1100;
            (root.ColumnSpacing, root.Padding) = wide ? (36, new Thickness(32, 14, 32, 20)) : (24, new Thickness(20, 8, 20, 12));
            (title.FontSize, title.LineHeight) = wide ? (26, 32) : (21, 26);
            origin.Visibility = wide ? Visibility.Visible : Visibility.Collapsed;
        };
        Loaded += (_, _) => { hub.Player.SongChanged += Song; hub.Library.LikedChanged += Liked; Song(); };
        Unloaded += (_, _) => { hub.Player.SongChanged -= Song; hub.Library.LikedChanged -= Liked; };
    }

    private void Song()
    {
        if (hub.Player.Current is not { } s) { hub.Window.Frame.RefreshOver(); return; }
        title.Text = s.Title;
        links.Children.Clear();
        foreach (var l in NowPanel.SongLinks(hub, S, s, 14, even: true)) links.Children.Add(l);
        if (s.Row is { Year: > 0 } r) links.Children.Add(Controls.Text(r.Year.ToString(), 14, 500, S.Muted, line: 18));
        originName.Text = hub.Player.From.Name;
        hub.Window.ShowCoverOf(s, cover);
        Liked();
    }

    private void Liked()
    {
        var known = hub.Player.Current is { TrackId: > 0 };
        var on = known && hub.Library.Liked.Contains(hub.Player.Current!.TrackId);
        like.Visibility = more.Visibility = known ? Visibility.Visible : Visibility.Collapsed;
        like.On = on;
        Controls.Change(like, on ? Icons.HeartFilled : Icons.Heart, on ? Tx.unlike : Tx.like);
    }

    private void OpenMenu(FrameworkElement by, Windows.Foundation.Point? at)
    {
        if (hub.Player.Current?.Row is { } s) Menus.ShowAt(by, at, hub.Do.SongMenu([s], () => hub.Player.Seek(0)));
    }
}

/// <summary>El resumen de Reproduciendo (<c>summary</c>): la ruta en seis líneas y lo que viene.</summary>
internal sealed partial class NowSummary : UserControl
{
    private static readonly Scheme S = Ambient.Player;
    private readonly Hub hub;
    private readonly StackPanel list = new();
    private string shown = "";

    public NowSummary(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        Content = new Fitted(list, new(0, 0, 8, 0)) { VerticalAlignment = VerticalAlignment.Top };
        Loaded += (_, _) => { hub.Player.Changed += Draw; hub.Player.SongChanged += Draw; Draw(); };
        Unloaded += (_, _) => { hub.Player.Changed -= Draw; hub.Player.SongChanged -= Draw; };
    }

    private void Draw()
    {
        var (p, path) = (hub.Player, hub.Player.Path);
        var coming = p.Music.Upcoming.Take(5).ToList();
        var key = $"{string.Join(',', coming.Select(x => x.Key))}|{p.Current?.Key}|{p.Error}|{p.Music.LoudAsk}|{path?.Title}{string.Join('|', path?.Steps.Select(x => x.Value) ?? [])}";
        if (key == shown || p.Current == null) return;
        shown = key;
        list.Children.Clear();
        if (Sound.Loud(hub, S) is { } loud) { loud.Margin = new(0, 0, 0, 10); list.Children.Add(loud); }
        else if (p.Error is { } error) { var b = Controls.Banner(S, "warn", Icons.Info, Tx.cant_play, error); b.Margin = new(0, 0, 0, 10); list.Children.Add(b); }
        if (p.Current.Row == null) { var b = Controls.Banner(S, "glass", Icons.Folder, Tx.outside_title, p.Current.File ?? "", p.Current.File is { } file ? Controls.Link(S, Tx.outside_add, () => hub.Do.AddFolders([file])) : null); b.Margin = new(0, 0, 0, 10); list.Children.Add(b); }
        if (path != null) list.Children.Add(PathPieces.Card(S, path, () => hub.Places.ShowOver(NowViews.Path)));
        var more = coming.Count > 0;
        list.Children.Add(Controls.Section(S, Tx.ui_coming, more ? Controls.Link(S, Tx.ui_see_queue, () => hub.Places.ShowOver(NowViews.Queue)) : null));
        if (!more) list.Children.Add(Controls.Hint(Tx.queue_none, S, 0));
        foreach (var (i, song) in coming.Index()) { var r = new QueueRow(null, hub, S, now: false); r.Show(i, song); list.Children.Add(r); }
    }
}

/// <summary>Nada sonando (<c>nada-sonando</c>): por dónde empezar. Lo escuchado hace poco llega con el historial (paso P6).</summary>
internal sealed partial class NothingView : UserControl
{
    private static readonly Scheme S = Ambient.Player;

    public NothingView(Hub hub)
    {
        IsTabStop = false;
        var starts = new Grid { ColumnSpacing = 8, RowSpacing = 8, Margin = new(0, 20, 0, 0), ColumnDefinitions = { new(), new() } };
        void Start(IconData icon, string title, string sub, Action go)
        {
            var n = starts.Children.Count;
            if (n % 2 == 0) starts.RowDefinitions.Add(Controls.AutoRow());
            var words = Rows.Words(S, title, sub);
            words.VerticalAlignment = VerticalAlignment.Center;
            var row = new Grid { ColumnSpacing = 12, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { new Border { Width = 32, Height = 32, CornerRadius = new(6), Background = S.Chip, Child = new Glyph(icon, S.Ink, 18) }, words.At(column: 1) } };
            var b = new Btn(row, $"{title}. {sub}", go) { MinHeight = Metrics.H(56), Padding = new(12, 8, 12, 8), CornerRadius = new(8), BorderBrush = S.GlassLine, BorderThickness = new(1), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch };
            starts.Children.Add(b.Fill(S.Glass, S.GlassHover).At(n / 2, n % 2));
        }
        var title = Controls.Title(Tx.what_shall, S, 28, 34, 800);
        title.Margin = new(0, 14, 0, 0);
        var lead = Controls.Text(Tx.start_note, 14, 500, S.Muted, TextWrapping.Wrap, 21);
        lead.Margin = new(0, 4, 0, 0);
        var mark = Icons.Mark(56, S.Ink);
        mark.HorizontalAlignment = HorizontalAlignment.Left;
        Content = new ScrollViewer { Content = new StackPanel { MaxWidth = 640, VerticalAlignment = VerticalAlignment.Center, Padding = new(24), Children = { mark, title, lead, starts } }, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, VerticalContentAlignment = VerticalAlignment.Center };

        Loaded += (_, _) => hub.Run(async () =>
        {
            var (songs, albums) = (await hub.Library.Songs(SourceKind.OwnSources), await hub.Library.Albums(SourceKind.OwnSources));
            starts.Children.Clear();
            starts.RowDefinitions.Clear();
            if (songs.Count > 0)
            {
                Start(Icons.Shuffle, Tx.st_shuffle, Tx.songs_n(songs.Count), () => NowViews.ShuffleAll(hub));
                Start(Icons.Library, Tx.st_random, Tx.st_random_note(albums.Count), () => hub.Do.PlayAlbum(albums[Random.Shared.Next(albums.Count)]));
                Start(Icons.Plus, Tx.recently_added, Tx.st_recent_note, () => hub.Do.PlaySongs([.. Listing.Order(songs, new("added")).Take(50)], 0, new(Tx.recently_added)));
            }
            if (hub.Library.LikedCount > 0) Start(Icons.Heart, Tx.liked, Tx.songs_n(hub.Library.LikedCount), () => hub.Run(async () => await hub.Player.PlayAsync(await (await hub.App.Library).ReadAsync(s => s.Likes.Songs(0)), 0, new(Tx.liked, new("me-gusta")))));
            Start(Icons.Folder, Tx.st_open, Tx.st_open_note, hub.Do.OpenFiles.Do);
        });
        hub.Player.SongChanged += Gone;
        Unloaded += (_, _) => hub.Player.SongChanged -= Gone;
        void Gone() { if (hub.Player.Current != null) hub.Places.ShowOver(null); }
    }
}
