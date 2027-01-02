using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Engine;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// La barra de estado, de 26 px (<c>statusBar</c>). A la izquierda, cómo están las fuentes y cuánto hay en la pantalla o está elegido; a la derecha, la ruta de lo que suena, con sus
/// seis pasos.
/// </summary>
internal sealed partial class StatusBar : UserControl
{
    private static readonly Scheme S = Ambient.Bars;
    private readonly Hub hub;
    private readonly Ellipse light = new() { Width = 7, Height = 7, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock sources = Line(), what = Line(), nothing = Line(), from = Line(), file = Line(), output = Line(), level = Line(600);
    private readonly Border whatBox;
    private readonly Grid dots = new() { Width = 74, Height = 10, VerticalAlignment = VerticalAlignment.Center };
    private readonly Btn route;
    private string shown = "";
    private bool narrow;

    public StatusBar(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        var state = Controls.Row(8, light, sources);
        FrameworkElement left = Pages.Has("fuentes") ? Press(state, Tx.sources, () => hub.Go("fuentes")) : new Border { Child = state, Padding = new(7, 0, 7, 0) };
        whatBox = new Border { Child = what, BorderBrush = S.Edge, BorderThickness = new(1, 0, 0, 0), Padding = new(11, 0, 7, 0), Margin = new(4, 0, 0, 0), Height = 14 };
        what.Margin = new(0, -1, 0, 0);
        route = Press(Controls.Row(8, from, file, dots, output, level), Tx.signal_path, () => { if (hub.Places.Over != null) hub.Places.ShowOver(NowViews.Path); else hub.Window.Frame.ShowPanel("ruta"); });
        nothing.Margin = new(7, 0, 7, 0);
        nothing.Text = Tx.nothing_playing;
        var row = new Grid
        {
            Padding = new(6, 0, 6, 0), ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() },
            Children = { Controls.Row(0, left, whatBox), new Grid { Children = { route, nothing } }.At(column: 2) },
        };
        Content = new Border { Height = Metrics.H(26), Child = row, Background = S.Surface, BorderBrush = S.Edge, BorderThickness = new(0, 1, 0, 0) };
        Loaded += (_, _) => { hub.Library.SourcesChanged += Draw; hub.Library.SourcesMoved += Draw; hub.PickedChanged += Draw; hub.Player.SongChanged += Route; hub.Player.Changed += Route; hub.Places.Changed += OnPlace; Draw(); Route(); };
        Unloaded += (_, _) => { hub.Library.SourcesChanged -= Draw; hub.Library.SourcesMoved -= Draw; hub.PickedChanged -= Draw; hub.Player.SongChanged -= Route; hub.Player.Changed -= Route; hub.Places.Changed -= OnPlace; };
    }

    /// <summary>Bajo 1100 px no van la cuenta ni la fuente.</summary>
    public bool Narrow { set { narrow = value; from.Visibility = value ? Visibility.Collapsed : Visibility.Visible; Draw(); } }

    private static TextBlock Line(int weight = 500) { var t = Controls.Text("", 12, weight, S.Muted); t.VerticalAlignment = VerticalAlignment.Center; return t; }
    private static Btn Press(UIElement content, string label, Action go) => new Btn(content, label, go) { Height = Metrics.H(20), Padding = new(7, 0, 7, 0), FocusVisualMargin = new(-2) }.Fill(Ambient.None, S.Press);
    private void OnPlace(bool moved) => Draw();

    /// <summary>Lo que dice de las fuentes.</summary>
    public string Text => sources.Text;

    public void Draw()
    {
        var all = hub.Library.Sources;
        var bad = all.Count(s => s.LastError != null);
        var (reading, now) = all.Select(s => (s, hub.App.Sources.StateOf(s.Id))).FirstOrDefault(x => x.Item2 is { Running: true });
        light.Fill = all.Count == 0 ? S.Muted : now != null ? S.Ink : bad > 0 ? S.DotWarn : S.DotGood;
        sources.Text = now != null ? now.Phase == Scan.ScanPhase.Reading ? Tx.status_updating(LibraryData.NameOf(reading), now.Percent) : $"{LibraryData.NameOf(reading)} · {SourceLook.Of(hub, reading).Text}" : all.Count == 0 ? Tx.src_none_yet : bad > 0 ? Tx.status_some_ok(all.Count - bad, all.Count) : all.Count == 1 ? Tx.status_one_ok : Tx.status_all_ok(all.Count);
        if (hub.Places.Over != null) what.Text = "";
        else if (hub.Picked is { } p)
        {
            var (songs, ms) = p.Length;
            what.Text = $"{(p.Albums ? Tx.albums_n(p.Count) + " · " : "")}{Tx.selected_n(songs)} · {Listing.Minutes(ms)}";
        }
        else what.Text = hub.Window.Frame.Page?.Count ?? "";
        whatBox.Visibility = what.Text.Length > 0 && !narrow ? Visibility.Visible : Visibility.Collapsed;
    }

    private void Route()
    {
        var (path, format, o) = (hub.Player.Path, hub.Player.Format, hub.Player.Stats?.Output);
        (route.Visibility, nothing.Visibility) = (path != null ? Visibility.Visible : Visibility.Collapsed, path == null ? Visibility.Visible : Visibility.Collapsed);
        if (path == null || format == null || o == null) return;
        var key = path.Title + path.Summary + format.Label + hub.Player.DeviceName + o.Kind + hub.Player.Current?.Copy?.SourceName;
        if (key == shown) return;
        shown = key;
        from.Text = hub.Player.Current?.Copy?.SourceName ?? Tx.path_src_file;
        file.Text = format.IsDsd ? $"{format.Codec} DSD{format.Rate / 44_100}" : format.Lossless ? $"{format.Codec} {format.Bits}/{Fmt.Decimal(format.Rate / 1000.0)}" : $"{format.Codec} {format.Kbps}";
        output.Text = o.Kind == "silent" ? o.Device : $"{hub.Player.DeviceName} · {(o.Kind == "exclusive" ? Tx.exclusive : Tx.shared)}";
        (level.Text, level.Foreground) = (path.Title, path.Level == PathLevel.Good ? S.Good : path.Level == PathLevel.Bad ? S.Bad : S.Warn);
        PathPieces.Dots(dots, S, path);
        AutomationProperties.SetName(route, $"{Tx.signal_path}: {path.Title}, {path.Summary}");
    }
}
