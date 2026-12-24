# Pantallas de Fuentes

**Qué hace:** ver el estado de cada fuente, agregar una, volver a iniciar sesión, configurarla y quitarla.
**Se llega desde:** Tú › Fuentes, la línea de estado y la nube de Inicio, y el asistente. Ruta base: `app/src/main/java/app/nimbeat/ui/`.

La conexión y la lectura de cada servicio están en [Fuentes: conexión y lectura](fuentes-datos.md).

## Página Fuentes

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SourcesScreen.kt` | `SourcesPage` | 181-269 |
| Nube y nota de lo que se repite | `SourcesScreen.kt` | `CloudCard` | 282-289 |
| Fila de una fuente | `SourcesScreen.kt` | `SourceListRow` | 293-307 |
| Texto y tono del estado de una fuente | `SourcesScreen.kt` | `sourceStatus`, `updatedText`, `ago` | 118-131, 148-164, 136-144 |
| Cuándo pide volver a iniciar sesión | `SourcesScreen.kt` | `needsReconnect`, `signedOut` | 167-178, 133 |
| Avisos de fuentes con problemas | `SourcesScreen.kt` | `SourceProblem` | 322-341 |
| Aviso de lo que se está actualizando | `SourcesScreen.kt` | `UpdatingBanner`, `scanText` | 347-356, 359-367 |
| Nombre y tipo que se muestran | `SourcesScreen.kt` | `sourceTitle`, `sourceKindLine`, `sourceNames` | 90-95, 98-108, 272-278 |
| Hoja «Agregar una fuente» | `SourcesScreen.kt` | `AddSourceSheet` | 381-391 |

## Página de una fuente

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página | `SourcesScreen.kt` | `SourcePage` | 411-480 |
| Tarjeta de arriba | `SourcesScreen.kt` | `SourceCard` | 484-494 |
| Cambiar el nombre | `SourcesScreen.kt` | `NameSheet` | 512-523 |
| Organizar por etiquetas o carpetas | `SourcesScreen.kt` | `OrganizeSheet`, `OrganizeExample` | 527-539, 543-555 |
| Portada: de la carpeta o del archivo | `SourcesScreen.kt` | `CoverSheet` | 558-562 |
| Ubicación | `SourcesScreen.kt` | `LocationSheet`, `locationOf` | 569-574, 565 |
| Probar la conexión | `SourcesScreen.kt` | `SourcePage` › `library.testConnection` | 462 |
| Quitar la fuente | `SourcesScreen.kt` | `RemoveSource` | 498-508 |
| → qué hacen en la biblioteca | `library/Library.kt` | `setLabel`, `setOrganizeBy`, `setCoverFrom`, `testConnection`, `remove` | 688, 542-546, 549-555, 361-364, 399-421 |

## Hojas para conectar

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Qué hoja abre cada tipo de fuente | `ConnectSheets.kt` | `Connect.open` | 89-98 |
| Lo escrito que se recuerda al cerrar a medias (nunca la clave) | `ConnectSheets.kt` | `ConnectDrafts` | 70-85 |
| Servidor: Navidrome/Subsonic, Jellyfin o Plex | `SettingsServers.kt` | `ServerSheet` | 96-149 |
| Inicio de sesión de Plex con código | `SettingsServers.kt` | `PlexLogin` | 162-265 |
| Carpeta de red: SMB, SFTP, FTP o WebDAV | `SettingsServers.kt` | `NetworkSheet` | 289-391 |
| Tipos que se ofrecen | `SettingsServers.kt` | `SERVER_KINDS`, `NET_KINDS` | 68, 69 |
| Ejemplos y ayudas de cada tipo | `SettingsServers.kt` | `serverHint`, `serverHelp`, `netHint`, `netHelp` | 82-86, 88-92, 267-272, 274-279 |
| Mensajes cuando no conecta | `SettingsServers.kt` | `connectError` | 72-80 |
| Aviso de http sin cifrar | `SettingsServers.kt` | `HttpWarning`, `looksLocal` | 152, 394-399 |
| Elegir la carpeta de música | `ConnectSheets.kt` | `FolderPicker`, `FolderCard` | 163-195, 199-209 |
| Elegir la carpeta de Dropbox | `ConnectSheets.kt` | `DropboxFolderSheet` | 219-251 |
| Avisos durante la conexión con Dropbox | `SourcesScreen.kt` | `DropboxLogin` | 371-377 |
| Vuelta del navegador de Dropbox | `DropboxRedirectActivity.kt` | `DropboxRedirectActivity` | 8-16 |

## Tidal

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| La página de Tidal | `TidalSettings.kt` | `TidalSettingsPage` | 81-168 |
| Calidad con Wi-Fi y con datos | `TidalSettings.kt` | `TidalQualitySheet` | 172-186 |
| Qué entra a la biblioteca | `TidalSettings.kt` | `WhatEntersSheet` | 190-201 |
| Al seguir un artista | `TidalSettings.kt` | `TidalSettingsPage` › `R.string.ts_on_follow` | 132 |
| Cuenta y cerrar sesión | `TidalSettings.kt` | `TidalAccountSheet` | 205-219 |
| Me gusta en las dos direcciones (registro) | `TidalSettings.kt` | `TwoWaySheet`, `ChangeLine` | 223-231, 248-264 |
| Preferir mi copia o la de Tidal | `TidalSettings.kt` | `TidalSettingsPage` › `R.string.ts_if_owned` | 148 |
| Lo que no se sincronizó | `TidalSettings.kt` | `SyncIssuesSheet` | 235-243 |
| Hoja «Conectar Tidal»: web o código | `TidalSettings.kt` | `TidalConnectSheet` | 273-291 |
| Inicio de sesión en la página web | `TidalSettings.kt` | `TidalWebPage`, `LoginWebView` | 298-337, 341-380 |
| Inicio de sesión con código | `TidalSettings.kt` | `DeviceCodeLogin` | 387-432 |

## Antes de tocar

- El asistente usa estas mismas hojas y avisos: comprueba los dos sitios.
- Las hojas de conectar se abren con `Connect`, nunca como página (D-277).
- La clave nunca se guarda en los borradores ni en un texto visible; los accesos van cifrados en `Credentials.kt` (D-84).
- Sin las claves de Tidal al compilar, Tidal sale desactivado (D-132).
- **Cómo comprobarlo:** `SourcesTest.kt`, `ConnectSheetsTest.kt` y las capturas de `FidelityShotsTest.kt`.
