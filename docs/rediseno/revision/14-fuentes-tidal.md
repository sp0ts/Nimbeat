# 14 · Fuentes, servidores, carpetas de red y Tidal

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Sources (nube de fuentes), página de cada fuente, Storage, hoja 'Add a source', conectar servidor (Navidrome/Jellyfin/Plex), carpeta de red (SMB/SFTP/FTP/WebDAV) e inicio de sesión de Tidal.

**Referencias visuales:** referencias/*-12-you-sources, *-23-srcpage, *-38-addsrc, *-16-set-storage; laminas/etapa-10, etapa-12 (41, 42, 52) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-163, D-175, D-206 a D-213, D-243 a D-245, D-247 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-69, I-36 a I-38 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (459 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/SettingsSources.kt` | 15-18 | (nivel de archivo) |
| `ui/SettingsSources.kt` | 67-87 | SubPage |
| `ui/SettingsSources.kt` | 94-102 | SubPage, SourcesPage |
| `ui/SettingsSources.kt` | 112-135 | SourcesPage |
| `ui/SettingsSources.kt` | 155-242 | SourcesPage, sourceState, SourceListRow, tidalAvailable |
| `ui/SettingsSources.kt` | 285-285 | SourceHeading |
| `ui/SettingsSources.kt` | 304-306 | ScanLines |
| `ui/SettingsSources.kt` | 317-380 | SourcePage |
| `ui/SettingsSources.kt` | 387-425 | SourcePage |
| `ui/SettingsSources.kt` | 489-546 | StoragePage |
| `ui/SettingsServers.kt` | 79-89 | serverHelp, SvcSection |
| `ui/SettingsServers.kt` | 115-115 | ConnectServerPage |
| `ui/SettingsServers.kt` | 127-127 | ConnectServerPage |
| `ui/SettingsServers.kt` | 186-186 | PlexLogin |
| `ui/SettingsServers.kt` | 214-214 | PlexLogin |
| `ui/SettingsServers.kt` | 290-290 | AddNetworkPage |
| `ui/SettingsServers.kt` | 297-297 | AddNetworkPage |
| `ui/SettingsServers.kt` | 319-319 | AddNetworkPage |
| `ui/TidalSettings.kt` | 56-67 | TidalCodeSection |
| `ui/TidalSettings.kt` | 78-81 | TidalSettingsPage |
| `ui/TidalSettings.kt` | 88-196 | TidalSettingsPage |
| `ui/TidalSettings.kt` | 244-244 | TidalLoginPage |
| `ui/TidalSettings.kt` | 252-254 | TidalLoginPage |
| `ui/TidalSettings.kt` | 336-336 | DeviceCodeLogin |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/SettingsSources.kt app/src/main/java/app/nimbeat/ui/SettingsServers.kt app/src/main/java/app/nimbeat/ui/TidalSettings.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.tidalScreens`
- `app.nimbeat.ui.AppScreensTest.serverAndNetworkPages`
- `app.nimbeat.ui.AppScreensTest.appPagesRender`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- `sourceState` muestra el estado real (sincronizado, error, reconectar) y no un texto fijo.
- Cada fuente conserva su color (una por fuente); Tidal aparece cuando hay claves y sesión.
- Conectar servidor / carpeta de red: formularios validan, 'Probar' informa el error real.
- Inicio de sesión de Tidal por web y por código: ambos caminos llegan a 'Cuenta conectada'.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
