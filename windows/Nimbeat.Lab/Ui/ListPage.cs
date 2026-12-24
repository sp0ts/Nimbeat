using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Nimbeat.Lab.Player;

namespace Nimbeat.Lab.Ui;

/// <summary>10.000 canciones inventadas con portada, para probar el desplazamiento, y el minirreproductor de vidrio encima.</summary>
internal sealed partial class ListPage : UserControl
{
    private const int Count = 10_000;
    private static readonly Scheme S = Ambient.App;
    private static readonly string[] First = ["Un millón", "La noche", "El río", "Dos luces", "Cerca", "Otra calle", "Mil voces", "El último tren", "Sobre el mar", "Invierno"];
    private static readonly string[] Second = ["de años luz", "que vuelve", "de papel", "en silencio", "sin apuro", "bajo la lluvia", "de enero", "y después", "a lo lejos", "del sur"];
    private static readonly string[] Artists = ["Los Faros", "Marea Alta", "Clara Vidal", "Radio Norte", "Puente Viejo", "Las Horas", "Tomás Rey"];
    private static readonly string[] Formats = ["FLAC 16/44,1", "FLAC 24/96", "ALAC 24/48", "DSD64", "MP3 320"];

    private readonly LabPlayer player;
    private readonly Grid holder = new();
    private readonly TextBlock miniTitle = Controls.Text("", 14, 800, S.Ink), miniArtist = Controls.Text("", 12.5, 500, S.Muted);
    private readonly Button miniPlay;
    private bool? shownPlaying;
    private SongRows? rows;
    private Task? loading;

    public ListPage(LabPlayer player, Action back)
    {
        this.player = player;
        var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { Controls.Text("Lista de prueba", 24, 800, S.Ink), Controls.Text("10.000 canciones inventadas", 13.5, 500, S.Muted) } };
        var head = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 14, Margin = new Thickness(20, 0, 20, 12) };
        head.Children.Add(Controls.Glass(S, Icons.Draw(Icons.Back, S.Ink), "Volver a Reproduciendo", back, 44, 44));
        head.Children.Add(texts);

        miniPlay = Controls.Solid(S, new Grid(), "Reproducir", () => player.TogglePlay(), 48, 48);
        var mini = new Grid { ColumnSpacing = 12, Padding = new Thickness(18, 8, 8, 8) };
        mini.ColumnDefinitions.Add(new ColumnDefinition());
        mini.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        mini.Children.Add(new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { miniTitle, miniArtist } });
        mini.Children.Add(miniPlay.At(column: 1));
        var glass = Controls.Floating(mini, 32);
        glass.VerticalAlignment = VerticalAlignment.Bottom;
        glass.MaxWidth = 560;
        glass.Margin = new Thickness(20, 0, 20, 20);

        var root = new Grid { Padding = new Thickness(0, 44, 0, 0) };
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition());
        root.Children.Add(head);
        root.Children.Add(holder.At(row: 1));
        root.Children.Add(glass.At(row: 1));
        Content = new Grid { Children = { new MeshBackground(player: false), root } };
        Refresh();
    }

    /// <summary>Crea las portadas la primera vez y muestra la lista.</summary>
    public Task LoadAsync() => loading ??= BuildAsync();

    private async Task BuildAsync()
    {
        var waiting = Controls.Text("Preparando 120 portadas…", 14.5, 500, S.Muted);
        waiting.HorizontalAlignment = HorizontalAlignment.Center;
        waiting.VerticalAlignment = VerticalAlignment.Center;
        holder.Children.Add(waiting);
        var dir = await Covers.GenerateAsync();
        rows = new SongRows(S, Count, i => new RowData(
            $"{First[i % First.Length]} {Second[i / First.Length % Second.Length]} · {i + 1}",
            $"{Artists[i % Artists.Length]} · {Formats[i % Formats.Length]}",
            $"{2 + i % 5}:{i * 7 % 60:00}",
            Path.Combine(dir, $"{i * 31 % Covers.Generated}.jpg")), _ => { }, new Thickness(12, 0, 20, 110));
        holder.Children.Clear();
        holder.Children.Add(rows);
    }

    public void Refresh()
    {
        miniTitle.Text = player.Current?.Title ?? "Nada sonando";
        miniArtist.Text = player.Current?.Artist ?? "";
        miniArtist.Visibility = miniArtist.Text.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
        if (shownPlaying == player.Playing) return;
        shownPlaying = player.Playing;
        miniPlay.Content = Icons.Draw(player.Playing ? Icons.Pause : Icons.Play, S.Base, 22);
    }

    /// <summary>
    /// Recorre la lista durante 6 s a velocidad creciente y mide el tiempo entre cuadros en el hilo de la interfaz. Devuelve
    /// el resumen para el informe. El desplazamiento con la rueda lo mueve otro hilo de Windows, así que es más exigente.
    /// </summary>
    public async Task<string> MeasureAsync()
    {
        await LoadAsync();
        await Task.Delay(800);
        var scroller = rows!.Scroller;
        var frames = new List<double>();
        var done = new TaskCompletionSource();
        var clock = System.Diagnostics.Stopwatch.StartNew();
        double last = 0, offset = 0;
        void Step(object? sender, object e)
        {
            var now = clock.Elapsed.TotalMilliseconds;
            var delta = now - last;
            last = now;
            if (now > 300) frames.Add(delta);   // el primer tramo es el arranque
            offset += delta * (1 + now / 1500);  // de 1.000 a 5.000 px por segundo
            scroller.ChangeView(null, offset, null, disableAnimation: true);
            if (now > 6000) done.TrySetResult();
        }
        CompositionTarget.Rendering += Step;
        await done.Task;
        CompositionTarget.Rendering -= Step;
        frames.Sort();
        var typical = frames[frames.Count / 2];
        var slow = frames.Count(f => f > typical * 1.5);
        return $"{1000 / typical:0} cuadros por segundo, {slow} de {frames.Count} tarde, 95 % en {frames[frames.Count * 95 / 100]:0.0} ms, peor {frames[^1]:0.0} ms";
    }
}
