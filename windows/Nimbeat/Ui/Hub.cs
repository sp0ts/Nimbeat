using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Navigation;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Shell;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Lo que está elegido en una lista o una cuadrícula. Solo una tiene algo elegido a la vez: la última que se tocó.</summary>
internal interface IPicked
{
    int Count { get; }
    /// <summary>Lo elegido son álbumes, no canciones.</summary>
    bool Albums { get; }
    Task<IReadOnlyList<SongRow>> SongsAsync();
    /// <summary>Cuánto duran, sin esperar.</summary>
    (int Songs, long Ms) Length { get; }
    Origin From { get; }
    void Clear();
    void All();
}

/// <summary>
/// Lo que comparten el marco y las pantallas: la app, el reproductor, el historial, las acciones, los avisos y los diálogos. Vive mientras vive la ventana; las pantallas
/// se vuelven a crear al cambiar el idioma y lo reciben en su constructor.
/// </summary>
internal sealed class Hub
{
    private readonly DispatcherQueue queue = DispatcherQueue.GetForCurrentThread();
    private IPicked? picked;

    public Hub(MainWindow window, Services app, FilePlayer files)
    {
        (Window, App) = (window, app);
        Player = new Playback(this, files);
        Library = new LibraryData(this);
        Places = new History(new(Pages.First));
        Snack = new Snack(() => window.Root, () => window.Foot);
        Dialogs = new Dialogs(() => window.Root);
        Do = new Acts(this);
    }

    public MainWindow Window { get; }
    public Services App { get; }
    public AppSettings Settings => App.Settings;
    public Playback Player { get; }
    public LibraryData Library { get; }
    public History Places { get; }
    public Snack Snack { get; }
    public Dialogs Dialogs { get; }
    /// <summary>Todo lo que se puede hacer en la app.</summary>
    public Acts Do { get; }

    /// <summary>Lo elegido ahora, o null. Las pantallas lo ponen; la barra de estado y la de selección lo leen.</summary>
    public IPicked? Picked
    {
        get => picked is { Count: > 0 } ? picked : null;
        set
        {
            if (picked != value && value != null) picked?.Clear();
            picked = value;
            PickedChanged?.Invoke();
        }
    }
    public event Action? PickedChanged;
    /// <summary>La lista que se ve, para Ctrl + A cuando el foco no está en ninguna.</summary>
    public IPicked? List { get; set; }

    /// <summary>Va a una pantalla. Si no existe todavía, no hace nada: los botones que llevan a ella no se muestran (<see cref="Pages.Has"/>).</summary>
    public bool Go(string page, string id = "", string part = "", string query = "", Action? change = null)
    {
        if (!Pages.Has(page)) return false;
        var moved = Places.Go(new(page, id, part, query));
        change?.Invoke();
        return moved;
    }
    public bool Go(string page, long id, string part = "") => Go(page, Place.Key(id), part);

    /// <summary>
    /// Corre algo que puede fallar o esperar, desde un botón. Lo que falle queda en el registro y se dice en pantalla con su código; nunca cierra la app.
    /// </summary>
    public async void Run(Func<Task> work)
    {
        try { await work(); }
        catch (OperationCanceledException) { }   // se dejó de necesitar
        catch (Exception e) { Snack.Show(Tx.action_failed, Tx.error_code(Log.Error(Area.Interface, "Falló una acción de la interfaz", e))); }
    }

    /// <summary>En el hilo de la interfaz, en cuanto pueda.</summary>
    public void Later(Action work) => queue.TryEnqueue(() => work());
    public DispatcherQueue Queue => queue;
    public FrameworkElement Root => Window.Root;
}
