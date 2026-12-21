# 00 · Base: tema, tokens, iconos y componentes compartidos

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Todo lo que usan las demás pantallas: colores, malla de fondo, vidrio con desenfoque, tipografía, iconos y componentes F3. Revisar primero: un error aquí se repite en todas las pantallas.

**Referencias visuales:** referencias/ (todas, solo como comparación visual de color y forma); laminas/etapa-01 a etapa-03 (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-150, D-151, D-156, D-165, D-175, D-176, D-178, D-179, D-180, D-182 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** (sin función propia; soporta todas) (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (1378 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/Theme.kt` | 12-27 | (nivel de archivo) |
| `ui/Theme.kt` | 34-45 | (nivel de archivo) |
| `ui/Theme.kt` | 81-83 | Scheme |
| `ui/Theme.kt` | 91-108 | Schemes |
| `ui/Theme.kt` | 122-123 | Nb |
| `ui/Theme.kt` | 138-142 | Nb |
| `ui/Theme.kt` | 158-175 | Nb |
| `ui/Theme.kt` | 184-239 | Tint, EllipticalGradient, Modifier.nbGlass, Modifier.nbHazeSource |
| `ui/Theme.kt` | 247-262 | AmbientBackground |
| `ui/Theme.kt` | 279-321 | variable, NbType, NbShadow, NbShadows |
| `ui/UiSettings.kt` | 45-66 | UiSettings |
| `ui/CoverColor.kt` | 30-35 | CoverColor |
| `ui/CoverColor.kt` | 57-91 | CoverColor |
| `ui/CoverColor.kt` | 109-109 | CoverColor |
| `ui/Components.kt` | 52-52 | (nivel de archivo) |
| `ui/Components.kt` | 174-175 | Segmented |
| `ui/Components.kt` | 182-187 | Segmented |
| `ui/Components.kt` | 206-206 | SwitchLine |
| `ui/Components.kt` | 299-300 | KindDot, kindColor |
| `ui/Icons.kt` | 5-87 | TransportIcons, LineIcons |
| `ui/FidelityAppIcons.kt` | 1-58 | archivo nuevo (leer completo) |
| `ui/FidelityIconVectors.kt` | 1-69 | archivo nuevo (leer completo) |
| `ui/components/Surfaces.kt` | 1-269 | archivo nuevo (leer completo) |
| `ui/components/Controls.kt` | 1-263 | archivo nuevo (leer completo) |
| `ui/components/PlayerUi.kt` | 1-226 | archivo nuevo (leer completo) |
| `ui/components/ComponentCatalog.kt` | 1-145 | archivo nuevo (leer completo) |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/Theme.kt app/src/main/java/app/nimbeat/ui/UiSettings.kt app/src/main/java/app/nimbeat/ui/CoverColor.kt app/src/main/java/app/nimbeat/ui/Components.kt app/src/main/java/app/nimbeat/ui/Icons.kt app/src/main/java/app/nimbeat/ui/FidelityAppIcons.kt app/src/main/java/app/nimbeat/ui/FidelityIconVectors.kt app/src/main/java/app/nimbeat/ui/components/Surfaces.kt app/src/main/java/app/nimbeat/ui/components/Controls.kt app/src/main/java/app/nimbeat/ui/components/PlayerUi.kt app/src/main/java/app/nimbeat/ui/components/ComponentCatalog.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.FidelityTokensTest`
- `app.nimbeat.ui.FidelityIconsTest`
- `app.nimbeat.ui.CoverColorTest`
- `app.nimbeat.ui.AppScreensTest.lightTheme`
- `app.nimbeat.ui.components.FidelityComponentShotsTest (solo con NIMBEAT_SHOTS=1)`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Haze: `hazeSource` solo en el contenedor de contenido; `hazeEffect` solo en barra de navegación y minirreproductor; solo en Android 12+ (en 9-11 vidrio sin desenfoque, sin crash).
- Tema claro/oscuro/sistema: ningún color fijo que rompa el contraste; `CoverColor.tintFrom` mantiene accent/fondo ≥ 4,5:1.
- Cada icono de `Icons.kt` / `Fidelity*` existe y no está vacío; ningún `ImageVector` lanza excepción al construirse.
- Componentes: áreas táctiles ≥ 44 dp, `Role` y `contentDescription` correctos, estados deshabilitado/seleccionado.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
