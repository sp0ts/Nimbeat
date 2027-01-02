using Microsoft.UI;
using Microsoft.UI.Composition;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Hosting;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Las piezas comunes de la interfaz, con las medidas de la maqueta (<c>piezas.js</c> y <c>base.css</c>). Las de ajustes, en <see cref="Rows"/>.</summary>
internal static class Controls
{
    // ------------------------------------------------------------- textos

    /// <param name="line">El alto de la línea; 0: el de la letra.</param>
    public static TextBlock Text(string text, double size, int weight, Brush color, TextWrapping wrap = TextWrapping.NoWrap, double line = 0)
    {
        var t = new TextBlock
        {
            Text = text, FontSize = size, Foreground = color, FontFamily = Ambient.Font(weight), FontWeight = Ambient.Weight(weight), TextWrapping = wrap, TextTrimming = TextTrimming.CharacterEllipsis,
        };
        if (line > 0) (t.LineHeight, t.LineStackingStrategy) = (line, LineStackingStrategy.BlockLineHeight);
        return t;
    }

    /// <summary>El título de una pantalla (22/28).</summary>
    public static TextBlock Title(string text, Scheme s, double size = 22, double line = 28, int weight = 700) { var t = Text(text, size, weight, s.Ink, line: line); (t.CharacterSpacing, _) = (-16, Level(t, 1)); return t; }
    /// <summary>El título de un grupo de ajustes o de una lista (<c>.glab</c>).</summary>
    public static TextBlock Label(string text, Scheme s, double top = 18, double bottom = 7) { var t = Text(text, 12.5, 700, s.Muted, line: 18); (t.Margin, _) = (new(0, top, 0, bottom), Level(t, 2)); return t; }
    /// <summary>La nota gris bajo algo (<c>.hint</c>).</summary>
    public static TextBlock Hint(string text, Scheme s, double top = 8) { var t = Text(text, 13, 500, s.Muted, TextWrapping.Wrap, 18); t.Margin = new(0, top, 0, 0); return t; }
    private static bool Level(TextBlock t, int level) { AutomationProperties.SetHeadingLevel(t, level == 1 ? AutomationHeadingLevel.Level1 : AutomationHeadingLevel.Level2); return true; }

    // ------------------------------------------------------------- botones

    /// <summary>El botón principal, relleno de tinta (<c>.btn</c>).</summary>
    public static Btn Solid(Scheme s, IconData? icon, string text, Action click, bool small = false) => Worded(s, icon, text, click, small, s.OnPrimary, b => { b.Fill(s.Ink, s.Ink); b.Fades = true; });
    /// <summary>El secundario, de vidrio con borde (<c>.btn.sec</c>).</summary>
    public static Btn Second(Scheme s, IconData? icon, string text, Action click, bool small = false) =>
        Worded(s, icon, text, click, small, s.Ink, b => { b.Fill(s.Glass, s.GlassHover); (b.BorderBrush, b.BorderThickness) = (s.Line, new(1)); });
    /// <summary>Solo texto, sin fondo (<c>.btn.text</c>).</summary>
    public static Btn Bare(Scheme s, IconData? icon, string text, Action click, bool small = false) => Worded(s, icon, text, click, small, s.Ink, b => b.Fill(Ambient.None, s.Chip));
    /// <summary>Para borrar algo (<c>.btn.dangerb</c>).</summary>
    public static Btn Danger(Scheme s, string text, Action click) => Worded(s, null, text, click, false, s.Sheet, b => { b.Fill(s.Bad, s.Bad); b.Fades = true; });

    private static Btn Worded(Scheme s, IconData? icon, string text, Action click, bool small, Brush ink, Action<Btn> paint)
    {
        var label = Text(text, small ? 13 : 13.5, 700, ink);
        var b = new Btn(icon == null ? label : IconText(icon, label, ink, 16, 7), text, click) { Height = Metrics.H(small ? 30 : 32), Padding = new(small ? 12 : 14, 0, small ? 12 : 14, 0) };
        paint(b);
        return b;
    }

    /// <summary>Un botón de ícono (<c>.ib</c>). <paramref name="label"/> es lo que dicen el globo y el lector de pantalla.</summary>
    public static Btn Icon(Scheme s, IconData icon, string label, Action? click, double box = 32, double size = 18, bool plain = true, Role role = Role.Button, Brush? ink = null)
    {
        var b = new Btn(new Glyph(icon, ink ?? s.Ink, size), label, click, role) { Width = box, Height = box };
        if (plain) b.Fill(Ambient.None, s.Press, on: s.Press); else { b.Fill(s.Glass, s.GlassHover, on: s.Press); (b.BorderBrush, b.BorderThickness) = (s.GlassLine, new(1)); }
        Tip(b, label);
        return b;
    }

    /// <summary>Cambia el ícono y el nombre de un botón de ícono ya dibujado.</summary>
    public static void Change(Btn b, IconData icon, string label)
    {
        ((Glyph)b.Content).Icon = icon;
        Name(b, label);
    }
    public static void Name(Btn b, string label) { AutomationProperties.SetName(b, label); Tip(b, label); }

    /// <summary>Un texto que se toca (<c>.link</c>): se subraya con el mouse encima.</summary>
    public static Btn Link(Scheme s, string text, Action click, IconData? icon = null, double size = 13, int weight = 700, Brush? ink = null)
    {
        var label = Text(text, size, weight, ink ?? s.Ink);
        UIElement content = label;
        if (icon != null) content = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 3, Children = { label, new Glyph(icon, ink ?? s.Ink, 14) } };
        return new Btn(content, text, click, Role.Link) { Underlined = label, MinHeight = Metrics.H(26) };
    }

    /// <summary>Abre una lista de opciones (<c>.pick</c>): lo elegido y la flecha.</summary>
    public static Btn Pick(Scheme s, string label, string value, Action<Btn> open, UIElement? lead = null)
    {
        var text = Text(value, 13, 600, s.Ink);
        var row = new Grid { ColumnSpacing = 7, ColumnDefinitions = { Auto(), new ColumnDefinition(), Auto() } };
        if (lead != null) row.Children.Add(lead); else row.ColumnDefinitions.RemoveAt(0);
        row.Children.Add(text.At(column: lead == null ? 0 : 1));
        row.Children.Add(new Glyph(Icons.Down, s.Ink, 14).At(column: lead == null ? 1 : 2));
        Btn b = null!;
        b = new Btn(row, $"{label}: {value}", () => open(b), Role.Menu) { Height = Metrics.H(30), MaxWidth = 260, Padding = new(11, 0, 9, 0), BorderBrush = s.Line, BorderThickness = new(1) };
        return b.Fill(s.Glass, s.GlassHover);
    }

    /// <summary>Un filtro que se enciende (<c>.fchip</c>).</summary>
    public static Btn Chip(Scheme s, string text, bool on, Action click, UIElement? lead = null, IconData? end = null, Role role = Role.Radio)
    {
        var label = Text(text, 13, 700, s.Ink);
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 7 };
        var glyph = end == null ? null : new Glyph(end, s.Ink, 12);
        if (lead != null) row.Children.Add(lead);
        row.Children.Add(label);
        if (glyph != null) row.Children.Add(glyph);
        var b = new Btn(row, text, click, role) { Height = Metrics.H(30), Padding = new(10, 0, 10, 0), BorderThickness = new(1), BorderBrush = s.GlassLine, On = on };
        b.Look = x => { label.Foreground = x.On ? s.OnPrimary : s.Ink; if (glyph != null) glyph.Brush = label.Foreground; };
        return b.Fill(s.Glass, s.GlassHover, on: s.Ink);
    }

    /// <summary>El botón redondo de reproducir (<c>.pp</c>).</summary>
    public static Btn Round(Scheme s, IconData icon, string label, Action click, double box = 40, double size = 18)
    {
        var b = new Btn(new Glyph(icon, s.OnPrimary, size), label, click) { Width = box, Height = box, CornerRadius = new(box / 2), Fades = true };
        Tip(b, label);
        return b.Fill(s.Ink, s.Ink);
    }

    /// <summary>Un botón con una flecha al lado que abre más opciones (<c>.splitbtn</c>).</summary>
    public static StackPanel Split(Btn main, Scheme s, string label, Action<Btn> open)
    {
        Btn arrow = null!;
        arrow = new Btn(new Glyph(Icons.Down, s.OnPrimary, 14), label, () => open(arrow), Role.Menu) { Height = main.Height, Padding = new(8, 0, 8, 0), CornerRadius = new(0, 4, 4, 0), Fades = true };
        Tip(arrow, label);
        (main.CornerRadius, main.Padding) = (new(4, 0, 0, 4), new(14, 0, 12, 0));
        return new StackPanel { Orientation = Orientation.Horizontal, Spacing = 1, Children = { main, arrow.Fill(s.Ink, s.Ink) } };
    }

    public static StackPanel IconText(IconData icon, TextBlock text, Brush color, double size = 18, double gap = 8)
    {
        text.VerticalAlignment = VerticalAlignment.Center;
        return new StackPanel { Orientation = Orientation.Horizontal, Spacing = gap, VerticalAlignment = VerticalAlignment.Center, Children = { new Glyph(icon, color, size), text } };
    }

    // ------------------------------------------------------------- pestañas y pocas opciones

    /// <summary>Pocas opciones a la vista (<c>.tabs</c>, para <c>rowSeg</c> y las pestañas de una página). Con <paramref name="tabs"/> son pestañas.</summary>
    public static Border Segment(Scheme s, string label, IReadOnlyList<(string Value, string Text)> options, string value, Action<string> choose, bool tabs = false, bool stretch = false)
    {
        Panel row = stretch ? new Grid { ColumnSpacing = 2 } : new StackPanel { Orientation = Orientation.Horizontal, Spacing = 2 };
        foreach (var (v, text) in options)
        {
            var t = Text(text, 13, 700, s.Muted);
            var b = new Btn(t, text, () => { foreach (var x in row.Children.OfType<Btn>()) x.On = (string)x.Tag == v; choose(v); }, tabs ? Role.Tab : Role.Radio)
            {
                Height = Metrics.H(28), Padding = new(12, 0, 12, 0), Tag = v, On = v == value,
            };
            b.Look = x => t.Foreground = x.On ? s.OnPrimary : x.Over ? s.Ink : s.Muted;
            if (row is Grid g) { g.ColumnDefinitions.Add(Star()); b.HorizontalAlignment = HorizontalAlignment.Stretch; b.At(column: g.ColumnDefinitions.Count - 1); }
            row.Children.Add(b.Fill(Ambient.None, s.Chip, on: s.Ink));
        }
        AutomationProperties.SetName(row, label);
        Rove.Attach(row, Orientation.Horizontal, select: true);
        return new Border { Child = row, Padding = new(2), CornerRadius = new(6), Background = s.Glass, BorderBrush = s.GlassLine, BorderThickness = new(1), HorizontalAlignment = stretch ? HorizontalAlignment.Stretch : HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
    }

    /// <summary>Pestañas con una línea debajo de la elegida (<c>.stabs</c> y <c>.pills</c>): Cola, Letra, Ruta.</summary>
    public static StackPanel Tabs(Scheme s, string label, IReadOnlyList<(string Value, string Text)> options, string value, Action<string> choose, double height = 34, double size = 13.5, double pad = 8)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = pad > 8 ? 2 : 4 };
        foreach (var (v, text) in options)
        {
            var t = Text(text, size, 600, s.Muted);
            t.VerticalAlignment = VerticalAlignment.Center;
            var line = new Rectangle { Height = 2, RadiusX = 1, RadiusY = 1, Fill = s.Ink, VerticalAlignment = VerticalAlignment.Bottom };
            var b = new Btn(new Grid { Height = Metrics.H(height), Children = { t, line } }, text, () => { foreach (var x in row.Children.OfType<Btn>()) x.On = (string)x.Tag == v; choose(v); }, Role.Tab)
            {
                Height = Metrics.H(height), Padding = new(pad, 0, pad, 0), Tag = v, On = v == value, CornerRadius = new(4, 4, 0, 0), VerticalAlignment = VerticalAlignment.Bottom,
            };
            b.Look = x =>
            {
                t.Foreground = x.On || x.Over ? s.Ink : s.Muted;
                (t.FontFamily, t.FontWeight) = (Ambient.Font(x.On ? 700 : 600), Ambient.Weight(x.On ? 700 : 600));
                line.Opacity = x.On ? 1 : 0;
            };
            b.FocusVisualMargin = new(1);
            row.Children.Add(b);
        }
        AutomationProperties.SetName(row, label);
        return Rove.Attach(row, Orientation.Horizontal, select: true);
    }

    /// <summary>Dos o tres vistas de lo mismo, como íconos juntos (<c>.segm</c>).</summary>
    public static Border Views(Scheme s, string label, IReadOnlyList<(string Value, IconData Icon, string Text)> options, string value, Action<string> choose)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal };
        foreach (var (v, icon, text) in options)
        {
            var glyph = new Glyph(icon, s.Muted, 15);
            var b = new Btn(glyph, text, () => { foreach (var x in row.Children.OfType<Btn>()) x.On = (string)x.Tag == v; choose(v); }, Role.Radio) { Width = 32, Height = 28, Tag = v, On = v == value, CornerRadius = new(0), FocusVisualMargin = new(1) };
            if (row.Children.Count > 0) (b.BorderBrush, b.BorderThickness) = (s.Line, new(1, 0, 0, 0));
            b.Look = x => glyph.Brush = x.On || x.Over ? s.Ink : s.Muted;
            Tip(b, text);
            row.Children.Add(b.Fill(Ambient.None, s.Chip, on: s.Press));
        }
        AutomationProperties.SetName(row, label);
        Rove.Attach(row, Orientation.Horizontal, select: true);
        return new Border { Child = row, CornerRadius = new(4), BorderBrush = s.Line, BorderThickness = new(1), VerticalAlignment = VerticalAlignment.Center };
    }

    // ------------------------------------------------------------- interruptor, deslizador y campos

    /// <summary>El interruptor de 40 × 20 (<c>.tog</c>).</summary>
    public static Btn Switch(Scheme s, string label, bool on, Action<bool> change)
    {
        var knob = new Ellipse { Width = 10, Height = 10, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
        if (Motion.On) knob.TranslationTransition = new Vector3Transition { Duration = TimeSpan.FromMilliseconds(150) };
        Btn b = null!;
        b = new Btn(new Grid { Children = { knob } }, label, () => { b.On = !b.On; change(b.On); }, Role.Switch)
        {
            Width = 40, Height = 20, CornerRadius = new(10), BorderThickness = new(1.5), On = on, HorizontalContentAlignment = HorizontalAlignment.Stretch, VerticalContentAlignment = VerticalAlignment.Stretch,
        };
        b.Look = x =>
        {
            x.BorderBrush = x.On ? s.Ink : s.Field;
            knob.Fill = x.On ? s.OnPrimary : s.Muted;
            knob.Translation = new(x.On ? 23 : 4, 0, 0);
        };
        return b.Fill(Ambient.None, Ambient.None, on: s.Ink);
    }

    /// <summary>La casilla de marcar (<c>.box</c>): el cuadro solo; lo toca su fila.</summary>
    public static Border Box(Scheme s, double size, double icon, out Action<bool, bool> set)
    {
        var tick = new Glyph(Icons.Check, s.OnPrimary, icon);
        var box = new Border { Width = size, Height = size, CornerRadius = new(size < 19 ? 3 : 4), BorderThickness = new(1.5), Child = tick, VerticalAlignment = VerticalAlignment.Center };
        set = (on, mixed) =>
        {
            (box.Background, box.BorderBrush) = (on && !mixed ? s.Ink : Ambient.None, on && !mixed ? s.Ink : s.Field);
            (tick.Brush, tick.Opacity) = (mixed ? s.Muted : s.OnPrimary, on || mixed ? 1 : 0);
        };
        return box;
    }

    /// <summary>El deslizador de avance y volumen (<c>.range</c>): línea de 4 y punto de 14, del color de la tinta.</summary>
    public static Slider Bar(Scheme s, string label, double max)
    {
        var bar = new Slider { Minimum = 0, Maximum = max, IsThumbToolTipEnabled = false, StepFrequency = max / 1000, VerticalAlignment = VerticalAlignment.Center, MinWidth = 0 };
        foreach (var state in new[] { "", "PointerOver", "Pressed", "Disabled" })
        {
            bar.Resources["SliderTrackFill" + state] = s.Track;
            bar.Resources["SliderTrackValueFill" + state] = s.Ink;
            bar.Resources["SliderThumbBackground" + state] = s.Ink;
        }
        bar.Resources["SliderOuterThumbBackground"] = s.Ink;
        bar.Resources["SliderThumbBorderBrush"] = s.Ink;
        bar.Resources["SliderTrackThemeHeight"] = 4.0;
        bar.Resources["SliderTrackCornerRadius"] = new CornerRadius(2);
        bar.Resources["SliderHorizontalThumbWidth"] = 14.0;
        bar.Resources["SliderHorizontalThumbHeight"] = 14.0;
        bar.Resources["SliderPreContentMargin"] = 0.0;
        bar.Resources["SliderPostContentMargin"] = 0.0;
        bar.Resources["SliderHorizontalHeight"] = 20.0;
        AutomationProperties.SetName(bar, label);
        FocusRing(bar, s.Ink);
        bar.IsEnabledChanged += (_, _) => bar.Opacity = bar.IsEnabled ? 1 : 0.4;
        return bar;
    }

    /// <summary>La línea de avance de una carga (<c>.load</c>), de 0 a 1.</summary>
    public static Grid Load(Scheme s, double value, string label, double height = 4)
    {
        var (done, rest) = (new ColumnDefinition { Width = new(Math.Max(0, value), GridUnitType.Star) }, new ColumnDefinition { Width = new(Math.Max(0, 1 - value), GridUnitType.Star) });
        var g = new Grid { Height = height, CornerRadius = new(height / 2), Background = s.Track, ColumnDefinitions = { done, rest }, Children = { new Rectangle { Fill = s.Ink, RadiusX = height / 2, RadiusY = height / 2 } } };
        AutomationProperties.SetName(g, $"{label}: {Fmt.Percent(value)}");
        return g;
    }

    // ------------------------------------------------------------- superficies

    /// <summary>Una tarjeta de vidrio (<c>.card</c>).</summary>
    public static Border Card(Scheme s, UIElement content, Thickness? padding = null) =>
        new() { Child = content, Background = s.Glass, BorderBrush = s.GlassLine, BorderThickness = new(1), CornerRadius = new(8), Padding = padding ?? new(18, 16, 18, 16) };

    /// <summary>El acrílico de menús y paneles que flotan: tinte al 84 % en claro y 90 % en oscuro. Sin transparencias en Windows, un color sólido.</summary>
    public static AcrylicBrush Acrylic()
    {
        var b = new AcrylicBrush();
        Tint(b);
        Ambient.Changed += () => Tint(b);
        return b;
    }
    private static void Tint(AcrylicBrush b)
    {
        var c = Ambient.Rgb(Ambient.Dark ? 0x261C22u : 0xFFFFFFu);
        (b.TintColor, b.TintOpacity, b.TintLuminosityOpacity) = (c, Ambient.Dark ? 0.9 : 0.84, Ambient.Dark ? 0.9 : 0.84);
        b.FallbackColor = Ambient.Rgb(Ambient.Dark ? 0x211820u : 0xF4EEEFu);
    }
    /// <summary>Uno para todos: los menús y paneles se crean muchas veces.</summary>
    public static AcrylicBrush Float => floating ??= Acrylic();
    private static AcrylicBrush? floating;

    /// <summary>Un aviso de color (<c>.banner</c>): ok, warn, bad, glass o "" (neutro).</summary>
    public static Border Banner(Scheme s, string kind, IconData icon, string title, string text, UIElement? action = null)
    {
        var ink = kind switch { "ok" => s.Good, "warn" => s.Warn, "bad" => s.Bad, _ => s.Ink };
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Text(title, 13.5, 700, ink, TextWrapping.Wrap, 20) } };
        if (text.Length > 0) texts.Children.Add(Text(text, 13, 500, ink, TextWrapping.Wrap, 18));
        var row = new Grid { ColumnSpacing = 12, ColumnDefinitions = { Auto(), new ColumnDefinition(), Auto() }, Children = { new Glyph(icon, ink, 18), texts.At(column: 1) } };
        if (action is FrameworkElement a) row.Children.Add(a.At(column: 2));
        var b = new Border { Child = row, CornerRadius = new(6), Padding = new(12, 8, 12, 8), MinHeight = 44, Background = kind switch { "ok" => s.GoodBack, "warn" => s.WarnBack, "bad" => s.BadBack, "glass" => s.Glass, _ => s.Chip } };
        if (kind == "glass") (b.BorderBrush, b.BorderThickness) = (s.GlassLine, new(1));
        AutomationProperties.SetLiveSetting(b, AutomationLiveSetting.Polite);
        return b;
    }

    /// <summary>Una etiqueta chica (<c>.tag</c>): ok, warn, bad o "".</summary>
    public static Border Tag(Scheme s, string text, string kind = "", IconData? icon = null)
    {
        var ink = kind switch { "ok" => s.Good, "warn" => s.Warn, "bad" => s.Bad, _ => s.Ink };
        var label = Text(text, 12, 700, ink, line: 16);
        return new Border { Child = icon == null ? label : IconText(icon, label, ink, 12, 4), CornerRadius = new(4), Padding = new(7, 2, 7, 2), VerticalAlignment = VerticalAlignment.Center, Background = kind switch { "ok" => s.GoodBack, "warn" => s.WarnBack, "bad" => s.BadBack, _ => s.Chip } };
    }

    /// <summary>El sello de calidad sobre una portada (<c>.seal</c>).</summary>
    public static Border Seal(string text)
    {
        var t = Text(text, 11, 800, new SolidColorBrush(Colors.White), line: 14);
        return new Border { Child = t, CornerRadius = new(4), Padding = new(6, 1, 6, 1), Background = new SolidColorBrush(Ambient.Rgb(0x140E12, .82)), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Bottom, Margin = new(6), IsHitTestVisible = false };
    }

    /// <summary>El sello propio de MQA (D-140), no su logo.</summary>
    public static Border Mqa(Scheme s) =>
        new() { Child = Text("MQA", 11, 800, s.Ink, line: 15), CornerRadius = new(6), Padding = new(5, 0, 5, 0), BorderBrush = s.Field, BorderThickness = new(1), VerticalAlignment = VerticalAlignment.Center };

    /// <summary>El punto de la ruta o de una fuente: lleno, con anillo (atención) o hueco (mal), para que no dependa solo del color (<c>.lv</c>).</summary>
    public static FrameworkElement LevelDot(Scheme s, string level, double size = 9) => level switch
    {
        "bad" => new Ellipse { Width = size, Height = size, Stroke = s.DotBad, StrokeThickness = 2.5, VerticalAlignment = VerticalAlignment.Center },
        "warn" => new Grid
        {
            Width = size + 6, Height = size + 6, Margin = new(-3), VerticalAlignment = VerticalAlignment.Center,
            Children = { new Ellipse { Stroke = s.DotWarn, StrokeThickness = 1.5 }, new Ellipse { Width = size, Height = size, Fill = s.DotWarn } },
        },
        _ => new Ellipse { Width = size, Height = size, Fill = level == "ok" ? s.DotGood : s.Muted, VerticalAlignment = VerticalAlignment.Center },
    };

    // ------------------------------------------------------------- vacío, cargando y título

    /// <summary>Una pantalla sin nada que mostrar, o con un error, y qué hacer (<c>.empty</c>).</summary>
    public static StackPanel Empty(Scheme s, string title, string body, UIElement? picture = null, params ReadOnlySpan<UIElement> actions)
    {
        var box = new StackPanel { Spacing = 10, Padding = new(20, 68, 20, 40), HorizontalAlignment = HorizontalAlignment.Center };
        if (picture != null) box.Children.Add(picture);
        var head = Text(title, 19, 800, s.Ink, TextWrapping.Wrap, 26);
        var note = Text(body, 13.5, 500, s.Muted, TextWrapping.Wrap, 20);
        (head.TextAlignment, note.TextAlignment, note.MaxWidth) = (TextAlignment.Center, TextAlignment.Center, 440);
        (head.HorizontalAlignment, note.HorizontalAlignment) = (HorizontalAlignment.Center, HorizontalAlignment.Center);
        AutomationProperties.SetHeadingLevel(head, AutomationHeadingLevel.Level2);
        box.Children.Add(head);
        box.Children.Add(note);
        if (actions.Length > 0)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Center, Margin = new(0, 10, 0, 0) };
            foreach (var a in actions) row.Children.Add(a);
            box.Children.Add(row);
        }
        return box;
    }

    /// <summary>Un trozo gris que late, del tamaño de lo que se está cargando (<c>.sk</c>).</summary>
    public static Border Skeleton(Scheme s, double width, double height, double radius = 8)
    {
        var b = new Border { Width = width, Height = height, CornerRadius = new(radius), Background = s.Skeleton, VerticalAlignment = VerticalAlignment.Center };
        Motion.Pulse(b);
        return b;
    }

    public static StackPanel SkeletonRows(Scheme s, int count)
    {
        var box = new StackPanel { Margin = new(-8, 12, -8, 0) };
        AutomationProperties.SetName(box, Tx.loading);
        for (var i = 0; i < count; i++)
            box.Children.Add(new StackPanel
            {
                Orientation = Orientation.Horizontal, Spacing = 14, Height = Metrics.H(34), Padding = new(8, 0, 8, 0),
                Children = { Skeleton(s, 26, 26, 3), Skeleton(s, 180 + i * 17 % 30 * 5, 12), Skeleton(s, 90 + i * 11 % 18 * 5, 10) },
            });
        return box;
    }

    /// <summary>El título de una pantalla con lo que se puede hacer a la derecha (<c>.head</c>).</summary>
    public static Grid Head(Scheme s, TextBlock title, TextBlock? sub, UIElement? right)
    {
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { title } };
        if (sub != null) texts.Children.Add(sub);
        var g = new Grid { ColumnSpacing = 14, MinHeight = 32, ColumnDefinitions = { new ColumnDefinition(), Auto() }, Children = { texts } };
        if (right is FrameworkElement r) { r.VerticalAlignment = VerticalAlignment.Center; g.Children.Add(r.At(column: 1)); }
        return g;
    }

    /// <summary>El título de una parte de la pantalla, con un enlace a la derecha si hace falta (<c>.sect</c>).</summary>
    public static Grid Section(Scheme s, string title, UIElement? right = null)
    {
        var t = Text(title, 15, 700, s.Ink, line: 22);
        t.VerticalAlignment = VerticalAlignment.Center;
        AutomationProperties.SetHeadingLevel(t, AutomationHeadingLevel.Level2);
        var g = new Grid { MinHeight = 26, Margin = new(0, 22, 0, 8), ColumnDefinitions = { new ColumnDefinition(), Auto() }, Children = { t } };
        if (right is FrameworkElement r) g.Children.Add(r.At(column: 1));
        return g;
    }

    /// <summary>Datos en una fila, separados por una línea (<c>.facts</c>): el primero, más ancho.</summary>
    public static Border Facts(Scheme s, params ReadOnlySpan<(string Name, FrameworkElement Value)> facts)
    {
        var row = new Grid();
        for (var i = 0; i < facts.Length; i++)
        {
            row.ColumnDefinitions.Add(new() { Width = new(i == 0 ? 1.9 : 1, GridUnitType.Star) });
            facts[i].Value.Margin = new(0, 3, 0, 0);
            row.Children.Add(new Border
            {
                Padding = new(16, 11, 16, 12), BorderBrush = s.Line, BorderThickness = new(i == 0 ? 0 : 1, 0, 0, 0),
                Child = new StackPanel { Children = { Text(facts[i].Name, 12.5, 500, s.Muted, line: 16), facts[i].Value } },
            }.At(column: i));
        }
        var card = Card(s, row, new(0));
        card.Margin = new(0, 0, 0, 12);
        return card;
    }

    // ------------------------------------------------------------- lo demás

    /// <summary>El anillo del foco del teclado: 2 px de tinta, separado 2 (<c>:focus-visible</c>).</summary>
    public static void FocusRing(Control c, Brush ink)
    {
        (c.UseSystemFocusVisuals, c.FocusVisualPrimaryBrush, c.FocusVisualPrimaryThickness, c.FocusVisualSecondaryThickness, c.FocusVisualMargin) = (true, ink, new(2), new(0), new(-4));
    }

    public static void Tip(DependencyObject e, string? text) => ToolTipService.SetToolTip(e, string.IsNullOrEmpty(text) ? null : text);

    /// <summary>Sombra suave detrás de una pieza redondeada.</summary>
    public static UIElement Shadow(double radius, float blur, float down, float opacity)
    {
        var shape = new Rectangle { RadiusX = radius, RadiusY = radius, Fill = Ambient.App.Sheet, Margin = new Thickness(1) };   // el molde: solo se ve tras una pieza translúcida
        var host = new Grid { IsHitTestVisible = false };
        host.Children.Add(shape);
        shape.SizeChanged += (_, e) =>
        {
            var compositor = ElementCompositionPreview.GetElementVisual(shape).Compositor;
            var shadow = compositor.CreateDropShadow();
            (shadow.BlurRadius, shadow.Offset, shadow.Opacity, shadow.Color) = (blur, new System.Numerics.Vector3(0, down, 0), opacity, Colors.Black);
            shadow.Mask = shape.GetAlphaMask();
            var visual = compositor.CreateSpriteVisual();
            visual.Size = new System.Numerics.Vector2((float)e.NewSize.Width, (float)e.NewSize.Height);
            visual.Shadow = shadow;
            ElementCompositionPreview.SetElementChildVisual(host, visual);
        };
        return host;
    }

    public static ColumnDefinition Auto() => new() { Width = GridLength.Auto };
    public static ColumnDefinition Star(double n = 1) => new() { Width = new(n, GridUnitType.Star) };
    public static RowDefinition AutoRow() => new() { Height = GridLength.Auto };

    public static T At<T>(this T e, int row = 0, int column = 0) where T : FrameworkElement
    {
        Grid.SetRow(e, row);
        Grid.SetColumn(e, column);
        return e;
    }

    /// <summary>Junta piezas en una fila centrada.</summary>
    public static StackPanel Row(double gap, params ReadOnlySpan<UIElement?> parts)
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = gap, VerticalAlignment = VerticalAlignment.Center };
        foreach (var p in parts) if (p != null) { if (p is TextBlock t) t.VerticalAlignment = VerticalAlignment.Center; row.Children.Add(p); }
        return row;
    }
}

/// <summary>El fondo de manchas, con los colores de la portada. Al cambiar, el nuevo aparece sobre el anterior en 300 ms.</summary>
internal sealed partial class MeshBackground : Grid
{
    private readonly bool player;
    private string shown;

    public MeshBackground(bool player)
    {
        this.player = player;
        IsHitTestVisible = false;
        Children.Add(Layer());
        shown = Colors;
        Loaded += (_, _) => { Refresh(); Ambient.Changed += Refresh; };
        Unloaded += (_, _) => Ambient.Changed -= Refresh;
    }

    private string Colors => string.Join(' ', player ? Ambient.PlayerMesh : Ambient.AppMesh) + Ambient.Dark;

    private void Refresh()
    {
        if (shown == Colors) return;
        shown = Colors;
        var layer = Layer();
        layer.Opacity = 0;
        Children.Add(layer);
        Motion.Fade(layer, 1, done: () => { while (Children.Count > 1 && Children.Contains(layer) && Children[0] != layer) Children.RemoveAt(0); });
    }

    private Grid Layer()
    {
        var m = player ? Ambient.PlayerMesh : Ambient.AppMesh;
        var g = new Grid { Background = new SolidColorBrush((player ? Ambient.Player : Ambient.App).Base.Color) };
        // Los mismos degradados de `.player` y de `draw` en marco.js, del último al primero.
        RadialGradientBrush[] blobs = player
            ? [Ambient.Blob(m[1], 0, 1, 0.80, 0.50, 0.70), Ambient.Blob(m[0], 0.5, 0.18, 1.0, 0.55, 0.75)]
            : [Ambient.Blob(m[2], 0.5, 1, 0.80, 0.50, 0.70), Ambient.Blob(m[1], 1, 0.2, 0.70, 0.40, 0.70), Ambient.Blob(m[0], 0.15, 0, 0.90, 0.45, 0.70)];
        foreach (var b in blobs) g.Children.Add(new Rectangle { Fill = b });
        return g;
    }
}
