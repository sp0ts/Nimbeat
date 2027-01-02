using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Settings;

namespace Nimbeat.Ui;

/// <summary>
/// Un trozo de pantalla que sigue al reproductor, a las salidas y a los ajustes. Se vuelve a dibujar solo si cambió su clave, y el foco queda en el mismo lugar. Lo que se mueve con el
/// mouse (un volumen, un balance) se sigue solo y no va en la clave: al redibujarse se soltaría.
/// </summary>
internal sealed partial class Live : UserControl
{
    private readonly Func<string> key;
    private readonly Func<FrameworkElement?> draw;
    private string? shown;

    public Live(Hub hub, Func<string> key, Func<FrameworkElement?> draw)
    {
        (this.key, this.draw) = (key, draw);
        IsTabStop = false;
        void Changed(Setting _) { if (DispatcherQueue.HasThreadAccess) Look(); else hub.Later(Look); }
        Loaded += (_, _) => { hub.Player.Changed += Look; hub.Player.SongChanged += Look; hub.Player.Music.OutputsChanged += Look; hub.Settings.Changed += Changed; Look(); };
        Unloaded += (_, _) => { hub.Player.Changed -= Look; hub.Player.SongChanged -= Look; hub.Player.Music.OutputsChanged -= Look; hub.Settings.Changed -= Changed; };
        Look();
    }

    /// <summary>Lo mira ahora: cambió algo que no avisa nadie.</summary>
    public void Look()
    {
        var now = key();
        if (now == shown) return;
        // Con un menú abierto, su botón tiene que seguir ahí: es a donde vuelve el foco.
        if (Menus.Open is { } menu && shown != null) { menu.Closed += Again; return; }
        shown = now;
        var (path, state) = (FocusPlace.Of(this, out var s), s);
        Content = draw();
        Visibility = Content == null ? Visibility.Collapsed : Visibility.Visible;
        if (path == null) return;
        UpdateLayout();
        FocusPlace.Return(this, path, state);
    }
    private void Again(object? sender, object e) { if (sender is MenuFlyout m) m.Closed -= Again; DispatcherQueue.TryEnqueue(Look); }
}

/// <summary>Dónde está el foco dentro de algo, para devolverlo cuando se vuelve a dibujar igual.</summary>
internal static class FocusPlace
{
    /// <summary>El camino hasta lo que tiene el foco; null si no está ahí adentro, o si lo tiene algo que lo recuerda solo.</summary>
    public static int[]? Of(FrameworkElement root, out FocusState state)
    {
        state = FocusState.Unfocused;
        if (root.XamlRoot == null || FocusManager.GetFocusedElement(root.XamlRoot) is not DependencyObject x) return null;
        if (x is Control c) state = c.FocusState;
        for (var path = new List<int>(); ;)
        {
            if (x == root) { path.Reverse(); return [.. path]; }
            if (x is IRemembers || VisualTreeHelper.GetParent(x) is not { } up) return null;
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(up); i++) if (VisualTreeHelper.GetChild(up, i) == x) { path.Add(i); break; }
            x = up;
        }
    }

    public static void Return(FrameworkElement root, int[] path, FocusState state)
    {
        DependencyObject x = root;
        foreach (var i in path) { if (i >= VisualTreeHelper.GetChildrenCount(x)) return; x = VisualTreeHelper.GetChild(x, i); }
        if (x is not Control c) return;
        if (c is Btn b) b.IsTabStop = true;   // en una fila de botones, solo uno lo es
        c.Focus(state == FocusState.Unfocused ? FocusState.Programmatic : state);
    }
}
