using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// El sonido en el recorrido automático (<see cref="Tour"/>): los estados de sus pantallas, y comprobar que cada control cambie de verdad lo que informa el motor, con los equipos
/// simulados de la muestra.
/// </summary>
internal static class TourSound
{
    private static void Restore(Hub h) { h.Places.ShowOver(null); h.Player.RestoreSample(); }

    private static async Task Settled(Hub h) { await Task.Delay(300); if (h.Window.Frame.Page is { } p) await p.Ready; }
    private static async Task Play(Hub h, string output) { h.Player.Music.SelectOutput(output); await Settled(h); }
    private static async Task Dsd(Hub h)
    {
        await h.Player.PlayAsync([.. (await h.Library.Songs(SourceKind.OwnSources)).Where(s => s.Dsd).Take(3)], 0, Origin.Library);
        await Task.Delay(400);
    }
    private static Task Over(Hub h, string view) { h.Places.ShowOver(view); return Settled(h); }
    private static void UseEq(Hub h, Func<EqSettings, EqSettings> change) { var m = h.Player.Music; m.SetEq(SampleEngine.Dac, change(m.EqOf(SampleEngine.Dac))); }
    private static EqPreset Parametric => new("FiiO FH3 (AutoEQ)", EqKind.Parametric, [new(FilterType.LowShelf, 60, 3.2, .7), new(FilterType.Peak, 250, -1.6, 1.1), new(FilterType.Peak, 3200, 3.4, 1.8), new(FilterType.Peak, 6800, -2.8, 3.2), new(FilterType.HighShelf, 11000, 1.4, .7), new(FilterType.HighPass, 24, 0, .7)]);

    // ------------------------------------------------------------- estados para las capturas

    public static readonly PageState[] States =
    [
        new("ruta-compartida", async (h, _) => { await Play(h, "spk"); await Over(h, NowViews.Path); }, Restore),
        new("ruta-bluetooth", async (h, _) => { await Play(h, "xm5"); await Over(h, NowViews.Path); }, Restore),
        new("ruta-dsd", async (h, _) => { await Dsd(h); await Over(h, NowViews.Path); }, Restore),
        new("ruta-procesada", async (h, _) => { UseEq(h, e => e with { On = true }); h.Settings.ReplayGain.Value = ReplayGainMode.Track; h.Player.Volume = .72; await Over(h, NowViews.Path); }, Restore),
        new("ruta-niveles", async (h, _) => { await Over(h, NowViews.Path); var list = Find<PathList>(Find<PlayingView>(h.Root)!)!; list.Explain(); await Task.Delay(100); ((Fitted)list.Content).Scroller.ChangeView(null, 9999, null, true); }, Restore),
        new("calidad-cola", async (h, _) => { await Over(h, NowViews.Queue); h.Run(() => CopyDialogs.QueueAsync(h)); await Task.Delay(400); }, Restore),
        new("calidad-cola-orden", async (h, _) =>
        {
            h.Player.Music.SetQueuePolicy(new(CopyMode.Order, [.. h.Library.Sources.Select(s => s.Id).Reverse()]));
            await Over(h, NowViews.Queue);
            h.Run(() => CopyDialogs.QueueAsync(h));
            await Task.Delay(400);
            if (Popups(h).Select(Find<Fitted>).OfType<Fitted>().FirstOrDefault() is { } f) f.Scroller.ChangeView(null, 9999, null, true);
        }, Restore),
        new("menu-cola", async (h, _) => { await Over(h, NowViews.Queue); Find<QueueList>(Find<PlayingView>(h.Root)!)!.ShowMenu(); }, Restore),
        new("sonido-procesado", async (h, _) => { UseEq(h, e => e with { On = true }); await Settled(h); h.Window.Frame.OpenSound(); await Task.Delay(300); }, Restore),
        new("sonido-bluetooth", async (h, _) => { await Play(h, "xm5"); h.Window.Frame.OpenSound(); await Task.Delay(300); }, Restore),
    ];

    public static readonly PageState[] Outputs =
    [
        new("salidas-plegadas", (h, _) => { h.Settings.FoldedOutputs.Value = new(["Usb", "Speakers"]); return Settled(h); }, Restore),
        new("salidas-abajo", (_, p) => { Down(p); return Task.Delay(100); }),
    ];

    public static readonly PageState[] Output =
    [
        new("dac-abajo", (_, p) => { Down(p); return Task.Delay(100); }),
        new("salida-bluetooth", async (h, _) => { await Play(h, "xm5"); h.Go("salida", "xm5"); await Settled(h); }, Restore),
        new("salida-altavoces", async (h, _) => { h.Go("salida", "spk"); await Settled(h); }, Restore),
        new("salida-guardada", async (h, _) => { h.Go("salida", SampleEngine.OldDac); await Settled(h); }, Restore),
        new("salida-volumen-propio", async (h, _) =>
        {
            h.Player.Sample!.OwnVolume = true;
            await Play(h, "spk");
            await Play(h, SampleEngine.Dac);
            h.Player.Volume = .6;
            h.Player.Music.ForgetFacts();
            h.Window.Frame.Reopen();
            await Settled(h);
        }, Restore),
        new("salida-compartida", async (h, _) => { h.Player.Music.EditProfile(SampleEngine.Dac, x => x with { Mode = OutputChoice.Shared }); await Settled(h); }, Restore),
        new("nombre-salida", (h, p) => { Press(p, $"{Tx.rename}. FiiO Q11"); return Task.Delay(400); }),
        new("ayuda-dac", (h, p) => { Press(p, $"{Tx.what_mean}. {Tx.what_mean_note}"); return Task.Delay(400); }),
        new("olvidar-salida", async (h, _) => { h.Go("salida", SampleEngine.OldDac); await Settled(h); Press(h.Window.Frame.Page!, $"{Tx.forget}. {Tx.forget_note}"); await Task.Delay(400); }, Restore),
    ];

    public static readonly PageState[] Equalizer =
    [
        new("ecualizador-encendido", (h, _) => { UseEq(h, e => e with { On = true }); return Settled(h); }, Restore),
        new("ecualizador-15", (h, _) => { UseEq(h, e => Eq.WithKind(Eq.Use(e, Eq.BuiltIn[4]), EqKind.G15, h.Player.Music.AllPresets)); return Settled(h); }, Restore),
        new("ecualizador-parametrico", (h, _) => { UseEq(h, e => Eq.Use(e, Parametric)); return Settled(h); }, Restore),
        new("ecualizador-satura", async (h, p) => { h.Player.Sample!.Clips = 412; UseEq(h, e => e with { On = true, Preset = e.Preset with { AutoPreamp = false, Preamp = 2 } }); await Settled(h); Down(p); await Task.Delay(100); }, Restore),
        new("ecualizador-dsd", async (h, _) => { UseEq(h, e => e with { On = true }); await Dsd(h); await Settled(h); }, Restore),
        new("guardar-preset", (_, p) => { Press(p, Tx.eq_save); return Task.Delay(400); }),
    ];

    public static readonly PageState[] Headphones =
    [
        new("autoeq-buscar", async (_, p) => { Find<TextBox>(p)!.Text = "senn"; await Task.Delay(700); }),
        new("autoeq-nada", async (_, p) => { Find<TextBox>(p)!.Text = "xyz"; await Task.Delay(700); }),
    ];

    // ------------------------------------------------------------- comprobar

    public static readonly (string, Func<Hub, Task>)[] Checks =
    [
        ("los controles de una salida cambian lo que suena", OutputControls), ("el ecualizador cambia lo que suena", EqualizerControls), ("hacerlo bit-perfect, y deshacerlo", BitPerfect),
        ("la cola se ordena y elige su copia", QueueControls), ("los ajustes que se ven cambian la app", SettingControls),
    ];

    private static async Task OutputControls(Hub h)
    {
        await Tour.ShowAsync(h, "salida");
        var (page, music) = (h.Window.Frame.Page!, h.Player.Music);
        async Task Do(string press, Func<bool> then) { Press(page, press); await Until(h, $"«{press}»", then); }
        await Do(Tx.shared, () => h.Player.Path?.Title == Tx.level_mixed && h.Player.Stats?.Output?.Kind == "shared");
        await Do(Tx.exclusive, () => h.Player.Path?.Level == PathLevel.Good && h.Player.Stats?.Output?.Kind == "exclusive");
        // El primero de la página es el volumen; el segundo, el balance.
        var bars = All<Slider>(page);
        bars[0].Value = 40;
        await Until(h, "bajar el volumen", () => h.Player.Volume == .4 && Has(h, Touch.Volume));
        bars[0].Value = 100;
        await Until(h, "el volumen al 100 %", () => !Has(h, Touch.Volume));
        All<Slider>(page)[1].Value = 20;
        await Until(h, "el balance", () => Has(h, Touch.Balance) && music.Effects.Balance == .4);
        await Do(Tx.centerit, () => !Has(h, Touch.Balance));
        await Do(Tx.vol_only_dac, () => music.VolumeStuck);
        await Do(Tx.automatic, () => !music.VolumeStuck);
        await Dsd(h);
        await Until(h, "un DSD va por DoP", () => h.Player.Stats?.Dop == true);
        await Do(Tx.to_pcm, () => h.Player.Path?.Title == Tx.level_dsd_pcm);
        await Do("DoP", () => h.Player.Stats?.Dop == true);
        await Do(Tx.software, () => h.Player.Stats?.Dop == false);
        h.Do.ChooseOutput("jack");
        await Until(h, "sonar en otra salida", () => music.Here?.Key == "jack" && h.Player.Stats?.Output?.DeviceId == "jack");
        Press(h, Tx.undo);
        await Until(h, "Deshacer vuelve a la de antes", () => music.Here?.Key == SampleEngine.Dac);
    }

    private static async Task EqualizerControls(Hub h)
    {
        await Tour.ShowAsync(h, "ecualizador");
        var (page, music) = (h.Window.Frame.Page!, h.Player.Music);
        EqSettings Now() => music.EqOf(SampleEngine.Dac);
        async Task Do(string press, Func<bool> then) { Press(page, press); await Until(h, $"«{press}»", then); }
        await Do(Tx.equalizer, () => Now().On && Has(h, Touch.Equalizer));
        var (curve, gain) = (Find<EqCurve>(page)!, Now().Preset.Bands[0].Gain);
        curve.Key(0, VirtualKey.Up);
        await Until(h, "subir un punto", () => Math.Abs(Now().Preset.Bands[0].Gain - gain - .5) < .01 && Sound.EqName(h, Now()) == Tx.eq_custom);
        curve.Drag(3, new(0, 20));
        await Until(h, "arrastrar un punto", () => Now().Preset.Bands[3].Gain > 10);
        await Do(Tx.eq_flat, () => Now().Preset.Flat && !Has(h, Touch.Equalizer));
        await Do(Tx.eq_n(5), () => Now().Preset.Bands.Count == 5 && curve.Points.Count == 5);
        await Do(Tx.eq_bass, () => Now().Preset.Bands.Count == 5 && Has(h, Touch.Equalizer));
        await Do(Tx.eq_para, () => Now().Preset.Kind == EqKind.Parametric && Find<BandTable>(page) is { } t && All<TextBox>(t).Count == 30);   // de las 10 bandas del preset
        await Do(Tx.eq_add_band, () => Now().Preset.Bands.Count == 11 && curve.Points.Count == 11);
        await Do(Tx.eq_remove_band(11), () => Now().Preset.Bands.Count == 10);
        Press(h, Tx.undo);
        await Until(h, "Deshacer devuelve la banda", () => Now().Preset.Bands.Count == 11);
        All<Slider>(page)[0].Value = -10;
        await Until(h, "la preamplificación a mano", () => Now().Preset is { AutoPreamp: false, Preamp: -10 });
        await Do(Tx.eq_back_auto, () => Now().Preset.AutoPreamp);
        // Un archivo que se exporta y se vuelve a traer.
        var file = System.IO.Path.Combine(h.App.Paths.Root, "Prueba ParametricEQ.txt");
        await File.WriteAllTextAsync(file, Eq.Export(Parametric));
        await ((EqualizerPage)page).ImportAsync(file);
        File.Delete(file);
        await Until(h, "importar un archivo", () => Now().Base == "Prueba" && Now().Preset.Bands.Count == 6 && music.Presets.Any(p => p.Name == "Prueba"));
        h.Go("autoeq");
        await h.Window.Frame.Page!.Ready;
        Find<TextBox>(h.Window.Frame.Page!)!.Text = "hd 600";
        await Until(h, "buscar en AutoEQ", () => TryFind(h.Window.Frame.Page!, "Sennheiser HD 600, oratory1990") != null);
        Press(h.Window.Frame.Page!, "Sennheiser HD 600, oratory1990");
        await Until(h, "aplicar una corrección de AutoEQ", () => h.Places.Here.Page == "ecualizador" && Now() is { On: true, Base: "Sennheiser HD 600 (AutoEQ)" });
    }

    private static async Task BitPerfect(Hub h)
    {
        var music = h.Player.Music;
        h.Settings.ReplayGain.Value = ReplayGainMode.Auto;
        UseEq(h, e => e with { On = true });
        music.EditProfile(SampleEngine.Dac, p => p with { Crossfeed = 2, Mode = OutputChoice.Shared });
        await Until(h, "encender todo", () => Has(h, Touch.Equalizer) && Has(h, Touch.Crossfeed) && Has(h, Touch.ReplayGain) && h.Player.Path?.Title == Tx.level_mixed);
        await Over(h, NowViews.Path);
        Press(Find<PlayingView>(h.Root)!, Tx.bp_title);
        await Until(h, "dejar de tocar la señal", () => h.Player.Path?.Level == PathLevel.Good && h.Player.Stats?.Heard?.Touches == Touch.None);
        Press(h, Tx.undo);
        await Until(h, "deshacerlo", () => Has(h, Touch.Equalizer) && Has(h, Touch.Crossfeed) && Has(h, Touch.ReplayGain) && h.Player.Path?.Title == Tx.level_mixed);
        h.Places.ShowOver(null);
    }

    private static async Task QueueControls(Hub h)
    {
        await Over(h, NowViews.Queue);
        var (queue, music) = (Find<PlayingView>(h.Root) is { } v ? Find<QueueList>(v)! : throw new InvalidOperationException("No se abrió Reproduciendo"), h.Player.Music);
        var (first, second) = (music.Upcoming[0], music.Upcoming[1]);
        queue.Move(0, 1);
        await Until(h, "mover una canción", () => music.Upcoming[0] == second && music.Upcoming[1] == first && queue.UpToDate);
        queue.Remove(second);
        await Until(h, "quitar una canción", () => music.Upcoming[0] == first && queue.UpToDate);
        Press(h, Tx.undo);
        await Until(h, "Deshacer la devuelve", () => music.Upcoming[0] == second && queue.UpToDate);
        h.Run(() => CopyDialogs.QueueAsync(h));
        await Task.Delay(500);
        Press(h, Tx.cr_save);
        Press(h, Tx.apply);
        await Until(h, "la calidad de la cola", () => music.QueuePolicy.Mode == CopyMode.SaveData && TryFind(queue, Tx.cr_queue_x(char.ToLowerInvariant(Tx.cr_save[0]) + Tx.cr_save[1..])) != null);
        Press(queue, Tx.queue_clear);
        await Until(h, "vaciar la cola", () => music.Upcoming.Count == 0);
        Press(h, Tx.undo);
        await Until(h, "Deshacer la llena de nuevo", () => music.Upcoming.Count > 5);
        h.Places.ShowOver(null);
    }

    private static async Task SettingControls(Hub h)
    {
        var (set, dark) = (h.Settings, Ambient.Dark);
        await Tour.ShowAsync(h, "ajustes-apariencia");
        foreach (var (name, want) in new[] { (Tx.c_theme_dark, true), (Tx.c_theme_light, false) })
        {
            Press(h.Window.Frame.Page!, name);
            await Until(h, "el tema " + name, () => Ambient.Dark == want);
        }
        set.Theme.Value = ThemeMode.System;
        Press(h.Window.Frame.Page!, Tx.ui_dense);
        await Until(h, "las filas compactas", () => !set.CompactRows.Value);
        await h.Window.Frame.Page!.Ready;
        Press(h.Window.Frame.Page!, Tx.ui_dense);
        await Tour.ShowAsync(h, "ajustes-reproduccion");
        Press(h.Window.Frame.Page!, Tx.pb_clip);
        await Until(h, "evitar la saturación", () => !set.PreventClipping.Value);
        Press(h.Window.Frame.Page!, Tx.pb_clip);
        h.Window.UseTheme(dark);
    }

    // ------------------------------------------------------------- buscar en la pantalla

    private static bool Has(Hub h, Touch t) => h.Player.Stats?.Heard?.Touches.HasFlag(t) == true;

    private static async Task Until(Hub h, string what, Func<bool> done)
    {
        for (var i = 0; i < 60; i++) { if (done()) return; await Task.Delay(50); }
        throw new InvalidOperationException($"No hizo nada: {what}. {h.Player.Path?.Title} · {h.Player.Stats?.Heard} · {h.Player.Stats?.Output?.Kind} · {h.Player.Error}");
    }

    /// <summary>En el panel de Sonido, la barra del volumen se ve entera, también en la ventana más chica.</summary>
    public static void VolumeInSight(Hub h)
    {
        var panel = Popups(h).OfType<FlyoutPresenter>().FirstOrDefault() ?? throw new InvalidOperationException("El panel de Sonido no se abrió");
        var bar = Find<Slider>(panel) ?? throw new InvalidOperationException("El panel de Sonido no tiene volumen");
        var at = bar.TransformToVisual(panel).TransformBounds(new(0, 0, bar.ActualWidth, bar.ActualHeight));
        if (at.Top < 0 || at.Bottom > panel.ActualHeight) throw new InvalidOperationException($"El volumen quedó en {at}, fuera del panel de {panel.ActualHeight:0}");
    }

    private static void Down(Page p) => p.ScrollTo(9999);

    /// <summary>Toca un botón por el nombre que dice el lector de pantalla.</summary>
    public static void Press(DependencyObject root, string name)
    {
        if (TryFind(root, name) is not { } b) throw new InvalidOperationException($"No hay ningún botón «{name}»");
        b.Press();
    }
    /// <summary>En toda la ventana: primero en lo que flota.</summary>
    private static void Press(Hub h, string name)
    {
        if (Popups(h).Append(h.Root).Select(x => TryFind(x, name)).FirstOrDefault(b => b != null) is not { } b) throw new InvalidOperationException($"No hay ningún botón «{name}»");
        b.Press();
    }
    private static Btn? TryFind(DependencyObject root, string name) => All<Btn>(root).Find(b => AutomationProperties.GetName(b) == name && b.IsEnabled);
    private static IEnumerable<DependencyObject> Popups(Hub h) => VisualTreeHelper.GetOpenPopupsForXamlRoot(h.Root.XamlRoot).Select(p => (DependencyObject)p.Child);

    public static T? Find<T>(DependencyObject e) where T : class => All<T>(e).FirstOrDefault();
    private static List<T> All<T>(DependencyObject root) where T : class
    {
        var found = new List<T>();
        void Walk(DependencyObject e)
        {
            if (e is T t) found.Add(t);
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(e); i++) Walk(VisualTreeHelper.GetChild(e, i));
        }
        Walk(root);
        return found;
    }
}
