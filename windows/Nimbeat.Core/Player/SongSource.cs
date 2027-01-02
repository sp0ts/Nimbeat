namespace Nimbeat.Player;

/// <summary>
/// De dónde lee el motor una canción que no es un archivo completo. <see cref="Read"/> corre en el hilo que decodifica y
/// puede esperar a que lleguen los bytes; <see cref="Cancel"/> suelta esa espera: el reproductor lo llama antes de detener el motor o de cambiar de canción.
/// Una lectura que falla lanza su excepción: el motor la repite, y si sigue fallando la canción se corta y se avisa (D-289).
/// </summary>
public abstract class SongSource : IDisposable
{
    public abstract long Size { get; }
    /// <summary>Bytes leídos, 0 al final.</summary>
    public abstract int Read(Span<byte> dst, long offset);
    public abstract void Cancel();
    public abstract void Dispose();
}
