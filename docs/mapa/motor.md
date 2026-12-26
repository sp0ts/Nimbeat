# Motor de audio

**Qué hace:** decodifica, procesa y entrega el audio al DAC o a Android. Está en C++; Kotlin le habla por `NativeEngine`.

Rutas base: `engine/src/main/java/app/nimbeat/engine/` (Kotlin) y `engine/src/main/cpp/` (C++).

## Camino del audio

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `NativeEngine.kt` | `NativeEngine` | 9-119 |
| Unión entre Kotlin y C++ | `jni/NativeEngine.cpp` | `Java_app_nimbeat_engine_NativeEngine_nativeOpenFile` | 67-73 |
| Abrir un archivo y elegir decodificador | `OpenDecoder.cpp` | `openDecoder` | 12-22 |
| FLAC, MP3, ALAC y demás (FFmpeg) | `FfmpegDecoder.cpp` | `FfmpegDecoder` | 33-474 |
| DSF y DFF (DSD) | `DsdReader.cpp` | `DsfDecoder`, `DffDecoder` | 27-92, 95-129 |
| Saber si una canción terminó o se cortó | `FfmpegDecoder.cpp` | `finish` | 333-347 |
| → qué se hace con una lectura que no llega | `FfmpegDecoder.cpp` | `readCb` | 421-434 |
| → cuántas veces se repite, y cuándo no | `FileSource.cpp` | `FileSource::read` | 25-44 |
| → avisarlo cuando deja de oírse | `Engine.cpp` | `Engine::markFailure` | 481-486 |
| Tope antes del volumen, para archivos dañados (D-290) | `Format.h` | `kMaxPeak` | 55 |
| → callar el bloque absurdo de un MP3, AAC, Opus o Vorbis | `FfmpegDecoder.cpp` | `absurd` | 319-328 |
| Formato que se envía a la salida | `Engine.cpp` | `wireFor`, `Engine::prepare` | 64-96, 182-227 |
| → cuántos bits pide cada clase de canción, y con cuántos se conforma (D-292) | `Engine.cpp` | `depthOf`, `bitsAt` | 26-30, 33-42 |
| → qué se responde cuando el DAC no puede con ella | `Engine.cpp` | `Engine::refusalJson` | 116-131 |
| Remuestreo y DSD a PCM | `Converter.cpp` | `Converter::init`, `DsdDecimator::process` | 121-142, 95-113 |
| Ecualizador, crossfeed y balance | `Dsp.cpp` | `Dsp::process`, `biquadFor` | 208-225, 21-75 |
| ReplayGain | `Engine.cpp` | `Engine::setReplayGain`, `Engine::replayGain` | 886-891, 894-904 |
| Volumen, fundidos, redondeo final y cuenta de recortes | `Engine.cpp` | `Engine::setVolume`, `Engine::process` | 783, 806-884 |
| Dónde empieza cada pista en la cola | `Engine.cpp` | `Engine::startSegment`, `Engine::enter` | 444-458, 786-800 |
| Pausa, arranque callado y silencio de cada formato | `Engine.cpp` | `Engine::pull` | 730-781 |
| Qué canción cabe en el cable abierto | `Engine.cpp` | `Engine::fits` | 241-250 |
| Encadenar sin pausa | `Engine.cpp` | `Engine::setNext`, `Engine::chainNext` | 324-342, 469-479 |
| Saltar a un punto | `Engine.cpp` | `Engine::seek` | 400-421 |
| → aceptar una orden y lo que se informa mientras se cumple | `Engine.cpp` | `Engine::order` | 377-386 |
| → cumplirla, o dejarla si llega otra | `Engine.cpp` | `Engine::handleCommand` | 496-541 |
| Qué le pasa a una pista: conversión, ganancia y motivos (D-291) | `Engine.cpp` | `Engine::signalJson` | 297-322 |
| Datos que informa | `Engine.cpp` | `Engine::statsJson` | 942-1004 |

## Salidas

| Salida | Archivo | Símbolo | Línea |
|---|---|---|---|
| DAC USB en exclusivo | `UsbAudioOutput.cpp` | `UsbAudioOutput::start`, `UsbAudioOutput::streamLoop` | 516-588, 674-720 |
| Formatos que ofrece de verdad el DAC (D-292) | `UsbAudioOutput.cpp` | `UsbAudioOutput::pcmFormats`, `UsbAudioOutput::fitsPacket` | 450-462, 445-448 |
| Abrir el formato elegido | `UsbAudioOutput.cpp` | `UsbAudioOutput::chooseAlt` | 464-489 |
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
| Convertir descargas | `Transcoder.cpp` | `transcodeFile` | 117-307 |
| Llamarla desde la app | `engine/Transcoder.kt` | `Transcoder` | 8-41 |
| Detectar MQA y falso Hi-Res | `Analyzer.cpp` | `Analyzer::feed`, `Analyzer::verdict` | 64-96, 140-207 |
| Revisar MQA sin reproducir | `MqaCheck.kt` | `MqaCheck` | 7-14 |
| Prueba de salida directa | `DirectProbe.cpp` | `tone` | 46-79 |
| → llamarla desde la app | `engine/DirectProbe.kt` | `DirectProbe` | 16-60 |

## Archivos de apoyo

| Archivo | Contenido |
|---|---|
| `FileSource.cpp` | Lee el archivo abierto por la app y repite las lecturas que fallan |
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
- El formato del DAC lo elige `wireFor` (frecuencia y bits juntos) y `chooseAlt` solo abre el alt que lo cumple: si cambias uno, el otro tiene que seguir coincidiendo, o el cable no lleva lo que el motor cree. Android y el Quad DAC no pasan por ahí (`OutputCaps::dac` en falso).
- La app arma la ruta con los campos de `signalJson` («signal» al preparar o saltar, «heard» en los informes). Un dato nuevo va ahí y en `Player.Signal`, no en un texto.
- Las etapas las nombra `Player.buildPath` en español y las pantallas las reconocen por ese texto: mira [Ruta de señal](reproduciendo.md#ruta-de-señal).
- Un decodificador que se queda sin audio dice por qué con `Decoder::cut` (D-289): un formato nuevo tiene que distinguir el final de un error de lectura.
- Nadie lee un archivo con `Engine::mu_` tomado: sin red son muchos segundos, y lo piden órdenes que llegan desde el hilo principal. Lo que el hilo decodificador hace sin él (buscar el punto de un salto) no cambia nada de lo que otros ven hasta que termina, y antes de aplicarlo mira si llegó otra orden.
- Una lectura puede tardar y repetirse: quien haga esperar al decodificador (detener, saltar, cancelar) lo dice con `Engine::hurryUp` o con la señal que recibe `openDecoder`, y ya no se repite.
- **Cómo comprobarlo:** `engine/src/test/cpp/run.sh`. Las pruebas `testUsb…` simulan el kernel y el DAC, y revisan los bytes que salen por el cable: `playToDac` reproduce una cola en el DAC que le describas. El DAC, el Quad DAC y el sonido real solo se comprueban en tus dispositivos.
