using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Engine;
using Nimbeat.Player;
using Nimbeat.Texts;
using Path = System.IO.Path;

namespace Nimbeat.Ui;

/// <summary>Reproduciendo, según el diseño ancho del prototipo (`V.player`): portada, cola o ruta a la izquierda; controles a la derecha.</summary>
internal sealed partial class PlayingPage : UserControl
{
    private enum Panel { Cover, Queue, Path }

    private static readonly Scheme S = Ambient.Player;
    private readonly FilePlayer player;
    private readonly bool sample;
    private readonly Grid side = new();   // la cola o la ruta, cuando están abiertas
    private readonly FrameworkElement coverView, emptyView;
    private readonly ImageBrush picture = new() { Stretch = Stretch.UniformToFill };
    private readonly Rectangle pictureHolder = new() { RadiusX = 26, RadiusY = 26, Visibility = Visibility.Collapsed };
    private readonly TextBlock from = Controls.Text("", 13, 700, S.Ink), title = Controls.Text("", 24, 800, S.Ink), artist = Controls.Text("", 14.5, 500, S.Muted);
    private readonly TextBlock outputName = Controls.Text("", 12.5, 800, S.Ink), level = Controls.Text("", 12.5, 700, S.Ink), changes = Controls.Text("", 12.5, 500, S.Muted);
    private readonly TextBlock format = Controls.Text("", 12, 500, S.Muted), kbps = Controls.Text("", 12, 500, S.Muted);
    private readonly TextBlock elapsed = Controls.Text("0:00", 12, 500, S.Muted), left = Controls.Text("", 12, 500, S.Muted);
    private readonly TextBlock notice = Controls.Text("", 13, 600, Ambient.Warn, TextWrapping.Wrap);
    private readonly Border noticeCard;
    private readonly Ellipse outputDot = new() { Width = 7, Height = 7, VerticalAlignment = VerticalAlignment.Center };
    private readonly Ellipse[] dots = new Ellipse[6];
    private readonly Slider seek = Controls.Bar(S, "Posición", 1);
    private readonly Button play, queueButton, pathButton;
    private readonly DispatcherTimer seekLater = new() { Interval = TimeSpan.FromMilliseconds(150) };
    private Panel panel = Panel.Cover;
    private bool updating;
    private bool? shownPlaying;
    private string shownPath = "";

    public PlayingPage(FilePlayer player, bool sample, Action openList, Action openSound, Func<FlyoutBase> menu, Action openFiles)
    {
        this.player = player;
        this.sample = sample;
        OpenFiles = openFiles;

        var soundRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 7 };
        soundRow.Children.Add(Icons.Draw(Icons.Usb, S.Ink, 16));
        soundRow.Children.Add(outputName);
        soundRow.Children.Add(outputDot);
        outputName.MaxWidth = 220;
        var more = Controls.Glass(S, Icons.Draw(Icons.More, S.Ink), "Más", () => { }, 44, 44);
        more.Flyout = menu();
        var right = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Right };
        right.Children.Add(Controls.Glass(S, soundRow, "Sonido y salida", openSound));
        right.Children.Add(more);
        var center = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        var small = Controls.Text("Reproduciendo desde", 11, 500, S.Muted);
        small.HorizontalAlignment = from.HorizontalAlignment = HorizontalAlignment.Center;
        center.Children.Add(small);
        center.Children.Add(from);
        from.MaxWidth = 420;
        var header = new Grid { Height = 44 };
        var list = Controls.Glass(S, Icons.Draw(Icons.Library, S.Ink), "Lista de 10.000 canciones", openList, 44, 44);
        list.HorizontalAlignment = HorizontalAlignment.Left;
        header.Children.Add(list);
        header.Children.Add(center);
        header.Children.Add(right);

        play = Controls.Solid(S, new Grid(), "Reproducir", () => player.TogglePlay(), 72, 72);
        queueButton = Tab(Icons.Queue, "Cola", Panel.Queue);
        pathButton = Tab(Icons.Wave, "Ruta", Panel.Path);
        noticeCard = new Border { Background = Ambient.WarnBack, CornerRadius = new CornerRadius(16), Padding = new Thickness(14, 10, 14, 10), Child = notice, Visibility = Visibility.Collapsed };

        var body = new Grid { ColumnSpacing = 56, Padding = new Thickness(24, 0, 24, 24) };
        body.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        body.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star), MaxWidth = 520 });
        coverView = CoverView();
        emptyView = EmptyView();
        body.Children.Add(new Grid { Children = { coverView, emptyView, side } });
        body.Children.Add(BuildControls(openSound).At(column: 1));

        var root = new Grid { RowSpacing = 12, Padding = new Thickness(0, 44, 0, 0) };
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition());
        header.Margin = new Thickness(20, 0, 20, 0);
        root.Children.Add(header);
        root.Children.Add(body.At(row: 1));
        Content = new Grid { Children = { new MeshBackground(player: true), root } };

        seek.ValueChanged += (_, _) => { if (!updating) { seekLater.Stop(); seekLater.Start(); ShowTime(seek.Value, seek.Maximum); } };
        seekLater.Tick += (_, _) => { seekLater.Stop(); player.Seek(seek.Value); };
        Ambient.Changed += () => { PaintTabs(); Refresh(); };
        ShowPanel(Panel.Cover);
    }

    private Action OpenFiles { get; }

    private StackPanel BuildControls(Action openSound)
    {
        var column = new StackPanel { Spacing = 14, VerticalAlignment = VerticalAlignment.Center };
        title.TextWrapping = TextWrapping.Wrap;
        title.MaxLines = 2;
        column.Children.Add(noticeCard);
        column.Children.Add(new StackPanel { Spacing = 4, Children = { title, artist } });

        // La franja de la ruta de señal: seis puntos unidos por una línea; se rellenan de otro color donde cambia el sonido.
        var line = new Grid { Height = 14, Margin = new Thickness(40, 2, 40, 4) };
        line.Children.Add(new Rectangle { Height = 1.5, Fill = S.Ink, Opacity = 0.4, VerticalAlignment = VerticalAlignment.Center });
        for (var i = 0; i < 6; i++)
        {
            line.ColumnDefinitions.Add(new ColumnDefinition { Width = i == 5 ? GridLength.Auto : new GridLength(1, GridUnitType.Star) });
            dots[i] = new Ellipse { Width = 9, Height = 9, Fill = S.Ink, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
            line.Children.Add(dots[i].At(column: i));
        }
        Grid.SetColumnSpan((FrameworkElement)line.Children[0], 6);
        var strip = new StackPanel { Spacing = 5, Children = { line, Ends(level, changes), Ends(format, kbps) } };
        var stripButton = Controls.Glass(S, strip, "Ruta de señal", () => ShowPanel(panel == Panel.Path ? Panel.Cover : Panel.Path), double.NaN);
        stripButton.CornerRadius = new CornerRadius(16);
        stripButton.Padding = new Thickness(14, 10, 14, 10);
        stripButton.HorizontalAlignment = HorizontalAlignment.Stretch;
        stripButton.HorizontalContentAlignment = HorizontalAlignment.Stretch;
        column.Children.Add(stripButton);

        column.Children.Add(new StackPanel { Spacing = 0, Children = { seek, Ends(elapsed, left) } });

        var transport = new Grid { HorizontalAlignment = HorizontalAlignment.Center, ColumnSpacing = 28 };
        for (var i = 0; i < 3; i++) transport.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        transport.Children.Add(Controls.Plain(S, Icons.Draw(Icons.Previous, S.Ink, 26), "Anterior", () => _ = player.PreviousAsync()));
        transport.Children.Add(play.At(column: 1));
        transport.Children.Add(Controls.Plain(S, Icons.Draw(Icons.Next, S.Ink, 26), "Siguiente", () => _ = player.NextAsync()).At(column: 2));
        column.Children.Add(transport);

        var tabs = new Grid { ColumnSpacing = 8 };
        var sound = Controls.Glass(S, Controls.IconText(Icons.Sliders, Controls.Text("Sonido", 13.5, 800, S.Ink), S.Ink), "Sonido", openSound, 48);
        FrameworkElement[] buttons = [queueButton, pathButton, sound];
        for (var i = 0; i < buttons.Length; i++)
        {
            tabs.ColumnDefinitions.Add(new ColumnDefinition());
            buttons[i].HorizontalAlignment = HorizontalAlignment.Stretch;
            tabs.Children.Add(buttons[i].At(column: i));
        }
        column.Children.Add(tabs);
        return column;
    }

    private static Grid Ends(TextBlock start, TextBlock end)
    {
        end.HorizontalAlignment = HorizontalAlignment.Right;
        return new Grid { Children = { start, end } };
    }

    /// <summary>
    /// Los colores de una pestaña. Son pinceles propios que cambian de color: WinUI falla si se reemplazan los recursos de
    /// un botón que ya está en pantalla.
    /// </summary>
    private sealed record TabColors(Panel Panel, SolidColorBrush Fill, SolidColorBrush Hover, SolidColorBrush Ink);

    private Button Tab(IconData icon, string label, Panel p)
    {
        var colors = new TabColors(p, new(), new(), new());
        var text = Controls.IconText(icon, Controls.Text(label, 13.5, 800, colors.Ink), colors.Ink);
        var b = Controls.Glass(S, text, label, () => ShowPanel(panel == p ? Panel.Cover : p), 48, fill: colors.Fill, hover: colors.Hover);
        b.Tag = colors;
        return b;
    }

    // La pestaña abierta va rellena de tinta (`.prow [aria-pressed=true]`).
    private void PaintTabs()
    {
        foreach (var b in new[] { queueButton, pathButton })
        {
            var colors = (TabColors)b.Tag;
            var on = panel == colors.Panel;
            colors.Fill.Color = (on ? S.Ink : S.Glass).Color;
            colors.Hover.Color = (on ? S.Ink : S.GlassHover).Color;
            colors.Ink.Color = (on ? S.Base : S.Ink).Color;
            AutomationProperties.SetItemStatus(b, on ? "abierta" : "");
        }
    }

    public void Open(string screen)
    {
        if (screen == "cola") ShowPanel(Panel.Queue);
        if (screen == "ruta") ShowPanel(Panel.Path);
    }

    /// <summary>La portada de la canción; null si no tiene.</summary>
    public void SetCover(ImageSource? image)
    {
        picture.ImageSource = image;
        pictureHolder.Visibility = image != null ? Visibility.Visible : Visibility.Collapsed;
    }

    // La portada y la pantalla vacía viven siempre en la página y solo se muestran o esconden; la cola y la ruta se crean al abrirlas.
    private void ShowPanel(Panel p)
    {
        panel = p;
        PaintTabs();
        shownPath = "";
        side.Children.Clear();
        if (p == Panel.Queue) side.Children.Add(QueueView());
        ShowStage();
        Refresh();
    }

    private void ShowStage()
    {
        var empty = player.Current == null && !sample;
        coverView.Visibility = panel == Panel.Cover && !empty ? Visibility.Visible : Visibility.Collapsed;
        emptyView.Visibility = panel == Panel.Cover && empty ? Visibility.Visible : Visibility.Collapsed;
    }

    private Grid CoverView()
    {
        pictureHolder.Fill = picture;
        var square = new Grid { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        square.Children.Add(Controls.Shadow(26, 60, 30, 0.35f));
        square.Children.Add(new Border { CornerRadius = new CornerRadius(26), Background = S.Base, Child = sample ? Covers.Sample() : Icons.Draw(Icons.Note, S.Muted, 96) });
        square.Children.Add(pictureHolder);
        AutomationProperties.SetName(square, "Portada");
        var holder = new Grid { Children = { square } };
        holder.SizeChanged += (_, e) => square.Width = square.Height = Math.Max(120, Math.Min(460, Math.Min(e.NewSize.Width, e.NewSize.Height - 40)));
        return holder;
    }

    private StackPanel EmptyView()
    {
        var open = Controls.Solid(S, Controls.IconText(Icons.Folder, Controls.Text("Abrir música", 14.5, 800, S.Base), S.Base), "Abrir música", OpenFiles, 52);
        open.HorizontalAlignment = HorizontalAlignment.Center;
        open.Margin = new Thickness(0, 12, 0, 0);
        var hint = Controls.Text("Elige canciones o arrastra una carpeta a esta ventana.", 14.5, 500, S.Muted, TextWrapping.Wrap);
        hint.HorizontalAlignment = HorizontalAlignment.Center;
        var head = Controls.Text("¿Qué escuchamos?", 24, 800, S.Ink);
        head.HorizontalAlignment = HorizontalAlignment.Center;
        return new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 8, Children = { head, hint, open } };
    }

    private FrameworkElement QueueView()
    {
        if (sample)
        {
            string[] names = ["Un millón de años luz", "Té para tres", "Canción animal", "1990", "Sueles dejarme solo", "Entre caníbales", "Hombre al agua", "Cae el sol", "De música ligera"];
            return new SongRows(S, names.Length, i => new RowData(names[i], "Soda Stereo", "", null), _ => { }, new Thickness(0, 4, 12, 4));
        }
        return new SongRows(S, player.Queue.Count, i =>
        {
            var song = player.Queue[i];
            return new RowData(song.Title, song.Artist.Length > 0 ? song.Artist : Path.GetFileName(song.Path), i == player.Index ? "Suena" : "", null);
        }, i => _ = player.PlayAsync(i), new Thickness(0, 4, 12, 4));
    }

    private static ScrollViewer PathView(SignalPath path)
    {
        var good = path.Level == PathLevel.Good;
        var column = new StackPanel { Spacing = 14, Margin = new Thickness(0, 4, 16, 16) };
        column.Children.Add(Controls.Text("Ruta de señal", 22, 800, S.Ink));
        var banner = new StackPanel { Spacing = 2, Children = { Controls.Text(path.Title, 14, 700, good ? Ambient.Good : Ambient.Warn), Controls.Text(path.Summary, 13, 500, good ? Ambient.Good : Ambient.Warn, TextWrapping.Wrap) } };
        column.Children.Add(new Border { Background = good ? Ambient.GoodBack : Ambient.WarnBack, CornerRadius = new CornerRadius(16), Padding = new Thickness(14, 10, 14, 10), Child = banner });
        for (var i = 0; i < path.Steps.Count; i++)
        {
            var step = path.Steps[i];
            var number = Controls.Text(step.Changed ? "!" : (i + 1).ToString(), 12, 800, step.Changed ? Ambient.Warn : Ambient.Good);
            number.HorizontalAlignment = HorizontalAlignment.Center;
            number.VerticalAlignment = VerticalAlignment.Center;
            var badge = new Border { Width = 26, Height = 26, CornerRadius = new CornerRadius(13), Background = step.Changed ? Ambient.WarnBack : Ambient.GoodBack, Child = number, VerticalAlignment = VerticalAlignment.Top };
            var texts = new StackPanel { Spacing = 1, Children = { Controls.Text(step.Name, 14.5, 700, S.Ink), Controls.Text(step.Value, 13.5, 500, S.Ink, TextWrapping.Wrap), Controls.Text(step.Detail, 12.5, 500, S.Muted, TextWrapping.Wrap) } };
            var row = new Grid { ColumnSpacing = 12 };
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            row.ColumnDefinitions.Add(new ColumnDefinition());
            row.Children.Add(badge);
            row.Children.Add(texts.At(column: 1));
            column.Children.Add(row);
        }
        return new ScrollViewer { Content = column, VerticalAlignment = VerticalAlignment.Center };
    }

    // ------------------------------------------------------------- estado

    public void Refresh()
    {
        if (sample) { RefreshSample(); return; }
        var song = player.Current;
        title.Text = song?.Title ?? "Nada sonando";
        artist.Text = song == null ? "" : string.Join(" · ", new[] { song.Artist, song.Album }.Where(t => t.Length > 0));
        from.Text = song == null ? "—" : song.Album.Length > 0 ? song.Album : Path.GetFileName(Path.GetDirectoryName(song.Path) ?? "");
        ShowPlaying(player.Playing);

        var s = player.Stats;
        if (!seekLater.IsEnabled && s is { Duration: > 0 } && s.Track == player.Index) ShowPosition(s.Position, s.Duration);
        else if (song == null) ShowPosition(0, 1);
        outputName.Text = s?.Output?.Device is { Length: > 0 } name ? name : player.Device?.Name ?? "Sonido";
        ShowPath(SignalPath.Of(player.Current?.Path ?? "", player.FormatOf(player.Index), player.Stats, player.SlowKilobytes), player.FormatOf(player.Index));

        var arrived = player.ArrivedOf(player.Index);
        notice.Text = player.Error ?? (arrived is < 1 ? $"Llegó el {arrived * 100:0} % de la canción" : "");
        noticeCard.Visibility = notice.Text.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void RefreshSample()
    {
        (title.Text, artist.Text, from.Text, outputName.Text) = ("Un millón de años luz", "Soda Stereo · 1990", "Canción Animal", "FiiO Q11");
        ShowPlaying(true);
        ShowPosition(161, 318);
        var f = new SongFormat("FLAC", false, 96000, 24, 2, true, 0);
        ShowPath(new(PathLevel.Good, "Bit-perfect solicitado", "6 pasos · nada cambió",
        [
            new("Fuente", "Archivo de este PC", @"C:\Música\Soda Stereo\Canción Animal", false), new("Archivo", f.Label, "El archivo tal como se guardó", false),
            new("Decodificación", "FFmpeg · bit a bit", "Al decodificar no se pierde nada", false), new("Procesamiento", "Nada aplicado", "Sin ecualizador ni conversión", false),
            new("Volumen", "Digital al 100 %", "La señal queda intacta", false), new("Salida", "FiiO Q11 · 96 kHz · PCM 24", "WASAPI exclusivo: sin el mezclador de Windows", false),
        ]), f);
    }

    private void ShowPlaying(bool playing)
    {
        if (shownPlaying == playing) return;
        shownPlaying = playing;
        play.Content = Icons.Draw(playing ? Icons.Pause : Icons.Play, S.Base, 28);
        AutomationProperties.SetName(play, playing ? "Pausar" : "Reproducir");
    }

    private void ShowPosition(double position, double duration)
    {
        updating = true;
        if (seek.Maximum != duration) { seek.Maximum = duration; seek.StepFrequency = Math.Max(0.1, duration / 1000); }
        seek.Value = position;
        updating = false;
        ShowTime(position, duration);
    }

    private void ShowTime(double position, double duration)
    {
        elapsed.Text = Fmt.Time(position);
        left.Text = "−" + Fmt.Time(duration - position);
    }

    private void ShowPath(SignalPath? path, SongFormat? f)
    {
        level.Text = path?.Title ?? "Ruta de señal";
        changes.Text = path?.Summary ?? "";
        format.Text = f?.Label ?? "";
        kbps.Text = f is { Kbps: > 0 } ? Fmt.Number(f.Kbps) + " kbps" : "";
        for (var i = 0; i < dots.Length; i++) dots[i].Fill = path != null && path.Steps[i].Changed ? Ambient.Warn : S.Ink;
        outputDot.Fill = path?.Level switch { PathLevel.Good => Ambient.Good, PathLevel.Processed => Ambient.Warn, _ => S.Muted };
        if (panel != Panel.Path) return;
        var key = path == null ? "-" : path.Title + string.Join("|", path.Steps.Select(x => x.Value + x.Detail));
        if (key == shownPath) return;
        shownPath = key;
        side.Children.Clear();
        side.Children.Add(path != null ? PathView(path) : Controls.Text("Pon una canción para ver su ruta.", 14.5, 500, S.Muted));
    }

    /// <summary>Cambió la canción: la cola se vuelve a dibujar.</summary>
    public void SongChanged() { if (panel == Panel.Queue) ShowPanel(panel); else { ShowStage(); Refresh(); } }
}
