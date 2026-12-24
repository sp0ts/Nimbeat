# Windows

**Qué hace:** la app de Windows, en C# con WinUI 3 compilada a nativo (D-281). Hoy es **Nimbeat Lab**, la prueba técnica W0: [plan y metas](../windows/PLAN-W0.md).

Rutas base: `windows/` (la app) y `engine/src/main/cpp/` (el motor, compartido con Android: [Motor](motor.md)).

## App

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque y opciones de la línea de comandos | `Nimbeat.Lab/Program.cs` | `App`, `Options` | 77-111, 47-74 |
| Ventana, tema, menú, atajos, abrir y arrastrar archivos | `MainWindow.cs` | `MainWindow`, `UseTheme`, `Menu`, `PickAsync` | 17-216, 89-97, 129-147, 149-161 |
| Pantalla Reproduciendo | `PlayingPage.cs` | `PlayingPage`, `BuildControls`, `Refresh` | 14-355, 99-145, 280-298 |
| Panel izquierdo: portada, cola o ruta | `PlayingPage.cs` | `CoverView`, `QueueView`, `PathView`, `EmptyView` | 214-225, 239-251, 253-276, 227-237 |
| Panel de sonido y prueba | `SoundPanel.cs` | `SoundPanel`, `LoadAsync`, `Apply` | 11-122, 66-81, 83-88 |
| Lista de 10.000 y medición del desplazamiento | `ListPage.cs` | `LoadAsync`, `MeasureAsync` | 56, 88-114 |
| Lista virtualizada | `SongRows.cs` | `SongRows`, `NewRow` | 14-105, 41-53 |
| Colores de Ambient y los que salen de la portada | `Ambient.cs` | `Ambient.Use`, `CoverColors`, `Hsl` | 46-61, 97-175, 178-213 |
| Botones, vidrio, barras, sombra y fondo de color | `Ui/Controls.cs` | `Glass`, `Floating`, `Bar`, `Shadow`, `MeshBackground` | 24-32, 88-105, 108-125, 128-148, 170-202 |
| Portadas | `Covers.cs` | `LoadAsync`, `Sample`, `GenerateAsync` | 15-34, 37-48, 52-87 |
| Íconos | `Ui/Icons.cs` | `Icons` | 9-49 |
| Cola, reproducir, saltar y cambiar de salida | `LabPlayer.cs` | `OpenAsync`, `PlayAsync`, `SetOutputAsync`, `Poll` | 63-70, 93-111, 140-146, 221-269 |
| Ruta de señal | `SignalPath.cs` | `SignalPath.Of` | 16-41 |
| Mediciones e informe | `Report.cs` | `Report.Text`, `Memory` | 35-54, 60-65 |
| Hablar con el motor | `AudioEngine.cs` | `AudioEngine`, `Wrap` | 21-120, 94-100 |
| Funciones de la DLL | `Engine/Native.cs` | `Native` | 6-40 |
| Datos que informa el motor | `EngineStats.cs` | `EngineStats`, `SongFormat` | 20-34, 6-17 |
| Red lenta simulada | `SongSource.cs` | `SlowSource` | 21-90 |
| Versión, paquetes y archivos incluidos | `Nimbeat.Lab.csproj` | `<Version>`, `PackageReference` | 7, 37 |

## Motor en Windows

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `capi/nimbeat.h` | `nb_source`, `nb_start` | 22-27, 49 |
| Cómo lo hace el motor | `capi/capi.cpp` | `nb_start`, `nb_stats` | 105-134, 151-164 |
| Leer una canción que va llegando | `capi/capi.cpp` | `AppSource` | 40-48 |
| Abrir un archivo por su ruta | `FileSource.cpp` | `HandleSource`, `pathSource` | 17-36, 64-73 |
| Lista de dispositivos | `WasapiOutput.cpp` | `wasapiDevicesJson` | 162-182 |
| Frecuencias que acepta un DAC | `WasapiOutput.cpp` | `wasapiCaps` | 184-220 |
| Formatos en exclusivo, por preferencia | `WasapiOutput.cpp` | `kUpTo24[]`, `kUpTo32[]` | 104, 105 |
| Abrir y alimentar el DAC | `WasapiOutput.cpp` | `WasapiOutput::start`, `WasapiOutput::run` | 222-245, 273-405 |
| Mensajes de error de WASAPI | `WasapiOutput.cpp` | `textOf`, `reasonOf` | 138-147, 127-136 |
| Salida sin sonido, para pruebas | `SilentOutput.cpp` | `SilentOutput::loop` | 12-22 |
| Título, artista y portada de un archivo | `Tags.cpp` | `readTags` | 28-60 |

`Output.h`, `WasapiOutput.h`, `SilentOutput.h` y `Tags.h` tienen las declaraciones.

## Compilar y probar

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Compilar la DLL del motor desde Linux | `engine/windows.sh` | `FILES=(` | 22 |
| Pruebas de la DLL | `capi_tests.cpp` | `testLossless`, `testSlowSource`, `testOutput` | 72-82, 102-124, 188-212 |
| Ver desde Linux si el C# compila | `windows/revisar.sh` | `dotnet build` | 14 |
| Compilación en GitHub | `.github/workflows/windows.yml` | `name: Windows` | 1 |
| Audio virtual para GitHub | `windows/ci/audio-virtual.ps1` | `$driver` | 7 |
| Medición automática | `windows/ci/medir.ps1` | `$Report` | 2 |
| Capturas automáticas | `windows/ci/capturas.ps1` | `$screen` | 22 |
| Ver dónde se cayó la app | `windows/ci/depurar.ps1` | `$cdb` | 4 |
| Instalador | `windows/instalador.iss` | `[Setup]` | 3 |

Primero, una vez: `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`.

## Antes de tocar

- La interfaz se escribe en C#, sin XAML. Los colores son pinceles compartidos (`Ambient.Player` y `Ambient.App`) que cambian solos con el tema y la portada: no crees un pincel con un color fijo.
- Todo lo que puede esperar (abrir, saltar, cambiar de salida) pasa por `LabPlayer.RunAsync`, de a una orden por vez. La interfaz solo lee `Stats`.
- Una función nueva de la DLL va en `capi/nimbeat.h`, `capi/capi.cpp`, `Engine/Native.cs` y `AudioEngine.cs`.
- Un archivo `.cpp` nuevo se agrega a `FILES` en `engine/windows.sh`. Si también lo usa Android, además en `engine/src/main/cpp/CMakeLists.txt`.
- `nb_source.read` corre en el hilo que decodifica y puede esperar a la red. `nb_stop` espera a que termine: la app debe cancelar la descarga antes.
- **Cómo comprobarlo:** `engine/windows.sh prueba` y, en Windows, `capi_tests.exe prueba --compartido --exclusivo`. GitHub lo hace en cada push con un dispositivo virtual; el Q11 solo se prueba en el PC del usuario.
