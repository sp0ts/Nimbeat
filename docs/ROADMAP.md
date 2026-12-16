# Nimbeat: roadmap

Cada fase termina con: compilación limpia, tests, prueba en un dispositivo real y un resumen de lo hecho. Las decisiones de referencia están en [`DECISIONS.md`](DECISIONS.md).

Leyenda: ⬜ pendiente · 🟦 en curso · ✅ hecho

---

## Fase 0: Prueba técnica de los riesgos 🟦 (0a ✅, 0b pospuesta)
Objetivo: validar lo difícil **antes** de construir encima.

App de laboratorio **Nimbeat Lab** (ahora en `lab/`) y motor (`engine/`). Instrucciones: [`fase0/PRUEBAS.md`](fase0/PRUEBAS.md). Las pruebas del motor en el PC (`engine/src/test/cpp/run.sh`) verifican DSF y DFF a DoP y a DSD nativo, PCM de 24 bits sin pérdida y el parseo de descriptores UAC2.

**0a. Samsung S24 + FiiO Q11 ✅ (cerrada el 2026-12-03)**
- USB directo: PCM 16/44,1, 24/96 y 24/192, DoP y DSD nativo.
- Bit-perfect oficial de Android 14+ (D-21), con DoP como prueba de integridad (D-73).
- Robustez: desconectar y reconectar el DAC, negar el permiso, formatos no admitidos.
- **Resultados (2026-12-02 y 03):** ✅ USB directo PCM cumple el criterio (24/96 completo, 0 silencios, frecuencia confirmada). ✅ DSD nativo hasta DSD256. ✅ DoP DSD128 (bit-perfect verificado). ✅ Modo compartido sin remuestreo a 44,1 y 96 kHz (`dumpsys`). ✅ Robustez (desconexión del cable, permiso negado, audio atascado). ❌ El S24 no ofrece el bit-perfect de Android con el Q11 (D-21). ❌ Android no recupera el DAC sin reconectar el cable, de ahí los modos de D-27.
- **Criterio para seguir con el driver propio:** FLAC 24/96 varios minutos sin silencios y con la frecuencia confirmada por el DAC. Si tras dos rondas de ajustes no se logra, plan B: portar el núcleo del driver de decent-player (MIT) como salida de nuestro motor.

**0b. LG G7/V50 y segundo DAC (pospuesta)**
- USB directo en Android 9, 10 y 11; Quad DAC (sonda, AAudio exclusivo, comparación con UAPP, `dumpsys media.audio_flinger`); DAC ALC5686.

## Fase 1: Motor de audio ✅ (aprobada el 2026-12-03, cerrada el 2026-12-14)
Se crea la app real (`app.nimbeat`) con una pantalla de reproducción provisional (carpeta del teléfono → cola → reproducción y ruta de señal); Nimbeat Lab sigue como app de diagnóstico. FFmpeg para todo el PCM (D-12). Incluye conversión de DSD a PCM, remuestreo con libsoxr y volumen (D-26) porque los modos de D-27 los necesitan. Orden: **1a** núcleo del motor → **1b** cola, gapless y seek → **1c** modos del DAC y volumen → **1d** sesión multimedia y ruta de señal.

**1a. Núcleo del motor ✅ (2026-12-03)** · guía: [`fase1/PRUEBAS-1a.md`](fase1/PRUEBAS-1a.md)
- FFmpeg 8.0.4 (LGPL, solo audio) para todo el PCM; lectores propios de DSF y DFF. Mono se duplica a estéreo; más de 2 canales da un error claro.
- Salidas: Exclusivo (USB directo), Compartido (AAudio pidiendo el mezclador a la frecuencia del archivo) y Sistema (AAudio).
- App real `app.nimbeat` 0.1.0-dev1 con pantalla provisional (archivo, salida, ruta de señal, estadísticas e informe). Nimbeat Lab pasa al módulo `lab/`.
- Pruebas en el PC: decodificación exacta bit a bit de FLAC, ALAC, WavPack, AIFF, W64, TTA y WAV; duración exacta de MP3, Opus, Vorbis y AAC.
- **Resultado en S24 + Q11:** Exclusivo con FLAC 16/44,1, 24/88,2 y 24/96 (frecuencia confirmada, 0 silencios) y DSD128 nativo elegido solo; Compartido sin remuestreo a 44,1 y 96 kHz, 88,2 kHz remuestreado como se esperaba; desconexión en Compartido sin pasar al altavoz; Sistema bien. Otros formatos (MP3, AAC, ALAC, APE…) quedan cubiertos por las pruebas en el PC; el usuario los probará cuando tenga los archivos.

**1b. Cola, gapless y seek ✅ (2026-12-03, probada en el S24)** · guía: [`fase1/PRUEBAS-1b.md`](fase1/PRUEBAS-1b.md)
- Cola desde una carpeta (con subcarpetas, orden natural) o desde varios archivos; anterior, siguiente, salto a cualquier pista.
- Gapless (D-13): la siguiente pista se encadena en la misma cola si el formato cabe; si no, la salida se reabre en el límite exacto.
- Seek exacto a la muestra, pausa con la salida abierta y rampas de 10 ms (D-29); posición calculada con lo que consumió la salida.
- Pruebas en el PC: dos FLAC partidos en un punto arbitrario salen idénticos a la señal continua; cambio de frecuencia en el límite; seek, pausa y salto; sin carreras de datos (ThreadSanitizer).
- S24 + Q11 (dev2): gapless MP3 → OGG → WAV en Exclusivo, saltos sin cerrar la salida, cambio de formato 96 → 44,1 kHz, pausa, seek y selección de punto: bien.
- MP3/OGG cortados en Compartido: el motor entregaba todo; la prueba de la dev3 mostró que es Android a 24 bit con 44,1 kHz (también con FLAC), no a 16 ni 32. Corregido en la dev4: más de 16 bit va a 32 bit (D-109).
- Dato: tras usar el DAC en Exclusivo, en una ocasión Android no volvió a sonar ni desconectando; con otro cable sí.

**1c. Modos del DAC, volumen y conversión ✅ (2026-12-03, probada con el HiMAX y el Q11)** · guía: [`fase1/PRUEBAS-1c.md`](fase1/PRUEBAS-1c.md)
- Modo **Automático** del DAC (D-27), ahora por defecto: compartido mientras alcance, exclusivo con DSD o con frecuencias que Android no ofrece, y ahí se queda hasta reconectar el cable.
- **Remuestreo** con libsoxr 0.1.3 (LGPL, dinámica) cuando la salida no admite la frecuencia (D-15, D-111). En Compartido, 88,2 kHz se convierte a 96 kHz en Nimbeat y Android ya no remuestrea.
- **DSD → PCM** propio (D-30, D-110) para Compartido, Sistema y Exclusivo con volumen por software.
- **Volumen** (D-26, D-112): Automático / Solo el DAC / Software; volumen del DAC por USB si lo acepta; volumen digital en 64 bits con dither; botones del teléfono en exclusivo.
- Ruta de señal con la conversión y el volumen; ajustes guardados entre sesiones.
- Pruebas en el PC: 88,2 → 96 kHz con 140 dB de SNR y sin retardo; gapless remuestreado idéntico a la señal continua; seek remuestreado en fase; DSD64 → PCM con amplitud y fase exactas; volumen con dither y regreso bit a bit al 100 %; sin carreras de datos (ThreadSanitizer).
- S24 + DAC HiMAX (44,1/48 kHz, volumen USB de −24 a 0 dB), dev5: Automático pasa a Exclusivo con 88,2 kHz (soxr a 48 kHz); volumen por USB en el DAC; Compartido 88,2 → 96 kHz, DSD128 y DSD256 convertidos; Sistema bien. Fallos encontrados, corregidos en la dev6:
  - Salto de un FLAC 88,2 remuestreado a un DSD128 convertido sin reabrir la salida (mismo cable de 96 kHz): ruido blanco. El motor decidía cómo leer el DSD por el cable abierto y no por la pista.
  - Gapless con conversión cuando la pista siguiente llega después de terminar de decodificar la actual (pistas cortas): pequeña discontinuidad. Ahora se espera mientras quedan más de 200 ms en la cola.
  - DSD en Exclusivo con un DAC sin DSD: error. Ahora se convierte a PCM (D-113).
  - 44,1 kHz en Exclusivo con el HiMAX sonaba mal (48 kHz bien), resuelto en la dev8 (ver abajo). La dev6 envía la frecuencia exacta (antes faltaban 0,02 frames por segundo) y vuelve a fijarla si el DAC la cambia al activar el alt setting.
- dev6 en el HiMAX: el DSD128 en Exclusivo se convierte a PCM 48 kHz (D-113) bien. 44,1 kHz sigue saturado y con ruido desde el inicio (frecuencia exacta y confirmada; UAPP lo reproduce bien). Todos los fallos fueron con los alt de 16 y 32 bit y todo lo que anduvo fue por el de 24 bit: la dev7 trae un selector temporal para forzar el alt y separar frecuencia de formato. También reabre el DAC si la conexión anterior ya no existe (en la dev6 quedaba "El DAC se desconectó" hasta cambiar de salida).
- dev7 en el HiMAX: a 44,1 kHz suena mal con los tres alt (16, 24 y 32 bit): bajos mal definidos, sonido comprimido o saturado. Se descarta el formato. Causa probable: Nimbeat elegía el reloj del DAC según la primera interfaz de audio, que en el HiMAX es la del micrófono; si la reproducción tiene otro reloj, este seguía en 48 kHz. La dev8 usa el reloj de la terminal de reproducción y el informe muestra los relojes y terminales del DAC.
- dev8 en el HiMAX: **confirmado y resuelto**. El DAC tiene dos relojes: 27 para los micrófonos y 30 para la reproducción. Con el 30, 44,1 kHz suena bien con los tres alt, y además el DAC resulta admitir 44,1, 48, 96, 192 y 384 kHz (antes se leían las frecuencias del reloj del micrófono: 44,1 y 48). La dev9 quita el selector temporal.
- dev10: reloj del DAC robusto (D-114): árbol de reloj por alt, selectores entre cristales, comprobación de validez y deducción cuando falta la terminal. Reloj a mano en Salida · Avanzado (D-115). Pruebas en el PC con un DAC simulado: selector con dos cristales (44,1 → un cristal, 96 → el otro), reloj que no queda válido, terminal inexistente con micrófono y modo manual.

**1d. Sesión multimedia y ruta de señal ✅ (2026-12-04, probada en el S24)** · guía: [`fase1/PRUEBAS-1d.md`](fase1/PRUEBAS-1d.md)
- Sesión Media3 (D-16, D-116): `MediaSessionService` + `SimpleBasePlayer` sobre el reproductor. Notificación con portada, pantalla de bloqueo, Bluetooth y reproducción en segundo plano. El reproductor vive con el proceso.
- Botones de volumen con la app cerrada en exclusivo (sesión de volumen remoto, 30 pasos de 2 dB).
- Foco de audio (pausa con otras apps y llamadas, retoma tras una interrupción pasajera), pausa al desconectar audífonos o Bluetooth, pausa larga de 5 minutos que cierra la salida (D-29) y CPU despierta mientras suena por USB.
- Título, artista, álbum y portada provisionales (lector de Android) en la notificación y en la pantalla.
- **Ruta de señal** con datos reales del motor: hecha en la 1a a 1c (formato negociado, frecuencia confirmada, reloj, conversión y volumen).
- Pruebas en el PC: posición siempre en el tiempo de la pista, con remuestreo, gapless, seek, DSD → PCM y latencia de la salida. Encontraron un fallo: en gapless con remuestreo, la pista siguiente empezaba a contar ~8 ms antes de que terminara de sonar la anterior (retardo del filtro). Corregido: error 0,00 ms. Gapless, formatos y seek ya estaban cubiertos.
- S24 + Q11 (dev11): las cinco pruebas de la guía, bien (segundo plano con la pantalla apagada en Exclusivo, notificación, volumen con la app cerrada, foco de audio, Bluetooth y pausa larga).
- HiMAX (dev11): reloj Auto, 27 y 30 en Avanzado, bien. Sin diferencia audible al elegir el 27: es lo esperado, porque ese DAC no tiene selector y la reproducción siempre usa el reloj 30; elegir el 27 solo cambia qué reloj recibe la frecuencia, y el 30 seguramente ya estaba a la correcta de antes (con otra frecuencia previa volvería a sonar mal, como en la dev7).

## Fase 2: Biblioteca, Dropbox y modo sin conexión 🟦 (aprobada el 2026-12-14)
Orden: 2a → 2b → 2c. OneDrive (antes 2d) pasa a la fase 7 (D-120).

**2a. Biblioteca y carpetas del teléfono ✅ (probada en la dev14)** · guía: [`fase2/PRUEBAS-2a.md`](fase2/PRUEBAS-2a.md)
- Módulo `:library`: base de datos Room con FTS, pistas canónicas e instancias, álbumes, artistas del álbum y de la pista (D-50, D-51, D-56, D-117).
- Lector de etiquetas propio portado del mod, ahora también con DFF, ISRC y MusicBrainz. El DSD por fin tiene título y portada.
- Fuente de carpetas del teléfono (SAF) con escaneo incremental, progreso, cancelación y portadas.
- Pantalla de biblioteca provisional: álbumes, artistas (del álbum / todos, con *Aparece en*), canciones, búsqueda y minirreproductor.
- Pruebas en el PC: 11 del lector de etiquetas y 3 del escaneo (álbumes, recopilatorios, emparejamiento entre fuentes, reescaneo incremental), también en la CI.
- dev12 y dev13 (S24): la pestaña Biblioteca salía **en blanco**. Causa: los elementos de ancho completo de la cuadrícula declaraban un ancho mayor que la fila (`GridItemSpan(Int.MAX_VALUE)`), y la cuadrícula no dibujaba nada. Corregido en la dev14 (ancho = la fila). Se agregó una prueba de la interfaz en el PC (Robolectric) que dibuja las páginas con datos y deja capturas, para que algo así no vuelva a llegar al teléfono.

**2b. Dropbox 🟦 (dev14, por probar)** · guía: [`fase2/PRUEBAS-2b.md`](fase2/PRUEBAS-2b.md)
- App de Dropbox "Nimbeat" (D-44). Login OAuth PKCE en el navegador, tokens cifrados con el Keystore (D-84), varias cuentas (D-48) y selector de carpeta (D-118).
- Escaneo incremental con el cursor de `list_folder`, etiquetas por Range, progreso, cancelación y reconexión.
- Reproducción provisional (hasta la dev15): descarga entera a una caché de 2 GB. Reemplazada por el streaming de la 2c.
- Pruebas en el PC (servidor simulado): login PKCE, renovación del token, 429 y 401, listado completo e incremental, cursor vencido, corte de red y caché.
- S24 (dev14): login, lectura de toda la colección (~4300 canciones) sin errores en **~30 min**; una canción empieza en 1-1,5 s (FLAC normal y hi-res parecido); gapless bien.
- dev15, escaneo más rápido: cada canción hacía 2 lecturas (la segunda solo para pasar la portada incrustada) y las carpetas se leían una detrás de otra. Ahora 1 lectura por canción y varias carpetas a la vez. Prueba en el PC con 200 ms por pedido (20 álbumes, 80 FLAC con portada): de 14,3 s y 180 lecturas a 3,8 s y 100 lecturas.

**2c. Streaming y sin conexión 🟦 (dev16, por probar)** · guía: [`fase2/PRUEBAS-2c.md`](fase2/PRUEBAS-2c.md)
- Lectura por partes (bloques de 256 KB) por un descriptor proxy de Android: el motor no cambia. Seek salta la descarga al punto pedido (D-119).
- Caché de streaming con límite configurable (1/2/5/10 GB) y "Vaciar caché".
- Descargas sin conexión por álbum, con su tabla en la base de datos (migración 1→2) y elección de copia descargada primero (D-47, D-53).
- Tarjeta "Almacenamiento" en la biblioteca y marca ↓ en las canciones descargadas.
- Pruebas en el PC: lectura por partes (orden, seek, corte de red, varias lecturas a la vez), migración de la base de datos, descarga preferida y descarga vencida al cambiar la `rev`, y la interfaz.
- Riesgos a mirar en el teléfono: velocidad del descriptor proxy con hi-res y DSD, cortes con red lenta, descargas solo con la app abierta.


Alcance de la fase:
- Base de datos Room con FTS y el modelo pista canónica / instancias (D-50, D-51).
- Fuente **Dropbox**: OAuth PKCE, listado incremental, lector de etiquetas por Range, portadas y enlaces temporales.
- Archivos locales del teléfono (MediaStore y SAF).
- Caché de streaming y **descargas sin conexión** (D-47).
- Escaneo con progreso visible, reanudable y cancelable.

## Fase 3: Interfaz de usuario ✅ (aprobada el 2026-12-14, probada con la dev18)
Orden: maqueta visual → 3a → 3b → 3c → 3d. La maqueta navegable (11 pantallas, en claude.ai) se revisa antes de escribir código; los cambios de diseño se conversan sobre ella.

**Maqueta visual ✅ (aprobada 2026-12-14):** Inicio, Biblioteca, Álbum, Artista, Buscar, Reproductor E, Cola, Ruta de señal, Ajustes (tablero + cadena) con sus submenús y opciones por fuente. Paleta Nocturno, Manrope + JetBrains Mono para los datos técnicos. Decisiones D-121 y D-122.

**3a. Sistema de diseño y navegación ✅ (dev17, probada por el usuario):** tipografía Manrope + JetBrains Mono, 6 paletas que se cambian al instante (D-102), componentes del molde de submenú; menú inferior Inicio · Biblioteca · Reproduciendo · Buscar · Ajustes con minirreproductor (D-121); Ajustes como tablero + cadena con buscador; submenús Fuentes y cuentas (con la página de cada fuente), Biblioteca, Descargas y caché, Reproducción, Motor, Salidas, Apariencia, Diagnóstico y Acerca de (D-121, D-122). Inicio, Buscar y Reproduciendo quedan en versión provisional hasta la 3b-3d.
- Funcionan ya: paletas, artistas del álbum o de cada canción, pausa larga (5/15/30 min o nunca), pausar con otras apps, retomar tras una llamada, pausar al desconectar, límite de caché, y todo lo de Salidas que ya existía.
- En gris con su fase: organizar por y portada por fuente, al abrir y canciones repetidas (3b); color según la portada (3c); ReplayGain, filtro de remuestreo y ecualizador (fase 5); copia de ajustes, solo Wi-Fi, letras y Android Auto (fase 8).
- Corregido de paso: los avisos de "audífonos desconectados" y "DAC USB desconectado" nunca se registraban (desde la 1a), porque el reproductor los registraba antes de crearlos.

**3b, 3c y 3d ✅ (dev18, probada por el usuario: todo funciona; guía `docs/fase3/PRUEBAS-3b-3d.md`):**
- **3b. Biblioteca y Buscar:** álbumes, artistas, canciones y carpetas con orden y filtros (Sin conexión, Hi-Res); páginas de álbum (Reproducir, Aleatorio, A la cola, descargas) y de artista (con *Aparece en*); selector de biblioteca en botones o menú (D-105, D-106); búsqueda agrupada en artistas, álbumes y canciones; estados vacío, escaneando, reagrupando, sin conexión y error. Opciones de D-122 activas: organizar por etiquetas o carpetas y portada por fuente (se reagrupa en el teléfono, sin volver a leer), al abrir y canciones repetidas. Base de datos v3 (migración automática).
- **3c. Reproductor:** Reproductor E (D-121) con origen, álbum, formato, bits/kHz, bitrate y tamaño; chip de calidad que abre la ruta de señal; aleatorio y repetir; cola editable con reemplazo de la siguiente en el motor (D-123); color según la portada con contraste AA (D-103, D-104). Letras y Ecualizador como paneles "llega en la fase 8/5".
- **3d. Inicio y tableta:** historial de escucha (D-123); Inicio con seguir escuchando, agregados recientemente y para redescubrir; desde 600 dp de ancho, menú lateral y reproductor en dos columnas.

## Fase 4: Chromecast y UPnP/DLNA ✅ (aprobada y cerrada el 2026-12-14, probada con la dev21)

**4a a 4d (dev19, probada; guía `docs/fase4/PRUEBAS-4.md`; decisión D-124):**
- **4a. Salidas por dispositivo:** cada DAC recuerda modo, volumen, DSD y volumen en exclusivo; Ajustes › Salidas por dispositivo (teléfono, DAC conocidos y equipos de la red); selector "Reproducir en" desde Reproduciendo y el minirreproductor.
- **4b. Servidor local:** HTTP con Range y cabeceras DLNA; archivo original o conversión del motor a WAV 24/16 o L16, a la mejor frecuencia que acepte el equipo.
- **4c. Chromecast:** receptor estándar de Google, cola con precarga, volumen; Dropbox directo cuando no hay que convertir.
- **4d. UPnP/DLNA:** búsqueda SSDP, formatos por `GetProtocolInfo`, control de reproducción y volumen, siguiente por adelantado (gapless) si el equipo lo admite.
- Probado en el PC: servidor (rangos, rutas no publicadas), qué se manda a cada equipo, conversión exacta a WAV/L16 y adelantar, y DLNA contra un reproductor simulado.
- dev19 probada por el usuario: todas las pruebas bien (Q11, Chromecast y DLNA).
- **dev20 (probada: pruebas 1, 3 y 4 bien; la 2 pidió cambiar el nombre en el mismo chip; guía `docs/fase4/PRUEBAS-4-dev20.md`; D-125):** altavoz, con cable, Bluetooth y cada DAC como salidas que se eligen; Salidas en cuadrícula por tipo, con grupos que se pliegan y nombres editables; el aviso del volumen de Android solo con DAC y en la ruta de señal; DLNA cambia de canción en pantalla casi junto con el equipo.
- **dev21 (probada: el lápiz funciona bien; guía `docs/fase4/PRUEBAS-4-dev21.md`; D-125):** el nombre de cada salida se cambia en su propio chip (lápiz o pulsación larga), sin tarjeta aparte.

## Fase 5: Ecualizador ✅
Aprobada el 2026-12-14, toda junta en la dev22, con balance y crossfeed (D-126).
- Gráfico de 5, 10 y 15 bandas y paramétrico (D-60, D-61). ✅ dev22
- Preamplificación automática y curva de respuesta en vivo; cambios sin clics. ✅ dev22
- Importar AutoEQ y Equalizer APO, y buscar en la base de AutoEQ; un ecualizador por salida. ✅ dev22
- Balance y crossfeed. ✅ dev22
- ReplayGain (canción, álbum y automático), que también desactiva el bit-perfect. ✅ dev22
- DSD: se procesa como PCM, o nativo sin procesar por DAC. Chromecast y DLNA reciben la señal procesada. ✅ dev22
- dev22 probada por el usuario: todas las pruebas bien (`docs/fase5/PRUEBAS-5.md`). Fase cerrada.
- **dev23 (guía `docs/fase5/PRUEBAS-dev23.md`; D-127):** cambios de interfaz pedidos tras la dev22: reproductor F2 con Me gusta y la fila de botones abajo, selector de bibliotecas en Inicio y Biblioteca, filtros por calidad, retomar la última cola, pantallas para cola o biblioteca vacía y "Abrir con Nimbeat".
- **dev24 (guía `docs/fase5/PRUEBAS-dev24.md`; D-128):** sellos de calidad en portadas, canciones y reproductor (estilo A + B); el nombre de la fuente ya no se corta en las tarjetas de bibliotecas (tipo arriba, carpeta abajo).
- **dev25 (guía `docs/fase5/PRUEBAS-dev25.md`; D-129):** imagen de los artistas: lo elegido a mano (un álbum suyo o una foto), internet si se activa (MusicBrainz verifica con tus canciones; foto de fanart.tv con tu clave o de Wikidata) y, si no, mosaico de 2 o 4 álbumes o el último álbum.
- **Siguiente, sin aprobar todavía:** nombre editable para cada biblioteca; usar el identificador de MusicBrainz de las etiquetas para los artistas.

## Fase 6: Playlists unificadas e importación 🧪 (dev26 a dev28; D-130, D-131)
- **6a. Arreglos:** búsqueda de fotos de artistas con reintentos (el HTTP 503 de la dev25) y por identificador de MusicBrainz; contador de artistas; nombre editable de cada biblioteca; opción "Copia que suena" (D-53).
- **6b. Playlists:** crear, editar y reordenar; Me gusta como lista; importar M3U/M3U8/PLS del teléfono y de Dropbox; emparejamiento (D-52, D-130) con vínculo a mano.
- ~~**6c. Importar de servicios:** CSV, Spotify y Tidal con la app propia del usuario (dev26).~~ Reemplazado por D-131.
- **6c (dev27, D-131). Importar por enlace:** pegar el enlace o Compartir → Nimbeat desde Spotify, Apple Music o Tidal, sin cuenta ni app registrada; se quitaron CSV y las conexiones con Spotify/Tidal. Actualizar desde el enlace con elección de las quitadas (todas, elegir, ninguna). Rediseño según la maqueta: pestaña en cuadrícula con mosaico, página con cobertura por calidad, copias de cada canción con la que suena, editar (arrastrar, quitar con deshacer, nombre, descripción, imagen) y agregar canciones. **Dev28:** Spotify trae la playlist completa (vía del reproductor web, autorizada en D-131).
- Las playlists de servidores (Navidrome, Jellyfin, Plex) pasan a la fase 7.

## Fase 7: Más fuentes 🧪 (Tidal en dev29; servidores, red y Android Auto en dev32)
- **7a. Tidal (dev29, guía `docs/fase7/PRUEBAS-dev29.md`; D-132):** portado de la prueba de concepto (`c6d9d70`), con la interfaz de la ronda 3. Login web (PKCE, Hi-Res) y respaldo con código; biblioteca sincronizada (me gusta, álbumes, artistas seguidos, playlists de solo lectura con "Duplicar para editar"); me gusta en las dos direcciones; catálogo, páginas de álbum y artista y Buscar con alcance por fuente; reproducción CD y Hi-Res (DASH) por el motor; calidad por Wi-Fi y datos; "Preferir mi copia / Preferir Tidal"; Ajustes › Tidal con registro de cambios.
- **7b. Servidores y carpetas de red (dev32, guía `docs/fase7/PRUEBAS-dev32.md`; D-135):** Navidrome/Subsonic, Jellyfin y Plex (con sus playlists, de solo lectura) y carpetas SMB, SFTP, FTP/FTPS y WebDAV. Con ellos, **Android Auto** (D-136) y Buscar que recuerda la búsqueda al volver.
- Más adelante (decidido por el usuario): OneDrive (Graph: delta y descargas con Range) → Box → Google Drive (D-40, D-43, D-120).

## Fase 8: Pulido y publicación 🧪 (letras en dev30; MQA, descargas y widgets en dev36; pedidos en dev37 y dev38; copias en dev39; calidades de descarga en dev40)
- **8a. Letras sincronizadas (dev30, guía `docs/fase8/PRUEBAS-dev30.md`; D-133):** incrustadas, `.lrc` al lado, Tidal y LRCLIB (sin clave); panel con la línea que suena; buscar otra, editar, importar, quitar, sincronizar a mano y desfase; Ajustes › Letras.
- **Dev31 (arreglos):** reproducir desde Buscar una canción del catálogo de Tidal que no está en la biblioteca cerraba la app (se consultaba la base en el hilo principal; ya no). Navegación con historial (D-134). El informe de Diagnóstico trae el último cierre inesperado. Guía `docs/fase8/PRUEBAS-dev31.md`.
- **Hecho en dev32:** Buscar recuerda el texto, el filtro y la posición al volver con Atrás (cada pestaña guarda su estado, como Biblioteca).
- **8b. Análisis, descargas y widgets (dev36, guía `docs/fase8/PRUEBAS-dev36.md`):** detección de MQA y de Hi-Res dudoso mientras suena (D-140), descargas que siguen con la app cerrada (D-141) y widgets chico y grande (D-142). (Android Auto se adelantó a la dev32, D-136.)
- **8c. Pedidos de la dev37 (guía `docs/fase8/PRUEBAS-dev37.md`):** MQA revisado en segundo plano al agregar canciones, sin la marca "dudoso" (D-145); agregar de Tidal sin me gusta (D-143); descargar canciones sueltas y ver sus metadatos al mantenerlas presionadas (D-144).
- **8d. Dev38 (guía `docs/fase8/PRUEBAS-dev38.md`, D-146):** descargar e información desde todas las listas (Buscar, carpetas, artista, playlists y catálogo de Tidal) y la línea de la letra que suena al centro.
- **8e. Dev39 (guía `docs/fase8/PRUEBAS-dev39.md`, D-147):** qué copia suena: respaldo si una copia falla, modo de calidad por cola, regla por playlist, copia fijada por canción, sin conexión automático y calidad del catálogo de Tidal.
- **8f. Dev40 (guía `docs/fase8/PRUEBAS-dev40.md`, D-148):** calidades de descarga (Máxima, Intermedia, Bajo espacio), convertir lo descargado y descargas de Tidal de a una.
- **Quad DAC de LG directo (D-137, D-138):** la prueba funcionó en el G7 (24/96 directo, dev33). dev34: la salida «Quad DAC · directo» en el motor, con respaldo a la salida normal. Falta probarla en el V50.
- **Bluetooth (dev35, D-139, por probar):** códec, frecuencia, bits y calidad LDAC por audífono; modos Android, Fijo (se aplica al conectar) y Según la canción. Guía `docs/fase0/PRUEBAS-dev35.md`.
- Requisitos para producción: revisión de la app de Dropbox, política de privacidad en `nimbeat.app`, ficha de Play y firma de la app.
- Cuando corresponda: auditoría de Google Drive (CASA).

## Fase 9: Nimbeat Connect 💬 (en diseño, sin aprobar para programar; D-149 a D-154)
App receptora aparte, para Android y alineada con Windows. Nimbeat le entrega las fuentes (con sus credenciales) y la cola. El receptor las lee directo y sigue sonando aunque el teléfono se vaya. El teléfono queda anclado: al volver muestra solo lo que suena allá, con su ruta de señal en vivo. Funciona en la misma red: la del router o Tailscale. Solo aceptan equipos emparejados.
- Propuesta de etapas (por aprobar):
  - **C1** emparejamiento, búsqueda en la red, protocolo y ruta de señal remota.
  - **C2** entrega de fuentes y cola; el receptor reproduce solo (todas las fuentes, Tidal incluido).
  - **C3** anclaje, reconexión automática y control desde la notificación.
  - **C4** volumen, ecualizador y salida a distancia; varios receptores.
  - **C5** receptor para Windows (cuando exista la versión de Windows).
- Por confirmar: archivos del teléfono en la cola y Tidal en dos equipos (ver Pendientes en `DECISIONS.md`).

## Futuro
- **Windows:** reutilizar el núcleo en Kotlin y el motor en C++, con salida WASAPI en modo exclusivo y ASIO.
