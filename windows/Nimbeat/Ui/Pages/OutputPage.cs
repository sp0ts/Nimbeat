using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// La página de una salida (<c>PAGES["salida"]</c>): cómo suena ahora, su modo, su volumen, su DSD, su perfil y lo que acepta. También la de un DAC que no está conectado: sus ajustes valen al
/// enchufarlo. Su id es la clave con que se la recuerda.
/// </summary>
internal sealed partial class OutputPage : SettingsPage
{
    private readonly string key;
    private readonly MusicPlayer music;
    private OutputFacts? facts;
    private bool asked;
    private readonly List<Live> follow = [];

    public OutputPage(Hub hub, Place place) : base(hub, place, "salidas")
    {
        (key, music) = (place.Id.Length > 0 ? place.Id : hub.Player.Music.Here?.Key ?? "", hub.Player.Music);
        if (Device == null && !hub.Settings.KnownDacs.Value.Has(key)) { Show(Tx.settings_sound, Tx.out_gone, null, ("salidas", Tx.settings_sound)); return; }
        Draw();
        void Moved() => hub.Run(AskAsync);
        Loaded += (_, _) => { music.OutputsChanged += Moved; Moved(); };
        Unloaded += (_, _) => music.OutputsChanged -= Moved;
    }

    private OutputDevice? Device => music.Devices.FirstOrDefault(d => d.Key == key);
    private OutputKind Kind => Device?.Kind ?? OutputKind.Usb;   // de los que no están, solo se recuerdan los DAC
    private string Original => Device?.Name ?? Hub.Settings.KnownDacs.Value.Get(key, "");
    private string Called => Hub.Settings.OutputNames.Value.Get(key, Original);
    private bool Here => music.Here?.Key == key;
    private bool Exclusive => Sound.Exclusive(Hub, key, Kind);

    private async Task AskAsync()
    {
        var was = (facts, asked);
        facts = Device is { } d ? await music.FactsOf(d) : null;
        asked = true;
        if (was != (facts, asked)) foreach (var x in follow) x.Look();
    }

    private Live On(Func<string> key, Func<FrameworkElement?> draw) { var l = Follow(key, draw); follow.Add(l); return l; }

    private void Draw()
    {
        var (set, usb) = (Hub.Settings, Kind == OutputKind.Usb);
        string Profile() => $"{music.ProfileOf(key) with { Volume = 0, Balance = 0 }}|{Exclusive}|{Here}|{Device != null}|{facts?.MixerRate}|{facts?.OwnVolume}|{set.OutputNames.Value.Get(key, "")}";
        void Edit(Func<OutputProfile, OutputProfile> change) => music.EditProfile(key, change);

        FrameworkElement How()
        {
            var (p, bluetooth) = (music.ProfileOf(key), Kind == OutputKind.Bluetooth);
            var volume = new Grid { ColumnSpacing = 12, Padding = new(14, 10, 14, 12), ColumnDefinitions = { new() { Width = new(130) }, Controls.Star() }, Children = { Rows.Words(S, Tx.volume, ""), Sound.Volume(Hub, S, key, () => facts).At(column: 1) } };
            ((FrameworkElement)volume.Children[0]).VerticalAlignment = VerticalAlignment.Center;
            return Rows.Group(S,
                bluetooth ? null : Rows.Row(S, Tx.mode, Exclusive ? Tx.mode_excl : facts is { MixerRate: > 0 and var rate } ? Tx.mode_shared(Fmt.Decimal(rate / 1000.0)) : Tx.mode_shared_unknown, Sound.Mode(Hub, key, Kind)),
                !usb ? null : Rows.Segment(S, Tx.vol_control, VolumeWords(), [("Auto", Tx.automatic), ("Dac", Tx.vol_only_dac), ("Software", Tx.software)], p.VolumeMode.ToString(),
                    v => Edit(x => x with { VolumeMode = v switch { "Dac" => VolumeChoice.Dac, "Software" => VolumeChoice.Software, _ => VolumeChoice.Auto } })),
                usb ? Rows.Segment(S, "DSD", !Exclusive ? Tx.dsd_shared : p.Dsd == DsdChoice.Pcm ? Tx.dsd_pcm(Fmt.Decimal(88.2), Fmt.Decimal(176.4)) : Tx.dsd_dop, [("dop", "DoP"), ("pcm", Tx.to_pcm)], p.Dsd == DsdChoice.Pcm ? "pcm" : "dop",
                    v => Edit(x => x with { Dsd = v == "pcm" ? DsdChoice.Pcm : DsdChoice.Auto })) : bluetooth ? null : Rows.Row(S, "DSD", Tx.dsd_nodop, Controls.Tag(S, Tx.to_pcm)),
                bluetooth || !Exclusive ? null : Rows.Switch(S, Tx.dac_reduce_bits, Tx.dac_reduce_bits_note, p.ReduceBits, on => Edit(x => x with { ReduceBits = on }), info: Tx.dac_reduce_bits_body),
                Device == null ? null : volume);
        }

        Show(Called, Kind == OutputKind.Usb || Device == null ? OutputDevice.NameOf(Kind) : Original == Called ? OutputDevice.NameOf(Kind) : $"{OutputDevice.NameOf(Kind)} · {Original}", null, ("salidas", Tx.settings_sound),
            Follow(() => $"{Device != null}|{Here}|{(Here ? $"{Hub.Player.Path?.Title}{Hub.Player.Path?.Note}{Hub.Player.Error}{music.LoudAsk}" : "")}", State),
            Kind == OutputKind.Bluetooth ? Spaced(Controls.Banner(S, "bad", Icons.Bluetooth, Tx.bt_title, Tx.bt_body)) : null,
            Controls.Label(Tx.how_plays, S, 14, 6), On(Profile, How),
            Follow(() => $"{Sound.EqSummary(Hub, key)}|{music.ProfileOf(key).Crossfeed}", () => Group(Tx.out_profile,
                Rows.Go(S, Tx.equalizer, Sound.EqSummary(Hub, key), () => Hub.Go("ecualizador", key), Icons.Sliders), Sound.Crossfeed(Hub, key, Icons.Phones, Tx.xf_body), Rows.Row(S, Tx.balance, Tx.balance_note, Sound.Balance(Hub, key), Icons.Volume))),
            !usb ? null : On(() => $"{asked}|{Device != null}|{facts?.Exclusive.Formats.Count}", () => Group(Tx.what_accepts, [.. Accepts(), Rows.Go(S, Tx.what_mean, Tx.what_mean_note, () => Hub.Run(() => Sound.HelpAsync(Hub)))])),
            Follow(() => $"{Called}|{Here}|{Device != null}", () => Group("",
                Rows.Go(S, Tx.rename, Called, () => Hub.Run(async () => { await Sound.RenameAsync(Hub, key, Original); Hub.Window.Frame.Reopen(); }), Icons.Edit),
                !usb ? null : Forget())));
    }

    private static FrameworkElement Spaced(FrameworkElement e) { e.Margin = new(0, 0, 0, 12); return e; }

    /// <summary>Cómo está ahora: lo que dice la ruta si suena aquí, o cuándo valen estos ajustes.</summary>
    private FrameworkElement State() => Spaced(Device == null ? Controls.Banner(S, "", Icons.Usb, Tx.not_connected, Tx.applies_connect)
        : !Here ? Controls.Banner(S, "", Sound.IconOf(Kind), Tx.connected, Tx.applies_choose, Controls.Link(S, Tx.play_here, () => Hub.Do.ChooseOutput(key)))
        : Sound.Loud(Hub, S) is { } loud ? loud
        : Hub.Player.Path is { } path ? PathPieces.Banner(S, path)
        : Controls.Banner(S, "", Icons.Info, Tx.nothing_playing, Hub.Player.Error ?? Tx.sound_nothing));

    /// <summary>Qué hace cada forma de ajustar el volumen en este equipo: depende de si baja el volumen él mismo (D-357).</summary>
    private string VolumeWords() => !Exclusive ? Tx.volmode_shared : music.ProfileOf(key).VolumeMode switch
    {
        VolumeChoice.Software => Tx.volmode_soft,
        VolumeChoice.Dac => facts?.OwnVolume switch { true => Tx.volmode_dac_own, false => Tx.volmode_dac, _ => Tx.volmode_dac_unknown },
        _ => facts?.OwnVolume switch { true => Tx.volmode_auto_own, false => Tx.volmode_auto, _ => Tx.volmode_auto_unknown },
    };

    private IEnumerable<FrameworkElement> Accepts()
    {
        if (Device == null || !asked) yield break;
        if (facts?.Exclusive is not { Formats.Count: > 0 } caps) { yield return Rows.Row(S, Tx.dac_rates, Tx.dac_ask_failed, null); yield break; }
        var bits = caps.Formats.GroupBy(f => f.Bits).OrderBy(g => g.Key).Select(g => (Bits: g.Key, Top: g.Max(f => f.Rate))).ToList();
        var (least, most) = (caps.Formats.Min(f => f.Rate), caps.Formats.Max(f => f.Rate));
        // Si no todos los bits llegan igual de alto, se dice hasta dónde llega cada uno.
        var even = bits.TrueForAll(b => b.Top == most);
        yield return Rows.Row(S, Tx.dac_rates, even ? "" : string.Join(" · ", bits.Select(b => Tx.dac_bits_to(b.Bits, Fmt.KHz(b.Top)))), Value($"{Fmt.Decimal(least / 1000.0)} – {Fmt.KHz(most)}{(even ? $" · {string.Join(", ", bits.Select(b => b.Bits))} bit" : "")}"));
        yield return Rows.Row(S, Tx.dac_dop, caps.Dop.Count == 0 ? Tx.dac_no_dop : "", caps.Dop.Count == 0 ? null : Value(string.Join(", ", caps.Dop.Select(n => $"DSD{n}"))));
    }

    private Btn Forget()
    {
        var b = Rows.Go(S, Tx.forget, Here ? Tx.forget_unplug : Tx.forget_note, () => Hub.Run(() => Sound.ForgetAsync(Hub, key, Called)), Icons.Trash, danger: true);
        b.IsEnabled = !Here;
        return b;
    }
}
