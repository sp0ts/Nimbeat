using System.Globalization;
using System.Text.Json;
using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;

namespace Nimbeat.Sample;

/// <summary>
/// La biblioteca de ejemplo de <c>--muestra</c>: los datos inventados de la maqueta (muestra.json), escritos como filas de verdad en una
/// base vacía. Las pantallas la leen igual que la de una persona. Los archivos no existen: no suenan, y no se debe escanear.
/// </summary>
public static class SampleLibrary
{
    private const long Day = 86_400_000;

    /// <summary>Llena la base si está vacía; si ya tiene fuentes no toca nada y devuelve false.</summary>
    public static async Task<bool> FillAsync(LibraryDatabase db, AppPaths paths, AppSettings settings)
    {
        if ((await db.ReadAsync(s => s.Sources.All()).ConfigureAwait(false)).Count > 0) return false;
        using var file = typeof(SampleLibrary).Assembly.GetManifestResourceStream("muestra.json")!;
        using var doc = await JsonDocument.ParseAsync(file).ConfigureAwait(false);
        var data = doc.RootElement;
        var art = Covers(data, paths.Art);
        await db.WriteAsync(s => Fill(s, data, art, paths)).ConfigureAwait(false);
        settings.SetupDone.Value = true;
        settings.ArtistImages.Value = false;   // sin salir a internet
        foreach (var q in new[] { "los faros", "clara vidal", "kind of blue", "cerati" }) settings.RememberSearch(q, Now());
        return true;
    }

    private static long Now() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    private static void Fill(SqlSession s, JsonElement data, Dictionary<string, string> art, AppPaths paths)
    {
        var now = Now();
        var sources = new Dictionary<string, (long Id, string Kind)>();
        foreach (var x in data.GetProperty("sources").EnumerateArray())
            sources[x.Text("id")] = (s.Sources.Insert(new SourceEntity(x.Text("kind"), x.Text("name"), x.Text("root"), LastScanAt: now - 3_600_000)), x.Text("kind"));
        SourceColors.Ensure(s);

        var downloaded = data.GetProperty("downloaded").EnumerateArray().Select(x => x.GetString()).ToHashSet();
        var tracks = new Dictionary<(string Album, int Song), TrackEntity>();   // lo que nombran las playlists y el historial
        var albums = new Dictionary<string, string>();                          // la clave de cada álbum
        foreach (var x in data.GetProperty("albums").EnumerateArray())
        {
            var (id, title, artist, year, genre) = (x.Text("id"), x.Text("title"), x.Text("artist"), (int)x.Number("year"), x.Text("genre"));
            var from = x.GetProperty("sources").EnumerateArray().Select(f => f.GetString()!).ToList();
            var (rate, bits, kbps) = Quality(x.Text("quality"));
            var key = albums[id] = Names.Key(title) + "|" + Names.Key(artist);
            var album = s.Albums.Insert(new AlbumEntity(key, title, artist, year, art[id]));
            var discs = x.GetProperty("discs").EnumerateArray().Select(d => d.GetInt32()).ToList();
            var seconds = x.GetProperty("seconds").EnumerateArray().Select(d => d.GetInt32()).ToList();
            var (n, format, ext) = (0, x.Text("format"), x.Text("format") switch { "DSF" => "dsf", "MP3" => "mp3", "ALAC" => "m4a", _ => "flac" });
            foreach (var name in x.GetProperty("songs").EnumerateArray().Select(t => t.GetString()!))
            {
                var inFirst = discs.Count == 0 || n < discs[0];
                var (disc, number) = (inFirst ? 1 : 2, inFirst ? n + 1 : n - discs[0] + 1);
                var track = new TrackEntity(name, artist, album, title, artist, disc, number, year, genre, seconds[n] * 1000L, Names.Key(artist) + "|" + Names.Key(name));
                track = track with { Id = s.Tracks.Insert(track) };
                tracks[(id, n)] = track;
                foreach (var who in Names.SplitArtists(artist))
                {
                    s.Artists.Insert(new ArtistEntity(Names.Key(who), who));
                    var artistId = s.Artists.Id(Names.Key(who))!.Value;
                    s.Artists.Link(new(track.Id, TrackArtistEntity.OfTrack, artistId, 0));
                    s.Artists.Link(new(track.Id, TrackArtistEntity.OfAlbum, artistId, 0));
                }
                foreach (var f in from)
                {
                    var (source, kind) = sources[f];
                    var path = $"{artist}/{title}/{number:00} - {name}.{ext}";
                    var location = kind is SourceKind.Tidal ? (100_000 + track.Id).ToString(CultureInfo.InvariantCulture) : path;
                    var size = kbps > 0 ? seconds[n] * kbps * 125L : (long)seconds[n] * rate * bits / 8 * 2 * 6 / 10;
                    var copy = s.Instances.Insert(new InstanceEntity(source, location, $"{kind.ToLowerInvariant()}:{location}", path, $"{artist}/{title}", "1", size, track.Id, format, name, artist, title, artist, genre,
                        year, disc, number, track.DurationMs, rate, bits, 2, kbps > 0 ? kbps : (int)(size * 8 / Math.Max(1, track.DurationMs)), "", "", false, now - (long)x.Number("added") * Day));
                    if (kind != SourceKind.Local && kind != SourceKind.Tidal && f == from[0] && downloaded.Contains(id))
                        s.Offline.Put(new(copy, Path.Combine(paths.Downloads, $"{copy}.{ext}"), "1", size, now - Day));
                    if (x.Number("mqa") > 0) s.Analysis.Put(new(copy, "1", 2, (int)x.Number("mqa") * 1000, false, false, false, false, bits, 0, now));
                }
                n++;
            }
        }

        var at = now;
        foreach (var t in Songs(data.GetProperty("liked"))) if (tracks.TryGetValue(t, out var track)) s.Likes.Like(track.Id, at -= 60_000);

        var catalog = data.GetProperty("catalog").EnumerateArray().ToDictionary(c => c.Text("id"));
        var age = 0;
        foreach (var p in data.GetProperty("playlists").EnumerateArray())
        {
            var made = now - age++ * Day;
            var songs = Songs(p.GetProperty("songs")).ToList();
            var missing = p.GetProperty("missing").EnumerateArray().ToList();
            var origin = p.Text("origin");
            var list = s.Playlists.Insert(new(p.Text("name"), origin, origin == PlaylistOrigin.Spotify ? "https://open.spotify.com/playlist/muestra" : "", made, made, p.Text("description"),
                RefreshedAt: origin == PlaylistOrigin.Spotify ? made : 0, RemoteTotal: origin == PlaylistOrigin.Spotify ? songs.Count + missing.Count : null));
            var items = songs.Select((t, i) => tracks.TryGetValue(t, out var k)
                ? new PlaylistItemEntity(list, i, k.Title, k.Artist, k.Album, k.DurationMs, MatchKey: k.MatchKey, AlbumKey: albums[t.Album], MatchedBy: "DATOS", AddedAt: made)
                : new PlaylistItemEntity(list, i, catalog[t.Album].GetProperty("songs")[t.Song].GetString()!, catalog[t.Album].Text("artist"), catalog[t.Album].Text("title"),
                    catalog[t.Album].GetProperty("seconds")[t.Song].GetInt32() * 1000L, AddedAt: made));
            s.Playlists.InsertItems(items.Concat(missing.Select((m, i) => new PlaylistItemEntity(list, songs.Count + i, m[0].GetString()!, m[1].GetString()!, DurationMs: m[2].GetInt32() * 1000L, AddedAt: made))));
        }

        // «21:31, hace 2 días», contado desde hoy. Lo de hoy que todavía no ocurre queda de ayer.
        foreach (var h in data.GetProperty("history").EnumerateArray())
        {
            var track = tracks[(h[0].GetString()!, h[1].GetInt32())];
            var copy = s.Instances.OfTrack(track.Id)[0];
            var when = DateTime.Today.AddDays(-h[3].GetInt32()) + TimeSpan.ParseExact(h[2].GetString()!, @"hh\:mm", CultureInfo.InvariantCulture);
            if (when > DateTime.Now) when = when.AddDays(-1);
            s.History.Add(new(copy.SourceId, copy.Location, new DateTimeOffset(when).ToUnixTimeMilliseconds()));
        }

        var sung = string.Join('\n', data.GetProperty("lyrics").EnumerateArray().Select(l => $"[{l[0].GetInt32() / 60:00}:{l[0].GetInt32() % 60:00}.00]{l[1].GetString()}"));
        s.Lyrics.Put(new(tracks[("animal", 1)].MatchKey, LyricsSource.LrcLib, sung, true, 0, null, now));
    }

    private static IEnumerable<(string Album, int Song)> Songs(JsonElement list) => list.EnumerateArray().Select(x => (x[0].GetString()!, x[1].GetInt32()));

    /// <summary>«24/96», «16/44.1», «DSD64» o «320».</summary>
    private static (int Rate, int Bits, int Kbps) Quality(string q)
    {
        if (q.StartsWith("DSD", StringComparison.Ordinal)) return (int.Parse(q[3..], CultureInfo.InvariantCulture) * 44_100, 1, 0);
        if (q.Split('/') is [var bits, var khz]) return ((int)Math.Round(double.Parse(khz, CultureInfo.InvariantCulture) * 1000), int.Parse(bits, CultureInfo.InvariantCulture), 0);
        return (44_100, 16, int.Parse(q, CultureInfo.InvariantCulture));
    }

    /// <summary>Una portada sencilla por álbum, con los colores que le dio la maqueta.</summary>
    private static Dictionary<string, string> Covers(JsonElement data, string folder)
    {
        Directory.CreateDirectory(folder);
        var (made, n) = (new Dictionary<string, string>(), 0);
        foreach (var x in data.GetProperty("albums").EnumerateArray())
        {
            var colors = x.GetProperty("colors").EnumerateArray().Select(c => Convert.ToUInt32(c.GetString()![1..], 16)).ToList();
            var path = made[x.Text("id")] = Path.Combine(folder, $"muestra-{x.Text("id")}.png");
            File.WriteAllBytes(path, Draw(colors[0], colors.Count > 1 ? colors[1] : 0xF4D6C9, n++));
        }
        return made;
    }

    private static byte[] Draw(uint back, uint front, int n)
    {
        const int size = 320;
        var pixels = new byte[size * size * 4];
        double cx = size * (0.3 + n % 5 * 0.1), cy = size * (0.35 + n % 4 * 0.1), r = size * (0.16 + n % 6 * 0.04);
        for (int y = 0, i = 0; y < size; y++)
            for (var x = 0; x < size; x++, i += 4)
            {
                var d = Math.Sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy));
                var (inside, light) = (Math.Clamp(r - d, 0, 1), 1.08 - 0.4 * (x + y) / (2.0 * size));   // el borde, suavizado
                for (var c = 0; c < 3; c++)
                {
                    double a = back >> (8 * c) & 0xFF, b = front >> (8 * c) & 0xFF;
                    pixels[i + c] = (byte)Math.Clamp((a + (b - a) * inside * 0.85) * light, 0, 255);
                }
            }
        return Png.Encode(pixels, size, size);
    }
}
