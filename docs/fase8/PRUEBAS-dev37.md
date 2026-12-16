# Pruebas de la dev37 · MQA en segundo plano, Tidal sin me gusta, descargas sueltas e información

Instala `nimbeat-0.1.0-dev37.apk` encima de la dev36. La base de datos pasa sola a la versión 11 (agrega la tabla de lo agregado de Tidal sin me gusta): tu biblioteca, playlists y ajustes se conservan.

## 1. MQA sin reproducir (D-145)

Ya no hace falta escuchar 30 segundos. Después de cada escaneo (y 20 segundos después de abrir la app) Nimbeat revisa **en segundo plano** las canciones que faltan:

- Primero las del teléfono (4 a la vez), después las de la nube (3 a la vez).
- Las de la nube **solo con Wi-Fi**, y de cada una baja solo el comienzo (unos 2 MB más 12 segundos de audio) a un temporal que se borra enseguida.
- Se revisan FLAC, WAV y AIFF estéreo de 44,1 / 48 / 88,2 / 96 kHz. De la nube, solo los de 24 bit (ahí está casi todo el MQA). Tidal no se revisa.

**Pasos:**
1. Con Wi-Fi, abre **Ajustes › Biblioteca › MQA**. El interruptor **Revisar MQA al agregar canciones** viene encendido. Debajo dice "revisando… faltan N" y el número baja solo.
2. Déjalo trabajar (con tu biblioteca de Dropbox puede tardar un rato; sigue aunque navegues por la app). Al terminar dice **todo revisado** y cuántas **MQA encontradas**.
3. Si tienes archivos MQA (por ejemplo FLAC 24/48 o 24/44,1 de Tidal "Master" o de 2L), búscalos en la Biblioteca: deben tener la insignia **MQA** **sin haberlos reproducido**.
4. Agrega una carpeta nueva o sincroniza Dropbox: al terminar el escaneo, lo nuevo se revisa solo.
5. Con **datos móviles** (sin Wi-Fi): el conteo dice "faltan X de la nube: se revisan con Wi-Fi" y no gasta datos.
6. Apaga el interruptor: se detiene.

**Ya no existe la marca "dudoso".** Solo se marcan las MQA; las demás muestran su calidad (Hi-Res, CD, etc.) como siempre. En la ruta de señal la etapa se llama **MQA** y aparece solo si la canción lo es.

## 2. Agregar de Tidal sin me gusta (D-143)

1. En **Buscar**, escribe un artista que esté en Tidal. En **EN EL CATÁLOGO DE TIDAL**, cada canción tiene un **+** antes del corazón.
2. Toca **+** en una canción que no tengas: pasa a **✓** y queda en tu biblioteca. En la app de Tidal **no** debe aparecer como favorita.
3. Abre un álbum del catálogo: toca **Agregar a la biblioteca**. Debe decir "En tu biblioteca. En Tidal no se marcó nada." El corazón de al lado es aparte: marca el álbum como favorito en Tidal.
4. También puedes usar la burbuja de la portada del álbum y **Agregar todas a la biblioteca** en las listas.
5. Toca **Actualizar** en Tidal (o espera a la sincronización): lo agregado **sigue** en la biblioteca.
6. Quítalo (toca la ✓ o el botón del álbum): sale de la biblioteca. Si además tenía me gusta o estaba en una playlist, se queda.

## 3. Descargar una canción suelta e información (D-144)

1. En un álbum de Dropbox (o de un servidor), toca **⋮** en una canción: aparece **Descargar**. Tócalo: se descarga solo esa canción (con la notificación de la dev36).
2. Vuelve a **⋮**: ahora dice **Quitar descarga**.
3. **Mantén presionada** cualquier canción (en la Biblioteca o en Buscar): se abre su información.
   - **Etiquetas:** título, artista, álbum, artista del álbum, disco y pista, año, género, duración, ISRC, MusicBrainz, de dónde viene la letra.
   - **Por cada copia** (teléfono, Dropbox, Tidal, servidores): formato, frecuencia, bits, bitrate, tamaño, MQA, ruta (o id de Tidal), si está descargada y cuándo se agregó. Si hay varias copias, la que suena dice **SUENA ESTA**.
4. Lo mismo desde **⋮ › Información**.
5. Pruébalo con una canción de Tidal, una de Dropbox y una que tengas en dos fuentes.

## 4. Lo de antes sigue igual

Una pasada rápida: reproducir por el **Q11**, el **Quad DAC** del G7 y **Bluetooth**; las descargas de álbumes y los widgets de la dev36.

## Qué mandarme

- MQA: cuánto tardó en revisar tu biblioteca, cuántas encontró y si alguna está mal marcada (nombre de la canción).
- Tidal: si lo agregado con **+** se mantuvo después de sincronizar y si en tu cuenta de Tidal no apareció nada.
- Descargas sueltas e información: si funcionan en el S24 y el G7 y si falta algún dato que quieras ver.
