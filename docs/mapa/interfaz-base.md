# Interfaz: navegación, tema, componentes y textos

Lo que comparten todas las pantallas. Ruta base: `app/src/main/java/app/nimbeat/ui/`.
Los valores aprobados (colores, medidas) están en [`02-sistema-de-diseno.md`](../rediseno/02-sistema-de-diseno.md) y [`05-fidelidad.md`](../rediseno/05-fidelidad.md).

**Cómo encaja:** `MainActivity` pone el tema y llama a `RootScreen`. `RootScreen` guarda la navegación (`Navigation`), arma las acciones de canciones (`SongActions`), pinta el fondo, el menú y el minirreproductor, y dibuja encima la hoja abierta (`Sheets`) y el aviso de abajo (`Snack`). Las pantallas no navegan solas: reciben `nav`, `actions` o una función.

## Si quieres cambiar…

### Navegación

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestañas del menú (nombre, ícono, orden) | `RootScreen.kt` | `MainTab` | 88-94 |
| Qué hace Atrás y el historial | `RootScreen.kt` | `Navigation.back`, `Navigation.go` | 192-198, 136-143 |
| Qué pasa al tocar una pestaña | `RootScreen.kt` | `Navigation.select` | 146-155 |
| Abrir una página de Biblioteca o de Ajustes desde otra pantalla | `RootScreen.kt` | `Navigation.openLibrary`, `Navigation.openSettings` | 168-172, 158-162 |
| Qué pantalla dibuja cada pestaña | `RootScreen.kt` | `RootScreen` › `when (nav.tab)` | 382 |
| Páginas que existen en Biblioteca | `LibraryScreen.kt` | `Page`, `LibraryBrowser` | 72-88, 137-144 |
| Páginas que existen en Ajustes | `SettingsScreen.kt` | `SettingsPage`, `SettingsHost` | 18-50, 53-95 |
| Menú de abajo (teléfono) | `RootScreen.kt` | `BottomBar` | 490-495 |
| Aspecto del menú de abajo | `components/PlayerUi.kt` | `PillNavBar`, `NavButton` | 156-178, 127-148 |
| Menú lateral (tableta y horizontal) | `RootScreen.kt` | `SideRail` | 480-486 |
| Aspecto del menú lateral | `components/PlayerUi.kt` | `NavRail` | 182-189 |
| Ancho desde el que vale el diseño de tableta (700 dp) | `RootScreen.kt` | `WIDE`, `isWide` | 462, 468 |
| Pantallas que ocultan el menú y el minirreproductor | `RootScreen.kt` | `RootScreen` › `val bare` | 408 |
| Espacio que las listas dejan abajo | `RootScreen.kt` | `RootScreen` › `val bottomSpace` | 415 |
| Animación con que sube Reproduciendo | `RootScreen.kt` | `RootScreen` › `val rise` | 427 |

### Minirreproductor

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Qué muestra, qué ícono de salida y qué hace al tocarlo | `RootScreen.kt` | `MiniPlayer` | 502-551 |
| El minirreproductor sin nada en la cola | `RootScreen.kt` | `MiniPlayer` › `if (t == null)` | 504 |
| Su aspecto (medidas, portada, progreso) | `components/PlayerUi.kt` | `MiniPlayer`, `MiniProgress` | 94-121, 83-87 |
| Chip de salida y su punto de calidad | `components/PlayerUi.kt` | `OutputChip` | 66-79 |
| Nombre corto de la salida («FiiO Q11» → «Q11») | `RootScreen.kt` | `shortOutputName` | 554-555 |

### Acciones comunes de canciones

`SongActions` se declara en `LibraryScreen.kt` y se arma una sola vez en `RootScreen`: cambiar ahí una acción la cambia en todas las listas.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lista de acciones que existen | `LibraryScreen.kt` | `SongActions` | 91-120 |
| Reproducir una lista | `RootScreen.kt` | `RootScreen` › `play = { ids, start, shuffle ->` | 245 |
| Reproducir con regla de copias o modo | `RootScreen.kt` | `RootScreen` › `playWith = {` | 254 |
| A continuación y Agregar a la cola, con «Deshacer» | `RootScreen.kt` | `RootScreen` › `val enqueue` | 231 |
| Agregar a una playlist | `RootScreen.kt` | `RootScreen` › `addToPlaylist = {` | 279 |
| Descargar o quitar la descarga | `RootScreen.kt` | `RootScreen` › `download = {` | 291 |
| Reproducir desde el catálogo de Tidal | `RootScreen.kt` | `RootScreen` › `playTidal = {` | 302 |
| Convertir una canción de la biblioteca en pista de la cola | `RootScreen.kt` | `trackOf` | 475-476 |
| Menú ⋮ de una canción | `SongMenu.kt` | `SongMenu`, `songMenuOf`, `SongMenuOptions` | 60-83, 38-46, 34-36 |

### Colores, letra y fondo

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Colores del tema claro y del oscuro | `Theme.kt` | `Schemes.Light`, `Schemes.Dark` | 100-110, 111-122 |
| Agregar un color nuevo (los tres) | `Theme.kt` | `Scheme`, `Schemes`, `Nb` | 87-97, 99-123, 130-202 |
| Los 6 colores de reposo | `Theme.kt` | `Palettes` | 71-80 |
| Tamaños y grosores de letra | `Theme.kt` | `NbType` | 325-364 |
| Tipografías | `Theme.kt` | `UiFont`, `Mono` | 312-316, 319 |
| Sombras | `Theme.kt` | `NbShadows`, `nbShadow` | 386-396, 402-418 |
| Vidrio con desenfoque (menú, minirreproductor, hojas) | `Theme.kt` | `nbGlass`, `hazeAvailable` | 238-248, 260-261 |
| Fondo con manchas de color | `Theme.kt` | `AmbientBackground`, `EllipticalGradient` | 270-290, 215-231 |
| Relleno de los lados y de abajo de una pantalla | `Theme.kt` | `screenPadding`, `LocalBottomSpace` | 300-301, 296 |
| Color que se saca de la portada (fondo de la app) | `CoverColor.kt` | `meshFor`, `meshFrom`, `colorsOf` | 66-70, 127-138, 102-110 |
| Color que se saca de la portada (Reproduciendo) | `CoverColor.kt` | `playerFor`, `playerFrom` | 73-80, 88-99 |
| Cuándo se aplica el color de la portada | `RootScreen.kt` | `RootScreen` › `CoverColor.tintFor` | 355 |
| Color de cada fuente | `Theme.kt` | `Nb.sourceColor` | 192 |
| Reparto de colores entre fuentes (D-175) | `SourceColors.kt` | `SourceColors` | 14-58 |

### Componentes

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Botones principal, secundario y chico | `components/Controls.kt` | `PrimaryButton`, `SecondaryButton`, `SmallButton`, `ButtonSurface` | 126-130, 134-136, 140-143, 96-122 |
| Enlace de texto | `components/Controls.kt` | `TextLink` | 147-157 |
| Chips y filas de chips | `components/Controls.kt` | `Chip`, `SourceChips` | 164-196, 203-209 |
| Pestañas en píldora | `components/Controls.kt` | `SegmentedPill` | 217-269 |
| Campos de texto y de búsqueda | `components/Controls.kt` | `SearchField`, `FormField`, `FormArea` | 276-301, 310-337, 344-357 |
| Portadas en cuadrícula y en estantes | `components/Controls.kt` | `CoverTile`, `ShelfTile`, `CoverPlayButton` | 416-434, 401-412, 391-397 |
| Línea de estado con punto | `components/Controls.kt` | `StatusLine` | 440-448 |
| Píldoras de estado e insignia de calidad | `components/Controls.kt` | `Pill`, `QualityBadge`, `CopyDots` | 464-469, 375-378, 382-387 |
| Tarjetas y grupos de vidrio | `components/Surfaces.kt` | `GlassCard`, `GlassGroup`, `glassSlice` | 80-91, 95-101, 107-116 |
| Botón redondo de ícono | `components/Surfaces.kt` | `IconButton44` | 123-140 |
| Cabecera de pantalla y de sección | `components/Surfaces.kt` | `ScreenHeader`, `SectionHeader`, `GroupLabel` | 147-162, 166-171, 183-186 |
| Fila de lista o de ajuste | `components/Surfaces.kt` | `ListRow`, `RowIcon`, `OptionRow` | 190-209, 175-180, 344-349 |
| Interruptor, círculo y marca de elegir | `components/Surfaces.kt` | `Toggle`, `ToggleTrack`, `RadioRow`, `RadioMark`, `TickMark` | 213-220, 224-230, 310-323, 327-331, 335-340 |
| Aviso dentro de una pantalla | `components/Surfaces.kt` | `Banner` | 236-259 |
| Pantalla vacía y forma de carga | `components/Surfaces.kt` | `EmptyState`, `Skeleton` | 262-271, 278-292 |
| Reducir movimiento | `components/Surfaces.kt` | `reduceMotion` | 273-274 |
| Cabecera de una subpágina y páginas con teclado | `Components.kt` | `SubpageHeader`, `KeyboardPage` | 51-52, 59-63 |
| Nombre visible de cada tipo de fuente | `Components.kt` | `kindName`, `ALL_KINDS` | 125-136, 139-144 |
| Sellos HI-RES, DSD, CD y MQA | `QualityBadges.kt` | `QualityTag`, `CoverBadges`, `AnalysisTag`, `SongQuality` | 113-126, 133-149, 153-162, 168-177 |
| Qué cuenta como Hi-Res, CD o con pérdida | `QualityBadges.kt` | `qualityOf` | 49-62 |
| Imagen redonda de un artista | `ArtistArt.kt` | `ArtistAvatar` | 55-75 |
| Portada de un archivo | `LibraryScreen.kt` | `ArtImage` | 294-314 |
| Desplazamiento rápido con letra | `FastScroller.kt` | `FastScroller` | 51-110 |

### Hojas y avisos de abajo

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Abrir y cerrar hojas | `Sheets.kt` | `Sheets`, `Sheets.show`, `Sheets.close` | 87-121, 104-110, 112-117 |
| Dónde y cómo aparece la hoja (velo, animación, tableta) | `Sheets.kt` | `SheetOverlay` | 139-178 |
| Forma de la hoja (asa, esquinas, relleno) | `components/Surfaces.kt` | `SheetSurface` | 356-365 |
| Filas de una hoja | `Sheets.kt` | `SheetTitle`, `SheetOption`, `SheetSwitch`, `SheetCardRow` | 211, 218-232, 236-245, 302-306 |
| Hojas largas o con lista | `Sheets.kt` | `LongSheet`, `ListSheet` | 253-268, 276-286 |
| Aviso de abajo: posición y duración | `Sheets.kt` | `SnackOverlay`, `SNACK_MS` | 186-207, 130 |

### Textos, íconos y preferencias

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Un texto en inglés | `app/src/main/res/values/strings.xml` | `<resources` | 3 |
| El mismo texto en español | `res/values-es/strings.xml` | `<resources` | 3 |
| Cómo se leen los textos fuera de una pantalla | `UiText.kt` | `str`, `qty`, `UiText` | 40-44, 47-48, 11-37 |
| Cómo se escriben los decimales y las fechas | `UiText.kt` | `locale`, `dates`, `datePattern` | 30, 33, 36-37 |
| Qué dibujo usa cada nombre de ícono | `Icons.kt` | `LineIcons`, `TransportIcons` | 23-84, 9-15 |
| Preferencias de la interfaz (tema, color, asistente, búsquedas) | `UiSettings.kt` | `UiSettings` | 12-183 |

## Archivos

| Archivo | Qué tiene |
|---|---|
| `RootScreen.kt` | Navegación, acciones comunes, menú, minirreproductor y capas de la app |
| `Theme.kt` | Colores, letra, sombras, vidrio y fondo |
| `components/Controls.kt` | Botones, chips, campos, portadas en cuadrícula y píldoras |
| `components/Surfaces.kt` | Tarjetas, filas, cabeceras, interruptores, avisos y superficie de las hojas |
| `components/PlayerUi.kt` | Minirreproductor, menú, franja de calidad y botones de reproducción |
| `components/ComponentCatalog.kt` | Catálogo de componentes para vistas previas y capturas; no sale en la app |
| `Components.kt` | Piezas anteriores que siguen en uso: subpáginas, segmentado, nombres de fuentes |
| `Sheets.kt` | Hojas de abajo y avisos breves |
| `Icons.kt` | Nombres de los íconos que usa la app |
| `FidelityIconVectors.kt`, `FidelityAppIcons.kt` | Los dibujos. Se generan: no se editan a mano |
| `CoverColor.kt` | Colores sacados de la portada, con contraste mínimo |
| `QualityBadges.kt` | Calidad de una canción o un álbum y sus sellos |
| `ArtistArt.kt` | Imagen de los artistas: elegida, de internet o mosaico |
| `UiSettings.kt` | Preferencias guardadas en `SharedPreferences("ui")` |
| `UiText.kt` | Textos y plurales fuera de `@Composable` |

## Antes de tocar

- **Textos:** cada texto va en los dos `strings.xml` con el mismo nombre. En una pantalla se usa `str(R.string.x)`; con cantidades, `qty(R.plurals.x, n)`. El módulo `library` no tiene recursos: sus mensajes usan `LibText.kt`.
- **Colores:** se leen siempre de `Nb` (`Nb.ink`, `Nb.muted`…), nunca un color fijo, para que funcionen el tema claro y el oscuro.
- **Íconos:** el dibujo se cambia en `docs/rediseno/fidelidad/iconos.json` y se genera con `generar-iconos.py`.
- **Hay dos `MiniPlayer`:** el de `RootScreen.kt` decide qué mostrar; el de `components/PlayerUi.kt` lo dibuja.
- **Hojas:** una a la vez. Si algo se carga antes de abrirla, cárgalo primero y abre después, para que no cambie de alto.
- El color de la portada nunca baja el contraste de 4,5:1 (D-104, D-161).
- **Cómo comprobarlo:** `NavigationTest.kt`, `CoverColorTest.kt` y las capturas de `FidelityShotsTest.kt`. Ver [pruebas](pruebas-y-compilacion.md).
