using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>El reproductor de abajo, de 72 px (<c>playerBar</c>): lo que suena a la izquierda; los controles y el avance al centro; la salida y el volumen a la derecha.</summary>
internal sealed partial class PlayerBar : UserControl
{
    private static readonly Scheme S = Ambient.Bars;
    private readonly Hub hub;
    private readonly Grid now = new() { Padding = new(12, 0, 12, 0), ColumnSpacing = 8 }, idle = new() { Padding = new(12, 0, 12, 0), ColumnSpacing = 8 };
    private readonly ColumnDefinition middle = new();
    private readonly CoverView cover = new(S, 52, 4);
    private readonly TextBlock title = Controls.Text("", 13.5, 700, S.Ink, line: 20), artist = Controls.Text("", 13, 500, S.Muted, line: 18);
    private readonly Btn open, titleLink, artistLink, play, next, previous, like, volumeIcon, volumeButton, dock, full, close;
    private readonly Btn? shuffle, repeat;
    private readonly Slider seek, volume;
    private readonly TextBlock passed = Time(HorizontalAlignment.Right), left = Time(HorizontalAlignment.Left);
    private readonly StackPanel volumeRow;
    private readonly SoundChip chip, idleChip;
    private readonly DispatcherTimer seekLater = new() { Interval = TimeSpan.FromMilliseconds(150) };
    private bool updating;

    public PlayerBar(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        var act = hub.Do;
        open = new Btn(cover, "", () => hub.Places.ShowOver(NowViews.Summary)) { Width = 52, Height = 52 };
        titleLink = new Btn(title, "", () => { if (hub.Player.Current is { AlbumId: > 0 } s) hub.Go("album", s.AlbumId); }, Role.Link) { Underlined = title, FocusVisualMargin = new(-2), HorizontalAlignment = HorizontalAlignment.Left };
        artistLink = new Btn(artist, "", () => { if (hub.Player.Current?.Row is { } s) act.GoArtist(s); }, Role.Link) { Underlined = artist, FocusVisualMargin = new(-2), HorizontalAlignment = HorizontalAlignment.Left };
        like = Controls.Icon(S, Icons.Heart, Tx.like, () => { if (hub.Player.Current is { TrackId: > 0 } s) act.Like(s.TrackId); }, 28, 16, role: Role.Toggle);
        like.Fill(Ambient.None, S.Press);
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { titleLink, artistLink } };
        var song = new Grid { Background = Ambient.None, VerticalAlignment = VerticalAlignment.Center, Children = { open, new Trail { Gap = 10, Flexible = words, Margin = new(62, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center, Children = { words, like } } } };
        open.HorizontalAlignment = HorizontalAlignment.Left;
        song.ContextRequested += (_, e) =>
        {
            if (hub.Player.Current?.Row is not { } s) return;
            e.Handled = true;
            Menus.ShowAt(song, e.TryGetPosition(song, out var p) ? p : null, act.SongMenu([s], () => hub.Player.Seek(0)));
        };

        play = Controls.Round(S, Icons.Play, Tx.play, act.Play.Do, 34, 18);
        play.Margin = new(4, 0, 4, 0);
        previous = Controls.Icon(S, Icons.Previous, Tx.previous, act.Previous.Do, 32, 19);
        next = Controls.Icon(S, Icons.Next, Tx.next, act.Next.Do, 32, 19);
        shuffle = act.Shuffle is { } sh ? Controls.Icon(S, sh.Icon, sh.Text(), sh.Do, 32, 17, role: Role.Toggle) : null;
        repeat = act.Repeat is { } rp ? Controls.Icon(S, rp.Icon, rp.Text(), rp.Do, 32, 17, role: Role.Toggle) : null;
        var transport = Controls.Row(4, shuffle, previous, play, next, repeat);
        transport.HorizontalAlignment = HorizontalAlignment.Center;
        seek = Controls.Bar(S, Tx.position, 1);
        var line = new Grid { ColumnSpacing = 10, Height = 20, ColumnDefinitions = { new() { Width = new(44) }, Controls.Star(), new() { Width = new(44) } }, Children = { passed, seek.At(column: 1), left.At(column: 2) } };
        var center = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 1, Children = { transport, line } };

        (chip, idleChip) = (new(hub), new(hub));
        volumeIcon = Controls.Icon(S, Icons.Volume, Tx.mute, act.Mute.Do);
        volume = Controls.Bar(S, Tx.volume, 100);
        (volume.Width, volume.SmallChange, volume.LargeChange) = (98, 5, 10);
        volumeRow = Controls.Row(0, volumeIcon, volume);
        volumeButton = Controls.Icon(S, Icons.Volume, Tx.volume, () => SoundPanel.ShowVolume(hub, volumeButton!), role: Role.Menu);
        dock = Controls.Icon(S, Icons.SidePanel, Tx.ui_panel_show, act.Panel.Do, role: Role.Toggle);
        full = Controls.Icon(S, Icons.Expand, Tx.ui_full, act.Full.Do, size: 17);
        close = Controls.Icon(S, Icons.Down, Tx.close_playing, () => hub.Places.ShowOver(null));
        var end = Controls.Row(4, chip, volumeRow, volumeButton, new Rectangle { Width = 1, Height = 24, Fill = S.Edge, Margin = new(6, 0, 6, 0) }, dock, full, close);
        end.HorizontalAlignment = HorizontalAlignment.Right;
        foreach (var c in new[] { Controls.Star(), middle, Controls.Star() }) now.ColumnDefinitions.Add(c);
        foreach (var e in new FrameworkElement[] { song, center.At(column: 1), end.At(column: 2) }) now.Children.Add(e);

        // Nada sonando: una invitación a empezar.
        var (head, ask) = (Controls.Text(Tx.nothing_playing, 13.5, 700, S.Ink, line: 20), Controls.Text(Tx.what_shall, 13, 500, S.Muted, line: 18));
        var art = new Border { Width = 48, Height = 48, CornerRadius = new(4), Background = S.Chip, Child = new Glyph(Icons.Note, S.Ink, 17) };
        var start = new Btn(Controls.Row(12, art, new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { head, ask } }), Tx.nothing_playing, () => hub.Places.ShowOver(NowViews.Nothing)) { Underlined = head, Height = 52, HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Left };
        var all = Controls.Round(S, Icons.Shuffle, Tx.st_shuffle, () => NowViews.ShuffleAll(hub));
        idle.ColumnDefinitions.Add(Controls.Star());
        idle.ColumnDefinitions.Add(Controls.Auto());
        idle.Children.Add(start);
        idle.Children.Add(Controls.Row(4, idleChip, all).At(column: 1));
        void Any() => all.Visibility = hub.Library.Sources.Count > 0 ? Visibility.Visible : Visibility.Collapsed;

        Content = new Border { Height = Metrics.H(72), Background = S.Surface, BorderBrush = S.Edge, BorderThickness = new(0, 1, 0, 0), Child = new Grid { Children = { now, idle } } };
        AutomationProperties.SetLandmarkType(this, AutomationLandmarkType.Custom);
        AutomationProperties.SetName(this, Tx.tab_playing);

        seek.ValueChanged += (_, _) => { if (!updating) { seekLater.Stop(); seekLater.Start(); ShowTime(seek.Value, seek.Maximum); } };
        seekLater.Tick += (_, _) => { seekLater.Stop(); hub.Player.Seek(seek.Value); };
        volume.ValueChanged += (_, _) => { if (!updating) hub.Player.Volume = volume.Value / 100; };
        SizeChanged += (_, e) => Fit(e.NewSize.Width);
        void Arranged() => Look();
        void Placed(bool moved) => Look();
        Loaded += (_, _) => { hub.Player.Changed += Tick; hub.Player.SongChanged += Song; hub.Library.LikedChanged += Look; hub.Library.SourcesChanged += Any; hub.Window.Frame.Arranged += Arranged; hub.Places.Changed += Placed; Any(); Song(); };
        Unloaded += (_, _) => { hub.Player.Changed -= Tick; hub.Player.SongChanged -= Song; hub.Library.LikedChanged -= Look; hub.Library.SourcesChanged -= Any; hub.Places.Changed -= Placed; };
    }

    /// <summary>Bajo 1100 px: el volumen va en un botón.</summary>
    public bool Narrow { set { volumeRow.Visibility = value ? Visibility.Collapsed : Visibility.Visible; volumeButton.Visibility = value ? Visibility.Visible : Visibility.Collapsed; chip.MaxWidth = idleChip.MaxWidth = value ? 138 : 200; } }

    public void OpenSound() => (hub.Player.Current != null ? chip : idleChip).Open();
    private void Fit(double width) => middle.Width = new(width >= 1100 ? Math.Max(300, Math.Min(560, width * .36)) : Math.Max(250, width * .34));

    private static TextBlock Time(HorizontalAlignment side) { var t = Controls.Text("0:00", 12, 500, S.Muted); (t.HorizontalAlignment, t.VerticalAlignment) = (side, VerticalAlignment.Center); return t; }

    private void Song()
    {
        var s = hub.Player.Current;
        (now.Visibility, idle.Visibility) = (s != null ? Visibility.Visible : Visibility.Collapsed, s == null ? Visibility.Visible : Visibility.Collapsed);
        if (s != null)
        {
            (title.Text, artist.Text) = (s.Title, s.Artist);
            AutomationProperties.SetName(open, Tx.open_playing(s.Title, s.Artist));
            AutomationProperties.SetName(titleLink, s.Title);
            AutomationProperties.SetName(artistLink, s.Artist);
            (titleLink.IsHitTestVisible, titleLink.IsTabStop) = (s.AlbumId > 0 && Pages.Has("album"), s.AlbumId > 0 && Pages.Has("album"));
            (artistLink.IsHitTestVisible, artistLink.IsTabStop) = (s.Row != null && Pages.Has("artista"), s.Row != null && Pages.Has("artista"));
            artistLink.Visibility = s.Artist.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
            like.Visibility = s.TrackId > 0 ? Visibility.Visible : Visibility.Collapsed;
            hub.Window.ShowCoverOf(s, cover);
        }
        Look();
        Tick();
    }

    private void Look()
    {
        var (act, over, panel) = (hub.Do, hub.Places.Over != null, hub.Window.Frame.PanelOpen);
        (previous.IsEnabled, next.IsEnabled) = (act.Previous.Works, hub.Player.Index + 1 < hub.Player.Queue.Count);
        var liked = hub.Player.Current is { TrackId: > 0 } s && hub.Library.Liked.Contains(s.TrackId);
        like.On = liked;
        Controls.Change(like, liked ? Icons.HeartFilled : Icons.Heart, liked ? Tx.unlike : Tx.like);
        dock.On = panel && !over;
        dock.IsEnabled = !over;
        Controls.Name(dock, panel ? Tx.ui_panel_hide : Tx.ui_panel_show);
        (full.Visibility, close.Visibility) = (over ? Visibility.Collapsed : Visibility.Visible, over ? Visibility.Visible : Visibility.Collapsed);
        if (shuffle != null) { shuffle.On = act.Shuffle!.On?.Invoke() == true; Controls.Name(shuffle, act.Shuffle.Text()); }
        if (repeat != null) { repeat.On = act.Repeat!.On?.Invoke() == true; Controls.Change(repeat, act.Repeat.IconNow?.Invoke() ?? act.Repeat.Icon, act.Repeat.Text()); }
    }

    private void Tick()
    {
        var p = hub.Player;
        Controls.Change(play, p.Playing ? Icons.Pause : Icons.Play, p.Playing ? Tx.pause : Tx.play);
        updating = true;
        if (!seekLater.IsEnabled)
        {
            var (at, all) = (p.Position, Math.Max(1, p.Duration));
            if (seek.Maximum != all) { seek.Maximum = all; seek.StepFrequency = 1; seek.SmallChange = 5; seek.LargeChange = 15; }
            seek.Value = at;
            ShowTime(at, all);
        }
        volume.Value = p.Volume * 100;
        var dop = p.Stats?.Dop == true;   // el DSD por DoP no se puede bajar: el volumen es el del DAC
        volume.IsEnabled = volumeIcon.IsEnabled = !dop;
        updating = false;
        var silent = !dop && (p.Muted || p.Volume <= 0);
        Controls.Change(volumeIcon, silent ? Icons.Muted : Icons.Volume, p.Muted ? Tx.unmute : Tx.mute);
        Controls.Change(volumeButton, silent ? Icons.Muted : Icons.Volume, Tx.volume);
        chip.Look();
        idleChip.Look();
    }

    private void ShowTime(double at, double all)
    {
        (passed.Text, left.Text) = (Fmt.Time(at), "−" + Fmt.Time(all - at));
        AutomationProperties.SetItemStatus(seek, Tx.position_of(Fmt.Time(at), Fmt.Time(all)));
    }
}

/// <summary>La salida que suena y el punto de su ruta (<c>chip</c>): abre el panel de sonido.</summary>
internal sealed partial class SoundChip : UserControl
{
    private static readonly Scheme S = Ambient.Bars;
    private readonly Hub hub;
    private readonly TextBlock name = Controls.Text("", 13, 700, S.Ink);
    private readonly Grid dot = new() { VerticalAlignment = VerticalAlignment.Center };
    private readonly Glyph icon = new(Icons.Speaker, S.Ink, 16);
    private readonly Btn button;
    private string shown = "";

    public SoundChip(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        VerticalAlignment = VerticalAlignment.Center;
        MaxWidth = 200;
        name.VerticalAlignment = VerticalAlignment.Center;
        var row = new Grid { ColumnSpacing = 8, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { icon, name.At(column: 1), dot.At(column: 2) } };
        button = new Btn(row, "", () => SoundPanel.Show(hub, button!), Role.Menu) { Height = Metrics.H(32), Padding = new(10, 0, 10, 0), BorderBrush = S.Line, BorderThickness = new(1) };
        Content = button.Fill(S.Glass, S.GlassHover);
        Look();
    }

    public void Open() => SoundPanel.Show(hub, button);

    public void Look()
    {
        var (path, device) = (hub.Player.Path, hub.Player.DeviceName);
        var level = path == null ? "off" : path.Level == PathLevel.Good ? "ok" : "warn";
        var key = device + level + path?.Title;
        if (key == shown) return;
        shown = key;
        name.Text = device;
        icon.Icon = device.Contains("FiiO", StringComparison.OrdinalIgnoreCase) || device.Contains("DAC", StringComparison.OrdinalIgnoreCase) || device.Contains("USB", StringComparison.OrdinalIgnoreCase) ? Icons.Usb : Icons.Speaker;
        dot.Children.Clear();
        dot.Children.Add(Controls.LevelDot(S, level));
        AutomationProperties.SetName(button, Tx.sound_chip(device, path?.Title ?? Tx.nothing_playing));
    }
}
