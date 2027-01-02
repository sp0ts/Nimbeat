using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Texts;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>
/// Lo que se puede hacer al soltar archivos del Explorador en la ventana (<c>dropView</c>): un recuadro por opción. Agregar a la cola llega en el paso P3 y agregar la carpeta como fuente, en el
/// P5: aparecen al definir <see cref="Queue"/> y <see cref="Source"/>.
/// </summary>
internal sealed class DropZones(Hub hub)
{
    private static Scheme S => Ambient.App;
    private readonly Grid veil = new() { Visibility = Visibility.Collapsed, IsHitTestVisible = false, Background = new SolidColorBrush(Ambient.Rgb(0x140E12, .5)) };
    private readonly List<(Grid Box, Microsoft.UI.Xaml.Shapes.Rectangle Line, Action<IReadOnlyList<string>> Act)> zones = [];
    private int over = -1;

    public Action<IReadOnlyList<string>>? Queue { get; set; }
    public Action<IReadOnlyList<string>>? Source { get; set; }

    /// <summary>La capa, para ponerla encima de todo. Se vuelve a dibujar con cada idioma.</summary>
    public Grid Draw()
    {
        veil.Children.Clear();
        zones.Clear();
        var row = new Grid { ColumnSpacing = 16, Padding = new(64, 48, 64, 48), VerticalAlignment = VerticalAlignment.Center };
        void Zone(IconData icon, string title, string note, Action<IReadOnlyList<string>>? act)
        {
            if (act == null) return;
            var line = new Microsoft.UI.Xaml.Shapes.Rectangle { RadiusX = 8, RadiusY = 8, Fill = S.Sheet, Stroke = S.Field, StrokeThickness = 2, StrokeDashArray = [4, 3] };
            var (head, sub) = (Controls.Text(title, 19, 800, S.Ink, line: 26), Controls.Text(note, 13.5, 500, S.Muted));
            head.Margin = new(0, 8, 0, 0);
            head.HorizontalAlignment = sub.HorizontalAlignment = HorizontalAlignment.Center;
            var box = new Grid { Height = 260, MaxWidth = 520, Children = { line, new StackPanel { Spacing = 6, VerticalAlignment = VerticalAlignment.Center, Children = { new Glyph(icon, S.Ink, 34), head, sub } } } };
            row.ColumnDefinitions.Add(new());
            row.Children.Add(box.At(column: zones.Count));
            zones.Add((box, line, act));
        }
        Zone(Icons.Play, Tx.drop_play, Tx.drop_play_note, paths => hub.Run(() => hub.Player.OpenAsync(paths)));
        Zone(Icons.Queue, Tx.drop_queue, Tx.drop_queue_note, Queue);
        Zone(Icons.Folder, Tx.drop_folder, Tx.drop_folder_note, Source);
        veil.Children.Add(row);
        return veil;
    }

    public void Show(Point at)
    {
        veil.Visibility = Visibility.Visible;
        over = zones.FindIndex(z => z.Box.ActualWidth > 0 && z.Box.TransformToVisual(hub.Root).TransformBounds(new(0, 0, z.Box.ActualWidth, z.Box.ActualHeight)).Contains(at));
        foreach (var (i, z) in zones.Index()) (z.Line.Stroke, z.Line.StrokeDashArray) = i == over ? (S.Ink, new DoubleCollection()) : (S.Field, [4, 3]);
    }

    public void Hide() => veil.Visibility = Visibility.Collapsed;

    /// <summary>Lo de la zona bajo el puntero; fuera de ellas, reproducir.</summary>
    public Action<IReadOnlyList<string>>? Take() { Hide(); return zones.Count == 0 ? null : zones[Math.Max(0, over)].Act; }
}
