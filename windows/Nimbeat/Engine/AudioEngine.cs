using System.Runtime.InteropServices;
using System.Text.Json;
using Nimbeat.Diagnostics;
using Nimbeat.Player;

namespace Nimbeat.Engine;

internal enum OutputMode { Exclusive = 0, Shared = 1, Silent = 2 }

internal sealed record Device(string Id, string Name, bool IsDefault);

/// <summary>El motor no pudo hacer lo pedido. El texto ya viene listo para mostrar.</summary>
internal sealed class EngineException(string message, string reason) : Exception(message)
{
    /// <summary>"busy", "forbidden", "format", "gone" o "error" (ver WasapiOutput.h).</summary>
    public string Reason { get; } = reason;
}

/// <summary>
/// El motor de audio en C++. Abrir, preparar y saltar pueden esperar al disco o a la red: no se llaman desde el hilo de la
/// interfaz. <see cref="Stats"/>, <see cref="Pause"/> y <see cref="Volume"/> sí se pueden, porque no esperan.
/// </summary>
internal sealed unsafe class AudioEngine : IDisposable
{
    private nint handle = Native.nb_create();

    public SongFormat Open(string path, int track) => SongFormat.From(Take(Native.nb_open_path(handle, path, track)));

    public SongFormat Open(SongSource source, int track)
    {
        var s = Wrap(source);
        return SongFormat.From(Take(Native.nb_open_source(handle, in s, track)));
    }

    public SongFormat Next(string path, int track) => SongFormat.From(Take(Native.nb_next_path(handle, path, track, -1)));

    public SongFormat Next(SongSource source, int track)
    {
        var s = Wrap(source);
        return SongFormat.From(Take(Native.nb_next_source(handle, in s, track, -1)));
    }

    public void ClearNext() => Native.nb_next_clear(handle, -1);
    public void Advance() => Take(Native.nb_advance(handle));
    /// <summary>Empieza a sonar. Devuelve cómo quedó abierta la salida y las frecuencias que acepta el dispositivo en ese modo.</summary>
    public (OutputStats Output, int[] Rates) Start(string deviceId, OutputMode mode, bool dsdToPcm)
    {
        var j = Take(Native.nb_start(handle, deviceId, (int)mode, dsdToPcm ? 1 : 0, 0, 1));
        return (OutputStats.From(j.GetProperty("output")), [.. j.GetProperty("rates").EnumerateArray().Select(r => r.GetInt32())]);
    }
    public void Stop() => Native.nb_stop(handle);
    public void Pause(bool paused) => Native.nb_pause(handle, paused ? 1 : 0);
    public bool Seek(int track, double seconds) => Native.nb_seek(handle, track, seconds) != 0;
    public void Volume(double gain) => Native.nb_volume(handle, gain);
    public EngineStats Stats() => EngineStats.From(Take(Native.nb_stats(handle)));

    public static List<Device> Devices()
    {
        var list = new List<Device>();
        foreach (var d in Take(Native.nb_devices()).GetProperty("devices").EnumerateArray())
            list.Add(new Device(d.Text("id"), d.Text("name"), d.Flag("default")));
        return list;
    }

    /// <summary>Título, artista y álbum de un archivo; vacíos si no los tiene.</summary>
    public static (string Title, string Artist, string Album) Tags(string path)
    {
        var t = Take(Native.nb_tags(path));
        return (t.Text("title"), t.Text("artist"), t.Text("album"));
    }

    public static byte[]? Cover(string path)
    {
        var p = Native.nb_cover(path, out var size);
        if (p == 0) return null;
        try { return new ReadOnlySpan<byte>((void*)p, size).ToArray(); }
        finally { Native.nb_free(p); }
    }

    /// <summary>Que una caída nativa quede anotada en ese archivo (ver capi/Crash.cpp). Una vez, al abrir la app.</summary>
    public static bool WatchCrashes(string file) => Native.nb_crash_file(file) != 0;

    public void Dispose()
    {
        if (handle != 0) Native.nb_destroy(handle);
        handle = 0;
    }

    private static JsonElement Take(nint p)
    {
        if (p == 0) throw new EngineException("El motor no respondió.", "error");
        string text;
        try { text = Marshal.PtrToStringUTF8(p)!; }
        finally { Native.nb_free(p); }
        using var doc = JsonDocument.Parse(text);
        var root = doc.RootElement.Clone();
        if (root.TryGetProperty("error", out var error)) throw new EngineException(error.GetString() ?? "", root.Text("reason"));
        return root;
    }

    // El motor guarda la canción mientras la necesita y la suelta con Close.
    private static Native.Source Wrap(SongSource source) => new()
    {
        Context = GCHandle.ToIntPtr(GCHandle.Alloc(source)),
        Size = source.Size,
        Read = &Read,
        Close = &Close,
    };

    [UnmanagedCallersOnly]
    private static long Read(nint context, void* dst, long count, long offset)
    {
        try
        {
            var source = (SongSource)GCHandle.FromIntPtr(context).Target!;
            return source.Read(new Span<byte>(dst, (int)Math.Min(count, int.MaxValue)), offset);
        }
        catch (OperationCanceledException) { return -1; }   // se cambió de canción: nadie la espera
        catch (Exception e) { Log.Error(Area.Source, "No se pudo leer la canción que suena", e); return -1; }   // no puede cruzar al motor: para él es un error de lectura
    }

    [UnmanagedCallersOnly]
    private static void Close(nint context)
    {
        var h = GCHandle.FromIntPtr(context);
        ((SongSource)h.Target!).Dispose();
        h.Free();
    }
}
