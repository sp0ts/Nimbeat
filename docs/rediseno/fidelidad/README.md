# Material de la etapa de fidelidad

Todo lo necesario para implementar `../05-fidelidad.md` sin la conversación de diseño.

| Carpeta o archivo | Qué es |
|---|---|
| `PROMPT.md` | El encargo para el agente de implementación, listo para copiar |
| `prototipo/` | El prototipo aprobado: `home/`, `library/`, `player/`, `search/`, `you/` y `asistente/`. Se abre con `python3 -m http.server 8765` desde esta carpeta |
| `referencias/` | El prototipo capturado a 390 × 800, claro y oscuro (`light-01-home.jpg`…), y el asistente (`light-w0..w5.jpg`) |
| `iconos.json` | Los 44 íconos del prototipo con su uso, el ícono equivalente de la app y el estado |
| `herramientas/capturar-prototipo.js` | Vuelve a capturar el prototipo (Playwright) |
| `herramientas/laminas.py` | Arma láminas prototipo / app con las capturas de `FidelityShotsTest` |
| `laminas/` | Las láminas de cada etapa (las sube el agente) |

La herramienta de capturas de la app es `app/src/test/java/app/nimbeat/ui/FidelityShotsTest.kt`; solo corre con
`NIMBEAT_SHOTS=1`.
