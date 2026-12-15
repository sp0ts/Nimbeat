# Pruebas de la dev33 · Salida directa al Quad DAC del LG G7 (D-137)

Instala `nimbeat-0.1.0-dev33.apk` encima de la dev32. No cambia nada más de la app: es solo una prueba.

**Qué es:** hoy, en el G7, Android mezcla el audio de Nimbeat a 48 kHz / 16 bit antes de mandarlo al Quad DAC (lo vimos en tu volcado de `adb`). Esta versión trae una página de prueba que intenta abrir la **salida directa** del teléfono, la misma que usan UAPP y Poweramp, y hace sonar un tono por ella. Las canciones todavía **no** suenan por ahí: primero hay que saber si el G7 lo acepta.

**Qué necesitas:** el G7 con audífonos con cable, el **Hi-Fi Quad DAC encendido**, y el PC con `adb` para confirmar.

---

## 1. Abrir la prueba

1. **Ajustes › Diagnóstico › Salida directa del teléfono › Abrir prueba.**
2. Mira la tarjeta **Este teléfono**:
   - "Equipo: LGE LM-G710… Android 9 (API 28)".
   - "Salida ahora: audífonos con cable". Si dice altavoz o Bluetooth, conecta los audífonos con cable.
   - **"Funciones del sistema: encontradas"** y debajo un nombre largo que empieza con `_ZN7android10AudioTrack3set…`.
     Si en cambio dice "Faltan funciones…", la prueba no puede seguir: mándame el informe tal cual (paso 5).
3. Si quieres revisar el Quad DAC, **Abrir ajustes Hi-Fi** te lleva a los ajustes de LG.

## 2. La referencia: el mezclador de Android

1. **Baja el volumen** del teléfono a la mitad o menos: el tono es suave, pero es un tono continuo.
2. En **Frecuencia del tono**, deja **96**.
3. En **Mezclador de Android**, toca **Probar**. Suena un tono de 440 Hz.
4. Debe aparecer en gris algo como "Mezclador: salida 13 a 48000 Hz". Ese número de salida es el del mezclador.
5. Toca **Detener**.

## 3. Directo · 24 bit (el importante)

1. Con **96** elegido, en **Directo · 24 bit** toca **Probar**.
2. Mientras suena, en el PC:

```bash
adb shell dumpsys media.audio_flinger
```

3. Toca **Detener**.

**Qué puede pasar:**
- **En verde, "Salida directa: corre a 96000 Hz, aparte del mezclador":** ¡funciona! En el volcado debe aparecer un `Output thread … type 1 (DIRECT)` con `Sample rate: 96000 Hz` y `HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)`, sin `Standby` y con los audífonos como dispositivo.
- **En rojo, "Va al mezclador":** Android no dio la salida directa; el volcado sigue mostrando `type 0 (MIXER)` a 48000 Hz.
- **En rojo, "Android no lo aceptó (código …)":** anota el código.
- **La app se cierra sola:** al abrir de nuevo la prueba aparece "La prueba anterior no terminó". También me sirve: cuéntamelo.

## 4. Las demás variantes

Repite el paso 3 (con `dumpsys` cuando salga en verde o amarillo) con:

1. **Directo · 24 bit en 32** y **Directo · 32 bit**, a 96.
2. **Directo · 24 bit** a **44,1** y a **192**. Si alcanzas, también a **384**.
3. **Directo · 24 bit** a **48**: aquí el mezclador también corre a 48 kHz, así que la app no puede distinguirlas y lo marca en amarillo: solo `dumpsys` lo confirma (`type 1 (DIRECT)`).

Mientras suena por directo, prueba que llegue una notificación: dime si suena, si se corta el tono o si no pasa nada.

## 5. Mandarme los resultados

1. **Ajustes › Diagnóstico › Copiar informe** (o **Compartir**). Al final trae la sección "Salida directa (prueba)" con cada intento.
2. Además, el volcado de `dumpsys` de al menos un intento directo (el de 24 bit a 96), igual que la vez anterior.
3. Si tienes un momento, también:

```bash
adb shell cat /vendor/etc/audio_output_policy.conf
```

```bash
adb shell settings get global hifi_mode
```

## Si tienes el V50 a mano

La misma prueba sirve en el V50 (Android 11). Mándame su informe aparte.

---

**Qué viene después:** si el G7 da la salida directa, el siguiente paso (con tu aprobación) es que las canciones suenen por ahí: una salida "Quad DAC · directo" en el motor, solo con audífonos con cable, que vuelve sola al mezclador si algo falla. Si no la da, lo dejamos anotado y el cartel "Mezclado por Android" sigue siendo lo correcto.
