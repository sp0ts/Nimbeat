using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Engine;
using Nimbeat.Player;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>El panel de prueba: salida, modo, DSD, volumen, red lenta, mediciones e informe. Flota a la derecha.</summary>
internal sealed partial class SoundPanel : UserControl
{
    private static readonly Scheme S = Ambient.App;
    private readonly FilePlayer player;
    private readonly RadioButtons devices = new(), modes = new();
    private readonly ToggleSwitch dsd = Switch("Convertir el DSD a PCM", "No", "Sí");
    private readonly ComboBox slow = new() { HorizontalAlignment = HorizontalAlignment.Stretch };
    private readonly Slider volume = Controls.Bar(S, "Volumen digital", 100);
    private readonly TextBlock volumeText = Controls.Text("", 12.5, 500, S.Muted), measures = Controls.Text("", 13, 500, S.Ink, TextWrapping.Wrap);
    private readonly DispatcherTimer refresh = new() { Interval = TimeSpan.FromSeconds(1) };
    private readonly int[] speeds = [0, 2000, 500, 200];
    private List<Device> found = [];
    private readonly bool safe;
    private bool loading;

    public SoundPanel(FilePlayer player, Action close, Action testScroll, Action openReport, bool safe)
    {
        (this.player, this.safe) = (player, safe);
        Width = 380;
        var column = new StackPanel { Spacing = 12, Padding = new Thickness(20, 16, 20, 20) };
        var head = new Grid { Children = { Controls.Text("Sonido y prueba", 20, 800, S.Ink) } };
        var x = Controls.Glass(S, Icons.Draw(Icons.Close, S.Ink, 18), "Cerrar", close, 40, 40);
        x.HorizontalAlignment = HorizontalAlignment.Right;
        ((TextBlock)head.Children[0]).VerticalAlignment = VerticalAlignment.Center;
        head.Children.Add(x);
        column.Children.Add(head);

        AutomationProperties.SetName(devices, "Dispositivo");
        AutomationProperties.SetName(modes, "Modo");
        modes.Items.Add(Option("Exclusivo", "Directo al DAC, a la frecuencia de la canción"));
        modes.Items.Add(Option("Compartido", "Con el mezclador de Windows y las demás apps"));
        foreach (var speed in speeds) slow.Items.Add(speed == 0 ? "Apagada" : $"{speed} KB/s");
        AutomationProperties.SetName(slow, "Red lenta");

        Section(column, "Salida", devices);
        Section(column, "Modo", modes);
        Section(column, "DSD", dsd);
        Section(column, "Volumen digital", new StackPanel { Children = { volume, volumeText } });
        Section(column, "Red lenta", slow);
        Section(column, "Mediciones", measures);
        column.Children.Add(Wide(Controls.Glass(S, Controls.Text("Medir el desplazamiento", 13.5, 700, S.Ink), "Medir el desplazamiento", testScroll)));
        column.Children.Add(Wide(Controls.Solid(S, Controls.Text(Tx.diagnostics, 13.5, 800, S.Base), Tx.diagnostics, openReport, 44)));

        Content = Controls.Floating(new ScrollViewer { Content = column }, 28);

        devices.SelectionChanged += (_, _) => Apply();
        modes.SelectionChanged += (_, _) => Apply();
        dsd.Toggled += (_, _) => Apply();
        slow.SelectionChanged += (_, _) => { if (!loading) _ = player.SetSlowAsync(speeds[Math.Max(0, slow.SelectedIndex)]); };
        volume.ValueChanged += (_, _) => { if (!loading) player.Volume = volume.Value / 100; ShowVolume(); };
        refresh.Tick += (_, _) => ShowMeasures();
        Loaded += (_, _) => refresh.Start();
        Unloaded += (_, _) => refresh.Stop();
    }

    /// <summary>Busca los dispositivos y muestra lo que está en uso.</summary>
    public async Task LoadAsync()
    {
        ShowMeasures();
        found = safe ? [] : await Task.Run(AudioEngine.Devices);
        loading = true;
        devices.Items.Clear();
        devices.Items.Add(Option("Predeterminado", found.Find(d => d.IsDefault)?.Name ?? "Windows no tiene una salida de audio"));
        foreach (var d in found) devices.Items.Add(Option(d.Name, ""));
        devices.SelectedIndex = player.Device == null ? 0 : found.FindIndex(d => d.Id == player.Device.Id) + 1;
        modes.SelectedIndex = player.Mode == OutputMode.Shared ? 1 : 0;
        dsd.IsOn = player.DsdToPcm;
        slow.SelectedIndex = Array.IndexOf(speeds, player.SlowKilobytes);
        volume.Value = player.Volume * 100;
        loading = false;
        ShowVolume();
    }

    private void Apply()
    {
        if (loading || devices.SelectedIndex < 0 || modes.SelectedIndex < 0) return;
        var device = devices.SelectedIndex == 0 ? null : found[devices.SelectedIndex - 1];
        _ = player.SetOutputAsync(device, modes.SelectedIndex == 0 ? OutputMode.Exclusive : OutputMode.Shared, dsd.IsOn);
    }

    private void ShowVolume() => volumeText.Text = volume.Value >= 100 ? "100 %: la señal queda intacta" : $"{volume.Value:0} %: ya no es bit-perfect";

    private void ShowMeasures()
    {
        var o = player.Stats?.Output;
        var audio = o == null ? "" : $"\nCortes: {player.Stats!.Underruns} · Tarde: {o.Late}" +
            (o.MeasuredRate > 0 ? $"\nFrecuencia medida: {o.MeasuredRate:0} Hz" : "");
        measures.Text = $"Arranque: {player.Measures.StartupMs:0} ms\nMemoria: {Measures.Memory() / 1048576.0:0} MB\nDesplazamiento: {player.Measures.Scrolling ?? "sin medir"}{audio}";
    }

    private static void Section(StackPanel column, string name, FrameworkElement content)
    {
        var card = Controls.Card(S, new StackPanel { Spacing = 6, Children = { Controls.Text(name, 12.5, 800, S.Muted), content } }, 20);
        column.Children.Add(card);
    }

    private static Button Wide(Button b) { b.HorizontalAlignment = HorizontalAlignment.Stretch; return b; }

    private static ToggleSwitch Switch(string name, string off, string on)
    {
        var t = new ToggleSwitch { Header = name, OffContent = off, OnContent = on, FontFamily = Ambient.Font(500) };
        AutomationProperties.SetName(t, name);
        return t;
    }

    private static StackPanel Option(string name, string detail)
    {
        var p = new StackPanel { Children = { Controls.Text(name, 14, 700, S.Ink, TextWrapping.Wrap) } };
        if (detail.Length > 0) p.Children.Add(Controls.Text(detail, 12.5, 500, S.Muted, TextWrapping.Wrap));
        AutomationProperties.SetName(p, name);
        return p;
    }
}
