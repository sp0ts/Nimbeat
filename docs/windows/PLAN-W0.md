# Nimbeat para Windows: plan de la W0 (prueba técnica)

**Estado: en curso.** Plan aprobado por el usuario el 2026-12-24 (D-284). C# con WinUI 3 compilado a nativo y el motor en C++ (D-281).

## Objetivo

Comprobar en el PC del usuario, antes de construir encima, que WinUI 3 da una app **ligera, fluida y con el aspecto de Ambient**, y que el motor suena bien por WASAPI con el FiiO Q11.

El resultado es **Nimbeat Lab para Windows**: un `.exe` de prueba, sin biblioteca, cuentas ni base de datos.

## Arquitectura

| Pieza | Tecnología | Lugar |
|---|---|---|
| Interfaz y lógica | C#, .NET 10 y WinUI 3 (Windows App SDK 2.x), con Native AOT | `windows/` (nuevo) |
| Motor | El C++ actual, compilado como `nimbeat_engine.dll` | `engine/` (compartido con Android) |
| Puente | Funciones C, con los mismos informes JSON que ya usa Android | `engine/src/main/cpp/capi/` (nuevo) |
| Salida | WASAPI exclusivo y compartido | `engine/src/main/cpp/output/` (nuevo) |

La app no necesita Java ni .NET instalados.

### Qué cambia en el código que usa Android

Hoy el motor lee cada canción de un descriptor de archivo. Para el streaming, Android le da uno que se llena mientras baja; Windows no tiene un equivalente directo. El motor pasará a leer de una **fuente** con dos operaciones, «tamaño» y «leer desde aquí». Android conserva su descriptor como una de esas fuentes, así que su puente no cambia.

Es el único cambio del código compartido que afecta a Android. Lo cubren las pruebas del motor, y la siguiente versión de Android necesita una prueba rápida de reproducción.

### Lo que ya se comprobó (2026-12-24)

En una prueba fuera del repositorio, compilando desde Linux con MinGW:

- FFmpeg 8.0.4 (con menos formatos que el real) y libsoxr compilan para Windows.
- Ocho de los nueve archivos del núcleo compilan y enlazan en una DLL, con un reemplazo de `pread` y la opción `gnu++20`.
- Falta `Transcoder.cpp` (convertir descargas), que usa `O_CLOEXEC`. La W0 no lo necesita.

La DLL **no se ha ejecutado**: que suene en Windows es parte de la W0.

## Pasos

**W0.1 Motor**
1. Fuente de lectura en el motor, con las pruebas actuales en verde.
2. FFmpeg, libsoxr y el motor para Windows x64, con sus scripts y GitHub Actions.
3. Salida WASAPI: exclusivo a la frecuencia del archivo y compartido. DSD por DoP.

**W0.2 Pantalla**
1. *Reproduciendo* en estilo Ambient, claro y oscuro: portada, malla de color, vidrio, controles y ruta de señal, con Hanken Grotesk. Es una muestra del aspecto, no el diseño de escritorio.
2. Lista de 10.000 canciones de mentira con portadas, para probar el desplazamiento.
3. Panel de prueba: abrir archivos o una carpeta, elegir el DAC y el modo, simular red lenta y copiar un informe.

**W0.3 Medición**
1. Guía de pruebas para el usuario, con el informe de arranque, memoria y audio.
2. Resultados en este documento y decisión de seguir o pasar al plan B.

## Metas

| Qué | Meta | Cómo se mide |
|---|---|---|
| Arranque | Menos de 2 s hasta ver la pantalla, desde la segunda apertura | La app lo anota en el informe |
| Memoria | Menos de 150 MB mientras suena, después de recorrer la lista | Administrador de tareas |
| Instalador | Menos de 60 MB | Tamaño del archivo |
| Fluidez | Lista de 10.000 sin tirones | A la vista, y cuadros perdidos en el informe |
| Aspecto | El usuario lo reconoce como Ambient | Comparación con el prototipo |
| PCM | FLAC 16/44,1 y 24/96 en exclusivo, 10 min sin cortes | Contador de silencios del motor |
| Gapless | Dos pistas seguidas del mismo formato, sin pausa | Al oído y en el informe |
| DSD | DSD64 y DSD128 por DoP: el Q11 indica DSD | A la vista, en el DAC |
| Red lenta | Reproduce y permite saltar mientras el archivo llega | Opción «red lenta» |
| Robustez | Desconectar el DAC avisa, sin cerrar la app ni pasar a los parlantes | Prueba manual |

Son metas propuestas, no resultados.

### Resultados en GitHub (2026-12-24)

En una máquina virtual con Windows Server 2025, 4 núcleos, sin tarjeta gráfica y con un dispositivo de audio virtual. Sirven de adelanto: **valen los del PC del usuario**.

| Qué | Resultado |
|---|---|
| Arranque | 0,36 s, en la primera apertura |
| Memoria | 46 MB después de reproducir en exclusivo y recorrer la lista |
| Instalador | 17,8 MB (66 MB instalada) |
| Fluidez | 33 cuadros por segundo y 4 de 232 tarde. No es representativo: sin tarjeta gráfica, Windows dibuja con el procesador |
| WASAPI exclusivo | 16/44,1 y 24/96 en PCM de 24 bits, 0 cortes; 95.979 Hz medidos con el reloj del dispositivo |
| WASAPI compartido | Remuestreado a los 48 kHz del mezclador, 0 cortes |
| Cambio de formato y gapless | De 44,1 a 96 kHz sigue solo; dos pistas de 24/96 se encadenan sin pausa |
| Aspecto | Las capturas coinciden con el diseño ancho del prototipo, en claro y oscuro |

Sin probar todavía: DoP, el Q11, 10 minutos seguidos, la desconexión del DAC y el vidrio con desenfoque (GitHub lo muestra sin desenfoque).

**Plan B:** si tras dos rondas de ajustes no se cumplen las de arranque, memoria, fluidez o aspecto, se prueba la misma pantalla en Rust con GPUI, con el mismo motor.

## Quién hace qué

- **Aquí y en GitHub Actions:** código, compilación y pruebas del motor. WinUI solo compila en Windows, así que el `.exe` sale de GitHub Actions.
- **Usuario:** aspecto, fluidez, memoria y sonido en su PC con el Q11.
- El `.exe` no tendrá firma digital: Windows mostrará una advertencia al abrirlo.

## Fuera de la W0

Biblioteca, base de datos, cuentas, ecualizador en pantalla, teclas multimedia, bandeja, instalador definitivo, ASIO y Chromecast.

## Fases siguientes (propuestas)

| Fase | Contenido |
|---|---|
| W1 | Reproductor completo: cola, gapless, volumen, ecualizador, ruta de señal y teclas multimedia |
| W2 | Maqueta de escritorio, aprobada antes de programar pantallas |
| W3 | Biblioteca y fuentes en C#, con el esquema y las pruebas de Android como referencia |
| W4 | Pantallas |
| W5 | Instalador, actualizaciones, ASIO (DSD nativo) y pulido |

## Por responder

| Pregunta | Propuesta | Cuándo hace falta |
|---|---|---|
| ¿Windows 10 u 11? ¿Está instalado el driver de FiiO? | Windows 11 de 64 bits como base; probar el Q11 con y sin el driver | Antes de probar la W0 |
| ¿Sincronizar playlists, Me gusta e historial con el teléfono? | Decidirlo aparte: también cambia Android | Antes de la W3 |
| ¿Acepta Steinberg un proyecto con código público en su licencia propietaria? (D-283) | Preguntarlo al enviar el contrato firmado, si la W0 sale bien | Antes de distribuir ASIO |
| ¿Qué dice la ruta de señal en exclusivo? WASAPI no confirma la frecuencia real del DAC como el USB directo (D-73) | «Bit-perfect solicitado», y «verificado» si el DAC reconoce DoP | Con los resultados de la W0 |
