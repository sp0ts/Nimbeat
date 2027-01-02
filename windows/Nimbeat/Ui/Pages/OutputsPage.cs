using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Sonido y salidas (<c>PAGES.salidas</c>): las salidas por tipo, una por fila, y lo que se ajusta en la de ahora. Los equipos de la red y «Mostrar Nimbeat al conectar un DAC» llegan en
/// el paso P13.
/// </summary>
internal sealed partial class OutputsPage : SettingsPage
{
    private static readonly OutputKind[] Kinds = [OutputKind.Usb, OutputKind.Bluetooth, OutputKind.Wired, OutputKind.Speakers, OutputKind.Hdmi, OutputKind.Digital];

    public OutputsPage(Hub hub, Place place) : base(hub, place, "salidas")
    {
        var (music, set) = (hub.Player.Music, hub.Settings);
        var parts = new List<FrameworkElement?>
        {
            Follow(() => $"{music.Devices.Count}|{music.Follows}|{music.Devices.FirstOrDefault(d => d.IsDefault)?.Key}|{set.OutputNames.Value.Count}", () => music.Devices.Count == 0 ? Controls.Hint(hub.App.Safe ? Tx.safe_body : Tx.out_none, S) : Group("", Windows())),
        };
        foreach (var k in Kinds)
            parts.Add(Follow(() => $"{set.FoldedOutputs.Value.Contains(k.ToString())}|{music.Here?.Key}|{music.Follows}|{string.Join(',', music.Devices.Where(d => d.Kind == k).Select(d => d.Key + music.NameOf(d) + Sound.How(hub, d)))}", () => Kind(k)));
        parts.Add(Follow(() => music.Here is { } d ? $"{d.Key}|{music.NameOf(d)}|{Sound.How(hub, d)}|{Sound.EqSummary(hub, d.Key)}|{music.ProfileOf(d.Key).Crossfeed}" : "", () => music.Here is not { } d ? null : Group(Tx.out_settings(music.NameOf(d)),
            Rows.Go(S, Tx.out_open, Sound.How(hub, d), () => hub.Go("salida", d.Key), Sound.IconOf(d)),
            Rows.Go(S, Tx.equalizer, Sound.EqSummary(hub, d.Key), () => hub.Go("ecualizador"), Icons.Sliders),
            Sound.Crossfeed(hub, d.Key, Icons.Phones, Tx.xf_body),
            Rows.Row(S, Tx.balance, Tx.balance_note, Sound.Balance(hub, d.Key), Icons.Volume))));
        parts.Add(Follow(() => $"{set.ReplayGain.Value}|{set.DsdProcessing.Value}", () => Group(Tx.processing, PlaybackSettingsPage.ReplayGain(hub),
            Rows.Pick(S, Tx.dsdproc, Tx.dsdproc_note, [("native", Tx.c_dsdproc_native, ""), ("pcm", Tx.c_dsdproc_pcm, "")], () => set.DsdProcessing.Value == DsdProcessing.Pcm ? "pcm" : "native", v => set.DsdProcessing.Value = v == "pcm" ? DsdProcessing.Pcm : DsdProcessing.Native, info: Tx.dsdproc_body))));
        parts.Add(Foot(Tx.per_output_note));
        parts.Add(Follow(() => string.Join(',', Away(hub).Select(a => a.Key + a.Name)), () => Group(Tx.out_saved, [.. Away(hub).Select(a => Rows.Go(S, a.Name, Tx.out_saved_note, () => hub.Go("salida", a.Key), Icons.Usb))])));
        Show(Tx.settings_sound, Tx.sound_sub, null, null, [.. parts]);
    }

    /// <summary>Los DAC que Nimbeat conoce y no están conectados, con el nombre que se les puso.</summary>
    private static IEnumerable<(string Key, string Name)> Away(Hub hub) =>
        hub.Settings.KnownDacs.Value.Where(k => hub.Player.Music.Devices.All(d => d.Key != k.Key)).Select(k => (k.Key, hub.Settings.OutputNames.Value.Get(k.Key, k.Value))).OrderBy(k => k.Item2);

    /// <summary>Seguir a Windows: su salida predeterminada, y otra si cambia.</summary>
    private Grid Windows()
    {
        var music = Hub.Player.Music;
        return Row(Icons.Computer, Tx.out_windows, music.Devices.FirstOrDefault(d => d.IsDefault) is { } d ? Tx.out_windows_now(music.NameOf(d)) : "", music.Follows, false, () => Hub.Do.ChooseOutput(""));
    }

    private StackPanel? Kind(OutputKind k)
    {
        var (music, folded) = (Hub.Player.Music, Hub.Settings.FoldedOutputs);
        var list = music.Devices.Where(d => d.Kind == k).ToList();
        if (list.Count == 0) return null;
        var (shut, name, title) = (folded.Value.Contains(k.ToString()), k.ToString(), OutputDevice.NameOf(k));
        var (words, count) = (Controls.Text(title, 12.5, 700, S.Muted, line: 18), Controls.Text(list.Count.ToString(), 12.5, 500, S.Muted, line: 18));
        var row = Controls.Row(6, new Glyph(shut ? Icons.Chevron : Icons.Down, S.Muted, 14), words, count, shut && list.Exists(d => d.Key == music.Here?.Key) ? Controls.Tag(S, Tx.out_here, "ok") : null);
        var head = new Btn(row, title, () => folded.Value = new(shut ? folded.Value.Where(x => x != name) : folded.Value.Append(name)), Role.Toggle) { Height = Metrics.H(26), Padding = new(5, 0, 8, 0), Margin = new(-6, 10, 0, 2), HorizontalAlignment = HorizontalAlignment.Left, On = !shut };
        head.Look = x => words.Foreground = x.Over ? S.Ink : S.Muted;
        AutomationProperties.SetHeadingLevel(head, AutomationHeadingLevel.Level2);
        var box = new StackPanel { Children = { head.Fill(Ambient.None, S.Chip) } };
        if (!shut)
        {
            var group = Rows.Group(S, [.. list.Select(d => Output(d))]);
            AutomationProperties.SetName(group.Child, title);
            box.Children.Add(group);
        }
        return box;
    }

    private Grid Output(OutputDevice d)
    {
        var music = Hub.Player.Music;
        var (name, here) = (music.NameOf(d), music.Here?.Key == d.Key);
        var row = Row(Sound.IconOf(d), name, Sound.How(Hub, d), here && !music.Follows, here, () => Hub.Do.ChooseOutput(d.Key));
        Btn more = null!;
        more = Controls.Icon(S, Icons.More, Tx.more_x(name), () => Menus.Show(more, Sound.Menu(Hub, d)), 28, 16, role: Role.Menu);
        row.ColumnDefinitions.Add(Controls.Auto());
        row.ColumnDefinitions.Add(Controls.Auto());
        row.Children.Add(Controls.Icon(S, Icons.Gear, Tx.out_options_x(name), () => Hub.Go("salida", d.Key), 28, 16).At(column: 1));
        row.Children.Add(more.At(column: 2));
        row.Padding = new(0, 0, 8, 0);
        row.ContextRequested += (_, e) => { e.Handled = true; Menus.ShowAt(row, e.TryGetPosition(row, out var p) ? p : null, Sound.Menu(Hub, d)); };
        return row;
    }

    /// <summary>Una salida que se elige (<c>.orow</c>): su círculo, su ícono y cómo suena.</summary>
    private static Grid Row(IconData icon, string name, string how, bool on, bool here, Action choose)
    {
        var ring = new Ellipse { Width = 18, Height = 18, VerticalAlignment = VerticalAlignment.Center };
        var words = Rows.Words(S, name, how);
        words.VerticalAlignment = VerticalAlignment.Center;
        var content = new Grid { ColumnSpacing = 12, ColumnDefinitions = { Controls.Auto(), Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { ring, new Glyph(icon, S.Ink, 20).At(column: 1), words.At(column: 2) } };
        if (here) content.Children.Add(Controls.Tag(S, Tx.out_here, "ok").At(column: 3));
        var b = Rows.Wide(new Btn(content, here ? $"{name}, {how}, {Tx.out_here}" : $"{name}, {how}", choose, Role.Radio) { MinHeight = Metrics.H(48), Padding = new(12, 6, 12, 6), On = on }, S);
        b.Look = x => (ring.Stroke, ring.StrokeThickness) = (x.On ? S.Ink : S.Field, x.On ? 5 : 1.5);
        return new Grid { ColumnSpacing = 2, Background = here ? S.Chip : Ambient.None, ColumnDefinitions = { Controls.Star() }, Children = { b } };
    }
}
