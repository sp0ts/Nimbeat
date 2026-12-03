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

## Prueba 5 (dev4): MP3/OGG en Compartido

Resultado de la dev3: Android a 24 bit con 44,1 kHz se corta. Desde la dev4, Compartido pide 32 bit para todo lo que pase de 16 (D-109).

1. Reproduce un **MP3** y un **OGG** en Compartido: no deben cortarse. La ruta de señal debe decir *AAudio 44,1 kHz PCM 32*.
2. Un **FLAC 24/96** en Compartido: igual, *PCM 32*. Un FLAC de 16 bit sigue en *PCM 16*.

## Enviar los resultados

Toca **Copiar informe** y pégalo en el chat. Cuéntame sobre todo cómo sonó el paso entre pistas del álbum gapless y si escuchaste clics en el seek o la pausa.
