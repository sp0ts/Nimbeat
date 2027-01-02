using Microsoft.Windows.Storage.Pickers;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// Todo lo que se puede hacer en la app (<c>ACT</c> y <c>MENU_DO</c> en la maqueta), implementado una vez. Hay dos clases de acciones:
/// <list type="bullet">
/// <item>las órdenes (<see cref="Command"/>), que no dependen de una canción: las de los menús Archivo, Reproducción, Ver y Ayuda, y los atajos;</item>
/// <item>lo que se hace con canciones: funciones que las reciben. Las usan el menú de clic derecho, la barra de selección y los botones.</item>
/// </list>
/// Las que están en null todavía no existen: no se ven en ninguna parte. Para agregar una, basta con asignarla; ya tiene su lugar en los menús, en las barras y en
/// la lista de atajos.
/// </summary>
internal sealed class Acts
{
    /// <param name="Rule">La regla de una playlist.</param>
    /// <param name="Pins">La copia fijada de cada canción.</param>
    public sealed record PlayRules(CopyPolicy? Rule, IReadOnlyDictionary<long, long> Pins);

    private readonly Hub hub;
    private AppSettings Set => hub.Settings;
    private Playback Player => hub.Player;

    public Acts(Hub hub)
    {
        this.hub = hub;
        bool Sounds() => Player.Current != null;
        Play = new(() => Player.Playing ? Tx.pause : Tx.play, Icons.Play, () => { if (Sounds()) Player.Toggle(); else hub.Places.ShowOver(NowViews.Nothing); }) { Keys = new(VirtualKey.Space), IconNow = () => Player.Playing ? Icons.Pause : Icons.Play };
        Next = new(() => Tx.next, Icons.Next, Player.Next) { Keys = Shortcut.Ctrl(VirtualKey.Right), Enabled = Sounds };
        Previous = new(() => Tx.previous, Icons.Previous, Player.Previous) { Keys = Shortcut.Ctrl(VirtualKey.Left), Enabled = Sounds };
        VolumeUp = new(() => Tx.sc_volup, Icons.Volume, () => BumpVolume(0.05)) { Keys = Shortcut.Ctrl(VirtualKey.Up) };
        VolumeDown = new(() => Tx.sc_voldown, Icons.Volume, () => BumpVolume(-0.05)) { Keys = Shortcut.Ctrl(VirtualKey.Down) };
        Mute = new(() => Tx.mute, Icons.Muted, Player.Mute) { Keys = Shortcut.Ctrl(VirtualKey.M), On = () => Player.Muted };
        OpenFiles = new(() => Tx.st_open, Icons.Folder, () => hub.Run(() => PickAsync(folder: false))) { Keys = Shortcut.Ctrl(VirtualKey.O) };
        OpenFolder = new(() => Tx.open_folder, Icons.Folder, () => hub.Run(() => PickAsync(folder: true)));
        AddSource = new(() => Tx.add_source, Icons.Cloud, () => hub.Run(() => SourceLook.AddAsync(hub))) { Enabled = () => !hub.App.Safe };
        UpdateAll = new(() => Tx.ui_update_all, Icons.Refresh, () => hub.Run(async () => { hub.Snack.Say(Tx.updating_all); await hub.App.Sources.ScanAllAsync(); })) { Enabled = () => !hub.App.Safe && hub.Library.Sources.Count > 0 };
        NewPlaylist = new(() => Tx.new_playlist, Icons.Plus, () => hub.Run(() => NewPlaylistAsync([]))) { Keys = Shortcut.Ctrl(VirtualKey.N) };
        Quit = new(() => Tx.ui_quit, Icons.Close, () => hub.Window.Leave());
        Panel = new(() => Tx.ui_panel, Icons.SidePanel, () => { if (hub.Places.Over != null) hub.Places.ShowOver(NowViews.Queue); else hub.Window.Frame.TogglePanel(); })
            { Keys = Shortcut.Ctrl(VirtualKey.J), On = () => hub.Window.Frame.PanelOpen, Enabled = Sounds };
        StatusBar = new(() => Tx.ui_status, Icons.Text, () => Set.StatusBar.Value = !Set.StatusBar.Value) { On = () => Set.StatusBar.Value };
        Slim = new(() => Tx.ui_slim, Icons.Menu, () => hub.Window.Frame.ToggleSlim()) { Keys = Shortcut.Ctrl(VirtualKey.B), On = () => hub.Window.Frame.Slim };
        Dense = new(() => Tx.ui_dense, Icons.Rows, () => Set.CompactRows.Value = !Set.CompactRows.Value) { On = () => Set.CompactRows.Value };
        Full = new(() => Tx.ui_full, Icons.Expand, () => hub.Places.ShowOver(hub.Places.Over != null ? null : Sounds() ? NowViews.Summary : NowViews.Nothing)) { Keys = Shortcut.Ctrl(VirtualKey.P), On = () => hub.Places.Over != null };
        Shortcuts = new(() => Tx.w_shortcuts, Icons.Keyboard, () => hub.Run(() => hub.Dialogs.ShowAsync(ShortcutsDialog.Make(hub))));
        Find = new(() => Tx.tab_search, Icons.Search, () => hub.Window.Frame.Title.Find()) { Keys = Shortcut.Ctrl(VirtualKey.F) };
        Back = new(() => Tx.back, Icons.Back, () => hub.Places.Back(NowViews.Parent(hub.Places.Over))) { Keys = new(VirtualKey.Left, VirtualKeyModifiers.Menu), Enabled = () => hub.Places.CanBack || hub.Places.Over != null };
        Forward = new(() => Tx.forward, Icons.Chevron, hub.Places.Forward) { Keys = new(VirtualKey.Right, VirtualKeyModifiers.Menu), Enabled = () => hub.Places.CanForward };
        Shuffle = new(() => Player.Music.Shuffled ? Tx.shuffle_on : Tx.shuffle_off, Icons.Shuffle, Player.Music.ToggleShuffle) { Keys = Shortcut.Ctrl(VirtualKey.S), On = () => Player.Music.Shuffled };
        Repeat = new(() => Player.Music.Repeat switch { RepeatMode.All => Tx.repeat_all, RepeatMode.One => Tx.repeat_one, _ => Tx.repeat_off }, Icons.Repeat, Player.Music.CycleRepeat)
            { On = () => Player.Music.Repeat != RepeatMode.Off, IconNow = () => Player.Music.Repeat == RepeatMode.One ? Icons.RepeatOne : Icons.Repeat };
        PlayNext = songs => hub.Run(() => Player.AddAsync(songs, next: true));
        Enqueue = songs => hub.Run(() => Player.AddAsync(songs, next: false));
        OutputChoices = Outputs;
        SelectAll = new(() => Tx.sc_all, Icons.Check, () => hub.List?.All()) { Keys = Shortcut.Ctrl(VirtualKey.A) };
        GoHome = Open("inicio", () => Tx.tab_home, Icons.Home, Shortcut.Ctrl(VirtualKey.Number1));
        GoAlbums = Open("albumes", () => Tx.lib_albumes, Icons.Disc, Shortcut.Ctrl(VirtualKey.Number2));
        GoArtists = Open("artistas", () => Tx.lib_artistas, Icons.User, Shortcut.Ctrl(VirtualKey.Number3));
        GoSongs = Open("canciones", () => Tx.lib_canciones, Icons.Note, Shortcut.Ctrl(VirtualKey.Number4));
        GoSettings = Open(SettingsPage.First, () => Tx.settings, Icons.Gear, Shortcut.Ctrl((VirtualKey)188));
        GoEqualizer = Open("ecualizador", () => Tx.equalizer, Icons.Sliders);
        GoDiagnostics = Open("diagnostico", () => Tx.diagnostics, Icons.Wave);
        GoAbout = Open("ajustes-acerca", () => Tx.settings_about, Icons.Info);
        CheckUpdate = Open("ajustes-acerca", () => Tx.upd_check, Icons.Refresh);
    }

    /// <summary>Una orden que abre una pantalla; null si la pantalla todavía no existe.</summary>
    private Command? Open(string page, Func<string> text, IconData icon, Shortcut? keys = null) => Pages.Has(page) ? new(text, icon, () => hub.Go(page)) { Keys = keys } : null;

    // ------------------------------------------------------------- órdenes

    public Command Play { get; }
    public Command Next { get; }
    public Command Previous { get; }
    public Command Shuffle { get; }
    public Command Repeat { get; }
    public Command VolumeUp { get; }
    public Command VolumeDown { get; }
    public Command Mute { get; }
    public Command OpenFiles { get; }
    public Command OpenFolder { get; }
    public Command AddSource { get; }
    public Command UpdateAll { get; }
    public Command NewPlaylist { get; }
    public Command? Import { get; set; }
    public Command Quit { get; }
    public Command Panel { get; }
    public Command StatusBar { get; }
    public Command Slim { get; }
    public Command Dense { get; }
    /// <summary>Reproduciendo en toda la ventana.</summary>
    public Command Full { get; }
    public Command Shortcuts { get; }
    public Command? Setup { get; set; }
    public Command Find { get; }
    public Command Back { get; }
    public Command Forward { get; }
    public Command SelectAll { get; }
    public Command? GoHome { get; }
    public Command? GoAlbums { get; }
    public Command? GoArtists { get; }
    public Command? GoSongs { get; }
    public Command? GoSettings { get; }
    public Command? GoEqualizer { get; }
    public Command? GoDiagnostics { get; }
    public Command? GoAbout { get; }
    public Command? CheckUpdate { get; }

    /// <summary>Los que tienen atajo. <see cref="MainWindow"/> los registra.</summary>
    public IEnumerable<Command> WithKeys => new Command?[]
    {
        Play, Next, Previous, VolumeUp, VolumeDown, Mute, Shuffle, Repeat, OpenFiles, NewPlaylist, Panel, Slim, Full, Find, Back, Forward, SelectAll, GoHome, GoAlbums, GoArtists, GoSongs, GoSettings,
    }.OfType<Command>().Where(c => c.Keys != null);

    private void BumpVolume(double by)
    {
        if (Player.Music.VolumeStuck) { hub.Snack.Say(Player.Stats?.Dop == true ? Tx.vol_dop(Player.DeviceName) : Tx.vol_knob(Player.DeviceName)); return; }
        Player.Volume = Math.Round(Player.Volume + by, 2);
        hub.Snack.Say($"{Tx.volume}: {Fmt.Percent(Player.Volume)}");
    }

    /// <summary>Suena en otra salida, con Deshacer. Vacío: la que use Windows.</summary>
    public void ChooseOutput(string key)
    {
        var (m, old) = (Player.Music, Set.Output.Value);
        if (key == old) return;
        m.SelectOutput(key);
        hub.Snack.Say(Tx.playing_on(key.Length == 0 ? Tx.automatic : m.NameOf(m.Devices.First(d => d.Key == key))), () => m.SelectOutput(old));
    }

    /// <summary>Dónde suena: la que use Windows, o una de las conectadas.</summary>
    private IReadOnlyList<MenuEntry?> Outputs()
    {
        var m = Player.Music;
        return [new(Tx.automatic, null, () => ChooseOutput("")) { On = m.Follows, Sub = m.Devices.FirstOrDefault(d => d.IsDefault) is { } w ? m.NameOf(w) : "" },
            .. m.Devices.Select(d => new MenuEntry(m.NameOf(d), Sound.IconOf(d), () => ChooseOutput(d.Key)) { On = !m.Follows && m.Here?.Key == d.Key, Sub = Sound.How(hub, d) })];
    }

    private async Task PickAsync(bool folder)
    {
        var (window, start) = (hub.Window.AppWindow.Id, PickerLocationId.MusicLibrary);
        if (folder)
        {
            if (await new FolderPicker(window) { SuggestedStartLocation = start }.PickSingleFolderAsync() is { } one) await Player.OpenAsync([one.Path]);
            return;
        }
        var picker = new FileOpenPicker(window) { SuggestedStartLocation = start };
        foreach (var e in LooseFiles.Types) picker.FileTypeFilter.Add(e);
        var files = await picker.PickMultipleFilesAsync();
        if (files.Count > 0) await Player.OpenAsync([.. files.Select(f => f.Path)]);
    }

    /// <summary>Agrega esas carpetas a la biblioteca: las que se sueltan en la ventana, las elegidas o, si son archivos, las suyas.</summary>
    public async Task AddFoldersAsync(IReadOnlyList<string> paths)
    {
        if (hub.App.Safe) { hub.Snack.Show(Tx.safe_title, Tx.safe_body); return; }
        var folders = await Task.Run(() => paths.Select(p => Directory.Exists(p) ? p : Scan.AudioFiles.IsSong(p) ? Path.GetDirectoryName(p) : null).OfType<string>().Distinct(StringComparer.OrdinalIgnoreCase).ToList());
        if (folders.Count == 0) { hub.Snack.Say(Tx.src_not_folder); return; }
        AddedFolder? last = null;
        try { foreach (var f in folders) last = await hub.App.Sources.AddFolderAsync(f); }
        catch (Scan.SourceTroubleException e) { hub.Snack.Show(Tx.src_no_folder, Tx.error_code(Diagnostics.Log.Error(Diagnostics.Area.Source, "No se pudo agregar una carpeta", e))); return; }
        hub.Snack.Show(last!.Already ? Tx.src_already(last.Name) : Tx.src_added_x(last.Name), "", Pages.Has("fuente") ? (Tx.see, () => hub.Go("fuente", last.Id)) : null);
    }
    public void AddFolders(IReadOnlyList<string> paths) => hub.Run(() => AddFoldersAsync(paths));

    // ------------------------------------------------------------- con canciones

    /// <summary>Reproduce esas canciones desde una. Con <paramref name="shuffle"/>, todas en otro orden.</summary>
    /// <param name="rules">Lo que manda sobre Ajustes al elegir la copia: la regla de una playlist y las copias fijadas en ella.</param>
    public void PlaySongs(IReadOnlyList<SongRow> songs, int start, Origin from, bool shuffle = false, PlayRules? rules = null) => hub.Run(() => Player.PlayAsync(songs, start, from, shuffle, rules?.Rule, rules?.Pins));
    public void PlayAlbum(AlbumRow a, bool shuffle = false) =>
        hub.Run(async () => await Player.PlayAsync(await hub.Library.AlbumSongs(a.Id), 0, new(a.Title, new("album", Navigation.Place.Key(a.Id))), shuffle));

    /// <summary>A continuación, y al final de la cola.</summary>
    public Action<IReadOnlyList<SongRow>>? PlayNext { get; }
    public Action<IReadOnlyList<SongRow>>? Enqueue { get; }
    /// <summary>Abre el diálogo de descarga, y quita lo descargado.</summary>
    public Action<IReadOnlyList<SongRow>>? Download { get; set; }
    public Action<IReadOnlyList<SongRow>>? RemoveDownload { get; set; }
    public Action<SongRow>? ChooseCopy { get; set; }
    /// <summary>Información y copias, de una canción y de un álbum.</summary>
    public Action<SongRow>? Info { get; set; }
    public Action<AlbumRow>? AlbumInfo { get; set; }

    /// <summary>Lo mismo para Me gusta, con Deshacer.</summary>
    public void Like(long track) => hub.Run(async () =>
    {
        var on = hub.Library.Liked.Contains(track);
        await SetLiked(track, !on);
        hub.Snack.Say(on ? Tx.unliked : Tx.liked_done, () => hub.Run(() => SetLiked(track, on)));
    });
    private async Task SetLiked(long track, bool on)
    {
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        await (await hub.App.Library).WriteAsync(s => { if (on) s.Likes.Like(track, now); else s.Likes.Unlike(track); });
    }

    public void GoArtist(SongRow s) => hub.Run(async () =>
    {
        if (await (await hub.App.Library).ReadAsync(x => x.Artists.Main(s.Id)) is { } who) hub.Go("artista", who.Id);
    });
    public void GoArtist(AlbumRow a) => hub.Run(async () =>
    {
        if (await (await hub.App.Library).ReadAsync(x => x.Albums.Artist(a.Id)) is { } who) hub.Go("artista", who.Id);
    });

    // ------------------------------------------------------------- playlists

    /// <summary>Las playlists que aceptan canciones.</summary>
    public IEnumerable<PlaylistCard> OwnLists => hub.Library.Playlists.Where(p => !p.ReadOnly);

    /// <summary>Agrega canciones al final de una playlist, con Deshacer. <paramref name="list"/> 0 es Me gusta.</summary>
    public void AddTo(long list, IReadOnlyList<SongRow> songs) => hub.Run(async () =>
    {
        var db = await hub.App.Library;
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if (list == 0)
        {
            var fresh = songs.Select(s => s.Id).Where(id => !hub.Library.Liked.Contains(id)).Distinct().ToList();   // en Me gusta, cada canción una vez
            await db.WriteAsync(s => { foreach (var id in fresh) s.Likes.Like(id, now++); });
            hub.Snack.Say(Tx.added_to(Tx.liked), () => hub.Run(() => db.WriteAsync(s => { foreach (var id in fresh) s.Likes.Unlike(id); })));
            return;
        }
        var (name, made) = await db.WriteAsync(s =>
        {
            var at = s.Playlists.LastPosition(list);
            s.Playlists.InsertItems(ItemsOf(s, list, songs, at + 1, now));
            s.Playlists.Touch(list, now);
            return (s.Playlists.Get(list)?.Name ?? "", s.Playlists.ItemEntities(list).Where(i => i.Position > at).Select(i => i.Id).ToList());
        });
        hub.Snack.Say(Tx.added_to(name), () => hub.Run(() => db.WriteAsync(s => { foreach (var id in made) s.Playlists.DeleteItem(id); })));
    });

    private static IEnumerable<PlaylistItemEntity> ItemsOf(SqlSession s, long list, IReadOnlyList<SongRow> songs, int from, long now)
    {
        var tracks = s.Tracks.Get(songs.Select(x => x.Id)).ToDictionary(t => t.Id);
        var albums = new Dictionary<long, string>();
        foreach (var x in songs)
        {
            if (!tracks.TryGetValue(x.Id, out var t)) continue;
            if (!albums.TryGetValue(t.AlbumId, out var key)) albums[t.AlbumId] = key = s.Albums.Get(t.AlbumId)?.Key ?? "";
            yield return new(list, from++, t.Title, t.Artist, t.Album, t.DurationMs, t.Isrc, t.MbRecording, MatchKey: t.MatchKey, AlbumKey: key, MatchedBy: "MANO", AddedAt: now, UserAdded: true);
        }
    }

    /// <summary>Crea una playlist, con las canciones que se le den, y va a ella.</summary>
    public async Task NewPlaylistAsync(IReadOnlyList<SongRow> songs)
    {
        var (field, input, complain) = Rows.LabeledField(Ambient.App, Tx.name, Tx.pl_name_hint);
        if (songs.Count > 0) field.Children.Add(Controls.Hint(Tx.pl_new_with(Tx.songs_n(songs.Count)), Ambient.App));
        var made = await hub.Dialogs.ShowAsync(new(Tx.new_playlist, field) { Ok = Tx.create, Accept = () => { if (input.Text.Trim().Length > 0) return true; complain(Tx.needs_name); input.Focus(FocusState.Programmatic); return false; } });
        if (!made) return;
        var (name, now) = (input.Text.Trim(), DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
        var id = await (await hub.App.Library).WriteAsync(s =>
        {
            var list = s.Playlists.Insert(new(name, PlaylistOrigin.Nimbeat, "", now, now));
            s.Playlists.InsertItems(ItemsOf(s, list, songs, 0, now));
            return list;
        });
        hub.Go("playlist", id);
        hub.Snack.Say(Tx.pl_created(name));
    }

    // ------------------------------------------------------------- menús

    private MenuEntry AddToPlaylist(Func<IReadOnlyList<SongRow>> songs) => new(Tx.add_playlist, Icons.Plus) { Children = PlaylistChoices(songs) };

    /// <summary>Las playlists donde se pueden agregar, con «Nueva playlist» primero.</summary>
    public IReadOnlyList<MenuEntry?> PlaylistChoices(Func<IReadOnlyList<SongRow>> songs) =>
    [
        new(Tx.new_playlist, Icons.Plus, () => hub.Run(() => NewPlaylistAsync(songs()))), MenuEntry.Separator,
        new(Tx.liked, null, () => AddTo(0, songs())) { Art = CoverView.Mosaic(Ambient.App, 26, 4, [], Icons.HeartFilled) },
        .. OwnLists.Select(p => new MenuEntry(p.Row.Name, null, () => AddTo(p.Row.Id, songs())) { Art = CoverView.Mosaic(Ambient.App, 26, 4, p.Covers) }),
    ];

    /// <summary>El menú de una canción o de varias elegidas (<c>menu-cancion</c>).</summary>
    /// <param name="play">Lo que hace Reproducir: en una lista, sigue con ella.</param>
    /// <param name="extra">Lo propio de quien lo abre: mover en la cola, quitar de la playlist.</param>
    public IReadOnlyList<MenuEntry?> SongMenu(IReadOnlyList<SongRow> songs, Action play, params IReadOnlyList<MenuEntry?> extra)
    {
        var one = songs.Count == 1 ? songs[0] : null;
        var quality = one == null ? null : Quality.Of(one.Rate, one.Bits, one.Dsd, one.Formats, one.Kbps);
        var here = one is { Available: true, Offline: false };   // está en este PC
        return
        [
            one == null ? MenuEntry.Head(Tx.selected_n(songs.Count)) : MenuEntry.Top(TopOf(one.Title, $"{one.Artist} · {quality?.Label}".TrimEnd(' ', '·'), one.ArtPath)),
            new(Tx.play, Icons.Play, play) { Keys = Tx.key_enter },
            PlayNext is { } next ? new(Tx.play_next, Icons.Next, () => next(songs)) : null,
            Enqueue is { } enqueue ? new(Tx.add_queue, Icons.Queue, () => enqueue(songs)) : null,
            AddToPlaylist(() => songs),
            MenuEntry.Separator, .. extra, MenuEntry.Separator,
            one == null ? null : hub.Library.Liked.Contains(one.Id) ? new(Tx.unlike, Icons.HeartFilled, () => Like(one.Id)) : new(Tx.like, Icons.Heart, () => Like(one.Id)),
            one == null || !Pages.Has("album") ? null : new(Tx.go_album, Icons.Library, () => hub.Go("album", one.AlbumId)),
            one == null || !Pages.Has("artista") ? null : new(Tx.go_artist, Icons.User, () => GoArtist(one)),
            one is { Offline: true } && RemoveDownload is { } remove ? new(Tx.remove_download, Icons.Check, () => remove(songs)) : here ? null : Download is { } download ? new(Tx.download, Icons.Download, () => download(songs)) : null,
            one != null && ChooseCopy is { } choose ? new(Tx.choose_copy, Icons.Copies, () => choose(one)) { Enabled = Listing.Ids(one.Sources).Length > 1 } : null,
            one != null && Info is { } info ? new(Tx.info_copies, Icons.Info, () => info(one)) : null,
        ];
    }

    /// <summary>El menú de un álbum (<c>menu-album</c>). Las canciones se leen solo si hacen falta.</summary>
    public IReadOnlyList<MenuEntry?> AlbumMenu(AlbumRow a)
    {
        void With(Action<IReadOnlyList<SongRow>> act) => hub.Run(async () => act(await hub.Library.AlbumSongs(a.Id)));
        return
        [
            new(Tx.play, Icons.Play, () => PlayAlbum(a)), new(Tx.shuffle, Icons.Shuffle, () => PlayAlbum(a, shuffle: true)),
            PlayNext is { } next ? new(Tx.play_next, Icons.Next, () => With(next)) : null,
            Enqueue is { } enqueue ? new(Tx.add_queue, Icons.Queue, () => With(enqueue)) : null,
            new(Tx.add_playlist, Icons.Plus) { Children = AlbumChoices(With) },
            MenuEntry.Separator,
            Pages.Has("artista") ? new(Tx.go_artist, Icons.User, () => GoArtist(a)) : null,
            Download is { } download && a.InCloud && a.OfflineTracks < a.Tracks ? new(Tx.download_album, Icons.Download, () => With(download)) : null,
            RemoveDownload is { } remove && !a.OnPc && a.OfflineTracks > 0 ? new(Tx.remove_download, Icons.Check, () => With(remove)) : null,
            AlbumInfo is { } info ? new(Tx.info_copies, Icons.Copies, () => info(a)) : null,
        ];
    }

    private IReadOnlyList<MenuEntry?> AlbumChoices(Action<Action<IReadOnlyList<SongRow>>> with) =>
    [
        new(Tx.new_playlist, Icons.Plus, () => with(songs => hub.Run(() => NewPlaylistAsync(songs)))), MenuEntry.Separator,
        new(Tx.liked, null, () => with(songs => AddTo(0, songs))) { Art = CoverView.Mosaic(Ambient.App, 26, 4, [], Icons.HeartFilled) },
        .. OwnLists.Select(p => new MenuEntry(p.Row.Name, null, () => with(songs => AddTo(p.Row.Id, songs))) { Art = CoverView.Mosaic(Ambient.App, 26, 4, p.Covers) }),
    ];

    private static StackPanel TopOf(string title, string sub, string? cover)
    {
        var picture = new CoverView(Ambient.App, 40, 8);
        picture.Show(cover);
        var words = new StackPanel { MaxWidth = 250, VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(title, 13.5, 700, Ambient.App.Ink, line: 20), Controls.Text(sub, 13, 500, Ambient.App.Muted, line: 18) } };
        return new StackPanel { Orientation = Orientation.Horizontal, Spacing = 11, Children = { picture, words } };
    }

    /// <summary>Archivo, Reproducción, Ver y Ayuda.</summary>
    public IReadOnlyList<(string Name, IconData Icon, Func<IReadOnlyList<MenuEntry?>> Entries)> Bar =>
    [
        (Tx.menu_archivo, Icons.Folder, () => [OpenFiles.Entry, OpenFolder.Entry, AddSource.Entry, UpdateAll.Entry, MenuEntry.Separator, NewPlaylist.Entry, Import?.Entry, MenuEntry.Separator, GoSettings?.Entry, Quit.Entry]),
        (Tx.menu_reproduccion, Icons.Play, () =>
        [
            Play.Entry, Next.Entry, Previous.Entry, MenuEntry.Separator, Shuffle.Entry, Repeat.Entry, MenuEntry.Separator, VolumeUp.Entry, VolumeDown.Entry, Mute.Entry, MenuEntry.Separator,
            new(Tx.output, Sound.IconOf(Player.Music.Here)) { Children = OutputChoices() }, GoEqualizer?.Entry,
        ]),
        (Tx.menu_ver, Icons.SidePanel, () =>
        [
            Panel.Entry, StatusBar.Entry, Slim.Entry, Dense.Entry, MenuEntry.Separator, Full.Entry, MenuEntry.Separator,
            new(Tx.theme, Icons.Palette) { Children = Choices(Set.Theme, (ThemeMode.System, Tx.c_theme_system), (ThemeMode.Light, Tx.c_theme_light), (ThemeMode.Dark, Tx.c_theme_dark)) },
            new(Tx.language, Icons.Globe) { Children = Choices(Set.Language, ("system", Tx.language_system), ("es", "Español"), ("en", "English")) },
        ]),
        (Tx.menu_ayuda, Icons.Info, () => [Shortcuts.Entry, Setup?.Entry, GoDiagnostics?.Entry, MenuEntry.Separator, CheckUpdate?.Entry, GoAbout?.Entry]),
    ];

    /// <summary>Las salidas, para el menú Reproducción.</summary>
    public Func<IReadOnlyList<MenuEntry?>> OutputChoices { get; }

    public static IReadOnlyList<MenuEntry?> Choices<T>(Setting<T> setting, params ReadOnlySpan<(T Value, string Text)> all)
    {
        var made = new List<MenuEntry?>();
        foreach (var (value, text) in all) made.Add(new(text, null, () => setting.Value = value) { On = EqualityComparer<T>.Default.Equals(setting.Value, value) });
        return made;
    }
}
