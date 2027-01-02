# Windows

**Qué hace:** la app de Windows, en C# con WinUI 3 compilada a nativo (D-281). Hoy es **Nimbeat Lab**, la prueba técnica W0: [plan y metas](../windows/PLAN-W0.md).

Rutas base: `windows/` (la app) y `engine/src/main/cpp/` (el motor, compartido con Android: [Motor](motor.md)).

## App

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Arranque y opciones de la línea de comandos | `Nimbeat.Lab/Program.cs` | `App`, `Options` | 77-111, 47-74 |
| Ventana, tema, menú, atajos, abrir y arrastrar archivos | `MainWindow.cs` | `MainWindow`, `UseTheme`, `Menu`, `PickAsync` | 17-216, 89-97, 129-147, 149-161 |
| Pantalla Reproduciendo | `PlayingPage.cs` | `PlayingPage`, `BuildControls`, `Refresh` | 14-355, 99-145, 280-298 |
| Panel izquierdo: portada, cola o ruta | `PlayingPage.cs` | `CoverView`, `QueueView`, `PathView`, `EmptyView` | 214-225, 239-251, 253-276, 227-237 |
| Panel de sonido y prueba | `SoundPanel.cs` | `SoundPanel`, `LoadAsync`, `Apply` | 11-122, 66-81, 83-88 |
| Lista de 10.000 y medición del desplazamiento | `ListPage.cs` | `LoadAsync`, `MeasureAsync` | 56, 88-114 |
| Lista virtualizada | `SongRows.cs` | `SongRows`, `NewRow` | 14-105, 41-53 |
| Colores de Ambient y los que salen de la portada | `Ambient.cs` | `Ambient.Use`, `CoverColors`, `Hsl` | 46-61, 97-175, 178-213 |
| Botones, vidrio, barras, sombra y fondo de color | `Ui/Controls.cs` | `Glass`, `Floating`, `Bar`, `Shadow`, `MeshBackground` | 24-32, 88-105, 108-125, 128-148, 170-202 |
| Portadas | `Covers.cs` | `LoadAsync`, `Sample`, `GenerateAsync` | 15-34, 37-48, 52-87 |
| Íconos | `Ui/Icons.cs` | `Icons` | 9-49 |
| Cola, reproducir, saltar y cambiar de salida | `LabPlayer.cs` | `OpenAsync`, `PlayAsync`, `SetOutputAsync`, `Poll` | 63-70, 93-111, 140-146, 221-269 |
| Ruta de señal | `SignalPath.cs` | `SignalPath.Of` | 16-41 |
| Mediciones e informe | `Report.cs` | `Report.Text`, `Memory` | 35-54, 60-65 |
| Hablar con el motor | `AudioEngine.cs` | `AudioEngine`, `Wrap` | 21-120, 94-100 |
| Funciones de la DLL | `Engine/Native.cs` | `Native` | 6-40 |
| Datos que informa el motor | `EngineStats.cs` | `EngineStats`, `SongFormat` | 20-34, 6-17 |
| Red lenta simulada | `SongSource.cs` | `SlowSource` | 21-90 |
| Versión, paquetes y archivos incluidos | `Nimbeat.Lab.csproj` | `<Version>`, `PackageReference` | 7, 37 |

## Motor en Windows

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo que la app le puede pedir | `capi/nimbeat.h` | `nb_source`, `nb_start` | 22-27, 49 |
| Cómo lo hace el motor | `capi/capi.cpp` | `nb_start`, `nb_stats` | 111-140, 160-173 |
| Leer una canción que va llegando | `capi/capi.cpp` | `AppSource` | 41-52 |
| Abrir un archivo por su ruta | `FileSource.cpp` | `HandleSource`, `pathSource` | 31-50, 82-91 |
| Lista de dispositivos | `WasapiOutput.cpp` | `wasapiDevicesJson` | 167-187 |
| Frecuencias que acepta un DAC | `WasapiOutput.cpp` | `wasapiCaps` | 189-225 |
| Formatos en exclusivo, por preferencia | `WasapiOutput.cpp` | `kUpTo24[]`, `kUpTo32[]` | 109, 110 |
| Abrir y alimentar el DAC | `WasapiOutput.cpp` | `WasapiOutput::start`, `WasapiOutput::run` | 227-250, 278-410 |
| Mensajes de error de WASAPI | `WasapiOutput.cpp` | `textOf`, `reasonOf` | 143-152, 132-141 |
| Salida sin sonido, para pruebas | `SilentOutput.cpp` | `SilentOutput::loop` | 12-22 |
| Título, artista y portada de un archivo | `Tags.cpp` | `readTags` | 28-60 |

`Output.h`, `WasapiOutput.h`, `SilentOutput.h` y `Tags.h` tienen las declaraciones.

## Compilar y probar

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Compilar la DLL del motor desde Linux | `engine/windows.sh` | `FILES=(` | 22 |
| Pruebas de la DLL | `capi_tests.cpp` | `testLossless`, `testSlowSource`, `testOutput` | 73-83, 103-125, 189-213 |
| Ver desde Linux si el C# compila | `windows/revisar.sh` | `dotnet build` | 14 |
| Compilación en GitHub | `.github/workflows/windows.yml` | `name: Windows` | 1 |
| Repetir las pruebas de sonido, también desconectando el dispositivo | `windows/ci/repetir-motor.ps1` | `$Desconectar` | 5 |
| Audio virtual para GitHub | `windows/ci/audio-virtual.ps1` | `$driver` | 7 |
| Medición automática | `windows/ci/medir.ps1` | `$Report` | 2 |
| Capturas automáticas | `windows/ci/capturas.ps1` | `$screen` | 22 |
| Ver dónde se cayó la app | `windows/ci/depurar.ps1` | `$cdb` | 4 |
| Instalador | `windows/instalador.iss` | `[Setup]` | 3 |

Primero, una vez: `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`.

## Maqueta

La maqueta navegable de la fase W1: todas las pantallas de escritorio con su aspecto final, en HTML, CSS y JavaScript sin compilar. Se abre [`index.html`](../windows/maqueta/index.html) en el navegador. Está aprobada (D-351) y manda sobre el aspecto de la app. La Biblioteca se divide en Mi música y Streaming (D-352, D-353).

Ruta base: `docs/windows/maqueta/codigo/`. Cada pantalla tiene un nombre en el `#` de la dirección; la lista completa es `SCREENS`, en `maqueta.js`.

| Pantalla | Archivo | Símbolo | Línea |
|---|---|---|---|
| Barra de afuera, índice de pantallas, tamaños y nombre en el # | `codigo/maqueta.js` | `const SCREENS`, `const SIZES`, `function drawBar`, `function whereAmI` | 42, 4, 101, 86 |
| Barra de título, buscador, menú lateral, reproductor y barra de estado | `codigo/marco.js` | `function titleBar`, `function sidebar`, `function playerBar`, `function statusBar` | 137, 166, 191, 221 |
| Panel «Sonando»: cola, letra y ruta al lado de la página | `codigo/marco.js` | `function nowPanel` | 232 |
| Medidas según el ancho de la ventana: menú angosto, panel y lugar para la página | `codigo/marco.js` | `const slim`, `const panelOpen`, `const room` | 21, 24, 26 |
| Navegar, volver al lugar exacto (carpeta, búsqueda, filtro, foco, Reproduciendo), terminar una pantalla de paso, sacar del historial lo borrado y dibujar | `codigo/marco.js` | `function go(`, `function complete(`, `function arrive(`, `function keepSearch(`, `function finish(`, `function back(`, `function moveTo(`, `function dropFromHistory(`, `function draw(`, `function paint(` | 66, 38, 45, 53, 87, 93, 101, 120, 287, 247 |
| Paneles que no caben: fila entera y flecha de «hay más» | `codigo/marco.js` | `function fitPanels(`, `const showMore` | 400, 427 |
| El foco, después de dibujar: su control, su fila o el más cercano | `codigo/marco.js` | `function focusKey(`, `function sameSpot(`, `const nearSpot` | 264, 277, 275 |
| Qué cuenta la barra de estado | `codigo/marco.js` | `function counted(`, `function statusBar(` | 203, 221 |
| Teclado en listas y cuadrículas | `codigo/marco.js` | `function rove(`, `function nextTile(` | 368, 386 |
| Menús Archivo, Reproducción, Ver y Ayuda | `codigo/menus.js` | `const MENUS`, `const MENU_DO`, `FLY["menu-archivo"]`, `FLY["menu-todo"]` | 125, 126, 132, 142 |
| Inicio, «Ver todo» e historial (de 100 en 100, con lo que ya no está) | `codigo/inicio.js` | `PAGES.inicio`, `PAGES.agregados`, `PAGES.redescubrir`, `PAGES.historial`, `function playedAt(` | 18, 38, 42, 60, 48 |
| Mi música: vistas, filtros y selección. `LIBRARY` dibuja también las pestañas de Streaming, con `part` | `codigo/biblioteca.js` | `function library(`, `const LIBRARY`, `const filterBar`, `const orderBar`, `function albumTable(`, `function albumGroups(`, `const selectionBar` | 45, 58, 36, 38, 84, 92, 23 |
| Streaming (D-352): la página «Tidal», sus pestañas, la primera carga, la pausa y sin cuenta | `codigo/tidal.js` | `PAGES.streaming`, `function loadCard(`, `const loadPaused`, `const connectTidal`, `const tidalNothing` | 17, 5, 10, 13, 15 |
| → qué es de cada parte y cuánto hay | `codigo/estado.js` | `const isOwn`, `const inStreaming`, `const ownSources`, `const partOf`, `const inFilter`, `const tidalAlbums` | 90, 91, 87, 93, 149, 102 |
| → las playlists de cada parte | `codigo/playlists.js` | `const ownLists`, `const streamLists` | 5, 6 |
| → «También en Mi música» | `codigo/piezas.js` | `const alsoMine` | 150 |
| → cómo avanza la primera carga | `codigo/acciones.js` | `function firstLoad(` | 166 |
| Carpetas, álbum y artista | `codigo/biblioteca.js` | `function folders(`, `PAGES.album`, `PAGES.artista`, `function artistBody(`, `const copyCards` | 117, 152, 178, 171, 146 |
| Tabla de canciones: columnas que se eligen, se ajustan y se van si no caben | `codigo/piezas.js` | `const COLS`, `function fitCols(`, `function songTable(` | 101, 110, 123 |
| Discos de un álbum, tamaño de una canción y canciones de una carpeta | `codigo/biblioteca.js` | `const trackOf`, `const sizeOf`, `const folderSongs`, `function folderSpot(` | 140, 144, 115, 110 |
| Playlists: ver, editar, revisar y actualizar | `codigo/playlists.js` | `function playlistTable(`, `function playlistPage(`, `PAGES["playlist-editar"]`, `function reviewTable(`, `PAGES["revisar-coincidencias"]`, `PAGES["actualizar-enlace"]` | 18, 31, 44, 56, 60, 71 |
| Catálogo de Tidal | `codigo/tidal.js` | `const tidalCatalog`, `PAGES["tidal-album"]`, `PAGES["tidal-artista"]`, `PAGES["tidal-mix"]` | 35, 45, 54, 62 |
| Buscar: lo que cae del buscador, la página de resultados, sus grupos y dónde se busca | `codigo/buscar.js` | `function findList(`, `PAGES.buscar`, `function results(`, `function foundGroup(`, `const scopeChips`, `const scopes`, `function topResult(` | 42, 64, 14, 59, 9, 6, 34 |
| Reproduciendo, cola, ruta de señal y nada sonando | `codigo/reproduciendo.js` | `function playerView(`, `function summary(`, `function queuePanel(`, `function pathPanel(`, `PLAYER["nada-sonando"]` | 19, 26, 49, 66, 39 |
| Letras: panel, buscar, editar y sincronizar | `codigo/letras.js` | `function lyricsPanel(`, `const lyrTool`, `PLAYER["letra-buscar"]`, `PLAYER["letra-editar"]`, `PLAYER["letra-sincronizar"]` | 6, 41, 42, 50, 54 |
| Qué copia suena en la cola, y la regla de cada playlist | `codigo/estado.js` | `function queueCopy(`, `function copyOrder(` | 129, 115 |
| Con qué frecuencia y formato sale lo que suena: el único cálculo, igual al del motor. DoP y volumen fijo | `codigo/estado.js` | `function wire(`, `function pickRate(`, `const pcmRateForDsd`, `const sendsDop`, `const volumeFixed` | 226, 214, 210, 235, 237 |
| Panel de Sonido, salidas por tipo y página de cada una | `codigo/sonido.js` | `FLY.sonido`, `PAGES.salidas`, `function outputKind(`, `PAGES.salida `, `DIALOG["ayuda-dac"]` | 12, 41, 36, 52, 70 |
| Ecualizador, presets y AutoEQ | `codigo/sonido.js` | `PAGES.ecualizador`, `function applyPreset(`, `const presetFrom`, `function response(`, `PAGES.autoeq` | 105, 100, 98, 80, 121 |
| Ajustes: marco, buscador y resumen | `codigo/ajustes.js` | `function settingsPage(`, `function settingsFound(`, `PAGES.tu`, `const SETTINGS_INDEX` | 39, 33, 46, 11 |
| Páginas de ajustes | `codigo/ajustes.js` | `settings("ajustes-reproduccion"`, `settings("ajustes-biblioteca"`, `settings("ajustes-almacenamiento"`, `settings("ajustes-letras"`, `settings("ajustes-apariencia"`, `settings("ajustes-windows"`, `settings("ajustes-avanzado"`, `settings("ajustes-acerca"` | 61, 65, 71, 78, 84, 89, 101, 124 |
| Diagnóstico, licencias, atajos y archivos asociados | `codigo/ajustes.js` | `PAGES.diagnostico`, `PAGES.licencias`, `DIALOG.atajos`, `DIALOG["archivos-asociados"]` | 120, 128, 99, 94 |
| Música descargada | `codigo/descargas.js` | `PAGES.descargas`, `DIALOG.convertir` | 15, 26 |
| Fuentes: lista, página de una y quitarla | `codigo/fuentes.js` | `PAGES.fuentes`, `PAGES.fuente `, `DIALOG["quitar-fuente"]` | 21, 39, 53 |
| Página de Tidal dentro de la ventana, elegir servidor y lo que no se sincronizó | `codigo/fuentes.js` | `DIALOG["conectar-tidal-web"]`, `DIALOG["elegir-servidor"]`, `DIALOG["tidal-no-sincronizado"]` | 97, 35, 59 |
| Agregar y conectar una fuente | `codigo/fuentes.js` | `DIALOG["agregar-fuente"]`, `const serverDialog`, `const networkDialog`, `DIALOG["huella-servidor"]`, `DIALOG["conectar-tidal"]` | 32, 79, 87, 93, 95 |
| Asistente de primer inicio | `codigo/asistente.js` | `function setupView(`, `const WIZARD` | 8, 18 |
| Bandeja, miniatura, panel multimedia, Explorador y soltar archivos | `codigo/windows.js` | `const SHELL`, `const dropView` | 10, 19 |
| Menús, paneles que flotan, avisos y diálogos de canciones y playlists | `codigo/menus.js` | `FLY["menu-cancion"]`, `FLY["menu-carpeta"]`, `FLY["menu-mix"]`, `FLY.columnas`, `function openFly(`, `function placeSnack(`, `function drawFlies(`, `function drawDialog(`, `DIALOG.informacion`, `DIALOG.vincular`, `DIALOG.importar ` | 98, 111, 112, 90, 4, 53, 20, 65, 148, 184, 188 |
| Calidad de la cola, fijar una copia y orden propio | `codigo/menus.js` | `DIALOG["calidad-cola"]`, `DIALOG["fijar-copia"]`, `const sourceOrder`, `FLY["menu-cola"]` | 174, 179, 171, 87 |
| Selección que sigue a sus canciones | `codigo/piezas.js` | `function keepSelection(` | 85 |
| Piezas: portada, listas en columnas, filas de ajustes, nube | `codigo/piezas.js` | `const albumTile`, `const columns`, `const rowSeg`, `const rowSwitch`, `const CHOICES`, `function cloud(` | 151, 37, 59, 62, 67, 158 |
| Qué hace cada botón, atajos, selección y arrastre | `codigo/acciones.js` | `Object.assign(ACT`, `function keys(`, `function select(`, `const REORDER` | 9, 430, 194, 245 |
| Teclas del buscador y ancho de las columnas con el mouse | `codigo/acciones.js` | `function findKeys(`, `function findEvents(`, `function sizeStart(` | 497, 387, 509 |
| Cambiar las canciones de una playlist (cantidad, calidades y corazones) e importar | `codigo/acciones.js` | `function editSongs(`, `const mixOf`, `function importList(` | 123, 119, 131 |
| Conectar una fuente, primer inicio y salir del asistente | `codigo/acciones.js` | `function connectSource(`, `function newSource(`, `function firstRun(` | 147, 140, 179 |
| Estado, colores de la portada y ruta de señal | `codigo/estado.js` | `const S =`, `function meshes(`, `function signalPath(` | 9, 57, 240 |
| Todos los textos, en español e inglés | `codigo/textos.js` | `const TX` | 3 |
| Datos inventados | `codigo/datos.js` | `const ALBUMS`, `const SOURCES`, `const OUTPUTS`, `const HISTORY`, `const IMPORTS`, `const PRESETS` | 30, 4, 177, 148, 127, 189 |
| Íconos y portadas dibujadas | `codigo/iconos.js` | `const ICONS`, `const COVERS` | 2, 68 |
| Prueba de todas las pantallas (lo que se ve y su contraste) y de uso | `pruebas/probar.js` | `function inspect(`, `function textBoxes(`, `async function readAll(`, `async function screens(`, `async function use(` | 28, 134, 229, 244, 279 |
| Capturas de referencia de la maqueta aprobada | `maqueta/pruebas/referencia.js` | `const shoot = ` | 10 |

Los estilos están en `docs/windows/maqueta/estilos/`: `base.css` (colores, letra y piezas), `marco.css` (la ventana, menús y diálogos), `tablas.css`, `pantallas.css`, `reproduciendo.css` y `maqueta.css` (la barra de afuera).

- Equivalencias con WinUI: [`WINUI.md`](../windows/maqueta/WINUI.md). Funciones I-01 a I-85: [`INVENTARIO.md`](../windows/maqueta/INVENTARIO.md).
- Capturas en `docs/windows/maqueta/referencia/`. En las de diálogos, detrás del velo todavía se ve el menú lateral anterior a D-352: manda el de las demás.
- Una pantalla nueva se agrega en `PAGES`, `DIALOG`, `FLY` o `PLAYER`, en `SCREENS`, y sus textos en `TX`, con su nombre `p_…`.
- **Cómo comprobarlo:** `node docs/windows/maqueta/pruebas/probar.js`. Con `--capturas carpeta` guarda además las capturas de referencia; con `--solo=ruta,cola`, `--prueba=W1-30`, `--rapido` o `--parte=1/3` revisa menos.

## Antes de tocar

- La interfaz se escribe en C#, sin XAML. Los colores son pinceles compartidos (`Ambient.Player` y `Ambient.App`) que cambian solos con el tema y la portada: no crees un pincel con un color fijo.
- Todo lo que puede esperar (abrir, saltar, cambiar de salida) pasa por `LabPlayer.RunAsync`, de a una orden por vez. La interfaz solo lee `Stats`.
- Una función nueva de la DLL va en `capi/nimbeat.h`, `capi/capi.cpp`, `Engine/Native.cs` y `AudioEngine.cs`.
- Un archivo `.cpp` nuevo se agrega a `FILES` en `engine/windows.sh`. Si también lo usa Android, además en `engine/src/main/cpp/CMakeLists.txt`.
- `nb_source.read` corre en el hilo que decodifica y puede esperar a la red. `nb_stop` espera a que termine: la app debe cancelar la descarga antes.
- **Cómo comprobarlo:** `engine/windows.sh prueba` y, en Windows, `capi_tests.exe prueba --compartido --exclusivo`. GitHub lo hace en cada push con un dispositivo virtual; el Q11 solo se prueba en el PC del usuario.
