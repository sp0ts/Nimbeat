# Windows: motor

[Volver al índice de Windows](windows.md)

**Qué hace:** el motor en C++ es el mismo de Android ([Motor](motor.md)); aquí está lo que tiene solo Windows y cómo le habla la app. Quién lo usa: [Reproductor](windows-reproductor.md).

## Puente con C#

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Hablar con el motor | `Engine/AudioEngine.cs` | `AudioEngine`, `Wrap`, `OnDevice`, `WatchCrashes` | 12-129, 92-98, 124-128, 71 |
| Funciones de la DLL | `Engine/Native.cs` | `Native` | 6-52 |
| Lo que responde, ya leído | `Player/EngineReport.cs` | `EngineStats`, `StartAnswer`, `OpenAnswer`, `DeviceVolume` | 71-109, 173-187, 157-162, 191-195 |

## Motor en Windows

Ruta base: `engine/src/main/cpp/`.

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `capi/nimbeat.h` | `nb_source`, `nb_start`, `nb_dsp`, `nb_watch_devices` | 22-27, 64, 73, 50 |
| Cómo lo hace el motor | `capi/capi.cpp` | `nb_start`, `nb_stats` | 184-210, 249-258 |
| Leer una canción que va llegando | `capi/capi.cpp` | `AppSource` | 43-54 |
| Abrir un archivo por su ruta | `FileSource.cpp` | `HandleSource`, `pathSource` | 31-50, 82-91 |
| Lista de dispositivos: nombre, tipo y modelo USB | `WasapiOutput.cpp` | `wasapiDevicesJson`, `about`, `usbIds` | 252-278, 118-140, 104-116 |
| Avisos de Windows: uno que aparece, se va o pasa a ser el predeterminado | `WasapiOutput.cpp` | `Watcher`, `wasapiWatch` | 386-430, 434-437 |
| Qué frecuencias y bits acepta un DAC, juntos (D-292) | `WasapiOutput.cpp` | `ask`, `wasapiCaps` | 293-319, 323-330 |
| → lo que se le dice al motor, y el rechazo | `capi/capi.cpp` | `capsOf`, `prepared` | 94-104, 107-115 |
| Formatos en exclusivo, del más angosto al más ancho | `WasapiOutput.cpp` | `kLayouts[]` | 161 |
| Volumen del dispositivo | `WasapiOutput.cpp` | `wasapiVolumeJson`, `wasapiSetVolume` | 344-364, 366-377 |
| Abrir y alimentar el DAC | `WasapiOutput.cpp` | `WasapiOutput::start`, `WasapiOutput::run` | 474-487, 522-666 |
| No esperar para siempre a un DAC colgado | `WasapiOutput.cpp` | `within`, `WasapiOutput::stop`, `WasapiOutput::abandon` | 219-235, 489-495, 498-502 |
| Mensajes de error de WASAPI | `WasapiOutput.cpp` | `textOf`, `reasonOf` | 205-214, 185-197 |
| Salida sin sonido, para pruebas | `SilentOutput.cpp` | `SilentOutput::loop` | 12-22 |
| Anotar dónde se cayó algo nativo | `capi/Crash.cpp` | `crashed`, `nb_crash_file` | 68-96, 100-106 |
| Título, artista y portada de un archivo | `Tags.cpp` | `readTags` | 28-60 |

`Output.h`, `WasapiOutput.h`, `SilentOutput.h` y `Tags.h` tienen las declaraciones.

## Antes de tocar

- Una función nueva de la DLL va en `capi/nimbeat.h`, `capi/capi.cpp`, `Engine/Native.cs` y `AudioEngine.cs`; si la usa el reproductor, también en `IPlayerEngine`, en `SampleEngine.cs` y en el motor de mentira de las pruebas (`PlayerRig.cs`).
- Un archivo `.cpp` nuevo se agrega a `FILES` en `engine/windows.sh`. Si también lo usa Android, además en `engine/src/main/cpp/CMakeLists.txt`.
- La DLL exporta todas las funciones del motor (`--export-all-symbols`): es lo que permite decir en cuál se cayó.
- `nb_source.read` corre en el hilo que decodifica y puede esperar a la red. `nb_stop` espera a que termine: la app debe cancelar la descarga antes.
- Ningún hilo de la salida puede usar el motor sin `Line::use`: si el driver no lo suelta, ese hilo se abandona y el motor sigue con otra salida o se destruye.
- Los avisos de Windows llegan desde un hilo suyo: ahí no se llama a COM ni se espera. C# solo anota que algo cambió y vuelve a leer la lista.
- COM sigue encendido mientras vive la app, y el que avisa de los dispositivos no se destruye: no los «arregles».
- El formato lo elige el motor (`wireFor`); la salida abre ese o uno más ancho, nunca uno con menos bits.
- **Cómo comprobarlo:** `engine/windows.sh prueba` y, en Windows o en Wine, `capi_tests.exe prueba --compartido --exclusivo`. GitHub lo hace con un dispositivo virtual; el Q11 solo se prueba en el PC del usuario. Wine no tiene exclusivo.
