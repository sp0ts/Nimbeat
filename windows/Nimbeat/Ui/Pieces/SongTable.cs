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
using Nimbeat.Player;
using Nimbeat.Texts;
using Windows.Foundation;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>Cómo es una tabla de canciones.</summary>
internal enum TableKind
{
    /// <summary>La biblioteca: con portada, columnas que se eligen y encabezados que ordenan.</summary>
    Library,
    /// <summary>Un álbum: con el número en vez de la portada y dos columnas fijas.</summary>
    Album,
    /// <summary>Una playlist, el historial o resultados: como la biblioteca, sin ordenar.</summary>
    List,
}

/// <summary>Lo que una pantalla le dice a su tabla.</summary>
internal sealed record TableSpec(TableKind Kind, Func<Origin> From)
{
    /// <summary>Las columnas, si no son las que eligió la persona.</summary>
    public string[]? Columns { get; init; }
    /// <summary>El orden de ahora, y qué hacer al tocar un encabezado. Solo en la biblioteca.</summary>
    public Func<Sort>? Sort { get; init; }
    public Action<string>? SortBy { get; init; }
    /// <summary>La letra por la que se salta a una canción.</summary>
    public Func<SongRow, char>? Letter { get; init; }
    /// <summary>Lo que va en la columna «Cuándo»: el historial.</summary>
    public Func<int, string>? When { get; init; }
    /// <summary>La calidad usual: una canción distinta se marca (un álbum con una pista en otra calidad).</summary>
    public string? UsualQuality { get; init; }
    /// <summary>Mover una fila de un lugar a otro, y quitarla. Con <see cref="Move"/>, cada fila trae de dónde tomarla.</summary>
    public Action<int, int>? Move { get; init; }
    public Action<int>? Remove { get; init; }
    public string RemoveText { get; init; } = "";
    /// <summary>Algo propio de esta lista en el menú de una canción, y con qué copias suenan.</summary>
    public Func<int, MenuEntry?>? Own { get; init; }
    public Func<Acts.PlayRules?>? Rules { get; init; }
    /// <summary>Si se ve en Streaming: lo que también está en una fuente propia lo dice.</summary>
    public bool Streaming { get; init; }
}

/// <summary>
/// La tabla de canciones de toda la app (<c>songTable</c>): filas de 34 px, o de 48 sin Filas compactas, con encabezado, columnas que se eligen, se ajustan y se van
/// solas, selección con mouse y teclado, menú, y arrastrar a una playlist o para ordenar. Solo existen las filas que se ven.
/// <para>Se pone dentro del <see cref="ScrollViewer"/> de su pantalla, después de lo que haga falta. <see cref="Header"/> va aparte: fuera del que se desplaza o, en un álbum,
/// donde <see cref="Sticky"/> lo deja pegado arriba.</para>
/// </summary>
internal sealed partial class SongTable : UserControl, IPicked, IRemembers
{
    private static readonly Scheme S = Ambient.App;
    private static readonly List<string> Picks = [];   // las columnas que se acaban de marcar: esas se ven aunque salga otra
    private readonly Hub hub;
    private readonly TableSpec spec;
    private readonly ItemsRepeater repeater;
    private readonly RowsLayout layout = new();
    private readonly HashSet<SongLine> live = [];
    private readonly ListSelection chosen = new();
    private readonly List<TableHeader> headers = [];
    private List<Entry> lines = [];          // lo que se ve, en orden: canciones y lo que va entre ellas
    private int[] lineOf = [];               // en qué línea está cada canción
    private IReadOnlyList<SongRow> songs = [];
    private Dictionary<long, long>? played;
    private ScrollViewer? scroller => Above<ScrollViewer>();
    private int active;                      // la fila que recibe el foco con Tab
    private double width;

    /// <summary>Una línea de la tabla: la canción de una posición, un título o algo dibujado.</summary>
    private readonly record struct Entry(int Song, object? Other);

    public SongTable(Hub hub, TableSpec spec)
    {
        (this.hub, this.spec) = (hub, spec);
        repeater = new ItemsRepeater { Layout = layout, ItemTemplate = new Factory(this), VerticalCacheLength = 0.5, Margin = new(12, 0, 12, 0) };
        repeater.ElementPrepared += (_, e) => Prepare(e.Element, e.Index);
        repeater.ElementClearing += (_, e) => { if (e.Element is SongLine l) live.Remove(l); };
        Content = repeater;
        IsTabStop = false;
        chosen.Changed += () => { hub.Picked = this; Paint(); };
        KeyDown += OnKey;
        CharacterReceived += OnLetter;
        SizeChanged += (_, e) => { if (Math.Abs(e.NewSize.Width - width) > 0.5) { width = e.NewSize.Width; Fit(); } };
        Loaded += (_, _) =>
        {
            hub.Player.SongChanged += Paint; hub.Player.Changed += PaintPlaying; hub.Library.LikedChanged += Paint; hub.Library.SourcesChanged += Paint; Ambient.Changed += Paint;
            hub.Settings.Columns.Changed += Fit; hub.Settings.ColumnWidths.Changed += Fit; hub.Settings.CompactRows.Changed += Rebuild;
            hub.List = this;
        };
        Unloaded += (_, _) =>
        {
            hub.Player.SongChanged -= Paint; hub.Player.Changed -= PaintPlaying; hub.Library.LikedChanged -= Paint; hub.Library.SourcesChanged -= Paint; Ambient.Changed -= Paint;
            hub.Settings.Columns.Changed -= Fit; hub.Settings.ColumnWidths.Changed -= Fit; hub.Settings.CompactRows.Changed -= Rebuild;
            if (ReferenceEquals(hub.List, this)) hub.List = null;
            if (ReferenceEquals(hub.Picked, this)) hub.Picked = null;
        };
    }

    /// <summary>Los anchos que comparten el encabezado y las filas.</summary>
    public TableColumns.Fit Shape { get; private set; } = new([], [], []);
    public IReadOnlyList<SongRow> Songs => songs;
    internal TableSpec Spec => spec;
    internal Hub Hub => hub;
    internal bool Dense => hub.Settings.CompactRows.Value;
    private bool Numbered => spec.Kind == TableKind.Album;

    // ------------------------------------------------------------- lo que se ve

    /// <summary>Muestra esas canciones. <paramref name="before"/>: lo que va antes de una posición (o al final): un título, o algo ya dibujado.</summary>
    public void Show(IReadOnlyList<SongRow> list, IReadOnlyDictionary<int, IReadOnlyList<object>>? before = null, Dictionary<long, long>? played = null)
    {
        var focused = live.FirstOrDefault(l => l.HasFocus)?.Index;
        (songs, this.played) = (list, played);
        lines = [];
        lineOf = new int[songs.Count];
        for (var i = 0; i <= songs.Count; i++)
        {
            foreach (var other in before?.GetValueOrDefault(i) ?? []) lines.Add(new(-1, other));
            if (i == songs.Count) break;
            lineOf[i] = lines.Count;
            lines.Add(new(i, null));
        }
        active = Math.Clamp(active, 0, Math.Max(0, songs.Count - 1));
        chosen.Follow([.. songs.Select(s => s.Id)]);
        Rebuild();
        if (focused is { } f && songs.Count > 0) hub.Later(() => Focus(Math.Min(f, songs.Count - 1), FocusState.Programmatic));
    }

    // Lo que hay antes de las filas se pide por posición al prepararlas: aquí solo importa de qué clase es cada una.
    private void Rebuild()
    {
        var row = Metrics.H(Dense ? 34 : 48);
        layout.Set([.. lines.Select((l, i) => l.Song >= 0 || l.Other is not string ? row : Metrics.H(18) + (i == 0 ? 17 : 25))]);
        repeater.ItemsSource = lines.Select(l => l.Song >= 0 ? "fila" : "otra").ToList();
        foreach (var h in headers) h.Draw();
    }

    private string[] Wanted => spec.Columns ?? (Numbered ? ["quality", "time"] : [.. hub.Settings.Columns.Value.SkipLast(1), .. spec.When != null ? new[] { "when" } : [], .. hub.Settings.Columns.Value.TakeLast(1)]);
    internal double FirstWidth => Numbered ? 30 : Dense ? 26 : 38;

    private void Fit()
    {
        if (width <= 0) return;
        var ours = spec.Columns == null && !Numbered;
        int? Own(string key) => ours && hub.Settings.ColumnWidths.Value.Has(key) ? hub.Settings.ColumnWidths.Value.Get(key, 0) : null;
        Shape = TableColumns.Arrange(TableColumns.Songs, Wanted, width - 24, FirstWidth, spec.Move != null ? 88 : 60, Numbered ? 150 : 116, Own, ours ? Picks : null);
        Apply();
    }

    /// <summary>Otros anchos mientras se arrastra el borde de un encabezado, sin guardarlos todavía.</summary>
    private void Try(double[] widths) { Shape = Shape with { Widths = widths }; Apply(); }

    private void Apply()
    {
        foreach (var h in headers) h.Draw();
        foreach (var l in live) { l.Arrange(Shape); if (l.Index < songs.Count) l.Show(songs[l.Index], l.Index); }
    }

    private void Prepare(UIElement e, int at)
    {
        if (at >= lines.Count) return;
        if (e is Border other) { other.Child = Drawn(lines[at].Other!, at == 0); return; }
        var line = (SongLine)e;
        var i = lines[at].Song;
        if (i < 0) return;
        line.Arrange(Shape);
        line.Show(songs[i], i);
        live.Add(line);
        line.Paint(chosen.Has(i), i == active);
    }

    private static UIElement Drawn(object other, bool first) => other switch
    {
        string title => GroupTitle(title, first),
        FrameworkElement e => Detach(e),
        _ => new Grid(),
    };
    private static FrameworkElement Detach(FrameworkElement e) { if (e.Parent is Border b) b.Child = null; return e; }

    /// <summary>El título de un grupo de filas: un disco, un día (<c>.dgroup</c>).</summary>
    public static Border GroupTitle(string title, bool first)
    {
        var t = Controls.Text(title, 12.5, 700, S.Ink, line: 18);
        AutomationProperties.SetHeadingLevel(t, AutomationHeadingLevel.Level2);
        return new Border { Child = t, Padding = new(8, first ? 8 : 16, 8, 5), BorderBrush = S.Edge, BorderThickness = new(0, 0, 0, 1), Margin = new(0, 0, 0, 3) };
    }

    private void Paint()
    {
        foreach (var l in live) { l.Paint(chosen.Has(l.Index), l.Index == active); l.Refresh(); }
        foreach (var h in headers) h.Draw();
    }
    private bool? lastPlaying;
    private void PaintPlaying() { if (lastPlaying != hub.Player.Playing) { lastPlaying = hub.Player.Playing; foreach (var l in live) l.Refresh(); } }

    internal long? PlayedAt(long track) => played != null && played.TryGetValue(track, out var at) ? at : null;
    internal bool ShowsPlayed => Shape.Shown.Any(c => c.Key == "played");

    // ------------------------------------------------------------- encabezado

    /// <summary>Un encabezado de esta tabla. Se puede pedir más de uno: el que va en su lugar y el que queda pegado.</summary>
    public TableHeader Header(Brush? back = null, bool lines = true)
    {
        var ours = spec.Columns == null && !Numbered;
        var h = new TableHeader(new()
        {
            Shape = () => Shape, First = Numbered ? "#" : "", FirstName = Numbered ? Tx.ui_col_n : Tx.col_cover, Title = Tx.sort_title, NameOf = TitleOf,
            Sort = spec.Sort, SortBy = spec.SortBy, Choose = ours ? ChooseColumns : null, Try = ours ? Try : null,
            Resize = ours ? (key, size) => hub.Settings.ColumnWidths.Value = hub.Settings.ColumnWidths.Value.With(key, size) : null,
        }, back ?? Ambient.Band, lines);
        headers.Add(h);
        return h;
    }

    /// <summary>
    /// Para un álbum o una playlist: el encabezado va después de la portada y, al pasarla, queda pegado arriba. Devuelve la pantalla entera: lo que se desplaza y, encima,
    /// el encabezado repetido.
    /// </summary>
    public Grid Sticky(ScrollViewer scroll, FrameworkElement inPlace)
    {
        var above = Header(Controls.Float);
        (above.VerticalAlignment, above.Visibility) = (VerticalAlignment.Top, Visibility.Collapsed);
        void Look() => above.Visibility = inPlace.ActualHeight > 0 && scroll.VerticalOffset > inPlace.TransformToVisual((UIElement)scroll.Content).TransformPoint(new()).Y ? Visibility.Visible : Visibility.Collapsed;
        scroll.ViewChanged += (_, _) => Look();
        inPlace.SizeChanged += (_, _) => Look();
        return new Grid { Children = { scroll, above } };
    }

    /// <summary>El panel para elegir columnas (<c>FLY.columnas</c>). Queda abierto al marcar.</summary>
    private void ChooseColumns(FrameworkElement by)
    {
        var list = new StackPanel { Padding = new(8), Spacing = 1 };
        void Draw()
        {
            list.Children.Clear();
            var (on, hidden) = (hub.Settings.Columns.Value, Shape.Hidden);
            var head = Controls.Text(Tx.ui_cols, 12.5, 700, S.Muted);
            head.Margin = new(8, 2, 8, 6);
            list.Children.Add(head);
            foreach (var c in TableColumns.Songs.Where(c => c.Key != "when"))
            {
                var (mark, marked, out1) = (Controls.Box(S, 17, 11, out var set), on.Contains(c.Key), hidden.Contains(c.Key));
                set(marked, out1);
                var row = new Grid { ColumnSpacing = 9, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { mark, Centered(Controls.Text(TitleOf(c.Key), 13.5, 500, out1 ? S.Muted : S.Ink)).At(column: 1) } };
                if (out1) row.Children.Add(Centered(Controls.Text(Tx.ui_cols_out, 12, 500, S.Muted)).At(column: 2));
                var b = new Btn(row, TitleOf(c.Key), () => { Toggle(c.Key); Draw(); Rove.Settle(list); list.Children.OfType<Btn>().First(x => (string)x.Tag == c.Key).Focus(FocusState.Keyboard); }, Role.Check)
                {
                    Height = Metrics.H(30), Padding = new(8, 0, 8, 0), Tag = c.Key, On = marked, Mixed = out1, HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch, FocusVisualMargin = new(1),
                };
                list.Children.Add(b.Fill(Ambient.None, S.Press));
            }
            var note = Controls.Text(hidden.Count > 0 ? Tx.ui_cols_out_note : Tx.ui_cols_note, 12.5, 500, S.Muted, TextWrapping.Wrap, 17);
            note.Margin = new(8, 4, 8, 8);
            list.Children.Add(note);
            var usual = on.SequenceEqual(TableColumns.Usual) && Picks.Count == 0 && hub.Settings.ColumnWidths.Value.Count == 0;
            var reset = Controls.Second(S, null, Tx.ui_cols_reset, () => { Picks.Clear(); hub.Settings.ColumnWidths.Value = Settings.Map<int>.Empty; hub.Settings.Columns.Value = new(TableColumns.Usual); Fit(); Draw(); }, small: true);
            (reset.IsEnabled, reset.HorizontalAlignment, reset.Tag) = (!usual, HorizontalAlignment.Stretch, "");
            list.Children.Add(reset);
        }
        Draw();
        Rove.Attach(list, Orientation.Vertical);
        Floating.Show(by, Tx.ui_cols, 252, list);
    }
    private static TextBlock Centered(TextBlock t) { t.VerticalAlignment = VerticalAlignment.Center; return t; }

    // Marcar una columna siempre la muestra, aunque salga otra: una marcada que no cabe entra en vez de desmarcarse.
    private void Toggle(string key)
    {
        var (on, bring) = (hub.Settings.Columns.Value, Shape.Hidden.Contains(key));
        var off = on.Contains(key) && !bring;
        Picks.Remove(key);
        if (!off) Picks.Add(key);
        hub.Settings.Columns.Value = new(TableColumns.Songs.Select(c => c.Key).Where(k => k == key ? !off : on.Contains(k)));
        Fit();
    }

    public static string TitleOf(string key) => key switch
    {
        "artist" => Tx.sort_artist, "album" => Tx.sort_album, "year" => Tx.sort_year, "genre" => Tx.info_genre, "quality" => Tx.col_quality, "src" => Tx.sources, "added" => Tx.col_added, "played" => Tx.ui_col_played,
        "when" => Tx.ui_col_when, "time" => Tx.col_time, "tracks" => Tx.songs, "saved" => Tx.dl_col_saved, "size" => Tx.dl_col_size, _ => Tx.sort_title,
    };

    // ------------------------------------------------------------- tocar, elegir y el menú

    internal void Select(int i, bool ctrl, bool shift) { SetActive(i); chosen.Click(i, ctrl, shift); }
    internal void Activate(int i)
    {
        if (hub.Player.Current?.TrackId == songs[i].Id) { hub.Player.Toggle(); return; }
        PlayFrom(i);
    }
    internal void PlayFrom(int i) => hub.Do.PlaySongs(songs, i, spec.From(), rules: spec.Rules?.Invoke());

    internal void OpenMenu(int i, FrameworkElement by, Point? at)
    {
        if (!(chosen.Has(i) && chosen.Count > 1)) chosen.Click(i);
        var many = chosen.Count > 1;
        IReadOnlyList<SongRow> these = many ? [.. chosen.Chosen.Select(n => songs[n])] : [songs[i]];
        List<MenuEntry?> extra = [];
        if (!many && spec.Move is { } move)
        {
            extra.Add(new(Tx.move_up, Icons.Up, () => move(i, i - 1)) { Enabled = i > 0 });
            extra.Add(new(Tx.move_down, Icons.Down, () => move(i, i + 1)) { Enabled = i < songs.Count - 1 });
        }
        if (!many && spec.Own?.Invoke(i) is { } own) extra.Add(own);
        if (!many && spec.Remove is { } remove) extra.Add(new(spec.RemoveText, Icons.Close, () => remove(i)));
        Menus.ShowAt(by, at, hub.Do.SongMenu(these, many ? () => hub.Do.PlaySongs(these, 0, spec.From(), rules: spec.Rules?.Invoke()) : () => PlayFrom(i), extra));
    }

    private void SetActive(int i)
    {
        if (active == i) return;
        active = i;
        foreach (var l in live) l.SetActive(l.Index == i);
    }

    private void OnKey(object sender, KeyRoutedEventArgs e)
    {
        if (live.FirstOrDefault(l => l.HasFocus) is not { } line || songs.Count == 0) return;
        var i = line.Index;
        var onRow = line.FocusState != FocusState.Unfocused;
        var page = Math.Max(1, (int)((scroller?.ViewportHeight ?? 300) / Metrics.H(Dense ? 34 : 48)) - 2);
        var to = e.Key switch { VirtualKey.Down => i + 1, VirtualKey.Up => i - 1, VirtualKey.Home => 0, VirtualKey.End => songs.Count - 1, VirtualKey.PageDown => i + page, VirtualKey.PageUp => i - page, _ => -1 };
        if (Keys.Alt && e.Key is VirtualKey.Up or VirtualKey.Down)
        {
            if (!Keys.Alt || spec.Move == null) { if (Keys.Alt) return; } else { e.Handled = true; to = Math.Clamp(to, 0, songs.Count - 1); if (to != i) { spec.Move(i, to); SetActive(to); Focus(to, FocusState.Keyboard); } return; }
        }
        if (Keys.Ctrl && e.Key == VirtualKey.Space) { e.Handled = true; Select(i, ctrl: true, shift: false); return; }
        if (Keys.Ctrl || Keys.Alt) return;
        if (e.Key is VirtualKey.Down or VirtualKey.Up or VirtualKey.Home or VirtualKey.End or VirtualKey.PageDown or VirtualKey.PageUp)
        {
            e.Handled = true;
            to = Math.Clamp(to, 0, songs.Count - 1);
            if (to == i) return;
            if (Keys.Shift) { if (chosen.Anchor == null) chosen.Click(i); chosen.Click(to, shift: true); }
            Focus(to, FocusState.Keyboard);
        }
        else if (onRow && e.Key == VirtualKey.Enter) { e.Handled = true; PlayFrom(i); }
        else if (onRow && e.Key == VirtualKey.Delete && spec.Remove is { } remove) { e.Handled = true; remove(i); }
        else if (e.Key == VirtualKey.Escape && chosen.Count > 0) { e.Handled = true; chosen.Clear(); }
    }

    // Una letra lleva a la primera fila que empieza con ella, como en el Explorador.
    private void OnLetter(UIElement sender, CharacterReceivedRoutedEventArgs e)
    {
        if (!char.IsLetterOrDigit(e.Character) || Keys.Ctrl || Keys.Alt || songs.Count == 0) return;
        var (want, letter) = (Listing.Initial(e.Character.ToString()), spec.Letter ?? (s => Listing.Initial(s.Title)));
        for (var n = 1; n <= songs.Count; n++)
        {
            var i = (active + n) % songs.Count;
            if (letter(songs[i]) != want) continue;
            e.Handled = true;
            Focus(i, FocusState.Keyboard, center: true);
            return;
        }
    }

    /// <summary>Lleva el foco a una fila, que puede no existir todavía: primero se desplaza hasta ella.</summary>
    public void Focus(int i, FocusState how, bool center = false)
    {
        if (i < 0 || i >= songs.Count) return;
        SetActive(i);
        Reveal(i, center);
        Rove.Land(repeater, () => active != i || live.FirstOrDefault(l => l.Index == i)?.Focus(how) == true);
    }

    /// <summary>Desplaza lo justo para que una fila se vea, también bajo el encabezado pegado.</summary>
    public void Reveal(int i, bool center = false)
    {
        if (scroller?.Content is not UIElement content || i >= lineOf.Length) return;
        var start = repeater.TransformToVisual(content).TransformPoint(new()).Y;
        var (top, height) = (start + layout.Top(lineOf[i]), layout.Height(lineOf[i]));
        var cover = headers.Any(h => h.Visibility == Visibility.Visible && h.VerticalAlignment == VerticalAlignment.Top && h.Parent is Grid g && g.Children.Contains(scroller)) ? Metrics.H(32) : 0;
        var (y, view) = (scroller.VerticalOffset, scroller.ViewportHeight);
        double? to = center ? top - view / 2 + height / 2 : top - cover < y ? top - cover - 4 : top + height > y + view ? top + height - view + 4 : null;
        if (to is { } t) scroller.ChangeView(null, Math.Max(0, t), null, disableAnimation: true);
    }

    private T? Above<T>() where T : class
    {
        for (DependencyObject? x = VisualTreeHelper.GetParent(this); x != null; x = VisualTreeHelper.GetParent(x)) if (x is T t) return t;
        return null;
    }

    // ------------------------------------------------------------- lo elegido, para la barra de selección y la de estado

    public int Count => chosen.Count;
    public bool Albums => false;
    public (int Songs, long Ms) Length => (chosen.Count, chosen.Chosen.Sum(i => songs[i].DurationMs));
    public Origin From => spec.From();
    public Task<IReadOnlyList<SongRow>> SongsAsync() => Task.FromResult<IReadOnlyList<SongRow>>([.. chosen.Chosen.Select(i => songs[i])]);
    public void Clear() => chosen.Clear();
    public void All() => chosen.All();
    /// <summary>Elige esas posiciones: el recorrido automático.</summary>
    public void Choose(params ReadOnlySpan<int> these) { foreach (var (n, i) in these.ToArray().Index()) chosen.Click(i, ctrl: n > 0); }

    /// <summary>Cada fila a la vista muestra la canción que le toca: el recorrido automático.</summary>
    public bool UpToDate => live.Count > 0 && live.All(l => l.Index < songs.Count && l.Song == songs[l.Index]);
    public int? FocusedRow => live.FirstOrDefault(l => l.HasFocus)?.Index;
    public void ShowMenu(int i) { if (live.FirstOrDefault(l => l.Index == i) is { } l) OpenMenu(i, l, new(260, l.ActualHeight / 2)); }
    public void OpenColumns() { if (headers.FirstOrDefault() is { } h) ChooseColumns((FrameworkElement?)h.ColumnsButton ?? h); }

    public object Save() => (active, chosen.Save(), live.Any(l => l.HasFocus));
    public void Restore(object saved)
    {
        var (at, picked, focused) = ((int, (int[], int?), bool))saved;
        if (songs.Count == 0) return;
        chosen.Restore(picked);
        active = Math.Min(at, songs.Count - 1);
        foreach (var l in live) l.SetActive(l.Index == active);
        if (focused) Focus(active, FocusState.Programmatic);
    }

    // ------------------------------------------------------------- mover filas y llevarlas a una playlist

    private int? dragged;
    private int dropAt;
    private double dragStart;

    internal void StartMove(int i, PointerRoutedEventArgs e) => (dragged, dropAt, dragStart) = (i, i, e.GetCurrentPoint(repeater).Position.Y);

    internal void Moving(PointerRoutedEventArgs e)
    {
        if (dragged is not { } from) return;
        var (y, row) = (e.GetCurrentPoint(repeater).Position.Y, layout.Height(lineOf[from]));
        var middle = layout.Top(lineOf[from]) + row / 2 + (y - dragStart);
        dropAt = Math.Clamp(Enumerable.Range(0, songs.Count).FirstOrDefault(n => middle < layout.Top(lineOf[n]) + row, songs.Count - 1), 0, songs.Count - 1);
        foreach (var l in live)
        {
            var shift = l.Index == from ? (float)(y - dragStart) : l.Index > from && l.Index <= dropAt ? (float)-row : l.Index < from && l.Index >= dropAt ? (float)row : 0;
            l.Slide(shift, l.Index == from);
        }
        if (scroller == null) return;
        var seen = e.GetCurrentPoint(scroller).Position.Y;
        if (seen < 30) scroller.ChangeView(null, scroller.VerticalOffset - row, null, true); else if (seen > scroller.ViewportHeight - 30) scroller.ChangeView(null, scroller.VerticalOffset + row, null, true);
    }

    internal void EndMove(bool cancel)
    {
        if (dragged is not { } from) return;
        dragged = null;
        foreach (var l in live) l.Slide(0, false);
        if (cancel || dropAt == from) return;
        SetActive(dropAt);
        spec.Move?.Invoke(from, dropAt);
    }

    /// <summary>Lo que se lleva al arrastrar una fila: lo elegido, si esa fila está elegida, o solo ella.</summary>
    internal IReadOnlyList<SongRow> Carried(int i) => chosen.Has(i) ? [.. chosen.Chosen.Select(n => songs[n])] : [songs[i]];

    // ------------------------------------------------------------- lector de pantalla

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(SongTable owner) : FrameworkElementAutomationPeer(owner), ISelectionProvider
    {
        protected override object? GetPatternCore(PatternInterface pattern) => pattern == PatternInterface.Selection ? this : base.GetPatternCore(pattern);
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.List;
        protected override string GetNameCore() => $"{Tx.songs}, {Tx.songs_n(owner.songs.Count)}";
        public bool CanSelectMultiple => true;
        public bool IsSelectionRequired => false;
        public IRawElementProviderSimple[] GetSelection() =>
            [.. owner.live.Where(l => owner.chosen.Has(l.Index)).Select(l => CreatePeerForElement(l)).Where(p => p != null).Select(ProviderFromPeer)];
    }

    /// <summary>Las filas que salen de la vista se guardan y se usan otra vez.</summary>
    private sealed partial class Factory(SongTable table) : IElementFactory
    {
        private readonly Stack<SongLine> rows = new();
        private readonly Stack<Border> others = new();
        public UIElement GetElement(ElementFactoryGetArgs args) => args.Data as string == "fila" ? rows.TryPop(out var r) ? r : new SongLine(table) : others.TryPop(out var o) ? o : new Border();
        public void RecycleElement(ElementFactoryRecycleArgs args) { if (args.Element is SongLine l) rows.Push(l); else if (args.Element is Border b) { b.Child = null; others.Push(b); } }
    }
}

/// <summary>Una pieza que guarda cómo estaba al salir de la pantalla y vuelve a quedar igual (<see cref="Page.Keep"/>).</summary>
internal interface IRemembers
{
    object Save();
    void Restore(object saved);
}
