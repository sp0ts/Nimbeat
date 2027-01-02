using System.Text;
using System.Text.Json;
using Nimbeat.Diagnostics;

namespace Nimbeat.Settings;

/// <summary>Dónde se guardan las contraseñas y los tokens de las cuentas (D-84): solo aquí, nunca en los ajustes ni en la base.</summary>
public interface ICredentials
{
    string? Get(string name);
    void Put(string name, string value);
    void Remove(string name);
}

/// <summary>Cifra con una clave que no sale del PC. En Windows es DPAPI (<c>Shell/Dpapi.cs</c>).</summary>
public interface IProtector
{
    byte[] Protect(byte[] plain);
    /// <summary>Lanza si lo cifró otra cuenta de Windows u otro PC.</summary>
    byte[] Unprotect(byte[] secret);
}

/// <summary>
/// Las credenciales en un archivo, cada valor cifrado por separado. Si no se puede descifrar (se copió la carpeta a otro PC), es como si
/// no estuviera y la cuenta pide conectarse otra vez, igual que en Android.
/// </summary>
public sealed class FileCredentials(string path, IProtector protector) : ICredentials
{
    private readonly Lock gate = new();
    private Dictionary<string, string>? values;

    public string? Get(string name)
    {
        lock (gate)
        {
            if (!Load().TryGetValue(name, out var stored)) return null;
            try { return Encoding.UTF8.GetString(protector.Unprotect(Convert.FromBase64String(stored))); }
            catch (Exception e) { Log.Error(Area.App, $"No se pudo descifrar la credencial {Kind(name)}: hay que conectar la cuenta otra vez", e); return null; }
        }
    }

    public void Put(string name, string value)
    {
        lock (gate)
        {
            Load()[name] = Convert.ToBase64String(protector.Protect(Encoding.UTF8.GetBytes(value)));
            Save();
        }
    }

    public void Remove(string name) { lock (gate) if (Load().Remove(name)) Save(); }

    // «tidal.refresh.ana@correo.cl»: lo primero dice de qué es; el resto puede ser la cuenta.
    private static string Kind(string name) => name.Split('.', ':')[0];

    private Dictionary<string, string> Load()
    {
        if (values != null) return values;
        values = new(StringComparer.Ordinal);
        if (!File.Exists(path)) return values;
        try
        {
            using var doc = JsonDocument.Parse(File.ReadAllBytes(path));
            foreach (var p in doc.RootElement.EnumerateObject()) if (p.Value.ValueKind == JsonValueKind.String) values[p.Name] = p.Value.GetString()!;
        }
        catch (Exception e) when (e is JsonException or InvalidOperationException) { Log.Error(Area.App, "El archivo de credenciales está dañado: hay que conectar las cuentas otra vez", e); }
        return values;
    }

    private void Save()
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        var half = path + ".parcial";
        using (var f = new FileStream(half, FileMode.Create, FileAccess.Write))
        {
            using (var w = new Utf8JsonWriter(f)) { w.WriteStartObject(); foreach (var (k, v) in values!) w.WriteString(k, v); w.WriteEndObject(); }
            f.Flush(flushToDisk: true);
        }
        File.Move(half, path, overwrite: true);
    }
}

/// <summary>En memoria: para las pruebas.</summary>
public sealed class MemoryCredentials : ICredentials
{
    private readonly System.Collections.Concurrent.ConcurrentDictionary<string, string> map = new();
    public string? Get(string name) => map.GetValueOrDefault(name);
    public void Put(string name, string value) => map[name] = value;
    public void Remove(string name) => map.TryRemove(name, out _);
}
