# Fase 2c: pruebas de streaming y descargas sin conexión

**Nimbeat 0.1.0-dev16** cambia cómo suena Dropbox:

- **Streaming por partes:** la canción empieza a sonar con el primer trozo, sin esperar a que baje entera. Sigue bajando mientras suena y al terminar queda en la caché.
- **Descargas sin conexión:** en cada álbum de Dropbox hay un botón **Descargar**. Las canciones descargadas suenan sin internet.
- **Almacenamiento:** una tarjeta nueva en la biblioteca muestra lo descargado y la caché de streaming, con su límite (1, 2, 5 o 10 GB) y **Vaciar caché**.

Se instala encima de la dev15. La biblioteca se conserva: la base de datos se actualiza sola al abrir. Si al abrir la biblioteca aparece vacía, avísame antes de volver a escanear.

Lo que más me interesa: **pruebas 1, 2 y 4**. Esta forma de leer de la nube no se pudo probar en un teléfono todavía.

## Prueba 1: empezar a sonar

1. En **Almacenamiento**, toca **Vaciar caché** (así nada está guardado de antes).
2. Reproduce un álbum de Dropbox que no hayas escuchado con la dev14 o dev15. Anota cuánto tarda en sonar:
   - un FLAC normal (16 bit / 44,1 kHz);
   - un hi-res (24 bit / 96 o 192 kHz);
   - un DSD (DSF o DFF), si tienes en Dropbox.
3. Con la dev14 un FLAC tardaba 1-1,5 s. Ahora debería ser parecido o menos, y casi igual con archivos grandes.
4. Escucha cada uno al menos un minuto: no debe haber cortes ni ruidos. Si hay cortes, anota el formato y si estabas con Wi-Fi o datos móviles.

## Prueba 2: adelantar (seek)

1. Con una canción de Dropbox recién empezada (que no esté en la caché), arrastra la barra cerca del final.
2. Debe sonar desde ahí en 1-2 s, sin esperar a que baje todo lo anterior.
3. Vuelve hacia el principio y salta a la mitad. Todo debe responder igual.
4. Hazlo también con un DSD y con un hi-res de 192 kHz.

## Prueba 3: gapless y pista siguiente

1. Reproduce un álbum en vivo o continuo (sin silencios entre pistas) desde Dropbox.
2. El paso entre pistas debe ser sin corte, como en la dev14.
3. En Exclusivo con el Q11 y en el modo normal.

## Prueba 4: descargar y escuchar sin conexión

1. Abre un álbum de Dropbox y toca **Descargar**. En **Almacenamiento** aparece el progreso ("Descargando…") y en el álbum "Sin conexión: X de N descargadas". Las canciones descargadas llevan **↓**.
2. Deja la app abierta hasta que termine. Por ahora **las descargas solo avanzan con la app abierta o reproduciendo**.
3. Activa el **modo avión**. Reproduce el álbum descargado: debe sonar entero, con seek y gapless.
4. Con el modo avión todavía puesto, reproduce un álbum **no** descargado: debe avisar "no se pudo descargar de la nube (¿sin conexión?)" sin colgarse.
5. Quita el modo avión. En el álbum toca **Quitar descarga**: el contador vuelve a 0 y en **Almacenamiento** baja el espacio.

## Prueba 5: caché de streaming

1. Escucha 2-3 canciones enteras de Dropbox. En **Almacenamiento**, "Caché de streaming" debe subir.
2. Con el modo avión, vuelve a reproducir una de esas canciones: debe sonar (está entera en la caché).
3. Cambia el límite a **1 GB** y luego a otro valor: debe quedar marcado el que elegiste, también al cerrar y abrir la app.
4. Toca **Vaciar caché**: debe bajar a 0 MB (o casi, si algo está sonando).

## Prueba 6: red lenta o que se corta

1. Reproduce una canción de Dropbox que no esté en la caché y, a los pocos segundos, activa el modo avión.
2. Lo que ya bajó sigue sonando. Cuando se acaba lo bajado, la canción se detiene con un error (a los ~20 s sin red). La app no debe cerrarse.
3. Quita el modo avión y vuelve a reproducir: debe sonar normal.

## Lo que me sirve que me mandes

- Tiempos de la prueba 1 (FLAC normal, hi-res y DSD).
- Si hubo cortes en alguna prueba, con el formato y el tipo de red.
- Si algo falló, una captura y el informe de la ruta de señal.
- Si todavía no lo mandaste: el texto de la dev15 al terminar el escaneo ("4300 archivos en X min · N lecturas a Dropbox, M MB").
