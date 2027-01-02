using Microsoft.UI.Xaml.Input;
using Windows.System;

namespace Nimbeat.Ui;

/// <summary>Una tecla con sus modificadores, y cómo se escribe.</summary>
internal sealed record Shortcut(VirtualKey Key, VirtualKeyModifiers With = VirtualKeyModifiers.None, string? Name = null)
{
    public static Shortcut Ctrl(VirtualKey key, string? name = null) => new(key, VirtualKeyModifiers.Control, name);
    /// <summary>«Ctrl + J».</summary>
    public string Text => string.Join(" + ", Parts);
    public IEnumerable<string> Parts
    {
        get
        {
            if (With.HasFlag(VirtualKeyModifiers.Control)) yield return "Ctrl";
            if (With.HasFlag(VirtualKeyModifiers.Menu)) yield return "Alt";
            yield return Name ?? Key switch
            {
                VirtualKey.Space => Texts.Tx.key_space, VirtualKey.Left => "←", VirtualKey.Right => "→", VirtualKey.Up => "↑", VirtualKey.Down => "↓", (VirtualKey)188 => ",",
                >= VirtualKey.Number0 and <= VirtualKey.Number9 => ((int)Key - (int)VirtualKey.Number0).ToString(), _ => Key.ToString(),
            };
        }
    }

    /// <param name="act">Devuelve si la tecla se usó; si no, sigue su camino.</param>
    public KeyboardAccelerator Accelerator(Func<bool> act)
    {
        var k = new KeyboardAccelerator { Key = Key, Modifiers = With };
        k.Invoked += (_, e) => e.Handled = act();
        return k;
    }
}

/// <summary>
/// Una orden de la app, hecha una sola vez: la usan los botones, los menús y los atajos. En <see cref="Acts"/>, una que todavía no existe es null y no se muestra en
/// ninguna parte; al definirla aparece en todas.
/// </summary>
/// <param name="Text">Se pide cada vez: depende del idioma y del estado.</param>
internal sealed record Command(Func<string> Text, IconData Icon, Action Run)
{
    public Shortcut? Keys { get; init; }
    /// <summary>Encendida o no, si es de encender.</summary>
    public Func<bool>? On { get; init; }
    public Func<bool>? Enabled { get; init; }
    /// <summary>El ícono, si cambia con el estado.</summary>
    public Func<IconData>? IconNow { get; init; }

    public bool Works => Enabled?.Invoke() != false;
    public void Do() { if (Works) Run(); }
    /// <summary>Como línea de un menú.</summary>
    public MenuEntry Entry => new(Text(), IconNow?.Invoke() ?? Icon, Run) { Keys = Keys?.Text ?? "", On = On?.Invoke(), Enabled = Works };
}
