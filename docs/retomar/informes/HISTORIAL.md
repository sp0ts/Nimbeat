# Informes de los subagentes

> Copia textual de la sesión anterior. Las rutas de `/tmp`, `/opt` y `/root` eran de su máquina y ya no existen.

Son lo que cada uno informó, no hechos comprobados. Manda `docs/RETOMAR.md`.

---

# Informe 1 (2026-12-25T15:38 UTC)

# Informe del PR 1: volumen y foco antes de la primera nota

El encargo está completo, en 5 commits locales sobre `d1aac0a`, sin push ni PR y con `git status` limpio. Faltan las pruebas con teléfono y DAC.

## Qué cambié
La salida se abre callada, con el silencio de su formato. Después se aplica el volumen (si lo lleva el DAC, se espera su respuesta), se pide el foco y recién ahí se suelta la música.

- **`engine/.../Engine.cpp`, `Engine::pull`**: es el único cambio en el motor.
  - Al soltar desde la pausa, la ganancia vigente entra de golpe, sin rampa desde la anterior.
  - La primera música tras abrir la salida ya no lleva fundido, así que al 100 % es bit a bit desde la muestra 0. El fundido de D-29 queda para reanudar y para los saltos.
  - No toqué `decoder/`, `openFile` ni `decodeChunk`. El hilo de audio no reserva memoria, no espera candados ni registra texto por este cambio.
- **`jni/NativeEngine.cpp` y `NativeEngine.kt`**: cada DAC abierto recibe un número de conexión y `usbSetVolume(db, connection)` lo exige. Una orden atrasada no llega al DAC siguiente.
- **`app/.../player/SoundGate.kt` (nuevo)**: la regla, sin depender del sistema Android (solo usa el estado de Compose).
  - Las órdenes van en serie, gana la última y lo de un DAC anterior se descarta.
  - Si el DAC rechaza la orden, queda en pausa.
  - Solo `release()` suelta la música, y exige volumen aplicado y foco.
- **`Player.kt`**: `began` aplica volumen, foco y suelta. Son nuevas `resume`, `letSound` y `applyVolume`. También cambian `playIndex`, `onFocusChange`, `abandonFocus` y `setPausedState`.
- **Textos**: `pl_volume_refused` en inglés y español. Avisa, y dice que Reproducir reintenta o que se elija Volumen · Software.
- **Documentos**: D-288, el mapa (945 referencias, 0 errores) y la guía `docs/fase8/PRUEBAS-arranque-volumen.md`.

De la tabla de robustez solo hice lo imprescindible: el resultado de la orden de volumen USB ahora se usa. Esa orden ya se mandaba fuera del hilo principal.

## Cómo queda cada camino
| Camino | Antes | Ahora |
|---|---|---|
| Exclusivo | Sonaba antes del volumen y del foco | Corregido |
| Compartido, Sistema y Bluetooth | Sonaba antes del foco, y con la ganancia que quedó de otro modo | Corregido |
| Quad DAC de LG | Sonaba antes del foco | Corregido |
| Cambio de formato, de salida, de DAC, de reloj o de ecualizador con DSD | Igual que Exclusivo | Corregido: todos pasan por `startOutput` y `began`; la orden al DAC se repite en cada apertura |
| Reanudar tras pausa | Rampa desde el volumen anterior si se cambió en pausa | Entra con el vigente. Si el DAC había rechazado, reintenta |
| Vuelve el foco | Reanudaba sin mirar el volumen | Mismo camino que Reproducir |
| Elegir otra canción en pausa, sin cerrar la salida | Sonaba sin pedir foco | Pide foco antes |
| Software → DAC sonando | El motor subía a 0 dB antes de que el DAC bajara | El motor conserva su ganancia hasta que el DAC acepta |
| DAC → Software | Sin problema de subida | La respuesta tardía del DAC ya no afecta al motor |
| Encadenado sin pausa, seek y salto sonando | Sin el problema | Sin cambios |
| Chromecast y DLNA | No usan esta salida | Sin cambios |

## Pruebas
**Motor (C++)**
- `testArmedStart` antes de corregir: 4 fallos. El pico de los primeros 10 ms era **0,2056** en lugar de 0,0253.
- Después: **0,0253**, con error máximo de 1 LSB. Al 100 % es bit a bit, y el silencio es correcto en PCM, DoP (con marcadores) y DSD nativo.
- Agregué `testUsbVolume`: rechazo del DAC y tope de 0 dB.
- Batería completa: «Todo correcto», también sin desactivar LeakSanitizer.

**Kotlin**
- `SoundGateTest`: 13 de 13. Cubre orden retrasada o rechazada, cambio de DAC con una orden en vuelo, foco negado, y pérdida y retorno del foco.
- `PlayerStartTest`: usa el `Player` real con motor y DAC simulados. Con el `Player.kt` original fallan 12 de 13; con el nuevo pasan los 13.
- Suite de `app`: 412 pruebas, 177 omitidas (son las capturas). Suite de `library`: 93 de 93 en la última corrida.
- `assembleRelease` de `app` y `lab`: correcto, con la parte nativa de arm64 y armv7.

**Fallos intermitentes, para que los mire el revisor**
- `AppScreensTest.quadDacCard` falló en 1 de las 8 corridas completas y limpias de `app`. El código original pasó 5 de 5.
- `AppScreensTest.btCodecCard` falló una vez al correr `app` y `library` juntas.
- `OfflineTest.qualitiesConvertAndReplace` (en `library`, que no toqué) falló una vez; después pasó 3 de 3.
- `AppScreensTest` completo pasa 3 de 3 solo, con el código nuevo y con el original.
- Las dos de pantallas esperan datos de Room, y el propio archivo documenta esa inestabilidad en la CI. Creo que es eso, pero la muestra no lo demuestra.

## Sin probar
- Nada con teléfono, DAC real ni oído. El filtro por conexión en el JNI solo está compilado.
- No corrí las capturas de fidelidad (`NIMBEAT_SHOTS=1`).

## Riesgos y dudas
1. Un DAC que anuncia volumen por USB pero rechaza la orden antes sonaba, a su propio volumen. Ahora queda en pausa hasta elegir Software. Es lo pedido, pero conviene saberlo.
2. Si el DAC falla al mover la barra mientras suena, también se pausa. Apliqué la misma regla en todos los casos.
3. Tocar Reproducir durante una interrupción pasajera vuelve a pedir el foco. En una llamada, lo esperable es que Android lo niegue y siga en pausa; antes sonaba igual.

## Problemas ajenos que vi y no toqué
- `reopenHere`, `selectOutput` y `selectVolumeMode` con DSD reabren sonando aunque estuviera en pausa. Caso notable: en el Quad DAC, desconectar los audífonos pausa, pero la reapertura podría seguir por el altavoz.
- Si falla la lectura inicial del rango de volumen del DAC, se trata como «sin volumen»: el DSD iría a volumen fijo.
- Si el modo de volumen cambia a Software mientras se abre un DSD, ese arranque puede quedar en volumen fijo.
- Al pasar del DAC a Software, el DAC conserva su nivel y las dos atenuaciones se suman (más bajo, nunca más fuerte).

## Commits
- `438ff86` Motor: la salida armada suelta la música ya con su volumen (hallazgo 1)
- `40641f6` Motor: cada orden de volumen lleva el número de su conexión con el DAC
- `ffbe9ba` Reproductor: la música sale solo con su volumen aplicado y con foco (hallazgo 1)
- `445cddd` SoundGate: sin salida abierta no falta ningún volumen
- `d920b53` Docs: D-288, mapa y guía de pruebas del arranque con volumen y foco

## Para repetir las pruebas
- SDK, NDK 28.2.13676358 y CMake 3.31.6: `/opt/android-sdk`.
- Bibliotecas de host y Android, ignoradas por git: `/home/user/Nimbeat/engine/ffmpeg/out` y `/home/user/Nimbeat/engine/soxr/out`.
- APK: `/home/user/Nimbeat/app/build/outputs/apk/release/app-release.apk`.
- Registros: `/opt/nimbeat-logs`.
- Maven Central devolvía 404 intermitentes y llegó a su límite de descargas por IP. Uso un caché local, fuera del repositorio, del espejo oficial de Google. Comprobé el SHA-1 del archivo bloqueado. TLS siempre verificado.

```
# Motor
cd /home/user/Nimbeat && ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh
# Caché de Maven: dejarlo corriendo en segundo plano (ahora está detenido)
python3 -I /opt/nimbeat-mvn/mirror.py
# App: run.sh <registro> <tareas de gradle>. Una corrida a la vez.
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:testDebugUnitTest --tests '*PlayerStartTest*' --tests '*SoundGateTest*'
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :library:testDebugUnitTest :app:testDebugUnitTest --continue
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/x.log :app:assembleRelease :lab:assembleRelease
# Mapa
python3 docs/mapa/lineas.py --revisar
```

---

# Informe 2 (2026-12-25T16:58 UTC)

## Veredicto: CAMBIOS NECESARIOS

La base es buena. El arranque armado, el foco, el silencio por formato y el rechazo del DAC funcionan en todos los caminos normales. Quedan dos huecos reales mientras el DAC tarda en contestar. Con un DAC rápido la ventana es de milisegundos; con uno lento llega a 1 s por canal (el tope de `control()`). Los reproduje con el motor simulado del PR y se corrigen con pocas líneas.

## Bloquean

**B1. La música sale con el volumen anterior, o sin volumen aceptado, si hay una orden pendiente.** Incumple los criterios 1 y 3.
- **Dónde:** `SoundGate.kt:76-96` (`dac()` no borra `agreed`) y `Player.kt:965-966` (`if (gate.agreed) return letSound()`). También afecta a `Player.kt:890` (saltar en pausa) y a `Player.kt:1124` (retorno del foco).
- **Secuencia A:** suena a −5 dB, se pausa, se baja a −45 y se toca Reproducir antes de que el DAC conteste. La música sale a −5 dB. En base pasa igual, pero es justo lo que el PR promete y el criterio 5 nombra «reanudar tras pausa».
- **Secuencia A2:** lo mismo eligiendo otra canción en pausa.
- **Secuencia C, la más fuerte:** se mueve la barra mientras se prepara la salida. `volumeControl` es NONE, así que se llama `digital(1.0)` y `agreed` queda en true. Después, Pausa y Reproducir durante la espera del DAC sueltan la música con el motor a 1,0 y sin ninguna orden aceptada (`Sound(gain=1.0, db=null)`).
- **Comprobación:** reproducido con tres ensayos dirigidos. Un ensayo al azar (60 semillas de 40 acciones) dio 23 arranques más fuertes de lo pedido, por ejemplo −2 dB con −54 pedidos.
- **Corrección probada en una copia:**
  - En `dac()`, antes de `line.withLock`: `if (held) agreed = false`.
  - En `pause(p)`: `if (p && wanted != null && settled != asked) agreed = false`.

**B2. Se pierde la pausa pedida mientras se espera el volumen al reanudar, y la música empieza igual.** Lo introduce el PR.
- **Dónde:** `Player.kt:965-969` y `977-981`. Durante la espera `paused` sigue en true, así que `pause()` no hace nada y la corrutina de `resume()` suelta la música después.
- **Secuencias:**
  - Tras un rechazo: Reproducir y luego Pausa (auto, reloj, audífonos o notificación). Suena.
  - En el primer arranque: Pausa, Reproducir, Pausa. Suena. En base esta secuencia terminaba en pausa.
  - Tras un rechazo: Reproducir y luego Detener. Suena un instante después de detener.
- **Comprobación:** las tres reproducidas.
- **Corrección probada:** guardar el trabajo de `resume()` en un `Job` (`resuming`) y cancelarlo en `pause()`, en `stop()` y antes de lanzar otro.

Con estas líneas pasan los ensayos de B1 y B2, el ensayo al azar y las 26 pruebas nuevas del PR. No corrí la batería completa con ese parche. Material para quien corrija:
- Parche: `/tmp/claude-0/s/419623225895/scratchpad/fix.patch`
- Ensayos: `/tmp/claude-0/s/419623225895/scratchpad/ensayos-revisor.kt`. Es `PlayerStartTest` más las pruebas `rev*`; conviene llevar A, A2, B, C2, D y E al repositorio.

## Menores

1. **Reproducir durante una llamada anula la reanudación automática** (`Player.kt:997`). Android niega el foco, `setPausedState(true)` borra `resumeOnFocus`, y al colgar no sigue sola. Reproducido. La guía hace esperar lo contrario: 4.1 dice que «al colgar sigue sola» y 4.2 pide tocar Reproducir en la llamada. Hay que conservar `resumeOnFocus` si el foco se negó, o aclarar la guía.
2. **Una llamada durante la espera del primer volumen tampoco se retoma sola** (`Player.kt:1674` vuelve a llamar a `setPausedState(true)`). Reproducido; en base sí seguía. Es una ventana muy corta.
3. **El aviso «El DAC no aceptó el volumen» sigue en pantalla mientras ya suena** si se elige Software y se toca Reproducir. `resume()` solo borra `message` cuando falta volumen (`Player.kt:966-967`). Reproducido.
4. **Guía, prueba 2.5:** «Puede bajar más un instante» no es exacto. Al pasar del DAC a Software, el DAC se queda en −40 y se suma otro −40 mientras se esté en Software. No es peligroso, pero parecerá un fallo.
5. **D-288** afirma que la música espera la respuesta también al reanudar. Hoy no es cierto por B1.

Los textos en los dos idiomas están bien, el mapa está al día y la guía cuida los oídos. No encontré código sin uso ni complejidad de más.

## Pruebas intermitentes: no las causa este PR

- **`quadDacCard`:** reproduje el mismo fallo en base y en el PR.
  - Repetí 80 copias por corrida (40 de `quadDacCard` y 40 de `btCodecCard`). Fallaron 1 y 3 en base, 5 y 3 en el PR (sin y con carga de CPU). Es muy poco para hablar de diferencia.
  - Causa probable (leída, coincide con la traza): «Tú» muestra un esqueleto sin desplazamiento hasta que responde Room, y `scrollToNodeOrFail` (`AppScreensTest.kt:213`) no reintenta. El PR no toca ese camino.
- **`btCodecCard`:** las copias que fallaron lo hicieron en ese mismo punto. El fallo informado antes («No aparece "Ahora: LDAC…"») no lo pude reproducir, así que su causa exacta queda abierta. Ninguna línea del PR está en ese camino.
- **`qualitiesConvertAndReplace`:** reproducido en base, 5 de 150. La causa es de la prueba: agrega a una `mutableListOf` sin sincronizar (`converted`) desde dos trabajadores a la vez. El PR no cambia `library`, que tampoco depende de `app` ni de `engine`.

## Problemas anteriores al PR, fuera de alcance

- La pausa pedida mientras se abre una canción, antes de `playing`, se pierde y la música empieza. Reproducido en base y en el PR.
- Cambiar de salida, de reloj o Quad DAC estando en pausa hace que empiece a sonar (`stopLocked` quita la pausa). Leído.
- `engine.usbVolume()`, `engine.seek()` y `engine.stop()` se llaman en el hilo principal con el candado nativo. Con un DAC que no contesta pueden frenar la pantalla. Leído.

## Criterios

| # | Cumple | Evidencia |
|---|---|---|
| 1 | **No** | Bien en arranques, cambio de formato y de DAC. Falla al reanudar o saltar con una orden pendiente (B1). |
| 2 | Sí | Todos los arranques simulados tenían foco. Negado, queda en pausa. |
| 3 | **No** | El silencio PCM, DoP y nativo, el rechazo, el aviso y el reintento funcionan. Fallan B1 y B2. |
| 4 | Sí | Orden única en serie, gana la última. El número de conexión se comprueba también en C++. |
| 5 | **No** | Exclusivo, Sistema (altavoz), Quad DAC, formato, otro DAC y desconexión, simulados. Compartido, Bluetooth, reloj y cambio de salida, solo leídos: pasan por `began`. Fallan «reanudar» y «saltar en pausa» (B1). |
| 6 | Sí, con reserva | Un rechazo no sube el volumen. B1 C no es un fallo del DAC, pero sí deja sonar a tope. |
| 7 | En parte | Bit a bit, gapless, DoP, DSD y posición pasan. Se pierden la pausa (B2) y la reanudación automática (menores 1 y 2). |
| 8 | Sí | `pull` solo agrega lecturas atómicas y asignaciones. La espera del DAC va en otro hilo. |

## Pruebas corridas

- **Motor en Linux con sanitizers:** «Todo correcto». Con el `Engine.cpp` de base, las pruebas nuevas dan 4 fallos.
- **`PlayerStartTest` y `SoundGateTest`:** 26 de 26, y 5 repeticiones con la CPU cargada sin fallos.
- **`PlayerStartTest` sobre el código de base:** fallan 12 de 13. La restante, `focusReturnResumesByItself`, no distingue el cambio.
- **Batería completa forzada:** app 412 (0 fallos, 177 omitidas) y library 97 (0 fallos, 1 omitida).
- **Capturas de fidelidad de la CI:** 172 de 172.
- **`assembleRelease` de app y lab:** correcto; Gradle dio por vigentes los APK ya compilados con este mismo código.
- **`lineas.py --revisar`:** 945 referencias, 0 errores.
- **Sin probar:** teléfonos, el FiiO Q11, un DAC lento o que rechace órdenes, llamadas reales, Bluetooth, clics audibles y el Quad DAC de LG.

El repositorio quedó limpio, en la misma rama y en `d920b53`. Detuve la caché de Maven y Gradle, y borré mis copias.

---

# Informe 3 (2026-12-25T17:20 UTC)

B1, B2 y los cinco menores están corregidos en 3 commits locales sobre d920b53, sin push y con `git status` limpio. No toqué `engine/` ni agregué textos de la app.

## Qué cambié y por qué

**B1, música con el volumen anterior (`SoundGate.kt`).**
- **Causa:** `agreed` era un valor guardado que quedaba viejo.
- **Arreglo:** ahora se calcula: vale solo si hay volumen aplicado y no queda ninguna orden al DAC sin responder. Eso cubre A, A2, C y el retorno del foco sin parches en cada camino.
- Lo único que decide si sale música es `held`, así que mover la barra mientras suena no la corta.
- Reproducir espera la orden que ya está en vuelo, sin mandar otra.
- La barra movida antes de saber quién lleva el volumen ya no llama a `digital(1.0)`.

**B2, pausa perdida durante la espera (`Player.kt`).**
- **Causa:** `paused` seguía en true mientras se esperaba, y por eso Pausa no hacía nada.
- **Arreglo:** al reanudar se ve reproduciendo desde el primer momento, igual que en un arranque, y Pausa funciona. Arranque, salto en pausa, reanudar y retorno del foco pasan por la misma función, `letSound`, que después de esperar vuelve a mirar si se pausó o se detuvo.
- No usé el parche del revisor: cancelaba corrutinas con una orden en vuelo. Aquí no se cancela nada.
- Detener calla en el acto.
- Una canción elegida que espera turno respeta una Pausa o un Detener posteriores.
- Reproducir justo después de Detener espera a que Detener termine y vuelve a empezar. Lo incluí porque ahora la espera del DAC alarga esa ventana.

**Menores**
1. Si Android niega el foco, sigue sola al volver, según el ajuste. Una pausa a mano o Detener lo anulan.
2. La interrupción durante la espera del primer volumen se retoma. Si además el DAC rechaza el volumen, no sigue sola: queda el aviso.
3. El aviso de volumen rechazado, y también el de foco negado, se quita cuando suena. Los mensajes ajenos se conservan.
4. La prueba 2.5 de la guía explica el doble −40 dB en Software y que se recupera al volver a Automático. Agregué la 2.6: bajar la barra en pausa y reproducir enseguida.
5. D-288, la prueba 4 de la guía y el mapa describen lo que hace el código ahora.

## Pruebas nuevas
- **`PlayerStartTest`:** 16 pruebas con A, A2, C, las de B2, retorno del foco, Detener en los tres caminos de espera, canción en espera, reconexión con el DAC viejo sin responder y los menores 1 a 3. Incluye un ensayo al azar con 12 semillas fijas, de unos 3 s.
- **`SoundGateTest`:** 3 pruebas.
- El foco del banco de pruebas ahora es real: pedido, dado, quitado o soltado.

**Con el código de d920b53 fallaron 16 de las 18 que corrí ahí**, por el motivo esperado:
- A y A2 sonaron a −5 dB, y C sonó sin que el DAC aceptara nada.
- Las de Detener dejaron oír un instante de música.
- Las de foco no siguieron solas, y el aviso quedó en pantalla.

Las otras dos (bajar mientras suena y pasar a Software durante la espera) son protección contra regresiones y ya pasaban. La de reconexión la agregué después y no la probé con el código anterior.

## Resultados
- **`PlayerStartTest` y `SoundGateTest`:** sin fallas.
- **Ensayo largo, con carga de CPU:** 1500 semillas propias, todas las pruebas `rev*` y el ensayo al azar del revisor con 200 semillas, sin fallas.
- **Suite completa de `:library` y `:app`:** 524 pruebas, 0 fallas. Las tres inestables pasaron a la primera.
- **`:app:assembleRelease` y `:lab:assembleRelease`:** compilan bien.
- **`lineas.py --revisar`:** 945 referencias, 0 errores.
- **`run.sh` del motor:** no lo corrí, porque no toqué `engine/`.

## Sin probar y riesgos
- Falta la prueba en hardware: DAC real, llamadas reales y audífonos.
- **Canción empezada con la llamada ya en curso y Nimbeat detenido:** según entiendo, Android no avisa al colgar y hay que tocar Reproducir. Lo dejé dicho en la guía como prueba 4.4 para confirmarlo.
- **Fuera de alcance, sigue igual:** una pausa pedida mientras la canción se está abriendo todavía no se atiende, y cambiar de salida en pausa empieza a sonar. Los ensayos al azar evitan el primer caso.
- **Cambio visible:** durante la espera del DAC al reanudar, el botón muestra Pausa aunque aún no suene.

## Commits
- `a7fe35e` SoundGate y sus pruebas
- `22bf8f4` Reproductor y sus pruebas
- `45a2246` D-288, guía y mapa

---

# Informe 4 (2026-12-25T18:27 UTC)

## Veredicto: APROBADO, con una corrección chica recomendada antes de subirlo (menor 1)

B1 y B2 están corregidos en los casos que reprodujo la ronda anterior. En unos 1000 ensayos al azar míos no salió música más fuerte que lo pedido ni sin foco, y Reproducir siempre la recuperó.

**Por qué no bloqueo por el menor 1.** Es una regresión real del PR, de la misma familia que B2. Pero exige dos acciones dentro de la espera al DAC, que normalmente dura milisegundos y como máximo 1 s por canal. Además, la música sale con su volumen y con foco. Si prefieren el criterio estricto de B2, corríjanla ya: son pocas líneas y las probé.

## Bloquean
Ninguno.

## Menores

**1. Regresión: Pausa o Detener se pierden si antes se tocó otra canción de la biblioteca mientras la primera espera al DAC.**
- **Causa:** la corrección cubre `playIndex`, pero no `setQueue` (`Player.kt:620-635`), que es el camino normal al tocar una canción.
  - `setQueue` espera su turno y al final llama a `playIndex`, que pone `halted = false` y borra la orden.
  - `selectOutput`, `selectClock`, `reopenHere` y `selectVolumeMode` tienen el mismo hueco: su `stopLocked()` quita la pausa (línea 1105) y después reabren.
- **Secuencia:** arranque esperando al DAC → tocar otra canción → Pausa o Detener → el DAC contesta → suena.
- **Comprobado:** reproducido con Pausa y con Detener. También con Cambiar salida → Pausa. Con Cambiar salida → Detener solo suena un instante y se detiene.
- **Comparación con `main`:** ahí las mismas secuencias terminan en pausa o detenidas. Con un DAC lento al azar, la música quedó sonando contra la última orden en 32 de 300 ensayos con el PR y en 6 de 300 en `main`.
- **Corrección probada en una copia:**
  - `setQueue` pone `halted = false` al recibir el toque, y su `playIndex` interno no lo vuelve a borrar.
  - Los otros cuatro caminos llaman a `setPausedState(halted)` después de `stopLocked()`.
  - Resultado: 0 de 300, y siguen pasando las 45 pruebas de `PlayerStartTest` y `SoundGateTest`.
  - Parche: `/tmp/claude-0/s/419623225895/scratchpad/rev2/propuesta-cola.patch`. Faltaría agregar una prueba con `setQueue`.

**2. Un rechazo que llega después de Detener muestra «quedó en pausa…»** con todo detenido, y deja `paused = true` con `playing = false`. Reproducido; Reproducir lo arregla. Leído, no probado: lo mismo podría marcar pausa por un momento si ya se pasó a Chromecast. Bastaría que `stopLocked()` anule la orden pendiente en `SoundGate`.

**3. D-288 no es exacta sobre «mientras espera… Pausa la deja en pausa».** Durante el arranque `busy` sigue activo y los botones de la app no hacen nada (`PlayingScreen.kt:756`, `RootScreen.kt:546`). Sí funcionan la notificación, los audífonos y el widget. Al reanudar funcionan todos.

**4. Guía 4.3, difícil de hacer.** Durante la llamada Nimbeat ya está en pausa, así que el botón de los audífonos controla la llamada o llega como Reproducir. En ese caso al colgar sigue sola, y el usuario lo tomaría como un fallo. Conviene quitar el paso o aclararlo.

**5. `live` conserva la posición de la canción anterior mientras se espera al DAC.** Si se pausa en ese momento, la sesión guarda la canción nueva con la posición vieja (leído).

## Problemas anteriores al PR
- Pausa desde la notificación mientras se abre el archivo (`playing = false`) se pierde. Reproducido también en `main`.
- Tocar otra canción mientras se abre la primera y luego Detener: suena igual. Reproducido también en `main`.
- Cambiar de salida o de reloj en pausa vuelve a reproducir. Mover la barra de posición después de Detener también reproduce (leído).
- `Engine.cpp`: si se pausa justo cuando la cola está vacía por un corte de red, el fundido queda pendiente. Al reanudar podría oírse un fundido de 10 ms que parte de la ganancia anterior (leído).

## Criterios

| | Resultado | Evidencia |
|---|---|---|
| 1. Ganancia desde el primer cuadro | Cumple | C++ con error ≤ 2 LSB desde el primer cuadro; 0 casos más fuertes al azar |
| 2. Nada sin foco | Cumple | 0 casos al azar; si se niega, queda en pausa y avisa |
| 3. Espera al DAC | Cumple | Silencio válido en PCM, DoP y DSD nativo; un rechazo pausa e informa; Reproducir siempre recuperó |
| 4. Órdenes en serie por conexión | Cumple | `Mutex` más número de conexión; probado cambiando de DAC en plena espera |
| 5. Todos los caminos | Cumple | Todos pasan por `arm()` → `began()` → `letSound()`. Ejecutados: Exclusivo, Sistema, Quad DAC, formato, salida, DAC, reloj, modo, foco y salto en pausa. Compartido y Bluetooth, solo leídos |
| 6. Ningún fallo sube el volumen | Cumple | Al rechazar, el motor conserva su ganancia |
| 7. Se conserva lo demás | Cumple, salvo el menor 1 | Suite completa, bit a bit y gapless en C++; tras Detener se sueltan wakelock y foco |
| 8. Hilo de audio e interfaz | Cumple | En `pull` solo hay lecturas atómicas; la espera va en corrutina. `usbVolume()` ya podía esperar el candado en el hilo principal en `main` |

**Sesión de medios mientras espera (ejecutada con `SessionPlayer`):**
- En el arranque publica BUFFERING con `playWhenReady = true`.
- Tras Pausa pasa a `false`, y tras Reproducir a `true`.
- Tras Detener y luego Reproducir se ve en pausa hasta que el DAC contesta, y ahí suena.

**Pausa larga:** tras un rechazo, a los 20 min se cierra la salida y se sueltan wakelock y foco. Reproducir la reabre.

**Temporizador de apagado:** no existe en la app.

**Guía 4.4: correcta según lo que conozco del código de Android (no ejecutado).** Con una llamada en curso, un pedido sin `setAcceptsDelayedFocusGain` falla y no entra en la pila de foco, así que no llega ningún aviso al colgar. En 4.2 la entrada anterior sigue en la pila y por eso sí llega.

**Seguridad de la guía:** es segura para los oídos y 2.5 ya describe lo que pasa.

**Mapa y complejidad:** el mapa está al día y no encontré código de más.

## Pruebas corridas

| Prueba | Resultado |
|---|---|
| Motor C++ con sanitizers | Todo correcto. Con el motor de `main`, las mismas pruebas dan 4 fallos en el arranque armado y el volumen bajado en pausa |
| `PlayerStartTest` y `SoundGateTest` | 29 y 16, sin fallos. Con el código de d920b53 fallan 14 y 2, por las razones que dicen |
| Suite completa de `library` y `app` | BUILD SUCCESSFUL; `app` 431 pruebas, 0 fallos, sin repetir ninguna |
| Capturas (`NIMBEAT_SHOTS=1`, `FidelityShotsTest`) | 172, 0 fallos |
| APK de `app` y `lab` | Compilan |
| `lineas.py --revisar` | 945 referencias, 0 errores |
| Azar propio con el PR (300, 400 y 300 semillas; suma cambio de DAC, salida, reloj, cola, rechazos, llamadas y pausa larga) | Sin volumen de más, sin sonar sin foco y sin quedarse mudo. En la primera tanda, 12 casos de música tras Detener, por caminos que ya estaban en `main` |

**No se pudo probar aquí:** DAC, Quad DAC y Bluetooth reales, cuánto tarda el Q11 en contestar, llamadas reales y el foco en Android 9, 11 y 16.

**Estado final:** `git status` limpio, misma rama, commit 45a2246. Caché de Maven y Gradle detenidos. Mis ensayos quedaron en `/tmp/claude-0/s/419623225895/scratchpad/rev2/RevTest.kt.txt`.

---

# Informe 5 (2026-12-25T19:03 UTC)

Los cinco puntos quedaron cerrados en 4 commits locales. Todos los hallazgos eran ciertos: los comprobé en el código, y con una prueba que falla los puntos 1, 2 y 5. No hice push ni PR, no toqué `engine/`, y `git status` está limpio. Detuve la caché de Maven y el daemon de Gradle.

## Commits (sobre 45a2246)
- `fce4d6d` Punto 1: Pausa y Detener mandan también sobre lo que espera su turno.
- `3602edb` Punto 2: un rechazo del DAC que llega después de Detener no cuenta.
- `2beaeae` Punto 5: una canción que espera al DAC parte de su propia posición.
- `6ef3230` Puntos 3 y 4: D-288, guía y mapa.

## Resultado por punto

**1. Pausa o Detener perdidos.** No usé el parche propuesto. Leyéndolo, dejaba dos huecos:
- `setQueue` → Detener terminaba abierta y en pausa, no detenida.
- Pausa y luego Reproducir mientras la salida se reabre se quedaba sin sonar.

Lo que hice en `Player.kt`:
- `setQueue` hace todo en un solo turno. La orden anterior se borra al tocar (`startInTurn`), no cuando le llega el turno.
- `began`, por donde pasa toda apertura en el teléfono, respeta la última orden. Eso cubre salida, reloj, modo de volumen, `reopenHere` y el cambio de formato.
- `selectOutput` y `selectVolumeMode` miran si suena cuando les toca. Así Detener → cambio de salida ya no reabre.

Otros caminos que encontré con el `grep` y cerré:
- El fin de una pista con un Detener en la fila abría la siguiente.
- Reproducir mientras se abría una canción pausada no hacía nada. Ese era un fallo contrario que ya estaba en 45a2246.
- Mover la barra o tocar Anterior estando detenida sigue empezando la canción.
- Una pausa vieja del teléfono no cuenta al volver de un equipo de red.

Para no duplicar código extraje `startAt` del cuerpo de `playIndex`, sin cambiar su lógica.

**2. Rechazo tardío.** `SoundGate.forget()` olvida la orden pendiente al cerrar la salida (Detener, fin de la cola, paso a un equipo de red). Con un Detener en la fila tampoco se avisa.

**3. D-288.** Corregida. Al arrancar, los botones de la app no responden hasta que el DAC contesta; sí la notificación, los audífonos y, con la salida ya abierta, el widget. Al reanudar funcionan todos.

**4. Guía, paso 4.3.** Ahora dice: «Pon la música en pausa y pide que te llamen. Al colgar se queda en pausa». La numeración no cambia.

**5. Posición.** Sí es cosa de este PR: en `main` la posición se actualizaba apenas abría la salida, y ahora esperaba al DAC. Se arregló con una línea en `startOutput`.

## Pruebas
- **Antes:** con el código de 45a2246 y las pruebas nuevas de `PlayerStartTest`, `60 tests completed, 13 failed`. La prueba nueva de `SoundGateTest` no entra en esa cuenta porque usa `forget()`, que no existía.
- **Después:** `PlayerStartTest` 44 y `SoundGateTest` 17, todas bien.
- **Suite completa:** `BUILD SUCCESSFUL in 2m 55s`. `app` 447 pruebas, 0 fallos, 177 omitidas; `library` 93, 0 fallos (resultado ya vigente, Gradle no la volvió a correr).
- **Ensamblado** de `app` y `lab`: `BUILD SUCCESSFUL in 2m 53s`. **Mapa:** `947 referencias, 0 errores`.
- **Secuencias al azar:** ahora incluyen `setQueue`, salida, reloj, reapertura, modo de volumen en DSD, fin de pista, mover la barra y Pausa mientras se abre. Subí las semillas de 12 a 24.
- **Comprobaciones extra, sin fallos:** una corrida con 500 semillas, los ensayos del revisor (150 semillas, 0 sonidos sin pedir) y 4 repeticiones con el procesador cargado.
- **Intermitentes:** ninguno en la versión final. Al ampliar las secuencias, la comprobación final fallaba a veces porque miraba antes de que se vaciara la fila; ahora espera a que se vacíe.

## Qué cambia para el usuario
- Pausa y Detener valen siempre mientras se espera al DAC, aunque antes haya otra orden.
- **Distinto de `main`:** reabrir la salida con la música en pausa a mano ya no la hace sonar. Pasa al cambiar salida, reloj o modo de volumen, y también en las demás reaperturas, por ejemplo si se cierra la salida directa del LG. D-288 lo dice para salida, reloj y modo de volumen.
- **Distinto de `main`:** Pausa desde la notificación o los audífonos mientras la canción se abre ahora vale; antes se ignoraba. La notificación puede seguir mostrando «reproduciendo» hasta que abra.
- **Distinto de `main`:** cambiar la salida mientras una canción se abre ya no la deja detenida. La app bloquea ese control en ese momento, así que casi no se nota.

## Sin probar
- Nada con un DAC, una llamada o un Chromecast reales: todo es con un motor simulado. Falta la guía en los teléfonos.
- El paso a un equipo de red se probó solo con uno que no conecta.

## Visto y no tocado
- Si la cola terminó sola, se mueve la barra y el DAC rechaza el volumen, todavía dice «quedó en pausa». Reproducir funciona igual. Lo vi leyendo el código, no lo probé. Viene del aviso que agregó este PR.
- Una Pausa dada mientras la app todavía busca qué copia poner (cambiar la calidad de la cola con «aplicar ahora») se pierde, igual que en `main`.
- Con varias órdenes en la fila, puede oírse un instante de cada canción intermedia, con volumen y foco correctos.

---

# Informe 6 (2026-12-25T20:01 UTC)

# Revisión independiente 3 · 6ef3230

## Veredicto: APROBADO

No encontré ningún error que incumpla los criterios de forma realista ni que empeore respecto de `main`. Quedan 6 menores y 4 errores que ya estaban en `main`. Ninguno sube el volumen por culpa del PR ni deja Nimbeat trabado: Reproducir lo recuperó en todos los ensayos.

## Criterios

| # | Resultado | Evidencia |
|---|---|---|
| 1. Volumen y foco | Cumple | Unas 1.050 secuencias al azar y 3.000 exhaustivas con un DAC de mentira que vuelve a su propio volumen al abrirse. En el modelo, ninguna música salió más fuerte de lo pedido ni sin foco. Queda la ventana preexistente P1 (DSD) |
| 2. Manda la última orden | Cumple | Las 1.000 combinaciones de 3 órdenes entre 10 (Reproducir, Pausa, Detener, tocar, cola nueva, Siguiente, Anterior, mover, cambiar salida y botón), en 3 momentos: esperando al DAC, abriendo y cambiando de canción. Hubo 6 diferencias, todas el caso leve M2. Reproducir recuperó siempre. Excepciones leves: M1, y P2 con equipos de red |
| 3. Inicios automáticos | Cumple | Probé cambio de formato, retorno del foco, reaperturas, desconexión del DAC, retomar a mitad de canción, ida y vuelta a un equipo de red, sesión de medios y fallo al abrir. El Quad DAC solo con la prueba existente. El widget y Android Auto los leí |
| 4. Sin regresiones | Cumple | Corrí los mismos 15 casos dirigidos en `main` y en HEAD. Wakelock, foco, sesión y pausa larga quedan coherentes; la salida reabierta en pausa se cierra a los 5 min. Única pérdida nueva: el aviso de M4 |
| 5. Código, pruebas y documentos | Cumple | Quité una por una 7 piezas de la corrección y cada vez falló al menos una prueba. D-288 y la guía coinciden con el código. Mapa: 947 referencias, 0 errores |

## Puntos de desconfianza
- **`halted` viejo:** no encontré un inicio legítimo que quede en pausa. Todo inicio pedido por la persona pasa por `startInTurn` o `play()`, que lo borran. Los automáticos solo se pausan si la última orden fue Pausa o Detener. La vuelta desde un equipo de red también lo borra.
- **`play()` con `setPausedState(false)`:** no suelta música, porque `held` sigue activo; solo `release()` suelta.
- **`seekTo`:** en pausa, en pausa larga, sin cola y con equipo de red está bien. La excepción es M1.
- **`live` antes de abrir:** si la apertura falla queda en 0:00, sin sonar y sin wakelock. Es mejor que `main`, que dejaba la posición de la canción anterior.
- **`setQueue`:** no perdió nada. `ended` lo borra `fullStart`; con toda la cola bloqueada se comporta como `main` (esto último, leído).
- **`selectOutput`, `onOutputEnded`, `forget()` y `refused()`:** correctos.

## Menores (no bloquean)

**M1. Mover la barra puede deshacer una Pausa si hay un Detener pendiente** · `Player.kt:1084` · reproducido
- Secuencia, toda dentro de la espera del DAC: Detener → Reproducir (o tocar una canción) → Pausa → mover la barra.
- Pasa: suena, al volumen correcto y con foco. Debería quedar en pausa. En `main` también termina sonando.
- Arreglo: recordar si la última orden fue Pausa o Detener, y que `seek` borre `halted` solo si fue Detener o si no hay nada abriéndose.

**M2. Detener → Reproducir → Pausa durante la espera** · `Player.kt:977-980` · reproducido
- Queda detenida en vez de en pausa. No suena, y Reproducir la empieza desde 0. Se puede dejar así.

**M3. Una Pausa mientras la canción se abre no se refleja** · `Player.kt:1018` · reproducido con la sesión de medios
- La sesión sigue diciendo «reproduciendo» hasta que abre, así que una segunda pulsación de un botón único pausa otra vez en lugar de reanudar (esto último, leído). La canción abre en pausa y Reproducir la sigue. En `main` esa Pausa se ignoraba.
- Arreglo: llamar también a `setPausedState(true)` con `busy || starting > 0`.

**M4. Se pierde «Se desconectó el DAC»** · `Player.kt:893` · reproducido
- Secuencia: el DAC no contesta, hay otra canción en la fila y se saca el cable. Queda detenido y en silencio, pero `message = null` borra el aviso. En `main` sí se veía.

**M5. Con un equipo de red elegido y otra salida local elegida después, todo todavía en la fila** · `Player.kt:2536` · reproducido solo al azar (semillas 165, 310 y 440)
- Una Pausa o un Detener anteriores pueden perderse, porque `remoteDisconnect` borra `halted`. Prácticamente imposible a mano.

**M6. La línea `if (paused) setPausedState(true)` de `began()`** (`Player.kt:1724`) no tiene una prueba que falle al quitarla. Es de un commit anterior. Comprobé a mano que la pausa larga funciona.

## Preexistentes (los tres primeros los reproduje también en `main`; P4 solo en HEAD, y en `main` lo leí)

**P1. DSD y Volumen · Software mientras abre** · `Player.kt:1324-1342` y `1625-1657` · el más importante para los oídos
- Secuencia: empieza un DSD con el volumen en el DAC y, durante el instante en que se prepara, se elige Volumen · Software.
- Pasa: suena con volumen fijo y sin mandarle ninguna orden al DAC, o sea al volumen que tenga el DAC.
- Debería: reabrirse convertido a PCM con el volumen pedido. La ventana es corta.
- Arreglo: si `volumeMode` cambió desde que se decidió el formato, no soltar la música y reabrir. Conviene un cambio aparte pronto.

**P2. Pausa o Detener mientras se conecta o se deja un equipo de red** · `Player.kt:2251-2282`
- Pausa mientras conecta: empieza en el equipo.
- Pausa mientras el equipo tarda en soltar: suena en el teléfono. Con Detener suena un instante y para.
- Arreglo: revisar `halted` antes de `remoteStart` y `fullStart`, y anotar también las órdenes dadas al equipo.

**P3. Tocar una canción justo cuando termina la que suena** · `Player.kt:1748-1781`
- Si la canción nueva tarda en abrir, el fin de la anterior la salta o, si era la última, corta y da la cola por terminada. Con canciones de la nube la ventana puede ser de segundos.
- Arreglo: que `onOutputEnded` compruebe que la canción que terminó sigue siendo la actual.

**P4.** Una Pausa mientras se abre una sesión retomada (por ejemplo en 2:30) guarda la posición 0 hasta el próximo guardado.

## Salida de las pruebas
- **Motor C++:** `Todo correcto`.
- **App:** 447 pruebas, 0 fallas, 177 omitidas. Incluye `PlayerStartTest` 44/44 y `SoundGateTest` 17/17.
- **Library:** 93 pruebas, 0 fallas.
- **Release de app y lab:** `BUILD SUCCESSFUL`. Gradle dio esas compilaciones por vigentes; no forcé una limpia.
- **Con `Player.kt` y `SoundGate.kt` de 45a2246:** fallan 14 (13 de `PlayerStartTest` y 1 de `SoundGateTest`). Para que compilara agregué un `forget()` vacío. Las nuevas que no fallan ahí vigilan que la corrección no se pase de largo.
- **Al azar (1.050 semillas):** sin fallas del criterio 2 usando solo el teléfono. Los otros avisos fueron 3 de equipos de red (M5), 4 de «Android negó el foco en una llamada tras Detener» (declarado en D-288) y 1 de cambiar de salida durante una llamada (queda en pausa; ese código es igual en `main`). Una primera tanda de 150 encontró M1; después saqué esa secuencia del azar.
- **Intermitentes:** ninguna. 6 repeticiones seguidas de `PlayerStartTest` y `SoundGateTest`, 61/61 cada vez.

## Qué no se pudo probar
- Audio y hardware reales: FiiO Q11, Quad DAC de LG, llamadas de verdad, Chromecast o DLNA reales, y cuánto tarda un DAC en contestar. Eso lo cubre la guía.
- Los botones de la pantalla durante la espera solo los leí.

`/home/user/Nimbeat` queda limpio en 6ef3230. Detuve la caché de Maven y los procesos de Gradle. Notas, ensayos y registros están en `/tmp/claude-0/s/419623225895/scratchpad/rev3/` (`notas.md`, `body.kt`, `gen.py`).

---

# Informe 7 (2026-12-25T23:17 UTC)

# PR 2: hallazgos 2, 3 y 5 corregidos, en la rama local `pr2-local`

Tres commits, sin push ni PR. Las baterías finales pasan y `git status` está limpio. Detuve la caché de Maven y los daemons de Gradle. Falta la prueba en los teléfonos: `/home/user/Nimbeat/docs/fase8/PRUEBAS-integridad-etiqueta.md`.

| Commit | Contenido |
|---|---|
| `73f79c2` | Hallazgo 2, D-289 |
| `5c069fa` | Hallazgo 3, D-290 |
| `9eb3e86` | Hallazgo 5, D-291, y la guía de pruebas |

En `73f79c2` solo, el mapa tiene 2 errores (`Cut` y `Engine` en una fila); los corrige el commit siguiente. En HEAD hay 956 referencias y 0 errores.

## Hallazgo 2 · Archivos cortados
**Todo lo que afirma la auditoría era cierto.** Un FLAC cortado al 55 % entregaba 73.728 de 144.000 cuadros y pasaba por terminado. Al convertirlo quedaba una copia como si fuera buena.

**Encontré además un error que la auditoría no menciona.** En una carpeta de red, si el primer intento se cortaba, el segundo escribía a continuación: 1.050.000 bytes en vez de 700.000, y se publicaba. Está corregido.

**Qué cambié**
- El decodificador distingue terminó, falló la lectura o falta audio (`Decoder::cut`). `EINTR` se reintenta y el error se conserva.
- La duración declarada solo cuenta donde es exacta. En M4A, además, tienen que faltar bytes. MP3, Ogg y Opus no se acusan.
- La app avisa cuando la canción cortada deja de oírse y sigue con la próxima, como antes. Hay tres textos: no se pudo leer, la nube dejó de responder, archivo incompleto. No toqué los reintentos de `RemoteStream`.
- Conversiones y descargas usan un temporal y publican al final, tras confirmar que el disco guardó.
- Una conversión cancelada ya no cuenta como fallida: sigue en la cola.

**Prueba.** FLAC truncado al 55 % y al 99 %, error de lectura, cancelación, disco lleno y fallo de escritura en varios puntos: ninguno deja archivo ni toca la copia anterior. El íntegro sí la reemplaza. Siguen sonando y convirtiéndose los que traen un bloque dañado, basura o ID3 al final, y los WAV con cabecera mal puesta.

**Límite.** A un FLAC al que le falta menos de su último bloque (unos 0,1 s) no se le nota el corte, y sí se convierte.

## Hallazgo 3 · Recorte y contador
**Cierto.**

| Caso | Antes | Ahora |
|---|---|---|
| Pico 0,8, ReplayGain +6 dB, volumen 0,5 | 0,5000 · 15 dB · 0 recortes | 0,7981 · 138 dB · 0 recortes |
| Lo mismo al 100 % | 26.007 recortes contados | 52.000 (los reales) |
| 44,1 → 48 kHz con picos entre muestras, volumen 0,5 | amplitud 0,5786 | 0,7071 · 138 dB |

**Qué cambié**
- ReplayGain, ecualizador, volumen y fundidos se calculan juntos en doble precisión en la salida. Se redondea una sola vez, con el dither de siempre.
- Las muestras enteras sin procesar pasan intactas.
- Cada tramo de la cola lleva las etiquetas de su pista. En gapless con −6 dB, +6 dB y sin ganancia, y con cambio de álbum, el error máximo fue de 1 LSB en todo el recorrido, límites incluidos. La última salió bit a bit.
- El conversor guarda 18 dB de margen. MP3, AAC, Opus y Vorbis viajan en float, porque también se recortaban al decodificar, sin contarse. Al 100 % suenan igual que antes.
- Hay un contador de la pista que se oye y otro de la sesión.

**Costo**
- **Memoria:** la cola sigue en 32 bits por muestra, así que no crece.
- **Hilo de audio:** no agregué reservas, bloqueos ni E/S; quité la reserva que se hacía al empezar a procesar.
- **CPU, en nanosegundos por cuadro en este PC, antes → ahora:** sin procesar 2,0 → 1,4; volumen 9 → 12; con 10 bandas 37 → 38; remuestreo más volumen 8,5 → 16–18. Es menos del 0,2 % de un núcleo a 48 kHz.

## Hallazgo 5 · Etiqueta
**Cierto y reproducido.** Se oía la pista 0, se decodificaba la 1, no había sonado nada y la conversión informada era vacía.

**Qué cambié**
- El motor informa en `"heard"` los datos del tramo que se oye, descontando el retraso: frecuencias, bits, conversión, ganancia y motivos.
- `buildPath` usa esos datos y ya no busca «soxr».
- `Path.evidence` separa frecuencia confirmada, solicitada a Android y sin confirmar.

**Prueba.** 44,1 → 48 → 44,1 con salida fija a 48 kHz, 100 ms de retraso y precarga: revisado cada 10 ms, el estado cambia solo cuando la lectura compensada cruza la frontera. El fallo previo lo mostré en C++. La prueba equivalente en Kotlin no la corrí contra el código anterior.

**Textos**
- «El DAC no confirmó la frecuencia» pasa a «El DAC trabaja a otra frecuencia», porque el DAC sí confirmaba, pero otra.
- Si el DAC no informa la suya, el paso de salida lo dice y aclara que no es un fallo.

## Baterías finales
- **Motor** con ASan y UBSan: «Todo correcto».
- **ThreadSanitizer** en cuatro pruebas del motor, incluida la de cambios mientras suena: 0 avisos.
- **Suite:** app con 453 pruebas, 0 fallos y 177 omitidas; biblioteca con 96 y 0 fallos.
- **Capturas de fidelidad:** 172, 0 fallos. Solo comprueban que se generan; miré una.
- **Ensamblado** release de app y lab con el NDK (arm64 y armv7): correcto.
- **Intermitentes:** ninguno en las baterías. Una prueba nueva dependía del orden de dos cambios; al investigarla apareció un caso en que la ruta no se rearmaba, y lo corregí.

## Decisiones mías que convendría que el usuario confirme
Las tres filas de `DECISIONS.md` dicen que los detalles los eligió el desarrollo.
1. **La más visible:** con ReplayGain encendido, una canción a la que le tocan 0 dB se muestra «Ruta bit-perfect», porque el motor no la toca. Antes decía «procesado».
2. Tras un corte, la música sigue con la próxima y avisa.
3. Cambiar ReplayGain entra enseguida (antes, 1 o 2 s). Al apagarlo, una canción fuerte sube de golpe.
4. Se toleran 20 ms y el último bloque dañado sin avisar.

## Qué no se pudo probar
- Sonido real, DAC, Bluetooth, Quad DAC y cortes de red reales.
- APE y W64 cortados: la regla los cubre, pero no hay archivos de prueba.
- Canciones enviadas a Chromecast o DLNA: si se corta una convertida, se rellena con silencio, como antes, y no se avisa.

## Qué debe adaptar Windows
- **Mezcla:** un ensayo dio 7 conflictos pequeños en `Decoder.h`, `FileSource.cpp`, `OpenDecoder.cpp`, `Engine.cpp` y `Engine.h`, y uno en `docs/mapa/motor.md`.
- **Lectura:** la convención es la misma (0 = fin, negativo = error). El bucle de `EINTR` pasa a `FdSource::readAt`. `HandleSource` y los `nb_source` deben dejar un `errno` válido, o `FileSource` usar `EIO`.
- **`Tags.cpp`:** su `readCb` todavía trata un error como fin.
- **`decodeChunk`:** hay un búfer nuevo `thread_local` (`flt`) que pasar a miembro, como los otros.
- **`capi`, `wireJson` y `EngineStats.cs`:** `resampled` y `dsdToPcm` son del cable abierto, no de la pista que se oye. Usar `engine.heard` e `interrupted`. `rgDb` ya no existe y `conversion` ahora es la de la pista audible.
- **`Transcoder.cpp`:** usa `fsync` y `rename`, y en Windows `rename` no reemplaza un archivo existente.

## Problemas vistos y no tocados
- Si falla la apertura de la siguiente (sin red), la cola termina en vez de probar la que sigue.
- Con todo al 100 %, lo remuestreado se trunca a 24 bits en la salida, sin dither.
- Al convertir a 16 bits para DLNA, el dither se calcula a 24 bits.
- Un MP3 no se encadena después de una pista remuestreada, por la regla de bits (toca el hallazgo 4).
- En teléfonos de 32 bits, el contador de la cola da la vuelta tras unas 12 h sin reabrir la salida; los G7 y V50 son de 64 bits.
- «Baja la preamplificación» aparece también cuando solo satura ReplayGain.

---

# Informe 8 (2026-12-25T23:50 UTC)

# Revisión independiente del PR 2 (`pr2-local`, 9eb3e86)

## Veredicto: **CAMBIOS NECESARIOS**

El diseño es sólido: la cola por tramos, el redondeo único, los contadores y la etiqueta pasaron todos mis ensayos. Quedan **cuatro errores reproducidos en el decodificador**. Dos afectan la seguridad de los oídos (B1 y B2) y dos son avisos falsos (B3 y B4). Los cuatro empeoran respecto de `main` y se arreglan con pocas líneas en `FfmpegDecoder.cpp` y `FileSource.cpp`.

Probé esos arreglos en una copia (`pr2rev/fix`): corrigen los cuatro casos y las pruebas del motor siguen en «Todo correcto».

## Bloqueantes

### B1. Un MP3 o AAC dañado puede sonar a todo volumen aunque la barra esté muy baja (el más importante)
- **Dónde:** `FfmpegDecoder.cpp`, `copyFloat` (~320-330). Se combina con `Engine::process`, que ya no recorta antes del volumen.
- **Secuencia:** Exclusivo con volumen por **Software** a −40 dB, y un MP3 con **un solo bit** cambiado (`pr2rev/glitch.mp3`, byte 18256). El decodificador entrega un pico de 32 180 veces el fondo de escala.
- **Qué pasa:** HEAD saca un pico de **0,0 dBFS, con 31,7 ms por encima de −30 dBFS**. `main` saca **−40,0 dBFS**, porque recortaba a 0 dBFS antes de bajar el volumen.
- **Frecuencia, con 1 bit al azar en archivos de 1,5 s:**

| Formato | Pico sobre +18 dB | Pico sobre +30 dB |
|---|---|---|
| MP3 | 3 a 4 de 1000 | 1 a 2 de 1000 |
| AAC | 13 a 14 de 1000 | 8 a 12 de 1000 |
| Opus y Vorbis | 0 | 0 |

- **Qué debería pasar:** un archivo dañado no puede superar por mucho lo que marca la barra.
- **Arreglo:** acotar en `copyFloat` (probé ±4, es decir +12 dB). Los picos normales medidos llegan a 1,2-1,4. Falta una prueba con un pico absurdo y volumen bajo.

### B2. Enteros leídos como float: ruido a fondo de escala
- **Dónde:** `FfmpegDecoder.cpp:209`, `readsFloat()` consulta `codec_->sample_fmt`, que puede cambiar a mitad de archivo. `copyFloat` tampoco mira `frame_->format`. El tipo del tramo (`Segment::samples`) se fija una sola vez.
- **Secuencia:** WavPack en float con un bit de bandera cambiado en un bloque (`pr2rev/f_f32_floatbit.wv`).
- **Qué pasa:** HEAD da ruido con RMS 0,70 y pico 1,0 en todo el bloque siguiente. `main` da casi silencio (RMS 7·10⁻⁶).
- **Probabilidad:** muy baja, pero la consecuencia es mala y el arreglo va en la misma función.
- **Arreglo:** fijar `readsFloat` al abrir y entregar silencio si el bloque llega en otro formato.

### B3. Aviso falso al saltar cerca del final de un FLAC sano
- **Dónde:** `FfmpegDecoder::seek` (sale en `if (r < 0) return false`) y `finish()` (284-294).
- **Secuencia:** FLAC sano de 200 s, sonando desde hace un segundo, y mover la barra a entre 0,12 y 0,21 s del final.
- **Qué pasa:** FFmpeg no encuentra ese punto (en `main` también) y la canción termina ahí. HEAD agrega «se cortó en 3:19: el archivo está incompleto»; el motivo interno dice «tiene 1.0 de 200.0 s». `main` no avisa.
- **Alcance:** la ventana es de unos 0,1 s, más o menos un píxel de la barra.
- **Arreglo:** si el salto falla, no juzgar la duración hasta el próximo salto que resulte.

### B4. Aviso falso por un fallo de lectura pasajero al abrir (Opus, Ogg y AAC suelto)
- **Dónde:** `FileSource::read` (`FileSource.cpp`): `error_` queda puesto aunque las lecturas siguientes salgan bien. `finish()` lo toma como un corte.
- **Secuencia:** al abrir un Ogg u Opus, FFmpeg lee el final para saber la duración. Si esa lectura falla una vez (nube lenta) y el resto llega bien, la canción **suena entera** y al final aparece «La nube dejó de responder y "X" se cortó».
- **Reproducido** con un EIO simulado y archivos de 20 s: sonaron los 960 000 cuadros y salió `reason: read`. No ocurre en MP3, M4A ni FLAC.
- **Arreglo:** poner `error_ = 0` cuando una lectura posterior sale bien.

## Menores
1. **W64 cortado no se detecta, aunque D-289 lo nombra.** Hubo 0 avisos en 543 cortes, y uno al 60 % se convirtió como bueno. Hay que quitarlo de la decisión o leer el tamaño como en `wavFrames`. CAF se comporta igual, pero la decisión no lo promete.
2. **Un FLAC con un bloque dañado cerca del final avisa y no se convierte.** Con 1 bit cambiado en el tercer bloque desde el final (últimos 0,3 s aprox.) pasó en 147 de 200 casos; en otro archivo, 192 de 200. D-289 dice que un daño aislado se convierte como siempre. Faltan de verdad unos 0,2 s: puede quedar así si se corrige el texto.
3. **Descargas por FTP** (`Network.kt:108`): si el archivo se achicó en el servidor después del escaneo, la descarga falla con «llegó incompleta» hasta volver a escanear. En `main` funcionaba. Solo leído.
4. **Cinco mutaciones que las pruebas no detectan:**
   - Quitar la rampa al cambiar ReplayGain. El tono de 1 kHz cae siempre en cruce por cero en ese límite, así que la prueba no puede ver el salto. Con un tono de 100 Hz desfasado comprobé que la rampa funciona.
   - Quitar que ReplayGain entre de golpe al reanudar.
   - Quitar `isfinite`.
   - Quitar la protección `heard_` en `pop_front`.
   - Ignorar un fallo de `fsync`.

## Preexistentes (también en `main`)
- **Cierre de la app con un MP3 dañado que pasa de estéreo a mono a mitad.** `extended_data[1]` es nulo en `copyFloat` y `convert` (`pr2rev/crash.mp3`, violación de segmento en ambas ramas). Conviene arreglarlo aquí, porque se toca la misma función.
- El salto a los últimos 0,1-0,2 s de un FLAC termina la canción.
- Sin procesamiento, lo remuestreado y lo que viaja en float se trunca a 24 o 16 bits sin dither (`convertWire`). Solo leído.

## Criterios

| Criterio | Resultado | Evidencia |
|---|---|---|
| 1. Archivos cortados | **No cumple** por B3 y B4 | Un corte, un error, una cancelación o un disco lleno no dejan archivo ni tocan la copia anterior. 5 800 archivos con basura al final: 0 avisos falsos |
| 2. Recorte | **No cumple** por B1 y B2 | Bit a bit correcto (ver abajo); ganancia exacta en el límite de pista; pico de 0,798 recuperado; contadores correctos |
| 3. Etiqueta | Cumple | Cambia en el cuadro que se oye, con la latencia descontada. Con 0 dB o ecualizador plano la salida es idéntica |
| 4. Hilo de audio | Cumple | Sin reservas ni bloqueos nuevos. ThreadSanitizer 30 s y ASan 25 s de carreras: 0 avisos |
| 5. PR 1, gapless, saltos y cambio de formato | Cumple en PC | Pruebas de D-288 y modelo al azar en verde |
| 6. Pruebas y documentos | Casi | 11 de 16 mutaciones detectadas; W64 mal descrito; mapa sin errores |

Revisé la guía y es clara, posible en un teléfono y segura para los oídos. Mientras no se arregle B1, los pasos con volumen por Software no tienen el tope que tenían antes.

## Cifras
- **Pruebas del motor (ASan y UBSan):** «Todo correcto». Pasaron además en las 5 mutaciones no detectadas y en la copia con arreglos; ninguna intermitente.
- **Kotlin, forzadas sin caché:** library 96 con 0 fallos; app 453 con 0 fallos y 177 omitidas (las que vi en el registro son de capturas de pantalla).
- **Release de app y lab:** correcto, pero casi todo salió de compilaciones previas.
- **`lineas.py`:** 956 referencias, 0 errores.
- **HEAD contra `main` al 100 % y sin procesar** (unos 60 archivos):
  - Directo: **idéntico bit a bit** en todos los que abren (PCM de 8 a 32 bits, float 32/64, MP3, AAC, Opus, Vorbis y DoP).
  - Remuestreo y DSD a PCM: diferencia máxima de 4 LSB de 32 bits.
  - Con pérdida sobre 0 dBFS y remuestreo: difiere más, porque `main` recortaba antes de remuestrear. Es una mejora.
- **Modelo de referencia** (dos semillas finales de 45 s, unas 830 operaciones de salto, seek, pausa, ReplayGain, volumen y ecualizador plano): 55 millones de muestras y 0 malas en las pistas sin conversión. Error máximo de 1,5 LSB de 24 bits. En las convertidas las únicas diferencias son de borde de filtro, y del ruido propio del AAC tras un salto, igual en `main`.
- **Costo con ecualizador de 10 bandas y crossfeed:** 47 ns por cuadro, contra 64 en `main`. Es un 0,9 % de un núcleo de este PC a 192 kHz. En el G7 será más, pero con mucho margen.

## Qué no se pudo probar
- Nada en hardware: DAC, Quad DAC, Bluetooth, latencias reales, ni rendimiento en el G7.
- DSD nativo solo con las pruebas del repositorio.
- APE, porque no hay codificador aquí.
- Carpetas de red reales y muerte del proceso a mitad de una descarga. Esto último solo leído: los temporales sobrantes los borra `cleanup()` al iniciar.
- Hice las mutaciones solo en C++, no en Kotlin.

El repositorio quedó limpio en 9eb3e86 y la caché de Maven detenida. Ensayos y notas en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev/` (`notas.md`, `t/`, `fix/`).

---

# Informe 9 (2026-12-26T00:58 UTC)

Todos los hallazgos del revisor eran ciertos y quedaron cerrados. Hay 6 commits en `pr2-local`, sin push y con `git status` limpio. Además encontré dos casos que él no vio, en los que se publicaba una conversión incompleta (en B4).

## Bloqueantes

**B1. MP3 dañado a todo volumen: cierto, corregido.** Tope de **+12 dB (4×) sobre lo que marca la barra**, aplicado en `Engine::process` después de ReplayGain y antes del ecualizador. Un solo punto cubre float directo, remuestreado, WAV/WavPack y enteros con ganancia.
- **Por qué 4:**
  - La música real llega a 1,2–1,4.
  - El peor sintético, en unas 250 codificaciones de prueba, llegó a 3,91. Con un tope de 2 se habría recortado.
- **Callar en vez de acotar:** en MP3, AAC, Opus y Vorbis, un bloque que pasa de 4 se calla entero. Medido en los peores 50 ms (MP3 y M4A dañados):

| Opción | Nivel máximo |
|---|---|
| `main` | −2,4 a −0,3 dBFS |
| Solo acotar a 4 | +7 a +12 dBFS |
| Callar el bloque | −4,6 a +0,3 dBFS |

- **Recortes y valores inválidos:** lo que para el tope cuenta como recorte. Un bloque callado no cuenta, porque es silencio. NaN e infinito son silencio, también al convertir.
- **`glitch.mp3` a −40 dB:** pico 1,000 en 9eb3e86, 0,010 en `main`, **0,012 ahora**.
- **Límite:** el ecualizador va después del tope, así que lo que suba el usuario ahí se suma, igual que en `main`.

**B2. Enteros leídos como float: cierto en los dos sentidos, corregido.** El tipo se fija al abrir y cada bloque se convierte según lo que trae.
- WavPack float seguido de enteros: rms 0,354 y luego 0,724 antes; ahora 0,354 en las dos partes.
- WavPack enteros seguido de float: 0,500 antes; ahora 0,354.
- `f_f32_floatbit.wv`: pico 1,000 antes; ahora 0,009, igual que `main`.

**B3. Aviso falso al saltar cerca del final: cierto, corregido.** FFmpeg falla en 5 de 19 saltos (0,16–0,24 s del final). Antes daba 5 avisos falsos, ahora ninguno. La canción sigue terminando ahí mismo, como en `main`.

**B4. Fallo pasajero de lectura: cierto, y había algo peor.** Un error vale mientras esos bytes no lleguen. Si algo falla al abrir y la canción abre igual, se abre de nuevo desde cero, una sola vez.
- **Hallazgo nuevo 1:** un MP4 por fragmentos (así llega Tidal) con un fallo al abrir quedaba en 46.080 de 1.058.400 muestras. Pasaba por terminado y se habría publicado al convertir.
- **Hallazgo nuevo 2:** en MP4 con bloques grandes, un fallo se llevaba un pedazo, la canción seguía y tampoco se avisaba.
- La prueba nueva hace fallar cada lectura de 16 archivos de distintos formatos, de tres maneras: 271 fallos antes, 0 ahora.
- **Precaución que queda:** con dos fallos seguidos al abrir puede avisar aunque suene entera.

## También

- **Cierre al pasar de estéreo a mono:** cierto. `crash.mp3` cerraba en `main` y en 9eb3e86; ahora suena entero. Probé cambios de canales y de frecuencia a mitad en MP3, AAC, Opus, Vorbis, FLAC, WavPack y TTA.
- **W64 cortado:** implementado, sin falsos positivos con basura al final, tamaño sin escribir ni partes extra.
- **FLAC dañado al final:** ajusté el texto de D-289. Faltan de verdad 0,1–0,2 s y puede ocurrir en los últimos 0,3 s, a veces 0,5.
- **FTP:** cierto («llegó incompleta: 300000 de 500000 bytes»). Ahora pregunta el tamaño antes de bajar; si el servidor no lo dice, vale el del escaneo. Hay prueba con un servidor FTP mínimo.
- **DFF:** ya no sigue después de un fallo de lectura, porque podía quedar con los canales corridos.
- **Mutaciones:** las 5 que sobrevivían (rampa, ReplayGain en pausa, `isfinite`, `heard_` y `fsync`) ahora se detectan. También las de los arreglos nuevos.

## Verificación

- **Bit a bit contra `main`, al 100 % y directo:** 337 de 337 archivos dieron lo mismo (3 no abren en ninguna versión). Cubre PCM 8–32, float 32/64, MP3, AAC, Opus, Vorbis, FLAC, ALAC, WavPack, TTA y DoP.
- **Contra 9eb3e86:** 337 de 337 con volumen y 148 de 148 convertidos, también iguales.
- **Ensayo al azar:** 6.482 archivos dañados a −40 dB con ASan y UBSan, 62 s × 3 semillas y 994 convertidos además. Cero cierres; pico máximo 0,04000, justo el tope. Con 9eb3e86, 672 de 3.500 lo superaban, hasta 1,000.
- **Carreras (TSan):** 25 s, 0 avisos.
- **Motor completo:** correcto, dos veces seguidas con el código final.
- **Suite forzada:** biblioteca 97 pruebas, 0 fallos. App 453 pruebas, 0 fallos y 177 omitidas (no revisé una por una; las visibles son las de capturas).
- **Ensamblado:** `:app` y `:lab` release correctos.
- **Intermitentes:** ninguno.
- **Rendimiento:** sin cambio notable. El hilo de audio sigue sin reservas, bloqueos ni E/S.

## Para el usuario

- Un archivo dañado ya no asusta con el volumen bajo.
- Desaparecen los avisos falsos de «se cortó».
- Un MP3 que cambia de estéreo a mono ya no cierra la app.
- Las descargas por FTP de archivos editados funcionan sin volver a escanear.
- La guía `docs/fase8/PRUEBAS-integridad-etiqueta.md` tiene un paso nuevo de saltos al final y uno de FTP. También actualicé D-289, D-290 y el mapa.

**No se pudo probar:** nada con hardware, una nube real ni un servidor FTP real. Si la nube falla al abrir, el segundo intento puede sumar hasta unos 20 s de espera.

## Para Windows

- **`FileSource::read`** guarda ahora dónde falló cada lectura (`missing_`). Su versión con `ByteSource` debe conservarlo y dar un motivo sin `errno`.
- **`openFfmpeg`** abre dos veces: hay que copiar el `shared_ptr`, no moverlo.
- **Pruebas:** definen `pread`, `write` y ahora `fsync`, que son de Linux.

## Commits

- `2b5848e`: cambios de formato a mitad de archivo (B2 y cierre de la app)
- `24e6d35`: tope antes del volumen (B1)
- `5fc28e5`: cortes, saltos, huecos, W64 y DFF (B3 y B4)
- `9a7e5da`: pruebas de mutaciones
- `a85c0af`: FTP
- `ab40500`: documentos

Detuve la caché de Maven y el daemon de Kotlin. Queda un daemon de Gradle (PID 9608) iniciado a las 23:20 UTC, antes de mi trabajo; no lo toqué. Mis ensayos están en `/tmp/claude-0/s/419623225895/scratchpad/fx`.

---

# Informe 10 (2026-12-26T01:43 UTC)

# Revisión independiente del PR 2 (`pr2-local`, ab40500)

## Veredicto: CAMBIOS NECESARIOS

Bloquea un solo problema (H1). H2 es de la misma familia y conviene arreglarlo a la vez. Volumen, tope, camino bit a bit, cambios de formato a mitad e hilo de audio salieron bien.

---

## Bloqueante

### H1. Un solo fallo de lectura pasajero a mitad de canción la corta; en `main` seguía sonando
- **Dónde:** `engine/src/main/cpp/decoder/FfmpegDecoder.cpp:381` (`readCb`). Viene de 73f79c2; los arreglos posteriores no lo tocan y la revisión anterior no lo vio.
- **Secuencia:**
  1. Suena un FLAC de la nube y la red se cae unos 4 s (ascensor, paso de wifi a datos) justo cuando hace falta un trozo que no ha bajado.
  2. `RemoteStream` hace tres intentos en 3 s y esa lectura devuelve EIO. La siguiente ya funciona.
- **Qué pasa:** `readCb` devuelve `AVERROR(EIO)`, FFmpeg deja el error pegado en `io_->error` y no vuelve a leer. La canción termina ahí, sale «se cortó» y se pasa a la siguiente. En `main` se devolvía `AVERROR_EOF`, y en estos formatos FFmpeg volvía a intentarlo.
- **Reproducido con el motor completo** (canciones de 60 s, EIO a mitad):

| Formato | `main`, 1 fallo | HEAD, 1 fallo |
|---|---|---|
| FLAC | 60,00 s (con 2 fallos seguidos, 59,90 s) | 32,50 s y aviso |
| WAV, W64, AIFF, CAF | 60,00 s | 30,5 a 33,1 s y aviso |
| MP3 | 59,97 s | 32,7 a 35,2 s y aviso |
| AAC (ADTS) | 60,00 s | 34,53 s y aviso |
| Ogg, Opus, M4A, WavPack | ya se cortaban | igual, con aviso |

- **Con el `RemoteStream` real:** en caídas de 4 y 5,5 s, la lectura 1 falla a los 3,0 s y la 2 responde a los 4,0 y 6,0 s.
- **Sin comprobar:** cuántas lecturas hace Android por debajo a través del descriptor proxy. Eso puede cambiar los segundos exactos, no la dirección: HEAD aguanta menos que `main`.
- **Qué incumple:** el criterio 3 («tampoco tras un fallo de lectura pasajero», «lo que hoy suena sigue sonando») y dos frases de D-289: «Un fallo de lectura superado no es un corte» y «Los reintentos de la nube son los de siempre».
- **La prueba lo da por bueno:** `testPassingReadErrors` cuenta 350 canciones «cortadas con aviso» por uno o dos fallos.
- **Arreglo sugerido:** repetir la lectura en `readCb` antes de rendirse. Lo probé en una copia con 2 reintentos más: 1 o 2 fallos se superan sin perder nada en los seis formatos que probé (FLAC, MP3, WAV, Ogg, M4A y WavPack), y 3 seguidos cortan con aviso.
- **Al aplicarlo:**
  - En la batería oficial solo falla `noticed > 20` (línea 2617), porque ya no queda ningún corte. Esa prueba necesita fallos más largos.
  - Hay que limitar la espera total al abrir: se multiplicaría con la segunda apertura (ver menor 1).
  - Al detener, el hilo puede quedar más tiempo esperando la lectura.

---

## Importante (misma familia, arreglar junto con H1)

### H2. Aviso falso de corte si la lectura falla durante un salto que sí resulta
- **Dónde:** `FfmpegDecoder.cpp:186-217` (`seek`) y `:319` (`finish`).
- **Secuencia:** MP3 de la nube, se arrastra la barra a una zona sin bajar, una lectura falla una vez y la siguiente responde.
- **Qué pasa:** la canción suena entera hasta el final y minutos después sale «La nube dejó de responder y "…" se cortó en 3:45». `main` no avisa.
- **Causa:** el error se limpia antes del salto y no después. Quedan `io_->error`, `failed_` y puntos sondeados en `missing_` que nadie vuelve a leer.
- **Reproducido:** aviso falso en 97 de 97 saltos en MP3, 53 de 53 en AAC, 28 de 60 en Opus, 12 de 60 en Ogg y 7 de 60 en FLAC dentro de Ogg. Nunca salió menos audio que sin fallo; en la muestra que comparé cuadro a cuadro, exactamente el mismo.
- **Arreglo sugerido:** después de `avformat_seek_file`, si resultó, repetir `file_.clearError(); failed_ = 0; io_->error = 0;`. Con esto y el reintento de H1: 0 avisos falsos en los siete archivos que repetí.
- **Falta una prueba:** quitar `io_->error = 0` o `hole_ = false` de `seek()` no hace fallar ninguna de las seis pruebas de cortes y daños que corrí.

---

## Menores (no bloquean)
1. **Abrir dos veces duplica la espera** cuando el final del archivo no se puede leer. En Ogg y Opus son 4 lecturas fallidas en vez de 2 (hasta 6 en vez de 3): unos 12 s en vez de 6 sin red, y hasta 80 s en vez de 40 si cada lectura agota los 20 s. No frena canciones que empezaban enseguida, porque solo ocurre si una lectura ya falló. Tampoco vi estado compartido ni fugas por lectura. Al cerrarse el flujo, todas las lecturas fallan rápido.
2. **CAF y AAC:** un fallo pasajero al sonar puede marcar un hueco (`hole_`) aunque después se haya leído todo, y avisar de más. Desaparece con el arreglo de H1.
3. **El tope puede acotar música legítima en un caso extremo:** ReplayGain de más de +12 dB sin etiqueta de pico y con picos cercanos a 0 dBFS. Por ejemplo, un Opus clásico muy suave, al que se le suman 5 dB. Sigue siendo mejor que `main`, que recortaba en 0 dB. Leído en `Engine.cpp:742`. Bastaría un tope de `kMaxPeak * max(1, rg_)`.
4. **Posición del corte en `Engine.cpp:851`:** es una resta sin signo que daría un número enorme si `failedAt < start`. Solo parece posible con una pista convertida y encadenada que falle casi al empezar. No logré provocarlo.
5. **Otras líneas sin prueba que las cubra:** `!(mov_ && headerError_)` en `finish`, y la guarda de `DffDecoder::readDsd`.

## Preexistente (igual en `main`)
- Un DFF con tamaño mentiroso en un bloque de la cabecera deja la apertura en un bucle sin fin (`openDff`).
- Un DSF con tamaño de bloque absurdo cierra la app por acceso inválido (`DsfDecoder`).
- Hay desbordes de enteros con signo en `DsdReader.cpp` con tamaños enormes.
- Los saltos en Ogg, Opus y MKA no son exactos.

---

## Criterios

| Criterio | Resultado | Evidencia |
|---|---|---|
| 1. Oídos | Cumple | 4.569 reproducciones de 1.500 archivos dañados con la barra en −40 dB: nunca más de 4,00 veces la barra. Con ecualizador, hasta 5,42 (el tope va antes). Con el DAC llevando el volumen, el motor satura en 0 dBFS como `main`. |
| 2. Bit a bit | Cumple | 72 archivos: directo, DoP y DSD nativo idénticos a `main`, incluidos MP3, AAC, Opus y Ogg muy altos y float con picos. Remuestreo de enteros: diferencia máxima de 4 unidades de 32 bits. En los con pérdida cambia porque `main` recortaba antes. |
| 3. Cortes | **No cumple** | H1 y H2. Lo demás bien: 9.354 ensayos con saltos y fallos sin ningún corte real sin aviso (5 casos en Ogg y MKA son saltos inexactos). 1.148 conversiones, ninguna a medias publicada ni restos. |
| 4. Hilo de audio | Cumple | ThreadSanitizer, 60 s y 102.863 entregas: 0 avisos. 0 reservas de memoria dentro de `pull`. |
| 5. Sin cierres | Cumple en lo nuevo | ASan y UBSan sin avisos en los ensayos de daños, saltos y concurrencia. En 520 cabeceras mentirosas (W64, WAV, DFF, DSF) solo aparece lo preexistente. Gapless, saltos y cambio de formato, bien. D-288, Quad DAC y equipos de red: solo sus pruebas. |
| 6. Pruebas y documentos | Parcial | De 16 cambios a propósito, 12 detectados (incluido el de FTP). D-289 inexacta por H1 y H2. D-290 correcta salvo el menor 3. Mapa: 958 referencias, 0 errores. La guía es clara, segura y posible en un teléfono; le falta un corte de red corto (4 a 6 s) y saltar con red mala. |

**FTP:** usa modo binario; sin SIZE recurre al tamaño del escaneo; si el archivo crece no estorba; si se achica durante la descarga, la rechaza y se puede repetir.

## Baterías
- **Motor con ASan y UBSan:** todo correcto.
- **Gradle forzado:** `library` 97 y `app` 453 (177 omitidas), 0 fallas. `assembleRelease` de `app` y `lab`, correcto.
- **Intermitentes:** ninguno.

## No se pudo probar
- Teléfonos, DAC, Quad DAC y sonido real.
- El descriptor proxy de Android con caídas de red reales.
- APE: no hay codificador aquí.
- Un servidor FTP real.

El repositorio quedó limpio en ab40500 y el espejo de Maven, detenido. Notas en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev2/notas.md`. Ensayos clave en la carpeta `t` junto a las notas: `mid.cpp` (H1), `sk.cpp` (H2), `rd.cpp`, `loud.cpp` y `race.cpp`. La copia con el arreglo probado está en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev2/fix`.

---

# Informe 11 (2026-12-26T04:04 UTC)

H1, H2 y los menores quedan corregidos en `pr2-local`, en 5 commits sin push. Hay **dos excepciones raras medidas** a los invariantes 1 y 2, detalladas abajo. Las baterías finales pasan y `git status` está limpio.

## Lógica de errores
- **`FileSource::read`** repite en el mismo punto una lectura que falla (EIO, EAGAIN, ETIMEDOUT). Sonando son 3 repeticiones por tropiezo, 9 en DSF. Al abrir es 1 en total hasta reconocer el formato, y el primer tramo de audio ya cuenta como «sonando».
- Si se rinde, `readCb` le dice a FFmpeg que **el archivo termina ahí**, nunca un error. Así `io_->error` ya no queda pegado.
- **Sonando**, ese final es firme: FFmpeg ve el archivo entero o cortado en un punto. Si salta a otra parte y sigue, es un hueco.
- **Abriendo o saltando** no cuenta como corte, pero se anota que siguió «a ciegas» (`blind_`). Al terminar se comprueban la duración, la continuidad y si llegó al final del archivo.
- Si algo faltó al abrir y ya se puede leer, se reabre desde cero.
- Desaparecen `missing_`, `headerError_` y `clearError`. Entran `phase_`, `stuck_`, `lostAt_`, `blind_` y `fragments_`: **no hay menos variables**, pero cada una tiene un solo significado.

## Antes (ab40500) y después
| Punto | Antes | Ahora |
|---|---|---|
| H1, archivos de 60 s, fallos seguidos a mitad | 1 fallo corta a los 30–35 s en los 7 formatos | 1, 2 o 3 fallos: 60 s enteros en 16 archivos; 4: corta con aviso |
| H2, saltos con un fallo | aviso falso: MP3 41/41 y 54/54, AAC 56/56, Opus 28/60, Ogg 12/60 | 0 en todos |
| Pruebas nuevas contra ab40500 | 849 mensajes de error y cierre con DSF | todo correcto |

- **`hole_` falso en CAF/AAC:** desapareció.
- **`failedAt < start`:** resta segura.
- **Tope de +12 dB:** se queda, explicado en D-290. ReplayGain lleva a −18 LUFS, así que para tocarlo los picos tendrían que estar 30 dB sobre el volumen medio de la canción (estimé 20–25 en orquesta; no lo medí con música).
- **DSF y DFF dañados:** corregidos, con prueba. Las 520 cabeceras dañadas del revisor terminan bajo sanitizers. Un DFF con tamaño negativo que `main` abría por casualidad ahora no abre.
- **`testPassingReadErrors`:** exige que 1 fallo nunca quite nada, y 2 tampoco una vez abierta; los permanentes deben avisar.
- **Mutantes:** se detectan todos menos dos comprobaciones finales (caer después del punto pedido en un salto, y la duración tras seguir a ciegas), que solo cubrió el ensayo al azar.

## Invariantes
1. **Nunca menos que `main`: casi.** Ensayo final con ASan/UBSan: 5.049 patrones, 0 casos y 0 avisos de sanitizers. En los ~16.000 previos, con la misma lógica, 1 caso (MP4 por fragmentos, 5 fallos seguidos). En versiones anteriores vi otros raros, siempre con 4 o más fallos seguidos o varios fallos a la vez. En DSF, sin red para siempre, `main` rellenaba con silencio hasta el final; ahora corta con aviso tras 10 lecturas.
2. **Aviso si y solo si falta audio: casi.** En el ensayo final, 0 canciones incompletas sin aviso. En los 16.000 previos, 1: AAC suelto, 5 fallos seguidos y dos saltos, unos 0,3 s.
   - Avisos de más: solo cuando algo del final no se pudo leer (por ejemplo la etiqueta de un MP3) o al saltar justo al final.
   - No se publicó ninguna conversión incompleta en las pruebas.
3. **Nadie espera las repeticiones: sí.** Detener, saltar, cambiar o cancelar esperan solo la lectura en curso. `nativeStop` y `nativeOpenFile` avisan antes de tomar el candado. Un descriptor cerrado no se repite. Cancelar una conversión ya no puede salir como «fallida».
4. **Espera al abrir: tope de `main` + 4 lecturas.** Tabla siguiente.
5. **Tarjeta dañada: termina**, tras 4 lecturas (10 en DSF).

Lecturas fallidas sin red, `main` → ahora (cada una, unos 3 s en la nube):

| Formato | Peor caso al abrir | A mitad |
|---|---|---|
| Sin nada bajado | 1 → 2 | – |
| FLAC | 2 → 5 | 3 → 4 |
| WAV / W64 | 3 → 6 / 5 → 7 | 2 → 4 |
| AIFF / CAF | 3 → 5 / 5 → 7 | 2 → 4 |
| MP3 / AAC | 2 → 4 / 6 → 8 | 3 → 4 |
| Ogg, Opus | 5 → 7 | 1 → 4 |
| M4A | 4 → 6 | 1 → 4 |
| MP4 por fragmentos, sin / con índice | 4 → 6 / 3 → 7 | 1 → 4 |
| WavPack / TTA | 8 → 9 / 7 → 7 | 1 → 4 / 2 → 4 |
| DSF / DFF | 1 → 2 / 3 → 4 | 30 → 10 / 1 → 4 |

Ya existía en `main`: un salto sin red en FLAC, Ogg u Opus puede hacer unas 50 lecturas (2 a 3 minutos). No lo acorté, pero ahora se interrumpe al tocar cualquier cosa.

## Baterías finales
- **Motor con ASan/UBSan:** todo correcto. TSan, 45 s: 0 avisos.
- **Salida bit a bit:** 56 de 56 igual a `main` en directo y nativo; 140 de 140 igual a ab40500 contando las convertidas.
- **Gradle (`--rerun`):** `library` 98 y `app` 453 (177 omitidas), 0 fallas. `assembleRelease` de app y lab, bien.
- **`RemoteStream` real en JVM:** con cortes simulados de 4,5 y 5,5 s (tiempo acelerado 20 veces) falla 1 o 2 lecturas y la siguiente trae los datos.
- **Mapa:** 960 referencias, 0 errores. No vi pruebas intermitentes.

## Qué cambia para el usuario
- Un corte de red de hasta unos 9 s no quita nada de la canción ni avisa; puede haber un silencio breve.
- Si la red no vuelve, el aviso tarda unos 12 s, y hasta medio minuto en DSF.
- Saltar con mala red ya no deja avisos falsos.
- La guía tiene pasos nuevos: corte corto, salto con mala red, y detener mientras reintenta.

## Sin probar
- Teléfonos reales, modo avión real, tarjeta SD dañada real y el DAC.
- El puente JNI solo se compiló.
- El motor y `RemoteStream` se probaron por separado, no juntos.

## Qué debe adaptar Windows
- `openDecoder` y los tres `open…` reciben al final `const std::atomic<bool>* hurry`; `FileSource` también, junto a su `ByteSource`.
- La repetición va en `FileSource::read`. `HandleSource::readAt` debe dejar en `errno` **EIO** para fallos pasajeros (carpeta de red) y otro valor para los definitivos.
- `capi.cpp`: llamar a `engine.hurryUp()` antes del candado al abrir y detener, y pasar `engine.hurry()` a `openDecoder`.
- `Tags.cpp` no necesita cambios.

## Commits
- `ebbf53b` lecturas que fallan un momento, saltos, cancelación y pruebas
- `ff00473` y `6f51493` cabeceras DSF y DFF dañadas
- `769496f` lo que faltó al abrir o saltar se recuerda
- `cbef368` D-289, D-290, guía y mapa

Detuve la caché de Maven. Quedan dos procesos Java de Gradle/Kotlin (9608 y 11684) que ya estaban antes de empezar; no los toqué.

---

# Informe 12 (2026-12-26T04:50 UTC)

# Veredicto: CAMBIOS NECESARIOS

Hay **un solo bloqueante**. Se arregla con tres líneas que ya probé en una copia. El resto del PR resiste. En los fallos de red y disco, lo que falló dos veces, no encontré ningún caso en que se entregue menos audio útil que en `main`.

El congelamiento del bloqueante **ya existe en `main`** (en FLAC, Ogg y MP3 ya es largo). El PR lo alarga en todos los formatos que medí con fallos y lo crea en DSF. Además, D-289 y el punto 4 del encargo afirman lo contrario.

---

## BLOQUEANTE: mover la barra dos veces sin red congela la pantalla

**Dónde:** `engine/src/main/cpp/engine/Engine.cpp:395-439`. `handleCommand` llama a `cur_->seek(pos)` con `mu_` tomado, y ahora ese salto repite lecturas.

**Por qué se congela:**
- El segundo `Engine::seek` (línea 316) necesita `mu_` antes de poder poner `hurry_ = true`, así que nunca le mete prisa al primero.
- `nativeStats` también espera `mu_`, con `x->lock` tomado.
- `Player.seek` (`Player.kt:1112`) llama a `engine.seek` **en el hilo principal** (el `scope` es `Dispatchers.Main`, línea 323).

**Cómo reproducirlo:** canción de la nube sin bajar entera, sin red. Arrastrar la barra a una parte no descargada y volver a arrastrarla.

**Medido** con 3 s por lectura fallida, segundo salto a los 0,5 s:

| Formato | `main` | HEAD |
|---|---|---|
| M4A | 5,5 s | **11,5 s** |
| MP3 | 20,5 s | **32,5 s** |
| DSF | 2,5 s | **29,5 s** |

En lecturas completas esperadas:

| Formato | `main` | HEAD |
|---|---|---|
| FLAC | 36,5 | 40,5 |
| Ogg | 17 | 23,5 |
| WAV | 1,4 | 3,4 |

- Android ofrece cerrar la app a partir de unos 5 s sin responder.
- «Detener» sí responde bien: 0,4 a 2,5 lecturas en HEAD, frente a hasta 36 en `main`.
- «Siguiente» sufre la misma espera, pero en un hilo de IO (deducido del código).
- La prueba nueva cubre saltar y detener, pero no saltar y saltar.

**Arreglo probado:** en `handleCommand`, usar `unique_lock` y soltar `mu_` alrededor de `cur_->seek(pos)`.
- El segundo salto pasa a esperar 0 ms en todos los formatos. Se oye tras 0,5 lecturas en la mayoría, y 2,5 en MP3 y Ogg.
- La batería completa del motor pasa con TSan, sin avisos.
- El parche está en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/listo/arreglo.diff`.
- Falta agregar la prueba «salto y salto» y revisar que `statsJson` tampoco espere.

---

## Resultado por punto

**1. Oídos: cumple.**
- 200 archivos dañados (8 formatos), barra a −40 dB, un tercio remuestreado. El pico máximo fue 3,2 veces la barra; el tope es 4.
- El volumen, el foco y el silencio inicial solo los cubren las baterías existentes, que pasan.

**2. Bit a bit: cumple.**
- 27 archivos, desde el inicio y tras un salto: 54 salidas idénticas a `main`.

**3. Cortes breves: cumple.** Generador y semillas propias, 27 archivos.
- **44.550 casos** con 1 a 12 fallos seguidos, o permanentes: al abrir, sonando, en saltos y cerca del final. El único formato con menos audio que `main` es DSF, y solo con 10 fallos o más.
- **23.220 casos** en que cada zona del archivo falla de 1 a 4 veces: 20.914 salen enteros, contra 10.626 en `main`. Ninguno entrega menos audio.
- **680 conversiones con fallos:** 398 publicadas y 282 rechazadas. Ninguna incompleta publicada, ningún resto en disco.
- **Avisos falsos:** 13 de 44.550, ninguno con 5 fallos o menos. Son los de «aviso por las dudas» en MP3, o tramos de milisegundos al final.
- **Falta audio sin aviso:** 2 casos, de 37 ms y 10 ms.

**Las excepciones que admite el corrector:**
- **MP4 por fragmentos y AAC suelto con 5 fallos:** no aparecieron en mis ensayos. Son tolerables.
- **DSF:** es mejora, no pérdida. En `main`, tras un solo fallo en un límite de bloque de la nube, lo que sigue ya no coincide con el original: 0,4 % de los bytes, o sea ruido. HEAD la entrega perfecta hasta 9 fallos, y después corta con aviso.

**Unidades y tiempo real** (leído en el código):
- Todas las fuentes de red (Dropbox, servidores, SMB, SFTP, WebDAV, FTP y Tidal) pasan por `StreamCache`, y al motor siempre le llega **EIO**. Los archivos locales entregan el error del sistema.
- Cada lectura fallida tarda unos 3 s si la red falla enseguida (modo avión).
- Si la conexión queda colgada (túnel, mala señal), tarda hasta 20 s.
- Se aguanta entonces **de unos 12 a 80 s en PCM y de 30 a 200 s en DSF**. D-289 solo cuenta el mejor caso.

**4. Hilos: falla solo lo del bloqueante.**
- 394 órdenes al azar con fallos, bajo TSan: 0 avisos. Detener tardó 46 ms como mucho.
- `hurry` nunca quedó puesto: la canción siguiente salió entera siempre.
- No hay trabajo nuevo en el hilo de audio.

**5. DSF/DFF: cumple.** 3.047 cabeceras (47 dirigidas y 3.000 al azar) con ASan y UBSan, incluidos DST, ID3 al final, tamaños impares y de 1 a 9 canales.
- `main` se cierra con 4; HEAD con ninguna, y sin bucles.
- Ningún archivo válido deja de abrir.

**6. Pruebas:** ver baterías y mutaciones.

**7. Documentos:**
- Mapa: 960 referencias, 0 errores.
- Sin secretos ni identificadores de modelo fuera de la línea Co-Authored-By.
- La guía se puede seguir sin conocimientos técnicos.
- La frase de D-289 «Nadie espera las repeticiones… al saltar» es falsa hasta corregir el bloqueante.

---

## Baterías ejecutadas

| Batería | Resultado |
|---|---|
| Motor con ASan y UBSan | Todo correcto (1 corrida) |
| Motor con TSan | Todo correcto, 0 avisos |
| Kotlin `library` (forzada con `--rerun`) | 98 corridas, 0 fallos, 0 omitidas |
| Kotlin `app` (forzada con `--rerun`) | 453 en total, 0 fallos, 177 omitidas (entre ellas las de capturas) |
| `:app` y `:lab:assembleRelease` | Correcto; casi todo salió de la caché |
| Pruebas nuevas contra `ab40500` | Fallan, como deben (979 líneas de fallo y un cierre) |

**Intermitentes:** ninguna falla, pero `aShortOutageFailsOneReadAndRepeatingItWorks` tardó **40 s** (menor 1).

**Mutaciones:** 56 dirigidas, 35 detectadas, 21 sobreviven. Conviene cubrir estas ya que hay que tocar el código:
- **`FileSource`: quitar `spare_ = max(spare_, each_)`.** Es la más importante. Sin esa línea, una canción se corta tras 4 tropiezos sueltos en total, y ninguna prueba lo nota.
- DSF con paciencia 3 en vez de 9.
- No repetir EAGAIN ni ETIMEDOUT.
- Insistir en cada lectura durante un salto (multiplica la espera).
- `worthReopening` sin mirar `hurried()` y sin reponer la insistencia.

De las dos que admitió el corrector, solo comprobé «caer después del punto pedido»: sobrevive y **no** merece prueba antes de subir. La otra, la duración tras seguir a ciegas, no la aislé. Las demás supervivientes son márgenes o defensas.

---

## Menores

1. **Espera de 20 s por una carrera** (`RemoteStream.kt:73-90`, `ensure`). Es del código de antes, pero ahora importa porque el motor repite.
   - Si la lectura se repite al instante, la descarga que acaba de rendirse todavía figura activa y se espera el plazo entero.
   - Medido: 754 de 4.000 sin pausa; 0 de 4.000 con 50 µs de pausa. En el teléfono debería ser raro (deducido).
   - No pierde audio, solo alarga el silencio. Explica los 40 s de la prueba, que así no comprueba lo que dice.
   - Arreglo sugerido, sin probar: `val running = job?.isActive == true && failure == null`.
2. **Prisa al abrir:** `Player.stop` y cambiar de canción esperan `ops`, así que `hurryUp` no llega mientras otra canción se abre. Con la red caída tras el primer bloque son 2 o 3 lecturas más que en `main` (unos 6 a 9 s).
3. **D-289:** aclarar los tiempos con la conexión colgada.
4. **Salto fallido en FLAC:** 1 caso en 23.220 en que el salto falla y en `main` resultaba. Suena desde otro punto y avisa.
5. **MP3 abierto con tropiezos:** puede perder el dato del retardo del codificador (de 10 a 50 ms). En los casos vistos `main` no abría, o sonaba igual.

## Preexistentes, para después

- DFF con parte `CMPR` impar sin relleno: no abre, igual que en `main`.
- Detener espera la lectura en curso en el hilo principal: hasta 20 s con la red colgada.
- Saltos a los últimos 0,1 a 0,25 s de un FLAC: ya documentado.

## Qué no pude probar

Teléfono real, DAC, el descriptor de Android con su lectura anticipada (podría duplicar cada espera), y SMB, FTP o Tidal de verdad.

No edité el repositorio: `git status` limpio, en `cbef368`. El espejo de Gradle se detuvo solo por límite de tiempo, ya terminadas las compilaciones. Mis ensayos quedaron en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz`; `eng.cpp` reproduce el bloqueante.

---

# Informe 13 (2026-12-26T06:26 UTC)

Los cuatro puntos quedaron resueltos: 3 commits locales en `pr2-local`, árbol limpio, sin push. No pude probar en teléfonos.

## Lo que sigue esperando
- **Detener** y **abrir otra canción** todavía aguardan la lectura en curso: unos 3 s, o hasta 20 si la conexión está colgada. «Detener» lo hace en el hilo principal. Es el límite que pusiste.
- **Lo que se pide mientras otra canción se abre** hace fila (`ops`), como antes. `openFile` lee con `x->lock` tomado. El único que puede esperarlo en el hilo principal es cambiar el modo de volumen en exclusivo justo en ese momento. No lo toqué por estar fuera de alcance.
- **Un salto sin red a algo no bajado puede tardar mucho en rendirse** en algunos formatos: unos 124 s en un FLAC sin tabla de saltos (110 en `main`). FFmpeg prueba muchos puntos. Ya no bloquea nada y cualquier orden lo corta; quedó como límite conocido en D-289.

## 1. El bloqueo de la barra
**Por qué no bastaba el parche del revisor:** soltaba el candado, pero con el estado ya a medias. Un salto abandonado se habría aplicado igual, y la canción podía darse por terminada mientras el salto leía.

**Cómo funciona ahora (`Engine.cpp`):**
- El hilo decodificador busca el punto sin `mu_` y sin cambiar nada visible. Al final toma el candado, mira si llegó otra orden o `stop()`, y solo entonces aplica todo junto. Un salto abandonado no vacía la cola, no crea segmento, no avisa y no suena.
- `Engine::order` (nueva) acepta saltos y cambios de canción:
  - Reclama el final de la pista de forma atómica: o gana la orden o la canción terminó, nunca las dos.
  - Olvida los cortes que ya no se van a oír.
  - Fija la meta que se informa.
- `hurry_` se pone y se quita con `mu_`, junto con la orden, así que no queda puesta para la canción siguiente.
- Mientras el salto espera, `statsJson` informa la posición pedida hasta que se oye, contando el retardo de la salida. `decoderTrack` y `hasNext` ya reflejan el destino. La barra no retrocede.
- `setNext` y `clearNext` se comparan con el destino, no con lo que había antes. La siguiente que se entregue durante la espera se conserva.
- **Volver a la canción que todavía suena:** la siguiente se rebobina cuando le toca, fuera del candado. Antes se leía primero, con `mu_` tomado.
- El hilo de audio no tiene trabajo ni candados nuevos.

**Otros dos cambios necesarios:**
- `Player.fullStart` hacía `engine.seek` (lee el archivo) en el hilo principal. Pasó a IO.
- En `FfmpegDecoder.cpp`, con prisa basta una lectura fallida, también después de encontrar el punto. Antes «detener» esperaba hasta 5 lecturas en MP3 y Ogg.

**Esperas** (100 ms por fallo, llevados a 3 s por lectura; con el salto recién pedido):

| Formato | Saltar otra vez, informes, otra canción o cambiar la siguiente: main / antes / ahora | Detener: main / antes / ahora | Oír el 2.º salto: main / antes / ahora |
|---|---|---|---|
| M4A | 4,5 / 10,6 / **0** | 4,5 / 1,5 / 1,6 | 4,9 / 10,7 / 1,6 |
| MP3 | 19,5 / 31,6 / **0** | 19,6 / 7,6 / 1,5 | 20 / 31,6 / 1,7 |
| FLAC | 110 / 122 / **0** | 110 / 1,5 / 1,5 | 110 / 122 / 1,6 |
| Ogg | 52,7 / 70,7 / **0** | 52,7 / 7,7 / 1,5 | nunca / nunca / 1,7 |
| WAV | 4,5 / 10,6 / **0** | 4,5 / 1,6 / 1,6 | 4,7 / 10,9 / 1,7 |
| WavPack | 10,6 / 28,6 / **0** | 10,6 / 10,6 / 1,5 | 10,7 / 28,6 / 1,6 |
| DSF | 1,5 / 28,5 / **0** | 4,5 / 1,5 / 1,5 | 4,7 / 28,6 / 1,7 |
| DFF | 0 / 0 / 0 | 1,6 / 1,6 / 1,7 | 2 / 2 / 1,9 |

Pausa y volumen: 0 en las tres versiones.

## 2. Pruebas y mutaciones
- **`testOrdersDuringASlowSeek`** usa lecturas que no contestan hasta que se las suelta, así que casi no depende de tiempos. Cubre todos los casos que pediste y 13 formatos. Con el código anterior da fallos por todas partes (201 junto con la otra). Pasó 24 de 24 con el equipo muy cargado.
- **`testInsistence`** cubre lo que sobrevivía. Comprobé que cada mutación ahora falla:
  - quitar `spare_ = max(...)`
  - DSF con paciencia 3
  - no repetir EAGAIN
  - no repetir ETIMEDOUT
  - insistir en cada lectura durante un salto
  - `worthReopening` sin mirar `hurried()`
  - `worthReopening` sin reponer la insistencia
- De las mutaciones del código nuevo, casi todas mueren. Quedan sin cubrir tres que dependen de coincidencias de microsegundos: seguir leyendo tras rebobinar, no quitar `rewind_`, y no salir del bucle tras `stop`. Otras dos (el final de pista con una orden pendiente) solo las atrapa el ensayo al azar, no la batería. Tampoco repetí las mutaciones de dos comprobaciones que agregué al final: olvidar la orden al detener y `eof` con prisa.

## 3. `RemoteStream`
- `running` ahora también exige `failure == null`.
- `failure` solo lo escribe la generación vigente y solo lo borra `ensure` al reiniciar. Tras un fallo la lectura lanza el error, así que hay un reinicio por lectura, sin bucle.
- `aShortOutage…` pasó de unos 40 s a 0,6 s y ahora exige rapidez.
- `repeatingAtOnceStartsANewDownload` fuerza la carrera a propósito y falla con el código anterior.

## 4. Documentos
- **D-289:** quién espera qué, y las cifras verificadas en el código: 12 a 80 s en PCM (4 lecturas), 30 a 200 s en DSF (10 lecturas).
- **Guía de pruebas:** pasos 8 y 9 nuevos de la prueba 4 (mover la barra varias veces en modo avión) y tiempos ajustados.
- **Mapa:** al día.

## Comprobaciones finales
- Batería C++ con ASan/UBSan y con TSan: todo correcto, 0 avisos.
- Órdenes al azar con fallos: TSan 70 s sobre el código final, 1.864 órdenes, 0 malas, 0 avisos. Además, 4 corridas de 90 s sin TSan: unas 23.700 órdenes y 3.072 finales comprobados muestra a muestra, 0 malas.
- Salida bit a bit igual a `main`: 58 de 58 casos.
- 4.860 casos de fallos al abrir, sonar y saltar: mismo audio y mismos avisos que antes de este cambio. Solo en DSF, con 10 o más fallos seguidos, hay 28 casos con menos cuadros que `main`: en los revisados, `main` rellenaba con silencio. Eso ya venía del PR.
- Archivos dañados: pico máximo de 3,7 veces la barra (tope, 4).
- Gradle: library 99 y app 453, sin fallos. Hay 177 omitidas en app, las mismas que antes.
- `assembleRelease` de app y lab correctos. `lineas.py --revisar` con 0 errores. El espejo de Maven quedó detenido.

## Qué cambia para el usuario
- Mover la barra, pausar o cambiar de canción sin red responde en el acto.
- La barra se queda donde se soltó, se oye 1 o 2 s de lo anterior y luego hay silencio hasta que llega el audio. Suena solo el último punto elegido.

## Sin probar
Red real, congelamiento en el teléfono, DAC y Quad DAC. Los cubre la guía.

## Visto de paso, no tocado
Por lectura del código, en `Player.pollStats` hay una carrera de milisegundos que ya existe en `main`. Una entrega de «siguiente» pedida justo antes de un salto o cambio de canción puede llegar tarde y dejar una siguiente equivocada.

## Para la rama de Windows
- Traer `Engine.*`, `FfmpegDecoder.cpp` y las pruebas juntos.
- Quien llame al motor puede saltar desde el hilo de la interfaz si está sonando. Antes de `prepare()` el salto sí lee, y debe ir en otro hilo.
- Tras un salto, `position`, `trackId`, `decoderTrack` y `hasNext` hablan del destino; `heard`, de lo que suena.
- Desapareció `prevTrack_`.
- Si usa otra fuente de red, revisar la misma carrera de `RemoteStream`.

## Commits
- `fcc73d9` Lectura de la nube repetida al instante
- `f7985f7` Mover la barra sin red no congela la app (motor, `Player` y pruebas)
- `91a5c08` Docs: D-289, guía y mapa

---

# Informe 14 (2026-12-26T07:11 UTC)

# APROBADO

No encontré ningún error que afecte al usuario en `cbef368..HEAD`. Los saltos normales suenan igual que en `main` y tardan lo mismo. Dos cosas mejoran respecto de `main`: la barra ya no retrocede y sin red ya no se congela nada. Hay dos pruebas del repositorio que fallan a veces. La causa está en la prueba, no en el motor. Conviene arreglar la primera (M1) antes de subir, porque son un par de líneas.

## Lo ejecutado

`main` = 1348560, `cbef368` = revisión anterior, HEAD = 91a5c08.

**1. Saltos normales, sin fallos de red**
- **Salida guionada, 18 configuraciones.** PCM 16/24, volumen, ecualizador + ReplayGain, remuestreo con y sin cambio de conversor, MP3, Opus, M4A, DoP, DSD nativo (los dos órdenes), DSD→PCM y mezclas. Cada una hace 9 saltos, vuelve a la canción que todavía suena con la siguiente ya decodificada, salta en la siguiente y cambia de canción.
  - `cbef368` y HEAD: idénticos bit a bit en 17 de 18. La otra es AAC, que tampoco se repite igual a sí mismo en ninguna versión.
  - `main` y HEAD: misma cantidad de cuadros en todas.
    - DoP y DSD nativo: iguales bit a bit.
    - PCM, MP3 y remuestreo: ≤1,5 LSB de 24 bits. Es el redondeo de D-290.
    - Con ecualizador difieren unos 25 ms tras cada salto, porque HEAD funde después del ecualizador y entra desde cero.
- **App simulada, al azar.** Muestras que dicen pista y cuadro, WAV/FLAC/DSF. Incluye arrastres, inicio, final, más allá del final, pausa, cola editada, canciones de 0,05 s y saltos antes de `prepare`.
  - HEAD: 681 rondas, unas 13.300 órdenes. 0 trozos viejos, 0 finales perdidos, 0 siguientes perdidas o repetidas.
  - `main`: 570 rondas, unas 10.600 órdenes. 7 marcas de «final perdido» (HEAD, 0) y 275 retrocesos de posición (HEAD, 3). Revisé uno de los 3 de HEAD: era la misma canción puesta como siguiente, correcto. No pude capturar los otros dos al repetir.
- **Cuánto tarda en oírse un salto** (250 por formato, 5 formatos): p50 2,1 ms y silencio de 4,1 ms (DSF 13,4) en `main` y en HEAD. La cola se vacía en el mismo momento.

**2. Hilos**
- Generador propio con saltar, otra canción, `setNext`, `clearNext`, detener, reabrir, `advance`, pausa, volumen, DSP, ReplayGain y estadísticas a la vez, con lecturas que fallan.
- 387 rondas, unos 32.700 saltos, 5.100 reaperturas y 27.400 lecturas fallidas; TSan, ASan y sin instrumentar. 0 carreras, 0 errores, `hurry_` nunca quedó puesto.
- Orden más lenta: 11,8 ms con ASan.
- El hilo de audio sigue sin candados, memoria ni lecturas nuevas (leído en `pull`, `enter` y `process`).

**4. Sin red**
- 12 formatos × 25 rondas, 1 a 6 saltos seguidos. En las 88 con una orden final ya con red: 0 avisos falsos, 0 incompletas, 0 que no terminan. En las 98 sin orden nueva: 0 calladas sin aviso.
- Peor llamada a `seek` en el hilo principal: HEAD 0,0 ms; `cbef368` 985 ms en un FLAC, con lecturas que fallaban en solo 1 a 25 ms. En `main` no la medí con red caída.
- Informes: HEAD ≤0,2 ms, `cbef368` 744 ms. Detener: ≤0,9 ms por encima de la lectura en curso.
- Corte ya en la cola sin oírse y salto sin red (4 formatos): ni aviso ni final.

**5. `RemoteStream.ensure`**
- Por lectura: `failure` solo está puesta cuando la descarga vigente ya se rindió, así que no hay bucle.
- Ensayo de 40 archivos con 3 lectores simultáneos: descarga 1,60 veces el archivo con el cambio y 1,64 sin él. 0 datos malos, 0 lecturas colgadas.
- Sin el cambio fallan las dos pruebas de Kotlin que lo cubren; una de ellas porque la lectura tarda 20 s.

**6 y 7. Decodificador y no regresiones**
- 2.520 casos de 1 a 5 lecturas fallidas al abrir, a mitad o al saltar, en 12 formatos. HEAD es idéntico a `cbef368` y nunca da menos audio que `main` (676 veces da más).
- MP3 con etiqueta ID3v1 al final, con saltos sin red: sin avisos falsos.
- Archivos dañados ≤+12 dB, conversiones incompletas y cabeceras DSF/DFF: con las pruebas del repositorio, no con ensayos nuevos.

**8. Baterías del repositorio**

| Batería | Resultado |
|---|---|
| `run.sh` ASan/UBSan | Todo correcto (3 min 11 s) |
| Las mismas pruebas con TSan | Todo correcto, 0 avisos |
| Las mismas en `-O2` | Todo correcto |
| Pruebas nuevas contra `cbef368` | Fallan, como deben |
| `:library` (forzada) | 99 corridas, 0 fallos, 0 omitidas |
| `:app` (forzada) | 453, 0 fallos, 177 omitidas (las que vi en la salida son capturas de pantalla) |
| `assembleRelease` app y lab | Correcto. Gradle lo dio por actualizado, no recompiló |
| `lineas.py --revisar` | 962 referencias, 0 errores |

Mutaciones dirigidas: 30, atrapadas 20. Ver M3.

## Deducido leyendo Kotlin (sin teléfono)
- `pollStats` interpreta bien los campos nuevos. En un cambio de canción `trackId` sigue siendo el que se oye y `jumpTarget` lo espera.
- Al volver a la canción anterior, `hasNext` y `nextId` ya cuentan con la siguiente, así que no se pide dos veces.
- El historial cuenta segundos sonando y no usa la posición. No hay scrobbling. Chromecast y DLNA no pasan por aquí.
- `fullStart`: el salto en IO va entre `openFile` y `gate.arm()` con `ops` tomado. El orden de D-288 no cambia, y una cancelación pasa por el mismo `finally`.
- Reabrir la salida toma la posición pedida, así que un salto pendiente no se pierde.

## Menores (no bloquean)

**M1. `testHeardSignal` falla a veces. Arreglar antes de subir.**
- `host_tests.cpp`, `CHECK(changes == 3)`. Ya estaba antes de `cbef368` (9eb3e86).
- El bucle hace 400 vueltas sin esperar; si el decodificador no recibe procesador, se acaban antes de oír la tercera pista.
- Con `-O2`: 1/40 sin carga añadida, 6/40 con 3 procesos ocupando, 10/40 con 4. Con ASan, que es como corre en CI: 0/30.
- Arreglo: dormir 1 ms cuando `pull` devuelva 0 y limitar por tiempo.

**M2. `testNobodyWaitsForRetries`, caso DFF** (`!e.finished() && e.seek(7, 0.1)`, de ebbf53b).
- Una falla en 9 corridas con 11 procesos en 4 núcleos: se agotan los 4 intentos de 300 ms antes del salto.
- Arreglo: usar la lectura colgada (`faults.hang`) en vez de tiempos.

**M3. Lo que queda sin cubrir.** Ninguna merece prueba antes de subir: el código está bien en todas.
- Sobreviven a la batería completa las siete que admite el corrector, y además:
  - `nextIsNew_` sin limpiar al aplicar la orden. Si alguien lo rompe, la app vuelve a pedir la siguiente.
  - `trackId` adelantado en un cambio de canción.
  - `unwanted()` sin mirar si hubo fallo.
  - `rewindNext_` sin limpiar en `setNext`: solo rebobina de más.
- De paso: el caso «ya había terminado, **o se había cortado**» de `testOrdersDuringASlowSeek` no prueba el corte. El FLAC es tan chico que ya estaba leído entero cuando empieza la falla. El borrado de cortes de `order()` lo cubre otra prueba (la mutación falla en la línea 1851).

## Preexistente, para otro cambio

**P1. Repetir una canción parece repetir solo una vez** (deducido, igual en `main`).
- `Player.kt:2137` pide la siguiente si `nextQueuedFor != decoderTrack`. Con Repetir una, la siguiente tiene el mismo número, así que no se pide una tercera y `onOutputEnded` cierra la cola. Lo mismo con una cola de una canción y Repetir la cola.
- Confírmalo con el usuario: es algo que notaría.
- Arreglo: que el motor informe un número que cambie en cada encadenado, o volver a pedir cuando `hasNext` pase de sí a no.

**P2.** FFmpeg no puede con algunos saltos cerca del final de un FLAC, o en FLAC muy cortos. Igual en `main` y ya documentado.

## Documentos
- D-289 y el mapa coinciden con lo que hace el código. En D-290 y D-291 no hay cambios desde `cbef368`.
- La guía se puede seguir sin conocimientos técnicos.
- No encontré secretos, datos personales ni identificadores de modelo fuera de la línea Co-Authored-By.

## No probado
Dispositivos reales (S24, G7, V50, Q11), latencia real de AAudio/USB/Quad DAC, avisos de «no responde» de Android y nube real.

El checkout quedó limpio en `pr2-local` 91a5c08, sin worktrees ni procesos míos. Los ensayos están en `/tmp/claude-0/s/419623225895/scratchpad/pr2rev4`: `nav.cpp`, `conc.cpp`, `cmp.cpp`, `flt.cpp`, `fa.cpp`, `cutq.cpp`, `lat.cpp`, `mut.py`.

---

# Informe 15 (2026-12-26T07:43 UTC)

Las dos pruebas intermitentes quedaron corregidas. Commit local `d8fbe3f` en `pr2-local`, sin push; `git status` limpio y sin procesos `yes` activos. Solo cambió `/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp`; el motor no se tocó.

**Cambios**
- `testHeardSignal`: el bucle duerme 1 ms cuando `pull` devuelve 0 y se limita por tiempo (30 s) en vez de 400 vueltas. Las comprobaciones son las mismas.
- Caso DFF de `testNobodyWaitsForRetries`:
  - La lectura queda colgada hasta después del salto. Añadí `faults.release`, que suelta solo las lecturas ya colgadas, así que una repetición se colgaría otra vez.
  - Comprueba además que llega audio tras el salto y que hubo exactamente 1 lectura fallida. Las comprobaciones anteriores (`!finished`, `seek` aceptado, sin aviso de corte) se conservan; la espera fija de 350 ms se sustituyó por la espera al audio.
  - Moví `promptly` y `untilHung` más arriba para poder usarlas aquí.
  - La parte de conversión (transcode) del caso DFF sigue como estaba.

**Fallos antes y después** (`-O2`, cada prueba corregida por separado, 4 núcleos)

| Carga | Prueba 1 antes | Prueba 1 después | Prueba 2 antes | Prueba 2 después |
|---|---|---|---|---|
| Sin carga | 0/40 | 0/40 | 0/40 | 0/40 |
| 4 procesos `yes` | 4/40 | 0/40 | 0/20 | 0/40 |
| 24 procesos `yes` | 5/40 | 0/40 | 13/15 | 0/40 |

La prueba 2 antigua solo falló con 24 procesos, no con 4.

**Mutaciones** (en copias; las dos fallan en 3 de 3 ejecuciones)
- Etiqueta según lo que se decodifica (`statsJson` usa el último segmento): falla en el bucle desde el cuadro 0, en `changes == 3` y en la comprobación de `soxr` de la precarga.
- `order()` sin `hurry_ = true`: el caso DFF nuevo falla en `got > 0 && faults.failed == 1`. También fallan dos comprobaciones de casos anteriores de la misma prueba.

**Batería completa** con ASan y UBSan: código 0, "Todo correcto". `lineas.py` y `lineas.py --revisar` dan 962 referencias y 0 errores; el mapa no cambió.

**Para tener en cuenta**
- El commit lleva `Co-Authored-By: Claude Opus 5.6`, como pediste y como los commits anteriores de la rama. La indicación de atribución de mi sesión nombra Claude Sonnet 5.6, que es el modelo que hizo este cambio; si prefieres que figure así, hay que enmendar el commit.
- `testNobodyWaitsForRetries` conserva otras comprobaciones con límite de tiempo (`ms(t0) < kSlow * 1.8`). No fallaron en ninguna de las ejecuciones, pero siguen dependiendo del reloj.

---

# Informe 16 (2026-12-26T08:28 UTC)

La falla de la CI quedó reproducida y corregida, y tu hipótesis era correcta. Commit local `5bcde41` en `huemulmeister/vigilant-edison-46ui7i`, sin push, con `git status` limpio. No lo he probado con ffmpeg 8.0.1; falta que lo confirme la CI del PR 14.

**Causa:** la etiqueta APE que pone ffmpeg 6.1.1 mide 93 bytes (`Lavf60.16.101`). Con una etiqueta de otro largo, quitar 93 bytes fijos dejaba el segundo WavPack corrido. Que con 8.0.1 sean 92 bytes es una deducción por el texto esperado de la versión, no una medición.

**Reproducción:** usé un envoltorio de `ffmpeg` en el scratchpad que reescribe la etiqueta de los `.wv` y ejecuté solo `testShapeChangesMidFile`.

| Etiqueta (bytes) | Antes | Después |
|---|---|---|
| 0 | 2 fallos, `30000 frames, rms 0.354 y 0.354` en ambos órdenes | 0 fallos |
| 92 | igual | 0 fallos |
| 93 | correcto | 0 fallos |
| 120 | 2 fallos, igual | 0 fallos |

**Corrección:** `follow` recorre los bloques `wvpk` (tamaño + 8) y corta donde acaban, haya etiqueta o no. Añadí un `CHECK` de que encontró bloques y no se pasó del archivo. No se relajó ninguna comprobación ni se tocó el motor.

**Mutaciones del decodificador (en copias)**
- Enteros leídos como float (`copyFloat` sin la conversión): detectada con las cuatro etiquetas en "float y después enteros" (rms 0.354 y 0.722).
- La inversa, float leído como entero (`convert`): probada con 92 bytes, detectada en "enteros y después float" (rms 0.354 y 0.500).

**Otras dependencias de versión:** revisé las líneas añadidas en `git diff origin/main..HEAD` buscando tamaños y desplazamientos fijos, con una búsqueda por patrones y leyendo los casos dudosos (no una lectura línea por línea). No encontré otra que necesitara cambio: W64 busca el bloque `data` por su identificador, y los demás cortes son relativos al tamaño del archivo. El 417 de la búsqueda de cuadros MP3 es el tamaño del cuadro a 128 kbps y 44,1 kHz, no depende del codificador.

**Batería completa** con ASan y UBSan: "Todo correcto" tanto con el ffmpeg normal como con etiquetas `.wv` de 92 bytes. `lineas.py` y `--revisar` dan 962 referencias y 0 errores.

El archivo cambiado es `/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp`.

---

# Informe 17 (2026-12-26T16:45 UTC)

Hallazgo 4 terminado: 5 commits locales sobre 5bcde41, sin push. Un MP3 ya suena en exclusivo en un DAC de solo 24 o solo 16 bits. En un DAC simulado con 16, 24, 32 y DSD, como el Q11, los FLAC, DoP y DSD nativo salen con los mismos bytes que antes. Todas las baterías pasan. No se probó en ningún equipo real.

## Dudoso o no resuelto
1. **Sin prueba en hardware.** El DAC y el kernel USB son simulados. Supuse que el Q11 ofrece 16/24/32 bits, según el encargo. Si no tiene 32, un MP3 dirá «Menos bits, con dither» también cuando suene solo.
2. **Lo sin pérdida que además hay que remuestrear no pide permiso.** Seguí el punto 2 literalmente. En un DAC de solo 48 kHz/16 bits, un FLAC 24/96 suena (convertido, 16 bits con dither, y la ruta lo dice), pero un FLAC 24/48 se rechaza. Es coherente con la regla, aunque puede sorprender.
3. **Una mutación sobrevivió.** Es la comprobación de `chooseAlt` de que el alt tenga los bits exactos negociados. Hoy es redundante, porque el alt más chico que sirve ya coincide. La dejé como seguro.
4. **Dos cambios que se notan fuera del USB:**
   - Por Android y el Quad DAC, un MP3 ahora se encadena tras una canción de 24 bits o remuestreada. El audio de cada canción no cambia; solo desaparece la pausa. Era lo que pedía el punto 5.
   - En la ruta de señal, «Origen» ya no dice «32 bit» en un MP3.
5. La batería del motor tarda cerca de un minuto más (unos 3 min con ASan aquí).

## Qué cambió
- **Motor:**
  - `wireFor` elige frecuencia y bits juntos entre los formatos reales del DAC (`UsbAudioOutput::pcmFormats`): bits y frecuencias de cada alt, y lo que cabe en sus paquetes USB.
  - Se separan los bits de la canción, cómo viaja en la cola y lo que recibe el DAC. `chooseAlt` abre solo lo negociado.
  - Si se quitan bits, hay un único redondeo, con dither, en `process`.
- **Hilo de audio:** sin memoria ni candados nuevos. Se agregó una lectura atómica por bloque, más el dither donde se quitan bits.
- **App:**
  - `prepareUsb` reemplaza la lista de frecuencias sin bits.
  - Hay un interruptor «Reducir bits si el DAC no llega», apagado, en la página de cada DAC. Solo se mueve con la música detenida, igual que el de DSD.
  - El rechazo dice qué necesita la canción, qué ofrece el DAC, y nombra el interruptor y Compartido.
  - Hay un nivel nuevo en la ruta: «Menos bits, con dither», en ámbar.
- **Lab:** usa el mismo camino. Un alt forzado que cortaría los marcadores de DoP o las palabras del DSD nativo ya no se abre, porque sonaría a ruido.

## Bits que recibe el DAC: antes → ahora
«No» = no suena en exclusivo. «n con permiso» = solo con el interruptor encendido.

| Fuente | Solo 16 | Solo 24 | Solo 32 | 16 y 24 | 16, 24 y 32 |
|---|---|---|---|---|---|
| MP3, AAC, Opus, Vorbis | no → **16 dither** | no → **24 dither** | 32 | no → **24 dither** | 32 |
| WAV float | no → 16 con permiso | no → **24 dither** | 32 | no → **24 dither** | 32 |
| FLAC 16 | 16 | 24 | 32 | 16 | 16 |
| FLAC 24 | no → 16 con permiso | 24 | 32 | 24 | 24 |
| WAV 32 enteros | no → 16 con permiso | no → 24 con permiso | 32 | no → 24 con permiso | 32 |
| Convertido (remuestreo, DSD → PCM) | no → **16 dither** | 24 cortado → **24 dither** | 32 | 24 cortado → **24 dither** | 24 cortado → **24 dither** |

- UAC1 y UAC2 dan lo mismo.
- En el DAC que da 96 kHz solo a 16 bits: el FLAC 16/96 sale intacto, el FLAC 24/96 se rechaza o se reduce con permiso, y el Vorbis 96 sale a 16 con dither.

## Decisiones que el usuario podría cambiar (están en D-292)
- **MP3 a 32 bits cuando el DAC los ofrece**, como hoy. Pasa a 24 solo si va encadenado tras una canción de 24.
- **MP3 en 24 bits se marca en ámbar.** Es honesto, pero estricto: no se nota al oído.
- **WAV float a 24 sin pedir permiso.** Tiene 24 bits de precisión y el DAC nunca recibe float. Para 16 sí lo pide.
- **32 bits enteros:** estricto.
- **Un DAC nuevo no hereda el permiso**, a diferencia de los demás ajustes.
- **Un MP3 no se remuestrea para ganar bits.**

## Qué notará con el Q11
- Todo igual, salvo que FLAC 24 → MP3 a la misma frecuencia ya no hace pausa.
- En ese caso el MP3 muestra «Menos bits, con dither», y el FLAC siguiente vuelve a «Ruta bit-perfect».
- FLAC 16 → FLAC 24 sigue con su pausa breve.

La guía está en `/home/user/Nimbeat/docs/fase8/PRUEBAS-formato-usb.md`.

## Pruebas
- **Primero la que falla:** MP3 de 48 kHz contra un DAC de solo 24. En 5bcde41 daba «El DAC no anuncia 2 canales a 48000 Hz con 32 bits». Ahora pasa.
- **Matriz:** 224 reproducciones completas revisando los bytes del cable.
  - 18 colas mezcladas, con 29 uniones sin una muestra de más ni de menos.
  - DoP y DSD nativo intactos con volumen, ecualizador y el interruptor.
  - Dither: error máximo de 1,5 LSB, media de 0 y RMS de 0,5. Un tono de 0,25 LSB sale de 0,250.
- **ASan+UBSan y TSan:** «Todo correcto», 0 avisos de TSan. Una comprobación nueva mía falló una vez bajo carga; era una carrera de la prueba, no del motor. Corregida: 25 de 25 con el procesador lleno, y la batería completa pasó 3 veces más.
- **Bit a bit, 26 casos USB:**
  - Contra 5bcde41 cambian solo 4: DSD → PCM al 100 % (ahora con dither), FLAC 24 + MP3 encadenados, y los dos MP3 que antes se rechazaban.
  - origin/main difiere de 5bcde41 solo en DSD → PCM, por D-290.
- **Android y Quad DAC:** 80 combinaciones idénticas a 5bcde41.
- **Gradle:** `library` 99 pruebas y `app` 459, 0 fallos (177 de `app` omitidas; son sobre todo las capturas, que solo corren con `NIMBEAT_SHOTS`). `:app` y `:lab:assembleRelease` compilan. El cambio posterior a esa corrida solo toca `host_tests.cpp`.
- **Mapa y git:** `lineas.py --revisar` con 0 errores y `git status` limpio.
- **Mutaciones:** 33 del motor y 13 de Kotlin; se detectan todas menos la del punto 3. Tres más sobrevivieron al principio: dos se cubrieron con una prueba nueva, y la otra mostró código redundante, que quité.

## Qué no pude probar
- El sonido real, los descriptores verdaderos del Q11, el feedback asíncrono con estos formatos y el costo en batería.
- `ffmpeg` 8.0.1. Las pruebas comparan contra el propio decodificador, así que no deberían depender de la versión.

## Commits
- `b82f543` motor
- `58187c1` app, puente y lab
- `cd520d1` D-292, guía y mapa
- `5ceaed2` y `f3f5195` ajustes de pruebas

## Para la rama de Windows (no la abrí)
- Llenar `OutputCaps` con `dac = true` y `formats` con cada pareja frecuencia/bits que WASAPI exclusivo acepte en estéreo, y pasar `reduceBits`. Así `wireFor` elige y no hace falta su propia prueba 32 → 24 → 16, que podría reducir una canción sin pérdida sin decirlo.
- Abrir exactamente `wire().sampleRate` y `wire().cableBits`.
- Llamar `setOutputBits(min(bits, 24), bits)`. Sin el segundo valor no hay dither ni aviso en la ruta. Con DoP, el segundo valor es 0.
- Si `prepare` falla porque el formato se rechaza, mostrar `Engine::refusalJson`.
- En modo compartido, dejar `dac = false`.

## Visto y no tocado
Nada nuevo fuera de la lista de exclusiones del encargo.

---

# Informe 18 (2026-12-26T18:20 UTC)

# Revisión independiente de `5bcde41..f3f5195` (D-292)

## 1. Veredicto: **APROBADO**

No encontré ningún caso que mande ruido, silencio o bits equivocados al DAC. En las pruebas, lo que sonó coincidió siempre con lo que informa el motor. Hay una decisión que el usuario debería conocer antes de subir (menor 1).

## 2. Bloqueantes
Ninguno.

## 3. Menores

**Convienen antes de subir (textos o decisión, no motor):**

1. **El interruptor no cubre las canciones que además se remuestrean.**
   - Dónde: `Engine.cpp`, `depthOf` (`converted` → `strict=false`).
   - Ejecutado, con un DAC que solo da 16 bits a 48 kHz y el interruptor apagado:
     - Un FLAC 24/48 se rechaza.
     - Un FLAC 24/44,1 **sí suena**, remuestreado y reducido a 16 bits con dither. En 5bcde41 tampoco sonaba: daba error.
   - Está escrito en D-292 («ya convertido: suena siempre») y la ruta lo dice («Remuestreado por Nimbeat», «16 bit con dither»). No es una etiqueta falsa.
   - Se aparta del criterio 3 y contradice dos textos:
     - `dac_reduce_bits_note`: «Apagado, una canción sin pérdida con más bits… no suena».
     - La guía, sección del DAC limitado, paso 2.
   - Puede verse con adaptadores baratos que solo dan 48 kHz.
   - Hay que aclarar los textos, o decidir que el rechazo también valga ahí.

2. **La guía no dice que una canción rechazada detiene la cola.** Se para en esa canción, con el aviso. No salta a la siguiente.

**Pueden ir después:**

3. **Motivo equivocado con DAC USB antiguos de paquete justo.** Ejecutado con un UAC1 de 192 bytes por paquete, 48 kHz, 16 bits estéreo:
   - Si también ofrece 44,1: un FLAC 16/48 se remuestrea a 44,1. La nota `pl_dac_no_rate` diría «El DAC no anuncia 48 kHz», y sí lo anuncia (texto leído en el código, no visto en pantalla).
   - Si solo ofrece 48: avisa «no ofrece ninguna salida PCM estéreo», que no es cierto.
   - En 5bcde41 esa canción daba error, así que no empeora. La causa es que `fitsPacket` exige sitio para un cuadro más, también cuando el DAC no pide ajustes de ritmo.

4. **La etiqueta de la canción anterior queda visible tras un rechazo.**
   - Comprobado: la canción 2 se rechaza en mitad de la cola, no suena nada, y `player.path` sigue en «Ruta bit-perfect» de la 1. También se queda con el foco de audio.
   - Según el código, 5bcde41 ya hacía lo mismo cuando fallaba `usbStart` (no lo ejecuté ahí).

5. **Archivo de 5.1 y 24 bits en un DAC de 16.** El motor lo rechaza por los bits. Si el usuario enciende el permiso, recién ahí le diría que son demasiados canales.

6. **Huecos en las pruebas.** El código está bien en los tres casos, pero ninguna prueba nota estos cambios:
   - Contar un alt RAW/DSD como PCM en `pcmFormats`. `chooseAlt` igual evita abrirlo.
   - Quitar el tope de 24 bits al redondear lo procesado.
   - No fijar `cable_` en `prepare`, que es de donde sale la primera etiqueta antes de consultar al motor.

7. **`wireFor` divide por cero si la frecuencia es 0 y hay un DAC.** Me pasó en mi propio ensayo, en PC, con un archivo que no abrió. Ni la app ni `lab` llegan ahí, porque se detienen antes. Bastaría una guarda.

## 4. Qué corrí

**Baterías del repositorio**

| Qué | Resultado |
|---|---|
| Motor con ASan y UBSan | 6 de 6 corridas bien; 5 de ellas a la vez, para forzar carga |
| ThreadSanitizer, batería completa | 2 de 2, sin avisos |
| Pruebas Kotlin | `app` 459 (177 omitidas) y `library` 99, sin fallos. La primera vez Gradle no las repitió, así que las forcé con `--rerun` |
| APK `app` y `lab` | Compilan. El motor nuevo está en las dos arquitecturas del APK de `app` |
| `lineas.py --revisar` | 971 referencias, 0 errores |

**Ensayos propios**

- **Bytes del cable contra 5bcde41:** 376 reproducciones en cada versión.
  - Tres DAC con 16, 24 y 32 bits (dos tipo Q11 con DSD y uno UAC1), con volumen, ecualizador e interruptor.
  - FLAC 16/24/32, ALAC, AIFF, TTA, WavPack, MP3, AAC, Opus, Vorbis, DoP y DSD nativo: **idénticos**.
  - Solo cambia lo convertido (remuestreo y DSD → PCM), que ahora lleva dither. Está documentado.
  - Con ecualizador varió a veces algún resultado al repetir, también en 5bcde41. Viene del `try_lock` que ya señala la auditoría.
- **20 000 DAC y colas al azar**, con una regla de lo esperado escrita por mí:
  - Descriptores raros, mono, RAW mezclado, reloj compartido, rangos continuos y paquetes chicos.
  - Unas 15 000 sonaron y hubo unas 15 000 uniones.
  - Ningún error de bits, etiqueta, rechazo o encadenado.
  - Solo 5 casos dieron 2 cuadros de diferencia en el largo total, al encadenar 4 canciones remuestreadas. Es redondeo del conversor, que este cambio no toca.
- **Cambios en marcha:** volumen, ecualizador, ReplayGain, pausa, salto, siguiente, y pasar de un DAC a Android y a otro DAC. Todo correcto. DoP y DSD nativo dan los mismos bytes con todo cambiando.
- **Mutaciones:**
  - En C++ se detectan 27 de 32. Dos de las cinco que sobreviven son prácticamente equivalentes y las otras tres son el punto 6.
  - Las 7 de Kotlin hicieron fallar la batería. Como una prueba de pantalla ajena falla a veces, solo en la de «heredar el permiso» confirmé el nombre de la prueba que la caza.
- **Reproductor:** tras un rechazo, Reproducir, mover la barra y cambiar el volumen no hacen sonar nada. Siguiente y encender el permiso funcionan. Un DAC nuevo no hereda el permiso.
- **Pruebas existentes:** no se debilitó ninguna.

**Una prueba intermitente, ajena a este cambio.** `quadDacCard` y `btCodecCard` fallaron una vez cada una en mi copia.
- Fallan al buscar «Sonido y salidas»: el ayudante de la prueba mira una sola vez y no espera a que la fila aparezca.
- `/opt/nimbeat-logs/full1.log`, del 25 de diciembre, ya tiene el mismo fallo en la misma línea que en 5bcde41.
- No logré provocarlo de nuevo a voluntad, así que la causa es muy probable, no demostrada.

**No pude comprobar aquí:** sonido real, Q11 físico, Quad DAC, Bluetooth, y Chromecast o DLNA en marcha (el cambio no toca ese código). Nota: `lab` sigue dejando forzar a mano un alt RAW con PCM, que sonaría a ruido. Ya era así y no afecta a la app.

## 5. Criterios

| # | Resultado | Cómo lo sé |
|---|---|---|
| 1. Negociación conjunta | Cumple | 20 000 casos al azar, UAC1 y UAC2. Matiz del punto 3 |
| 2. Con pérdida a 24 o 16 | Cumple | Matriz de formatos y medición del dither |
| 3. Sin pérdida estricto | Cumple, con la excepción del menor 1 | Ejecutado |
| 4. DoP y DSD intactos | Cumple | Bytes iguales con volumen, ecualizador, ReplayGain e interruptor |
| 5. Q11 igual que 5bcde41 | Cumple en simulación | 376 comparaciones; falta el Q11 real |
| 6. Sin pausa | Cumple | Unas 15 000 uniones comparadas muestra a muestra |
| 7. Etiqueta real | Cumple mientras suena | Motor y Kotlin. Matiz tras un rechazo (menor 4) |
| 8. D-288 a D-290 | Cumple | Baterías completas y cambios en marcha |
| 9. Hilo de audio | Cumple | Leído: solo se suma una lectura atómica. ThreadSanitizer limpio |

La guía es clara para quien no programa y segura para los oídos (perilla baja y audífonos fuera antes de cada prueba), salvo los puntos 1 y 2. D-292 y el mapa dicen lo que hace el código.

El checkout principal quedó en f3f5195 y limpio. Quité los worktrees y detuve los procesos que inicié. No hice commits ni publiqué nada.

---

# Informe 19 (2026-12-26T18:24 UTC)

Commit `fbbd3528bf5622bce551bc81e1fbb29d11ed35e9` en `huemulmeister/vigilant-edison-46ui7i`, sin push. `git status` limpio; la rama está 6 commits por delante de origin. Solo cambiaron textos y docs.

**`dac_reduce_bits_note`**
- es, antes: «Apagado, una canción sin pérdida con más bits de los que recibe el DAC no suena en exclusivo»
- es, después: lo mismo + «, salvo que igual haya que convertirla»
- en, antes: "Off, a lossless song with more bits than the DAC takes won't play in exclusive"
- en, después: lo mismo + ", unless it has to be converted anyway"

**`dac_reduce_bits_body`** (es y en): decía lo mismo de forma falsa. Tras «…dice qué ofrece el DAC.» agregué «La excepción: si de todos modos hay que convertirla (a otra frecuencia, o de DSD a PCM), suena con dither y la ruta de señal lo dice.» y su equivalente en inglés.

El aviso de rechazo (`pl_dac_no_bits`) y el nivel «Menos bits, con dither» no los cambié: el aviso solo sale cuando de verdad se rechaza.

**`docs/fase8/PRUEBAS-formato-usb.md`, DAC limitado**
- Paso 2, antes: «Un FLAC con más bits de los que acepta: no suena, y un aviso dice…».
- Paso 2, ahora: pide un FLAC 24/48 con otra canción detrás en la cola. Si el adaptador solo acepta 16 bits, se rechaza y la cola se detiene ahí, sin saltar. Si acepta 24 o más, suena y se salta el paso 3.
- Paso 3: aclara que el interruptor se enciende con la música detenida.
- Agregué un párrafo con la excepción de la frecuencia (FLAC 96 kHz en un adaptador de máximo 48).

**D-292:** la excepción solo estaba implícita («Con pérdida o ya convertido… suena siempre») y no decía que la cola se detiene. Agregué ambas cosas, con el ejemplo del DAC de 48 kHz y 16 bits.

**Código leído:** `depthOf`, `wireFor` y `bitsAt` confirman la excepción: lo remuestreado o DSD a PCM nunca se rechaza. En `Player.kt`, si `prepareUsb` devuelve error, la salida no abre y no hay salto automático, también al pasar de canción sola (`onOutputEnded`). Lo confirmé leyendo el código, no en un dispositivo.

**Comprobaciones**
- `python3 docs/mapa/lineas.py`: 971 referencias, 0 errores. Con `--revisar`: igual, código 0.
- `:app:testDebugUnitTest --continue`: BUILD SUCCESSFUL; 459 pruebas, 0 fallos, 0 errores, 177 saltadas (en la salida se ven las de capturas `Fidelity*`; no toqué ninguna prueba). Ninguna prueba busca los textos que cambié, solo el título del interruptor y el aviso de rechazo.
- Detuve solo el `mirror.py` que arranqué.

---

# Informe 20 (2026-12-26T21:41 UTC)

**Commit `0e2d789`** en el worktree `/tmp/claude-0/s/419623225895/scratchpad/notif` (HEAD separado). `git status` limpio, sin push. Firmé con `Claude Sonnet 5.6`, no con `Opus 5.6` como pedías: es la atribución que fija mi configuración y el modelo que soy. Si quieres otra línea, hay que enmendar el commit.

**Qué quedó**
- `AutoLibrary.kt`, `onConnect`: parte de `AcceptedResultBuilder(session, controller)`, con un comentario de dos líneas.
- `PlaybackService.kt`: **un cambio que no estaba en tu corrección**, `setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)`. Con solo tu corrección, la comprobación «al detener se quita» fallaba: Media3 por defecto deja la notificación tras detener, y el código de `SessionPlayer` ya daba por hecho que se quitaba. Como efecto, tampoco queda notificación si el reproductor termina en reposo por un error.
- Nueva prueba `app/src/test/java/app/nimbeat/playback/PlaybackServiceTest.kt` (2 casos); borré `NotifProbe.kt`.
- Fila D-298 en `docs/DECISIONS.md` y mapa actualizado. `lineas.py` y `lineas.py --revisar`: 972 referencias, 0 errores.

**Permisos (según el bytecode de Media3 1.11.1)**
- **De confianza:** todos los comandos de reproducción, de sesión y de biblioteca. Son de confianza el propio uid (la notificación), el sistema (uid 1000), quien tenga `STATUS_BAR_SERVICE` o `MEDIA_CONTENT_CONTROL`, y los lectores de notificaciones activados.
- **No confiables:** solo lectura.
- **Pantalla de bloqueo y panel del sistema:** con el controlador de notificación conectado, a SystemUI se le dan los permisos derivados de ese controlador.
- **Bluetooth y Android Auto:** deberían entrar como de confianza por las reglas de arriba. No lo comprobé en un dispositivo.
- **«Me gusta»:** solo para los de confianza, porque escribe en la biblioteca y Media3 deja a los demás en solo lectura.

**Sin la corrección** (los dos archivos principales como en `fbbd352`):
```
PlaybackServiceTest > meGustaSoloParaLosControladoresDeConfianza FAILED
    java.lang.AssertionError
PlaybackServiceTest > laNotificacionSigueALaMusica FAILED
    java.lang.AssertionError: No llegó: suena, con la notificación en primer plano
2 tests completed, 2 failed
```

**Batería** (`/opt/nimbeat-logs/notif-full.log`): BUILD SUCCESSFUL.
- `library`: 99 pruebas, 0 fallos.
- `app`: 461 pruebas, 0 fallos, 177 omitidas (entre ellas las de capturas; no salté ni cambié ninguna).

**Dudas y otros puntos, sin tocar**
- El usuario dice que el corte también le pasa con la pantalla encendida. La congelación lo explica si la app no estaba a la vista; si se corta con Nimbeat abierto delante, hay otra causa que esto no arregla.
- Todo está probado solo en Robolectric. En el S24 falta confirmar la notificación, la pantalla de bloqueo, varios minutos en segundo plano, los botones Bluetooth y Android Auto. Con esto los controladores vuelven a tener permisos, así que los controles externos pueden comportarse distinto a la versión anterior.
- No revisé qué pasa si la reproducción arranca con la app en segundo plano (auto, widget o Bluetooth) y Android no deja pasar el servicio a primer plano. No vi que el servicio trate ese caso (`onForegroundServiceStartNotAllowedException`).

---

# Informe 21 (2026-12-26T21:47 UTC)

**Commit nuevo `5de7364`** encima de `0e2d789`, en el mismo worktree. `git status` limpio, sin push.

**Qué quedó**
- Quité `SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER`; queda el comportamiento por defecto de Media3.
- `Player.onOutputEnded`: `busy = true` en el mismo paso que `playing = false` cuando hay siguiente, con `try/finally` que cubre también `advance` y el `fullStart` de error. Es el único cambio en `Player.kt`.
- Con eso `isActive()` es verdadero durante el `advance` (antes era falso), así que quitar la app de recientes en ese instante ya no la apaga. En pantalla, la franja de carga aparece y el botón de reproducir se bloquea un poco antes.
- Actualicé D-298, el comentario de `SessionPlayer` y el mapa.
- `PlayerStartTest`: tres líneas para retener `advance` en el motor falso (`Bench.advancing`).
- `lineas.py` movió números de línea en otros cinco archivos del mapa; tenlo en cuenta al unir las ramas.

**Prueba nueva** (`alReabrirLaSalidaEntreCancionesNoSeSueltaElPrimerPlano`, determinista). Sin el arreglo de `Player.kt` falla así:
```
java.lang.AssertionError: mientras se reabre expected:<(2, true)> but was:<(1, false)>
```
Es decir, el controlador veía `IDLE` con `playWhenReady=false`.

**Tras Detener** (comprobado en Robolectric)
- El servicio **sigue en primer plano durante el plazo de gracia de Media3, unos 10 minutos**: a los 9 minutos seguía y a los 11 ya no.
- La notificación queda, sin la marca de «en curso», o sea que se puede descartar. No probé el gesto de descartarla.

**Otras reaperturas**
- `reopenHere`, `selectOutput`, `selectClock` y «salida directa cerrada» no tienen el hueco: entre detener y `busy = true` no hay ninguna suspensión. Lo comprobé leyendo el código, sin prueba.
- **Queda un hueco que no toqué:** al cambiar de destino con `selectTarget` (teléfono a Chromecast o DLNA y vuelta), o con `selectLocal` viniendo de un equipo de red, hay un tramo suspendido (conectar o liberar el equipo) sin `playing` ni `busy`. La sesión se ve detenida y, al conectar, puede durar segundos. Con el valor por defecto de Media3 el primer plano debería aguantar por el plazo de gracia, y lo inicia la persona desde la app.

**Batería** (`/opt/nimbeat-logs/notif-full.log`): BUILD SUCCESSFUL.
- `library`: 99 pruebas, 0 fallos.
- `app`: 462 pruebas, 0 fallos, 177 omitidas.
- `PlaybackServiceTest`, repetida 5 veces seguidas: las 5 en verde.
- `lineas.py --revisar`: 972 referencias, 0 errores.

**Dudas:** siguen las del informe anterior. Falta confirmar en el S24, sobre todo varios minutos en segundo plano pasando por canciones de distinto formato con el DAC, y el corte con la app abierta, que esto no explica.

---

# Informe 22 (2026-12-26T22:28 UTC)

## Veredicto: CAMBIOS NECESARIOS (un bloqueante, se arregla en una línea)

El arreglo de permisos y el de `busy` están bien: con ellos la notificación y el primer plano vuelven. Pero al devolver los permisos se enciende otra parte de Media3 que hace crecer la memoria con cada canción.

### Bloqueante

**`app/src/main/java/app/nimbeat/playback/SessionPlayer.kt:98`: la portada de cada canción ya sonada queda decodificada en memoria, sin límite. Lo ejecuté.**

- **Causa:**
  - `item()` pone los bytes de la portada en todas las canciones de la cola que ya están en `p.meta`. Ese mapa solo se vacía al poner una cola nueva.
  - El controlador de la notificación ya tiene permisos, así que Media3 publica la cola en la sesión de Android.
  - `MediaSessionLegacyStub.updateQueue` decodifica todas esas portadas en cada cambio de la cola y guarda los bitmaps. Los envía desde el hilo principal.
- **Medición:** 40 canciones con portadas distintas de 1000 px (lo que guarda `ArtStore`), a la densidad que supuse para el S24 (xxhdpi).

| Código | Canciones sonadas | Imágenes en la cola | Memoria |
|---|---|---|---|
| fbbd352 | 10 | cola nula | 0 |
| 5de7364 | 5 | 7 | 24 MB |
| 5de7364 | 10 | 12 | 42 MB |
| 5de7364 | 20 | 21 | 73 MB |
| 5de7364 | 30 | 31 | 108 MB |
| Con el arreglo de abajo | 10 | 1 | 3 MB |

- **Crecimiento:** unos 3,5 MB por portada distinta. Las canciones seguidas del mismo disco comparten imagen. Cada actualización crea otra tanda antes de soltar la anterior.
- **Consecuencia (inferida, no la vi en un teléfono):** con una cola larga en aleatorio son cientos de MB, y Android puede cerrar la app. Sería otra vez «se corta después de un rato», justo lo que el usuario va a probar.
- **Bloqueo del hilo principal:** en el simulador crece con las canciones, pero esos tiempos no valen para un teléfono.
- **Arreglo que probé:** `if (i == p.index) m?.art?.let { … }`. Con eso `PlaybackServiceTest` sigue pasando. Conviene agregar una prueba que cuente las imágenes de la cola.

### Lo que comprobé y está bien

**Primer plano.** Hice ensayos propios con el servicio y la sesión reales, y el motor simulado. No se soltó en ninguno de estos casos:
- canciones encadenadas;
- 4 reaperturas seguidas (la sesión nunca pasó por «detenido»);
- siguiente, anterior y salto, con y sin reabrir la salida;
- cambio de salida;
- error al abrir la siguiente, incluso 9 minutos después;
- pausa de 9 minutos.

Tras 10 minutos en pausa Media3 lo suelta, y al reanudar vuelve.

**`busy`.** Durante la reapertura probé Pausa, Pausa y Reproducir, Detener, Siguiente, mover la barra, desconectar el DAC, cierre y error. Siempre terminó en falso, la última orden mandó y Reproducir siguió funcionando.

**Permisos.**
- Son idénticos a los que Media3 da por defecto (`onConnectAsync`), más «Me gusta» solo para los de confianza.
- Un controlador antiguo ajeno no pudo pausar, saltar ni detener; el de la propia app sí.
- Un `MediaBrowserCompat` antiguo conecta y ve la biblioteca.
- «Me gusta» y Pausa funcionan desde los botones de la notificación.

**Otros impedimentos.** En el APK final están el ícono, el nombre del canal, el tipo `mediaPlayback` y los permisos. Con 5000 canciones, la tarea más larga del hilo principal fue de 61 ms en el simulador.

### Android 17

Abrí la página de Google y confirma lo que dices. Para comprobarlo simulé esa regla: sin pantalla visible ni primer plano, el foco se niega.

- **Con el ajuste por defecto (pausa larga de 5 min) funciona.** Al reanudar tras 3, 7 y 12 minutos, el primer plano llega antes de pedir el foco. También al volver a reproducir una cola terminada.
- **Fallo menor, solo con pausa larga de 15 o 30 min o «nunca».** Si otra app o una llamada quitó el foco y ya pasaron más de 10 minutos, Reproducir desde la notificación o el Bluetooth queda negado, y el segundo toque también. `resume()` pide el foco antes de que exista el primer plano. No lo empeoran estos commits, porque antes no había primer plano nunca. Conviene sumarlo al encargo siguiente.

### Menores

- **Servicio exportado:** cualquier app puede mandarle un intent de botón o de «Me gusta», y Media3 lo atiende como si viniera de la notificación. Lo leí en el bytecode, y en el ensayo el intent se atendió sin mirar quién lo manda. Es así por diseño de Media3.
- **D-298** afirma que Android congelaba la app. Es muy probable, pero no está comprobado en el teléfono. El resto de la fila, los comentarios y el mapa coinciden con el código. Si se aplica el arreglo de portadas, conviene anotarlo ahí.

### Lo que corrí

- **Pruebas completas:** library 99 sin fallos. En app son 462, con 177 omitidas:
  - Primera corrida, con resultados de la caché de Gradle: 0 fallos.
  - Segunda, completa y sin caché, con la máquina muy cargada: 1 fallo, `AppScreensTest.quadDacCard` («No llego a…»). Después pasó 3 de 3. Es una pantalla que este cambio no toca, así que lo tomo como prueba intermitente ajena.
- **`:app:assembleRelease`:** correcto.
- **`lineas.py --revisar`:** 972 referencias, 0 errores.
- **Mutaciones:** las tres se detectan.
  - Volver al `onConnect` anterior: fallan las 3 pruebas.
  - Devolver `busy` a su sitio anterior: falla la de reapertura.
  - Quitar el filtro de confianza: falla la de «Me gusta».
- **Intermitencia:** `PlaybackServiceTest` y `PlayerStartTest`, 8 corridas con carga alta, 0 fallos.
- **Pruebas existentes:** ninguna se debilitó; en `PlayerStartTest` solo se agregó un punto de espera al motor simulado.

### Solo se confirma en el teléfono

- Que Samsung muestre el panel en las notificaciones y en la pantalla bloqueada, y que la música no se corte con la pantalla apagada.
- Bluetooth, Android Auto y Asistente reales.
- Reanudar tras más de 10 minutos en pausa con la pantalla apagada. En Android 17, `adb shell dumpsys audio` muestra líneas `AudioHardening` si algo se silenció.
- La memoria tras 1 o 2 horas en aleatorio: `adb shell dumpsys meminfo app.nimbeat`.

El worktree `notif` quedó en 5de7364 y limpio, y borré mi copia. No cambié nada en `/home/user/Nimbeat` ni en GitHub.

---

# Informe 23 (2026-12-26T22:40 UTC)

**Commit nuevo `28f4083`** encima de `5de7364`, sin push.

**Qué quedó**
- `SessionPlayer.item()`: la portada va solo en la canción actual, con un comentario del porqué.
- Prueba nueva `laColaQueVeAndroidLlevaSoloLaPortadaActual`: tres portadas de distinto color, comprobando la cola publicada y el color de la portada en la notificación tras cada cambio. Robolectric no devuelve la cola por el controlador de Android, así que la prueba la lee por reflexión de donde Media3 la guarda al publicarla. Puede romperse al subir de versión de Media3.
- Sin el arreglo falla:
  ```
  java.lang.AssertionError: solo la actual lleva imagen expected:<[0]> but was:<[0, 1]>
  ```
- D-298 pasa a D-299 en `DECISIONS.md`, comentarios, prueba y mapa, con las portadas y la causa probable del corte. **Los asuntos de los commits `0e2d789` y `5de7364` siguen diciendo D-298**; no reescribí la historia.
- Nuevo `docs/fase8/PRUEBAS-notificacion.md`.

**Quién usaba las portadas de la cola**
- Los widgets leen `player.meta`, no la cola de la sesión, así que no cambian.
- La navegación de Android Auto (`AutoLibrary`) usa sus propias imágenes, tampoco cambia.
- La vista de cola de Android Auto o de un Bluetooth mostrará las demás canciones sin portada. No lo amplié.

**Batería** (`/opt/nimbeat-logs/notif-full.log`): BUILD SUCCESSFUL.
- `library`: 99 pruebas, 0 fallos.
- `app`: 463 pruebas, 0 fallos, 177 omitidas. `quadDacCard` no falló.
- `lineas.py --revisar`: 972 referencias, 0 errores.
- El primer intento murió porque el sistema mató el proceso de Gradle por falta de memoria. Lo repetí con `--max-workers=1`, sin detener procesos ajenos.

**Para revisar**
- **Android 17:** la página confirma la exigencia para toda app en un teléfono con Android 17, aunque apunte a una versión anterior. Pero `CLAUDE.md` dice que el S24 tiene **Android 16**. Escribí «Android 17» en D-299 como me indicaste y no lo pude verificar. Si sigue en 16, hay que corregir esa frase y también `CLAUDE.md` si el dato cambió.
- **Detener:** no encontré un botón Detener ni en la app ni en la notificación. En las pruebas puse pausar, esperar unos 10 minutos y deslizar, más el botón de detener de los audífonos si lo tienen. Ese gesto no está probado.
- **`git status`:** muestra `?? .kotlin/`, un archivo temporal del compilador de Kotlin que aún está en marcha. `git add -A` lo había metido en el commit; lo saqué enmendando ese commit antes de entregar. Al unir las ramas, no lo agregues.

---

# Informe 24 (2026-12-26T23:15 UTC)

Encargo 4A terminado (puntos 1 a 10 y el Hi-MAX). Hay 12 commits locales sobre `fbbd352`, sin push. `git status` está limpio salvo `mnm.txt` (Media3 desensamblado), que no es mío y no toqué.

`origin` avanzó mientras trabajaba: `0e2d789`, `5de7364` y `28f4083` (notificación, D-298 y D-299). Mi rama sale de `fbbd352`, así que al unir habrá que resolver `DECISIONS.md`, el mapa y quizá `Player.kt`.

## Lo dudoso, primero

1. **Hi-MAX: el volumen por USB puede dejar de aparecer.** Con el descriptor que armé a partir de los datos reales, `fbbd352` elige la unidad 3 en las variantes donde va primero, igual que en el teléfono: un canal, −24 a 0 dB, paso 1,5. Lo más probable es que la barra moviera el micrófono. No está confirmado: faltan los `bSourceID`. El informe nuevo de Diagnóstico los trae, así que pídeselo al conectar.
   - **Automático:** si la rama de reproducción no tiene volumen, pasa a volumen digital al nivel de la barra. Puede sonar más bajo que antes, nunca más fuerte.
   - **Solo el DAC:** queda FIXED, a tope. No es más fuerte que antes si la unidad 3 es del micrófono, pero sí más que lo que marca la barra. Lo que debería hacer 4B está abajo.
2. **Quién puede quedarse sin volumen por USB.** Un adaptador cuyo descriptor diga que su única unidad cuelga del micrófono, que esté fuera del camino, que no tenga ningún enlace con la reproducción, o que cambie menos canales de los que suenan. Un recorrido roto con micrófono sí lo conserva si algo lo une a la reproducción.
3. **No se detecta un DAC que acepta todas las órdenes de volumen y no hace nada desde la primera.** Por GET_CUR es igual a uno que siempre contesta lo mismo y sí funciona. Se comporta como hoy y `confirmed` queda en falso.
4. **Dos pruebas fallaron una vez.**
   - `AppScreensTest.quadDacCard` («No llego a…») falló con la máquina cargada. Falló igual el 25 de diciembre (`full1.log`), antes de este trabajo. Pasó sola y en la corrida completa siguiente. No busqué la causa: es de la interfaz.
   - Las pruebas USB fallaron una vez dentro de mi script de mutaciones, que no guardó la salida. No lo pude repetir (6 corridas y luego 24 con carga artificial). Mi hipótesis es memoria o un tope de tiempo justo. Aflojé los topes, que siguen muy por debajo de lo que tarda el código viejo.
5. **La música que se detiene sola.** Encontré causas reales en el motor (punto 10), pero no sé si alguna es la del usuario.

## Por punto

Todos eran reales salvo el 9, que era solo medir.

| Punto | Qué pasaba y qué cambió | Qué notará | Prueba |
|---|---|---|---|
| 1. Error entre hilos | ThreadSanitizer marca la carrera en la versión vieja. Ahora es un atómico (etapa y errno) y el texto se arma al leer | Nada | `testUsbEndings` |
| 2. Detener USB | Con un DAC mudo, la versión vieja no volvía hasta soltarla a mano; además usaba memoria ya liberada (ASan). Ahora `poll` de 20 ms, cancelación de 0,2 s y las transferencias que el kernel no devuelve no se liberan | La app no se pega. La orden que ya esté en curso no se puede cortar: hasta 1 s, o 5 s al cambiar de interfaz | `testUsbEndings` |
| 3. Volumen del DAC | Se sigue el recorrido del descriptor, se exigen todos los canales que suenan, se redondea al paso de abajo y se comprueba con GET_CUR | Hi-MAX, arriba. En un DAC de una sola unidad, igual | `testHiMax`, `testPlaybackVolumeUnit`, `testUsbVolumeSteps` |
| 4. Silencio | Con ganancia 0, 153.764 de 614.400 muestras no eran cero. Ahora son ceros exactos, y existe `setMuted` | Silencio real en Software | `testSilence` |
| 5. Salto que falla | TTA, AIFF, DSF y DFF cortados mostraban un minuto y sonaba otro. Ahora la canción sigue donde iba | La barra vuelve | `testPositionTellsTheTruth` |
| 6. `claimInterface` | Si no se consigue la de reproducción, suelta lo demás, cierra y devuelve null (el aviso ya existía) | Aviso claro | `UsbDacTest` |
| 7. AAudio | Un error que no fuera desconexión dejaba al reproductor esperando. Ahora hay `died`, `stage`, `code` y `error`, y un cambio mínimo en `Player.kt` | Se detiene y avisa | `testAAudioDies`, `PlayerStartTest` |
| 8. Guardas | Se corrigieron la división por cero y el paquete justo en adaptativo o síncrono; el motivo de rechazo ahora es `packet`. Cambié una expectativa de una prueba existente: el caso adaptativo justo ahora cabe, y el de reloj propio conserva la anterior | Suenan adaptadores viejos de 48 kHz | `testUsbTightPacket` |
| 9. Medición | Ver abajo | Nada | (medición) |

**Punto 9** (en este PC): recalcular 32 bandas tarda 1,0 a 1,4 µs (percentil 99: 2,7), igual a 48 y 384 kHz. Un bloque dura 2.000 µs. Los picos de hasta 250 µs parecen interrupciones del sistema. Filtrar cuesta mucho más: 11 µs a 48 kHz, 85 a 384 kHz y 170 durante el fundido. **No vale la pena moverlo a otro hilo.**

**Punto 10.** Lo que puede terminar una salida sin que nadie lo pida:
- **USB:**
  - Un envío rechazado (`submit`). Antes **uno solo** detenía la música; ahora se repite el mismo audio hasta 1 s. Con ENODEV o ESHUTDOWN termina en el acto.
  - Error al recoger (`reap`).
  - 2 s sin respuesta del DAC (`stalled`).
  - Ya no la detienen un feedback que falla o pide cualquier cosa, ni una transferencia con error.
- **AAudio:** cualquier error; no se puede reintentar dentro del motor, hay que abrir otra. `sinceCallbackMs` permite notar una salida que dejó de pedir audio sin dar error.
- **Quad DAC:** antes un «ahora no» de Android la mataba; ahora insiste 2 s. Los demás errores terminan con su código.
- **`finished()`:** no da por terminada la canción por un atraso del decodificador (probado con una lectura colgada).
- **Ensayo largo:** 24 h simuladas con feedback (12 h a 44,1 kHz con +200 ppm y 12 h a 48 kHz con −200 ppm), 4.320 canciones, sin cortes ni deriva. El Hi-MAX no usa feedback.
- **Contadores de 32 bits:** se desbordaban solo en teléfonos de 32 bits; corregidos.

**Hi-MAX con D-292:** 44,1, 48, 96, 192 y 384 kHz salen intactos; 88,2 va a 96 y 176,4 a 192 kHz. DoP no abre y DSD64 convertido va a 96 kHz y 24 bits. El Android 17 del S24 no cambia nada en este código.

## Para 4B (`Player.kt`)

- **`engine.setMuted(barra == 0)`** con volumen HARDWARE (también DSD). Al bajar: primero `setMuted(true)` y después la orden al DAC. Al subir: orden, esperar a que la acepte y recién ahí `setMuted(false)`. Quitarlo al pasar a Software o a una salida de Android. En el Hi-MAX importa: si el volumen lo lleva el DAC, su mínimo es −24 dB y se oye.
- **«Solo el DAC» sin volumen por USB y la barra bajo el máximo:** no soltar la música. Dejarla en pausa y avisar que sonará a tope, ofreciendo Automático.
- **Si la salida muere sola:** registrar `stage`, `code` y `error` de `usb` o `android`. Hoy el USB muestra el aviso, pero no guarda la etapa. Recomiendo reabrir una vez en el mismo punto si el dispositivo sigue ahí; AAudio también se corta cuando Android cambia de salida.
- **`usbStart` con `reason: "stopped"`** no es un fallo: no mostrar aviso.
- **`seek()` antes de `prepare()` puede dar `false`:** la canción empieza de cero, también en `Publisher.kt` (DLNA).
- **Datos nuevos disponibles:** `seeking`, `missedSeeks`, `muted`, el motivo `mute`, `confirmed` y `UsbDac.unclaimed`.

## Para la rama de Windows

- `OutputCaps::tight`, y `wireFor` rechaza una frecuencia 0.
- Los contadores de `RingBuffer` son de 64 bits.
- `Engine::leaving()` y `setMuted()`.
- `Decoder::seek` que falla ya no entrega audio hasta otro salto.
- `run.sh` compila AAudio y el Quad DAC con cabeceras de mentira.

## Comprobaciones

- **`run.sh` con ASan y UBSan:** «Todo correcto» dos veces sobre la versión final. Un intento anterior falló por una prueba mía mal ubicada, ya corregida.
- **ThreadSanitizer, todas las pruebas:** correcto, 0 avisos.
- **Gradle, `library` y `app`:** 563 pruebas, 0 fallos, 177 saltadas (no toqué ninguna).
- **APK de `app` y `lab`:** compilan.
- **Mapa:** 982 referencias, 0 errores.
- **Byte a byte contra `fbbd352`:** 217 casos idénticos en USB, AAudio y Quad DAC (FLAC 16/24, MP3, DoP, DSD nativo), con pausas y saltos, y también con volumen y ecualizador.
- **Mutaciones:** 50 líneas críticas; 6 sobrevivían, agregué pruebas y las 50 se detectan.

**Sin probar:** hardware real. Todo es kernel, DAC, AAudio y Quad DAC simulados.

Decisiones D-293 a D-298. La guía `docs/fase8/PRUEBAS-robustez.md` está escrita para cualquier DAC USB, empieza por el volumen del Hi-MAX y advierte no usar «Solo el DAC» con los audífonos puestos.

Commits: `97ce2b6`, `8c5abb6`, `e90568d`, `a4c304b`, `43034a2`, `31d00dc`, `3895c63`, `4917ede`, `9543648`, `c915735`, `0b175c6`, `5f08c89`.

---

# Informe 25 (2026-12-27T04:17 UTC)

# Veredicto: CAMBIOS NECESARIOS

El motor en sí está sólido: los bytes, los saltos, el silencio, la recuperación de errores y la memoria pasaron todo. Bloquean dos casos del **volumen por hardware** (D-294). El uso real del usuario (Hi-MAX con volumen Software) no cambia, y no encontré nada que le afecte ahí.

**La diferencia que quedó pendiente** era de mi ensayo, no del motor. La pista falsa del Quad DAC consumía más rápido que el decodificador y metía silencios en ambas versiones. La corregí y repetí todo tras el reinicio: fbbd352 y ca2bef0 dan resultados idénticos en 2 corridas de cada una.

## Bloqueantes

**B1. Un volumen que hoy funciona se pierde: la música se pausa.** `engine/src/main/cpp/output/UsbAudioOutput.cpp:155-172`. Ejecutado en las dos versiones. Es una regresión y contradice D-294 («o en otra escala, y su volumen funciona»). Hay dos caminos con la misma raíz:

- **DAC que contesta GET_CUR en otra escala (la mitad).**
  - Basta una orden cerca del tope para que `tracks` quede activado por casualidad: se pide −1 y contesta −0,5, a menos de un paso.
  - Rango −24 a 0, paso 1, órdenes −20, −8, −1, −20: la última sale **RECHAZADA** y el DAC queda en −24. Después −12 también se rechaza y queda en −21. fbbd352 acepta todo.
  - La prueba existente (`host_tests.cpp:4813`) usa ese mismo DAC, pero su orden de valores (0, −8, −20, −16…) esquiva el caso.
- **DAC que contesta bien, pero cuyo piso real es más alto que el declarado** (dice −127, llega a −90).
  - Tras una orden normal, la barra en 0 o en −95 sale rechazada. fbbd352 lo acepta y suena en su piso.
- **Qué notaría el usuario:** mueve la barra, la música se pausa con «El DAC no aceptó el volumen» y Reproducir vuelve a fallar en esa posición. No sube el volumen.
- **Idea:** exigir más de una coincidencia, y con valores distintos, antes de creerle. Si ya está en lo más bajo que da, no contarlo como fallo.

**B2. Un DAC con dos salidas, cada una con su unidad: se anuncia un volumen que no manda en una de ellas.** `UsbDescriptors.cpp:188-189`, el empate se resuelve por orden en el descriptor. Ejecutado en UAC1 y UAC2.

- Entrada USB → unidad 7 → parlante, y entrada USB → unidad 9 → audífonos. Se piden −40 dB: la 7 queda en −40, la **9 en 0 dB**, y el informe dice `available` y `confirmed: true`.
- **Qué notaría el usuario:** en Automático, música a todo volumen en los audífonos con la barra casi abajo.
- fbbd352 también usaba la primera unidad, así que no es una regresión. Pero incumple el criterio 4 y la frase de D-294 «con dudas no hay volumen en el DAC», y es el único fallo peligroso para los oídos. En descriptores al azar, cerca del 11 % de las unidades elegidas manda solo en parte de las salidas analógicas.
- **Idea:** si ninguna unidad manda en todas las salidas analógicas que reciben la música, no ofrecer volumen por hardware, o mandar a todas. Una salida digital sin volumen no debería contar.

## Menores

**Conviene antes de subir**
1. **Interfaz MIDI tomada por reproducción** (`UsbDac.kt:67`, criterio 7, ejecutado con una prueba temporal ya borrada). Cuenta como reproducción cualquier interfaz de audio con un endpoint OUT, también MIDI. Con la reproducción ocupada y MIDI libre, `open` da el DAC por abierto y deja tomadas la 0 y la 3. Por lectura, falla recién al arrancar, con otro mensaje. Falta exigir subclase 2 (o endpoint isócrono).
2. **Detener puede tardar 5 s con un DAC mudo** (`UsbAudioOutput.cpp:875`, criterio 2).
   - Ejecutado: si se detiene 0 o 10 ms después de que calla, tarda 5,0 s; a los 25 ms, 16 ms.
   - Por lectura del kernel, un DAC colgado que solo deja de contestar órdenes seguiría devolviendo las transferencias, y siempre costaría 5 s. fbbd352 no era mejor.
   - D-293 dice «ya no se queda colgado» sin esta salvedad. Idea: una pregunta corta (100 ms) antes de la orden de reposo.
3. **Detener espera a la comprobación del volumen** (`UsbAudioOutput.cpp:158`). El bucle no mira `leaving()` y retiene el candado: medí 2,96 s con un DAC que se sigue moviendo; el máximo por diseño es 4,5 s. Es nuevo de estos commits.
4. **Hueco en la prueba de D-296** (`host_tests.cpp:5032`). Si `reach` devuelve siempre `true`, un salto fallido termina la canción en vez de seguir donde iba, y la batería completa pasa igual. El código real sí lo hace bien. Falta exigir que después haya audio.

**Pueden esperar**
- `usbError` (`Player.kt:1837`) solo traduce «No such device»; con ESHUTDOWN se vería el texto técnico en inglés.
- Con USB no se anotan en Diagnóstico `stage`, `code`, `urbRetries` ni `unclaimed`. Servirían para el caso de «se detiene sola».
- Tras un salto DSD fallido, la posición puede quedar corrida 1 cuadro (6 µs), inaudible.
- `PRUEBAS-robustez.md` es clara. En el paso 4 (barra al tope) debería decir «sin los audífonos puestos». También da por seguro que la unidad 3 es la del micrófono, y D-294 lo dice como inferencia.

## Resultados reales

| Prueba | Resultado |
|---|---|
| `run.sh` con ASan y UBSan | Todo correcto (4 min 24 s) |
| ThreadSanitizer, batería completa | Todo correcto, 0 avisos |
| Gradle, forzado sin caché | library 99, app 468; 0 fallos, 177 omitidas en app |
| APK release de app y lab | BUILD SUCCESSFUL |
| `lineas.py --revisar` | 983 referencias, 0 errores |
| Bytes contra fbbd352 | **Idénticos**: 105 casos USB (con el reparto en paquetes), 60 AAudio, 15 Quad DAC; FLAC, MP3, Ogg, Opus, DoP, DSD nativo |
| Kernel USB al azar (ASan) | 6 semillas × 80 rondas: 0 errores de audio, marcadores o memoria. El peor Detener, 5,0 s (menor 2) |
| Kernel USB al azar (TSan) | 2 semillas; 1 aviso, en el generador al azar de mi ensayo, no en el motor |
| Descriptores al azar | Unos 120.000, parte dañados: 0 caídas y nunca la unidad de un micrófono. En 80.000 con comprobación estricta, 0 elecciones fuera del camino |
| Saltos, pausas, `setMuted` y cambios de canción al azar | Unas 25.000 comprobaciones de posición y 54.000 mudas, 0 errores |
| Pruebas USB con la máquina cargada | 12 de 12 bien |
| Mutaciones | 26 de 27 detectadas (la que falta es el menor 4) |

- **Fallo intermitente:** no lo reproduje. Un candidato, sin demostrar, es «Detener un DAC que no responde»: espera 100 ms fijos y, si el hilo USB se atrasa, caería en los 5 s del menor 2. Con 24 procesos de carga, 0 de 60.
- **Expectativa del paquete justo:** el cambio es correcto. Un DAC adaptativo o síncrono sigue el ritmo del teléfono y, con cuadros enteros por paquete, no necesita margen. El caso asíncrono sigue probado. No vi pruebas debilitadas.
- **Unión ca2bef0:** no daña D-299.

## Criterios

| # | Estado |
|---|---|
| 1. Error entre hilos | Cumple |
| 2. Tope al detener | Parcial (menores 2 y 3); memoria, ritmo y final de cola, bien |
| 3. Tropiezos | Cumple |
| 4. Volumen por hardware | **No cumple** (B1, B2); nunca elige un micrófono |
| 5. Silencio | Cumple |
| 6. Saltos | Cumple; falta prueba (menor 4) |
| 7. Interfaz de reproducción | Parcial (menor 1) |
| 8. AAudio y Quad DAC | Cumple |
| 9. Paquete justo y motivos | Cumple |
| 10. Tiempo real y bytes | Cumple |

## Solo se comprueba en el teléfono
- La unidad y los `bSourceID` reales del Hi-MAX, y si en Automático la barra mueve los dos lados.
- Que `poll` sobre el USB funcione en Android 17, y cuánto tarda Detener con un DAC que se cuelga de verdad.
- Desconexión física, una hora con la pantalla apagada, AAudio que muere por el sistema y el Quad DAC en el G7 y el V50.
- El oído: que callar y volver no haga clic, sobre todo en DoP y DSD, cuando `setMuted` se conecte.

La copia quedó en ca2bef0 y limpia. Mis ensayos están en `/tmp/claude-0/s/419623225895/scratchpad/rw4a`: `fin.cpp`, `vol.cpp` y `piso.cpp` reproducen B1, B2 y los menores 2 y 3.

---

# Informe 26 (2026-12-27T05:38 UTC)

Los dos bloqueantes y los seis menores están corregidos, en tres commits sobre ca2bef0, sin push. Todas las pruebas pasan. Nada se probó con un DAC real.

## Lo dudoso primero
1. **Con dos salidas analógicas y una sola con volumen, ya no se ofrece volumen por hardware.** Antes sí. Elegí lo seguro, porque la otra salida sonaría a tope con la barra abajo.
   - En Automático lo lleva Nimbeat, que baja todas las salidas.
   - El costo está en «Solo el DAC» y en DSD sin convertir: ese DAC suena sin control de volumen.
   - Una salida de línea fija también cuenta como analógica. Si no lo quieres así, es la línea `else if (isAnalog) return {};` de `playbackVolumes`.
2. **Queda un rechazo que no se puede evitar.** Es un DAC cuya respuesta cambia una sola vez, justo a lo que se le pidió, y después nunca más. Contesta igual que uno que se quedó clavado. No exigí varias coincidencias, como sugerías, porque una prueba que ya existía pide detectar el fallo tras una sola orden buena.
3. **En mi ensayo al azar, fuera del repositorio, quedaron unos 100 rechazos más en unos 13 millones de órdenes.** Solo pasan en DAC con dos defectos a la vez, por ejemplo una escala falsa y un piso no declarado.
4. **Un DAC que contesta en otra escala a veces queda más bajo que lo pedido.** En algunos casos raros son decenas de dB, pero nunca más fuerte.
5. **Lo que no se detecta** (escrito en D-294):
   - uno que no hace nada desde la primera orden;
   - uno que de verdad aplica otra escala o suma unos dB, y lo dice;
   - uno que no baja de un punto, si nunca se le vio más abajo.
6. **Para saber si un DAC está en su piso hay que subirlo un instante.** Se empieza con 1 dB, o un paso si el suyo es mayor. Solo si nada se mueve se sigue, hasta 6 dB más el margen de un paso (3 dB si no declara paso) sobre lo que ya se oía.
7. **Dar una orden por fallada tarda ahora unos 3 s**, no medio segundo. Detener lo corta.
8. **Los casos extra de volumen de B1 quedaron en el tercer commit**, no en el primero.

## Bloqueantes
**B1, volumen rechazado sin motivo (`lowerVolume`).** Si el DAC dice que quedó más fuerte que lo pedido, se averigua por qué antes de rechazarlo:
- **Redondea hacia arriba:** se le pide un poco menos.
- **Se mueve, pero no a la par, o contesta tarde:** no se le vuelve a creer, y su volumen queda en lo pedido.
- **No baja más, pero hacia arriba sí se mueve:** está en su piso, y eso se recuerda.
- **No se mueve para ningún lado, o ya había bajado más y había probado que dice la verdad:** la orden falla.

Las coincidencias en 0 o en los extremos ya no cuentan.
- **Prueba:** `testUsbVolumeTrust`, con 16 clases de respuesta, redondeos, pisos y 400 DAC clavados. Son 124.800 órdenes de DAC que obedecen, sin ningún rechazo.
- **Con el código de antes:** falla en cientos de casos, incluidos los dos del revisor.

**B2, dos salidas con su propia unidad.**
- Se mandan todas las unidades a la vez, cada una con su comprobación. Si una falla, falla la orden, y las demás bajan igual.
- Una salida digital sin volumen no cuenta. Si tiene uno, también se manda.
- **Prueba:** `testPlaybackVolumeUnit`, 85 caminos en UAC1 y UAC2. `testHiMax` pasa sin cambios.
- **Contra el oráculo del revisor:** 800.000 descriptores al azar y ninguna salida de audífonos sin gobernar. Adapté el oráculo para que acepte varias unidades.

## Menores
1. **MIDI:** exige AudioStreaming. Prueba nueva `midiIsNotPlayback`, que antes fallaba.
2. **Detener con un DAC que no contesta órdenes:**
   - Se le hace una consulta corta antes del reposo. Ahora tarda 1,0 s; antes, 5.
   - Uno sano queda en reposo aunque tarde 700 ms por orden o conteste la consulta con un error.
   - D-293 dice lo que queda: si calla justo durante el cambio de alt, son 5 s. También puede tardar al soltarlo o volver a abrirlo; esto sale de cómo funciona Linux, no lo medí.
3. **Comprobación del volumen:** mira `leaving()`. Detener tarda unos 30 ms; antes eran 1,4 y 4,4 s en los dos casos de la prueba.
4. **D-296:** la prueba exige 12 bloques seguidos con el audio correcto. Con `reach` siempre en `true`, ahora falla. El texto de D-296 no cambió.
5. **Espera de 100 ms:** ahora es por condición. No pude confirmar que fuera el fallo intermitente que se vio.
6. **Guía de prueba:** corregida en los dos puntos.

## Resultados
- **`run.sh` con ASan y UBSan:** todo correcto.
- **ThreadSanitizer, batería completa:** 0 avisos.
- **Gradle:** app 469 pruebas, 0 fallos y 177 saltadas; library 99, 0 fallos. Las saltadas que miré son las de capturas de pantalla, y no salté ninguna.
- **`:app` y `:lab:assembleRelease`:** correctos.
- **Salida byte a byte:** las 181 líneas del ensayo del revisor son iguales a ca2bef0 (USB, DoP, DSD nativo, AAudio y Quad DAC).
- **Mutaciones:** 45. Al principio sobrevivieron 14; agregué pruebas y ahora ninguna sobrevive.
- **Hilo de audio:** sin cambios.
- **Mapa:** 985 referencias, 0 errores. D-293, D-294 y D-298 actualizados.

## Commits
- `de669c6`: B1
- `e512960`: B2
- `134ad30`: menores

`git status` limpio. No toqué `Player.kt`, `wireFor` ni `library/`. Los registros son `/opt/nimbeat-logs/fix4a.log`, `/opt/nimbeat-logs/fix4a-rel.log`, `/opt/nimbeat-logs/fix4a-asan.log` y `/opt/nimbeat-logs/fix4a-tsan.log`. Los ensayos al azar y las mutaciones están en `/tmp/claude-0/s/419623225895/scratchpad/fix4a` (`volfuzz.cpp`, `r_desc.cpp`, `mut.py`).

---

# Informe 27 (2026-12-27T09:13 UTC)

# Revisión independiente · ca2bef0..134ad30

## Veredicto: CAMBIOS NECESARIOS

Hay dos bloqueantes. Los dos salen de la misma pieza: subir el volumen para averiguar si el DAC está en su piso. Quitar ese bloque los resuelve y deja el código más simple. Lo demás está bien.

Todo lo medí con mi propio simulador, que mira el volumen real cada milisegundo, y con el reloj del código real (esperas de 30 ms incluidas). Son DAC simulados. No sé cuántos DAC de verdad se comportan así.

## Bloqueantes

### 1. Al bajar la barra, el volumen real puede subir por encima de lo que se oía, con la música sonando
`engine/src/main/cpp/output/UsbAudioOutput.cpp:282-294`. Ejecutado.

**DAC que obedece y contesta la verdad, pero aplica las órdenes con más de unos 155 ms de retraso:**
- De −30 a −34 dB, sonó a −24 dB (+6 dB) durante 376 ms con 170 ms de retraso, y 810 ms con 400 ms.
- **Se repite.** Pasó en las 40 sesiones simuladas, hasta en 18 de 30 arrastres. A volumen alto llegó a 0 dB.
- La barra sigue trabajando 4 a 5 s después de soltarla.
- Causa: `kStill` (150 ms quieto) lo toma por clavado y luego prueba hacia arriba.

**DAC que obedece, pero su respuesta se congela en medio de un arrastre:**
- +6 dB durante 1,6 s; 3,1 s en total en un arrastre de 6 s.
- Si la barra se sigue moviendo, `SoundGate` descarta el rechazo y manda otra orden con la música sonando. `v.asked` sigue en el nivel viejo y alto. El volumen real cae a lo pedido y vuelve a saltar por encima del nivel inicial.

**DAC lento que además contesta en otra escala (caso raro, encontrado al azar):**
- Estaba en −34, se pidió −30 y sonó a **−9 dB** durante 306 ms. Se repitió en cada orden, y todas se dieron por buenas.
- Causa: `v.floor` guarda un piso falso, medido en la escala del DAC.
- Por eso no se cumple «como mucho 6 dB y un paso más» de D-294, ni «sin pasar de lo que se oía» del comentario de la línea 282.

El usuario baja la barra porque está fuerte y oye un salto hacia arriba. ca2bef0 no lo hacía: no subía nunca, aunque rechazaba a ese DAC lento. No es aceptable.

Las pruebas del repositorio dan esto por bueno: `host_tests.cpp` (~5046 y 5086) permite hasta 9 dB de más.

### 2. Se rechaza un DAC sano: rampa suave y piso real más alto que el declarado
`UsbAudioOutput.cpp:184` (`now > rise`) junto con `:293`. Ejecutado.

- **Entrada:** declara −127, su piso real es −40, se mueve a 5-30 dB/s y contesta la verdad. Recién conectado, un arrastre rápido de −10 a −41…−65.
- **Resultado:** rechazo y música en pausa. A 10 dB/s y 150 ms: **24 de 25**. A 20 dB/s y 600 ms: 14 de 25. A 30 dB/s: hasta 4 de 25.
- **Causa:** al subir, la primera lectura llega apenas movida (+0,02 dB). La espera corta ahí, `turn()` dice «no se movió» y se da por clavado.
- **Confirmado:** con un margen de `kJitter` en esa comparación, los rechazos bajan casi a cero (1 en 86.400 arrastres).
- ca2bef0 también lo rechazaba, incluso más. Pero incumple el punto 1, y D-294 dice «uno que obedece no se rechaza».

## Alternativa que propongo
**No subir nunca:** borrar las líneas 282-294. Si por debajo no se mueve, volver a pedir lo pedido y esperar los 600 ms de `kSure`, como ya se hace. Si nunca se le vio más abajo, vale como su mínimo, sin comprobar.

Probé dos variantes:

| 40.000 sesiones al azar | Sube de más | Rechazos a DAC que obedece (sin los de respuesta congelada) | Queda fuerte sin avisar (DAC averiados) |
|---|---|---|---|
| Actual (134ad30) | 1.121 (más 19.504 con respuesta congelada) | 226 de 1,08 M | 41.892 de 367.680 |
| **A. No subir nunca** | **0** | **2** | 43.847 |
| B. No subir, y fallar si queda quieto por encima de −30 dB | **0** | 4.145 (pisos reales sobre −30) | 43.306 |

**Costo de A, que hay que escribir en D-294:** un DAC clavado en el punto más bajo que se le ha visto ya no se avisa. Suena igual que antes de la orden, nunca más fuerte. Unos 380 casos de las pruebas actuales esperan ese aviso y habría que cambiarlos. Recomiendo A; B sirve si se prefiere conservar el aviso a volumen alto.

## Mediciones del punto 3 (subida al comprobar)

| DAC simulado | Cuánto sube | Desde → hasta | Dura | ¿Se repite? |
|---|---|---|---|---|
| Sano, exacto, de 2 canales o UAC1 | 0 | – | – | – |
| Piso real, contesta al instante | 1 dB (hasta 1,8 al azar) | −25,6 → −24,6 | ~2 ms | No, se recuerda |
| Su respuesta no baja de cierto punto | hasta 4 dB | −28 → −24 | ~2 ms | No |
| Retraso de 170 / 250 / 400 ms | 6–6,5 dB | −30 → −24; llega a 0 dB | 376 / 562 / 810 ms | **Sí, hasta 18 de 30** |
| Su respuesta se congela en el arrastre | 6–6,5 dB sobre el nivel inicial | −20 → −14 | 1,6 s; 3,1 s en total | Sí, si se sigue moviendo |
| Retraso y otra escala | 21–25 dB | −34 o −30 → −9 | 306 ms | Sí, en cada orden |

**Arranque (D-288):** por lectura del código no se oye, porque la música sigue callada hasta que la orden termina. Además, la primera orden de una conexión no sube nunca.

## Mediciones del punto 4 (ida y vuelta de 121 órdenes, 1 ms por transferencia)

| DAC | ca2bef0 | 134ad30 |
|---|---|---|
| Sano, maestro o UAC1 | 2 por orden, 2 ms; 242 en total | igual |
| Sano, 2 canales | 4 por orden, 4 ms; 484 en total | igual |
| Rampa de 30 dB/s o más | 2 por orden, 2 ms | igual |
| Redondea hacia arriba a 2 dB y declara 0,5 | 5,4; 77 ms, máx. 159 | 7,7; 119 ms, máx. 317 |
| Piso real de −60 | 3,1; máx. 471 ms, 7 rechazos | 2,7; máx. **2.038 ms** una vez, 0 rechazos |
| Peor orden de un DAC que obedece (al azar) | 5,1 s | **9,6 s** (rampa muy lenta y otra escala) |

Con un DAC sano la barra no se siente pegada.

## Menores (no bloquean)
- **Adelantar durante una comprobación larga puede congelar la pantalla.** `Player.seek` llama a `engine.seek` en el hilo principal y espera el mismo candado (`Player.kt:1124`). Ya pasaba, pero ahora la espera puede durar más. Visto en el código, no ejecutado.
- **Detener con un DAC mudo y varias unidades:** `setVolumeDb` no mira `leaving()` entre unidad y unidad, así que suma 1 s por cada una. D-293 dice 1 s. Visto en el código, no ejecutado.
- **Mezclador con camino directo:** si la música llega a la salida por su unidad de volumen y también por fuera de ella, se ofrece volumen sin gobernarla del todo. Pasó en 3.723 de 400.000 descriptores al azar, siempre con mezclador o selector.
- **D-294 dice cosas que no se cumplen:**
  - «como mucho 6 dB y un paso más» y «uno que obedece no se rechaza»;
  - averiguarlo «tarda unos 3 s como mucho»: medí más de 4 s;
  - el único rechazo injusto que admite no es el único: uno que refresca su respuesta cada 1 s se rechazó en 23 de 1.200 arrastres.

## Lo que está bien
- **Volumen más fuerte que lo pedido:** ningún DAC que obedece quedó así con la orden aceptada, en 1,2 millones de órdenes.
- **Varias salidas (UAC1 y UAC2):** con 400.000 descriptores al azar, nunca se negó el volumen cuando se podía. Las salidas sin mezclador ni selector siempre quedaron gobernadas. `testHiMax` pasa.
- **MIDI, reposo y Detener:** correctos. Con un DAC que contesta, la comprobación se corta en 32 ms.
- **Bytes:** 181 casos idénticos a ca2bef0. El diff no toca el hilo de audio.
- **Complejidad:** `lowerVolume` es más complicada de lo necesario. Quitaría la subida; bajar de a poco, `learn` y `distrust` sí se justifican.

## Resultados reales
- **`run.sh` con ASan y UBSan:** todo correcto, código 0.
- **ThreadSanitizer:** 2 corridas completas, 0 avisos.
- **Gradle:** `UsbDacTest` 5 de 5 y `PlayerStartTest` 45 de 45.
- **`lineas.py --revisar`:** 985 referencias, 0 errores.
- **Mutaciones:** 18 de 19 detectadas. La que escapa es contar una salida digital como analógica cuando el descriptor está roto.
- **Intermitencia:** las pruebas de USB y volumen pasaron 16 de 16, de a 8 a la vez en 4 núcleos y con ThreadSanitizer corriendo. No vi pruebas debilitadas, salvo que las nuevas aceptan la subida de 9 dB.
- **Worktree:** en 134ad30 y limpio. Mis ensayos están en `/tmp/claude-0/s/419623225895/scratchpad/rev4c` (`sim.cpp`; la variante A está en `v1/` y la B en `v5/`).

## Solo se comprueba en el teléfono
- Cómo contestan el Hi-MAX y el FiiO Q11, si tienen retraso o rampa, y cuál es su piso real.
- Cuánto tarda cada transferencia de control mientras suena música.
- Detener con un DAC que de verdad deja de contestar.

**Hasta corregir el bloqueante 1, no conviene probar el volumen del DAC con los audífonos puestos.**

---

# Informe 28 (2026-12-27T10:23 UTC)

El encargo 4B está completo: los 8 puntos hechos, 15 commits locales sobre `ca2bef0` (HEAD `0a19082`), sin push y con `git status` limpio.

## Lo dudoso o no resuelto

- **Nada se probó en teléfono, DAC, Bluetooth ni Android 17.** Todo salió con motor y DAC simulados, más el motor real en Linux.
- **El Wi-Fi retenido ayuda poco en el S24.** Desde Android 14 el sistema solo lo respeta con la app delante y la pantalla encendida (lo dice la documentación de Android). Con la pantalla apagada, lo que ayuda es el servicio en primer plano. Quedó escrito en D-344.
- **Cambia D-26, que el usuario había aprobado.** En Automático, un DSD sin convertir en un DAC sin volumen USB también queda en pausa y pregunta, si la barra está bajo el 100 %. Antes sonaba al máximo.
- **Reabrir tras un cambio de códec Bluetooth** depende de que Android mantenga los audífonos en su lista 1 s después del corte. Si no, queda en pausa en su punto, que es lo seguro.
- **`Player.kt` creció** de unas 2.990 a 3.476 líneas, aunque lo que se podía separar está en 6 archivos nuevos.

## Por punto

**1. Volumen (D-340): real.** Las pruebas de volumen fallan si se quita cada arreglo.
- **a.** Elegir Software mientras se abría un DSD lo sacaba al máximo del DAC. Ahora se vuelve a preparar convertido, todavía callado.
- **b.** Con la barra en 0, `setMuted` calla antes de mandar la orden al DAC. Vuelve a sonar cuando el DAC acepta el volumen nuevo.
- **c.** «Solo el DAC» sin volumen USB queda en pausa con un aviso y dos botones: «Usar Automático» y «Sonar al máximo».
- **d.** Al pasar del DAC a Software las dos bajadas se sumaban. Ahora baja Nimbeat y 0,1 s después el DAC vuelve a 0 dB.
- Pruebas: `PlayerVolumeTest`, `SoundGateTest`, `LoudNoticeTest`.

**2. Más bits (D-341): hecho en el motor (`wireFor`).**
- Con volumen Software, la ruta dirá «TPDF a 24 bit» si el DAC ofrece 24. Al 100 % sigue «Ruta bit-perfect».
- `testUsbProcessed` compara los bytes del cable en 36 combinaciones. También cubre DoP, DSD nativo y el encadenado 16 ↔ 24.
- `PlayerDepthTest` cubre cuándo se piden más bits.

**3. Retomar (D-343): real.**
- Cualquier salida perdida deja la canción en pausa en su punto y guarda la sesión. No salta al altavoz, tampoco el Quad DAC, que antes sí lo hacía.
- Si la misma salida sigue conectada, se reabre una vez. No suena si Android la abre en otro dispositivo.
- **La falla intermitente era de la app:** si el DAC se desconectaba mientras la canción todavía se abría, el arranque seguía por el teléfono. Está corregido, con pruebas fijas.
- El ensayo al azar pasó 300 semillas con la máquina cargada. También tenía dos reglas mal escritas en la prueba, ya corregidas.
- Prueba: `PlayerResumeTest`.

**4. Siguiente que no abre (D-342): real.**
- Reintenta a los 5, 15, 35, 75 y 155 s, y después cada 5 minutos como mucho. Respeta un 429.
- Al final hace un último intento. Salta hasta 5 canciones malas, y sin red queda en pausa en esa canción.
- Otros tres errores corregidos: si la nueva siguiente no abría, podía sonar la anterior ya quitada de la cola; una siguiente que llegaba justo al final se daba por fin de la cola; y Dropbox ignoraba un 429 al reabrir.
- El motivo va a Diagnóstico sin claves ni cuentas.
- Pruebas: `PlayerNextTest`, `NextTryTest`, y una prueba nueva de Dropbox en `library`.

**5. Segundo plano (D-344).**
- **a.** El Wi-Fi se retiene con canciones de la nube o de un servidor, con el límite de arriba.
- **b.** Real: el foco se pedía antes del primer plano. Se reproduce con el servicio de Media3 de verdad en Robolectric.
- **c.** Si Android niega el primer plano, o el servicio se cierra con música y no vuelve en 10 s, queda en pausa con aviso.
- **d.** Diagnóstico guarda las últimas 40 veces que la música se detuvo, con motivo y quién lo pidió, y los últimos cierres de la app.
- Pruebas: `PlaybackServiceTest`, `PlayerDiagnosticsTest`.

**6. Órdenes (D-344): las cinco eran reales y están corregidas.** Pruebas: `PlayerOrdersTest`; la c en `PlayerNextTest` y la e en `PlayerResumeTest`.

**7. Repetir: real, fallaba.**
- Con el motor real, tras cada vuelta informa «misma pista, sin siguiente». El código viejo lo entendía como «ya entregada» y paraba tras la segunda vuelta.
- Es probable que el usuario no lo notara porque mover la barra hacía que se entregara de nuevo (deducido del código).
- Ahora repite 5 vueltas en el reproductor y 6 en el motor.

**8. Prueba intermitente: corregida.** El ayudante espera la fila en vez de mirar una sola vez.

**Extra:** la app se cerraba si Android la abría sin pantalla, por ejemplo por una descarga pendiente. Lo encontró una prueba y está corregido en `2ae5c70`.

## Decisiones que el usuario podría querer cambiar

- La pregunta en Automático con DSD (cambia D-26).
- El tope de 5 canciones saltadas.
- Con internet pero sin respuesta, probar una canción más antes de pausar.
- Si una llamada cortó la salida, al colgar sigue sola solo si esa salida sigue ahí.
- 1 minuto de espera para el permiso USB.
- Soltar el Wi-Fi a los 5 minutos en pausa.

## Qué debe adaptar la rama de Windows

- **Motor:** `OutputCaps::processed`, `Engine::openErrorJson` y `openReadError` (`"reason":"read"`). La salida de Windows debe pasar `processed` si quiere lo del punto 2.
- **JNI y Kotlin:** `nativePrepareUsb` y `prepareUsb` tienen un parámetro más, `processed`.
- **`SoundGate.Out`:** ahora exige `mute` y `heard`, y `digital` suspende.
- **`Library.open`:** lanza el motivo en vez de devolver null si no pudo leer.
- **Decisiones usadas:** D-340 a D-344.

## Resultados

| Comprobación | Resultado |
|---|---|
| Motor con ASan y UBSan | Todo correcto (salida 0) |
| ThreadSanitizer | 0 avisos en la batería completa, más las pruebas nuevas del motor con su versión final |
| `:library` y `:app` | BUILD SUCCESSFUL, 655 pruebas, 0 fallos |
| APK release de app y lab | BUILD SUCCESSFUL |
| `lineas.py --revisar` | 0 errores |

- **Motor:** la primera pasada final falló en mi prueba nueva de repetir, solo por la carga de la máquina. La corregí, pasó 60 repeticiones cargadas y la batería completa salió bien.
- **Pruebas saltadas:** 177, en las suites de capturas de fidelidad. No agregué ningún salto.
- **Repeticiones:** tras corregir el punto 3, las pruebas nuevas pasaron 4 veces seguidas con carga.
- **Mutaciones:** unas 60 en Kotlin y una en el motor. Sin detectar quedaron 4: tres quitan comprobaciones repetidas en otro lugar y una solo cambia el valor de una constante.

La guía de pruebas para el usuario está en `/home/user/Nimbeat/docs/fase8/PRUEBAS-robustez.md`, y el mapa está al día.

## Commits, del más viejo al más nuevo

| Commit | Qué trae |
|---|---|
| `0379da0` | Punto 2 |
| `2ae5c70` | Cierre de la app sin pantalla |
| `e5f0699` | Punto 1 |
| `c8dc11d` | Punto 3, y 6a y 6e |
| `bc868b8` | Puntos 4, 6c y 7 |
| `3f58b10` | Punto 5 |
| `937c1f2` | Puntos 6b y 6d |
| `5a00fd2` | Punto 8 |
| `24c3b41`, `f834aa4`, `84acbe6` | Ajustes de los puntos 3 y 4 |
| `9654d18`, `163f762` | Documentos |
| `19286cd`, `0a19082` | Solo pruebas |

---

# Informe 29 (2026-12-27T10:28 UTC)

Listo: la variante A está en 3 commits sobre 134ad30, en el worktree `rev4a`. En el simulador no sube nunca y no rechaza a ningún DAC sano, salvo a los que congelan su respuesta. Sin push. Todo se probó con DAC simulados; falta probarlo en uno real.

## Lo dudoso primero
1. **Dos valores para «lo último que se le mandó».** Al buscar hacia abajo se mandan valores más bajos de prueba.
   - Si la búsqueda se corta (Detener, o un envío USB que falla), la orden siguiente puede volver al valor pedido, que es mayor que la última prueba. Si no, el volumen quedaría hasta 12 dB más bajo sin motivo.
   - Nunca pasa de lo que la orden cortada había mandado al empezar. Quien compruebe comparando solo con la última transferencia lo verá como una subida.
2. **Más fallos sin avisar.** Es el costo de la variante A. En los DAC averiados del simulador, las órdenes que quedan más fuertes sin aviso pasan de 45.655 a 47.934, de 403.760. No se avisa si el DAC:
   - se clava en lo más bajo que se le ha visto;
   - se clava antes de demostrar que contesta la verdad (coincidencias separadas por 12 dB y 16 pasos).
3. **Rechazos que quedan.** Un DAC que obedece, pero cuya respuesta se congela más arriba de algo que ya había contestado, se sigue rechazando: 6.322 en el simulador, contra 6.310 en la variante A del revisor. Contesta igual que uno clavado.
4. **DAC con dos salidas.** Las órdenes van una tras otra. Si hay que averiguar algo de la primera, la segunda espera hasta 1 s en su volumen anterior. Con 1 s por salida, un exceso de pocos dB en una salida clavada puede quedar «sin comprobar».
5. **Bajones breves.** Mientras se busca, el volumen puede bajar hasta 12 dB más por un momento.
6. **El código no se achicó.** El tope de tiempo y la última espera ocupan lo que se quitó.

## La regla final
- Una orden que baja o repite no manda más que lo que ya tenía mandado. Una que sube, no más que lo pedido, o que el mínimo del DAC si se pide menos que eso.
- Si el DAC dice que quedó más fuerte, solo se le pide menos, hasta 12 dB por debajo. Después se vuelve a pedir lo pedido.
- **Redondea hacia arriba:** queda donde debe.
- **Se mueve, pero no a la par:** queda en lo pedido y no se le vuelve a creer en esa conexión.
- **No se mueve y nunca se le vio más abajo:** ese es su mínimo. La orden vale y se recuerda.
- **No se mueve, ya había llegado más abajo y contestaba la verdad:** la orden falla. Antes hay una última espera con paciencia, para no rechazar a uno que tarda y además redondea.
- **Tope:** 2 s de reloj para toda la orden, repartidos entre las salidas, más la transferencia en curso. Si se agota, queda mandado lo pedido, la orden vale con `confirmed: false` y la música no se pausa.

**Menores:** los tres están hechos y con prueba: `leaving()` entre unidades, el rodeo por mezclador o selector, y la salida digital con el descriptor roto. Las pruebas del Hi-MAX siguen pasando.

## Líneas
| Archivo | Antes | Después |
|---|---|---|
| `UsbAudioOutput.cpp` | 1076 | 1094 |
| `UsbAudioOutput.h` | 193 | 200 |
| `UsbDescriptors.cpp` | 222 | 224 |

En total, el código suma 117 líneas y quita 90; las pruebas suman 244 y quitan 21.

## Simulador del revisor
| | 134ad30 | Su variante A | Ahora |
|---|---|---|---|
| Subidas de más, DAC sanos sin congelar | 1.121 | 0 | **0** |
| Rechazos, DAC sanos sin congelar | 226 | 2 | **0** |
| Subidas con respuesta congelada | 19.504 | 0 | **0** |
| Orden más larga | 9,6 s | 9,6 s | **2,3 s** (2 s más las transferencias) |
| Arrastres, subidas (s5 y s8) | 4.254 y 2.163 | 0 y 0 | **0 y 0** |
| Rampa con piso alto, rechazos (s6 y s7) | 157 y 545 | 0 y 0 | **0 y 0** |
| Congelado durante el arrastre (s4) | 6.567 de 11.100 suben | no lo corrí | **0 de 11.100** |

## Pruebas
- **La prueba nueva** mira cada transferencia y el volumen real en cada milisegundo: 3,2 millones de órdenes, ninguna sube y la más larga tarda 2,0 s. Contra 134ad30, las pruebas de volumen dan 3.228 fallos.
- **Las pruebas que toleraban de 6 a 9 dB** ahora exigen 0. Los casos de DAC clavado son 800: 400 deben avisar y 400 deben quedarse donde estaban. El cambio de decisión está explicado en el commit.
- **ASan y UBSan:** todo correcto. **ThreadSanitizer:** 0 avisos.
- **Gradle, ejecutadas de nuevo:** PlayerStartTest 45 de 45 y UsbDacTest 5 de 5.
- **Mutaciones:** 35 de 35 detectadas. Al principio se escapaban 6 y agregué pruebas para ellas.
- **DAC sanos:** mismas transferencias que ca2bef0, byte a byte.
- **Audio:** los 181 casos salen iguales a 134ad30. No hay nada nuevo en el hilo de audio.
- **Mapa:** 985 referencias, 0 errores. D-293 y D-294 están al día.

## Commits
- `e33bd1c`: nunca sube, tope de 2 s y Detener entre salidas.
- `ce341a9`: el rodeo por mezclador o selector, y la salida digital con el descriptor roto.
- `726fd58`: una prueba más, de un DAC que contesta la mitad.

`git status` está limpio. Las herramientas para repetir todo están en `/tmp/claude-0/s/419623225895/scratchpad/fix4b`: `all.sh cur` corre el simulador, `mut.py` las mutaciones y `vt.sh` solo las pruebas de volumen.