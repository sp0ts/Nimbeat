# Fase 0a: pruebas en el Samsung S24 con el FiiO Q11

Nimbeat Lab es una app de laboratorio, no el reproductor. Sirve para comprobar lo más difícil del proyecto: si nuestro driver USB y el modo bit-perfect de Android entregan el audio intacto al Q11. Las pruebas en los LG G7/V50 y con el segundo DAC quedan para la fase 0b (más adelante).

## Antes de empezar

1. **Instala el APK** en el S24 (`nimbeat-lab-0.0.3.apk`). Android pedirá permitir apps de origen desconocido. Si ya tenías otra versión, se instala encima. **Antes de instalar, cierra Nimbeat Lab por completo** (desde Recientes) para que suelte el DAC.
2. **Copia al teléfono** (en Descargas, por ejemplo) estos archivos de tu biblioteca:
   - un FLAC 16 bit / 44,1 kHz;
   - un FLAC 24 bit / 96 kHz de **al menos 5 minutos** (para la prueba larga);
   - un FLAC 24 bit / 192 kHz, si tienes;
   - un DSF DSD64 (y un DSD128 si tienes);
   - un DFF, si tienes.
3. ⚠️ **Baja el volumen del Q11 antes de cada prueba de DSD.** Si un modo DSD no es el correcto, en vez de música sale **ruido blanco fuerte**. Si pasa, toca **Detener** de inmediato; también es un resultado útil.

## Cómo leer los resultados

- **Silencios** (en la línea "Reproducido"): veces que el audio no llegó a tiempo al DAC. Lo ideal es 0.
- **Frecuencia confirmada por el DAC:** lo que el Q11 dice estar usando. Debe ser igual a la pedida.
- **Frecuencia medida:** lo que el Q11 consume según su feedback. Debe estar muy cerca de la pedida (±0,1 %).
- **Feedback rechazados** y **URB con error:** deben ser 0 o casi 0.
- **DoP como prueba de bit-perfect:** si el Q11 reproduce un DSD por DoP y suena música, ningún remuestreo ni ajuste de volumen tocó la señal, porque eso rompería los marcadores DoP y el DAC no lo reconocería como DSD. Si el Q11 tiene una luz o indicador de formato, anota qué muestra en cada prueba.

## Prueba 1: USB directo (nuestro driver)

1. Conecta el Q11 al S24 y abre Nimbeat Lab. Elige **USB directo** y toca **Conectar DAC USB**. Acepta el permiso.
   - En el informe aparecen los *alt settings*, formatos y frecuencias del Q11. Desde ese momento Android deja de usar el DAC, hasta que toques **Liberar DAC** o elijas una salida Android.
2. **Prueba larga (la más importante):** reproduce el **FLAC 24/96 completo** (5 minutos o más). Al final anota cuántos silencios hubo y si escuchaste algún clic o corte.
3. Reproduce unos 30 segundos de **FLAC 16/44,1** y de **FLAC 24/192**.
4. **DSD por DoP:** elige el DSF, modo DSD **DoP** → Reproducir. Haz lo mismo con el DFF y el DSD128, si tienes.
5. **DSD nativo:** con el volumen bajo, modo **Nativo A** → Reproducir. Si hay ruido, detén y prueba **Nativo B**. Anota cuál suena bien, o si ninguno.
   - Si aparece "El DAC no anuncia DSD nativo estándar", también es un dato: mira en el informe del DAC qué alt settings existen y prueba escribiendo su número en **Alt setting**.

## Prueba 2: bit-perfect oficial de Android

Ya sabemos que el S24 no ofrece mezclador bit-perfect con el Q11. Esta prueba ahora comprueba que **Android recupera el DAC** sin desconectar el cable y que las salidas Android suenan.

1. Viniendo de la prueba 1, **sin desconectar el cable**, elige **Android bit-perfect**. La app suelta el Q11 sola: en el informe aparecen "DAC devuelto a Android" y, unos 2 segundos después, "Salidas USB de Android tras liberar". El Q11 debe quedar elegido solo.
2. Reproduce 30 segundos de **FLAC 24/96** y de **FLAC 16/44,1**. Anota si suena. En el informe mira `bitPerfect`, `trackSampleRate` y `routedDevice`.
3. Con el volumen **muy bajo**, reproduce el **DSF en DoP**. Lo esperado en el S24 es **ruido**, porque Android mezcla y altera los marcadores DoP. Detén apenas lo oigas: confirma que esa ruta no es bit-perfect.
4. Repite el paso 2 con **Android normal**.
5. Vuelve a **USB directo** → **Conectar DAC USB** y reproduce unos segundos. Luego toca **Liberar DAC** y comprueba que el Q11 vuelve a sonar con **Android normal**.

## Prueba 3: robustez

Con el volumen bajo:

1. **Desconexión en USB directo:** reproduce un FLAC por USB directo y desconecta el cable del Q11 a mitad de la canción. La app debe mostrar un error y detenerse sin cerrarse. Vuelve a conectar, toca **Reconectar DAC** y reproduce de nuevo.
2. **Desconexión en Android bit-perfect:** igual que el paso anterior, pero con **Android bit-perfect**. La app debe detenerse y **no** debe seguir sonando por el altavoz del teléfono.
3. **Permiso negado:** desconecta y conecta el Q11, toca **Conectar DAC USB** y esta vez **rechaza** el permiso. La app debe decir "Permiso denegado" y seguir funcionando.
4. **Formato no admitido:** si tienes un archivo **mono** o de **más de 2 canales**, reprodúcelo por USB directo. Debe aparecer un error claro, no ruido ni un cierre de la app.

## Enviar los resultados

Al terminar: **4. Informe → Compartir** (o **Copiar**) y pega el texto en el chat. Agrega lo que escuchaste: si sonó bien, si hubo cortes o ruido, qué modo DSD funcionó y qué mostraba el Q11. Si la app se cerró sola en algún momento, dime en qué paso.
