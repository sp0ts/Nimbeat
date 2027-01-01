# Tidal: catálogo

**Qué hace:** navegar el catálogo de Tidal, agregar música a la biblioteca y seguir artistas.
**Se llega desde:** Biblioteca › Streaming (pestaña Catálogo) y Buscar. Mi música y Streaming están en [Biblioteca](biblioteca.md#mi-música-y-streaming). Ruta base: `app/src/main/java/app/nimbeat/ui/`.

La página de ajustes y la conexión están en [Pantallas de Fuentes](fuentes-pantallas.md#tidal). La API y la sincronización, en [Fuentes: conexión y lectura](fuentes-datos.md#tidal).

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Cuándo se sincronizó (línea bajo «Streaming» y ajustes) | `TidalScreens.kt` | `syncLabel` | 147-159 |
| Pestaña Catálogo: mixes y novedades | `TidalScreens.kt` | `tidalCatalog`, `rememberTidalCatalog` | 182-209, 167-179 |
| Álbum en la cuadrícula, con su + | `TidalScreens.kt` | `CatalogAlbumTile`, `AddBubble` | 213-223, 254-262 |
| Página de un álbum | `TidalScreens.kt` | `TidalAlbumPage` | 395-447 |
| Página de un artista | `TidalScreens.kt` | `TidalArtistPage` | 451-496 |
| Página de un mix | `TidalScreens.kt` | `TidalMixPage` | 500-526 |
| Botones Reproducir, Aleatorio y ⋮ | `TidalScreens.kt` | `CatalogActions` | 328-352 |
| Píldora «Suena desde Tidal» | `TidalScreens.kt` | `PlaysFromTidal` | 356-371 |
| Fila de una canción o de un álbum | `TidalScreens.kt` | `CatalogSongRow`, `CatalogAlbumRow` | 640-672, 621-632 |
| Corazón, + y Seguir | `TidalScreens.kt` | `TidalHeart`, `TidalKeepButton`, `rememberAlbumKeep`, `FollowPill` | 268-280, 284-308, 232-250, 608-617 |
| Resultados dentro de Buscar | `TidalScreens.kt` | `rememberTidalSearch`, `tidalSearchResults` | 532-547, 568-604 |
| Avisos cuando el catálogo no responde | `TidalScreens.kt` | `CatalogError`, `tidalUnreachable`, `tidalError` | 387-389, 555-564, 140-144 |
| Cómo entran a la cola | `TidalScreens.kt` | `tidalPlayerTracks`, `QueueMode` | 94-107, 88 |
| Sello de calidad | `TidalScreens.kt` | `tidalQuality` | 118-122 |

## Antes de tocar

- Agregar (+) y Me gusta (corazón) son cosas distintas: agregar no marca Me gusta (D-143).
- Una canción del catálogo que ya está en tu biblioteca entra a la cola como canción de la biblioteca, con la copia que corresponde.
- **Cómo comprobarlo:** `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`. La conexión real necesita tu cuenta.
