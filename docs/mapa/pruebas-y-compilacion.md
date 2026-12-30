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
| Pantallas completas | `AppScreensTest.kt`, `HomeTest.kt`, `ToolsPagesTest.kt`, `SourcesTest.kt`, `TabletTest.kt`, `NavigationTest.kt` |
| Capturas en claro, oscuro y tableta | `FidelityShotsTest.kt`, con los datos de `FidelityFixture.kt` |
| Reproductor y ecualizador | `PlayerStartTest.kt`, `SoundGateTest.kt`, `EqTest.kt`, `BtPlanTest.kt`, `DirectProbeRunnerTest.kt` |
| Chromecast y DLNA | `RemoteTest.kt` |
| Lectura, etiquetas y fuentes | carpeta `library/src/test` |
| Motor | `host_tests.cpp` |

## Compilar

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Versión de la app | `app/build.gradle.kts` | `versionCode =`, `versionName =` | 38, 39 |
| Claves de Tidal al compilar | `app/build.gradle.kts` | `localProps` | 10 |
| Módulos del proyecto | `settings.gradle.kts` | `include(` | 17 |
| Versiones de las bibliotecas | `gradle/libs.versions.toml` | `[versions]` | 1 |
| Permisos y componentes de Android | `app/src/main/AndroidManifest.xml` | `<application` | 29 |
| Revisión automática y APK en GitHub | `.github/workflows/android.yml` | `Pruebas de la biblioteca` | 79 |
| Revisión de este mapa en GitHub | `.github/workflows/mapa.yml` | `lineas.py --revisar` | 18 |
| Compilar FFmpeg | `engine/ffmpeg/build.sh` | `#!/usr/bin/env bash` | 1 |
| Compilar libsoxr | `engine/soxr/build.sh` | `#!/usr/bin/env bash` | 1 |

FFmpeg y libsoxr se compilan una vez con `engine/ffmpeg/build.sh all` y `engine/soxr/build.sh all`, antes de la primera compilación de la app.

## Laboratorio

El módulo `lab` es otra app, pequeña, para probar el motor y el DAC sin la biblioteca. No forma parte de Nimbeat.

| Contenido | Archivo | Símbolo | Línea |
|---|---|---|---|
| Su pantalla | `lab/MainActivity.kt` | `LabScreen` | 124-403 |
| Salida de Android de prueba | `AndroidOutput.kt` | `AndroidOutput` | 22-227 |
| Informe del dispositivo | `DeviceProbe.kt` | `DeviceProbe` | 17-67 |
