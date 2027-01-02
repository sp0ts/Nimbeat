using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace Nimbeat.Library;

/// <summary>
/// Normalización de nombres para agrupar, emparejar y buscar (D-52, D-56): la misma de <c>Names.kt</c>. Me gusta, letras y fotos de
/// artistas se guardan con estas claves: si cambian, esas marcas se pierden.
/// </summary>
public static partial class Names
{
    public const string UnknownArtist = "Artista desconocido", UnknownAlbum = "Álbum desconocido", Various = "Varios artistas";

    /// <summary>Clave sin mayúsculas, tildes ni signos: «Café  Tacvba!» y «cafe tacvba» dan la misma.</summary>
    public static string Key(string s)
    {
        var b = new StringBuilder(s.Length);
        var space = false;
        foreach (var rune in s.ToLowerInvariant().Normalize(NormalizationForm.FormD).EnumerateRunes())
        {
            switch (Rune.GetUnicodeCategory(rune))
            {
                case UnicodeCategory.NonSpacingMark: break;
                case UnicodeCategory.LowercaseLetter or UnicodeCategory.UppercaseLetter or UnicodeCategory.TitlecaseLetter or UnicodeCategory.ModifierLetter
                    or UnicodeCategory.OtherLetter or UnicodeCategory.DecimalDigitNumber or UnicodeCategory.LetterNumber or UnicodeCategory.OtherNumber:
                    if (space && b.Length > 0) b.Append(' ');
                    space = false;
                    b.Append(rune.ToString());
                    break;
                default: space = true; break;
            }
        }
        return b.ToString();
    }

    /// <summary>
    /// Artistas de un texto de etiqueta (D-56): separados por «;» o « / » (con espacios: «AC/DC» es uno solo), más los invitados de
    /// «feat.». Sin repetidos y en orden.
    /// </summary>
    public static List<string> SplitArtists(string text)
    {
        var (names, seen) = (new List<string>(), new HashSet<string>());
        foreach (var part in Separators().Split(text))
        {
            var (main, guests) = Featuring(part);
            foreach (var name in guests.Prepend(main).Select(n => n.Trim()))
                if (Key(name) is { Length: > 0 } key && seen.Add(key)) names.Add(name);
        }
        return names;
    }

    /// <summary>Invitados de «Canción (feat. X &amp; Y)»: la canción sin el feat y los invitados.</summary>
    public static (string Title, List<string> Guests) Featuring(string title)
    {
        var m = Feat().Match(title);
        if (!m.Success) return (title, []);
        return (title[..m.Index].Trim(), GuestSeparators().Split(m.Groups[1].Value).Select(g => g.Trim()).Where(g => g.Length > 0).ToList());
    }

    /// <summary>Las palabras de la clave de un texto.</summary>
    public static IEnumerable<string> Words(string text) => Key(text).Split(' ', StringSplitOptions.RemoveEmptyEntries);

    /// <summary>Búsqueda por palabras: «beat abb» encuentra «Abbey Road» de The Beatles.</summary>
    public static string FtsQuery(string text) => string.Join(' ', Words(text).Select(w => w + "*"));
    /// <summary>Para buscar en las claves: «%te%para%» (sin tildes ni signos).</summary>
    public static string LikePattern(string text) => "%" + string.Join('%', Words(text)) + "%";

    [GeneratedRegex(@"\s*;\s*|\s+/\s+|\u0000")] private static partial Regex Separators();
    [GeneratedRegex(@"\s*(?:,|&)\s*")] private static partial Regex GuestSeparators();
    [GeneratedRegex(@"\s*[(\[]?\s*\b(?:feat\.?|ft\.|featuring)\s+(.+?)\s*[)\]]?\s*$", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant)] private static partial Regex Feat();
}
