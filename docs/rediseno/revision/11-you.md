# 11 · You (perfil, fuentes, accesos y buscador de ajustes)

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Pestaña You: línea de perfil, tarjeta de Sources, Downloaded music, Listening history, buscador de ajustes (settingsIndex), grupos de ajustes y página Advanced.

**Referencias visuales:** referencias/*-11-you, *-39-profile, *-19-set-advanced; laminas/etapa-09 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-163, D-194, D-196, D-197, D-209 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-68, I-76, I-77 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (157 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/SettingsScreen.kt` | 72-74 | (nivel de archivo) |
| `ui/SettingsScreen.kt` | 82-86 | SettingsHost |
| `ui/SettingsScreen.kt` | 101-103 | SettingsHost |
| `ui/SettingsScreen.kt` | 116-116 | SettingsHost |
| `ui/SettingsScreen.kt` | 125-165 | settingsIndex |
| `ui/SettingsScreen.kt` | 177-274 | SettingsMain, AdvancedPage |
| `ui/SettingsScreen.kt` | 386-391 | ProfileLine |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/SettingsScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.appPagesRender`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- El buscador de ajustes encuentra cada ajuste (incluye términos como DSD, cache, clock) y abre su página.
- Cada fila de grupo abre su página y 'Atrás' vuelve a You.
- 'Change' del perfil (Audiophile/Essential) cambia los valores por defecto sin perder ajustes personalizados.
- Resumen de cada grupo (subtítulos) muestra el valor real, no texto fijo.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
