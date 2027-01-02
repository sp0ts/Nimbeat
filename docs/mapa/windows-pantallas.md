# Windows: pantallas

[Volver al índice de Windows](windows.md)

**Qué hace:** cada pantalla de la app. Lo que las rodea está en [Marco y acciones](windows-marco.md) y con qué se dibujan, en [Piezas](windows-piezas.md). El aspecto lo manda la [maqueta](windows-maqueta.md).

Ruta base: `windows/Nimbeat/Ui/`. Se escribe en C#, sin XAML (D-285).

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **La lista de pantallas** y sus estados para las capturas | `Ui/Pages.cs` | `Pages`, `PageEntry`, `PageState` | 23-82, 17, 12 |
| Lo que toda pantalla hace: cargar, recordar dónde estaba, volver igual, su cuenta en la barra de estado | `Ui/Page.cs` | `Page`, `LoadAsync`, `Keep`, `Save`, `Restore`, `Crumbs` | 16-109, 50, 65, 72-79, 81-88, 99-108 |
| Mi música, lo común: título, filtros, orden, vista y cuerpo | `Pages/LibraryPage.cs` | `LibraryPage`, `ShowAsync`, `Put`, `DrawBar`, `OpenFilters`, `OpenSort`, `Nothing` | 16-216, 40, 89-96, 131-154, 174-198, 201-209, 111-123 |
| La barra de lo elegido | `Pages/LibraryPage.cs` | `SelectionBar` | 219-248 |
| Canciones | `Pages/SongsPage.cs` | `SongsPage`, `ShowManyAsync` | 12-66, 56-65 |
| Álbumes, en cuadrícula o en lista | `Pages/AlbumsPage.cs` | `AlbumsPage` | 11-34 |
| Álbumes en cualquier pantalla: la tarjeta, la lista y lo que se hace con ellos | `Pages/AlbumsPage.cs` | `Albums.Item`, `Albums.Make` | 39-50, 54-59 |
| Un álbum, con sus discos | `Pages/AlbumPage.cs` | `AlbumPage` | 14-75 |
| La cabecera con portada de un álbum o una playlist | `Pages/AlbumPage.cs` | `Hero.Make` | 80-90 |
| Una playlist y Me gusta: mover, quitar y borrar con Deshacer | `Pages/PlaylistPage.cs` | `PlaylistPage`, `ReorderAsync`, `DeleteAsync` | 15-147, 115-127, 136-146 |
| Ajustes, las salidas, el ecualizador y AutoEQ | `Pages/SettingsPage.cs` | `SettingsPage`: todas están en [Sonido y ajustes](windows-sonido.md) | 14-100 |
| Diagnóstico | `Pages/DiagnosticsPage.cs` | `DiagnosticsPage`, `SaveAsync`, `ShowLog` | 14-94, 69-80, 47-56 |
| El recorrido con música de verdad, y la fuente que se queda leyendo para la captura | `Ui/TourLibrary.cs` | `TourLibrary.RunAsync`, `TourLibrary.Reading` | 55-222, 23-31 |
| Recorrido automático, sus tamaños y las capturas | `Ui/Tour.cs` | `Tour.RunAsync`, `ShowAsync`, `ComeBackAsync`, `CheckAsync`, `Capture` | 99-160, 59-79, 163-183, 209-220, 223-245 |

## Fuentes

Ruta base: `windows/Nimbeat/Ui/`. Lo que pasa por dentro está en [La biblioteca por dentro](windows-biblioteca-datos.md).

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Fuentes: la nube, la tabla con su estado y agregar otra | `Pages/SourcesPage.cs` | `SourcesPage` | 15-131 |
| Todavía no hay música: por dónde empezar | `Pages/SourcesPage.cs` | `SourcesPage.Empty` | 67-74 |
| Una fuente: sus datos, sus opciones, lo último que llegó y quitarla | `Pages/SourcePage.cs` | `SourcePage`, `SourcePage.Options`, `MoveAsync` | 15-150, 104-115, 128-132 |
| **Los tipos de fuente:** ícono, nombre y cómo se conecta cada uno | `Pieces/SourceLook.cs` | `SourceLook.Types`, `SourceType` | 19, 13 |
| En qué está una fuente, en palabras y en un punto; su aviso y su menú | `Pieces/SourceLook.cs` | `SourceLook.Of`, `SourceLook.Dot`, `SourceLook.Banner`, `SourceLook.Menu` | 40-57, 60-66, 69-77, 80 |
| Agregar, actualizar y quitar, con sus diálogos | `Pieces/SourceLook.cs` | `SourceLook.AddAsync`, `SourceLook.Update`, `SourceLook.RemoveAsync` | 115-126, 96-100, 103-112 |
| Elegir una carpeta del PC | `Pieces/FolderDialog.cs` | `FolderDialog`, `PickAsync`, `MusicFolder`, `CountAsync` | 18-156, 61-70, 52, 143-155 |
| Agregar carpetas: soltadas, elegidas o la de un archivo | `Ui/Acts.cs` | `AddFoldersAsync` | 163-172 |

**Para que se pueda agregar otro tipo de fuente:** su `Connect` en `SourceLook.Types`. Con eso aparece en el menú Archivo, en el botón + de Fuentes, en la pantalla Fuentes y en la biblioteca vacía; con dos o más, primero se elige cuál. Lo propio de su página es una fila más en `SourcePage.Options`.

El avance llega por `hub.Library.SourcesMoved`, unas pocas veces por segundo, y solo cambia textos en su lugar. `SourcesChanged` es otra cosa: cambiaron las fuentes y hay que volver a dibujar.

## Cómo agregar una página

1. Su clase en `Ui/Pages/`, que hereda de `Page` (o de `LibraryPage`, si es una parte de Mi música), con los textos de `Tx`:

   ```csharp
   internal sealed partial class HistoryPage(Hub hub, Place place) : Page(hub, place)
   {
       protected override async Task LoadAsync()   // se llama al abrirla; lo que falle se ve en la pantalla, con su código
       {
           var plays = await (await Hub.App.Library).ReadAsync(s => s.History.Page(100, 0));
           Content = Scroll(new StackPanel { … });  // lo que se desplaza vuelve solo a su lugar
           Say(Tx.plays_n(plays.Count));            // la cuenta de la barra de estado
       }
   }
   ```

2. **Una línea en `Pages.All`**, con el nombre que tiene en la maqueta. Con eso aparece en el menú lateral, en los menús y en los enlaces que ya la nombraban, responde a su atajo y entra al recorrido de GitHub en claro, oscuro e inglés. Si necesita un id, dile cuál abrir en `Sample`.
3. Sus estados que valga la pena mirar (algo elegido, un menú abierto, vacía), como `PageState` en la misma línea.
4. Lo que tiene que quedar igual al volver: una tabla o una cuadrícula, con `Keep`; un dato propio, con `Remember` y `Recall`.

## Antes de tocar

- Una pantalla se crea **cada vez** que se llega a ella, también al volver y al cambiar el idioma: su estado vive en `Place.Memory`, no en la clase.
- Se suscribe a los cambios en `Loaded` y se desuscribe en `Unloaded`.
- Nada espera en el hilo de la interfaz. Lo que se pide desde un botón va en `hub.Run(…)`, que anota y dice lo que falle.
- Un enlace a una pantalla que puede no existir se pone solo si `Pages.Has("…")`.
- **Cómo comprobarlo:** `windows/revisar.sh` dice si compila. WinUI no corre en Linux: las capturas salen de GitHub ([cómo bajarlas](windows-pruebas.md#github)) y se miran al lado de `docs/windows/maqueta/referencia/`.
