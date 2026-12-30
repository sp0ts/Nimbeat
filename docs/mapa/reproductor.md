# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 727-747 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 877-881, 884-892 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 926-945, 948-956 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `startInTurn`, `startAt`, `next`, `previous`, `nextOf` | 967-975, 981-988, 1003-1034, 1056-1058, 1083-1086, 1037 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek`, `isActive` | 1088, 1091-1106, 1166-1174, 1234-1258, 1216 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 1060-1064, 1066-1081 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1260-1276, 3627-3639 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 752-759, 768-777 |
| Dejar una canción en pausa con la salida cerrada | `Player.kt` | `parkAt`, `notStarted` | 1311-1320, 1808-1818 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1203-1210 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 2547-2551, 2580-2587, 2553-2567 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 2515-2533 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart`, `openSong` | 1799-1802, 1821-1858 |
| Elegir la salida | `Player.kt` | `startOutput` | 1861-1884 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1890-1922 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 2110-2149, 1981-1985 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 2152-2162, 2164-2170 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `askPermission`, `startExclusive`, `openDac`, `releaseDac` | 1759-1785, 1749-1756, 2172-2183, 2186-2219, 1723-1735 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 2233-2278 |
| → pedir 24 bits o más si Nimbeat procesa (D-341) | `Player.kt` | `processes` | 2225-2226 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 2282-2286 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 2290-2311, 1117-1129, 1109-1114 |
| → esperar el primer plano antes del foco (D-344) | `Player.kt` | `awaitForeground` | 1141-1146 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 17-171 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 2323-2342, 2366-2399 |
| → cada cuánto se reintenta la que no abre (D-342) | `NextTry.kt` | `NextTry`, `due` | 7-47, 29-32 |
| → reintentarla sin ocupar el turno | `Player.kt` | `retryNext` | 2350-2361 |
| → al llegar al final: último intento, saltarla o esperar | `Player.kt` | `playFrom` | 2415-2449 |
| Por qué no se abrió una canción, y si es la red | `OpenTrouble.kt` | `OpenTrouble` | 16-111 |
| → abrir el archivo y entregarlo al motor | `Player.kt` | `fdOf`, `withFd` | 2596-2600, 2603-2608 |
| Cerrar la salida sin hacer esperar a la pantalla | `Player.kt` | `stopLocked`, `quiet`, `swapping` | 1279-1283, 1300-1302, 1305 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2726-2828 |
| Avisar que una canción se cortó | `Player.kt` | `onInterrupted` | 2834-2846 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 535-559, 562-581, 584-587 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 161, 657-658, 696-702 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume`, `tooLoud`, `volumeStuck` | 1685-1702, 1611-1631, 1705-1717, 1719-1721, 1569-1570, 1573 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1652-1670 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 3407-3416, 3418-3422, 3392-3398 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 3449-3455, 3480-3493, 3472-3477 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2864-2984, 3499-3510, 3350-3381 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1418-1428, 1437-1470 |
| Se pierde la salida: guardar el punto y, si sigue ahí, reabrirla una vez (D-343) | `Player.kt` | `outputLost`, `lose`, `sameOutput`, `openedOn` | 1336-1338, 1344-1371, 1392-1396, 1399-1408 |
| → cuándo se intenta | `Comeback.kt` | `Comeback` | 8-22 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 3607-3611 |
| → mientras llega la canción elegida | `Player.kt` | `coming`, `loseComing`, `quietIfGone` | 1374, 1380-1384, 1387-1389 |
| Android niega el primer plano, o el servicio se cierra con música | `Player.kt` | `leftWithoutForeground` | 1149-1154 |
| → volver a levantar el servicio | `NimbeatApp.kt` | `reviveService` | 124-142 |
| Wi-Fi despierto: cuándo hace falta | `Player.kt` | `needsWifi` | 3334-3335 |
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
- **Cómo comprobarlo:** `SoundGateTest.kt` y `PlayerStartTest.kt` (arranque, volumen y foco, con un motor de mentira), `PlayerVolumeTest.kt` (quién lleva el volumen, nunca más fuerte), `PlayerDepthTest.kt` (cuándo se piden más bits), `PlayerResumeTest.kt` (salidas que se pierden, con un ensayo al azar), `PlayerNextTest.kt` y `NextTryTest.kt` (la siguiente, el final de la canción y repetir), `PlayerOrdersTest.kt` (órdenes mientras algo tarda), `PlayerChosenTest.kt` y `BusyPauseTest.kt` (Pausa, llamadas, otra app y desconexiones mientras llega la canción elegida, y el botón), `PlayerQueueIdleTest.kt` (cambiar la cola sin que haya sonado nada), `PlayerDiagnosticsTest.kt` (Wi-Fi e informe), `PlayerSignalTest.kt` (lo que se muestra a partir de lo que informa el motor), `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt`, `AutoBrowserTest.kt`, `PlaybackServiceTest.kt` (notificación, primer plano entre canciones, portadas y permisos de los controladores, D-299) y `WidgetsTest.kt`. El sonido, el DAC, el Bluetooth y el auto solo se comprueban en tus dispositivos.
