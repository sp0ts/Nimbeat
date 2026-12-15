# Pruebas de la dev32 · Servidores, carpetas de red y Android Auto (D-135, D-136)

Instala `nimbeat-0.1.0-dev32.apk` encima de la dev31. No cambia la base de datos: todo se conserva.

Todo esto lo probé en el PC contra servidores de prueba: Navidrome/Subsonic, Jellyfin y Plex simulados; FTP, SFTP y Samba (SMB) reales; WebDAV simulado; y el menú de Android Auto sin auto. Falta lo que solo se puede probar contigo: tus servidores, tu red y tu auto. No hace falta que pruebes todo de una vez; ve contándome lo que alcances.

## Qué trae

- **Ajustes › Fuentes y cuentas › Conectar un servidor:** Navidrome / Subsonic, Jellyfin o Plex.
- **Ajustes › Fuentes y cuentas › Agregar carpeta de red:** SMB (carpeta compartida de Windows o NAS), SFTP, FTP/FTPS o WebDAV (Nextcloud, NAS).
- Los servidores y las carpetas aparecen en la Biblioteca unificada y en el selector de bibliotecas ("Servidores y red"), con su color y su sigla (SU, JF, PX, SMB, SF, FTP, WD).
- **Android Auto:** Nimbeat aparece en el auto con Recientes, Playlists, Álbumes y Artistas, búsqueda y voz.
- **Buscar** recuerda la búsqueda cuando abres un álbum o artista y vuelves con Atrás.

---

## 1. Jellyfin (el que ya tienes)

1. **Ajustes › Fuentes y cuentas › Conectar un servidor › Jellyfin.**
2. Dirección: la misma que abres en el navegador, por ejemplo `http://192.168.1.10:8096`. Usuario y clave de Jellyfin.
3. Toca **Probar**: debe decir "Funciona: Jellyfin 10.x · nombre del servidor".
4. Toca **Conectar**. Vuelve a Fuentes y empieza a sincronizar ("Buscando archivos…").

**Qué debe pasar:**
- La sincronización tarda segundos o pocos minutos, no media hora: no lee las etiquetas, las pide al servidor.
- En Biblioteca, los álbumes de Jellyfin con su portada y la sigla **JF**.
- Las playlists de Jellyfin aparecen en Biblioteca › Playlists con "Desde tu servidor · se actualiza sola"; se pueden duplicar para editarlas.
- Una canción suena en 1 a 2 segundos. En Reproduciendo, el origen dice "Jellyfin · nombre del servidor" y la ruta de señal muestra el formato original (FLAC 16/44,1, 24/96, etc.).
- En un álbum, **Descargar** lo deja disponible sin conexión.

**Mándame:** cuántas canciones tienes y cuánto tardó la sincronización; si alguna canción no suena, cuál es y qué formato tiene.

## 2. Navidrome (para instalar en casa)

La forma más simple es con Docker en el PC donde está tu música:

```bash
docker run -d --name navidrome -p 4533:4533 -v "/ruta/a/tu/musica:/music:ro" -v navidrome-data:/data deluan/navidrome:latest
```

Abre `http://localhost:4533` en el PC, crea el usuario administrador y espera a que termine de escanear. Sin Docker, Navidrome también tiene instalador para Windows en su página.

En el teléfono:

1. **Conectar un servidor › Navidrome / Subsonic.**
2. Dirección `http://IP-del-PC:4533`, tu usuario y tu clave. **Probar** › **Conectar**.

**Qué debe pasar:** igual que Jellyfin, con la sigla **SU**. Navidrome entrega el archivo original, así que los FLAC Hi-Res suenan bit-perfect al DAC.

## 3. Plex (si lo instalas)

1. **Conectar un servidor › Plex › Iniciar sesión en Plex.**
2. Se abre la página de Plex: inicia sesión y acepta. Vuelve a Nimbeat: la pantalla sigue sola.
3. Elige tu servidor en la lista.

**Qué debe pasar:** conecta por la dirección de la casa si estás en tu Wi-Fi; fuera de casa, por internet si tu Plex lo permite. Biblioteca con la sigla **PX** y las playlists de música de Plex.

## 4. Carpeta de red (algo casero)

La más fácil es compartir una carpeta de Windows:

1. En el PC: clic derecho en la carpeta de música › **Propiedades › Compartir › Compartir…** y agrega tu usuario con permiso de lectura. Anota el nombre del equipo o su IP (`ipconfig`).
2. En el teléfono: **Agregar carpeta de red › SMB.**
3. Dirección: `\\192.168.1.10\Musica` (o `smb://192.168.1.10/Musica`). Usuario y clave de Windows; si usas cuenta Microsoft, el correo y esa clave.
4. **Probar y elegir carpeta:** navega a la carpeta de música y toca **Usar esta carpeta**.

**Qué debe pasar:** escanea igual que Dropbox (lee etiquetas, portadas de carpeta, `.lrc`), pero en la red de la casa suele ser bastante más rápido. Sigla **SMB**. En Ajustes › la fuente están "Organizar por" y "Portada", como en las otras carpetas.

Otras opciones, si tienes cómo: **SFTP** a un PC con Linux o un NAS (`sftp://IP/home/usuario/Musica`); **FTP** (`ftp://IP/Musica`); **WebDAV** de Nextcloud (`https://tu-nube/remote.php/dav/files/usuario/Musica`). En SFTP, la primera vez se muestra la huella del servidor y se recuerda.

**Mándame:** cuánto tardó el escaneo y cuántas canciones; si falla, el mensaje exacto.

## 5. Volver a conectar

1. En **Fuentes y cuentas**, toca **Opciones** en un servidor o una carpeta de red › **Cambiar usuario o clave**.
2. Escribe una clave equivocada y toca **Conectar** (o **Probar y elegir carpeta**).

**Qué debe pasar:** un aviso claro ("Usuario o clave no válidos"); nada se borra. Con la clave correcta vuelve a sincronizar.

## 6. Android Auto (en tu auto)

Como el APK no viene de Play, Android Auto lo esconde hasta que lo permitas una vez:

1. En el teléfono: **Ajustes › Aplicaciones › Android Auto › Abrir** (o la app de Android Auto) › baja hasta **Versión** y tócala **10 veces** para activar los ajustes para desarrolladores.
2. Menú ⋮ › **Configuración para desarrolladores** › activa **Fuentes desconocidas**.
3. Conecta el teléfono al auto. En el selector de apps de música del auto aparece **Nimbeat**.

Prueba:

1. **Recientes**, **Playlists**, **Álbumes** y **Artistas**: se navega y se ven las portadas.
2. Toca una canción de un álbum: suena ese álbum desde esa canción. Siguiente y anterior desde el volante.
3. La lupa: busca un álbum o una canción y tócalo.
4. Por voz: "Ok Google, pon *nombre del álbum* en Nimbeat".

**Qué debe pasar:** suena por el motor igual que en el teléfono (por el Bluetooth o el USB del auto); la pantalla del auto muestra título, artista, portada y tiempo.

**Mándame:** si Nimbeat no aparece en el auto, o si alguna pestaña sale vacía o con error; y una foto de la pantalla si se ve raro.

## 7. Buscar recuerda la búsqueda

1. **Buscar** › escribe algo › abre un álbum o un artista del resultado.
2. Atrás.

**Qué debe pasar:** vuelves a Buscar con el mismo texto, el mismo filtro y la lista en la misma posición.

---

Si algo se cierra: **Ajustes › Diagnóstico › Copiar informe** y mándamelo (al final viene la causa).
