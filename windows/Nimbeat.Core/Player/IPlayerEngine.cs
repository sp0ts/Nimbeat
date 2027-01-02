namespace Nimbeat.Player;

/// <summary>Una canción lista para el motor: un archivo de este PC, o algo que va llegando.</summary>
public sealed record SongMedia(string? Path, SongSource? Source = null)
{
    public static SongMedia Arriving(SongSource source) => new(null, source);
}

/// <summary>
/// Lo que el reproductor le pide al motor de sonido. La app usa el de C++ (<c>AudioEngine</c>); las pruebas, uno de mentira, y <c>--muestra</c>, otro que hace como si sonara.
/// El número de pista es <see cref="Song.Key"/>.
/// <para>Abrir, cambiar, saltar, empezar y detener pueden esperar al disco, a la red o al DAC: nunca se llaman desde el hilo de la interfaz. <see cref="Pause"/>,
/// <see cref="Volume"/>, <see cref="Mute"/>, <see cref="Dsp"/> y <see cref="ReplayGain"/> valen en el acto y se llaman desde cualquiera.</para>
/// </summary>
public interface IPlayerEngine
{
    /// <summary>La canción actual. Cierra la salida.</summary>
    OpenAnswer Open(SongMedia song, int track);
    /// <summary>La que sigue. Solo si el decodificador está en <paramref name="ifDecoding"/>; −1, en cualquier caso.</summary>
    OpenAnswer Next(SongMedia song, int track, int ifDecoding = -1);
    /// <summary>Quita la que sigue. False si ya la había tomado.</summary>
    bool ClearNext(int ifDecoding = -1);
    /// <summary>Cambia de canción sin cerrar la salida, si cabe en su formato (<see cref="OpenAnswer.Gapless"/>).</summary>
    OpenAnswer Jump(SongMedia song, int track);
    /// <summary>La que sigue pasa a ser la actual, tras terminar en un cambio de formato.</summary>
    OpenAnswer Advance();
    StartAnswer Start(StartRequest request);
    void Stop();
    bool Seek(int track, double seconds);
    EngineStats Stats();

    void Pause(bool on);
    void Volume(double gain);
    void Mute(bool on);
    void Dsp(double[] config);
    void ReplayGain(int mode, double untaggedDb, bool preventClipping);

    IReadOnlyList<OutputDevice> Devices();
    /// <summary>Lo que acepta un dispositivo en ese modo, aunque no suene nada. Vacío si no se pudo preguntar.</summary>
    DeviceCaps Caps(string deviceId, OutputMode mode);
    DeviceVolume? DeviceVolume(string deviceId);
    bool SetDeviceVolume(string deviceId, double db);
    /// <summary>Apareció, se fue o cambió el predeterminado. Llega desde un hilo cualquiera.</summary>
    event Action? DevicesChanged;
}

/// <summary>Dónde corre lo que puede esperar. Las pruebas lo hacen en el acto, o lo dejan esperando.</summary>
public interface IBackground { Task<T> Run<T>(Func<T> work); }

public sealed class ThreadPoolBackground : IBackground { public Task<T> Run<T>(Func<T> work) => Task.Run(work); }
