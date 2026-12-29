# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 720-740 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 869-873, 876-884 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 918-937, 940-947 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `startInTurn`, `startAt`, `next`, `previous`, `nextOf` | 958-966, 972-978, 993-1022, 1044-1046, 1071-1074, 1025 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 1076, 1079-1093, 1151-1158, 1215-1239 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 1048-1052, 1054-1069 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1241-1257, 3534-3546 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 745-751, 760-769 |
| Dejar una canción en pausa con la salida cerrada | `Player.kt` | `parkAt`, `notStarted` | 1292-1301, 1745-1754 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1187-1194 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 2475-2479, 2508-2515, 2481-2495 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 2443-2461 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart`, `openSong` | 1740-1743, 1757-1791 |
| Elegir la salida | `Player.kt` | `startOutput` | 1794-1815 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1821-1853 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 2041-2080, 1912-1916 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 2083-2093, 2095-2101 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `askPermission`, `startExclusive`, `openDac`, `releaseDac` | 1700-1726, 1690-1697, 2103-2114, 2117-2150, 1664-1676 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 2164-2209 |
| → pedir 24 bits o más si Nimbeat procesa (D-341) | `Player.kt` | `processes` | 2156-2157 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 2213-2217 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 2221-2239, 1103-1115, 1096-1100 |
| → esperar el primer plano antes del foco (D-344) | `Player.kt` | `awaitForeground` | 1127-1132 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 17-169 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 2251-2270, 2294-2327 |
| → cada cuánto se reintenta la que no abre (D-342) | `NextTry.kt` | `NextTry`, `due` | 7-47, 29-32 |
| → reintentarla sin ocupar el turno | `Player.kt` | `retryNext` | 2278-2289 |
| → al llegar al final: último intento, saltarla o esperar | `Player.kt` | `playFrom` | 2343-2377 |
| Por qué no se abrió una canción, y si es la red | `OpenTrouble.kt` | `OpenTrouble` | 16-71 |
| → abrir el archivo y entregarlo al motor | `Player.kt` | `fdOf`, `withFd` | 2524-2528, 2531-2536 |
| Cerrar la salida sin hacer esperar a la pantalla | `Player.kt` | `stopLocked`, `quiet`, `swapping` | 1260-1264, 1281-1283, 1286 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2654-2756 |
| Avisar que una canción se cortó | `Player.kt` | `onInterrupted` | 2762-2774 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 528-552, 555-574, 577-580 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 161, 650-651, 689-695 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1630-1647, 1561-1580, 1650-1658, 1660-1662 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1601-1615 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 3325-3334, 3336-3340, 3310-3316 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 3367-3373, 3398-3411, 3390-3395 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2792-2912, 3417-3428, 3268-3299 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1380-1390, 1399-1427 |
| Se pierde la salida: guardar el punto y, si sigue ahí, reabrirla una vez (D-343) | `Player.kt` | `outputLost`, `lose`, `sameOutput`, `openedOn` | 1317-1319, 1325-1351, 1354-1358, 1361-1370 |
| → cuándo se intenta | `Comeback.kt` | `Comeback` | 8-22 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 3514-3518 |
| Android niega el primer plano, o el servicio se cierra con música | `Player.kt` | `leftWithoutForeground` | 1135-1140 |
| → volver a levantar el servicio | `NimbeatApp.kt` | `reviveService` | 124-142 |
| Wi-Fi despierto: cuándo hace falta | `Player.kt` | `needsWifi` | 3252-3253 |
| → retenerlo y soltarlo | `WifiHold.kt` | `WifiHold` | 16-49 |
| Por qué se detuvo la música, para Diagnóstico | `HaltLog.kt` | `HaltLog` | 10-23 |
| Por qué Android cerró la app | `ExitReasons.kt` | `ExitReasons` | 14-54 |
| Notificación, pantalla de bloqueo y segundo plano | `PlaybackService.kt` | `PlaybackService` | 28-154 |
| Me gusta en la notificación | `PlaybackService.kt` | `PlaybackService` › `val toggleLike` | 60 |
| Quién puede controlar la sesión | `AutoLibrary.kt` | `AutoLibraryCallback.onConnect` | 213-220 |
| Órdenes que llegan del sistema o del Bluetooth | `SessionPlayer.kt` | `SessionPlayer` | 29-164 |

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
| Cuándo se actualizan | `NimbeatApp.kt` | `watchWidgets` | 85-94 |

## Archivos

| Archivo | Contenido |
|---|---|
| `Player.kt` | El reproductor |
| `SoundGate.kt` | Volumen aplicado y foco antes de la primera nota (D-288), y quién lleva el volumen (D-340) |
| `Comeback.kt`, `NextTry.kt` | Cuándo reabrir una salida perdida y cuándo reintentar la siguiente (D-343, D-342) |
| `OpenTrouble.kt`, `HaltLog.kt` | Motivos, sin datos personales, para decidir y para Diagnóstico |
| `WifiHold.kt` | El Wi-Fi despierto mientras haga falta (D-344) |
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
- Cerrar la salida es `stopLocked`, que suspende: detiene el motor en otro hilo. No lo llames desde `pollStats` ni desde la cuenta de la pausa larga, porque cierra esos mismos trabajos y se cortaría a la mitad: lanza otro. Si después se abre otra salida, hazlo dentro de `swapping`, con `busy` en verdadero desde antes de cerrar.
- Un aviso de una salida (terminó, se murió) lleva su `outputId`: si ya se abrió otra o se saltó de canción, no cuenta.
- Lo que falla al abrir vuelve de `openSong` como `Opening`, y quien llama decide: `fullStart` la deja en pausa ahí y `playFrom` puede saltarla.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `PlayerVolumeTest.kt` (quién lleva el volumen, nunca más fuerte), `PlayerDepthTest.kt` (cuándo se piden más bits), `PlayerResumeTest.kt` (salidas que se pierden, con un ensayo al azar), `PlayerNextTest.kt` y `NextTryTest.kt` (la siguiente, el final de la canción y repetir), `PlayerOrdersTest.kt` (órdenes mientras algo tarda), `PlayerDiagnosticsTest.kt` (Wi-Fi e informe), `PlayerSignalTest.kt` (lo que se muestra a partir de lo que informa el motor), `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt`, `PlaybackServiceTest.kt` (notificación, primer plano entre canciones, portadas y permisos de los controladores, D-299) y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
