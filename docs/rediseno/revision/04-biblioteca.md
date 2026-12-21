# 04 · Biblioteca (pestañas, filtros, carpetas, resumen)

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Library: resumen con chips por fuente, pestañas Albums/Artists/Songs/Playlists/Folders, hoja de filtros y orden, desplazamiento rápido, mosaicos y filas.

**Referencias visuales:** referencias/*-02..06 (library), *-37-filter; laminas/etapa-06 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-157, D-160, D-183, D-184, D-185, D-209 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-11 a I-20, I-25, I-36 a I-38 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (251 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/LibraryScreen.kt` | 26-32 | (nivel de archivo) |
| `ui/LibraryScreen.kt` | 73-74 | (nivel de archivo) |
| `ui/LibraryScreen.kt` | 99-116 | (nivel de archivo) |
| `ui/LibraryScreen.kt` | 176-176 | Tab |
| `ui/LibraryScreen.kt` | 216-223 | LibraryHome |
| `ui/LibraryScreen.kt` | 263-266 | LibraryHome |
| `ui/LibraryScreen.kt` | 278-283 | LibraryHome |
| `ui/LibraryScreen.kt` | 317-330 | LibraryHome |
| `ui/LibraryScreen.kt` | 374-376 | LibraryHome |
| `ui/LibraryScreen.kt` | 387-433 | LibraryHome |
| `ui/LibraryScreen.kt` | 443-444 | LibraryHome |
| `ui/LibraryScreen.kt` | 474-483 | LibraryHome |
| `ui/LibraryScreen.kt` | 581-628 | LibrarySummary, LibraryFilterSheet |
| `ui/LibraryScreen.kt` | 685-686 | rememberOnline |
| `ui/LibraryScreen.kt` | 704-732 | AlbumTile, ArtistRowView |
| `ui/LibraryScreen.kt` | 751-762 | SongLine |
| `ui/LibraryScreen.kt` | 778-778 | SongLineView |
| `ui/LibraryScreen.kt` | 787-810 | SongLineView |
| `ui/LibraryTiles.kt` | 51-63 | LibraryTiles |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/LibraryScreen.kt app/src/main/java/app/nimbeat/ui/LibraryTiles.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.FastScrollerTest`
- `app.nimbeat.ui.PinnedHeaderTest`
- `app.nimbeat.ui.AppScreensTest.appPagesRender`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Cambiar de pestaña o de filtro de fuente no reinicia el scroll ni lanza `IndexOutOfBounds` en listas vacías.
- `LibrarySummary` y la hoja de filtros reflejan los filtros activos; 'disponibles sin conexión' funciona.
- Desplazamiento rápido (FastScroller): burbuja con la letra correcta, sin saltos.
- Celdas de álbum: sellos Hi-Res/DSD/CD y 'N copias' correctos.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
