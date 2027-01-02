using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Controls.Primitives;
using Nimbeat.Texts;
using Windows.Foundation;

namespace Nimbeat.Ui;

/// <summary>
/// El aviso que aparece abajo al centro, a veces con «Deshacer». Uno a la vez; el lector de pantalla lo lee solo. Si ahí hay un panel o un diálogo, se corre al lado libre
/// o sube bajo la barra de título (<c>placeSnack</c>).
/// </summary>
internal sealed class Snack
{
    private static Scheme S => Ambient.App;
    private readonly Func<FrameworkElement> root;
    private readonly Func<double> foot;
    private readonly DispatcherTimer leave = new() { Interval = TimeSpan.FromMilliseconds(5200) };
    private Popup? popup;

    /// <param name="foot">El alto de lo que hay abajo: el reproductor y la barra de estado.</param>
    public Snack(Func<FrameworkElement> root, Func<double> foot)
    {
        (this.root, this.foot) = (root, foot);
        leave.Tick += (_, _) => Hide();
    }

    /// <summary>Un aviso corto, que se va solo.</summary>
    public void Say(string text, Action? undo = null) => Show(text, "", undo == null ? null : (Tx.undo, undo));

    /// <param name="stays">Queda hasta que la persona lo cierre.</param>
    public void Show(string title, string body = "", (string Text, Action Do)? action = null, bool stays = false)
    {
        Hide();
        var host = root();
        if (host.XamlRoot == null) return;
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 2, Children = { Controls.Text(title, 13.5, body.Length > 0 ? 700 : 600, S.OnPrimary, TextWrapping.Wrap, 20) } };
        if (body.Length > 0) texts.Children.Add(Controls.Text(body, 13, 500, S.OnPrimary, TextWrapping.Wrap, 18));
        var row = new Grid { ColumnSpacing = 6, ColumnDefinitions = { Controls.Star(), Controls.Auto(), Controls.Auto() }, Children = { texts } };
        if (action is { } a)
        {
            var label = Controls.Text(a.Text, 13.5, 800, S.OnPrimary);
            label.TextDecorations = Windows.UI.Text.TextDecorations.Underline;
            var b = new Btn(label, a.Text, () => { Hide(); a.Do(); }) { Height = Metrics.H(30), Padding = new(12, 0, 12, 0), FocusVisualPrimaryBrush = S.OnPrimary, FocusVisualMargin = new(1) };
            row.Children.Add(b.At(column: 1));
        }
        if (stays) row.Children.Add(Controls.Icon(S, Icons.Close, Tx.close, Hide, 28, 15, ink: S.OnPrimary).At(column: 2));
        var box = new Border
        {
            Child = row, Background = S.Ink, CornerRadius = new(6), Padding = new(14, 4, action == null && !stays ? 14 : 6, 4), MinHeight = Metrics.H(38), MaxWidth = Math.Min(620, host.XamlRoot.Size.Width * .8), RequestedTheme = host.ActualTheme,
        };
        AutomationProperties.SetLiveSetting(box, AutomationLiveSetting.Polite);
        AutomationProperties.SetName(box, $"{title} {body}".Trim());
        popup = new Popup { Child = box, XamlRoot = host.XamlRoot, ShouldConstrainToRootBounds = true };
        var mine = popup;
        box.SizeChanged += (_, _) => { if (popup == mine) Place(); };
        popup.IsOpen = true;
        Motion.Enter(box, 8, 200);
        FrameworkElementAutomationPeer.CreatePeerForElement(box)?.RaiseAutomationEvent(AutomationEvents.LiveRegionChanged);
        leave.Stop();
        if (!stays) leave.Start();
    }

    public void Hide()
    {
        leave.Stop();
        if (popup != null) popup.IsOpen = false;
        popup = null;
    }

    /// <summary>También al cambiar el tamaño de la ventana.</summary>
    public void Place()
    {
        if (popup?.Child is not FrameworkElement { ActualWidth: > 0 } box) return;
        var (w, h) = (popup.XamlRoot.Size.Width, popup.XamlRoot.Size.Height);
        var (x, y) = ((w - box.ActualWidth) / 2, h - foot() - 12 - box.ActualHeight);
        var others = Floating.Open.Where(e => e.XamlRoot != null).Select(e => e.TransformToVisual(null).TransformBounds(new(0, 0, e.ActualWidth, e.ActualHeight))).ToList();
        Rect? Hit() { foreach (var o in others) if (x < o.Right && x + box.ActualWidth > o.Left && y < o.Bottom && y + box.ActualHeight > o.Top) return o; return null; }
        if (Hit() is { } hit)
        {
            if (Math.Max(hit.Left, w - hit.Right) >= 260) x = hit.Left > w - hit.Right ? (hit.Left - box.ActualWidth) / 2 : hit.Right + (w - hit.Right - box.ActualWidth) / 2;
            x = Math.Clamp(x, 12, Math.Max(12, w - box.ActualWidth - 12));
            if (Hit() != null) (x, y) = ((w - box.ActualWidth) / 2, 47);
        }
        (popup.HorizontalOffset, popup.VerticalOffset) = (x, y);
    }
}
