using Nimbeat.Library;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>Lo que hay que cambiar para que Nimbeat no toque la señal.</summary>
/// <param name="Changes">Cada cambio, en palabras; vacío si no queda nada que cambiar.</param>
/// <param name="LowVolume">La barra está baja y Nimbeat es quien baja. No se sube sola: se avisa.</param>
public sealed record BitPerfectPlan(OutputDevice Output, IReadOnlyList<string> Changes, bool LowVolume);

// «Hacerlo bit-perfect» (D-158) y lo que se sabe de una salida sin que suene.
public sealed partial class MusicPlayer
{
    /// <summary>Null si la ruta ya está sin cambios, si no suena nada o si ahí no se puede.</summary>
    public BitPerfectPlan? ToBitPerfect
    {
        get
        {
            if (Path is not { Level: not PathLevel.Good } || Here is not { } here) return null;
            // El DAC USB que suena o el que esté conectado; si no hay, la salida de ahora, salvo por Bluetooth.
            var to = here.Kind == OutputKind.Usb ? here : outputs.FirstOrDefault(d => d.Kind == OutputKind.Usb) ?? (here.Kind == OutputKind.Bluetooth ? null : here);
            if (to == null) return null;
            var (p, dsd, list) = (ProfileOf(to.Key), Format?.IsDsd == true, new List<string>());
            if (EqOf(to.Key).Active) list.Add(Tx.bp_eq);
            if (p.Crossfeed > 0) list.Add(Tx.bp_xf);
            if (p.Balance != 0) list.Add(Tx.bp_bal);
            if (settings.ReplayGain.Value != ReplayGainMode.Off) list.Add(Tx.bp_rg);
            if (to != here) list.Add(Tx.bp_out(NameOf(to)));
            if (!WantsExclusive(to, p) || to == here && running && !Exclusive) list.Add(Tx.bp_excl);
            if (p.VolumeMode == VolumeChoice.Software) list.Add(Tx.bp_soft);
            if (dsd && p.Dsd == DsdChoice.Pcm && to.Kind == OutputKind.Usb) list.Add(Tx.bp_dsd);
            var low = !dsd && p.VolumeMode != VolumeChoice.Dac && !(to == here && VolumeControl == VolumeControl.Hardware) && (p.Volume < 1 || to == here && Muted);
            return new(to, list, low);
        }
    }

    /// <summary>Lo aplica. Devuelve cómo deshacerlo.</summary>
    public Action MakeBitPerfect()
    {
        if (ToBitPerfect is not { Changes.Count: > 0 } plan) return () => { };
        var key = plan.Output.Key;
        var (output, gain, was, eq) = (settings.Output.Value, settings.ReplayGain.Value, ProfileOf(key), EqOf(key));
        if (eq.Active) SetEq(key, eq with { On = false });
        settings.ReplayGain.Value = ReplayGainMode.Off;
        EditProfile(key, p => p with
        {
            Mode = OutputChoice.Exclusive, Crossfeed = 0, Balance = 0,
            VolumeMode = p.VolumeMode == VolumeChoice.Software ? VolumeChoice.Auto : p.VolumeMode, Dsd = p.Dsd == DsdChoice.Pcm ? DsdChoice.Auto : p.Dsd,
        });
        if (plan.Output.Key != Here?.Key) SelectOutput(key);
        return () =>
        {
            SetEq(key, eq);
            settings.ReplayGain.Value = gain;
            EditProfile(key, p => was with { Volume = p.Volume });   // el volumen no: pudo moverse después
            if (settings.Output.Value != output && (output.Length == 0 || Connected(output) != null)) SelectOutput(output);
        };
    }

    // ------------------------------------------------------------- lo que se sabe de una salida

    private readonly Dictionary<string, Task<OutputFacts>> facts = [];

    /// <summary>Lo olvida, para volver a preguntar.</summary>
    public void ForgetFacts() => facts.Clear();

    /// <summary>Qué acepta una salida, suene o no. Se pregunta una vez, y otra si Windows avisa de un cambio.</summary>
    public async Task<OutputFacts> FactsOf(OutputDevice d)
    {
        if (!facts.TryGetValue(d.Id, out var asked))
        {
            // Al que suena no se le vuelve a preguntar: ya lo dijo al abrirse, y en exclusivo respondería que está en uso.
            var said = soundKey == d.Key && opened?.Output?.Exclusive == true && Accepted.Count > 0 ? new DeviceCaps([.. Accepted.Select(x => x.Rate).Distinct()], Accepted) : d.Kind == OutputKind.Bluetooth ? DeviceCaps.None : null;
            asked = facts[d.Id] = Off(() => new OutputFacts(engine.DeviceVolume(d.Id) is { Hardware: true }, said ?? engine.Caps(d.Id, OutputMode.Exclusive), engine.Caps(d.Id, OutputMode.Shared).Rates.FirstOrDefault()));
        }
        try
        {
            var f = await asked;
            if (f.Exclusive.Formats.Count == 0 && d.Kind != OutputKind.Bluetooth) facts.Remove(d.Id);   // estaba en uso: se vuelve a preguntar
            return f;
        }
        catch { facts.Remove(d.Id); throw; }
    }
}

/// <param name="OwnVolume">El aparato baja el volumen él mismo, sin tocar la señal (D-112).</param>
/// <param name="Exclusive">Lo que acepta en exclusivo; vacío si no se pudo preguntar (otra app lo está usando).</param>
/// <param name="MixerRate">La frecuencia del mezclador de Windows en esa salida, en Hz; 0 si no se sabe.</param>
public sealed record OutputFacts(bool OwnVolume, DeviceCaps Exclusive, int MixerRate);
