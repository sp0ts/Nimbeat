# Pruebas de la fase 6 · dev27 y dev28 (playlists por enlace, D-131)

Instala `nimbeat-0.1.0-dev28.apk` (o la dev27) encima de la dev26. La biblioteca y las playlists se conservan: la base de datos se actualiza sola. Lo de Spotify y Tidal con app propia y el CSV ya no están; las sesiones guardadas de esos servicios se borran solas.

## 1. Importar por enlace

1. En Spotify, Apple Music o Tidal abre una playlist **pública** y copia su enlace (Compartir › Copiar enlace).
2. En Nimbeat: Biblioteca › Playlists › **Importar enlace** › **Pegar** › **Importar**.

**Qué debe pasar:** debajo del campo aparece el servicio reconocido ("Spotify · playlist"). Al importar se ve el avance y al final "N de M encontradas", con **Abrir**.

- Spotify: desde la dev28 trae la playlist completa, con el álbum de cada canción. Prueba una de más de 100. Si dice "Spotify no entregó el resto", avísame.
- Apple Music: debe traer la playlist completa.
- Tidal: dime cuántas trae y cuántas tiene la playlist en Tidal.

**Mándame:** por servicio, cuántas trajo de cuántas tiene, y cuántas encontró en tu biblioteca. Si falla, el mensaje exacto.

## 2. Compartir desde la app del servicio

En Spotify, Apple Music o Tidal abre una playlist › **Compartir** › elige **Nimbeat** (puede estar en "Más").

**Qué debe pasar:** Nimbeat se abre en Importar con el enlace y la importa sola. Si ya la habías importado, ofrece **Actualizar** en vez de duplicarla.

## 3. La página de una playlist

1. Abre una playlist importada.
2. Revisa la tarjeta "N de M en tu biblioteca": barra por calidad (Hi-Res, DSD, CD, con pérdida) y las que faltan rayadas. **Ver las que faltan** filtra la lista.
3. En cada canción: la imagen (portada del álbum; si no hay, la foto del artista en círculo; si no, la nota), el sello de calidad y las **copias** (Teléfono / Dropbox, con formato y calidad). La que suena va marcada con ▶ y borde de color; ↓ si está descargada.
4. **Cambiar** (en "Suena la copia…") alterna entre la del teléfono y la de mejor calidad: la marca ▶ debe moverse en las canciones que están en las dos fuentes.
5. Las que faltan tienen **Buscar**: elige la canción correcta de tu biblioteca.

## 4. Editar

1. En la playlist toca el lápiz.
2. Cambia nombre y descripción, y **Cambiar imagen** (elige una foto). **Usar las portadas** vuelve al mosaico.
3. Arrastra una canción por **≡** para cambiarla de lugar.
4. Quita una con **⊖** y toca **Deshacer** en el aviso de abajo: debe volver a su lugar.
5. **Agregar canciones:** busca, marca varias (también un álbum entero o desde Me gusta) y toca **Agregar N canciones**. Las que ya están aparecen atenuadas.

Lo que más me sirve: que arrastrar se sienta fluido en el S24 y que el orden quede guardado al volver.

## 5. Actualizar desde el enlace

1. En el servicio, agrega una canción a una playlist que ya importaste y quita otra.
2. En Nimbeat, en esa playlist toca el chip **Desde … · hoy** (con la flecha circular).

**Qué debe pasar:** aparece "+1 Canción nueva" y "−1 Se quitaron en …". Prueba **Todas**, **Elegir** (marcas cuáles quitar; las marcadas se ven tachadas) y **Ninguna**, y toca **Aplicar**. Las canciones que agregaste a mano en Nimbeat nunca aparecen como quitadas.

## 6. Archivos M3U o PLS

Importar enlace › al final, **M3U o PLS** (del teléfono) o **en tu Dropbox**: deben seguir funcionando como en la dev26.
