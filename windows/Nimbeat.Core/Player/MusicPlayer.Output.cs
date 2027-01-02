using Nimbeat.Diagnostics;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Player;

// Las salidas: cuál se usa, lo que recuerda cada una, abrirla, y qué pasa si se va.
//
// Ajustes › Salida guarda la elegida, o nada para seguir a Windows. Si la elegida no está conectada se usa la de Windows, y vuelve sola al conectarse, sin cortar lo que suena.
public sealed partial class MusicPlayer
{
    /// <summary>El perfil con que empieza un DAC nuevo: lo último que se usó en otro (D-121).</summary>
    private const string Template = "*";

    private IReadOnlyList<OutputDevice> outputs = [];
    private bool devicesKnown;
    private int devicesVersion;
    private StartAnswer? opened;        // cómo quedó abierta la salida
    private string soundKey = "";       // la salida donde suena la abierta
    private string bound = "";          // para cuál se pidió la música que se abre: si se va antes, queda en pausa y no se abre otra (D-343)
    private string boundNext = "";      // y la de la última que se eligió, aunque espere su turno
    private string? lostKey;            // se perdió durante una llamada: al terminar sigue sola, si esa salida volvió

    /// <summary>Las salidas conectadas, o las que había la última vez que Windows avisó.</summary>
    public IReadOnlyList<OutputDevice> Devices => outputs;
    /// <summary>Apareció o se fue una salida, cambió la de Windows, o se eligió otra.</summary>
    public event Action? OutputsChanged;
    /// <summary>Donde suena o, si no suena nada, donde sonaría. Null: no hay ninguna.</summary>
    public OutputDevice? Here { get; private set; }
    /// <summary>La elegida no está: se usa la de Windows.</summary>
    public bool Follows => settings.Output.Value.Length == 0;
    /// <summary>Lo que acepta el DAC abierto en exclusivo.</summary>
    public IReadOnlyList<PcmFormat> Accepted => opened?.Formats ?? [];
    /// <summary>Suena en exclusivo; sin nada abierto, si sonaría así.</summary>
    public bool Exclusive => running && opened?.Output is { } o ? o.Exclusive : Here is { } d && WantsExclusive(d, ProfileOf(d.Key));
    /// <summary>Solo para las mediciones y las pruebas: siempre ese modo, sin mirar el perfil.</summary>
    public OutputMode? Forced { get; set; }

    public string NameOf(OutputDevice d) => settings.OutputNames.Value.Get(d.Key, d.Name);

    // ------------------------------------------------------------- qué salidas hay

    /// <summary>Lee las salidas. Al abrir la app, y cada vez que Windows avisa de un cambio.</summary>
    public async Task ReadDevices()
    {
        var list = await Off(engine.Devices);
        devicesKnown = true;
        if (!list.SequenceEqual(outputs)) Log.Info(Area.Output, "Salidas: " + (list.Count == 0 ? "ninguna" : string.Join(" · ", list.Select(d => $"{d.Name} ({d.Kind}{(d.IsDefault ? ", la de Windows" : "")})"))));
        outputs = list;
        foreach (var d in list)
            if (d.Kind == OutputKind.Usb && settings.KnownDacs.Value.Get(d.Key, "").Length == 0) settings.KnownDacs.Value = settings.KnownDacs.Value.With(d.Key, d.Name);
        if (!running && !busy && starting == 0) SyncDevice();
        OutputsChanged?.Invoke();
        Tell();
    }

    private OutputDevice? Connected(string key) => outputs.FirstOrDefault(d => d.Key == key);
    private OutputDevice? Default => outputs.FirstOrDefault(d => d.IsDefault) ?? outputs.FirstOrDefault();

    /// <summary>Qué salida manda ahora. No se llama con una abierta: la de una canción que suena no cambia.</summary>
    private void SyncDevice()
    {
        var next = Connected(settings.Output.Value) ?? Default;
        if (next?.Key == Here?.Key) { Here = next; return; }
        Here = next;
        loudFrom = null;
        LoadEffects();
        LoadVolume();
        if (next != null) Log.Info(Area.Output, $"Salida: {next.Name} · {ProfileOf(next.Key)}");
    }

    /// <summary>Windows avisó de un cambio. Los avisos llegan de a varios: se atiende cuando se calman.</summary>
    private void DevicesMoved()
    {
        var mine = ++devicesVersion;
        facts.Clear();
        Launch(async () =>
        {
            await Wait(250);
            if (mine != devicesVersion) return;
            var wasDefault = Default?.Key;
            await ReadDevices();
            if (running && Connected(soundKey) == null)
            {
                if (coming != null) LoseComing(); else OutputLost(outputId, "Windows dice que ya no está", GoneText(soundKey), gone: true);
            }
            else if (!running && OnItsWay && Playing && (bound.Length > 0 && Connected(bound) == null || starting > 0 && boundNext.Length > 0 && Connected(boundNext) == null)) LoseComing();
            // Cambiar la salida en Windows mueve también a Nimbeat, si no se eligió una aquí: es lo que hacen todas las apps.
            else if (running && Follows && Default is { } d && d.Key != wasDefault && d.Key != soundKey) MoveTo(d.Key);
        });
    }

    private string GoneText(string key) => key.StartsWith("usb:", StringComparison.Ordinal) ? Tx.pl_dac_disconnected : Tx.pl_android_out_gone;

    /// <summary>Suena en otra salida, desde el mismo punto; en pausa, sigue en pausa. Vacío: la de Windows.</summary>
    public void SelectOutput(string key)
    {
        if (key.Length > 0 && Connected(key) == null) return;
        settings.Output.Value = key;
        OutputsChanged?.Invoke();
        MoveTo(key.Length > 0 ? key : Default?.Key ?? "");
    }

    private void MoveTo(string key) => Launch(() => Swapping(async () =>
    {
        if (running ? key == soundKey : key == Here?.Key) return;
        var (song, at, had, sounds) = (now, Position, running || suspended, running && !gate.Paused);
        busy = sounds;
        openingAt = at;
        if (running) await StopLocked();
        SyncDevice();
        bound = Here?.Key ?? "";
        OutputsChanged?.Invoke();
        if (!had || song == null) return;
        if (sounds) await FullStart(song, at); else ParkAt(song, at);
    }));

    // ------------------------------------------------------------- lo que recuerda cada una

    /// <summary>Los ajustes de una salida. Un DAC nuevo empieza con los del último, salvo el permiso de quitar bits, que es de cada uno (D-292).</summary>
    public OutputProfile ProfileOf(string key)
    {
        var all = settings.OutputProfiles.Value;
        if (all.Has(key)) return all.Get(key, new());
        return key.StartsWith("usb:", StringComparison.Ordinal) ? all.Get(Template, new()) with { ReduceBits = false, Balance = 0, Crossfeed = 0 } : new();
    }

    private void Store(string key, OutputProfile p)
    {
        var all = settings.OutputProfiles.Value.With(key, p);
        settings.OutputProfiles.Value = key.StartsWith("usb:", StringComparison.Ordinal) ? all.With(Template, p) : all;
    }

    /// <summary>Cambia los ajustes de una salida, conectada o no. En la que suena valen en el acto: si cambia cómo se abre, se reabre en el mismo punto.</summary>
    public void EditProfile(string key, Func<OutputProfile, OutputProfile> change)
    {
        var was = ProfileOf(key);
        var next = change(was);
        if (next == was) return;
        Store(key, next);
        if (key != Here?.Key) { Tell(); return; }
        if (next.VolumeMode != was.VolumeMode) loudFrom = null;
        Log.Info(Area.Output, $"Ajustes de la salida: {next}");
        var dsd = running && now is { } s && formats.GetValueOrDefault(s.Key)?.IsDsd == true;
        var reopen = running && Here is { } d && (next.Mode != was.Mode && WantsExclusive(d, next) != (opened?.Output?.Exclusive == true)   // en Automático pudo quedar en Compartido
            || opened?.Output?.Exclusive == true && dsd && (next.Dsd != was.Dsd || (next.VolumeMode == VolumeChoice.Software) != (was.VolumeMode == VolumeChoice.Software)));
        volume = next.Volume;
        if (next.Balance != was.Balance || next.Crossfeed != was.Crossfeed) LoadEffects();
        if (reopen) Reopen("Cambió cómo se abre la salida");
        else if (running) { SetUpVolume(); PushVolume(); }
        Tell();
    }

    /// <summary>Olvida un DAC que no está en uso: su nombre y sus ajustes. Si sigue conectado, empieza de cero. Devuelve cómo deshacerlo.</summary>
    public Action Forget(string key)
    {
        if (key == Here?.Key) return () => { };
        var was = (settings.KnownDacs.Value.Get(key, ""), settings.OutputNames.Value.Get(key, ""), settings.OutputProfiles.Value.Has(key) ? ProfileOf(key) : null, settings.Equalizers.Value.Get(key, ""));
        settings.KnownDacs.Value = settings.KnownDacs.Value.Without(key);
        settings.OutputNames.Value = settings.OutputNames.Value.Without(key);
        settings.OutputProfiles.Value = settings.OutputProfiles.Value.Without(key);
        settings.Equalizers.Value = settings.Equalizers.Value.Without(key);
        if (Connected(key) is { } still) settings.KnownDacs.Value = settings.KnownDacs.Value.With(key, still.Name);
        OutputsChanged?.Invoke();
        return () =>
        {
            var (name, mine, profile, eq) = was;
            if (name.Length > 0) settings.KnownDacs.Value = settings.KnownDacs.Value.With(key, name);
            if (mine.Length > 0) settings.OutputNames.Value = settings.OutputNames.Value.With(key, mine);
            if (profile != null) settings.OutputProfiles.Value = settings.OutputProfiles.Value.With(key, profile);
            if (eq.Length > 0) settings.Equalizers.Value = settings.Equalizers.Value.With(key, eq);
            OutputsChanged?.Invoke();
        };
    }

    /// <summary>Cambia el nombre con que se ve una salida; vacío, el suyo.</summary>
    public void Rename(string key, string name)
    {
        name = name.Trim();
        settings.OutputNames.Value = name.Length == 0 ? settings.OutputNames.Value.Without(key) : settings.OutputNames.Value.With(key, name[..Math.Min(40, name.Length)]);
        OutputsChanged?.Invoke();
        Tell();
    }

    /// <summary>En Automático, un DAC USB va en exclusivo y lo demás por el mezclador, para que las otras apps sigan sonando (D-357).</summary>
    private bool WantsExclusive(OutputDevice d, OutputProfile p) => Forced is { } f ? f == OutputMode.Exclusive : p.Mode == OutputChoice.Exclusive || p.Mode == OutputChoice.Auto && d.Kind == OutputKind.Usb;

    private void Reopen(string why) => Launch(() => Swapping(async () =>
    {
        if (!running || now is not { } song) return;
        var at = live.Position;
        Log.Info(Area.Output, why + ": se reabre en el mismo punto");
        busy = true;
        openingAt = at;
        bound = soundKey;
        await StopLocked();
        await FullStart(song, at);
    }));

    // ------------------------------------------------------------- abrirla

    /// <summary>La salida para la que se pidió la música ya no está: avisa, y no se abre otra.</summary>
    private bool BoundGone()
    {
        if (Forced == OutputMode.Silent || bound.Length == 0 || Connected(bound) != null) return false;
        Fail(GoneText(bound));
        return true;
    }

    /// <summary>Prepara el motor para la canción y abre la salida, callada. En su turno.</summary>
    private async Task<bool> StartOutput(Song song, SongFormat f, double at)
    {
        if (bound != (Here?.Key ?? "")) SyncDevice();   // se fue y volvió mientras se abría el archivo
        live = new(at, f.Seconds);
        gate.Arm();   // la suelta Began
        engine.Dsp(effects.Config());
        engine.ReplayGain(ReplayGainNumber, -settings.UntaggedDb.Value, settings.PreventClipping.Value);
        lastCut = -1;
        nextQueuedFor = nextAsked = 0;
        nextTry.Clear();
        GaplessNext = null;
        if (BoundGone()) return false;
        if (Forced == OutputMode.Silent) return await OpenDevice(SilentDevice, f, OutputMode.Silent) is { } silent && await Began(silent, SilentDevice);
        if (Here is not { } device) { Fail(Tx.out_none); return false; }
        var auto = Forced == null && ProfileOf(device.Key).Mode == OutputChoice.Auto;
        var exclusive = WantsExclusive(device, ProfileOf(device.Key));
        var a = await OpenDevice(device, f, exclusive ? OutputMode.Exclusive : OutputMode.Shared, last: !(exclusive && auto));
        if (a == null && exclusive && auto && opened is { Reason: not ("gone" or "timeout" or "cancelled") })
        {
            // Automático hace sonar la canción: lo que no se puede en exclusivo va por el mezclador, y se dice por qué.
            var why = Explain(opened, device);
            a = await OpenDevice(device, f, OutputMode.Shared);
            if (a != null) Say(Tx.out_auto_shared(why));
        }
        return a != null && await Began(a, device);
    }

    private static readonly OutputDevice SilentDevice = new("", "silent", "—", OutputKind.Speakers, true);

    /// <summary>Abre la salida en ese modo, callada. Null si no se pudo; el motivo queda en <see cref="opened"/> y, si es el último intento, se dice.</summary>
    private async Task<StartAnswer?> OpenDevice(OutputDevice device, SongFormat f, OutputMode mode, bool last = true)
    {
        // Pasar a Software (o salir) mientras se abre un DSD cambia cómo se envía: se vuelve a preparar, todavía callada (D-340).
        while (true)
        {
            var p = ProfileOf(device.Key);
            deviceVolume = mode == OutputMode.Exclusive ? await Off(() => engine.DeviceVolume(device.Id)) : null;
            if (mode == OutputMode.Exclusive && deviceVolume is { Hardware: true } v && !settings.OutputProfiles.Value.Has(device.Key)) AdoptVolume(device, v);
            DsdReason = mode != OutputMode.Exclusive ? null : effects.Active && settings.DsdProcessing.Value == DsdProcessing.Pcm ? DsdWhy.Effects
                : p.VolumeMode == VolumeChoice.Software ? DsdWhy.Volume : p.Dsd == DsdChoice.Pcm ? DsdWhy.Chosen : device.Kind != OutputKind.Usb ? DsdWhy.Device : null;
            var request = new StartRequest(device.Id, mode, DsdReason != null, p.ReduceBits, Processes(p));
            gate.Connected(++connection);
            heldId = device.Id;
            var began = Now();
            var a = opened = await Off(() => engine.Start(request));
            if (a.Output is { } o)
            {
                if (f.IsDsd && mode == OutputMode.Exclusive && (p.VolumeMode == VolumeChoice.Software) != (ProfileOf(device.Key).VolumeMode == VolumeChoice.Software)) continue;
                if (a.DsdToPcm && mode == OutputMode.Exclusive) DsdReason ??= DsdWhy.Device;
                Signal = a.Signal;
                Log.Info(Area.Output, $"Abierta en {Now() - began} ms: {o}" + (a.Formats.Count > 0 ? " · acepta " + string.Join(", ", a.Formats.GroupBy(x => x.Bits).OrderBy(g => g.Key).Select(g => $"{g.Key} bits hasta {g.Max(x => x.Rate)} Hz")) : ""));
                return a;
            }
            var why = $"No se abrió {device.Name} ({mode}) con {f.Label}: {a.Error} (motivo: {a.Reason}{(a.Need > 0 ? $", pide {a.Need} bits a {a.Rate} Hz y llega a {a.Here}" : "")})";
            if (!last) { Log.Warn(Area.Output, why); return null; }
            await Quiet();
            Fail(Explain(a, device), why, Area.Output);
            return null;
        }
    }

    /// <summary>«16 bits hasta 48 kHz, 24 bits hasta 384 kHz».</summary>
    private static string FormatsText(IReadOnlyList<PcmFormat> formats) => string.Join(", ", formats.GroupBy(x => x.Bits).OrderBy(g => g.Key).Select(g => Tx.pl_dac_offer(g.Key, Fmt.KHz(g.Max(x => x.Rate)))));

    /// <summary>Por qué no se abrió, en palabras simples y con lo que se puede hacer.</summary>
    private string Explain(StartAnswer a, OutputDevice d) => a.Reason switch
    {
        "bits" => Tx.pl_dac_no_bits(a.Need, Fmt.KHz(a.Rate), a.Here, FormatsText(a.Formats), Tx.dac_reduce_bits),
        "noPcm" => Tx.pl_dac_no_pcm,
        "noRate" => Tx.pl_file_unreadable,
        "gone" => GoneText(d.Key),
        _ => OutputTrouble(a.Reason),
    };

    private static string OutputTrouble(string reason) => reason switch
    {
        "busy" => Tx.out_busy, "forbidden" => Tx.out_forbidden, "format" => Tx.out_format, "timeout" => Tx.out_timeout, "gone" => Tx.pl_android_out_gone, "cancelled" => Tx.out_cancelled,
        _ => Tx.out_failed,
    };

    /// <summary>La salida ya está abierta y callada: se aplica el volumen y recién ahí se suelta la música (D-288).</summary>
    private async Task<bool> Began(StartAnswer a, OutputDevice d)
    {
        outputId++;
        soundKey = d.Key;
        lostKey = null;
        running = true;
        decoderAt = now?.Key ?? 0;
        Stats = new EngineStats(decoderAt, live.Position, live.Duration) { Output = a.Output, Heard = a.Signal };
        // Pausa, Detener o una llamada llegaron mientras esperaba su turno o se abría: mandan.
        if (!Wanted) SetPaused(true);
        SetUpVolume();
        await ApplyVolume();
        await LetSound();
        if (gate.Paused) SetPaused(true);   // abierta en pausa: cuenta la pausa larga
        Remember?.Invoke(false);
        Follow();
        Tell();
        return true;
    }

    // ------------------------------------------------------------- una salida que se pierde (D-343)

    /// <summary>
    /// La salida dejó de servir. Los avisos (Windows, el motor) llegan en cualquier orden: vale el primero, y los demás ya no encuentran nada sonando.
    /// </summary>
    private void OutputLost(int id, string what, string notice, bool gone) => Launch(() => Swapping(async () => { if (running && id == outputId) await Lose(what, notice, gone); }));

    /// <summary>
    /// Guarda la canción y el punto, y la deja en pausa ahí. No salta a otra salida. Si la que se perdió sigue conectada (cambió su formato en Windows, el PC despertó, un error
    /// pasajero), se reabre una vez en el mismo punto. En su turno.
    /// </summary>
    private async Task Lose(string what, string notice, bool gone)
    {
        var (key, call) = (soundKey, resumeAfterCall);
        var sounded = !gate.Paused;
        var (again, elsewhere) = (sounded && comeback.MayTry, sounded && !settings.PauseOnDisconnect.Value);
        // Lo que se oía, según el motor: pudo encadenar otra recién.
        var s = await Off(engine.Stats);
        var song = jumpTarget == 0 ? Find(s.Track) ?? now : now;
        var at = jumpTarget == 0 && s.Output != null ? s.Position : live.Position;
        Log.Warn(Area.Output, $"Salida perdida en {Fmt.Time(at)}: {what}{(again ? "; se mira si sigue ahí" : sounded ? "" : "; ya estaba en pausa")}");
        busy = again || elsewhere;
        openingAt = at;
        await StopLocked();
        if (song == null) return;
        ParkAt(song, at);
        lostKey = call ? key : null;
        bound = "";   // ya se sabe que no está: el aviso de Windows, que llega después, no es otra pérdida
        if (again || elsewhere)
        {
            await Wait(Comeback.SettleMs);
            await ReadDevices();
            var there = Connected(key) != null;
            if (!halted && starting == 0 && (there ? again : elsewhere && Default != null))
            {
                if (there) comeback.Tried();
                SyncDevice();
                if (!there || Here?.Key == key)   // con «Pausar al desconectar» apagado, sigue en la salida de Windows
                {
                    bound = Here!.Key;
                    var point = resumeAt;   // pudo moverse mientras tanto
                    if (await OpenSong(song, point) == Opening.Started) { Log.Info(Area.Output, $"Sigue en {Here.Name}, en el mismo punto, {Fmt.Time(point)}"); return; }
                    NotStarted(attemptedSong ?? song, point);
                }
            }
        }
        Fail(notice, gone ? null : "La salida se cayó: " + what, Area.Output);   // que la desconecten no es un error
    }

    /// <summary>
    /// Se desconectó la salida mientras llegaba la canción elegida. Lo mismo que si sonara: la anterior calla en el acto y la elegida queda en pausa en su punto, sin pasar a
    /// otra salida ni sonar sola si la de antes vuelve.
    /// </summary>
    private void LoseComing()
    {
        var notice = GoneText(bound.Length > 0 ? bound : boundNext);
        Pause("se desconectó la salida mientras se abría otra canción");
        Fail(silenceNotice = notice);
    }
}
