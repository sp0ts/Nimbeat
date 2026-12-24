# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 604-619 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 748-752, 755-763 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 797-816, 819-838 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `next`, `previous`, `nextOf` | 849-884, 906-908, 933-936, 887 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 938, 941-949, 951-955, 1010-1030 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 910-914, 916-931 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1032-1041, 2738-2750 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 624-630, 639-648 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 982-990 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 1776-1780, 1809-1816, 1782-1796 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 1745-1762 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart` | 1329-1360 |
| Elegir la salida | `Player.kt` | `startOutput` | 1363-1380 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1386-1419 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 1475-1511, 1429-1433 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 1514-1524, 1526-1532 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `startExclusive`, `releaseDac` | 1296-1321, 1547-1580, 1284-1293 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 1587-1627 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 1629-1633 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 1651-1664, 1667-1698 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 1934-2032 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 421-445, 448-464, 467-470 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 150, 537-538, 573-579 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `pushVolume` | 1250-1269, 1183-1202, 1271-1282 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1223-1237 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 2534-2543, 2545-2549, 2519-2525 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 2576-2582, 2606-2619, 2599-2603 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2050-2158, 2622-2633, 2477-2508 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1064-1072, 1081-1100 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 2718-2722 |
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
| `Eq.kt`, `AutoEq.kt` | Ecualizador y descarga de AutoEQ |
| `BtCodecs.kt` | Códecs Bluetooth |
| `DirectProbeRunner.kt` | Prueba de salida directa |
| `FolderScanner.kt` | Lee una carpeta suelta del teléfono. Solo lo usa `loadFolder`, que hoy no se llama desde ninguna pantalla |
| `PlaybackService.kt`, `SessionPlayer.kt` | Sesión multimedia |
| `AutoLibrary.kt`, `ArtProvider.kt` | Android Auto |

## Antes de tocar

- Los botones de la app, la notificación, el auto y el widget terminan en las mismas funciones de `Player`: el cambio se hace ahí, una sola vez.
- La reproducción sin pausas depende de `queueNext`, `editQueue` y `relinkNext`: después de tocarlas, prueba un disco sin pausas en el teléfono.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt` y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
