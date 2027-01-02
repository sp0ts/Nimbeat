# Windows: pantallas

[Volver al índice de Windows](windows.md)

**Qué hace:** la ventana y lo que se ve en ella. El aspecto lo manda la [maqueta](windows-maqueta.md). Hoy están las pantallas de la prueba técnica y Diagnóstico; el marco definitivo llega en el paso P2.

Ruta base: `windows/Nimbeat/Ui/`. Se escribe en C#, sin XAML (D-285).

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| La ventana, los atajos, el menú, abrir y arrastrar archivos | `MainWindow.cs` | `MainWindow`, `Menu`, `PickAsync`, `SetUpWindow` | 25-284, 181-212, 214-226, 104-114 |
| La lista de pantallas, para `--pantalla` y el recorrido | `MainWindow.cs` | `Screens { get; }` | 83 |
| Volver a dibujar al cambiar el idioma o el tema | `MainWindow.cs` | `Build`, `UseTheme` | 87-102, 127-136 |
| Lo que pasa al abrir: avisos, canciones pedidas, mediciones | `MainWindow.cs` | `StartAsync` | 247-262 |
| Reproduciendo | `PlayingPage.cs` | `PlayingPage`, `BuildControls`, `Refresh` | 15-355, 100-146, 280-298 |
| Panel izquierdo: portada, cola o ruta | `PlayingPage.cs` | `CoverView`, `QueueView`, `PathView`, `EmptyView` | 214-225, 239-251, 253-276, 227-237 |
| Panel de sonido y prueba | `SoundPanel.cs` | `SoundPanel`, `LoadAsync`, `Apply` | 12-124, 68-83, 85-90 |
| Lista de 10.000 y medición del desplazamiento | `ListPage.cs` | `LoadAsync`, `MeasureAsync` | 56, 88-114 |
| Diagnóstico | `DiagnosticsPage.cs` | `DiagnosticsPage`, `SaveAsync`, `ShowLog` | 15-151, 105-116, 83-92 |

## Piezas comunes

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Texto, botones, vidrio, barras, sombra y fondo de color | `Controls.cs` | `Text`, `Glass`, `Plain`, `Solid`, `Small`, `Link`, `Floating`, `Bar`, `Shadow`, `MeshBackground` | 17-21, 24-32, 35-36, 39-45, 48-55, 58-64, 107-124, 127-144, 147-167, 189-221 |
| Aviso que flota abajo, con una acción | `Notice.cs` | `Notice.Show` | 24-40 |
| Lista virtualizada | `SongRows.cs` | `SongRows`, `NewRow` | 14-105, 41-53 |
| Colores de Ambient, los que salen de la portada y la letra | `Ambient.cs` | `Ambient.Use`, `CoverColors`, `Hsl`, `Font`, `Mono` | 46-61, 98-176, 179-214, 87-92, 93 |
| Portadas | `Covers.cs` | `LoadAsync`, `Sample`, `GenerateAsync` | 16-35, 38-49, 53-88 |
| Íconos | `Icons.cs` | `Icons` | 9-51 |
| Recorrido automático y capturas | `Tour.cs` | `Tour.RunAsync`, `CheckAsync`, `Capture` | 21-61, 64-75, 78-100 |

## Cómo agregar una pantalla

1. Su clase en `Ui/`, con los textos de `Tx` y los pinceles de `Ambient.App` o `Ambient.Player`.
2. Cómo se llega a ella, en `MainWindow`.
3. **Una línea en `MainWindow.Screens`**, con el nombre que tiene en la maqueta y una función que termina cuando la pantalla ya muestra sus datos. Con eso entra al recorrido de GitHub: se abre en claro, oscuro e inglés, se captura y, si anota un error, la compilación falla.

## Antes de tocar

- Los colores son pinceles compartidos (`Ambient.Player` y `Ambient.App`) que cambian solos con el tema y la portada: no crees un pincel con un color fijo.
- No se reemplazan los recursos de un botón que ya está en pantalla: WinUI cierra la app.
- Nada espera en el hilo de la interfaz. Los datos llegan con `await app.Library` y `ReadAsync` o `Watch`.
- Los textos se leen al dibujar: al cambiar el idioma se vuelve a llamar a `Build`.
- **Cómo comprobarlo:** `windows/revisar.sh` dice si compila. WinUI no corre en Linux: las capturas salen de GitHub ([cómo bajarlas](windows-pruebas.md#github)).
