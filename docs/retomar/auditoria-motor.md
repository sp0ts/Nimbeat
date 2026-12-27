# Nimbeat · Auditoría del motor de audio

**25 de diciembre de 2026** · [Revisión d1aac0ad9afe](https://github.com/sp0ts/Nimbeat/commit/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120) · Android y motor C++ · Sin cambios en el repositorio

## Dictamen

Conservaría el motor. La reproducción PCM sin procesamiento, la continuidad entre pistas compatibles y las conversiones probadas tienen una base sólida. Antes de ampliar las salidas o portar a Windows, resolvería los cambios de volumen al arrancar, los errores que hoy se confunden con un fin normal y la saturación anterior al control de volumen. Son problemas que una escucha habitual puede pasar por alto.

Para evaluar la fidelidad conviene distinguir tres preguntas. ¿Qué muestras entrega el motor? ¿Qué formato y frecuencia acepta la salida? ¿Qué hace el dispositivo después de recibirlas? Las pruebas en Linux responden bien a la primera, parcialmente a la segunda y dejan la tercera abierta.

## Alcance y evidencia

Seguí [el mapa del motor](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/docs/mapa/motor.md) y revisé los módulos nativos incluidos en [CMake](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/CMakeLists.txt#L21-L37), el puente JNI y Kotlin, la integración de reproducción y el diagnóstico de la ruta en Player. Cubrí lectores de archivo, decodificación, cola, conversiones, análisis de señal, DSP, ReplayGain, volumen, transcodificación, USB, AAudio y la salida directa LG. Quedaron fuera la infraestructura de proveedores, servidores, Cast y DLNA, salvo sus puntos de contacto con el motor. Tampoco evalué la interfaz completa.

- Compilé las bibliotecas para Linux con los scripts del proyecto, usando las fuentes de FFmpeg 8.0.4, Opus 1.5.2 y libsoxr 0.1.3. La utilidad ffmpeg del sistema, 7.1.6, generó los archivos de ensayo.
- Compilé la [batería oficial](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/test/cpp/run.sh) con AddressSanitizer y UndefinedBehaviorSanitizer. El primer cierre falló en LeakSanitizer por una restricción del entorno. Repetí el binario con ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 y UBSAN_OPTIONS=halt_on_error=1. Las [31 llamadas desde main](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/test/cpp/host_tests.cpp#L1535-L1576) finalizaron con «Todo correcto» y código 0. Cada llamada incluye sus propias verificaciones.
- Para los ensayos adicionales compilé un ejecutable temporal con los mismos módulos nativos y utilidades de prueba, sin sanitizadores. Usé señales sintéticas, archivos generados y un descriptor USB simulado. Las pruebas adicionales son independientes de la batería oficial y no se incorporaron al repositorio.
- No compilé el APK ni medí latencia, consumo, fugas, sonido analógico o rendimiento térmico en un teléfono. No ejecuté ThreadSanitizer. Las observaciones sobre concurrencia, Android y dispositivos físicos son de revisión estática salvo donde se indica un ensayo.

## Qué mantendría

| Componente | Evidencia y valor |
|---|---|
| Decodificación | En los ocho casos sin pérdida se compararon 60.000 muestras por caso, 480.000 en total. Coincidieron en FLAC 16/44,1 y 24/96, ALAC, WavPack, AIFF, W64, TTA y WAV. [Pruebas](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/test/cpp/host_tests.cpp#L261-L291) |
| Cola y continuidad | Un productor decodifica y una salida consume mediante una [cola circular](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/core/RingBuffer.h). La prueba de FLAC 24/96 encadenó 100.000 cuadros idénticos a la referencia continua. También pasó el caso con remuestreo y llegada tardía de la segunda pista. |
| Conversión | [Converter](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Converter.cpp#L117-L138) usa SoXR VHQ con entrada y salida de doble precisión. En el tono de 88,2 a 96 kHz se midieron 192.000 cuadros y 140 dB de relación señal/residuo. Es una medida de ese ensayo digital, no del DAC. |
| DSD | [Lectores DSF y DFF](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/decoder/DsdReader.cpp) propios. Se verificaron carga útil, marcadores DoP y orden de palabras en las variantes nativas ensayadas. El FIR propio seguido de SoXR cubre la conversión a PCM. El generador DSD sintético también aporta ruido. Su resultado no mide por sí solo el límite del conversor. |
| DSP | El [ecualizador](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Dsp.cpp#L85-L220) usa biquads en doble precisión, hasta 32 bandas, balance y crossfeed. Hay fundidos entre ajustes y bypass sin procesar. Pasaron la curva medida, el cambio de ajuste y la identidad con EQ plano. |
| Salidas | El [controlador USB](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/UsbAudioOutput.cpp#L290-L349) maneja selectores, consulta de reloj y feedback. Los ensayos sintéticos distinguen el reloj de reproducción del de micrófono. [AAudio](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/AAudioOutput.cpp#L30-L109) reserva su búfer de salida antes del arranque. [LG](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/DirectOutput.cpp#L28-L52) comprueba la frecuencia y contrasta la salida con los mezcladores detectados. |
| Análisis y descargas | El [analizador](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Analyzer.cpp#L140-L207) distingue muestra insuficiente, sospecha y ausencia de indicios. La detección de un corte espectral o de una firma MQA no certifica la procedencia del máster. El [transcodificador](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Transcoder.cpp#L116-L169) trabaja independientemente de la reproducción. |

## Correcciones prioritarias

### 1. Evitar música antes de aplicar el volumen y obtener el foco

**Prioridad inmediata · Orden comprobado en código y efecto reproducido en una secuencia simulada.**

En [startExclusive](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1547-L1579) se ejecuta usbStart antes de began y setupVolume. El [hilo USB](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/UsbAudioOutput.cpp#L541-L580) ya puede pedir muestras. [prepare](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L137-L155) inicializa la ganancia con el objetivo anterior. El foco se solicita en [began](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1636-L1648), con la salida iniciada. El DAC recibe el comando de volumen en otra corrutina y [el resultado se ignora](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1271-L1282).

**Ensayo.** Preparé un tono de 1 kHz, 48 kHz, 24 bits y pico 0,8. Simulé una salida que pide 480 cuadros antes de restaurar −30 dB. El pico inicial fue 0,800 y el estable 0,0253. La diferencia fue de 30 dB. El intervalo de 10 ms fue impuesto por el ensayo. La duración y la aparición de un pico real dependen del equipo y de la planificación de hilos.

**Corrección.** Separar configuración, armado e inicio. Bloquear la entrega de música hasta obtener foco, elegir formato y aplicar la ganancia inicial sin una rampa desde 0 dB. Cuando haya que abrir la interfaz para enviar la orden, usar silencio adecuado para PCM, DoP o DSD hasta confirmar la configuración. Si falla el ajuste de hardware, mantener la pausa e informar. Serializar las órdenes por conexión y descartar respuestas de dispositivos anteriores.

**Aceptación.** Simular retraso y rechazo de la primera orden, cambio de DAC, pérdida de foco y reanudación. Desde el primer cuadro de música debe respetarse la ganancia acordada. Ningún fallo debe provocar una subida automática.

### 2. Propagar archivos incompletos y errores de lectura

**Prioridad alta · Reproducido en reproducción y transcodificación.**

Trunqué un FLAC de 3 s al 55 % de sus bytes. El encabezado siguió anunciando 3 s. FFmpeg informó de un error de decodificación. El motor entregó 73.728 cuadros a 48 kHz, equivalentes a 1,536 s, con finished=true. El transcodificador devolvió un FLAC de 1,536 s como resultado correcto. Esto demuestra el problema en el motor, no que todos los proveedores permitan almacenar descargas incompletas.

[FileSource::read](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/decoder/FileSource.cpp#L14-L24) agrupa errores y fin de archivo. [nextFrame](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/decoder/FfmpegDecoder.cpp#L203-L227) pierde la distinción entre errores y final normal e ignora el resultado del envío de paquetes. [transcodeFile](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Transcoder.cpp#L253-L287) puede cerrar con éxito tras una lectura parcial.

**Corrección.** Separar datos, fin normal, cancelación y error. Reintentar lecturas interrumpidas, conservar el error de FFmpeg y comprobar la escritura final. Guardar en un temporal y publicar la copia solo al terminar correctamente. Usar la duración declarada como comprobación secundaria cuando sea fiable. Una duración estimada de un formato con pérdida no basta para rechazarlo.

**Aceptación.** Probar FLAC íntegro, truncado, error de lectura, cancelación y fallo de escritura. Solo el íntegro debe producir el archivo final en estos casos. En reproducción, la UI debe distinguir «pista terminada» de «lectura interrumpida».

### 3. Corregir el recorte temprano y el contador de saturaciones

**Prioridad alta · Reproducido.**

Con un FLAC de pico 0,8, ReplayGain de +6 dB sin etiqueta de pico, protección activa y ganancia lineal final de 0,5, el pico esperado sin recorte intermedio es aproximadamente 0,798. Medí 0,500 con techo plano y cero recortes informados. La ganancia 0,5 equivale a aproximadamente −6,02 dB y es distinta del 50 % de la barra de Nimbeat. El caso con una etiqueta de pico válida sí pasa la prueba oficial.

[applyGain](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L678-L702) limita el resultado a int32 antes del volumen. [applyVolume](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L604-L662) ya no puede recuperar esos picos. También se limita a entero al salir del conversor. En otro ensayo, un preamplificador de +6 dB generó 156.000 muestras recortadas. Una nueva pista limpia, verificada bit a bit con el mismo objeto Engine, mantuvo el contador en 156.000.

**Corrección.** Conservar el camino entero sin DSP. En el camino procesado, mantener margen en coma flotante o transportar la ganancia asociada a cada segmento hasta el procesamiento final. Cuantizar una vez al final. No aplicar una ganancia global que alcance por error a la pista siguiente. Definir contadores por sesión y por pista, incluyendo recortes anteriores al volumen.

**Aceptación.** Con ganancia final suficiente, recuperar el pico de 0,798 y una senoide limpia. Sin margen, informar del recorte. Reiniciar el contador de pista en el límite audible. Comprobar cambios de álbum y dos ganancias distintas en gapless.

### 4. Negociar el formato USB usando frecuencia, canales y profundidad conjuntamente

**Prioridad alta · Reproducido con descriptor USB simulado.**

Un MP3 estéreo de 48 kHz se decodificó en float y se representó internamente en 32 bits. Frente a un DAC simulado con PCM de 24 bits a 48 kHz, el motor rechazó la salida porque exigía 32 bits. La decisión se tomó antes de la transferencia física. No implica que el FiiO Q11 tenga esta limitación.

El [decodificador](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/decoder/FfmpegDecoder.cpp#L89-L102) identifica la representación interna. [wireFor](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L22-L33) la traslada al formato requerido. [chooseAlt](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/UsbAudioOutput.cpp#L431-L454) descarta las alternativas de menor resolución. [La ruta compartida](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1601-L1607) ya tiene una política distinta para float.

**Corrección.** Diferenciar precisión de origen, representación de trabajo y formato del DAC. Para MP3, AAC u Opus decodificados en float, elegir una salida PCM compatible y cuantizar con dither cuando se reduzca la precisión. Para PCM sin pérdida, mantener una política estricta configurable. Una reducción de 24 a 16 bits debe quedar explícita. Conservar las restricciones específicas de DoP y DSD nativo.

**Aceptación.** Matriz de fuentes enteras y float con DAC de 16, 24 y 32 bits, incluyendo uno que ofrece distintas frecuencias según la profundidad. Verificar el formato real y la etiqueta de la ruta.

### 5. Sincronizar el indicador bit-perfect con la pista audible

**Prioridad alta para un reproductor de alta fidelidad · Desfase reproducido en C++. Consecuencia visual deducida del código Kotlin.**

Encadené una pista de 44,1 kHz remuestreada a 48 kHz con otra de 48 kHz nativa. Antes de pedir el primer cuadro de salida, el motor ya mostraba trackId=1, decoderTrack=2, framesReal=0 y una descripción de conversión vacía. El estado de conversión de la segunda pista había sustituido al de la primera.

[statsJson](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L740-L777) deduce la pista audible de los segmentos, pero consulta la conversión global del decodificador. [pollStats](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1994-L2011) transmite ese dato a [buildPath](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L2062-L2097), que busca la palabra «soxr» para reconocer el remuestreo. Una ruta exclusiva puede recibir una etiqueta bit-perfect incorrecta durante esa ventana. La prueba observó las estadísticas nativas, no una captura de pantalla.

**Corrección.** Asociar a cada segmento un identificador estable, frecuencia de origen, frecuencia enviada, profundidad, conversión, ganancia aplicada y motivo de procesamiento. Derivar el texto de datos tipados. Separar «ruta compatible», «solicitado a Android» y «frecuencia confirmada por el dispositivo». Un reloj sin confirmar tampoco demuestra un fallo.

**Aceptación.** Alternar 44,1 → 48 → 44,1 kHz con salida fija de 48 kHz, retraso de salida simulado y precarga. El estado debe cambiar cuando el contador de lectura compensado por latencia cruza la frontera de pista.

## Robustez, rendimiento y mantenimiento

| Área | Qué observé | Qué cambiaría |
|---|---|---|
| Tiempo real | [Engine.cpp](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L605-L646) reserva el búfer de trabajo la primera vez que entra la rama DSP o ReplayGain. [Dsp::update](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Dsp.cpp#L170-L200) usa try_lock y calcula coeficientes en el hilo consumidor. No medí cortes. | Reservar antes de empezar, preparar coeficientes en el hilo de control y publicar configuraciones completas. Medir tiempos máximos de callback y cortes al mover 32 bandas. |
| Concurrencia USB | [lastError_](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/UsbAudioOutput.cpp#L625-L710) se escribe desde el hilo USB y se lee al generar estadísticas. Es un string ordinario sin sincronización común visible. stop espera con join mientras la recogida de transferencias puede estar bloqueada. | Publicar código y estado de error de forma atómica, generar texto fuera del hilo de audio y diseñar una espera interrumpible. Probar desconexión durante transferencia y cierre repetido. |
| Interfaz Android | [attachDac](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1296-L1317) y [stopLocked](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1043-L1055) pueden ejecutar operaciones nativas desde el hilo principal. [UsbDac.open](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/java/app/nimbeat/engine/UsbDac.kt#L55-L67) omite el resultado de claimInterface. | Serializar operaciones lentas en un hilo de control, validar la interfaz de reproducción y liberar recursos si falla. Evitar bloquear la interfaz al cambiar de dispositivo. |
| Control de hardware | [probeVolume](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/UsbAudioOutput.cpp#L74-L111) elige la primera unidad con rango utilizable. Se lee la resolución, pero no se ajusta explícitamente a sus pasos. La unidad podría corresponder a captura en un DAC con micrófono. | Identificar la unidad de reproducción según su recorrido USB, redondear a los pasos admitidos, comprobar la escritura y leer el valor efectivo cuando sea posible. |
| Silencio | Con ganancia cero, 72.073 de 288.000 muestras a 24 bits fueron distintas de cero por el dither, de magnitud muy pequeña. En hardware el mínimo del rango puede seguir siendo audible. | Tras la rampa, generar ceros exactos para PCM en mute. Utilizar mute USB cuando esté disponible. Para DoP y DSD usar su silencio válido. |
| Salto temporal | [handleCommand](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/engine/Engine.cpp#L332-L375) puede registrar el nuevo segmento sin comprobar el éxito de seek. [fullStart](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L1350-L1356) tampoco comprueba ese resultado. | Confirmar el salto antes de mover la posición o reabrir la pista. Probar un proveedor sin acceso aleatorio. |
| Mezclador de Android | [AndroidMixer](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/java/app/nimbeat/engine/AndroidMixer.kt#L24-L47) comunica el resultado de la solicitud. [AAudio](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/AAudioOutput.cpp#L115-L139) expone frecuencia, formato y dispositivo. La etiqueta depende en gran medida de la solicitud. | Contrastar lo pedido y lo abierto. Cuando falte información, indicar «no verificable». Para errores de AAudio distintos de desconexión, evitar que el reproductor quede esperando un fin normal. |
| LG Quad DAC | [LegacyTrack](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/output/LegacyTrack.cpp#L72-L109) depende de símbolos privados y limita el soporte a API 28–30. La comprobación de frecuencia y el retorno a AAudio son buenas defensas. | Mantenerlo aislado, con pruebas por versión, modelo y firmware. Probar extracción de audífonos y reanudación. Conservar la etiqueta «Directa» cuando el último tramo no se puede verificar. |
| Analizador | La búsqueda espectral y de firmas comparte el hilo de decodificación. Los umbrales identifican indicios, que también pueden aparecer en una grabación genuinamente limitada en banda. | Medir costo en 192 y 384 kHz. Posponer análisis si la cola se agota. Validar falsos positivos con un conjunto de grabaciones de procedencia conocida. |
| Capa Kotlin y JNI | [Player](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/app/src/main/java/app/nimbeat/player/Player.kt#L78-L154) reúne cola, dispositivos, sesión, reproducción remota, diagnóstico y ajustes en más de 2.800 líneas. [nativeStats](https://github.com/sp0ts/Nimbeat/blob/d1aac0ad9afe92e1576ee9747c3acb78f1ba3120/engine/src/main/cpp/jni/NativeEngine.cpp#L266-L282) puede entregar un informe anterior o el valor inicial vacío si no obtiene el bloqueo. | Extraer por etapas la selección de salida, el volumen y la ruta de señal. Versionar las estadísticas, diferenciar estado ausente de estado válido y no basar decisiones en textos traducidos. |

## Orden de implementación

1. **Control del arranque.** Resolver volumen, foco, mute y rechazo de órdenes. Registrar el primer bloque enviado en una salida de prueba. Conservar controles independientes para hardware y software.
2. **Integridad de datos y fidelidad.** Añadir primero las pruebas fallidas de FLAC incompleto, ReplayGain y contador de recortes. Corregir cada problema en un cambio pequeño y separado.
3. **Compatibilidad y diagnóstico.** Negociar formatos por dispositivo, asociar estadísticas al segmento audible y comprobar siempre el estado de la salida.
4. **Tiempo real y ciclo de vida.** Eliminar reservas en el consumidor, aislar operaciones bloqueantes y sincronizar los errores. Medir percentiles y máximos de duración del callback, cortes, ocupación mínima de cola y tiempo de parada.
5. **Refactorización gradual.** Mantener las interfaces actuales mientras se extraen responsabilidades. El núcleo de decodificación, conversión y DSP es aprovechable para una futura salida Windows. La extracción debe conservar todas las pruebas de identidad y continuidad.

## Validación pendiente en hardware

| Equipo o escenario | Prueba | Qué registrar |
|---|---|---|
| Samsung y DAC USB externo | Arranque en frío, restauración del perfil, reproducción después de una pausa y desconexión durante el cambio de pista. Usar captura de salida o carga de prueba para medir el nivel inicial. | Pico inicial y estable, volumen solicitado y leído, orden de foco, primer paquete y recuperación. |
| FiiO Q11 y otro DAC con funciones diferentes | Comprobar primero los descriptores reales de cada uno. Alternar 16/44,1, 24/96, MP3, DoP y DSD admitido. | Frecuencia pedida y confirmada, controles disponibles, profundidad, errores USB y feedback. |
| LG G7 y V50 en versiones compatibles | Comparar salida directa y AAudio con EQ apagado y encendido. Desconectar audífonos mientras reproduce. | Frecuencia, identificador de salida, cortes, alternativa utilizada y estado final. |
| Reproducción prolongada | Pantalla apagada, proveedor remoto, cambios de frecuencia y DSP activo. | Consumo, temperatura, memoria, errores, latencia de parada y cortes por hora. |

**Criterio de cierre.** Preservar las comparaciones bit a bit en rutas sin procesamiento y documentar cualquier conversión necesaria. En las demás rutas, comprobar señal, diagnóstico y recuperación ante fallos por separado. La batería de Linux es una buena barrera contra regresiones. La validación del dispositivo debe cerrar el trabajo.
