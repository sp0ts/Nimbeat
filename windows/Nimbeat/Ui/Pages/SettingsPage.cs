using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Una página de Ajustes (<c>settingsPage</c>): las secciones a la izquierda y el detalle a la derecha. Cada una hereda de aquí, dice a qué sección pertenece y arma lo suyo con
/// <see cref="Show"/>. Una sección aparece en la lista cuando existe su pantalla. El buscador y el perfil llegan en el paso P12.
/// </summary>
internal abstract partial class SettingsPage : Page
{
    /// <summary>La pantalla que abre cada sección, en orden.</summary>
    private static readonly (string Page, IconData Icon, Func<string> Title)[] Sections =
    [
        ("tu", Icons.Gear, () => Tx.settings_general), ("ajustes-reproduccion", Icons.Play, () => Tx.settings_playback), ("salidas", Icons.Sliders, () => Tx.settings_sound), ("ajustes-biblioteca", Icons.Library, () => Tx.settings_library),
        ("ajustes-almacenamiento", Icons.Drive, () => Tx.settings_storage), ("ajustes-letras", Icons.Lyrics, () => Tx.settings_lyrics), ("ajustes-apariencia", Icons.Palette, () => Tx.settings_look),
        ("ajustes-windows", Icons.Windows, () => Tx.settings_windows), ("ajustes-avanzado", Icons.Wrench, () => Tx.settings_advanced), ("ajustes-acerca", Icons.Info, () => Tx.settings_about),
    ];
    /// <summary>La que abre «Ajustes»: General, cuando exista.</summary>
    public static string First => Sections.First(s => Pages.Has(s.Page)).Page;
    /// <summary>Cómo se llama una sección.</summary>
    protected static string TitleOf(string section) => Sections.First(s => s.Page == section).Title();

    private readonly Grid detail = new();

    /// <param name="section">La sección marcada, por el nombre de su pantalla.</param>
    protected SettingsPage(Hub hub, Place place, string section) : base(hub, place)
    {
        var list = new StackPanel();
        foreach (var (page, icon, title) in Sections)
        {
            if (!Pages.Has(page)) continue;
            var b = SideMenu.Line(new Glyph(icon, S.Muted, 16), title(), () => hub.Go(page), slim: false, null, 30);
            SideMenu.Mark(b, page == section);
            list.Children.Add(b);
        }
        Rove.Attach(list, Orientation.Vertical);
        AutomationProperties.SetName(list, Tx.settings);
        var head = Controls.Text(Tx.settings, 15, 700, S.Ink, line: 22);
        head.Margin = new(8, 0, 0, 8);
        AutomationProperties.SetHeadingLevel(head, AutomationHeadingLevel.Level2);
        var side = new ScrollViewer { Content = new StackPanel { Padding = new(10, 14, 8, 10), Children = { head, list } }, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = false };
        Content = new Grid
        {
            ColumnDefinitions = { new() { Width = new(218) }, Controls.Star() },
            Children = { new Border { Child = side, BorderBrush = S.Edge, BorderThickness = new(0, 0, 1, 0) }, detail.At(column: 1) },
        };
    }

    /// <summary>De una sección a otra, solo se mueve el detalle.</summary>
    public override FrameworkElement Entering(Page? from) => from is SettingsPage ? detail : this;

    /// <summary>Pone el detalle: el camino de vuelta, el título y lo demás, uno debajo del otro.</summary>
    /// <param name="right">A la derecha del título: un interruptor, unos botones.</param>
    /// <param name="parent">De qué pantalla cuelga, si no es una sección.</param>
    protected void Show(string title, string sub, UIElement? right, (string Page, string Title)? parent, params ReadOnlySpan<FrameworkElement?> parts)
    {
        var column = new StackPanel { Padding = new(20, 14, 20, 26) };
        if (parent is { } p && Crumbs(title, p.Page, p.Title) is { } crumbs) column.Children.Add(crumbs);
        var head = Controls.Head(S, Controls.Title(title, S), sub.Length == 0 ? null : Controls.Text(sub, 13, 500, S.Muted, TextWrapping.Wrap, 18), right);
        column.Children.Add(head);
        foreach (var x in parts) if (x != null) column.Children.Add(x);
        // Un título o un grupo ya traen su espacio arriba.
        head.Margin = new(0, 0, 0, column.Children.SkipWhile(x => x != head).Skip(1).FirstOrDefault() is { } first && Spaced(first) ? 0 : 8);
        // Hasta 940 de ancho y pegado a la izquierda. Lo limita la columna: con MaxWidth en el contenido, el ScrollViewer lo corre y lo corta.
        detail.Children.Clear();
        detail.Children.Add(Scroll(new Grid { Children = { column }, ColumnDefinitions = { new() { MaxWidth = 940 } } }));
    }

    private static bool Spaced(UIElement e) => e is Live { Content: UIElement inner } ? Spaced(inner) : e is StackPanel { Margin.Top: 0, Children: [UIElement one, ..] } ? Spaced(one) : e is FrameworkElement { Margin.Top: > 0 };

    protected override Task LoadAsync() => Task.CompletedTask;

    // ------------------------------------------------------------- piezas de Ajustes

    /// <summary>Un grupo de filas con su título. Las que son null no van; sin ninguna, no hay grupo.</summary>
    protected static StackPanel? Group(string title, params ReadOnlySpan<FrameworkElement?> rows)
    {
        var any = false;
        foreach (var r in rows) any |= r != null;
        if (!any) return null;
        var box = new StackPanel();
        if (title.Length > 0) box.Children.Add(Controls.Label(title, S, 14, 6)); else box.Margin = new(0, 10, 0, 0);
        box.Children.Add(Rows.Group(S, rows));
        return box;
    }

    /// <summary>Una nota al pie de un grupo (<c>.foot</c>).</summary>
    protected static TextBlock Foot(string text) { var t = Controls.Text(text, 13, 500, S.Muted, TextWrapping.Wrap, 19); t.Margin = new(0, 14, 0, 0); return t; }

    /// <summary>Un trozo que sigue a lo que cambia.</summary>
    protected Live Follow(Func<string> key, Func<FrameworkElement?> draw) => new(Hub, key, draw);

    /// <summary>Un texto corto a la derecha de una fila.</summary>
    protected static TextBlock Value(string text) { var t = Controls.Text(text, 13, 600, S.Ink); t.VerticalAlignment = VerticalAlignment.Center; return t; }
}
