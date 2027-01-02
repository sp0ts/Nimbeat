using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;

namespace Nimbeat.Tests;

/// <summary>El reproductor completo, con un motor de mentira. Los casos difíciles de app/src/test/java/app/nimbeat/player/.</summary>
public sealed class PlayerTests
{
    private static DeviceVolume Hardware(double db = -20) => new(true, -90, 0, 0.5, db, false);
    private static void Profile(Rig r, OutputDevice d, OutputProfile p) => r.Settings.OutputProfiles.Value = r.Settings.OutputProfiles.Value.With(d.Key, p);

    // ------------------------------------------------------------- arranque y volumen (D-288, D-340)

    /// <summary>En cada forma de llevar el volumen, la primera nota ya sale con él.</summary>
    [Fact]
    public void MusicStartsWithItsVolume()
    {
        using (var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; Profile(r, FakeEngine.Dac, new(Volume: 0.5)); }))
        {
            r.Play(Rig.List(2));
            Assert.Equal(Math.Pow(10, -30 / 20.0), Assert.Single(r.Engine.Sounds).Gain, 6);   // por software
            Assert.Equal(("exclusive", true), (r.Player.Stats!.Output!.Kind, r.Player.Playing));
            r.Player.Pause();
            r.Player.Volume = 0.25;
            r.Player.Resume();
            r.Run();
            Assert.Equal(Math.Pow(10, -45 / 20.0), r.Engine.Sounds[1].Gain, 6);
        }
        using (var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Engine.Volumes[FakeEngine.Dac.Id] = Hardware(-10); Profile(r, FakeEngine.Dac, new(Volume: 0.5)); }))
        {
            r.Play(Rig.List(2));
            Assert.Equal((1, -30), (r.Engine.Sounds[0].Gain, r.Engine.Sounds[0].Db));   // en el DAC: la señal no se toca
            r.Player.Stop();
            r.Run();
            Assert.Equal(-10, r.Engine.Volumes[FakeEngine.Dac.Id].Db);                  // y al soltarlo queda como estaba
        }
        using (var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Engine.Volumes[FakeEngine.Dac.Id] = Hardware(-24); }))
        {
            r.Play(Rig.List(1));   // la primera vez en un DAC, la barra parte de donde él está
            Assert.Equal((-24, 0.6), (r.Engine.Sounds[0].Db!.Value, Math.Round(r.Player.Volume, 3)));
        }
    }

    [Fact]
    public void ADacThatRefusesTheVolumeDoesNotSound()
    {
        using var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Engine.Volumes[FakeEngine.Dac.Id] = Hardware(); r.Engine.AcceptsVolume = false; Profile(r, FakeEngine.Dac, new(Volume: 0.5)); });
        r.Play(Rig.List(1));
        Assert.Empty(r.Engine.Sounds);
        Assert.False(r.Player.Playing);
        r.Engine.AcceptsVolume = true;
        r.Player.Resume();
        r.Run();
        Assert.Equal(-30, Assert.Single(r.Engine.Sounds).Db);
        Assert.Null(r.Player.Problem);
    }

    [Theory, InlineData(VolumeChoice.Software, false), InlineData(VolumeChoice.Auto, true), InlineData(VolumeChoice.Dac, true), InlineData(VolumeChoice.Dac, false)]
    public void ZeroIsSilence(VolumeChoice mode, bool hardware)
    {
        using var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; if (hardware) r.Engine.Volumes[FakeEngine.Dac.Id] = Hardware(); Profile(r, FakeEngine.Dac, new(VolumeMode: mode, Volume: 0)); });
        var loud = 0.0;
        foreach (var dsd in new[] { false, true })
        {
            r.Engine.FormatOf = _ => dsd ? FakeEngine.Dsd : FakeEngine.Flac;
            r.Engine.Watch = () => loud = Math.Max(loud, r.Engine.Level);
            r.Play(Rig.List(1));
            Assert.Equal(0, loud);
            Assert.True(r.Player.Playing);
        }
        r.Engine.Watch = null;
        if (mode == VolumeChoice.Dac && !hardware) return;
        r.Player.Volume = 0.5;   // al subirla, se oye a lo que marca
        r.Run();
        Assert.Equal(Math.Pow(10, -30 / 20.0), r.Engine.Level, 6);
        r.Player.ToggleMute();
        Assert.Equal(0, r.Engine.Level);
        r.Player.ToggleMute();
        r.Run();
        Assert.Equal(Math.Pow(10, -30 / 20.0), r.Engine.Level, 6);
    }

    /// <summary>Un volumen que no se puede bajar: pregunta antes de sonar al máximo.</summary>
    [Fact]
    public void AVolumeThatCannotBeLoweredAsks()
    {
        using var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Engine.FormatOf = _ => FakeEngine.Dsd; Profile(r, FakeEngine.Dac, new(Volume: 0.5)); });
        var asked = 0;
        r.Player.Asked += () => asked++;
        r.Play(Rig.List(2));
        Assert.Equal((VolumeChoice.Software, 1, false), (r.Player.LoudAsk, asked, r.Player.Playing));
        Assert.Empty(r.Engine.Sounds);
        r.Player.PlayLoud();
        r.Run();
        Assert.Equal((1, true), (r.Engine.Level, r.Player.Path!.Steps[2].Value == Texts.Tx.path_dec_dop));
        r.Player.Volume = 0.3;   // más abajo de lo confirmado: otra vez
        r.Run();
        Assert.Equal((0, VolumeChoice.Software), (r.Engine.Level, r.Player.LoudAsk));
        r.Player.PlaySofter();   // por software, el DSD se convierte para poder bajarlo
        r.Run();
        Assert.Equal((true, Math.Pow(10, -42 / 20.0)), (r.Engine.Request!.DsdToPcm, r.Engine.Level));
        Assert.True(r.Player.Playing);
    }

    // ------------------------------------------------------------- órdenes mientras algo tarda

    [Fact]
    public void PauseWhileTheChosenArrivesWins()
    {
        using var r = new Rig();
        var list = Rig.List(3);
        r.Play(list);
        var slow = r.Songs.Slow["c2"] = new();
        r.Player.Play(list[1]);
        r.Run(50);
        Assert.Equal(("c2", true, true), (r.Now, r.Player.Playing, r.Engine.Sounding));   // se ve la elegida; todavía suena la anterior
        r.Player.Pause();
        Assert.False(r.Engine.Sounding);   // calla en el acto
        slow.SetResult();
        r.Run();
        Assert.Equal(("c2", false, false), (r.Now, r.Player.Playing, r.Engine.Sounding));
        r.Player.Resume();
        r.Run();
        Assert.True(r.Engine.Sounding);
        Assert.Equal(list[1].Key, r.Engine.Track);
    }

    [Fact]
    public void TheLastChosenIsTheOnlyOneThatSounds()
    {
        using var r = new Rig(r => r.Engine.FormatOf = m => m.Path is "c2" ? FakeEngine.Cd : FakeEngine.Flac);
        var list = Rig.List(5);
        r.Play(list);
        r.Songs.Slow["c2"] = new();
        r.Songs.Slow["c4"] = new();
        foreach (var i in new[] { 1, 3, 4 }) r.Player.Play(list[i]);   // no se espera a las que ya no importan
        r.Run();
        Assert.Equal(("c5", list[4].Key, true), (r.Now, r.Engine.Track, r.Engine.Sounding));
        Assert.DoesNotContain(r.Engine.Sounds, s => s.Track == list[1].Key || s.Track == list[3].Key);
        r.Player.Previous();
        r.Player.Previous();   // dos veces seguidas: dos canciones
        r.Songs.Slow.Clear();
        r.Run();
        Assert.Equal("c3", r.Now);
    }

    [Fact]
    public void StopEndsWhatIsOpening()
    {
        using var r = new Rig();
        r.Songs.Slow["c1"] = new();
        r.Play(Rig.List(2));
        r.Player.Stop();
        r.Run();
        Assert.False(r.Player.Playing);
        Assert.Empty(r.Engine.Sounds);
        r.Songs.Slow.Clear();
        r.Player.Resume();
        r.Run();
        Assert.Equal(("c1", true), (r.Now, r.Engine.Sounding));
    }

    [Fact]
    public void ALongPauseLetsGoOfTheDacAndKeepsThePoint()
    {
        using var r = new Rig();
        r.Play(Rig.List(2));
        r.Run(30_000);
        r.Player.Pause();
        r.Run(5 * 60_000 + 500);
        Assert.Null(r.Engine.Open_);
        Assert.InRange(r.Player.Position, 29, 31);
        r.Player.Resume();
        r.Run(100);
        Assert.InRange(r.Engine.At, 29, 31);
        Assert.True(r.Engine.Sounding);
    }

    [Fact]
    public void ACallPausesAndGoesOnAfterIt()
    {
        using var r = new Rig();
        r.Play(Rig.List(2));
        r.Player.CallStarted();
        Assert.False(r.Engine.Sounding);
        r.Player.CallEnded();
        r.Run();
        Assert.True(r.Engine.Sounding);
        r.Player.CallStarted();
        r.Player.Pause();   // la persona también la pausó: al colgar no vuelve
        r.Player.CallEnded();
        r.Run();
        Assert.False(r.Engine.Sounding);
    }

    // ------------------------------------------------------------- salidas que se van (D-343)

    [Fact]
    public void UnpluggingPausesThereAndNeverUsesAnother()
    {
        using var r = new Rig(r => r.Settings.Output.Value = FakeEngine.Dac.Key);
        r.Play(Rig.List(3));
        r.Run(20_000);
        r.Engine.Unplug(FakeEngine.Dac);
        r.Run(5000);
        Assert.Equal((false, "c1"), (r.Player.Playing, r.Now));
        Assert.InRange(r.Player.Position, 20, 22);
        Assert.NotNull(r.Player.Problem);
        Assert.Single(r.Engine.Sounds);
        r.Engine.Plug(FakeEngine.Dac);
        r.Run(5000);
        Assert.False(r.Player.Playing);   // volver a conectarlo no la hace sonar sola
        r.Player.Resume();
        r.Run(100);
        Assert.Equal((FakeEngine.Dac.Id, true), (r.Engine.Open_, r.Engine.Sounding));
        Assert.InRange(r.Engine.At, 20, 22);
        Assert.Null(r.Player.Problem);
    }

    [Fact]
    public void WithThePauseOffItGoesOnInTheOutputOfWindows()
    {
        using var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Settings.PauseOnDisconnect.Value = false; Profile(r, FakeEngine.Speakers, new(Volume: 0.2)); });
        r.Play(Rig.List(3));
        r.Run(20_000);
        r.Engine.Unplug(FakeEngine.Dac);
        r.Run(3000);
        Assert.Equal((FakeEngine.Speakers.Id, true), (r.Engine.Open_, r.Player.Playing));
        Assert.InRange(r.Engine.At, 20, 24);
        Assert.Equal(Math.Pow(10, -48 / 20.0), r.Engine.Sounds[^1].Gain, 6);   // con el volumen de los altavoces
    }

    [Fact]
    public void AnOutputThatDiesButIsThereReopensOnce()
    {
        using var r = new Rig(r => r.Settings.Output.Value = FakeEngine.Dac.Key);
        r.Play(Rig.List(2));
        r.Run(10_000);
        r.Engine.Die(away: false);
        r.Run(3000);
        Assert.Equal((2, true), (r.Engine.Sounds.Count, r.Player.Playing));
        Assert.InRange(r.Engine.At, 10, 13);
        r.Engine.Die(away: false);   // otra vez enseguida: no se arregla
        r.Run(5000);
        Assert.Equal((2, false), (r.Engine.Sounds.Count, r.Player.Playing));
    }

    [Fact]
    public void UnpluggingWhileASongOpensDoesNotUseAnother()
    {
        using var r = new Rig(r => r.Settings.Output.Value = FakeEngine.Dac.Key);
        var slow = r.Songs.Slow["c1"] = new();
        r.Play(Rig.List(2));
        r.Engine.Unplug(FakeEngine.Dac);
        r.Run(1000);
        slow.SetResult();
        r.Run(2000);
        Assert.Empty(r.Engine.Sounds);
        Assert.Equal((false, "c1"), (r.Player.Playing, r.Now));
        r.Player.Resume();   // pedirla otra vez sí vale para la salida que hay
        r.Run();
        Assert.Equal(FakeEngine.Speakers.Id, r.Engine.Open_);
    }

    [Fact]
    public void ChangingTheOutputGoesOnAtTheSamePoint()
    {
        using var r = new Rig(r => { Profile(r, FakeEngine.Speakers, new(Volume: 0.2)); Profile(r, FakeEngine.Dac, new(Volume: 0.4)); });
        r.Play(Rig.List(2));
        Assert.Equal((FakeEngine.Speakers.Id, OutputMode.Shared), (r.Engine.Open_, r.Engine.Request!.Mode));
        r.Run(10_000);
        r.Player.SelectOutput(FakeEngine.Dac.Key);
        r.Run(100);
        Assert.Equal((FakeEngine.Dac.Id, OutputMode.Exclusive, 0.4), (r.Engine.Open_, r.Engine.Request!.Mode, r.Player.Volume));
        Assert.InRange(r.Engine.At, 10, 11.5);
        Assert.Equal(Math.Pow(10, -36 / 20.0), r.Engine.Sounds[1].Gain, 6);   // cada salida con su volumen, desde la primera nota
        r.Player.EditProfile(FakeEngine.Dac.Key, p => p with { Mode = OutputChoice.Shared });
        r.Run();
        Assert.Equal((OutputMode.Shared, true), (r.Engine.Request!.Mode, r.Engine.Sounding));
    }

    /// <summary>En Automático, lo que el exclusivo no deja va por el mezclador; pedido Exclusivo, se dice y no suena.</summary>
    [Fact]
    public void AutomaticFallsBackAndExclusiveDoesNot()
    {
        using var r = new Rig(r => { r.Settings.Output.Value = FakeEngine.Dac.Key; r.Engine.Refuses = q => q.Mode == OutputMode.Exclusive ? "bits" : null; });
        r.Play(Rig.List(2));
        Assert.Equal((OutputMode.Shared, true), (r.Engine.Request!.Mode, r.Engine.Sounding));
        Assert.Contains("24", r.Said[^1]);
        r.Player.EditProfile(FakeEngine.Dac.Key, p => p with { Mode = OutputChoice.Exclusive });
        r.Run();
        Assert.Equal((false, "c1"), (r.Player.Playing, r.Now));
        Assert.Contains("16", r.Player.Problem!);
    }

    // ------------------------------------------------------------- la que sigue (D-342)

    [Fact]
    public void SongsChainAndTheQueueEnds()
    {
        using var r = new Rig(r => r.Engine.FormatOf = m => m.Path == "c3" ? FakeEngine.Cd : FakeEngine.Flac);
        r.Play(Rig.List(3));
        Assert.Equal(true, r.Player.GaplessNext);
        r.Finish();
        Assert.Equal(("c2", false), (r.Now, r.Player.GaplessNext));
        Assert.Single(r.Engine.Sounds);   // sin cerrar la salida
        r.Finish();
        Assert.Equal(("c3", 2), (r.Now, r.Engine.Sounds.Count));   // otro formato: se reabre
        r.Finish();
        Assert.Equal((true, false), (r.Player.Ended, r.Player.Playing));
        r.Player.Resume();
        r.Run();
        Assert.Equal("c1", r.Now);
    }

    [Fact]
    public void RepeatingWorksForOneAndForAll()
    {
        using var r = new Rig(r => r.Settings.Repeat.Value = RepeatMode.All);
        r.Play(Rig.List(2), 1);
        r.Finish();
        Assert.Equal("c1", r.Now);
        r.Settings.Repeat.Value = RepeatMode.One;
        r.Run();
        for (var i = 0; i < 4; i++) { r.Finish(); Assert.Equal(("c1", true), (r.Now, r.Engine.Sounding)); }
        r.Player.Next();   // el botón sí avanza
        r.Run();
        Assert.Equal("c2", r.Now);
    }

    [Fact]
    public void ABrokenNextIsSkippedAndSaid()
    {
        using var r = new Rig(r => r.Engine.Broken = p => p is "c2" or "c3" ? "dañado" : null);
        r.Play(Rig.List(5));
        r.Finish();
        Assert.Equal(("c4", true), (r.Now, r.Engine.Sounding));
        Assert.Contains("2", r.Said[^1]);
        r.Engine.Broken = _ => "dañado";
        r.Player.PlayAll(Rig.List(9, "d"), 0, new("x"));
        r.Run();
        Assert.Equal(("d1", false), (r.Now, r.Player.Playing));   // la elegida a mano no se salta: se dice y espera
    }

    [Fact]
    public void ManyBrokenSongsStopTheSearch()
    {
        using var r = new Rig(r => r.Engine.Broken = p => p != "c1" ? "dañado" : null);
        r.Play(Rig.List(12));
        r.Finish();
        Assert.Equal(("c6", false), (r.Now, r.Player.Playing));
        Assert.Contains("5", r.Player.Problem!);
    }

    [Fact]
    public void WithoutNetworkItWaitsInThatSongAndRetries()
    {
        using var r = new Rig();
        var down = true;
        r.Songs.Fails = t => down && t is "n2" or "n3" && down ? new HttpRequestException("sin red") : null;
        r.Play([Rig.Cloud("n1"), Rig.Cloud("n2"), Rig.Cloud("n3"), Rig.Cloud("n4")]);
        r.Run(60_000);
        down = false;   // volvió mientras sonaba la primera: la siguiente se encadena
        r.Run(60_000);
        Assert.NotEqual(0, r.Engine.Following);
        r.Finish();
        Assert.Equal("n2", r.Now);
        Assert.Single(r.Engine.Sounds);
        (down, r.Online) = (true, false);
        r.Player.ClearUpcoming();
        r.Player.Enqueue([Rig.Cloud("n3")], new("x"));
        r.Run();
        r.Finish();
        Assert.Equal(("n3", false, 0), (r.Now, r.Player.Playing, r.Player.Position));
        Assert.NotNull(r.Player.Problem);
        down = false;
        r.Player.Resume();
        r.Run();
        Assert.Equal(("n3", true), (r.Now, r.Engine.Sounding));
    }

    [Fact]
    public void ACutSongIsSaidOnce()
    {
        using var r = new Rig();
        var list = Rig.List(2);
        r.Play(list);
        r.Engine.Cut = new(list[0].Key, 1000, 75, Short: false, "EIO");
        r.Run(3000);
        Assert.Single(r.Said, s => s.Contains("1:15"));
    }

    [Fact]
    public void ListeningCountsAfterHalfAMinute()
    {
        using var r = new Rig();
        var heard = new List<string>();
        r.Player.Listened += s => heard.Add(s.Title);
        var row = new Data.SongRow(7, "larga", "Ana", "Uno", 1, 1, 1, 0, 200_000, 44100, 16, false, "FLAC", 0, true, 0, false, false, false, false, "", null, "1");
        r.Play([Song.Of(row, null) with { File = "larga" }, Song.Of(row with { Id = 8, Title = "corta", DurationMs = 20_000 }, null) with { File = "corta" }]);
        r.Run(20_000);
        r.Player.Pause();
        r.Run(60_000);
        Assert.Empty(heard);   // en pausa no cuenta
        r.Player.Resume();
        r.Run(15_000);
        Assert.Equal(["larga"], heard);
        r.Player.Next();
        r.Run(11_000);
        Assert.Equal(["larga", "corta"], heard);
    }

    // ------------------------------------------------------------- al azar

    /// <summary>
    /// Miles de órdenes al azar con canciones que tardan, salidas que se van y cambios de volumen. En todo momento: no suena nada si se ve en pausa, y nunca más fuerte que la barra
    /// de esa salida, salvo que se haya confirmado. Al calmarse: lo que se ve es lo que suena.
    /// </summary>
    [Theory, InlineData(1), InlineData(2), InlineData(3), InlineData(4), InlineData(5), InlineData(6), InlineData(7), InlineData(8), InlineData(9), InlineData(10), InlineData(11), InlineData(12)]
    public void RandomOrdersNeverBreakTheRules(int seed)
    {
        var dice = new Random(seed);
        using var r = new Rig(r =>
        {
            if (seed % 2 == 0) r.Engine.Volumes[FakeEngine.Dac.Id] = Hardware();
            Profile(r, FakeEngine.Dac, new(Volume: 0.5)); Profile(r, FakeEngine.Speakers, new(Volume: 0.3));
            r.Engine.FormatOf = m => (m.Path![1] - '0') switch { 2 or 5 => FakeEngine.Cd, 3 => FakeEngine.Dsd, _ => FakeEngine.Flac };
        }, slow: seed % 3 == 0 ? null : dice);   // el motor y el DAC también tardan
        var (p, e, done) = (r.Player, r.Engine, new List<string>());
        string Told() => string.Join(", ", done.TakeLast(25));
        string? wrong = null;
        double? loud = null;   // la barra con que se confirmó que suene al máximo: vale hasta bajarla
        var top = 0.5;   // lo más fuerte que marcó la barra desde la última vez que se calmó
        e.Watch = () =>
        {
            // Se anota y se revisa después: aquí, el reproductor atraparía la falla.
            if (e.Sounding && !p.Playing && e.Level > 0 && e.Died == null) wrong ??= "Suena en pausa: " + Told();
            if (e.Level > Math.Pow(10, MusicPlayer.DbOf(top) / 20) + 1e-9 && !(p.Volume >= loud)) wrong ??= $"Más fuerte que la barra ({e.Level} con {top}, {e.Calls[^1]}): {Told()}";
        };
        r.Play(Rig.List(9));
        for (var i = 0; i < 1500; i++)
        {
            var what = dice.Next(20);
            e.AcceptsVolume = dice.Next(6) > 0;
            done.Add(what.ToString());
            switch (what)
            {
                case 0 or 1: p.Play(p.Queue[dice.Next(p.Queue.Count)]); break;
                case 2: p.Pause(); break;
                case 3 or 4: p.Resume(); break;
                case 5: if (dice.Next(3) == 0) p.Stop(); break;
                case 6: p.Next(); break;
                case 7: p.Previous(); break;
                case 8: p.Seek(dice.Next(190)); break;
                case 9 or 10: var v = dice.Next(0, 11) / 10.0; top = Math.Max(top, v); if (v < loud) loud = null; p.Volume = v; break;
                case 11: if (p.Volume <= 0) top = Math.Max(top, 0.5); p.ToggleMute(); break;   // en 0, lo sube a la mitad
                case 12: r.Songs.Slow.TryAdd($"c{dice.Next(1, 10)}", new()); break;
                case 13: foreach (var s in r.Songs.Slow.Values) s.TrySetResult(); r.Songs.Slow.Clear(); break;
                case 14: if (e.Connected.Contains(FakeEngine.Dac)) e.Unplug(FakeEngine.Dac); else e.Plug(FakeEngine.Dac); break;
                case 15: p.SelectOutput(dice.Next(2) == 0 ? "" : FakeEngine.Dac.Key); break;
                case 16: p.EditProfile(FakeEngine.Dac.Key, x => x with { VolumeMode = (VolumeChoice)dice.Next(3), Mode = (OutputChoice)dice.Next(3) }); break;
                case 17: if (e.Sounding) e.FinishSong(); break;
                case 18: if (p.LoudAsk != null) { if (dice.Next(2) == 0) { loud = p.Volume; p.PlayLoud(); } else p.PlaySofter(); } break;
                case 19: if (dice.Next(2) == 0) p.CallStarted(); else p.CallEnded(); break;
            }
            // El volumen de cada salida es suyo: al cambiar de una a otra, la barra es otra.
            top = Math.Max(top, r.Settings.OutputProfiles.Value.Max(x => x.Value.Volume));
            r.Run(dice.Next(4) == 0 ? dice.Next(3000) : dice.Next(60));
            Assert.True(wrong == null, wrong);
            if (i % 50 != 49) continue;
            foreach (var s in r.Songs.Slow.Values) s.TrySetResult();
            r.Songs.Slow.Clear();
            r.Run(6000);
            Assert.True(p.Playing == e.Sounding, $"Se ve {(p.Playing ? "sonando" : "en pausa")} y no es así: {Told()}");
            if (e.Sounding) Assert.True(p.Current!.Key == e.Track, $"Se ve {r.Now} y suena {p.Queue.FirstOrDefault(s => s.Key == e.Track)?.Title} ({string.Join(' ', e.Calls.TakeLast(12))}, a los {e.At:0} s): {Told()}");
            top = r.Settings.OutputProfiles.Value.Max(x => x.Value.Volume);
        }
    }
}

/// <summary>La cola frente a un modelo simple, y editar la siguiente mientras suena.</summary>
public sealed class QueueTests
{
    /// <summary>Lo que viene, como lo pide la maqueta: las agregadas a mano y después el resto.</summary>
    private sealed class Model
    {
        public List<string> Mine = [], Rest = [];
        public IEnumerable<string> All => [.. Mine, .. Rest];
        public void Move(int from, int to)
        {
            var all = All.ToList();
            var mine = all.Select((_, i) => i < Mine.Count).ToList();
            var x = all[from];
            all.RemoveAt(from);
            mine.RemoveAt(from);
            var joins = to == 0 || mine[to - 1] && mine[Math.Min(to, mine.Count - 1)];
            all.Insert(to, x);
            mine.Insert(to, joins);
            (Mine, Rest) = ([.. all.Where((_, i) => mine[i])], [.. all.Where((_, i) => !mine[i])]);
        }
    }

    [Theory, InlineData(1), InlineData(2), InlineData(3)]
    public void ThousandsOfChangesMatchTheModel(int seed)
    {
        var dice = new Random(seed);
        using var r = new Rig();
        var (p, model, made) = (r.Player, new Model(), 0);
        r.Play(Rig.List(30));
        model.Rest = [.. Enumerable.Range(2, 29).Select(i => "c" + i)];
        for (var i = 0; i < 3000; i++)
        {
            var n = model.All.Count();
            switch (dice.Next(9))
            {
                case 0: { var add = Rig.List(dice.Next(1, 4), $"n{made++}-"); p.PlayNext(add, new("x")); model.Mine.InsertRange(0, add.Select(s => s.Title)); break; }
                case 1: { var add = Rig.List(dice.Next(1, 4), $"n{made++}-"); p.Enqueue(add, new("x")); model.Mine.AddRange(add.Select(s => s.Title)); break; }
                case 2 or 3 when n > 1: { var (from, to) = (dice.Next(n), dice.Next(n)); p.Move(p.Upcoming[from], to); if (from != to) model.Move(from, to); else model.Move(from, to); break; }
                case 4 when n > 0: { var x = p.Upcoming[dice.Next(n)]; p.Remove([x]); if (!model.Mine.Remove(x.Title)) model.Rest.Remove(x.Title); break; }
                case 5 when n > 0: { var undo = p.Remove([.. p.Upcoming.Take(dice.Next(1, n))]); undo(); break; }
                case 6 when dice.Next(40) == 0: p.ClearUpcoming(); (model.Mine, model.Rest) = ([], []); break;
                case 7 when n > 0: { r.Finish(); if (model.Mine.Count > 0) model.Mine.RemoveAt(0); else model.Rest.RemoveAt(0); break; }
                case 8 when n > 0: { var to = dice.Next(n); var x = p.Upcoming[to]; p.Jump(x); r.Run(50); var all = model.All.ToList(); model.Mine = [.. model.Mine.Where((_, k) => k != to)]; model.Rest = [.. all.Skip(Math.Max(to + 1, all.Count - model.Rest.Count))]; break; }
            }
            Assert.Equal(model.All, r.Coming);
            if (n == 0 && model.All.Any() is false) { var add = Rig.List(5, $"n{made++}-"); p.Enqueue(add, new("x")); model.Mine.AddRange(add.Select(s => s.Title)); }
        }
        r.Run();
        Assert.Equal(p.Upcoming[0].Key, r.Engine.Following);   // y el motor tiene la que se ve
    }

    [Fact]
    public void EditingTheNextOneWhileItSounds()
    {
        using var r = new Rig();
        r.Play(Rig.List(4));
        var (first, added) = (r.Engine.Following, Rig.List(1, "a"));
        r.Player.PlayNext(added, new("x"));
        r.Run();
        Assert.NotEqual(first, r.Engine.Following);
        r.Finish();
        Assert.Equal("a1", r.Now);
        r.Player.ClearUpcoming();
        r.Run();
        Assert.Equal(0, r.Engine.Following);
        r.Finish();
        Assert.True(r.Player.Ended);
        // La nueva no abre: la anterior, que ya no está, no puede sonar.
        r.Play(Rig.List(3, "b"));
        r.Engine.Broken = p => p == "b3" ? "dañado" : null;
        r.Player.Remove([r.Player.Upcoming[0]]);
        r.Run();
        r.Finish();
        Assert.NotEqual("b2", r.Now);
    }

    [Fact]
    public void ShuffleComesAndGoes()
    {
        using var r = new Rig();
        r.Play(Rig.List(200));
        r.Player.Enqueue(Rig.List(2, "a"), new("x"));
        var before = r.Coming;
        r.Player.ToggleShuffle();
        Assert.Equal(["a1", "a2"], r.Coming.Take(2));   // lo agregado a mano sigue primero
        Assert.NotEqual(before, r.Coming);
        Assert.Equal(before.Order(), r.Coming.Order());
        r.Player.ToggleShuffle();
        Assert.Equal(before, r.Coming);
        r.Player.PlayAll(Rig.List(50, "z"), 0, new("y"), shuffle: true);
        r.Run();
        Assert.True(r.Player.Shuffled);
        Assert.Equal(["a1", "a2"], r.Coming.Take(2));   // y otra lista no se lo lleva
        r.Player.ToggleShuffle();
        Assert.Equal(r.Coming.Skip(2).OrderBy(t => int.Parse(t[1..])), r.Coming.Skip(2));
    }

    [Fact]
    public async Task TheQueueComesBackPausedAtItsPoint()
    {
        using var dir = new Temp();
        foreach (var f in new[] { "c1", "c2", "c3" }) File.WriteAllText(dir[f], "");
        string json; SavedQueue saved;
        using (var r = new Rig())
        {
            List<Song> list = [.. new[] { "c1", "c2", "c3" }.Select(f => new Song(f, "Ana", "Uno") { File = dir[f] })];
            r.Engine.FormatOf = _ => FakeEngine.Flac;
            r.Play(list, 1);
            r.Player.Enqueue([new Song("c1", "Ana", "Uno") { File = dir["c1"] }], new("x"));
            r.Run(40_000);
            saved = r.Player.Saved()!;
            json = saved.Json;
        }
        Assert.InRange(saved.At, 40, 41.5);
        await using (var db = await Data.LibraryDatabase.OpenAsync(dir["b.db"]))
        {
            await db.WriteAsync(s => s.Queue.Put(saved, 1));
            await db.WriteAsync(s => s.Queue.Move(1, 50, 2));
            File.Delete(dir["c1"]);   // ya no está: se salta, y la que sonaba es la misma
            using var r = new Rig();
            var store = new PlayerStore(r.Player, () => Task.FromResult(db), new(() => Task.FromResult(db), () => new(false, false), () => true), r.Settings, r.Stage);
            SynchronizationContext.SetSynchronizationContext(null);
            await store.RestoreAsync();
            Assert.Equal(("c2", false, 50), (r.Now, r.Player.Playing, r.Player.Position));
            Assert.Equal(["c3"], r.Coming);
            Assert.Equal("x", r.Player.From.Name);
            Assert.Equal(json.Length, (await db.ReadAsync(s => s.Queue.Get()))!.Json.Length);
        }
    }
}
