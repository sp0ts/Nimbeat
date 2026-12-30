# Sonido y salidas, DAC y ecualizador

**Qué hace:** elegir dónde suena, ajustar cada salida (DAC USB, Bluetooth, equipos de la red) y el ecualizador, crossfeed y balance de cada una.
**Se llega desde:** Tú › Sonido y salidas, y la hoja «Sonido» de Reproduciendo y del minirreproductor. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

## Página Sonido y salidas

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Outputs.kt` | `OutputsPage` | 145-224 |
| Qué salidas se muestran y en qué grupo | `Outputs.kt` | `sectionsOf`, `OutSection`, `OutItem` | 114-137, 105, 102 |
| Título de un grupo, que se pliega | `Outputs.kt` | `KindHeader` | 228-240 |
| Tarjeta de una salida | `Outputs.kt` | `OutputCard` | 283-308 |
| Qué pasa al tocarla | `Outputs.kt` | `playOn` | 264-278 |
| Hoja de opciones de una salida | `Outputs.kt` | `OutputSheet`, `RenameField` | 315-378, 382-404 |
| Resumen del ecualizador y del DAC | `Outputs.kt` | `equalizerNow`, `dacSummary` | 243-246, 249-261 |
| Interruptor de crossfeed | `Outputs.kt` | `OutputsPage` › `R.string.crossfeed`, `CROSSFEED_ON` | 213, 823 |
| Interruptor de DSD nativo | `Outputs.kt` | `OutputsPage` › `R.string.sound_dsd_native` | 217 |
| Búsqueda de equipos en la red | `Outputs.kt` | `NetworkLine`, `remoteList` | 614-626, 606-610 |
| Explicación de cada tipo de salida | `Outputs.kt` | `explainLocal`, `explainOutput` | 769-774, 1046-1051 |

## Página del DAC USB

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Outputs.kt` | `DacPage` | 426-540 |
| Cómo está ahora | `Outputs.kt` | `DacState` | 544-565 |
| Modo (automático, exclusivo, compartido, sistema) | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_mode))` | 457 |
| → qué hace | `Player.kt` | `Output`, `selectOutput`, `exclusiveReason` | 84-93, 1507-1530, 2236-2242 |
| Volumen | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.volume))`, `DacVolume` | 478, 581-589 |
| → qué hace | `Player.kt` | `selectVolumeMode`, `setupVolume`, `setVolume` | 1582-1596, 1719-1736, 1645-1665 |
| Aviso de que sonaría al máximo (D-340) | `Outputs.kt` | `LoudBanner` | 893-899 |
| → sus dos botones, también en Reproduciendo | `PlayingScreen.kt` | `LoudChoice` | 408-414 |
| → cuándo sale y qué hacen | `Player.kt` | `tooLoud`, `askLoud`, `playSofter`, `playLoud` | 1602-1603, 1609-1620, 1632-1640, 1623-1629 |
| DSD | `Outputs.kt` | `DacPage` › `Player.DsdPref.AUTO` | 501 |
| → qué hace | `Player.kt` | `setDsdPreference`, `dacAcceptsDsd` | 1541-1544, 2556-2564 |
| Reducir bits si el DAC no llega (D-292) | `Outputs.kt` | `DacPage` › `R.string.dac_reduce_bits` | 511 |
| → qué hace, y el aviso cuando no suena | `Player.kt` | `changeReduceBits`, `refusal` | 1547-1550, 2538-2546 |
| Reloj | `Outputs.kt` | `DacPage` › `DacOption(str(R.string.out_clock))` | 518 |
| → qué hace | `Player.kt` | `selectClock` | 1558-1576 |
| Ayuda «¿Qué significa?» | `Outputs.kt` | `DacHelp` | 593-603 |
| Ajustes de un DAC desconectado | `Outputs.kt` | `StoredDac` | 408-418 |

## Bluetooth y Quad DAC

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Hoja del códec Bluetooth: qué falta para verlo | `Outputs.kt` | `BtCodecSheet` | 641-658 |
| → modos, códec, frecuencia, bits y calidad | `Outputs.kt` | `BtCodecOptions` | 661-734 |
| Qué dice su fila | `Outputs.kt` | `btNow` | 629-634 |
| → textos del códec, kbps y nombre de los desconocidos | `BtCodecs.kt` | `Config`, `codecName`, `ldacKbps` | 47-86, 337-345, 348-351 |
| → qué se pide y cuándo no hace falta | `BtCodecs.kt` | `BtPlan` | 414-465 |
| → aplicarlo y contar cómo terminó | `Player.kt` | `applyBtNow`, `settledBt`, `askBt`, `notDone` | 2041-2060, 2063-2072, 2105-2128, 2131-2133 |
| → si se pide otra vez al reconectar, o fue el corte del propio pedido | `Player.kt` | `watchBt`, `notAsked` | 2011-2024, 2136-2140 |
| → la regla: cuándo se puede pedir solo, y el tope | `BtAsks.kt` | `BtAsks`, `may`, `back` | 15-84, 33, 61-72 |
| → la única conexión con el servicio de Bluetooth | `BtCodecs.kt` | `a2dp`, `listener` | 210-230, 232-238 |
| → cuando cambia la clave al dar el permiso | `Player.kt` | `permissionsChanged`, `adoptBt` | 1970-1980, 1986-2005 |
| → lo que va al informe | `Player.kt` | `btReport` | 2161-2174 |
| → leer y cambiar el códec | `BtCodecs.kt` | `BtCodecs` | 44-379 |
| Hoja del Quad DAC de LG | `Outputs.kt` | `QuadDacSheet`, `quadNow` | 759-767, 750-755 |
| → qué hace | `Player.kt` | `changeQuadDirect` | 1533-1539 |

## Hoja «Sonido»

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La hoja | `Outputs.kt` | `SoundSheet` | 784-820 |
| Aviso del nivel y su botón | `Outputs.kt` | `SoundLevel`, `switchTo` | 847-867, 870-879 |
| Lista de salidas | `Outputs.kt` | `SoundOutputs`, `SoundOutput` | 915-938, 941-954 |
| Volumen | `Outputs.kt` | `SoundVolume`, `VolumeRow` | 978-994, 1006-1011 |
| Deslizador | `Outputs.kt` | `RangeSlider` | 1016-1044 |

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
| Guardar y aplicar en una salida | `Player.kt` | `updateDsp`, `savePreset`, `addPreset`, `deletePreset` | 3489-3498, 3506-3512, 3515-3520, 3522-3525 |
| El filtro que procesa el audio | `Dsp.h` | `Dsp` | 42-84 |

## Antes de tocar

- Cada salida guarda su perfil (volumen, DSD, ecualizador): el tipo es `Profile` y se busca con `profileOf`, en `Player.kt`.
- `OutputsPage` y `SoundSheet` muestran las mismas salidas con dos dibujos distintos: revisa los dos.
- Un ajuste nuevo del ecualizador pasa por cinco sitios: `Eq.kt`, `Player.kt`, `NativeEngine.kt`, `jni/NativeEngine.cpp` y `Dsp.h` con `Dsp.cpp`.
- **Cómo comprobarlo:** `EqTest.kt`, `BtPlanTest.kt`, `BtAsksTest.kt`, `BtProxyTest.kt`, `PlayerBluetoothTest.kt` y `BluetoothSheetTest.kt` (con los audífonos de mentira de `BtStage.kt`), `ToolsPagesTest.kt` y las pruebas del motor. Lo que suena por el DAC, el Bluetooth o el Quad DAC solo se comprueba en tus teléfonos.
