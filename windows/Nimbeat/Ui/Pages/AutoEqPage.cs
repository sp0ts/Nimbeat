using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Buscar unos audífonos en AutoEQ (<c>PAGES.autoeq</c>): se escribe el modelo y, al elegir uno, su corrección queda como preset de la salida y se vuelve al ecualizador. Su id es la clave de
/// la salida; vacío, la de ahora.
/// </summary>
internal sealed partial class AutoEqPage : SettingsPage
{
    private readonly string key;
    private readonly MusicPlayer music;
    private readonly Border results = new() { Margin = new(0, 10, 0, 0) };
    private readonly TextBox input;
    private CancellationTokenSource? search;
    private string loading = "";
    private IReadOnlyList<AutoEq.Entry> found = [];

    public AutoEqPage(Hub hub, Place place) : base(hub, place, "salidas")
    {
        music = hub.Player.Music;
        key = place.Id.Length > 0 ? place.Id : music.Here?.Key ?? "";
        (var box, input) = Rows.Search(S, Tx.autoeq_hint, Recall("q", ""), Look);
        input.Tag = "buscar";
        box.MaxWidth = 380;
        box.HorizontalAlignment = HorizontalAlignment.Stretch;
        Show("AutoEQ", Tx.autoeq_sub, null, ("ecualizador", Tx.equalizer), new Grid { ColumnDefinitions = { new() { MaxWidth = 380 } }, Children = { box } }, results, Foot(Tx.autoeq_foot));
        Unloaded += (_, _) => search?.Cancel();
        Loaded += (_, _) => { if (input.Text.Length == 0) input.Focus(FocusState.Programmatic); };
    }

    protected override async Task LoadAsync() => await FindAsync(input.Text, TimeSpan.Zero);

    private void Look(string query) { Remember("q", query); Hub.Run(() => FindAsync(query, TimeSpan.FromMilliseconds(250))); }

    /// <summary>Busca lo escrito, cuando se deja de escribir un momento. Lo anterior sigue a la vista mientras tanto.</summary>
    public async Task FindAsync(string query, TimeSpan wait)
    {
        search?.Cancel();
        var mine = search = new();
        if (query.Trim().Length < 2) { found = []; results.Child = Controls.Hint(Tx.autoeq_start, S); return; }
        try
        {
            if (wait > TimeSpan.Zero) await Task.Delay(wait, mine.Token);
            if (found.Count == 0) results.Child = Controls.SkeletonRows(S, 10);
            var all = await Hub.Player.AutoEq.SearchAsync(query, stop: mine.Token);
            if (mine.IsCancellationRequested) return;
            found = all;
            Draw(query);
        }
        catch (OperationCanceledException) when (mine.IsCancellationRequested) { }
        catch (Exception e)
        {
            found = [];
            results.Child = Controls.Banner(S, "bad", Icons.Cloud, Tx.autoeq_down, $"{Tx.check_connection} {Tx.error_code(Log.Error(Area.Network, "No se pudo buscar en AutoEQ", e))}", Controls.Link(S, Tx.retry, () => Hub.Run(() => FindAsync(input.Text, TimeSpan.Zero))));
        }
    }

    private void Draw(string query)
    {
        if (found.Count == 0) { results.Child = Controls.Empty(S, Tx.search_none(query.Trim()), Tx.autoeq_none); return; }
        var used = music.EqOf(key).Base;
        results.Child = ColumnList.Make("AutoEQ", [new("", new(20)), new(Tx.autoeq_model, new(1.4, GridUnitType.Star), Min: 120), new(Tx.autoeq_who, new(1, GridUnitType.Star), Min: 80), new("", new(90), Right: true)], [.. found.Select(e =>
        {
            var state = NameOf(e) == used ? (UIElement)Controls.Tag(S, Tx.in_use, "ok") : ColumnList.Cell(loading == e.Path ? Tx.loading : Tx.apply);
            return new ListRow($"{e.Name}, {e.Source}", new Glyph(Icons.Phones, S.Ink, 16), ColumnList.Cell(e.Name, main: true), ColumnList.Cell(e.Source), state) { Open = () => Hub.Run(() => UseAsync(e)) };
        })]);
    }

    private static string NameOf(AutoEq.Entry e) => $"{e.Name} (AutoEQ)";

    /// <summary>Baja la corrección, la guarda como preset y la usa.</summary>
    private async Task UseAsync(AutoEq.Entry e)
    {
        if (loading.Length > 0) return;
        loading = e.Path;
        Draw(input.Text);
        try
        {
            var preset = await Hub.Player.AutoEq.LoadAsync(e) with { Name = NameOf(e) };
            music.SavePreset(preset);
            music.SetEq(key, Eq.Use(music.EqOf(key), preset));
            Hub.Snack.Say(Tx.eq_applied(e.Name));
            if (ReferenceEquals(Hub.Places.Here, Place)) Hub.Places.Finish(new("ecualizador", Place.Id));
        }
        catch (Exception x) when (x is HttpRequestException or IOException or InvalidDataException or TaskCanceledException)
        {
            Hub.Snack.Show(Tx.eq_fix_failed(e.Name), $"{(x is HttpRequestException { StatusCode: null } or TaskCanceledException ? Tx.check_connection : x.Message)} {Tx.error_code(Log.Error(Area.Network, "No se pudo bajar una corrección de AutoEQ", x))}");
        }
        finally { loading = ""; if (found.Count > 0) Draw(input.Text); }
    }
}
