using System.Diagnostics;
using System.Globalization;
using System.Runtime.InteropServices;
using Microsoft.Win32;
using Nimbeat.Diagnostics;

namespace Nimbeat.Shell;

/// <summary>Lo que se sabe del PC sin WinUI, sin la base y sin el motor: sirve también cuando la app no abre.</summary>
internal static partial class SystemInfo
{
    public static string App => $"Nimbeat {BuildInfo.Version}{(BuildInfo.Commit.Length > 7 ? $" ({BuildInfo.Commit[..7]})" : "")}";

    /// <summary>«Windows 11 24H2 (26100.2605)».</summary>
    public static string Windows
    {
        get
        {
            using var key = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows NT\CurrentVersion");
            var build = Environment.OSVersion.Version.Build;
            return $"Windows {(build >= 22000 ? 11 : 10)} {key?.GetValue("DisplayVersion")} ({build}.{key?.GetValue("UBR")})";
        }
    }

    /// <summary>Cuándo se encendió el PC.</summary>
    public static DateTime Boot => DateTime.Now - TimeSpan.FromMilliseconds(Environment.TickCount64);

    public static List<string> Lines() =>
    [
        $"{App} · {Windows}",
        $"{Environment.ProcessorCount} núcleos · {GC.GetGCMemoryInfo().TotalAvailableMemoryBytes >> 20} MB de memoria · idioma {CultureInfo.CurrentUICulture.Name} · {RuntimeInformation.ProcessArchitecture}",
        $"Encendido: {Boot.ToString("yyyy-MM-dd HH:mm", CultureInfo.InvariantCulture)} · Informe: {DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss", CultureInfo.InvariantCulture)}",
    ];

    /// <summary>
    /// Las salidas de sonido según el registro de Windows: «Altavoces (Realtek) · activa». No las abre ni le pregunta al motor.
    /// </summary>
    public static List<string> AudioDevices()
    {
        const string name = "{a45c254e-df1c-4efd-8020-67d146a850e0},2", hardware = "{b3f8fa53-0004-438e-9003-51a46e139bfc},6";
        var list = new List<string>();
        using var root = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\MMDevices\Audio\Render");
        foreach (var id in root?.GetSubKeyNames() ?? [])
        {
            using var device = root!.OpenSubKey(id);
            using var properties = device?.OpenSubKey("Properties");
            var state = (device?.GetValue("DeviceState") as int? ?? 0) & 0xF;
            if (state == 4) continue;   // ya no está en el PC
            list.Add($"{properties?.GetValue(name)} ({properties?.GetValue(hardware)}) · {state switch { 1 => "activa", 2 => "desactivada", 8 => "desconectada", _ => "estado " + state }}");
        }
        return list.Count > 0 ? list : ["Windows no tiene salidas de sonido"];
    }

    /// <summary>
    /// Lo que anotó Windows al cerrar la app por un error, después de <paramref name="since"/>: el módulo, el código y dónde. Hay caídas de
    /// WinUI que solo se ven aquí.
    /// </summary>
    public static string? CrashSaidByWindows(DateTime since)
    {
        foreach (var folder in new[] { Environment.SpecialFolder.LocalApplicationData, Environment.SpecialFolder.CommonApplicationData })
            foreach (var place in new[] { "ReportArchive", "ReportQueue" })
            {
                var dir = Path.Combine(Environment.GetFolderPath(folder), @"Microsoft\Windows\WER", place);
                try
                {
                    if (!Directory.Exists(dir)) continue;
                    var last = new DirectoryInfo(dir).GetDirectories("AppCrash_Nimbeat.exe*").Where(d => d.LastWriteTime >= since.AddMinutes(-1)).MaxBy(d => d.LastWriteTime);
                    if (last == null || !File.Exists(Path.Combine(last.FullName, "Report.wer"))) continue;
                    var fields = File.ReadAllLines(Path.Combine(last.FullName, "Report.wer")).Select(l => l.Split('=', 2)).Where(p => p.Length == 2).DistinctBy(p => p[0]).ToDictionary(p => p[0], p => p[1]);
                    var said = Enumerable.Range(0, 10).Where(i => fields.ContainsKey($"Sig[{i}].Value")).Select(i => $"{fields.GetValueOrDefault($"Sig[{i}].Name")}: {fields[$"Sig[{i}].Value"]}");
                    return $"{fields.GetValueOrDefault("Sig[3].Value")} {fields.GetValueOrDefault("Sig[6].Value")}\n" + string.Join('\n', said);
                }
                catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.App, "No se pudo leer el informe de errores de Windows", e); }
            }
        return null;
    }

    /// <summary>Si ese proceso es otro Nimbeat abierto.</summary>
    public static bool IsNimbeat(int pid)
    {
        if (pid == Environment.ProcessId) return false;
        try { using var p = Process.GetProcessById(pid); return p.ProcessName.Equals("Nimbeat", StringComparison.OrdinalIgnoreCase); }
        catch (ArgumentException) { return false; }   // ya no existe
    }

    /// <summary>Un aviso de Windows, sin la ventana de la app.</summary>
    public static void Message(string text) => MessageBoxW(0, text, "Nimbeat", 0x40);

    [LibraryImport("user32", StringMarshalling = StringMarshalling.Utf16)] private static partial int MessageBoxW(nint owner, string text, string title, uint type);
}
