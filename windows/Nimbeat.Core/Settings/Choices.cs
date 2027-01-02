using System.Text.Json;

namespace Nimbeat.Settings;

// Las opciones de cada ajuste. Los nombres, en minúsculas, son los que se guardan; los textos están en Tx, con los de la maqueta.

public enum ThemeMode { System, Light, Dark }
/// <summary>El color de la app cuando no suena nada (D-102): las paletas de Android.</summary>
public enum Resting { Nocturne, Midnight, Forest, Amber, Wine, Graphite }
/// <summary>Perfil de quien escucha (D-154): solo cambia los valores de partida, nunca quita opciones.</summary>
public enum ListenerProfile { None, Audiophile, Essential }
/// <summary>Qué copia suena cuando una canción está en varias fuentes (D-53).</summary>
public enum CopyChoice { Best, Device }
public enum ReplayGainMode { Off, Track, Album, Auto }
/// <summary>Qué hacer si otra app usa el sonido (una llamada).</summary>
public enum OnCall { Resume, Pause, Keep }
public enum ArtistList { Album, Track }
public enum OnOpen { All, Last }
public enum Duplicates { Merge, All }
/// <summary>La imagen de un artista sin foto (D-129): su último álbum o un mosaico.</summary>
public enum NoImage { Last, Two, Four }
public enum DownloadQuality { Max, Mid, Low }
public enum LyricsSize { Normal, Large }
public enum OnClose { Tray, Quit }
/// <summary>El DSD con el ecualizador u otra cosa activa: sigue sin procesar, o se convierte a PCM y se procesa (D-126).</summary>
public enum DsdProcessing { Native, Pcm }
public enum TidalQuality { HiRes, Cd, Aac }
public enum TidalFollow { Artist, Albums }
public enum TidalOwn { Mine, Tidal }
public enum RepeatMode { Off, All, One }

public enum OutputChoice { Auto, Exclusive, Shared }
/// <summary>Quién baja el volumen en exclusivo (D-26).</summary>
public enum VolumeChoice { Auto, Dac, Software }
public enum DsdChoice { Auto, Dop, Pcm }

/// <summary>
/// Lo que se ajusta en cada salida (D-121): cada una recuerda lo suyo. El ecualizador va aparte, en <see cref="AppSettings.Equalizers"/>.
/// </summary>
/// <param name="Volume">De 0 a 1.</param>
/// <param name="ReduceBits">Permiso para bajar los bits si el DAC no llega (D-292). Una salida nueva no lo hereda.</param>
/// <param name="AlwaysPcm">Un equipo de la red que falla con algún formato: siempre PCM (D-124).</param>
/// <param name="Balance">De −50 (izquierda) a 50.</param>
/// <param name="Crossfeed">0 apagado, 1 suave, 2 medio, 3 fuerte.</param>
public sealed record OutputProfile(OutputChoice Mode = OutputChoice.Auto, VolumeChoice VolumeMode = VolumeChoice.Auto, DsdChoice Dsd = DsdChoice.Auto, double Volume = 1,
    bool ReduceBits = false, bool AlwaysPcm = false, double Balance = 0, int Crossfeed = 0)
{
    internal static readonly Codec<OutputProfile> Codec = new((w, p) =>
    {
        w.WriteStartObject();
        w.WriteString("mode", p.Mode.ToString().ToLowerInvariant());
        w.WriteString("volumeMode", p.VolumeMode.ToString().ToLowerInvariant());
        w.WriteString("dsd", p.Dsd.ToString().ToLowerInvariant());
        w.WriteNumber("volume", p.Volume);
        w.WriteBoolean("reduceBits", p.ReduceBits);
        w.WriteBoolean("alwaysPcm", p.AlwaysPcm);
        w.WriteNumber("balance", p.Balance);
        w.WriteNumber("crossfeed", p.Crossfeed);
        w.WriteEndObject();
    }, (JsonElement e, out OutputProfile p) =>
    {
        p = new();
        if (e.ValueKind != JsonValueKind.Object) return false;
        T Of<T>(string key, Codec<T> codec, T otherwise) => e.TryGetProperty(key, out var x) && codec.Read(x, out var v) ? v : otherwise;
        p = new(Of("mode", Codecs.Enum<OutputChoice>(), p.Mode), Of("volumeMode", Codecs.Enum<VolumeChoice>(), p.VolumeMode), Of("dsd", Codecs.Enum<DsdChoice>(), p.Dsd),
            Math.Clamp(Of("volume", Codecs.Number, 1), 0, 1), Of("reduceBits", Codecs.Flag, false), Of("alwaysPcm", Codecs.Flag, false),
            Math.Clamp(Of("balance", Codecs.Number, 0), -50, 50), Math.Clamp(Of("crossfeed", Codecs.Int, 0), 0, 3));
        return true;
    });
}

/// <summary>Una búsqueda reciente y cuándo se hizo (milisegundos desde 1970).</summary>
public sealed record RecentSearch(string Text, long At)
{
    internal static readonly Codec<RecentSearch> Codec = new((w, s) => { w.WriteStartObject(); w.WriteString("text", s.Text); w.WriteNumber("at", s.At); w.WriteEndObject(); },
        (JsonElement e, out RecentSearch s) =>
        {
            s = new(e.ValueKind == JsonValueKind.Object && e.TryGetProperty("text", out var t) && t.ValueKind == JsonValueKind.String ? t.GetString()! : "",
                e.ValueKind == JsonValueKind.Object && e.TryGetProperty("at", out var a) && a.TryGetInt64(out var at) ? at : 0);
            return s.Text.Length > 0;
        });
}
