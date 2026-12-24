using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.Windows.Storage.Pickers;
using Nimbeat.Lab.Engine;
using Nimbeat.Lab.Player;
using Windows.ApplicationModel.DataTransfer;
using Windows.Storage;
using Windows.System;

namespace Nimbeat.Lab.Ui;

internal sealed partial class MainWindow : Window
{
    private readonly Report report = new();
    private readonly LabPlayer player;
    private readonly PlayingPage playing;
    private readonly SoundPanel sound;
    private readonly Options options;
    private readonly Grid root = new(), pages = new();
    private readonly Windows.UI.ViewManagement.UISettings system = new();
    private ListPage? list;
    private bool? chosenDark;          // null: como Windows
    private string shownCover = "";

    public MainWindow(Options options)
    {
        this.options = options;
        chosenDark = options.Dark;
        player = new LabPlayer(DispatcherQueue, report);
        Ambient.Use(IsDark(), options.Sample ? Covers.SampleColors : null);

        playing = new PlayingPage(player, options.Sample, () => ShowList(true), () => ShowSound(sound!.Visibility == Visibility.Collapsed), Menu, () => _ = PickAsync(folder: false));
        sound = new SoundPanel(player, () => ShowSound(false), () => _ = MeasureAsync(), CopyReport)
        {
            HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(16, 48, 16, 16), Visibility = Visibility.Collapsed,
        };
        pages.Children.Add(playing);
        root.Children.Add(pages);
        root.Children.Add(sound);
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
        Shortcut(VirtualKey.Escape, VirtualKeyModifiers.None, () => { ShowSound(false); ShowList(false); });
        Content = root;

        SetUpWindow();
        UseTheme();
        system.ColorValuesChanged += (_, _) => DispatcherQueue.TryEnqueue(UseTheme);
        player.Changed += () => { playing.Refresh(); list?.Refresh(); };
        player.SongChanged += () => { playing.SongChanged(); list?.Refresh(); _ = LoadCoverAsync(); };
        Closed += (_, _) => player.Dispose();
        CompositionTarget.Rendered += FirstFrame;
    }

    private void SetUpWindow()
    {
        Title = "Nimbeat Lab";
        ExtendsContentIntoTitleBar = true;
        AppWindow.TitleBar.PreferredHeightOption = TitleBarHeightOption.Standard;
        AppWindow.TitleBar.ButtonBackgroundColor = AppWindow.TitleBar.ButtonInactiveBackgroundColor = Colors.Transparent;
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "Assets", "nimbeat.ico"));
        var scale = GetDpiForWindow(Win32Interop.GetWindowFromWindowId(AppWindow.Id)) / 96.0;
        AppWindow.Resize(new((int)(1180 * scale), (int)(780 * scale)));
        if (AppWindow.Presenter is OverlappedPresenter p) (p.PreferredMinimumWidth, p.PreferredMinimumHeight) = ((int)(860 * scale), (int)(640 * scale));
    }

    // ------------------------------------------------------------- tema

    private bool IsDark()
    {
        if (chosenDark is { } dark) return dark;
        var c = system.GetColorValue(Windows.UI.ViewManagement.UIColorType.Background);
        return c.R < 128;
    }

    private void UseTheme()
    {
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

    private void ShowSound(bool show)
    {
        if (show == (sound.Visibility == Visibility.Visible)) return;
        sound.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
        if (show) _ = sound.LoadAsync();
    }

    private void ShowList(bool show)
    {
        if (show && list == null) { list = new ListPage(player, () => ShowList(false)); _ = list.LoadAsync(); }
        UIElement page = show ? list! : playing;
        if (pages.Children.Contains(page)) return;
        pages.Children.Clear();
        pages.Children.Add(page);
    }

    private FlyoutBase Menu()
    {
        var m = new MenuFlyout();
        void Add(string text, Action click)
        {
            var item = new MenuFlyoutItem { Text = text, FontFamily = Ambient.Font(500) };
            item.Click += (_, _) => click();
            m.Items.Add(item);
        }
        Add("Abrir canciones…", () => _ = PickAsync(folder: false));
        Add("Abrir una carpeta…", () => _ = PickAsync(folder: true));
        m.Items.Add(new MenuFlyoutSeparator());
        Add("Tema del sistema", () => { chosenDark = null; UseTheme(); });
        Add("Tema claro", () => { chosenDark = false; UseTheme(); });
        Add("Tema oscuro", () => { chosenDark = true; UseTheme(); });
        m.Items.Add(new MenuFlyoutSeparator());
        Add("Copiar informe", CopyReport);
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
        foreach (var e in LabPlayer.FileTypes) picker.FileTypeFilter.Add(e);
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
        report.FirstFrame();
        report.Add($"Primer cuadro a los {report.StartupMs:0} ms");
        await StartAsync();
    }

    private async Task StartAsync()
    {
        var mode = options.Output switch { "compartido" => OutputMode.Shared, "silencio" => OutputMode.Silent, _ => OutputMode.Exclusive };
        await player.SetOutputAsync(null, mode, dsdToPcm: false);
        if (options.Songs.Count > 0) await player.OpenAsync(options.Songs);
        if (options.Screen == "lista") ShowList(true);
        if (options.Screen == "sonido") ShowSound(true);
        playing.Open(options.Screen);
        if (options.Scroll) await MeasureAsync();
        if (options.Report is not { Length: > 0 } path) return;
        await Task.Delay(TimeSpan.FromSeconds(options.Seconds));
        await File.WriteAllTextAsync(path, report.Text(player));
        Close();
    }

    private async Task MeasureAsync()
    {
        ShowSound(false);
        ShowList(true);
        report.Scrolling = await list!.MeasureAsync();
        report.Add("Desplazamiento: " + report.Scrolling);
        report.Add($"Memoria tras recorrer la lista: {Report.Memory() / 1048576.0:0} MB");
        if (options.Report == null) { ShowList(false); ShowSound(true); }
    }

    private void CopyReport()
    {
        var data = new DataPackage();
        data.SetText(report.Text(player));
        Clipboard.SetContent(data);
        Clipboard.Flush();   // que siga en el portapapeles al cerrar la app
    }

    [System.Runtime.InteropServices.LibraryImport("user32")]
    private static partial uint GetDpiForWindow(nint window);
}
