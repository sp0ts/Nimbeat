# Pruebas finales de Nimbeat para Windows

Lo que solo puede probar el usuario, en su PC y con sus cuentas. Cada paso agrega lo suyo; la guía definitiva se ordena en el último (P14).

## Si algo falla

Guarda el informe y mándalo: es un ZIP sin claves, cuentas ni nombres de canciones.

- Con la app abierta: **Ayuda › Diagnóstico › Guardar**. Queda en Documentos.
- Si no abre: menú Inicio › **Nimbeat: guardar informe de diagnóstico**. Queda en el Escritorio.
- Si se cierra apenas abre: menú Inicio › **Nimbeat: arranque seguro**.
- Cuando un aviso trae un código, como `RED-3F9A`, anótalo.

## Base (P1)

| Prueba | Qué se espera |
|---|---|
| Cambiar el idioma y el tema en el menú Ver | Cambian al momento y siguen igual al volver a abrir |
| Cerrar Nimbeat desde el Administrador de tareas y abrirlo otra vez | Un aviso dice que se cerró solo y ofrece ver el diagnóstico |
| Apagar el PC con Nimbeat abierto | Al día siguiente **no** aparece ese aviso |
| Los dos accesos del menú Inicio | El primero dice dónde guardó el informe; el segundo abre sin sonido |

## Marco y listas (P2)

| Prueba | Qué se espera |
|---|---|
| Mover y cambiar el tamaño de la ventana, cerrarla y abrirla; también maximizada | Vuelve al mismo lugar y tamaño. Arrastrarla desde la barra de título funciona, y los botones de esa barra reciben los clics |
| Arrastrar el borde de un encabezado en Canciones | El puntero cambia, y lo que gana una columna lo pierde la de al lado. Se recuerda |
| Arrastrar canciones elegidas hasta una playlist del menú lateral | Su nombre sigue al puntero, la playlist se marca y el aviso ofrece Deshacer |
| En una playlist propia, mover una canción desde sus seis puntos | Las demás se corren mientras se arrastra |
| Desplazar Canciones con la rueda en una biblioteca grande | Fluido, sin filas en blanco |
| Menús y paneles sobre portadas | Lo de atrás se ve desenfocado y el texto se lee bien |
| Windows en 125 % o 150 %, y «Tamaño del texto» más grande | Nada se corta ni se encima |
| Encender el Narrador (Ctrl + Windows + Entrar) y recorrer el menú, una lista de canciones y el reproductor con Tab y las flechas | Dice el nombre de cada botón, la canción y su estado (elegida, encendido) |

## Reproductor (P3)

Con canciones de este PC: por ahora se abren con **Archivo › Abrir** o soltándolas en la ventana.

| Prueba | Qué se espera |
|---|---|
| Poner un disco por el Q11, recién enchufado | Suena en exclusivo, sin ruido al empezar. La barra de volumen parte donde estaba el volumen de Windows para ese DAC |
| Mover el volumen en Nimbeat y cerrar la app | El volumen de Windows del Q11 vuelve a como estaba antes |
| Con el Q11 sonando, usar las teclas de volumen del teclado | Si el DAC tiene volumen propio, la barra de Nimbeat las sigue |
| Un disco sin pausas entre canciones | No se oye el corte. Con canciones de distinta frecuencia, hay una pausa corta |
| Desenchufar el Q11 con música | Queda en pausa en ese punto y **no** sigue por los altavoces. Al enchufarlo y tocar Reproducir, sigue ahí |
| Desenchufarlo y volver a enchufarlo varias veces, también mientras se cambia de canción | La app no se cierra ni se traba |
| Un DSD por el Q11 con el volumen al 100 % | El Q11 muestra que recibe DSD, y la ruta dice «DSD empaquetado como DoP» |
| El mismo DSD con el volumen más abajo | Si el DAC no deja bajarlo, Nimbeat pregunta antes de sonar: «Usar volumen por software» o «Sonar al máximo» |
| Con otra app usando el Q11 en exclusivo, reproducir en Nimbeat | Suena en compartido y dice por qué |
| Cambiar la salida en Windows con «Automático» elegido en Nimbeat | La música pasa a la nueva, en el mismo punto y con el volumen de esa salida |
| Bajar el volumen a 0 con el DAC en silencio y audífonos sensibles | Silencio total, sin soplido |
| Reproducir, cerrar Nimbeat y abrirlo | La cola vuelve en pausa, en la misma canción y el mismo segundo |
| Agregar canciones a la cola, ordenarlas arrastrando, quitar y vaciar; Deshacer cada vez | Todo cambia al momento, aunque esté abriendo una canción |
| Suspender el PC con música y despertarlo | Sigue en el mismo punto, o queda en pausa ahí con un aviso |
