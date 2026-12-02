# Fase 0: guía de pruebas con Nimbeat Lab

Nimbeat Lab es una app de laboratorio, no el reproductor. Sirve para comprobar en tus teléfonos lo más difícil del proyecto: el audio bit-perfect, DoP y DSD nativo con el FiiO Q11, y qué permite el Quad DAC de los LG.

## Antes de empezar

1. **Instala el APK** `app-release.apk` en cada teléfono. Android pedirá permitir apps de origen desconocido.
2. **Copia al teléfono** (en Descargas, por ejemplo) estos archivos de tu biblioteca:
   - un FLAC 16 bit / 44,1 kHz;
   - un FLAC 24 bit / 96 kHz;
   - un FLAC 24 bit / 192 kHz, si tienes;
   - un DSF DSD64 (y un DSD128 si tienes);
   - un DFF, si tienes.
3. ⚠️ **Baja el volumen del Q11 antes de cada prueba de DSD.** Si un modo DSD no es el correcto para el DAC, en vez de música sale **ruido blanco fuerte**. Si pasa, toca **Detener** de inmediato; también es un resultado útil.

## Cómo leer los resultados

- **Silencios** (en la línea "Reproducido"): veces que el audio no llegó a tiempo. Lo ideal es 0.
- **Frecuencia confirmada por el DAC:** lo que el Q11 dice que está usando. Debe ser igual a la pedida.
- **Frecuencia medida:** lo que el Q11 está consumiendo según su feedback. Debe estar muy cerca de la pedida (±0,1 %).
- **Feedback rechazados:** debe ser 0 o casi 0.
- **DoP como prueba de bit-perfect:** si el Q11 reproduce DSD por DoP y suena normal, la ruta es bit-perfect, porque cualquier bit alterado rompe los marcadores DoP y el DAC no lo reconocería como DSD. Si el Q11 tiene una luz o indicador de formato, anota qué muestra en cada prueba.

## Prueba A: Samsung S24 + Q11 por USB directo

1. Conecta el Q11 al S24, abre Nimbeat Lab, elige **USB directo** y toca **Conectar DAC USB**. Acepta el permiso.
   - En el informe aparece el DAC con sus *alt settings*, formatos y frecuencias. Desde ese momento Android deja de usar el Q11.
2. Elige el **FLAC 24/96** → **Reproducir**. Escucha unos 30 segundos y luego **Detener**.
3. Repite con el **FLAC 16/44,1** y el **FLAC 24/192**.
4. **DSD por DoP:** elige el DSF, modo DSD **DoP** → Reproducir.
5. **DSD nativo:** con el volumen bajo, modo **Nativo A** → Reproducir. Si hay ruido, detén y prueba **Nativo B**. Anota cuál suena bien, o si ninguno.
   - Si sale el error "El DAC no anuncia DSD nativo estándar", también es un dato: el Q11 podría usar un alt setting propio. En el informe del DAC mira qué alt settings existen y prueba escribiendo su número en **Alt setting**.
6. Repite el paso 4 con el DFF y con DSD128, si tienes.

## Prueba B: Samsung S24 + Q11 con bit-perfect de Android 14+

1. **Desconecta y vuelve a conectar el Q11**, para que Android lo recupere después de la prueba A.
2. Elige **Android bit-perfect** → **Actualizar dispositivos** → elige el **Q11 (USB)**.
3. Reproduce el **FLAC 24/96** y luego el **FLAC 16/44,1**.
   - En el informe mira `bitPerfect`, `mixerAttributesSupported` y `activeMixer`.
4. Reproduce el **DSF en DoP**. Si suena música (no ruido), la ruta bit-perfect de Samsung funciona de verdad.

## Prueba C: LG V50 y LG G7

1. Toca **Sonda de salidas** con audífonos con cable conectados. El informe dice qué frecuencias y formatos anuncia la salida del Quad DAC y si un AudioTrack de 192 kHz queda abierto a 192 kHz.
2. Con audífonos con cable: elige **Android normal** → la salida de audífonos → reproduce el **FLAC 24/192**. Anota si el teléfono muestra algún aviso o indicador de Hi-Fi o Quad DAC.
3. Con el **Q11 por USB directo** (con un adaptador OTG): repite los pasos 1, 2 y 4 de la prueba A. Esto es lo que confirma que el driver propio funciona en Android 9, 10 y 11.

## Enviar los resultados

Al terminar en cada teléfono: **4. Informe → Compartir** (o **Copiar**) y pega el texto en el chat. Agrega también lo que escuchaste: si sonó bien, si hubo cortes o ruido, qué modo DSD funcionó y qué mostraba el Q11.
