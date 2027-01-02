using System.Globalization;
using System.Text;
using System.Text.Json;
using Nimbeat.Diagnostics;

namespace Nimbeat.Settings;

/// <summary>
/// Todos los ajustes de la app, con los valores iniciales de Android (UiSettings.kt, Player.kt, Library.kt, Lyrics.kt, Tidal.kt) y los de
/// Windows que trae la maqueta. Se usan así: <c>settings.Theme.Value = ThemeMode.Dark</c>, y quien los muestra escucha
/// <c>settings.Theme.Changed</c>.
/// <para>Se guardan solos en ajustes.json, poco después de cambiar y de una vez: si se corta a la mitad queda el archivo anterior. Uno
/// dañado se aparta y se usa la copia anterior o, si no hay, los valores iniciales.</para>
/// <para>Para agregar uno: una propiedad aquí, con <c>Add</c>. Los de cada fuente van en la base, no aquí.</para>
/// </summary>
public sealed class AppSettings : IDisposable
{
    private static readonly TimeSpan Later = TimeSpan.FromMilliseconds(400);
    private readonly string? path;
    private readonly bool keep;
    private readonly Dictionary<string, Setting> all = new(StringComparer.Ordinal);
    private readonly Dictionary<string, string> unknown = new(StringComparer.Ordinal);   // de una versión más nueva: se conservan
    private readonly Lock saving = new();
    private readonly Timer timer;

    /// <param name="path">El archivo; null para tenerlos solo en memoria.</param>
    /// <param name="keep">False: solo leerlos, sin escribir ni apartar nada (el informe sin abrir la app).</param>
    public AppSettings(string? path, bool keep = true)
    {
        (this.path, this.keep) = (path, keep);
        timer = new Timer(_ => Save());

        // apariencia
        Theme = Choice("theme", ThemeMode.System);
        CoverColor = Flag("coverColor", true);
        Resting = Choice("resting", Settings.Resting.Nocturne);
        Language = Text("language", "system");
        // reproducción
        Copy = Choice("copy", CopyChoice.Device);
        ReplayGain = Choice("replayGain", ReplayGainMode.Off);
        UntaggedDb = Add("untaggedDb", 0, Codecs.Int, v => Math.Clamp(v, 0, 12));
        PreventClipping = Flag("preventClipping", true);
        OnCall = Choice("onCall", Settings.OnCall.Resume);
        PauseOnDisconnect = Flag("pauseOnDisconnect", true);
        LongPauseMinutes = Add("longPauseMinutes", 5, Codecs.Int, v => v is 0 or 5 or 15 or 30 ? v : 5);
        DsdProcessing = Choice("dsdProcessing", Settings.DsdProcessing.Pcm);
        Shuffle = Flag("shuffle", false);
        Repeat = Choice("repeat", RepeatMode.Off);
        // salidas
        Output = Text("output", "");
        OutputProfiles = Add("outputProfiles", Map<OutputProfile>.Empty, Codecs.Map(OutputProfile.Codec));
        OutputNames = Add("outputNames", Map<string>.Empty, Codecs.Map(Codecs.Text));
        KnownDacs = Add("knownDacs", Map<string>.Empty, Codecs.Map(Codecs.Text));
        FoldedOutputs = Add("foldedOutputs", Items.Create<string>([]), Codecs.List(Codecs.Text));
        Equalizers = Add("equalizers", Map<string>.Empty, Codecs.Map(Codecs.Raw));
        EqualizerPresets = Add("equalizerPresets", "[]", Codecs.Raw);
        OpenOnDac = Flag("openOnDac", false);
        // biblioteca
        Artists = Choice("artists", ArtistList.Album);
        OnOpen = Choice("onOpen", Settings.OnOpen.All);
        LastLibrary = Add("lastLibrary", 0L, Codecs.Long);
        Duplicates = Choice("duplicates", Settings.Duplicates.Merge);
        SearchMqa = Flag("searchMqa", true);
        ArtistImages = Flag("artistImages", false);
        NoImage = Choice("noImage", Settings.NoImage.Four);
        KeepHistory = Flag("keepHistory", true);
        // almacenamiento
        CacheGb = Add("cacheGb", 2, Codecs.Int, v => Math.Clamp(v, 1, 1000));
        DownloadQuality = Choice("downloadQuality", Settings.DownloadQuality.Max);
        WaitOnMetered = Flag("waitOnMetered", true);
        // letras
        LyricsOnline = Flag("lyricsOnline", true);
        LyricsTidal = Flag("lyricsTidal", true);
        LyricsSize = Choice("lyricsSize", Settings.LyricsSize.Normal);
        // Tidal
        TidalQuality = Choice("tidalQuality", Settings.TidalQuality.HiRes);
        TidalFollow = Choice("tidalFollow", Settings.TidalFollow.Artist);
        TidalOwn = Choice("tidalOwn", Settings.TidalOwn.Mine);
        // Windows
        StartWithWindows = Flag("startWithWindows", false);
        StartInTray = Flag("startInTray", true);
        OnClose = Choice("onClose", Settings.OnClose.Tray);
        MediaKeys = Flag("mediaKeys", true);
        FileTypes = Add("fileTypes", new Items<string>(["FLAC", "ALAC", "APE", "WavPack", "WAV", "AIFF", "DSF", "DFF", "MP3", "AAC", "Ogg", "Opus"]), Codecs.List(Codecs.Text));
        // primer inicio
        Profile = Choice("profile", ListenerProfile.None);
        SetupDone = Flag("setupDone", false);
        SetupStep = Add("setupStep", 0, Codecs.Int);
        SetupSkipped = Flag("setupSkipped", false);
        // la ventana
        WindowPlace = Add("windowPlace", Items.Create<int>([]), Codecs.List(Codecs.Int));
        WindowMaximized = Flag("windowMaximized", false);
        SideMenu = Text("sideMenu", "");
        NowPanel = Text("nowPanel", "");
        NowTab = Text("nowTab", "cola");
        StatusBar = Flag("statusBar", true);
        CompactRows = Flag("compactRows", true);
        FoldedMenu = Add("foldedMenu", Items.Create<string>([]), Codecs.List(Codecs.Text));
        Views = Add("views", new Map<string>(new Dictionary<string, string> { ["albumes"] = "grid", ["artistas"] = "split", ["playlists"] = "list", ["agregados"] = "grid", ["redescubrir"] = "grid", ["descargas"] = "list" }), Codecs.Map(Codecs.Text));
        Sorting = Add("sorting", Map<string>.Empty, Codecs.Map(Codecs.Text));
        Columns = Add("columns", new Items<string>(["artist", "album", "quality", "src", "time"]), Codecs.List(Codecs.Text));
        ColumnWidths = Add("columnWidths", Map<int>.Empty, Codecs.Map(Codecs.Int));
        RecentSearches = Add("recentSearches", Items.Create<RecentSearch>([]), Codecs.List(RecentSearch.Codec), personal: true);
        LastSession = Add("lastSession", "", Codecs.Text, personal: true);
        ServerClientId = Add("serverClientId", "", Codecs.Text, personal: true);

        Load();
    }

    // ------------------------------------------------------------------ apariencia
    public Setting<ThemeMode> Theme { get; }
    /// <summary>La portada que suena tiñe el fondo (D-103, D-150).</summary>
    public Setting<bool> CoverColor { get; }
    public Setting<Resting> Resting { get; }
    /// <summary>"system", "es" o "en".</summary>
    public Setting<string> Language { get; }

    // ------------------------------------------------------------------ reproducción
    public Setting<CopyChoice> Copy { get; }
    public Setting<ReplayGainMode> ReplayGain { get; }
    /// <summary>Cuánto bajar lo que no trae ReplayGain, en dB (se resta).</summary>
    public Setting<int> UntaggedDb { get; }
    public Setting<bool> PreventClipping { get; }
    public Setting<OnCall> OnCall { get; }
    public Setting<bool> PauseOnDisconnect { get; }
    /// <summary>En pausa más de estos minutos se suelta el DAC; 0: nunca.</summary>
    public Setting<int> LongPauseMinutes { get; }
    public Setting<DsdProcessing> DsdProcessing { get; }
    public Setting<bool> Shuffle { get; }
    public Setting<RepeatMode> Repeat { get; }

    // ------------------------------------------------------------------ salidas
    /// <summary>El id de la salida elegida; vacío: la predeterminada de Windows.</summary>
    public Setting<string> Output { get; }
    /// <summary>Lo ajustado en cada salida, por su id. La que no está usa <c>new OutputProfile()</c>.</summary>
    public Setting<Map<OutputProfile>> OutputProfiles { get; }
    /// <summary>Nombres puestos por la persona.</summary>
    public Setting<Map<string>> OutputNames { get; }
    /// <summary>Los DAC que Nimbeat ya conoce, conectados o no: id y nombre.</summary>
    public Setting<Map<string>> KnownDacs { get; }
    public Setting<Items<string>> FoldedOutputs { get; }
    /// <summary>El ecualizador de cada salida, en el JSON que define el reproductor.</summary>
    public Setting<Map<string>> Equalizers { get; }
    public Setting<string> EqualizerPresets { get; }
    /// <summary>Mostrar Nimbeat al conectar un DAC conocido.</summary>
    public Setting<bool> OpenOnDac { get; }

    // ------------------------------------------------------------------ biblioteca
    public Setting<ArtistList> Artists { get; }
    public Setting<OnOpen> OnOpen { get; }
    /// <summary>Lo último elegido en la Biblioteca: el id de una fuente, −1 lo propio, −2 Streaming, 0 nada.</summary>
    public Setting<long> LastLibrary { get; }
    public Setting<Duplicates> Duplicates { get; }
    public Setting<bool> SearchMqa { get; }
    /// <summary>Buscar fotos de artistas en internet.</summary>
    public Setting<bool> ArtistImages { get; }
    public Setting<NoImage> NoImage { get; }
    public Setting<bool> KeepHistory { get; }

    // ------------------------------------------------------------------ almacenamiento, letras y Tidal
    public Setting<int> CacheGb { get; }
    public Setting<DownloadQuality> DownloadQuality { get; }
    /// <summary>No descargar con una red de uso medido.</summary>
    public Setting<bool> WaitOnMetered { get; }
    public Setting<bool> LyricsOnline { get; }
    public Setting<bool> LyricsTidal { get; }
    public Setting<LyricsSize> LyricsSize { get; }
    public Setting<TidalQuality> TidalQuality { get; }
    public Setting<TidalFollow> TidalFollow { get; }
    public Setting<TidalOwn> TidalOwn { get; }

    // ------------------------------------------------------------------ Windows y primer inicio
    public Setting<bool> StartWithWindows { get; }
    public Setting<bool> StartInTray { get; }
    public Setting<OnClose> OnClose { get; }
    public Setting<bool> MediaKeys { get; }
    public Setting<Items<string>> FileTypes { get; }
    public Setting<ListenerProfile> Profile { get; }
    public Setting<bool> SetupDone { get; }
    public Setting<int> SetupStep { get; }
    public Setting<bool> SetupSkipped { get; }

    // ------------------------------------------------------------------ la ventana y las listas
    /// <summary>x, y, ancho y alto; vacío: la primera vez.</summary>
    public Setting<Items<int>> WindowPlace { get; }
    public Setting<bool> WindowMaximized { get; }
    /// <summary>"slim", "wide" o vacío: según el ancho.</summary>
    public Setting<string> SideMenu { get; }
    /// <summary>El panel «Sonando»: "open", "closed" o vacío: según el ancho.</summary>
    public Setting<string> NowPanel { get; }
    public Setting<string> NowTab { get; }
    public Setting<bool> StatusBar { get; }
    public Setting<bool> CompactRows { get; }
    public Setting<Items<string>> FoldedMenu { get; }
    /// <summary>Cómo se ve cada lista: "grid", "list" o "split".</summary>
    public Setting<Map<string>> Views { get; }
    /// <summary>El orden de cada lista: «artist», o «title-» si va al revés.</summary>
    public Setting<Map<string>> Sorting { get; }
    public Setting<Items<string>> Columns { get; }
    public Setting<Map<int>> ColumnWidths { get; }
    public Setting<Items<RecentSearch>> RecentSearches { get; }
    /// <summary>La cola y el punto en que quedó (D-127), en el JSON que define el reproductor.</summary>
    public Setting<string> LastSession { get; }
    /// <summary>El identificador de este PC para los servidores propios. Se crea la primera vez.</summary>
    public Setting<string> ServerClientId { get; }

    /// <summary>Cambió cualquiera.</summary>
    public event Action<Setting>? Changed;

    public void RememberSearch(string raw, long now)
    {
        var text = string.Join(' ', raw.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries));
        if (text.Length >= 2) RecentSearches.Value = new(RecentSearches.Value.Where(s => s.Text != text).Prepend(new(text, now)).Take(12));
    }

    // ------------------------------------------------------------------ guardar y leer

    private Setting<T> Add<T>(string key, T initial, Codec<T> codec, Func<T, T>? valid = null, bool personal = false)
    {
        var s = new Setting<T>(key, initial, codec, valid, personal) { Owner = this };
        all.Add(key, s);
        return s;
    }
    private Setting<bool> Flag(string key, bool initial) => Add(key, initial, Codecs.Flag);
    private Setting<string> Text(string key, string initial) => Add(key, initial, Codecs.Text);
    private Setting<T> Choice<T>(string key, T initial) where T : struct, Enum => Add(key, initial, Codecs.Enum<T>());

    internal void OnChanged(Setting s)
    {
        if (path != null && keep) timer.Change(Later, Timeout.InfiniteTimeSpan);
        Changed?.Invoke(s);
    }

    /// <summary>Los guarda ahora, si falta algo por guardar. Al cerrar la app.</summary>
    public void Flush()
    {
        if (path == null || !keep) return;
        timer.Change(Timeout.InfiniteTimeSpan, Timeout.InfiniteTimeSpan);
        Save();
    }

    private string Previous => path + ".anterior";

    private void Save()
    {
        lock (saving)
        {
            try
            {
                var text = ToJson(_ => true);
                if (File.Exists(path) && File.ReadAllText(path) == text) return;
                Directory.CreateDirectory(Path.GetDirectoryName(path)!);
                var half = path + ".parcial";
                using (var f = new FileStream(half, FileMode.Create, FileAccess.Write)) { f.Write(Encoding.UTF8.GetBytes(text)); f.Flush(flushToDisk: true); }
                if (File.Exists(path)) File.Copy(path, Previous, overwrite: true);
                File.Move(half, path!, overwrite: true);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Error(Area.App, "No se pudieron guardar los ajustes", e); }
        }
    }

    private void Load()
    {
        if (path == null || !File.Exists(path) && !File.Exists(Previous)) return;
        if (TryLoad(path)) return;
        if (keep && File.Exists(path))
        {
            var aside = $"{path}.dañado-{DateTime.Now.ToString("yyyyMMdd-HHmmss", CultureInfo.InvariantCulture)}";
            try { File.Move(path, aside, overwrite: true); }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.App, "No se pudo apartar ajustes.json", e); }
        }
        Log.Error(Area.App, TryLoad(Previous) ? "ajustes.json estaba dañado: se usa la copia anterior" : "ajustes.json estaba dañado: se vuelve a los valores iniciales");
    }

    private bool TryLoad(string file)
    {
        try
        {
            using var doc = JsonDocument.Parse(File.ReadAllText(file));
            if (doc.RootElement.ValueKind != JsonValueKind.Object) return false;
            foreach (var p in doc.RootElement.EnumerateObject())
            {
                if (!all.TryGetValue(p.Name, out var s)) unknown[p.Name] = p.Value.GetRawText();
                else if (!s.Read(p.Value)) Log.Warn(Area.App, $"El ajuste {p.Name} no se entiende: queda el valor inicial");
            }
            return true;
        }
        catch (Exception e) when (e is JsonException or IOException or UnauthorizedAccessException) { Log.Warn(Area.App, "No se pudo leer " + file, e); return false; }
    }

    private string ToJson(Func<Setting, bool> which)
    {
        using var buffer = new MemoryStream();
        using (var w = new Utf8JsonWriter(buffer, new JsonWriterOptions { Indented = true, Encoder = System.Text.Encodings.Web.JavaScriptEncoder.UnsafeRelaxedJsonEscaping }))
        {
            w.WriteStartObject();
            // Solo lo que la persona cambió: así un valor inicial mejor llega a quien no lo tocó.
            foreach (var s in all.Values.Where(s => !s.IsInitial && which(s))) { w.WritePropertyName(s.Key); s.Write(w); }
            foreach (var (k, raw) in unknown) { w.WritePropertyName(k); w.WriteRawValue(raw); }
            w.WriteEndObject();
        }
        return Encoding.UTF8.GetString(buffer.ToArray());
    }

    /// <summary>Lo que va en el informe de diagnóstico: lo cambiado, sin lo personal ni rutas.</summary>
    public string ForReport()
    {
        var hidden = all.Values.Where(s => s.Personal && !s.IsInitial).Select(s => s.Key).ToList();
        return Redactor.CleanLines(ToJson(s => !s.Personal)) + (hidden.Count > 0 ? $"\n// Sin mostrar: {string.Join(", ", hidden)}" : "");
    }

    public void Dispose() { Flush(); timer.Dispose(); }
}
