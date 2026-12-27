# Encargo 4C: permisos al iniciar + opciones de Bluetooth (UI)
Permisos: ver la sección «comprobación de permisos al iniciar» de 3-parte3-permisos-bluetooth.md (se mueve de 4B a 4C).

Bluetooth (el usuario conectó un audífono en el S24 y no ve ninguna opción de códec, frecuencia, bits ni kbps). Leído en fbbd352:
- La fila «Códec Bluetooth» solo sale si btAddress(key) != null (Outputs.kt:154 y :361). btAddress exige una dirección válida.
- La clave sale de AudioDeviceInfo.address (Player.kt:508). Sin BLUETOOTH_CONNECT Android la da vacía o tapada (Utils.anonymizeBluetoothAddress:
  "XX:XX:XX:XX:EE:FF"; visto en el jar de Android 16; el camino nativo de getDevices no se pudo leer aquí).
- El permiso solo se pide DENTRO de esa hoja (Outputs.kt:645) -> círculo: sin permiso no hay fila, sin fila no se pide. Sospecha principal,
  por confirmar con el usuario.
- Mostrar siempre la fila con unos audífonos Bluetooth conectados; dentro, decir qué falta (permiso, autorización de Android 14+, LE Audio sin
  códec A2DP, el fabricante no lo permite). Al dar el permiso, refrescar la lista (la clave cambia de tapada/nombre a dirección: no perder perfil/nombre).
- En modo «Sistema» no se ve ninguna opción de códec/frecuencia/bits/kbps: solo tras elegir Fijo o Según la canción. Mostrar lo que hay y qué admite.
- kbps: solo LDAC se puede elegir. Códecs de Samsung (SSC) y tipos desconocidos: nombre correcto, no «códec 255».
- LE Audio (tipos 26, 27, 30) no usa A2DP: decirlo.
- Pruebas: sin permiso, dirección tapada, vacía, con permiso, sin autorizar, LE Audio.

## CONFIRMADO por el usuario (S24, Sony WH-1000XM4)
Tras dar «Dispositivos cercanos» la fila apareció. La causa es el círculo del permiso. No informó aún si cambiar códec/kbps funciona.
El XM4 admite SBC, AAC y LDAC (no aptX).

## Más datos del usuario (S24 + XM4)
LDAC quedó aplicado, pero «Ahora» muestra frecuencia y bits y NO los kbps. Pide que aparezcan.
- BtCodecs.Config.text solo pone kbps si codecSpecific1 está en 1000..1003 (ldacName). En su S24 llega otro valor (¿0?) -> null -> no se muestra.
- Ojo: apply() exige c.specific1 == want.specific1 para LDAC: con ese valor daría Ignored («Android lo aceptó pero quedó…») aunque haya quedado bien.
- Hacer: si Android informa la calidad, mostrarla. Si no, mostrar la pedida dejando claro que Android no la confirma; nunca darla por medida.
  Registrar en Diagnóstico el codecSpecific1 crudo (y 2..4). Adaptable: varía solo, Android no informa el valor del momento.
- LDAC nominal: 990/660/330 kbps a 48 y 96 kHz; 909/606/303 a 44,1 y 88,2. Mostrar los que correspondan a la frecuencia.
- AAC, SBC, aptX: Android no informa el bitrate por esta vía: decirlo o no mostrarlo, sin inventar.
- También en la ruta de señal (Outputs.kt:886) y en la fila.

## Dato nuevo: «Aplicar ahora» no muestra ningún mensaje; la música para un instante y sigue
Sin btNote -> no hubo Ignored ni Refused: o Done, o BtPlan.same(st.current, want) y no se pidió nada.
Deducción (leída, por confirmar): en BtCodecSheet, q = p.ldac ?: current.specific1 ?: 1003; con specific1 desconocido,
qs.indexOfFirst{}.coerceAtLeast(0) = 0 -> «990» se VE elegido sin que nadie lo haya elegido. p.ldac sigue 0 y want() copia
current.specific1 -> same() -> no se pide nada. O sea: la calidad no se envió nunca.
- Corregir: nada marcado si no se conoce la calidad (o la real); nunca marcar 990 por defecto.
- Prueba: specific1=0, ldac=0 -> ninguna opción marcada; tocar 990 -> se pide 1000.
- «Aplicar ahora» debe decir siempre qué pasó (quedó…, ya estaba…, no cambió…), y no reabrir la salida si no hay nada que cambiar.
Se le pidió al usuario tocar 660 y luego 990 para comprobarlo.

## Captura del usuario: (no incluida)
Modo «Según la canción», LDAC, «Ahora: LDAC · 24 bit / 44.1 kHz» sin kbps, 990 marcado, sin ningún mensaje. No se sabe si es antes o después de
tocar 660 -> 990. Si fue después y sonando, tendría que salir el mensaje de Ignored: comprobar por qué no.
- applyBtNow/setBtProfile sin sonar: applyFixed solo actúa en FIXED; en «Según la canción» no se pide nada hasta reproducir y no se dice.
- El modo se llama «Android» en pantalla (yo le dije «Sistema»).
- El único DAC en la lista es «TTGK Technology Hi-MAX», no el FiiO Q11: aclarar con el usuario qué DAC usó en las pruebas USB.

## Confirmado con el registro (S24, Android 17)
- «Pedido LDAC · 24 bit / 96 kHz: quedó LDAC…» (sin calidad en el pedido): p.ldac=0, la calidad nunca se pidió. 990 marcado en falso: CONFIRMADO.
- «Pedido LDAC adaptativo · 24/44,1: Android lo aceptó pero quedó LDAC · 24 bit / 44.1 kHz»: pedida la calidad 1003, Android no la devuelve -> falso «no quedó».
  El S24 no informa codecSpecific1: comparar solo tipo, frecuencia y bits, y decir «pedido X; Android no lo confirma».
