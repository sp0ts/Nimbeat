using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Diagnostics;
using Nimbeat.Navigation;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// Una pantalla de la app. Se crea cada vez que se llega a ella, también al volver: lo que tiene que quedar igual (desplazamiento, filtros, selección y foco) se guarda en su
/// lugar del historial. Cada una se agrega con una línea en <see cref="Pages"/>.
/// </summary>
internal abstract partial class Page : UserControl
{
    protected static readonly Scheme S = Ambient.App;
    private readonly List<(string Key, IRemembers What)> kept = [];
    private readonly TaskCompletionSource ready = new();
    private ScrollViewer? scroller;
    private bool restored;

    protected Page(Hub hub, Place place)
    {
        (Hub, Place) = (hub, place);
        IsTabStop = false;
        Loaded += async (_, _) =>
        {
            try { await LoadAsync(); if (!restored) Restore(); }
            catch (Exception e)
            {
                var code = Log.Error(Area.Interface, $"No se pudo mostrar la pantalla {place.Page}", e);
                Content = new ScrollViewer { Content = Controls.Empty(S, Tx.page_failed, Tx.error_code(code), null, Controls.Second(S, Icons.Refresh, Tx.retry, () => hub.Window.Frame.Reopen())) };
            }
            finally { ready.TrySetResult(); }
        };
    }

    protected Hub Hub { get; }
    public Place Place { get; }
    /// <summary>Termina cuando la pantalla ya muestra sus datos.</summary>
    public Task Ready => ready.Task;
    /// <summary>Lo que se ve, contado, para la barra de estado: «4.028 canciones». Vacío si no hay nada que contar.</summary>
    public string Count { get; private set; } = "";
    public event Action? CountChanged;
    protected void Say(string count) { Count = count; CountChanged?.Invoke(); }

    /// <summary>Lee lo que muestra y lo dibuja. Lo que falle se ve en la pantalla, con su código.</summary>
    protected abstract Task LoadAsync();

    // ------------------------------------------------------------- recordar

    /// <summary>Lo que se desplaza en esta pantalla: vuelve a donde estaba.</summary>
    protected ScrollViewer Scroll(UIElement content)
    {
        scroller = new ScrollViewer { Content = content, HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, IsTabStop = true, UseSystemFocusVisuals = false };
        return scroller;
    }

    public double ScrollOffset => scroller?.VerticalOffset ?? 0;

    /// <summary>Una pieza que guarda lo suyo: una tabla, una cuadrícula.</summary>
    protected T Keep<T>(string key, T piece) where T : IRemembers { kept.RemoveAll(k => k.Key == key); kept.Add((key, piece)); return piece; }

    /// <summary>Un dato propio de la pantalla (su filtro, su pestaña) que se recuerda en el historial.</summary>
    protected T Recall<T>(string key, T otherwise) => Place.Memory.TryGetValue(key, out var v) && v is T t ? t : otherwise;
    protected void Remember(string key, object value) => Place.Memory[key] = value;

    /// <summary>Al salir: guarda cómo está.</summary>
    public virtual void Save()
    {
        if (!ready.Task.IsCompleted) return;   // todavía no mostraba nada: queda lo que ya recordaba
        if (scroller != null) Place.Memory["scroll"] = scroller.VerticalOffset;
        foreach (var (key, what) in kept) Place.Memory["+" + key] = what.Save();
        Place.Memory.Remove("focus");
        if (FocusPath() is { } path) Place.Memory["focus"] = path;
    }

    private void Restore()
    {
        restored = true;
        UpdateLayout();
        if (Recall("scroll", 0.0) is > 0 and var y) { scroller?.ChangeView(null, y, null, disableAnimation: true); UpdateLayout(); }
        foreach (var (key, what) in kept) if (Place.Memory.TryGetValue("+" + key, out var saved)) what.Restore(saved);
        if (Recall<int[]?>("focus", null) is { } path && Walk(path) is Control c) c.Focus(FocusState.Programmatic);
    }

    // El foco se recuerda por su camino en la pantalla, que al volver se dibuja igual. El de una tabla lo recuerda ella.
    private int[]? FocusPath()
    {
        var path = new List<int>();
        for (var x = XamlRoot == null ? null : FocusManager.GetFocusedElement(XamlRoot) as DependencyObject; x != null; )
        {
            if (x == this) { path.Reverse(); return [.. path]; }
            if (x is IRemembers) return null;
            var up = VisualTreeHelper.GetParent(x);
            if (up == null) return null;
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(up); i++) if (VisualTreeHelper.GetChild(up, i) == x) { path.Add(i); break; }
            x = up;
        }
        return null;
    }

    private DependencyObject? Walk(int[] path)
    {
        DependencyObject x = this;
        foreach (var i in path) { if (i >= VisualTreeHelper.GetChildrenCount(x)) return null; x = VisualTreeHelper.GetChild(x, i); }
        return x;
    }

    /// <summary>Al llegar, el teclado sigue en la pantalla.</summary>
    public void TakeFocus() { if (scroller != null) scroller.Focus(FocusState.Programmatic); else if (FocusManager.FindFirstFocusableElement(this) is Control c) c.Focus(FocusState.Programmatic); }

    // ------------------------------------------------------------- piezas de las pantallas

    /// <summary>El camino de vuelta de una pantalla que está dentro de otra (<c>crumbs</c>).</summary>
    protected StackPanel? Crumbs(string title, string page, string name, string id = "")
    {
        if (!Pages.Has(page)) return null;
        var here = Controls.Text(title, 13, 600, S.Ink);
        here.VerticalAlignment = VerticalAlignment.Center;
        var row = Controls.Row(6, Controls.Link(S, name, () => Hub.Go(page, id), size: 13, weight: 500, ink: S.Muted), new Glyph(Icons.Chevron, S.Muted, 14), here);
        (row.Margin, row.MinHeight) = (new(0, 0, 0, 10), 28);
        AutomationProperties.SetName(row, title);
        return row;
    }
}
