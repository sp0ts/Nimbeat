# Mapa del código de Nimbeat

Dice **qué archivo, qué función y qué línea** tocar para cada cambio, sin leer toda la app.

## Cómo usarlo

1. Busca el cambio en «Si quieres cambiar…» y abre solo ese archivo del mapa.
2. En su tabla, busca la fila y abre el código en la línea indicada. Si no coincide, busca el nombre de la columna «Símbolo»: las líneas se mueven, los nombres casi nunca.
3. Lee «Antes de tocar» al final de ese archivo: qué más usa esa pieza y cómo comprobar el cambio.

Las decisiones se citan por su número (D-xx) y están en [`DECISIONS.md`](../DECISIONS.md). El historial está en [`ROADMAP.md`](../ROADMAP.md).

## Si quieres cambiar…

| Qué | Ve a |
|---|---|
| Colores, letra, íconos, textos, menú, minirreproductor, botones, hojas y avisos comunes | [Interfaz: base](interfaz-base.md) |
| Inicio, Buscar o Historial de escucha | [Inicio, Buscar e Historial](inicio-buscar-historial.md) |
| Biblioteca (Mi música y Streaming), álbum, artista, carpetas, filtros, menú ⋮ de una canción, copias o descargas | [Biblioteca](biblioteca.md) |
| Playlists, Me gusta o importar una playlist | [Playlists](playlists.md) |
| Catálogo de Tidal | [Tidal](tidal.md) |
| Pantalla de lo que suena, cola, letras o ruta de señal | [Reproduciendo](reproduciendo.md) |
| Elegir la salida, DAC, Bluetooth, volumen, ecualizador o crossfeed | [Sonido y salidas](sonido-y-salidas.md) |
| Pestaña Tú o cualquier ajuste | [Tú y Ajustes](ajustes.md) |
| Agregar, conectar o configurar una fuente (pantallas) | [Pantallas de Fuentes](fuentes-pantallas.md) |
| Asistente de primer inicio | [Asistente](asistente.md) |
| Cómo se reproduce, notificación, Android Auto o widgets | [Reproductor](reproductor.md) |
| Chromecast o DLNA | [Equipos de la red](equipos-de-red.md) |
| Base de datos, etiquetas, agrupar copias, caché o descargas por dentro | [Biblioteca por dentro](biblioteca-datos.md) |
| Dropbox, servidores, carpetas de red o Tidal por dentro | [Fuentes por dentro](fuentes-datos.md) |
| Decodificar, procesar o entregar el audio | [Motor](motor.md) |
| **La app de Windows** | [Windows](windows.md): su propio índice, que se usa igual que este |
| La maqueta de Windows, que define su aspecto | [Windows: maqueta](windows-maqueta.md) |
| Pruebas, versión, compilación o GitHub | [Pruebas y compilación](pruebas-y-compilacion.md) |

## Cambios frecuentes

| Cambio | Pasos |
|---|---|
| Un texto | [Textos](interfaz-base.md): los dos `strings.xml`, inglés y español |
| Una opción de ajustes | [Cómo agregar una opción](ajustes.md#cómo-agregar-una-opción) |
| Una página de ajustes | [Cómo agregar una página](ajustes.md#cómo-agregar-una-página) |
| Una página de Biblioteca | [Antes de tocar](biblioteca.md#antes-de-tocar) |
| Un tipo de fuente | [Cómo agregar un tipo de fuente](fuentes-datos.md#cómo-agregar-un-tipo-de-fuente) |
| Una columna o tabla | [Base de datos](biblioteca-datos.md#base-de-datos) |
| Una función del motor | [Antes de tocar](motor.md#antes-de-tocar) |

## Estructura

| Módulo | Qué contiene | Depende de |
|---|---|---|
| `app` | Pantallas, reproductor, sesión multimedia, Android Auto, widgets, Chromecast y DLNA | `library`, `engine` |
| `library` | Fuentes, base de datos, copias, playlists, letras, caché y descargas. Sin pantallas | |
| `engine` | Motor de audio en C++ y su puente en Kotlin | |
| `lab` | Otra app, solo para probar el motor y el DAC | `engine` |
| `windows` | La app de Windows, en C# con WinUI 3 (D-281): [su estructura](windows.md#estructura) | `engine` |

`NimbeatApp` crea una sola `Library` y un solo `Player`, que viven mientras vive la app. Las pantallas leen de ellos y les dan órdenes.

**Al tocar una canción:**

1. La pantalla llama a `SongActions`, que `RootScreen` conecta con el reproductor.
2. `Library.playablesOf` elige la copia que suena.
3. `Player.setQueue` arma la cola y `Player.fullStart` abre la canción con `Library.open`.
4. `Player.startOutput` elige la salida, y `NativeEngine` decodifica, procesa y entrega el audio.
5. `Player.pollStats` lee lo que informa el motor y `Player.buildPath` arma la ruta de señal que se ve en pantalla.

La lista completa de funciones de la app, con su lugar en el diseño, está en [la auditoría del rediseño](../rediseno/01-auditoria.md).

## Cómo se mantiene

- La columna «Línea» la escribe un script, nunca una persona: `python3 docs/mapa/lineas.py`.
- Si un cambio agrega, quita o renombra pantallas, funciones o archivos, su fila se actualiza en el mismo cambio y se corre el script.
- GitHub corre `lineas.py --revisar` en cada push. **Falla** si el mapa nombra algo que ya no existe. **Avisa**, sin fallar, si una línea se movió o si un archivo de código no aparece en el mapa.
- El script comprueba que los nombres existan, no que la explicación siga siendo cierta. Eso se revisa al hacer el cambio. Tampoco nota que falta una función si en el mismo archivo queda otra cosa con el mismo nombre.

En las tablas, `` `Función` › `texto` `` es ese texto dentro de esa función.
