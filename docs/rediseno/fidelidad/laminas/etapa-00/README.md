# F0 · Línea base con los datos del prototipo

Estas 34 láminas (claro y oscuro) muestran la **app anterior al rediseño de fidelidad** con los datos de
`prototipo/home/data.js`: las cifras, las portadas, las fuentes, las playlists y el historial ya son los del
prototipo. La disposición, la tipografía, los colores y los componentes todavía no: se sustituyen en F1–F13.

El índice generado por `laminas.py` también enumera las referencias que aún no tienen captura de la app. Son las
pantallas de ajustes y estados nuevos (13–23, 36–40, el asistente y la tablet), que se agregan a `capture()` en las
etapas que las implementan.

Diferencia aceptada en todas las capturas: la barra de estado del teléfono y el resto de lo que depende de hardware
real. La reproducción se simula con `Player.showPlayingForTest` (F0).
