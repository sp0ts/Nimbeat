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
| Interruptor de crossfeed | `Outputs.kt` | `OutputsPage` › `R.string.crossfeed`, `CROSSFEED_ON` | 215, 792 |
| Interruptor de DSD nativo | `Outputs.kt` | `OutputsPage` › `R.string.sound_dsd_native` | 219 |
| Búsqueda de equipos en la red | `Outputs.kt` | `NetworkLine`, `remoteList` | 615-627, 607-611 |
| Explicación de cada tipo de salida | `Outputs.kt` | `explainLocal`, `explainOutput` | 738-743, 1017-1022 |

## Página del DAC USB

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Outputs.kt` | `DacPage` | 427-541 |
| Cómo está ahora | `Outputs.kt` | `DacState` | 545-566 |
| Modo (automático, exclusivo, compartido, sistema) | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_mode))` | 458 |
| → qué hace | `Player.kt` | `Output`, `selectOutput`, `exclusiveReason` | 83-92, 1417-1440, 1946-1952 |
| Volumen | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.volume))`, `DacVolume` | 479, 582-590 |
| → qué hace | `Player.kt` | `selectVolumeMode`, `setupVolume`, `setVolume` | 1492-1506, 1616-1633, 1547-1566 |
| Aviso de que sonaría al máximo (D-340) | `Outputs.kt` | `LoudBanner` | 862-868 |
| → sus dos botones, también en Reproduciendo | `PlayingScreen.kt` | `LoudChoice` | 408-414 |
| → cuándo sale y qué hacen | `Player.kt` | `tooLoud`, `askLoud`, `playSofter`, `playLoud` | 1509, 1512-1523, 1535-1542, 1526-1532 |
| DSD | `Outputs.kt` | `DacPage` › `Player.DsdPref.AUTO` | 502 |
| → qué hace | `Player.kt` | `setDsdPreference`, `dacAcceptsDsd` | 1451-1454, 2263-2271 |
| Reducir bits si el DAC no llega (D-292) | `Outputs.kt` | `DacPage` › `R.string.dac_reduce_bits` | 512 |
| → qué hace, y el aviso cuando no suena | `Player.kt` | `changeReduceBits`, `refusal` | 1457-1460, 2245-2253 |
| Reloj | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_clock))` | 519 |
| → qué hace | `Player.kt` | `selectClock` | 1468-1486 |
| Ayuda «¿Qué significa?» | `Outputs.kt` | `DacHelp` | 594-604 |
| Ajustes de un DAC desconectado | `Outputs.kt` | `StoredDac` | 409-419 |

## Bluetooth y Quad DAC

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Hoja del códec Bluetooth | `Outputs.kt` | `BtCodecSheet` | 631-703 |
| → leer y cambiar el códec | `BtCodecs.kt` | `BtCodecs` | 45-275 |
| Hoja del Quad DAC de LG | `Outputs.kt` | `QuadDacSheet`, `quadNow` | 728-736, 719-724 |
| → qué hace | `Player.kt` | `changeQuadDirect` | 1443-1449 |

## Hoja «Sonido»

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La hoja | `Outputs.kt` | `SoundSheet` | 753-789 |
| Aviso del nivel y su botón | `Outputs.kt` | `SoundLevel`, `switchTo` | 816-836, 839-848 |
| Lista de salidas | `Outputs.kt` | `SoundOutputs`, `SoundOutput` | 884-909, 912-925 |
| Volumen | `Outputs.kt` | `SoundVolume`, `VolumeRow` | 949-965, 977-982 |
| Deslizador | `Outputs.kt` | `RangeSlider` | 987-1015 |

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
| Guardar y aplicar en una salida | `Player.kt` | `updateDsp`, `savePreset`, `addPreset`, `deletePreset` | 3176-3185, 3193-3199, 3202-3207, 3209-3212 |
| El filtro que procesa el audio | `Dsp.h` | `Dsp` | 42-84 |

## Antes de tocar

- Cada salida guarda su perfil (volumen, DSD, ecualizador): el tipo es `Profile` y se busca con `profileOf`, en `Player.kt`.
- `OutputsPage` y `SoundSheet` muestran las mismas salidas con dos dibujos distintos: revisa los dos.
- Un ajuste nuevo del ecualizador pasa por cinco sitios: `Eq.kt`, `Player.kt`, `NativeEngine.kt`, `jni/NativeEngine.cpp` y `Dsp.h` con `Dsp.cpp`.
- **Cómo comprobarlo:** `EqTest.kt`, `BtPlanTest.kt`, `ToolsPagesTest.kt` y las pruebas del motor. Lo que suena por el DAC, el Bluetooth o el Quad DAC solo se comprueba en tus teléfonos.
