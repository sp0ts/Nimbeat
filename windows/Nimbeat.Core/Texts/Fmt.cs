using System.Globalization;

namespace Nimbeat.Texts;

/// <summary>
/// Números, tiempos, tamaños y fechas en el idioma de la app, que puede no ser el de Windows. Los formatos son los de la maqueta:
/// 1.712 y 44,1 en español; 1,712 y 44.1 en inglés. No dependen de los datos de idioma del sistema, que cambian con cada versión.
/// </summary>
public static class Fmt
{
    private static readonly NumberFormatInfo Spanish = Numbers(".", ","), English = Numbers(",", ".");
    private static NumberFormatInfo Current => Tx.English ? English : Spanish;

    private static NumberFormatInfo Numbers(string group, string point) => new()
    {
        NumberGroupSeparator = group, NumberDecimalSeparator = point, NumberGroupSizes = [3], NegativeSign = "−",
    };

    /// <summary>1.712</summary>
    public static string Number(long n) => n.ToString("#,0", Current);
    /// <summary>Con los decimales que tenga, hasta <paramref name="digits"/>: 44,1.</summary>
    public static string Decimal(double n, int digits = 1) => n.ToString(digits switch { 0 => "#,0", 1 => "#,0.#", 2 => "#,0.##", _ => "#,0.###" }, Current);
    /// <summary>Siempre con los mismos decimales: 3,0.</summary>
    public static string Fixed(double n, int digits = 1) => n.ToString("N" + digits, Current);

    /// <summary>44,1 kHz, desde Hz.</summary>
    public static string KHz(double hz) => Tx.Typeset(Decimal(hz / 1000, 3) + " kHz");
    /// <summary>250 Hz o 3,6 kHz, para las bandas del ecualizador.</summary>
    public static string Hz(double hz) => Tx.Typeset(hz >= 1000 ? Decimal(hz / 1000) + " kHz" : Decimal(hz, 0) + " Hz");
    /// <summary>+3,2 dB, −1,4 dB, 0,0 dB.</summary>
    public static string Db(double db) => Tx.Typeset((db > 0 ? "+" : "") + Fixed(db) + " dB");
    public static string Percent(double ratio) => Tx.Typeset(Decimal(ratio * 100, 0) + " %");

    /// <summary>Cuánto dura: 4:05 o 1:02:09.</summary>
    public static string Time(double seconds)
    {
        var s = (long)Math.Max(0, Math.Round(seconds));
        return s >= 3600 ? $"{s / 3600}:{s / 60 % 60:00}:{s % 60:00}" : $"{s / 60}:{s % 60:00}";
    }

    /// <summary>112 MB, 1,4 GB.</summary>
    public static string Size(long bytes)
    {
        var (n, unit) = bytes switch
        {
            >= 1L << 40 => (bytes / (double)(1L << 40), "TB"),
            >= 1L << 30 => (bytes / (double)(1L << 30), "GB"),
            >= 1L << 20 => (bytes / (double)(1L << 20), "MB"),
            _ => (bytes / 1024.0, "KB"),
        };
        return Tx.Typeset(Decimal(n, n < 10 ? 1 : 0) + " " + unit);
    }

    private static readonly string[] MonthsEs = ["enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"];
    private static readonly string[] MonthsEn = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
    private static readonly string[] DaysEs = ["dom", "lun", "mar", "mié", "jue", "vie", "sáb"], DaysEn = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];

    public static string Month(int month) => (Tx.English ? MonthsEn : MonthsEs)[month - 1];
    /// <summary>24 dic, Dec 24.</summary>
    public static string ShortDate(DateTime d) => Tx.English ? $"{Month(d.Month)[..3]} {d.Day}" : $"{d.Day} {Month(d.Month)[..3]}";
    /// <summary>24 de diciembre de 2026, December 24, 2026.</summary>
    public static string LongDate(DateTime d) => Tx.English ? $"{Month(d.Month)} {d.Day}, {d.Year}" : $"{d.Day} de {Month(d.Month)} de {d.Year}";
    public static string Clock(DateTime d) => d.ToString("HH:mm", CultureInfo.InvariantCulture);

    /// <summary>Cuándo sonó: la hora, si fue hoy o ayer; después, el día de la semana y, desde hace una semana, la fecha (D-271).</summary>
    public static string PlayedAt(DateTime at, DateTime now)
    {
        var days = (now.Date - at.Date).Days;
        return days < 2 ? Clock(at) : days < 7 ? (Tx.English ? DaysEn : DaysEs)[(int)at.DayOfWeek] : ShortDate(at);
    }

    /// <summary>De milisegundos desde 1970 (como se guarda en la base) a la hora del PC.</summary>
    public static DateTime FromMs(long ms) => DateTimeOffset.FromUnixTimeMilliseconds(ms).LocalDateTime;
}
