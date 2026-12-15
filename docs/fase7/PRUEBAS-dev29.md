# Pruebas de la dev29 · Tidal (fase 7a, D-132)

Instala `nimbeat-0.1.0-dev29.apk` encima de la dev28. La biblioteca, las playlists y los ajustes se conservan: la base de datos se actualiza sola. La app de prueba "Tidal (prueba)" puede quedar instalada; no se mezcla con Nimbeat.

Lo que no se pudo probar en el PC: el login y la reproducción con tu cuenta real. Si algo falla, toca **Ajustes › Diagnóstico › Copiar informe** justo después: ahora trae una sección "== Tidal ==" con las últimas peticiones (sin contraseñas ni tokens).

## 1. Conectar la cuenta

1. **Ajustes › 01 Fuentes y cuentas › Conectar Tidal**.
2. Se abre la página de Tidal dentro de Nimbeat. Escribe tu correo y contraseña ahí.

**Qué debe pasar:** vuelve solo a **Ajustes › Tidal** con "Cuenta conectada · inicio de sesión web · hasta Hi-Res" y empieza a sincronizar. En **Fuentes y cuentas** aparece Tidal con el avance.

- Si la página no carga, toca **¿No carga? Conectar con un código**: abre el enlace (o cópialo al PC), confirma el código y Nimbeat se conecta solo. Ese modo llega hasta calidad CD.

**Mándame:** si conectó por web, cuánto tardó la primera sincronización y los números de "Qué entra a tu biblioteca".

## 2. Tu biblioteca de Tidal

1. **Biblioteca** › tarjeta **Tidal**.
2. Revisa "En tu biblioteca": tus álbumes con me gusta, los de tus canciones con me gusta y los de tus playlists, con la sigla **TD** y su sello de calidad.
3. Toca **Unificada**: si un álbum está en el teléfono o en Dropbox y en Tidal, sale una sola vez con sus siglas (TE, DB, TD).

**Qué debe pasar:** las cantidades coinciden con tu cuenta de Tidal (con unos minutos de diferencia como mucho).

## 3. Reproducir

1. Reproduce un álbum de Tidal en **calidad CD** y otro **Hi-Res** (24/96 o más) con el Q11 en Exclusivo.
2. Mira la franja del reproductor y la **ruta de señal**: el origen debe decir "Tidal · streaming, sin descarga", con el formato y la calidad reales.
3. Adelanta con la barra y deja pasar el cambio de canción.

**Qué debe pasar:** suena en pocos segundos, bit-perfect si el ecualizador está apagado, sin corte entre canciones (gapless) y el seek funciona también en Hi-Res.

**Mándame:** cuánto tarda en sonar en CD y en Hi-Res, y si el seek en Hi-Res responde bien.

## 4. Calidad y copia que suena

1. **Ajustes › Tidal › Calidad**: elige una calidad para Wi-Fi y otra para datos móviles. Con datos, la canción siguiente debe sonar en la calidad de datos.
2. Busca una canción que tengas en el teléfono o en Dropbox **y** en Tidal. Con **Preferir mi copia** (por defecto) suena la tuya; cambia a **Preferir Tidal** y debe sonar la de Tidal mientras haya conexión.

## 5. Catálogo y Buscar

1. Biblioteca › Tidal › **Catálogo de Tidal**: mixes "Para ti" y "Novedades de artistas que sigues".
2. Abre un álbum que **no** tengas: **Reproducir**, **Aleatorio**, **A la cola**, **Agregar a playlist** y **Agregar a la biblioteca**.
3. Abre un artista: **Seguir / Siguiendo**, canciones populares, álbumes y EP.
4. **Buscar**: escribe un artista. Primero salen tus resultados ("En tu biblioteca…") y después "En el catálogo de Tidal". Los chips de arriba limitan la búsqueda a Teléfono, Dropbox o Tidal.

**Qué debe pasar:** "Agregar a la biblioteca" lo deja en tu biblioteca **y** en tus favoritos de Tidal.

## 6. Me gusta en las dos direcciones

1. En Nimbeat marca me gusta a una canción de Tidal. Abre la app de Tidal: debe aparecer en tus favoritos.
2. En la app de Tidal quita el me gusta a otra canción. En Nimbeat toca **Ajustes › Tidal › Sincronizar ahora**: debe perder el me gusta.
3. Revisa el registro de cambios en Ajustes › Tidal: **→** lo enviado a Tidal y **←** lo recibido.
4. En modo avión marca un me gusta: queda en espera y se envía al volver la conexión.

## 7. Playlists de Tidal

1. Biblioteca › Playlists: tus playlists de Tidal aparecen con "Desde tu cuenta de Tidal · se actualiza sola".
2. Ábrela: no tiene Editar. En **⋮** toca **Duplicar para editar**: la copia sí se edita.
3. Cambia algo de esa playlist en la app de Tidal y toca **Sincronizar ahora**: la copia de solo lectura debe cambiar y tu duplicado no.

## 8. Quitar Tidal

**Ajustes › Tidal › Quitar Tidal** › confirma.

**Qué debe pasar:** desaparecen la fuente, sus canciones y sus playlists de solo lectura. Tus duplicados y lo del teléfono y Dropbox se quedan. No se borra nada en tu cuenta de Tidal.

## Para compilar con Tidal en GitHub Actions (opcional)

Los APK que te mando ya traen Tidal. Solo si quieres que la compilación automática de GitHub también lo traiga, carga una vez estos 4 secretos en el repositorio (**Settings › Secrets and variables › Actions › New repository secret**):

- `NIMBEAT_TIDAL_DEVICE_CLIENT_ID`
- `NIMBEAT_TIDAL_DEVICE_CLIENT_SECRET`
- `NIMBEAT_TIDAL_PKCE_CLIENT_ID`
- `NIMBEAT_TIDAL_PKCE_CLIENT_SECRET`

Los valores son los identificadores de cliente que usaba la app de prueba de la rama `claude/busy-maxwell-09gg5c`. Si no los cargas, ese APK sale igual, pero sin Tidal. Para compilar en tu PC, van en `local.properties` como `nimbeat.tidal.deviceClientId=…` (y los otros tres); ese archivo no se sube a GitHub.
