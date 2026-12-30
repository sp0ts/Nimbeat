package app.nimbeat.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * La única puerta por la que sale música (D-288). La salida se abre callada ([arm]), se aplica el volumen ([digital] o
 * [dac]) y [release] la suelta solo con ese volumen aplicado y con el foco de audio. Las órdenes de volumen al DAC van de a
 * una y gana la última; lo que responda un DAC que ya no está se descarta. Todo se llama desde el hilo principal.
 *
 * Al cambiar quién lleva el volumen (D-340) nunca suena más fuerte ni un instante: el que va a bajar baja primero, y el otro sube
 * cuando lo primero ya se oye.
 */
internal class SoundGate(private val out: Out) {
    interface Out {
        /** true: la salida recibe el silencio de su formato. */
        fun silence(on: Boolean)
        /** Ganancia del motor (1 = no toca la señal). */
        fun gain(gain: Double)
        /** Calla del todo sin pausar, también DSD y con el volumen en el DAC (D-295). */
        fun mute(on: Boolean)
        /** Espera a que se oiga el último cambio de [gain]: lo que ya iba en camino al DAC lleva el anterior. */
        suspend fun heard()
        /** Le pide el volumen al DAC de esa conexión y espera su respuesta. false: no lo aceptó. */
        suspend fun order(connection: Int, db: Double): Boolean
        fun focus(): Boolean
        /** El DAC no aceptó el volumen: ya quedó en pausa. */
        fun refused()
    }

    /** La pausa que se ve: la del usuario, la del foco o la de un volumen rechazado. */
    var paused by mutableStateOf(false)
    /** Callada hasta [release]. Es lo único que decide si sale música. */
    var held = true; private set
    /** La salida tiene puesto el último volumen pedido: con una orden al DAC sin responder, no (sin salida abierta no falta nada). */
    val agreed get() = applied && settled == asked

    private var applied = true           // la salida abierta ya recibió un volumen (el de antes, si hay otro pedido)
    private var connection = 0
    private var wanted: Double? = null   // dB pedidos al DAC; null: el volumen no lo lleva el DAC
    private var asked = 0                // número del último volumen pedido
    private var settled = 0              // hasta cuál se resolvió (aplicado, rechazado o ya sin efecto)
    private var lifting = false          // lo pedido es subir el DAC a 0 dB, con el volumen ya en el motor
    private var zero = false             // la barra está en 0: el mínimo del DAC se puede oír
    private val line = Mutex()

    private fun hold() {
        held = true
        out.silence(true)
    }

    /** Antes de preparar una salida: arranca callada y sin volumen aplicado. */
    fun arm() {
        applied = false
        hold()
    }

    /** Pausar calla. Quitar la pausa no suelta la música: eso lo hace [release]. */
    fun pause(p: Boolean) {
        paused = p
        if (p) hold()
    }

    /** Se abrió ([id]) o se cerró (0) la conexión con un DAC: lo pendiente del anterior ya no vale. */
    fun connected(id: Int) {
        connection = id
        if (wanted == null) return
        forget()
        arm()
    }

    /** La salida se cerró: lo que el DAC conteste a una orden pendiente ya no cuenta. */
    fun forget() {
        wanted = null
        lifting = false
        settled = ++asked
    }

    /** Se va a cerrar la salida: calla en el acto, aunque cerrarla tarde. */
    fun close() {
        hold()
        forget()
    }

    /**
     * Volumen en el motor, fijo o de Android: vale en el acto, y lo que responda el DAC a una orden anterior ya no. Con [lift],
     * el DAC quedó bajo por una orden de Nimbeat y las dos bajadas se sumarían: vuelve a 0 dB cuando ya se oye la del motor. Si no
     * acepta, queda más bajo de lo pedido y nada más: no es motivo para callar. Con [mute] (la barra en 0 y un volumen que no se puede
     * bajar) calla del todo antes de tocar la ganancia.
     */
    suspend fun digital(gain: Double, lift: Boolean = false, mute: Boolean = false) {
        if (mute) out.mute(true)
        out.gain(gain)
        if (!mute) out.mute(false)
        if (!lift) forget() else if (!lifting || settled == asked) {
            lifting = true
            wanted = 0.0
            asked++
        }
        applied = true
        if (lift) settle()
    }

    /** Nada puede bajar la música y sonaría a tope: en pausa y sin volumen aplicado, así que [release] no la suelta. */
    fun block() {
        forget()
        applied = false
        pause(true)
    }

    /**
     * Volumen en el DAC. Hasta que lo acepta, el motor conserva la ganancia que tenía (al pasar de software a hardware no
     * sube) y, si la música está callada, sigue callada; si lo rechaza, queda en pausa. Con [mute] (la barra en 0) calla primero, y
     * vuelve a oírse cuando el DAC acepta el volumen siguiente. Devuelve [agreed].
     */
    suspend fun dac(db: Double, mute: Boolean = false): Boolean {
        zero = mute
        if (mute) out.mute(true)
        wanted = db
        lifting = false
        asked++
        return settle()
    }

    /** Espera a que el DAC responda lo pendiente. Si ya había rechazado el volumen, se lo vuelve a pedir. */
    suspend fun agree(): Boolean {
        if (settled == asked && !applied && wanted != null) asked++
        while (settled != asked) settle()   // otra vuelta solo si mientras tanto se cambió de DAC
        return agreed
    }

    /** Resuelve lo pendiente con el DAC conectado ahora; termina también si ese DAC se va. */
    private suspend fun settle(): Boolean {
        val dac = connection
        line.withLock {
            while (dac == connection && settled != asked) {
                val now = wanted ?: break
                val upTo = asked
                if (lifting) {
                    out.heard()
                    if (upTo != asked) continue
                }
                val ok = out.order(dac, now)
                if (upTo != asked) continue   // mientras tanto se movió la barra, cambió quién lleva el volumen o se fue el DAC
                settled = upTo
                if (lifting) continue
                applied = ok
                if (ok) {
                    out.gain(1.0)
                    if (!zero) out.mute(false)
                } else {
                    pause(true)
                    out.refused()
                }
            }
        }
        return agreed
    }

    /** Suelta la música. Sin volumen aplicado o sin foco, queda en pausa. */
    fun release(): Boolean {
        val go = agreed && out.focus()
        paused = !go
        held = !go
        out.silence(held)
        return go
    }
}
