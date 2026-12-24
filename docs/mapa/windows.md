# Windows

**Qué hace:** la app de Windows, en C# con WinUI 3 compilada a nativo (D-281). Hoy es **Nimbeat Lab**, la prueba técnica W0: [plan y metas](../windows/PLAN-W0.md).

Rutas base: `windows/` (la app) y `engine/src/main/cpp/` (el motor, compartido con Android: [Motor](motor.md)).

## Motor en Windows

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `capi/nimbeat.h` | `nb_source`, `nb_start` | 22-27, 48 |
| Cómo lo hace el motor | `capi/capi.cpp` | `nb_start`, `nb_stats` | 105-132, 149-162 |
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
| Pruebas de la DLL | `capi_tests.cpp` | `testLossless`, `testSlowSource`, `testOutput` | 72-82, 102-124, 160-184 |
| Compilación en GitHub | `.github/workflows/windows.yml` | `name: Windows` | 1 |
| Audio virtual para GitHub | `windows/ci/audio-virtual.ps1` | `$driver` | 7 |

Primero, una vez: `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`.

## Antes de tocar

- Un archivo `.cpp` nuevo se agrega a `FILES` en `engine/windows.sh`. Si también lo usa Android, además en `engine/src/main/cpp/CMakeLists.txt`.
- `nb_source.read` corre en el hilo que decodifica y puede esperar a la red. `nb_stop` espera a que termine: la app debe cancelar la descarga antes.
- **Cómo comprobarlo:** `engine/windows.sh prueba` y, en Windows, `capi_tests.exe prueba --compartido --exclusivo`. GitHub lo hace en cada push con un dispositivo virtual; el Q11 solo se prueba en el PC del usuario.
