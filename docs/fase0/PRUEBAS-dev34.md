# Pruebas de la dev34 · Canciones directo al Quad DAC del LG G7 (D-138)

Instala `nimbeat-0.1.0-dev34.apk` encima de la dev33.

**Qué cambia:** con audífonos con cable en el G7, las canciones ya no pasan por el mezclador de Android: van **directo al Quad DAC en 24 bit, a la frecuencia del archivo**. Si Android no da la salida directa, Nimbeat suena por la salida normal y dice por qué. En los demás teléfonos no cambia nada.

**Qué necesitas:** el G7 con audífonos con cable, el Hi-Fi Quad DAC encendido, **LG Music cerrado** (Forzar detención o reiniciar el teléfono) y el PC con `adb` para confirmar.

---

## 1. La opción en Salidas

1. **Ajustes › Salidas › Con cable › Audífonos con cable.**
2. Debajo aparece la tarjeta **Quad DAC · directo** con el interruptor **Usar la salida directa** encendido.
3. **Ajustes Hi-Fi Quad DAC** abre los ajustes de LG.

## 2. Una canción 24/96 (la importante)

1. Pon una canción FLAC de 24 bit / 96 kHz.
2. En **Reproduciendo**, la ruta de señal debe decir **"Directo al Quad DAC"** (en verde), y en sus pasos:
   - Android: "Sin mezclador: salida directa NNN a 96 kHz".
   - Salida: "Quad DAC de Audífonos con cable · PCM 24 bit / 96 kHz".
3. Mientras suena, en el PC:

```bash
adb shell dumpsys media.audio_flinger
```

**Debe aparecer** una salida `type 1 (DIRECT)` con `Sample rate: 96000 Hz`, `HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)`, `Output device: 0x4 (AUDIO_DEVICE_OUT_WIRED_HEADSET)`, y en la lista de pistas una sola, la de Nimbeat.

## 3. Otras frecuencias y el paso entre canciones

1. Pon un álbum de **16 bit / 44,1 kHz** y deja que pase de una canción a otra: no debe haber corte (gapless). La ruta dice "PCM 16 bit / 44,1 kHz · sin conversión" en el motor y "PCM 24 bit / 44,1 kHz" en la salida: los 16 bit van completados con ceros, sin cambiar el sonido.
2. Pon en la cola una de **44,1** y después una de **96** (o de 192): al cambiar, la salida se reabre (puede haber un silencio muy corto) y la ruta muestra la nueva frecuencia.
3. Si tienes un **DSD**: la ruta dice "DSD convertido a PCM" y va directo (DSD64 y DSD128 a 88,2 kHz; DSD256 o más a 176,4 kHz, la misma conversión de siempre).
4. Si tienes un **MP3** o **AAC**: también va directo.

## 4. Volumen, pausa y desconexión

1. Sube y baja con los **botones del teléfono**: el volumen cambia (lo aplica el Quad DAC).
2. **Pausa** y **sigue**: debe retomar sin ruidos.
3. **Desconecta los audífonos** mientras suena: Nimbeat debe pausar (si tienes "Pausar al desconectar" encendido) y, al seguir, sonar por el altavoz. Vuelve a conectar los audífonos y pon play: debe volver a "Directo al Quad DAC".

## 5. Cuando no se puede (respaldo)

1. Abre **LG Music**, pon una canción y **pausa** (no lo cierres).
2. Vuelve a Nimbeat y pon una canción.
3. Debe sonar igual, pero la ruta de señal dice **"Mezclado por Android"** con la nota "Otra app tiene tomado el Quad DAC directo (por ejemplo LG Music, aunque esté en pausa)…". En **Salidas**, la tarjeta dice **NO DISPONIBLE** con el mismo motivo.
4. Cierra LG Music (Forzar detención) y vuelve a poner play en Nimbeat: vuelve a "Directo al Quad DAC".

## 6. Apagar la opción

1. En **Salidas › Audífonos con cable**, apaga **Usar la salida directa** mientras suena.
2. La canción sigue en el mismo punto por el mezclador ("Mezclado por Android").
3. Vuelve a encenderla: sigue en el mismo punto, otra vez directo.

## 7. La prueba de Diagnóstico (corregida)

En dev33 todo salía en amarillo ("igual que el mezclador: confirmar con adb"). Ahora compara con las dos salidas reales del mezclador.

1. **Ajustes › Diagnóstico › Salida directa del teléfono › Abrir prueba.**
2. A **96**, **Directo · 24 bit › Probar**: debe salir en **verde** "Salida directa: corre a 96000 Hz, aparte del mezclador".
3. **Normal (sin pedir nada)** ahora solo informa (gris): en el G7 puede salir "Android le dio una salida aparte del mezclador"; es normal.
4. Cada resultado del informe termina con "mezclador: búfer grande NN a 48000 Hz, rápida NN a 48000 Hz".

---

## Qué me mandas

- El **informe** (Ajustes › Diagnóstico › Copiar informe) después de los pasos 2, 3 y 5.
- El `dumpsys` del paso 2.
- Si algo suena mal (clics, cortes, volumen raro), en qué paso y con qué canción (bits y frecuencia).
- Si puedes, lo mismo en el **V50** (Android 11): no lo he probado ahí.
