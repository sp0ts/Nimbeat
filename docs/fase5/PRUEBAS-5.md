# Pruebas dev22: ecualizador, balance, crossfeed y ReplayGain (fase 5)

Instala la dev22 encima de la dev21. La biblioteca y los ajustes se conservan.

El ecualizador se abre desde tres lugares: **Ajustes › 06 Ecualizador**, **Ajustes › Salidas › Abrir ecualizador** y **Reproduciendo › Ecualizador › Abrir ›**. Cada salida tiene el suyo: lo que configures con el Q11 no cambia el del altavoz.

## Prueba 1: el ecualizador con el Q11 en Exclusivo

1. Conecta el Q11 en Exclusivo y reproduce un FLAC. La ruta de señal dice **Bit-perfect**.
2. Abre el ecualizador y toca el preset **Más graves**. Debe sonar con más graves **al instante, sin clic ni corte**.
3. La ruta de señal ahora dice **Sin pérdida, procesado** y muestra las etapas *Ecualizador* (con la preamplificación) y *Volumen*.
4. Arrastra varios puntos de la curva mientras suena: el cambio se oye en vivo, sin chasquidos.
5. Cambia entre **5, 10, 15** y **Paramétrico**: la forma de la curva se mantiene parecida.
6. Apaga el interruptor del ecualizador: vuelve **Bit-perfect** y suena igual que antes del paso 2.

## Prueba 2: saturación y preamplificación

1. Con **Preamplificación automática**, sube varias bandas graves al máximo (+15 dB) y reproduce algo fuerte.
2. No debe distorsionar: la preamplificación baja sola (el número se ve bajo la curva).
3. Cambia a **Manual**, deja la preamplificación en 0 dB y repite. Debería distorsionar y aparecer el aviso **"Saturó N muestras"**. Es el comportamiento esperado.

## Prueba 3: un ecualizador por salida

1. Con el Q11 deja el preset **Voces**.
2. Cambia al **altavoz** desde *Reproducir en*: el ecualizador del altavoz está aparte (apagado si nunca lo usaste).
3. Vuelve al Q11: vuelve **Voces** solo.

## Prueba 4: AutoEQ e importar

1. En **Presets**, toca **Buscar en AutoEQ**. La primera vez baja el índice (unos segundos).
2. Busca un audífono que tengas (por ejemplo, el modelo de tus IEM) y elígelo: se carga como preset paramétrico con su preamplificación.
3. Si tienes un `ParametricEQ.txt` o un archivo de Equalizer APO, prueba **Importar archivo**.
4. Toca **Guardar como…**, ponle nombre y comprueba que aparece entre los presets. **Borrar** lo quita.

## Prueba 5: crossfeed y balance (con audífonos)

1. **Crossfeed:** pon **Medio** con una grabación muy separada (rock de los 60, jazz antiguo). Los instrumentos que suenan solo en un oído se acercan al centro. **Fuerte** se nota más.
2. **Balance:** mueve la barra hacia un lado: el otro canal baja. Al extremo, ese canal se silencia. **Centrar** lo deja como estaba.

## Prueba 6: DSD con el ecualizador

1. Con el Q11 en Exclusivo y el ecualizador encendido, reproduce un DSF. Por defecto se convierte a PCM y se ecualiza: la ruta de señal lo indica.
2. En el ecualizador, tarjeta **DSD**, elige **Nativo sin procesar**. La canción sigue en el mismo punto, pero ahora va en DSD nativo (o DoP) y la etapa *Ecualizador* dice que no se aplica.

## Prueba 7: ReplayGain

1. Ajustes › **Reproducción › ReplayGain**: elige **Automático**.
2. Reproduce un álbum en orden: la ruta de señal muestra la etapa *ReplayGain* con **álbum** y los dB aplicados.
3. Activa aleatorio: pasa a **canción**.
4. Si tienes canciones sin etiquetas ReplayGain, prueba **Canciones sin etiquetas: −6 dB**.
5. Vuelve a **Apagado**: regresa el bit-perfect.

## Prueba 8: Chromecast o DLNA (si tienes a mano)

1. Con el ecualizador encendido en el equipo de la red, reproduce una canción. En la ruta de señal, **Envío** dice "Nimbeat lo convierte a …, porque el ecualizador está activo".
2. Cambia el preset mientras suena: se aplica en vivo.
3. Encender o apagar el ecualizador en un equipo de la red se nota desde la **canción siguiente**.

Lo que más me sirve: las pruebas 1 (que no haya clics al cambiar), 4 (AutoEQ con tu audífono) y 6 (DSD). Si algo suena mal, copia el informe de **Diagnóstico** justo después.
