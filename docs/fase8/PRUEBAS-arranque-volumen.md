# Pruebas: volumen y foco antes de la primera nota (D-288)

Qué cambió: la música ya no empieza hasta que el volumen está puesto y Android le dio el sonido a Nimbeat. Con el volumen en el DAC, se espera a que el DAC lo acepte.

**Antes de cada prueba, baja la perilla del DAC y deja los audífonos fuera de los oídos los primeros segundos.** Si algo suena más fuerte de lo que marca la barra, detén, y mándame el informe (Tú › Diagnóstico).

Los ajustes del DAC están en **Tú › Sonido y salidas**, tocando el DAC. Ahí **Volumen** tiene Automático, Solo el DAC y Software.

## S24 con el FiiO Q11

Modo **Exclusivo**. Usa una canción que empiece fuerte desde el primer segundo.

### 1. Volumen por software

1. Volumen · **Software**. Pon la barra cerca de **−40 dB** y detén la reproducción.
2. Reproduce la canción. Debe empezar bajo desde la primera nota, sin un golpe fuerte al inicio.
3. Desconecta el Q11, cierra la app desde recientes, vuelve a abrirla, conecta el Q11 y reproduce. Igual: empieza a −40 dB.
4. Sube la barra a **0 dB** con la perilla baja y vuelve a empezar la canción. La ruta de señal debe decir bit-perfect.

### 2. Volumen en el DAC

1. Volumen · **Automático**. Si la página del DAC dice «volumen en el DAC», el Q11 acepta volumen por USB: sigue. Si dice otra cosa, salta a la prueba 3 y cuéntamelo.
2. Barra cerca de **−40 dB**, detén y reproduce. Debe empezar bajo desde la primera nota.
3. Cambia a una canción de otra frecuencia (de 44,1 a 96 kHz) dejando que la primera termine sola. La segunda también empieza a −40 dB.
4. Mueve la barra rápido de un lado a otro mientras suena. El volumen termina donde la dejaste y la música no se corta.
5. Con la canción sonando a −40 dB, pasa a **Software**. Se oirá **mucho más bajo, o casi nada, todo el tiempo que estés en Software**: el DAC se queda en sus −40 dB y Nimbeat baja otros −40. Es lo esperado y no es nuevo; no subas la perilla para compensar. Vuelve a **Automático**: regresa al nivel de antes. En ningún momento debe subir de golpe.
6. En pausa y con la barra en **−20 dB**, bájala a **−45 dB** y toca Reproducir enseguida. Debe volver ya a −45 dB, sin un instante al volumen anterior.

### 3. DSD

1. Con Volumen · Automático, reproduce un DSF nativo y, si puedes, otro por DoP. **Perilla al mínimo:** si el DAC no acepta volumen por USB, el DSD va a volumen fijo.
2. Empieza limpio, sin clic ni ruido, y el Q11 muestra DSD.
3. Pausa, espera unos segundos y sigue: sin ruido.

### 4. Llamadas y otras apps

Con el ajuste de seguir después de una interrupción encendido (viene así).

1. Con música sonando, pide que te llamen. Se pausa, y al colgar sigue sola al mismo volumen.
2. Otra vez, pero durante la llamada toca Reproducir en Nimbeat. Lo esperado es que siga en pausa y diga «Android no deja reproducir ahora». Al colgar sigue sola y el aviso se quita.
3. Otra vez, pero durante la llamada pausa desde los audífonos. Al colgar se queda en pausa.
4. **Detén** Nimbeat, espera a que la llamada esté en curso y empieza una canción: queda en pausa con el mismo aviso. En este caso Android no le avisa a Nimbeat cuando termina la llamada: toca Reproducir al colgar.
5. Con Nimbeat en pausa, reproduce un video en otra app y después elige otra canción en Nimbeat. El video se detiene y la canción empieza.

### 5. Desconectar en el arranque

1. Toca Reproducir y desconecta el Q11 en ese momento. Debe decir que se desconectó el DAC, sin que suene por el altavoz.
2. Conéctalo y reproduce. Empieza al volumen de la barra.

### 6. Compartido

1. Cambia a **Compartido** (puede pedir reconectar el cable). Reproduce, pausa y sigue: suena igual que antes, con el volumen de Android.

## LG G7 y V50 con audífonos con cable

1. Volumen del teléfono bajo. Reproduce con **Quad DAC · directo**: empieza normal y la ruta dice «Directo al Quad DAC».
2. Pausa y sigue; cambia a una canción de otra frecuencia; deja pasar dos canciones de un disco sin pausas. Ni cortes ni un inicio más fuerte.
3. Repite la prueba de la llamada (4).

## Si el DAC no acepta el volumen

No lo puedes provocar con el Q11, pero si pasa: Nimbeat queda **en pausa** y dice «El DAC no aceptó el volumen». Tocar Reproducir lo intenta otra vez. Si sigue igual, elige Volumen · **Software** y toca Reproducir; el aviso se quita cuando suena. Si ves ese aviso con música que antes sonaba bien, mándame el informe: puede haber un DAC que anuncia volumen por USB y no lo cumple.
