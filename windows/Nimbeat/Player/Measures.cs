using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;

namespace Nimbeat.Player;

/// <summary>Lo que se mide (metas en docs/windows/PLAN-COMPLETO.md, sección 5): arranque, memoria, desplazamiento y cortes. Lo lee GitHub con <c>--informe</c>.</summary>
internal sealed partial class Measures
{
    private readonly MusicPlayer player;
    private (Song Song, SongFormat? Format, EngineStats? Stats) last;
    private string sounded = "";   // la última salida por la que se oyó algo, y su ruta
    private readonly List<string> lines = [];
    private readonly Stopwatch clock = Stopwatch.StartNew();

    /// <summary>Desde que Windows creó el proceso hasta el primer cuadro en pantalla.</summary>
    public double? StartupMs { get; private set; }
    public string? Scrolling { get; set; }

    public Measures(MusicPlayer player)
    {
        this.player = player;
        player.Changed += () =>
        {
            if (player.Stats is not { Output: { Running: true } } s || player.Current is not { } song || song.Key != s.Track) return;
            if (last.Song != null && last.Song != song) Close();
            last = (song, player.Format, s);
            if (s.Position > 0.3 && player.Playing && player.Path is { } path)
                sounded = $"Sonó por {s.Output}\nRuta: {path.Title}. {path.Note}\n" + string.Join('\n', path.Steps.Select(x => $"  {(x.Changed ? "!" : "·")} {x.Name}: {x.Value}"));
        };
        player.Said += (text, problem) => Add((problem ? "Error: " : "Aviso: ") + text);
    }

    // Cada canción que sonó, con cómo salió.
    private void Close()
    {
        if (last is not (var song, var f, { Output: { } o } s)) return;
        Add($"«{song.Title}» {f?.Label}: {o.Kind}, {o.Format}, {o.Rate} Hz{(o.MeasuredRate > 0 ? $", medida {o.MeasuredRate:0.0} Hz" : "")}, hasta {s.Position:0.0} de {s.Duration:0.0} s, cortes {s.Underruns}, tarde {o.Late}");
        last = default;
    }

    public void FirstFrame() => StartupMs ??= (DateTime.Now - Process.GetCurrentProcess().StartTime).TotalMilliseconds;

    public void Add(string text)
    {
        lines.Add($"{clock.Elapsed:mm\\:ss}  {text}");
        if (lines.Count > 400) lines.RemoveAt(0);
    }

    /// <summary>Lo medido, para el informe de diagnóstico. Los nombres de las canciones no van.</summary>
    public List<string> Lines() => [$"Arranque: {StartupMs:0} ms", $"Memoria: {Memory() / 1048576.0:0} MB", $"Desplazamiento: {Scrolling ?? "sin medir"}", "Acepta en exclusivo: " + (player.Accepted.Count == 0 ? "—" : string.Join(", ", player.Accepted.Select(f => $"{f.Rate}/{f.Bits}")))];

    /// <summary>Lo medido y lo que sonó, para GitHub: <c>medir.ps1</c> exige la línea «Sonó por».</summary>
    public string Text()
    {
        Close();
        var b = new StringBuilder();
        b.AppendLine($"Nimbeat {BuildInfo.Version} para Windows {Environment.OSVersion.Version}, {Environment.ProcessorCount} núcleos");
        foreach (var l in Lines()) b.AppendLine(l);
        b.AppendLine($"Salida: {player.Here?.Name ?? "ninguna"} ({player.Here?.Kind}), volumen {player.Volume * 100:0} % ({player.VolumeControl})");
        b.AppendLine(sounded.Length > 0 ? sounded : "No sonó nada");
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
