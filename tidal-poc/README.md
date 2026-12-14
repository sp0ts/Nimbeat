# Tidal · prueba de concepto

App Android **separada de Nimbeat**, solo para comprobar que se puede **conectar a Tidal y reproducir**.
No tiene nada de lo de Nimbeat: ni motor propio, ni bit-perfect, ni ecualizador, ni biblioteca, ni caché.
Reproduce con el reproductor estándar de Android (Media3/ExoPlayer).

El cliente de Tidal está escrito en Kotlin a partir de [python-tidal](https://github.com/EbbLabs/python-tidal)
(API no oficial). Los identificadores de cliente van **fijos en el código solo para esta prueba**.

## Qué hace

- **Login web** (WebView de Tidal, PKCE): el único con el que Tidal entrega **Hi-Res**.
  Si la página no carga en la app, "Abrir en el navegador" y pegar la dirección final (la página "Oops").
- **Login con código** (como en una TV): plan B, llega hasta **calidad CD**.
- **Buscar** canciones y ver **mis favoritos**.
- **Reproducir**: play/pausa, barra de progreso, notificación y pantalla apagada.
- Muestra **qué entregó Tidal** (calidad, bits/kHz, códec, enlace directo o DASH) y **qué recibe el decodificador de Android**.
- **Ajustes**: calidad que se pide (AAC 96, AAC 320, CD, Hi-Res) y cerrar sesión.
- **Registro**: cada petición a Tidal y su respuesta, con "Copiar todo" para pasármelo si algo falla.

## Instalar

APK: `app/build/outputs/apk/debug/app-debug.apk`, o el artefacto `tidal-poc-apk` de GitHub Actions
(flujo "Tidal PoC"). Se llama "Tidal (prueba)" y convive con Nimbeat (`app.nimbeat.tidalpoc`).
Va firmado con una clave de depuración fija (`app/debug.keystore`): las versiones nuevas se instalan encima.

## Guía de pruebas

1. **Login web.** "Iniciar sesión (web, permite Hi-Res)" → entra con tu cuenta.
   - ✅ Pasa a Buscar. En Ajustes dice "Login web: Hi-Res disponible".
   - ❌ Si la página no carga o queda en blanco: "¿No carga? Abrir en el navegador", inicia sesión, copia la dirección de la página "Oops" y pégala.
2. **Login con código** (opcional: cierra sesión primero). Abre el enlace, confirma el código.
   - ✅ Entra. En Ajustes: "Login con código: máximo calidad CD".
3. **Buscar** algo y tocar una canción marcada **CD**.
   - ✅ Suena. Abajo: `Tidal: LOSSLESS · 16 bit / 44.1 kHz · FLAC · BTS`.
4. Tocar una canción marcada **HI-RES** (con login web y calidad Hi-Res en Ajustes).
   - ✅ Suena. Abajo: `Tidal: HI_RES_LOSSLESS · 24 bit / 96.0 kHz · FLAC · DASH` (o la frecuencia que tenga).
   - Con login con código debería bajar a `LOSSLESS`.
5. **Favoritos**: aparecen tus canciones favoritas y se reproducen.
6. **Pantalla apagada**: sigue sonando y hay notificación con play/pausa.
7. **Cerrar y abrir la app**: sigue conectada (no pide login de nuevo).
8. Con calidad **AAC 320** en Ajustes: suena y dice `HIGH · … · MP4A`.

Si algo falla: pestaña **Registro → Copiar todo** y pégamelo.

## Límites conocidos

- Lo que Tidal entregue cifrado (Dolby Atmos, por ejemplo) no se reproduce: se avisa en pantalla.
- Android puede remuestrear o bajar a 16 bit al reproducir Hi-Res: esta prueba no hace bit-perfect (eso es trabajo del motor de Nimbeat).
- La sesión se guarda sin cifrar en el teléfono y los identificadores de cliente están en el código: válido solo para la prueba.
- API no oficial: Tidal puede cambiarla sin aviso.
