using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using Nimbeat.Diagnostics;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>Tipos de filtro; el orden es el número que entiende el motor.</summary>
public enum FilterType { Peak, LowShelf, HighShelf, LowPass, HighPass, Notch, BandPass }

/// <summary>Una banda. <see cref="Gain"/> en dB: solo cuenta en los tres primeros tipos.</summary>
public sealed record EqBand(FilterType Type, double Freq, double Gain, double Q)
{
    public bool HasGain => Type is FilterType.Peak or FilterType.LowShelf or FilterType.HighShelf;
}

/// <summary>Gráfico de 5, 10 o 15 bandas, o paramétrico (bandas libres).</summary>
public enum EqKind { G5, G10, G15, Parametric }

/// <param name="AutoPreamp">Preamplificación automática: lo justo para que la curva no supere 0 dB (D-62).</param>
/// <param name="Source">De dónde salió (AutoEQ, un archivo); null si la hizo la persona o viene incluido.</param>
public sealed record EqPreset(string Name, EqKind Kind, IReadOnlyList<EqBand> Bands, bool AutoPreamp = true, double Preamp = 0, string? Source = null)
{
    private double? auto;   // recorrer la curva cuesta; las bandas no cambian
    public bool Flat => Bands.All(b => b.HasGain && b.Gain == 0) && (AutoPreamp || Preamp == 0);
    public double PreampDb => AutoPreamp ? auto ??= Eq.AutoPreamp(Bands) : Preamp;

    // Copiar con `with` cambia las bandas: lo calculado no se hereda.
    private EqPreset(EqPreset o) => (Name, Kind, Bands, AutoPreamp, Preamp, Source) = (o.Name, o.Kind, o.Bands, o.AutoPreamp, o.Preamp, o.Source);
    public bool Equals(EqPreset? o) => o != null && Name == o.Name && Kind == o.Kind && AutoPreamp == o.AutoPreamp && Preamp == o.Preamp && Source == o.Source && Bands.SequenceEqual(o.Bands);
    public override int GetHashCode() => HashCode.Combine(Name, Kind, Bands.Count);
}

/// <summary>El ecualizador de una salida (D-63).</summary>
/// <param name="Base">El preset guardado del que partió, para decir «modificado».</param>
public sealed record EqSettings(bool On, EqPreset Preset, string Base)
{
    public static EqSettings Initial => new(false, Eq.Flat, Eq.Flat.Name);
    /// <summary>Encendido pero plano no toca la señal.</summary>
    public bool Active => On && !Preset.Flat;
}

/// <summary>Todo lo que Nimbeat le puede hacer al sonido de una salida, además del volumen.</summary>
/// <param name="Balance">De −1 (izquierda) a 1.</param>
/// <param name="Crossfeed">0 apagado, 1 suave, 2 medio, 3 fuerte.</param>
public sealed record SoundEffects(EqSettings Eq, double Balance, int Crossfeed)
{
    public bool Active => Eq.Active || Balance != 0 || Crossfeed > 0;

    /// <summary>Lo que recibe el motor: {encendido, preamplificación, balance, crossfeed, bandas, (tipo, Hz, dB, Q)…}.</summary>
    public double[] Config()
    {
        var bands = Eq.Active ? Eq.Preset.Bands.Take(Player.Eq.MostBands).ToList() : [];
        var all = new List<double> { Eq.Active ? 1 : 0, Eq.Active ? Eq.Preset.PreampDb : 0, Balance, Crossfeed, bands.Count };
        foreach (var b in bands) all.AddRange([(int)b.Type, b.Freq, b.HasGain ? b.Gain : 0, b.Q]);
        return [.. all];
    }
}

/// <summary>
/// Ecualizador (D-60 a D-64, D-126): los presets, la curva de respuesta (la misma matemática que el motor, para dibujarla y calcular la preamplificación automática) y la
/// importación de AutoEQ y Equalizer APO. Porta <c>Eq.kt</c>.
/// </summary>
public static partial class Eq
{
    public const int MostBands = 32;

    public static IReadOnlyList<double> Freqs(EqKind kind) => kind switch
    {
        EqKind.G5 => [60, 230, 910, 3600, 14000], EqKind.G10 => [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000],
        EqKind.G15 => [25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000], _ => [],
    };
    private static double QOf(EqKind kind) => kind switch { EqKind.G5 => 0.7, EqKind.G10 => 1.41, EqKind.G15 => 2.15, _ => 1 };

    public static IReadOnlyList<EqBand> Graphic(EqKind kind, params double[] gains) => [.. Freqs(kind).Select((f, i) => new EqBand(FilterType.Peak, f, i < gains.Length ? gains[i] : 0, QOf(kind)))];

    public static readonly EqPreset Flat = new("Plano", EqKind.G10, Graphic(EqKind.G10));

    /// <summary>Los incluidos. Se guardan y se comparan por este nombre; <see cref="Label"/> lo traduce.</summary>
    public static readonly IReadOnlyList<EqPreset> BuiltIn =
    [
        Flat,
        new("Más graves", EqKind.G10, Graphic(EqKind.G10, 5, 4, 3, 1.5, 0, 0, 0, 0, 0, 0)),
        new("Voces", EqKind.G10, Graphic(EqKind.G10, -2, -1.5, -1, 0, 1.5, 3, 3, 2, 0.5, 0)),
        new("Agudos suaves", EqKind.G10, Graphic(EqKind.G10, 0, 0, 0, 0, 0, 0, -0.5, -1.5, -3, -4)),
        new("Loudness", EqKind.G10, Graphic(EqKind.G10, 5, 4, 2, 0, -1, -1, 0, 1.5, 3, 4)),
        new("Más claridad", EqKind.G10, Graphic(EqKind.G10, 0, 0, -1, -1.5, -1, 0, 1.5, 3, 3, 2)),
    ];

    public static string Label(string name) => name switch
    {
        "Plano" => Tx.eq_flat, "Más graves" => Tx.eq_bass, "Voces" => Tx.eq_vocal, "Agudos suaves" => Tx.eq_soft, "Loudness" => Tx.eq_loudness, "Más claridad" => Tx.eq_clarity, _ => name,
    };

    // ------------------------------------------------------------- respuesta (igual que Dsp.cpp, RBJ)

    private static double[]? Coefficients(EqBand b, double rate)
    {
        if (b.HasGain && b.Gain == 0 || b.Freq <= 0) return null;
        var (nyquist, f) = (rate / 2, b.Freq);
        if (f >= nyquist * 0.98)
        {
            if (b.Type is FilterType.Peak or FilterType.Notch or FilterType.BandPass or FilterType.LowPass) return null;
            f = nyquist * 0.98;
        }
        f = Math.Max(f, 1);
        var a = Math.Pow(10, b.Gain / 40);
        var w0 = 2 * Math.PI * f / rate;
        var cos = Math.Cos(w0);
        var alpha = Math.Sin(w0) / (2 * Math.Clamp(b.Q, 0.025, 100));
        var s = 2 * Math.Sqrt(a) * alpha;
        return b.Type switch
        {
            FilterType.Peak => [1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a],
            FilterType.LowShelf => [a * (a + 1 - (a - 1) * cos + s), 2 * a * (a - 1 - (a + 1) * cos), a * (a + 1 - (a - 1) * cos - s), a + 1 + (a - 1) * cos + s, -2 * (a - 1 + (a + 1) * cos), a + 1 + (a - 1) * cos - s],
            FilterType.HighShelf => [a * (a + 1 + (a - 1) * cos + s), -2 * a * (a - 1 + (a + 1) * cos), a * (a + 1 + (a - 1) * cos - s), a + 1 - (a - 1) * cos + s, 2 * (a - 1 - (a + 1) * cos), a + 1 - (a - 1) * cos - s],
            FilterType.LowPass => [(1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha],
            FilterType.HighPass => [(1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha],
            FilterType.Notch => [1, -2 * cos, 1, 1 + alpha, -2 * cos, 1 - alpha],
            _ => [alpha, 0, -alpha, 1 + alpha, -2 * cos, 1 - alpha],
        };
    }

    /// <summary>Respuesta de una banda, en dB, a <paramref name="f"/> Hz.</summary>
    public static double BandDb(EqBand b, double f, double rate = 48000)
    {
        if (Coefficients(b, rate) is not { } c) return 0;
        var w = 2 * Math.PI * f / rate;
        double Size(int at) => Math.Sqrt(Math.Pow(c[at] + c[at + 1] * Math.Cos(w) + c[at + 2] * Math.Cos(2 * w), 2) + Math.Pow(c[at + 1] * Math.Sin(w) + c[at + 2] * Math.Sin(2 * w), 2));
        return 20 * Math.Log10(Math.Max(Size(0) / Size(3), 1e-12));
    }

    /// <summary>La de todas las bandas juntas, sin la preamplificación.</summary>
    public static double CurveDb(IReadOnlyList<EqBand> bands, double f, double rate = 48000) => bands.Sum(b => BandDb(b, f, rate));

    /// <summary>Frecuencias para dibujar y para buscar el máximo: de 20 Hz a 20 kHz, en escala logarítmica.</summary>
    public static IEnumerable<double> LogFreqs(int n = 240) => Enumerable.Range(0, n).Select(i => 20 * Math.Pow(1000, i / (n - 1.0)));

    /// <summary>El punto más alto de la curva, en dB.</summary>
    public static double Top(IReadOnlyList<EqBand> bands) => LogFreqs().Max(f => CurveDb(bands, f));

    /// <summary>D-62: lo que hay que bajar para que el punto más alto de la curva quede en 0 dB. Nunca sube. De a 0,1 dB.</summary>
    public static double AutoPreamp(IReadOnlyList<EqBand> bands)
    {
        var peak = Top(bands);
        return peak <= 0 ? 0 : -Math.Ceiling(peak * 10) / 10;
    }

    /// <summary>Cambia un preset a otro número de bandas, o a paramétrico, conservando la forma de la curva.</summary>
    public static EqPreset Convert(EqPreset p, EqKind to) => to == p.Kind ? p : to == EqKind.Parametric ? p with { Kind = to }
        : p with { Kind = to, Bands = Fit(Freqs(to), [.. Freqs(to).Select(f => Math.Clamp(Math.Floor(CurveDb(p.Bands, f) * 2 + 0.5) / 2, -15, 15))], QOf(to)) };

    /// <summary>Ganancias con las que la curva pasa por <paramref name="targets"/>: las bandas vecinas se suman, así que se corrige unas vueltas.</summary>
    private static List<EqBand> Fit(IReadOnlyList<double> freqs, IReadOnlyList<double> targets, double q)
    {
        List<EqBand> Made(IEnumerable<double> gains) => [.. freqs.Zip(gains, (f, g) => new EqBand(FilterType.Peak, f, g, q))];
        var gains = targets.ToArray();
        for (var round = 0; round < 8; round++)
        {
            var bands = Made(gains);
            gains = [.. gains.Select((g, i) => Math.Clamp(g + targets[i] - CurveDb(bands, freqs[i]), -20, 20))];
        }
        return Made(gains.Select(g => Math.Floor(g * 10 + 0.5) / 10));
    }

    // ------------------------------------------------------------- el preset de una salida

    /// <summary>El preset del que salió lo que suena, si sigue tal cual o solo cambió de número de bandas. Null: se movió algo a mano, o ese preset ya no está.</summary>
    public static EqPreset? SavedOf(EqSettings s, IEnumerable<EqPreset> all) => all.FirstOrDefault(p => p.Name == s.Base) is { } p && Convert(p, s.Preset.Kind) is var fit && fit.Equals(s.Preset) ? p : null;

    /// <summary>Cómo se llama lo que suena: el preset, o «A mano».</summary>
    public static string NameOf(EqSettings s, IEnumerable<EqPreset> all) => SavedOf(s, all) is { } p ? Label(p.Name) : Tx.eq_custom;

    /// <summary>Pone un preset y lo enciende. Los incluidos se adaptan al número de bandas que se está usando; los demás vuelven como se guardaron.</summary>
    public static EqSettings Use(EqSettings s, EqPreset p) => new(true, BuiltIn.Contains(p) && s.Preset.Kind != EqKind.Parametric ? Convert(p, s.Preset.Kind) : p, p.Name);

    /// <summary>Cambia el número de bandas. Un preset sin tocar se adapta desde el guardado: ir y volver no lo va gastando.</summary>
    public static EqSettings WithKind(EqSettings s, EqKind kind, IEnumerable<EqPreset> all) => s with { Preset = Convert(SavedOf(s, all) ?? s.Preset, kind) };

    /// <summary>Cambia una banda. Mover la curva la enciende.</summary>
    public static EqSettings WithBand(EqSettings s, int at, EqBand band) => s with { On = true, Preset = s.Preset with { Bands = [.. s.Preset.Bands.Select((b, i) => i == at ? band : b)] } };

    // ------------------------------------------------------------- importar y exportar (D-63)

    /// <summary>En el formato de Equalizer APO, que también lee <see cref="Parse"/>.</summary>
    public static string Export(EqPreset p)
    {
        string N(double v, string format) => v.ToString(format, System.Globalization.CultureInfo.InvariantCulture);
        string[] types = ["PK", "LSC", "HSC", "LPQ", "HPQ", "NO", "BP"];
        return $"Preamp: {N(p.PreampDb, "0.0#")} dB\n" + string.Concat(p.Bands.Select((b, i) => $"Filter {i + 1}: ON {types[(int)b.Type]} Fc {N(b.Freq, "0.##")} Hz {(b.HasGain ? $"Gain {N(b.Gain, "0.0#")} dB " : "")}Q {N(b.Q, "0.0###")}\n"));
    }

    [GeneratedRegex(@"[-+]?\d+(?:[.,]\d+)?")] private static partial Regex Numeral();

    private static double Value(string s) => double.Parse(s.Replace(',', '.'));
    private static double? After(string line, string key)
    {
        var at = line.IndexOf(key, StringComparison.OrdinalIgnoreCase);
        return at >= 0 && Numeral().Match(line, at + key.Length) is { Success: true } m ? Value(m.Value) : null;
    }

    /// <summary>
    /// Lee un <c>ParametricEQ.txt</c> de AutoEQ o una configuración de Equalizer APO: líneas «Preamp:» y «Filter N: ON PK Fc … Gain … Q …», o una «GraphicEQ: f g; f g; …», que
    /// se aproxima con 31 bandas de tercio de octava. Null si no hay nada que entender.
    /// </summary>
    public static EqPreset? Parse(string text, string name, string? source)
    {
        double? preamp = null;
        var bands = new List<EqBand>();
        List<(double Freq, double Gain)>? graphic = null;
        foreach (var raw in text.Split('\n'))
        {
            var line = raw.Split('#')[0].Trim();
            bool Is(string start) => line.StartsWith(start, StringComparison.OrdinalIgnoreCase);
            if (Is("Preamp:")) preamp = (preamp ?? 0) + (After(line, "Preamp:") ?? 0);
            else if (Is("GraphicEQ:")) graphic = [.. line[10..].Split(';').Select(p => Numeral().Matches(p)).Where(m => m.Count >= 2).Select(m => (Value(m[0].Value), Value(m[1].Value)))];
            else if (Is("Filter"))
            {
                var words = line[(line.IndexOf(':') + 1)..].Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries);
                if (words.Length < 2 || !words[0].Equals("ON", StringComparison.OrdinalIgnoreCase)) continue;
                FilterType? type = words[1].ToUpperInvariant() switch
                {
                    "PK" or "PEQ" or "MODAL" => FilterType.Peak, "LS" or "LSC" or "LSQ" => FilterType.LowShelf, "HS" or "HSC" or "HSQ" => FilterType.HighShelf,
                    "LP" or "LPQ" => FilterType.LowPass, "HP" or "HPQ" => FilterType.HighPass, "NO" => FilterType.Notch, "BP" => FilterType.BandPass, _ => null,
                };
                if (type is not { } t || After(line, "Fc") is not { } freq) continue;
                bands.Add(new(t, freq, After(line, "Gain") ?? 0, After(line, " Q") ?? (t == FilterType.Peak ? 1 : 0.707)));
            }
        }
        if (bands.Count == 0 && graphic is { Count: >= 2 } points)
        {
            points.Sort((a, b) => a.Freq.CompareTo(b.Freq));
            double At(double f)
            {
                if (f <= points[0].Freq) return points[0].Gain;
                if (f >= points[^1].Freq) return points[^1].Gain;
                var k = points.FindLastIndex(p => p.Freq <= f);
                return points[k].Gain + (points[k + 1].Gain - points[k].Gain) * (Math.Log(f) - Math.Log(points[k].Freq)) / (Math.Log(points[k + 1].Freq) - Math.Log(points[k].Freq));
            }
            double[] thirds = [20, 25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000];
            bands = Fit(thirds, [.. thirds.Select(At)], 4.32);
        }
        return bands.Count == 0 ? null : new(name, EqKind.Parametric, [.. bands.Take(MostBands)], preamp == null, preamp ?? 0, source);
    }

    // ------------------------------------------------------------- guardar: con la misma forma que Android

    // Los nombres de Android, que son los del archivo.
    private static readonly string[] TypeNames = ["PEAK", "LOW_SHELF", "HIGH_SHELF", "LOW_PASS", "HIGH_PASS", "NOTCH", "BAND_PASS"], KindNames = ["G5", "G10", "G15", "PARAMETRIC"];

    private static JsonObject ToJson(EqPreset p)
    {
        var o = new JsonObject { ["name"] = p.Name, ["kind"] = KindNames[(int)p.Kind], ["auto"] = p.AutoPreamp, ["preamp"] = p.Preamp };
        if (p.Source != null) o["source"] = p.Source;
        o["bands"] = new JsonArray([.. p.Bands.Select(b => (JsonNode)new JsonArray(TypeNames[(int)b.Type], b.Freq, b.Gain, b.Q))]);
        return o;
    }

    private static EqPreset? PresetOf(JsonElement o)
    {
        if (o.ValueKind != JsonValueKind.Object) return null;
        var kind = Array.IndexOf(KindNames, o.Text("kind"));
        if (kind < 0 || !o.TryGetProperty("bands", out var list) || list.ValueKind != JsonValueKind.Array) return null;
        var bands = new List<EqBand>();
        foreach (var b in list.EnumerateArray())
        {
            var type = Array.IndexOf(TypeNames, b[0].GetString());
            if (type < 0) return null;
            bands.Add(new((FilterType)type, b[1].GetDouble(), b[2].GetDouble(), b[3].GetDouble()));
        }
        return new(o.Text("name"), (EqKind)kind, bands, !o.TryGetProperty("auto", out var auto) || auto.ValueKind == JsonValueKind.True, o.Number("preamp"), o.Text("source") is { Length: > 0 } source ? source : null);
    }

    public static string Write(EqSettings s) => new JsonObject { ["eqOn"] = s.On, ["preset"] = ToJson(s.Preset), ["base"] = s.Base }.ToJsonString();
    public static EqSettings Read(string json) => Parsed(json, e => new EqSettings(e.Flag("eqOn"), (e.TryGetProperty("preset", out var p) ? PresetOf(p) : null) ?? Flat, e.Text("base") is { Length: > 0 } b ? b : Flat.Name), EqSettings.Initial);

    public static string WritePresets(IEnumerable<EqPreset> all) => new JsonArray([.. all.Select(p => (JsonNode)ToJson(p))]).ToJsonString();
    public static IReadOnlyList<EqPreset> ReadPresets(string json) => Parsed<IReadOnlyList<EqPreset>>(json, e => [.. e.EnumerateArray().Select(PresetOf).OfType<EqPreset>()], []);

    private static T Parsed<T>(string json, Func<JsonElement, T> read, T otherwise)
    {
        if (json.Length == 0) return otherwise;
        try { using var doc = JsonDocument.Parse(json); return read(doc.RootElement); }
        catch (Exception e) when (e is JsonException or InvalidOperationException or FormatException) { Log.Warn(Area.Engine, "Un ecualizador guardado no se entiende: queda el inicial", e); return otherwise; }
    }
}
