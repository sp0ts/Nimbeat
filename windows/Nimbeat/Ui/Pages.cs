using Microsoft.UI.Xaml;
using Nimbeat.Data;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Un estado de una pantalla que también se captura: algo elegido, un menú abierto, filas cómodas.</summary>
/// <param name="Show">Lo deja a la vista. La pantalla ya está abierta y con sus datos.</param>
/// <param name="Undo">Deja todo como estaba, si no basta con cerrar menús y diálogos.</param>
internal sealed record PageState(string Name, Func<Hub, Page, Task> Show, Action<Hub>? Undo = null);

/// <summary>Una pantalla registrada.</summary>
/// <param name="Name">El nombre que tiene en la maqueta.</param>
/// <param name="Sample">Qué lugar abrir en el recorrido, si necesita un id.</param>
internal sealed record PageEntry(string Name, Func<Hub, Place, Page> New, Func<Hub, Task<Place>>? Sample = null, params PageState[] States);

/// <summary>
/// Las pantallas de la app. <b>Agregar una es su clase y una línea aquí</b>: con eso se puede ir a ella (<see cref="Hub.Go(string, string, string, string, Action)"/>), aparece en el menú
/// lateral, en los menús y en los enlaces que ya la nombraban, responde a su atajo, y entra al recorrido automático con sus estados.
/// </summary>
internal static class Pages
{
    private static readonly PageEntry[] All =
    [
        new("albumes", (h, p) => new AlbumsPage(h, p), null,
            new("albumes-lista", (h, _) => Look(h, () => h.Settings.Views.Value = h.Settings.Views.Value.With("albumes", "list")), h => h.Settings.Views.Value = h.Settings.Views.Value.With("albumes", "grid")),
            new("seleccion-albumes", (_, p) => { ((AlbumsPage)p).Tiles?.Choose(0, 1, 2); return Task.CompletedTask; }, h => h.Picked?.Clear()),
            new("menu-album", (_, p) => { ((AlbumsPage)p).Tiles?.ShowMenu(1); return Task.CompletedTask; }),
            new("filtrar", (_, p) => { ((AlbumsPage)p).OpenFilters(); return Task.CompletedTask; }),
            new("nada-coincide", (h, _) => Look(h, () => Filter.Set(new(h.Library.Sources[^1].Id, "dsd"))), _ => Filter.Set(new()))),
        new("canciones", (h, p) => new SongsPage(h, p), null,
            new("canciones-comoda", (h, _) => Look(h, () => h.Settings.CompactRows.Value = false), h => h.Settings.CompactRows.Value = true),
            new("seleccion", (_, p) => { ((SongsPage)p).Table?.Choose(1, 2, 3, 5); return Task.CompletedTask; }, h => h.Picked?.Clear()),
            new("menu-cancion", (_, p) => { ((SongsPage)p).Table?.ShowMenu(4); return Task.CompletedTask; }, h => h.Picked?.Clear()),
            new("columnas", (_, p) => { ((SongsPage)p).Table?.OpenColumns(); return Task.CompletedTask; }),
            new("ordenar-canciones", (_, p) => { ((SongsPage)p).OpenSort(); return Task.CompletedTask; }),
            new("canciones-final", (_, p) => { ((SongsPage)p).Table?.Focus(((SongsPage)p).Table!.Songs.Count - 1, FocusState.Keyboard); return Task.CompletedTask; })),
        new("album", (h, p) => new AlbumPage(h, p), h => AlbumNamed(h, "Canción Animal"),
            new("album-discos", async (h, _) => { h.Places.Go(await AlbumNamed(h, "Atlas de sonidos")); await h.Window.Frame.Page!.Ready; }),
            new("album-abajo", async (h, _) => { h.Places.Go(await AlbumNamed(h, "Random Access Memories")); var p = (AlbumPage)h.Window.Frame.Page!; await p.Ready; p.ScrollTo(400); })),
        new("playlist", (h, p) => new PlaylistPage(h, p), async h => new("playlist", Place.Key((await (await h.App.Library).ReadAsync(s => s.Playlists.Rows())).First(p => p.Origin == PlaylistOrigin.Nimbeat).Id)),
            new PageState("fijar-copia", async (h, p) => { ((PlaylistPage)p).OpenPin(); await Task.Delay(400); })),
        new("me-gusta", (h, p) => new PlaylistPage(h, p)),
        new("fuentes", (h, p) => new SourcesPage(h, p), null,
            new("fuentes-leyendo", (h, _) => TourLibrary.Reading(h), TourLibrary.StopReading),
            new("menu-fuente", (h, _) => { Menus.ShowAt(h.Window.Frame.Page!, new(200, 300), SourceLook.Menu(h, h.Library.Sources[0])); return Task.CompletedTask; }),
            new("conectar-carpeta", async (h, _) => { h.Do.AddSource.Do(); await Task.Delay(900); })),
        new("fuente", (h, p) => new SourcePage(h, p), h => Task.FromResult(new Place("fuente", Place.Key(h.Library.Sources.First(s => s.Kind == SourceKind.Local).Id))),
            new("fuente-nas", async (h, _) => { h.Go("fuente", h.Library.Sources.First(s => s.Kind == SourceKind.Smb).Id); await h.Window.Frame.Page!.Ready; }),
            new("quitar-fuente", async (h, _) => { h.Run(() => SourceLook.RemoveAsync(h, h.Library.Sources.First(s => s.Kind == SourceKind.Local))); await Task.Delay(300); })),
        new("salidas", (h, p) => new OutputsPage(h, p), null, TourSound.Outputs),
        new("salida", (h, p) => new OutputPage(h, p), h => Task.FromResult(new Place("salida", SampleEngine.Dac)), TourSound.Output),
        new("ecualizador", (h, p) => new EqualizerPage(h, p), null, TourSound.Equalizer),
        new("autoeq", (h, p) => new AutoEqPage(h, p), null, TourSound.Headphones),
        new("ajustes-reproduccion", (h, p) => new PlaybackSettingsPage(h, p), null, new PageState("elegir-opcion", (h, p) => { TourSound.Press(p, $"ReplayGain: {Tx.c_rg_off}"); return Task.Delay(300); })),
        new("ajustes-apariencia", (h, p) => new LookSettingsPage(h, p)),
        new("ajustes-avanzado", (h, p) => new AdvancedSettingsPage(h, p)),
        new("diagnostico", (h, p) => new DiagnosticsPage(h, p)),
    ];
    private static readonly Dictionary<string, PageEntry> ByName = All.ToDictionary(p => p.Name);

    public static IReadOnlyList<PageEntry> Registered => All;
    public static bool Has(string name) => ByName.ContainsKey(name);
    public static Page Create(Hub hub, Place place) => ByName[place.Page].New(hub, place);
    /// <summary>La primera que se ve al abrir: Inicio, cuando exista.</summary>
    public static string First => Has("inicio") ? "inicio" : "albumes";

    private static async Task Look(Hub h, Action change)
    {
        change();
        await Task.Delay(50);
        await h.Window.Frame.Page!.Ready;
    }

    private static async Task<Place> AlbumNamed(Hub h, string title)
    {
        var all = await h.Library.Albums(0);
        return new("album", Place.Key((all.Find(a => a.Title == title) ?? all[0]).Id));
    }
}
