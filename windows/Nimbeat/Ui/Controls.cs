using Microsoft.UI;
using Microsoft.UI.Composition;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Animation;
using Microsoft.UI.Xaml.Shapes;
using Windows.UI;

namespace Nimbeat.Ui;

/// <summary>Las piezas comunes de la interfaz, con las medidas del prototipo.</summary>
internal static class Controls
{
    public static TextBlock Text(string text, double size, int weight, Brush color, TextWrapping wrap = TextWrapping.NoWrap) => new()
    {
        Text = text, FontSize = size, Foreground = color, FontFamily = Ambient.Font(weight), FontWeight = Ambient.Weight(weight),
        TextWrapping = wrap, TextTrimming = TextTrimming.CharacterEllipsis,
    };

    /// <summary>Un botón de vidrio (`.pg`). <paramref name="label"/> es lo que lee el lector de pantalla y el globo.</summary>
    public static Button Glass(Scheme s, UIElement content, string label, Action click, double height = 44, double? width = null,
        Brush? fill = null, Brush? hover = null)
    {
        var b = Bare(content, label, click, height, width, fill ?? s.Glass, hover ?? s.GlassHover);
        b.BorderThickness = new Thickness(1);
        Recolor(b, "ButtonBorderBrush", s.GlassLine, s.GlassLine);
        b.BorderBrush = s.GlassLine;
        return b;
    }

    /// <summary>Un botón sin fondo, que se aclara al pasar el mouse.</summary>
    public static Button Plain(Scheme s, UIElement content, string label, Action click, double height = 52, double? width = null) =>
        Bare(content, label, click, height, width ?? height, new SolidColorBrush(Colors.Transparent), s.Glass);

    /// <summary>El botón principal, relleno de tinta.</summary>
    public static Button Solid(Scheme s, UIElement content, string label, Action click, double height = 48, double? width = null)
    {
        var b = Bare(content, label, click, height, width, s.Ink, s.Ink);
        b.PointerEntered += (_, _) => b.Opacity = 0.9;
        b.PointerExited += (_, _) => b.Opacity = 1;
        return b;
    }

    /// <summary>El botón chico de las páginas (`.btn.sec.small`): 30 de alto y esquinas de 4, con ícono o sin él.</summary>
    public static Button Small(Scheme s, IconData? icon, string text, Action click)
    {
        var label = Text(text, 13, 700, s.Ink);
        var b = Glass(s, icon == null ? label : IconText(icon, label, s.Ink, 16), text, click, 30);
        (b.CornerRadius, b.Padding) = (new CornerRadius(4), new Thickness(12, 0, 12, 0));
        ToolTipService.SetToolTip(b, null);   // ya lo dice el botón
        return b;
    }

    /// <summary>Un texto que se toca (`.link`).</summary>
    public static Button Link(Scheme s, TextBlock text, Action click)
    {
        var b = Bare(text, text.Text, click, 26, double.NaN, new SolidColorBrush(Colors.Transparent), s.Glass);
        (b.CornerRadius, b.Padding) = (new CornerRadius(6), new Thickness(6, 0, 6, 0));
        ToolTipService.SetToolTip(b, null);
        return b;
    }

    private static Button Bare(UIElement content, string label, Action click, double height, double? width, Brush rest, Brush hover)
    {
        var b = new Button
        {
            Content = content, Height = height, MinWidth = 0, CornerRadius = new CornerRadius(double.IsNaN(height) ? 16 : height / 2), BorderThickness = new Thickness(0),
            Padding = width == null ? new Thickness(16, 0, 16, 0) : new Thickness(0), Background = rest,
            HorizontalContentAlignment = HorizontalAlignment.Center, VerticalContentAlignment = VerticalAlignment.Center,
        };
        if (width is { } w) b.Width = w;
        Recolor(b, "ButtonBackground", rest, hover);
        AutomationProperties.SetName(b, label);
        ToolTipService.SetToolTip(b, label);
        b.Click += (_, _) => click();
        return b;
    }

    // La plantilla de WinUI toma de aquí los colores al pasar el mouse y al presionar. Solo antes de mostrar el botón.
    private static void Recolor(Button b, string key, Brush rest, Brush hover)
    {
        b.Resources[key] = rest;
        b.Resources[key + "PointerOver"] = hover;
        b.Resources[key + "Pressed"] = hover;
        b.Resources[key + "Disabled"] = rest;
    }

    public static StackPanel IconText(IconData icon, TextBlock text, Brush color, double size = 18)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        row.Children.Add(Icons.Draw(icon, color, size));
        text.VerticalAlignment = VerticalAlignment.Center;
        row.Children.Add(text);
        return row;
    }

    public static Border Card(Scheme s, UIElement content, double radius = 16) => new()
    {
        Background = s.Glass, BorderBrush = s.GlassLine, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(radius),
        Padding = new Thickness(14, 10, 14, 10), Child = content,
    };

    /// <summary>Vidrio con desenfoque de lo que hay detrás dentro de la ventana, para lo que flota sobre el contenido.</summary>
    public static Border Floating(UIElement content, double radius)
    {
        var acrylic = new AcrylicBrush();
        void Paint()
        {
            var c = Ambient.Rgb(Ambient.Dark ? 0x2A1F26u : 0xFFFFFFu);
            (acrylic.TintColor, acrylic.TintOpacity, acrylic.TintLuminosityOpacity) = (c, Ambient.Dark ? 0.35 : 0.45, Ambient.Dark ? 0.55 : 0.60);
            acrylic.FallbackColor = Ambient.Rgb(Ambient.Dark ? 0x211820u : 0xF4EEEFu);   // sin transparencias en Windows, o en ahorro de energía
        }
        Paint();
        var b = new Border
        {
            Background = acrylic, BorderBrush = Ambient.App.GlassLine, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(radius), Child = content,
        };
        b.Loaded += (_, _) => { Paint(); Ambient.Changed += Paint; };
        b.Unloaded += (_, _) => Ambient.Changed -= Paint;
        return b;
    }

    /// <summary>Una barra de WinUI con el aspecto de `.seek`: línea de 6 y punto de 14, del color de la tinta.</summary>
    public static Slider Bar(Scheme s, string label, double max)
    {
        var bar = new Slider { Minimum = 0, Maximum = max, IsThumbToolTipEnabled = false, StepFrequency = max / 1000, VerticalAlignment = VerticalAlignment.Center };
        foreach (var state in new[] { "", "PointerOver", "Pressed" })
        {
            bar.Resources["SliderTrackFill" + state] = s.Track;
            bar.Resources["SliderTrackValueFill" + state] = s.Ink;
            bar.Resources["SliderThumbBackground" + state] = s.Ink;
        }
        bar.Resources["SliderOuterThumbBackground"] = s.Ink;
        bar.Resources["SliderThumbBorderBrush"] = s.Ink;
        bar.Resources["SliderTrackThemeHeight"] = 6.0;
        bar.Resources["SliderTrackCornerRadius"] = new CornerRadius(3);
        bar.Resources["SliderHorizontalThumbWidth"] = 14.0;
        bar.Resources["SliderHorizontalThumbHeight"] = 14.0;
        AutomationProperties.SetName(bar, label);
        return bar;
    }

    /// <summary>Sombra suave detrás de una pieza redondeada (`.pcv`: 0 30 60, 35 %).</summary>
    public static UIElement Shadow(double radius, float blur, float down, float opacity)
    {
        var shape = new Rectangle { RadiusX = radius, RadiusY = radius, Fill = new SolidColorBrush(Colors.Black), Margin = new Thickness(1) };   // el molde, tapado por la pieza
        var host = new Grid { IsHitTestVisible = false };
        host.Children.Add(shape);
        shape.SizeChanged += (_, e) =>
        {
            var compositor = ElementCompositionPreview.GetElementVisual(shape).Compositor;
            var shadow = compositor.CreateDropShadow();
            shadow.BlurRadius = blur;
            shadow.Offset = new System.Numerics.Vector3(0, down, 0);
            shadow.Opacity = opacity;
            shadow.Color = Colors.Black;
            shadow.Mask = shape.GetAlphaMask();
            var visual = compositor.CreateSpriteVisual();
            visual.Size = new System.Numerics.Vector2((float)e.NewSize.Width, (float)e.NewSize.Height);
            visual.Shadow = shadow;
            ElementCompositionPreview.SetElementChildVisual(host, visual);
        };
        return host;
    }

    public static void Fade(UIElement e, double to, int ms = 300, Action? done = null)
    {
        var a = new DoubleAnimation { To = to, Duration = TimeSpan.FromMilliseconds(ms), EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } };
        Storyboard.SetTarget(a, e);
        Storyboard.SetTargetProperty(a, "Opacity");
        var s = new Storyboard();
        s.Children.Add(a);
        if (done != null) s.Completed += (_, _) => done();
        s.Begin();
    }

    public static T At<T>(this T e, int row = 0, int column = 0) where T : FrameworkElement
    {
        Grid.SetRow(e, row);
        Grid.SetColumn(e, column);
        return e;
    }
}

/// <summary>El fondo de color que sale de la portada. Al cambiar, el nuevo aparece sobre el anterior en 300 ms.</summary>
internal sealed partial class MeshBackground : Grid
{
    private readonly bool player;

    public MeshBackground(bool player)
    {
        this.player = player;
        IsHitTestVisible = false;
        Children.Add(Layer());
        Loaded += (_, _) => { Refresh(); Ambient.Changed += Refresh; };
        Unloaded += (_, _) => Ambient.Changed -= Refresh;
    }

    private void Refresh()
    {
        var layer = Layer();
        layer.Opacity = 0;
        Children.Add(layer);
        Controls.Fade(layer, 1, done: () => { while (Children.Count > 1 && Children[0] != layer) Children.RemoveAt(0); });
    }

    private Grid Layer()
    {
        var m = player ? Ambient.PlayerMesh : Ambient.AppMesh;
        var g = new Grid { Background = new SolidColorBrush((player ? Ambient.Player : Ambient.App).Base.Color) };
        // Los mismos degradados de `.player` y `.app` (app.css), del último al primero.
        RadialGradientBrush[] blobs = player
            ? [Ambient.Blob(m[1], 0, 1, 0.80, 0.50, 0.70), Ambient.Blob(m[0], 0.5, 0.18, 1.0, 0.55, 0.75)]
            : [Ambient.Blob(m[2], 0.5, 1, 0.80, 0.50, 0.70), Ambient.Blob(m[1], 1, 0.2, 0.70, 0.40, 0.70), Ambient.Blob(m[0], 0.15, 0, 0.90, 0.45, 0.70)];
        foreach (var b in blobs) g.Children.Add(new Rectangle { Fill = b });
        return g;
    }
}
