using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace Nimbeat.Diagnostics;

/// <summary>Un cierre inesperado: cuándo, en una línea por qué, y todo lo que se sabe. Ya sin datos personales.</summary>
public sealed record Crash(DateTime At, string Cause, string Detail);

/// <summary>
/// Sabe si la app se cerró sola la última vez. Al abrir deja una marca y al cerrar bien la borra: si la marca sigue ahí, algo pasó.
/// El motivo sale de lo que alcanzó a anotarse: la excepción de C# (<see cref="Caught"/>), la caída del motor
/// (<c>nb_crash_file</c>) o, si no hubo tiempo de nada, lo que dijo Windows. Apagar el PC no cuenta como un cierre inesperado.
/// </summary>
public sealed partial class Sessions(AppPaths paths)
{
    private const string Stamp = "yyyy-MM-dd HH:mm:ss";
    private const int Kept = 5;
    private string ManagedCrash => Path.Combine(paths.Root, "cierre.txt");
    private string start = "";

    /// <summary>
    /// Deja la marca de que la app está abierta y devuelve el cierre inesperado de la vez anterior, si lo hubo. El informe de ese
    /// cierre queda en la carpeta de los registros.
    /// </summary>
    /// <param name="boot">Cuándo se encendió el PC: si fue después de la marca, se apagó con la app abierta.</param>
    /// <param name="running">Si el proceso de ese número es otro Nimbeat abierto.</param>
    /// <param name="windowsSays">Lo que Windows anotó de una caída después de esa hora, si se puede saber.</param>
    public Crash? Begin(string version, DateTime boot, Func<int, bool> running, Func<DateTime, string?> windowsSays)
    {
        Directory.CreateDirectory(paths.Root);
        var mark = ReadAll(paths.Session);
        var fields = (mark ?? "").Split('\n');
        var managed = ReadAll(ManagedCrash);
        var native = ReadAll(paths.NativeCrash);
        Crash? crash = null;
        if (mark != null && int.TryParse(fields[0], out var pid) && running(pid)) Log.Warn(Area.App, "Hay otro Nimbeat abierto con los mismos datos");
        else if (mark != null || managed != null)
        {
            var at = File.GetLastWriteTime(mark != null ? paths.Session : ManagedCrash);
            var doing = fields.Length > 3 ? fields[3].Trim() : "";
            var windows = managed == null && native == null && boot <= at ? windowsSays(at) : null;
            if (managed != null) crash = new(at, FirstLine(managed), managed);
            else if (native != null) crash = new(at, "Falló el motor o un componente de Windows: " + FirstLine(Readable(native)), Readable(native));
            else if (boot > at) Log.Info(Area.App, "El PC se apagó o se reinició con Nimbeat abierto");
            else crash = new(at, windows != null ? "Windows cerró la app por un error: " + FirstLine(windows) : "La app se cerró sin decir por qué", windows ?? "");
            if (crash != null)
            {
                var opened = fields.Length > 2 ? $"Abierta: {fields[1].Trim()} · versión {fields[2].Trim()}\n" : "";
                crash = crash with { Cause = Redactor.Clean(crash.Cause), Detail = Redactor.CleanLines($"{opened}{(doing.Length > 0 ? $"Hacía: {doing}\n" : "")}{crash.Detail}") };
                Log.Warn(Area.App, "La última vez la app se cerró sola: " + crash.Cause);
                Keep(crash);
            }
        }
        else if (native != null) Log.Warn(Area.Engine, "El motor anotó una falla que no cerró la app: " + FirstLine(Readable(native)));
        Delete(ManagedCrash);
        Delete(paths.NativeCrash);
        start = $"{Environment.ProcessId}\n{DateTime.Now.ToString(Stamp, CultureInfo.InvariantCulture)}\n{version}\n";
        Doing("abriendo");
        return crash;
    }

    /// <summary>Qué hace la app ahora («sonando», «leyendo una fuente»), para saberlo si se cierra sola.</summary>
    /// <param name="part">De quién es: el reproductor y la biblioteca trabajan a la vez, y se guarda lo de los dos.</param>
    public void Doing(string state, string part = "")
    {
        lock (doing)
        {
            doing[part] = state;
            Try(() => File.WriteAllText(paths.Session, start + string.Join(" · ", doing.Values.Where(d => d.Length > 0))));
        }
    }
    private readonly SortedDictionary<string, string> doing = new(StringComparer.Ordinal);

    /// <summary>La app se cierra como corresponde.</summary>
    public void End() { Delete(paths.Session); Delete(ManagedCrash); }

    /// <summary>Una excepción que va a cerrar la app: se guarda antes de cualquier otra cosa.</summary>
    public void Caught(Exception? e) => Try(() =>
    {
        Directory.CreateDirectory(paths.Root);
        File.WriteAllText(ManagedCrash, e == null ? "Una excepción sin datos" : Log.Describe(e));
    });

    /// <summary>El último cierre inesperado, para el informe.</summary>
    public string? Last() => Saved().FirstOrDefault() is { } f ? ReadAll(f.FullName) : null;

    private IEnumerable<FileInfo> Saved() => Directory.Exists(paths.Logs) ? new DirectoryInfo(paths.Logs).GetFiles("cierre-*.txt").OrderByDescending(f => f.Name) : [];

    private void Keep(Crash c) => Try(() =>
    {
        Directory.CreateDirectory(paths.Logs);
        File.WriteAllText(Path.Combine(paths.Logs, $"cierre-{c.At.ToString("yyyyMMdd-HHmmss", CultureInfo.InvariantCulture)}.txt"),
            $"{c.At.ToString(Stamp, CultureInfo.InvariantCulture)}\n{c.Cause}\n\n{c.Detail}");
        foreach (var old in Saved().Skip(Kept).ToList()) old.Delete();
    });

    /// <summary>
    /// Lo que escribió el motor, con los nombres de C++ legibles: <c>_ZN7nimbeat6Engine5startEv</c> es <c>nimbeat::Engine::start</c>.
    /// </summary>
    internal static string Readable(string native) => Mangled().Replace(native, m =>
    {
        var (s, i, parts) = (m.Groups[1].Value, 0, new List<string>());
        while (i < s.Length)
        {
            if (!char.IsAsciiDigit(s[i])) { i++; if (s[i - 1] == 'E') break; continue; }   // letras sueltas: constante, plantilla…
            var n = 0;
            while (i < s.Length && char.IsAsciiDigit(s[i])) n = n * 10 + (s[i++] - '0');
            if (n == 0 || i + n > s.Length) break;
            parts.Add(s.Substring(i, n));
            i += n;
            if (!m.Value.StartsWith("_ZN", StringComparison.Ordinal)) break;
        }
        return parts.Count == 0 ? m.Value : string.Join("::", parts);
    });

    private static string FirstLine(string text) => text.Split('\n').Select(l => l.Trim()).FirstOrDefault(l => l.Length > 0) ?? "";

    private static string? ReadAll(string path)
    {
        try { return File.Exists(path) ? File.ReadAllText(path, Encoding.UTF8) : null; }
        catch (IOException e) { Log.Warn(Area.App, "No se pudo leer " + path, e); return null; }
    }

    private static void Delete(string path) => Try(() => File.Delete(path));

    private static void Try(Action work)
    {
        try { work(); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.App, "No se pudo escribir la marca de sesión", e); }
    }

    [GeneratedRegex(@"\b_ZN?(\w+)")] private static partial Regex Mangled();
}
