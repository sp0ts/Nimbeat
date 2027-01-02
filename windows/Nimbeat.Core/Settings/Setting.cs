using System.Text.Json;

namespace Nimbeat.Settings;

/// <summary>Un ajuste guardado, sin importar de qué tipo es.</summary>
public abstract class Setting(string key, bool personal)
{
    /// <summary>Su nombre en ajustes.json.</summary>
    public string Key { get; } = key;
    /// <summary>Dice algo de la persona (lo que buscó, sus rutas): no va en el informe de diagnóstico.</summary>
    public bool Personal { get; } = personal;
    /// <summary>Cambió el valor. Llega por el hilo que lo cambió: casi siempre, el de la interfaz.</summary>
    public event Action? Changed;
    internal AppSettings? Owner { get; set; }

    internal abstract bool IsInitial { get; }
    internal abstract void Write(Utf8JsonWriter w);
    /// <summary>Lo toma del archivo. False si no es del tipo esperado: queda el valor inicial.</summary>
    internal abstract bool Read(JsonElement e);

    protected void Tell()
    {
        Changed?.Invoke();
        Owner?.OnChanged(this);
    }
}

/// <summary>Un ajuste con su valor inicial. Al asignar <see cref="Value"/> se guarda solo y se avisa.</summary>
public sealed class Setting<T> : Setting
{
    private readonly Codec<T> codec;
    private readonly Func<T, T>? valid;
    private T value;

    /// <param name="valid">Corrige un valor fuera de lo permitido, también el que viene del archivo.</param>
    internal Setting(string key, T initial, Codec<T> codec, Func<T, T>? valid = null, bool personal = false) : base(key, personal)
    {
        (this.codec, this.valid, Initial) = (codec, valid, initial);
        value = initial;
    }

    public T Initial { get; }

    public T Value
    {
        get => value;
        set
        {
            var next = valid == null ? value : valid(value);
            if (EqualityComparer<T>.Default.Equals(next, this.value)) return;
            this.value = next;
            Tell();
        }
    }

    internal override bool IsInitial => EqualityComparer<T>.Default.Equals(value, Initial);
    internal override void Write(Utf8JsonWriter w) => codec.Write(w, value);

    internal override bool Read(JsonElement e)
    {
        if (!codec.Read(e, out var found)) return false;
        value = valid == null ? found : valid(found);
        return true;
    }
}

internal delegate bool TryRead<T>(JsonElement e, out T value);

/// <summary>Cómo se escribe un tipo en el archivo. Sin reflexión: la app se compila a nativo.</summary>
internal sealed record Codec<T>(Action<Utf8JsonWriter, T> Write, TryRead<T> Read);

internal static class Codecs
{
    public static readonly Codec<bool> Flag = new((w, v) => w.WriteBooleanValue(v), (JsonElement e, out bool v) =>
        (v = e.ValueKind == JsonValueKind.True) || e.ValueKind == JsonValueKind.False);
    public static readonly Codec<int> Int = new((w, v) => w.WriteNumberValue(v), (JsonElement e, out int v) => { v = 0; return e.ValueKind == JsonValueKind.Number && e.TryGetInt32(out v); });
    public static readonly Codec<long> Long = new((w, v) => w.WriteNumberValue(v), (JsonElement e, out long v) => { v = 0; return e.ValueKind == JsonValueKind.Number && e.TryGetInt64(out v); });
    public static readonly Codec<double> Number = new((w, v) => w.WriteNumberValue(v), (JsonElement e, out double v) => { v = 0; return e.ValueKind == JsonValueKind.Number && e.TryGetDouble(out v); });
    public static readonly Codec<string> Text = new((w, v) => w.WriteStringValue(v), (JsonElement e, out string v) => { v = e.ValueKind == JsonValueKind.String ? e.GetString()! : ""; return e.ValueKind == JsonValueKind.String; });

    /// <summary>Un enum, por su nombre en minúsculas: «system», «hires».</summary>
    public static Codec<T> Enum<T>() where T : struct, Enum => new((w, v) => w.WriteStringValue(v.ToString().ToLowerInvariant()), (JsonElement e, out T v) =>
    {
        v = default;
        return e.ValueKind == JsonValueKind.String && System.Enum.TryParse(e.GetString(), ignoreCase: true, out v) && System.Enum.IsDefined(v);
    });

    public static Codec<Items<T>> List<T>(Codec<T> of) => new((w, v) =>
    {
        w.WriteStartArray();
        foreach (var x in v) of.Write(w, x);
        w.WriteEndArray();
    }, (JsonElement e, out Items<T> v) =>
    {
        v = [];
        if (e.ValueKind != JsonValueKind.Array) return false;
        v = new Items<T>(e.EnumerateArray().Where(x => of.Read(x, out _)).Select(x => { of.Read(x, out var item); return item; }));
        return true;
    });

    /// <summary>Un valor por cada nombre: la vista de cada lista, el perfil de cada salida.</summary>
    public static Codec<Map<T>> Map<T>(Codec<T> of) => new((w, v) =>
    {
        w.WriteStartObject();
        foreach (var (k, x) in v.OrderBy(p => p.Key, StringComparer.Ordinal)) { w.WritePropertyName(k); of.Write(w, x); }
        w.WriteEndObject();
    }, (JsonElement e, out Map<T> v) =>
    {
        v = Settings.Map<T>.Empty;
        if (e.ValueKind != JsonValueKind.Object) return false;
        foreach (var p in e.EnumerateObject()) if (of.Read(p.Value, out var item)) v = v.With(p.Name, item);
        return true;
    });

    /// <summary>Un JSON cuya forma decide quien lo usa.</summary>
    public static readonly Codec<string> Raw = new((w, v) => w.WriteRawValue(v), (JsonElement e, out string v) => { v = e.GetRawText(); return true; });
}

/// <summary>Una lista que no cambia: para modificarla se asigna otra. Dos con lo mismo son iguales.</summary>
[System.Runtime.CompilerServices.CollectionBuilder(typeof(global::Nimbeat.Settings.Items), "Create")]
public sealed class Items<T>(IEnumerable<T> items) : System.Collections.ObjectModel.ReadOnlyCollection<T>(items.ToArray()), IEquatable<Items<T>>
{
    public bool Equals(Items<T>? other) => other != null && this.SequenceEqual(other);
    public override bool Equals(object? o) => Equals(o as Items<T>);
    public override int GetHashCode() => Count;
}

public static class Items
{
    public static Items<T> Create<T>(ReadOnlySpan<T> items) => new(items.ToArray());
}

/// <summary>Un valor por nombre, que tampoco cambia: <see cref="With"/> y <see cref="Without"/> dan otro.</summary>
public sealed class Map<T>(IReadOnlyDictionary<string, T> values) : IEquatable<Map<T>>, IEnumerable<KeyValuePair<string, T>>
{
    public static readonly Map<T> Empty = new(new Dictionary<string, T>());
    public int Count => values.Count;
    public T Get(string key, T otherwise) => values.TryGetValue(key, out var v) ? v : otherwise;
    public bool Has(string key) => values.ContainsKey(key);
    public Map<T> With(string key, T value) => new(new Dictionary<string, T>(values) { [key] = value });
    public Map<T> Without(string key) { var d = new Dictionary<string, T>(values); d.Remove(key); return new(d); }
    public bool Equals(Map<T>? other) => other != null && other.Count == Count && values.All(p => other.Has(p.Key) && EqualityComparer<T>.Default.Equals(p.Value, other.Get(p.Key, p.Value)));
    public override bool Equals(object? o) => Equals(o as Map<T>);
    public override int GetHashCode() => Count;
    public IEnumerator<KeyValuePair<string, T>> GetEnumerator() => values.GetEnumerator();
    System.Collections.IEnumerator System.Collections.IEnumerable.GetEnumerator() => GetEnumerator();
}
