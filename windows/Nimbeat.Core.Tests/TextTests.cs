using System.Reflection;
using Nimbeat.Library;
using Nimbeat.Texts;

namespace Nimbeat.Tests;

/// <summary>El idioma es uno para toda la app: estas pruebas no corren junto con otras que lo cambien.</summary>
[Collection("idioma")]
public sealed class TextTests : IDisposable
{
    private readonly Language before = Tx.Language;
    public void Dispose() => Tx.Language = before;

    /// <summary>Los textos de Tx con datos reconocibles, en un idioma.</summary>
    private static Dictionary<string, string> All(Language language)
    {
        Tx.Language = language;
        var texts = new Dictionary<string, string>();
        foreach (var p in typeof(Tx).GetProperties(BindingFlags.Public | BindingFlags.Static).Where(p => p.PropertyType == typeof(string))) texts[p.Name] = (string)p.GetValue(null)!;
        foreach (var m in typeof(Tx).GetMethods(BindingFlags.Public | BindingFlags.Static).Where(m => m.ReturnType == typeof(string) && !m.IsSpecialName && m.Name is not ("Tr" or "Lower")))
        {
            var args = m.GetParameters();
            foreach (var n in args[0].ParameterType == typeof(long) ? [1L, 7777L] : new[] { 0L })
                texts[$"{m.Name}/{n}"] = (string)m.Invoke(null, args.Select((a, i) => a.ParameterType == typeof(long) ? (object)n : $"<{i}>").ToArray())!;
        }
        return texts;
    }

    [Fact]
    public void BothLanguagesHaveTheSameTextsAndData()
    {
        var (es, en) = (All(Language.Spanish), All(Language.English));
        Assert.True(es.Count > 1700, $"Solo {es.Count} textos");
        foreach (var (key, text) in es)
        {
            Assert.False(string.IsNullOrWhiteSpace(text), key);
            Assert.False(string.IsNullOrWhiteSpace(en[key]), key);
            Assert.DoesNotContain("{", text);
            for (var i = 0; i < 6; i++) Assert.True(text.Contains($"<{i}>") == en[key].Contains($"<{i}>"), $"{key}: «{text}» y «{en[key]}» no llevan los mismos datos");
            if (key.EndsWith("/7777")) Assert.True(text.Contains("7.777") && en[key].Contains("7,777"), $"{key}: {text} · {en[key]}");
        }
    }

    [Fact]
    public void TheLanguageChangesWithoutRestarting()
    {
        Tx.Language = Language.Spanish;
        var told = 0;
        void Count() => told++;
        Tx.LanguageChanged += Count;
        Assert.Equal("Inicio", Tx.tab_home);
        Tx.Use("en");
        Tx.LanguageChanged -= Count;
        Assert.Equal(("Home", 1), (Tx.tab_home, told));
        Assert.Equal(("1 song", "1,712 songs"), (Tx.songs_n(1), Tx.songs_n(1712)));
        Tx.Use("es");
        Assert.Equal(("1 canción", "1.712 canciones"), (Tx.songs_n(1), Tx.songs_n(1712)));
    }

    [Fact]
    public void TypographyIsTheOneOfTheMockup()
    {
        Tx.Language = Language.Spanish;
        Assert.Equal("Agregado a «Domingo\u202f»", Tx.added_to("Domingo"));
        Assert.Equal("Agregado a «{1}\u202f»", Tx.added_to("{1}"));   // un dato no se vuelve a leer como texto
        Assert.Equal("24\u00a0bit / 44,1\u00a0kHz", Tx.Typeset("24 bit / 44,1 kHz"));
        Assert.Equal("PC y NAS", Tx.Lower("PC y NAS").Replace("pC", "PC"));
    }

    [Fact]
    public void NumbersFollowTheLanguageAndNotWindows()
    {
        var at = new DateTime(2026, 12, 24, 9, 5, 0);
        string[] Show() => [Fmt.KHz(44100), Fmt.KHz(96000), Fmt.Number(1234567), Fmt.Db(-1.4), Fmt.Db(3), Fmt.Size(1_500_000_000), Fmt.Size(5 << 20), Fmt.ShortDate(at), Fmt.LongDate(at),
            Fmt.PlayedAt(at, at.AddDays(1)), Fmt.PlayedAt(at, at.AddDays(3)), Fmt.PlayedAt(at, at.AddDays(9)), Fmt.Time(245), Fmt.Time(3729)];
        Tx.Language = Language.Spanish;
        Assert.Equal(["44,1 kHz", "96 kHz", "1.234.567", "−1,4 dB", "+3,0 dB", "1,4 GB", "5 MB", "24 dic", "24 de diciembre de 2026", "09:05", "jue", "24 dic", "4:05", "1:02:09"], Show().Select(s => s.Replace('\u00a0', ' ')));
        Tx.Language = Language.English;
        Assert.Equal(["44.1 kHz", "96 kHz", "1,234,567", "−1.4 dB", "+3.0 dB", "1.4 GB", "5 MB", "Dec 24", "December 24, 2026", "09:05", "Thu", "Dec 24", "4:05", "1:02:09"], Show().Select(s => s.Replace('\u00a0', ' ')));
    }

    [Theory]
    [InlineData("Café  Tacvba!", "cafe tacvba")]
    [InlineData("AC/DC", "ac dc")]
    [InlineData("  ¿Ñandú?  ", "nandu")]
    [InlineData("Sigur Rós – ( )", "sigur ros")]
    [InlineData("Кино 2½", "кино 2½")]
    public void KeysAreTheOnesOfAndroid(string name, string key) => Assert.Equal(key, Names.Key(name));

    [Fact]
    public void ArtistsAreSplitLikeInAndroid()
    {
        Assert.Equal(["Uno", "Dos", "AC/DC"], Names.SplitArtists("Uno; Dos / AC/DC;uno"));
        Assert.Equal(["Fito Páez", "Luis", "Ana"], Names.SplitArtists("Fito Páez feat. Luis & Ana"));
        var (title, guests) = Names.Featuring("Té para Tres (feat. Andrea Álvarez)");
        Assert.Equal(("Té para Tres", "Andrea Álvarez"), (title, guests.Single()));
        Assert.Equal("Left", Names.Featuring("Left").Title);
    }
}
