# 06 · Playlists, importar y reglas de copia en playlist

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Pestaña Playlists (mosaicos, Liked songs en 2×2), página de playlist (cobertura, filas, CopyPill), edición, añadir, importar (M3U/enlace/Dropbox) y actualización.

**Referencias visuales:** referencias/*-05-library-playlists; laminas/etapa-06 y etapa-12 (04d, 04e, 04h, 68, 69) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-160, D-185, D-246 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-29 a I-35 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (53 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/PlaylistScreens.kt` | 165-175 | groupArts, M3uSection |
| `ui/PlaylistScreens.kt` | 206-216 | LazyGridScope.playlistsTab |
| `ui/PlaylistScreens.kt` | 228-251 | LikedCard, PlaylistTile |
| `ui/PlaylistScreens.kt` | 678-678 | CopyPill |
| `ui/PlaylistScreens.kt` | 1120-1125 | ImportPage |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/PlaylistScreens.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.appPagesRender`
- `app.nimbeat.ui.AppScreensTest.copyRulesScreens`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Liked songs: mosaico 2×2 con portadas, o degradado con corazón si no hay portadas.
- Playlist parcial muestra 'N de M en tu biblioteca' y 'Ver las que faltan'.
- Importar: errores de enlace/archivo se muestran sin cerrar la pantalla; Dropbox busca y lista.
- Mover arriba/abajo (alternativa accesible al arrastre) sigue funcionando.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
