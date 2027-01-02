using System.Diagnostics;
using System.Runtime.InteropServices;
using Microsoft.UI.Xaml;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Sample;
using Nimbeat.Shell;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El recorrido automático (<c>--recorrido carpeta</c>): con la app abierta una sola vez, pasa por cada pantalla de
/// <see cref="MainWindow.Screens"/> en claro, en oscuro y en inglés, y guarda una captura de cada una. Termina con código distinto de 0 si una pantalla
/// falla o si se anota un error en el registro. Una pantalla nueva se agrega solo en esa lista.
/// </summary>
internal static partial class Tour
{
    private static readonly TimeSpan Settle = TimeSpan.FromMilliseconds(700), Most = TimeSpan.FromSeconds(30);

    public static async Task RunAsync(MainWindow window, Services app, string folder)
    {
        Directory.CreateDirectory(folder);
        var handle = window.Handle;   // solo se le puede pedir a la ventana desde su hilo
        var (report, failed, clock) = (new List<string>(), 0, Stopwatch.StartNew());
        void Note(string line) { report.Add($"{clock.Elapsed:mm\\:ss}  {line}"); }

        async Task Step(string name, Func<Task> work)
        {
            var errors = Log.Errors;
            try
            {
                await work().WaitAsync(Most);
                if (Log.Errors == errors) { Note("bien   " + name); return; }
                Note("ERROR  " + name + ": se anotó un error en el registro");
            }
            catch (Exception e) { Note($"ERROR  {name}: {Log.Error(Area.Interface, "El recorrido falló en " + name, e)} {e.GetType().Name}: {e.Message}"); }
            failed++;
        }

        if (Log.Errors > 0) { Note($"ERROR  al abrir: {Log.Errors} errores en el registro"); failed++; }
        await Step("la base y las credenciales", () => CheckAsync(app));
        foreach (var (pass, dark, language) in new[] { ("claro", false, "es"), ("oscuro", true, "es"), ("ingles", false, "en") })
        {
            window.UseTheme(dark);
            Tx.Use(language);                 // la ventana se vuelve a dibujar en el otro idioma, sin reiniciar
            await Task.Delay(Settle);
            foreach (var name in window.Screens.Select(s => s.Name))
                await Step($"{pass}-{name}", async () =>
                {
                    await window.Screens.First(s => s.Name == name).Show();
                    await Task.Delay(Settle);
                    var png = await Task.Run(() => Capture(handle));
                    await File.WriteAllBytesAsync(Path.Combine(folder, $"{pass}-{name}.png"), png);
                });
        }
        Note(failed == 0 ? "Recorrido completo, sin errores" : $"{failed} pasos con errores");
        await File.WriteAllLinesAsync(Path.Combine(folder, "recorrido.txt"), report);
        Program.ExitCode = failed == 0 ? 0 : 1;
        window.Close();
    }

    /// <summary>Lo que solo se puede probar en Windows: el cifrado de las claves y la base compilada a nativo.</summary>
    private static async Task CheckAsync(Services app)
    {
        const string name = "prueba.recorrido", secret = "clave de prueba ñ";
        app.Credentials.Put(name, secret);
        var back = app.Credentials.Get(name);
        app.Credentials.Remove(name);
        if (back != secret) throw new InvalidOperationException("La credencial no volvió igual");
        if ((await File.ReadAllTextAsync(app.Paths.Credentials)).Contains("prueba.recorrido")) throw new InvalidOperationException("La credencial quedó guardada");
        var db = await app.Library;
        var (songs, found, own) = await db.ReadAsync(s => (s.Tracks.Count(), s.Tracks.Search("te para tres").Count, s.Albums.Rows(SourceKind.OwnSources).Count));
        if (app.Options.Sample && (songs < 100 || found != 1 || own == 0)) throw new InvalidOperationException($"La biblioteca de ejemplo no está completa: {songs} canciones, {found} encontradas, {own} álbumes propios");
    }

    /// <summary>La ventana como se ve, también lo que dibuja la tarjeta gráfica, en PNG.</summary>
    private static unsafe byte[] Capture(nint window)
    {
        if (!GetWindowRect(window, out var r)) throw new InvalidOperationException("La ventana no existe");
        var (w, h) = (r.Right - r.Left, r.Bottom - r.Top);
        var screen = GetDC(0);
        var dc = CreateCompatibleDC(screen);
        var info = new BitmapInfo { Size = 40, Width = w, Height = -h, Planes = 1, Bits = 32 };   // alto negativo: de arriba abajo
        var bitmap = CreateDIBSection(dc, &info, 0, out var bits, 0, 0);
        var old = SelectObject(dc, bitmap);
        try
        {
            if (bitmap == 0 || !PrintWindow(window, dc, 2)) throw new InvalidOperationException("Windows no entregó la imagen de la ventana");
            GdiFlush();
            return Png.Encode(new ReadOnlySpan<byte>((void*)bits, w * h * 4), w, h);
        }
        finally
        {
            SelectObject(dc, old);
            DeleteObject(bitmap);
            DeleteDC(dc);
            ReleaseDC(0, screen);
        }
    }

    [StructLayout(LayoutKind.Sequential)] private struct Rect { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)] private struct BitmapInfo { public int Size, Width, Height; public short Planes, Bits; public int Compression, ImageSize, X, Y, Used, Important, Colors; }

    [LibraryImport("user32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool GetWindowRect(nint window, out Rect rect);
    [LibraryImport("user32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool PrintWindow(nint window, nint dc, uint flags);
    [LibraryImport("user32")] private static partial nint GetDC(nint window);
    [LibraryImport("user32")] private static partial int ReleaseDC(nint window, nint dc);
    [LibraryImport("gdi32")] private static partial nint CreateCompatibleDC(nint dc);
    [LibraryImport("gdi32")] private static unsafe partial nint CreateDIBSection(nint dc, BitmapInfo* info, uint usage, out nint bits, nint section, uint offset);
    [LibraryImport("gdi32")] private static partial nint SelectObject(nint dc, nint thing);
    [LibraryImport("gdi32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool DeleteObject(nint thing);
    [LibraryImport("gdi32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool DeleteDC(nint dc);
    [LibraryImport("gdi32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool GdiFlush();
}
