using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Texts;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>Un diálogo: su título, su cuerpo y sus botones.</summary>
internal sealed record DialogSpec(string Title, FrameworkElement Body)
{
    /// <summary>440, 540 o 720 px, como en la maqueta.</summary>
    public double Width { get; init; } = 440;
    /// <summary>El botón principal; null si no lleva.</summary>
    public string? Ok { get; init; }
    /// <summary>Lo que hace el botón principal. False: algo falta, y el diálogo sigue abierto.</summary>
    public Func<bool>? Accept { get; init; }
    public bool Danger { get; init; }
    /// <summary>El de cerrar; null si no lleva. Esc y un clic afuera también cierran.</summary>
    public string? Cancel { get; init; } = Tx.cancel;
    /// <summary>Otro botón, a la izquierda.</summary>
    public (string Text, Action Do)? Extra { get; init; }
}

/// <summary>Los diálogos de la app, de a uno: abrir otro reemplaza al que está. Son <see cref="ContentDialog"/> con el dibujo de la maqueta.</summary>
internal sealed class Dialogs(Func<FrameworkElement> root)
{
    private static Scheme S => Ambient.App;
    private ContentDialog? current;
    private Task closing = Task.CompletedTask;
    private Btn? ok;

    public bool Open => current != null;
    public void Close() => current?.Hide();

    /// <summary>Lo abre y espera a que se cierre. True si se aceptó.</summary>
    public async Task<bool> ShowAsync(DialogSpec spec)
    {
        current?.Hide();
        await closing;
        var (host, accepted) = (root(), false);
        var size = host.XamlRoot.Size;
        var dialog = current = new ContentDialog { XamlRoot = host.XamlRoot, RequestedTheme = host.ActualTheme, Background = S.Sheet, BorderBrush = S.Line, CornerRadius = new(8) };
        var over = S.Line;
        foreach (var (key, value) in new (string, object)[]
        {
            ("ContentDialogMaxWidth", 720.0), ("ContentDialogMinWidth", 0.0), ("ContentDialogMinHeight", 0.0), ("ContentDialogMaxHeight", 4000.0), ("ContentDialogPadding", new Thickness(0)), ("ContentDialogTitleMargin", new Thickness(0)),
            ("ContentDialogTopOverlay", Ambient.None), ("ContentDialogSeparatorThickness", new Thickness(0)), ("ContentDialogSmokeFill", new SolidColorBrush(Ambient.Rgb(0x140E12, .45))),
        }) dialog.Resources[key] = value;

        var title = Controls.Text(spec.Title, 19, 800, S.Ink, TextWrapping.Wrap, 25);
        (title.Margin, title.CharacterSpacing) = (new(24, 20, 24, 0), -16);
        AutomationProperties.SetHeadingLevel(title, AutomationHeadingLevel.Level1);
        AutomationProperties.SetName(dialog, spec.Title);
        var body = new Fitted(spec.Body, new(24, 8, 24, 20));

        void Accept()
        {
            if (spec.Accept?.Invoke() == false) return;
            accepted = true;
            dialog.Hide();
        }
        var buttons = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        if (spec.Cancel != null) { var cancel = Controls.Second(S, null, spec.Cancel, dialog.Hide); buttons.Children.Add(cancel.Fill(S.Chip, S.Press)); }
        ok = spec.Ok == null ? null : spec.Danger ? Controls.Danger(S, spec.Ok, Accept) : Controls.Solid(S, null, spec.Ok, Accept);
        if (ok != null) buttons.Children.Add(ok);
        var footer = new Grid { ColumnDefinitions = { Controls.Star(), Controls.Auto() }, Padding = new(24, 12, 24, 16), BorderBrush = S.Line, BorderThickness = new(0, 1, 0, 0), Children = { buttons.At(column: 1) } };
        if (spec.Extra is { } extra)
        {
            var b = Controls.Second(S, null, extra.Text, () => { dialog.Hide(); extra.Do(); });
            b.HorizontalAlignment = HorizontalAlignment.Left;
            footer.Children.Add(b.Fill(S.Chip, S.Press));
        }
        var all = new Grid
        {
            Width = Math.Min(spec.Width, size.Width - 48), MaxHeight = size.Height - 64, RowDefinitions = { Controls.AutoRow(), new RowDefinition(), Controls.AutoRow() },
            Children = { title, body.At(row: 1), footer.At(row: 2) },
        };
        void Resize(XamlRoot r, XamlRootChangedEventArgs _) => (all.Width, all.MaxHeight) = (Math.Min(spec.Width, r.Size.Width - 48), r.Size.Height - 64);
        // Entrar en un campo es lo mismo que el botón principal. En un buscador, no.
        all.KeyDown += (_, e) => { if (e.Key == VirtualKey.Enter && e.OriginalSource is TextBox { AcceptsReturn: false } t && (string?)t.Tag != "buscar" && ok is { IsEnabled: true }) { e.Handled = true; ok.Press(); } };
        dialog.Content = all;
        dialog.Opened += (_, _) => { Floating.Open.Add(all); FocusFirst(spec.Body); };
        // Un clic en el velo cierra, como Esc.
        dialog.PointerPressed += (_, e) => { var p = e.GetCurrentPoint(all).Position; if (p.X < 0 || p.Y < 0 || p.X > all.ActualWidth || p.Y > all.ActualHeight) dialog.Hide(); };
        host.XamlRoot.Changed += Resize;
        var done = new TaskCompletionSource();
        closing = done.Task;
        try { await dialog.ShowAsync(); }
        finally
        {
            host.XamlRoot.Changed -= Resize;
            Floating.Open.Remove(all);
            if (current == dialog) current = null;
            done.SetResult();
        }
        return accepted;
    }

    private void FocusFirst(DependencyObject body)
    {
        var (field, chosen) = ((Control?)null, (Control?)null);
        void Walk(DependencyObject e)
        {
            for (var i = 0; i < VisualTreeHelper.GetChildrenCount(e); i++)
            {
                var c = VisualTreeHelper.GetChild(e, i);
                if (c is TextBox t) field ??= t; else if (c is Btn { Role: Role.Radio, On: true } b) chosen ??= b; else Walk(c);
            }
        }
        Walk(body);
        (field ?? chosen ?? ok)?.Focus(FocusState.Programmatic);
    }
}
