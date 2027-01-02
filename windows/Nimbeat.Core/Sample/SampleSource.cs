using Nimbeat.Scan;

namespace Nimbeat.Sample;

/// <summary>Una fuente de <c>--muestra</c>: sus archivos no existen, así que no se lee ni se cambia nada. Al actualizarla, solo avanza.</summary>
public sealed class SampleSource : ISource
{
    /// <summary>El recorrido la detiene a esta parte, de 0 a 1, para la captura; sigue al cancelarla. Null: no.</summary>
    public static double? StopAt { get; set; }

    public async Task UpdateAsync(SourceUpdate u)
    {
        const int all = 1292, steps = 25;
        for (var i = 0; i <= steps; i++)
        {
            var part = StopAt is { } stop ? Math.Min(stop, (double)i / steps) : (double)i / steps;
            u.Report(new(ScanPhase.Reading, (int)Math.Ceiling(all * part), all));
            await Task.Delay(StopAt != null && i == steps ? Timeout.Infinite : 60, u.Cancel).ConfigureAwait(false);
        }
        await u.Db.WriteAsync(s => s.Sources.SetScanned(u.Source.Id, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), u.Source.Cursor), u.Cancel).ConfigureAwait(false);
        u.Report(new(ScanPhase.Done, all, all));
    }
}
