# Asistente de primer inicio

**Qué hace:** bienvenida, perfil, fuentes, sonido, apariencia, permisos y resumen (D-154, D-276, D-345). Cada elección se guarda al momento. Se puede saltar, retomar y repetir desde Tú › Acerca de.
**Se llega desde:** `RootScreen`, la primera vez sin fuentes, y con `UiSettings.openSetup`. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Si quieres cambiar…

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Cuándo se abre solo | `RootScreen.kt` | `RootScreen` › `if (ui.setupDone \|\| ui.setupOpen` | 367 |
| Orden de los pasos y qué dibuja cada uno | `Setup.kt` | `SetupWizard` | 128-187 |
| Cantidad y nombre de los pasos | `Setup.kt` | `STEPS`, `SUMMARY`, `stepName` | 119, 120, 220 |
| Barra de progreso, volver y «Saltar» | `Setup.kt` | `StepBar` | 260-281 |
| Botón de abajo de cada paso | `Setup.kt` | `StepButton` | 284-296 |
| Bienvenida | `Setup.kt` | `Welcome` | 349-363 |
| «Hola de nuevo» (se cerró a mitad) | `Setup.kt` | `Resume` | 367-388 |
| Hoja que confirma saltarlo | `Setup.kt` | `SkipSheet` | 392-404 |
| Paso de perfil | `Setup.kt` | `ProfileStep`, `ProfileChoice` | 409-425, 429-453 |
| Qué perfil se sugiere (según haya DAC) | `Setup.kt` | `suggestedProfile` | 204 |
| Qué ajustes cambia cada perfil | `Setup.kt` | `chooseProfile` | 211-214 |
| Paso de fuentes | `Setup.kt` | `SourcesStep` | 484-552 |
| Fila de una fuente ya conectada | `Setup.kt` | `ConnectedRow` | 575-597 |
| Nube del asistente | `Setup.kt` | `CloudCard`, `SetupCloud` | 608-632, 636-645 |
| Hoja «Conectar Dropbox» | `Setup.kt` | `DropboxSheet` | 649-655 |
| Paso de sonido | `Setup.kt` | `SoundStep`, `OutputCard` | 706-721, 725-752 |
| Opciones del DAC (modo, volumen, DSD) | `Setup.kt` | `DacOptions` | 779-813 |
| Resumen de la ruta en seis puntos | `Setup.kt` | `setupPath`, `PathLine` | 681-703, 762-775 |
| Texto «Lo técnico corre por nuestra cuenta» | `Setup.kt` | `handledText` | 816-828 |
| Paso de apariencia | `Setup.kt` | `LookStep` | 835-859 |
| Paso de permisos | `Setup.kt` | `PermissionsStep` | 864-869 |
| → la lista, que es la misma de Tú › Permisos | `Permissions.kt` | `PermissionList` | 187-231 |
| Resumen final | `Setup.kt` | `Summary`, `SummaryRow` | 874-899, 902-913 |
| Logo | `Setup.kt` | `NimbeatLogo`, `Mark` | 919-931, 325-346 |
| Tarjeta de Inicio para seguir después | `Setup.kt` | `FinishSetupCard` | 935-948 |
| Avance guardado, saltar, terminar y repetir | `UiSettings.kt` | `openSetup`, `changeSetupStep`, `pauseSetup`, `finishSetup` | 100-106, 119-122, 125-130, 132-140 |

## Antes de tocar

- Las hojas para conectar servidores y carpetas de red son las mismas de Fuentes: ver [fuentes](fuentes-pantallas.md).
- El perfil solo cambia valores de partida (ReplayGain y si Avanzado sale plegado); nunca quita opciones.
- No se afirma que la ruta es bit-perfect antes de reproducir (D-167).
- El fondo usa el color de reposo elegido, no la portada (`setupMesh`).
- **Cómo comprobarlo:** `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`.
