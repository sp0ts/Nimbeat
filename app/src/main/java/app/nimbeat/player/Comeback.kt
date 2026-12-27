package app.nimbeat.player

/**
 * Cuándo una salida que se murió se reabre sola (D-343): una vez. Otra, solo si la anterior aguantó [CALM_MS]; si no, es que no se
 * arregla y la canción queda en pausa. Nunca justo después de que Android avise que se desconectan los audífonos: seguiría en el
 * altavoz. [now]: milisegundos que no retroceden.
 */
internal class Comeback(private val now: () -> Long) {
    private var tried: Long? = null
    private var noisy: Long? = null

    fun becameNoisy() { noisy = now() }
    fun tried() { tried = now() }
    fun mayTry(): Boolean = tried.let { it == null || now() - it > CALM_MS } && noisy.let { it == null || now() - it > NOISY_MS }

    companion object {
        const val CALM_MS = 30_000L
        const val NOISY_MS = 10_000L
        /** Lo que tarda Android en terminar de cambiar la lista de salidas después de cortar una. */
        const val SETTLE_MS = 1_000L
    }
}
