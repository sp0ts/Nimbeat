# Fase 1a: pruebas en el Samsung S24 con el FiiO Q11

**Nimbeat 0.1.0-dev1** es la primera versión de la app real (`app.nimbeat`). La pantalla es provisional: sirve para probar el motor nuevo (FFmpeg para todos los formatos PCM) y las tres salidas. La cola, el seek y el gapless llegan en la 1b; el modo Automático y el volumen en la 1c.

Se instala **junto** a Nimbeat Lab, no lo reemplaza. Lab se actualiza a la 0.0.6 con el mismo motor nuevo; no hace falta probarlo.

## Antes de empezar

1. Instala `nimbeat-0.1.0-dev1.apk` (aparece como **Nimbeat**, con un ícono de barras).
2. Desconecta y vuelve a conectar el Q11, para empezar con el DAC en manos de Android.
3. Copia al teléfono los archivos que tengas de esta lista (no hacen falta todos):
   - FLAC 16/44,1 y 24/96 (o 24/192)
   - ALAC (`.m4a` sin pérdida), WAV o AIFF
   - MP3, AAC (`.m4a`), Opus u Ogg Vorbis
   - APE o WavPack si tienes
   - Un archivo **mono**, si tienes
   - DSF o DFF (DSD128 y DSD256)
4. Volumen: Android al 100 % y el volumen con la perilla del Q11, empezando bajo.

## Prueba 1: abrir formatos

Con **Otro archivo**, abre cada archivo y mira las etiquetas debajo del nombre: códec, bits, frecuencia, canales y "sin pérdida" o los kbps. Anota cualquier archivo que dé error o muestre datos raros (por ejemplo, 32 bit en un FLAC de 24).

## Prueba 2: Exclusivo (USB directo)

1. Elige **Exclusivo** y toca **Reproducir**. La primera vez Android pide permiso para el Q11.
2. Reproduce unos 30 segundos de cada formato. En **Ruta de señal** debe aparecer 🟢 **"Ruta bit-perfect"** y en **En vivo** la frecuencia confirmada por el DAC.
3. En los archivos con pérdida (MP3, AAC, Opus, Vorbis) también debe sonar bien. La ruta sigue siendo bit-perfect, pero el origen dice "con pérdida".
4. El archivo **mono** debe sonar por los dos lados.
5. **DSD:** con el selector DSD en **Automático** debe usar DSD nativo (el Q11 lo anuncia). Prueba también **DoP** con un DSD128. El Q11 debe mostrar DSD en los dos casos.

## Prueba 3: Compartido

1. Toca **Compartido**. Aparece el aviso de reconectar el cable, porque el DAC estuvo en exclusivo: **desconecta y vuelve a conectar el Q11**. El aviso debe desaparecer.
2. Reproduce un FLAC 16/44,1 y uno 24/96. La ruta debe decir 🟢 **"Sin remuestreo"** y, en el paso Android, el mezclador a la frecuencia del archivo.
3. Un archivo a 88,2 o 176,4 kHz debería decir 🟠 **"Android remuestrea"** (Samsung no ofrece esas frecuencias).
4. Baja el volumen de Android un poco y reproduce de nuevo: debe aparecer el aviso de subirlo al 100 %.
5. Un DSD en Compartido debe dar un mensaje claro: todavía no se convierte a PCM (llega en la 1c).
6. Con un archivo sonando, **desconecta el cable**. Debe detenerse y **no** seguir por el altavoz del teléfono.

## Prueba 4: Sistema

1. Sin el DAC conectado, elige **Sistema** y reproduce: debe sonar por el altavoz o los audífonos y la ruta debe decir **"Mezclado por Android"**.
2. Si tienes audífonos Bluetooth, prueba también con ellos.

## Prueba 5: robustez

1. Toca **Reproducir** y **Detener** varias veces seguidas, y cambia de salida y de archivo con la música sonando. La app no debe cerrarse.
2. En **Exclusivo**, desconecta el cable con un archivo sonando: debe decir que se desconectó el DAC. Reconecta y reproduce de nuevo.
3. Deja un archivo largo sonando con la pantalla apagada unos minutos. En la 1a puede cortarse al apagar la pantalla, porque la reproducción en segundo plano llega en la 1d. Solo anota qué pasó.

## Enviar los resultados

Toca **Copiar informe** (o **Compartir**) y pega el texto en el chat. Agrega lo que escuchaste y lo que mostraba el Q11 en cada prueba. Si la app se cerró sola, dime en qué paso.
