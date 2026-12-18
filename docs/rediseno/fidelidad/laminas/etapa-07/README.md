# F7 · Reproduciendo

Diez láminas lado a lado (claro y oscuro): `31-playing`, `32-playing-lyrics`, `33-playing-queue`,
`34-sound-sheet` y `35-path`.

Reproduciendo usa la cabecera Ambient, la portada con sombra, la franja `QualityStrip` de seis nodos, el Seek de
pista 6 y pulgar 14, transporte centrado y las tres píldoras Lyrics / Up next / Sound. La hoja Sound incluye
ruta, salidas con radio, nota de volumen y los interruptores Equalizer y Crossfeed.

Para la revisión de F7 (D-190) quedan a la vista estas diferencias con el prototipo:

- **Up next:** las filas todavía muestran tarjetas, el selector de calidad y la copia por fila; el prototipo los
  compacta y pide llevar el selector al menú. La lista y su edición siguen funcionando como antes.
- **Letras:** el estado de carga ya se parece al esqueleto del prototipo, pero conserva el texto
  «Looking for the lyrics…».
- **Ruta de señal:** la página funcional de seis pasos y la tarjeta bit-perfect ya están; debajo siguen las
  tarjetas antiguas de File y Volume.
- **Sound:** el fixture de capturas no siembra todas las salidas del mock (Bluetooth, altavoz, red), así que solo
  aparece la salida real conectada. La búsqueda de red mantiene su texto anterior.
