# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 731-751 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 881-885, 888-896 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 930-949, 952-960 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `startInTurn`, `startAt`, `next`, `previous`, `nextOf` | 971-979, 985-995, 1010-1041, 1063-1065, 1090-1093, 1044 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `playAfterStop`, `pause`, `seek`, `isActive` | 1095, 1098-1111, 1117-1127, 1191-1199, 1260-1284, 1242 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 1067-1071, 1073-1088 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1286-1303, 3710-3722 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 756-763, 772-781 |
| Dejar una canción en pausa con la salida cerrada | `Player.kt` | `parkAt`, `notStarted` | 1338-1347, 1842-1852 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1229-1236 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 2619-2623, 2652-2659, 2625-2639 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 2587-2605 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart`, `openSong` | 1833-1836, 1855-1892 |
| Elegir la salida | `Player.kt` | `startOutput` | 1895-1918 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1924-1956 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 2181-2221, 2031-2035 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 2224-2234, 2236-2242 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `askPermission`, `startExclusive`, `openDac`, `releaseDac` | 1793-1819, 1783-1790, 2244-2255, 2258-2291, 1757-1769 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 2305-2350 |
| → pedir 24 bits o más si Nimbeat procesa (D-341) | `Player.kt` | `processes` | 2297-2298 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 2354-2358 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 2362-2383, 1141-1154, 1130-1135 |
| → esperar el primer plano antes del foco (D-344) | `Player.kt` | `awaitForeground` | 1166-1171 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 17-171 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 2395-2414, 2438-2471 |
| → cada cuánto se reintenta la que no abre (D-342) | `NextTry.kt` | `NextTry`, `due` | 7-47, 29-32 |
| → reintentarla sin ocupar el turno | `Player.kt` | `retryNext` | 2422-2433 |
| → al llegar al final: último intento, saltarla o esperar | `Player.kt` | `playFrom` | 2487-2521 |
| Por qué no se abrió una canción, y si es la red | `OpenTrouble.kt` | `OpenTrouble` | 16-136 |
| → abrir el archivo y entregarlo al motor | `Player.kt` | `fdOf`, `withFd` | 2668-2672, 2675-2680 |
| Cerrar la salida sin hacer esperar a la pantalla | `Player.kt` | `stopLocked`, `quiet`, `swapping` | 1306-1310, 1327-1329, 1332 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2798-2900 |
| Avisar que una canción se cortó | `Player.kt` | `onInterrupted` | 2906-2918 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 539-563, 566-585, 588-591 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 161, 661-662, 700-706 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume`, `tooLoud`, `volumeStuck` | 1719-1736, 1645-1665, 1739-1751, 1753-1755, 1602-1603, 1606 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1686-1704 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 3489-3498, 3500-3504, 3474-3480 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 3531-3537, 3562-3575, 3554-3559 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2936-3056, 3581-3592, 3432-3463 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1451-1461, 1470-1503 |
| Se pierde la salida: guardar el punto y, si sigue ahí, reabrirla una vez (D-343) | `Player.kt` | `outputLost`, `lose`, `sameOutput`, `openedOn` | 1363-1365, 1371-1398, 1425-1429, 1432-1441 |
| → cuándo se intenta | `Comeback.kt` | `Comeback` | 8-22 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 3690-3694 |
| → mientras llega la canción elegida | `Player.kt` | `onItsWay`, `boundComing`, `coming`, `loseComing`, `quietIfGone` | 1401, 1404, 1407, 1413-1417, 1420-1422 |
| Android niega el primer plano, o el servicio se cierra con música | `Player.kt` | `leftWithoutForeground` | 1174-1179 |
| → volver a levantar el servicio | `NimbeatApp.kt` | `reviveService` | 124-142 |
| Wi-Fi despierto: cuándo hace falta | `Player.kt` | `needsWifi` | 3416-3417 |
| → retenerlo y soltarlo | `WifiHold.kt` | `WifiHold` | 16-49 |
| Por qué se detuvo la música, para Diagnóstico | `HaltLog.kt` | `HaltLog` | 10-23 |
| Por qué Android cerró la app | `ExitReasons.kt` | `ExitReasons` | 14-54 |
| Notificación, pantalla de bloqueo y segundo plano | `PlaybackService.kt` | `PlaybackService` | 28-154 |
| Me gusta en la notificación | `PlaybackService.kt` | `PlaybackService` › `val toggleLike` | 60 |
| Quién puede controlar la sesión | `AutoLibrary.kt` | `AutoLibraryCallback.onConnect` | 213-220 |
| Órdenes que llegan del sistema o del Bluetooth | `SessionPlayer.kt` | `SessionPlayer` | 29-166 |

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
| `BtAsks.kt` | Cuándo se puede pedir solo el códec: el corte que provoca un pedido no trae otro (D-346) |
| `DirectProbeRunner.kt` | Prueba de salida directa |
| `FolderScanner.kt` | Lee una carpeta suelta del teléfono. Solo lo usa `loadFolder`, que hoy no se llama desde ninguna pantalla |
| `PlaybackService.kt`, `SessionPlayer.kt` | Sesión multimedia |
| `AutoLibrary.kt`, `ArtProvider.kt` | Android Auto |

## Antes de tocar

- Los botones de la app, la notificación, el auto y el widget terminan en las mismas funciones de `Player`: el cambio se hace ahí, una sola vez.
- La reproducción sin pausas depende de `queueNext`, `editQueue` y `relinkNext`: después de tocarlas, prueba un disco sin pausas en el teléfono.
- La única forma de que salga música es `letSound` (D-288): quitar la pausa con `setPausedState` no la suelta. Un camino de arranque nuevo pasa por `began`. Mientras la canción elegida se abre (`busy`, con `playing` en falso) el motor sigue con la anterior: lo que calla mira `isActive` y no `playing`, y lo que la deja en pausa al llegar es `halted` (una orden) o `interrupted` (una llamada). Mientras `letSound` espera al DAC se ve reproduciendo (`paused` en falso y `SoundGate.held` en verdadero); una pausa o un Detener de mientras tanto mandan. La última orden de la persona está en `halted`: un inicio que ella pide pasa por `startInTurn`, que la borra al tocar y no cuando llega su turno; lo que reabre solo no la toca, y `began` la respeta.
- Cerrar la salida es `stopLocked`, que suspende: detiene el motor en otro hilo. No lo llames desde `pollStats` ni desde la cuenta de la pausa larga, porque cierra esos mismos trabajos y se cortaría a la mitad: lanza otro. Si después se abre otra salida, hazlo dentro de `swapping`, con `busy` en verdadero desde antes de cerrar.
- Un aviso de una salida (terminó, se murió) lleva su `outputId`: si ya se abrió otra o se saltó de canción, no cuenta.
- Lo que falla al abrir vuelve de `openSong` como `Opening`, y quien llama decide: `fullStart` la deja en pausa ahí y `playFrom` puede saltarla.
- En exclusivo, el DAC tiene que volver a Android al terminar: no quites las llamadas a `releaseDac`.
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `PlayerVolumeTest.kt` (quién lleva el volumen, nunca más fuerte), `PlayerDepthTest.kt` (cuándo se piden más bits), `PlayerResumeTest.kt` (salidas que se pierden, con un ensayo al azar), `PlayerNextTest.kt` y `NextTryTest.kt` (la siguiente, el final de la canción y repetir), `PlayerOrdersTest.kt` (órdenes mientras algo tarda), `PlayerChosenTest.kt` y `BusyPauseTest.kt` (Pausa, llamadas, otra app y desconexiones mientras llega la canción elegida, y el botón), `PlayerQueueIdleTest.kt` (cambiar la cola sin que haya sonado nada), `PlayerDiagnosticsTest.kt` (Wi-Fi e informe), `PlayerSignalTest.kt` (lo que se muestra a partir de lo que informa el motor), `EqTest.kt`, `BtPlanTest.kt`, `BtAsksTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt`, `PlaybackServiceTest.kt` (notificación, primer plano entre canciones, portadas y permisos de los controladores, D-299) y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
