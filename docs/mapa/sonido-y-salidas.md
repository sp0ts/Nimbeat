# Sonido y salidas, DAC y ecualizador

**Qué hace:** elegir dónde suena, ajustar cada salida (DAC USB, Bluetooth, equipos de la red) y el ecualizador, crossfeed y balance de cada una.
**Se llega desde:** Tú › Sonido y salidas, y la hoja «Sonido» de Reproduciendo y del minirreproductor. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Página Sonido y salidas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Outputs.kt` | `OutputsPage` | 147-226 |
| Qué salidas se muestran y en qué grupo | `Outputs.kt` | `sectionsOf`, `OutSection`, `OutItem` | 116-139, 107, 104 |
| Título de un grupo, que se pliega | `Outputs.kt` | `KindHeader` | 230-242 |
| Tarjeta de una salida | `Outputs.kt` | `OutputCard` | 285-310 |
| Qué pasa al tocarla | `Outputs.kt` | `playOn` | 266-280 |
| Hoja de opciones de una salida | `Outputs.kt` | `OutputSheet`, `RenameField` | 317-379, 383-405 |
| Resumen del ecualizador y del DAC | `Outputs.kt` | `equalizerNow`, `dacSummary` | 245-248, 251-263 |
| Interruptor de crossfeed | `Outputs.kt` | `OutputsPage` › `R.string.crossfeed`, `CROSSFEED_ON` | 215, 782 |
| Interruptor de DSD nativo | `Outputs.kt` | `OutputsPage` › `R.string.sound_dsd_native` | 219 |
| Búsqueda de equipos en la red | `Outputs.kt` | `NetworkLine`, `remoteList` | 606-618, 598-602 |
| Explicación de cada tipo de salida | `Outputs.kt` | `explainLocal`, `explainOutput` | 729-734, 997-1002 |

## Página del DAC USB

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Outputs.kt` | `DacPage` | 427-532 |
| Cómo está ahora | `Outputs.kt` | `DacState` | 536-557 |
| Modo (automático, exclusivo, compartido, sistema) | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_mode))` | 457 |
| → qué hace | `Player.kt` | `Output`, `selectOutput`, `exclusiveReason` | 83-92, 1177-1197, 1601-1607 |
| Volumen | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.volume))`, `DacVolume` | 478, 573-581 |
| → qué hace | `Player.kt` | `selectVolumeMode`, `setupVolume`, `setVolume` | 1237-1250, 1322-1340, 1255-1274 |
| DSD | `Outputs.kt` | `DacPage` › `Player.DsdPref.AUTO` | 501 |
| → qué hace | `Player.kt` | `setDsdPreference`, `dacAcceptsDsd` | 1208-1211, 1793-1801 |
| Reloj | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_clock))` | 510 |
| → qué hace | `Player.kt` | `selectClock` | 1219-1234 |
| Ayuda «¿Qué significa?» | `Outputs.kt` | `DacHelp` | 585-595 |
| Ajustes de un DAC desconectado | `Outputs.kt` | `StoredDac` | 409-419 |

## Bluetooth y Quad DAC

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Hoja del códec Bluetooth | `Outputs.kt` | `BtCodecSheet` | 622-694 |
| → leer y cambiar el códec | `BtCodecs.kt` | `BtCodecs` | 45-275 |
| Hoja del Quad DAC de LG | `Outputs.kt` | `QuadDacSheet`, `quadNow` | 719-727, 710-715 |
| → qué hace | `Player.kt` | `changeQuadDirect` | 1200-1206 |

## Hoja «Sonido»

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La hoja | `Outputs.kt` | `SoundSheet` | 744-779 |
| Aviso del nivel y su botón | `Outputs.kt` | `SoundLevel`, `switchTo` | 806-826, 829-838 |
| Lista de salidas | `Outputs.kt` | `SoundOutputs`, `SoundOutput` | 864-889, 892-905 |
| Volumen | `Outputs.kt` | `SoundVolume`, `VolumeRow` | 929-945, 957-962 |
| Deslizador | `Outputs.kt` | `RangeSlider` | 967-995 |

## Ecualizador

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `EqualizerScreen.kt` | `EqualizerPage` | 196-322 |
| La curva y arrastrar sus puntos | `EqualizerScreen.kt` | `EqCurve`, `EqPlot` | 127-189, 101-109 |
| Editor de una banda | `EqualizerScreen.kt` | `BandEditor` | 419-453 |
| Fila de presets | `EqualizerScreen.kt` | `PresetChips` | 358-376 |
| Preamplificación y balance | `EqualizerScreen.kt` | `PreampSheet`, `BalanceSheet` | 382-396, 400-414 |
| Avisos (satura, no se aplica al DSD) | `EqualizerScreen.kt` | `EqWarnings`, `skipsDsd`, `eqState` | 326-331, 334-337, 340-354 |
| Buscar audífonos en AutoEQ | `EqualizerScreen.kt` | `AutoEqPage`, `AutoEqRow` | 462-466, 527-542 |
| → descargar las correcciones | `AutoEq.kt` | `AutoEq` | 14-74 |
| Bandas de cada tipo y presets incluidos | `Eq.kt` | `Eq.Kind`, `Eq.BUILT_IN` | 41-50, 72-79 |
| Leer un archivo de AutoEQ o Equalizer APO | `Eq.kt` | `Eq.parse` | 201-259 |
| Preamplificación automática | `Eq.kt` | `Eq.autoPreamp` | 169-172 |
| Guardar y aplicar en una salida | `Player.kt` | `updateDsp`, `savePreset`, `addPreset`, `deletePreset` | 2614-2623, 2631-2637, 2640-2645, 2647-2650 |
| El filtro que procesa el audio | `Dsp.h` | `Dsp` | 42-83 |

## Antes de tocar

- Cada salida guarda su perfil (volumen, DSD, ecualizador): el tipo es `Profile` y se busca con `profileOf`, en `Player.kt`.
- `OutputsPage` y `SoundSheet` muestran las mismas salidas con dos dibujos distintos: revisa los dos.
- Un ajuste nuevo del ecualizador pasa por cinco sitios: `Eq.kt`, `Player.kt`, `NativeEngine.kt`, `jni/NativeEngine.cpp` y `Dsp.h` con `Dsp.cpp`.
- **Cómo comprobarlo:** `EqTest.kt`, `BtPlanTest.kt`, `ToolsPagesTest.kt` y las pruebas del motor. Lo que suena por el DAC, el Bluetooth o el Quad DAC solo se comprueba en tus teléfonos.
