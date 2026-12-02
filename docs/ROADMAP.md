# Nimbeat: roadmap

Cada fase termina con: compilación limpia, tests, prueba en un dispositivo real y un resumen de lo hecho. Las decisiones de referencia están en [`DECISIONS.md`](DECISIONS.md).

Leyenda: ⬜ pendiente · 🟦 en curso · ✅ hecho

---

## Fase 0: Prueba técnica de los riesgos 🟦
Objetivo: validar lo difícil **antes** de construir encima.

Estado (2026-12-02): la app de laboratorio **Nimbeat Lab** (`app/`) y el motor (`engine/`) están listos para probarse en los teléfonos; las instrucciones están en [`fase0/PRUEBAS.md`](fase0/PRUEBAS.md). Las pruebas del motor en el PC (`engine/src/test/cpp/run.sh`) verifican DSF y DFF a DoP y a DSD nativo, PCM de 24 bits sin pérdida y el parseo de descriptores UAC2. Falta: resultados en hardware real.

- Esqueleto del proyecto: Gradle, módulos, NDK/CMake e integración continua de compilación.
- App de prueba mínima que reproduce un FLAC 24/96 local:
  - al **Q11 por USB directo** (driver propio, UAC2, feedback asíncrono);
  - al **Q11 por la API bit-perfect de Android 14+** en el S24.
- **DSD64 por DoP** y **DSD nativo** al Q11.
- **LG G7 / V50:** investigar el modo Hi-Fi del Quad DAC desde una app externa, y el MQA.
- **Verificación de bit-perfect:** archivo de prueba con patrón conocido (por ejemplo una firma MQA o un patrón en los bits menos significativos) y lectura del formato negociado. Si el DAC no lo informa, se compara con la reproducción de UAPP.
- **Resultado:** informe con lo que funciona en cada teléfono. Puede ajustar D-20 a D-32.

## Fase 1: Motor de audio ⬜
- Tubería en C++: fuente → decodificador FFmpeg o lector DSD → ring buffer → salida (D-10 a D-14).
- Interfaz de salida común y las salidas USB directo, Android bit-perfect y Android sistema.
- Gapless, seek, cola, cambios de formato y desconexión o reconexión del DAC.
- `MediaSessionService` + `SimpleBasePlayer` (notificación, pantalla de bloqueo, Bluetooth).
- Primera versión de la **ruta de señal**, con datos reales del motor.
- Tests del motor con archivos de referencia (gapless, formatos y cálculo de posición).

## Fase 2: Biblioteca, Dropbox, OneDrive y modo sin conexión ⬜
- Base de datos Room con FTS y el modelo pista canónica / instancias (D-50, D-51).
- Fuente **Dropbox**: OAuth PKCE, listado incremental, lector de etiquetas por Range, portadas y enlaces temporales.
- Fuente **OneDrive** (Graph: delta y descargas con Range).
- Archivos locales del teléfono (MediaStore y SAF).
- Caché de streaming y **descargas sin conexión** (D-47).
- Escaneo con progreso visible, reanudable y cancelable.

## Fase 3: Interfaz de usuario ⬜ (el diseño se conversa en paralelo desde ya)
- Sistema de diseño: tipografía, color dinámico según la portada, movimiento y componentes.
- Navegación, biblioteca (álbumes, artistas, canciones, carpetas), búsqueda y pantalla de reproducción.
- Pantalla de la ruta de señal y estado del DAC.
- Estados vacíos, de carga y de error cuidados; tableta en horizontal.

## Fase 4: Chromecast y UPnP/DLNA ⬜
- Servidor HTTP local que sirve el archivo original o una conversión.
- Cast SDK: emisor, cola remota y conversión de DSD a PCM.
- UPnP: descubrimiento SSDP, control AVTransport y RenderingControl, y negociación de formatos.
- Selector de salida unificado: dispositivo, USB, Cast o DLNA.

## Fase 5: Ecualizador ⬜
- Gráfico de 5, 10 y 15 bandas y paramétrico (D-60, D-61).
- Preamplificación automática y curva de respuesta en vivo.
- Importar AutoEQ y Equalizer APO; presets por dispositivo de salida.
- ReplayGain (pista y álbum), que también desactiva el bit-perfect.

## Fase 6: Playlists unificadas e importación ⬜
- Motor de emparejamiento (D-52), con pantalla para revisar y vincular canciones sin emparejar.
- Playlists unificadas; importar M3U y las playlists de los servidores.
- Importar desde **Spotify, Tidal y Apple Music** (D-55).
- Elección de la mejor copia al reproducir (D-53).

## Fase 7: Más fuentes ⬜
Navidrome/Subsonic → Jellyfin → Plex → FTP/SFTP/SMB/WebDAV → Box → Google Drive (D-40, D-43).

## Fase 8: Pulido y publicación ⬜
- Detección de MQA (D-31), letras sincronizadas, Android Auto y widgets.
- Requisitos para producción: revisión de la app de Dropbox, política de privacidad en `nimbeat.app`, ficha de Play y firma de la app.
- Cuando corresponda: auditoría de Google Drive (CASA).

## Futuro
- **Windows:** reutilizar el núcleo en Kotlin y el motor en C++, con salida WASAPI en modo exclusivo y ASIO.
