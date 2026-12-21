# Revisión por pantalla del rediseño Ambient

Objetivo: que otro modelo revise **solo los archivos y líneas que cambió el rediseño**, pantalla por pantalla, para encontrar y corregir errores sin leer todo el repositorio.

- Antes del rediseño: commit `13ad21f` (solo documentos; el código de la interfaz es el de antes de F0).
- Después: `main` en `f70167d` (fusión de [sp0ts/Nimbeat#5](https://github.com/sp0ts/Nimbeat/pull/5)).
- La interfaz, vista como imagen, está aprobada. Aquí se buscan errores de **comportamiento y código** (cierres, estados rotos, regresiones), no de aspecto.
- Cada archivo `NN-pantalla.md` trae: archivos, franjas de líneas, qué función contiene cada franja, el comando `git diff` exacto, las pruebas que la cubren, qué comprobar y un espacio para pegar los errores reportados.
- El prompt para el orquestador está en [PROMPT-CODEX.md](PROMPT-CODEX.md).
- Si `main` avanza y las líneas dejan de coincidir: `python docs/rediseno/revision/regenerar-rangos.py 13ad21f HEAD`.

## Pantallas

| N.º | Brief | Pantalla | Líneas cambiadas | Archivos |
|---|---|---|---:|---:|
| 00 | [00-base-tokens-componentes.md](00-base-tokens-componentes.md) | Base: tema, tokens, iconos y componentes compartidos | 1378 | 11 |
| 01 | [01-navegacion-minirreproductor.md](01-navegacion-minirreproductor.md) | Navegación: barra inferior, riel de tablet y minirreproductor | 124 | 1 |
| 02 | [02-inicio-historial.md](02-inicio-historial.md) | Inicio y historial de escucha | 306 | 2 |
| 03 | [03-busqueda.md](03-busqueda.md) | Búsqueda | 113 | 1 |
| 04 | [04-biblioteca.md](04-biblioteca.md) | Biblioteca (pestañas, filtros, carpetas, resumen) | 251 | 2 |
| 05 | [05-album-artista.md](05-album-artista.md) | Álbum, artista y copias | 121 | 1 |
| 06 | [06-playlists-importar.md](06-playlists-importar.md) | Playlists, importar y reglas de copia en playlist | 53 | 1 |
| 07 | [07-reproduciendo.md](07-reproduciendo.md) | Reproduciendo (portada, franja de señal, acciones, barra de posición) | 170 | 1 |
| 08 | [08-cola-ruta-senal.md](08-cola-ruta-senal.md) | Cola (Up next) y ruta de señal | 141 | 1 |
| 09 | [09-letras.md](09-letras.md) | Letras | 20 | 1 |
| 10 | [10-sonido-salidas.md](10-sonido-salidas.md) | Hoja Sound, salidas, DAC, Bluetooth y Cast | 125 | 2 |
| 11 | [11-you.md](11-you.md) | You (perfil, fuentes, accesos y buscador de ajustes) | 157 | 1 |
| 12 | [12-ajustes.md](12-ajustes.md) | Ajustes: Library, Playback, Appearance, Engine, Diagnostics, About y Salida directa | 357 | 2 |
| 13 | [13-ecualizador.md](13-ecualizador.md) | Ecualizador y AutoEQ | 44 | 1 |
| 14 | [14-fuentes-tidal.md](14-fuentes-tidal.md) | Fuentes, servidores, carpetas de red y Tidal | 459 | 3 |
| 15 | [15-descargas-copias.md](15-descargas-copias.md) | Descargas y reglas de copia | 7 | 2 |
| 16 | [16-asistente-primer-inicio.md](16-asistente-primer-inicio.md) | Asistente de primer inicio | 224 | 1 |
| 17 | [17-datos-reproductor.md](17-datos-reproductor.md) | Capa de datos y reproductor (sin interfaz directa) | 161 | 6 |

Cadenas de texto (`strings.xml`, inglés y español): cambiaron unas 160 líneas en cada archivo. No se revisan aparte: cada brief indica revisar solo las claves `R.string.*` que usan sus archivos.

## Orden recomendado

1. **00 Base** (tema, componentes, iconos): un error aquí se repite en todas las pantallas.
2. **17 Datos y reproductor**: migración Room, colores por fuente, historial.
3. **01 Navegación y minirreproductor**.
4. Resto de pantallas (02 a 16) en cualquier orden.

## Archivos compartidos (no asignar a dos workers a la vez)

- `HomeScreen.kt`: 02 (Inicio, líneas 1-324) y 03 (Búsqueda, 325 en adelante).
- `LibraryScreen.kt`: 04 (1-830) y 05 (831 en adelante).
- `PlayingScreen.kt`: 07 (1-548 y 776-857) y 08 (549-775 y 858 en adelante).

## Dónde están las imágenes (solo si un síntoma es visual)

`docs/rediseno/fidelidad/referencias/` (prototipo aprobado, claro y oscuro) y `docs/rediseno/fidelidad/laminas/etapa-NN/` (capturas de la app). Cada brief cita las que le corresponden.
