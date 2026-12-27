# Revisión pendiente de la parte 2

> Encargo tal como se dio, con las rutas adaptadas. Lo que diga `docs/RETOMAR.md` manda sobre esto. `docs/retomar/…` se lee en la rama `pr14-retomar`.

Eres el revisor independiente de un conjunto de correcciones del reproductor de Nimbeat (app Android bit-perfect a DAC USB; Kotlin + C++). No las escribiste y no tienes las explicaciones de quien las hizo, a propósito. Tu veredicto decide si se suben y las prueba el usuario con audífonos. Responde en español simple.

## Dónde
Worktree `<worktree de `pr14-parte2-reproductor`>`, HEAD 0a19082, commits `ca2bef0..0a19082` (15). Lo anterior a ca2bef0 no es tuyo (el control de volumen por USB en C++ se corrige aparte). **No toques `<repositorio>` ni el worktree `rev4a`**: otros agentes trabajan ahí. No corrijas, no hagas commits ni push, no uses GitHub, no lances otros agentes, no desactives la verificación TLS, detén solo procesos tuyos. Ensayos en `<carpeta temporal>/rv4b`. Deja el worktree en 0a19082 y limpio. Confirma tus hallazgos a medida que avanzas en `<carpeta temporal>/rv4b/notas.md`: el trabajo puede cortarse por límite de uso.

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
docs/retomar/entorno/gradle.sh <worktree> <carpeta temporal>/rev4b.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
docs/retomar/entorno/gradle.sh <worktree> <carpeta temporal>/rev4b-apk.log :app:assembleRelease :lab:assembleRelease --max-workers=2
python3 docs/mapa/lineas.py --revisar
```

**Fuera de alcance:** permisos al iniciar y pantalla del códec Bluetooth (otro encargo en marcha), dividir `Player.kt`, precisión de saltos en Ogg/Opus/MKA, dither para DLNA, analizador.

## Informe
Veredicto (APROBADO / CAMBIOS NECESARIOS); bloqueantes con archivo:línea, secuencia → resultado, qué notaría el usuario y si lo ejecutaste o solo lo leíste; menores aparte, diciendo cuáles convienen antes de subir; decisiones que el usuario debería conocer; resultados reales; tabla de criterios 1 a 8; qué solo se comprueba en el teléfono. Bloquea solo por fallos reales, no por estilo.
