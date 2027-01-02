# Windows: motor y reproductor

[Volver al índice de Windows](windows.md)

**Qué hace:** reproducir. El motor en C++ es el mismo de Android ([Motor](motor.md)); aquí está lo que tiene solo Windows y cómo le habla la app.

## Reproductor

Las pantallas y las acciones hablan solo con `Playback`. Por dentro, hoy toca archivos de este PC con `FilePlayer`, como en la prueba técnica; el definitivo llega en el paso P3.

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **Lo que ven las pantallas:** qué suena, la cola y las órdenes | `Player/Playback.cs` | `Playback`, `PlayAsync`, `Jump`, `Mute`, `Origin` | 20-166, 58-82, 92-95, 122-129, 11-14 |
| Hacer como si sonara, con `--muestra` | `Player/Playback.cs` | `StartSampleAsync`, `SampleStats` | 146-153, 159-165 |
| Cola, reproducir, saltar y cambiar de salida | `Player/FilePlayer.cs` | `OpenAsync`, `PlayAsync`, `SetOutputAsync`, `Poll` | 71-79, 112-130, 159-166, 249-299 |
| Mediciones para GitHub | `Player/Measures.cs` | `Measures.Text`, `Memory` | 39-54, 60-65 |
| Ruta de señal | `Player/SignalPath.cs` | `SignalPath.Of` | 17-46 |
| Lo que informa el motor | `Player/EngineStats.cs` | `EngineStats`, `SongFormat`, `OutputStats` | 21-38, 7-18, 40-47 |
| Una canción que va llegando, y la red lenta simulada | `Player/SongSource.cs` | `SongSource`, `SlowSource` | 7-14, 21-90 |
| Hablar con el motor | `Engine/AudioEngine.cs` | `AudioEngine`, `Wrap`, `WatchCrashes` | 23-129, 102-108, 81 |
| Funciones de la DLL | `Engine/Native.cs` | `Native` | 6-42 |

## Motor en Windows

Ruta base: `engine/src/main/cpp/`.

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `capi/nimbeat.h` | `nb_source`, `nb_start` | 22-27, 49 |
| Cómo lo hace el motor | `capi/capi.cpp` | `nb_start`, `nb_stats` | 111-140, 160-173 |
| Leer una canción que va llegando | `capi/capi.cpp` | `AppSource` | 41-52 |
| Abrir un archivo por su ruta | `FileSource.cpp` | `HandleSource`, `pathSource` | 31-50, 82-91 |
| Lista de dispositivos | `WasapiOutput.cpp` | `wasapiDevicesJson` | 167-187 |
| Frecuencias que acepta un DAC | `WasapiOutput.cpp` | `wasapiCaps` | 189-225 |
| Formatos en exclusivo, por preferencia | `WasapiOutput.cpp` | `kUpTo24[]`, `kUpTo32[]` | 109, 110 |
| Abrir y alimentar el DAC | `WasapiOutput.cpp` | `WasapiOutput::start`, `WasapiOutput::run` | 227-250, 278-410 |
| Mensajes de error de WASAPI | `WasapiOutput.cpp` | `textOf`, `reasonOf` | 143-152, 132-141 |
| Salida sin sonido, para pruebas | `SilentOutput.cpp` | `SilentOutput::loop` | 12-22 |
| Anotar dónde se cayó algo nativo | `capi/Crash.cpp` | `crashed`, `nb_crash_file` | 68-96, 100-106 |
| Título, artista y portada de un archivo | `Tags.cpp` | `readTags` | 28-60 |

`Output.h`, `WasapiOutput.h`, `SilentOutput.h` y `Tags.h` tienen las declaraciones.

## Antes de tocar

- Todo lo que puede esperar (abrir, saltar, cambiar de salida) pasa por `FilePlayer.RunAsync`, de a una orden por vez. La interfaz solo lee `Stats`.
- Una función nueva de la DLL va en `capi/nimbeat.h`, `capi/capi.cpp`, `Engine/Native.cs` y `AudioEngine.cs`.
- Un archivo `.cpp` nuevo se agrega a `FILES` en `engine/windows.sh`. Si también lo usa Android, además en `engine/src/main/cpp/CMakeLists.txt`.
- La DLL exporta todas las funciones del motor (`--export-all-symbols`): es lo que permite decir en cuál se cayó.
- `nb_source.read` corre en el hilo que decodifica y puede esperar a la red. `nb_stop` espera a que termine: la app debe cancelar la descarga antes.
- **Cómo comprobarlo:** `engine/windows.sh prueba` y, en Windows o en Wine, `capi_tests.exe prueba --compartido --exclusivo`. GitHub lo hace con un dispositivo virtual; el Q11 solo se prueba en el PC del usuario.
