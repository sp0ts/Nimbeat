namespace Nimbeat.Library;

/// <summary>Una columna que se puede mostrar. Las que tienen <paramref name="Grow"/> se reparten lo que sobra.</summary>
/// <param name="Keep">Ordena cuáles se van primero cuando no caben: la menor.</param>
/// <param name="Right">Con cifras: va a la derecha.</param>
public sealed record TableColumn(string Key, double Width, double Grow, int Keep, bool Right = false);

/// <summary>
/// Las columnas de las tablas y cuáles caben, con las cuentas de la maqueta (<c>COLS</c> y <c>fitCols</c> en piezas.js). Si no caben todas, sale primero
/// la de menor <c>Keep</c> y, al final, las que la persona acaba de marcar.
/// </summary>
public static class TableColumns
{
    public const double Gap = 12, Side = 8;
    /// <summary>Las de las listas de canciones, en su orden. «when» solo la usa el historial.</summary>
    public static readonly TableColumn[] Songs =
    [
        new("artist", 84, 1, 9), new("album", 90, 1.15, 8), new("year", 52, 0, 3, true), new("genre", 88, 0, 2), new("quality", 104, 0, 7), new("src", 62, 0, 5),
        new("added", 104, 0, 4), new("played", 104, 0, 1), new("when", 60, 0, 11, true), new("time", 66, 0, 10, true),
    ];
    /// <summary>Las de las listas de álbumes, que no se eligen.</summary>
    public static readonly TableColumn[] Albums =
    [
        new("artist", 96, 1, 9), new("album", 110, 1.15, 8), new("year", 52, 0, 3, true), new("genre", 88, 0, 2), new("tracks", 76, 0, 6, true), new("quality", 104, 0, 7), new("src", 62, 0, 5),
        new("added", 104, 0, 4), new("played", 104, 0, 1), new("when", 60, 0, 11, true), new("time", 66, 0, 10, true), new("saved", 150, 0, 8), new("size", 72, 0, 7, true),
    ];
    public static readonly string[] Usual = ["artist", "album", "quality", "src", "time"];

    /// <summary>Lo que cabe: las columnas a la vista, las que no cupieron, y el ancho de todas las partes (primera, título, columnas y final).</summary>
    public sealed record Fit(IReadOnlyList<TableColumn> Shown, IReadOnlyList<string> Hidden, double[] Widths);

    /// <param name="space">El ancho de la fila, con sus márgenes, que se salen de la página 8 px por lado.</param>
    /// <param name="widths">Los ajustados a mano: quedan fijos.</param>
    /// <param name="picked">Las que se acaban de marcar, de la más vieja a la más nueva.</param>
    public static Fit Arrange(TableColumn[] all, IEnumerable<string> wanted, double space, double first, double last, double title = 150,
        Func<string, int?>? widths = null, IReadOnlyList<string>? picked = null)
    {
        var asked = wanted.Select(k => Array.Find(all, c => c.Key == k)).OfType<TableColumn>().ToList();
        var shown = asked.ToList();
        double WidthOf(TableColumn c) => widths?.Invoke(c.Key) ?? c.Width;
        int Rank(TableColumn c) { var at = picked == null ? -1 : Enumerable.Range(0, picked.Count).FirstOrDefault(i => picked[i] == c.Key, -1); return at < 0 ? c.Keep : 100 + at; }
        double Needs() => first + title + last + shown.Sum(c => WidthOf(c) + Gap) + 2 * Side + Gap;
        while (shown.Count > 0 && Needs() > space - 2 * Side) shown.Remove(shown.MinBy(Rank)!);
        return new(shown, [.. asked.Except(shown).Select(c => c.Key)], Spread(shown, space, first, last, widths));
    }

    /// <summary>Reparte el ancho: el título y las columnas que crecen se llevan lo que sobra, sin bajar de su mínimo.</summary>
    public static double[] Spread(IReadOnlyList<TableColumn> shown, double space, double first, double last, Func<string, int?>? widths = null)
    {
        var free = Math.Max(0, space - 2 * Side - first - last - Gap * (shown.Count + 2));
        var fixedWidth = shown.Select(c => widths?.Invoke(c.Key) is { } w ? w : c.Grow > 0 ? (double?)null : c.Width).ToArray();
        var grows = new List<(int Part, double Share, double Min)> { (1, 1.7, 0) };
        for (var i = 0; i < shown.Count; i++) if (fixedWidth[i] is { } w) free -= w; else grows.Add((i + 2, shown[i].Grow, shown[i].Width));
        free = Math.Max(0, free);
        var parts = new double[shown.Count + 3];
        (parts[0], parts[^1]) = (first, last);
        for (var i = 0; i < shown.Count; i++) parts[i + 2] = fixedWidth[i] ?? 0;
        // Como `minmax(mínimo, n fr)`: la que no llega a su mínimo lo toma, y las demás se reparten el resto.
        while (grows.Count > 0)
        {
            var (share, left) = (grows.Sum(g => g.Share), free);
            var small = grows.Where(g => left * g.Share / share < g.Min - 0.01).ToList();
            foreach (var g in small.Count > 0 ? small : grows) parts[g.Part] = small.Count > 0 ? g.Min : left * g.Share / share;
            if (small.Count == 0) break;
            free = Math.Max(0, free - small.Sum(g => g.Min));
            grows.RemoveAll(small.Contains);
        }
        return parts;
    }
}
