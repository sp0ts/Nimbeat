using System.Globalization;
using System.IO.Compression;
using System.Text;

namespace Nimbeat.Diagnostics;

/// <summary>Una parte del informe: su título y sus líneas.</summary>
public sealed record ReportPart(string Title, IReadOnlyList<string> Lines);

/// <summary>
/// El informe que la persona manda cuando algo falla: un ZIP con <c>informe.txt</c> (versión, Windows, dispositivos de sonido, lo que
/// suena), los ajustes y los registros. Todo pasa por <see cref="Redactor"/>; las credenciales no se leen nunca.
/// </summary>
public static class DiagnosticReport
{
    public static string Text(IEnumerable<ReportPart> parts)
    {
        var b = new StringBuilder();
        foreach (var p in parts)
        {
            if (p.Lines.Count == 0) continue;
            if (b.Length > 0) b.Append('\n');
            if (p.Title.Length > 0) b.Append("== ").Append(p.Title).Append(" ==\n");
            foreach (var l in p.Lines) b.Append(Redactor.CleanLines(l)).Append('\n');
        }
        return b.ToString();
    }

    /// <summary>Crea el ZIP en <paramref name="folder"/> y devuelve su ruta.</summary>
    /// <param name="settings">Los ajustes que se pueden mostrar (<c>AppSettings.ForReport</c>).</param>
    public static string Save(AppPaths paths, string folder, IEnumerable<ReportPart> parts, string settings)
    {
        Directory.CreateDirectory(folder);
        var target = Path.Combine(folder, $"Nimbeat-diagnostico-{DateTime.Now.ToString("yyyyMMdd-HHmmss", CultureInfo.InvariantCulture)}.zip");
        var half = target + ".parcial";
        using (var zip = new ZipArchive(File.Create(half), ZipArchiveMode.Create, leaveOpen: false, Encoding.UTF8))
        {
            Add(zip, "informe.txt", Text(parts.Append(new ReportPart("Archivos de la app", Files(paths)))));
            Add(zip, "ajustes.json", settings);
            if (Directory.Exists(paths.Logs))
                foreach (var f in new DirectoryInfo(paths.Logs).GetFiles().OrderBy(f => f.Name))
                {
                    // La app puede estar escribiendo en él en este momento.
                    using var from = new FileStream(f.FullName, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
                    using var to = zip.CreateEntry("registros/" + f.Name, CompressionLevel.Optimal).Open();
                    from.CopyTo(to);
                }
        }
        File.Move(half, target, overwrite: true);
        return target;
    }

    private static void Add(ZipArchive zip, string name, string text)
    {
        using var to = zip.CreateEntry(name, CompressionLevel.Optimal).Open();
        to.Write(Encoding.UTF8.GetBytes(text));
    }

    /// <summary>Qué hay en la carpeta de datos y cuánto pesa, sin los nombres de lo que es de la persona.</summary>
    private static List<string> Files(AppPaths paths)
    {
        var root = new DirectoryInfo(paths.Root);
        if (!root.Exists) return ["La carpeta de datos no existe"];
        var lines = new List<string>();
        foreach (var f in root.GetFiles()) lines.Add($"{f.Name}: {f.Length / 1024} KB · {f.LastWriteTime.ToString("yyyy-MM-dd HH:mm", CultureInfo.InvariantCulture)}");
        foreach (var d in root.GetDirectories())
        {
            var all = d.GetFiles("*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true });
            lines.Add($"{d.Name}: {all.Length} archivos, {all.Sum(f => f.Length) >> 20} MB");
        }
        return lines;
    }
}
