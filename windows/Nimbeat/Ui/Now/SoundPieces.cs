using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Las partes del sonido que usan el panel, las páginas de salidas y la ruta: el volumen, el balance, el crossfeed, «Hacerlo bit-perfect» y lo que se hace con una salida.</summary>
internal static class Sound
{
    /// <summary>El ícono de una salida, según su tipo.</summary>
    public static IconData IconOf(OutputDevice? d) => IconOf(d?.Kind ?? OutputKind.Speakers);
    public static IconData IconOf(OutputKind k) => k switch { OutputKind.Usb => Icons.Usb, OutputKind.Bluetooth => Icons.Bluetooth, OutputKind.Wired => Icons.Phones, _ => Icons.Speaker };

    /// <summary>Si suena (o sonaría) en exclusivo. En la de ahora, lo que de verdad pasó.</summary>
    public static bool Exclusive(Hub hub, string key, OutputKind kind)
    {
        var (music, mode) = (hub.Player.Music, hub.Player.Music.ProfileOf(key).Mode);
        return kind != OutputKind.Bluetooth && (mode == OutputChoice.Exclusive || mode == OutputChoice.Auto && (music.Here?.Key == key ? music.Exclusive : kind == OutputKind.Usb));
    }

    /// <summary>«DAC USB · Exclusivo», «Bluetooth · con pérdida».</summary>
    public static string How(Hub hub, OutputDevice d) => $"{d.KindName} · {(d.Kind == OutputKind.Bluetooth ? Tx.lossy_lc : Exclusive(hub, d.Key, d.Kind) ? Tx.exclusive : Tx.shared)}";

    public static string EqSummary(Hub hub, string key) { var e = hub.Player.Music.EqOf(key); return $"{(e.On ? Tx.on : Tx.off)} · {EqName(hub, e)}"; }
    public static string EqName(Hub hub, EqSettings e) => Eq.NameOf(e, hub.Player.Music.AllPresets);

    // ------------------------------------------------------------- hacerlo bit-perfect, y el volumen que no se puede bajar

    /// <summary>El botón que deja de tocar la señal, y qué cambia. Null si no hay nada que hacer.</summary>
    public static StackPanel? BitPerfect(Hub hub, Scheme s, bool wide = false)
    {
        if (hub.Player.Music.ToBitPerfect is not { } plan || plan.Changes.Count == 0 && !plan.LowVolume) return null;
        var box = new StackPanel { Margin = new(0, 6, 0, 2) };
        TextBlock Note(string text) { var t = Controls.Text(text, 12.5, 500, s.Muted, TextWrapping.Wrap, 17); t.Margin = new(0, box.Children.Count > 0 ? 8 : 0, 0, 0); return t; }
        if (plan.Changes.Count > 0)
        {
            var b = Controls.Solid(s, Icons.Check, Tx.bp_title, () => hub.Snack.Say(Tx.bp_done, hub.Player.Music.MakeBitPerfect()));
            b.HorizontalAlignment = wide ? HorizontalAlignment.Stretch : HorizontalAlignment.Left;
            box.Children.Add(b);
            box.Children.Add(Note(Tx.bp_this(string.Join(", ", plan.Changes))));
        }
        if (plan.LowVolume) box.Children.Add(Note(Tx.bp_volume));
        return box;
    }
    public static string BitPerfectKey(Hub hub) => hub.Player.Music.ToBitPerfect is { } p ? string.Join(',', p.Changes) + p.LowVolume : "";

    /// <summary>La canción está en pausa porque sonaría al máximo (D-340): las dos salidas. Null si no es el caso.</summary>
    public static Border? Loud(Hub hub, Scheme s)
    {
        var music = hub.Player.Music;
        if (music.LoudAsk is not { } softer) return null;
        var b = Controls.Banner(s, "warn", Icons.Info, Tx.vol_loud_title, music.Problem ?? "");
        var row = Controls.Row(8, Controls.Solid(s, null, softer == VolumeChoice.Auto ? Tx.vol_loud_auto : Tx.vol_loud_soft, music.PlaySofter, small: true), Controls.Second(s, null, Tx.vol_loud_yes, music.PlayLoud, small: true));
        row.Margin = new(0, 8, 0, 4);
        row.HorizontalAlignment = HorizontalAlignment.Left;
        ((StackPanel)((Grid)b.Child).Children[1]).Children.Add(row);
        return b;
    }

    // ------------------------------------------------------------- volumen y balance: se siguen solos

    /// <summary>La barra de volumen de una salida, con su silencio, su porcentaje y qué le hace a la señal (<c>volumeRow</c>).</summary>
    /// <param name="key">Cuál; null: siempre la de ahora.</param>
    /// <param name="facts">Lo que se sabe de ella, si no es la de ahora.</param>
    public static StackPanel Volume(Hub hub, Scheme s, string? key = null, Func<OutputFacts?>? facts = null)
    {
        var (bar, number, note) = (Controls.Bar(s, Tx.volume, 100), Controls.Text("", 13, 600, s.Ink), Controls.Hint("", s));
        (number.MinWidth, number.TextAlignment, number.VerticalAlignment) = (44, TextAlignment.Right, VerticalAlignment.Center);
        (bar.SmallChange, bar.LargeChange) = (1, 10);
        var (p, music) = (hub.Player, hub.Player.Music);
        bool Here() => key == null || key == music.Here?.Key;
        var mute = Controls.Icon(s, Icons.Volume, Tx.mute, hub.Do.Mute.Do);
        var row = new Grid { ColumnSpacing = 8, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { mute, bar.At(column: 1), number.At(column: 2) } };
        var box = new StackPanel { Children = { row, note } };
        var updating = false;
        void Look()
        {
            var d = Here() ? music.Here : music.Devices.FirstOrDefault(x => x.Key == key);
            var name = d != null ? music.NameOf(d) : p.DeviceName;
            var profile = d != null ? music.ProfileOf(d.Key) : new();
            var (volume, muted) = Here() ? (p.Volume, p.Muted) : (profile.Volume, false);
            var exclusive = d != null && Exclusive(hub, d.Key, d.Kind);
            // En una que no suena no hay un motor que lo diga: sale de su modo y de lo que se sabe de ella.
            var own = Here() && music.VolumeControl != VolumeControl.None ? music.VolumeControl == VolumeControl.Hardware : exclusive && profile.VolumeMode != VolumeChoice.Software && facts?.Invoke()?.OwnVolume == true;
            var stuck = Here() && music.VolumeControl != VolumeControl.None ? music.VolumeStuck : exclusive && profile.VolumeMode == VolumeChoice.Dac && facts?.Invoke() is { OwnVolume: false };
            updating = true;
            bar.Value = stuck ? 100 : volume * 100;
            updating = false;
            bar.IsEnabled = !stuck;
            mute.IsEnabled = !stuck && Here();
            number.Text = stuck ? Tx.@fixed : Fmt.Percent(muted ? 0 : volume);
            Controls.Change(mute, muted || volume <= 0 ? Icons.Muted : Icons.Volume, muted ? Tx.unmute : Tx.mute);
            note.Text = stuck ? Here() && p.Stats?.Dop == true ? Tx.vol_dop(name) : Tx.vol_knob(name) : own ? Tx.vol_hardware(name)
                : volume < 1 || muted ? Tx.vol_digital : d?.Kind == OutputKind.Bluetooth ? Tx.vol_bt : exclusive ? Tx.vol_intact : Tx.vol_shared;
        }
        bar.ValueChanged += (_, _) =>
        {
            if (updating) return;
            if (Here()) p.Volume = bar.Value / 100; else music.EditProfile(key!, x => x with { Volume = bar.Value / 100 });
            Look();
        };
        box.Loaded += (_, _) => { p.Changed += Look; Look(); };
        box.Unloaded += (_, _) => p.Changed -= Look;
        return box;
    }

    /// <summary>El balance de una salida, con su botón de centrar (<c>balanceBar</c>). Cerca del centro se queda en el centro.</summary>
    public static Grid Balance(Hub hub, string key)
    {
        var s = Ambient.App;
        var (music, updating) = (hub.Player.Music, false);
        Slider bar = Controls.Bar(s, Tx.balance, 50);
        (bar.Minimum, bar.StepFrequency, bar.SmallChange, bar.LargeChange) = (-50, 1, 1, 10);
        var number = Controls.Text("", 13, 600, s.Ink);
        Btn center = null!;
        void Put(double v) { music.EditProfile(key, p => p with { Balance = Math.Abs(v) < 3 && Math.Abs(v) < Math.Abs(p.Balance) ? 0 : v }); Look(); }
        center = Controls.Icon(s, Icons.Undo, Tx.centerit, () => Put(0), 28, 14);
        var g = Dial(number, bar, center);
        void Look()
        {
            var v = music.ProfileOf(key).Balance;
            updating = true;
            bar.Value = v;
            updating = false;
            number.Text = v == 0 ? Tx.center : v < 0 ? Tx.left_x(Fmt.Decimal(-v, 0)) : Tx.right_x(Fmt.Decimal(v, 0));
            AutomationProperties.SetItemStatus(bar, number.Text);
            center.IsEnabled = v != 0;
        }
        bar.ValueChanged += (_, _) => { if (!updating) Put(bar.Value); };
        g.Loaded += (_, _) => { hub.Player.Changed += Look; Look(); };
        g.Unloaded += (_, _) => hub.Player.Changed -= Look;
        return g;
    }

    /// <summary>Un número, su deslizador y el botón que lo deja como venía (<c>.bal</c>), en 250 px.</summary>
    public static Grid Dial(TextBlock number, Slider bar, Btn back)
    {
        (number.MinWidth, number.TextAlignment, number.VerticalAlignment) = (64, TextAlignment.Right, VerticalAlignment.Center);
        return new Grid { Width = 250, ColumnSpacing = 8, ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto() }, Children = { number, bar.At(column: 1), back.At(column: 2) } };
    }

    // ------------------------------------------------------------- filas

    public static Grid Crossfeed(Hub hub, string key, IconData? icon = null, string info = "") => Rows.Pick(Ambient.App, "Crossfeed", Tx.xf_note, [("0", Tx.c_xf_0, ""), ("1", Tx.c_xf_1, ""), ("2", Tx.c_xf_2, ""), ("3", Tx.c_xf_3, "")],
        () => hub.Player.Music.ProfileOf(key).Crossfeed.ToString(), v => hub.Player.Music.EditProfile(key, p => p with { Crossfeed = int.Parse(v) }), icon, info);

    public static Border Mode(Hub hub, OutputDevice d, bool stretch = false) => Mode(hub, d.Key, d.Kind, stretch);
    public static Border Mode(Hub hub, string key, OutputKind kind, bool stretch = false) => Controls.Segment(Ambient.App, Tx.mode, [("excl", Tx.exclusive), ("shared", Tx.shared)], Exclusive(hub, key, kind) ? "excl" : "shared",
        v => hub.Player.Music.EditProfile(key, p => p with { Mode = v == "shared" ? OutputChoice.Shared : OutputChoice.Exclusive }), stretch: stretch);

    // ------------------------------------------------------------- lo que se hace con una salida

    /// <summary>El menú de una salida (<c>menu-salida</c>).</summary>
    public static IReadOnlyList<MenuEntry?> Menu(Hub hub, OutputDevice d) =>
    [
        new(Tx.play_here, Icons.Play, () => hub.Do.ChooseOutput(d.Key)) { Enabled = hub.Player.Music.Here?.Key != d.Key },
        new(Tx.options, Icons.Sliders, () => hub.Go("salida", d.Key)), new(Tx.rename, Icons.Edit, () => hub.Run(() => RenameAsync(hub, d.Key, d.Name))),
    ];

    public static async Task RenameAsync(Hub hub, string key, string original)
    {
        var (field, input, _) = Rows.LabeledField(Ambient.App, Tx.name, original, hub.Settings.OutputNames.Value.Get(key, original));
        input.MaxLength = 40;
        field.Children.Add(Controls.Hint(Tx.rename_empty, Ambient.App));
        if (!await hub.Dialogs.ShowAsync(new(Tx.rename, field) { Ok = Tx.save })) return;
        hub.Player.Music.Rename(key, input.Text.Trim() == original ? "" : input.Text);
        hub.Snack.Say(Tx.saved);
    }

    public static async Task ForgetAsync(Hub hub, string key, string name)
    {
        if (!await hub.Dialogs.ShowAsync(new(Tx.forget_ask(name), Controls.Text(Tx.forget_body, 13.5, 500, Ambient.App.Ink, TextWrapping.Wrap, 20)) { Ok = Tx.forget_do, Danger = true })) return;
        var undo = hub.Player.Music.Forget(key);
        hub.Go("salidas");
        hub.Places.Drop(p => p.Page == "salida" && p.Id == key);
        hub.Snack.Say(Tx.forgotten(name), undo);
    }

    /// <summary>Qué hace cada modo, el volumen y el DSD (<c>ayuda-dac</c>).</summary>
    public static Task HelpAsync(Hub hub)
    {
        var body = new StackPanel();
        foreach (var (title, text) in new[] { (Tx.exclusive, Tx.help_excl), (Tx.shared, Tx.help_shared), (Tx.volume, Tx.help_volume), ("DSD", Tx.help_dsd) })
        {
            var (head, words) = (Controls.Text(title, 14.5, 700, Ambient.App.Ink, line: 20), Controls.Text(text, 13.5, 500, Ambient.App.Muted, TextWrapping.Wrap, 20));
            AutomationProperties.SetHeadingLevel(head, Microsoft.UI.Xaml.Automation.Peers.AutomationHeadingLevel.Level2);
            (head.Margin, words.Margin) = (new(0, 14, 0, 0), new(0, 4, 0, 0));
            body.Children.Add(head);
            body.Children.Add(words);
        }
        return hub.Dialogs.ShowAsync(new(Tx.what_mean, body) { Width = 540, Ok = Tx.got_it, Cancel = null });
    }
}
