using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;

namespace Nimbeat.Ui;

/// <summary>Los íconos del prototipo (docs/rediseno/fidelidad/iconos.json), en trazos de 24 × 24. <c>Filled</c>: se rellenan.</summary>
internal sealed record IconData(string Path, bool Filled = false, double Stroke = 1.8);

internal static class Icons
{
    public static readonly IconData Down = new("M6 9l6 6 6-6");
    public static readonly IconData Play = new("M8 5l11 7-11 7z", true);
    public static readonly IconData Pause = new("M9 6v12M15 6v12");
    public static readonly IconData Previous = new("M7 6v12M18 6l-8 6 8 6z");
    public static readonly IconData Next = new("M17 6v12M6 6l8 6-8 6z");
    public static readonly IconData More = new("M12 6h.01M12 12h.01M12 18h.01", Stroke: 3);
    public static readonly IconData Usb = new("M12 3v14M9 6l3-3 3 3M8 11v2l4 3 4-3v-3M12 17a2 2 0 1 0 0 4 2 2 0 0 0 0-4z");
    public static readonly IconData Speaker = new("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM8.5 14a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0zM12 7v.01");
    public static readonly IconData Sliders = new("M6 4v16M12 4v16M18 4v16M3.8 14a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM9.8 8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM15.8 16a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z");
    public static readonly IconData Queue = new("M4 6h11M4 11h11M4 16h7M17 13v7M14 17l3 3 3-3");
    public static readonly IconData Check = new("M5 12l4.5 4.5L19 7");
    public static readonly IconData Info = new("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0zM12 11v5M12 8h.01");
    public static readonly IconData Library = new("M5 4v16M10 4v16M15 4l4 16");
    public static readonly IconData Folder = new("M4 7a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z");
    public static readonly IconData Back = new("M15 6l-6 6 6 6");
    public static readonly IconData Chevron = new("M10 6l6 6-6 6");
    public static readonly IconData Close = new("M6 6l12 12M18 6L6 18");
    public static readonly IconData Copies = new("M10.5 8h6a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1-2.5 2.5h-6A2.5 2.5 0 0 1 8 16.5v-6A2.5 2.5 0 0 1 10.5 8zM15 5H7a2 2 0 0 0-2 2v8");
    public static readonly IconData Download = new("M12 4v11M7 10l5 5 5-5M5 20h14");
    public static readonly IconData Wave = new("M3 12h2M7 9v6M11 5v14M15 8v8M19 11v2");
    public static readonly IconData Plus = new("M12 5v14M5 12h14");
    public static readonly IconData Note = new("M4.2 17.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0zM14.2 15.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0zM9.8 17.5V6l10-2v11.5");

    /// <summary>El ícono dibujado con <paramref name="brush"/>, que puede cambiar de color después.</summary>
    public static Microsoft.UI.Xaml.FrameworkElement Draw(IconData icon, Brush brush, double size = 22)
    {
        var path = new Microsoft.UI.Xaml.Shapes.Path
        {
            Data = (Geometry)XamlBindingHelper.ConvertValue(typeof(Geometry), icon.Path),
            Stroke = brush,
            StrokeThickness = icon.Stroke,
            StrokeStartLineCap = PenLineCap.Round,
            StrokeEndLineCap = PenLineCap.Round,
            StrokeLineJoin = PenLineJoin.Round,
        };
        if (icon.Filled) path.Fill = brush;
        var canvas = new Microsoft.UI.Xaml.Controls.Canvas { Width = 24, Height = 24 };
        canvas.Children.Add(path);
        return new Microsoft.UI.Xaml.Controls.Viewbox { Width = size, Height = size, Child = canvas };
    }
}
