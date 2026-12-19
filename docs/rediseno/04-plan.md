# Plan de implementación por etapas

Regla general (D-166): **cada etapa compila y deja la app usable**. No se borra ninguna función; las pantallas viejas
siguen funcionando hasta que su reemplazo esté listo. Cada etapa se prueba en los dispositivos del usuario (S24, V50,
G7 con el FiiO Q11) antes de la siguiente.

| Etapa | Contenido | Riesgo | Estado |
|---|---|---|---|
| E1 | **Tokens y tema.** Esquemas Ambient claro y oscuro, tema Sistema / Claro / Oscuro, Hanken Grotesk, color de reposo con las 6 paletas. El objeto `Nb` mantiene su API para que todas las pantallas actuales tomen los colores nuevos sin tocarlas. Malla de fondo. | Bajo: solo color y tipografía | Ver "Avance" |
| E2 | **Navegación de 4 destinos.** Home · Library · Search · You; Reproduciendo como capa desde el minirreproductor; chip de salida en el minirreproductor que abre la hoja de Sonido; Ajustes dentro de You. | Medio: toca `RootScreen` | Ver "Avance" |
| E3 | **Asistente de primer inicio** con recursos en inglés y español, guardado del avance y "Run setup again". | Bajo: pantalla nueva | Ver "Avance" |
| E4 | **Home** (D-159): línea de estado, nube de fuentes, retomar condicional, "See all" a su vista. | Bajo | Ver "Avance" |
| E5 | **Library** (D-160): filtros por fuente con cantidad, cabecera que se reduce, filtros visibles, desplazamiento rápido, línea "Plays from", playlists parciales. Quitar la opción tarjetas/desplegable. | Medio: pantalla grande | Ver "Avance" |
| E6 | **Now Playing** (D-161, D-158): franja con el paso cambiado, menú ⋮, "Playing from" enlace, deslizar portada, ruta de 6 pasos, "Make it bit-perfect". | Medio: requiere datos del motor | Ver "Avance" |
| E7 | **Search** (D-162). | Bajo | Ver "Avance" |
| E8 | **You y Fuentes** (D-163): estados por fuente, perfil, "Downloaded music", "Storage". | Bajo | Ver "Avance" |
| E9 | **Textos a recursos** (D-152) en todas las pantallas existentes, inglés por defecto y español. | Bajo pero largo | Ver "Avance" |
| E10 | **Fuera de la app** (D-164): widgets Ambient, Me gusta en la notificación, pestañas de Android Auto. | Medio: Media3 | Ver "Avance" |
| E11 | **Pulido y auditoría en dispositivo**: contraste con portadas extremas, 200 % de texto, TalkBack, reducir movimiento, perfiles de rendimiento. | — | Ver "Avance" |

## Etapa de fidelidad (D-170)

La implementación E1–E11 se rehace visualmente contra el prototipo aprobado. Especificación, criterios y forma de
entrega en [`05-fidelidad.md`](05-fidelidad.md); material en [`fidelidad/`](fidelidad/).

| Etapa | Contenido | Estado |
|---|---|---|
| F0 | Datos de prueba iguales al prototipo | Hecha (2026-12-17) |
| F1 | Tokens, malla, tipografía, colores por fuente | Hecha (2026-12-17) |
| F2 | Íconos | Hecha (2026-12-17) |
| F3 | Componentes | Hecha (2026-12-17) |
| F4 | Barra, riel y minirreproductor (punto de control 1) | Hecha (2026-12-17) · espera aprobación |
| F5 | Home | Hecha (2026-12-17) |
| F6 | Library y sus páginas | Hecha (2026-12-17) |
| F7 | Reproduciendo (punto de control 2) | Hecha y aprobada (2026-12-17) |
| F8 | Search | Hecha (2026-12-17) |
| F9 | You, Ajustes e historial | Aprobada tras segunda revisión y CI verde (2026-12-18) |
| F10 | Sources (punto de control 3) | Hecha y aprobada (2026-12-18) |
| F11 | Asistente | **Aprobada** (punto de control 4, 2026-12-18) |
| F12 | Pantallas sin prototipo | **Aprobada** por el usuario (punto de control 4, 2026-12-18), incluidas las pantallas sin prototipo de etapa-12 |
| F13 | Cierre (punto de control 4) | **Aprobada** (punto de control 4, 2026-12-18); auditoría, inventario, láminas finales y APK entregados |

## Cómo probar cada etapa

1. Compilar `assembleDebug` e instalar sobre la versión actual (los datos se conservan).
2. Recorrer: primer inicio (borrar datos de la app), cambiar tema, cambiar idioma del sistema, las 4 pestañas,
   abrir y cerrar Reproduciendo, chip de salida, Atrás desde cada pestaña.
3. Con el Q11: confirmar que la ruta y el sello de calidad siguen diciendo lo mismo que antes (el rediseño no toca el motor).

## Avance

Se actualiza al cerrar cada etapa.

**Fidelidad · F0 (2026-12-17).** `FidelityShotsTest` usa los datos de `data.js`: 5 fuentes con sus cantidades,
9 álbumes y 87 pistas del prototipo con sus portadas (recursos de prueba, fuera del APK), 4 playlists —Liked songs
como 84 Me gusta— y 10 escuchas en Today / Yesterday / This week. Las cifras de la biblioteca completa se completan
con un álbum sintético al final: 4.318 pistas únicas, 612 compartidas por dos fuentes y las cantidades exactas por
fuente. La reproducción de prueba queda en «Un millón de años luz», 2:41 de 5:18, FLAC 24/96 por el FiiO Q11 en
exclusivo, mediante un gancho de estado de UI que no carga el motor. Las 34 láminas de la app actual (17 en claro y
17 en oscuro: 01–12 y 31–35) están en `fidelidad/laminas/etapa-00/`; las demás referencias llegan con las etapas que
crean esas pantallas. Decisiones de los datos de prueba: D-177.

**Fidelidad · F1 (2026-12-17).** `Schemes.Light` / `Schemes.Dark` tienen los tokens exactos de §6 (vidrio, borde,
chip, esqueleto, fondos de banner, barra oscura y primario). `AmbientBackground` pinta la base y las tres elipses del
prototipo (90 %×45 % arriba izquierda, 70 %×40 % arriba derecha, 80 %×50 % abajo), con fundido de 300 ms; las manchas
salen de la portada o del color de reposo y conservan 4,5:1 con tinta y texto secundario. `NbType` reúne la escala
Hanken Grotesk de §6 y `NbShadows` las cinco sombras. Haze 1.6.10 (Apache 2.0) está integrado en `AmbientBackground`
y `Modifier.nbGlass`: 20 dp, sin ruido, vidrio al 90 % sin blur en Android 9–11. La columna `sources.colorIndex`
(migración Room 13→14) se asigna al arrancar o al aparecer una fuente nueva, y `Nb.sourceColor(source)` es el único
resolutor en nube, chips, filas, copias y fuentes. Pruebas: `FidelityTokensTest`, `CoverColorTest`, `SourceColorsTest`,
`SourceColorsMigrationTest`. Muestrario: `fidelidad/laminas/etapa-01/tokens-{light,dark}.jpg`. Decisiones: D-178.

**Fidelidad · F2 (2026-12-17).** `FidelityIconVectors.kt` se genera desde `iconos.json` (44 vectores, viewBox 24,
trazo 1,8, relleno solo donde el JSON dice `currentColor`, trazo 3 en `more` y `drag`; `circle` y `rect` pasan a
paths equivalentes). `LineIcons` y `TransportIcons` conservan sus nombres y delegan en esos vectores y en
`FidelityAppIcons`, con los 18 iconos propios redibujados en el mismo lenguaje: Settings, Network, Speaker,
RepeatOne, Up, Edit, Sort, Note, Image, Minus, Share, Unified, HiRes, DsdBars, Disc, Tidal, Dice y Stop. Lámina
comparativa: `fidelidad/laminas/etapa-02/iconos.png`; pruebas: `FidelityIconsTest`, `FidelityIconsShotTest`.
Decisión: D-179.

**Fidelidad · F3 (2026-12-17).** Nace `ui/components/` con los componentes base de §9 y `@Preview` claro/oscuro:
`GlassCard`, `GlassGroup` y `GroupDivider`; `IconButton44`; `PrimaryButton`, `SecondaryButton`, `SmallButton` y
`TextLink`; `Chip`, `SourceChips`, `SegmentedPill`, `SearchField`; `CoverTile`, `QualityBadge`, `CopyDots`;
`ListRow`, `RowIcon`, `GroupLabel`, `Toggle`, `Banner`, `EmptyState`, `Skeleton`, `SheetSurface`, `RadioRow`,
`OptionRow`, `Snackbar`, `StatusLine`, `Pill`; y los de reproducción `OutputChip`, `MiniProgress`, `MiniPlayer`,
`PillNavBar`, `NavRail`, `QualityStrip`, `Transport`, `PlayerTabs`. Lo visual está en
`fidelidad/laminas/etapa-03/components-{light,dark}.jpg`. Los componentes de gesto/estructura que dependen de una
pantalla (`CollapsingLibraryHeader`, `FastScroller`, `PlayerHeader`, `Seek`, `SignalPath`, `CopyLine`,
`ProfileLine`) se terminan con ella en F6/F7. Decisión: D-180.

**Fidelidad · F4 (2026-12-17).** `RootScreen` usa `PillNavBar` (cuatro destinos, 52 de alto, radio 26; la elegida
rellena de tinta con su nombre y las otras solo ícono con descripción accesible) y `NavRail` desde ≥ 700 dp
(ancho 84, botones de 64 con nombre). El `MiniPlayer` nuevo muestra portada cuadrada de 44 con radio 12, título y
artista del prototipo, chip de salida de 44 con ícono según el tipo (USB/DAC, Bluetooth, cable, altavoz o Cast),
play/pausa de 44 y progreso de 2. En tableta el mini se limita a 560; en teléfono va de 12 a 12. Sin cola se
mantiene el aviso y el botón de aleatorio dentro de la forma nueva. Láminas: `fidelidad/laminas/etapa-04/`.
Decisiones: D-181. **Punto de control 1 aprobado con correcciones**; se aplican en F5 y D-182.

**Fidelidad · F5 (2026-12-17).** Home reemplaza el bloque «Nimbeat» por el saludo como título de 24 ExtraBold y
el estado con el punto verde; los álbumes nuevos se cuentan de verdad (`addedAt` de las últimas 24 h, y el fixture
deja tres). La tarjeta «Your library» es una `GlassCard` con «Sources ›» arriba, la nube del prototipo en viewBox
300×152 y su leyenda de cinco fuentes, y el pie con el total y las canciones compartidas (consulta
`duplicateTrackCount`). Los tres estantes usan `SectionHeader` en oración y `CoverTile` 120 con play blanco, sin
insignias. Correcciones de la revisión F4: Haze tiene su `hazeSource` solo en el contenido (y se apaga en
Robolectric, donde RenderScript no existe); el mini sin cola muestra una nota neutra y el botón circular mezcla la
biblioteca; Tidal y Hi-Res están actualizados en `iconos.json` y en etapa-02; la píldora del catálogo ya no se
corta. Lámina: `fidelidad/laminas/etapa-05/`. Decisión: D-182.

**Fidelidad · F6 (2026-12-17).** Library ya usa la cabecera del prototipo (título, subtítulo y botón de
filtro), chips de fuente con punto y cantidad, `SegmentedPill`, grilla de dos columnas con `CoverTile` 120/radio 16,
insignia de calidad abajo-izquierda y puntos/copies; Artistas usa avatar redondo de 44 y chevron; Carpetas es un
`GlassGroup` de filas de 56 (Dropbox/NAS/Phone y Tidal/Jellyfin con su aviso); el filtro y el orden pasan a una hoja
modal (calidad, offline, radios de Artist/Title/Year/Recently added). Álbum usa portada 248 radio 22 con sombra,
título 28, píldora de copia que abre la hoja de copias, Play/Shuffle/⋮ y filas numeradas con duración debajo.
Se agregaron los pasos `37-filter` y `40-copies` a `FidelityShotsTest`; el paso 07 abre Clics Modernos y el 08 a
Charly García, como sus referencias. Songs ya muestra portada 44, título 15 Bold y calidad debajo; Playlists ya es
una grilla de mosaicos con Me gusta primero, botones nuevos y títulos/cantidades. El orden inicial de Songs es
Artist, como la captura, y cada fila lleva los puntos de copia. El ⋮ de Artista ahora está junto a Play all/Shuffle
y abre las opciones de imagen; ya no queda una línea suelta «Change image». Láminas:
`fidelidad/laminas/etapa-06/` (02–08, 37 y 40 en claro y oscuro). Decisiones: D-183, D-184 y D-185. Salvedades:
la casilla de Me gusta es un mosaico degradado con corazón y los puntos de Songs salen de las copias del álbum.

**Fidelidad · F7 (revisión aplicada, 2026-12-17).** Reproduciendo usa cabecera con `IconButton44` de bajar, texto
que abre el álbum, `OutputChip` Q11 y ⋮; portada con radio 26 y sombra; título, artista · año; `QualityStrip` de
seis nodos; Seek de pista 6 y pulgar 14 con semántica de barra, `setProgress`, descripción con tiempos y D-pad;
transporte centrado; píldoras **Lyrics / Up next / Sound**. Ruta de señal es ya una sola vista con aviso verde,
seis pasos numerados en línea vertical (nombre, dato y explicación) y «What do the levels mean?» desplegable.
La hoja Sound usa tirador, banner de ruta, salidas con radio —FiiO Q11, WH-1000XM5, Phone speaker y Living room
sembradas en el fixture—, búsqueda de red dentro de la lista, nota de volumen y toggles F3 con iconos.
Letras tiene letras sincronizadas propias en el fixture. Up next sigue el prototipo: PLAYING, ADDED BY YOU con
agarradera y ✕ (arrastre), COMING UP FROM … con candado; calidad, copia y mover arriba/abajo están en el ⋮ de
cada fila. Se aplicaron además las correcciones menores de F6 (número de pista con columna fija, mosaico 2×2
para Me gusta, «Albums» en oración). Láminas: `fidelidad/laminas/etapa-07/` (31–35, claro y oscuro).
Decisiones: D-186 a D-192. **F7 aprobada tras la revisión; se avanza a F8.**

**Fidelidad · F8 (2026-12-17).** Search usa `SearchField` de vidrio 48, chips con punto y nombre de la fuente
(All + las fuentes que existen, filtran), vacío con Recent persistente en `UiSettings` y ayuda; Recent se toca para
buscar. La tarjeta top-result es más grande (portada/avatar 104, título 22 ExtraBold, botón play 56 con su
misma acción de antes; para artista usa las canciones de los resultados) y los grupos van con `SectionHeader` en
oración: Albums con filas de portada 48, año/calidad y punto de fuente; Songs con filas de portada 48, puntos
de fuente, ⋮, y «See all songs (N)». Search de álbumes también encuentra por artista (`a.artist LIKE`), y el
resultado de artista se elige si el nombre coincide. El fixture siembra las búsquedas recientes del prototipo.
Láminas: `fidelidad/laminas/etapa-08/` (09 y 10, claro y oscuro). Decisión: D-193.

Estado al 2026-12-17 (rama `claude/epic-johnson-uzsbpr`). Nada de esto se probó todavía en un dispositivo.

- **E1 hecha.** Esquemas Ambient claro y oscuro (`Theme.kt`), tema Sistema / Claro / Oscuro en Apariencia,
  Hanken Grotesk (OFL, en `docs/licencias`), color de reposo con las 6 paletas renombradas, malla de fondo
  teñida por la portada (300 ms). Las barras del sistema siguen al tema.
- **E2 hecha.** Inicio · Biblioteca · Buscar · Tú en una píldora flotante (riel desde 600 dp). Reproduciendo es una
  capa que se abre desde el minirreproductor y se cierra con ⌄ o Atrás. Chip de sonido en el minirreproductor que
  abre la hoja Sonido (nivel, Ruta de señal, Ecualizador, salidas). Ajustes pasa a "Tú".
- **E3 hecha.** Asistente de 6 pasos (`ui/Setup.kt`) con textos en inglés y español (`res/values*/strings.xml`),
  barra de progreso, Saltar, avance guardado, tarjeta "Terminar configuración" en Inicio y "Repetir la
  configuración inicial" en Tú › Acerca de.
- **E4 hecha, salvo una parte de H-4.** Línea de estado real, nube de fuentes con total y leyenda de 4 + "+N más",
  retomar solo sin cola, "Ver todo" en Agregados recientemente (álbumes por fecha de llegada). "Seguir escuchando"
  y "Para redescubrir" no tienen "Ver todo": no hay una vista de historial a la que llevarlos (sería una función nueva).
- **E5 hecha.** Filtros por fuente como pastillas con su cantidad (L-1); sin la opción tarjetas/desplegable
  (R-14). L-5 ya existía (insignia "encontradas/total" y tarjeta de cobertura). Resumen de la biblioteca en dos
  líneas (cantidades y dónde está) en vez de tarjeta. Desplazamiento rápido con letra (aparece al desplazar listas
  de 40 o más, orden por título o artista; área de 44×48 dp). Cabecera fija con el título reducido y las pestañas;
  los filtros activos ya se ven siempre como pastillas (D-167 12). Línea "Suena desde … · N copias" en el álbum
  (L-4, D-167 13).
- **E6 casi hecha.** Ruta de señal con la fuente como primer paso, pasos numerados con nombres claros y resumen
  "N pasos · nada cambió" solo cuando es cierto; "Hacerlo bit-perfect" con Deshacer (sin tocar el modo de volumen);
  la franja dice el nivel y cuántos pasos hay; "Reproduciendo desde" lleva al álbum; menú ⋮; ⌄ en la misma fila;
  deslizar la portada. **Falta:** el contraste mínimo de 4,5:1 del color de portada verificado en dispositivo (N-4).
- **E7 hecha.** Mejor resultado con Play, 3 por sección con "Ver todo (N)", foco del campo al abrir.
- **E8 hecha.** Fuentes con problemas primero, "+" en la cabecera, "Música descargada" arriba y "Almacenamiento",
  perfil visible y cambiable en Tú.
- **E9 hecha.** Toda la interfaz en recursos, en inglés (por defecto) y español: el asistente, la notificación, el
  menú, Inicio, Buscar, Biblioteca, Reproduciendo, Tú, todas las páginas internas de Ajustes (Fuentes, Salidas, Motor,
  Ecualizador, Almacenamiento, Reproducción, Letras, Diagnóstico, Tidal, servidores, carpetas de red, reglas de copia),
  Playlists, Información de canción, descargas, Cast/DLNA y Bluetooth. También los textos que arma el reproductor
  (etapas y resumen de la ruta de señal, niveles, avisos, modos) y los mensajes de la biblioteca (errores de conexión,
  avance de Tidal), que siguen el idioma de la interfaz (D-168). Selector de idioma en Tú › Apariencia (Android 13+).
  **Quedan en español a propósito:** el registro de diagnóstico que se copia para el informe (para el desarrollador),
  los resultados de la prueba de salida directa (informe técnico) y los nombres internos de los presets del
  ecualizador, que se muestran traducidos (D-168).
- **E10 hecha.** Me gusta en la notificación (y en Android Auto); widgets con la paleta Ambient en claro y oscuro;
  pestañas de Android Auto en el orden Recientes, Me gusta, Playlists, Álbumes (Artistas dentro de Álbumes). La
  notificación ya mostraba la portada de la copia que suena (`Player.loadMeta` usa la portada de esa copia) y no pone
  la calidad en el campo del artista (O-3): no hizo falta cambiarla.
- **E11 parcial.** Áreas táctiles de 44 dp donde faltaban (selectores, botones de texto, pastillas de filtros y de
  Buscar, Play sobre las portadas de Inicio, botones chicos de salidas, Tidal y playlists); lo visible no cambia de
  tamaño salvo los selectores (36 → 44 dp). **Falta, en dispositivo:** contraste con portadas extremas, texto al
  200 %, TalkBack, "Quitar animaciones" y perfiles de rendimiento.
- Pruebas nuevas: capturas del asistente (80-85) y del modo claro (90-93) en `app/build/screens`.
- **Pruebas intermitentes en CI, resueltas.** (1) Las pruebas de pantallas usan `StandardTestDispatcher` y se
  desplazan arrastrando el dedo, en vez del despachador sin confinar que medía la UI desde dos hilos. (2) `tap()` usa la
  acción de la semántica sobre el nodo visible: un toque inyectado mientras la página aún se movía caía en la posición
  vieja. (3) En `OfflineTest` los contadores son atómicos: las descargas en paralelo perdían una cuenta (3 en vez de 4).
  (4) Las pruebas que comparan textos fijan el idioma (`qualifiers = "es"`). 148 pruebas en verde.
