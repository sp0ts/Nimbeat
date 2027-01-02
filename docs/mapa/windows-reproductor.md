# Windows: reproductor

[Volver al índice de Windows](windows.md)

**Qué hace:** lleva la cola, elige la salida, abre cada canción con el motor, aplica el volumen y arma la ruta de señal. Porta [`Player.kt`](reproductor.md) con las decisiones que valen en Windows (D-357). El motor mismo está en [Motor](windows-motor.md).

Ruta base: `windows/Nimbeat.Core/Player/`. No usa WinUI ni la DLL: recibe interfaces y se prueba en Linux con un motor de mentira.

## Por dónde se entra

| Quién | Usa |
|---|---|
| Las pantallas y las acciones | `hub.Player` (`Playback`): reproducir, agregar, seguir, volumen, qué suena |
| Una pantalla de sonido, de salidas o de la cola | `hub.Player.Music` (`MusicPlayer`): salidas, perfiles, ecualizador, calidad de la cola, `Path`, `Changed` |
| Una fuente nueva | `hub.Player.Loader.Openers[tipo]` = su `ICopyOpener` |

## Cola y controles

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que piden las pantallas | `Player/Playback.cs` | `Playback`, `PlayAsync`, `AddAsync`, `OpenAsync`, `SongsAsync`, `CloseAsync` | 18-223, 115-122, 125-129, 141-147, 104, 171-180 |
| Reproducir, seguir, pausar, saltar y detener | `Player/MusicPlayer.cs` | `Play`, `Resume`, `Pause`, `Seek`, `Stop`, `Next`, `Previous` | 161-172, 263-273, 313-322, 350-373, 375-392, 250, 254-258 |
| → la última orden manda, aunque algo se esté abriendo | `Player/MusicPlayer.cs` | `StartInTurn`, `StartAt`, `SetPaused`, `LetSound` | 178-206, 208-235, 325-346, 288-302 |
| Lo que se ve: qué suena, dónde va, por qué no suena | `Player/MusicPlayer.cs` | `Playing`, `Current`, `Position`, `Problem` | 73, 75, 77, 81 |
| Una llamada: pausa y seguir al colgar | `Player/MusicPlayer.cs` | `CallStarted`, `CallEnded` | 395-404, 406-414 |
| Una canción de la cola | `Player/Song.cs` | `Song`, `Origin` | 17-54, 8-11 |
| Poner una cola | `Player/MusicPlayer.Queue.cs` | `PlayAll` | 72-95 |
| A continuación, agregar, quitar, mover, vaciar, saltar a una | `Player/MusicPlayer.Queue.cs` | `PlayNext`, `Enqueue`, `Remove`, `Move`, `ClearUpcoming`, `Jump`, `Restore` | 103, 105, 121-126, 148-162, 138-143, 184-195, 173-181 |
| Aleatorio y repetir | `Player/MusicPlayer.Queue.cs` | `ToggleShuffle`, `CycleRepeat`, `NextOf` | 198-220, 222, 52 |
| Calidad de la cola y usar otra copia (D-147) | `Player/MusicPlayer.Queue.cs` | `SetQueuePolicy`, `UseCopy` | 397-412, 415-420 |
| Guardar la cola y retomarla al abrir (D-127) | `Player/PlayerStore.cs` | `SaveAsync`, `RestoreAsync` | 66-72, 75-100 |
| Historial: cuándo cuenta una canción | `Player/MusicPlayer.cs` | `CountListening` | 671-680 |
| → guardarlo | `Player/PlayerStore.cs` | `HeardAsync` | 43-47 |
| Archivos sueltos: los que se abren o se sueltan | `Player/LooseFiles.cs` | `LooseFiles` | 7-35 |

## Del archivo a la salida

| Paso | Archivo | Símbolo | Línea |
|---|---|---|---|
| Qué copia suena | `Library/CopyRules.cs` | `CopyRules`, `CopyChooser`, `CopyPolicy`, `SongCopy` | 67-111, 116-180, 26-43, 51-59 |
| Abrir una copia según su fuente | `Player/Song.cs` | `SongLoader`, `ICopyOpener`, `ISongLoader` | 77-94, 68-75, 57-65 |
| → una canción que va llegando | `Player/SongSource.cs` | `SongSource` | 8-15 |
| Entregarla al motor; si falla, otra copia | `Player/MusicPlayer.cs` | `Hand`, `HandWithFallback` | 504-525, 528-544 |
| Arranque completo de una canción | `Player/MusicPlayer.cs` | `FullStart`, `OpenSong`, `NotStarted` | 431-434, 454-494, 442-452 |
| Elegir el modo y abrir la salida | `Player/MusicPlayer.Output.cs` | `StartOutput`, `OpenDevice`, `WantsExclusive` | 211-236, 241-270, 186 |
| Volumen primero, música después (D-288) | `Player/MusicPlayer.Output.cs` | `Began` | 292-310 |
| → la regla | `Player/SoundGate.cs` | `SoundGate` | 9-182 |
| Seguir lo que informa el motor, 4 veces por segundo | `Player/MusicPlayer.cs` | `PollAsync`, `OnCut` | 606-658, 661-668 |
| Encadenar la siguiente, y cambiarla si cambia la cola | `Player/MusicPlayer.Queue.cs` | `QueueNext`, `Relink` | 267-291, 253-264 |
| → la que no abre: reintentos, saltarla o esperar (D-342) | `Player/MusicPlayer.Queue.cs` | `RetryNext`, `OnOutputEnded`, `PlayFrom` | 300-314, 317-340, 356-390 |
| → cada cuánto, y de quién es la culpa | `Player/OpenTrouble.cs` | `NextTry`, `OpenTrouble`, `SourceException` | 60-94, 27-54, 19-23 |
| Cerrar sin hacer esperar | `Player/MusicPlayer.cs` | `StopLocked`, `Quiet`, `ParkAt` | 556-561, 576-583, 586-595 |
| Lo que se le pide al motor | `Player/IPlayerEngine.cs` | `IPlayerEngine`, `SongMedia` | 15-45, 4-7 |
| Lo que el motor responde | `Player/EngineReport.cs` | `EngineStats`, `OutputStats`, `Signal`, `StartAnswer`, `SongFormat` | 71-109, 114-135, 46-59, 173-187, 9-35 |
| El motor de verdad | `Engine/AudioEngine.cs` | `AudioEngine` | 12-129 |
| El de `--muestra`, sin sonido | `Player/SampleEngine.cs` | `SampleEngine`, `SampleSongs` | 20-123, 7-12 |

## Salidas, volumen y sonido

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Tipo, nombre y clave de cada salida | `Player/Outputs.cs` | `OutputDevice`, `Outputs`, `OutputKind` | 11-18, 25-55, 6 |
| Elegir la salida; seguir a Windows | `Player/MusicPlayer.Output.cs` | `SelectOutput`, `SyncDevice`, `DevicesMoved` | 96-102, 61-70, 73-91 |
| Lo que recuerda cada una, y cambiarlo mientras suena | `Player/MusicPlayer.Output.cs` | `ProfileOf`, `EditProfile`, `Forget`, `Rename` | 121-126, 135-152, 155-174, 177-183 |
| Una salida que se va o se muere (D-343) | `Player/MusicPlayer.Output.cs` | `OutputLost`, `Lose`, `LoseComing` | 317, 323-359, 365-370 |
| → cuándo se reabre sola | `Player/OpenTrouble.cs` | `Comeback` | 100-108 |
| Por qué no se abrió, en palabras simples | `Player/MusicPlayer.Output.cs` | `Explain`, `OutputTrouble` | 276-283, 285-289 |
| Volumen: quién lo lleva, aplicarlo, silencio | `Player/MusicPlayer.Sound.cs` | `SetUpVolume`, `ApplyVolume`, `ToggleMute`, `GiveVolumeBack` | 89-99, 103-116, 66-72, 180-186 |
| → el que no se puede bajar pregunta (D-340) | `Player/MusicPlayer.Sound.cs` | `AskLoud`, `PlayLoud`, `PlaySofter` | 119-132, 135-142, 145-153 |
| → el diálogo | `Player/Playback.cs` | `AskLoud` | 162-168 |
| Ecualizador: modelo, curva, presets, importar | `Player/Eq.cs` | `Eq`, `EqPreset`, `SoundEffects`, `Parse`, `AutoPreamp` | 65-287, 23-33, 47-59, 207-245, 144-148 |
| → el de cada salida, y guardarlo | `Player/MusicPlayer.Sound.cs` | `EqOf`, `SetEq`, `SavePreset`, `LoadEffects` | 210-215, 217, 233-238, 258-264 |
| Buscar audífonos en AutoEQ | `Player/AutoEq.cs` | `AutoEq` | 11-75 |
| → qué preset es, usarlo, cambiar las bandas y exportar | `Player/Eq.cs` | `SavedOf`, `NameOf`, `Use`, `WithKind`, `WithBand`, `Export` | 170, 173, 176, 179, 182, 187-192 |
| «Hacerlo bit-perfect», y deshacerlo | `Player/MusicPlayer.BitPerfect.cs` | `ToBitPerfect`, `MakeBitPerfect` | 16-36, 39-59 |
| Lo que acepta una salida, suene o no: volumen propio, formatos y mezclador | `Player/MusicPlayer.BitPerfect.cs` | `FactsOf`, `OutputFacts` | 69-84, 90 |
| → lo que responde el motor | `Player/EngineReport.cs` | `DeviceCaps` | 141-150 |
| ReplayGain | `Player/MusicPlayer.Sound.cs` | `PushReplayGain`, `ReplayGainNumber` | 287-292, 283 |
| La ruta de señal, en seis pasos | `Player/SignalPath.cs` | `SignalPath.Of`, `SignalFacts` | 26-73, 16-17 |
| Mediciones para GitHub | `Player/Measures.cs` | `Measures` | 8-90 |

## Cómo agregar una fuente que suena

1. Una clase que cumpla `ICopyOpener`: recibe la canción y su copia, y devuelve `SongMedia.Arriving(fuente)` con una `SongSource`, o `new SongMedia(ruta)` si ya está entera en el disco.
2. `hub.Player.Loader.Openers[SourceKind.X] = …`, al crear la fuente.
3. Lo que falle se lanza con `SourceException`: si es de esa canción, de la red, o si el servidor pidió esperar y cuánto. De eso dependen los reintentos, la copia de respaldo y el aviso.
4. `SongSource.Cancel` tiene que soltar una lectura que espera: el reproductor lo llama antes de detener el motor.

## Antes de tocar

- **Un solo hilo.** Todo `MusicPlayer` corre en el de la interfaz; lo que puede esperar va por `Off`. No uses `ConfigureAwait(false)` ahí adentro.
- **Lo que toca la salida va en su turno** (`InTurn` o `Swapping`). Pausa y Detener no esperan el turno: callan en el acto, y quien lo tiene mira `Wanted` antes de soltar la música.
- **La única forma de que salga música es `LetSound`**, con el volumen ya aplicado (D-288). Un camino nuevo de arranque pasa por `Began`.
- Un aviso de una salida lleva su `outputId`: si ya se abrió otra, no cuenta.
- El número de pista del motor es `Song.Key`, no su lugar en la cola: por eso la lista se puede cambiar en el acto. Otra copia de la misma canción es otra `Key`.
- La cola se edita desde `FirstEditable`. `Relink` compara lo que se pidió (`nextAsked`) con lo que toca ahora.
- El volumen del DAC es el de Windows: al soltarlo vuelve a como estaba (`GiveVolumeBack`).
- Los ajustes se escuchan solos: cambia `AppSettings` y el reproductor lo aplica. Lo de una salida, por `EditProfile`; su ecualizador, por `SetEq`.
- La ruta sale de `Signal.Touches`, que informa el motor. Un cambio nuevo en la señal va en `Engine::signalJson`, en `Touch` y en `SignalPath.Of`.
- **Cómo comprobarlo:** `windows/revisar.sh`, con `PlayerTests.cs` (arranque, volumen, órdenes, salidas, la siguiente y miles de órdenes al azar), `SoundTests.cs` (ecualizador, ruta, copias) y las de la cola, contra un modelo. El motor de mentira y el reloj están en `PlayerRig.cs`. Para buscar un error raro, sube la cantidad de semillas de `RandomOrdersNeverBreakTheRules`. El sonido de verdad lo mide GitHub (`windows/ci/medir.ps1`) y el Q11, solo el usuario.
