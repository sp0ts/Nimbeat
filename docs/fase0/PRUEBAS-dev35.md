# Pruebas de la dev35 · Códec Bluetooth por audífono (D-139) + Quad DAC (dev34)

Instala `nimbeat-0.1.0-dev35.apk` encima de la versión que tengas. Esta guía junta las dos cosas por probar: el **códec Bluetooth** (nuevo) y la **salida directa al Quad DAC** del G7 (dev34, guía `PRUEBAS-dev34.md`, que sigue valiendo tal cual).

**Qué cambia:** en **Ajustes › Salidas › Bluetooth › (tus audífonos)** aparece la tarjeta **Códec Bluetooth**. Ahí eliges cómo quieres el códec de esos audífonos y Nimbeat lo recuerda:

- **Android:** Nimbeat no toca nada (como hasta ahora).
- **Fijo:** eliges códec, frecuencia, bits y, con LDAC, la calidad. Se aplica al conectar los audífonos y al reproducir.
- **Según la canción:** en cada canción, el códec toma la frecuencia del archivo (o la más cercana que admita) y 24 bit si puede. Al cambiar de frecuencia entre canciones hay un corte breve.

**Qué necesitas:** audífonos Bluetooth con más de un códec (ideal: LDAC o aptX HD) y, si puedes, el PC con `adb`.

---

## 1. Permisos y autorización

1. Abre la tarjeta **Códec Bluetooth** con los audífonos conectados.
2. Si pide **Permitir** ("dispositivos cercanos"), acéptalo.
3. **Solo en el S24 (Android 14 o más):** aparece **Autorizar estos audífonos**. Tócalo; sale una ventana del sistema con tus audífonos: elígelos y acepta. Sin esto Android no deja cambiar el códec.
4. La tarjeta debe mostrar **"Ahora: …"** con el códec actual (por ejemplo "LDAC adaptativo · 24 bit / 96 kHz") y la insignia arriba a la derecha.

**Debe:** leer el códec. Si dice "No se pudo leer el códec: …", anota el texto completo.

## 2. Modo Fijo

1. Elige **Fijo**, luego un códec (por ejemplo **LDAC**), **96** kHz, **24** bits y calidad **990**.
2. Toca **Aplicar ahora**. Tras unos segundos, **Leer de nuevo**.
3. "Ahora:" debe decir lo que elegiste. Compruébalo también en **Opciones de desarrollador › Códec de audio Bluetooth** del teléfono.
4. Cambia a **AAC** (o SBC) y repite: debe cambiar.
5. Apaga y prende los audífonos (o desconecta y reconecta). Unos segundos después de conectarse, el códec debe volver solo a lo elegido.

## 3. Modo Según la canción

1. Elige **Según la canción** y un códec que admita varias frecuencias (LDAC o aptX HD).
2. Pon una canción de 44,1 kHz, luego una de 96 kHz y luego una de 48 kHz.
3. En **Reproduciendo › ruta de señal**, el paso **Bluetooth** debe decir el códec con la frecuencia de cada canción (por ejemplo "Códec LDAC 990 kbps · 24 bit / 96 kHz").
4. Si sale **"Android convierte X → Y"**, anótalo: significa que Android no ajustó su salida al códec.

Si tienes el PC, mientras suena la de 96 kHz:

```bash
adb shell dumpsys bluetooth_manager | grep -i -A3 "codec"
```

## 4. Si el teléfono no lo permite

Si un cambio no queda, Nimbeat igual suena y avisa: "Se pidió X pero quedó Y" o "No se pudo cambiar el códec (…)". El detalle queda en **Ajustes › Diagnóstico › informe**, con líneas "Códec Bluetooth". Mándame ese informe si algo no cambia.

## 5. Quad DAC (dev34, en el G7)

Haz la guía `docs/fase0/PRUEBAS-dev34.md` completa (canción 24/96 con `dumpsys`, 16 bit, cambio de frecuencia, DSD, LG Music abierto, interruptor apagado). No cambió nada respecto a la dev34.

---

**Qué mandarme:** por cada teléfono (S24, V50, G7) y audífono: si leyó el códec, si Fijo cambió y quedó al reconectar, si Según la canción siguió las frecuencias, y el informe si algo falló. Del G7, lo del Quad DAC.
