using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;
using Nimbeat.Lab.Engine;

namespace Nimbeat.Lab.Player;

/// <summary>Lo que se mide en la W0 (metas en docs/windows/PLAN-W0.md), y el informe que el usuario copia.</summary>
internal sealed partial class Report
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

    public string Text(LabPlayer player)
    {
        var b = new StringBuilder();
        b.AppendLine($"Nimbeat Lab para Windows {typeof(Report).Assembly.GetName().Version?.ToString(3)}");
        b.AppendLine($"Windows {Environment.OSVersion.Version}, {Environment.ProcessorCount} núcleos");
        b.AppendLine($"Arranque: {StartupMs:0} ms");
        b.AppendLine($"Memoria: {Memory() / 1048576.0:0} MB");
        b.AppendLine($"Desplazamiento: {Scrolling ?? "sin medir"}");
        b.AppendLine($"Salida: {player.Device?.Name ?? "predeterminada"}, {LabPlayer.Name(player.Mode)}, volumen {player.Volume:P0}");
        b.AppendLine($"El dispositivo acepta en {Rates ?? "—"}");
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
