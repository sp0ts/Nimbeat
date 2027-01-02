using Microsoft.UI.Input;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Automation.Provider;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Player;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// La curva del ecualizador (<c>.eqg</c>): de 20 Hz a 20 kHz y ±15 dB, con un punto por banda que se arrastra o se mueve con las flechas. En el gráfico, los puntos solo suben y bajan; en el
/// paramétrico, también cambian de frecuencia.
/// </summary>
/// <param name="moved">Se movió una banda: cuál y cómo queda.</param>
internal sealed partial class EqCurve : UserControl
{
    private const double Range = 15, Tall = 220;
    private static readonly Scheme S = Ambient.App;
    private readonly Action<int, EqBand> moved;
    private readonly Canvas plot = new() { Height = Tall }, labels = new();
    private readonly Polyline line = new() { Stroke = S.Ink, StrokeThickness = 2.4, StrokeLineJoin = PenLineJoin.Round };
    private readonly Polygon area = new() { Fill = S.Ink, Opacity = .1 };
    private readonly Microsoft.UI.Xaml.Shapes.Path grid = new() { Stroke = S.Ink, StrokeThickness = 1, Opacity = .13 };
    private readonly Line zero = new() { Stroke = S.Ink, StrokeThickness = 1, Opacity = .4 };
    private readonly TextBlock[] levels;
    private readonly List<EqPoint> points = [];
    private EqSettings? shown;

    public EqCurve(Action<int, EqBand> moved)
    {
        this.moved = moved;
        IsTabStop = false;
        foreach (var e in new UIElement[] { grid, zero, area, line }) plot.Children.Add(e);
        levels = [.. new[] { 10, 5, 0, -5, -10 }.Select(v =>
        {
            var t = Controls.Text(v > 0 ? "+" + v : v < 0 ? "−" + -v : "0", 11.5, 500, S.Muted, line: 16);
            (t.Width, t.TextAlignment, t.Tag) = (30, TextAlignment.Right, v);
            plot.Children.Add(t);
            return t;
        })];
        Content = new StackPanel { Children = { plot, labels } };
        SizeChanged += (_, _) => Draw();
    }

    private double Width1 => Math.Max(1, plot.ActualWidth);
    private double X(double freq) => Math.Log(freq / 20) / Math.Log(1000) * Width1;
    private double FreqAt(double x) => 20 * Math.Pow(1000, Math.Clamp(x / Width1, 0, 1));
    private static double Y(double db) => Tall / 2 - Math.Clamp(db, -Range, Range) / Range * (Tall / 2);

    /// <summary>Los puntos, en orden: para las pruebas del recorrido.</summary>
    public IReadOnlyList<EqPoint> Points => points;

    public void Show(EqSettings eq, string name)
    {
        if (shown != null && shown.Equals(eq)) return;
        shown = eq;
        AutomationProperties.SetName(this, Tx.eq_curve(name));
        Draw();
    }

    private void Draw()
    {
        if (shown is not { } eq || ActualWidth <= 0) return;
        var (bands, free, wide) = (eq.Preset.Bands, eq.Preset.Kind == EqKind.Parametric, Width1);
        (line.Opacity, area.Opacity) = eq.On ? (1, .1) : (.5, .05);

        var lines = new GeometryGroup();
        foreach (var v in new[] { -10, -5, 5, 10 }) lines.Children.Add(new LineGeometry { StartPoint = new(0, Y(v)), EndPoint = new(wide, Y(v)) });
        foreach (var f in new[] { 50, 100, 200, 500, 1000, 2000, 5000, 10000 }) lines.Children.Add(new LineGeometry { StartPoint = new(X(f), 0), EndPoint = new(X(f), Tall) });
        grid.Data = lines;
        (zero.X2, zero.Y1, zero.Y2) = (wide, Y(0), Y(0));
        foreach (var t in levels) { Canvas.SetLeft(t, -38); Canvas.SetTop(t, Y((int)t.Tag) - 8); }

        var (over, under) = (new PointCollection(), new PointCollection { new(0, Y(0)) });
        for (var i = 0; i <= 160; i++)
        {
            var x = wide * i / 160;
            var p = new Windows.Foundation.Point(x, Y(Eq.CurveDb(bands, FreqAt(x))));
            over.Add(p);
            under.Add(p);
        }
        under.Add(new(wide, Y(0)));
        (line.Points, area.Points) = (over, under);

        while (points.Count > bands.Count) { plot.Children.Remove(points[^1]); points.RemoveAt(points.Count - 1); }
        while (points.Count < bands.Count) { var p = new EqPoint(this, points.Count); points.Add(p); plot.Children.Add(p); }
        foreach (var (i, b) in bands.Index())
        {
            Canvas.SetLeft(points[i], X(Math.Clamp(b.Freq, 20, 20000)) - 9);
            Canvas.SetTop(points[i], Y(b.HasGain ? b.Gain : 0) - 9);
            points[i].Say(b);
        }
        DrawLabels(bands, free);
    }

    // Bajo cada punto, su ganancia y su frecuencia; en el paramétrico, las frecuencias de siempre.
    private void DrawLabels(IReadOnlyList<EqBand> bands, bool free)
    {
        labels.Children.Clear();
        (labels.Height, labels.Margin) = (free ? 20 : 38, new(0, 12, 0, 0));
        void Put(double freq, params ReadOnlySpan<TextBlock> texts)
        {
            var box = new StackPanel { Width = 60 };
            foreach (var t in texts) { t.TextAlignment = TextAlignment.Center; box.Children.Add(t); }
            Canvas.SetLeft(box, X(freq) - 30);
            labels.Children.Add(box);
        }
        if (free) foreach (var f in new[] { 20.0, 100, 1000, 10000 }) Put(f, Controls.Text(Fmt.Hz(f), 11.5, 500, S.Muted, line: 16));
        else foreach (var b in bands) Put(b.Freq, Controls.Text(Fmt.Fixed(b.Gain), 11.5, 700, S.Ink, line: 16), Controls.Text(b.Freq >= 1000 ? Fmt.Decimal(b.Freq / 1000) + "k" : Fmt.Decimal(b.Freq, 0), 11.5, 500, S.Muted, line: 16));
    }

    // ------------------------------------------------------------- mover

    internal EqBand? Band(int i) => shown?.Preset.Bands.ElementAtOrDefault(i);

    /// <summary>Lleva un punto a un lugar de la curva.</summary>
    internal void Drag(int i, Windows.Foundation.Point to) => Put(i, (Tall / 2 - to.Y) / (Tall / 2) * Range, FreqAt(to.X));

    internal void Put(int i, double gain, double? freq)
    {
        if (Band(i) is not { } b) return;
        var free = shown!.Preset.Kind == EqKind.Parametric;
        var next = b with { Gain = b.HasGain ? Math.Round(Math.Clamp(gain, -Range, Range) * 10) / 10 : b.Gain, Freq = free && freq is { } f ? Math.Round(Math.Clamp(f, 20, 20000)) : b.Freq };
        if (next != b) moved(i, next);
    }

    internal bool Key(int i, VirtualKey key)
    {
        if (Band(i) is not { } b || Keys.Ctrl || Keys.Alt) return false;
        var free = shown!.Preset.Kind == EqKind.Parametric;
        switch (key)
        {
            case VirtualKey.Up: Put(i, b.Gain + .5, null); return true;
            case VirtualKey.Down: Put(i, b.Gain - .5, null); return true;
            case VirtualKey.Left or VirtualKey.Right when free: Put(i, b.Gain, b.Freq * (key == VirtualKey.Right ? 1.06 : 1 / 1.06)); return true;
            case VirtualKey.Left or VirtualKey.Right: points.ElementAtOrDefault(key == VirtualKey.Right ? i + 1 : i - 1)?.Focus(FocusState.Keyboard); return true;
            default: return false;
        }
    }
}

/// <summary>Un punto de la curva: para el teclado y el lector de pantalla, un deslizador.</summary>
internal sealed partial class EqPoint : UserControl
{
    private readonly EqCurve curve;
    private readonly int at;
    private readonly Ellipse dot;
    private bool held;
    private double said;

    public EqPoint(EqCurve curve, int at)
    {
        (this.curve, this.at) = (curve, at);
        var s = Ambient.App;
        dot = new Ellipse { Width = 18, Height = 18, Fill = s.Sheet, Stroke = s.Ink, StrokeThickness = 2.4 };
        Content = dot;
        (Width, Height, IsTabStop) = (18, 18, true);
        ProtectedCursor = InputSystemCursor.Create(InputSystemCursorShape.Hand);
        Controls.FocusRing(this, s.Ink);
        void Look(bool on) => dot.Fill = on ? s.Ink : s.Sheet;
        PointerEntered += (_, _) => Look(true);
        PointerExited += (_, _) => Look(held || FocusState != FocusState.Unfocused);
        GotFocus += (_, _) => Look(true);
        LostFocus += (_, _) => Look(held);
        PointerPressed += (_, e) => { if (!CapturePointer(e.Pointer)) return; (held, e.Handled) = (true, true); Focus(FocusState.Pointer); };
        PointerMoved += (_, e) => { if (held) curve.Drag(at, e.GetCurrentPoint((UIElement)Parent).Position); };
        PointerReleased += (_, e) => ReleasePointerCapture(e.Pointer);
        PointerCaptureLost += (_, _) => held = false;
        KeyDown += (_, e) => { if (curve.Key(at, e.Key)) e.Handled = true; };
    }

    /// <summary>Lo que dice al lector de pantalla.</summary>
    public void Say(EqBand b)
    {
        AutomationProperties.SetName(this, Tx.band_x(at + 1, Fmt.Hz(b.Freq)));
        var text = b.HasGain ? Fmt.Db(b.Gain) : EqWords.TypeName(b.Type);
        AutomationProperties.SetItemStatus(this, text);
        Controls.Tip(this, $"{Fmt.Hz(b.Freq)} · {text}");
        if (said != b.Gain && FrameworkElementAutomationPeer.FromElement(this) is { } peer) peer.RaisePropertyChangedEvent(RangeValuePatternIdentifiers.ValueProperty, said, b.Gain);
        said = b.Gain;
    }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    private sealed partial class Peer(EqPoint owner) : FrameworkElementAutomationPeer(owner), IRangeValueProvider
    {
        protected override object? GetPatternCore(PatternInterface pattern) => pattern == PatternInterface.RangeValue ? this : base.GetPatternCore(pattern);
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.Slider;
        protected override bool IsKeyboardFocusableCore() => true;
        public bool IsReadOnly => owner.curve.Band(owner.at) is not { HasGain: true };
        public double Value => owner.curve.Band(owner.at)?.Gain ?? 0;
        public double Minimum => -15;
        public double Maximum => 15;
        public double SmallChange => .5;
        public double LargeChange => 3;
        public void SetValue(double value) => owner.curve.Put(owner.at, value, null);
    }
}

internal static class EqWords
{
    public static string TypeName(FilterType t) => t switch
    {
        FilterType.LowShelf => Tx.eq_t_low, FilterType.HighShelf => Tx.eq_t_high, FilterType.LowPass => Tx.eq_t_lp, FilterType.HighPass => Tx.eq_t_hp, FilterType.Notch => Tx.eq_t_notch, FilterType.BandPass => Tx.eq_t_bp, _ => Tx.eq_t_peak,
    };
}
