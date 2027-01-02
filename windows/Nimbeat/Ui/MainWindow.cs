using Microsoft.UI;
using Microsoft.UI.Input;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Shell;
using Nimbeat.Texts;
using Windows.ApplicationModel.DataTransfer;
using Windows.Graphics;
using Windows.Storage;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// La ventana: su tamaño y su lugar, el tema, los colores de la portada, los atajos y lo que se suelta en ella. Lo que se ve lo arma <see cref="FrameView"/>, que se vuelve a crear al cambiar el
/// idioma; el historial y el reproductor siguen en <see cref="Ui.Hub"/>.
/// </summary>
internal sealed partial class MainWindow : Window
{
    private const int FirstWidth = 1180, FirstHeight = 780, LeastWidth = 820, LeastHeight = 580;
    private readonly Services app;
    private readonly Options options;
    private readonly Grid root = new();
    private readonly DropZones drop;
    private readonly Windows.UI.ViewManagement.UISettings system = new();
    private readonly InputNonClientPointerSource caption;
    private bool? chosenDark;          // pedido con --tema o por el recorrido; si no, lo que digan los ajustes
    private Song? colored;
    private RectInt32[] regions = [];
    private bool closed;

    public MainWindow(Services app)
    {
        (this.app, options) = (app, app.Options);
        chosenDark = options.Dark;
        CoverColors.Rest(app.Settings.Resting.Value);
        Ambient.Use(IsDark(), CoverColors.Resting);
        Covers.Open(app.Paths.SmallArt);
        caption = InputNonClientPointerSource.GetForWindowId(AppWindow.Id);
        SetUpWindow();

        Hub = new Hub(this, app);
        drop = new DropZones(Hub);
        Content = root;
        foreach (var c in Hub.Do.WithKeys) root.KeyboardAccelerators.Add(c.Keys!.Accelerator(() => Press(c)));
        Shortcut(VirtualKey.F10, () => Frame.Title.OpenMenus());
        root.KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;
        root.KeyDown += (_, e) => { if (e.Key == VirtualKey.Escape) e.Handled = Frame.Escape(); };
        root.PointerPressed += OnMouseButtons;
        SetUpDrop();
        Build();
        UseTheme();

        system.ColorValuesChanged += (_, _) => DispatcherQueue.TryEnqueue(() => UseTheme());
        system.TextScaleFactorChanged += (_, _) => DispatcherQueue.TryEnqueue(() => { Metrics.Read(); Build(); });
        app.Settings.Theme.Changed += () => UseTheme();
        app.Settings.Resting.Changed += () => { CoverColors.Rest(app.Settings.Resting.Value); Recolor(); };
        app.Settings.CoverColor.Changed += Recolor;
        app.Settings.Language.Changed += () => Tx.Use(app.Settings.Language.Value);
        Tx.LanguageChanged += () => DispatcherQueue.TryEnqueue(Build);
        Hub.Player.SongChanged += Recolor;
        Closed += (_, _) => { Remember(); closed = true; Hub.Player.Dispose(); };
        // Antes de irse: soltar el DAC y guardar por dónde iba la cola.
        AppWindow.Closing += (_, e) => { e.Cancel = true; Leave(); };
        CompositionTarget.Rendered += FirstFrame;
    }

    public Hub Hub { get; }
    public FrameView Frame { get; private set; } = null!;
    public FrameworkElement Root => root;
    /// <summary>Lo que ocupan el reproductor y la barra de estado.</summary>
    public double Foot => Frame.FootHeight;
    public nint Handle => Win32Interop.GetWindowFromWindowId(AppWindow.Id);

    /// <summary>Crea el marco. Se repite al cambiar el idioma o el tamaño del texto: se leen al dibujar. La pantalla vuelve tal como estaba.</summary>
    private void Build()
    {
        Frame?.Page?.Save();
        Hub.Snack.Hide();
        root.Children.Clear();
        Frame = new FrameView(Hub);
        root.Children.Add(Frame);
        root.Children.Add(drop.Draw());
    }

    // ------------------------------------------------------------- la ventana

    private void SetUpWindow()
    {
        Title = "Nimbeat";
        ExtendsContentIntoTitleBar = true;
        AppWindow.TitleBar.PreferredHeightOption = TitleBarHeightOption.Standard;
        AppWindow.TitleBar.ButtonBackgroundColor = AppWindow.TitleBar.ButtonInactiveBackgroundColor = Colors.Transparent;
        AppWindow.SetIcon(System.IO.Path.Combine(AppContext.BaseDirectory, "Assets", "nimbeat.ico"));
        var scale = GetDpiForWindow(Handle) / 96.0;
        if (AppWindow.Presenter is OverlappedPresenter p) (p.PreferredMinimumWidth, p.PreferredMinimumHeight) = ((int)(LeastWidth * scale), (int)(LeastHeight * scale));
        Place(scale);
        AppWindow.Changed += (_, e) => { if (e.DidPositionChange || e.DidSizeChange || e.DidPresenterChange) Remember(); };
    }

    // Donde quedó la última vez, si esa pantalla sigue ahí; si no, a su tamaño y al centro. Nunca más grande que la pantalla.
    private void Place(double scale)
    {
        var was = app.Settings.WindowPlace.Value;
        var fixedSize = options.Tour.Length > 0;
        RectInt32 wanted = was.Count == 4 && !fixedSize ? new(was[0], was[1], was[2], was[3]) : new(0, 0, (int)(FirstWidth * scale), (int)(FirstHeight * scale));
        var area = (was.Count == 4 && !fixedSize ? DisplayArea.GetFromRect(wanted, DisplayAreaFallback.Nearest) : DisplayArea.GetFromWindowId(AppWindow.Id, DisplayAreaFallback.Primary)).WorkArea;
        var (w, h) = (Math.Min(wanted.Width, area.Width), Math.Min(wanted.Height, area.Height));
        var (x, y) = was.Count == 4 && !fixedSize
            ? (Math.Clamp(wanted.X, area.X, area.X + area.Width - w), Math.Clamp(wanted.Y, area.Y, area.Y + area.Height - h))
            : (area.X + (area.Width - w) / 2, area.Y + (area.Height - h) / 2);
        AppWindow.MoveAndResize(new(x, y, w, h));
        if (was.Count != 4 || fixedSize) Resize(Math.Min(FirstWidth, (int)(area.Width / scale)), Math.Min(FirstHeight, (int)(area.Height / scale)));   // el tamaño de la maqueta es el de adentro, sin los bordes de Windows
        if (app.Settings.WindowMaximized.Value && !fixedSize && AppWindow.Presenter is OverlappedPresenter p) p.Maximize();
    }

    // Maximizada o minimizada, se recuerda el lugar que tenía antes.
    private void Remember()
    {
        if (options.Tour.Length > 0 || AppWindow.Presenter is not OverlappedPresenter p || p.State == OverlappedPresenterState.Minimized) return;
        app.Settings.WindowMaximized.Value = p.State == OverlappedPresenterState.Maximized;
        if (p.State == OverlappedPresenterState.Restored) app.Settings.WindowPlace.Value = new([AppWindow.Position.X, AppWindow.Position.Y, AppWindow.Size.Width, AppWindow.Size.Height]);
    }

    /// <summary>Cambia el tamaño, en píxeles de la maqueta: el recorrido automático.</summary>
    public void Resize(int width, int height)
    {
        var scale = GetDpiForWindow(Handle) / 96.0;
        if (!GetClientRect(Handle, out var inside)) return;
        AppWindow.Resize(new((int)(width * scale) + AppWindow.Size.Width - inside.Right, (int)(height * scale) + AppWindow.Size.Height - inside.Bottom));   // ResizeClient suma la barra de título, que aquí es nuestra
    }

    /// <summary>Qué partes de la barra de título reciben clics; con el resto se mueve la ventana.</summary>
    public void SetRegions()
    {
        if (closed || root.XamlRoot == null || Frame == null) return;
        var scale = root.XamlRoot.RasterizationScale;
        Frame.Title.Leave(AppWindow.TitleBar.RightInset / scale);
        var now = Frame.Title.Clickable.Where(e => e.ActualWidth > 0 && e.XamlRoot != null).Select(e =>
        {
            var r = e.TransformToVisual(null).TransformBounds(new(0, 0, e.ActualWidth, e.ActualHeight));
            return new RectInt32((int)(r.X * scale), (int)(r.Y * scale), (int)Math.Ceiling(r.Width * scale), (int)Math.Ceiling(r.Height * scale));
        }).ToArray();
        var bar = new RectInt32(0, 0, (int)(root.ActualWidth * scale), (int)(44 * scale));
        RectInt32[] all = [bar, .. now];
        if (all.SequenceEqual(regions)) return;
        regions = all;
        caption.SetRegionRects(NonClientRegionKind.Caption, [bar]);
        caption.SetRegionRects(NonClientRegionKind.Passthrough, now);
    }

    // ------------------------------------------------------------- tema y colores

    private bool IsDark()
    {
        if (chosenDark is { } dark) return dark;
        if (app.Settings.Theme.Value != ThemeMode.System) return app.Settings.Theme.Value == ThemeMode.Dark;
        var c = system.GetColorValue(Windows.UI.ViewManagement.UIColorType.Background);
        return c.R < 128;
    }

    /// <param name="asked">Solo por esta vez, sin guardarlo: el recorrido automático.</param>
    public void UseTheme(bool? asked = null)
    {
        chosenDark = asked ?? chosenDark;
        var dark = IsDark();
        root.RequestedTheme = dark ? ElementTheme.Dark : ElementTheme.Light;
        AppWindow.TitleBar.ButtonForegroundColor = Ambient.Rgb(dark ? 0xF5EEF2u : 0x1B1418u);
        AppWindow.TitleBar.ButtonHoverForegroundColor = AppWindow.TitleBar.ButtonPressedForegroundColor = AppWindow.TitleBar.ButtonForegroundColor;
        AppWindow.TitleBar.ButtonHoverBackgroundColor = AppWindow.TitleBar.ButtonPressedBackgroundColor = Ambient.Rgb(dark ? 0xFFFFFFu : 0x000000u, 0.10);
        if (dark != Ambient.Dark) Ambient.Use(dark);
    }

    /// <summary>La portada de lo que suena tiñe la app; sin portada, o con eso apagado, el color de reposo.</summary>
    private void Recolor() => Hub.Run(async () =>
    {
        var song = colored = Hub.Player.Current;
        CoverColors? found = null;
        if (song != null && app.Settings.CoverColor.Value)
            found = song.ArtPath is { } art ? await Covers.ColorsAsync(art, () => File.ReadAllBytes(art)) : song.File is { } file ? await Covers.ColorsAsync(file, () => AudioEngine.Cover(file) ?? throw new FileNotFoundException("Sin portada")) : null;
        if (song == colored) Ambient.Use(Ambient.Dark, found ?? CoverColors.Resting);
    });

    /// <summary>Pone la portada de una canción de la cola: la de su álbum o, si es un archivo suelto, la que trae adentro.</summary>
    public void ShowCoverOf(Song song, CoverView view)
    {
        if (song.ArtPath != null || song.TrackId > 0 || app.Options.Sample) { view.Show(song.ArtPath); return; }
        view.Show((string?)null);
        Hub.Run(async () =>
        {
            var file = await Task.Run(() => AudioEngine.Cover(song.Path));
            var image = file == null ? null : await Covers.OfFileAsync(file);
            if (Hub.Player.Current == song) view.Show(image);
        });
    }

    // ------------------------------------------------------------- teclado, mouse y lo que se suelta

    private void Shortcut(VirtualKey key, Action act) => root.KeyboardAccelerators.Add(new Shortcut(key).Accelerator(() => { act(); return true; }));

    // Con un diálogo o un menú abierto no hay atajos; y al escribir, el espacio, las flechas y Ctrl + A son del texto.
    private bool Press(Command c)
    {
        if (Hub.Dialogs.Open || Menus.Open != null) return false;
        var typing = root.XamlRoot != null && FocusManager.GetFocusedElement(root.XamlRoot) is TextBox;
        if (typing && (c.Keys!.With == VirtualKeyModifiers.None || c.Keys.Key is VirtualKey.A or VirtualKey.Left or VirtualKey.Right or VirtualKey.Up or VirtualKey.Down)) return false;
        c.Do();
        return true;
    }

    private void OnMouseButtons(object sender, PointerRoutedEventArgs e)
    {
        var p = e.GetCurrentPoint(null).Properties;
        if (p.IsXButton1Pressed) { e.Handled = true; Hub.Do.Back.Do(); } else if (p.IsXButton2Pressed) { e.Handled = true; Hub.Do.Forward.Do(); }
    }

    private void SetUpDrop()
    {
        root.AllowDrop = true;
        root.DragOver += (_, e) =>
        {
            if (!e.DataView.Contains(StandardDataFormats.StorageItems)) return;
            e.AcceptedOperation = DataPackageOperation.Copy;
            e.DragUIOverride.IsCaptionVisible = false;
            drop.Show(e.GetPosition(root));
        };
        root.DragLeave += (_, _) => drop.Hide();
        root.Drop += (_, e) =>
        {
            var act = drop.Take();
            Hub.Run(async () =>
            {
                var items = await e.DataView.GetStorageItemsAsync();
                var paths = items.Select(i => i.Path).Where(p => p.Length > 0).ToList();
                if (paths.Count > 0) act?.Invoke(paths);
            });
        };
    }

    // ------------------------------------------------------------- al abrir, y las mediciones

    private async void FirstFrame(object? sender, RenderedEventArgs e)
    {
        CompositionTarget.Rendered -= FirstFrame;
        Hub.Player.Measures.FirstFrame();
        Log.Info(Area.App, $"Primer cuadro a los {Hub.Player.Measures.StartupMs:0} ms, {Measures.Memory() >> 20} MB");
        app.Sessions.Doing("abierta");
        await StartAsync();
    }

    private async Task StartAsync()
    {
        await Hub.Player.StartAsync();
        Hub.Player.Music.Forced = options.Output switch { "exclusivo" => OutputMode.Exclusive, "compartido" => OutputMode.Shared, "silencio" => OutputMode.Silent, _ => null };
        if (options.Tour.Length > 0) { await (options.Library.Length > 0 ? TourLibrary.RunAsync(this, app, options.Library, options.Tour) : Tour.RunAsync(this, app, options.Tour)); return; }
        _ = CheckLibraryAsync();
        if (!app.Safe && !options.Sample) Hub.Run(app.Sources.StartAsync);
        if (app.LastCrash != null) SayCrash();
        else if (app.Safe) Hub.Snack.Show(Tx.safe_title, Tx.safe_body, stays: true);
        if (options.Sample) await Hub.Player.StartSampleAsync();
        if (options.Songs.Count > 0) await Hub.Player.OpenAsync(options.Songs);
        if (options.Screen.Length > 0) await Tour.ShowAsync(Hub, options.Screen);
        if (options.Scroll) await MeasureAsync();
        if (options.Measures.Length == 0) return;
        await Task.Delay(TimeSpan.FromSeconds(options.Seconds));
        await File.WriteAllTextAsync(options.Measures, Hub.Player.Measures.Text());
        Leave();
    }

    private bool leaving;
    /// <summary>Cierra la app. La ventana desaparece ya; la música se detiene y lo pendiente se guarda enseguida.</summary>
    public async void Leave()
    {
        if (leaving) return;
        leaving = true;
        Remember();
        AppWindow.Hide();
        await Hub.Player.CloseAsync();
        Close();
    }

    public void SayCrash() => Hub.Snack.Show(Tx.crash_title, Tx.crash_body, (Tx.crash_see, () => Hub.Go("diagnostico")), stays: true);

    private async Task CheckLibraryAsync()
    {
        try { if ((await app.Library).WasDamaged) Hub.Snack.Show(Tx.data_reset, stays: true); }
        catch (Exception e) { Hub.Snack.Show(Tx.library_failed, Tx.error_code(Log.Error(Area.Interface, "La app sigue sin biblioteca", e)), (Tx.crash_see, () => Hub.Go("diagnostico")), stays: true); }
    }

    /// <summary>
    /// Recorre 10.000 canciones en 6 s, a velocidad creciente, y mide el tiempo entre cuadros en el hilo de la interfaz. El desplazamiento con la rueda lo mueve otro hilo de
    /// Windows, así que es más exigente.
    /// </summary>
    private async Task MeasureAsync()
    {
        Hub.Go("canciones");
        var scroller = await ((SongsPage)Frame.Page!).ShowManyAsync(10_000);
        await Task.Delay(800);
        var (frames, done, clock) = (new List<double>(), new TaskCompletionSource(), System.Diagnostics.Stopwatch.StartNew());
        double last = 0, offset = 0;
        void Step(object? sender, object e)
        {
            var now = clock.Elapsed.TotalMilliseconds;
            var delta = now - last;
            last = now;
            if (now > 300) frames.Add(delta);   // el primer tramo es el arranque
            offset += delta * (1 + now / 1500);  // de 1.000 a 5.000 px por segundo
            scroller.ChangeView(null, offset, null, disableAnimation: true);
            if (now > 6000) done.TrySetResult();
        }
        CompositionTarget.Rendering += Step;
        await done.Task;
        CompositionTarget.Rendering -= Step;
        frames.Sort();
        var typical = frames[frames.Count / 2];
        Hub.Player.Measures.Scrolling = $"{1000 / typical:0} cuadros por segundo, {frames.Count(f => f > typical * 1.5)} de {frames.Count} tarde, 95 % en {frames[frames.Count * 95 / 100]:0.0} ms, peor {frames[^1]:0.0} ms";
        Hub.Player.Measures.Add("Desplazamiento: " + Hub.Player.Measures.Scrolling);
        Hub.Player.Measures.Add($"Memoria tras recorrer la lista: {Measures.Memory() / 1048576.0:0} MB");
    }

    [System.Runtime.InteropServices.LibraryImport("user32")]
    private static partial uint GetDpiForWindow(nint window);
    private struct Sides { public int Left, Top, Right, Bottom; }
    [System.Runtime.InteropServices.LibraryImport("user32")]
    [return: System.Runtime.InteropServices.MarshalAs(System.Runtime.InteropServices.UnmanagedType.Bool)]
    private static partial bool GetClientRect(nint window, out Sides sides);
}
