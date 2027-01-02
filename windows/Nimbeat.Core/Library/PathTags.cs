// Portado de Mod Aurora (sp0ts/ModAurora, DropboxPathTags), Apache 2.0, por el camino de library/…/PathTags.kt. Ver D-91.
using System.Globalization;
using System.Text.RegularExpressions;

namespace Nimbeat.Library;

/// <summary>Lo que se deduce de una ruta como «Artista/Álbum/01 - Título.flac» cuando el archivo no trae etiquetas. Lo que falta queda vacío: <see cref="Librarian"/> pone «Artista desconocido».</summary>
public sealed partial record PathTags(string Title, string Artist, string Album, int Track, int Disc)
{
    /// <summary>La carpeta es de un disco de un álbum: «CD1», «Disco 2».</summary>
    public static bool IsDisc(string folder) => DiscFolder().IsMatch(folder);

    public static PathTags Parse(string path)
    {
        var folders = path.Split('/').Where(p => !string.IsNullOrWhiteSpace(p)).ToList();
        var (file, disc, track, artist, album) = (folders.Count > 0 ? folders[^1] : "", 0, 0, "", "");
        if (folders.Count > 0) folders.RemoveAt(folders.Count - 1);
        if (folders.Count > 0 && DiscFolder().Match(folders[^1]) is { Success: true } d)
        {
            disc = int.Parse(d.Groups[1].Value, CultureInfo.InvariantCulture);
            folders.RemoveAt(folders.Count - 1);
        }
        if (folders.Count >= 2) (artist, album) = (folders[^2], folders[^1]);
        else if (folders.Count == 1) (artist, album) = folders[0].Split(" - ", 2) is [var a, var b] ? (a, b) : ("", folders[0]);

        var title = file.LastIndexOf('.') is > 0 and var dot ? file[..dot] : file;
        if (Numbered().Match(title) is { Success: true } m)
        {
            track = int.Parse(m.Groups[2].Value, CultureInfo.InvariantCulture);
            if (m.Groups[1].Success && disc == 0) disc = int.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture);
            title = m.Groups[3].Value;
        }
        // «Artista - Título» en el nombre: sirve si las carpetas no dieron artista, y sobra si lo repite.
        if (title.Split(" - ", 2) is [var who, var rest])
        {
            if (string.IsNullOrWhiteSpace(artist)) (artist, title) = (who, rest);
            else if (string.Equals(who.Trim(), artist.Trim(), StringComparison.OrdinalIgnoreCase)) title = rest;
        }
        return new(title.Trim() is { Length: > 0 } t ? t : file, artist.Trim(), album.Trim(), track, disc);
    }

    [GeneratedRegex(@"^(?:cd|disc|disk|disco)\s*[-_.]?\s*([0-9]{1,2})$", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant)] private static partial Regex DiscFolder();
    // «1-02 Título», «02 - Título», «02. Título», «02_Título».
    [GeneratedRegex(@"^(?:([0-9]{1,2})[-.])?([0-9]{1,3})\s*(?:[-._)]\s*|\s+)(.+)$", RegexOptions.Singleline)] private static partial Regex Numbered();
}
