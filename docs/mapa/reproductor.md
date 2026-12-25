# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 616-631 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 760-764, 767-775 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 809-828, 831-850 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `next`, `previous`, `nextOf` | 861-897, 919-921, 946-949, 900 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 951, 954-962, 977-981, 1036-1056 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 923-927, 929-944 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1058-1067, 2770-2782 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 636-642, 651-660 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1008-1016 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 1807-1811, 1840-1847, 1813-1827 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 1776-1793 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart` | 1360-1391 |
| Elegir la salida | `Player.kt` | `startOutput` | 1394-1412 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1418-1450 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 1506-1542, 1460-1464 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 1545-1555, 1557-1563 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `startExclusive`, `releaseDac` | 1325-1352, 1578-1610, 1312-1322 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 1617-1656 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 1658-1662 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 1666-1679, 972-975, 965-969 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 14-109 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 1682-1695, 1698-1729 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 1965-2063 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 433-457, 460-476, 479-482 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 151, 549-550, 585-591 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1279-1297, 1212-1231, 1300-1306, 1308-1310 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1252-1266 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 2565-2574, 2576-2580, 2550-2556 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 2607-2613, 2637-2650, 2630-2634 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2081-2189, 2653-2664, 2508-2539 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1090-1098, 1106-1128 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 2750-2754 |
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
- La única forma de que salga música es `letSound` (D-288): quitar la pausa con `setPausedState` no la suelta. Un camino de arranque nuevo pasa por `began`.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt` y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
