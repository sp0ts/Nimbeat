# Playlists

**Qué hace:** ver, crear, editar, importar y actualizar playlists, y Me gusta.
**Se llega desde:** Biblioteca › Playlists, y al compartir un enlace con Nimbeat desde otra app. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Pestaña y página de una playlist

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestaña Playlists | `PlaylistScreens.kt` | `playlistsTab` | 185-212 |
| Tarjeta de una playlist y de Me gusta | `PlaylistScreens.kt` | `PlaylistTile`, `LikedTile` | 225-236, 218-222 |
| Portada: propia, mosaico o nota | `PlaylistScreens.kt` | `PlaylistCover`, `NoteArt`, `mosaic` | 155-169, 173-177, 215 |
| La página | `PlaylistScreens.kt` | `PlaylistPage` | 254-423 |
| Cabecera y línea de origen | `PlaylistScreens.kt` | `PlaylistHead`, `originLine`, `originName` | 442-450, 426-438, 107-117 |
| Botones Reproducir y Aleatorio | `PlaylistScreens.kt` | `PlayRow` | 457-474 |
| Barra de calidades | `PlaylistScreens.kt` | `QualityMix` | 481-498 |
| Regla de copias de la playlist | `PlaylistScreens.kt` | `RulePill` | 502-510 |
| Fila de una canción | `PlaylistScreens.kt` | `PlaylistSongRow`, `RowThumb` | 632-686, 607-623 |
| Ordenar arrastrando | `PlaylistScreens.kt` | `RowReorder`, `DragHandle` | 550-584, 593-603 |
| Fijar una copia en la playlist | `PlaylistScreens.kt` | `PickCopySheet` | 703-725 |
| Página Me gusta | `PlaylistScreens.kt` | `LikedPage`, `LikedCover` | 731-764, 771-776 |
| Hojas «Nueva playlist» y «Agregar a playlist» | `PlaylistScreens.kt` | `NewPlaylistSheet`, `AddToPlaylistSheet` | 782-787, 798-810 |
| Lo que se ve mientras carga | `PlaylistScreens.kt` | `PlaylistSkeleton` | 525-541 |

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

- En la Biblioteca, las de la cuenta de Tidal (`TIDAL_SYNC`) van en Streaming y las demás en Mi música (D-349).
- Las playlists de Tidal y de un servidor son de solo lectura (D-132): `editablePlaylists` deja fuera las que no se pueden editar.
- `PlaylistHead` y `PlayRow` también se usan en la página Me gusta.
- **Cómo comprobarlo:** `AppScreensTest.kt`, las pruebas de `library/src/test` y las capturas de `FidelityShotsTest.kt`.
