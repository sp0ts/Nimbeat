# Fase 1d: pruebas de la sesión multimedia

**Nimbeat 0.1.0-dev11** agrega:

- la **reproducción en segundo plano**, con notificación, pantalla de bloqueo y Bluetooth;
- los **botones de volumen con la app cerrada** en Exclusivo;
- el **foco de audio**: pausa con otras apps y con llamadas;
- la **pausa larga**, que cierra la salida para ahorrar batería.

También trae lo de la dev10 que quedó sin probar: el reloj del DAC (D-114) y la sección Avanzado (D-115).

Se instala encima de la versión anterior.

## Antes de empezar

1. Instala `nimbeat-0.1.0-dev11.apk`.
2. Ten a mano una carpeta con un álbum etiquetado (FLAC con portada, si puedes) y un DSF.
3. Baja la perilla del DAC antes de las pruebas de volumen.
4. Si la notificación no aparece, revisa en Ajustes de Android que Nimbeat tenga permiso de notificaciones.

## Prueba 1: segundo plano y notificación

Hazla con la salida en **Exclusivo** y repítela en **Compartido**.

1. Reproduce el álbum. Debe aparecer la notificación con título, artista, álbum y portada. En la pantalla de Nimbeat, el título y el artista también salen de las etiquetas.
2. Desde la notificación, prueba:
   - pausa y reproducir;
   - siguiente y anterior;
   - mover la barra de posición.

   La pantalla de Nimbeat debe seguir lo mismo.
3. Ve a la pantalla de inicio y apaga la pantalla. **Déjalo sonar al menos 10 minutos.** No debe cortarse.
   - Me interesa sobre todo en Exclusivo: es la prueba de que el teléfono no se duerme con el USB directo.
4. Con la pantalla bloqueada, usa los controles de la pantalla de bloqueo.
5. Cierra Nimbeat desde recientes mientras suena: **debe seguir sonando**. Toca la notificación: vuelve a abrir Nimbeat en el mismo punto.

## Prueba 2: volumen con la app cerrada (Exclusivo)

1. En Exclusivo, con Volumen en **Automático**, reproduce un FLAC y ve a la pantalla de inicio.
2. Pulsa los botones de volumen del teléfono:
   - el panel de volumen de Android debe mostrar la barra de Nimbeat (30 pasos);
   - cada toque mueve 2 dB en el DAC (o en digital, si el DAC no acepta volumen por USB).
3. Repite con la pantalla apagada.
4. Abre Nimbeat: la barra de volumen debe estar donde la dejaste.
5. Con un **DSF nativo o DoP** (volumen fijo), los botones no deben cambiar nada.
6. En **Compartido**, los botones mueven el volumen de Android como siempre.

## Prueba 3: otras apps y llamadas

1. Con Nimbeat sonando, abre YouTube y reproduce un video: **Nimbeat se pausa**. Vuelve y dale a reproducir.
2. Con Nimbeat sonando, provoca una interrupción corta: una llamada, un audio de WhatsApp o el asistente de Google. Nimbeat se pausa y **retoma solo** al terminar.
3. Una notificación con sonido no debe pausar.
4. En **Sistema** con audífonos Bluetooth:
   - los botones de los audífonos hacen pausa, reproducir y siguiente;
   - al apagar los audífonos, Nimbeat **se pausa** (antes se detenía).

## Prueba 4: pausa larga

1. En Exclusivo, pausa y espera **más de 5 minutos**.
   - La pantalla de Nimbeat dice "En pausa larga".
   - La notificación sigue en pausa en el mismo punto.
   - El DAC deja de recibir audio (en el Q11, la luz de frecuencia puede cambiar o apagarse).
2. Dale a reproducir desde la notificación: debe seguir **en el mismo punto**.
3. Pausa más de 5 minutos y cierra Nimbeat desde recientes:
   - la notificación se va;
   - el DAC vuelve a Android.

## Prueba 5: reloj del DAC (pendiente de la dev10)

Con el HiMAX en Exclusivo:

1. Reproduce un 44,1 y un 96 kHz. En las estadísticas debe decir **"Reloj: fuente 30 · válido"** (o "no informa") y sonar bien.
2. Abre **Salida · Avanzado (experimental)**: debe ofrecer Auto, 27 y 30.
   - Con **27** debe volver a sonar mal (es el reloj del micrófono).
   - Vuelve a **Auto**.
3. Con el Q11: todo como antes. La sección Avanzado no aparece si el Q11 tiene un solo reloj.

## Enviar los resultados

Toca **Copiar informe** y pégalo en el chat. Lo que más me interesa:

- si se cortó algo con la pantalla apagada en Exclusivo;
- si los botones de volumen funcionaron con la app cerrada;
- si la pausa larga reanudó en el punto correcto;
- el reloj del HiMAX.
