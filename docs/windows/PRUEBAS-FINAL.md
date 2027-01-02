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

Con canciones de este PC: las de tu biblioteca, o con **Archivo › Abrir** o soltándolas en la ventana.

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
| En la cola, con el teclado: Alt + ↑ y Alt + ↓, Supr, Inicio y Fin | Mueven la canción marcada, la quitan y van al principio y al final. Deshacer la repone |
| En la cola, arrastrar una canción desde sus seis puntos hasta más arriba o más abajo de lo que se ve | La lista se desplaza sola y la canción queda donde se suelta |
| Suspender el PC con música y despertarlo | Sigue en el mismo punto, o queda en pausa ahí con un aviso |

## Sonido y salidas (P4)

| Prueba | Qué se espera |
|---|---|
| Ajustes › Sonido y salidas › la rueda del Q11 | «Lo que acepta en exclusivo» muestra las frecuencias, los bits y los DSD del Q11. «Dónde se ajusta el volumen» dice si el Q11 baja el volumen él mismo o lo hace Nimbeat |
| En esa página, con música: cambiar Exclusivo y Compartido, las tres formas de volumen y DoP o PCM | Cada cambio se oye en el mismo punto, sin chasquidos ni golpes de volumen, y el aviso de arriba dice cómo quedó |
| «Solo el DAC» | Si el Q11 no tiene volumen propio, la barra queda fija y pregunta antes de sonar al máximo |
| Encender el ecualizador con música y arrastrar los puntos de la curva | Se oye al instante, sin chasquidos. Apagado o en Plano, la ruta vuelve a «Bit-perfect solicitado» |
| Mover los puntos con las flechas, y escribir la frecuencia, la ganancia y el Q en el paramétrico | Igual que con el mouse |
| Buscar tus audífonos en AutoEQ y elegirlos | Baja la corrección, la aplica y queda como preset |
| Exportar el ecualizador, cambiarlo y volver a importar ese archivo | Queda la misma curva |
| Con el ecualizador, el crossfeed y el modo compartido puestos, «Hacerlo bit-perfect» y después Deshacer | La ruta queda sin cambios, y Deshacer repone todo. El volumen no sube solo |
| Cambiar a otra salida con su propio ecualizador y volver | Cada una suena con lo suyo |
| Olvidar un DAC desenchufado, y Deshacer | Vuelve con su nombre y sus ajustes |
| ReplayGain en Canción, Álbum y Automático con discos que lo traigan | El volumen se empareja y la ruta dice cuántos dB |
| Quitar las animaciones o la transparencia en Windows | Nimbeat las sigue, y Ajustes › Apariencia lo dice |

## Biblioteca de este PC (P5)

| Prueba | Qué se espera |
|---|---|
| Archivo › Agregar una fuente | Se abre con tu carpeta Música ya elegida y dice cuántas canciones tiene. Al usarla, la música va apareciendo mientras se lee, y la barra de abajo dice en qué va |
| Comparar el total de canciones, los álbumes y las portadas con lo que tienes | Los álbumes no salen partidos ni mezclados, y las recopilaciones quedan en «Varios artistas» |
| Con la app abierta, copiar un álbum a esa carpeta; después borrarlo | Aparece y se va solo, a los pocos segundos |
| Cambiar el nombre de la carpeta de un álbum que tenga Me gusta y que ya hayas escuchado | Sigue con su Me gusta y su historial |
| Música en un disco USB: desconectarlo con «Quitar hardware» y volver a enchufarlo | Windows deja expulsarlo. Sus canciones no se van de la biblioteca; Fuentes dice «La carpeta no está», y al volver se pone al día sola |
| Una carpeta de OneDrive con archivos «solo en línea» | Aparecen con el nombre de su archivo y OneDrive **no** los baja. Al abrir uno, se baja y suena |
| Soltar una carpeta en la ventana | Las tres opciones: reproducir, a la cola o agregarla a la biblioteca |
| Un archivo suelto que no está en la biblioteca, en Reproduciendo | «Agregar su carpeta» la suma |
| En la página de la fuente: organizar por carpetas, cambiar la portada, quitarla y Deshacer | Cambia al momento, sin volver a leer, y Deshacer la repone entera |
