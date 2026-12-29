# Reproductor: cola, salidas, sesión, Android Auto y widgets

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor y avisa al sistema de lo que suena.

Ruta base: `app/src/main/java/app/nimbeat/`. `Player.kt` es el archivo más largo de la app: abre solo la función que necesites.

## Cola y controles

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Poner una cola | `Player.kt` | `setQueue` | 719-739 |
| Reproducir a continuación y agregar a la cola | `Player.kt` | `playNext`, `addToQueue` | 868-872, 875-883 |
| Editar la cola mientras suena | `Player.kt` | `editQueue`, `relinkNext` | 917-936, 939-946 |
| Pasar a otra canción | `Player.kt` | `playIndex`, `startInTurn`, `startAt`, `next`, `previous`, `nextOf` | 957-965, 971-977, 992-1021, 1043-1045, 1070-1073, 1024 |
| Reproducir, pausar y saltar a un punto | `Player.kt` | `togglePause`, `play`, `pause`, `seek` | 1075, 1078-1092, 1150-1157, 1214-1238 |
| Repetir y aleatorio | `Player.kt` | `cycleRepeat`, `toggleShuffle` | 1047-1051, 1053-1068 |
| Detener y soltar todo | `Player.kt` | `stop`, `shutdown` | 1240-1256, 3532-3544 |
| Retomar la última cola al abrir | `Player.kt` | `saveSession`, `restoreSession` | 744-750, 759-768 |
| Dejar una canción en pausa con la salida cerrada | `Player.kt` | `parkAt`, `notStarted` | 1291-1300, 1744-1753 |
| Pausa larga: cerrar la salida | `Player.kt` | `suspendOutput` | 1186-1193 |
| Qué copia suena en la cola | `Player.kt` | `setQueueMode`, `useCopy`, `reresolve` | 2473-2477, 2506-2513, 2479-2493 |
| Si una copia falla, probar otra | `Player.kt` | `openWithFallback` | 2441-2459 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque completo de una canción | `Player.kt` | `fullStart`, `openSong` | 1739-1742, 1756-1790 |
| Elegir la salida | `Player.kt` | `startOutput` | 1793-1814 |
| Altavoz y audífonos con cable | `Player.kt` | `startPhone` | 1820-1852 |
| Bluetooth | `Player.kt` | `startBluetooth`, `setBtProfile` | 2039-2078, 1911-1915 |
| DAC USB en automático | `Player.kt` | `startAuto`, `exclusiveReason` | 2081-2091, 2093-2099 |
| DAC USB en exclusivo | `Player.kt` | `attachDac`, `askPermission`, `startExclusive`, `openDac`, `releaseDac` | 1699-1725, 1689-1696, 2101-2112, 2115-2148, 1663-1675 |
| Salida normal de Android | `Player.kt` | `startAndroid` | 2162-2207 |
| → pedir 24 bits o más si Nimbeat procesa (D-341) | `Player.kt` | `processes` | 2154-2155 |
| Preparar el motor para esa salida | `Player.kt` | `prepare` | 2211-2215 |
| Aplicar el volumen y pedir el foco antes de que salga música | `Player.kt` | `began`, `letSound`, `resume` | 2219-2237, 1102-1114, 1095-1099 |
| → esperar el primer plano antes del foco (D-344) | `Player.kt` | `awaitForeground` | 1126-1131 |
| → la regla: quién puede soltar la música | `SoundGate.kt` | `SoundGate` | 17-169 |
| Encadenar la siguiente sin pausa | `Player.kt` | `queueNext`, `onOutputEnded` | 2249-2268, 2292-2325 |
| → cada cuánto se reintenta la que no abre (D-342) | `NextTry.kt` | `NextTry`, `due` | 7-47, 29-32 |
| → reintentarla sin ocupar el turno | `Player.kt` | `retryNext` | 2276-2287 |
| → al llegar al final: último intento, saltarla o esperar | `Player.kt` | `playFrom` | 2341-2375 |
| Por qué no se abrió una canción, y si es la red | `OpenTrouble.kt` | `OpenTrouble` | 16-71 |
| → abrir el archivo y entregarlo al motor | `Player.kt` | `fdOf`, `withFd` | 2522-2526, 2529-2534 |
| Cerrar la salida sin hacer esperar a la pantalla | `Player.kt` | `stopLocked`, `quiet`, `swapping` | 1259-1263, 1280-1282, 1285 |
| Seguir lo que informa el motor | `Player.kt` | `pollStats` | 2652-2754 |
| Avisar que una canción se cortó | `Player.kt` | `onInterrupted` | 2760-2772 |

## Salidas, volumen y sonido

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Detectar qué salidas hay | `Player.kt` | `syncDevice`, `refreshLocal`, `defaultLocal` | 527-551, 554-573, 576-579 |
| Perfil guardado de cada salida | `Player.kt` | `Profile`, `profileOf`, `editProfile` | 160, 649-650, 688-694 |
| Volumen en exclusivo | `Player.kt` | `setupVolume`, `setVolume`, `applyVolume`, `pushVolume` | 1629-1646, 1560-1579, 1649-1657, 1659-1661 |
| Botones de volumen del teléfono | `Player.kt` | `onVolumeKey` | 1600-1614 |
| Ecualizador, crossfeed y balance | `Player.kt` | `updateDsp`, `pushDsp`, `syncDsp` | 3323-3332, 3334-3338, 3308-3314 |
| ReplayGain | `Player.kt` | `changeReplayGain`, `replayGainFor`, `pushRg` | 3365-3371, 3396-3409, 3388-3393 |
| Etapas de la ruta de señal | `Player.kt` | `buildPath`, `processingStages`, `remotePath` | 2790-2910, 3415-3426, 3266-3297 |

## Avisos del sistema

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Otra app suena o entra una llamada | `Player.kt` | `requestFocus`, `onFocusChange` | 1379-1389, 1398-1426 |
| Se pierde la salida: guardar el punto y, si sigue ahí, reabrirla una vez (D-343) | `Player.kt` | `outputLost`, `lose`, `sameOutput`, `openedOn` | 1316-1318, 1324-1350, 1353-1357, 1360-1369 |
| → cuándo se intenta | `Comeback.kt` | `Comeback` | 8-22 |
| Se desconectan los audífonos o el DAC | `Player.kt` | `registerListeners` | 3512-3516 |
| Android niega el primer plano, o el servicio se cierra con música | `Player.kt` | `leftWithoutForeground` | 1134-1139 |
| → volver a levantar el servicio | `NimbeatApp.kt` | `reviveService` | 124-142 |
| Wi-Fi despierto: cuándo hace falta | `Player.kt` | `needsWifi` | 3250-3251 |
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
