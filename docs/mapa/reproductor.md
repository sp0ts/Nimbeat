# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 620-635 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 764-768, 771-779 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 813-832, 835-854 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `next`, `previous`, `nextOf` | 865-902, 924-926, 951-954, 905 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 956, 959-972, 998-1004, 1058-1078 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 928-932, 934-949 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1080-1094, 2801-2813 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 640-646, 655-664 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1030-1038 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 1838-1842, 1871-1878, 1844-1858 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 1807-1824 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart` | 1390-1421 |
| Elegir la salida | `Player.kt` | `startOutput` | 1424-1442 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1448-1480 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 1536-1572, 1490-1494 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 1575-1585, 1587-1593 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `startExclusive`, `releaseDac` | 1355-1382, 1608-1640, 1342-1352 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 1647-1686 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 1688-1692 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 1696-1710, 982-991, 975-979 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 14-120 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 1713-1726, 1729-1760 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 1996-2094 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 437-461, 464-480, 483-486 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 151, 553-554, 589-595 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1308-1326, 1241-1260, 1329-1336, 1338-1340 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1281-1295 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 2596-2605, 2607-2611, 2581-2587 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 2638-2644, 2668-2681, 2661-2665 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2112-2220, 2684-2695, 2539-2570 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1117-1126, 1134-1157 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 2781-2785 |
| Notificación, pantalla de bloqueo y segundo plano | `PlaybackService.kt` | `PlaybackService` | 28-106 |
| Me gusta en la notificación | `PlaybackService.kt` | `PlaybackService` › `val toggleLike` | 52 |
| Órdenes que llegan del sistema o del Bluetooth | `SessionPlayer.kt` | `SessionPlayer` | 29-162 |

## Android Auto

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestañas y contenido de cada una | `AutoLibrary.kt` | `AutoBrowser.children` | 44-72 |
| Búsqueda | `AutoLibrary.kt` | `AutoBrowser.search` | 105-112 |
| Qué suena al elegir algo o pedirlo por voz | `AutoLibrary.kt` | `AutoBrowser.queueFor` | 118-146 |
| Portadas en el auto | `ArtProvider.kt` | `ArtProvider` | 16-42 |

## Widgets

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Qué muestran | `Widgets.kt` | `Widgets.state` | 79-98 |
| Cómo se dibujan y sus botones | `Widgets.kt` | `NowPlayingWidget`, `WidgetSmall`, `WidgetLarge` | 19-62, 64, 65 |
| Diseño del chico | `app/src/main/res/layout/widget_small.xml` | `<LinearLayout` | 3 |
| Diseño del grande | `app/src/main/res/layout/widget_large.xml` | `<LinearLayout` | 3 |
| Cuándo se actualizan | `NimbeatApp.kt` | `watchWidgets` | 73-81 |

## Archivos

| Archivo | Contenido |
|---|---|
| `Player.kt` | El reproductor |
| `SoundGate.kt` | Volumen aplicado y foco antes de la primera nota (D-288) |
| `Eq.kt`, `AutoEq.kt` | Ecualizador y descarga de AutoEQ |
| `BtCodecs.kt` | Códecs Bluetooth |
| `DirectProbeRunner.kt` | Prueba de salida directa |
| `FolderScanner.kt` | Lee una carpeta suelta del teléfono. Solo lo usa `loadFolder`, que hoy no se llama desde ninguna pantalla |
| `PlaybackService.kt`, `SessionPlayer.kt` | Sesión multimedia |
| `AutoLibrary.kt`, `ArtProvider.kt` | Android Auto |

## Antes de tocar

- Los botones de la app, la notificación, el auto y el widget terminan en las mismas funciones de `Player`: el cambio se hace ahí, una sola vez.
- La reproducción sin pausas depende de `queueNext`, `editQueue` y `relinkNext`: después de tocarlas, prueba un disco sin pausas en el teléfono.
- La única forma de que salga música es `letSound` (D-288): quitar la pausa con `setPausedState` no la suelta. Un camino de arranque nuevo pasa por `began`. Mientras `letSound` espera al DAC se ve reproduciendo (`paused` en falso y `SoundGate.held` en verdadero); una pausa o un Detener de mientras tanto mandan.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt` y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
