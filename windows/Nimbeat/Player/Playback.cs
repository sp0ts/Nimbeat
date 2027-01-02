using System.Net.NetworkInformation;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Settings;
using Nimbeat.Shell;
using Nimbeat.Texts;
using Nimbeat.Ui;

namespace Nimbeat.Player;

/// <summary>
/// El reproductor tal como lo usan las pantallas y las acciones: piden canciones de la biblioteca o archivos, y leen qué suena. Arma <see cref="MusicPlayer"/> con el motor, la
/// biblioteca y los ajustes, y lleva a la pantalla lo que él dice. Lo que no está aquí se pide a <see cref="Music"/>.
/// </summary>
internal sealed class Playback
{
    private readonly Hub hub;
    private readonly AudioEngine? engine;
    private readonly PlayerStore store;
    private readonly bool sample;
    private bool complained;

    public Playback(Hub hub)
    {
        this.hub = hub;
        var (app, settings) = (hub.App, hub.Settings);
        sample = app.Options.Sample;
        Copies = new CopyChooser(() => app.Library, () => new(settings.Copy.Value == CopyChoice.Best, TidalFirst: false), NetworkInterface.GetIsNetworkAvailable);
        Loader = new SongLoader(Copies);
        IPlayerEngine used = sample ? new SampleEngine(key => Music!.Queue.FirstOrDefault(s => s.Key == key), still: app.Options.Tour.Length > 0) : engine = new AudioEngine();
        Music = new MusicPlayer(new(used, sample ? new SampleSongs(Loader) : Loader, settings, TimeProvider.System, new ThreadPoolBackground(), NetworkInterface.GetIsNetworkAvailable));
        store = new PlayerStore(Music, () => app.Library, Copies, settings, TimeProvider.System);
        Measures = new Measures(Music);
        Sample = used as SampleEngine;
        AutoEq = new AutoEq(app.Paths.Lists, sample ? new HttpClient(new SampleAutoEq()) : app.Http);
        var doing = "";
        Music.Changed += () =>
        {
            if (complained && Music.Problem == null) { complained = false; hub.Snack.Hide(); }
            Changed?.Invoke();
            // Si la app se cierra sola, el informe dice si sonaba y cómo.
            var now = Music.Playing ? $"sonando, {(Music.Exclusive ? "exclusivo" : "compartido")}" : Music.Current != null ? "en pausa" : "abierta";
            if (now != doing) app.Sessions.Doing(doing = now);
        };
        Music.SongChanged += () => SongChanged?.Invoke();
        // Un problema queda a la vista hasta que la música vuelve.
        Music.Said += (text, problem) => { complained = problem; hub.Snack.Show(text, stays: problem); };
        Music.Asked += AskLoud;
    }

    /// <summary>El reproductor mismo: las salidas y sus ajustes, el ecualizador, la calidad de la cola.</summary>
    public MusicPlayer Music { get; }
    public CopyChooser Copies { get; }
    /// <summary>Cada fuente que suena por internet o por la red pone ahí cómo se abren sus canciones.</summary>
    public SongLoader Loader { get; }
    public Measures Measures { get; }
    /// <summary>La base de correcciones para audífonos.</summary>
    public AutoEq AutoEq { get; }
    /// <summary>El equipo simulado de <c>--muestra</c>; null con el motor de verdad.</summary>
    public SampleEngine? Sample { get; }

    /// <summary>Varias veces por segundo mientras suena: el avance, la pausa, el volumen, la salida.</summary>
    public event Action? Changed;
    /// <summary>Otra canción, o cambió la cola.</summary>
    public event Action? SongChanged;

    public IReadOnlyList<Song> Queue => Music.Queue;
    public int Index => Music.Index;
    public Song? Current => Music.Current;
    public bool Playing => Music.Playing;
    public double Position => Music.Position;
    public double Duration => Music.Duration;
    public Origin From => Music.From;
    public string? Error => Music.Problem;
    public EngineStats? Stats => Music.Stats;
    public SongFormat? Format => Music.Format;
    public SignalPath? Path => Music.Path;
    /// <summary>La salida que suena o, si no suena nada, donde sonaría.</summary>
    public string DeviceName => Music.Here is { } d ? Music.NameOf(d) : Tx.automatic;

    // ------------------------------------------------------------- órdenes

    /// <summary>Lo primero, con la ventana ya en pantalla: qué salidas hay, y la cola de la última vez.</summary>
    public async Task StartAsync()
    {
        if (hub.App.Safe) return;   // el arranque seguro no carga el motor
        try { await Music.ReadDevices(); }
        catch (Exception e) { Log.Error(Area.Output, "No se pudieron leer las salidas de audio", e); }
        if (!sample) await store.RestoreAsync();
    }

    private bool Ready()
    {
        if (!hub.App.Safe) return true;
        hub.Snack.Show(Tx.safe_title, Tx.safe_body);
        return false;
    }

    /// <summary>Esas canciones de la biblioteca, cada una con la copia que le toca.</summary>
    /// <param name="rule">La regla de la playlist de donde salen, y las copias fijadas ahí, por canción.</param>
    public async Task<List<Song>> SongsAsync(IReadOnlyList<SongRow> list, CopyPolicy? rule = null, IReadOnlyDictionary<long, long>? pins = null) => [.. (await EachAsync(list, rule, pins)).OfType<Song>()];

    // Una por cada fila, en su lugar; null si ya no está en la biblioteca.
    private async Task<IReadOnlyList<Song?>> EachAsync(IReadOnlyList<SongRow> list, CopyPolicy? rule, IReadOnlyDictionary<long, long>? pins)
    {
        CopyPolicy? RuleOf(long track) => pins != null && pins.TryGetValue(track, out var pin) ? (rule ?? new()) with { Pin = pin } : rule;
        var copies = await Copies.ForAsync([.. list.Select(s => (s.Id, RuleOf(s.Id) ?? new()))]);
        return [.. list.Zip(copies, (s, c) => c == null ? null : Song.Of(s, c, RuleOf(s.Id)))];
    }

    /// <summary>Reemplaza la cola con esas canciones y empieza en una. Las que no tienen una copia que pueda sonar se saltan.</summary>
    public async Task PlayAsync(IReadOnlyList<SongRow> list, int start, Origin from, bool shuffle = false, CopyPolicy? rule = null, IReadOnlyDictionary<long, long>? pins = null)
    {
        if (list.Count == 0 || !Ready()) return;
        var each = await EachAsync(list, rule, pins);
        List<Song> songs = [.. each.OfType<Song>()];
        if (songs.Count == 0 || each[start] == null && !shuffle) { hub.Snack.Say(Tx.no_copy_now); return; }
        Music.PlayAll(songs, shuffle ? 0 : songs.IndexOf(each[start]!), from, shuffle);   // la misma canción puede estar dos veces
    }

    /// <summary>A continuación, o al final de lo agregado a mano.</summary>
    public async Task AddAsync(IReadOnlyList<SongRow> list, bool next)
    {
        if (list.Count == 0 || !Ready()) return;
        Add(await SongsAsync(list), next, Origin.Library);
    }

    private void Add(List<Song> songs, bool next, Origin from)
    {
        if (songs.Count == 0) { hub.Snack.Say(Tx.no_copy_now); return; }
        var undo = next ? Music.PlayNext(songs, from) : Music.Enqueue(songs, from);
        if (undo == null) return;   // no había nada: empezó a sonar
        hub.Snack.Say(songs.Count == 1 ? next ? Tx.plays_next : Tx.added_queue : next ? Tx.n_play_next(songs.Count) : Tx.n_added_queue(songs.Count), undo);
    }

    /// <summary>Archivos y carpetas que no están en la biblioteca: los que se abren o se sueltan en la ventana.</summary>
    /// <param name="add">A la cola, en vez de empezar.</param>
    public async Task OpenAsync(IReadOnlyList<string> paths, bool add = false)
    {
        if (!Ready()) return;
        var songs = await LooseFiles.FindAsync(paths);
        if (songs.Count == 0) { hub.Snack.Say(Tx.nothing_to_play); return; }
        if (add) Add(songs, next: false, new(Tx.from_file)); else Music.PlayAll(songs, 0, new(Tx.from_file));
    }

    /// <summary>Salta a una de la cola.</summary>
    public void Jump(Song song) => Music.Jump(song);
    public void Toggle() { if (Ready()) Music.Toggle(); }
    public void Next() => Music.Next();
    public void Previous() => Music.Previous();
    public void Seek(double seconds) => Music.Seek(seconds);

    /// <summary>De 0 a 1.</summary>
    public double Volume { get => Music.Volume; set => Music.Volume = value; }
    public bool Muted => Music.Muted;
    public void Mute() => Music.ToggleMute();

    /// <summary>El volumen de este DAC no se puede bajar desde el PC y la canción sonaría al máximo (D-340): no suena hasta que la persona elige.</summary>
    private void AskLoud() => hub.Run(async () =>
    {
        if (Music.LoudAsk is not { } softer) return;
        var body = Controls.Text(Music.Problem ?? "", 14, 500, Ambient.App.Ink, Microsoft.UI.Xaml.TextWrapping.Wrap, 21);
        // Cerrarlo la deja en pausa, con el aviso en Reproduciendo.
        if (await hub.Dialogs.ShowAsync(new(Tx.vol_loud_title, body) { Width = 540, Ok = softer == VolumeChoice.Auto ? Tx.vol_loud_auto : Tx.vol_loud_soft, Extra = (Tx.vol_loud_yes, Music.PlayLoud) })) Music.PlaySofter();
    });

    /// <summary>Al cerrar la app: guarda el punto y suelta el DAC. No espera más de unos segundos.</summary>
    public async Task CloseAsync()
    {
        try
        {
            if (hub.App.Safe) return;
            await store.CloseAsync().WaitAsync(TimeSpan.FromSeconds(2));
            await Music.CloseAsync().WaitAsync(TimeSpan.FromSeconds(5));
        }
        catch (Exception e) { Log.Error(Area.Engine, "El reproductor no terminó de cerrarse", e); }
    }
    public void Dispose() => engine?.Dispose();

    // ------------------------------------------------------------- muestra

    /// <summary>La muestra abre como la maqueta: «Un millón de años luz», por la mitad, en un Q11 con sus ajustes de siempre.</summary>
    public async Task StartSampleAsync()
    {
        var album = (await hub.Library.Albums(SourceKind.OwnSources)).Find(a => a.Title == "Canción Animal");
        if (!sample || album == null) return;
        await Music.ReadDevices();   // sus nombres cambian con el idioma
        ResetSampleSound();
        await PlayAsync(await hub.Library.AlbumSongs(album.Id), 1, new(album.Title, new("album", Place.Key(album.Id))));
        for (var i = 0; i < 40 && Path == null; i++) await Task.Delay(50);
        Music.Seek(161);
    }

    /// <summary>Lo mismo, desde algo que no puede esperar; <see cref="Restoring"/> termina cuando ya quedó.</summary>
    public void RestoreSample() => hub.Run(() => Restoring = StartSampleAsync());
    public Task Restoring { get; private set; } = Task.CompletedTask;

    /// <summary>Las salidas de la muestra como las trae la maqueta: un preset propio, apagado, y un DAC que no está conectado.</summary>
    private void ResetSampleSound()
    {
        var set = hub.Settings;
        (Sample!.OwnVolume, Sample.Clips) = (false, 0);
        Music.ForgetFacts();
        set.ReplayGain.Value = ReplayGainMode.Off;
        set.DsdProcessing.Value = DsdProcessing.Native;
        set.OutputNames.Value = Map<string>.Empty;
        set.FoldedOutputs.Value = Items.Create<string>([]);
        set.KnownDacs.Value = set.KnownDacs.Value.With(SampleEngine.OldDac, "iBasso DC03 Pro");
        var mine = new EqPreset("HD 650 (AutoEQ)", EqKind.G10, Eq.Graphic(EqKind.G10, 3.2, 2.1, 0, -1.4, -0.8, 0, 1.6, 3.4, -2.1, 1.2), Source: "AutoEQ · oratory1990");
        set.EqualizerPresets.Value = Eq.WritePresets([mine]);
        foreach (var key in Music.Devices.Select(d => d.Key).Append(SampleEngine.OldDac))
        {
            Music.EditProfile(key, _ => new OutputProfile { Volume = key switch { "xm5" => .6, "jack" => .7, "spk" => .45, _ => 1 }, VolumeMode = key == SampleEngine.OldDac ? VolumeChoice.Dac : VolumeChoice.Auto });
            Music.SetEq(key, new(false, mine, mine.Name));
        }
        if (!Music.Follows) Music.SelectOutput("");
    }

    public void ClearSample() { if (sample) Music.Clear(); }
}
