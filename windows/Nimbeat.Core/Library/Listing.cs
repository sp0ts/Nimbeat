using System.Globalization;
using Nimbeat.Data;
using Nimbeat.Texts;

namespace Nimbeat.Library;

/// <summary>Los filtros de la biblioteca: la fuente, la calidad («all», «hires», «dsd» o «cd») y solo lo que suena sin conexión.</summary>
public sealed record LibraryFilter(long Source = SourceKind.OwnSources, string Quality = "all", bool Offline = false)
{
    /// <summary>Cuántos hay puestos, sin contar la fuente.</summary>
    public int Count => (Quality != "all" ? 1 : 0) + (Offline ? 1 : 0);

    public bool Passes(SongRow s) => (!Offline || s.Available) && Is(Library.Quality.Of(s.Rate, s.Bits, s.Dsd, s.Formats, s.Kbps));
    public bool Passes(AlbumRow a) => (!Offline || a.OfflineTracks > 0) && Is(Library.Quality.Of(a.Rate, a.Bits, a.Dsd, a.Formats, a.Kbps));
    private bool Is(Quality? q) => Quality switch { "hires" => q?.Tier == Tier.HiRes, "dsd" => q?.Tier == Tier.Dsd, "cd" => q?.Tier == Tier.Cd, _ => true };
}

/// <summary>Cómo se ordena una lista. Se guarda como «artist», o «title-» si va al revés.</summary>
public readonly record struct Sort(string By, bool Down = false)
{
    public static Sort Parse(string text) => text.EndsWith('-') ? new(text[..^1], true) : new(text);
    public override string ToString() => Down ? By + "-" : By;
    /// <summary>Tocar el mismo encabezado invierte; otro, empieza de menor a mayor.</summary>
    public Sort Toggle(string by) => By == by ? this with { Down = !Down } : new(by);
}

/// <summary>Ordenar canciones y álbumes, sin que importen mayúsculas ni tildes, y la letra por la que se salta en una lista.</summary>
public static class Listing
{
    public static readonly string[] SongSorts = ["title", "artist", "album", "added", "quality", "time"], AlbumSorts = ["artist", "title", "year", "added"];
    /// <summary>El de la app, elegido al abrir: el alfabeto del idioma, sin distinguir tildes al ordenar.</summary>
    private static readonly StringComparer Text = StringComparer.Create(CultureInfo.GetCultureInfo("es"), CompareOptions.IgnoreCase | CompareOptions.IgnoreNonSpace);

    /// <param name="played">Cuándo sonó cada una: solo hace falta para ordenar por eso.</param>
    public static List<SongRow> Order(IEnumerable<SongRow> songs, Sort sort, IReadOnlyDictionary<long, long>? played = null)
    {
        IOrderedEnumerable<SongRow> By<K>(Func<SongRow, K> key, IComparer<K>? how = null) => sort.Down ? songs.OrderByDescending(key, how) : songs.OrderBy(key, how);
        IOrderedEnumerable<SongRow> InAlbum(IOrderedEnumerable<SongRow> list) => list.ThenBy(s => s.Year).ThenBy(s => s.Album, Text).ThenBy(s => s.Disc).ThenBy(s => s.Number);
        return [.. sort.By switch
        {
            "title" => By(s => s.Title, Text).ThenBy(s => s.Artist, Text),
            "album" => By(s => s.Album, Text).ThenBy(s => s.AlbumId).ThenBy(s => s.Disc).ThenBy(s => s.Number),
            "year" => InAlbum(By(s => s.Year)),
            "genre" => By(s => s.Genre, Text).ThenBy(s => s.Album, Text).ThenBy(s => s.Disc).ThenBy(s => s.Number),
            "quality" => InAlbum(By(Weight)),
            "added" => InAlbum(sort.Down ? songs.OrderBy(s => s.AddedAt) : songs.OrderByDescending(s => s.AddedAt)),   // primero lo más nuevo, como «hace 2 días» antes que «hace 9»
            "played" => sort.Down ? songs.OrderBy(s => played?.GetValueOrDefault(s.Id) ?? 0) : songs.OrderByDescending(s => played?.GetValueOrDefault(s.Id) ?? 0),
            "time" => By(s => s.DurationMs),
            _ => InAlbum(By(s => s.Artist, Text)),
        }];
    }

    public static List<AlbumRow> Order(IEnumerable<AlbumRow> albums, string by) => [.. by switch
    {
        "title" => albums.OrderBy(a => a.Title, Text),
        "year" => albums.OrderByDescending(a => a.Year).ThenBy(a => a.Artist, Text),
        "added" => albums.OrderByDescending(a => a.AddedAt).ThenBy(a => a.Artist, Text),
        _ => albums.OrderBy(a => a.Artist, Text).ThenBy(a => a.Year).ThenBy(a => a.Title, Text),
    }];

    // De menos a más calidad: con pérdida por sus kbps, y lo demás por lo que ocupa la señal.
    private static double Weight(SongRow s) => s.Dsd ? s.Rate * 2 / 1000.0 : Quality.Of(s.Rate, s.Bits, s.Dsd, s.Formats, s.Kbps) is { Tier: not Tier.Lossy } ? s.Rate * (double)Math.Max(16, s.Bits) * 2 / 1000 : s.Kbps;

    /// <summary>La letra con la que empieza, sin tilde; «#» para números y signos.</summary>
    public static char Initial(string text) => Names.Key(text) is { Length: > 0 } k && char.IsLetter(k[0]) ? char.ToUpperInvariant(k[0]) : '#';

    /// <summary>«hoy», «ayer» o «hace 9 días».</summary>
    public static string Ago(long ms)
    {
        if (ms <= 0) return "–";
        var days = (int)(DateTime.Today - Fmt.FromMs(ms).Date).TotalDays;
        return days > 1 ? Tx.days_ago(days) : days == 1 ? Tx.day_yesterday : Tx.day_today;
    }

    /// <summary>Los ids de «1,4,7».</summary>
    public static long[] Ids(string? list) => string.IsNullOrEmpty(list) ? [] : [.. list.Split(',').Select(x => long.Parse(x, CultureInfo.InvariantCulture)).Order()];
    public static string Minutes(long ms) => Tx.minutes((int)Math.Round(ms / 60_000.0));
}
