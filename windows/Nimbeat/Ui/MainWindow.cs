using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.Windows.Storage.Pickers;
using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Shell;
using Nimbeat.Texts;
using Windows.ApplicationModel.DataTransfer;
using Windows.Storage;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// La ventana. Todavía con las pantallas de la prueba técnica y Diagnóstico; el marco definitivo, con menú lateral y navegación, lo arma el
/// paso P2.
/// </summary>
internal sealed partial class MainWindow : Window
{
    private readonly Services app;
    private readonly Options options;
    private readonly Measures measures = new();
    private readonly FilePlayer player;
    private readonly Grid root = new(), pages = new();
    private readonly Notice notice = new();
    private readonly Windows.UI.ViewManagement.UISettings system = new();
    private PlayingPage playing = null!;
    private SoundPanel sound = null!;
    private ListPage? list;
    private bool? chosenDark;          // pedido con --tema o por el recorrido; si no, lo que digan los ajustes
    private string shownCover = "";

    public MainWindow(Services app)
    {
        (this.app, options) = (app, app.Options);
        chosenDark = options.Dark;
        player = new FilePlayer(DispatcherQueue, measures, app.Safe);
        Ambient.Use(IsDark(), options.Sample ? Covers.SampleColors : null);
        Screens =
        [
            ("reproduciendo", () => { notice.Hide(); return ShowPlaying(""); }), ("cola", () => ShowPlaying("cola")), ("ruta", () => ShowPlaying("ruta")),
            ("sonido", async () => { await ShowPlaying(""); await ShowSoundAsync(true); }),
            ("lista", async () => { await ShowSoundAsync(false); ShowList(true); await list!.LoadAsync(); await Task.Delay(1500); }),
            ("diagnostico", async () => { await ShowSoundAsync(false); ShowDiagnostics(); }),
            ("aviso-cierre", async () => { await ShowPlaying(""); SayCrash(); }),
        ];

        root.AllowDrop = true;
        root.DragOver += (_, e) => { if (e.DataView.Contains(StandardDataFormats.StorageItems)) e.AcceptedOperation = DataPackageOperation.Copy; };
        root.Drop += async (_, e) =>
        {
            var items = await e.DataView.GetStorageItemsAsync();
            await player.OpenAsync(items.Select(i => i.Path).Where(p => p.Length > 0).ToList());
        };
        Shortcut(VirtualKey.Space, VirtualKeyModifiers.None, player.TogglePlay);
        Shortcut(VirtualKey.Right, VirtualKeyModifiers.Control, () => _ = player.NextAsync());
        Shortcut(VirtualKey.Left, VirtualKeyModifiers.Control, () => _ = player.PreviousAsync());
        Shortcut(VirtualKey.O, VirtualKeyModifiers.Control, () => _ = PickAsync(folder: false));
        Shortcut(VirtualKey.Escape, VirtualKeyModifiers.None, () => { _ = ShowSoundAsync(false); Show(playing); });
        Content = root;
        Build();

        SetUpWindow();
        UseTheme();
        system.ColorValuesChanged += (_, _) => DispatcherQueue.TryEnqueue(() => UseTheme());
        app.Settings.Theme.Changed += () => UseTheme();
        app.Settings.Language.Changed += () => Tx.Use(app.Settings.Language.Value);
        Tx.LanguageChanged += () => DispatcherQueue.TryEnqueue(Build);
        player.Changed += () => { playing.Refresh(); list?.Refresh(); };
        player.SongChanged += () => { playing.SongChanged(); list?.Refresh(); _ = LoadCoverAsync(); };
        Closed += (_, _) => player.Dispose();
        CompositionTarget.Rendered += FirstFrame;
    }

    /// <summary>Las pantallas de la app y cómo llegar a cada una: las usan <c>--pantalla</c> y el recorrido automático (<see cref="Tour"/>).</summary>
    public IReadOnlyList<(string Name, Func<Task> Show)> Screens { get; }
    public nint Handle => Win32Interop.GetWindowFromWindowId(AppWindow.Id);

    /// <summary>Crea las pantallas. Se repite al cambiar el idioma: los textos se leen al dibujar.</summary>
    private void Build()
    {
        root.Children.Clear();
        pages.Children.Clear();
        list = null;
        playing = new PlayingPage(player, options.Sample, () => ShowList(true), () => _ = ShowSoundAsync(sound.Visibility == Visibility.Collapsed), Menu, () => _ = PickAsync(folder: false));
        sound = new SoundPanel(player, () => _ = ShowSoundAsync(false), () => _ = MeasureAsync(), () => { _ = ShowSoundAsync(false); ShowDiagnostics(); }, app.Safe)
        {
            HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(16, 48, 16, 16), Visibility = Visibility.Collapsed,
        };
        pages.Children.Add(playing);
        root.Children.Add(pages);
        root.Children.Add(sound);
        root.Children.Add(notice);
        (shownCover, _) = ("", LoadCoverAsync());
    }

    private void SetUpWindow()
    {
        Title = "Nimbeat";
        ExtendsContentIntoTitleBar = true;
        AppWindow.TitleBar.PreferredHeightOption = TitleBarHeightOption.Standard;
        AppWindow.TitleBar.ButtonBackgroundColor = AppWindow.TitleBar.ButtonInactiveBackgroundColor = Colors.Transparent;
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "Assets", "nimbeat.ico"));
        var scale = GetDpiForWindow(Handle) / 96.0;
        AppWindow.Resize(new((int)(1180 * scale), (int)(780 * scale)));
        if (AppWindow.Presenter is OverlappedPresenter p) (p.PreferredMinimumWidth, p.PreferredMinimumHeight) = ((int)(820 * scale), (int)(580 * scale));
    }

    // ------------------------------------------------------------- tema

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
        AppWindow.TitleBar.ButtonHoverForegroundColor = AppWindow.TitleBar.ButtonForegroundColor;
        AppWindow.TitleBar.ButtonHoverBackgroundColor = Ambient.Rgb(dark ? 0xFFFFFFu : 0x000000u, 0.10);
        if (dark != Ambient.Dark) Ambient.Use(dark);
    }

    private async Task LoadCoverAsync()
    {
        var path = player.Current?.Path ?? "";
        if (path == shownCover) return;
        shownCover = path;
        var file = path.Length == 0 ? null : await Task.Run(() => AudioEngine.Cover(path));
        var cover = file == null ? null : await Covers.LoadAsync(file);
        if (path != shownCover) return;   // mientras tanto cambió la canción
        playing.SetCover(cover?.Image);
        Ambient.Use(Ambient.Dark, cover?.Colors ?? CoverColors.Resting);
    }

    // ------------------------------------------------------------- navegación y menú

    private async Task ShowSoundAsync(bool show)
    {
        if (show == (sound.Visibility == Visibility.Visible)) return;
        sound.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
        if (show) await sound.LoadAsync();
    }

    private void Show(UIElement page)
    {
        if (pages.Children.Contains(page)) return;
        pages.Children.Clear();
        pages.Children.Add(page);
    }

    private async Task ShowPlaying(string panel)
    {
        await ShowSoundAsync(false);
        Show(playing);
        playing.Open(panel);
    }

    private void ShowList(bool show)
    {
        if (show && list == null) { list = new ListPage(player, () => ShowList(false)); _ = list.LoadAsync(); }
        Show(show ? list! : playing);
    }

    private void ShowDiagnostics() => Show(new DiagnosticsPage(app, player, notice, () => Show(playing)));

    private FlyoutBase Menu()
    {
        var m = new MenuFlyout();
        MenuFlyoutItem Item(string text, Action click)
        {
            var item = new MenuFlyoutItem { Text = text, FontFamily = Ambient.Font(500) };
            item.Click += (_, _) => click();
            return item;
        }
        MenuFlyoutSubItem Choices(string title, params ReadOnlySpan<(string Text, bool On, Action Click)> all)
        {
            var sub = new MenuFlyoutSubItem { Text = title, FontFamily = Ambient.Font(500) };
            foreach (var (text, on, click) in all)
            {
                var item = new RadioMenuFlyoutItem { Text = text, IsChecked = on, GroupName = title, FontFamily = Ambient.Font(500) };
                item.Click += (_, _) => click();
                sub.Items.Add(item);
            }
            return sub;
        }
        var (theme, language) = (app.Settings.Theme, app.Settings.Language);
        m.Items.Add(Item(Tx.st_open, () => _ = PickAsync(folder: false)));
        m.Items.Add(Item(Tx.open_folder, () => _ = PickAsync(folder: true)));
        m.Items.Add(new MenuFlyoutSeparator());
        m.Items.Add(Choices(Tx.theme, (Tx.c_theme_system, theme.Value == ThemeMode.System, () => theme.Value = ThemeMode.System), (Tx.c_theme_light, theme.Value == ThemeMode.Light, () => theme.Value = ThemeMode.Light),
            (Tx.c_theme_dark, theme.Value == ThemeMode.Dark, () => theme.Value = ThemeMode.Dark)));
        m.Items.Add(Choices(Tx.language, (Tx.language_system, language.Value == "system", () => language.Value = "system"), ("Español", language.Value == "es", () => language.Value = "es"),
            ("English", language.Value == "en", () => language.Value = "en")));
        m.Items.Add(new MenuFlyoutSeparator());
        m.Items.Add(Item(Tx.diagnostics, ShowDiagnostics));
        return m;
    }

    private async Task PickAsync(bool folder)
    {
        if (folder)
        {
            var one = await new FolderPicker(AppWindow.Id) { SuggestedStartLocation = PickerLocationId.MusicLibrary }.PickSingleFolderAsync();
            if (one != null) await player.OpenAsync([one.Path]);
            return;
        }
        var picker = new FileOpenPicker(AppWindow.Id) { SuggestedStartLocation = PickerLocationId.MusicLibrary };
        foreach (var e in FilePlayer.FileTypes) picker.FileTypeFilter.Add(e);
        var files = await picker.PickMultipleFilesAsync();
        if (files.Count > 0) await player.OpenAsync(files.Select(f => f.Path).ToList());
    }

    private void Shortcut(VirtualKey key, VirtualKeyModifiers with, Action action)
    {
        var k = new KeyboardAccelerator { Key = key, Modifiers = with };
        k.Invoked += (_, e) => { e.Handled = true; action(); };
        root.KeyboardAccelerators.Add(k);
        root.KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;
    }

    // ------------------------------------------------------------- mediciones

    private async void FirstFrame(object? sender, RenderedEventArgs e)
    {
        CompositionTarget.Rendered -= FirstFrame;
        measures.FirstFrame();
        Log.Info(Area.App, $"Primer cuadro a los {measures.StartupMs:0} ms, {Measures.Memory() >> 20} MB");
        app.Sessions.Doing("abierta");
        await StartAsync();
    }

    private async Task StartAsync()
    {
        if (options.Tour.Length > 0) { await player.SetOutputAsync(null, Engine.OutputMode.Silent, dsdToPcm: false); await Tour.RunAsync(this, app, options.Tour); return; }
        _ = CheckLibraryAsync();
        if (app.LastCrash != null) SayCrash();
        else if (app.Safe) notice.Show(Tx.safe_title, Tx.safe_body, stays: true);
        var mode = options.Output switch { "compartido" => Engine.OutputMode.Shared, "silencio" => Engine.OutputMode.Silent, _ => Engine.OutputMode.Exclusive };
        await player.SetOutputAsync(null, mode, dsdToPcm: false);
        if (options.Songs.Count > 0) await player.OpenAsync(options.Songs);
        foreach (var (name, show) in Screens) if (name == options.Screen) await show();
        if (options.Scroll) await MeasureAsync();
        if (options.Measures.Length == 0) return;
        await Task.Delay(TimeSpan.FromSeconds(options.Seconds));
        await File.WriteAllTextAsync(options.Measures, measures.Text(player));
        Close();
    }

    private void SayCrash() => notice.Show(Tx.crash_title, Tx.crash_body, (Tx.crash_see, ShowDiagnostics), stays: true);

    private async Task CheckLibraryAsync()
    {
        try { if ((await app.Library).WasDamaged) notice.Show(Tx.data_reset, stays: true); }
        catch (Exception e) { notice.Show(Tx.library_failed, Tx.error_code(Log.Error(Area.Interface, "La app sigue sin biblioteca", e)), (Tx.crash_see, ShowDiagnostics), stays: true); }
    }

    private async Task MeasureAsync()
    {
        await ShowSoundAsync(false);
        ShowList(true);
        measures.Scrolling = await list!.MeasureAsync();
        measures.Add("Desplazamiento: " + measures.Scrolling);
        measures.Add($"Memoria tras recorrer la lista: {Measures.Memory() / 1048576.0:0} MB");
        if (options.Measures.Length == 0) { ShowList(false); await ShowSoundAsync(true); }
    }

    [System.Runtime.InteropServices.LibraryImport("user32")]
    private static partial uint GetDpiForWindow(nint window);
}
