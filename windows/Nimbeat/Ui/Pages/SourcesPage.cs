using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Data;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Fuentes (<c>PAGES.fuentes</c>): la nube, una fila por fuente con su estado, y agregar otra. El avance de una lectura cambia los textos en su lugar; solo se vuelve a dibujar si cambian
/// las fuentes. Los tipos que se pueden agregar salen de <see cref="SourceLook.Types"/>.
/// </summary>
internal sealed partial class SourcesPage : Page
{
    private readonly List<Action> paint = [];
    private readonly Border box = new() { Padding = new(20, 14, 20, 26) };
    private bool wide;

    public SourcesPage(Hub hub, Place place) : base(hub, place)
    {
        void Again() => hub.Run(DrawAsync);
        Loaded += (_, _) => { hub.Library.SourcesChanged += Again; hub.Library.SourcesMoved += Paint; };
        Unloaded += (_, _) => { hub.Library.SourcesChanged -= Again; hub.Library.SourcesMoved -= Paint; };
        SizeChanged += (_, e) => { if (e.NewSize.Width >= 760 != wide) { wide = !wide; Again(); } };
    }

    protected override Task LoadAsync()
    {
        wide = ActualWidth >= 760;
        return DrawAsync();
    }

    private void Paint() { foreach (var p in paint) p(); }

    private async Task DrawAsync()
    {
        var (songs, twice) = await (await Hub.App.Library).ReadAsync(s => (s.Tracks.Count(), s.Tracks.InSeveralSources()));
        var focus = FocusPlace.Of(this, out var state);
        paint.Clear();
        // Lo que pide atención, primero.
        int Weight(SourceRow s) => SourceLook.Of(Hub, s).Level switch { "bad" => 2, "warn" => 1, _ => 0 };
        var list = Hub.Library.Sources.OrderByDescending(Weight).ThenByDescending(s => s.Files).ToList();
        var sub = Controls.Text(list.Count == 0 ? Tx.src_none_yet : Tx.src_counts(Fmt.Number(songs), Fmt.Number(twice)), 13, 500, S.Muted, TextWrapping.Wrap, 18);
        Say(Tx.songs_n(songs));
        var buttons = Controls.Row(8, list.Count == 0 || Hub.Do.UpdateAll is not { } all ? null : Controls.Second(S, Icons.Refresh, Tx.ui_update, all.Do, small: true),
            list.Count == 0 || Hub.Do.AddSource is not { } add ? null : Controls.Solid(S, Icons.Plus, Tx.add_source, add.Do, small: true));
        var column = new StackPanel { Children = { Controls.Head(S, Controls.Title(Tx.sources, S), sub, buttons) } };
        ((FrameworkElement)column.Children[0]).Margin = new(0, 0, 0, 12);
        if (list.Count == 0) column.Children.Add(Empty(Hub));
        else
        {
            foreach (var s in list) if (SourceLook.Banner(Hub, S, s) is { } banner) column.Children.Add(banner);
            column.Children.Add(Sum(songs, list));
            column.Children.Add(Table(list));
            column.Children.Add(Controls.Label(Tx.src_more, S));
            column.Children.Add(SourceLook.Across([.. SourceLook.Offered], wide ? 3 : 2, t => SourceLook.Button(S, t, note: false, () => Hub.Run(() => t.Connect!(Hub)))));
        }
        box.Child = column;
        if (Content == null) Content = Scroll(box);
        Paint();
        if (focus != null) { UpdateLayout(); FocusPlace.Return(this, focus, state); }
    }

    /// <summary>Todavía no hay música (<c>emptyLibrary</c>): por dónde empezar. Lo usan también las listas vacías de Mi música.</summary>
    public static FrameworkElement Empty(Hub hub)
    {
        var kinds = SourceLook.Across([.. SourceLook.Offered], SourceLook.Offered.Count() > 1 ? 2 : 1, t => SourceLook.Button(S, t, note: true, () => hub.Run(() => t.Connect!(hub))));
        (kinds.MaxWidth, kinds.Margin) = (SourceLook.Offered.Count() > 1 ? 640 : 340, new(0, 12, 0, 0));
        var all = Controls.Empty(S, Tx.home_empty_title, Tx.home_empty_body, Cloud.Draw(S, [], 210));
        all.Children.Add(kinds);
        return all;
    }

    private Border Sum(int songs, List<SourceRow> list)
    {
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(Tx.songs_n(songs), 18, 700, S.Ink, line: 26), Controls.Text(Tx.overlap_note, 13, 500, S.Muted, TextWrapping.Wrap, 18) } };
        ((FrameworkElement)words.Children[1]).MaxWidth = 420;
        ((FrameworkElement)words.Children[1]).HorizontalAlignment = HorizontalAlignment.Left;
        // Lo que se está leyendo ahora.
        var (what, many, load) = (Controls.Text("", 13, 700, S.Ink, line: 18), Controls.Text("", 13, 500, S.Muted, TextWrapping.Wrap, 18), new Border { Margin = new(0, 6, 0, 0), MaxWidth = 360 });
        var line = new StackPanel { Margin = new(0, 8, 0, 0), Children = { what, many, load } };
        words.Children.Add(line);
        paint.Add(() =>
        {
            var (s, now) = Hub.Library.Sources.Select(s => (s, Hub.App.Sources.StateOf(s.Id))).FirstOrDefault(x => x.Item2 is { Running: true });
            line.Visibility = now == null ? Visibility.Collapsed : Visibility.Visible;
            if (now == null) return;
            var reading = now.Phase == Scan.ScanPhase.Reading && now.Total > 0;
            what.Text = reading ? Tx.status_updating(LibraryData.NameOf(s), now.Percent) : $"{LibraryData.NameOf(s)}: {Tx.Lower(SourceLook.Of(Hub, s).Text)}";
            many.Text = reading ? Tx.reading_n(Fmt.Number(now.Done), Fmt.Number(now.Total)) : "";
            load.Child = reading ? Controls.Load(S, now.Part, Tx.ui_col_state) : null;
        });
        var cloud = Cloud.Draw(S, list, 200, names: true);
        cloud.VerticalAlignment = VerticalAlignment.Center;
        var card = Controls.Card(S, new Grid { ColumnSpacing = 22, MinHeight = 136, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { cloud, words.At(column: 1) } }, new(18, 10, 18, 10));
        card.Margin = new(0, 0, 0, 14);
        return card;
    }

    private StackPanel Table(List<SourceRow> list)
    {
        var columns = new List<ListColumn> { new("", new(24)), new(Tx.ui_col_source, new(.8, GridUnitType.Star), Min: 80), new(Tx.ui_col_kind, new(120)) };
        if (wide) columns.Add(new(Tx.location, new(1.2, GridUnitType.Star), Min: 120));
        columns.AddRange([new(Tx.songs, new(76), Right: true), new(Tx.ui_col_state, new(1.2, GridUnitType.Star), Min: 150), new("", new(16))]);
        var table = ColumnList.Make(Tx.sources, columns, [.. list.Select(s =>
        {
            var type = SourceLook.TypeOf(s.Kind);
            var (count, dot, text) = (ColumnList.Cell(Fmt.Number(s.Files)), new Border { Width = 15, VerticalAlignment = VerticalAlignment.Center }, ColumnList.Cell(""));
            var (shown, level) = (s.Id, "");
            paint.Add(() =>
            {
                if (Hub.Library.Source(shown) is not { } now) return;
                var st = SourceLook.Of(Hub, now);
                (count.Text, text.Text) = (Fmt.Number(now.Files), st.Text);
                if (level != st.Level) { level = st.Level; dot.Child = SourceLook.Dot(S, level); ((FrameworkElement)dot.Child).HorizontalAlignment = HorizontalAlignment.Left; }
                Controls.Tip(text, st.Text);
            });
            var place = ColumnList.Cell(s.Root);
            place.FontFamily = Ambient.Mono;
            Controls.Tip(place, s.Root);
            var state = new Grid { ColumnDefinitions = { Controls.Auto(), Controls.Star() }, VerticalAlignment = VerticalAlignment.Center, Children = { dot, text.At(column: 1) } };
            List<UIElement> cells = [new Glyph(type.Icon, new SolidColorBrush(LibraryData.ColorOf(s)), 18), ColumnList.Cell(LibraryData.NameOf(s), main: true), ColumnList.Cell(type.Group())];
            if (wide) cells.Add(place);
            cells.AddRange([count, state, new Glyph(Icons.Chevron, S.Muted, 14)]);
            return new ListRow($"{LibraryData.NameOf(s)}, {type.Group()}", [.. cells]) { Open = () => Hub.Go("fuente", s.Id), Menu = () => SourceLook.Menu(Hub, Hub.Library.Source(s.Id) ?? s) };
        })], height: 40);
        return table;
    }
}
