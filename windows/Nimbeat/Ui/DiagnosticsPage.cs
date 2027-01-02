using System.Diagnostics;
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
internal sealed partial class DiagnosticsPage : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private const int Shown = 2, ShownAll = 200;
    private readonly Services app;
    private readonly FilePlayer player;
    private readonly Notice notice;
    private readonly TextBlock cuts = Value(), buffer = Value(), processor = Value(), memory = Value();
    private readonly TextBlock report = Mono(), log = Mono(), events = Controls.Text("", 13, 400, S.Muted, TextWrapping.Wrap);
    private readonly Button toggle;
    private readonly TextBlock toggleText = Controls.Text("", 13, 700, S.Ink);
    private readonly DispatcherTimer refresh = new() { Interval = TimeSpan.FromSeconds(1) };
    private (TimeSpan Busy, long At) before = (Process.GetCurrentProcess().TotalProcessorTime, Stopwatch.GetTimestamp());
    private bool open;

    public DiagnosticsPage(Services app, FilePlayer player, Notice notice, Action back)
    {
        (this.app, this.player, this.notice) = (app, player, notice);
        toggle = Controls.Link(S, toggleText, () => { open = !open; ShowLog(); });

        var head = new Grid { ColumnSpacing = 14, MinHeight = 32, Margin = new Thickness(0, 0, 0, 8) };
        foreach (var width in new[] { GridLength.Auto, new GridLength(1, GridUnitType.Star), GridLength.Auto }) head.ColumnDefinitions.Add(new ColumnDefinition { Width = width });
        head.Children.Add(Controls.Plain(S, Icons.Draw(Icons.Back, S.Ink, 18), Tx.back, back, 32));
        head.Children.Add(new StackPanel { Children = { Controls.Text(Tx.diagnostics, 22, 700, S.Ink), Controls.Text(Tx.diag_sub, 13, 400, S.Muted, TextWrapping.Wrap) } }.At(column: 1));
        head.Children.Add(new StackPanel
        {
            Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center,
            Children = { Controls.Small(S, Icons.Copies, Tx.diag_copy, () => _ = CopyAsync()), Controls.Small(S, Icons.Download, Tx.diag_save, () => _ = SaveAsync()) },
        }.At(column: 2));

        var column = new StackPanel { Padding = new Thickness(20, 14, 20, 26) };
        column.Children.Add(head);
        column.Children.Add(Facts((Tx.cuts, cuts), (Tx.buffer, buffer), (Tx.diag_cpu, processor), (Tx.diag_mem, memory)));
        column.Children.Add(Label(Tx.diag_report));
        column.Children.Add(Block(report, Tx.diag_report));
        column.Children.Add(Hint(Tx.diag_report_body));
        var bar = new Grid { Children = { Label(Tx.diag_log), toggle } };
        (toggle.HorizontalAlignment, toggle.VerticalAlignment) = (HorizontalAlignment.Right, VerticalAlignment.Bottom);
        column.Children.Add(bar);
        column.Children.Add(Block(log, Tx.diag_log));
        events.Margin = new Thickness(0, 8, 0, 0);
        column.Children.Add(events);

        // Hasta 940 de ancho y pegado a la izquierda. Lo limita la columna: con MaxWidth en el contenido, el ScrollViewer lo corre y lo corta.
        var wide = new Grid { Children = { column } };
        wide.ColumnDefinitions.Add(new ColumnDefinition { MaxWidth = 940 });
        var scroll = new ScrollViewer { Content = wide, Margin = new Thickness(0, 44, 0, 0), HorizontalScrollMode = ScrollMode.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled };
        Content = new Grid { Children = { new MeshBackground(player: false), scroll } };
        refresh.Tick += (_, _) => Refresh();
        Loaded += (_, _) => { Refresh(); ShowLog(); refresh.Start(); };
        Unloaded += (_, _) => refresh.Stop();
    }

    private void Refresh()
    {
        var s = player.Stats;
        cuts.Text = Fmt.Number(s?.Underruns ?? 0);
        buffer.Text = s?.Output == null ? "–" : Fmt.Percent(s.BufferLevel);
        memory.Text = Fmt.Size(Measures.Memory());
        var now = (Busy: Process.GetCurrentProcess().TotalProcessorTime, At: Stopwatch.GetTimestamp());
        var passed = Stopwatch.GetElapsedTime(before.At, now.At);
        processor.Text = Tx.Typeset(passed.TotalMilliseconds < 200 ? "0 %" : Fmt.Decimal(100 * (now.Busy - before.Busy) / passed / Environment.ProcessorCount) + " %");
        before = now;
        report.Text = string.Join('\n', Reports.Now(player));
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

    private static TextBlock Value() { var t = Controls.Text("", 14.5, 700, S.Ink); t.Margin = new Thickness(0, 3, 0, 0); return t; }

    private static TextBlock Mono() => new()
    {
        FontFamily = Ambient.Mono, FontSize = 12, LineHeight = 20, Foreground = S.Ink, TextWrapping = TextWrapping.Wrap, IsTextSelectionEnabled = true,
    };

    private static TextBlock Label(string text) { var t = Controls.Text(text, 12.5, 700, S.Muted); t.Margin = new Thickness(0, 14, 0, 6); return t; }
    private static TextBlock Hint(string text) { var t = Controls.Text(text, 13, 400, S.Muted, TextWrapping.Wrap); t.Margin = new Thickness(0, 8, 0, 0); return t; }

    private static Border Block(TextBlock text, string name)
    {
        AutomationProperties.SetName(text, name);
        return new() { Child = text, Background = S.Glass, BorderBrush = S.GlassLine, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(8), Padding = new Thickness(18, 16, 18, 16) };
    }

    /// <summary>Datos en una fila, separados por una línea (<c>.facts</c>): el primero, más ancho.</summary>
    private static Border Facts(params ReadOnlySpan<(string Name, TextBlock Value)> facts)
    {
        var row = new Grid();
        for (var i = 0; i < facts.Length; i++)
        {
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(i == 0 ? 1.9 : 1, GridUnitType.Star) });
            row.Children.Add(new Border
            {
                Padding = new Thickness(16, 11, 16, 12), BorderBrush = S.GlassLine, BorderThickness = new Thickness(i == 0 ? 0 : 1, 0, 0, 0),
                Child = new StackPanel { Children = { Controls.Text(facts[i].Name, 12.5, 400, S.Muted), facts[i].Value } },
            }.At(column: i));
        }
        return new() { Child = row, Background = S.Glass, BorderBrush = S.GlassLine, BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(8), Margin = new Thickness(0, 0, 0, 12) };
    }
}
