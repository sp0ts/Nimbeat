using Nimbeat.Settings;

namespace Nimbeat.Tests;

public sealed class SettingsTests : IDisposable
{
    private readonly Temp dir = new();
    private string Json => dir["ajustes.json"];
    public void Dispose() => dir.Dispose();

    [Fact]
    public void TheyAreKept()
    {
        using (var s = new AppSettings(Json))
        {
            var told = new List<string>();
            s.Changed += x => told.Add(x.Key);
            s.Theme.Value = ThemeMode.Dark;
            s.Theme.Value = ThemeMode.Dark;   // igual: no avisa
            s.LongPauseMinutes.Value = 7;     // no es una opción: queda la inicial
            s.LongPauseMinutes.Value = 30;
            s.Columns.Value = ["artist", "time"];
            s.OutputProfiles.Value = s.OutputProfiles.Value.With("{dac}", new OutputProfile(OutputChoice.Exclusive, VolumeChoice.Dac, DsdChoice.Pcm, 0.5, true, false, -10, 2));
            s.OutputNames.Value = s.OutputNames.Value.With("{dac}", "El «bueno»");
            s.Equalizers.Value = s.Equalizers.Value.With("{dac}", """{"on":true,"bands":[1.5]}""");
            s.RememberSearch("  los   faros ", 5);
            s.RememberSearch("cerati", 6);
            s.RememberSearch("los faros", 7);
            Assert.Equal(["theme", "longPauseMinutes", "columns"], told.Take(3));
        }
        using var again = new AppSettings(Json);
        Assert.Equal((ThemeMode.Dark, 30, true), (again.Theme.Value, again.LongPauseMinutes.Value, again.CoverColor.Value));
        Assert.Equal(["artist", "time"], again.Columns.Value);
        Assert.Equal(new OutputProfile(OutputChoice.Exclusive, VolumeChoice.Dac, DsdChoice.Pcm, 0.5, true, false, -10, 2), again.OutputProfiles.Value.Get("{dac}", new()));
        Assert.Equal("El «bueno»", again.OutputNames.Value.Get("{dac}", ""));
        Assert.Equal("""{"on":true,"bands":[1.5]}""", again.Equalizers.Value.Get("{dac}", "").Replace(" ", "").ReplaceLineEndings(""));
        Assert.Equal([("los faros", 7L), ("cerati", 6L)], again.RecentSearches.Value.Select(r => (r.Text, r.At)));
    }

    [Fact]
    public void ADamagedFileFallsBackToTheCopyBefore()
    {
        using (var s = new AppSettings(Json)) { s.Theme.Value = ThemeMode.Dark; s.Flush(); s.CacheGb.Value = 10; }
        File.WriteAllText(Json, "{\"theme\": \"li");
        using (var s = new AppSettings(Json)) Assert.Equal((ThemeMode.Dark, 2), (s.Theme.Value, s.CacheGb.Value));
        Assert.Single(Directory.GetFiles(dir.Root, "*dañado*"));

        File.WriteAllText(Json, "");
        File.WriteAllText(Json + ".anterior", "[]");
        using var fresh = new AppSettings(Json);
        Assert.Equal(ThemeMode.System, fresh.Theme.Value);
    }

    [Fact]
    public void AStrangeValueLosesOnlyThatSetting()
    {
        File.WriteAllText(Json, """{"theme": 8, "language": "en", "cacheGb": 5, "delFuturo": {"a": [1, 2]}}""");
        using (var s = new AppSettings(Json))
        {
            Assert.Equal((ThemeMode.System, "en", 5), (s.Theme.Value, s.Language.Value, s.CacheGb.Value));
            s.CacheGb.Value = 10;
        }
        Assert.Contains("delFuturo", File.ReadAllText(Json));   // de una versión más nueva: no se pierde
    }

    /// <summary>Un cifrado de mentira: lo que importa es que el archivo no lleve el valor.</summary>
    private sealed class Xor(byte key) : IProtector
    {
        public byte[] Protect(byte[] plain) => [key, .. plain.Select(b => (byte)(b ^ key))];
        public byte[] Unprotect(byte[] secret) => secret[0] == key ? secret[1..].Select(b => (byte)(b ^ key)).ToArray() : throw new InvalidOperationException("otra cuenta");
    }

    [Fact]
    public void CredentialsAreKeptEncrypted()
    {
        var path = dir["credenciales.json"];
        var c = new FileCredentials(path, new Xor(0x55));
        c.Put("dropbox.refresh.a", "secreto-uno");
        c.Put("tidal.access", "secreto-dos");
        c.Remove("tidal.access");
        Assert.DoesNotContain("secreto", File.ReadAllText(path));
        var again = new FileCredentials(path, new Xor(0x55));
        Assert.Equal(("secreto-uno", null), (again.Get("dropbox.refresh.a"), again.Get("tidal.access")));
        Assert.Null(new FileCredentials(path, new Xor(0x66)).Get("dropbox.refresh.a"));   // otro PC u otra cuenta: se conecta de nuevo
        File.WriteAllText(path, "{{{");
        Assert.Null(new FileCredentials(path, new Xor(0x55)).Get("dropbox.refresh.a"));
    }
}
