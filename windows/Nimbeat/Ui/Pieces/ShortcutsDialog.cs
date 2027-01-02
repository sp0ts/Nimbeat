using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>La lista de atajos (<c>DIALOG.atajos</c>). Los de las órdenes salen de <see cref="Acts"/>: solo están los que existen.</summary>
internal static class ShortcutsDialog
{
    private static Scheme S => Ambient.App;

    public static DialogSpec Make(Hub hub)
    {
        var d = hub.Do;
        IEnumerable<(string, string[])> Of(params ReadOnlySpan<(Command? Command, string? Name)> all)
        {
            var made = new List<(string, string[])>();
            foreach (var (c, name) in all) if (c?.Keys is { } k) made.Add((name ?? c.Text(), [.. k.Parts]));
            return made;
        }
        (string, string[])[] lists =
        [
            (Tx.sc_move, ["↑", "↓"]), (Tx.sc_enter, [Tx.key_enter]), (Tx.sc_all, ["Ctrl", "A"]), (Tx.sc_space, ["Ctrl", Tx.key_space]), (Tx.sc_click, ["Ctrl", Tx.key_click]), (Tx.sc_shift, [Tx.key_shift, Tx.key_click]),
            (Tx.sc_reorder, ["Alt", "↑"]), (Tx.sc_del, [Tx.key_del]), (Tx.sc_menu, [Tx.key_shift, "F10"]), (Tx.ui_letter, ["A–Z"]), (Tx.ui_colkeys, [Tx.key_shift, "←", "→"]),
        ];
        var left = new StackPanel
        {
            Children =
            {
                Group(Tx.sc_play, Of((d.Play, Tx.sc_pp), (d.Next, null), (d.Previous, null), (d.VolumeUp, null), (d.VolumeDown, null), (d.Mute, null), (d.Shuffle, Tx.shuffle))),
                Group(Tx.sc_nav, [.. Of((d.Find, null), (d.Back, null), (d.Forward, null), (d.GoHome, null), (d.GoAlbums, null), (d.GoArtists, null), (d.GoSongs, null), (d.Full, Tx.tab_playing), (d.Panel, null), (d.OpenFiles, null), (d.GoSettings, null)), (Tx.close, ["Esc"]), .. Of((d.Slim, null), (d.NewPlaylist, null)), (Tx.ui_menus, ["F10"])]),
            },
        };
        var body = new Grid { ColumnSpacing = 34, ColumnDefinitions = { new(), new() }, Children = { left, Group(Tx.sc_lists, lists).At(column: 1) } };
        return new(Tx.w_shortcuts, body) { Width = 720, Ok = Tx.close, Cancel = null };
    }

    private static StackPanel Group(string title, IEnumerable<(string What, string[] Keys)> all)
    {
        var box = new StackPanel { Children = { Controls.Label(title, S, top: 4, bottom: 6) } };
        foreach (var (what, keys) in all)
        {
            var caps = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
            foreach (var k in keys)
                caps.Children.Add(new Border { Child = Controls.Text(k, 12, 600, S.Ink, line: 16), CornerRadius = new(4), Padding = new(8, 2, 8, 2), Background = S.Chip, BorderBrush = S.Line, BorderThickness = new(1) });
            var text = Controls.Text(what, 13.5, 500, S.Ink);
            text.VerticalAlignment = VerticalAlignment.Center;
            var row = new Grid { MinHeight = Metrics.H(34), ColumnSpacing = 12, BorderBrush = S.Line, BorderThickness = new(0, 0, 0, 1), ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { text, caps.At(column: 1) } };
            AutomationProperties.SetName(row, $"{what}: {string.Join(" + ", keys)}");
            box.Children.Add(row);
        }
        return box;
    }
}
