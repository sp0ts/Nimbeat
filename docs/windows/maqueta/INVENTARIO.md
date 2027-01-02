# Inventario I-01 a I-85 en la maqueta de Windows

La lista es la de [`inventario-F13.md`](../../rediseno/fidelidad/inventario-F13.md).

**Advertencia:** el repositorio no tiene una descripción individual de cada función. Muchas están escritas como rango («I-16 a I-20») con un solo destino. Aquí cada ID tiene su fila; cuando la descripción existe solo para el rango, se dice **«solo el rango»** y se listan todas las funciones de ese grupo según el [mapa del código](../../mapa/README.md), sin asignar una a cada número.

`#nombre` es la pantalla de la maqueta: `index.html#nombre`.

## Navegación e Inicio

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-01 | Cuatro destinos; Reproduciendo es una capa y Ajustes va en Tú | Cambia en Windows (D-287): todo está en el menú lateral, sin «Tú» ni una pantalla Buscar. `#inicio`, Historial y Descargas; Mi música y Streaming (D-352), playlists, fuentes y Ajustes, abajo. Reproduciendo, `#reproduciendo`, ocupa la ventana y deja a la vista el reproductor |
| I-02 | Minirreproductor con chip de salida | El reproductor de abajo, en todas las pantallas; `#sonido-mini` |
| I-03 | Atrás con historial entre pestañas | Todas: botón Volver, `Alt + ←`, botón lateral del mouse. Vuelve también a Reproduciendo, en el panel donde estaba (D-134), y se salta lo que ya se borró |
| I-04 | Cada pestaña recuerda su estado | No hay pestañas. Volver y Adelante regresan a cada lugar con su desplazamiento; la vista, el orden, las columnas y los filtros de cada lista se conservan |
| I-05 | Reproduciendo en dos columnas | `#reproduciendo`: portada, y a la derecha Resumen, Cola, Letra o Ruta. Sin salir de la página, el panel Sonando: `#cola-lateral`, `#panel-letra`, `#panel-ruta`, `#panel-cerrado` |
| I-06 | Saludo y línea de estado de las fuentes | `#inicio` |
| I-07 | Retomar, solo si no hay cola | `#inicio-sin-cola` |
| I-08 | Tu biblioteca, con la nube de fuentes | `#inicio`: dice cuánto hay en Mi música y cuánto en Streaming (D-349) |
| I-09 | Estantes, y «Ver todo» a su vista | `#inicio`, `#agregados`, `#redescubrir`, `#historial`. «Agregados recientemente» y los álbumes nuevos cuentan solo lo de Mi música. Las dos primeras, en cuadrícula o en lista; el historial trae al lado lo más escuchado del mes, sigue de 100 en 100 hasta «Antes», `#historial-antes`, y muestra las canciones que ya no están en la biblioteca (D-174) |
| I-10 | Inicio sin música | `#inicio`, estado Vacío: las formas de agregar música, a la vista |

## Biblioteca

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-11 | Filtros por fuente | Una fuente del menú lateral, o «Todas las fuentes» sobre cada lista, que son las propias: `#albumes`. Tocar Tidal lleva a su página, `#streaming` (D-352) |
| I-12 | Cuenta de canciones y fuentes | `#albumes`, `#streaming` |
| I-13 | Pestañas, con Catálogo si se elige Tidal | Cada una es una opción del menú lateral. **Mi música:** `#albumes`, `#artistas`, `#canciones` y `#carpetas`. **Streaming:** «Tidal», con sus cuatro pestañas (`#streaming`, `#streaming-artistas`, `#streaming-canciones`, `#streaming-playlists`), y «Catálogo», `#catalogo`, si hay una cuenta. Aparte, `#playlists`. Estados de Streaming: `#streaming-vacio`, `#streaming-cargando`, `#streaming-cargando-playlists`, `#streaming-cargando-etapas`, `#streaming-pausa`, `#streaming-sin-cuenta`. Con Tidal como única fuente, `#solo-streaming`; sin claves de Tidal no aparece Streaming y el título es «Biblioteca», `#sin-streaming` |
| I-14, I-15 | Filtros y orden, con lo activo a la vista | `#filtrar`, `#ordenar`, `#filtro-activo`, `#nada-coincide`; en las listas se ordena por columna o con `#ordenar-canciones`, que incluye Llegada. Las columnas se eligen y se ajustan, y el menú dice cuáles no caben: `#columnas` |
| I-16, I-17, I-18, I-19, I-20 | Solo el rango: «Library, sin cambio de función; desplazamiento rápido nuevo» | Álbumes en cuadrícula `#albumes` o en lista `#albumes-lista`; artistas con su discografía al lado `#artistas` o en cuadrícula `#artistas-cuadricula`; canciones `#canciones`, con filas compactas o cómodas `#canciones-comoda`; carpetas `#carpetas` y `#carpeta`. Salto por letra: con el foco en la lista, se escribe la letra. Avance de lectura y sin conexión, en los estados Cargando y Error |
| I-21 | «Suena desde…» en el álbum, y sus copias | `#album`, `#copias-album`, `#informacion` (con MQA si el archivo lo es) |
| I-22, I-23, I-24 | Solo el rango: «Detalles, sin cambio» | `#album`, `#album-discos` (con más de un disco, cada uno con su título y su numeración), `#artista` (con «Aparece en» y las canciones de cada álbum), `#imagen-artista`, `#carpeta` |
| I-25 | Punto de calidad y sellos | Sello en las portadas; punto con forma distinta por nivel en el chip y en `#ruta` |
| I-26, I-27, I-28 | Menú ⋮, Información y Me gusta | `#menu-cancion`, `#menu-album`, `#informacion`, `#elegir-copia`, `#descargar`; el corazón en cada fila y en `#reproduciendo` |

## Playlists

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-30 | Editar: arrastrar, quitar con Deshacer, nombre e imagen | `#playlist-editar`; también se arrastra en `#playlist` |
| I-33, I-34 | Revisar coincidencias y vincular a mano | `#revisar-coincidencias`, `#vincular` |
| I-29, I-31, I-32, I-35 | Solo el rango: «Playlists, aviso de parcial» | Las propias `#playlists` y las de la cuenta de Tidal `#streaming-playlists`, en lista o cuadrícula; Me gusta es una sola y está en las dos; ver y Me gusta `#playlist`, `#me-gusta`; crear `#playlist-nueva`; agregar `#agregar-canciones`, `#agregar-a-playlist` o arrastrando al menú lateral; solo lectura `#playlist-lectura`; parcial `#playlist-parcial`; importar `#importar`, `#importar-enlace`, `#importar-dropbox`, `#importando`, `#importada`; actualizar `#actualizar-enlace`; regla de copias `#regla-copias`; fijar la copia de una canción `#fijar-copia` (D-147), con un candado en su fila |

## Tidal y Buscar

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-36, I-37, I-38 | Solo el rango: «Library › Tidal» | `#catalogo` (mixes y novedades), `#tidal-album`, `#tidal-artista` (seguir), `#tidal-mix`, `#calidad-tidal`; agregar con + y Me gusta por separado. Lo que Tidal no entregó entero: `#fuente-tidal` en estado Error y `#tidal-no-sincronizado` |
| I-39, I-40, I-41 | Solo el rango: «Search», con mejor resultado, filtros, tres por sección y recientes | El buscador está siempre arriba: `#buscador`, `#buscador-grupos`, `#buscador-recientes`. Con Entrar, la página de resultados: `#buscar-resultados`, `#buscar-grupos`, `#buscar-streaming`, `#buscar-tidal`, `#buscar-sin-resultados`, `#buscar-todo`; `#buscar` es esa página sin texto. Al buscar en todo, los resultados van en Mi música y Streaming, con hasta cinco canciones cada una, y después el catálogo; los botones Todo, Mi música, Streaming y cada fuente propia eligen dónde buscar (D-349). En una sola parte se muestran hasta ocho canciones |

## Reproduciendo

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-42, I-43, I-44, I-45, I-46, I-47, I-48 | Solo el rango: «Now Playing» | `#reproduciendo` (de dónde viene, título, corazón, menú, los seis pasos y lo que sigue), con el avance, aleatorio, anterior, pausa, siguiente y repetir en el reproductor de abajo; `#cola`, `#menu-cola`, `#cola-lateral`, y la calidad de esa cola en `#calidad-cola` (D-147). Deslizar la portada es un gesto táctil: en Windows se cambia con los botones o `Ctrl + ← →` |
| I-49 | Nada sonando, con sugerencias | `#nada-sonando`, con lo escuchado hace poco al lado; en el reproductor, «Nada sonando» y el aleatorio de toda la biblioteca |
| I-50 | Solo el rango: «Now Playing / Home, sin cambio» | `#reproduciendo` y `#inicio` |
| I-51 | Está en Inicio y en Reproduciendo; sin descripción propia | `#inicio-sin-cola`, `#nada-sonando` (la última cola vuelve en pausa) |
| I-52, I-53, I-54 | Editor de letras | `#letras`, `#letras-sin-tiempos`, `#letra-opciones`, `#letra-desfase`, `#letra-buscar`, `#letra-editar`, `#letra-sincronizar` |
| I-55, I-56, I-57 | Ruta de seis pasos y «Hacerlo bit-perfect» | `#ruta`, `#ruta-procesada`, `#ruta-compartida`, `#ruta-bluetooth`, `#ruta-dsd`, `#mqa`. Compartido tiene su nivel, «Mezclado por Windows»: nunca dice «sin pérdida» |

## Sonido

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-61 | Equipos de la red | DLNA: `#salidas`, `#salida-dlna`. **Chromecast no entra** (PLAN-COMPLETO) |
| I-58, I-59, I-60, I-62, I-63 | Solo el rango: «Hoja de Sonido y salidas» | `#sonido`, `#salidas` (por tipo; cada uno se pliega tocando su título y se recuerda, D-125 y D-272: `#salidas-plegadas`), `#dac` (exclusivo o compartido, volumen, DSD por DoP o convertido; con DoP, volumen fijo), `#salida-bluetooth`, `#salida-altavoces`, `#salida-guardada`, `#nombre-salida`, `#olvidar-salida`, `#ayuda-dac`. **No entran:** USB directo, modo Sistema, reloj del DAC, DSD nativo, códec Bluetooth y Quad DAC, que dependen de Android |
| I-64, I-65, I-66, I-67 | Solo el rango: «Ecualizador, sin cambio de función» | `#ecualizador` (5, 10 y 15 bandas, presets), `#ecualizador-parametrico` (los siete filtros de `Eq.Type`), `#ecualizador-satura`, `#guardar-preset`, `#autoeq`, importar un archivo; crossfeed, balance y ReplayGain en `#salidas` |

## Fuentes y ajustes

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-68 | Ajustes agrupados en Tú | Ajustes, abajo en el menú lateral: `#tu` es General, con lo que más se cambia; `#buscar-ajustes`, `#perfil`. Lo demás que tenía «Tú» está en el menú lateral: `#fuentes`, `#descargas`, `#historial` |
| I-69 | Inicio de sesión en Tidal, dentro de Fuentes | `#conectar-tidal`, `#conectar-tidal-web` (la página, dentro de la ventana), `#conectar-tidal-sin-webview`, `#conectar-tidal-codigo`, `#fuente-tidal`. Sin claves de Tidal en la compilación: `#tidal-sin-claves` |
| I-70, I-71, I-72, I-73, I-74 | Solo el rango: «Sources / Library / Storage / Sound» | `#fuentes`, `#agregar-fuente`, `#elegir-servidor`, las páginas `#fuente-…` y diálogos `#conectar-…`, `#quitar-fuente`, `#ajustes-reproduccion`, `#ajustes-biblioteca`, `#ajustes-almacenamiento`, `#ajustes-letras`, `#descargas`, `#convertir` |
| I-75 | Tema, color de la portada, color de reposo e idioma | `#ajustes-apariencia` |
| I-76 | Diagnóstico | `#ajustes-avanzado`, `#diagnostico`. La prueba de salida directa es de Android. El filtro de remuestreo es un dato, no una opción: el motor tiene uno solo, igual que en Android |
| I-77 | Acerca de y repetir el asistente | `#ajustes-acerca`, `#licencias`, `#version-nueva`, `#asistente-repetir` |

## Fuera de la app

| ID | Qué dice el repositorio | En la maqueta |
|---|---|---|
| I-78 | Notificación de reproducción | Panel multimedia y miniatura: `#panel-multimedia`, `#miniatura`. Windows no deja agregar Me gusta ahí |
| I-79 | Widgets | **No aplica** (PLAN-COMPLETO) |
| I-80 | Android Auto | **No aplica** (PLAN-COMPLETO) |
| I-81 | Abrir con Nimbeat | `#abrir-con`, `#abrir-archivo`, `#soltar-archivos`, `#archivos-asociados` |
| I-82 | Solo el rango: «Fuera de la app, sin cambio» | Sin descripción propia. Lo que Windows tiene fuera de la ventana está en `#bandeja`, `#miniatura`, `#panel-multimedia` y, si se eligió salir al cerrar, `#cerrada` |
| I-83 | Descargas en segundo plano, con avance y Detener | `#descargas`: lo que baja, con su avance, y lo ya guardado, con su tamaño |
| I-84 | Abrir al conectar el DAC | `#salidas` y `#ajustes-windows`: «Mostrar Nimbeat al conectar un DAC USB» |
| I-85 | Permisos | **No aplica** así: Windows no pide permiso para leer carpetas ni usar el DAC. El aviso del firewall al usar DLNA lo muestra Windows |

## Lo que cambia respecto de Android

| En Android | En Windows | Por qué |
|---|---|---|
| Teléfono como fuente | Carpetas de este PC | Es donde está la música |
| Modos Automático, Exclusivo, Compartido y Sistema | Exclusivo y Compartido | WASAPI tiene esos dos |
| Si suena otra app | Durante una llamada | Windows avisa de las llamadas, no de que otra app suena |
| Descargar solo con Wi-Fi | No descargar en redes de uso medido | Es como Windows distingue las redes |
| Calidad de Tidal con Wi-Fi y con datos | Una sola calidad | Un PC no tiene «datos móviles» |
| «Mezclado por Android» y «Android remuestrea» | Un nivel, «Mezclado por Windows» | El mezclador de Windows trabaja a una sola frecuencia, y el motor le entrega la música ya convertida: si no es la del archivo, el cambio lo hace Nimbeat y la ruta lo muestra en Procesamiento. Windows solo mezcla |
| Buscador de ajustes con Chromecast, códec Bluetooth, reloj del DAC, Quad DAC y prueba directa | Sin esas entradas | Son funciones que no entran (PLAN-COMPLETO) |
| Informar el avance de la búsqueda de MQA con Wi-Fi | Solo cuántas encontró | Un PC no distingue Wi-Fi de datos; se respeta la red de uso medido |
| Hojas inferiores | Menús, paneles y diálogos | Es la forma de escritorio |
| El título de la Biblioteca elige entre Mi música y Streaming | Las dos partes a la vista en el menú lateral | D-352: hay lugar para las dos |
| «Seguir escuchando» y el artista, sin separar | La página de un artista pone primero lo de la parte donde se abrió y después, con su título, lo que solo está en la otra | La lista de artistas y su discografía se ven juntas |
| «Tú» y Buscar como destinos | Menú lateral con todo a la vista, Ajustes abajo y el buscador siempre arriba | D-287 |
| Barra de letras al costado | Escribir la letra con el foco en la lista | Es como funciona el Explorador |

Pantallas propias de Windows: `#ajustes-windows`, `#atajos`, `#archivos-asociados`, `#bandeja`, `#miniatura`, `#cerrada`, `#soltar-archivos` y `#seleccion`. Las de la ventana de escritorio: `#buscador`, `#buscador-recientes`, `#menu-archivo`, `#menu-reproduccion`, `#menu-ver`, `#menu-ayuda`, `#columnas`, `#canciones-comoda`, `#albumes-lista`, `#artistas-cuadricula`, `#panel-letra`, `#panel-ruta` y `#panel-cerrado`.
