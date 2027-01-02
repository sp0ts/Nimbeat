using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Documents;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Las partes de la ruta de señal que se repiten: los seis puntos, el aviso y el resumen.</summary>
internal static class PathPieces
{
    private static Brush Ink(Scheme s, PathStep step) => step.Lossy ? s.DotBad : step.Changed ? s.DotWarn : s.Ink;
    /// <summary>El nivel como lo dicen los puntos y los avisos.</summary>
    public static string Word(PathLevel level) => level switch { PathLevel.Good => "ok", PathLevel.Bad => "bad", _ => "warn" };

    /// <summary>Seis puntos unidos por una línea; más grande y de otro color donde cambia el sonido (<c>.sdots</c>).</summary>
    public static void Dots(Grid box, Scheme s, SignalPath path)
    {
        box.Children.Clear();
        box.ColumnDefinitions.Clear();
        var line = new Rectangle { Height = 1, Fill = s.Muted, Opacity = .55, Margin = new(3, 0, 3, 0), VerticalAlignment = VerticalAlignment.Center };
        box.Children.Add(line);
        Grid.SetColumnSpan(line, 11);
        for (var i = 0; i < path.Steps.Count; i++)
        {
            if (i > 0) box.ColumnDefinitions.Add(Controls.Star());
            box.ColumnDefinitions.Add(Controls.Auto());
            var size = path.Steps[i].Changed ? 8 : 5;
            box.Children.Add(new Ellipse { Width = size, Height = size, Fill = path.Steps[i].Changed ? Ink(s, path.Steps[i]) : s.Muted, VerticalAlignment = VerticalAlignment.Center }.At(column: i * 2));
        }
    }

    public static Border Banner(Scheme s, SignalPath path, string? text = null, UIElement? action = null) =>
        Controls.Banner(s, Word(path.Level), path.Level == PathLevel.Good ? Icons.Check : Icons.Info, path.Title, text ?? path.Note, action);

    /// <summary>Los seis pasos en una línea cada uno (<c>.rcard</c>).</summary>
    public static Btn Card(Scheme s, SignalPath path, Action open)
    {
        var head = new Grid
        {
            ColumnSpacing = 12, Padding = new(0, 0, 0, 8), Margin = new(0, 0, 0, 6), BorderBrush = s.Line, BorderThickness = new(0, 0, 0, 1), ColumnDefinitions = { Controls.Star(), Controls.Auto() },
            Children = { Controls.Row(8, Controls.LevelDot(s, Word(path.Level)), Controls.Text(path.Title, 14, 700, s.Ink)), Controls.Text(path.Summary, 13, 500, s.Muted).At(column: 1) },
        };
        var box = new StackPanel { Children = { head } };
        for (var i = 0; i < path.Steps.Count; i++)
        {
            var step = path.Steps[i];
            var size = step.Changed ? 10 : 7;
            var dot = new Ellipse { Width = size, Height = size, Fill = Ink(s, step), VerticalAlignment = VerticalAlignment.Center };
            var (name, value) = (Controls.Text(step.Name, 13, 500, s.Muted), Controls.Text(step.Value, 13, 600, step.Lossy ? s.Bad : step.Changed ? s.Warn : s.Ink));
            name.VerticalAlignment = value.VerticalAlignment = VerticalAlignment.Center;
            var line = new Rectangle { Width = 1, Fill = s.Ink, Opacity = .35, Margin = new(0, i == 0 ? 13 : 0, 0, i == path.Steps.Count - 1 ? 13 : 0) };
            box.Children.Add(new Grid { Height = Metrics.H(26), ColumnSpacing = 10, ColumnDefinitions = { new() { Width = new(10) }, new() { Width = new(104) }, Controls.Star() }, Children = { line, dot, name.At(column: 1), value.At(column: 2) } });
        }
        var b = new Btn(box, $"{Tx.signal_path}: {path.Title}, {path.Summary}", open)
        {
            Padding = new(16, 12, 16, 10), CornerRadius = new(8), BorderBrush = s.GlassLine, BorderThickness = new(1), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch,
        };
        return b.Fill(s.Glass, s.GlassHover);
    }
}

/// <summary>La ruta de señal paso a paso (<c>pathPanel</c>), en el panel Sonando y en Reproduciendo.</summary>
internal sealed partial class PathList : UserControl
{
    private readonly Hub hub;
    private readonly Scheme s;
    private readonly bool small;
    private readonly StackPanel list = new() { Padding = new(0, 0, 10, 12) };
    private string shown = "";

    public PathList(Hub hub, Scheme s, bool small)
    {
        (this.hub, this.s, this.small) = (hub, s, small);
        IsTabStop = false;
        Content = new ScrollViewer { Content = list, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto };
        Loaded += (_, _) => { hub.Player.Changed += Draw; hub.Player.SongChanged += Draw; Draw(); };
        Unloaded += (_, _) => { hub.Player.Changed -= Draw; hub.Player.SongChanged -= Draw; };
    }

    private void Draw()
    {
        var path = hub.Player.Path;
        var key = $"{hub.Player.Error}|{hub.Player.Music.LoudAsk}|" + (path == null ? "-" : path.Title + string.Join('|', path.Steps.Select(x => x.Value + x.Detail)) + Sound.BitPerfectKey(hub));
        if (key == shown) return;
        shown = key;
        var (focus, state) = (FocusPlace.Of(this, out var was), was);
        list.Children.Clear();
        if (Sound.Loud(hub, s) is { } loud) { loud.Margin = new(0, 0, 0, 12); list.Children.Add(loud); }
        if (path == null) { if (list.Children.Count == 0) list.Children.Add(Controls.Hint(hub.Player.Error ?? Tx.sound_nothing, s)); return; }
        var banner = PathPieces.Banner(s, path);
        banner.Margin = new(0, 0, 0, 12);
        list.Children.Add(banner);
        foreach (var (i, step) in path.Steps.Index()) list.Children.Add(Step(step, i, i == path.Steps.Count - 1));
        if (Sound.BitPerfect(hub, s) is { } button) list.Children.Add(button);
        list.Children.Add(Meanings());
        AutomationProperties.SetName(list, Tx.signal_path);
        AutomationProperties.SetLiveSetting(banner, AutomationLiveSetting.Polite);
        if (focus != null) { UpdateLayout(); FocusPlace.Return(this, focus, state); }
    }

    private Grid Step(PathStep step, int i, bool last)
    {
        var (size, gap) = (small ? 22.0 : 28, small ? 10.0 : 13);
        var (ink, back) = step.Lossy ? (s.Bad, s.BadBack) : step.Changed ? (s.Warn, s.WarnBack) : (s.Good, s.GoodBack);
        var number = Controls.Text(step.Changed ? "!" : (i + 1).ToString(), small ? 11 : 12.5, 800, ink);
        (number.HorizontalAlignment, number.VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center);
        var badge = new Border { Width = size, Height = size, CornerRadius = new(size / 2), Background = back, Child = number, VerticalAlignment = VerticalAlignment.Top };
        var name = new TextBlock { FontSize = 13.5, FontFamily = Ambient.Font(700), FontWeight = Ambient.Weight(700), Foreground = s.Ink, LineHeight = 20, TextWrapping = TextWrapping.Wrap };
        name.Inlines.Add(new Run { Text = step.Name });
        if (step.Changed) name.Inlines.Add(new Run { Text = "  " + (step.Lossy ? Tx.step_lossy : Tx.step_changes), FontSize = 12, Foreground = ink });
        var texts = new StackPanel { Padding = new(0, 0, 0, 10), Children = { name, Controls.Text(step.Value, small ? 13 : 13.5, 500, s.Ink, TextWrapping.Wrap, small ? 17 : 19) } };
        if (step.Detail.Length > 0)
        {
            var detail = Controls.Text(step.Detail, step.IsPath ? small ? 11 : 12 : small ? 12 : 13, 500, s.Muted, TextWrapping.Wrap, small ? 16 : 18);
            if (step.IsPath) detail.FontFamily = Ambient.Mono;
            texts.Children.Add(detail);
        }
        var row = new Grid { ColumnSpacing = gap, ColumnDefinitions = { new() { Width = new(size) }, Controls.Star() }, Children = { badge, texts.At(column: 1) } };
        if (!last) row.Children.Insert(0, new Rectangle { Width = 1.5, Fill = s.Ink, Opacity = .2, Margin = new(0, size, 0, 0), HorizontalAlignment = HorizontalAlignment.Center });
        return row;
    }

    private bool open;
    /// <summary>Qué significa cada nivel, plegado (<c>details</c>). Los de un equipo de la red llegan con DLNA (paso P13).</summary>
    private Border Meanings()
    {
        var body = new StackPanel { Spacing = 9, Margin = new(0, 9, 0, 0), Visibility = open ? Visibility.Visible : Visibility.Collapsed };
        foreach (var (level, name, text) in new[]
        {
            ("ok", Tx.level_requested, Tx.mean_requested), ("ok", Tx.level_verified, Tx.mean_verified), ("warn", Tx.level_processed, Tx.mean_processed), ("warn", Tx.level_dsd_pcm, Tx.mean_dsd_pcm), ("warn", Tx.level_mixed, Tx.mean_mixed), ("bad", Tx.level_altered, Tx.mean_altered),
        })
        {
            var words = Controls.Text("", 13, 500, s.Muted, TextWrapping.Wrap, 19);
            words.Inlines.Add(new Run { Text = name + ". ", FontFamily = Ambient.Font(700), FontWeight = Ambient.Weight(700), Foreground = s.Ink });
            words.Inlines.Add(new Run { Text = text });
            var dot = Controls.LevelDot(s, level);
            dot.VerticalAlignment = VerticalAlignment.Top;
            dot.Margin = level == "warn" ? new(-3, 2, -3, 0) : new(0, 5, 0, 0);
            body.Children.Add(new Grid { ColumnSpacing = 10, ColumnDefinitions = { new() { Width = new(10) }, Controls.Star() }, Children = { dot, words.At(column: 1) } });
        }
        var arrow = new Glyph(open ? Icons.Down : Icons.Chevron, s.Ink, 14);
        var b = new Btn(Controls.Row(6, arrow, Controls.Text(Tx.path_meaning, 13.5, 700, s.Ink)), Tx.path_meaning, null, Role.Toggle) { On = open, HorizontalAlignment = HorizontalAlignment.Left, MinHeight = 22, FocusVisualMargin = new(-3) };
        b.Click += (_, _) => { b.On = open = !open; arrow.Icon = open ? Icons.Down : Icons.Chevron; body.Visibility = open ? Visibility.Visible : Visibility.Collapsed; };
        return new Border { Margin = new(0, 16, 0, 0), Padding = new(16, 12, 16, 12), CornerRadius = new(8), Background = s.Glass, BorderBrush = s.GlassLine, BorderThickness = new(1), Child = new StackPanel { Children = { b, body } } };
    }

    /// <summary>Abre los significados: para las capturas.</summary>
    public void Explain() { open = true; shown = ""; Draw(); }
}
