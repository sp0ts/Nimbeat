# Fase 2a: pruebas de la biblioteca

**Nimbeat 0.1.0-dev12** agrega la **biblioteca**:

- arma álbumes, artistas y canciones a partir de las etiquetas de una carpeta del teléfono;
- lee las etiquetas con un lector propio, también las de los DSF y DFF, que hasta ahora salían con el nombre del archivo;
- incluye búsqueda y portadas, y reproduce desde la biblioteca con el mismo motor de siempre.

La pantalla es **provisional**, igual que la del reproductor. La interfaz de verdad es la fase 3. Ahora hay dos pestañas arriba: **Biblioteca** y **Reproductor** (la pantalla de pruebas de siempre).

Se instala encima de la versión anterior.

## Antes de empezar

1. Instala `nimbeat-0.1.0-dev12.apk`.
2. Elige una carpeta con música. Para la primera prueba conviene una mediana (unos cientos de canciones). Después puedes probar con la colección completa.
3. Mejor si la carpeta trae un poco de todo:
   - álbumes con portada en la carpeta (`cover.jpg` o `folder.jpg`) y otros con la portada solo incrustada;
   - un recopilatorio de varios artistas;
   - alguna canción con `feat.`;
   - algún DSF o DFF;
   - algún archivo sin etiquetas, ordenado en `Artista/Álbum/01 - Título.flac`.

## Prueba 1: escaneo

1. En **Biblioteca**, toca **Agregar carpeta** y elige la carpeta.
2. Debe verse primero "Buscando archivos…" con un contador. Después, "Leyendo etiquetas: X de Y", con una barra y el nombre de la carpeta que va leyendo.
3. Los álbumes deben ir apareciendo mientras escanea, no solo al final.
4. Al terminar, anota:
   - el número de canciones (arriba, bajo "Biblioteca");
   - cuánto tardó, aproximado;
   - si alguna canción no aparece.
5. Toca **Actualizar**. Debe terminar rápido y decir "(sin cambios)", porque no vuelve a leer lo que no cambió.

## Prueba 2: cancelar y retomar

1. Agrega otra carpeta grande (o quita la primera con **Quitar** → **¿Seguro? Quitar** y vuelve a agregarla).
2. A mitad de la lectura, toca **Cancelar**. Lo leído hasta ahí debe quedar en la biblioteca.
3. Toca **Actualizar**. Debe seguir con lo que faltaba, sin volver a leer lo anterior: el total de "Y" debe ser menor que la primera vez.

## Prueba 3: álbumes, artistas y portadas

1. En **Álbumes**, revisa:
   - que cada álbum aparezca una sola vez, con su artista y su año;
   - que las portadas salgan;
   - que un álbum de varios discos aparezca como un solo álbum, con "Disco 1", "Disco 2" en su lista.
2. El recopilatorio debe salir como un solo álbum de "Varios artistas" (o del artista del álbum que diga la etiqueta), no partido en un álbum por canción.
3. En **Artistas**:
   - **Del álbum**: un artista por álbum, sin los invitados.
   - **Todos**: aparecen también los invitados (`feat.`) y los artistas de los recopilatorios.
   - Entra a un artista que salga en un recopilatorio o como invitado: su álbum aparece en **Álbumes** y el recopilatorio en **Aparece en**.
4. El DSF/DFF debe salir con su título, artista y álbum, y con portada si la tiene.
5. El archivo sin etiquetas debe salir con artista, álbum y título tomados de la ruta.

## Prueba 4: búsqueda

Escribe en el buscador:

- parte de un título sin tildes (por ejemplo, "cancion" para "Canción");
- un artista;
- dos palabras de distintos campos (por ejemplo, artista y álbum).

Los resultados deben salir mientras escribes.

## Prueba 5: reproducir desde la biblioteca

1. Abre un álbum y toca **Reproducir**. Debe sonar desde la primera canción, con la cola del álbum completo.
2. Toca una canción del medio de otro álbum. Debe sonar esa canción y seguir con las siguientes del álbum.
3. Abajo aparece el **minirreproductor** con título y artista, pausa y siguiente. Si lo tocas, pasa a la pestaña **Reproductor**: la ruta de señal, la salida y todo lo de la fase 1 funciona igual.
4. En la notificación, el título, el artista y la portada salen de la biblioteca, también para los DSF/DFF.
5. Repite en **Exclusivo** con el Q11 y escucha un álbum gapless completo.

## Qué mandarme

- Si algo falla: qué prueba, qué esperabas y qué pasó, con una captura si puedes.
- Álbumes partidos, mezclados o con artista raro: el nombre del álbum y cómo está etiquetado (puedes verlo en otro reproductor o en un editor de etiquetas).
- El número de canciones y el tiempo de la primera lectura de la colección completa, si la pruebas.
