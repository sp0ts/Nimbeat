using Nimbeat.Texts;

namespace Nimbeat.Player;

/// <summary>De qué tipo es una salida: con ese orden y esos nombres se muestran (D-125).</summary>
public enum OutputKind { Usb, Bluetooth, Wired, Speakers, Hdmi, Digital }

/// <summary>Una salida de este PC.</summary>
/// <param name="Id">El de Windows: cambia si el aparato se conecta en otro puerto.</param>
/// <param name="Key">Con este se recuerdan su nombre y sus ajustes: en un aparato USB es su fabricante y su modelo, igual que en Android.</param>
public sealed record OutputDevice(string Id, string Key, string Name, OutputKind Kind, bool IsDefault)
{
    public string KindName => NameOf(Kind);
    public static string NameOf(OutputKind k) => k switch
    {
        OutputKind.Usb => Tx.out_usb, OutputKind.Bluetooth => Tx.out_bt, OutputKind.Wired => Tx.out_jack, OutputKind.Hdmi => Tx.out_hdmi, OutputKind.Digital => Tx.out_digital, _ => Tx.out_spk,
    };
}

/// <summary>Lo que dice Windows de una salida, sin interpretar.</summary>
/// <param name="Bus">Por dónde está conectada: «USB», «BTHENUM», «HDAUDIO»…</param>
/// <param name="Form">«speakers», «headphones», «headset», «line», «spdif», «hdmi» u «other».</param>
public sealed record RawOutput(string Id, string Name, bool IsDefault, string Bus, string Form, int Vid, int Pid);

public static class Outputs
{
    public static IReadOnlyList<OutputDevice> Of(IReadOnlyList<RawOutput> all)
    {
        var made = new List<OutputDevice>();
        foreach (var o in all)
        {
            var key = o.Vid == 0 ? o.Id : $"usb:{o.Vid:x4}:{o.Pid:x4}";
            // Un aparato USB con varias salidas (audífonos y óptica): cada una recuerda lo suyo.
            if (o.Vid != 0 && all.Count(x => x.Vid == o.Vid && x.Pid == o.Pid) > 1) key += ":" + o.Form;
            if (made.Exists(x => x.Key == key)) key += ":" + o.Id;
            made.Add(new(o.Id, key, ShortName(o.Name), KindOf(o), o.IsDefault));
        }
        return made;
    }

    private static OutputKind KindOf(RawOutput o) =>
        o.Bus.StartsWith("BTH", StringComparison.OrdinalIgnoreCase) ? OutputKind.Bluetooth
        : o.Bus.Equals("USB", StringComparison.OrdinalIgnoreCase) || o.Vid != 0 ? OutputKind.Usb
        : o.Form switch { "hdmi" => OutputKind.Hdmi, "spdif" => OutputKind.Digital, "headphones" or "headset" => OutputKind.Wired, _ => OutputKind.Speakers };

    /// <summary>Windows dice «Altavoces (FiiO Q11)»: el nombre del aparato es lo de adentro. Para los del PC vale entero, porque todos comparten la tarjeta.</summary>
    private static string ShortName(string name)
    {
        var at = name.IndexOf('(');
        if (at < 0 || !name.EndsWith(')')) return name;
        var inside = name[(at + 1)..^1].Trim();
        while (inside.Length > 2 && char.IsDigit(inside[0]) && inside.IndexOf('-') is > 0 and < 4 and var dash) inside = inside[(dash + 1)..].Trim();   // «2- FiiO Q11», si se conectó en otro puerto
        return inside.Length == 0 || inside.Contains("Realtek", StringComparison.OrdinalIgnoreCase) || inside.Contains("High Definition", StringComparison.OrdinalIgnoreCase) || inside.Contains("Smart Sound", StringComparison.OrdinalIgnoreCase) ? name : inside;
    }
}
