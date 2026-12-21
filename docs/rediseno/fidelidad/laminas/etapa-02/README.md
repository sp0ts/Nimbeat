# F2 · Íconos

`iconos.png`: a la izquierda, los 44 íconos de `iconos.json` renderizados desde su SVG; a la derecha, la app con
`FidelityShotsTest`/`FidelityIconsShotTest` y los nombres que ya usaba `LineIcons`.

Los 44 del prototipo se generan sin retoques desde `iconos.json` (`herramientas/generar-iconos.py`): se conservan
los dos rellenos (`heartf`, `play`) y los dos trazos de 3 (`more`, `drag`), y los `circle`/`rect` se convierten a
paths equivalentes. Los 18 propios (sección inferior derecha) se redibujaron con trazo 1,8, contorno y puntas
redondeadas; no tienen par en el prototipo.

Revisión F5: los 18 propios ahora viven en `iconos.json` → `appOnly` y el generador escribe también
`FidelityAppIcons.kt`. Tidal es una emisión genérica (sin los rombos de la marca) y Hi-Res es el monograma «HR»
legible. La lámina se regeneró con esos dos cambios.
