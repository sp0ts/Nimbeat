# Pruebas de la dev38 · Ajustes de servidores y carpetas de red, ahorro de datos y letras centradas

Instala `nimbeat-0.1.0-dev38.apk` encima de la dev37. La base de datos no cambia: tu biblioteca, playlists y ajustes se conservan.

Necesitas al menos un servidor (Navidrome o Jellyfin; Plex sirve para la parte de bibliotecas y reproducciones) y, si puedes, una carpeta de red (SMB o FTP) de tu casa. Para la parte de datos móviles, apaga el Wi-Fi del teléfono cuando se indique.

## 1. Ajustes de cada servidor (D-146)

Abre **Ajustes › Fuentes y cuentas** y toca tu servidor. Debajo del nombre aparecen las tarjetas nuevas.

### Calidad

1. En **Calidad**, deja **Con Wi-Fi: Original** y pon **Con datos móviles: 192**.
2. Con Wi-Fi, reproduce una canción FLAC del servidor. En la ruta de señal debe decir **FLAC** con su frecuencia y bits (el original).
3. Apaga el Wi-Fi (datos móviles) y reproduce **otra** canción FLAC del mismo servidor que no hayas escuchado. Tarda un par de segundos más en empezar (baja la versión convertida entera) y en la ruta de señal debe decir **Opus** (o **MP3** si tu servidor no convierte a Opus), unos 192 kbps.
4. Vuelve a la canción del paso 2 con datos: como el original ya quedó entero en la caché, suena el **FLAC** (no gasta datos).
5. Pon **Con Wi-Fi: 128**, con Wi-Fi: suena convertida también. Vuelve a **Original** al terminar.
6. Descarga una canción con datos y calidad 192: la descarga debe ser el **FLAC original** (míralo en la información de la canción, manteniéndola presionada).
7. En un servidor Plex, la tarjeta dice que Plex entrega siempre el original.

### Me gusta

1. **Sincronizar me gusta** viene encendido. Toca **Actualizar** en la fuente: las canciones con estrella en Navidrome (o favoritas en Jellyfin) quedan con me gusta en Nimbeat. Las que ya tenías con me gusta en Nimbeat quedan marcadas en el servidor.
2. Pon me gusta a una canción del servidor en Nimbeat: en la web de Navidrome/Jellyfin debe aparecer con estrella/favorito al instante.
3. Quítale la estrella en la web y toca **Actualizar** en Nimbeat: el me gusta se quita.
4. Marca una con estrella en la web y actualiza: aparece con me gusta.
5. Sin conexión, pon me gusta a una canción del servidor; vuelve a conectarte y toca **Actualizar**: en el servidor debe quedar marcada.
6. Apaga **Sincronizar me gusta**: lo que marques ya no llega al servidor.

### Reproducciones y playlists

1. **Contar reproducciones** encendido: escucha una canción más de 30 segundos. En Navidrome debe subir su contador de reproducciones (o "Reproducido" en Jellyfin). Si tu Navidrome tiene Last.fm, debe aparecer allá.
2. Apaga **Copiar playlists del servidor**: las playlists del servidor desaparecen de Nimbeat (en el servidor siguen). Enciéndelo de nuevo: vuelven al terminar de actualizar.

### Bibliotecas del servidor

1. Si tu servidor tiene más de una biblioteca de música (por ejemplo "Música" y "Audiolibros"), aparecen con un interruptor cada una.
2. Apaga una y toca **Actualizar ahora**: sus canciones salen de Nimbeat. Enciéndela y actualiza: vuelven.
3. Si el servidor tiene una sola biblioteca, la tarjeta lo dice y se trae entera.

## 2. Carpetas de red: Solo con Wi-Fi (D-146)

1. Abre tu carpeta SMB o FTP en **Ajustes › Fuentes**. Si la dirección es de tu casa (192.168…, `nas.local`), **Solo con Wi-Fi** viene encendido.
2. Con datos móviles, toca **Actualizar**: no se escanea y dice "Solo con Wi-Fi: se actualiza al volver a una red Wi-Fi".
3. Con datos, reproduce una canción que esté en la carpeta de red **y** en otra fuente (teléfono o Dropbox): suena la otra copia. Una que solo esté en la carpeta de red no suena (pasa a la siguiente).
4. Vuelve al Wi-Fi: todo funciona como antes.

## 3. Datos móviles: ahorrar datos y preparar con Wi-Fi (D-147)

Están en **Ajustes › Reproducción › Datos móviles**, debajo de "Copia que suena".

### Preparar con Wi-Fi (encendido por defecto)

1. Con Wi-Fi, pon un álbum de Dropbox (o de un servidor) que no hayas escuchado y deja sonar la primera canción unos 20 segundos.
2. Apaga el Wi-Fi y pasa a la **segunda** y la **tercera** canción: deben empezar al instante, sin gastar datos (ya estaban en la caché).
3. La cuarta sí se baja con datos (o con la calidad de datos del servidor).

### Ahorrar datos (apagado por defecto)

1. Elige una canción que tengas en Dropbox en 24/96 **y** en Tidal. Con "Copia que suena: La de mejor calidad" y sin ahorrar, con datos suena la de Dropbox.
2. Enciende **Ahorrar datos** y vuelve a ponerla con datos: suena **Tidal** en su calidad para datos (Ajustes › Tidal). Si la tenías descargada o entera en la caché, suena esa.
3. Con un servidor con **Con datos móviles: 192** y la misma canción en Dropbox, con datos suena la del servidor convertida.
4. Mantén presionada la canción: en la información, la copia que dice **SUENA ESTA** sigue esta regla.
5. Vuelve al Wi-Fi: manda otra vez "Copia que suena".

## 4. Letras centradas (D-148)

1. Abre el panel de letras de una canción con letra sincronizada.
2. La línea que suena debe quedar **en el centro** de la pantalla, con las que vienen debajo a la vista.
3. Al principio de la canción la primera línea también queda al centro (con espacio arriba), y al final lo mismo con la última.
4. Desplaza a mano: deja de seguir. Tocando **Volver a la línea** (o 4 segundos sin tocar, como antes) vuelve a centrar.

## Qué mandarme

- Si algo de la calidad convertida no suena, el informe de **Ajustes › Diagnóstico** y qué servidor es (Navidrome, Jellyfin, versión).
- Si los me gusta no se reflejan en algún sentido, en cuál (Nimbeat → servidor o servidor → Nimbeat).
