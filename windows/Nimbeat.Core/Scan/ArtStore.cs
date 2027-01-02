using System.Security.Cryptography;
using Nimbeat.Diagnostics;

namespace Nimbeat.Scan;

/// <summary>
/// Las portadas de los álbumes: un archivo por imagen distinta, con nombre según su contenido, en <see cref="AppPaths.Art"/>. Las pantallas las piden a <c>Covers</c> con su ruta. Solo
/// van portadas de álbumes: <see cref="Prune"/> borra las demás.
/// </summary>
/// <param name="shrink">La app la achica a lo más que se muestra; null si no es una imagen. Sin esto (las pruebas) se guarda tal cual.</param>
public sealed class ArtStore(string folder, Func<byte[], Task<byte[]?>>? shrink = null)
{
    /// <summary>Lo que se respeta al limpiar: una portada recién guardada que su álbum todavía no tiene, o la de una fuente quitada que se puede deshacer.</summary>
    private static readonly TimeSpan Fresh = TimeSpan.FromHours(1);

    /// <summary>La guarda y devuelve su ruta; null si no es una imagen o no se pudo.</summary>
    public async Task<string?> SaveAsync(byte[] image)
    {
        if (!LooksLikeImage(image)) return null;
        var path = Path.Combine(folder, Convert.ToHexStringLower(SHA1.HashData(image)) + ".jpg");
        if (File.Exists(path)) return path;
        try
        {
            var small = shrink != null ? await shrink(image).ConfigureAwait(false) : image;
            if (small == null) return null;
            Directory.CreateDirectory(folder);
            var draft = Path.Combine(folder, Guid.NewGuid().ToString("N") + ".tmp");
            await File.WriteAllBytesAsync(draft, small).ConfigureAwait(false);
            File.Move(draft, path, overwrite: true);
            return path;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Error(Area.Scan, "No se pudo guardar una portada", e); return null; }
    }

    private static bool LooksLikeImage(byte[] b) => b is [0xFF, 0xD8, ..] or [0x89, (byte)'P', (byte)'N', (byte)'G', ..] or [(byte)'G', (byte)'I', (byte)'F', ..] or [(byte)'B', (byte)'M', ..]
        or [(byte)'R', (byte)'I', (byte)'F', (byte)'F', _, _, _, _, (byte)'W', (byte)'E', (byte)'B', (byte)'P', ..];

    /// <summary>Borra las que ya no usa ningún álbum.</summary>
    public void Prune(IEnumerable<string> used)
    {
        try
        {
            if (!Directory.Exists(folder)) return;
            var keep = used.Select(p => Path.GetFileName(p)).ToHashSet(StringComparer.OrdinalIgnoreCase);
            foreach (var f in new DirectoryInfo(folder).EnumerateFiles()) if (!keep.Contains(f.Name) && DateTime.UtcNow - f.LastWriteTimeUtc > Fresh) f.Delete();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { Log.Warn(Area.Scan, "No se pudieron borrar las portadas que ya no se usan", e); }
    }
}
