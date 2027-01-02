using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Data;
using Nimbeat.Navigation;
using Nimbeat.Texts;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>
/// El menú lateral (<c>sidebar</c>), de 216 px o de 52 solo con íconos: las pantallas, las playlists y las fuentes de la base. Una opción se muestra cuando existe su pantalla. Las
/// playlists reciben canciones arrastradas.
/// </summary>
internal sealed partial class SideMenu : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly Hub hub;
    private readonly StackPanel list = new() { Padding = new(6, 5, 6, 4) }, foot = new() { Padding = new(6, 4, 6, 4) };
    private readonly Border footLine;
    private readonly ScrollViewer scroll;
    private readonly List<(Btn Button, Func<bool> Here, Func<bool> Lit)> marks = [];
    private readonly Dictionary<Btn, (long Id, bool ReadOnly)> drops = [];
    private readonly List<Action> counts = [];
    private Btn? target;
    private bool slim;

    public SideMenu(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        scroll = new ScrollViewer { Content = list, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        footLine = new Border { Child = foot, BorderBrush = S.Edge, BorderThickness = new(0, 1, 0, 0) };
        var all = new Grid { RowDefinitions = { new(), Controls.AutoRow() }, Children = { scroll, footLine.At(row: 1) } };
        Content = new Border { Child = all, Background = S.Surface, BorderBrush = S.Edge, BorderThickness = new(0, 0, 1, 0) };
        Rove.Attach(list, Orientation.Vertical);
        Loaded += (_, _) => { hub.Places.Changed += OnPlace; hub.Library.PlaylistsChanged += Draw; hub.Library.SourcesChanged += Draw; hub.Library.SourcesMoved += Count; Ambient.Changed += Draw; Filter.Changed += Mark; Draw(); };
        Unloaded += (_, _) => { hub.Places.Changed -= OnPlace; hub.Library.PlaylistsChanged -= Draw; hub.Library.SourcesChanged -= Draw; hub.Library.SourcesMoved -= Count; Ambient.Changed -= Draw; Filter.Changed -= Mark; };
    }

    public bool Slim { get => slim; set { if (slim == value && list.Children.Count > 0) return; slim = value; Draw(); } }
    private void OnPlace(bool moved) => Mark();

    /// <summary>Hay algo que separar entre Mi música y Streaming: la compilación trae las claves de Tidal (D-352).</summary>
    public static bool HasStreaming(Hub hub) => BuildInfo.TidalPkceClientId.Length > 0 || hub.App.Options.Sample;

    private void Draw()
    {
        var focus = marks.FindIndex(m => m.Button.FocusState != FocusState.Unfocused);
        list.Children.Clear();
        foot.Children.Clear();
        marks.Clear();
        drops.Clear();
        counts.Clear();
        list.Padding = slim ? new(5, 6, 5, 4) : new(6, 5, 6, 4);

        Group("", null, [Go("inicio", Icons.Home, Tx.tab_home), Go("historial", Icons.Clock, Tx.ui_history), Go("descargas", Icons.Download, Tx.st_downloads)]);
        Group(HasStreaming(hub) ? Tx.lib_mine : Tx.tab_library, null, [Go("albumes", Icons.Disc, Tx.lib_albumes), Go("artistas", Icons.User, Tx.lib_artistas), Go("canciones", Icons.Note, Tx.lib_canciones), Go("carpetas", Icons.Folder, Tx.lib_carpetas)]);
        if (HasStreaming(hub)) Group(Tx.lib_streaming, null, [Go("streaming", Icons.Wave, Tx.stream_tidal), hub.Library.Sources.Any(s => s.Kind == SourceKind.Tidal) ? Go("catalogo", Icons.Globe, Tx.ui_catalog_short) : null]);

        if (Pages.Has("playlist"))
        {
            var own = hub.Library.Playlists.Where(p => p.Row.Origin != PlaylistOrigin.TidalSync).Select(List).Prepend(Liked()).ToArray();
            Group(Tx.playlists, "playlists", own, hub.Do.NewPlaylist);
        }
        var sources = hub.Library.Sources.Where(s => s.Kind != SourceKind.Tidal || Pages.Has("streaming")).Select(Source).ToArray();
        if (sources.Length > 0 || hub.Do.AddSource != null) Group(Tx.sources, "fuentes", sources, hub.Do.AddSource, Tx.src_none_short);

        if (hub.Do.GoSettings is { } settings) foot.Children.Add(Item(new Glyph(Icons.Gear, S.Muted, 17), Tx.settings, settings.Do, () => At("ajustes")));
        footLine.Visibility = foot.Children.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        Mark();
        Rove.Settle(list);
        if (focus >= 0 && focus < marks.Count) { marks[focus].Button.IsTabStop = true; marks[focus].Button.Focus(FocusState.Programmatic); }
    }

    private void Group(string title, string? page, Btn?[] items, Command? add = null, string none = "")
    {
        var shown = items.OfType<Btn>().ToList();
        if (shown.Count == 0 && add == null) return;
        if (slim) { if (list.Children.Count > 0) list.Children.Add(new Rectangle { Height = 1, Fill = S.Edge, Margin = new(3, 7, 3, 7) }); }
        else if (title.Length > 0)
        {
            var head = new Grid { Height = Metrics.H(26), Margin = new(0, 5, 0, 0), Padding = new(10, 0, 2, 0), ColumnDefinitions = { Controls.Star(), Controls.Auto() } };
            if (page != null && Pages.Has(page))
            {
                var words = Controls.Text(title, 12, 700, S.Muted);
                var b = new Btn(words, title, () => hub.Go(page), Role.Link) { Underlined = words, HorizontalAlignment = HorizontalAlignment.Left, Height = Metrics.H(24), FocusVisualMargin = new(-2) };
                b.Look = x => words.Foreground = x.On || x.Over ? S.Ink : S.Muted;
                marks.Add((b, () => At(page), () => false));
                head.Children.Add(b);
            }
            else
            {
                var words = Controls.Text(title, 12, 700, S.Muted);
                words.VerticalAlignment = VerticalAlignment.Center;
                AutomationProperties.SetHeadingLevel(words, AutomationHeadingLevel.Level2);
                head.Children.Add(words);
            }
            if (add != null) head.Children.Add(Controls.Icon(S, Icons.Plus, add.Text(), add.Do, 24, 14).At(column: 1));
            list.Children.Add(head);
        }
        foreach (var b in shown) list.Children.Add(b);
        if (shown.Count == 0 && !slim && none.Length > 0) { var t = Controls.Text(none, 13, 500, S.Muted); t.Margin = new(10, 4, 10, 4); list.Children.Add(t); }
    }

    // ------------------------------------------------------------- opciones

    private Btn? Go(string page, IconData icon, string text) => Pages.Has(page) ? Item(new Glyph(icon, S.Muted, 17), text, () => hub.Go(page), () => At(page)) : null;

    private Btn Liked() => Accept(Item(CoverView.Mosaic(S, slim ? 24 : 18, 3, [], Icons.HeartFilled), Tx.liked, () => hub.Go("me-gusta"), () => At("me-gusta")), 0, false);

    private Btn List(PlaylistCard p)
    {
        var end = p.Row.Unmatched > 0 ? Controls.LevelDot(S, "warn") : null;
        if (end != null) { AutomationProperties.SetName(end, Tx.pl_missing_short(p.Row.Unmatched)); end.Margin = new(-3, -3, 1, -3); }
        return Accept(Item(CoverView.Mosaic(S, slim ? 24 : 18, 3, p.Covers), p.Row.Name, () => hub.Go("playlist", p.Row.Id), () => At("playlist", p.Row.Id), end), p.Row.Id, p.ReadOnly);
    }

    private Btn Source(SourceRow s)
    {
        var gone = s.LastError != null;
        var dot = new Ellipse { Width = 9, Height = 9, Margin = new(4, 0, 4, 0), VerticalAlignment = VerticalAlignment.Center };
        if (gone) (dot.Stroke, dot.StrokeThickness, dot.StrokeDashArray) = (S.Ink, 1.5, [1.5, 1.5]); else dot.Fill = new SolidColorBrush(LibraryData.ColorOf(s));
        var name = LibraryData.NameOf(s);
        var (words, moving) = (Controls.Text("", 12, 500, S.Muted), SourceLook.Dot(S, "scan", 7));
        var end = Controls.Row(6, moving, words);
        var b = Item(dot, name, () => Filter.Choose(hub, s), () => false, end, () => Filter.Source == s.Id && Filter.Applies(hub.Places.Here.Page));
        void Now()
        {
            var st = SourceLook.Of(hub, hub.Library.Source(s.Id) ?? s);
            (words.Text, words.Foreground) = (st.Short, st.Level switch { "warn" => S.Warn, "bad" => S.Bad, _ => S.Muted });
            moving.Visibility = st.Level == "scan" ? Visibility.Visible : Visibility.Collapsed;
            var told = st.Level == "ok" ? $"{name}: {st.Text}, {Tx.songs_n((hub.Library.Source(s.Id) ?? s).Files)}" : $"{name}: {st.Text}";
            AutomationProperties.SetName(b, told);
            Controls.Tip(b, told);
        }
        counts.Add(Now);
        Now();
        b.ContextRequested += (_, e) => { e.Handled = true; Menus.ShowAt(b, e.TryGetPosition(b, out var p) ? p : null, SourceLook.Menu(hub, hub.Library.Source(s.Id) ?? s)); };
        return b;
    }
    /// <summary>Solo los números y el avance de las fuentes.</summary>
    private void Count() { foreach (var c in counts) c(); }

    private Btn Item(FrameworkElement lead, string text, Action go, Func<bool> here, FrameworkElement? end = null, Func<bool>? lit = null)
    {
        var b = Line(lead, text, go, slim, end, slim ? 32 : 27);
        marks.Add((b, here, lit ?? (() => false)));
        return b;
    }

    /// <summary>Una opción de un menú lateral (<c>.dn</c>), este o el de Ajustes. Con <see cref="Mark(Btn, bool, bool)"/> se marca.</summary>
    public static Btn Line(FrameworkElement lead, string text, Action go, bool slim, FrameworkElement? end, double height)
    {
        lead.VerticalAlignment = VerticalAlignment.Center;
        var words = Controls.Text(text, 13.5, 500, S.Ink);
        words.VerticalAlignment = VerticalAlignment.Center;
        var bar = new Rectangle { Width = 3, RadiusX = 2, RadiusY = 2, Fill = S.Ink, HorizontalAlignment = HorizontalAlignment.Left, Margin = new(slim ? 0 : -10, 7, 0, 7), Visibility = Visibility.Collapsed };
        Grid row;
        if (slim) { lead.HorizontalAlignment = HorizontalAlignment.Center; row = new Grid { Children = { bar, lead } }; }
        else
        {
            row = new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { lead, words.At(column: 1) } };
            Grid.SetColumnSpan(bar, 3);
            row.Children.Add(bar);
            if (end != null) row.Children.Add(end.At(column: 2));
        }
        var b = new Btn(row, text, go) { Height = Metrics.H(height), Padding = slim ? new(0) : new(10, 0, 8, 0), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch, VerticalContentAlignment = VerticalAlignment.Stretch, FocusVisualMargin = new(1) };
        b.Look = x =>
        {
            var at = (string?)x.Tag == "aqui";
            bar.Visibility = at ? Visibility.Visible : Visibility.Collapsed;
            if (lead is Glyph g) g.Brush = at ? S.Ink : S.Muted;
            (words.FontFamily, words.FontWeight) = (Ambient.Font(x.On ? 700 : 500), Ambient.Weight(x.On ? 700 : 500));
        };
        if (slim) Controls.Tip(b, text);
        return b.Fill(Ambient.None, S.Chip);
    }

    /// <summary>Marca una opción: es donde se está, o solo está encendida.</summary>
    public static void Mark(Btn b, bool at, bool lit = false)
    {
        (b.Tag, b.On) = (at ? "aqui" : "", at || lit);
        b.Fill(Ambient.None, S.Chip, on: b.Role == Role.Link ? null : at ? S.Press : S.Chip);
        AutomationProperties.SetItemStatus(b, at ? "●" : "");
    }

    // ------------------------------------------------------------- dónde se está

    private bool At(string place, long id = 0) => hub.Places.Over == null && PlaceOf(hub.Places.Here) is var (p, n) && p == place && n == id;

    /// <summary>Qué opción del menú corresponde a una pantalla (<c>placeOf</c>).</summary>
    public static (string Place, long Id) PlaceOf(Place e) => e.Page switch
    {
        "inicio" or "agregados" or "redescubrir" => ("inicio", 0),
        "album" => (e.Part == "streaming" ? "streaming" : "albumes", 0),
        "artista" => (e.Part == "streaming" ? "streaming" : "artistas", 0),
        "catalogo" or "tidal-album" or "tidal-artista" or "tidal-mix" => ("catalogo", 0),
        "playlist" or "playlist-editar" or "revisar-coincidencias" or "actualizar-enlace" => ("playlist", e.Number),
        "fuente" => ("fuentes", 0),
        "streaming" or "albumes" or "artistas" or "canciones" or "carpetas" or "playlists" or "me-gusta" or "historial" or "descargas" or "fuentes" => (e.Page, 0),
        _ => (e.Page.StartsWith("buscar", StringComparison.Ordinal) ? "" : "ajustes", 0),
    };

    private void Mark()
    {
        foreach (var (b, here, lit) in marks)
        {
            var at = here();
            Mark(b, at, lit());
            if (at && hub.Places.Here.Page != shownAt) b.StartBringIntoView(new() { AnimationDesired = false });
        }
        shownAt = hub.Places.Here.Page;
    }
    private string shownAt = "";

    // ------------------------------------------------------------- soltar canciones

    private Btn Accept(Btn b, long id, bool readOnly) { drops[b] = (id, readOnly); return b; }

    /// <summary>La playlist que está bajo el puntero, marcada. Con null, la última, y se quita la marca.</summary>
    public (long Id, bool ReadOnly)? Target(Point? p)
    {
        var was = target;
        if (p is { } at)
        {
            target = drops.Keys.FirstOrDefault(b => b.XamlRoot != null && b.TransformToVisual(null).TransformBounds(new(0, 0, b.ActualWidth, b.ActualHeight)).Contains(at));
            if (was != target) { Ring(was, false); Ring(target, true); }
            return target == null ? null : drops[target];
        }
        Ring(was, false);
        target = null;
        return was != null && drops.TryGetValue(was, out var d) ? d : null;
    }
    private static void Ring(Btn? b, bool on) { if (b != null) (b.BorderBrush, b.BorderThickness, b.Background) = (S.Ink, new(on ? 2 : 0), on ? S.Press : Ambient.None); }
}

/// <summary>
/// El filtro de Mi música, que comparten sus pantallas: la fuente, la calidad y lo que suena sin conexión. Queda puesto al ir de una a otra, como en la maqueta (<c>S.lib</c>); cada
/// lugar del historial recuerda el que tenía.
/// </summary>
internal static class Filter
{
    public static Library.LibraryFilter Now { get; private set; } = new();
    public static long Source => Now.Source;
    public static event Action? Changed;

    public static void Set(Library.LibraryFilter f)
    {
        if (f == Now) return;
        Now = f;
        Changed?.Invoke();
    }

    /// <summary>Las pantallas que se filtran por fuente.</summary>
    public static bool Applies(string page) => page is "albumes" or "artistas" or "canciones" or "carpetas";

    /// <summary>Tocar una fuente del menú: filtra la pantalla de ahora, o va a Álbumes ya filtrado. La misma otra vez quita el filtro. Tidal lleva a su página.</summary>
    public static void Choose(Hub hub, SourceRow s)
    {
        if (s.Kind == SourceKind.Tidal) { hub.Go("streaming"); return; }
        var here = Applies(hub.Places.Here.Page) && hub.Places.Over == null;
        Set(Now with { Source = here && Now.Source == s.Id ? SourceKind.OwnSources : s.Id });
        if (!here) hub.Go("albumes");
    }
}
