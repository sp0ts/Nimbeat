using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Diagnostics;
using Nimbeat.Player;
using Nimbeat.Shell;
using Nimbeat.Texts;
using Windows.ApplicationModel.DataTransfer;

namespace Nimbeat.Ui;

/// <summary>Diagnóstico (<c>#diagnostico</c> en la maqueta): cómo va el motor, el informe y el registro, para copiarlos o guardarlos.</summary>
internal sealed partial class DiagnosticsPage : SettingsPage
{
    private const int Shown = 2, ShownAll = 200;
    private readonly Services app;
    private readonly Playback player;
    private Snack notice => Hub.Snack;
    private readonly TextBlock report = Mono(), log = Mono(), events = Controls.Text("", 13, 400, S.Muted, TextWrapping.Wrap);
    private readonly Btn toggle;
    private readonly TextBlock toggleText = Controls.Text("", 13, 700, S.Ink);
    private readonly DispatcherTimer refresh = new() { Interval = TimeSpan.FromSeconds(1) };
    private bool open;

    public DiagnosticsPage(Hub hub, Navigation.Place place) : base(hub, place, "ajustes-avanzado")
    {
        (app, player) = (hub.App, hub.Player);
        toggle = new Btn(toggleText, "", () => { open = !open; ShowLog(); }, Role.Link) { Underlined = toggleText, MinHeight = 26 };
        var bar = new Grid { Children = { Controls.Label(Tx.diag_log, S, 14, 6), toggle } };
        (toggle.HorizontalAlignment, toggle.VerticalAlignment) = (HorizontalAlignment.Right, VerticalAlignment.Bottom);
        events.Margin = new Thickness(0, 8, 0, 0);
        Show(Tx.diagnostics, Tx.diag_sub, Controls.Row(8, Controls.Second(S, Icons.Copies, Tx.diag_copy, () => hub.Run(CopyAsync), small: true), Controls.Second(S, Icons.Download, Tx.diag_save, () => hub.Run(SaveAsync), small: true)),
            ("ajustes-avanzado", Tx.settings_advanced), new EngineFacts(hub), Controls.Label(Tx.diag_report, S, 14, 6), Block(report, Tx.diag_report), Controls.Hint(Tx.diag_report_body, S), bar, Block(log, Tx.diag_log), events);
        refresh.Tick += (_, _) => Refresh();
        Loaded += (_, _) => { Refresh(); ShowLog(); refresh.Start(); };
        Unloaded += (_, _) => refresh.Stop();
    }

    private void Refresh()
    {
        report.Text = string.Join('\n', Reports.Now(player.Music));
        ShowLog();
    }

    // Lo más nuevo arriba, como en la maqueta.
    private void ShowLog()
    {
        toggleText.Text = open ? Tx.diag_hide : Tx.diag_show;
        AutomationProperties.SetName(toggle, toggleText.Text);
        var lines = Log.Last(open ? ShownAll : Shown);
        lines.Reverse();
        log.Text = string.Join('\n', lines.Select(l => $"{l.At:HH:mm:ss}  {Log.Name(l.Area),-8} {(l.Level == Level.Info ? "" : Log.LevelName(l.Level) + " ")}{(l.Code.Length > 0 ? l.Code + "  " : "")}{l.Text}"));
        events.Text = Tx.diag_events(Log.Count);
        events.Visibility = open ? Visibility.Collapsed : Visibility.Visible;
    }

    private async Task CopyAsync()
    {
        var parts = await Reports.FullAsync(app, player);
        parts.Add(new("Registro", [.. Log.Last().Select(Log.Format)]));
        var data = new DataPackage();
        data.SetText(DiagnosticReport.Text(parts));
        Clipboard.SetContent(data);
        Clipboard.Flush();   // que siga en el portapapeles al cerrar la app
        notice.Show(Tx.diag_copied);
    }

    private async Task SaveAsync()
    {
        try
        {
            var parts = await Reports.FullAsync(app, player);
            app.Settings.Flush();
            var folder = Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments);
            var zip = await Task.Run(() => DiagnosticReport.Save(app.Paths, folder, parts, app.Settings.ForReport()));
            notice.Show(Tx.diag_saved, Path.GetFileName(zip));
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { notice.Show(Tx.report_failed(Log.Error(Area.App, "No se pudo guardar el informe", e)), stays: true); }
    }

    // ------------------------------------------------------------- piezas

    private static TextBlock Mono() => new()
    {
        FontFamily = Ambient.Mono, FontSize = 12, LineHeight = 20, Foreground = S.Ink, TextWrapping = TextWrapping.Wrap, IsTextSelectionEnabled = true,
    };

    private static Border Block(TextBlock text, string name)
    {
        AutomationProperties.SetName(text, name);
        return new() { Child = text, Background = S.Glass, BorderBrush = S.GlassLine, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(8), Padding = new Thickness(18, 16, 18, 16) };
    }
}
