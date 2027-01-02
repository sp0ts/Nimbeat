using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Automation.Provider;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;
using Windows.Foundation;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>Un álbum, una playlist o un artista para <see cref="Tiles"/>.</summary>
/// <param name="Sub">La línea bajo el nombre.</param>
internal sealed record TileItem(long Id, string Title, string? Cover, string Sub)
{
    /// <summary>La segunda línea, y los puntos de sus fuentes si está en más de una.</summary>
    public string Meta { get; init; } = "";
    public string? Sources { get; init; }
    public string Badge { get; init; } = "";
    public char Letter { get; init; }
    /// <summary>En Streaming: también está en una fuente propia.</summary>
    public bool AlsoMine { get; init; }
    public (int Songs, long Ms) Length { get; init; }
    /// <summary>Lo de cada columna cuando se ve en lista.</summary>
    public Func<string, string>? Cell { get; init; }
    /// <summary>De dónde salió, para quien abre, reproduce o arma el menú.</summary>
    public object? Data { get; init; }
}

internal sealed record TilesSpec(string Name, Action<TileItem> Open)
{
    public Action<TileItem>? Play { get; init; }
    public Func<TileItem, IReadOnlyList<MenuEntry?>>? Menu { get; init; }
    /// <summary>Las canciones de lo elegido. Sin esto no se elige.</summary>
    public Func<IReadOnlyList<TileItem>, Task<IReadOnlyList<SongRow>>>? Songs { get; init; }
    public Func<Origin> From { get; init; } = () => Origin.Library;
    /// <summary>Tocar el artista de una fila de la lista.</summary>
    public Action<TileItem>? Artist { get; init; }
    public bool Round { get; init; }
    /// <summary>En lista: sus columnas, el título de la primera y el orden.</summary>
    public string[] Columns { get; init; } = [];
    public string ListTitle { get; init; } = "";
    public Func<Sort>? Sort { get; init; }
    public Action<string>? SortBy { get; init; }
    public Func<string, bool> Sortable { get; init; } = _ => true;
}

/// <summary>
/// Álbumes, playlists o artistas en cuadrícula (<c>.tiles</c>) o en lista (<c>albumTable</c>), con las mismas reglas de selección, teclado y menú. Solo existen los que se ven.
/// Tocar uno lo abre; con Ctrl o Mayús, se elige.
/// </summary>
internal sealed partial class Tiles : UserControl, IPicked, IRemembers
{
    private static readonly Scheme S = Ambient.App;
    private readonly Hub hub;
    private readonly TilesSpec spec;
    private readonly bool asList;
    private readonly ItemsRepeater repeater;
    private readonly TilesLayout? grid;
    private readonly RowsLayout? rows;
    private readonly HashSet<Tile> live = [];
    private readonly ListSelection chosen = new();
    private readonly List<TableHeader> headers = [];
    private IReadOnlyList<TileItem> items = [];
    private ScrollViewer? scroller;
    private int active;
    private double width;

    public Tiles(Hub hub, TilesSpec spec, bool asList)
    {
        (this.hub, this.spec, this.asList) = (hub, spec, asList);
        var dense = hub.Settings.CompactRows.Value;
        if (asList) rows = new(); else grid = dense ? new(136, 14, 16, Words) : new(172, 18, 22, Words);
        repeater = new ItemsRepeater { Layout = asList ? rows : grid, ItemTemplate = new Factory(this), VerticalCacheLength = 0.5, Margin = asList ? new(12, 0, 12, 0) : new(0) };
        repeater.ElementPrepared += (_, e) => { var t = (Tile)e.Element; t.Show(items[e.Index], e.Index); live.Add(t); t.Paint(chosen.Has(e.Index), e.Index == active); };
        repeater.ElementClearing += (_, e) => live.Remove((Tile)e.Element);
        Content = repeater;
        IsTabStop = false;
        chosen.Changed += () => { hub.Picked = this; Paint(); };
        KeyDown += OnKey;
        CharacterReceived += OnLetter;
        SizeChanged += (_, e) => { if (asList && Math.Abs(e.NewSize.Width - width) > 0.5) { width = e.NewSize.Width; Fit(); } };
        Loaded += (_, _) =>
        {
            Ambient.Changed += Refresh; hub.Library.SourcesChanged += Refresh;
            if (spec.Songs != null) hub.List = this;
            for (DependencyObject? x = VisualTreeHelper.GetParent(this); x != null; x = VisualTreeHelper.GetParent(x)) if (x is ScrollViewer v) { scroller = v; break; }
        };
        Unloaded += (_, _) =>
        {
            Ambient.Changed -= Refresh; hub.Library.SourcesChanged -= Refresh;
            if (ReferenceEquals(hub.List, this)) hub.List = null;
            if (ReferenceEquals(hub.Picked, this)) hub.Picked = null;
        };
    }

    /// <summary>El alto del texto bajo una portada: el nombre y dos líneas.</summary>
    internal static double Words => Metrics.H(7 + 18 + 17 + 17);
    public TableColumns.Fit Shape { get; private set; } = new([], [], []);
    public IReadOnlyList<TileItem> Items => items;
    internal TilesSpec Spec => spec;
    internal Hub Hub => hub;
    internal bool AsList => asList;
    internal double RowHeight => Metrics.H(hub.Settings.CompactRows.Value ? 34 : 48);
    internal double CoverSize => hub.Settings.CompactRows.Value ? 26 : 38;
    private int Across => grid?.Columns ?? 1;

    public void Show(IReadOnlyList<TileItem> list)
    {
        var focused = live.FirstOrDefault(t => t.HasFocus)?.Index;
        items = list;
        active = Math.Clamp(active, 0, Math.Max(0, items.Count - 1));
        chosen.Follow([.. items.Select(i => i.Id)]);
        rows?.Set([.. Enumerable.Repeat(RowHeight, items.Count)]);
        repeater.ItemsSource = Enumerable.Repeat("", items.Count).ToList();   // los datos se piden por posición: aquí solo importa cuántos son
        foreach (var h in headers) h.Draw();
        if (focused is { } f && items.Count > 0) hub.Later(() => Focus(Math.Min(f, items.Count - 1), FocusState.Programmatic));
    }

    private void Refresh() { foreach (var t in live) t.Show(items[t.Index], t.Index); }
    private void Paint() { foreach (var t in live) t.Paint(chosen.Has(t.Index), t.Index == active); }

    /// <summary>El encabezado, cuando se ve en lista. Va fuera de lo que se desplaza.</summary>
    public TableHeader Header()
    {
        var h = new TableHeader(new() { Shape = () => Shape, FirstName = Tx.col_cover, Title = spec.ListTitle, NameOf = SongTable.TitleOf, Sort = spec.Sort, SortBy = spec.SortBy, Sortable = spec.Sortable }, Ambient.Band, lines: true);
        headers.Add(h);
        return h;
    }

    private void Fit()
    {
        if (width <= 0) return;
        Shape = TableColumns.Arrange(TableColumns.Albums, spec.Columns, width - 24, CoverSize, 28);
        foreach (var h in headers) h.Draw();
        foreach (var t in live) { t.Arrange(Shape); t.Show(items[t.Index], t.Index); }
    }

    // ------------------------------------------------------------- tocar, elegir y el menú

    internal void Select(int i, bool ctrl, bool shift) { if (spec.Songs == null) return; SetActive(i); chosen.Click(i, ctrl, shift); }

    internal void OpenMenu(int i, FrameworkElement by, Point? at)
    {
        if (spec.Menu == null) return;
        if (chosen.Has(i) && chosen.Count > 1)
        {
            hub.Run(async () =>
            {
                var songs = await SongsAsync();
                Menus.ShowAt(by, at, hub.Do.SongMenu(songs, () => hub.Do.PlaySongs(songs, 0, spec.From())));
            });
            return;
        }
        Menus.ShowAt(by, at, spec.Menu(items[i]));
    }

    private void SetActive(int i)
    {
        active = i;
        foreach (var t in live) t.SetActive(t.Index == i);
    }

    private void OnKey(object sender, KeyRoutedEventArgs e)
    {
        if (live.FirstOrDefault(t => t.HasFocus) is not { } tile || items.Count == 0 || Keys.Alt) return;
        var i = tile.Index;
        if (Keys.Ctrl) { if (e.Key == VirtualKey.Space) { e.Handled = true; Select(i, ctrl: true, shift: false); } return; }
        if (e.Key == VirtualKey.Enter && tile.FocusState != FocusState.Unfocused) { e.Handled = true; spec.Open(items[i]); return; }
        if (e.Key == VirtualKey.Escape && chosen.Count > 0) { e.Handled = true; chosen.Clear(); return; }
        var page = Across * Math.Max(1, (int)((scroller?.ViewportHeight ?? 300) / (grid?.Height ?? RowHeight)));
        int? to = e.Key switch
        {
            VirtualKey.Down => i + Across, VirtualKey.Up => i - Across, VirtualKey.Home => 0, VirtualKey.End => items.Count - 1, VirtualKey.PageDown => Math.Min(items.Count - 1, i + page), VirtualKey.PageUp => Math.Max(0, i - page),
            VirtualKey.Right when !asList => i + 1, VirtualKey.Left when !asList => i - 1, _ => null,
        };
        if (to is not { } n) return;
        e.Handled = true;
        // Hacia abajo desde una fila que no es la última, a la portada más cercana de la fila incompleta.
        if (e.Key == VirtualKey.Down && n >= items.Count && i / Across < (items.Count - 1) / Across) n = items.Count - 1;
        if (n < 0 || n >= items.Count || n == i) return;
        if (Keys.Shift && spec.Songs != null) { if (chosen.Anchor == null) chosen.Click(i); chosen.Click(n, shift: true); }
        Focus(n, FocusState.Keyboard);
    }

    private void OnLetter(UIElement sender, CharacterReceivedRoutedEventArgs e)
    {
        if (!char.IsLetterOrDigit(e.Character) || Keys.Ctrl || Keys.Alt) return;
        var want = Listing.Initial(e.Character.ToString());
        for (var n = 1; n <= items.Count; n++)
        {
            var i = (active + n) % items.Count;
            if (items[i].Letter != want) continue;
            e.Handled = true;
            Focus(i, FocusState.Keyboard, center: true);
            return;
        }
    }

    public void Focus(int i, FocusState how, bool center = false)
    {
        if (i < 0 || i >= items.Count) return;
        SetActive(i);
        Reveal(i, center);
        repeater.UpdateLayout();
        if (live.FirstOrDefault(t => t.Index == i) is { } there) there.Focus(how); else hub.Later(() => live.FirstOrDefault(t => t.Index == i)?.Focus(how));
    }

    private void Reveal(int i, bool center)
    {
        if (scroller?.Content is not UIElement content) return;
        var start = repeater.TransformToVisual(content).TransformPoint(new()).Y;
        var (top, height) = (start + (grid?.Top(i) ?? rows!.Top(i)), grid?.Height ?? RowHeight);
        var (y, view) = (scroller.VerticalOffset, scroller.ViewportHeight);
        double? to = center ? top - view / 2 + height / 2 : top < y ? top - 10 : top + height > y + view ? top + height - view + 10 : null;
        if (to is { } t) scroller.ChangeView(null, Math.Max(0, t), null, disableAnimation: true);
    }

    // ------------------------------------------------------------- lo elegido

    public int Count => chosen.Count;
    public bool Albums => true;
    public (int Songs, long Ms) Length => (chosen.Chosen.Sum(i => items[i].Length.Songs), chosen.Chosen.Sum(i => items[i].Length.Ms));
    public Origin From => spec.From();
    public async Task<IReadOnlyList<SongRow>> SongsAsync() => spec.Songs == null ? [] : await spec.Songs([.. chosen.Chosen.Select(i => items[i])]);
    public void Clear() => chosen.Clear();
    public void All() { if (spec.Songs != null) chosen.All(); }
    /// <summary>Elige esas posiciones: el recorrido automático.</summary>
    public void Choose(params ReadOnlySpan<int> these) { foreach (var (n, i) in these.ToArray().Index()) chosen.Click(i, ctrl: n > 0); }

    public void ShowMenu(int i) { if (live.FirstOrDefault(t => t.Index == i) is { } t) OpenMenu(i, t, new(t.ActualWidth / 2, t.ActualHeight / 2)); }

    public object Save() => (active, chosen.Save(), live.Any(t => t.HasFocus));
    public void Restore(object saved)
    {
        var (at, picked, focused) = ((int, (int[], int?), bool))saved;
        if (items.Count == 0) return;
        chosen.Restore(picked);
        SetActive(Math.Min(at, items.Count - 1));
        if (focused) Focus(active, FocusState.Programmatic);
    }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(Tiles owner) : FrameworkElementAutomationPeer(owner), ISelectionProvider
    {
        protected override object? GetPatternCore(PatternInterface pattern) => pattern == PatternInterface.Selection ? this : base.GetPatternCore(pattern);
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.List;
        protected override string GetNameCore() => owner.spec.Name;
        public bool CanSelectMultiple => owner.spec.Songs != null;
        public bool IsSelectionRequired => false;
        public IRawElementProviderSimple[] GetSelection() => [.. owner.live.Where(t => owner.chosen.Has(t.Index)).Select(t => CreatePeerForElement(t)).Where(p => p != null).Select(ProviderFromPeer)];
    }

    private sealed partial class Factory(Tiles owner) : IElementFactory
    {
        private readonly Stack<UIElement> free = new();
        public UIElement GetElement(ElementFactoryGetArgs args) => free.TryPop(out var e) ? e : new Tile(owner);
        public void RecycleElement(ElementFactoryRecycleArgs args) => free.Push(args.Element);
    }
}

/// <summary>Una portada de <see cref="Tiles"/>, o su fila cuando se ve en lista. Se usa para muchos.</summary>
internal sealed partial class Tile : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private static readonly SolidColorBrush White = new(Microsoft.UI.Colors.White), Black = new(Ambient.Rgb(0x1B1418)), Soft = new(Ambient.Rgb(0xF0E9EC)), Shade = new(Ambient.Rgb(0x140E12, .72)), Veil = new(Ambient.Rgb(0x140E12, .62));
    private readonly Tiles owner;
    private readonly CoverView cover;
    private readonly TextBlock name, sub = Controls.Text("", 12.5, 500, S.Muted, line: 17), meta = Controls.Text("", 12.5, 500, S.Muted, line: 17);
    private readonly Btn open;
    private readonly Btn? play, tick, more;
    private readonly Border? ring, back;
    private readonly Grid? seal;
    private readonly StackPanel dots = new() { Orientation = Orientation.Horizontal, Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
    private readonly Border also = new() { Background = Ambient.None, VerticalAlignment = VerticalAlignment.Center, Child = new Glyph(Icons.Library, S.Muted, 13), Visibility = Visibility.Collapsed };
    private readonly Cells? cells;
    private readonly Grid first = new(), last = new();
    private readonly Trail title = new();
    private readonly Dictionary<string, FrameworkElement> columns = [];
    private string shape = "";
    private TileItem? item;
    private bool over, chosen;

    public Tile(Tiles owner)
    {
        this.owner = owner;
        var spec = owner.Spec;
        IsTabStop = false;
        Controls.FocusRing(this, S.Ink);
        name = Controls.Text("", 13.5, 600, S.Ink, line: 18);
        open = new Btn(name, "", () => Act(() => spec.Open(item!)), Role.Link) { Underlined = name, IsTabStop = false, HorizontalAlignment = spec.Round ? HorizontalAlignment.Center : HorizontalAlignment.Left, FocusVisualMargin = new(-2) };
        Controls.Tip(also, Tx.also_mine);
        AutomationProperties.SetName(also, Tx.also_mine);

        if (owner.AsList)
        {
            var size = owner.CoverSize;
            cover = new CoverView(S, size, spec.Round ? size / 2 : 3);
            first.Children.Add(cover);
            if (spec.Play != null)
            {
                play = Controls.Icon(S, Icons.Play, "", () => spec.Play(item!), size, 13, ink: White);
                play.CornerRadius = new(3);
                first.Children.Add(play.Fill(Veil, Veil));
            }
            title.Children.Add(open);
            title.Children.Add(also);
            more = Controls.Icon(S, Icons.More, "", () => owner.OpenMenu(Index, more!, null), 28, 15, role: Role.Menu);
            (more.HorizontalAlignment, more.Visibility) = (HorizontalAlignment.Right, spec.Menu != null ? Visibility.Visible : Visibility.Collapsed);
            last.Children.Add(more);
            cells = new();
            back = new Border { Child = cells, CornerRadius = new(4), Background = Ambient.None };
            Content = back;
            FocusVisualMargin = new(1);
            DoubleTapped += (_, e) => { if (Mine(e)) spec.Open(item!); };
        }
        else
        {
            cover = new CoverView(S, 180, new CornerRadius(spec.Round ? 1000 : 6), stretches: true) { VerticalAlignment = VerticalAlignment.Stretch };
            var picture = new Grid { Background = Ambient.None, Children = { Controls.Shadow(spec.Round ? 1000 : 6, 10, 3, .16f), cover } };
            seal = new Grid();
            picture.Children.Add(seal);
            if (spec.Play != null)
            {
                play = Controls.Icon(S, Icons.Play, "", () => spec.Play(item!), 34, 18, ink: Black);
                (play.HorizontalAlignment, play.VerticalAlignment, play.Margin) = (HorizontalAlignment.Right, VerticalAlignment.Bottom, new(7));
                picture.Children.Add(play.Fill(White, Soft));
            }
            if (spec.Songs != null)
            {
                tick = Controls.Icon(S, Icons.Check, "", () => owner.Select(Index, true, false), 24, 14, ink: White, role: Role.Check);
                (tick.HorizontalAlignment, tick.VerticalAlignment, tick.Margin, tick.BorderBrush, tick.BorderThickness) = (HorizontalAlignment.Left, VerticalAlignment.Top, new(7), White, new(1));
                tick.Look = b => ((Glyph)b.Content).Brush = b.On ? Black : White;
                picture.Children.Add(tick.Fill(Shade, Shade, on: White));
            }
            ring = new Border { BorderBrush = S.Ink, BorderThickness = new(2), CornerRadius = new(spec.Round ? 1000 : 9), Margin = new(-4), IsHitTestVisible = false, Visibility = Visibility.Collapsed };
            picture.Children.Add(ring);
            picture.Tapped += (_, e) => { if (Mine(e)) Act(() => spec.Open(item!)); };
            open.Margin = new(0, 7, 0, 0);
            var second = Controls.Row(4, meta, dots, also);
            if (spec.Round) (sub.HorizontalAlignment, second.HorizontalAlignment) = (HorizontalAlignment.Center, HorizontalAlignment.Center);
            Content = new Grid { RowDefinitions = { new(), new() { Height = new(Tiles.Words) } }, Children = { picture, new StackPanel { Children = { open, sub, second } }.At(row: 1) } };
        }
        foreach (var b in new[] { play, tick, more }) if (b != null) { b.IsTabStop = false; b.Shown = 0; b.FocusVisualMargin = new(1); }

        PointerEntered += (_, _) => { over = true; Look(); };
        PointerExited += (_, _) => { over = false; Look(); };
        GotFocus += (_, _) => Look();
        LostFocus += (_, _) => Look();
        Tapped += (_, e) => { if (owner.AsList && Mine(e)) { e.Handled = true; owner.Select(Index, Keys.Ctrl, Keys.Shift); IsTabStop = true; Focus(FocusState.Pointer); } };
        ContextRequested += (_, e) => { if (spec.Menu == null) return; e.Handled = true; owner.OpenMenu(Index, this, e.TryGetPosition(this, out var p) ? p : null); };
    }

    public int Index { get; private set; }
    public bool HasFocus { get { for (var x = XamlRoot == null ? null : FocusManager.GetFocusedElement(XamlRoot) as DependencyObject; x != null; x = VisualTreeHelper.GetParent(x)) if (x == this) return true; return false; } }
    private bool Mine(RoutedEventArgs e) => e.OriginalSource is not DependencyObject d || !Rows.Inside<Btn>(d, this);

    // Con Ctrl o Mayús, tocar elige en vez de abrir.
    private void Act(Action plain) { if ((Keys.Ctrl || Keys.Shift) && owner.Spec.Songs != null) owner.Select(Index, Keys.Ctrl, Keys.Shift); else plain(); }

    public void Arrange(TableColumns.Fit fit)
    {
        if (cells == null) return;
        var now = string.Join(' ', fit.Shown.Select(c => c.Key));
        if (now != shape || cells.Children.Count == 0)
        {
            shape = now;
            cells.Children.Clear();
            cells.Children.Add(first);
            cells.Children.Add(title);
            foreach (var c in fit.Shown) { if (!columns.TryGetValue(c.Key, out var cell)) columns[c.Key] = cell = Make(c); cells.Children.Add(cell); }
            cells.Children.Add(last);
        }
        cells.Widths = fit.Widths;
    }

    private FrameworkElement Make(TableColumn c)
    {
        if (c.Key == "src") return new StackPanel { Orientation = Orientation.Horizontal, Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
        var t = Controls.Text("", 13, 500, S.Muted);
        t.VerticalAlignment = VerticalAlignment.Center;
        if (c.Key == "artist" && owner.Spec.Artist is { } go)
        {
            var b = new Btn(t, "", () => go(item!), Role.Link) { Underlined = t, HorizontalAlignment = HorizontalAlignment.Left, IsTabStop = false, FocusVisualMargin = new(-2) };
            b.Look = x => t.Foreground = x.Over ? S.Ink : S.Muted;
            return b;
        }
        if (c.Right) t.HorizontalAlignment = HorizontalAlignment.Right;
        return t;
    }

    public void Show(TileItem t, int index)
    {
        (item, Index) = (t, index);
        name.Text = t.Title;
        cover.Show(t.Cover);
        AutomationProperties.SetName(open, t.Title);
        AutomationProperties.SetName(this, $"{t.Title}, {t.Sub}{(t.Meta.Length > 0 ? ", " + t.Meta : "")}");
        AutomationProperties.SetPositionInSet(this, index + 1);
        AutomationProperties.SetSizeOfSet(this, owner.Items.Count);
        if (play != null) Controls.Name(play, Tx.play_x(t.Title));
        if (tick != null) Controls.Name(tick, Tx.select_x(t.Title));
        if (more != null) Controls.Name(more, Tx.more_x(t.Title));
        also.Visibility = t.AlsoMine ? Visibility.Visible : Visibility.Collapsed;
        if (owner.AsList)
        {
            Arrange(owner.Shape);
            foreach (var (key, cell) in columns)
            {
                if (key == "src") { SongLine.Dots((StackPanel)cell, owner.Hub, t.Sources); continue; }
                var text = t.Cell?.Invoke(key) ?? "";
                if (cell is Btn b) { ((TextBlock)b.Content).Text = text; AutomationProperties.SetName(b, text); } else ((TextBlock)cell).Text = text;
            }
            return;
        }
        sub.Text = t.Sub;
        var many = Listing.Ids(t.Sources).Length > 1;
        meta.Text = t.Meta + (many && t.Meta.Length > 0 ? " ·" : "");
        dots.Children.Clear();
        if (many) SongLine.Dots(dots, owner.Hub, t.Sources);
        seal!.Children.Clear();
        if (t.Badge.Length > 0) seal.Children.Add(Controls.Seal(t.Badge));
    }

    public void Paint(bool chosen, bool active)
    {
        if (this.chosen != chosen) { this.chosen = chosen; (FrameworkElementAutomationPeer.FromElement(this) as Peer)?.Say(chosen); }
        if (ring != null) ring.Visibility = chosen ? Visibility.Visible : Visibility.Collapsed;
        if (tick != null) tick.On = chosen;
        SetActive(active);
        Look();
    }

    public void SetActive(bool on)
    {
        IsTabStop = on;
        foreach (var b in new[] { play, tick, more }) if (b != null) b.IsTabStop = on;
    }

    private void Look()
    {
        var show = over || HasFocus;
        if (back != null) back.Background = chosen ? S.Press : show ? S.Chip : Ambient.None;
        if (play != null) play.Shown = over || play.FocusState != FocusState.Unfocused ? 1 : 0;
        if (more != null) more.Shown = show ? 1 : 0;
        if (tick != null) tick.Shown = show || chosen ? 1 : 0;
    }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(Tile owner) : FrameworkElementAutomationPeer(owner), ISelectionItemProvider, IInvokeProvider
    {
        protected override object? GetPatternCore(PatternInterface pattern) => pattern is PatternInterface.SelectionItem or PatternInterface.Invoke ? this : base.GetPatternCore(pattern);
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.ListItem;
        protected override bool IsKeyboardFocusableCore() => true;
        public void Invoke() => owner.owner.Spec.Open(owner.item!);
        public bool IsSelected => owner.chosen;
        public IRawElementProviderSimple SelectionContainer => ProviderFromPeer(CreatePeerForElement(owner.owner));
        public void Select() => owner.owner.Select(owner.Index, false, false);
        public void AddToSelection() { if (!owner.chosen) owner.owner.Select(owner.Index, true, false); }
        public void RemoveFromSelection() { if (owner.chosen) owner.owner.Select(owner.Index, true, false); }
        public void Say(bool on) => RaisePropertyChangedEvent(SelectionItemPatternIdentifiers.IsSelectedProperty, !on, on);
    }
}
