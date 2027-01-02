using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Markup;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>
/// Las filas de Ajustes, de los paneles y de los diálogos (<c>group</c>, <c>row</c>, <c>rowGo</c>, <c>rowSeg</c>, <c>rowSwitch</c>, <c>rowPick</c> y <c>.opt</c> en la
/// maqueta), y los campos de texto.
/// </summary>
internal static class Rows
{
    /// <summary>Las filas en una caja, separadas por una línea. Las que son null no van.</summary>
    public static Border Group(Scheme s, params ReadOnlySpan<FrameworkElement?> rows)
    {
        var list = new StackPanel();
        foreach (var r in rows)
        {
            if (r == null) continue;
            list.Children.Add(list.Children.Count == 0 ? r : new Border { Child = r, BorderBrush = s.Line, BorderThickness = new(0, 1, 0, 0) });
        }
        return new Border { Child = list, Background = s.Glass, BorderBrush = s.GlassLine, BorderThickness = new(1), CornerRadius = new(8) };
    }

    /// <summary>Un grupo dentro de un diálogo: gris, porque el vidrio no se ve sobre su fondo.</summary>
    public static Border InDialog(Border group) { (group.Background, group.BorderThickness) = (Ambient.App.Chip, new(0)); return group; }

    /// <summary>Un ajuste: su nombre y su explicación a la izquierda, lo que lo cambia a la derecha.</summary>
    /// <param name="info">Lo que dice el botón «i».</param>
    public static Grid Row(Scheme s, string title, string sub, FrameworkElement? right, IconData? icon = null, string info = "")
    {
        var g = new Grid { ColumnSpacing = 12, MinHeight = Metrics.H(52), Padding = new(14, 7, 14, 7), Background = Ambient.None };
        void Put(FrameworkElement e, ColumnDefinition width) { g.ColumnDefinitions.Add(width); e.VerticalAlignment = VerticalAlignment.Center; g.Children.Add(e.At(column: g.ColumnDefinitions.Count - 1)); }
        if (icon != null) Put(new Border { Width = 32, Height = 32, CornerRadius = new(6), Background = s.Chip, Child = new Glyph(icon, s.Ink, 18) }, Controls.Auto());
        Put(Words(s, title, sub), Controls.Star());
        if (info.Length > 0) Put(InfoButton(s, title, info), Controls.Auto());
        if (right != null) Put(right, Controls.Auto());
        return g;
    }

    public static StackPanel Words(Scheme s, string title, string sub, Brush? ink = null)
    {
        var box = new StackPanel { Children = { Controls.Text(title, 13.5, 700, ink ?? s.Ink, TextWrapping.Wrap, 20) } };
        if (sub.Length > 0) box.Children.Add(Controls.Text(sub, 13, 500, s.Muted, TextWrapping.Wrap, 18));
        return box;
    }

    private static Btn InfoButton(Scheme s, string title, string info)
    {
        Btn b = null!;
        b = Controls.Icon(s, Icons.Info, Tx.about_x(title), () => Floating.Info(b, info), 28, 16, role: Role.Menu);
        return b;
    }

    /// <summary>Una fila que lleva a otra pantalla o abre algo.</summary>
    public static Btn Go(Scheme s, string title, string sub, Action go, IconData? icon = null, bool danger = false, FrameworkElement? right = null)
    {
        var row = Row(s, title, sub, right, icon);
        if (danger) ((TextBlock)((StackPanel)row.Children[icon == null ? 0 : 1]).Children[0]).Foreground = s.Bad;
        else { row.ColumnDefinitions.Add(Controls.Auto()); row.Children.Add(new Glyph(Icons.Chevron, s.Muted, 16).At(column: row.ColumnDefinitions.Count - 1)); }
        return Wide(new Btn(row, $"{title}. {sub}", go, Role.Row), s);
    }

    /// <summary>Un ajuste de encender y apagar: tocar la fila también lo cambia.</summary>
    public static Grid Switch(Scheme s, string title, string sub, bool on, Action<bool> change, IconData? icon = null, string info = "")
    {
        var toggle = Controls.Switch(s, title, on, change);
        if (sub.Length > 0) AutomationProperties.SetHelpText(toggle, sub);
        var row = Row(s, title, sub, toggle, icon, info);
        row.PointerEntered += (_, _) => row.Background = s.Chip;
        row.PointerExited += (_, _) => row.Background = Ambient.None;
        row.Tapped += (_, e) => { if (e.OriginalSource is not DependencyObject d || !Inside<Btn>(d, row)) toggle.Press(); };
        return row;
    }

    /// <summary>Pocas opciones, a la vista en la misma fila.</summary>
    public static Grid Segment(Scheme s, string title, string sub, IReadOnlyList<(string Value, string Text)> options, string value, Action<string> choose, string info = "") =>
        Row(s, title, sub, Controls.Segment(s, title, options, value, choose), info: info);

    /// <summary>Una lista de opciones que se abre. Cada una puede traer su explicación.</summary>
    public static Grid Pick(Scheme s, string title, string sub, IReadOnlyList<(string Value, string Text, string Note)> options, Func<string> value, Action<string> choose, IconData? icon = null, string info = "")
    {
        string Say() => options.FirstOrDefault(o => o.Value == value()).Text ?? "";
        Btn b = null!;
        b = Controls.Pick(s, title, Say(), _ => Menus.Show(b, [.. options.Select(o => new MenuEntry(o.Text, null, () =>
        {
            choose(o.Value);
            ((TextBlock)((Grid)b.Content).Children[0]).Text = Say();
            AutomationProperties.SetName(b, $"{title}: {Say()}");
        }) { Sub = o.Note, On = o.Value == value() })]));
        return Row(s, title, sub, b, icon, info);
    }

    /// <summary>Una opción de varias, con su círculo al final (<c>.opt</c>). Van en un <see cref="Options"/>.</summary>
    public static Btn Option(Scheme s, string value, string title, string sub, bool on, FrameworkElement? lead = null, FrameworkElement? right = null)
    {
        var ring = new Microsoft.UI.Xaml.Shapes.Ellipse { Width = 18, Height = 18, VerticalAlignment = VerticalAlignment.Center };
        var row = new Grid { ColumnSpacing = 12, MinHeight = Metrics.H(46), Padding = new(12, 6, 12, 6), ColumnDefinitions = { Controls.Auto(), Controls.Star(), Controls.Auto(), Controls.Auto() } };
        if (lead != null) { lead.VerticalAlignment = VerticalAlignment.Center; row.Children.Add(lead); } else row.ColumnSpacing = 0;
        var words = Words(s, title, sub);
        words.VerticalAlignment = VerticalAlignment.Center;
        row.Children.Add(words.At(column: 1));
        if (right != null) row.Children.Add(right.At(column: 2));
        ring.Margin = new(12, 0, 0, 0);
        row.Children.Add(ring.At(column: 3));
        var b = Wide(new Btn(row, title, null, Role.Radio) { Tag = value, On = on }, s);
        if (sub.Length > 0) AutomationProperties.SetHelpText(b, sub);
        b.Look = x => (ring.Stroke, ring.StrokeThickness) = (x.On ? s.Ink : s.Field, x.On ? 5 : 1.5);
        return b;
    }

    /// <summary>Junta opciones: elegir una suelta la otra.</summary>
    public static Border Options(Scheme s, string label, IEnumerable<Btn> options, Action<string> choose)
    {
        var group = Group(s, [.. options]);
        var list = (StackPanel)group.Child;
        var all = options as IReadOnlyList<Btn> ?? [.. options];
        foreach (var b in all) b.Then(() => { foreach (var x in all) x.On = x == b; Rove.Settle(list); choose((string)b.Tag); });
        AutomationProperties.SetName(list, label);
        Rove.Attach(list, Orientation.Vertical);
        return group;
    }

    /// <summary>Un botón a todo el ancho de su caja, con el foco por dentro.</summary>
    public static Btn Wide(Btn b, Scheme s)
    {
        (b.HorizontalAlignment, b.HorizontalContentAlignment, b.FocusVisualMargin) = (HorizontalAlignment.Stretch, HorizontalAlignment.Stretch, new(1));
        return b.Fill(Ambient.None, s.Chip);
    }

    // ------------------------------------------------------------- campos

    private static readonly Lazy<ControlTemplate> Plain = new(() => (ControlTemplate)XamlReader.Load("""
        <ControlTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml" TargetType="TextBox">
          <Grid Background="Transparent">
            <ScrollViewer x:Name="ContentElement" IsTabStop="False" ZoomMode="Disabled" HorizontalScrollMode="{TemplateBinding ScrollViewer.HorizontalScrollMode}" HorizontalScrollBarVisibility="Hidden"
              VerticalScrollMode="{TemplateBinding ScrollViewer.VerticalScrollMode}" VerticalScrollBarVisibility="{TemplateBinding ScrollViewer.VerticalScrollBarVisibility}" VerticalAlignment="{TemplateBinding VerticalContentAlignment}"/>
            <TextBlock x:Name="PlaceholderTextContentPresenter" Text="{TemplateBinding PlaceholderText}" Foreground="{TemplateBinding PlaceholderForeground}" IsHitTestVisible="False" TextTrimming="CharacterEllipsis" VerticalAlignment="{TemplateBinding VerticalContentAlignment}"/>
          </Grid>
        </ControlTemplate>
        """));

    /// <summary>El campo de texto solo, sin su caja.</summary>
    public static TextBox Input(Scheme s, string label, string hint = "", string value = "")
    {
        var box = new TextBox
        {
            Template = Plain.Value, Text = value, PlaceholderText = hint, FontSize = 13.5, FontFamily = Ambient.Font(500), FontWeight = Ambient.Weight(500), Foreground = s.Ink, PlaceholderForeground = s.Muted,
            SelectionHighlightColor = new SolidColorBrush(Ambient.Rgb(0x7F7F9F)), VerticalContentAlignment = VerticalAlignment.Center, VerticalAlignment = VerticalAlignment.Stretch, IsSpellCheckEnabled = false, MinHeight = 0, UseSystemFocusVisuals = false,
        };
        AutomationProperties.SetName(box, label);
        return box;
    }

    /// <summary>La caja de un campo (<c>.field</c>): con el foco, el borde es de 2 px de tinta.</summary>
    public static Border Field(Scheme s, TextBox input, IconData? icon = null, FrameworkElement? end = null, double height = 32, Brush? back = null, Brush? line = null)
    {
        var g = new Grid { ColumnSpacing = 9, ColumnDefinitions = { Controls.Star(), Controls.Auto() } };
        if (icon != null) { g.ColumnDefinitions.Insert(0, Controls.Auto()); g.Children.Add(new Glyph(icon, s.Ink, 15)); }
        g.Children.Add(input.At(column: icon == null ? 0 : 1));
        if (end != null) { end.VerticalAlignment = VerticalAlignment.Center; g.Children.Add(end.At(column: icon == null ? 1 : 2)); }
        var box = new Border { Child = g, Height = Metrics.H(height), CornerRadius = new(4), Padding = new(10, 0, end == null ? 10 : 3, 0), Background = back ?? s.Chip, BorderBrush = line ?? s.Field, BorderThickness = new(1) };
        input.GotFocus += (_, _) => (box.BorderBrush, box.BorderThickness, box.Padding) = (s.Ink, new(2), new(9, 0, end == null ? 9 : 2, 0));
        input.LostFocus += (_, _) => (box.BorderBrush, box.BorderThickness, box.Padding) = (line ?? s.Field, new(1), new(10, 0, end == null ? 10 : 3, 0));
        box.PointerPressed += (_, _) => input.Focus(FocusState.Pointer);
        return box;
    }

    /// <summary>Un campo con su nombre arriba y, si algo está mal, por qué (<c>.fieldw</c>).</summary>
    public static (StackPanel Box, TextBox Input, Action<string> Complain) LabeledField(Scheme s, string label, string hint = "", string value = "", IconData? icon = null)
    {
        var input = Input(s, label, hint, value);
        var why = Controls.Text("", 13, 600, s.Bad, TextWrapping.Wrap);
        var bad = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, Margin = new(0, 6, 0, 0), Visibility = Visibility.Collapsed, Children = { new Glyph(Icons.Info, s.Bad, 14), why } };
        AutomationProperties.SetLiveSetting(why, AutomationLiveSetting.Assertive);
        var name = Controls.Text(label, 13, 700, s.Ink);
        name.Margin = new(0, 0, 0, 6);
        var box = new StackPanel { Margin = new(0, 14, 0, 0), Children = { name, Field(s, input, icon), bad } };
        void Complain(string text) => (why.Text, bad.Visibility) = (text, text.Length > 0 ? Visibility.Visible : Visibility.Collapsed);
        input.TextChanged += (_, _) => Complain("");
        return (box, input, Complain);
    }

    /// <summary>Un campo de búsqueda con su lupa y su ✕ (<c>searchField</c>).</summary>
    public static (Border Box, TextBox Input) Search(Scheme s, string label, string value, Action<string> changed, double height = 32)
    {
        var input = Input(s, label, label, value);
        var clear = Controls.Icon(s, Icons.Close, Tx.clear, () => { input.Text = ""; input.Focus(FocusState.Programmatic); }, 26, 14);
        void Show() => clear.Visibility = input.Text.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
        input.TextChanged += (_, _) => { Show(); changed(input.Text); };
        input.KeyDown += (_, e) => { if (e.Key == VirtualKey.Escape && input.Text.Length > 0) { e.Handled = true; input.Text = ""; } };
        Show();
        return (Field(s, input, Icons.Search, clear, height, s.Glass), input);
    }

    /// <summary>Si <paramref name="e"/> está dentro de un <typeparamref name="T"/> que a su vez está dentro de <paramref name="limit"/>.</summary>
    public static bool Inside<T>(DependencyObject e, DependencyObject limit)
    {
        for (DependencyObject? x = e; x != null && x != limit; x = VisualTreeHelper.GetParent(x)) if (x is T) return true;
        return false;
    }
}
