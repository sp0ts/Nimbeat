using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Nimbeat.Diagnostics;
using Windows.Graphics.Imaging;
using Windows.Storage.Streams;

namespace Nimbeat.Ui;

/// <summary>Portadas: la de cada archivo, la de muestra del prototipo y las inventadas para la lista de prueba.</summary>
internal static class Covers
{
    public const int Generated = 120;

    public static async Task<(ImageSource Image, CoverColors Colors)?> LoadAsync(byte[] file)
    {
        try
        {
            using var stream = new InMemoryRandomAccessStream();
            using (var writer = new DataWriter(stream))
            {
                writer.WriteBytes(file);
                await writer.StoreAsync();
                writer.DetachStream();
            }
            stream.Seek(0);
            var colors = await CoverColors.FromAsync(stream);
            stream.Seek(0);
            var image = new BitmapImage { DecodePixelWidth = 1000 };
            await image.SetSourceAsync(stream);
            return (image, colors);
        }
        catch (Exception e) { Log.Warn(Area.Interface, "No se pudo abrir una portada", e); return null; }   // dañada o de un tipo que Windows no abre: como si no tuviera
    }

    /// <summary>La portada del prototipo («Canción Animal», app.js), dibujada con vectores.</summary>
    public static FrameworkElement Sample()
    {
        var canvas = (Canvas)Microsoft.UI.Xaml.Markup.XamlReader.Load("""
            <Canvas xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" Width="100" Height="100">
              <Canvas.Background><LinearGradientBrush StartPoint="0,0" EndPoint="1,1"><GradientStop Color="#C9383F" Offset="0"/><GradientStop Color="#8E1F2A" Offset="1"/></LinearGradientBrush></Canvas.Background>
              <Ellipse Canvas.Left="32" Canvas.Top="34" Width="76" Height="76" Fill="#1A0B0D"/>
              <Path Data="M8 30 Q40 10 92 26" Stroke="#F4D6C9" StrokeThickness="1.4"/>
              <Path Data="M8 38 Q40 18 92 34" Stroke="#F4D6C9" StrokeThickness="1" Opacity="0.6"/>
            </Canvas>
            """);
        return new Viewbox { Child = canvas, Stretch = Stretch.UniformToFill };
    }
    public static readonly CoverColors SampleColors = new(Ambient.Rgb(0xB32D36), null);

    /// <summary>Crea, una sola vez, las portadas de la lista de prueba como JPEG de 500 × 500, para que cueste lo que cuesta leer imágenes reales.</summary>
    public static Task<string> GenerateAsync() => Task.Run(async () =>
    {
        var dir = Path.Combine(Path.GetTempPath(), "nimbeat-portadas-prueba");
        Directory.CreateDirectory(dir);
        const int size = 500;
        for (var n = 0; n < Generated; n++)
        {
            var path = Path.Combine(dir, $"{n}.jpg");
            if (File.Exists(path)) continue;
            var pixels = new byte[size * size * 4];
            var a = new Hsl(n * 47 % 360, 0.35 + n % 5 * 0.1, 0.30 + n % 4 * 0.08).ToColor();
            var b = new Hsl((n * 47 + 40) % 360, 0.55, 0.62).ToColor();
            double cx = size * (0.25 + n % 7 * 0.08), cy = size * (0.3 + n % 5 * 0.1), r = size * (0.18 + n % 6 * 0.05);
            for (int y = 0, i = 0; y < size; y++)
                for (var x = 0; x < size; x++, i += 4)
                {
                    var t = (x + y) / (2.0 * size);
                    var inside = (x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r;
                    var c = inside ? b : a;
                    var k = inside ? 1 - t * 0.4 : 0.7 + t * 0.6;
                    pixels[i] = (byte)Math.Min(255, c.B * k); pixels[i + 1] = (byte)Math.Min(255, c.G * k);
                    pixels[i + 2] = (byte)Math.Min(255, c.R * k); pixels[i + 3] = 255;
                }
            using var stream = new InMemoryRandomAccessStream();
            var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.JpegEncoderId, stream);
            encoder.SetPixelData(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Ignore, size, size, 96, 96, pixels);
            await encoder.FlushAsync();
            var file = new byte[stream.Size];
            stream.Seek(0);
            using var reader = new DataReader(stream);
            await reader.LoadAsync((uint)stream.Size);
            reader.ReadBytes(file);
            await File.WriteAllBytesAsync(path, file);
        }
        return dir;
    });
}
