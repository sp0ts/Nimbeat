using Nimbeat.Texts;

namespace Nimbeat.Player;

public enum PathLevel { Good, Processed, Unknown }

/// <summary>Un paso de la ruta de señal. <see cref="Changed"/>: aquí cambió el sonido.</summary>
public sealed record PathStep(string Name, string Value, string Detail, bool Changed);

/// <summary>
/// La ruta de señal (D-70, D-73, D-158) con lo que informa el motor. WASAPI no confirma la frecuencia real del DAC como el
/// USB directo de Android, así que en exclusivo se dice «solicitado» y no «verificado».
/// </summary>
public sealed record SignalPath(PathLevel Level, string Title, string Summary, string Note, IReadOnlyList<PathStep> Steps)
{
    /// <param name="file">La ruta de la canción.</param>
    public static SignalPath? Of(string file, SongFormat? format, EngineStats? stats)
    {
        if (format is not { } f || stats is not { Output: { } o } s) return null;
        var (exclusive, silent) = (o.Kind == "exclusive", o.Kind == "silent");
        // Con pérdida, el decodificador entrega 32 bits: no hay unos «bits originales» que cuidar.
        var cut = exclusive && !f.IsDsd && f.Lossless && f.Bits > o.Bits;
        var (from, to) = (Fmt.Decimal(f.Rate / 1000.0), Fmt.Decimal(o.Rate / 1000.0));
        var volume = Math.Round(s.Volume * 100);
        var steps = new List<PathStep>
        {
            new(Tx.step_source, Tx.path_src_file, Path.GetDirectoryName(file) ?? "", false),
            new(Tx.step_file, f.Label, f.IsDsd ? Tx.path_file_dsd : f.Lossless ? Tx.path_file_note : Tx.path_file_lossy, false),
            s.Dop ? new(Tx.step_decode, Tx.path_dec_dop, Tx.path_dec_dop_note, false)
                : s.DsdToPcm ? new(Tx.step_decode, Tx.path_dec_pcm(to), exclusive ? Tx.path_dec_pcm_note : Tx.path_dec_pcm_mix, true)
                : new(Tx.step_decode, f.Lossless ? Tx.path_dec_exact : Tx.path_dec_lossy, f.Lossless ? Tx.path_dec_note : Tx.path_dec_lossy_note, false),
            s.Resampled ? new(Tx.step_process, Tx.proc_rate(from, to), exclusive ? Tx.path_proc_rate_excl(from) : Tx.path_proc_rate, true) : new(Tx.step_process, Tx.path_nothing, Tx.path_proc_off, false),
            // El DoP no se puede escalar: el motor lo entrega intacto y el volumen queda en el DAC.
            s.Dop ? new(Tx.step_volume, Tx.path_vol_dop, Tx.path_vol_dop_note, false)
                : new(Tx.step_volume, Tx.path_vol_digital(volume), s.Volume >= 1 ? Tx.path_vol_intact : Tx.path_vol_dither, s.Volume < 1),
            silent ? new(Tx.step_output, Tx.off, "", true)
                : new(Tx.step_output, o.Device + " · " + (!exclusive ? Tx.path_out_mixer(to) : s.Dop ? Tx.path_out_dop(to) : Tx.path_out_pcm(Fmt.KHz(o.Rate), o.Bits)), exclusive ? Tx.path_out_excl_note : Tx.path_out_mixer_note, !exclusive || cut),
        };
        var count = steps.Count(x => x.Changed);
        if (count == 0) return new(PathLevel.Good, Tx.level_requested, Tx.path_unchanged, f.Lossless ? Tx.path_banner_ok : Tx.path_banner_ok_lossy, steps);
        var title = !exclusive && !silent ? Tx.level_mixed : s.DsdToPcm ? Tx.level_dsd_pcm : f.Lossless || f.IsDsd ? Tx.level_processed : Tx.level_lossy_processed;
        var which = steps.Select((x, i) => x.Changed ? i + 1 : 0).Where(i => i > 0).ToList();
        var note = !exclusive && !silent ? !s.Resampled ? Tx.path_banner_mixed : f.Rate > o.Rate ? Tx.path_banner_mixed_rate(from, to) : Tx.path_banner_mixed_up(from, to)
            : which.Count == 1 ? Tx.path_banner_one(which[0]) : Tx.path_banner_many(string.Join(", ", which.SkipLast(1)), which[^1]);
        return new(PathLevel.Processed, title, Tx.path_changed_n(count), note, steps);
    }
}
