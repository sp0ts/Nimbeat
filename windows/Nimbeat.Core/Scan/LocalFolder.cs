using Nimbeat.Diagnostics;
using Nimbeat.Tags;

namespace Nimbeat.Scan;

/// <summary>Una carpeta de este PC con sus subcarpetas: de un disco interno, uno externo o una unidad de red de Windows.</summary>
/// <param name="concurrency">Archivos a la vez: pocos en un disco que gira, para no hacerlo saltar de un lado a otro.</param>
public sealed class LocalFolder(string root, int concurrency = 2) : IFileSource
{
    // OFFLINE, RECALL_ON_OPEN y RECALL_ON_DATA_ACCESS: el contenido está en OneDrive y abrirlo lo baja entero.
    private const FileAttributes InCloud = FileAttributes.Offline | (FileAttributes)0x40000 | (FileAttributes)0x400000;
    private static readonly EnumerationOptions Plain = new() { AttributesToSkip = 0, IgnoreInaccessible = false, ReturnSpecialDirectories = false };

    public int Concurrency => concurrency;
    public bool Cheap => true;

    public static bool IsAsleep(FileAttributes a) => (a & InCloud) != 0;
    public static string RevOf(long size, DateTime written) => $"{size}:{written.Ticks}";

    private void CheckRoot(Exception? e = null)
    {
        if (!Directory.Exists(root)) throw new SourceTroubleException(SourceTrouble.Away, "La carpeta no está: se movió, se borró o su disco no está conectado", e);
    }

    public Task<SourceListing> ListAsync(Action<int> found, CancellationToken cancel) => Task.Run(() => List(found, cancel), cancel);

    private SourceListing List(Action<int> found, CancellationToken cancel)
    {
        CheckRoot();
        var (audio, images, closed, complete) = (new List<SourceFile>(), new List<SourceFile>(), new List<string>(), true);
        // Carpetas de verdad que ya se recorren: un enlace que lleva a una de ellas, o que las contiene, sería un círculo o una copia.
        var walked = new List<string> { Full(root) };
        // Las pendientes: su ruta en la biblioteca y dónde están de verdad.
        var pending = new Queue<(string Path, string Where)>();
        pending.Enqueue(("", root));
        while (pending.TryDequeue(out var at))
        {
            cancel.ThrowIfCancellationRequested();
            try
            {
                foreach (var info in new DirectoryInfo(at.Where).EnumerateFileSystemInfos("*", Plain))
                {
                    var name = info.Name;
                    // En Windows lo oculto lo dice el atributo, no el punto: «...And Justice for All» es un disco. «._x» son restos de macOS.
                    if ((info.Attributes & FileAttributes.Hidden) != 0 || name.StartsWith("._", StringComparison.Ordinal)) continue;
                    var path = at.Path.Length == 0 ? name : $"{at.Path}/{name}";
                    var folder = (info.Attributes & FileAttributes.Directory) != 0;
                    var link = (info.Attributes & FileAttributes.ReparsePoint) != 0 && info.LinkTarget != null;   // OneDrive marca lo suyo igual que un enlace, pero sin destino
                    if (!folder && !link && !AudioFiles.IsSong(name) && !AudioFiles.IsPicture(name)) continue;
                    if (HasBrokenText(name)) { Log.Warn(Area.Scan, "Un archivo tiene un nombre que no es texto válido y se salta"); continue; }
                    var real = info;
                    if (link)
                    {
                        // Roto, o a un disco que ahora no está: lo que hubiera del otro lado no se da por borrado.
                        if (TargetOf(info) is not { } there) { closed.Add(path); continue; }
                        real = there;
                        folder = real is DirectoryInfo;
                        if (folder)
                        {
                            var target = Full(real.FullName);
                            if (walked.Exists(w => Contains(w, target) || Contains(target, w))) continue;
                            walked.Add(target);
                        }
                    }
                    if (folder) { pending.Enqueue((path, real.FullName)); continue; }
                    if (!AudioFiles.IsSong(name) && !AudioFiles.IsPicture(name)) continue;
                    var file = (FileInfo)real;
                    var made = new SourceFile(path, info.FullName, path, file.Length, RevOf(file.Length, file.LastWriteTimeUtc), IsAsleep(file.Attributes));
                    if (AudioFiles.IsPicture(name)) { images.Add(made); continue; }
                    audio.Add(made);
                    if (audio.Count % 50 == 0) found(audio.Count);
                }
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                // Sin permiso, o se fue a mitad. Lo que hubiera ahí no se da por borrado.
                CheckRoot(e);
                if (at.Path.Length == 0) throw new SourceTroubleException(e is UnauthorizedAccessException ? SourceTrouble.Denied : SourceTrouble.Other, "No se puede leer la carpeta", e);
                if (e is UnauthorizedAccessException) closed.Add(at.Path); else complete = false;
                Log.Warn(Area.Scan, "No se pudo leer una carpeta", e);
            }
        }
        CheckRoot();   // un disco que se va a mitad puede verse como una carpeta vacía
        found(audio.Count);
        return new(audio, images, complete) { Closed = closed };
    }

    private static FileSystemInfo? TargetOf(FileSystemInfo link)
    {
        try { return link.ResolveLinkTarget(returnFinalTarget: true) is { Exists: true } there ? there : null; }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.Scan, "Un enlace no se pudo seguir", e); return null; }
    }

    private static string Full(string path) => Path.TrimEndingDirectorySeparator(Path.GetFullPath(new DirectoryInfo(path).ResolveLinkTarget(true)?.FullName ?? path));
    /// <summary>La segunda carpeta es la primera o está dentro de ella.</summary>
    public static bool Contains(string outer, string inner)
    {
        var how = OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal;
        outer = Path.TrimEndingDirectorySeparator(outer);
        return inner.StartsWith(outer, how) && (inner.Length == outer.Length || Path.EndsInDirectorySeparator(outer) || inner[outer.Length] == Path.DirectorySeparatorChar);
    }

    // Windows admite nombres con media letra (un par UTF-16 roto): la base no los puede guardar.
    private static bool HasBrokenText(string s)
    {
        for (var i = 0; i < s.Length; i++)
        {
            if (!char.IsSurrogate(s[i])) continue;
            if (i + 1 >= s.Length || !char.IsSurrogatePair(s[i], s[i + 1])) return true;
            i++;
        }
        return false;
    }

    private const int MostTags = 64 << 20;   // leer del disco no cuesta: el límite solo evita leer archivos enteros por error

    public async Task<T> OpenAsync<T>(SourceFile file, Func<RangeReader, Task<T>> read, CancellationToken cancel)
    {
        try
        {
            using var h = File.OpenHandle(file.Uri, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, FileOptions.RandomAccess);
            return await read(new RangeReader(RandomAccess.GetLength(h), (at, n) => { cancel.ThrowIfCancellationRequested(); return new(Read(h, at, n)); }, MostTags)).ConfigureAwait(false);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { CheckRoot(e); throw; }
    }

    private static byte[] Read(Microsoft.Win32.SafeHandles.SafeFileHandle h, long at, int length)
    {
        var made = GC.AllocateUninitializedArray<byte>(length);
        var n = 0;
        while (n < length && RandomAccess.Read(h, made.AsSpan(n), at + n) is > 0 and var got) n += got;
        return n == length ? made : made[..n];
    }

    public async Task<byte[]?> ReadAsync(SourceFile file, int most, CancellationToken cancel)
    {
        if (file.Size > most || file.Asleep) return null;
        try { return await File.ReadAllBytesAsync(file.Uri, cancel).ConfigureAwait(false); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { CheckRoot(e); Log.Warn(Area.Scan, "No se pudo leer una portada", e); return null; }
    }
}
