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
/// Los colores de una parte de la app. Los pinceles son siempre los mismos y solo cambian de color: con otro tema u otra
/// portada, todo lo que los usa se actualiza solo.
/// </summary>
internal sealed class Scheme
{
    public SolidColorBrush Ink { get; } = new();
    public SolidColorBrush Muted { get; } = new();
    public SolidColorBrush Glass { get; } = new();
    public SolidColorBrush GlassLine { get; } = new();
    public SolidColorBrush GlassHover { get; } = new();
    public SolidColorBrush Base { get; } = new();
    public SolidColorBrush Track { get; } = new(Color.FromArgb(77, 127, 127, 127));
}

/// <summary>
/// El sistema Ambient (docs/rediseno/02-sistema-de-diseno.md): <see cref="Player"/> son los colores de Reproduciendo
/// (`.player` del prototipo), que salen de la portada, y <see cref="App"/> los del resto (`.app`).
/// </summary>
internal static class Ambient
{
    public static readonly Scheme Player = new(), App = new();
    public static readonly SolidColorBrush Good = new(), Warn = new(), WarnBack = new(), GoodBack = new();
    public static bool Dark { get; private set; }

    /// <summary>Los tres colores del fondo de Reproduciendo y los tres del resto de la app.</summary>
    public static Color[] PlayerMesh { get; private set; } = [];
    public static Color[] AppMesh { get; private set; } = [];
    public static event Action? Changed;

    private static CoverColors cover = CoverColors.Resting;

    public static void Use(bool dark, CoverColors? colors = null)
    {
        Dark = dark;
        cover = colors ?? cover;
        PlayerMesh = cover.Player(dark);
        AppMesh = cover.App(dark);
        Set(Player, dark, ink: dark ? 0xFCEDEBu : 0x1B1418u, muted: dark ? 0xE2C6C1u : 0x4F454Au, PlayerMesh[2],
            glass: dark ? 0.10 : 0.55, line: dark ? 0.14 : 0.80);
        Set(App, dark, ink: dark ? 0xF5EEF2u : 0x1B1418u, muted: dark ? 0xC9B8C2u : 0x5E5459u, Rgb(dark ? 0x140E12u : 0xF7F4F3u),
            glass: dark ? 0.07 : 0.66, line: dark ? 0.11 : 0.80);
        Good.Color = Rgb(dark ? 0x7FDCA4u : 0x16683Au);
        GoodBack.Color = dark ? Rgb(0x6FD39B, 0.14) : Rgb(0xE3F1E8);
        Warn.Color = Rgb(dark ? 0xF2C08Au : 0x7A410Cu);
        WarnBack.Color = dark ? Rgb(0xF0B86E, 0.14) : Rgb(0xF6E9DA);
        Changed?.Invoke();
    }

    private static void Set(Scheme s, bool dark, uint ink, uint muted, Color background, double glass, double line)
    {
        s.Ink.Color = Rgb(ink);
        s.Muted.Color = Rgb(muted);
        s.Base.Color = background;
        s.Glass.Color = Rgb(0xFFFFFF, glass);
        s.GlassHover.Color = Rgb(0xFFFFFF, Math.Min(1, glass + (dark ? 0.07 : 0.25)));
        s.GlassLine.Color = Rgb(0xFFFFFF, line);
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
    /// <summary>Sin portada: Nocturne, el color de reposo por defecto (D-156).</summary>
    public static readonly CoverColors Resting = new(Ambient.Rgb(0xB9A3E8), null);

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
