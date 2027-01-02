using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;

namespace Nimbeat.Ui;

/// <summary>Una columna de <see cref="ColumnList"/>: su título, su ancho (con <c>GridUnitType.Star</c>, su parte de lo que sobra) y si va a la derecha.</summary>
internal sealed record ListColumn(string Title, GridLength Width, bool Right = false, double Min = 0);

/// <summary>Una fila: sus celdas y, si se toca, qué hace y qué menú trae.</summary>
internal sealed record ListRow(string Name, params UIElement[] Cells)
{
    public Action? Open { get; init; }
    public Func<IReadOnlyList<MenuEntry?>>? Menu { get; init; }
}

/// <summary>
/// Las listas en columnas que no son de canciones (<c>columns</c> en la maqueta): playlists, descargas, carpetas, fuentes, licencias. Para listas cortas: todas sus filas existen. Las
/// largas van con <see cref="Tiles"/> o <see cref="SongTable"/>.
/// </summary>
internal static class ColumnList
{
    private static Scheme S => Ambient.App;

    /// <summary>El texto de una celda: gris, o de tinta si es lo principal de la fila.</summary>
    public static TextBlock Cell(string text, bool main = false)
    {
        var t = Controls.Text(text, main ? 13.5 : 13, main ? 600 : 500, main ? S.Ink : S.Muted);
        t.VerticalAlignment = VerticalAlignment.Center;
        return t;
    }

    public static StackPanel Make(string label, IReadOnlyList<ListColumn> columns, IReadOnlyList<ListRow> rows, bool heads = true, double height = 34)
    {
        var box = new StackPanel { Margin = new(-8, 0, -8, 0) };
        AutomationProperties.SetName(box, label);
        if (heads)
        {
            var head = Line(columns, [.. columns.Select(c => (UIElement)Head(c.Title))], 32);
            box.Children.Add(new Border { Child = head, BorderBrush = S.Edge, BorderThickness = new(0, 0, 0, 1), Margin = new(0, 0, 0, 3) });
        }
        foreach (var r in rows)
        {
            var line = Line(columns, r.Cells, height);
            FrameworkElement row;
            if (r.Open is { } open)
            {
                var b = Rows.Wide(new Btn(line, r.Name, open, Role.Row) { MinHeight = 0 }, S);
                if (r.Menu is { } menu) b.ContextRequested += (_, e) => { e.Handled = true; Menus.ShowAt(b, e.TryGetPosition(b, out var p) ? p : null, menu()); };
                row = b;
            }
            else
            {
                var b = new Border { Child = line, CornerRadius = new(4), Background = Ambient.None };
                b.PointerEntered += (_, _) => b.Background = S.Chip;
                b.PointerExited += (_, _) => b.Background = Ambient.None;
                AutomationProperties.SetName(b, r.Name);
                row = b;
            }
            box.Children.Add(row);
        }
        return Rove.Attach(box, Orientation.Vertical);
    }

    private static TextBlock Head(string title) { var t = Controls.Text(title, 12.5, 600, S.Muted); t.VerticalAlignment = VerticalAlignment.Center; return t; }

    private static Grid Line(IReadOnlyList<ListColumn> columns, UIElement[] cells, double height)
    {
        var g = new Grid { Height = Metrics.H(height), Padding = new(8, 0, 8, 0), ColumnSpacing = 12 };
        for (var i = 0; i < columns.Count; i++)
        {
            g.ColumnDefinitions.Add(new() { Width = columns[i].Width, MinWidth = columns[i].Min });
            if (i >= cells.Length || cells[i] is not FrameworkElement cell) continue;
            if (columns[i].Right) cell.HorizontalAlignment = HorizontalAlignment.Right;
            g.Children.Add(cell.At(column: i));
        }
        return g;
    }
}
