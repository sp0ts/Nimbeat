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
| Una pantalla, el menú, los botones comunes, los colores o los íconos de la app | [Pantallas](windows-pantallas.md) |
| Un texto o una traducción; cómo se escribe un número, un tamaño o una fecha | [Base: textos](windows-base.md#textos) |
| Un ajuste o su valor inicial | [Base: ajustes](windows-base.md#ajustes-y-credenciales) |
| Cómo se guardan las contraseñas y los tokens | [Base: credenciales](windows-base.md#ajustes-y-credenciales) |
| Cómo abre y cierra la app, o lo que se le puede pedir por línea de comandos | [Base: arranque](windows-base.md#arranque) |
| El registro, lo que se tapa, el informe o el aviso de que se cerró sola | [Base: diagnóstico](windows-base.md#diagnóstico) |
| Una tabla, una consulta, una migración, buscar sin tildes | [Datos](windows-datos.md) |
| Los datos de ejemplo de `--muestra` | [Datos: muestra](windows-datos.md#biblioteca-de-muestra) |
| Reproducir, la cola, la salida WASAPI o lo que se le pide al motor | [Motor y reproductor](windows-motor.md) |
| Compilar, las pruebas, GitHub, las capturas o el instalador | [Pruebas y compilación](windows-pruebas.md) |

## Cambios frecuentes

| Cambio | Pasos |
|---|---|
| Un texto | [Cómo agregar un texto](windows-base.md#cómo-agregar-un-texto) |
| Un ajuste | [Cómo agregar un ajuste](windows-base.md#cómo-agregar-un-ajuste) |
| Una tabla o una columna | [Cómo cambiar la base](windows-datos.md#cómo-cambiar-la-base) |
| Una consulta | [Cómo agregar una consulta](windows-datos.md#cómo-agregar-una-consulta) |
| Una pantalla | [Cómo agregar una pantalla](windows-pantallas.md#cómo-agregar-una-pantalla) |
| Una función del motor | [Antes de tocar](windows-motor.md#antes-de-tocar) |
| Anotar un error y mostrar su código | [Cómo anotar algo](windows-base.md#cómo-anotar-algo) |

## Estructura

| Proyecto | Qué contiene | Depende de |
|---|---|---|
| `windows/Nimbeat.Core` | Todo lo que no es pantalla ni Windows: `Texts`, `Settings`, `Diagnostics`, `Data`, `Library`, `Player`, `Sample`. Compila y se prueba en Linux | |
| `windows/Nimbeat` | `Nimbeat.exe`: `Ui` (pantallas), `Engine` (puente con el motor), `Player` (reproductor provisional) y `Shell` (arranque y Windows) | `Nimbeat.Core`, `engine` |
| `windows/Nimbeat.Core.Tests` | Pruebas del núcleo | `Nimbeat.Core` |
| `engine/` | El motor en C++, compartido con Android; su puerta en C es `capi/` | |

`Program.Main` crea un solo `Services` (carpetas, ajustes, credenciales, base y marca de sesión), que vive mientras vive la app y llega a las pantallas por `MainWindow`.

**Al tocar una canción** (hoy, con el reproductor provisional de archivos sueltos; el definitivo llega en el paso P3):

1. La pantalla llama a `FilePlayer.PlayAsync`, que pone la orden en fila: se cumplen de a una y fuera del hilo de la interfaz.
2. `AudioEngine.Open` le entrega el archivo al motor (`nb_open_path`) y `AudioEngine.Start` abre la salida WASAPI (`nb_start`).
3. El motor decodifica, procesa y alimenta el DAC en su propio hilo.
4. `FilePlayer.Poll` lee lo que informa el motor 5 veces por segundo (`nb_stats`) y avisa con `FilePlayer.Changed`.
5. `SignalPath.Of` arma con eso la ruta de señal que se ve en pantalla.

## Cómo se mantiene

Igual que el de Android: quien agrega, mueve o quita código actualiza su fila en el mismo commit y corre `python3 docs/mapa/lineas.py`; con `--revisar` tiene que dar 0 errores y ningún aviso de archivo de `windows/` sin nombrar. Un área nueva tiene su propio `windows-….md` y su fila aquí.
