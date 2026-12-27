# Encargos dados a los subagentes

> Copia textual de la sesión anterior. Las rutas de `/tmp`, `/opt` y `/root` eran de su máquina y ya no existen.

---

# 1. PR 1: volumen y foco (2026-12-25T06:43 UTC · Agent · opus · high)

Eres el implementador del PR 1 de las correcciones del motor de audio de Nimbeat (reproductor Android bit-perfect, Kotlin + C++). Repositorio: /home/user/Nimbeat, rama local `huemulmeister/vigilant-edison-46ui7i`, que hoy es igual a `main` (d1aac0a). Trabaja ahí mismo. No termines hasta completar todo el encargo o hasta tener un bloqueo real que debas explicar.

## Antes de empezar
- Lee /home/user/Nimbeat/CLAUDE.md, docs/mapa/README.md y solo los mapas que te señale (motor y reproducción).
- Lee la auditoría completa: /root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md. Tu encargo es SOLO el hallazgo 1 («Evitar música antes de aplicar el volumen y obtener el foco»). El usuario aprobó este PR.
- Decisiones que mandan (docs/DECISIONS.md): D-26 y D-112 (volumen en exclusivo: hardware/software/fijo, -60 a 0 dB), D-14, D-28/D-30 (DSD y DoP), D-116 (foco), D-124/D-125 (perfiles y volumen por dispositivo), D-138 (Quad DAC). No las contradigas; si crees que hay que hacerlo, no lo hagas y dilo en tu informe.

## El problema
En `Player.kt`, `startExclusive` llama `engine.usbStart()` y el hilo USB empieza a pedir muestras. Después vienen `began()` (que pide el foco de audio) y `setupVolume()` (que aplica el volumen: software en el motor, o hardware por USB en otra corrutina cuyo resultado se ignora). `Engine::prepare` inicia la ganancia con el objetivo anterior. Resultado: los primeros instantes pueden sonar a 0 dB o a un volumen viejo, y sin foco. La auditoría lo reprodujo con un tono de pico 0,8: 0,800 al inicio frente a 0,0253 estable.

## Comportamiento exigido
1. Desde el primer cuadro de música se respeta la ganancia acordada: sin rampa desde 0 dB ni desde el volumen de otro dispositivo o modo.
2. No sale música sin foco de audio. Si se niega, queda en pausa, como hoy.
3. Volumen por hardware: la música no empieza hasta que el DAC acepta la orden. Si hace falta tener la interfaz abierta o en marcha para enviarla, se envía el silencio adecuado al formato (PCM, DoP con sus marcadores, DSD nativo 0x69 o el que ya use el motor). Si la orden falla, queda en pausa y se informa al usuario; nunca suena a todo volumen por un fallo. Piensa qué pasa cuando el usuario pulsa reproducir después: debe reintentar la orden, no saltársela, y no debe quedar atrapado sin salida.
4. Órdenes de volumen en serie por conexión: gana la última, y se descarta la respuesta o la orden que pertenezca a un DAC anterior.
5. Revisa TODOS los caminos que arrancan o reanudan salida, no solo `startExclusive`: Compartido, Sistema, Quad DAC de LG (salida directa), cambio de formato entre pistas (`onOutputEnded`/advance), cambio de salida o de DAC, reanudación tras pausa, retorno del foco tras una interrupción, y cambio de `volumeMode` mientras suena. En los que no tengan el problema no cambies nada, y explícalo en el informe.
6. Ningún fallo provoca una subida automática de volumen.
7. Se conserva intacto lo que funciona: bit a bit al 100 % sin DSP, gapless, DoP y DSD, y el resto de las pruebas.

Diseño sugerido (puedes mejorarlo con criterio): separar configuración, armado e inicio. Por ejemplo, arrancar la salida en pausa/silencio en el motor, decidir el control de volumen, aplicar la ganancia inicial de golpe (sin rampa) antes de soltar la música, obtener el foco y recién entonces soltar. Elige la solución más pequeña y clara que cumpla todo. La lógica decidible conviene en funciones o clases puras que se puedan probar sin Android (mira cómo están hechas `BtPlan` y sus pruebas).

## Límites
- No toques los hallazgos 2 a 5 ni la tabla de robustez, y no dividas `Player.kt`. Si una fila de robustez es imprescindible para esto (p. ej. comprobar el resultado de la escritura del volumen USB, o no bloquear el hilo principal con ella), haz lo mínimo y dilo. Otros problemas que encuentres: anótalos en el informe, sin corregirlos.
- Otra rama (Windows) está modificando `engine/`: evita `decoder/`, y en `Engine.cpp`/`Engine.h` haz cambios pequeños y localizados. No cambies `openFile` ni `decodeChunk` salvo necesidad. Nada de `thread_local` con destructor.
- El hilo de audio no debe reservar memoria, esperar candados ni registrar texto por culpa de tu cambio.
- No debilites ni quites pruebas. Código, comentarios y textos en español como el resto del repositorio; los textos de interfaz van en los recursos de todos los idiomas existentes.
- Comentarios breves, con el estilo del código que los rodea. Sin secretos.

## Pruebas
- Primero escribe la prueba que falla con el código actual, comprueba que falla por el motivo correcto y luego corrige. En C++, en `engine/src/test/cpp/host_tests.cpp`: primer cuadro con la ganancia pedida; silencio correcto en PCM, DoP y DSD mientras está armado; nada de música antes de soltar; volumen anterior distinto del nuevo.
- En Kotlin (`app/src/test`), pruebas JVM de la lógica de la aceptación: retraso y rechazo de la primera orden, cambio de DAC con una orden en vuelo, foco denegado, pérdida de foco y reanudación.
- Compila las bibliotecas del host con `engine/ffmpeg/build.sh host` y `engine/soxr/build.sh host` (carpetas ignoradas por git; compruébalo) y corre `engine/src/test/cpp/run.sh`. Si LeakSanitizer falla solo por el entorno, usa `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1` y dilo.
- Intenta compilar y probar la app como en `.github/workflows/android.yml`. No hay SDK de Android instalado, pero la red parece permitir dl.google.com y maven.google.com: instala el SDK, el NDK y CMake necesarios fuera del repositorio (por ejemplo en /opt/android-sdk o en tu carpeta temporal) y ejecuta al menos la compilación de Kotlin y las pruebas unitarias; si puedes, también la parte nativa. Si no es posible, di exactamente qué lo impidió. No desactives la verificación TLS; ante problemas de red lee /root/.ccr/README.md. Usa el escritorio temporal /tmp/claude-0/s/419623225895/scratchpad para lo temporal.
- Lo que solo se comprueba con un teléfono y un DAC no lo des por probado.

## Documentación
- Actualiza el mapa si agregas, mueves o renombras funciones o archivos, y corre `python3 docs/mapa/lineas.py` (mira qué comprueba .github/workflows/mapa.yml).
- Registra la decisión en docs/DECISIONS.md, en el lugar y con el estilo de las últimas. Usa **D-288** (y D-289 si hace falta): D-281 a D-287 ya los usa la rama de Windows, no los reutilices.
- Crea o amplía una guía corta en `docs/` con lo que el usuario debe probar en el S24 con el FiiO Q11 y en los LG (mira cómo se llaman las guías que ya existen). Pasos concretos y qué debería oír o ver, empezando siempre con volumen bajo.

## Git
Haz commits locales pequeños y claros en español, en la rama actual. **No hagas push ni abras PR, no comentes en GitHub**: antes lo revisará otro agente. Termina cada mensaje de commit con estas dos líneas, sin mencionar ningún otro identificador de modelo:
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww

No dejes archivos sueltos en el repositorio (`git status` limpio al final). No lances otros subagentes.

## Informe final
En español y conciso: qué cambiaste y por qué, archivos y funciones; cómo queda cada camino de arranque del punto 5; salida real de las pruebas (la que fallaba antes y después, batería completa, compilación de Android); qué no pudiste probar; riesgos o dudas; problemas ajenos que viste; lista de commits; y dónde quedaron el SDK y las bibliotecas compiladas, con los comandos exactos para repetir las pruebas.

---

# 2. Reanudar el encargo del PR 1 (2026-12-25T14:03 UTC · SendMessage)

Continúa el encargo del PR 1 donde lo dejaste: te detuvo el límite de uso, que ya se restableció.
Estado actual del repositorio: rama huemulmeister/vigilant-edison-46ui7i, sin commits ni cambios sin guardar, y sin las bibliotecas del host (engine/ffmpeg/out y engine/soxr/out no existen). Comprueba también si sigue en disco lo que hubieras instalado fuera del repositorio. El encargo, los límites y el informe final son los mismos. Haz commits locales pequeños a medida que cada parte quede probada, para no perder avance si vuelve a cortarse.

---

# 3. Revisión limpia del PR 1 (2026-12-25T15:38 UTC · Agent · opus · high)

Eres el revisor independiente del PR 1 de las correcciones del motor de audio de Nimbeat (reproductor Android bit-perfect, Kotlin + C++). No escribiste este código. Tu trabajo es comprobar por tu cuenta si cumple, probarlo y decidir si se aprueba. Repositorio: /home/user/Nimbeat, rama local `huemulmeister/vigilant-edison-46ui7i`. Los cambios son `git diff origin/main...HEAD` (origin/main = d1aac0a).

## Contexto que debes leer
- /home/user/Nimbeat/CLAUDE.md, docs/mapa/README.md y los mapas que señale.
- El hallazgo 1 de la auditoría: /root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md. El PR trata SOLO ese hallazgo; los hallazgos 2 a 5, la tabla de robustez y la división de Player.kt quedan fuera a propósito.
- Decisiones: D-14, D-26, D-28, D-29, D-30, D-112, D-116, D-124, D-125, D-138 en docs/DECISIONS.md. Los números D-281 a D-287 los usa otra rama; este PR empieza en D-288.
- No des por ciertos los mensajes de commit, los comentarios ni D-288: compruébalos contra el código.

## Criterios de aceptación
1. Desde el primer cuadro de música se respeta la ganancia acordada, sin rampa desde 0 dB ni desde el volumen de otro dispositivo o modo.
2. No sale música sin foco de audio. Si se niega, queda en pausa.
3. Volumen por hardware: la música no empieza hasta que el DAC acepta la orden; mientras tanto, silencio válido para el formato (PCM, DoP con marcadores, DSD nativo). Si falla, queda en pausa e informa. Reproducir después reintenta, no se la salta, y el usuario no queda atrapado.
4. Órdenes de volumen en serie por conexión: gana la última; se descarta lo de un DAC anterior.
5. Cumple en TODOS los caminos que arrancan, reanudan o reabren salida: Exclusivo, Compartido, Sistema, Bluetooth, Quad DAC, cambio de formato, cambio de salida, de DAC, de reloj o de modo de volumen, reanudar tras pausa, retorno del foco, saltar de canción en pausa.
6. Ningún fallo sube el volumen por su cuenta.
7. Se conserva: bit a bit al 100 % sin DSP, gapless, DoP y DSD, la posición y los demás comportamientos.
8. El hilo de audio no reserva memoria, espera candados ni registra texto por culpa del cambio. La interfaz no se bloquea.

## Qué hacer
- Lee el diff completo y sigue cada camino en el código real, también los que el diff no toca. Busca con mala intención: carreras entre corrutinas, el candado `ops`, el hilo principal y el de audio; órdenes en vuelo al detener, liberar el DAC o cambiar de salida; cancelaciones; estados de pausa incoherentes entre la interfaz, la sesión de medios y el motor; esperas sin límite (¿y si el DAC no responde?); pérdida del wakelock o del foco; pulsaciones rápidas de Reproducir y Pausa; órdenes de pausa que llegan mientras se espera el volumen; que la música no quede muda para siempre por un estado olvidado; fundidos y clics al arrancar.
- Repite las pruebas tú mismo. Comprueba que las pruebas nuevas fallan sin la corrección (revierte temporalmente el código de producción en una copia o worktree fuera del repositorio) y que comprueban lo que dicen. Escribe ensayos temporales propios para los casos que te preocupen, sobre todo los que las pruebas no cubran.
- Hay informes de fallos intermitentes: `AppScreensTest.quadDacCard`, `AppScreensTest.btCodecCard` y `OfflineTest.qualitiesConvertAndReplace`. Averigua, con el código y con corridas repetidas, si este PR tiene algo que ver. No aceptes «es inestable» sin una causa razonada.
- Revisa los textos de los dos idiomas, la guía de pruebas del usuario (que sea segura para sus oídos, correcta y clara), D-288 y el mapa.
- Fíjate también en lo que se cambió de más: código sin uso, complejidad evitable, comentarios que no corresponden.

## Cómo compilar y probar
```
# Motor (bibliotecas del host ya compiladas en engine/*/out)
cd /home/user/Nimbeat && ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
# Caché local de Maven: déjalo corriendo en segundo plano, y detenlo al terminar
python3 -I /opt/nimbeat-mvn/mirror.py
# App: run.sh <registro> <tareas de gradle>. Una corrida a la vez.
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Lee esos dos scripts antes de usarlos. SDK en /opt/android-sdk. Mira también qué exige .github/workflows/android.yml. Temporales en /tmp/claude-0/s/419623225895/scratchpad. No desactives la verificación TLS.

## Límites
No cambies el código del repositorio, no hagas commits, push, PR ni comentarios en GitHub: los errores los corrige otro. Al terminar, `git status` limpio y en la misma rama y commit. No lances otros subagentes. Lo que requiere teléfono o DAC no lo des por probado.

## Informe final (en español, conciso)
- **Veredicto:** APROBADO o CAMBIOS NECESARIOS.
- **Bloquean:** solo errores reales que introduce el PR o incumplimientos de los criterios en los caminos del criterio 5, cada uno con archivo:línea, la secuencia concreta que lo produce, cómo lo comprobaste (reproducido o solo leído) y una corrección sugerida.
- **Menores:** igual, breves.
- **Problemas anteriores al PR** que viste y quedan fuera.
- **Tabla de criterios 1 a 8:** cumple o no, y con qué evidencia.
- **Pruebas corridas** con su resultado real, y qué no se pudo probar.

---

# 4. Corrección 1 del PR 1 (2026-12-25T16:58 UTC · Agent · opus · high)

Corriges los errores que encontró la revisión del PR 1 de Nimbeat (reproductor Android bit-perfect, Kotlin + C++). Repositorio: /home/user/Nimbeat, rama local `huemulmeister/vigilant-edison-46ui7i`, commit d920b53. El PR son los 5 commits sobre origin/main (d1aac0a): `git diff origin/main...HEAD`. Trata solo el hallazgo 1 de /root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md: la salida se abre callada, se aplica el volumen (si lo lleva el DAC, se espera a que lo acepte), se pide el foco y recién ahí se suelta la música. Lee CLAUDE.md, D-288 en docs/DECISIONS.md, `SoundGate.kt`, sus usos en `Player.kt` (app/src/main/java/app/nimbeat/player/) y las pruebas `SoundGateTest` y `PlayerStartTest`.

## Bloquean
**B1. La música sale con el volumen anterior, o sin volumen aceptado, si hay una orden al DAC pendiente.** `SoundGate.dac()` no borra `agreed` mientras espera, y `resume()`, el salto a otra canción en pausa (`playIndex`) y el retorno del foco confían en `agreed`.
- A: suena a −5 dB, se pausa, se baja a −45 y se toca Reproducir antes de que el DAC conteste: sale a −5 dB.
- A2: igual eligiendo otra canción en pausa.
- C: se mueve la barra mientras se prepara la salida; `volumeControl` es NONE, se llama `digital(1.0)` y `agreed` queda en true; Pausa y Reproducir durante la espera sueltan la música con el motor a 1,0 y sin orden aceptada.

**B2. Se pierde la pausa pedida mientras se espera el volumen al reanudar.** Durante la espera `paused` sigue en true, `pause()` no hace nada y la corrutina de `resume()` suelta después.
- Tras un rechazo: Reproducir y luego Pausa → suena. En el primer arranque: Pausa, Reproducir, Pausa → suena. Tras un rechazo: Reproducir y luego Detener → suena un instante. Mira también Detener durante la espera de otros caminos (arranque, salto en pausa).

El revisor dejó un parche que pasa sus ensayos: /tmp/claude-0/s/419623225895/scratchpad/fix.patch, y los ensayos: /tmp/claude-0/s/419623225895/scratchpad/ensayos-revisor.kt (PlayerStartTest más pruebas `rev*`). Son una propuesta: entiende la causa, comprueba que no abra otro hueco (cancelar con una orden en vuelo, música muda para siempre, bajar el volumen mientras SÍ suena no debe callarla) y elige la forma más simple y clara. Si dejas invariantes en un solo sitio (SoundGate), mejor que repartidos por Player.

## Menores que también corriges
1. Reproducir durante una llamada: Android niega el foco y `setPausedState(true)` borra `resumeOnFocus`, así que al colgar no sigue sola. Debe seguir sola (respetando el ajuste `resumeAfterInterruption`), y una pausa explícita del usuario debe anularlo.
2. Una interrupción pasajera durante la espera del primer volumen tampoco se retoma sola (`began` vuelve a llamar a `setPausedState(true)`). Debe retomarse.
3. El aviso «El DAC no aceptó el volumen» sigue en pantalla cuando ya suena, tras elegir Software y tocar Reproducir. Quítalo sin borrar otros mensajes ajenos que correspondan.
4. docs/fase8/PRUEBAS-arranque-volumen.md, prueba 2.5: al pasar del DAC a Software, el DAC se queda en −40 y se suma otro −40 mientras se esté en Software. Dilo claro: se oirá mucho más bajo o casi nada mientras dure, y vuelve al regresar a Automático. No cambies ese comportamiento, es anterior al PR.
5. D-288 y la prueba 4 de la guía deben describir lo que hace el código al terminar.

No corrijas problemas anteriores al PR (pausa pedida mientras se abre la canción antes de `playing`; cambiar de salida en pausa empieza a sonar; llamadas nativas en el hilo principal), salvo que tu arreglo pase justo por ahí; dilo si es el caso.

## Pruebas
- Lleva al repositorio, con nombres claros en el estilo de las existentes, las pruebas de A, A2, C, las de B2 y las de los menores 1 a 3. Comprueba primero que fallan con d920b53 y por el motivo correcto.
- Corre también un ensayo al azar (acciones: barra, pausa, reproducir, saltar, detener, foco perdido y recuperado, DAC lento o que rechaza) con el invariante: nunca suena con una ganancia mayor que la pedida vigente al soltar, ni sin foco, ni después de una pausa o un detener; y, si no hay rechazo ni foco negado, Reproducir termina sonando. Deja en el repositorio una versión corta y determinista (semillas fijas) si aporta y no es lenta.
- Corre después todo:
```
cd /home/user/Nimbeat && ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh   # solo si tocas engine/
python3 -I /opt/nimbeat-mvn/mirror.py    # caché local de Maven, en segundo plano; detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/cor.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/cor.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/cor.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
Una corrida de Gradle a la vez. Son inestables ya en `main`, ajenas a este PR: `AppScreensTest.quadDacCard`, `AppScreensTest.btCodecCard` y `OfflineTest.qualitiesConvertAndReplace`; si fallan, repítelas e infórmalo, sin tocarlas. Temporales en /tmp/claude-0/s/419623225895/scratchpad.

## Límites
Evita `engine/` salvo necesidad: otra rama lo está cambiando. No debilites pruebas. Textos en todos los idiomas existentes. Comentarios breves en español con el estilo del entorno. No lances subagentes. Commits locales pequeños en español, **sin push, PR ni comentarios en GitHub**, y sin reescribir los commits anteriores. Termina cada mensaje con estas dos líneas, sin otro identificador de modelo:
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
Deja `git status` limpio.

## Informe final (español, conciso)
Qué cambiaste para cada punto y por qué así; qué pruebas agregaste y cómo fallaban antes; resultados reales de todo lo corrido; qué no se pudo probar; riesgos; commits.

---

# 5. Segunda revisión del PR 1 (2026-12-25T17:20 UTC · Agent · opus · high)

Eres el revisor independiente del PR 1 de las correcciones del motor de audio de Nimbeat (reproductor Android bit-perfect, Kotlin + C++). No escribiste este código. Decide si se aprueba, comprobándolo y probándolo por tu cuenta. Repositorio: /home/user/Nimbeat, rama local `huemulmeister/vigilant-edison-46ui7i`. El PR es `git diff origin/main...HEAD` (origin/main = d1aac0a). Es la segunda ronda: una revisión anterior pidió cambios sobre d920b53 y los últimos 3 commits (`git diff d920b53 HEAD`) los corrigen. Revisa el PR completo, con más detalle en esos 3 commits, que cambiaron bastante `SoundGate.kt` y `Player.kt`.

## Lee
CLAUDE.md, docs/mapa/README.md y los mapas que señale; el hallazgo 1 de /root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md (el PR trata SOLO ese; los demás y la tabla de robustez quedan fuera a propósito); y D-14, D-26, D-28, D-29, D-30, D-112, D-116, D-124, D-125, D-138 en docs/DECISIONS.md. D-281 a D-287 los usa otra rama. No des por ciertos los commits, comentarios ni D-288: compruébalos.

## Criterios de aceptación
1. Desde el primer cuadro de música se respeta la ganancia vigente, sin rampa desde 0 dB ni desde otro dispositivo o modo.
2. No sale música sin foco. Si se niega, queda en pausa.
3. Volumen por hardware: la música no empieza hasta que el DAC acepta la orden; mientras, silencio válido (PCM, DoP, DSD nativo). Si falla, pausa e informa. Reproducir reintenta y nadie queda atrapado.
4. Órdenes en serie por conexión: gana la última; se descarta lo de un DAC anterior.
5. Se cumple en TODOS los caminos que arrancan, reanudan o reabren: Exclusivo, Compartido, Sistema, Bluetooth, Quad DAC, cambio de formato, de salida, de DAC, de reloj o de modo de volumen, reanudar, retorno del foco, saltar en pausa.
6. Ningún fallo sube el volumen por su cuenta.
7. Se conserva: bit a bit al 100 % sin DSP, gapless, DoP y DSD, posición, pausa y reanudación tras interrupciones, y lo demás.
8. El hilo de audio no reserva memoria, espera ni registra texto por el cambio. La interfaz no se bloquea.

La ronda anterior reprodujo y pidió corregir: (B1) con una orden al DAC pendiente, Reproducir, saltar en pausa o el retorno del foco soltaban la música con el volumen anterior, o sin volumen aceptado si la barra se movía durante la preparación; (B2) una Pausa o Detener durante la espera del volumen se perdía; (menores) tocar Reproducir durante una llamada anulaba la reanudación automática; una interrupción durante la espera del primer volumen no se retomaba; el aviso de volumen rechazado seguía visible mientras sonaba; la guía 2.5 y D-288 no describían la realidad.

## Qué hacer
- Lee el diff y sigue los caminos en el código real. Busca carreras entre corrutinas, `ops`, el hilo principal y el de audio; órdenes en vuelo al detener, liberar o cambiar de DAC; estados incoherentes entre interfaz, sesión de medios (¿qué estado publica mientras espera?) y motor; esperas sin límite; música muda para siempre; wakelock y foco perdidos o retenidos de más; pulsaciones rápidas de Reproducir, Pausa, Detener y Siguiente; pausa larga (cierre automático) durante estas esperas; temporizador de apagado; retomar tras `suspended`; órdenes que lleguen desde Android Auto, widget o notificación. Y sobre todo **regresiones** que introduzca la reescritura de la espera (Detener, canciones en cola de `playIndex`, Reproducir después de Detener).
- Repite las pruebas. Comprueba que las nuevas fallan sin la corrección (en una copia o worktree fuera del repositorio) y que prueban lo que dicen. Escribe ensayos temporales propios para lo que no cubran, incluido uno al azar escrito por ti.
- El fragmento 4.4 de la guía afirma cómo se comporta Android al colgar si se negó el foco: valora si es correcto.
- Revisa textos, guía (segura para los oídos), D-288, mapa, y si algo sobra o es más complejo de lo necesario.

## Cómo probar
```
cd /home/user/Nimbeat && ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché local de Maven, en segundo plano; detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev2.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev2.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev2.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Lee los scripts antes de usarlos; una corrida de Gradle a la vez. Mira qué exige .github/workflows/android.yml, incluidas las capturas. Ya se comprobó que `AppScreensTest.quadDacCard`, `AppScreensTest.btCodecCard` y `OfflineTest.qualitiesConvertAndReplace` pueden fallar a veces también en `main`: no lo vuelvas a investigar, solo repítelas si fallan. Temporales en /tmp/claude-0/s/419623225895/scratchpad (hay ensayos de otros; no los uses hasta haber formado tu propio juicio).

## Límites
No cambies el código del repositorio ni hagas commits, push, PR ni comentarios en GitHub. Al terminar, `git status` limpio, misma rama y mismo commit. No lances subagentes. Lo que requiere teléfono o DAC no lo des por probado.

## Informe final (español, conciso)
- **Veredicto:** APROBADO o CAMBIOS NECESARIOS.
- **Bloquean:** solo errores reales que introduce el PR o incumplimientos de los criterios que un usuario pueda sufrir, con archivo:línea, secuencia concreta, cómo lo comprobaste (reproducido o leído) y corrección sugerida. No infles menores ni rebajes errores reales.
- **Menores**, breves.
- **Problemas anteriores al PR**, fuera de alcance.
- **Criterios 1 a 8:** cumple o no, y evidencia.
- **Pruebas corridas** con resultado real, y lo que no se pudo probar.

---

# 6. Corrección final del PR 1 (2026-12-25T18:28 UTC · Agent · opus · high)

Trabajas en `/home/user/Nimbeat` (reproductor Android Kotlin + motor C++), rama local `huemulmeister/vigilant-edison-46ui7i`, commit 45a2246, 8 commits sobre `origin/main` (d1aac0a). Lee `CLAUDE.md`, D-288 en `docs/DECISIONS.md`, `docs/mapa/README.md` y `git diff origin/main...HEAD`. Escribe todo en español.

## Contexto
El PR 1 hace que la música salga solo con su volumen aplicado (si lo lleva el DAC, se espera su aceptación) y con foco de audio. Una segunda revisión lo aprobó, pero halló una regresión y detalles menores. Tu encargo es cerrarlos, y nada más. Los hallazgos son de otro agente: compruébalos en el código antes de corregir y, si alguno es falso, dilo.

## Qué corregir (`app/src/main/java/app/nimbeat/player/Player.kt` y `SoundGate.kt`)
1. **Regresión, la principal: se pierde una Pausa o un Detener pedidos mientras se espera al DAC si antes hubo otra orden en cola.** `halted` guarda la última orden de la persona. `playIndex` ya la respeta, pero:
   - `setQueue` (tocar una canción de la biblioteca) espera su turno y luego llama a `playIndex`, que pone `halted = false` y borra la Pausa o el Detener posterior al toque.
   - `selectOutput`, `selectClock`, `reopenHere` y `selectVolumeMode` llaman a `stopLocked()`, que quita la pausa, y después reabren sin mirar `halted`.
   - Secuencia: arranque esperando al DAC → tocar otra canción (o cambiar salida/reloj/modo) → Pausa o Detener → el DAC contesta → no debe sonar.
   Hay una propuesta probada en `/tmp/claude-0/s/419623225895/scratchpad/rev2/propuesta-cola.patch`; úsala solo como referencia y elige lo más simple y correcto. Busca con `grep` cualquier otro camino con el mismo hueco (todo lo que llame a `stopLocked`, `fullStart` o `playIndex`). Distingue un inicio pedido por la persona de uno automático (fin de pista, salto de una bloqueada, reapertura). Cuidado con no crear el fallo contrario: que Reproducir, tocar una canción o el botón de siguiente después de Pausa/Detener se quede sin sonar.
   No cambies lo que ya pasaba en `main` y no es del encargo: por ejemplo, cambiar de salida con la música ya en pausa hoy empieza a sonar. Si tu corrección lo resuelve de forma natural y segura, puede quedar así, pero dilo con claridad en el informe y en D-288.
2. **Un rechazo del DAC que llega después de Detener** muestra «quedó en pausa…» con todo detenido y deja `paused = true` con `playing = false`. Al detener, la orden pendiente debe dejar de contar (también si ya se pasó a un equipo de red/Chromecast).
3. **D-288 no es exacta** sobre Pausa mientras espera: durante el arranque `busy` está activo y los botones de la app no responden (`PlayingScreen.kt`, `RootScreen.kt`); sí la notificación, los audífonos y el widget. Al reanudar funcionan todos. Comprueba y corrige el texto.
4. **Guía `docs/fase8/PRUEBAS-arranque-volumen.md`, paso 4.3:** durante la llamada Nimbeat ya está en pausa, así que el botón de los audífonos controla la llamada o llega como Reproducir. Quita el paso o reemplázalo por uno que una persona sin conocimientos técnicos pueda hacer sin confundirse. Mantén coherente el resto de la numeración y las referencias.
5. **`live` conserva la posición de la canción anterior mientras se espera al DAC**; pausar en ese momento guarda en la sesión la canción nueva con la posición vieja. Compruébalo leyendo; corrígelo solo si es cosa de este PR y el arreglo es chico. Si ya pasaba en `main` o requiere más, déjalo e infórmalo.

No toques `engine/` ni refactorices. Otros problemas que veas: solo infórmalos.

## Pruebas
Primero la prueba que falla con 45a2246, después la corrección. Agrega a `PlayerStartTest.kt` / `SoundGateTest.kt`: `setQueue` → Pausa, `setQueue` → Detener, cambio de salida/reloj/modo/reapertura → Pausa y → Detener, rechazo tras Detener, y los contrarios (Pausa/Detener → tocar canción → suena). Asegúrate además de que las secuencias al azar existentes incluyan `setQueue` y los cambios de salida/reloj/modo; hay ensayos del revisor en `/tmp/claude-0/s/419623225895/scratchpad/rev2/RevTest.kt.txt`.

Comandos:
```
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py ; python3 docs/mapa/lineas.py --revisar
```
Al final corre las nuevas, la suite completa, el ensamblado y el mapa. No desactives ni debilites ninguna prueba, ni la verificación TLS. Archivos temporales en `/tmp/claude-0/s/419623225895/scratchpad`.

## Entrega
Un commit por parte, en cuanto cada una esté probada (el trabajo puede cortarse por límite de uso). Mensajes en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
Actualiza D-288, la guía y el mapa si corresponde. **No hagas push, ni PR, ni reescribas commits existentes, ni lances otros subagentes.** Deja `git status` limpio y detén la caché de Maven y los daemons de Gradle que hayas iniciado.

Informa: qué cambiaste y por qué, resultado de cada punto, salida real de las pruebas (con cuántas fallaban antes), cualquier fallo intermitente, qué cambia para el usuario, qué no se pudo probar y los commits.

---

# 7. Tercera revisión del PR 1 (2026-12-25T19:03 UTC · Agent · opus · high)

Eres revisor independiente. Trabajas en `/home/user/Nimbeat` (reproductor Android Kotlin + motor C++), rama local `huemulmeister/vigilant-edison-46ui7i`, commit 6ef3230, 12 commits sobre `origin/main` (d1aac0a). Escribe en español. **Solo revisas:** no cambies archivos del repositorio, no hagas commits, push, PR ni lances subagentes. Para ensayos, trabaja en una copia en `/tmp/claude-0/s/419623225895/scratchpad/rev3` (o agrega un archivo de prueba temporal y bórralo al final). Al terminar, `git status` debe quedar limpio en 6ef3230.

## Qué hace el PR
Hallazgo 1 de la auditoría (`/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`): la música podía empezar antes de aplicar su volumen y sin tener el foco de audio. Ahora la salida se abre callada, se aplica el volumen (si lo lleva el DAC, se espera su aceptación), se pide el foco y solo entonces suena. Lee `CLAUDE.md`, D-288 en `docs/DECISIONS.md`, `docs/mapa/README.md` y los diffs.

## Estado
Dos revisiones previas dieron por buenos el motor C++, el volumen desde el primer cuadro y el foco. La segunda encontró que una Pausa o un Detener se perdían si había otra orden en cola. Los commits fce4d6d..6ef3230 lo corrigen, y **nadie los ha revisado**: `git diff 45a2246..HEAD`. `engine/` no cambió en ellos. Concéntrate ahí, y comprueba que el conjunto `origin/main...HEAD` siga cumpliendo su objetivo.

## Criterios de aceptación
1. Nunca suena más fuerte de lo pedido ni sin foco.
2. **Manda la última orden de la persona**, sea cual sea el orden y el momento: Pausa y Detener durante cualquier espera, y Reproducir, tocar una canción, Siguiente, Anterior o mover la barra después de Pausa/Detener. Nada debe quedar mudo o trabado: Reproducir siempre lo recupera.
3. Los inicios automáticos (fin de pista, cambio de formato, retorno del foco, reapertura, reconexión del DAC, retomar al abrir la app, vuelta desde un equipo de red, Quad DAC de LG, Android Auto/sesión de medios, widget) se comportan bien.
4. No hay regresiones respecto de `main` fuera de las declaradas en D-288. Wakelock, foco, notificación, estado de la sesión y posición guardada quedan coherentes.
5. Código sin complejidad innecesaria; pruebas que de verdad fallan sin la corrección; D-288, guía (`docs/fase8/PRUEBAS-arranque-volumen.md`, para una persona sin conocimientos técnicos y segura para sus oídos) y mapa exactos.

## Puntos que merecen desconfianza
- `halted` ahora también decide en `began()`: ¿queda alguna vez en `true` por una orden vieja y deja en pausa un inicio legítimo? Revisa todos los que llaman a `fullStart`, `startOutput`, `startAt`, `playIndex` y `stopLocked`, y cada lugar donde `halted` cambia.
- `play()` con `busy || starting > 0` ahora llama a `setPausedState(false)`: ¿puede soltar música antes del volumen o del foco, o marcar un estado falso?
- `seekTo` pone `halted = false` si está detenida o deteniéndose: ¿y si está en pausa, sin cola o con un equipo de red?
- `startOutput` fija `live` antes de abrir: ¿qué pasa con la barra, la sesión y el historial si la apertura falla?
- `setQueue` ya no pasa por `playIndex`: ¿se perdió algo (`ended`, canciones bloqueadas, cola toda bloqueada, equipo de red)?
- `selectOutput` calcula `wasPlaying` y la posición en su turno; `onOutputEnded` sale si `!playing`; `SoundGate.forget()` y `refused()` con `stopping` activo.
- Interrupciones con el orden de órdenes cruzado entre teléfono y equipo de red.

## Pruebas
Repite por tu cuenta y no te fíes de los informes previos:
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Comprueba que las pruebas nuevas fallan con el `Player.kt`/`SoundGate.kt` de 45a2246. Escribe además tus propios ensayos, sobre todo secuencias al azar con un DAC lento que comparen el estado final con la última orden, y casos dirigidos para los puntos de desconfianza. Si algo falla, comprueba si también pasa en `main`. No desactives la verificación TLS.

## Informe
Veredicto: **APROBADO** o **CAMBIOS NECESARIOS**. Bloquea solo lo que sea un error real, con secuencia concreta, que incumpla los criterios o empeore respecto de `main`; lo cosmético, lo muy improbable con consecuencia leve y lo anterior al PR van aparte como menores o preexistentes. Para cada hallazgo: archivo y línea, secuencia, qué pasa, qué debería pasar, si lo reprodujiste o solo lo leíste, y arreglo sugerido. Incluye tabla de criterios con evidencia, salida real de las pruebas, intermitentes, y qué no se pudo probar. Guarda el avance en `rev3/notas.md` por si el trabajo se corta.

---

# 8. Implementar el PR 2 del motor (2026-12-25T21:52 UTC · Agent · opus · high)

Implementas el **PR 2** de correcciones del motor de audio de Nimbeat (reproductor Android bit-perfect: Kotlin + motor C++). Repositorio `/home/user/Nimbeat`, rama local `pr2-local` (= 6ef3230, que ya incluye el PR 1). Escribe todo en español. No termines hasta completar los tres hallazgos.

Lee primero: `CLAUDE.md`, `docs/mapa/README.md` (y solo los archivos que señale), las decisiones relacionadas en `docs/DECISIONS.md` (busca ReplayGain, bit-perfect, ruta de señal, sin conexión/descargas, gapless, dither, D-288) y la auditoría: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`, hallazgos **2, 3 y 5**, con sus «Corrección» y «Aceptación». La auditoría la escribió otro modelo: comprueba cada afirmación en el código antes de actuar y avisa si algo no es cierto.

## Encargo: un commit (o pocos) por hallazgo, en este orden
**Hallazgo 2 · Archivos incompletos y errores de lectura.** Separar datos, fin normal, cancelación y error desde la fuente hasta el motor, el transcodificador y Kotlin. Reintentar EINTR; conservar el error de FFmpeg; revisar lecturas cortas, `DsdReader` y escrituras/cierre finales. Descargas y conversiones: temporal y publicación solo si todo terminó bien; no dejar temporales huérfanos ni reemplazar una copia buena por una mala. La duración declarada es solo una comprobación secundaria cuando es fiable; una estimada de un formato con pérdida no basta para rechazar. Un archivo con un paquete dañado aislado pero íntegro en longitud (p. ej. un MP3 con basura o etiquetas al final) debe seguir sonando como hoy: no conviertas archivos que hoy funcionan en fallos. En reproducción, la app distingue «pista terminada» de «lectura interrumpida» con un aviso claro (strings en `values` y `values-es`). Salvo que una decisión existente diga otra cosa, sigue a la próxima pista como hoy, avisando; mira qué hace ya la app con cortes de red y no lo dupliques ni lo rompas.
- Aceptación: FLAC íntegro, truncado, error de lectura, cancelación y fallo de escritura; solo el íntegro produce archivo final.

**Hallazgo 3 · Recorte antes del volumen y contador.** El camino entero sin procesamiento queda bit a bit intacto. En el procesado, margen en coma flotante o ganancia por segmento hasta el final; cuantizar una sola vez, con el dither ya decidido. Que ninguna ganancia alcance a la pista vecina en gapless. También el recorte a entero a la salida del conversor. Contadores por sesión y por pista, incluidos los recortes anteriores al volumen, y reinicio en la frontera audible.
- Aceptación: pico recuperado ≈0,798 y senoide limpia con margen; sin margen, se informa el recorte; el contador se reinicia en el límite audible; cambio de álbum y dos ganancias distintas en gapless.
- No agregues reservas de memoria, bloqueos ni E/S en el hilo de audio (`Engine::pull` y lo que llama). Ojo con la memoria y el costo si cambias el tipo de la cola: justifícalo.

**Hallazgo 5 · Etiqueta bit-perfect según la pista audible.** Asociar a cada segmento datos tipados: frecuencia de origen y enviada, profundidad, conversión, ganancia aplicada y motivo de procesamiento. `statsJson` los toma del segmento que se oye (contador compensado por latencia) y Kotlin (`pollStats`, `buildPath`) deja de buscar «soxr» en un texto. Distinguir ruta compatible, solicitado a Android y frecuencia confirmada por el dispositivo; un reloj sin confirmar no demuestra un fallo. Mantén los textos visibles actuales salvo donde hoy digan algo falso.
- Aceptación: 44,1 → 48 → 44,1 con salida fija a 48, retraso de salida simulado y precarga; el estado cambia cuando la lectura compensada cruza la frontera.

## Límites
- **Fuera de alcance:** hallazgo 4 (negociación USB, es el PR 3), la tabla de robustez, dividir `Player.kt` y otros problemas que veas: solo infórmalos. Lo imprescindible para una corrección se incluye y se dice.
- No rompas el PR 1 (`SoundGate`, D-288): la música sale solo con volumen y foco.
- **Rama de Windows** `origin/huemulmeister/magical-noether-64f566` (solo lectura, `git show`/`git diff`): ya cambió `decoder/` con `ByteSource::readAt` (`0 = fin; negativo = error`). Usa la misma convención y haz cambios pequeños en `Decoder.h`, `FileSource.cpp`, `DsdReader.cpp`, `FfmpegDecoder.cpp`, `OpenDecoder.cpp` y `Engine.cpp/.h`, para que mezclarlas sea fácil. No portes su código ni toques esa rama. En el informe, di qué tendrá que adaptar Windows (su `capi` y su etiqueta `wireJson`).
- Decisiones nuevas en `docs/DECISIONS.md`: **D-289, D-290 y D-291** (una por hallazgo, hasta D-299 reservadas), con el estilo de las existentes; no atribuyas al usuario aprobación de detalles que decidas tú.
- Actualiza `docs/mapa/*`, corre `python3 docs/mapa/lineas.py`, y crea `docs/fase8/PRUEBAS-integridad-etiqueta.md`: guía breve para el usuario, que no es técnico (Samsung S24 con FiiO Q11, LG V50/G7). Pasos posibles de hacer en un teléfono, qué debe oír o ver, segura para los oídos (perilla baja primero). Que cubra gapless, ReplayGain, descargas y la etiqueta. Toma `docs/fase8/PRUEBAS-arranque-volumen.md` como modelo.

## Método y pruebas
Para cada hallazgo: primero la prueba que falla (y muestra que falla), luego la corrección mínima correcta, luego las pruebas y el commit. **Haz commit apenas cada parte esté probada**: el trabajo puede cortarse por límite de uso.
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché local de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:testDebugUnitTest --tests '*NombreTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
SDK en `/opt/android-sdk`; FFmpeg y soxr ya compilados en `engine/*/out`. La máquina tiene 4 núcleos y 15 GB. Durante el desarrollo corre solo las pruebas enfocadas; al final, la batería completa del motor, la suite, las capturas de fidelidad si tocaste pantallas (`NIMBEAT_SHOTS=1`, `*FidelityShotsTest*`) y el ensamblado (que compila el C++ con el NDK). Lo lento, en segundo plano y en paralelo cuando no dependa entre sí ni sobrecargue la máquina; tus propios ensayos, de alrededor de un minuto. No desactives ni debilites pruebas ni la verificación TLS. Un fallo intermitente se investiga, no se repite hasta que pase. Temporales en `/tmp/claude-0/s/419623225895/scratchpad`.

Commits en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
**No hagas push ni PR, no cambies de rama, no reescribas commits existentes ni lances subagentes.** Al terminar, `git status` limpio y detenidos la caché de Maven y los daemons de Gradle que iniciaste.

## Informe final
Por hallazgo: qué era cierto, qué cambiaste y por qué, prueba antes/después con cifras reales. Además: salida de las baterías finales, intermitentes, qué cambia para el usuario, decisiones que tomaste y convendría que él confirme, costo en memoria/CPU del camino procesado, qué no se pudo probar, qué debe adaptar Windows, problemas vistos y no tocados, y lista de commits.

---

# 9. Revisión independiente del PR 2 (2026-12-25T23:17 UTC · Agent · opus · high)

Eres revisor independiente, sin contexto previo. Repositorio `/home/user/Nimbeat` (Nimbeat: reproductor Android bit-perfect, Kotlin + motor C++), rama local `pr2-local`, 3 commits sobre `origin/main`: 73f79c2, 5c069fa y 9eb3e86. Escribe en español. **Solo revisas:** no cambies archivos versionados, ni hagas commits, push, PR, cambios de rama, ni lances subagentes. Para ensayos usa una copia en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev`. Al final `git status` queda limpio en 9eb3e86.

## Qué debe cumplir el PR
Lee `CLAUDE.md`, `docs/mapa/README.md`, D-289 a D-291 (y las decisiones que tocan: ReplayGain, ruta de señal, descargas, gapless, dither, D-288) en `docs/DECISIONS.md`, y la auditoría `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`, hallazgos 2, 3 y 5 con su «Aceptación». Revisa `git diff origin/main...HEAD` completo.

1. **Archivos cortados (h. 2).** Datos, fin, cancelación y error quedan separados de punta a punta. Solo un archivo íntegro produce copia o conversión final; una copia buena nunca se reemplaza por una mala; no quedan temporales. **Sin falsos positivos:** nada que hoy suena o se convierte bien puede dejar de hacerlo o avisar sin motivo. La reproducción avisa y sigue.
2. **Recorte (h. 3).** Sin procesamiento, bit a bit intacto (PCM 16/24/32, DoP y DSD nativo). Con procesamiento, una sola cuantización, dither correcto y ganancia exacta por pista en gapless. Contadores por pista y sesión correctos, incluidos los recortes previos al volumen, con reinicio en el límite audible.
3. **Etiqueta (h. 5).** Todo lo que se muestra corresponde a la pista que se oye, compensando la latencia; nunca dice bit-perfect cuando no lo es, y distingue confirmado, solicitado y sin confirmar.
4. **Hilo de audio** (`Engine::pull` y lo que llama): sin reservas, bloqueos, E/S, carreras ni accesos fuera de límites; costo aceptable en un teléfono de 2018 (LG G7) con DSP y altas frecuencias.
5. No rompe el PR 1 (D-288: la música sale solo con volumen y foco; `SoundGate`), ni gapless, saltos, seek, cambio de formato, Quad DAC, equipos de red, colas o sesión.
6. Pruebas que fallan sin cada corrección; código sin complejidad innecesaria; decisiones, mapa y guía `docs/fase8/PRUEBAS-integridad-etiqueta.md` exactos. La guía es para alguien no técnico: pasos posibles en un teléfono y seguros para los oídos.

## Puntos que merecen desconfianza
- ReplayGain se aplica ahora en la salida: cambiarlo entra enseguida y «al apagarlo, una canción fuerte sube de golpe». ¿Hay clic o salto sin rampa? ¿Puede sonar más fuerte de lo pedido? ¿Qué pasa en pausa, en un seek, en el límite de pista y con las etiquetas que llegan tarde?
- Una canción con ReplayGain a 0 dB se etiqueta bit-perfect: comprueba que de verdad salga idéntica, también con volumen al 100 %, con DSP encendido pero plano, y con volumen por software.
- MP3/AAC/Opus/Vorbis viajan como float y el conversor guarda 18 dB de margen: precisión, NaN/Inf, picos mayores que el margen, muestras enteras de 32 bits, reinterpretación de bits por tramo equivocada (tomar float como entero sería ruido a todo volumen), mezcla de tramos float/entero, seek, `jump`, fin de cola, vaciado del remuestreador. Compara nivel y bits con `main` al 100 % sin procesamiento para cada formato.
- Metadatos por tramo: límites de la cola de segmentos, muchas pistas cortísimas, publicación entre hilos, uso tras liberar.
- Duración «exacta»: FLAC sin total de muestras, WAV con tamaño 0 o 0xFFFFFFFF, cabeceras mal puestas, M4A con ediciones/priming, FLAC con ID3, archivos de menos de un bloque, streams sin tamaño conocido, CUE o fragmentos si existen, pistas recortadas a propósito.
- Aviso de corte: que no aparezca al saltar, detener o cambiar de canción, ni para la pista equivocada; que coexista con los reintentos de red.
- Descargas: reanudación, dos a la vez, proceso muerto a mitad, sin espacio, SD/otra carpeta, `fsync`/`rename` entre sistemas de archivos, carpeta de red.
- Cambios de los textos de la ruta: ciertos en Exclusivo, Compartido, Sistema, Quad DAC, Bluetooth, DSD, y con DAC sin frecuencia informada.

## Pruebas
Repítelas por tu cuenta:
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Además escribe ensayos propios en C++ (con sanitizers, y ThreadSanitizer para los cambios en marcha): comparación bit a bit HEAD contra `main` por formato y profundidad; secuencias al azar de pistas de distinto formato/ganancia con saltos, seek y cambios de ReplayGain, DSP y volumen, comparando con un modelo de referencia; archivos dañados o cortados en puntos al azar; y mutaciones de la corrección para ver si las pruebas las detectan. Si algo falla, mira si también pasa en `main`. La máquina tiene 4 núcleos: corre en segundo plano y en paralelo lo independiente sin sobrecargarla; tus ensayos, de alrededor de un minuto. No desactives la verificación TLS. Guarda avance en `pr2rev/notas.md`, porque el trabajo puede cortarse.

## Informe
Veredicto: **APROBADO** o **CAMBIOS NECESARIOS**. Bloquea lo que sea un error real con secuencia concreta que incumpla los criterios o empeore respecto de `main`; aparte van menores y preexistentes. Por hallazgo: archivo y línea, secuencia, qué pasa, qué debería pasar, reproducido o solo leído, y arreglo sugerido. Incluye tabla de criterios con evidencia, cifras reales de las pruebas, intermitentes y qué no se pudo probar.

---

# 10. Corregir hallazgos del PR 2 (2026-12-25T23:50 UTC · Agent · opus · high)

Trabajas en `/home/user/Nimbeat` (reproductor Android bit-perfect: Kotlin + motor C++), rama local `pr2-local`, commit 9eb3e86 (3 commits sobre `origin/main`). Escribe todo en español. Lee `CLAUDE.md`, `docs/mapa/README.md`, D-289 a D-291 en `docs/DECISIONS.md` y `git diff origin/main...HEAD` (sobre todo `decoder/`, `engine/Engine.*`, `Converter.*`, `host_tests.cpp`).

El PR corrige tres cosas: archivos cortados que pasaban por terminados, recorte antes del volumen, y la etiqueta bit-perfect. Un revisor independiente pidió cambios. Tu encargo es cerrarlos, nada más. Comprueba cada hallazgo antes de corregir (su reproducción, ensayos y arreglos de prueba están en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev/`: `notas.md`, `t/`, `fix/`, `glitch.mp3`, `f_f32_floatbit.wv`, `crash.mp3`); usa su arreglo solo como referencia y, si algo es falso, dilo.

## Bloqueantes
- **B1. Un MP3/AAC con un bit dañado suena a fondo de escala aunque el volumen por software esté en −40 dB.** El decodificador entrega picos de miles de veces el fondo de escala y ya nada los limita antes del volumen (`copyFloat` en `FfmpegDecoder.cpp`; `Engine::process`). `main` los limitaba a 0 dBFS antes del volumen. Debe haber un tope razonable **por todos los caminos** (float directo, remuestreado, WAV/WavPack float, con ReplayGain y ecualizador): un archivo dañado no puede superar por mucho lo que marca la barra. El revisor probó acotar a ±4 (+12 dB); los picos legítimos medidos llegan a 1,2–1,4. Elige el tope con criterio (cuanto más bajo sin perder picos legítimos, mejor para los oídos; evalúa si conviene callar el bloque absurdo en vez de acotarlo), verifica que NaN/Inf den silencio y que los recortes así producidos se cuenten. No debe cambiar ni un bit de lo legítimo.
- **B2. Enteros leídos como float (ruido a todo volumen):** `readsFloat()` consulta `codec_->sample_fmt`, que puede cambiar a mitad de archivo, mientras el tipo del tramo se fija una vez. Fíjalo al abrir y maneja con seguridad (silencio, o conversión correcta si es simple) un bloque que llegue en otro formato. Revisa ambos sentidos (float→entero y entero→float), también en el conversor.
- **B3. Aviso falso de corte al saltar a 0,12–0,21 s del final de un FLAC sano:** el salto falla en FFmpeg y `finish()` juzga la duración con la cuenta equivocada. Si el salto falla, no se juzga la duración hasta que haya un salto que resulte.
- **B4. Aviso falso por un fallo de lectura pasajero que luego se recupera** (Opus/Ogg/AAC al abrir): `FileSource::error_` queda puesto. Un error superado no es un corte; pero cuida que un error real, que dejó un hueco en el audio o terminó la canción, siga contando, y que ninguna conversión con datos perdidos se publique.

## También
- **Cierre de la app** con un MP3 dañado que pasa de estéreo a mono a mitad (`extended_data[1]` nulo en `copyFloat` y en `convert`; ya pasaba en `main`): arréglalo aquí, es la misma función. Revisa cualquier cambio de canales, frecuencia o formato a mitad de archivo.
- **D-289 inexacta:** W64 cortado no se detecta aunque la decisión lo nombra; y un FLAC con un bloque dañado en sus últimos ~0,3 s avisa y no se convierte. Para W64: impleméntalo si es corto y sin falsos positivos, o quítalo del texto. Para lo segundo, ajusta el texto (faltan ~0,2 s de verdad) o el criterio, lo que sea más simple y honesto.
- **FTP** (`Network.kt`, ~108): si el archivo se achicó en el servidor desde el escaneo, la descarga falla para siempre hasta volver a escanear; en `main` funcionaba. Compruébalo; si es cierto y hay un arreglo chico y seguro, hazlo; si no, déjalo e infórmalo.
- **Pruebas que no detectan mutaciones:** rampa al cambiar ReplayGain (el tono de 1 kHz cae en cruce por cero: usa uno desfasado, p. ej. 100 Hz), ReplayGain de golpe al reanudar, `isfinite`, protección de `heard_` en `pop_front`, y fallo de `fsync`. Agrega las que se puedan sin artificios.

## Límites
No toques lo demás: ni el hallazgo 4 de la auditoría (negociación USB), ni refactores, ni la rama de Windows (`origin/huemulmeister/magical-noether-64f566`; mantén los cambios pequeños en los archivos que ella también cambió). El hilo de audio (`Engine::pull` y lo que llama) sigue sin reservas, bloqueos ni E/S. El camino sin procesar sigue bit a bit igual que en `main` para cada formato: compruébalo con PCM 8–32, float, MP3, AAC, Opus, Vorbis y DoP.

## Método
Para cada punto: prueba que falla con 9eb3e86 → corrección mínima → pruebas → commit apenas esté probado (el trabajo puede cortarse). Los archivos de prueba dañados se generan dentro de las pruebas; no subas binarios. 
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py ; python3 docs/mapa/lineas.py --revisar
```
Además, un ensayo tuyo (no se sube) de ~1 minuto con miles de archivos MP3/AAC/FLAC/WavPack/Opus con bits dañados al azar, volumen por software a −40 dB y ReplayGain variado, con sanitizers: sin cierres ni accesos inválidos, y el pico de salida nunca por encima del tope elegido. Al final, batería completa, suite y ensamblado; lo lento e independiente, en segundo plano y en paralelo sin sobrecargar (4 núcleos). No debilites pruebas ni desactives la verificación TLS. Temporales en `/tmp/claude-0/s/419623225895/scratchpad`.

Actualiza D-289/D-290, la guía `docs/fase8/PRUEBAS-integridad-etiqueta.md` y el mapa si corresponde. Commits en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
**Sin push, PR, cambios de rama, reescritura de commits ni subagentes.** Deja `git status` limpio y detenidos la caché de Maven y los daemons que iniciaste.

Informa: por punto, si era cierto, qué hiciste y prueba antes/después con cifras; tope elegido y por qué; resultado del ensayo al azar; baterías finales; intermitentes; qué cambia para el usuario; qué no se pudo probar; qué debe adaptar Windows; y los commits.

---

# 11. Segunda revisión del PR 2 (2026-12-26T00:59 UTC · Agent · opus · high)

Eres revisor independiente, sin contexto previo. Repositorio `/home/user/Nimbeat` (Nimbeat: reproductor Android bit-perfect, Kotlin + motor C++), rama local `pr2-local`, 9 commits sobre `origin/main`, HEAD ab40500. Escribe en español. **Solo revisas:** no cambies archivos versionados, ni hagas commits, push, PR, cambios de rama, ni lances subagentes. Para ensayos usa una copia en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev2`. Al final `git status` queda limpio en ab40500.

## El PR
Corrige los hallazgos 2, 3 y 5 de `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`: archivos cortados que pasaban por terminados (D-289), recorte antes del volumen y contador (D-290), y etiqueta bit-perfect de la pista audible (D-291). Lee `CLAUDE.md`, `docs/mapa/README.md`, esas decisiones y los diffs.

Una primera revisión de 73f79c2, 5c069fa y 9eb3e86 dio por buenos la cola por tramos, los contadores, la etiqueta y el camino bit a bit, y halló errores en el decodificador. Los commits 2b5848e, 24e6d35, 5fc28e5, 9a7e5da, a85c0af y ab40500 los corrigen y **nadie los ha revisado**: `git diff 9eb3e86..HEAD`. Concéntrate ahí, sin dejar de comprobar que el conjunto cumpla.

## Criterios
1. **Seguridad de los oídos:** ningún archivo, por dañado que esté, suena muy por encima de lo que marca la barra (tope declarado: +12 dB antes del ecualizador; bloque absurdo callado en los formatos con pérdida). Nunca se interpreta un tipo de muestra como otro.
2. **Sin procesamiento, bit a bit igual que `main`** en todos los formatos; la música legítima fuerte no se acota ni se calla nunca (piensa en MP3 muy altos, ReplayGain positivo, float con picos sobre 0 dBFS, DSD a PCM, remuestreo).
3. **Cortes:** un archivo incompleto o con un hueco avisa y nunca se publica como copia buena; uno sano nunca avisa ni deja de convertirse, tampoco tras un fallo de lectura pasajero, un salto o una cancelación. Lo que hoy suena sigue sonando.
4. **Hilo de audio** (`Engine::pull` y lo que llama) sin reservas, bloqueos, E/S ni carreras.
5. Sin cierres ni accesos inválidos con archivos dañados. No rompe D-288, gapless, seek, saltos, cambio de formato, Quad DAC ni equipos de red.
6. Pruebas que fallan sin cada corrección, código proporcionado, y D-289/D-290/D-291, mapa y guía `docs/fase8/PRUEBAS-integridad-etiqueta.md` exactos (la guía es para alguien no técnico, posible en un teléfono y segura).

## Puntos que merecen desconfianza
- `openFfmpeg` abre dos veces si algo falló al abrir: espera total con la nube lenta o sin red, cancelación (detener o cambiar de canción mientras tanto), estado compartido de la fuente, formatos que cambian entre intentos, fugas. ¿Puede frenar una canción que en `main` empezaba enseguida?
- `FileSource::missing_`: rangos parciales, lecturas solapadas, saltos, varios huecos, crecimiento sin límite, uso entre hilos. ¿Un error superado queda bien borrado y uno real nunca se borra?
- `finish()` tras un salto fallido, varios saltos seguidos, y un corte real después de un salto.
- El tope en `Engine::process`: que no toque el camino directo; qué pasa con el float directo sin procesar al 100 %, y con el volumen llevado por el DAC (Volumen · Automático), donde el motor va al 100 % y el DAC atenúa.
- Callar un bloque: clics en los bordes, sincronía, conteo de cuadros y gapless.
- Cambio de canales, frecuencia o formato a mitad de archivo: buffers, `extended_data`, resampler, conteo de duración y posición, mono→estéreo y viceversa, más de 2 canales.
- W64 y DFF nuevos: desbordes con tamaños mentirosos, falsos positivos.
- FTP: servidor sin SIZE, modo ASCII, respuesta absurda, archivo que crece o se achica durante la descarga.

## Pruebas
Repítelas por tu cuenta:
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Escribe además ensayos propios (los del corrector están en `/tmp/claude-0/s/419623225895/scratchpad/fx` y los del revisor anterior en `.../pr2rev`; puedes mirarlos, pero no dependas solo de ellos): archivos dañados, truncados y con lecturas fallidas al azar, con volumen bajo, ReplayGain, ecualizador y remuestreo, bajo sanitizers y contra un modelo de referencia; comparación bit a bit con `main`; ThreadSanitizer; mutaciones de los arreglos nuevos. Si algo falla, mira si también pasa en `main`. Hay 4 núcleos: corre en segundo plano y en paralelo lo independiente sin sobrecargar; ensayos de alrededor de un minuto. No desactives la verificación TLS. Guarda avance en `pr2rev2/notas.md`.

## Informe
Veredicto: **APROBADO** o **CAMBIOS NECESARIOS**. Bloquea solo un error real con secuencia concreta que incumpla los criterios de forma realista o empeore respecto de `main`; lo muy improbable con consecuencia leve va como menor, y aparte lo preexistente. Por hallazgo: archivo y línea, secuencia, qué pasa, qué debería pasar, reproducido o leído, y arreglo sugerido. Tabla de criterios con evidencia, cifras reales, intermitentes y qué no se pudo probar.

---

# 12. Segunda corrección del PR 2 (2026-12-26T01:44 UTC · Agent · opus · high)

Trabajas en `/home/user/Nimbeat` (reproductor Android bit-perfect: Kotlin + motor C++), rama local `pr2-local`, HEAD ab40500 (9 commits sobre `origin/main`). Escribe todo en español. Lee `CLAUDE.md`, `docs/mapa/README.md`, D-289 a D-291 en `docs/DECISIONS.md`, `RemoteStream` (Kotlin) y `git diff origin/main...HEAD -- engine/`.

El PR distingue «canción terminada» de «lectura interrumpida» (D-289), entre otras cosas. Dos revisiones independientes han encontrado, una tras otra, errores en **cómo se tratan los fallos de lectura pasajeros**: primero al abrir (corregido) y ahora a mitad de canción y al saltar. No parches solo el caso señalado: entiende el conjunto (FFmpeg deja `io_->error` y `eof_reached` pegados; `failed_`, `missing_`, `hole_`, `headerError_`, la segunda apertura) y deja una lógica simple y coherente, con menos estados si es posible. Notas, ensayos y un arreglo de prueba del revisor: `/tmp/claude-0/s/419623225895/scratchpad/pr2rev2/` (`notas.md`, `t/mid.cpp`, `t/sk.cpp`, `fix/`). Comprueba cada hallazgo antes de corregir.

## Bloqueante
**H1.** `FfmpegDecoder.cpp`, `readCb` (~381): un solo EIO pasajero a mitad de canción (red caída ~4 s: `RemoteStream` agota 3 intentos en 3 s y la lectura siguiente ya responde) corta la canción con aviso en FLAC, WAV, W64, AIFF, CAF, MP3 y AAC. En `main` esas canciones seguían hasta el final. El revisor probó reintentar 2 veces más en `readCb`: con eso, 1 o 2 fallos seguidos se superan sin perder audio en todos los formatos, y 3 cortan con aviso.

**H2.** `seek` (~186) y `finish` (~319): si una lectura falla durante un salto que resulta, la canción suena entera y al final sale un aviso falso (97 de 97 en MP3, 53 de 53 en AAC). El estado de error debe limpiarse también después de un salto que resultó, sin olvidar huecos reales.

## Invariantes que debe cumplir el resultado
1. Con cualquier patrón de fallos de lectura, HEAD **nunca entrega menos audio que `main`** ni termina antes.
2. Suena entera → no hay aviso. Falta audio o hay un hueco → hay aviso, y ninguna conversión ni descarga se publica.
3. Detener, cambiar de canción o cancelar una conversión no tarda más que hoy por culpa de los reintentos: revisa si hay una señal de cancelación que consultar entre intentos; si el descriptor se cerró, no se reintenta en vano.
4. La espera total sin red al abrir no crece de forma desproporcionada respecto de `main` (hoy la segunda apertura ya la duplica en Ogg/Opus; los reintentos la multiplicarían). Mide el número de lecturas fallidas por formato en `main` y en tu versión, y ponle un tope razonable.
5. Los errores de archivos locales (tarjeta SD dañada) siguen terminando, sin bucles.

## Menores que también cierras
- `CAF`/`AAC`: `hole_` marcado aunque después se leyó todo (comprueba que desaparezca).
- `Engine.cpp:742`: el tope de +12 dB puede acotar música legítima con ReplayGain mayor que +12 dB sin etiqueta de pico. El revisor sugiere `kMaxPeak * max(1, rg_)`. Evalúalo: la protección existe para que un archivo dañado no suene muy por encima de la barra; elige lo que no recorte música legítima sin debilitarla de más, o déjalo y dilo en D-290.
- `Engine.cpp:851`: resta sin signo si `failedAt < start`; hazla segura.
- Pruebas que faltan: `io_->error = 0` y `hole_ = false` en `seek()`, `!(mov_ && headerError_)` en `finish()`, y la guarda de `DffDecoder::readDsd`. `testPassingReadErrors` daba por buenos 350 cortes evitables: ajústala para que exija lo correcto, sin debilitarla.
- Si `DsfDecoder` con tamaño de bloque absurdo cierra la app, y `openDff` con tamaño mentiroso queda en bucle sin fin (ambos ya en `main`): corrígelos si son pocas líneas de validación en `DsdReader.cpp`, con prueba. Si crecen, solo infórmalos.
- Guía `docs/fase8/PRUEBAS-integridad-etiqueta.md`: agrega, en lenguaje simple, un corte de red corto (modo avión 4 a 6 s: la canción sigue) y saltar con mala red. Deja D-289 exacta con lo que hace el código.

## Límites
Nada más: ni negociación USB (PR 3), ni refactores ajenos, ni la rama de Windows (cambios pequeños en los archivos de `decoder/` y `Engine.*`, que ella también cambió). El hilo de audio (`Engine::pull` y lo que llama) sin reservas, bloqueos ni E/S. El camino sin procesar sigue bit a bit igual que `main`.

## Pruebas
Primero una prueba que falle con ab40500. Agrega a `host_tests.cpp` una matriz compacta: formato (FLAC, WAV, W64, AIFF, CAF, MP3, AAC, Ogg, Opus, M4A normal y por fragmentos, WavPack, DSF, DFF) × momento del fallo (abrir, mitad, durante un salto, cerca del final) × fallos seguidos (1, 2, muchos), que compruebe el invariante 2. Aparte, sin subirlo, un ensayo de ~1 minuto con patrones al azar comparado con `main` para el invariante 1, bajo sanitizers. Si el `RemoteStream` real se puede ejercitar en una prueba de JVM con una caída de 4 a 6 s simulada, sin esperas reales largas, hazlo.
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # caché de Maven; en segundo plano, detenla al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py ; python3 docs/mapa/lineas.py --revisar
```
Lo lento e independiente, en segundo plano y en paralelo sin sobrecargar (4 núcleos). No debilites pruebas ni desactives la verificación TLS. Temporales en `/tmp/claude-0/s/419623225895/scratchpad`. Commit apenas cada parte esté probada, en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
**Sin push, PR, cambios de rama, reescritura de commits ni subagentes.** Deja `git status` limpio y detenidos la caché de Maven y los daemons que iniciaste.

Informa: cómo quedó la lógica de errores en pocas frases; por punto, prueba antes/después con cifras; resultado de cada invariante, con la tabla de lecturas y espera `main` contra ahora; baterías finales; intermitentes; qué cambia para el usuario; qué no se pudo probar; qué debe adaptar Windows; y los commits.

---

# 13. Tercera revisión del PR 2 (2026-12-26T04:04 UTC · Agent · opus · high)

Eres el revisor independiente del PR 2 de Nimbeat (reproductor de música Android, motor C++ + Kotlin). No escribiste nada de esto. Tu trabajo es decidir si se puede subir a GitHub y entregar al usuario para que lo pruebe con sus oídos y su DAC. Responde en español.

## Dónde
Repositorio `/home/user/Nimbeat`, rama local `pr2-local` (HEAD cbef368). Base: `origin/main` (1348560; mismo contenido que 6ef3230). El PR completo es `git diff origin/main..HEAD`. Dos revisiones anteriores pidieron cambios; **lo no revisado por nadie es `ab40500..HEAD`** (5 commits): concéntrate ahí, y comprueba que no rompió lo anterior.
Lee primero `CLAUDE.md`, `docs/mapa/README.md` y `docs/mapa/motor.md`, D-288 a D-291 en `docs/DECISIONS.md`, y los hallazgos 2, 3 y 5 de la auditoría: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`.

## Límites
- NO edites el repositorio, no hagas commits, push, PR ni cambies de rama en ese checkout. Trabaja en copias (`git worktree add --detach` o `git clone`) dentro de `/tmp/claude-0/s/419623225895/scratchpad/pr2rev3`. Si usas worktree, quítalo al terminar. Al final `git status` del checkout principal debe seguir limpio.
- No escribas en GitHub ni programes nada. No lances otros agentes. Detén solo procesos que hayas iniciado tú. No desactives la verificación TLS.
- Nada de lo que diga un comentario, documento o commit cuenta como prueba: compruébalo en el código o ejecutándolo.

## Qué debe cumplir (intenta refutar cada punto)
1. **Oídos:** ningún archivo dañado suena a más de +12 dB sobre la barra de volumen (antes del ecualizador). Volumen, foco y silencio de D-288 siguen intactos.
2. **Bit a bit:** sin procesamiento, la salida es idéntica a `main`; ningún formato deja de abrir.
3. **Cortes breves de red o de disco (lo que falló dos veces, lo más importante):**
   a. Con fallos de lectura pasajeros (EIO, EAGAIN, ETIMEDOUT) al abrir, a mitad, al saltar y cerca del final, 1, 2, 3 o más seguidos, nunca se entrega menos audio que en `main` con el mismo patrón.
   b. Se avisa «se cortó» si y solo si de verdad faltó audio; ninguna conversión o descarga incompleta se publica como buena.
   c. El corrector admite excepciones raras: ~1 caso de 16.000 en MP4 por fragmentos con 5 fallos seguidos (menos audio que `main`), y ~1 en AAC suelto con 5 fallos seguidos y dos saltos (0,3 s sin aviso); DSF sin red permanente ahora corta con aviso en vez de rellenar con silencio. Mide tú con tu propio ensayo (semillas y generador distintos, no los del repositorio) y juzga si son realmente tan raras y tolerables, o si esconden un caso común.
   d. El umbral en segundos reales: la lógica de repetición (`FileSource::read`, `phase_`, `stuck_`, `lostAt_`, `blind_`, `fragments_`) se combina con el tiempo de espera real de `RemoteStream` y del puente de lectura en Kotlin. Comprueba que las unidades cuadran: cuánto corte de red aguanta de verdad la app y qué `errno` llega al motor desde cada origen (nube, SMB, WebDAV, FTP, Tidal, local).
4. **Hilos y esperas:** detener, saltar, cambiar de canción o cancelar una conversión durante las repeticiones responde rápido (`hurry`/`hurryUp`): busca carreras, un `hurry` que quede activado y rompa la canción siguiente, uso después de liberar, candados y trabajo indebido en el hilo de audio. Sin bucles infinitos con tarjeta dañada o descriptor cerrado. La espera al abrir queda acotada y no se retrasa una canción que abre sin fallos.
5. **DSF/DFF con cabecera dañada:** sin cierres ni bucles, y sin dejar de abrir archivos válidos (incluidos los poco comunes: DST, ID3 al final, tamaños impares, varios canales).
6. **Pruebas:** que las nuevas fallen con el código anterior y sean estables. Haz mutaciones dirigidas en la lógica nueva y di cuáles sobreviven. El corrector admite dos supervivientes (caer después del punto pedido en un salto; la duración tras seguir a ciegas): decide si merecen prueba antes de subir.
7. **Documentos:** D-289/D-290, el mapa y la guía del usuario `docs/fase8/PRUEBAS-integridad-etiqueta.md` dicen lo que hace el código; la guía la puede seguir alguien no técnico con un teléfono. Sin secretos, sin datos personales y sin identificadores de modelo en archivos o commits (salvo la línea Co-Authored-By).

## Herramientas
- Motor: `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`. Repite también con TSan.
- Gradle: `python3 -I /opt/nimbeat-mvn/mirror.py` en segundo plano (detenlo al terminar), luego `/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/<nombre>.log :library:testDebugUnitTest :app:testDebugUnitTest --continue` y después `:app:assembleRelease :lab:assembleRelease`. Mira cómo elige run.sh el directorio; si solo corre en el checkout principal, puedes ejecutarlo allí porque la compilación no cambia archivos versionados.
- Mapa: `python3 docs/mapa/lineas.py --revisar`.
- Trabaja en paralelo cuando sea independiente (Gradle en segundo plano mientras lees), y divide los ensayos en tandas de alrededor de un minuto. Corre todo lo que haga falta, sin repetir por repetir.

## Informe
Empieza con el veredicto: **APROBADO** o **CAMBIOS NECESARIOS**. Bloquea solo por un error real que afecte al usuario (volumen, pérdida de audio respecto de `main` en situaciones creíbles, avisos falsos frecuentes, cierres, bloqueos, archivos incompletos publicados, música alterada) o por pruebas que fallen; lo demás va como menor.
Para cada hallazgo: gravedad, archivo:línea, cómo reproducirlo, resultado medido frente a `main`, si ya existía en `main`, y arreglo sugerido. Separa lo que ejecutaste de lo que dedujiste leyendo. Da cifras de cada batería (corridas, falladas, omitidas), lo que no pudiste probar, y si viste pruebas intermitentes con su causa. Termina con la lista de menores y preexistentes para después.

---

# 14. Tercera corrección del PR 2 (2026-12-26T04:51 UTC · Agent · opus · high)

Corriges lo que encontró la tercera revisión del PR 2 de Nimbeat (reproductor de música Android: motor C++ + Kotlin). Responde en español. No termines hasta cerrar el encargo completo.

## Dónde
`/home/user/Nimbeat`, rama local `pr2-local` (HEAD cbef368, base `origin/main`). Haz commits locales pequeños ahí, en cuanto cada parte esté probada. NO hagas push, PR, ni cambies de rama; no escribas en GitHub, no programes nada, no lances agentes. Mensajes de commit en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
Ningún otro identificador de modelo ni datos personales en archivos o commits. Lee antes `CLAUDE.md`, `docs/mapa/README.md`, `docs/mapa/motor.md` y D-288 a D-291 en `docs/DECISIONS.md`. Archivos temporales: `/tmp/claude-0/s/419623225895/scratchpad/fx3`.

## 1. Bloqueante: mover la barra dos veces sin red congela la pantalla
`engine/src/main/cpp/engine/Engine.cpp`, `handleCommand` (~395-439) llama a `cur_->seek(pos)` con `mu_` tomado, y ese salto repite lecturas fallidas de ~3 s cada una (hasta 20 s si la conexión queda colgada). El segundo `Engine::seek` (~316) necesita `mu_` antes de poder poner `hurry_`, así que no apura al primero; `nativeStats` también espera `mu_` con `x->lock` tomado; y `Player.seek` (`Player.kt` ~1112) llama al motor en el hilo principal. Medido con 3 s por fallo: M4A 11,5 s (en main 5,5), MP3 32,5 (20,5), DSF 29,5 (2,5). Reproductor: `/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz/eng.cpp`.
Parche propuesto por el revisor (`/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/listo/arreglo.diff`): `unique_lock` y soltar `mu_` alrededor de `cur_->seek(pos)`. Es un punto de partida, no una verdad: analiza la concurrencia tú mismo antes de adoptarlo. En particular:
- Quién más lee o cambia `cur_`, `prev_`, `next_`, `curId_`, `cmd_`, `segments_`, `eofWait_`, `endState_` y el conversor mientras `mu_` está suelto (setNext, jump, stop, stats, gapless), y si el estado a medias (p. ej. `decoderTrack_` ya cambiado, segmento viejo) se ve desde fuera.
- También `next_->seek(0)` en la misma función ocurre con `mu_` tomado, y cualquier otra lectura de archivo bajo `mu_` o bajo el candado de JNI `x->lock`: busca todas y resuélvelas o justifica por qué no esperan.
- Al llegar otra orden durante el salto: el primero se interrumpe por `hurry_`; no debe dejar marcado un corte falso, ni sonar un trozo del punto equivocado, ni borrar el `hurry_`/`cmd_` de la orden nueva, ni quedar `hurry_` puesto para la canción siguiente. Gana siempre la última orden. Prueba saltar→saltar, saltar→otra canción (Jump), saltar→detener, saltar→setNext, saltar→estadísticas, y salto a la pista que todavía suena cuando el decodificador ya pasó a la siguiente.
- Que la barra y la posición mostrada no retrocedan ni queden en un punto donde el audio no está mientras el salto espera.
Exigencia: en el hilo principal, ninguna orden (saltar, estadísticas, pausa, volumen, siguiente) espera por las repeticiones del salto; detener, como mucho la lectura en curso. Pruebas nuevas que fallen con el código actual (con tiempos holgados o, mejor, con señales en vez de tiempos, para que no sean intermitentes).

## 2. Pruebas que faltan (sobreviven mutaciones)
- `FileSource.cpp`: quitar `spare_ = max(spare_, each_)` no lo nota ninguna prueba (una canción se cortaría tras 4 tropiezos sueltos en total). La más importante.
- DSF con paciencia 3 en vez de 9.
- No repetir EAGAIN ni ETIMEDOUT.
- Insistir en cada lectura durante un salto (multiplica la espera).
- `worthReopening` sin mirar `hurried()` y sin reponer la insistencia.
Comprueba cada una aplicando la mutación en una copia y viendo que ahora falla.

## 3. Espera completa por una carrera en `RemoteStream.kt` (`ensure`, ~73-90)
Si la lectura se repite al instante, la descarga que acaba de rendirse aún figura activa (`job?.isActive == true`) y se espera el plazo entero (20 s). Medido 754 de 4.000 sin pausa; y la prueba `aShortOutageFailsOneReadAndRepeatingItWorks` tardó 40 s, así que no comprueba lo que dice. Sugerencia sin probar: `val running = job?.isActive == true && failure == null`. Verifica cómo se escribe `failure` por generación (que el fallo de una generación vieja no afecte a la nueva y que no se reinicie de más ni en bucle), corrígelo y haz que la prueba compruebe de verdad la rapidez.

## 4. Documentos
- D-289: la frase «Nadie espera las repeticiones… al saltar» debe ser cierta con el código final. Aclara los tiempos: ~3 s por lectura fallida si la red falla enseguida, hasta 20 s si la conexión queda colgada; por eso se aguantan de unos 12 a 80 s en PCM y 30 a 200 s en DSF antes del aviso. Verifica esas cifras en el código.
- Guía `docs/fase8/PRUEBAS-integridad-etiqueta.md`: paso simple para mover la barra varias veces seguidas en modo avión con una canción de la nube a medio bajar; la app no debe congelarse. Que lo pueda seguir alguien no técnico; ajusta tiempos si hace falta.
- Mapa: actualízalo si cambian funciones y corre `python3 docs/mapa/lineas.py`.

## Fuera de alcance (solo mencionar si lo tocas)
Prisa mientras otra canción se abre (`ops`), salto fallido de FLAC 1 en 23.220, retardo de MP3 abierto con tropiezos, DFF con CMPR impar, detener con red colgada. No agregues mejoras no pedidas. Si resolver el punto 1 exige tocar algo más, hazlo y explícalo.

## Lo que no puede cambiar
Salida bit a bit igual a `main` sin procesamiento; tope de +12 dB para archivos dañados; volumen/foco de D-288; nunca menos audio que `main` con fallos pasajeros; aviso de corte solo si faltó audio; sin copias incompletas; sin trabajo nuevo ni candados en el hilo de audio. Los ensayos del revisor en `pr2rev3/fz` sirven para repetir esas comprobaciones.

## Comprobación final (todo)
- `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`, y la batería con TSan, más un ensayo de órdenes al azar con fallos bajo TSan de ~1 min.
- Gradle: `python3 -I /opt/nimbeat-mvn/mirror.py` en segundo plano (detenlo al terminar; detén solo procesos tuyos), `/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/<nombre>.log :library:testDebugUnitTest :app:testDebugUnitTest --continue`, y `:app:assembleRelease :lab:assembleRelease`.
- `python3 docs/mapa/lineas.py --revisar` y `git status` limpio.
Adelanta en paralelo lo independiente (Gradle en segundo plano mientras escribes C++). No saltes ni desactives pruebas. Si alguna falla de forma intermitente, busca la causa.

## Informe
Qué cambiaste y por qué es correcto en cuanto a hilos; tabla de esperas antes/después por formato y por orden; mutaciones cubiertas; cifras de las baterías; qué cambia para el usuario; qué no pudiste probar; lista de commits; qué debería adaptar la rama de Windows. Si algo no quedó resuelto, dilo al principio.

---

# 15. Cuarta revisión del PR 2 (2026-12-26T06:26 UTC · Agent · opus · high)

Eres el revisor independiente del PR 2 de Nimbeat (reproductor de música Android, motor C++ + Kotlin). No escribiste nada de esto. Decides si se puede subir a GitHub y entregar al usuario para que lo pruebe con sus oídos y su DAC. Responde en español.

## Dónde
`/home/user/Nimbeat`, rama local `pr2-local` (HEAD 91a5c08). Base: `origin/main` (1348560). PR completo: `git diff origin/main..HEAD`. Tres revisiones anteriores pidieron cambios. La tercera dio por buenos, midiéndolos, los cortes breves de red, el volumen con archivos dañados, la salida bit a bit, las conversiones y las cabeceras DSD en `cbef368`. **Lo que nadie ha revisado es `cbef368..HEAD`** (3 commits): concéntrate ahí y comprueba que no rompió lo anterior.
Lee primero `CLAUDE.md`, `docs/mapa/README.md`, `docs/mapa/motor.md`, D-288 a D-291 en `docs/DECISIONS.md`. Auditoría original (hallazgos 2, 3 y 5): `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`.

## Límites
- NO edites el repositorio, no hagas commits, push, PR ni cambies de rama en ese checkout. Trabaja en copias dentro de `/tmp/claude-0/s/419623225895/scratchpad/pr2rev4`; si usas `git worktree`, quítalo al terminar. `git status` del checkout principal debe quedar limpio.
- No escribas en GitHub, no programes nada, no lances agentes. Detén solo procesos tuyos. No desactives TLS.
- Nada de lo que diga un comentario, documento o commit cuenta como prueba: compruébalo en el código o ejecutándolo.

## Qué cambió y qué debes intentar refutar
El error era: mover la barra dos veces sin red congelaba la pantalla, porque el motor buscaba el punto con `mu_` tomado mientras repetía lecturas lentas. Ahora `Engine` busca el punto sin candado y aplica todo al final si no llegó otra orden (`Engine::order`, `rewind_`, `hurry_`, la meta informada en `statsJson`, `setNext`/`clearNext` contra el destino, desaparece `prevTrack_`).

1. **Saltos y reproducción normales, SIN fallos de red. Es lo más importante: es lo que el usuario hace todos los días y se reescribió ese camino.** Compara con `main`: saltar adelante/atrás, al inicio, al final y más allá, muchas veces seguidas (arrastrar la barra), en pausa, antes de `prepare`, justo al cambiar de canción sin pausa (la siguiente ya decodificándose, volver a la que todavía suena), con remuestreo, ReplayGain y ecualizador, PCM/DoP/DSD nativo/DSD→PCM. Compara muestra a muestra desde el punto pedido y la reproducción sin pausa. Busca trozos del punto viejo, clics nuevos por recorte de cola, silencio añadido (¿tarda más en oírse el salto que en `main`?, ¿se vacía la cola más tarde?), canción siguiente perdida, repetida o saltada, final de canción perdido o doble, repetir canción.
2. **Hilos:** carreras y estados a medias mientras `mu_` está suelto; vida de `cur_`/`prev_`/`next_`; órdenes simultáneas (saltar, otra canción, detener, `setNext`, `clearNext`, cambio de salida/formato, volumen, pausa, estadísticas) en cualquier orden; última orden gana; `hurry_` nunca queda puesto; sin interbloqueos ni espera activa; sin candados, memoria ni lecturas nuevas en el hilo de audio. Usa TSan con órdenes al azar, tu propio generador y semillas.
3. **Posición y Kotlin:** `Player.kt` (`pollStats`, `seek`, `fullStart`, cola, historial, notificación, scrobbling si existe, Chromecast/DLNA si usan esto) interpreta bien los nuevos significados de `position`, `trackId`, `decoderTrack`, `hasNext` y `heard`. Que la barra no retroceda ni salte, que no se marque otra canción, que no se pida la siguiente dos veces. Revisa el paso de `engine.seek` a IO en `fullStart`: orden respecto a `prepare`/`start`, cancelación, y las garantías de D-288 (silencio → volumen → foco → música).
4. **Sin red:** ninguna orden en el hilo principal espera por un salto; detener, como mucho la lectura en curso. Mide main/cbef368/HEAD. Recuerda que un salto interrumpido no debe avisar corte falso ni dejar la canción callada para siempre.
5. **`RemoteStream.ensure`** con `failure == null`: sin bucle de reinicios, sin descargas duplicadas ni datos desperdiciados en uso normal (saltos rápidos, lecturas concurrentes, cierre).
6. **`FfmpegDecoder`** con prisa: que una sola lectura fallida con prisa no marque hueco, corte o publicación indebida en la canción que sigue.
7. **No regresiones del PR:** repite una muestra representativa de: bit a bit contra `main`, fallos pasajeros al abrir/a mitad/al saltar (nunca menos audio que `main`; aviso solo si faltó audio), archivos dañados ≤ +12 dB sobre la barra, conversiones incompletas no publicadas, cabeceras DSF/DFF dañadas. No hace falta volver a hacer los volúmenes enormes de antes.
8. **Pruebas:** fallan con el código anterior, son estables bajo carga, y mutaciones dirigidas en la lógica nueva. El corrector admite sin cubrir: tres casos de microsegundos (seguir leyendo tras rebobinar, no quitar `rewind_`, no salir del bucle tras `stop`), dos que solo atrapa un ensayo al azar (final de pista con orden pendiente), y dos sin repetir (olvidar la orden al detener, `eof` con prisa). Decide si alguna merece prueba antes de subir.
9. **Documentos:** D-289/D-290/D-291, mapa y guía `docs/fase8/PRUEBAS-integridad-etiqueta.md` dicen lo que hace el código; la guía la puede seguir alguien no técnico. Sin secretos, datos personales ni identificadores de modelo (salvo la línea Co-Authored-By).

## Herramientas
- Motor: `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`; también con TSan.
- Gradle: `python3 -I /opt/nimbeat-mvn/mirror.py` en segundo plano (detenlo al terminar), `/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/<nombre>.log :library:testDebugUnitTest :app:testDebugUnitTest --continue` y `:app:assembleRelease :lab:assembleRelease`. Se puede correr en el checkout principal: no cambia archivos versionados.
- Mapa: `python3 docs/mapa/lineas.py --revisar`.
- Ensayos de revisiones previas que puedes consultar o adaptar: `/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz` y `/tmp/claude-0/s/419623225895/scratchpad/fx3`; escribe los tuyos para lo nuevo.
- Trabaja en paralelo lo independiente (Gradle en segundo plano mientras lees) y divide ensayos en tandas de alrededor de un minuto.

## Informe
Empieza con **APROBADO** o **CAMBIOS NECESARIOS**. Bloquea solo por un error real que afecte al usuario en situaciones creíbles (volumen, música alterada o faltante respecto de `main`, saltos peores que en `main`, avisos falsos frecuentes, cierres, congelamientos, archivos incompletos publicados) o pruebas que fallen; lo demás va como menor.
Para cada hallazgo: gravedad, archivo:línea, cómo reproducirlo, medida frente a `main`, si ya existía en `main`, y arreglo sugerido. Separa lo ejecutado de lo deducido. Da cifras de cada batería (corridas, falladas, omitidas), lo que no pudiste probar y las pruebas intermitentes con su causa. Termina con menores y preexistentes para después.

---

# 16. Estabilizar dos pruebas del motor (2026-12-26T07:11 UTC · Agent · sonnet · medium)

Corrige dos pruebas intermitentes del motor de Nimbeat. Responde en español. SOLO puedes modificar `/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp` (y los números de línea del mapa si la herramienta los actualiza). El código del motor está bien: no lo toques. No relajes, saltes ni borres ninguna comprobación.

Checkout: `/home/user/Nimbeat`, rama local `pr2-local` (HEAD 91a5c08). Sin push, sin PR, sin cambiar de rama, sin GitHub, sin lanzar agentes.

1. `testHeardSignal`, `CHECK(changes == 3)`: el bucle hace 400 vueltas sin esperar; si el hilo decodificador no recibe procesador, se acaban antes de oír la tercera pista. Medido con `-O2`: falla 1/40 sin carga y 10/40 con 4 procesos ocupando CPU. Arreglo: dormir ~1 ms cuando `pull` devuelva 0 y limitar por tiempo generoso (p. ej. 20–30 s) en vez de por número de vueltas, conservando lo que la prueba comprueba.
2. `testNobodyWaitsForRetries`, caso DFF (`!e.finished() && e.seek(7, 0.1)`): con mucha carga se agotan los 4 intentos de 300 ms antes del salto. Arreglo: usar la lectura colgada (`faults.hang`, ya existe en las pruebas; mira cómo la usa `testOrdersDuringASlowSeek`) en lugar de depender de tiempos, de modo que siga comprobando que nadie espera las repeticiones. Debe seguir fallando si las órdenes sí esperaran.

Comprueba:
- Sin carga y con carga (4 procesos `yes > /dev/null` u otros, que luego detienes tú): cada prueba corregida al menos 40 veces con `-O2`, 0 fallos. Compila en `/tmp/claude-0/s/419623225895/scratchpad/m1m2`; hay ensayos que compilan estas pruebas en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev4`; mira `engine/src/test/cpp/run.sh` para los argumentos.
- Que cada prueba aún detecta el error: aplica en una copia una mutación razonable del motor (para la 1, que la etiqueta oída cambie al decodificar y no al oírse; para la 2, que `hurry_` no se ponga al llegar una orden) y mira que falla.
- La batería completa: `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`.
- `python3 docs/mapa/lineas.py` y luego `python3 docs/mapa/lineas.py --revisar`.

Haz un solo commit local, mensaje en español, terminado en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
Ningún otro identificador de modelo ni dato personal. Deja `git status` limpio y detén tus procesos.

Informe breve: qué cambiaste, fallos antes/después con y sin carga, mutaciones, resultado de la batería y commit. Si algo no quedó resuelto, dilo al principio.

---

# 17. CI falla: etiqueta WavPack de tamaño fijo (2026-12-26T08:20 UTC · SendMessage)

Falta corregir una prueba más del motor: la CI del PR 14 falla en `testShapeChangesMidFile` (host_tests.cpp ~2430-2468), aunque aquí pasa.

Registro de GitHub: `WavPack float y después enteros: 30000 frames, rms 0.354 y 0.354` y lo mismo para `enteros y después float` (2 FALLOS; deberían ser ~60000 frames). Hipótesis, compruébala: `follow` quita 93 bytes fijos (`v.resize(v.size() - 93)`) de la etiqueta APE final, pero su largo incluye el texto «Lavf…», que cambia con la versión de ffmpeg (aquí 6.1.1, en GitHub 8.0.1: ubuntu-26.04). Con otro largo, el segundo archivo queda corrido y no se lee.

Encargo (mismos límites que antes: solo host_tests.cpp; no toques el motor, no relajes comprobaciones, sin push):
1. El checkout está ahora en la rama `huemulmeister/vigilant-edison-46ui7i` (mismo HEAD d8fbe3f). Trabaja y haz el commit local ahí.
2. Reproduce primero la falla aquí: genera los WavPack con una etiqueta de otro largo (por ejemplo reescribiendo la etiqueta en una copia, u otro texto de encoder) y confirma exactamente «30000 frames».
3. Corrige `follow` para que encuentre el final de los bloques recorriendo los `wvpk` (tamaño + 8), sin depender del largo de la etiqueta ni de que exista.
4. Prueba con etiqueta de 0, 92, 93 y 120 bytes aprox.: todo correcto. Comprueba con una mutación del decodificador (leer enteros como float) que la prueba aún detecta el ruido.
5. Busca en host_tests.cpp otras suposiciones que dependan de la versión del programa ffmpeg o del compilador (tamaños fijos, desplazamientos) en lo agregado por `git diff origin/main..HEAD`, y corrige las que puedan fallar. En GitHub ya pasó el resto de la batería, así que no reescribas nada que no lo necesite.
6. Batería completa con ASan/UBSan, `python3 docs/mapa/lineas.py` y `--revisar`, un commit en español con las mismas dos líneas finales, `git status` limpio.

Informe breve con la reproducción antes/después.

---

# 18. PR 3: negociar formato USB (2026-12-26T15:39 UTC · Agent · opus · high)

Implementas el hallazgo 4 de la auditoría del motor de audio de Nimbeat (reproductor de música Android bit-perfect a DAC USB: motor C++ + Kotlin): negociar el formato USB usando frecuencia, canales y profundidad conjuntamente. Responde en español. No termines hasta cerrar el encargo completo.

## Dónde
`/home/user/Nimbeat`, rama local `huemulmeister/vigilant-edison-46ui7i` (HEAD 5bcde41), que ya contiene los hallazgos 2, 3 y 5 aprobados y probados por el usuario en su equipo. Tu trabajo se suma encima, en commits locales pequeños, guardados en cuanto cada parte esté probada. NO hagas push, PR, ni cambies de rama; no escribas en GitHub, no programes nada, no lances agentes. Mensajes de commit en español, terminados en:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
Ningún otro identificador de modelo, secreto ni dato personal en archivos o commits. Lee antes `CLAUDE.md`, `docs/mapa/README.md` y lo que señale, y en `docs/DECISIONS.md` D-10 a D-16, D-90 a D-92, D-109, D-113, D-124 y D-288 a D-291. Auditoría: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`, hallazgo 4 (y la fila de robustez que toque). Temporales: `/tmp/claude-0/s/419623225895/scratchpad/pr3`.

## El problema
Un MP3/AAC/Opus/Vorbis se decodifica en float y se declara como 32 bits (`wireFor`, `Engine.cpp` ~23: `validBits = s.bitsPerSample`). `UsbAudioOutput::chooseAlt` (~431) descarta toda alternativa con menos bits, así que un DAC de 24 (o 16) bits rechaza el MP3 aunque pueda sonar. Además, la frecuencia se elige con una lista de frecuencias que no distingue la profundidad: un DAC que ofrece 96 kHz solo a 16 bits y 48 kHz a 24 puede quedar mal emparejado. La ruta Compartido ya trata float como 24 bits (`Player.kt` ~1707).

## Qué se pide
1. **Separar tres cosas:** precisión real de la fuente, representación de trabajo del motor y formato que recibe el DAC. Negociar frecuencia + canales + profundidad juntos contra las alternativas reales del DAC (cada alt con sus frecuencias, UAC1 y UAC2).
2. **Fuentes con pérdida (float), y audio ya convertido o remuestreado:** eligen la mejor salida PCM compatible (preferir ≥24 bits; si solo hay 16, 16), y se cuantizan con dither cuando se reduce la precisión.
3. **PCM sin pérdida, política estricta por defecto, como hoy:** si el DAC no ofrece la profundidad del archivo a esa frecuencia, en exclusivo no se reduce en silencio. Un ajuste (apagado por defecto) permite reducir con dither. Un solo interruptor, ubicado donde ya están los ajustes de la salida exclusiva o del perfil del DAC, siguiendo el patrón visual, los textos en español e inglés y la persistencia existentes; nada de rediseño. El mensaje de rechazo dice qué ofrece el DAC y que existe ese ajuste (o Compartido). Un WAV/FLAC de 32 bits enteros o float sin pérdida (PCM float de archivo) merece criterio propio: decídelo con cuidado y justifícalo, sin empeorar lo que hoy suena en un DAC de 32 bits.
4. **La reducción es explícita:** la ruta de señal muestra lo que de verdad se envía (p. ej. 24 → 16 bits con dither) y nunca dice «bit-perfect» para ello. Para 16 bits en contenedor de 24 o 32 (relleno con ceros), sigue siendo bit-perfect. Respeta D-291: la etiqueta es de la canción que se oye y sale de datos.
5. **Encadenado sin pausa:** `Engine::fits` compara `validBits`. Un MP3 debe encadenarse tras una pista de 24 bits o remuestreada cuando cabe en el mismo cable, y al revés, sin reabrir de más y **sin reducir a escondidas** una pista sin pérdida que viene después de una de menos bits. Hoy un MP3 no se encadena tras una pista remuestreada: corrígelo.
6. **Conserva** las reglas de DoP (PCM ≥24 bits con marcadores intactos, jamás dither, volumen ni remuestreo) y DSD nativo (RAW_DATA, subslot 4). Un formato mal elegido puede sonar como ruido a todo volumen: es el riesgo principal. Los `altOverride` forzados a mano, `dacAcceptsDsd` y el modo Automático (D-113, D-109) siguen funcionando, y el formato transmitido debe coincidir siempre con el alt elegido (subslot, bits, canales, frecuencia confirmada).
7. No cambies el sonido en el caso común: en un DAC como el FiiO Q11 (alts de 16/24/32 bits y DSD), FLAC 16/24, DoP y DSD nativo deben salir idénticos byte a byte por el cable; si para MP3 cambia el alt elegido (32 → 24) decide si conviene (el camino de menor riesgo es mantener el que hoy funciona cuando existe) y documenta por qué. Compartido, Sistema y Quad DAC no cambian salvo que sea imprescindible; si lo es, explícalo.
8. D-288 intacta: silencio → volumen → foco → música. Sin trabajo, memoria ni candados nuevos en el hilo de audio.

## Pruebas
Primero la prueba que falla (MP3 estéreo 48 kHz contra DAC simulado solo de 24 bits). Después la matriz de la aceptación, con DAC simulados: fuentes enteras de 16/24/32 y float (MP3, AAC, Opus, Vorbis, WAV float) × DAC de solo 16, solo 24, solo 32, mixtos, y uno que ofrece distintas frecuencias según la profundidad × UAC1/UAC2 × ajuste encendido/apagado × DoP/DSD nativo/DSD→PCM. Verifica los bytes reales del cable (no solo la decisión), la frecuencia pedida, el dither (media y espectro o error acotado, sin truncar), y la etiqueta. Cadenas gapless mezcladas. Kotlin: pruebas del ajuste, del mensaje de rechazo y de la ruta. Que nada dependa de la versión de `ffmpeg` (GitHub usa Ubuntu 26.04 con ffmpeg 8.0.1; aquí hay 6.1.1) ni de tiempos ajustados. Haz mutaciones de la lógica nueva y comprueba que se detectan.

## Fuera de alcance (solo anotar si lo ves)
`lastError_` USB entre hilos, elección de la unidad de volumen, silencio exacto con volumen 0, dividir `Player.kt`, Repetir una canción, la rama de Windows. No agregues mejoras no pedidas.

## Documentos
D-292 en `docs/DECISIONS.md` (mismo estilo que D-289 a D-291; di qué eligió el desarrollo), mapa (`python3 docs/mapa/lineas.py` después de tocar código), y una guía para el usuario en `docs/fase8/PRUEBAS-formato-usb.md`: corta, en lenguaje simple, para alguien no técnico, con el S24 + FiiO Q11 (perilla baja primero): FLAC de 16 y 24 bits, MP3, DSD por DoP y nativo, mezcla de MP3 y FLAC en una cola sin pausas, qué debe decir la ruta en cada caso, y qué solo se nota con un DAC más limitado.

## Comprobación final (todo)
- `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`, y la misma batería con TSan.
- Salida bit a bit contra `origin/main` y contra 5bcde41 en los casos que no deben cambiar.
- Gradle: `python3 -I /opt/nimbeat-mvn/mirror.py` en segundo plano (detenlo al terminar; detén solo procesos tuyos), `/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/<nombre>.log :library:testDebugUnitTest :app:testDebugUnitTest --continue`, y `:app:assembleRelease :lab:assembleRelease` (ojo: la app `lab` también usa el motor).
- `python3 docs/mapa/lineas.py --revisar` y `git status` limpio.
Adelanta en paralelo lo independiente. No saltes, relajes ni desactives pruebas; si alguna es intermitente, busca la causa.

## Informe
Lo no resuelto o dudoso, primero. Después: qué cambiaste y por qué; tabla fuente × DAC con lo que se envía antes y ahora; decisiones que tomaste y que el usuario podría querer cambiar; qué notará con el Q11; cifras de las baterías; mutaciones; qué no pudiste probar; commits; y qué debería adaptar la rama de Windows (usa el mismo motor con WASAPI, que ya prueba 32, 24 y 16 bits).

---

# 19. Revisar PR 3: formato USB (2026-12-26T16:46 UTC · Agent · opus · high)

Eres el revisor independiente de una corrección del motor de audio de Nimbeat (reproductor Android bit-perfect a DAC USB; Kotlin + C++). No la escribiste y no tienes las explicaciones de quien la hizo, a propósito. Tu veredicto decide si se sube al PR 14 y llega a los oídos del usuario por un DAC USB: un formato mal elegido puede sonar como ruido fuerte. Responde en español simple.

## Qué revisar
- Repositorio `/home/user/Nimbeat`, rama `huemulmeister/vigilant-edison-46ui7i`. Commits a revisar: `5bcde41..f3f5195` (5 commits). La base 5bcde41 ya está revisada, probada por el usuario y en GitHub: solo te importa lo que cambian estos commits y cómo se junta con lo anterior.
- Lee primero `CLAUDE.md`, `docs/mapa/README.md` (y lo que señale: `docs/mapa/motor.md`, `reproductor.md`, `sonido-y-salidas.md`), y en `docs/DECISIONS.md` las filas D-10 a D-16, D-109, D-113 y D-288 a D-292.
- Auditoría: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md`, hallazgo 4 (línea ~70).

## Qué debía lograr (criterios de aceptación)
1. Separar precisión de la fuente, representación de trabajo y formato que recibe el DAC. Negociar frecuencia, canales y profundidad **juntos**, con lo que el DAC ofrece de verdad (incluye un DAC con frecuencias distintas según la profundidad, UAC1 y UAC2).
2. MP3, AAC, Opus y Vorbis (float) suenan en exclusivo en un DAC de solo 24 o solo 16 bits, con dither cuando se quitan bits y un solo redondeo.
3. PCM sin pérdida: estricto por defecto. Si el DAC no llega, se rechaza con un aviso claro; un único interruptor, apagado por defecto, permite reducir con dither. Toda reducción queda explícita en la ruta de señal.
4. DoP y DSD nativo intactos, con cualquier volumen, ecualizador o estado del interruptor. Nunca dither, ganancia ni recorte sobre marcadores DoP o palabras DSD.
5. En un DAC con 16, 24 y 32 bits y DSD (así se supone el FiiO Q11), FLAC, DoP y DSD nativo salen **byte a byte** igual que en 5bcde41.
6. Sin pausa: unir canciones a la misma frecuencia (FLAC 24 → MP3, remuestreada → MP3, etc.) sin muestra de más ni de menos, y sin que una unión degrade una canción sin pérdida, la deje mal etiquetada o la mande con otros bits.
7. La etiqueta corresponde a la canción que se oye (D-291), y el formato que dice la ruta es el que de verdad recibe el DAC.
8. No romper D-288 a D-290: arranque en silencio, volumen y foco antes de la música, canción cortada, un solo redondeo, saltos.
9. Sin reservar memoria, candados ni bloqueos nuevos en el hilo de audio.

## Cómo comprobarlo
No confíes en que las pruebas existentes pasen: lee el diff completo y busca el caso que no cubrieron. Escribe tus propios ensayos, sobre todo:
- Descriptores raros: subslot distinto de la resolución (24 en 4 bytes, 32 anunciados con 24 útiles), varios alts con la misma profundidad, solo mono, sin PCM, paquetes que no alcanzan, frecuencias continuas o por rango, reloj compartido, alts de DSD/RAW mezclados con PCM, UAC1 de 16 bits.
- Alineación de bits en el cable: que la reducción quede en los bytes altos correctos y no salga ruido o silencio.
- Cambios a mitad de reproducción: volumen, ecualizador, ReplayGain, salto, siguiente, cambio de DAC o reconexión, cambiar el interruptor; que quede dither donde corresponde y nada donde es bit-perfect.
- Colas mezcladas de tres o más canciones (16 → MP3 → 24 → DSD convertido → 16), con comparación exacta contra lo que entrega el decodificador.
- Kotlin: rechazo, aviso, textos en ambos idiomas, interruptor por DAC (guardado, valor inicial, copia de seguridad/ajustes si existen), Compartido, Quad DAC, salida del sistema, DLNA/Chromecast, y la app `lab`, que todos sigan bien. ¿El rechazo salta la canción, para la cola o deja la app en un estado raro?
- Compara contra 5bcde41 compilando esa versión aparte y comparando los bytes del cable.
- Mutaciones de las líneas críticas: ¿alguna prueba se da cuenta?
- Que ninguna prueba existente se haya debilitado (revisa los cambios a pruebas ya existentes).
- `docs/DECISIONS.md` D-292, la guía `docs/fase8/PRUEBAS-formato-usb.md` y el mapa dicen lo que hace el código, y la guía sirve a alguien que no programa y es segura para los oídos.

Corre también las baterías completas:
```
cd /home/user/Nimbeat
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # en segundo plano; detén solo la tuya al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev-pr3.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/rev-pr3-apk.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py --revisar
```
Y ThreadSanitizer sobre las pruebas del motor (mira cómo compila `run.sh`). Si algo falla una vez, busca la causa: no lo des por inestable sin demostrarlo. Hay 4 h de margen; no hace falta apurarse, pero corre lo largo en segundo plano. SDK en `/opt/android-sdk`.

## Límites
- **No corrijas nada ni hagas commits, y no subas ni publiques nada en GitHub.** Trabaja en copias (`git worktree` o `cp`) dentro de `/tmp/claude-0/s/419623225895/scratchpad/pr3rev`. Al terminar, el checkout principal debe estar en f3f5195 y con `git status` limpio; quita los worktrees que crees.
- No toques la rama de Windows. No desactives la verificación TLS. Detén solo procesos que hayas iniciado tú. No lances otros agentes.
- Quedan fuera, ya conocidos (no los reportes de nuevo): Repetir una canción la repite una sola vez; Detener espera la lectura de red en curso; saltos lentos sin red; volumen Software con DSD mientras abre; dither a 24 al convertir a 16 para DLNA; saltos inexactos en Ogg/Opus/MKA; la «tabla de robustez» de la auditoría; dividir `Player.kt`. Repórtalos solo si estos commits los empeoran.

## Informe final
1. **Veredicto:** APROBADO o CAMBIOS NECESARIOS.
2. **Bloqueantes:** archivo:línea, cómo se reproduce (entrada → resultado), qué notaría el usuario y si lo comprobaste ejecutando o solo leyendo.
3. **Menores**, separados, indicando si convienen antes de subir.
4. Qué corriste, con resultados reales, y qué no pudiste comprobar.
5. Tabla corta: por cada criterio 1 a 9, cumple / no cumple / no comprobable aquí, y cómo lo sabes.
Bloquea solo por fallos reales que afecten al usuario, seguridad auditiva, integridad del audio, etiquetas falsas o pruebas que no prueban; no por gusto de estilo.

---

# 20. Aclarar textos del formato USB (2026-12-26T18:20 UTC · Agent · sonnet · medium)

Corrección pequeña de textos en `/home/user/Nimbeat`, rama `huemulmeister/vigilant-edison-46ui7i` (HEAD f3f5195). Lee `CLAUDE.md`. Solo textos: no cambies código C++ ni lógica Kotlin. No hagas push ni toques GitHub.

Contexto: D-292 (`docs/DECISIONS.md`) agregó en la página de cada DAC el interruptor «Reducir bits si el DAC no llega», apagado por defecto. Con él apagado, una canción sin pérdida con más bits de los que ofrece el DAC no suena. **Excepción, a propósito y ya en D-292:** si a la canción hay que cambiarle también la frecuencia (remuestrearla) o convertirla de DSD a PCM, suena igual, en la mejor salida que haya, con dither, y la ruta de señal lo dice. Ejemplo en un DAC de solo 48 kHz/16 bits: FLAC 24/48 se rechaza; FLAC 24/44,1 o 24/96 suena convertido. Dos textos dicen que nunca suena, y la guía omite un efecto.

Haz:
1. `dac_reduce_bits_note` en `app/src/main/res/values-es/strings.xml` y `app/src/main/res/values/strings.xml`: que siga corto y claro, pero sea cierto con la excepción. Conserva el estilo de los textos vecinos y los escapes de Android. Mira si alguna prueba busca ese texto (`grep` en `app/src/test`) y si otro texto (el aviso de rechazo, el nombre del nivel en la ruta) dice lo mismo de forma falsa; corrígelo solo si es falso.
2. `docs/fase8/PRUEBAS-formato-usb.md`, sección del DAC limitado: que el paso 2 sea cierto con la excepción (indica con qué canción probar: misma frecuencia que el DAC sí ofrece, más bits), y di que una canción rechazada **detiene la cola** en esa canción con el aviso, no salta a la siguiente. Lenguaje simple, para alguien que no programa.
3. Comprueba que la fila D-292 describe la excepción y que el rechazo detiene la cola; agrega una frase si falta.
4. Lee el código para confirmar lo que escribes (`depthOf` y `wireFor` en `engine/src/main/cpp/engine/Engine.cpp`; `prepareUsb` en `app/src/main/java/app/nimbeat/player/Player.kt`).

Comprueba: `python3 docs/mapa/lineas.py` y luego `--revisar`; y las pruebas de la app: arranca `python3 -I /opt/nimbeat-mvn/mirror.py` en segundo plano (detén solo la tuya al final) y corre `/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/textos.log :app:testDebugUnitTest --continue`. Si falla una prueba, no la saltes ni la debilites: informa cuál y por qué.

Un commit, mensaje en español, que termine con estas dos líneas:
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww

Informe final corto: textos antes → después, resultado real de cada comprobación, y hash del commit. Deja `git status` limpio.

---

# 21. Fase 4A: robustez del motor y USB (2026-12-26T21:16 UTC · Agent · opus · high)

Implementas el encargo 4A de la corrección del motor de audio de Nimbeat (reproductor Android bit-perfect a DAC USB; Kotlin + C++). No termines hasta completarlo. Lo revisará después otro agente que no verá tus explicaciones. Responde en español simple.

## Punto de partida
- Repositorio `/home/user/Nimbeat`, rama `huemulmeister/vigilant-edison-46ui7i`, HEAD `fbbd352` (= origin, head del PR 14). El usuario ya probó esta versión en su teléfono y funciona: **no la empeores**.
- Lee `CLAUDE.md`, `docs/mapa/README.md` y `docs/mapa/motor.md`, `sonido-y-salidas.md`, `pruebas-y-compilacion.md`; en `docs/DECISIONS.md` D-10 a D-16, D-29, D-109, D-113, D-114, D-116 y D-288 a D-292; y la tabla «Robustez, rendimiento y mantenimiento» de la auditoría: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md` (línea 94). Los enlaces de la auditoría apuntan a código viejo: comprueba cada punto en el código actual. Si ya no es un problema, no lo toques y dilo con la prueba.

## Qué corregir (motor C++ y módulo `engine/`)
1. **Error USB entre hilos.** `UsbAudioOutput::lastError_` es un `std::string` que escribe el hilo USB y lee `statsJson` desde otro. Publícalo sin carrera (código y etapa atómicos; el texto se arma fuera del hilo de audio).
2. **Cerrar la salida USB sin quedarse esperando.** `stop()` hace `join` mientras `streamLoop` puede estar bloqueado en `USBDEVFS_REAPURB`. Que la espera se pueda interrumpir y tenga un tope corto (por ejemplo `poll` más `REAPURBNDELAY`), sin girar en vacío, sin cambiar el ritmo de audio ni perder el drenado al final de la cola. Cubre: DAC desconectado mientras suena, DAC que deja de responder, `stop` repetido, `stop` durante el arranque, y que no se libere memoria de un URB todavía en curso.
3. **Volumen por hardware: la unidad correcta.** `probeVolume` toma la primera Feature Unit con rango; en un DAC con micrófono puede ser la de captura. Elige la que está en el camino de reproducción (terminal de entrada USB streaming → … → salida de audio), siguiendo el recorrido de los descriptores en UAC1 y UAC2. Si el recorrido no se puede resolver, conserva el comportamiento actual solo cuando no haya duda (una única candidata y ninguna captura); en caso de duda, no digas que hay volumen por hardware. Redondea al paso (`res`) del DAC **hacia abajo** (nunca más fuerte que lo pedido), y comprueba con GET_CUR el valor efectivo cuando el DAC lo permita: si quedó más fuerte que lo pedido en más de un paso, la orden falló. Ojo: un DAC que no responde GET_CUR o devuelve basura no debe perder el volumen que hoy funciona; justifica la regla. En un DAC normal de una sola unidad, como se supone el FiiO Q11, todo debe seguir igual.
4. **Silencio exacto.** Con ganancia digital cero, el dither deja muestras distintas de cero. Tras la rampa, PCM en cero exacto. Ofrece además en el motor una forma de callar por completo (PCM en ceros tras rampa; DoP y DSD nativo con su patrón de silencio válido, sin romper los marcadores DoP), pensada para que la app la use cuando la barra está en 0 también con volumen por hardware y con DSD. Mira qué dicen las decisiones sobre DSD y volumen antes de definirla; expónla en JNI y `NativeEngine.kt`, pero **conectarla en `Player.kt` es del encargo siguiente**: deja escrito cómo usarla. No uses el control mute del DAC: podría quedar mudo para otras apps.
5. **Salto que falla.** Comprueba en el código actual (reescrito en D-289) si alguna ruta mueve la posición o el segmento aunque el salto no se haya logrado (motor y resultado que recibe la app). Corrige lo que quede en el motor.
6. **Interfaz USB no conseguida.** `UsbDac.open` ignora el resultado de `claimInterface`. Si no se consigue la de reproducción, falla de forma clara, suelta lo tomado y cierra la conexión. Que una interfaz ajena (micrófono, control) no conseguida no impida sonar si no hace falta.
7. **AAudio con un error distinto de desconexión.** Que el reproductor no quede esperando un fin normal: el motor debe informar que la salida murió. Mira cómo lo consume `Player.kt` hoy y deja el dato listo; si basta un cambio mínimo en `Player.kt`, hazlo.
8. **Guardas pequeñas:** `wireFor` divide por cero con frecuencia 0 y un DAC; con un DAC USB antiguo de paquete justo (UAC1, 192 bytes, 48 kHz/16/estéreo), el aviso da un motivo falso («no anuncia 48 kHz», «no ofrece PCM estéreo»). `fitsPacket` exige sitio para un cuadro de más aunque el DAC no pida ajustes de ritmo: corrígelo si es seguro (endpoint adaptativo o síncrono y frecuencia que da cuadros enteros por paquete); si no lo es, corrige el motivo.
9. **Solo medir, no cambiar:** cuánto tarda en el hilo de audio recalcular los filtros al mover 32 bandas (`Dsp::update`), a 48 y 384 kHz, comparado con lo que dura un bloque. Informa los números y si valdría la pena moverlo a otro hilo.

## Reglas
- Para cada punto, primero la prueba que falla con el código actual, después la corrección. Un DAC o un kernel USB simulados sirven (mira cómo lo hacen las pruebas existentes en `engine/src/test/cpp/host_tests.cpp`).
- El hilo de audio no reserva memoria, no toma candados que puedan esperar y no arma textos.
- Sin procesamiento y con volumen a tope, la salida debe ser **byte a byte** igual a la de fbbd352 (FLAC, MP3, DoP, DSD nativo; USB, AAudio y Quad DAC). Compáralo compilando esa versión aparte.
- No rompas D-288 a D-292. No debilites, saltes ni desactives pruebas. Si algo falla una sola vez, busca la causa.
- Un commit por punto (o por grupo pequeño), en cuanto esté probado, por si el trabajo se corta. Mensajes en español que terminen con:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
  Ningún otro identificador de modelo en el repositorio.
- **Sin push, sin GitHub.** No toques la rama de Windows ni otras ramas. No desactives la verificación TLS. Detén solo procesos tuyos. No lances otros agentes. Archivos temporales en `/tmp/claude-0/s/419623225895/scratchpad/pr4a`.
- Documentación en el mismo cambio: decisiones nuevas desde **D-293** en `docs/DECISIONS.md` (pocas filas, claras, sin jerga innecesaria), el mapa, y `docs/fase8/PRUEBAS-robustez.md` con lo que el usuario puede comprobar en el S24 con el FiiO Q11, el G7 y el V50 (lenguaje para alguien que no programa; perilla baja y audífonos fuera de los oídos al principio). El encargo siguiente agregará sus pasos a esa guía.

## Fuera de alcance
Dividir `Player.kt`; cambios en `Player.kt` más allá de lo mínimo del punto 7 (el encargo 4B se ocupa: Detener en el hilo principal, etiqueta tras un rechazo, DSD con volumen Software al abrir, órdenes que se pierden); analizador; dither para DLNA; saltos inexactos en Ogg/Opus/MKA; DFF con `CMPR` impar. Si ves otra cosa, infórmala sin tocarla.

## Comprobación final
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
python3 -I /opt/nimbeat-mvn/mirror.py    # en segundo plano; detén solo la tuya al terminar
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4a.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4a-apk.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
Más ThreadSanitizer sobre las pruebas del motor (mira cómo compila `run.sh`) y mutaciones de las líneas críticas. SDK en `/opt/android-sdk`. Corre lo largo en segundo plano. GitHub usa ffmpeg 8.0.1 y aquí hay 6.1.1: que tus pruebas no dependan de la versión.

## Informe final
Por punto: era real o no y cómo lo sabes, qué cambió, qué notará el usuario, prueba que lo cubre. Luego: lo dudoso o no resuelto primero, qué no pudiste probar, cómo debe usar `Player.kt` lo nuevo (para 4B), qué debe adaptar la rama de Windows, commits, y resultados reales de cada comprobación. Deja `git status` limpio.

---

# 22. Punto 10: cortes durante la reproducción (2026-12-26T21:25 UTC · SendMessage)

Punto 10 agregado al encargo 4A: el usuario informa que la música se le detiene sola después de un rato, también con Wi-Fi. Todavía no sabemos con qué salida ni si es a mitad de canción.

La parte del reproductor (la siguiente canción que no abre, el bloqueo de Wi-Fi, etc.) la hará el encargo 4B: no la toques. Lo tuyo es el motor y el USB, solo salida y consumidor:
- Haz una lista de todo lo que puede terminar `streamLoop`, la salida AAudio o `LegacyTrack` sin que el usuario lo pida.
- Mira si un tropiezo pasajero (un SUBMITURB que falla una vez, un URB con error, un feedback raro, un microcorte del bus, la pantalla apagada que atrasa al hilo) corta la música para siempre. Si es así, corrígelo con un reintento acotado y sin ruido: al volver, conserva la alineación de cuadros, los marcadores DoP y la posición, y nunca repitas en bucle con un DAC desconectado. Un error definitivo (ENODEV, ESHUTDOWN) termina enseguida y con su motivo.
- Comprueba que `finished()` no pueda dar por terminada la canción con la cola vacía por un atraso del decodificador.
- Haz un ensayo largo simulado (varias horas de audio, a velocidad acelerada): contadores que se desbordan, deriva del feedback, posición. Busca lo que falle solo «después de un rato».
- Que la app reciba siempre el motivo (salida y etapa) cuando la salida termina sola, para que quede en Diagnóstico.

Como en el resto: primero la prueba que falla, un commit aparte y el resultado en el informe. Si no encuentras nada que corregir, dilo, con lo que probaste.

---

# 23. Corregir notificación del reproductor (2026-12-26T21:33 UTC · Agent · sonnet · medium)

Corrección pequeña y urgente en Nimbeat (reproductor Android, Kotlin). Trabaja SOLO en el worktree `/tmp/claude-0/s/419623225895/scratchpad/notif` (HEAD separado en fbbd352). **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí. Sin push, sin GitHub. Lee `CLAUDE.md` del worktree.

## Problema (ya reproducido)
En el S24 no aparece la notificación del reproductor, y la música se corta a mitad de canción cuando la app queda detrás: el servicio nunca pasa a primer plano y Android congela el proceso. Causa: `AutoLibraryCallback.onConnect` en `app/src/main/java/app/nimbeat/playback/AutoLibrary.kt` toma `super.onConnect(...)` de Media3 1.11.1 y copia sus `availablePlayerCommands` y `availableSessionCommands`. En esa versión ese resultado es un marcador con listas vacías («usa los valores por defecto»), así que al copiarlo todos los controladores, también el interno de la notificación, quedan sin permisos: ven una cola vacía, y Media3 no muestra notificación ni llama a `startForeground`.
Corrección que probé (está sin commit en el worktree): construir con `AcceptedResultBuilder(session, controller)` y sumar los comandos propios a los suyos. Ensayo sucio: `app/src/test/java/app/nimbeat/player/NotifProbe.kt` (sin commit).

## Haz
1. Deja la corrección limpia, corta y con un comentario en español de una o dos líneas que diga por qué no se copia el resultado de `super`. Mira en el bytecode/jar de Media3 (`/root/.gradle/caches/8.14.3/transforms/*/transformed/media3-session-1.11.1-runtime.jar`, con `javap`) qué da ese constructor a un controlador de confianza y a uno que no lo es (`isTrusted`), y comprueba que Android Auto, la pantalla de bloqueo y Bluetooth conservan los permisos que les corresponden. No des más permisos que Media3 por defecto, salvo los comandos propios; decide si «Me gusta» debe ir también a los no confiables y explícalo.
2. Convierte el ensayo en una prueba de verdad, `app/src/test/java/app/nimbeat/playback/PlaybackServiceTest.kt`, sin `println`, y borra `NotifProbe.kt`. Debe comprobar: al sonar, el servicio está en primer plano con su notificación, y el controlador ve la cola y puede pausar y pasar de canción; sigue en primer plano al cambiar de canción; en pausa la notificación sigue; al detener se quita; el botón Me gusta está disponible para la notificación. Comprueba que falla con el código anterior. Las clases falsas de `PlayerStartTest` sirven como en el ensayo; si algo es privado, busca la forma más simple. La prueba no puede depender de tiempos justos: usa esperas con condición.
3. Agrega la fila **D-298** en `docs/DECISIONS.md` (otro agente usa D-293 a D-297), con el estilo de las vecinas y breve: qué pasaba, por qué, qué se hace. Actualiza el mapa (`docs/mapa/`) donde corresponda y corre `python3 docs/mapa/lineas.py` y `python3 docs/mapa/lineas.py --revisar`.
4. Corre la batería de la app: `/tmp/claude-0/s/419623225895/scratchpad/notif-run.sh /opt/nimbeat-logs/notif-full.log :library:testDebugUnitTest :app:testDebugUnitTest --continue` (el espejo local de Maven ya está activo en 127.0.0.1:8899; no lo detengas; corre lo largo en segundo plano). No compiles el APK. No debilites ni saltes pruebas.
5. Un solo commit en el worktree, en español, que termine con:
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
Ningún otro identificador de modelo en el repositorio. `git status` limpio al final.

Informe corto: hash, qué quedó, qué falla sin la corrección (salida real), resultados reales de la batería, dudas. Si ves otros problemas del servicio, infórmalos sin tocarlos.

---

# 24. Quitar IDLE_PLAYER_NEVER o cerrar el hueco entre canciones (2026-12-26T21:41 UTC · SendMessage)

Buen trabajo con `onConnect`. Falta un cambio: `SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER` puede traer de vuelta el mismo corte.

**Por qué.** Al terminar una canción cuya siguiente tiene otro formato, `Player.onOutputEnded` pone `playing = false` y espera `engine.advance()` en otro hilo antes de poner `busy = true`. En ese instante `SessionPlayer.getState` da `STATE_IDLE`. Con NEVER, Media3 quita la notificación y saca al servicio del primer plano, y desde segundo plano Android puede negarse a devolverlo. Con el valor por defecto, Media3 la conserva y mantiene el primer plano durante su plazo de gracia.

**Qué hacer**
1. Quita `setShowNotificationForIdlePlayer(NEVER)` y deja el valor por defecto de Media3. Es preferible que tras Detener quede una notificación que se puede descartar a perder el primer plano entre canciones.
2. Cierra también el hueco, con el cambio más chico posible: que la sesión no pase por `STATE_IDLE` ni `playWhenReady=false` mientras se reabre la salida entre dos canciones. Por ejemplo, `busy = true` en el mismo paso que `playing = false` en `onOutputEnded` cuando hay siguiente, y siempre `busy = false` al salir, también si falla. Cuida que `isActive()`, la pantalla y `fullStart` (que maneja su propio `busy`) sigan bien. Mira si otras reaperturas (`reopenHere`, `selectOutput`, la salida directa cerrada) tienen el mismo hueco con una suspensión en medio; ciérralo solo donde exista. No toques más de `Player.kt`: otro agente trabaja en el motor y habrá que unir las ramas.
3. Pruebas: un cambio de canción **con reapertura** (la siguiente no encadenada: mira cómo lo simula `PlayerStartTest`). Registra todos los estados que ve el controlador y comprueba que ninguno sea IDLE ni `playWhenReady=false`, y que el servicio nunca deje el primer plano. Tiene que fallar sin el arreglo; si el hueco es una carrera, hazlo determinista reteniendo `advance` en el motor falso. Tras Detener, comprueba que el servicio deja el primer plano cuando Media3 lo hace y que la notificación se puede descartar; si queda en primer plano durante el plazo de gracia, dilo en el informe con lo que dura.
4. Corrige D-298, el comentario de `SessionPlayer` («detenido: la notificación se quita») y el mapa para que digan lo que pasa de verdad.
5. Batería completa de nuevo, `lineas.py --revisar`, y un commit nuevo encima del tuyo (no enmiendes). Tu firma de Sonnet está bien.

Mismo formato de informe.

---

# 25. Revisar corrección de la notificación (2026-12-26T21:47 UTC · Agent · opus · high)

Eres el revisor independiente de una corrección pequeña de Nimbeat (reproductor Android, Kotlin, Media3 1.11.1 solo para la sesión multimedia). No la escribiste. Tu veredicto decide si se sube al PR 14 y la prueba el usuario en un Samsung S24 (Android 16). Responde en español simple.

**Dónde:** worktree `/tmp/claude-0/s/419623225895/scratchpad/notif`, commits `fbbd352..5de7364` (2). **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí. No hagas commits ni push ni publiques nada en GitHub; deja el worktree en 5de7364 y limpio (haz tus ensayos en otra copia dentro de `/tmp/claude-0/s/419623225895/scratchpad/notifrev` y bórrala al final). No lances otros agentes. Detén solo procesos tuyos.

**Qué debía lograr**
1. El usuario no ve la notificación del reproductor en el S24 aunque tenga las notificaciones activadas, y la música se le corta a mitad de canción. Al sonar, el servicio debe estar en primer plano con su notificación multimedia, y no soltarlo mientras suene la cola: cambios de canción encadenados, con reapertura de la salida, saltos, siguiente/anterior, cambio de salida, error al abrir una canción, pausa y reanudar.
2. Los controladores (notificación, pantalla de bloqueo, Bluetooth, Android Auto, Asistente, widget, la propia app) tienen los permisos que Media3 da por defecto y no más; «Me gusta» funciona en la notificación. `PlaybackService` es exportado: que una app cualquiera no gane control.
3. `busy` no queda pegado en ningún camino (error, cancelación, Detener o Pausa durante la reapertura, desconexión del DAC) ni bloquea la pantalla o el botón de reproducir. No se rompen D-116 ni D-288 a D-292 (`docs/DECISIONS.md`).
4. Las pruebas prueban lo que dicen (mutaciones) y no son intermitentes. Ninguna prueba existente se debilitó.
5. D-298, comentarios y mapa dicen lo que hace el código.

**Cómo:** lee el diff completo y `PlaybackService`, `SessionPlayer`, `AutoLibrary` y `Player.kt` alrededor; comprueba Media3 en su bytecode (`/root/.gradle/caches/8.14.3/transforms/*/transformed/media3-session-1.11.1-runtime.jar`, `javap -p -c`), no de memoria. Escribe ensayos propios con Robolectric para las secuencias del punto 1 y con los controladores antiguos (MediaBrowserCompat/Android Auto) si se puede. Busca además qué otra cosa impediría la notificación en un Android 16 real: canal, ícono, permiso POST_NOTIFICATIONS, tipo de servicio, tamaño de la portada en la notificación o en la sesión, colas de miles de canciones, excepciones al pasar a primer plano.

**Correr:** una copia de `/tmp/claude-0/s/419623225895/scratchpad/notif-run.sh` que apunte a tu copia (primer argumento: registro; luego tareas de Gradle), con `:library:testDebugUnitTest :app:testDebugUnitTest --continue` y `:app:assembleRelease`, y `python3 docs/mapa/lineas.py --revisar`. Una copia nueva necesita `engine/ffmpeg/out` y `engine/soxr/out` para compilar el APK: cópialos desde `/home/user/Nimbeat` (solo leer). El espejo local de Maven ya corre en 127.0.0.1:8899: no lo detengas. Hay 4 núcleos y otro agente puede estar compilando: usa segundo plano para lo largo.

**Fuera de alcance (ya anotado para el encargo siguiente):** aviso si Android niega el primer plano, servicio destruido con música sonando, permiso de notificaciones al iniciar, WifiLock, reintentar la siguiente canción, motivo del cierre en Diagnóstico, hueco al conectar un Chromecast. Dilo solo si estos commits lo empeoran.

**Informe:** veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, cómo se reproduce y si lo ejecutaste o solo lo leíste; menores aparte; resultados reales de lo que corriste; qué solo puede confirmarse en el teléfono. Bloquea solo por fallos reales, no por estilo.

---

# 26. El DAC de prueba es un Hi-MAX, no el Q11 (2026-12-26T22:15 UTC · SendMessage)

Dato para el encargo 4A: el usuario ya no tiene a mano el FiiO Q11. Prueba con un adaptador USB «TTGK Technology Hi-MAX» en el S24.

Con ese DAC probó el PR 14 (fbbd352) en Exclusivo y le funcionó bien. No tenemos sus descriptores: se los pedí.
- No supongas en el código ni en las pruebas nada propio del Q11. Es probable que un adaptador así tenga entrada de micrófono, un solo reloj o volumen por USB en pasos gruesos, pero no lo sabemos: que tus pruebas del punto 3 (unidad de volumen de reproducción) y del punto 8 cubran un adaptador con micrófono, en UAC1 y UAC2.
- El volumen por USB que hoy le funciona no debe desaparecer ni cambiar de nivel por la regla de duda o por la comprobación con GET_CUR. Si algún caso razonable de adaptador con micrófono quedaría sin volumen por hardware, dilo primero en el informe.
- En `docs/fase8/PRUEBAS-robustez.md`, escribe los pasos para «tu DAC USB» y no solo para el Q11, sin prometer bits o formatos concretos.

---

# 27. Descriptores reales del Hi-MAX: volumen quizá del micrófono (2026-12-26T22:18 UTC · SendMessage)

Llegaron los datos reales del DAC del usuario (TTGK Hi-MAX 3302:12ca, informe de fbbd352). Parece ser justo el caso del punto 3: úsalo como DAC de prueba.

- UAC2, high speed, 8000 paquetes/s, interfaz de control 0, sincronía **adaptativa** en reproducción y sin feedback.
- Terminales de entrada: 1 (0201 micrófono, reloj 27), 34 (0201 micrófono, reloj 27), 14 (0101 USB streaming, reloj 30). Relojes 27 y 30, fuentes simples. Reloj 30: 44100, 48000, 96000, 192000 y 384000 (sin 88200 ni 176400).
- Interfaz 1 = captura, terminal 2, 1 canal, alts 1 (16/2) y 2 (24/3), endpoint 0x81.
- Interfaz 2 = reproducción, terminal 14, 2 canales, endpoint 7: alt 1 = 16 bits/2 bytes maxPacket 248; alt 2 = 24/3, 372; alt 3 = 32/4, 496. Sin DSD.
- **3 feature units.** `probeVolume` de fbbd352 eligió la **unidad 3**: 1 solo canal, `master: false`, -24 a 0 dB, paso 1,5 dB, actual 0. Mono y sin maestro en un DAC estéreo: casi seguro es la del micrófono. No sabemos los `bSourceID` ni los ID de las otras dos.

Haz:
1. Una prueba con este DAC (inventa las otras dos unidades de forma razonable y prueba variantes: con y sin volumen en la rama de reproducción, estéreo por canal, y maestro). Comprueba que nunca se use una unidad de captura, y que si la rama de reproducción no tiene volumen, `available` sea falso.
2. Que una unidad de reproducción con volumen en menos canales de los que suenan no se tome como volumen válido: bajaría un solo lado.
3. En el informe de Diagnóstico, agrega la topología que falta para casos así: cada feature unit con su id, origen, canales con volumen y si está en el camino de reproducción, más las terminales de salida. Sin números de serie ni datos personales.
4. Piensa qué ve el usuario al actualizar si tenía «Automático» o «Solo el DAC» y el volumen por USB deja de estar disponible: nunca debe sonar de golpe más fuerte que lo que marca la barra. En «Solo el DAC» queda FIXED, o sea a tope: dime en el informe cómo se comporta y qué debería hacer `Player.kt` (lo hará 4B).
5. Matriz de D-292 con este DAC: 88,2 y 176,4 no existen, así que DoP de DSD64 no cabe y va a PCM. Compruébalo.

Otro dato: su S24 usa **Android 17 (API 37)**.
Ojo con los números: otra rama local ya usó D-298 para la notificación. Deja los tuyos como están; el cambio de número lo hago al unir.

---

# 28. El teléfono usa Android 17: reglas nuevas de audio (2026-12-26T22:18 UTC · SendMessage)

Corrección al encargo de revisión: el S24 del usuario usa Android 17 (API 37), no Android 16. La app sigue con targetSdk 36.

Según https://developer.android.com/about/versions/17/changes/bg-audio (leído solo como resultado de búsqueda; compruébalo si puedes abrirla), en Android 17 **todas** las apps, sin importar su targetSdk, necesitan una actividad visible o un servicio en primer plano (que no sea de tipo corto) para reproducir audio, pedir el foco o cambiar el volumen en segundo plano; si no, el audio puede quedar en silencio sin error. Google aconseja mantener el servicio de tipo mediaPlayback durante fallos pasajeros de menos de 10 minutos.

Tenlo en cuenta al juzgar cualquier instante en que el servicio pueda salir del primer plano con la app detrás o la pantalla apagada, y al reanudar desde la notificación, Bluetooth o tras una llamada (pedir el foco también cuenta). Lo demás del encargo sigue igual.

---

# 29. Portadas acumuladas en memoria: solo la de la canción actual (2026-12-26T22:29 UTC · SendMessage)

El revisor aprobó los permisos y el `busy`, pero encontró un bloqueante en el mismo worktree (HEAD 5de7364):

`SessionPlayer.kt:~98`, `item()`: pone los bytes de la portada en todas las canciones de la cola que están en `p.meta`. Ahora que los controladores ven la cola, `MediaSessionLegacyStub.updateQueue` de Media3 decodifica todas esas portadas en cada cambio y guarda los bitmaps: unos 3,5 MB por portada distinta (30 canciones sonadas = 108 MB), y trabaja en el hilo principal. En una cola larga Android puede cerrar la app.

Haz:
1. Pon la portada solo en la canción actual (`if (i == p.index) m?.art?.let { … }`), con un comentario corto del porqué.
2. Prueba en `PlaybackServiceTest`: varias canciones con portadas distintas ya sonadas; la cola publicada en la sesión de Android lleva como mucho una imagen (o crece cero), y la notificación muestra la portada de la canción actual, también después de cambiar de canción. Comprueba que falla sin el arreglo.
3. Revisa si Android Auto u otro lugar (`AutoLibrary`, widgets) dependía de la portada de las demás canciones de la cola. Si es así, dilo; no lo amplíes.
4. **Renumera D-298 a D-299** en `DECISIONS.md`, comentarios, pruebas y mapa: otra rama ya usó D-298. Agrega ahí lo de las portadas. Precisa también la causa del corte: el S24 usa Android 17, que exige una pantalla visible o un servicio en primer plano para sonar en segundo plano (https://developer.android.com/about/versions/17/changes/bg-audio); di «lo más probable», porque no está comprobado en el teléfono.
5. Escribe `docs/fase8/PRUEBAS-notificacion.md`, corta y para alguien que no programa: el reproductor aparece en las notificaciones y en la pantalla bloqueada, con portada y botones; 30 minutos con otra app delante y con la pantalla apagada; pausa y sigue desde la notificación; cambio entre canciones de distinta frecuencia; tras Detener la notificación queda y se puede descartar. Con audífonos Bluetooth y con el DAC USB. Al empezar, volumen bajo.
6. Batería completa y `lineas.py --revisar`, commit nuevo encima. `AppScreensTest.quadDacCard` puede fallar a veces por una espera que falta en la prueba (ya conocido): si te pasa, repítela y dilo.

Mismo informe corto.

---

# 30. Revisar 4A: motor y USB (2026-12-26T23:24 UTC · Agent · opus · high)

Eres el revisor independiente de una serie de correcciones del motor de audio de Nimbeat (reproductor Android bit-perfect a DAC USB; C++ y Kotlin). No las escribiste y no tienes las explicaciones de quien las hizo, a propósito. Tu veredicto decide si llega a los oídos del usuario por un DAC USB. Responde en español simple.

## Qué revisar
- Tu copia: worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a`, HEAD ca2bef0. Los commits a revisar son `fbbd352..5f08c89` (12) más la unión ca2bef0. Lo de D-299 (notificación) ya está revisado: solo mira que la unión no lo dañe. **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí.
- Lee `CLAUDE.md`, `docs/mapa/README.md`, `docs/mapa/motor.md`, `docs/mapa/sonido-y-salidas.md`; en `docs/DECISIONS.md`, D-10 a D-16, D-29, D-109 a D-116 y D-288 a D-298; y la tabla «Robustez, rendimiento y mantenimiento» de `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/12554a73-Nimbeat-auditoria-motor.md` (línea 94).

## Criterios de aceptación
1. El error de la salida USB pasa entre hilos sin carrera, con etapa y código.
2. Detener la salida USB tiene un tope corto con un DAC desconectado, mudo o que falla; sin memoria liberada en uso (URB en curso), sin girar en vacío, sin alterar el ritmo ni perder el final de la cola. Detener repetido, y durante el arranque.
3. Un tropiezo pasajero (envío rechazado, URB con error, feedback raro) no corta la música para siempre; se recupera sin ruido, conservando alineación de cuadros, marcadores DoP y posición. Un error definitivo termina enseguida con su motivo. Nunca un bucle con un DAC desconectado.
4. El volumen por hardware usa la unidad del camino de reproducción, nunca la de un micrófono, en UAC1 y UAC2; nunca queda más fuerte que lo pedido; un DAC normal de una sola unidad sigue igual. Un DAC que responde mal GET_CUR no pierde un volumen que hoy funciona, y no se anuncia un volumen que no manda.
5. Con ganancia 0, ceros exactos en PCM. `setMuted` calla PCM, DoP y DSD nativo sin romper marcadores ni hacer clic, y al soltarlo vuelve bien.
6. Un salto fallido no mueve la posición ni el segmento; lo que se oye es lo que dice la barra, en todos los decodificadores.
7. Sin la interfaz USB de reproducción no se da por abierto y se suelta todo.
8. AAudio o el Quad DAC que mueren por cualquier error lo informan; el reproductor no queda esperando.
9. Paquete USB justo y rechazos con el motivo verdadero; sin división por cero.
10. Sin memoria, candados con espera ni textos en el hilo de audio. Sin procesamiento y con volumen a tope, salida **byte a byte** igual a fbbd352 (USB, AAudio, Quad DAC; FLAC, MP3, DoP, DSD nativo). No se rompen D-288 a D-292.

## El DAC real del usuario (S24, Android 17): TTGK Hi-MAX 3302:12ca
UAC2, high speed, 8000 paquetes/s, control en interfaz 0. Terminales de entrada: 1 y 34 (0201 micrófono, reloj 27), 14 (0101 USB streaming, reloj 30). Reloj 30: 44100, 48000, 96000, 192000, 384000. Interfaz 1 = captura mono, terminal 2, alts 16/2 y 24/3. Interfaz 2 = reproducción estéreo, terminal 14, endpoint 7, adaptativo sin feedback: alt 1 16/2 maxPacket 248; alt 2 24/3 372; alt 3 32/4 496. Tres feature units; la versión anterior eligió la unidad 3: un solo canal, sin maestro, -24 a 0 dB, paso 1,5 (se sospecha que es la del micrófono; los `bSourceID` no se conocen). El usuario usa volumen Software en Exclusivo y le funciona: no debe cambiar.

## Cómo
Lee el diff completo y busca el caso que las pruebas no cubren. Escribe ensayos propios: kernel USB simulado con órdenes, errores y retrasos al azar; descriptores al azar (Feature Unit, Mixer, Selector, Extension, ciclos, IDs repetidos, truncados, dos salidas, cadena con varias unidades de volumen, unidad compartida); saltos al azar con lecturas que fallan; `setMuted` con pausa, salto, cambio de canción y DoP. Compila fbbd352 aparte para comparar bytes. Muta las líneas críticas. Comprueba que las pruebas existentes modificadas no se debilitaron (se cambió una expectativa del paquete justo adaptativo: juzga si es correcto según la norma USB) y que no son intermitentes con la máquina cargada: quien lo hizo vio fallar una vez las pruebas USB sin encontrar la causa. Lee cómo `Player.kt` consume los datos nuevos. Revisa `docs/fase8/PRUEBAS-robustez.md` (clara, segura para los oídos) y que D-293 a D-298 y el mapa digan la verdad.

Corre en tu copia (4 núcleos y 15 GB compartidos con otro agente que también compila: usa `--max-workers=2` y lo largo en segundo plano):
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
/tmp/claude-0/s/419623225895/scratchpad/rev4a-run.sh /opt/nimbeat-logs/rev4a.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
/tmp/claude-0/s/419623225895/scratchpad/rev4a-run.sh /opt/nimbeat-logs/rev4a-apk.log :app:assembleRelease :lab:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py --revisar
```
y ThreadSanitizer sobre las pruebas del motor (mira cómo compila `run.sh`). El espejo de Maven ya corre en 127.0.0.1:8899: no lo detengas.

## Límites
No corrijas, no hagas commits ni push, no publiques nada en GitHub. No lances otros agentes. No desactives la verificación TLS. Detén solo procesos tuyos. Deja el worktree en ca2bef0 y limpio.
Ya conocido y encargado a otro (no lo reportes salvo que estos commits lo empeoren): conectar `setMuted` en `Player.kt`; «Solo el DAC» sin volumen con la barra bajo el máximo; reabrir una vez si la salida muere; Detener en el hilo principal; `AppScreensTest.quadDacCard` intermitente; precisión de saltos en Ogg/Opus/MKA; dividir `Player.kt`.

## Informe
Veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, entrada → resultado, qué notaría el usuario y si lo ejecutaste o solo lo leíste; menores aparte, diciendo cuáles convienen antes de subir; resultados reales; tabla de criterios 1 a 10; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales, no por estilo.

---

# 31. Fase 4B: reproductor (2026-12-26T23:24 UTC · Agent · opus · high)

Implementas el encargo 4B de Nimbeat (reproductor Android bit-perfect a DAC USB; Kotlin + C++). No termines hasta completarlo. Lo revisará otro agente que no verá tus explicaciones. Responde en español simple.

## Punto de partida
- `/home/user/Nimbeat`, rama `huemulmeister/vigilant-edison-46ui7i`, HEAD ca2bef0 (local; GitHub tiene hasta 28f4083). Un revisor trabaja en paralelo sobre el motor en otra copia: si encuentra algo del motor, se corregirá aparte; por eso toca en C++ solo lo que piden los puntos 2 y 4.
- Lee `CLAUDE.md`, `docs/mapa/README.md`, `docs/mapa/reproductor.md`, `sonido-y-salidas.md`, `motor.md`, `equipos-de-red.md`; en `docs/DECISIONS.md` D-16, D-27, D-29, D-47, D-109 a D-119, D-124, D-125 y D-288 a D-299.
- Notas de lo investigado, con líneas de código que pueden haberse movido y algunas hipótesis ya descartadas: `/tmp/claude-0/s/419623225895/scratchpad/pr4b/cortes.md`. Son contexto; manda este encargo. Comprueba cada cosa en el código actual: si ya no pasa, no lo toques y dilo con la prueba.
- Teléfono del usuario: S24 con Android 17, app con targetSdk 36, DAC USB TTGK Hi-MAX (UAC2, PCM 16/24/32, 44,1/48/96/192/384 kHz, sin DSD; probablemente sin volumen USB en la reproducción) y audífonos Sony WH-1000XM4. En Exclusivo usa volumen **Software**. También LG G7 y V50.

## Qué hacer, por prioridad
1. **Volumen y oídos.**
   a. DSD con volumen Software: mientras se abre no puede sonar al volumen del DAC ni a tope.
   b. Con la barra en 0, silencio total también con volumen por hardware y DSD, usando `engine.setMuted`. Al bajar: primero callar y después la orden al DAC; al subir: orden, esperar que la acepte y recién soltar. Quitarlo al pasar a Software o a una salida de Android.
   c. «Solo el DAC» cuando el DAC no tiene volumen por USB y la barra está bajo el máximo: hoy sonaría a tope. No soltar la música: dejarla en pausa con un aviso claro que ofrezca Automático o confirmar que suene al máximo.
   d. Al pasar de volumen por DAC a Software (o al revés) no se suman ni se pierden atenuaciones, y nunca suena más fuerte por un instante.
2. **Más bits cuando Nimbeat procesa** (pedido y aprobado por el usuario). En Exclusivo y PCM, si el volumen lo lleva Nimbeat (Software, o Automático que cae en Software) o hay ecualizador, crossfeed, balance o ReplayGain activos, el DAC se abre con 24 bits o más si los ofrece a esa frecuencia, aunque la canción sea de 16; el dither va a 24, no a 16. Al 100 % y sin proceso siguen saliendo los 16 bits rellenados con ceros y la ruta dice «Ruta bit-perfect» (D-292). Sin volumen Software ni proceso: igual que hoy. Se decide al abrir: mover la barra o encender el ecualizador no reabre la salida. DAC de solo 16, DoP y DSD nativo: igual que hoy. En ese modo, 16 ↔ 24 a la misma frecuencia se encadena sin pausa. Si es una decisión del motor (`wireFor`, `OutputCaps`), hazla ahí, con pruebas en `host_tests.cpp` y comparación byte a byte.
3. **Retomar donde estaba** (pedido por el usuario). Si se pierde la salida, sonando o en pausa (se quita el DAC, se conecta un DAC mientras suena por Bluetooth, se apagan los audífonos, error de la salida), guardar la canción y la posición que se oía, quedar en pausa ahí (como en la pausa larga, D-29) y guardar la sesión. No saltar al altavoz. Al reconectar no suena solo: Reproducir sigue desde ese punto, con el arranque de D-288. Si hace falta el permiso USB y se niega o tarda, no se pierde el punto. Vale para cualquier fuente y para DSD. Los avisos de Android y del motor llegan en cualquier orden o juntos.
   Si la salida muere pero el mismo dispositivo sigue ahí (Android cambió el códec Bluetooth o reinició el audio, o un error USB pasajero), reabrir en el mismo punto **una vez**, sin subir el volumen; si vuelve a fallar enseguida, quedar en pausa ahí con aviso. Nunca reabrir en otra salida.
4. **La siguiente canción que no abre.** `queueNext` la abre al empezar la actual y, si falla una sola vez, no reintenta: la cola termina en silencio. Reintentar con espera creciente mientras suena la actual (sin saturar la red ni gastar batería, y respetando un 429). Al llegar al final: último intento; si el fallo es solo de esa canción (archivo dañado, no disponible, sin permiso), avisar y pasar a la siguiente que abra, con un tope para no recorrer la cola entera; si no hay red, quedar en pausa en esa canción con aviso. Distinguir «no hay más canciones» de «no se pudo abrir». Igual en `relinkNext` y al cambiar de formato. `withFd` traga la excepción: que el motivo quede en Diagnóstico, sin datos de cuentas, claves ni direcciones con credenciales. Una canción rechazada por los bits del DAC sigue deteniendo la cola (D-292).
5. **Segundo plano.**
   a. Con música de la nube o de un servidor sonando en el teléfono, mantener el Wi-Fi activo (hoy solo con equipos de red) mientras haga falta; soltarlo en pausa larga, al detener y sin red Wi-Fi. No para archivos locales.
   b. `resume()` pide el foco antes de que exista el primer plano: en Android 17, tras más de 10 minutos en pausa, se niega desde la notificación o el Bluetooth. Primero el primer plano, después el foco. Ver https://developer.android.com/about/versions/17/changes/bg-audio.
   c. Si Android niega el primer plano (`onForegroundServiceStartNotAllowedException`) o el servicio se destruye con música sonando, registrarlo, avisar y recuperarlo si se puede; que la app no quede sonando sin servicio.
   d. En Diagnóstico, por qué se detuvo o pausó la música cada vez (salida con etapa y código, foco, cola, orden de quién), y al abrir la app, el motivo del último cierre (`ApplicationExitInfo`, Android 11+), sin datos personales.
6. **Órdenes que se pierden o congelan.**
   a. Detener, y cambiar el modo de volumen, no bloquean la pantalla (hoy el hilo principal puede esperar una lectura de red hasta 20 s): la música calla en el acto y lo lento va en otro hilo, manteniendo el orden de `ops`.
   b. Pausa o Detener mientras se conecta un equipo de red valen.
   c. Tocar otra canción justo cuando termina la actual pone la elegida, no la siguiente.
   d. Cambiar de destino (`selectTarget`) sin dejar la sesión en reposo mientras conecta.
   e. Tras un rechazo del DAC, la pantalla no sigue mostrando la ruta de la canción anterior ni retiene el foco.
7. **Repetir una canción.** Leyendo el código parecía que se repetía solo una vez (`nextQueuedFor != decoderTrack`), pero el usuario lo probó y no le pasó. Escribe la prueba con el motor real o el simulado fiel: tres o más vueltas, con Repetir una y con Repetir la cola de una sola canción. Corrige solo si falla.
8. **Prueba intermitente** `AppScreensTest.quadDacCard`/`btCodecCard`: el ayudante mira una vez y no espera la fila. Arregla la espera; no la saltes.

**No es tuyo:** permisos al iniciar y pantalla de códec Bluetooth (encargo 4C), analizador, dividir `Player.kt` (pero no lo hagas crecer sin necesidad: lo nuevo que pueda vivir aparte y probarse solo, ponlo en su archivo), precisión de saltos en Ogg/Opus/MKA, dither para DLNA. Si ves otra cosa, infórmala.

## Reglas
- Primero la prueba que falla, después la corrección. Un commit por punto en cuanto esté probado, por si el trabajo se corta.
- No rompas D-288 (silencio → volumen → foco → música) ni D-289 a D-299. No debilites, saltes ni desactives pruebas. Si algo falla una vez, busca la causa.
- Textos en español e inglés, cortos y sin jerga, con el estilo de los vecinos.
- Commits en español que terminen con:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
  Ningún otro identificador de modelo en el repositorio. No agregues `.kotlin/` ni archivos sueltos (no uses `git add -A`).
- **Sin push ni GitHub.** No toques otras ramas ni worktrees. No desactives la verificación TLS. Detén solo procesos tuyos. No lances otros agentes. Temporales en `/tmp/claude-0/s/419623225895/scratchpad/pr4b`.
- Decisiones nuevas desde **D-340** (D-300 en adelante es de la rama de Windows): pocas filas y claras. Actualiza el mapa y agrega tus pasos a `docs/fase8/PRUEBAS-robustez.md`, para alguien que no programa: perilla o volumen bajo al empezar y sin prometer datos de un DAC concreto.

## Comprobación final
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b-apk.log :app:assembleRelease :lab:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
Más ThreadSanitizer si cambias el motor, repetir varias veces las pruebas nuevas con carga, y mutaciones de lo crítico. El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). Hay 4 núcleos y 15 GB compartidos con el revisor: lo largo, en segundo plano.

## Informe final
Lo dudoso o no resuelto primero. Por punto: si era real y cómo lo sabes, qué cambió, qué notará el usuario y qué prueba lo cubre. Decisiones que el usuario podría querer cambiar. Qué no pudiste probar. Qué debe adaptar la rama de Windows. Commits y resultados reales. `git status` limpio.

---

# 32. Retomar 4B desde el punto 4 (2026-12-27T04:00 UTC · SendMessage)

Retoma el encargo 4B donde quedó: te cortó el límite de uso, que ya se restableció.

Estado que veo en `/home/user/Nimbeat`: commits 0379da0 (D-341), 2ae5c70, e5f0699 (D-340) y c8dc11d (D-343) sobre ca2bef0, y sin confirmar el punto de la siguiente canción (`NextTry.kt`, `OpenTrouble.kt`, `NextTryTest.kt`, `PlayerNextTest.kt`, `Player.kt`, textos y `library/`). No se perdió nada.
- El contenedor se reinició: ya volví a levantar el espejo de Maven en 127.0.0.1:8899. Tus procesos en segundo plano ya no existen: vuelve a correr lo que estaba a medias, y no des por buenas mutaciones o baterías que no terminaron.
- Comprueba primero que no quedó ninguna mutación aplicada en el código.
- El usuario probó en su S24 la versión 28f4083 (D-299, notificación y segundo plano) y pasó todo: no la empeores.
- Sigue confirmando cada punto en cuanto esté probado.

Lo demás del encargo sigue igual, con el informe final pedido.

---

# 33. Retomar la revisión de 4A (2026-12-27T04:00 UTC · SendMessage)

Retoma la revisión donde quedó: te cortó el límite de uso, que ya se restableció. Lo último que dijiste fue «A difference appeared; let me look at it»: empieza por aclarar esa diferencia.

- El worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a` sigue en ca2bef0 y limpio, y tus ensayos parecen estar en `/tmp/claude-0/s/419623225895/scratchpad/rw4a`.
- El contenedor se reinició: el espejo de Maven ya volvió a 127.0.0.1:8899, pero tus procesos en segundo plano se perdieron. Repite lo que no terminó y no cuentes resultados incompletos.
- El usuario probó en su S24 la versión 28f4083 (notificación) y pasó todo.

El encargo, los límites y el informe final siguen igual.

---

# 34. Corregir volumen del DAC y detener USB (2026-12-27T04:18 UTC · Agent · opus · high)

Corriges lo que encontró una revisión del motor de audio de Nimbeat (reproductor Android bit-perfect a DAC USB; C++ y Kotlin). Después lo revisará otro agente limpio. Responde en español simple.

**Dónde:** worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a`, HEAD separado en ca2bef0. Trabaja y confirma ahí. **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí sobre `Player.kt`, `wireFor` y `library/`; no toques esas partes, para que las ramas se unan sin choques. Lee `CLAUDE.md`, `docs/mapa/motor.md`, `docs/mapa/sonido-y-salidas.md` y en `docs/DECISIONS.md` D-109 a D-116 y D-288, D-293 a D-298. Ensayos del revisor que reproducen los fallos: `/tmp/claude-0/s/419623225895/scratchpad/rw4a` (`fin.cpp`, `vol.cpp`, `piso.cpp`, `desc.cpp`, `build.sh`).

## Bloqueantes
**B1. Un volumen por USB que funcionaba se rechaza y la música se pausa** (`engine/src/main/cpp/output/UsbAudioOutput.cpp:~155-172`).
- DAC que contesta GET_CUR en otra escala (la mitad): rango -24 a 0, paso 1, órdenes -20, -8, -1, -20: `tracks` se activa por una coincidencia cerca del tope y la última orden sale rechazada; en fbbd352 se aceptaba.
- DAC que contesta bien pero cuyo piso real es más alto que el declarado (dice -127, llega a -90): la barra en 0 o en -95 sale rechazada.
- Idea: exigir varias coincidencias con valores distintos y separados antes de creer en GET_CUR, y no contar como fallo un DAC que ya está en lo más bajo que da. La regla debe seguir detectando un DAC que de verdad quedó más fuerte que lo pedido. Prueba muchas respuestas (escala mitad, doble, desplazada, constante, redondeo hacia arriba, saturación en ambos extremos, respuesta atrasada, basura) y órdenes al azar: con un DAC cuyo volumen real obedece, nunca se rechaza; el volumen real nunca queda más fuerte que lo pedido sin que se diga, salvo que el DAC mienta de forma indetectable (describe esos casos).
**B2. Un DAC con dos salidas, cada una con su unidad de volumen, anuncia un volumen que manda solo en una** (`UsbDescriptors.cpp:~188`): los audífonos podrían quedar a tope con la barra casi abajo. Elige la más segura: mandar a todas las unidades de las salidas analógicas que reciben la música, o no ofrecer volumen por hardware. Una salida digital sin volumen no cuenta. UAC1 y UAC2. Un DAC de una sola unidad y el Hi-MAX del usuario (`testHiMax`) quedan igual.

## Menores a corregir también
1. `engine/src/main/java/app/nimbeat/engine/UsbDac.kt:~67`: una interfaz MIDI (subclase 3) con endpoint OUT cuenta como reproducción. Exige AudioStreaming (subclase 2).
2. Detener puede tardar 5 s con un DAC que dejó de contestar órdenes (`UsbAudioOutput.cpp:~875`, el cambio al alt 0). Acótalo (idea: una consulta corta antes de la orden de reposo), sin dejar de poner en reposo a un DAC sano aunque sea lento. D-293 debe decir la verdad sobre lo que queda.
3. La comprobación del volumen (`:~158`) no mira `leaving()` y retiene el candado hasta 4,5 s: que Detener la corte enseguida.
4. Falta una prueba en D-296 (`host_tests.cpp:~5032`): con `reach` devolviendo siempre `true`, un salto fallido termina la canción y la batería no lo nota. Exige que después siga habiendo el audio correcto.
5. La espera fija de 100 ms en la prueba «Detener un DAC que no responde» puede ser el fallo intermitente visto una vez: hazla por condición.
6. `docs/fase8/PRUEBAS-robustez.md`: en el paso de la barra al tope, decir «sin los audífonos puestos»; y no afirmar que la unidad 3 del Hi-MAX es la del micrófono: es lo más probable.

## Reglas
- Primero la prueba que falla. Un commit por bloqueante y otro para los menores. Sin procesamiento, salida byte a byte igual a ca2bef0. Nada nuevo en el hilo de audio que reserve memoria o espere. No debilites ni saltes pruebas.
- Actualiza D-293, D-294, D-296 o D-298 donde cambie lo que dicen, y el mapa (`python3 docs/mapa/lineas.py`, luego `--revisar`).
- Corre: `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`; ThreadSanitizer sobre las pruebas del motor; `/tmp/claude-0/s/419623225895/scratchpad/rev4a-run.sh /opt/nimbeat-logs/fix4a.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2`; y `:app:assembleRelease :lab:assembleRelease` con el mismo guion. El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). 4 núcleos y 15 GB compartidos: lo largo, en segundo plano. Mutaciones de las líneas nuevas.
- Commits en español que terminen con:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
  Ningún otro identificador de modelo en el repositorio. No uses `git add -A`. **Sin push ni GitHub.** No lances otros agentes, no desactives la verificación TLS, detén solo procesos tuyos.

**Informe:** lo dudoso primero; por punto, qué regla quedó y por qué, y la prueba que lo cubre; resultados reales; commits; `git status` limpio.

---

# 35. Revisar corrección del volumen del DAC (2026-12-27T05:38 UTC · Agent · opus · high)

Eres el revisor independiente de una corrección del motor de audio de Nimbeat (reproductor Android bit-perfect a DAC USB; C++ y Kotlin). No la escribiste. Tu veredicto decide si llega a los oídos del usuario. Responde en español simple.

**Dónde:** worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a`, commits `ca2bef0..134ad30` (3). Lo anterior a ca2bef0 ya está revisado. **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí. No corrijas, no hagas commits ni push, no uses GitHub, no lances otros agentes; detén solo procesos tuyos; deja el worktree en 134ad30 y limpio. Ensayos en `/tmp/claude-0/s/419623225895/scratchpad/rev4c`.

**Lee** `CLAUDE.md`, `docs/mapa/motor.md`, `docs/mapa/sonido-y-salidas.md` y en `docs/DECISIONS.md` D-109 a D-116, D-288 y D-293 a D-298; y cómo usa el resultado `Player.kt` y `SoundGate.kt` (una orden de volumen rechazada pausa la música).

**Qué debía lograr**
1. Un DAC cuyo volumen real obedece no recibe nunca un rechazo, aunque conteste GET_CUR en otra escala, atrasado, redondeado, constante o con basura, o tenga un piso real más alto que el declarado.
2. El volumen real nunca queda más fuerte que lo pedido sin que la orden falle, salvo mentiras indetectables, que deben estar descritas en D-294 con honestidad.
3. **La comprobación no puede sonar más fuerte que antes de la orden, ni un instante, en ningún caso en que importe para los oídos.** El código sube un poco el volumen para averiguar si el DAC está en su piso (según sus comentarios, hasta unos 6 dB más un margen). Mide el peor caso real: cuánto sube, desde qué nivel, cuánto dura, con qué DAC, si puede repetirse al arrastrar la barra, y si puede ocurrir en el arranque (D-288) o con la música sonando fuerte. Juzga si es aceptable; si no, propón la alternativa más simple (por ejemplo, dar por buena la orden cuando el DAC ya está por debajo de cierto nivel, o no volver a comprobar).
4. Una orden de volumen no puede tardar tanto que la barra se sienta pegada con un DAC sano; mide cuántas transferencias de control y cuánto tiempo toma una orden normal y un arrastre completo, comparado con ca2bef0.
5. Con varias salidas analógicas, o se gobiernan todas o no se ofrece volumen por hardware, en UAC1 y UAC2. Un DAC de una sola unidad y el Hi-MAX (`testHiMax`) quedan igual.
6. MIDI no cuenta como reproducción; Detener queda acotado con un DAC que no contesta y corta la comprobación del volumen; un DAC sano pero lento queda en reposo. Sin carreras ni memoria liberada en uso.
7. Sin procesamiento, bytes idénticos a ca2bef0. Hilo de audio sin cambios.
8. Las pruebas prueban, no son intermitentes con carga, y ninguna se debilitó. Decisiones, mapa y guía dicen la verdad. **Juzga también si la solución es más complicada de lo necesario**: si un caso muy raro mete riesgo o mucho código, di qué quitarías.

**Cómo:** escribe tu propio simulador de DAC, sin mirar primero los del repositorio ni los de quien lo hizo, con varias personalidades y órdenes al azar, y comprueba 1 a 4 contra el volumen real simulado en cada instante, no solo al final. Muta lo crítico. Hay ensayos anteriores en `/tmp/claude-0/s/419623225895/scratchpad/rw4a` y `/tmp/claude-0/s/419623225895/scratchpad/fix4a` por si sirven para comparar bytes.

**Corre:** `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`; ThreadSanitizer (mira cómo compila `run.sh`); `/tmp/claude-0/s/419623225895/scratchpad/rev4a-run.sh /opt/nimbeat-logs/rev4c.log :app:testDebugUnitTest --tests '*UsbDacTest*' --tests '*PlayerStartTest*' --max-workers=2`; `python3 docs/mapa/lineas.py --revisar`. El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). 4 núcleos y 15 GB compartidos: lo largo, en segundo plano.

**Informe:** veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, entrada → resultado, qué notaría el usuario y si lo ejecutaste; menores aparte; las mediciones de 3 y 4 en una tabla; resultados reales; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales.

---

# 36. Retomar 4B: prueba que falla a veces y cierre (2026-12-27T09:02 UTC · SendMessage)

Retoma el encargo 4B: te volvió a cortar el límite de uso, que ya se restableció. Lo último que dijiste fue «Falla a veces: busco la causa».

- `/home/user/Nimbeat` está en 163f762 y con `git status` limpio: 12 commits tuyos sobre ca2bef0. Si tenías cambios sin confirmar para esa falla, no quedaron en el árbol: compruébalo.
- El contenedor se reinició: el espejo de Maven ya corre en 127.0.0.1:8899; tus procesos en segundo plano se perdieron. Repite lo que no terminó.
- Encuentra la causa de esa falla intermitente (si es de la prueba o de la app), corrígela y sigue con lo que falte: punto 7 (Repetir una canción, con prueba), comprobación final, mutaciones y el informe pedido.
- Cierra cuando esté completo: no agregues alcance.

---

# 37. Retomar revisión del volumen del DAC (2026-12-27T09:02 UTC · SendMessage)

Retoma la revisión donde quedó: te cortó el límite de uso, que ya se restableció.

- El worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a` sigue en 134ad30 y limpio; tus ensayos están en `/tmp/claude-0/s/419623225895/scratchpad/rev4c`.
- El contenedor se reinició: el espejo de Maven ya corre en 127.0.0.1:8899, pero tus procesos en segundo plano se perdieron. Repite lo que no terminó y no cuentes resultados incompletos.

El encargo, los límites y el informe final siguen igual. Lo que más importa es el criterio 3: cuánto sube el volumen al comprobar, desde dónde y por cuánto tiempo.

---

# 38. Quitar la subida de volumen al comprobar (2026-12-27T09:13 UTC · Agent · opus · high)

Corriges lo que encontró una revisión del control de volumen por USB de Nimbeat (reproductor Android; C++ y Kotlin). Después lo comprobará otro agente. Responde en español simple.

**Dónde:** worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a`, HEAD separado en 134ad30. Trabaja y confirma ahí. **No toques `/home/user/Nimbeat`**: otro agente trabaja ahí sobre `Player.kt`, `wireFor` y `library/`; tampoco toques esas partes. Lee `CLAUDE.md` y en `docs/DECISIONS.md` D-109 a D-112, D-288, D-293 y D-294. El simulador del revisor y la variante elegida, ya probada, están en `/tmp/claude-0/s/419623225895/scratchpad/rev4c` (`sim.cpp`, `v1/` = variante A). Úsalos para comparar, no los copies a ciegas.

## Decisión tomada: variante A, «no subir nunca»
`engine/src/main/cpp/output/UsbAudioOutput.cpp:~282-294` sube el volumen para averiguar si el DAC está en su piso. Con un DAC que aplica las órdenes con retraso, o cuya respuesta se congela, la persona baja la barra y el volumen real salta entre +6 y +25 dB por hasta 1,6 s, repetidas veces. Inaceptable.
1. **Quita la subida.** Regla de seguridad: **ninguna orden que baja puede mandar al DAC, ni un instante, un valor mayor que el último que se le mandó; ninguna orden que sube puede mandar un valor mayor que el pedido.** Si por debajo no se mueve, volver a pedir lo pedido, esperar lo que ya se espera, y si nunca se le vio más abajo, aceptar ese punto como su mínimo. Un DAC averiado que ya se vio más abajo y deja de bajar sigue siendo una orden fallada, si se puede saber sin subir.
2. Quita también lo que solo servía para eso (`v.floor` y su aprendizaje en la escala del DAC, `rise`, etc.) y simplifica lo que se pueda sin perder: redondeo hacia arriba, escala falsa, respuesta atrasada, piso real más alto que el declarado. Eso resuelve también el segundo bloqueante: un DAC con rampa suave y piso real alto se rechazaba (−127 declarado, −40 real, 5–30 dB/s, arrastre rápido de −10 a −41…−65).
3. **Pruebas:** comprueban la regla de seguridad en **cada** transferencia y en el volumen real en cada instante, no solo al final, con DAC que responden tarde (170, 250, 400 ms), congelados a mitad de un arrastre, con rampa, y retraso más otra escala. Las pruebas de `host_tests.cpp` (~5046 y ~5086) que toleran 9 dB de más deben exigir 0. Los casos (~380) que esperaban un aviso de un DAC clavado en el punto más bajo que se le ha visto cambian a lo nuevo: queda como antes de la orden, nunca más fuerte. Es un cambio de decisión, no una prueba debilitada: explícalo en el commit.
4. **Una orden no puede durar tanto:** el revisor midió 9,6 s en el peor caso y antes eran 5,1. Pon un tope total corto a la comprobación (propón cuánto; del orden de 2 s) y di qué pasa al agotarse. Un DAC sano sigue con las mismas transferencias que ca2bef0.
5. **Menores:** `setVolumeDb` mira `leaving()` entre unidad y unidad; con mezclador o selector, si la música llega a una salida analógica también por un camino que no pasa por la unidad de volumen, no se ofrece volumen por hardware (el Hi-MAX y un DAC de una sola unidad quedan igual); una prueba para que una salida digital no cuente como analógica con el descriptor roto.
6. **Textos:** D-293 y D-294 dicen solo lo que se cumple, con el costo de la variante A (un DAC clavado en su punto más bajo visto no se avisa) y los casos que no se detectan. Mapa al día (`python3 docs/mapa/lineas.py`, luego `--revisar`).

## Reglas
- Primero la prueba que falla. Commits en español que terminen con:
```
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
  Ningún otro identificador de modelo en el repositorio. No uses `git add -A`. **Sin push ni GitHub.** No lances otros agentes. No desactives la verificación TLS. Detén solo procesos tuyos. Temporales en `/tmp/claude-0/s/419623225895/scratchpad/fix4b`.
- Nada nuevo en el hilo de audio; bytes iguales a 134ad30.
- Corre `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`; ThreadSanitizer; `/tmp/claude-0/s/419623225895/scratchpad/rev4a-run.sh /opt/nimbeat-logs/fix4b.log :app:testDebugUnitTest --tests '*UsbDacTest*' --tests '*PlayerStartTest*' --max-workers=2`; el simulador del revisor completo (sin subidas de más y casi sin rechazos), y mutaciones de lo nuevo. El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). 4 núcleos y 15 GB compartidos: lo largo, en segundo plano. Confirma cada parte en cuanto esté probada, por si el trabajo se corta.

**Informe:** lo dudoso primero; la regla final en pocas líneas; líneas de código antes y después; resultados reales del simulador comparados con la tabla del revisor (1.121 subidas y 226 rechazos en 134ad30; 0 y 2 en su variante A); commits; `git status` limpio.

---

# 39. Revisar 4B: reproductor (2026-12-27T10:23 UTC · Agent · opus · high)

Eres el revisor independiente de un conjunto de correcciones del reproductor de Nimbeat (app Android bit-perfect a DAC USB; Kotlin + C++). No las escribiste y no tienes las explicaciones de quien las hizo, a propósito. Tu veredicto decide si se suben y las prueba el usuario con audífonos. Responde en español simple.

## Dónde
Worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4b`, HEAD 0a19082, commits `ca2bef0..0a19082` (15). Lo anterior a ca2bef0 no es tuyo (el control de volumen por USB en C++ se corrige aparte). **No toques `/home/user/Nimbeat` ni el worktree `rev4a`**: otros agentes trabajan ahí. No corrijas, no hagas commits ni push, no uses GitHub, no lances otros agentes, no desactives la verificación TLS, detén solo procesos tuyos. Ensayos en `/tmp/claude-0/s/419623225895/scratchpad/rv4b`. Deja el worktree en 0a19082 y limpio. Confirma tus hallazgos a medida que avanzas en `/tmp/claude-0/s/419623225895/scratchpad/rv4b/notas.md`: el trabajo puede cortarse por límite de uso.

Lee `CLAUDE.md`, `docs/mapa/README.md`, `reproductor.md`, `sonido-y-salidas.md`; y en `docs/DECISIONS.md` D-16, D-26, D-27, D-29, D-109 a D-119, D-124, D-125, D-138, D-288 a D-299 y D-340 a D-344.

El usuario: S24 con Android 17 (targetSdk 36), DAC USB TTGK Hi-MAX (UAC2, PCM 16/24/32 a 44,1/48/96/192/384 kHz, sin DSD, probablemente sin volumen USB en la reproducción), Sony WH-1000XM4, Exclusivo con volumen Software; también LG G7 y V50. Ya probó y aprobó 28f4083: eso no puede empeorar.

## Criterios de aceptación
1. **Oídos.** Nunca suena más fuerte que la barra ni un instante: al abrir (DSD incluido), al cambiar entre volumen del DAC y Software en los dos sentidos, al reabrir o retomar, al desconectar y reconectar, al cambiar de salida. Barra en 0 = silencio también con volumen por hardware y DSD. «Solo el DAC» sin volumen USB y la barra bajo el máximo no suena a tope sin confirmación.
2. **Más bits al procesar (D-341).** Exclusivo y PCM con volumen de Nimbeat o ecualizador, crossfeed, balance o ReplayGain: DAC a 24 o más si los ofrece, dither a 24. Al 100 % y sin proceso, los 16 bits rellenados con ceros y etiqueta bit-perfect verdadera. Sin nada de eso, DoP y DSD nativo: byte a byte igual a ca2bef0. No se reabre la salida al mover la barra.
3. **Retomar.** Al perder cualquier salida (sonando, en pausa, abriendo, cambiando de canción, en llamada) queda en pausa en la canción y el punto que se oía; no salta a otra salida; al reconectar no suena sola; Reproducir sigue desde ahí; negar o demorar el permiso USB no pierde el punto. Si la misma salida sigue ahí, se reabre una sola vez.
4. **La siguiente que no abre** se reintenta sin saturar; no termina la cola en silencio; salta las malas con tope; sin red queda en pausa; respeta 429. El motivo llega a Diagnóstico sin claves, tokens, cuentas ni direcciones con credenciales.
5. **Segundo plano.** Primer plano antes que el foco; si Android lo niega o el servicio muere, no queda sonando sin servicio; Wi-Fi y wake lock no quedan retenidos; Diagnóstico dice por qué se detuvo; no guarda datos personales. No se daña D-299.
6. **Órdenes.** Detener y cambiar el modo de volumen no bloquean el hilo principal; la última orden manda siempre (pausa, detener, siguiente, tocar otra canción al final, conectar un equipo); sin interbloqueos de `ops` ni `busy` pegado; tras un rechazo no queda la ruta anterior ni el foco.
7. **Repetir** una canción, y la cola de una sola canción, sin límite de vueltas.
8. Las pruebas prueban y no son intermitentes; ninguna existente se debilitó. Decisiones, mapa, textos en los dos idiomas y `docs/fase8/PRUEBAS-robustez.md` dicen la verdad, y la guía es segura para los oídos.

## Cómo
Lee el diff completo; `Player.kt` cambió cerca de 900 líneas: busca condiciones de carrera entre corrutinas, `ops`, avisos de Android y el motor, y caminos de error o cancelación. Escribe un ensayo al azar propio con el motor simulado (órdenes, desconexiones, permisos, foco, fallos de red y de volumen en cualquier orden) que compruebe siempre 1, 3 y 6. Comprueba qué pasa al actualizar la app con ajustes guardados y con «Solo el DAC». Compara bytes con ca2bef0. Muta lo crítico. Mira también Chromecast/DLNA, Android Auto, widget, Quad DAC y `lab`.

Corre (4 núcleos y 15 GB compartidos con otros dos agentes: `--max-workers=2`, lo largo en segundo plano; el espejo de Maven ya corre en 127.0.0.1:8899, no lo detengas):
```
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
/tmp/claude-0/s/419623225895/scratchpad/rev4b-run.sh /opt/nimbeat-logs/rev4b.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
/tmp/claude-0/s/419623225895/scratchpad/rev4b-run.sh /opt/nimbeat-logs/rev4b-apk.log :app:assembleRelease :lab:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py --revisar
```

**Fuera de alcance:** permisos al iniciar y pantalla del códec Bluetooth (otro encargo en marcha), dividir `Player.kt`, precisión de saltos en Ogg/Opus/MKA, dither para DLNA, analizador.

## Informe
Veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, secuencia → resultado, qué notaría el usuario y si lo ejecutaste o solo lo leíste; menores aparte, diciendo cuáles convienen antes de subir; decisiones que el usuario debería conocer; resultados reales; tabla de criterios 1 a 8; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales, no por estilo.

---

# 40. Fase 4C: permisos y Bluetooth (2026-12-27T10:24 UTC · Agent · opus · medium)

Implementas el encargo 4C de Nimbeat (reproductor Android; Kotlin, Jetpack Compose): comprobación de permisos al iniciar y opciones del códec Bluetooth. No termines hasta completarlo. Lo revisará otro agente. Responde en español simple.

## Punto de partida
- `/home/user/Nimbeat`, rama `huemulmeister/vigilant-edison-46ui7i`, HEAD 0a19082. Otros dos agentes trabajan en worktrees aparte; el reproductor (`Player.kt`) está en revisión y puede recibir correcciones: tócalo solo en las funciones de Bluetooth (`refreshLocal`, `btAddress`, `setBtProfile`, `applyBtNow`, `refreshBt`, `applyFixed`, `startBluetooth`) y con cambios chicos.
- Lee `CLAUDE.md`, `docs/mapa/README.md`, `ajustes.md`, `sonido-y-salidas.md` y lo que el mapa indique del asistente; en `docs/DECISIONS.md` D-117, D-121, D-139, D-141, D-151, D-272, D-276, D-299 y D-344. Notas y datos del usuario: `/tmp/claude-0/s/419623225895/scratchpad/pr4b/4c-permisos-bluetooth.md` y la sección de permisos de `cortes.md` en la misma carpeta. Captura suya: `/root/.claude/uploads/eb99292a-b64b-5c7e-aa5e-fe9ec1b635a2/67d84b56-image.jpg`.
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
Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
```
  Ningún otro identificador de modelo en el repositorio. No uses `git add -A`. **Sin push ni GitHub.** No lances otros agentes. No desactives la verificación TLS. Detén solo procesos tuyos. Temporales en `/tmp/claude-0/s/419623225895/scratchpad/pr4c`.

## Comprobación final
```
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4c.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4c-apk.log :app:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
El espejo de Maven ya corre en 127.0.0.1:8899 (no lo detengas). 4 núcleos y 15 GB compartidos: lo largo, en segundo plano. GitHub corre también las capturas de fidelidad (`NIMBEAT_SHOTS`): si cambias una pantalla que capturan, córrelas (mira `docs/mapa/pruebas-y-compilacion.md` y `.github/workflows/android.yml`) y mira las imágenes nuevas en claro, oscuro, español e inglés.

**Informe:** lo dudoso primero; qué cambió y qué verá el usuario; decisiones que podría querer cambiar; pruebas y resultados reales; qué solo se comprueba en el teléfono; commits; `git status` limpio. Incluye la ruta de 2 o 3 capturas de las pantallas nuevas en tu carpeta temporal.

---

# 41. Comprobar regla de volumen sin subidas (2026-12-27T10:28 UTC · Agent · opus · high)

Eres el revisor independiente de una corrección acotada en Nimbeat (reproductor Android; C++): el control de volumen por USB del DAC. No la escribiste. Tu veredicto decide si llega a los oídos del usuario. Responde en español simple.

**Dónde:** worktree `/tmp/claude-0/s/419623225895/scratchpad/rev4a`, commits `134ad30..726fd58` (3). Lee también `ca2bef0..134ad30` como contexto. **No toques `/home/user/Nimbeat` ni `rev4b`**: otros agentes trabajan ahí. No corrijas, no hagas commits ni push, no uses GitHub, no lances otros agentes, detén solo procesos tuyos; deja el worktree en 726fd58 y limpio. Ensayos en `/tmp/claude-0/s/419623225895/scratchpad/rev4d`; anota tus hallazgos ahí en `notas.md` a medida que avanzas, porque el trabajo puede cortarse.

**Historia:** la revisión anterior bloqueó 134ad30 porque, para saber si el DAC estaba en su piso, subía el volumen (+6 a +25 dB hasta 1,6 s) al bajar la barra, y porque rechazaba DAC con rampa y piso real alto. Se decidió «no subir nunca».

**Qué debe cumplir**
1. Seguridad: al bajar o repetir, el volumen real nunca supera el que había antes de la orden, ni un instante; al subir, nunca supera lo pedido. También con órdenes cortadas (Detener, envío que falla, orden nueva encima), al reconectar, con varias unidades, y en el arranque (D-288). Quien lo hizo avisa de un caso: tras una búsqueda cortada, la orden siguiente puede volver al valor pedido, mayor que la última prueba pero no mayor que lo ya mandado por la orden cortada. Juzga si es seguro.
2. Un DAC que obedece no se rechaza (salvo respuesta congelada, documentado), y una orden aceptada no lo deja más fuerte que lo pedido, salvo lo documentado en D-294 con honestidad.
3. Tope de 2 s: qué pasa al agotarse, qué oye la persona, y que no deje el volumen muy bajo ni alto. Bajones de hasta 12 dB: cuándo ocurren con un DAC sano (no debería) y si se notan.
4. Un DAC sano, el Hi-MAX (`testHiMax`) y uno de una sola unidad: mismas transferencias que ca2bef0.
5. Menores: `leaving()` entre unidades; mezclador o selector con camino directo; salida digital con el descriptor roto.
6. Bytes de audio y hilo de audio sin cambios. Pruebas sin debilitar y no intermitentes; D-293, D-294 y el mapa dicen la verdad.

**Cómo:** escribe tu propio generador de DAC y órdenes, y comprueba el volumen real en cada instante; compáralo con el del revisor anterior (`/tmp/claude-0/s/419623225895/scratchpad/rev4c/sim.cpp`) y corre también ese. Hay herramientas del autor en `/tmp/claude-0/s/419623225895/scratchpad/fix4b`. Muta lo crítico. Corre `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`, ThreadSanitizer (mira cómo compila `run.sh`) y `python3 docs/mapa/lineas.py --revisar`. 4 núcleos y 15 GB compartidos con otros dos agentes: lo largo, en segundo plano. No hace falta Gradle.

**Informe corto:** veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, entrada → resultado y si lo ejecutaste; menores aparte, solo los que valgan la pena; resultados reales; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales que afecten a un DAC verosímil, no por casos teóricos de un DAC con varios defectos a la vez ni por estilo.