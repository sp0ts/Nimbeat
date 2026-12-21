# 13 · Ecualizador y AutoEQ

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Ecualizador gráfico y paramétrico (curva, bandas, editor), ReplayGain y búsqueda de perfiles AutoEQ.

**Referencias visuales:** referencias/*-22-eq; laminas/etapa-09 (app-14b..d), etapa-12 (50) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-222 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-64 a I-67 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (44 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/EqualizerScreen.kt` | 167-177 | FreqAxis, EqSection |
| `ui/EqualizerScreen.kt` | 200-207 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 222-222 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 237-237 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 246-246 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 266-271 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 283-289 | EqualizerPage |
| `ui/EqualizerScreen.kt` | 372-380 | AutoEqPage |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/EqualizerScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.appPagesRender`
- `app.nimbeat.player.EqTest`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Mover una banda cambia la curva y el sonido; guardar/restaurar perfiles.
- AutoEQ: búsqueda, resultados, estado de carga/error y aplicar.
- Frecuencias y ganancias fuera de rango se acotan sin crash.
- El eje de frecuencias (FreqAxis) no se corta en pantallas angostas.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
