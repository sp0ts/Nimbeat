using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// Una fila o columna de botones como una sola parada de Tab: con las flechas, Inicio y Fin se llega al resto (<c>rove</c>). Las tablas y las cuadrículas
/// tienen la suya, porque no todas sus filas existen.
/// </summary>
internal static class Rove
{
    /// <param name="select">Llegar a uno lo elige: pestañas y pocas opciones.</param>
    public static T Attach<T>(T box, Orientation way, bool select = false) where T : Panel
    {
        box.Loaded += (_, _) => Settle(box);
        box.GotFocus += (_, e) => { if (Of(box).Find(b => ReferenceEquals(b, e.OriginalSource)) is { } b) Only(box, b); };
        box.AddHandler(UIElement.PointerPressedEvent, new PointerEventHandler((_, e) =>
        {
            if (Of(box).Find(b => e.OriginalSource is DependencyObject d && Within(d, b)) is { } b) { Only(box, b); b.Focus(FocusState.Pointer); }
        }), handledEventsToo: true);
        box.KeyDown += (_, e) =>
        {
            var all = Of(box);
            var at = all.FindIndex(b => b.FocusState != FocusState.Unfocused);
            if (at < 0) return;
            var (next, previous) = way == Orientation.Vertical ? (VirtualKey.Down, VirtualKey.Up) : (VirtualKey.Right, VirtualKey.Left);
            var to = e.Key == next ? at + 1 : e.Key == previous ? at - 1 : e.Key == VirtualKey.Home ? 0 : e.Key == VirtualKey.End ? all.Count - 1 : -2;
            if (to == -2 || Keys.Alt || Keys.Ctrl) return;
            e.Handled = true;
            to = Math.Clamp(to, 0, all.Count - 1);
            if (to == at) return;
            Only(box, all[to]);   // solo lo que está en el recorrido de Tab puede recibir el foco
            all[to].Focus(FocusState.Keyboard);
            all[to].StartBringIntoView();
            if (select && !all[to].On) all[to].Press();
        };
        return box;
    }

    /// <summary>
    /// Lleva el foco a algo que quizás todavía no existe: una fila a la que recién se desplazó la lista. Prueba ahora y, si no se puede, cada vez que la pantalla se vuelve a acomodar.
    /// </summary>
    /// <param name="land">Devuelve si ya lo logró, o si ya no hace falta.</param>
    public static void Land(FrameworkElement host, Func<bool> land)
    {
        if (land()) return;
        var left = 40;
        void Again(object? sender, object e) { if (left-- == 0 || land()) host.LayoutUpdated -= Again; }
        host.LayoutUpdated += Again;
        host.InvalidateMeasure();
    }

    /// <summary>Después de agregar o quitar botones, o de cambiar cuál está elegido.</summary>
    public static void Settle(Panel box)
    {
        var all = Of(box);
        if ((all.Find(b => b.FocusState != FocusState.Unfocused) ?? all.Find(b => b.On) ?? all.FirstOrDefault()) is { } active) Only(box, active);
    }

    private static bool Within(DependencyObject e, DependencyObject box) { for (var x = e; x != null; x = VisualTreeHelper.GetParent(x)) if (x == box) return true; return false; }
    private static void Only(Panel box, Btn active) { foreach (var b in Of(box)) b.IsTabStop = b == active; }

    private static List<Btn> Of(DependencyObject box)
    {
        var found = new List<Btn>();
        void Walk(DependencyObject e)
        {
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(e); i++)
            {
                var c = VisualTreeHelper.GetChild(e, i);
                if (c is Btn b) { if (!b.Alone && b.IsEnabled && b.Visibility == Visibility.Visible) found.Add(b); }
                else if (c is not UIElement { Visibility: Visibility.Collapsed }) Walk(c);
            }
        }
        Walk(box);
        return found;
    }
}

/// <summary>Las teclas que se mantienen presionadas ahora.</summary>
internal static class Keys
{
    public static bool Ctrl => Down(VirtualKey.Control);
    public static bool Shift => Down(VirtualKey.Shift);
    public static bool Alt => Down(VirtualKey.Menu);
    private static bool Down(VirtualKey key) => (Microsoft.UI.Input.InputKeyboardSource.GetKeyStateForCurrentThread(key) & Windows.UI.Core.CoreVirtualKeyStates.Down) != 0;
}
