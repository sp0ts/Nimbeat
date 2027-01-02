using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Texts;
using Windows.Foundation;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// La barra de título (<c>titleBar</c>): la marca, los menús, Volver, Adelante y el buscador. El resto arrastra la ventana, y los botones de minimizar, maximizar y cerrar los dibuja
/// Windows.
/// </summary>
internal sealed partial class TitleBar : UserControl
{
    private static readonly Scheme S = Ambient.Bars;
    private readonly Hub hub;
    private readonly TextBlock name = Controls.Text("Nimbeat", 13, 700, S.Ink);
    private readonly StackPanel bar = new() { Orientation = Orientation.Horizontal, Margin = new(6, 0, 0, 0) };
    private readonly Btn all, back, forward;
    private readonly Grid left, middle;
    private readonly ColumnDefinition caption = new() { Width = new(138) };
    private readonly Finder finder;
    private MenuFlyout? open;
    private int openAt = -1;

    public TitleBar(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        Height = 44;
        name.VerticalAlignment = VerticalAlignment.Center;
        AutomationProperties.SetName(bar, Tx.menu);
        for (var i = 0; i < hub.Do.Bar.Count; i++)
        {
            var at = i;
            var b = new Btn(Controls.Text(hub.Do.Bar[i].Name, 13, 500, S.Ink), hub.Do.Bar[i].Name, () => OpenMenu(at), Role.Menu) { Height = 28, Padding = new(9, 0, 9, 0), FocusVisualMargin = new(-2) };
            // Con uno abierto, pasar el mouse por otro lo abre.
            b.PointerEntered += (_, _) => { if (open != null && openAt != at) OpenMenu(at); };
            bar.Children.Add(b.Fill(Ambient.None, S.Press, on: S.Press));
        }
        Rove.Attach(bar, Orientation.Horizontal);
        all = Controls.Icon(S, Icons.Menu, Tx.menu, () => OpenMenu(0), 28, 18, role: Role.Menu);
        left = new Grid
        {
            ColumnSpacing = 8, Padding = new(14, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center, ColumnDefinitions = { Controls.Auto(), Controls.Auto(), Controls.Auto() },
            Children = { Icons.Mark(20, S.Ink), name.At(column: 1), new Grid { Children = { bar, all } }.At(column: 2) },
        };
        (back, forward) = (Controls.Icon(S, Icons.Back, Tx.back, hub.Do.Back.Do, 28, 17), Controls.Icon(S, Icons.Chevron, Tx.forward, hub.Do.Forward.Do, 28, 17));
        finder = new(hub) { Margin = new(6, 0, 0, 0) };
        middle = new Grid { ColumnSpacing = 2, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Margin = new(16, 0, 16, 0), ColumnDefinitions = { Controls.Auto(), Controls.Auto(), Controls.Auto() }, Children = { back, forward.At(column: 1), finder.At(column: 2) } };
        var row = new Grid { ColumnDefinitions = { Controls.Auto(), Controls.Star(), caption }, Children = { left, middle.At(column: 1) } };
        Content = new Border { Child = row, Background = Ambient.TitleSurface, BorderBrush = Ambient.TitleEdge, BorderThickness = new(0, 0, 0, 1) };
        Loaded += (_, _) => { hub.Places.Changed += OnPlace; Look(); };
        Unloaded += (_, _) => hub.Places.Changed -= OnPlace;
        LayoutUpdated += (_, _) => hub.Window.SetRegions();
    }

    private void OnPlace(bool moved) => Look();
    private void Look() => (back.IsEnabled, forward.IsEnabled) = (hub.Do.Back.Works, hub.Do.Forward.Works);

    /// <summary>Lo que recibe clics; el resto de la barra mueve la ventana.</summary>
    public IEnumerable<FrameworkElement> Clickable => [bar.Visibility == Visibility.Visible ? bar : all, back, forward, finder];

    /// <summary>En una ventana angosta, los cuatro menús van en un botón.</summary>
    public void Fit(double width)
    {
        var wide = width >= 1100;
        name.Visibility = bar.Visibility = wide ? Visibility.Visible : Visibility.Collapsed;
        all.Visibility = wide ? Visibility.Collapsed : Visibility.Visible;
        left.Measure(new(double.PositiveInfinity, 44));
        var room = width - left.DesiredSize.Width - caption.Width.Value - 32 - 2 * 28 - 10;
        finder.Width = Math.Clamp(room, 120, width >= 1500 ? 460 : 400);
    }

    /// <summary>El ancho de los botones de la ventana, que dice Windows.</summary>
    public void Leave(double right) { if (right > 0) caption.Width = new(right); }

    /// <summary>F10: abre los menús. Con uno abierto, las flechas pasan al de al lado.</summary>
    public void OpenMenus() => OpenMenu(0);

    public void OpenMenu(int at)
    {
        var menus = hub.Do.Bar;
        open?.Hide();
        if (bar.Visibility == Visibility.Collapsed)
        {
            Menus.Show(all, [.. menus.Select(m => new MenuEntry(m.Name, m.Icon) { Children = m.Entries() })]);
            return;
        }
        var b = (Btn)bar.Children[at];
        var menu = Menus.Build(menus[at].Entries());
        menu.Placement = Microsoft.UI.Xaml.Controls.Primitives.FlyoutPlacementMode.BottomEdgeAlignedLeft;
        menu.OverlayInputPassThroughElement = bar;
        foreach (var item in menu.Items)
            item.KeyDown += (_, e) =>
            {
                if (e.Key is not (VirtualKey.Left or VirtualKey.Right) || e.Key == VirtualKey.Right && item is MenuFlyoutSubItem) return;
                e.Handled = true;
                OpenMenu((at + (e.Key == VirtualKey.Right ? 1 : menus.Count - 1)) % menus.Count);
            };
        (open, openAt, b.On) = (menu, at, true);
        menu.Closed += (_, _) => { b.On = false; if (open == menu) (open, openAt) = (null, -1); };
        menu.ShowAt(b);
    }

    /// <summary>Ctrl + F: lleva el teclado al buscador.</summary>
    public void Find() => finder.Open();
    /// <summary>Busca un texto, o cierra el buscador: el recorrido automático.</summary>
    public Task Search(string? text) { if (text == null) { finder.Close(); return Task.CompletedTask; } return finder.ShowAsync(text); }
}
