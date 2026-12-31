# Tú y Ajustes

**Qué hace:** la pestaña Tú muestra el perfil, las fuentes, la música descargada, el historial y los ajustes en nueve grupos con buscador (D-272, D-345).
**Se llega desde:** la pestaña Tú, o `Navigation.openSettings(página)` desde otra pantalla. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

En otros archivos del mapa: [Fuentes](fuentes-pantallas.md), [Sonido y salidas, y Ecualizador](sonido-y-salidas.md), [Letras](reproduciendo.md#letras).

## Pestaña Tú

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Orden de la pantalla | `YouScreen.kt` | `YouScreen` › `item(key = "profile")` | 121 |
| Los nueve grupos de ajustes | `YouScreen.kt` | `YouScreen` › `item(key = "groups")` | 156 |
| Una fila de la pantalla | `YouScreen.kt` | `YouRow` | 257-268 |
| Tarjeta de fuentes | `YouScreen.kt` | `SourcesCard` | 226-241 |
| Aviso para volver a iniciar sesión | `YouScreen.kt` | `SignInAgain`, `reconnect` | 199-203, 187-196 |
| Línea del perfil y hoja «Tu perfil» | `YouScreen.kt` | `ProfileLine`, `ProfileSheet`, `ProfileCard` | 207-222, 272-289, 293-310 |
| Resultados y palabras del buscador de ajustes | `SettingsScreen.kt` | `settingsIndex` | 106-190 |

## Reproducción

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SettingsPages.kt` | `PlaybackPage` | 65-116 |
| Reproducción sin pausas (solo informa) | `SettingsPages.kt` | `PlaybackPage` › `R.string.pb_gapless` | 73 |
| Qué copia suena | `SettingsPages.kt` | `PlaybackPage` › `R.string.pb_copy)` | 77 |
| → dónde se guarda y qué hace | `library/Library.kt` | `preferQuality`, `copyOrder` | 684-686, 619-636 |
| ReplayGain | `SettingsPages.kt` | `ReplayGainSheet` | 124-133 |
| Ganancia de canciones sin etiquetas | `SettingsPages.kt` | `UNTAGGED_DB` | 118 |
| → dónde se guarda y qué hace | `Player.kt` | `changeReplayGain`, `replayGainFor` | 3531-3537, 3562-3575 |
| Evitar saturación | `SettingsPages.kt` | `PlaybackPage` › `R.string.pb_rg_avoid_clip` | 92 |
| Si suena otra app | `SettingsPages.kt` | `PlaybackPage` › `R.string.pb_other_apps` | 94 |
| Retomar tras una llamada, y pausar al desconectar | `SettingsPages.kt` | `PlaybackPage` › `R.string.pb_resume_call`, `PlaybackPage` › `R.string.pb_pause_unplug` | 102, 103 |
| → dónde se guardan y qué hacen | `Player.kt` | `changePauseOnOtherApp`, `onFocusChange`, `noisy` | 1208, 1470-1503, 3653-3668 |
| Pausa larga: opciones de minutos | `Player.kt` | `LONG_PAUSE_OPTIONS`, `setLongPause` | 3789, 1201-1206 |

## Biblioteca

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SettingsPages.kt` | `LibrarySettingsPage` | 138-227 |
| Artistas según (álbum o canción) | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_artists_from` | 163 |
| Al abrir Nimbeat | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_on_open` | 171 |
| → dónde se guardan | `UiSettings.kt` | `changeArtistsPerTrack`, `changeOpenLastLibrary` | 179-182, 154-157 |
| Canciones en varias fuentes (unir o mostrar todas) | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_duplicates` | 178 |
| → dónde se guarda y qué hace | `library/Library.kt` | `mergeDuplicates`, `regroupNow` | 169-175, 566-576 |
| Buscar MQA en segundo plano | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_mqa_switch` | 187 |
| → qué hace | `MqaScan.kt` | `MqaScan` | 38-165 |
| Imágenes de artistas de internet | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_search_online` | 189 |
| Buscar las imágenes de nuevo | `SettingsPages.kt` | `ArtistImagesSheet` | 233-250 |
| Artistas sin foto (último álbum o mosaico) | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.lib_artist_image)` | 198 |
| Clave de fanart.tv | `SettingsPages.kt` | `FanartSheet` | 254-268 |
| → dónde se guardan y qué hacen | `library/Library.kt` | `artistWebEnabled`, `refreshArtistImages`, `fanartKey` | 437-443, 455-498, 448-452 |
| Guardar y borrar el historial | `SettingsPages.kt` | `LibrarySettingsPage` › `R.string.history_keep`, `LibrarySettingsPage` › `R.string.lib_history_clear` | 213, 215 |

## Almacenamiento

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SettingsSources.kt` | `StoragePage` | 58-118 |
| Límite de la caché: tamaños que se ofrecen | `SettingsSources.kt` | `CACHE_OPTIONS` | 55 |
| Descargas: espacio, avance y convertir todas | `SettingsSources.kt` | `DownloadsSheet` | 122-147 |
| Vaciar caché | `SettingsSources.kt` | `StoragePage` › `R.string.storage_clear_cache` | 94 |
| Calidad de las descargas | `SettingsSources.kt` | `StoragePage` › `R.string.storage_quality` | 102 |
| Descargar solo con Wi-Fi (fila apagada: falta hacerla) | `SettingsSources.kt` | `StoragePage` › `R.string.storage_wifi_only` | 114 |
| → dónde se guardan | `library/Library.kt` | `streamCacheLimitMb`, `downloadQuality` | 242-248, 225-227 |

## Apariencia e idioma

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SettingsPages.kt` | `AppearancePage` | 284-314 |
| Tema | `SettingsPages.kt` | `AppearancePage` › `ThemeMode.entries` | 288 |
| Color según la portada | `SettingsPages.kt` | `AppearancePage` › `R.string.cover_color_switch` | 298 |
| Color de reposo | `SettingsPages.kt` | `PaletteSwatch` | 318-333 |
| Idioma | `SettingsPages.kt` | `appLanguage`, `LanguageRow` | 344-362, 366-370 |
| → dónde se guardan | `UiSettings.kt` | `changeThemeMode`, `changeCoverColor`, `setPalette` | 142-146, 148-152, 164-168 |

## Permisos

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `Permissions.kt` | `PermissionsPage` | 248-251 |
| La lista: qué dice cada permiso y qué abre | `Permissions.kt` | `PermissionList`, `PermissionRow` | 200-244, 180-196 |
| Cómo está cada uno, sin preguntar | `Permissions.kt` | `Permissions`, `battery`, `folder` | 61-141, 108-112, 115-127 |
| Pedir un permiso desde cualquier pantalla | `Permissions.kt` | `rememberAsk`, `Ask` | 161-176, 149 |
| Qué se ofrece después de contestar | `Permissions.kt` | `noteAnswer`, `blocked` | 84-88, 73 |
| La hoja que sale una sola vez, y cuándo | `Permissions.kt` | `PermissionsOnce`, `missing` | 265-275, 133-136 |
| Las notificaciones al descargar | `nimbeat/MainActivity.kt` | `askNotificationsForDownloads` | 63-73 |

## Avanzado, Diagnóstico y Acerca de

| Opción | Archivo | Símbolo | Línea |
|---|---|---|---|
| Página Avanzado (sale plegada en el perfil Esencial) | `SettingsPages.kt` | `AdvancedPage` | 379-406 |
| Hoja de remuestreo | `SettingsPages.kt` | `ResamplingSheet` | 410-419 |
| Reloj del DAC | `SettingsPages.kt` | `DacClockRow` | 423-441 |
| Quad DAC de LG | `Outputs.kt` | `QuadDacRow` | 743-748 |
| Página Diagnóstico e informe | `SettingsPages.kt` | `DiagnosticsPage`, `LogCard` | 446-481, 485-493 |
| Prueba de los bloques de Tidal (solo con la cuenta conectada) | `SettingsPages.kt` | `DiagnosticsPage` › `R.string.diag_blocks)` | 476 |
| Qué dice el informe | `Player.kt` | `report` | 3735-3761 |
| Copiar y compartir el informe | `nimbeat/MainActivity.kt` | `copyReport`, `shareReport` | 127-129, 145-150 |
| Prueba de salida directa (pantalla) | `SettingsDirectProbe.kt` | `DirectProbePage`, `AttemptRow` | 44-89, 105-131 |
| Prueba de salida directa (qué prueba y cómo decide) | `DirectProbeRunner.kt` | `DirectProbeRunner`, `judge` | 40-218, 173-192 |
| Traducción de los textos de esa prueba | `DirectProbeText.kt` | `DirectProbeText` | 11-109 |
| Página Acerca de | `SettingsPages.kt` | `AboutPage` | 507-529 |
| Lista de licencias | `SettingsPages.kt` | `licenses` | 544-552 |
| Número de versión | `app/build.gradle.kts` | `versionCode =`, `versionName =` | 38, 39 |

## Piezas de las páginas de ajustes

| Pieza | Archivo | Símbolo | Línea |
|---|---|---|---|
| Página con cabecera | `SettingsSources.kt` | `SubPage` | 35-51 |
| Fila que abre algo, con su valor | `SettingsRows.kt` | `SettingRow` | 52-65 |
| Fila con interruptor | `SettingsRows.kt` | `SettingSwitch` | 86-105 |
| Fila que hace algo | `SettingsRows.kt` | `ActionRow` | 109-124 |
| Opciones en píldora | `SettingsRows.kt` | `OptionTabs` | 131-145 |
| Hoja para elegir una opción | `SettingsRows.kt` | `ChoiceSheet`, `Choices`, `Choice` | 152-158, 162-170, 148 |
| Hojas que explican o piden confirmar | `SettingsRows.kt` | `InfoSheet`, `ConfirmSheet`, `SheetText`, `SheetFact` | 178-181, 194-202, 174, 185-190 |
| Campo de texto en una hoja | `SettingsPages.kt` | `SheetField` | 272-279 |
| Números y tamaños («4.318», «1,2 GB») | `SettingsScreen.kt` | `thousands`, `bytes` | 193, 195-198 |

## Cómo agregar una opción

1. Guarda el valor donde se usa: `UiSettings.kt` si es de la interfaz, `Library.kt` si es de la biblioteca o `Player.kt` si es de la reproducción. Copia el patrón de una opción parecida.
2. Agrega la fila en su página con `SettingRow` o `SettingSwitch`, con una explicación de una línea (D-172).
3. Agrega sus textos en los dos `strings.xml`.
4. Agrégala en `settingsIndex` con palabras en español y en inglés, para que el buscador la encuentre.

## Cómo agregar una página

1. Agrega su caso en `SettingsPage` y en `SettingsHost` (los dos en `SettingsScreen.kt`).
2. Escríbela con `SubPage` y ábrela con `open(SettingsPage.Nueva)`.

## Antes de tocar

- No se quita ninguna opción que ya existe (D-171) y no se anuncian funciones futuras (D-173).
- El perfil no esconde nada: en Esencial, Avanzado sale plegado y el buscador lo abre desplegado.
- **Cómo comprobarlo:** `AppScreensTest.kt`, `ToolsPagesTest.kt`, `DirectProbeTextTest.kt`, `PermissionsTest.kt`, `MainActivityTest.kt` y las capturas de `FidelityShotsTest.kt`.
