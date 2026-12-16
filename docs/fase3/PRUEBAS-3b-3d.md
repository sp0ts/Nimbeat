# Fase 3b a 3d: pruebas de la biblioteca, el reproductor e Inicio

**Nimbeat 0.1.0-dev18** termina la interfaz de la fase 3, según la maqueta aprobada (D-121, D-122, D-123):

- **Biblioteca y Buscar (3b):** orden y filtros, carpetas, páginas de álbum y artista, búsqueda agrupada, y las opciones por fuente: organizar por etiquetas o carpetas, y portada de la carpeta o incrustada.
- **Reproductor (3c):** el Reproductor E, con aleatorio y repetir, cola editable mientras suena y color según la portada.
- **Inicio y tableta (3d):** historial de escucha, Inicio con estantes y diseño en dos columnas para pantallas anchas.

Se instala encima de la dev17. La biblioteca se conserva: la base de datos se actualiza sola la primera vez que abres la app.

Lo que más me interesa: **pruebas 3, 4 y 5**. La cola editable toca el motor y el gapless, y "Organizar por carpetas" no se probó con tu Dropbox real.

## Prueba 1: Biblioteca

1. En **Álbumes**, toca el botón de orden (arriba a la izquierda) y prueba Artista, Título, Año y Agregados recientemente.
2. Prueba los filtros **Sin conexión** (solo lo que está en el teléfono o descargado) y **Hi-Res** (más de 16 bit / 48 kHz, y DSD).
3. Repite en **Artistas** (Nombre / Más canciones) y **Canciones** (Título, Artista, Álbum, Agregadas recientemente).
4. En **Carpetas**, entra a una carpeta y a sus subcarpetas, y reproduce desde ahí. Vuelve con la flecha y con el atrás de Android.
5. Arriba, cambia entre **Todo**, **Teléfono** y **Dropbox**: cada pestaña debe mostrar solo lo de esa fuente.
6. Abre un álbum: prueba **Reproducir**, **Aleatorio** y **A la cola**. Toca el nombre del artista: debe abrir su página, con *Aparece en* si sale en recopilatorios.
7. En cualquier canción, el menú **⋮** tiene Reproducir a continuación, Agregar a la cola, Ir al álbum e Ir al artista.

## Prueba 2: Buscar

1. Escribe el nombre de un artista, de un álbum y de una canción. Los resultados se agrupan en **Artistas**, **Álbumes** y canciones.
2. Escribe sin tildes (por ejemplo "cancion animal"): debe encontrar igual.
3. Toca un artista y un álbum de los resultados: deben abrir su página.

## Prueba 3: cola editable (la más importante)

Con el **Q11 en Exclusivo** y un álbum de varias canciones sonando:

1. Abre **Reproduciendo › Cola**. Arriba está "Sonando" y, si la siguiente ya está cargada en el motor, "En camino" (esa no se puede mover).
2. Sube, baja y quita canciones. Desde la biblioteca usa **⋮ › Reproducir a continuación** en otra canción: debe aparecer en **Agregadas por ti**, justo después de la que suena.
3. Deja que la canción actual termine: debe sonar la que quedó primera en la cola, **sin corte** si tienen el mismo formato.
4. Repite cambiando la siguiente **en los últimos 10 segundos** de una canción. Ahí puede que el motor ya haya empezado a leer la siguiente: en ese caso suena la que estaba y tu cambio vale desde la otra. Lo importante es que no se corte, no se trabe y no suene una canción equivocada dos veces.
5. Toca **Vaciar lo que sigue**: al terminar la actual, debe detenerse.
6. Toca una canción de la cola: debe saltar a ella.

## Prueba 4: aleatorio y repetir

1. Toca **Aleatorio** (a la izquierda de anterior). En la cola, lo que sigue se mezcla; la que suena no cambia. Apágalo: vuelve al orden original.
2. Toca **Repetir** varias veces: apagado → toda la cola → una canción (el ícono muestra un "1").
3. Con **una canción**, al terminar debe volver a empezar la misma. Con **toda la cola**, al terminar la última debe seguir la primera. Prueba los dos con el Q11 en Exclusivo y escucha si hay cortes.

## Prueba 5: organizar por carpetas (Dropbox)

1. En **Ajustes › 01 Fuentes y cuentas**, toca **Opciones** en tu Dropbox.
2. Mira el ejemplo con un archivo real: muestra de dónde sale artista, álbum y título en cada modo.
3. Cambia **Organizar por** a **Carpetas**. Debe aparecer el aviso "Reorganizando la biblioteca…" y terminar en segundos, **sin volver a escanear Dropbox**.
4. Revisa en la biblioteca un par de álbumes donde las etiquetas y las carpetas no coincidan. Vuelve a **Etiquetas**: todo debe quedar como antes.
5. Cambia **Portada** a **Incrustada** y luego de vuelta a **Imagen de la carpeta**. Esto sí lee algo de Dropbox (una lectura por álbum), y la fuente muestra el progreso como "Portadas".
6. En **Ajustes › 02 Biblioteca**, prueba **Canciones repetidas** en "Mostrar todas": si tienes la misma canción en el teléfono y en Dropbox, ahora aparece dos veces. Vuelve a "Unir copias".

Si tienes tiempo: elimina la fuente de Dropbox, conéctala de nuevo **ya en modo Carpetas**, y mándame cuánto tarda hasta que se ven los álbumes. En ese modo la biblioteca debe armarse con el listado, antes de leer las etiquetas.

## Prueba 6: Reproductor

1. Revisa que se vea: portada centrada, título, artista · álbum (año), el origen (fuente y carpeta) y los datos FLAC · bits/kHz · kbps · tamaño.
2. Toca el **chip de calidad** arriba a la derecha: abre la **ruta de señal**. Vuelve con atrás.
3. Toca el artista y el álbum: deben abrir su página.
4. Los botones **Portada · Letras · Cola · Ecualizador** cambian el panel sin mover los controles. Letras y Ecualizador dicen en qué fase llegan.
5. En **Ajustes › Apariencia**, enciende **Color según la portada**. Con un álbum de portada muy colorida, el botón de play y lo seleccionado toman su color. Prueba con una portada en blanco y negro: debe quedar el color de la paleta. Avísame si algún texto no se lee bien.

## Prueba 7: Inicio e historial

1. Escucha al menos 30 segundos de canciones de dos o tres álbumes distintos.
2. En **Inicio** deben aparecer en **Seguir escuchando**, el último primero. **Agregados recientemente** muestra lo último que entró a la biblioteca y **Para redescubrir**, álbumes al azar que no sonaron hace poco.
3. El botón de play de cada portada reproduce el álbum entero.
4. En **Ajustes › 02 Biblioteca › Historial de escucha**, toca borrar: *Seguir escuchando* debe desaparecer.

## Prueba 8: ajustes que ya funcionan

1. **Ajustes › 02 Biblioteca › Al abrir la app:** con "La última usada", elige Dropbox en Biblioteca, cierra la app del todo y ábrela: debe abrir en Dropbox.
2. **Ajustes › Apariencia › Selector de bibliotecas:** prueba "Menú desplegable" y vuelve a "Botones".

## Prueba 9 (opcional): tableta u horizontal

Si tienes una tableta, o en el S24 con la pantalla dividida a lo ancho: con 600 dp o más, el menú pasa a la izquierda y el reproductor se muestra en dos columnas (portada a la izquierda, datos y controles a la derecha).

## Qué mandarme

- Capturas de lo que se vea mal: textos cortados, cosas encimadas o colores que no se lean bien.
- Si alguna prueba falla, el informe de Ajustes › Diagnóstico › Copiar informe.
- Lo que cambiarías del diseño ahora que está completo.
