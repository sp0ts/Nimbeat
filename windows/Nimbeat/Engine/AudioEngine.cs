using System.Runtime.InteropServices;
using System.Text.Json;
using Nimbeat.Diagnostics;
using Nimbeat.Player;

namespace Nimbeat.Engine;

/// <summary>
/// El motor de audio en C++ (nimbeat_engine.dll), para el reproductor. Se carga la primera vez que hace falta: en el arranque seguro, nunca. Qué puede esperar y qué no, en
/// <see cref="IPlayerEngine"/>.
/// </summary>
internal sealed unsafe class AudioEngine : IPlayerEngine, IDisposable
{
    private static event Action? Moved;   // el aviso de Windows llega a una función sin objeto
    private static int watching;
    private readonly Lazy<nint> handle = new(Native.nb_create);

    public AudioEngine() => Moved += Tell;
    public event Action? DevicesChanged;
    private void Tell() => DevicesChanged?.Invoke();

    public OpenAnswer Open(SongMedia song, int track) => Given(song, s => Native.nb_open_path(handle.Value, s, track), s => Native.nb_open_source(handle.Value, in s, track));
    public OpenAnswer Next(SongMedia song, int track, int ifDecoding) => Given(song, s => Native.nb_next_path(handle.Value, s, track, ifDecoding), s => Native.nb_next_source(handle.Value, in s, track, ifDecoding));
    public OpenAnswer Jump(SongMedia song, int track) => Given(song, s => Native.nb_jump_path(handle.Value, s, track), s => Native.nb_jump_source(handle.Value, in s, track));
    public bool ClearNext(int ifDecoding) => Native.nb_next_clear(handle.Value, ifDecoding) != 0;
    public OpenAnswer Advance() => OpenAnswer.From(Take(Native.nb_advance(handle.Value)));

    private static OpenAnswer Given(SongMedia song, Func<string, nint> file, Func<Native.Source, nint> arriving) =>
        OpenAnswer.From(Take(song.Source is { } source ? arriving(Wrap(source)) : file(song.Path!)));

    public StartAnswer Start(StartRequest r) => StartAnswer.From(Take(Native.nb_start(handle.Value, r.DeviceId, (int)r.Mode, r.DsdToPcm ? 1 : 0, r.ReduceBits ? 1 : 0, r.Processed ? 1 : 0)));
    public void Stop() => Native.nb_stop(handle.Value);
    public bool Seek(int track, double seconds) => Native.nb_seek(handle.Value, track, seconds) != 0;
    public EngineStats Stats() => EngineStats.From(Take(Native.nb_stats(handle.Value)));

    public void Pause(bool on) => Native.nb_pause(handle.Value, on ? 1 : 0);
    public void Volume(double gain) => Native.nb_volume(handle.Value, gain);
    public void Mute(bool on) => Native.nb_mute(handle.Value, on ? 1 : 0);
    public void Dsp(double[] config) { fixed (double* p = config) Native.nb_dsp(handle.Value, p, config.Length); }
    public void ReplayGain(int mode, double untaggedDb, bool preventClipping) => Native.nb_replay_gain(handle.Value, mode, untaggedDb, preventClipping ? 1 : 0);

    public IReadOnlyList<OutputDevice> Devices()
    {
        if (Interlocked.Exchange(ref watching, 1) == 0 && Native.nb_watch_devices(&OnDevice, 0) == 0) Log.Warn(Area.Output, "Windows no avisará si se conecta o se va una salida");
        var all = Take(Native.nb_devices());
        if (all.Text("error") is { Length: > 0 } error) Log.Warn(Area.Output, error);
        return Outputs.Of([.. all.GetProperty("devices").EnumerateArray().Select(d => new RawOutput(d.Text("id"), d.Text("name"), d.Flag("default"), d.Text("bus"), d.Text("form"), (int)d.Number("vid"), (int)d.Number("pid")))]);
    }
    public DeviceCaps Caps(string id, OutputMode mode) => DeviceCaps.From(Take(Native.nb_caps(id, (int)mode)));
    public DeviceVolume? DeviceVolume(string id) => Player.DeviceVolume.From(Take(Native.nb_device_volume(id)));
    public bool SetDeviceVolume(string id, double db) => Native.nb_set_device_volume(id, db) != 0;

    // ------------------------------------------------------------- sin una canción sonando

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
        Moved -= Tell;
        if (handle.IsValueCreated) Native.nb_destroy(handle.Value);
    }

    // ------------------------------------------------------------- el puente

    private static JsonElement Take(nint p)
    {
        if (p == 0) throw new InvalidOperationException("El motor no respondió.");
        string text;
        try { text = Marshal.PtrToStringUTF8(p)!; }
        finally { Native.nb_free(p); }
        using var doc = JsonDocument.Parse(text);
        return doc.RootElement.Clone();
    }

    // El motor guarda la canción mientras la necesita y la suelta con Close.
    private static Native.Source Wrap(SongSource source) => new()
    {
        Context = GCHandle.ToIntPtr(GCHandle.Alloc(source)),
        Size = source.Size,
        Read = &Read,
        Close = &Close,
    };

    // Una excepción no puede cruzar al motor: para él, es un error de lectura o un aviso que no se atendió.

    [UnmanagedCallersOnly]
    private static long Read(nint context, void* dst, long count, long offset)
    {
        try
        {
            var source = (SongSource)GCHandle.FromIntPtr(context).Target!;
            return source.Read(new Span<byte>(dst, (int)Math.Min(count, int.MaxValue)), offset);
        }
        catch (OperationCanceledException) { return -1; }   // se cambió de canción: nadie la espera
        catch (Exception e) { Log.Error(Area.Source, "No se pudo leer la canción que suena", e); return -1; }
    }

    [UnmanagedCallersOnly]
    private static void Close(nint context)
    {
        var h = GCHandle.FromIntPtr(context);
        try { ((SongSource)h.Target!).Dispose(); }
        catch (Exception e) { Log.Error(Area.Source, "No se pudo cerrar una canción", e); }
        h.Free();
    }

    [UnmanagedCallersOnly]
    private static void OnDevice(nint context, int what, byte* id)
    {
        try { Moved?.Invoke(); }
        catch (Exception e) { Log.Error(Area.Output, "No se atendió un aviso de dispositivos", e); }
    }
}
