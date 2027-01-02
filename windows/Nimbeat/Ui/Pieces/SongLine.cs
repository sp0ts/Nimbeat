using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Automation.Provider;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Una fila de <see cref="SongTable"/>. Se usa para muchas canciones: <see cref="Show"/> cambia sus datos.</summary>
internal sealed partial class SongLine : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly SongTable table;
    private readonly Border back = new() { CornerRadius = new(4), Background = Ambient.None };
    private readonly Cells cells = new();
    private readonly Grid first = new();
    private readonly Trail title = new();
    private readonly Grid last = new() { ColumnDefinitions = { Controls.Star(), Controls.Auto(), Controls.Auto(), Controls.Auto() } };
    private readonly TextBlock name = Controls.Text("", 13.5, 600, S.Ink);
    private readonly TextBlock number = Controls.Text("", 13.5, 500, S.Muted);
    private readonly Glyph wave = new(Icons.Wave, S.Good, 15) { Visibility = Visibility.Collapsed };
    private readonly CoverView? cover;
    private readonly Btn play, like, more;
    private readonly Dictionary<string, FrameworkElement> columns = [];
    private readonly bool numbered, dense;
    private string shape = "";
    private SongRow? song;
    public SongRow? Song => song;
    private bool over, chosen, pressed, carrying;
    private Windows.Foundation.Point from;

    public SongLine(SongTable table)
    {
        this.table = table;
        (numbered, dense) = (table.Spec.Kind == TableKind.Album, table.Dense);
        IsTabStop = false;
        Controls.FocusRing(this, S.Ink);
        FocusVisualMargin = new(1);
        back.Child = cells;
        Content = back;

        var size = dense ? 26.0 : 38;
        if (numbered)
        {
            (number.HorizontalAlignment, number.VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center);
            first.Children.Add(number);
            first.Children.Add(wave);
            play = Controls.Icon(S, Icons.Play, "", () => table.Activate(Index), 26, 13);
        }
        else
        {
            cover = new CoverView(S, size, 3);
            first.Children.Add(cover);
            play = Controls.Icon(S, Icons.Play, "", () => table.Activate(Index), size, 13, ink: White);
            play.CornerRadius = new(3);
            play.Fill(Shade, Shade);
        }
        first.Children.Add(play);
        title.Children.Add(name);
        name.VerticalAlignment = VerticalAlignment.Center;
        like = Controls.Icon(S, Icons.Heart, Tx.like, () => table.Hub.Do.Like(song!.Id), 28, 16, role: Role.Toggle);
        like.Fill(Ambient.None, S.Press);
        more = Controls.Icon(S, Icons.More, "", () => table.OpenMenu(Index, more!, null), 28, 15, role: Role.Menu);
        last.Children.Add(like.At(column: 1));
        last.Children.Add(more.At(column: 2));
        if (table.Spec.Move != null) last.Children.Add(Grip().At(column: 3));
        foreach (var b in new[] { play, like, more }) { b.IsTabStop = false; b.Shown = 0; b.FocusVisualMargin = new(1); }

        PointerEntered += (_, _) => { over = true; Look(); };
        PointerExited += (_, _) => { over = false; Look(); };
        GotFocus += (_, _) => Look();
        LostFocus += (_, _) => Look();
        Tapped += (_, e) => { if (Mine(e.OriginalSource)) { table.Select(Index, Keys.Ctrl, Keys.Shift); Focus(FocusState.Pointer); e.Handled = true; } };
        DoubleTapped += (_, e) => { if (Mine(e.OriginalSource)) { e.Handled = true; table.PlayFrom(Index); } };
        ContextRequested += (_, e) => { e.Handled = true; table.OpenMenu(Index, this, e.TryGetPosition(this, out var p) ? p : null); };
        PointerPressed += OnPressed;
        PointerMoved += OnMoved;
        PointerReleased += (_, e) => Leave(e, true);
        PointerCaptureLost += (_, e) => Leave(e, false);
    }

    private static readonly SolidColorBrush White = new(Microsoft.UI.Colors.White), Shade = new(Ambient.Rgb(0x140E12, .62));

    public int Index { get; private set; }
    /// <summary>El foco está en la fila o en uno de sus botones.</summary>
    public bool HasFocus { get { for (var x = XamlRoot == null ? null : FocusManager.GetFocusedElement(XamlRoot) as DependencyObject; x != null; x = VisualTreeHelper.GetParent(x)) if (x == this) return true; return false; } }
    private bool Mine(object source) => source is not DependencyObject d || !Rows.Inside<Btn>(d, this);

    // ------------------------------------------------------------- columnas

    /// <summary>Toma los anchos de la tabla y, si cambiaron las columnas, las vuelve a poner.</summary>
    public void Arrange(TableColumns.Fit fit)
    {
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
        if (c.Key == "artist" && Pages.Has("artista")) return CellLink(() => table.Hub.Do.GoArtist(song!));
        if (c.Key == "album" && Pages.Has("album")) return CellLink(() => table.Hub.Go("album", song!.AlbumId, table.Spec.Streaming ? "streaming" : ""));
        if (c.Key == "src") return new StackPanel { Orientation = Orientation.Horizontal, Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
        var t = Controls.Text("", 13, 500, S.Muted);
        t.VerticalAlignment = VerticalAlignment.Center;
        if (c.Key == "quality") return new Trail { Gap = 6, Flexible = t, Children = { t } };
        if (c.Right) t.HorizontalAlignment = HorizontalAlignment.Right;
        return t;
    }

    private static Btn CellLink(Action go)
    {
        var t = Controls.Text("", 13, 500, S.Muted);
        var b = new Btn(t, "", go, Role.Link) { Underlined = t, HorizontalAlignment = HorizontalAlignment.Left, IsTabStop = false, FocusVisualMargin = new(-2), MaxWidth = 2000 };
        b.Look = x => t.Foreground = x.Over ? S.Ink : S.Muted;
        return b;
    }

    // ------------------------------------------------------------- datos

    public void Show(SongRow s, int index)
    {
        (song, Index) = (s, index);
        var q = Quality.Of(s.Rate, s.Bits, s.Dsd, s.Formats, s.Kbps);
        name.Text = s.Title;
        number.Text = Fmt.Number(s.Number);
        cover?.Show(s.ArtPath);
        while (title.Children.Count > 1) title.Children.RemoveAt(1);
        if (s.Mqa && !table.Spec.Streaming) title.Children.Add(Controls.Mqa(S));
        if (table.Spec.Streaming && !s.TidalOnly) title.Children.Add(Mark(Icons.Library, Tx.also_mine));
        foreach (var (key, cell) in columns)
        {
            switch (key)
            {
                case "artist": Say(cell, s.Artist); break;
                case "album": Say(cell, s.Album); break;
                case "year": Say(cell, s.Year > 0 ? s.Year.ToString() : "–"); break;
                case "genre": Say(cell, s.Genre.Length > 0 ? s.Genre : "–"); break;
                case "added": Say(cell, Listing.Ago(s.AddedAt)); break;
                case "played": Say(cell, table.PlayedAt(s.Id) is { } at ? Listing.Ago(at) : "–"); break;
                case "when": Say(cell, table.Spec.When?.Invoke(index) ?? ""); break;
                case "time": Say(cell, Fmt.Time(s.DurationMs / 1000.0)); break;
                case "src": Dots((StackPanel)cell, table.Hub, s.Sources); break;
            }
        }
        ShowQuality(s, q);
        Controls.Name(more, Tx.more_x(s.Title));
        AutomationProperties.SetName(this, $"{s.Title}, {s.Artist}, {s.Album}, {Fmt.Time(s.DurationMs / 1000.0)}");
        AutomationProperties.SetPositionInSet(this, index + 1);
        AutomationProperties.SetSizeOfSet(this, table.Songs.Count);
        Refresh();
    }

    // La marca de descargada va antes. En un álbum, la pista que no está en la calidad usual se nota.
    private void ShowQuality(SongRow s, Quality? q)
    {
        if (!columns.TryGetValue("quality", out var cell)) return;
        var trail = (Trail)cell;
        var text = (TextBlock)trail.Flexible!;
        var odd = table.Spec.UsualQuality is { } usual && q != null && q.Label != usual;
        (text.Text, text.Foreground, text.FontFamily, text.FontWeight) = (q?.Label ?? "–", odd ? S.Warn : S.Muted, Ambient.Font(odd ? 700 : 500), Ambient.Weight(odd ? 700 : 500));
        trail.Children.Clear();
        if (s.Offline) trail.Children.Add(Mark(Icons.Download, Tx.downloaded, S.Good));
        trail.Children.Add(text);
    }

    private static Border Mark(IconData icon, string what, Brush? ink = null)
    {
        var b = new Border { Child = new Glyph(icon, ink ?? S.Muted, 13), Background = Ambient.None, VerticalAlignment = VerticalAlignment.Center };
        Controls.Tip(b, what);
        AutomationProperties.SetName(b, what);
        return b;
    }

    private static void Say(FrameworkElement cell, string text)
    {
        if (cell is Btn b) { ((TextBlock)b.Content).Text = text; AutomationProperties.SetName(b, text); } else ((TextBlock)cell).Text = text;
    }

    /// <summary>Un punto por cada fuente donde está (<c>srcDots</c>).</summary>
    public static void Dots(StackPanel box, Hub hub, string? sources)
    {
        box.Children.Clear();
        var names = new List<string>();
        foreach (var id in Listing.Ids(sources))
        {
            if (hub.Library.Source(id) is not { } s) continue;
            names.Add(LibraryData.NameOf(s));
            box.Children.Add(new Microsoft.UI.Xaml.Shapes.Ellipse { Width = 8, Height = 8, Fill = new SolidColorBrush(LibraryData.ColorOf(s)), VerticalAlignment = VerticalAlignment.Center });
        }
        AutomationProperties.SetName(box, Tx.in_sources(string.Join(", ", names)));
        box.Background = Ambient.None;
        Controls.Tip(box, string.Join(" · ", names));
    }

    // ------------------------------------------------------------- estado

    /// <summary>Lo que cambia sin cambiar de canción: si suena y si tiene Me gusta.</summary>
    public void Refresh()
    {
        if (song == null) return;
        var (now, playing) = (table.Hub.Player.Current?.TrackId == song.Id, table.Hub.Player.Playing);
        name.Foreground = now ? S.Good : S.Ink;
        wave.Visibility = now ? Visibility.Visible : Visibility.Collapsed;
        number.Opacity = now ? 0 : number.Opacity;
        Controls.Change(play, now && playing ? Icons.Pause : Icons.Play, now && playing ? Tx.pause : Tx.play_x(song.Title));
        var liked = table.Hub.Library.Liked.Contains(song.Id);
        like.On = liked;
        Controls.Change(like, liked ? Icons.HeartFilled : Icons.Heart, liked ? Tx.unlike : Tx.like);
        Look();
    }

    public void Paint(bool chosen, bool active)
    {
        if (this.chosen != chosen)
        {
            this.chosen = chosen;
            (FrameworkElementAutomationPeer.FromElement(this) as Peer)?.Say(chosen);
        }
        SetActive(active);
        Look();
    }

    /// <summary>Solo una fila, con sus botones, está en el recorrido de Tab.</summary>
    public void SetActive(bool on)
    {
        IsTabStop = on;
        foreach (var b in new[] { play, like, more }.Concat(columns.Values.OfType<Btn>())) b.IsTabStop = on;
    }

    private void Look()
    {
        var focus = HasFocus;
        back.Background = chosen ? S.Press : over || focus ? S.Chip : Ambient.None;
        var show = over || focus;
        play.Shown = over || play.FocusState != FocusState.Unfocused ? 1 : 0;
        more.Shown = show ? 1 : 0;
        like.Shown = show || like.On ? 1 : 0;
        number.Opacity = over || wave.Visibility == Visibility.Visible ? 0 : 1;
        wave.Opacity = over ? 0 : 1;
    }

    // ------------------------------------------------------------- arrastrar

    private Handle Grip()
    {
        var grip = new Handle(InputSystemCursorShape.SizeNorthSouth) { Width = 24, Height = 28, Children = { new Glyph(Icons.Drag, S.Muted, 15) } };
        Controls.Tip(grip, Tx.drag_tip);
        grip.PointerPressed += (_, e) => { if (grip.CapturePointer(e.Pointer)) { e.Handled = true; table.StartMove(Index, e); } };
        grip.PointerMoved += (_, e) => table.Moving(e);
        grip.PointerReleased += (_, e) => { table.EndMove(false); grip.ReleasePointerCapture(e.Pointer); };
        grip.PointerCaptureLost += (_, _) => table.EndMove(true);
        return grip;
    }

    /// <summary>Corre la fila mientras se arrastra otra, o la que se arrastra.</summary>
    public void Slide(float by, bool held)
    {
        TranslationTransition = !held && by != 0 && Motion.On ? new Vector3Transition { Duration = TimeSpan.FromMilliseconds(150) } : null;
        Translation = new(0, by, held ? 32 : 0);
        Canvas.SetZIndex(this, held ? 1 : 0);
        if (held) back.Background = S.Sheet; else Look();
    }

    private void OnPressed(object sender, PointerRoutedEventArgs e)
    {
        var p = e.GetCurrentPoint(null);
        if (e.Pointer.PointerDeviceType != PointerDeviceType.Mouse || !p.Properties.IsLeftButtonPressed || !Mine(e.OriginalSource)) return;
        (pressed, from) = (true, p.Position);
    }

    private void OnMoved(object sender, PointerRoutedEventArgs e)
    {
        if (!pressed) return;
        var p = e.GetCurrentPoint(null).Position;
        if (!carrying)
        {
            if (Math.Abs(p.X - from.X) + Math.Abs(p.Y - from.Y) < 8) return;
            if (!CapturePointer(e.Pointer)) { pressed = false; return; }
            carrying = true;
            table.Hub.Window.Frame.Carry(table.Carried(Index));
        }
        table.Hub.Window.Frame.CarryTo(p);
    }

    private void Leave(PointerRoutedEventArgs e, bool released)
    {
        pressed = false;
        if (!carrying) return;
        carrying = false;
        table.Hub.Window.Frame.EndCarry(released);
        ReleasePointerCapture(e.Pointer);
    }

    // ------------------------------------------------------------- lector de pantalla

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(SongLine owner) : FrameworkElementAutomationPeer(owner), ISelectionItemProvider, IInvokeProvider
    {
        protected override object? GetPatternCore(PatternInterface pattern) => pattern is PatternInterface.SelectionItem or PatternInterface.Invoke ? this : base.GetPatternCore(pattern);
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.ListItem;
        protected override bool IsKeyboardFocusableCore() => true;
        public void Invoke() => owner.table.PlayFrom(owner.Index);
        public bool IsSelected => owner.chosen;
        public IRawElementProviderSimple SelectionContainer => ProviderFromPeer(CreatePeerForElement(owner.table));
        public void Select() => owner.table.Select(owner.Index, false, false);
        public void AddToSelection() { if (!owner.chosen) owner.table.Select(owner.Index, true, false); }
        public void RemoveFromSelection() { if (owner.chosen) owner.table.Select(owner.Index, true, false); }
        public void Say(bool on)
        {
            RaisePropertyChangedEvent(SelectionItemPatternIdentifiers.IsSelectedProperty, !on, on);
            if (on) RaiseAutomationEvent(AutomationEvents.SelectionItemPatternOnElementSelected);
        }
    }
}
