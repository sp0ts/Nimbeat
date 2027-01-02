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
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_next_path(nint engine, string path, int track);
    [LibraryImport(Dll)] internal static partial nint nb_next_source(nint engine, in Source source, int track);
    [LibraryImport(Dll)] internal static partial void nb_next_clear(nint engine);
    [LibraryImport(Dll)] internal static partial nint nb_advance(nint engine);

    [LibraryImport(Dll)] internal static partial nint nb_devices();
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_start(nint engine, string device, int mode, int dsdPcm);
    [LibraryImport(Dll)] internal static partial void nb_stop(nint engine);
    [LibraryImport(Dll)] internal static partial void nb_pause(nint engine, int paused);
    [LibraryImport(Dll)] internal static partial int nb_seek(nint engine, int track, double seconds);
    [LibraryImport(Dll)] internal static partial void nb_volume(nint engine, double gain);
    [LibraryImport(Dll)] internal static partial nint nb_stats(nint engine);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_tags(string path);
    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial nint nb_cover(string path, out int size);

    [LibraryImport(Dll, StringMarshalling = StringMarshalling.Utf8)] internal static partial int nb_crash_file(string path);
}
