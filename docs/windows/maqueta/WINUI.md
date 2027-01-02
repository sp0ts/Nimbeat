# De la maqueta a WinUI 3

Cada efecto, medida, control y animación de la maqueta con su equivalente en WinUI, y la pieza de `windows/Nimbeat.Lab` que ya lo hace. La interfaz se escribe en C#, sin XAML (D-285).

Los estilos están en `estilos/`, una regla por línea: cada medida se copia de ahí. Las clases `slim`, `panel`, `over1`, `big`, `dense` y `playing` de la ventana son estados que en la app calcula `SizeChanged`.

**Nombres comprobados.** Cada tipo, propiedad, método y evento de WinUI que se cita aquí existe en los paquetes del proyecto (`Microsoft.WindowsAppSDK.WinUI` 2.7.2 y los que trae: `InteractiveExperiences` 2.7.2 y `Microsoft.Web.WebView2` 1.0.3719.77) o en el SDK de Windows; los recursos `ContentDialogSmokeFill` y `ContentDialogMaxWidth`, en el `generic.xaml` del mismo paquete. Lo que hacen al usarlos está **sin comprobar** hasta compilar la app en Windows. No están en esos paquetes, porque son de Win32: `Shell_NotifyIcon` e `ITaskbarList3`.

Lo que la maqueta no usa porque WinUI no lo tiene: modos de mezcla, máscaras, filtros, desenfoques animados y degradados en bordes.

## Ventana

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Tamaño inicial 1180 × 780 | `AppWindow.Resize`, por la escala de la pantalla | `MainWindow` |
| **Mínimo 820 × 580** | `OverlappedPresenter.PreferredMinimumWidth` y `PreferredMinimumHeight`. Lab usa hoy 860 × 640: cambiarlo | `MainWindow` |
| Barra de título de 44 px con logo, menús, Volver, Adelante y buscador | `ExtendsContentIntoTitleBar` con controles dentro. Las zonas que reciben clics se declaran con `InputNonClientPointerSource.SetRegionRects`; el resto arrastra la ventana | `MainWindow`, sin los controles |
| El marco va de borde a borde: menú lateral, página, panel Sonando, reproductor de 72 px y barra de estado de 26 px, separados por una línea de 1 px | `Grid` de tres filas y tres columnas | – |
| Minimizar, maximizar y cerrar, de 46 × 32 | Los dibuja Windows: `TitleBarHeightOption.Standard` y colores en `AppWindow.TitleBar` | `UseTheme` |
| Esquinas de la ventana | Las pone Windows 11; en Windows 10 quedan rectas | – |
| Cortes por ancho de la ventana. **1100:** menú lateral de 52 px, panel Sonando encima de la página y los cuatro menús en un botón. **1500:** panel de 340 px en vez de 300. En Ajustes, el panel se muestra solo desde 1500, porque la lista de secciones ocupa su lugar | `SizeChanged` de la ventana. Lo que la persona elige (panel, menú lateral) manda sobre el ancho | `PlayingPage` ya se adapta |
| Cortes por ancho de la página, `@container page` | `SizeChanged` de cada página, que cambia las columnas de su `Grid` | – |

## Color y materiales

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Colores de cada tema | `SolidColorBrush` compartidos que cambian de color | `Ambient.App`, `Ambient.Player` |
| Fondo de la app: tres manchas elípticas | Tres `Rectangle` con `RadialGradientBrush`, centro y radios relativos | `MeshBackground`, `Ambient.Blob` |
| Fondo de Reproduciendo: dos manchas | Lo mismo, con los colores de la portada | `MeshBackground(player: true)` |
| Colores sacados de la portada, con contraste de 4,5:1 | El mismo cálculo | `CoverColors`, `Hsl` |
| Cambio de fondo en 300 ms | Una capa nueva sube su opacidad sobre la anterior | `MeshBackground.Refresh`, `Controls.Fade` |
| Superficies del marco, tarjetas y botones: blanco translúcido con borde de 1 px, **sin** desenfoque | `Border` con pincel translúcido. `CornerRadius` de 4 px en controles y 8 en lo que contiene, como Windows 11 | `Controls.Card`, `Controls.Glass`, con radios más grandes: ajustarlos |
| Acrílico de menús, buscador desplegado, panel de Sonido y encabezado de las tablas: tinte al 84 % en claro y 90 % en oscuro, y desenfoque de 24 px | `AcrylicBrush` dentro de la ventana. Con ese tinte el texto cumple AA sobre cualquier portada; Lab usa uno más claro: ajustarlo | `Controls.Floating` |
| En Reproduciendo, la barra de título, el reproductor y la barra de estado usan la tinta de la portada (`--ink`, `--mut`) y no la de la app | Los mismos pinceles de `Ambient.Player` en esas tres partes mientras la vista está abierta. Es lo que asegura el 4,5:1 con cualquier portada | `Ambient.Player` |
| Sin transparencia (barra de la maqueta: Transparencia, Apagado) | `AcrylicBrush.FallbackColor`: `#F4EEEF` claro, `#211820` oscuro. Windows lo pone solo si la persona la apaga o en ahorro de energía | `Controls.Floating` |
| Sombra de portadas, menús y diálogos: una sola sombra difusa | `DropShadow` de composición con máscara; en menús y diálogos, la del propio control | `Controls.Shadow` |
| Velo detrás de un diálogo | Recurso `ContentDialogSmokeFill` | – |
| Nube de fuentes: círculos translúcidos encimados, punteado si no hay conexión | `Canvas` con `Ellipse`; el punteado, con `StrokeDashArray` | – |

## Letra e íconos

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Hanken Grotesk 400 a 800 y JetBrains Mono | `FontFamily` con `ms-appx:///Assets/Fonts/…`, un archivo por grosor | `Ambient.Font` |
| Título de pantalla 22/28, de álbum o playlist 26/32, sección 15/22, texto 13,5/20, nota 13/18, mínimo 11 | `FontSize` y `LineHeight`. Crecen con «Tamaño del texto» de Windows | `Controls.Text` |
| Cifras del mismo ancho en tiempos y tablas | Las de Hanken Grotesk ya miden todas lo mismo: no hace falta `Typography.NumeralAlignment` | – |
| Comillas « » | En Hanken Grotesk, » se monta sobre la última letra desde el grosor 500. La función que entrega los textos pone un espacio fino que no se corta (U+202F) antes de », y uno normal que no se corta (U+00A0) entre un número y su unidad | – |
| Texto cortado con puntos suspensivos | `TextTrimming.CharacterEllipsis` | `Controls.Text` |
| Íconos de trazo de 24 × 24 | `Path` dentro de `Viewbox`. Los nuevos están en `codigo/iconos.js` | `Icons.Draw` |
| Portadas dibujadas | En la app son imágenes: `ImageBrush` en un `Rectangle` redondeado | `Covers`, `PlayingPage.CoverView` |

## Controles

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Menú lateral de 216 px con Inicio, Historial y Descargas, Mi música, Streaming, Playlists y Fuentes en una sola lista, o de 52 px con íconos; Ajustes, abajo | Panel propio en un `ScrollViewer`, o `NavigationView` con `PaneDisplayMode` `Left` y `LeftCompact`, plantillas propias, `PaneFooter` y `ItemInvoked` | – |
| Archivo, Reproducción, Ver y Ayuda; un solo botón bajo 1100 px. `F10` los abre y con uno abierto las flechas y el mouse pasan al de al lado | `MenuBar` con `MenuBarItem`; `Button` con `MenuFlyout` y `MenuFlyoutSubItem` | – |
| Botón lleno, de vidrio, sin fondo, de ícono | `Button` con sus recursos de color | `Controls.Solid`, `Glass`, `Plain` |
| Reproducir con flecha | `SplitButton` con `MenuFlyout` | – |
| Pocas opciones a la vista (`rowSeg`): Modo, Volumen, DSD, Formato, tipo de ecualizador | `RadioButton` con plantilla propia dentro de un `Border`. Van a la derecha de su fila, con la explicación a la izquierda | – |
| Página «Tidal» de Streaming, `#streaming`: pestañas Álbumes, Artistas, Canciones y Playlists. Cada una es un lugar del historial, y el menú lateral vuelve a la última | Los mismos `RadioButton` con plantilla propia de `rowSeg`, en una fila sobre los filtros. Debajo, las mismas listas y cuadrículas de Mi música | – |
| Primera carga de Tidal, `loadCard`: tres etapas con su marca (✓, punto o vacía) y la barra de la que va; después de las canciones, una línea que se abre | `Border` propio con `ProgressBar`; la línea, un `Button` que cambia su contenido. En pausa, el aviso de color de siempre | – |
| «También en Mi música»: escrito si cabe; si no, un ícono que lo dice | `TextBlock` o `Path` con `ToolTipService` y `AutomationProperties.Name`, según el ancho de la lista | – |
| Dónde buscar, `scopeChips`: Todo, Mi música, Streaming y cada fuente propia | `RadioButton` con la plantilla de los filtros de calidad, en un panel que pasa a otra fila si no caben (`ItemsWrapGrid` o uno propio) | – |
| Cola, Letra y Ruta; Resumen, Cola, Letra y Ruta | `SelectorBar` | – |
| Interruptor de 40 × 20 | `ToggleSwitch` sin textos: es la medida de Windows 11 | `SoundPanel` |
| Lista de opciones | `DropDownButton` con `MenuFlyout` de `RadioMenuFlyoutItem`. La línea de explicación necesita una plantilla propia | – |
| Menú de clic derecho y ⋮, con submenú y teclas | `MenuFlyout`, `MenuFlyoutSubItem`, `KeyboardAcceleratorTextOverride`; en la fila, `ContextRequested` | `MainWindow.Menu` |
| Panel que no cabe (Sonido, Ruta, diálogos, asistente) | `ScrollViewer` cuyo `MaxHeight` se ajusta en `SizeChanged` a la última fila completa, para no partir una línea. Si queda algo abajo, una flecha sobre la línea final lo dice y baja (`ViewChanged`, `ChangeView`). En Sonido, el volumen va fuera del `ScrollViewer` y siempre se ve | – |
| Salidas: en el panel de Sonido, en dos columnas; en Ajustes, por tipo, una por fila con sus opciones al final. El título de un tipo se toca para plegarlo | `RadioButton` con plantilla propia en un `Grid`. Cada tipo, un `Expander` con plantilla propia: solo el título y la flecha, sin su caja | – |
| Títulos entre filas (días, discos) y la canción que ya no está, `before` en `songTable` | El `IElementFactory` que ya usa `SongRows`, con una clase de elemento por cada uno. No se eligen ni reciben el foco | – |
| El historial sigue de 100 en 100 | Un `Button` al final, que pide otras 100 a la base | – |
| Panel de Sonido, volumen y filtros | `Flyout` con `FlyoutPresenter` propio | `SoundPanel` |
| Entrar en el campo de un diálogo | `DefaultButton = Primary`; en un campo de búsqueda, no | – |
| Diálogos | `ContentDialog`, uno a la vez, con sus anchos en `ContentDialogMaxWidth`. La maqueta nunca abre uno sobre otro: lo reemplaza | – |
| Página de Tidal para iniciar sesión, `#conectar-tidal-web` | `WebView2` dentro del `ContentDialog`, con una carpeta de datos propia que se borra al empezar. La maqueta pone un marcador neutro: la página la dibuja Tidal. `NavigationStarting` espera la vuelta a `TidalApi.PKCE_REDIRECT` y la cancela: de ahí sale el código, y Nimbeat nunca ve la contraseña. **Cargando:** hasta `NavigationCompleted`. **Error:** `NavigationCompleted` con `IsSuccess` en falso, con Reintentar y el inicio con código. **Sin WebView2:** `CoreWebView2Environment.GetAvailableBrowserVersionString` falla, no se abre la página y queda el inicio con código, `#conectar-tidal-sin-webview`. Windows 11 lo trae; en Windows 10 puede faltar, y el instalador lo ofrece | – |
| Avance, volumen, balance | `Slider` | `Controls.Bar` |
| Lista de canciones, `songTable`: filas de 34 px (48 sin Filas compactas), encabezado de 32 px fijo, orden y selección | Encabezado propio en un `Grid`, fuera del `ScrollViewer`, y filas en `ItemsRepeater` con altura fija. En álbum y playlist va después de la portada y queda pegado arriba al pasarla: el mismo encabezado, repetido sobre el `ScrollViewer` con `AcrylicBrush`, que `ViewChanged` muestra desde ese punto. `ScrollViewer.TopHeader` no sirve: queda fijo desde el comienzo, sobre la portada | `SongRows` |
| Selección de filas y portadas, `select`, `selectAll` y `keepSelection`: un clic elige una; `Ctrl` suma o quita; `Mayús` toma hasta la última; `Ctrl + A`, todo; al filtrar u ordenar, sigue a sus canciones | **Lógica propia** de Nimbeat sobre `ItemsRepeater`, que no trae ninguna: un conjunto de canciones elegidas y la última que se tocó. Actúa con `PointerPressed`, `KeyDown` y `VirtualKeyModifiers`, y pinta cada fila en `ElementPrepared`. Para el lector de pantalla, cada fila tiene un `AutomationPeer` con `ISelectionItemProvider`, y la lista, uno con `ISelectionProvider`. `ItemsView` con `SelectionMode` `Extended` ya trae la selección, pero no los títulos de grupo entre filas (discos, días) ni la fila que ya no está: sirve solo para las cuadrículas | – |
| El foco sigue en su fila o en su botón cuando algo cambia, `focusKey` y `sameSpot` | En la app las filas no se vuelven a crear: se actualizan sus datos y conservan el foco. Si la fila se quita, `ItemsRepeater.GetOrCreateElement` y `Focus` en la que ocupa su lugar | – |
| Columnas que se eligen, se ajustan y se van solas si no caben, `COLS` y `fitCols` | `Thumb` en cada borde y `ColumnDefinition.Width` compartidos por el encabezado y las filas; `Flyout` con `CheckBox`, que queda abierto al marcar. Lo que se acaba de marcar siempre se ve: sale la de menor `keep`, y su casilla pasa al tercer estado (`IsThreeState`) con «no cabe». La tabla no se desplaza a lo ancho: así el título y los botones de cada fila no se pierden de vista | – |
| Las demás listas en columnas (playlists, descargas, carpetas, fuentes, coincidencias, licencias, AutoEQ), `columns`, `reviewTable`, `playlistTable`, `albumTable` | La misma pieza, con sus propias columnas: un `Grid` por fila, con las medidas de `--c` | – |
| Álbumes y playlists en cuadrícula o en lista, `gridOrList` | Dos `RadioButton` de ícono que cambian el `Layout` del `ItemsRepeater`: `UniformGridLayout` o `StackLayout` | – |
| Cuadrículas, que se recorren con flechas, `Ctrl + A` y `Ctrl + Espacio` | `ItemsRepeater` con `UniformGridLayout`, `XYFocusKeyboardNavigation` y una sola parada de Tab; o `GridView` | – |
| Una letra lleva a la primera fila que empieza con ella, como en el Explorador | `CharacterReceived` en la lista y `ChangeView` | – |
| Carpetas: árbol a la izquierda; a la derecha, la ruta y el contenido en columnas | `TreeView` en un `Grid` de dos columnas, con `BreadcrumbBar` y botón Subir | – |
| Ruta de navegación | `BreadcrumbBar` | – |
| Información al pasar el mouse | `ToolTipService` | `Controls.Bare` |
| Explicación tras el botón «i» | `Flyout` o `TeachingTip` | – |
| Aviso con «Deshacer» | `Border` propio abajo al centro, con `AutomationProperties.LiveSetting`. Si ahí hay un panel o un diálogo abierto, se corre al lado libre o sube bajo la barra de título, `placeSnack`. Va en un `Popup` para quedar encima de los que flotan | – |
| Avisos de color | `Border` propio o `InfoBar` con recursos | `PlayingPage.PathView` |
| Buscador de la barra de título, con lo reciente o los primeros resultados que caen | `TextBox` y `Popup` propio, porque agrupa por parte de la biblioteca y lleva los botones de dónde buscar; `AutoSuggestBox` solo da una lista simple. `Enter` abre la página con todos los resultados. El foco que vuelve al redibujar no lo despliega | – |
| Curva del ecualizador, con los presets en una lista al lado | `Canvas` con `Polyline` y puntos que se arrastran con `PointerMoved`; cada punto, un control cuyo `AutomationPeer` implementa `IRangeValueProvider`. Los presets, `ListView` | – |
| Letra sincronizada | `ItemsRepeater` en `ScrollViewer`, con `ChangeView` para centrar la línea | – |
| Buscar, editar y sincronizar letras: ocupan el panel derecho de Reproduciendo, con la portada y el reproductor a la vista | El mismo `Grid`, con otro contenido en esa columna; `TextBox` de varias líneas para editar | – |
| Artistas: lista y, al lado, la discografía del elegido | `Grid` de dos columnas con dos listas virtualizadas | – |
| Ajustes: secciones y buscador a la izquierda, detalle a la derecha con un ancho de lectura de 940 px | `Grid` de dos columnas; no hace falta otro `NavigationView` dentro del primero | – |
| Panel Sonando de 300 o 340 px | `SplitView` con `PanePlacement = Right`: `Inline`, y `Overlay` bajo 1100 px. En `Overlay` toma el foco al abrirse, y se cierra con `Esc`, con un clic afuera (que no hace nada más) o al ir a otra pantalla; `PaneClosing` devuelve el foco | – |
| Barra de estado: fuentes y lo elegido a la izquierda; lo que suena, con sus seis pasos, a la derecha | `Grid` propio con dos `Button` | – |

## Movimiento

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Color al pasar el mouse, 150 ms | Estados del control, o `BrushTransition` | `Controls.Recolor` |
| Entrada de una pantalla: opacidad y 8 px, 220 ms | `Storyboard` con `DoubleAnimation` y `TranslateTransform` | `Controls.Fade` |
| Reproduciendo sube 40 px, 300 ms | Lo mismo | – |
| Menús 150 ms, diálogos 180 ms | Las propias de `Flyout` y `ContentDialog` | – |
| Esqueletos y «actualizando»: la opacidad sube y baja | `DoubleAnimation` en bucle, solo mientras se ve | – |
| Arrastrar en cola y playlist: las filas se corren, y el título que separa las dos partes de la cola también | `CanReorderItems` de `ListView`, o `PointerMoved` con `TranslateTransform` | – |
| «Reducir movimiento»: nada se anima | `UISettings.AnimationsEnabled` | – |

## Windows

Lo que está alrededor de la ventana en `#bandeja`, `#miniatura`, `#panel-multimedia` y `#abrir-con` **lo dibuja Windows**: la maqueta muestra qué lleva, no su aspecto exacto.

| En la maqueta | En Windows |
|---|---|
| Ícono y menú de la bandeja | `Shell_NotifyIcon` y un menú nativo. Los tres botones de reproducción del menú exigen una ventana propia; si no se justifica, van como opciones de texto |
| Botones en la miniatura | `ITaskbarList3::ThumbBarAddButtons` |
| Panel multimedia y teclas | `SystemMediaTransportControls` |
| Abrir con Nimbeat, archivos asociados | Registro de tipos en el instalador. La app predeterminada la confirma la persona en Configuración |
| Soltar archivos en la ventana | `AllowDrop`, `DragOver` y `Drop` | 
| Al cerrar la ventana | `AppWindow.Closing`: se cancela y se oculta la ventana, o se sale de verdad, con el ícono de la bandeja y la reproducción incluidos |
| Iniciar con Windows | Clave `Run` del usuario |
| Red de uso medido | `ConnectionCost.NetworkCostType` |
| Atajos | `KeyboardAccelerator`, como `MainWindow` |

## Diferencias que se van a notar

- El desenfoque del acrílico y las sombras no salen idénticos: WinUI usa otro cálculo. Se comparan forma, tinte y contraste, no cada píxel.
- La barra de desplazamiento es la de Windows.
- En la maqueta, `Ctrl + 1` a `4`, `Ctrl + N` y `F10` puede tomarlos el navegador. En la app funcionan.
