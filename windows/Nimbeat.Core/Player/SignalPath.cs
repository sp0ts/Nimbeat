using Nimbeat.Data;
using Nimbeat.Texts;

namespace Nimbeat.Player;

public enum PathLevel { Good, Processed, Bad }

/// <summary>Un paso de la ruta de señal. <see cref="Changed"/>: aquí cambió el sonido.</summary>
/// <param name="Lossy">Y además se pierde algo que no vuelve: el Bluetooth.</param>
/// <param name="IsPath">El detalle es la ruta de un archivo.</param>
public sealed record PathStep(string Name, string Value, string Detail, bool Changed, bool Lossy = false, bool IsPath = false);

/// <summary>Lo que hace falta para armar la ruta. Cada dato viene del motor o del reproductor; ninguno se supone.</summary>
/// <param name="Signal">Qué le pasa a la canción que se oye, según el motor.</param>
/// <param name="ReplayGainOn">Encendido, aunque a esta canción no le cambie nada.</param>
public sealed record SignalFacts(Song Song, SongFormat Format, Signal Signal, OutputStats Output, string OutputName, OutputKind Kind, VolumeControl Control, double Volume, bool Muted, SoundEffects Effects,
    bool ReplayGainOn, DsdWhy? DsdReason, Analysis? Mqa, long Clips);

/// <summary>
/// La ruta de señal en seis pasos (D-70, D-73, D-158, D-291). Si un paso cambió el sonido lo dice el motor (<see cref="Signal.Touches"/>), no un ajuste: un ReplayGain encendido que
/// a esta canción no le cambia nada no cuenta. WASAPI no confirma lo que recibe el DAC: en exclusivo nunca se dice más que «solicitado».
/// </summary>
/// <param name="Brief">Lo que cambia, en pocas palabras, para el panel de sonido.</param>
public sealed record SignalPath(PathLevel Level, string Title, string Summary, string Note, string Brief, IReadOnlyList<PathStep> Steps)
{
    public static SignalPath Of(SignalFacts x)
    {
        var (f, g, o, touches) = (x.Format, x.Signal, x.Output, x.Signal.Touches);
        var (silent, bluetooth) = (o.Kind == "silent", x.Kind == OutputKind.Bluetooth);
        var shared = o.Kind == "shared";
        var (from, to) = (Fmt.Decimal(g.SourceRate / 1000.0), Fmt.Decimal(g.SentRate / 1000.0));
        var resampled = g.Conversion == Conversion.Resample;
        var toPcm = g.Conversion == Conversion.DsdToPcm;

        // Lo que se le hizo, con sus nombres.
        var effects = new List<string>();
        if (touches.HasFlag(Touch.Equalizer)) effects.Add(Tx.proc_eq);
        if (touches.HasFlag(Touch.Crossfeed)) effects.Add(Tx.proc_xf);
        if (touches.HasFlag(Touch.Balance)) effects.Add(Tx.proc_bal);
        if (touches.HasFlag(Touch.ReplayGain)) effects.Add($"{Tx.proc_rg} {Fmt.Db(g.GainDb)}");
        // Lo que Nimbeat ya calculó se redondea de todos modos, a 24 bits: ahí solo cuenta quedar por debajo (D-292).
        var rounded = touches.HasFlag(Touch.Bits) && (g.SentBits < 24 || touches == Touch.Bits);
        List<string> done = [.. resampled ? [Tx.proc_rate(from, to)] : Array.Empty<string>(), .. effects, .. rounded ? [Tx.proc_bits(g.SentBits)] : Array.Empty<string>()];
        var notDone = g.Dop && (x.Effects.Active || x.ReplayGainOn);

        var steps = new List<PathStep>
        {
            Source(x.Song),
            new(x.Mqa is { Level: >= 2 } ? Tx.step_file_mqa : Tx.step_file, f.Label, x.Mqa is { Level: >= 2 } m ? m.OriginalRate == 0 ? "MQA" : m.Studio ? Tx.mqa_studio(Fmt.Decimal(m.OriginalRate / 1000.0)) : "MQA" + Tx.info_mqa_original(Fmt.KHz(m.OriginalRate))
                : f.IsDsd ? Tx.path_file_dsd : f.Lossless ? Tx.path_file_note : Tx.path_file_lossy, false),
            g.Dop ? new(Tx.step_decode, Tx.path_dec_dop, Tx.path_dec_dop_note, false)
                : toPcm ? new(Tx.step_decode, Tx.path_dec_pcm(to), shared || silent ? Tx.path_dec_pcm_mix : x.DsdReason is DsdWhy.Device or null ? Tx.path_dec_pcm_note : Tx.path_dec_pcm_choice, true)
                : new(Tx.step_decode, f.Lossless ? Tx.path_dec_exact : Tx.path_dec_lossy, f.Lossless ? Tx.path_dec_note : Tx.path_dec_lossy_note, false),
            new(Tx.step_process, done.Count > 0 ? string.Join(" · ", done) : Tx.path_nothing,
                (resampled ? shared ? Tx.path_proc_rate : Tx.path_proc_rate_excl(from) : rounded ? f.FloatSource ? Tx.path_proc_round(g.SentBits) : Tx.path_proc_bits(f.Bits, g.SentBits)
                    : done.Count > 0 ? Tx.path_proc_on : notDone ? Tx.path_proc_dsd : x.ReplayGainOn ? Tx.path_proc_rg_zero : Tx.path_proc_off) + (x.Clips > 0 ? Tx.pl_proc_clipped(Fmt.Number(x.Clips)) : ""), done.Count > 0),
            Volume(x),
            silent ? new(Tx.step_output, Tx.off, "", true)
                : bluetooth ? new(Tx.step_output, $"{x.OutputName} · {Tx.path_out_bt}", Tx.path_out_bt_note, true, Lossy: true)
                : shared ? new(Tx.step_output, $"{x.OutputName} · {Tx.path_out_mixer(to)}", Tx.path_out_mixer_note, true)
                : new(Tx.step_output, $"{x.OutputName} · {(g.Dop ? Tx.path_out_dop(to) : Tx.path_out_pcm(Fmt.KHz(g.SentRate), g.SentBits))}", !g.Dop && f is { Lossless: true, Bits: 16 } && g.SentBits > 16 ? Tx.path_out_excl_16 : Tx.path_out_excl_note, false),
        };

        var which = steps.Select((s, i) => s.Changed ? i + 1 : 0).Where(i => i > 0).ToList();
        if (which.Count == 0) return new(PathLevel.Good, Tx.level_requested, Tx.path_unchanged, f.Lossless || f.IsDsd ? Tx.path_banner_ok : Tx.path_banner_ok_lossy, Tx.path_unchanged, steps);
        var title = bluetooth ? Tx.level_altered : shared ? Tx.level_mixed : toPcm ? Tx.level_dsd_pcm : f.Lossless || f.IsDsd ? Tx.level_processed : Tx.level_lossy_processed;
        var note = bluetooth ? Tx.path_banner_bt : shared ? !resampled ? Tx.path_banner_mixed : g.SourceRate > g.SentRate ? Tx.path_banner_mixed_rate(from, to) : Tx.path_banner_mixed_up(from, to)
            : which.Count == 1 ? Tx.path_banner_one(which[0]) : Tx.path_banner_many(string.Join(", ", which.SkipLast(1)), which[^1]);
        List<string> brief = [.. resampled ? [Tx.proc_rate(from, to)] : Array.Empty<string>(), .. effects.Count > 0 ? [Tx.strip_processing(string.Join(", ", effects))] : Array.Empty<string>(),
            .. rounded ? [Tx.proc_bits(g.SentBits)] : Array.Empty<string>(), .. toPcm && (shared || bluetooth) ? [Tx.strip_dsd] : Array.Empty<string>(), .. steps[4].Changed ? [Tx.strip_volume] : Array.Empty<string>(),
            .. bluetooth ? [Tx.strip_bt] : shared ? [Tx.strip_mixer] : Array.Empty<string>()];
        return new(bluetooth ? PathLevel.Bad : PathLevel.Processed, title, Tx.path_changed_n(which.Count), note, brief.Count > 0 ? string.Join(" · ", brief) : Tx.path_changed_n(which.Count), steps);
    }

    /// <summary>De qué fuente y de qué copia suena.</summary>
    private static PathStep Source(Song s)
    {
        if (s.Copy is not { } c) return new(Tx.step_source, Tx.path_src_file, System.IO.Path.GetDirectoryName(s.Path) ?? "", false, IsPath: true);
        var which = c.Count < 2 ? "" : " · " + (c.Why == "once" ? Tx.path_copy_once : c.Why == "pinned" ? Tx.path_copy_pinned : c.Best ? Tx.path_best_of(c.Count) : Tx.path_copy_of(c.Count));
        var place = c.Offline != null ? Tx.path_src_download : c.Source.Kind == SourceKind.Tidal ? Tx.path_src_stream : c.Source.Kind == SourceKind.Local ? System.IO.Path.GetDirectoryName(s.Path) ?? "" : c.File.Path;
        return new(Tx.step_source, c.SourceName + which, place, false, IsPath: c.Offline == null && c.Source.Kind != SourceKind.Tidal);
    }

    private static PathStep Volume(SignalFacts x)
    {
        PathStep Of(string value, string detail, bool changed = false) => new(Tx.step_volume, value, detail, changed);
        if (x.Signal.Touches.HasFlag(Touch.Mute) || x.Muted) return Of(Tx.path_vol_muted, Tx.path_vol_muted_note, true);
        var percent = Math.Round(x.Volume * 100);
        return x.Control switch
        {
            VolumeControl.Hardware => Of(Tx.path_vol_hardware(percent), Tx.path_vol_dac_note),
            VolumeControl.Fixed => x.Signal.Dop ? Of(Tx.path_vol_dop, Tx.path_vol_dop_note) : Of(Tx.path_vol_dac, Tx.path_vol_dac_note),
            _ => x.Signal.Touches.HasFlag(Touch.Volume) ? Of(Tx.path_vol_digital(percent), Tx.path_vol_dither, true) : Of(Tx.path_vol_digital(percent), Tx.path_vol_intact),
        };
    }
}
