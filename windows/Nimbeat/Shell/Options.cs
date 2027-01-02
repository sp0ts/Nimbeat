namespace Nimbeat.Shell;

/// <summary>
/// Lo que se puede pedir al abrir la app, además de canciones y carpetas:
/// <list type="bullet">
/// <item><c>--diagnostico [carpeta]</c>: guarda el informe en el Escritorio (o en esa carpeta) y termina, sin abrir la ventana.</item>
/// <item><c>--seguro</c>: abre sin fuentes ni salida de audio.</item>
/// <item><c>--datos carpeta</c>: usa otra carpeta de datos. <c>--muestra</c>: con la biblioteca de ejemplo, en una base nueva.</item>
/// <item><c>--recorrido carpeta</c>: pasa por todas las pantallas en claro, oscuro e inglés, guarda una captura de cada una y termina; con código
/// distinto de 0 si algo falló.</item>
/// <item><c>--biblioteca carpeta</c>, con <c>--recorrido</c>: en vez de las pantallas, agrega esa carpeta de verdad, la escanea, la cambia y reproduce una canción.</item>
/// <item>Para las pruebas: <c>--pantalla nombre</c> (las de <c>MainWindow.Screens</c>), <c>--tema claro|oscuro</c>, <c>--idioma es|en</c>,
/// <c>--salida exclusivo|compartido|silencio</c>, <c>--desplazar</c> (mide la lista), <c>--informe archivo --segundos n</c> (guarda las
/// mediciones y cierra).</item>
/// </list>
/// </summary>
internal sealed record Options
{
    public List<string> Songs { get; } = [];
    public bool Report { get; private set; }
    public string ReportFolder { get; private set; } = "";
    public bool Safe { get; private set; }
    public string Data { get; private set; } = "";
    public bool Sample { get; private set; }
    public string Tour { get; private set; } = "";
    public string Library { get; private set; } = "";
    public string Screen { get; private set; } = "";
    public bool? Dark { get; private set; }
    public string Language { get; private set; } = "";
    public string Output { get; private set; } = "";
    public bool Scroll { get; private set; }
    public string Measures { get; private set; } = "";
    public int Seconds { get; private set; } = 10;

    public static Options Parse(string[] args)
    {
        var o = new Options();
        for (var i = 0; i < args.Length; i++)
        {
            string Value() => i + 1 < args.Length && !args[i + 1].StartsWith("--", StringComparison.Ordinal) ? args[++i] : "";
            switch (args[i])
            {
                case "--diagnostico": (o.Report, o.ReportFolder) = (true, Value()); break;
                case "--seguro": o.Safe = true; break;
                case "--datos": o.Data = Value(); break;
                case "--muestra": o.Sample = true; break;
                case "--recorrido": o.Tour = Value(); break;
                case "--biblioteca": o.Library = Value(); break;
                case "--pantalla": o.Screen = Value(); break;
                case "--tema": o.Dark = Value() == "oscuro"; break;
                case "--idioma": o.Language = Value(); break;
                case "--salida": o.Output = Value(); break;
                case "--desplazar": o.Scroll = true; break;
                case "--informe": o.Measures = Value(); break;
                case "--segundos": o.Seconds = int.TryParse(Value(), out var n) ? n : o.Seconds; break;
                default: o.Songs.Add(args[i]); break;
            }
        }
        return o;
    }

    /// <summary>La carpeta de datos. La muestra y el recorrido nunca usan la de la persona: sin <c>--datos</c>, van a una temporal nueva.</summary>
    public AppPaths Paths()
    {
        var own = AppPaths.Default;
        if (Data.Length > 0 && !(Sample && string.Equals(Path.GetFullPath(Data).TrimEnd('\\'), own.Root, StringComparison.OrdinalIgnoreCase))) return new AppPaths(Data);
        return Sample || Tour.Length > 0 ? new AppPaths(Path.Combine(Path.GetTempPath(), $"Nimbeat-muestra-{Environment.ProcessId}")) : own;
    }
}
