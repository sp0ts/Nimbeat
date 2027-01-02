using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Input;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// El buscador de la barra de título y lo que cae de él (<c>findList</c>): lo reciente o los primeros resultados de la biblioteca, agrupados en artistas, álbumes y canciones. La
/// página con todos los resultados y los botones de dónde buscar llegan en el paso P6: aparecen solos al existir la pantalla «buscar».
/// </summary>
internal sealed partial class Finder : UserControl
{
    private static readonly Scheme S = Ambient.App, B = Ambient.Bars;
    private readonly Hub hub;
    private readonly TextBox input;
    private readonly Btn clear;
    private readonly Border keys;
    private readonly StackPanel list = new();
    private readonly Border drop;
    private readonly Popup popup = new() { ShouldConstrainToRootBounds = true };
    private readonly DispatcherTimer wait = new() { Interval = TimeSpan.FromMilliseconds(120) };
    private int asked;

    public Finder(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        input = Rows.Input(B, Tx.ui_search, Tx.ui_search);
        (input.FontSize, input.Tag) = (13, "buscar");
        clear = Controls.Icon(B, Icons.Close, Tx.clear, () => { input.Text = ""; input.Focus(FocusState.Programmatic); }, 24, 13);
        var hint = Controls.Text("Ctrl F", 11, 600, B.Muted, line: 16);
        keys = new Border { Child = hint, CornerRadius = new(3), BorderBrush = B.Line, BorderThickness = new(1), Padding = new(6, 0, 6, 0), Margin = new(0, 0, 4, 0), VerticalAlignment = VerticalAlignment.Center };
        var field = Rows.Field(B, input, Icons.Search, new Grid { Children = { clear, keys } }, 30, B.Glass, B.Line);
        // Como los campos de Windows 11: la línea de abajo, más marcada.
        var under = new Microsoft.UI.Xaml.Shapes.Rectangle { Height = 1, Fill = B.Field, Margin = new(3, 0, 3, 0), VerticalAlignment = VerticalAlignment.Bottom, IsHitTestVisible = false };
        list.Padding = new(6);
        drop = new Border { Child = list, Background = Controls.Float, BorderBrush = S.Line, BorderThickness = new(1), CornerRadius = new(8) };
        Rove.Attach(list, Orientation.Vertical);
        popup.Child = drop;
        Content = new Grid { Children = { field, under, popup } };
        popup.VerticalOffset = 34;

        input.TextChanged += (_, _) => { ShowKeys(); wait.Stop(); wait.Start(); if (!popup.IsOpen && input.FocusState != FocusState.Unfocused) DropDown(); };
        wait.Tick += (_, _) => { wait.Stop(); hub.Run(DrawAsync); };
        // Se despliega al tocarlo, al escribir y con Ctrl + F. Con solo recibir el foco no: WinUI se lo da a veces por su cuenta.
        field.AddHandler(PointerPressedEvent, new PointerEventHandler((_, _) => DropDown()), handledEventsToo: true);
        input.PreviewKeyDown += OnKey;
        list.PreviewKeyDown += (_, e) =>
        {
            if (e.Key == VirtualKey.Escape || e.Key == VirtualKey.Up && list.Children.OfType<Btn>().FirstOrDefault(b => b.IsTabStop || b.On) is { } first && first.FocusState != FocusState.Unfocused && first == list.Children.OfType<Btn>().First())
            {
                e.Handled = true;
                input.Focus(FocusState.Programmatic);
                if (e.Key == VirtualKey.Escape) popup.IsOpen = false;
            }
        };
        LostFocus += (_, _) => hub.Later(() => { if (!Holds()) popup.IsOpen = false; });
        list.LostFocus += (_, _) => hub.Later(() => { if (!Holds()) popup.IsOpen = false; });
        ShowKeys();
    }

    private bool Holds()
    {
        if (XamlRoot == null || FocusManager.GetFocusedElement(XamlRoot) is not DependencyObject f) return false;
        for (var x = f; x != null; x = Microsoft.UI.Xaml.Media.VisualTreeHelper.GetParent(x)) if (x == this || x == drop) return true;
        return false;
    }

    private void ShowKeys()
    {
        var any = input.Text.Length > 0;
        (clear.Visibility, keys.Visibility) = (any ? Visibility.Visible : Visibility.Collapsed, any ? Visibility.Collapsed : Visibility.Visible);
    }

    public void Open()
    {
        input.Focus(FocusState.Programmatic);
        input.SelectAll();
        DropDown();
    }

    /// <summary>Pone un texto y muestra lo encontrado: el recorrido automático.</summary>
    public async Task ShowAsync(string text) { input.Text = text; Open(); await DrawAsync(); }
    public void Close() { popup.IsOpen = false; input.Text = ""; hub.Window.Frame.Page?.TakeFocus(); }

    private void DropDown()
    {
        drop.Width = ActualWidth;
        drop.RequestedTheme = ActualTheme;
        popup.IsOpen = true;
        hub.Run(DrawAsync);
    }

    private void OnKey(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key == VirtualKey.Down && !popup.IsOpen) { e.Handled = true; DropDown(); }
        else if (e.Key == VirtualKey.Down && list.Children.OfType<Btn>().FirstOrDefault() is { } first) { e.Handled = true; first.IsTabStop = true; first.Focus(FocusState.Keyboard); }
        else if (e.Key == VirtualKey.Enter && input.Text.Trim().Length > 0) { e.Handled = true; All(); }
        else if (e.Key == VirtualKey.Escape) { e.Handled = true; if (popup.IsOpen) popup.IsOpen = false; else hub.Window.Frame.Page?.TakeFocus(); }
    }

    private void All()
    {
        var text = input.Text.Trim();
        hub.Settings.RememberSearch(text, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
        if (Pages.Has("buscar")) { popup.IsOpen = false; hub.Go("buscar", query: text); } else if (list.Children.OfType<Btn>().FirstOrDefault(b => b.Role == Role.Row) is { } first) first.Press();
    }

    private async Task DrawAsync()
    {
        var (mine, text) = (++asked, input.Text.Trim());
        if (text.Length == 0)
        {
            list.Children.Clear();
            var recent = hub.Settings.RecentSearches.Value;
            if (recent.Count == 0) { list.Children.Add(Label(Tx.search_no_recent)); return; }
            var wipe = Controls.Link(S, Tx.search_clear, () => { hub.Settings.RecentSearches.Value = []; hub.Snack.Say(Tx.recent_cleared, () => hub.Settings.RecentSearches.Value = recent); hub.Run(DrawAsync); }, size: 12);
            (wipe.Alone, wipe.MinHeight, wipe.Margin) = (true, 20, new(0, 3, 8, 0));
            var head = new Grid { ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { Label(Tx.search_recent), wipe.At(column: 1) } };
            list.Children.Add(head);
            foreach (var r in recent.Take(5)) list.Children.Add(Item(new Glyph(Icons.Clock, S.Ink, 15) { Margin = new(6, 0, 7, 0) }, r.Text, "", "", () => { input.Text = r.Text; input.SelectionStart = r.Text.Length; input.Focus(FocusState.Programmatic); }));
            return;
        }
        var db = await hub.App.Library;
        var (artists, albums, songs) = await db.ReadAsync(s =>
        {
            var found = s.Tracks.Search(text).Take(40).Select(t => t.Id).ToList();
            var rows = s.Tracks.Songs(found).ToDictionary(r => r.Id);
            return (s.Artists.Search(text), s.Albums.Search(text), found.Where(rows.ContainsKey).Select(id => rows[id]).ToList());
        });
        if (mine != asked) return;   // mientras tanto se escribió otra cosa
        list.Children.Clear();
        void Remember() { hub.Settings.RememberSearch(text, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()); popup.IsOpen = false; }
        if (Pages.Has("artista") && artists.Count > 0)
        {
            list.Children.Add(Label(Tx.lib_artistas));
            foreach (var a in artists.Take(2)) list.Children.Add(Item(Cover(a.UserPath ?? a.UserAlbumArt ?? a.WebPath, 16), a.Name, Tx.albums_n(a.Albums), "", () => { Remember(); hub.Go("artista", a.Id); }));
        }
        if (Pages.Has("album") && albums.Count > 0)
        {
            list.Children.Add(Label(Tx.lib_albumes));
            foreach (var a in albums.Take(3)) list.Children.Add(Item(Cover(a.ArtPath, 4), a.Title, $"{a.Artist}{(a.Year > 0 ? " · " + a.Year : "")}", Quality.Of(a.Rate, a.Bits, a.Dsd, a.Formats, a.Kbps)?.Detail ?? "", () => { Remember(); hub.Go("album", a.Id); }));
        }
        if (songs.Count > 0)
        {
            list.Children.Add(Label(Tx.lib_canciones));
            foreach (var (i, s) in songs.Take(4).Index())
                list.Children.Add(Item(Cover(s.ArtPath, 4), s.Title, $"{s.Artist} · {s.Album}", Fmt.Time(s.DurationMs / 1000.0), () => { Remember(); hub.Do.PlaySongs(songs, i, new(Tx.tab_search)); }));
        }
        if (list.Children.Count == 0)
        {
            list.Children.Add(new StackPanel { Padding = new(8, 10, 8, 10), Spacing = 3, Children = { Controls.Text(Tx.search_none(text), 13.5, 700, S.Ink, TextWrapping.Wrap), Controls.Text(Tx.search_none_body, 13, 500, S.Muted, TextWrapping.Wrap, 18) } });
            return;
        }
        if (Pages.Has("buscar"))
        {
            var words = new Grid { ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { Controls.Text(Tx.ui_find_all, 13, 700, S.Ink), Controls.Text(Tx.key_enter, 11, 600, S.Muted).At(column: 1) } };
            list.Children.Add(Rows.Wide(new Btn(words, Tx.ui_find_all, All) { Height = Metrics.H(34), Padding = new(8, 0, 8, 0), Margin = new(0, 5, 0, 0) }, S));
        }
        Rove.Settle(list);
    }

    private static TextBlock Label(string text) { var t = Controls.Text(text, 12, 700, S.Muted, line: 16); t.Margin = new(8, 6, 8, 3); return t; }
    private static CoverView Cover(string? path, double radius) { var c = new CoverView(S, 32, radius); c.Show(path); return c; }

    private static Btn Item(FrameworkElement art, string title, string sub, string right, Action go)
    {
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(title, 13.5, 600, S.Ink, line: 18) } };
        if (sub.Length > 0) words.Children.Add(Controls.Text(sub, 12, 500, S.Muted, line: 15));
        var end = Controls.Text(right, 12, 500, S.Muted);
        end.VerticalAlignment = VerticalAlignment.Center;
        var row = new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { art, words.At(column: 1), end.At(column: 2) } };
        var b = Rows.Wide(new Btn(row, $"{title}. {sub}", go, Role.Row) { MinHeight = Metrics.H(40), Padding = new(8, 3, 8, 3) }, S);
        return b.Fill(Ambient.None, S.Press);
    }
}
