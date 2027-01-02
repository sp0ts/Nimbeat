using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El panel de sonido que abre el reproductor (<c>FLY.sonido</c>): la ruta, la salida, el modo, el ecualizador y el crossfeed; el volumen queda siempre a la vista, abajo. Sigue lo que
/// pasa mientras está abierto.
/// </summary>
internal static class SoundPanel
{
    private static Scheme S => Ambient.App;

    public static void Show(Hub hub, FrameworkElement by)
    {
        Flyout? panel = null;
        var (music, settings) = (hub.Player.Music, hub.Settings);
        void Go(string page) { panel?.Hide(); hub.Go(page); }

        var state = new Live(hub, () => $"{hub.Player.Path?.Title}|{hub.Player.Path?.Brief}|{hub.Player.Error}|{music.LoudAsk}|{music.Here?.Key}|{Sound.BitPerfectKey(hub)}", () =>
        {
            if (Sound.Loud(hub, S) is { } loud) return loud;
            if (hub.Player.Path is not { } path) return Controls.Hint(hub.Player.Error ?? (hub.App.Safe ? Tx.safe_body : music.Here == null ? Tx.out_none : Tx.sound_nothing), S, 0);
            var link = Controls.Link(S, Tx.path, () => { panel?.Hide(); hub.Places.ShowOver(NowViews.Path); }, Icons.Chevron);
            AutomationProperties.SetName(link, Tx.see_path);
            var box = new StackPanel { Children = { PathPieces.Banner(S, path, path.Brief, link) } };
            if (Sound.BitPerfect(hub, S, wide: true) is { } button) box.Children.Add(button);
            return box;
        });
        var outputs = new Live(hub, () => $"{music.Follows}|{music.Here?.Key}|{string.Join(',', music.Devices.Select(d => d.Key + music.NameOf(d) + Sound.How(hub, d) + d.IsDefault))}", () => Outputs(hub));
        var mode = new Live(hub, () => music.Here is { Kind: not OutputKind.Bluetooth } d ? $"{d.Key}|{Sound.Exclusive(hub, d.Key, d.Kind)}" : "", () => music.Here is not { Kind: not OutputKind.Bluetooth } d ? null : new StackPanel
        {
            Children = { Controls.Label(Tx.mode, S), Sound.Mode(hub, d, stretch: true), Controls.Hint(Sound.Exclusive(hub, d.Key, d.Kind) ? Tx.mode_excl_short : Tx.mode_shared_short, S) },
        });
        var effects = new Live(hub, () => music.Here is { } d ? $"{d.Key}|{Sound.EqSummary(hub, d.Key)}|{music.ProfileOf(d.Key).Crossfeed}" : "", () =>
        {
            if (music.Here is not { } d) return null;
            var eq = music.EqOf(d.Key);
            var pencil = Controls.Icon(S, Icons.Edit, Tx.eq_open, () => Go("ecualizador"), 28, 16);
            var toggle = Controls.Switch(S, Tx.equalizer, eq.On, on => music.SetEq(d.Key, music.EqOf(d.Key) with { On = on }));
            var (one, two) = (Rows.Row(S, Tx.equalizer, Sound.EqName(hub, eq), Controls.Row(12, pencil, toggle)), Sound.Crossfeed(hub, d.Key));
            foreach (var r in new[] { one, two }) (r.Padding, r.MinHeight) = (new(0, 4, 0, 4), Metrics.H(48));
            return new StackPanel { Margin = new(0, 4, 0, 0), Children = { one, two } };
        });

        var title = Controls.Text(Tx.sound, 18, 800, S.Ink);
        title.VerticalAlignment = VerticalAlignment.Center;
        var head = new Grid { Margin = new(18, 14, 18, 10), ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { title, Controls.Link(S, Tx.sound_all, () => Go("salidas"), Icons.Chevron).At(column: 1) } };
        var body = new StackPanel { Children = { state, outputs, mode, effects } };
        var foot = new Border { Child = new StackPanel { Children = { Controls.Label(Tx.volume, S, top: 10), Sound.Volume(hub, S) } }, BorderBrush = S.Line, BorderThickness = new(0, 1, 0, 0), Padding = new(18, 0, 18, 14) };
        // Si no cabe, se desplaza lo del medio: el volumen no se va nunca.
        panel = Floating.Show(by, Tx.sound, 440, new Grid { MaxHeight = Math.Max(200, by.XamlRoot.Size.Height - 64), RowDefinitions = { Controls.AutoRow(), new(), Controls.AutoRow() }, Children = { head, new Fitted(body, new(18, 0, 18, 12)).At(row: 1), foot.At(row: 2) } });
    }

    /// <summary>Las salidas en dos columnas. La primera sigue a la que use Windows.</summary>
    private static StackPanel Outputs(Hub hub)
    {
        var (music, grid) = (hub.Player.Music, new Grid { ColumnSpacing = 8, RowSpacing = 8, ColumnDefinitions = { new(), new() } });
        var all = new List<(string Key, string Name, string Note, IconData Icon)> { ("", Tx.automatic, music.Devices.FirstOrDefault(d => d.IsDefault) is { } w ? music.NameOf(w) : Tx.language_system, Icons.Speaker) };
        all.AddRange(music.Devices.Select(d => (d.Key, music.NameOf(d), Sound.How(hub, d), Sound.IconOf(d))));
        foreach (var (i, o) in all.Index())
        {
            if (i % 2 == 0) grid.RowDefinitions.Add(Controls.AutoRow());
            var (name, note) = (Controls.Text(o.Name, 13.5, 700, S.Ink, line: 20), Controls.Text(o.Note, 13, 500, S.Muted, line: 18));
            var glyph = new Glyph(o.Icon, S.Ink, 20);
            var row = new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { glyph, new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { name, note } }.At(column: 1) } };
            var b = new Btn(row, $"{o.Name}, {o.Note}", () => hub.Do.ChooseOutput(o.Key), Role.Radio)
            {
                MinHeight = Metrics.H(46), Padding = new(12, 6, 12, 6), CornerRadius = new(6), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch,
                On = o.Key.Length == 0 ? music.Follows : !music.Follows && music.Here?.Key == o.Key,
            };
            b.Look = x => (name.Foreground, note.Foreground, glyph.Brush) = x.On ? (S.OnPrimary, S.OnPrimary, S.OnPrimary) : (S.Ink, S.Muted, S.Ink);
            grid.Children.Add(b.Fill(S.Chip, S.Press, on: S.Ink).At(i / 2, i % 2));
        }
        AutomationProperties.SetName(grid, Tx.output);
        return new StackPanel { Children = { Controls.Label(Tx.output, S), Rove.Attach(grid, Orientation.Vertical) } };
    }

    /// <summary>En una ventana angosta, el volumen va en su propio panel.</summary>
    public static void ShowVolume(Hub hub, FrameworkElement by)
    {
        var name = Controls.Text(hub.Player.DeviceName, 13.5, 700, S.Ink);
        name.Margin = new(0, 0, 0, 4);
        Floating.Show(by, Tx.volume, 280, new StackPanel { Padding = new(16), Children = { name, Sound.Volume(hub, S) } });
    }
}
