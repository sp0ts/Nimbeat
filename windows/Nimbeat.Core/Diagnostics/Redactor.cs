using System.Text.RegularExpressions;

namespace Nimbeat.Diagnostics;

/// <summary>
/// Tapa lo que identifica a la persona o abre su cuenta, antes de escribirlo en el registro. Son las reglas de Android
/// (<c>OpenTrouble.clean</c>, D-342) y las de Windows: rutas con letra de unidad, la carpeta del usuario y el nombre de la cuenta. De una
/// dirección queda el servidor, y de un archivo, su tipo. Quedan el código HTTP, la clase del error y lo que dice. Las carpetas de
/// la propia app se dejan, sin lo que va antes: <c>%NIMBEAT%\library.db</c>.
/// </summary>
public static partial class Redactor
{
    /// <summary>Lo que se mira de un mensaje, y lo que se bota al final si era más largo: el corte puede dejar media clave a la vista.</summary>
    internal const int Most = 2_000;
    private const int Tail = 120;

    private static readonly List<(string Path, string Name)> Known = [];
    private static readonly string User = Environment.UserName, Machine = Environment.MachineName;

    /// <summary>Una carpeta de la app que se puede nombrar, como <c>%NIMBEAT%</c>.</summary>
    public static void Name(string path, string name)
    {
        path = path.TrimEnd('\\', '/');
        if (path.Length < 4) return;
        lock (Known) { Known.RemoveAll(k => k.Name == name); Known.Add((path, name)); Known.Sort((a, b) => b.Path.Length - a.Path.Length); }
    }

    /// <summary>Un texto de una línea, listo para el registro.</summary>
    public static string Clean(string text)
    {
        var cut = text.Length > Most;
        var from = cut ? text[..Most] : text;
        lock (Known) foreach (var (path, name) in Known) from = from.Replace(path, name, StringComparison.OrdinalIgnoreCase);
        from = FileScheme().Replace(from, "file:/");
        var all = from;
        var done = Url().Replace(from, m =>
        {
            var rest = m.Groups[2].Value;
            // Cortada antes de la ruta, no se sabe si eso era el servidor o el usuario.
            var host = cut && m.Index + m.Length == all.Length && rest.IndexOfAny(['/', '?', '#']) < 0 ? "…" : Host(rest);
            return $"{m.Groups[1].Value}://{host}/…";
        });
        done = Login().Replace(done, "<cuenta>@$1");
        done = Share().Replace(done, m => $@"\\{m.Groups[1].Value}\…{Ending(m.Value)}");
        done = Drive().Replace(done, m => $@"{m.Groups[1].Value}:\…{Ending(m.Value)}");
        done = UnixPath().Replace(done, m => "/…" + Ending(m.Value));
        done = SongPath().Replace(done, m => m.Value[0] == '%' ? m.Value : "…" + Ending(m.Value));
        done = Jwt().Replace(done, "<oculto>");
        done = Query().Replace(done, "?…");
        done = Mail().Replace(done, "<cuenta>");
        done = Bearer().Replace(done, "<oculto>");
        done = Secret().Replace(done, "$1 <oculto>");
        done = Quoted().Replace(done, "$1$2<cuenta>");
        done = Named().Replace(done, "$1$2 <cuenta>");
        done = LongKey().Replace(done, m => LooksRandom(m.Value) ? "<oculto>" : m.Value);
        done = HideOwn(HideOwn(done, User, "<usuario>"), Machine, "<equipo>");
        if (!cut) return done;
        done = HalfPath().Replace(done, "…");
        var sure = CleanUrl().Matches(done) is { Count: > 0 } urls ? urls[^1].Index + urls[^1].Length : ErrorClass().Match(done).Length;
        var end = Math.Max(sure, done.Length - Tail);
        while (end > sure && !char.IsWhiteSpace(done[end - 1])) end--;
        return done[..end] + "…";
    }

    /// <summary>Un texto de varias líneas, como una pila: cada línea por separado.</summary>
    public static string CleanLines(string text) => string.Join('\n', text.ReplaceLineEndings("\n").Split('\n').Select(Clean));

    // Un nombre de tres letras o menos aparece dentro de cualquier texto: taparlo lo dejaría ilegible.
    private static string HideOwn(string text, string name, string with) =>
        name.Length < 4 || !text.Contains(name, StringComparison.OrdinalIgnoreCase) ? text
            : Regex.Replace(text, $@"(?<![\w.]){Regex.Escape(name)}(?![\w.(])", with, RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);

    private static string Ending(string path) => AudioEnding().Match(path).Value;

    /// <summary>El servidor de una dirección. Una clave puede llevar «@» y «/»: si no se sabe dónde termina, no se dice ni el servidor.</summary>
    private static string Host(string rest)
    {
        static string Place(string s) { var end = s.IndexOfAny(['/', '?', '#']); return end < 0 ? s : s[..end]; }
        var first = Place(rest);
        var found = HostName().IsMatch(first) ? first
            : first.Contains('@') && !rest[first.Length..].Contains('@') ? first[(first.LastIndexOf('@') + 1)..]
            : !first.Contains('@') && rest.Count(c => c == '@') == 1 ? Place(rest[(rest.IndexOf('@') + 1)..]) : "";
        return HostName().IsMatch(found) ? found : "…";
    }

    /// <summary>Una clave mezcla letras y cifras. El identificador de un dispositivo (un GUID) no es un secreto.</summary>
    private static bool LooksRandom(string s) => s.Any(char.IsAsciiDigit) && s.Any(char.IsAsciiLetter) && !Guid.TryParse(s, out _);

    private const RegexOptions Plain = RegexOptions.CultureInvariant, NoCase = Plain | RegexOptions.IgnoreCase;
    private const string Audio = @"(?:flac|mp3|m4a|m4b|mp4|aac|ogg|oga|opus|wav|w64|aiff?|ape|wv|tak|tta|dsf|dff|alac|mka|wma|cue|m3u8?|pls|lrc|jpe?g|png|webp|part|tmp)\b";
    /// <summary>Un nombre de carpeta puede llevar espacios: el espacio es de la ruta si poco después hay otra barra o un archivo.</summary>
    private const string Gap = @" (?!HTTP|\(|https?:)(?=[^:""'\n·/\\]{0,60}(?:[/\\]|\." + Audio + "))";

    [GeneratedRegex(@"\bfile:/+", NoCase)] private static partial Regex FileScheme();
    [GeneratedRegex(@"\b([a-z][a-z0-9+.-]*)://((?:[^\s""'<>]|" + Gap + ")+)", NoCase)] private static partial Regex Url();
    [GeneratedRegex(@"^(?:[\w.-]+(?::\d+)?|\[[0-9a-fA-F:.%]+\](?::\d+)?)\z", Plain)] private static partial Regex HostName();
    [GeneratedRegex(@"(?<![\w/])[\w.+%-]+:[^\s@/:]+@([\w.-]+)", Plain)] private static partial Regex Login();
    [GeneratedRegex(@"\\\\([^\\\s""']+)\\(?:[^\s""'<>:]|" + Gap + ")*", NoCase)] private static partial Regex Share();
    [GeneratedRegex(@"(?<!\w)([a-z]):[\\/](?![\\/])(?:[^\s""'<>:|]|" + Gap + ")*", NoCase)] private static partial Regex Drive();
    [GeneratedRegex(@"(?<![\w/…])/(?=[^/\s…])(?:[^\s""'<>:]|" + Gap + ")*", NoCase)] private static partial Regex UnixPath();
    [GeneratedRegex(@"[^\s""'<>:/\\…]+[/\\](?:[^\s""'<>:…]|" + Gap + @")*\." + Audio, NoCase)] private static partial Regex SongPath();
    [GeneratedRegex(@"\." + Audio + @"\z", NoCase)] private static partial Regex AudioEnding();
    [GeneratedRegex(@"[?&]?\b[\w.-]+=[^\s&""'<>]*(?:&[^\s&""'<>]*)+|[?&][\w.-]+=[^\s&""'<>]*|\b[utsp]=[^\s&,;]+", Plain)] private static partial Regex Query();
    [GeneratedRegex(@"[\w.+-]+@(?![0-9a-f]{5,8}\b)[\w-]+(\.[\w-]+)*", Plain)] private static partial Regex Mail();
    [GeneratedRegex(@"\b(bearer|basic)\s+[^\s<]\S*", NoCase)] private static partial Regex Bearer();
    [GeneratedRegex(@"\beyJ[\w-]{10,}(?:\.[\w-]*)*", Plain)] private static partial Regex Jwt();
    /// <summary>La clave de un JSON, una cabecera o un parámetro; no el nombre de un error («DropboxAuthException: …»).</summary>
    [GeneratedRegex(@"\b(?![\w.]*(?:exception|error)\b)([\w-]*(?:token|password|passwd|passphrase|pwd|clave|contraseña|secret|api[_-]?key|signature|" +
        @"credentials?|cookie|session\w*|auth\w*|x-plex-\w+|user|user[_-]?name|user[_-]?id|usuario|login|e?mail|account[_-]?id))\b[""']?\s*[=:]\s*" +
        @"(?:""[^""]*""?|'[^']*'?|[^\s&,;\}<][^\s&,;\}]*)", NoCase)]
    private static partial Regex Secret();
    /// <summary>Un nombre de usuario en una frase: entre comillas, o en las que usan los servidores FTP y SMB.</summary>
    [GeneratedRegex(@"\b(for|user|username|usuario|account|cuenta|login)(\s+)(?:""[^""]*""|'[^']*'|«[^»]*»|“[^”]*”)", NoCase)] private static partial Regex Quoted();
    [GeneratedRegex(@"\b(for user|del? usuario)\s+[^\s:,;()]+|\b(user)\s+\S+(?=\s+(?:cannot|can't|not logged|logged in|access denied|login))", NoCase)] private static partial Regex Named();
    [GeneratedRegex(@"(?<![\w.\\-])[\w-]{32,}(?![\w.(\\-])", Plain)] private static partial Regex LongKey();
    /// <summary>Una ruta sin barra al principio se reconoce por su tipo de archivo, que quedó del otro lado del corte.</summary>
    [GeneratedRegex(@"[^\s""'<>:/\\…]+[/\\][^""'<>:…]*\z", Plain)] private static partial Regex HalfPath();
    [GeneratedRegex(@"://[^\s/]*/…", Plain)] private static partial Regex CleanUrl();
    [GeneratedRegex(@"^\w*(?:Exception|Error)\b:? ?", Plain)] private static partial Regex ErrorClass();
}
