# 01 · Navegación: barra inferior, riel de tablet y minirreproductor

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Contenedor de la app: 4 destinos (Home, Library, Search, You), riel lateral en tablet, minirreproductor con chip de salida, enlace entrante (IncomingLink) y capa de Reproduciendo.

**Referencias visuales:** referencias/*-01-home (barra y mini); laminas/etapa-04, etapa-13/final-tablet.jpg (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-153, D-181, D-182 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-01 a I-05 (navegación, MiniPlayer, tableta) (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (124 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/RootScreen.kt` | 53-56 | (nivel de archivo) |
| `ui/RootScreen.kt` | 70-74 | IncomingLink, RootModal |
| `ui/RootScreen.kt` | 269-274 | RootScreen |
| `ui/RootScreen.kt` | 285-296 | RootScreen |
| `ui/RootScreen.kt` | 313-313 | RootScreen |
| `ui/RootScreen.kt` | 332-362 | RootScreen |
| `ui/RootScreen.kt` | 382-398 | SideRail, BottomBar |
| `ui/RootScreen.kt` | 424-471 | MiniPlayer |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/RootScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.NavigationTest`
- `app.nimbeat.ui.AppScreensTest.tabletLayout`
- `app.nimbeat.ui.AppScreensTest.playerListensForDisconnects`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Cambio de pestaña conserva el estado de cada una; el botón Atrás vuelve a la pestaña anterior y nunca cierra la app por error.
- Minirreproductor sin nada sonando: botón de aleatorio reproduce toda la biblioteca (D-182); con pista: abre Reproduciendo.
- Tablet (≥ 900 dp): riel en lugar de barra; sin solapes con el minirreproductor.
- `IncomingLink` (compartir desde Spotify/Apple/Tidal) sigue importando la playlist.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
