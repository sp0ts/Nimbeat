# De la maqueta a WinUI 3

Cada efecto, medida, control y animación de la maqueta con su equivalente en WinUI, y la pieza de `windows/Nimbeat.Lab` que ya lo hace. La interfaz se escribe en C#, sin XAML (D-285).

Lo que la maqueta no usa porque WinUI no lo tiene: modos de mezcla, máscaras, filtros, desenfoques animados y degradados en bordes.

## Ventana

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Tamaño inicial 1180 × 780 | `AppWindow.Resize`, por la escala de la pantalla | `MainWindow` |
| **Mínimo 820 × 580** | `OverlappedPresenter.PreferredMinimumWidth` y `PreferredMinimumHeight`. Lab usa hoy 860 × 640: cambiarlo | `MainWindow` |
| Barra de título de 48 px sobre el fondo, con Volver, logo y nombre | `ExtendsContentIntoTitleBar`, `SetTitleBar` para la zona de arrastre | `MainWindow` |
| Minimizar, maximizar y cerrar, de 46 × 32 | Los dibuja Windows: `TitleBarHeightOption.Standard` y colores en `AppWindow.TitleBar` | `UseTheme` |
| Esquinas de la ventana | Las pone Windows 11; en Windows 10 quedan rectas | – |
| Minirreproductor que flota sobre el fondo, sin nada por debajo ni a los lados | La página termina 40 px antes del borde de la ventana y 12 px antes del costado: `Margin="0,48,12,40"` en su `Grid`, con el minirreproductor encima. Lo que pasa por detrás se corta tapado por él, sin máscaras. La última fila deja 84 px libres (`Padding` del contenido) y la barra de desplazamiento termina 56 px antes (`Margin` de `VerticalScrollBar` en la plantilla del `ScrollViewer`) | – |
| Cortes por ancho: 1100 (menú angosto, un panel en Tú), 1360 (tres columnas en Reproduciendo) | `SizeChanged` de cada página, que cambia las columnas de su `Grid` | `PlayingPage` ya se adapta |

## Color y materiales

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Colores de cada tema | `SolidColorBrush` compartidos que cambian de color | `Ambient.App`, `Ambient.Player` |
| Fondo de la app: tres manchas elípticas | Tres `Rectangle` con `RadialGradientBrush`, centro y radios relativos | `MeshBackground`, `Ambient.Blob` |
| Fondo de Reproduciendo: dos manchas | Lo mismo, con los colores de la portada | `MeshBackground(player: true)` |
| Colores sacados de la portada, con contraste de 4,5:1 | El mismo cálculo | `CoverColors`, `Hsl` |
| Cambio de fondo en 300 ms | Una capa nueva sube su opacidad sobre la anterior | `MeshBackground.Refresh`, `Controls.Fade` |
| Vidrio de tarjetas, menú lateral y píldoras: blanco translúcido con borde de 1 px, **sin** desenfoque | `Border` con pincel translúcido y `CornerRadius` | `Controls.Card`, `Controls.Glass` |
| Acrílico del minirreproductor, menús y panel de Sonido: tinte al 84 % en claro y 90 % en oscuro, y desenfoque de 24 px | `AcrylicBrush` dentro de la ventana. Con ese tinte el texto cumple AA sobre cualquier portada; Lab usa uno más claro: ajustarlo | `Controls.Floating` |
| Sin transparencia (barra de la maqueta: Transparencia, Apagado) | `AcrylicBrush.FallbackColor`: `#F4EEEF` claro, `#211820` oscuro. Windows lo pone solo si la persona la apaga o en ahorro de energía | `Controls.Floating` |
| Sombra de portadas, minirreproductor, menús y diálogos: una sola sombra difusa | `DropShadow` de composición con máscara; en menús y diálogos, la del propio control | `Controls.Shadow` |
| Velo detrás de un diálogo | Recurso `ContentDialogSmokeFill` | – |
| Nube de fuentes: círculos translúcidos encimados, punteado si no hay conexión | `Canvas` con `Ellipse`; el punteado, con `StrokeDashArray` | – |

## Letra e íconos

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Hanken Grotesk 400 a 800 y JetBrains Mono | `FontFamily` con `ms-appx:///Assets/Fonts/…`, un archivo por grosor | `Ambient.Font` |
| Título de pantalla 30/36, de detalle 26/32, sección 18/24, texto 14/20, nota 13/18, mínimo 11 | `FontSize` y `LineHeight`. Crecen con «Tamaño del texto» de Windows | `Controls.Text` |
| Cifras tabulares en tiempos y tablas | `Typography.NumeralAlignment = Tabular`. **Comprobar** que la letra las traiga; la maqueta las pide igual | – |
| Comillas « » | En Hanken Grotesk, » se monta sobre la última letra desde el grosor 500. La función que entrega los textos pone un espacio fino que no se corta (U+202F) antes de », y uno normal que no se corta (U+00A0) entre un número y su unidad | – |
| Texto cortado con puntos suspensivos | `TextTrimming.CharacterEllipsis` | `Controls.Text` |
| Íconos de trazo de 24 × 24 | `Path` dentro de `Viewbox`. Los nuevos están en `codigo/iconos.js` | `Icons.Draw` |
| Portadas dibujadas | En la app son imágenes: `ImageBrush` en un `Rectangle` redondeado | `Covers`, `PlayingPage.CoverView` |

## Controles

| En la maqueta | En WinUI 3 | Ya está en Lab |
|---|---|---|
| Menú lateral en vidrio, 208 px o 76 px | Panel propio con botones y `AutomationProperties`. `NavigationView` no permite esta forma | – |
| Botón lleno, de vidrio, sin fondo, de ícono | `Button` con sus recursos de color | `Controls.Solid`, `Glass`, `Plain` |
| Reproducir con flecha | `SplitButton` con `MenuFlyout` | – |
| Pestañas y opciones en píldora | `RadioButton` con plantilla propia dentro de un `Border`, o `SelectorBar` | – |
| Interruptor de 44 × 24 | `ToggleSwitch` sin textos, con recursos propios | `SoundPanel` |
| Lista de opciones | `DropDownButton` con `MenuFlyout` de `RadioMenuFlyoutItem`. La línea de explicación necesita una plantilla propia | – |
| Menú de clic derecho y ⋮, con submenú y teclas | `MenuFlyout`, `MenuFlyoutSubItem`, `KeyboardAcceleratorTextOverride`; en la fila, `ContextRequested` | `MainWindow.Menu` |
| Panel que no cabe (Sonido, Ruta, diálogos, asistente) | `ScrollViewer` cuyo `MaxHeight` se ajusta en `SizeChanged` a la última fila completa, para no partir una línea. Si queda algo abajo, una flecha sobre la línea final lo dice y baja (`ViewChanged`, `ChangeView`). En Sonido, el volumen va fuera del `ScrollViewer` y siempre se ve | – |
| Salidas en el panel de Sonido, en dos columnas | `RadioButton` con plantilla propia en un `Grid` | – |
| Panel de Sonido, volumen y filtros | `Flyout` con `FlyoutPresenter` propio | `SoundPanel` |
| Entrar en el campo de un diálogo | `DefaultButton = Primary`; en un campo de búsqueda, no | – |
| Diálogos | `ContentDialog`, uno a la vez, con sus anchos en `ContentDialogMaxWidth`. La maqueta nunca abre uno sobre otro: lo reemplaza | – |
| Página de Tidal para iniciar sesión, `#conectar-tidal-web` | `WebView2` dentro del `ContentDialog`, con una carpeta de datos propia que se borra al empezar. La maqueta pone un marcador neutro: la página la dibuja Tidal. `NavigationStarting` espera la vuelta a `TidalApi.PKCE_REDIRECT` y la cancela: de ahí sale el código, y Nimbeat nunca ve la contraseña. **Cargando:** hasta `NavigationCompleted`. **Error:** `NavigationCompleted` con `IsSuccess` en falso, con Reintentar y el inicio con código. **Sin WebView2:** `CoreWebView2Environment.GetAvailableBrowserVersionString` falla, no se abre la página y queda el inicio con código, `#conectar-tidal-sin-webview`. Windows 11 lo trae; en Windows 10 puede faltar, y el instalador lo ofrece | – |
| Barra de progreso, volumen, balance | `Slider` | `Controls.Bar` |
| Lista de canciones con columnas, orden y selección | `ItemsRepeater` o `ListView` virtualizado, con cabecera propia; selección con `SelectionModel` o la del `ListView` | `SongRows` |
| Cuadrículas, que se recorren con flechas, `Ctrl + A` y `Ctrl + Espacio` | `ItemsRepeater` con `UniformGridLayout`, `XYFocusKeyboardNavigation` y una sola parada de Tab; o `GridView` | – |
| Salto por letra | `AnnotatedScrollBar`, o la columna de letras propia de la maqueta | – |
| Árbol de carpetas | `TreeView` | – |
| Ruta de navegación | `BreadcrumbBar` | – |
| Información al pasar el mouse | `ToolTipService` | `Controls.Bare` |
| Explicación tras el botón «i» | `Flyout` o `TeachingTip` | – |
| Aviso con «Deshacer» | `Border` propio abajo al centro, con `AutomationProperties.LiveSetting` | – |
| Avisos de color | `Border` propio o `InfoBar` con recursos | `PlayingPage.PathView` |
| Buscar | `TextBox` (el resultado va en la página, no en una lista que cae) | – |
| Curva del ecualizador | `Canvas` con `Polyline` y puntos que se arrastran con `PointerMoved`; cada punto, un control con `RangeValuePattern` | – |
| Letra sincronizada | `ItemsRepeater` en `ScrollViewer`, con `ChangeView` para centrar la línea | – |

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
- En la maqueta, `Ctrl + 1` a `4` puede tomarlos el navegador. En la app funcionan.

## Diseño «Escritorio» (propuesta, para comparar)

Solo lo que agrega. Está en `codigo/escritorio.js` y `estilos/escritorio.css`, y se ve con Diseño: Escritorio en la barra de la maqueta.

| En la maqueta | En WinUI 3 |
|---|---|
| Barra de título de 44 px con menús, Volver, Adelante y buscador | `ExtendsContentIntoTitleBar` con controles dentro. Las zonas que reciben clics se declaran con `InputNonClientPointerSource.SetRegionRects` |
| Archivo, Reproducción, Ver y Ayuda; un solo botón bajo 1100 px | `MenuBar`; `Button` con `MenuFlyout` |
| Buscador con resultados que caen | `TextBox` y `Popup` propio, porque agrupa por tipo. `AutoSuggestBox` solo da una lista simple |
| Menú lateral de 216 px, o de 52 px con íconos | Panel propio en un `ScrollViewer`, o `NavigationView` con `PaneDisplayMode` y plantillas |
| Superficies del marco: blanco translúcido y línea de 1 px, sin desenfoque | `Border` con pincel translúcido |
| Tabla con encabezado fijo | Encabezado propio en un `Grid`, fuera del `ScrollViewer`, y filas en `ItemsRepeater` con altura fija. En álbum y playlist queda pegado arriba: `ScrollViewer.TopHeader` con `AcrylicBrush` |
| Ancho y elección de columnas | `Thumb` en cada borde y `ColumnDefinition.Width` compartidos; `Flyout` con `CheckBox` |
| Panel Sonando de 300 o 340 px | `SplitView` con `PanePlacement = Right`: `Inline`, y `Overlay` bajo 1100 px |
| Cola, Letra y Ruta; Resumen, Cola, Letra y Ruta | `SelectorBar` |
| Barra de estado de 26 px con los seis pasos | `Grid` propio |
| Una letra lleva a la primera fila que empieza con ella | `CharacterReceived` en la lista |
| Artistas: lista y discografía al lado | `Grid` de dos columnas con dos listas virtualizadas |
