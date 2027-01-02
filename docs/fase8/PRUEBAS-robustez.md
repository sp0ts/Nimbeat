# Pruebas: que la música aguante, permisos y Bluetooth (D-293 a D-298 y D-340 a D-346)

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

## Los permisos (S24, y también V50 y G7)

La primera vez que abras esta versión, si te falta algo, sale la hoja **Revisa los permisos**.

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Abre Nimbeat | Si falta algo, sale la hoja. Nada se pide solo. Si no falta nada, no sale |
| 2 | Toca **Permitir** en una fila | Android pregunta solo por ese permiso, y la fila queda con un visto |
| 2b | Toca **Permitir** en otra fila y cierra la pregunta con **Atrás** | La fila sigue ofreciendo **Permitir**. Si lo haces dos veces, ofrece **Abrir ajustes** |
| 3 | Cierra la hoja, cierra la app del todo y ábrela | La hoja **no** vuelve a salir, aunque hayas dicho que no |
| 4 | Entra en Tú › **Permisos** | Están todos, con su estado |
| 5 | En los ajustes del teléfono pon la batería de Nimbeat en **Restringida** y vuelve | La fila Batería avisa y ofrece **Abrir ajustes**. Tócalo: ¿llegas a la pantalla donde se cambia? Déjala en **Optimizada** o **Sin restricciones** |
| 6 | Si usas una carpeta del teléfono, mira **Carpetas de música** | Dice cuántas hay y que se pueden leer |
| 7 | Tú › Acerca de › Repetir la configuración inicial, y avanza hasta el paso 5 | Es la misma lista. Puedes seguir sin tocar nada |

En el V50 y el G7 no aparece **Dispositivos cercanos**, y las notificaciones no se piden: en esos Android no hace falta.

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

No hace falta que toques «Sonar al máximo». Si quieres probarlo, hazlo sin audífonos conectados. Vale para la barra como estaba al tocarlo: si después la bajas, Nimbeat vuelve a preguntar. Con la barra en 0 no suena nunca, y al subirla desde 0 pregunta otra vez.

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
| 6 | Toca Detener, enseguida Reproducir, y desconecta el DAC al mismo tiempo | O queda en pausa o ya sonaba por el DAC y se detiene. Nunca sigue por el parlante |

Repite los pasos 1 a 3 con una canción de la nube y, si te pide permiso, di que **no** la primera vez: el punto no se pierde.

### Con tus audífonos Bluetooth

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Con música en ellos, fíjate en el minuto y apágalos | Pausa en ese punto. No sigue por el parlante |
| 2 | Enciéndelos y, cuando conecten, toca Reproducir | Sigue desde ahí |
| 3 | Con música en ellos, conecta el DAC (con los audífonos del DAC fuera de los oídos) | Pausa en ese punto. Reproducir sigue por el DAC, al volumen de su barra |
| 4 | Con música en ellos, cambia el códec en los ajustes de Android | Se corta un momento y sigue sola en el mismo punto, o queda en pausa ahí |

### El códec de tus audífonos (S24 y WH-1000XM4)

Con los audífonos conectados, abre Tú › Sonido y salidas › **Códec Bluetooth**.

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | En los ajustes del teléfono, quítale a Nimbeat el permiso **Dispositivos cercanos**. Vuelve a Nimbeat | La fila **Códec Bluetooth** sigue ahí y dice «falta un permiso» |
| 2 | Pon música en los audífonos, entra en la fila y toca **Permitir** | La música no se corta y, si había un aviso de que falta el permiso, se va. La hoja muestra el códec. El nombre y el ecualizador de los audífonos siguen siendo los tuyos |
| 3 | Mira «Ahora» | Si todavía no elegiste una calidad, no hay ninguna marcada y dice que Android no dice con qué calidad va |
| 4 | Elige **Fijo**, **LDAC**, **96** y **990** | Un aviso dice «Listo, quedó así: LDAC 990 kbps (pedido) · 24 bit / 96 kHz» |
| 5 | Cambia la frecuencia a **44,1** | La calidad pasa a llamarse 909 / 606 / 303. Es la misma, medida a otra frecuencia |
| 6 | Toca **Aplicar ahora** sin cambiar nada | Como tu S24 no confirma la calidad, la pide otra vez: **un** corte breve y «Listo, quedó así: … (pedido)». No se repite solo |
| 6b | Con **Fijo** y **990**, espera 20 segundos, apaga los audífonos, enciéndelos enseguida y espera 20 segundos más | Vuelven a conectarse una sola vez. Como mucho hay **un** corte más, el del pedido, y no se repite. Si los audífonos se quedan yendo y volviendo, es un fallo: mándame el informe. Mira en Opciones de desarrollador si la calidad sigue en 990 |
| 7 | Elige **Según la canción**, detén la música y toca **Aplicar ahora** | Dice que se aplica al reproducir |
| 8 | Reproduce y abre la ruta de señal | Aparecen los kbps, con «(pedido)», y que Android no confirma la calidad |
| 9 | Elige **AAC** y mira «Ahora» | Dice que Android no informa los kbps de AAC. No inventa un número |
| 10 | Elige el modo **Android** | Muestra el códec en uso y lo que admiten tus audífonos |

- «(pedido)» quiere decir que Nimbeat lo pidió y tu S24 no contesta si lo puso. Para comprobarlo: Opciones de desarrollador › Códec de audio Bluetooth LDAC: calidad de reproducción. Dime qué dice ahí.
- Si sale «Cada vez que Nimbeat pide el códec, los audífonos se desconectan», la app dejó de insistir a propósito. Mándame el informe: quiero saber cuánto duran esos cortes en tu S24.
- Si algo dice «No se pudo cambiar», mándame el informe de Tú › Diagnóstico: ahora trae lo que Android contestó, sin la dirección completa de tus audífonos.

En el V50 y el G7 no se pide ningún permiso: entra directo al paso 3.

### La siguiente canción, sin internet

1. Pon una lista de canciones de la nube que **no** estén descargadas. A los pocos segundos de la primera, activa el modo avión.
2. Si la primera alcanzó a bajar entera, termina y queda en pausa en la segunda, con un aviso. Si no, se corta y lo dice, como hasta ahora.
3. Quita el modo avión, espera a que haya internet y toca Reproducir: suena la canción donde quedó.

### Pausa mientras se abre una canción

Con una canción sonando, toca otra de la nube que **no** esté descargada, si puedes con internet lento.

1. Mientras dice que se está abriendo, toca **Pausa** en Reproduciendo: la música calla en el acto, y la canción nueva queda en pausa cuando llega.
2. Toca Reproducir antes de que llegue: sigue en silencio y, al llegar, suena la nueva, no la de antes. Hazlo tocando la canción desde el principio, sin mover la barra.
3. Repítelo desde el minirreproductor y desde la notificación. Los tres botones muestran lo mismo.
4. Con los audífonos (primero Bluetooth, después el DAC), toca otra canción de la nube y desconéctalos mientras se abre: calla en el acto, **no pasa al parlante**, y la canción nueva queda en pausa. Conéctalos y toca Reproducir.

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
