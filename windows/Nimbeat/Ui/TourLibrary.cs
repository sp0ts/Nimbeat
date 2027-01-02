using System.Diagnostics;
using System.Text;
using Microsoft.UI.Xaml;
using Nimbeat.Data;
using Nimbeat.Diagnostics;
using Nimbeat.Library;
using Nimbeat.Player;
using Nimbeat.Sample;
using Nimbeat.Scan;
using Nimbeat.Shell;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>
/// El otro recorrido, con música de verdad (<c>--biblioteca carpeta --recorrido salida</c>): parte sin nada, agrega una carpeta por donde la agrega la persona, mira sus canciones, reproduce, cambia
/// archivos con la app abierta, desconecta la carpeta y termina con diez mil canciones. Deja <c>biblioteca.txt</c> con los resultados y los tiempos.
/// </summary>
internal static class TourLibrary
{
    // ------------------------------------------------------------- la muestra, mientras se lee una fuente

    public static async Task Reading(Hub h)
    {
        SampleSource.StopAt = .62;
        var nas = h.Library.Sources.First(s => s.Kind == SourceKind.Smb).Id;
        _ = h.App.Sources.ScanAsync(nas);
        for (var i = 0; i < 100 && h.App.Sources.StateOf(nas)?.Percent != 62; i++) await Task.Delay(50);
        await Task.Delay(300);
        if (!h.Window.Frame.Status.Text.Contains("62")) throw new InvalidOperationException($"La barra de estado no dice en qué va: «{h.Window.Frame.Status.Text}»");
    }
    public static void StopReading(Hub h)
    {
        SampleSource.StopAt = null;
        h.App.Sources.Cancel(h.Library.Sources.First(s => s.Kind == SourceKind.Smb).Id);
    }

    // ------------------------------------------------------------- la biblioteca de verdad

    private const int Rate = 44_100;

    /// <summary>Un WAV con sus etiquetas y un tono.</summary>
    private static void Write(string path, string title, string artist, string album, int number, double seconds, int rate = Rate)
    {
        static byte[] Info(string id, string text) { var b = Encoding.UTF8.GetBytes(text + "\0"); return [.. Encoding.ASCII.GetBytes(id), .. BitConverter.GetBytes(b.Length), .. b, .. new byte[b.Length & 1]]; }
        byte[] tags = [.. "INFO"u8, .. Info("INAM", title), .. Info("IART", artist), .. Info("IPRD", album), .. Info("ITRK", number.ToString())];
        var sound = new byte[(int)(rate * seconds) * 4];
        for (var i = 0; i < sound.Length / 4; i++) { var v = (short)(3000 * Math.Sin(i * (300 + number * 40) * 2 * Math.PI / rate)); BitConverter.TryWriteBytes(sound.AsSpan(i * 4), v); BitConverter.TryWriteBytes(sound.AsSpan(i * 4 + 2), v); }
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        using var w = new BinaryWriter(File.Create(path));
        w.Write("RIFF"u8); w.Write(4 + 24 + 8 + tags.Length + 8 + sound.Length); w.Write("WAVEfmt "u8); w.Write(16); w.Write((short)1); w.Write((short)2); w.Write(rate); w.Write(rate * 4); w.Write((short)4); w.Write((short)16);
        w.Write("LIST"u8); w.Write(tags.Length); w.Write(tags); w.Write("data"u8); w.Write(sound.Length); w.Write(sound);
    }

    public static async Task RunAsync(MainWindow window, Services app, string songs, string folder)
    {
        Directory.CreateDirectory(folder);
        var (hub, report, failed, clock) = (window.Hub, new List<string>(), 0, Stopwatch.StartNew());
        var handle = window.Handle;
        var temp = Directory.CreateTempSubdirectory("nimbeat-biblioteca-").FullName;
        var music = Path.Combine(temp, "Música de prueba");
        void Note(string line) => report.Add($"{clock.Elapsed:mm\\:ss}  {line}");
        async Task Step(string name, Func<Task> work, bool errors = false)
        {
            var before = Log.Errors;
            try
            {
                await work().WaitAsync(TimeSpan.FromSeconds(180));
                if (Log.Errors != before && !errors) throw new InvalidOperationException("Se anotó un error en el registro");
                Note("bien   " + name);
            }
            catch (Exception e) { failed++; Note($"ERROR  {name}: {Log.Error(Area.Interface, "El recorrido de la biblioteca falló en " + name, e)} {e.GetType().Name}: {e.Message}"); }
            await File.WriteAllLinesAsync(Path.Combine(folder, "biblioteca.txt"), report);
        }
        async Task Shot(string name) { await Task.Delay(600); var png = await Task.Run(() => Tour.Capture(handle)); await File.WriteAllBytesAsync(Path.Combine(folder, $"verdad-{name}.png"), png); }
        static async Task Until(Func<Task<bool>> ready, string what, int seconds = 30) { var c = Stopwatch.StartNew(); while (!await ready()) { if (c.Elapsed.TotalSeconds > seconds) throw new TimeoutException("No pasó: " + what); await Task.Delay(100); } }
        static void Must(bool ok, string what) { if (!ok) throw new InvalidOperationException(what); }
        Task Idle(int seconds = 30) => Until(() => Task.FromResult(!app.Sources.Busy), "terminar de leer", seconds);
        async Task<T> Read<T>(Func<SqlSession, T> read) => await (await app.Library).ReadAsync(read);
        Task<List<string>> Titles() => Read(s => s.Tracks.All().ConvertAll(t => t.Title));

        Motion.Off = true;
        Note($"Disco de la carpeta: {Disks.Of(temp)}. {Environment.ProcessorCount} núcleos");
        await Step("sin nada, ofrece por dónde empezar", async () =>
        {
            await Tour.ShowAsync(hub, "albumes");
            await Shot("vacia");
            hub.Do.AddSource.Do();
            await Task.Delay(1500);
            Must(hub.Dialogs.Open, "No se abrió la elección de carpeta");
            await Shot("elegir-carpeta");
            hub.Dialogs.Close();
        });

        // Tres artistas con dos álbumes, los archivos de prueba de cada formato, y una ruta de más de 260 letras
        await Task.Run(() =>
        {
            foreach (var (a, artist) in new[] { "Ñandú", "東京事変", "Los Faros" }.Index())
                for (var disc = 1; disc <= 2; disc++)
                    for (var n = 1; n <= 5; n++) Write(Path.Combine(music, artist, $"Álbum {disc}", $"{n:00} - Tema.wav"), $"Canción {a + 1}-{disc}-{n}", artist, $"Álbum {disc} de {artist}", n, 4);
            Directory.CreateDirectory(Path.Combine(music, "Formatos"));
            foreach (var f in Directory.GetFiles(songs)) File.Copy(f, Path.Combine(music, "Formatos", Path.GetFileName(f)));
            File.Copy(Path.Combine(songs, "cover.jpg"), Path.Combine(music, "Los Faros", "Álbum 1", "cover.jpg"));
            Write(Path.Combine([music, .. Enumerable.Repeat("carpeta con un nombre bastante largo para una ruta", 6), "honda.wav"]), "Muy adentro", "Profunda", "Ruta larga", 1, 4);
        });
        var files = Directory.EnumerateFiles(music, "*", SearchOption.AllDirectories).Count(AudioFiles.IsSong);
        long id = 0;
        await Step("agregar una carpeta la escanea", async () =>
        {
            var c = Stopwatch.StartNew();
            await hub.Do.AddFoldersAsync([music]);
            id = (await Read(s => s.Sources.All())).Single().Id;
            await Idle();
            var st = app.Sources.StateOf(id)!;
            Must(st is { Phase: ScanPhase.Done, Unread: 0 } && st.New == files, $"Tenía que leer {files}: {st}");
            Note($"       {files} archivos en {c.Elapsed.TotalSeconds:0.0} s");
            var copies = await Read(s => s.Instances.OfSource(id));
            var odd = copies.Where(x => x.DurationMs is < 1900 or > 4200 || x.SampleRate == 0 || x.FromPath && x.Path is not ("Formatos/w64.w64" or "Formatos/adts.aac")).Select(x => $"{x.Path}: {x.DurationMs} ms, {x.SampleRate}").ToList();
            Must(odd.Count == 0, "Mal leídas: " + string.Join(", ", odd));
            var (same, covers) = await Read(s => (s.Instances.OfTrack(s.Tracks.All().Single(t => t.Title == "Canción del mar").Id).Count, s.Albums.Rows(0).Where(a => a.ArtPath != null).Select(a => a.Title).Order().ToList()));
            Must(same == 12, $"Los formatos son copias de una misma canción: {same}");
            Must(covers.SequenceEqual(["Álbum 1 de Los Faros", "Álbum de prueba", "Formatos"]), "Portadas: " + string.Join(", ", covers));
        });
        await Step("sus canciones se ven en la lista", async () =>
        {
            await Tour.ShowAsync(hub, "canciones");
            var expected = (await Titles()).Count;
            await Until(() => Task.FromResult(((SongsPage)window.Frame.Page!).Table is { UpToDate: true } t && t.Songs.Count == expected), "ver las canciones en la tabla");
            Must(expected == 30 + 1 + 1 + 2, $"Son {expected}");
            await Shot("canciones");
            hub.Go("albumes"); await window.Frame.Page!.Ready; await Shot("albumes");
            hub.Go("fuentes"); await window.Frame.Page!.Ready; await Shot("fuentes");
            hub.Go("fuente", id); await window.Frame.Page!.Ready; await Shot("fuente");
        });
        foreach (var (title, file) in new[] { ("Canción 1-1-1", "01 - Tema.wav"), ("Muy adentro", "honda.wav"), ("Canción del mar", "") })
            await Step($"suena «{title}»", async () =>
            {
                var list = await hub.Library.Songs(SourceKind.OwnSources);
                var at = list.FindIndex(s => s.Title == title);
                hub.Do.PlaySongs(list, at, Origin.Library);
                await Until(() => Task.FromResult(hub.Player.Current?.Title == title && hub.Player.Position > .4 && hub.Player.Stats?.Output is { Running: true }), $"que suene ({hub.Player.Error})", 20);
                var (path, o) = (hub.Player.Current!.Path, hub.Player.Stats!.Output!);
                Must(path.StartsWith(music, StringComparison.Ordinal) && path.EndsWith(file, StringComparison.Ordinal), "Otro archivo: " + Path.GetFileName(path));
                Note($"       {hub.Player.Format?.Label} desde {hub.Player.Current.Copy?.SourceName}, {o.Kind} {o.Format} {o.Rate} Hz. Ruta: {hub.Player.Path?.Title}. {path.Length} letras de ruta");
                if (title == "Muy adentro") await Shot("sonando");
            });
        hub.Player.Music.Clear();

        await Step("lo que cambia en la carpeta llega solo", async () =>
        {
            await app.Sources.StartAsync();   // la vigilancia, que en los recorridos no se enciende sola
            await Task.Delay(3000);
            var track = (await hub.Library.Songs(0)).Find(s => s.Title == "Canción 2-1-3")!.Id;
            var copy = (await Read(s => s.Instances.OfTrack(track))).Single();
            await (await app.Library).WriteAsync(s => { s.Likes.Like(track, 9); s.History.Add(new(id, copy.Location, 9)); });
            var c = Stopwatch.StartNew();
            Write(Path.Combine(music, "Nueva", "nueva.wav"), "Recién llegada", "Nadie", "Nuevo", 1, 2);
            await Until(async () => (await Titles()).Contains("Recién llegada"), "ver la nueva");
            Note($"       una canción nueva, a los {c.Elapsed.TotalSeconds:0.0} s");
            Directory.Move(Path.Combine(music, "東京事変"), Path.Combine(music, "Tokyo Jihen"));
            await Until(async () => (await Read(s => s.Instances.Get(copy.Id)))?.Location.StartsWith("Tokyo Jihen/", StringComparison.Ordinal) == true, "seguir la carpeta que cambió de nombre");
            await Idle();
            var (liked, plays) = await Read(s => (s.Likes.Songs(0).Select(x => x.Id).ToList(), s.History.Page(20, 0).Where(p => p.PlayedAt == 9).Select(p => p.TrackId).ToList()));
            Must(liked.SequenceEqual([track]) && plays.SequenceEqual([track]), $"Perdió su Me gusta o su historial: {liked.Count}, {plays.Count}");
            File.Delete(Path.Combine(music, "Nueva", "nueva.wav"));
            await Until(async () => !(await Titles()).Contains("Recién llegada"), "quitar la borrada");
            await Idle();
        });
        await Step("si la carpeta no está, no se pierde nada", async () =>
        {
            var before = (await Titles()).Count;
            Directory.Move(music, music + " lejos");
            await Until(() => Task.FromResult(app.Sources.StateOf(id)?.Problem?.Trouble == SourceTrouble.Away), "notar que no está", 40);
            await Tour.ShowAsync(hub, "fuentes");
            await Shot("no-esta");
            Must((await Titles()).Count == before, "Se quitaron canciones");
            Directory.Move(music + " lejos", music);
            await Until(() => Task.FromResult(app.Sources.StateOf(id)?.Phase == ScanPhase.Done), "ponerse al día al volver", 60);
            Must((await Titles()).Count == before && hub.Library.Source(id)?.LastError == null, "No quedó como estaba");
        }, errors: true);
        await Step("quitarla se puede deshacer", async () =>
        {
            var before = (await Titles()).Count;
            var undo = await app.Sources.RemoveAsync(id);
            Must((await Titles()).Count == 0 && File.Exists(Path.Combine(music, "Formatos", "flac.flac")), "No se quitó, o tocó los archivos");
            await undo();
            await Idle();
            Must((await Titles()).Count == before, "No volvió entera");
        });

        await Step("diez mil canciones", async () =>
        {
            var many = Path.Combine(temp, "Muchas");
            await Task.Run(() => Parallel.For(0, 1000, a => { for (var n = 1; n <= 10; n++) Write(Path.Combine(many, $"Artista {a / 5}", $"Disco {a}", $"{n:00} - Tema.wav"), $"Tema {n} del disco {a}", $"Artista {a / 5}", $"Disco {a}", n, .02, 8000); }));
            await Tour.ShowAsync(hub, "canciones");
            // El hilo de la interfaz no puede quedar trabado mientras tanto.
            var (worst, last, peak) = (0.0, Stopwatch.GetTimestamp(), 0L);
            var tick = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(15) };
            tick.Tick += (_, _) => { worst = Math.Max(worst, Stopwatch.GetElapsedTime(last).TotalMilliseconds); last = Stopwatch.GetTimestamp(); peak = Math.Max(peak, Measures.Memory()); };
            var (start, c) = (Measures.Memory(), Stopwatch.StartNew());
            tick.Start();
            await hub.Do.AddFoldersAsync([many]);
            await Until(async () => (await Titles()).Count > 100, "ver las primeras", 60);
            var first = c.Elapsed;
            await Idle(170);
            var all = c.Elapsed;
            tick.Stop();
            c.Restart();
            var added = (await Read(s => s.Sources.All())).Last().Id;
            await app.Sources.ScanAsync(added);
            Note($"       las primeras a los {first.TotalSeconds:0.0} s, todas en {all.TotalSeconds:0.0} s; otra vez sin cambios, {c.Elapsed.TotalSeconds:0.00} s. Memoria {start >> 20} MB antes, {peak >> 20} MB como mucho; la ventana respondió siempre en menos de {worst:0} ms");
            Must((await Titles()).Count == 10_000 + 34, $"Son {(await Titles()).Count}");
            await Task.Delay(1000);
            await Shot("diez-mil");
            await Until(() => Task.FromResult(((SongsPage)window.Frame.Page!).Table is { UpToDate: true, Songs.Count: 10_034 }), "verlas en la tabla");
        });
        Note(failed == 0 ? "Biblioteca completa, sin errores" : $"{failed} pasos con errores");
        await File.WriteAllLinesAsync(Path.Combine(folder, "biblioteca.txt"), report);
        await Task.Run(() => { try { Directory.Delete(temp, recursive: true); } catch (IOException e) { Log.Warn(Area.App, "No se pudo borrar la carpeta de la prueba", e); } });
        Program.ExitCode = failed == 0 ? 0 : 1;
        window.Leave();
    }
}
