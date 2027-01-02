using System.Collections.Concurrent;
using System.Security.Cryptography;
using System.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Nimbeat.Diagnostics;
using Windows.Graphics.Imaging;
using Windows.Storage.Streams;

namespace Nimbeat.Ui;

/// <summary>
/// Las portadas. Se piden con la ruta de la imagen y el tamaño en que se van a ver; se achican una sola vez a una carpeta aparte y quedan en memoria hasta un límite. Todo lo
/// que espera al disco corre fuera del hilo de la interfaz.
/// </summary>
internal static class Covers
{
    private const long MemoryLimit = 64L << 20, DiskLimit = 200L << 20;
    private static readonly int[] Sizes = [64, 128, 240, 400, 1000];
    private static readonly Dictionary<string, (ImageSource Image, long Bytes, LinkedListNode<string> Place)> Kept = [];
    private static readonly LinkedList<string> Order = [];   // la última que se usó, al final
    private static readonly Dictionary<string, Task<ImageSource?>> Coming = [];
    private static readonly SemaphoreSlim AtOnce = new(4, 4);
    private static readonly ConcurrentDictionary<string, CoverColors?> Colors = new();
    private static long bytes;
    private static string folder = "";

    /// <summary>Dónde van las achicadas. Al abrir la app; de paso borra las que llevan más tiempo sin usarse si pasan del límite.</summary>
    public static void Open(string path)
    {
        folder = path;
        _ = Task.Run(() =>
        {
            try
            {
                Directory.CreateDirectory(path);
                long total = 0;
                foreach (var f in new DirectoryInfo(path).GetFiles().OrderByDescending(f => f.LastAccessTimeUtc)) if ((total += f.Length) > DiskLimit) f.Delete();
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.Interface, "No se pudo ordenar la carpeta de portadas", e); }
        });
    }

    /// <summary>La que ya está en memoria, para no parpadear al desplazarse.</summary>
    public static ImageSource? Now(string path, double size, double scale)
    {
        var key = Key(path, size, scale, out _);
        if (!Kept.TryGetValue(key, out var k)) return null;
        Order.Remove(k.Place);
        Order.AddLast(k.Place);
        return k.Image;
    }

    /// <summary>La imagen, o null si no se pudo leer. Desde el hilo de la interfaz.</summary>
    public static Task<ImageSource?> GetAsync(string path, double size, double scale)
    {
        if (Now(path, size, scale) is { } ready) return Task.FromResult<ImageSource?>(ready);
        var key = Key(path, size, scale, out var px);
        if (!Coming.TryGetValue(key, out var task)) Coming[key] = task = LoadAsync(path, px, key);
        return task;
    }

    private static string Key(string path, double size, double scale, out int px)
    {
        var wanted = size * scale;
        px = Array.Find(Sizes, s => s >= wanted - 1) is var s && s > 0 ? s : Sizes[^1];
        return path + "|" + px;
    }

    private static async Task<ImageSource?> LoadAsync(string path, int px, string key)
    {
        try
        {
            await AtOnce.WaitAsync();
            byte[] file;
            try { file = await Task.Run(() => SmallAsync(path, px)); }
            finally { AtOnce.Release(); }
            var image = new BitmapImage();
            using var stream = await StreamOf(file);
            await image.SetSourceAsync(stream);
            Keep(key, image, (long)Math.Max(1, image.PixelWidth) * Math.Max(1, image.PixelHeight) * 4);
            return image;
        }
        catch (Exception e) { Log.Warn(Area.Interface, "No se pudo abrir una portada", e); return null; }   // dañada o de un tipo que Windows no abre: queda el dibujo de reemplazo
        finally { Coming.Remove(key); }
    }

    private static void Keep(string key, ImageSource image, long size)
    {
        if (Kept.ContainsKey(key)) return;
        Kept[key] = (image, size, Order.AddLast(key));
        bytes += size;
        while (bytes > MemoryLimit && Order.First is { } oldest && oldest.Value != key)
        {
            bytes -= Kept[oldest.Value].Bytes;
            Kept.Remove(oldest.Value);
            Order.RemoveFirst();
        }
    }

    // El archivo ya achicado a ese tamaño, creándolo la primera vez. Si el original es chico, el original.
    private static async Task<byte[]> SmallAsync(string path, int px)
    {
        var made = folder.Length == 0 ? "" : Path.Combine(folder, Convert.ToHexStringLower(SHA1.HashData(Encoding.UTF8.GetBytes($"{path}|{File.GetLastWriteTimeUtc(path).Ticks}"))) + $"-{px}.jpg");
        if (made.Length > 0 && File.Exists(made)) return await File.ReadAllBytesAsync(made).ConfigureAwait(false);
        var original = await File.ReadAllBytesAsync(path).ConfigureAwait(false);
        var small = await ShrinkAsync(original, px, long.MaxValue).ConfigureAwait(false);
        if (made.Length > 0 && small != original)
            try { await File.WriteAllBytesAsync(made, small).ConfigureAwait(false); }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.Interface, "No se pudo guardar una portada achicada", e); }
        return small;
    }

    /// <summary>La portada de un álbum como se guarda en la biblioteca: de hasta 1000 px, el tamaño más grande en que se ve. Null si Windows no la puede abrir.</summary>
    public static async Task<byte[]?> ForStoreAsync(byte[] image)
    {
        try { return await ShrinkAsync(image, Sizes[^1], 700_000).ConfigureAwait(false); }
        catch (Exception e) { Log.Warn(Area.Scan, "Una portada no es una imagen que Windows pueda abrir", e); return null; }
    }

    /// <summary>En JPEG, con el lado corto de ese tamaño. Si ya es chica y pesa menos de <paramref name="most"/>, tal cual.</summary>
    private static async Task<byte[]> ShrinkAsync(byte[] original, int px, long most)
    {
        using var source = await StreamOf(original).ConfigureAwait(false);
        var decoder = await BitmapDecoder.CreateAsync(source).AsTask().ConfigureAwait(false);
        var (w, h) = (decoder.OrientedPixelWidth, decoder.OrientedPixelHeight);
        if (Math.Min(w, h) <= px * 1.3 && original.Length <= most) return original;
        var k = Math.Min(1, (double)px / Math.Min(w, h));
        var size = new BitmapTransform { ScaledWidth = (uint)Math.Round(decoder.PixelWidth * k), ScaledHeight = (uint)Math.Round(decoder.PixelHeight * k), InterpolationMode = BitmapInterpolationMode.Fant };
        var data = await decoder.GetPixelDataAsync(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Ignore, size, ExifOrientationMode.RespectExifOrientation, ColorManagementMode.ColorManageToSRgb).AsTask().ConfigureAwait(false);
        var turned = decoder.OrientedPixelWidth != decoder.PixelWidth;
        using var target = new InMemoryRandomAccessStream();
        var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.JpegEncoderId, target).AsTask().ConfigureAwait(false);
        encoder.SetPixelData(BitmapPixelFormat.Bgra8, BitmapAlphaMode.Ignore, turned ? size.ScaledHeight : size.ScaledWidth, turned ? size.ScaledWidth : size.ScaledHeight, 96, 96, data.DetachPixelData());
        await encoder.FlushAsync().AsTask().ConfigureAwait(false);
        var small = new byte[target.Size];
        target.Seek(0);
        using var reader = new DataReader(target);
        await reader.LoadAsync((uint)target.Size).AsTask().ConfigureAwait(false);
        reader.ReadBytes(small);
        return small;
    }

    private static async Task<InMemoryRandomAccessStream> StreamOf(byte[] file)
    {
        var stream = new InMemoryRandomAccessStream();
        using var writer = new DataWriter(stream);
        writer.WriteBytes(file);
        await writer.StoreAsync();
        writer.DetachStream();
        stream.Seek(0);
        return stream;
    }

    /// <summary>La portada que trae un archivo de música, para lo que no está en la biblioteca.</summary>
    public static async Task<ImageSource?> OfFileAsync(byte[] file)
    {
        try
        {
            var image = new BitmapImage { DecodePixelWidth = 1000 };
            using var stream = await StreamOf(file);
            await image.SetSourceAsync(stream);
            return image;
        }
        catch (Exception e) { Log.Warn(Area.Interface, "No se pudo abrir la portada de un archivo", e); return null; }
    }

    /// <summary>Los colores que salen de una portada; null si no se pudo leer.</summary>
    public static async Task<CoverColors?> ColorsAsync(string key, Func<byte[]> read)
    {
        if (Colors.TryGetValue(key, out var known)) return known;
        CoverColors? found = null;
        try
        {
            found = await Task.Run(async () =>
            {
                using var stream = await StreamOf(read()).ConfigureAwait(false);
                return await CoverColors.FromAsync(stream).ConfigureAwait(false);
            });
        }
        catch (Exception e) { Log.Warn(Area.Interface, "No se pudieron sacar los colores de una portada", e); }
        return Colors[key] = found;
    }
}

/// <summary>Una portada en pantalla, con esquinas redondeadas; una nota musical cuando no hay.</summary>
internal sealed partial class CoverView : Grid
{
    private readonly Border picture = new();
    private readonly ImageBrush brush = new() { Stretch = Stretch.UniformToFill };
    private readonly Border instead;
    private readonly double wanted;
    private string? path;

    /// <param name="size">El lado, y el tamaño en que se pide la imagen. Con <paramref name="stretches"/>, ocupa lo que le den.</param>
    public CoverView(Scheme s, double size, CornerRadius radius, bool stretches = false, IconData? icon = null)
    {
        wanted = size;
        if (!stretches) (Width, Height) = (size, size);
        var note = new Glyph(icon ?? Icons.Note, s.Ink, Math.Round(size * .36));
        instead = new Border { Background = s.Sheet, CornerRadius = radius, Child = new Border { Background = s.Chip, CornerRadius = radius, Child = note } };   // opaco: detrás puede haber una sombra
        (picture.CornerRadius, picture.Background, picture.Visibility) = (radius, brush, Visibility.Collapsed);
        Children.Add(instead);
        Children.Add(picture);
        VerticalAlignment = stretches ? VerticalAlignment.Stretch : VerticalAlignment.Center;
    }
    public CoverView(Scheme s, double size, double radius) : this(s, size, new CornerRadius(radius)) { }

    /// <summary>Muestra la imagen de ese archivo. Si mientras llega se pide otra, gana la última.</summary>
    public void Show(string? file)
    {
        if (path == file && (file == null || brush.ImageSource != null)) return;
        path = file;
        var scale = XamlRoot?.RasterizationScale ?? 1;
        if (file == null) { Put(null); return; }
        if (Covers.Now(file, wanted, scale) is { } ready) { Put(ready); return; }
        Put(null);
        _ = LoadAsync(file, scale);
    }

    private async Task LoadAsync(string file, double scale)
    {
        var image = await Covers.GetAsync(file, wanted, scale);
        if (path == file && image != null) Put(image);
    }

    /// <summary>Una imagen que no viene de un archivo de portada.</summary>
    public void Show(ImageSource? image) { path = null; Put(image); }

    private void Put(ImageSource? image)
    {
        brush.ImageSource = image;
        picture.Visibility = image != null ? Visibility.Visible : Visibility.Collapsed;
        instead.Visibility = image == null ? Visibility.Visible : Visibility.Collapsed;
    }

    /// <summary>La portada de una playlist: cuatro de sus álbumes, uno, o el ícono.</summary>
    public static FrameworkElement Mosaic(Scheme s, double size, double radius, IReadOnlyList<string> covers, IconData? icon = null)
    {
        if (covers.Count < 4)
        {
            var one = new CoverView(s, size, new CornerRadius(radius), icon: icon);
            if (covers.Count > 0) one.Show(covers[0]);
            return one;
        }
        var g = new Grid { Width = size, Height = size, RowDefinitions = { new(), new() }, ColumnDefinitions = { new(), new() }, VerticalAlignment = VerticalAlignment.Center };
        for (var i = 0; i < 4; i++)
        {
            var part = new CoverView(s, size / 2, new CornerRadius(i == 0 ? radius : 0, i == 1 ? radius : 0, i == 3 ? radius : 0, i == 2 ? radius : 0), stretches: true);
            part.Show(covers[i]);
            g.Children.Add(part.At(i / 2, i % 2));
        }
        return g;
    }
}
