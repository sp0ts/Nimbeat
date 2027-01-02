using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>De qué está hecho el reproductor. Las pruebas cambian las piezas.</summary>
/// <param name="Online">Hay conexión a internet.</param>
public sealed record PlayerParts(IPlayerEngine Engine, ISongLoader Songs, AppSettings Settings, TimeProvider Clock, IBackground Background, Func<bool> Online);

/// <summary>
/// El reproductor: la cola, la salida, el volumen y lo que suena. Porta la lógica de <c>Player.kt</c> que vale en Windows; los comentarios remiten a sus decisiones.
/// <para>Todo se usa desde un solo hilo, el de la interfaz, y nada lo hace esperar: lo que tarda corre en <see cref="IBackground"/>. Las órdenes que tocan la salida van de a una
/// (<see cref="InTurn"/>), pero Pausa y Detener callan en el acto, también lo que se está abriendo.</para>
/// <para>Está repartido por temas: aquí, las órdenes y el arranque de una canción; <c>MusicPlayer.Queue.cs</c>, la cola y la que sigue; <c>MusicPlayer.Output.cs</c>, las salidas
/// y sus ajustes; <c>MusicPlayer.Sound.cs</c>, el volumen, el ecualizador, ReplayGain y la ruta.</para>
/// </summary>
public sealed partial class MusicPlayer : SoundGate.IOut
{
    private const int PollMs = 250;

    private readonly IPlayerEngine engine;
    private readonly ISongLoader songs;
    private readonly AppSettings settings;
    private readonly IBackground back;
    private readonly TimeProvider clock;
    private readonly Func<bool> online;
    private readonly SoundGate gate;
    private readonly SynchronizationContext? home = SynchronizationContext.Current;
    private readonly SemaphoreSlim turn = new(1, 1);   // una operación del motor a la vez: abrir, saltar, avanzar, cerrar

    public MusicPlayer(PlayerParts parts)
    {
        (engine, songs, settings, clock, back, online) = parts;
        gate = new SoundGate(this);
        nextTry = new(Now);
        comeback = new(Now);
        engine.DevicesChanged += () => OnHome(DevicesMoved);
        settings.ReplayGain.Changed += PushReplayGain;
        settings.UntaggedDb.Changed += PushReplayGain;
        settings.PreventClipping.Changed += PushReplayGain;
        settings.DsdProcessing.Changed += () => EffectsChanged(effects);
        settings.Equalizers.Changed += LoadEffects;
        settings.LongPauseMinutes.Changed += () => { if (running && gate.Paused) SetPaused(true); };   // vuelve a contar con el nuevo tiempo
        settings.Repeat.Changed += () => { Relink(); Tell(); };
    }

    private long Now() => clock.GetTimestamp() * 1000 / clock.TimestampFrequency;
    private Task Wait(int ms, CancellationToken stop = default) => Task.Delay(TimeSpan.FromMilliseconds(ms), clock, stop);
    private void OnHome(Action act) { if (home == null) act(); else home.Post(_ => act(), null); }
    private Task<T> Off<T>(Func<T> work) => back.Run(work);
    private Task Off(Action work) => back.Run(() => { work(); return true; });

    // ------------------------------------------------------------- lo que se ve

    /// <summary>Varias veces por segundo mientras suena, y con cualquier cambio: el avance, la pausa, el volumen, la salida, la ruta.</summary>
    public event Action? Changed;
    /// <summary>Otra canción, o cambió la cola.</summary>
    public event Action? SongChanged;
    /// <summary>Algo que decirle a la persona una vez, en palabras simples. El dato: si es un problema.</summary>
    public event Action<string, bool>? Said;
    /// <summary>La música quedó en pausa porque sonaría al máximo del DAC (D-340): hay que preguntar. Ver <see cref="LoudAsk"/>.</summary>
    public event Action? Asked;
    /// <summary>Una canción de la biblioteca se escuchó: sonó 30 s, o la mitad si es más corta.</summary>
    public event Action<Song>? Listened;
    /// <summary>El motor terminó de analizar una canción (D-140).</summary>
    public event Action<Song, Analysis>? Analyzed;
    /// <summary>Hay que guardar dónde va la cola. El dato: también cambió la cola misma.</summary>
    public event Action<bool>? Remember;

    /// <summary>Suena, o está por sonar: lo que muestran los botones. No cuenta la pausa, tampoco la de una canción que se está abriendo.</summary>
    public bool Playing => running && !gate.Paused || (busy || starting > 0) && Wanted;
    /// <summary>La que se ve: la elegida, desde que se la elige, aunque todavía se abra.</summary>
    public Song? Current => coming ?? now;
    public SongFormat? Format => Current is { } s ? formats.GetValueOrDefault(s.Key) : null;
    public double Position => coming != null ? comingAt : running ? live.Position : busy && !suspended ? openingAt : suspended ? resumeAt : 0;
    public double Duration => coming == null && running && live.Duration > 0 ? live.Duration : Format?.Seconds is > 0 and var s ? s : Current?.Seconds ?? 0;
    public EngineStats? Stats { get; private set; }
    /// <summary>Por qué no suena, o null. Se va cuando algo vuelve a sonar.</summary>
    public string? Problem { get; private set; }
    /// <summary>Terminó la cola.</summary>
    public bool Ended { get; private set; }
    /// <summary>La siguiente ya está lista: se encadena sin pausa (true) o hay que reabrir la salida (false). Null: todavía no.</summary>
    public bool? GaplessNext { get; private set; }

    // ------------------------------------------------------------- por dentro

    /// <summary>Cómo terminó un intento de abrir una canción.</summary>
    private enum Opening { Started, NoSong, NoNetwork, NoOutput, Cancelled }
    private readonly record struct LiveNow(double Position, double Duration);

    private Song? now;                  // la que suena, o la que quedó en pausa
    private Song? coming;               // la elegida que todavía no llega
    private double comingAt;
    private readonly Dictionary<int, SongFormat> formats = [];
    private LiveNow live;
    private bool running;               // hay una salida abierta
    private bool busy;                  // se está abriendo o cambiando algo
    private bool suspended;             // la salida está cerrada y la canción quedó en pausa en resumeAt
    private double resumeAt, openingAt;
    private int starting;               // inicios pedidos que todavía no terminan
    private bool halted;                // la última orden de la persona fue Pausa o Detener
    private bool interrupted;           // una llamada llegó mientras la elegida se abría: al llegar no suena
    private bool resumeAfterCall;
    private int pauses;                 // sube con cada pausa: ver LetSound
    private bool stopping, askedSinceStop;
    private bool engineUsed;            // el motor ya recibió algo: si nunca sonó, no se lo carga para detenerlo
    private int outputId;               // sube con cada salida que se abre: un aviso de una anterior ya no vale
    private int decoderAt;              // la que lee el decodificador: puede ir una por delante
    private int jumpTarget;             // tras un salto, se ignora la anterior hasta que la salida llegue a esta
    private CancellationTokenSource? poll, longPause, opening;
    private readonly List<SongSource> arriving = [];
    private OpenTrouble? notOpened;
    private readonly NextTry nextTry;
    private readonly Comeback comeback;
    private long lastCut = -1;
    private string? silenceNotice;      // el aviso de por qué no suena

    /// <summary>Lo que se está abriendo va a sonar: nadie pidió Pausa ni Detener, ni entró una llamada, desde que se pidió.</summary>
    private bool Wanted => !halted && !interrupted;
    /// <summary>La elegida todavía se abre o espera su turno: lo que suene es de la anterior.</summary>
    private bool OnItsWay => starting > 0 || busy && !running;

    private void Tell() => Changed?.Invoke();
    private void TellSong() { SongChanged?.Invoke(); Changed?.Invoke(); }

    /// <summary>Corre algo que nadie espera. Lo que falle queda en el registro y se dice con su código.</summary>
    private async void Launch(Func<Task> work)
    {
        try { await work(); }
        catch (OperationCanceledException) { }   // se dejó de necesitar
        catch (Exception e) { Fail($"{Tx.action_failed}. {Tx.error_code(Log.Error(Area.Engine, "Falló una orden del reproductor", e))}"); }
        Tell();
    }

    private async Task InTurn(Func<Task> work)
    {
        await turn.WaitAsync();
        try { await work(); }
        finally { turn.Release(); }
    }

    /// <summary>Un cambio que cierra la salida y puede abrir otra. Mientras tanto no se ve un detenido.</summary>
    private Task Swapping(Func<Task> change) => InTurn(async () => { try { await change(); } finally { busy = false; } });

    private void Note(string why) => Log.Info(Area.Engine, why);
    private void Say(string text) => Said?.Invoke(text, false);
    /// <param name="log">Lo técnico, para el registro: sin nombres de canciones. Con él, el aviso lleva el código con que se busca ahí.</param>
    private void Fail(string text, string? log = null, Area area = Area.Engine)
    {
        if (log != null) text = $"{text} {Tx.error_code(Log.Error(area, log))}";
        if (stopping) return;   // si ya se pidió Detener, no hay nada que avisar
        Problem = text;
        Said?.Invoke(text, true);
    }

    // ------------------------------------------------------------- órdenes

    /// <summary>Pone a sonar una de la cola desde un punto.</summary>
    public void Play(Song song, double at = 0)
    {
        if (queue.IndexOf(song) < 0) return;
        if (song.Blocked)
        {
            Say(Tx.pl_no_copy_skip(song.Title));
            if (StepFrom(song) is { } next && next != song) Play(next);
            return;
        }
        Ended = false;
        StartInTurn(song, at);
    }

    /// <summary>
    /// Un inicio que pide la persona. Desde ahora manda sobre una Pausa o un Detener anteriores, pero no sobre los que lleguen mientras espera su turno: por eso
    /// <see cref="halted"/> se borra aquí y no después (D-288).
    /// </summary>
    private void StartInTurn(Song song, double at)
    {
        halted = interrupted = false;
        if (!running && !busy && starting == 0) SyncDevice();   // para la salida que hay ahora
        var key = Here?.Key ?? "";
        boundNext = key;
        askedSinceStop = true;
        starting++;
        CancelOpening();            // lo que se abría ya no hace falta
        (coming, comingAt) = (song, at);
        TellSong();
        Launch(async () =>
        {
            try
            {
                await InTurn(async () =>
                {
                    if (coming != song) return;   // se eligió otra mientras tanto
                    bound = key;
                    await StartAt(song, at);
                });
            }
            finally
            {
                starting--;
                if (starting == 0 && coming != null) { coming = null; TellSong(); }
            }
        });
    }

    private async Task StartAt(Song song, double at)
    {
        LoudAsk = null;
        SetPaused(!Wanted);   // esperó su turno: una Pausa, un Detener o una llamada de mientras tanto mandan
        // Si ya suena y el formato cabe, se cambia de canción sin cerrar la salida.
        if (running && at <= 0)
        {
            var r = await Hand(song, engine.Jump);
            if (r.Cancelled) return;   // se eligió otra, o se pidió Detener: eso es lo que sigue
            if (r.Answer is { Gapless: true, Format: { } f })
            {
                Arrived(song, f);
                jumpTarget = song.Key;
                Signal = r.Answer.Signal;
                live = new(0, f.Seconds);
                nextQueuedFor = 0;
                nextTry.Clear();
                GaplessNext = null;
                outputId++;   // el final de la que se dejó ya no cuenta
                Follow();
                Log.Info(Area.Engine, $"Otra canción sin cerrar la salida: {f.Label}");
                await LetSound();   // si estaba en pausa
                Remember?.Invoke(false);
                return;
            }
        }
        await FullStart(song, at);
    }

    /// <summary>Esa canción es la de ahora.</summary>
    private void Arrived(Song song, SongFormat f)
    {
        formats[song.Key] = f;
        now = song;
        decoderAt = song.Key;
        if (coming == song) coming = null;
        Problem = null;
        LoadAnalysis(song);
        TellSong();
    }

    /// <summary>La siguiente, o nada si no hay.</summary>
    public void Next() { if (Current is { } s && StepFrom(s) is { } n) Play(n); }
    public bool HasNext => Current is { } s && StepFrom(s) != null;

    /// <summary>Al comienzo de la canción o, si recién empieza, a la anterior.</summary>
    public void Previous()
    {
        var before = Current is { } s ? queue.Take(queue.IndexOf(s)).LastOrDefault(x => !x.Blocked) : null;
        if (Position > 3 || before == null) Seek(0); else Play(before);
    }

    public void Toggle() { if (Playing) Pause(); else Resume(); }

    /// <summary>Reproducir: sigue desde la pausa, reabre la salida tras una pausa larga o vuelve a empezar al final de la cola.</summary>
    public void Resume()
    {
        halted = interrupted = false;
        if (OnItsWay && !stopping) SetPaused(false);   // ya hay una en camino: si se había pausado, ya no. Lo que quede de la anterior sigue callado
        else if (running && !stopping) { if (gate.Paused) Continue(); }
        else if (Ended && queue.FirstOrDefault(s => !s.Blocked) is { } first) Play(first);
        else if (stopping && askedSinceStop && starting > 0) SetPaused(false);
        else if (now != null) Play(now, suspended && !stopping ? resumeAt : 0);
        else if (queue.Count > 0) Play(queue[0]);
        Tell();
    }

    /// <summary>Sigue desde la pausa. Mientras espera el volumen ya se ve reproduciendo, y Pausa vuelve a pausar (D-288).</summary>
    private void Continue()
    {
        interrupted = false;
        ClearSilenceNotice();
        SetPaused(false);
        Launch(LetSound);
    }

    /// <summary>
    /// Espera el volumen si falta y suelta la música, salvo que mientras tanto se haya pausado o detenido. Una pausa anula lo que esperaba antes de ella, aunque después se pida
    /// Reproducir: lo que hay que soltar puede ser ya otra canción.
    /// </summary>
    private async Task LetSound()
    {
        if (gate.Paused || !gate.Held) return;
        if (TooLoud) { AskLoud(); return; }
        var mine = pauses;
        await gate.Agree();
        if (gate.Paused || mine != pauses || !gate.Held || !running) return;
        if (gate.Release())
        {
            resumeAfterCall = false;
            ClearSilenceNotice();
        }
        SetPaused(gate.Paused);
        Tell();
    }

    private void ClearSilenceNotice()
    {
        if (Problem == silenceNotice) Problem = null;
        silenceNotice = null;
        LoudAsk = null;
    }

    /// <summary>Calla en el acto lo que suene, también la anterior mientras llega la elegida, que queda en pausa al abrirse.</summary>
    /// <param name="why">Quién la pidió, para el registro.</param>
    public void Pause(string why = "la app")
    {
        if (running && !gate.Paused || busy || starting > 0) Note("Pausa: " + why);
        var sounds = Playing;
        halted = true;
        resumeAfterCall = false;
        if (sounds) SetPaused(true);
        Remember?.Invoke(false);
        Tell();
    }

    /// <summary>Pausar calla la salida; quitar la pausa no la suelta: eso solo lo hace <see cref="LetSound"/> (D-288).</summary>
    private void SetPaused(bool on)
    {
        if (on) pauses++;
        gate.Pause(on);
        // D-29: la pausa deja la salida abierta (seguir es instantáneo); si se alarga, se cierra y el DAC queda libre para otras apps.
        Cancel(ref longPause);
        var minutes = settings.LongPauseMinutes.Value;
        if (!on || !running || minutes == 0) return;
        var stop = (longPause = new()).Token;
        Launch(async () =>
        {
            await Wait(minutes * 60_000, stop);
            await InTurn(async () =>
            {
                if (!running || !gate.Paused || stop.IsCancellationRequested || now is not { } song) return;
                var at = live.Position;
                await StopLocked();
                ParkAt(song, at);
                Note($"Salida cerrada: {minutes} min en pausa (D-29)");
            });
        });
    }

    private static void Cancel(ref CancellationTokenSource? what) { what?.Cancel(); what = null; }

    public void Seek(double seconds)
    {
        if (Current is not { } song) return;
        seconds = Math.Max(0, seconds);
        if (coming != null) { comingAt = seconds; if (OnItsWay) Play(song, seconds); return; }
        if (!running && suspended) { resumeAt = seconds; Remember?.Invoke(false); Tell(); return; }   // con la salida cerrada, solo se mueve el punto
        live = live with { Position = seconds };   // la barra no vuelve atrás mientras llega el dato real
        Tell();
        if (stopping || !running && !busy && starting == 0) halted = interrupted = false;   // detenida: moverla la vuelve a empezar
        var key = Here?.Key ?? "";
        Launch(() => InTurn(async () =>
        {
            if (now != song) return;
            if (!running && suspended) { resumeAt = seconds; return; }
            if (running && await Off(() => engine.Seek(song.Key, seconds)))
            {
                nextQueuedFor = 0;   // si la siguiente ya estaba encadenada, el motor volvió a esta: hay que volver a entregarla
                Remember?.Invoke(false);
                return;
            }
            bound = key;
            await FullStart(song, seconds);
        }));
    }

    public void Stop(string why = "la app")
    {
        if (Playing || running || suspended) Note("Detener: " + why);
        halted = true;
        askedSinceStop = false;
        resumeAfterCall = false;
        SetPaused(true);   // calla en el acto: la operación en curso puede estar esperando al DAC
        CancelOpening();
        CancelArriving();
        coming = null;
        stopping = true;
        Launch(async () =>
        {
            try { await InTurn(async () => { await StopLocked(); suspended = false; }); }
            finally { stopping = false; }
            TellSong();
        });
    }

    /// <summary>Entra una llamada (u otra app pide el sonido para hablar): lo que diga Ajustes › «Si entra una llamada».</summary>
    public void CallStarted()
    {
        if (settings.OnCall.Value == OnCall.Keep || !Playing) return;
        interrupted = busy || starting > 0;
        SetPaused(true);
        resumeAfterCall = settings.OnCall.Value == OnCall.Resume;
        Note("Pausa pasajera: una llamada");
        Remember?.Invoke(false);
        Tell();
    }

    public void CallEnded()
    {
        if (!resumeAfterCall) return;
        resumeAfterCall = false;
        if (OnItsWay) { interrupted = false; SetPaused(false); }   // la elegida todavía no llega: sonará al llegar, sin que vuelva la anterior
        else if (running && gate.Paused) Continue();
        else if (suspended && lostKey is { } key && outputs.Any(o => o.Key == key)) Resume();   // se perdió la salida durante la llamada, y volvió
        Tell();
    }

    /// <summary>Al cerrar la app: suelta el DAC y le devuelve a Windows el volumen que tenía. Espera lo justo.</summary>
    public async Task CloseAsync()
    {
        Pause("se cierra la app");
        CancelOpening();
        CancelArriving();
        await InTurn(StopLocked);
    }

    // ------------------------------------------------------------- abrir y cerrar

    /// <summary>
    /// Abre la canción desde cero, la lleva a ese punto y abre la salida. Si no se puede, queda en pausa ahí, sin nada de la anterior en pantalla: Reproducir lo intenta otra
    /// vez (D-343). En su turno.
    /// </summary>
    private async Task FullStart(Song song, double at)
    {
        if (await OpenSong(song, at) is not (Opening.Started or Opening.Cancelled)) NotStarted(attemptedSong ?? song, at);   // si se canceló, ya hay otra orden esperando
    }

    private Song? attemptedSong;   // la de OpenSong: puede haber cambiado de copia

    /// <summary>
    /// La salida puede ser todavía la de la canción anterior: se cierra después, en su turno, porque puede tardar y lo que se ve ya es una canción en pausa. Si antes empezó
    /// otra, no hay nada que cerrar.
    /// </summary>
    private void NotStarted(Song song, double at)
    {
        Note("Quedó en pausa: " + (notOpened is { } t ? $"la canción no se abrió ({t.Why})" : "no se abrió la salida"));
        Closed();
        Signal = null;
        opened = null;
        live = default;
        if (coming == song) coming = null;
        ParkAt(song, at);
        Launch(() => InTurn(async () => { if (!running) await Quiet(); }));
    }

    private async Task<Opening> OpenSong(Song song, double at)
    {
        attemptedSong = song;
        if (!devicesKnown) await ReadDevices();
        SyncDevice();
        if (!Wanted) SetPaused(true);   // lo que quede de la anterior calla, y se ve en pausa mientras se abre
        busy = true;
        openingAt = at;
        notOpened = null;
        try
        {
            Cancel(ref poll);
            running = false;
            jumpTarget = 0;
            suspended = Ended = false;
            Tell();
            if (BoundGone()) { await Quiet(); return Opening.NoOutput; }
            var clockStart = Now();
            var r = await HandWithFallback(song, engine.Open, closes: true);
            attemptedSong = song = r.Song;
            notOpened = r.Trouble;
            if (r.Cancelled) return Opening.Cancelled;
            if (r.Trouble is { } trouble || r.Answer.Format is not { } f)
            {
                trouble = r.Trouble ?? new(TroubleKind.Song, r.Answer.Error);
                Fail(Tx.pl_cant_open_x(song.Title, WhyNot(song, r.Answer, trouble)) + ".", $"No se abrió una canción ({trouble.Kind}): {trouble.Why}", Area.Source);
                return trouble.Kind == TroubleKind.Song ? Opening.NoSong : Opening.NoNetwork;
            }
            Arrived(song, f);
            if (at > 0) await Off(() => engine.Seek(song.Key, at));   // lee el archivo: sin red puede tardar
            if (!await StartOutput(song, f, at)) return Opening.NoOutput;
            Log.Info(Area.Engine, $"Suena {f.Label}, a los {Now() - clockStart} ms de pedirla");
            return Opening.Started;
        }
        catch (Exception e) when (e is not OperationCanceledException)   // falta la DLL del motor, o un error de la app
        {
            Fail($"{Tx.pl_couldnt_open_song} {Tx.error_code(Log.Error(Area.Engine, "No se pudo abrir una canción", e))}");
            return Opening.NoOutput;
        }
        finally { busy = false; }
    }

    /// <summary>Lo que pasó al entregarle una canción al motor.</summary>
    private sealed record Handed(Song Song, OpenAnswer Answer, OpenTrouble? Trouble, bool Cancelled = false);

    private void CancelOpening() => Cancel(ref opening);
    private void CancelArriving() { foreach (var s in arriving) s.Cancel(); arriving.Clear(); }   // que no quede nadie esperando a la red

    /// <summary>Abre la copia y se la entrega al motor.</summary>
    /// <param name="closes">El motor suelta lo que sonaba.</param>
    private async Task<Handed> Hand(Song song, Func<SongMedia, int, OpenAnswer> op, bool closes = false)
    {
        var stop = (opening ??= new()).Token;
        SongMedia media;
        try { media = await songs.OpenAsync(song, stop); }
        catch (Exception e)
        {
            return stop.IsCancellationRequested ? new(song, new(null), null, Cancelled: true) : new(song, new(null), OpenTrouble.Of(e, song.Remote));
        }
        if (stop.IsCancellationRequested) { media.Source?.Dispose(); return new(song, new(null), null, Cancelled: true); }
        if (closes) CancelArriving();   // lo anterior puede estar esperando a la red, y el motor va a soltarlo
        if (media.Source is { } source)
        {
            arriving.Add(source);
            if (arriving.Count > 6) arriving.RemoveAt(0);
        }
        engineUsed = true;
        using var dropped = stop.Register(() => media.Source?.Cancel());
        var answer = await Off(() => op(media, song.Key));
        if (answer.Format != null || answer.Taken) return new(song, answer, null);
        return stop.IsCancellationRequested ? new(song, answer, null, Cancelled: true) : new(song, answer, OpenTrouble.Of(answer, song.Remote));
    }

    /// <summary>Lo mismo; si su copia falla, prueba la siguiente según la regla (D-147), la deja en la cola y avisa de dónde sonó.</summary>
    private async Task<Handed> HandWithFallback(Song song, Func<SongMedia, int, OpenAnswer> op, bool closes = false)
    {
        var r = await Hand(song, op, closes);
        var tried = new HashSet<long>();
        while (r.Trouble is { } trouble && r.Song.Copy is { } failed && tried.Add(failed.Id))
        {
            var other = await songs.AlternativeAsync(r.Song, PolicyOf(r.Song), tried);
            if (other == null) break;
            var next = r.Song.With(other);
            Replace(r.Song, next);
            var why = trouble.Kind == TroubleKind.Song ? Tx.pl_couldnt_open : Tx.pl_no_answer;
            Say(Tx.pl_played_from(NameOf(other), NameOf(failed), why));
            Log.Warn(Area.Source, $"Copia de respaldo: {failed.Source.Kind} {failed.Source.Id} falló ({trouble.Kind}: {trouble.Why}); se abre la de {other.Source.Kind} {other.Source.Id}");
            r = await Hand(next, op, closes);
        }
        return r;
    }

    private static string NameOf(SongCopy c) => c.Offline != null ? Tx.pl_phone_download : c.OnDevice ? Tx.pl_the_phone : c.SourceName;

    private static string WhyNot(Song song, OpenAnswer answer, OpenTrouble trouble) => trouble.Kind switch
    {
        TroubleKind.Busy => Tx.pl_server_busy,
        TroubleKind.Network => Tx.pl_cloud_failed,
        _ => !song.Remote && answer.Error.Length == 0 ? Tx.pl_file_missing : song.Remote && answer.Error.Length == 0 ? Tx.pl_song_unavailable : Tx.pl_file_unreadable,
    };

    /// <summary>Cierra la salida: la música calla en el acto, y lo demás no hace esperar a la pantalla. En su turno.</summary>
    private async Task StopLocked()
    {
        if (running) Log.Info(Area.Output, $"Detenida en {Fmt.Time(live.Position)}, cortes {Stats?.Underruns ?? 0}");
        Closed();
        await Quiet();
    }

    /// <summary>Ya no hay una salida abierta para lo que se ve ni para los avisos que lleguen.</summary>
    private void Closed()
    {
        Cancel(ref poll);
        running = false;
        VolumeControl = VolumeControl.None;
        LoudAsk = null;
        gate.Close();
        SetPaused(false);
        if (Stats != null) Stats = Stats with { Output = null };
    }

    /// <summary>Detiene el motor en otro hilo: puede estar leyendo una canción sin red, y eso son muchos segundos.</summary>
    private async Task Quiet()
    {
        if (!engineUsed) return;
        CancelArriving();
        await Off(engine.Stop);
        await GiveVolumeBack();
        gate.Connected(0);
    }

    /// <summary>La canción queda en pausa ahí con la salida cerrada, y se guarda: Reproducir sigue desde ese punto (D-343).</summary>
    private void ParkAt(Song song, double at)
    {
        if (queue.Contains(song)) now = song;
        decoderAt = now?.Key ?? 0;
        resumeAt = at;
        suspended = true;
        Ended = false;
        Remember?.Invoke(false);
        TellSong();
    }

    // ------------------------------------------------------------- seguir lo que informa el motor

    private void Follow()
    {
        Cancel(ref poll);
        var (id, stop) = (outputId, (poll = new()).Token);
        Launch(() => PollAsync(id, stop));
    }

    private async Task PollAsync(int id, CancellationToken stop)
    {
        for (var round = 0; running && id == outputId && !stop.IsCancellationRequested; round++)
        {
            var asked = queueing == id;   // si mientras tanto se entrega la siguiente, este informe todavía no la trae
            var s = await Off(engine.Stats);
            if (!running || id != outputId || stop.IsCancellationRequested) return;
            if (s.Output is not { } o) { await Wait(PollMs, stop); continue; }   // el motor está ocupado con otra orden
            var before = Stats;
            Stats = s;
            if (o.Died || o.Disconnected)   // murió: no es el final de la canción
            {
                OutputLost(id, $"{o.Device}: {o.Error} (paso {o.Stage}, código {o.Code})", o.Reason == "gone" ? GoneText(soundKey) : OutputTrouble(o.Reason), gone: o.Reason == "gone");
                return;
            }
            var over = o.Finished || !o.Running;
            if (jumpTarget != 0 && s.Track == jumpTarget) jumpTarget = 0;
            // Lo que se muestra es de la canción que se oye, no de la que el motor ya está preparando (D-291).
            if (jumpTarget == 0)
            {
                if (s.Heard != null) Signal = s.Heard;
                if (s.Track != now?.Key && Find(s.Track) is { } song)
                {
                    Log.Info(Area.Engine, "Siguiente, sin pausa");
                    now = song;
                    LoadAnalysis(song);
                    Remember?.Invoke(false);
                    TellSong();
                }
                live = new(s.Position, s.Duration);
            }
            if (s.Interrupted is { } cut) OnCut(cut);
            if (s.Analysis is { } a) OnAnalysis(s.Track, a);
            if (round % 4 == 3) Launch(FollowDeviceVolume);
            if (round % 60 == 59) Remember?.Invoke(false);   // si la app se cierra sola, se retoma cerca
            CountListening(gate.Paused ? 0 : PollMs);
            if (before?.Underruns < s.Underruns) Log.Warn(Area.Engine, $"Faltó audio: {s.Underruns} cortes");
            // En cuanto el decodificador pasa a la canción siguiente, se le entrega la que viene después.
            decoderAt = s.DecoderTrack;
            if (!s.HasNext && !asked && queueing != id && !over && Find(s.DecoderTrack) is { } reading)
            {
                if (nextQueuedFor != reading.Key || nextGiven)
                {
                    queueing = id;
                    Launch(async () => { try { await InTurn(async () => { if (running && id == outputId) await QueueNext(reading); }); } finally { if (queueing == id) queueing = -1; } });
                }
                else if (!gate.Paused && nextTry.Due(s.Duration - s.Position)) Launch(() => RetryNext(id, reading));
            }
            Tell();
            if (over) { Launch(() => OnOutputEnded(id)); return; }
            await Wait(PollMs, stop);
        }
    }

    /// <summary>La canción no terminó: se cortó (D-289). El motor sigue con la próxima, como al final de cualquiera; aquí solo se avisa, una vez por corte.</summary>
    private void OnCut(Cut cut)
    {
        if (cut.At == lastCut || Find(cut.Track) is not { } song) return;
        lastCut = cut.At;
        var at = Fmt.Time(cut.Position);
        Say(cut.Short ? Tx.pl_cut_short(song.Title, at) : song.Remote ? Tx.pl_cut_cloud(song.Title, at) : Tx.pl_cut_read(song.Title, at));
        Log.Error(Area.Source, $"Una canción se cortó en {at}: {cut.Error} ({(cut.Short ? "archivo incompleto" : "falló la lectura")})");
    }

    private int listenedKey, listenedMs;
    private void CountListening(int ms)
    {
        if (now is not { TrackId: > 0 } song) return;
        if (listenedKey != song.Key) (listenedKey, listenedMs) = (song.Key, 0);
        if (listenedMs < 0) return;   // ya contó
        listenedMs += ms;
        if (listenedMs < Math.Min(30_000, song.Seconds > 0 ? song.Seconds * 500 : 30_000)) return;
        listenedMs = -1;
        Listened?.Invoke(song);
    }
}
