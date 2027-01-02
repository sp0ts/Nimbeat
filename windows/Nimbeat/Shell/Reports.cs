using Nimbeat.Diagnostics;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Shell;

/// <summary>De qué está hecho el informe de diagnóstico, con la app abierta o sin abrirla.</summary>
internal static class Reports
{
    /// <summary>
    /// <c>--diagnostico</c>: guarda el ZIP sin abrir la ventana, la base ni el motor, y dice dónde quedó. Con una carpeta indicada no muestra
    /// nada, para las pruebas. Devuelve el código de salida.
    /// </summary>
    public static int SaveWithoutApp(Options options)
    {
        var paths = options.Data.Length > 0 ? new AppPaths(options.Data) : AppPaths.Default;
        Services.NameFolders(paths);
        var quiet = options.ReportFolder.Length > 0;
        try
        {
            using var settings = new AppSettings(paths.Settings, keep: false);
            Tx.Use(settings.Language.Value);
            var zip = DiagnosticReport.Save(paths, quiet ? options.ReportFolder : Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Parts(paths), settings.ForReport());
            if (!quiet) SystemInfo.Message(Tx.report_saved_in(zip));
            return 0;
        }
        catch (Exception e)
        {
            // Nada más puede ayudar si esto falla: el motivo va a la pantalla, y a un archivo si la carpeta temporal funciona.
            var text = Log.Describe(e);
            if (!quiet) SystemInfo.Message(text);
            File.WriteAllText(Path.Combine(Path.GetTempPath(), "nimbeat-diagnostico-error.txt"), Redactor.CleanLines(text));
            return 1;
        }
    }

    /// <summary>Lo que se sabe sin la app abierta.</summary>
    public static List<ReportPart> Parts(AppPaths paths) =>
    [
        new("", SystemInfo.Lines()),
        new("Salidas de sonido según Windows", SystemInfo.AudioDevices()),
        new("Último cierre inesperado", new Sessions(paths).Last() is { } last ? [last] : []),
    ];

    /// <summary>Lo de la página Diagnóstico (<c>reportLines</c> en la maqueta): la salida, lo que suena y su ruta.</summary>
    public static List<string> Now(FilePlayer player)
    {
        var lines = new List<string> { $"{SystemInfo.App} · {SystemInfo.Windows}" };
        var (s, f) = (player.Stats, player.FormatOf(player.Index));
        lines.Add($"{Tx.output}: {s?.Output?.Device ?? player.Device?.Name ?? Tx.automatic}");
        if (s?.Output is { } o) lines.Add($"{Tx.mode}: WASAPI {o.Kind} · {o.Rate} Hz · {o.Format} · {o.BufferMs:0.#} ms");
        if (f != null) lines.Add($"{Tx.file}: {f.Label}");
        if (SignalPath.Of(player.Current?.Path ?? "", f, s, player.SlowKilobytes) is { } path)
        {
            lines.AddRange(path.Steps.Select((step, i) => $"{i + 1}. {step.Name}: {step.Value}"));
            lines.Add($"{Tx.level}: {path.Title}");
        }
        else if (player.Current == null) lines.Add(Tx.nothing_playing);
        if (player.Error is { } error) lines.Add(error);
        lines.Add($"{Tx.cuts}: {s?.Underruns ?? 0} · {Tx.buffer}: {(s?.Output == null ? "–" : Fmt.Percent(s.BufferLevel))}");
        return lines;
    }

    /// <summary>El informe entero, con la app abierta.</summary>
    public static async Task<List<ReportPart>> FullAsync(Services app, FilePlayer player)
    {
        var now = Now(player);   // en el hilo de la interfaz: es quien sabe qué suena
        var parts = new List<ReportPart> { new("Ahora", now), new("Mediciones", player.Measures.Lines()) };
        try
        {
            var db = await app.Library;
            var (sources, albums, songs, lists) = await db.ReadAsync(s => (s.Sources.Rows(), s.Number("SELECT COUNT(*) FROM albums"), s.Tracks.Count(), s.Number("SELECT COUNT(*) FROM playlists")));
            parts.Add(new("Biblioteca", [$"{albums} álbumes, {songs} canciones, {lists} playlists",
                .. sources.Select(x => $"{x.Kind} {x.Id}: {x.Files} archivos, leída {(x.LastScanAt == 0 ? "nunca" : Fmt.FromMs(x.LastScanAt).ToString("yyyy-MM-dd HH:mm"))}{(x.LastError == null ? "" : " · " + x.LastError)}")]));
        }
        catch (Exception e) { parts.Add(new("Biblioteca", ["No se pudo leer. " + Tx.error_code(Log.Error(Area.Data, "El informe no pudo leer la biblioteca", e))])); }
        parts.InsertRange(0, await Task.Run(() => Parts(app.Paths)));
        return parts;
    }
}
