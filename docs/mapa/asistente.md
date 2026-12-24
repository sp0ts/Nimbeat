# Asistente de primer inicio

**Qué hace:** bienvenida, perfil, fuentes, sonido, apariencia y resumen (D-154, D-276). Cada elección se guarda al momento. Se puede saltar, retomar y repetir desde Tú › Acerca de.
**Se llega desde:** `RootScreen`, la primera vez sin fuentes, y con `UiSettings.openSetup`. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Si quieres cambiar…

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Cuándo se abre solo | `RootScreen.kt` | `RootScreen` › `if (ui.setupDone \|\| ui.setupOpen` | 366 |
| Orden de los pasos y qué dibuja cada uno | `Setup.kt` | `SetupWizard` | 128-186 |
| Cantidad y nombre de los pasos | `Setup.kt` | `STEPS`, `SUMMARY`, `stepName` | 119, 120, 219 |
| Barra de progreso, volver y «Saltar» | `Setup.kt` | `StepBar` | 259-280 |
| Botón de abajo de cada paso | `Setup.kt` | `StepButton` | 283-295 |
| Bienvenida | `Setup.kt` | `Welcome` | 348-362 |
| «Hola de nuevo» (se cerró a mitad) | `Setup.kt` | `Resume` | 366-387 |
| Hoja que confirma saltarlo | `Setup.kt` | `SkipSheet` | 391-403 |
| Paso de perfil | `Setup.kt` | `ProfileStep`, `ProfileChoice` | 408-424, 428-452 |
| Qué perfil se sugiere (según haya DAC) | `Setup.kt` | `suggestedProfile` | 203 |
| Qué ajustes cambia cada perfil | `Setup.kt` | `chooseProfile` | 210-213 |
| Paso de fuentes | `Setup.kt` | `SourcesStep` | 483-551 |
| Fila de una fuente ya conectada | `Setup.kt` | `ConnectedRow` | 574-596 |
| Nube del asistente | `Setup.kt` | `CloudCard`, `SetupCloud` | 607-631, 635-644 |
| Hoja «Conectar Dropbox» | `Setup.kt` | `DropboxSheet` | 648-654 |
| Paso de sonido | `Setup.kt` | `SoundStep`, `OutputCard` | 705-720, 724-751 |
| Opciones del DAC (modo, volumen, DSD) | `Setup.kt` | `DacOptions` | 778-812 |
| Resumen de la ruta en seis puntos | `Setup.kt` | `setupPath`, `PathLine` | 680-702, 761-774 |
| Texto «Lo técnico corre por nuestra cuenta» | `Setup.kt` | `handledText` | 815-827 |
| Paso de apariencia | `Setup.kt` | `LookStep` | 834-858 |
| Resumen final | `Setup.kt` | `Summary`, `SummaryRow` | 863-888, 891-902 |
| Logo | `Setup.kt` | `NimbeatLogo`, `Mark` | 908-920, 324-345 |
| Tarjeta de Inicio para seguir después | `Setup.kt` | `FinishSetupCard` | 924-937 |
| Avance guardado, saltar, terminar y repetir | `UiSettings.kt` | `openSetup`, `changeSetupStep`, `pauseSetup`, `finishSetup` | 100-106, 119-122, 125-130, 132-140 |

## Antes de tocar

- Las hojas para conectar servidores y carpetas de red son las mismas de Fuentes: ver [fuentes](fuentes-pantallas.md).
- El perfil solo cambia valores de partida (ReplayGain y si Avanzado sale plegado); nunca quita opciones.
- No se afirma que la ruta es bit-perfect antes de reproducir (D-167).
- El fondo usa el color de reposo elegido, no la portada (`setupMesh`).
- **Cómo comprobarlo:** `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`.
