using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Qué copia suena (D-147): en la cola de ahora (<c>calidad-cola</c>) y la de una canción en una playlist (<c>fijar-copia</c>).</summary>
internal static class CopyDialogs
{
    private static Scheme S => Ambient.App;
    private static readonly CopyMode[] Modes = [CopyMode.Settings, CopyMode.Device, CopyMode.Quality, CopyMode.SaveData, CopyMode.DeviceOnly, CopyMode.Order];

    public static string NameOf(CopyMode m) => m switch { CopyMode.Device => Tx.cr_pc, CopyMode.Quality => Tx.cr_quality, CopyMode.SaveData => Tx.cr_save, CopyMode.DeviceOnly => Tx.cr_pconly, CopyMode.Order => Tx.cr_order, _ => Tx.cr_settings };
    private static string NoteOf(CopyMode m) => m switch { CopyMode.Device => Tx.cr_pc_note, CopyMode.Quality => Tx.cr_quality_note, CopyMode.SaveData => Tx.cr_save_note, CopyMode.DeviceOnly => Tx.cr_pconly_note, CopyMode.Order => Tx.cr_order_note, _ => Tx.cr_settings_note };

    /// <summary>La calidad de esta cola. No cambia nada hasta Aplicar, y se puede deshacer.</summary>
    public static async Task QueueAsync(Hub hub)
    {
        var (music, now) = (hub.Player.Music, false);
        var was = music.QueuePolicy;
        var (rules, read) = Rules(hub, was);
        var body = new StackPanel
        {
            Spacing = 10,
            Children =
            {
                Controls.Text(Tx.cr_queue_body, 13.5, 500, S.Muted, TextWrapping.Wrap, 20), rules,
                Rows.InDialog(Rows.Group(S, Rows.Switch(S, Tx.cr_apply_now, Tx.cr_apply_now_body, false, on => now = on))),
            },
        };
        if (!await hub.Dialogs.ShowAsync(new(Tx.cr_queue_quality, body) { Width = 540, Ok = Tx.apply })) return;
        var policy = read();
        music.SetQueuePolicy(policy, now);
        hub.Snack.Say(Tx.cr_queue_done(NameOf(policy.Mode)), () => music.SetQueuePolicy(was, now));
    }

    /// <summary>Las reglas para elegir una y, con «Orden propio», las fuentes en orden. También le sirve a la regla de una playlist (paso P10).</summary>
    public static (FrameworkElement Box, Func<CopyPolicy> Read) Rules(Hub hub, CopyPolicy was)
    {
        var (mode, sources) = (was.Mode, hub.Library.Sources.Select(s => s.Id).ToList());
        var order = (was.Order ?? []).Where(sources.Contains).ToList();
        order.AddRange(sources.Except(order));
        var (list, holder) = (new StackPanel(), new Border { BorderBrush = S.Line, BorderThickness = new(0, 1, 0, 0) });
        void Draw(long moved = 0, bool up = false)
        {
            holder.Visibility = mode == CopyMode.Order ? Visibility.Visible : Visibility.Collapsed;
            list.Children.Clear();
            if (order.Count == 0) { var none = Controls.Hint(Tx.src_none_yet, S, 0); none.Margin = new(12); list.Children.Add(none); }
            foreach (var (i, id) in order.Index())
            {
                var source = hub.Library.Source(id)!;
                var name = LibraryData.NameOf(source);
                void To(int at) { order.RemoveAt(i); order.Insert(at, id); Draw(id, at < i); }
                var (above, below) = (Controls.Icon(S, Icons.Up, Tx.move_up_x(name), () => To(i - 1), 28, 15), Controls.Icon(S, Icons.Down, Tx.move_down_x(name), () => To(i + 1), 28, 15));
                (above.IsEnabled, below.IsEnabled, above.Alone, below.Alone) = (i > 0, i < order.Count - 1, true, true);   // con Tab, no con las flechas de las reglas
                var (number, words) = (Controls.Text((i + 1).ToString(), 13, 500, S.Muted), Controls.Text(name, 13.5, 700, S.Ink));
                number.VerticalAlignment = words.VerticalAlignment = VerticalAlignment.Center;
                list.Children.Add(new Grid
                {
                    ColumnSpacing = 12, MinHeight = Metrics.H(40), Padding = new(12, 3, 12, 3), ColumnDefinitions = { Controls.Auto(), Controls.Auto(), Controls.Star(), Controls.Auto(), Controls.Auto() },
                    Children = { number, Dot(source).At(column: 1), words.At(column: 2), above.At(column: 3), below.At(column: 4) },
                });
                if (id == moved) { var (one, two) = up ? (above, below) : (below, above); hub.Later(() => { if (!one.Focus(FocusState.Keyboard)) two.Focus(FocusState.Keyboard); }); }
            }
        }
        holder.Child = list;
        Draw();
        var options = Modes.Select(m => Rows.Option(S, ((int)m).ToString(), NameOf(m), NoteOf(m), m == mode)).ToList();
        var group = Rows.InDialog(Rows.Options(S, Tx.cr_queue_quality, options, v => { mode = (CopyMode)int.Parse(v); Draw(); }));
        ((StackPanel)group.Child).Children.Add(holder);
        return (group, () => new(mode, mode == CopyMode.Order ? [.. order] : null));
    }

    private static Ellipse Dot(SourceRow s) => new() { Width = 9, Height = 9, Fill = new SolidColorBrush(LibraryData.ColorOf(s)), VerticalAlignment = VerticalAlignment.Center };

    /// <summary>Fija la copia de una canción de una playlist, o vuelve a la regla. Vale desde la próxima vez que suene, con Deshacer.</summary>
    /// <param name="rule">La regla de la playlist.</param>
    public static async Task PinAsync(Hub hub, PlaylistItemRow item, SongRow song, CopyPolicy rule)
    {
        var copies = await hub.Player.Copies.AllAsync(song.Id, rule);
        long? picked = null;
        var changed = false;
        void Pick(long? id) { (picked, changed) = (id, true); hub.Dialogs.Close(); }
        var body = new StackPanel { Children = { Header(song), Controls.Text(Tx.pl_pick_copy_body, 13.5, 500, S.Muted, TextWrapping.Wrap, 20) } };
        var pin = copies.Any(c => c.Id == item.PinInstance) ? item.PinInstance : null;
        var plays = copies.FirstOrDefault(c => c.Available && c.Id == pin) ?? copies.FirstOrDefault(c => c.Available);
        List<FrameworkElement> rows = [];
        foreach (var c in copies)
        {
            var (kind, tag) = c.Id == pin ? (c == plays ? "ok" : "bad", Tx.pl_pinned_here) : !c.Available ? ("bad", Tx.cant_play) : c == plays ? ("ok", Tx.pl_plays_here) : ("", Tx.backup);
            var f = c.File;
            var words = Rows.Words(S, c.SourceName, $"{Quality.Of(f.SampleRate, f.BitDepth, f.Format is "DSF" or "DFF", f.Format, f.BitrateKbps)?.Label}{(c.Offline != null ? " · " + Tx.downloaded : c.OnDevice ? " · " + Tx.in_this_pc : "")}");
            words.VerticalAlignment = VerticalAlignment.Center;
            var source = hub.Library.Source(c.Source.Id);
            var row = new Grid { ColumnSpacing = 12, MinHeight = Metrics.H(46), Padding = new(12, 6, 12, 6), ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { words.At(column: 1), Controls.Tag(S, tag, kind, c.Id == pin ? Icons.Lock : null).At(column: 2) } };
            if (source != null) row.Children.Add(Dot(source));
            rows.Add(Rows.Wide(new Btn(row, $"{c.SourceName}, {tag}", () => Pick(c.Id), Role.Row), S));
        }
        var group = Rows.InDialog(Rows.Group(S, [.. rows]));
        group.Margin = new(0, 12, 0, 0);
        AutomationProperties.SetName(group.Child, Tx.pl_pick_title);
        body.Children.Add(group);
        if (pin != null) { var free = Controls.Link(S, Tx.pl_unpin, () => Pick(null)); (free.Margin, free.HorizontalAlignment) = (new(0, 10, 0, 0), HorizontalAlignment.Left); body.Children.Add(free); }
        await hub.Dialogs.ShowAsync(new(Tx.pl_pick_title, body) { Width = 540, Cancel = Tx.close });
        if (!changed || picked == item.PinInstance) return;
        var db = await hub.App.Library;
        await db.WriteAsync(s => s.Playlists.PinItem(item.Id, picked));
        hub.Snack.Say(picked is { } id ? Tx.pl_pinned(copies.First(c => c.Id == id).SourceName) : Tx.pl_unpinned, () => hub.Run(() => db.WriteAsync(s => s.Playlists.PinItem(item.Id, item.PinInstance))));
    }

    /// <summary>La canción de la que trata un diálogo (<c>songHead</c>).</summary>
    public static Grid Header(SongRow s)
    {
        var cover = new CoverView(S, 64, 8);
        cover.Show(s.ArtPath);
        var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(s.Title, 16, 700, S.Ink, line: 22), Controls.Text($"{s.Artist} · {s.Album}{(s.Year > 0 ? $" ({s.Year})" : "")}", 13, 500, S.Muted, line: 18) } };
        return new Grid { ColumnSpacing = 14, Margin = new(0, 4, 0, 12), ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { cover, words.At(column: 1) } };
    }
}
