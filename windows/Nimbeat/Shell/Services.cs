using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Sample;
using Nimbeat.Scan;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Shell;

/// <summary>
/// Lo que vive mientras vive la app: dónde están los datos, los ajustes, las credenciales y la base. Se crea una vez, en
/// <c>Program.Main</c>, y llega a las pantallas por <c>MainWindow</c>.
/// </summary>
internal sealed class Services
{
    public Options Options { get; }
    public AppPaths Paths { get; }
    public AppSettings Settings { get; }
    public ICredentials Credentials { get; }
    public Sessions Sessions { get; }
    /// <summary>La biblioteca. Se abre en segundo plano al empezar: quien la use la espera con <c>await</c>.</summary>
    public Task<LibraryDatabase> Library { get; }
    /// <summary>Las fuentes: agregarlas, escanearlas, quitarlas y en qué va cada una.</summary>
    public MusicLibrary Sources { get; }
    /// <summary>Para bajar algo de internet que no es de una fuente. Uno para toda la app.</summary>
    public HttpClient Http { get; } = new(new SocketsHttpHandler { PooledConnectionLifetime = TimeSpan.FromMinutes(5), AutomaticDecompression = System.Net.DecompressionMethods.All })
        { Timeout = TimeSpan.FromSeconds(30), DefaultRequestHeaders = { { "User-Agent", "Nimbeat/" + BuildInfo.Version } } };
    /// <summary>La app se cerró sola la última vez.</summary>
    public Crash? LastCrash { get; }
    /// <summary>Arranque seguro: sin fuentes ni salida de audio.</summary>
    public bool Safe => Options.Safe;

    public Services(Options options)
    {
        Options = options;
        Paths = options.Paths();
        NameFolders(Paths);
        Log.Open(Paths.Logs);
        Log.Info(Area.App, $"{SystemInfo.App} · {SystemInfo.Windows}{(Safe ? " · arranque seguro" : "")}");
        Sessions = new Sessions(Paths);
        LastCrash = Sessions.Begin(BuildInfo.Version, SystemInfo.Boot, SystemInfo.IsNimbeat, SystemInfo.CrashSaidByWindows);
        WatchEngine();
        Settings = new AppSettings(Paths.Settings);
        Tx.Use(options.Language.Length > 0 ? options.Language : Settings.Language.Value);
        Credentials = new FileCredentials(Paths.Credentials, new Dpapi());
        Library = Task.Run(OpenAsync);
        Sources = new MusicLibrary(Library, Settings, new ArtStore(Paths.Art, Ui.Covers.ForStoreAsync), Disks.Of, what => Sessions.Doing(what, "fuentes"));
        // Los archivos de la muestra no existen: no se escanean. Una carpeta de verdad agregada ahí, sí.
        if (options.Sample) foreach (var kind in new[] { SourceKind.Local, SourceKind.Dropbox, SourceKind.Smb, SourceKind.Tidal, SourceKind.Jellyfin })
        {
            var real = Sources.Kinds.GetValueOrDefault(kind);
            Sources.Kinds[kind] = s => real != null && Directory.Exists(s.Root) ? real(s) : new SampleSource();
        }
    }

    /// <summary>En el registro se ven las carpetas de la app, no la ruta de la persona.</summary>
    public static void NameFolders(AppPaths paths)
    {
        Redactor.Name(paths.Root, "%NIMBEAT%");
        Redactor.Name(AppContext.BaseDirectory, "%PROGRAMA%");
    }

    private void WatchEngine()
    {
        if (Safe) return;   // el arranque seguro no carga el motor
        try { if (!Engine.AudioEngine.WatchCrashes(Paths.NativeCrash)) Log.Warn(Area.Engine, "El motor no puede anotar sus caídas"); }
        catch (Exception e) when (e is DllNotFoundException or EntryPointNotFoundException or BadImageFormatException) { Log.Error(Area.Engine, "No se pudo cargar el motor de sonido", e); }
    }

    private async Task<LibraryDatabase> OpenAsync()
    {
        try
        {
            var db = await LibraryDatabase.OpenAsync(Paths.Database).ConfigureAwait(false);
            if (Options.Sample && await SampleLibrary.FillAsync(db, Paths, Settings).ConfigureAwait(false)) Log.Info(Area.Data, "Biblioteca de ejemplo lista");
            return db;
        }
        catch (Exception e) { Log.Error(Area.Data, "No se pudo abrir la base de la biblioteca", e); throw; }
    }

    /// <summary>Al cerrar la app: guarda lo pendiente y deja dicho que se cerró bien.</summary>
    public void Close()
    {
        if (!Sources.DisposeAsync().AsTask().Wait(TimeSpan.FromSeconds(5))) Log.Warn(Area.Scan, "Una fuente no terminó de soltarse");
        Settings.Dispose();
        if (Library.IsCompletedSuccessfully && !Library.Result.DisposeAsync().AsTask().Wait(TimeSpan.FromSeconds(5))) Log.Warn(Area.Data, "La base no alcanzó a cerrarse");
        Sessions.End();
        Log.Info(Area.App, "Cerrada");
        Log.Close();
    }
}
