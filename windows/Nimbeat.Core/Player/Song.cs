using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Navigation;

namespace Nimbeat.Player;

/// <summary>De dónde salió lo que suena: su nombre y la pantalla a la que se puede volver.</summary>
public sealed record Origin(string Name, Place? Where = null)
{
    public static Origin Library => new(Texts.Tx.your_library, new("canciones"));
}

/// <summary>
/// Una canción de la cola: de la biblioteca (<see cref="Row"/> y <see cref="Copy"/>) o un archivo suelto (<see cref="File"/>). La misma canción puede estar dos veces: se distinguen
/// por <see cref="Key"/>, que es también el número de pista que recibe el motor.
/// </summary>
public sealed record Song(string Title, string Artist, string Album)
{
    private static int last;

    public int Key { get; private init; } = Interlocked.Increment(ref last);
    public SongRow? Row { get; init; }
    /// <summary>Un archivo que no es de la biblioteca.</summary>
    public string? File { get; init; }
    /// <summary>La copia que suena; null en un archivo suelto.</summary>
    public SongCopy? Copy { get; init; }
    /// <summary>Agregada a mano: la cola la muestra aparte y va antes que el resto (D-121).</summary>
    public bool Added { get; init; }
    /// <summary>La regla de copia de donde vino (la de su playlist) y la copia fijada; null: según Ajustes.</summary>
    public CopyPolicy? Rule { get; init; }

    public long TrackId => Row?.Id ?? 0;
    public long AlbumId => Row?.AlbumId ?? 0;
    public string? ArtPath => Row?.ArtPath;
    /// <summary>Lo que dura según sus etiquetas; 0 si no se sabe.</summary>
    public double Seconds => (Row?.DurationMs ?? 0) / 1000.0;
    /// <summary>El archivo en este PC, o vacío si viene de la nube o de un servidor.</summary>
    public string Path => File ?? Copy?.LocalPath ?? "";
    /// <summary>Viene de la nube o de un servidor: abrirla puede fallar por la red.</summary>
    public bool Remote => File == null && Copy is { OnDevice: false };
    /// <summary>Sin copia que pueda sonar ahora: se salta.</summary>
    public bool Blocked => Copy is { Available: false };

    public static Song Of(SongRow row, SongCopy? copy, CopyPolicy? rule = null) => new(row.Title, row.Artist, row.Album) { Row = row, Copy = copy, Rule = rule };

    /// <summary>La misma con otra copia. Para el motor es otra pista.</summary>
    public Song With(SongCopy copy, CopyPolicy? rule = null) => this with { Key = Interlocked.Increment(ref last), Copy = copy, Rule = rule ?? Rule };

    /// <summary>La misma canción, otra vez en la cola.</summary>
    public Song Again(bool added) => this with { Key = Interlocked.Increment(ref last), Added = added };

    public bool Equals(Song? other) => other?.Key == Key;
    public override int GetHashCode() => Key;
}

/// <summary>Cómo llega el reproductor a las canciones. Así no sabe de bases ni de servidores.</summary>
public interface ISongLoader
{
    /// <summary>Lo que se le entrega al motor. Si no se puede, lanza el motivo (<see cref="OpenTrouble.Of(Exception, bool)"/>).</summary>
    Task<SongMedia> OpenAsync(Song song, CancellationToken stop);
    /// <summary>Otra copia de la misma canción, sin las que ya se probaron; null si no queda.</summary>
    Task<SongCopy?> AlternativeAsync(Song song, CopyPolicy policy, IReadOnlySet<long> tried);
    /// <summary>La copia de cada una con su regla, en el mismo orden; null si ya no está.</summary>
    Task<IReadOnlyList<SongCopy?>> ChooseAsync(IReadOnlyList<(Song Song, CopyPolicy Policy)> songs);
}

/// <summary>Abre las copias de un tipo de fuente. Cada fuente que suena por internet o por la red pone el suyo en <see cref="SongLoader.Openers"/>.</summary>
public interface ICopyOpener
{
    /// <summary>
    /// La canción como algo que va llegando (<see cref="SongSource"/>), o ya entera en un archivo. Corre fuera del hilo de la interfaz. Lo que falle se lanza: con
    /// <see cref="SourceException"/>, si se sabe si vale la pena insistir y cuánto pidió esperar el servidor.
    /// </summary>
    Task<SongMedia> OpenAsync(Song song, SongCopy copy, CancellationToken stop);
}

public sealed class SongLoader(CopyChooser copies) : ISongLoader
{
    public CopyChooser Copies { get; } = copies;
    /// <summary>Por tipo de fuente (<see cref="SourceKind"/>).</summary>
    public Dictionary<string, ICopyOpener> Openers { get; } = [];

    public Task<SongMedia> OpenAsync(Song song, CancellationToken stop) => Task.Run(() =>
    {
        if (song.Path is { Length: > 0 } path) return System.IO.File.Exists(path) ? Task.FromResult(new SongMedia(path)) : throw new FileNotFoundException("El archivo ya no está");
        if (song.Copy is not { } copy) throw new FileNotFoundException("La canción no tiene copia");
        return Openers.TryGetValue(copy.Source.Kind, out var opener) ? opener.OpenAsync(song, copy, stop)
            : throw new SourceException($"Todavía no se puede escuchar desde {copy.Source.Kind}", TroubleKind.Song);
    }, stop);

    public async Task<SongCopy?> AlternativeAsync(Song song, CopyPolicy policy, IReadOnlySet<long> tried) => song.TrackId == 0 ? null : await Copies.AlternativeAsync(song.TrackId, policy, tried).ConfigureAwait(false);

    public async Task<IReadOnlyList<SongCopy?>> ChooseAsync(IReadOnlyList<(Song Song, CopyPolicy Policy)> songs) => await Copies.ForAsync([.. songs.Select(s => (s.Song.TrackId, s.Policy))]).ConfigureAwait(false);
}
