# Retomar el PR 14

Entrega de una sesión a otra, 27 de diciembre de 2026. Esta rama, `pr14-retomar`, **solo guarda la entrega: no se fusiona**. Lee después [`retomar/CONTEXTO.md`](retomar/CONTEXTO.md), que dice qué pidió el usuario, qué se decidió y cómo le gusta trabajar.

## Estado en una mirada

| Qué | Rama | Commit | Veredicto |
|---|---|---|---|
| PR 14, lo que está en GitHub | `huemulmeister/vigilant-edison-46ui7i` | `28f4083` | ✅ Revisado, CI en verde y **probado por el usuario** (S24 + Hi-MAX) |
| Parte 1: motor y USB | `pr14-parte1-motor-usb` | `726fd58` | <!--V1-->⏳ Revisión sin terminar. **CI en rojo** |
| Parte 2: reproductor | `pr14-parte2-reproductor` | `0a19082` | <!--V2-->⏳ Revisión sin terminar. **CI en rojo** |
| Parte 3: permisos y Bluetooth | `pr14-parte3-borrador` | `3ca5027` | ⬜ **Sin código.** Es la parte 2 más el encargo escrito |

«Sin terminar» quiere decir **no aprobado**. Todo lo de las partes se probó con motor, DAC y Android simulados; nada en un teléfono.

**Cómo se cruzan las ramas.** Las partes 1 y 2 salen de `ca2bef0`, que une el PR 14 con la primera versión del motor (4A).
- La 2 **no** tiene las correcciones de volumen de la 1. No usar una app hecha solo con la 2 con el volumen del DAC.
- La 3 sale de la 2.
- Las decisiones D-293 a D-298 son de la 1; D-340 a D-344, de la 2.

## Orden propuesto (esperar la aprobación del usuario antes de empezar)

1. **Cerrar las revisiones** de las partes 1 y 2 con los encargos [1](retomar/encargos/1-revisar-parte1.md) y [2](retomar/encargos/2-revisar-parte2.md), una a la vez.
2. **Corregir** lo que anoten y los dos fallos de la CI. Revisar la corrección con un agente limpio.
3. **Unir** la 1 y la 2 (abajo).
4. **Hacer la parte 3** con el [encargo 3](retomar/encargos/3-parte3-permisos-bluetooth.md) y revisarla.
5. **Llevar todo a la rama del PR 14**, actualizar su título y descripción, y esperar la CI en verde.
6. **Mandarle al usuario** el enlace al APK y una guía corta (`docs/fase8/PRUEBAS-robustez.md`). Él prueba con el Hi-MAX y fusiona.
7. Después: pasarle [`WINDOWS.md`](retomar/WINDOWS.md) para la otra rama y proponerle [`PENDIENTES.md`](retomar/PENDIENTES.md).

### Unir las partes 1 y 2
Comprobado el 27 de diciembre: el único choque es `docs/mapa/motor.md`, en las dos filas de `UsbDac.kt`, y el motor unido pasa todas sus pruebas. No se subió esa unión, y las pruebas de Android no se corrieron sobre ella.
```
git checkout -b <rama> origin/pr14-parte2-reproductor
git merge origin/pr14-parte1-motor-usb     # en el choque, dejar cualquiera de los dos lados
python3 docs/mapa/lineas.py                # corrige los números de línea
```

## Fallos anotados, sin corregir

### CI
1. **Partes 1 y 2 · fuga de memoria en las pruebas del motor.** LeakSanitizer: 72 bloques (19.200 bytes) de `UsbAudioOutput::Urb`, desde `UsbAudioOutput::open`. Parece a propósito: las transferencias que el kernel no devuelve no se liberan, para no usar memoria en curso (D-293, `drop()` y `lost_`), y la prueba de un DAC mudo termina así. Decidir si se sueltan cuando ya es seguro o se declaran en la prueba; **no apagar LeakSanitizer en la CI**.
   - **No se vio antes porque localmente se corría con `detect_leaks=0`.** Correr siempre sin esa opción: aquí LeakSanitizer funciona.
2. **Parte 2 · 10 capturas de fidelidad** (`album…` y `player…`): `UnsatisfiedLinkError: no nimbeat_engine`, desde `Player.relinkNext` (`Player.kt:928`). `relinkNext` llama a `engine.replaceNext` aunque el motor nunca se haya usado. Comparar con `quiet()`, que pregunta `engineUsed`. No se vio porque las capturas solo corren con `NIMBEAT_SHOTS=1`.

Con la CI en rojo no hay APK de estas ramas.

### Revisión de la parte 1
<!--R1-->
Los dos bloqueantes de la revisión anterior (subidas de volumen al comprobar y rechazo de DAC con rampa) se corrigieron en `134ad30..726fd58`. La revisión de esa corrección se cortó por el límite de uso al empezar; solo alcanzó a correr la batería del motor con ASan. **No hay fallos anotados, pero tampoco aprobación.**

Lo que avisó quien la hizo, y hay que juzgar:
- Tras una búsqueda cortada, la orden siguiente puede volver al valor pedido: mayor que la última prueba, nunca mayor que lo que esa orden ya había mandado.
- Un DAC que obedece, pero cuya respuesta se queda congelada, se sigue rechazando.
- Mientras se busca, el volumen puede bajar hasta 12 dB de más por un momento.
- Al agotarse los 2 s, la orden vale con `confirmed: false` y la música no se pausa.
<!--/R1-->

### Revisión de la parte 2
<!--R2-->
Se cortó por el límite de uso después de leer el código. Dejó **sospechas sin comprobar**:

| # | Sospecha |
|---|---|
| S1 | Volumen `FIXED` con «sonar al máximo» ya confirmado y la barra en 0: `applyVolume` manda `digital(1.0)`, o sea a tope con la barra en 0. ¿La pantalla deja mover la barra? **Es la más importante para los oídos** |
| S2 | Equipo de red: `onRemoteEnded` no mira `starting` ni la canción; puede saltarse la elegida |
| S3 | Un 429 de Dropbox (`quietUntil`) podría esperar con `ops` tomado: Detener y otra canción quedarían esperando |
| S4 | `OpenTrouble.clean` puede dejar pasar datos a Diagnóstico: `"token":"x"` en JSON, contraseñas con `@`, usuario de SMB, rutas |
| S5 | Encadenado sin pausa de PCM a DoP con el mismo cable, sin volver a llamar `setupVolume` |
| S6 | `jump` sobre una salida ya terminada |

La batería del motor y las compilaciones de esa revisión pasaron, pero las pruebas de Android salieron de la caché de Gradle.
<!--/R2-->

## Qué falta de la parte 3
Todo. El encargo tiene los detalles y los datos del teléfono:
- **Permisos al iniciar:** paso en el asistente, aviso único para quien ya lo pasó y página en Ajustes. Notificaciones, batería restringida, dispositivos cercanos, carpetas accesibles y DAC (solo informar).
- **Bluetooth:** mostrar siempre la fila del códec (hoy hace falta un permiso que solo se pide dentro), no marcar 990 sin que nadie lo elija, no decir que falló cuando Android no informa la calidad, y mostrar los kbps.
- **`CLAUDE.md`:** el S24 tiene Android 17, y falta el DAC Hi-MAX en los equipos de prueba.

## Cómo probar
Antes, una vez por contenedor, desde un checkout de esta rama:
```
docs/retomar/entorno/preparar.sh <repositorio>        # motor
docs/retomar/entorno/preparar.sh <repositorio> all    # además, para compilar los APK
```
Usa un worktree para el código y otro para esta rama. Después:
```
engine/src/test/cpp/run.sh                                     # motor con ASan, UBSan y LeakSanitizer (unos 5 min)
docs/retomar/entorno/tsan.sh <repositorio>                     # motor con ThreadSanitizer
docs/retomar/entorno/gradle.sh <repositorio> /tmp/g.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2
NIMBEAT_SHOTS=1 docs/retomar/entorno/gradle.sh <repositorio> /tmp/s.log :app:testDebugUnitTest --tests '*FidelityShotsTest*'   # unos 30 min
docs/retomar/entorno/gradle.sh <repositorio> /tmp/a.log :app:assembleRelease :lab:assembleRelease
python3 docs/mapa/lineas.py && python3 docs/mapa/lineas.py --revisar
```
- **`tsan.sh`, `gradle.sh` y `preparar.sh` son versiones generales de los guiones usados.** Lo comprobado de cada uno está en «Comprobación de la entrega».
- Si el contenedor se reinicia, el espejo de Maven se cae: volver a correr `preparar.sh`.
- Gradle puede responder con resultados de caché. Para repetir de verdad: `--rerun`.
- Con 15 GB de memoria, dos Gradle a la vez pueden hacer que el sistema mate uno.
- Un APK firmado aquí no se instala encima del suyo: darle siempre el de la CI (corrida de `push`, artefacto `nimbeat-apk`).

## Otros documentos
| Archivo | Qué tiene |
|---|---|
| [`retomar/CONTEXTO.md`](retomar/CONTEXTO.md) | Pedidos, decisiones, equipos, forma de trabajo, ideas descartadas |
| [`retomar/auditoria-motor.md`](retomar/auditoria-motor.md) | La auditoría que originó todo |
| [`retomar/encargos/`](retomar/encargos/) | Los tres encargos pendientes, y todos los anteriores en `HISTORIAL.md` |
| [`retomar/informes/HISTORIAL.md`](retomar/informes/HISTORIAL.md) | Los 29 informes completos de los subagentes |
| [`retomar/ensayos/LEEME.md`](retomar/ensayos/LEEME.md) | Simuladores y generadores al azar |

## Comprobación de la entrega
<!--CHK-->
Pendiente.
<!--/CHK-->
