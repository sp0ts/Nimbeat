# Revisión pendiente de la parte 1

> Encargo tal como se dio, con las rutas adaptadas. Lo que diga `docs/RETOMAR.md` manda sobre esto. `docs/retomar/…` se lee en la rama `pr14-retomar`.

Eres el revisor independiente de una corrección acotada en Nimbeat (reproductor Android; C++): el control de volumen por USB del DAC. No la escribiste. Tu veredicto decide si llega a los oídos del usuario. Responde en español simple.

**Dónde:** worktree `<worktree de `pr14-parte1-motor-usb`>`, commits `134ad30..726fd58` (3). Lee también `ca2bef0..134ad30` como contexto. **No toques `<repositorio>` ni `rev4b`**: otros agentes trabajan ahí. No corrijas, no hagas commits ni push, no uses GitHub, no lances otros agentes, detén solo procesos tuyos; deja el worktree en 726fd58 y limpio. Ensayos en `<carpeta temporal>/rev4d`; anota tus hallazgos ahí en `notas.md` a medida que avanzas, porque el trabajo puede cortarse.

**Historia:** la revisión anterior bloqueó 134ad30 porque, para saber si el DAC estaba en su piso, subía el volumen (+6 a +25 dB hasta 1,6 s) al bajar la barra, y porque rechazaba DAC con rampa y piso real alto. Se decidió «no subir nunca».

**Qué debe cumplir**
1. Seguridad: al bajar o repetir, el volumen real nunca supera el que había antes de la orden, ni un instante; al subir, nunca supera lo pedido. También con órdenes cortadas (Detener, envío que falla, orden nueva encima), al reconectar, con varias unidades, y en el arranque (D-288). Quien lo hizo avisa de un caso: tras una búsqueda cortada, la orden siguiente puede volver al valor pedido, mayor que la última prueba pero no mayor que lo ya mandado por la orden cortada. Juzga si es seguro.
2. Un DAC que obedece no se rechaza (salvo respuesta congelada, documentado), y una orden aceptada no lo deja más fuerte que lo pedido, salvo lo documentado en D-294 con honestidad.
3. Tope de 2 s: qué pasa al agotarse, qué oye la persona, y que no deje el volumen muy bajo ni alto. Bajones de hasta 12 dB: cuándo ocurren con un DAC sano (no debería) y si se notan.
4. Un DAC sano, el Hi-MAX (`testHiMax`) y uno de una sola unidad: mismas transferencias que ca2bef0.
5. Menores: `leaving()` entre unidades; mezclador o selector con camino directo; salida digital con el descriptor roto.
6. Bytes de audio y hilo de audio sin cambios. Pruebas sin debilitar y no intermitentes; D-293, D-294 y el mapa dicen la verdad.

**Cómo:** escribe tu propio generador de DAC y órdenes, y comprueba el volumen real en cada instante; compáralo con el del revisor anterior (`docs/retomar/ensayos/rev4c/sim.cpp`) y corre también ese. Hay herramientas del autor en `docs/retomar/ensayos/fix4b`. Muta lo crítico. Corre `ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh`, ThreadSanitizer (mira cómo compila `run.sh`) y `python3 docs/mapa/lineas.py --revisar`. 4 núcleos y 15 GB compartidos con otros dos agentes: lo largo, en segundo plano. No hace falta Gradle.

**Informe corto:** veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, entrada → resultado y si lo ejecutaste; menores aparte, solo los que valgan la pena; resultados reales; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales que afecten a un DAC verosímil, no por casos teóricos de un DAC con varios defectos a la vez ni por estilo.
