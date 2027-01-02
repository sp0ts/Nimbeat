using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Library;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>Lo que el encabezado necesita de su tabla.</summary>
internal sealed record HeaderSpec
{
    public required Func<TableColumns.Fit> Shape { get; init; }
    public string First { get; init; } = "";
    public string FirstName { get; init; } = "";
    public required string Title { get; init; }
    public required Func<string, string> NameOf { get; init; }
    public Func<Sort>? Sort { get; init; }
    public Action<string>? SortBy { get; init; }
    /// <summary>Por cuáles se puede ordenar; si no se dice, por todas menos las fuentes.</summary>
    public Func<string, bool> Sortable { get; init; } = k => k != "src";
    /// <summary>Abre el panel de columnas.</summary>
    public Action<FrameworkElement>? Choose { get; init; }
    /// <summary>Muestra otros anchos mientras se arrastra, y guarda el de una columna al soltar.</summary>
    public Action<double[]>? Try { get; init; }
    public Action<string, int>? Resize { get; init; }
}

/// <summary>
/// El encabezado de una tabla (<c>.dth</c>), a todo el ancho de la página. Tocar un título ordena; arrastrar el borde de una columna cambia su ancho, y lo que gana una lo pierde la
/// de al lado. Con el teclado: Mayús y las flechas.
/// </summary>
internal sealed partial class TableHeader : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly HeaderSpec spec;
    private readonly Cells cells = new() { Margin = new(12, 0, 12, 0) };
    private string drawn = "";
    private (int At, double X, double Left, double Right, double[] Widths)? sizing;

    public TableHeader(HeaderSpec spec, Brush back, bool lines)
    {
        this.spec = spec;
        Height = Metrics.H(32);
        IsTabStop = false;
        Content = new Border { Child = cells, Background = back, BorderBrush = S.Edge, BorderThickness = new(0, lines ? 1 : 0, 0, 1) };
        ContextRequested += (_, e) => { if (spec.Choose != null) { e.Handled = true; spec.Choose(cells.Children.Count > 0 ? (FrameworkElement)cells.Children[^1] : this); } };
    }

    public Btn? ColumnsButton { get; private set; }

    public void Draw()
    {
        var (fit, sort) = (spec.Shape(), spec.Sort?.Invoke());
        cells.Widths = fit.Widths;
        var key = string.Join(' ', fit.Shown.Select(c => c.Key)) + sort;
        if (key == drawn || fit.Widths.Length == 0) return;
        var focused = cells.Children.OfType<Grid>().SelectMany(g => g.Children).OfType<Btn>().FirstOrDefault(b => b.FocusState == FocusState.Keyboard)?.Tag as string;
        drawn = key;
        cells.Children.Clear();
        var first = Controls.Text(spec.First, 12.5, 600, S.Muted);
        (first.HorizontalAlignment, first.VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center);
        AutomationProperties.SetName(first, spec.FirstName);
        cells.Children.Add(first);
        cells.Children.Add(Cell("title", spec.Title, false, sort, 0));
        for (var i = 0; i < fit.Shown.Count; i++) cells.Children.Add(Cell(fit.Shown[i].Key, spec.NameOf(fit.Shown[i].Key), fit.Shown[i].Right, sort, i + 1));
        var last = new Grid();
        if (spec.Choose != null)
        {
            Btn b = null!;
            b = Controls.Icon(S, Icons.Columns, Tx.ui_cols, () => spec.Choose(b), 28, 14, role: Role.Menu, ink: S.Muted);
            b.HorizontalAlignment = HorizontalAlignment.Right;
            last.Children.Add(b);
            ColumnsButton = b;
        }
        cells.Children.Add(last);
        if (focused != null) cells.Children.OfType<Grid>().SelectMany(g => g.Children).OfType<Btn>().FirstOrDefault(b => b.Tag as string == focused)?.Focus(FocusState.Keyboard);
    }

    private Grid Cell(string key, string title, bool right, Sort? sort, int at)
    {
        var cell = new Grid();
        var on = sort?.By == key;
        var text = Controls.Text(title, 12.5, 600, on ? S.Ink : S.Muted);
        text.VerticalAlignment = VerticalAlignment.Center;
        if (spec.SortBy != null && spec.Sortable(key))
        {
            var row = new Trail { Gap = 4, Children = { text } };
            if (on) row.Children.Add(new Glyph(sort!.Value.Down ? Icons.Down : Icons.Up, S.Ink, 11));
            var b = new Btn(row, title, () => spec.SortBy(key)) { Height = Metrics.H(24), Tag = key, HorizontalAlignment = right ? HorizontalAlignment.Right : HorizontalAlignment.Left, FocusVisualMargin = new(-2) };
            b.Look = x => text.Foreground = on || x.Over ? S.Ink : S.Muted;
            if (on) AutomationProperties.SetItemStatus(b, sort!.Value.Down ? "↓" : "↑");
            b.KeyDown += (_, e) =>
            {
                if (!Keys.Shift || e.Key is not (VirtualKey.Left or VirtualKey.Right) || spec.Resize == null || at == 0) return;
                e.Handled = true;
                spec.Resize(key, (int)Math.Clamp(spec.Shape().Widths[at + 1] + (e.Key == VirtualKey.Right ? 12 : -12), 44, 360));
            };
            cell.Children.Add(b);
        }
        else
        {
            if (right) text.HorizontalAlignment = HorizontalAlignment.Right;
            cell.Children.Add(text);
        }
        if (spec.Resize != null && at > 0) cell.Children.Add(Edge(key, at));
        return cell;
    }

    // El borde izquierdo de una columna.
    private Handle Edge(string key, int at)
    {
        var line = new Microsoft.UI.Xaml.Shapes.Rectangle { Width = 1, Fill = S.Line, HorizontalAlignment = HorizontalAlignment.Center };
        var grip = new Handle(InputSystemCursorShape.SizeWestEast) { Width = 10, Margin = new(-11, 7, 0, 7), HorizontalAlignment = HorizontalAlignment.Left, Children = { line } };
        void Thick(bool on) => (line.Width, line.Fill) = (on ? 2 : 1, on ? S.Ink : S.Line);
        grip.PointerEntered += (_, _) => Thick(true);
        grip.PointerExited += (_, _) => { if (sizing == null) Thick(false); };
        grip.PointerPressed += (_, e) =>
        {
            if (!grip.CapturePointer(e.Pointer)) return;
            e.Handled = true;
            var w = spec.Shape().Widths;
            sizing = (at, e.GetCurrentPoint(this).Position.X, w[at], w[at + 1], [.. w]);
        };
        grip.PointerMoved += (_, e) =>
        {
            if (sizing is not { } s) return;
            var by = Math.Clamp(e.GetCurrentPoint(this).Position.X - s.X, 44 - s.Left, s.Right - 44);
            double[] w = [.. s.Widths];
            (w[s.At], w[s.At + 1]) = (Math.Round(s.Left + by), Math.Round(s.Right - by));
            spec.Try?.Invoke(w);
        };
        void End()
        {
            if (sizing is not { } s) return;
            sizing = null;
            Thick(false);
            var (now, shown) = (spec.Shape(), spec.Shape().Shown);
            if (s.At > 1) spec.Resize!(shown[s.At - 2].Key, (int)now.Widths[s.At]);
            spec.Resize!(key, (int)now.Widths[s.At + 1]);
        }
        grip.PointerReleased += (_, e) => { End(); grip.ReleasePointerCapture(e.Pointer); };
        grip.PointerCaptureLost += (_, _) => End();
        return grip;
    }
}
