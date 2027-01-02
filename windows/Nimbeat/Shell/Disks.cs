using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;
using Nimbeat.Diagnostics;
using Nimbeat.Library;

namespace Nimbeat.Shell;

/// <summary>Cómo es el disco donde está una carpeta: si es rápido para saltar de un archivo a otro, y si se puede desconectar. Se le pregunta al disco, sin permisos de administrador.</summary>
internal static unsafe partial class Disks
{
    private const uint QueryProperty = 0x2D1400;   // IOCTL_STORAGE_QUERY_PROPERTY
    private const int Device = 0, SeekPenalty = 7, Usb = 7;

    public static DiskKind Of(string folder)
    {
        try
        {
            var root = new char[1024];
            if (!GetVolumePathName(folder, root, root.Length)) return new(false, false);
            var mount = Text(root);
            var type = new DriveInfo(mount.StartsWith(@"\\", StringComparison.Ordinal) ? "C" : mount).DriveType;
            if (mount.StartsWith(@"\\", StringComparison.Ordinal) || type == DriveType.Network) return new(false, false);   // otra máquina: nada de esto se sabe
            if (type == DriveType.Removable) return new(false, Portable: true);
            var name = new char[64];
            if (!GetVolumeNameForVolumeMountPoint(mount, name, name.Length)) return new(false, false);
            using var disk = CreateFile(Text(name).TrimEnd('\\'), 0, 3, 0, 3, 0, 0);
            if (disk.IsInvalid) return new(false, false);
            var (fast, portable) = (false, false);
            var bytes = stackalloc byte[1024];
            var ask = new Query { Property = SeekPenalty };
            if (DeviceIoControl(disk, QueryProperty, &ask, sizeof(Query), bytes, 1024, out var got, 0) && got >= 9) fast = bytes[8] == 0;
            ask.Property = Device;
            if (DeviceIoControl(disk, QueryProperty, &ask, sizeof(Query), bytes, 1024, out got, 0) && got >= 32) portable = *(int*)(bytes + 28) == Usb;
            return new(fast, portable);
        }
        catch (Exception e) when (e is IOException or ArgumentException or UnauthorizedAccessException) { Log.Warn(Area.Source, "No se pudo saber cómo es un disco", e); return new(false, false); }
    }

    private static string Text(char[] buffer) => new(buffer, 0, Math.Max(0, Array.IndexOf(buffer, '\0')));

    [StructLayout(LayoutKind.Sequential)] private struct Query { public int Property, Type, More; }

    [LibraryImport("kernel32", EntryPoint = "GetVolumePathNameW", StringMarshalling = StringMarshalling.Utf16)] [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool GetVolumePathName(string path, [Out] char[] root, int length);
    [LibraryImport("kernel32", EntryPoint = "GetVolumeNameForVolumeMountPointW", StringMarshalling = StringMarshalling.Utf16)] [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool GetVolumeNameForVolumeMountPoint(string mount, [Out] char[] name, int length);
    [LibraryImport("kernel32", EntryPoint = "CreateFileW", StringMarshalling = StringMarshalling.Utf16)]
    private static partial SafeFileHandle CreateFile(string name, uint access, uint share, nint security, uint how, uint flags, nint template);
    [LibraryImport("kernel32")] [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool DeviceIoControl(SafeFileHandle device, uint code, void* input, int inputSize, void* output, int outputSize, out int returned, nint overlapped);
}
