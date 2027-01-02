using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>El panel Sonando (<c>nowPanel</c>): la canción de ahora y, en pestañas, la cola y la ruta. La letra llega en el paso P10: se agrega en <see cref="Tabs"/>.</summary>
internal sealed partial class NowPanel : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly Hub hub;
    private readonly CoverView small = new(S, 88, 6), large = new(S, 320, new CornerRadius(8), stretches: true);
    private readonly TextBlock title = Controls.Text("", 15, 700, S.Ink, line: 20), quality = Controls.Text("", 12, 500, S.Ink, line: 16);
    private readonly Grid top = new() { ColumnSpacing = 12, RowSpacing = 10, Padding = new(14, 0, 14, 12) }, body = new() { Padding = new(14, 8, 4, 0) };
    private readonly StackPanel words, links = new();
    private readonly Btn smallButton, largeButton;
    private readonly Border box;
    private StackPanel tabs = null!;
    private readonly Border tabsLine;

    public NowPanel(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        var name = Controls.Text(Tx.ui_now, 13.5, 700, S.Ink);
        name.VerticalAlignment = VerticalAlignment.Center;
        AutomationProperties.SetHeadingLevel(name, AutomationHeadingLevel.Level2);
        var head = new Grid
        {
            Height = 40, Padding = new(14, 0, 8, 0), ColumnSpacing = 2, ColumnDefinitions = { Controls.Star(), Controls.Auto(), Controls.Auto() },
            Children = { name, Controls.Icon(S, Icons.Expand, Tx.ui_full, hub.Do.Full.Do, 28, 15).At(column: 1), Controls.Icon(S, Icons.Close, Tx.ui_panel_hide, () => hub.Window.Frame.TogglePanel(), 28, 15).At(column: 2) },
        };
        quality.Margin = new(0, 4, 0, 0);
        smallButton = new Btn(small, Tx.ui_full, hub.Do.Full.Do) { Width = 88, Height = 88 };
        largeButton = new Btn(large, Tx.ui_full, hub.Do.Full.Do) { HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch, VerticalContentAlignment = VerticalAlignment.Stretch };
        largeButton.SizeChanged += (_, e) => largeButton.Height = e.NewSize.Width;
        words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { title, links, quality } };
        top.ContextRequested += (_, e) =>
        {
            if (hub.Player.Current?.Row is not { } s) return;
            e.Handled = true;
            Menus.ShowAt(top, e.TryGetPosition(top, out var p) ? p : null, hub.Do.SongMenu([s], () => hub.Player.Seek(0)));
        };
        tabsLine = new Border { BorderBrush = S.Edge, BorderThickness = new(0, 0, 0, 1), Padding = new(10, 0, 10, 0) };
        var all = new Grid { RowDefinitions = { Controls.AutoRow(), Controls.AutoRow(), Controls.AutoRow(), new() }, Children = { head, top.At(row: 1), tabsLine.At(row: 2), body.At(row: 3) } };
        box = new Border { Child = all, Background = S.Surface, BorderBrush = S.Edge, BorderThickness = new(1, 0, 0, 0) };
        Content = box;
        SizeChanged += (_, _) => Shape();
        Loaded += (_, _) => { hub.Player.SongChanged += Song; hub.Player.Changed += Quality; hub.Settings.NowTab.Changed += Tab; Song(); Tab(); };
        Unloaded += (_, _) => { hub.Player.SongChanged -= Song; hub.Player.Changed -= Quality; hub.Settings.NowTab.Changed -= Tab; };
    }

    /// <summary>Encima de la página, el fondo no deja ver lo de atrás.</summary>
    public bool OnTop { set => box.Background = value ? S.Sheet : S.Surface; }
    public void TakeFocus() => tabs.Children.OfType<Btn>().FirstOrDefault(b => b.On)?.Focus(FocusState.Programmatic);

    /// <summary>Las pestañas que existen: su nombre en los ajustes, su título y lo que muestran.</summary>
    private IReadOnlyList<(string Key, string Title, Func<FrameworkElement> Make)> Tabs() =>
    [
        ("cola", Tx.queue, () => new QueueList(hub, S)), ("ruta", Tx.path, () => new PathList(hub, S, small: true)),
    ];

    private void Tab()
    {
        var all = Tabs();
        var now = all.FirstOrDefault(t => t.Key == hub.Settings.NowTab.Value);
        if (now.Key == null) now = all[0];
        if (tabs == null || tabsLine.Child == null) { tabs = Controls.Tabs(S, Tx.ui_now, [.. all.Select(t => (t.Key, t.Title))], now.Key, v => hub.Settings.NowTab.Value = v); tabsLine.Child = tabs; }
        foreach (var b in tabs.Children.OfType<Btn>()) b.On = (string)b.Tag == now.Key;
        body.Children.Clear();
        if (hub.Player.Current != null) body.Children.Add(now.Make());
    }

    private void Song()
    {
        var s = hub.Player.Current;
        if (s == null) { body.Children.Clear(); return; }
        if (body.Children.Count == 0 && tabs != null) Tab();
        (title.Text, quality.Text) = (s.Title, hub.Player.Format?.Label ?? "");
        links.Children.Clear();
        foreach (var l in SongLinks(hub, S, s)) links.Children.Add(l);
        hub.Window.ShowCoverOf(s, small);
        hub.Window.ShowCoverOf(s, large);
    }
    // El formato se sabe un poco después que la canción.
    private void Quality() { if (hub.Player.Format?.Label is { } label && quality.Text != label) quality.Text = label; }

    /// <summary>El artista y el álbum de lo que suena: se tocan si existe su pantalla.</summary>
    public static IEnumerable<FrameworkElement> SongLinks(Hub hub, Scheme s, Song song, double size = 13, bool even = false)
    {
        FrameworkElement Of(string text, bool strong, Action? go)
        {
            if (go != null) { var l = Controls.Link(s, text, go, size: size, weight: strong ? 600 : 500, ink: strong ? s.Ink : s.Muted); (l.HorizontalAlignment, l.MinHeight) = (HorizontalAlignment.Left, 18); return l; }
            return Controls.Text(text, size, strong ? 600 : 500, strong ? s.Ink : s.Muted, line: 18);
        }
        if (song.Artist.Length > 0) yield return Of(song.Artist, !even, song.Row is { } r && Pages.Has("artista") ? () => hub.Do.GoArtist(r) : null);
        if (song.Album.Length > 0) yield return Of(song.Album, false, song.AlbumId > 0 && Pages.Has("album") ? () => hub.Go("album", song.AlbumId) : null);
    }

    // Con alto de sobra, la portada va a todo el ancho; si no, chica y al lado.
    private bool? tall;
    private void Shape()
    {
        var now = ActualHeight >= 700;
        if (tall == now) return;
        tall = now;
        top.Children.Clear();
        top.ColumnDefinitions.Clear();
        top.RowDefinitions.Clear();
        (title.FontSize, title.LineHeight) = now ? (17, 23) : (15, 20);
        if (now)
        {
            top.RowDefinitions.Add(Controls.AutoRow());
            top.RowDefinitions.Add(Controls.AutoRow());
            top.Children.Add(largeButton);
            top.Children.Add(words.At(row: 1));
        }
        else
        {
            top.ColumnDefinitions.Add(Controls.Auto());
            top.ColumnDefinitions.Add(Controls.Star());
            top.Children.Add(smallButton);
            top.Children.Add(words.At(column: 1));
        }
    }
}
