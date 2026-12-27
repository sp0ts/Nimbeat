# Qué debe adaptar la rama de Windows

Rama `huemulmeister/magical-noether-64f566` (PR 12), de otra sesión. **No se toca desde aquí.** Cuando el PR 14 esté en `main`, hay que pasarle esta lista. Sale de los informes de los subagentes; comprobar cada punto en el código.

- **Choques esperables:** `Decoder.h`, `FileSource.cpp`, `OpenDecoder.cpp`, `Engine.cpp/.h` y `docs/mapa/motor.md`. Traer juntos `Engine.*`, `FfmpegDecoder.cpp` y las pruebas.
- **Lectura de archivos:** `EINTR` en `FdSource::readAt`. `HandleSource::readAt` debe dejar `errno` en EIO para fallos pasajeros y otro valor para los definitivos. `openDecoder` y los `open…` reciben `const std::atomic<bool>* hurry`.
- **`capi.cpp`:** llamar `engine.hurryUp()` antes del candado al abrir y detener, y pasar `engine.hurry()`. Usar `engine.heard` e `interrupted`; `rgDb` ya no existe.
- **Después de un salto,** `position`, `trackId`, `decoderTrack` y `hasNext` hablan del destino; `heard`, de lo que suena. Antes de `prepare()` el salto lee el archivo: hacerlo en otro hilo. `seek()` antes de `prepare()` puede dar `false`.
- **Etiqueta bit-perfect (hallazgo 5):** la app de Windows usaba la primera pista de la cadena. Usar `heard`.
- **Formato (D-292):** llenar `OutputCaps` con `dac = true` y `formats` con cada pareja frecuencia/bits que WASAPI exclusivo acepte; pasar `reduceBits`. Abrir exactamente `wire().sampleRate` y `wire().cableBits`. Llamar `setOutputBits(min(bits, 24), bits)`; con DoP, el segundo valor es 0. Si `prepare` rechaza, mostrar `Engine::refusalJson`. En compartido, `dac = false`.
- **Más bits (D-341):** `OutputCaps::processed`.
- **Otros cambios del motor:** `OutputCaps::tight`; `wireFor` rechaza frecuencia 0; `RingBuffer` con contadores de 64 bits; `Engine::leaving()`, `setMuted()`, `openErrorJson`, `openReadError`.
- **Arranque (hallazgo 1):** fijar el volumen antes de iniciar la salida.
- **`Transcoder.cpp`** usa `fsync` y `rename`; en Windows `rename` no reemplaza.
- **Fuente de red:** revisar la misma carrera que se corrigió en `RemoteStream`.
- **Carga de pruebas:** `run.sh` compila AAudio y el Quad DAC con cabeceras de mentira.
