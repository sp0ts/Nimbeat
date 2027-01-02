using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El panel de sonido que abre el reproductor (<c>FLY.sonido</c>): la ruta, la salida, el modo y el volumen, siempre a la vista. El ecualizador, el crossfeed y lo propio de cada salida
/// llegan en el paso P4.
/// </summary>
internal static class SoundPanel
{
    private static Scheme S => Ambient.App;

    /// <summary>El ícono de una salida, según su tipo.</summary>
    public static IconData IconOf(OutputDevice? d) => d?.Kind switch { OutputKind.Usb => Icons.Usb, OutputKind.Bluetooth => Icons.Bluetooth, OutputKind.Wired => Icons.Phones, _ => Icons.Speaker };

    public static void Show(Hub hub, FrameworkElement by)
    {
        Flyout? panel = null;
        var (body, music) = (new StackPanel(), hub.Player.Music);
        void Draw()
        {
            body.Children.Clear();
            var (path, here) = (hub.Player.Path, music.Here);
            if (path != null) body.Children.Add(PathPieces.Banner(S, path, path.Brief, Controls.Link(S, Tx.path, () => { panel?.Hide(); hub.Places.ShowOver(NowViews.Path); }, Icons.Chevron)));
            else body.Children.Add(Controls.Hint(hub.Player.Error ?? (hub.App.Safe ? Tx.safe_body : here == null ? Tx.out_none : Tx.sound_nothing), S, 0));
            body.Children.Add(Controls.Label(Tx.output, S));
            var grid = new Grid { ColumnSpacing = 8, RowSpacing = 8, ColumnDefinitions = { new(), new() } };
            string How(OutputDevice d) => $"{d.KindName} · {(Excl(d) ? Tx.exclusive : Tx.shared)}";
            bool Excl(OutputDevice d) => music.ProfileOf(d.Key).Mode is var m && (m == OutputChoice.Exclusive || m == OutputChoice.Auto && d.Kind == OutputKind.Usb);
            var outputs = new List<(string Key, string Name, string Note, IconData Icon)> { ("", Tx.automatic, music.Devices.FirstOrDefault(d => d.IsDefault) is { } w ? music.NameOf(w) : Tx.language_system, Icons.Speaker) };
            outputs.AddRange(music.Devices.Select(d => (d.Key, music.NameOf(d), How(d), IconOf(d))));
            foreach (var (i, o) in outputs.Index())
            {
                if (i % 2 == 0) grid.RowDefinitions.Add(Controls.AutoRow());
                var (name, note) = (Controls.Text(o.Name, 13.5, 700, S.Ink, line: 20), Controls.Text(o.Note, 13, 500, S.Muted, line: 18));
                var glyph = new Glyph(o.Icon, S.Ink, 20);
                var row = new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { glyph, new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { name, note } }.At(column: 1) } };
                var b = new Btn(row, $"{o.Name}, {o.Note}", () => music.SelectOutput(o.Key), Role.Radio)
                {
                    MinHeight = Metrics.H(46), Padding = new(12, 6, 12, 6), CornerRadius = new(6), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch,
                    On = o.Key.Length == 0 ? music.Follows : !music.Follows && here?.Key == o.Key,
                };
                b.Look = x => (name.Foreground, note.Foreground, glyph.Brush) = x.On ? (S.OnPrimary, S.OnPrimary, S.OnPrimary) : (S.Ink, S.Muted, S.Ink);
                grid.Children.Add(b.Fill(S.Chip, S.Press, on: S.Ink).At(i / 2, i % 2));
            }
            AutomationProperties.SetName(grid, Tx.output);
            body.Children.Add(Rove.Attach(grid, Orientation.Vertical));
            if (here == null || here.Kind == OutputKind.Bluetooth) return;   // por Bluetooth, el exclusivo no cambia nada: Windows comprime igual
            body.Children.Add(Controls.Label(Tx.mode, S));
            body.Children.Add(Controls.Segment(S, Tx.mode, [("excl", Tx.exclusive), ("shared", Tx.shared)], Excl(here) ? "excl" : "shared",
                v => music.EditProfile(here.Key, p => p with { Mode = v == "shared" ? OutputChoice.Shared : OutputChoice.Exclusive }), stretch: true));
            body.Children.Add(Controls.Hint(Excl(here) ? Tx.mode_excl_short : Tx.mode_shared_short, S));
        }
        // La salida y la ruta cambian un momento después de elegir: el panel las sigue mientras está abierto.
        var shown = "";
        void Follow()
        {
            var key = $"{music.Here?.Key}|{music.Follows}|{music.Devices.Count}|{hub.Player.Path?.Title}|{hub.Player.Path?.Brief}|{hub.Player.Error}|{(music.Here is { } d ? music.ProfileOf(d.Key).Mode : 0)}";
            if (key == shown) return;
            shown = key;
            Draw();
        }
        body.Loaded += (_, _) => { hub.Player.Changed += Follow; music.OutputsChanged += Follow; Follow(); };
        body.Unloaded += (_, _) => { hub.Player.Changed -= Follow; music.OutputsChanged -= Follow; };
        Draw();
        var title = Controls.Text(Tx.sound, 18, 800, S.Ink);
        title.Margin = new(18, 14, 18, 10);
        var label = Controls.Label(Tx.volume, S, top: 10);
        var foot = new Border { Child = new StackPanel { Children = { label, Volume(hub) } }, BorderBrush = S.Line, BorderThickness = new(0, 1, 0, 0), Padding = new(18, 0, 18, 14) };
        panel = Floating.Show(by, Tx.sound, 440, new Grid { RowDefinitions = { Controls.AutoRow(), new() { Height = GridLength.Auto }, Controls.AutoRow() }, Children = { title, new Fitted(body, new(18, 0, 18, 12)).At(row: 1), foot.At(row: 2) } });
    }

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
            var (p, music) = (hub.Player, hub.Player.Music);
            var stuck = music.VolumeStuck;
            updating = true;
            bar.Value = stuck ? 100 : p.Volume * 100;
            updating = false;
            bar.IsEnabled = mute.IsEnabled = !stuck;
            number.Text = stuck ? Tx.@fixed : Fmt.Percent(p.Muted ? 0 : p.Volume);
            Controls.Change(mute, p.Muted || p.Volume <= 0 ? Icons.Muted : Icons.Volume, p.Muted ? Tx.unmute : Tx.mute);
            note.Text = stuck ? p.Stats?.Dop == true ? Tx.vol_dop(p.DeviceName) : Tx.vol_knob(p.DeviceName) : music.VolumeControl == VolumeControl.Hardware ? Tx.vol_hardware(p.DeviceName)
                : p.Volume < 1 || p.Muted ? Tx.vol_digital : music.Exclusive ? Tx.vol_intact : music.Here?.Kind == OutputKind.Bluetooth ? Tx.vol_bt : Tx.vol_shared;
        }
        bar.ValueChanged += (_, _) => { if (!updating) hub.Player.Volume = bar.Value / 100; };
        box.Loaded += (_, _) => { hub.Player.Changed += Look; Look(); };
        box.Unloaded += (_, _) => hub.Player.Changed -= Look;
        return box;
    }
}
