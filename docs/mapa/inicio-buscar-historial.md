# Inicio, Buscar e Historial de escucha

Ruta base de las pantallas: `app/src/main/java/app/nimbeat/ui/`.

## Inicio

**Qué hace:** saludo con el estado de las fuentes, tarjeta para retomar, nube de fuentes y tres estantes: seguir escuchando, agregado recientemente y para redescubrir. Sin música, invita a agregar una fuente.
**Se llega desde:** la pestaña Inicio. «Ver todo» de un estante abre `HomeShelfPage` con `Navigation.openShelf`.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de los bloques y cuándo sale cada uno | `HomeScreen.kt` | `HomeScreen` › `val blocks` | 126 |
| Saludo y las horas en que cambia | `HomeScreen.kt` | `greeting` | 438-442 |
| Línea de estado de las fuentes | `HomeScreen.kt` | `HomeStatus` | 183-201 |
| Aviso de una fuente que falló | `HomeScreen.kt` | `SourceProblem` | 205-208 |
| Tarjeta «Termina de configurar» | `Setup.kt` | `FinishSetupCard` | 924-937 |
| Tarjeta para retomar (solo sin cola) | `HomeScreen.kt` | `ResumeCard`, `HomeScreen` › `val resume` | 247-268, 123 |
| Tarjeta con la nube de fuentes y su leyenda | `HomeScreen.kt` | `SourceCloudCard`, `LegendRow` | 275-304, 307-318 |
| Dibujo de la nube: tamaños y posiciones | `HomeScreen.kt` | `cloudCircles`, `fitCloud`, `SourceCloud` | 329-338, 344-361, 395-434 |
| Nombres sobre los círculos de la nube | `HomeScreen.kt` | `cloudLabels` | 371-387 |
| Un estante de álbumes | `HomeScreen.kt` | `AlbumShelf` | 446-461 |
| Cuántos álbumes por estante (12) y qué entra en cada uno | `HomeScreen.kt` | `HomeScreen` › `val recent`, `HomeScreen` › `val added`, `HomeScreen` › `val rediscover` | 114, 115, 116 |
| Qué es «para redescubrir» (seis meses sin sonar) | `HomeScreen.kt` | `notPlayedLately` | 176-179 |
| Página «Ver todo» de un estante | `HomeScreen.kt` | `HomeShelfPage` | 465-496 |
| Grupos por fecha de esa página | `HomeScreen.kt` | `addedGroup`, `playedGroup` | 499-508, 511-517 |
| Inicio sin música | `HomeScreen.kt` | `EmptyLibrary` | 223-239 |
| Inicio mientras carga | `HomeScreen.kt` | `HomeSkeleton` | 211-219 |

## Buscar

**Qué hace:** busca en la biblioteca (canciones, artistas y álbumes) y, con Tidal conectado, en su catálogo. Muestra el mejor resultado, tres por sección y «Ver todo». Sin texto, las búsquedas recientes.
**Se llega desde:** la pestaña Buscar.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de la pantalla | `SearchScreen.kt` | `SearchScreen` › `LazyColumn(Modifier.fillMaxSize(), state = mainList` | 189 |
| Cuántos resultados por sección (3) | `SearchScreen.kt` | `PER_SECTION` | 80 |
| Chips de dónde buscar | `SearchScreen.kt` | `SearchScreen` › `item(key = "chips")` | 201 |
| Búsquedas recientes (lista) | `SearchScreen.kt` | `SearchScreen` › `item(key = "recent")` | 212 |
| Búsquedas recientes (cuántas y cuándo se guardan) | `UiSettings.kt` | `rememberSearch` | 50-56 |
| Cómo se elige el mejor resultado | `SearchScreen.kt` | `bestMatch` | 350-358 |
| Tarjeta del mejor resultado | `SearchScreen.kt` | `TopResultCard` | 363-415 |
| Fila de un resultado | `SearchScreen.kt` | `SearchRow` | 308-321 |
| Título de sección con «Ver todo» | `SearchScreen.kt` | `ResultsHeader` | 291-304 |
| Página «Ver todo» de una sección | `SearchScreen.kt` | `SearchScreen` › `SearchSection.ARTISTS -> itemsIndexed` | 180 |
| Sin resultados | `SearchScreen.kt` | `SearchScreen` › `item(key = "empty")` | 234 |
| Resultados del catálogo de Tidal | `TidalScreens.kt` | `rememberTidalSearch`, `tidalSearchResults` | 557-572, 593-629 |
| Cómo se convierte el texto en búsqueda (prefijos, tildes) | `library/Library.kt` | `ftsQuery`, `likePattern` | 1069, 1071 |
| Consultas a la base de datos | `LibraryDao.kt` | `search`, `searchIn`, `searchAlbums` | 262, 268, 287 |

## Historial de escucha

**Qué hace:** lo que sonó, agrupado en Hoy, Ayer, Esta semana y Antes, de 100 en 100 (D-174).
**Se llega desde:** Tú › Historial de escucha y «Ver todo» de Seguir escuchando.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `HistoryScreen.kt` | `ListeningHistoryPage` | 76-130 |
| Grupos por día | `HistoryScreen.kt` | `HistoryDay` | 60-72 |
| Fila de una reproducción y su hora | `HistoryScreen.kt` | `HistoryRow` | 137-160 |
| Canción que ya no está en la biblioteca | `HistoryScreen.kt` | `GoneRow` | 166-175 |
| Cuántas se leen por vez | `HistoryScreen.kt` | `PAGE` | 56 |
| Cuándo cuenta como escuchada (30 s o la mitad) | `NimbeatApp.kt` | `recordPlays` | 112-123 |
| Guardar una reproducción (2 años) y borrar todo | `library/Library.kt` | `recordPlay`, `clearHistory` | 580-587, 589 |
| Activar o apagar el historial | `library/Library.kt` | `setKeepHistory` | 188-192 |

## De dónde salen los datos

| Dato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Fuentes con su cantidad de canciones y su error | `LibraryDao.kt` | `sourceRows` | 135 |
| Álbumes | `LibraryDao.kt` | `albums` | 180 |
| Álbumes escuchados y cuándo | `LibraryDao.kt` | `recentAlbums` | 339 |
| Páginas del historial | `LibraryDao.kt` | `historyPage` | 334 |
| Canciones con copias en varias fuentes | `LibraryDao.kt` | `duplicateTrackCount` | 273 |

## Antes de tocar

- Inicio espera a tener todos sus datos antes de dibujar (`loading`), para que los bloques no salten.
- La nube también se usa en Tú, en Fuentes y en el asistente: un cambio en `SourceCloud` se ve en los cuatro.
- Buscar guarda la búsqueda 700 ms después de dejar de escribir.
- **Cómo comprobarlo:** `HomeTest.kt`, `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`.
