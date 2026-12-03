# Fase 1b: pruebas en el Samsung S24 con el FiiO Q11

**Nimbeat 0.1.0-dev2** agrega la cola, el gapless (sin pausa entre pistas), el seek (adelantar y retroceder) y la pausa. Se instala encima de la 0.1.0-dev1.

La reproducción con la pantalla apagada o la app en segundo plano llega en la 1d: por ahora deja la app abierta.

## Antes de empezar

1. Instala `nimbeat-0.1.0-dev2.apk` encima de la versión anterior.
2. Ten en el teléfono una carpeta con un **álbum gapless**: un disco en vivo, una ópera o un álbum conceptual donde las pistas pasan de una a otra sin silencio. Sirven FLAC u otros formatos.
3. Mejor aún si tienes también una carpeta con pistas de **distintas frecuencias** mezcladas (por ejemplo 16/44,1 y 24/96), y un DSF.

## Prueba 1: cola desde una carpeta

1. Toca **Carpeta** y elige la carpeta del álbum (o una carpeta con varias subcarpetas). Android pide permiso para leerla.
2. La cola aparece abajo, ordenada por carpeta y por número de pista. Debe empezar a sonar la primera.
3. Toca otra pista de la cola: debe saltar a ella. Prueba **siguiente** y **anterior**. Anterior, después de 3 segundos de pista, vuelve al principio de la misma.

## Prueba 2: gapless (lo más importante)

1. En **Exclusivo**, con el álbum gapless, ve casi al final de una pista arrastrando la barra y escucha el paso a la siguiente. **No debe haber ningún silencio ni clic.**
2. Debajo de los botones debe decir "La siguiente pista se encadena sin pausa (gapless)". En el registro aparece "Gapless → pista N".
3. Repite en **Compartido**.
4. Con la carpeta de frecuencias mezcladas: en el paso de 44,1 a 96 kHz debe decir "la salida se reabre entre ambas". Es normal un silencio breve ahí: el DAC cambia de frecuencia. La ruta de señal debe mostrar la frecuencia nueva.

## Prueba 3: seek y pausa

1. Arrastra la barra a distintos puntos de una pista, hacia adelante y hacia atrás. Debe saltar casi al instante y sin chasquidos fuertes.
2. Toca **pausa** y **reproducir** varias veces. El audio debe bajar y volver suave, sin clic.
3. En pausa, el Q11 debe seguir mostrando la frecuencia (la salida queda abierta).
4. Con un **DSF**: seek y pausa también deben funcionar. En DSD la pausa es un corte seco, sin rampa: es normal.

## Prueba 4: cambios con la música sonando

1. Cambia de salida (Exclusivo ↔ Sistema) con un tema sonando: debe seguir desde el mismo punto por la salida nueva.
2. Elige otra carpeta con un tema sonando: la cola se reemplaza y empieza la nueva.
3. Toca rápido siguiente, siguiente, anterior. La app no debe cerrarse ni quedar trabada.

## Prueba 5 (dev3): MP3/OGG cortados en Compartido

En Compartido aparece **Bits hacia Android (prueba)**. Al cambiarlo, la pista vuelve a empezar en el mismo punto.

1. Con un **MP3**, escucha unos 20 s con **Auto**, luego con **16**, **24** y **32**. Anota con cuál se corta.
2. Con un **FLAC de 16 bit / 44,1 kHz**, prueba **24**. Si se corta, el problema es Android a 24 bit con 44,1 kHz, no el MP3.
3. Con un **FLAC de 24 bit / 96 kHz**, prueba **24** y **32**.

## Enviar los resultados

Toca **Copiar informe** y pégalo en el chat. Cuéntame sobre todo cómo sonó el paso entre pistas del álbum gapless y si escuchaste clics en el seek o la pausa.
