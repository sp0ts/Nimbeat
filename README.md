# Nimbeat
🎵☁️ A music player that brings together your songs from multiple cloud storage services in one app.

Reproductor para Android centrado en bibliotecas en la nube y servidores propios, audio bit-perfect a DAC USB, DSD, ecualizador y ruta de señal.

- Decisiones: [`docs/DECISIONS.md`](docs/DECISIONS.md) · Roadmap: [`docs/ROADMAP.md`](docs/ROADMAP.md)
- Fase 0 (en curso): app de laboratorio en `app/`, motor nativo en `engine/`. Guía de pruebas: [`docs/fase0/PRUEBAS.md`](docs/fase0/PRUEBAS.md)

## Compilar

Requisitos: JDK 21, Android SDK 36, NDK 28.2.13676358 y CMake 3.31.6. Crea `local.properties` con `sdk.dir=...`.

```bash
./gradlew :app:assembleRelease
```

Pruebas del motor en el PC (Linux o macOS):

```bash
engine/src/test/cpp/run.sh
```

## Licencias de terceros

- [dr_flac y dr_wav](https://github.com/mackron/dr_libs) de David Reid: dominio público o MIT-0.
