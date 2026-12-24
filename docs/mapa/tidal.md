# Tidal: catálogo

**Qué hace:** navegar el catálogo de Tidal, agregar música a la biblioteca y seguir artistas.
**Se llega desde:** Biblioteca con Tidal elegido (pestaña Catálogo) y Buscar. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

La página de ajustes y la conexión están en [Pantallas de Fuentes](fuentes-pantallas.md#tidal). La API y la sincronización, en [Fuentes: conexión y lectura](fuentes-datos.md#tidal).

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Tarjeta de Tidal en Biblioteca | `TidalScreens.kt` | `TidalLibraryCard`, `syncLabel` | 168-186, 147-159 |
| Pestaña Catálogo: mixes y novedades | `TidalScreens.kt` | `tidalCatalog`, `rememberTidalCatalog` | 207-234, 192-204 |
| Álbum en la cuadrícula, con su + | `TidalScreens.kt` | `CatalogAlbumTile`, `AddBubble` | 238-248, 279-287 |
| Página de un álbum | `TidalScreens.kt` | `TidalAlbumPage` | 420-472 |
| Página de un artista | `TidalScreens.kt` | `TidalArtistPage` | 476-521 |
| Página de un mix | `TidalScreens.kt` | `TidalMixPage` | 525-551 |
| Botones Reproducir, Aleatorio y ⋮ | `TidalScreens.kt` | `CatalogActions` | 353-377 |
| Píldora «Suena desde Tidal» | `TidalScreens.kt` | `PlaysFromTidal` | 381-396 |
| Fila de una canción o de un álbum | `TidalScreens.kt` | `CatalogSongRow`, `CatalogAlbumRow` | 665-697, 646-657 |
| Corazón, + y Seguir | `TidalScreens.kt` | `TidalHeart`, `TidalKeepButton`, `rememberAlbumKeep`, `FollowPill` | 293-305, 309-333, 257-275, 633-642 |
| Resultados dentro de Buscar | `TidalScreens.kt` | `rememberTidalSearch`, `tidalSearchResults` | 557-572, 593-629 |
| Avisos cuando el catálogo no responde | `TidalScreens.kt` | `CatalogError`, `tidalUnreachable`, `tidalError` | 412-414, 580-589, 140-144 |
| Cómo entran a la cola | `TidalScreens.kt` | `tidalPlayerTracks`, `QueueMode` | 94-107, 88 |
| Sello de calidad | `TidalScreens.kt` | `tidalQuality` | 118-122 |

## Antes de tocar

- Agregar (+) y Me gusta (corazón) son cosas distintas: agregar no marca Me gusta (D-143).
- Una canción del catálogo que ya está en tu biblioteca entra a la cola como canción de la biblioteca, con la copia que corresponde.
- **Cómo comprobarlo:** `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`. La conexión real necesita tu cuenta.
