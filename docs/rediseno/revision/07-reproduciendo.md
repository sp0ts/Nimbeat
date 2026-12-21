# 07 · Reproduciendo (portada, franja de señal, acciones, barra de posición)

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Now Playing: cabecera con chip de salida, portada deslizable, título, franja de calidad, fila de tres píldoras (Lyrics/Up next/Sound), transporte, barra de posición (Canvas) y volumen.

**Referencias visuales:** referencias/*-31-playing; laminas/etapa-07 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-161, D-186 a D-192, D-189 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-42 a I-51 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (170 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/PlayingScreen.kt` | 7-22 | (nivel de archivo) |
| `ui/PlayingScreen.kt` | 68-73 | (nivel de archivo) |
| `ui/PlayingScreen.kt` | 85-89 | (nivel de archivo) |
| `ui/PlayingScreen.kt` | 116-117 | PlayingScreen |
| `ui/PlayingScreen.kt` | 223-232 | TopLine |
| `ui/PlayingScreen.kt` | 240-266 | TopLine |
| `ui/PlayingScreen.kt` | 296-296 | SwipeCover |
| `ui/PlayingScreen.kt` | 312-312 | SwipeCover |
| `ui/PlayingScreen.kt` | 368-370 | TrackInfo |
| `ui/PlayingScreen.kt` | 407-422 | SignalStrip |
| `ui/PlayingScreen.kt` | 431-436 | ActionRow |
| `ui/PlayingScreen.kt` | 487-491 | Transport |
| `ui/PlayingScreen.kt` | 510-514 | QueuePanel |
| `ui/PlayingScreen.kt` | 524-540 | QueuePanel |
| `ui/PlayingScreen.kt` | 782-831 | SeekBar |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/PlayingScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.playerScreen`
- `app.nimbeat.ui.AppScreensTest.seekAccessibilityAndDpad`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Barra de posición (Canvas): arrastre, teclado/D-pad y TalkBack (`progressBarRangeInfo` + `setProgress`).
- Deslizar la portada cambia de pista sin saltarse ninguna ni dejar la portada a medias.
- Nada sonando: `NothingPlaying`/`StartTile` no fallan sin pista.
- Me gusta, aleatorio y repetir conservan estado al rotar.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
