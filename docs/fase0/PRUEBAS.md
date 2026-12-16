# Fase 0a: pruebas en el Samsung S24 con el FiiO Q11

Nimbeat Lab es una app de laboratorio, no el reproductor. Sirve para comprobar lo más difícil del proyecto antes de construir encima. Las pruebas en los LG G7/V50 y con el segundo DAC quedan para la fase 0b (más adelante).

## Lo que ya está comprobado

| Prueba | Resultado |
|---|---|
| Exclusivo (USB directo), PCM 16/44,1, 24/88,2 y 24/96 | ✅ Sin silencios, frecuencia confirmada por el DAC |
| Exclusivo, DSD nativo DSD128 y DSD256 | ✅ "Nativo A" (MSB primero); "Nativo B" da ruido, como se esperaba |
| Exclusivo, DoP DSD128 | ✅ Bit-perfect verificado. DSD256 no cabe en DoP con el Q11 |
| Bit-perfect oficial de Android en el S24 | ❌ Samsung solo ofrece mezcladores "normal" |
| Devolver el DAC a Android sin desconectar el cable | ❌ Hay que reconectar el cable (de ahí los modos de D-27) |
| Desconectar el cable en exclusivo y en compartido, negar el permiso | ✅ La app se detiene sin cerrarse |
| Aviso de audio atascado tras liberar el DAC | ✅ |
| Compartido sin mezclador elegido (0.0.4) | ❌ Samsung abre el Q11 fijo a 48 kHz / 24 bits y remuestrea |

## Antes de empezar (Lab 0.0.5)

1. **Cierra Nimbeat Lab por completo** (desde Recientes) e instala `nimbeat-lab-0.0.5.apk` encima.
2. **Desconecta y vuelve a conectar el Q11**, para empezar con el DAC en manos de Android.
3. Pon el **volumen de Android al 100 %** y controla el volumen con la perilla del Q11, empezando bajo.
4. Ten a mano un FLAC **16/44,1**, uno **24/96** y uno **24/88,2** (o 24/176,4).

## Prueba 4: modo compartido sin remuestreo

La salida **Compartido (Android)** pide a Android que abra el Q11 a la frecuencia y resolución del archivo. En la 0.0.4 Android rechazó la solicitud porque a la app le faltaba un permiso; la 0.0.5 lo corrige. Si funciona, Android no remuestrea aunque no sea bit-perfect.

1. Elige **Compartido (Android)**. El Q11 debe quedar elegido solo.
2. Reproduce unos 20 segundos de cada FLAC. En el informe mira la línea **`mezclador`**:
   - 16/44,1 y 24/96: debería decir "Sin remuestreo solicitado".
   - 24/88,2: debería decir que Android no ofrece esa frecuencia y va a remuestrear.
3. Si el Q11 muestra la frecuencia o el formato con su luz o pantalla, anota qué indica en cada archivo.
4. **Con `adb` en el PC** (es la prueba que decide): ejecuta el comando con el FLAC 24/96 sonando y guarda el archivo. Repite con el 16/44,1 sonando, guardándolo con otro nombre. Mándame los dos.

```bash
adb shell dumpsys media.audio_flinger > audioflinger_96.txt
```

5. No reproduzcas DSD en compartido: todavía no se convierte a PCM y se escucharía ruido.

## Prueba 5: diagnóstico del modo exclusivo (hecha en la 0.0.4, no hace falta repetirla)

Sirve para confirmar por qué Android no recupera el DAC.

1. Elige **Exclusivo (USB directo)** → **Conectar DAC USB**. En el informe aparece "Diagnóstico antes de tomar el DAC".
2. Reproduce unos segundos y toca **Liberar DAC**. Unos 2 segundos después aparece "Diagnóstico después de liberar".
3. Elige **Compartido (Android)** y reproduce un FLAC. Lo esperado es silencio y, a los pocos segundos, el aviso **"⚠ Audio atascado"**.
4. Desconecta y vuelve a conectar el cable y reproduce de nuevo en compartido: debe sonar.

## Prueba 6: robustez (hecha en la 0.0.4, no hace falta repetirla)

1. **Desconexión en compartido:** con un FLAC sonando en **Compartido**, desconecta el cable del Q11. La app debe detenerse y **no** seguir sonando por el altavoz del teléfono.
2. **Desconexión en exclusivo:** con un FLAC sonando en **Exclusivo**, desconecta el cable. Debe aparecer "DAC desconectado". Vuelve a conectar, toca **Conectar DAC USB** y reproduce de nuevo.
3. **Formato no admitido:** si tienes un archivo **mono** o de **más de 2 canales**, reprodúcelo en exclusivo. Debe aparecer un error claro, no ruido ni un cierre de la app.

## Enviar los resultados

Al terminar: **4. Informe → Compartir** (o **Copiar**) y pega el texto en el chat. Agrega lo que escuchaste y lo que mostraba el Q11. Si la app se cerró sola en algún momento, dime en qué paso.
