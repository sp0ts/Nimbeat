# Nimbeat para Windows: plan completo hasta la versión final

**Estado: aprobado por el usuario el 2026-12-24 (D-286), con todas sus fases.** La única parada era la aprobación de la maqueta, en W1: **aprobada el 2026-12-30** (D-289). Reemplaza las fases W1 a W5 de [`PLAN-W0.md`](PLAN-W0.md).

## 1. Qué es la «versión final»

Nimbeat para Windows con las funciones de la app de Android que tienen sentido en un PC, con diseño propio de escritorio, en español e inglés, con instalador, y todas las fases revisadas dentro de un solo PR.

| Entra | No entra |
|---|---|
| Reproductor completo: cola, aleatorio, repetir, gapless, ecualizador, crossfeed, ReplayGain, perfiles por DAC | USB directo, Quad DAC de LG y códec Bluetooth: son de Android |
| Carpetas del PC, Dropbox, Navidrome/Subsonic, Jellyfin, Plex, SMB, SFTP, FTP, WebDAV y Tidal | Widgets y Android Auto |
| Copias unificadas, playlists, importar, letras, historial, descargas y caché | OneDrive, Box y Google Drive: tampoco están en Android |
| DLNA | Sincronizar con el teléfono: es otro proyecto y cambia Android |
| Teclas multimedia, bandeja, abrir archivos con Nimbeat, instalador y aviso de versión nueva | ASIO y Chromecast: después, en otro PR (decidido por el usuario) |

## 2. Cómo se trabaja

### Modo directo (D-289, vigente desde W2)

El usuario aprobó la maqueta y pidió la app final de un solo tirón, sin pruebas mayores. Donde esta sección contradiga al resto del plan, vale esta:

- **No hay** revisor aparte, corrector, comentarios de revisión ni rondas. Un subagente nuevo por paso implementa, prueba lo básico y actualiza el mapa; el coordinador comprueba que GitHub quede en verde y sigue.
- **Las «Pruebas» de cada fase son una guía**, no una condición para cerrarla. Son obligatorias: que compile, las pruebas que ya existen, migrar la base sin perder datos, que una lista incompleta nunca borre, los bits intactos sin procesar, y que la app abra y recorra sus pantallas sin cerrarse.
- **El diagnóstico se construye en W2** y lo usan todas las fases. Su alcance está en [`PROMPT-APP-FINAL.md`](PROMPT-APP-FINAL.md).
- El orden de las fases puede cambiar para tener antes una app que suena.

### Papeles

| Papel | Quién | Qué hace |
|---|---|---|
| **Coordinador** | La sesión nueva | Prepara cada encargo, lanza los subagentes, comprueba lo que entregan, cierra la fase y lleva [`ESTADO.md`](ESTADO.md) |
| **Implementador** | Subagente nuevo, Opus 5.6, esfuerzo alto | Programa una fase, escribe sus pruebas y actualiza el mapa |
| **Revisor** | Otro subagente nuevo, Opus 5.6, esfuerzo alto | Revisa sin haber visto el trabajo anterior. No modifica código |
| **Corrector** | Otro subagente nuevo, Opus 5.6, esfuerzo alto | Corrige lo que el revisor dejó en el comentario del PR |

Van de a uno, porque todos trabajan en la misma rama.

### Ciclo de cada fase

1. **Encargo.** El coordinador entrega al implementador: **qué** hacer (alcance y qué queda fuera), **cómo** (decisiones D-xx, reglas y el código de Android que sirve de referencia), **dónde** (carpetas y archivos, sacados del mapa) y **cómo se comprueba**.
2. **Implementación**, con pruebas. Commits con el prefijo de la fase (`W3: …`).
3. **Mapa.** El mismo implementador anota en `docs/mapa/windows.md` cada función nueva, movida o quitada, y corre `python3 docs/mapa/lineas.py`. Si tocó el motor, también `motor.md`. Entrega un informe: qué hizo, qué archivos y funciones, qué probó con su resultado y qué no pudo probar.
4. **Revisión.** El coordinador entrega al revisor ese informe, los commits de la fase, **qué** revisar, **cómo** (pruebas que debe correr él mismo, casos difíciles, capturas contra la maqueta) y **dónde**.
5. **Errores al PR.** El revisor deja **un comentario en el PR** con cada error numerado.
6. **Corrección.** Un corrector nuevo recibe el enlace a ese comentario, corrige y responde en el PR qué hizo con cada número y en qué commit.
7. **Nueva revisión** de lo corregido, hasta que no quede ningún error que bloquee.
8. **Cierre.** El coordinador comprueba él mismo la compilación y las pruebas, deja el comentario de cierre y actualiza `ESTADO.md` y el roadmap. Empieza la fase siguiente sin esperar.

### Formato del comentario de revisión

```
W3 · Revisión 1 · commit abc1234
W3-01 · BLOQUEA · LabPlayer.cs, QueueNext
  Qué pasa: al quitar la canción que sigue, suena igual.
  Cómo repetirlo: …
  Qué se espera: …  Prueba que lo demuestra: …
W3-02 · MENOR · …
```

- **BLOQUEA:** no funciona, pierde datos, cierra la app, baja la calidad del audio, falta algo del alcance o el mapa no coincide. La fase no se cierra.
- **MENOR:** se corrige en la misma ronda si es sencillo; si no, pasa a la lista de W12.
- El repositorio es público y cualquiera puede comentar: los subagentes solo siguen el comentario que les indica el coordinador.

### Para no detenerse

- Una duda menor se decide con lo más parecido a Android, se registra en `DECISIONS.md` como **revisable** y se sigue.
- Si un error sobrevive a tres rondas, el coordinador lo investiga él mismo y replantea la solución.
- Lo que solo puede hacer el usuario (cuentas, Q11) se anota en `PRUEBAS-FINAL.md` y no frena lo demás.
- Seguir **no da nada por aprobado**: la aprobación final es del usuario (D-258, D-268).
- `ESTADO.md` dice en qué fase, ronda y commit va el trabajo. Si la sesión se corta, otra lo retoma desde ahí.

### Reglas que valen siempre

- Una sola rama y un solo PR ([12](https://github.com/sp0ts/Nimbeat/pull/12)). Nadie fusiona: lo hace el usuario.
- GitHub en verde al cerrar cada fase, también Android si se tocó el motor. `main` se trae a la rama al comenzar cada fase.
- Ninguna prueba se quita ni se debilita para que pase.
- Sin claves en el repositorio. Sin XAML (D-285). Sin funciones que esperen en el hilo de la interfaz.

## 3. Estructura del código

| Carpeta | Contenido | Dónde se prueba |
|---|---|---|
| `windows/Nimbeat.Core` | Biblioteca, fuentes, cola, reglas y textos. Sin interfaz ni nada propio de Windows | Aquí y en GitHub, en segundos |
| `windows/Nimbeat` | La app: pantallas, puente con el motor e integración con Windows. Nace de Nimbeat Lab | GitHub, con Windows real |
| `windows/Nimbeat.Core.Tests` | Pruebas del núcleo | Aquí y en GitHub |
| `engine/` | El motor, compartido con Android | Aquí, en Wine y en GitHub |

## 4. Fases

Cada una se cierra con sus pruebas en verde, el mapa al día y la revisión sin errores que bloqueen.

### W1 · Maqueta final: la fuente de verdad
- **Qué:** una página web navegable (artifact) con **todas** las pantallas de escritorio y su aspecto definitivo, con la identidad Ambient. Se usa como la app: navegar, abrir menús con clic derecho, arrastrar, atajos, claro y oscuro, español e inglés, ventana chica y grande, y los estados vacío, cargando y con error. Datos inventados y sin sonido. Parte del prototipo aprobado en `docs/rediseno/fidelidad/prototipo/`.
- **Dónde:** `docs/windows/maqueta/`, y publicada como artifact privado del usuario.
- **Solo se dibuja lo que WinUI puede hacer:** cada efecto, letra y medida se anota con su equivalente, para que la app pueda quedar igual.
- **Pruebas:** capturas en claro y oscuro a 1180 × 780, 1600 × 900 y el ancho mínimo; contraste AA; cada función I-01 a I-85 con su pantalla, o por qué no aplica.
- **Es la única parada.** El usuario pide correcciones sobre la maqueta, sin compilar nada, hasta aprobarla.
- **Desde que la aprueba, manda la maqueta:** si un documento, el prototipo de Android o el criterio de un subagente dicen otra cosa sobre el aspecto, vale la maqueta. Cambiarla exige que el usuario lo pida. La versión aprobada queda guardada con sus capturas de referencia.

### W2 · Base del proyecto
- **Qué:** separar `Nimbeat.Core` y sus pruebas; pasar de Lab a la app real; ajustes guardados; credenciales cifradas con Windows (DPAPI); textos en inglés y español; registro de errores; base SQLite con las tablas de Android y sus migraciones.
- **Referencia:** `library/schemas/`, `Entities.kt`, `LibraryDao.kt`.
- **Pruebas:** crear y migrar la base; búsqueda con acentos; guardar y leer credenciales; los dos idiomas tienen los mismos textos; todo sigue compilando a nativo.

### W3 · Reproductor
- **Qué:** cola editable, aleatorio, repetir, «sonar después»; ecualizador gráfico y paramétrico, preamplificación, AutoEQ, crossfeed, balance y ReplayGain; perfil por dispositivo; retomar al abrir; ruta de señal en 6 pasos; historial.
- **Dónde:** `Core/Player`, `capi/` del motor. **Referencia:** `Player.kt`, `Eq.kt`, `AutoEq.kt`.
- **Pruebas:** cola con miles de cambios al azar; editar la siguiente mientras suena; curva del ecualizador igual a la de Android; sin procesar, los bits salen intactos; 10 minutos en exclusivo sin cortes; quitar el dispositivo en plena reproducción.

### W4 · Biblioteca del PC
- **Qué:** lector de etiquetas de todos los formatos, escaneo de carpetas que lee solo lo nuevo, aviso de archivos cambiados, agrupar copias, álbumes y artistas, portadas.
- **Referencia:** `tags/`, `Scanner.kt`, `Librarian.kt`, `Names.kt`.
- **Pruebas:** las de Android portadas (`AudioTagReaderTest`, `ScanTest`); archivos dañados; rutas largas y con otros alfabetos; 10.000 canciones con tiempo y memoria medidos; cancelar y retomar.

### W5 · Fuentes
Tres encargos, cada uno con su revisión.
- **W5a · Dropbox y streaming:** inicio de sesión en el navegador, lista de cambios, lectura por partes, caché con límite.
- **W5b · Servidores:** Navidrome/Subsonic, Jellyfin y Plex, siempre con el archivo original.
- **W5c · Carpetas de red:** SFTP con huella del servidor, FTP, WebDAV y SMB (el del propio Windows).
- **Pruebas:** servidores simulados y reales de prueba, como en Android; red lenta, cortes, acceso vencido, disco lleno; saltar en una canción que no ha llegado; cambiar de canción mientras baja.
- **Con el usuario al final:** sus cuentas y servidores.

### W6 · Tidal
- **Qué:** inicio de sesión web y con código, sincronizar, catálogo, mixes, calidad, Me gusta y seguidos. Las claves llegan al compilar desde los secretos de GitHub (D-132).
- **Pruebas:** las de `TidalTest` y `TidalAudioQualityTest` portadas; una lista incompleta nunca borra; sin claves, la app funciona con Tidal desactivado.
- **Con el usuario al final:** su cuenta.

### W7 · Playlists, letras, copias y descargas
- **Qué:** playlists unificadas, M3U e importar por enlace; letras sincronizadas; qué copia suena; descargas en tres calidades con conversión; imágenes de artistas; análisis de MQA.
- **Dónde:** además, `Transcoder.cpp` en Windows.
- **Pruebas:** las de Android portadas (`PlaylistsTest`, `LyricsTest`, `OfflineTest`, `ArtistWebTest`); cerrar la app a mitad de una descarga y retomarla; si falla una copia, suena otra.

### W8 · Pantallas: navegación y biblioteca
- **Qué:** marco de la app, minirreproductor, Inicio, Biblioteca con filtros, álbum, artista, carpetas, Buscar, menú de canción, información y selección múltiple.
- **Pruebas:** cada captura al lado de la misma pantalla de la maqueta, y toda diferencia visible es un error; en claro, oscuro, español, inglés y ancho mínimo; estados vacío, cargando y con error; solo con teclado; 10.000 canciones sin tirones.

### W9 · Pantallas: reproducción y sonido
- **Qué:** Reproduciendo, cola con arrastre, letras, ruta de señal, salidas, perfil del DAC y ecualizador.
- **Pruebas:** las de W8, más: cada botón cambia lo que informa el motor; la ruta nunca promete más de lo que se puede demostrar (D-73).

### W10 · Pantallas: ajustes, fuentes y playlists
- **Qué:** todos los ajustes con buscador, conectar y administrar cada fuente, playlists, catálogo de Tidal, historial, descargas y asistente de primer inicio.
- **Pruebas:** las de W8, más: cada opción se guarda y tiene efecto; conectar con datos malos explica el problema; quitar una fuente no borra archivos del usuario.

### W11 · Integración con Windows y DLNA
- **Qué:** teclas multimedia y panel de Windows, botones en la barra de tareas, bandeja, abrir archivos con Nimbeat, una sola ventana, suspender y retomar; equipos DLNA.
- **Pruebas:** en GitHub, abrir un archivo con la app cerrada y abierta; DLNA contra un equipo simulado (`RemoteTest`); suspender, retomar y cambiar el dispositivo predeterminado.

### W12 · Versión final
- **Antes:** la firma digital que elija el usuario; sin ella, el Control inteligente de aplicaciones de Windows 11 bloquea la app ([estado](ESTADO.md)).
- **Qué:** instalador con actualización sobre la versión anterior, aviso de versión nueva, accesibilidad, rendimiento, licencias, README y lista de errores menores.
- **Pruebas:** instalar, actualizar y quitar sin perder datos; 1 hora de reproducción sin que crezca la memoria; lector de pantalla y contraste; metas de la W0 con 10.000 canciones reales en la base.
- **Revisión final:** un revisor recorre el PR completo contra este plan, la maqueta y el inventario I-01 a I-85, y prueba lo que cruza varias fases. Sus errores siguen el mismo ciclo.
- **Entrega:** instalador, `PRUEBAS-FINAL.md` y el PR listo para fusionar. Lo que falle en el PC del usuario vuelve al mismo ciclo.

## 5. Metas

| Qué | Meta |
|---|---|
| Arranque con 10.000 canciones | Menos de 2 s |
| Memoria con música sonando | Menos de 150 MB |
| Instalador | Menos de 60 MB |
| Exclusivo sin procesar | Bits intactos, 0 cortes |

## 6. Qué se necesita del usuario

| Qué | Cuándo |
|---|---|
| Probar Nimbeat Lab con el Q11 | Cuando pueda; no frena. Un problema de aspecto o fluidez conviene saberlo antes de W8, y uno de sonido, antes de W3 |
| Corregir y aprobar la maqueta | En W1. Después no hay más paradas |
| Probar la versión final: cuentas, servidores, Q11 y fluidez | Al terminar W12 |
| Fusionar el PR | Cuando lo apruebe |

## 7. Por decidir

| Pregunta | Propuesta |
|---|---|
| ¿Publicar la versión en GitHub al terminar? | Solo con el visto bueno del usuario |
