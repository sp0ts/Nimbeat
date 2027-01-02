using Nimbeat.Data;

namespace Nimbeat.Library;

/// <summary>
/// Ordena las copias en canciones, álbumes y artistas (D-51, D-52, D-56), con las reglas de <c>Librarian.kt</c>. Trabaja dentro de una escritura, carpeta por carpeta: el artista
/// de un álbum se decide mirando todas las pistas de ese álbum en la carpeta.
/// </summary>
/// <param name="merge">Juntar las copias de una misma canción; si no, cada copia es su propia canción (D-122).</param>
public sealed class Librarian(SqlSession s, bool merge)
{
    /// <summary>
    /// Vuelve a ubicar las copias de una carpeta, todas de una misma fuente, y dice en qué álbum quedó cada una. Si la fuente se organiza por carpetas (D-122), artista, álbum y título
    /// salen de la ruta; las etiquetas quedan guardadas y completan el resto.
    /// </summary>
    /// <param name="only">Solo los álbumes con esas claves (<see cref="AlbumKey"/>): los demás no cambiaron. Null: todos.</param>
    public List<(InstanceEntity Copy, long Album)> Attach(IReadOnlyList<InstanceEntity> copies, IReadOnlySet<string>? only = null)
    {
        var made = new List<(InstanceEntity, long)>();
        if (copies.Count == 0) return made;
        var byFolder = s.Sources.Get(copies[0].SourceId)?.OrganizeBy == Organize.Folders;
        foreach (var group in copies.Select(c => byFolder ? FromFolders(c) : c).GroupBy(c => Names.Key(c.Album)))
        {
            if (only?.Contains(group.Key) == false) continue;
            var all = group.ToList();
            var (artist, albums) = (AlbumArtist(all), new Dictionary<string, AlbumEntity>());
            foreach (var c in all) made.Add((c, Attach(c, artist, albums)));
        }
        return made;
    }

    /// <summary>La clave con que se agrupan en álbumes las copias de una carpeta.</summary>
    public static string AlbumKey(InstanceEntity copy, bool byFolder) => Names.Key((byFolder ? FromFolders(copy) : copy).Album);

    /// <summary>La copia vista como <c>Artista/Álbum/NN - Título</c>. Lo que la ruta no dice lo ponen las etiquetas. El artista del álbum es la carpeta: así no se parte por los invitados.</summary>
    public static InstanceEntity FromFolders(InstanceEntity i)
    {
        var p = PathTags.Parse(i.Path);
        static string Or(string a, string b) => a.Length > 0 ? a : b;
        return i with { Title = Or(p.Title, i.Title), Artist = Or(p.Artist, i.Artist), Album = Or(p.Album, i.Album), AlbumArtist = Or(p.Artist, i.AlbumArtist), Number = p.Track > 0 ? p.Track : i.Number, Disc = p.Disc > 0 ? p.Disc : i.Disc };
    }

    /// <summary>El de la etiqueta (el más repetido); si no hay, el artista principal, si es el mismo en todas; si no, «Varios artistas».</summary>
    public static string AlbumArtist(IReadOnlyList<InstanceEntity> album)
    {
        var tagged = album.Select(c => c.AlbumArtist.Trim()).Where(a => a.Length > 0).GroupBy(a => a).OrderByDescending(g => g.Count()).FirstOrDefault();
        if (tagged != null) return tagged.Key;
        var main = album.Select(c => Names.SplitArtists(c.Artist).FirstOrDefault() ?? "").DistinctBy(Names.Key).Take(2).ToList();
        return main.Count > 1 ? Names.Various : main[0].Length > 0 ? main[0] : Names.UnknownArtist;
    }

    private long Attach(InstanceEntity i, string albumArtist, Dictionary<string, AlbumEntity> albums)
    {
        var title = i.Album.Trim().Length > 0 ? i.Album : Names.UnknownAlbum;
        var key = Names.Key(title) + "|" + Names.Key(albumArtist);
        if (!albums.TryGetValue(key, out var album))
        {
            if (s.Albums.ByKey(key) is not { } known) { known = new(key, title, albumArtist, i.Year); known = known with { Id = s.Albums.Insert(known) }; }
            albums[key] = album = known;
        }
        if (i.Year > 0 && album.Year == 0) { s.Albums.SetYear(album.Id, i.Year); albums[key] = album with { Year = i.Year }; }

        var (clean, guests) = Names.Featuring(i.Title);
        var artists = Names.SplitArtists(i.Artist.Trim().Length > 0 ? i.Artist : albumArtist).Concat(guests).DistinctBy(Names.Key).ToList();
        if (artists.Count == 0) artists.Add(Names.UnknownArtist);
        var matchKey = Names.Key(artists[0]) + "|" + Names.Key(clean);
        var now = new TrackEntity(i.Title, string.Join("; ", artists), album.Id, album.Title, albumArtist, i.Disc, i.Number, i.Year, i.Genre, i.DurationMs, matchKey, i.Isrc, i.MbRecording);
        long id;
        if (Match(i, album.Id, matchKey) is not { } found)
        {
            id = s.Tracks.Insert(now);
            Link(id, artists, albumArtist);
        }
        else
        {
            id = found.Id;
            // Si es la única copia de la canción, la canción toma sus datos nuevos: año, género, invitados…
            if (found != (now with { Id = id, AlbumArtist = found.AlbumArtist, Album = found.Album }) && s.Instances.OfTrack(id).TrueForAll(x => x.Id == i.Id))
            {
                s.Tracks.Update(now with { Id = id });
                if (found.Artist != now.Artist) { s.Artists.Unlink(id); Link(id, artists, albumArtist); }
            }
        }
        if (i.TrackId != id) s.Instances.SetTrack(i.Id, id);
        return album.Id;
    }

    /// <summary>
    /// La misma canción, ya conocida en este álbum (D-52): por su id de MusicBrainz, su ISRC, o artista y título, con una duración a ±2 s y sin chocar en disco y número. En una
    /// recopilación, la misma grabación es otra canción.
    /// </summary>
    private TrackEntity? Match(InstanceEntity i, long album, string matchKey)
    {
        IEnumerable<TrackEntity> Candidates()
        {
            if (i.MbRecording.Length > 0) foreach (var t in s.Tracks.ByMbid(i.MbRecording)) yield return t;
            if (i.Isrc.Length > 0) foreach (var t in s.Tracks.ByIsrc(i.Isrc)) yield return t;
            foreach (var t in s.Tracks.ByKey(matchKey)) yield return t;
        }
        return Candidates().FirstOrDefault(t => t.AlbumId == album
            && (i.DurationMs == 0 || t.DurationMs == 0 || Math.Abs(i.DurationMs - t.DurationMs) <= 2000)
            && !(i.Number > 0 && t.Number > 0 && (i.Number != t.Number || i.Disc > 0 && t.Disc > 0 && i.Disc != t.Disc))
            && (merge || s.Instances.OfTrack(t.Id).TrueForAll(x => x.Id == i.Id)));
    }

    private void Link(long track, List<string> artists, string albumArtist)
    {
        void Put(int role, IEnumerable<string> names)
        {
            foreach (var (n, name) in names.Index())
                if (Names.Key(name) is { Length: > 0 } key) s.Artists.Link(new(track, role, s.Artists.Id(key) ?? s.Artists.Insert(new(key, name)), n));
        }
        Put(TrackArtistEntity.OfTrack, artists);
        Put(TrackArtistEntity.OfAlbum, Names.SplitArtists(albumArtist));
    }

    /// <summary>
    /// Vuelve a armar las canciones, los álbumes y los artistas de esas fuentes con las copias guardadas (D-122), sin leer archivos. Las portadas se conservan por carpeta; descargas e
    /// historial van por copia, así que no se pierden.
    /// </summary>
    public static void Regroup(SqlSession s, IReadOnlyList<long> sources, bool merge)
    {
        var librarian = new Librarian(s, merge);
        var art = s.Instances.ArtOf(sources).ToLookup(a => (a.SourceId, a.Folder), a => a.ArtPath);
        s.Instances.Detach(sources);
        s.Tracks.DeleteOrphans();
        foreach (var f in s.Instances.FoldersOf(sources))
        {
            var placed = librarian.Attach(s.Instances.OfFolder(f.SourceId, f.Folder));
            if (art[(f.SourceId, f.Folder)].FirstOrDefault() is not { } path) continue;
            foreach (var album in placed.Select(p => p.Album).Distinct()) if (s.Albums.Art(album) == null) s.Albums.SetArt(album, path);
        }
        s.Tracks.DeleteOrphans();
    }
}
