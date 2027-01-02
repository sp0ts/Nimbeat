using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Un aviso que flota abajo al centro, con una acción si hace falta. Muestra uno a la vez; el lector de pantalla lo lee solo.</summary>
internal sealed partial class Notice : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly DispatcherTimer leave = new() { Interval = TimeSpan.FromSeconds(6) };

    public Notice()
    {
        (HorizontalAlignment, VerticalAlignment) = (HorizontalAlignment.Center, VerticalAlignment.Bottom);
        (MaxWidth, Margin, Visibility) = (620, new Thickness(20, 0, 20, 24), Visibility.Collapsed);
        AutomationProperties.SetLiveSetting(this, AutomationLiveSetting.Polite);
        leave.Tick += (_, _) => Hide();
    }

    /// <param name="stays">Queda hasta que la persona lo cierre.</param>
    public void Show(string title, string body = "", (string Text, Action Do)? action = null, bool stays = false)
    {
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 2, Children = { Controls.Text(title, 13.5, 700, S.Ink, TextWrapping.Wrap) } };
        if (body.Length > 0) texts.Children.Add(Controls.Text(body, 13, 500, S.Muted, TextWrapping.Wrap));
        var row = new Grid { ColumnSpacing = 12, Padding = new Thickness(16, 10, 10, 10) };
        row.ColumnDefinitions.Add(new ColumnDefinition());
        for (var i = 0; i < 2; i++) row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        row.Children.Add(texts);
        if (action is { } a) row.Children.Add(Controls.Small(S, null, a.Text, () => { Hide(); a.Do(); }).At(column: 1));
        row.Children.Add(Controls.Plain(S, Icons.Draw(Icons.Close, S.Ink, 16), Tx.close, Hide, 32).At(column: 2));
        Content = Controls.Floating(row, 8);
        Visibility = Visibility.Visible;
        AutomationProperties.SetName(this, $"{title} {body}");
        FrameworkElementAutomationPeer.FromElement(this)?.RaiseAutomationEvent(AutomationEvents.LiveRegionChanged);
        leave.Stop();
        if (!stays) leave.Start();
    }

    public void Hide() { leave.Stop(); Visibility = Visibility.Collapsed; }
}
