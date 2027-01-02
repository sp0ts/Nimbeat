using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Nimbeat.Navigation;
using Nimbeat.Settings;
using Nimbeat.Texts;
using Windows.UI.ViewManagement;

namespace Nimbeat.Ui;

/// <summary>Ajustes › Apariencia e idioma (<c>ajustes-apariencia</c>), con las filas compactas y lo que se sigue de Windows: la transparencia y las animaciones.</summary>
internal sealed partial class LookSettingsPage : SettingsPage
{
    public LookSettingsPage(Hub hub, Place place) : base(hub, place, "ajustes-apariencia")
    {
        var set = hub.Settings;
        var system = new UISettings();
        Border State(bool on) => Controls.Tag(S, on ? Tx.on : Tx.off);
        Show(Tx.settings_look, Tx.look_sub, null, null,
            Controls.Label(Tx.theme, S, 14, 6),
            Follow(() => $"{set.Theme.Value}", () => Cards(Tx.theme, 3, 12, [ThemeMode.System, ThemeMode.Light, ThemeMode.Dark], set.Theme, Theme)),
            Follow(() => $"{set.CoverColor.Value}", () => Group("", Rows.Switch(S, Tx.cover_color, Tx.cover_color_note, set.CoverColor.Value, on => set.CoverColor.Value = on, info: Tx.cover_color_body))),
            Controls.Label(Tx.resting, S, 14, 6),
            Follow(() => $"{set.CoverColor.Value}|{set.Resting.Value}", () => new StackPanel
            {
                Spacing = 10,
                Children = { Controls.Hint(set.CoverColor.Value ? Tx.resting_note : Tx.resting_always, S, 2), Cards(Tx.resting, 6, 10, Enum.GetValues<Resting>(), set.Resting, Swatch) },
            }),
            Follow(() => $"{set.Language.Value}", () => Group("",
                Rows.Pick(S, Tx.language, Tx.language_note, [("system", Tx.language_system, ""), ("es", "Español", ""), ("en", "English", "")], () => set.Language.Value, v => set.Language.Value = v, Icons.Globe),
                Rows.Row(S, Tx.transparency, Tx.transparency_note, State(system.AdvancedEffectsEnabled)),
                Rows.Row(S, Tx.motion, Tx.motion_note, State(system.AnimationsEnabled)))),
            Follow(() => $"{set.CompactRows.Value}|{set.StatusBar.Value}", () => Group(Tx.look_lists,
                Rows.Switch(S, Tx.ui_dense, Tx.ui_dense_note, set.CompactRows.Value, on => set.CompactRows.Value = on),
                Rows.Switch(S, Tx.ui_status, Tx.ui_status_note, set.StatusBar.Value, on => set.StatusBar.Value = on))));
    }

    /// <summary>Opciones como tarjetas en una fila; la elegida, con un borde de 2 px.</summary>
    private static Grid Cards<T>(string label, int columns, double gap, IReadOnlyList<T> all, Setting<T> setting, Func<T, (UIElement Content, string Name, Action<bool>? Look)> make) where T : struct, Enum
    {
        var grid = new Grid { ColumnSpacing = gap, Margin = new(-1) };
        for (var i = 0; i < columns; i++) grid.ColumnDefinitions.Add(Controls.Star());
        foreach (var (i, value) in all.Index())
        {
            var (content, name, look) = make(value);
            var b = new Btn(content, name, () => setting.Value = value, Role.Radio)
            {
                On = setting.Value.Equals(value), CornerRadius = new(9), BorderThickness = new(2), HorizontalAlignment = HorizontalAlignment.Stretch, HorizontalContentAlignment = HorizontalAlignment.Stretch, VerticalAlignment = VerticalAlignment.Stretch,
            };
            b.Look = x => { x.BorderBrush = x.On ? S.Ink : S.GlassLine; look?.Invoke(x.On); };
            grid.Children.Add(b.Fill(S.Glass, S.GlassHover).At(column: i));
        }
        AutomationProperties.SetName(grid, label);
        return Rove.Attach(grid, Orientation.Horizontal);
    }

    private static (UIElement, string, Action<bool>?) Theme(ThemeMode mode)
    {
        SolidColorBrush Of(uint c, double a = 1) => new(Ambient.Rgb(c, a));
        GradientStopCollection Stops(params ReadOnlySpan<(uint Color, double At)> all) { var g = new GradientStopCollection(); foreach (var (c, at) in all) g.Add(new() { Color = Ambient.Rgb(c), Offset = at }); return g; }
        var (back, ink) = mode switch
        {
            ThemeMode.Light => (Stops((0xF3C9C4u, 0.0), (0xF7F4F3u, .6)), 0x1B1418u), ThemeMode.Dark => (Stops((0x4A1C22u, 0.0), (0x140E12u, .6)), 0xF5EEF2u),
            _ => (Stops((0xF7F4F3u, .5), (0x140E12u, .502)), 0x8A7F85u),
        };
        var lines = new Grid { RowSpacing = 6, Padding = new(12), RowDefinitions = { Controls.AutoRow(), Controls.AutoRow(), Controls.AutoRow() } };
        foreach (var (i, part) in new[] { .5, .78, .64 }.Index())
        {
            var line = new Grid { ColumnDefinitions = { Controls.Star(part), Controls.Star(1 - part) }, Children = { new Rectangle { Height = 8, RadiusX = 4, RadiusY = 4, Fill = Of(ink, i == 0 ? 1 : .45) } } };
            lines.Children.Add(line.At(row: i));
        }
        var shot = new Border { Height = 74, CornerRadius = new(8), BorderThickness = new(1), BorderBrush = S.Line, Child = lines, Background = new LinearGradientBrush(back, mode == ThemeMode.System ? 15 : 30) };
        var name = Controls.Text(mode switch { ThemeMode.Light => Tx.c_theme_light, ThemeMode.Dark => Tx.c_theme_dark, _ => Tx.c_theme_system }, 13.5, 700, S.Ink, line: 20);
        name.VerticalAlignment = VerticalAlignment.Center;
        var ring = new Ellipse { Width = 18, Height = 18, VerticalAlignment = VerticalAlignment.Center };
        var box = new Grid { RowSpacing = 12, ColumnSpacing = 8, Padding = new(13, 11, 13, 11), RowDefinitions = { Controls.AutoRow(), Controls.AutoRow() }, ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Children = { shot, name.At(row: 1), ring.At(1, 1) } };
        Grid.SetColumnSpan(shot, 2);
        return (box, name.Text, on => (ring.Stroke, ring.StrokeThickness) = (on ? S.Ink : S.Field, on ? 5 : 1.5));
    }

    private static (UIElement, string, Action<bool>?) Swatch(Resting r)
    {
        var name = Controls.Text(r.ToString(), 13, 700, S.Ink, line: 20);
        name.HorizontalAlignment = HorizontalAlignment.Center;
        var dot = new Ellipse { Width = 32, Height = 32, Stroke = S.Line, StrokeThickness = 1, Fill = new SolidColorBrush(CoverColors.ColorOf(r)) };
        return (new StackPanel { Spacing = 8, Padding = new(3, 11, 3, 11), Children = { dot, name } }, name.Text, null);
    }
}
