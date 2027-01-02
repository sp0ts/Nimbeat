# Windows: estado del trabajo

Lo lleva el coordinador. Si la sesión se corta, otra sigue desde aquí. El plan está en [`PLAN-COMPLETO.md`](PLAN-COMPLETO.md).

## Ahora

App final en modo directo (D-351), un subagente nuevo por paso y de a uno. **Para retomar:** lee [`COMO-SE-CONSTRUYE.md`](COMO-SE-CONSTRUYE.md), mira `git log` y el resultado de GitHub, y sigue con el primer paso que no diga «Cerrado». Si dice «En curso», su avance está en los commits con su prefijo y en la columna de la derecha.

| Paso | Qué | Fases | Estado | Avance |
|---|---|---|---|---|
| P0 | Maqueta: Biblioteca en Mi música y Streaming (D-352) | W1 | Cerrado | `62b454c`. Página `#streaming` con sus estados, buscador por partes y detalles en D-353. Prueba de la maqueta completa, sin problemas |
| P1 | Base: núcleo, app, base de datos, ajustes, credenciales, idiomas, diagnóstico, mapa y GitHub | W2 | En curso | Núcleo listo y probado (textos, base, ajustes, credenciales, registro, biblioteca de muestra). Falta unirlo a la app, la caída del motor, GitHub y el mapa |
| P2 | Marco, navegación y piezas comunes | W8 | Por empezar | |
| P3 | Motor al día y reproductor | W3 | Por empezar | |
| P4 | Reproduciendo, cola, ruta, salidas, ecualizador y perfiles | W9 | Por empezar | |
| P5 | Biblioteca del PC por dentro: etiquetas, escaneo, copias | W4 | Por empezar | |
| P6 | Inicio, Biblioteca, álbum, artista, carpetas, Buscar, historial, menús y selección | W8 | Por empezar | |
| P7 | Dropbox, lectura por partes y caché; Navidrome, Jellyfin y Plex | W5a, W5b | Por empezar | |
| P8 | SMB, SFTP, FTP y WebDAV; pantallas de Fuentes | W5c, W10 | Por empezar | |
| P9 | Tidal: por dentro y sus pantallas | W6, W10 | Por empezar | |
| P10 | Playlists, importar y letras, con sus pantallas | W7, W10 | Por empezar | |
| P11 | Copias, descargas, imágenes de artistas y análisis de MQA, con sus pantallas | W7, W10 | Por empezar | |
| P12 | Ajustes completos, buscador de ajustes y asistente | W10 | Por empezar | |
| P13 | Integración con Windows y DLNA | W11 | Por empezar | |
| P14 | Versión final: instalador, aviso de versión nueva, licencias, repaso de cada botón y guía de pruebas | W12 | Por empezar | |

### Huecos entre pasos

Lo que un paso dejó sin mostrar porque su función llega después. Quien lo resuelve borra la fila.

| Control o función | Falta | Lo resuelve |
|---|---|---|

### Diferencias y pendientes

Lo que quedó distinto de la maqueta, sin hacer o sin probar.

| Qué | Por qué | Paso |
|---|---|---|

## Pendiente del usuario

| Qué | Detalle |
|---|---|
| **Firma digital** | El Control inteligente de aplicaciones bloqueó Nimbeat Lab en su PC (2026-12-24), lo que indica Windows 11. No admite excepciones por app y un certificado autofirmado no sirve. Hace falta para la W12. Opciones: Microsoft Store (MSIX), SignPath Foundation (hay que confirmar si acepta los binarios de WinUI) o un certificado OV de pago. Confirmó que hay que resolverlo sí o sí. **La elige el usuario** |
| Detalles de la W0 | El 2026-12-24 el usuario informó: Nimbeat Lab suena bien por el Q11 en exclusivo y en compartido. DSD sin probar. Para abrirla **desactivó** el Control inteligente de aplicaciones |

## Fases cerradas

| Fase | Commit | Comentario de cierre |
|---|---|---|
| W1 · Maqueta final | `9cfde6d` | **Aprobada por el usuario el 2026-12-30** (D-351). [Revisión 2](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8057883145) y [Corrección 2](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8062380957). Capturas en `maqueta/referencia/`. Menor pendiente para la app: al soltar una canción en una playlist de solo lectura, decir por qué no entra |
| W0 · Prueba técnica | `c5a591c` | Programada y verde en GitHub. El usuario la probó en su PC: suena bien por el Q11 en exclusivo y compartido. DSD sin probar |

## Herramientas para trabajar desde Linux

| Qué | Cómo |
|---|---|
| Instalar | `apt-get install -y dotnet-sdk-10.0 g++-mingw-w64-x86-64-posix nasm wine64 wine ffmpeg` |
| Ver si el C# compila | `windows/revisar.sh`, en segundos |
| Compilar el motor para Windows | Una vez `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`; después `engine/windows.sh prueba` |
| Probar la DLL en Wine | `mkdir -p /run/user/0` (sin esa carpeta Wine se cae) y, en `engine/out/windows-x64`, `LC_ALL=C.UTF-8 XDG_RUNTIME_DIR=/run/user/0 WINEDEBUG=-all wine capi_tests.exe prueba` |
| Pruebas del motor en Linux | `engine/src/test/cpp/run.sh`, con FFmpeg y soxr `host` |
| La app de verdad | Solo en GitHub: compila, mide y captura. Artefactos `nimbeat-lab-windows` y `capturas-windows` |

## Lo aprendido en la W0

- **Wine perdona errores de memoria que Windows no:** una DLL que pasa en Wine igual tiene que pasar en GitHub.
- **Nada de `thread_local` con destructor en el motor:** MinGW los destruye mal al cerrar el hilo.
- **No reemplazar los recursos de un botón que ya está en pantalla:** WinUI cierra la app. Se usan pinceles propios que cambian de color.
- **`EnableMsixTooling` tiene que seguir en el proyecto:** sin él, al publicar faltan los estilos de WinUI.
- **Una excepción después de un `await` cierra la app sin explicación:** queda en `%TEMP%\nimbeat-lab-error.txt` gracias a `UiContext`.
- **El audio virtual de GitHub no llega a 176,4 kHz**, no hay tarjeta gráfica y el vidrio sale sin desenfoque: DoP, fluidez y desenfoque se comprueban en el PC del usuario.
- **COM no se apaga mientras vive la app:** al soltarlo, Windows podía estar avisando de un DAC que se conectaba o se iba, y la app se cerraba con `0xC0000005` (corregido en `4dea591`). Se veía en 1 de cada 40 compilaciones; `windows/ci/repetir-motor.ps1 … -Desconectar` lo repite en minutos.
- **El motor de `main` (D-288 a D-298) ya está unido** y conserva `ByteSource`. Una lectura que falla devuelve −errno: así el motor sabe si repetirla. Lo que la app de Windows todavía no usa está en la tabla de `PROMPT-APP-FINAL.md`.
