using System.Diagnostics;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Ajustes › Avanzado (<c>ajustes-avanzado</c>): lo que hace el motor, cómo va ahora y el diagnóstico. El perfil de quien escucha llega en el paso P12.</summary>
internal sealed partial class AdvancedSettingsPage : SettingsPage
{
    public AdvancedSettingsPage(Hub hub, Place place) : base(hub, place, "ajustes-avanzado")
    {
        var (low, high) = (Fmt.Decimal(88.2), Fmt.Decimal(176.4));
        Show(Tx.settings_advanced, Tx.adv_sub, null, null,
            Group(Tx.adv_engine,
                Rows.Row(S, Tx.ad_resample, Tx.ad_resample_note, Controls.Tag(S, $"soxr · {Tx.ad_very_high}"), info: Tx.ad_resample_body),
                Rows.Row(S, Tx.ad_filter, Tx.ad_filter_note, Controls.Tag(S, $"soxr · {Tx.filter_fixed}")),
                Rows.Row(S, Tx.ad_dsd, Tx.ad_dsd_note(low, high), Controls.Tag(S, Tx.Typeset($"{low} · {high} kHz")), info: Tx.ad_dsd_body),
                Rows.Row(S, Tx.ad_volume, Tx.ad_volume_note, Controls.Tag(S, "64 bit"), info: Tx.ad_volume_body)),
            Controls.Label(Tx.adv_now, S, 14, 6), new EngineFacts(hub),
            Pages.Has("diagnostico") ? Group("", Rows.Go(S, Tx.diagnostics, Tx.diag_note, () => hub.Go("diagnostico"), Icons.Wave)) : null);
    }
}

/// <summary>Cómo va el motor en este momento (<c>engineStats</c>): cortes, búfer, procesador y memoria, cada segundo.</summary>
internal sealed partial class EngineFacts : UserControl
{
    private readonly TextBlock cuts = Value(), buffer = Value(), processor = Value(), memory = Value();
    private readonly Hub hub;
    private (TimeSpan Busy, long At) before = (Process.GetCurrentProcess().TotalProcessorTime, Stopwatch.GetTimestamp());

    public EngineFacts(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        var card = Controls.Facts(Ambient.App, (Tx.cuts, cuts), (Tx.buffer, buffer), (Tx.diag_cpu, processor), (Tx.diag_mem, memory));
        card.Margin = new(0);
        Content = card;
        var every = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        every.Tick += (_, _) => Look();
        Loaded += (_, _) => { Look(); every.Start(); };
        Unloaded += (_, _) => every.Stop();
    }

    private static TextBlock Value() => Controls.Text("", 14.5, 700, Ambient.App.Ink, line: 22);

    private void Look()
    {
        var s = hub.Player.Stats;
        cuts.Text = Fmt.Number(s?.Underruns ?? 0);
        buffer.Text = s?.Output == null ? "–" : Fmt.Percent(s.BufferLevel);
        memory.Text = Fmt.Size(Measures.Memory());
        var now = (Busy: Process.GetCurrentProcess().TotalProcessorTime, At: Stopwatch.GetTimestamp());
        var passed = Stopwatch.GetElapsedTime(before.At, now.At);
        processor.Text = Tx.Typeset(passed.TotalMilliseconds < 200 ? "0 %" : Fmt.Decimal(100 * (now.Busy - before.Busy) / passed / Environment.ProcessorCount) + " %");
        before = now;
    }
}
