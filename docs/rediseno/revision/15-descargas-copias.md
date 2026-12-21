# 15 · Descargas y reglas de copia

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Calidad de descarga (Máxima/Intermedia/Bajo espacio), diálogos de copia que suena y de elegir copia.

**Referencias visuales:** laminas/etapa-12 (70, 71, 72, 73, 68) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-241 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** ver docs/rediseno/fidelidad/inventario-F13.md (descargas y copias) (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (7 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/DownloadUi.kt` | 32-34 | (nivel de archivo) |
| `ui/DownloadUi.kt` | 56-57 | QualityRow |
| `ui/CopyRules.kt` | 121-121 | CopyModeDialog |
| `ui/CopyRules.kt` | 205-205 | CopyChooserDialog |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/DownloadUi.kt app/src/main/java/app/nimbeat/ui/CopyRules.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.downloadQualityScreens`
- `app.nimbeat.ui.AppScreensTest.copyRulesScreens`
- `app.nimbeat.ui.AppScreensTest.songInfoAndSingleDownload`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- `QualityRow` anuncia rol de botón de opción y el elemento seleccionado.
- Elegir calidad y descargar encola de verdad; 'Pasar todo a Bajo espacio' pide confirmación.
- Las reglas de copia (Según ajustes / Lo que tengo en el teléfono / Máxima calidad / Una fuente primero) se guardan y se aplican.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
