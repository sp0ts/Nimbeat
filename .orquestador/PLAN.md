# Nimbeat · TIDAL y continuidad de Dropbox

## Objetivo y arquitectura
Plan aprobado para claude/festive-bardeen-b65fh0 (dc2ce48). e031886 ya es ancestro. Conservar Kotlin, Compose, Room, el motor y las pantallas de festive. No importar cambios ajenos. Coordinar y revisar con subagentes GPT independientes. Las rutas cortas son nombres de archivo únicos en app y library. Cada tarea admite pruebas en el archivo de prueba indicado. Modificar producción solo si lo exige el criterio.

## Checks
```checks
./gradlew :library:testDebugUnitTest :app:testDebugUnitTest --continue --console=plain
./gradlew :app:assembleRelease :app:lintDebug --console=plain
```
Usar el SDK y NDK del proyecto y comprobar por separado el APK firmado. No registrar valores de credenciales. Una prueba con servidor simulado no acredita acceso real.

## Fase 1 · Acceso a TIDAL
Coordinación GPT

| Tarea | Archivos permitidos | Criterio |
|---|---|---|
| F1-T1 Configuración | app/build.gradle.kts, .github/workflows/android.yml, TidalApi.kt, TidalTest.kt | Detectar por separado los pares de dispositivo y web. Probar sin claves, parciales, un par y ambos. Mantener la compilación opcional y diagnosticar solo disponibilidad. |
| F1-T2 Sesión | NimbeatApp.kt, Tidal.kt, TidalApi.kt, SettingsSources.kt, TidalSettings.kt, AppScreensTest.kt, TidalTest.kt | Conservar componentes y tema. Mostrar diagnóstico sin claves y ofrecer solo métodos completos. Validar retorno PKCE por esquema, dominio, puerto y ruta exactos. Probar código y web, cancelación, renovación, reinicio, pérdida del par de sesión y desconexión. |

En Ajustes → Fuentes y cuentas probar cada variante, conectar con cuenta autorizada, cerrar y reabrir. Comparar capturas.

## Fase 2 · Biblioteca y reproducción
Coordinación GPT

| Tarea | Archivos permitidos | Criterio |
|---|---|---|
| F2-T1 Sincronización | Library.kt, TidalApi.kt, Tidal.kt, TidalTest.kt | Repetir sync de favoritos, álbumes, artistas y playlists. Una canción con copia local y remota se agrupa sin perder las fuentes. Propagar cancelación y aplazar bajas ante 429 o 500. Un fallo parcial no elimina pistas válidas. Una baja confirmada retira solo la copia correspondiente. |
| F2-T2 Audio | TidalApi.kt, Tidal.kt, TidalMedia.kt, library/src/main/java/app/nimbeat/library/CopyRules.kt, TidalTest.kt, AppScreensTest.kt | Usar FULL y el motor existente. Verificar formatos soportados, URL vencida, avance, cola y elección de copia. Mantener diseño y filtros. |

Repetir la sincronización, cortar red y recuperar. Escuchar una pista exclusiva de TIDAL hasta el final y saltar a otra local. Verificar con suscripción activa y comparar pantallas con festive.

## Fase 3 · Dropbox en segundo plano
Coordinación GPT

| Tarea | Archivos permitidos | Criterio |
|---|---|---|
| F3-T1 Escaneo | Library.kt, Scanner.kt, ScanTest.kt, DropboxTest.kt | Reutilizar escáner y progreso, esperar al resultado de cada fuente, distinguir cancelación, error temporal y permanente. Preservar índice ante interrupciones. |
| F3-T2 Ejecución persistente | NimbeatApp.kt, Library.kt, app/src/main/java/app/nimbeat/DropboxScanWork.kt, app/src/test/java/app/nimbeat/DropboxScanWorkTest.kt, app/build.gradle.kts | WorkManager único por fuente con red y dataSync, siguiendo DownloadWork.kt. Esperar a la operación. Cubrir alta, actualización y actualizar todo. Notificación, cancelación, cancelación de trabajos pendientes y activos antes de retirar la fuente y reintentos limitados sin duplicados. |

Comparar el índice final con el de primer plano al bloquear, pulsar Inicio, quitar de recientes, perder red y terminar el proceso. Probar dos fuentes, cancelación y descargas simultáneas. Respetar cuotas y restricciones del sistema.

## Riesgos
API no oficial, configuración del APK sin verificar, límites de Android y detención forzada. La causa exacta del corte de Dropbox requiere reproducirlo. No publicar ni integrar ramas sin autorización.
