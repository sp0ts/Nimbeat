using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.Windows.Storage.Pickers;
using Nimbeat.Diagnostics;
using Nimbeat.Scan;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// Elegir una carpeta de este PC (<c>conectar-carpeta</c> y <c>browser</c>): empieza en la carpeta Música, ya elegida, y dice cuántas canciones hay en la que se elija. Tocar una la
/// elige; su flecha, un doble clic o → entran en ella. También se puede usar la ventana de carpetas de Windows.
/// </summary>
internal sealed class FolderDialog
{
    private const int MostShown = 2000;
    private static Scheme S => Ambient.App;
    private readonly Hub hub;
    private readonly StackPanel list = new(), crumbs = new() { Orientation = Orientation.Horizontal, Spacing = 4, VerticalAlignment = VerticalAlignment.Center };
    private readonly ScrollViewer scroll;
    private readonly TextBlock count;
    private readonly FrameworkElement body;
    private string? at;        // la carpeta a la vista; null: los discos
    private string chosen;
    private readonly List<Btn> lines = [];
    private CancellationTokenSource counting = new();

    private FolderDialog(Hub hub, string words, string start)
    {
        (this.hub, chosen, at) = (hub, start, Path.GetDirectoryName(start));
        scroll = new ScrollViewer { Content = list, Height = Metrics.H(200), VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        Rove.Attach(list, Orientation.Vertical);
        AutomationProperties.SetName(list, Tx.music_folder);
        count = Controls.Hint("", S, 12);
        AutomationProperties.SetLiveSetting(count, AutomationLiveSetting.Polite);
        var head = new Border { Child = crumbs, Background = S.Chip, Padding = new(10, 5, 10, 5), MinHeight = Metrics.H(38) };
        body = new StackPanel
        {
            Children =
            {
                Controls.Text(words, 13.5, 500, S.Muted, TextWrapping.Wrap, 20),
                new Border { Child = new StackPanel { Children = { head, scroll } }, BorderBrush = S.Line, BorderThickness = new(1), CornerRadius = new(8), Margin = new(0, 14, 0, 0) }, count,
            },
        };
    }

    /// <summary>La carpeta Música de la persona, también si Windows la movió a OneDrive; si no existe, su carpeta.</summary>
    public static string MusicFolder => Environment.GetFolderPath(Environment.SpecialFolder.MyMusic) is { Length: > 0 } music && Directory.Exists(music) ? music : Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);

    /// <summary>Agregar una carpeta de este PC como fuente.</summary>
    public static async Task ConnectAsync(Hub hub)
    {
        if (await PickAsync(hub, Tx.k_pc, Tx.pc_body, MusicFolder) is { } path) await hub.Do.AddFoldersAsync([path]);
    }

    /// <summary>La carpeta que se elija, o null.</summary>
    public static async Task<string?> PickAsync(Hub hub, string title, string words, string start)
    {
        var d = new FolderDialog(hub, words, start);
        await d.DrawAsync(focus: false);
        var other = false;
        var yes = await hub.Dialogs.ShowAsync(new(title, d.body) { Width = 540, Ok = Tx.use_folder, Extra = (Tx.pick_folder, () => other = true) });
        d.counting.Cancel();
        if (yes) return d.chosen;
        return other && await new FolderPicker(hub.Window.AppWindow.Id) { SuggestedStartLocation = PickerLocationId.MusicLibrary }.PickSingleFolderAsync() is { } one ? one.Path : null;
    }

    private static List<string> FoldersIn(string? path)
    {
        try
        {
            if (path == null) return [.. DriveInfo.GetDrives().Where(d => d.IsReady).Select(d => d.Name)];
            return [.. new DirectoryInfo(path).EnumerateDirectories().Where(d => (d.Attributes & (FileAttributes.Hidden | FileAttributes.System)) == 0 && !(d.Name.Length > 1 && d.Name[0] == '.' && char.IsLetter(d.Name[1]))).Select(d => d.FullName).Order(StringComparer.CurrentCultureIgnoreCase).Take(MostShown)];
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.Interface, "Windows no deja ver una carpeta", e); return []; }
    }
    private static string NameOf(string path) => Path.GetFileName(path) is { Length: > 0 } n ? n : path.TrimEnd('\\');

    private async Task GoAsync(string? path, string? choose = null)
    {
        at = path;
        chosen = choose ?? path ?? chosen;
        await DrawAsync(focus: true);
    }

    private async Task DrawAsync(bool focus)
    {
        var (here, folders) = (at, await Task.Run(() => FoldersIn(at)));
        if (here != at) return;   // ya se fue a otra
        crumbs.Children.Clear();
        var up = Controls.Icon(S, Icons.Up, Tx.folder_up, () => hub.Run(() => GoAsync(Path.GetDirectoryName(here), here)), 28, 15);
        up.IsEnabled = here != null;
        crumbs.Children.Add(up);
        var parts = new List<string> { Tx.src_this_pc };
        if (here != null) parts.AddRange(here.Split('\\', StringSplitOptions.RemoveEmptyEntries));
        foreach (var (i, p) in (parts.Count > 4 ? [parts[0], "…", .. parts.Skip(parts.Count - 2)] : parts).Index())
        {
            if (i > 0) crumbs.Children.Add(new Glyph(Icons.Chevron, S.Ink, 13));
            var t = Controls.Text(p, 12.5, 500, S.Ink);
            (t.FontFamily, t.VerticalAlignment, t.MaxWidth) = (Ambient.Mono, VerticalAlignment.Center, 170);
            crumbs.Children.Add(t);
        }
        list.Children.Clear();
        Btn? on = null;
        lines.Clear();
        foreach (var path in folders) { list.Children.Add(Line(path)); if (path == chosen) on = lines[^1]; }
        if (folders.Count == 0) { var t = Controls.Text(Tx.src_no_subfolders, 13, 500, S.Muted); t.Margin = new(14, 11, 14, 11); list.Children.Add(t); }
        Mark();
        Rove.Settle(list);
        // La primera vez el diálogo todavía no está en pantalla.
        if (on is { IsLoaded: false }) on.Loaded += (_, _) => on.StartBringIntoView(new() { AnimationDesired = false, VerticalAlignmentRatio = .5 });
        hub.Later(() => { if (on != null) { on.StartBringIntoView(new() { AnimationDesired = false }); if (focus) on.Focus(FocusState.Programmatic); } else if (focus) up.Focus(FocusState.Programmatic); });
        hub.Run(CountAsync);
    }

    private Grid Line(string path)
    {
        var name = Controls.Text(NameOf(path), 13.5, 500, S.Ink);
        name.VerticalAlignment = VerticalAlignment.Center;
        var tick = new Glyph(Icons.Check, S.Ink, 16);
        void Enter() => hub.Run(() => GoAsync(path));
        var enter = Controls.Icon(S, Icons.Chevron, Tx.src_open_folder(NameOf(path)), Enter, 28, 15);
        (enter.Alone, enter.HorizontalAlignment, enter.Margin) = (true, HorizontalAlignment.Right, new(0, 0, 8, 0));
        var row = new Grid { ColumnSpacing = 11, Padding = new(14, 0, 46, 0), Height = Metrics.H(40), ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { new Glyph(at == null ? Icons.Drive : Icons.Folder, S.Ink, 17), name.At(column: 1), tick.At(column: 2) } };
        var b = Rows.Wide(new Btn(row, NameOf(path), () => { if (chosen == path) return; chosen = path; Mark(); hub.Run(CountAsync); }, Role.Radio) { Tag = path, CornerRadius = new(0) }, S);
        b.Fill(Ambient.None, S.Chip, on: S.Press);
        b.Look = x => (tick.Opacity, name.FontFamily, name.FontWeight) = (x.On ? 1 : 0, Ambient.Font(x.On ? 700 : 500), Ambient.Weight(x.On ? 700 : 500));
        b.DoubleTapped += (_, _) => Enter();
        b.KeyDown += (_, e) =>
        {
            if (e.Key == VirtualKey.Right) { e.Handled = true; Enter(); }
            else if (e.Key is VirtualKey.Left or VirtualKey.Back && at != null) { e.Handled = true; var was = at; hub.Run(() => GoAsync(Path.GetDirectoryName(was), was)); }
        };
        lines.Add(b);
        return new Grid { Children = { b, enter } };
    }

    private void Mark() { foreach (var b in lines) b.On = (string)b.Tag == chosen; }

    /// <summary>Cuántas canciones hay en la elegida, con las mismas reglas del escaneo. En una muy grande o lenta, hasta donde alcance en unos segundos.</summary>
    private async Task CountAsync()
    {
        counting.Cancel();
        var mine = counting = new();
        count.Text = Tx.src_counting;
        var (n, more) = (0, "");
        using var late = CancellationTokenSource.CreateLinkedTokenSource(mine.Token);
        late.CancelAfter(4000);
        try { n = (await new LocalFolder(chosen).ListAsync(x => n = x, late.Token)).Audio.Count; }
        catch (OperationCanceledException) { more = "+"; }
        catch (SourceTroubleException e) { Log.Warn(Area.Interface, "No se pudieron contar las canciones de una carpeta", e); }
        if (!mine.IsCancellationRequested) count.Text = n == 0 && more.Length == 0 ? Tx.src_no_songs_here : Tx.songs_here(Fmt.Number(n) + more);
    }
}
