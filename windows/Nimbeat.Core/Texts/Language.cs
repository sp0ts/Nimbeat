using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace Nimbeat.Texts;

public enum Language { Spanish, English }

/// <summary>
/// Los textos de la app, en español e inglés. Cada uno es una propiedad con los dos idiomas juntos, así que no puede faltar
/// ninguno y una clave mal escrita no compila: <c>Tx.tab_home</c>, <c>Tx.add_n(nombre)</c>, <c>Tx.songs_n(3)</c>. Las claves son las
/// de la maqueta (codigo/textos.js) y las de strings.xml. Para traer más: windows/textos.mjs.
/// </summary>
public static partial class Tx
{
    private static volatile int current = (int)FromWindows();

    /// <summary>El idioma en uso. Al cambiarlo, la interfaz se vuelve a dibujar con <see cref="LanguageChanged"/>.</summary>
    public static Language Language
    {
        get => (Language)current;
        set
        {
            if (value == Language) return;
            current = (int)value;
            LanguageChanged?.Invoke();
        }
    }

    public static event Action? LanguageChanged;
    public static bool English => Language == Language.English;

    /// <summary>El idioma de Windows: español si es español, e inglés para cualquier otro.</summary>
    public static Language FromWindows() => CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "es" ? Language.Spanish : Language.English;

    /// <summary>Lo elegido en Ajustes: "es", "en" o "system".</summary>
    public static void Use(string choice) => Language = choice switch { "es" => Language.Spanish, "en" => Language.English, _ => FromWindows() };

    /// <summary>
    /// Un texto que no es de una pantalla sino de una operación (por qué falló una conexión, cómo va una sincronización), como el
    /// <c>tr</c> de Android.
    /// </summary>
    public static string Tr(string es, string en) => T(es, en);

    /// <summary>Un texto en medio de una frase: solo baja la primera letra, para no tocar «PC» ni «Hi-Res».</summary>
    public static string Lower(string text)
    {
        for (var i = 0; i < text.Length; i++)
            if (char.IsUpper(text[i])) return string.Concat(text.AsSpan(0, i), char.ToLowerInvariant(text[i]).ToString(), text.AsSpan(i + 1));
        return text;
    }

    private static string T(string es, string en) => Typeset(English ? en : es);

    private static string F(string es, string en, params ReadOnlySpan<object?> data)
    {
        var (text, done) = (English ? en : es, new StringBuilder());
        for (var i = 0; i < text.Length; i++)   // de una pasada: un dato puede traer «{1}» adentro
            if (text[i] == '{' && i + 2 < text.Length && text[i + 2] == '}' && text[i + 1] - '0' is var n && n >= 0 && n < data.Length) { done.Append(Show(data[n])); i += 2; }
            else done.Append(text[i]);
        return Typeset(done.ToString());
    }

    private static string N(long n, string es1, string en1, string es, string en, params ReadOnlySpan<object?> data) =>
        F(n == 1 ? es1 : es, n == 1 ? en1 : en, [n, .. data]);

    private static string Show(object? value) => value switch
    {
        null => "",
        int or long or short or byte => Fmt.Number(Convert.ToInt64(value, CultureInfo.InvariantCulture)),
        double or float or decimal => Fmt.Decimal(Convert.ToDouble(value, CultureInfo.InvariantCulture)),
        _ => value.ToString() ?? "",
    };

    /// <summary>
    /// El número y su unidad no se separan (U+00A0). En Hanken Grotesk, » se monta sobre la última letra sin un espacio fino
    /// (U+202F) antes.
    /// </summary>
    internal static string Typeset(string text)
    {
        if (text.Contains('»')) text = BeforeClosing().Replace(text, "$1\u202f»");
        return text.AsSpan().IndexOfAnyInRange('0', '9') < 0 ? text : BeforeUnit().Replace(text, "$1\u00a0");
    }

    [GeneratedRegex("(\\S)»")] private static partial Regex BeforeClosing();
    [GeneratedRegex(@"(\d) (?=(?:kHz|Hz|bit|kbps|KB|MB|GB|TB|dB|min|ms|s|%)(?![\wÀ-ÿ]))")] private static partial Regex BeforeUnit();
}
