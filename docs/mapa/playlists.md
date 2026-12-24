# Playlists

**Qué hace:** ver, crear, editar, importar y actualizar playlists, y Me gusta.
**Se llega desde:** Biblioteca › Playlists, y al compartir un enlace con Nimbeat desde otra app. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Pestaña y página de una playlist

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestaña Playlists | `PlaylistScreens.kt` | `playlistsTab` | 182-209 |
| Tarjeta de una playlist y de Me gusta | `PlaylistScreens.kt` | `PlaylistTile`, `LikedTile` | 222-233, 215-219 |
| Portada: propia, mosaico o nota | `PlaylistScreens.kt` | `PlaylistCover`, `NoteArt`, `mosaic` | 155-169, 173-177, 212 |
| La página | `PlaylistScreens.kt` | `PlaylistPage` | 251-420 |
| Cabecera y línea de origen | `PlaylistScreens.kt` | `PlaylistHead`, `originLine`, `originName` | 439-447, 423-435, 107-117 |
| Botones Reproducir y Aleatorio | `PlaylistScreens.kt` | `PlayRow` | 454-471 |
| Barra de calidades | `PlaylistScreens.kt` | `QualityMix` | 478-495 |
| Regla de copias de la playlist | `PlaylistScreens.kt` | `RulePill` | 499-507 |
| Fila de una canción | `PlaylistScreens.kt` | `PlaylistSongRow`, `RowThumb` | 629-683, 604-620 |
| Ordenar arrastrando | `PlaylistScreens.kt` | `RowReorder`, `DragHandle` | 547-581, 590-600 |
| Fijar una copia en la playlist | `PlaylistScreens.kt` | `PickCopySheet` | 700-722 |
| Página Me gusta | `PlaylistScreens.kt` | `LikedPage`, `LikedCover` | 728-761, 768-773 |
| Hojas «Nueva playlist» y «Agregar a playlist» | `PlaylistScreens.kt` | `NewPlaylistSheet`, `AddToPlaylistSheet` | 779-784, 795-807 |
| Lo que se ve mientras carga | `PlaylistScreens.kt` | `PlaylistSkeleton` | 522-538 |

## Editar, vincular y actualizar

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Página para editar | `PlaylistEditing.kt` | `PlaylistEditPage`, `EditRow` | 107-174, 178-193 |
| Página para agregar canciones | `PlaylistEditing.kt` | `PlaylistAddPage`, `PickRow` | 230-284, 299-309 |
| Qué se puede elegir y cuántas | `PlaylistEditing.kt` | `picks` | 214-226 |
| Vincular a mano una canción que falta | `PlaylistEditing.kt` | `LinkSheet` | 320-370 |
| Actualizar desde el enlace | `PlaylistEditing.kt` | `PlaylistUpdatePage`, `RemoveChoice` | 384-430, 378-380 |

## Importar

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Hoja «Importar» | `PlaylistImport.kt` | `ImportSheet`, `LinkField`, `LinkKind` | 90-126, 130-148, 152-157 |
| Desde un archivo del teléfono o de Dropbox | `PlaylistImport.kt` | `ImportFileSheet`, `DropboxFilesSheet` | 174-178, 182-207 |
| Cómo va y cómo terminó | `PlaylistImport.kt` | `ImportStatus` | 211-246 |
| Enlace compartido desde otra app | `nimbeat/MainActivity.kt` | `openWith` | 90-100 |

## Por dentro

Ruta base: `library/src/main/java/app/nimbeat/library/playlists/`.

| Dato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Crear, editar, importar y actualizar | `Playlists.kt` | `Playlists` | 37-430 |
| Reconocer y leer enlaces de cada servicio | `PlaylistLinks.kt` | `PlaylistLinks` | 30-234 |
| Leer archivos M3U y similares | `PlaylistFiles.kt` | `PlaylistFiles` | 6-64 |
| Encontrar cada canción en tu biblioteca | `PlaylistMatcher.kt` | `PlaylistMatcher.match` | 43-53 |

## Antes de tocar

- Las playlists de Tidal y de un servidor son de solo lectura (D-132): `editablePlaylists` deja fuera las que no se pueden editar.
- `PlaylistHead` y `PlayRow` también se usan en la página Me gusta.
- **Cómo comprobarlo:** `AppScreensTest.kt`, las pruebas de `library/src/test` y las capturas de `FidelityShotsTest.kt`.
