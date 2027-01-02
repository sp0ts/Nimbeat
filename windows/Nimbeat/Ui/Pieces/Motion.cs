using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Animation;
using Windows.UI.ViewManagement;

namespace Nimbeat.Ui;

/// <summary>El movimiento, que respeta «Efectos de animación» de Windows: apagado, nada se anima.</summary>
internal static class Motion
{
    private static readonly UISettings System = new();
    /// <summary>Se mira al crear cada pieza. Las capturas del recorrido lo apagan, para no salir a medio camino.</summary>
    public static bool On => !Off && System.AnimationsEnabled;
    public static bool Off { get; set; }

    /// <summary>Lleva la opacidad a <paramref name="to"/>.</summary>
    public static void Fade(UIElement e, double to, int ms = 300, Action? done = null)
    {
        if (!On) { e.Opacity = to; done?.Invoke(); return; }
        Run([Change(e, "Opacity", null, to, ms)], done);
    }

    /// <summary>La entrada de una pantalla: aparece y sube (<c>@keyframes enter</c>: 8 px en 220 ms; Reproduciendo, 40 px en 300).</summary>
    public static void Enter(FrameworkElement e, double from = 8, int ms = 220)
    {
        if (!On) { e.Opacity = 1; return; }
        var move = new TranslateTransform();
        e.RenderTransform = move;
        Run([Change(e, "Opacity", 0, 1, ms), Change(move, "Y", from, 0, ms)]);
    }

    /// <summary>La opacidad baja y sube sin parar, mientras <paramref name="e"/> está a la vista: lo que se está cargando.</summary>
    public static void Pulse(FrameworkElement e, double low = 0.45, int ms = 1600)
    {
        if (!On) return;
        var a = Change(e, "Opacity", 1, low, ms / 2);
        (a.AutoReverse, a.RepeatBehavior) = (true, RepeatBehavior.Forever);
        var s = new Storyboard { Children = { a } };
        e.Loaded += (_, _) => s.Begin();
        e.Unloaded += (_, _) => s.Stop();
    }

    private static DoubleAnimation Change(DependencyObject target, string what, double? from, double to, int ms)
    {
        var a = new DoubleAnimation { From = from, To = to, Duration = TimeSpan.FromMilliseconds(ms), EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } };
        Storyboard.SetTarget(a, target);
        Storyboard.SetTargetProperty(a, what);
        return a;
    }

    private static void Run(DoubleAnimation[] all, Action? done = null)
    {
        var s = new Storyboard();
        foreach (var a in all) s.Children.Add(a);
        if (done != null) s.Completed += (_, _) => done();
        s.Begin();
    }
}

/// <summary>«Tamaño del texto» de Windows: el texto crece solo, y con esto crece el alto de lo que lo contiene.</summary>
internal static class Metrics
{
    public static double TextScale { get; private set; } = new UISettings().TextScaleFactor;
    public static void Read() => TextScale = new UISettings().TextScaleFactor;
    /// <summary>Un alto de la maqueta, con el texto a su tamaño.</summary>
    public static double H(double height) => Math.Round(height * (1 + (TextScale - 1) * 0.85));
}
