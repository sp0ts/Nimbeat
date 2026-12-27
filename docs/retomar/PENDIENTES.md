# Pendientes fuera de las tres partes

Ninguno está aprobado. Al cerrar el PR 14, proponerle al usuario los que valgan la pena. Varios son de lectura del código: comprobarlos antes de tocar.

- Dividir `Player.kt` (creció a unas 3.476 líneas en la parte 2). En un PR aparte.
- Repetir la tabla de formatos con el FiiO Q11: `docs/fase8/PRUEBAS-formato-usb.md`.
- Un salto sin red a una parte no descargada de un FLAC puede tardar unos 2 minutos en rendirse. No bloquea.
- Saltos inexactos en Ogg, Opus y MKA. Un DFF con `CMPR` impar no abre. Retardo de MP3 abierto con tropiezos.
- Dither a 24 bits al convertir a 16 para DLNA. Chromecast y DLNA rellenan con silencio una conversión cortada.
- El aviso «Baja la preamplificación» sale cuando solo satura ReplayGain.
- Etiqueta del mezclador de Android: contrastar lo pedido con lo abierto y decir «no verificable» si falta el dato.
- Analizador: medir su costo a 192 y 384 kHz y sus falsos positivos.
- `PlaybackService` es exportado y Media3 atiende botones de cualquier app. Es así por diseño de Media3.
