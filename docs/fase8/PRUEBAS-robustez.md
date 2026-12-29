# Pruebas: que la música aguante (D-293 a D-298 y D-340 a D-344)

Qué cambió:

- Un tropiezo de un instante con el DAC ya no detiene la música.
- Si el DAC deja de responder, Detener no se queda colgado.
- El volumen del DAC es siempre el de la música, aunque el DAC tenga micrófono.
- Con el volumen de Nimbeat en 0 sale silencio de verdad.
- Si una salida se muere sola, Nimbeat sabe en qué paso y con qué código.
- Si se desconecta el DAC o los audífonos, la canción queda en pausa **en ese punto** y Reproducir sigue desde ahí.
- Si la siguiente canción no se puede abrir, Nimbeat lo reintenta en vez de detenerse sin decir nada.
- Una canción no suena al máximo del DAC si la barra pide menos: pregunta antes.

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

### Que nunca suene al máximo sin querer

Los audífonos, **fuera de los oídos** en toda esta parte. Si tu DAC tiene perilla, abajo.

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Barra a la mitad. Tú › Sonido y salidas › tu DAC › Volumen › **Solo el DAC**, y reproduce | Si tu DAC tiene volumen por USB, suena bajo y ya. Si no lo tiene, queda en pausa con un aviso y dos botones |
| 2 | Si salió el aviso, toca **Usar Automático** | Suena al nivel de la barra |
| 3 | Con la música sonando, cambia el volumen entre **Automático** y **Software** varias veces | El nivel no salta hacia arriba en ningún momento. Puede bajar un instante y volver |

No hace falta que toques «Sonar al máximo». Si quieres probarlo, hazlo sin audífonos conectados.

### Más bits con volumen Software

1. Volumen en **Software**, barra cerca de la mitad, y pon una canción de **16 bits** desde el principio.
2. Abre la ruta de señal y manda una captura. Si tu DAC ofrece 24 bits a esa frecuencia, el volumen dice «TPDF a 24 bit». Si no los ofrece, dice 16, como antes.
3. Con los audífonos **fuera de los oídos**, sube la barra al 100 %: dice «Ruta bit-perfect».

### Que siga igual

Pon un FLAC, un MP3 y, si tienes, un DSD. Suenan como siempre. Los bits y la frecuencia que muestra la ruta dependen de tu DAC. Si el volumen lo lleva el DAC y no hay ecualizador ni ReplayGain, tienen que ser los mismos que antes; con el volumen de Nimbeat pueden ser más bits. Si tu DAC no acepta una frecuencia o el DSD, Nimbeat los convierte y la ruta lo dice, como hasta ahora.

### Silencio

1. Detén la música y pon el volumen en **Software**. Reproduce y baja la barra a 0: silencio total, sin un siseo.
2. Sube la barra: la música vuelve de a poco, sin un clic, y no en el punto donde la bajaste, porque siguió corriendo.

3. Si en tu DAC el volumen lo lleva el propio DAC, repite los pasos 1 y 2 en **Automático**: el 0 también es silencio total.

### Desconectar y detener

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Con la música sonando, fíjate en el minuto y desconecta el DAC | Queda en pausa en ese punto y avisa. **No sigue por el parlante** |
| 2 | Conéctalo de nuevo | No suena sola |
| 3 | Toca Reproducir y, si lo pide, acepta el permiso | Sigue desde ese punto, al volumen de la barra |
| 4 | Desconéctalo y toca **Detener** de inmediato | La app no se queda pegada |
| 5 | Conéctalo. Toca Reproducir y enseguida Detener, cinco o seis veces seguidas | No se cierra ni se queda pegada. Después, Reproducir suena normal |

Repite los pasos 1 a 3 con una canción de la nube y, si te pide permiso, di que **no** la primera vez: el punto no se pierde.

### Con tus audífonos Bluetooth

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Con música en ellos, fíjate en el minuto y apágalos | Pausa en ese punto. No sigue por el parlante |
| 2 | Enciéndelos y, cuando conecten, toca Reproducir | Sigue desde ahí |
| 3 | Con música en ellos, conecta el DAC (con los audífonos del DAC fuera de los oídos) | Pausa en ese punto. Reproducir sigue por el DAC, al volumen de su barra |
| 4 | Con música en ellos, cambia el códec en los ajustes de Android | Se corta un momento y sigue sola en el mismo punto, o queda en pausa ahí |

### La siguiente canción, sin internet

1. Pon una lista de canciones de la nube que **no** estén descargadas. A los pocos segundos de la primera, activa el modo avión.
2. Si la primera alcanzó a bajar entera, termina y queda en pausa en la segunda, con un aviso. Si no, se corta y lo dice, como hasta ahora.
3. Quita el modo avión, espera a que haya internet y toca Reproducir: suena la canción donde quedó.

### Mucho rato en pausa

1. Con música sonando, pausa desde la notificación y deja el teléfono quieto más de 15 minutos, con la pantalla apagada.
2. Toca Reproducir en la notificación o en los audífonos: sigue donde iba.

### Un rato largo

Es la prueba más importante, por lo que me contaste de que la música se detiene sola.

1. Pon una playlist larga en **Exclusivo**, apaga la pantalla y déjala sonar al menos una hora.
2. Otro día, lo mismo **sin el DAC**, con los audífonos o el parlante que uses normalmente.

Si se detiene sola, **antes de tocar nada** abre Tú › Diagnóstico y mándame el informe: ahora trae «Por qué se detuvo la música» y «Últimos cierres de la app». Dime también por dónde sonaba (DAC, Bluetooth, cable o parlante), si fue a mitad de una canción o entre dos, si había un aviso en pantalla y la hora aproximada.

## Un archivo incompleto, si tienes uno

Con una canción que no se terminó de copiar, mueve la barra cerca del final. Según el archivo, o vuelve a donde iba y sigue sonando, o termina y avisa que está incompleto. Lo que no puede pasar es que la barra diga un minuto y suene otro.

## LG G7 y V50, con audífonos por cable

1. Quad DAC directo: un FLAC y un MP3 suenan como siempre.
2. Desconecta los audífonos mientras suena: queda en pausa en ese punto y no sigue por el parlante. Conéctalos y toca Reproducir: sigue desde ahí.
3. Reproduce, pausa un minuto y sigue: suena normal.

## Con otro DAC USB, si vuelves a tener uno

Repite «El volumen» y «Un rato largo». En un DAC de escritorio como el Q11 no debería cambiar nada: el volumen lo sigue llevando el DAC y a la misma altura.
