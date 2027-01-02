# Windows

La app de Windows, en C# con WinUI 3 compilada a nativo (D-281). **Este es el único archivo que hay que abrir primero**: dice a cuál ir según el cambio. Funciona igual que el [mapa de Android](README.md).

1. Busca el cambio en «Si quieres cambiar…» y abre solo ese archivo.
2. En su tabla, abre el código en la línea indicada. Si no coincide, busca el nombre de la columna «Símbolo».
3. Lee «Antes de tocar» al final de ese archivo.

Cómo se trabaja: [`COMO-SE-CONSTRUYE.md`](../windows/COMO-SE-CONSTRUYE.md). En qué va: [`ESTADO.md`](../windows/ESTADO.md). Cómo se comporta cada función: el código de Android, por su [mapa](README.md).

## Si quieres cambiar…

| Qué | Ve a |
|---|---|
| El aspecto de una pantalla: colores, medidas, textos, comportamiento | [Maqueta](windows-maqueta.md), que manda, y después [Pantallas](windows-pantallas.md) |
| Una pantalla: Canciones, Álbumes, un álbum, una playlist, Diagnóstico | [Pantallas](windows-pantallas.md) |
| La ventana, la barra de título, el buscador, el menú lateral, el reproductor de abajo, la barra de estado o el panel Sonando | [Marco](windows-marco.md#ventana-y-marco) |
| Reproduciendo, la cola o la ruta que se ve | [Marco: Reproduciendo](windows-marco.md#reproduciendo) |
| El panel de sonido, las salidas, la página de un DAC, el ecualizador o AutoEQ | [Sonido](windows-sonido.md) |
| Una página de Ajustes, o sus secciones | [Sonido y ajustes](windows-sonido.md#ajustes) |
| La calidad de la cola, o la copia fijada en una playlist | [Sonido: qué copia suena](windows-sonido.md#qué-copia-suena) |
| Volver y adelante, lo que recuerda cada pantalla | [Marco: navegación](windows-marco.md#navegación) |
| Lo que hace un botón, un menú o una tecla | [Marco: acciones](windows-marco.md#acciones) |
| Un botón, una fila de ajustes, un campo, los colores, los íconos o la letra | [Piezas](windows-piezas.md) |
| La tabla de canciones, sus columnas, la selección, una cuadrícula o las portadas | [Piezas: listas](windows-piezas.md#listas) |
| Un menú, un panel que flota, un diálogo o un aviso con Deshacer | [Piezas: lo que flota](windows-piezas.md#lo-que-flota) |
| Un texto o una traducción; cómo se escribe un número, un tamaño o una fecha | [Base: textos](windows-base.md#textos) |
| Un ajuste o su valor inicial | [Base: ajustes](windows-base.md#ajustes-y-credenciales) |
| Cómo se guardan las contraseñas y los tokens | [Base: credenciales](windows-base.md#ajustes-y-credenciales) |
| Cómo abre y cierra la app, o lo que se le puede pedir por línea de comandos | [Base: arranque](windows-base.md#arranque) |
| El registro, lo que se tapa, el informe o el aviso de que se cerró sola | [Base: diagnóstico](windows-base.md#diagnóstico) |
| Qué se lee de una carpeta: el escaneo, las etiquetas, las portadas, los cambios que llegan solos | [La biblioteca por dentro](windows-biblioteca-datos.md) |
| Cómo se juntan las copias en canciones, álbumes y artistas | [La biblioteca por dentro: agrupar](windows-biblioteca-datos.md#agrupar) |
| Agregar, actualizar o quitar una fuente, y la pantalla Fuentes | [Pantallas: Fuentes](windows-pantallas.md#fuentes) |
| Una tabla, una consulta, una migración, buscar sin tildes | [Datos](windows-datos.md) |
| Los datos de ejemplo de `--muestra` | [Datos: muestra](windows-datos.md#biblioteca-de-muestra) |
| Reproducir, pausar, la cola, aleatorio, repetir, retomar al abrir | [Reproductor: cola](windows-reproductor.md#cola-y-controles) |
| Una canción que no abre, se corta o no se encadena | [Reproductor: del archivo a la salida](windows-reproductor.md#del-archivo-a-la-salida) |
| Por dentro: las salidas, el exclusivo, el volumen, el ecualizador, ReplayGain o lo que dice la ruta | [Reproductor: salidas y sonido](windows-reproductor.md#salidas-volumen-y-sonido) |
| Qué copia suena | [Reproductor](windows-reproductor.md#del-archivo-a-la-salida) |
| WASAPI, los formatos del DAC, los avisos de dispositivos o la DLL | [Motor](windows-motor.md) |
| Compilar, las pruebas, GitHub, las capturas o el instalador | [Pruebas y compilación](windows-pruebas.md) |

## Cambios frecuentes

| Cambio | Pasos |
|---|---|
| Un texto | [Cómo agregar un texto](windows-base.md#cómo-agregar-un-texto) |
| Un ajuste | [Cómo agregar un ajuste](windows-base.md#cómo-agregar-un-ajuste) |
| Una tabla o una columna | [Cómo cambiar la base](windows-datos.md#cómo-cambiar-la-base) |
| Una consulta | [Cómo agregar una consulta](windows-datos.md#cómo-agregar-una-consulta) |
| Una página | [Cómo agregar una página](windows-pantallas.md#cómo-agregar-una-página) |
| Una página de Ajustes | [Cómo agregar una página de Ajustes](windows-sonido.md#cómo-agregar-una-página-de-ajustes) |
| Una pieza | [Cómo agregar una pieza](windows-piezas.md#cómo-agregar-una-pieza) |
| Una acción | [Cómo agregar una acción](windows-marco.md#cómo-agregar-una-acción) |
| Un atajo | [Cómo agregar un atajo](windows-marco.md#cómo-agregar-un-atajo) |
| Una función del motor | [Antes de tocar](windows-motor.md#antes-de-tocar) |
| Un tipo de fuente nuevo | [Cómo agregar un tipo de fuente](windows-biblioteca-datos.md#cómo-agregar-un-tipo-de-fuente) |
| Una fuente que suena | [Cómo agregar una fuente que suena](windows-reproductor.md#cómo-agregar-una-fuente-que-suena) |
| Anotar un error y mostrar su código | [Cómo anotar algo](windows-base.md#cómo-anotar-algo) |

## Estructura

| Proyecto | Qué contiene | Depende de |
|---|---|---|
| `windows/Nimbeat.Core` | Todo lo que no es pantalla ni Windows: `Texts`, `Settings`, `Diagnostics`, `Data`, `Tags`, `Scan`, `Library`, `Navigation`, `Player` (el reproductor entero), `Sample`. Compila y se prueba en Linux | |
| `windows/Nimbeat` | `Nimbeat.exe`: `Ui` (`Pages` pantallas, `Frame` marco, `Now` Reproduciendo, `Pieces` piezas comunes), `Engine` (puente con el motor), `Player` (lo que une el reproductor con la app) y `Shell` (arranque y Windows) | `Nimbeat.Core`, `engine` |
| `windows/Nimbeat.Core.Tests` | Pruebas del núcleo | `Nimbeat.Core` |
| `engine/` | El motor en C++, compartido con Android; su puerta en C es `capi/` | |

`Program.Main` crea un solo `Services` (carpetas, ajustes, credenciales, base, fuentes y marca de sesión), que vive mientras vive la app. `MainWindow` crea un solo `Hub` con el reproductor, el historial, las acciones, los avisos y los diálogos: cada pantalla lo recibe en su constructor.

**Al tocar una canción:**

1. La fila llama a `Acts.PlaySongs` con toda la lista y su posición, igual que el menú o el teclado.
2. `Playback.PlayAsync` elige la copia de cada una (`CopyChooser`) y le da la cola a `MusicPlayer.PlayAll`.
3. `MusicPlayer` espera su turno, abre el archivo por su fuente (`SongLoader`) y se lo entrega al motor (`nb_open_path`), fuera del hilo de la interfaz.
4. Elige el modo de la salida y la abre callada (`nb_pause`, `nb_start`), aplica el volumen y recién ahí suelta la música.
5. El motor decodifica, procesa y alimenta el DAC en su propio hilo.
6. `PollAsync` lee lo que informa el motor 4 veces por segundo (`nb_stats`), le entrega la siguiente y avisa con `Changed` al reproductor de abajo, al panel Sonando y a la barra de estado.
7. `SignalPath.Of` arma con eso la ruta de señal que se ve en pantalla, y `PlayerStore` guarda el punto y el historial.

**Al agregar una carpeta:**

1. El menú Archivo, el + de Fuentes o soltarla en la ventana llaman a `Acts.AddFoldersAsync`, y esa a `MusicLibrary.AddFolderAsync`.
2. `Scanner` lista la carpeta (`LocalFolder`), la compara con lo guardado y lee las etiquetas de lo nuevo (`AudioTagReader`), varios archivos a la vez.
3. `Librarian` las junta en canciones, álbumes y artistas, y `ArtStore` guarda las portadas.
4. La base avisa (`LibraryDatabase.Changed`) y las pantallas se ponen al día; el avance llega por `LibraryData.SourcesMoved`.
5. Desde ahí, `FolderWatch` avisa de cada cambio y se vuelve a escanear solo.

## Cómo se mantiene

Igual que el de Android: quien agrega, mueve o quita código actualiza su fila en el mismo commit y corre `python3 docs/mapa/lineas.py`; con `--revisar` tiene que dar 0 errores y ningún aviso de archivo de `windows/` sin nombrar. Un área nueva tiene su propio `windows-….md` y su fila aquí.
