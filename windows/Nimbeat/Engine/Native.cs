using System.Runtime.InteropServices;

namespace Nimbeat.Engine;

/// <summary>Las funciones de nimbeat_engine.dll. Qué hace cada una: engine/src/main/cpp/capi/nimbeat.h.</summary>
internal static unsafe partial class Native
{
    private const string Dll = "nimbeat_engine";

    [StructLayout(LayoutKind.Sequential)]
    internal struct Source
    {
        public nint Context;
        public long Size;
        public delegate* unmanaged<nint, void*, long, long, long> Read;
        public delegate* unmanaged<nint, void> Close;
    }

    [LibraryImport(Dll)] internal static partial nint nb_create();
    [LibraryImport(Dll)] internal static partial void nb_destroy(nint engine);
    [LibraryImport(Dll)] internal static partial void nb_free(nint p);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_open_path(nint engine, string path, int track);
    [LibraryImport(Dll)] internal static partial nint nb_open_source(nint engine, in Source source, int track);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_next_path(nint engine, string path, int track, int ifDecoding);
    [LibraryImport(Dll)] internal static partial nint nb_next_source(nint engine, in Source source, int track, int ifDecoding);
    [LibraryImport(Dll)] internal static partial int nb_next_clear(nint engine, int ifDecoding);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_jump_path(nint engine, string path, int track);
    [LibraryImport(Dll)] internal static partial nint nb_jump_source(nint engine, in Source source, int track);
    [LibraryImport(Dll)] internal static partial nint nb_advance(nint engine);

    [LibraryImport(Dll)] internal static partial nint nb_devices();
    [LibraryImport(Dll)] internal static partial int nb_watch_devices(delegate* unmanaged<nint, int, byte*, void> happened, nint context);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_caps(string device, int mode);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_device_volume(string device);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial int nb_set_device_volume(string device, double db);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_start(nint engine, string device, int mode, int dsdPcm, int reduceBits, int processed);
    [LibraryImport(Dll)] internal static partial void nb_stop(nint engine);
    [LibraryImport(Dll)] internal static partial void nb_pause(nint engine, int paused);
    [LibraryImport(Dll)] internal static partial int nb_seek(nint engine, int track, double seconds);
    [LibraryImport(Dll)] internal static partial void nb_volume(nint engine, double gain);
    [LibraryImport(Dll)] internal static partial void nb_mute(nint engine, int muted);
    [LibraryImport(Dll)] internal static partial void nb_replay_gain(nint engine, int mode, double untaggedDb, int preventClip);
    [LibraryImport(Dll)] internal static partial void nb_dsp(nint engine, double* config, int count);
    [LibraryImport(Dll)] internal static partial nint nb_stats(nint engine);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_tags(string path);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_cover(string path, out int size);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial int nb_crash_file(string path);
}
