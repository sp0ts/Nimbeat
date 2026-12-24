# Rehacer la interfaz Ambient: plan y estado

Punto de partida para cualquier sesión que siga este trabajo. El plan lo aprobó el usuario el 2026-12-22.

## Reglas

- La interfaz que venía en `main` **no está aprobada** (D-258). Tampoco lo están las láminas, `auditoria-F13.md`, `inventario-F13.md` ni las frases «aprobado» de los briefs.
- **Manda el prototipo** (D-259): `fidelidad/prototipo/` (HTML, CSS y JS) y `fidelidad/referencias/`. `05-fidelidad.md` vale en lo que no lo contradiga.
- No se quita ninguna función del inventario ni se inventa otra. No se cambia el motor de audio.
- Un paso a la vez: se compila en GitHub y se entrega el APK con qué probar. Desde el 2026-12-23 (D-268) no se espera la aprobación para empezar el siguiente, salvo si algo de la base aprobada está mal, hace falta una decisión que los documentos no toman o un paso falla dos veces seguidas. El CI en verde no es una aprobación.
- El trabajo se hizo en la rama `claude/ambient-fidelidad` y el [PR 8](https://github.com/sp0ts/Nimbeat/pull/8), fusionado en `main` el 2026-12-24: lo que siga parte de `main`. El [PR 7](https://github.com/sp0ts/Nimbeat/pull/7) no se fusiona nunca: deshace la mezcla de `main`.
- Guía de archivos y funciones por pantalla: el [mapa del código](../mapa/README.md). Las guías anteriores (`docs/rediseno/revision/`) quedaron en el [PR 6](https://github.com/sp0ts/Nimbeat/pull/6), sin fusionar.

## Pasos

| Paso | Qué incluye | Estado |
|---|---|---|
| 0 | Lógica de Tidal, artistas del álbum, inicio de sesión de Tidal y cortes de Dropbox | Listo en la dev42; el usuario confirmó que Tidal conecta |
| 1 | Base (fondo, vidrio, tipografía, cabeceras, controles), barra, minirreproductor e Inicio | Listo en la dev43; **aprobado por el usuario** el 2026-12-22 |
| 2 | Library: 5 pestañas y filtro | Listo en la dev44 (D-265); **aprobado por el usuario** el 2026-12-23 |
| 3 | Álbum, artista, copias y menú de canción | Listo en la dev45 (D-266); **aprobado por el usuario** el 2026-12-23 |
| 4 | Reproduciendo, cola y letras | Listo en la dev46 (D-267); falta que lo apruebe el usuario |
| 5 | Hoja Sound y ruta de señal | Listo en la dev49 (D-269); falta que lo apruebe el usuario |
| 6 | Search | Listo en la dev50 (D-270); falta que lo apruebe el usuario |
| 7 | You, perfil e historial | Listo en la dev51 (D-271); falta que lo apruebe el usuario |
| 8 | Ajustes: 8 grupos | Listo en la dev53 (D-272); falta que lo apruebe el usuario |
| 9 | Ecualizador y página del DAC | Listo en la dev54 (D-273); falta que lo apruebe el usuario |
| 10 | Sources y Tidal | Listo en la dev55 (D-274); falta que lo apruebe el usuario |
| 11 | Playlists e importación | Listo en la dev56 (D-275); falta que lo apruebe el usuario |
| 12 | Asistente | Listo en la dev58 (D-276); falta que lo apruebe el usuario |
| 13 | Pantallas sin prototipo: primero se muestra una propuesta | Propuesta aprobada por el usuario el 2026-12-24 (D-277). Listo en la dev59 (D-278); falta que lo apruebe el usuario |
| 14 | Tableta y revisión final | Listo en la dev60 (D-279); falta que lo apruebe el usuario |

En cada paso se entregan también capturas en claro y oscuro junto a las del prototipo. `FidelityShotsTest` las genera en `app/build/fidelity` con `NIMBEAT_SHOTS=1`; el flujo `Android` las saca en cada corrida y las sube como `capturas-fidelidad` (si una no se puede sacar, la corrida falla). El desenfoque no sale en esas capturas; se revisa en el S24.

## Paso 1: diferencias encontradas en la base

Resueltas en la dev43 (D-262 a D-264), salvo «Reproduciendo» (paso 4) y las tarjetas antiguas, que se reemplazan al rehacer cada pantalla.

Rutas desde `app/src/main/java/app/nimbeat/ui/`. CSS y JS: `fidelidad/prototipo/home/app.css` y `app.js`.

- **Fondo** (`Theme.kt`, `EllipticalGradient`): mantiene el color pleno hasta el 70 %. En el prototipo es pleno en 0 % y transparente en 70 %; por eso la app se ve más saturada.
- **Colores del fondo** (`CoverColor.kt`, `meshFrom`): saca las tres manchas de la portada. El prototipo (`mood`, `app.js:303`) usa dos de la portada y una tercera fija (`#DCE6F0` claro, `#1E2436` oscuro); sin portada usa la paleta, y Graphite oscuro es negro.
- **Reproduciendo** usa el mismo `AmbientBackground`; el prototipo le da un fondo propio (`.player`, `app.css:154`). Se corrige en el paso 4.
- **Vidrio** (`nbGlass`): usa siempre `Nb.glass`. En oscuro, la barra y el minirreproductor llevan `rgba(40,28,36,.9)`; `barDark` ya existe y no se usa.
- **Tipografía** (`NbType`): copia la especificación, no el CSS. El prototipo usa `h2.t` 28 (-0,8, línea 1,1), saludo de Inicio 20, páginas con volver 22, título de álbum y playlist 24, artista 28, `h3.t` 17, «Your library» 16, filas 14,5, secundario 12,5, título de portada 14, `.glab` 12,5 y `.status` 13,5. `FidelityTokensTest.typographyScaleMatchesPrototype` comprueba los valores equivocados: hay que corregirla con los del CSS.
- **Barra y minirreproductor** (`RootScreen.kt`): están apilados en una columna con el contenido. En el prototipo flotan encima: barra a 12 de los lados y 14 de abajo; mini a 12 y 84; el contenido lleva relleno `6 18 176` (110 sin mini) y pasa por debajo. Afecta el relleno inferior de todas las pantallas y el riel de tableta.
- **Cabeceras** (`SettingsSources.kt`, `SubPage`): el subtítulo va debajo del botón volver. En el prototipo (`hdr()`) va botón de 44, columna con título 22 y subtítulo, y acción a la derecha; alto mínimo 52.
- **Controles:** `RadioRow` lleva el círculo a la izquierda (va a la derecha); `Segmented` es el cuadrado antiguo; `nbShadow` usa la elevación de Compose; `CoverTile` usa 15/13 en vez de 14/12,5.
- **Tarjetas antiguas:** quedan `NbCard` y `OptionCard` en varias pantallas. Se reemplazan al rehacer cada una.

## Diferencias anotadas para otros pasos

- **2:** resueltas en la dev44.
- **3:** resueltas en la dev45.
- **4:** resueltas en la dev46.
- **5:** resueltas en la dev48 y la dev49.
- **6:** resueltas en la dev50.
- **7:** resueltas en la dev51.
- **8:** resueltas en la dev52 y la dev53.
- **9:** resueltas en la dev54.
- **10:** resueltas en la dev55.
- **11:** resueltas en la dev56.
- **12:** resueltas en la dev58.

## Notas del paso 1 para los siguientes

- Toda pantalla nueva usa `screenPadding()` en su lista y `anchoredBottomSpace()` en lo que va anclado abajo; si no, queda bajo la barra.
- Cabeceras: `ScreenHeader`. Títulos con interlineado 1,1: `Modifier.cssLineBox(estilo)`, porque Compose agrega relleno.
- Sombras: `nbShadow` con los valores de `NbShadows`. Bordes de vidrio: ocupan 1 dp, como en CSS.
- En el teléfono los estantes empiezan pegados al borde izquierdo, como en las referencias (efecto de `scroll-snap`); el CSS declara 18 de margen. Se cambia en `AlbumShelf` si el usuario lo prefiere.
- Paso 2: las filas de fuentes y chips deben llegar al borde derecho; «2 copies» va en la misma línea del artista. Paso 10: la nube de Sources mide 260 de ancho y el «+» va relleno.
- Capturas: cada paso de `FidelityShotsTest` espera el contenido real y la portada (`waitArt`), no solo un texto de la cabecera; si no, puede salir el esqueleto de carga con la prueba en verde. Hay que mirar las del CI, no solo su resultado.
- Para capturar el prototipo: servir `fidelidad/prototipo/` por HTTP y usar sus botones `data-ctl` (`th:light|dark`, `q:none`, `demo:error|empty|loading`, `sz:wide`).

## Notas del paso 2 para los siguientes

- Library vive en `LibraryHome.kt`; `LibraryScreen.kt` conserva la página de carpeta y las listas antiguas.
- Cuadrícula de portadas: `LibraryGridTile` y `tileTop`. Esqueleto: `SkeletonTile`.
- `CatalogAlbumTile` ya tiene el estilo de Library (dev50).
- En las capturas, un chip se toca con `chip()` (seleccionable), no con `tap()`: su texto puede repetirse en una portada («DSD») o en una fila (nombre de la fuente).
- Sembrar con una sesión de Tidal guardada hace que la app sincronice al abrir y cambie los datos: se pone después de sembrar (`captureCatalogue`).

## Notas del paso 3 para los siguientes

- Páginas en `AlbumScreen.kt` y `ArtistScreen.kt`; hojas en `SongMenu.kt` y `SongInfoSheet.kt`.
- Hojas: `LocalSheets.current.show { … }` y `close()`. `SheetOverlay` (en la raíz) pone el velo sobre toda la pantalla, la animación, Atrás y el formato de tableta. Dentro: `SheetTitle`, `SheetOption` y `SheetCardRow`. La hoja de filtro de Library todavía usa la suya; la de Sound ya es común (paso 5).
- Avisos con «Undo»: `sheets.snack = Snack(texto, deshacer)`. En Reproduciendo no salen, porque ya tiene su propio aviso (paso 4: moverlo aquí, a 86 del borde).
- El menú ⋮ de una canción: `actions.menu(id, SongMenuOptions(…))`. Reproduciendo (paso 4) y el catálogo de Tidal (paso 10) conservan el suyo.
- Botones con ícono de 16: `iconSize = 16.dp` en `PrimaryButton` y `SecondaryButton`.
- `SongLine` y `TrackLine` (Search, carpetas, *Liked*) conservan la fila antigua; `SongRowView` es la del prototipo.
- En las capturas, el estado de carga se consigue ocupando los hilos de Room (`captureAlbum`).

## Notas del paso 4 para los siguientes

- Reproduciendo en `PlayingScreen.kt`, letras en `LyricsScreens.kt`; franja, controles y fila de botones en `components/PlayerUi.kt`. Fondo y colores propios: `PlayerBackdrop`, `LocalPlayerColors`, `Nb.player` y `CoverColor.playerFor`.
- Los avisos salen en `sheets.snack` también con Reproduciendo abierto (a 86 del borde). Si el aviso de abajo reemplaza a uno del reproductor, `player.clearMessage()`.
- `ArtImage` ya vuelve a leer la imagen cuando cambia la ruta (dev47): no hace falta envolverla en `key`.
- El chip de salida y el botón *Sound* abren la hoja Sound (`SoundSheet`, en `Outputs.kt`). El ecualizador rápido ya no existe: preajustes y curva están en Sound › Ecualizador.
- En las capturas, abrir Reproduciendo y esperar la portada con `waitArt`; «cargando» se fuerza con `player.showBusyForTest`.

## Notas del paso 5 para los siguientes

- Los 6 pasos de la ruta (Source, File, Decode, Processing, Volume, Output) salen de `shownSteps` (`PlayingScreen.kt`): la usan la ruta, la hoja Sound y los puntos de la franja. Los equipos de la red conservan sus pasos.
- `LevelBanner` y `toneColors` (`PlayingScreen.kt`) son el aviso `.banner`; sirve para otras pantallas.
- En las capturas, la salida y el volumen se fijan con `player.showOutputForTest` y la búsqueda de equipos con `showSearchForTest`.
- Pasos 8 y 9: «All sound settings» y la fila *Equalizer* llevan a Ajustes y al ecualizador antiguos.

## Notas del paso 6 para los siguientes

- Search vive en `SearchScreen.kt`, con su vista «See all», que entra en el historial de `RootScreen`.
- `LibrarySongRow` y `bleed` (`LibraryHome.kt`) son compartidos; `songRows` (`LibraryDao`) trae las filas de canciones sueltas.
- En las capturas, el teclado se simula con el inset de la barra de estado de prueba; cómo se ve con el teclado real se mira en el teléfono.

## Notas del paso 7 para los siguientes

- You vive en `YouScreen.kt` (con la hoja de perfil); `SettingsScreen.kt` conserva las páginas de ajustes. You guarda el lugar y la búsqueda al volver de una página.
- El perfil fija el ReplayGain de partida y, desde la dev52, pliega «Advanced» en Essential.

## Notas del paso 8 para los siguientes

- Las filas y hojas de ajustes son comunes (`SettingsRows.kt`: `SettingRow`, `SettingSwitch`, `ChoiceSheet`). Las páginas están en `SettingsPages.kt`, `Outputs.kt`, `SettingsSources.kt` (Storage) y `LyricsScreens.kt`.
- Paso 9: la página del DAC se abre desde «… settings» en Sound & outputs y el ecualizador desde «Equalizer»; el reloj del DAC está también en Advanced.
- Cada entrada del buscador de ajustes tiene prueba (`settingsSearchLeadsToEachOption`): si se mueve una opción, hay que actualizarla.

## Notas del paso 9 para los siguientes

- El ecualizador está en `EqualizerScreen.kt` y la página del DAC en `Outputs.kt`; `ActionRow` y `OptionTabs` (`SettingsRows.kt`) son comunes.
- La búsqueda de AutoEQ (`AutoEqPage`) no se tocó: es del paso 13.

## Notas del paso 10 para los siguientes

- Sources, la página de cada fuente y la hoja «Add a source» están en `SourcesScreen.kt`; la de Tidal, en `TidalSettings.kt`. `SettingsSources.kt` quedó con Storage y el selector de carpeta de Dropbox.
- Paso 12: la nube (`cloudCircles`, `HomeScreen.kt`) siempre entra en su cuadro; el asistente la comparte.
- Paso 13, pantallas sin prototipo: inicio de sesión de Tidal (web y código), conectar servidor (Navidrome/Subsonic, Jellyfin, Plex), agregar carpeta de red y elegirla, elegir carpeta de Dropbox, diálogo de descarga, reglas de copia y elegir copia, búsqueda de AutoEQ y prueba de salida directa. Además, las de `05-fidelidad.md` §14 que falten.

## Notas del paso 11 para los siguientes

- La página de una playlist, *Liked songs* y sus hojas están en `PlaylistScreens.kt`; la hoja de importar y su estado, en `PlaylistImport.kt`. `Page.Import` ya no existe: un enlace compartido llega por `LibraryJump.IMPORT`.
- `Banner` acepta `below` (varias acciones), `PrimaryButton` acepta `onLongClick`, `RenameField` sirve para otros nombres y `KeyboardSpace` deja libre el teclado al final de una hoja.
- Una lista que carga con esqueleto no debe compartir con él la posición guardada: se pierde al volver. Desde la dev57, álbum y artista dan al esqueleto una posición propia.
- Paso 13, además de lo anotado en el paso 10: editor de playlist, agregar canciones, actualizar desde el enlace y vincular una canción a mano. En las tres primeras solo se cambiaron las piezas que el prototipo sí tiene.
- Diferencias que quedan: el total de canciones cuenta las que faltan (el prototipo no); *Liked songs* sin ⋮ ni asa; el asa queda unos 3 dp más abajo; el campo del enlace lleva «Paste» y su texto de ejemplo se ve algo más oscuro; la fila ya no dice el álbum (está en «Go to album»); en español a 360 dp y con cuatro botones, *Shuffle* queda solo con el ícono.
- Sin captura: el diálogo «Search your library»; en las pruebas, los diálogos antiguos con campo de texto no terminan de dibujarse.

## Notas del paso 12 para los siguientes

- Todo el asistente y la tarjeta «Finish setting up» de Inicio están en `Setup.kt`; saltar, retomar y repetir, en `UiSettings` (`openSetup`, `resumeSetup`, `pauseSetup`, `finishSetup`).
- Las páginas para conectar una fuente se abren dentro del asistente y vuelven al paso Fuentes. Lo que el paso 13 cambie en ellas se ve también ahí; su cabecera dice «You › Settings» aunque se abran desde el asistente.
- Parámetros opcionales nuevos: `AmbientBackground` (`tones`), `SourceCloud` (`grow`), `Chip` (`iconSize`, `gap`), `RowIcon` (`background`) y `PaletteSwatch` (`dot`).
- Diferencias que quedan: Inicio tras saltar conserva el vacío del paso 1 bajo la tarjeta; las tarjetas de color son unos 2 dp más bajas; Tidal, servidor y carpeta de red abren sus páginas y no las hojas del prototipo. Las demás están en D-276.

## Notas del paso 13 para los siguientes

- Hecho en tres partes, en una sola entrega (dev59). Comparaciones en `fidelidad/comparaciones/paso-13/` (`13a`, `13b` y `13c`); en este paso mandan las láminas de `fidelidad/propuestas/paso-13/`.
- **Conectar fuentes:** `ConnectSheets.kt` (hojas de servidor, Plex, carpeta de red y Dropbox), `TidalSettings.kt` y `SettingsServers.kt`. Lo escrito se recuerda si se cierra la hoja, menos la clave, que nunca se guarda.
- **Copias, descargas y playlists:** `CopyRules.kt`, `DownloadUi.kt`, `PlaylistEditing.kt` y `FolderPage` (`LibraryScreen.kt`).
- **Herramientas y letras:** `EqualizerScreen.kt` (AutoEQ), `SettingsDirectProbe.kt`, `DirectProbeText.kt` (traduce al mostrar; el informe sigue en español), `SettingsPages.kt` (diagnóstico) y `LyricsScreens.kt`.
- Piezas nuevas que se pueden reutilizar: `LongSheet`, `ListSheet`, `SheetSwitch`, `KeyboardPage`, `FormField`, `FormArea`, `ButtonPair`, `SheetButton`, `RadioMark`, `TickMark`, `glassSlice` y `Modifier.dimmed`.
- En pantalla baja, la explicación de Sincronizar se desplaza con las líneas. Las diferencias con las láminas están en D-278.
- **Para el paso 14:** ninguna pantalla completa conserva el diseño anterior. Quedan el chip «Tidal · By network» de Search (`RuleChip`), los enlaces `TextAction` del panel de letras, las páginas de letras en tableta (sin menú lateral y a todo el ancho) y el teclado en los campos de nombre de los pasos 8 a 10.

## Notas del paso 14 (último)

- Comparaciones en `fidelidad/comparaciones/paso-14/`: `14a` tableta (con el prototipo, salvo `14a-10` y `14a-11`), `14b` bordes de 699 y 700 dp y teléfono en horizontal, `14c` teléfono antes y ahora.
- **Ancho de tableta:** `WIDE` (700 dp), `LocalWide` e `isWide()` (`RootScreen.kt`); lo decide la raíz al medir la ventana, no la configuración. `Modifier.sideInsets()` deja libre la cámara y los tres botones a un lado.
- **Aviso en tableta:** `SnackOverlay(wide)`: sobre el minirreproductor (552 de ancho), al centro en Reproduciendo (560 como mucho) o dentro de la hoja abierta.
- **Filtro de Library:** en tableta va en la hoja común; en el teléfono sigue en la suya (`FilterOptions` es común a las dos).
- **Poco alto:** con el teclado en horizontal, Editar letra y «Add songs» pasan sus botones debajo del campo. Reproduciendo muestra los controles; Lyrics, Up next y Sound quedan más abajo.
- **Inventario:** las 85 funciones de `inventario-F13.md` siguen en la app. Las que cambiaron de lugar están en el comentario del paso 14 en el PR 8.
- **Pruebas:** `TabletTest` (23) y 56 más de capturas. En horizontal, los pasos de `FidelityShotsTest` se desplazan hasta lo que buscan (`land`, `reach`). Las capturas de una corrida pesan 2,1 GB y el paso tarda unos 28 minutos.
- Sin comprobar en un equipo real: teclado, cámara, gestos, girar el teléfono en uso, TalkBack, una tableta y el audio.

## Encontrado en lo ya aprobado (sin tocar)

- **Library › Folders:** mostraba el identificador interno de la cuenta de Dropbox y la dirección de Android de la carpeta del teléfono. Corregido en la dev57, con prueba, por pedido del usuario.
- **Álbum y artista (paso 3): perdían el lugar al volver con Atrás** (D-134). Corregido en la dev57, con pruebas (`albumKeepsItsPlace`, `artistKeepsItsPlace`), por pedido del usuario.
- **Calidad de una descarga en inglés:** las copias de una playlist la mostraban en español. Corregido en la dev56 (paso 11).
- **Portada del minirreproductor:** quedaba la de la canción anterior. Corregido en la dev47, con prueba (`ArtImageTest`), por pedido del usuario.
- **«Filter and sort» en el teléfono (paso 2):** el velo oscuro no cubre la franja de la barra de estado. Sin tocar.

## Encontrado fuera del paso 4 (sin tocar)

- La búsqueda de letras dice «SINCRONIZADA» y «SIN TIEMPOS» con la app en inglés. Corregido en la dev59.
- El origen de una letra en la biblioteca («Del archivo», «Tuya») está fijo en español.
- Las descripciones de TalkBack de los controles de reproducción están fijas en inglés (ya era así).
- CI: el paso de capturas puede terminar sin generar `capturas-fidelidad` (pasó en `d8c51fd`, probablemente por la caché de Gradle). `FidelityComponentShotsTest` no corre en el CI.
- Capturas que cambian entre corridas: Inicio (*Recently added* y *Rediscover*), `lib-tidal`, `search-tidal`, `search-norecents` (a veces con el fondo del otro tema), el cursor de Search, las horas y You en tableta.
- La ruta puede decir bit-perfect aunque el DAC no haya confirmado la frecuencia (`confirmedRate == 0`); es del motor.
- El motor da «Lossless, processed» también a archivos con pérdida (MP3 con ecualizador).
- La nota «Digital volume stays untouched when possible» sale bajo el volumen de un equipo de la red y bajo «Android al X %».
- El chip usa el ícono de teléfono para el altavoz (el prototipo, un altavoz); la franja no marca ningún paso con «Mixed by Android».
- Textos con rutas viejas de Ajustes: `td_expired`, `cr_by_network_settings`, `setup_sound_more`, `info_why_settings`, `lib_copy_order_hint`.
- La hoja del códec Bluetooth usa coma decimal en inglés y «adaptive» queda en el idioma del primer uso; la cuenta de MQA no separa miles. `selectorMenu` (`UiSettings`) ya no se usa.
- CI: en la corrida de la dev53 las pruebas del motor tardaron 17 minutos (antes, 1); sin investigar.
- `captureSearch` no espera el fondo del tema en `search-norecents` ni las carátulas en el error de Tidal.
- La ruta de señal puede usar coma decimal en inglés y el volumen, guion en vez de signo menos. Los puntos de la curva no se alcanzan con TalkBack.
- Al reconectar Dropbox hay que volver a elegir la carpeta; si se elige otra, se crea una fuente nueva en vez de arreglar la que había.
- Errores de la biblioteca en español con la app en inglés (p. ej. «Tidal respondió 500 en albums»). En You, una fuente sin canciones que pide iniciar sesión muestra la marca interna en español.
- Al salir de la pestaña You y volver (por ejemplo, con «Go to album»), se pierde el lugar.
- Canciones que solo están en Tidal: Search muestra «FLAC 24/192» y Library no muestra calidad hasta que Tidal la informa; parece un valor provisional, sin confirmar.
- Storage usa coma decimal en inglés y los errores de las fuentes salen en español.
- El historial no muestra reproducciones de fuentes borradas.
- `rememberTidalImage` (`TidalScreens.kt`) conserva la ruta anterior hasta resolver la URL nueva; visto en el código, sin reproducir.

- Mensajes en español con la app en inglés: «No hay sesión guardada» (Dropbox), «el archivo» en el error de importar y «(copia)» al duplicar una playlist.
- La barra de calidades de una playlist cuenta las canciones de Tidal con la calidad de su catálogo, aunque la fila no la muestre hasta que Tidal la confirme.
- En tableta, el aviso de abajo ocupa todo el ancho y pasa sobre el menú lateral. Corregido en la dev60.
- Library pierde el lugar y la pestaña al cambiar de pestaña del menú y volver; visto en el código, sin comprobar.
- Los campos de nombre de los pasos 8 a 10 no dejan espacio para el teclado; hay que ver en el teléfono si tapa sus botones. Corregido en la dev60; falta verlo con un teclado real.
- Al ordenar una playlist (o en su editor), la lista no se desplaza sola al llegar al borde.
- También pierden el lugar al volver con Atrás: una carpeta dentro de Library › Folders, el historial y Search › «Ver todas las canciones» (comprobado con pruebas temporales en la dev57). No se probó el catálogo de Tidal, You ni la página principal de Search.
- En Folders, una fuente de Dropbox sin nombre propio repite el texto en el título y debajo; si es todo Dropbox, debajo dice solo el nombre de la cuenta y Sources, «cuenta · /».
- `quadDacCard` (`AppScreensTest`) falló una vez en local con toda la suite; pasó en las repeticiones y en el CI. Parece que busca la fila antes de que You termine de cargar.
- Con el asistente saltado y sin música, Inicio muestra la tarjeta «Finish setting up» y también «Run the setup assistant».
- Los nombres de los colores de reposo siguen en inglés con la app en español.
- `SubPage` no muestra el subtítulo salvo con `subtitleUnderHeader`: no se ven la explicación de AutoEQ (atribución y descarga de 850 KB) ni las de servidor, carpeta de red y salida directa. Corregido en la dev59 en esas páginas.
- Teclado: el editor de playlist, «Add songs», AutoEQ, letras, servidor y carpeta de red no le dejan espacio; puede tapar el botón principal. Hay que confirmarlo en el teléfono. Corregido en la dev59; falta verlo con un teclado real.
- La prueba de salida directa tiene los métodos, resultados y datos fijos en español (`DirectProbeRunner`). Corregido en la dev59 en la pantalla; el informe sigue en español.
- `cr_once` dice que una copia se fija tocándola en la playlist; desde el paso 11 está en el ⋮.
- Una carpeta, «Add songs» y vincular una canción pueden mostrar «Empty folder» o «No results» un instante antes de cargar.
- AutoEQ y la búsqueda de letras podrían mostrar un error un momento al escribir (atrapan la cancelación); visto en el código, sin reproducir. Corregido en la dev59.
- El chip «Tidal · By network» de Search conserva el estilo antiguo (`RuleChip`). Corregido en la dev60.
- Código sin uso: `QueueModeChip`, `SignalPathCard`, `VolumeSlider`, `ScreenTitle`, `RoundButton`, `OptionCard`, `SwitchLine` y `MonoPill`. Quitado en la dev60.
- Cerrar la hoja durante «Connecting…» puede dejar el servidor guardado sin escanear (biblioteca).
- Plex entrega códigos largos (unas 25 letras) porque se piden «fuertes»; en la hoja van más chicos.
- Algunos mensajes sobre la dirección de una carpeta de red salen solo en español. Un nombre `.home` no cuenta como red de casa y muestra el aviso de http.
- `bytes()` (`SettingsScreen.kt`) usa siempre coma decimal («1,3 GB» en inglés).
- Los círculos de opción de las hojas de Ajustes miden 60 en vez de 52. Corregido en la dev60.
- Editar o sincronizar letra: Atrás descarta lo no guardado, y lo escrito en Editar se pierde al ir a Sincronizar y volver (ya era así).
- Sincronizar letra: tras una pausa larga, «To the start» podría no reanudar la canción; un doble toque en «Save» podría volver dos páginas. Vistos en el código, sin reproducir.
- El informe de Diagnóstico y los registros siguen en español con la app en inglés. El bloque «Live» sale como una franja vacía si no hay datos.
- Pruebas: Robolectric puede fallar con «Class not found: java/nio/…» si dos hilos leen la primera imagen a la vez; `CopiesSheetsTest` lo evita leyendo una antes.
- Más código sin uso: `PillButton`, `NbCard`, `SectionLabel`, `Actions`, `AddButton`, `KindDot`, el `Banner` antiguo de `Components.kt` e importaciones en `Components`, `LibraryHome`, `Controls` y `Surfaces`. Quitado en la dev60, también `selectorMenu`.
- Entre unos 585 y 699 dp de ancho, el minirreproductor queda en 560; el CSS no pone máximo por debajo de 700.
- Código sin uso que queda: `megabytes`, `kindIcon`, `copyLine`, `CoverBadges`, `ButtonShape`, el `SearchField` antiguo de `HomeScreen.kt` y `FidelityComponentsPreview`.
- CI: el paso de capturas pasó de unos 19 a unos 28 minutos con las de tableta y horizontal.

## Pendiente de decidir

El usuario aprobó los pasos 1, 2 y 3 sin responder estos puntos; mientras no diga otra cosa, quedan como están:

- **Fondo sin nada en cola:** la app usa el color de reposo de la paleta; el prototipo mantiene el de la última portada.
- **Minirreproductor sin nada en cola:** se ve, con el aleatorio de toda la biblioteca; el prototipo lo oculta (D-264).
- **Margen de los estantes de Inicio:** pegados al borde izquierdo.
- **Cola (paso 4):** subir, bajar, quitar y elegir copia en las canciones que no se agregaron a mano quedan al mantener presionada la fila.
- **«Clear» de la cola (paso 4):** quita solo lo agregado a mano, como el prototipo; vaciar todo lo que sigue está en el ⋮.
- **Tamaño de las letras (paso 4):** 15/18 (grande 19/22); antes 22/26. El prototipo solo dibuja barras.
- ***Mark as instrumental* (paso 4):** está en el prototipo, pero la app no tiene esa función.
- **«Make it bit-perfect» (paso 5):** no cambia de salida; en el prototipo pasa al DAC. Con Bluetooth, «Choose another output» sí pasa al DAC, con *Undo*.
- **Crossfeed (paso 5):** el interruptor de la hoja enciende siempre en «Medium»; si estaba en otra intensidad, apagar y encender la pierde (ya era así).
- **Fila *Equalizer* (paso 5):** tocarla abre el ecualizador; en el prototipo lo enciende o apaga.
- **«N of 6 steps» (paso 5):** la app cuenta pasos (ecualizador y crossfeed son uno, *Processing*); la hoja del prototipo cuenta cambios y diría 2.
- **«Volume is on the … knob» (paso 5):** suena raro con un DAC sin perilla o con un nombre largo.
- **Límite de la búsqueda (paso 6):** 12 artistas, 30 álbumes y 300 canciones; «See all (N)» cuenta como mucho eso (ya era así).
- **Chips de Search y de Library (paso 6):** Search agrupa por tipo de fuente; Library, por fuente.
- **Fila de artista en Search (paso 6):** ya no dice cuántas canciones tiene, como en el prototipo.
- **Puntos del historial (paso 7):** muestran las fuentes que tienen la canción, como en Library; ya no de cuál sonó.
- **Música descargada (paso 7):** abre Library › Albums con «Available offline», como el prototipo (antes, Storage). Albums solo muestra álbumes completos; las canciones sueltas están en Songs.
- **Storage en You (paso 7):** sin «of 5 GB», porque las descargas no tienen límite.
- **Cuadrícula de salidas (paso 8):** tocar una salida hace sonar ahí; sus opciones, al mantener presionada o en «Options for each output». Con una salida por tipo, los grupos dejan media fila vacía.
- **⋮ en el catálogo de Tidal (paso 10):** no hay uno por canción (el prototipo no lo dibuja); mantener presionada abre la información. «Play next», «Up next» y playlist se hacen por álbum o mix.
- **Carpeta del teléfono (paso 10):** la app no la vigila; muestra cuándo se actualizó (el prototipo dice «Watching for new files»).
- **Nube con proporciones extremas (paso 10):** un círculo muy chico queda sin nombre; está en la lista de abajo.
- **Un ecualizador por salida (paso 9):** siempre está activo; el prototipo dibuja un interruptor.
- **DSD en el DAC (paso 9):** Automático, DoP y Nativo; el «PCM» del prototipo no existe.
- **Curva del ecualizador (paso 9):** un desplazamiento que empieza sobre ella mueve una banda y, si está apagado, lo enciende (ya era así).
- **Sin función todavía (paso 8):** «Download on Wi-Fi only» y filtro/dither se ven como «no disponible». No se agregaron opciones del prototipo que la app no tiene (apagar gapless, letra pequeña, calidad de soxr, límite de descargas y otras).
- **Clave de firma fija:** cada APK de GitHub sale con otra firma, así que hay que desinstalar para actualizar y se pierden los datos. Se propuso guardar una clave como secreto de GitHub; el usuario no ha respondido.
- **⋮ en *Liked songs* (paso 11):** el prototipo lo dibuja, con asa para ordenar. La app no ordena ni edita *Liked songs* y ahí no ofrece «a la cola» ni «a otra playlist».
- **Valores de Audiophile con DAC (paso 12):** el prototipo pone modo Exclusive, volumen en el DAC y DoP. La app no cambia el modo del DAC al elegir perfil (D-167, D-272): Exclusive quita el DAC a las otras apps y, en un DAC sin volumen por USB, «DAC only» deja el volumen fijo al máximo.
- **«Start over» (paso 12):** vuelve al principio sin borrar lo elegido; en el prototipo lo borra.
- **«Open Nimbeat when a USB DAC connects» (paso 12):** está en el prototipo, pero la app no tiene ese ajuste; lo pregunta Android.
- **Páginas de letras en tableta (paso 14):** buscar, editar y sincronizar quedan a todo el ancho y sin menú lateral, porque se abren sobre Reproduciendo. El prototipo no las dibuja.
- **Reproduciendo en un teléfono en horizontal (paso 14):** los controles se ven sin desplazar; Lyrics, Up next y Sound quedan más abajo. El prototipo no dibuja esa altura.
- **Interruptor del ecualizador (pasos 9 y 14):** a la derecha de la cabecera; en el prototipo queda a media cabecera por una regla general de su CSS.
