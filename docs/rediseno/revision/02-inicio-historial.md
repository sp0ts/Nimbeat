# 02 · Inicio y historial de escucha

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Home: saludo, línea de estado, nube de fuentes (SourceCloudCard), estantes (Keep listening / Recently added) y pantalla Listening history.

**Referencias visuales:** referencias/*-01-home; laminas/etapa-05 (Home), laminas/etapa-09 (app-historial-*) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-157, D-159, D-174, D-182, D-195, D-198, D-201 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-06 a I-10 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (306 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/HomeScreen.kt` | 44-44 | (nivel de archivo) |
| `ui/HomeScreen.kt` | 51-63 | (nivel de archivo) |
| `ui/HomeScreen.kt` | 80-84 | HomeScreen |
| `ui/HomeScreen.kt` | 99-119 | HomeScreen |
| `ui/HomeScreen.kt` | 133-140 | HomeScreen |
| `ui/HomeScreen.kt` | 149-163 | HomeScreen, StatusLine |
| `ui/HomeScreen.kt` | 173-180 | StatusLine |
| `ui/HomeScreen.kt` | 189-276 | SourceCloudCard, SourceCloud |
| `ui/HomeScreen.kt` | 291-297 | AlbumShelf |
| `ui/HistoryScreen.kt` | 1-140 | archivo nuevo (leer completo) |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/HomeScreen.kt app/src/main/java/app/nimbeat/ui/HistoryScreen.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.appPagesRender`
- `app.nimbeat.ui.AppScreensTest.listeningHistoryStatesAndGroups`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Home vacío (sin fuentes) y con datos: ninguno lanza excepción ni deja la lista en blanco.
- La nube de fuentes suma bien: totales por fuente, 'más de una fuente' y 'la mejor copia suena primero'.
- Historial: grupos por día, copias desaparecidas atenuadas (LEFT JOIN, D-198), paginado de 100 en 100, estado apagado/vacío.
- Cada 'See all' abre su vista y vuelve sin perder el scroll.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
