# 05 · Álbum, artista y copias

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Página de álbum (línea 'Plays from', copias, información), página de artista (cabecera, álbumes) y hoja de copias.

**Referencias visuales:** referencias/*-07-album, *-08-artist, *-40-copies; laminas/etapa-06 (Library) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-160, D-183, D-185 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-21 a I-28 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (121 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/LibraryScreen.kt` | 852-869 | AlbumPage |
| `ui/LibraryScreen.kt` | 877-913 | AlbumPage |
| `ui/LibraryScreen.kt` | 922-956 | AlbumPage, AlbumCopiesSheet |
| `ui/LibraryScreen.kt` | 999-1009 | ArtistPage |
| `ui/LibraryScreen.kt` | 1027-1028 | ArtistHeader |
| `ui/LibraryScreen.kt` | 1042-1059 | ArtistHeader |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/LibraryScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.PlaysFromTest`
- `app.nimbeat.ui.QualityBadgesTest`
- `app.nimbeat.ui.ArtistArtTest`
- `app.nimbeat.ui.AppScreensTest.appPagesRender`
- `app.nimbeat.ui.AppScreensTest.songInfoAndSingleDownload`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Número de pista en columna fija, sin pegarse al título.
- 'Plays from' dice la fuente que realmente suena y cambia con la hoja de copias.
- Artista sin foto: cae al placeholder sin parpadear ni fallar.
- Menú ⋮ de cada canción: Información, Me gusta, Descargar siguen abriendo.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
