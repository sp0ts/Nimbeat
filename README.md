<p align="center"><b>Español</b> · <a href="README.en.md">English</a></p>

<p align="center"><img src="docs/readme/hero-es.webp" alt="Nimbeat en tres teléfonos: la biblioteca, el reproductor con la portada a todo color y las letras sincronizadas" width="100%"></p>

<p align="center">
  <img src="https://img.shields.io/badge/estado-en%20desarrollo-C23B22" alt="Estado: en desarrollo">
  <img src="https://img.shields.io/badge/Android-9%20o%20superior-1A7A43" alt="Android 9 o superior">
  <img src="https://img.shields.io/badge/licencia-Apache%202.0-1F5FD1" alt="Licencia Apache 2.0">
  <img src="https://img.shields.io/badge/hecho%20con-IA-6B4FA0" alt="Hecho con IA">
</p>

<p align="center">
Tu música está repartida entre la nube, un servidor en casa y el teléfono.<br>
<b>Nimbeat la junta en una sola biblioteca, busca la mejor copia y te muestra qué le pasa al sonido hasta llegar a tus oídos.</b>
</p>

<p align="center"><a href="https://github.com/sp0ts/Nimbeat/releases"><b>⬇️ Descargar la versión de desarrollo</b></a></p>

> [!WARNING]
> **Esta es una versión de desarrollo y nada está verificado aún.** Ha habido pruebas puntuales en pocos equipos, pero ninguna función se considera comprobada. Puede fallar, cambiar sin aviso o perder sus datos. No la uses como tu único reproductor y empieza siempre con el volumen bajo, sobre todo con un DAC USB. Lo que sigue describe lo que Nimbeat **busca hacer** y ya tiene programado, no resultados garantizados.

## Por qué Nimbeat

- **Una biblioteca, no cinco apps.** Si un álbum está en Dropbox y también en tu servidor, lo ves una vez y suena la mejor copia.
- **El sonido no se toca sin avisarte.** La ruta de señal muestra cada paso, del archivo a la salida, y dice cuándo algo cambia el audio.
- **Motor de audio propio.** Escrito en C++ y con un driver USB propio, para hablar directo con tu DAC.
- **La portada pinta la app.** El fondo toma los colores de lo que suena, en claro y en oscuro.

## Características principales

### ☁️ Toda tu música, junta

<p><img src="docs/readme/library-es.webp" alt="Pantallas de Fuentes, Biblioteca y Playlists" width="100%"></p>

- **Nube y teléfono:** Dropbox, con varias cuentas, y las carpetas del dispositivo.
- **Servidores propios:** Navidrome y otros compatibles con Subsonic, Jellyfin y Plex.
- **Carpetas de red:** SMB, SFTP, FTP/FTPS y WebDAV.
- **Tidal**, con tu propia suscripción. Usa una API no oficial y solo aparece si la app se compiló con sus claves.
- **Copias unificadas:** reconoce la misma canción en varias fuentes, y puedes elegir qué copia suena por cola, playlist o canción.
- **Playlists:** créalas en Nimbeat, impórtalas desde un enlace público de Spotify, Apple Music o Tidal, o desde archivos M3U y PLS. Nimbeat busca esas canciones en tu biblioteca.
- **Sin conexión:** descarga en calidad máxima, intermedia o de bajo espacio.

### 🎧 Sonido sin secretos

<p><img src="docs/readme/sound-es.webp" alt="Pantallas del reproductor, la ruta de señal y el ecualizador" width="100%"></p>

- **Bit-perfect por USB:** envía el audio directo al DAC, sin pasar por el mezclador de Android.
- **DSD** nativo o por DoP, y conversión a PCM si tu equipo no lo admite.
- **Ruta de señal:** fuente, archivo, decodificación, procesamiento, volumen y salida, paso por paso.
- **Ecualizador** de 5, 10 y 15 bandas o paramétrico, uno por cada salida, con correcciones de [AutoEQ](https://github.com/jaakkopasanen/AutoEq) para miles de audífonos.
- **Más ajustes finos:** crossfeed, balance, ReplayGain y reproducción sin pausas entre canciones.
- **Muchas salidas:** DAC USB, cable, Bluetooth con elección de códec, Quad DAC de LG, Chromecast y UPnP/DLNA.
- **Formatos:** FLAC, ALAC, WAV, AIFF, APE, WavPack, TTA, MP3, AAC, Opus, Vorbis, DSF y DFF. También detecta MQA, aunque no lo decodifica.

### 🎤 Hecho para escuchar

<p><img src="docs/readme/listen-es.webp" alt="Página de álbum, reproductor y letras sincronizadas en modo claro" width="100%"></p>

- **Letras sincronizadas** del archivo, de un `.lrc`, de Tidal o de [LRCLIB](https://lrclib.net). También puedes editarlas y sincronizarlas a mano.
- **Modo claro y oscuro**, con colores tomados de la portada.
- **Dos perfiles al empezar:** *Audiófilo*, con todas las opciones a la vista, y *Esencial*, con ajustes que funcionan solos.
- **Android Auto, widgets** e historial de escucha.
- **En español y en inglés.**

### 📱 También en tableta y en horizontal

<p><img src="docs/readme/tablet.webp" alt="Reproductor en una tableta, con las letras a la izquierda y los controles a la derecha" width="100%"></p>

<sub>Las imágenes son capturas de la interfaz real (0.1.0-dev60), generadas en pruebas automáticas y con una biblioteca de ejemplo. Las portadas son ilustraciones hechas para las pruebas, no las originales, y las letras son de muestra.</sub>

## Lo que podría venir

Son ideas y planes, sin fecha ni promesa. Lo primero es comprobar bien lo que ya existe.

| | Posible avance |
|---|---|
| ☁️ **Más nubes** | OneDrive, después Box y Google Drive |
| 🪟 **Windows** | El mismo motor, con salida WASAPI exclusiva y ASIO |
| 🛍️ **Google Play** | Publicación oficial, cuando la app esté madura |
| 🎛️ **Más equipos** | Pruebas con más teléfonos y más DAC USB |
| 💾 **Copia de ajustes** | Llevar tu configuración a otro teléfono |

El detalle está en el [roadmap](docs/ROADMAP.md). Si pruebas Nimbeat, cuéntanos qué falló y con qué teléfono y DAC en [Issues](https://github.com/sp0ts/Nimbeat/issues): es lo que más ayuda en esta etapa.

## Hecho con IA

Nimbeat se hizo **con inteligencia artificial**. El código, el diseño y la documentación se escribieron con [Claude](https://claude.com/claude-code), de Anthropic. Las ideas, las decisiones y las pruebas en equipos reales son de [@sp0ts](https://github.com/sp0ts). Lo decimos para que sepas cómo se construyó y lo revises con ese criterio. Cada decisión está escrita en [`docs/DECISIONS.md`](docs/DECISIONS.md).

## Créditos y agradecimientos

Nimbeat existe gracias a personas que compartieron su trabajo. **Gracias.**

**Código que tomamos y adaptamos**

- **[Aurora](https://github.com/nessli420/aurora)**, de nessli420, y **Mod Aurora**, su fork hecho por sp0ts (Apache 2.0). De ahí vienen el lector de etiquetas, el respaldo por nombre de carpeta y el cliente de Dropbox. Cada archivo portado lo indica en su encabezado. Aurora fue el punto de partida de esta idea.

**Proyectos de los que aprendimos, sin copiar su código**

- **decent-player** (MIT): su driver USB, incluido en Mod Aurora, fue la referencia para escribir el nuestro.
- **[python-tidal](https://github.com/EbbLabs/python-tidal)** (LGPL 3): la referencia para entender la API de Tidal.
- **[bs2b](https://bs2b.sourceforge.net/)** y el método de Benjamin Bauer: los parámetros del crossfeed.
- ***Audio EQ Cookbook***, de Robert Bristow-Johnson: las fórmulas de los filtros del ecualizador.

**Datos abiertos que se consultan en internet**

- **[AutoEQ](https://github.com/jaakkopasanen/AutoEq)** (MIT), de Jaakko Pasanen, y quienes miden los audífonos.
- **[LRCLIB](https://lrclib.net)**: las letras.
- **[MusicBrainz](https://musicbrainz.org)**, **[Wikidata](https://www.wikidata.org)**, **[Wikimedia Commons](https://commons.wikimedia.org)** y **[fanart.tv](https://fanart.tv)**: los artistas y sus fotos.

### Licencias de terceros

<details>
<summary>Ver todas las bibliotecas y sus licencias</summary>

<br>

| Proyecto | Para qué se usa | Licencia |
|---|---|---|
| [FFmpeg](https://ffmpeg.org) 8.0.4 | Decodificar el audio | LGPL 2.1 o posterior |
| [libsoxr](https://sourceforge.net/projects/soxr/) 0.1.3 | Convertir la frecuencia | LGPL 2.1 o posterior |
| [libopus](https://opus-codec.org) 1.5.2 | Descargas de bajo espacio | BSD de 3 cláusulas |
| [AndroidX, Jetpack Compose, Room y Media3](https://developer.android.com/jetpack) | Interfaz, base de datos y sesión multimedia | Apache 2.0 |
| [Kotlin y kotlinx.coroutines](https://kotlinlang.org) | Lenguaje y tareas en segundo plano | Apache 2.0 |
| [OkHttp](https://square.github.io/okhttp/) | Red | Apache 2.0 |
| [Haze](https://github.com/chrisbanes/haze) | Efecto de vidrio | Apache 2.0 |
| [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) | Códec Bluetooth | Apache 2.0 |
| [smbj](https://github.com/hierynomus/smbj) | Carpetas SMB | Apache 2.0 |
| [Apache Commons Net](https://commons.apache.org/proper/commons-net/) | Carpetas FTP | Apache 2.0 |
| [JSch](https://github.com/mwiede/jsch) (fork de mwiede) | Carpetas SFTP | BSD |
| [Bouncy Castle](https://www.bouncycastle.org/), [mbassador](https://github.com/bennidi/mbassador) y [SLF4J](https://www.slf4j.org/) | Dependencias de smbj | MIT |
| [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) y [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) | Tipografías ([textos de licencia](docs/licencias/)) | SIL OFL 1.1 |
| [Google Cast SDK](https://developers.google.com/cast) | Chromecast | Propietaria de Google |

- **FFmpeg** se compila sin componentes GPL ni *nonfree* y se enlaza de forma dinámica (bibliotecas `.so` separadas dentro del APK). El código fuente se obtiene del repositorio oficial, con la etiqueta y la configuración exactas de [`engine/ffmpeg/build.sh`](engine/ffmpeg/build.sh). **libopus** queda dentro de `libavcodec.so`.
- **libsoxr** también se enlaza de forma dinámica. Su origen y configuración están en [`engine/soxr/build.sh`](engine/soxr/build.sh).
- **Código portado de Mod Aurora:** [`library/…/tags/`](library/src/main/java/app/nimbeat/library/tags/), [`PathTags.kt`](library/src/main/java/app/nimbeat/library/PathTags.kt), [`DropboxAuth.kt` y `DropboxClient.kt`](library/src/main/java/app/nimbeat/library/dropbox/). Cambios de Nimbeat en el lector de etiquetas: DFF, ISRC, MusicBrainz (UFID) y otro paquete.
- **Tidal, Subsonic, Jellyfin y Plex:** implementación propia. Las claves de cliente de Tidal no están en el repositorio.
- **AutoEQ y LRCLIB** se consultan en internet al usarlos. Sus datos no vienen en el APK.

</details>

## Para desarrolladores

<details>
<summary>Compilar y probar</summary>

<br>

Requisitos: JDK 21, Android SDK 36, NDK 28.2.13676358 y CMake 3.31.6. Crea `local.properties` con `sdk.dir=...`.

FFmpeg y libsoxr se compilan una sola vez desde su código fuente (unos minutos) y necesitan `cmake` en el `PATH`; el del SDK sirve. Quedan en `engine/ffmpeg/out/` y `engine/soxr/out/`, que no se suben al repositorio. Si cambia uno de los `build.sh`, hay que volver a compilar.

```bash
ANDROID_HOME=/ruta/al/sdk PATH="/ruta/al/sdk/cmake/3.31.6/bin:$PATH" engine/ffmpeg/build.sh all
```

```bash
ANDROID_HOME=/ruta/al/sdk PATH="/ruta/al/sdk/cmake/3.31.6/bin:$PATH" engine/soxr/build.sh all
```

```bash
./gradlew :app:assembleRelease :lab:assembleRelease
```

Pruebas del motor en el PC (Linux o macOS; usan el `ffmpeg` del sistema para generar los archivos de prueba):

```bash
engine/src/test/cpp/run.sh
```

</details>

- **Dónde está cada cosa:** app en `app/`, biblioteca y fuentes en `library/`, motor nativo en `engine/` y la app de diagnóstico Nimbeat Lab en `lab/`.
- **Documentos:** [mapa del código](docs/mapa/README.md) · [decisiones](docs/DECISIONS.md) · [roadmap](docs/ROADMAP.md) · [guías de prueba](docs/fase0/PRUEBAS.md)

## Licencia

[Apache 2.0](LICENSE). Nimbeat es un proyecto independiente, sin relación con Dropbox, Tidal, Spotify, Apple, Google, Plex, Jellyfin, Navidrome, LG, FiiO ni las demás marcas que se nombran aquí. Cada marca es de su dueño. Usa Nimbeat con música que tengas derecho a escuchar.
