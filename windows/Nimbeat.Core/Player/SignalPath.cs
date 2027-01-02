using Nimbeat.Texts;

namespace Nimbeat.Player;

public enum PathLevel { Good, Processed, Unknown }

/// <summary>Un paso de la ruta de señal. <see cref="Changed"/>: aquí cambió el sonido.</summary>
public sealed record PathStep(string Name, string Value, string Detail, bool Changed);

/// <summary>
/// La ruta de señal (D-70, D-73, D-158) con lo que informa el motor. WASAPI no confirma la frecuencia real del DAC como el
/// USB directo de Android, así que en exclusivo se dice «solicitado» y no «verificado».
/// </summary>
public sealed record SignalPath(PathLevel Level, string Title, string Summary, IReadOnlyList<PathStep> Steps)
{
    /// <param name="file">La ruta de la canción.</param>
    /// <param name="slowKilobytes">La red simulada, en KB por segundo; 0 si no se simula.</param>
    public static SignalPath? Of(string file, SongFormat? format, EngineStats? stats, int slowKilobytes = 0)
    {
        if (format is not { } f || stats is not { Output: { } o } s) return null;
        var exclusive = o.Kind == "exclusive";
        var silent = o.Kind == "silent";
        // Con pérdida, el decodificador entrega 32 bits: no hay unos «bits originales» que cuidar.
        var cut = exclusive && !f.IsDsd && f.Lossless && f.Bits > o.Bits;
        var converted = s.Resampled || s.DsdToPcm;
        var steps = new List<PathStep>
        {
            new("Fuente", slowKilobytes > 0 ? $"Red simulada · {slowKilobytes} KB/s" : "Archivo de este PC", Path.GetDirectoryName(file) ?? "", false),
            new("Archivo", f.Label, f.Lossless ? "El archivo tal como se guardó" : "Formato con pérdida", false),
            new("Decodificación", f.IsDsd ? (s.Dop ? "Enviado como DoP" : "Lector propio de DSD") : f.Lossless ? "FFmpeg · bit a bit" : "FFmpeg", "Al decodificar no se pierde nada", false),
            new("Procesamiento", converted ? s.Conversion : "Nada aplicado", converted ? "La salida no admite el formato original" : "Sin ecualizador ni conversión", converted),
            // El DoP no se puede escalar: el motor lo entrega intacto y el volumen queda en el DAC.
            s.Dop ? new("Volumen", "En el DAC", "El volumen digital no afecta al DSD", false)
                : new("Volumen", s.Volume >= 1 ? "Digital al 100 %" : $"Digital al {s.Volume * 100:0} %", s.Volume >= 1 ? "La señal queda intacta" : "Calculado en 64 bits con dither", s.Volume < 1),
            new("Salida", silent ? "Sin sonido (prueba)" : $"{o.Device} · {Fmt.KHz(o.Rate)} · {o.Format}",
                exclusive ? "WASAPI exclusivo: sin el mezclador de Windows" : silent ? "No hay un dispositivo de audio" : "WASAPI compartido: pasa por el mezclador de Windows", !exclusive || cut),
        };
        var first = steps.FindIndex(x => x.Changed);
        if (first < 0)
            return new(PathLevel.Good, s.Dop ? "DSD por DoP" : "Bit-perfect solicitado", "6 pasos · nada cambió", steps);
        var others = steps.Count(x => x.Changed) - 1;
        return new(PathLevel.Processed, "Sin pérdida, procesado", $"{steps[first].Name}{(others > 0 ? $" · +{others} más" : "")}", steps);
    }
}
