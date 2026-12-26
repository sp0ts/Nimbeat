# Reproduciendo: reproductor, cola, letras y ruta de señal

**Qué hace:** la pantalla de lo que suena, con portada, letras o cola arriba y los controles abajo.
**Se llega desde:** el minirreproductor. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

Lo que hacen los botones por dentro está en [Reproductor](reproductor.md).

## Pantalla

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La pantalla y el orden de sus partes | `PlayingScreen.kt` | `NowPlaying` | 174-257 |
| Fondo y colores según la portada | `PlayingScreen.kt` | `PlayerColors`, `playerColors`, `PlayerBackdrop` | 117-127, 131-137, 143-154 |
| Arriba: «Reproduciendo desde…», salida y ⋮ | `PlayingScreen.kt` | `TopRow` | 273-317 |
| Opciones que agrega al menú ⋮ | `PlayingScreen.kt` | `NowPlaying` › `add(SongMenuOptions.Extra` | 196 |
| Portada y deslizarla para cambiar de canción | `PlayingScreen.kt` | `SwipeCover` | 325-372 |
| Qué se ve en el área grande | `PlayingScreen.kt` | `Stage`, `Panel` | 376-385, 111 |
| Avisos sobre el título | `PlayingScreen.kt` | `PlayerBanner` | 389-397 |
| Título, artista y año | `PlayingScreen.kt` | `TitleRow` | 401-441 |
| Corazón de Me gusta | `PlayingScreen.kt` | `LikeButton` | 445-453 |
| Franja de calidad y su segunda línea | `PlayingScreen.kt` | `SignalStrip`, `stripSummary` | 581-604, 556-574 |
| Franja mientras abre la canción | `PlayingScreen.kt` | `LoadingStrip` | 614-638 |
| Barra de progreso y tiempos | `PlayingScreen.kt` | `SeekBar` | 1194-1256 |
| Botones de reproducción | `PlayingScreen.kt` | `Transport` | 754-761 |
| Botones Letras, Cola y Sonido | `PlayingScreen.kt` | `ActionRow` | 642-649 |
| Sin nada en la cola: «¿Qué escuchamos?» | `PlayingScreen.kt` | `NothingPlaying`, `StartRow` | 658-706, 710-722 |
| Texto de dónde viene la canción | `PlayingScreen.kt` | `origin`, `originOf` | 729-736, 738-748 |

## Cola

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| El panel: qué suena, agregadas y lo que sigue | `PlayingScreen.kt` | `QueuePanel` | 787-819 |
| Título de cada grupo, con «Vaciar» | `PlayingScreen.kt` | `QueueHeading` | 822-836 |
| Una canción: arrastrar, quitar y tocar | `PlayingScreen.kt` | `QueueLine` | 844-891 |
| Menú al mantener presionada | `PlayingScreen.kt` | `QueueMenu` | 895-914 |
| Quitar y vaciar, con «Deshacer» | `PlayingScreen.kt` | `QueueActions` | 766-783 |
| → qué hacen | `Player.kt` | `removeFromQueue`, `moveInQueue`, `clearUpcoming`, `restoreToQueue` | 823-826, 829-834, 849, 843-846 |

## Ruta de señal

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `PlayingScreen.kt` | `SignalPathPage` | 923-964 |
| Aviso del nivel | `PlayingScreen.kt` | `LevelBanner`, `changedStepsText` | 1076-1096, 967-970 |
| Un paso y su marca | `PlayingScreen.kt` | `PathStep`, `StepState`, `stageState` | 999-1043, 976, 981-995 |
| Cómo se agrupan las etapas en pasos | `PlayingScreen.kt` | `shownSteps`, `stepOf` | 516-528, 504-509 |
| Qué etapas cambian el sonido | `PlayingScreen.kt` | `changedStages` | 534-553 |
| Verde, ámbar o rojo | `PlayingScreen.kt` | `soundTone`, `toneColors` | 469-475, 1100-1104 |
| Nombres y explicación de cada etapa | `PlayingScreen.kt` | `stepName`, `stageTitle`, `stageExplanation` | 1259-1269, 1272-1280, 1106-1113 |
| «¿Qué significan los niveles?» | `PlayingScreen.kt` | `LevelMeanings` | 1047-1069 |
| Botón para volverla bit-perfect | `PlayingScreen.kt` | `bitPerfectChanges`, `applyBitPerfect` | 1148-1159, 1165-1182 |
| → lo que dice el motor de la canción que se oye | `Player.kt` | `Signal`, `Evidence` | 205-221, 200 |
| → de dónde salen las etapas y el nivel | `Player.kt` | `buildPath`, `Level` | 2202-2322, 113-132 |

## Letras

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| El panel y sus mensajes | `LyricsScreens.kt` | `LyricsPanel`, `LyricsMessage` | 167-234, 414-426 |
| Letra con tiempos y una línea | `LyricsScreens.kt` | `SyncedLyrics`, `LyricRow` | 273-308, 326-341 |
| Letra sin tiempos | `LyricsScreens.kt` | `PlainLyrics` | 344-358 |
| Pie: de dónde salió | `LyricsScreens.kt` | `LyricsFooter` | 253-270 |
| Hoja de opciones de la letra | `LyricsScreens.kt` | `LyricsOptionsSheet` | 238-249 |
| Adelantar o atrasar la letra | `LyricsScreens.kt` | `OffsetCard` | 361-377 |
| Buscar otra letra | `LyricsScreens.kt` | `LyricsSearchPage`, `CandidateCard` | 436-475, 479-499 |
| Escribir, pegar o importar | `LyricsScreens.kt` | `LyricsEditPage`, `LyricsArea` | 505-556, 582-603 |
| Sincronizar a mano | `LyricsScreens.kt` | `LyricsSyncPage`, `SyncRow` | 614-661, 671-683 |
| Tú › Letras | `LyricsScreens.kt` | `LyricsSettingsPage` | 700-751 |
| → dónde se buscan y se guardan | `lyrics/Lyrics.kt` | `Lyrics.load`, `Lyrics.saveOwn` | 87-129, 140 |

## Archivos

| Archivo | Contenido |
|---|---|
| `PlayingScreen.kt` | Reproductor, cola y ruta de señal |
| `LyricsScreens.kt` | Todo lo de letras |

## Antes de tocar

- `buildPath` nombra las etapas en español («Fuente», «Volumen», «Ecualizador») y la pantalla las reconoce por ese texto. Si cambias un nombre ahí, cambia también `stepOf`, `stageTitle`, `stageExplanation` y `PROCESSING_STAGES`.
- El verde solo se muestra si la app sabe que nada cambió: ante la duda, no se afirma (D-158).
- `shownSteps` es la única agrupación de pasos: la usan la franja, la hoja de Sonido y la ruta.
- **Cómo comprobarlo:** `SignalPathTextTest.kt`, `PathStepsTest.kt`, `CoverColorTest.kt`, `AppScreensTest.kt` y las capturas de `FidelityShotsTest.kt`. El sonido real solo se comprueba en tus teléfonos.
