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
 */
internal class SoundGate(private val out: Out) {
    interface Out {
        /** true: la salida recibe el silencio de su formato. */
        fun silence(on: Boolean)
        /** Ganancia del motor (1 = no toca la señal). */
        fun gain(gain: Double)
        /** Le pide el volumen al DAC de esa conexión y espera su respuesta. false: no lo aceptó. */
        suspend fun order(connection: Int, db: Double): Boolean
        fun focus(): Boolean
        /** El DAC no aceptó el volumen: ya quedó en pausa. */
        fun refused()
    }

    /** La pausa que se ve: la del usuario, la del foco o la de un volumen rechazado. */
    var paused by mutableStateOf(false)
    /** Callada hasta [release]. */
    var held = true; private set
    /** La salida abierta ya tiene su volumen (sin salida abierta no falta nada: [arm] lo borra en cada apertura). */
    var agreed = true; private set

    private var connection = 0
    private var wanted: Double? = null   // dB pedidos al DAC; null: el volumen no lo lleva el DAC
    private var asked = 0                // número de la última orden pedida
    private var settled = 0              // hasta qué orden respondió el DAC
    private val line = Mutex()

    private fun update() = out.silence(held || !agreed)

    /** Antes de preparar una salida: arranca callada y sin volumen aplicado. */
    fun arm() {
        held = true
        agreed = false
        update()
    }

    /** Pausar calla. Quitar la pausa no suelta la música: eso lo hace [release]. */
    fun pause(p: Boolean) {
        paused = p
        if (p) held = true
        update()
    }

    /** Se abrió ([id]) o se cerró (0) la conexión con un DAC: lo pendiente del anterior ya no vale. */
    fun connected(id: Int) {
        connection = id
        if (wanted == null) return
        wanted = null
        agreed = false
        update()
    }

    /** Volumen en el motor, fijo o de Android: vale en el acto. */
    fun digital(gain: Double) {
        wanted = null
        out.gain(gain)
        agreed = true
    }

    /**
     * Volumen en el DAC. Hasta que lo acepta, el motor conserva la ganancia que tenía (al pasar de software a hardware no
     * sube); si lo rechaza, queda en pausa. Devuelve [agreed].
     */
    suspend fun dac(db: Double): Boolean {
        wanted = db
        val mine = ++asked
        val dac = connection
        line.withLock {
            while (dac == connection && mine > settled) {
                val now = wanted ?: break
                val upTo = asked
                val ok = out.order(dac, now)
                if (dac != connection || wanted == null) break
                if (upTo != asked) continue   // la barra se movió mientras tanto: vale la última
                settled = upTo
                agreed = ok
                if (ok) out.gain(1.0) else {
                    pause(true)
                    out.refused()
                }
            }
        }
        return agreed
    }

    /** Si el DAC rechazó el volumen, se lo vuelve a pedir. */
    suspend fun agree(): Boolean = agreed || wanted?.let { dac(it) } ?: false

    /** Suelta la música. Sin volumen aplicado o sin foco, queda en pausa. */
    fun release(): Boolean {
        val go = agreed && out.focus()
        paused = !go
        held = !go
        update()
        return go
    }
}
