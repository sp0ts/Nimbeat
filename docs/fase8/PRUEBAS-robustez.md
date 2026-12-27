# Pruebas: que el motor aguante (D-293 a D-298)

Qué cambió:

- Un tropiezo de un instante con el DAC ya no detiene la música.
- Si el DAC deja de responder, Detener no se queda colgado.
- El volumen del DAC es siempre el de la música, aunque el DAC tenga micrófono.
- Con el volumen de Nimbeat en 0 sale silencio de verdad.
- Si una salida se muere sola, Nimbeat sabe en qué paso y con qué código.

Fuera del volumen, todo tiene que sonar **exactamente igual que antes**. Si algo suena distinto, es un fallo: mándame el informe (Tú › Diagnóstico) con el número del paso.

**Antes de cada prueba, deja los audífonos fuera de los oídos los primeros segundos.** Si tu DAC tiene perilla, empieza con ella baja. Si no tiene, empieza con la barra de Nimbeat casi abajo. Sube después, de a poco.

## S24 con tu DAC USB

Modo **Exclusivo**, volumen en **Automático**, ecualizador, crossfeed y ReplayGain apagados.

### El volumen: lo primero que hay que mirar

En tu adaptador Hi-MAX, la barra en Automático le hablaba a una unidad de volumen que no parece ser la de la música: es de un solo canal. Lo más probable es que sea la de un micrófono; con el informe del paso 1 lo podré comprobar. Eso se corrigió, así que con él **sí** vas a notar un cambio.

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Conecta el DAC, pon una canción en Exclusivo y manda el informe de Tú › Diagnóstico | Ahora trae cómo está armado el DAC por dentro. Con eso confirmo que elegimos bien |
| 2 | Baja la barra a la mitad y vuelve a subirla | La música baja y sube **en los dos lados por igual** |
| 3 | Lee el paso «Volumen» de la ruta de señal | Dice si lo lleva el DAC o si es digital. Las dos cosas son correctas |
| 4 | **Sin los audífonos puestos**, sube la barra del todo | 0 dB. En una canción sin pérdida, la ruta dice «Ruta bit-perfect» |

- La música puede sonar **más baja que antes** con la barra en el mismo sitio. Es lo correcto: antes la barra no la bajaba.
- Si aparece «El DAC no aceptó el volumen», mándame el informe: es justo lo que quiero saber.
- **No uses «Solo el DAC» con los audífonos puestos.** Si tu DAC no tiene volumen por USB para la música, en ese modo suena a todo volumen. Lo vamos a mejorar en el siguiente encargo.

### Que siga igual

Pon un FLAC, un MP3 y, si tienes, un DSD. Suenan como siempre. Los bits y la frecuencia que muestra la ruta dependen de tu DAC: lo que importa es que sean los mismos que antes. Si tu DAC no acepta una frecuencia o el DSD, Nimbeat los convierte y la ruta lo dice, como hasta ahora.

### Silencio

1. Detén la música y pon el volumen en **Software**. Reproduce y baja la barra a 0: silencio total, sin un siseo.
2. Sube la barra: la música vuelve de a poco, sin un clic, y no en el punto donde la bajaste, porque siguió corriendo.

Con el volumen llevado por el DAC, o con un DSD sin convertir, el 0 todavía es el mínimo del DAC, y en algunos se oye. Eso cambia con el siguiente encargo.

### Desconectar y detener

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Con la música sonando, desconecta el DAC | Se detiene enseguida y avisa que se desconectó. La app sigue respondiendo |
| 2 | Conéctalo de nuevo y toca Reproducir | Suena normal |
| 3 | Desconéctalo y toca **Detener** de inmediato | La app no se queda pegada |
| 4 | Toca Reproducir y enseguida Detener, cinco o seis veces seguidas | No se cierra ni se queda pegada. Después, Reproducir suena normal |

### Un rato largo

Es la prueba más importante, por lo que me contaste de que la música se detiene sola.

1. Pon una playlist larga en **Exclusivo**, apaga la pantalla y déjala sonar al menos una hora.
2. Otro día, lo mismo **sin el DAC**, con los audífonos o el parlante que uses normalmente.

Si se detiene sola, **antes de tocar nada** abre Tú › Diagnóstico y mándame el informe. Dime también por dónde sonaba (DAC, Bluetooth, cable o parlante), si fue a mitad de una canción o entre dos, si había un aviso en pantalla y la hora aproximada.

## Un archivo incompleto, si tienes uno

Con una canción que no se terminó de copiar, mueve la barra cerca del final. Según el archivo, o vuelve a donde iba y sigue sonando, o termina y avisa que está incompleto. Lo que no puede pasar es que la barra diga un minuto y suene otro.

## LG G7 y V50, con audífonos por cable

1. Quad DAC directo: un FLAC y un MP3 suenan como siempre.
2. Desconecta los audífonos mientras suena: pasa a otra salida o se detiene, como antes.
3. Reproduce, pausa un minuto y sigue: suena normal.

## Con otro DAC USB, si vuelves a tener uno

Repite «El volumen» y «Un rato largo». En un DAC de escritorio como el Q11 no debería cambiar nada: el volumen lo sigue llevando el DAC y a la misma altura.
