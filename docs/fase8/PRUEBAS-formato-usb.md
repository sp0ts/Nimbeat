# Pruebas: qué formato recibe el DAC (D-292)

Qué cambió:

- Un MP3, AAC, Opus o Vorbis ya suena en exclusivo en cualquier DAC, también en los que solo aceptan 24 o 16 bits. Con el Q11 ya sonaba y sigue igual.
- Un MP3 ya no hace una pausa cuando viene después de un FLAC de 24 bits con la misma frecuencia.
- Si Nimbeat le quita bits a una canción, la ruta de señal lo dice y nunca la llama bit-perfect.
- En la página del DAC hay un interruptor nuevo: **Reducir bits si el DAC no llega**. Déjalo apagado.

**Antes de cada prueba, baja la perilla del DAC y deja los audífonos fuera de los oídos los primeros segundos.** Sube después, de a poco. Si oyes un ruido fuerte, detén la música y mándame el informe (Tú › Diagnóstico) con el número del paso.

## S24 con el FiiO Q11

Modo **Exclusivo**, volumen a 0 dB (**perilla baja primero**), ecualizador, crossfeed y ReplayGain apagados. Los datos están en la ruta de señal: el nivel arriba, y los bits en el último paso, **Salida**.

| Paso | Pon | Debe decir arriba | En Salida |
|---|---|---|---|
| 1 | Un FLAC de 16 bits | Ruta bit-perfect | PCM, 16 bit |
| 2 | Un FLAC de 24 bits | Ruta bit-perfect | PCM, 24 bit |
| 3 | Un MP3 | Ruta bit-perfect | PCM, 32 bit |
| 4 | Un DSD, con DSD en **DoP** | Ruta bit-perfect | DoP, 24 bit |
| 5 | El mismo DSD, con DSD en **Nativo** | Ruta bit-perfect | DSD nativo, 32 bit |

Para cambiar entre DoP y Nativo hay que detener la música. En los pasos 4 y 5 el Q11 tiene que mostrar que recibe DSD, como siempre.

Si algún número de bits es otro, pero suena bien y dice «Ruta bit-perfect», no es un fallo: anótalo y mándame el informe.

### Mezcla sin pausas

Usa canciones con la **misma frecuencia** (casi siempre 44,1 kHz): si cambia, hay una pausa breve y es normal. Adelanta cada una hasta unos 10 segundos antes del final y escucha el cambio.

1. **MP3 y después FLAC de 16 bits.** Sin pausa ni clic. Las dos dicen «Ruta bit-perfect».
2. **FLAC de 24 bits y después MP3.** Sin pausa ni clic: antes había un corte. Cuando empieza a oírse el MP3, el nivel cambia a **Menos bits, con dither**, en ámbar. Es correcto: va en la misma salida de 24 bits que el FLAC. No se nota al oído.
3. Agrega otro **FLAC de 24 bits** detrás de ese MP3. Sin pausa, y vuelve a «Ruta bit-perfect».
4. **FLAC de 16 bits y después FLAC de 24.** Aquí sí hay una pausa breve, como antes: Nimbeat cambia la salida a 24 bits para no quitarle nada. La segunda dice «Ruta bit-perfect» y 24 bit.

### El interruptor

1. Detén la música y abre la página del DAC (Tú › Sonido y salidas). Mientras suena algo, el interruptor no se puede mover.
2. Está apagado. Enciéndelo y repite los pasos 1 y 2 de la tabla: todo igual, porque el Q11 llega a todos los bits.
3. Vuelve a apagarlo.

## Con un DAC más limitado, si tienes uno

Esto no se puede ver con el Q11. Sirve un adaptador USB-C a audífonos sencillo, que muchas veces solo acepta 16 o 24 bits.

1. Modo **Exclusivo** y un MP3: suena. Si el adaptador no llega a 32 bits, dice **Menos bits, con dither**.
2. Un **FLAC de 24 bits a 48 kHz** (casi todos los adaptadores aceptan 48 kHz). Ponlo en la cola con otra canción detrás.
   - Si el adaptador solo acepta 16 bits: no suena y un aviso dice qué ofrece ese DAC y qué puedes hacer. La cola **se detiene en esa canción**: no salta sola a la siguiente.
   - Si el adaptador acepta 24 bits o más: suena normal y esta prueba no se puede hacer con él; salta el paso 3.
3. Enciende **Reducir bits si el DAC no llega** (con la música detenida) y vuelve a poner esa canción: suena, y la ruta dice de cuántos bits a cuántos, por ejemplo «Reducido de 24 a 16 bit con dither».

Hay una excepción, a propósito: si el adaptador tampoco tiene la **frecuencia** de la canción (por ejemplo, un FLAC a 96 kHz en un adaptador que solo llega a 48), Nimbeat tiene que convertirla de todos modos. Entonces **suena aunque el interruptor esté apagado**, y la ruta de señal lo dice. No es un fallo. Por eso el paso 2 pide una canción a 48 kHz.

4. En **Compartido** suena igual que antes, con el interruptor en cualquier posición.

## LG G7 y V50

No cambia lo que suena por el Quad DAC. Solo comprueba que un FLAC de 24 bits seguido de un MP3 con la misma frecuencia pase sin pausa.
