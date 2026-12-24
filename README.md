# Nimbeat
🎵☁️ A music player that brings together your songs from multiple cloud storage services in one app.

Reproductor para Android centrado en bibliotecas en la nube y servidores propios, audio bit-perfect a DAC USB, DSD, ecualizador y ruta de señal.

- Decisiones: [`docs/DECISIONS.md`](docs/DECISIONS.md) · Roadmap: [`docs/ROADMAP.md`](docs/ROADMAP.md)
- Mapa del código (qué archivo tocar para cada cambio): [`docs/mapa/README.md`](docs/mapa/README.md)
- App: `app/` (`app.nimbeat`). Diagnóstico: `lab/` (Nimbeat Lab). Motor nativo: `engine/`.
- Guías de prueba: [`docs/fase0/PRUEBAS.md`](docs/fase0/PRUEBAS.md) · [`docs/fase1/PRUEBAS-1a.md`](docs/fase1/PRUEBAS-1a.md)

## Compilar

Requisitos: JDK 21, Android SDK 36, NDK 28.2.13676358 y CMake 3.31.6. Crea `local.properties` con `sdk.dir=...`.

FFmpeg (con libopus, desde la dev40 también necesita `cmake` en el `PATH`) y libsoxr se compilan una vez desde su código fuente (unos minutos). Si cambia `engine/ffmpeg/build.sh` hay que volver a compilarlo. Quedan en `engine/ffmpeg/out/` y `engine/soxr/out/`, que no se suben al repositorio. libsoxr necesita `cmake` en el `PATH` (el del SDK sirve):

```bash
ANDROID_HOME=/ruta/al/sdk engine/ffmpeg/build.sh all
```

```bash
ANDROID_HOME=/ruta/al/sdk PATH="/ruta/al/sdk/cmake/3.31.6/bin:$PATH" engine/soxr/build.sh all
```

```bash
./gradlew :app:assembleRelease :lab:assembleRelease
```

Pruebas del motor en el PC (Linux o macOS; necesitan el `ffmpeg` del sistema para generar los archivos de prueba):

```bash
engine/src/test/cpp/run.sh
```

## Licencias de terceros

- [FFmpeg](https://ffmpeg.org) 8.0.4 (libavcodec, libavformat, libavutil, libswresample): LGPL 2.1 o posterior. Se compila sin componentes GPL ni *nonfree* y se enlaza de forma dinámica (bibliotecas `.so` separadas dentro del APK). El código fuente se obtiene del repositorio oficial con la etiqueta indicada en `engine/ffmpeg/build.sh`, que también contiene la configuración exacta usada.
- [libopus](https://opus-codec.org) 1.5.2 (codificador de las descargas en Bajo espacio, D-148): BSD de 3 cláusulas. Se compila estática dentro de `libavcodec.so` con `engine/ffmpeg/build.sh`.
- [libsoxr](https://sourceforge.net/projects/soxr/) 0.1.3 (remuestreo): LGPL 2.1 o posterior. Se enlaza de forma dinámica (`libsoxr.so` dentro del APK). El código fuente y la configuración están en `engine/soxr/build.sh`.
- Lector de etiquetas (`library/src/main/java/app/nimbeat/library/tags/`) y respaldo por ruta (`PathTags.kt`): portados de [Mod Aurora](https://github.com/sp0ts/ModAurora), fork de [Aurora](https://github.com/nessli420/aurora), Apache 2.0. Cada archivo portado lo indica en su encabezado. Cambios de Nimbeat: DFF, ISRC, MusicBrainz (UFID) y otro paquete.
- Cliente de Dropbox (`library/src/main/java/app/nimbeat/library/dropbox/DropboxAuth.kt` y `DropboxClient.kt`): portado de Mod Aurora, Apache 2.0, con la misma indicación en el encabezado.
- Ecualizador: fórmulas de filtros de Robert Bristow-Johnson (*Audio EQ Cookbook*) y crossfeed según el método de Bauer con los parámetros de [bs2b](https://bs2b.sourceforge.net/); implementación propia. La búsqueda de audífonos usa los resultados de [AutoEQ](https://github.com/jaakkopasanen/AutoEq) (MIT), que se descargan al usarla y no vienen en el APK.
- Tidal (`library/src/main/java/app/nimbeat/library/tidal/`): implementación propia de la API no oficial de Tidal, escrita a partir de su comportamiento (direcciones y parámetros), con [python-tidal](https://github.com/tamland/python-tidal) (LGPL 3) como referencia de esa API; no se copia su código. Las claves de cliente no están en el repositorio: se agregan al compilar (D-132).
- Letras: [LRCLIB](https://lrclib.net) (base abierta y gratuita, sin clave) se consulta en internet si está activado; las letras no vienen en el APK (D-133).
- [Room](https://developer.android.com/jetpack/androidx/releases/room), AndroidX, Media3 y [OkHttp](https://square.github.io/okhttp/): Apache 2.0.
- Carpetas de red (D-135): [smbj](https://github.com/hierynomus/smbj) (SMB) y [Apache Commons Net](https://commons.apache.org/proper/commons-net/) (FTP): Apache 2.0; [JSch](https://github.com/mwiede/jsch) (SFTP, fork de mwiede): licencia BSD; [Bouncy Castle](https://www.bouncycastle.org/) (cifrado que usa smbj): licencia MIT; [mbassador](https://github.com/bennidi/mbassador) y [SLF4J](https://www.slf4j.org/) (dependencias de smbj): MIT. Servidores (Subsonic, Jellyfin, Plex): implementación propia sobre sus API públicas.
- Tipografías [Manrope](https://github.com/googlefonts/manrope) y [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) (`app/src/main/res/font/`): SIL Open Font License 1.1. Los textos de las licencias están en `docs/licencias/`.
