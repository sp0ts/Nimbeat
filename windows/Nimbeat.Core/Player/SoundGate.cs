namespace Nimbeat.Player;

/// <summary>
/// La única puerta por la que sale música (D-288). La salida se abre callada (<see cref="Arm"/>), se aplica el volumen (<see cref="Digital"/> o <see cref="Dac"/>) y
/// <see cref="Release"/> la suelta solo con ese volumen aplicado. Las órdenes de volumen al DAC van de a una y gana la última; lo que responda un DAC que ya no está se
/// descarta. Todo se llama desde el hilo de la interfaz.
/// <para>Al cambiar quién lleva el volumen (D-340) nunca suena más fuerte ni un instante: el que va a bajar baja primero, y el otro sube cuando lo primero ya se oye.</para>
/// </summary>
internal sealed class SoundGate(SoundGate.IOut output)
{
    public interface IOut
    {
        /// <summary>True: la salida recibe el silencio de su formato.</summary>
        void Silence(bool on);
        /// <summary>Ganancia del motor (1 no toca la señal).</summary>
        void Gain(double gain);
        /// <summary>Calla del todo sin pausar, también DSD y con el volumen en el DAC (D-295).</summary>
        void Mute(bool on);
        /// <summary>Espera a que se oiga el último cambio de <see cref="Gain"/>: lo que ya iba en camino al DAC lleva el anterior.</summary>
        Task Heard();
        /// <summary>Le pide el volumen al DAC de esa conexión y espera su respuesta. False: no lo aceptó.</summary>
        Task<bool> Order(int connection, double db);
        /// <summary>El DAC no aceptó el volumen: ya quedó en pausa.</summary>
        void Refused();
    }

    private bool applied = true;       // la salida abierta ya recibió un volumen (el de antes, si hay otro pedido)
    private int connection;
    private double? wanted;            // dB pedidos al DAC; null: el volumen no lo lleva el DAC
    private int asked, settled;        // número del último volumen pedido, y hasta cuál se resolvió (aplicado, rechazado o ya sin efecto)
    private bool lifting;              // lo pedido es devolverle al DAC el volumen que tenía, con la bajada ya en el motor
    private bool zero;                 // la barra está en 0: el mínimo del DAC se puede oír
    private readonly SemaphoreSlim line = new(1, 1);

    /// <summary>La pausa que se ve: la de la persona, la de una llamada o la de un volumen rechazado.</summary>
    public bool Paused { get; set; }
    /// <summary>Callada hasta <see cref="Release"/>. Es lo único que decide si sale música.</summary>
    public bool Held { get; private set; } = true;
    /// <summary>La salida tiene puesto el último volumen pedido: con una orden al DAC sin responder, no.</summary>
    public bool Agreed => applied && settled == asked;

    private void Hold()
    {
        Held = true;
        output.Silence(true);
    }

    /// <summary>Antes de preparar una salida: arranca callada y sin volumen aplicado.</summary>
    public void Arm()
    {
        applied = false;
        Hold();
    }

    /// <summary>Pausar calla. Quitar la pausa no suelta la música: eso lo hace <see cref="Release"/>.</summary>
    public void Pause(bool on)
    {
        Paused = on;
        if (on) Hold();
    }

    /// <summary>Se abrió o se cerró (0) la conexión con un DAC: lo pendiente del anterior ya no vale.</summary>
    public void Connected(int id)
    {
        connection = id;
        if (wanted == null) return;
        Forget();
        Arm();
    }

    /// <summary>Lo que el DAC conteste a una orden pendiente ya no cuenta.</summary>
    public void Forget()
    {
        wanted = null;
        lifting = false;
        settled = ++asked;
    }

    /// <summary>Se va a cerrar la salida: calla en el acto, aunque cerrarla tarde.</summary>
    public void Close()
    {
        Hold();
        Forget();
    }

    /// <summary>
    /// Volumen en el motor, o fijo: vale en el acto, y lo que responda el DAC a una orden anterior ya no. Con <paramref name="lift"/>, el DAC quedó bajo por una orden de Nimbeat
    /// y las dos bajadas se sumarían: vuelve a esos dB cuando ya se oye la del motor. Si no acepta, queda más bajo de lo pedido y nada más. Con <paramref name="mute"/> calla del
    /// todo antes de tocar la ganancia.
    /// </summary>
    public async Task Digital(double gain, double? lift = null, bool mute = false)
    {
        if (mute) output.Mute(true);
        output.Gain(gain);
        if (!mute) output.Mute(false);
        if (lift == null) Forget();
        else if (!lifting || settled == asked)
        {
            lifting = true;
            wanted = lift;
            asked++;
        }
        applied = true;
        if (lift != null) await Settle();
    }

    /// <summary>Nada puede bajar la música y sonaría a tope: en pausa y sin volumen aplicado, así que <see cref="Release"/> no la suelta.</summary>
    public void Block()
    {
        Forget();
        applied = false;
        Pause(true);
    }

    /// <summary>
    /// Volumen en el DAC. Hasta que lo acepta, el motor conserva la ganancia que tenía (al pasar de software a hardware no sube) y, si la música está callada, sigue callada; si
    /// lo rechaza, queda en pausa. Con <paramref name="mute"/> calla primero, y vuelve a oírse cuando el DAC acepta el volumen siguiente.
    /// </summary>
    public Task<bool> Dac(double db, bool mute = false)
    {
        zero = mute;
        if (mute) output.Mute(true);
        wanted = db;
        lifting = false;
        asked++;
        return Settle();
    }

    /// <summary>Espera a que el DAC responda lo pendiente. Si ya había rechazado el volumen, se lo vuelve a pedir.</summary>
    public async Task<bool> Agree()
    {
        if (settled == asked && !applied && wanted != null) asked++;
        while (settled != asked) await Settle();   // otra vuelta solo si mientras tanto se cambió de DAC
        return Agreed;
    }

    /// <summary>Resuelve lo pendiente con el DAC conectado ahora; termina también si ese DAC se va.</summary>
    private async Task<bool> Settle()
    {
        var dac = connection;
        await line.WaitAsync();
        try
        {
            while (dac == connection && settled != asked && wanted is { } now)
            {
                var upTo = asked;
                if (lifting)
                {
                    await output.Heard();
                    if (upTo != asked) continue;
                }
                var ok = await output.Order(dac, now);
                if (upTo != asked) continue;   // mientras tanto se movió la barra, cambió quién lleva el volumen o se fue el DAC
                settled = upTo;
                if (lifting) continue;
                applied = ok;
                if (ok)
                {
                    output.Gain(1);
                    if (!zero) output.Mute(false);
                }
                else
                {
                    Pause(true);
                    output.Refused();
                }
            }
        }
        finally { line.Release(); }
        return Agreed;
    }

    /// <summary>Suelta la música. Sin volumen aplicado, queda en pausa.</summary>
    public bool Release()
    {
        var go = Agreed;
        Paused = !go;
        Held = !go;
        output.Silence(Held);
        return go;
    }
}
