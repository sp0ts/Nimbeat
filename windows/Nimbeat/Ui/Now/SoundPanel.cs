using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Engine;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El panel de sonido que abre el reproductor (<c>FLY.sonido</c>): la ruta, la salida, el modo y el volumen, siempre a la vista. El ecualizador, el crossfeed y lo propio de cada salida
/// llegan en el paso P4.
/// </summary>
internal static class SoundPanel
{
    private static Scheme S => Ambient.App;

    public static void Show(Hub hub, FrameworkElement by) => hub.Run(async () =>
    {
        var devices = hub.App.Safe || hub.App.Options.Sample ? [] : await Task.Run(AudioEngine.Devices);
        Flyout? panel = null;
        var body = new StackPanel();
        void Draw()
        {
            body.Children.Clear();
            var path = hub.Player.Path;
            if (path != null) body.Children.Add(PathPieces.Banner(S, path, path.Summary, Controls.Link(S, Tx.path, () => { panel?.Hide(); hub.Places.ShowOver(NowViews.Path); }, Icons.Chevron)));
            else body.Children.Add(Controls.Hint(hub.Player.Error ?? Tx.sound_nothing, S, 0));
            body.Children.Add(Controls.Label(Tx.output, S));
            var grid = new Grid { ColumnSpacing = 8, RowSpacing = 8, ColumnDefinitions = { new(), new() } };
            var outputs = new List<(Device? Device, string Name, string Note)> { (null, Tx.automatic, devices.Find(d => d.IsDefault)?.Name ?? (hub.App.Options.Sample ? "FiiO Q11" : Tx.language_system)) };
            outputs.AddRange(devices.Select(d => ((Device?)d, d.Name, hub.Player.Mode == OutputMode.Shared ? Tx.shared : Tx.exclusive)));
            foreach (var (i, o) in outputs.Index())
            {
                if (i % 2 == 0) grid.RowDefinitions.Add(Controls.AutoRow());
                var (name, note) = (Controls.Text(o.Name, 13.5, 700, S.Ink, line: 20), Controls.Text(o.Note, 13, 500, S.Muted, line: 18));
                var glyph = new Glyph(o.Device == null ? Icons.Speaker : Icons.Usb, S.Ink, 20);
                var row = new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { glyph, new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { name, note } }.At(column: 1) } };
                var b = new Btn(row, o.Name, () => hub.Run(async () => { await hub.Player.SetOutputAsync(o.Device, hub.Player.Mode); Draw(); }), Role.Radio)
                {
                    MinHeight = Metrics.H(46), Padding = new(12, 6, 12, 6), CornerRadius = new(6), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch, On = hub.Player.Files.Device?.Id == o.Device?.Id,
                };
                b.Look = x => (name.Foreground, note.Foreground, glyph.Brush) = x.On ? (S.OnPrimary, S.OnPrimary, S.OnPrimary) : (S.Ink, S.Muted, S.Ink);
                grid.Children.Add(b.Fill(S.Chip, S.Press, on: S.Ink).At(i / 2, i % 2));
            }
            AutomationProperties.SetName(grid, Tx.output);
            body.Children.Add(Rove.Attach(grid, Orientation.Vertical));
            body.Children.Add(Controls.Label(Tx.mode, S));
            body.Children.Add(Controls.Segment(S, Tx.mode, [("excl", Tx.exclusive), ("shared", Tx.shared)], hub.Player.Mode == OutputMode.Shared ? "shared" : "excl",
                v => hub.Run(async () => { await hub.Player.SetOutputAsync(hub.Player.Files.Device, v == "shared" ? OutputMode.Shared : OutputMode.Exclusive); Draw(); }), stretch: true));
            body.Children.Add(Controls.Hint(hub.Player.Mode == OutputMode.Shared ? Tx.mode_shared_short : Tx.mode_excl_short, S));
        }
        Draw();
        var title = Controls.Text(Tx.sound, 18, 800, S.Ink);
        title.Margin = new(18, 14, 18, 10);
        var label = Controls.Label(Tx.volume, S, top: 10);
        var foot = new Border { Child = new StackPanel { Children = { label, Volume(hub) } }, BorderBrush = S.Line, BorderThickness = new(0, 1, 0, 0), Padding = new(18, 0, 18, 14) };
        panel = Floating.Show(by, Tx.sound, 440, new Grid { RowDefinitions = { Controls.AutoRow(), new() { Height = GridLength.Auto }, Controls.AutoRow() }, Children = { title, new Fitted(body, new(18, 0, 18, 12)).At(row: 1), foot.At(row: 2) } });
    });

    /// <summary>En una ventana angosta, el volumen va en su propio panel.</summary>
    public static void ShowVolume(Hub hub, FrameworkElement by)
    {
        var name = Controls.Text(hub.Player.DeviceName, 13.5, 700, S.Ink);
        name.Margin = new(0, 0, 0, 4);
        Floating.Show(by, Tx.volume, 280, new StackPanel { Padding = new(16), Children = { name, Volume(hub) } });
    }

    private static StackPanel Volume(Hub hub)
    {
        var (bar, number, note) = (Controls.Bar(S, Tx.volume, 100), Controls.Text("", 13, 600, S.Ink), Controls.Hint("", S));
        (number.MinWidth, number.TextAlignment, number.VerticalAlignment) = (44, TextAlignment.Right, VerticalAlignment.Center);
        var mute = Controls.Icon(S, Icons.Volume, Tx.mute, hub.Do.Mute.Do);
        var row = new Grid { ColumnSpacing = 8, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { mute, bar.At(column: 1), number.At(column: 2) } };
        var box = new StackPanel { Children = { row, note } };
        var updating = false;
        void Look()
        {
            var (p, dop) = (hub.Player, hub.Player.Stats?.Dop == true);
            updating = true;
            bar.Value = dop ? 100 : p.Volume * 100;
            updating = false;
            bar.IsEnabled = mute.IsEnabled = !dop;
            number.Text = dop ? Tx.@fixed : Fmt.Percent(p.Volume);
            Controls.Change(mute, p.Muted || p.Volume <= 0 ? Icons.Muted : Icons.Volume, p.Muted ? Tx.unmute : Tx.mute);
            note.Text = dop ? Tx.vol_dop(p.DeviceName) : p.Volume < 1 ? Tx.vol_digital : p.Mode == OutputMode.Shared ? Tx.vol_shared : Tx.vol_intact;
        }
        bar.ValueChanged += (_, _) => { if (!updating) hub.Player.Volume = bar.Value / 100; };
        box.Loaded += (_, _) => { hub.Player.Changed += Look; Look(); };
        box.Unloaded += (_, _) => hub.Player.Changed -= Look;
        return box;
    }
}
