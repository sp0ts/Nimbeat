# Windows: la biblioteca por dentro

[Volver al índice de Windows](windows.md)

**Qué hace:** convierte carpetas en biblioteca. Lista cada fuente, lee las etiquetas de lo nuevo, agrupa las copias en canciones, álbumes y artistas, guarda las portadas y se entera de los cambios. Porta [el código de Android](biblioteca-datos.md). Las tablas están en [Datos](windows-datos.md) y las pantallas de Fuentes, en [Pantallas](windows-pantallas.md#fuentes).

Rutas base: `windows/Nimbeat.Core/Library/`, `Scan/` y `Tags/`. No usan WinUI: se prueban en Linux.

## Por dónde se entra

`hub.App.Sources` (`MusicLibrary`) es la clase central: una para toda la app, desde cualquier hilo.

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Agregar una carpeta, o una fuente de otro tipo ya probada | `Library/MusicLibrary.cs` | `AddFolderAsync`, `AddAsync` | 128-148, 152-161 |
| Poner al día una o todas, y dejar de leer | `Library/MusicLibrary.cs` | `ScanAsync`, `ScanAllAsync`, `Cancel` | 241, 243-247, 250 |
| En qué va cada una, y enterarse | `Library/MusicLibrary.cs` | `StateOf`, `Busy`, `Changed`, `Settled` | 67, 69, 73, 75 |
| Quitar una, con su Deshacer | `Library/MusicLibrary.cs` | `RemoveAsync` | 180-211 |
| Nombre, organizar por, portadas y cambiar su carpeta | `Library/MusicLibrary.cs` | `RenameAsync`, `SetOrganizeAsync`, `SetCoversAsync`, `MoveAsync` | 362, 365-369, 372-377, 214-229 |
| Reagrupar sin leer archivos | `Library/MusicLibrary.cs` | `RegroupAsync`, `Regrouping` | 380-392, 71 |
| Lo que corre al abrir y al cerrar la app | `Library/MusicLibrary.cs` | `StartAsync`, `DisposeAsync` | 80-89, 109-121 |
| → un trabajo: esperas, turnos, errores y reintentos | `Library/MusicLibrary.cs` | `RunAsync`, `EndAsync`, `Retries` | 276-328, 330-352, 27 |
| Cómo se abre cada tipo de fuente | `Library/MusicLibrary.cs` | `Kinds` | 64 |

## Escanear

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| El escaneo, paso a paso | `Scan/Scanner.cs` | `Scanner.ScanAsync` | 49-92 |
| Archivos que cambiaron de lugar o de nombre | `Scan/Scanner.cs` | `MoveAsync` | 101-131 |
| Leer varios a la vez, y guardar de a ratos | `Scan/Scanner.cs` | `ReadAllAsync`, `ReadUnitAsync`, `Save` | 155-215, 218-261, 291-312 |
| Por carpetas: aparecer antes de leer | `Scan/Scanner.cs` | `PlaceByFolderAsync` | 138-150 |
| Qué imagen es la portada; las que llegan después; cambiar la preferida | `Scan/Scanner.cs` | `BestCover`, `CoverIn`, `LateCoversAsync`, `RefreshCoversAsync` | 281-287, 270-276, 327-334, 339-366 |
| Lo que toda fuente debe saber hacer | `Scan/Sources.cs` | `ISource`, `IFileSource`, `SourceListing`, `SourceFile` | 112-118, 121-141, 24-32, 13-18 |
| El avance y los problemas de una fuente | `Scan/Sources.cs` | `ScanState`, `SourceTrouble`, `SourceProblem`, `SourceTroubleException` | 89-101, 47-57, 66-82, 60-63 |
| Qué archivos son música, también para abrir sueltos | `Scan/Sources.cs` | `AudioFiles` | 34-44 |
| Carpetas del PC: enlaces, ocultos, OneDrive, sin permiso | `Scan/LocalFolder.cs` | `LocalFolder`, `LocalFolder.IsAsleep`, `LocalFolder.Contains` | 8-141, 17, 96-101 |
| Enterarse de los cambios, y de un disco que se va y vuelve | `Scan/FolderWatch.cs` | `FolderWatch` | 11-134 |
| Si el disco es rápido o se puede desconectar | `Shell/Disks.cs` | `Disks.Of` | 14-37 |
| Guardar las portadas, y borrar las que nadie usa | `Scan/ArtStore.cs` | `ArtStore`, `ArtStore.Prune` | 11-49, 39-48 |
| → achicarlas al guardarlas | `Pieces/Covers.cs` | `ForStoreAsync` | 117-121 |
| La muestra, que no se escanea | `Sample/SampleSource.cs` | `SampleSource` | 6-23 |

## Etiquetas

| Formato | Archivo | Símbolo | Línea |
|---|---|---|---|
| Reconocer el formato; FLAC y comentarios Vorbis; la mejor portada | `Tags/AudioTagReader.cs` | `AudioTagReader.ReadAsync`, `Flac`, `Vorbis`, `PictureRef` | 14-27, 120-177, 98-118, 73-96 |
| MP3 y AAC suelto | `Tags/Id3.cs` | `Id3`, `Mpeg` | 8-227, 230-293 |
| M4A, Ogg, Opus | `Tags/Mp4.cs` | `Mp4`, `Ogg` | 11-129, 132-190 |
| WAV, W64, AIFF, CAF, DSF; DFF; APE, WavPack y TTA | `Tags/Riff.cs` | `Riff`, `Dff`, `Ape` | 7-137, 140-181, 184-242 |
| Los campos que se guardan | `Tags/TrackTags.cs` | `TrackTags`, `TagBuilder` | 12-17, 23-135 |
| Leer solo partes de un archivo, del disco o de la nube | `Tags/RangeReader.cs` | `RangeReader` | 24-72 |
| Un texto que dice ser latin-1 | `Tags/RangeReader.cs` | `Bytes.Loose` | 107-112 |

## Agrupar

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Juntar copias en canciones, álbumes y artistas | `Library/Librarian.cs` | `Librarian.Attach`, `Match`, `Librarian.AlbumArtist`, `Librarian.Regroup` | 52-86, 92-104, 44-50, 121-134 |
| Datos sacados de la ruta | `Library/PathTags.cs` | `PathTags.Parse` | 13-40 |
| Cómo se comparan los nombres | `Library/Names.cs` | `Names.Key` | 16-35 |

## Cómo agregar un tipo de fuente

1. Una clase. Si es una carpeta con archivos (Dropbox, SMB, SFTP, FTP, WebDAV), `IFileSource`: listar, abrir por partes y leer una imagen; el escaneo, las etiquetas y las portadas ya están. Si da los datos por su API (Navidrome, Jellyfin, Plex, Tidal), `ISource`: `UpdateAsync` escribe en la base con `Librarian`.
2. `app.Sources.Kinds[SourceKind.X] = s => new …` en `Services`. Las claves se guardan en `ICredentials`; `AddAsync` da el id antes de leer (`ready`).
3. Lo que impide leerla se lanza con `SourceTroubleException` y su `SourceTrouble`: de eso dependen el aviso, el reintento y el color del punto. Un archivo que no abre lanza cualquier otra cosa, y se intenta otra vez en el próximo escaneo.
4. Si sabe listar solo los cambios, `SourceListing` con `Complete: false`, `Removed` y `Cursor`.
5. En pantalla: su `Connect` en `SourceLook.Types` ([Pantallas](windows-pantallas.md#fuentes)). Para que suene, su `ICopyOpener` ([Reproductor](windows-reproductor.md#cómo-agregar-una-fuente-que-suena)).

## Antes de tocar

- **Una lista incompleta nunca borra.** `Complete` es true solo si se leyó todo. Una carpeta cerrada con música adentro (`Closed`), o una que de pronto está vacía, tampoco borran; vacía, solo si lo pide la persona (`byHand`).
- `Location` y `Path` son la ruta dentro de la fuente, con «/». `Uri` es la completa: si cambia la raíz, `SetUris`.
- `Rev` es tamaño y fecha. Vacía: falta leerlo. Con «*»: está en OneDrive sin descargar, y muestra los datos de su ruta.
- Un archivo movido se reconoce por su `Rev`: si cambias cómo se arma, se pierde el historial al mover.
- El escaneo guarda cerca de una vez por segundo: guardar más seguido redibuja las pantallas sin parar.
- `AppPaths.Art` es solo para portadas de álbumes: `Prune` borra lo demás. La imagen de una playlist va en otra carpeta.
- Android dice «Cancelado», los nombres desconocidos y los errores en la base; aquí el problema se guarda como tipo y código, y el texto se arma al mostrarlo.
- **Cómo comprobarlo:** `windows/revisar.sh`, con `TagTests.cs`, `ScanTests.cs` y `LocalLibraryTests.cs`. Con la app de verdad, `windows/ci/biblioteca.ps1` en GitHub ([Pruebas](windows-pruebas.md)).
