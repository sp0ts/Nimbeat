# Pruebas: que el motor aguante (D-293 a D-298)

Qué cambió:

- Un tropiezo de un instante con el DAC ya no detiene la música.
- Si el DAC deja de responder, Detener no se queda colgado.
- El volumen del DAC es siempre el de la música, aunque el DAC tenga micrófono.
- Con el volumen de Nimbeat en 0 sale silencio de verdad.
- Si una salida se muere sola, el informe dice en qué paso y con qué código.

Lo demás tiene que sonar **exactamente igual que antes**. Si algo suena distinto, es un fallo: mándame el informe (Tú › Diagnóstico) con el número del paso.

**Antes de cada prueba, baja la perilla del DAC y deja los audífonos fuera de los oídos los primeros segundos.** Sube después, de a poco.

## S24 con el FiiO Q11

Modo **Exclusivo**, ecualizador, crossfeed y ReplayGain apagados.

### Que siga igual

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Pon un FLAC de 16 bits, uno de 24, un MP3 y un DSD | Suenan como siempre, con los mismos bits en la ruta de señal |
| 2 | Volumen en **Automático**: sube y baja la barra, y usa los botones del teléfono | El volumen cambia igual que antes, sin avisos |
| 3 | Deja la barra arriba del todo | «0 dB», y la ruta dice «Ruta bit-perfect» |

Si en el paso 2 aparece «El DAC no aceptó el volumen», mándame el informe: es justo lo que quiero saber.

### Silencio

1. Detén la música y pon el volumen en **Software**. Reproduce un FLAC y baja la barra a 0: silencio total, sin un siseo aunque subas la perilla. **Baja otra vez la perilla antes de subir la barra.**
2. Sube la barra: la música vuelve de a poco, sin un clic, y no en el punto donde la bajaste, porque siguió corriendo.

Con el volumen en el DAC, o con un DSD, el 0 todavía es el mínimo del DAC. Eso cambia con el siguiente encargo.

### Desconectar y detener

| Paso | Haz | Tiene que pasar |
|---|---|---|
| 1 | Con la música sonando, desconecta el cable del DAC | Se detiene enseguida y avisa que se desconectó. La app sigue respondiendo |
| 2 | Conéctalo de nuevo y toca Reproducir | Suena normal |
| 3 | Desconecta el cable y toca **Detener** de inmediato | La app no se queda pegada |
| 4 | Toca Reproducir y enseguida Detener, cinco o seis veces seguidas | No se cierra ni se queda pegada. Después, Reproducir suena normal |

### Un rato largo

Es la prueba más importante, por lo que me contaste de que la música se detiene sola.

1. Pon una playlist larga en **Exclusivo**, apaga la pantalla y déjala sonar al menos una hora.
2. Otro día, lo mismo **sin el DAC**, con los audífonos o el parlante que uses normalmente.

Si se detiene sola, **antes de tocar nada** abre Tú › Diagnóstico y mándame el informe. Dime también por dónde sonaba (DAC, Bluetooth, cable o parlante), si fue a mitad de una canción o entre dos, si había un aviso en pantalla y la hora aproximada.

## Un archivo incompleto, si tienes uno

Con una canción que no se terminó de copiar, mueve la barra cerca del final. Según el archivo, o vuelve a donde iba y sigue sonando, o termina y avisa que está incompleto. Lo que no puede pasar es que la barra diga un minuto y suene otro.

## Un DAC con micrófono o un adaptador USB sencillo, si tienes

1. En **Exclusivo**, la barra tiene que cambiar el volumen de la música.
2. Si en ese DAC antes la barra no hacía nada, ahora sí debe funcionar, o la ruta dirá que el volumen es digital.
3. Un adaptador viejo de 48 kHz que antes decía que no ofrecía salida estéreo puede que ahora suene.

## LG G7 y V50, con audífonos por cable

1. Quad DAC directo: un FLAC y un MP3 suenan como siempre.
2. Desconecta los audífonos mientras suena: pasa a otra salida o se detiene, como antes.
3. Reproduce, pausa un minuto y sigue: suena normal.
