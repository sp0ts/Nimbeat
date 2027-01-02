namespace Nimbeat.Tests;

/// <summary>Una carpeta propia de cada prueba, que se borra al terminar.</summary>
public sealed class Temp : IDisposable
{
    public string Root { get; } = Directory.CreateTempSubdirectory("nimbeat-").FullName;
    public string this[string name] => Path.Combine(Root, name);
    public void Dispose() => Directory.Delete(Root, recursive: true);
}
