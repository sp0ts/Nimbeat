namespace Nimbeat.Lab.Engine;

/// <summary>
/// De dónde lee el motor una canción que no es un archivo completo. <see cref="Read"/> corre en el hilo que decodifica y
/// puede esperar a que lleguen los bytes; <see cref="Cancel"/> suelta esa espera.
/// </summary>
internal abstract class SongSource : IDisposable
{
    public abstract long Size { get; }
    /// <summary>Bytes leídos, 0 al final.</summary>
    public abstract int Read(Span<byte> dst, long offset);
    public abstract void Cancel();
    public abstract void Dispose();
}

/// <summary>
/// Un archivo del disco que «llega» a una velocidad fija, para probar el streaming sin cuentas ni servidores. Baja en
/// bloques desde donde se está leyendo; si se lee lejos de ahí (un salto), sigue desde el punto nuevo y al terminar
/// completa lo que faltaba. Es la misma idea que RemoteStream en Android (D-47).
/// </summary>
internal sealed class SlowSource : SongSource
{
    private const int Chunk = 64 * 1024;
    private readonly Microsoft.Win32.SafeHandles.SafeFileHandle file;
    private readonly bool[] arrived;
    private readonly object gate = new();
    private int cursor;
    private int count;
    private bool cancelled;

    public SlowSource(string path, int kilobytesPerSecond)
    {
        file = File.OpenHandle(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
        Size = RandomAccess.GetLength(file);
        arrived = new bool[(Size + Chunk - 1) / Chunk];
        var wait = TimeSpan.FromSeconds(Chunk / 1024.0 / Math.Max(1, kilobytesPerSecond));
        new Thread(() => Download(wait)) { IsBackground = true, Name = "nimbeat-red-lenta" }.Start();
    }

    public override long Size { get; }

    /// <summary>Parte de la canción que ya llegó, de 0 a 1.</summary>
    public double Progress { get { lock (gate) return arrived.Length == 0 ? 1 : (double)count / arrived.Length; } }

    public override int Read(Span<byte> dst, long offset)
    {
        if (offset >= Size) return 0;
        var index = (int)(offset / Chunk);
        var n = (int)Math.Min(dst.Length, Math.Min(Size, (index + 1L) * Chunk) - offset);   // hasta el final del bloque
        lock (gate)
        {
            if (!arrived[index] && (index < cursor || index > cursor + 8)) cursor = index;   // un salto: seguir desde aquí
            while (!arrived[index])
            {
                if (cancelled) throw new OperationCanceledException();
                Monitor.Wait(gate);
            }
        }
        return RandomAccess.Read(file, dst[..n], offset);
    }

    private void Download(TimeSpan wait)
    {
        while (true)
        {
            Thread.Sleep(wait);
            lock (gate)
            {
                if (cancelled || count == arrived.Length) return;
                var i = Array.IndexOf(arrived, false, cursor);
                if (i < 0) i = Array.IndexOf(arrived, false);
                arrived[i] = true;
                count++;
                cursor = Math.Min(i + 1, arrived.Length - 1);
                Monitor.PulseAll(gate);
            }
        }
    }

    public override void Cancel()
    {
        lock (gate) { cancelled = true; Monitor.PulseAll(gate); }
    }

    public override void Dispose()
    {
        Cancel();
        file.Dispose();
    }
}
