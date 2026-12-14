# Pruebas dev25: imagen de los artistas (D-129)

Instala la dev25 encima de la dev24. La biblioteca y los ajustes se conservan, sin volver a escanear.

El orden de la imagen de cada artista es:

1. Lo que elijas a mano en su página: un álbum suyo o una foto. Vale lo último que elijas.
2. Internet, solo si lo activas.
3. Si no hay nada de lo anterior: el mosaico de 4 álbumes (por defecto), el de 2 o el último álbum.

## Prueba 1: sin internet

1. Abre **Biblioteca › Artistas**. Cada artista con portadas muestra un círculo con sus cuatro álbumes más nuevos en cuadrícula. Con menos álbumes se ven 2 en mitades o 1 entero; sin portadas, la inicial.
2. Ve a **Ajustes › 02 Biblioteca › Imagen de los artistas** y prueba **Último álbum** y **Mosaico de 2**. La lista de artistas cambia al instante.
3. Revisa que en **Buscar** los artistas también tengan su imagen.

## Prueba 2: cambiar la imagen a mano

1. Abre un artista. Arriba está su imagen grande y debajo **Cambiar imagen**.
2. **Un álbum suyo…**: elige una portada. La imagen cambia aquí y en la lista de artistas.
3. **Una foto del teléfono…**: elige una foto de la galería. Reemplaza al álbum elegido.
4. **Volver a lo automático**: vuelve al mosaico (o a la foto de internet, si está activo).
5. Cierra y abre la app: lo elegido se mantiene.

## Prueba 3: buscar en internet

1. En **Ajustes › 02 Biblioteca**, activa **Buscar en internet**.
2. Debajo aparece el avance: "Buscando: X de Y · Z con foto". MusicBrainz acepta una consulta por segundo, así que cada artista tarda unos segundos: con unos 400 artistas, entre 20 y 30 minutos. Solo avanza con la app abierta; si la cierras, sigue donde quedó la próxima vez.
3. Al terminar dice "Listo: N fotos nuevas de M artistas revisados". Los artistas con foto la muestran en vez del mosaico; los que no se encontraron siguen con el mosaico.
4. Revisa algunos artistas con nombres comunes o repetidos (por ejemplo, uno que comparta nombre con otro artista). La foto solo se acepta si ese artista tiene una canción igual a una tuya, así que no debería aparecer la foto de otra persona. Si ves una equivocada, mándame el nombre.
5. Lo elegido a mano en la prueba 2 sigue pasando delante de la foto de internet.
6. Apaga **Buscar en internet**: vuelven los mosaicos. Al encenderlo de nuevo, las fotos ya encontradas aparecen enseguida, sin volver a buscar.

## Prueba 4 (opcional): clave de fanart.tv

fanart.tv suele tener mejores fotos que Wikidata.

1. Crea una cuenta gratis en fanart.tv y copia tu clave personal (Profile › API key).
2. Pégala en **Clave de fanart.tv** y toca **Guardar**. Queda cifrada en el teléfono.
3. Toca **Buscar todo de nuevo**. Debería encontrar más fotos que en la prueba 3.

Lo que más me sirve:
- cuántos artistas tienes y cuántos encontró con foto;
- cuánto tardó la búsqueda;
- cualquier foto equivocada, con el nombre del artista.

Si algo falla, copia el informe de **Ajustes › Diagnóstico** y mándamelo.
