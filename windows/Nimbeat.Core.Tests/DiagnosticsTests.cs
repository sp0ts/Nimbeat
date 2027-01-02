using System.IO.Compression;
using Nimbeat.Diagnostics;
using Nimbeat.Settings;

namespace Nimbeat.Tests;

/// <summary>El registro es uno para toda la app: estas pruebas corren de a una.</summary>
[Collection("registro")]
public sealed class DiagnosticsTests : IDisposable
{
    private readonly Temp dir = new();
    private readonly AppPaths paths;
    private static readonly DateTime LongAgo = DateTime.Now.AddDays(-30);

    public DiagnosticsTests() { paths = new AppPaths(dir["datos"]); Log.Open(paths.Logs); }
    public void Dispose() { Log.Close(); dir.Dispose(); }

    private string Written() { using var r = new StreamReader(new FileStream(Path.Combine(paths.Logs, Log.Current), FileMode.Open, FileAccess.Read, FileShare.ReadWrite)); return r.ReadToEnd(); }

    private static Exception Thrown(Exception e) { try { throw e; } catch (Exception x) { return x; } }

    [Fact]
    public void ItIsWrittenAtOnceWithoutSecrets()
    {
        var code = Log.Error(Area.Network, "No se pudo leer https://ana:clave123@nas.casa/rest?u=ana&t=abcdef", Thrown(new IOException(@"falló C:\Users\Ana Perez\x.flac", new InvalidOperationException("Authorization: Bearer zzz9"))));
        var text = Written();   // sin cerrar el registro: ya está en el disco
        foreach (var s in new[] { "ana", "clave123", "abcdef", "Perez", "zzz9" }) Assert.DoesNotContain(s, text);
        Assert.Contains("ERROR  red", text);
        Assert.Contains(code, text);
        Assert.Contains("https://nas.casa/…", text);
        Assert.Contains("por: InvalidOperationException", text);
        Assert.Contains("DiagnosticsTests.Thrown", text);
        Assert.Matches("^RED-[0-9A-F]{4}$", code);
    }

    [Fact]
    public void TheSameProblemHasTheSameCode()
    {
        static string Fail(Exception e) => Log.Error(Area.Source, "x", e);
        Assert.Equal(Fail(new IOException("una cosa")), Fail(new IOException("otra")));
        Assert.NotEqual(Fail(new IOException()), Fail(new TimeoutException()));
    }

    [Fact]
    public void ItNeverGrowsPastItsLimit()
    {
        var (file, total) = (Log.MaxFile, Log.MaxTotal);
        (Log.MaxFile, Log.MaxTotal) = (20_000, 100_000);
        for (var i = 0; i < 6000; i++) Log.Info(Area.Scan, $"{i} relleno del registro");
        var files = new DirectoryInfo(paths.Logs).GetFiles();
        Assert.True(files.Length > 3, $"{files.Length} archivos");
        Assert.True(files.Sum(f => f.Length) <= Log.MaxTotal + Log.MaxFile, $"{files.Sum(f => f.Length)} bytes");
        Assert.Contains("5999 relleno", string.Concat(Log.Last().Select(l => l.Text)));
        (Log.MaxFile, Log.MaxTotal) = (file, total);
    }

    private Crash? Open(DateTime? boot = null, string? windows = null) => new Sessions(paths).Begin("1.0", boot ?? LongAgo, _ => false, _ => windows);

    [Fact]
    public void ACleanCloseSaysNothing()
    {
        var s = new Sessions(paths);
        Assert.Null(s.Begin("1.0", LongAgo, _ => false, _ => null));
        s.Doing("sonando");
        s.End();
        Assert.Null(Open());
    }

    [Fact]
    public void AnUnexpectedOneSaysWhy()
    {
        var s = new Sessions(paths);
        s.Begin("1.0", LongAgo, _ => false, _ => null);
        s.Doing("sonando");
        s.Doing("leyendo la fuente 3", "fuentes");
        s.Caught(Thrown(new InvalidOperationException("token=abc123 se rompió")));
        var crash = Open()!;
        Assert.Contains("InvalidOperationException", crash.Cause);
        Assert.Contains("Hacía: sonando · leyendo la fuente 3", crash.Detail);
        Assert.Contains("DiagnosticsTests.Thrown", crash.Detail);
        Assert.DoesNotContain("abc123", crash.Cause + crash.Detail + s.Last());
        Assert.Contains("se rompió", s.Last());

        Assert.Contains("sin decir por qué", Open()!.Cause);   // esta vez solo quedó la marca
        Assert.Contains("audioses.dll", Open(windows: "audioses.dll, 0xc0000005")!.Cause);
        Assert.Null(Open(boot: DateTime.Now.AddMinutes(5)));   // el PC se apagó con la app abierta
    }

    [Fact]
    public void ACrashOfTheEngineIsReadable()
    {
        new Sessions(paths).Begin("1.0", LongAgo, _ => false, _ => null);
        File.WriteAllText(paths.NativeCrash, "0xc0000005 en nimbeat_engine.dll+0x1a2b _ZN7nimbeat6Engine5startEv+0x20\n  nimbeat_engine.dll+0x99 _ZNK7nimbeat12WasapiOutput9statsJsonEv+0x4\n  nimbeat_engine.dll+0x77 nb_start+0x10\n");
        var crash = Open()!;
        Assert.Contains("nimbeat::Engine::start+0x20", crash.Cause);
        Assert.Contains("nimbeat::WasapiOutput::statsJson+0x4", crash.Detail);
        Assert.Contains("nb_start+0x10", crash.Detail);
        Assert.False(File.Exists(paths.NativeCrash));
    }

    /// <summary>Lo más importante del informe: se puede mandar sin mirar.</summary>
    [Fact]
    public void TheReportHasNoSecrets()
    {
        new FileCredentials(paths.Credentials, new Plain()).Put("tidal.refresh", "CREDENCIAL");
        using (var settings = new AppSettings(paths.Settings))
        {
            settings.Theme.Value = ThemeMode.Dark;
            settings.RememberSearch("BUSQUEDA privada", 1);
            settings.ServerClientId.Value = "SESION";
            settings.OutputNames.Value = settings.OutputNames.Value.With("x", "ana@correo.cl");
            settings.Flush();
            Log.Error(Area.Source, "GET https://ana:CLAVE@nas.casa/rest?u=ana&t=TOKEN X-Plex-Token: TOKEN");
            new Sessions(paths).Caught(new IOException("password=CLAVE"));
            Open();
            var zip = DiagnosticReport.Save(paths, dir["salida"], [new("Equipo", ["Windows 11", @"Carpeta C:\Users\ana\Music\CLAVE\disco.flac"])], settings.ForReport());
            using var z = ZipFile.OpenRead(zip);
            Assert.True(z.Entries.Count >= 4);
            Assert.Contains(z.Entries, e => e.FullName.StartsWith("registros/cierre-"));
            foreach (var entry in z.Entries)
            {
                using var r = new StreamReader(entry.Open());
                var text = r.ReadToEnd();
                foreach (var s in new[] { "CREDENCIAL", "BUSQUEDA", "SESION", "correo.cl", "CLAVE", "TOKEN\"", "t=", "ana:" }) Assert.False(text.Contains(s), $"«{s}» en {entry.FullName}: {text}");
                if (entry.FullName == "ajustes.json") Assert.Contains("dark", text);
                if (entry.FullName == "informe.txt") Assert.Contains("Windows 11", text);
            }
            Assert.DoesNotContain(z.Entries, e => e.FullName.Contains("credencial"));
        }
    }

    private sealed class Plain : IProtector
    {
        public byte[] Protect(byte[] plain) => plain;
        public byte[] Unprotect(byte[] secret) => secret;
    }
}
