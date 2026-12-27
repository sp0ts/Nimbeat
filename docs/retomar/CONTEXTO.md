# Contexto: qué se pidió, qué se decidió y por qué

Resumen de la conversación del 25 al 27 de diciembre de 2026. El estado y los pasos están en [`../RETOMAR.md`](../RETOMAR.md). Si algo no calza, manda el código, después `docs/DECISIONS.md` y después este archivo.

## La persona y su forma de trabajar
- Habla **español**. Quiere explicaciones simples y cortas, con lo que notará y lo que debe probar. No programa: no pegarle código ni nombres internos.
- **Ella prueba, aprueba y fusiona.** Nunca fusionar ni aprobar por ella. No empezar una fase sin su aprobación.
- **Ciclo que pidió:** quien coordina no programa. Un subagente implementa hasta completar → otro, sin contexto previo, revisa y prueba → si hay errores, se corrigen y revisa otro limpio → recién aprobado se sube → GitHub en verde → se le avisa con el enlace a la app y una guía corta.
- **Modelo y esfuerzo que aceptó:** implementar y revisar audio, hilos o USB: Opus 5.6 en alto. Revisar: siempre alto. Interfaz: Opus 5.6 en medio. Textos, mapa o una prueba: Sonnet 5.6 en medio. Haiku no. Subir a Fable 5.2 o a un esfuerzo mayor solo si un mismo error sobrevive a dos correcciones, y preguntándole antes.
- **No programar tareas automáticas ni recordatorios.** Lo pidió y luego lo canceló.
- El trabajo se cortó varias veces por el límite de uso: guardar un commit por punto y no lanzar más subagentes de los necesarios.
- **Todo va en un solo PR final, el 14.** Fusiona cuando la versión final pase su prueba con el **Hi-MAX**. El FiiO Q11 se prueba después.
- El repositorio es **público**: no subir sus informes de Diagnóstico, su correo ni datos personales.

## Sus equipos
| Equipo | Datos |
|---|---|
| Samsung S24 (SM-S921B) | **Android 17** (no 16, como dice `CLAUDE.md`). La app compila con targetSdk 36 |
| DAC TTGK Hi-MAX (3302:12ca), el que usa ahora | UAC2. PCM 16/24/32 a 44,1, 48, 96, 192 y 384 kHz. Sin 88,2 ni 176,4 y sin DSD. Adaptativo, sin feedback. 3 unidades de volumen; la versión que tiene instalada elige la 3, de un solo canal: lo más probable es que sea la del micrófono |
| Audífonos Sony WH-1000XM4 | SBC, AAC y LDAC |
| FiiO Q11 | No lo tiene a mano; no lo usó con estas versiones |
| LG V50 (Android 11) y G7 (9/10) | Quad DAC |

En Exclusivo usa el volumen en **Software**. Se le pidió no usar «Automático» ni «Solo el DAC» con el Hi-MAX hasta tener la parte 1: la barra podría mover el micrófono y la música sonaría a tope.

## Qué pidió, en orden
1. Aplicar la [auditoría del motor](auditoria-motor.md) sin esperar a la rama de Windows. Se acordó que Windows siga con W1 y W2 sin tocar `engine/`, y que su **W3 espere** a que esto esté en `main`.
2. Un subagente y un revisor limpio por encargo, y aprobar cada parte.
3. **PR 13** (hallazgo 1, volumen y foco al arrancar): probado y fusionado.
4. **PR 14** (hallazgos 2, 3 y 5) y después el hallazgo 4 en el mismo PR: probado con el Hi-MAX, «funciona bien».
5. Seguir con la fase siguiente, la de robustez, en el mismo PR.
6. «La música se detiene después de un rato», también con Wi-Fi, con la pantalla encendida y a mitad de canción, y **no veía la notificación del reproductor**. Causa: los controles de Media3 llegaban vacíos, el servicio no pasaba a primer plano y Android 17 lo exige para sonar en segundo plano. Corregido (D-299) y **probado: «pasó todo»**.
7. Comprobación de permisos al iniciar: notificaciones, batería, almacenamiento y los que hagan falta.
8. Retomar en el mismo punto al reconectar el DAC. Que vuelva a pedir permiso USB es normal en Android.
9. Opciones de Bluetooth: no aparecían. Confirmó que salen al dar «Dispositivos cercanos». Pidió ver los **kbps** en «Ahora».
10. Que el DAC reciba 24 bits o más con volumen por software: aprobado.
11. Entregar el trabajo a otra sesión: este documento.

## Decisiones tomadas
Las del código están en `docs/DECISIONS.md`. Números usados: D-288 a D-299 y D-340 a D-344. **D-300 en adelante es de la rama de Windows**; aquí se sigue desde **D-345**.
- **Canciones sin pérdida:** si el DAC no llega a sus bits, se rechazan con aviso. El permiso para reducirlos está apagado (D-292).
- **Control de volumen del DAC: «no subir nunca».** Una versión subía el volumen un instante para saber si el DAC estaba en su mínimo; con DAC lentos saltaba de 6 a 25 dB. Se descartó. Costo aceptado: un DAC averiado clavado en su punto más bajo no siempre se avisa.
- **DSD en un DAC sin volumen por USB**, con la barra bajo el máximo: pausa y pregunta, en vez de sonar a tope (D-340, cambia D-26). Se le informó.
- **Dividir `Player.kt`:** en un PR aparte, porque mueve mucho código sin cambiar lo que se oye.
- **LDAC:** 990/660/330 kbps a 48 y 96 kHz; 909/606/303 a 44,1 y 88,2.

## Ideas ya descartadas: no repetirlas
- Que los cortes fueran por el Wi-Fi o por la siguiente canción que no abre. Este último error era real y se corrige en la parte 2, pero solo corta al final de una canción.
- Que el usuario probara con el Q11 o tuviera Android 16.
- `SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER`: quita la protección entre dos canciones.
- Mandar la portada de todas las canciones de la cola a la sesión: decenas de MB. Solo la actual.
- Mover el cálculo del ecualizador a otro hilo: se midió, tarda cerca de 1 µs y no vale la pena.

## Reglas de seguridad que no se negocian
- Nada puede sonar más fuerte que lo que marca la barra, ni un instante. Orden al arrancar: silencio → volumen → foco → música (D-288).
- Sin procesamiento, la salida es bit a bit la misma. Se comprueba contra la versión anterior.
- Un DAC simulado no reemplaza la prueba en el teléfono: decir siempre qué falta comprobar.
- No debilitar, saltar ni desactivar pruebas. «Es intermitente» no es una causa.
