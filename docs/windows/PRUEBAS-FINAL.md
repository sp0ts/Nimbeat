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
