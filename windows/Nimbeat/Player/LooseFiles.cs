using Nimbeat.Diagnostics;
using Nimbeat.Engine;
using Nimbeat.Scan;

namespace Nimbeat.Player;

/// <summary>Canciones que no son de la biblioteca: las que se abren o se sueltan en la ventana.</summary>
internal static class LooseFiles
{
    public static IEnumerable<string> Types => AudioFiles.Extensions.Select(e => "." + e);

    /// <summary>Las de esos archivos y carpetas, con sus etiquetas.</summary>
    public static Task<List<Song>> FindAsync(IReadOnlyList<string> paths) => Task.Run(() =>
    {
        var files = new List<string>();
        foreach (var p in paths)
        {
            if (Directory.Exists(p))
                files.AddRange(Directory.EnumerateFiles(p, "*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true })
                    .Where(AudioFiles.IsSong).Order(StringComparer.OrdinalIgnoreCase).Take(500));
            else if (AudioFiles.IsSong(p) && File.Exists(p)) files.Add(p);
        }
        Log.Info(Area.App, $"Abrir {files.Count} archivos");
        return files.ConvertAll(f =>
        {
            var (title, artist, album) = AudioEngine.Tags(f);
            return new Song(title.Length > 0 ? title : Path.GetFileNameWithoutExtension(f), artist, album) { File = f };
        });
    });
}
