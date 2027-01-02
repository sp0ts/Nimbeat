# Windows: datos

[Volver al índice de Windows](windows.md)

**Qué hace:** guarda la biblioteca en `%LOCALAPPDATA%\Nimbeat\library.db`, con las mismas tablas y consultas que [Android](biblioteca-datos.md).

Ruta base: `windows/Nimbeat.Core/Data/`.

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Abrir la base, apartar una dañada, copiarla antes de migrar | `LibraryDatabase.cs` | `OpenAsync`, `SetAside`, `Backup` | 41-52, 112-118, 103-110 |
| Leer y escribir fuera del hilo de la interfaz | `LibraryDatabase.cs` | `ReadAsync`, `WriteAsync` | 123, 151-174 |
| Que una pantalla se entere de los cambios | `LibraryDatabase.cs` | `Watch`, `Changed` | 183, 33 |
| Las tablas y sus versiones | `Migrations.cs` | `Migrations`, `Migration` | 13-95, 4 |
| Las filas de cada tabla | `Entities.cs` | `SourceEntity`, `InstanceEntity`, `TrackEntity`, `AlbumEntity`, `PlaylistEntity` | 44-50, 62-72, 90-98, 76-81, 166-172 |
| Tipos de fuente, y «lo propio» (D-349) | `Entities.cs` | `SourceKind` | 6-21 |
| Lo que devuelven las consultas de las pantallas | `Data/Rows.cs` | `AlbumRow`, `SongRow`, `ArtistRow`, `SourceRow`, `PlaylistRow`, `HistoryPlay` | 12-17, 25-31, 34-37, 48-52, 55-59, 71-75 |
| Hacer una consulta, y qué tablas toca | `SqlSession.cs` | `SqlSession.Query`, `SqlSession.Execute`, `TablesOf`, `Tables` | 74-81, 103-108, 198-208, 13-17 |
| Fuentes y copias | `Repos.cs` | `SourceRepo`, `InstanceRepo` | 53-81, 84-155 |
| Canciones, álbumes y artistas; buscar; Mi música y Streaming | `Repos.cs` | `TrackRepo`, `AlbumRepo`, `ArtistRepo`, `InSource` | 158-231, 233-279, 281-341, 40 |
| La cola guardada | `ReposMore.cs` | `QueueRepo` | 201-209 |
| Me gusta, historial y descargas | `ReposMore.cs` | `LikeRepo`, `HistoryRepo`, `OfflineRepo` | 6-18, 21-45, 48-64 |
| Playlists, Tidal, letras y análisis de MQA | `ReposMore.cs` | `PlaylistRepo`, `TidalRepo`, `LyricsRepo`, `AnalysisRepo` | 66-126, 129-159, 162-172, 175-198 |
| Claves sin tildes ni mayúsculas, y separar artistas | `Library/Names.cs` | `Names.Key`, `Names.SplitArtists`, `Names.FtsQuery` | 16-35, 41-51, 65 |
| Color de cada fuente (D-175) | `Library/SourceColors.cs` | `SourceColors` | 9-37 |

## Cómo se usa

- `await db.ReadAsync(s => s.Albums.Rows(0))`: 0 es todo, −1 (`SourceKind.OwnSources`) lo propio, y si no, el id de una fuente.
- `await db.WriteAsync(s => { … })`: entero o nada. Varias consultas de una misma tarea van en una sola llamada.
- `db.Watch(s => s.Tracks.Count(0), n => …)`: lee ahora y cada vez que cambian las tablas que leyó. `Dispose` al irse de la pantalla.
- Las consultas de `LibraryDao.kt` que devuelven `Flow` son aquí una lectura más `Watch`.

## Cómo agregar una consulta

Una función en el repositorio de su tabla. Los datos van aparte (`@id`), nunca dentro del texto; una lista, con `Sql.Ids`. Las columnas se escriben una por una y en el orden en que las lee `Row`. Agrega su llamada a `EveryQueryRuns`, en `DatabaseTests.cs`.

## Cómo cambiar la base

1. Una `Migration` **al final** de `Migrations.All`, con el número que sigue. Las que ya salieron no se tocan.
2. La columna en `Entities.cs`: en el registro, en `Columns`, en `Read` y en `Values`, en el mismo orden.
3. Una tabla nueva, además, en `Tables` y en `SqlSession.NamesOf`; si se borra con otra, en `SqlSession.WithChildren`.
4. Una tabla solo de Windows se hace igual. `ItHasTheTablesOfAndroid` exige las de Android, no que falten otras.

## Biblioteca de muestra

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Escribirla en una base vacía (`--muestra`) | `Sample/SampleLibrary.cs` | `SampleLibrary.FillAsync` | 19-31 |
| Escribir un PNG: portadas de muestra y capturas | `Sample/Png.cs` | `Png.Encode` | 12-32 |
| Sacar sus datos de la maqueta | `muestra.mjs` | `const out` | 13 |

## Antes de tocar

- La base empieza con todo lo que Android tenía en su versión 14, y desde ahí lleva su propia numeración (D-354).
- Una lista incompleta de una fuente nunca borra: `InstanceRepo.Delete` se llama solo con la lista completa.
- Me gusta, letras, playlists e imágenes de artistas se guardan por la clave del nombre y el historial por copia: no dependen de los ids, que cambian al reagrupar.
- La música de la muestra no existe en el disco: no se escanea ni suena.
- **Cómo comprobarlo:** `windows/revisar.sh` con `DatabaseTests.cs` y `SampleTests.cs`. `NIMBEAT_MUESTRA=archivo.png` guarda una portada de muestra.
