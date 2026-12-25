using System.Diagnostics;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Markup;
using Nimbeat.Lab.Player;
using Nimbeat.Lab.Ui;

namespace Nimbeat.Lab;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        WinRT.ComWrappersSupport.InitializeComWrappers();
        Application.Start(start =>
        {
            SynchronizationContext.SetSynchronizationContext(new UiContext(DispatcherQueue.GetForCurrentThread()));
            new App(Options.Parse(args));
        });
    }
}

/// <summary>
/// Donde siguen los «await» de la interfaz. Si uno termina en una excepción, WinUI cierra la app sin decir cuál fue: aquí
/// se anota antes.
/// </summary>
internal sealed class UiContext(DispatcherQueue queue) : SynchronizationContext
{
    public override void Post(SendOrPostCallback work, object? state) => queue.TryEnqueue(() =>
    {
        SetSynchronizationContext(this);
        try { work(state); }
        catch (Exception e) { App.Crash(e); throw; }
    });

    public override void Send(SendOrPostCallback work, object? state) => throw new NotSupportedException();
    public override SynchronizationContext CreateCopy() => this;
}

/// <summary>
/// Lo que se puede pedir al abrir la app. Además de canciones y carpetas, unas opciones para las pruebas automáticas:
/// --muestra (los datos del prototipo, sin sonido), --pantalla cola|ruta|sonido|lista, --tema claro|oscuro,
/// --salida exclusivo|compartido|silencio, --desplazar (mide la lista), --informe archivo --segundos n (lo guarda y cierra).
/// </summary>
internal sealed record Options(IReadOnlyList<string> Songs, bool Sample, string Screen, bool? Dark, string Output, bool Scroll, string? Report, int Seconds)
{
    public static Options Parse(string[] args)
    {
        var songs = new List<string>();
        var (sample, scroll) = (false, false);
        var (screen, output) = ("", "");
        bool? dark = null;
        string? report = null;
        var seconds = 10;
        for (var i = 0; i < args.Length; i++)
        {
            string Value() => i + 1 < args.Length ? args[++i] : "";
            switch (args[i])
            {
                case "--muestra": sample = true; break;
                case "--desplazar": scroll = true; break;
                case "--pantalla": screen = Value(); break;
                case "--tema": dark = Value() == "oscuro"; break;
                case "--salida": output = Value(); break;
                case "--informe": report = Value(); break;
                case "--segundos": _ = int.TryParse(Value(), out seconds); break;
                default: songs.Add(args[i]); break;
            }
        }
        return new(songs, sample, screen, dark, output, scroll, report, seconds);
    }
}

/// <summary>La app, sin App.xaml: por eso entrega ella misma la información de los controles de WinUI.</summary>
internal sealed partial class App : Application, IXamlMetadataProvider
{
    private readonly Options options;
    private readonly Microsoft.UI.Xaml.XamlTypeInfo.XamlControlsXamlMetaDataProvider controls = new();
    private MainWindow? window;

    public App(Options options)
    {
        this.options = options;
        UnhandledException += (_, e) => Crash(e.Exception);
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Crash(e.ExceptionObject as Exception);
    }

    public IXamlType GetXamlType(Type type) => controls.GetXamlType(type);
    public IXamlType GetXamlType(string fullName) => controls.GetXamlType(fullName);
    public XmlnsDefinition[] GetXmlnsDefinitions() => controls.GetXmlnsDefinitions();

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        Resources.MergedDictionaries.Add(new XamlControlsResources());
        // En Ambient el acento es la tinta (02-sistema-de-diseno.md, 1.1), también en los controles de WinUI.
        Resources["SystemAccentColorLight2"] = Ambient.Rgb(0xF5EEF2);
        Resources["SystemAccentColorDark1"] = Ambient.Rgb(0x1B1418);
        window = new MainWindow(options);
        window.Activate();
    }

    // Sin esto, una app sin consola se cierra sin decir por qué.
    public static void Crash(Exception? e)
    {
        try { File.WriteAllText(Path.Combine(Path.GetTempPath(), "nimbeat-lab-error.txt"), $"{DateTime.Now:s}\n{e}"); }
        catch (IOException) { }
        Debug.WriteLine(e);
    }
}
