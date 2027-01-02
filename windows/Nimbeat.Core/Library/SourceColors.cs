using Nimbeat.Data;

namespace Nimbeat.Library;

/// <summary>
/// Un color por fuente (D-175): paleta de 8, estable y guardada en la fuente. La primera de cada tipo toma su color preferido si sigue
/// libre; las demás, el primero libre en el orden 5, 6, 7, 0, 1, 2, 3, 4. Borrar una fuente no cambia los colores de las otras.
/// </summary>
public static class SourceColors
{
    /// <summary>0 nube (Dropbox), 1 carpeta de red, 2 este PC, 3 Tidal, 4 servidor, 5 a 7 las siguientes. RGB, en claro y en oscuro.</summary>
    public static readonly uint[] Light = [0x1F5FD1, 0x1A7A43, 0xC23B22, 0x4A4550, 0x7B3FC4, 0x0E7C86, 0xA2451B, 0x5B6B1E], Dark = [0x7FA8FF, 0x6FD39B, 0xFF8A73, 0xD6D0DA, 0xC29BFF, 0x6FD6DE, 0xFFA77A, 0xC3D46F];
    private static readonly int[] Fallback = [5, 6, 7, 0, 1, 2, 3, 4];

    public static int? Preferred(string kind) => kind switch
    {
        SourceKind.Dropbox => 0, SourceKind.Local => 2, SourceKind.Tidal => 3, _ when SourceKind.IsNetwork(kind) => 1, _ when SourceKind.IsServer(kind) => 4, _ => null,
    };

    /// <summary>Las fuentes sin color (o con uno fuera de la paleta), ya con el suyo. No devuelve las que tenían uno válido.</summary>
    public static List<SourceEntity> AssignMissing(IEnumerable<SourceEntity> sources)
    {
        var ordered = sources.OrderBy(s => s.Id).ToList();
        var used = ordered.Select(s => s.ColorIndex).Where(c => c >= 0 && c < Light.Length).ToHashSet();
        var (cycle, done) = (0, new List<SourceEntity>());
        foreach (var s in ordered.Where(s => s.ColorIndex < 0 || s.ColorIndex >= Light.Length))
        {
            var color = Preferred(s.Kind) is { } wanted && !used.Contains(wanted) ? wanted : Fallback.Select(c => (int?)c).FirstOrDefault(c => !used.Contains(c!.Value)) ?? Fallback[cycle++ % Fallback.Length];
            used.Add(color);
            done.Add(s with { ColorIndex = color });
        }
        return done;
    }

    /// <summary>Guarda los colores que falten. Al abrir la app y al agregar una fuente.</summary>
    public static void Ensure(SqlSession s) { foreach (var x in AssignMissing(s.Sources.All())) s.Sources.SetColor(x.Id, x.ColorIndex); }
}
