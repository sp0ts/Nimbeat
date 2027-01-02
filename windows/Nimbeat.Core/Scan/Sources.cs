using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Tags;
using Nimbeat.Texts;

namespace Nimbeat.Scan;

/// <summary>Un archivo de una fuente: dónde está, cómo abrirlo y una revisión que cambia si el archivo cambia (D-42).</summary>
/// <param name="Location">Su identificador estable en la fuente: la ruta relativa, o el id del servicio.</param>
/// <param name="Uri">Cómo abrirlo. En este PC, la ruta completa.</param>
/// <param name="Path">La ruta relativa a la raíz, con «/».</param>
/// <param name="Asleep">Leerlo obligaría a bajarlo entero (OneDrive sin descargar): se muestra con los datos de su ruta y se lee cuando ya esté.</param>
public sealed record SourceFile(string Location, string Uri, string Path, long Size, string Rev, bool Asleep = false)
{
    public string Folder => Path.LastIndexOf('/') is >= 0 and var i ? Path[..i] : "";
    public string Name => Path[(Path.LastIndexOf('/') + 1)..];
    public string Extension => AudioFiles.ExtensionOf(Name);
}

/// <summary>La lista de una fuente.</summary>
/// <param name="Complete">
/// Está todo: lo que no viene, ya no existe. <b>Con false nunca se borra nada</b> por no venir: sirve para una lista a la que le faltan partes, y para una de solo lo que cambió.
/// </param>
public sealed record SourceListing(IReadOnlyList<SourceFile> Audio, IReadOnlyList<SourceFile> Images, bool Complete)
{
    /// <summary>Lo que la fuente dice expresamente que se borró, por su <see cref="SourceFile.Location"/>. Para las listas de solo cambios.</summary>
    public IReadOnlyList<string> Removed { get; init; } = [];
    /// <summary>Desde dónde seguir la próxima vez, si la fuente sabe listar solo los cambios. Se guarda en <see cref="SourceEntity.Cursor"/> al terminar bien.</summary>
    public string? Cursor { get; init; }
    /// <summary>Carpetas que no dejan leer (sin permiso, o un enlace a un disco que no está). Si había algo conocido ahí, la lista no cuenta como completa.</summary>
    public IReadOnlyList<string> Closed { get; init; } = [];
}

public static class AudioFiles
{
    private static readonly HashSet<string> Songs = new(StringComparer.OrdinalIgnoreCase)
        { "flac", "wav", "w64", "aif", "aiff", "aifc", "caf", "ape", "wv", "tta", "mp3", "aac", "m4a", "mp4", "alac", "opus", "ogg", "oga", "mka", "dsf", "dff" };
    private static readonly HashSet<string> Pictures = new(StringComparer.OrdinalIgnoreCase) { "jpg", "jpeg", "png", "webp" };

    public static IEnumerable<string> Extensions => Songs;
    public static bool IsSong(string path) => Songs.Contains(ExtensionOf(path));
    public static bool IsPicture(string path) => Pictures.Contains(ExtensionOf(path));
    public static string ExtensionOf(string path) => System.IO.Path.GetExtension(path).TrimStart('.').ToLowerInvariant();
}

/// <summary>Por qué no se pudo leer una fuente.</summary>
public enum SourceTrouble
{
    /// <summary>El disco no está conectado, no hay red o el servidor no responde.</summary>
    Away,
    /// <summary>La cuenta pide entrar otra vez.</summary>
    SignIn,
    Denied,
    /// <summary>Está, pero sin nada adentro, y antes tenía música.</summary>
    Empty,
    Other,
}

/// <summary>Un problema que detiene el escaneo de una fuente y no borra nada. Un archivo que no se puede leer no es esto.</summary>
public sealed class SourceTroubleException(SourceTrouble trouble, string message, Exception? inner = null) : IOException(message, inner)
{
    public SourceTrouble Trouble { get; } = trouble;
}

/// <summary>Cómo queda guardado un problema en <see cref="SourceEntity.LastError"/>: su tipo y su código del registro, «AWAY ESC-3F9A». El texto se arma al mostrarlo, en el idioma de ahora.</summary>
public sealed record SourceProblem(SourceTrouble Trouble, string Code)
{
    private static readonly string[] Names = ["AWAY", "SIGN_IN", "DENIED", "EMPTY", "OTHER"];
    public override string ToString() => $"{Names[(int)Trouble]} {Code}".Trim();
    public static SourceProblem? Parse(string? saved)
    {
        if (saved == null) return null;
        var parts = saved.Split(' ', 2);
        return Array.IndexOf(Names, parts[0]) is >= 0 and var i ? new((SourceTrouble)i, parts.Length > 1 ? parts[1] : "") : new(SourceTrouble.Other, "");
    }

    /// <summary>En palabras simples. <paramref name="pc"/>: es una carpeta de este PC.</summary>
    public string Text(bool pc) => Trouble switch
    {
        SourceTrouble.Away => pc ? Tx.src_away_pc : Tx.src_away, SourceTrouble.SignIn => Tx.sign_in_again, SourceTrouble.Denied => Tx.src_denied, SourceTrouble.Empty => Tx.src_empty_now, _ => Tx.src_failed,
    };
}

public enum ScanPhase { Listing, Reading, Done, Cancelled, Failed }

/// <summary>En qué va una fuente, para mostrarlo.</summary>
/// <param name="Done">Archivos leídos; al listar, los encontrados.</param>
/// <param name="Total">Los que hay que leer; 0 mientras no se sabe.</param>
public sealed record ScanState(ScanPhase Phase, int Done = 0, int Total = 0)
{
    public SourceProblem? Problem { get; init; }
    /// <summary>Al terminar: canciones nuevas, cambiadas y quitadas, y archivos que no se pudieron leer.</summary>
    public int New { get; init; }
    public int Changed { get; init; }
    public int Removed { get; init; }
    public int Unread { get; init; }
    public bool Running => Phase is ScanPhase.Listing or ScanPhase.Reading;
    /// <summary>De 0 a 1.</summary>
    public double Part => Total == 0 ? 0 : (double)Done / Total;
    public int Percent => (int)(Part * 100);
}

/// <summary>Lo que recibe una fuente para ponerse al día.</summary>
/// <param name="ByHand">Lo pidió la persona.</param>
public sealed record SourceUpdate(SourceEntity Source, LibraryDatabase Db, Scanner Scanner, ArtStore Art, bool ByHand, Action<ScanState> Report, CancellationToken Cancel);

/// <summary>
/// Una fuente, sea cual sea. Hay dos clases: la que es una carpeta con archivos implementa <see cref="IFileSource"/> y el resto lo hace <see cref="Scanner"/>; la que da los datos
/// por su API (Navidrome, Jellyfin, Plex, Tidal) implementa solo esto y escribe ella en la base, con <see cref="Library.Librarian"/>.
/// <para>Se registra en <see cref="Library.MusicLibrary.Kinds"/>. Lo que le impide leer se lanza como <see cref="SourceTroubleException"/>.</para>
/// </summary>
public interface ISource
{
    /// <summary>Deja lo guardado igual a lo que tiene la fuente. Corre fuera del hilo de la interfaz, de a una vez por fuente.</summary>
    Task UpdateAsync(SourceUpdate u);
    /// <summary>La persona la quitó: soltar su cuenta, sus claves y su caché. Sus filas ya no están en la base.</summary>
    Task ForgetAsync() => Task.CompletedTask;
}

/// <summary>Una fuente que es una carpeta con archivos: del PC, de la red o de la nube (<c>LibrarySource.kt</c>).</summary>
public interface IFileSource : ISource
{
    /// <summary>Archivos que se leen a la vez: pocos en un disco, muchos en la nube, donde cada lectura es sobre todo espera.</summary>
    int Concurrency { get; }
    /// <summary>Leer un trozo no cuesta nada: se puede buscar la portada en más de una canción por carpeta.</summary>
    bool Cheap => false;

    /// <summary>Todo lo que hay o, si la fuente sabe, solo lo que cambió desde <see cref="SourceEntity.Cursor"/>. <paramref name="found"/>: cuántas canciones lleva.</summary>
    Task<SourceListing> ListAsync(Action<int> found, CancellationToken cancel);
    /// <summary>
    /// Abre un archivo para leerlo por partes mientras dure <paramref name="read"/>. Si falla solo ese archivo, lanza cualquier otra excepción: se vuelve a intentar en el próximo
    /// escaneo. Si es la fuente la que no responde, <see cref="SourceTroubleException"/>.
    /// </summary>
    Task<T> OpenAsync<T>(SourceFile file, Func<RangeReader, Task<T>> read, CancellationToken cancel);
    /// <summary>Un archivo chico entero (una portada suelta), o null si no se puede o pasa de <paramref name="most"/>.</summary>
    Task<byte[]?> ReadAsync(SourceFile file, int most, CancellationToken cancel);
    /// <summary>Lo que costó, para el registro: pedidos y datos.</summary>
    string Cost => "";

    Task ISource.UpdateAsync(SourceUpdate u) => u.Scanner.ScanAsync(u.Source.Id, this, u.ByHand, u.Report, u.Cancel);
}
