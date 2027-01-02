using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// La cola (<c>queuePanel</c>), en el panel Sonando y en Reproduciendo: lo que suena, lo que la persona agregó y lo que sigue. Se ordena arrastrando o desde el menú. Elegir la
/// calidad de la cola (<see cref="MusicPlayer.SetQueuePolicy"/>) llega en el paso P4.
/// </summary>
internal sealed partial class QueueList : UserControl
{
    private const string RowToken = "fila";
    private readonly Hub hub;
    private readonly Scheme s;
    private readonly TextBlock count;
    private readonly Btn clear;
    private readonly Border now = new() { Margin = new(-4, 0, 0, 0) };
    private readonly ItemsRepeater rest;
    private readonly ScrollViewer scroll;
    private readonly RowsLayout layout = new();
    private readonly List<QueueRow> live = [];
    private IReadOnlyList<Song> songs = [];          // lo que viene
    private List<(int Song, string Text, bool Head)> lines = [];   // cada renglón: una canción (su lugar en songs) o un texto
    private int[] lineOf = [];
    private int mine;

    public QueueList(Hub hub, Scheme s)
    {
        (this.hub, this.s) = (hub, s);
        IsTabStop = false;
        count = Controls.Text("", 12.5, 500, s.Muted);
        count.VerticalAlignment = VerticalAlignment.Center;
        clear = Controls.Bare(s, null, Tx.queue_clear, Clear, small: true);
        rest = new ItemsRepeater { Layout = layout, ItemTemplate = new Factory(this), VerticalCacheLength = 0.5, Margin = new(-4, 0, 0, 8) };
        rest.ElementPrepared += (_, e) => Fill(e.Element, e.Index);
        rest.ElementClearing += (_, e) => { if (e.Element is QueueRow r) live.Remove(r); };
        scroll = new ScrollViewer { Content = new StackPanel { Padding = new(0, 0, 10, 0), Children = { Head(Tx.queue_now), now, rest } }, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        var top = new Grid { MinHeight = Metrics.H(28), ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Padding = new(0, 0, 8, 0), Children = { count, clear.At(column: 1) } };
        Content = new Grid { RowDefinitions = { Controls.AutoRow(), new() }, Children = { top, scroll.At(row: 1) } };
        KeyDown += (_, e) => MoveFocus(e);
        var width = 0.0;
        SizeChanged += (_, e) => { if (Math.Abs(e.NewSize.Width - width) > 8) { width = e.NewSize.Width; Draw(); } };   // los avisos pueden ocupar otra línea
        Loaded += (_, _) => { hub.Player.SongChanged += Draw; Draw(); };
        Unloaded += (_, _) => hub.Player.SongChanged -= Draw;
    }

    private TextBlock Head(string text) { var t = Controls.Text(text, 12, 700, s.Muted, line: 18); t.Margin = new(0, 9, 0, 2); AutomationProperties.SetHeadingLevel(t, Microsoft.UI.Xaml.Automation.Peers.AutomationHeadingLevel.Level3); return t; }

    private void Draw()
    {
        var p = hub.Player;
        if (p.Current is not { } current || dragged != null) return;
        // Las que se agregaron a mano, primero. El motor puede estar ya con la que sigue: esa no se mueve y queda donde está.
        var coming = p.Music.Upcoming;
        mine = coming.Count(x => x.Added);
        songs = [.. coming.Where(x => x.Added), .. coming.Where(x => !x.Added)];
        count.Text = $"{Tx.songs_n(songs.Count)} · {Listing.Minutes((long)((songs.Sum(x => x.Seconds) + Math.Max(0, p.Duration - p.Position)) * 1000))}";
        clear.Visibility = songs.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        var row = now.Child as QueueRow ?? new QueueRow(this, hub, s, now: true);
        row.Show(0, current);
        now.Child = row;

        lines = [(-1, Tx.queue_yours, true)];
        lineOf = new int[songs.Count];
        void Songs(int from, int to) { for (var i = from; i < to; i++) { lineOf[i] = lines.Count; lines.Add((i, "", false)); } }
        if (mine == 0) lines.Add((-1, Tx.queue_yours_none, false)); else Songs(0, mine);
        lines.Add((-1, Tx.queue_from(p.From.Name), true));
        if (songs.Count == mine) lines.Add((-1, Tx.queue_none, false)); else Songs(mine, songs.Count);
        var (wide, line) = (Math.Max(120, ActualWidth - 10), Metrics.H(40));
        double HeightOf(string text, bool head)
        {
            var t = head ? Head(text) : Controls.Hint(text, s, 0);
            t.Measure(new(wide, double.PositiveInfinity));
            return Math.Ceiling(t.DesiredSize.Height);
        }
        layout.Set([.. lines.Select(l => l.Song >= 0 ? line : HeightOf(l.Text, l.Head))]);
        rest.ItemsSource = lines.Select(l => l.Song >= 0 ? RowToken : "texto").ToList();
    }

    private void Fill(UIElement e, int at)
    {
        if (at >= lines.Count) return;
        var l = lines[at];
        if (e is QueueRow row && l.Song >= 0)
        {
            row.Show(l.Song, songs[l.Song]);
            row.Slide(0, false);
            live.Add(row);
        }
        else if (e is Border b) { b.Padding = new(4, 0, 0, 0); b.Child = l.Head ? Head(l.Text) : Controls.Hint(l.Text, s, 0); b.Translation = default; }
    }

    /// <summary>Lo que se ve es lo que viene: el recorrido automático.</summary>
    public bool UpToDate => live.Count > 0 && live.All(r => r.At < songs.Count && r.Of == songs[r.At]) && songs.Count == hub.Player.Music.Upcoming.Count;

    private void MoveFocus(KeyRoutedEventArgs e)
    {
        var way = e.Key switch { Windows.System.VirtualKey.Down => FocusNavigationDirection.Down, Windows.System.VirtualKey.Up => FocusNavigationDirection.Up, _ => default };
        if (e.Key is Windows.System.VirtualKey.Down or Windows.System.VirtualKey.Up && FocusManager.TryMoveFocus(way, new() { SearchRoot = this })) e.Handled = true;
    }

    // ------------------------------------------------------------- cambios, todos con Deshacer

    private void Clear() => hub.Snack.Say(Tx.q_cleared, hub.Player.Music.ClearUpcoming());
    internal void Remove(Song song) => hub.Snack.Say(Tx.q_removed, hub.Player.Music.Remove([song]));
    internal void Move(int from, int to) { if (to >= 0 && to < songs.Count && to != from) hub.Snack.Say(Tx.q_moved, hub.Player.Music.Move(songs[from], to)); }

    internal void OpenMenu(FrameworkElement by, Windows.Foundation.Point? at, int i, Song song, bool isNow)
    {
        if (isNow) { if (song.Row is { } r) Menus.ShowAt(by, at, hub.Do.SongMenu([r], () => hub.Player.Seek(0))); return; }
        MenuEntry?[] own = [new(Tx.move_up, Icons.Up, () => Move(i, i - 1)) { Enabled = i > 0 }, new(Tx.move_down, Icons.Down, () => Move(i, i + 1)) { Enabled = i < songs.Count - 1 }, new(Tx.q_remove, Icons.Close, () => Remove(song))];
        Menus.ShowAt(by, at, song.Row is { } row ? hub.Do.SongMenu([row], () => hub.Player.Jump(song), own) : [new(Tx.play, Icons.Play, () => hub.Player.Jump(song)), MenuEntry.Separator, .. own]);
    }

    // ------------------------------------------------------------- arrastrar para ordenar

    private int? dragged;
    private int dropAt;
    private double dragStart;

    internal void StartMove(int i, PointerRoutedEventArgs e) => (dragged, dropAt, dragStart) = (i, i, e.GetCurrentPoint(rest).Position.Y);

    internal void Moving(PointerRoutedEventArgs e)
    {
        if (dragged is not { } from) return;
        var (y, height) = (e.GetCurrentPoint(rest).Position.Y, Metrics.H(40));
        var middle = layout.Top(lineOf[from]) + height / 2 + (y - dragStart);
        dropAt = songs.Count - 1;
        for (var i = 0; i < songs.Count; i++) if (middle < layout.Top(lineOf[i]) + height) { dropAt = i; break; }
        foreach (var l in live)
            l.Slide(l.At == from ? (float)(y - dragStart) : l.At > from && l.At <= dropAt ? (float)-height : l.At < from && l.At >= dropAt ? (float)height : 0, l.At == from);
        var seen = e.GetCurrentPoint(scroll).Position.Y;
        if (seen < 30) scroll.ChangeView(null, scroll.VerticalOffset - height, null, true); else if (seen > scroll.ViewportHeight - 30) scroll.ChangeView(null, scroll.VerticalOffset + height, null, true);
    }

    internal void EndMove(bool cancel)
    {
        if (dragged is not { } from) return;
        dragged = null;
        foreach (var l in live) l.Slide(0, false);
        if (!cancel && dropAt != from) Move(from, dropAt);
        Draw();   // lo que cambió mientras se arrastraba
    }

    private sealed partial class Factory(QueueList owner) : IElementFactory
    {
        private readonly Stack<QueueRow> rows = new();
        private readonly Stack<Border> texts = new();
        public UIElement GetElement(ElementFactoryGetArgs args) => args.Data as string == RowToken ? rows.TryPop(out var r) ? r : new QueueRow(owner, owner.hub, owner.s, now: false) : texts.TryPop(out var t) ? t : new Border();
        public void RecycleElement(ElementFactoryRecycleArgs args) { if (args.Element is QueueRow r) rows.Push(r); else if (args.Element is Border b) { b.Child = null; texts.Push(b); } }
    }
}

/// <summary>Una canción de la cola (<c>.qrow</c>). Tocarla salta a ella; sin <see cref="QueueList"/> (el resumen de Reproduciendo), es solo eso.</summary>
internal sealed partial class QueueRow : UserControl
{
    private readonly Scheme s;
    private readonly CoverView cover;
    private readonly TextBlock title, artist, time;
    private readonly Btn button;
    private readonly Btn? remove;
    private readonly Grid all;
    private Song? song;

    public QueueRow(QueueList? list, Hub hub, Scheme s, bool now)
    {
        this.s = s;
        IsTabStop = false;
        cover = new(s, 30, 3);
        (title, artist, time) = (Controls.Text("", 13.5, 600, s.Ink, line: 17), Controls.Text("", 12, 500, s.Muted, line: 15), Controls.Text("", 12, 500, s.Muted));
        time.VerticalAlignment = VerticalAlignment.Center;
        var row = new Grid
        {
            ColumnSpacing = 8, Padding = new(28, 0, 0, 0), ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto(), new() { Width = new(list == null ? 0 : 26) } },
            Children = { cover, new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { title, artist } }.At(column: 1), time.At(column: 2) },
        };
        button = Rows.Wide(new Btn(row, "", () => { if (now) hub.Player.Seek(0); else if (song != null) hub.Player.Jump(song); }, Role.Row) { Height = Metrics.H(40) }, s);
        all = new Grid { Background = Ambient.None, CornerRadius = new(4), Children = { button } };
        if (now) all.Children.Add(new Glyph(Icons.Wave, s.Good, 16) { HorizontalAlignment = HorizontalAlignment.Left, Margin = new(3, 0, 0, 0), IsHitTestVisible = false });
        else if (list != null)
        {
            var grip = new Handle(InputSystemCursorShape.SizeNorthSouth) { Width = 20, Height = 30, HorizontalAlignment = HorizontalAlignment.Left, Margin = new(2, 0, 0, 0), Children = { new Glyph(Icons.Drag, s.Muted, 14) } };
            Controls.Tip(grip, Tx.drag_tip);
            grip.PointerPressed += (_, e) => { if (grip.CapturePointer(e.Pointer)) { e.Handled = true; list.StartMove(At, e); } };
            grip.PointerMoved += (_, e) => list.Moving(e);
            grip.PointerReleased += (_, e) => { list.EndMove(false); grip.ReleasePointerCapture(e.Pointer); };
            grip.PointerCaptureLost += (_, _) => list.EndMove(true);
            remove = Controls.Icon(s, Icons.Close, Tx.q_remove, () => { if (song != null) list.Remove(song); }, 28, 15);
            (remove.HorizontalAlignment, remove.Margin, remove.Shown) = (HorizontalAlignment.Right, new(0, 0, 2, 0), 0);
            all.Children.Add(grip);
            all.Children.Add(remove);
            all.PointerEntered += (_, _) => remove.Shown = 1;
            all.PointerExited += (_, _) => remove.Shown = Focused ? 1 : 0;
            all.GotFocus += (_, _) => remove.Shown = 1;
            all.LostFocus += (_, _) => remove.Shown = 0;
        }
        all.ContextRequested += (_, e) =>
        {
            if (song == null) return;
            e.Handled = true;
            Windows.Foundation.Point? at = e.TryGetPosition(all, out var p) ? p : null;
            if (list != null) list.OpenMenu(all, at, At, song, now); else if (song.Row is { } r) Menus.ShowAt(all, at, hub.Do.SongMenu([r], () => hub.Player.Jump(song)));
        };
        Content = all;
    }

    private bool Focused => button.FocusState != FocusState.Unfocused || remove?.FocusState is not (null or FocusState.Unfocused);
    public Song? Of => song;
    /// <summary>Su lugar en lo que viene.</summary>
    public int At { get; private set; }

    public void Show(int at, Song of)
    {
        (At, song) = (at, of);
        (title.Text, artist.Text, time.Text) = (of.Title, of.Blocked ? Tx.queue_no_copy : of.Artist, of.Seconds > 0 ? Fmt.Time(of.Seconds) : "");
        title.Foreground = of.Blocked ? s.Muted : s.Ink;
        cover.Opacity = of.Blocked ? .5 : 1;
        cover.Show(of.ArtPath);
        AutomationProperties.SetName(button, of.Blocked ? $"{of.Title}, {Tx.queue_no_copy}" : $"{of.Title}, {of.Artist}");
        if (remove != null) Controls.Name(remove, Tx.remove_x(of.Title));
    }

    /// <summary>Se corre mientras se ordena; la que se lleva va encima.</summary>
    public void Slide(float by, bool held)
    {
        TranslationTransition = !held && by != 0 && Motion.On ? new Vector3Transition { Duration = TimeSpan.FromMilliseconds(150) } : null;
        Translation = new(0, by, held ? 32 : 0);
        Canvas.SetZIndex(this, held ? 1 : 0);
        all.Background = held ? s.Sheet : Ambient.None;
    }
}
