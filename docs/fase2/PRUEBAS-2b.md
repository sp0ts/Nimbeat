# Fase 2b: pruebas de Dropbox

**Nimbeat 0.1.0-dev13** agrega **Dropbox** como fuente de la biblioteca:

- login en el navegador, sin guardar tu contraseña;
- eliges la carpeta de música navegando por tu Dropbox;
- lee las etiquetas sin bajar las canciones enteras;
- al actualizar, solo pide a Dropbox lo que cambió.

Reproducir ya funciona, de forma **provisional**: cada canción se descarga entera antes de sonar, así que la primera tarda unos segundos (más con archivos hi-res o DSD). La siguiente de la cola se baja mientras suena la actual. El streaming de verdad es la 2c.

Se instala encima de la versión anterior.

## Antes de empezar: revisar la app de Dropbox

En [dropbox.com/developers/apps](https://www.dropbox.com/developers/apps), en la app **Nimbeat**, pestaña **Settings**:

1. **OAuth 2 › Redirect URIs:** debe estar `db-mhhgwasnm5fdt9b://oauth2` (agrégala si falta y toca **Add**).
2. **OAuth 2 › Allow public clients (Implicit Grant & PKCE):** debe estar en **Allow**.
3. En la pestaña **Permissions** deben estar marcados `account_info.read`, `files.metadata.read` y `files.content.read`, con **Submit** guardado. Si cambias los permisos después de conectar, hay que volver a conectar.

## Prueba 1: conectar y elegir la carpeta

1. En **Biblioteca › Fuentes**, toca **Conectar Dropbox**. Se abre el navegador con el login de Dropbox.
2. Inicia sesión y acepta los permisos (solo lectura). Al aceptar debe volver solo a Nimbeat, con "Conectando con Dropbox…".
3. Aparece **Carpeta de música** con tu cuenta y la raíz de Dropbox. Entra a `Musica` → `Libreria` y toca **Usar esta carpeta**.
4. Empieza el escaneo: "Buscando archivos…" (sube de a 2000) y después "Leyendo etiquetas: X de Y".
5. Anota cuánto tarda la colección completa (~4300 canciones) y si aparece algún error.

Si el navegador no vuelve a Nimbeat o sale un error de Dropbox, mándame una captura de la pantalla del navegador.

## Prueba 2: biblioteca

Lo mismo que la prueba 3 de la 2a, ahora con lo de Dropbox:

- álbumes, portadas, varios discos y recopilatorios;
- artistas del álbum / todos y "Aparece en";
- DSF/DFF con título y portada;
- búsqueda sin tildes.

Si la misma canción está en el teléfono y en Dropbox, en el mismo álbum, debe aparecer **una sola vez**.

## Prueba 3: reproducir

1. Abre un álbum de Dropbox y toca **Reproducir**. La primera canción tarda unos segundos en empezar (se descarga) y después suena normal.
2. Deja que pase a la siguiente: debe ser sin pausa (gapless) si el álbum lo es, porque la siguiente ya se bajó.
3. Pruébalo en **Exclusivo** con el Q11 y revisa la **ruta de señal**: debe verse igual que con un archivo del teléfono.
4. Vuelve a reproducir una canción que ya sonó: debe empezar al instante (está en la caché).
5. Con el **modo avión**, reproduce algo que no hayas escuchado: debe salir un error de "no se pudo descargar de la nube", sin cerrarse la app.

## Prueba 4: actualizar, cancelar y reconectar

1. Toca **Actualizar** en la fuente de Dropbox: debe terminar en pocos segundos con "(sin cambios)".
2. Desde el PC, mueve o agrega un álbum dentro de la carpeta de música y toca **Actualizar**: solo debe leer ese álbum.
3. A mitad de una lectura, toca **Cancelar** y luego **Actualizar**: sigue donde quedó.
4. Activa el modo avión a mitad del escaneo: se detiene con un error de conexión. Quita el modo avión y toca **Actualizar**: sigue donde quedó.
5. (Opcional) Conecta una **segunda cuenta** de Dropbox: Dropbox debe preguntar qué cuenta usar.
6. (Opcional) En dropbox.com › Configuración › Apps conectadas, quita Nimbeat y toca **Actualizar**: debe decir "Dropbox pide volver a conectar la cuenta" con el botón **Reconectar**. Reconecta y elige la misma carpeta: debe seguir con la misma biblioteca, sin duplicar álbumes.

## Qué mandarme

- Tiempo del primer escaneo y número de canciones (comparado con las ~4300 que tienes).
- Errores, con captura.
- Cuánto tarda en empezar una canción FLAC normal y una hi-res con tu conexión.
