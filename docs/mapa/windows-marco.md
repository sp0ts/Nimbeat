# Windows: marco y acciones

[Volver al índice de Windows](windows.md)

**Qué hace:** la ventana y lo que siempre está a la vista (barra de título, menú lateral, panel Sonando, reproductor y barra de estado), ir de una pantalla a otra, y todo lo que se puede hacer desde un botón, un menú o el teclado.

Ruta base: `windows/Nimbeat/Ui/`.

## Ventana y marco

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que comparten el marco y las pantallas | `Ui/Hub.cs` | `Hub`, `Go`, `Run`, `Picked` | 32-98, 75-81, 87-92, 60-69 |
| Tamaño, lugar recordado, mínimo y zonas de la barra de título que reciben clics | `Ui/MainWindow.cs` | `SetUpWindow`, `Place`, `Remember`, `SetRegions` | 95-106, 109-122, 125-130, 141-157 |
| Tema, y los colores de la portada que suena | `Ui/MainWindow.cs` | `UseTheme`, `Recolor`, `ShowCoverOf` | 170-179, 182-189, 192-202 |
| Lo que pasa al abrir y al cerrar, y medir el desplazamiento | `Ui/MainWindow.cs` | `StartAsync`, `Leave`, `MeasureAsync` | 258-275, 279-287, 301-326 |
| Cortes por ancho, panel encima, mostrar la pantalla y Reproduciendo, Esc | `Frame/Frame.cs` | `FrameView`, `Arrange`, `Open`, `ShowOver`, `Escape` | 15-237, 102-122, 146-162, 173-190, 197-203 |
| Llevar canciones a una playlist con el mouse | `Frame/Frame.cs` | `Carry`, `EndCarry` | 211-218, 229-236 |
| Barra de título: marca, menús, Volver y Adelante | `Frame/TitleBar.cs` | `TitleBar`, `OpenMenu`, `Fit` | 14-111, 82-105, 66-74 |
| Buscador y lo que cae de él | `Frame/Finder.cs` | `Finder`, `DrawAsync` | 18-183, 116-168 |
| Menú lateral | `Frame/SideMenu.cs` | `SideMenu`, `Draw`, `PlaceOf`, `Target` | 18-239, 50-77, 196-206, 225-237 |
| El filtro de Mi música que comparten sus pantallas | `Frame/SideMenu.cs` | `Filter`, `Filter.Choose` | 245-269, 262-268 |
| Reproductor de abajo y el botón de la salida | `Frame/PlayerBar.cs` | `PlayerBar`, `Tick`, `SoundChip` | 13-177, 147-170, 180-218 |
| Barra de estado | `Frame/StatusBar.cs` | `StatusBar`, `Draw`, `Route` | 16-91, 59-74, 76-90 |
| Panel Sonando y sus pestañas | `Frame/NowPanel.cs` | `NowPanel`, `Tabs`, `Shape` | 13-131, 63, 107-130 |
| Soltar archivos del Explorador | `Frame/DropZones.cs` | `DropZones` | 12-54 |

## Navegación

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Un lugar: su pantalla, su id y lo que recuerda | `Navigation/History.cs` | `Place`, `Memory`, `Over` | 10-20, 13, 15 |
| Ir, terminar una pantalla de paso, volver, avanzar y sacar lo borrado | `Navigation/History.cs` | `Go`, `Finish`, `Back`, `Forward`, `Drop`, `ShowOver` | 44-54, 57-63, 66-70, 72, 93-104, 85-90 |

## Reproduciendo

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Sus vistas y pestañas | `Now/NowViews.cs` | `NowViews`, `Make)> Tabs` | 14-31, 22 |
| El panel de sonido y todo lo de las salidas | `Now/SoundPanel.cs` | `SoundPanel` | 13-89 |
| La vista entera, el resumen y «Nada sonando» | `Now/NowViews.cs` | `PlayingView`, `NowSummary`, `NothingView` | 34-116, 119-152, 155-199 |
| La cola: sus dos partes, arrastrar, teclado, quitar, su menú y guardarla | `Now/QueueList.cs` | `QueueList`, `QueueRow`, `EndMove`, `OnKey`, `OpenMenu`, `Options` | 17-220, 223-300, 204-211, 135-147, 176-181, 119-129 |
| La ruta de señal: puntos, aviso, resumen, pasos y qué significa cada nivel | `Now/PathList.cs` | `PathPieces`, `PathList`, `Step`, `Meanings` | 14-65, 68-154, 106-126, 130-150 |

## Acciones

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **Todo lo que se puede hacer** | `Ui/Acts.cs` | `Acts` | 22-370 |
| Una orden, su atajo y cómo se ve en un menú | `Ui/Command.cs` | `Command`, `Shortcut` | 40-53, 7-33 |
| Menús Archivo, Reproducción, Ver y Ayuda | `Ui/Acts.cs` | `Entries)> Bar` | 344 |
| Menú de una canción o de varias, y de un álbum | `Ui/Acts.cs` | `SongMenu`, `AlbumMenu`, `PlaylistChoices` | 288-308, 311-326, 278 |
| A continuación, agregar a la cola, aleatorio, repetir y elegir salida | `Ui/Acts.cs` | `PlayNext`, `Enqueue`, `Shuffle`, `Repeat`, `Outputs` | 184, 185, 84, 85, 141-146 |
| Me gusta, agregar a una playlist y crearla | `Ui/Acts.cs` | `Like`, `AddTo`, `NewPlaylistAsync` | 195-200, 222-241, 256-271 |
| Registrar los atajos | `Ui/MainWindow.cs` | `Press` | 209-216 |
| Lo que se ve de la biblioteca, en memoria hasta que cambie | `Ui/LibraryData.cs` | `LibraryData`, `Songs`, `Albums`, `OnChanged` | 18-122, 85, 86, 108-114 |

### Cómo agregar una acción

1. **Con canciones** (descargar): `Acts` ya tiene su lugar, en null. Se asigna donde vive la función, al crear `Hub`: `hub.Do.Download = songs => …`. Con eso aparece en el menú de clic derecho, en la barra de lo elegido, en el menú de un álbum y en el de una playlist.
2. **Una orden sin canciones** (actualizar todo): un `Command` con su texto, su ícono y lo que hace; con `On` si se enciende y `Enabled` si a veces no se puede. Si es nueva, además su propiedad y su línea en `Bar`.
3. Lo que se puede deshacer lo dice con `hub.Snack.Say(texto, deshacer)`.
4. Nunca se escribe dos veces: los botones llaman a la misma (`hub.Do.Next.Do`).

### Cómo agregar un atajo

`Keys = Shortcut.Ctrl(VirtualKey.X)` en su `Command`, y la orden en `Acts.WithKeys`. El menú lo muestra solo; en la lista de atajos va en `Of(…)` (`Pieces/ShortcutsDialog.cs`).

## Antes de tocar

- **Lo que no existe no se muestra:** una acción en null o una pantalla sin registrar no dejan rastro en menús, barras ni enlaces. No hace falta esconder nada a mano.
- El marco se vuelve a crear al cambiar el idioma o el tamaño del texto: lo que tiene que durar va en `Hub`, en los ajustes o en el historial.
- Los atajos no actúan con un diálogo o un menú abierto.
- Lo que la persona elige (panel, menú angosto) manda sobre el ancho; en una ventana angosta el panel se abre encima y se cierra al ir a otra pantalla.
- La barra de título, el reproductor y la barra de estado usan `Ambient.Bars`, no `Ambient.App`: con Reproduciendo abierto toman la tinta de la portada.
- **Cómo comprobarlo:** `NavigationTests.cs` para el historial, y las capturas de GitHub. El recorrido comprueba además que Volver deje la lista, la selección y el foco donde estaban.
