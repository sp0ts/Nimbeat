using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Lo común de las pantallas de Mi música (<c>library</c>): el título con su cuenta, los filtros, el orden y la vista, y la barra que los reemplaza mientras hay varias cosas elegidas. Cada
/// una dice qué muestra en <see cref="ShowAsync"/>, que se llama al abrir y cuando cambian la música, el filtro o el orden.
/// </summary>
internal abstract partial class LibraryPage : Page
{
    private readonly TextBlock sub = Controls.Text("", 13, 500, S.Muted, line: 18);
    private readonly StackPanel actions = new() { Orientation = Orientation.Horizontal, Spacing = 8 };
    private readonly Border command = new();
    private readonly Grid all = new() { RowDefinitions = { Controls.AutoRow(), Controls.AutoRow(), new() } };
    private readonly string key;
    private Btn? filters, order;
    private bool drawing, again, waiting;

    /// <param name="key">Su nombre en los ajustes de orden y vista: «albumes», «canciones».</param>
    protected LibraryPage(Hub hub, Place place, string key, string title) : base(hub, place)
    {
        this.key = key;
        if (Recall<LibraryFilter?>("filter", null) is { } was) Filter.Set(was.Source <= 0 || hub.Library.Sources.Any(s => s.Id == was.Source) ? was : was with { Source = SourceKind.OwnSources });
        var head = Controls.Head(S, Controls.Title(title, S), sub, actions);
        head.Margin = new(0, 0, 0, 10);
        all.Children.Add(new StackPanel { Padding = new(20, 14, 20, 0), Children = { head, command } });
        Content = all;
        Loaded += (_, _) => { hub.Library.Changed += Again; hub.Library.SourcesChanged += Again; hub.Library.SourcesMoved += Read; Filter.Changed += Again; hub.Settings.Sorting.Changed += Again; hub.Settings.Views.Changed += Again; hub.PickedChanged += DrawBar; };
        Unloaded += (_, _) => { hub.Library.Changed -= Again; hub.Library.SourcesChanged -= Again; hub.Library.SourcesMoved -= Read; Filter.Changed -= Again; hub.Settings.Sorting.Changed -= Again; hub.Settings.Views.Changed -= Again; hub.PickedChanged -= DrawBar; };
    }

    /// <summary>Lee, ordena y dibuja. Llama a <see cref="Put"/> con lo que se ve.</summary>
    protected abstract Task ShowAsync();
    /// <summary>Lo que va a la derecha de los filtros, además del orden: la vista, las filas compactas.</summary>
    protected virtual IEnumerable<FrameworkElement> Extras() => [];
    /// <summary>Por qué se puede ordenar.</summary>
    protected abstract IReadOnlyList<(string By, string Name)> Sorts { get; }
    /// <summary>Con esto, se puede invertir el orden.</summary>
    protected virtual bool Inverts => false;
    protected abstract Sort Usual { get; }

    protected Sort Sort => Hub.Settings.Sorting.Value.Get(key, "") is { Length: > 0 } s ? Library.Sort.Parse(s) : Usual;
    protected void SortBy(Sort s) => Hub.Settings.Sorting.Value = Hub.Settings.Sorting.Value.With(key, s.ToString());
    protected string View => Hub.Settings.Views.Value.Get(key, "grid");
    protected void Choose(string view) => Hub.Settings.Views.Value = Hub.Settings.Views.Value.With(key, view);

    protected override Task LoadAsync()
    {
        DrawBar();
        return RefreshAsync();
    }

    private void Again() => Hub.Run(RefreshAsync);
    // Se estaba leyendo una fuente y no había nada que mostrar: al terminar, puede que siga sin haber.
    private void Read() { if (waiting && !Hub.App.Sources.Busy) { waiting = false; Again(); } }

    // De a una: si algo cambia mientras se lee, se lee otra vez al terminar.
    private async Task RefreshAsync()
    {
        again = true;
        if (drawing) return;
        drawing = true;
        try
        {
            // Si tarda, se ve que está cargando; si no, no parpadea.
            if (all.Children.Count < 2) _ = WaitAsync();
            while (again) { again = false; await ShowAsync(); }
            DrawBar();
        }
        finally { drawing = false; }
    }

    private async Task WaitAsync()
    {
        await Task.Delay(200);
        if (drawing && all.Children.Count < 2) Put(Controls.SkeletonRows(S, 14));
    }

    private FrameworkElement? shownHeader;

    /// <summary>Pone el cuerpo y, si es una lista, su encabezado fijo.</summary>
    protected void Put(FrameworkElement body, FrameworkElement? header = null)
    {
        while (all.Children.Count > 1) all.Children.RemoveAt(1);
        shownHeader = header;
        if (header != null) all.Children.Add(header.At(row: 1));
        all.Children.Add(body.At(row: 2));
        Line();
    }
    // La línea bajo los filtros la pone el encabezado, si lo hay.
    private void Line() => (command.BorderBrush, command.BorderThickness, command.Padding) = (S.Edge, new(0, 0, 0, shownHeader == null ? 1 : 0), new(0, 0, 0, 10));

    /// <summary>El título dice cuánto hay y de dónde.</summary>
    protected void Say(int songs, params UIElement[] right)
    {
        var own = Hub.Library.OwnSources.Count;
        sub.Text = own == 0 ? Tx.lib_empty_sub : Filter.Source is > 0 and var id && Hub.Library.Source(id) is { } s ? $"{Tx.songs_n(songs)} {Tx.in_x(LibraryData.NameOf(s))}" : $"{Tx.songs_n(songs)} {Tx.from_sources_n(own)}";
        Say(Tx.songs_n(songs));
        actions.Children.Clear();
        foreach (var r in right) actions.Children.Add(r);
    }

    /// <summary>Nada que mostrar: por los filtros, o porque todavía no hay música.</summary>
    protected FrameworkElement Nothing()
    {
        if (Filter.Now.Count == 0)
        {
            // Recién agregada y todavía sin nada: se está leyendo, no está vacía.
            if (Hub.Library.OwnSources.FirstOrDefault(s => Hub.App.Sources.StateOf(s.Id)?.Running == true) is { } reading && (waiting = true)) return Centered(Controls.Empty(S, Tx.updating_x(LibraryData.NameOf(reading)), Tx.src_added_x(LibraryData.NameOf(reading)), Cloud.Draw(S, [], 210)));
            if (Hub.Library.Sources.Count == 0) return Centered(SourcesPage.Empty(Hub));
            return Centered(Controls.Empty(S, Tx.own_empty, Tx.own_empty_body, Cloud.Draw(S, [], 210), Controls.Solid(S, Icons.Plus, Tx.add_source, Hub.Do.AddSource.Do)));
        }
        var where = Filter.Source > 0 && Hub.Library.Source(Filter.Source) is { } s ? LibraryData.NameOf(s) : SideMenu.HasStreaming(Hub) ? Tx.lib_mine : Tx.your_library_lc;
        var what = Filter.Now.Offline && Filter.Now.Quality == "all" ? Tx.nothing_offline(where) : Tx.nothing_quality(NameOf(Filter.Now.Quality), where);
        return Centered(Controls.Empty(S, Tx.nothing_title, what, null, Controls.Second(S, null, Tx.show_all, Clear)));
    }
    private static ScrollViewer Centered(FrameworkElement e) => new() { Content = e, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };

    // ------------------------------------------------------------- filtros y orden

    private static string NameOf(string quality) => quality switch { "hires" => Tx.q_hires, "dsd" => Tx.q_dsd, "cd" => Tx.q_cd, _ => Tx.q_all };
    private static void Clear() => Filter.Set(Filter.Now with { Quality = "all", Offline = false });

    private void DrawBar()
    {
        if (Hub.Picked is { Count: > 1 } picked) { command.Child = new SelectionBar(Hub, picked); return; }
        var held = command.Child is FrameworkElement c && Focused(c) is { } f ? AutomationProperties.GetName(f) : null;
        var (now, sources) = (Filter.Now, Hub.Library.OwnSources);
        var source = Hub.Library.Source(now.Source);
        var left = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        var right = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        left.Children.Add(Controls.Pick(S, Tx.filter_source, source == null ? Tx.ui_all_sources : LibraryData.NameOf(source), by => Menus.Show(by,
        [
            new(Tx.ui_all_sources, null, () => Filter.Set(Filter.Now with { Source = SourceKind.OwnSources })) { On = source == null },
            .. sources.Select(s => new MenuEntry(LibraryData.NameOf(s), null, () => Filter.Set(Filter.Now with { Source = s.Id }))
                { Art = Dot(s), Sub = s.LastError != null ? SourceLook.Of(Hub, s).Text : Tx.songs_n(s.Files), On = s.Id == now.Source }),
        ]), source == null ? null : Dot(source)));
        left.Children.Add(filters = Filters(now));
        if (now.Quality != "all") left.Children.Add(On(NameOf(now.Quality), () => Filter.Set(Filter.Now with { Quality = "all" })));
        if (now.Offline) left.Children.Add(On(Tx.offline_ready, () => Filter.Set(Filter.Now with { Offline = false })));
        var by = Sorts.FirstOrDefault(s => s.By == Sort.By).Name ?? SongTable.TitleOf(Sort.By);
        right.Children.Add(order = Controls.Pick(S, Tx.sort_by, Tx.by_x(Tx.Lower(by)), _ => OpenSort()));
        foreach (var e in Extras()) right.Children.Add(e);
        command.Child = new Grid { MinHeight = 30, ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { left, right.At(column: 1) } };
        Line();
        if (held != null) Hub.Later(() => left.Children.Concat(right.Children).OfType<Btn>().FirstOrDefault(b => AutomationProperties.GetName(b) == held)?.Focus(FocusState.Programmatic));
    }

    private static Btn? Focused(FrameworkElement box) => box is Grid g ? g.Children.OfType<StackPanel>().SelectMany(p => p.Children).OfType<Btn>().FirstOrDefault(b => b.FocusState != FocusState.Unfocused) : null;
    private static Ellipse Dot(SourceRow s) => new() { Width = 9, Height = 9, Fill = new Microsoft.UI.Xaml.Media.SolidColorBrush(LibraryData.ColorOf(s)), VerticalAlignment = VerticalAlignment.Center };
    private static Btn On(string name, Action remove) { var b = Controls.Chip(S, name, true, remove, end: Icons.Close, role: Role.Button); AutomationProperties.SetName(b, Tx.remove_filter(name)); return b; }

    private Btn Filters(LibraryFilter now)
    {
        var row = Controls.Row(7, new Glyph(Icons.Filter, S.Ink, 15), Controls.Text(Tx.filter, 13, 600, S.Ink));
        if (now.Count > 0)
        {
            var n = Controls.Text(now.Count.ToString(), 11.5, 800, S.OnPrimary, line: 18);
            n.HorizontalAlignment = HorizontalAlignment.Center;
            row.Children.Add(new Border { Child = n, MinWidth = 18, Height = 18, CornerRadius = new(4), Background = S.Ink, VerticalAlignment = VerticalAlignment.Center });
        }
        var b = new Btn(row, now.Count > 0 ? Tx.filters_on : Tx.filter, OpenFilters, Role.Menu) { Height = Metrics.H(30), Padding = new(11, 0, 9, 0), BorderBrush = S.Line, BorderThickness = new(1) };
        return now.Count > 0 ? b.Fill(S.Press, S.GlassHover) : b.Fill(S.Glass, S.GlassHover);
    }

    /// <summary>El panel de filtros (<c>FLY.filtrar</c>). Queda abierto al cambiar algo.</summary>
    public void OpenFilters()
    {
        if (filters == null) return;
        var body = new StackPanel { Padding = new(16) };
        var chips = new Wrap();
        Btn? reset = null;
        foreach (var q in new[] { "all", "hires", "dsd", "cd" })
            chips.Children.Add(Controls.Chip(S, NameOf(q), Filter.Now.Quality == q, () => { Filter.Set(Filter.Now with { Quality = q }); foreach (var b in chips.Children.OfType<Btn>()) b.On = (string)b.Tag == q; Look(); }));
        foreach (var (b, q) in chips.Children.OfType<Btn>().Zip(["all", "hires", "dsd", "cd"])) b.Tag = q;
        AutomationProperties.SetName(chips, Tx.quality);
        Rove.Attach(chips, Orientation.Horizontal);
        var title = Controls.Text(Tx.filter, 18, 800, S.Ink);
        body.Children.Add(title);
        body.Children.Add(Controls.Label(Tx.quality, S));
        body.Children.Add(chips);
        var offline = Rows.Switch(S, Tx.offline_only, Tx.offline_only_note, Filter.Now.Offline, on => { Filter.Set(Filter.Now with { Offline = on }); Look(); });
        (offline.Padding, offline.Margin) = (new(0, 8, 0, 8), new(0, 12, 0, 12));
        body.Children.Add(offline);
        reset = Controls.Second(S, null, Tx.show_all, () => { Clear(); panel?.Hide(); }, small: true);
        reset.HorizontalAlignment = HorizontalAlignment.Stretch;
        body.Children.Add(reset);
        void Look() => reset!.IsEnabled = Filter.Now.Count > 0;
        Look();
        panel = Floating.Show(filters, Tx.filter, 300, body);
    }
    private Flyout? panel;

    public void OpenSort()
    {
        if (order == null) return;
        Menus.Show(order,
        [
            MenuEntry.Head(Tx.sort_by), .. Sorts.Select(s => new MenuEntry(s.Name, null, () => SortBy(Inverts ? new(s.By, Sort.By == s.By && !Sort.Down) : new(s.By))) { On = Sort.By == s.By }),
            MenuEntry.Separator, Inverts ? new(Tx.sort_invert, Sort.Down ? Icons.Down : Icons.Up, () => SortBy(Sort.Toggle(Sort.By))) : null,
        ]);
    }

    public override void Save()
    {
        base.Save();
        Remember("filter", Filter.Now);
    }
}

/// <summary>La barra que reemplaza a los filtros mientras hay varias cosas elegidas (<c>selectionBar</c>). Muestra las acciones que existen.</summary>
internal sealed partial class SelectionBar : UserControl
{
    public SelectionBar(Hub hub, IPicked picked)
    {
        var s = Ambient.App;
        IsTabStop = false;
        void With(Action<IReadOnlyList<SongRow>> act) => hub.Run(async () => { act(await picked.SongsAsync()); picked.Clear(); });
        var count = Controls.Text(Tx.selected_n(picked.Count), 13.5, 700, s.Ink);
        count.VerticalAlignment = VerticalAlignment.Center;
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        void Add(IconData icon, string text, Action go)
        {
            var b = Controls.Icon(s, icon, text, go, 30, 16, plain: false);
            (b.Width, b.BorderBrush) = (38, s.Line);
            row.Children.Add(b);
        }
        row.Children.Add(Controls.Solid(s, Icons.Play, Tx.play, () => With(songs => hub.Do.PlaySongs(songs, 0, picked.From)), small: true));
        if (hub.Do.PlayNext is { } next) Add(Icons.Next, Tx.play_next, () => With(next));
        if (hub.Do.Enqueue is { } enqueue) Add(Icons.Queue, Tx.add_queue, () => With(enqueue));
        Add(Icons.Plus, Tx.add_playlist, () => hub.Run(async () =>
        {
            var songs = await picked.SongsAsync();
            Menus.Show(row.Children.OfType<Btn>().First(b => AutomationProperties.GetName(b) == Tx.add_playlist), hub.Do.PlaylistChoices(() => { picked.Clear(); return songs; }));
        }));
        if (hub.Do.Download is { } download) Add(Icons.Download, Tx.download, () => With(download));
        row.Children.Add(Controls.Icon(s, Icons.Close, Tx.clear_selection, picked.Clear, 32, 16));
        AutomationProperties.SetName(this, Tx.selection);
        Content = new Grid { MinHeight = 30, ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { count, row.At(column: 1) } };
    }
}
