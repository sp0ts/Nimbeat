using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Texts;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>Los paneles que flotan junto a un botón: filtros, columnas, volumen, sonido y la explicación del botón «i».</summary>
internal static class Floating
{
    private static Scheme S => Ambient.App;
    /// <summary>Lo que flota ahora, panel o diálogo: los avisos se corren para no taparlo.</summary>
    public static List<FrameworkElement> Open { get; } = [];

    public static FlyoutPlacementMode Side(FrameworkElement by)
    {
        var x = by.TransformToVisual(null).TransformPoint(new(by.ActualWidth / 2, 0)).X;
        return x > by.XamlRoot.Size.Width / 2 ? FlyoutPlacementMode.BottomEdgeAlignedRight : FlyoutPlacementMode.BottomEdgeAlignedLeft;
    }

    /// <summary>Abre un panel con <paramref name="content"/>. Se cierra con Esc, con un clic afuera o con lo que devuelve.</summary>
    public static Flyout Show(FrameworkElement by, string label, double width, FrameworkElement content)
    {
        AutomationProperties.SetName(content, label);
        content.Width = Math.Min(width, by.XamlRoot.Size.Width - 24);
        var style = new Style(typeof(FlyoutPresenter));
        foreach (var (what, value) in new (DependencyProperty, object)[]
        {
            (Control.BackgroundProperty, Controls.Float), (Control.BorderBrushProperty, S.Line), (Control.BorderThicknessProperty, new Thickness(1)), (Control.PaddingProperty, new Thickness(0)),
            (Control.CornerRadiusProperty, new CornerRadius(8)), (FrameworkElement.MinWidthProperty, 0.0), (FrameworkElement.MinHeightProperty, 0.0), (FrameworkElement.MaxWidthProperty, 900.0),
            (FrameworkElement.MaxHeightProperty, Math.Max(200, by.XamlRoot.Size.Height - 60)), (ScrollViewer.VerticalScrollModeProperty, ScrollMode.Disabled), (ScrollViewer.VerticalScrollBarVisibilityProperty, ScrollBarVisibility.Disabled),
            (ScrollViewer.HorizontalScrollModeProperty, ScrollMode.Disabled), (ScrollViewer.HorizontalScrollBarVisibilityProperty, ScrollBarVisibility.Disabled),
        }) style.Setters.Add(new Setter(what, value));
        var panel = new Flyout { Content = content, FlyoutPresenterStyle = style, ShouldConstrainToRootBounds = true, Placement = Side(by), AreOpenCloseAnimationsEnabled = Motion.On };
        panel.Opened += (_, _) => Open.Add(content);
        panel.Closed += (_, _) => Open.Remove(content);
        panel.ShowAt(by);
        return panel;
    }

    /// <summary>La explicación tras el botón «i».</summary>
    public static void Info(FrameworkElement by, string text)
    {
        Flyout? panel = null;
        var ok = Controls.Second(S, null, Tx.got_it, () => panel?.Hide(), small: true);
        (ok.HorizontalAlignment, ok.Margin) = (HorizontalAlignment.Right, new(0, 12, 0, 0));
        panel = Show(by, Tx.info, 320, new StackPanel { Padding = new(16), Children = { Controls.Text(text, 13.5, 500, S.Ink, TextWrapping.Wrap, 20), ok } });
    }
}

/// <summary>
/// Lo que se desplaza dentro de un panel o un diálogo (<c>fitPanels</c>): si no cabe, termina en una fila entera, nunca a mitad de una línea, y una flecha dice que queda
/// algo más abajo.
/// </summary>
internal sealed partial class Fitted : Panel
{
    private const double Line = 14;
    private readonly ScrollViewer scroller;
    private readonly Btn more;
    private double given, limit = double.PositiveInfinity, fittedFor = -1;

    public Fitted(FrameworkElement content, Thickness padding = default)
    {
        var s = Ambient.App;
        content.Margin = padding;
        scroller = new ScrollViewer { Content = content, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        more = new Btn(new Glyph(Icons.Down, s.Ink, 15), Tx.see_more, () => scroller.ChangeView(null, scroller.VerticalOffset + scroller.ViewportHeight * .8, null, !Motion.On))
        {
            Width = 40, Height = 26, CornerRadius = new(13), BorderBrush = s.Line, BorderThickness = new(1), Visibility = Visibility.Collapsed, Alone = true,
        };
        more.Fill(s.Sheet, s.Sheet);
        Children.Add(scroller);
        Children.Add(more);
        scroller.ViewChanged += (_, _) => ShowMore();
        scroller.SizeChanged += (_, _) => Fit();
        content.SizeChanged += (_, _) => { fittedFor = -1; Fit(); };
    }

    public ScrollViewer Scroller => scroller;

    protected override Size MeasureOverride(Size available)
    {
        if (available.Height != given) (given, limit, fittedFor) = (available.Height, double.PositiveInfinity, -1);
        scroller.Measure(new(available.Width, double.PositiveInfinity));
        var all = scroller.DesiredSize.Height;
        var cut = all > given + 1;
        var height = cut ? Math.Min(given - Line, limit) : all;
        scroller.Measure(new(available.Width, height));
        more.Measure(new(40, 26));
        return new(scroller.DesiredSize.Width, cut ? height + Line : height);
    }

    protected override Size ArrangeOverride(Size final)
    {
        var cut = scroller.DesiredSize.Height < final.Height - 1 && given < double.PositiveInfinity && scroller.ExtentHeight > final.Height;
        scroller.Arrange(new(0, 0, final.Width, Math.Min(final.Height, scroller.DesiredSize.Height)));
        more.Arrange(new(final.Width / 2 - 20, final.Height - (cut ? Line : Line) + 1, 40, 26));
        return final;
    }

    // Con todo ya en su lugar se sabe dónde termina cada fila.
    private void Fit()
    {
        ShowMore();
        if (scroller.ExtentHeight <= scroller.ViewportHeight + 1 || given == fittedFor || double.IsPositiveInfinity(given)) return;
        fittedFor = given;
        var (room, pieces) = (given - Line, new List<(double Top, double Bottom)>());
        Collect((FrameworkElement)scroller.Content, pieces);
        var small = pieces.Where(p => p.Bottom - p.Top < room * .6).ToList();
        var end = room;
        while (small.Where(p => p.Top < end - 1 && p.Bottom > end + 1).OrderBy(p => p.Top).Cast<(double Top, double)?>().FirstOrDefault() is { } split) end = split.Top;
        var last = small.Where(p => p.Bottom <= end + 1).Select(p => p.Bottom).DefaultIfEmpty(0).Max();
        if (last > room * .45 && last + 1 < room) { limit = last + 1; InvalidateMeasure(); }
    }

    private void Collect(FrameworkElement e, List<(double, double)> into)
    {
        if (e.ActualHeight > 0 && e is TextBlock or Btn or Slider or TextBox or Border)
        {
            var top = e.TransformToVisual((UIElement)scroller.Content).TransformPoint(new(0, ((FrameworkElement)scroller.Content).Margin.Top)).Y;
            into.Add((top, top + e.ActualHeight));
        }
        if (e is Btn or TextBlock) return;
        for (var i = 0; i < VisualTreeHelper.GetChildrenCount(e); i++) if (VisualTreeHelper.GetChild(e, i) is FrameworkElement c) Collect(c, into);
    }

    private void ShowMore() =>
        more.Visibility = scroller.ExtentHeight - scroller.ViewportHeight - scroller.VerticalOffset > 6 ? Visibility.Visible : Visibility.Collapsed;
}
