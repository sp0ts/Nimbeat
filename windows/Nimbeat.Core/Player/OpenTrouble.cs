using System.Net;
using System.Text.RegularExpressions;
using Nimbeat.Diagnostics;

namespace Nimbeat.Player;

public enum TroubleKind
{
    /// <summary>Es de esta canción: dañada, borrada o sin permiso.</summary>
    Song,
    /// <summary>No se llegó a ella: sin red, o el servidor no respondió.</summary>
    Network,
    /// <summary>El servidor pide esperar (HTTP 429).</summary>
    Busy,
}

/// <summary>La fuente no entregó una canción, y sabe decir por qué. Lo lanza quien abre una copia de la nube o de un servidor.</summary>
/// <param name="wait">Lo que el servidor pidió esperar.</param>
public sealed class SourceException(string message, TroubleKind kind, TimeSpan? wait = null, Exception? inner = null) : Exception(message, inner)
{
    public TroubleKind Kind { get; } = kind;
    public TimeSpan? Wait { get; } = wait;
}

/// <summary>Por qué no se abrió una canción (D-342), y si vale la pena insistir.</summary>
/// <param name="Why">Para el registro: sin direcciones con claves ni cuentas.</param>
public sealed partial record OpenTrouble(TroubleKind Kind, string Why, TimeSpan? Wait = null)
{
    public static readonly OpenTrouble Missing = new(TroubleKind.Song, "ya no está en su fuente");

    /// <summary>Lo que respondió el motor. Solo una canción de la nube puede fallar por la red.</summary>
    public static OpenTrouble Of(OpenAnswer answer, bool remote) => new(remote && answer.ReadFailed ? TroubleKind.Network : TroubleKind.Song, Redactor.Clean(answer.Error));

    public static OpenTrouble Of(Exception e, bool remote)
    {
        var chain = new List<Exception>();
        for (Exception? x = e; x != null && chain.Count < 6; x = x.InnerException) chain.Add(x);
        var why = Redactor.Clean(string.Join(" · ", chain.Select(x => $"{x.GetType().Name}: {x.Message}")));
        if (!remote) return new(TroubleKind.Song, why);
        if (chain.OfType<SourceException>().FirstOrDefault() is { } s) return new(s.Kind, why, s.Wait);
        var code = chain.Select(CodeOf).FirstOrDefault(c => c != 0);
        var kind = code switch
        {
            429 => TroubleKind.Busy, 401 or 403 or 404 or 409 or 410 => TroubleKind.Song, not 0 => TroubleKind.Network,
            _ => chain.Exists(x => x is FileNotFoundException or DirectoryNotFoundException or UnauthorizedAccessException) ? TroubleKind.Song : TroubleKind.Network,
        };
        return new(kind, why);
    }

    /// <summary>El código HTTP. Las carpetas de red lo dicen solo en el texto.</summary>
    private static int CodeOf(Exception e) => e is HttpRequestException { StatusCode: HttpStatusCode code } ? (int)code : Http().Match(e.Message) is { Success: true } m ? int.Parse(m.Groups[1].Value) : 0;

    [GeneratedRegex(@"\bHTTP (\d{3})\b")] private static partial Regex Http();
}

/// <summary>
/// Cuándo volver a intentar abrir la canción que sigue (D-342): con espera creciente mientras suena la actual, sin insistir con un archivo que no sirve ni apurar a un servidor
/// que pidió esperar. <paramref name="now"/>: milisegundos que no retroceden.
/// </summary>
internal sealed class NextTry(Func<long> now)
{
    public const long FirstMs = 5_000, MostMs = 300_000, BusyMs = 60_000, SongMs = 30_000;
    public const double SoonSeconds = 20;
    /// <summary>Canciones seguidas que se saltan por no poder abrirlas, antes de detenerse.</summary>
    public const int MostSkips = 5;

    private int tries;
    private long last, at;

    /// <summary>Por qué falló la última vez; null: no hay nada que reintentar.</summary>
    public OpenTrouble? Trouble { get; private set; }

    public void Clear() => (Trouble, tries) = (null, 0);

    public void Failed(OpenTrouble t)
    {
        Trouble = t;
        tries++;
        last = now();
        at = t.Kind switch
        {
            TroubleKind.Network => last + Math.Min(FirstMs << Math.Min(tries - 1, 10), MostMs),
            TroubleKind.Busy => last + (t.Wait is { } w ? (long)w.TotalMilliseconds : Math.Min(BusyMs * tries, MostMs)),
            // El archivo no sirve: una segunda mirada por si la causa era pasajera, y nada más hasta que le toque.
            _ => tries < 2 ? last + SongMs : long.MaxValue,
        };
    }

    /// <summary>Toca reintentar. <paramref name="left"/>: segundos que quedan de la canción actual; cerca del final se adelanta, si nadie pidió esperar.</summary>
    public bool Due(double left) => Trouble is { } t && (now() >= at || t.Kind == TroubleKind.Network && left < SoonSeconds && now() - last >= FirstMs * 2);

    /// <summary>El servidor dijo cuánto esperar y todavía falta: ni siquiera al llegar al final se le pide otra vez.</summary>
    public bool MustWait => Trouble?.Wait != null && now() < at;
}

/// <summary>
/// Cuándo una salida que se murió y sigue conectada se reabre sola (D-343): una vez. Otra, solo si la anterior aguantó <see cref="CalmMs"/>; si no, es que no se arregla y la
/// canción queda en pausa.
/// </summary>
internal sealed class Comeback(Func<long> now)
{
    public const long CalmMs = 30_000;
    /// <summary>Lo que tarda Windows en terminar de cambiar su lista de salidas.</summary>
    public const int SettleMs = 1_000;
    private long? tried;
    public void Tried() => tried = now();
    public bool MayTry => tried is not { } at || now() - at > CalmMs;
}
