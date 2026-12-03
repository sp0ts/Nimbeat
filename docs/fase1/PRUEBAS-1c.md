# Fase 1c: pruebas en el Samsung S24 con el FiiO Q11

**Nimbeat 0.1.0-dev5** agrega:

- el modo **Automático** del DAC (ahora es el modo por defecto);
- la **conversión** de frecuencia y de DSD a PCM hecha por Nimbeat;
- el **volumen** en modo exclusivo.

Se instala encima de la versión anterior. Sigue sin haber reproducción en segundo plano (llega en la 1d): deja la app abierta.

## Antes de empezar

1. Instala `nimbeat-0.1.0-dev5.apk`.
2. Ten a mano:
   - un FLAC 16/44,1;
   - un FLAC 24/96;
   - un FLAC 24/88,2 (o 24/176,4);
   - un DSF (DSD64 o DSD128);
   - si puedes, un álbum gapless a 88,2 kHz.
3. **Antes de cada prueba de volumen, baja la perilla del Q11.** Si algo falla, que no te suene fuerte en los oídos.

## Prueba 1: Automático

1. Conecta el Q11 y deja la salida en **Auto**. Reproduce el FLAC 16/44,1 y después el 24/96.
   - Debe ir por **Compartido**: la ruta de señal dice *AAudio* y el texto debajo de la salida dice "Ahora en compartido".
   - Otra app (YouTube, por ejemplo) debe poder sonar por el DAC al mismo tiempo.
2. Reproduce el FLAC 24/88,2 o el DSF.
   - Debe pasar a **Exclusivo** (USB directo) y decir el motivo (por ejemplo, "Android no ofrece 88,2 kHz para este DAC" o "la pista es DSD64").
   - El Q11 debe mostrar 88,2 kHz o DSD.
3. Vuelve a un FLAC de 44,1: **se queda en Exclusivo**. Es lo esperado: no vuelve solo a Compartido.
4. Desconecta y reconecta el cable: vuelve a Compartido.

## Prueba 2: conversión en Compartido

Elige **Compartido** a mano.

1. FLAC 24/88,2:
   - la ruta de señal debe mostrar *Remuestreado por Nimbeat* y la línea *Conversión: soxr muy alta calidad 88,2 kHz → 96 kHz*;
   - el Q11 debe mostrar 96 kHz;
   - ya no debe aparecer "Android remuestrea".
2. Si tienes el álbum gapless a 88,2: el paso entre pistas debe seguir **sin silencio ni clic**.
3. DSF:
   - debe sonar (antes daba error), con *DSD convertido a PCM*;
   - la conversión dice "DSD64 → PCM 352,8 kHz (FIR propio) → soxr muy alta calidad 352,8 kHz → 96 kHz" (Android no ofrece 88,2: se va directo a 96);
   - suena unos 6 dB más bajo que un PCM normal. Es correcto: es el nivel estándar del DSD.
4. Haz seek y pausa con el 88,2 y con el DSF: deben responder igual que con los demás archivos.

## Prueba 3: volumen en Exclusivo

Elige **Exclusivo**. Aparece la tarjeta de volumen con tres modos: *Automático*, *Solo el DAC* y *Software*.

1. Mira el informe (*Copiar informe*): la línea **Volumen** dice si el Q11 acepta volumen por USB. Me interesa mucho ese dato.
2. **Automático:**
   - Con PCM, mueve la barra y prueba los botones de volumen del teléfono (cada toque mueve 2 dB). El sonido debe bajar y subir suave, sin saltos ni clics.
   - Si el Q11 acepta volumen por USB, la ruta de señal sigue *bit-perfect* y el volumen lo hace el DAC.
   - Si no lo acepta, aparece *Volumen digital con dither*.
3. **Al 100 % (0 dB) en modo Software:** la ruta de señal vuelve a decir *bit-perfect*. Al bajar un poco, cambia a *Volumen digital con dither*.
4. **Solo el DAC:** la barra no toca la señal (o mueve el volumen USB del Q11). La ruta queda bit-perfect.
5. **DSF en modo Software:** el DSD se convierte a PCM a 88,2 kHz para poder bajarle el volumen. El Q11 muestra 88,2 kHz, no DSD. En *Automático* o *Solo el DAC* el DSF vuelve a ir nativo o por DoP.
6. Cierra y abre la app: la salida, el modo de volumen y el nivel deben mantenerse.

## Prueba 4: volumen en Compartido y Sistema

En estos modos la barra mueve el volumen de Android: debe moverse junto con el indicador de volumen del teléfono.

## Enviar los resultados

Toca **Copiar informe** y pégalo en el chat. Lo que más me interesa:

- si el Q11 acepta volumen por USB;
- si Automático pasó a Exclusivo cuando debía;
- cómo sonaron el 88,2 y el DSF convertidos;
- si hubo clics al mover el volumen.
