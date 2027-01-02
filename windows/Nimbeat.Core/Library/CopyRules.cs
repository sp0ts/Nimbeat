using Nimbeat.Data;
using Nimbeat.Settings;

namespace Nimbeat.Library;

/// <summary>Cómo se elige la copia que suena cuando una canción está en varias fuentes (D-147).</summary>
public enum CopyMode
{
    /// <summary>Lo que diga Ajustes › Qué copia suena (D-53).</summary>
    Settings,
    /// <summary>Primero la de este PC o la descargada; si no hay, la nube.</summary>
    Device,
    Quality,
    /// <summary>Primero la de este PC; si no, la que gaste menos datos.</summary>
    SaveData,
    /// <summary>Solo las de este PC o descargadas: el resto se salta.</summary>
    DeviceOnly,
    /// <summary>Las fuentes en el orden elegido.</summary>
    Order,
}

/// <summary>Una regla de copia. Manda, en este orden: la copia fijada, el modo de la cola, la regla de la playlist y Ajustes.</summary>
/// <param name="Order">Con <see cref="CopyMode.Order"/>, los ids de las fuentes; las que no están van después.</param>
/// <param name="Pin">La copia fijada, por su id.</param>
/// <param name="Once">La fijada vale solo para esta vez: se eligió en la cola, y no en la playlist.</param>
public sealed record CopyPolicy(CopyMode Mode = CopyMode.Settings, IReadOnlyList<long>? Order = null, long? Pin = null, bool Once = false)
{
    // Los nombres que Android guarda en la base.
    private static readonly string[] Names = ["SETTINGS", "DEVICE", "QUALITY", "SAVE_DATA", "DEVICE_ONLY", "ORDER"];

    /// <summary>La de la cola sobre la de la playlist: la copia fijada se mantiene, y «Según ajustes» deja la de abajo.</summary>
    public CopyPolicy Over(CopyPolicy? below)
    {
        var (pin, once) = Pin != null ? (Pin, Once) : (below?.Pin, below?.Once == true);
        return (Mode == CopyMode.Settings ? below ?? new() : this) with { Pin = pin, Once = once };
    }

    /// <summary>De las columnas copyRule y copyOrder de una playlist.</summary>
    public static CopyPolicy Parse(string rule, string order) => new(Array.IndexOf(Names, rule) is > 0 and var i ? (CopyMode)i : CopyMode.Settings,
        [.. order.Split(',').Select(s => long.TryParse(s, out var n) ? n : 0).Where(n => n != 0)]);
    public string Rule => Mode == CopyMode.Settings ? "" : Names[(int)Mode];
    public string OrderText => string.Join(',', Order ?? []);
}

/// <summary>La copia elegida de una canción, con todo lo que hace falta para abrirla y para decir de dónde suena.</summary>
/// <param name="Offline">La descarga que suena en su lugar, o null.</param>
/// <param name="Count">Cuántas copias tiene la canción, y si esta es la de mejor calidad.</param>
/// <param name="Why">«once» (elegida esta vez), «pinned» (fijada en la playlist) o vacío.</param>
/// <param name="Available">False si con la regla no hay copia que pueda sonar ahora: la cola la salta.</param>
/// <param name="Mode">La regla con que se eligió: Tidal pide su calidad según ella.</param>
public sealed record SongCopy(InstanceEntity File, SourceEntity Source, OfflineEntity? Offline, int Count, bool Best, string Why, bool Available, CopyMode Mode)
{
    public long Id => File.Id;
    /// <summary>Suena desde este PC: un archivo suyo o una descarga.</summary>
    public bool OnDevice => Offline != null || Source.Kind == SourceKind.Local;
    /// <summary>El archivo en este PC, o vacío si está en la nube o en un servidor.</summary>
    public string LocalPath => Offline?.Path ?? (Source.Kind == SourceKind.Local ? Path.Combine(Source.Root, File.Path.Replace('/', Path.DirectorySeparatorChar)) : "");
    public string SourceName => Source.Label ?? Source.Name;
}

/// <summary>Lo que Ajustes dice sobre las copias.</summary>
/// <param name="BestFirst">La de mejor calidad, aunque haya que traerla.</param>
/// <param name="TidalFirst">Con «Preferir Tidal» y sesión abierta; si no, Tidal va al final (D-132).</param>
public sealed record CopyPreferences(bool BestFirst, bool TidalFirst);

/// <summary>El orden de las copias de una canción (<c>copyOrder</c> y <c>candidates</c> en Library.kt).</summary>
public static class CopyRules
{
    private static readonly string[] Lossless = ["FLAC", "ALAC", "WAV", "W64", "AIFF", "APE", "WV", "TTA", "DSF", "DFF", "CAF"];

    /// <summary>Calidad: sin pérdida, después frecuencia × bits, después kbps.</summary>
    public static int CompareQuality(InstanceEntity a, InstanceEntity b)
    {
        static (bool, long, int) Of(InstanceEntity i) => (Lossless.Contains(i.Format.ToUpperInvariant()), (long)i.SampleRate * Math.Max(i.BitDepth, 1), i.BitrateKbps);
        return Of(a).CompareTo(Of(b));
    }

    /// <summary>Las que pueden sonar ahora, la preferida primero.</summary>
    public static List<InstanceEntity> Candidates(IEnumerable<InstanceEntity> all, Func<InstanceEntity, string> kind, Func<InstanceEntity, bool> offline, CopyPolicy policy, CopyPreferences prefer, bool online)
    {
        bool OnDevice(InstanceEntity i) => kind(i) == SourceKind.Local || offline(i);
        var allowed = policy.Mode == CopyMode.DeviceOnly || !online ? all.Where(OnDevice) : all;
        var sorted = Sorted(allowed, kind, offline, policy, prefer);
        if (policy.Pin is { } pin && sorted.Find(i => i.Id == pin) is { } pinned) { sorted.Remove(pinned); sorted.Insert(0, pinned); }
        return sorted;
    }

    /// <summary>Todas, también las que ahora no pueden sonar.</summary>
    public static List<InstanceEntity> Sorted(IEnumerable<InstanceEntity> all, Func<InstanceEntity, string> kind, Func<InstanceEntity, bool> offline, CopyPolicy policy, CopyPreferences prefer)
    {
        bool OnDevice(InstanceEntity i) => kind(i) == SourceKind.Local || offline(i);
        bool Own(InstanceEntity i) => kind(i) != SourceKind.Tidal;
        int Cost(InstanceEntity i) => kind(i) == SourceKind.Tidal ? 320 : i.BitrateKbps > 0 ? i.BitrateKbps : (int)((long)i.SampleRate * Math.Max(i.BitDepth, 16) * Math.Max(i.Channels, 2) / 1000);
        int Place(InstanceEntity i) => policy.Order?.ToList().IndexOf(i.SourceId) is >= 0 and var at ? -at : int.MinValue;
        int Setting(InstanceEntity a, InstanceEntity b) => First(Own(a) != prefer.TidalFirst, Own(b) != prefer.TidalFirst) is not 0 and var own ? own
            : prefer.BestFirst ? Then(CompareQuality(a, b), First(OnDevice(a), OnDevice(b))) : Then(First(OnDevice(a), OnDevice(b)), CompareQuality(a, b));
        // Mayor: preferida.
        int Compare(InstanceEntity a, InstanceEntity b) => Then(policy.Mode switch
        {
            CopyMode.Device or CopyMode.DeviceOnly => Then(First(Own(a), Own(b)), First(OnDevice(a), OnDevice(b)), CompareQuality(a, b)),
            CopyMode.Quality => Then(CompareQuality(a, b), First(OnDevice(a), OnDevice(b)), First(Own(a), Own(b))),
            CopyMode.SaveData => Then(First(OnDevice(a), OnDevice(b)), Cost(b).CompareTo(Cost(a)), First(Own(a), Own(b))),
            CopyMode.Order => Then(Place(a).CompareTo(Place(b)), Setting(a, b)),
            _ => Setting(a, b),
        }, First(kind(a) == SourceKind.Local, kind(b) == SourceKind.Local));
        return [.. all.OrderByDescending(x => x, Comparer<InstanceEntity>.Create(Compare))];
    }

    private static int First(bool a, bool b) => a.CompareTo(b);
    private static int Then(params ReadOnlySpan<int> all) { foreach (var x in all) if (x != 0) return x; return 0; }
}

/// <summary>Elige en la base la copia que suena de cada canción (<c>playablesOf</c>, <c>resolve</c> y <c>alternative</c> en Library.kt).</summary>
/// <param name="prefer">Lo que diga Ajustes ahora.</param>
/// <param name="online">Hay conexión: sin ella solo suena lo que está en este PC.</param>
public sealed class CopyChooser(Func<Task<LibraryDatabase>> database, Func<CopyPreferences> prefer, Func<bool> online)
{
    private sealed record Found(Dictionary<long, SourceEntity> Sources, ILookup<long, InstanceEntity> Copies, Dictionary<long, OfflineEntity> Offline);

    private static readonly HashSet<long> None = [];

    private async Task<Found> ReadAsync(IReadOnlyCollection<long> tracks)
    {
        var found = await (await database().ConfigureAwait(false)).ReadAsync(s =>
        {
            var sources = s.Sources.All().ToDictionary(x => x.Id);
            var copies = s.Instances.OfTracks(tracks).Where(i => sources.ContainsKey(i.SourceId)).ToList();
            var cloud = copies.Where(i => sources[i.SourceId].Kind != SourceKind.Local).ToDictionary(i => i.Id);
            var offline = cloud.Count == 0 ? [] : s.Offline.Get(cloud.Keys).Where(o => cloud[o.InstanceId].Rev == o.Rev).ToList();
            return (sources, copies, offline);
        }).ConfigureAwait(false);
        // Una descarga vale solo si su archivo sigue ahí.
        return await Task.Run(() => new Found(found.sources, found.copies.ToLookup(i => i.TrackId!.Value), found.offline.Where(o => File.Exists(o.Path)).ToDictionary(o => o.InstanceId))).ConfigureAwait(false);
    }

    /// <summary>La copia de cada canción, en el mismo orden; null si ya no está en la biblioteca.</summary>
    public async Task<IReadOnlyList<SongCopy?>> ForAsync(IReadOnlyList<(long Track, CopyPolicy Policy)> songs)
    {
        var found = await ReadAsync([.. songs.Select(s => s.Track).Distinct()]).ConfigureAwait(false);
        var (how, connected) = (prefer(), online());
        return [.. songs.Select(s => Choose(found, [.. found.Copies[s.Track]], s.Policy, how, connected, None))];
    }

    /// <summary>La que sigue cuando una falla; null si no queda ninguna.</summary>
    public async Task<SongCopy?> AlternativeAsync(long track, CopyPolicy policy, IReadOnlySet<long> tried)
    {
        var found = await ReadAsync([track]).ConfigureAwait(false);
        return Choose(found, [.. found.Copies[track]], policy.Pin is { } pin && tried.Contains(pin) ? policy with { Pin = null, Once = false } : policy, prefer(), online(), tried) is { Available: true } copy ? copy : null;
    }

    /// <summary>Todas las copias de una canción, la que sonaría con esa regla primero, para elegir otra.</summary>
    public async Task<IReadOnlyList<SongCopy>> AllAsync(long track, CopyPolicy policy)
    {
        var found = await ReadAsync([track]).ConfigureAwait(false);
        var (how, connected) = (prefer(), online());
        List<InstanceEntity> all = [.. found.Copies[track]];
        string Kind(InstanceEntity i) => found.Sources[i.SourceId].Kind;
        var ready = CopyRules.Candidates(all, Kind, i => found.Offline.ContainsKey(i.Id), policy, how, connected);
        var rest = CopyRules.Sorted(all.Except(ready), Kind, i => found.Offline.ContainsKey(i.Id), policy, how);
        return [.. ready.Select(i => Make(found, all, i, policy, true, connected)), .. rest.Select(i => Make(found, all, i, policy, false, connected))];
    }

    private static SongCopy? Choose(Found found, List<InstanceEntity> all, CopyPolicy policy, CopyPreferences how, bool connected, IReadOnlySet<long> tried)
    {
        if (all.Count == 0) return null;
        string Kind(InstanceEntity i) => found.Sources[i.SourceId].Kind;
        bool Offline(InstanceEntity i) => found.Offline.ContainsKey(i.Id);
        var left = tried.Count == 0 ? all : [.. all.Where(i => !tried.Contains(i.Id))];
        if (CopyRules.Candidates(left, Kind, Offline, policy, how, connected).FirstOrDefault() is { } best) return Make(found, all, best, policy, true, connected);
        // Ninguna puede sonar ahora: entra igual, atenuada, con la que sonaría con conexión.
        return left.Count == 0 ? null : Make(found, all, CopyRules.Sorted(left, Kind, Offline, policy, how)[0], policy, false, connected);
    }

    private static SongCopy Make(Found found, List<InstanceEntity> all, InstanceEntity i, CopyPolicy policy, bool available, bool connected)
    {
        // D-148: con «Máxima calidad» y conexión, una descarga reducida no reemplaza al original.
        var offline = found.Offline.GetValueOrDefault(i.Id) is { } o && (policy.Mode != CopyMode.Quality || o.Quality is "" or "max" || !connected) ? o : null;
        return new(i, found.Sources[i.SourceId], offline, all.Count, all.TrueForAll(x => CopyRules.CompareQuality(x, i) <= 0), policy.Pin == i.Id ? policy.Once ? "once" : "pinned" : "", available, policy.Mode);
    }
}
