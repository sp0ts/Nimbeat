namespace Nimbeat.Library;

/// <summary>
/// Lo elegido en una lista, con las reglas de la maqueta (<c>select</c> y <c>keepSelection</c>): un clic elige una fila; Ctrl suma o quita;
/// Mayús toma todo hasta la última que se tocó. Se elige por posición, porque la misma canción puede estar dos veces.
/// </summary>
public sealed class ListSelection
{
    private IReadOnlyList<long> keys = [];
    private HashSet<int> chosen = [];

    public int Count => chosen.Count;
    /// <summary>La última que se tocó sola o con Ctrl: desde ahí toma Mayús.</summary>
    public int? Anchor { get; private set; }
    /// <summary>Las posiciones elegidas, de arriba abajo.</summary>
    public IEnumerable<int> Chosen => chosen.Order();
    public bool Has(int index) => chosen.Contains(index);
    public event Action? Changed;

    public void Click(int index, bool ctrl = false, bool shift = false)
    {
        if (shift && Anchor is { } from) chosen = [.. Enumerable.Range(Math.Min(from, index), Math.Abs(from - index) + 1)];
        else
        {
            if (!ctrl) chosen = [index]; else if (!chosen.Add(index)) chosen.Remove(index);
            Anchor = index;
        }
        Changed?.Invoke();
    }

    public void All()
    {
        if (keys.Count == 0) return;
        (chosen, Anchor) = ([.. Enumerable.Range(0, keys.Count)], 0);
        Changed?.Invoke();
    }

    public void Clear()
    {
        if (chosen.Count == 0 && Anchor == null) return;
        (chosen, Anchor) = ([], null);
        Changed?.Invoke();
    }

    /// <summary>La lista cambió (filtro, orden, algo que se quita o se mueve): la selección sigue a lo suyo, y lo que ya no se ve deja de estar elegido.</summary>
    public void Follow(IReadOnlyList<long> now)
    {
        var old = keys;
        keys = now;
        if (chosen.Count == 0 || old.SequenceEqual(now)) return;
        var places = new Dictionary<(long, int), int>();
        foreach (var (name, i) in Named(now)) places[name] = i;
        var moved = new Dictionary<int, int>();
        foreach (var (name, i) in Named(old)) if (places.TryGetValue(name, out var to)) moved[i] = to;
        chosen = [.. chosen.Where(moved.ContainsKey).Select(i => moved[i])];
        Anchor = Anchor is { } a && moved.TryGetValue(a, out var m) ? m : null;
        Changed?.Invoke();
    }

    /// <summary>Lo elegido, para recordarlo al salir de la pantalla.</summary>
    public (int[] Chosen, int? Anchor) Save() => ([.. chosen], Anchor);

    public void Restore((int[] Chosen, int? Anchor) saved)
    {
        (chosen, Anchor) = ([.. saved.Chosen.Where(i => i < keys.Count)], saved.Anchor < keys.Count ? saved.Anchor : null);
        Changed?.Invoke();
    }

    // Cada clave con cuántas veces había salido antes: así se distinguen las repetidas.
    private static IEnumerable<((long, int) Name, int Index)> Named(IReadOnlyList<long> list)
    {
        var seen = new Dictionary<long, int>();
        for (var i = 0; i < list.Count; i++)
        {
            seen[list[i]] = seen.GetValueOrDefault(list[i]) + 1;
            yield return ((list[i], seen[list[i]]), i);
        }
    }
}
