# Pruebas: canciones que se cortan, ReplayGain sin aplastar y etiqueta de lo que se oye (D-289, D-290 y D-291)

Qué cambió:

- Si una canción se corta (se fue la red, el archivo está incompleto), Nimbeat lo dice. Antes parecía que había terminado.
- Si la red se va solo unos segundos, la canción sigue entera cuando vuelve, sin aviso.
- Una descarga que no llegó entera ya no queda guardada.
- ReplayGain y los archivos muy fuertes ya no se aplastan antes de bajar el volumen.
- Un archivo dañado ya no puede sonar mucho más fuerte de lo que marca la barra de volumen: el trozo ilegible se calla.
- La etiqueta de calidad es siempre de la canción que se oye, no de la que viene.

**Antes de cada prueba, baja la perilla del DAC o el volumen del teléfono, y deja los audífonos fuera de los oídos los primeros segundos.** Sube después, de a poco. Si algo sale mal, mándame el informe (Tú › Diagnóstico) y dime en qué paso fue.

## S24 con el FiiO Q11

Modo **Exclusivo**. Los pasos 1 a 4 son los importantes.

### 1. Disco sin pausas

1. ReplayGain **Apagado**, ecualizador apagado y volumen a 0 dB (**perilla baja primero**). Pon un disco en vivo o mezclado, de esos en que una canción sigue a la otra.
2. Deja pasar dos o tres cambios de canción. Ni silencios, ni clics, ni saltos de volumen. La ruta dice «Ruta bit-perfect» todo el tiempo.

### 2. ReplayGain

1. En **Tú › Reproducción**, ReplayGain en **Canción**, con «Evitar saturación» encendido.
2. Arma una cola con una canción antigua o suave y una moderna y fuerte, que tengan etiquetas de ReplayGain. Deja que pasen solas: las dos a un volumen parecido, y el cambio ocurre justo al empezar la segunda.
3. Con una sonando, cambia ReplayGain a **Apagado** y otra vez a **Canción**. El volumen cambia enseguida (antes tardaba uno o dos segundos), sin clic. **Con la perilla baja:** al apagarlo, una canción fuerte sube de golpe.
4. Mira la ruta: en las canciones con ganancia dice «Sin pérdida, procesado». En una que no tenga etiquetas, con «Ganancia de canciones sin etiquetas» en 0, dice «Ruta bit-perfect»: es correcto, a esa no se le cambia nada.

### 3. La etiqueta cambia con la canción

Para esta prueba, Nimbeat tiene que convertir una canción y la otra no. Con el Q11 lo más fácil es un DSD.

1. Volumen · **Software**, barra en **−30 dB**, ecualizador y ReplayGain apagados. Con Software, el DSD se convierte a PCM.
2. Pon en la cola un DSD64 (DSF o DFF) y después una canción FLAC de **24 bits a 88,2 kHz**. Si no tienes una así, salta esta prueba y dímelo.
3. Adelanta el DSD hasta 15 segundos antes del final y abre la ruta de señal.
4. Hasta la última nota del DSD tiene que decir que se convierte a PCM. Cuando empieza a oírse la otra, y no antes, cambia.

### 4. Una canción que se corta

1. Elige una canción larga de la nube que **no** hayas escuchado antes ni descargado. Que sea lo último de la cola.
2. A los 5 segundos de sonar, activa el **modo avión**.
3. La música sigue un rato con lo que ya había bajado, y puede quedar en silencio unos segundos mientras lo reintenta (hasta 15; en un DSF, medio minuto; si la conexión se queda colgada en vez de cortarse, puede pasar de un minuto). Después se detiene y aparece un aviso como «La nube dejó de responder y "…" se cortó en 1:32 (¿sin conexión?)».
4. Si la canción alcanza a bajar entera antes del modo avión, suena completa y no hay aviso: repite con una más larga o con una red más lenta.
5. Quita el modo avión y reprodúcela de nuevo: suena entera, sin aviso.
6. **Corte corto.** Con otra canción larga que no hayas escuchado, a los 5 segundos activa el modo avión, cuenta de 4 a 6 segundos y quítalo. La canción sigue hasta el final. Puede haber un silencio breve mientras vuelve la red, pero no salta a la siguiente ni aparece «se cortó». Si el teléfono tarda más de 10 segundos en recuperar la red, puede cortarse con aviso: repite.
7. **Saltar con mala red.** Con otra canción que no hayas escuchado, activa el modo avión, arrastra enseguida la barra hacia el final y a los 4 a 6 segundos quítalo. Suena desde donde la soltaste, y al terminar no aparece «se cortó».
8. **Mover la barra sin red.** Con otra canción larga que no hayas escuchado, a los 5 segundos activa el modo avión. Mueve la barra hacia el final y, sin esperar, muévela cinco o seis veces más a distintos puntos. Toca también pausa y reproducir, y sal y vuelve a entrar a la pantalla. Todo responde enseguida: la app no se congela, Android no dice que Nimbeat no responde y la barra se queda donde la soltaste la última vez. Que no suene nada mientras tanto es normal, y si esperas mucho aparece «se cortó»: también.
9. Repite el paso 8 y enseguida, sin quitar el modo avión, lleva la barra casi al principio, a una parte que ya habías escuchado. Suena desde ahí en unos segundos (en algunos FLAC puede tardar mucho más: si pasa medio minuto en silencio, déjalo). Quita el modo avión, espera a que vuelva la red y mueve la barra a la mitad: suena desde ahí. Si ya había aparecido «se cortó», reproduce la canción de nuevo.
10. Repite el paso 2 y, mientras está en silencio reintentando, toca **Detener** o una canción descargada: responde en unos 3 segundos o menos.
11. En un FLAC que esté entero, arrastra la barra de avance casi hasta el final, tres o cuatro veces. Puede pasar a la siguiente antes de tiempo, pero no aparece «se cortó».

### 5. Descargas

1. Descarga un disco de la nube en **Intermedia** o **Bajo espacio**. A mitad, activa el **modo avión** unos 20 segundos y quítalo.
2. Las canciones que fallaron se cuentan como fallidas, no como descargadas. Pide la descarga otra vez: completa lo que falta.
3. En modo avión, escucha el final de dos o tres de las descargadas. Terminan donde deben y no aparece ningún aviso.
4. Si tienes una carpeta de red (NAS), descarga de ahí un disco en **Máxima** y escucha una canción completa: no se repite el principio a mitad de la canción. Si es un **FTP**, cambia antes la portada o las etiquetas de una canción en el NAS y descárgala sin volver a escanear: se descarga.

### 6. Ecualizador con una canción fuerte

1. **Perilla baja.** Elige una canción moderna muy fuerte. En el ecualizador, preamplificación manual en 0 dB y una banda de graves en +6 dB.
2. Con la barra de Nimbeat a 0 dB aparece «Saturó … muestras». Al pasar a una canción suave, la cuenta empieza de nuevo y el aviso se quita si esa no satura.
3. Volumen · Software y barra en −20 dB, con la misma canción fuerte: el aviso deja de aumentar y los graves suenan limpios.
4. Deja el ecualizador como lo tenías.

## LG G7 y V50 con audífonos con cable

1. Volumen del teléfono bajo. Con **Quad DAC · directo**, repite la prueba 1 (disco sin pausas) y la 2 (ReplayGain).
2. Pon en la cola un DSD y después una canción de 88,2 kHz, como en la prueba 3: el cambio de la etiqueta coincide con lo que se oye. En estos teléfonos la salida tarda más, así que es donde más se notaba.
3. Repite la prueba 4 con el teléfono en modo avión.

## Qué no debería pasar

Si aparece «se cortó» en una canción que siempre has escuchado completa, mándame el informe y, si puedes, el nombre del archivo: puede tener mal escrita la duración, y quiero verlo.
