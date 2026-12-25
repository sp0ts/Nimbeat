# Motor de audio

**Qué hace:** decodifica, procesa y entrega el audio al DAC o a Android. Está en C++; Kotlin le habla por `NativeEngine`.

Rutas base: `engine/src/main/java/app/nimbeat/engine/` (Kotlin) y `engine/src/main/cpp/` (C++).

## Camino del audio

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `NativeEngine.kt` | `NativeEngine` | 9-104 |
| Unión entre Kotlin y C++ | `jni/NativeEngine.cpp` | `Java_app_nimbeat_engine_NativeEngine_nativeOpenFile` | 54-59 |
| Abrir un archivo y elegir decodificador | `OpenDecoder.cpp` | `openDecoder` | 12-22 |
| FLAC, MP3, ALAC y demás (FFmpeg) | `FfmpegDecoder.cpp` | `FfmpegDecoder` | 32-363 |
| DSF y DFF (DSD) | `DsdReader.cpp` | `DsfDecoder`, `DffDecoder` | 25-88, 91-122 |
| Saber si una canción terminó o se cortó | `FfmpegDecoder.cpp` | `finish` | 284-294 |
| → avisarlo cuando deja de oírse | `Engine.cpp` | `Engine::markFailure` | 349-354 |
| Formato que se envía a la salida | `Engine.cpp` | `wireFor`, `Engine::prepare` | 23-51, 120-163 |
| Remuestreo y DSD a PCM | `Converter.cpp` | `Converter::init`, `DsdDecimator::process` | 117-138, 91-109 |
| Ecualizador, crossfeed y balance | `Dsp.cpp` | `Dsp::process`, `biquadFor` | 203-220, 21-75 |
| ReplayGain | `Engine.cpp` | `Engine::setReplayGain`, `Engine::replayGain` | 733-738, 741-751 |
| Volumen, fundidos, redondeo final y cuenta de recortes | `Engine.cpp` | `Engine::setVolume`, `Engine::process` | 638, 660-731 |
| Dónde empieza cada pista en la cola | `Engine.cpp` | `Engine::startSegment`, `Engine::enter` | 315-328, 641-655 |
| Pausa, arranque callado y silencio de cada formato | `Engine.cpp` | `Engine::pull` | 585-636 |
| Encadenar sin pausa | `Engine.cpp` | `Engine::setNext`, `Engine::chainNext` | 219-235, 339-347 |
| Saltar a un punto | `Engine.cpp` | `Engine::seek` | 277-292 |
| Datos que informa | `Engine.cpp` | `Engine::statsJson` | 789-841 |

## Salidas

| Salida | Archivo | Símbolo | Línea |
|---|---|---|---|
| DAC USB en exclusivo | `UsbAudioOutput.cpp` | `UsbAudioOutput::start`, `UsbAudioOutput::streamLoop` | 481-549, 635-681 |
| Elegir el formato del DAC | `UsbAudioOutput.cpp` | `UsbAudioOutput::chooseAlt` | 431-454 |
| Reloj del DAC | `UsbAudioOutput.cpp` | `UsbAudioOutput::prepareClock`, `UsbAudioOutput::setClockOverride` | 290-349, 254-273 |
| Volumen del DAC | `UsbAudioOutput.cpp` | `UsbAudioOutput::setVolumeDb` | 98-111 |
| Leer lo que anuncia el DAC | `UsbDescriptors.cpp` | `parseDescriptors` | 11-101 |
| Permiso y conexión USB | `UsbDac.kt` | `UsbDac` | 21-101 |
| Salida de Android | `AAudioOutput.cpp` | `AAudioOutput::start` | 30-78 |
| Mezclador bit-perfect de Android | `AndroidMixer.kt` | `AndroidMixer.request` | 24-48 |
| Quad DAC de LG | `DirectOutput.cpp` | `DirectOutput::start` | 12-65 |
| Funciones del sistema que usa el Quad DAC | `LegacyTrack.cpp`, `ElfSymbols.cpp` | | |

## Otras tareas

| Tarea | Archivo | Símbolo | Línea |
|---|---|---|---|
| Convertir descargas | `Transcoder.cpp` | `transcodeFile` | 117-304 |
| Llamarla desde la app | `engine/Transcoder.kt` | `Transcoder` | 8-41 |
| Detectar MQA y falso Hi-Res | `Analyzer.cpp` | `Analyzer::feed`, `Analyzer::verdict` | 64-96, 140-207 |
| Revisar MQA sin reproducir | `MqaCheck.kt` | `MqaCheck` | 7-14 |
| Prueba de salida directa | `DirectProbe.cpp` | `tone` | 46-79 |
| → llamarla desde la app | `engine/DirectProbe.kt` | `DirectProbe` | 16-60 |

## Archivos de apoyo

| Archivo | Contenido |
|---|---|
| `FileSource.cpp` | Lee el archivo abierto por la app |
| `Format.h` | Formatos de origen y de salida |
| `RingBuffer.h` | Búfer entre el decodificador y la salida |
| `Json.h`, `Log.h` | Informes y registro |
| `Decoder.h`, `Analyzer.h`, `Converter.h`, `Dsp.h`, `Engine.h`, `Transcoder.h` | Declaraciones del motor |
| `AAudioOutput.h`, `DirectOutput.h`, `ElfSymbols.h`, `LegacyTrack.h`, `UsbAudioOutput.h`, `UsbDescriptors.h` | Declaraciones de las salidas |
| `engine/src/main/cpp/CMakeLists.txt` | Lista de archivos que se compilan: agrega ahí cada `.cpp` nuevo |

## Antes de tocar

- Una función nueva necesita tres cambios: `NativeEngine.kt`, `jni/NativeEngine.cpp` y `Engine.h` con `Engine.cpp`.
- El hilo que entrega audio no puede esperar ni pedir memoria: un corte ahí se oye.
- Los datos de cada pista (de dónde viene, su ganancia, sus recortes) van en su `Segment` de la cola. Lo que se informa sale del segmento que se oye, no de lo que lee el decodificador.
- Las etapas y los avisos salen del motor en español y las pantallas los reconocen por el texto: mira [Ruta de señal](reproduciendo.md#ruta-de-señal).
- Un decodificador que se queda sin audio dice por qué con `Decoder::cut` (D-289): un formato nuevo tiene que distinguir el final de un error de lectura.
- **Cómo comprobarlo:** `engine/src/test/cpp/run.sh`. El DAC, el Quad DAC y el sonido real solo se comprueban en tus dispositivos.
