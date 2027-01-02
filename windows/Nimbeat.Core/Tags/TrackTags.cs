// Portado de Mod Aurora (sp0ts/ModAurora, lector de etiquetas de Dropbox), Apache 2.0, por el camino de library/…/tags. Ver D-91.
using System.Globalization;
using System.Text.RegularExpressions;

namespace Nimbeat.Tags;

/// <summary>Lo que dicen las etiquetas y el encabezado de un archivo. Un texto vacío o un cero: el archivo no lo trae.</summary>
/// <param name="Artist">Varios, separados por «; ».</param>
/// <param name="Isrc">Con <paramref name="MbRecording"/>, para emparejar copias (D-52).</param>
/// <param name="Lyrics">Letra incrustada (D-133); si es sincronizada, en LRC.</param>
/// <param name="Codec">El formato, cuando la extensión no basta para saberlo: ALAC, FLAC, AAC u OPUS dentro de un .m4a o un .ogg.</param>
public sealed record TrackTags(string Title = "", string Artist = "", string Album = "", string AlbumArtist = "", string Genre = "", int Year = 0, int Track = 0, int Disc = 0,
    long DurationMs = 0, int SampleRate = 0, int BitDepth = 0, int Channels = 0, int BitrateKbps = 0, float ReplayGainTrack = 0, float ReplayGainAlbum = 0,
    string Isrc = "", string MbRecording = "", string Lyrics = "", string Codec = "")
{
    public bool HasText => Title.Length > 0 || Artist.Length > 0 || Album.Length > 0;
}

/// <param name="Damaged">El archivo está cortado o dañado: es lo que se alcanzó a leer.</param>
public sealed record TagResult(TrackTags Tags, byte[]? Picture, bool Damaged = false);

/// <summary>Junta los campos de cualquier formato de etiqueta: en los de un solo valor gana el primero; las listas guardan todos los distintos.</summary>
internal sealed partial class TagBuilder
{
    /// <summary>Una lista sin repetidos, en orden.</summary>
    private sealed class Values : List<string>
    {
        public void Put(string v) { if (v.Length > 0 && !Contains(v)) Add(v); }
        public override string ToString() => string.Join("; ", this);
    }

    private readonly Values artists = [], albumArtists = [], genres = [];
    private string title = "", album = "", isrc = "", recording = "", lyrics = "";
    private int year, originalYear, track, disc;
    private float? gain, albumGain;
    public long DurationMs;
    public int SampleRate, BitDepth, Channels, BitrateKbps;
    public string Codec = "";
    /// <summary>Portadas de los comentarios de Ogg, en base64: se abren solo si hace falta una.</summary>
    public readonly List<string> PictureBlocks = [];

    public bool HasText => title.Length > 0 || artists.Count > 0 || album.Length > 0;

    /// <summary>Un campo al estilo Vorbis o APE. ID3 y MP4 traducen los suyos a estos nombres.</summary>
    public void Field(string key, string raw)
    {
        var value = raw.Trim().TrimEnd('\0').Trim();
        if (value.Length == 0) return;
        switch (key.Trim().ToUpperInvariant())
        {
            case "TITLE": if (title.Length == 0) title = value; break;
            case "ARTIST": artists.Put(value); break;
            case "ALBUM": if (album.Length == 0) album = value; break;
            case "ALBUMARTIST" or "ALBUM ARTIST" or "ALBUM_ARTIST" or "BAND": albumArtists.Put(value); break;
            case "GENRE": genres.Put(GenreName(value)); break;
            case "DATE" or "YEAR": if (year == 0) year = YearOf(value); break;
            case "ORIGINALDATE" or "ORIGINALYEAR": if (originalYear == 0) originalYear = YearOf(value); break;
            case "TRACKNUMBER" or "TRACK": if (track == 0) track = NumberOf(value); break;
            case "DISCNUMBER" or "DISC": if (disc == 0) disc = NumberOf(value); break;
            case "REPLAYGAIN_TRACK_GAIN": gain ??= GainOf(value); break;
            case "REPLAYGAIN_ALBUM_GAIN": albumGain ??= GainOf(value); break;
            case "METADATA_BLOCK_PICTURE": PictureBlocks.Add(value); break;
            case "ISRC" or "TSRC": if (isrc.Length == 0) isrc = string.Concat(value.ToUpperInvariant().Where(char.IsLetterOrDigit)); break;
            case "MUSICBRAINZ_TRACKID" or "MUSICBRAINZ TRACK ID": if (recording.Length == 0) recording = value.ToLowerInvariant(); break;
            case "LYRICS" or "UNSYNCEDLYRICS" or "UNSYNCED LYRICS" or "UNSYNCED_LYRICS" or "SYNCEDLYRICS" or "SYNCED LYRICS" or "LYRICS_SYNCED":
                // Una sincronizada gana a una sin tiempos.
                if (lyrics.Length == 0 || !HasTimes(lyrics) && HasTimes(value)) lyrics = value.Replace("\r\n", "\n").Replace('\r', '\n');
                break;
        }
    }

    /// <summary>Completa lo que falta con otra etiqueta del mismo archivo.</summary>
    public void FillFrom(TagBuilder o)
    {
        if (title.Length == 0) title = o.title;
        if (artists.Count == 0) artists.AddRange(o.artists);
        if (album.Length == 0) album = o.album;
        if (albumArtists.Count == 0) albumArtists.AddRange(o.albumArtists);
        if (genres.Count == 0) genres.AddRange(o.genres);
        if (year == 0) year = o.year;
        if (originalYear == 0) originalYear = o.originalYear;
        if (track == 0) track = o.track;
        if (disc == 0) disc = o.disc;
        gain ??= o.gain;
        albumGain ??= o.albumGain;
        if (DurationMs == 0) DurationMs = o.DurationMs;
        if (isrc.Length == 0) isrc = o.isrc;
        if (recording.Length == 0) recording = o.recording;
        if (lyrics.Length == 0) lyrics = o.lyrics;
    }

    /// <summary>Se queda con lo de la otra, entero.</summary>
    public void Take(TagBuilder o)
    {
        (title, album, isrc, recording, lyrics, year, originalYear, track, disc, gain, albumGain) = ("", "", "", "", "", 0, 0, 0, 0, null, null);
        foreach (var list in new[] { artists, albumArtists, genres }) list.Clear();
        FillFrom(o);
        (DurationMs, SampleRate, BitDepth, Channels, BitrateKbps) = (o.DurationMs, o.SampleRate, o.BitDepth, o.Channels, o.BitrateKbps);
    }

    public TrackTags Build() => new(title, artists.ToString(), album, albumArtists.ToString(), genres.ToString(), year != 0 ? year : originalYear, track, disc,
        Math.Max(0, DurationMs), SampleRate, BitDepth, Channels, BitrateKbps, gain ?? 0, albumGain ?? 0, isrc, recording, lyrics, Codec);

    /// <summary>Si una letra trae tiempos ([mm:ss…]).</summary>
    public static bool HasTimes(string text) => LrcTime().IsMatch(text);
    public static int YearOf(string v) => FourDigits().Match(v) is { Success: true } m && int.Parse(m.Value, CultureInfo.InvariantCulture) is >= 1000 and <= 2999 and var y ? y : 0;
    public static int NumberOf(string v) => LeadingNumber().Match(v) is { Success: true } m ? int.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture) : 0;
    public static float? GainOf(string v) => Gain().Match(v) is { Success: true } m && float.TryParse(m.Value.Replace(',', '.'), CultureInfo.InvariantCulture, out var g) ? g : null;

    /// <summary>«(17)», «17» y «(17)Rock» son números de género de ID3v1.</summary>
    public static string GenreName(string v)
    {
        if (GenreRef().Match(v) is { Success: true } m) return m.Groups[2].Value.Trim() is { Length: > 0 } own ? own : Genre(int.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture)) ?? v;
        return int.TryParse(v, CultureInfo.InvariantCulture, out var n) ? Genre(n) ?? v : v;
    }
    public static string? Genre(int n) => n >= 0 && n < Genres.Length ? Genres[n] : null;

    [GeneratedRegex("[0-9]{4}")] private static partial Regex FourDigits();
    [GeneratedRegex(@"^\s*([0-9]{1,4})")] private static partial Regex LeadingNumber();
    [GeneratedRegex(@"[-+]?[0-9]+(?:[.,][0-9]+)?")] private static partial Regex Gain();
    [GeneratedRegex(@"^\(([0-9]{1,3})\)(.*)$", RegexOptions.Singleline)] private static partial Regex GenreRef();
    [GeneratedRegex(@"\[[0-9]{1,3}:[0-9]{2}")] private static partial Regex LrcTime();

    private static readonly string[] Genres =
    [
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
        "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
        "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk",
        "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
        "Alternative Rock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic",
        "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
        "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes",
        "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock",
    ];
}
