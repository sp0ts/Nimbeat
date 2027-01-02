using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Data;
using Nimbeat.Scan;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Un tipo de fuente en pantalla (<c>KINDS</c>): su ícono, su nombre y cómo se conecta una.</summary>
/// <param name="Connect">Abre lo que haga falta para agregar una. Null: todavía no se puede, y no se ofrece.</param>
internal sealed record SourceType(string Kind, IconData Icon, Func<string> Name, Func<string> Note, Func<string> Group, Func<string> Title, Func<Hub, Task>? Connect = null);

/// <summary>Cómo se ve una fuente: su tipo y en qué está. Lo usan el menú lateral, la barra de estado, las filas de filtros y las pantallas de Fuentes.</summary>
internal static class SourceLook
{
    /// <summary>En el orden en que se ofrecen. Para que se pueda agregar un tipo, basta con darle su <see cref="SourceType.Connect"/>.</summary>
    public static readonly SourceType[] Types =
    [
        new(SourceKind.Local, Icons.Folder, () => Tx.k_pc, () => Tx.add_pc_note, () => Tx.k_pc, () => Tx.this_pc, FolderDialog.ConnectAsync),
        new(SourceKind.Dropbox, Icons.Cloud, () => "Dropbox", () => Tx.add_dropbox_note, () => Tx.kind_cloud, () => Tx.kind_cloud_l),
        new(SourceKind.Tidal, Icons.Wave, () => "Tidal", () => Tx.add_tidal_note, () => Tx.kind_cloud, () => Tx.kind_cloud_l),
        new(SourceKind.Subsonic, Icons.Server, () => "Navidrome / Subsonic", () => Tx.add_subsonic_note, () => Tx.kind_server, () => Tx.kind_servers),
        new(SourceKind.Jellyfin, Icons.Server, () => "Jellyfin", () => Tx.add_jellyfin_note, () => Tx.kind_server, () => Tx.kind_servers),
        new(SourceKind.Plex, Icons.Server, () => "Plex", () => Tx.add_plex_note, () => Tx.kind_server, () => Tx.kind_servers),
        new(SourceKind.Smb, Icons.Drive, () => "SMB", () => Tx.add_smb_note, () => Tx.kind_network, () => Tx.kind_networks),
        new(SourceKind.Sftp, Icons.Lock, () => "SFTP", () => Tx.add_sftp_note, () => Tx.kind_network, () => Tx.kind_networks),
        new(SourceKind.Ftp, Icons.Drive, () => "FTP", () => Tx.add_ftp_note, () => Tx.kind_network, () => Tx.kind_networks),
        new(SourceKind.WebDav, Icons.Globe, () => "WebDAV", () => Tx.add_webdav_note, () => Tx.kind_network, () => Tx.kind_networks),
    ];
    public static IEnumerable<SourceType> Offered => Types.Where(t => t.Connect != null);
    public static SourceType TypeOf(string kind) => Array.Find(Types, t => t.Kind == kind) ?? Types[0];

    /// <summary>En qué está una fuente (<c>sourceState</c>).</summary>
    /// <param name="Level">ok, scan, warn o bad.</param>
    /// <param name="Short">Lo que cabe en el menú lateral; con ok, cuántas canciones tiene.</param>
    public sealed record State(string Level, string Text, string Short);

    public static State Of(Hub hub, SourceRow s)
    {
        var (now, pc, count) = (hub.App.Sources.StateOf(s.Id), s.Kind == SourceKind.Local, Fmt.Number(s.Files));
        if (now is { Running: true })
            return now.Phase == ScanPhase.Listing ? new("scan", now.Done > 0 ? Tx.src_looking(Fmt.Number(now.Done)) : Tx.src_finding, now.Done > 0 ? Fmt.Number(now.Done) : "…") : new("scan", Tx.updating_pct(now.Percent), Fmt.Percent(now.Part));
        var ago = DateTimeOffset.UtcNow - DateTimeOffset.FromUnixTimeMilliseconds(s.LastScanAt);
        if (SourceProblem.Parse(s.LastError) is { } p)
            return p.Trouble switch
            {
                SourceTrouble.Away when pc => new("warn", Tx.src_away_state, Tx.src_away_short), SourceTrouble.Away => new("warn", Tx.st_offline(Fmt.Number((long)ago.TotalMinutes)), Tx.offline_short),
                SourceTrouble.SignIn => new("bad", Tx.sign_in_again, Tx.ui_signin), SourceTrouble.Denied => new("bad", Tx.src_denied_state, Tx.src_failed_short), SourceTrouble.Empty => new("warn", Tx.src_empty_state, Tx.src_failed_short),
                _ => new("warn", Tx.src_failed_state, Tx.src_failed_short),
            };
        if (s.LastScanAt == 0) return new("warn", Tx.src_never, count);
        if (pc && (hub.App.Sources.Watches(s.Id) || hub.App.Options.Sample)) return new("ok", Tx.watching, count);
        var at = Fmt.FromMs(s.LastScanAt);
        return new("ok", ago.TotalMinutes < 60 ? Tx.synced_min(Math.Max(1, (int)ago.TotalMinutes)) : at.Date == DateTime.Today ? Tx.updated_today(Fmt.Clock(at)) : Tx.src_updated(Library.Listing.Ago(s.LastScanAt)), count);
    }

    /// <summary>El punto de un estado (<c>.st</c>): lleno, hueco si algo va mal, o latiendo si se está leyendo.</summary>
    public static FrameworkElement Dot(Scheme s, string level, double size = 8)
    {
        if (level != "scan") return Controls.LevelDot(s, level, size);
        var e = new Ellipse { Width = size, Height = size, Fill = s.Ink, VerticalAlignment = VerticalAlignment.Center };
        Motion.Pulse(e, .3, 1400);
        return e;
    }

    /// <summary>El aviso de lo que le pasa a una fuente y qué hacer; null si no le pasa nada.</summary>
    public static Border? Banner(Hub hub, Scheme s, SourceRow row)
    {
        if (SourceProblem.Parse(row.LastError) is not { } p) return null;
        var pc = row.Kind == SourceKind.Local;
        var b = Controls.Banner(s, p.Trouble is SourceTrouble.SignIn or SourceTrouble.Denied ? "bad" : "warn", TypeOf(row.Kind).Icon, $"{LibraryData.NameOf(row)}: {Tx.Lower(Of(hub, row).Text)}",
            p.Text(pc) + (p.Code.Length > 0 ? " " + Tx.error_code(p.Code) : ""), Controls.Link(s, Tx.retry, () => hub.Run(() => hub.App.Sources.ScanAsync(row.Id))));
        b.Margin = new(0, 0, 0, 12);
        return b;
    }

    /// <summary>El menú de una fuente (<c>menu-fuente</c>).</summary>
    public static IReadOnlyList<MenuEntry?> Menu(Hub hub, SourceRow s) =>
    [
        MenuEntry.Head(LibraryData.NameOf(s)),
        new(Tx.see_in_library, Icons.Library, () => InLibrary(hub, s)),
        hub.App.Sources.StateOf(s.Id)?.Running == true ? new(Tx.cancel_reading, Icons.Close, () => hub.App.Sources.Cancel(s.Id)) : hub.App.Sources.Kinds.ContainsKey(s.Kind) ? new(Tx.update_now, Icons.Refresh, () => Update(hub, s)) : null,
        Pages.Has("fuente") ? new(Tx.options, Icons.Sliders, () => hub.Go("fuente", s.Id)) : null, MenuEntry.Separator,
        new(Tx.remove, Icons.Trash, () => hub.Run(() => RemoveAsync(hub, s))) { Danger = true },
    ];

    public static void InLibrary(Hub hub, SourceRow s)
    {
        if (s.Kind == SourceKind.Tidal && hub.Go("streaming")) return;
        Filter.Set(new(s.Id));
        hub.Go("albumes");
    }

    public static void Update(Hub hub, SourceRow s)
    {
        hub.Snack.Say(Tx.updating_x(LibraryData.NameOf(s)));
        hub.Run(() => hub.App.Sources.ScanAsync(s.Id));
    }

    /// <summary>Pregunta y la quita, con Deshacer.</summary>
    public static async Task RemoveAsync(Hub hub, SourceRow s)
    {
        var name = LibraryData.NameOf(s);
        if (!await hub.Dialogs.ShowAsync(new(Tx.remove_ask(name), Controls.Text(Tx.remove_body(name), 13.5, 500, Ambient.App.Muted, TextWrapping.Wrap, 20)) { Ok = Tx.remove, Danger = true })) return;
        var undo = await hub.App.Sources.RemoveAsync(s.Id);
        if (Filter.Source == s.Id) Filter.Set(Filter.Now with { Source = SourceKind.OwnSources });
        if (hub.Places.Here is { Page: "fuente" } here && here.Number == s.Id) hub.Go(Pages.Has("fuentes") ? "fuentes" : Pages.First);
        hub.Places.Drop(x => x.Page == "fuente" && x.Number == s.Id);
        hub.Snack.Say(Tx.source_removed(name), () => hub.Run(undo));
    }

    /// <summary>Agregar una fuente: directo, si hay un solo tipo; si no, se elige cuál (<c>agregar-fuente</c>).</summary>
    public static async Task AddAsync(Hub hub)
    {
        var all = Offered.ToList();
        if (all.Count == 1) { await all[0].Connect!(hub); return; }
        var body = new StackPanel { Children = { Controls.Text(Tx.add_intro, 13.5, 500, Ambient.App.Muted, TextWrapping.Wrap, 20) } };
        foreach (var group in all.GroupBy(t => t.Title()))
        {
            body.Children.Add(Controls.Label(group.Key, Ambient.App));
            body.Children.Add(Across(group.ToList(), 2, t => Button(Ambient.App, t, note: true, () => hub.Run(() => t.Connect!(hub)), inDialog: true)));
        }
        await hub.Dialogs.ShowAsync(new(Tx.add_source, body) { Width = 720 });
    }

    /// <summary>Un tipo de fuente para agregar (<c>.kind</c>).</summary>
    public static Btn Button(Scheme s, SourceType t, bool note, Action click, bool inDialog = false)
    {
        var words = Rows.Words(s, t.Name(), note ? t.Note() : "");
        words.VerticalAlignment = VerticalAlignment.Center;
        var row = new Grid { ColumnSpacing = 12, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { new Border { Width = 32, Height = 32, CornerRadius = new(6), Background = s.Chip, Child = new Glyph(t.Icon, s.Ink, 18) }, words.At(column: 1) } };
        var b = new Btn(row, note ? $"{t.Name()}. {t.Note()}" : t.Name(), click) { MinHeight = Metrics.H(note ? 52 : 44), Padding = new(note ? 12 : 10, note ? 9 : 5, note ? 12 : 10, note ? 9 : 5), CornerRadius = new(6), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch };
        if (inDialog) return b.Fill(s.Chip, s.Press);
        (b.BorderBrush, b.BorderThickness) = (s.GlassLine, new(1));
        return b.Fill(s.Glass, s.GlassHover);
    }

    public static Grid Across<T>(IReadOnlyList<T> items, int across, Func<T, FrameworkElement> make)
    {
        var g = new Grid { ColumnSpacing = 8, RowSpacing = 8 };
        for (var i = 0; i < across; i++) g.ColumnDefinitions.Add(Controls.Star());
        foreach (var (i, item) in items.Index())
        {
            if (i % across == 0) g.RowDefinitions.Add(Controls.AutoRow());
            g.Children.Add(make(item).At(i / across, i % across));
        }
        return g;
    }
}
