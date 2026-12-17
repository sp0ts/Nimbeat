# Especificación por pantalla

Cada pantalla indica su **acción principal** (se entiende en 3 s), su contenido, sus estados y las funciones del
inventario (I-xx) que cubre. Las decisiones de iteración (H, L, N, S, Y, O) están en `DECISIONS.md`, sección 12.

## 0. Estructura y navegación (D-153)

- **4 destinos:** Home · Library · Search · You. Barra flotante en píldora (teléfono) o riel lateral (≥ 600 dp).
- **Minirreproductor** sobre la barra en las 4 pestañas. Tiene el **chip de salida** (punto de calidad + "Q11") que
  abre la **hoja de Sonido** desde cualquier pantalla. Tocar el resto abre **Now Playing** (capa a pantalla completa
  que se cierra deslizando hacia abajo o con Atrás).
- **Atrás** con historial entre pestañas (I-03), cada pestaña recuerda su estado (I-04).
- Ajustes, fuentes, descargas e historial viven en **You**. No hay engranaje en otras pantallas.

## 1. Home

**Acción principal:** volver a escuchar. **Cubre:** I-06 a I-10, I-51.

1. Saludo chico + **línea de estado real** (H-2): "All 5 sources up to date", "Updating NAS · 62 %",
   "3 albums added since Sunday", o el problema más importante ("Dropbox needs you to sign in again").
2. **Retomar** (H-1): la tarjeta "Pick up where you left off" aparece solo si **no** hay cola restaurada. Si la hay,
   el minirreproductor ya la muestra.
3. **Your library** (R-13): tarjeta con la nube de fuentes proporcional, el total de canciones, la leyenda con las
   4 fuentes más grandes y "+N more" (H-3), y "Sources ›". Una fuente sin conexión o escaneando se marca aquí primero.
4. Estantes: Keep listening, Recently added, Rediscover. "See all" lleva a su vista (H-4): historial, álbumes por
   fecha de agregado, álbumes sin sonar en 6 meses.

**Estados:** cargando (skeleton de nube y estantes), vacío (sin fuentes: "Add your music" → asistente o Fuentes),
error de una fuente (banner con acción), éxito (todo al día).

## 2. Library

**Acción principal:** encontrar algo para escuchar en la biblioteca fusionada. **Cubre:** I-11 a I-24, I-29 a I-38.

1. Título "Library" + "4,318 songs from 5 sources". Al desplazarse se reduce a "Library · 4,318" y los filtros y
   pestañas quedan fijos (L-1).
2. **Filtros por fuente** con color y cantidad (R-13). "All" por defecto. Fuente sin conexión: chip punteado y banner
   "NAS is offline. 112 of its songs play from another copy. Retry".
3. Pestañas: Albums · Artists · Songs · Playlists · Folders. Con el filtro Tidal, Folders cambia por **Catalogue** (L-1).
4. Botón de filtros y orden (hoja): calidad (All, Hi-Res, DSD, CD), Available offline, orden. Con filtros activos,
   punto en el botón y línea "Hi-Res · by Year ✕" bajo las pestañas (L-2).
5. **Desplazamiento rápido** con burbuja de letra o año en listas largas (L-3).
6. **Álbum:** cabecera, Play / Shuffle / Queue / Add to playlist / Download, y la línea "Plays from NAS · FLAC 24/96 ·
   2 copies ›" que abre la información de copias (L-4). La calidad por canción solo si difiere del álbum.
7. **Artista**, **carpeta**, **playlist** (con "36 of 40 · 4 not found" y "Review" si es parcial, L-5), **Tidal**
   (catálogo, mixes, seguir, "+" para agregar sin Me gusta).

**Estados:** escaneando (progreso por fuente, skeleton de cuadrícula), vacío, fuente sin canciones, sin conexión
(solo lo disponible), error por fuente (Retry / Sources).

**R-14:** se quita la opción de Apariencia "selector en tarjetas o desplegable"; la reemplazan los filtros por fuente.

## 3. Now Playing (capa)

**Acción principal:** controlar lo que suena y saber cómo llega. **Cubre:** I-42 a I-51, I-55 a I-57.

1. Cabecera: "Playing from" + nombre del álbum o playlist como **enlace** a su página (N-2), chip de salida y menú ⋮
   de la canción (el mismo menú de las listas).
2. Portada grande. **Deslizar** izquierda o derecha cambia de canción con una vibración leve; hacia abajo cierra (N-3).
   Con reducir movimiento cambia sin animación.
3. Título con Me gusta; artista y álbum tocables.
4. **Franja de calidad** con el nombre del paso que cambió: "Lossless, processed · Processing: EQ" (N-1). Toca → ruta.
5. Progreso, shuffle, anterior, play, siguiente, repeat.
6. Fila: Lyrics · Up next · Sound. Cambian el panel sin mover los controles.
7. **Ruta de señal**: 6 pasos (Source, File, Decode, Processing, Volume, Output), cada uno con nombre claro y una línea.
   Resumen "6 steps · nothing changed" o "6 steps · 1 changed". El punto del paso cambiado es un anillo de color.
   Botón **"Make it bit-perfect"** cuando hay un cambio evitable, con Undo.

**Estados:** nada sonando (sugerencias, I-49), cargando (skeleton de portada), error de reproducción (banner con
"Try another copy"), remoto ("Playing on Living room TV").

## 4. Search

**Acción principal:** escribir y reproducir. **Cubre:** I-39 a I-41.

1. Al abrir la pestaña, el campo tiene el foco y se abre el teclado si está vacío (S-4).
2. **Top result** con Play directo (S-1).
3. Los mismos filtros por fuente de Library, sin cantidades (S-2).
4. Secciones Artists, Albums, Songs, Tidal catalogue: 3 resultados cada una y "See all songs (24)" (S-3).
5. Búsquedas recientes cuando el campo está vacío.

**Estados:** vacío (recientes o sugerencia), sin resultados ("Nothing for "xyz" in your library · Search Tidal"),
cargando (skeleton de filas), sin conexión (solo resultados locales).

## 5. You

**Acción principal:** gestionar fuentes y ajustes. **Cubre:** I-68 a I-77, I-83.

1. Título "You" + "Audiophile profile · Change" (Y-3), que abre la hoja de perfiles.
2. Arriba: **Sources** (con estado), **Downloaded music** (abre Library con "Available offline"), **Listening history** (Y-2).
3. Ajustes agrupados: Sound (Outputs, Equalizer, Playback, Engine), Library, Lyrics, Storage (antes "Downloads &
   storage"), Appearance (tema, color de la portada, color de reposo, idioma), Advanced (Diagnostics), About
   (versión, licencias, **Run setup again**).
4. En el perfil Essential, Advanced aparece plegado con la nota "Folded in the Essential profile".

**Sources:** cada fila con su estado y punto de color ("Synced 5 min ago", "Updating · 62 %", "Offline · last seen
18 min ago", "Sign in again"); las fuentes con problemas suben (Y-1). Botón "+" fijo en la cabecera junto a "Update all";
el botón grande "Add a source" solo con 1 o 2 fuentes (Y-4).

## 6. Asistente de primer inicio (D-154)

**Acción principal:** dejar la app lista para escuchar. Aparece solo la primera vez (sin fuentes y sin haberlo
terminado o saltado). Se repite desde You › About › Run setup again.

1. **Bienvenida:** logo (nube de fuentes cruzada por un pulso), "All your music. One library.", idioma, "Get started"
   y "I'll set it up later".
2. **Perfil:** Audiophile o Essential. Con un DAC USB conectado se sugiere Audiophile; sin DAC, Essential.
3. **Fuentes:** música del teléfono (ofrecida primero si hay), Dropbox, servidores, carpetas de red, Tidal.
4. **Sonido:** salida actual, modo del DAC, volumen, DSD y ReplayGain, con la ruta de 6 pasos en vivo.
5. **Apariencia:** tema, color de la portada, color de reposo, idioma.
6. **Resumen** con "Change" por paso y "Start listening".

Barra de progreso, "Skip" en cada paso (explica qué valores se usan), avance guardado al momento y "Welcome back ·
Continue setup / Start over" si se cerró a mitad.

## 7. Pantallas sin prototipo (se rediseñan con los mismos componentes)

| Pantalla | Especificación | Cubre |
|---|---|---|
| Ecualizador | Pantalla de You › Sound › Equalizer y desde la hoja de Sonido. Gráfico arriba, modos en chips, presets en hoja. Sin cambios funcionales | I-64 a I-67 |
| Salidas | Cuadrícula por tipo de You › Sound › Outputs; por DAC su página. Sin cambios funcionales | I-58 a I-63 |
| Editor de letras | Pantalla completa sobre Now Playing: texto arriba, barra Mark / Undo / desfase abajo, en `sheet` | I-52 a I-54 |
| Editar playlist | Lista con asas de arrastre de 48 dp, quitar con Undo, nombre e imagen arriba | I-30 |
| Revisión de coincidencias | Desde "Review" de una playlist parcial: cada canción no encontrada con candidatos y "Link" | I-33, I-34 |
| Chromecast y DLNA | En la hoja de Sonido, sección "On your network"; "How it sounds here" en la ruta | I-61 |
| Inicio de sesión en Tidal | Hoja con los dos métodos (web y código), sin cambios de flujo | I-69 |
| Diagnóstico | You › Advanced › Diagnostics, mismas secciones, texto `mono` | I-76 |
| Permisos | Pedidos en el momento en que hacen falta, con una línea de por qué antes del diálogo del sistema | I-85 |
| "Open with Nimbeat" | Now Playing directo con la franja "Not in your library" | I-81 |
| Descargas en segundo plano | Notificación con progreso y Stop; en You › Downloaded music, la cola | I-83 |
| Abrir al conectar el DAC | Sin cambios; la opción vive en You › Sound › Outputs | I-84 |

## 8. Fuera de la app (O-1 a O-4)

- **Textos traducibles** en recursos (inglés y español), también en el widget y Android Auto (O-1).
- **Widgets 4×1 y 4×2** con la identidad de Ambient: fondo de la portada con la regla de contraste, línea de calidad
  con punto ("Bit-perfect · 24/96"), estado "Resume …" con Play y estado vacío "Add your music" (O-2).
- **Notificación y pantalla de bloqueo:** portada de la copia que suena, título, artista, y Me gusta como botón extra.
  La calidad nunca va en el campo del artista (O-3).
- **Android Auto:** pestañas Recent, Liked songs, Playlists, Albums; Artists dentro de Albums; cada canción una vez,
  desde su mejor copia (O-4).
