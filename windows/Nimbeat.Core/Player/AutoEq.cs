using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>
/// La base de AutoEQ (D-126; github.com/jaakkopasanen/AutoEq, licencia MIT): el índice de unos 9.000 audífonos se baja una vez (850 KB) y se guarda en la caché; al elegir uno
/// se baja su <c>ParametricEQ.txt</c>.
/// </summary>
public sealed class AutoEq(string cacheFolder, HttpClient http)
{
    private const string Base = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results";
    private static readonly TimeSpan Fresh = TimeSpan.FromDays(30);

    /// <param name="Path">La ruta dentro de <c>results/</c>, tal como la escribe el índice (con %20).</param>
    public sealed record Entry(string Name, string Source, string Path) { internal string Key { get; } = Names.Key(Name); }

    private IReadOnlyList<Entry>? entries;

    /// <summary>El índice: el de la caché si tiene menos de 30 días y, si no hay red, el que haya.</summary>
    public async Task<IReadOnlyList<Entry>> IndexAsync(CancellationToken stop = default)
    {
        if (entries != null) return entries;
        var file = Path.Combine(cacheFolder, "autoeq_index.md");
        if (!File.Exists(file) || DateTime.UtcNow - File.GetLastWriteTimeUtc(file) > Fresh)
        {
            try
            {
                var text = await GetAsync(Base + "/INDEX.md", stop);
                Directory.CreateDirectory(cacheFolder);
                if (text.Contains("](./")) await File.WriteAllTextAsync(file, text, stop);
            }
            catch (Exception e) when (e is not OperationCanceledException || !stop.IsCancellationRequested)
            {
                if (!File.Exists(file)) throw;
                Log.Warn(Area.Network, "No se pudo actualizar el índice de AutoEQ: se usa el guardado", e);
            }
        }
        return entries = Parse(await File.ReadAllTextAsync(file, stop));
    }

    public async Task<IReadOnlyList<Entry>> SearchAsync(string query, int limit = 60, CancellationToken stop = default)
    {
        var words = Names.Key(query).Split(' ', StringSplitOptions.RemoveEmptyEntries);
        if (words.Length == 0) return [];
        return [.. (await IndexAsync(stop)).Where(e => words.All(e.Key.Contains)).OrderBy(e => !e.Key.StartsWith(words[0], StringComparison.Ordinal)).ThenBy(e => e.Name.Length).Take(limit)];
    }

    /// <summary>La corrección de uno, como preset paramétrico.</summary>
    public async Task<EqPreset> LoadAsync(Entry e, CancellationToken stop = default)
    {
        var folder = e.Path[(e.Path.LastIndexOf('/') + 1)..];
        return Eq.Parse(await GetAsync($"{Base}/{e.Path}/{folder}%20ParametricEQ.txt", stop), e.Name, "AutoEQ · " + e.Source) ?? throw new InvalidDataException(Tx.aeq_no_filters);
    }

    private async Task<string> GetAsync(string url, CancellationToken stop)
    {
        using var answer = await http.GetAsync(url, stop);
        if (!answer.IsSuccessStatusCode) throw new HttpRequestException(Tx.aeq_http((int)answer.StatusCode), null, answer.StatusCode);
        return await answer.Content.ReadAsStringAsync(stop);
    }

    /// <summary>Líneas «- [Nombre](./fuente/ruta/Nombre) by Fuente on Equipo».</summary>
    internal static List<Entry> Parse(string text)
    {
        var all = new List<Entry>();
        foreach (var line in text.Split('\n'))
        {
            var (middle, by) = (line.IndexOf("](./", StringComparison.Ordinal), line.LastIndexOf(") by ", StringComparison.Ordinal));
            if (line.StartsWith("- [", StringComparison.Ordinal) && middle >= 0 && by > middle) all.Add(new(line[3..middle], line[(by + 5)..].Trim(), line[(middle + 4)..by]));
        }
        return all;
    }
}
