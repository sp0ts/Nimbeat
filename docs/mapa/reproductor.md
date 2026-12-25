# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 645-665 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 794-798, 801-809 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 843-862, 865-884 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `startInTurn`, `startAt`, `next`, `previous`, `nextOf` | 895-903, 909-913, 916-942, 964-966, 991-994, 945 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 996, 999-1013, 1039-1045, 1099-1120 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 968-972, 974-989 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1122-1136, 2882-2894 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 670-676, 685-694 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1071-1079 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 1887-1891, 1920-1927, 1893-1907 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 1856-1873 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart` | 1431-1462 |
| Elegir la salida | `Player.kt` | `startOutput` | 1465-1485 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1491-1523 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 1579-1615, 1533-1537 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 1618-1628, 1630-1636 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `startExclusive`, `releaseDac` | 1396-1423, 1651-1683, 1383-1393 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 1690-1729 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 1733-1737 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 1741-1757, 1023-1032, 1016-1020 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 14-124 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 1760-1773, 1776-1809 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2045-2148 |
| Avisar que una canción se cortó | `Player.kt` | `onInterrupted` | 2154-2166 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 462-486, 489-505, 508-511 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 151, 578-579, 614-620 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1349-1367, 1282-1301, 1370-1377, 1379-1381 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1322-1336 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 2673-2682, 2684-2688, 2658-2664 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 2715-2721, 2746-2759, 2738-2743 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2184-2296, 2765-2776, 2616-2647 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1160-1169, 1177-1200 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 2862-2866 |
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
- La única forma de que salga música es `letSound` (D-288): quitar la pausa con `setPausedState` no la suelta. Un camino de arranque nuevo pasa por `began`. Mientras `letSound` espera al DAC se ve reproduciendo (`paused` en falso y `SoundGate.held` en verdadero); una pausa o un Detener de mientras tanto mandan. La última orden de la persona está en `halted`: un inicio que ella pide pasa por `startInTurn`, que la borra al tocar y no cuando llega su turno; lo que reabre solo no la toca, y `began` la respeta.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `PlayerSignalTest.kt` (lo que se muestra a partir de lo que informa el motor), `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt` y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
