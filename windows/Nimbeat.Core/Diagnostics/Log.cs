using System.Globalization;
using System.Runtime.CompilerServices;
using System.Text;

namespace Nimbeat.Diagnostics;

public enum Level { Info, Warning, Error }

/// <summary>De qué parte de la app es una línea del registro.</summary>
public enum Area { App, Engine, Output, Source, Scan, Network, Data, Interface }

public sealed record LogLine(DateTime At, Level Level, Area Area, string Code, string Text, string Detail);

/// <summary>
/// El registro de la app: <c>%LOCALAPPDATA%\Nimbeat\registros\nimbeat.log</c>. Cada línea se escribe al momento, sin esperar en
/// memoria, para que sobreviva a una caída; todo pasa antes por <see cref="Redactor"/>. Se puede usar desde cualquier hilo y nunca lanza.
/// <para>Un error devuelve un código corto, como <c>RED-3F9A</c>, que se muestra a la persona. El mismo problema da siempre el mismo
/// código: buscarlo en el registro lleva a la causa y a la pila.</para>
/// </summary>
public static class Log
{
    /// <summary>Al pasar de aquí, el archivo se guarda con su fecha y empieza otro.</summary>
    public static long MaxFile { get; internal set; } = 1 << 20;
    /// <summary>Lo que pueden ocupar todos juntos: al pasarse se borra el más viejo.</summary>
    public static long MaxTotal { get; internal set; } = 8 << 20;
    public const string Current = "nimbeat.log";
    private const int Kept = 400;

    private static readonly Lock Gate = new();
    private static readonly Queue<LogLine> Recent = new();
    private static string? folder;
    private static FileStream? file;
    private static bool broken;
    private static int errors;
    private static long count;

    /// <summary>Errores anotados desde que se abrió la app. Lo usa el recorrido automático.</summary>
    public static int Errors => Volatile.Read(ref errors);
    public static long Count => Interlocked.Read(ref count);
    /// <summary>Se anotó algo. Llega por el hilo que lo anotó.</summary>
    public static event Action<LogLine>? Added;

    /// <summary>Empieza a escribir en <paramref name="dir"/>. Lo anotado antes, que quedó en memoria, se escribe primero.</summary>
    public static void Open(string dir)
    {
        lock (Gate)
        {
            Close();
            folder = dir;
            foreach (var line in Recent) Write(line);
        }
    }

    public static void Close() { lock (Gate) { file?.Dispose(); file = null; folder = null; } }

    public static void Info(Area area, string text) => Add(Level.Info, area, "", text, "");
    public static void Warn(Area area, string text, Exception? e = null) => Add(Level.Warning, area, "", text, e == null ? "" : Describe(e));

    /// <summary>Anota un error con su causa y su pila, también si la app lo resuelve sola. Devuelve su código.</summary>
    public static string Error(Area area, string text, Exception? e = null, [CallerFilePath] string from = "", [CallerMemberName] string member = "")
    {
        var code = CodeOf(area, e, Path.GetFileNameWithoutExtension(from.Replace('\\', '/')) + "." + member);
        Interlocked.Increment(ref errors);
        Add(Level.Error, area, code, text, e == null ? "" : Describe(e));
        return code;
    }

    /// <summary>Las últimas líneas, la más nueva al final.</summary>
    public static List<LogLine> Last(int most = Kept) { lock (Gate) return [.. Recent.Skip(Math.Max(0, Recent.Count - most))]; }

    public static string Name(Area area) => area switch
    {
        Area.App => "app", Area.Engine => "motor", Area.Output => "salida", Area.Source => "fuente", Area.Scan => "escaneo",
        Area.Network => "red", Area.Data => "base", _ => "interfaz",
    };

    public static string LevelName(Level level) => level switch { Level.Error => "ERROR", Level.Warning => "AVISO", _ => "-    " };

    /// <summary>«2027-01-02 21:31:04.120  ERROR  red  RED-3F9A  No se pudo…», y debajo la causa y la pila, con sangría.</summary>
    public static string Format(LogLine l)
    {
        var b = new StringBuilder();
        b.Append(l.At.ToString("yyyy-MM-dd HH:mm:ss.fff", CultureInfo.InvariantCulture)).Append("  ")
            .Append(LevelName(l.Level)).Append("  ").Append(Name(l.Area).PadRight(8)).Append("  ");
        if (l.Code.Length > 0) b.Append(l.Code).Append("  ");
        b.Append(l.Text);
        foreach (var d in l.Detail.Split('\n', StringSplitOptions.RemoveEmptyEntries)) b.Append("\n    ").Append(d.TrimEnd());
        return b.ToString();
    }

    private static string CodeOf(Area area, Exception? e, string where)
    {
        uint hash = 2166136261;   // FNV-1a: el mismo en cada ejecución, a diferencia de GetHashCode
        void Mix(string s) { foreach (var c in s) hash = (hash ^ c) * 16777619; }
        Mix(where);
        for (var x = e; x != null; x = x.InnerException) Mix(x.GetType().Name);
        var prefix = area switch
        {
            Area.App => "APP", Area.Engine => "MOT", Area.Output => "SAL", Area.Source => "FTE", Area.Scan => "ESC", Area.Network => "RED", Area.Data => "BAS", _ => "INT",
        };
        return $"{prefix}-{(hash ^ hash >> 16) & 0xFFFF:X4}";
    }

    /// <summary>La clase, el mensaje y la pila de un error y de los que lo causaron.</summary>
    public static string Describe(Exception e)
    {
        var b = new StringBuilder();
        var depth = 0;
        for (Exception? x = e; x != null && depth < 6; x = x.InnerException, depth++)
        {
            b.Append(depth == 0 ? "" : "por: ").Append(x.GetType().Name).Append(": ").Append(x.Message.ReplaceLineEndings(" "));
            if (x.HResult != 0 && !x.Message.Contains($"{x.HResult:X8}", StringComparison.Ordinal)) b.Append($" (0x{x.HResult:X8})");
            b.Append('\n');
            if (x.StackTrace is { } stack) b.Append(stack).Append('\n');
        }
        return b.ToString();
    }

    private static void Add(Level level, Area area, string code, string text, string detail)
    {
        var line = new LogLine(DateTime.Now, level, area, code, Redactor.Clean(text.ReplaceLineEndings(" ")), detail.Length == 0 ? "" : Redactor.CleanLines(detail));
        lock (Gate)
        {
            Recent.Enqueue(line);
            if (Recent.Count > Kept) Recent.Dequeue();
            count++;
            Write(line);
        }
        Added?.Invoke(line);
    }

    private static void Write(LogLine line)
    {
        if (folder == null) return;
        try
        {
            if (file == null)
            {
                Directory.CreateDirectory(folder);
                // Sin búfer propio: cada línea llega a Windows enseguida y sobrevive aunque la app se caiga.
                file = new FileStream(Path.Combine(folder, Current), FileMode.Append, FileAccess.Write, FileShare.ReadWrite | FileShare.Delete, bufferSize: 0);
            }
            file.Write(Encoding.UTF8.GetBytes(Format(line) + "\n"));
            broken = false;
            if (file.Length > MaxFile) Roll();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // Un disco lleno o sin permiso no puede detener la app. Queda en memoria, y va al informe.
            file = null;
            if (!broken) Recent.Enqueue(line with { Level = Level.Warning, Area = Area.App, Code = "", Text = "No se pudo escribir el registro: " + Redactor.Clean(e.Message), Detail = "" });
            broken = true;
        }
    }

    private static void Roll()
    {
        file!.Dispose();
        file = null;
        var name = $"nimbeat-{DateTime.Now.ToString("yyyyMMdd-HHmmss-fff", CultureInfo.InvariantCulture)}.log";
        File.Move(Path.Combine(folder!, Current), Path.Combine(folder!, name), overwrite: true);
        var total = 0L;
        foreach (var old in new DirectoryInfo(folder!).GetFiles("*.*").OrderByDescending(f => f.Name == Current).ThenByDescending(f => f.LastWriteTimeUtc).ThenByDescending(f => f.Name))
        {
            total += old.Length;
            if (total > MaxTotal) old.Delete();
        }
    }
}
