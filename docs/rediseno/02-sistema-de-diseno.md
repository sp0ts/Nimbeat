# Sistema de diseño "Ambient"

Ambient es el diseño único de Nimbeat (D-150). La idea central: **la música tiñe la app**. El fondo es una malla suave
con el color de la portada que suena; las superficies son vidrio translúcido; la navegación y el minirreproductor
flotan como píldoras. El contenido manda y la interfaz se aparta.

Base: Material 3 (componentes, accesibilidad, convenciones de Android). Ambient cambia la piel, no el comportamiento.

## 1. Color

### 1.1 Superficies y texto

| Token | Claro | Oscuro | Uso |
|---|---|---|---|
| `bg` | `#F7F4F3` | `#140E12` | Fondo de la app, debajo de la malla |
| `ink` | `#1B1418` | `#F5EEF2` | Texto principal, íconos, botón primario |
| `muted` | `#5E5459` | `#C9B8C2` | Texto secundario (contraste ≥ 4,5:1 sobre `bg` y sobre `glass`) |
| `glass` | `#FFFFFF` al 66 % | `#FFFFFF` al 7 % | Tarjetas, barra de navegación, minirreproductor |
| `glassLine` | `#FFFFFF` al 80 % | `#FFFFFF` al 11 % | Borde de 1 dp del vidrio |
| `line` | `ink` al 12 % | `#FFFFFF` al 12 % | Divisores y contornos |
| `chip` | `ink` al 6 % | `#FFFFFF` al 8 % | Fondo de chips y botones tonales |
| `primary` | `#1B1418` | `#F5EEF2` | Botón de reproducir, chip activo |
| `onPrimary` | `#FFFFFF` | `#140E12` | Texto sobre `primary` |
| `sheet` | `#FBF8F8` | `#211820` | Hojas inferiores y diálogos (opacas, no vidrio) |
| `skeleton` | `ink` al 8 % | `#FFFFFF` al 8 % | Esqueletos de carga |

**El acento es la tinta.** Ambient no usa un color de marca en botones: el botón primario es `ink`. El color lo pone la
portada (malla) y el estado (calidad, avisos). Así ninguna portada puede chocar con un acento fijo.

### 1.2 Estado y calidad

| Token | Claro | Oscuro | Uso |
|---|---|---|---|
| `ok` / `okBg` | `#16683A` / `#E3F1E8` | `#7FDCA4` / verde al 14 % | Bit-perfect, sincronizado |
| `warn` / `warnBg` | `#7A410C` / `#F6E9DA` | `#F2C08A` / ámbar al 14 % | Sin pérdida procesado, escaneando, parcial |
| `bad` / `badBg` | `#9A2C25` / `#F8E1DE` | `#FF9E92` / rojo al 14 % | Alterado, error, sin conexión |

Los tres niveles de calidad (D-71) usan **color + forma + texto**, nunca solo color: punto lleno (bit-perfect),
punto con anillo (procesado), punto hueco con borde (alterado), y siempre la palabra.

### 1.3 Colores de fuente

Un color por fuente (D-175), el mismo en la nube de Home, los chips de Library y Search y los puntos de copias.
Paleta del prototipo, claro / oscuro, en orden de asignación: Dropbox `#1F5FD1` / `#7FA8FF`, carpeta de red
`#1A7A43` / `#6FD39B`, teléfono `#C23B22` / `#FF8A73`, Tidal `#4A4550` / `#D6D0DA`, servidor `#7B3FC4` / `#C29BFF`, y
para las siguientes fuentes `#0E7C86` / `#6FD6DE`, `#A2451B` / `#FFA77A`, `#5B6B1E` / `#C3D46F`. Detalle de la
asignación en `05-fidelidad.md`.

### 1.4 Malla de la portada y color de reposo

- **Malla:** 3 manchas radiales difuminadas sobre `bg`, con colores tomados de la portada (`m1`, `m2`, `m3`).
  Se calcula una vez por canción (no por cuadro) y cambia con un fundido de 300 ms.
- **Regla de contraste (N-4, D-104):** antes de usar un color de la portada se ajusta su luminosidad hasta que `ink`
  y `muted` tengan contraste ≥ 4,5:1 sobre la malla. Si la portada no da un color usable (casi blanca, casi negra o
  gris), se usa el **color de reposo**.
- **Color de reposo (R-11):** las 6 paletas de antes pasan a ser el tono que usa la app cuando no suena nada o con
  "Color de la portada" apagado: Nocturne `#B9A3E8`, Midnight `#8FB4F0`, Forest `#8FD1A8`, Amber `#F0B86E`,
  Wine `#E8A0B8`, Graphite `#D6D6DC`. Por defecto, Nocturne.
- **Tema (D-151):** Sistema (por defecto), Claro u Oscuro.

## 2. Tipografía

- **Hanken Grotesk** (OFL) para toda la interfaz. **JetBrains Mono** (ya incluida) para datos técnicos: formato, kHz,
  bits, tiempos, rutas.
- Cifras tabulares en tiempos, contadores y tamaños.

| Estilo | Tamaño / interlineado | Peso | Uso |
|---|---|---|---|
| `display` | 34 / 40 | 800 | Título de pestaña (Home, Library…) |
| `headline` | 24 / 30 | 800 | Título de detalle (álbum, artista) |
| `title` | 18 / 24 | 700 | Título de sección, título en el reproductor |
| `body` | 15 / 22 | 500 | Texto general, filas |
| `bodyStrong` | 15 / 22 | 700 | Título de fila |
| `label` | 13 / 18 | 700 | Chips, botones, pestañas |
| `caption` | 12 / 16 | 600 | Subtítulos, metadatos |
| `mono` | 12 / 16 | 500 | Formato y datos técnicos |

Respeta el tamaño de fuente del sistema (unidades `sp`); con 200 % las filas crecen en alto, no se cortan.

## 3. Forma, espacio y elevación

| Token | Valor | Uso |
|---|---|---|
| `radius.xs` | 8 dp | Portadas chicas en filas |
| `radius.sm` | 12 dp | Portadas en cuadrícula, campos |
| `radius.md` | 20 dp | Tarjetas |
| `radius.lg` | 28 dp | Hojas inferiores, barra y minirreproductor (píldora) |
| `radius.full` | 50 % | Chips, botones redondos |
| `space` | 4 · 8 · 12 · 16 · 20 · 24 · 32 dp | Escala de espacios; margen lateral 20 dp |
| `touch` | ≥ 48 dp (mínimo absoluto 44 dp) | Toda área tocable |

Sin sombras duras: el vidrio se separa del fondo por el borde `glassLine` y, en claro, una sombra difusa de 24 dp al 8 %.

## 4. Movimiento

| Token | Duración | Curva | Uso |
|---|---|---|---|
| `motion.fast` | 150 ms | estándar | Pulsaciones, chips, interruptores |
| `motion.base` | 220 ms | énfasis desacelerado | Cambio de pestaña, hojas, expandir |
| `motion.slow` | 300 ms | estándar | Abrir el reproductor, fundido de la malla |

- Respuesta visual < 100 ms a todo toque (estado presionado inmediato).
- **Reducir movimiento** (ajuste del sistema "Quitar animaciones"): sin desplazamientos ni escalas; solo fundidos ≤ 150 ms.
- Nada se anima en bucle salvo el indicador de "sonando" y el escaneo, que se detienen con reducir movimiento.

## 5. Componentes

| Componente | Descripción | Estados |
|---|---|---|
| `AmbientBackground` | Malla de la portada o del color de reposo detrás de cada pantalla | claro, oscuro, sin portada |
| `GlassCard` | Tarjeta de vidrio, radio 20 dp, borde 1 dp | normal, presionada |
| `PillNavBar` | Barra flotante con 4 destinos (Home, Library, Search, You); ícono + etiqueta | seleccionada (píldora `chip`), foco |
| `NavRail` | La misma navegación en lateral desde 600 dp | ídem |
| `MiniPlayer` | Píldora sobre la barra: portada, título, artista, **chip de salida**, play/pausa | sonando, en pausa, cargando, error |
| `OutputChip` | Punto de calidad + nombre corto de la salida ("Q11"); abre la hoja de Sonido | bit-perfect, procesado, alterado, remoto |
| `SoundSheet` | Hoja de Sonido: estado de la ruta, salidas, ecualizador sí/no, "Make it bit-perfect" | — |
| `QualityDot` / `QualityStrip` | Punto y franja de calidad con el paso que cambió (N-1) | 3 niveles |
| `SignalPath` | Ruta de 6 pasos con nombre claro y una línea de detalle cada uno | normal, paso cambiado |
| `SourceCloud` | Nube de fuentes proporcional a las canciones, con leyenda | 1 a 4 fuentes, "+N" |
| `SourceChips` | Fila de filtros por fuente con color y cantidad | seleccionado, sin conexión (punteado) |
| `StatusLine` | Línea de estado bajo el saludo (H-2) | ok, escaneando, aviso |
| `CoverTile` / `TrackRow` | Portada con título y fila de canción | normal, sonando, sin conexión, skeleton |
| `SectionHeader` | Título de sección + "See all" | — |
| `Banner` | Aviso de una línea con acción ("NAS is offline · Retry") | info, aviso, error |
| `EmptyState` | Ilustración simple + texto + una acción | — |
| `Skeleton` | Bloques con pulso suave (sin pulso con reducir movimiento) | — |
| `SetupStep` | Paso del asistente: título, ayuda, opciones, barra de progreso, Saltar | — |

## 6. Reglas de redacción

- Inglés por defecto, español como opción (D-152). Frases cortas, sin jerga cuando hay una palabra común.
- Los datos técnicos se muestran tal cual (24/96, DSD64, LDAC) y en `mono`.
- La calidad se dice con hechos: "Bit-perfect path", "Lossless, processed · Processing: EQ", "Altered · Output: re-encoded to LDAC".
- Detalles con personalidad, sin exagerar: "6 steps · nothing changed".
