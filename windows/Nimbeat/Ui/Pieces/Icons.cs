using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;

namespace Nimbeat.Ui;

/// <summary>Un ícono en trazos de 24 × 24. <c>Filled</c>: se rellena.</summary>
internal sealed record IconData(string Path, bool Filled = false, double Stroke = 1.8);

/// <summary>Los íconos de la maqueta (<c>codigo/iconos.js</c>), con sus formas pasadas a trazos.</summary>
internal static class Icons
{
    public static readonly IconData Menu = new("M4 7h16M4 12h16M4 17h16");
    public static readonly IconData Grid = new("M5 4h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1 -1 1h-4.5a1 1 0 0 1 -1 -1v-4.5a1 1 0 0 1 1 -1zM14.5 4h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1 -1 1h-4.5a1 1 0 0 1 -1 -1v-4.5a1 1 0 0 1 1 -1zM5 13.5h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1 -1 1h-4.5a1 1 0 0 1 -1 -1v-4.5a1 1 0 0 1 1 -1zM14.5 13.5h4.5a1 1 0 0 1 1 1v4.5a1 1 0 0 1 -1 1h-4.5a1 1 0 0 1 -1 -1v-4.5a1 1 0 0 1 1 -1z");
    public static readonly IconData Rows = new("M4 6h16M4 10h16M4 14h16M4 18h16");
    public static readonly IconData Columns = new("M5.5 5h13a1.5 1.5 0 0 1 1.5 1.5v11a1.5 1.5 0 0 1 -1.5 1.5h-13a1.5 1.5 0 0 1 -1.5 -1.5v-11a1.5 1.5 0 0 1 1.5 -1.5zM9.5 5v14M14.5 5v14");
    public static readonly IconData SidePanel = new("M5 5h14a1.5 1.5 0 0 1 1.5 1.5v11a1.5 1.5 0 0 1 -1.5 1.5h-14a1.5 1.5 0 0 1 -1.5 -1.5v-11a1.5 1.5 0 0 1 1.5 -1.5zM14.5 5v14");
    public static readonly IconData Expand = new("M14 4h6v6M10 20H4v-6M20 4l-7 7M4 20l7-7");
    public static readonly IconData Disc = new("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM9.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z");
    public static readonly IconData Gear = new("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0zM12 3.5v2.4M12 18.1v2.4M3.5 12h2.4M18.1 12h2.4M6 6l1.7 1.7M16.3 16.3L18 18M18 6l-1.7 1.7M7.7 16.3L6 18");
    public static readonly IconData Down = new("M6 9l6 6 6-6");
    public static readonly IconData Heart = new("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z");
    public static readonly IconData HeartFilled = new("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", true);
    public static readonly IconData Shuffle = new("M4 7h3l10 10h3M4 17h3l3-3M14 10l3-3h3M18 5l2 2-2 2M18 15l2 2-2 2");
    public static readonly IconData Previous = new("M7 6v12M18 6l-8 6 8 6z");
    public static readonly IconData Next = new("M17 6v12M6 6l8 6-8 6z");
    public static readonly IconData Repeat = new("M5 11V9a2 2 0 0 1 2-2h11l-3-3M19 13v2a2 2 0 0 1-2 2H6l3 3");
    /// <summary>Con el «1» que la maqueta pone encima.</summary>
    public static readonly IconData RepeatOne = new("M5 11V9a2 2 0 0 1 2-2h11l-3-3M19 13v2a2 2 0 0 1-2 2H6l3 3M11.2 10.6l1.4-1.1v5");
    public static readonly IconData Pause = new("M9 6v12M15 6v12");
    public static readonly IconData Play = new("M8 5l11 7-11 7z", true);
    public static readonly IconData Home = new("M4 11l8-7 8 7v9h-5v-6H9v6H4z");
    public static readonly IconData Library = new("M5 4v16M10 4v16M15 4l4 16");
    public static readonly IconData Search = new("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4");
    public static readonly IconData Filter = new("M4 7h16M7 12h10M10 17h4");
    public static readonly IconData User = new("M8.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0zM5 20a7 7 0 0 1 14 0");
    public static readonly IconData Lyrics = new("M5 6h14M5 10h14M5 14h9M5 18h6");
    public static readonly IconData Queue = new("M4 6h11M4 11h11M4 16h7M17 13v7M14 17l3 3 3-3");
    public static readonly IconData Sliders = new("M6 4v16M12 4v16M18 4v16M3.8 14a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM9.8 8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM15.8 16a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z");
    public static readonly IconData Usb = new("M12 3v14M9 6l3-3 3 3M8 11v2l4 3 4-3v-3M12 17a2 2 0 1 0 0 4 2 2 0 0 0 0-4z");
    public static readonly IconData Bluetooth = new("M7 7l10 10-5 4V3l5 4L7 17");
    public static readonly IconData Cloud = new("M7 18a4 4 0 0 1-.6-8A6 6 0 0 1 18 9a4.5 4.5 0 0 1-.5 9z");
    public static readonly IconData Download = new("M12 4v11M7 10l5 5 5-5M5 20h14");
    public static readonly IconData Clock = new("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0zM12 8v4l3 2");
    public static readonly IconData Info = new("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0zM12 11v5M12 8h.01");
    public static readonly IconData Chevron = new("M10 6l6 6-6 6");
    public static readonly IconData Back = new("M15 6l-6 6 6 6");
    public static readonly IconData Palette = new("M12 4a8 8 0 1 0 0 16c1.2 0 1.6-.9 1.2-1.8-.5-1 .1-2.2 1.3-2.2H17a3 3 0 0 0 3-3A8 8 0 0 0 12 4z");
    public static readonly IconData Wrench = new("M14.5 5.5a4 4 0 0 0 4.8 4.8L12 17.6 9.4 20a1.8 1.8 0 0 1-2.6-2.6L9.2 15l7.2-7.3");
    public static readonly IconData Check = new("M5 12l4.5 4.5L19 7");
    public static readonly IconData More = new("M12 6h.01M12 12h.01M12 18h.01", Stroke: 3);
    public static readonly IconData Plus = new("M12 5v14M5 12h14");
    public static readonly IconData Close = new("M6 6l12 12M18 6L6 18");
    public static readonly IconData Folder = new("M4 7a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z");
    public static readonly IconData Server = new("M6 4h12a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2zM6 13h12a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2zM8 7.5h.01M8 16.5h.01");
    public static readonly IconData Wave = new("M3 12h2M7 9v6M11 5v14M15 8v8M19 11v2");
    public static readonly IconData Drag = new("M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01", Stroke: 3);
    public static readonly IconData Link = new("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1");
    public static readonly IconData Refresh = new("M20 11a8 8 0 0 0-14-4.5L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4.5l2-2.5M20 20v-5h-5");
    public static readonly IconData Globe = new("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0zM4 12h16M12 4a12 12 0 0 1 0 16M12 4a12 12 0 0 0 0 16");
    public static readonly IconData Lock = new("M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-5a2 2 0 0 1 2 -2zM8 11V8a4 4 0 0 1 8 0v3");
    public static readonly IconData Trash = new("M5 7h14M10 7V5h4v2M7 7l1 13h8l1-13");
    public static readonly IconData Speaker = new("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2zM8.5 14a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0zM12 7v.01");
    public static readonly IconData Volume = new("M4 9.5h3l5-4v13l-5-4H4zM15.5 9.5a3.6 3.6 0 0 1 0 5M18 7a7 7 0 0 1 0 10");
    public static readonly IconData Muted = new("M4 9.5h3l5-4v13l-5-4H4zM16 9.5l5 5M21 9.5l-5 5");
    public static readonly IconData Phones = new("M4 15v-3a8 8 0 0 1 16 0v3M4.6 14h1.3a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-1.3a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6zM18.1 14h1.3a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-1.3a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6z");
    public static readonly IconData Network = new("M4 11a11 11 0 0 1 16 0M7 14.2a7 7 0 0 1 10 0M10 17.2a3 3 0 0 1 4 0M12 20h.01");
    public static readonly IconData Computer = new("M5.3 4.5h13.4a1.8 1.8 0 0 1 1.8 1.8v7.9a1.8 1.8 0 0 1 -1.8 1.8h-13.4a1.8 1.8 0 0 1 -1.8 -1.8v-7.9a1.8 1.8 0 0 1 1.8 -1.8zM9 20h6M12 16v4");
    public static readonly IconData Up = new("M6 15l6-6 6 6");
    public static readonly IconData Edit = new("M5 19l1-4L16 5l3 3L9 18z");
    public static readonly IconData Copies = new("M10.5 8h6a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1 -2.5 2.5h-6a2.5 2.5 0 0 1 -2.5 -2.5v-6a2.5 2.5 0 0 1 2.5 -2.5zM15 5H7a2 2 0 0 0-2 2v8");
    public static readonly IconData External = new("M14 5h5v5M19 5l-8 8M11 6H7a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h9a2 2 0 0 0 2-2v-4");
    public static readonly IconData Keyboard = new("M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM7 10h.01M11 10h.01M15 10h.01M8 14h8");
    public static readonly IconData Windows = new("M4 5h7v6.5H4zM13 5h7v6.5h-7zM4 13.5h7V20H4zM13 13.5h7V20h-7z");
    public static readonly IconData Drive = new("M5.5 7h13a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2zM16.5 13h.01M7 13h5");
    public static readonly IconData Text = new("M5 7V5h14v2M12 5v14M9.5 19h5");
    public static readonly IconData Note = new("M4.2 17.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0zM14.2 15.5a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0zM9.8 17.5V6l10-2v11.5");
    public static readonly IconData Star = new("M12 4l2.4 5 5.5.7-4 3.8 1 5.4L12 16.3 7.1 18.9l1-5.4-4-3.8 5.5-.7z");
    public static readonly IconData Group = new("M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01");
    public static readonly IconData Undo = new("M8 5L4 9l4 4M4 9h9a6 6 0 0 1 0 12H9");

    /// <summary>La marca de Nimbeat: tres círculos translúcidos y la onda, de 120 × 120 (<c>mark</c>).</summary>
    public static Canvas Mark(double size, Brush ink)
    {
        var box = new Canvas { Width = size, Height = size };
        void Draw(string path, Brush? fill, Brush? stroke) => box.Children.Add(new Microsoft.UI.Xaml.Shapes.Path
        {
            Data = Shape(path), Fill = fill, Stroke = stroke, StrokeThickness = stroke == null ? 0 : 5, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round,
            RenderTransform = new ScaleTransform { ScaleX = size / 120, ScaleY = size / 120 },
        });
        Draw("M18 62a28 28 0 1 0 56 0a28 28 0 1 0 -56 0z", new SolidColorBrush(Ambient.Rgb(0xC23B22, .62)), null);
        Draw("M40 52a32 32 0 1 0 64 0a32 32 0 1 0 -64 0z", new SolidColorBrush(Ambient.Rgb(0x1F5FD1, .55)), null);
        Draw("M44 78a22 22 0 1 0 44 0a22 22 0 1 0 -44 0z", new SolidColorBrush(Ambient.Rgb(0x1A7A43, .6)), null);
        Draw("M14 70h22l6-16 8 30 8-40 8 34 6-8h34", null, ink);
        AutomationProperties.SetAccessibilityView(box, AccessibilityView.Raw);
        return box;
    }

    public static Geometry Shape(string path) => (Geometry)XamlBindingHelper.ConvertValue(typeof(Geometry), path);
}

/// <summary>Un ícono en pantalla. Se le puede cambiar el dibujo y el pincel sin volver a crearlo.</summary>
internal sealed partial class Glyph : Canvas
{
    private readonly Microsoft.UI.Xaml.Shapes.Path path = new() { StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round };
    private IconData icon;
    private Brush brush;

    public Glyph(IconData icon, Brush brush, double size = 18)
    {
        (this.icon, this.brush) = (icon, brush);
        (Width, Height, IsHitTestVisible) = (size, size, false);
        (HorizontalAlignment, VerticalAlignment) = (Microsoft.UI.Xaml.HorizontalAlignment.Center, Microsoft.UI.Xaml.VerticalAlignment.Center);
        path.RenderTransform = new ScaleTransform { ScaleX = size / 24, ScaleY = size / 24 };
        AutomationProperties.SetAccessibilityView(this, AccessibilityView.Raw);
        Children.Add(path);
        Draw();
    }

    public IconData Icon { get => icon; set { if (icon != value) { icon = value; Draw(); } } }
    public Brush Brush { get => brush; set { if (!ReferenceEquals(brush, value)) { brush = value; Paint(); } } }

    private void Draw()
    {
        path.Data = Icons.Shape(icon.Path);
        path.StrokeThickness = icon.Stroke;
        Paint();
    }

    private void Paint() => (path.Stroke, path.Fill) = (brush, icon.Filled ? brush : null);
}
