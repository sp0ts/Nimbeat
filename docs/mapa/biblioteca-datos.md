# Biblioteca por dentro: base de datos, lectura, copias y descargas

**Qué hace:** guarda el índice de tu música, lee las fuentes, junta las copias de una misma canción y decide cuál suena.

Ruta base: `library/src/main/java/app/nimbeat/library/`. Este módulo no tiene pantallas: la app le habla casi siempre por `Library`.

## Base de datos

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Tablas y columnas | `Entities.kt` | `SourceEntity`, `InstanceEntity`, `TrackEntity`, `AlbumEntity`, `ArtistEntity`, `PlaylistEntity` | 13-30, 70-98, 119-134, 101-108, 111-115, 225-246 |
| Tipos de fuente | `Entities.kt` | `SourceKind` | 32-48 |
| Todas las consultas | `LibraryDao.kt` | `LibraryDao` | 121-511 |
| Versión y migraciones | `LibraryDatabase.kt` | `version =`, `autoMigrations =` | 13, 21 |

Una `TrackEntity` es la canción; cada archivo suyo es una `InstanceEntity` (D-51).

**Para agregar una columna o una tabla:** cámbiala en `Entities.kt` con un valor por defecto, sube `version`, agrega su `AutoMigration` y compila: Room escribe el esquema nuevo en `library/schemas/`, que también se guarda en el repositorio. Sin migración, la biblioteca se borra y se vuelve a leer.

## Leer las fuentes

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Actualizar una fuente o todas | `library/Library.kt` | `scan`, `scanAll`, `cancel` | 330-339, 394, 396 |
| Qué lector usa cada fuente | `library/Library.kt` | `sourceOf` | 1055-1063 |
| Comparar y leer solo lo nuevo | `Scanner.kt` | `Scanner.scan` | 43-113 |
| Lo que toda fuente debe saber hacer | `LibrarySource.kt` | `LibrarySource` | 15-38 |
| Carpetas del teléfono | `LocalFolderSource.kt` | `LocalFolderSource` | 18-83 |
| Datos sacados del nombre del archivo | `PathTags.kt` | `PathTags.parse` | 14-53 |

## Etiquetas

| Formato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Reconocer el formato; FLAC y Vorbis | `AudioTagReader.kt` | `AudioTagReader.read`, `Flac`, `Vorbis` | 13-48, 108-168, 85-106 |
| MP3 | `Id3.kt` | `Id3`, `Mpeg` | 7-244, 247-308 |
| M4A, Ogg y Opus | `Mp4.kt` | `Mp4`, `Ogg` | 8-124, 127-194 |
| WAV, AIFF, DSF, DFF y APE | `Riff.kt` | `Riff`, `Dff`, `Ape` | 7-118, 124-183, 186-214 |
| Campos que se guardan | `TrackTags.kt` | `TrackTags`, `TagBuilder` | 5-25, 30-154 |
| Leer solo partes de un archivo remoto | `RangeReader.kt` | `RangeReader` | 19-78 |

## Agrupar y elegir copias

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Juntar archivos en canciones, álbumes y artistas | `Librarian.kt` | `Librarian.attachFolder`, `Librarian.match` | 22-30, 81-95 |
| Cómo se comparan los nombres | `Names.kt` | `Names.key`, `Names.splitArtists` | 17-18, 24-34 |
| Orden de preferencia entre copias | `library/Library.kt` | `copyOrder`, `candidates` | 618-635, 648-654 |
| Reglas de copias | `library/CopyRules.kt` | `CopyMode`, `CopyPolicy` | 7-19, 25-35 |
| Qué suena y qué se muestra | `library/Library.kt` | `playablesOf`, `looksOf` | 761-764, 732-758 |
| Otra copia si una falla | `library/Library.kt` | `alternative` | 888-897 |
| Reagrupar todo | `library/Library.kt` | `regroupNow` | 565-575 |
| Color de cada fuente | `library/SourceColors.kt` | `SourceColors` | 14-58 |

## Abrir, caché y descargas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Abrir una copia para el motor | `library/Library.kt` | `open`, `openOther` | 931-957, 960-967 |
| Leer de la nube mientras suena | `RemoteStream.kt` | `RemoteStream` | 31-180 |
| Caché y su límite | `StreamCache.kt` | `StreamCache` | 26-146 |
| Cola de descargas | `Downloads.kt` | `Downloads.add`, `Downloads.work` | 109-117, 210-231 |
| Calidades de descarga | `Downloads.kt` | `DownloadQuality` | 34-42 |
| Guardar un archivo solo si llegó entero | `Downloads.kt` | `publish` | 411-424 |
| Descargas en segundo plano y su notificación | `DownloadWork.kt` | `DownloadWorker` | 32-97 |
| Portadas guardadas | `ArtStore.kt` | `ArtStore` | 10-39 |

## Letras, artistas y otros

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de búsqueda de una letra | `lyrics/Lyrics.kt` | `Lyrics.load` | 87-129 |
| Letras de internet | `LrcLib.kt` | `LrcLib` | 29-94 |
| Leer y escribir LRC | `Lrc.kt` | `Lrc.parse`, `Lrc.format` | 35-64, 67-69 |
| Letra dentro del archivo o al lado | `library/Library.kt` | `embeddedLyrics`, `sidecarLyrics` | 1005-1013, 1016-1042 |
| Fotos de artistas de internet | `ArtistWeb.kt` | `ArtistWeb.find` | 47-58 |
| Accesos cifrados | `Credentials.kt` | `KeystoreCredentials` | 24-63 |
| Mensajes de este módulo en los dos idiomas | `LibText.kt` | `tr` | 13 |

## Antes de tocar

- Me gusta, letras e imágenes de artistas se guardan por la clave del nombre, no por id, para sobrevivir a una reagrupación. Si cambias `Names.key`, esas marcas pueden perderse.
- Los textos de este módulo no están en `strings.xml`: se escriben con `tr("español", "inglés")`.
- **Cómo comprobarlo:** `ScanTest.kt`, `OfflineTest.kt`, `AudioTagReaderTest.kt`, `RemoteStreamTest.kt`, `LyricsTest.kt`, `PlaylistsTest.kt`, `ArtistWebTest.kt`, `ArtistImagesTest.kt`, `SourceColorsTest.kt` y `SourceColorsMigrationTest.kt`.
