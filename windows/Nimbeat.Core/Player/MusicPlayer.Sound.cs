using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>Qué mueve la barra de volumen con la salida abierta.</summary>
public enum VolumeControl
{
    /// <summary>Nada abierto: se aplica al sonar.</summary>
    None,
    /// <summary>El aparato (D-112): Nimbeat no toca la señal.</summary>
    Hardware,
    /// <summary>Nimbeat, en 64 bits con dither.</summary>
    Software,
    /// <summary>Nada puede bajarlo desde el PC: suena al máximo del DAC, que tiene su perilla.</summary>
    Fixed,
}

/// <summary>Por qué un DSD va convertido a PCM en exclusivo.</summary>
public enum DsdWhy { Effects, Volume, Chosen, Device }

// El volumen (D-26, D-288, D-340), lo que se le hace al sonido (D-126) y la ruta de señal (D-73, D-291).
public sealed partial class MusicPlayer
{
    /// <summary>La barra va de −60 dB a 0 dB, y abajo del todo, silencio.</summary>
    public const double RangeDb = 60;
    public static double DbOf(double volume) => RangeDb * (volume - 1);
    private static double GainOf(double volume) => volume <= 0 ? 0 : Math.Pow(10, DbOf(volume) / 20);

    private double volume = 1;
    private int connection;
    private string heldId = "";             // el dispositivo abierto
    private DeviceVolume? deviceVolume;     // su volumen, si se abrió en exclusivo
    private double? before;                 // los dB que tenía cuando Nimbeat lo tomó: al soltarlo, vuelven
    private double? ordered;                // lo último que Nimbeat le pidió
    private double? loudFrom;               // la barra con la que se confirmó que este DAC suene a tope; más abajo ya no vale

    // ------------------------------------------------------------- volumen

    /// <summary>La barra de la salida de ahora, de 0 a 1. Al moverla, deja de estar en silencio.</summary>
    public double Volume
    {
        get => volume;
        set
        {
            volume = Math.Clamp(value, 0, 1);
            Muted = false;
            if (volume < (loudFrom ?? 0)) loudFrom = null;
            if (Here is { } d && ProfileOf(d.Key).Volume != volume) Store(d.Key, ProfileOf(d.Key) with { Volume = volume });
            PushVolume();
            Tell();
        }
    }
    public bool Muted { get; private set; }
    public VolumeControl VolumeControl { get; private set; }
    /// <summary>El volumen es fijo y no hay nada que mover: suena al máximo. En 0, o mientras se pregunta, la barra sí se mueve.</summary>
    public bool VolumeStuck => VolumeControl == VolumeControl.Fixed && volume > 0 && LoudAsk == null;
    /// <summary>
    /// La canción está en pausa porque sonaría al máximo (D-340): es el otro modo de volumen que se ofrece. <see cref="PlaySofter"/> lo usa y <see cref="PlayLoud"/> confirma que
    /// suene así.
    /// </summary>
    public VolumeChoice? LoudAsk { get; private set; }

    public void ToggleMute()
    {
        if (!Muted && volume <= 0) { Volume = 0.5; return; }   // en 0, quitar el silencio es subirlo
        Muted = !Muted;
        PushVolume();
        Tell();
    }

    private void LoadVolume() => volume = Here is { } d ? ProfileOf(d.Key).Volume : 1;

    /// <summary>La primera vez en un DAC con volumen propio, la barra parte donde el DAC está: si no, lo pondría al máximo de golpe.</summary>
    private void AdoptVolume(OutputDevice d, DeviceVolume v)
    {
        volume = Math.Clamp(1 + v.Db / RangeDb, 0, 1);
        Store(d.Key, ProfileOf(d.Key) with { Volume = volume });
        Log.Info(Area.Output, $"Primera vez en {d.Name}: su volumen está en {v.Db:0.#} dB, y de ahí parte la barra");
    }

    /// <summary>
    /// El volumen no se puede bajar, la barra pide menos que el máximo y nadie confirmó que suene así. Con la barra en 0 no hay nada que preguntar: calla.
    /// </summary>
    private bool TooLoud => VolumeControl == VolumeControl.Fixed && volume > 0 && volume < (loudFrom ?? 1) && !Muted;

    private void SetUpVolume()
    {
        var (o, p) = (opened?.Output, Here is { } d ? ProfileOf(d.Key) : new());
        var (hardware, pcm) = (deviceVolume is { Hardware: true }, Signal?.Dop != true);
        VolumeControl = o == null ? VolumeControl.None : !o.Exclusive ? VolumeControl.Software : p.VolumeMode switch
        {
            VolumeChoice.Dac => hardware ? VolumeControl.Hardware : VolumeControl.Fixed,
            VolumeChoice.Software => pcm ? VolumeControl.Software : VolumeControl.Fixed,
            _ => hardware ? VolumeControl.Hardware : pcm ? VolumeControl.Software : VolumeControl.Fixed,
        };
    }

    private void PushVolume() => Launch(ApplyVolume);   // en el acto; solo espera al DAC

    private async Task ApplyVolume()
    {
        var silent = volume <= 0 || Muted;
        switch (VolumeControl)
        {
            case VolumeControl.Software: await gate.Digital(GainOf(volume), lift: ordered < before ? before : null, mute: silent); break;
            case VolumeControl.Hardware: await gate.Dac(volume <= 0 ? -200 : DbOf(volume), mute: silent); break;
            case VolumeControl.Fixed when TooLoud && running: AskLoud(); break;
            case VolumeControl.Fixed:
                if (LoudAsk != null) ClearSilenceNotice();   // la barra se movió a 0 o al 100 %: ya no hay nada que preguntar
                await gate.Digital(1, mute: silent || TooLoud);
                break;
        }
    }

    /// <summary>En pausa, con un aviso que ofrece bajar el volumen de otra forma o confirmar. No toca la ganancia.</summary>
    private void AskLoud()
    {
        gate.Block();
        var mode = Here is { } d ? ProfileOf(d.Key).VolumeMode : VolumeChoice.Auto;
        if (mode == VolumeChoice.Software) return;   // un DSD que empezó antes de elegir Software: ya se reabre convertido
        resumeAfterCall = false;
        SetPaused(true);
        var first = LoudAsk == null;
        // En Automático solo pasa con DSD sin convertir (D-26): lo que lo baja es Software.
        LoudAsk = mode == VolumeChoice.Dac && Signal?.Dop != true ? VolumeChoice.Auto : VolumeChoice.Software;
        Problem = silenceNotice = Signal?.Dop == true ? Tx.pl_loud_dsd : Tx.pl_loud_dac;
        if (first) { Note("En pausa: sonaría al máximo del DAC"); Asked?.Invoke(); }
        Tell();
    }

    /// <summary>Confirma que suene al máximo del DAC. Vale hasta cambiar de salida o de modo de volumen, o bajar la barra.</summary>
    public void PlayLoud()
    {
        if (LoudAsk == null) return;
        loudFrom = volume;
        Note("Se confirmó que suene al máximo del DAC");
        if (running) PushVolume();
        Resume();
    }

    /// <summary>Cambia al modo de volumen que ofrece el aviso y sigue la canción.</summary>
    public void PlaySofter()
    {
        if (LoudAsk is not { } mode || Here is not { } d) return;
        LoudAsk = null;
        halted = interrupted = false;   // la reapertura no pasa por Resume, que es quien lo borra
        var reopens = running && Signal?.Dop == true;
        EditProfile(d.Key, p => p with { VolumeMode = mode });
        if (!reopens) Resume();   // con DSD, la reapertura ya la hace sonar
    }

    // Lo que la puerta le hace al motor.
    void SoundGate.IOut.Silence(bool on) { if (engineUsed) engine.Pause(on); }
    void SoundGate.IOut.Gain(double gain) => engine.Volume(gain);
    void SoundGate.IOut.Mute(bool on) { if (engineUsed) engine.Mute(on); }
    Task SoundGate.IOut.Heard() => Wait(200);   // una rampa de 10 ms, hasta 100 ms de búfer, y margen
    async Task<bool> SoundGate.IOut.Order(int mine, double db)
    {
        var id = heldId;
        if (mine != connection) return false;
        before ??= deviceVolume?.Db;
        ordered = db;
        var ok = await Off(() => engine.SetDeviceVolume(id, db));
        Log.Info(Area.Output, $"Volumen del DAC a {db:0.#} dB{(ok ? "" : ": no lo aceptó")}");
        return ok;
    }
    void SoundGate.IOut.Refused()
    {
        if (stopping) return;   // ya se pidió Detener: no hay nada que avisar
        resumeAfterCall = false;
        SetPaused(true);
        Fail(Tx.pl_volume_refused, "El DAC no aceptó el volumen: pausa, para no sonar al máximo", Area.Output);
        silenceNotice = Problem;
    }

    /// <summary>Al soltar el DAC, su volumen vuelve a como estaba: es el mismo de Windows, y las demás apps lo usan.</summary>
    private async Task GiveVolumeBack()
    {
        if (before is not { } db) return;
        (before, ordered) = (null, null);
        var id = heldId;
        await Off(() => engine.SetDeviceVolume(id, db));
    }

    /// <summary>Las teclas de volumen del teclado mueven el del DAC también en exclusivo: la barra las sigue.</summary>
    private async Task FollowDeviceVolume()
    {
        if (VolumeControl != VolumeControl.Hardware || ordered is not { } was || !gate.Agreed) return;
        var id = heldId;
        if (await Off(() => engine.DeviceVolume(id)) is not { } v || ordered != was || VolumeControl != VolumeControl.Hardware || volume <= 0) return;
        var expected = Math.Clamp(was, v.MinDb, Math.Max(v.MinDb, Math.Min(0, v.MaxDb)));
        if (Math.Abs(v.Db - expected) <= Math.Max(1, v.StepDb * 1.5)) return;
        (ordered, before) = (v.Db, v.Db);
        volume = Math.Clamp(1 + v.Db / RangeDb, 0, 1);
        if (Here is { } d) Store(d.Key, ProfileOf(d.Key) with { Volume = volume });
        Tell();
    }

    // ------------------------------------------------------------- ecualizador, crossfeed, balance y ReplayGain

    private SoundEffects effects = new(EqSettings.Initial, 0, 0);

    /// <summary>Lo que Nimbeat le hace al sonido de la salida de ahora. Cada salida tiene lo suyo (D-63).</summary>
    public SoundEffects Effects => effects;

    /// <summary>El ecualizador de una salida, y cambiarlo: suena al instante (el motor funde la curva en 20 ms).</summary>
    public EqSettings EqOf(string key)
    {
        var json = settings.Equalizers.Value.Get(key, "");
        if (eqRead.TryGetValue(key, out var known) && known.Json == json) return known.Eq;
        return (eqRead[key] = (json, Eq.Read(json))).Eq;
    }
    private readonly Dictionary<string, (string Json, EqSettings Eq)> eqRead = [];   // las pantallas lo miran varias veces por segundo
    public void SetEq(string key, EqSettings eq) => settings.Equalizers.Value = settings.Equalizers.Value.With(key, Eq.Write(eq));

    /// <summary>Los presets guardados por la persona. Los incluidos están en <see cref="Eq.BuiltIn"/>.</summary>
    public IReadOnlyList<EqPreset> Presets
    {
        get
        {
            var json = settings.EqualizerPresets.Value;
            if (presetsRead.Json != json) presetsRead = (json, Eq.ReadPresets(json));
            return presetsRead.All;
        }
    }
    private (string Json, IReadOnlyList<EqPreset> All) presetsRead = ("", []);
    /// <summary>Los incluidos y los propios, en ese orden.</summary>
    public IEnumerable<EqPreset> AllPresets => Eq.BuiltIn.Concat(Presets);
    /// <summary>Guarda un preset; otro con el mismo nombre se reemplaza.</summary>
    public void SavePreset(EqPreset p)
    {
        var all = Presets.ToList();
        if (all.FindIndex(x => x.Name == p.Name) is >= 0 and var i) all[i] = p; else all.Add(p);
        settings.EqualizerPresets.Value = Eq.WritePresets(all);
    }
    /// <summary>Lo saca de la lista. Las salidas que lo usan siguen sonando igual. Devuelve cómo deshacerlo.</summary>
    public Action DeletePreset(string name)
    {
        var all = settings.EqualizerPresets.Value;
        settings.EqualizerPresets.Value = Eq.WritePresets(Presets.Where(p => p.Name != name));
        return () => settings.EqualizerPresets.Value = all;
    }
    /// <summary>Le cambia el nombre, también en las salidas que lo usan. False si ya hay otro que se llama así.</summary>
    public bool RenamePreset(string name, string to)
    {
        if (name == to) return true;
        if (AllPresets.Any(p => p.Name == to)) return false;
        settings.EqualizerPresets.Value = Eq.WritePresets(Presets.Select(p => p.Name == name ? p with { Name = to } : p));
        var each = settings.Equalizers.Value;
        foreach (var (key, _) in each) if (EqOf(key) is var e && e.Base == name) each = each.With(key, Eq.Write(e with { Base = to, Preset = e.Preset with { Name = to } }));
        settings.Equalizers.Value = each;
        return true;
    }

    private void LoadEffects()
    {
        var was = effects;
        var p = Here is { } d ? ProfileOf(d.Key) : new();
        effects = new(Here is { } x ? EqOf(x.Key) : EqSettings.Initial, p.Balance / 50, p.Crossfeed);
        if (effects != was) EffectsChanged(was);
    }

    private bool Convert(SoundEffects e) => e.Active && settings.DsdProcessing.Value == DsdProcessing.Pcm;

    private void EffectsChanged(SoundEffects was)
    {
        if (!engineUsed || !running) return;
        engine.Dsp(effects.Config());
        // DSD sonando por DoP: si ahora hay que procesarlo (o deja de hacer falta), se reabre en el mismo punto.
        var dsd = opened?.Output?.Exclusive == true && now is { } s && formats.GetValueOrDefault(s.Key)?.IsDsd == true;
        if (dsd && Convert(effects) != (DsdReason == DsdWhy.Effects)) Reopen("El DSD cambia de forma por el ecualizador");
        Tell();
    }

    /// <summary>Nimbeat va a cambiar las muestras (D-341). Se mira al abrir el DAC; mover la barra o encender algo después no reabre la salida.</summary>
    private bool Processes(OutputProfile p) => p.VolumeMode == VolumeChoice.Software || p.VolumeMode == VolumeChoice.Auto && deviceVolume is not { Hardware: true }
        || effects.Active || settings.ReplayGain.Value != ReplayGainMode.Off;

    /// <summary>0 apagado, 1 canción, 2 álbum: lo que entiende el motor. En automático, el del álbum si suena uno en orden.</summary>
    private int ReplayGainNumber => settings.ReplayGain.Value switch { ReplayGainMode.Off => 0, ReplayGainMode.Track => 1, ReplayGainMode.Album => 2, _ => AlbumInOrder ? 2 : 1 };

    public bool AlbumInOrder => !Shuffled && queue.Count > 1 && queue[0].Album.Length > 0 && queue.TrueForAll(s => s.Album == queue[0].Album);

    private void PushReplayGain()
    {
        if (!engineUsed) return;
        engine.ReplayGain(ReplayGainNumber, -settings.UntaggedDb.Value, settings.PreventClipping.Value);   // el motor informa enseguida la ganancia de la que se oye
        Tell();
    }

    // ------------------------------------------------------------- la ruta de señal

    /// <summary>Lo que el motor le hace a la canción que se oye (D-291).</summary>
    public Signal? Signal { get; private set; }
    /// <summary>Por qué el DSD va convertido a PCM, si va así en exclusivo.</summary>
    public DsdWhy? DsdReason { get; private set; }
    /// <summary>El análisis de la que suena: si es MQA. Se guarda en la biblioteca; si ya estaba, se ve desde el principio.</summary>
    public Analysis? Mqa { get; private set; }
    private int analysisOf;
    /// <summary>Lee el análisis guardado de una copia. Lo pone la app.</summary>
    public Func<Song, Task<Analysis?>>? KnownAnalysis { get; set; }

    private void LoadAnalysis(Song song)
    {
        (Mqa, analysisOf) = (null, song.Key);
        if (KnownAnalysis is { } read && song.Copy != null) Launch(async () => { if (await read(song) is { } a && analysisOf == song.Key) Mqa ??= a; });
    }

    private void OnAnalysis(int track, Analysis a)
    {
        if (track != analysisOf || a == Mqa || Find(track) is not { } song) return;
        Mqa = a;
        Analyzed?.Invoke(song, a);
    }

    /// <summary>La ruta de lo que se oye, en seis pasos; null si no hay una salida abierta.</summary>
    public SignalPath? Path => running && coming == null && now is { } s && formats.GetValueOrDefault(s.Key) is { } f && Signal is { } g && opened?.Output is { } o
        ? SignalPath.Of(new(s, f, g, o, Here is { } d ? NameOf(d) : o.Device, Here?.Kind ?? OutputKind.Speakers, VolumeControl, volume, Muted, effects, settings.ReplayGain.Value != ReplayGainMode.Off, DsdReason, Mqa, Stats?.Clips ?? 0)) : null;
}
