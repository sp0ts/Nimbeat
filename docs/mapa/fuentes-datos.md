# Fuentes: conexión y lectura

**Qué hace:** habla con Dropbox, los servidores propios, las carpetas de red y Tidal.

Ruta base: `library/src/main/java/app/nimbeat/library/`. Las hojas para conectar están en [Pantallas de Fuentes](fuentes-pantallas.md).

## Dropbox

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Inicio de sesión | `DropboxConnector.kt` | `DropboxConnector.begin`, `DropboxConnector.complete` | 35-41, 46-71 |
| Permisos y renovación del acceso | `DropboxAuth.kt` | `DropboxAuth` | 18-93 |
| Pedidos a Dropbox y reintentos | `DropboxClient.kt` | `DropboxClient` | 50-323 |
| Listar y ver solo los cambios | `DropboxSource.kt` | `DropboxSource.list` | 35-69 |

## Servidores propios

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Conectar, probar y actualizar | `Servers.kt` | `Servers.connect`, `Servers.test`, `Servers.sync` | 75-95, 68-72, 144-171 |
| Lo que todo servidor debe saber hacer | `ServerModels.kt` | `ServerApi`, `ServerTrack` | 72-88, 14-54 |
| Navidrome y Subsonic | `SubsonicApi.kt` | `SubsonicApi` | 21-184 |
| Jellyfin | `JellyfinApi.kt` | `JellyfinApi` | 23-155 |
| Plex | `PlexApi.kt` | `PlexApi`, `PlexAuth` | 73-203, 28-70 |

## Carpetas de red

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Conectar y recorrer carpetas | `Network.kt` | `Network.connect`, `Network.browse` | 39-46, 49-52 |
| Direcciones (`smb://`, `sftp://`…) | `RemoteFs.kt` | `NetAddress` | 41-102 |
| Lo que todo protocolo debe saber hacer | `RemoteFs.kt` | `RemoteFs` | 23-32 |
| SMB | `SmbFs.kt` | `SmbFs` | 30-156 |
| SFTP y la huella del servidor | `SftpFs.kt` | `SftpFs`, `TrustOnFirstUse` | 24-122, 128-149 |
| FTP | `FtpFs.kt` | `FtpFs` | 20-122 |
| WebDAV | `WebDavFs.kt` | `WebDavFs` | 25-115 |

## Tidal

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Sincronizar con la cuenta | `Tidal.kt` | `Tidal.syncNow`, `Tidal.sync` | 328-334, 347-581 |
| Lo que se ve mientras se carga (D-348) | `Tidal.kt` | `Tidal.sync` › `suspend fun show(`, `Tidal.place` | 372, 698-722 |
| Todos los artistas de cada álbum: en bloque y, si no, de a uno | `Tidal.kt` | `Tidal.albumArtists` | 748-787 |
| → el pedido de 20 álbumes por la API oficial (D-347) | `TidalApi.kt` | `TidalApi.albumArtistsBlock` | 202-225 |
| Por dónde va la primera carga, y su pausa sin internet (D-349) | `Tidal.kt` | `TidalLoad`, `Tidal.awaitResume` | 84-87, 337-339 |
| Portadas de Tidal | `Tidal.kt` | `Tidal.fetchCovers` | 727-738 |
| Me gusta y seguidos hacia Tidal | `Tidal.kt` | `Tidal.favoriteTrack`, `Tidal.follow`, `Tidal.pushPending` | 900-914, 932-936, 1012-1031 |
| Agregar sin Me gusta | `Tidal.kt` | `Tidal.keepTracks`, `Tidal.keepAlbum` | 954-963, 966-975 |
| Elegir la calidad | `Tidal.kt` | `Tidal.currentQuality` | 1206-1211 |
| Mixes, novedades y búsqueda | `Tidal.kt` | `Tidal.mixes`, `Tidal.newReleases`, `Tidal.search` | 1037, 1066-1076, 1043 |
| Pedidos a Tidal e inicio de sesión | `TidalApi.kt` | `TidalApi` | 35-474 |
| Claves que se ponen al compilar | `TidalApi.kt` | `TidalKeys` | 477-491 |
| Leer el audio | `TidalMedia.kt` | `TidalMedia` | 31-280 |
| Datos de álbumes, canciones y calidad | `TidalModels.kt` | `TAlbum`, `TTrack`, `TidalAudioFormat` | 22-46, 48-89, 131-146 |

## Cómo agregar un tipo de fuente

1. Su tipo, en `SourceKind` (`Entities.kt`).
2. Su lector: `ServerApi` si el servidor da los datos de cada canción, `RemoteFs` si es una carpeta, o `LibrarySource` en otro caso.
3. Su conexión y su lectura en `Library`: `connectServer` o `addNetworkFolder`, y `sourceOf`, `open` y `remove`. `open` devuelve null si la copia ya no está y lanza el motivo si falló: el reproductor decide con él si reintenta (D-342).
4. Su color en `SourceColors.preferred`; su icono y su nombre en `kindIcon` y `sourceKindLine`.
5. Su opción en `AddSourceSheet` y en `SERVER_KINDS` o `NET_KINDS`.

## Antes de tocar

- Las claves de Tidal no se guardan en el repositorio (D-132).
- Una lista de Tidal incompleta nunca borra nada: revisa `TList.complete` antes de quitar canciones.
- **Cómo comprobarlo:** `DropboxTest.kt`, `ServersTest.kt`, `NetworkTest.kt`, `NetFsTest.kt`, `TidalTest.kt` y `TidalAudioQualityTest.kt`. La conexión real se comprueba con tus cuentas.
