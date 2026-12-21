# 09 · Letras

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Panel de letras (sincronizadas y planas), barra superior, búsqueda/edición/sincronización de letras y ajustes de letras.

**Referencias visuales:** referencias/*-32-playing-lyrics, *-17-set-lyrics; laminas/etapa-07, etapa-09 (app-53, app-54) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-161, D-202, D-225 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-52 a I-54 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (20 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/LyricsScreens.kt` | 263-263 | LazyListState.centerOn |
| `ui/LyricsScreens.kt` | 575-593 | LyricsSettingsPage |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/LyricsScreens.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.lyricsScreens`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Desplazamiento al renglón actual (`centerOn`) a 300 ms y sin saltos al cambiar de pista.
- Sin letra / cargando / error: cada estado se ve y permite reintentar.
- Ajustes de letras: cada fila abre su opción y guarda.
- Letras con 'reducir movimiento' activo: sin animación.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
