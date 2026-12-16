# Pruebas de la fase 6 · dev26

Instala `nimbeat-0.1.0-dev26.apk` encima de la dev25. La biblioteca se conserva: la base de datos se actualiza sola.

## 1. Fotos de artistas (el HTTP 503 de la dev25)

1. Ajustes › 02 Biblioteca › Imagen de los artistas: apaga y vuelve a activar **Buscar en internet**; eso inicia la búsqueda (solo revisa los artistas que aún no tienen foto).
2. Espera a que termine (unos 20 a 30 minutos la primera vez; la app debe quedar abierta).

**Qué debe pasar:** si MusicBrainz responde "saturado", Nimbeat espera y reintenta solo. Ya no se corta todo: los artistas que no pudo revisar aparecen como "N para después" y se buscan con **Buscar lo que falta**.

**Mándame:** el texto final (cuántos con foto, cuántos sin foto, cuántos para después) y cualquier foto equivocada con el nombre del artista.

## 2. Contador de artistas y nombre de la biblioteca

1. En Biblioteca, el resumen dice "N canciones · N álbumes · N artistas". La pestaña Artistas también muestra el total.
2. Ajustes › 01 Fuentes y cuentas › Dropbox › Opciones › **Nombre**: escribe otro nombre y toca Guardar. Debe verse en Inicio, en Biblioteca y en el selector. "Volver al original" lo deshace.

## 3. Playlists propias

1. Biblioteca › pestaña **Playlists** › **Nueva playlist**.
2. Agrega canciones desde el menú ⋮ de cualquier canción (**Agregar a playlist…**) y desde un álbum (**Agregar a playlist**).
3. En la playlist: Reproducir, Aleatorio, subir/bajar y quitar desde el menú ⋮, Cambiar nombre y Borrar.
4. **Me gusta** aparece como primera lista de la pestaña.

Lo que más me sirve: que al volver atrás desde una playlist o un álbum, la Biblioteca siga en la misma pestaña y en el mismo punto de la lista (antes volvía a Álbumes).

## 4. Importar un archivo M3U, PLS o CSV

- **Del teléfono:** Playlists › Importar › Elegir archivo.
- **De Dropbox:** Playlists › Importar › Buscar en Dropbox (busca `.m3u`, `.m3u8`, `.pls` y `.csv` dentro de tus carpetas de música).
- **CSV:** exporta una playlist de Spotify en exportify.net, o de Apple Music/Tidal/YouTube Music con TuneMyMusic o Soundiiz (opción "archivo CSV"), y elígelo con "Elegir archivo".

**Qué debe pasar:** se muestra el avance y al final "N de M canciones encontradas". Las que no estén en tu biblioteca quedan marcadas con **Vincular**: al tocarlo se busca en tu biblioteca y eliges la correcta. Las emparejadas "por parecido" dicen "revisa que sea la correcta".

**Mándame:** cuántas encontró de cuántas, y ejemplos de canciones que sí tienes y no encontró (o que emparejó mal).

## 5. Spotify (opcional)

Necesitas registrar tu propia app; es gratis y Nimbeat solo lee tus listas.

1. Entra a **developer.spotify.com/dashboard** con tu cuenta de Spotify y toca **Create app**.
2. Nombre y descripción: lo que quieras (por ejemplo "Nimbeat personal").
3. **Redirect URI:** escribe exactamente `nimbeat://spotify` y toca Add.
4. En "Which API/SDKs are you planning to use?" marca **Web API**. Acepta las condiciones y guarda.
5. En la app creada, abre **Settings** y copia el **Client ID**. No hace falta el Client Secret: no lo pegues en ningún lado.
6. En Nimbeat: Playlists › Importar › Spotify: pega el Client ID y toca **Conectar**. Se abre el navegador: acepta y vuelve a Nimbeat.
7. **Ver mis playlists**, marca las que quieras e **Importar**.

Notas: tu app queda en el nivel "Personal" de Spotify (hasta 5 usuarios, de sobra para ti). Las listas creadas por Spotify (Descubrimiento semanal, mixes) pueden no ser legibles por la API; las tuyas y las que sigues sí.

## 6. Tidal (opcional)

1. Entra a **developer.tidal.com/dashboard** con tu cuenta de Tidal y crea una app.
2. En la app, agrega como **Redirect URI** exactamente `nimbeat://tidal` y activa los permisos (scopes) de lectura: `user.read`, `collection.read` y `playlists.read`.
3. Copia el **Client ID** (no hace falta el Client Secret).
4. En Nimbeat: Playlists › Importar › Tidal: pega el Client ID, **Conectar**, acepta en el navegador y vuelve.
5. **Ver mis playlists**, marca e **Importar**.

Spotify y Tidal no los pude probar contra los servicios reales, solo contra servidores simulados. Si algo falla, copia el mensaje de error exacto que muestra la tarjeta (y si el navegador mostró algún error al conectar).

## 7. Copia que suena

Ajustes › 04 Reproducción › **Copia que suena**: con una canción que esté en el teléfono y en Dropbox con distinta calidad, prueba "La del teléfono" y "La de mejor calidad". La etapa Origen de la ruta de señal dice cuál sonó.
