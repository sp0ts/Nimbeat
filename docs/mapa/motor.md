# Motor de audio

**Qué hace:** decodifica, procesa y entrega el audio al DAC, a Android o a Windows. Está en C++; Kotlin le habla por `NativeEngine`, y la app de Windows por una API en C ([Windows](windows.md)).

Rutas base: `engine/src/main/java/app/nimbeat/engine/` (Kotlin) y `engine/src/main/cpp/` (C++).

## Camino del audio

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `NativeEngine.kt` | `NativeEngine` | 9-129 |
| Unión entre Kotlin y C++ | `jni/NativeEngine.cpp` | `Java_app_nimbeat_engine_NativeEngine_nativeOpenFile` | 67-73 |
| Abrir un archivo y elegir decodificador | `OpenDecoder.cpp` | `openDecoder` | 13-24 |
| → si no abre, si fue por no poder leerlo (D-342) | `Engine.cpp` | `Engine::openErrorJson` | 121-127 |
| FLAC, MP3, ALAC y demás (FFmpeg) | `FfmpegDecoder.cpp` | `FfmpegDecoder` | 33-474 |
| DSF y DFF (DSD) | `DsdReader.cpp` | `DsfDecoder`, `DffDecoder` | 27-92, 95-129 |
| Saber si una canción terminó o se cortó | `FfmpegDecoder.cpp` | `finish` | 333-347 |
| → qué se hace con una lectura que no llega | `FfmpegDecoder.cpp` | `readCb` | 421-434 |
| → cuántas veces se repite, y cuándo no | `FileSource.cpp` | `FileSource::read` | 108-128 |
| → avisarlo cuando deja de oírse | `Engine.cpp` | `Engine::markFailure` | 522-527 |
| Tope antes del volumen, para archivos dañados (D-290) | `Format.h` | `kMaxPeak` | 55 |
| → callar el bloque absurdo de un MP3, AAC, Opus o Vorbis | `FfmpegDecoder.cpp` | `absurd` | 319-328 |
| Formato que se envía a la salida | `Engine.cpp` | `wireFor`, `Engine::prepare` | 68-101, 202-248 |
| → cuántos bits pide cada clase de canción, y con cuántos se conforma (D-292) | `Engine.cpp` | `depthOf`, `bitsAt` | 27-31, 35-46 |
| → 24 bits o más si Nimbeat va a procesar (D-341) | `Format.h` | `processed` | 79-80 |
| → qué se responde cuando el DAC no puede con ella | `Engine.cpp` | `Engine::refusalJson` | 129-155 |
| Remuestreo y DSD a PCM | `Converter.cpp` | `Converter::init`, `DsdDecimator::process` | 121-142, 95-113 |
| Ecualizador, crossfeed y balance | `Dsp.cpp` | `Dsp::process`, `biquadFor` | 208-225, 21-75 |
| ReplayGain | `Engine.cpp` | `Engine::setReplayGain`, `Engine::replayGain` | 945-950, 953-963 |
| Volumen, fundidos, redondeo final y cuenta de recortes | `Engine.cpp` | `Engine::setVolume`, `Engine::process` | 838, 861-943 |
| Callar del todo, también DSD, sin pausar (D-295) | `Engine.h` | `setMuted`, `wantedGain` | 83, 230 |
| Dónde empieza cada pista en la cola | `Engine.cpp` | `Engine::startSegment`, `Engine::enter` | 485-499, 841-855 |
| Pausa, arranque callado y silencio de cada formato | `Engine.cpp` | `Engine::pull` | 782-836 |
| Qué canción cabe en el cable abierto | `Engine.cpp` | `Engine::fits` | 270-279 |
| Encadenar sin pausa | `Engine.cpp` | `Engine::setNext`, `Engine::chainNext` | 354-372, 510-520 |
| Saltar a un punto | `Engine.cpp` | `Engine::seek` | 430-454 |
| → aceptar una orden y lo que se informa mientras se cumple | `Engine.cpp` | `Engine::order` | 407-416 |
| → qué se hace si el archivo no llega hasta ahí (D-296) | `Engine.cpp` | `Engine::reach` | 458-462 |
| → cumplirla, o dejarla si llega otra | `Engine.cpp` | `Engine::handleCommand` | 537-592 |
| Qué le pasa a una pista: conversión, ganancia y motivos (D-291) | `Engine.cpp` | `Engine::signalJson` | 326-352 |
| Datos que informa | `Engine.cpp` | `Engine::statsJson` | 1001-1065 |

## Salidas

| Salida | Archivo | Símbolo | Línea |
|---|---|---|---|
| DAC USB en exclusivo | `UsbAudioOutput.cpp` | `UsbAudioOutput::start`, `UsbAudioOutput::streamLoop` | 802-813, 990-1049 |
| → esperar una transferencia sin quedarse pegado (D-293) | `UsbAudioOutput.cpp` | `UsbAudioOutput::reap` | 974-988 |
| → detener, y qué pasa con lo que el sistema no devuelve | `UsbAudioOutput.cpp` | `UsbAudioOutput::stop`, `UsbAudioOutput::drop` | 1059-1067, 1052-1057 |
| → por qué terminó sola la salida | `UsbAudioOutput.h` | `Stage`, `failed` | 110, 150 |
| Formatos que ofrece de verdad el DAC (D-292) | `UsbAudioOutput.cpp` | `UsbAudioOutput::pcmFormats`, `UsbAudioOutput::fitsPacket` | 728-743, 722-726 |
| Abrir el formato elegido | `UsbAudioOutput.cpp` | `UsbAudioOutput::chooseAlt` | 745-770 |
| Reloj del DAC | `UsbAudioOutput.cpp` | `UsbAudioOutput::prepareClock`, `UsbAudioOutput::setClockOverride` | 547-606, 511-530 |
| Volumen del DAC: paso y comprobación | `UsbAudioOutput.cpp` | `UsbAudioOutput::setVolume` | 223-245 |
| → cuándo se le cree, y qué se hace si dice que quedó más fuerte | `UsbAudioOutput.cpp` | `UsbAudioOutput::VolumeControl::learn`, `UsbAudioOutput::lowerVolume` | 249-260, 282-340 |
| → qué unidad de volumen es la de la música y no la del micrófono (D-294) | `UsbDescriptors.cpp` | `playbackVolumes`, `onPlaybackPath` | 167-222, 156-165 |
| Leer lo que anuncia el DAC | `UsbDescriptors.cpp` | `parseDescriptors` | 31-122 |
| Permiso y conexión USB | `UsbDac.kt` | `UsbDac` | 21-119 |
| → tomar sus interfaces (D-298) | `UsbDac.kt` | `open` | 65-80 |
| Salida de Android | `AAudioOutput.cpp` | `AAudioOutput::start` | 33-82 |
| Mezclador bit-perfect de Android | `AndroidMixer.kt` | `AndroidMixer.request` | 24-48 |
| Quad DAC de LG | `DirectOutput.cpp` | `DirectOutput::start` | 16-69 |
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
| `FileSource.cpp` | De dónde salen los bytes de una canción (`ByteSource`): un archivo o algo que va llegando |
| `Format.h` | Formatos de origen y de salida |
| `RingBuffer.h` | Búfer entre el decodificador y la salida |
| `Json.h`, `Log.h` | Informes y registro |
| `Decoder.h`, `Analyzer.h`, `Converter.h`, `Dsp.h`, `Engine.h`, `Transcoder.h` | Declaraciones del motor |
| `AAudioOutput.h`, `DirectOutput.h`, `ElfSymbols.h`, `LegacyTrack.h`, `UsbAudioOutput.h`, `UsbDescriptors.h` | Declaraciones de las salidas |
| `engine/src/main/cpp/CMakeLists.txt` | Lista de archivos que se compilan: agrega ahí cada `.cpp` nuevo |

## Antes de tocar

- Una función nueva necesita tres cambios: `NativeEngine.kt`, `jni/NativeEngine.cpp` y `Engine.h` con `Engine.cpp`. En Windows, `capi/nimbeat.h`, `capi/capi.cpp` y `Engine/Native.cs`.
- El motor es el mismo en Android y Windows: un cambio en `decoder/`, `engine/` o `core/` afecta a las dos apps.
- El hilo que entrega audio no puede esperar ni pedir memoria: un corte ahí se oye.
- Los datos de cada pista (de dónde viene, su ganancia, sus recortes) van en su `Segment` de la cola. Lo que se informa sale del segmento que se oye, no de lo que lee el decodificador.
- El formato del DAC lo elige `wireFor` (frecuencia y bits juntos) y `chooseAlt` solo abre el alt que lo cumple: si cambias uno, el otro tiene que seguir coincidiendo, o el cable no lleva lo que el motor cree. Android y el Quad DAC no pasan por ahí (`OutputCaps::dac` en falso).
- La app arma la ruta con los campos de `signalJson` («signal» al preparar o saltar, «heard» en los informes). Un dato nuevo va ahí y en `Player.Signal`, no en un texto.
- Las etapas las nombra `Player.buildPath` en español y las pantallas las reconocen por ese texto: mira [Ruta de señal](reproduciendo.md#ruta-de-señal).
- Un decodificador que se queda sin audio dice por qué con `Decoder::cut` (D-289): un formato nuevo tiene que distinguir el final de un error de lectura.
- Nadie lee un archivo con `Engine::mu_` tomado: sin red son muchos segundos, y lo piden órdenes que llegan desde el hilo principal. Lo que el hilo decodificador hace sin él (buscar el punto de un salto) no cambia nada de lo que otros ven hasta que termina, y antes de aplicarlo mira si llegó otra orden.
- Una lectura puede tardar y repetirse: quien haga esperar al decodificador (detener, saltar, cancelar) lo dice con `Engine::hurryUp` o con la señal que recibe `openDecoder`, y ya no se repite.
- Una salida que muere sola tiene que decirlo en su `statsJson`: `stage`, `code` y `error` (y `died` en AAudio). El código se guarda en un atómico y el texto lo arma quien lee: el hilo de audio no toca cadenas. `finished` es solo para cuando sonó todo.
- Quien espere al DAC con el candado del motor tomado (abrir, comprobar el volumen) mira `leaving` en cada vuelta: Detener espera ese mismo candado. Una orden que el DAC no contesta tarda 1 s; un cambio de alt, 5 s, y no se puede acortar.
- Un error pasajero de la salida se repite con el mismo audio y un tope; uno definitivo (el DAC ya no está) termina en el acto. No se libera una transferencia USB que el sistema todavía tiene.
- **Cómo comprobarlo:** `engine/src/test/cpp/run.sh`. Las pruebas `testUsb…` simulan el kernel y el DAC, y revisan los bytes que salen por el cable: `playToDac` reproduce una cola en el DAC que le describas, `UsbBench` lo hace fallar donde quieras y `hiMax` es el adaptador real del usuario, con sus micrófonos. AAudio y la pista del Quad DAC también son de mentira (`fake/aaudio/AAudio.h` y `FakeTrack`). `NIMBEAT_HOURS=12` alarga el ensayo de muchas horas. El DAC, el Quad DAC y el sonido real solo se comprueban en tus dispositivos.
