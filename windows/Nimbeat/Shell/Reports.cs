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
    public static List<string> Now(MusicPlayer player)
    {
        var lines = new List<string> { $"{SystemInfo.App} · {SystemInfo.Windows}" };
        var (s, o) = (player.Stats, player.Stats?.Output);
        lines.Add($"{Tx.output}: {(player.Here is { } d ? $"{player.NameOf(d)} · {d.KindName}" : Tx.out_none)}");
        if (o != null) lines.Add($"{Tx.mode}: WASAPI {o.Kind} · {o.Rate} Hz · {o.Format} · {o.BufferMs:0.#} ms{(o.MeasuredRate > 0 ? $" · {o.MeasuredRate:0} Hz" : "")}");
        if (player.Current != null && player.Format is { } f) lines.Add($"{Tx.file}: {f.Label}");
        if (player.Path is { } path)
        {
            lines.AddRange(path.Steps.Select((step, i) => $"{i + 1}. {step.Name}: {step.Value}"));
            lines.Add($"{Tx.level}: {path.Title}");
        }
        else if (player.Current == null) lines.Add(Tx.nothing_playing);
        if (player.Problem is { } error) lines.Add(error);
        lines.Add($"{Tx.cuts}: {s?.Underruns ?? 0} · {Tx.buffer}: {(o == null ? "–" : Fmt.Percent(s!.BufferLevel))}");
        return lines;
    }

    /// <summary>Lo demás del reproductor, para quien lo arregla: en español, como el registro.</summary>
    private static List<string> Player(MusicPlayer p)
    {
        var lines = new List<string> { $"Cola: {p.Queue.Count} canciones, en la {p.Index + 1}; repetir {p.Repeat}, aleatorio {(p.Shuffled ? "sí" : "no")}; la siguiente {p.GaplessNext switch { true => "está lista, sin pausa", false => "está lista, en otro formato", _ => "no está lista" }}" };
        lines.Add($"Volumen: {p.Volume * 100:0} % ({MusicPlayer.DbOf(p.Volume):0.#} dB), lo lleva {p.VolumeControl}{(p.Muted ? ", en silencio" : "")}");
        if (p.Here is { } here) lines.Add($"Ajustes de la salida: {p.ProfileOf(here.Key)}");
        lines.Add($"Efectos: ecualizador {(p.Effects.Eq.Active ? $"{p.Effects.Eq.Preset.Name}, {p.Effects.Eq.Preset.Bands.Count} bandas, {p.Effects.Eq.Preset.PreampDb:0.#} dB" : "apagado")}, crossfeed {p.Effects.Crossfeed}, balance {p.Effects.Balance:0.##}");
        if (p.Signal is { } g) lines.Add($"Señal según el motor: {g}");
        if (p.Stats?.Output is { } o) lines.Add($"Salida abierta: {o}");
        lines.AddRange(p.Devices.Select(d => $"{(d == p.Here ? "→" : "·")} {d.Name} · {d.Kind} · {d.Key}{(d.IsDefault ? " · la de Windows" : "")}"));
        return lines;
    }

    /// <summary>El informe entero, con la app abierta.</summary>
    public static async Task<List<ReportPart>> FullAsync(Services app, Playback playback)
    {
        var parts = new List<ReportPart> { new("Ahora", Now(playback.Music)), new("Reproductor", Player(playback.Music)), new("Mediciones", playback.Measures.Lines()) };   // en el hilo de la interfaz: es quien sabe qué suena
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
