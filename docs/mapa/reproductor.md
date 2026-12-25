# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 620-640 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 769-773, 776-784 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 818-837, 840-859 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `next`, `previous`, `nextOf` | 870-878, 938-940, 965-968, 919 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 970, 973-987, 1013-1019, 1073-1094 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 942-946, 948-963 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1096-1110, 2819-2831 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 645-651, 660-669 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1045-1053 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 1855-1859, 1888-1895, 1861-1875 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 1824-1841 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart` | 1404-1435 |
| Elegir la salida | `Player.kt` | `startOutput` | 1438-1456 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1462-1494 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 1550-1586, 1504-1508 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 1589-1599, 1601-1607 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `startExclusive`, `releaseDac` | 1369-1396, 1622-1654, 1356-1366 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 1661-1700 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 1702-1706 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 1710-1726, 997-1006, 990-994 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 14-120 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 1729-1742, 1745-1777 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2013-2111 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 437-461, 464-480, 483-486 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 151, 553-554, 589-595 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1322-1340, 1255-1274, 1343-1350, 1352-1354 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1295-1309 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 2614-2623, 2625-2629, 2599-2605 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 2656-2662, 2686-2699, 2679-2683 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2129-2237, 2702-2713, 2557-2588 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1133-1142, 1150-1173 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 2799-2803 |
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
