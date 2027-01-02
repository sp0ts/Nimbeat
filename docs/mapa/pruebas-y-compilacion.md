# Pruebas y compilación

## Qué comprobar según lo que cambies

| Cambiaste | Comando |
|---|---|
| Una pantalla o el reproductor | `./gradlew :app:testDebugUnitTest` |
| El aspecto de una pantalla | `NIMBEAT_SHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*FidelityShotsTest*'` (deja las imágenes en `app/build/fidelity`) |
| La biblioteca o una fuente | `./gradlew :library:testDebugUnitTest` |
| El motor | `engine/src/test/cpp/run.sh` |
| El motor en Windows, o la app de Windows | `engine/windows.sh prueba` y lo que diga [Windows](windows.md#compilar-y-probar) |
| Este mapa, o nombres y lugares del código | `python3 docs/mapa/lineas.py` |

Una sola clase de pruebas: agrega `--tests '*NombreTest*'`.

## Dónde están las pruebas

| Prueba | Archivo |
|---|---|
| Pantallas completas | `AppScreensTest.kt`, `HomeTest.kt`, `LibrarySectionsTest.kt`, `ToolsPagesTest.kt`, `SourcesTest.kt`, `TabletTest.kt`, `NavigationTest.kt`, `BluetoothSheetTest.kt`, `PermissionsTest.kt`, `MainActivityTest.kt` |
| Capturas en claro, oscuro y tableta | `FidelityShotsTest.kt`, con los datos de `FidelityFixture.kt` |
| Reproductor y ecualizador | `PlayerStartTest.kt` (con el motor de mentira), `PlayerRig.kt` (lo común), `PlayerVolumeTest.kt`, `PlayerDepthTest.kt`, `PlayerResumeTest.kt`, `PlayerNextTest.kt`, `PlayerOrdersTest.kt`, `PlayerQueueIdleTest.kt`, `PlayerDiagnosticsTest.kt`, `NextTryTest.kt`, `PlayerSignalTest.kt`, `SoundGateTest.kt`, `EqTest.kt`, `BtPlanTest.kt`, `BtAsksTest.kt`, `BtProxyTest.kt`, `PlayerBluetoothTest.kt` (con `BtStage.kt`), `DirectProbeRunnerTest.kt` |
| Sesión y notificación | `PlaybackServiceTest.kt` |
| Chromecast y DLNA | `RemoteTest.kt` |
| Lectura, etiquetas y fuentes | carpeta `library/src/test` |
| Tomar el DAC en exclusivo | `UsbDacTest.kt` |
| Motor | `host_tests.cpp`, con el AAudio de mentira de `fake/aaudio/AAudio.h` |

## Compilar

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Versión de la app | `app/build.gradle.kts` | `versionCode =`, `versionName =` | 43, 44 |
| Claves de Tidal al compilar | `app/build.gradle.kts` | `localProps` | 10 |
| Firma fija de los APK (D-350, [guía](../firma-apk.md)) | `app/build.gradle.kts` | `signingConfigs {` | 50 |
| → lee los secretos y comprueba que sea la de siempre | `.github/scripts/preparar-firma.sh` | `#!/usr/bin/env bash` | 1 |
| → comprueba los APK terminados | `.github/scripts/comprobar-firma.sh` | `#!/usr/bin/env bash` | 1 |
| Módulos del proyecto | `settings.gradle.kts` | `include(` | 17 |
| Versiones de las bibliotecas | `gradle/libs.versions.toml` | `[versions]` | 1 |
| Permisos y componentes de Android | `app/src/main/AndroidManifest.xml` | `<application` | 29 |
| Revisión automática y APK en GitHub | `.github/workflows/android.yml` | `Pruebas de la biblioteca` | 85 |
| Revisión de este mapa en GitHub | `.github/workflows/mapa.yml` | `lineas.py --revisar` | 18 |
| Compilar FFmpeg | `engine/ffmpeg/build.sh` | `#!/usr/bin/env bash` | 1 |
| Compilar libsoxr | `engine/soxr/build.sh` | `#!/usr/bin/env bash` | 1 |

FFmpeg y libsoxr se compilan una vez con `engine/ffmpeg/build.sh all` y `engine/soxr/build.sh all`, antes de la primera compilación de la app.

## Laboratorio

El módulo `lab` es otra app, pequeña, para probar el motor y el DAC sin la biblioteca. No forma parte de Nimbeat.

| Contenido | Archivo | Símbolo | Línea |
|---|---|---|---|
| Su pantalla | `lab/MainActivity.kt` | `LabScreen` | 124-404 |
| Salida de Android de prueba | `AndroidOutput.kt` | `AndroidOutput` | 22-227 |
| Informe del dispositivo | `DeviceProbe.kt` | `DeviceProbe` | 17-67 |
