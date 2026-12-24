# Biblioteca, álbum, artista y menú de una canción

**Qué hace:** recorrer tu música por álbumes, artistas, canciones, playlists y carpetas, filtrada por fuente y calidad; y las páginas y hojas que se abren desde ahí.
**Se llega desde:** la pestaña Biblioteca. Las páginas son los casos de `Page`. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

La pestaña Playlists está en [Playlists](playlists.md) y el catálogo, en [Tidal](tidal.md).

## Pantalla Biblioteca

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La pantalla: cabecera, avisos y contenido | `LibraryHome.kt` | `LibraryHome` | 132-442 |
| Título y cuenta de canciones | `LibraryHome.kt` | `LibraryHome` › `item(key = "title"` | 283 |
| Fila de fuentes («Todo», Dropbox, Tidal…) | `LibraryTiles.kt` | `LibraryTiles` | 21-40 |
| Icono y nombre de cada fuente en esa fila | `LibraryTiles.kt` | `kindIcon`, `libraryName` | 43-49, 52-58 |
| Pestañas: cuáles hay y su orden | `LibraryHome.kt` | `Tab` | 114-117 |
| Fila de pestañas | `LibraryHome.kt` | `LibraryHome` › `item(key = "tabs"` | 300 |
| Cabecera que queda fija al bajar | `LibraryHome.kt` | `rememberPinned` | 450-456 |
| Hoja «Filtrar y ordenar» | `LibraryHome.kt` | `FilterOptions`, `LibraryFilterSheet` | 666-702, 655-662 |
| Órdenes disponibles | `LibraryHome.kt` | `AlbumSort`, `SongSort`, `ArtistSort` | 119, 120, 121 |
| Filtros de calidad | `LibraryTiles.kt` | `QualityFilter` | 61-69 |
| Filtro activo, con su × | `LibraryHome.kt` | `ActiveFilter` | 477-480 |
| Nada cumple el filtro | `LibraryHome.kt` | `NothingMatches` | 484-492 |
| Aviso «sin conexión» | `LibraryHome.kt` | `LibraryHome` › `R.string.lib_offline_title` | 315 |
| Avance de la lectura de una fuente | `LibraryHome.kt` | `ScanCard` | 638-651 |
| Lo que se ve mientras carga | `LibraryHome.kt` | `librarySkeleton`, `SkeletonTile` | 495-508, 511-517 |
| Desplazador rápido por letras | `FastScroller.kt` | `FastScroller` | 51-110 |

## Portadas y filas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Portada de la cuadrícula | `LibraryHome.kt` | `LibraryGridTile` | 521-532 |
| Álbum en la cuadrícula: artista, calidad y copias | `LibraryHome.kt` | `LibraryAlbumTile` | 552-574 |
| Fila de un artista | `LibraryHome.kt` | `LibraryArtistRow` | 578-584 |
| Fila de una canción | `LibraryHome.kt` | `LibrarySongRow`, `SongRowView` | 588-597, 602-617 |
| Color de los puntos de copias | `LibraryHome.kt` | `sourceKindColors`, `copyColors` | 536-537, 539-540 |
| Imagen de una portada y su memoria | `LibraryScreen.kt` | `ArtImage`, `artCache` | 294-314, 290 |
| Texto de una calidad («24/96», «DSD») | `LibraryScreen.kt` | `qualityLabel`, `hiRes` | 167-171, 164 |

## Carpetas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestaña Carpetas: una fila por fuente | `LibraryHome.kt` | `SourceFolders` | 621-635 |
| Página de una carpeta | `LibraryScreen.kt` | `FolderPage` | 234-276 |
| Fila de una subcarpeta y su cuenta | `LibraryScreen.kt` | `FolderLine`, `childFolders` | 280-286, 174-183 |

## Página de un álbum

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página y el orden de sus partes | `AlbumScreen.kt` | `AlbumPage` | 76-165 |
| Portada y título | `AlbumScreen.kt` | `AlbumPage` › `item(key = "head")` | 131 |
| Tamaño y grosor del título | `Theme.kt` | `NbType.albumTitle` | 340 |
| Botones Reproducir y Aleatorio | `AlbumScreen.kt` | `AlbumPage` › `PrimaryButton(str(R.string.play)` | 144 |
| Opciones del menú ⋮ | `AlbumScreen.kt` | `AlbumPage` › `fun openMenu()` | 101 |
| Artista, que abre su página | `AlbumScreen.kt` | `ArtistLink` | 169-175 |
| Píldora «Suena desde…» y su texto | `AlbumScreen.kt` | `PlaysFrom`, `playsFromLine`, `playsFromText` | 179-194, 324-343, 351-361 |
| Hoja «Información y copias» | `AlbumScreen.kt` | `AlbumCopiesSheet`, `SourceCard`, `albumSources` | 283-297, 300-314, 261-266 |
| Rótulo de cada disco | `AlbumScreen.kt` | `AlbumPage` › `R.string.lib_disc_n` | 160 |
| Fila de una canción del álbum | `AlbumScreen.kt` | `AlbumSongRow` | 199-229 |
| Cuál es la calidad habitual del álbum | `AlbumScreen.kt` | `usualQuality` | 269-271 |
| Lo que se ve mientras carga | `AlbumScreen.kt` | `AlbumSkeleton` | 233-253 |

## Página de un artista

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página: álbumes, «Aparece en» y canciones | `ArtistScreen.kt` | `ArtistPage` | 54-111 |
| Imagen, nombre, cuenta y botones | `ArtistScreen.kt` | `ArtistHeader` | 120-170 |
| Menú para cambiar su imagen | `ArtistScreen.kt` | `ArtistHeader` › `fun openMenu()` | 141 |
| Elegir la portada de un álbum suyo | `ArtistScreen.kt` | `ArtistCovers` | 174-185 |
| Cómo se dibuja la foto o el mosaico | `ArtistArt.kt` | `ArtistAvatar`, `rememberArtistArt` | 55-75, 43-48 |

## Menú ⋮ e información de una canción

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Opciones del menú (el mismo en todas las listas) | `SongMenu.kt` | `SongMenu` | 60-83 |
| Datos que lee antes de abrirse | `SongMenu.kt` | `songMenuOf`, `SongMenuData` | 38-46, 25-28 |
| Opciones propias de una lista | `SongMenu.kt` | `SongMenuOptions` | 34-36 |
| Menú de una canción que falta | `SongMenu.kt` | `MissingSongMenu` | 87-93 |
| Qué hace cada acción | `LibraryScreen.kt` | `SongActions` | 91-120 |
| Hoja de información: una tarjeta por copia | `SongInfoSheet.kt` | `SongInfoSheet`, `CopyCard`, `CopyExtras` | 46-90, 132-152, 156-165 |
| Formato, tamaño y ruta de una copia | `SongInfoSheet.kt` | `copyAudio`, `fileSize`, `copyPath` | 177-187, 192-195, 198-208 |
| Información de una canción del catálogo de Tidal | `SongInfoSheet.kt` | `CatalogSongSheet` | 94-116 |
| Fila de un dato, frecuencia y canales | `SongInfo.kt` | `InfoRow`, `rate`, `channels` | 18-24, 26-27, 28 |

## Copias y descargas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Elegir otra copia de la canción que suena | `ui/CopyRules.kt` | `CopyChooserSheet` | 153-196 |
| Elegir la regla de copias (cola o playlist) | `ui/CopyRules.kt` | `CopyModeSheet`, `QUEUE_MODES`, `PLAYLIST_MODES` | 90-146, 65, 66 |
| Hoja «Más opciones de reproducción» | `ui/CopyRules.kt` | `PlayModesSheet`, `playModes` | 220-223, 215-216 |
| Calidad del catálogo de Tidal | `ui/CopyRules.kt` | `TidalQualityChip`, `CatalogQualitySheet` | 227-234, 238-243 |
| Nombres de las reglas y calidades | `LibraryLabels.kt` | `CopyMode.uiLabel`, `CopyMode.uiDetail`, `DownloadQuality.uiLabel` | 13-20, 22-29, 31-35 |
| Descargar: calidades y espacio | `DownloadUi.kt` | `DownloadSheet` | 28-56 |

## De dónde salen los datos

| Dato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Álbumes, artistas y canciones de una fuente | `LibraryDao.kt` | `albumsIn`, `artistsIn`, `songsIn` | 183, 192, 253 |
| Un álbum y sus canciones | `LibraryDao.kt` | `album`, `albumSongs` | 249, 254 |
| Un artista: sus álbumes y en cuáles aparece | `LibraryDao.kt` | `artistRow`, `albumsBy`, `appearsOn`, `tracksBy` | 202, 236, 242, 247 |
| Qué se puede descargar y qué ya está | `LibraryDao.kt` | `albumCloudTrackIds`, `offlineTrackIds` | 360, 355 |
| Qué copia suena | `library/Library.kt` | `looksOf` | 732-758 |
| Datos de la hoja de información | `library/Library.kt` | `songDetails` | 803-820 |
| Foto elegida para un artista | `library/Library.kt` | `setArtistPhoto`, `setArtistAlbum`, `clearArtistChoice` | 500-505, 508-513, 516-520 |

## Archivos

| Archivo | Contenido |
|---|---|
| `LibraryScreen.kt` | Los casos de `Page`, `SongActions`, carpetas y portadas |
| `LibraryHome.kt` | La pantalla Biblioteca, sus filas y su filtro |
| `LibraryTiles.kt`, `LibraryLabels.kt` | Fila de fuentes, filtros de calidad y nombres |
| `AlbumScreen.kt`, `ArtistScreen.kt` | Las dos páginas |
| `SongMenu.kt`, `SongInfo.kt`, `SongInfoSheet.kt` | Menú e información |
| `ui/CopyRules.kt`, `DownloadUi.kt` | Hojas de copias y descargas |

## Antes de tocar

- Para una página nueva, agrega su caso en `Page` y su dibujo en `LibraryPageContent`, los dos en `LibraryScreen.kt`.
- `ArtistLink`, `LibraryAlbumTile`, `SongRowView`, `ArtImage` y los esqueletos se usan en varias pantallas.
- La copia que se muestra debe ser la que elige el motor (D-53 y D-147): usa `looksOf`, no la calcules en la pantalla.
- El esqueleto usa su propio estado de lista para no perder la posición al volver (D-134).
- **Cómo comprobarlo:** `AppScreensTest.kt`, `PlaysFromTest.kt`, `CopiesSheetsTest.kt`, `SongInfoTest.kt`, `ArtistArtTest.kt`, `FastScrollerTest.kt`, `PinnedHeaderTest.kt` y las capturas de `FidelityShotsTest.kt`.
