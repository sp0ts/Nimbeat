using System.Diagnostics;
using System.Runtime.InteropServices;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Player;
using Nimbeat.Sample;
using Nimbeat.Shell;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El recorrido automático (<c>--recorrido carpeta</c>): con la app abierta una sola vez, pasa por cada pantalla de <see cref="Pages"/> con sus estados, por Reproduciendo y por el marco, en claro,
/// en oscuro y en inglés, y por algunas en la ventana más chica y en una grande; guarda una captura de cada una. Termina con código distinto de 0 si algo falla o si se anota un error
/// en el registro. Una pantalla nueva entra sola.
/// </summary>
internal static partial class Tour
{
    private static readonly TimeSpan Settle = TimeSpan.FromMilliseconds(600), Most = TimeSpan.FromSeconds(30);
    private static readonly string[] Sizes = ["albumes", "canciones", "album", "album-abajo", "reproduciendo", "cola-agregadas", "ruta-procesada", "sonido", "salidas", "salida", "ecualizador", "ecualizador-parametrico", "ajustes-reproduccion", "ajustes-apariencia", "calidad-cola", "fuentes", "fuente", "buscador", "atajos", "menu-todo", "panel-encima"], Narrow = ["menu-todo", "panel-encima"];

    /// <summary>Lo que no es una pantalla: las vistas de Reproduciendo, los menús, los paneles y los avisos.</summary>
    private static readonly PageState[] Rest =
    [
        .. TourSound.States,
        new("reproduciendo", (h, _) => Over(h, NowViews.Summary), h => h.Places.ShowOver(null)), new("cola", (h, _) => Over(h, NowViews.Queue), h => h.Places.ShowOver(null)), new("ruta", (h, _) => Over(h, NowViews.Path), h => h.Places.ShowOver(null)),
        new("cola-agregadas", async (h, _) =>
        {
            await h.Player.AddAsync([.. (await h.Library.Songs(SourceKind.OwnSources)).Take(2)], next: true);
            h.Settings.Repeat.Value = Settings.RepeatMode.One;
            await Over(h, NowViews.Queue);
        }, h => { h.Settings.Repeat.Value = Settings.RepeatMode.Off; h.Player.Music.Remove([.. h.Player.Music.Upcoming.Where(s => s.Added)]); h.Places.ShowOver(null); }),
        // Un DSD por DoP con la barra a la mitad: el volumen no se puede bajar y tiene que preguntar antes de sonar (D-340).
        new("volumen-maximo", async (h, _) =>
        {
            h.Player.Volume = 0.5;
            await h.Player.PlayAsync([.. (await h.Library.Songs(SourceKind.OwnSources)).Where(s => s.Dsd).Take(3)], 0, Origin.Library);
            for (var i = 0; i < 40 && !h.Dialogs.Open; i++) await Task.Delay(50);
            if (!h.Dialogs.Open || h.Player.Playing) throw new InvalidOperationException($"Tenía que preguntar antes de sonar al máximo: {h.Player.Music.VolumeControl}, {h.Player.Path?.Title}");
        }, h => { h.Player.Volume = 1; h.Player.RestoreSample(); }),
        new("nada-sonando", (h, _) => { h.Player.ClearSample(); return Over(h, NowViews.Nothing); }, h => { h.Places.ShowOver(null); h.Player.RestoreSample(); }),
        new("panel-ruta", (h, _) => { h.Settings.NowTab.Value = "ruta"; return Task.CompletedTask; }, h => h.Settings.NowTab.Value = "cola"),
        new("panel-cerrado", (h, _) => { h.Settings.NowPanel.Value = "closed"; return Task.CompletedTask; }, h => h.Settings.NowPanel.Value = ""),
        new("menu-angosto", (h, _) => { h.Settings.SideMenu.Value = "slim"; return Task.CompletedTask; }, h => h.Settings.SideMenu.Value = ""),
        new("menu-archivo", (h, _) => Menu(h, 0)), new("menu-reproduccion", (h, _) => Menu(h, 1)), new("menu-ver", (h, _) => Menu(h, 2)), new("menu-ayuda", (h, _) => Menu(h, 3)),
        new("menu-todo", (h, _) => Menu(h, 0)), new("panel-encima", (h, _) => { h.Do.Panel.Do(); return Task.CompletedTask; }, h => h.Do.Panel.Do()),
        new("sonido", async (h, _) => { h.Window.Frame.OpenSound(); await Task.Delay(300); TourSound.VolumeInSight(h); }),
        new("buscador", (h, _) => h.Window.Frame.Title.Search("los"), h => h.Window.Frame.Title.Search(null)),
        new("atajos", (h, _) => { h.Do.Shortcuts.Do(); return Task.Delay(300); }), new("playlist-nueva", (h, _) => { h.Do.NewPlaylist.Do(); return Task.Delay(300); }),
        new("aviso", (h, _) => { h.Snack.Say(Tx.liked_done, () => { }); return Task.CompletedTask; }), new("aviso-cierre", (h, _) => { h.Window.SayCrash(); return Task.CompletedTask; }, h => h.Snack.Hide()),
    ];
    private static Task Over(Hub h, string view) { h.Places.ShowOver(view); return Task.CompletedTask; }
    private static Task Menu(Hub h, int at) { h.Window.Frame.Title.OpenMenu(at); return Task.CompletedTask; }

    /// <summary>Abre una pantalla o un estado por su nombre (<c>--pantalla</c>).</summary>
    public static async Task ShowAsync(Hub hub, string name)
    {
        var (entry, state) = Find(name);
        if (entry != null)
        {
            hub.Places.Go(entry.Sample == null ? new(entry.Name) : await entry.Sample(hub));
            await hub.Window.Frame.Page!.Ready;
        }
        else if (name != "menu-todo") { hub.Places.Go(new(Pages.First)); await hub.Window.Frame.Page!.Ready; }
        hub.Window.Frame.Page!.ScrollTo(0);
        if (state == null) return;
        await state.Show(hub, hub.Window.Frame.Page!);
        if (name.StartsWith("menu-", StringComparison.Ordinal) && name != "menu-angosto") 
        {
            await Task.Delay(400);
            var shown = VisualTreeHelper.GetOpenPopupsForXamlRoot(hub.Root.XamlRoot).Select(p => p.Child).OfType<MenuFlyoutPresenter>().FirstOrDefault();
            if (Menus.Open == null || shown == null) throw new InvalidOperationException($"El menú no se abrió: {Menus.Open != null}, {shown != null}");
            var at = shown.TransformToVisual(hub.Root).TransformBounds(new(0, 0, shown.ActualWidth, shown.ActualHeight));
            if (at.Width < 50 || at.Left < 0 || at.Top < 0 || at.Right > hub.Root.ActualWidth || at.Bottom > hub.Root.ActualHeight) throw new InvalidOperationException($"El menú quedó en {at}");
        }
    }

    private static (PageEntry?, PageState?) Find(string name)
    {
        foreach (var p in Pages.Registered) { if (p.Name == name) return (p, null); if (Array.Find(p.States, s => s.Name == name) is { } s) return (p, s); }
        return (null, Array.Find(Rest, s => s.Name == name));
    }

    /// <summary>Cierra lo que haya quedado abierto.</summary>
    private static async Task TidyAsync(Hub hub, PageState? state)
    {
        Menus.Open?.Hide();
        foreach (var p in VisualTreeHelper.GetOpenPopupsForXamlRoot(hub.Root.XamlRoot)) if (p.Child is FlyoutPresenter or MenuFlyoutPresenter) p.IsOpen = false;
        hub.Dialogs.Close();
        state?.Undo?.Invoke(hub);
        await hub.Player.Restoring;
        hub.Snack.Hide();
        await Task.Delay(120);
    }

    public static async Task RunAsync(MainWindow window, Services app, string folder)
    {
        Directory.CreateDirectory(folder);
        var (hub, handle) = (window.Hub, window.Handle);   // solo se le puede pedir a la ventana desde su hilo
        var (report, failed, clock) = (new List<string>(), 0, Stopwatch.StartNew());
        void Note(string line) => report.Add($"{clock.Elapsed:mm\\:ss}  {line}");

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
            await File.WriteAllLinesAsync(Path.Combine(folder, "recorrido.txt"), report);
        }

        async Task Shot(string pass, string name)
        {
            var state = Find(name).Item2;
            await Step($"{pass}-{name}", async () =>
            {
                await ShowAsync(hub, name);
                await Task.Delay(Settle);
                var png = await Task.Run(() => Capture(handle));
                await File.WriteAllBytesAsync(Path.Combine(folder, $"{pass}-{name}.png"), png);
            });
            await TidyAsync(hub, state);
        }

        Motion.Off = true;
        if (Log.Errors > 0) { Note($"ERROR  al abrir: {Log.Errors} errores en el registro"); failed++; }
        await Step("la base y las credenciales", () => CheckAsync(app));
        await Step("lo que suena", hub.Player.StartSampleAsync);
        await Step("volver al lugar exacto", () => ComeBackAsync(hub));
        await Step("las listas muestran lo nuevo", () => FollowAsync(hub));
        foreach (var (what, check) in TourSound.Checks) { await Step(what, () => check(hub)); await TidyAsync(hub, null); await hub.Player.StartSampleAsync(); }
        // En claro y en inglés, todo; en oscuro, las pantallas y lo que tiene colores propios; en los otros tamaños, las que se acomodan.
        string[] dark = [.. Pages.Registered.Select(p => p.Name), "seleccion", "ecualizador-encendido", "ruta-procesada", "ruta-bluetooth", "ruta-niveles", "calidad-cola", "sonido", "buscador", "menu-ver", "menu-cancion", "aviso", "cola-agregadas", "nada-sonando"];
        string[] all = [.. Pages.Registered.SelectMany(p => p.States.Select(s => s.Name).Prepend(p.Name)), .. Rest.Select(r => r.Name)];
        foreach (var (pass, night, language, size, which) in new[]
        {
            ("claro", false, "es", (1180, 780), all), ("oscuro", true, "es", (1180, 780), dark), ("ingles", false, "en", (1180, 780), all), ("chica", false, "es", (820, 580), Sizes), ("grande", true, "es", (1600, 900), Sizes),
        })
        {
            window.UseTheme(night);
            window.Resize(size.Item1, size.Item2);
            Tx.Use(language);                 // la ventana se vuelve a dibujar en el otro idioma, sin reiniciar
            hub.Places.Go(new(Pages.First));
            await hub.Player.StartSampleAsync();
            await Task.Delay(Settle);
            foreach (var name in which) if (!Narrow.Contains(name) || size.Item1 < 1100) await Shot(pass, name);
        }
        Note(failed == 0 ? "Recorrido completo, sin errores" : $"{failed} pasos con errores");
        await File.WriteAllLinesAsync(Path.Combine(folder, "recorrido.txt"), report);
        Program.ExitCode = failed == 0 ? 0 : 1;
        window.Leave();
    }

    /// <summary>Desplazarse, elegir, irse y volver: todo tiene que quedar igual.</summary>
    private static async Task ComeBackAsync(Hub hub)
    {
        string Focus() => Microsoft.UI.Xaml.Input.FocusManager.GetFocusedElement(hub.Root.XamlRoot) is FrameworkElement e ? $"lo tiene {e.GetType().Name} «{Microsoft.UI.Xaml.Automation.AutomationProperties.GetName(e)}»" : "nadie lo tiene";
        await ShowAsync(hub, "canciones");
        var table = ((SongsPage)hub.Window.Frame.Page!).Table!;
        table.Choose(60, 62);
        table.Focus(61, FocusState.Keyboard);
        await Task.Delay(Settle);
        var before = hub.Window.Frame.Page!.ScrollOffset;
        if (table.FocusedRow != 61) throw new InvalidOperationException($"No tomó el foco: {Focus()}");
        await ShowAsync(hub, "album");
        await Task.Delay(Settle);
        hub.Do.Back.Do();
        await hub.Window.Frame.Page!.Ready;
        await Task.Delay(Settle);
        var (page, back) = (hub.Window.Frame.Page!, ((SongsPage)hub.Window.Frame.Page!).Table!);
        if (before < 100 || Math.Abs(page.ScrollOffset - before) > 2) throw new InvalidOperationException($"No volvió a donde estaba: {before:0} y {page.ScrollOffset:0}");
        if (back.Count != 2) throw new InvalidOperationException($"Se perdió lo elegido: {back.Count}");
        if (back.FocusedRow != 61) throw new InvalidOperationException($"Se perdió el foco: {Focus()}");
        back.Clear();
    }

    /// <summary>Con la lista a la vista, llegan otras canciones: las filas tienen que ser las nuevas.</summary>
    private static async Task FollowAsync(Hub hub)
    {
        static T? Find<T>(DependencyObject e) where T : class
        {
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(e); i++) { var c = VisualTreeHelper.GetChild(e, i); if ((c as T ?? Find<T>(c)) is { } t) return t; }
            return null;
        }
        await ShowAsync(hub, "canciones");
        await Task.Delay(Settle);
        var songs = await hub.Library.Songs(SourceKind.OwnSources);
        foreach (var part in new[] { songs.Skip(40).Take(30), songs.Skip(90).Take(12) })
        {
            IReadOnlyList<SongRow> list = [.. part];
            await hub.Player.PlayAsync(list, 0, Origin.Library);
            ((SongsPage)hub.Window.Frame.Page!).Table!.Show(list);
            await Task.Delay(Settle);
            if (Find<QueueList>(hub.Root) is not { UpToDate: true }) throw new InvalidOperationException("La cola muestra canciones de la lista anterior");
            if (!((SongsPage)hub.Window.Frame.Page!).Table!.UpToDate) throw new InvalidOperationException("La tabla muestra canciones de la lista anterior");
        }
        await hub.Player.StartSampleAsync();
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
    internal static unsafe byte[] Capture(nint window)
    {
        if (!GetClientRect(window, out var r)) throw new InvalidOperationException("La ventana no existe");
        var (w, h) = (r.Right - r.Left, r.Bottom - r.Top);
        var screen = GetDC(0);
        var dc = CreateCompatibleDC(screen);
        var info = new BitmapInfo { Size = 40, Width = w, Height = -h, Planes = 1, Bits = 32 };   // alto negativo: de arriba abajo
        var bitmap = CreateDIBSection(dc, &info, 0, out var bits, 0, 0);
        var old = SelectObject(dc, bitmap);
        try
        {
            if (bitmap == 0 || !PrintWindow(window, dc, 3)) throw new InvalidOperationException("Windows no entregó la imagen de la ventana");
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

    [LibraryImport("user32")] [return: MarshalAs(UnmanagedType.Bool)] private static partial bool GetClientRect(nint window, out Rect rect);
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
