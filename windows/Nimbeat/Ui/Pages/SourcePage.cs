using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Una fuente (<c>PAGES.fuente</c>): cómo está, sus opciones, lo último que llegó y quitarla. Lo propio de la nube, los servidores, las carpetas de red y Tidal (su acceso, su huella, qué
/// entra en la biblioteca) llega con cada una: es una fila más en <see cref="Options"/>.
/// </summary>
internal sealed partial class SourcePage : Page
{
    private readonly List<Action> paint = [];
    private readonly Border box = new() { Padding = new(20, 14, 20, 26) };
    private bool beside;

    public SourcePage(Hub hub, Place place) : base(hub, place)
    {
        void Again() => hub.Run(DrawAsync);
        void Paint() { foreach (var p in paint) p(); }
        // Mientras se lee llega música a cada rato: los álbumes de «Lo último que llegó» se ponen al día al terminar.
        void Music() { if (!hub.App.Sources.Busy) Again(); }
        Loaded += (_, _) => { hub.Library.SourcesChanged += Again; hub.Library.Changed += Music; hub.Library.SourcesMoved += Paint; };
        Unloaded += (_, _) => { hub.Library.SourcesChanged -= Again; hub.Library.Changed -= Music; hub.Library.SourcesMoved -= Paint; };
        SizeChanged += (_, e) => { if (e.NewSize.Width >= 860 != beside) { beside = !beside; Again(); } };
    }

    private SourceRow? Source => Hub.Library.Source(Place.Number);

    protected override Task LoadAsync()
    {
        beside = ActualWidth >= 860;
        return DrawAsync();
    }

    private async Task DrawAsync()
    {
        if (Source is not { } s) { Content = Controls.Empty(S, Tx.src_gone, ""); return; }
        var albums = await Hub.Library.Albums(s.Id);
        var latest = albums.OrderByDescending(a => a.AddedAt).Take(beside ? 7 : 8).ToList();
        var focus = FocusPlace.Of(this, out var state);
        paint.Clear();
        var (type, name, kind) = (SourceLook.TypeOf(s.Kind), LibraryData.NameOf(s), SourceLook.TypeOf(s.Kind).Group());
        Say(Tx.songs_n(s.Files));

        var column = new StackPanel();
        if (Crumbs(name, "fuentes", Tx.sources) is { } crumbs) column.Children.Add(crumbs);
        var update = new Border();
        bool? reading = null;
        paint.Add(() =>
        {
            var now = Hub.App.Sources.StateOf(s.Id)?.Running == true;
            if (now == reading || !Hub.App.Sources.Kinds.ContainsKey(s.Kind)) return;
            reading = now;
            update.Child = now ? Controls.Second(S, Icons.Close, Tx.cancel_reading, () => Hub.App.Sources.Cancel(s.Id), small: true) : Controls.Second(S, Icons.Refresh, Tx.update_now, () => SourceLook.Update(Hub, s), small: true);
        });
        var head = Controls.Head(S, Controls.Title(name, S), Controls.Text(type.Name() == kind ? kind : $"{type.Name()} · {kind}", 13, 500, S.Muted, line: 18),
            Controls.Row(8, Controls.Second(S, Icons.Library, Tx.see_in_library, () => SourceLook.InLibrary(Hub, s), small: true), update));
        head.Margin = new(0, 0, 0, 12);
        column.Children.Add(head);
        if (SourceLook.Banner(Hub, S, s) is { } problem) column.Children.Add(problem);
        column.Children.Add(Facts(s, albums.Count, latest));

        var options = new StackPanel { Children = { Options(s), Foot(SourceKind.IsServer(s.Kind) ? Tx.server_note : Tx.options_note) } };
        var remove = Rows.Group(S, Rows.Go(S, Tx.remove_source(name), Tx.remove_source_note, () => Hub.Run(() => SourceLook.RemoveAsync(Hub, s)), Icons.Trash, danger: true));
        remove.Margin = new(0, 14, 0, 0);
        options.Children.Add(remove);
        if (beside && latest.Count > 0) column.Children.Add(new Grid { ColumnSpacing = 40, ColumnDefinitions = { Controls.Star(), new() { Width = new(260) } }, Children = { options, new StackPanel { Children = { Controls.Label(Tx.src_latest, S, 6), Stack(latest) } }.At(column: 1) } });
        else
        {
            column.Children.Add(options);
            if (latest.Count > 0)
            {
                column.Children.Add(Controls.Label(Tx.src_latest, S));
                var tiles = Albums.Make(Hub, asList: false);
                tiles.Show([.. latest.Select(a => Albums.Item(a))]);
                column.Children.Add(tiles);
            }
        }
        box.Child = column;
        if (Content is not ScrollViewer) Content = Scroll(box);
        foreach (var p in paint) p();
        if (focus != null) { UpdateLayout(); FocusPlace.Return(this, focus, state); }
    }

    private Border Facts(SourceRow s, int albums, List<AlbumRow> latest)
    {
        TextBlock Value(string text) { var t = Controls.Text(text, 14.5, 700, S.Ink, TextWrapping.Wrap, 22); return t; }
        var (state, songs) = (Value(""), Value(""));
        var (dot, level) = (new Border { Margin = new(0, 7, 10, 0), VerticalAlignment = VerticalAlignment.Top }, "");
        paint.Add(() =>
        {
            if (Source is not { } now) return;
            var st = SourceLook.Of(Hub, now);
            if (level != st.Level) dot.Child = SourceLook.Dot(S, level = st.Level);
            (state.Text, songs.Text) = (st.Text, Fmt.Number(now.Files));
            state.Foreground = st.Level switch { "bad" => S.Bad, "warn" => S.Warn, _ => S.Ink };
        });
        return Controls.Facts(S, (Tx.ui_col_state, new Grid { ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { dot, state.At(column: 1) } }), (Tx.songs, songs), (Tx.lib_albumes, Value(Fmt.Number(albums))), (Tx.src_last_new, Value(latest.Count > 0 ? Listing.Ago(latest[0].AddedAt) : "–")));
    }

    private Border Options(SourceRow s)
    {
        var (pc, files) = (s.Kind == SourceKind.Local, s.Kind != SourceKind.Tidal && !SourceKind.IsServer(s.Kind));
        var place = Rows.Go(S, pc || s.Kind == SourceKind.Dropbox ? Tx.folder : Tx.location, s.Root, () => Hub.Run(() => MoveAsync(s)));
        ((TextBlock)((StackPanel)((Grid)place.Content).Children[0]).Children[1]).FontFamily = Ambient.Mono;
        return Rows.Group(S,
            Rows.Go(S, Tx.name, LibraryData.NameOf(s), () => Hub.Run(() => RenameAsync(s))),
            !files ? null : Rows.Pick(S, Tx.organize, Tx.organize_note, [(Organize.Tags, Tx.src_organize_tags, Tx.src_organize_tags_note), (Organize.Folders, Tx.src_organize_folders, Tx.src_organize_folders_note)], () => Source?.OrganizeBy ?? s.OrganizeBy,
                v => Hub.Run(async () => { Hub.Snack.Say(Tx.regrouping); await Hub.App.Sources.SetOrganizeAsync(s.Id, v); }), info: Tx.organize_body),
            !files ? null : Rows.Pick(S, Tx.covers, Tx.covers_note, [(CoverFrom.Folder, Tx.src_cover_folder, Tx.src_cover_folder_note), (CoverFrom.Embedded, Tx.src_cover_embedded, Tx.src_cover_embedded_note)], () => Source?.CoverFrom ?? s.CoverFrom,
                v => Hub.Run(() => Hub.App.Sources.SetCoversAsync(s.Id, v)), info: Tx.covers_body),
            !pc ? null : place);
    }

    private static TextBlock Foot(string text) { var t = Controls.Text(text, 13, 500, S.Muted, TextWrapping.Wrap, 19); t.Margin = new(0, 14, 0, 0); return t; }

    private async Task RenameAsync(SourceRow s)
    {
        var (field, input, _) = Rows.LabeledField(Ambient.App, Tx.name, s.Name, LibraryData.NameOf(s));
        field.Children.Add(Controls.Hint(Tx.name_body, Ambient.App));
        if (!await Hub.Dialogs.ShowAsync(new(Tx.rename, field) { Ok = Tx.save })) return;
        await Hub.App.Sources.RenameAsync(s.Id, input.Text.Trim() == s.Name ? "" : input.Text);
        Hub.Snack.Say(Tx.saved);
    }

    private async Task MoveAsync(SourceRow s)
    {
        if (await FolderDialog.PickAsync(Hub, Tx.music_folder, Tx.music_folder_body, s.Root) is not { } path || path == s.Root) return;
        Hub.Snack.Say(await Hub.App.Sources.MoveAsync(s.Id, path) ? Tx.folder_changed : Tx.src_other_folder);
    }

    /// <summary>Los últimos álbumes, uno por fila (<c>.stack</c> y <c>.dir</c>).</summary>
    private StackPanel Stack(List<AlbumRow> albums)
    {
        var list = new StackPanel { Spacing = 4 };
        foreach (var a in albums)
        {
            var cover = new CoverView(S, 36, 4);
            cover.Show(a.ArtPath);
            var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(a.Title, 13.5, 700, S.Ink, line: 18), Controls.Text(a.Artist, 12.5, 500, S.Muted, line: 16) } };
            var b = Rows.Wide(new Btn(new Grid { ColumnSpacing = 10, ColumnDefinitions = { Controls.Auto(), Controls.Star() }, Children = { cover, words.At(column: 1) } }, $"{a.Title}, {a.Artist}", () => Hub.Go("album", a.Id), Role.Row) { MinHeight = Metrics.H(46), Padding = new(8, 4, 8, 4), CornerRadius = new(6) }, S);
            b.ContextRequested += (_, e) => { e.Handled = true; Menus.ShowAt(b, e.TryGetPosition(b, out var p) ? p : null, Hub.Do.AlbumMenu(a)); };
            list.Children.Add(b);
        }
        AutomationProperties.SetName(list, Tx.src_latest);
        return Rove.Attach(list, Orientation.Vertical);
    }
}
