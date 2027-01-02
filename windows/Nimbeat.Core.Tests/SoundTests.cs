using Nimbeat.Data;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Tests;

/// <summary>El ecualizador, la ruta de señal y qué copia suena: lo que tiene que dar igual que en Android.</summary>
public sealed class SoundTests
{
    [Fact]
    public void TheCurveIsTheOneOfAndroid()
    {
        // Calculados con la fórmula de Eq.kt y Dsp.cpp, a 48 kHz.
        EqBand[] bands = [new(FilterType.LowShelf, 105, 5.5, 0.7), new(FilterType.Peak, 1000, -4, 1.41), new(FilterType.Peak, 3200, 6, 2), new(FilterType.HighShelf, 9000, -3, 0.7), new(FilterType.HighPass, 20, 0, 0.707), new(FilterType.LowPass, 18000, 0, 0.707), new(FilterType.Notch, 6000, 0, 8), new(FilterType.BandPass, 500, 0, 0.1)];
        foreach (var (f, db) in new (double, double)[] { (20, -6.11828851), (63, 2.69242289), (250, -0.03531818), (1000, -3.91587887), (3200, 4.23580160), (8000, -7.11221184), (16000, -18.54930334) }) Assert.Equal(db, Eq.CurveDb(bands, f), 6);
        Assert.Equal(-4.3, Eq.AutoPreamp(bands));
        Assert.Equal(0, Eq.BandDb(new(FilterType.Peak, 30000, 6, 1), 1000));   // sobre Nyquist no hace nada
        Assert.Equal(0, Eq.AutoPreamp(Eq.Graphic(EqKind.G10, -2, -2, -2)));     // solo baja
        var fifteen = Eq.Convert(Eq.BuiltIn[1], EqKind.G15);
        foreach (var f in new[] { 40.0, 100, 1000, 10000 }) Assert.Equal(Eq.CurveDb(Eq.BuiltIn[1].Bands, f), Eq.CurveDb(fifteen.Bands, f), 0.6);
    }

    [Fact]
    public void TheEngineGetsWhatIsOnAndNothingWhenFlat()
    {
        Assert.Equal([0, 0, 0, 0, 0], new SoundEffects(EqSettings.Initial with { On = true }, 0, 0).Config());
        var c = new SoundEffects(new(true, Eq.BuiltIn[1], ""), -0.2, 2).Config();
        Assert.Equal((1, Eq.BuiltIn[1].PreampDb, -0.2, 2, 10, 31, 5), (c[0], c[1], c[2], c[3], c[4], c[6], c[7]));
        var saved = new EqSettings(true, Eq.BuiltIn[2] with { AutoPreamp = false, Preamp = -3.5, Source = "AutoEQ · x" }, "Voces");
        Assert.Equal(saved, Eq.Read(Eq.Write(saved)));
        Assert.Equal(Eq.BuiltIn, Eq.ReadPresets(Eq.WritePresets(Eq.BuiltIn)));
        Assert.Equal(EqSettings.Initial, Eq.Read("{roto"));
    }

    [Fact]
    public void AutoEqAndApoFilesAreRead()
    {
        var p = Eq.Parse("""
            Preamp: -6.0 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 180 Hz Gain -3.3 dB Q 0.57
            Filter 4: OFF PK Fc 900 Hz Gain 9 dB Q 1
            Filter 5: ON HP Fc 20 Hz
            """, "SA02", "AutoEQ")!;
        Assert.Equal([new(FilterType.LowShelf, 105, 5.5, 0.7), new(FilterType.Peak, 180, -3.3, 0.57), new(FilterType.HighPass, 20, 0, 0.707)], p.Bands);
        Assert.Equal((false, -6.0), (p.AutoPreamp, p.Preamp));
        var apo = Eq.Parse("GraphicEQ: 20 6; 100 6; 200 0; 1000 0; 5000 -4; 20000 -4", "APO", null)!;
        foreach (var (f, db) in new[] { (50.0, 6.0), (500, 0), (10000, -4) }) Assert.InRange(Eq.CurveDb(apo.Bands, f), db - 1, db + 1);
        Assert.Null(Eq.Parse("nada útil", "x", null));
        var all = AutoEq.Parse("# Index\n- [1MORE Aero (ANC Off)](./HypetheSonics/GRAS%20in-ear/1MORE%20Aero%20(ANC%20Off)) by HypetheSonics on GRAS\n");
        Assert.Equal(("1MORE Aero (ANC Off)", "HypetheSonics on GRAS", "HypetheSonics/GRAS%20in-ear/1MORE%20Aero%20(ANC%20Off)"), (all[0].Name, all[0].Source, all[0].Path));
    }

    [Fact]
    public void APresetKeepsItsNameUntilTheCurveMoves()
    {
        var mine = Eq.Parse("Preamp: -3.5 dB\nFilter 1: ON PK Fc 180 Hz Gain -3.3 dB Q 0.57\nFilter 2: ON HPQ Fc 20 Hz Q 0.707\nFilter 3: ON NO Fc 6000 Hz Q 8", "HD 650", "x")!;
        EqPreset[] all = [.. Eq.BuiltIn, mine];
        var s = Eq.Use(EqSettings.Initial, all[1]);
        Assert.Equal((true, Eq.Label("Más graves")), (s.On, Eq.NameOf(s, all)));
        // Ir a 5 bandas y volver da el mismo preset, no una copia gastada.
        var back = Eq.WithKind(Eq.WithKind(s, EqKind.G5, all), EqKind.G10, all);
        Assert.Equal(all[1], back.Preset);
        Assert.Equal(EqKind.G5, Eq.Use(Eq.WithKind(s, EqKind.G5, all), all[2]).Preset.Kind);   // los incluidos siguen con las bandas en uso
        var moved = Eq.WithBand(s, 0, s.Preset.Bands[0] with { Gain = 1 });
        Assert.Equal((Tx.eq_custom, 1.0), (Eq.NameOf(moved, all), moved.Preset.Bands[0].Gain));
        Assert.Equal(Tx.eq_custom, Eq.NameOf(Eq.Use(s, mine), Eq.BuiltIn));   // un preset borrado
        // Lo que se exporta se vuelve a leer igual.
        var read = Eq.Parse(Eq.Export(mine), "HD 650", "x")!;
        Assert.Equal(mine, read);
        Assert.Equal(all[1].Bands, Eq.Parse(Eq.Export(all[1]), "x", null)!.Bands);
    }

    [Fact]
    public void RenamingAPresetFollowsTheOutputsThatUseIt()
    {
        using var rig = new Rig();
        var (p, mine) = (rig.Player, Eq.BuiltIn[1] with { Name = "Mío" });
        p.SavePreset(mine);
        p.SetEq("a", Eq.Use(EqSettings.Initial, mine));
        Assert.False(p.RenamePreset("Mío", "Voces"));
        Assert.True(p.RenamePreset("Mío", "Noche"));
        Assert.Equal("Noche", Eq.NameOf(p.EqOf("a"), p.Presets));
        var undo = p.DeletePreset("Noche");
        Assert.Empty(p.Presets);
        undo();
        Assert.Equal("Noche", p.Presets.Single().Name);
    }

    [Fact]
    public void BitPerfectChangesOnlyWhatIsNeededAndComesBack()
    {
        using var rig = new Rig(r => r.Settings.Output.Value = FakeEngine.Speakers.Key);
        var (p, dac) = (rig.Player, FakeEngine.Dac.Key);
        p.EditProfile(dac, x => x with { Mode = OutputChoice.Shared, Crossfeed = 2, VolumeMode = VolumeChoice.Software, Volume = 0.4 });
        p.SetEq(dac, Eq.Use(EqSettings.Initial, Eq.BuiltIn[1]));
        rig.Settings.ReplayGain.Value = ReplayGainMode.Auto;
        rig.Play(Rig.List(3));
        var (plan, before) = (p.ToBitPerfect!, (p.ProfileOf(dac), p.EqOf(dac)));
        Assert.Equal([Tx.bp_eq, Tx.bp_xf, Tx.bp_rg, Tx.bp_out("FiiO Q11"), Tx.bp_excl, Tx.bp_soft], plan.Changes);
        Assert.True(plan.LowVolume);
        var undo = p.MakeBitPerfect();
        rig.Run(1000);
        Assert.Equal((FakeEngine.Dac.Id, true, 0.4, ReplayGainMode.Off), (rig.Engine.Open_, p.Exclusive, p.Volume, rig.Settings.ReplayGain.Value));   // el volumen no se sube solo
        Assert.False(p.Effects.Active);
        undo();
        rig.Run(1000);
        Assert.Equal(FakeEngine.Speakers.Id, rig.Engine.Open_);
        Assert.Equal(before, (p.ProfileOf(dac), p.EqOf(dac)));
        Assert.Equal(ReplayGainMode.Auto, rig.Settings.ReplayGain.Value);
        p.Volume = 1;
        Assert.Equal([128, 64], new DeviceCaps([], [new(176400, 24), new(352800, 24)]).Dop.Reverse());
    }

    // ------------------------------------------------------------- la ruta de señal (D-73, D-291)

    private static SignalPath PathOf(SongFormat f, Signal g, string kind = "exclusive", VolumeControl control = VolumeControl.Software, double volume = 1, bool rg = false, OutputKind where = OutputKind.Usb) =>
        SignalPath.Of(new(new("a", "b", "c") { File = "/m/a.flac" }, f, g, new(kind, "Q11", true, false, false, g.SentRate, g.SentBits, "PCM 24", 30, 0, 0), "Q11", where, control, volume, false, new(EqSettings.Initial, 0, 0), rg, null, null, 0));

    [Fact]
    public void ThePathSaysOnlyWhatTheEngineDid()
    {
        var f = FakeEngine.Flac;
        var clean = new Signal(Conversion.None, 96000, 24, 96000, 24, "pcm", 0, Touch.None);
        var ok = PathOf(f, clean, rg: true);   // ReplayGain encendido, pero a esta canción no le cambia nada
        Assert.Equal((PathLevel.Good, Tx.level_requested, 0, 6), (ok.Level, ok.Title, ok.Steps.Count(s => s.Changed), ok.Steps.Count));
        Assert.DoesNotContain("verific", ok.Title + ok.Note, StringComparison.OrdinalIgnoreCase);   // WASAPI no confirma nada
        var all = PathOf(f, clean with { Touches = Touch.Equalizer | Touch.Volume | Touch.ReplayGain, GainDb = -3 }, volume: 0.5);
        Assert.Equal(new[] { 3, 4 }, all.Steps.Index().Where(s => s.Item.Changed).Select(s => s.Index));
        Assert.Contains(Fmt.Db(-3), all.Steps[3].Value);
        // Menos bits nunca es «sin cambios», y compartido tampoco, aunque Nimbeat no toque nada.
        Assert.Equal(PathLevel.Processed, PathOf(f, clean with { SentBits = 16, Touches = Touch.Bits }).Level);
        Assert.Equal(Tx.level_mixed, PathOf(f, clean, "shared").Title);
        Assert.Equal(PathLevel.Bad, PathOf(f, clean, "shared", where: OutputKind.Bluetooth).Level);
        var dop = PathOf(FakeEngine.Dsd, new(Conversion.None, 2822400, 1, 176400, 24, "dop", 0, Touch.None), control: VolumeControl.Fixed, volume: 0.4);
        Assert.Equal((PathLevel.Good, Tx.path_vol_dop), (dop.Level, dop.Steps[4].Value));
        Assert.Equal((PathLevel.Good, Tx.path_vol_hardware(40)), (PathOf(f, clean, control: VolumeControl.Hardware, volume: 0.4).Level, PathOf(f, clean, control: VolumeControl.Hardware, volume: 0.4).Steps[4].Value));
    }

    // ------------------------------------------------------------- qué copia suena (D-53, D-147)

    private static InstanceEntity Copy(long id, long source, string format, int rate, int bits, int kbps = 0) => new(source, "l" + id, "", "a." + format, "", "r", 1, 9, format, "a", "b", "c", "b", "", 0, 1, 1, 1000, rate, bits, 2, kbps, "", "", false, 0, id);

    [Fact]
    public void TheCopyThatPlaysFollowsTheRules()
    {
        // 1: en este PC, un MP3. 2: en la nube, Hi-Res. 3: en Tidal, Hi-Res. 4: en la nube, calidad CD, descargada.
        InstanceEntity[] all = [Copy(1, 1, "MP3", 44100, 0, 320), Copy(2, 2, "FLAC", 96000, 24), Copy(3, 3, "FLAC", 192000, 24), Copy(4, 2, "FLAC", 44100, 16)];
        string Kind(InstanceEntity i) => i.SourceId switch { 1 => SourceKind.Local, 2 => SourceKind.Dropbox, _ => SourceKind.Tidal };
        long[] Order(CopyPolicy p, bool best = false, bool tidal = false, bool online = true) => [.. CopyRules.Candidates(all, Kind, i => i.Id == 4, p, new(best, tidal), online).Select(i => i.Id)];
        Assert.Equal([4, 1, 2, 3], Order(new()));
        Assert.Equal([2, 4, 1, 3], Order(new(), best: true));
        Assert.Equal([3, 2, 4, 1], Order(new(), best: true, tidal: true));
        Assert.Equal([3, 2, 4, 1], Order(new(CopyMode.Quality)));
        Assert.Equal([4, 1], Order(new(CopyMode.DeviceOnly)));
        Assert.Equal([4, 1], Order(new(), online: false));
        Assert.Equal([1, 4, 3, 2], Order(new(CopyMode.SaveData)));
        Assert.Equal([3, 4, 2, 1], Order(new(CopyMode.Order, [3, 2])));
        Assert.Equal([2, 4, 1, 3], Order(new(Pin: 2)));
        // La regla de la cola manda sobre la de la playlist, pero no suelta la copia fijada.
        var list = CopyPolicy.Parse("ORDER", "3,1") with { Pin = 7 };
        Assert.Equal((CopyMode.Quality, 7L), (new CopyPolicy(CopyMode.Quality).Over(list).Mode, new CopyPolicy(CopyMode.Quality).Over(list).Pin));
        Assert.Equal((CopyMode.Order, "3,1", "ORDER"), (new CopyPolicy().Over(list).Mode, list.OrderText, list.Rule));
    }

    [Fact]
    public void OutputsKeepTheirNameAndTheirKey()
    {
        var all = Outputs.Of([new("{1}", "Altavoces (2- FiiO Q11)", false, "USB", "speakers", 0x2972, 0x47), new("{2}", "Altavoces (Realtek(R) Audio)", true, "HDAUDIO", "speakers", 0, 0),
            new("{3}", "Auriculares (WH-1000XM5)", false, "BTHENUM", "headphones", 0, 0), new("{4}", "LG (NVIDIA High Definition Audio)", false, "HDAUDIO", "hdmi", 0, 0)]);
        Assert.Equal([("usb:2972:0047", "FiiO Q11", OutputKind.Usb), ("{2}", "Altavoces (Realtek(R) Audio)", OutputKind.Speakers), ("{3}", "WH-1000XM5", OutputKind.Bluetooth), ("{4}", "LG (NVIDIA High Definition Audio)", OutputKind.Hdmi)],
            all.Select(d => (d.Key, d.Name, d.Kind)));
    }
}
