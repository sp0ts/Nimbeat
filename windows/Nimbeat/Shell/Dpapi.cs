using System.ComponentModel;
using System.Runtime.InteropServices;
using Nimbeat.Settings;

namespace Nimbeat.Shell;

/// <summary>
/// El cifrado del propio Windows (DPAPI): la clave sale de la cuenta de la persona en este PC. Copiar el archivo a otro lado no sirve para
/// leerlo.
/// </summary>
internal sealed unsafe partial class Dpapi : IProtector
{
    private const int NoPrompts = 1;   // CRYPTPROTECT_UI_FORBIDDEN

    [StructLayout(LayoutKind.Sequential)]
    private struct Blob { public int Size; public byte* Data; }

    public byte[] Protect(byte[] plain) => Run(plain, protect: true);
    public byte[] Unprotect(byte[] secret) => Run(secret, protect: false);

    private static byte[] Run(byte[] data, bool protect)
    {
        fixed (byte* p = data)
        {
            var (from, to) = (new Blob { Size = data.Length, Data = p }, new Blob());
            if (!(protect ? CryptProtectData(&from, null, null, 0, 0, NoPrompts, &to) : CryptUnprotectData(&from, 0, null, 0, 0, NoPrompts, &to))) throw new Win32Exception();
            try { return new ReadOnlySpan<byte>(to.Data, to.Size).ToArray(); }
            finally { LocalFree(to.Data); }
        }
    }

    [LibraryImport("crypt32", SetLastError = true)] [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool CryptProtectData(Blob* data, char* description, Blob* entropy, nint reserved, nint prompt, int flags, Blob* result);
    [LibraryImport("crypt32", SetLastError = true)] [return: MarshalAs(UnmanagedType.Bool)]
    private static partial bool CryptUnprotectData(Blob* data, nint description, Blob* entropy, nint reserved, nint prompt, int flags, Blob* result);
    [LibraryImport("kernel32")] private static partial nint LocalFree(void* p);
}
