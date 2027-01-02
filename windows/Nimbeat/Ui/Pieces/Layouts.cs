using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>
/// Lo común a las listas: crear solo lo que se ve y, cuando llegan otros datos, soltarlo todo para dibujarlo de nuevo. <see cref="ItemsRepeater"/> no lo hace solo: con otro
/// <c>ItemsSource</c> seguía mostrando las filas de antes, porque le devuelve al diseño las que ya tenía.
/// </summary>
internal abstract partial class FreshLayout : VirtualizingLayout
{
    private readonly List<UIElement> held = [];   // las de la última medida; las que no se piden, las recoge ItemsRepeater

    protected void Hold(VirtualizingLayoutContext context, int first, int last, Func<int, Size> size)
    {
        held.Clear();
        for (var i = first; i <= last; i++)
        {
            var e = context.GetOrCreateElementAt(i);
            e.Measure(size(i));
            held.Add(e);
        }
    }

    protected override void OnItemsChangedCore(VirtualizingLayoutContext context, object source, System.Collections.Specialized.NotifyCollectionChangedEventArgs args)
    {
        foreach (var e in held) context.RecycleElement(e);
        held.Clear();
        base.OnItemsChangedCore(context, source, args);
    }

    protected override void UninitializeForContextCore(VirtualizingLayoutContext context) { held.Clear(); base.UninitializeForContextCore(context); }
}

/// <summary>
/// Las filas de una tabla, una bajo otra, cada una con su alto. Solo existen las que se ven. Como los altos se conocen de antemano, el largo de la lista y el lugar
/// de cada fila son exactos: se puede ir a cualquiera, y volver a donde se estaba.
/// </summary>
internal sealed partial class RowsLayout : FreshLayout
{
    private double[] tops = [0];   // el comienzo de cada fila y, al final, el largo entero

    public void Set(IReadOnlyList<double> heights)
    {
        tops = new double[heights.Count + 1];
        for (var i = 0; i < heights.Count; i++) tops[i + 1] = tops[i] + heights[i];
        InvalidateMeasure();
    }

    public double Top(int index) => tops[Math.Clamp(index, 0, tops.Length - 1)];
    public double Height(int index) => index + 1 < tops.Length ? tops[index + 1] - tops[index] : 0;
    public double Length => tops[^1];
    /// <summary>La fila que está a esa altura.</summary>
    public int At(double y)
    {
        var i = Array.BinarySearch(tops, y);
        return Math.Clamp(i < 0 ? ~i - 1 : i, 0, Math.Max(0, tops.Length - 2));
    }

    private (int First, int Last) Seen(VirtualizingLayoutContext c)
    {
        var (area, count) = (c.RealizationRect, Math.Min(c.ItemCount, tops.Length - 1));
        return count == 0 || area.Height <= 0 ? (0, -1) : (At(Math.Max(0, area.Top)), Math.Min(count - 1, At(Math.Max(0, area.Bottom))));
    }

    protected override Size MeasureOverride(VirtualizingLayoutContext context, Size available)
    {
        var (first, last) = Seen(context);
        Hold(context, first, last, i => new(available.Width, Height(i)));
        return new(double.IsInfinity(available.Width) ? 0 : available.Width, Length);
    }

    protected override Size ArrangeOverride(VirtualizingLayoutContext context, Size final)
    {
        var (first, last) = Seen(context);
        for (var i = first; i <= last; i++) context.GetOrCreateElementAt(i).Arrange(new(0, tops[i], final.Width, Height(i)));
        return final;
    }
}

/// <summary>Una cuadrícula: tantas columnas como quepan, todas del mismo ancho, con la portada cuadrada y su texto debajo (<c>.tiles</c>).</summary>
/// <param name="least">El ancho mínimo de una portada.</param>
/// <param name="words">El alto del texto.</param>
internal sealed partial class TilesLayout(double least, double gapX, double gapY, double words) : FreshLayout
{
    public int Columns { get; private set; } = 1;
    public double Side { get; private set; } = 100;
    private double Step => Side + words + gapY;
    public double Top(int index) => index / Columns * Step;
    public double Height => Side + words;

    private double Fit(double width, int count)
    {
        Columns = Math.Max(1, (int)((width + gapX) / (least + gapX)));
        Side = Math.Max(1, (width - gapX * (Columns - 1)) / Columns);
        var rows = (count + Columns - 1) / Columns;
        return rows == 0 ? 0 : rows * Step - gapY;
    }

    private (int First, int Last) Seen(VirtualizingLayoutContext c)
    {
        if (c.ItemCount == 0 || c.RealizationRect.Height <= 0) return (0, -1);
        return ((int)Math.Max(0, Math.Floor(c.RealizationRect.Top / Step)) * Columns, Math.Min(c.ItemCount - 1, ((int)Math.Floor(Math.Max(0, c.RealizationRect.Bottom) / Step) + 1) * Columns - 1));
    }

    protected override Size MeasureOverride(VirtualizingLayoutContext context, Size available)
    {
        var width = double.IsInfinity(available.Width) ? 0 : available.Width;
        var all = Fit(width, context.ItemCount);
        var (first, last) = Seen(context);
        Hold(context, first, last, _ => new(Side, Height));
        return new(width, all);
    }

    protected override Size ArrangeOverride(VirtualizingLayoutContext context, Size final)
    {
        var (first, last) = Seen(context);
        for (var i = first; i <= last; i++) context.GetOrCreateElementAt(i).Arrange(new(i % Columns * (Side + gapX), Top(i), Side, Height));
        return final;
    }
}

/// <summary>Las celdas de una fila, con los anchos que comparten todas las filas de su tabla y el encabezado.</summary>
internal sealed partial class Cells : Panel
{
    private double[] widths = [];
    public double[] Widths { get => widths; set { widths = value; InvalidateMeasure(); } }
    public double Gap { get; set; } = Library.TableColumns.Gap;
    public double Side { get; set; } = Library.TableColumns.Side;

    protected override Size MeasureOverride(Size available)
    {
        var (i, x, tall) = (0, Side * 2, 0.0);
        foreach (var c in Children)
        {
            var w = i < widths.Length ? widths[i] : 0;
            c.Measure(new(w, available.Height));
            tall = Math.Max(tall, c.DesiredSize.Height);
            x += w + (i++ > 0 ? Gap : 0);
        }
        return new(x, double.IsInfinity(available.Height) ? tall : available.Height);
    }

    protected override Size ArrangeOverride(Size final)
    {
        var (i, x) = (0, Side);
        foreach (var c in Children)
        {
            var w = i < widths.Length ? widths[i] : 0;
            c.Arrange(new(x, 0, w, final.Height));
            x += w + Gap;
            i++;
        }
        return final;
    }
}

/// <summary>Un texto que se corta si no cabe, con lo que siempre se ve a su lado: el título de una canción y sus marcas.</summary>
internal sealed partial class Trail : Panel
{
    public double Gap { get; set; } = 7;
    /// <summary>Lo que se corta; si no se dice, lo primero.</summary>
    public UIElement? Flexible { get; set; }

    protected override Size MeasureOverride(Size available)
    {
        var (flexible, rest, tall) = (Flexible ?? Children.FirstOrDefault(), 0.0, 0.0);
        if (flexible == null) return new();
        foreach (var c in Children)
        {
            if (c == flexible) continue;
            c.Measure(new(double.PositiveInfinity, available.Height));
            if (c.DesiredSize.Width > 0) rest += c.DesiredSize.Width + Gap;
            tall = Math.Max(tall, c.DesiredSize.Height);
        }
        flexible.Measure(new(Math.Max(0, available.Width - rest), available.Height));
        return new(Math.Min(available.Width, flexible.DesiredSize.Width + rest), Math.Max(tall, flexible.DesiredSize.Height));
    }

    protected override Size ArrangeOverride(Size final)
    {
        var x = 0.0;
        foreach (var c in Children)
        {
            var (w, h) = (c.DesiredSize.Width, Math.Min(final.Height, c.DesiredSize.Height));
            c.Arrange(new(x, (final.Height - h) / 2, w, h));
            if (w > 0) x += w + Gap;
        }
        return final;
    }
}

/// <summary>Pone lo que no cabe en la fila siguiente: los filtros.</summary>
internal sealed partial class Wrap : Panel
{
    public double Gap { get; set; } = 6;

    protected override Size MeasureOverride(Size available)
    {
        foreach (var c in Children) c.Measure(new(available.Width, double.PositiveInfinity));
        return Place(available.Width, null);
    }

    protected override Size ArrangeOverride(Size final) { Place(final.Width, (c, r) => c.Arrange(r)); return final; }

    private Size Place(double width, Action<UIElement, Rect>? put)
    {
        var (x, y, tall, wide) = (0.0, 0.0, 0.0, 0.0);
        foreach (var c in Children)
        {
            var s = c.DesiredSize;
            if (x > 0 && x + s.Width > width) (x, y, tall) = (0, y + tall + Gap, 0);
            put?.Invoke(c, new(x, y, s.Width, s.Height));
            (x, tall, wide) = (x + s.Width + Gap, Math.Max(tall, s.Height), Math.Max(wide, x + s.Width));
        }
        return new(wide, y + tall);
    }
}

/// <summary>Lo que se toma con el mouse para mover o ajustar: cambia el puntero.</summary>
internal sealed partial class Handle : Grid
{
    public Handle(InputSystemCursorShape shape)
    {
        ProtectedCursor = InputSystemCursor.Create(shape);
        Background = Ambient.None;
    }
}
