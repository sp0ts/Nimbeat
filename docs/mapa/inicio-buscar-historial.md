# Inicio, Buscar e Historial de escucha

Ruta base de las pantallas: `app/src/main/java/app/nimbeat/ui/`.

## Inicio

**Qué hace:** saludo con el estado de las fuentes, tarjeta para retomar, nube de fuentes y tres estantes: seguir escuchando, agregado recientemente y para redescubrir. Sin música, invita a agregar una fuente.
**Se llega desde:** la pestaña Inicio. «Ver todo» de un estante abre `HomeShelfPage` con `Navigation.openShelf`.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de los bloques y cuándo sale cada uno | `HomeScreen.kt` | `HomeScreen` › `val blocks` | 132 |
| Saludo y las horas en que cambia | `HomeScreen.kt` | `greeting` | 456-460 |
| Línea de estado de las fuentes | `HomeScreen.kt` | `HomeStatus` | 190-208 |
| Aviso de una fuente que falló | `HomeScreen.kt` | `SourceProblem` | 212-215 |
| Tarjeta «Termina de configurar» | `Setup.kt` | `FinishSetupCard` | 935-948 |
| Tarjeta para retomar (solo sin cola) | `HomeScreen.kt` | `ResumeCard`, `HomeScreen` › `val resume` | 254-275, 129 |
| Tarjeta con la nube de fuentes y su leyenda | `HomeScreen.kt` | `SourceCloudCard`, `LegendRow` | 283-322, 325-336 |
| Dibujo de la nube: tamaños y posiciones | `HomeScreen.kt` | `cloudCircles`, `fitCloud`, `SourceCloud` | 347-356, 362-379, 413-452 |
| Nombres sobre los círculos de la nube | `HomeScreen.kt` | `cloudLabels` | 389-405 |
| Un estante de álbumes | `HomeScreen.kt` | `AlbumShelf` | 464-482 |
| Cuántos álbumes por estante (12) y qué entra en cada uno | `HomeScreen.kt` | `HomeScreen` › `val recent`, `HomeScreen` › `val added`, `HomeScreen` › `val rediscover` | 119, 120, 122 |
| Qué es «para redescubrir» (seis meses sin sonar) | `HomeScreen.kt` | `notPlayedLately` | 183-186 |
| Lo agregado cuenta solo lo propio, sin Tidal (D-349) | `HomeScreen.kt` | `HomeScreen` › `val ownRows` | 105 |
| Página «Ver todo» de un estante | `HomeScreen.kt` | `HomeShelfPage` | 486-517 |
| Grupos por fecha de esa página | `HomeScreen.kt` | `addedGroup`, `playedGroup` | 520-529, 532-538 |
| Inicio sin música | `HomeScreen.kt` | `EmptyLibrary` | 230-246 |
| Inicio mientras carga | `HomeScreen.kt` | `HomeSkeleton` | 218-226 |

## Buscar

**Qué hace:** busca en la biblioteca (canciones, artistas y álbumes) y, con Tidal conectado, en su catálogo. Muestra el mejor resultado, tres por sección y «Ver todo». Sin texto, las búsquedas recientes.
**Se llega desde:** la pestaña Buscar.

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de la pantalla | `SearchScreen.kt` | `SearchScreen` › `LazyColumn(Modifier.fillMaxSize(), state = mainList` | 203 |
| Cuántos resultados por sección (3) | `SearchScreen.kt` | `PER_SECTION` | 81 |
| Chips de dónde buscar | `SearchScreen.kt` | `SearchScreen` › `item(key = "chips")` | 216 |
| Dos grupos al buscar en todo: Mi música y Streaming (D-349) | `SearchScreen.kt` | `SearchScreen` › `fun group(`, `Group`, `GroupHeader` | 273, 305-314, 318-326 |
| Búsquedas recientes (lista) | `SearchScreen.kt` | `SearchScreen` › `item(key = "recent")` | 229 |
| Búsquedas recientes (cuántas y cuándo se guardan) | `UiSettings.kt` | `rememberSearch` | 55-61 |
| Cómo se elige el mejor resultado | `SearchScreen.kt` | `bestMatch` | 404-412 |
| Tarjeta del mejor resultado | `SearchScreen.kt` | `TopResultCard` | 417-469 |
| Fila de un resultado | `SearchScreen.kt` | `SearchRow` | 362-375 |
| Título de sección con «Ver todo» | `SearchScreen.kt` | `ResultsHeader` | 345-358 |
| Página «Ver todo» de una sección | `SearchScreen.kt` | `SearchScreen` › `SearchSection.ARTISTS -> itemsIndexed` | 194 |
| Sin resultados | `SearchScreen.kt` | `SearchScreen` › `item(key = "empty")` | 251 |
| Resultados del catálogo de Tidal | `TidalScreens.kt` | `rememberTidalSearch`, `tidalSearchResults` | 532-547, 568-604 |
| Cómo se convierte el texto en búsqueda (prefijos, tildes) | `library/Library.kt` | `ftsQuery`, `likePattern` | 1071, 1073 |
| Consultas a la base de datos | `LibraryDao.kt` | `search`, `searchIn`, `searchAlbums` | 272, 278, 308 |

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
| Cuándo cuenta como escuchada (30 s o la mitad) | `NimbeatApp.kt` | `recordPlays` | 151-163 |
| Guardar una reproducción (2 años) y borrar todo | `library/Library.kt` | `recordPlay`, `clearHistory` | 582-589, 591 |
| Activar o apagar el historial | `library/Library.kt` | `setKeepHistory` | 190-194 |

## De dónde salen los datos

| Dato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Fuentes con su cantidad de canciones y su error | `LibraryDao.kt` | `sourceRows` | 145 |
| Álbumes | `LibraryDao.kt` | `albums` | 190 |
| Álbumes escuchados y cuándo | `LibraryDao.kt` | `recentAlbums` | 364 |
| Páginas del historial | `LibraryDao.kt` | `historyPage` | 359 |
| Canciones con copias en varias fuentes | `LibraryDao.kt` | `duplicateTrackCount` | 294 |

## Antes de tocar

- Inicio espera a tener todos sus datos antes de dibujar (`loading`), para que los bloques no salten.
- La nube también se usa en Tú, en Fuentes y en el asistente: un cambio en `SourceCloud` se ve en los cuatro.
- Buscar guarda la búsqueda 700 ms después de dejar de escribir.
- **Cómo comprobarlo:** `HomeTest.kt`, `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`.
