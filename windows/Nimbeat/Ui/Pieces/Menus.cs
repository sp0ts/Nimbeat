using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>Una línea de un menú: una orden, un submenú, un título o una separación.</summary>
/// <param name="Text">Lo que dice.</param>
internal sealed record MenuEntry(string Text, IconData? Icon = null, Action? Do = null)
{
    public string Sub { get; init; } = "";
    public string Keys { get; init; } = "";
    /// <summary>Encendida o no; null si no es de encender.</summary>
    public bool? On { get; init; }
    public bool Enabled { get; init; } = true;
    public bool Danger { get; init; }
    /// <summary>En vez del ícono: la portada de una playlist, el punto de una fuente.</summary>
    public UIElement? Art { get; init; }
    /// <summary>Lo del submenú. Una línea null no va.</summary>
    public IReadOnlyList<MenuEntry?>? Children { get; init; }
    internal bool Title { get; init; }
    internal bool Line { get; init; }

    public static readonly MenuEntry Separator = new("") { Line = true };
    public static MenuEntry Head(string text) => new(text) { Title = true };
    /// <summary>Una cabecera dibujada, como la canción de la que es el menú.</summary>
    public static MenuEntry Top(UIElement art) => new("") { Title = true, Art = art };
}

/// <summary>
/// Los menús de la app. Son los de WinUI (teclado, submenús y lector de pantalla son suyos), con el aspecto de la maqueta: el dibujo de cada línea va en su <c>Tag</c> y la
/// plantilla solo pone el fondo. Las líneas null no se muestran y las separaciones sobrantes se quitan: así un menú se arma con lo que haya.
/// </summary>
internal static class Menus
{
    private static string Template(string type) => $$"""
        <ControlTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml" TargetType="{{type}}">
          <Grid x:Name="LayoutRoot" Background="Transparent" CornerRadius="4">
            <VisualStateManager.VisualStateGroups>
              <VisualStateGroup x:Name="CommonStates">
                <VisualState x:Name="Normal"/>
                <VisualState x:Name="PointerOver"><VisualState.Setters><Setter Target="Back.Opacity" Value="1"/></VisualState.Setters></VisualState>
                <VisualState x:Name="Pressed"><VisualState.Setters><Setter Target="Back.Opacity" Value="1"/></VisualState.Setters></VisualState>
                <VisualState x:Name="SubMenuOpened"><VisualState.Setters><Setter Target="Back.Opacity" Value="1"/></VisualState.Setters></VisualState>
                <VisualState x:Name="Disabled"><VisualState.Setters><Setter Target="Body.Opacity" Value="0.45"/></VisualState.Setters></VisualState>
              </VisualStateGroup>
            </VisualStateManager.VisualStateGroups>
            <Border x:Name="Back" Background="{TemplateBinding Background}" CornerRadius="4" Opacity="0"/>
            <ContentPresenter x:Name="Body" Content="{TemplateBinding Tag}" HorizontalContentAlignment="Stretch" VerticalAlignment="Center"/>
          </Grid>
        </ControlTemplate>
        """;
    private static readonly Lazy<ControlTemplate> Item = new(() => (ControlTemplate)XamlReader.Load(Template("MenuFlyoutItem")));
    private static readonly Lazy<ControlTemplate> Check = new(() => (ControlTemplate)XamlReader.Load(Template("ToggleMenuFlyoutItem")));
    private static readonly Lazy<ControlTemplate> Sub = new(() => (ControlTemplate)XamlReader.Load(Template("MenuFlyoutSubItem")));
    private static readonly Lazy<ControlTemplate> Fixed = new(() => (ControlTemplate)XamlReader.Load("""
        <ControlTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" TargetType="MenuFlyoutSeparator"><ContentPresenter Content="{TemplateBinding Tag}" HorizontalContentAlignment="Stretch"/></ControlTemplate>
        """));
    private static Scheme S => Ambient.App;

    /// <summary>El menú abierto ahora, o null.</summary>
    public static MenuFlyout? Open { get; private set; }

    /// <summary>Abre un menú junto a un botón: hacia la derecha o, si está en la mitad derecha de la ventana, hacia la izquierda.</summary>
    public static MenuFlyout Show(FrameworkElement by, IReadOnlyList<MenuEntry?> entries)
    {
        var menu = Build(entries);
        menu.Placement = Floating.Side(by);
        menu.ShowAt(by);
        return menu;
    }

    /// <summary>Abre un menú donde se hizo clic derecho o, si se pidió con el teclado, junto a <paramref name="by"/>.</summary>
    public static MenuFlyout ShowAt(FrameworkElement by, Point? at, IReadOnlyList<MenuEntry?> entries)
    {
        var menu = Build(entries);
        // Se ancla en un punto de la ventana y no en la fila, que se puede volver a usar mientras el menú está abierto. Y es un elemento, no una posición: con una posición
        // WinUI abre el menú en una ventana aparte, donde el acrílico no tiene qué desenfocar.
        var root = (Grid)by.XamlRoot.Content;
        var point = by.TransformToVisual(root).TransformPoint(at ?? new Point(Math.Min(60, by.ActualWidth / 2), by.ActualHeight));
        var anchor = new Border { Width = 1, Height = 1, Margin = new(point.X, Math.Max(0, point.Y - 5), 0, 0), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, IsHitTestVisible = false };
        root.Children.Add(anchor);
        menu.Closed += (_, _) => root.Children.Remove(anchor);
        root.UpdateLayout();
        menu.Placement = FlyoutPlacementMode.BottomEdgeAlignedLeft;
        menu.ShowAt(anchor);
        return menu;
    }

    public static MenuFlyout Build(IReadOnlyList<MenuEntry?> entries)
    {
        var style = new Style(typeof(MenuFlyoutPresenter));
        foreach (var (what, value) in new (DependencyProperty, object)[]
        {
            (Control.BackgroundProperty, Controls.Float), (Control.BorderBrushProperty, S.Line), (Control.BorderThicknessProperty, new Thickness(1)),
            (Control.PaddingProperty, new Thickness(4)), (Control.CornerRadiusProperty, new CornerRadius(8)), (FrameworkElement.MinWidthProperty, 240.0), (FrameworkElement.MaxWidthProperty, 340.0),
        }) style.Setters.Add(new Setter(what, value));
        var menu = new MenuFlyout { MenuFlyoutPresenterStyle = style, ShouldConstrainToRootBounds = true, AreOpenCloseAnimationsEnabled = Motion.On };
        menu.Opened += (_, _) => Open = menu;
        menu.Closed += (_, _) => { if (Open == menu) Open = null; };
        foreach (var item in Items(entries)) menu.Items.Add(item);
        return menu;
    }

    private static List<MenuFlyoutItemBase> Items(IReadOnlyList<MenuEntry?> entries)
    {
        var made = new List<MenuFlyoutItemBase>();
        var line = false;
        foreach (var e in entries)
        {
            if (e == null) continue;
            if (e.Line) { line = made.Count > 0; continue; }
            if (line) made.Add(Still(new Microsoft.UI.Xaml.Shapes.Rectangle { Height = 1, Fill = S.Line, Margin = new(0, 4, 0, 4) }));
            line = false;
            made.Add(Of(e));
        }
        return made;
    }

    private static MenuFlyoutSeparator Still(UIElement drawn) => new() { Template = Fixed.Value, Tag = drawn, IsTabStop = false };

    private static MenuFlyoutItemBase Of(MenuEntry e)
    {
        if (e.Title)
        {
            if (e.Art is { } art) return Still(new Border { Child = art, Padding = new(8, 6, 8, 10), Margin = new(0, 0, 0, 5), BorderBrush = S.Line, BorderThickness = new(0, 0, 0, 1) });
            var head = Controls.Text(e.Text, 12.5, 700, S.Muted);
            head.Margin = new(10, 6, 10, 3);
            return Still(head);
        }
        if (e.Children is { } children)
        {
            var sub = new MenuFlyoutSubItem { Text = e.Text, Template = Sub.Value, Tag = Draw(e), IsEnabled = e.Enabled };
            foreach (var c in Items(children)) sub.Items.Add(c);
            return Finish(sub, e);
        }
        var item = e.On is { } on ? new ToggleMenuFlyoutItem { IsChecked = on, Template = Check.Value } : new MenuFlyoutItem { Template = Item.Value };
        (item.Text, item.Tag, item.IsEnabled) = (e.Text, Draw(e), e.Enabled);
        item.Click += (_, _) => e.Do?.Invoke();
        if (e.Keys.Length > 0) AutomationProperties.SetAcceleratorKey(item, e.Keys);
        if (e.Sub.Length > 0) AutomationProperties.SetHelpText(item, e.Sub);
        return Finish(item, e);
    }

    private static MenuFlyoutItemBase Finish(Control item, MenuEntry e)
    {
        (item.Background, item.MinHeight, item.Padding) = (S.Press, 0, new(0));
        Controls.FocusRing(item, S.Ink);
        item.FocusVisualMargin = new(1);
        AutomationProperties.SetName(item, e.Text);
        return (MenuFlyoutItemBase)item;
    }

    private static Grid Draw(MenuEntry e)
    {
        var ink = e.Danger ? S.Bad : S.Ink;
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text(e.Text, 13.5, 500, ink, line: 19) } };
        if (e.Sub.Length > 0) texts.Children.Add(Controls.Text(e.Sub, 12, 500, S.Muted, TextWrapping.Wrap, 15));
        var g = new Grid
        {
            MinHeight = Metrics.H(32), Padding = new(10, 4, 10, 4), ColumnSpacing = 11,
        };
        void Put(FrameworkElement what, ColumnDefinition width) { g.ColumnDefinitions.Add(width); g.Children.Add(what.At(column: g.ColumnDefinitions.Count - 1)); }
        if (e.Icon != null) Put(new Glyph(e.Icon, ink, 17), Controls.Auto());
        else if (e.Art is FrameworkElement art) { art.VerticalAlignment = VerticalAlignment.Center; Put(art, Controls.Auto()); }
        Put(texts, Controls.Star());
        if (e.Keys.Length > 0)
        {
            var keys = Controls.Text(e.Keys, 12, 500, S.Muted);
            (keys.VerticalAlignment, keys.Margin) = (VerticalAlignment.Center, new(14, 0, 0, 0));
            Put(keys, Controls.Auto());
        }
        if (e.Children != null) Put(new Glyph(Icons.Chevron, S.Ink, 14), Controls.Auto());
        else if (e.On == true) Put(new Glyph(Icons.Check, S.Ink, 16), Controls.Auto());
        AutomationProperties.SetAccessibilityView(g, AccessibilityView.Raw);
        return g;
    }
}
