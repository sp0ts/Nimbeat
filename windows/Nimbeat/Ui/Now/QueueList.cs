using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// La cola (<c>queuePanel</c>), en el panel Sonando y en Reproduciendo: lo que suena y lo que sigue. Ordenarla, quitar, vaciar y elegir la calidad llegan con el reproductor definitivo
/// (pasos P3 y P4).
/// </summary>
internal sealed partial class QueueList : UserControl
{
    private readonly Hub hub;
    private readonly Scheme s;
    private readonly TextBlock count, from;
    private readonly Border now = new();
    private readonly ItemsRepeater rest;
    private readonly RowsLayout layout = new();

    public QueueList(Hub hub, Scheme s)
    {
        (this.hub, this.s) = (hub, s);
        IsTabStop = false;
        count = Controls.Text("", 12.5, 500, s.Muted);
        (count.VerticalAlignment, count.Height) = (VerticalAlignment.Center, 20);
        from = Small("");
        rest = new ItemsRepeater { Layout = layout, ItemTemplate = new Factory(this), VerticalCacheLength = 0.5, Margin = new(-4, 0, 0, 8) };
        rest.ElementPrepared += (_, e) => ((QueueRow)e.Element).Show(hub.Player.Index + 1 + e.Index);
        now.Margin = new(-4, 0, 0, 0);
        var scroll = new ScrollViewer { Content = new StackPanel { Padding = new(0, 0, 10, 0), Children = { Small(Tx.queue_now), now, from, rest } }, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        Content = new Grid { RowDefinitions = { Controls.AutoRow(), new() }, Children = { count, scroll.At(row: 1) } };
        KeyDown += (_, e) => MoveFocus(e);
        Loaded += (_, _) => { hub.Player.SongChanged += Draw; Draw(); };
        Unloaded += (_, _) => hub.Player.SongChanged -= Draw;
    }

    private TextBlock Small(string text) { var t = Controls.Text(text, 12, 700, s.Muted, line: 18); t.Margin = new(0, 9, 0, 2); AutomationProperties.SetHeadingLevel(t, Microsoft.UI.Xaml.Automation.Peers.AutomationHeadingLevel.Level3); return t; }

    private void Draw()
    {
        var p = hub.Player;
        if (p.Current == null) return;
        var next = p.Queue.Skip(p.Index + 1).ToList();
        count.Text = $"{Tx.songs_n(next.Count)} · {Listing.Minutes((long)(next.Append(p.Current).Sum(x => x.Seconds) * 1000))}";
        var row = new QueueRow(hub, s, now: true);
        row.Show(p.Index);
        now.Child = row;
        from.Text = next.Count > 0 ? Tx.queue_from(p.From.Name) : Tx.queue_none;
        layout.Set([.. Enumerable.Repeat(Metrics.H(40), next.Count)]);
        rest.ItemsSource = Enumerable.Repeat("", next.Count).ToList();
    }

    private void MoveFocus(Microsoft.UI.Xaml.Input.KeyRoutedEventArgs e)
    {
        var way = e.Key switch { Windows.System.VirtualKey.Down => Microsoft.UI.Xaml.Input.FocusNavigationDirection.Down, Windows.System.VirtualKey.Up => Microsoft.UI.Xaml.Input.FocusNavigationDirection.Up, _ => default };
        if (e.Key is Windows.System.VirtualKey.Down or Windows.System.VirtualKey.Up && Microsoft.UI.Xaml.Input.FocusManager.TryMoveFocus(way, new() { SearchRoot = this })) e.Handled = true;
    }

    private sealed partial class Factory(QueueList owner) : IElementFactory
    {
        private readonly Stack<UIElement> free = new();
        public UIElement GetElement(ElementFactoryGetArgs args) => free.TryPop(out var e) ? e : new QueueRow(owner.hub, owner.s, now: false);
        public void RecycleElement(ElementFactoryRecycleArgs args) => free.Push(args.Element);
    }
}

/// <summary>Una canción de la cola (<c>.qrow</c>). Tocarla salta a ella.</summary>
internal sealed partial class QueueRow : UserControl
{
    private readonly Hub hub;
    private readonly CoverView cover;
    private readonly TextBlock title, artist, time;
    private readonly Btn button;
    private int index;

    public QueueRow(Hub hub, Scheme s, bool now)
    {
        this.hub = hub;
        IsTabStop = false;
        cover = new(s, 30, 3);
        (title, artist, time) = (Controls.Text("", 13.5, 600, s.Ink, line: 17), Controls.Text("", 12, 500, s.Muted, line: 15), Controls.Text("", 12, 500, s.Muted));
        time.VerticalAlignment = VerticalAlignment.Center;
        var row = new Grid
        {
            ColumnSpacing = 8, Padding = new(2, 0, 6, 0), ColumnDefinitions = { new() { Width = new(now ? 18 : 0) }, Controls.Auto(), Controls.Star(), Controls.Auto() },
            Children = { cover.At(column: 1), new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { title, artist } }.At(column: 2), time.At(column: 3) },
        };
        if (now) row.Children.Add(new Glyph(Icons.Wave, s.Good, 16)); else row.ColumnSpacing = 8;
        button = Rows.Wide(new Btn(row, "", () => { if (!now) hub.Player.Jump(index); else hub.Player.Seek(0); }, Role.Row) { Height = Metrics.H(40) }, s);
        button.ContextRequested += (_, e) =>
        {
            if (index >= hub.Player.Queue.Count || hub.Player.Queue[index].Row is not { } song) return;
            e.Handled = true;
            Menus.ShowAt(button, e.TryGetPosition(button, out var p) ? p : null, hub.Do.SongMenu([song], () => hub.Player.Jump(index)));
        };
        Content = button;
    }

    public void Show(int at)
    {
        index = at;
        if (at >= hub.Player.Queue.Count) return;
        var song = hub.Player.Queue[at];
        (title.Text, artist.Text, time.Text) = (song.Title, song.Artist, song.Seconds > 0 ? Fmt.Time(song.Seconds) : "");
        cover.Show(song.ArtPath);
        AutomationProperties.SetName(button, $"{song.Title}, {song.Artist}");
    }
}
