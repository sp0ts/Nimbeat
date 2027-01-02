using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Nimbeat.Data;
using Nimbeat.Texts;
using Windows.Foundation;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// El marco: barra de título, menú lateral, pantalla, panel Sonando, reproductor y barra de estado (<c>marco.js</c>). Acomoda sus partes según el ancho; lo que la persona eligió
/// (el panel, el menú angosto) manda sobre el ancho. Se vuelve a crear al cambiar el idioma.
/// </summary>
internal sealed partial class FrameView : UserControl
{
    private const double WideFrom = 1100, BigFrom = 1500;
    private static readonly Scheme S = Ambient.App;
    private readonly Hub hub;
    private readonly Grid root = new();
    private readonly ColumnDefinition side = new(), panelSpace = new();
    private readonly RowDefinition foot = new() { Height = GridLength.Auto };
    private readonly Grid stage = new(), cover = new() { Visibility = Visibility.Collapsed };
    private readonly Border dock = new() { HorizontalAlignment = HorizontalAlignment.Right };
    private readonly Border outside = new() { Background = Ambient.None, Visibility = Visibility.Collapsed };
    private readonly Canvas ghosts = new() { IsHitTestVisible = false };
    private readonly SideMenu menu;
    private readonly PlayerBar player;
    private readonly StatusBar status;
    public StatusBar Status => status;
    private readonly NowPanel now;
    private Control? before;          // dónde estaba el foco al abrir el panel encima de la página
    private bool panelFloats;         // se abrió encima en una ventana angosta; se olvida al ir a otro lugar

    public FrameView(Hub hub)
    {
        this.hub = hub;
        IsTabStop = false;
        Title = new(hub);
        (menu, player, status, now) = (new(hub), new(hub), new(hub), new(hub));
        foreach (var h in new[] { new RowDefinition { Height = new(44) }, new RowDefinition(), foot }) root.RowDefinitions.Add(h);
        foreach (var w in new[] { side, new ColumnDefinition(), panelSpace }) root.ColumnDefinitions.Add(w);

        var mesh = new MeshBackground(player: false);
        Grid.SetRowSpan(mesh, 3); Grid.SetColumnSpan(mesh, 3);
        Grid.SetColumnSpan(Title, 3);
        Grid.SetColumnSpan(cover, 3); Grid.SetRowSpan(cover, 3);
        var bottom = new StackPanel { Children = { player, status } };
        Grid.SetColumnSpan(bottom, 3);
        Grid.SetColumnSpan(dock, 2);
        Grid.SetColumnSpan(outside, 3);
        Grid.SetRowSpan(ghosts, 3); Grid.SetColumnSpan(ghosts, 3);
        dock.Child = now;
        foreach (var e in new UIElement[] { mesh, menu.At(row: 1), stage.At(row: 1, column: 1), outside.At(row: 1), dock.At(row: 1, column: 1), cover, Title, bottom.At(row: 2), ghosts }) root.Children.Add(e);
        Content = root;

        outside.PointerPressed += (_, e) => { e.Handled = true; TogglePanel(); };
        SizeChanged += (_, _) => Arrange();
        Loaded += (_, _) =>
        {
            hub.Places.Changed += OnPlace; hub.Places.Leaving += Leave; hub.Player.SongChanged += Arrange;
            hub.Settings.StatusBar.Changed += Arrange; hub.Settings.SideMenu.Changed += Arrange; hub.Settings.NowPanel.Changed += Arrange;
            hub.Settings.CompactRows.Changed += Reopen;
            Arrange();
            OnPlace(true);
        };
        Unloaded += (_, _) =>
        {
            hub.Places.Changed -= OnPlace; hub.Places.Leaving -= Leave; hub.Player.SongChanged -= Arrange;
            hub.Settings.StatusBar.Changed -= Arrange; hub.Settings.SideMenu.Changed -= Arrange; hub.Settings.NowPanel.Changed -= Arrange;
            hub.Settings.CompactRows.Changed -= Reopen;
        };
    }

    public TitleBar Title { get; }
    /// <summary>La pantalla que se ve.</summary>
    public Page? Page { get; private set; }
    public double FootHeight => foot.ActualHeight;

    // ------------------------------------------------------------- medidas

    private bool Wide => ActualWidth >= WideFrom;
    /// <summary>El menú lateral solo con íconos.</summary>
    public bool Slim => hub.Settings.SideMenu.Value is { Length: > 0 } chosen ? chosen == "slim" : !Wide;
    public bool PanelOpen => hub.Player.Current != null && (!Wide ? panelFloats : hub.Settings.NowPanel.Value is { Length: > 0 } chosen ? chosen == "open" : ActualWidth >= (InSettings ? BigFrom : WideFrom));
    /// <summary>Ajustes tiene su propia lista al lado: ahí el panel pide más ancho.</summary>
    private bool InSettings => hub.Places.Here.Page is "tu" or "diagnostico" or "licencias" or "salidas" or "salida" or "ecualizador" or "autoeq" || hub.Places.Here.Page.StartsWith("ajustes", StringComparison.Ordinal);
    private bool PanelOnTop => PanelOpen && !Wide;

    public void ToggleSlim() => hub.Settings.SideMenu.Value = Slim ? "wide" : "slim";
    public void TogglePanel()
    {
        if (Wide) { hub.Settings.NowPanel.Value = PanelOpen ? "closed" : "open"; } else { panelFloats = !PanelOpen; Arrange(); }
    }
    /// <summary>Abre el panel en una de sus pestañas: «cola», «letra» o «ruta».</summary>
    public void ShowPanel(string tab)
    {
        hub.Settings.NowTab.Value = tab;
        if (!PanelOpen) TogglePanel();
    }

    private void Arrange()
    {
        if (ActualWidth <= 0) return;
        if (Wide) panelFloats = false;
        var open = PanelOpen;
        var wide = ActualWidth >= BigFrom ? 340.0 : 300;
        side.Width = new(Slim ? 52 : 216);
        menu.Slim = Slim;
        panelSpace.Width = new(open && Wide ? wide : 0);
        (dock.Width, dock.Visibility) = (wide, open ? Visibility.Visible : Visibility.Collapsed);
        now.OnTop = PanelOnTop;
        outside.Visibility = PanelOnTop ? Visibility.Visible : Visibility.Collapsed;
        status.Visibility = hub.Settings.StatusBar.Value ? Visibility.Visible : Visibility.Collapsed;
        player.Narrow = status.Narrow = !Wide;
        Title.Fit(ActualWidth);
        // Como un panel encima: al abrirse toma el foco y al cerrarse lo devuelve.
        if (PanelOnTop && before == null) { before = Focused() ?? this; hub.Later(now.TakeFocus); }
        else if (!PanelOnTop && before != null) { if (before != this) before.Focus(FocusState.Programmatic); before = null; }
        hub.Snack.Place();
        Arranged?.Invoke();
    }
    private Control? Focused() => XamlRoot == null ? null : FocusManager.GetFocusedElement(XamlRoot) as Control;
    /// <summary>Cambió el panel, el menú o el ancho.</summary>
    public event Action? Arranged;

    // ------------------------------------------------------------- pantallas

    private Navigation.Place? shown;
    private void Leave() => Page?.Save();

    private void OnPlace(bool moved)
    {
        var here = hub.Places.Here;
        if (moved && shown != null) panelFloats = false;
        if (!ReferenceEquals(here, shown) || Page == null)
        {
            var inside = shown?.Page == here.Page && here.Page is "streaming" or "carpetas" or "buscar";   // otra pestaña u otra carpeta: la misma pantalla, sin volver a entrar
            shown = here;
            Open(here, !inside);
        }
        ShowOver();
        Arrange();
    }

    private void Open(Navigation.Place here, bool enters)
    {
        // Si la persona está en el menú lateral o en una barra, el teclado se queda ahí; si no (venía de la pantalla, del buscador o de la ventana recién dibujada), sigue en la pantalla.
        var held = Focused() is not { } f || f.FocusState == FocusState.Programmatic || !(Rows.Inside<SideMenu>(f, this) || Rows.Inside<PlayerBar>(f, this) || Rows.Inside<StatusBar>(f, this) || Rows.Inside<NowPanel>(f, this) || Rows.Inside<TitleBar>(f, this) && !Rows.Inside<Finder>(f, this));
        if (Page != null) Page.CountChanged -= status.Draw;
        hub.Picked = null;
        var from = Page;
        Page = Pages.Create(hub, here);
        Page.CountChanged += status.Draw;
        stage.Children.Clear();
        stage.Children.Add(Page);
        if (enters) Motion.Enter(Page.Entering(from));
        var page = Page;
        _ = WaitAsync();
        async Task WaitAsync() { await page.Ready; if (Page == page && held && (Focused() is not { } now || !Rows.Inside<Page>(now, this))) page.TakeFocus(); }
        status.Draw();
    }

    /// <summary>Vuelve a crear la pantalla de ahora, tal como está: cambió algo que usan todas sus partes.</summary>
    public void Reopen()
    {
        if (Page == null) return;
        Page.Save();
        Open(hub.Places.Here, enters: false);
    }

    private string? over;
    private void ShowOver()
    {
        var view = hub.Places.Over;
        Ambient.UsePlayerInBars(view != null);
        menu.IsHitTestVisible = stage.IsHitTestVisible = dock.IsHitTestVisible = view == null;
        foreach (var e in new FrameworkElement[] { menu, stage, dock }) e.Opacity = view == null ? 1 : 0;
        if (view == null) { over = null; cover.Children.Clear(); cover.Visibility = Visibility.Collapsed; return; }
        if (over == view) return;
        var first = over == null;
        over = view;
        var made = NowViews.Create(hub, view);
        cover.Children.Clear();
        cover.Children.Add(new MeshBackground(player: true));
        made.Margin = new(0, 44, 0, foot.ActualHeight);
        cover.Children.Add(made);
        cover.Visibility = Visibility.Visible;
        if (first) Motion.Enter(cover, 40, 300);
    }
    /// <summary>Vuelve a dibujar Reproduciendo: dejó de sonar algo, o empezó.</summary>
    public void RefreshOver() { if (over == null) return; over = ""; ShowOver(); }

    public void OpenSound() => player.OpenSound();

    /// <summary>Esc: cierra lo que esté más arriba. Devuelve si había algo.</summary>
    public bool Escape()
    {
        if (PanelOnTop) { TogglePanel(); return true; }
        if (hub.Picked is { } picked) { picked.Clear(); return true; }
        if (hub.Places.Over != null) { hub.Do.Back.Do(); return true; }
        return false;
    }

    // ------------------------------------------------------------- llevar canciones a una playlist

    private IReadOnlyList<SongRow>? carried;
    private Border? ghost;

    /// <summary>Empieza a llevar canciones con el mouse, con su nombre al lado del puntero (<c>.ghost</c>).</summary>
    public void Carry(IReadOnlyList<SongRow> songs)
    {
        carried = songs;
        var t = Controls.Text(songs.Count == 1 ? songs[0].Title : Tx.songs_n(songs.Count), 13, 700, S.OnPrimary);
        t.MaxWidth = 260;
        ghost = new Border { Child = t, Background = S.Ink, CornerRadius = new(4), Padding = new(13, 7, 13, 7), Visibility = Visibility.Collapsed };
        ghosts.Children.Add(ghost);
    }

    public void CarryTo(Point p)
    {
        if (ghost == null) return;
        ghost.Visibility = Visibility.Visible;
        Canvas.SetLeft(ghost, p.X + 12);
        Canvas.SetTop(ghost, p.Y + 10);
        menu.Target(p);
    }

    public void EndCarry(bool released)
    {
        var (songs, list) = (carried, menu.Target(null));
        ghosts.Children.Clear();
        (carried, ghost) = (null, null);
        if (!released || songs == null || list is not { } target) return;
        if (target.ReadOnly) hub.Snack.Say(Tx.pl_readonly_title); else hub.Do.AddTo(target.Id, songs);
    }
}
