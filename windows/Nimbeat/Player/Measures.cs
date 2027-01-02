using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;
using Nimbeat.Engine;

namespace Nimbeat.Player;

/// <summary>Lo que se mide (metas en docs/windows/PLAN-COMPLETO.md, sección 5): arranque, memoria, desplazamiento y cortes. Lo lee GitHub con <c>--informe</c>.</summary>
internal sealed partial class Measures
{
    private readonly List<string> lines = [];
    private readonly Stopwatch clock = Stopwatch.StartNew();

    /// <summary>Desde que Windows creó el proceso hasta el primer cuadro en pantalla.</summary>
    public double? StartupMs { get; private set; }
    public string? Scrolling { get; set; }
    /// <summary>Las frecuencias que acepta el dispositivo.</summary>
    public string? Rates { get; set; }

    public void FirstFrame() => StartupMs ??= (DateTime.Now - Process.GetCurrentProcess().StartTime).TotalMilliseconds;

    public void Add(string text)
    {
        lines.Add($"{clock.Elapsed:mm\\:ss}  {text}");
        if (lines.Count > 400) lines.RemoveAt(0);
    }

    public void Song(Song song, SongFormat? f, EngineStats s, string end)
    {
        var o = s.Output!;
        var measured = o.MeasuredRate > 0 ? $", medida {o.MeasuredRate:0.0} Hz" : "";
        Add($"«{song.Title}» {f?.Label}: {o.Kind}, {o.Format}, {o.Rate} Hz{measured}, cortes {s.Underruns}, tarde {o.Late} ({end})");
    }

    /// <summary>Lo medido, para el informe de diagnóstico. Los nombres de las canciones no van.</summary>
    public List<string> Lines() => [$"Arranque: {StartupMs:0} ms", $"Memoria: {Memory() / 1048576.0:0} MB", $"Desplazamiento: {Scrolling ?? "sin medir"}", $"El dispositivo acepta en {Rates ?? "—"}"];

    /// <summary>Lo medido y lo que sonó, para GitHub.</summary>
    public string Text(FilePlayer player)
    {
        var b = new StringBuilder();
        b.AppendLine($"Nimbeat {BuildInfo.Version} para Windows {Environment.OSVersion.Version}, {Environment.ProcessorCount} núcleos");
        foreach (var l in Lines()) b.AppendLine(l);
        b.AppendLine($"Salida: {player.Device?.Name ?? "predeterminada"}, {FilePlayer.Name(player.Mode)}, volumen {player.Volume * 100:0} %");
        if (player.Stats is { } s)
        {
            b.AppendLine($"Ahora: {player.FormatOf(player.Index)?.Label}, posición {s.Position:0.0} de {s.Duration:0.0} s, cortes {s.Underruns}");
            if (s.Output is { } o)
                b.AppendLine($"  {o.Kind} «{o.Device}», {o.Format}, {o.Rate} Hz, medida {o.MeasuredRate:0.0}, búfer {o.BufferMs:0.0} ms, tarde {o.Late}, DoP {s.Dop}, conversión «{s.Conversion}» {o.Error}");
        }
        b.AppendLine();
        foreach (var l in lines) b.AppendLine(l);
        return b.ToString();
    }

    /// <summary>
    /// La memoria que muestra el Administrador de tareas (espacio de trabajo privado). En Windows anteriores a 10 22H2 no
    /// se puede pedir y se devuelve el espacio de trabajo completo, que es más alto.
    /// </summary>
    public static unsafe long Memory()
    {
        var c = new Counters { Size = (uint)sizeof(Counters) };
        if (GetProcessMemoryInfo(GetCurrentProcess(), ref c, c.Size) && c.PrivateWorkingSet > 0) return (long)c.PrivateWorkingSet;
        return Environment.WorkingSet;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct Counters   // PROCESS_MEMORY_COUNTERS_EX2
    {
        public uint Size, PageFaults;
        public nuint PeakWorkingSet, WorkingSet, PeakPaged, Paged, PeakNonPaged, NonPaged, Pagefile, PeakPagefile, Private, PrivateWorkingSet;
        public ulong SharedCommit;
    }

    [LibraryImport("kernel32", EntryPoint = "K32GetProcessMemoryInfo")]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool GetProcessMemoryInfo(nint process, ref Counters counters, uint size);
    [LibraryImport("kernel32")] private static partial nint GetCurrentProcess();
}
