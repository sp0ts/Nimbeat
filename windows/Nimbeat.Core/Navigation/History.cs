namespace Nimbeat.Navigation;

/// <summary>
/// Un lugar del historial: qué pantalla y qué muestra. Dos lugares son el mismo si coinciden esos datos; lo que recuerda
/// (<see cref="Memory"/>, <see cref="Over"/>) no cuenta.
/// </summary>
/// <param name="Id">El álbum, la playlist, la fuente, la pestaña…; vacío si la pantalla es una sola.</param>
/// <param name="Part">En qué parte de la biblioteca se abrió: «streaming» o vacío (Mi música).</param>
/// <param name="Query">Lo que se busca, o la carpeta dentro de la fuente.</param>
public sealed record Place(string Page, string Id = "", string Part = "", string Query = "")
{
    /// <summary>Cómo estaba la pantalla al salir de ella: desplazamiento, filtros, selección y foco. Cada pantalla pone lo suyo.</summary>
    public Dictionary<string, object> Memory { get; } = [];
    /// <summary>La vista de Reproduciendo que estaba encima, para volver a ella (D-134).</summary>
    public string? Over { get; internal set; }

    public bool Same(Place other) => Page == other.Page && Id == other.Id && Part == other.Part && Query == other.Query;
    public long Number => long.TryParse(Id, System.Globalization.NumberStyles.AllowLeadingSign, System.Globalization.CultureInfo.InvariantCulture, out var n) ? n : 0;
    public static string Key(long id) => id.ToString(System.Globalization.CultureInfo.InvariantCulture);
}

/// <summary>
/// El historial de pantallas, con las reglas de <c>marco.js</c> (<c>go</c>, <c>finish</c>, <c>moveTo</c> y <c>dropFromHistory</c>). No sabe de
/// pantallas: avisa con <see cref="Leaving"/> antes de salir de un lugar, para que guarde cómo está, y con <see cref="Changed"/> al llegar a otro.
/// </summary>
public sealed class History(Place first)
{
    private List<Place> places = [first];
    private int at;

    public Place Here => places[at];
    public IReadOnlyList<Place> All => places;
    public bool CanBack => at > 0;
    public bool CanForward => at < places.Count - 1;
    /// <summary>La vista de Reproduciendo abierta encima de la pantalla, o null.</summary>
    public string? Over { get; private set; }

    /// <summary>Se va a salir de <see cref="Here"/>.</summary>
    public event Action? Leaving;
    /// <summary>Cambió el lugar o lo que hay encima. El dato: si es otro lugar (false: solo lo de encima).</summary>
    public event Action<bool>? Changed;

    /// <summary>Va a un lugar. Si ya está ahí y no hay nada encima, no hace nada y devuelve false.</summary>
    public bool Go(Place next)
    {
        if (Over == null && Here.Same(next)) return false;
        Leaving?.Invoke();
        Here.Over = Over;
        Over = null;
        places = [.. places.Take(at + 1), next];
        at++;
        Changed?.Invoke(true);
        return true;
    }

    /// <summary>Termina una pantalla de paso (editar una playlist, actualizarla, elegir audífonos): Volver ya no pasa por ella.</summary>
    public void Finish(Place next)
    {
        Over = null;
        if (at > 0 && places[at - 1].Same(next)) at--; else places[at] = next;
        places = [.. places.Take(at + 1)];
        Changed?.Invoke(true);
    }

    /// <summary>Primero cierra lo que hay encima; después, vuelve al lugar anterior tal como quedó.</summary>
    public void Back(string? parentOfOver = null)
    {
        if (Over != null) { ShowOver(parentOfOver); return; }
        MoveTo(at - 1);
    }

    public void Forward() => MoveTo(at + 1);

    private void MoveTo(int to)
    {
        if (to < 0 || to >= places.Count) return;
        Leaving?.Invoke();
        Here.Over = Over;
        at = to;
        Over = Here.Over;
        Changed?.Invoke(true);
    }

    /// <summary>Abre o cierra (null) una vista de Reproduciendo encima de la pantalla.</summary>
    public void ShowOver(string? view)
    {
        if (Over == view) return;
        Over = view;
        Changed?.Invoke(false);
    }

    /// <summary>Saca lo que ya no existe (una playlist borrada, una fuente quitada), para que Volver no pase por ahí. El lugar de ahora se queda.</summary>
    public void Drop(Predicate<Place> gone)
    {
        var (now, kept) = (Here, new List<Place>());
        foreach (var p in places)
        {
            if (ReferenceEquals(p, now)) { while (kept.Count > 0 && kept[^1].Same(now)) kept.RemoveAt(kept.Count - 1); kept.Add(p); }   // si quedan dos iguales seguidos, manda el de ahora
            else if (!gone(p) && (kept.Count == 0 || !kept[^1].Same(p))) kept.Add(p);
        }
        places = kept;
        at = kept.FindIndex(p => ReferenceEquals(p, now));
        Changed?.Invoke(false);
    }
}
