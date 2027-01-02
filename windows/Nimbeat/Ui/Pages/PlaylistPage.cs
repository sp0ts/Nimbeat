using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Una playlist o Me gusta (<c>PAGES.playlist</c>), con sus canciones: se reproducen, se ordenan arrastrando, se quitan y se reciben desde otras listas. Editarla, las que faltan, la calidad y
/// la regla de copias llegan en el paso P10.
/// </summary>
internal sealed partial class PlaylistPage : Page
{
    private readonly bool liked;
    private readonly StackPanel column = new();
    private ScrollViewer? scroll;
    private SongTable? table;
    private FrameworkElement? empty;
    private IReadOnlyList<PlaylistItemRow> items = [];   // las que están en la biblioteca, en el orden de la tabla
    private PlaylistEntity? entity;
    private IDisposable? watch;
    private readonly TaskCompletionSource first = new();

    public PlaylistPage(Hub hub, Place place) : base(hub, place)
    {
        liked = place.Page == "me-gusta";
        Unloaded += (_, _) => watch?.Dispose();
    }

    protected override async Task LoadAsync()
    {
        var db = await Hub.App.Library;
        watch = db.Watch(s => liked ? (null, null, [], s.Likes.Songs(0)) : (s.Playlists.Rows().Find(p => p.Id == Place.Number), s.Playlists.Get(Place.Number), s.Playlists.Items(Place.Number), s.Playlists.Songs(Place.Number)), x =>
        {
            try { entity = x.Item2; Show(x.Item1, x.Item3, x.Item4); first.TrySetResult(); }
            catch (Exception e) { first.TrySetException(e); throw; }
        });
        await first.Task;
    }

    private void Show(PlaylistRow? list, List<PlaylistItemRow> all, List<SongRow> rows)
    {
        if (!liked && list == null) { Content = Controls.Empty(S, Tx.playlist_gone, ""); return; }
        var found = rows.ToDictionary(r => r.Id);
        items = [.. all.Where(i => i.TrackId is { } t && found.ContainsKey(t))];
        IReadOnlyList<SongRow> songs = liked ? rows : [.. items.Select(i => found[i.TrackId!.Value])];
        var (name, ms) = (liked ? Tx.liked : list!.Name, songs.Sum(s => s.DurationMs));
        var own = liked || !PlaylistOrigin.ReadOnly(list!.Origin);
        Origin From() => new(name, new(Place.Page, Place.Id));
        Say(Tx.songs_n(songs.Count));

        var facts = Controls.Text(string.Join(" · ", new[] { list?.Description ?? "", Tx.songs_n(songs.Count), Listing.Minutes(ms), own ? "" : Tx.pl_readonly }.Where(t => t.Length > 0)), 13.5, 500, S.Muted, TextWrapping.Wrap, 20);
        var covers = songs.Select(s => s.ArtPath).OfType<string>().Distinct().Take(4).ToList();
        var picture = CoverView.Mosaic(S, 148, 6, liked ? [] : covers, liked ? Icons.HeartFilled : null);
        var play = Controls.Solid(S, Icons.Play, Tx.play, () => Hub.Do.PlaySongs(table!.Songs, 0, From(), rules: Rules()));
        var mix = Controls.Second(S, Icons.Shuffle, Tx.shuffle, () => Hub.Do.PlaySongs(table!.Songs, 0, From(), shuffle: true, rules: Rules()));
        play.IsEnabled = mix.IsEnabled = songs.Count > 0;
        var hero = Hero.Make(S, null, name, facts, picture, [play, mix, .. !liked && own ? new UIElement[] { AlbumPage.More(by => Menus.Show(by, Menu(list!)), name) } : []]);

        if (table == null)
        {
            table = Keep("canciones", new SongTable(Hub, new(TableKind.List, From) { Move = liked || !own ? null : Move, Remove = liked || !own ? null : Remove, RemoveText = Tx.pl_remove_from, Rules = Rules, Own = liked || !own ? null : Pin }));
            var header = table.Header(Ambient.None, lines: false);
            column.Children.Add(hero);
            column.Children.Add(header);
            column.Children.Add(table);
            scroll = Scroll(column);
            Content = table.Sticky(scroll, header);
        }
        else column.Children[0] = hero;
        table.Show(songs);
        if (empty != null) column.Children.Remove(empty);
        empty = null;
        column.Children[1].Visibility = songs.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        if (songs.Count == 0) column.Children.Add(empty = Controls.Empty(S, liked ? Tx.liked_none : Tx.pl_empty, liked ? Tx.liked_none_body : Tx.pl_empty_body));
    }

    /// <summary>La regla de copias de esta playlist y las fijadas en ella (D-147).</summary>
    private Acts.PlayRules? Rules()
    {
        if (entity == null) return null;
        var pins = new Dictionary<long, long>();
        foreach (var i in items) if (i is { TrackId: { } t, PinInstance: { } copy }) pins[t] = copy;
        return new(CopyPolicy.Parse(entity.CopyRule, entity.CopyOrder), pins);
    }

    private MenuEntry? Pin(int at) => new(Tx.pl_pick_copy, Icons.Lock, () => Hub.Run(() => CopyDialogs.PinAsync(Hub, items[at], table!.Songs[at], Rules()?.Rule ?? new()))) { Enabled = Listing.Ids(table!.Songs[at].Sources).Length > 1 };

    /// <summary>Abre «Qué copia suena aquí» de la primera que está en varias fuentes: para las capturas.</summary>
    public void OpenPin() { for (var i = 0; i < items.Count; i++) if (Pin(i) is { Enabled: true } e) { e.Do!(); return; } }

    private IReadOnlyList<MenuEntry?> Menu(PlaylistRow p) =>
    [
        new(Tx.play, Icons.Play, () => Hub.Do.PlaySongs(table!.Songs, 0, new(p.Name, new("playlist", Place.Id)), rules: Rules())) { Enabled = table!.Songs.Count > 0 },
        Hub.Do.Enqueue is { } enqueue ? new(Tx.add_queue, Icons.Queue, () => enqueue(table!.Songs)) : null,
        new(Tx.add_playlist, Icons.Plus) { Children = Hub.Do.PlaylistChoices(() => table!.Songs) },
        MenuEntry.Separator, new(Tx.pl_delete, Icons.Trash, () => Hub.Run(() => DeleteAsync(p))) { Danger = true },
    ];

    // ------------------------------------------------------------- cambios, todos con Deshacer

    private void Move(int from, int to) => Hub.Run(async () =>
    {
        var order = items.Select(i => i.Id).ToList();
        var moved = order[from];
        order.RemoveAt(from);
        order.Insert(to, moved);
        await ReorderAsync(order, Tx.pl_moved);
    });

    // Las que faltan en la biblioteca no se ven aquí: quedan en su sitio, y las demás se reparten los otros lugares.
    private async Task ReorderAsync(List<long> order, string message)
    {
        var (db, list) = (await Hub.App.Library, Place.Number);
        var old = await db.WriteAsync(s =>
        {
            var all = s.Playlists.ItemEntities(list);
            var (shown, next) = (order.ToHashSet(), 0);
            var byId = all.ToDictionary(i => i.Id);
            s.Playlists.UpdateItems(all.Select((i, at) => (shown.Contains(i.Id) ? byId[order[next++]] : i) with { Position = at }));
            return all;
        });
        Hub.Snack.Say(message, () => Hub.Run(() => db.WriteAsync(s => s.Playlists.UpdateItems(old))));
    }

    private void Remove(int at) => Hub.Run(async () =>
    {
        var (db, item) = (await Hub.App.Library, items[at]);
        var gone = await db.WriteAsync(s => { var e = s.Playlists.Item(item.Id); s.Playlists.DeleteItem(item.Id); return e; });
        Hub.Snack.Say(Tx.pl_removed_song(item.Title), gone == null ? null : () => Hub.Run(() => db.WriteAsync(s => s.Playlists.InsertItems([gone]))));
    });

    private async Task DeleteAsync(PlaylistRow p)
    {
        var body = Controls.Text(Tx.pl_delete_body, 13.5, 500, S.Muted, TextWrapping.Wrap, 20);
        if (!await Hub.Dialogs.ShowAsync(new(Tx.pl_delete_ask(p.Name), body) { Ok = Tx.delete, Danger = true })) return;
        watch?.Dispose();
        var db = await Hub.App.Library;
        var (list, kept) = await db.WriteAsync(s => { var x = (s.Playlists.Get(p.Id)!, s.Playlists.ItemEntities(p.Id)); s.Playlists.Delete(p.Id); return x; });
        Hub.Go(Pages.Has("playlists") ? "playlists" : Pages.First);
        Hub.Places.Drop(x => x.Page is "playlist" or "playlist-editar" or "revisar-coincidencias" or "actualizar-enlace" && x.Id == Place.Id);
        Hub.Snack.Say(Tx.pl_deleted(p.Name), () => Hub.Run(() => db.WriteAsync(s => { s.Playlists.Insert(list); s.Playlists.InsertItems(kept); })));
    }
}
