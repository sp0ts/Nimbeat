# 05 · Etapa de fidelidad: especificación técnica

Este documento es el encargo completo para implementar la **etapa de fidelidad** (D-170): que la app se vea y se
comporte igual que el prototipo aprobado, pantalla por pantalla, ícono por ícono y color por color. Está escrito
para que otro agente lo ejecute sin la conversación de diseño; quien revisa compara cada etapa contra este texto.

Idioma de trabajo: **español** (documentos, commits, PR, mensajes al usuario). Textos de la app: inglés por
defecto y español en `values-es` (D-152).

## 1. Reglas que no se negocian

1. **No se pierde ninguna función.** El inventario es el de `01-auditoria.md` (I-01 a I-85). Si una función no
   tiene lugar en el prototipo, va donde dice este documento; si no lo dice, se pregunta al usuario.
2. **No se inventan funciones.** La única función nueva aprobada en esta etapa es el historial de escucha (D-174).
3. **No se cambia el motor de audio** (`:engine`, `player/` salvo lo que la UI necesite leer). D-10 a D-16 y D-90
   a D-92 siguen vigentes.
4. **No se fusiona el PR** ni se escribe en `main`. Nada de forzar pushes ni reescribir historia.
5. **No se guardan secretos** en el repositorio. Las claves de Tidal llegan por los secretos de GitHub.
6. **Ninguna prueba se salta, se desactiva ni se pone en cuarentena** para que la CI pase. Si un texto cambia, se
   actualiza la prueba.
7. **Decisiones nuevas** (aunque sean menores) se registran en `docs/DECISIONS.md` con el siguiente ID libre
   (hoy D-177) y se marcan "revisable en el PR".
8. **Reglas de diseño permanentes:** 60 fps; respuesta visual en menos de 100 ms; animaciones de 150 a 300 ms;
   esqueletos en vez de spinners; listas largas perezosas (`LazyColumn`/`LazyVerticalGrid` con `key`); respetar
   "reducir movimiento"; WCAG 2.2 AA (contraste 4,5:1 en texto, 3:1 en íconos y bordes de control); áreas
   táctiles de 48 dp como mínimo (44 dp visibles); TalkBack con etiquetas útiles; texto al 200 % sin cortes.
9. **Material 3 como base de comportamiento** (atrás del sistema, hojas modales, foco, ripple), con la apariencia
   del prototipo.
10. **Mod Aurora** (`sp0ts/ModAurora`) es solo referencia; lo que se porte lleva atribución.

## 2. Punto de partida

- Rama: `claude/epic-johnson-uzsbpr`, PR borrador https://github.com/sp0ts/Nimbeat/pull/5 hacia `main`.
  Si el entorno del agente exige otra rama, se crea desde `origin/claude/epic-johnson-uzsbpr` y se abre un PR
  borrador **hacia `claude/epic-johnson-uzsbpr`** (no hacia `main`).
- Stack: Kotlin 2.2.20, Compose BOM 2025.09.01, Material 3, Room, Media3, AGP 8.13, compileSdk 36, minSdk 28.
  Módulos `:app` (UI), `:library` (biblioteca, Room), `:engine` (C++), `:lab`.
- La UI está en `app/src/main/java/app/nimbeat/ui/`. Lo más tocado: `Theme.kt` (tokens, objeto `Nb`),
  `Components.kt`, `Icons.kt`, `RootScreen.kt` (barra, mini, navegación), `HomeScreen.kt`, `LibraryScreen.kt`,
  `LibraryTiles.kt`, `PlayingScreen.kt`, `SettingsScreen.kt`, `SettingsPages.kt`, `SettingsSources.kt`,
  `Outputs.kt`, `EqualizerScreen.kt`, `LyricsScreens.kt`, `TidalSettings.kt`, `Setup.kt`, `DownloadUi.kt`.
- Pruebas de pantalla: `app/src/test/java/app/nimbeat/ui/AppScreensTest.kt` (Robolectric, buscan textos y
  descripciones). `FidelityShotsTest.kt` es la herramienta de capturas (sección 4), salteada en la CI.
- CI: `.github/workflows/android.yml` (motor, pruebas, APK). El paso "Comprobar las claves de Tidal" dice cuántas
  de las 4 claves llegaron, sin mostrarlas. El APK sale como artefacto `nimbeat-apk`.
- Compilar y probar en este entorno: `export ANDROID_HOME=/opt/android-sdk` y
  `./gradlew :app:testDebugUnitTest --console=plain` (la suite completa tarda varios minutos; usar `--tests` para
  una clase mientras se trabaja). El motor nativo necesita FFmpeg/soxr compilados: si no están, compilar solo lo
  que hace falta para las pruebas de `:app` o dejar que la CI lo haga.

## 3. Fuentes de verdad, en orden

1. Las decisiones D-170 a D-176 y este documento.
2. **El prototipo aprobado**: `docs/rediseno/fidelidad/prototipo/` (5 páginas + asistente). Medidas en px del
   prototipo = dp en Android; tamaños de letra en px = sp. El "dispositivo" mide 390 × 800.
   - Estilos: `prototipo/home/app.css` (idéntico en las 5 carpetas). Lógica y textos: `app.js`. Datos: `data.js`.
   - Vistas: `V.home`, `V.shelf`, `V.history`, `V.lib`, `V.album`, `V.artist`, `V.playlist`, `V.search`, `V.sall`,
     `V.you`, `V.setpage`, `V.dac`, `V.eq`, `V.sources`, `V.srcpage`, `V.path`.
   - Hojas: `SH.sound`, `SH.menu`, `SH.copies`, `SH.profile`, `SH.info`, `SH.filter`, `SH.addsrc`, `SH.ssel`,
     `SH.lang`, `SH.lmenu`, `SH.amenu`, `SH.armenu`, `SH.import`.
   - Portadas ilustradas: `COV` y `svgc()` en `app.js` (solo para datos de prueba, nunca en la app).
3. Las referencias capturadas: `docs/rediseno/fidelidad/referencias/{light,dark}-NN-nombre.jpg` (390 px de ancho)
   y `light-w0..w5.jpg` (asistente).
4. `02-sistema-de-diseno.md` y `03-pantallas.md` para comportamiento y estados que el prototipo no muestra.
5. Los íconos: `docs/rediseno/fidelidad/iconos.json` (44 trazados, viewBox 24, trazo 1,8, puntas y uniones
   redondas, sin relleno).

## 4. Herramientas

**Ver el prototipo**

```bash
cd docs/rediseno/fidelidad/prototipo && python3 -m http.server 8765
```

Abrir `http://localhost:8765/home/` (o `library/`, `player/`, `search/`, `you/`, `asistente/`). El panel lateral
cambia tema, estados (cargando, vacío, error) y ancho (tablet).

**Capturar el prototipo** (ya están en `referencias/`; solo si hiciera falta regenerarlas):

```bash
node docs/rediseno/fidelidad/herramientas/capturar-prototipo.js /tmp/proto-capturas
```

(con el servidor de arriba levantado; `PROTO_URL` cambia la dirección). Chromium y Playwright ya están instalados.

**Capturar la app** (Robolectric, 390 × 800 dp, claro y oscuro):

```bash
NIMBEAT_SHOTS=1 ./gradlew :app:testDebugUnitTest --tests 'app.nimbeat.ui.FidelityShotsTest' --console=plain
```

Deja `app/build/fidelity/{light,dark}-NN-nombre.png`. Cada paso se llama **igual que su referencia**; al crear o
mover pantallas, se agregan o renombran pasos en `capture()` para que los nombres coincidan. Si un paso falla,
escribe `FIDELITY FAIL` en la salida y deja `nombre-fallo.png`.

**Armar láminas** (referencia a la izquierda, app a la derecha):

```bash
python3 docs/rediseno/fidelidad/herramientas/laminas.py app/build/fidelity docs/rediseno/fidelidad/laminas/etapa-05 light-01
```

El tercer argumento filtra por prefijo. Escribe `indice.md` con las parejas y las que faltan.

## 5. Datos de prueba iguales al prototipo (etapa F0)

Para que la comparación sea justa, `FidelityShotsTest` debe usar los datos de `data.js`, no las 3 canciones de
hoy:

- Fuentes de `NB.SRC`: Dropbox (1,712), NAS por SMB (1,292), Phone (1,204), Tidal (410), Jellyfin (312), con sus
  estados. Las cantidades se pueden completar con filas sintéticas insertadas directo con el DAO.
- Álbumes de `NB.ALB` con sus pistas, años, calidad y copias (`src`); playlists de `NB.PL`; historial de
  `NB.HIST`.
- Portadas: renderizar cada `COV[k]` del prototipo a PNG de 600 × 600 (con Playwright) y guardarlas como recursos
  de prueba en `app/src/test/resources/fidelity/covers/`. No van en el APK.
- Reproduciendo: "Un millón de años luz" de "Canción Animal", 2:41 de 5:18, FLAC 24/96 en el FiiO Q11 exclusivo.
  Si el estado del DAC no se puede simular sin tocar el motor, agregar un gancho `internal ...ForTest` en `Player`
  como `showQueueForTest` (solo estado de UI) y documentarlo.
- Diferencias aceptadas en las láminas: la barra de estado del teléfono y lo que dependa de hardware real que no
  se pueda simular. Todo lo demás debe coincidir.

## 6. Tokens (etapa F1)

Los colores base ya coinciden. Hay que agregar los que faltan a `Schemes.Light` / `Schemes.Dark` en `Theme.kt`
y exponerlos en `Nb` (nombres sugeridos entre comillas invertidas). Valores exactos en `app.css`, selectores
`.device` (claro) y `.device.dark` (oscuro).

| Token | Prototipo (claro / oscuro) | App hoy | Estado | Solución |
|---|---|---|---|---|
| Fondo | #F7F4F3 / #140E12 | #F7F4F3 / #140E12 | Igual | Igual |
| Tinta (texto y primario) | #1B1418 / #F5EEF2 | #1B1418 / #F5EEF2 | Igual | Igual |
| Texto secundario | #5E5459 / #C9B8C2 | #5E5459 / #C9B8C2 | Igual | Igual |
| Hoja | #FBF8F8 / #211820 | #FBF8F8 / #211820 | Igual | Igual |
| Estados ok / aviso / error | #16683A, #7A410C, #9A2C25 (oscuro #7FDCA4, #F2C08A, #FF9E92) + fondos #E3F1E8, #F6E9DA, #F8E1DE | Mismos colores de texto; sin fondos propios | Cerca | Se agregan los 3 fondos de banner |
| Vidrio (tarjetas, barra, chips) | Blanco 66 % / 7 %, borde blanco 80 % / 11 % | Superficie opaca #FDFCFC / #1F191D | Distinto | Tokens `glass` y `glassLine` |
| Fondo de chip de ícono | Tinta 6 % / blanco 8 % | surface2 #EFE9EA | Distinto | Token `chip` |
| Esqueleto | Tinta 8 % / blanco 8 % | Variable | Cerca | Token `skeleton` |
| Línea | Tinta 12 % / blanco 12 % | Tinta 12 % / blanco 12 % | Igual | Igual |
| Pestaña / chip elegido | Relleno de tinta, texto blanco | `selected` #E4DBDE / #3A3036 con texto de tinta | Distinto | Elegido = primario |
| Malla del fondo | Pasteles de la portada a opacidad plena en 3 elipses (ej. #F3C9C4, #E9D3E8, #DCE6F0; oscuro #3A2440, #4A1C22, #1E2436) | Color de acento al 38 %, 20 % y 60 % en 3 círculos enormes | Distinto | Geometría y colores del prototipo |

#### Tipografía

| Uso | Prototipo | App hoy | Estado |
|---|---|---|---|
| Título de pantalla | 32 · ExtraBold · −0,8 · alto 1,05 | 30 ExtraBold (Home) / M3 headline en otras | Distinto |
| Título de álbum o artista | 28 · ExtraBold · −0,8 | 24–26 ExtraBold | Cerca |
| Título en Reproduciendo | 24 · ExtraBold | 24 ExtraBold | Igual |
| Título de sección | 18 · ExtraBold, en oración | 12 · Bold · mayúsculas · espaciado 1 | Distinto |
| Título de fila | 15 · Bold | 15–16 · SemiBold | Cerca |
| Texto secundario | 13 · Medium · #5E5459 | 13–14 · Regular | Cerca |
| Chip, pestaña | 13,5 · Bold | 14 · SemiBold | Cerca |
| Botón | 14,5 · ExtraBold | 14 · Bold (o solo texto) | Distinto |
| Insignia de calidad | 11 · ExtraBold · blanco sobre negro 72 % | 10–11 mono sobre claro | Distinto |
| Datos técnicos | Hanken (FLAC · 24 bit / 96 kHz) | JetBrains Mono | Distinto |

#### Radios, sombras y desenfoque

| Elemento | Prototipo | App hoy | Estado |
|---|---|---|---|
| Tarjeta y grupo | 22 | 16 | Distinto |
| Portada de grilla y estante | 16 | 12–16 | Cerca |
| Portada en fila | 10 | 8 | Cerca |
| Botón, chip, campo | 22 / 20 | 22 | Igual |
| Mini | 24 | 24 | Igual |
| Barra | 32 | 32 | Igual |
| Hoja | 28 arriba | 28 | Igual |
| Sombra de portada | 0 12 30 negro 18 % | ninguna | Distinto |
| Sombra de barra y mini | 0 10 30 (40,20,30) 12–14 % | ninguna | Distinto |
| Desenfoque de barra, mini y hojas | 20 | ninguno | Distinto |

Tokens nuevos, con su valor:

| Token | Claro | Oscuro | Uso |
|---|---|---|---|
| `glass` | `#FFFFFF` al 66 % | `#FFFFFF` al 7 % | Tarjetas, grupos, chips, botones de ícono, barra, mini |
| `glassLine` | `#FFFFFF` al 80 % | `#FFFFFF` al 11 % | Borde de 1 dp de todo lo de vidrio |
| `chip` | `#1B1418` al 6 % | `#FFFFFF` al 8 % | Fondo del ícono de 36 en filas (`.ico`) |
| `skeleton` | `#1B1418` al 8 % | `#FFFFFF` al 8 % | Esqueletos (`.sk`) |
| `okBg` / `warnBg` / `badBg` | `#E3F1E8` / `#F6E9DA` / `#F8E1DE` | `#6FD39B` 14 % / `#F0B86E` 14 % / `#FF786E` 14 % | Banners |
| `barDark` | — | `rgb(40,28,36)` al 90 % | Barra y mini en oscuro (`.device.dark .nav`, `.mini`) |
| `primary` / `onPrimary` | `#1B1418` / `#FFFFFF` | `#F5EEF2` / `#140E12` | Lo elegido: pestaña, chip, segmentado, botón principal, interruptor |

**Malla del fondo** (`.app` en `app.css`): fondo `bg` y tres degradados radiales elípticos, cada uno de su color
pleno a transparente al 70 %:

1. elipse 90 % × 45 % del ancho y alto, centrada en (15 %, 0 %), color `m1`;
2. elipse 70 % × 40 %, centrada en (100 %, 20 %), color `m2`;
3. elipse 80 % × 50 %, centrada en (50 %, 100 %), color `m3`.

Los colores salen de la portada que suena (`CoverColor.kt`): en claro, tonos pastel de la portada (luminosidad
HSL 85 a 92 %, saturación ≤ 55 %), como `lt` en `data.js` (ej. `#F1C4C2`, `#F6DAD3`, `#FBF1EF`); en oscuro,
tonos profundos (luminosidad 12 a 22 %), como `tint` (`#8E2A33`, `#3A1416`, `#1C0B0D`). Sin portada o con "Colour
from the cover" apagado, las tres salen del color de reposo de la paleta elegida. El cambio de color dura 300 ms.
El texto nunca baja de 4,5:1 sobre la malla (D-161). Reproduciendo usa la misma malla con más intensidad
(`.player` en `app.css`).

**Sombras** (Compose `Modifier.shadow` con `ambientColor`/`spotColor` = `rgb(40,20,30)`): portada grande
`0 12 30` al 18 %; barra y mini `0 10 30` al 12–14 %; hoja `0 -10 40` negro al 20 %.

**Desenfoque** (D-176): barra, mini y hojas con Haze (`dev.chrisbanes.haze`, Apache 2.0, versión estable con al
menos dos semanas) en Android 12+, radio 20 dp. En Android 9 a 11, `glass` sube a 90 % de opacidad y no se
desenfoca. Nunca desenfocar listas ni portadas.

**Tipografía:** crear estilos propios (no la escala M3 por defecto) en `Theme.kt`, con Hanken Grotesk:
`screenTitle` 32/34 ExtraBold −0,8; `albumTitle` 28/31 ExtraBold −0,8; `playerTitle` 24/28 ExtraBold; `section`
18/23 ExtraBold; `cardTitle` 17/22 ExtraBold; `rowTitle` 15/20 Bold; `body` 15/22 Medium; `secondary` 13/18 Medium
color `muted`; `chip` 13,5/18 Bold; `button` 14,5/18 ExtraBold; `navLabel` 13,5 ExtraBold; `badge` 11 ExtraBold
+0,2; `overline` 12 Bold mayúsculas +0,6 (solo "SETTINGS", "OUTPUTS", "PLAYING", "TOP RESULT"). Los datos técnicos
(FLAC · 24 bit / 96 kHz, kbps) van en Hanken, no en mono, salvo en la ruta de señal y Diagnóstico.

## 7. Colores por fuente (D-175, etapa F1)

| Orden | Preferido para | Claro | Oscuro |
|---|---|---|---|
| 0 | Dropbox (nube) | `#1F5FD1` | `#7FA8FF` |
| 1 | Carpeta de red (SMB, SFTP, FTP, WebDAV) | `#1A7A43` | `#6FD39B` |
| 2 | Este teléfono | `#C23B22` | `#FF8A73` |
| 3 | Tidal | `#4A4550` | `#D6D0DA` |
| 4 | Servidor (Jellyfin, Plex, Navidrome, Subsonic) | `#7B3FC4` | `#C29BFF` |
| 5 | Siguientes fuentes | `#0E7C86` | `#6FD6DE` |
| 6 | Siguientes fuentes | `#A2451B` | `#FFA77A` |
| 7 | Siguientes fuentes | `#5B6B1E` | `#C3D46F` |

- La primera fuente de cada tipo toma su color preferido si está libre; si no, el primer color libre en el orden
  5, 6, 7, 0, 1, 2, 3, 4; con más de 8 fuentes se repite el ciclo.
- Se guarda en `SourceEntity` como `@ColumnInfo(defaultValue = "-1") val colorIndex: Int = -1` con una
  `AutoMigration(from = 13, to = 14)`. Al arrancar, las fuentes con −1 reciben color en orden de `id`. Borrar una
  fuente no cambia el color de las demás.
- Un solo lugar resuelve el color (`Nb.sourceColor(source)`), usado por la nube de Home, los chips de Library y
  Search, los puntos de copias, la lista de Sources y la hoja de copias. Se reemplazan `Nb.cloud`, `phone`,
  `tidal`, `server` y `network` donde hoy pintan fuentes.

## 8. Íconos (etapa F2)

`iconos.json` trae los 44 íconos del prototipo con su uso, el ícono equivalente de la app y el estado:

- 1 igual (cast): se deja.
- 6 solo grosor (down, heart, heartf, download, plus, link): trazo 1,8 y puntas redondas.
- 28 distintos: se reemplaza el trazado por el del prototipo, exacto.
- 9 faltan (filter, bt, clock, info, palette, wrench, globe, play2, trash): se agregan.
- 18 íconos de la app no tienen par en el prototipo (Settings, Network, Speaker, RepeatOne, Up, Edit, Sort, Note,
  Image, Minus, Share, Unified, HiRes, DsdBars, Disc, Tidal, Dice, Stop): se redibujan con el mismo lenguaje
  (viewBox 24, trazo 1,8, contorno, puntas redondas) y se muestran en la lámina de íconos para aprobación.

Implementación: `Icons.kt` construye `ImageVector` con `PathParser` a partir de los `d` del JSON
(`stroke = SolidColor(Color.Black)`, `strokeLineWidth = 1.8f`, `StrokeCap.Round`, `StrokeJoin.Round`, sin relleno),
pintados con `tint` del color del contexto. Tamaño por defecto 20 dp; 22 en la barra; 24 en Reproduciendo.
Entregable: lámina `laminas/etapa-02/iconos.png` con prototipo y app, uno al lado del otro.

## 9. Componentes (etapa F3)

Cada componente nuevo o rehecho va en `ui/components/` (o en `Components.kt` si es pequeño), con `@Preview` en claro
y oscuro, `Modifier` como primer parámetro opcional y contenido por lambdas (ver `chrisbanes-skills` si están
disponibles). Las medidas salen del selector indicado en `app.css`.

| Componente | Selectores en `app.css` | Medidas clave |
|---|---|---|
| `AmbientBackground` | `.app`, `.player`, `--m1..--m3` | Sección 6 |
| `GlassCard` / `GlassGroup` | `.card`, `.grp`, `.grp>*+*` | Radio 22, borde 1 `glassLine`, relleno 12×14 (grupo 2×12) y divisores `line` |
| `IconButton44` | `.ib`, `.ib.plain`, `.ib.badge` | 44 × 44, radio 22, vidrio; punto de 9 en color `warn` para filtro activo |
| `PrimaryButton` / `SecondaryButton` / `SmallButton` / `TextLink` | `.btn`, `.btn.sec`, `.btn.sm`, `.lnk` | Alto 44, radio 22, relleno 0×18, 14,5 ExtraBold, ícono 18 con espacio 8 |
| `Chip` / `SourceChips` | `.chips`, `.chip`, `.chip[aria-pressed]`, `.chip.off`, `.chip .n`, `.dot` | Alto 40, radio 20, relleno 0×13, 13,5 Bold; elegido = `primary`; punto 9; cantidad en `muted` |
| `SegmentedPill` | `.tabs`, `.tabs button[aria-selected]`, `.seg` | Contenedor radio 24, relleno 4, separación 2; opción alto 40, radio 20, 13,5 Bold `muted`; elegida `primary` |
| `CoverTile` / `QualityBadge` / `CopyDots` | `.cv`, `.alb`, `.q`, `.copies`, `.shelf`, `.pbtn` | Portada radio 16 con sombra; insignia abajo-izquierda 11 ExtraBold blanco sobre `#140E12` al 72 %, radio 8, relleno 2×7; botón play blanco de 44 abajo-derecha en estantes |
| `ListRow` / `RowIcon` / `GroupLabel` | `.li`, `.li .tx`, `.li.on`, `.ico`, `.glab` | Alto mínimo 56, separación 12; ícono en chip 36 radio 12; título 15 Bold y secundaria 13 |
| `Toggle` | `.tog`, `[aria-checked=true] .tog` | 44 × 26, radio 13; apagado `line`, encendido `primary`; perilla de 20 (blanca apagado, `onPrimary` encendido); área táctil 48 |
| `Banner` | `.banner`, `.banner.ok/.warn/.bad` | Radio 18, fondo `okBg/warnBg/badBg`, texto del color de estado |
| `EmptyState` / `Skeleton` | `.empty`, `.sk`, `.sk::after` | Brillo animado que se apaga con "reducir movimiento" |
| `SearchField` | `.field`, `.field input` | Alto 48, radio 24, vidrio, lupa 20, borrar con × |
| `MiniPlayer` / `OutputChip` / `MiniProgress` | `.mini`, `.mini .tx`, `.och`, `.pp`, `.prog` | Radio 24, relleno 7, sobre la barra a 84; portada 44 radio 12; chip alto 44 radio 22 con ícono de salida, nombre corto 12,5 ExtraBold y punto de calidad; play 44 `primary`; progreso de 2 |
| `PillNavBar` / `NavRail` | `.nav`, `.nav button`, `.nav button[aria-current]`, variantes `.device.wide` | Barra radio 32, relleno 5, márgenes 12/14; botón alto 52 radio 26; elegido `primary` con nombre; resto solo ícono `muted`. Riel ≥ 700 dp: ancho 84, botones de 64 con nombre 12 |
| `Sheet` / `RadioRow` / `OptionRow` | `.sheet`, `.veil`, `.handle`, `.opt`, `.radio` | Radio 28 arriba, fondo `sheet`, relleno 8×18×22, asa 36 × 4; opción alto 52; radio de 22 con borde 2 |
| `Snackbar` | `.snack` | Con acción (Undo) |
| `PlayerHeader` / `QualityStrip` / `Seek` / `Transport` / `PlayerTabs` | `.pin`, `.strip`, `.seek`, `.tr`, `.tr .big`, `.prow` | Franja radio 16 con 6 puntos unidos por línea; seek pista 6 y pulgar 14; pausa 72; píldoras de 48 radio 24; portada hasta 290 radio 26 |
| `SignalPath` | `.steps`, `.step`, `.step.chg`, `.step.alt` | Pasos numerados en círculo; cambiado y alternativo con su color |
| `StatusLine` | `.status`, `.status.warn/.scan/.bad` | Punto 8 + texto 13 |
| `CollapsingLibraryHeader` / `FastScroller` | `.lhead`, `.lmini`, `.fscroll`, `.bub` | Título que se achica; burbuja con la letra |
| `CopyLine` / `Pill` | `.copyl`, `.pill` | "● Plays from X · FLAC 16/44.1 ›" |
| `ProfileLine` | `.profl` | Ícono + perfil + "Change" |

Lo que hoy existe y cambia:

| Componente | En la app | Diferencia | Acción |
|---|---|---|---|
| AmbientBackground | Existe | Geometría y opacidades distintas | Rehacer |
| GlassCard | Existe como NbCard | Opaca, radio 16 | Rehacer |
| PillNavBar / NavRail | Existe como BottomBar | Barra de Material | Nuevo |
| MiniPlayer + OutputChip | Existe | Portada redonda, chip distinto, play suelto | Rehacer |
| SoundSheet | Existe | Contenido y orden distintos | Rehacer |
| QualityStrip (6 puntos) | No existe | Franja de texto | Nuevo |
| SignalPath (pasos numerados) | Existe | Por comparar en dispositivo (no se pudo capturar) | Ajustar |
| SourceCloud | Existe a medias | Un círculo, sin superposición | Rehacer |
| SourceChips | Existe | Íconos en lugar de puntos, chip Add | Rehacer |
| SegmentedPill | Existe como Segmented | Elegido claro, radio y relleno distintos | Rehacer |
| CoverTile + QualityBadge | Existe | Insignias arriba, franja FLAC | Rehacer |
| TrackRow | Existe | Sin portada ni puntos de fuente | Ajustar |
| ListRow + Group (ajustes) | No existe | Se usan OptionCard | Nuevo |
| Toggle 44×26 | No existe | Switch de Material | Nuevo |
| IconButton44 de vidrio | No existe | Íconos sueltos | Nuevo |
| PrimaryButton / SecondaryButton | Existe a medias | Muchas acciones son solo texto | Rehacer |
| SectionHeader | Existe como SectionLabel | Mayúsculas 12 | Rehacer |
| Banner ok / aviso / error | Existe | Sin fondos de color | Ajustar |
| RadioRow + hoja de opciones | No existe | Segmentados en página | Nuevo |
| EmptyState, Skeleton | Existe | Por revisar con los tokens nuevos | Ajustar |
| SetupStep (asistente) | Existe | Otra barra, otros controles | Rehacer |

## 10. Pantallas (etapas F4 a F8, F10)

Cada tabla viene del catastro: qué muestra el prototipo, qué muestra hoy la app y cómo se resuelve. Una etapa
está terminada cuando todas sus filas están resueltas y la lámina lo muestra. Los textos en inglés del prototipo
son los textos de la app (con su traducción en `values-es`).

### Barra de navegación y minirreproductor

Aparecen en las 4 pestañas, así que son lo primero que se nota. Hoy usan la barra de Material por defecto y un minirreproductor distinto.

Referencias: `01-home` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Barra: superficie | Vidrio: blanco 66 % (oscuro 7 %), borde blanco 80 % (11 %), desenfoque 20, sombra suave, radio 32, márgenes 12 y abajo 14 | Superficie opaca al 94 %, radio 32, sin desenfoque ni borde de vidrio | Token `glass` + desenfoque real (ver nota de rendimiento) |
| Barra: pestaña elegida | Píldora rellena de tinta #1B1418 (oscuro #F5EEF2), alto 52, radio 26, ícono y nombre en blanco, 13,5 ExtraBold | Cápsula clara #E4DBDE de 52×28 solo detrás del ícono; nombre debajo | Componente nuevo `PillNavBar` |
| Barra: pestañas no elegidas | Solo ícono, color #5E5459, sin nombre | Ícono + nombre siempre | Se ocultan los nombres; la descripción accesible se mantiene |
| Barra: íconos | home, lib, search, user del prototipo (trazo 1,8) | Home, Library, Search, You (dibujos distintos) | Etapa de íconos |
| Mini: contenedor | Vidrio radio 24, relleno 7, sombra, 84 sobre el borde, línea de progreso de 2 dentro | Tarjeta clara, sin línea de progreso visible | `MiniPlayer` nuevo |
| Mini: portada | Cuadrada 44, radio 12 | Circular (radio 22) | Cuadrada |
| Mini: chip de salida | Alto 44, radio 22, vidrio con borde; ícono USB + "Q11" 12,5 ExtraBold + punto verde a la derecha | Punto + nombre largo ("This phone") sobre fondo `selected` | `OutputChip`: ícono del tipo de salida + nombre corto + punto de calidad |
| Mini: play/pausa | Círculo de 44 relleno de tinta, ícono blanco | Ícono suelto sin círculo | Botón primario circular |
| Mini: nada sonando | No dibujado (el prototipo siempre tiene algo sonando) | "Nothing playing · What shall we play?" con ícono de aleatorio | Se mantiene la función (I-49) con la forma del mini: texto + botón circular de aleatorio |
| Riel en tablet (≥ 700 dp) | Riel vertical de 84, pestañas de 64 con nombre | Por verificar | Se captura en tablet en la etapa 3 |

### Home

La pantalla que más cambia: hoy tiene un título "Nimbeat" grande, un solo círculo y estantes con insignias técnicas.

Referencias: `01-home` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Encabezado | "Good afternoon" 24 ExtraBold como título + línea de estado con punto verde "All 5 sources up to date · 3 new albums" 13 | "Good afternoon" pequeño gris + "Nimbeat" 30 ExtraBold + "Your source is up to date" | Se quita "Nimbeat"; el saludo pasa a ser el título |
| Tarjeta "Your library" | Dentro de la tarjeta: título 17 + "Sources ›" arriba a la derecha; nube de círculos superpuestos a la izquierda; leyenda a la derecha (punto, nombre, cantidad alineada a la derecha); pie "4,318 songs · 612 in more than one source; the best copy plays first" | Etiqueta "YOUR LIBRARY" afuera en mayúsculas; un círculo grande, "3 songs" grande y explicación; leyenda abajo; "Sources ›" abajo a la izquierda | Componente `SourceCloud`: tamaño ∝ √canciones, superposición = canciones compartidas |
| Títulos de estante | En oración, 18 ExtraBold ("Keep listening") + "See all" gris a la derecha | Mayúsculas con espaciado ("RECENTLY ADDED") + "See all ›" | `SectionHeader` |
| Portada del estante | 120 de lado, radio 16, sombra; botón blanco de 44 con play negro abajo a la derecha; sin insignias | Insignia "CD" arriba a la izquierda, play negro arriba a la derecha, franja oscura "FLAC 16/44,1" abajo | `CoverTile` sin insignias en Home (la calidad se ve en Library y en el álbum) |
| Texto bajo la portada | Título 15 Bold + artista 13 gris | Igual en tamaño, sin artista | Se agrega el artista |
| Fondo | 3 manchas elípticas: 90 %×45 % arriba a la izquierda, 70 %×40 % a la derecha, 80 %×50 % abajo; color de la portada | Lavado lavanda en toda la pantalla (radio = 75 % del lado mayor) | `AmbientBackground` con las elipses y colores del prototipo |

### Library

Hoy hay 5 franjas de controles antes del primer álbum: chips, resumen, tarjeta Offline, pestañas, filtros de calidad y orden. El prototipo tiene 2.

Referencias: `02-library-albums`, `03-library-artists`, `04-library-songs`, `05-library-playlists`, `06-library-folders` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Encabezado | "Library" 32 ExtraBold + "4,318 songs from 5 sources"; botón de filtro de 44 en vidrio a la derecha | "Library" + "3 songs"; sin botón de filtro | Se agrega el botón de filtro |
| Chips de fuente | "All 4,318" relleno de tinta; los otros en vidrio con punto de color + nombre + cantidad gris | Ícono por chip (nube, red); elegido con fondo claro y borde; chip "+ Add" | `SourceChips`. "Add" se mueve: botón + en Sources y el estado vacío (la función no se pierde) |
| Resumen "3 songs · 1 album · 1 artist / One source" | No existe | Visible siempre | Se quita (el subtítulo ya lo dice) |
| Tarjeta Offline | Solo como aviso cuando no hay red; "Show only what's available" va al filtro | Tarjeta fija | Banner condicional + opción en la hoja de filtro |
| Pestañas | Píldora de vidrio radio 24, relleno 4; opciones de 40, 13,5 Bold gris; elegida rellena de tinta. Orden: Albums, Artists, Songs, Playlists, Folders | Segmentado con elegida clara; orden ... Folders, Playlists | `SegmentedPill` y orden del prototipo |
| Filtros de calidad (All, Hi-Res, DSD, CD quality, Offline) y orden | En la hoja de filtro (ver miniatura "filter") | En la pantalla | Hoja de filtro; el botón muestra un punto cuando hay filtro activo |
| Portada de álbum | Grilla de 2, radio 16, sombra; insignia de calidad abajo a la izquierda (11 ExtraBold blanco sobre negro 72 %, radio 8) | Insignia clara "CD" arriba a la izquierda + franja "FLAC 16/44,1" + insignia "DB" | `CoverTile` + `QualityBadge` |
| Texto del álbum | "Charly García · 16/44.1" + puntos de color de cada copia + "2 copies" | Sin puntos de copias | Puntos de fuente por copia |
| Songs | Play all (primario) + Shuffle (secundario) + "By artist" a la derecha; filas con portada 48 radio 10, puntos de fuente y ⋮ | Sin Play all/Shuffle; la lista queda bajo el pliegue | Fila de acciones del prototipo |
| Artists | Foto redonda 44, nombre 15 Bold, "1 album · 10 songs", chevron | Inicial en círculo, sin chevron, línea "1 artist · from the album" | `ListRow` con foto o mosaico |
| Playlists | "+ New playlist" (primario) + "Import" (secundario); grilla de mosaicos 2×2 radio 16 | "+ New", "Import link"; tarjeta "Liked" ancha; lista "YOUR PLAYLISTS" | Grilla del prototipo; "Liked songs" es el primer mosaico |
| Folders | Grupo de vidrio: ícono carpeta, fuente, ruta; Tidal y Jellyfin con ícono info "Has no folders" | Ícono de carpeta azul, "Each source has its own folders:" | Grupo del prototipo |

### Álbum y artista

Las acciones del álbum hoy son 5 textos sueltos; en el prototipo son 2 botones y un menú.

Referencias: `07-album`, `08-artist` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Volver | Botón de vidrio de 44 | Flecha suelta | `IconButton44` |
| Portada | 248, radio 22, sombra, sin insignias | Con insignia CD y franja FLAC | Sin insignias |
| Título y datos | Título 28 ExtraBold; artista 15 Bold; "1983 · 10 songs · 38 min" | Igual en estructura | Ajuste de tamaños |
| Copia que suena | Píldora "● Plays from Jellyfin · FLAC 16/44.1 ›" que abre la hoja de copias | Etiqueta "dropbox" en mono | Píldora + hoja de copias (miniatura "copies") |
| Acciones | Play (primario con ícono) + Shuffle (secundario) + ⋮ de 44 | Play, Shuffle, To queue, Add to playlist, Download como textos | To queue, Add to playlist y Download van al ⋮ (no se pierden) |
| "Offline: 0 of 3 downloaded" | No visible | Visible | Dentro del ⋮ junto a Download, y aviso si está parcial |
| Filas de canción | Número, título 15 Bold, duración debajo, ⋮; sin insignias | Insignia CD + "16/44,1" + punto por fila | Se quitan por fila; solo se marca la canción que difiere del álbum |
| Artista: encabezado | Foto redonda 168, nombre 28, "1 album · 10 songs", Play all + Shuffle + ⋮ | Inicial "S", "0 albums" (aunque hay 1) | Encabezado del prototipo; revisar y corregir el conteo "0 albums" |

### Reproduciendo

La estructura es la misma; cambian la franja técnica y la fila de abajo.

Referencias: `31-playing`, `32-playing-lyrics`, `33-playing-queue`, `34-sound-sheet` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Barra superior | ⌄ en vidrio 44 · "Playing from / Canción Animal ›" · chip de salida "Q11" · ⋮ en vidrio | ⌄ suelto · "Playing from" sin enlace · ⋮ · ícono de volumen | Igual al prototipo; el volumen va a la hoja Sound |
| Portada | Hasta 290 de lado, radio 26, sombra 0 30 60 negro al 35 %, fondo teñido con la portada | Radio 22, sin sombra; fondo lavanda | Sombra + `AmbientBackground` del reproductor |
| Título | 24 ExtraBold + "Soda Stereo · 1990"; corazón relleno a la derecha | Título 24, artista Bold + álbum (año) | Formato del prototipo |
| Franja de ruta | Tarjeta de vidrio: 6 puntos unidos; "Bit-perfect path" + "6 steps · nothing changed"; "FLAC · 24 bit / 96 kHz" + "4,608 kbps" | "Dropbox — FLAC 16/44.1 — This phone" + debajo "CD Signal path" y "1 KB" | `QualityStrip` con los 6 pasos; toca → ruta de señal (miniatura "path") |
| Barra de progreso | Pista de 6, pulgar de 14, tiempos 13 debajo, el de la derecha negativo | Línea fina con pulgar vertical; tiempo total | Slider con forma del prototipo |
| Controles | Aleatorio · anterior · pausa en círculo de 72 · siguiente · repetir; contornos de trazo 1,8 | Anterior/siguiente en círculos de fondo; íconos rellenos | Íconos del prototipo, sin círculos de fondo |
| Fila inferior | 3 píldoras de 48 (radio 24): Lyrics, Up next, Sound (la abierta se rellena de tinta) | 4 botones de ícono + nombre: Lyrics, Queue, Equalizer, "This phone ^" | Equalizer y la salida pasan a la hoja Sound (donde ya están) |
| Up next | Sobre la portada: PLAYING, ADDED BY YOU (arrastre + ×), COMING UP FROM … con candado | Tarjetas con selector "Quality: As in Settings", flechas y × | Lista del prototipo; el selector de calidad queda en el ⋮ de la cola |
| Lyrics | Líneas con hora a la izquierda, la actual resaltada en tinta | Esqueleto "Looking for the lyrics…" | Estilo del prototipo (en la app se veía cargando) |
| Hoja Sound | Título + "All sound settings ›"; banner verde de ruta; lista de salidas con radio; nota de volumen; Equalizer y Crossfeed con interruptor | "Signal path ›" y "Equalizer ›" como textos, PLAY ON vacío, búsqueda de red, "Output settings ›" | `SoundSheet` del prototipo |

### Search

La estructura ya está cerca; cambian chips, recientes y resultados.

Referencias: `09-search`, `10-search-results` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Campo | Vidrio radio 22, 48 de alto, lupa, "Artists, albums, songs" | Campo claro, "Songs, artists or albums" | `SearchField` |
| Chips de fuente | All + punto de color por fuente (filtran) | No hay | Se agregan (ya aprobado en S-2) |
| Vacía | "Recent" con reloj por búsqueda | Texto de ayuda | Recientes + ayuda debajo |
| Mejor resultado | Tarjeta de vidrio, portada 104 (redonda si es artista), nombre 22, botón play de 56 | Tarjeta más baja, portada 72, play 56 | Proporciones del prototipo |
| Grupos | Albums / Songs con títulos 18 + "See all songs (12)" | "IN YOUR LIBRARY · ARTISTS" en mayúsculas | `SectionHeader` |
| Filas | Portada 48 + punto de fuente + ⋮ | Sin portada ni punto | `TrackRow` |
| Catálogo de Tidal | Sección "From the Tidal catalogue" al final | Solo con Tidal conectado | Igual, con el estilo nuevo |

### You y Sources

You es la mayor diferencia de estructura: hoy es la cadena 01–07; el prototipo es un perfil, Sources y una lista de ajustes agrupados.

Referencias: `11-you`, `12-you-sources` (en `fidelidad/referencias/`, claro y oscuro).

| Elemento | Prototipo aprobado | App hoy | Cómo se resuelve |
|---|---|---|---|
| Perfil | Ícono + "Audiophile profile · every option in view" + "Change" | Texto sin ícono | Fila del prototipo |
| Sources | Tarjeta: nube pequeña + "5 connected · 4,318 songs" + "Manage ›" | Tarjetas PLAYING ON, LIBRARY, DOWNLOADED MUSIC | Tarjeta del prototipo; "Playing on" ya está en el chip del mini |
| Accesos | Downloaded music (312 songs) y Listening history (1,204 plays) | Tarjeta "Downloaded music" con anillo | Grupo de 2 filas con ícono en chip 36 |
| Ajustes | "SETTINGS" + buscador + 8 grupos: Playback, Sound & outputs, Library, Storage, Lyrics, Appearance & language, Advanced, About | Buscador arriba + "FROM THE FILE TO YOUR EARS" 01–07 + "The app" en mosaicos | Reorganización completa (sección "Ajustes") |
| Sources: encabezado | ← + "Sources" + "4,318 songs · 612 in more than one source" + actualizar + "+" primario | ← "01 Sources …" + "+" | Encabezado del prototipo |
| Sources: contenido | Nube grande con nombres + explicación; lista con punto de color, cantidad, estado verde y chevron | Botones "+ Add a folder…", "Connect Dropbox"… (sin fuentes) | Lista + nube; "Add" abre la hoja de agregar (miniatura "addsrc") |

### Estados del prototipo que la app aún no tiene

Se construyen desde cero con los componentes nuevos. Referencias: `35-path` (ruta de señal), `36-menu` (menú ⋮ de
canción), `37-filter` (hoja de filtro y orden), `40-copies` (hoja de copias), `38-addsrc` (agregar fuente),
`23-srcpage` (página de fuente), `39-profile` (cambiar perfil), `21-dac` (página del DAC), `22-eq` (Equalizer).

Además, todos los estados de `03-pantallas.md` (cargando con esqueleto, vacío, error, sin conexión) con los
componentes nuevos: el panel del prototipo los muestra con los botones "Cargando", "Vacío" y "Error".

## 11. You y Ajustes (etapa F9)

You queda así (`V.you`): título "You"; `ProfileLine`; tarjeta Sources (nube pequeña + "5 connected · 4,318 songs"
+ "Manage ›"); grupo con "Downloaded music" (canciones y espacio) y "Listening history" (reproducciones del mes);
"SETTINGS"; buscador de ajustes; 8 grupos: Playback, Sound & outputs, Library, Storage, Lyrics, Appearance &
language, Advanced, About. "Advanced" se ve abierto en el perfil Audiophile y plegado en Essential.

Desaparecen: la cadena "From the file to your ears" 01–07, los mosaicos de "The app", las tarjetas "Playing on" /
"Library" / "Downloaded music" grandes y los mosaicos deshabilitados "Settings backup" y "Android Auto" (D-173).
"Playing on" ya está en el chip del mini.

### Mapa completo de opciones

Ninguna opción se pierde. Las que el prototipo no dibujó se agregan como filas en el grupo indicado (D-171).

| Grupo nuevo | Viene de | Opciones que existen hoy | Filas del prototipo | Lo que falta y dónde va |
|---|---|---|---|---|
| Playback | 04 Playback | Gapless · Long pause · Pause when another app starts · Resume after a call · Pause when disconnected · Copy that plays · ReplayGain (+ songs without tags) · Avoid clipping | Gapless · Which copy plays · ReplayGain · Gain for untagged songs · Avoid clipping · When another app plays · Resume after a call · Pause when headphones disconnect · Long pause | Todas tienen lugar. Corrijo un texto del prototipo: "Long pause notice · suggests what to play" no es lo que hace la app; la fila dirá "Long pause · close the output after 5 min". |
| Sound & outputs | 07 Outputs + 06 Equalizer | Modo de salida · Volumen · DSD/DoP · Reloj del DAC · Chromecast/DLNA · Perfiles de DAC (renombrar, olvidar) · Códec Bluetooth · Ecualizador por salida · AutoEQ · Crossfeed · Balance | Grilla de salidas · FiiO Q11 settings (modo, volumen, DSD, olvidar) · Bluetooth codec · Equalizer (bandas, presets, AutoEQ, importar, uno por salida) · Crossfeed · ReplayGain · Keep DSD native | Balance no está dibujado: va como fila en la pantalla Equalizer, bajo "One equalizer per output". |
| Library | 02 Library | Artists · When the app opens · Duplicate songs · Listening history · MQA · Artist images (latest album / mosaic of 2 / of 4) · Search online · fanart.tv key | Artists from · When Nimbeat opens · Songs in several sources · Check for MQA · Artist images from the internet · fanart.tv key · Keep listening history · Clear history | El estilo de imagen (último álbum / mosaico) no está dibujado: va dentro de "Artist images". |
| Storage | 03 Storage | Download quality · Offline · Listening cache (límite, vaciar) · Download on Wi-Fi only | Use downloads when offline · Cache limit · Downloads · Clear cache | Faltan "Download quality" y "Wi-Fi only": se agregan como filas. |
| Lyrics | Lyrics (mosaico de "The app") | Where they're searched (orden) · Search LRCLIB · Tidal lyrics · Text size · Saved on the phone · Sync lyrics | Search LRCLIB · Lyrics from Tidal · Text size · Lyrics cache | El orden de búsqueda pasa a texto de ayuda al pie; "Sync lyrics" sigue en Reproduciendo › Lyrics. |
| Appearance & language | Appearance + idioma | Theme · Resting color · Color from the cover / Tint with the cover · Library picker · Language | System / Light / Dark · Colour from the cover · Resting colour (6) · Language | "Library picker" no está dibujado: va como fila. "Tint with the cover" se une con "Colour from the cover". |
| Advanced | 05 Engine + Diagnostics + Direct output | Resampling · DSD to PCM · Digital volume · Resampling filter and dither (fase 5) · Diagnostics (report, live, log) · Phone's direct output test | Resampling · DSD to PCM · DAC clock · LG Quad DAC · Diagnostics · Direct output test · Profile | "Digital volume" y "Filter and dither" van dentro de Resampling. |
| About | About | Version · Third-party licenses · Run setup again | Version · Licenses · Run setup again | Completo. |

Fuera de los grupos: **Sources** (agregar; por fuente: nombre, organizar por etiquetas o carpetas, portada de
carpeta o incrustada; Tidal y su inicio de sesión; servidores; carpetas de red) se abre desde la tarjeta Sources.
Las opciones de Tidal (qué entra a la biblioteca, seguir artistas, Me gusta en ambos sentidos, calidad en Wi-Fi y
datos, si la canción también está en la biblioteca, offline, quitar Tidal) van en la página de fuente de Tidal.

### Estilo de las páginas de ajustes

| Elemento | Prototipo | App hoy | Cómo se resuelve |
|---|---|---|---|
| Encabezado | ← en vidrio 44 + título 24 ExtraBold + "You › Settings" 13 | ← suelto + círculo numerado "04" + título; párrafo de explicación | Sin números; migas en lugar del párrafo |
| Opciones | Un grupo de vidrio radio 22 con filas de 56: título 15 Bold, valor actual en Bold debajo, chevron o interruptor | Una tarjeta por opción con explicación larga y segmentado | Filas compactas (D-172) |
| Interruptor | 44×26, encendido relleno de tinta | Switch de Material (52×32) | `Toggle` propio |
| Elegir un valor | Hoja con radios (`SH.ssel`) | Segmentado en la página | Hoja con `RadioRow` y la explicación completa |
| Equalizer | Interruptor en el encabezado; segmentado 5/10/15/Parametric; curva en vidrio; presets en chips; filas AutoEQ, Import, Save as preset, uno por salida; Balance (D-171) | Tarjetas "Equalizer", "Bands", curva con rejilla, "All to 0 dB" | Pantalla del prototipo (`V.eq`) |
| Página del DAC | Banner "Bit-perfect path"; MODE, VOLUME y DSD en segmentados; "What does this mean?"; "Forget this DAC" en rojo | Repartido en Outputs | Página propia por DAC (`V.dac`) |

### Explicaciones (D-172)

- Cada fila: título + una línea corta (≤ 60 caracteres) o el valor actual en Bold.
- Filas que abren una hoja (elegir un valor): la hoja trae las opciones con radio y, debajo, la explicación
  completa que hoy está en la tarjeta (los textos actuales de `strings.xml` se reutilizan).
- Interruptores: tocar la fila cambia el interruptor. Si la opción tiene explicación larga, la fila lleva al final
  un botón `info` de 44 dp (ícono del prototipo, descripción "About <opción>") que abre una hoja con el texto.
- Los avisos que hoy son párrafos sueltos ("Organize by and Cover are chosen per source…") pasan a esa hoja o a una
  línea de ayuda al pie del grupo.

### Buscador de ajustes

`SettingsScreen.kt` tiene 40 entradas (`Entry(title, where, words, page)`). Se actualiza `where` con el grupo nuevo
("Playback", "Sound & outputs"…) y `page` con la página nueva; se conservan las palabras clave en ambos idiomas.
Toda opción agregada en esta etapa se suma al índice.

## 12. Historial de escucha (D-174, función nueva, etapa F9)

- **Datos:** la tabla `plays` (`PlayEntity`: `sourceId`, `location`, `playedAt`) ya existe y se llena al
  reproducir. Agregar en `LibraryDao` una consulta paginada que una `plays` con `tracks` por `sourceId` y
  `location`, ordenada por `playedAt` descendente, con título, artista, álbum, portada y fuente
  (`PagingSource` o páginas de 100 con `LIMIT/OFFSET`). Agregar el conteo del mes para la fila de You.
- **Pantalla** (`V.history`, referencia: el prototipo en You › Listening history): encabezado "Listening
  history" + "What you played recently"; grupos TODAY, YESTERDAY, THIS WEEK, EARLIER (según la fecha local);
  filas `TrackRow` con portada 48, título, artista, punto de la fuente y la hora (12 sp, `muted`, alineada a la
  derecha, formato del sistema); tocar reproduce esa canción; ⋮ abre el menú de canción. Pie: "History stays on
  this phone. Turn it off or clear it in You › Library."
- **Estados:** cargando (esqueleto de filas); vacío ("Nothing played yet"); historial apagado ("Listening history
  is off" + botón "Turn on", que cambia el ajuste existente); canción que ya no está en la biblioteca: fila
  atenuada sin reproducir.
- "Clear listening history" (ajuste existente) vacía también esta pantalla. La retención existente
  (`deletePlaysBefore`) no cambia.
- "See all" del estante "Keep listening" de Home abre esta pantalla (D-159).
- Pruebas: una de DAO (agrupado y orden) y una de pantalla (vacío, con datos, apagado).

## 13. Asistente de primer inicio (etapa F11)

Referencias `light-w0` a `light-w5`; prototipo en `prototipo/asistente/`.

| Elemento | Prototipo | App hoy | Cómo se resuelve |
|---|---|---|---|
| Bienvenida | Fondo claro; logo de círculos de color con pulso; "All your music. One library." a la izquierda; chip de idioma; "I'll set it up later" (secundario) sobre "Get started"; "Takes about 2 minutes…" | Fondo oscuro, logo solo de pulso, "Nimbeat" grande centrado | Pantalla del prototipo; el chip de idioma usa el ajuste Language existente |
| Progreso | ← arriba + 4 segmentos + "Skip"; "Step 1 of 4 · Profile" | Línea continua; "Back" y "Continue" abajo | Barra segmentada; un solo botón abajo |
| Perfil | Tarjetas con radio, viñetas y chip "Suggested: a USB DAC is connected" | Tarjetas sin radio ni viñetas | Tarjetas del prototipo |
| Fuentes | Nube vacía + filas On this phone, Dropbox, Network folder, Your server, Tidal, con "Add" | Lista de texto + "Add music" | Filas con "Add" directo; Tidal solo si hay claves |
| Sonido | Tarjeta del DAC conectado + 6 puntos + segmentados USB mode, Volume, DSD, Loudness | Tarjeta "Playing on" + solo ReplayGain | Pantalla del prototipo; sin DAC, solo Loudness |
| Aspecto | Radios de tema, interruptor de color de portada, grilla de 6 colores con nombre, Language | Segmentado de tema, círculos sin nombre | Pantalla del prototipo |
| Resumen | Nube + una tarjeta con 4 filas y "Change" | 4 tarjetas separadas | Tarjeta única |

El asistente sigue el tema elegido (Sistema por defecto). Se mantiene: guardado del avance, "Skip", "Run setup
again" en About.

## 14. Pantallas sin prototipo (etapa F12)

Descargas, información de canción, reglas de copia (D-147), AutoEQ, editor de playlist e importación, inicio de
sesión de Tidal, conectar servidor, agregar carpeta de red, prueba de salida directa, Diagnóstico y licencias. Se
rehacen con los componentes nuevos, sin cambiar lo que hacen, y se entregan capturas para aprobación.

## 15. Plan por etapas

Todo en la misma rama, **un commit por etapa como mínimo** (más si conviene), cada uno compilando y con la suite
en verde.

| Etapa | Contenido | Se entrega | Criterio de aceptación |
|---|---|---|---|
| F0 | Datos de prueba iguales al prototipo en `FidelityShotsTest` (sección 5) | Capturas de la app actual con esos datos | Las láminas muestran el mismo contenido a ambos lados |
| F1 | Tokens, malla, sombras, desenfoque, tipografía, colores por fuente con migración | Muestrario de tokens (claro y oscuro) | Valores idénticos a la sección 6 y 7; migración probada |
| F2 | Íconos | `laminas/etapa-02/iconos.png` | 44 iguales al prototipo; 18 redibujados en el mismo estilo |
| F3 | Componentes de la sección 9 con vistas previas | Lámina de componentes | Medidas del selector de `app.css` |
| F4 | Barra, riel y minirreproductor | Láminas de las 4 pestañas y tablet | **Punto de control 1** |
| F5 | Home | `01-home` claro y oscuro | Tabla "Home" resuelta |
| F6 | Library, álbum, artista, playlist, filtro, copias | `02`–`08`, `37`, `40` | Tablas resueltas |
| F7 | Reproduciendo, Lyrics, Up next, Sound, ruta, menú | `31`–`36` | **Punto de control 2** |
| F8 | Search | `09`, `10` | Tabla resuelta |
| F9 | You, Ajustes en 8 grupos, Equalizer, DAC, historial | `11`, `13`–`22` | Mapa completo; buscador actualizado |
| F10 | Sources, página de fuente, agregar fuente, Tidal | `12`, `23`, `38` | **Punto de control 3** |
| F11 | Asistente | `w0`–`w5` | Tabla resuelta |
| F12 | Pantallas sin prototipo | Capturas | Aprobadas por el usuario |
| F13 | Cierre: lámina completa, accesibilidad, rendimiento | Lámina final + APK | **Punto de control 4** |

## 16. Cómo se entrega cada etapa

1. Implementar y correr las pruebas afectadas; la suite completa debe pasar en la CI.
2. Capturas: `NIMBEAT_SHOTS=1 ./gradlew :app:testDebugUnitTest --tests 'app.nimbeat.ui.FidelityShotsTest'`.
3. Láminas: `python3 docs/rediseno/fidelidad/herramientas/laminas.py app/build/fidelity docs/rediseno/fidelidad/laminas/etapa-NN <prefijo>`
   para claro y oscuro. Se suben al repositorio (JPG, sin las PNG crudas).
4. Revisar la lámina fila por fila contra la tabla de la etapa. Lo que no coincida se corrige o se anota como
   diferencia aceptada con su razón.
5. Commit en español, con el pie de atribución que pida el entorno, y push. Actualizar `docs/rediseno/04-plan.md`
   (tabla de fidelidad) y la lista de etapas del cuerpo del PR, con enlace a las láminas.
6. Esperar la CI: verde antes de pasar a la siguiente etapa. Si falla, se arregla la causa.
7. **En los puntos de control (F4, F7, F10, F13):** detenerse, dar al usuario el enlace del APK de la CI
   (artefacto `nimbeat-apk`) y las láminas, y esperar su aprobación antes de seguir. El usuario puede pedir la
   revisión a la sesión revisora en ese momento.

## 17. Notas técnicas y riesgos

- **Robolectric y el desenfoque:** Haze puede no dibujarse en Robolectric (la captura verá el vidrio sin
  desenfoque). Es una diferencia aceptada en las láminas; en el teléfono sí se ve.
- **Pruebas que buscan textos:** `AppScreensTest` toca botones por texto y descripción. Al cambiar textos o
  mover acciones a menús, actualizar la prueba para que siga probando lo mismo (no borrar lo que verifica).
- **Rendimiento:** marcar estables los modelos de UI, leer estados de alta frecuencia (progreso, nivel) en la
  fase de dibujo (`drawBehind`, lambdas), `key` en listas, sin recomponer la malla en cada cuadro. Probar en el
  APK con el perfil de GPU en el LG G7.
- **Contraste:** la malla y los colores de portada nunca bajan el texto de 4,5:1 (D-161). Comprobar con portadas
  muy claras y muy oscuras.
- **Texto al 200 %:** filas que crecen en alto; la barra mantiene íconos y oculta el nombre si no cabe.
- **Tablet (≥ 700 dp):** riel a la izquierda, mini abajo con ancho máximo 560, hojas a la derecha de 420.
- **Idiomas:** cada texto nuevo en `values/strings.xml` (inglés) y `values-es/strings.xml`.

## 18. Tidal

El usuario cargó los 4 secretos de GitHub (`NIMBEAT_TIDAL_DEVICE_CLIENT_ID`, `NIMBEAT_TIDAL_DEVICE_CLIENT_SECRET`,
`NIMBEAT_TIDAL_PKCE_CLIENT_ID`, `NIMBEAT_TIDAL_PKCE_CLIENT_SECRET`). El paso "Comprobar las claves de Tidal" de la
CI debe decir "4 de 4"; si no, avisar al usuario antes de seguir. Nunca imprimir ni guardar sus valores.
