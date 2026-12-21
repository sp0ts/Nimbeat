# 10 · Hoja Sound, salidas, DAC, Bluetooth y Cast

> Base de comparación: `13ad21f` (antes del rediseño) → `main` en `f70167d`. Los números de línea son de `main` en `f70167d`.

**Qué es:** Hoja 'Sound' desde el chip de salida, página Sound & outputs, DAC USB, códec Bluetooth, Quad DAC, dispositivos de red y Cast.

**Referencias visuales:** referencias/*-34-sound-sheet, *-21-dac, *-14-set-sound; laminas/etapa-07 y etapa-09 (app-15) (ruta base `docs/rediseno/fidelidad/`).

**Decisiones relacionadas:** D-153, D-188, D-192, D-220 (`docs/DECISIONS.md`). **Funciones del inventario que no deben perderse:** I-58 a I-63 (`docs/rediseno/fidelidad/inventario-F13.md`).

## Archivos y líneas modificadas (125 líneas)

| Archivo | Líneas | Qué contiene |
|---|---|---|
| `ui/Outputs.kt` | 48-48 | (nivel de archivo) |
| `ui/Outputs.kt` | 113-113 | sectionsOf |
| `ui/Outputs.kt` | 126-126 | OutputsPage |
| `ui/Outputs.kt` | 160-165 | OutputsPage |
| `ui/Outputs.kt` | 190-254 | OutputsPage, DacPage |
| `ui/Outputs.kt` | 593-615 | OutputPicker |
| `ui/Outputs.kt` | 622-623 | OutputPicker |
| `ui/Outputs.kt` | 631-641 | OutputPicker |
| `ui/Outputs.kt` | 648-655 | PickerRow |
| `ui/Outputs.kt` | 662-664 | PickerRow |
| `remote/RemoteDevices.kt` | 31-32 | RemoteDevices |
| `remote/RemoteDevices.kt` | 48-48 | RemoteDevices |
| `remote/RemoteDevices.kt` | 91-91 | RemoteDevices |

## Ver solo lo que cambió (sin leer el archivo entero)

```bash
git diff -U3 13ad21f f70167d -- app/src/main/java/app/nimbeat/ui/Outputs.kt app/src/main/java/app/nimbeat/remote/RemoteDevices.kt
```

Para ver una franja concreta con su contexto: `sed -n 'A,Bp' archivo` (Windows PowerShell: `Get-Content archivo | Select-Object -Skip (A-1) -First (B-A+1)`).

Cadenas de texto de esta pantalla: busca en los archivos de arriba los `R.string.xxx` o `str(R.string.xxx)` y compara solo esas claves en `app/src/main/res/values/strings.xml` y `values-es/strings.xml` (no leas los dos archivos completos).

## Pruebas de esta pantalla

- `app.nimbeat.ui.AppScreensTest.btCodecCard`
- `app.nimbeat.ui.AppScreensTest.quadDacCard`
- `app.nimbeat.ui.AppScreensTest.playerListensForDisconnects`
- `app.nimbeat.player.BtPlanTest`
- `app.nimbeat.remote.RemoteTest`

Comando (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"` (cambia `<prueba>` o la clase por las de arriba). Para la capa de datos: `.\gradlew.bat :library:testDebugUnitTest`. No hay hardware de audio en las pruebas: lo que dependa de DAC/Bluetooth/Cast se comprueba leyendo el código.

## Qué comprobar

Errores generales: compila sin avisos nuevos; no hay `!!` ni índices sin comprobar en el código tocado; cada estado (cargando, vacío, error, éxito) se dibuja; nada se corta con texto largo; áreas táctiles ≥ 44 dp; textos en inglés y español.

- Elegir una salida cambia de verdad el destino (teléfono / DAC / Bluetooth / Cast / red) y la hoja se actualiza.
- Desconectar el DAC en mitad de la reproducción: la app se detiene sin cerrarse.
- Tarjeta de códec Bluetooth: pedir y verificar el códec, con permiso negado y sin permiso.
- Los controles de modo USB, volumen y DSD guardan y se reflejan en la ruta de señal.

## Errores reportados por el usuario en esta pantalla

(pega aquí los síntomas; si está vacío, busca errores con la lista de arriba)

- _…_

## Límites

- Lee y edita **solo** los archivos y franjas de arriba. Si el error está fuera de ellos, anótalo en el informe con archivo y línea y no lo arregles aquí.
- No cambies tokens ni componentes compartidos (brief 00) desde otra pantalla: repórtalo.
- No quites funciones ni aserciones de pruebas para que pasen.
- No guardes secretos en el repositorio.
