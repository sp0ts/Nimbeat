# Equipos de la red: Chromecast y DLNA

**Qué hace:** encuentra los equipos de la red, les sirve cada canción (intacta o convertida) y los controla.

Ruta base: `app/src/main/java/app/nimbeat/remote/`. La lista que se ve en pantalla está en [Sonido y salidas](sonido-y-salidas.md).

| Cambio | Archivo | Símbolo | Línea |
|---|---|---|---|
| Buscar equipos | `RemoteDevices.kt` | `RemoteDevices.refresh`, `RemoteDevices.watch` | 63-85, 53-56 |
| Conectarse a uno | `RemoteDevices.kt` | `RemoteDevices.connect` | 102-108 |
| Qué formatos acepta un Chromecast | `Formats.kt` | `CAST`, `CAST_RATES` | 40, 42 |
| Qué formatos acepta un equipo DLNA | `Formats.kt` | `capsFromProtocolInfo`, `ALIASES` | 113-126, 46-58 |
| Decidir si va intacta o convertida | `Formats.kt` | `plan` | 89-110 |
| Preparar y publicar una canción | `Publisher.kt` | `Publisher.prepare` | 54-93 |
| Conversión a WAV o L16 | `Converted.kt` | `ConvertedBody` | 18-114 |
| Servidor que entrega el audio | `MediaServer.kt` | `MediaServer` | 22-192 |
| Órdenes a un Chromecast | `Cast.kt` | `CastRenderer` | 149-224 |
| Búsqueda y conexión de Chromecast | `Cast.kt` | `CastLink` | 52-143 |
| Órdenes a un equipo DLNA | `Dlna.kt` | `DlnaRenderer` | 182-322 |
| Búsqueda de equipos DLNA | `Dlna.kt` | `Ssdp` | 28-82 |
| Lo que todo equipo debe saber hacer | `Renderer.kt` | `Renderer` | 35-53 |
| Pasar la reproducción a un equipo | `Player.kt` | `selectTarget`, `remoteStart` | 2744-2783, 2817-2865 |
| → si no llega a sonar, queda en su punto | `Player.kt` | `remoteWaits` | 2868-2875 |
| Encadenar la siguiente en el equipo | `Player.kt` | `remoteQueueNext`, `remoteAdvanced` | 2878-2905, 2968-2986 |
| Seguir su estado | `Player.kt` | `pollRemote` | 2907-2965 |
| Opción «Formato: Siempre PCM» | `Player.kt` | `setRemoteAlwaysPcm` | 696 |

## Antes de tocar

- Para otro tipo de equipo, implementa `Renderer` y conéctalo en `RemoteDevices.connect`: el resto no cambia.
- Con el ecualizador o ReplayGain activos la canción se convierte siempre, porque el equipo no los aplica (D-126).
- Una Pausa o un Detener mientras se conecta o carga queda en `halted`; `remoteStart` la mira antes de mandar la canción y la borra al cumplirla.
- **Cómo comprobarlo:** `RemoteTest.kt` y `PlayerOrdersTest.kt` (con un equipo de mentira). La búsqueda y la reproducción solo se comprueban en tu red.
