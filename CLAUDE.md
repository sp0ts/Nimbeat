# Nimbeat

Reproductor de música para Android (Windows a futuro) centrado en bibliotecas en la nube y servidores propios, reproducción bit-perfect a DAC USB, DSD, ecualizador, ruta de señal y playlists unificadas.

- Idioma de trabajo con el usuario: **español**.
- Decisiones: [`docs/DECISIONS.md`](docs/DECISIONS.md) (IDs `D-xx`). Roadmap: [`docs/ROADMAP.md`](docs/ROADMAP.md).
- **Mapa del código:** antes de un cambio, abre [`docs/mapa/README.md`](docs/mapa/README.md) y lee solo los archivos que señale. Comprueba el nombre en el código, porque las líneas se mueven. Si el cambio agrega, quita, mueve o renombra pantallas, funciones o archivos, actualiza el mapa en el mismo cambio. Después de tocar código, corre `python3 docs/mapa/lineas.py`.
- No escribir código de una fase sin que el usuario la haya aprobado. Las decisiones nuevas o los cambios de decisión se registran en `DECISIONS.md`.
- Proyecto de referencia: Mod Aurora (`sp0ts/ModAurora`, fork de Aurora, Apache 2.0). Se consulta y se porta con atribución; **no** se copia su arquitectura de reproducción (ver D-10 a D-16 y D-90 a D-92).
- No guardar secretos en el repositorio.
- Dispositivos de prueba del usuario: Samsung S24 (Android 17), LG V50 (Android 11), LG G7 (Android 9/10), DAC FiiO Q11 y TTGK Hi-MAX. Este entorno en la nube no tiene acceso a hardware de audio: las pruebas de reproducción las hace el usuario.
