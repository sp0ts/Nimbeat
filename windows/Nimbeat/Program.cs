using System.Globalization;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Markup;
using Nimbeat.Diagnostics;
using Nimbeat.Shell;
using Nimbeat.Ui;

namespace Nimbeat;

internal static class Program
{
    /// <summary>Con qué código termina la app. Distinto de 0 si el recorrido encontró errores.</summary>
    public static int ExitCode { get; set; }

    [STAThread]
    private static int Main(string[] args)
    {
        // Los números que se leen y se escriben por dentro no dependen del PC; los que se muestran pasan por Fmt.
        CultureInfo.CurrentCulture = CultureInfo.DefaultThreadCurrentCulture = CultureInfo.InvariantCulture;
        var options = Options.Parse(args);
        if (options.Report) return Reports.SaveWithoutApp(options);

        var services = new Services(options);
        AppDomain.CurrentDomain.UnhandledException += (_, e) => Crash(services, e.ExceptionObject as Exception, "Excepción sin atender");
        TaskScheduler.UnobservedTaskException += (_, e) => { Log.Error(Area.App, "Una tarea falló y nadie la esperaba", e.Exception); e.SetObserved(); };
        WinRT.ComWrappersSupport.InitializeComWrappers();
        Application.Start(_ =>
        {
            SynchronizationContext.SetSynchronizationContext(new UiContext(DispatcherQueue.GetForCurrentThread(), services));
            new App(services);
        });
        services.Close();
        return ExitCode;
    }

    /// <summary>La app se va a cerrar por esta excepción: se guarda antes de cualquier otra cosa. Al volver a abrir, la app lo dice.</summary>
    public static void Crash(Services services, Exception? e, string where)
    {
        services.Sessions.Caught(e);
        Log.Error(Area.App, where + ": la app se cierra", e);
    }
}

/// <summary>
/// Donde siguen los «await» de la interfaz. Si uno termina en una excepción, WinUI cierra la app sin decir cuál fue: aquí
/// se anota antes.
/// </summary>
internal sealed class UiContext(DispatcherQueue queue, Services services) : SynchronizationContext
{
    public override void Post(SendOrPostCallback work, object? state) => queue.TryEnqueue(() =>
    {
        SetSynchronizationContext(this);
        try { work(state); }
        catch (Exception e) { Program.Crash(services, e, "Error en la interfaz"); throw; }
    });

    public override void Send(SendOrPostCallback work, object? state) => throw new NotSupportedException();
    public override SynchronizationContext CreateCopy() => this;
}

/// <summary>La app, sin App.xaml: por eso entrega ella misma la información de los controles de WinUI.</summary>
internal sealed partial class App : Application, IXamlMetadataProvider
{
    private readonly Services services;
    private readonly Microsoft.UI.Xaml.XamlTypeInfo.XamlControlsXamlMetaDataProvider controls = new();
    private MainWindow? window;

    public App(Services services)
    {
        this.services = services;
        UnhandledException += (_, e) => Program.Crash(services, e.Exception, "Error en la interfaz");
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
        window = new MainWindow(services);
        window.Activate();
    }
}
