# Parte 3: permisos al iniciar y Bluetooth (sin empezar)

> Encargo tal como se dio, con las rutas adaptadas. Lo que diga `docs/RETOMAR.md` manda sobre esto. `docs/retomar/…` se lee en la rama `pr14-retomar`.

Implementas el encargo 4C de Nimbeat (reproductor Android; Kotlin, Jetpack Compose): comprobación de permisos al iniciar y opciones del códec Bluetooth. No termines hasta completarlo. Lo revisará otro agente. Responde en español simple.

## Punto de partida
- `<repositorio>`, rama `huemulmeister/vigilant-edison-46ui7i`, HEAD 0a19082. Otros dos agentes trabajan en worktrees aparte; el reproductor (`Player.kt`) está en revisión y puede recibir correcciones: tócalo solo en las funciones de Bluetooth (`refreshLocal`, `btAddress`, `setBtProfile`, `applyBtNow`, `refreshBt`, `applyFixed`, `startBluetooth`) y con cambios chicos.
- Lee `CLAUDE.md`, `docs/mapa/README.md`, `ajustes.md`, `sonido-y-salidas.md` y lo que el mapa indique del asistente; en `docs/DECISIONS.md` D-117, D-121, D-139, D-141, D-151, D-272, D-276, D-299 y D-344. Notas y datos del usuario: `docs/retomar/encargos/3b-datos-bluetooth.md`. Lo que mostraba su captura está descrito en esas notas.
- Usuario: S24 con Android 17 (app con targetSdk 36), Sony WH-1000XM4; también LG V50 (Android 11) y G7 (9/10).

## Parte 1. Permisos al iniciar (pedido del usuario)
«solicitar los permisos correspondientes en el inicio de la aplicación, hacer una comprobación de permisos, notificaciones, batería, acceso a almacenamiento o los que sean requisitos».
- Un paso corto en el asistente de primer inicio. Para quien ya lo pasó, se muestra **una sola vez** al abrir la app si falta algo. Y una página permanente en Ajustes con el estado de cada uno. Usa los componentes y el estilo que ya existen.
- **Notificaciones** (Android 13+): pedir el permiso; si está bloqueado para siempre, botón que abre el ajuste. Coordínalo con `askNotificationsForDownloads` para no pedir dos veces.
- **Batería:** decir si Android la tiene restringida (`isBackgroundRestricted`, `isIgnoringBatteryOptimizations`) y abrir el ajuste del sistema. No uses `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Google Play lo limita). «Optimizada» es normal: solo es problema si está restringida.
- **Dispositivos cercanos** (`BLUETOOTH_CONNECT`, Android 12+): se puede dar desde ahí, explicando para qué: elegir el códec de los audífonos.
- **Almacenamiento:** Nimbeat no usa permiso general, porque la persona elige carpetas (SAF). Comprobar que las guardadas siguen accesibles y, si no, ofrecer elegirlas de nuevo.
- **DAC USB:** solo informar: Android lo pide al conectarlo.
- Nada bloquea el uso de la app, no insiste tras un «no», y no pide varios permisos de golpe sin explicar. Sin permisos en versiones de Android donde no existen.

## Parte 2. Códec Bluetooth
Confirmado con el teléfono del usuario:
1. La fila «Códec Bluetooth» solo aparece si Android da la dirección, y para eso hace falta `BLUETOOTH_CONNECT`, que solo se pide **dentro** de esa hoja. Sin permiso no hay forma de llegar. Muéstrala siempre que haya audífonos Bluetooth conectados y, dentro, di qué falta (permiso; autorizar los audífonos en Android 14+; LE Audio, que no usa A2DP; el fabricante no lo permite). Al dar el permiso, la lista se refresca y no se pierden el nombre ni el perfil guardados aunque cambie la clave (dirección vacía, tapada `XX:XX:XX:XX:…` o nombre → dirección). Si está sonando, no se corta.
2. En «Calidad LDAC», cuando no se conoce la calidad se marca **990** sin que nadie la haya elegido (`indexOfFirst{}.coerceAtLeast(0)`), tocarla no hace nada porque ya figura marcada, y nunca se pide. No marques lo que no se sabe; tocar 990 debe pedir 1000.
3. El S24 no devuelve `codecSpecific1` (la calidad): tras pedirla, Nimbeat cree que «Android lo aceptó pero quedó» otra cosa. Compara solo lo que Android informa. Si no informa la calidad, muestra la pedida y di que Android no la confirma; nunca la presentes como medida.
4. **Muestra los kbps** en «Ahora», en la fila y en la ruta de señal (pedido del usuario): los que correspondan a la frecuencia: 990/660/330 a 48 y 96 kHz, 909/606/303 a 44,1 y 88,2. «Adaptable»: sin número. AAC, SBC y aptX: no inventar; di que Android no lo informa, donde quepa.
5. «Aplicar ahora» dice siempre qué pasó (quedó así, ya estaba así, no se pudo y por qué) y no reabre la salida si no hay nada que cambiar. En «Según la canción» sin música sonando, di que se aplica al reproducir.
6. En modo «Android» muestra también el códec en uso y lo que admiten los audífonos.
7. Diagnóstico: valores crudos (tipo, frecuencia, bits, `codecSpecific1` a `4`), sin la dirección completa de los audífonos.
8. Códecs de Samsung (SSC) o desconocidos: un nombre que se entienda, no «códec 255».
9. En la pantalla en español el decimal salía «44.1»: usa el formato del idioma elegido, de forma consistente con el resto.

## Reglas
- Primero la prueba que falla, después el cambio. Pruebas de pantalla y de lógica: sin permiso, dirección tapada, vacía, con permiso, sin autorizar, LE Audio, calidad desconocida, Android 9, 12, 13 y 17 (o la más alta que soporte Robolectric aquí). No debilites, saltes ni desactives pruebas.
- Textos en español e inglés, cortos y sin jerga. Accesibles (lector de pantalla, letra grande).
- Decisiones nuevas desde **D-345**, pocas y claras. Actualiza el mapa y agrega tus pasos a `docs/fase8/PRUEBAS-robustez.md`, para alguien que no programa. Actualiza en `CLAUDE.md` **solo** la línea de dispositivos de prueba: S24 con Android 17, y agrega el DAC TTGK Hi-MAX.
- Un commit por parte, en cuanto esté probada. Mensajes en español que terminen con:
```
<las líneas de atribución que indique tu sesión>
```
  Ningún otro identificador de modelo en el repositorio. No uses `git add -A`. **Sin push ni GitHub.** No lances otros agentes. No desactives la verificación TLS. Detén solo procesos tuyos. Temporales en `<carpeta temporal>/pr4c`.

## Comprobación final
```
docs/retomar/entorno/gradle.sh <repositorio> <carpeta temporal>/pr4c.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
docs/retomar/entorno/gradle.sh <repositorio> <carpeta temporal>/pr4c-apk.log :app:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). 4 núcleos y 15 GB compartidos: lo largo, en segundo plano. GitHub corre también las capturas de fidelidad (`NIMBEAT_SHOTS`): si cambias una pantalla que capturan, córrelas (mira `docs/mapa/pruebas-y-compilacion.md` y `.github/workflows/android.yml`) y mira las imágenes nuevas en claro, oscuro, español e inglés.

**Informe:** lo dudoso primero; qué cambió y qué verá el usuario; decisiones que podría querer cambiar; pruebas y resultados reales; qué solo se comprueba en el teléfono; commits; `git status` limpio. Incluye la ruta de 2 o 3 capturas de las pantallas nuevas en tu carpeta temporal.


# Datos del teléfono del usuario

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
