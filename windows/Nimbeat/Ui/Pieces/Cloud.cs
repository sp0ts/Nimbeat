using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Data;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// La nube de fuentes (<c>cloud</c>): un círculo por fuente, translúcido y del tamaño de sus canciones, encimados; punteado si no hay conexión. Sin fuentes, el contorno de una nube.
/// </summary>
internal static class Cloud
{
    // Los lugares de la maqueta para las primeras; las que siguen van alrededor.
    private static readonly (double X, double Y)[] Spots = [(130, 66), (170, 104), (186, 58), (92, 102), (222, 108), (60, 60), (236, 62), (130, 128)];

    /// <param name="names">Con el nombre de las grandes.</param>
    public static FrameworkElement Draw(Scheme s, IReadOnlyList<SourceRow> sources, double width, bool names = false)
    {
        if (sources.Count == 0)
        {
            var empty = new Microsoft.UI.Xaml.Shapes.Path { Data = Icons.Shape("M86 118a30 30 0 0 1 6-59 44 44 0 0 1 84-8 32 32 0 0 1 40 67z"), Stroke = s.Ink, StrokeThickness = 2, StrokeDashArray = [3, 3], Opacity = .55 };
            return new Viewbox { Width = width, Child = new Canvas { Width = 300, Height = 152, Children = { empty } } };
        }
        var most = Math.Max(1, sources.Max(x => x.Files));
        var circles = sources.Take(Spots.Length).OrderByDescending(x => x.Files).Select((x, i) => (Source: x, Spots[i].X, Spots[i].Y, R: 18 + 28 * Math.Sqrt((double)x.Files / most))).ToList();
        var (x0, x1, y0, y1) = (circles.Min(c => c.X - c.R), circles.Max(c => c.X + c.R), circles.Min(c => c.Y - c.R), circles.Max(c => c.Y + c.R));
        var (w, h) = (Math.Max(200, x1 - x0 + 8), Math.Max(136, y1 - y0 + 8));
        var (left, top) = ((x0 + x1 - w) / 2, (y0 + y1 - h) / 2);
        var canvas = new Canvas { Width = w, Height = h };
        foreach (var c in circles)
        {
            var gone = c.Source.LastError != null;
            var e = new Ellipse { Width = c.R * 2, Height = c.R * 2 };
            if (gone) (e.Stroke, e.StrokeThickness, e.StrokeDashArray, e.Opacity) = (s.Ink, 1.6, [3, 3], .6);
            else e.Fill = new SolidColorBrush(LibraryData.ColorOf(c.Source)) { Opacity = Ambient.Dark ? .42 : .52 };
            Canvas.SetLeft(e, c.X - c.R - left);
            Canvas.SetTop(e, c.Y - c.R - top);
            canvas.Children.Add(e);
        }
        if (names)
            foreach (var c in circles.Where(c => c.R >= 30))
            {
                var t = Controls.Text(LibraryData.NameOf(c.Source), 12, 700, s.Ink);
                (t.Width, t.TextAlignment) = (c.R * 2, TextAlignment.Center);
                Canvas.SetLeft(t, c.X - c.R - left);
                Canvas.SetTop(t, c.Y - 8 - top);
                canvas.Children.Add(t);
            }
        var box = new Viewbox { Width = width, Child = canvas };
        AutomationProperties.SetName(box, Tx.cloud_x(string.Join(", ", sources.Select(x => $"{LibraryData.NameOf(x)} {Fmt.Number(x.Files)}"))));
        return box;
    }
}
