using Nimbeat.Diagnostics;
using Nimbeat.Engine;

namespace Nimbeat.Player;

/// <summary>Canciones que no son de la biblioteca: las que se abren o se sueltan en la ventana.</summary>
internal static class LooseFiles
{
    public static IEnumerable<string> Types => Extensions;
    private static readonly HashSet<string> Extensions = new(StringComparer.OrdinalIgnoreCase)
    {
        ".flac", ".wav", ".w64", ".aif", ".aiff", ".caf", ".m4a", ".mp3", ".aac", ".ogg", ".opus", ".ape", ".wv", ".tta", ".dsf", ".dff",
    };

    /// <summary>Las de esos archivos y carpetas, con sus etiquetas.</summary>
    public static Task<List<Song>> FindAsync(IReadOnlyList<string> paths) => Task.Run(() =>
    {
        var files = new List<string>();
        foreach (var p in paths)
        {
            if (Directory.Exists(p))
                files.AddRange(Directory.EnumerateFiles(p, "*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true })
                    .Where(IsSong).Order(StringComparer.OrdinalIgnoreCase).Take(500));
            else if (IsSong(p) && File.Exists(p)) files.Add(p);
        }
        Log.Info(Area.App, $"Abrir {files.Count} archivos");
        return files.ConvertAll(f =>
        {
            var (title, artist, album) = AudioEngine.Tags(f);
            return new Song(title.Length > 0 ? title : Path.GetFileNameWithoutExtension(f), artist, album) { File = f };
        });
    });

    private static bool IsSong(string path) => Extensions.Contains(Path.GetExtension(path));
}
