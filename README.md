# Nimbeat
🎵☁️ A music player that brings together your songs from multiple cloud storage services in one app.

Reproductor para Android centrado en bibliotecas en la nube y servidores propios, audio bit-perfect a DAC USB, DSD, ecualizador y ruta de señal.

- Decisiones: [`docs/DECISIONS.md`](docs/DECISIONS.md) · Roadmap: [`docs/ROADMAP.md`](docs/ROADMAP.md)
- App: `app/` (`app.nimbeat`, pantalla provisional de la fase 1). Diagnóstico: `lab/` (Nimbeat Lab). Motor nativo: `engine/`.
- Guías de prueba: [`docs/fase0/PRUEBAS.md`](docs/fase0/PRUEBAS.md) · [`docs/fase1/PRUEBAS-1a.md`](docs/fase1/PRUEBAS-1a.md)

## Compilar

Requisitos: JDK 21, Android SDK 36, NDK 28.2.13676358 y CMake 3.31.6. Crea `local.properties` con `sdk.dir=...`.

FFmpeg se compila una vez desde su código fuente (solo audio, unos minutos). Queda en `engine/ffmpeg/out/`, que no se sube al repositorio:

```bash
ANDROID_HOME=/ruta/al/sdk engine/ffmpeg/build.sh all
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
