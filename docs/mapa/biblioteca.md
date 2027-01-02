# Biblioteca, álbum, artista y menú de una canción

**Qué hace:** recorrer tu música por álbumes, artistas, canciones, playlists y carpetas, filtrada por fuente y calidad; y las páginas y hojas que se abren desde ahí.
**Se llega desde:** la pestaña Biblioteca. Las páginas son los casos de `Page`. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

La pestaña Playlists está en [Playlists](playlists.md) y el catálogo, en [Tidal](tidal.md).

## Pantalla Biblioteca

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La pantalla: cabecera, avisos y contenido | `LibraryHome.kt` | `LibraryHome` | 138-501 |
| Título y cuenta de canciones | `LibraryHome.kt` | `LibraryHome` › `item(key = "title"` | 318 |
| Fila de fuentes de Mi música («Todas», Dropbox, NAS…) | `LibraryTiles.kt` | `LibraryTiles` | 21-40 |
| Icono y nombre de cada fuente en esa fila | `LibraryTiles.kt` | `kindIcon`, `libraryName` | 43-49, 52-58 |
| Pestañas: cuáles hay y su orden | `LibraryHome.kt` | `Tab` | 120-123 |
| Fila de pestañas | `LibraryHome.kt` | `LibraryHome` › `item(key = "tabs"` | 356 |
| Cabecera que queda fija al bajar | `LibraryHome.kt` | `rememberPinned` | 509-515 |
| Hoja «Filtrar y ordenar» | `LibraryHome.kt` | `FilterOptions`, `LibraryFilterSheet` | 735-771, 724-731 |
| Órdenes disponibles | `LibraryHome.kt` | `AlbumSort`, `SongSort`, `ArtistSort` | 125, 126, 127 |
| Filtros de calidad | `LibraryTiles.kt` | `QualityFilter` | 61-69 |
| Filtro activo, con su × | `LibraryHome.kt` | `ActiveFilter` | 536-539 |
| Nada cumple el filtro | `LibraryHome.kt` | `NothingMatches` | 543-551 |
| Aviso «sin conexión» | `LibraryHome.kt` | `LibraryHome` › `R.string.lib_offline_title` | 372 |
| Avance de la lectura de una fuente | `LibraryHome.kt` | `ScanCard` | 707-720 |
| Lo que se ve mientras carga | `LibraryHome.kt` | `librarySkeleton`, `SkeletonTile` | 554-567, 570-576 |
| Desplazador rápido por letras | `FastScroller.kt` | `FastScroller` | 51-110 |

## Mi música y Streaming

La Biblioteca tiene dos partes (D-349): lo propio, que son todas las fuentes menos Tidal, y Streaming, que es Tidal.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| El título que elige la parte | `LibrarySections.kt` | `SectionedHeader`, `sectionName` | 56-79, 48 |
| Cuál se abre y qué fuentes se ven | `LibraryHome.kt` | `LibraryHome` › `val streaming = split` | 178 |
| → dónde se guarda lo elegido | `UiSettings.kt` | `librarySource`, `STREAMING` | 37-38, 194 |
| → las consultas de lo propio | `LibraryDao.kt` | `OWN_SOURCES`, `OWN_KIND`, `trackCountIn`, `tidalAlsoOwn`, `hasOwnOffline` | 75, 76, 283, 287, 291 |
| Tarjeta de la primera carga de Tidal, con sus etapas | `LibrarySections.kt` | `TidalLoadCard`, `StageMark` | 86-130, 139-145 |
| Aviso de la carga en pausa | `LibrarySections.kt` | `TidalPaused` | 149 |
| Streaming sin una cuenta | `LibraryHome.kt` | `ConnectStreaming` | 699-704 |
| «También en Mi música» | `LibraryHome.kt` | `LibraryHome` › `val alsoOwn` | 202 |

## Portadas y filas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Portada de la cuadrícula | `LibraryHome.kt` | `LibraryGridTile` | 580-591 |
| Álbum en la cuadrícula: artista, calidad y copias | `LibraryHome.kt` | `LibraryAlbumTile` | 611-633 |
| Fila de un artista | `LibraryHome.kt` | `LibraryArtistRow` | 637-643 |
| Fila de una canción | `LibraryHome.kt` | `LibrarySongRow`, `SongRowView` | 647-657, 662-677 |
| Color de los puntos de copias | `LibraryHome.kt` | `sourceKindColors`, `copyColors` | 595-596, 598-599 |
| Imagen de una portada y su memoria | `LibraryScreen.kt` | `ArtImage`, `artCache` | 295-315, 291 |
| Texto de una calidad («24/96», «DSD») | `LibraryScreen.kt` | `qualityLabel`, `hiRes` | 168-172, 165 |

## Carpetas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Pestaña Carpetas: una fila por fuente | `LibraryHome.kt` | `SourceFolders` | 681-695 |
| Página de una carpeta | `LibraryScreen.kt` | `FolderPage` | 235-277 |
| Fila de una subcarpeta y su cuenta | `LibraryScreen.kt` | `FolderLine`, `childFolders` | 281-287, 175-184 |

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
| Fila de un dato, frecuencia y canales | `SongInfo.kt` | `InfoRow`, `rate`, `channels` | 17-23, 25-26, 27 |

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
| Álbumes, artistas y canciones de una fuente | `LibraryDao.kt` | `albumsIn`, `artistsIn`, `songsIn` | 193, 202, 263 |
| Un álbum y sus canciones | `LibraryDao.kt` | `album`, `albumSongs` | 259, 264 |
| Un artista: sus álbumes y en cuáles aparece | `LibraryDao.kt` | `artistRow`, `albumsBy`, `appearsOn`, `tracksBy` | 212, 246, 252, 257 |
| Qué se puede descargar y qué ya está | `LibraryDao.kt` | `albumCloudTrackIds`, `offlineTrackIds` | 385, 380 |
| Qué copia suena | `library/Library.kt` | `looksOf` | 734-760 |
| Datos de la hoja de información | `library/Library.kt` | `songDetails` | 805-822 |
| Foto elegida para un artista | `library/Library.kt` | `setArtistPhoto`, `setArtistAlbum`, `clearArtistChoice` | 505-510, 513-518, 521-525 |

## Archivos

| Archivo | Contenido |
|---|---|
| `LibraryScreen.kt` | Los casos de `Page`, `SongActions`, carpetas y portadas |
| `LibraryHome.kt` | La pantalla Biblioteca, sus filas y su filtro |
| `LibrarySections.kt` | Mi música y Streaming: el título que elige, la primera carga de Tidal y su pausa |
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
