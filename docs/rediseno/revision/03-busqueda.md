# 03 · Búsqueda

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Search: campo, chips de fuente (alcance), recientes, resultado principal (TopResultCard), secciones con 'See all' y conservación de la consulta al volver.

**Referencias visuales:** referencias/*-09-search, *-10-search-results; laminas/etapa-08 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-162, D-193, D-201 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-39 a I-41 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (113 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/HomeScreen.kt` | 325-330 | SearchScreen |
| `ui/HomeScreen.kt` | 347-348 | SearchScreen |
| `ui/HomeScreen.kt` | 356-386 | SearchScreen |
| `ui/HomeScreen.kt` | 407-424 | SearchScreen |
| `ui/HomeScreen.kt` | 444-478 | bestMatch, searchKinds, searchSongRow, SearchAlbumResult |
| `ui/HomeScreen.kt` | 489-509 | TopResultCard |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/HomeScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.searchKeepsItsQueryAfterBack`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- La consulta y el alcance sobreviven a Atrás y a rotar la pantalla.
- `bestMatch` (HomeScreen.kt ~437): prioriza artista, álbum y canción que empiezan con la consulta, luego artista que la contiene, y si nada coincide cae al primer álbum/canción/artista; comprobar que no falla con consulta vacía ni con acentos (usa `Names.key`).
- Chips de fuente filtran de verdad y muestran el color de su fuente.
- Teclado: foco inicial en el campo, botón de limpiar ≥ 44 dp.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
