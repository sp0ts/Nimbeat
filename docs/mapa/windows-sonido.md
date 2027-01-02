# Windows: sonido y ajustes

[Volver al índice de Windows](windows.md)

**Qué hace:** las pantallas con que se elige dónde suena y cómo: el panel de sonido, las salidas, la página de cada una, el ecualizador, AutoEQ, la calidad de la cola, y el marco de Ajustes con las secciones que existen. La lógica está en [Reproductor: salidas y sonido](windows-reproductor.md#salidas-volumen-y-sonido); aquí solo se muestra y se pide.

Ruta base: `windows/Nimbeat/Ui/`.

## Ajustes

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **El marco**: secciones a la izquierda, título y detalle a la derecha | `Pages/SettingsPage.cs` | `SettingsPage`, `Title)[] Sections`, `Show`, `Group`, `Foot`, `Follow` | 14-100, 17, 60-72, 81-90, 93, 96 |
| Reproducción: sin pausas, qué copia suena, ReplayGain y pausas | `Pages/PlaybackSettingsPage.cs` | `PlaybackSettingsPage`, `ReplayGain` | 8-30, 27-30 |
| Apariencia: tema, color de la portada y de reposo, idioma, filas | `Pages/LookSettingsPage.cs` | `LookSettingsPage`, `Cards`, `Theme`, `Swatch` | 14-90, 41-57, 59-81, 83-89 |
| Avanzado: lo que hace el motor y cómo va ahora | `Pages/AdvancedSettingsPage.cs` | `AdvancedSettingsPage`, `EngineFacts` | 12-26, 29-61 |

## Salidas

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| El panel que abre el reproductor, y el de volumen | `Now/SoundPanel.cs` | `SoundPanel.Show`, `SoundPanel.ShowVolume`, `Outputs` | 17-56, 83-88, 59-80 |
| Sonido y salidas: por tipo, una por fila, y los DAC guardados | `Pages/OutputsPage.cs` | `OutputsPage`, `Kind`, `Output`, `Away` | 18-103, 54-73, 75-89, 44-45 |
| La página de una salida | `Pages/OutputPage.cs` | `OutputPage`, `Draw`, `State`, `Forget` | 15-118, 50-81, 86-90, 112-117 |
| → qué hace «Automático» y las otras formas de ajustar el volumen en ese equipo | `Pages/OutputPage.cs` | `VolumeWords` | 93-98 |
| → lo que acepta en exclusivo | `Pages/OutputPage.cs` | `Accepts`, `AskAsync` | 100-110, 40-46 |
| **Lo que se repite**: volumen, balance, crossfeed, modo, ícono y «DAC USB · Exclusivo» | `Now/SoundPieces.cs` | `Sound.Volume`, `Sound.Balance`, `Sound.Crossfeed`, `Sound.Mode`, `Sound.IconOf`, `Sound.How` | 68-108, 111-136, 147-148, 150, 14, 25 |
| «Hacerlo bit-perfect» y el aviso de que sonaría al máximo | `Now/SoundPieces.cs` | `Sound.BitPerfect`, `Sound.Loud` | 33-47, 51-61 |
| Menú, cambiar el nombre, olvidar y «¿Qué significa todo esto?» | `Now/SoundPieces.cs` | `Sound.Menu`, `Sound.RenameAsync`, `Sound.ForgetAsync`, `Sound.HelpAsync` | 157, 163-171, 173-180, 183-195 |
| Elegir una, con Deshacer | `Ui/Acts.cs` | `ChooseOutput` | 130-136 |

## Ecualizador

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página: curva, presets, preamplificación y archivos | `Pages/EqualizerPage.cs` | `EqualizerPage`, `Presets`, `Preamp` | 18-231, 97-124, 170-197 |
| → guardar y cambiar el nombre de un preset | `Pages/EqualizerPage.cs` | `SaveAsync`, `RenameAsync`, `PresetMenu` | 152-161, 163-166, 126 |
| → importar y exportar | `Pages/EqualizerPage.cs` | `ImportAsync`, `ExportAsync` | 201-205, 222-230 |
| La tabla de bandas del paramétrico | `Pages/EqualizerPage.cs` | `BandTable`, `Field` | 234-328, 312-327 |
| La curva y sus puntos: arrastrar, teclado y lector de pantalla | `Pieces/EqCurve.cs` | `EqCurve`, `EqPoint`, `Drag`, `Key` | 20-145, 148-203, 122, 132-144 |
| Buscar audífonos en AutoEQ | `Pages/AutoEqPage.cs` | `AutoEqPage`, `FindAsync`, `UseAsync` | 15-98, 43-63, 79-97 |

## Qué copia suena

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| «Calidad de esta cola» | `Now/CopyDialogs.cs` | `CopyDialogs.QueueAsync` | 22-40 |
| → las reglas y el orden propio, también para una playlist | `Now/CopyDialogs.cs` | `CopyDialogs.Rules` | 43-77 |
| «Qué copia suena aquí» en una playlist | `Now/CopyDialogs.cs` | `CopyDialogs.PinAsync` | 83-114 |

## Comprobarlo

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Los estados de estas pantallas para las capturas | `Ui/TourSound.cs` | `States`, `Outputs`, `Output`, `Equalizer`, `Headphones` | 35, 56, 62, 84, 94 |
| Que cada control cambie lo que informa el motor | `Ui/TourSound.cs` | `OutputControls`, `EqualizerControls`, `BitPerfect`, `QueueControls`, `SettingControls` | 108-135, 137-172, 174-187, 189-210, 212-231 |
| Los equipos simulados y AutoEQ sin red | `Player/SampleEngine.cs` | `SampleEngine`, `SampleAutoEq` | 20-123, 126-135 |

### Cómo agregar una página de Ajustes

1. Su clase en `Ui/Pages/`, que hereda de `SettingsPage` y dice su sección. En el constructor, `Show(título, explicación, lo de la derecha, de dónde cuelga, partes…)`, con `Group` y las filas de `Rows`.
2. Su línea en `Pages.All`. Si es una sección, con el nombre que ya tiene en `SettingsPage.Sections`: aparece sola en la lista. `tu`, cuando exista, pasa a ser la primera y la que abre «Ajustes».
3. Lo que puede cambiar desde otro lado va en `Follow(clave, dibujo)`: se vuelve a dibujar solo cuando cambia la clave, y el foco no se pierde.

## Antes de tocar

- **Lo que se arrastra no va en la clave de un `Live`:** al redibujarse se soltaría. El volumen, el balance, la curva y la preamplificación se siguen solos.
- Un `Live` espera a que se cierre el menú abierto: su botón es a donde vuelve el foco.
- La página de una salida, el ecualizador y AutoEQ llevan la clave de la salida en el id del lugar. Sin id, es la de ahora.
- Qué nombre tiene lo que suena en el ecualizador lo dice `Eq.NameOf`: si se movió una banda, es «A mano».
- Lo que se sabe de una salida sin que suene sale de `MusicPlayer.FactsOf`, que puede esperar al driver: nunca se pide al dibujar.
- **Cómo comprobarlo:** `SoundTests.cs` para los presets y «Hacerlo bit-perfect»; GitHub para el resto, con los equipos simulados. El sonido de un DAC de verdad, solo el usuario.
