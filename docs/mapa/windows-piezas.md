# Windows: piezas

[Volver al índice de Windows](windows.md)

**Qué hace:** con qué se dibujan todas las pantallas: botones, filas, tablas, cuadrículas, menús, paneles, diálogos y avisos, con las medidas de la [maqueta](windows-maqueta.md) (`piezas.js`, `base.css` y `tablas.css`).

Ruta base: `windows/Nimbeat/Ui/Pieces/`.

## Color, letra, íconos y movimiento

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Los pinceles de la app, de Reproduciendo y de las barras | `Pieces/Ambient.cs` | `Scheme`, `Ambient`, `Use`, `UsePlayerInBars` | 18-51, 57-146, 74-99, 102-108 |
| Los colores que salen de una portada, y el de reposo | `Pieces/Ambient.cs` | `CoverColors`, `Rest`, `Hsl` | 149-234, 153, 237-272 |
| La letra | `Pieces/Ambient.cs` | `Font`, `Mono` | 138-143, 144 |
| El fondo de manchas | `Pieces/Controls.cs` | `MeshBackground` | 473-511 |
| Íconos, la marca y un ícono que cambia | `Pieces/Icons.cs` | `Icons`, `Mark`, `Glyph` | 13-102, 85-99, 105-133 |
| Entradas, apariciones y «reducir movimiento» | `Pieces/Motion.cs` | `Motion` | 9-58 |
| El alto de las cosas con «Tamaño del texto» | `Pieces/Motion.cs` | `Metrics` | 61-67 |

## Botones, filas y campos

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **El botón de toda la app**: estados, encendido y lector de pantalla | `Pieces/Btn.cs` | `Btn`, `Role`, `Fill`, `Look` | 20-141, 13, 82-87, 77 |
| Lleno, secundario, de texto, de borrar, de ícono, redondo y con flecha | `Pieces/Controls.cs` | `Solid`, `Second`, `Bare`, `Danger`, `Icon`, `Round`, `Split` | 41, 43-44, 46, 48, 59-65, 112-117, 120-127 |
| Enlace, lista de opciones y filtro que se enciende | `Pieces/Controls.cs` | `Link`, `Pick`, `Chip` | 76-82, 85-95, 98-109 |
| Pocas opciones a la vista (`rowSeg`), pestañas y vistas | `Pieces/Controls.cs` | `Segment`, `Tabs`, `Views` | 138-155, 158-181, 184-199 |
| Interruptor, casilla, deslizador y avance | `Pieces/Controls.cs` | `Switch`, `Box`, `Bar`, `Load` | 204-220, 223-233, 236-258, 261-267 |
| Textos, títulos y notas | `Pieces/Controls.cs` | `Text`, `Title`, `Label`, `Hint`, `Head`, `Section` | 20-28, 31, 33, 35, 383-390, 393-401 |
| Tarjeta, aviso de color, etiqueta, sellos y datos en fila | `Pieces/Controls.cs` | `Card`, `Banner`, `Tag`, `Seal`, `Mqa`, `LevelDot`, `Facts` | 272-273, 294-305, 308-313, 316-320, 323-324, 327-336, 404-420 |
| Vacío, error y cargando | `Pieces/Controls.cs` | `Empty`, `Skeleton`, `SkeletonRows` | 341-359, 362-367, 369-380 |
| Filas de ajustes y opciones | `Pieces/Rows.cs` | `Group`, `Row`, `Go`, `Switch`, `Segment`, `Pick`, `Option`, `Options` | 19-28, 35-44, 61-67, 70-79, 82-83, 86-97, 100-115, 118-127 |
| Campos de texto y de búsqueda | `Pieces/Rows.cs` | `Input`, `Field`, `LabeledField`, `Search` | 149-158, 161-172, 175-187, 190-199 |
| Flechas en una fila de botones: una sola parada de Tab | `Pieces/Rove.cs` | `Rove`, `Land`, `Keys` | 13-81, 47-54, 84-90 |
| **Algo que sigue al reproductor y a los ajustes** sin perder el foco | `Pieces/Live.cs` | `Live`, `FocusPlace` | 13-45, 48-73 |
| La curva del ecualizador | `Pieces/EqCurve.cs` | `EqCurve` | 20-145 |
| La nube de fuentes | `Pieces/Cloud.cs` | `Cloud.Draw` | 20-55 |

## Listas

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| **Tabla de canciones**: lo que muestra, columnas, selección, teclado, menú y arrastre | `Pieces/SongTable.cs` | `SongTable`, `TableSpec`, `Show`, `Sticky`, `ChooseColumns`, `OnKey`, `OpenMenu`, `Moving` | 60-483, 30-52, 120-137, 229-237, 240-273, 326-350, 303-317, 431-445 |
| Una fila | `Pieces/SongLine.cs` | `SongLine`, `Make`, `Show`, `Dots` | 16-330, 113-123, 135-166, 195-208 |
| El encabezado: ordenar y ajustar anchos | `Pieces/TableHeader.cs` | `TableHeader`, `HeaderSpec`, `Edge` | 36-149, 14-30, 114-148 |
| Álbumes, playlists o artistas, en cuadrícula o en lista | `Pieces/Tiles.cs` | `Tiles`, `TilesSpec`, `TileItem`, `Tile` | 57-264, 35-51, 19-33, 267-468 |
| Listas en columnas cortas (`columns`) | `Pieces/ColumnList.cs` | `ColumnList.Make`, `ListColumn`, `ListRow` | 33-63, 8, 11-15 |
| Dónde va cada fila y cada portada; celdas y lo que se corta | `Pieces/Layouts.cs` | `FreshLayout`, `RowsLayout`, `TilesLayout`, `Cells`, `Trail`, `Wrap`, `Handle` | 12-35, 41-81, 86-123, 126-158, 161-193, 196-220, 223-230 |
| Portadas: cargarlas, guardarlas achicadas y mostrarlas | `Pieces/Covers.cs` | `Covers.GetAsync`, `SmallAsync`, `Keep`, `ColorsAsync`, `CoverView`, `Mosaic` | 57-63, 104-114, 90-101, 171-185, 189-257, 240-256 |
| Qué columnas hay y cuáles caben | `Library/TableColumns.cs` | `TableColumns`, `Arrange`, `Spread` | 12-70, 35-45, 48-69 |
| Lo elegido, que sigue a lo suyo si la lista cambia | `Library/ListSelection.cs` | `ListSelection`, `Click`, `Follow` | 7-79, 20-29, 46-58 |
| Ordenar, filtrar, la letra que salta y «hace 9 días» | `Library/Listing.cs` | `Listing.Order`, `LibraryFilter`, `Sort`, `Initial`, `Ago` | 35-51, 8-16, 19-25, 65, 68-73 |
| Sellos de calidad | `Library/Quality.cs` | `Quality`, `Quality.Of` | 13-37, 26-36 |

## Lo que flota

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Menús, con submenús, teclas y opciones | `Pieces/Menus.cs` | `Menus`, `MenuEntry`, `ShowAt`, `Build` | 39-183, 14-33, 79-93, 95-108 |
| Paneles junto a un botón, y el del botón «i» | `Pieces/Floating.cs` | `Floating.Show`, `Floating.Info` | 25-42, 45-51 |
| Lo que no cabe termina en una fila entera, con la flecha de «hay más» | `Pieces/Floating.cs` | `Fitted`, `Fit` | 58-132, 105-117 |
| Diálogos, de a uno | `Pieces/Dialogs.cs` | `Dialogs.ShowAsync`, `DialogSpec` | 40-101, 13-26 |
| La lista de atajos | `Pieces/ShortcutsDialog.cs` | `ShortcutsDialog.Make` | 13-37 |
| Avisos con Deshacer, y dónde se ponen | `Pieces/Snack.cs` | `Snack`, `Say`, `Show`, `Place` | 15-89, 31, 34-64, 74-88 |

## Cómo se usa

- Toda pieza recibe su `Scheme`: `Ambient.App` en las pantallas, `Ambient.Player` en Reproduciendo, `Ambient.Bars` en las barras.
- Una tabla: `new SongTable(hub, new(TableKind.List, () => origen) { Remove = … })`, se pone dentro del `Scroll` de la página, se le dan las canciones con `Show` y se guarda con `Keep`. El encabezado (`Header()`) va fuera de lo que se desplaza o, tras una portada, con `Sticky`.
- Una cuadrícula: `Tiles`, con un `TileItem` por cosa y un `TilesSpec` que dice qué hace. Para álbumes ya está `Albums.Make`.
- Un diálogo: `if (await hub.Dialogs.ShowAsync(new(título, cuerpo) { Ok = …, Accept = … })) …`. Abrir otro reemplaza al que está.
- Un menú: una lista de `MenuEntry?`; las que son null no salen y las separaciones sobrantes se quitan.

## Cómo agregar una pieza

Solo si sirve a dos pantallas. Una función en `Controls` o `Rows` si es un dibujo; una clase `sealed partial` si tiene estado. Medidas y colores, de la maqueta; los textos, de `Tx`; los altos que llevan texto, con `Metrics.H`. Con el teclado tiene que poder usarse, y para el lector de pantalla, decir su nombre y su estado.

## Antes de tocar

- **Ningún color fijo:** se usan los pinceles de `Scheme`, que cambian solos con el tema y la portada.
- **No se reemplazan los recursos de un control que ya está en pantalla:** WinUI cierra la app. `Btn` no usa recursos: se le cambian los pinceles con `Fill` o en `Look`.
- **Solo recibe el foco lo que tiene `IsTabStop`.** En las listas lo tiene una fila a la vez: antes de `Focus` se activa (`SetActive`, `Rove`).
- `IsEnabledChanged` no avisa si el control todavía no está en pantalla: `Btn` se vuelve a pintar al cargarse.
- Un `Setter` no acepta null, y una clase propia que hereda de un control de WinUI tiene que ser `partial` y no genérica.
- Las filas se reutilizan: `Show` tiene que dejar todo lo que depende de la canción, también lo que no lleva.
- **Cómo comprobarlo:** `NavigationTests.cs` para selección, columnas y calidad. La fluidez, con `--desplazar` (10.000 filas).
