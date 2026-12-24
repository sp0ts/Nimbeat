# Paso 13: propuesta para las pantallas sin prototipo

Es solo la propuesta: no se cambió código. Cada pantalla tiene su lámina en `laminas/`, con el «antes», claro, oscuro y sus estados. `laminas/00-resumen.jpg` las muestra todas juntas. Las maquetas editables están en `maquetas/index.html`.

**Regla usada para decidir hoja o página.** Hoja: elegir, confirmar o llenar algo corto y volver a donde se estaba, como «Import a playlist» o «Add a source». Página: listas largas, texto largo o varias secciones, como el ecualizador.

Los textos son los que la app ya tiene, salvo los pocos que se indican. Los nombres, direcciones, códigos y números son de ejemplo.

## Pantalla por pantalla

| Lámina | Pantalla | Forma | Qué cambia |
|---|---|---|---|
| 1 | Iniciar sesión en Tidal | Hoja; la web, página | Primero se elige web o código, y se dice la calidad de cada uno. La página de Tidal usa toda la pantalla |
| 2 | Conectar servidor (Navidrome/Subsonic, Jellyfin) | **A: hoja** / B: página | Campos y botones del prototipo; el resultado sale en un aviso |
| 3 | Conectar servidor (Plex) | La misma hoja | El código, en grande; los servidores, en tarjetas |
| 4 | Agregar carpeta de red | Hoja | Campos y botón del prototipo; al probar bien, la hoja pasa a elegir la carpeta |
| 5 | Elegir la carpeta (red y Dropbox) | Hoja alta | Una sola hoja para las dos; «Use this folder» siempre a la vista |
| 6 | Descargar álbum o playlist | Hoja | Tres calidades con su tamaño; la casilla pasa a interruptor |
| 7 | Calidad de la cola y regla de una playlist | Hojas | Mismos modos, con «Apply» |
| 8 | Elegir otra copia en la cola | Hoja | La hoja de copias de los pasos 3 y 11 |
| 9 | Buscar en AutoEQ | Página | Resultados en un grupo; vuelve la explicación que hoy no se ve |
| 10 | Prueba de salida directa | Página | Menos tarjetas; cada método en una fila con su botón |
| 11 | Diagnóstico y licencias | Páginas | Ya se rehicieron en el paso 8. El registro abre dentro de su tarjeta; Licencias queda igual |
| 12 | Editar playlist | **A: página** / B: hoja | Campos y botones del prototipo |
| 13 | Agregar canciones | Página | Las canciones llevan su portada |
| 14 | Actualizar desde el enlace | Página | Título «Update from the link» (hoy «Refresh»); marca redonda |
| 15 | Vincular una canción | Hoja | Se ve la canción que falta; los resultados llevan portada |
| 16 | Una carpeta en Folders | Página | Carpetas en un grupo; canciones con la fila de Library |
| 17 | Buscar otra letra | Página | Tarjetas del prototipo; «Synced» y «No timing» en el idioma de la app |
| 18 | Editar y sincronizar una letra | Páginas | Botones, campo y tarjetas del prototipo |

Las láminas 17 y 18 no estaban en la lista. Los pasos 4 y 8 rehicieron el panel de letras y sus ajustes, pero no estas tres páginas.

## Qué se conserva en cada una

1. **Tidal.** La página web dentro de la app, el código de respaldo con «Open link» y «Copy code», «Not loading?», el aviso de VPN o bloqueador, pedir otro código y volver a la web. Si la app no trae las claves de Tidal, sigue el aviso de hoy. «Switch to Hi-Res» iría directo a la web, porque el código solo da calidad CD.
2. **Servidor.** Los tres tipos, dirección, usuario, clave, «Test» sin guardar, «Connect», el aviso de http fuera de la casa y todos los errores. Al volver a conectar, la dirección y el usuario vienen escritos y no se elige el tipo.
3. **Plex.** Entrar en su página, esperar hasta 10 minutos, «Open again», «Cancel», elegir el servidor y los avisos de «no responde», «sin servidores» y «tiempo agotado».
4. **Carpeta de red.** Los cuatro tipos con su explicación y ejemplo, entrar como invitado o anónimo, dominio de Windows, aviso de http y volver a conectar.
5. **Elegir la carpeta.** Subir, entrar, cuántas canciones hay, la cuenta de Dropbox, la huella de SFTP, «Cancel» en Dropbox (cancela la conexión) y los estados.
6. **Descargar.** El tamaño aproximado, cuántas faltan y cuántas ya están, pasar las descargadas a la calidad elegida y recordar la de la playlist.
7. **Reglas de copia.** Los seis modos de la cola y los cuatro de una playlist, el orden propio con flechas y «Also apply to what's playing».
8. **Elegir copia.** La que suena, las que no pueden sonar (atenuadas) y la nota de que es solo esta vez. Se corrige el final de esa nota: fijar una copia ahora está en el ⋮ de la canción.
9. **AutoEQ.** Buscar al escribir, quién midió, cargar la corrección y volver al ecualizador, y sus errores.
10. **Salida directa.** Los datos del teléfono (todos), el aviso de la prueba que no terminó, abrir los ajustes Hi-Fi, las cinco frecuencias, los cuatro métodos, «Stop», el detalle en vivo, adb y los resultados.
11. **Diagnóstico.** Informe (copiar o compartir), en vivo, registro y registro de Tidal, con los últimos 40 eventos.
12. **Editar playlist.** Imagen, «Use the covers», nombre, descripción, agregar, quitar con «Undo» y ordenar. Atrás y «Done» guardan.
13. **Agregar canciones.** Canciones, álbumes y me gusta, buscar, elegir varias y las que ya están.
14. **Actualizar.** Nuevas y quitadas, «All / Choose / None», el aviso de lectura parcial, «Retry» y lo agregado a mano, que no se toca.
15. **Vincular.** Empieza con el título y el artista; si no hay nada, prueba solo con el título. Tocar un resultado lo vincula.
16. **Carpeta.** Entrar, Play, Shuffle, a la cola, el ⋮ y mantener presionada para la información.
17. **Buscar letra.** Artista, álbum, duración, «same duration» y las dos primeras líneas.
18. **Editar y sincronizar.** Pegar, importar .lrc, borrar todo, contar líneas, guardar y sincronizar; marcar, deshacer, volver al inicio, el aviso de que suena otra canción y guardar.

## Las dos pantallas con dos opciones

**Servidor (lámina 2). Recomiendo A, la hoja.** El prototipo la dibuja así, funciona igual desde Sources y desde el asistente, y al terminar se vuelve al mismo lugar. En contra: tocar afuera la cierra. Por eso debe recordar lo escrito, menos la clave, si se vuelve a abrir. B deja más espacio, pero repite el salto de página de hoy. Lo que elijas vale también para la carpeta de red.

**Editar playlist (lámina 12). Recomiendo A, la página.** Conserva quitar muchas canciones seguidas con un toque cada una. B es más corta, porque desde el paso 11 ya se ordena en la propia playlist; pero quitar serían dos toques por canción y «Add songs» pasaría al ⋮.

## Piezas nuevas

El prototipo no tiene estas; las demás son suyas.

- **Botón fijo abajo en una hoja larga** (lámina 5). Es la única que hay que construir desde cero.
- **Marca redonda para elegir varias** (13 y 14). Ya existe en «Add songs».
- **Bloque de texto técnico** (10 y 11). Ya existe; solo cambia el borde.
- **Código en grande** (1 y 3), **campo de varias líneas** (12 y 18) y **«Mark line» de 64 de alto** (18). Son variantes de la tarjeta, el campo y el botón.

## Para tener en cuenta al programar

- El teclado: de estas páginas, ninguna le deja espacio hoy, así que puede tapar «Save», «Connect» o «Add». Se vio en el código; hay que confirmarlo en el teléfono.
- «Test» y «Connect» van lado a lado; el prototipo los apila. Así caben con el teclado abierto.
- Los estados de carga que hoy dicen «No results» o «Empty folder» por un instante pasan a filas grises.

## Decisiones

| # | Qué decidir | Recomendación |
|---|---|---|
| 1 | Servidor y carpeta de red: hoja (A) o página (B) | A |
| 2 | Tidal: elegir web o código primero (un toque más) | Sí, como el prototipo |
| 3 | Página web de Tidal sin menú ni minirreproductor | Sí: la página gana el alto que hoy ocupan |
| 4 | Editar playlist: página (A) u hoja (B) | A |
| 5 | Canciones de una carpeta: con portada, formato y fuentes, pero sin el álbum ni la duración en la fila | Sí, como en Library; el álbum queda en «Go to album» y la duración, en la información |
| 6 | Incluir las tres páginas de letras (17 y 18) | Sí |
| 7 | Traducir la prueba de salida directa, hoy fija en español | Sí |
| 8 | Hacerlo en un paso o en tres partes | Tres partes |

## Orden sugerido

1. **13a, conectar fuentes (láminas 1 a 5).** Es lo más delicado y necesita tus cuentas y equipos para probarlo. Trae el botón fijo de la hoja y se ve también en el asistente.
2. **13b, copias, descargas y playlists (6 a 8 y 12 a 16).** Son hojas y listas con piezas que ya existen.
3. **13c, AutoEQ, salida directa, diagnóstico y letras (9 a 11, 17 y 18).** Es lo de menor riesgo. La salida directa solo se puede probar en el G7 o el V50.

Tres APK son más fáciles de probar que uno con 18 láminas, y un problema al conectar una fuente no frenaría lo demás.

## Sin captura del «antes»

Plex, el código de Tidal, elegir la carpeta (red y Dropbox) y vincular una canción. En las demás, algunas capturas de hoy están en español y oscuro, porque salen de las pruebas de la app.
