# 12 · Ajustes: Library, Playback, Appearance, Engine, Diagnostics, About y Salida directa

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Páginas de ajustes: Library, Playback, Engine, Appearance & language, Diagnostics, About (licencias) y prueba de salida directa.

**Referencias visuales:** referencias/*-13..20 (set-*); laminas/etapa-09, etapa-12 (44, 45, 46, 51) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-171, D-172, D-200, D-203, D-204, D-205, D-240 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-69 a I-77 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (357 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/SettingsPages.kt` | 56-177 | LibrarySettingsPage, ArtistImageOptions, ArtistImageSheet |
| `ui/SettingsPages.kt` | 216-321 | PlaybackPage, EnginePage |
| `ui/SettingsPages.kt` | 360-379 | AppearancePage |
| `ui/SettingsPages.kt` | 412-454 | DiagnosticsPage |
| `ui/SettingsPages.kt` | 469-496 | AboutPage |
| `ui/SettingsDirectProbe.kt` | 7-7 | (nivel de archivo) |
| `ui/SettingsDirectProbe.kt` | 15-15 | (nivel de archivo) |
| `ui/SettingsDirectProbe.kt` | 23-36 | DpSection |
| `ui/SettingsDirectProbe.kt` | 44-58 | DirectProbePage |
| `ui/SettingsDirectProbe.kt` | 66-66 | DirectProbePage |
| `ui/SettingsDirectProbe.kt` | 89-94 | DirectProbePage |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/SettingsPages.kt app/src/main/java/app/nimbeat/ui/SettingsDirectProbe.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.appPagesRender`
- `app.nimbeat.ui.AppScreensTest.directProbePage`
- `app.nimbeat.player.DirectProbeRunnerTest`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Appearance: tema Sistema/Claro/Oscuro, 'Colour from the cover', color de reposo (6 paletas) e idioma aplican al instante.
- Diagnostics: 'Copiar informe' y 'Compartir' funcionan.
- Cada ajuste guarda su valor y lo conserva al reiniciar.
- About: 'Run setup again' abre el asistente; licencias abren su texto.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
