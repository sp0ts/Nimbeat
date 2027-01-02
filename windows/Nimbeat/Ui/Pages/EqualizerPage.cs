using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.Windows.Storage.Pickers;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// El ecualizador de una salida (<c>PAGES.ecualizador</c>): la curva, los presets, las bandas del paramétrico, la preamplificación, y traerlo o llevarlo en un archivo. Su id es la clave de la
/// salida; vacío, la de ahora. Cada cambio suena en el acto y se guarda solo.
/// </summary>
internal sealed partial class EqualizerPage : SettingsPage
{
    private readonly string key;
    private readonly MusicPlayer music;
    private readonly EqCurve curve;
    private readonly BandTable table;

    public EqualizerPage(Hub hub, Place place) : base(hub, place, "salidas")
    {
        music = hub.Player.Music;
        key = place.Id.Length > 0 ? place.Id : music.Here?.Key ?? "";
        curve = new EqCurve((i, b) => Set(Eq.WithBand(Now, i, b)));
        table = new BandTable(hub, () => Now, Set);
        var device = music.Devices.FirstOrDefault(d => d.Key == key);
        var name = hub.Settings.OutputNames.Value.Get(key, device?.Name ?? hub.Settings.KnownDacs.Value.Get(key, Tx.automatic));

        var on = Controls.Switch(S, Tx.equalizer, Now.On, x => Set(Now with { On = x }));
        var kinds = Follow(() => $"{Now.Preset.Kind}", () => Controls.Segment(S, Tx.eq_kind, [("G5", Tx.eq_n(5)), ("G10", Tx.eq_n(10)), ("G15", Tx.eq_n(15)), ("Parametric", Tx.eq_para)], Now.Preset.Kind.ToString(),
            v => Set(Eq.WithKind(Now, v switch { "G5" => EqKind.G5, "G15" => EqKind.G15, "Parametric" => EqKind.Parametric, _ => EqKind.G10 }, music.AllPresets))));
        kinds.Margin = new(0, 0, 0, 14);

        // La curva y, al lado o debajo, los presets.
        var (hint, state) = (Controls.Text(Tx.eq_drag, 12.5, 500, S.Muted, TextWrapping.Wrap, 18), Controls.Text("", 12.5, 500, S.Muted, TextWrapping.Wrap, 18));
        state.TextAlignment = TextAlignment.Right;
        var foot = new Grid { ColumnSpacing = 14, Margin = new(-26, 8, 0, 0), ColumnDefinitions = { Controls.Star(), Controls.Star() }, Children = { hint, state.At(column: 1) } };
        var card = Controls.Card(S, new StackPanel { Children = { curve, foot } }, new(46, 22, 26, 14));
        var presets = Follow(() => $"{string.Join('|', music.AllPresets.Select(p => p.Name))}||{Eq.SavedOf(Now, music.AllPresets)?.Name}|{presetsWide}", Presets);
        var main = new Grid { ColumnSpacing = 20, ColumnDefinitions = { Controls.Star(), new() { Width = new(190) } }, RowDefinitions = { Controls.AutoRow(), Controls.AutoRow() }, Children = { card, presets.At(column: 1) } };
        main.SizeChanged += (_, e) =>
        {
            var wide = e.NewSize.Width < 560;
            if (wide == presetsWide) return;
            presetsWide = wide;
            (main.ColumnDefinitions[1].Width, main.ColumnSpacing) = (new(wide ? 0 : 190), wide ? 0 : 20);
            presets.At(wide ? 1 : 0, wide ? 0 : 1);
            presets.Margin = new(0, wide ? 14 : 0, 0, 0);
            presets.Look();
        };

        var show = new Live(hub, () => $"{Now.On}|{Now.Base}|{Eq.Write(Now).GetHashCode()}|{hub.Player.Stats?.Dop}", () =>
        {
            // No dibuja nada propio: lleva lo de ahora a la curva, al interruptor y a la tabla.
            var (eq, said) = (Now, Sound.EqName(hub, Now));
            curve.Show(eq, said);
            table.Show(eq.Preset);
            on.On = eq.On;
            state.Text = !eq.On ? Tx.eq_state_off : eq.Preset.Flat ? Tx.eq_state_flat : Tx.eq_state_on;
            return null;
        });

        Show(Tx.equalizer, Tx.eq_sub(name), on, ("salidas", Tx.settings_sound), kinds,
            Follow(() => $"{Now.Active}|{Here && hub.Player.Stats?.Dop == true}|{Clipped}", () => Here && hub.Player.Stats?.Dop == true && Now.Active ? Warn(Tx.eq_not_applied, Tx.eq_not_applied_body) : Clipped > 0 ? Warn(Tx.eq_clip, Tx.eq_clipped(Clipped)) : null),
            main, show, table,
            Preamp(),
            Group("",
                Rows.Go(S, Tx.eq_autoeq, Tx.eq_autoeq_note, () => hub.Go("autoeq", key), Icons.Search),
                Rows.Go(S, Tx.eq_import, Tx.eq_import_note, () => hub.Run(ImportAsync), Icons.Download),
                Rows.Go(S, Tx.eq_export, Tx.eq_export_note, () => hub.Run(ExportAsync), Icons.External),
                How()));
    }

    private bool presetsWide;
    private bool Here => music.Here?.Key == key;
    private EqSettings Now => music.EqOf(key);
    private void Set(EqSettings eq) => music.SetEq(key, eq);
    /// <summary>Muestras de esta canción que pasaron de 0 dB con lo que suena.</summary>
    private long Clipped => Here && Now.Active ? Hub.Player.Stats?.Clips ?? 0 : 0;

    private static Border Warn(string title, string text) { var b = Controls.Banner(S, "warn", Icons.Info, title, text); b.Margin = new(0, 0, 0, 12); return b; }

    private Btn How()
    {
        Btn b = null!;
        b = Rows.Go(S, Tx.eq_how, Tx.eq_how_note, () => Floating.Info(b, Tx.eq_how_body), Icons.Info);
        return b;
    }

    // ------------------------------------------------------------- presets

    private Grid Presets()
    {
        var chosen = Eq.SavedOf(Now, music.AllPresets)?.Name;
        Panel list = presetsWide ? new Grid { ColumnDefinitions = { Controls.Star(), Controls.Star(), Controls.Star() } } : new StackPanel { Spacing = 1 };
        foreach (var (i, p) in music.AllPresets.Index())
        {
            var (on, own) = (p.Name == chosen, i >= Eq.BuiltIn.Count);
            var words = Controls.Text(Eq.Label(p.Name), 13.5, on ? 700 : 500, S.Ink);
            words.VerticalAlignment = VerticalAlignment.Center;
            var row = new Grid { ColumnSpacing = 8, Padding = new(10, 0, 10, 0), ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { words } };
            if (on) row.Children.Add(new Glyph(Icons.Check, S.Ink, 14).At(column: 1));
            var b = Rows.Wide(new Btn(row, Eq.Label(p.Name), () => Set(Eq.Use(Now, p)), Role.Radio) { On = on, Height = Metrics.H(32) }, S);
            b.Fill(Ambient.None, S.Chip, on: S.Press);
            b.ContextRequested += (_, e) => { e.Handled = true; Menus.ShowAt(b, e.TryGetPosition(b, out var at) ? at : null, PresetMenu(p, own)); };
            if (list is Grid g)
            {
                if (i % 3 == 0) g.RowDefinitions.Add(Controls.AutoRow());
                b.At(i / 3, i % 3);
            }
            list.Children.Add(b);
        }
        AutomationProperties.SetName(list, Tx.eq_presets);
        Rove.Attach(list, presetsWide ? Orientation.Horizontal : Orientation.Vertical);
        var save = Controls.Second(S, Icons.Plus, Tx.eq_save, () => Hub.Run(SaveAsync), small: true);
        (save.HorizontalAlignment, save.Margin) = (presetsWide ? HorizontalAlignment.Left : HorizontalAlignment.Stretch, new(0, 10, 0, 0));
        // El botón queda abajo, a la altura del final de la curva.
        return new Grid { RowDefinitions = { Controls.AutoRow(), new(), Controls.AutoRow() }, Children = { Controls.Label(Tx.eq_presets, S, 0, 6), list.At(row: 1), save.At(row: 2) } };
    }

    private IReadOnlyList<MenuEntry?> PresetMenu(EqPreset p, bool own) =>
    [
        new(Tx.apply, Icons.Check, () => Set(Eq.Use(Now, p))),
        own ? new(Tx.rename, Icons.Edit, () => Hub.Run(() => RenameAsync(p))) : null,
        own ? new(Tx.delete, Icons.Trash, () => Hub.Snack.Say(Tx.deleted, music.DeletePreset(p.Name))) { Danger = true } : null,
    ];

    /// <summary>Pide un nombre. Null si se arrepintió.</summary>
    private async Task<string?> AskNameAsync(string title, string value, string hint, Func<string, string?> wrong)
    {
        var (field, input, complain) = Rows.LabeledField(S, Tx.name, Tx.eq_preset_hint, value);
        input.MaxLength = 60;
        if (hint.Length > 0) field.Children.Add(Controls.Hint(hint, S));
        var ok = await Hub.Dialogs.ShowAsync(new(title, field) { Ok = Tx.save, Accept = () =>
        {
            var name = input.Text.Trim();
            if ((name.Length == 0 ? Tx.needs_name : wrong(name)) is not { } why) return true;
            complain(why);
            input.Focus(FocusState.Programmatic);
            return false;
        } });
        return ok ? input.Text.Trim() : null;
    }
    // El nombre de uno incluido no se puede tomar, tampoco en el idioma de ahora: no se sabría cuál es cuál.
    private static bool Included(string name) => Eq.BuiltIn.Any(p => p.Name == name || Eq.Label(p.Name) == name);

    private async Task SaveAsync()
    {
        var now = Now;
        var mine = music.Presets.Any(p => p.Name == now.Base) ? now.Base : "";
        if (await AskNameAsync(Tx.eq_save, mine, Tx.eq_save_replace, n => Included(n) ? Tx.eq_name_taken : null) is not { } name) return;
        var preset = now.Preset with { Name = name };
        music.SavePreset(preset);
        Set(new(now.On, preset, name));
        Hub.Snack.Say(Tx.eq_saved(name));
    }

    private async Task RenameAsync(EqPreset p)
    {
        if (await AskNameAsync(Tx.rename, p.Name, "", n => n != p.Name && (Included(n) || music.Presets.Any(x => x.Name == n)) ? Tx.eq_name_taken : null) is { } name && music.RenamePreset(p.Name, name)) Hub.Snack.Say(Tx.saved);
    }

    // ------------------------------------------------------------- preamplificación

    private StackPanel Preamp()
    {
        var bar = Controls.Bar(S, Tx.eq_preamp, 6);
        (bar.Minimum, bar.StepFrequency, bar.SmallChange, bar.LargeChange) = (-20, .1, .5, 3);
        var (number, updating) = (Controls.Text("", 13, 600, S.Ink), false);
        var back = Controls.Icon(S, Icons.Undo, Tx.eq_back_auto, () => Set(Now with { Preset = Now.Preset with { AutoPreamp = true, Preamp = 0 } }), 28, 14);
        bar.ValueChanged += (_, _) => { if (!updating) Set(Now with { Preset = Now.Preset with { AutoPreamp = false, Preamp = Math.Round(bar.Value, 1) } }); };
        var row = Rows.Row(S, Tx.eq_preamp, "-", Sound.Dial(number, bar, back));
        var sub = (TextBlock)((StackPanel)row.Children[0]).Children[1];
        var clips = Controls.Banner(S, "warn", Icons.Info, Tx.eq_clip, Tx.eq_clip_body);
        clips.Margin = new(14, 0, 14, 12);
        var follow = new Live(Hub, () => $"{Now.Preset.AutoPreamp}|{Now.Preset.PreampDb}|{Eq.Write(Now).GetHashCode()}", () =>
        {
            var p = Now.Preset;
            updating = true;
            bar.Value = p.PreampDb;
            updating = false;
            number.Text = Fmt.Db(p.PreampDb);
            AutomationProperties.SetItemStatus(bar, number.Text);
            sub.Text = p.AutoPreamp ? Tx.eq_preamp_auto : Tx.eq_preamp_manual(Fmt.Db(Eq.AutoPreamp(p.Bands)));
            back.IsEnabled = !p.AutoPreamp;
            clips.Visibility = !p.AutoPreamp && Eq.Top(p.Bands) + p.Preamp > .05 ? Visibility.Visible : Visibility.Collapsed;
            return null;
        });
        var box = Group("", new StackPanel { Children = { row, clips, follow } })!;
        box.Margin = new(0, 14, 0, 0);
        return box;
    }

    // ------------------------------------------------------------- archivos

    private async Task ImportAsync()
    {
        var picker = new FileOpenPicker(Hub.Window.AppWindow.Id) { SuggestedStartLocation = PickerLocationId.Downloads, FileTypeFilter = { ".txt", ".cfg" } };
        if (await picker.PickSingleFileAsync() is { } file) await ImportAsync(file.Path);
    }

    /// <summary>Un archivo de AutoEQ o de Equalizer APO pasa a ser un preset, y se usa.</summary>
    public async Task ImportAsync(string path)
    {
        var file = System.IO.Path.GetFileName(path);
        var name = System.IO.Path.GetFileNameWithoutExtension(path);
        foreach (var end in new[] { " ParametricEQ", " GraphicEQ" }) if (name.EndsWith(end, StringComparison.OrdinalIgnoreCase)) name = name[..^end.Length];
        if (name.Trim().Length == 0 || Included(name)) name = Tx.eq_imported;
        // Un archivo de ecualizador pesa unos KB: algo más grande es otra cosa.
        var text = new FileInfo(path).Length < 1 << 20 ? await File.ReadAllTextAsync(path) : "";
        if (Eq.Parse(text, name.Trim(), Tx.eq_file_x(file)) is not { } preset) { Hub.Snack.Say(Tx.eq_no_filters(file)); return; }
        music.SavePreset(preset);
        Set(Eq.Use(Now, preset));
        Hub.Snack.Say(Tx.eq_saved(preset.Name));
    }

    private async Task ExportAsync()
    {
        var name = Sound.EqName(Hub, Now);
        var picker = new FileSavePicker(Hub.Window.AppWindow.Id) { SuggestedStartLocation = PickerLocationId.DocumentsLibrary, SuggestedFileName = string.Join('_', name.Split(System.IO.Path.GetInvalidFileNameChars())), DefaultFileExtension = ".txt" };
        picker.FileTypeChoices.Add("Equalizer APO", [".txt"]);
        if (await picker.PickSaveFileAsync() is not { } file) return;
        try { await File.WriteAllTextAsync(file.Path, Eq.Export(Now.Preset)); Hub.Snack.Say(Tx.eq_exported(System.IO.Path.GetFileName(file.Path))); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Hub.Snack.Show(Tx.eq_save_failed(Log.Error(Area.App, "No se pudo exportar el ecualizador", e)), stays: true); }
    }
}

/// <summary>Las bandas del paramétrico (<c>.ptable</c>): tipo, frecuencia, ganancia y Q, escritos a mano. Sigue a la curva mientras se arrastra, salvo el campo que se está escribiendo.</summary>
internal sealed partial class BandTable : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly Hub hub;
    private readonly Func<EqSettings> now;
    private readonly Action<EqSettings> set;
    private readonly List<(TextBox Box, Func<EqBand, double> Of)> fields = [];
    private string drawn = "";

    public BandTable(Hub hub, Func<EqSettings> now, Action<EqSettings> set)
    {
        (this.hub, this.now, this.set) = (hub, now, set);
        IsTabStop = false;
    }

    public void Show(EqPreset p)
    {
        if (p.Kind != EqKind.Parametric) { (Content, drawn) = (null, ""); fields.Clear(); return; }
        var shape = string.Join(',', p.Bands.Select(b => b.Type));
        if (shape != drawn) { drawn = shape; Draw(p); }
        foreach (var (i, (box, of)) in fields.Index()) if (box.FocusState == FocusState.Unfocused) box.Text = Write(of(p.Bands[i / 3]));
    }

    private static string Write(double v) => Fmt.Decimal(v, 2).Replace(Tx.English ? "," : ".", "");   // sin separar los miles: se escribe encima

    private static ColumnDefinition[] Widths() => [Controls.Star(1.7), Controls.Star(), Controls.Star(), Controls.Star(.8), new() { Width = new(28) }];

    private void Draw(EqPreset p)
    {
        fields.Clear();
        var list = new StackPanel { Margin = new(0, 14, 0, 0) };
        Grid Line(double height) { var g = new Grid { ColumnSpacing = 8, MinHeight = Metrics.H(height) }; foreach (var w in Widths()) g.ColumnDefinitions.Add(w); return g; }
        var head = Line(26);
        foreach (var (i, text) in new[] { Tx.eq_type, Tx.eq_freq, Tx.eq_gain, Tx.eq_q }.Index()) { var t = Controls.Text(text, 12.5, 700, S.Muted); t.VerticalAlignment = VerticalAlignment.Center; head.Children.Add(t.At(column: i)); }
        list.Children.Add(head);
        foreach (var (i, b) in p.Bands.Index())
        {
            var row = Line(40);
            Btn type = null!;
            type = Controls.Pick(S, $"{Tx.eq_type}, {Tx.band_x(i + 1, Fmt.Hz(b.Freq))}", EqWords.TypeName(b.Type), _ => Menus.Show(type, [.. Enum.GetValues<FilterType>().Select(t => new MenuEntry(EqWords.TypeName(t), null, () => Change(i, x => x with { Type = t, Gain = (x with { Type = t }).HasGain ? x.Gain : 0 })) { On = t == b.Type })]));
            (type.HorizontalAlignment, type.HorizontalContentAlignment, type.MaxWidth) = (HorizontalAlignment.Stretch, HorizontalAlignment.Stretch, double.PositiveInfinity);
            row.Children.Add(type);
            row.Children.Add(Field(i, b, Tx.eq_freq, "Hz", x => x.Freq, (x, v) => x with { Freq = Math.Clamp(v, 20, 20000) }).At(column: 1));
            var gain = Field(i, b, Tx.eq_gain, "dB", x => x.Gain, (x, v) => x with { Gain = Math.Clamp(v, -15, 15) });
            if (b.HasGain) row.Children.Add(gain.At(column: 2));
            else
            {
                var none = Controls.Text("–", 13.5, 500, S.Muted);
                (none.HorizontalAlignment, none.VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Center);
                Controls.Tip(none, Tx.eq_no_gain);
                AutomationProperties.SetName(none, Tx.eq_no_gain);
                row.Children.Add(none.At(column: 2));
            }
            row.Children.Add(Field(i, b, Tx.eq_q, "", x => x.Q, (x, v) => x with { Q = Math.Clamp(v, .1, 100) }).At(column: 3));
            row.Children.Add(Controls.Icon(S, Icons.Close, Tx.eq_remove_band(i + 1), () => Remove(i), 28, 15).At(column: 4));
            list.Children.Add(row);
        }
        if (p.Bands.Count < Eq.MostBands)
        {
            var add = Controls.Second(S, Icons.Plus, Tx.eq_add_band, () => { var e = now(); set(e with { Preset = e.Preset with { Bands = [.. e.Preset.Bands, new(FilterType.Peak, 1000, 0, 1)] } }); }, small: true);
            (add.HorizontalAlignment, add.Margin) = (HorizontalAlignment.Left, new(0, 10, 0, 4));
            list.Children.Add(add);
        }
        AutomationProperties.SetName(list, Tx.eq_bands);
        var (focus, state) = (FocusPlace.Of(this, out var was), was);
        Content = list;
        if (focus != null) { UpdateLayout(); FocusPlace.Return(this, focus, state); }
    }

    private void Change(int i, Func<EqBand, EqBand> change) { var e = now(); if (i < e.Preset.Bands.Count) set(Eq.WithBand(e, i, change(e.Preset.Bands[i]))); }

    private void Remove(int i)
    {
        var before = now();
        set(before with { Preset = before.Preset with { Bands = [.. before.Preset.Bands.Where((_, n) => n != i)] } });
        hub.Snack.Say(Tx.eq_band_removed, () => set(before));
    }

    private Border Field(int i, EqBand b, string what, string unit, Func<EqBand, double> of, Func<EqBand, double, EqBand> put)
    {
        var input = Rows.Input(S, $"{what}, {Tx.band_x(i + 1, Fmt.Hz(b.Freq))}", value: Write(of(b)));
        void Take()
        {
            var text = input.Text.Trim().Replace('−', '-').Replace(',', '.');
            if (double.TryParse(text, System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var v) && now().Preset.Bands.ElementAtOrDefault(i) is { } old && put(old, v) != old) Change(i, x => put(x, v));
            if (now().Preset.Bands.ElementAtOrDefault(i) is { } kept) input.Text = Write(of(kept));
        }
        input.LostFocus += (_, _) => Take();
        input.KeyDown += (_, e) => { if (e.Key == VirtualKey.Enter) { e.Handled = true; Take(); input.SelectAll(); } };
        fields.Add((input, of));
        var end = Controls.Text(unit, 12, 500, S.Muted);
        end.Margin = new(0, 0, 5, 0);
        return Rows.Field(S, input, end: unit.Length > 0 ? end : null, height: 30);
    }
}
