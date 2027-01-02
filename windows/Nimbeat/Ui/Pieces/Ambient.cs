using System.Runtime.InteropServices.WindowsRuntime;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;
using Windows.Graphics.Imaging;
using Windows.Storage.Streams;
using Windows.UI;
using Windows.UI.Text;

namespace Nimbeat.Ui;

/// <summary>
/// Los colores de una parte de la app, con los nombres de la maqueta (<c>base.css</c>). Los pinceles son siempre los mismos y solo cambian de
/// color: con otro tema u otra portada, todo lo que los usa se actualiza solo. Lo lleno (<c>--pri</c>) es <see cref="Ink"/>, y su texto, <see cref="OnPrimary"/>.
/// </summary>
internal sealed class Scheme
{
    public SolidColorBrush Ink { get; } = new();
    public SolidColorBrush Muted { get; } = new();
    public SolidColorBrush OnPrimary { get; } = new();
    public SolidColorBrush Glass { get; } = new();
    public SolidColorBrush GlassHover { get; } = new();
    public SolidColorBrush GlassLine { get; } = new();
    public SolidColorBrush Line { get; } = new();
    public SolidColorBrush Field { get; } = new();
    public SolidColorBrush Chip { get; } = new();
    public SolidColorBrush Press { get; } = new();
    public SolidColorBrush Skeleton { get; } = new();
    public SolidColorBrush Track { get; } = new();
    /// <summary>El fondo de la ventana, y el de diálogos y paneles que tapan.</summary>
    public SolidColorBrush Base { get; } = new();
    public SolidColorBrush Sheet { get; } = new();
    /// <summary>Las partes del marco y la línea que las separa.</summary>
    public SolidColorBrush Surface { get; } = new();
    public SolidColorBrush Edge { get; } = new();
    /// <summary>Texto y fondo de bien, atención y mal; y los puntos de calidad, más vivos.</summary>
    public SolidColorBrush Good { get; } = new();
    public SolidColorBrush GoodBack { get; } = new();
    public SolidColorBrush Warn { get; } = new();
    public SolidColorBrush WarnBack { get; } = new();
    public SolidColorBrush Bad { get; } = new();
    public SolidColorBrush BadBack { get; } = new();
    public SolidColorBrush DotGood { get; } = new();
    public SolidColorBrush DotWarn { get; } = new();
    public SolidColorBrush DotBad { get; } = new();

    internal IEnumerable<SolidColorBrush> All => [Ink, Muted, OnPrimary, Glass, GlassHover, GlassLine, Line, Field, Chip, Press, Skeleton, Track, Base, Sheet, Surface, Edge,
        Good, GoodBack, Warn, WarnBack, Bad, BadBack, DotGood, DotWarn, DotBad];
}

/// <summary>
/// El sistema Ambient: <see cref="App"/> son los colores de la app, <see cref="Player"/> los de Reproduciendo, que salen de la portada, y
/// <see cref="Bars"/> los de la barra de título, el reproductor y la barra de estado: los de la app o, con Reproduciendo abierto, los de la portada.
/// </summary>
internal static class Ambient
{
    public static readonly Scheme App = new(), Player = new(), Bars = new();
    /// <summary>El encabezado fijo de las tablas (<c>--band</c>).</summary>
    public static readonly SolidColorBrush Band = new();
    public static readonly SolidColorBrush TitleSurface = new(), TitleEdge = new(), None = new(Colors.Transparent);
    public static bool Dark { get; private set; }

    /// <summary>Los tres colores del fondo de Reproduciendo y los tres del resto de la app.</summary>
    public static Color[] PlayerMesh { get; private set; } = [];
    public static Color[] AppMesh { get; private set; } = [];
    /// <summary>Cambiaron los colores. Solo lo necesita lo que no usa los pinceles compartidos.</summary>
    public static event Action? Changed;

    private static CoverColors cover = CoverColors.Resting;
    private static bool playing;

    public static void Use(bool dark, CoverColors? colors = null)
    {
        Dark = dark;
        cover = colors ?? cover;
        PlayerMesh = cover.Player(dark);
        AppMesh = cover.App(dark);
        static Color W(double a) => Rgb(0xFFFFFF, a);
        static Color K(double a) => Rgb(0x1B1418, a);
        if (dark)
        {
            Set(App, [Rgb(0xF5EEF2), Rgb(0xC9B8C2), Rgb(0x140E12), W(.07), W(.14), W(.11), W(.12), W(.5), W(.08), W(.12), W(.12), W(.22), Rgb(0x140E12), Rgb(0x211820), W(.035), W(.1),
                Rgb(0x7FDCA4), Rgb(0x6FD39B, .14), Rgb(0xF2C08A), Rgb(0xF0B86E, .14), Rgb(0xFF9E92), Rgb(0xFF786E, .14), Rgb(0x6FD39B), Rgb(0xF0B86E), Rgb(0xFF9E92)]);
            Set(Player, [Rgb(0xFCEDEB), Rgb(0xE2C6C1), PlayerMesh[2], Rgb(0, .2), Rgb(0, .32), W(.14), W(.16), W(.5), W(.08), W(.14), W(.12), W(.24), PlayerMesh[2], Rgb(0x211820), Rgb(0, .2), W(.1),
                Rgb(0x96E8B6), Rgb(0x062616, .5), Rgb(0xF2C08A), Rgb(0x3A2206, .5), Rgb(0xFFB0A6), Rgb(0x400A08, .5), Rgb(0x6FD39B), Rgb(0xF0B86E), Rgb(0xFF9E92)]);
        }
        else
        {
            Set(App, [Rgb(0x1B1418), Rgb(0x5E5459), Colors.White, W(.66), W(.95), W(.8), K(.12), K(.5), K(.06), K(.1), K(.08), K(.2), Rgb(0xF7F4F3), Rgb(0xFBF8F8), W(.42), K(.13),
                Rgb(0x16683A), Rgb(0xE3F1E8), Rgb(0x7A410C), Rgb(0xF6E9DA), Rgb(0x9A2C25), Rgb(0xF8E1DE), Rgb(0x1E8A4C), Rgb(0xC27A1E), Rgb(0xC2453B)]);
            Set(Player, [Rgb(0x1B1418), Rgb(0x4F454A), PlayerMesh[2], W(.55), W(.8), W(.8), K(.14), K(.5), K(.06), K(.1), K(.08), Rgb(0x7F7F7F, .3), PlayerMesh[2], Rgb(0xFBF8F8), W(.3), K(.13),
                Rgb(0x0F5A30), Rgb(0xE3F1E8), Rgb(0x6C380A), Rgb(0xF6E9DA), Rgb(0x8C241E), Rgb(0xF8E1DE), Rgb(0x1E8A4C), Rgb(0xC27A1E), Rgb(0xC2453B)]);
        }
        Band.Color = dark ? Rgb(0x20171D, .92) : Rgb(0xF7F0F1, .9);
        PaintBars();
        Changed?.Invoke();
    }

    /// <summary>Con Reproduciendo abierto, las barras usan la tinta de la portada: es lo que asegura el contraste con cualquier portada.</summary>
    public static void UsePlayerInBars(bool on)
    {
        if (playing == on) return;
        playing = on;
        PaintBars();
        Changed?.Invoke();
    }

    private static void PaintBars()
    {
        Set(Bars, [.. (playing ? Player : App).All.Select(b => b.Color)]);
        TitleSurface.Color = playing ? Colors.Transparent : App.Surface.Color;
        TitleEdge.Color = playing ? Colors.Transparent : App.Edge.Color;
    }

    // En el orden de Scheme.All.
    private static void Set(Scheme s, Color[] colors)
    {
        var i = 0;
        foreach (var b in s.All) b.Color = colors[i++];
    }

    public static Color Rgb(uint rgb, double alpha = 1) =>
        Color.FromArgb((byte)Math.Round(alpha * 255), (byte)(rgb >> 16), (byte)(rgb >> 8), (byte)rgb);

    /// <summary>Una mancha del fondo: elipse con centro y radios relativos al tamaño, que se apaga en <paramref name="end"/>.</summary>
    public static RadialGradientBrush Blob(Color c, double x, double y, double rx, double ry, double end)
    {
        var b = new RadialGradientBrush { Center = new Point(x, y), GradientOrigin = new Point(x, y), RadiusX = rx, RadiusY = ry };
        b.GradientStops.Add(new GradientStop { Color = c, Offset = 0 });
        b.GradientStops.Add(new GradientStop { Color = Color.FromArgb(0, c.R, c.G, c.B), Offset = end });
        return b;
    }

    // Un archivo por grosor, los mismos de Android. WinUI elige el grosor dentro de la familia del archivo.
    private static readonly Dictionary<int, FontFamily> Fonts = [];
    public static FontFamily Font(int weight)
    {
        if (!Fonts.TryGetValue(weight, out var f))
            Fonts[weight] = f = new FontFamily($"ms-appx:///Assets/Fonts/hanken_grotesk_{weight}.ttf#Hanken Grotesk");
        return f;
    }
    public static readonly FontFamily Mono = new("ms-appx:///Assets/Fonts/jetbrains_mono.ttf#JetBrains Mono");
    public static FontWeight Weight(int weight) => new((ushort)weight);
}

/// <summary>Los colores que salen de una portada. Es el mismo cálculo de Android (CoverColor.kt).</summary>
internal sealed record CoverColors(Color First, Color? Second)
{
    /// <summary>Sin portada: el color de reposo elegido (D-102, D-156).</summary>
    public static CoverColors Resting { get; private set; } = At(Settings.Resting.Nocturne);
    public static void Rest(Settings.Resting choice) => Resting = At(choice);
    public static Color ColorOf(Settings.Resting choice) => At(choice).First;
    private static CoverColors At(Settings.Resting choice) => new(Ambient.Rgb(choice switch
    {
        Settings.Resting.Midnight => 0x8FB4F0, Settings.Resting.Forest => 0x8FD1A8, Settings.Resting.Amber => 0xF0B86E, Settings.Resting.Wine => 0xE8A0B8, Settings.Resting.Graphite => 0xD6D6DCu,
        _ => 0xB9A3E8u,
    }), null);

    public static async Task<CoverColors> FromAsync(IRandomAccessStream image)
    {
        var decoder = await BitmapDecoder.CreateAsync(image);
        var small = new BitmapTransform { ScaledWidth = 32, ScaledHeight = 32, InterpolationMode = BitmapInterpolationMode.Fant };
        var data = await decoder.GetPixelDataAsync(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Ignore, small,
            ExifOrientationMode.IgnoreExifOrientation, ColorManagementMode.DoNotColorManage);
        return FromPixels(data.DetachPixelData());
    }

    /// <summary>El color que más ocupa y, si hay otro bien distinto y abundante, ese como segundo. Píxeles BGRA.</summary>
    public static CoverColors FromPixels(ReadOnlySpan<byte> bgra)
    {
        const int buckets = 24;
        var weight = new double[buckets];
        var sum = new double[buckets, 3];
        for (var i = 0; i + 3 < bgra.Length; i += 4)
        {
            double b = bgra[i] / 255.0, g = bgra[i + 1] / 255.0, r = bgra[i + 2] / 255.0;
            var (max, min) = (Math.Max(r, Math.Max(g, b)), Math.Min(r, Math.Min(g, b)));
            var saturation = max > 0 ? (max - min) / max : 0;
            if (saturation < 0.04 || max < 0.1) continue;
            var k = Math.Clamp((int)(Hsl.Hue(r, g, b, max, max - min) / 15), 0, buckets - 1);
            var w = saturation * max;
            weight[k] += w;
            sum[k, 0] += r * w; sum[k, 1] += g * w; sum[k, 2] += b * w;
        }
        Color At(int k) => Color.FromArgb(255, (byte)(sum[k, 0] / weight[k] * 255), (byte)(sum[k, 1] / weight[k] * 255), (byte)(sum[k, 2] / weight[k] * 255));
        var best = Array.IndexOf(weight, weight.Max());
        if (weight[best] <= 0) return new(Colors.Gray, null);
        int? second = null;
        for (var k = 0; k < buckets; k++)
        {
            var d = Math.Abs(k - best);
            if (Math.Min(d, buckets - d) >= 3 && weight[k] >= weight[best] * 0.3 && (second == null || weight[k] > weight[second.Value])) second = k;
        }
        return new(At(best), second is { } s ? At(s) : null);
    }

    /// <summary>Fondo de Reproduciendo: arriba, abajo a la izquierda y base, con contraste 4,5:1 para el texto secundario.</summary>
    public Color[] Player(bool dark)
    {
        var a = Hsl.Of(First);
        var b = Second is { } s ? Hsl.Of(s) : a;
        var muted = Ambient.Rgb(dark ? 0xE2C6C1u : 0x4F454Au);
        Color Ensure(Hsl c, double maxSaturation, double light)
        {
            var color = c with { S = Math.Min(c.S, maxSaturation), L = light };
            while (Hsl.Contrast(color.ToColor(), muted) < 4.5 && color.L is > 0.03 and < 0.98) color = color with { L = color.L + (dark ? -0.01 : 0.01) };
            return color.ToColor();
        }
        return dark ? [Ensure(a, 0.56, 0.33), Ensure(b, 0.50, 0.14), Ensure(a, 0.45, 0.075)]
            : [Ensure(a, 0.66, 0.85), Ensure(b, 0.70, 0.89), Ensure(a, 0.60, 0.965)];
    }

    /// <summary>Las tres manchas del fondo del resto de la app: dos de la portada y una fija.</summary>
    public Color[] App(bool dark)
    {
        var a = Hsl.Of(First);
        if (dark)
        {
            var tone = a with { S = Math.Min(a.S, 0.80) };
            var glow = (tone with { L = 0.33 }).ToColor();
            return [(tone with { L = 0.13 }).ToColor(), Color.FromArgb(0x55, glow.R, glow.G, glow.B), Ambient.Rgb(0x1E2436)];
        }
        var b = Second is { } s ? Hsl.Of(s) : a with { H = (a.H + 6) % 360 };
        Color Readable(Hsl c, double maxSaturation, double light)
        {
            var color = c with { S = Math.Min(c.S, maxSaturation), L = light };
            while (Hsl.Contrast(color.ToColor(), Ambient.Rgb(0x5E5459)) < 4.5 && color.L < 0.97) color = color with { L = color.L + 0.01 };
            return color.ToColor();
        }
        return [Readable(a, 0.75, 0.85), Readable(b, 0.70, 0.895), Ambient.Rgb(0xDCE6F0)];
    }
}

/// <summary>Un color por tono (0 a 360), saturación y luminosidad (0 a 1).</summary>
internal readonly record struct Hsl(double H, double S, double L)
{
    public static double Hue(double r, double g, double b, double max, double delta)
    {
        if (delta <= 0) return 0;
        var h = max == r ? (g - b) / delta : max == g ? (b - r) / delta + 2 : (r - g) / delta + 4;
        return (h * 60 + 360) % 360;
    }

    public static Hsl Of(Color c)
    {
        double r = c.R / 255.0, g = c.G / 255.0, b = c.B / 255.0;
        double max = Math.Max(r, Math.Max(g, b)), min = Math.Min(r, Math.Min(g, b)), d = max - min, l = (max + min) / 2;
        return new(Hue(r, g, b, max, d), d <= 0 ? 0 : d / (1 - Math.Abs(2 * l - 1)), l);
    }

    public Color ToColor()
    {
        double c = (1 - Math.Abs(2 * L - 1)) * S, x = c * (1 - Math.Abs(H / 60 % 2 - 1)), m = L - c / 2;
        var (r, g, b) = (int)(H / 60) switch { 0 => (c, x, 0.0), 1 => (x, c, 0.0), 2 => (0.0, c, x), 3 => (0.0, x, c), 4 => (x, 0.0, c), _ => (c, 0.0, x) };
        static byte To(double v) => (byte)Math.Clamp(Math.Round(v * 255), 0, 255);
        return Color.FromArgb(255, To(r + m), To(g + m), To(b + m));
    }

    /// <summary>Contraste de WCAG entre dos colores opacos.</summary>
    public static double Contrast(Color a, Color b)
    {
        static double Lum(Color c)
        {
            static double F(byte v) { var x = v / 255.0; return x <= 0.04045 ? x / 12.92 : Math.Pow((x + 0.055) / 1.055, 2.4); }
            return 0.2126 * F(c.R) + 0.7152 * F(c.G) + 0.0722 * F(c.B);
        }
        double x = Lum(a), y = Lum(b);
        return (Math.Max(x, y) + 0.05) / (Math.Min(x, y) + 0.05);
    }
}
