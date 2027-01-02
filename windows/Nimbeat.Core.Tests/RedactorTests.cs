using Nimbeat.Diagnostics;

namespace Nimbeat.Tests;

/// <summary>Las pruebas de Android (NextTryTest.kt, D-342) y lo propio de Windows.</summary>
public class RedactorTests
{
    /// <summary>Texto, lo que no puede quedar y lo que tiene que quedar.</summary>
    public static TheoryData<string, string, string> Real => new()
    {
        { """El servidor no entregó el archivo: {"token":"abc123","user":"juan"}""", "abc123 juan", "El servidor no entregó el archivo" },
        { """{"accessToken" : "abc123", "Name":"x"} HTTP 500""", "abc123", "HTTP 500" },
        { """{'api_key':'abc123',"password":"mi clave larga""", "abc123 clave larga", "password" },
        { """{"refresh_token":"abc123","username":"juan","email":"x","expires":5}""", "abc123 juan", "expires" },
        { "smb://juan:p@ss123@nas/Musica/a.flac", "juan ss123 Musica", "smb://nas/…" },
        { "smb://juan:p@s@s/1@nas:445/Musica/Juan Perez/a.flac: refused", "juan p@s s/1 Musica Perez", "smb://…/… refused" },
        { "smb://juan:clave/1@nas:445/Musica/a.flac", "juan clave Musica", "smb://nas:445/…" },
        { "https://nas/dav/files/juan@example.com/a.flac: HTTP 404", "juan example", "https://nas/… HTTP 404" },
        { "Se cortó la conexión SMB: Authentication failed for 'juan' using AuthenticationContext", "juan", "Se cortó Authentication failed using" },
        { """Login failed for user "juan perez" (530)""", "juan perez", "Login failed 530" },
        { "FTP 530 Login incorrect for user juan", "juan", "530 Login incorrect" },
        { "530 User juan cannot log in.", "juan", "530 cannot log in" },
        { "Auth fail for juan@nas", "juan", "Auth fail" },
        { "/storage/emulated/0/Music/Juan Perez/a.flac: open failed: ENOENT (No such file or directory)", "Juan Perez emulated", ".flac open failed: ENOENT (No such file or directory)" },
        { "file:///storage/emulated/0/Juan/a.flac", "Juan", "file:/…" },
        { @"STATUS_OBJECT_NAME_NOT_FOUND (0xc0000034): Create failed for \\nas\Musica\Juan Perez\a.flac", "Juan Perez Musica", "STATUS_OBJECT_NAME_NOT_FOUND 0xc0000034 Create failed nas" },
        { "HTTP 404 al leer Juan/Discos de Ana/a.flac", "Juan Ana", "HTTP 404 al leer" },
        { "Unexpected url: /rest/stream?id=1&u=juan&t=abc123&s=xyz", "juan abc123 xyz", "Unexpected url" },
        { "Unexpected query ?u=juan&t=abc123&s=xyz HTTP 400", "juan abc123 xyz", "Unexpected query HTTP 400" },
        { "u=juan&t=abc123&s=xyz", "juan abc123 xyz", "" },
        { "GET /remote.php/dav/files/juan/Musica/a.flac HTTP 507", "juan Musica", "GET HTTP 507" },
        { """Authorization: MediaBrowser Client="Nimbeat", Token="abc123" """, "abc123", "Authorization" },
        { "X-Emby-Token: abc123 p=enc:616263", "abc123 616263", "X-Emby-Token" },
        // Windows
        { @"Could not find file 'C:\Users\Juan Perez\Music\Disco\a.flac'.", "Juan Perez Music Disco", @"Could not find C:\….flac" },
        { @"Access to the path 'D:\Juan\Discos' is denied.", "Juan Discos", "Access to the path is denied" },
        { @"No existe Juan\Discos de Ana\01 - Canción.flac", "Juan Ana", "No existe .flac" },
        { @"\\?\C:\Users\juan\a.flac: no", "juan", "no" },
        { "Conectando a juan:clave123@nas.casa", "juan clave123", "Conectando a nas.casa" },
        { "GET https://plex.casa:32400/library?X-Plex-Token=QWERTY", "QWERTY library", "https://plex.casa:32400/…" },
        { "X-Plex-Token: QWERTY", "QWERTY", "X-Plex-Token" },
        { "?token=abc123", "abc123", "" },
        { "api_key=abc123", "abc123", "" },
        { "Authorization: Basic anVhbjpjbGF2ZQ==", "anVhbjpjbGF2ZQ", "Authorization" },
        { "respondió eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig-firma 401", "eyJ firma", "respondió 401" },
        { "clave nueva 9f86d081884c7d659a2feaa0c55ad015a3bf4f1b en uso", "9f86d081", "clave nueva en uso" },
        { "contraseña: hola123", "hola123", "contraseña" },
    };

    [Theory, MemberData(nameof(Real))]
    public void NothingPersonalIsLeft(string from, string gone, string stays)
    {
        var text = Redactor.Clean(from);
        foreach (var s in gone.Split(' ')) Assert.DoesNotContain(s, text);
        foreach (var s in stays.Split(' ')) Assert.Contains(s, text);
    }

    [Theory]
    [InlineData("DropboxAuthException: api HTTP 401 en files/download")]
    [InlineData("Dropbox HTTP 409: path/not_found/")]
    [InlineData("Usuario o clave no válidos (530)")]
    [InlineData("Invalid user or password (HTTP 401)")]
    [InlineData("NetAuthException: Sin permiso: STATUS_ACCESS_DENIED (0xc0000022)")]
    [InlineData("SocketException: Unable to resolve host api.dropboxapi.com")]
    [InlineData("la nube cortó el archivo en 262144 de 8000000")]
    [InlineData("SocketTimeoutException: failed to connect to nas.casa port 4533 after 10000ms")]
    [InlineData("La canción no se abrió (24 bit / 96 kHz)")]
    [InlineData("HTTP 429")]
    [InlineData("WASAPI exclusive · 96000 Hz · 24 bit · 30 ms · 21:31:04")]
    [InlineData("Salida {0.0.0.00000000}.{5b1ff8e6-9d8b-4b2f-8a51-0e6f4b3f1c11}")]
    [InlineData("   at Nimbeat.Data.LibraryDatabase.<>c__DisplayClass12_0.<OpenAsync>b__0(SqlSession s) + 0x3f")]
    [InlineData("   at System.Threading.Tasks.Task.InnerInvoke() + 0x1a")]
    [InlineData("SQLite Error 11: 'database disk image is malformed'.")]
    public void WhatIsNobodysStaysTheSame(string text) => Assert.Equal(text, Redactor.Clean(text));

    [Fact]
    public void TheAppsOwnFoldersCanBeNamed()
    {
        Redactor.Name(@"C:\Users\juan\AppData\Local\NimbeatPrueba", "%PRUEBA%");
        Assert.Equal(@"No se abrió %PRUEBA%\library.db: SQLite Error 14", Redactor.Clean(@"No se abrió C:\Users\juan\AppData\Local\NimbeatPrueba\library.db: SQLite Error 14"));
    }

    /// <summary>Una dirección firmada de la nube puede medir miles de caracteres.</summary>
    [Fact]
    public void HugeMessagesAreCleanedToo()
    {
        foreach (var piece in new[] { "a", "a b/", "%2F", "Zm9v/YmFy+", "k=v&", "{\"k\":\"v\"},", @"b\" })
            foreach (var start in new[] { "https://nas.casa/", "smb://nas.casa/", "/storage/", "Discos/", @"\\nas.casa\", @"C:\Users\", "" })
            {
                var clock = System.Diagnostics.Stopwatch.StartNew();
                var text = Redactor.Clean("IOException: " + start + "secreto/" + string.Concat(Enumerable.Repeat(piece, 40_000 / piece.Length)) + ".flac HTTP 409");
                Assert.StartsWith("IOException: ", text);
                if (start.Length > 0) Assert.False(text.Contains("secreto"), $"{start}{piece}: {text}");
                if (start.Contains("://") && !piece.Contains('"')) Assert.Contains("nas.casa", text);
                Assert.True(clock.ElapsedMilliseconds < 1500, $"{start}{piece}: {clock.ElapsedMilliseconds} ms");
            }
    }

    /// <summary>El recorte cae en cualquier punto del mensaje: no deja a la vista media clave, medio nombre ni media ruta.</summary>
    [Theory]
    [InlineData("http://zorzal:quilmo@nas.casa/disco", "zorzal quilmo")]
    [InlineData("https://nas.casa/quilmo?t=zorzal", "quilmo zorzal")]
    [InlineData("http://zorzal:1234567@nas.casa/x", "zorzal 1234567")]
    [InlineData("Bearer quilmozorzal99", "quilmo")]
    [InlineData("{\"access_token\": \"quilmo zorzal\"}", "quilmo zorzal")]
    [InlineData("password=quilmozorzal", "quilmo")]
    [InlineData("zorzal.quilmo@correo.cl no existe", "zorzal quilmo")]
    [InlineData("for user \"zorzal quilmo\" (530)", "zorzal quilmo")]
    [InlineData("del usuario zorzal: no", "zorzal")]
    [InlineData("open failed: /storage/Fiesta de zorzal con quilmo/x.flac", "zorzal quilmo")]
    [InlineData(@"\\nas\Fiesta de zorzal\quilmo.flac", "zorzal quilmo")]
    [InlineData(@"C:\Users\zorzal\Fiesta con quilmo\x.flac", "zorzal quilmo")]
    [InlineData("No existe Fiesta zorzal/quilmo.flac", "quilmo")]
    public void TheCutNeverLeavesHalfASecret(string message, string secrets)
    {
        var filler = string.Concat(Enumerable.Repeat("nada ni nadie aca ", 400));
        for (var at = 0; at <= message.Length; at++)
        {
            var text = Redactor.Clean(filler[..(Redactor.Most - at - 1)] + " " + message + " " + filler);
            foreach (var s in secrets.Split(' ')) Assert.False(text.Contains(s[..3]), $"corte en {at} de «{message}»: …{text[^Math.Min(150, text.Length)..]}");
        }
    }
}
