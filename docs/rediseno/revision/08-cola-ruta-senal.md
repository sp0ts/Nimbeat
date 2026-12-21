# 08 · Cola (Up next) y ruta de señal

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Panel Up next (PLAYING / ADDED BY YOU / COMING UP FROM…), página Signal path (6 pasos con nombres claros, 'Make it bit-perfect') y tarjetas de la ruta.

**Referencias visuales:** referencias/*-33-playing-queue, *-35-path; laminas/etapa-07 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-158, D-188, D-191, D-236 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-55 a I-57 y cola (I-42 a I-48) (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (141 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/PlayingScreen.kt` | 549-599 | QueueHeading, QueueLine |
| `ui/PlayingScreen.kt` | 612-666 | SignalPathPage |
| `ui/PlayingScreen.kt` | 673-706 | SignalPathPage, documentTitle, stageExplanation, processingMain |
| `ui/PlayingScreen.kt` | 895-895 | stepName |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/PlayingScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.SignalPathTextTest`
- `app.nimbeat.ui.AppScreensTest.playerScreen`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Los 6 pasos (Source, File, Decoding, Processing, Volume, Output) coinciden con lo que hace el motor; 'Nothing changed' solo si es verdad.
- Cola: agarradera 44×44 dp con `contentDescription`; quitar un elemento no desplaza el que suena.
- Calidad por fila en el menú ⋮; mover arriba/abajo disponible.
- Textos largos (rutas, nombres de dispositivos) no se cortan ni desbordan.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
