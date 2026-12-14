# Nimbeat: decisiones de diseño

Registro de decisiones tomadas antes de programar. Cada decisión tiene un ID (`D-xx`) para referenciarla en commits y discusiones. Si una decisión cambia, se marca como **reemplazada** y se añade la nueva; no se borra.

Última revisión: 2026-12-02.

---

## 1. Producto

| ID | Decisión |
|---|---|
| D-01 | **Plataforma:** solo Android al inicio. Windows en el futuro: el núcleo (lógica en Kotlin y motor en C++) se escribe sin depender de Android para poder reutilizarlo. |
| D-02 | **Uso:** personal primero, con el objetivo de publicar en Google Play. Toda decisión debe ser compatible con las políticas de Play. |
| D-03 | **Nombre e ID:** nombre visible **Nimbeat**. ID de la aplicación: ver D-04. Dominio previsto: `nimbeat.app`. |
| D-04 | **applicationId:** `app.nimbeat` (el dominio `nimbeat.app` invertido; confirmado el 2026-12-02). Los paquetes de Kotlin son `app.nimbeat.*`. |
| D-05 | **Versión mínima:** `minSdk 28` (Android 9) para cubrir el LG G7. `targetSdk`/`compileSdk`: la última estable. |
| D-06 | **Dispositivos de prueba:** Samsung S24 (Android 16), LG V50 (Android 11), LG G7 (Android 9/10, Quad DAC con MQA), DAC USB FiiO Q11. |

## 2. Motor de audio

**Contexto (análisis de Mod Aurora):** Aurora construye su reproducción sobre ExoPlayer (Media3) y le añade encima varias capas de `AudioSink` (Gapless, Precision, ProcessedUsb, RawDsd, Tapping, Forwarding…). El DSP se ejecuta en Kotlin (en la JVM), y el driver USB viene de *decent-player* (MIT). El resultado son unas 33.000 líneas solo en reproducción, con varias rutas de audio distintas según el modo y varios "relojes" que compiten (el de ExoPlayer, el de la `AudioTrack` y el del driver USB). Esa es la causa probable de los fallos del reproductor que se heredaron.

| ID | Decisión |
|---|---|
| D-10 | **Motor propio en C++ (NDK).** No se usa ExoPlayer para reproducir audio. Una sola tubería: **Fuente → Decodificador → DSP → Salida**. |
| D-11 | **Un solo dueño del reloj: la salida.** La salida pide muestras al motor ("pull") y todo lo demás (posición, gapless, cambios de pista) se deriva de lo que la salida consumió realmente. |
| D-12 | **Decodificación:** FFmpeg (LGPL, enlazado dinámico) para PCM: FLAC, ALAC, WAV, AIFF, MP3, AAC, Opus, Vorbis, APE, WavPack. **DSD (DSF/DFF) con lector propio** para entregar los bits DSD intactos (FFmpeg los convierte a PCM, que no sirve para DoP ni para DSD nativo). **Implementado en la fase 1a** (2026-12-03): FFmpeg 8.0.4 compilado solo con los decodificadores, demuxers y parsers de audio (`engine/ffmpeg/build.sh`, unos 2,2 MB por ABI), reemplaza a dr_flac/dr_wav. Formatos: FLAC, ALAC, WAV, W64, AIFF, CAF, APE, WavPack, TTA, MP3, AAC (M4A), Opus, Vorbis (Ogg/Matroska). Los decodificadores en float (MP3, AAC, Opus, Vorbis) se entregan en 32 bits sin recortar. |
| D-13 | **Gapless de verdad:** el decodificador encadena la siguiente pista en el mismo búfer si el formato coincide. Si el formato cambia (por ejemplo 44.1 → 96 kHz), la salida se reconfigura en el límite exacto de la pista. Se respetan los retardos del codificador (encoder delay y padding, LAME/iTunSMPB). **Implementado en la 1b** (2026-12-03): "coincide" significa misma frecuencia, mismo tipo (PCM, DoP o DSD nativo) y bits iguales o menores; una pista de 16 bits después de una de 24 viaja dentro del cable de 24 rellena con ceros, sin alterarla. La pista siguiente se abre por adelantado y la posición se calcula con lo que la salida consumió (D-11). |
| D-14 | **DSP en C++ con precisión de 64 bits (float64).** Al convertir a enteros se aplica dither TPDF. Si no hay ningún procesamiento activo, **el DSP se salta por completo**: los datos no pasan por él, no basta con que valga "×1". |
| D-15 | **Remuestreo:** solo cuando la salida no admite la frecuencia original. Se usa libsoxr (LGPL) en calidad alta, y la ruta de señal lo muestra siempre. |
| D-16 | **Media3 se usa solo para la sesión multimedia** (`MediaSessionService` + `SimpleBasePlayer` que envuelve al motor): notificación, pantalla de bloqueo, Bluetooth, Android Auto. Media3 no toca el audio. |

## 3. Salidas (sinks)

Todas implementan la misma interfaz de salida. El motor no sabe a cuál está enviando.

| ID | Salida | Uso | Bit-perfect |
|---|---|---|---|
| D-20 | **USB directo** (driver propio, `usbdevfs` + USB Audio Class 1 y 2, transferencias isócronas con endpoint de *feedback* asíncrono) | **Camino principal con DAC USB**, en todos los teléfonos desde Android 9 | ✅ PCM, DoP y DSD nativo. **Verificado en S24 + Q11** (2026-12-02): PCM 16/44,1, 24/88,2 y 24/96 sin silencios y con la frecuencia confirmada por el DAC |
| D-21 | **Android bit-perfect** (Android 14+, `AudioMixerAttributes` con `MIXER_BEHAVIOR_BIT_PERFECT`) | Alternativa más liviana donde el fabricante lo implemente. **No disponible en el S24 con el Q11** (2026-12-02): Samsung solo anuncia mezcladores "normal" y no ofrece 88,2 ni 176,4 kHz. En ese equipo el único camino bit-perfect es D-20 | ✅ PCM donde exista; DoP por verificar |
| D-22 | **Android sistema** (AAudio, float). *Cambio 2026-12-03:* AAudio del NDK directo, sin Oboe: con `minSdk 28` no hace falta la capa de compatibilidad de OpenSL ES. La misma salida AAudio sirve al modo Compartido (D-27) con el formato del archivo. Si la salida se desconecta, se detiene (no salta al altavoz) | Altavoz, auriculares con cable, Bluetooth, DAC sin modo exclusivo | ❌ (lo indica la ruta de señal) |
| D-23 | **Chromecast** (Cast SDK) | El teléfono sirve el audio con un servidor HTTP local, o el receptor lo lee directamente del enlace de la nube | ❌ Máximo 24/96, sin DSD (se convierte a PCM) |
| D-24 | **UPnP/DLNA** (punto de control: se le ordena a un renderizador que reproduzca) | Servidor HTTP local que entrega el archivo original o una conversión si el renderizador no admite el formato | Depende del renderizador |

- D-25: El driver USB se escribe nuevo, tomando como **referencia** el driver de *decent-player* (MIT) que trae Mod Aurora (`decent/decent-usb-audio-driver`). Si se reutiliza código de ahí, se mantiene el aviso de licencia MIT.
- D-27: **Modo del DAC USB** (aprobada 2026-12-03, reemplaza la versión anterior de D-27). En el S24, una app no puede devolverle el DAC a Android después de usarlo en exclusivo: el kernel recrea la tarjeta de sonido, pero Android solo se entera al reconectar el cable (prueba del 2026-12-03). Por eso el usuario elige el modo, **por defecto Automático**:
  - **Exclusivo:** USB directo (D-20). Bit-perfect, DSD nativo y DoP, todas las frecuencias y MQA intacto. Mientras Nimbeat tiene el DAC, las otras apps y las notificaciones suenan por el teléfono; al soltarlo, la app avisa que hay que reconectar el cable para usarlo en otras apps.
  - **Compartido:** salida de Android. Se pide el mezclador del DAC a la frecuencia y resolución del archivo (`setPreferredMixerAttributes`, comportamiento bit-perfect si existe y si no "normal"; requiere el permiso `MODIFY_AUDIO_SETTINGS`) para evitar el remuestreo. Si el equipo ofrece bit-perfect (D-21), se usa. Las frecuencias que Android no ofrece se remuestrean en nuestro motor (D-15) y el DSD se convierte a PCM. **Verificado en S24 + Q11** (`dumpsys`, 2026-12-03): sin esta solicitud Samsung abre el DAC fijo a 48 kHz y remuestrea; con ella, un FLAC 24/96 sale a 96 kHz en 24 bits y uno 16/44,1 a 44,1 kHz en 16 bits, con volumen ×1 y los efectos de Samsung desactivados (pasan por una etapa en float, que conserva 24 bits). En la ruta de señal se muestra 🟢 **"Sin remuestreo"**, nunca bit-perfect, y se avisa si el volumen de Android no está al 100 %.
  - **Automático:** empieza en compartido y pasa a exclusivo solo cuando el archivo lo necesita (DSD, frecuencias que Android no ofrece para ese DAC, MQA). Desde ese momento queda en exclusivo hasta que se reconecte el cable.
  - En cualquier modo: si la salida Android hacia el DAC avanza mucho más lento que el tiempo real, la app avisa que hay que reconectar el cable.
  - **Interfaz:** en Ajustes, cada modo lleva un subtexto corto con su efecto y un botón ⓘ que abre una ventana con la explicación completa (calidad, convivencia con otras apps y la reconexión del cable).
- D-28: **DSD en modo exclusivo, por defecto Automático** (2026-12-03): DSD nativo (MSB primero) si el DAC anuncia un formato `RAW_DATA`, y si no, DoP. Nativo admite frecuencias que DoP no alcanza (DSD256 en el Q11). El usuario puede forzar DoP o Nativo.
- D-29: **Pausa y seek** (2026-12-03): en pausa la salida queda abierta y recibe silencio (en DSD, el patrón de silencio DSD), así el DAC no pierde el reloj y reanudar es instantáneo. En PCM, pausar y reanudar usan una rampa de 10 ms para evitar el clic, y tras un seek el audio nuevo entra con la misma rampa; fuera de esas transiciones la señal no se toca. El seek es exacto a la muestra en los formatos sin pérdida. Una pausa de más de 5 minutos cierra la salida para ahorrar batería y al reanudar se reabre en el mismo punto (D-116).
- D-109: **Formato hacia Android en Compartido** (2026-12-03): 16 bit se pide a 16 bit; más de 16 bit (y las fuentes en float: MP3, AAC, Opus, Vorbis) se piden a **32 bit**, donde los 24 bit caben sin cambios. PCM 24 empaquetado solo si Android ofrece ese formato **bit-perfect** para el DAC. Motivo: en el S24 con el Q11, el mezclador normal de Android a 24 bit con 44,1 kHz suena cortado (FLAC y MP3 por igual), y a 16 o 32 bit no; a 96 kHz los tres van bien. Sin Android 12 (API 31) se usa float.
- D-110: **DSD → PCM** (2026-12-03, implementa D-30): primera etapa propia, un FIR de fase lineal (ventana de Kaiser) sobre el flujo de 1 bit, aplicado con tablas por byte, que decima a 352,8 kHz (384 kHz en la familia de 48). Es plano (±0,001 dB) hasta 90 kHz y rechaza ≥ 83 dB desde 190 kHz y ≥ 90 dB desde 200 kHz. Después, soxr baja a la frecuencia final y quita el ruido de DSD por encima del audio. Destino: **88,2 kHz** (DSD64 y DSD128) o **176,4 kHz** (DSD256 en adelante), o la más cercana que acepte la salida (D-111). Nivel **0 dB**: modulación del 100 % = fondo de escala, nunca recorta (el 0 dB de un SACD queda a −6 dBFS, como en la mayoría de los DAC con DSD nativo). El retardo del filtro se compensa: el PCM queda alineado con el DSD (0,2 µs de diferencia). Costo medido en el PC: 1,5 % de un núcleo con DSD64 y 8 % con DSD512.
- D-111: **Frecuencia de salida al convertir** (2026-12-03, implementa D-15): si la salida no acepta la frecuencia del archivo, se elige el menor múltiplo entero que acepte; si no hay, la menor frecuencia mayor; si tampoco, la mayor disponible. En el S24 con el Q11 (Compartido): 88,2 → 96 kHz y 176,4 → 192 kHz. Remuestreo con soxr en calidad muy alta (VHQ, 28 bits, fase lineal), en doble precisión, sin retardo (la salida queda alineada en el tiempo). Las pistas encadenadas con la misma conversión pasan por el mismo conversor: el gapless se mantiene. Lo que acepta cada salida: Exclusivo, las frecuencias que anuncia el DAC; Compartido, las que ofrece el mezclador de Android para el DAC; Sistema, cualquiera (Android remuestrea). En **Automático** la parte compartida no convierte nada: lo que no cabe hace pasar a exclusivo (D-27).
- D-112: **Barra de volumen** (2026-12-03, detalla D-26): en exclusivo va de −60 dB a 0 dB, lineal en dB, y abajo del todo es silencio. Cada toque de los botones del teléfono mueve 2 dB. El volumen digital trabaja en doble precisión con dither TPDF de ±1 LSB a la resolución real de la salida (la del alt USB o la de Android, máximo 24 bit) y los cambios entran con una rampa de 10 ms. Al 100 % la señal pasa intacta. El volumen del DAC por USB (Feature Unit de UAC1/UAC2) nunca se pide por encima de 0 dB. En Compartido y Sistema la barra mueve el volumen de Android. La barra, el modo de salida, el modo de volumen y la preferencia de DSD se guardan entre sesiones. Desde la 1d los botones del teléfono también controlan el volumen de exclusivo con la app cerrada (D-116).
- D-113: **DSD que el DAC no acepta, en Exclusivo** (2026-12-04): si el DAC no anuncia ese DSD ni nativo (formato RAW_DATA a la frecuencia DSD/32) ni por DoP (PCM de 24 bit a la frecuencia DSD/16), Nimbeat lo convierte a PCM (D-110) a la mejor frecuencia que admite el DAC (D-111), en lugar de dar error. Con la preferencia de DSD en Automático se elige nativo solo si el DAC lo anuncia para esa frecuencia; si no, DoP. La ruta de señal y el registro dicen por qué se convirtió. Caso real: un DAC HiMAX de 44,1/48 kHz sin DSD.
- D-114: **Reloj del DAC (UAC2)** (2026-12-04): el motor no toma "el primer reloj", sigue la cadena del descriptor para cada alt de reproducción: alt → terminal de entrada USB → entidad de reloj. Recorre los selectores y multiplicadores y lista todas las fuentes alcanzables, con sus frecuencias. Al reproducir:
  1. elige la fuente que admite la frecuencia, primero la que ya está seleccionada, para no tocar el selector sin necesidad;
  2. mueve los selectores hasta ella (DAC con un cristal para 44,1 kHz y otro para 48 kHz);
  3. fija la frecuencia y comprueba que el reloj quede válido (control CLOCK_VALID, hasta ~100 ms);
  4. si no queda válido, prueba otra fuente; si ninguna lo logra, reproduce igual y la ruta de señal lo avisa.

  Si el alt apunta a una terminal que no existe (descriptor mal hecho), el reloj se deduce: primero el de una terminal de streaming USB; si no hay, una entidad de reloj de nivel superior que no usen solo las entradas físicas (micrófono, línea); y el informe lo marca como deducido. Las frecuencias que se ofrecen son las de ese árbol. Origen: el HiMAX tiene un reloj para el micrófono (27) y otro para la reproducción (30); se fijaba la frecuencia en el del micrófono.
- D-115: **Reloj a mano (Salida · Avanzado, experimental)** (2026-12-04): en exclusivo, con un DAC de más de una fuente de reloj, se puede forzar una fuente. Queda guardada por modelo de DAC (vendor:product) y se aplica al abrirlo. Es un recurso para DAC que no cumplen el estándar; el modo normal es Automático (D-114). La sección está plegada y, si hay un reloj elegido a mano, el título lo indica.
- D-116: **Sesión multimedia y segundo plano** (2026-12-04, implementa D-16 y completa D-29 y D-112):
  - El reproductor vive con el proceso, no con la pantalla. Un servicio de Media3 (`MediaSessionService`) expone una sesión con un `SimpleBasePlayer` que traduce cada orden al reproductor de Nimbeat: notificación, pantalla de bloqueo, Bluetooth y segundo plano. Media3 no toca el audio.
  - **Volumen con la app cerrada:** en exclusivo, con volumen por USB o digital, la sesión se declara de **volumen remoto** con 30 pasos de 2 dB (la misma escala de D-112). Android manda los botones de volumen a Nimbeat aunque la app esté cerrada o la pantalla apagada. Con volumen fijo (DSD nativo/DoP, o Solo el DAC sin volumen USB), la sesión se declara de volumen fijo y los botones no cambian nada. En Compartido y Sistema la sesión es local y los botones mueven el volumen de Android, como siempre.
  - **Foco de audio:** si otra app empieza a reproducir, Nimbeat se pausa. Si la interrupción es pasajera (llamada, navegador, asistente), se pausa y retoma sola al terminar. Los avisos cortos no pausan: en Compartido y Sistema Android baja el volumen un momento; en Exclusivo no pasan por el DAC. Al desconectarse audífonos o Bluetooth en Compartido o Sistema, pausa (antes se detenía).
  - **Pausa larga (D-29):** a los 5 minutos en pausa se cierra la salida para ahorrar batería. La notificación sigue en pausa en el mismo punto, y al reanudar la salida se reabre ahí.
  - **Teléfono despierto:** mientras la salida está abierta, Nimbeat mantiene la CPU despierta (`PARTIAL_WAKE_LOCK`). El USB directo no tiene a Android detrás que lo haga: sin esto, con la pantalla apagada el teléfono se suspende y el DAC se queda sin audio.
  - **Al cerrar la app:** si la app se quita de recientes mientras suena, sigue sonando. Si no suena, se cierra la salida y el DAC vuelve a Android, como antes.
  - **Etiquetas provisionales:** título, artista, álbum y portada para la notificación se leen con el lector de Android (`MediaMetadataRetriever`). Respaldo: el nombre del archivo. El DSF/DFF queda con el nombre del archivo hasta el lector de etiquetas propio de la fase 2.
- D-117: **Reglas de la biblioteca** (2026-12-14, detalla D-42, D-50 a D-52 y D-56; fase 2a):
  - **Lector de etiquetas propio** sobre bytes sueltos (sirve igual para el teléfono y la nube), portado del mod (D-91): FLAC, Ogg Vorbis/Opus, MP3 (ID3v2/v1), M4A/ALAC/AAC, WAV, AIFF, APE/WavPack (APEv2), DSF y DFF. Lee por bloques de 32 KB y solo lo que necesita (si los metadatos están al final, salta allí). Además de lo básico lee ISRC y el ID de grabación de MusicBrainz. Si un archivo no se puede leer, se usa la ruta `Artista/Álbum/NN - Título`.
  - **Álbum** = título + artista del álbum (normalizados: sin mayúsculas, tildes ni signos). El artista del álbum se decide por carpeta: el de la etiqueta (el más repetido); si no hay, el artista principal si es el mismo en toda la carpeta; si no, **"Varios artistas"**. Sin etiqueta de álbum: "Álbum desconocido".
  - **Artistas de cada pista:** separadores `;`, ` / ` (con espacios, para no partir "AC/DC") y los invitados de `feat.`, `ft.` o `featuring` en el título o en el artista. El primero es el artista principal.
  - **Emparejamiento (D-52):** dos copias son la misma pista solo dentro del mismo álbum, por MusicBrainz, ISRC o artista principal + título sin `feat.`, con duración a ±2 s y sin contradecir disco y número. La misma canción en el álbum original y en un recopilatorio son pistas distintas. Al reproducir se elige la mejor copia: sin pérdida primero, después frecuencia × bits, después bitrate.
  - **Portada del álbum:** imagen de la carpeta (`cover`, `folder`, `front`, `album`, en ese orden; o la única imagen), si no la incrustada en la primera canción. Se guarda reducida a 1000 px como máximo.
  - **Escaneo incremental:** cada archivo guarda una revisión (en el teléfono, tamaño y fecha; en la nube, la `rev` del servicio). Solo se leen los nuevos o cambiados; los borrados se quitan y con ellos los álbumes y artistas que queden vacíos. Se trabaja por carpeta en una transacción: si se cancela, lo hecho queda guardado y la siguiente vez sigue desde ahí.
  - **Carpetas del teléfono** por el selector de carpetas de Android (SAF, permiso persistente). MediaStore no se usa: no da DSD ni todos los formatos, y así el teléfono y la nube siguen el mismo camino.
  - **Búsqueda** sin tildes ni mayúsculas, por prefijo de cada palabra, en título, artista, álbum y artista del álbum.
- D-118: **Dropbox en la fase 2b** (2026-12-14, detalla D-42, D-44, D-48, D-53 y D-84):
  - **App "Nimbeat"** de Dropbox, app key `mhhgwasnm5fdt9b` (pública: PKCE, sin app secret). Va en `gradle.properties` (`nimbeat.dropboxAppKey`) y se puede cambiar en `local.properties` sin tocar el repositorio. Redirect `db-<app key>://oauth2`. Permisos: `account_info.read`, `files.metadata.read` y `files.content.read`.
  - **Login** en el navegador del teléfono. El refresh token se guarda cifrado con AES-GCM y una clave del Android Keystore (D-84); el access token vive solo en memoria. Varias carpetas de la misma cuenta comparten el token, y se borra al quitar la última. Desde la segunda cuenta, Dropbox pregunta cuál usar (D-48).
  - **Carpeta de música:** se elige navegando por Dropbox después del login. Cada carpeta es una fuente; su nombre es "cuenta · carpeta" por ahora (el apodo editable llega con la interfaz de la fase 3).
  - **Listado incremental (D-42):** la primera vez se lista todo (2000 archivos por pedido); después solo los cambios desde el cursor de `list_folder`. El listado y el cursor se guardan en un archivo por fuente (`files/dropbox/<id>.list`), no en la base de datos. Si Dropbox invalida el cursor, se lista todo otra vez sin releer lo que no cambió (se compara la `rev`).
  - **Etiquetas:** se leen por partes con Range (bloques de 32 KB), 8 lecturas a la vez para todo el escaneo, con un tope de 16 MB por archivo. Se leen varias carpetas a la vez (hasta 12 por delante de la que se guarda) y se guardan en orden. En FLAC la lectura se corta apenas tiene STREAMINFO, los comentarios y la portada pedida: así una canción cuesta un solo pedido. Al terminar se muestra el tiempo, las lecturas y los MB usados. Un 429 espera lo que diga Dropbox. Un problema de red o de cuenta **detiene el escaneo** (lo hecho queda guardado y se retoma); no se guarda el archivo con datos de la ruta como si fuera ilegible.
  - **Reproducción:** hasta la dev15 era provisional (la canción se descargaba entera antes de sonar). Desde la dev16 se lee por partes: ver D-119.
  - **Mejor copia (D-53):** la de mayor calidad entre todas las fuentes; a igual calidad, la del teléfono.
- D-119: **Streaming y descargas sin conexión en la fase 2c** (2026-12-14, detalla D-47 y D-53; reemplaza la reproducción provisional de D-118):
  - **El motor no cambia:** sigue leyendo un descriptor de archivo con `pread`. Para la nube, Android da un descriptor "proxy" (`StorageManager.openProxyFileDescriptor`, API 26+): cada lectura del motor llega a Nimbeat, que la responde desde un archivo de caché que se va llenando. Seek, gapless, DSD y la detección del formato funcionan igual que con un archivo del teléfono. Un hilo por canción abierta, para que la actual y la siguiente no se frenen entre sí.
  - **Lectura por partes:** bloques de 256 KB. Un descargador baja la canción en orden desde donde se lee hasta el final (un pedido con Range, que se reanuda si se corta; 3 intentos). Si el motor lee lejos de donde va (un seek), el descargador salta ahí; lo que falte de antes se baja después. Una lectura espera su bloque hasta 20 s; si no llega, el motor recibe un error de lectura. Al abrir se espera el primer bloque, así un problema de red se nota al empezar y no a mitad de canción.
  - **Caché de streaming:** al terminar de bajar, la canción queda entera en `cache/stream` (nombre = hash de fuente, ruta y `rev`; si el archivo cambia en la nube, no se usa la copia vieja). Límite configurable (1, 2, 5 o 10 GB; por defecto 2 GB); se borran las menos usadas. Lo que quedó a medias se descarta al abrir la app. Si Android no da el descriptor proxy, se espera la canción entera como en la dev15.
  - **Descargas sin conexión (D-47):** por álbum ("Descargar" / "Quitar descarga"), a `files/offline`, fuera de la caché: Android no las borra y no cuentan en el límite. Se registran en la tabla `offline` de la base de datos (migración automática 1→2, sin perder la biblioteca); una descarga deja de valer si la `rev` del archivo cambió. 2 descargas a la vez, con prioridad menor que la reproducción. Si la canción ya está entera en la caché de streaming, se copia de ahí. Las canciones que ya están en el teléfono no se descargan. Por ahora solo avanzan con la app abierta (o reproduciendo); hacerlo en segundo plano queda para más adelante.
  - **Elección de la copia (D-53):** primero una copia que ya esté en el teléfono (archivo local o descarga válida), después la de mayor calidad, después la del teléfono. El orden configurable de D-53 llega con los ajustes de la fase 3.
- D-26: **Volumen en modo exclusivo** (refinada y aprobada el 2026-12-03). Siempre se controla desde el teléfono (barra de Nimbeat y botones de volumen mientras Nimbeat reproduce); el sistema Android no participa en el exclusivo. Ajuste **"Volumen en modo exclusivo"**, por defecto **Automático**, explicado con subtexto como D-27:
  - **Automático:** si el DAC acepta volumen por USB (control *Volume* de su *Feature Unit* UAC), el teléfono le ordena el volumen al DAC y la señal sigue bit-perfect. Si no lo acepta: PCM con volumen por software en el motor (64 bits y dither, D-14), bit-perfect al 100 % (el DSP se salta) y 🟢 por debajo; DSD con volumen fijo (perilla del DAC) para no convertirlo.
  - **Solo el DAC (fijo):** nunca se toca la señal; el volumen se maneja con la perilla del DAC o por USB si lo acepta.
  - **Software:** siempre en el motor; el DSD se convierte a PCM para poder bajarle el volumen.

## 4. Formatos especiales

| ID | Decisión |
|---|---|
| D-30 | **DSD obligatorio** (DSF y DFF, DSD64 a DSD512, y más si el DAC lo admite). Tres modos de salida: **DoP**, **DSD nativo** (solo con USB directo; el formato varía según el fabricante del DAC) y **DSD → PCM** (para cualquier otra salida, con filtro de calidad). |
| D-31 | **MQA, alcance aceptado:** (a) **detectar** MQA leyendo la firma escondida en los bits menos significativos y mostrar el tipo y la frecuencia original; (b) **enviar en bit-perfect** a un DAC que decodifique MQA (en ese caso el DAC hace el desdoblado). **No** se decodifica MQA en la app: no hay decodificador libre y la licencia es de Lenbrook. |
| D-32 | **LG Quad DAC (G7/V50):** se investiga en la fase 0 si una app externa puede usar el modo Hi-Fi en bit-perfect y si el MQA del Quad DAC es alcanzable. No se promete hasta probarlo. |

## 5. Fuentes de música

| ID | Decisión |
|---|---|
| D-40 | **Orden:** Dropbox → OneDrive → Navidrome/Subsonic → Jellyfin → Plex → FTP/SFTP/SMB/WebDAV → Box → Google Drive. Cambiado por D-120: OneDrive pasa después de los servidores. |
| D-41 | **Dos familias de fuentes:** *servidores* (ya traen metadatos; se usa su API) y *almacenamiento* (solo archivos; Nimbeat los indexa leyendo las etiquetas con peticiones parciales HTTP Range). |
| D-42 | **Indexado del almacenamiento:** listado incremental (cursor o delta de cada API), lectura de las etiquetas de los primeros KB (con una segunda lectura si los metadatos están al final, como en MP4 con `moov` al final), respaldo por la ruta `Artista/Álbum/NN - Título`, y nueva lectura solo si cambia la revisión o el hash. Con progreso visible, reanudable y cancelable. |
| D-43 | **Servidores:** pedir **siempre el archivo original** (sin conversión) y comprobar el formato recibido. Si el servidor convirtió el audio, se indica en la ruta de señal. |
| D-44 | **Dropbox:** se crea una **app de Dropbox nueva "Nimbeat"**, con OAuth2 PKCE y token offline, sin *app secret*. No se reutiliza la app key del mod, porque la revisión de producción de Dropbox se hace por app. |
| D-45 | **OneDrive:** Microsoft Graph, app registrada en Azure (Entra ID), cuenta personal y de trabajo. Pasa a la fase 7 (D-120). |
| D-120 | **Las demás nubes de almacenamiento al final** (2026-12-14, cambia D-40): la fase 2 se cierra con el teléfono y Dropbox (2a-2c). OneDrive, Google Drive, Box y las demás pasan a la fase 7, después de los servidores. Nuevo orden: Dropbox → Navidrome/Subsonic → Jellyfin → Plex → FTP/SFTP/SMB/WebDAV → OneDrive → Box → Google Drive. |
| D-121 | **Interfaz de la fase 3** (2026-12-14, cambia D-107 y D-108; maqueta: artifact "Nimbeat · maqueta fase 3", fila "Propuesta combinada"). **Menú inferior fijo en todas las pantallas:** Inicio · Biblioteca · Reproduciendo · Buscar · Ajustes; el minirreproductor se oculta solo en Reproduciendo. **Reproductor (E):** portada centrada en la mitad de la pantalla, controles abajo; datos: título, artista · álbum (año), origen (fuente y ruta), formato, bits/kHz, bitrate y tamaño del archivo; chip de calidad que abre la ruta de señal; botones Portada · Letras · Cola · Ecualizador abajo, encima del menú, que cambian el panel sin mover los controles. **Ajustes:** pantalla principal con buscador, tarjetas de estado (dónde suena, biblioteca, espacio) y la cadena "Del archivo al oído": 01 Fuentes y cuentas → 02 Biblioteca → 03 Descargas y caché → 04 Reproducción → 05 Motor → 06 Ecualizador → 07 Salidas; aparte, "La app" (Apariencia, Diagnóstico, Copia de ajustes, Acerca de, Letras, Android Auto). **Molde de submenú:** número del paso, título y una tarjeta por opción con título, una línea de ayuda y el control. Salidas guarda un perfil por dispositivo (se implementa en la fase 4, junto con el selector de salida unificado; hasta entonces los ajustes valen para todas las salidas). Cada opción futura tiene su lugar en el mapa de Ajustes de la maqueta. Las opciones de fases futuras se ven en gris durante el desarrollo y se ocultan en las versiones publicadas. |
| D-122 | **Opciones de la biblioteca, por fuente y globales** (2026-12-14, complementa D-117). **Por fuente** (Ajustes › Fuentes y cuentas › la fuente): *Organizar por* Etiquetas (por defecto) o Carpetas (`Artista/Álbum/NN - Título`); con Carpetas la biblioteca aparece con el listado y las etiquetas se leen igual en segundo plano solo para completar duración, calidad, disco y emparejamiento, sin cambiar nombres. *Portada:* imagen de la carpeta (por defecto, D-117) o incrustada; si falta una, se usa la otra. **Globales** (Ajustes › Biblioteca): *Artistas* del álbum (por defecto; los invitados en "Aparece en") o de cada canción; *Al abrir* biblioteca unificada o la última usada; *Canciones repetidas* unir copias (D-52, por defecto) o mostrar todas. Se guardan los datos de la ruta y de las etiquetas de cada canción, así que cambiar cualquiera de estas opciones solo reagrupa la base de datos en el teléfono: no se borra la biblioteca ni se vuelve a escanear (cambiar la portada solo baja la imagen que falte, una por álbum). |
| D-123 | **Cola editable, aleatorio y repetir, historial de escucha** (2026-12-14, complementa D-121). **Cola:** se puede reordenar, quitar y vaciar lo que sigue; "Reproducir a continuación" y "Agregar a la cola" desde el menú ⋮ de cada canción. Las agregadas a mano van en un bloque "Agregadas por ti" antes del resto. La canción que suena y la siguiente ya entregada al motor ("En camino") no se editan. Si la siguiente cambia mientras suena, el motor la reemplaza con `replaceNext` solo si el decodificador todavía no empezó a leerla; si ya empezó, la edición vale desde la otra, para no romper el gapless. **Aleatorio** mezcla lo que sigue y al apagarlo vuelve al orden original; **Repetir** cicla apagado → toda la cola → una canción. **Historial:** tabla `plays` en la base de la biblioteca (fuente + ruta + fecha), se registra a los 30 s de escucha (o la mitad, si la canción es más corta), se guarda 2 años y se puede borrar en Ajustes › Biblioteca. Solo queda en el teléfono. Alimenta *Seguir escuchando* y *Para redescubrir* en Inicio y sobrevive a un reagrupado (D-122). |
| D-46 | **Google Drive** al final: el permiso `drive.readonly` es restringido y exige una auditoría de seguridad (CASA) para Play. |
| D-47 | **Descargas sin conexión desde el inicio:** cada descarga es una "copia local" de la pista. Además hay una caché de streaming separada, con límite de tamaño configurable. |
| D-48 | **Varias cuentas del mismo servicio:** cada fuente es un servicio más una cuenta (por ejemplo, dos Dropbox: "Personal" y "Trabajo"). Cada una tiene sus propios tokens, cursor e índice, y un apodo editable. Al conectar una cuenta nueva se fuerza la elección de cuenta en el login: Dropbox con `force_reauthentication=true`; Microsoft y Google con `prompt=select_account`. Para los servidores, varias instancias o usuarios. La biblioteca unificada une los duplicados entre cuentas. |

## 6. Biblioteca y playlists unificadas

| ID | Decisión |
|---|---|
| D-50 | **Base de datos SQLite (Room) con FTS** para búsqueda. A diferencia de Aurora, que guarda en archivos JSON o binarios, aquí se necesitan consultas cruzadas entre fuentes. Room funciona también en Kotlin Multiplatform (pensando en Windows). |
| D-51 | **Modelo "pista canónica":** una `Track` (la canción en abstracto) tiene N `TrackInstance`, una por cada copia en una fuente (Dropbox, Jellyfin, descarga…). |
| D-52 | **Emparejamiento**, en orden: ID de grabación de MusicBrainz → ISRC → artista, título y álbum normalizados más duración (±2 s). Si no hay coincidencia, la canción queda "sin emparejar" y se puede vincular a mano. |
| D-53 | **Elección de la copia al reproducir:** descargada → la de mayor calidad → la fuente más rápida. El orden lo configura el usuario. |
| D-54 | **Playlists:** se importan las de cada servicio y los archivos M3U/M3U8/PLS de la nube; las playlists unificadas viven en Nimbeat. La exportación a un servidor es opcional y llega más adelante. **No hay sincronización bidireccional.** |
| D-55 | **Importar de Spotify, Tidal y Apple Music:** solo se leen los metadatos de la playlist (con su ISRC) y se emparejan con tus archivos; no se reproduce desde esos servicios. Spotify: API oficial para uso personal (modo desarrollo), más **enlace público o CSV** (Exportify, TuneMyMusic) para Play. Tidal: API oficial (sirve para catálogo y playlists, no para reproducir; ver el ROADMAP del mod). Apple Music: CSV o enlace primero, MusicKit después. |
| D-56 | **Artistas:** se guardan por separado el *artista del álbum* y los *artistas de cada pista*, con etiquetas de varios valores (separadores `;` y `/`, y `feat.` en el título o en el artista, configurables). La pestaña Artistas tiene dos modos: **Artistas del álbum** (por defecto: uno por álbum, sin invitados) y **Todos los artistas**. La vista de un artista muestra *Álbumes* y *Aparece en*. |

## 7. Ecualizador y DSP

| ID | Decisión |
|---|---|
| D-60 | **Ecualizador gráfico** de 5, 10 y 15 bandas en frecuencias ISO, con filtros biquad *peaking*. |
| D-61 | **Ecualizador paramétrico:** filtros peaking, low shelf, high shelf, paso bajo, paso alto, notch y paso banda; frecuencia, ganancia y Q por banda; número de bandas libre. |
| D-62 | **Preamplificación automática** para evitar saturación, calculada a partir de la curva de respuesta. |
| D-63 | **Importar AutoEQ y Equalizer APO** (`ParametricEQ.txt`) y presets por dispositivo de salida. |
| D-64 | **Cualquier DSP activo desactiva el bit-perfect**, y la ruta de señal lo muestra. Es una regla del producto, no un fallo. |

## 8. Ruta de señal

| ID | Decisión |
|---|---|
| D-70 | **Versión simplificada**, con nodos: Fuente → (conversión del servidor) → Decodificador → DSP → (remuestreo) → Salida/dispositivo. |
| D-71 | **Calidad global en tres niveles:** 🟣 *Bit-perfect* · 🟢 *Sin pérdida, procesado* · 🟡 *Alterado o con pérdida*. Al tocar un nodo se ve el detalle de esa etapa. |
| D-72 | **Los datos salen del motor**, que reporta los hechos reales: formato negociado con el DAC, frecuencia efectiva y si hubo conversión. No se deducen de la configuración. |
| D-73 | **Bit-perfect por niveles de evidencia** (inspirado en el informe de audio del 2026-12-02). La interfaz solo dice lo que puede demostrar: **"Bit-perfect verificado"** cuando hay prueba de integridad (por ejemplo, DoP reconocido por el DAC); **"Ruta bit-perfect"** cuando Nimbeat controla el transporte (USB directo, sin DSP) y el DAC confirmó la frecuencia; **"Bit-perfect solicitado"** cuando se pidió el modo de Android 14+ sin confirmación independiente. Cualquier conversión, DSP o cambio de ruta quita el indicador. |

## 9. Stack técnico

| ID | Decisión |
|---|---|
| D-80 | Kotlin 2.x + Jetpack Compose (Material 3 como base, con un sistema de diseño propio). |
| D-81 | Módulos: `:app`, `:core:model`, `:core:data`, `:core:library` (índice y emparejamiento), `:engine` (C++ y su puente JNI), `:sources:*` (uno por servicio), `:output:cast`, `:output:upnp`, `:feature:*` (pantallas). |
| D-82 | Los módulos `core` y `sources` se escriben en Kotlin puro (sin dependencias de Android donde se pueda), listos para Kotlin Multiplatform. |
| D-83 | Red: OkHttp + kotlinx.serialization. Inyección de dependencias: Koin, compatible con KMP. Corrutinas y Flow. |
| D-84 | Credenciales: tokens cifrados con Android Keystore. Nunca se guardan secretos en el repositorio; las app keys públicas van en `local.properties` o en la configuración de compilación. |
| D-85 | Licencia del repositorio: la actual (Apache 2.0). Dependencias LGPL (FFmpeg, libsoxr) con enlace dinámico. |

## 10. Reutilización de Mod Aurora

| ID | Decisión |
|---|---|
| D-90 | **No se hace fork.** Nimbeat parte de cero. |
| D-91 | **Se puede consultar y portar con atribución**, porque Aurora es Apache 2.0 y decent-player es MIT: el cliente de Dropbox y el lector de etiquetas del mod (código propio del usuario), el driver USB de decent-player (como referencia), y las ideas del modelo de ruta de señal y de la extracción de DSD. |
| D-92 | Las lecciones de Mod Aurora quedan registradas en D-10 a D-16: un solo motor, un solo reloj, DSP nativo y sin capas de `AudioSink`. |

---

## 11. Interfaz: apariencia

| ID | Decisión |
|---|---|
| D-100 | **Tema oscuro** como base, que es el preferido. El tema claro no es prioritario. |
| D-101 | **Paleta por defecto: "Nocturno"**, un morado relajado y poco saturado sobre fondos casi negros. |
| D-102 | **Selector de 6 paletas fijas** (propuesta, sujeta a la maqueta): Nocturno (morado), Medianoche (azul), Bosque (verde), Ámbar (cálido), Vino (rosado/borgoña) y Grafito (neutro, negro OLED). |
| D-103 | **Color según la portada, opcional (ajuste del usuario):** **activado**, la paleta elegida se mantiene como base y los acentos se tiñen según la portada que suena; **desactivado**, el usuario elige la paleta y el color de acento a mano. |
| D-104 | El cálculo de color a partir de la portada debe garantizar el contraste mínimo de WCAG AA para el texto, sin importar la portada. |
| D-105 | **Selector de bibliotecas configurable** (Ajustes › Apariencia): **íconos** en una fila horizontal (por defecto) o **menú desplegable** agrupado por tipo (Nube, Servidores, En el teléfono), para quien tenga muchas fuentes. |
| D-106 | **Biblioteca al abrir la app, configurable:** *Biblioteca unificada* (por defecto) o *la última usada*. |
| D-107 | *(Reemplazada por D-121.)* **Pantalla de reproducción:** Letras y Cola se abren con **botones** (no deslizando); la portada se reduce y el panel ocupa el espacio. Debajo del título va un chip de calidad que abre la Ruta de señal. Botones inferiores: Letras · Cola · Ecualizador · Salida. |
| D-108 | *(Actualizada por D-121: se agrega Reproduciendo al menú.)* **Navegación:** barra inferior Inicio · Biblioteca · Buscar · Ajustes, con minirreproductor fijo. Las fuentes se gestionan en Ajustes › Fuentes y cuentas. Referencia visual: [`docs/maqueta/borrador-navegable.html`](maqueta/borrador-navegable.html). |

## Pendientes

- [ ] Fase 0 en LG G7/V50 y con el segundo DAC (ALC5686): **pospuesta** por decisión del usuario (2026-12-03). La fase 0 se cierra por ahora con el Samsung S24 y el FiiO Q11. `minSdk 28` se mantiene.

- [ ] Maqueta de navegación y pantallas (herramienta: Figma; ver la conversación del 2026-12-02).
- [ ] Resultados de la fase 0:
  - [x] USB directo PCM en S24 + Q11: criterio de la fase 0a cumplido (FLAC 24/96 de 516,9 s, 0 silencios, frecuencia confirmada y medida 96000, 0 feedback rechazados, 0 URB con error).
  - [x] Bit-perfect de Android en el S24: no disponible con el Q11 (ver D-21).
  - [x] DSD nativo en el Q11 (2026-12-03): DSD256 por el alt 4 `RAW_DATA` con orden **MSB primero** ("Nativo A") suena bien; 0 silencios, frecuencia confirmada 352800 y medida 352799,9. LSB primero ("Nativo B") da ruido, como se esperaba. Por revisar: un "tick" ocasional que puede ser de los audífonos o del archivo (comparar con otra app y otros audífonos).
  - [x] DoP en el Q11 (2026-12-03): DSD128 a 352,8 kHz suena bien, frecuencia confirmada y 0 silencios. Es el nivel **"Bit-perfect verificado"** de D-73. DSD256 no cabe en DoP con el Q11 (necesitaría PCM a 705,6 kHz y el Q11 llega a 384 kHz); va por DSD nativo.
  - [x] Devolver el DAC a Android sin desconectar el cable (D-27): **no funciona en el S24**. Android sigue mostrando el mismo dispositivo, pero no le saca audio hasta que se reconecta el cable. Ver la nueva D-27 (modos Exclusivo, Compartido y Automático).
  - [x] Modo compartido en el S24 (Lab 0.0.5): pedir el mezclador a la frecuencia del archivo evita el remuestreo (96 kHz / 24 bits y 44,1 kHz / 16 bits confirmados con `dumpsys`). Ver D-27.
    - Lab 0.0.4 (`dumpsys media.audio_flinger`, 2026-12-03): sin mezclador preferido, Samsung abre el Q11 **fijo a 48 kHz y 24 bits** y remuestrea (un FLAC 24/96 salía a 48 kHz), con su cadena de efectos (SoundAlive / SoundBooster) en esa salida. La solicitud del mezclador falló por un error nuestro: faltaba el permiso `MODIFY_AUDIO_SETTINGS`.
    - Android sigue viendo el Q11 como `card=1;device=0` después de liberarlo; la lista de tarjetas del kernel no es accesible para las apps.
  - [x] Aviso de audio atascado (D-27): funciona (1,3 s en 4,1 s tras liberar el DAC).
  - [x] Robustez: desconectar en compartido detiene la reproducción; desconectar en exclusivo avisa "DAC desconectado" y se reconecta bien. El archivo mono o multicanal se resuelve en la fase 1 (el motor duplicará mono a estéreo).
  - [x] Robustez: desconectar en USB directo (la app se detiene sin cerrarse) y permiso negado, bien.
  - [ ] Quad DAC en el G7 (fase 0b, pospuesta).
