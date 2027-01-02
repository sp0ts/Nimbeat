# Windows: pruebas y compilación

[Volver al índice de Windows](windows.md)

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **Desde Linux:** compilar todo el C# y correr las pruebas del núcleo | `windows/revisar.sh` | `dotnet build`, `dotnet test` | 16, 4 |
| Los tres proyectos juntos, para abrirlos en un editor | `Nimbeat.slnx` | `Nimbeat.Core.csproj` | 2 |
| El núcleo: paquetes y archivos incluidos | `Nimbeat.Core.csproj` | `PackageReference`, `EmbeddedResource` | 14, 19 |
| La app: versión, paquetes y archivos incluidos | `Nimbeat.csproj` | `<Version>`, `PackageReference`, `<Content` | 7, 41, 46 |
| Qué Windows admite, y la escala de la pantalla | `app.manifest` | `supportedOS`, `dpiAwareness` | 6, 11 |
| Compilar la DLL del motor desde Linux | `engine/windows.sh` | `FILES=(` | 22 |
| Pruebas de la DLL | `capi_tests.cpp` | `testLossless`, `testNegotiation`, `testProcessing`, `testQueue`, `testSlowSource`, `testOutput`, `testCrashFile` | 73-83, 104-147, 150-175, 178-191, 206-228, 292-316, 385-416 |
| Instalador y accesos del menú Inicio | `windows/instalador.iss` | `[Setup]`, `[Icons]` | 4, 44 |

## Pruebas del núcleo

| Qué prueba | Archivo | Símbolo | Línea |
|---|---|---|---|
| Base: todas las consultas, migrar, dañada, buscar con acentos, avisos, igual a Android | `DatabaseTests.cs` | `EveryQueryRuns`, `MigratingKeepsEverythingAndLeavesACopy`, `ADamagedOneIsSetAsideAndAnotherStarts`, `ItHasTheTablesOfAndroid` | 73-149, 174-188, 202-219, 260-277 |
| Lo que se tapa en el registro | `RedactorTests.cs` | `NothingPersonalIsLeft`, `TheCutNeverLeavesHalfASecret` | 51-56, 114-122 |
| Registro, cierres inesperados e informe sin secretos | `DiagnosticsTests.cs` | `ItNeverGrowsPastItsLimit`, `AnUnexpectedOneSaysWhy`, `TheReportHasNoSecrets` | 45-55, 70-87, 103-130 |
| Ajustes y credenciales | `SettingsTests.cs` | `TheyAreKept`, `CredentialsAreKeptEncrypted` | 12-38, 74-87 |
| Historial, selección, columnas que caben y calidad | `NavigationTests.cs` | `BackReturnsToTheExactPlace`, `SelectionFollowsItsSongs`, `ColumnsThatDontFitLeaveInOrder` | 13-26, 64-77, 80-91 |
| Textos en los dos idiomas, números y claves de nombres | `TextTests.cs` | `BothLanguagesHaveTheSameTextsAndData`, `KeysAreTheOnesOfAndroid` | 30-42, 88 |
| El reproductor completo, también con miles de órdenes al azar | `PlayerTests.cs` | `RandomOrdersNeverBreakTheRules`, `MusicStartsWithItsVolume`, `UnpluggingPausesThereAndNeverUsesAnother` | 421-479, 17-43, 200-219 |
| La cola contra un modelo, aleatorio y retomar | `PlayerTests.cs` | `ThousandsOfChangesMatchTheModel`, `EditingTheNextOneWhileItSounds`, `TheQueueComesBackPausedAtItsPoint` | 505-531, 534-556, 580-610 |
| → el motor, las salidas y el reloj de mentira | `PlayerRig.cs` | `Rig`, `FakeEngine`, `Stage` | 233-268, 59-204, 9-53 |
| Ecualizador igual al de Android, ruta de señal, qué copia suena y nombres de las salidas | `SoundTests.cs` | `TheCurveIsTheOneOfAndroid`, `ThePathSaysOnlyWhatTheEngineDid`, `TheCopyThatPlaysFollowsTheRules` | 13-23, 123-140, 147-166 |
| Etiquetas: un archivo de verdad de cada formato (`Audio/`, hechos con ffmpeg), las de Android y miles de archivos dañados | `TagTests.cs` | `RealFilesOfEachFormat`, `AllTheId3s`, `DamagedFilesNeverBreakIt` | 17-32, 74-104, 193-210 |
| → archivos armados byte por byte | `Bits.cs` | `Bits` | 8-60 |
| Escanear: las de Android, listas incompletas, mover y renombrar, cancelar y retomar, portadas | `ScanTests.cs` | `AnIncompleteListNeverDeletes`, `MovedAndRenamedSongsKeepEverything`, `CancellingKeepsWhatWasReadAndResumes`, `CoversOfTheFolderAndOfTheFiles` | 173-213, 216-264, 267-283, 326-361 |
| Carpetas de verdad: rutas largas, enlaces, vigilar, un disco que se va, y diez mil canciones con su tiempo y su memoria | `LocalLibraryTests.cs` | `ListingAFolder`, `ChangesAreNoticed`, `AFolderThatGoesAwayLosesNothing`, `TenThousandSongs` | 47-76, 188-214, 89-108, 233-254 |
| Biblioteca de muestra | `SampleTests.cs` | `SampleTests` | 7-30 |

## GitHub

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Los pasos: núcleo, motor, sonido y app | `.github/workflows/windows.yml` | `nucleo:`, `motor:`, `sonido:`, `app:` | 25, 37, 69, 110 |
| Claves de Tidal, desde los secretos | `.github/workflows/windows.yml` | `NIMBEAT_TIDAL_DEVICE_CLIENT_ID` | 134 |
| Recorrer las pantallas, el informe sin ventana, el arranque seguro y el aviso de cierre | `windows/ci/recorrido.ps1` | `function Abrir` | 11 |
| Medir arranque, memoria y desplazamiento, y que suene de verdad en exclusivo y compartido | `windows/ci/medir.ps1` | `function Medir` | 8 |
| La biblioteca con música de verdad: agregar una carpeta, verla, que suene, cambiarla, desconectarla, y diez mil canciones | `windows/ci/biblioteca.ps1` | `$Songs` | 3 |
| Ver dónde se cayó la app | `windows/ci/depurar.ps1` | `$cdb` | 4 |
| Audio virtual | `windows/ci/audio-virtual.ps1` | `$driver` | 7 |
| Repetir las pruebas de sonido, también desconectando el dispositivo | `windows/ci/repetir-motor.ps1` | `$Desconectar` | 5 |

Corre en cada push del PR, también si ese push solo toca documentos (GitHub mira el PR entero), y en `main`, al fusionar. Un push nuevo cancela la compilación anterior. `[skip ci]` en el mensaje la evita.

- **Instalador y ZIP:** artefacto `INSTALADOR-Nimbeat-Windows`. **Capturas, resultado del recorrido, informe de ejemplo y mediciones:** `capturas-windows`.
- Para bajarlos: `gh api repos/sp0ts/nimbeat/actions/runs/<id>/artifacts` da su número, y `gh api repos/sp0ts/nimbeat/actions/artifacts/<número>/zip > x.zip`.

## Antes de tocar

- Primero, una vez: `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`. Después, `engine/windows.sh prueba`.
- `AppId` del instalador no cambia nunca: con otro, la versión nueva no reemplaza a la anterior.
- El instalador usa la versión de `Nimbeat.csproj`.
- Wine perdona errores de memoria que Windows no: lo que pasa en Wine igual tiene que pasar en GitHub.
