# 16 · Asistente de primer inicio

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Bienvenida (logo, idioma), Perfil, Fuentes, Sonido, Aspecto y Resumen; guardado por paso, Saltar y 'Run setup again'.

**Referencias visuales:** referencias/*-w0..w5; laminas/etapa-11 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-154, D-215 a D-219, D-221 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** D-154 (asistente), I-77 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (224 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/Setup.kt` | 32-32 | (nivel de archivo) |
| `ui/Setup.kt` | 71-85 | SetupWizard |
| `ui/Setup.kt` | 104-104 | SetupWizard |
| `ui/Setup.kt` | 117-173 | ColumnScope.Welcome, WelcomeLogo, SetupLanguageChip |
| `ui/Setup.kt` | 192-205 | ProfileStep |
| `ui/Setup.kt` | 224-244 | SourcesStep |
| `ui/Setup.kt` | 251-297 | SoundStep |
| `ui/Setup.kt` | 306-337 | LookStep |
| `ui/Setup.kt` | 345-346 | Summary |
| `ui/Setup.kt` | 353-386 | Summary, SummaryRow |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/Setup.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.setupWizard`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- El avance se guarda por paso y se reanuda; Saltar y Atrás no pierden lo elegido.
- Perfil Audiophile/Essential aplica los valores por defecto correctos (ReplayGain, USB, volumen, DSD).
- Sin música: 'Continue without music'; con fuentes agregadas vuelve 'Continue'.
- El resumen refleja lo elegido; cada 'Change' vuelve a su paso.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
