namespace Nimbeat;

/// <summary>Dónde guarda Nimbeat cada cosa. Por defecto, en %LOCALAPPDATA%\Nimbeat; con <c>--datos</c>, en otra carpeta.</summary>
public sealed class AppPaths(string root)
{
    public string Root { get; } = Path.GetFullPath(root);

    public static AppPaths Default => new(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Nimbeat"));

    public string Settings => Path.Combine(Root, "ajustes.json");
    public string Credentials => Path.Combine(Root, "credenciales.json");
    public string Database => Path.Combine(Root, "library.db");
    public string Logs => Path.Combine(Root, "registros");
    /// <summary>La caída que anotó el motor, sin C#.</summary>
    public string NativeCrash => Path.Combine(Root, "caida-motor.txt");
    /// <summary>Existe mientras la app está abierta.</summary>
    public string Session => Path.Combine(Root, "sesion.txt");
    /// <summary>Portadas de los álbumes e imágenes de los artistas.</summary>
    public string Art => Path.Combine(Root, "portadas");
    /// <summary>Las mismas, achicadas a los tamaños en que se ven. Se pueden borrar: se vuelven a hacer.</summary>
    public string SmallArt => Path.Combine(Root, "miniaturas");
    public string Artists => Path.Combine(Root, "artistas");
    /// <summary>La caché de lo que se escucha de la nube.</summary>
    public string Stream => Path.Combine(Root, "cache");
    /// <summary>Listas que se bajan de internet y se pueden volver a bajar: el índice de AutoEQ.</summary>
    public string Lists => Path.Combine(Root, "listas");
    public string Downloads => Path.Combine(Root, "descargas");
}
