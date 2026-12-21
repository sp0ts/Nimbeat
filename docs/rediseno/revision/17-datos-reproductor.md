# 17 · Capa de datos y reproductor (sin interfaz directa)

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Soporte de las pantallas: color estable por fuente, migración Room 13→14, consulta de historial, copias y partes del reproductor tocadas por el rediseño.

**Referencias visuales:** (sin imagen) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-175, D-198, D-220 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** (datos de I-11 a I-35) (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (161 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `player/Player.kt` | 53-53 | (nivel de archivo) |
| `player/Player.kt` | 672-710 | Player |
| `player/Player.kt` | 979-979 | Player |
| `player/Player.kt` | 2712-2717 | Player |
| `library/library/Library.kt` | 49-49 | (nivel de archivo) |
| `library/library/Library.kt` | 82-83 | CopyDetails |
| `library/library/Library.kt` | 102-103 | CopyInfo |
| `library/library/Library.kt` | 152-160 | Library |
| `library/library/Library.kt` | 177-182 | Library |
| `library/library/Library.kt` | 543-543 | Library |
| `library/library/Library.kt` | 686-687 | Library |
| `library/library/Library.kt` | 711-712 | Library |
| `library/library/Library.kt` | 773-773 | Library |
| `library/library/Library.kt` | 805-805 | Library |
| `library/library/SourceColors.kt` | 1-58 | archivo nuevo (leer completo) |
| `library/library/db/Entities.kt` | 28-29 | SourceEntity |
| `library/library/db/LibraryDao.kt` | 81-82 | SourceRow |
| `library/library/db/LibraryDao.kt` | 101-106 | PlaylistItemRow, HistoryPlay |
| `library/library/db/LibraryDao.kt` | 119-120 | HistoryPlay |
| `library/library/db/LibraryDao.kt` | 247-249 | HistoryPlay |
| `library/library/db/LibraryDao.kt` | 262-262 | HistoryPlay |
| `library/library/db/LibraryDao.kt` | 301-310 | HistoryPlay |
| `library/library/db/LibraryDatabase.kt` | 13-13 | (nivel de archivo) |
| `library/library/db/LibraryDatabase.kt` | 20-21 | (nivel de archivo) |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/player/Player.kt library/src/main/java/app/nimbeat/library/Library.kt library/src/main/java/app/nimbeat/library/SourceColors.kt library/src/main/java/app/nimbeat/library/db/Entities.kt library/src/main/java/app/nimbeat/library/db/LibraryDao.kt library/src/main/java/app/nimbeat/library/db/LibraryDatabase.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `:library:testDebugUnitTest (todas)`
- `app.nimbeat.player.*`
- `app.nimbeat.playback.AutoBrowserTest`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Migración Room 13→14 (`colorIndex`) abre bases existentes sin perder datos.
- `SourceColors.ensure`: un color por fuente, estable y sin repetir mientras queden colores libres.
- `historyPage`: LEFT JOIN, sin duplicados, paginado.
- `Player.showPlayingForTest` y `cancelBackgroundWorkForTest` son ganchos `internal` solo para pruebas: no deben llamarse desde código de producción.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
